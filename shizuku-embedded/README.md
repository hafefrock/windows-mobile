# shizuku-embedded

Phase 4 (mode elevated): Shizuku ditanam di dalam aplikasi, tanpa root dan tanpa PC.

## Cara kerja
- `fetch-upstream.sh` mengunduh sumber Shizuku dan Shizuku-API pada commit yang dikunci ke `upstream/` (tidak di-commit).
- Modul yang dipakai: `aidl`, `shared`, `server-shared`, `rish`, `provider`, `api` (dari Shizuku-API) serta `server`, `starter`, `common` (dari Shizuku).
- Server dijalankan lewat Wireless Debugging (pairing di dalam aplikasi), sebagai UID 2000 (shell). Tanpa root.

## Batasan Android
Wireless Debugging harus aktif dan kode pairing dimasukkan; server perlu dijalankan ulang setelah reboot.

## Status
- [x] Pin sumber upstream dan skrip unduh
- [ ] Hubungkan modul ke Gradle
- [ ] Server + starter (native, arm64-v8a & armeabi-v7a)
- [ ] Pairing Wireless Debugging dan klien ADB
- [ ] Sambungkan ke PrivilegeBridge dan Linux Manager
- [ ] Ganti package/authority/izin agar tidak bentrok dengan Shizuku asli

Belum diuji di perangkat.
