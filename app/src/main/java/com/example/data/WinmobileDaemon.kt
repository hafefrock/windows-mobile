package com.example.data

import android.content.Context
import android.net.LocalSocket
import android.net.LocalSocketAddress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicLong

class DaemonException(message: String) : Exception(message)

data class DaemonProcess(
    val pid: Int,
    val ppid: Int,
    val name: String,
    val state: String,
    val cpuPercent: Double,
    val rssKb: Long,
    val cmdline: String
)

data class DaemonSession(
    val name: String,
    val pid: Int,
    val running: Boolean,
    val exitCode: Int?,
    val startedAt: Long
)

/**
 * Klien + peluncur `winmobile-daemon` (Phase 3).
 *
 * Binary Rust dikemas sebagai `libwinmobile_daemon.so` di `jniLibs/<abi>/` dan dijalankan dari
 * `nativeLibraryDir` (sama seperti `libproot.so`). Komunikasi lewat Unix Domain Socket di
 * `filesDir/run/` (izin 0600, hanya UID aplikasi). Satu koneksi per perintah.
 *
 * Pembatalan: membatalkan coroutine menutup koneksi, dan daemon menghentikan operasi panjang
 * (unduh/ekstrak/snapshot) yang sedang berjalan; hasil sebagian (mis. berkas `.part` atau
 * direktori ekstraksi) dibiarkan dan harus dibersihkan pemanggil. Daemon adalah proses anak aplikasi,
 * jadi bila Android mematikan proses aplikasi, daemon ikut berhenti (sesi latar belakang
 * memakai `setsid`, tetapi tetap bergantung pada SessionKeepAliveService agar proses
 * aplikasi tidak dimatikan).
 *
 * Banyak komponen UI/data memakai daemon yang sama. Instance boleh dibuat bebas (mis. lewat
 * [shared]); mutex start dan handle proses disimpan di companion object sehingga dua instance
 * tidak pernah menjalankan dua daemon pada socket yang sama.
 */
class WinmobileDaemon(private val context: Context) {

    private val nextId = AtomicLong(1)

    val socketFile: File get() = File(context.filesDir, "run/winmobile-daemon.sock")
    val dataDir: File get() = File(context.filesDir, "daemon")
    private val binary: File get() = File(context.applicationInfo.nativeLibraryDir.orEmpty(), "libwinmobile_daemon.so")

    /** False bila binary tidak ada di APK (ABI tak didukung atau build native gagal). */
    val isAvailable: Boolean get() = binary.exists()

    /** Kirim satu perintah dan tunggu hasil akhir; [onProgress] dipanggil dari thread I/O. */
    suspend fun call(
        cmd: String,
        vararg fields: Pair<String, Any?>,
        timeoutMs: Int = 0,
        onProgress: (DaemonMessage.Progress) -> Unit = {}
    ): DaemonMessage.Result = withContext(Dispatchers.IO) {
        val id = nextId.getAndIncrement()
        val socket = LocalSocket()
        // Pembatalan coroutine menutup socket; daemon mendeteksi koneksi putus dan menghentikan
        // operasi panjang (unduh/ekstrak/snapshot) yang sedang berjalan.
        val cancelHandle = currentCoroutineContext()[Job]?.invokeOnCompletion { cause ->
            if (cause is CancellationException) runCatching { socket.close() }
        }
        try {
            socket.connect(LocalSocketAddress(socketFile.path, LocalSocketAddress.Namespace.FILESYSTEM))
            if (timeoutMs > 0) socket.soTimeout = timeoutMs
            val writer = socket.outputStream.bufferedWriter(Charsets.UTF_8)
            writer.write(DaemonProtocol.request(id, cmd, *fields))
            writer.write("\n")
            writer.flush()
            val reader = socket.inputStream.bufferedReader(Charsets.UTF_8)
            var result: DaemonMessage.Result? = null
            while (result == null) {
                val line = reader.readLine() ?: throw IOException("Daemon menutup koneksi sebelum membalas")
                when (val msg = DaemonProtocol.parseLine(line)) {
                    is DaemonMessage.Progress -> if (msg.id == id) onProgress(msg)
                    is DaemonMessage.Result -> if (msg.id == id) result = msg
                    null -> Unit
                }
            }
            result
        } finally {
            cancelHandle?.dispose()
            runCatching { socket.close() }
        }
    }

    private suspend fun isResponding(): Boolean = try {
        call("ping", timeoutMs = 2000).ok
    } catch (_: Exception) {
        false
    }

    /** Pastikan daemon berjalan; menjalankannya bila belum. */
    suspend fun ensureRunning(): Result<Unit> = withContext(Dispatchers.IO) {
        startMutex.withLock {
            if (isResponding()) return@withLock Result.success(Unit)
            if (!binary.exists()) {
                return@withLock Result.failure(
                    DaemonException("libwinmobile_daemon.so tidak ada di APK (ABI tidak didukung atau build native gagal)")
                )
            }
            try {
                dataDir.mkdirs()
                socketFile.parentFile?.mkdirs()
                process?.destroy()
                process = ProcessBuilder(
                    binary.path,
                    "--socket", socketFile.path,
                    "--data-dir", dataDir.path
                )
                    .redirectErrorStream(true)
                    .redirectOutput(ProcessBuilder.Redirect.appendTo(File(dataDir, "daemon.log")))
                    .start()
            } catch (e: Exception) {
                return@withLock Result.failure(DaemonException("Gagal menjalankan daemon: ${e.message}"))
            }
            repeat(50) {
                delay(100)
                if (isResponding()) return@withLock Result.success(Unit)
            }
            Result.failure(DaemonException("Daemon tidak merespons setelah dijalankan (lihat ${dataDir.path}/daemon.log)"))
        }
    }

    /** [call] + [ensureRunning]; hasil gagal dibungkus [DaemonException]. */
    suspend fun request(
        cmd: String,
        vararg fields: Pair<String, Any?>,
        onProgress: (DaemonMessage.Progress) -> Unit = {}
    ): Result<JSONObject> {
        ensureRunning().onFailure { return Result.failure(it) }
        return try {
            val r = call(cmd, *fields, onProgress = onProgress)
            if (r.ok) Result.success(r.data ?: JSONObject())
            else Result.failure(DaemonException(r.error ?: "Galat tidak dikenal dari daemon"))
        } catch (e: IOException) {
            Result.failure(DaemonException("Komunikasi dengan daemon gagal: ${e.message}"))
        }
    }

    // ---- Perintah tingkat tinggi -------------------------------------------------------------

    suspend fun download(
        url: String,
        dest: File,
        sha256: String?,
        onProgress: (DaemonMessage.Progress) -> Unit = {}
    ) = request("download", "url" to url, "dest" to dest.path, "sha256" to sha256, onProgress = onProgress)

    suspend fun extract(
        archive: File,
        dest: File,
        onProgress: (DaemonMessage.Progress) -> Unit = {}
    ) = request("extract", "archive" to archive.path, "dest" to dest.path, onProgress = onProgress)

    suspend fun snapshotCreate(
        rootfs: File,
        out: File,
        onProgress: (DaemonMessage.Progress) -> Unit = {}
    ) = request("snapshot_create", "rootfs" to rootfs.path, "out" to out.path, onProgress = onProgress)

    suspend fun snapshotRestore(
        archive: File,
        rootfs: File,
        onProgress: (DaemonMessage.Progress) -> Unit = {}
    ) = request("snapshot_restore", "archive" to archive.path, "rootfs" to rootfs.path, onProgress = onProgress)

    suspend fun snapshotList(dir: File) = request("snapshot_list", "dir" to dir.path)

    suspend fun processes(rootPid: Int? = null): Result<List<DaemonProcess>> =
        request("ps", "root_pid" to rootPid).map { data ->
            val arr = data.optJSONArray("processes")
            List(arr?.length() ?: 0) { i ->
                val p = arr!!.getJSONObject(i)
                DaemonProcess(
                    pid = p.getInt("pid"),
                    ppid = p.optInt("ppid"),
                    name = p.optString("name"),
                    state = p.optString("state"),
                    cpuPercent = p.optDouble("cpu_percent", 0.0),
                    rssKb = p.optLong("rss_kb", 0L),
                    cmdline = p.optString("cmdline")
                )
            }
        }

    suspend fun kill(pid: Int, signal: String = "TERM", tree: Boolean = false) =
        request("kill", "pid" to pid, "signal" to signal, "tree" to tree)

    suspend fun sessionStart(
        name: String,
        argv: List<String>,
        cwd: String? = null,
        env: Map<String, String>? = null
    ) = request("session_start", "name" to name, "argv" to argv, "cwd" to cwd, "env" to env)

    suspend fun sessions(): Result<List<DaemonSession>> =
        request("session_list").map { data ->
            val arr = data.optJSONArray("sessions")
            List(arr?.length() ?: 0) { i ->
                val s = arr!!.getJSONObject(i)
                DaemonSession(
                    name = s.getString("name"),
                    pid = s.optInt("pid"),
                    running = s.optBoolean("running"),
                    exitCode = if (s.isNull("exit_code")) null else s.optInt("exit_code"),
                    startedAt = s.optLong("started_at")
                )
            }
        }

    suspend fun sessionLog(name: String, tailBytes: Long? = null) =
        request("session_log", "name" to name, "tail_bytes" to tailBytes)

    suspend fun sessionStop(name: String, force: Boolean = false) =
        request("session_stop", "name" to name, "force" to force)

    /** Hentikan daemon (sesi latar belakang tetap hidup karena sudah terlepas lewat `setsid`). */
    suspend fun shutdown(): Result<JSONObject> = request("shutdown")

    companion object {
        // Dipakai bersama semua instance: satu daemon per proses aplikasi.
        private val startMutex = Mutex()

        @Volatile
        private var process: Process? = null

        @Volatile
        private var sharedInstance: WinmobileDaemon? = null

        /** Instance bersama per proses aplikasi (aman dipanggil dari mana saja). */
        fun shared(context: Context): WinmobileDaemon =
            sharedInstance ?: synchronized(this) {
                sharedInstance ?: WinmobileDaemon(context.applicationContext).also { sharedInstance = it }
            }
    }
}
