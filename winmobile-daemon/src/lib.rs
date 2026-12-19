//! Kerangka awal winmobile-daemon (Phase 0).

/// Versi crate, dipakai untuk memastikan toolchain Rust bekerja.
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
