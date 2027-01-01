# Roadmap Teknis Windows Mobile — Native Linux Desktop (Ubuntu / Alpine / Debian) di Android

Dokumen ini adalah peta jalan rekayasa (**engineering roadmap**) lengkap untuk mengembangkan **Windows Mobile** di GitHub dari *launcher* bergaya Windows 11 menjadi lingkungan **Linux asli semaksimal mungkin di Android** — menggabungkan **Kotlin/Compose**, **C/C++ (NDK/JNI)**, **Rust**, **Wayland/X11**, **Mesa/Vulkan**, dan **virtualisasi hardware (AVF/KVM)**.

---

## 1. Realita Teknis & Batasan Kernel Android (Baca Sebelum Mulai)

> Tidak ada satu aplikasi APK biasa pun yang dapat "menghapus" SELinux atau batasan kernel Android tanpa akses khusus dari sistem operasi. Namun, ada **5 tingkat akses** yang bisa digabungkan secara bertahap agar Windows Mobile berjalan sedekat mungkin dengan Linux desktop asli:

| Tingkat | Mekanisme | Root? | Kecepatan | Dukungan `apt`/`systemd`/GUI | Batasan Utama |
|---|---|---|---|---|---|
| **L1 — User Space** | `PRoot` (`libproot.so` + `libtalloc.so`) | Tidak | Sedang (overhead `ptrace`) | `apt`, `bash`, `python`, `node`, X11/Wayland GUI, **tanpa `systemd`** | Tidak bisa `mount`, `iptables`, Docker daemon, atau ubah `/system` |
| **L2 — Elevated Non-Root** | **ADB Wireless / Shizuku** + `PRoot` | Tidak | Sedang | Grant izin otomatis, matikan *Phantom Process Killer*, jalankan `proot` di `/data/local/tmp` | Tetap di bawah SELinux `shell` UID 2000 |
| **L3 — Virtualisasi Resmi** | **Android Virtualization Framework (AVF / pKVM)** | Tidak (Android 15/16+, SoC didukung) | **Sangat Cepat (near-native)** | **Kernel Linux sendiri**, **`systemd` asli**, `apt`, **Docker**, Wayland/VirGL | Hanya perangkat `arm64-v8a` yang mengaktifkan `pKVM`/Linux Terminal |
| **L4 — Rooted Linux** | **`su` + `chroot` / `unshare` / LXC** | Ya (Magisk / KernelSU / APatch) | **Sangat Cepat (native syscall)** | Hampir penuh: `mount`, jaringan, `udev` terbatas, GUI cepat | Bergantung dukungan namespace di kernel vendor |
| **L5 — Custom Kernel / ROM** | Kernel Android custom (Docker, KVM, binder, Wayland) | Ya (Bootloader Unlock) | **Penuh 100%** | Docker, `systemd`, Podman, BPF, GPU accel penuh | Perangkat spesifik & berisiko *bootloop* |

---

## 1A. Target ABI & Perangkat

Windows Mobile menargetkan **dua ABI ARM saja**:

| ABI Android | Arsitektur | Triple Rust | Rootfs Linux | Peran |
|---|---|---|---|---|
| `arm64-v8a` | ARMv8-A (64-bit, **armv8a**) | `aarch64-linux-android` | `arm64` / `aarch64` | **Utama** — semua fitur (L1–L5, AVF, Turnip/Zink, Box64/FEX, Wine) |
| `armeabi-v7a` | ARMv7-A (32-bit, **armv7a**) | `armv7-linux-androideabi` | `armhf` (Debian, Alpine `armv7`, Arch ARM `armv7h`) | **Kompatibilitas** — HP lama; mode PRoot/PTY/GUI dasar |

Konsekuensi untuk perencanaan:
- Semua binary native (`libproot.so`, `libproot-loader.so`, `libtalloc.so`, `native-pty`, `display-server`, `winmobile-daemon`) **wajib dibangun untuk kedua ABI** dan ditempatkan di `jniLibs/arm64-v8a/` serta `jniLibs/armeabi-v7a/`.
- Target `x86_64` / `x86` **tidak dipakai** (bukan target rilis).
- Fitur yang **hanya tersedia di `arm64-v8a`**: AVF/pKVM (Phase 5), Box64/FEX-Emu & Wine/DXVK (Phase 8), serta Mesa Turnip/Zink (Phase 6). Di `armeabi-v7a` fitur ini disembunyikan di UI atau diganti fallback (QEMU TCG, `llvmpipe`).
- Perangkat `armeabi-v7a` cukup menjalankan rootfs `armhf` (Debian 12 / Alpine). Ketersediaan rootfs Ubuntu 24.04 `armhf` harus diverifikasi sebelum dijadikan opsi (lihat Phase 9).
- Deteksi ABI saat runtime via `Build.SUPPORTED_ABIS` agar aplikasi memilih rootfs dan binary yang sesuai.

---

## 2. Arsitektur Target Multi-Bahasa (Polyglot Engine)

```
┌────────────────────────────────────────────────────────────────────────────────────┐
│                     UI Layer — Kotlin + Jetpack Compose              │
│   Windows Mobile Desktop (Portrait Mobile + Landscape Windows 11 Full)    │
│   Window Manager · Taskbar · Start Menu · File Explorer · Task Mgr   │
├────────────────────────────────────────────────────────────────────────────────────┤
│              Native Bridge Layer — JNI / Binder / Unix Socket        │
│   PTY Engine · Process Supervisor · IPC Event Stream · Audio Bridge  │
├───────────────┬──────────────────┬──────────────────┬──────────────┤
│   C / C++     │       Rust       │   Display Engine │  Emulation     │
│  (NDK/CMake)  │  (cargo-ndk)     │  Wayland / X11   │  & GPU Layer   │
│               │                  │                  │                │
│ • libproot.so │ • winmobile-daemon  │ • SurfaceView /  │ • Mesa Zink /  │
│ • proot-loader│ • RootFS manager │   ANativeWindow  │   Turnip Vulkan│
│ • libtalloc   │ • Package index  │ • wlroots/Xlorie │ • VirGL server │
│ • PTY/forkpty │ • Socket router  │ • Touch/Mouse/   │ • Box64 / FEX  │
│ • AAudio sink │ • Snapshot/tar   │   Keyboard HID   │ • Wine/Hangover│
├───────────────┴──────────────────┴───────────────┴──────────────┤
│  Runtime Backends: PRoot (Non-Root) | chroot/LXC (Root) | AVF/QEMU   │
├────────────────────────────────────────────────────────────────────────────────────┤
│           Ubuntu 24.04 · Debian 12 · Alpine · Arch ARM64             │
└────────────────────────────────────────────────────────────────────────────────────┘
```

### Pembagian Bahasa yang Direkomendasikan
- **Kotlin + Jetpack Compose**: UI desktop Windows Mobile, manajemen jendela Android, integrasi `PackageManager`, `AccessibilityService`, `DataStore`.
- **C / C++ (Android NDK + CMake)**:
  - `forkpty()` / `openpty()` untuk terminal interaktif sejati (dukungan `vim`, `htop`, `tmux`, `nano`, warna 24-bit, `SIGWINCH` resize, `Ctrl+C`/`Ctrl+Z`).
  - Kompilasi ulang `proot`, `proot-loader`, `libtalloc` dengan patch Android 10–16 (64-bit, `useLegacyPackaging`).
  - Server grafis *in-process* (Wayland / X11 di atas `ANativeWindow` & `HardwareBuffer`/`AHardwareBuffer`).
  - Bridge audio native **AAudio** (latensi rendah).
- **Rust (`cargo-ndk`)**:
  - `winmobile-daemon`: pengelola siklus hidup proses/sesi Linux, stream log via Unix Domain Socket, ekstraksi arsip `.tar.gz`/`.tar.zst` berkecepatan tinggi, manajemen snapshot rootfs, dan HTTP downloader *resumable* dengan verifikasi **SHA-256**.
  - Parser `/proc` & `/sys` berkinerja tinggi untuk Task Manager real-time.
- **Shell / Python / C (di dalam Guest RootFS)**:
  - Skrip *bootstrap* Ubuntu/Debian/Alpine, konfigurasi `resolv.conf`, `apt`, `dbus`, `pipewire`/`pulseaudio`, dan tema desktop Linux (XFCE / KDE / Sway / GNOME) atau integrasi **Seamless Window** (menampilkan jendela aplikasi Linux langsung di desktop Windows Mobile).

---

## 3. Kondisi Saat Ini (Baseline — Sudah Selesai)

Bagian ini sudah tersedia di kode sumber repositori:
- [x] Launcher Android default (`HOME` intent) dengan tema Mica/Windows Mobile + font lokal (`Inter`, `Plus Jakarta Sans`, `JetBrains Mono`).
- [x] **Mode Potret** bergaya desktop mobile + **Mode Landscape** Windows 11 penuh (`DesktopWindowHost.kt`, kolom ikon vertikal kiri, taskbar 48dp ramping, menu Start 6 kolom, Snap Kiri/Kanan 50/50, drag/minimize/maximize, tombol Tampilkan Desktop).
- [x] 9 ikon sistem desktop 3D berlapis ala Windows 11 (`FluentSystemIcons.kt`).
- [x] Shell Linux kernel Android langsung (`/system/bin/sh`) tanpa Termux (`LinuxKernelBridge.kt`).
- [x] Telemetri kernel real-time (`/proc/meminfo`, `/proc/cpuinfo`, `/proc/loadavg`, `/proc/mounts`, frekuensi core, SELinux).
- [x] Pengelola RootFS dasar Ubuntu 24.04 Base & Alpine Linux + deteksi `libproot.so`, `su`, Shizuku, dan AVF (`LinuxRootfsManager.kt`).
- [x] Pusat Izin Sistem maksimal (`SpecialPermissionsManager.kt`, `PrivilegeBridge.kt`, `FluentAccessibilityService.kt`).
- [x] Konfigurasi Gradle & Manifest W^X (`useLegacyPackaging = true`, `extractNativeLibs="true"`).
- [x] GitHub Actions `android-build.yml`: build APK debug otomatis + unggah artifact (berhasil dijalankan).

---

## 4. Peta Jalan Pengembangan (Phase 0 – Phase 9)

> **Aturan:** setiap pekerjaan yang sudah selesai **wajib dicentang** (`[x]`) di dokumen ini pada commit yang sama dengan pekerjaannya. Item yang belum selesai tetap `[ ]`.

### Phase 0 — Setup Repositori GitHub, CI/CD & NDK
**Tujuan:** Menyiapkan fondasi build multi-bahasa (Kotlin + C/C++ + Rust) yang otomatis terkompilasi di GitHub Actions.

- [x] Tambahkan GitHub Actions (`.github/workflows/android-build.yml`) untuk build APK debug + cache Gradle.
- [x] Laporan build otomatis: langkah CI menulis `BUILD_REPORT.md` ke repo (isi `libproot` di dalam APK, alignment segmen LOAD `arm64-v8a`, peringatan/galat Gradle) agar hasil build bisa diperiksa tanpa menempel log.
- [ ] Tambahkan job build APK **release** (ditunda — belum mau rilis).
- [x] Pasang **Android NDK r27+** dan **CMake 3.22+** di pipeline CI.
- [x] Target Rust `aarch64-linux-android` & `armv7-linux-androideabi` + build `winmobile-daemon` di pipeline CI lewat task Gradle `buildWinmobileDaemon` (dipanggil oleh `android-build.yml` yang sudah ada). Tidak memakai `cargo-ndk`: `winmobile-daemon/build.sh` memanggil clang NDK langsung sebagai linker. Workflow terpisah (`cargo test` + build per-ABI) tersedia sebagai templat `winmobile-daemon/winmobile-daemon.workflow.yml` dan perlu dipindah manual ke `.github/workflows/` (token push otomatis tidak punya izin `workflows`). Build Android di CI lolos (PR #8: job "Tes Rust (host)", "Build daemon" untuk kedua ABI, dan "Build APK Debug" semuanya sukses).
- [x] Batasi ABI di `app/build.gradle.kts`: `ndk { abiFilters += listOf("armeabi-v7a", "arm64-v8a") }` (atau `splits.abi`) sehingga hanya ARM yang dibangun.
- [ ] Bangun APK per-ABI (`arm64-v8a`, `armeabi-v7a`, plus universal) di CI. (Saat ini CI baru menghasilkan satu APK debug yang memuat kedua ABI; belum ada pemisahan per-ABI.)
- [x] Buat struktur modul baru (kerangka awal berisi README + stub; `native-proot/` sudah dihubungkan ke Gradle (task `buildNativeProot`) dan CI (`native-proot.yml`), `native-pty/` sudah diimplementasikan (Phase 2) dan dihubungkan ke Gradle lewat CMake, `winmobile-daemon/` sudah diimplementasikan (Phase 3), dan `display-server/` sudah diimplementasikan Tahap 1 (Phase 6)):
  - `native-pty/` (C/C++ NDK: PTY + terminal engine)
  - `native-proot/` (skrip build `libproot.so`, `libproot-loader.so`, `libtalloc.so` untuk `arm64-v8a` & `armeabi-v7a`)
  - `winmobile-daemon/` (crate Rust untuk IPC, download + SHA-256, ekstraksi rootfs, supervisor proses)
  - `display-server/` (C/C++: Wayland compositor atau X11 server di atas `SurfaceView`)
- [x] Tambahkan **SHA-256 verification** untuk setiap image rootfs resmi yang diunduh di `LinuxRootfsManager.kt` (Ubuntu via `SHA256SUMS`, Alpine via `.sha256`; gagal ambil/cocokkan checksum = instalasi dibatalkan).
- [ ] (Ditunda bersama job release) Konfigurasi signing release melalui GitHub Secrets (jangan pernah *commit* keystore produksi).

---

### Phase 1 — Engine PRoot Native Asli (Tanpa Root, Android 10–16)
**Tujuan:** Ubuntu 24.04 / Alpine / Debian benar-benar bisa menjalankan `bash`, `apt update`, `python3`, `git`, `gcc`, `node` di HP non-root tanpa Termux.

- [x] Bangun binary native untuk **`arm64-v8a` dan `armeabi-v7a`** dari sumber resmi (atau patch kompatibilitas Android Bionic) lewat `native-proot/build.sh` + workflow `native-proot.yml` (build lolos untuk kedua ABI):
  - `libproot.so`
  - `libproot-loader.so`
  - `libtalloc` (di-link **statis** ke `libproot.so`, jadi tidak ada `libtalloc.so` terpisah)
- [x] Tempatkan hasilnya di `app/src/main/jniLibs/arm64-v8a/` dan `app/src/main/jniLibs/armeabi-v7a/` (lihat `app/src/main/jniLibs/arm64-v8a/README_PROOT.md`). Task Gradle `buildNativeProot` membangunnya otomatis ke jniLibs, dan sudah terverifikasi lewat `BUILD_REPORT.md` (commit `3e09cca`): APK memuat `libproot.so` + `libproot-loader.so` untuk kedua ABI.
- [x] Pastikan binary `arm64-v8a` selaras halaman **16 KB** (`-Wl,-z,max-page-size=16384`) agar jalan di perangkat Android 15+ berpage 16 KB. (Terverifikasi lewat `BUILD_REPORT.md` commit `f8a5903`: semua segmen LOAD `libproot.so` dan `libproot-loader.so` align `0x4000`. Flag loader ada di `build.sh` lewat `LOADER_LDFLAGS`, commit `02b5fdc`. Belum diuji jalan di perangkat berpage 16 KB.)
- [x] Tambahkan dukungan **link2symlink** di `PRoot` (`--link2symlink`) agar `dpkg`/`apt` tidak gagal saat mengekstrak *hardlink* di filesystem Android (flag sudah dipasang di `LinuxRootfsManager.buildProotArgs`; verifikasi nyata menunggu binary `libproot.so`).
- [x] Bind-mount esensial otomatis:
  - `/dev`, `/dev/pts`, `/proc`, `/sys`, `/sdcard`
  - Fake `/proc/stat`, `/proc/uptime`, `/proc/version` untuk mengatasi pembatasan baca Android 10+.
  - Injeksi otomatis `/etc/resolv.conf` (`1.1.1.1`, `8.8.8.8`), `/etc/hosts`, dan variabel `LANG=C.UTF-8`, `PATH`, `HOME=/root`.
- [x] Tangani **Android 12–16 Phantom Process Killer** (`max_phantom_processes`):
  - Status: logika `PhantomProcessGuard` (deteksi + perintah ADB) dan `SessionKeepAliveService` (foreground service `specialUse`) sudah ada, dan UI-nya kini terpasang sebagai kartu "Sesi Latar Belakang" di Linux Manager (`BackgroundSessionCard.kt`: status risiko, tombol penjaga sesi, salin perintah ADB, perbaikan langsung bila `WRITE_SECURE_SETTINGS` sudah di-grant). Build CI lolos (PR #2). Belum diuji di perangkat nyata.
  - Tampilkan deteksi otomatis & perintah 1-baris ADB (`device_config put activity_manager max_phantom_processes 2147483647`).
  - Jalankan *Foreground Service* khusus (`specialUse` / `systemExempted` di sideload APK) untuk menjaga sesi Linux tetap hidup di background.
- [x] Dukungan multi-distro tambahan (pilih varian `arm64` dan `armhf` yang tersedia): **Debian 12 Bookworm**, **Arch Linux ARM**, **Fedora Minimal** (arm64 saja), **Kali NetHunter Rootless**. (Sumber resmi + checksum SHA-256 di `RootfsSources.kt`, ekstraktor `.tar.xz` di `RootfsTarExtractor.kt`, kartu di Linux Manager; build CI lolos. Debian/Arch/Fedora diambil dari image rootfs LXC (`images.linuxcontainers.org`) dan Kali dari `kali.download/nethunter-images`. Catatan: "Arch" di sini adalah image LXC `archlinux` (arm64 saja), **bukan** Arch Linux ARM resmi, karena yang terakhir hanya menyediakan MD5/PGP, bukan SHA-256. Belum diuji unduh/pasang di perangkat nyata; nama/format indeks mirror belum terverifikasi dari lingkungan pengembangan.)
- [x] Pemilihan rootfs otomatis berdasarkan `Build.SUPPORTED_ABIS` (`arm64` vs `armhf`; Alpine `aarch64`/`armv7`. Ubuntu `armhf` belum terverifikasi ada di mirror — bila tidak ditemukan, instalasi gagal dengan pesan jelas).
- Catatan: centang `[x]` di Phase 0–8 berarti **kode selesai dan build CI lolos**, bukan sudah diuji di HP. Seluruh pengujian di perangkat nyata dikerjakan di **Phase 9 — Pengujian** (phase terakhir), setelah semua phase selesai.

---

### Phase 2 — Real PTY & Terminal Emulator Kelas Desktop
**Tujuan:** Mengganti `ProcessBuilder` satu-perintah menjadi terminal interaktif sejati berbasis PTY + ANSI/VT220/xterm-256color.

- [x] Implementasikan `native-pty` (C/C++ JNI) dengan `openpty()`/`forkpty()`, *non-blocking I/O*, `ioctl(TIOCSWINSZ)` saat jendela di-resize / Snap Left-Right / Maximize. (`native-pty/src/pty.c`: `posix_openpt` + `fork` manual, `ioctl(TIOCSWINSZ)` dipanggil dari `PtyTerminalHost.resize` setiap ukuran area terminal berubah; JNI lewat `PtyNative`/`PtySession`, dibangun via CMake di Gradle. Pembacaan keluaran memakai `read()` *blocking* di thread khusus, bukan non-blocking. Baru dipakai oleh jendela Terminal PTY untuk `/system/bin/sh`; terminal distro PRoot masih mode klasik satu-perintah. Build CI lolos (PR #4, #5); `libwinmobile_pty.so` belum diperiksa di `BUILD_REPORT.md` dan belum diuji di perangkat.)
- [x] Bangun **VT100/xterm-256color/TrueColor parser** (atau integrasikan engine emulator terminal open-source seperti `terminal-emulator` dari Termux / `alacritty_terminal` via Rust). (Memakai engine `terminal-emulator` Termux v0.118.0 via JitPack, `TERM=xterm-256color`, `COLORTERM=truecolor`; renderer sendiri di `TerminalCanvas.kt`, scrollback 2000 baris. Build CI lolos; belum diuji di perangkat dengan `vim`/`htop`.)
- [x] Dukung tombol khusus desktop: `Ctrl`, `Alt`, `Esc`, `Tab`, panah, `F1–F12`, *copy/paste* clipboard, *scrollback* besar, URL clickable, dan multi-tab terminal.
  - Status: baris tombol layar `Esc`, `Tab`, `Ctrl`, `Alt`, panah, `Home`/`End`/`PgUp`/`PgDn`, `^C`, `^D`; tombol `Fn` membuka baris `F1–F12`; scrollback lewat geser vertikal; tombol **Pilih** mengaktifkan seleksi teks dengan sentuhan (geser jari, area disorot), **Salin** menyalin seleksi (atau seluruh isi terminal bila tak ada seleksi) dan **Tempel** menempel clipboard (bracketed-paste lewat emulator); ketuk URL `http(s)://` untuk membukanya di browser; multi-tab (maks. 8, tombol `+` dan `×`, tiap tab punya PTY sendiri yang tetap berjalan saat tidak aktif). Build CI lolos (PR #6); belum diuji di perangkat. Batasan: URL yang terpecah ke dua baris belum terdeteksi, dan pemetaan kolom ke URL mengasumsikan karakter lebar-tunggal.
- [x] Dukungan **hardware keyboard & mouse** penuh (Bluetooth / USB OTG): `Ctrl+C`, `Ctrl+D`, `Ctrl+Z`, `Ctrl+Shift+C/V`, *scroll wheel*.
  - Status: penanganan `KeyEvent` fisik di `PtyTerminalWindow` (tombol khusus lewat `KeyHandler`, kombinasi Ctrl/Alt + huruf), `Ctrl+Shift+C` / `Ctrl+Shift+V` dipetakan ke Salin/Tempel, dan *scroll wheel* mouse menggulir scrollback (satu takik = 3 baris, di `TerminalCanvas`). Build CI lolos (PR #6); belum diuji di perangkat, termasuk `Ctrl+C`/`D`/`Z` dari keyboard fisik dan scroll wheel (masuk Phase 9). Scroll wheel tidak berlaku di alternate screen (`vim`/`htop`).

---

### Phase 3 — Rust Daemon (`winmobile-daemon`) & Snapshot RootFS
**Tujuan:** Performa I/O, keandalan background, dan manajemen distro kelas produksi.

> Status centang Phase 3: kode selesai dan **build CI lolos** (PR #8: tes Rust host, build daemon `arm64-v8a` dan `armeabi-v7a`, serta APK debug, jadi cross-compile `ring`/`liblzma`/`zstd` lewat NDK dan build Kotlin sudah terverifikasi). Tes Rust juga lulus di sandbox pengembangan (`cargo test`: 36 tes unit + 2 tes integrasi lewat socket sungguhan). UI yang memakai daemon: kartu Snapshot di Linux Manager, tab Proses dan Sesi di Manajer Tugas, serta unduh/ekstrak rootfs (lihat tiga item terakhir). Belum ada uji di perangkat nyata (masuk Phase 9). Unduhan HTTPS hanya teruji sampai jabat tangan TLS (jaringan sandbox memakai CA proxy); jalur unduh/resume/SHA-256 teruji penuh lewat server HTTP lokal.

- [x] Buat service daemon lokal (Rust + `tokio` + Unix Domain Socket, JSON per baris) yang berkomunikasi dengan Kotlin. (`server.rs`, protokol di `protocol.rs` dan `winmobile-daemon/README.md`; klien Kotlin `WinmobileDaemon.kt` + `DaemonProtocol.kt`; binary dikemas sebagai `libwinmobile_daemon.so` lewat task Gradle `buildWinmobileDaemon`. Socket berizin `0600`.)
- [x] Fitur daemon:
  - **Resumable Download** + verifikasi SHA-256 (`download.rs`: `.part` + header `Range`, 416 ditangani, server tanpa `Range` mulai ulang, checksum salah menghapus `.part`).
  - **Fast Extractor** (`.tar`, `.tar.gz`, `.tar.xz`, `.tar.zst`; deteksi lewat magic bytes, streaming tanpa berkas sementara) yang mempertahankan *permission* & *symlink* (`extract.rs`). Hardlink diganti salinan berkas, bukan metadata `.l2s` (symlink asli sudah dipertahankan). Path `..` ditolak.
  - **Snapshot / Backup / Restore** rootfs sebagai `.tar.zst` (`snapshot.rs`; restore lewat direktori staging, arsip rusak tidak merusak rootfs yang ada).
  - **Process Tree Monitor** (`procs.rs`: PID, PPID, CPU%, RSS, `kill` dengan sinyal dan opsi seluruh pohon).
  - **Persistent Background Session** (`sessions.rs`: `setsid`, log ke berkas, metadata PID + `starttime`; proses tetap hidup bila daemon berhenti). Catatan: daemon adalah proses anak aplikasi, jadi bila Android mematikan proses aplikasi, sesi ikut terancam; `SessionKeepAliveService` tetap diperlukan.
- [x] Hubungkan daemon ke UI: kartu **Snapshot & Backup RootFS** di Linux Manager (`SnapshotCard.kt`: Buat Snapshot, daftar snapshot, Pulihkan Terbaru dengan konfirmasi ketuk-dua-kali; snapshot disimpan di `filesDir/snapshots/<distro>/`). Build CI lolos (PR #8); belum diuji di perangkat. Belum ada pilih snapshot tertentu atau hapus snapshot.
- [x] Hubungkan Task Manager dan sesi latar belakang ke UI: tab **Proses** (`ps`/`kill` daemon: PID, PPID, CPU%, RSS, Hentikan/Paksa dengan opsi proses anak) dan tab **Sesi** (mulai sesi lewat `sh -c`, daftar + status, baca log, hentikan/paksa) di Manajer Tugas, dari `DaemonPanels.kt` (`TaskManagerWindow`, `PrimaryScrollableTabRow`). Mutex start dan handle proses daemon kini dipakai bersama semua instance `WinmobileDaemon` (companion object, `WinmobileDaemon.shared`) agar dua komponen tidak menjalankan dua daemon. Build CI lolos (PR #8); belum diuji di perangkat. Batasan: daemon hanya melihat proses milik UID aplikasi.
- [x] `LinuxRootfsManager` memakai daemon untuk unduh/ekstrak rootfs: `downloadAndInstall` mengambil checksum SHA-256 resmi lebih dulu lalu `daemon.download` (resumable, verifikasi SHA-256 di daemon; nama berkas cache memuat awalan checksum agar `.part` dari build mirror lain tidak dilanjutkan), dan `extractArchive` memakai `daemon.extract` ke direktori sementara lalu dipindah ke rootfs (pembatalan/kegagalan tidak meninggalkan rootfs setengah jadi); berlaku juga untuk impor arsip lokal. Bila `libwinmobile_daemon.so` tidak ada di APK atau daemon gagal dijalankan, jalur Kotlin lama (`downloadFile`, `extractTarXzIntoDistro`, `tar`) dipakai seperti sebelumnya (jalur lama tidak dihapus). Build CI lolos (PR #8); belum diuji di perangkat. Batasan: kegagalan unduh lewat daemon (mis. TLS) tidak otomatis jatuh ke jalur Kotlin; hanya "daemon tidak ada/tidak jalan" yang memicu jalur lama.

---

### Phase 4 — Mode Elevated: Shizuku, ADB & Root (`su`/`chroot`/LXC)
**Tujuan:** Membuka kecepatan *native syscall* dan menghapus hambatan SELinux sebatas yang diizinkan perangkat.

- [x] **Shizuku ditanam langsung** di aplikasi (`shizuku-embedded/`: source upstream Shizuku + Shizuku-API, bukan dependensi Maven `rikka.shizuku:api`) agar Windows Mobile bisa mengeksekusi perintah UID 2000 (*shell*) tanpa root dan tanpa kabel PC. Server dijalankan lewat Wireless Debugging dengan pairing di dalam aplikasi (modul `:shizuku-adb`, kode pairing diketik lewat notifikasi), aplikasi berperan sebagai manager Shizuku (application id dan nama izin diganti agar tidak bentrok dengan Shizuku asli). Perintah dijalankan lewat user service (`ElevatedShellService`), dengan jalur cadangan ADB bila server mati. Ada kartu **Mode Elevated** di Pusat Izin (status, pairing, nyalakan server, "Aktifkan izin", "Matikan Phantom Process Killer", log). Build CI lolos; pairing, server aktif, "Aktifkan izin", dan "Matikan Phantom Process Killer" sudah dicoba di perangkat (rinciannya di `shizuku-embedded/README.md`). Batasan: server ikut berhenti bila Debugging nirkabel dimatikan, jadi Debugging nirkabel harus tetap menyala selama Mode Elevated dipakai; server juga perlu dijalankan ulang setelah reboot.
- [x] Penggunaan otomatis: izin dan Phantom Process Killer diterapkan saat server menyala (`ElevatedAutoApply`); Linux Manager menampilkan status server; `elevated <perintah>` di terminal Android /sh berjalan lewat server.
- [x] **Root Backend (`su` / Magisk / KernelSU / APatch)**:
  - [x] `chroot` dengan bind `/dev`, `/proc`, `/sys`, dan `/sdcard` (`/data` sengaja tidak di-bind demi keamanan data).
  - [x] `unshare --mount --pid --uts --ipc` bila kernel mengizinkan, dengan cadangan bertahap; rootfs yang masih punya mount tidak bisa dihapus.
  - [x] Manajemen **LXC** di kartu Alat Root: daftar, mulai, hentikan container (butuh kernel custom dan paket `lxc`).
  - [x] Alat Root: lihat aturan **`iptables`** (hanya baca) dan daftar perangkat USB (`/dev/bus/usb`).

---

### Phase 5 — Virtualisasi Kernel Asli (AVF / pKVM & QEMU)
**Tujuan:** Menjalankan **kernel Linux asli** dengan **`systemd`**, **Docker**, **Podman**, dan isolasi penuh tanpa root!

> AVF/pKVM hanya untuk `arm64-v8a`. Di `armeabi-v7a` hanya fallback QEMU TCG (tanpa KVM).

- [x] Integrasi **Android Virtualization Framework (AVF)** di Android 15/16+ (untuk perangkat yang mendukung `pKVM`/VirtualizationService):
  - Deteksi nyata `VirtualizationService`, fitur `android.software.virtualization_framework`, properti `ro.boot.hypervisor.*`, `/dev/kvm`, dan aplikasi VM Debian resmi (`com.android.virtualization.terminal`) langsung di kartu **Virtualisasi Kernel (AVF & QEMU)** pada **Linux Manager** (`VirtualizationManager.kt`, `VirtualizationCard.kt`; khusus `arm64-v8a`, di `armeabi-v7a` diarahkan ke fallback QEMU TCG).
  - Jembatan SSH/vsock lokal ke Terminal PTY (simpan host/port/user, uji konektivitas TCP + banner SSH asli, salin perintah `ssh`/`sftp`, dan luncurkan `ssh` langsung di `PtyTerminalWindow`). Catatan: API pembuatan VM kustom AVF (`MANAGE_VIRTUAL_MACHINE`) hanya dimiliki aplikasi sistem, sehingga aplikasi biasa mengelola VM resmi lewat peluncuran & jembatan SSH lokal.
- [x] Fallback **QEMU (`qemu-system-aarch64` / `x86_64` / `arm`)** untuk HP tanpa dukungan AVF/pKVM:
  - [x] Kompilasi binary QEMU native via NDK ke `jniLibs/<abi>/`. (Skrip `native-qemu/build-deps.sh`, `native-qemu/build.sh`, panduan `native-qemu/README.md`, dan workflow `.github/workflows/native-qemu.yml` yang dipanggil oleh `android-build.yml`. Build CI lolos untuk kedua ABI: `libqemu-system-aarch64.so` (`arm64-v8a`) dan `libqemu-system-arm.so` (`armeabi-v7a`), plus firmware UEFI dan ROM virtio di `assets/qemu/`. Binary dan firmware diunduh dari artifact ke `jniLibs` dan terpaket di APK, diperiksa oleh langkah "Periksa QEMU ada di dalam APK". Target `x86_64` belum dibangun (bukan target rilis). Belum diuji jalan di perangkat (masuk Phase 9).)
  - [x] Pengelola file image `.qcow2` / `.img` / `.iso` (termasuk pembacaan ukuran virtual header `qcow2` dan pembuatan image sparse `.img` baru), **RAM slider** (dibatasi RAM host `/proc/meminfo`), **CPU core selector**, pilihan akselerator (`AUTO`/`KVM`/`TCG`), **port forwarding SSH otomatis** (`hostfwd`), **folder bersama 9p** (`-virtfs`, konfigurasi global di bagian Folder Bersama tab QEMU, dengan peringatan izin Akses Semua File untuk folder di luar penyimpanan aplikasi dan peringatan bila folder tidak ada), pratinjau/salin perintah, serta eksekusi proses nyata + log serial bila binary QEMU tersedia (`VirtualizationCard.kt`, `VmProfileDialog.kt`). Build CI lolos; belum diuji di perangkat (masuk Phase 9).

---

### Phase 6 — Display Server Linux GUI Asli (Wayland / X11) & GPU Acceleration
**Tujuan:** Menjalankan aplikasi desktop Linux asli (**VS Code**, **GIMP**, **LibreOffice**, **Firefox Linux**, **Blender**, **XFCE/KDE/Sway**) langsung di dalam jendela desktop **Windows Mobile**.

- [x] **Tahap 1, compositor Wayland dasar** (`display-server/`, Rust + Smithay; `libwinmobile_display.so` untuk `arm64-v8a` & `armeabi-v7a`). Render CPU, `xdg_shell`, pointer + keyboard. Tiap jendela aplikasi tampil sebagai tab di layar "Aplikasi Linux"; jalankan dengan `wm-gui <perintah>` di distro. Build CI lolos; belum diuji di HP.
- [x] Pilih & integrasikan backend grafis native:
  - **Opsi A (Cepat & Stabil): Embedded X11 Server** (arsitektur ala `Termux:X11` / `Xlorie`) di atas `SurfaceView` + `AHardwareBuffer` — bisa dirender langsung ke jendela *floating/maximized/snap* Windows Mobile!
  - **Opsi B (Modern): Wayland Compositor** (`wlroots` / `Smithay` di Rust) agar setiap aplikasi Linux menjadi **jendela independen (Seamless Mode)** di desktop Windows Mobile (bisa di-drag, di-snap kiri/kanan, dan muncul di taskbar Windows Mobile!).
  - Status: **Opsi B dipilih** (compositor Wayland sendiri). Mode Seamless sudah ada: tiap aplikasi jadi jendela di desktop (landscape dan potret) dengan drag, ubah ukuran, snap, maksimalkan, dan ikon di taskbar. Aplikasi X11 lewat XWayland (`wm-x11`, semua dalam satu jendela). Aplikasi bisa dipasang dan dibuka dari layar "Aplikasi Linux" tanpa terminal. Build CI lolos; belum diuji di HP.
- [ ] **Akselerasi GPU Hardware**:
  - Status: jalur **VirGL** terbukti di host (klien `virpipe` tampil di compositor). Skrip build server Android (`display-server/virgl/build.sh`) dan sakelar di aplikasi sudah ada; build Android belum lolos/diuji. Turnip/Zink belum dikerjakan.
  - **Snapdragon (Adreno, `arm64-v8a`)**: `Mesa Turnip` (Vulkan driver) + **`Zink`** (OpenGL di atas Vulkan) untuk akselerasi grafis tanpa root.
  - **Fallback Universal (Mali/PowerVR/Exynos/Dimensity)**: **`VirGL`** (`virgl_test_server_android`) atau `ANGLE` / `llvmpipe`.
- [x] Input bridge penuh: *multi-touch → gesture/trackpad*, mouse kanan/tengah/scroll, *relative pointer* untuk game, dan *IME keyboard* Android.
  - Status: sentuh langsung dan mode trackpad berkursor, klik kanan/tengah/scroll, `relative-pointer` + kunci kursor, keyboard fisik dan keyboard layar termasuk teks non-ASCII. Build CI lolos; belum diuji di HP.
- [x] Clipboard sync dua arah (Android ↔ Wayland). (Teks saja: Linux ke Android otomatis, Android ke Linux lewat tombol **Tempel**. Belum ada tes otomatis khusus clipboard.)

---

### Phase 7 — Audio, Kamera, USB, Network & Integrasi Desktop Penuh
**Tujuan:** Membuat pengalaman Linux di HP benar-benar menyatu dengan hardware perangkat.

- [ ] **Audio Bridge**: `PulseAudio` / `PipeWire` TCP/Unix socket di dalam Ubuntu/Alpine → sink native **AAudio / OpenSL ES** (latensi rendah, dukungan Bluetooth audio).
- [ ] **File Bridge & MTP/SAF**: Sinkronisasi mulus antara `/sdcard`, `Documents`, `Downloads`, dan `$HOME` Ubuntu di dalam `FileExplorerWindow`.
- [ ] **Desktop App Discovery**: Baca otomatis file `.desktop` di `/usr/share/applications/` Linux → tampilkan **ikon aplikasi Linux asli (Firefox, VS Code, GIMP, dll.) di menu Start & desktop Windows Mobile**!
- [ ] **USB / Serial / WebUSB**: Akses `libusb` / `UsbManager` Android (non-root via izin USB Android dialog) untuk *flashing* mikrokontroler (Arduino/ESP32), *dongle*, dan perangkat periferal.
- [ ] **Multi-Monitor / External Display (HDMI/USB-C DisplayPort)**: Deteksi `DisplayManager` & luncurkan desktop landscape Windows 11 penuh di monitor eksternal sementara layar HP berfungsi sebagai touchpad/keyboard/secondary panel.
- [ ] **Symlink Systemd Workaround (Non-Root)**: Skrip *service supervisor* (menggunakan `supervisord` / `s6` / `runit`) sebagai pengganti `systemctl` di mode `PRoot` / `chroot` agar PostgreSQL, Redis, Nginx, SSHD, dan MariaDB berjalan normal.

---

### Phase 8 — Emulasi x86_64 & Aplikasi Windows (Box64 / FEX-Emu / Wine)
**Tujuan:** Menjalankan binary x86_64 Linux & aplikasi Windows `.exe` langsung dari desktop Windows Mobile.

> Fase ini hanya untuk perangkat `arm64-v8a` (Box64/FEX-Emu butuh ARM 64-bit). Disembunyikan di `armeabi-v7a`.

- [ ] Integrasi **Box64 / FEX-Emu** di dalam rootfs ARM64 Ubuntu/Debian untuk menjalankan game & app Linux `amd64`.
- [ ] Integrasi **Wine / Hangover + DXVK** (di atas **Turnip/Zink Vulkan** pada Adreno) untuk aplikasi Windows ringan `.exe`.
- [ ] Launcher khusus `.exe` / `.AppImage` / `.deb` dari `FileExplorerWindow` dengan profil performa per aplikasi.

---

### Phase 9 — Pengujian di Perangkat Nyata (Dikerjakan Setelah Semua Phase Selesai)
**Tujuan:** Semua pengujian di HP dikumpulkan di sini dan baru dikerjakan setelah Phase 0–8 selesai. Selama Phase 0–8, centang `[x]` hanya berarti kode selesai dan build CI lolos. Centang di Phase 9 hanya boleh diberikan berdasarkan hasil uji di HP (log atau konfirmasi pengguna).

**Matriks perangkat:**
- [ ] HP non-root 32-bit `armeabi-v7a` (perangkat tersedia, belum ada hasil yang dicatat).
- [ ] HP non-root 64-bit `arm64-v8a`, Android 12–14 (belum ada hasil).
- [ ] HP non-root 64-bit `arm64-v8a`, Android 15+ dengan page 16 KB (belum ada hasil).

**Uji Phase 1 (PRoot & distro):**
- [ ] `bash`, `apt update`, `python3`, `git`, `gcc`, dan `node` berjalan di Ubuntu (juga Alpine dengan `apk update`).
- [ ] Unduh dan pasang Alpine, Debian, dan Kali (termasuk verifikasi SHA-256 dan ekstraktor `.tar.xz`).
- [ ] Unduh dan pasang Arch (image LXC) dan Fedora — hanya `arm64`, butuh HP 64-bit.
- [ ] Ubuntu 24.04 `armhf` di HP 32-bit: periksa apakah rootfs-nya ada di mirror. Bila tidak ada, sembunyikan opsi Ubuntu di `armeabi-v7a` dan arahkan ke Debian 12 / Alpine (lihat bagian 1A).
- [ ] `--link2symlink`: `dpkg` mengekstrak paket berisi *hardlink* tanpa galat.
- [ ] `libproot.so` + `libproot-loader.so` berjalan di perangkat berpage 16 KB (Android 15+, `arm64`).
- [ ] Penjaga sesi (*Foreground Service*) menjaga sesi hidup di latar belakang, dan perintah ADB Phantom Process Killer berhasil dijalankan.

**Uji Phase 2 (PTY & terminal):**
- [ ] `libwinmobile_pty.so` ikut terpaket dan terbaca di perangkat (periksa juga di `BUILD_REPORT.md`).
- [ ] `vim`, `htop`, dan warna TrueColor tampil benar di terminal.
- [ ] Salin/Tempel, scrollback, dan tombol khusus (`Ctrl`, `Alt`, `Esc`, `Tab`, panah).
- [ ] Keyboard fisik: `Ctrl+C`, `Ctrl+D`, `Ctrl+Z`, `Ctrl+Shift+C/V`.
- [ ] Tombol `F1–F12`, seleksi teks sentuh (Pilih/Salin), ketuk URL, multi-tab (tambah/tutup/pindah tab, sesi tetap hidup di tab latar), dan scroll wheel mouse.

**Uji Phase 3 dan 4 (fitur sudah dibangun, build CI lolos; tinggal diuji di HP):**
- [ ] Phase 3: `winmobile-daemon` di perangkat nyata (jalan dari `nativeLibraryDir`, unduh HTTPS resume + SHA-256, ekstrak `.tar.xz` rootfs sungguhan, pasang distro lewat daemon (dan jalur cadangan Kotlin bila daemon tidak ada), snapshot/restore Ubuntu/Alpine, tab Proses/Sesi di Manajer Tugas (`ps`/`kill`), sesi latar belakang bertahan saat jendela ditutup).
- [ ] Phase 4, penerapan otomatis: saat server menyala, izin aktif dan Phantom Process Killer mati tanpa menekan tombol; sakelarnya bisa dimatikan.
- [ ] Phase 4, server: `elevated id` di terminal Android /sh menampilkan `uid=2000(shell)`; baris "Server elevated" di Linux Manager sesuai keadaan. (Pairing, server aktif, "Aktifkan izin", dan "Matikan Phantom Process Killer" sudah dicoba di HP, tetapi hasilnya belum dicatat di sini; centang setelah ada log atau konfirmasi.)
- [ ] Phase 4, root: perintah distro berjalan lewat `chroot` dengan `unshare`; tidak ada mount tersisa; hapus distro tidak menyentuh `/sdcard`.
- [ ] Phase 4, Alat Root: daftar/mulai/hentikan LXC, tampilan `iptables`, dan daftar USB.

**Uji Phase 5 (AVF & QEMU; fitur sudah dibangun, build CI lolos; tinggal diuji di HP):**
- [ ] Deteksi AVF di kartu "Virtualisasi Kernel (AVF & QEMU)": `VirtualizationService`, fitur `android.software.virtualization_framework`, `ro.boot.hypervisor.*`, `/dev/kvm`, dan aplikasi VM Debian resmi terbaca benar di HP Android 15/16+ yang mendukung `pKVM`; di HP tanpa dukungan dan di `armeabi-v7a` kartu mengarahkan ke fallback QEMU TCG.
- [ ] Jembatan SSH/vsock: simpan host/port/user, uji koneksi TCP + banner SSH, salin perintah `ssh`/`sftp`, dan `ssh` terbuka di `PtyTerminalWindow` sampai masuk ke VM Debian resmi.
- [ ] Di VM Debian resmi AVF: `systemd` aktif (`systemctl is-system-running`) dan Docker/Podman bisa menjalankan kontainer (tujuan Phase 5).
- [ ] `libqemu-system-aarch64.so` (`arm64-v8a`) dan `libqemu-system-arm.so` (`armeabi-v7a`) bisa dieksekusi dari `nativeLibraryDir` tanpa galat linker/W^X (`--version` jalan). Periksa juga alignment segmen LOAD 16 KB pada binary `arm64-v8a` di HP berpage 16 KB (belum diperiksa di `BUILD_REPORT.md`).
- [ ] Firmware UEFI (`edk2-*-code.fd`) dan `efi-virtio.rom` dari `assets/qemu/` terbaca dan dipakai saat VM mulai.
- [ ] Pengelola image: buat image sparse `.img` baru, baca ukuran virtual header `.qcow2`, dan pilih file `.iso`.
- [ ] Boot VM sungguhan: guest `arm64` di `arm64-v8a` (TCG, dan KVM bila `/dev/kvm` tersedia) dan guest `armhf` di `armeabi-v7a` (TCG) sampai prompt login; log serial tampil di UI; Mulai/Hentikan VM bersih (tidak ada proses `qemu` tersisa).
- [ ] Pengaturan VM: RAM slider dibatasi RAM host, CPU core selector berlaku di guest (`nproc`), pilihan `AUTO`/`KVM`/`TCG` (KVM tanpa `/dev/kvm` gagal dengan pesan jelas atau jatuh ke TCG), dan pratinjau/salin perintah sesuai yang dijalankan.
- [ ] Port forwarding SSH otomatis (`hostfwd`): `ssh` dari Terminal PTY ke guest lewat port yang diteruskan berhasil.
- [ ] Folder bersama 9p: peringatan izin Akses Semua File dan peringatan folder tidak ada muncul sesuai keadaan; di guest `mount -t 9p` membaca dan menulis berkas dari folder HP.

**Uji Phase 6 (display server Tahap 1; build CI lolos, tinggal diuji di HP):**
- [ ] Kartu "Aplikasi Linux" di Linux Manager membuka layarnya; `libwinmobile_display.so` termuat dan data XKB tersalin (kedua ABI, termasuk HP berpage 16 KB).
- [ ] Server bisa dinyalakan/dimatikan berulang tanpa crash; skrip `wm-gui` ada di rootfs.
- [ ] `apt install foot` (Alpine: `apk add foot`) lalu `wm-gui foot` memunculkan jendela yang bisa diketik.
- [ ] Aplikasi GTK/Qt tampil benar (popup, skala teks, warna).
- [ ] Sentuhan (ketuk, tahan, geser, dua jari), keyboard layar, tombol khusus, dan keyboard fisik.
- [ ] Clipboard teks dua arah.
- [ ] Beberapa jendela: pindah/tutup tab, putar layar, keluar lalu masuk lagi.
- [ ] Kelancaran serta pemakaian baterai/RAM dengan render CPU.
- [ ] Mode Seamless: geser, ubah ukuran, snap, maksimalkan, ikon taskbar, landscape dan potret.
- [ ] XWayland: `wm-x11 xeyes` dan aplikasi X11 lain.
- [ ] Peluncur: Pasang dan Buka aplikasi tanpa terminal.
- [ ] Mode trackpad, klik tengah, teks non-ASCII, dan kunci kursor di game.
- [ ] Akselerasi GPU (VirGL): sakelar aktif, renderer `virgl`, dibandingkan dengan tanpa GPU.

**Uji Phase 7–8 (dikerjakan setelah fiturnya selesai dibangun):**
- [ ] Phase 7: audio, kamera, USB, jaringan, dan integrasi desktop.
- [ ] Phase 8: Box64/FEX-Emu dan aplikasi Windows lewat Wine.

---

## 5. Cara Mengerjakan di GitHub (Rekomendasi Branch & Milestone)

Disarankan membagi pengembangan menjadi GitHub **Milestones**:

1. `v1.1-proot-native` → Phase 0 + Phase 1 (`libproot.so` untuk `arm64-v8a` + `armeabi-v7a`, `link2symlink`, SHA-256, Phantom Process Killer guide)
2. `v1.2-real-pty` → Phase 2 (C/C++ `forkpty` + xterm-256color + keyboard/mouse penuh)
3. `v1.3-rust-daemon` → Phase 3 (`winmobile-daemon` + snapshot + background sessions)
4. `v1.4-elevated-mode` → Phase 4 (Shizuku tertanam + `su`/`chroot`/`unshare`)
5. `v2.0-gui-display` → Phase 6 + Phase 7 (X11/Wayland compositor + Turnip/Zink/VirGL + Audio AAudio + `.desktop` app integration + HDMI Desktop)
6. `v2.5-avf-qemu` → Phase 5 (AVF/pKVM Debian/Ubuntu kernel asli + Docker + `systemd`)
7. `v3.0-box64-wine` → Phase 8 (Box64/FEX-Emu + Wine/DXVK)
8. `v3.1-pengujian` → Phase 9 (uji di perangkat nyata untuk semua phase)

### Konvensi Branch
- `main` — rilis stabil yang selalu lolos build CI.
- `feat/native-pty` — modul JNI PTY & emulator terminal.
- `feat/rust-daemon` — daemon IPC & extractor rootfs.
- `feat/wayland-x11` — compositor / display server native.
- `feat/avf-qemu` — virtualisasi kernel asli.

---

## 6. Catatan Keamanan & Distribusi (Non-Play Store)

- **Windows Mobile** ditujukan untuk distribusi **sideload / GitHub Releases** (APK langsung), karena izin tingkat lanjut seperti `QUERY_ALL_PACKAGES`, `MANAGE_EXTERNAL_STORAGE`, `REQUEST_INSTALL_PACKAGES`, `WRITE_SETTINGS`, `SYSTEM_ALERT_WINDOW`, dan `AccessibilityService` dibatasi oleh kebijakan Google Play.
- Selalu verifikasi checksum **SHA-256** setiap tarball rootfs dan binary native (`proot`, `qemu`, `box64`, `mesa`).
- Jangan pernah membundel binary tanpa lisensi yang jelas atau tanpa menyertakan pemberitahuan lisensi open-source (`GPL`, `MIT`, `Apache-2.0`, `BSD`) di repositori GitHub.
