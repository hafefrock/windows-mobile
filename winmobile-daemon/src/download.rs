//! Unduhan resumable (HTTP `Range`) dengan verifikasi SHA-256.
//!
//! Data ditulis ke `<dest>.part`. Bila berkas `.part` sudah ada, unduhan dilanjutkan dari
//! ukuran terakhirnya. Setelah selesai, SHA-256 seluruh berkas dihitung; bila `sha256`
//! diberikan dan tidak cocok, `.part` dihapus dan unduhan dianggap gagal.

use crate::util::{normalize_sha256, sha256_file, ProgressFn, Throttle};
use serde_json::{json, Value};
use std::ffi::OsString;
use std::fs::{self, OpenOptions};
use std::io::{Read, Write};
use std::path::{Path, PathBuf};
use std::time::Duration;

fn part_path(dest: &Path) -> PathBuf {
    let mut s: OsString = dest.as_os_str().to_owned();
    s.push(".part");
    PathBuf::from(s)
}

/// Ambil total ukuran dari header `Content-Range: bytes a-b/total`.
fn total_from_content_range(h: &str) -> Option<u64> {
    h.rsplit('/').next()?.trim().parse().ok()
}

pub fn download(
    url: &str,
    dest: &Path,
    expected_sha256: Option<&str>,
    progress: ProgressFn,
) -> Result<Value, String> {
    let expected = match expected_sha256 {
        Some(s) => Some(normalize_sha256(s)?),
        None => None,
    };
    if let Some(parent) = dest.parent() {
        fs::create_dir_all(parent).map_err(|e| format!("buat {}: {e}", parent.display()))?;
    }
    let part = part_path(dest);
    let existing = fs::metadata(&part).map(|m| m.len()).unwrap_or(0);

    let agent = ureq::AgentBuilder::new()
        .timeout_connect(Duration::from_secs(30))
        .timeout_read(Duration::from_secs(60))
        .redirects(8)
        .user_agent("winmobile-daemon")
        .build();

    let mut req = agent.get(url);
    if existing > 0 {
        req = req.set("Range", &format!("bytes={existing}-"));
    }

    let mut resumed_from = 0u64;
    let total: u64;
    let mut reader: Option<Box<dyn Read + Send + Sync>> = None;
    let mut append = false;

    match req.call() {
        Ok(resp) => {
            if resp.status() == 206 && existing > 0 {
                resumed_from = existing;
                append = true;
                total = resp.header("content-range").and_then(total_from_content_range).unwrap_or(0);
            } else {
                // Server mengabaikan Range (200): mulai dari awal.
                total = resp.header("content-length").and_then(|v| v.parse().ok()).unwrap_or(0);
            }
            reader = Some(resp.into_reader());
        }
        // 416: offset di luar jangkauan -> berkas .part kemungkinan sudah utuh.
        Err(ureq::Error::Status(416, _)) if existing > 0 => {
            total = existing;
        }
        Err(ureq::Error::Status(code, _)) => return Err(format!("HTTP {code} dari {url}")),
        Err(e) => return Err(format!("unduh {url}: {e}")),
    }

    if let Some(mut r) = reader {
        let mut f = if append {
            OpenOptions::new().append(true).open(&part)
        } else {
            OpenOptions::new().write(true).create(true).truncate(true).open(&part)
        }
        .map_err(|e| format!("buka {}: {e}", part.display()))?;

        let mut done = resumed_from;
        let mut buf = vec![0u8; 64 * 1024];
        let mut th = Throttle::new(250);
        loop {
            let n = r.read(&mut buf).map_err(|e| format!("baca jaringan: {e} (bisa dilanjutkan)"))?;
            if n == 0 {
                break;
            }
            f.write_all(&buf[..n]).map_err(|e| format!("tulis {}: {e}", part.display()))?;
            done += n as u64;
            if th.ready() {
                progress(done, total);
            }
        }
        f.flush().map_err(|e| format!("flush: {e}"))?;
        progress(done, total.max(done));
        if total > 0 && done < total {
            return Err(format!("unduhan terputus di {done}/{total} byte (bisa dilanjutkan)"));
        }
    }

    let digest = sha256_file(&part, &|_, _| {})?;
    if let Some(exp) = &expected {
        if *exp != digest {
            let _ = fs::remove_file(&part);
            return Err(format!("checksum SHA-256 tidak cocok (diharapkan {exp}, dapat {digest})"));
        }
    }
    let bytes = fs::metadata(&part).map(|m| m.len()).unwrap_or(0);
    fs::rename(&part, dest).map_err(|e| format!("pindahkan ke {}: {e}", dest.display()))?;
    Ok(json!({
        "path": dest.to_string_lossy(),
        "bytes": bytes,
        "sha256": digest,
        "verified": expected.is_some(),
        "resumed_from": resumed_from,
    }))
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::io::{BufRead, BufReader};
    use std::net::TcpListener;
    use std::thread;

    /// Server HTTP mini: melayani `GET /` dengan dukungan `Range: bytes=N-`.
    fn serve(data: Vec<u8>, support_range: bool) -> (String, thread::JoinHandle<()>) {
        let l = TcpListener::bind("127.0.0.1:0").unwrap();
        let url = format!("http://{}/f.bin", l.local_addr().unwrap());
        let h = thread::spawn(move || {
            // Layani paling banyak 3 koneksi lalu selesai.
            for _ in 0..3 {
                l.set_nonblocking(false).unwrap();
                let Ok((mut s, _)) = l.accept() else { return };
                let mut rd = BufReader::new(s.try_clone().unwrap());
                let mut range: Option<u64> = None;
                loop {
                    let mut line = String::new();
                    if rd.read_line(&mut line).unwrap_or(0) == 0 || line == "\r\n" {
                        break;
                    }
                    let low = line.to_ascii_lowercase();
                    if let Some(v) = low.strip_prefix("range: bytes=") {
                        range = v.trim().trim_end_matches('-').parse().ok();
                    }
                }
                let total = data.len() as u64;
                match range {
                    Some(off) if support_range && off >= total => {
                        let _ = s.write_all(b"HTTP/1.1 416 Range Not Satisfiable\r\nContent-Length: 0\r\nConnection: close\r\n\r\n");
                    }
                    Some(off) if support_range => {
                        let body = &data[off as usize..];
                        let head = format!(
                            "HTTP/1.1 206 Partial Content\r\nContent-Range: bytes {}-{}/{}\r\nContent-Length: {}\r\nConnection: close\r\n\r\n",
                            off, total - 1, total, body.len()
                        );
                        let _ = s.write_all(head.as_bytes());
                        let _ = s.write_all(body);
                    }
                    _ => {
                        let head = format!(
                            "HTTP/1.1 200 OK\r\nContent-Length: {}\r\nConnection: close\r\n\r\n",
                            total
                        );
                        let _ = s.write_all(head.as_bytes());
                        let _ = s.write_all(&data);
                    }
                }
            }
        });
        (url, h)
    }

    fn sha_of(data: &[u8]) -> String {
        use sha2::{Digest, Sha256};
        crate::util::to_hex(&Sha256::digest(data))
    }

    #[test]
    fn unduh_penuh_dan_verifikasi() {
        let data: Vec<u8> = (0..200_000u32).map(|i| (i % 251) as u8).collect();
        let (url, _h) = serve(data.clone(), true);
        let d = tempfile::tempdir().unwrap();
        let dest = d.path().join("sub/f.bin");
        let r = download(&url, &dest, Some(&sha_of(&data)), &|_, _| {}).unwrap();
        assert_eq!(fs::read(&dest).unwrap(), data);
        assert_eq!(r["verified"], true);
        assert!(!part_path(&dest).exists());
    }

    #[test]
    fn checksum_salah_menghapus_part_dan_gagal() {
        let data = vec![7u8; 5000];
        let (url, _h) = serve(data, true);
        let d = tempfile::tempdir().unwrap();
        let dest = d.path().join("f.bin");
        let err = download(&url, &dest, Some(&"0".repeat(64)), &|_, _| {}).unwrap_err();
        assert!(err.contains("tidak cocok"), "{err}");
        assert!(!dest.exists());
        assert!(!part_path(&dest).exists());
    }

    #[test]
    fn lanjutkan_dari_part() {
        let data: Vec<u8> = (0..100_000u32).map(|i| (i % 253) as u8).collect();
        let (url, _h) = serve(data.clone(), true);
        let d = tempfile::tempdir().unwrap();
        let dest = d.path().join("f.bin");
        fs::write(part_path(&dest), &data[..40_000]).unwrap();
        let r = download(&url, &dest, Some(&sha_of(&data)), &|_, _| {}).unwrap();
        assert_eq!(r["resumed_from"], 40_000);
        assert_eq!(fs::read(&dest).unwrap(), data);
    }

    #[test]
    fn server_tanpa_range_mulai_ulang() {
        let data = vec![9u8; 30_000];
        let (url, _h) = serve(data.clone(), false);
        let d = tempfile::tempdir().unwrap();
        let dest = d.path().join("f.bin");
        fs::write(part_path(&dest), b"sampah-lama").unwrap();
        let r = download(&url, &dest, Some(&sha_of(&data)), &|_, _| {}).unwrap();
        assert_eq!(r["resumed_from"], 0);
        assert_eq!(fs::read(&dest).unwrap(), data);
    }

    #[test]
    fn part_sudah_utuh_416() {
        let data = vec![3u8; 10_000];
        let (url, _h) = serve(data.clone(), true);
        let d = tempfile::tempdir().unwrap();
        let dest = d.path().join("f.bin");
        fs::write(part_path(&dest), &data).unwrap();
        let r = download(&url, &dest, Some(&sha_of(&data)), &|_, _| {}).unwrap();
        assert_eq!(r["bytes"], 10_000);
        assert_eq!(fs::read(&dest).unwrap(), data);
    }

    #[test]
    fn content_range_total() {
        assert_eq!(total_from_content_range("bytes 10-99/100"), Some(100));
        assert_eq!(total_from_content_range("bytes */100"), Some(100));
        assert_eq!(total_from_content_range("bytes 1-2/*"), None);
    }
}
