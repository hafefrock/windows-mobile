package com.example.data

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.view.KeyEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Satu jendela aplikasi Linux (`xdg_toplevel`) yang dilaporkan compositor. */
data class LinuxGuiWindowInfo(
    val id: Int,
    val title: String,
    val appId: String,
    val width: Int,
    val height: Int
) {
    val label: String get() = title.ifBlank { appId.ifBlank { "Jendela $id" } }
}

/**
 * Sesi display server Wayland (Phase 6): menyalin data keymap XKB dari aset, memulai compositor
 * native, dan memantau daftar jendela serta clipboard.
 *
 * Socket Wayland dibuat di dalam rootfs distro terpilih (`<rootfs>/tmp/wm-runtime/wayland-0`),
 * sehingga di dalam PRoot terlihat sebagai [GUEST_RUNTIME_DIR] tanpa bind-mount tambahan.
 * Skrip pembantu [GUEST_HELPER] (`wm-gui <perintah>`) menyetel variabel lingkungan klien Wayland,
 * dan `wm-x11 <perintah>` menjalankan aplikasi X11 lewat XWayland.
 */
object WaylandSession {
    const val SOCKET_NAME = "wayland-0"
    const val GUEST_RUNTIME_DIR = "/tmp/wm-runtime"
    const val GUEST_HELPER = "wm-gui"
    private const val GUEST_X11_HELPER = "wm-x11"
    private const val VIRGL_LIB = "libvirgl_server.so"
    private const val PREFS = "linux_gui"

    /** Batas panjang `sun_path` socket unix (108 termasuk NUL). */
    private const val MAX_SOCKET_PATH = 104

    /** Naikkan bila isi aset `xkb` berubah agar salinan lama diganti. */
    private const val XKB_VERSION = "1"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var pollJob: Job? = null
    private var virgl: Process? = null

    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running

    private val _starting = MutableStateFlow(false)
    val starting: StateFlow<Boolean> = _starting

    private val _windows = MutableStateFlow<List<LinuxGuiWindowInfo>>(emptyList())
    val windows: StateFlow<List<LinuxGuiWindowInfo>> = _windows

    private val _error = MutableStateFlow("")
    val error: StateFlow<String> = _error

    private val _distro = MutableStateFlow<LinuxDistro?>(null)
    /** Distro yang rootfs-nya dipakai server saat ini (null bila mati). */
    val distro: StateFlow<LinuxDistro?> = _distro

    fun rootfsDir(context: Context, distro: LinuxDistro): File =
        File(File(context.applicationContext.filesDir, "linux"), distro.id)

    fun runtimeDir(context: Context, distro: LinuxDistro): File =
        File(rootfsDir(context, distro), "tmp/wm-runtime")

    /** Distro (selain Android /sh) yang rootfs-nya sudah terpasang. */
    fun installedDistros(context: Context): List<LinuxDistro> =
        LinuxDistro.values().filter { d ->
            d != LinuxDistro.ANDROID_SH && rootfsDir(context, d).let {
                File(it, "usr").isDirectory || File(it, "bin").exists()
            }
        }

    /** Perintah contoh memasang dan menjalankan aplikasi Wayland ringan di distro [distro]. */
    fun exampleCommands(distro: LinuxDistro): String {
        val install = when (distro.packageTool) {
            "apk" -> "apk add foot"
            "pacman" -> "pacman -S foot"
            "dnf" -> "dnf install foot"
            else -> "apt install foot"
        }
        return "$install\n$GUEST_HELPER foot"
    }

    // ------------------------------------------------------------------ GPU (VirGL)

    /** True bila server VirGL ikut terpaket dan Android cukup baru (8.0+). */
    fun gpuAvailable(context: Context): Boolean =
        Build.VERSION.SDK_INT >= 26 &&
            File(context.applicationInfo.nativeLibraryDir, VIRGL_LIB).exists()

    fun gpuEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("gpu", false)

    /** Berlaku saat server display dinyalakan berikutnya. */
    fun setGpuEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("gpu", enabled).apply()
    }

    private fun startVirgl(app: Context, distro: LinuxDistro) {
        stopVirgl()
        if (Build.VERSION.SDK_INT < 26 || !gpuEnabled(app) || !gpuAvailable(app)) return
        try {
            val socket = File(rootfsDir(app, distro), "tmp/.virgl_test")
            socket.delete()
            val builder = ProcessBuilder(
                File(app.applicationInfo.nativeLibraryDir, VIRGL_LIB).absolutePath,
                "--socket-path=${socket.absolutePath}"
            )
            builder.environment()["TMPDIR"] = app.cacheDir.absolutePath
            builder.redirectErrorStream(true)
            builder.redirectOutput(File(runtimeDir(app, distro), "virgl.log"))
            virgl = builder.start()
        } catch (e: Exception) {
            _error.value = "Akselerasi GPU gagal dinyalakan: ${e.message}"
        }
    }

    private fun stopVirgl() {
        virgl?.destroy()
        virgl = null
    }

    private fun xkbDir(context: Context): File = File(context.applicationContext.filesDir, "xkb")

    /** Skala keluaran bulat dari kepadatan layar (1..3) supaya aplikasi desktop tidak terlalu kecil. */
    fun suggestedScale(context: Context): Int =
        (context.resources.displayMetrics.density / 1.3f).let { Math.round(it) }.coerceIn(1, 3)

    fun start(context: Context, distro: LinuxDistro) {
        val app = context.applicationContext
        val metrics = app.resources.displayMetrics
        start(app, distro, metrics.widthPixels, metrics.heightPixels, suggestedScale(app))
    }

    fun start(context: Context, distro: LinuxDistro, widthPx: Int, heightPx: Int, scale: Int) {
        val app = context.applicationContext
        if (_starting.value) return
        scope.launch(Dispatchers.IO) {
            _starting.value = true
            try {
                if (!WaylandNative.isAvailable) {
                    _error.value = "libwinmobile_display.so tidak ada di APK ini (ABI tidak didukung?)"
                    return@launch
                }
                if (!WaylandNative.nativeIsRunning()) {
                    if (!installXkb(app)) {
                        _error.value = "Gagal menyalin data keymap XKB dari aset APK"
                        return@launch
                    }
                    val dir = runtimeDir(app, distro).apply { mkdirs() }
                    if (File(dir, SOCKET_NAME).absolutePath.length > MAX_SOCKET_PATH) {
                        _error.value = "Path socket terlalu panjang (${File(dir, SOCKET_NAME).absolutePath.length} karakter)"
                        return@launch
                    }
                    _error.value = ""
                    startVirgl(app, distro)
                    installGuestHelper(app, distro)
                    val msg = WaylandNative.nativeStart(
                        dir.absolutePath,
                        SOCKET_NAME,
                        xkbDir(app).absolutePath,
                        widthPx.coerceAtLeast(64),
                        heightPx.coerceAtLeast(64),
                        scale.coerceIn(1, 4)
                    )
                    if (msg.isNotEmpty()) {
                        _error.value = msg
                        stopVirgl()
                        return@launch
                    }
                }
                _distro.value = distro
                _running.value = true
                startPolling(app)
            } finally {
                _starting.value = false
            }
        }
    }

    fun stop() {
        pollJob?.cancel()
        pollJob = null
        stopVirgl()
        if (WaylandNative.isAvailable) {
            scope.launch(Dispatchers.IO) {
                WaylandNative.nativeStop()
                _running.value = false
                _distro.value = null
                _windows.value = emptyList()
            }
        }
    }

    // ------------------------------------------------------------------ clipboard

    fun readAndroidClipboard(context: Context): String? {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
        val clip = cm.primaryClip ?: return null
        if (clip.itemCount == 0) return null
        return clip.getItemAt(0).coerceToText(context)?.toString()
    }

    private fun setAndroidClipboard(context: Context, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText("Linux", text))
    }

    /** Tempel isi clipboard Android ke aplikasi Linux yang sedang fokus (Ctrl+V). */
    fun pasteFromAndroid(context: Context) {
        if (!WaylandNative.isAvailable) return
        val text = readAndroidClipboard(context) ?: return
        WaylandNative.nativeSetClipboard(text)
        tapWithCtrl(KeyEvent.KEYCODE_V)
    }

    /** Salin pilihan di aplikasi Linux (Ctrl+C); hasilnya masuk clipboard Android lewat polling. */
    fun copyToAndroid() {
        if (!WaylandNative.isAvailable) return
        tapWithCtrl(KeyEvent.KEYCODE_C)
    }

    private fun tapWithCtrl(keyCode: Int) {
        WaylandNative.nativeKey(KeyEvent.KEYCODE_CTRL_LEFT, true)
        WaylandNative.nativeKey(keyCode, true)
        WaylandNative.nativeKey(keyCode, false)
        WaylandNative.nativeKey(KeyEvent.KEYCODE_CTRL_LEFT, false)
    }

    // ------------------------------------------------------------------- internal

    private fun startPolling(app: Context) {
        if (pollJob?.isActive == true) return
        pollJob = scope.launch {
            var lastVersion = -1L
            var lastClip = WaylandNative.nativeClipboardVersion()
            while (isActive) {
                if (!WaylandNative.nativeIsRunning()) {
                    _running.value = false
                    _distro.value = null
                    _windows.value = emptyList()
                    break
                }
                try {
                    val obj = JSONObject(WaylandNative.nativeWindows())
                    val version = obj.optLong("version")
                    if (version != lastVersion) {
                        lastVersion = version
                        _windows.value = parseWindows(obj.optJSONArray("windows"))
                    }
                } catch (_: Exception) {
                    // JSON rusak sesaat: coba lagi pada putaran berikutnya.
                }
                val clipVersion = WaylandNative.nativeClipboardVersion()
                if (clipVersion != lastClip) {
                    lastClip = clipVersion
                    WaylandNative.nativeClipboard()?.let { setAndroidClipboard(app, it) }
                }
                delay(250)
            }
        }
    }

    private fun parseWindows(arr: JSONArray?): List<LinuxGuiWindowInfo> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            LinuxGuiWindowInfo(
                id = o.optInt("id"),
                title = o.optString("title"),
                appId = o.optString("app_id"),
                width = o.optInt("width"),
                height = o.optInt("height")
            )
        }
    }

    /** Tulis skrip `wm-gui` dan `wm-x11` ke rootfs distro. */
    private fun installGuestHelper(app: Context, distro: LinuxDistro) {
        try {
            val bin = File(rootfsDir(app, distro), "usr/local/bin").apply { mkdirs() }
            val script = File(bin, GUEST_HELPER)
            // Mesa memakai driver virpipe hanya bila server VirGL dinyalakan.
            val gpu = if (virgl != null) {
                "export GALLIUM_DRIVER=virpipe\nexport VTEST_SOCKET_NAME=/tmp/.virgl_test\n"
            } else {
                ""
            }
            val env = """
                |#!/bin/sh
                |# Dibuat otomatis oleh Windows Mobile: jalankan aplikasi Wayland di jendela "Aplikasi Linux".
                |export XDG_RUNTIME_DIR=$GUEST_RUNTIME_DIR
                |export WAYLAND_DISPLAY=$SOCKET_NAME
                |export XDG_SESSION_TYPE=wayland
                |export GDK_BACKEND=wayland
                |export QT_QPA_PLATFORM=wayland
                |export MOZ_ENABLE_WAYLAND=1
                |export SDL_VIDEODRIVER=wayland
                |export LIBGL_ALWAYS_SOFTWARE=1
                |export GSK_RENDERER=cairo
                |export NO_AT_BRIDGE=1
                |""".trimMargin()
            script.writeText(env + "\n" + gpu + "exec \"\$@\"\n")
            script.setExecutable(true, false)

            val x11 = File(bin, GUEST_X11_HELPER)
            app.assets.open(GUEST_X11_HELPER).use { input ->
                x11.outputStream().use { output -> input.copyTo(output) }
            }
            x11.setExecutable(true, false)
        } catch (_: Exception) {
            // Tidak fatal: pengguna masih bisa menyetel variabel lingkungan sendiri.
        }
    }

    private fun installXkb(app: Context): Boolean = try {
        val dst = xkbDir(app)
        val marker = File(dst, ".version")
        if (marker.exists() && marker.readText() == XKB_VERSION && File(dst, "rules/evdev").isFile) {
            true
        } else {
            dst.deleteRecursively()
            dst.mkdirs()
            copyAssetDir(app, "xkb", dst)
            val ok = File(dst, "rules/evdev").isFile
            if (ok) marker.writeText(XKB_VERSION)
            ok
        }
    } catch (_: Exception) {
        false
    }

    private fun copyAssetDir(app: Context, assetPath: String, dst: File) {
        val children = app.assets.list(assetPath) ?: return
        dst.mkdirs()
        for (name in children) {
            val child = "$assetPath/$name"
            val sub = app.assets.list(child)
            if (sub != null && sub.isNotEmpty()) {
                copyAssetDir(app, child, File(dst, name))
            } else {
                app.assets.open(child).use { input ->
                    File(dst, name).outputStream().use { output -> input.copyTo(output) }
                }
            }
        }
    }
}
