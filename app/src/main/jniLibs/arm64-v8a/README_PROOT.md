# Bundel PRoot Native (Non-Root Android 10–16)

Konfigurasi Gradle (`useLegacyPackaging = true`) dan Manifest (`extractNativeLibs="true"`)
sudah diaktifkan pada proyek **Windows Mobile**.

## Dibangun otomatis

Task Gradle `buildNativeProot` (dijalankan sebelum `preBuild`) memanggil `native-proot/build.sh`
untuk `arm64-v8a` dan `armeabi-v7a`, lalu menaruh hasilnya di `app/src/main/jniLibs/<abi>/`:

1. `libproot.so`
2. `libproot-loader.so`

`libtalloc` di-link **statis** ke `libproot.so`, jadi tidak ada `libtalloc.so` terpisah.

Aturan task:
- Hanya jalan di Linux dan bila NDK `27.2.12479018` ditemukan (`ANDROID_NDK_HOME`, atau
  `$ANDROID_HOME/ndk/27.2.12479018` seperti di GitHub Actions); selain itu dilewati.
- Dilewati per-ABI bila `libproot.so` untuk ABI itu sudah ada.
- Kegagalan hanya memberi peringatan agar build APK tidak ikut mati. Tambahkan
  `-PrequireProot=true` untuk membuatnya gagal keras.
- Berkas hasil build tidak di-commit; CI (`android-build.yml`) membangunnya di setiap build dan
  `BUILD_REPORT.md` memuat pemeriksaan isi APK dan alignment halaman 16 KB.

## Jalur manual (cadangan)

Bila build otomatis tidak bisa dijalankan (mis. bukan di Linux), bangun dua binary di atas dengan
`native-proot/build.sh <abi>` di mesin Linux ber-NDK, lalu salin ke `app/src/main/jniLibs/<abi>/`
sebelum membangun APK.

## Saat aplikasi berjalan

**Windows Mobile** otomatis mendeteksi `nativeLibraryDir/libproot.so` dan mengatur `PROOT_LOADER`
serta `LD_LIBRARY_PATH` untuk menjalankan `bash` dan `apt` sepenuhnya tanpa root.
