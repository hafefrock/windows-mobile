package com.example.data

import java.util.concurrent.atomic.AtomicBoolean

/**
 * Satu sesi terminal berbasis PTY asli. Keluaran proses (sudah mentah, termasuk escape ANSI)
 * dikirim ke [onOutput] dari thread pembaca khusus; [onExit] dipanggil sekali saat proses selesai.
 *
 * Parser VT100/xterm-256color belum ada di sesi ini (Phase 2, butir berikutnya) — sesi hanya
 * menyalurkan byte.
 */
class PtySession private constructor(
    private val fd: Int,
    val pid: Int,
    private val onOutput: (ByteArray) -> Unit,
    private val onExit: (Int) -> Unit
) {
    private val closing = AtomicBoolean(false)
    private val writeLock = Any()
    private val reader = Thread({ readLoop() }, "pty-reader-$pid").apply { isDaemon = true }

    private fun readLoop() {
        val buf = ByteArray(8192)
        while (true) {
            val n = PtyNative.nativeRead(fd, buf, buf.size)
            if (n < 0) break
            if (n > 0) onOutput(buf.copyOf(n))
        }
        val code = PtyNative.nativeWaitFor(pid)
        PtyNative.nativeClose(fd)
        onExit(code)
    }

    /** Kirim input (ketikan, hasil paste, urutan escape tombol) ke proses. Panggil dari thread non-UI. */
    fun write(data: ByteArray) {
        if (closing.get() || data.isEmpty()) return
        synchronized(writeLock) { PtyNative.nativeWrite(fd, data, 0, data.size) }
    }

    fun write(text: String) = write(text.toByteArray(Charsets.UTF_8))

    /** Beri tahu PTY ukuran jendela baru (resize, Snap Kiri/Kanan, Maximize). Kernel mengirim SIGWINCH. */
    fun resize(rows: Int, cols: Int) {
        if (closing.get() || rows <= 0 || cols <= 0) return
        PtyNative.nativeResize(fd, rows, cols)
    }

    /** Kirim sinyal ke seluruh process group sesi, mis. [SIGINT] untuk Ctrl+C lewat tombol UI. */
    fun sendSignal(sig: Int) {
        if (!closing.get()) PtyNative.nativeKill(pid, sig)
    }

    /** Tutup sesi: SIGHUP dulu, lalu SIGKILL bila proses belum selesai dalam 1,5 detik. */
    fun close() {
        if (!closing.compareAndSet(false, true)) return
        PtyNative.nativeKill(pid, SIGHUP)
        Thread({
            reader.join(1500)
            if (reader.isAlive) PtyNative.nativeKill(pid, SIGKILL)
        }, "pty-closer-$pid").apply { isDaemon = true }.start()
    }

    companion object {
        const val SIGHUP = 1
        const val SIGINT = 2
        const val SIGKILL = 9
        const val SIGTERM = 15

        /**
         * Mulai proses di dalam PTY baru. `args` tidak perlu memuat nama perintah (ditambahkan
         * otomatis sebagai argv[0]). Mengembalikan null bila library native tak tersedia atau gagal.
         */
        fun start(
            command: String,
            args: List<String> = emptyList(),
            env: Map<String, String>? = null,
            cwd: String? = null,
            rows: Int = 24,
            cols: Int = 80,
            onOutput: (ByteArray) -> Unit,
            onExit: (Int) -> Unit
        ): PtySession? {
            if (!PtyNative.isAvailable) return null
            val argv = (listOf(command) + args).toTypedArray()
            val envp = env?.map { "${it.key}=${it.value}" }?.toTypedArray()
            val res = PtyNative.nativeOpen(command, argv, envp, cwd, rows, cols) ?: return null
            val session = PtySession(res[0], res[1], onOutput, onExit)
            session.reader.start()
            return session
        }
    }
}
