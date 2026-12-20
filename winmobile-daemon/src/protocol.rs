//! Protokol IPC: satu objek JSON per baris (`\n`), di kedua arah.
//!
//! Permintaan : `{"id": 7, "cmd": "download", "url": "...", "dest": "...", "sha256": "..."}`
//! Progres    : `{"id": 7, "type": "progress", "stage": "download", "done": 10, "total": 100}`
//! Hasil akhir: `{"id": 7, "type": "result", "ok": true, "data": {...}}`
//!              `{"id": 7, "type": "result", "ok": false, "error": "pesan"}`
//!
//! Setiap permintaan selalu diakhiri tepat satu pesan `result`; pesan `progress` opsional.

use serde::Deserialize;
use serde_json::{json, Value};
use std::collections::HashMap;

#[derive(Debug, Deserialize)]
pub struct Envelope {
    pub id: u64,
    #[serde(flatten)]
    pub req: Request,
}

#[derive(Debug, Deserialize, PartialEq)]
#[serde(tag = "cmd", rename_all = "snake_case")]
pub enum Request {
    Ping,
    Shutdown,
    Download {
        url: String,
        dest: String,
        sha256: Option<String>,
    },
    Extract {
        archive: String,
        dest: String,
    },
    SnapshotCreate {
        rootfs: String,
        out: String,
    },
    SnapshotRestore {
        archive: String,
        rootfs: String,
    },
    SnapshotList {
        dir: String,
    },
    Ps {
        root_pid: Option<i32>,
        sample_ms: Option<u64>,
    },
    Kill {
        pid: i32,
        signal: Option<String>,
        tree: Option<bool>,
    },
    SessionStart {
        name: String,
        argv: Vec<String>,
        cwd: Option<String>,
        env: Option<HashMap<String, String>>,
    },
    SessionList,
    SessionLog {
        name: String,
        tail_bytes: Option<u64>,
    },
    SessionStop {
        name: String,
        force: Option<bool>,
    },
}

pub fn progress_line(id: u64, stage: &str, done: u64, total: u64) -> String {
    json!({"id": id, "type": "progress", "stage": stage, "done": done, "total": total}).to_string()
}

pub fn ok_line(id: u64, data: Value) -> String {
    json!({"id": id, "type": "result", "ok": true, "data": data}).to_string()
}

pub fn err_line(id: u64, error: &str) -> String {
    json!({"id": id, "type": "result", "ok": false, "error": error}).to_string()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parse_ping() {
        let e: Envelope = serde_json::from_str(r#"{"id":3,"cmd":"ping"}"#).unwrap();
        assert_eq!(e.id, 3);
        assert_eq!(e.req, Request::Ping);
    }

    #[test]
    fn parse_download_dengan_opsional() {
        let e: Envelope =
            serde_json::from_str(r#"{"id":1,"cmd":"download","url":"http://x/y","dest":"/d"}"#)
                .unwrap();
        assert_eq!(
            e.req,
            Request::Download { url: "http://x/y".into(), dest: "/d".into(), sha256: None }
        );
    }

    #[test]
    fn parse_session_start() {
        let e: Envelope = serde_json::from_str(
            r#"{"id":2,"cmd":"session_start","name":"web","argv":["python3","-m","http.server"],"env":{"A":"1"}}"#,
        )
        .unwrap();
        match e.req {
            Request::SessionStart { name, argv, cwd, env } => {
                assert_eq!(name, "web");
                assert_eq!(argv.len(), 3);
                assert!(cwd.is_none());
                assert_eq!(env.unwrap()["A"], "1");
            }
            _ => panic!("salah varian"),
        }
    }

    #[test]
    fn perintah_tidak_dikenal_gagal() {
        assert!(serde_json::from_str::<Envelope>(r#"{"id":1,"cmd":"terbang"}"#).is_err());
    }

    #[test]
    fn baris_hasil_valid_json() {
        let v: Value = serde_json::from_str(&ok_line(5, json!({"a": 1}))).unwrap();
        assert_eq!(v["id"], 5);
        assert_eq!(v["ok"], true);
        let v: Value = serde_json::from_str(&err_line(6, "gagal")).unwrap();
        assert_eq!(v["ok"], false);
        assert_eq!(v["error"], "gagal");
    }
}
