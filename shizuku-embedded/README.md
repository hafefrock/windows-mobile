# shizuku-embedded

Phase 4 (mode elevated): Shizuku ditanam di dalam aplikasi, tanpa root dan tanpa PC.

## Sumber
Seluruh isi zip yang diunggah (`shizuku-master/`, `shizuku-api/`) sudah diekstrak apa adanya
ke repo ini (commit `7e02954`). Workflow ekstraksi sementara sudah dihapus:
- `shizuku-embedded/Shizuku/`     (commit `b844bc4`)
- `shizuku-embedded/Shizuku-API/` (commit `5ab1d6f`)

Satu-satunya yang dibuang: ikon launcher Shizuku (`ic_launcher*`), dilarang upstream.
Zip Shizuku-API lebih baru dari gitlink submodule Shizuku (`a27f6e4`); selisihnya hanya
Javadoc, penyederhanaan `UserService`, dan build native `rish` (CMake -> ndk-build). Antarmuka AIDL identik.

## Yang dipakai build
- Dari Shizuku-API: `aidl`, `shared`, `server-shared`, `rish`, `provider`, `api`
- Dari Shizuku: `server`, `starter`, `common`
- Milik Windows Mobile: `:shizuku-adb` (`adb-core/`), klien ADB + pairing Wireless Debugging + starter,
  tanpa UI manager. `shell` dan `manager` (UI Shizuku) sengaja tidak dipetakan.
- Server dijalankan lewat Wireless Debugging (pairing di dalam aplikasi), UID 2000 (shell). Tanpa root.

## Batasan Android
Wireless Debugging harus aktif dan kode pairing dimasukkan; server perlu dijalankan ulang setelah reboot.

## Penyambungan Gradle
- `settings.gradle.kts` memetakan 10 modul: 9 dengan nama proyek yang sama seperti upstream
  (`:aidl`, `:shared`, `:api`, `:provider`, `:rish`, `:server-shared`, `:server`, `:starter`, `:common`)
  ditambah `:shizuku-adb` (milik Windows Mobile, bukan upstream).
- `shizuku-defaults.gradle` (dipanggil dari `build.gradle.kts` root) menggantikan pengaturan bawaan
  upstream: compileSdk 37, minSdk 24, NDK 27.2.12479018, Java 21. Tidak menyentuh `:app`.
- Dependensi di `gradle/libs.versions.toml`: hidden-api 4.4.0, refine 4.4.0, boringssl, libcxx 27.0.12077973
  (mengikuti NDK 27), bcpkix, hiddenapibypass.
- File upstream yang diubah: `Shizuku/server/build.gradle` (plugin `kotlin.android` dihapus, AGP 9 punya
  Kotlin bawaan) dan `Shizuku-API/rish/build.gradle` (libcxx dari version catalog).
- `:shizuku-adb` (`adb-core/build.gradle`): file Kotlin dari `Shizuku/manager/.../adb` dan `ktx/Log.kt`
  disalin saat build lewat task `Sync` ke `build/generated`, sehingga file di `manager/` tidak diubah.
  CMake membangun `libadb.so` (pairing) dan `libshizuku.so` (starter) dari sumber native upstream apa adanya.
- CI: workflow `Shizuku Modules` (`.github/workflows/shizuku-modules.yml`, Java 21) membangun
  `assembleDebug` untuk modul-modulnya. Build lolos setelah penambahan `:shizuku-adb` (commit `84d4721`).
  `android-build.yml` untuk `:app` tetap memakai Java 17 dan belum bergantung pada modul ini.
- Sementara: `:shizuku-adb:assembleDebug` dikaitkan ke `:common:assembleDebug` di `shizuku-defaults.gradle`
  karena workflow belum memanggilnya langsung. Hapus blok itu setelah workflow menambah
  `:shizuku-adb:assembleDebug` ke baris `./gradlew`.

## Status
- [x] Sumber upstream ditanam (`Shizuku` `b844bc4`, `Shizuku-API` `5ab1d6f`)
- [x] Hubungkan modul ke Gradle (build CI lolos)
- [x] Pairing Wireless Debugging + klien ADB + starter (modul `:shizuku-adb`, build CI lolos)
- [ ] Workflow memanggil `:shizuku-adb:assembleDebug` langsung, lalu hapus pengait sementara
- [ ] Sambungkan ke PrivilegeBridge dan Linux Manager (`:app` belum bergantung pada modul Shizuku)
- [ ] Ganti package/authority/izin agar tidak bentrok dengan Shizuku asli

Hanya diverifikasi sampai build CI; belum diuji di perangkat.
