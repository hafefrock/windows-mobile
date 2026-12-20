//! Ekstraktor rootfs cepat: `.tar`, `.tar.gz`, `.tar.xz`, `.tar.zst` (format dideteksi dari
//! magic bytes, bukan ekstensi) dengan streaming — tidak ada berkas sementara.
//!
//! Perilaku khusus untuk filesystem Android:
//! - symlink dipertahankan apa adanya;
//! - *hardlink* diganti salinan berkas (hardlink sering ditolak di penyimpanan aplikasi);
//! - direktori diberi izin minimal `u+rwx` dan berkas `u+rw` agar rootfs tetap bisa dihapus
//!   dan dimodifikasi oleh aplikasi (izin asli dipalsukan oleh PRoot saat dijalankan);
//! - node perangkat, FIFO, dan sejenisnya dilewati.

use crate::util::{safe_join, ProgressFn, Throttle};
use serde_json::{json, Value};
use std::fs::{self, File};
use std::io::{BufReader, Read};
use std::os::unix::fs::PermissionsExt;
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicU64, Ordering};
use std::sync::Arc;
use tar::EntryType;

#[derive(Debug, PartialEq, Clone, Copy)]
pub enum Format {
    Tar,
    Gzip,
    Xz,
    Zstd,
}

pub fn detect_format(head: &[u8]) -> Format {
    if head.starts_with(&[0x1f, 0x8b]) {
        Format::Gzip
    } else if head.starts_with(&[0xfd, b'7', b'z', b'X', b'Z', 0x00]) {
        Format::Xz
    } else if head.starts_with(&[0x28, 0xb5, 0x2f, 0xfd]) {
        Format::Zstd
    } else {
        Format::Tar
    }
}

struct CountingReader<R> {
    inner: R,
    count: Arc<AtomicU64>,
}

impl<R: Read> Read for CountingReader<R> {
    fn read(&mut self, buf: &mut [u8]) -> std::io::Result<usize> {
        let n = self.inner.read(buf)?;
        self.count.fetch_add(n as u64, Ordering::Relaxed);
        Ok(n)
    }
}

#[derive(Default)]
struct Stats {
    files: u64,
    dirs: u64,
    symlinks: u64,
    hardlinks: u64,
    skipped: u64,
    failed: u64,
    errors: Vec<String>,
}

impl Stats {
    fn fail(&mut self, msg: String) {
        self.failed += 1;
        if self.errors.len() < 20 {
            self.errors.push(msg);
        }
    }
}

fn ensure_mode(path: &Path, add: u32) {
    if let Ok(m) = fs::metadata(path) {
        let mode = m.permissions().mode();
        if mode & add != add {
            let _ = fs::set_permissions(path, fs::Permissions::from_mode(mode | add));
        }
    }
}

pub fn extract(archive: &Path, dest: &Path, progress: ProgressFn) -> Result<Value, String> {
    let mut f = File::open(archive).map_err(|e| format!("buka {}: {e}", archive.display()))?;
    let total = f.metadata().map(|m| m.len()).unwrap_or(0);
    let mut head = [0u8; 8];
    let n = f.read(&mut head).map_err(|e| format!("baca {}: {e}", archive.display()))?;
    let format = detect_format(&head[..n]);
    drop(f);

    let f = File::open(archive).map_err(|e| format!("buka {}: {e}", archive.display()))?;
    let count = Arc::new(AtomicU64::new(0));
    let counted = BufReader::with_capacity(256 * 1024, CountingReader { inner: f, count: count.clone() });
    let reader: Box<dyn Read> = match format {
        Format::Tar => Box::new(counted),
        Format::Gzip => Box::new(flate2::read::MultiGzDecoder::new(counted)),
        Format::Xz => Box::new(xz2::read::XzDecoder::new_multi_decoder(counted)),
        Format::Zstd => Box::new(
            zstd::stream::read::Decoder::with_buffer(counted)
                .map_err(|e| format!("decoder zstd: {e}"))?,
        ),
    };

    fs::create_dir_all(dest).map_err(|e| format!("buat {}: {e}", dest.display()))?;
    let mut ar = tar::Archive::new(reader);
    ar.set_preserve_permissions(true);
    ar.set_preserve_mtime(true);
    ar.set_unpack_xattrs(false);
    ar.set_overwrite(true);

    let mut st = Stats::default();
    let mut th = Throttle::new(300);
    let entries = ar.entries().map_err(|e| format!("baca arsip: {e}"))?;
    for entry in entries {
        let mut entry = entry.map_err(|e| format!("arsip rusak/terpotong: {e}"))?;
        let kind = entry.header().entry_type();
        let rel: PathBuf = match entry.path() {
            Ok(p) => p.into_owned(),
            Err(e) => {
                st.fail(format!("path tidak valid: {e}"));
                continue;
            }
        };
        match kind {
            EntryType::Directory => match entry.unpack_in(dest) {
                Ok(true) => {
                    st.dirs += 1;
                    if let Some(p) = safe_join(dest, &rel) {
                        ensure_mode(&p, 0o700);
                    }
                }
                Ok(false) => st.skipped += 1,
                Err(e) => st.fail(format!("{}: {e}", rel.display())),
            },
            EntryType::Regular | EntryType::Continuous | EntryType::GNUSparse => {
                match entry.unpack_in(dest) {
                    Ok(true) => {
                        st.files += 1;
                        if let Some(p) = safe_join(dest, &rel) {
                            ensure_mode(&p, 0o600);
                        }
                    }
                    Ok(false) => st.skipped += 1,
                    Err(e) => st.fail(format!("{}: {e}", rel.display())),
                }
            }
            EntryType::Symlink => match entry.unpack_in(dest) {
                Ok(true) => st.symlinks += 1,
                Ok(false) => st.skipped += 1,
                Err(e) => st.fail(format!("{}: {e}", rel.display())),
            },
            EntryType::Link => {
                let target = entry.link_name().ok().flatten().map(|c| c.into_owned());
                let (Some(target), Some(to)) = (target, safe_join(dest, &rel)) else {
                    st.skipped += 1;
                    continue;
                };
                let Some(from) = safe_join(dest, &target) else {
                    st.skipped += 1;
                    continue;
                };
                if let Some(parent) = to.parent() {
                    let _ = fs::create_dir_all(parent);
                }
                let _ = fs::remove_file(&to);
                match fs::copy(&from, &to) {
                    Ok(_) => {
                        st.hardlinks += 1;
                        ensure_mode(&to, 0o600);
                    }
                    Err(e) => st.fail(format!("hardlink {} -> {}: {e}", rel.display(), target.display())),
                }
            }
            _ => st.skipped += 1,
        }
        if th.ready() {
            progress(count.load(Ordering::Relaxed), total);
        }
    }
    progress(total, total);

    Ok(json!({
        "dest": dest.to_string_lossy(),
        "format": format!("{:?}", format).to_lowercase(),
        "files": st.files,
        "dirs": st.dirs,
        "symlinks": st.symlinks,
        "hardlinks_copied": st.hardlinks,
        "skipped": st.skipped,
        "failed": st.failed,
        "errors": st.errors,
    }))
}

#[cfg(test)]
pub(crate) mod tests {
    use super::*;
    use std::io::Write;
    use std::os::unix::fs::symlink;

    /// Bangun arsip tar uji berisi: dir 0555, berkas, symlink, hardlink, entri `..` berbahaya.
    pub fn sample_tar() -> Vec<u8> {
        let mut b = tar::Builder::new(Vec::new());
        let mut h = tar::Header::new_gnu();
        h.set_entry_type(EntryType::Directory);
        h.set_mode(0o555);
        h.set_size(0);
        b.append_data(&mut h, "etc/", std::io::empty()).unwrap();

        let mut h = tar::Header::new_gnu();
        h.set_mode(0o444);
        h.set_size(5);
        b.append_data(&mut h, "etc/hostname", &b"halo\n"[..]).unwrap();

        let mut h = tar::Header::new_gnu();
        h.set_mode(0o755);
        h.set_size(3);
        b.append_data(&mut h, "bin/sh", &b"#!x"[..]).unwrap();

        let mut h = tar::Header::new_gnu();
        h.set_entry_type(EntryType::Symlink);
        h.set_size(0);
        b.append_link(&mut h, "bin/bash", "sh").unwrap();

        let mut h = tar::Header::new_gnu();
        h.set_entry_type(EntryType::Link);
        h.set_size(0);
        b.append_link(&mut h, "bin/dash", "bin/sh").unwrap();

        let mut h = tar::Header::new_gnu();
        h.set_entry_type(EntryType::Fifo);
        h.set_size(0);
        b.append_data(&mut h, "run/fifo", std::io::empty()).unwrap();
        b.into_inner().unwrap()
    }

    fn check_tree(root: &Path, r: &Value) {
        assert_eq!(fs::read_to_string(root.join("etc/hostname")).unwrap(), "halo\n");
        assert!(fs::symlink_metadata(root.join("bin/bash")).unwrap().file_type().is_symlink());
        assert_eq!(fs::read_link(root.join("bin/bash")).unwrap(), PathBuf::from("sh"));
        assert_eq!(fs::read(root.join("bin/dash")).unwrap(), b"#!x");
        assert_eq!(fs::metadata(root.join("bin/sh")).unwrap().permissions().mode() & 0o111, 0o111);
        // dir 0555 dipaksa jadi bisa ditulis pemilik, berkas 0444 jadi bisa ditulis pemilik.
        assert_eq!(fs::metadata(root.join("etc")).unwrap().permissions().mode() & 0o700, 0o700);
        assert_eq!(fs::metadata(root.join("etc/hostname")).unwrap().permissions().mode() & 0o600, 0o600);
        assert_eq!(r["hardlinks_copied"], 1);
        assert_eq!(r["symlinks"], 1);
        assert_eq!(r["skipped"], 1);
        assert_eq!(r["failed"], 0);
    }

    #[test]
    fn deteksi_format() {
        assert_eq!(detect_format(&[0x1f, 0x8b, 8]), Format::Gzip);
        assert_eq!(detect_format(&[0xfd, b'7', b'z', b'X', b'Z', 0]), Format::Xz);
        assert_eq!(detect_format(&[0x28, 0xb5, 0x2f, 0xfd, 1]), Format::Zstd);
        assert_eq!(detect_format(b"hello"), Format::Tar);
    }

    #[test]
    fn ekstrak_semua_format() {
        let raw = sample_tar();
        let gz = {
            let mut e = flate2::write::GzEncoder::new(Vec::new(), flate2::Compression::fast());
            e.write_all(&raw).unwrap();
            e.finish().unwrap()
        };
        let xz = {
            let mut e = xz2::write::XzEncoder::new(Vec::new(), 1);
            e.write_all(&raw).unwrap();
            e.finish().unwrap()
        };
        let zs = zstd::stream::encode_all(&raw[..], 1).unwrap();
        for (name, data) in [("a.tar", raw), ("a.tar.gz", gz), ("a.tar.xz", xz), ("a.tar.zst", zs)] {
            let d = tempfile::tempdir().unwrap();
            let ar = d.path().join(name);
            fs::write(&ar, data).unwrap();
            let out = d.path().join("root");
            let r = extract(&ar, &out, &|_, _| {}).unwrap_or_else(|e| panic!("{name}: {e}"));
            check_tree(&out, &r);
            // kebersihan: bisa dihapus walau ada dir tanpa izin tulis awalnya
            crate::util::force_remove(&out).unwrap();
        }
    }

    #[test]
    fn path_berbahaya_tidak_keluar_dest() {
        let mut b = tar::Builder::new(Vec::new());
        let mut h = tar::Header::new_gnu();
        h.set_mode(0o644);
        h.set_size(1);
        // tulis path mentah berisi ".." (append_data menolak, jadi isi header manual)
        let name = b"../../evil.txt";
        h.as_old_mut().name[..name.len()].copy_from_slice(name);
        h.set_cksum();
        b.append(&h, &b"x"[..]).unwrap();
        let raw = b.into_inner().unwrap();
        let d = tempfile::tempdir().unwrap();
        let ar = d.path().join("e.tar");
        fs::write(&ar, raw).unwrap();
        let out = d.path().join("a/b/root");
        let r = extract(&ar, &out, &|_, _| {}).unwrap();
        assert_eq!(r["skipped"], 1);
        assert!(!d.path().join("a/evil.txt").exists());
        assert!(!d.path().join("evil.txt").exists());
    }

    #[test]
    fn arsip_terpotong_gagal() {
        let raw = sample_tar();
        let gz = {
            let mut e = flate2::write::GzEncoder::new(Vec::new(), flate2::Compression::fast());
            e.write_all(&raw).unwrap();
            e.finish().unwrap()
        };
        let d = tempfile::tempdir().unwrap();
        let ar = d.path().join("t.tar.gz");
        fs::write(&ar, &gz[..gz.len() / 2]).unwrap();
        assert!(extract(&ar, &d.path().join("o"), &|_, _| {}).is_err());
    }

    #[allow(dead_code)]
    fn _pakai_symlink() {
        let _ = symlink::<&str, &str>;
    }
}
