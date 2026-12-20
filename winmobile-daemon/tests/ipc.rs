//! Uji integrasi: jalankan server sungguhan di socket sementara dan bicara JSON per baris.

use serde_json::{json, Value};
use std::io::{BufRead, BufReader, Write};
use std::os::unix::net::UnixStream;
use std::path::Path;
use std::sync::Arc;
use std::time::Duration;
use tokio::sync::Notify;

struct Client {
    w: UnixStream,
    r: BufReader<UnixStream>,
}

impl Client {
    fn connect(sock: &Path) -> Client {
        let s = UnixStream::connect(sock).unwrap();
        s.set_read_timeout(Some(Duration::from_secs(20))).unwrap();
        Client { w: s.try_clone().unwrap(), r: BufReader::new(s) }
    }
    /// Kirim permintaan, kembalikan (daftar progres, hasil akhir).
    fn call(&mut self, req: Value) -> (Vec<Value>, Value) {
        writeln!(self.w, "{}", req).unwrap();
        let id = req["id"].as_u64().unwrap();
        let mut progress = Vec::new();
        loop {
            let mut line = String::new();
            assert!(self.r.read_line(&mut line).unwrap() > 0, "koneksi tertutup");
            let v: Value = serde_json::from_str(&line).unwrap();
            assert_eq!(v["id"], id);
            if v["type"] == "progress" {
                progress.push(v);
            } else {
                return (progress, v);
            }
        }
    }
}

fn start_server(dir: &Path) -> (std::thread::JoinHandle<()>, std::path::PathBuf) {
    let sock = dir.join("run/d.sock");
    let data = dir.join("data");
    let (s2, d2) = (sock.clone(), data);
    let ready = Arc::new(Notify::new());
    let r2 = ready.clone();
    let h = std::thread::spawn(move || {
        let rt = tokio::runtime::Builder::new_multi_thread().worker_threads(2).enable_all().build().unwrap();
        rt.block_on(async move {
            let srv = tokio::spawn(winmobile_daemon::server::serve_with_ready(s2, d2, Some(r2)));
            let _ = srv.await;
        });
    });
    // tunggu socket muncul
    for _ in 0..100 {
        if sock.exists() {
            break;
        }
        std::thread::sleep(Duration::from_millis(30));
    }
    let _ = ready;
    (h, sock)
}

#[test]
fn alur_lengkap_lewat_socket() {
    let d = tempfile::tempdir().unwrap();
    let (h, sock) = start_server(d.path());
    let mut c = Client::connect(&sock);

    // ping
    let (_, r) = c.call(json!({"id": 1, "cmd": "ping"}));
    assert_eq!(r["ok"], true);
    assert_eq!(r["data"]["version"], winmobile_daemon::version());

    // permintaan rusak -> galat dengan id terselamatkan, koneksi tetap hidup
    writeln!(c.w, r#"{{"id": 9, "cmd": "terbang"}}"#).unwrap();
    let mut line = String::new();
    c.r.read_line(&mut line).unwrap();
    let v: Value = serde_json::from_str(&line).unwrap();
    assert_eq!((v["id"].as_u64(), v["ok"].as_bool()), (Some(9), Some(false)));

    // buat rootfs kecil -> snapshot -> ubah -> restore lewat IPC
    let root = d.path().join("rootfs");
    std::fs::create_dir_all(root.join("etc")).unwrap();
    std::fs::write(root.join("etc/hostname"), "asli\n").unwrap();
    let snap = d.path().join("snap/a.tar.zst");
    let (_, r) = c.call(json!({"id": 2, "cmd": "snapshot_create", "rootfs": root, "out": snap}));
    assert_eq!(r["ok"], true, "{r}");
    std::fs::write(root.join("etc/hostname"), "rusak\n").unwrap();
    let (_, r) = c.call(json!({"id": 3, "cmd": "snapshot_restore", "archive": snap, "rootfs": root}));
    assert_eq!(r["ok"], true, "{r}");
    assert_eq!(std::fs::read_to_string(root.join("etc/hostname")).unwrap(), "asli\n");
    let (_, r) = c.call(json!({"id": 4, "cmd": "snapshot_list", "dir": snap.parent().unwrap()}));
    assert_eq!(r["data"]["snapshots"].as_array().unwrap().len(), 1);

    // ekstrak arsip yang sama ke tempat lain, dengan progres final
    let out = d.path().join("hasil");
    let (prog, r) = c.call(json!({"id": 5, "cmd": "extract", "archive": snap, "dest": out}));
    assert_eq!(r["ok"], true, "{r}");
    assert!(!prog.is_empty());
    assert_eq!(prog.last().unwrap()["stage"], "extract");
    assert!(out.join("etc/hostname").is_file());

    // sesi latar belakang
    let (_, r) = c.call(json!({"id": 6, "cmd": "session_start", "name": "s", "argv": ["sh", "-c", "echo hidup; sleep 30"]}));
    assert_eq!(r["ok"], true, "{r}");
    let pid = r["data"]["pid"].as_i64().unwrap();
    std::thread::sleep(Duration::from_millis(300));
    let (_, r) = c.call(json!({"id": 7, "cmd": "session_log", "name": "s"}));
    assert!(r["data"]["text"].as_str().unwrap().contains("hidup"));
    let (_, r) = c.call(json!({"id": 8, "cmd": "ps", "root_pid": pid, "sample_ms": 100}));
    assert!(r["data"]["processes"].as_array().unwrap().iter().any(|p| p["pid"] == pid));
    let (_, r) = c.call(json!({"id": 10, "cmd": "session_stop", "name": "s", "force": true}));
    assert_eq!(r["data"]["stopped"], true);

    // shutdown -> socket dihapus, thread server selesai
    let (_, r) = c.call(json!({"id": 11, "cmd": "shutdown"}));
    assert_eq!(r["ok"], true);
    h.join().unwrap();
    assert!(!sock.exists());
}

#[test]
fn banyak_permintaan_paralel_satu_koneksi() {
    let d = tempfile::tempdir().unwrap();
    let (h, sock) = start_server(d.path());
    let mut c = Client::connect(&sock);
    for id in 1..=20u64 {
        writeln!(c.w, "{}", json!({"id": id, "cmd": "ping"})).unwrap();
    }
    let mut seen = std::collections::BTreeSet::new();
    while seen.len() < 20 {
        let mut line = String::new();
        c.r.read_line(&mut line).unwrap();
        let v: Value = serde_json::from_str(&line).unwrap();
        assert_eq!(v["ok"], true);
        seen.insert(v["id"].as_u64().unwrap());
    }
    c.call(json!({"id": 99, "cmd": "shutdown"}));
    h.join().unwrap();
}
