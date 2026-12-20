package com.example.data

/**
 * Jembatan JNI ke native-pty (`libwinmobile_pty.so`). Semua fungsi berupa pembungkus tipis atas
 * `posix_openpt`/`fork`/`read`/`write`/`ioctl(TIOCSWINSZ)`; logika sesi ada di [PtySession].
 */
object PtyNative {
    /** False bila `libwinmobile_pty.so` tidak termuat (mis. ABI tak didukung). */
    val isAvailable: Boolean = try {
        System.loadLibrary("winmobile_pty")
        true
    } catch (_: UnsatisfiedLinkError) {
        false
    }

    /** @return `[masterFd, pid]`, atau null bila gagal. `args[0]` adalah argv[0] (nama perintah). */
    @JvmStatic
    external fun nativeOpen(
        cmd: String,
        args: Array<String>,
        env: Array<String>?,
        cwd: String?,
        rows: Int,
        cols: Int
    ): IntArray?

    /** Blocking. @return jumlah byte terbaca, atau -1 saat EOF/error. */
    @JvmStatic
    external fun nativeRead(fd: Int, buf: ByteArray, len: Int): Int

    /** @return jumlah byte tertulis, atau -1 bila error. */
    @JvmStatic
    external fun nativeWrite(fd: Int, buf: ByteArray, off: Int, len: Int): Int

    @JvmStatic
    external fun nativeResize(fd: Int, rows: Int, cols: Int)

    @JvmStatic
    external fun nativeKill(pid: Int, sig: Int)

    /** Blocking. @return exit code, atau 128 + sinyal. */
    @JvmStatic
    external fun nativeWaitFor(pid: Int): Int

    @JvmStatic
    external fun nativeClose(fd: Int)
}
