package com.example.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import rikka.shizuku.Shizuku
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Phase 4: penerapan otomatis begitu server Shizuku menyala (binder diterima aplikasi).
 *
 * Yang dilakukan, hanya bila memang perlu:
 *  1. Memberi izin sistem (`PrivilegeBridge.grantCommandLine`) bila WRITE_SECURE_SETTINGS atau DUMP belum aktif.
 *  2. Mematikan Phantom Process Killer (`PhantomProcessGuard.shellCommandLine`) di Android 12+ bila belum terlindungi.
 * Keduanya idempoten dan dijalankan LEWAT SERVER (user service), jadi tidak butuh Debugging nirkabel menyala.
 *
 * Dipasang dari [ElevatedShizukuProvider.onCreate], yaitu saat proses aplikasi dibuat, supaya tetap jalan
 * walaupun kartu Mode Elevated tidak pernah dibuka. Hasilnya ada di [report] dan ditampilkan di log kartu.
 *
 * Bisa dimatikan lewat sakelar di kartu Mode Elevated ([setEnabled]); bawaannya menyala. Hanya berjalan sekali
 * per sesi server: binder yang putus mengosongkan penanda itu, jadi penerapan diulang saat server dinyalakan lagi.
 */
object ElevatedAutoApply {

    private const val PREFS = "elevated_prefs"
    private const val KEY_ENABLED = "auto_apply_enabled"

    // Memberi server waktu menyelesaikan serah terima binder sebelum user service dipakai.
    private const val SETTLE_MS = 1_500L

    private val REQUIRED_PERMISSIONS = listOf(
        Manifest.permission.WRITE_SECURE_SETTINGS,
        "android.permission.DUMP"
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val installed = AtomicBoolean(false)
    private val running = AtomicBoolean(false)
    private val doneThisSession = AtomicBoolean(false)

    private val _report = MutableStateFlow("")

    /** Ringkasan penerapan otomatis terakhir (kosong bila belum pernah jalan). */
    val report: StateFlow<String> = _report.asStateFlow()

    // Disimpan di field agar referensinya tidak hilang selama proses hidup.
    private val receivedListener = Shizuku.OnBinderReceivedListener { onBinderReceived() }
    private val deadListener = Shizuku.OnBinderDeadListener { doneThisSession.set(false) }

    @Volatile
    private var appContext: Context? = null

    fun isEnabled(context: Context): Boolean =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_ENABLED, true)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    /** Aman dipanggil berulang; hanya memasang pendengar sekali. */
    fun install(context: Context) {
        if (!installed.compareAndSet(false, true)) return
        appContext = context.applicationContext
        runCatching {
            Shizuku.addBinderDeadListener(deadListener)
            Shizuku.addBinderReceivedListenerSticky(receivedListener)
        }
    }

    private fun onBinderReceived() {
        val context = appContext ?: return
        if (!isEnabled(context)) return
        if (doneThisSession.get()) return
        if (!running.compareAndSet(false, true)) return
        scope.launch {
            try {
                if (applyNow(context)) doneThisSession.set(true)
            } finally {
                running.set(false)
            }
        }
    }

    /** @return true bila semua langkah yang diperlukan berhasil (bila gagal, dicoba lagi saat binder datang berikutnya). */
    private suspend fun applyNow(context: Context): Boolean {
        val manager = ElevatedModeManager(context)
        val privilege = PrivilegeBridge(context)
        val phantom = PhantomProcessGuard(context)
        val report = StringBuilder("Otomatis saat server menyala (${time()}):\n")
        var ok = true

        delay(SETTLE_MS)
        if (!manager.isServerRunning()) {
            _report.value = report.append("- Server sudah berhenti lagi, dilewati.\n").toString().trimEnd()
            return false
        }

        // 1. Izin sistem.
        if (REQUIRED_PERMISSIONS.any { !hasPermission(context, it) }) {
            manager.runViaServer(privilege.grantCommandLine())
                .onSuccess {
                    report.append("- Izin sistem: perintah dijalankan lewat server (kode keluar ${it.exitCode}).\n")
                    if (it.exitCode != 0) ok = false
                }
                .onFailure {
                    report.append("- Izin sistem: gagal (${manager.describe(it)}).\n")
                    ok = false
                }
            val after = REQUIRED_PERMISSIONS.joinToString(", ") {
                "${it.substringAfterLast('.')}=${if (hasPermission(context, it)) "AKTIF" else "BELUM"}"
            }
            report.append("  Cek aplikasi: $after\n")
            if (REQUIRED_PERMISSIONS.any { !hasPermission(context, it) }) ok = false
        } else {
            report.append("- Izin sistem: sudah aktif, dilewati.\n")
        }

        // 2. Phantom Process Killer (Android 12+).
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            report.append("- Phantom Process Killer: Android di bawah 12, tidak perlu.\n")
        } else if (phantom.inspect().risk == PhantomRisk.PROTECTED) {
            report.append("- Phantom Process Killer: sudah dimatikan, dilewati.\n")
        } else {
            manager.runViaServer(phantom.shellCommandLine())
                .onSuccess {
                    report.append("- Phantom Process Killer: perintah dijalankan lewat server (kode keluar ${it.exitCode}).\n")
                    if (it.exitCode != 0) ok = false
                }
                .onFailure {
                    report.append("- Phantom Process Killer: gagal (${manager.describe(it)}).\n")
                    ok = false
                }
            manager.runViaServer(phantom.shellVerifyCommandLine())
                .onSuccess { result ->
                    result.output.trim().lines().filter { it.isNotBlank() }.forEach {
                        report.append("  $it\n")
                    }
                }
        }

        _report.value = report.toString().trimEnd()
        return ok
    }

    private fun hasPermission(context: Context, permission: String): Boolean =
        context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    private fun time(): String = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
}
