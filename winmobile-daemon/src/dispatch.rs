//! Memetakan [`Request`] ke fungsi modul. Sinkron (dijalankan di thread blocking oleh server),
//! sehingga mudah diuji tanpa socket.

use crate::protocol::Request;
use crate::{download, extract, procs, sessions, snapshot};
use serde_json::{json, Value};
use std::path::{Path, PathBuf};

/// Konteks per-permintaan. `progress(stage, done, total)` boleh dipanggil dari thread mana pun.
pub struct Ctx<'a> {
    pub data_dir: PathBuf,
    pub progress: &'a (dyn Fn(&str, u64, u64) + Sync),
}

pub fn handle(req: Request, ctx: &Ctx) -> Result<Value, String> {
    match req {
        Request::Ping => Ok(json!({
            "version": crate::version(),
            "pid": std::process::id(),
            "data_dir": ctx.data_dir.to_string_lossy(),
        })),
        // Shutdown ditangani server (perlu menghentikan loop accept).
        Request::Shutdown => Ok(json!({"shutdown": true})),
        Request::Download { url, dest, sha256 } => {
            let p = |d, t| (ctx.progress)("download", d, t);
            download::download(&url, Path::new(&dest), sha256.as_deref(), &p)
        }
        Request::Extract { archive, dest } => {
            let p = |d, t| (ctx.progress)("extract", d, t);
            extract::extract(Path::new(&archive), Path::new(&dest), &p)
        }
        Request::SnapshotCreate { rootfs, out } => {
            let p = |d, t| (ctx.progress)("snapshot", d, t);
            snapshot::create(Path::new(&rootfs), Path::new(&out), &p)
        }
        Request::SnapshotRestore { archive, rootfs } => {
            let p = |d, t| (ctx.progress)("restore", d, t);
            snapshot::restore(Path::new(&archive), Path::new(&rootfs), &p)
        }
        Request::SnapshotList { dir } => snapshot::list(Path::new(&dir)),
        Request::Ps { root_pid, sample_ms } => Ok(procs::ps(root_pid, sample_ms.unwrap_or(400))),
        Request::Kill { pid, signal, tree } => {
            procs::kill(pid, signal.as_deref().unwrap_or("TERM"), tree.unwrap_or(false))
        }
        Request::SessionStart { name, argv, cwd, env } => {
            sessions::start(&ctx.data_dir, &name, &argv, cwd.as_deref(), env.as_ref())
        }
        Request::SessionList => sessions::list(&ctx.data_dir),
        Request::SessionLog { name, tail_bytes } => {
            sessions::log_tail(&ctx.data_dir, &name, tail_bytes.unwrap_or(16 * 1024))
        }
        Request::SessionStop { name, force } => {
            sessions::stop(&ctx.data_dir, &name, force.unwrap_or(false))
        }
    }
}
