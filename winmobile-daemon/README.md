# winmobile-daemon

Crate Rust untuk daemon lokal: IPC, unduhan resumable + SHA-256, ekstraksi rootfs, supervisor proses.

- Status: **kerangka awal** (Phase 0). Fitur daemon dikerjakan di Phase 3.
- Target Rust: `aarch64-linux-android` dan `armv7-linux-androideabi` (lewat `cargo-ndk`).
- Belum dihubungkan ke Gradle atau CI.
