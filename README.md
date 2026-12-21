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
- **Pengelola RootFS Linux** — Unduh (dengan verifikasi SHA-256) atau impor arsip lokal `.tar.gz` / `.tar.xz` untuk **Ubuntu 24.04 Base**, **Alpine Linux**, **Debian 12**, **Arch Linux**, **Fedora** & **Kali NetHunter**, plus deteksi otomatis backend `PRoot`, `su/chroot`, dan VM Debian **AVF**.
- **Pusat Izin Sistem & Aksesibilitas** — Kontrol kecerahan layar asli, pemasangan APK langsung, statistik aplikasi terbaru, layanan `AccessibilityService` (kunci layar, screenshot, recents, notifikasi, dialog daya), serta pemberian izin sistem lewat **Mode Elevated** (lihat di bawah) atau skrip ADB 1-baris.
- **Mode Elevated (tanpa root dan tanpa PC)** — Shizuku ditanam langsung di aplikasi (`shizuku-embedded/`). Dari kartu **Mode Elevated** di Pusat Izin: pairing Wireless Debugging lewat notifikasi, **Aktifkan izin** (memberi izin sistem sekaligus), **Matikan Phantom Process Killer**, dan **Nyalakan server**.

---

## Struktur Proyek Singkat

```text
app/src/main/
├── jniLibs/<abi>/              # libproot.so + libproot-loader.so (dibangun otomatis, tidak di-commit)
├── res/
│   ├── drawable/               # Wallpaper Bloom & ikon launcher adaptif
│   ├── font/                   # Font lokal (Inter, Plus Jakarta Sans, JetBrains Mono)
│   └── xml/                    # Konfigurasi FileProvider & AccessibilityService
└── java/com/example/
    ├── MainActivity.kt         # Entry point, mode Potret vs Landscape, flyouts & taskbar
    ├── data/                   # Model, DataStore, Kernel Bridge, RootFS, Izin, Privilege Bridge, Mode Elevated
    ├── service/                # FluentAccessibilityService, SessionKeepAliveService, ElevatedPairingService
    └── ui/
        ├── components/         # Glass surfaces, Windows 11 window chrome, 3D Fluent icons
        ├── screens/            # Desktop, DesktopWindowHost, Taskbar, Start, Terminal, Linux Manager, Pusat Izin
        └── theme/              # ColorScheme, Typography, Theme tokens

native-proot/       # Skrip build libproot.so + libproot-loader.so (arm64-v8a, armeabi-v7a)
native-pty/         # PTY native (C/C++ JNI) untuk terminal
winmobile-daemon/   # Daemon Rust (unduh, ekstrak rootfs, snapshot, proses, sesi)
shizuku-embedded/   # Shizuku + Shizuku-API yang ditanam, plus modul :shizuku-adb (lihat README di dalamnya)
display-server/     # Kerangka awal display server (belum diimplementasikan)
```

---

## PRoot Non-Root (Ubuntu / Alpine di Android 10–16)

Konfigurasi Gradle (`useLegacyPackaging = true`) dan Manifest (`extractNativeLibs="true"`) sudah aktif untuk melewati batasan eksekusi W^X Android 10+.

`libproot.so` dan `libproot-loader.so` **dibangun otomatis** untuk `arm64-v8a` dan `armeabi-v7a` oleh task Gradle `buildNativeProot` (lewat `native-proot/build.sh`) dan ditempatkan di `app/src/main/jniLibs/<abi>/`. `libtalloc` di-link statis ke `libproot.so`, jadi tidak ada `libtalloc.so` terpisah dan tidak ada yang perlu disalin manual. Task ini hanya jalan di Linux dan bila NDK `27.2.12479018` ditemukan; detail dan jalur manual ada di [`app/src/main/jniLibs/arm64-v8a/README_PROOT.md`](./app/src/main/jniLibs/arm64-v8a/README_PROOT.md).

Saat aplikasi berjalan, **Windows Mobile** otomatis mendeteksi `nativeLibraryDir/libproot.so` dan mengatur `PROOT_LOADER` serta `LD_LIBRARY_PATH`.

---

## Mode Elevated (tanpa root dan tanpa PC)

Memberi aplikasi izin tingkat tinggi (`WRITE_SECURE_SETTINGS`, `DUMP`, akses penggunaan, kelola semua file, dan lainnya) dan menyalakan server Shizuku bawaan, semuanya dari dalam aplikasi. Butuh **Android 11+**, Wi-Fi tersambung, dan **Debugging nirkabel** menyala.

1. Aktifkan Debugging nirkabel di Opsi Pengembang.
2. Buka **Pusat Izin → kartu Mode Elevated → Pairing lewat notifikasi**. Buka layar "Pairing perangkat dengan kode" di Pengaturan, tetap di sana, lalu ketik kode 6 angka di kolom notifikasi. Pairing cukup sekali.
3. Tekan **Aktifkan izin**, lalu **Periksa Ulang Status Izin**. Tombol **Matikan Phantom Process Killer** dan **Nyalakan server** ada di kartu yang sama.

Batasan yang perlu diketahui:
- Server berhenti bila Debugging nirkabel dimatikan, dan juga setelah HP di-restart. Selama Mode Elevated dipakai, Debugging nirkabel harus tetap menyala.
- Kunci pairing tersimpan di data aplikasi. Menghapus aplikasi atau datanya berarti pairing diulang. APK debug dari CI memakai `debug.keystore` baru di setiap build, jadi memasang APK yang lebih baru berarti menghapus yang lama lebih dulu, lalu pairing ulang.
- Pairing, Aktifkan izin, server, perintah lewat server (user service), dan Matikan Phantom Process Killer sudah dicoba di perangkat nyata. Rinciannya ada di [`shizuku-embedded/README.md`](./shizuku-embedded/README.md), termasuk cara kerja, penggantian nama agar tidak bentrok dengan Shizuku asli, dan lisensi.

---

## Build Lokal

- **Android Studio / Gradle:** **JDK 21**, `minSdk 24`, `compileSdk/targetSdk 37`. Modul Shizuku dikompilasi dengan Java 21, jadi JDK yang lebih rendah gagal saat kompilasi.
- Siapkan sekali:
  ```bash
  cp -n .env.example .env
  keytool -genkeypair -v -keystore debug.keystore -storepass android -keypass android \
    -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Android Debug,O=Android,C=US"
  ```
  (`debug.keystore` di-gitignore; CI membuatnya dengan perintah yang sama.)
- Jalankan build debug:
  ```bash
  ./gradlew :app:assembleDebug
  ```
  Perintah ini juga membangun modul Shizuku yang dibutuhkan `:app`. Pembangunan PRoot native dan daemon Rust memerlukan NDK `27.2.12479018` (lihat `ROADMAP.md`, Phase 0).

> **Catatan Distribusi:** Aplikasi ini menggunakan izin tingkat lanjut (sideload / GitHub Releases) dan **tidak** ditargetkan untuk Google Play Store.

---

## Status Pengembangan

Rencana lengkap dan daftar centang per phase ada di:

**➡️ [Lihat ROADMAP.md](./ROADMAP.md)**

Ringkasnya:
- **Phase 0–3** (build CI/NDK, PRoot native, PTY terminal, daemon Rust `winmobile-daemon`): kode selesai dan build CI lolos. Belum diuji di HP; pengujian dikumpulkan di Phase 9.
- **Phase 4** (Mode Elevated): Shizuku tertanam, pairing lewat notifikasi, Aktifkan izin, server, perintah lewat server, dan Matikan Phantom Process Killer sudah diuji di HP. Masih terbuka: menjalankannya otomatis saat server menyala, dan backend root (`su`/`chroot`/LXC).
- **Phase 5–8** (AVF/pKVM dan QEMU, GUI Wayland/X11 dengan akselerasi GPU, audio dan integrasi desktop, Box64/Wine): belum dikerjakan.
- **Phase 9**: pengujian di perangkat nyata untuk semua phase.
