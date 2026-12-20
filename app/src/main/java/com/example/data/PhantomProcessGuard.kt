package com.example.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import java.util.concurrent.TimeUnit

/** Tingkat risiko proses Linux dimatikan Android (Phantom Process Killer, Android 12+). */
enum class PhantomRisk {
    /** Android < 12: pembatasan ini belum ada. */
    NOT_APPLICABLE,

    /** Pembatasan sudah dimatikan / batas dinaikkan. */
    PROTECTED,

    /** Batas proses fantom masih standar (mis. 32): sesi Linux bisa dimatikan. */
    AT_RISK,

    /** Tidak bisa dibaca tanpa ADB; anggap berisiko sampai dibuktikan sebaliknya. */
    UNKNOWN
}

data class PhantomState(
    val sdk: Int = Build.VERSION.SDK_INT,
    val risk: PhantomRisk = PhantomRisk.UNKNOWN,
    /** Nilai `max_phantom_processes` bila berhasil dibaca (biasanya hanya bisa lewat ADB). */
    val maxPhantomProcesses: Int? = null,
    /** True bila opsi "Disable child process restrictions" aktif (`settings_enable_monitor_phantom_procs`=0). */
    val monitorDisabled: Boolean? = null,
    /** True bila aplikasi sudah diberi WRITE_SECURE_SETTINGS lewat `pm grant`. */
    val canWriteSecureSettings: Boolean = false,
    val adbCommand: String = "",
    val adbGrantCommand: String = ""
)

/**
 * Deteksi & mitigasi Phantom Process Killer (Android 12–16).
 *
 * Batasan jujur: nilai `max_phantom_processes` ada di DeviceConfig dan umumnya TIDAK bisa dibaca
 * maupun diubah oleh aplikasi biasa. Karena itu aplikasi hanya:
 * 1. mencoba membaca nilainya (berhasil hanya di perangkat tertentu) dan opsi developer
 *    `settings_enable_monitor_phantom_procs`;
 * 2. menampilkan perintah ADB satu baris untuk mematikan pembatasan;
 * 3. bila pengguna memberi WRITE_SECURE_SETTINGS lewat ADB, mengubah opsi developer langsung.
 */
class PhantomProcessGuard(private val context: Context) {

    fun inspect(): PhantomState {
        val sdk = Build.VERSION.SDK_INT
        val pkg = context.packageName
        val adb = adbCommand()
        val grant = "adb shell pm grant $pkg ${Manifest.permission.WRITE_SECURE_SETTINGS}"
        val canWrite = context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) ==
            PackageManager.PERMISSION_GRANTED
        if (sdk < Build.VERSION_CODES.S) {
            return PhantomState(
                sdk = sdk,
                risk = PhantomRisk.NOT_APPLICABLE,
                canWriteSecureSettings = canWrite,
                adbCommand = adb,
                adbGrantCommand = grant
            )
        }

        val monitorDisabled = when (readGlobalInt(MONITOR_KEY)) {
            0 -> true
            1 -> false
            else -> null
        }
        val max = readMaxPhantomProcesses()
        val risk = when {
            monitorDisabled == true -> PhantomRisk.PROTECTED
            max != null && max >= RAISED_LIMIT -> PhantomRisk.PROTECTED
            max != null -> PhantomRisk.AT_RISK
            else -> PhantomRisk.UNKNOWN
        }
        return PhantomState(
            sdk = sdk,
            risk = risk,
            maxPhantomProcesses = max,
            monitorDisabled = monitorDisabled,
            canWriteSecureSettings = canWrite,
            adbCommand = adb,
            adbGrantCommand = grant
        )
    }

    /** Perintah ADB satu baris untuk menaikkan batas proses fantom & mematikan pemantauan. */
    fun adbCommand(): String = "adb shell \"" + shellCommandLine() + "\""

    /**
     * Perintah yang sama untuk dijalankan LANGSUNG di shell (UID shell), tanpa awalan `adb shell`.
     * Dipakai Mode Elevated: aplikasi menyambung ke Debugging nirkabel miliknya sendiri, jadi tanpa PC.
     */
    fun shellCommandLine(): String =
        "/system/bin/device_config set_sync_disabled_for_tests persistent; " +
            "/system/bin/device_config put activity_manager max_phantom_processes 2147483647; " +
            "settings put global $MONITOR_KEY false"

    /** Membaca balik dua nilai yang diubah, untuk membuktikan perintahnya benar-benar berlaku. */
    fun shellVerifyCommandLine(): String =
        "echo max_phantom_processes=$(/system/bin/device_config get activity_manager max_phantom_processes); " +
            "echo $MONITOR_KEY=$(settings get global $MONITOR_KEY)"

    /**
     * Mematikan pemantauan proses fantom lewat Settings.Global. Hanya berhasil bila
     * WRITE_SECURE_SETTINGS sudah di-grant lewat ADB. Tidak mengubah `max_phantom_processes`.
     */
    fun applyMonitorFix(): Result<Unit> = runCatching {
        check(context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) ==
            PackageManager.PERMISSION_GRANTED) {
            "WRITE_SECURE_SETTINGS belum diberikan. Jalankan: adb shell pm grant ${context.packageName} " +
                Manifest.permission.WRITE_SECURE_SETTINGS
        }
        check(Settings.Global.putInt(context.contentResolver, MONITOR_KEY, 0)) {
            "Sistem menolak perubahan $MONITOR_KEY"
        }
    }

    private fun readGlobalInt(key: String): Int? = runCatching {
        Settings.Global.getInt(context.contentResolver, key)
    }.getOrNull()

    private fun readMaxPhantomProcesses(): Int? = runCatching {
        val p = ProcessBuilder(
            "/system/bin/device_config", "get", "activity_manager", "max_phantom_processes"
        ).redirectErrorStream(true).start()
        if (!p.waitFor(3, TimeUnit.SECONDS)) {
            p.destroyForcibly()
            return@runCatching null
        }
        if (p.exitValue() != 0) return@runCatching null
        p.inputStream.bufferedReader().readText().trim().toIntOrNull()
    }.getOrNull()

    companion object {
        const val MONITOR_KEY = "settings_enable_monitor_phantom_procs"
        private const val RAISED_LIMIT = 1_000_000
    }
}
