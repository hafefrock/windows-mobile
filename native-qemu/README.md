# native-qemu

Modul skrip build lintas-kompilasi QEMU untuk Windows Mobile (**Phase 5 — Fallback tanpa AVF/pKVM**).

- **Target ABI**: `arm64-v8a` (`qemu-system-aarch64`, `qemu-system-x86_64`, `qemu-img`) dan `armeabi-v7a` (`qemu-system-arm`, `qemu-img`).
- **Status**: skrip & integrasi aplikasi siap; binary `.so` **belum** dibangun otomatis oleh `preBuild` Gradle karena kompilasi penuh QEMU beserta dependensinya (`glib`, `pixman`, `zlib`, `libffi`, `slirp`) membutuhkan waktu lama dan paket host (`meson`, `ninja`, `pkg-config`, `python3`).
- **Output**: `app/src/main/jniLibs/<abi>/libqemu-system-*.so` (dan `libqemu-img.so`).
- Semua binary `arm64-v8a` wajib selaras halaman **16 KB** (`-Wl,-z,max-page-size=16384`).

## Cara Pakai

### 1. Lewat NDK (di Linux x86_64 / GitHub Actions)

Workflow otomatis tersedia di `.github/workflows/native-qemu.yml` (jalankan manual lewat **workflow_dispatch** atau saat push ke `native-qemu/`). Untuk build manual:

```bash
export ANDROID_NDK_HOME=$ANDROID_HOME/ndk/27.2.12479018
./native-qemu/build-deps.sh arm64-v8a
SYSROOT_DEPS=$PWD/native-qemu/.sysroot/arm64-v8a ./native-qemu/build.sh arm64-v8a aarch64
./native-qemu/build-deps.sh armeabi-v7a
SYSROOT_DEPS=$PWD/native-qemu/.sysroot/armeabi-v7a ./native-qemu/build.sh armeabi-v7a arm
```

Skrip ini membangun dependensi statis (`zlib`, `libffi`, `pixman`, `glib`, `libslirp`) ke `native-qemu/.sysroot/<abi>`, lalu mengompilasi QEMU serta memeriksa alignment segmen LOAD `0x4000` untuk `arm64-v8a`.

### 2. Alternatif Cepat (Tanpa Build Ulang APK)

Push binary `qemu-system-*` hasil build NDK/Termux ke `/data/local/tmp/`:

```bash
adb push qemu-system-aarch64 /data/local/tmp/qemu-system-aarch64
adb shell chmod 755 /data/local/tmp/qemu-system-aarch64
```

Atau impor langsung melalui tombol **Impor Binary QEMU** di kartu **Virtualisasi Kernel (AVF & QEMU)** pada jendela **Linux Manager** (catatan: Android API 29+ membatasi eksekusi dari `filesDir` karena W^X SELinux — gunakan `jniLibs` atau `/data/local/tmp/` bila eksekusi diblokir).

## Lisensi

QEMU berlisensi GPL-2.0. Pastikan menyertakan pemberitahuan lisensi dan akses sumber sesuai GPL saat mendistribusikan APK yang membundel binary QEMU.
