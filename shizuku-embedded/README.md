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
- `:app` bergantung pada `:api`, `:provider`, `:shizuku-adb` (compile) dan `:server`, `:starter` (runtime).

## Peran manager
Server Shizuku mengira ada satu aplikasi "manager": ke aplikasi itulah binder dikirim, dari situ
konfirmasi izin diminta, dan hanya UID-nya yang boleh memanggil perintah tingkat manager. Di sini
yang berperan sebagai manager adalah `:app` (Windows Mobile). Karena itu `MANAGER_APPLICATION_ID`
harus sama dengan `applicationId` di `app/build.gradle.kts`
(`com.aistudio.fluentdesktop.qvxkmr`); kalau tidak, server langsung keluar dengan kode 50.

## Batasan Android
Wireless Debugging harus aktif dan kode pairing dimasukkan; server perlu dijalankan ulang setelah reboot.
Dialog "Pairing perangkat dengan kode" hilang bila pengguna pindah aplikasi, sehingga kode diketik di
kolom notifikasi (`ElevatedPairingService`), seperti manager Shizuku asli. Port koneksi berganti setiap
Debugging nirkabel dinyalakan ulang (dicari otomatis lewat mDNS atau diisi manual). Kunci pairing
tersimpan di data aplikasi: menghapus aplikasi atau data berarti pairing diulang. APK debug dari CI
memakai `debug.keystore` baru di tiap build, jadi tiap pemasangan menimpa butuh hapus aplikasi dulu
lalu pairing ulang.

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
  menandainya opsional. `lifecycle-livedata-core` dan `hiddenapibypass` diekspos sebagai `api`
  (`AdbMdns` memakai `Observer`; pairing butuh pengecualian hidden API dari `:app`).
- CI: workflow `Shizuku Modules` (`.github/workflows/shizuku-modules.yml`, Java 21) membangun
  `assembleDebug` untuk modul-modulnya, termasuk `:shizuku-adb:assembleDebug` yang dipanggil langsung.
  `android-build.yml` (Java 21, jalan juga di branch ini) membangun seluruh proyek termasuk `:app`.

## Penyambungan ke :app
- `app/build.gradle.kts`: `implementation(project(":api"))`, `:provider`, `:shizuku-adb`; Java 21
  (javac menolak memakai kelas berversi lebih tinggi dari targetnya). `runtimeOnly(project(":server"))` dan
  `:starter` WAJIB: server dijalankan lewat `app_process` dengan APK aplikasi sebagai CLASSPATH, jadi
  kelas `rikka.shizuku.server.ShizukuService` harus ada di APK. Tanpa keduanya, starter tampak sukses
  (`shizuku_starter exit with 0`) tetapi server mati seketika dan binder tidak pernah datang.
- `app/src/main/AndroidManifest.xml`: izin `${applicationId}.permission.MANAGER` (signature) dan
  `...permission.API_V23` (dangerous) dideklarasikan di sini, ditambah `ElevatedShizukuProvider`
  (turunan `ShizukuProvider`) dengan authority `${applicationId}.shizuku` (penerima binder dari server)
  dan layanan `ElevatedPairingService`.
- `com.example.data.ElevatedModeManager`: pairing (`AdbPairingClient`), pencarian port lewat mDNS,
  menjalankan perintah shell lewat `AdbClient`, dan menyalakan server (`libshizuku.so --apk=...`).
  Memanggil `HiddenApiBypass.addHiddenApiExemptions("L")` sebelum pairing: `Conscrypt.exportKeyingMaterial`
  adalah hidden API, tanpa pengecualian Android menolaknya dengan `NoSuchMethodError`.
- `com.example.service.ElevatedPairingService`: mencari port pairing lewat mDNS dan menerima kode lewat
  kolom balasan di notifikasi, supaya dialog Pengaturan tidak perlu ditinggalkan.
- `com.example.ui.ElevatedModeViewModel` + `com.example.ui.screens.ElevatedModeCard`: satu kartu
  "Mode Elevated" di Pusat Izin (`PermissionsHubWindow`): status izin, pairing, nyalakan server, aktifkan
  izin (lewat server bila aktif, selain itu ADB), log yang bisa disalin, plus "cara lain" (root, salin perintah untuk komputer).
- `PrivilegeBridge`: daftar perintah izin dipusatkan (`grantCommands`), dipakai skrip ADB, jalur root,
  dan mode elevated; status `isElevatedServerRunning` dari `Shizuku.pingBinder()`.

## User service (perintah lewat server)
`Shizuku.newProcess` private di API ini, tetapi `Shizuku.bindUserService` publik, jadi perintah lewat server
dijalankan dengan user service. Tanpa AIDL dan tanpa mengubah sumber upstream; semuanya di `:app`:
- `com.example.data.ElevatedShellService`: kelas `Binder` biasa dengan dua transaksi, `exec(command, timeoutMs)`
  -> (kode keluar, keluaran) dan `destroy` (kode 16777115, yang dicari Shizuku). Dijalankan server di proses
  terpisah lewat `app_process` (CLASSPATH = APK aplikasi, UID shell). Ini bukan proses aplikasi biasa: tidak ada
  Application, jadi jangan memakai API yang butuh proses aplikasi yang sah. `ElevatedShellClient` adalah sisi
  pemanggilnya di aplikasi.
- `com.example.data.ElevatedShizukuProvider`: `ShizukuProvider` bawaan hanya menangani `sendBinder` dan
  `getBinder`. Proses user service menyerahkan binder-nya lewat panggilan provider `sendUserService`
  (lihat `ServiceStarter.sendBinder`), jadi provider turunan ini meneruskannya ke `Shizuku.attachUserService`
  (server hanya mengizinkan manager) dan membalas dengan binder server. Atribut provider di manifest tidak berubah.
- `ElevatedModeManager.runViaServer(command)`: `Shizuku.bindUserService` (non-daemon, tag `elevated_shell`,
  `SHELL_SERVICE_VERSION` dinaikkan bila kode service berubah), menunggu binder maksimal 20 detik, lalu `exec`.
  Panggilan pertama memulai prosesnya sehingga butuh beberapa detik.
- `ElevatedModeViewModel.runPrivileged`: memakai server bila aktif, dan bila gagal atau server mati jatuh ke ADB.
  Dipakai tombol "Matikan Phantom Process Killer" dan "Aktifkan izin" (`grantAll`: perintah dari
  `PrivilegeBridge.grantCommandLine`, lalu pemeriksaan `verifyCommandLine`). Perintah dijalankan lewat `sh -c`,
  sama seperti shell ADB, jadi daftar perintah izin yang sama berlaku di kedua jalur.
- Teruji di perangkat: tombol "Matikan Phantom Process Killer" berhasil lewat server (log "Lewat server Shizuku
  (user service)...", `max_phantom_processes=2147483647`, `settings_enable_monitor_phantom_procs=false`),
  dengan Debugging nirkabel MASIH menyala, dan juga lewat ADB saat server mati (fallback).
- Teruji di perangkat: "Aktifkan izin" (`grantAll`) lewat server (log "Lewat server Shizuku (user service)...",
  `WRITE_SECURE_SETTINGS`, `DUMP`, `PACKAGE_USAGE_STATS` `granted=true`, keempat izin appops `allow`) dan lewat ADB
  saat server mati (port koneksi ditemukan otomatis lewat mDNS, hasil pemeriksaan sama). Pembuatan daftar layanan
  aksesibilitas teruji: layanan aksesibilitas lain tetap aktif setelah "Aktifkan izin" dijalankan berulang kali.
  Setelah "Periksa Ulang Status Izin", semua izin tampil aktif di Pusat Izin.
- Teramati di perangkat: bila Debugging nirkabel dimatikan, server ikut berhenti. Kartu Mode Elevated berubah
  menjadi "Server: Mati" dan perintah jatuh ke ADB (gagal dengan pesan "Port Debugging nirkabel tidak ditemukan"
  bila Debugging nirkabel masih mati, berhasil bila sudah dinyalakan lagi). Dugaan penyebab server berhenti (belum
  dipastikan): `starter.cpp` hanya memindahkan cgroup server untuk UID 0 (`switch_cgroup`), sedangkan di sini
  server berjalan sebagai UID 2000 (shell), jadi diduga ikut berhenti bersama adbd. Tanpa root ini batasan:
  Debugging nirkabel harus tetap menyala selama Mode Elevated dipakai.
- Bila user service tidak tersambung, periksa logcat tag `ShizukuServiceStarter` (proses user service) dan
  `ElevatedShizukuProvider`.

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
- [x] Pairing Wireless Debugging + klien ADB + starter (modul `:shizuku-adb`, Kotlin-nya terkompilasi)
- [x] Ganti application id manager dan nama izin
- [x] Sambungkan ke `:app`: dependensi, Java 21, izin, `ShizukuProvider`, kartu Mode Elevated
- [x] Pairing lewat notifikasi berkolom balasan
- [x] Uji di perangkat (Android 11+): pairing berhasil, "Aktifkan izin" berjalan tanpa galat, server
      menyala dan binder diterima aplikasi ("Server aktif"), termasuk mulai ulang server
- [x] Workflow `shizuku-modules.yml` memanggil `:shizuku-adb:assembleDebug` langsung; pengait sementara dihapus
- [x] User service: perintah dijalankan lewat server (`ElevatedShellService`, `ElevatedShizukuProvider`, `ElevatedModeManager.runViaServer`); teruji di perangkat dengan Debugging nirkabel menyala
- [x] Diamati: server tidak bertahan setelah Debugging nirkabel dimatikan (batasan tanpa root; Debugging nirkabel harus tetap menyala)
- [x] "Aktifkan izin" (`ElevatedModeViewModel.grantAll`) lewat server bila aktif, selain itu ADB, lalu memeriksa hasilnya; teruji di perangkat di kedua jalur
- [x] Perubahan izin dari ADB terlihat di Pusat Izin setelah "Periksa Ulang Status Izin" (teruji di perangkat)
- [ ] Hubungkan `PrivilegeBridge`/Linux Manager ke server (mis. mematikan Phantom Process Killer otomatis)
      - Sebagian: kartu Mode Elevated punya tombol "Matikan Phantom Process Killer" (`ElevatedModeViewModel.disablePhantomKiller`, perintah dari `PhantomProcessGuard.shellCommandLine`) dan "Aktifkan izin", keduanya memakai server Shizuku bila aktif (user service), selain itu shell Debugging nirkabel, lalu membaca balik hasilnya di log. Teruji di perangkat.
      - Belum otomatis: keduanya masih dipicu tombol, belum jalan sendiri saat server menyala.
