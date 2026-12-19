# Bundel PRoot Native (Non-Root Android 10–16)

Konfigurasi Gradle (`useLegacyPackaging = true`) dan Manifest (`extractNativeLibs="true"`)
sudah diaktifkan pada proyek **Windows Mobile**.

Untuk menjalankan **Ubuntu 24.04 / Alpine Linux** langsung tanpa root dan tanpa Termux
di HP Android 10–16 (lolos batasan W^X SELinux), salin 3 file binary **arm64-v8a** ini
ke folder ini (`app/src/main/jniLibs/arm64-v8a/`):

1. `libproot.so`
2. `libproot-loader.so`
3. `libtalloc.so`

Saat APK di-build ulang, **Windows Mobile** otomatis mendeteksi `nativeLibraryDir/libproot.so`
dan mengatur `PROOT_LOADER` serta `LD_LIBRARY_PATH` untuk menjalankan `bash` dan `apt`
sepenuhnya tanpa root.
