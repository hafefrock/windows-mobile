package com.example.data

import android.app.ActivityManager
import android.app.WallpaperManager
import android.app.role.RoleManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.Settings
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

class SystemIntegrationHelper(private val context: Context) {

    private val packageManager: PackageManager = context.packageManager
    private val audioManager: AudioManager =
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val connectivityManager: ConnectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val activityManager: ActivityManager =
        context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager

    private val iconCache = mutableMapOf<String, ImageBitmap>()

    suspend fun loadInstalledApps(): List<InstalledApp> = withContext(Dispatchers.IO) {
        val intent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.queryIntentActivities(
                intent,
                PackageManager.ResolveInfoFlags.of(0L)
            )
        } else {
            @Suppress("DEPRECATION")
            packageManager.queryIntentActivities(intent, 0)
        }

        val myPkg = context.packageName
        resolveInfos
            .filter { it.activityInfo.packageName != myPkg }
            .distinctBy { it.activityInfo.packageName }
            .map { info ->
                val pkg = info.activityInfo.packageName
                val appInfo = info.activityInfo.applicationInfo
                val label = info.loadLabel(packageManager)?.toString()?.trim().orEmpty()
                    .ifEmpty { pkg.substringAfterLast('.') }
                val version = runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        packageManager.getPackageInfo(
                            pkg,
                            PackageManager.PackageInfoFlags.of(0L)
                        ).versionName
                    } else {
                        @Suppress("DEPRECATION")
                        packageManager.getPackageInfo(pkg, 0).versionName
                    }
                }.getOrNull().orEmpty().ifEmpty { "1.0" }
                val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                val cachedIcon = iconCache[pkg] ?: runCatching {
                    drawableToImageBitmap(info.loadIcon(packageManager), 120)
                }.getOrNull()?.also { iconCache[pkg] = it }

                InstalledApp(
                    packageName = pkg,
                    activityName = info.activityInfo.name,
                    label = label,
                    versionName = version,
                    isSystemApp = isSystem,
                    categoryHint = inferCategory(pkg, label, appInfo),
                    icon = cachedIcon,
                    uid = appInfo.uid,
                    targetSdkVersion = appInfo.targetSdkVersion,
                    sourceDir = appInfo.sourceDir.orEmpty()
                )
            }
            .sortedBy { it.label.lowercase(Locale.getDefault()) }
    }

    private fun inferCategory(
        pkg: String,
        label: String,
        appInfo: ApplicationInfo
    ): AppCategory {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            when (appInfo.category) {
                ApplicationInfo.CATEGORY_GAME -> return AppCategory.GAMES
                ApplicationInfo.CATEGORY_SOCIAL -> return AppCategory.COMMUNICATION
                ApplicationInfo.CATEGORY_AUDIO,
                ApplicationInfo.CATEGORY_VIDEO,
                ApplicationInfo.CATEGORY_IMAGE -> return AppCategory.MEDIA
                ApplicationInfo.CATEGORY_PRODUCTIVITY -> return AppCategory.PRODUCTIVITY
                else -> Unit
            }
        }
        val key = "$pkg $label".lowercase(Locale.getDefault())
        return when {
            listOf("whatsapp", "telegram", "message", "sms", "phone", "dial", "contact", "mail", "gmail", "chat", "discord", "meet").any { it in key } ->
                AppCategory.COMMUNICATION
            listOf("youtube", "spotify", "music", "video", "camera", "gallery", "photo", "netflix", "tiktok", "media", "vlc").any { it in key } ->
                AppCategory.MEDIA
            listOf("docs", "sheet", "note", "keep", "drive", "calendar", "office", "pdf", "file", "explorer", "chrome", "browser", "edge", "firefox").any { it in key } ->
                AppCategory.PRODUCTIVITY
            listOf("setting", "clock", "alarm", "calc", "map", "play", "store", "security", "manager", "battery", "tool").any { it in key } ->
                AppCategory.UTILITIES
            listOf("game", "chess", "craft", "pubg", "roblox").any { it in key } ->
                AppCategory.GAMES
            else -> AppCategory.OTHER
        }
    }

    private fun drawableToImageBitmap(drawable: Drawable, targetPx: Int): ImageBitmap {
        val width = if (drawable.intrinsicWidth > 0) drawable.intrinsicWidth else targetPx
        val height = if (drawable.intrinsicHeight > 0) drawable.intrinsicHeight else targetPx
        val scale = targetPx.toFloat() / maxOf(width, height).toFloat()
        val outW = (width * scale).toInt().coerceIn(32, targetPx)
        val outH = (height * scale).toInt().coerceIn(32, targetPx)
        val bitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        return bitmap.asImageBitmap()
    }

    fun observePackageChanges(): Flow<Unit> = callbackFlow {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                val pkg = intent?.data?.schemeSpecificPart
                if (pkg != null) iconCache.remove(pkg)
                trySend(Unit)
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            context.registerReceiver(receiver, filter)
        }
        awaitClose { runCatching { context.unregisterReceiver(receiver) } }
    }

    fun observeBatteryChanges(): Flow<SystemStatus> = callbackFlow {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                trySend(readBatterySnapshot(intent))
            }
        }
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        val initial = context.registerReceiver(receiver, filter)
        trySend(readBatterySnapshot(initial))
        awaitClose { runCatching { context.unregisterReceiver(receiver) } }
    }

    private fun readBatterySnapshot(intent: Intent?): SystemStatus {
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) (level * 100) / scale else 100
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val tempTenths = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val health = when (intent?.getIntExtra(BatteryManager.EXTRA_HEALTH, -1)) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "Baik"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Panas"
            BatteryManager.BATTERY_HEALTH_COLD -> "Dingin"
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Tegangan Tinggi"
            BatteryManager.BATTERY_HEALTH_DEAD -> "Lemah"
            else -> "Normal"
        }
        return SystemStatus(
            batteryLevel = pct.coerceIn(0, 100),
            isCharging = charging,
            batteryTempC = tempTenths / 10f,
            batteryHealthLabel = health
        )
    }

    fun observeNetworkStatus(): Flow<Triple<Boolean, Boolean, String>> = callbackFlow {
        fun current(): Triple<Boolean, Boolean, String> {
            val active = connectivityManager.activeNetwork
            val caps = active?.let { connectivityManager.getNetworkCapabilities(it) }
            val wifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
            val cell = caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
            val eth = caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true
            val label = when {
                wifi -> "Wi-Fi Terhubung"
                eth -> "Ethernet"
                cell -> "Data Seluler"
                else -> "Offline"
            }
            return Triple(wifi || eth, cell, label)
        }

        trySend(current())
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                trySend(current())
            }

            override fun onLost(network: Network) {
                trySend(current())
            }

            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                trySend(current())
            }
        }
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        runCatching { connectivityManager.registerNetworkCallback(request, callback) }
        awaitClose { runCatching { connectivityManager.unregisterNetworkCallback(callback) } }
    }

    fun getVolumeState(): Pair<Int, Int> {
        val current = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        return current to max
    }

    fun setMediaVolume(value: Int): Int {
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val target = value.coerceIn(0, max)
        runCatching { audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0) }
        return audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
    }

    fun toggleMuteMedia(): Int {
        val current = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        val target = if (current > 0) 0 else (audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC) / 2).coerceAtLeast(1)
        return setMediaVolume(target)
    }

    fun isDefaultLauncher(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = context.getSystemService(RoleManager::class.java)
            if (roleManager != null && roleManager.isRoleAvailable(RoleManager.ROLE_HOME)) {
                return roleManager.isRoleHeld(RoleManager.ROLE_HOME)
            }
        }
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val resolveInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.resolveActivity(intent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()))
        } else {
            @Suppress("DEPRECATION")
            packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
        }
        return resolveInfo?.activityInfo?.packageName == context.packageName
    }

    fun currentDefaultLauncherName(): String {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val resolveInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.resolveActivity(intent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()))
        } else {
            @Suppress("DEPRECATION")
            packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
        }
        return resolveInfo?.loadLabel(packageManager)?.toString().orEmpty().ifEmpty { "Launcher Sistem" }
    }

    fun buildDefaultLauncherRequestIntent(): Intent {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = context.getSystemService(RoleManager::class.java)
            if (roleManager != null && roleManager.isRoleAvailable(RoleManager.ROLE_HOME) && !roleManager.isRoleHeld(RoleManager.ROLE_HOME)) {
                return roleManager.createRequestRoleIntent(RoleManager.ROLE_HOME)
            }
        }
        return Intent(Settings.ACTION_HOME_SETTINGS)
    }

    fun readStorageInfo(): StorageInfo {
        return runCatching {
            val stat = StatFs(Environment.getDataDirectory().path)
            StorageInfo(
                totalBytes = stat.blockCountLong * stat.blockSizeLong,
                availableBytes = stat.availableBlocksLong * stat.blockSizeLong
            )
        }.getOrDefault(StorageInfo())
    }

    fun readMemoryInfo(): MemoryInfo {
        return runCatching {
            val info = ActivityManager.MemoryInfo()
            activityManager.getMemoryInfo(info)
            MemoryInfo(
                totalBytes = info.totalMem,
                availableBytes = info.availMem,
                isLowMemory = info.lowMemory
            )
        }.getOrDefault(MemoryInfo())
    }

    fun readDeviceDetails(): DeviceDetails {
        val manufacturer = Build.MANUFACTURER.replaceFirstChar {
            if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString()
        }
        val model = Build.MODEL.orEmpty()
        val securityPatch = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) Build.VERSION.SECURITY_PATCH else "-"
        val arch = Build.SUPPORTED_ABIS.firstOrNull().orEmpty().ifEmpty { "arm64" }
        return DeviceDetails(
            manufacturer = manufacturer,
            model = model,
            androidVersion = Build.VERSION.RELEASE.orEmpty(),
            sdkInt = Build.VERSION.SDK_INT,
            architecture = arch,
            securityPatch = securityPatch,
            deviceName = "$manufacturer $model".trim(),
            kernelVersion = System.getProperty("os.version").orEmpty().ifEmpty { "Linux" },
            toyboxVersion = "Toybox (/system/bin/sh)",
            uid = android.os.Process.myUid()
        )
    }

    fun launchApp(packageName: String): Boolean {
        return runCatching {
            val launchIntent = packageManager.getLaunchIntentForPackage(packageName) ?: return false
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            context.startActivity(launchIntent)
            true
        }.getOrDefault(false)
    }

    fun openAppInfo(packageName: String) {
        startSafe(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:$packageName")
            }
        )
    }

    fun uninstallApp(packageName: String) {
        startSafe(
            Intent(Intent.ACTION_DELETE).apply {
                data = Uri.parse("package:$packageName")
            }
        )
    }

    fun openInternetPanel() {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
        } else {
            Intent(Settings.ACTION_WIFI_SETTINGS)
        }
        startSafe(intent, fallback = Intent(Settings.ACTION_WIFI_SETTINGS))
    }

    fun openVolumePanel() {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Intent(Settings.Panel.ACTION_VOLUME)
        } else {
            Intent(Settings.ACTION_SOUND_SETTINGS)
        }
        startSafe(intent, fallback = Intent(Settings.ACTION_SOUND_SETTINGS))
    }

    fun openBluetoothSettings() = startSafe(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
    fun openAirplaneSettings() = startSafe(Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS))
    fun openLocationSettings() = startSafe(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
    fun openDisplaySettings() = startSafe(Intent(Settings.ACTION_DISPLAY_SETTINGS))
    fun openBatterySaverSettings() = startSafe(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS))
    fun openSystemSettings() = startSafe(Intent(Settings.ACTION_SETTINGS))
    fun openHomeSettings() = startSafe(Intent(Settings.ACTION_HOME_SETTINGS), fallback = Intent(Settings.ACTION_SETTINGS))
    fun openNotificationSettings() = startSafe(
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        },
        fallback = Intent(Settings.ACTION_SETTINGS)
    )
    fun openSystemWallpaperChooser() = startSafe(Intent(Intent.ACTION_SET_WALLPAPER))
    fun openSystemFiles() {
        val candidates = listOf(
            Intent(Intent.ACTION_VIEW).setType("vnd.android.document/directory"),
            Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
            },
            Intent("android.intent.action.VIEW_DOWNLOADS")
        )
        for (candidate in candidates) {
            if (startSafe(candidate)) return
        }
        openSystemSettings()
    }

    fun openAppStore() {
        val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=android"))
        val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store"))
        startSafe(market, fallback = web)
    }

    fun openDialer() = startSafe(Intent(Intent.ACTION_DIAL))

    fun openWebSearch(query: String) {
        val encoded = Uri.encode(query)
        startSafe(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=$encoded")))
    }

    fun expandNotificationShade(): Boolean {
        return runCatching {
            val statusBarService = context.getSystemService("statusbar") ?: return false
            val clazz = Class.forName("android.app.StatusBarManager")
            val method = clazz.getMethod("expandNotificationsPanel")
            method.invoke(statusBarService)
            true
        }.getOrDefault(false)
    }

    suspend fun saveCustomWallpaperFromUri(uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            val targetFile = File(context.filesDir, "custom_wallpaper.jpg")
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(targetFile).use { output ->
                    input.copyTo(output)
                }
            } ?: return@withContext null
            targetFile.absolutePath
        }.getOrNull()
    }

    suspend fun loadCustomWallpaperBitmap(path: String?): ImageBitmap? = withContext(Dispatchers.IO) {
        if (path.isNullOrBlank()) return@withContext null
        val file = File(path)
        if (!file.exists()) return@withContext null
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            val maxDim = 1600
            var sample = 1
            while (bounds.outWidth / sample > maxDim || bounds.outHeight / sample > maxDim) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeFile(file.absolutePath, opts)?.asImageBitmap()
        }.getOrNull()
    }

    suspend fun applyAsSystemWallpaper(drawableResId: Int?, customPath: String?): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                val wm = WallpaperManager.getInstance(context)
                val bitmap = when {
                    customPath != null && File(customPath).exists() -> BitmapFactory.decodeFile(customPath)
                    drawableResId != null -> BitmapFactory.decodeResource(context.resources, drawableResId)
                    else -> null
                } ?: return@withContext false
                wm.setBitmap(bitmap)
                true
            }.getOrDefault(false)
        }

    private fun startSafe(intent: Intent, fallback: Intent? = null): Boolean {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val ok = runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
        if (!ok && fallback != null) {
            fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return runCatching {
                context.startActivity(fallback)
                true
            }.getOrDefault(false)
        }
        return ok
    }

    companion object {
        fun formatBytes(bytes: Long): String {
            if (bytes <= 0L) return "0 GB"
            val gb = bytes.toDouble() / (1024.0 * 1024.0 * 1024.0)
            return if (gb >= 1.0) {
                String.format(Locale.getDefault(), "%.1f GB", gb)
            } else {
                val mb = bytes.toDouble() / (1024.0 * 1024.0)
                String.format(Locale.getDefault(), "%.0f MB", mb)
            }
        }
    }
}
