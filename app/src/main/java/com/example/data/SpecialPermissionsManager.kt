package com.example.data

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File

enum class SpecialPermissionType {
    ALL_FILES,
    WRITE_SETTINGS,
    INSTALL_APKS,
    USAGE_STATS,
    OVERLAY,
    BATTERY_UNRESTRICTED
}

data class SpecialPermissionStatus(
    val type: SpecialPermissionType,
    val title: String,
    val description: String,
    val granted: Boolean
)

class SpecialPermissionsManager(private val context: Context) {

    fun checkAll(isDefaultLauncher: Boolean): List<SpecialPermissionStatus> = listOf(
        SpecialPermissionStatus(
            type = SpecialPermissionType.ALL_FILES,
            title = "Akses Semua File",
            description = "Baca & kelola seluruh folder /sdcard di File Explorer dan Terminal Linux.",
            granted = isAllFilesGranted()
        ),
        SpecialPermissionStatus(
            type = SpecialPermissionType.WRITE_SETTINGS,
            title = "Ubah Setelan Sistem",
            description = "Aktifkan slider kecerahan layar asli langsung di Tindakan Cepat.",
            granted = canWriteSystemSettings()
        ),
        SpecialPermissionStatus(
            type = SpecialPermissionType.INSTALL_APKS,
            title = "Instal APK Langsung",
            description = "Ketuk file .apk di File Explorer untuk langsung memasangnya.",
            granted = canInstallPackages()
        ),
        SpecialPermissionStatus(
            type = SpecialPermissionType.USAGE_STATS,
            title = "Akses Penggunaan Aplikasi",
            description = "Tampilkan aplikasi yang paling baru dipakai di bagian Disarankan.",
            granted = isUsageStatsGranted()
        ),
        SpecialPermissionStatus(
            type = SpecialPermissionType.OVERLAY,
            title = "Tampil di Atas Aplikasi",
            description = "Mengizinkan panel/overlay desktop tampil di atas aplikasi lain.",
            granted = canDrawOverlay()
        ),
        SpecialPermissionStatus(
            type = SpecialPermissionType.BATTERY_UNRESTRICTED,
            title = "Tanpa Pembatasan Baterai",
            description = "Mencegah Android mematikan launcher & monitor kernel di latar belakang.",
            granted = isIgnoringBatteryOptimizations()
        )
    )

    fun isAllFilesGranted(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            true
        }

    fun canWriteSystemSettings(): Boolean = Settings.System.canWrite(context)

    fun canInstallPackages(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }

    fun isUsageStatsGranted(): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun canDrawOverlay(): Boolean = Settings.canDrawOverlays(context)

    fun isIgnoringBatteryOptimizations(): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    fun openPermissionScreen(type: SpecialPermissionType) {
        val pkgUri = Uri.parse("package:${context.packageName}")
        val intent = when (type) {
            SpecialPermissionType.ALL_FILES -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, pkgUri)
                } else {
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri)
                }
            }
            SpecialPermissionType.WRITE_SETTINGS ->
                Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, pkgUri)
            SpecialPermissionType.INSTALL_APKS -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, pkgUri)
                } else {
                    Intent(Settings.ACTION_SECURITY_SETTINGS)
                }
            }
            SpecialPermissionType.USAGE_STATS ->
                Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
            SpecialPermissionType.OVERLAY ->
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, pkgUri)
            SpecialPermissionType.BATTERY_UNRESTRICTED ->
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkgUri)
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val ok = runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
        if (!ok) {
            val fallback = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(fallback) }
        }
    }

    fun readScreenBrightness(): Int = runCatching {
        Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS)
    }.getOrDefault(128).coerceIn(1, 255)

    fun setScreenBrightness(value: Int): Boolean {
        if (!canWriteSystemSettings()) return false
        return runCatching {
            val target = value.coerceIn(1, 255)
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
            )
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS,
                target
            )
            true
        }.getOrDefault(false)
    }

    fun readRecentUsedPackages(limit: Int = 6): List<String> {
        if (!isUsageStatsGranted()) return emptyList()
        return runCatching {
            val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
            val end = System.currentTimeMillis()
            val start = end - (24L * 60L * 60L * 1000L)
            usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, start, end)
                .orEmpty()
                .filter { it.packageName != context.packageName && it.lastTimeUsed > 0L }
                .sortedByDescending { it.lastTimeUsed }
                .map { it.packageName }
                .distinct()
                .take(limit)
        }.getOrDefault(emptyList())
    }

    fun installApkFile(filePath: String): Boolean {
        if (!canInstallPackages()) {
            openPermissionScreen(SpecialPermissionType.INSTALL_APKS)
            return false
        }
        val file = File(filePath)
        if (!file.exists()) return false
        return runCatching {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }
}
