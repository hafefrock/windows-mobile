# shizuku-embedded

Phase 4 (mode elevated): Shizuku ditanam di dalam aplikasi, tanpa root dan tanpa PC.

## Sumber
Seluruh isi zip yang diunggah (`shizuku-master/`, `shizuku-api/`) sudah diekstrak apa adanya
ke repo ini (commit `7e02954`). Workflow ekstraksi sementara sudah dihapus, jadi tidak ada
lagi yang perlu dipindah ke `.github/workflows/`:
- `shizuku-embedded/Shizuku/`     (commit `b844bc4`)
- `shizuku-embedded/Shizuku-API/` (commit `5ab1d6f`)

Satu-satunya yang dibuang: ikon launcher Shizuku (`ic_launcher*`), dilarang upstream.
Zip Shizuku-API lebih baru dari gitlink submodule Shizuku (`a27f6e4`); selisihnya hanya
Javadoc, penyederhanaan `UserService`, dan build native `rish` (CMake -> ndk-build). Antarmuka AIDL identik.

## Yang dipakai build
- Dari Shizuku-API: `aidl`, `shared`, `server-shared`, `rish`, `provider`, `api`
- Dari Shizuku: `server`, `starter`, `common`, `shell`, serta kode `manager` (adb, starter, jni)
- Server dijalankan lewat Wireless Debugging (pairing di dalam aplikasi), UID 2000 (shell). Tanpa root.

## Batasan Android
Wireless Debugging harus aktif dan kode pairing dimasukkan; server perlu dijalankan ulang setelah reboot.

## Catatan untuk langkah "Hubungkan modul ke Gradle"
Versi toolchain upstream berbeda dari repo ini, jadi modul tidak bisa langsung di-`include`
tanpa penyesuaian:

| | Repo ini | `Shizuku/` | `Shizuku-API/` |
|---|---|---|---|
| AGP | 9.1.1 | 8.10.1 | 9.5.0 (plugin `com.android.settings`) |
| Kotlin | 2.4.21 | 2.1.21 (plugin `kotlin.android`) | dimatikan (`enableKotlin = false`) |
| NDK | 27.2.12479018 | CMake 3.31+, prefab `boringssl` + `libcxx` | 30.0.16248370 |
| Lain-lain | `minSdk` 24 | plugin `refine`, `autoresconfig`, `materialthemebuilder`; hidden-api 4.4.0 | `compileSdk`/`minSdk` diset lewat settings plugin; hidden-api 4.5.0 |

Perkiraan urutan yang paling kecil risikonya: modul Java murni dulu (`aidl`, `shared`, `api`,
`provider`, `server-shared`), lalu `common`/`starter`/`server`, terakhir kode `manager`
(adb, pairing, jni). Tiap langkah diverifikasi lewat build CI.

## Status
- [x] Sumber upstream ditanam (`Shizuku` `b844bc4`, `Shizuku-API` `5ab1d6f`)
- [ ] Hubungkan modul ke Gradle
- [ ] Pairing Wireless Debugging + klien ADB (dari manager/adb, jni)
- [ ] Sambungkan ke PrivilegeBridge dan Linux Manager
- [ ] Ganti package/authority/izin agar tidak bentrok dengan Shizuku asli

Belum dibangun, belum diuji di perangkat.
