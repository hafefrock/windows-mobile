package com.example.data

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class PrivilegeBridgeState(
    val packageName: String = "",
    val isShizukuInstalled: Boolean = false,
    val isDevOptionsEnabled: Boolean = false,
    val isAdbEnabled: Boolean = false,
    val hasWriteSecureSettings: Boolean = false,
    val hasDumpPermission: Boolean = false,
    val isRootAvailable: Boolean = false,
    val isAccessibilityEnabled: Boolean = false,
    val adbGrantScript: String = "",
    val adbProotPushCommand: String = ""
)

class PrivilegeBridge(private val context: Context) {

    private val shizukuPkg = "moe.shizuku.privileged.api"

    fun inspect(isAccessibilityEnabled: Boolean): PrivilegeBridgeState {
        val pkg = context.packageName
        val hasSecure = context.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") ==
            PackageManager.PERMISSION_GRANTED
        val hasDump = context.checkSelfPermission("android.permission.DUMP") ==
            PackageManager.PERMISSION_GRANTED
        val devEnabled = runCatching {
            Settings.Global.getInt(context.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1
        }.getOrDefault(false)
        val adbEnabled = runCatching {
            Settings.Global.getInt(context.contentResolver, Settings.Global.ADB_ENABLED, 0) == 1
        }.getOrDefault(false)
        val shizukuInstalled = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(shizukuPkg, PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(shizukuPkg, 0)
            }
            true
        }.getOrDefault(false)
        val suExists = findSuBinary() != null

        val grantScript = buildAdbGrantScript(pkg)
        val pushProotCmd = "adb push proot /data/local/tmp/proot && adb shell chmod 755 /data/local/tmp/proot"

        return PrivilegeBridgeState(
            packageName = pkg,
            isShizukuInstalled = shizukuInstalled,
            isDevOptionsEnabled = devEnabled,
            isAdbEnabled = adbEnabled,
            hasWriteSecureSettings = hasSecure,
            hasDumpPermission = hasDump,
            isRootAvailable = suExists,
            isAccessibilityEnabled = isAccessibilityEnabled,
            adbGrantScript = grantScript,
            adbProotPushCommand = pushProotCmd
        )
    }

    fun buildAdbGrantScript(pkg: String): String {
        val a11yComponent = "$pkg/com.example.service.FluentAccessibilityService"
        return buildString {
            append("adb shell \"")
            append("pm grant $pkg android.permission.WRITE_SECURE_SETTINGS; ")
            append("pm grant $pkg android.permission.DUMP; ")
            append("pm grant $pkg android.permission.PACKAGE_USAGE_STATS; ")
            append("appops set $pkg MANAGE_EXTERNAL_STORAGE allow; ")
            append("appops set $pkg WRITE_SETTINGS allow; ")
            append("appops set $pkg REQUEST_INSTALL_PACKAGES allow; ")
            append("appops set $pkg SYSTEM_ALERT_WINDOW allow; ")
            append("settings put secure enabled_accessibility_services $a11yComponent; ")
            append("settings put secure accessibility_enabled 1")
            append("\"")
        }
    }

    suspend fun grantAllViaRoot(): Result<String> = withContext(Dispatchers.IO) {
        val su = findSuBinary() ?: return@withContext Result.failure(IllegalStateException("Akses root (su) tidak ditemukan."))
        val pkg = context.packageName
        val a11yComponent = "$pkg/com.example.service.FluentAccessibilityService"
        val commands = listOf(
            "pm grant $pkg android.permission.WRITE_SECURE_SETTINGS",
            "pm grant $pkg android.permission.DUMP",
            "pm grant $pkg android.permission.PACKAGE_USAGE_STATS",
            "appops set $pkg MANAGE_EXTERNAL_STORAGE allow",
            "appops set $pkg WRITE_SETTINGS allow",
            "appops set $pkg REQUEST_INSTALL_PACKAGES allow",
            "appops set $pkg SYSTEM_ALERT_WINDOW allow",
            "settings put secure enabled_accessibility_services $a11yComponent",
            "settings put secure accessibility_enabled 1"
        ).joinToString("; ")
        runCatching {
            val p = ProcessBuilder(su, "-c", commands).redirectErrorStream(true).start()
            val out = p.inputStream.bufferedReader().readText().trim()
            val code = p.waitFor()
            if (code == 0) "Seluruh izin sistem berhasil diaktifkan lewat root!"
            else error("Root mengembalikan kode $code: ${out.take(200)}")
        }
    }

    fun copyToClipboard(label: String, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    fun openDeveloperSettings() {
        val intent = Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val ok = runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
        if (!ok) {
            runCatching {
                context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }

    fun openShizukuApp(): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(shizukuPkg) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    private fun findSuBinary(): String? {
        val candidates = listOf(
            "/system/bin/su",
            "/system/xbin/su",
            "/sbin/su",
            "/su/bin/su",
            "/data/local/xbin/su",
            "/data/local/bin/su"
        )
        return candidates.firstOrNull { File(it).exists() && File(it).canExecute() }
    }
}
