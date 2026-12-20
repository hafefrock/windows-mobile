package com.example.data

import android.util.Log
import com.termux.terminal.KeyHandler
import com.termux.terminal.TerminalEmulator
import com.termux.terminal.TerminalOutput
import com.termux.terminal.TerminalSession
import com.termux.terminal.TerminalSessionClient

/**
 * Menyatukan [PtySession] (proses di PTY asli) dengan engine emulator terminal Termux
 * (`com.termux.terminal.TerminalEmulator`, Apache-2.0). Byte dari PTY di-parse menjadi buffer layar
 * (warna, kursor, alternate screen, scrollback); input/respons emulator ditulis balik ke PTY.
 *
 * Semua akses ke emulator diserialkan lewat [lock]; renderer membacanya lewat [withEmulator].
 */
class PtyTerminalHost(
    private val command: String,
    private val args: List<String>,
    private val env: Map<String, String>?,
    private val cwd: String?,
    private val onRedraw: () -> Unit,
    private val onFinished: (Int) -> Unit
) {
    private val lock = Any()
    private var emulator: TerminalEmulator? = null

    @Volatile private var session: PtySession? = null
    @Volatile var started: Boolean = false
        private set
    @Volatile var cols: Int = 80
        private set
    @Volatile var rows: Int = 24
        private set
    @Volatile var title: String = ""
        private set

    private val output = object : TerminalOutput() {
        override fun write(data: ByteArray, offset: Int, count: Int) {
            session?.write(data.copyOfRange(offset, offset + count))
        }

        override fun titleChanged(oldTitle: String?, newTitle: String?) {
            title = newTitle.orEmpty()
            onRedraw()
        }

        override fun onCopyTextToClipboard(text: String?) {}

        override fun onPasteTextFromClipboard() {}

        override fun onBell() {}

        override fun onColorsChanged() {
            onRedraw()
        }
    }

    private val client = object : TerminalSessionClient {
        override fun onTextChanged(changedSession: TerminalSession) {}
        override fun onTitleChanged(changedSession: TerminalSession) {}
        override fun onSessionFinished(finishedSession: TerminalSession) {}
        override fun onCopyTextToClipboard(session: TerminalSession, text: String?) {}
        override fun onPasteTextFromClipboard(session: TerminalSession?) {}
        override fun onBell(session: TerminalSession) {}
        override fun onColorsChanged(session: TerminalSession) {}
        override fun onTerminalCursorStateChange(state: Boolean) {}
        override fun getTerminalCursorStyle(): Int? = null
        override fun logError(tag: String?, message: String?) { Log.e(tag ?: TAG, message.orEmpty()) }
        override fun logWarn(tag: String?, message: String?) { Log.w(tag ?: TAG, message.orEmpty()) }
        override fun logInfo(tag: String?, message: String?) { Log.i(tag ?: TAG, message.orEmpty()) }
        override fun logDebug(tag: String?, message: String?) { Log.d(tag ?: TAG, message.orEmpty()) }
        override fun logVerbose(tag: String?, message: String?) { Log.v(tag ?: TAG, message.orEmpty()) }
        override fun logStackTraceWithMessage(tag: String?, message: String?, e: Exception?) {
            Log.e(tag ?: TAG, message.orEmpty(), e)
        }
        override fun logStackTrace(tag: String?, e: Exception?) { Log.e(tag ?: TAG, "stack", e) }
    }

    /** Buat emulator berukuran [cols] x [rows] lalu jalankan proses di PTY. False bila PTY tak tersedia. */
    fun start(cols: Int, rows: Int): Boolean {
        this.cols = cols
        this.rows = rows
        started = true
        synchronized(lock) {
            emulator = TerminalEmulator(output, cols, rows, TRANSCRIPT_ROWS, client)
        }
        session = PtySession.start(
            command = command,
            args = args,
            env = env,
            cwd = cwd,
            rows = rows,
            cols = cols,
            onOutput = { bytes ->
                synchronized(lock) { emulator?.append(bytes, bytes.size) }
                onRedraw()
            },
            onExit = { code ->
                onFinished(code)
                onRedraw()
            }
        )
        return session != null
    }

    fun resize(newCols: Int, newRows: Int) {
        if (!started || (newCols == cols && newRows == rows)) return
        cols = newCols
        rows = newRows
        synchronized(lock) { emulator?.resize(newCols, newRows) }
        session?.resize(newRows, newCols)
        onRedraw()
    }

    /** Baca/ubah emulator dengan aman (dipakai renderer). Null bila belum dimulai. */
    fun <T> withEmulator(block: (TerminalEmulator) -> T): T? = synchronized(lock) {
        emulator?.let(block)
    }

    /** Tombol khusus (panah, F1-F12, Home/End, dst.) memakai kode `android.view.KeyEvent.KEYCODE_*`. */
    fun sendKey(keyCode: Int, keyMod: Int = 0): Boolean {
        val code = withEmulator {
            KeyHandler.getCode(keyCode, keyMod, it.isCursorKeysApplicationMode, it.isKeypadApplicationMode)
        } ?: return false
        session?.write(code)
        return true
    }

    /** Ketikan biasa. [ctrl]/[alt] diterapkan ke setiap karakter (Ctrl+huruf -> kode kontrol, Alt -> awalan ESC). */
    fun sendText(text: String, ctrl: Boolean = false, alt: Boolean = false) {
        if (text.isEmpty()) return
        val sb = StringBuilder()
        for (ch in text) {
            var c = ch
            if (ctrl) {
                c = when (c) {
                    in 'a'..'z' -> (c - 'a' + 1).toChar()
                    in 'A'..'Z' -> (c - 'A' + 1).toChar()
                    in '@'..'_' -> (c - '@').toChar()
                    ' ' -> 0.toChar()
                    else -> c
                }
            }
            if (alt) sb.append('\u001b')
            sb.append(c)
        }
        session?.write(sb.toString())
    }

    /** Tempel teks; emulator menangani bracketed-paste bila diminta aplikasi. */
    fun paste(text: String) {
        withEmulator { it.paste(text) }
    }

    fun sendSignal(sig: Int) {
        session?.sendSignal(sig)
    }

    fun close() {
        session?.close()
    }

    private companion object {
        const val TAG = "PtyTerminalHost"
        const val TRANSCRIPT_ROWS = 2000
    }
}
