//! Sesi latar belakang persisten (ala `tmux`/daemon sederhana).
//!
//! Proses dijalankan di sesi baru (`setsid`), stdin = /dev/null, stdout+stderr ke berkas
//! log `<data>/sessions/<nama>.log`. Metadata di `<data>/sessions/<nama>.json` (PID +
//! `starttime` untuk mendeteksi PID yang didaur ulang). Karena proses terlepas dari
//! daemon, ia tetap hidup walau jendela terminal ditutup atau daemon di-restart, dan
//! daemon baru dapat menemukannya lagi dari metadata.

use crate::procs;
use serde::{Deserialize, Serialize};
use serde_json::{json, Value};
use std::collections::HashMap;
use std::fs::{self, File, OpenOptions};
use std::io::{Read, Seek, SeekFrom};
use std::os::unix::process::CommandExt;
use std::path::{Path, PathBuf};
use std::process::{Command, Stdio};
use std::time::{SystemTime, UNIX_EPOCH};

#[derive(Debug, Serialize, Deserialize, Clone)]
pub struct Meta {
    pub name: String,
    pub pid: i32,
    pub start_ticks: u64,
    pub argv: Vec<String>,
    pub cwd: Option<String>,
    pub started_at: u64,
    pub log: String,
    #[serde(default)]
    pub exit_code: Option<i32>,
}

fn dir(data_dir: &Path) -> PathBuf {
    data_dir.join("sessions")
}

pub fn valid_name(n: &str) -> bool {
    !n.is_empty() && n.len() <= 64 && n.bytes().all(|b| b.is_ascii_alphanumeric() || b == b'_' || b == b'-' || b == b'.') && !n.starts_with('.')
}

fn meta_path(data_dir: &Path, name: &str) -> PathBuf {
    dir(data_dir).join(format!("{name}.json"))
}

fn load(data_dir: &Path, name: &str) -> Option<Meta> {
    serde_json::from_slice(&fs::read(meta_path(data_dir, name)).ok()?).ok()
}

fn save(data_dir: &Path, m: &Meta) -> Result<(), String> {
    let p = meta_path(data_dir, &m.name);
    let tmp = p.with_extension("json.tmp");
    fs::write(&tmp, serde_json::to_vec_pretty(m).map_err(|e| e.to_string())?)
        .and_then(|_| fs::rename(&tmp, &p))
        .map_err(|e| format!("simpan metadata sesi: {e}"))
}

/// Proses sesi dianggap hidup bila PID ada, `starttime` sama, dan bukan zombie.
pub fn is_alive(m: &Meta) -> bool {
    match procs::read_proc(m.pid) {
        Some(p) => p.stat.start_ticks == m.start_ticks && p.stat.state != 'Z',
        None => false,
    }
}

fn now_secs() -> u64 {
    SystemTime::now().duration_since(UNIX_EPOCH).map(|d| d.as_secs()).unwrap_or(0)
}

pub fn start(
    data_dir: &Path,
    name: &str,
    argv: &[String],
    cwd: Option<&str>,
    env: Option<&HashMap<String, String>>,
) -> Result<Value, String> {
    if !valid_name(name) {
        return Err("nama sesi harus 1-64 karakter [A-Za-z0-9_.-] dan tidak diawali titik".into());
    }
    if argv.is_empty() || argv[0].is_empty() {
        return Err("argv kosong".into());
    }
    if let Some(old) = load(data_dir, name) {
        if is_alive(&old) {
            return Err(format!("sesi '{name}' sudah berjalan (pid {})", old.pid));
        }
    }
    fs::create_dir_all(dir(data_dir)).map_err(|e| format!("buat folder sesi: {e}"))?;
    let log_path = dir(data_dir).join(format!("{name}.log"));
    let log = OpenOptions::new()
        .create(true)
        .write(true)
        .truncate(true)
        .open(&log_path)
        .map_err(|e| format!("buat log: {e}"))?;
    let log_err = log.try_clone().map_err(|e| format!("dup log: {e}"))?;

    let mut cmd = Command::new(&argv[0]);
    cmd.args(&argv[1..])
        .stdin(Stdio::null())
        .stdout(Stdio::from(log))
        .stderr(Stdio::from(log_err));
    if let Some(c) = cwd {
        cmd.current_dir(c);
    }
    if let Some(e) = env {
        cmd.envs(e);
    }
    unsafe {
        cmd.pre_exec(|| {
            if libc::setsid() < 0 {
                return Err(std::io::Error::last_os_error());
            }
            Ok(())
        });
    }
    let mut child = cmd.spawn().map_err(|e| format!("jalankan '{}': {e}", argv[0]))?;
    let pid = child.id() as i32;
    let start_ticks = procs::start_ticks(pid).unwrap_or(0);
    let meta = Meta {
        name: name.to_string(),
        pid,
        start_ticks,
        argv: argv.to_vec(),
        cwd: cwd.map(|s| s.to_string()),
        started_at: now_secs(),
        log: log_path.to_string_lossy().into_owned(),
        exit_code: None,
    };
    save(data_dir, &meta)?;

    // Panen proses (cegah zombie) dan catat kode keluar.
    let dd = data_dir.to_path_buf();
    let nm = name.to_string();
    std::thread::spawn(move || {
        let code = child.wait().ok().and_then(|s| s.code());
        if let Some(mut m) = load(&dd, &nm) {
            if m.pid == pid {
                m.exit_code = code.or(Some(-1));
                let _ = save(&dd, &m);
            }
        }
    });
    Ok(json!({"name": name, "pid": pid, "log": meta.log}))
}

pub fn list(data_dir: &Path) -> Result<Value, String> {
    let mut out: Vec<Meta> = Vec::new();
    if let Ok(rd) = fs::read_dir(dir(data_dir)) {
        for e in rd.filter_map(|e| e.ok()) {
            let n = e.file_name().to_string_lossy().into_owned();
            if let Some(stem) = n.strip_suffix(".json") {
                if let Some(m) = load(data_dir, stem) {
                    out.push(m);
                }
            }
        }
    }
    out.sort_by(|a, b| a.name.cmp(&b.name));
    let arr: Vec<Value> = out
        .iter()
        .map(|m| {
            json!({
                "name": m.name, "pid": m.pid, "running": is_alive(m),
                "exit_code": m.exit_code, "started_at": m.started_at,
                "argv": m.argv, "cwd": m.cwd,
            })
        })
        .collect();
    Ok(json!({"sessions": arr}))
}

pub fn log_tail(data_dir: &Path, name: &str, tail_bytes: u64) -> Result<Value, String> {
    let m = load(data_dir, name).ok_or_else(|| format!("sesi '{name}' tidak ada"))?;
    let want = tail_bytes.clamp(1, 1_048_576);
    let mut f = File::open(&m.log).map_err(|e| format!("buka log: {e}"))?;
    let len = f.metadata().map(|x| x.len()).unwrap_or(0);
    let start = len.saturating_sub(want);
    f.seek(SeekFrom::Start(start)).map_err(|e| e.to_string())?;
    let mut buf = Vec::new();
    f.read_to_end(&mut buf).map_err(|e| e.to_string())?;
    Ok(json!({
        "name": name,
        "text": String::from_utf8_lossy(&buf),
        "truncated": start > 0,
        "log_bytes": len,
        "running": is_alive(&m),
    }))
}

/// Hentikan seluruh grup proses sesi (`setsid` membuat PGID = PID).
pub fn stop(data_dir: &Path, name: &str, force: bool) -> Result<Value, String> {
    let m = load(data_dir, name).ok_or_else(|| format!("sesi '{name}' tidak ada"))?;
    if !is_alive(&m) {
        return Ok(json!({"name": name, "stopped": false, "reason": "tidak sedang berjalan"}));
    }
    let sig = if force { libc::SIGKILL } else { libc::SIGTERM };
    if unsafe { libc::kill(-m.pid, sig) } != 0 {
        let e = std::io::Error::last_os_error();
        return Err(format!("kirim sinyal ke sesi '{name}': {e}"));
    }
    Ok(json!({"name": name, "stopped": true, "signal": sig}))
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::time::Duration;

    fn wait_until(mut f: impl FnMut() -> bool) -> bool {
        for _ in 0..100 {
            if f() {
                return true;
            }
            std::thread::sleep(Duration::from_millis(50));
        }
        false
    }

    #[test]
    fn nama_valid() {
        assert!(valid_name("web-1.dev"));
        assert!(!valid_name(""));
        assert!(!valid_name(".x"));
        assert!(!valid_name("a/b"));
        assert!(!valid_name(&"a".repeat(65)));
    }

    #[test]
    fn mulai_log_dan_selesai() {
        let d = tempfile::tempdir().unwrap();
        let argv = vec!["sh".to_string(), "-c".into(), "echo halo-sesi; echo galat >&2; exit 3".into()];
        start(d.path(), "t1", &argv, None, None).unwrap();
        assert!(wait_until(|| load(d.path(), "t1").and_then(|m| m.exit_code) == Some(3)));
        let l = log_tail(d.path(), "t1", 4096).unwrap();
        let t = l["text"].as_str().unwrap();
        assert!(t.contains("halo-sesi") && t.contains("galat"), "{t}");
        let ls = list(d.path()).unwrap();
        assert_eq!(ls["sessions"][0]["running"], false);
        assert_eq!(ls["sessions"][0]["exit_code"], 3);
    }

    #[test]
    fn berjalan_stop_dan_tolak_duplikat() {
        let d = tempfile::tempdir().unwrap();
        let argv = vec!["sh".to_string(), "-c".into(), "sleep 60 & sleep 60".into()];
        let r = start(d.path(), "lama", &argv, None, None).unwrap();
        let pid = r["pid"].as_i64().unwrap() as i32;
        let m = load(d.path(), "lama").unwrap();
        assert!(is_alive(&m));
        // sesi sendiri: pgid == pid
        assert_eq!(unsafe { libc::getpgid(pid) }, pid);
        assert!(start(d.path(), "lama", &argv, None, None).unwrap_err().contains("sudah berjalan"));
        let s = stop(d.path(), "lama", false).unwrap();
        assert_eq!(s["stopped"], true);
        assert!(wait_until(|| !is_alive(&m)));
        assert_eq!(stop(d.path(), "lama", false).unwrap()["stopped"], false);
        // setelah mati boleh start ulang
        let r2 = start(d.path(), "lama", &["true".to_string()], None, None).unwrap();
        assert_ne!(r2["pid"].as_i64().unwrap() as i32, pid);
    }

    #[test]
    fn cwd_dan_env() {
        let d = tempfile::tempdir().unwrap();
        let work = tempfile::tempdir().unwrap();
        let mut env = HashMap::new();
        env.insert("WM_X".to_string(), "nilai42".to_string());
        let argv = vec!["sh".to_string(), "-c".into(), "pwd; echo $WM_X".into()];
        start(d.path(), "e", &argv, work.path().to_str(), Some(&env)).unwrap();
        assert!(wait_until(|| load(d.path(), "e").and_then(|m| m.exit_code).is_some()));
        let t = log_tail(d.path(), "e", 4096).unwrap()["text"].as_str().unwrap().to_string();
        assert!(t.contains("nilai42"), "{t}");
        assert!(t.contains(work.path().file_name().unwrap().to_str().unwrap()), "{t}");
    }

    #[test]
    fn perintah_tidak_ada_gagal_dan_log_tail_terpotong() {
        let d = tempfile::tempdir().unwrap();
        assert!(start(d.path(), "x", &["/tidak/ada/bin".to_string()], None, None).is_err());
        let argv = vec!["sh".to_string(), "-c".into(), "head -c 5000 /dev/zero | tr '\\0' 'a'".into()];
        start(d.path(), "big", &argv, None, None).unwrap();
        assert!(wait_until(|| load(d.path(), "big").and_then(|m| m.exit_code).is_some()));
        let l = log_tail(d.path(), "big", 100).unwrap();
        assert_eq!(l["text"].as_str().unwrap().len(), 100);
        assert_eq!(l["truncated"], true);
        assert!(log_tail(d.path(), "nope", 10).is_err());
    }
}
