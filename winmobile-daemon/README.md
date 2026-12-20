# winmobile-daemon

Daemon lokal Rust untuk Windows Mobile (Phase 3). Berjalan sebagai proses anak aplikasi,
berkomunikasi lewat **Unix Domain Socket** (izin `0600`) dengan protokol **JSON per baris**.

- Dikemas di APK sebagai `libwinmobile_daemon.so` (`jniLibs/<abi>/`), dijalankan dari
  `nativeLibraryDir` seperti `libproot.so`. Klien Kotlin: `WinmobileDaemon.kt`.
- Build Android: `ANDROID_NDK_HOME=... ./winmobile-daemon/build.sh arm64-v8a|armeabi-v7a`
  (otomatis lewat task Gradle `buildWinmobileDaemon`; tanpa `cargo-ndk`).
- Tes: `cd winmobile-daemon && cargo test`.
- Menjalankan manual: `winmobile-daemon --socket <path> --data-dir <dir>`.
- `Cargo.lock` belum di-commit; `url` dan `tempfile` dikunci di `Cargo.toml`. Bila build Android
  menunjukkan galat versi crate, commit `Cargo.lock` dari `cargo generate-lockfile` yang sudah teruji.

## Protokol

Permintaan: `{"id": 7, "cmd": "<perintah>", ...}`. Balasan: nol atau lebih
`{"id":7,"type":"progress","stage":"...","done":N,"total":N}` lalu tepat satu
`{"id":7,"type":"result","ok":true,"data":{...}}` atau `{"id":7,"type":"result","ok":false,"error":"..."}`.
Satu koneksi boleh mengirim banyak permintaan paralel (cocokkan lewat `id`).

| `cmd` | Parameter | `data` |
|---|---|---|
| `ping` | – | `version`, `pid`, `data_dir` |
| `shutdown` | – | – (daemon berhenti; sesi latar belakang tetap hidup) |
| `download` | `url`, `dest`, `sha256?` | `path`, `bytes`, `sha256`, `verified`, `resumed_from` |
| `extract` | `archive`, `dest` | `files`, `dirs`, `symlinks`, `hardlinks_copied`, `skipped`, `failed`, `errors` |
| `snapshot_create` | `rootfs`, `out` (`.tar.zst`) | `path`, `bytes`, `files`, `skipped`, `errors` |
| `snapshot_restore` | `archive`, `rootfs` | `rootfs`, `files`, `symlinks`, `replaced_existing`, `old_removed` |
| `snapshot_list` | `dir` | `snapshots[]` (`name`, `path`, `bytes`, `mtime`) |
| `ps` | `root_pid?`, `sample_ms?` | `processes[]` (`pid`, `ppid`, `name`, `state`, `threads`, `cpu_percent`, `rss_kb`, `cmdline`) |
| `kill` | `pid`, `signal?` (`TERM`), `tree?` | `signal`, `sent`, `errors` |
| `session_start` | `name`, `argv[]`, `cwd?`, `env?{}` | `name`, `pid`, `log` |
| `session_list` | – | `sessions[]` (`name`, `pid`, `running`, `exit_code`, `started_at`, ...) |
| `session_log` | `name`, `tail_bytes?` | `text`, `truncated`, `log_bytes`, `running` |
| `session_stop` | `name`, `force?` | `stopped`, `signal` / `reason` |

## Perilaku penting

- **Unduhan**: ditulis ke `<dest>.part`; bila ada, dilanjutkan dengan `Range`. SHA-256 seluruh
  berkas dihitung di akhir; bila `sha256` tidak cocok, `.part` dihapus. TLS memakai rustls dengan
  akar sertifikat Mozilla bawaan (`webpki-roots`), bukan penyimpanan sertifikat sistem.
- **Ekstraktor**: format dideteksi dari magic bytes; streaming tanpa berkas sementara. Symlink
  dipertahankan, *hardlink* diganti salinan berkas, node perangkat/FIFO dilewati, direktori
  dipaksa `u+rwx` dan berkas `u+rw`, path berisi `..` ditolak. Metadata `.l2s` PRoot **belum**
  dibuat (belum diperlukan: symlink asli sudah dipertahankan).
- **Snapshot**: `.tar.zst`; isi `proc/sys/dev/run/tmp` tidak disimpan. Restore mengekstrak ke
  `<rootfs>.restoring` dulu lalu menukar, sehingga arsip rusak tidak merusak rootfs yang ada.
- **Pembatalan**: bila klien memutus koneksi saat operasi panjang berjalan (`download`/`extract`/`snapshot_*`), daemon menghentikan operasi itu pada pesan progres berikutnya. Hasil sebagian (mis. `<dest>.part`, direktori ekstraksi) dibiarkan.
- **Sesi latar belakang**: proses dijalankan dengan `setsid`, log di `<data-dir>/sessions/<nama>.log`,
  metadata di `<nama>.json`; tetap hidup bila daemon berhenti dan ditemukan lagi oleh daemon baru.

## CI

Task Gradle `buildWinmobileDaemon` dijalankan oleh `android-build.yml` (kegagalan hanya memberi
peringatan; `-PrequireDaemon=true` membuatnya gagal keras). Templat workflow khusus daemon
(`cargo test` di host + build per-ABI) ada di `winmobile-daemon.workflow.yml`; pindahkan ke
`.github/workflows/winmobile-daemon.yml` secara manual.
