package com.example.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

/** Satu aplikasi Linux yang bisa dipasang dan dibuka dari UI. */
data class LinuxApp(
    val name: String,
    val binary: String,
    val x11: Boolean = false,
    val apt: String,
    val apk: String,
    val pacman: String,
    val dnf: String
) {
    fun packages(distro: LinuxDistro): String = when (distro.packageTool) {
        "apk" -> apk
        "pacman" -> pacman
        "dnf" -> dnf
        else -> apt
    }
}

/** Memasang dan menjalankan aplikasi Linux di distro tanpa membuka terminal (Phase 6). */
object LinuxAppLauncher {
    val catalog = listOf(
        LinuxApp(
            name = "Terminal", binary = "foot",
            apt = "foot fonts-dejavu-core", apk = "foot font-dejavu",
            pacman = "foot ttf-dejavu", dnf = "foot dejavu-sans-mono-fonts"
        ),
        LinuxApp(
            name = "Editor teks", binary = "mousepad",
            apt = "mousepad fonts-dejavu-core", apk = "mousepad font-dejavu",
            pacman = "mousepad ttf-dejavu", dnf = "mousepad dejavu-sans-fonts"
        ),
        LinuxApp(
            name = "Pengelola berkas", binary = "thunar",
            apt = "thunar fonts-dejavu-core", apk = "thunar font-dejavu",
            pacman = "thunar ttf-dejavu", dnf = "Thunar dejavu-sans-fonts"
        ),
        LinuxApp(
            name = "Uji X11 (mata)", binary = "xeyes", x11 = true,
            apt = "xwayland x11-apps", apk = "xwayland xeyes",
            pacman = "xorg-xwayland xorg-xeyes", dnf = "xorg-x11-server-Xwayland xeyes"
        )
    )

    private val namePattern = Regex("^[A-Za-z0-9][A-Za-z0-9+._-]*$")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _installing = MutableStateFlow<String?>(null)
    /** Nama biner yang sedang dipasang, atau null. */
    val installing: StateFlow<String?> = _installing

    private val _message = MutableStateFlow("")
    val message: StateFlow<String> = _message

    /** Naik setiap pemasangan selesai agar UI memeriksa ulang. */
    private val _revision = MutableStateFlow(0)
    val revision: StateFlow<Int> = _revision

    /** Paket/perintah ketikan pengguna. Null bila namanya tidak aman untuk shell. */
    fun custom(name: String): LinuxApp? {
        val n = name.trim()
        if (!namePattern.matches(n)) return null
        return LinuxApp(name = n, binary = n, apt = n, apk = n, pacman = n, dnf = n)
    }

    fun isInstalled(context: Context, distro: LinuxDistro, app: LinuxApp): Boolean {
        // list() dipakai agar symlink absolut di rootfs tetap terhitung.
        val root = WaylandSession.rootfsDir(context, distro)
        val names = listOf("usr/bin", "bin", "usr/games").flatMap { File(root, it).list()?.toList().orEmpty() }
        return app.binary in names && (!app.x11 || "Xwayland" in names)
    }

    fun install(context: Context, distro: LinuxDistro, app: LinuxApp) {
        if (_installing.value != null) return
        _installing.value = app.binary
        _message.value = "Memasang ${app.name}... (bisa beberapa menit)"
        val appContext = context.applicationContext
        val packages = app.packages(distro)
        val command = when (distro.packageTool) {
            "apk" -> "apk add $packages"
            "pacman" -> "pacman -Sy --noconfirm $packages"
            "dnf" -> "dnf install -y $packages"
            else -> "export DEBIAN_FRONTEND=noninteractive; apt-get update && apt-get install -y $packages"
        }
        scope.launch {
            val result = LinuxRootfsManager(appContext).executeInDistro(
                distro, command, timeoutMs = 30 * 60_000L, maxOutputChars = 4_000_000
            )
            _message.value = if (result.exitCode == 0) {
                "${app.name} terpasang"
            } else {
                "Gagal memasang:\n" + result.output.takeLast(600)
            }
            _installing.value = null
            _revision.value++
        }
    }

    /** Nyalakan server bila perlu lalu jalankan [app]. [onStarted] dipanggil saat server siap. */
    fun open(context: Context, distro: LinuxDistro, app: LinuxApp, onStarted: () -> Unit) {
        val appContext = context.applicationContext
        _message.value = "Membuka ${app.name}..."
        scope.launch {
            if (!WaylandSession.running.value) WaylandSession.start(appContext, distro)
            val ready = withTimeoutOrNull(20_000L) { WaylandSession.running.first { it } }
            if (ready == null) {
                _message.value = WaylandSession.error.value.ifBlank { "Server display gagal menyala" }
                return@launch
            }
            _message.value = ""
            launch(Dispatchers.Main) { onStarted() }
            val runner = if (app.x11) "wm-x11" else WaylandSession.GUEST_HELPER
            val log = "${WaylandSession.GUEST_RUNTIME_DIR}/${app.binary}.log"
            // Keluaran ke berkas agar proses tidak dihentikan karena log terlalu panjang.
            val result = LinuxRootfsManager(appContext).executeInDistro(
                distro, "$runner ${app.binary} >$log 2>&1", timeoutMs = Long.MAX_VALUE / 2
            )
            if (result.exitCode != 0) {
                val tail = runCatching {
                    File(WaylandSession.runtimeDir(appContext, distro), "${app.binary}.log").readText().takeLast(600)
                }.getOrDefault(result.output.takeLast(600))
                _message.value = "${app.name} berhenti (kode ${result.exitCode}):\n$tail"
            }
        }
    }
}
