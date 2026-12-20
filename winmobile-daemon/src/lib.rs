//! winmobile-daemon (Phase 3): daemon lokal Windows Mobile.
//!
//! Berkomunikasi dengan Kotlin lewat Unix Domain Socket memakai protokol JSON per baris
//! (lihat [`protocol`]). Fitur: unduhan resumable + SHA-256, ekstraktor rootfs
//! (`.tar.gz`/`.tar.xz`/`.tar.zst`), snapshot/restore rootfs, monitor pohon proses, dan sesi
//! latar belakang persisten.

pub mod dispatch;
pub mod download;
pub mod extract;
pub mod procs;
pub mod protocol;
pub mod server;
pub mod sessions;
pub mod snapshot;
pub mod util;

/// Versi crate, dipakai untuk memastikan toolchain Rust bekerja dan dilaporkan oleh `ping`.
pub fn version() -> &'static str {
    env!("CARGO_PKG_VERSION")
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn version_tidak_kosong() {
        assert!(!version().is_empty());
    }
}
