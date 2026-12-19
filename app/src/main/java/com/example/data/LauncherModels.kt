package com.example.data

import androidx.compose.ui.graphics.ImageBitmap

data class InstalledApp(
    val packageName: String,
    val activityName: String,
    val label: String,
    val versionName: String,
    val isSystemApp: Boolean,
    val categoryHint: AppCategory,
    val icon: ImageBitmap? = null,
    val uid: Int = 0,
    val targetSdkVersion: Int = 0,
    val sourceDir: String = ""
) {
    val uniqueKey: String get() = "$packageName/$activityName"
}

enum class AppCategory(val titleId: String) {
    COMMUNICATION("Komunikasi"),
    MEDIA("Media & Hiburan"),
    PRODUCTIVITY("Produktivitas"),
    UTILITIES("Utilitas & Sistem"),
    GAMES("Permainan"),
    OTHER("Lainnya")
}

data class SystemStatus(
    val batteryLevel: Int = 100,
    val isCharging: Boolean = false,
    val batteryTempC: Float = 0f,
    val batteryHealthLabel: String = "Baik",
    val isWifiConnected: Boolean = false,
    val isCellularConnected: Boolean = false,
    val isOffline: Boolean = true,
    val networkLabel: String = "Tidak terhubung",
    val mediaVolume: Int = 7,
    val maxMediaVolume: Int = 15,
    val isMuted: Boolean = false,
    val screenBrightness: Int = 128,
    val canWriteSettings: Boolean = false,
    val isDefaultLauncher: Boolean = false,
    val currentLauncherName: String = "",
    val storageInfo: StorageInfo = StorageInfo(),
    val memoryInfo: MemoryInfo = MemoryInfo(),
    val deviceDetails: DeviceDetails = DeviceDetails()
)

data class StorageInfo(
    val totalBytes: Long = 0L,
    val availableBytes: Long = 0L
) {
    val usedBytes: Long get() = (totalBytes - availableBytes).coerceAtLeast(0L)
    val usedFraction: Float
        get() = if (totalBytes > 0L) (usedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

data class MemoryInfo(
    val totalBytes: Long = 0L,
    val availableBytes: Long = 0L,
    val isLowMemory: Boolean = false
) {
    val usedBytes: Long get() = (totalBytes - availableBytes).coerceAtLeast(0L)
    val usedFraction: Float
        get() = if (totalBytes > 0L) (usedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

data class DeviceDetails(
    val manufacturer: String = "",
    val model: String = "",
    val androidVersion: String = "",
    val sdkInt: Int = 0,
    val architecture: String = "",
    val securityPatch: String = "",
    val deviceName: String = "",
    val kernelVersion: String = "",
    val toyboxVersion: String = "",
    val uid: Int = 0
)

enum class ThemePreference(val label: String) {
    SYSTEM("Sistem"),
    LIGHT("Terang"),
    DARK("Gelap")
}

enum class AccentOption(val label: String, val lightHex: Long, val darkHex: Long) {
    AZURE("Biru Azure", 0xFF0067C0, 0xFF60CDFF),
    TEAL("Toska Fluent", 0xFF007B83, 0xFF4FD8E0),
    VIOLET("Ungu Orchid", 0xFF6B4FA1, 0xFFC4A7FF),
    CORAL("Koral Hangat", 0xFFC43E59, 0xFFFF94A8),
    EMERALD("Hijau Zamrud", 0xFF0F7B55, 0xFF5AE0AE)
}

enum class WallpaperOption(val key: String, val label: String) {
    BLOOM_BLUE("bloom_blue", "Bloom Cerah"),
    BLOOM_DARK("bloom_dark", "Bloom Gelap"),
    BLOOM_SUNSET("bloom_sunset", "Senja Kaca"),
    BLOOM_AURORA("bloom_aurora", "Aurora Teal"),
    CUSTOM("custom", "Foto Galeri")
}

enum class TaskbarAlignment(val label: String) {
    CENTER("Tengah"),
    LEFT("Kiri")
}

enum class IconSizePreference(val label: String, val cellDp: Int, val iconDp: Int) {
    COMPACT("Kecil", 76, 40),
    MEDIUM("Sedang", 86, 46),
    LARGE("Besar", 98, 52)
}

data class LauncherSettings(
    val themePreference: ThemePreference = ThemePreference.DARK,
    val accentOption: AccentOption = AccentOption.AZURE,
    val wallpaperOption: WallpaperOption = WallpaperOption.BLOOM_DARK,
    val customWallpaperPath: String? = null,
    val taskbarAlignment: TaskbarAlignment = TaskbarAlignment.CENTER,
    val iconSize: IconSizePreference = IconSizePreference.MEDIUM,
    val showDesktopSystemIcons: Boolean = true,
    val showTaskbarSearch: Boolean = true,
    val glassOpacityPercent: Int = 82,
    val pinnedTaskbarPackages: List<String> = emptyList(),
    val pinnedStartPackages: List<String> = emptyList(),
    val pinnedDesktopPackages: List<String> = emptyList(),
    val hiddenPackages: Set<String> = emptySet(),
    val recentPackages: List<String> = emptyList(),
    val defaultPromptDismissed: Boolean = false
)

enum class ActiveFlyout {
    NONE,
    START,
    SEARCH,
    QUICK_SETTINGS,
    CALENDAR,
    WIDGETS,
    POWER_MENU,
    DESKTOP_MENU
}

enum class ActiveWindow {
    NONE,
    THIS_PC,
    PERSONALIZATION,
    APP_MANAGER,
    TERMINAL,
    TASK_MANAGER,
    FILE_EXPLORER,
    LINUX_MANAGER,
    PERMISSIONS
}

enum class WindowSnapMode {
    FLOATING,
    MAXIMIZED,
    SNAP_LEFT,
    SNAP_RIGHT
}

data class DesktopWindowState(
    val window: ActiveWindow,
    val isMinimized: Boolean = false,
    val snapMode: WindowSnapMode = WindowSnapMode.FLOATING,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val zIndex: Long = 0L
)

sealed class AppsLoadState {
    data object Loading : AppsLoadState()
    data class Ready(val apps: List<InstalledApp>) : AppsLoadState()
    data class Error(val message: String) : AppsLoadState()
}

data class SystemShortcutAction(
    val id: String,
    val label: String,
    val subtitle: String = ""
)
