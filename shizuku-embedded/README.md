# shizuku-embedded

Phase 4 (mode elevated): Shizuku ditanam di dalam aplikasi, tanpa root dan tanpa PC.

## Sumber
Diekstrak dari zip yang diunggah (`shizuku-master/`, `shizuku-api/`) oleh workflow
`.github/workflows/shizuku-extract.yml` (salinannya ada di `shizuku-embedded/shizuku-extract.yml`;
harus dipindah ke `.github/workflows/` dari browser). Versi: Shizuku `b844bc4`, Shizuku-API `5ab1d6f`.
Zip Shizuku-API lebih baru dari gitlink submodule Shizuku (`a27f6e4`); selisihnya hanya
Javadoc, penyederhanaan `UserService`, dan build native `rish` (CMake -> ndk-build). Antarmuka AIDL identik.

## Modul
- Dari Shizuku-API: `aidl`, `shared`, `server-shared`, `rish`, `provider`, `api`
- Dari Shizuku: `server`, `starter`, `common`, `shell`, `manager` (hanya adb/starter/jni)
- Server dijalankan lewat Wireless Debugging (pairing di dalam aplikasi), UID 2000 (shell). Tanpa root.

## Batasan Android
Wireless Debugging harus aktif dan kode pairing dimasukkan; server perlu dijalankan ulang setelah reboot.

## Status
- [x] Skrip ekstraksi siap (menunggu dipindah ke .github/workflows/)
- [ ] Sumber upstream ditanam
- [ ] Hubungkan modul ke Gradle
- [ ] Pairing Wireless Debugging + klien ADB (dari manager/adb, jni)
- [ ] Sambungkan ke PrivilegeBridge dan Linux Manager
- [ ] Ganti package/authority/izin agar tidak bentrok dengan Shizuku asli

Belum dibangun, belum diuji di perangkat.
