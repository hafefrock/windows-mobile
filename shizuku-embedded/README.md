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
- `:app` bergantung pada `:api`, `:provider`, dan `:shizuku-adb` (lihat "Penyambungan ke :app").

## Peran manager
Server Shizuku mengira ada satu aplikasi "manager": ke aplikasi itulah binder dikirim, dari situ
konfirmasi izin diminta, dan hanya UID-nya yang boleh memanggil perintah tingkat manager. Di sini
yang berperan sebagai manager adalah `:app` (Windows Mobile). Karena itu `MANAGER_APPLICATION_ID`
harus sama dengan `applicationId` di `app/build.gradle.kts`
(`com.aistudio.fluentdesktop.qvxkmr`); kalau tidak, server langsung keluar dengan kode 50.

## Batasan Android
Wireless Debugging harus aktif dan kode pairing dimasukkan; server perlu dijalankan ulang setelah reboot.
Dialog "Pairing perangkat dengan kode" hilang bila pengguna pindah aplikasi, jadi dialog itu harus tampil
bersama aplikasi (layar terbagi atau jendela mengambang). Manager Shizuku asli mengatasinya dengan
notifikasi berkolom balasan; itu belum dibuat di sini.

## Penyambungan Gradle
- `settings.gradle.kts` memetakan 10 modul: 9 dengan nama proyek yang sama seperti upstream
  (`:aidl`, `:shared`, `:api`, `:provider`, `:rish`, `:server-shared`, `:server`, `:starter`, `:common`)
  ditambah `:shizuku-adb` (milik Windows Mobile, bukan upstream).
- `shizuku-defaults.gradle` (dipanggil dari `build.gradle.kts` root) menggantikan pengaturan bawaan
  upstream: compileSdk 37, minSdk 24, NDK 27.2.12479018, Java 21. Tidak menyentuh `:app`.
- Dependensi di `gradle/libs.versions.toml`: hidden-api 4.4.0, refine 4.4.0, boringssl, libcxx 27.0.12077973
  (mengikuti NDK 27), bcpkix, hiddenapibypass.
- File upstream yang diubah untuk build: `Shizuku/server/build.gradle` (plugin `kotlin.android` dihapus,
  AGP 9 punya Kotlin bawaan) dan `Shizuku-API/rish/build.gradle` (libcxx dari version catalog).
- `:shizuku-adb` (`adb-core/build.gradle`): file Kotlin dari `Shizuku/manager/.../adb` dan `ktx/Log.kt`
  disalin saat build lewat task `Sync` ke `build/generated`, sehingga file di `manager/` tidak diubah.
  CMake membangun `libadb.so` (pairing) dan `libshizuku.so` (starter) dari sumber native upstream apa adanya.
  Catatan penting AGP 9: folder hasil Sync HARUS didaftarkan lewat `sourceSets.main.kotlin.directories`.
  Bila didaftarkan lewat `java.srcDir`, Kotlin-nya tidak dikompilasi, build tetap hijau, dan kelasnya
  tidak ada (baru ketahuan saat `:app` gagal dengan "Unresolved reference 'manager'"). Semua task
  `compile*` dibuat bergantung pada Sync, dan `rikkax core` ditambahkan eksplisit karena POM `core-ktx`
  menandainya opsional. `lifecycle-livedata-core` diekspos sebagai `api` karena `AdbMdns` memakai `Observer`.
- CI: workflow `Shizuku Modules` (`.github/workflows/shizuku-modules.yml`, Java 21) membangun
  `assembleDebug` untuk modul-modulnya. `android-build.yml` (Java 21, jalan juga di branch ini) membangun
  seluruh proyek termasuk `:app`.
- Sementara: `:shizuku-adb:assembleDebug` dikaitkan ke `:common:assembleDebug` di `shizuku-defaults.gradle`
  karena `shizuku-modules.yml` belum memanggilnya langsung. Hapus blok itu setelah workflow menambah
  `:shizuku-adb:assembleDebug` ke baris `./gradlew`.

## Penyambungan ke :app
- `app/build.gradle.kts`: `implementation(project(":api"))`, `:provider`, `:shizuku-adb`; Java 21
  (javac menolak memakai kelas berversi lebih tinggi dari targetnya).
- `app/src/main/AndroidManifest.xml`: izin `${applicationId}.permission.MANAGER` (signature) dan
  `...permission.API_V23` (dangerous) dideklarasikan di sini, ditambah `ShizukuProvider` dengan authority
  `${applicationId}.shizuku` (penerima binder dari server).
- `com.example.data.ElevatedModeManager`: pairing (`AdbPairingClient`), pencarian port lewat mDNS,
  menjalankan perintah shell lewat `AdbClient`, dan menyalakan server (`libshizuku.so --apk=...`).
- `com.example.ui.ElevatedModeViewModel` + `com.example.ui.screens.ElevatedModeCard`: kartu "Mode Elevated"
  di Pusat Izin (`PermissionsHubWindow`): pairing, nyalakan server, aktifkan izin via ADB.
- `PrivilegeBridge`: daftar perintah izin dipusatkan (`grantCommands`), dipakai skrip ADB, jalur root,
  dan mode elevated; status `isElevatedServerRunning` dari `Shizuku.pingBinder()`.
- `Shizuku.newProcess` private di API ini. Menjalankan perintah lewat server (tanpa Wireless Debugging
  menyala) butuh user service (AIDL + penanganan `sendUserService` di provider), belum dibuat.

## Penggantian nama (agar tidak bentrok dengan Shizuku asli)
Yang diganti: application id manager menjadi `com.aistudio.fluentdesktop.qvxkmr`, dan nama izin menjadi
`com.aistudio.fluentdesktop.qvxkmr.permission.API_V23` serta `...permission.MANAGER`. Nilai ini ditulis
di lima file, semuanya diberi komentar "Windows Mobile: diubah" dan harus tetap sama:
- `Shizuku/server/.../ServerConstants.java`
- `Shizuku/server/.../BinderSender.java`
- `Shizuku/starter/.../ServiceStarter.java` (untuk mencari provider manager)
- `Shizuku-API/provider/.../ShizukuProvider.java`
- `Shizuku-API/provider/src/main/AndroidManifest.xml` (uses-permission)

Yang sengaja tidak diganti:
- Nama package kelas (`rikka.shizuku`, `moe.shizuku.starter`, package AIDL). Tidak bisa bentrok antar
  aplikasi, sedangkan mengubahnya menyentuh JNI, deskriptor binder, dan perintah `app_process`.
- Kunci Bundle/extra (`moe.shizuku.privileged.api.intent.extra.BINDER`), action broadcast, dan meta-data
  `moe.shizuku.client.V3_SUPPORT`. Hanya dipakai antara server dan aplikasi sendiri, tidak terdaftar global.
- `PACKAGE_NAME` di `Shizuku/manager/src/main/jni/starter.cpp`. Hanya dipakai sebagai cadangan bila starter
  dijalankan tanpa `--apk=`; aplikasi selalu memberi `--apk=<jalur APK>`.

## Status
- [x] Sumber upstream ditanam (`Shizuku` `b844bc4`, `Shizuku-API` `5ab1d6f`)
- [x] Hubungkan modul ke Gradle (build CI lolos)
- [x] Pairing Wireless Debugging + klien ADB + starter (modul `:shizuku-adb`, Kotlin-nya terkompilasi, CI lolos)
- [x] Ganti application id manager dan nama izin (CI lolos)
- [x] Sambungkan ke `:app`: dependensi, Java 21, izin, `ShizukuProvider`, kartu Mode Elevated (CI lolos)
- [ ] Workflow `shizuku-modules.yml` memanggil `:shizuku-adb:assembleDebug` langsung, lalu hapus pengait sementara
- [ ] Uji di perangkat: pairing, nyalakan server, aktifkan izin via ADB
- [ ] Pairing lewat notifikasi berkolom balasan (tanpa layar terbagi)
- [ ] User service (AIDL) agar perintah bisa dijalankan lewat server tanpa Wireless Debugging
- [ ] Hubungkan `PrivilegeBridge`/Linux Manager ke server (mis. mematikan Phantom Process Killer otomatis)

Hanya diverifikasi sampai build CI; belum diuji di perangkat.
