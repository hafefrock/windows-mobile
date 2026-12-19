# Windows Mobile

Launcher desktop Android bergaya **Windows 11 Fluent Design** yang dirancang untuk penggunaan penuh di mode **Potret** (mobile desktop) maupun **Landscape** (pengalaman desktop Windows 11 penuh dengan multi-jendela), sekaligus terintegrasi langsung dengan **kernel Linux Android**, **Ubuntu 24.04 Base**, dan **Alpine Linux** tanpa bergantung pada Termux.

> **Ingin menjadikan ini Linux asli (Ubuntu/Debian/GUI/GPU/Docker/AVF/Wayland/x86_64) secara maksimal penuh?**  
> Baca peta jalan rekayasa lengkap di **[`ROADMAP.md`](./ROADMAP.md)**.  
> **Ingin menanamkan AI Lokal 100% Offline (dari RAM 1 GB–24 GB+, `armeabi-v7a` & `arm64-v8a`)?**  
> Baca katalog model & arsitektur lengkap di **[`AI_ROADMAP.md`](./AI_ROADMAP.md)**.

---

## Fitur Utama Saat Ini

- **Dua Mode Pengalaman Adaptif**
  - **Potret:** Desktop mobile bergaya Windows Mobile lengkap dengan widget jam, grid ikon aplikasi, taskbar bawah, dan jendela mengambang.
  - **Landscape (Desktop PC Penuh):** Kolom ikon vertikal di sisi kiri, wallpaper terbuka lebar, taskbar ramping 48dp (Widgets, kotak Cari, aplikasi tersemat, indikator jendela terbuka, system tray, jam, dan tombol *Tampilkan Desktop*), menu Start 6 kolom, serta **multi-jendela** (geser, minimalkan, maksimalkan layar penuh, dan Snap Kiri/Kanan 50/50).
- **Ikon Sistem 3D Fluent** — 9 ikon sistem desktop kustom berlapis ala Windows 11 (`PC Ini`, `Ubuntu OS`, `Terminal`, `Task Mgr`, `File`, `Pengaturan`, `Personalisasi`, `Toko App`, `Sampah`) sementara aplikasi Android tetap memakai ikon aslinya.
- **Integrasi Kernel Linux Langsung** — Terminal (`/system/bin/sh` tanpa Termux), File Explorer filesystem Android/Linux, dan Task Manager telemetri `/proc` real-time.
- **Pengelola RootFS Linux** — Unduh (dengan verifikasi SHA-256) atau impor arsip lokal `.tar.gz` / `.tar.xz` untuk **Ubuntu 24.04 Base**, **Alpine Linux**, **Debian 12**, **Arch Linux**, **Fedora** & **Kali NetHunter**, plus deteksi otomatis backend `PRoot`, `su/chroot`, Shizuku, dan VM Debian **AVF**.
- **Pusat Izin Sistem & Aksesibilitas** — Kontrol kecerahan layar asli, pemasangan APK langsung, statistik aplikasi terbaru, layanan `AccessibilityService` (kunci layar, screenshot, recents, notifikasi, dialog daya), serta skrip ADB 1-baris.

---

## Struktur Proyek Singkat

```text
app/src/main/
├── jniLibs/arm64-v8a/          # Tempat binary native PRoot (lihat README_PROOT.md)
├── res/
│   ├── drawable/               # Wallpaper Bloom & ikon launcher adaptif
│   ├── font/                   # Font lokal (Inter, Plus Jakarta Sans, JetBrains Mono)
│   └── xml/                    # Konfigurasi FileProvider & AccessibilityService
└── java/com/example/
    ├── MainActivity.kt         # Entry point, mode Potret vs Landscape, flyouts & taskbar
    ├── data/                   # Model, DataStore, Kernel Bridge, RootFS, Izin, Privilege Bridge
    ├── service/                # FluentAccessibilityService
    └── ui/
        ├── components/         # Glass surfaces, Windows 11 window chrome, 3D Fluent icons
        ├── screens/            # Desktop, DesktopWindowHost, Taskbar, Start, Terminal, Linux Manager
        └── theme/              # ColorScheme, Typography, Theme tokens
```

---

## Mengaktifkan PRoot Non-Root (Ubuntu / Alpine di Android 10–16)

Konfigurasi Gradle (`useLegacyPackaging = true`) dan Manifest (`extractNativeLibs="true"`) sudah aktif untuk melewati batasan eksekusi W^X Android 10+.

Salin 3 binary `arm64-v8a` berikut ke `app/src/main/jniLibs/arm64-v8a/` sebelum membangun ulang APK:
1. `libproot.so`
2. `libproot-loader.so`
3. `libtalloc.so`

Detail langkahnya ada di [`app/src/main/jniLibs/arm64-v8a/README_PROOT.md`](./app/src/main/jniLibs/arm64-v8a/README_PROOT.md).

---

## Build Lokal

- **Android Studio / Gradle:** JDK 11+, `minSdk 24`, `compileSdk/targetSdk 37`.
- Jalankan build debug:
  ```bash
  ./gradlew :app:assembleDebug
  ```

> **Catatan Distribusi:** Aplikasi ini menggunakan izin tingkat lanjut (sideload / GitHub Releases) dan **tidak** ditargetkan untuk Google Play Store.

---

## Langkah Berikutnya

Semua rencana pengembangan lanjutan—termasuk **native PTY (C/C++)**, **daemon Rust (`winmobile-daemon`)**, **PRoot penuh + Shizuku + `su/chroot`**, **AVF/pKVM & QEMU**, **Wayland/X11 GUI dengan akselerasi GPU Turnip/Zink/VirGL**, **audio AAudio**, hingga **Box64/Wine**—didokumentasikan lengkap di:

**➡️ [Lihat ROADMAP.md](./ROADMAP.md)**
