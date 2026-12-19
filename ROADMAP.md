# Roadmap Teknis Windows Mobile — Native Linux Desktop (Ubuntu / Alpine / Debian) di Android

Dokumen ini adalah peta jalan rekayasa (**engineering roadmap**) lengkap untuk mengembangkan **Windows Mobile** di GitHub dari *launcher* bergaya Windows 11 menjadi lingkungan **Linux asli semaksimal mungkin di Android** — menggabungkan **Kotlin/Compose**, **C/C++ (NDK/JNI)**, **Rust**, **Wayland/X11**, **Mesa/Vulkan**, dan **virtualisasi hardware (AVF/KVM)**.

---

## 1. Realita Teknis & Batasan Kernel Android (Baca Sebelum Mulai)

> Tidak ada satu aplikasi APK biasa pun yang dapat "menghapus" SELinux atau batasan kernel Android tanpa akses khusus dari sistem operasi. Namun, ada **5 tingkat akses** yang bisa digabungkan secara bertahap agar Windows Mobile berjalan sedekat mungkin dengan Linux desktop asli:

| Tingkat | Mekanisme | Root? | Kecepatan | Dukungan `apt`/`systemd`/GUI | Batasan Utama |
|---|---|---|---|---|---|
| **L1 — User Space** | `PRoot` (`libproot.so` + `libtalloc.so`) | Tidak | Sedang (overhead `ptrace`) | `apt`, `bash`, `python`, `node`, X11/Wayland GUI, **tanpa `systemd`** | Tidak bisa `mount`, `iptables`, Docker daemon, atau ubah `/system` |
| **L2 — Elevated Non-Root** | **ADB Wireless / Shizuku** + `PRoot` | Tidak | Sedang | Grant izin otomatis, matikan *Phantom Process Killer*, jalankan `proot` di `/data/local/tmp` | Tetap di bawah SELinux `shell` UID 2000 |
| **L3 — Virtualisasi Resmi** | **Android Virtualization Framework (AVF / pKVM)** | Tidak (Android 15/16+, SoC didukung) | **Sangat Cepat (near-native)** | **Kernel Linux sendiri**, **`systemd` asli**, `apt`, **Docker**, Wayland/VirGL | Hanya perangkat yang mengaktifkan `pKVM`/Linux Terminal |
| **L4 — Rooted Linux** | **`su` + `chroot` / `unshare` / LXC** | Ya (Magisk / KernelSU / APatch) | **Sangat Cepat (native syscall)** | Hampir penuh: `mount`, jaringan, `udev` terbatas, GUI cepat | Bergantung dukungan namespace di kernel vendor |
| **L5 — Custom Kernel / ROM** | Kernel Android custom (Docker, KVM, binder, Wayland) | Ya (Bootloader Unlock) | **Penuh 100%** | Docker, `systemd`, Podman, BPF, GPU accel penuh | Perangkat spesifik & berisiko *bootloop* |

---

## 2. Arsitektur Target Multi-Bahasa (Polyglot Engine)

```
┌──────────────────────────────────────────────────────────────────────┐
│                     UI Layer — Kotlin + Jetpack Compose              │
│   Windows Mobile Desktop (Portrait Mobile + Landscape Windows 11 Full)    │
│   Window Manager · Taskbar · Start Menu · File Explorer · Task Mgr   │
├──────────────────────────────────────────────────────────────────────┤
│              Native Bridge Layer — JNI / Binder / Unix Socket        │
│   PTY Engine · Process Supervisor · IPC Event Stream · Audio Bridge  │
├───────────────┬──────────────────┬──────────────────┬────────────────┤
│   C / C++     │       Rust       │   Display Engine │  Emulation     │
│  (NDK/CMake)  │  (cargo-ndk)     │  Wayland / X11   │  & GPU Layer   │
│               │                  │                  │                │
│ • libproot.so │ • winmobile-daemon  │ • SurfaceView /  │ • Mesa Zink /  │
│ • proot-loader│ • RootFS manager │   ANativeWindow  │   Turnip Vulkan│
│ • libtalloc   │ • Package index  │ • wlroots/Xlorie │ • VirGL server │
│ • PTY/forkpty │ • Socket router  │ • Touch/Mouse/   │ • Box64 / FEX  │
│ • AAudio sink │ • Snapshot/tar   │   Keyboard HID   │ • Wine/Hangover│
├───────────────┴──────────────────┴──────────────────┴────────────────┤
│  Runtime Backends: PRoot (Non-Root) | chroot/LXC (Root) | AVF/QEMU   │
├──────────────────────────────────────────────────────────────────────┤
│           Ubuntu 24.04 · Debian 12 · Alpine · Arch ARM64             │
└──────────────────────────────────────────────────────────────────────┘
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

---

## 4. Peta Jalan Pengembangan (Phase 0 – Phase 8)

### Phase 0 — Setup Repositori GitHub, CI/CD & NDK
**Tujuan:** Menyiapkan fondasi build multi-bahasa (Kotlin + C/C++ + Rust) yang otomatis terkompilasi di GitHub Actions.

- [ ] Tambahkan GitHub Actions (`.github/workflows/android-build.yml`) untuk build APK debug/release + cache Gradle & Cargo.
- [ ] Pasang **Android NDK r27+**, **CMake 3.22+**, dan **`cargo-ndk`** di pipeline CI.
- [ ] Buat struktur modul baru:
  - `native-pty/` (C/C++ NDK: PTY + terminal engine)
  - `native-proot/` (skrip build `libproot.so`, `libproot-loader.so`, `libtalloc.so` untuk `arm64-v8a` & `x86_64`)
  - `winmobile-daemon/` (crate Rust untuk IPC, download + SHA-256, ekstraksi rootfs, supervisor proses)
  - `display-server/` (C/C++: Wayland compositor atau X11 server di atas `SurfaceView`)
- [ ] Tambahkan **SHA-256 verification** untuk setiap image rootfs resmi yang diunduh di `LinuxRootfsManager.kt`.
- [ ] Konfigurasi signing release melalui GitHub Secrets (jangan pernah *commit* keystore produksi).

---

### Phase 1 — Engine PRoot Native Asli (Tanpa Root, Android 10–16)
**Tujuan:** Ubuntu 24.04 / Alpine / Debian benar-benar bisa menjalankan `bash`, `apt update`, `python3`, `git`, `gcc`, `node` di HP non-root tanpa Termux.

- [ ] Bangun 3 binary native `arm64-v8a` dari sumber resmi (atau patch kompatibilitas Android Bionic):
  - `libproot.so`
  - `libproot-loader.so`
  - `libtalloc.so`
- [ ] Tempatkan ketiganya di `app/src/main/jniLibs/arm64-v8a/` (lihat `app/src/main/jniLibs/arm64-v8a/README_PROOT.md`).
- [ ] Tambahkan dukungan **link2symlink** di `PRoot` (`--link2symlink`) agar `dpkg`/`apt` tidak gagal saat mengekstrak *hardlink* di filesystem Android.
- [ ] Bind-mount esensial otomatis:
  - `/dev`, `/dev/pts`, `/proc`, `/sys`, `/sdcard`
  - Fake `/proc/stat`, `/proc/uptime`, `/proc/version` untuk mengatasi pembatasan baca Android 10+.
  - Injeksi otomatis `/etc/resolv.conf` (`1.1.1.1`, `8.8.8.8`), `/etc/hosts`, dan variabel `LANG=C.UTF-8`, `PATH`, `HOME=/root`.
- [ ] Tangani **Android 12–16 Phantom Process Killer** (`max_phantom_processes`):
  - Tampilkan deteksi otomatis & perintah 1-baris ADB (`device_config put activity_manager max_phantom_processes 2147483647`).
  - Jalankan *Foreground Service* khusus (`specialUse` / `systemExempted` di sideload APK) untuk menjaga sesi Linux tetap hidup di background.
- [ ] Dukungan multi-distro tambahan: **Debian 12 Bookworm**, **Arch Linux ARM**, **Fedora Minimal**, **Kali NetHunter Rootless**.

---

### Phase 2 — Real PTY & Terminal Emulator Kelas Desktop
**Tujuan:** Mengganti `ProcessBuilder` satu-perintah menjadi terminal interaktif sejati berbasis PTY + ANSI/VT220/xterm-256color.

- [ ] Implementasikan `native-pty` (C/C++ JNI) dengan `openpty()`/`forkpty()`, *non-blocking I/O*, `ioctl(TIOCSWINSZ)` saat jendela di-resize / Snap Left-Right / Maximize.
- [ ] Bangun **VT100/xterm-256color/TrueColor parser** (atau integrasikan engine emulator terminal open-source seperti `terminal-emulator` dari Termux / `alacritty_terminal` via Rust).
- [ ] Dukung tombol khusus desktop: `Ctrl`, `Alt`, `Esc`, `Tab`, panah, `F1–F12`, *copy/paste* clipboard, *scrollback* besar, URL clickable, dan multi-tab terminal.
- [ ] Dukungan **hardware keyboard & mouse** penuh (Bluetooth / USB OTG): `Ctrl+C`, `Ctrl+D`, `Ctrl+Z`, `Ctrl+Shift+C/V`, *scroll wheel*.

---

### Phase 3 — Rust Daemon (`winmobile-daemon`) & Snapshot RootFS
**Tujuan:** Performa I/O, keandalan background, dan manajemen distro kelas produksi.

- [ ] Buat service daemon lokal (Rust + `tokio` + Unix Domain Socket) yang berkomunikasi dengan Kotlin via JSON/Protobuf/gRPC-local.
- [ ] Fitur daemon:
  - **Resumable Download** + verifikasi checksum SHA-256.
  - **Fast Extractor** (`.tar.gz`, `.tar.xz`, `.tar.zst`) yang mempertahankan *permission* & *symlink* Linux via metadata `.l2s` (kompatibel `--link2symlink`).
  - **Snapshot / Backup / Restore** rootfs Ubuntu/Alpine.
  - **Process Tree Monitor** real-time (PID, CPU%, RSS RAM, `kill -TERM/-KILL`).
  - **Persistent Background Session** (ala `tmux`/daemon agar proses `npm run dev`, `python -m http.server`, `ssh` tetap hidup meski jendela terminal ditutup atau di-minimize).

---

### Phase 4 — Mode Elevated: Shizuku, ADB & Root (`su`/`chroot`/LXC)
**Tujuan:** Membuka kecepatan *native syscall* dan menghapus hambatan SELinux sebatas yang diizinkan perangkat.

- [ ] Integrasi **Shizuku API** resmi (`rikka.shizuku:api`) agar fluent bisa mengeksekusi perintah UID 2000 (*shell*) langsung tanpa kabel PC setelah diaktifkan lewat Wireless Debugging.
- [ ] **Root Backend (`su` / Magisk / KernelSU / APatch)**:
  - Eksekusi `chroot` asli dengan `mount --bind /dev /proc /sys /sdcard /data`.
  - Dukungan `unshare --mount --pid --uts --ipc` jika kernel perangkat mengizinkan namespace penuh.
  - Opsi manajemen **LXC / container** untuk perangkat ber-kernel custom.
  - Opsi **`iptables` / jaringan penuh** & akses USB device langsung di `/dev/bus/usb`.

---

### Phase 5 — Virtualisasi Kernel Asli (AVF / pKVM & QEMU)
**Tujuan:** Menjalankan **kernel Linux asli** dengan **`systemd`**, **Docker**, **Podman**, dan isolasi penuh tanpa root!

- [ ] Integrasi **Android Virtualization Framework (AVF)** di Android 15/16+ (untuk perangkat yang mendukung `pKVM`/VirtualizationService):
  - Kelola VM Debian/Ubuntu langsung dari jendela **Linux Manager** Windows Mobile.
  - Jembatani SSH/vsock lokal ke Terminal & File Explorer Windows Mobile.
- [ ] Fallback **QEMU (`qemu-system-aarch64` / `x86_64`)** untuk HP tanpa dukungan AVF/pKVM:
  - Kompilasi QEMU native via NDK (dengan backend TCG multi-thread / KVM bila root + `/dev/kvm` tersedia).
  - Pengelola file image `.qcow2` / `.img`, RAM slider, CPU core selector, dan port forwarding otomatis.

---

### Phase 6 — Display Server Linux GUI Asli (Wayland / X11) & GPU Acceleration
**Tujuan:** Menjalankan aplikasi desktop Linux asli (**VS Code**, **GIMP**, **LibreOffice**, **Firefox Linux**, **Blender**, **XFCE/KDE/Sway**) langsung di dalam jendela desktop **Windows Mobile**.

- [ ] Pilih & integrasikan backend grafis native:
  - **Opsi A (Cepat & Stabil): Embedded X11 Server** (arsitektur ala `Termux:X11` / `Xlorie`) di atas `SurfaceView` + `AHardwareBuffer` — bisa dirender langsung ke jendela *floating/maximized/snap* Windows Mobile!
  - **Opsi B (Modern): Wayland Compositor** (`wlroots` / `Smithay` di Rust) agar setiap aplikasi Linux menjadi **jendela independen (Seamless Mode)** di desktop Windows Mobile (bisa di-drag, di-snap kiri/kanan, dan muncul di taskbar Windows Mobile!).
- [ ] **Akselerasi GPU Hardware**:
  - **Snapdragon (Adreno)**: `Mesa Turnip` (Vulkan driver) + **`Zink`** (OpenGL di atas Vulkan) untuk akselerasi grafis tanpa root.
  - **Fallback Universal (Mali/PowerVR/Exynos/Dimensity)**: **`VirGL`** (`virgl_test_server_android`) atau `ANGLE` / `llvmpipe`.
- [ ] Input bridge penuh: *multi-touch → gesture/trackpad*, mouse kanan/tengah/scroll, *relative pointer* untuk game, dan *IME keyboard* Android.
- [ ] Clipboard sync dua arah (Android ↔ X11/Wayland).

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

- [ ] Integrasi **Box64 / FEX-Emu** di dalam rootfs ARM64 Ubuntu/Debian untuk menjalankan game & app Linux `amd64`.
- [ ] Integrasi **Wine / Hangover + DXVK** (di atas **Turnip/Zink Vulkan** pada Adreno) untuk aplikasi Windows ringan `.exe`.
- [ ] Launcher khusus `.exe` / `.AppImage` / `.deb` dari `FileExplorerWindow` dengan profil performa per aplikasi.

---

## 5. Cara Mengerjakan di GitHub (Rekomendasi Branch & Milestone)

Disarankan membagi pengembangan menjadi GitHub **Milestones**:

1. `v1.1-proot-native` → Phase 0 + Phase 1 (`libproot.so` + `link2symlink` + SHA-256 + Phantom Process Killer guide)
2. `v1.2-real-pty` → Phase 2 (C/C++ `forkpty` + xterm-256color + keyboard/mouse penuh)
3. `v1.3-rust-daemon` → Phase 3 (`winmobile-daemon` + snapshot + background sessions)
4. `v1.4-elevated-mode` → Phase 4 (Shizuku API + `su`/`chroot`/`unshare`)
5. `v2.0-gui-display` → Phase 6 + Phase 7 (X11/Wayland compositor + Turnip/Zink/VirGL + Audio AAudio + `.desktop` app integration + HDMI Desktop)
6. `v2.5-avf-qemu` → Phase 5 (AVF/pKVM Debian/Ubuntu kernel asli + Docker + `systemd`)
7. `v3.0-box64-wine` → Phase 8 (Box64/FEX-Emu + Wine/DXVK)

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
