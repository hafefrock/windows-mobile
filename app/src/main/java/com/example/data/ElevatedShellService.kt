package com.example.data

import android.content.Context
import android.os.Binder
import android.os.IBinder
import android.os.Parcel
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/** Hasil satu perintah shell: kode keluar dan gabungan stdout + stderr. */
data class ShellResult(val exitCode: Int, val output: String)

/**
 * Phase 4: user service Shizuku. Server Shizuku (UID shell) memulai kelas ini di proses TERPISAH lewat
 * app_process dengan CLASSPATH = APK aplikasi (lihat ShizukuUserServiceManager + ServiceStarter), lalu
 * proses itu menyerahkan binder-nya ke aplikasi lewat panggilan provider `sendUserService`
 * (ElevatedShizukuProvider). Karena itu perintah di sini berjalan sebagai shell (UID 2000) TANPA
 * Debugging nirkabel perlu menyala saat perintah dikirim.
 *
 * Ini BUKAN proses aplikasi biasa: tidak ada Application, dan Context yang diberikan server hanya
 * paket konteks tanpa komponen. Jangan memakai API yang butuh proses aplikasi yang sah di sini.
 *
 * Kelas Binder biasa tanpa AIDL, dengan dua transaksi:
 *  - [TRANSACTION_EXEC]: (command: String, timeoutMs: Long) -> (exitCode: Int, output: String)
 *  - [TRANSACTION_DESTROY]: mengakhiri proses (kode transaksi 16777115 adalah yang dicari Shizuku).
 *
 * Server memuat kelas ini lewat refleksi: konstruktor (Context) dicoba lebih dulu, lalu konstruktor kosong.
 * Belum diuji di perangkat.
 */
class ElevatedShellService() : Binder() {

    @Suppress("UNUSED_PARAMETER")
    constructor(context: Context) : this()

    override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
        when (code) {
            TRANSACTION_EXEC -> {
                data.enforceInterface(DESCRIPTOR)
                val command = data.readString().orEmpty()
                val timeoutMs = data.readLong()
                val result = exec(command, timeoutMs)
                reply?.writeNoException()
                reply?.writeInt(result.exitCode)
                reply?.writeString(result.output)
                return true
            }
            TRANSACTION_DESTROY -> {
                reply?.writeNoException()
                // Balasan dikirim dulu, baru proses diakhiri.
                thread(isDaemon = true) {
                    try {
                        Thread.sleep(200)
                    } catch (e: InterruptedException) {
                        // diabaikan: tetap keluar
                    }
                    System.exit(0)
                }
                return true
            }
        }
        return super.onTransact(code, data, reply, flags)
    }

    private fun exec(command: String, timeoutMs: Long): ShellResult {
        val timedOut = AtomicBoolean(false)
        val process = ProcessBuilder("sh", "-c", command).redirectErrorStream(true).start()
        // Tutup stdin agar perintah yang membaca masukan tidak menggantung.
        runCatching { process.outputStream.close() }
        val limit = timeoutMs.coerceAtLeast(1_000L)
        val watchdog = thread(isDaemon = true) {
            try {
                Thread.sleep(limit)
                timedOut.set(true)
                process.destroy()
            } catch (e: InterruptedException) {
                // perintah selesai tepat waktu
            }
        }
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(4096)
        process.inputStream.use { input ->
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                val room = MAX_OUTPUT_BYTES - out.size()
                if (room > 0) out.write(buffer, 0, minOf(n, room))
            }
        }
        val exitCode = process.waitFor()
        watchdog.interrupt()
        var text = String(out.toByteArray(), Charsets.UTF_8)
        if (timedOut.get()) text += "\n[dihentikan: melewati batas waktu $limit ms]\n"
        return ShellResult(exitCode, text)
    }

    companion object {
        const val DESCRIPTOR = "com.example.data.ElevatedShellService"
        const val TRANSACTION_EXEC = 1
        const val TRANSACTION_DESTROY = 16777115

        // Batas keluaran per perintah: transaksi binder maksimal sekitar 1 MB dan String di Parcel berukuran UTF-16.
        private const val MAX_OUTPUT_BYTES = 100_000
    }
}

/** Sisi aplikasi: memanggil [ElevatedShellService] lewat binder yang diterima dari `bindUserService`. */
object ElevatedShellClient {

    fun exec(binder: IBinder, command: String, timeoutMs: Long): ShellResult {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(ElevatedShellService.DESCRIPTOR)
            data.writeString(command)
            data.writeLong(timeoutMs)
            binder.transact(ElevatedShellService.TRANSACTION_EXEC, data, reply, 0)
            reply.readException()
            val exitCode = reply.readInt()
            val output = reply.readString().orEmpty()
            return ShellResult(exitCode, output)
        } finally {
            reply.recycle()
            data.recycle()
        }
    }
}
