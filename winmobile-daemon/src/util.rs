//! Utilitas bersama: hash SHA-256, throttle progres, hapus paksa direktori.

use sha2::{Digest, Sha256};
use std::fs;
use std::io::Read;
use std::os::unix::fs::PermissionsExt;
use std::path::{Component, Path, PathBuf};
use std::time::{Duration, Instant};

/// Callback progres: `(done, total)`; `total == 0` berarti tidak diketahui.
pub type ProgressFn<'a> = &'a (dyn Fn(u64, u64) + Sync);

pub fn to_hex(bytes: &[u8]) -> String {
    let mut s = String::with_capacity(bytes.len() * 2);
    for b in bytes {
        s.push_str(&format!("{:02x}", b));
    }
    s
}

pub fn sha256_file(path: &Path, progress: ProgressFn) -> Result<String, String> {
    let mut f = fs::File::open(path).map_err(|e| format!("buka {}: {e}", path.display()))?;
    let total = f.metadata().map(|m| m.len()).unwrap_or(0);
    let mut h = Sha256::new();
    let mut buf = vec![0u8; 256 * 1024];
    let mut done = 0u64;
    let mut th = Throttle::new(250);
    loop {
        let n = f.read(&mut buf).map_err(|e| format!("baca {}: {e}", path.display()))?;
        if n == 0 {
            break;
        }
        h.update(&buf[..n]);
        done += n as u64;
        if th.ready() {
            progress(done, total);
        }
    }
    progress(done, total);
    Ok(to_hex(&h.finalize()))
}

/// Normalisasi dan validasi SHA-256 heksadesimal (64 karakter).
pub fn normalize_sha256(s: &str) -> Result<String, String> {
    let t = s.trim().to_ascii_lowercase();
    if t.len() == 64 && t.bytes().all(|b| b.is_ascii_hexdigit()) {
        Ok(t)
    } else {
        Err("sha256 harus 64 karakter heksadesimal".into())
    }
}

/// Pembatas frekuensi progres.
pub struct Throttle {
    last: Instant,
    every: Duration,
}

impl Throttle {
    pub fn new(ms: u64) -> Self {
        let every = Duration::from_millis(ms);
        Throttle { last: Instant::now() - every, every }
    }
    pub fn ready(&mut self) -> bool {
        if self.last.elapsed() >= self.every {
            self.last = Instant::now();
            true
        } else {
            false
        }
    }
}

/// Gabungkan `rel` ke `base` tanpa boleh keluar dari `base` (tolak `..`; abaikan `/` awal).
pub fn safe_join(base: &Path, rel: &Path) -> Option<PathBuf> {
    let mut out = base.to_path_buf();
    for c in rel.components() {
        match c {
            Component::Normal(p) => out.push(p),
            Component::CurDir | Component::RootDir => {}
            _ => return None,
        }
    }
    Some(out)
}

/// Hapus direktori/berkas, termasuk yang izinnya terlalu ketat (mode 0555 dst.).
pub fn force_remove(path: &Path) -> std::io::Result<()> {
    let meta = match fs::symlink_metadata(path) {
        Ok(m) => m,
        Err(e) if e.kind() == std::io::ErrorKind::NotFound => return Ok(()),
        Err(e) => return Err(e),
    };
    if meta.is_dir() {
        let _ = fs::set_permissions(path, fs::Permissions::from_mode(0o700));
        for entry in fs::read_dir(path)? {
            force_remove(&entry?.path())?;
        }
        fs::remove_dir(path)
    } else {
        fs::remove_file(path)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn hex_dan_normalisasi() {
        assert_eq!(to_hex(&[0, 15, 255]), "000fff");
        assert!(normalize_sha256(&"AB".repeat(32)).is_ok());
        assert!(normalize_sha256("abc").is_err());
        assert!(normalize_sha256(&"zz".repeat(32)).is_err());
    }

    #[test]
    fn sha256_string_kosong() {
        let d = tempfile::tempdir().unwrap();
        let p = d.path().join("k");
        fs::write(&p, b"").unwrap();
        let h = sha256_file(&p, &|_, _| {}).unwrap();
        assert_eq!(h, "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855");
    }

    #[test]
    fn safe_join_menolak_keluar() {
        let b = Path::new("/a/b");
        assert_eq!(safe_join(b, Path::new("./x/y")).unwrap(), PathBuf::from("/a/b/x/y"));
        assert_eq!(safe_join(b, Path::new("/etc/passwd")).unwrap(), PathBuf::from("/a/b/etc/passwd"));
        assert!(safe_join(b, Path::new("../x")).is_none());
        assert!(safe_join(b, Path::new("x/../../y")).is_none());
    }

    #[test]
    fn force_remove_direktori_read_only() {
        let d = tempfile::tempdir().unwrap();
        let root = d.path().join("r");
        fs::create_dir_all(root.join("a/b")).unwrap();
        fs::write(root.join("a/b/f"), b"x").unwrap();
        fs::set_permissions(root.join("a/b"), fs::Permissions::from_mode(0o555)).unwrap();
        fs::set_permissions(root.join("a"), fs::Permissions::from_mode(0o555)).unwrap();
        force_remove(&root).unwrap();
        assert!(!root.exists());
    }
}
