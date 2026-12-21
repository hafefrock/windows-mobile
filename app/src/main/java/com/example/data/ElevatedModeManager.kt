package com.example.data

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.os.Build
import android.os.IBinder
import android.os.RemoteException
import androidx.annotation.RequiresApi
import androidx.lifecycle.Observer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import moe.shizuku.manager.adb.AdbClient
import moe.shizuku.manager.adb.AdbInvalidPairingCodeException
import moe.shizuku.manager.adb.AdbKey
import moe.shizuku.manager.adb.AdbKeyException
import moe.shizuku.manager.adb.AdbMdns
import moe.shizuku.manager.adb.AdbPairingClient
import moe.shizuku.manager.adb.PreferenceAdbKeyStore
import org.lsposed.hiddenapibypass.HiddenApiBypass
import rikka.shizuku.Shizuku
import java.net.ConnectException
import javax.net.ssl.SSLProtocolException

/**
 * Phase 4 (mode elevated): menyalakan server Shizuku yang ditanam (shizuku-embedded/) dari dalam
 * aplikasi, tanpa PC dan tanpa root. Alurnya sama dengan manager Shizuku asli:
 *  1. Pairing Wireless Debugging (kode 6 angka) sekali saja, kunci ADB disimpan terenkripsi.
 *  2. Menyambung ke adb di 127.0.0.1 lewat port Debugging nirkabel, lalu menjalankan libshizuku.so
 *     sebagai shell (UID 2000). Server lalu mengirim binder ke ShizukuProvider aplikasi ini.
 * Perintah shell lain (mis. memberikan izin sistem) juga dijalankan lewat klien ADB yang sama.
 * Setelah server hidup, perintah juga bisa dijalankan LEWAT SERVER (tanpa Debugging nirkabel menyala)
 * dengan [runViaServer], memakai user service [ElevatedShellService].
 *
 * Butuh Android 11+ (Wireless Debugging). Sudah diuji di perangkat (lihat shizuku-embedded/README.md).
 * Teramati: server ikut berhenti bila Debugging nirkabel dimatikan, jadi Debugging nirkabel harus tetap
 * menyala selama Mode Elevated dipakai.
 */
class ElevatedModeManager(context: Context) {

    private val context: Context = context.applicationContext

    init {
        exemptHiddenApis()
    }

    val isSupported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

    fun isServerRunning(): Boolean = runCatching { Shizuku.pingBinder() }.getOrDefault(false)

    private fun adbKey(): AdbKey =
        AdbKey(PreferenceAdbKeyStore(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)), KEY_NAME)

    suspend fun discoverPairingPort(timeoutMs: Long = 20_000L): Int? = discover(AdbMdns.TLS_PAIRING, timeoutMs)

    suspend fun discoverConnectPort(timeoutMs: Long = 10_000L): Int? = discover(AdbMdns.TLS_CONNECT, timeoutMs)

    private suspend fun discover(serviceType: String, timeoutMs: Long): Int? {
        if (!isSupported) return null
        return discoverApi30(serviceType, timeoutMs)
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private suspend fun discoverApi30(serviceType: String, timeoutMs: Long): Int? {
        val found = CompletableDeferred<Int>()
        val mdns = AdbMdns(context, serviceType, Observer<Int> { port ->
            if (port > 0) found.complete(port)
        })
        mdns.start()
        return try {
            withTimeoutOrNull(timeoutMs) { found.await() }
        } finally {
            mdns.stop()
        }
    }

    suspend fun pair(port: Int, code: String): Result<Unit> = withContext(Dispatchers.IO) {
        if (!isSupported) {
            return@withContext Result.failure(IllegalStateException("Pairing Wireless Debugging butuh Android 11 ke atas."))
        }
        runCatching { pairApi30(port, code) }
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun pairApi30(port: Int, code: String) {
        // Dipanggil lagi di sini (selain di init) karena pengecualian harus aktif sebelum Conscrypt dipakai.
        exemptHiddenApis()
        val ok = AdbPairingClient(LOCAL_HOST, port, code.trim(), adbKey()).use { it.start() }
        check(ok) { "Pairing ditolak. Periksa kode dan port, lalu coba lagi." }
    }

    /** Menjalankan satu perintah shell lewat ADB (UID shell). Butuh pairing yang sudah berhasil. */
    suspend fun runShell(connectPort: Int?, command: String, onLog: (String) -> Unit): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val port = connectPort ?: discoverConnectPort()
                    ?: error("Port Debugging nirkabel tidak ditemukan. Aktifkan Debugging nirkabel (Wi-Fi harus tersambung) atau isi port secara manual.")
                onLog("Menyambung ke adb $LOCAL_HOST:$port ...\n")
                AdbClient(LOCAL_HOST, port, adbKey()).use { client ->
                    client.connect()
                    client.shellCommand(command) { onLog(String(it)) }
                }
            }
        }

    // ---------------------------------------------------------------------------------------------
    // Perintah lewat server Shizuku (user service). Tidak butuh Debugging nirkabel menyala, hanya server aktif.
    // ---------------------------------------------------------------------------------------------

    private val shellArgs: Shizuku.UserServiceArgs by lazy {
        Shizuku.UserServiceArgs(ComponentName(context.packageName, ElevatedShellService::class.java.name))
            .processNameSuffix(SHELL_PROCESS_SUFFIX)
            .tag(SHELL_TAG)
            .version(SHELL_SERVICE_VERSION)
            // Non-daemon: user service ikut berhenti bila proses aplikasi mati, jadi tidak ada proses yatim.
            .daemon(false)
    }

    @Volatile
    private var shellBinder: IBinder? = null
    private val shellMutex = Mutex()

    /** Binder user service yang masih hidup; dibuat (dan ditunggu) bila belum ada. */
    private suspend fun obtainShell(timeoutMs: Long = 20_000L): IBinder {
        shellBinder?.takeIf { it.pingBinder() }?.let { return it }
        return shellMutex.withLock {
            shellBinder?.takeIf { it.pingBinder() }?.let { return@withLock it }
            val connected = CompletableDeferred<IBinder>()
            val connection = object : ServiceConnection {
                override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                    if (service != null && service.pingBinder()) {
                        shellBinder = service
                        connected.complete(service)
                    }
                }

                override fun onServiceDisconnected(name: ComponentName?) {
                    shellBinder = null
                }
            }
            withContext(Dispatchers.IO) { Shizuku.bindUserService(shellArgs, connection) }
            val binder = withTimeoutOrNull(timeoutMs) { connected.await() }
            if (binder == null) {
                runCatching { Shizuku.unbindUserService(shellArgs, connection, false) }
                error("User service tidak tersambung dalam ${timeoutMs / 1000} detik. Lihat logcat (ShizukuServiceStarter, ElevatedShizukuProvider).")
            }
            binder
        }
    }

    /**
     * Menjalankan satu perintah shell LEWAT SERVER Shizuku (UID shell) tanpa Debugging nirkabel menyala.
     * Server harus sudah aktif ([isServerRunning]). Panggilan pertama memulai user service (beberapa detik).
     */
    suspend fun runViaServer(command: String, timeoutMs: Long = 30_000L): Result<ShellResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                check(isServerRunning()) { "Server elevated belum aktif." }
                val binder = obtainShell()
                ElevatedShellClient.exec(binder, command, timeoutMs)
            }.onFailure {
                // Binder mati (mis. server dimulai ulang): panggilan berikutnya membuat user service baru.
                if (it is RemoteException) shellBinder = null
            }
        }

    /**
     * Menyalakan server Shizuku yang ditanam, lalu menunggu binder-nya sampai ke aplikasi ini.
     * Bila binder tidak datang, log sistem yang menyebut Shizuku/AndroidRuntime ikut ditampilkan
     * (server berjalan di proses terpisah, galatnya hanya ada di logcat).
     */
    suspend fun startServer(connectPort: Int?, onLog: (String) -> Unit): Result<Unit> {
        val info = context.applicationInfo
        val command = "${info.nativeLibraryDir}/libshizuku.so --apk=${info.sourceDir}"
        val shell = runShell(connectPort, command, onLog)
        if (shell.isFailure) return shell
        return withContext(Dispatchers.IO) {
            val result = runCatching {
                var up = false
                for (i in 0 until 24) {
                    if (isServerRunning()) {
                        up = true
                        break
                    }
                    delay(500)
                }
                check(up) { "Starter selesai tetapi binder belum diterima dalam 12 detik. Lihat log di atas." }
            }
            if (result.isFailure) {
                onLog("--- logcat (Shizuku / AndroidRuntime) ---\n")
                runShell(
                    connectPort,
                    "logcat -d -t 500 | grep -iE 'shizuku|AndroidRuntime|fluentdesktop' | tail -n 30",
                    onLog
                )
            }
            result
        }
    }

    fun describe(t: Throwable): String = when (t) {
        is SSLProtocolException -> "Perangkat ini belum dipairing (atau pairing sudah dihapus). Lakukan pairing dulu."
        is ConnectException -> "Tidak bisa tersambung ke port itu. Pastikan Debugging nirkabel aktif dan port benar."
        is AdbInvalidPairingCodeException -> "Kode pairing salah."
        is AdbKeyException -> "Gagal memakai penyimpanan kunci Android (Keystore)."
        else -> t.localizedMessage ?: t.javaClass.simpleName
    }

    companion object {
        const val LOCAL_HOST = "127.0.0.1"
        private const val KEY_NAME = "windows-mobile"
        private const val PREFS = "elevated_adb"

        // User service: tag + versi membedakan layanan. Naikkan SHELL_SERVICE_VERSION bila kode
        // ElevatedShellService berubah agar server membuat ulang prosesnya.
        private const val SHELL_PROCESS_SUFFIX = "elevated_shell"
        private const val SHELL_TAG = "elevated_shell"
        private const val SHELL_SERVICE_VERSION = 1

        /**
         * AdbPairingClient memanggil Conscrypt.exportKeyingMaterial milik platform (hidden API). Tanpa
         * pengecualian, Android 9+ menolaknya dengan NoSuchMethodError. Manager Shizuku asli melakukan
         * hal yang sama saat aplikasi mulai.
         */
        fun exemptHiddenApis() {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                runCatching { HiddenApiBypass.addHiddenApiExemptions("L") }
            }
        }
    }
}
