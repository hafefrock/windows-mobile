//! Snapshot / backup / restore rootfs sebagai arsip `.tar.zst`.
//!
//! - `create`: menelusuri rootfs, menyimpan symlink apa adanya (tidak diikuti), melewati
//!   isi `proc`, `sys`, `dev`, `run`, `tmp` (direktorinya tetap disimpan, kosong), dan
//!   melewati berkas yang tak terbaca/soket/FIFO (dihitung di `skipped`).
//! - `restore`: mengekstrak ke `<rootfs>.restoring`, lalu menukar dengan rootfs lama
//!   (rootfs lama baru dihapus setelah penukaran berhasil, jadi kegagalan di tengah jalan
//!   tidak merusak rootfs yang sedang ada).

use crate::extract;
use crate::util::{force_remove, ProgressFn, Throttle};
use serde_json::{json, Value};
use std::ffi::OsString;
use std::fs::{self, File};
use std::io::BufWriter;
use std::path::{Path, PathBuf};
use std::time::UNIX_EPOCH;

const EXCLUDED_CONTENTS: &[&str] = &["proc", "sys", "dev", "run", "tmp"];

fn with_suffix(p: &Path, suffix: &str) -> PathBuf {
    let mut s: OsString = p.as_os_str().to_owned();
    s.push(suffix);
    PathBuf::from(s)
}

struct Walk<'a, W: std::io::Write> {
    builder: tar::Builder<W>,
    files: u64,
    skipped: u64,
    errors: Vec<String>,
    th: Throttle,
    progress: ProgressFn<'a>,
}

impl<W: std::io::Write> Walk<'_, W> {
    fn skip(&mut self, msg: String) {
        self.skipped += 1;
        if self.errors.len() < 20 {
            self.errors.push(msg);
        }
    }

    fn walk(&mut self, dir: &Path, rel: &Path, top_level: bool) {
        let rd = match fs::read_dir(dir) {
            Ok(r) => r,
            Err(e) => return self.skip(format!("{}: {e}", dir.display())),
        };
        let mut items: Vec<_> = rd.filter_map(|e| e.ok()).collect();
        items.sort_by_key(|e| e.file_name());
        for item in items {
            let name = item.file_name();
            let path = item.path();
            let rel_path = rel.join(&name);
            let meta = match fs::symlink_metadata(&path) {
                Ok(m) => m,
                Err(e) => {
                    self.skip(format!("{}: {e}", path.display()));
                    continue;
                }
            };
            let ft = meta.file_type();
            if ft.is_dir() {
                if let Err(e) = self.builder.append_dir(&rel_path, &path) {
                    self.skip(format!("{}: {e}", path.display()));
                    continue;
                }
                let excluded = top_level && EXCLUDED_CONTENTS.iter().any(|x| name == *x);
                if !excluded {
                    self.walk(&path, &rel_path, false);
                }
            } else if ft.is_file() || ft.is_symlink() {
                match self.builder.append_path_with_name(&path, &rel_path) {
                    Ok(()) => {
                        self.files += 1;
                        if self.th.ready() {
                            (self.progress)(self.files, 0);
                        }
                    }
                    Err(e) => self.skip(format!("{}: {e}", path.display())),
                }
            } else {
                self.skipped += 1; // soket / FIFO / node perangkat
            }
        }
    }
}

pub fn create(rootfs: &Path, out: &Path, progress: ProgressFn) -> Result<Value, String> {
    if !rootfs.is_dir() {
        return Err(format!("rootfs tidak ditemukan: {}", rootfs.display()));
    }
    if let Some(parent) = out.parent() {
        fs::create_dir_all(parent).map_err(|e| format!("buat {}: {e}", parent.display()))?;
    }
    let part = with_suffix(out, ".part");
    let file = File::create(&part).map_err(|e| format!("buat {}: {e}", part.display()))?;
    let enc = zstd::stream::write::Encoder::new(BufWriter::new(file), 3)
        .map_err(|e| format!("encoder zstd: {e}"))?;
    let mut builder = tar::Builder::new(enc);
    builder.follow_symlinks(false);
    let mut w = Walk {
        builder,
        files: 0,
        skipped: 0,
        errors: Vec::new(),
        th: Throttle::new(300),
        progress,
    };
    w.walk(rootfs, Path::new(""), true);
    let (files, skipped, errors) = (w.files, w.skipped, std::mem::take(&mut w.errors));
    let finish = (|| -> std::io::Result<()> {
        let enc = w.builder.into_inner()?;
        let mut bw = enc.finish()?;
        std::io::Write::flush(&mut bw)?;
        bw.into_inner().map_err(|e| e.into_error())?.sync_all()
    })();
    if let Err(e) = finish {
        let _ = fs::remove_file(&part);
        return Err(format!("selesaikan arsip: {e}"));
    }
    fs::rename(&part, out).map_err(|e| format!("pindahkan ke {}: {e}", out.display()))?;
    let bytes = fs::metadata(out).map(|m| m.len()).unwrap_or(0);
    progress(files, files);
    Ok(json!({
        "path": out.to_string_lossy(),
        "bytes": bytes,
        "files": files,
        "skipped": skipped,
        "errors": errors,
    }))
}

pub fn restore(archive: &Path, rootfs: &Path, progress: ProgressFn) -> Result<Value, String> {
    if !archive.is_file() {
        return Err(format!("arsip tidak ditemukan: {}", archive.display()));
    }
    let staging = with_suffix(rootfs, ".restoring");
    let old = with_suffix(rootfs, ".old");
    force_remove(&staging).map_err(|e| format!("bersihkan {}: {e}", staging.display()))?;
    force_remove(&old).map_err(|e| format!("bersihkan {}: {e}", old.display()))?;

    let summary = match extract::extract(archive, &staging, progress) {
        Ok(v) => v,
        Err(e) => {
            let _ = force_remove(&staging);
            return Err(e);
        }
    };
    if summary["failed"].as_u64().unwrap_or(0) > 0 {
        let _ = force_remove(&staging);
        return Err(format!("restore dibatalkan, ada entri gagal diekstrak: {}", summary["errors"]));
    }
    let had_old = rootfs.exists();
    if had_old {
        fs::rename(rootfs, &old).map_err(|e| format!("pindahkan rootfs lama: {e}"))?;
    }
    if let Err(e) = fs::rename(&staging, rootfs) {
        if had_old {
            let _ = fs::rename(&old, rootfs);
        }
        let _ = force_remove(&staging);
        return Err(format!("pasang rootfs hasil restore: {e}"));
    }
    let old_removed = force_remove(&old).is_ok();
    Ok(json!({
        "rootfs": rootfs.to_string_lossy(),
        "files": summary["files"],
        "symlinks": summary["symlinks"],
        "replaced_existing": had_old,
        "old_removed": old_removed,
    }))
}

pub fn list(dir: &Path) -> Result<Value, String> {
    let rd = match fs::read_dir(dir) {
        Ok(r) => r,
        Err(e) if e.kind() == std::io::ErrorKind::NotFound => return Ok(json!({"snapshots": []})),
        Err(e) => return Err(format!("baca {}: {e}", dir.display())),
    };
    let mut v: Vec<(u64, Value)> = Vec::new();
    for e in rd.filter_map(|e| e.ok()) {
        let name = e.file_name().to_string_lossy().into_owned();
        if !name.ends_with(".tar.zst") {
            continue;
        }
        let Ok(m) = e.metadata() else { continue };
        let mtime = m.modified().ok().and_then(|t| t.duration_since(UNIX_EPOCH).ok()).map(|d| d.as_secs()).unwrap_or(0);
        v.push((mtime, json!({"name": name, "path": e.path().to_string_lossy(), "bytes": m.len(), "mtime": mtime})));
    }
    v.sort_by(|a, b| b.0.cmp(&a.0));
    Ok(json!({"snapshots": v.into_iter().map(|x| x.1).collect::<Vec<_>>()}))
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::os::unix::fs::{symlink, PermissionsExt};

    fn make_rootfs(root: &Path) {
        fs::create_dir_all(root.join("bin")).unwrap();
        fs::create_dir_all(root.join("etc")).unwrap();
        fs::create_dir_all(root.join("proc")).unwrap();
        fs::create_dir_all(root.join("tmp")).unwrap();
        fs::write(root.join("bin/sh"), b"#!sh").unwrap();
        fs::set_permissions(root.join("bin/sh"), fs::Permissions::from_mode(0o755)).unwrap();
        fs::write(root.join("etc/hostname"), b"phone\n").unwrap();
        fs::write(root.join("proc/zzz"), b"jangan ikut").unwrap();
        fs::write(root.join("tmp/sampah"), b"jangan ikut").unwrap();
        symlink("sh", root.join("bin/bash")).unwrap();
        symlink("/nonexistent/absolut", root.join("etc/rusak")).unwrap();
    }

    #[test]
    fn snapshot_create_lalu_restore_menggantikan_rootfs() {
        let d = tempfile::tempdir().unwrap();
        let root = d.path().join("rootfs");
        make_rootfs(&root);
        let snap = d.path().join("snaps/s1.tar.zst");
        let r = create(&root, &snap, &|_, _| {}).unwrap();
        assert!(r["bytes"].as_u64().unwrap() > 0);
        assert_eq!(r["skipped"], 0);

        // ubah rootfs, lalu restore harus mengembalikan keadaan snapshot
        fs::write(root.join("etc/hostname"), b"berubah\n").unwrap();
        fs::write(root.join("etc/baru"), b"x").unwrap();
        let rr = restore(&snap, &root, &|_, _| {}).unwrap();
        assert_eq!(rr["replaced_existing"], true);
        assert_eq!(fs::read_to_string(root.join("etc/hostname")).unwrap(), "phone\n");
        assert!(!root.join("etc/baru").exists());
        assert!(!root.join("proc/zzz").exists());
        assert!(!root.join("tmp/sampah").exists());
        assert!(root.join("proc").is_dir() && root.join("tmp").is_dir());
        assert_eq!(fs::read_link(root.join("bin/bash")).unwrap(), PathBuf::from("sh"));
        assert_eq!(fs::read_link(root.join("etc/rusak")).unwrap(), PathBuf::from("/nonexistent/absolut"));
        assert_eq!(fs::metadata(root.join("bin/sh")).unwrap().permissions().mode() & 0o777, 0o755);
        assert!(!with_suffix(&root, ".old").exists());
        assert!(!with_suffix(&root, ".restoring").exists());
    }

    #[test]
    fn restore_ke_lokasi_baru() {
        let d = tempfile::tempdir().unwrap();
        let root = d.path().join("rootfs");
        make_rootfs(&root);
        let snap = d.path().join("s.tar.zst");
        create(&root, &snap, &|_, _| {}).unwrap();
        let target = d.path().join("klon");
        let rr = restore(&snap, &target, &|_, _| {}).unwrap();
        assert_eq!(rr["replaced_existing"], false);
        assert!(target.join("etc/hostname").is_file());
    }

    #[test]
    fn restore_arsip_rusak_tidak_menyentuh_rootfs() {
        let d = tempfile::tempdir().unwrap();
        let root = d.path().join("rootfs");
        make_rootfs(&root);
        let bad = d.path().join("bad.tar.zst");
        fs::write(&bad, b"bukan arsip zstd sama sekali").unwrap();
        assert!(restore(&bad, &root, &|_, _| {}).is_err());
        assert_eq!(fs::read_to_string(root.join("etc/hostname")).unwrap(), "phone\n");
        assert!(!with_suffix(&root, ".restoring").exists());
    }

    #[test]
    fn create_rootfs_tidak_ada() {
        let d = tempfile::tempdir().unwrap();
        assert!(create(&d.path().join("nope"), &d.path().join("o.tar.zst"), &|_, _| {}).is_err());
    }

    #[test]
    fn daftar_snapshot() {
        let d = tempfile::tempdir().unwrap();
        fs::write(d.path().join("a.tar.zst"), b"1").unwrap();
        fs::write(d.path().join("b.txt"), b"2").unwrap();
        let v = list(d.path()).unwrap();
        let arr = v["snapshots"].as_array().unwrap();
        assert_eq!(arr.len(), 1);
        assert_eq!(arr[0]["name"], "a.tar.zst");
        assert_eq!(list(&d.path().join("tidak-ada")).unwrap()["snapshots"].as_array().unwrap().len(), 0);
    }
}
