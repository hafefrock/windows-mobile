//! Monitor pohon proses real-time dari `/proc` + pengiriman sinyal (`TERM`/`KILL`/dst.).
//!
//! Di Android 8+ (`hidepid`/SELinux) hanya proses milik UID aplikasi yang terlihat, yang
//! memang yang relevan (proses PRoot/distro dan sesi latar belakang).

use serde_json::{json, Value};
use std::collections::HashMap;
use std::fs;
use std::time::{Duration, Instant};

#[derive(Debug, Clone, PartialEq)]
pub struct StatFields {
    pub comm: String,
    pub state: char,
    pub ppid: i32,
    pub ticks: u64,
    pub threads: u64,
    pub start_ticks: u64,
    pub rss_pages: u64,
}

/// Parse isi `/proc/<pid>/stat`. `comm` boleh mengandung spasi/kurung, jadi dipotong
/// dari `(` pertama sampai `)` terakhir.
pub fn parse_stat(s: &str) -> Option<StatFields> {
    let open = s.find('(')?;
    let close = s.rfind(')')?;
    if close < open {
        return None;
    }
    let comm = s[open + 1..close].to_string();
    let rest: Vec<&str> = s[close + 1..].split_whitespace().collect();
    // rest[0] = field 3 (state); field n = rest[n-3]
    let get = |n: usize| rest.get(n - 3).copied();
    Some(StatFields {
        comm,
        state: get(3)?.chars().next()?,
        ppid: get(4)?.parse().ok()?,
        ticks: get(14)?.parse::<u64>().ok()? + get(15)?.parse::<u64>().ok()?,
        threads: get(20)?.parse().ok()?,
        start_ticks: get(22)?.parse().ok()?,
        rss_pages: get(24)?.parse::<i64>().ok()?.max(0) as u64,
    })
}

#[derive(Debug, Clone)]
pub struct ProcInfo {
    pub pid: i32,
    pub stat: StatFields,
    pub cmdline: String,
}

fn read_cmdline(pid: i32) -> String {
    let raw = fs::read(format!("/proc/{pid}/cmdline")).unwrap_or_default();
    let s: String = raw
        .split(|b| *b == 0)
        .filter(|p| !p.is_empty())
        .map(|p| String::from_utf8_lossy(p).into_owned())
        .collect::<Vec<_>>()
        .join(" ");
    s.chars().take(300).collect()
}

/// Baca satu proses; `None` bila sudah hilang atau tidak terbaca.
pub fn read_proc(pid: i32) -> Option<ProcInfo> {
    let s = fs::read_to_string(format!("/proc/{pid}/stat")).ok()?;
    let stat = parse_stat(&s)?;
    Some(ProcInfo { pid, stat, cmdline: read_cmdline(pid) })
}

/// Baca `starttime` (tick) proses, dipakai sesi untuk mendeteksi PID yang didaur ulang.
pub fn start_ticks(pid: i32) -> Option<u64> {
    let s = fs::read_to_string(format!("/proc/{pid}/stat")).ok()?;
    parse_stat(&s).map(|f| f.start_ticks)
}

pub fn scan() -> HashMap<i32, ProcInfo> {
    let mut m = HashMap::new();
    if let Ok(rd) = fs::read_dir("/proc") {
        for e in rd.filter_map(|e| e.ok()) {
            if let Some(pid) = e.file_name().to_str().and_then(|n| n.parse::<i32>().ok()) {
                if let Some(p) = read_proc(pid) {
                    m.insert(pid, p);
                }
            }
        }
    }
    m
}

/// Semua keturunan `root` (anak, cucu, ...), urutan: yang terdalam lebih dulu.
pub fn descendants(map: &HashMap<i32, ProcInfo>, root: i32) -> Vec<i32> {
    let mut children: HashMap<i32, Vec<i32>> = HashMap::new();
    for p in map.values() {
        children.entry(p.stat.ppid).or_default().push(p.pid);
    }
    let mut order = Vec::new();
    let mut stack = vec![root];
    while let Some(p) = stack.pop() {
        if let Some(cs) = children.get(&p) {
            for c in cs {
                if *c != root && !order.contains(c) {
                    order.push(*c);
                    stack.push(*c);
                }
            }
        }
    }
    order.reverse();
    order
}

fn sysconf(name: libc::c_int, default: i64) -> i64 {
    let v = unsafe { libc::sysconf(name) };
    if v > 0 {
        v as i64
    } else {
        default
    }
}

/// Daftar proses dengan CPU% (dua kali sampling) dan RSS.
/// `root_pid`: batasi ke proses itu dan seluruh keturunannya.
pub fn ps(root_pid: Option<i32>, sample_ms: u64) -> Value {
    let clk = sysconf(libc::_SC_CLK_TCK, 100) as f64;
    let page_kb = sysconf(libc::_SC_PAGESIZE, 4096) as f64 / 1024.0;
    let t0 = Instant::now();
    let a = scan();
    std::thread::sleep(Duration::from_millis(sample_ms.clamp(50, 5000)));
    let b = scan();
    let secs = t0.elapsed().as_secs_f64().max(0.001);

    let keep: Option<Vec<i32>> = root_pid.map(|r| {
        let mut v = descendants(&b, r);
        if b.contains_key(&r) {
            v.push(r);
        }
        v
    });
    let mut pids: Vec<i32> = b.keys().copied().collect();
    pids.sort_unstable();
    let list: Vec<Value> = pids
        .into_iter()
        .filter(|p| keep.as_ref().map_or(true, |k| k.contains(p)))
        .map(|pid| {
            let cur = &b[&pid];
            let cpu = match a.get(&pid) {
                Some(prev) if prev.stat.start_ticks == cur.stat.start_ticks => {
                    let d = cur.stat.ticks.saturating_sub(prev.stat.ticks) as f64;
                    d / (clk * secs) * 100.0
                }
                _ => 0.0,
            };
            json!({
                "pid": pid,
                "ppid": cur.stat.ppid,
                "name": cur.stat.comm,
                "state": cur.stat.state.to_string(),
                "threads": cur.stat.threads,
                "cpu_percent": (cpu * 10.0).round() / 10.0,
                "rss_kb": (cur.stat.rss_pages as f64 * page_kb) as u64,
                "cmdline": cur.cmdline,
            })
        })
        .collect();
    json!({"processes": list, "sample_secs": (secs * 1000.0).round() / 1000.0})
}

pub fn parse_signal(s: &str) -> Result<i32, String> {
    let t = s.trim().to_ascii_uppercase();
    let t = t.strip_prefix("SIG").unwrap_or(&t);
    if let Ok(n) = t.parse::<i32>() {
        return if (1..=64).contains(&n) { Ok(n) } else { Err(format!("nomor sinyal tidak valid: {n}")) };
    }
    Ok(match t {
        "HUP" => libc::SIGHUP,
        "INT" => libc::SIGINT,
        "QUIT" => libc::SIGQUIT,
        "KILL" => libc::SIGKILL,
        "TERM" => libc::SIGTERM,
        "STOP" => libc::SIGSTOP,
        "CONT" => libc::SIGCONT,
        "USR1" => libc::SIGUSR1,
        "USR2" => libc::SIGUSR2,
        other => return Err(format!("sinyal tidak dikenal: {other}")),
    })
}

fn send(pid: i32, sig: i32) -> Result<(), String> {
    if unsafe { libc::kill(pid, sig) } == 0 {
        Ok(())
    } else {
        Err(std::io::Error::last_os_error().to_string())
    }
}

/// Kirim sinyal ke `pid`; bila `tree`, seluruh keturunannya (terdalam dulu) ikut dikirimi.
pub fn kill(pid: i32, signal: &str, tree: bool) -> Result<Value, String> {
    if pid <= 1 {
        return Err("pid tidak diizinkan".into());
    }
    if pid as u32 == std::process::id() {
        return Err("tidak boleh membunuh daemon sendiri lewat perintah ini (pakai shutdown)".into());
    }
    let sig = parse_signal(signal)?;
    let mut targets = Vec::new();
    if tree {
        targets = descendants(&scan(), pid);
    }
    targets.push(pid);
    let mut sent = 0u32;
    let mut errors = Vec::new();
    for t in &targets {
        match send(*t, sig) {
            Ok(()) => sent += 1,
            Err(e) => errors.push(format!("{t}: {e}")),
        }
    }
    if sent == 0 {
        return Err(format!("gagal mengirim sinyal: {}", errors.join("; ")));
    }
    Ok(json!({"signal": sig, "sent": sent, "errors": errors}))
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::process::Command;

    const SAMPLE: &str = "1234 (my (weird) name) S 100 1234 1234 0 -1 4194304 500 0 0 0 7 3 0 0 20 0 4 0 987654 1000000 250 18446744073709551615 0 0 0 0 0 0 0 0 0 0 0 0 17 0 0 0 0 0 0";

    #[test]
    fn parse_stat_dengan_comm_aneh() {
        let f = parse_stat(SAMPLE).unwrap();
        assert_eq!(f.comm, "my (weird) name");
        assert_eq!(f.state, 'S');
        assert_eq!(f.ppid, 100);
        assert_eq!(f.ticks, 10);
        assert_eq!(f.threads, 4);
        assert_eq!(f.start_ticks, 987654);
        assert_eq!(f.rss_pages, 250);
    }

    #[test]
    fn parse_stat_rusak() {
        assert!(parse_stat("").is_none());
        assert!(parse_stat("1 (x) S 1").is_none());
    }

    #[test]
    fn sinyal() {
        assert_eq!(parse_signal("term").unwrap(), libc::SIGTERM);
        assert_eq!(parse_signal("SIGKILL").unwrap(), libc::SIGKILL);
        assert_eq!(parse_signal("9").unwrap(), 9);
        assert!(parse_signal("0").is_err());
        assert!(parse_signal("ngawur").is_err());
    }

    #[test]
    fn proses_sendiri_terbaca() {
        let me = std::process::id() as i32;
        let p = read_proc(me).unwrap();
        assert!(p.stat.start_ticks > 0);
        assert_eq!(start_ticks(me), Some(p.stat.start_ticks));
        let v = ps(Some(me), 60);
        let arr = v["processes"].as_array().unwrap();
        assert!(arr.iter().any(|x| x["pid"] == me));
    }

    #[test]
    fn pohon_dan_kill_tree() {
        // sh -> (sleep 60 &) ; sleep 60  => dua keturunan
        let mut c = Command::new("sh").args(["-c", "sleep 60 & sleep 60"]).spawn().unwrap();
        let pid = c.id() as i32;
        let mut kids = Vec::new();
        for _ in 0..50 {
            kids = descendants(&scan(), pid);
            if kids.len() >= 2 {
                break;
            }
            std::thread::sleep(Duration::from_millis(40));
        }
        assert!(kids.len() >= 2, "keturunan: {kids:?}");
        let r = kill(pid, "KILL", true).unwrap();
        assert!(r["sent"].as_u64().unwrap() >= 3);
        let _ = c.wait();
        std::thread::sleep(Duration::from_millis(150));
        let after = scan();
        for k in kids {
            assert!(after.get(&k).map_or(true, |p| p.stat.state == 'Z'), "{k} masih hidup");
        }
    }

    #[test]
    fn kill_menolak_pid_berbahaya() {
        assert!(kill(1, "KILL", false).is_err());
        assert!(kill(0, "KILL", false).is_err());
        assert!(kill(std::process::id() as i32, "TERM", false).is_err());
    }
}
