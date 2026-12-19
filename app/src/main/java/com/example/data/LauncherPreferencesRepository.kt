package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.launcherDataStore: DataStore<Preferences> by preferencesDataStore(name = "fluent11_prefs")

class LauncherPreferencesRepository(private val context: Context) {

    private object Keys {
        val THEME = stringPreferencesKey("theme_pref")
        val ACCENT = stringPreferencesKey("accent_option")
        val WALLPAPER = stringPreferencesKey("wallpaper_key")
        val CUSTOM_WALLPAPER_PATH = stringPreferencesKey("custom_wallpaper_path")
        val TASKBAR_ALIGNMENT = stringPreferencesKey("taskbar_alignment")
        val ICON_SIZE = stringPreferencesKey("icon_size")
        val SHOW_DESKTOP_SYSTEM_ICONS = booleanPreferencesKey("show_desktop_system_icons")
        val SHOW_TASKBAR_SEARCH = booleanPreferencesKey("show_taskbar_search")
        val GLASS_OPACITY = intPreferencesKey("glass_opacity")
        val PINNED_TASKBAR = stringPreferencesKey("pinned_taskbar_csv")
        val PINNED_START = stringPreferencesKey("pinned_start_csv")
        val PINNED_DESKTOP = stringPreferencesKey("pinned_desktop_csv")
        val HIDDEN_PACKAGES = stringSetPreferencesKey("hidden_packages")
        val RECENT_PACKAGES = stringPreferencesKey("recent_packages_csv")
        val DEFAULT_PROMPT_DISMISSED = booleanPreferencesKey("default_prompt_dismissed")
    }

    val settingsFlow: Flow<LauncherSettings> = context.launcherDataStore.data.map { prefs ->
        val theme = prefs[Keys.THEME]?.let { runCatching { ThemePreference.valueOf(it) }.getOrNull() }
            ?: ThemePreference.DARK
        val accent = prefs[Keys.ACCENT]?.let { runCatching { AccentOption.valueOf(it) }.getOrNull() }
            ?: AccentOption.AZURE
        val wallpaper = WallpaperOption.entries.find { it.key == prefs[Keys.WALLPAPER] }
            ?: WallpaperOption.BLOOM_DARK
        val alignment = prefs[Keys.TASKBAR_ALIGNMENT]?.let {
            runCatching { TaskbarAlignment.valueOf(it) }.getOrNull()
        } ?: TaskbarAlignment.CENTER
        val iconSize = prefs[Keys.ICON_SIZE]?.let {
            runCatching { IconSizePreference.valueOf(it) }.getOrNull()
        } ?: IconSizePreference.MEDIUM

        LauncherSettings(
            themePreference = theme,
            accentOption = accent,
            wallpaperOption = wallpaper,
            customWallpaperPath = prefs[Keys.CUSTOM_WALLPAPER_PATH],
            taskbarAlignment = alignment,
            iconSize = iconSize,
            showDesktopSystemIcons = prefs[Keys.SHOW_DESKTOP_SYSTEM_ICONS] ?: true,
            showTaskbarSearch = prefs[Keys.SHOW_TASKBAR_SEARCH] ?: true,
            glassOpacityPercent = (prefs[Keys.GLASS_OPACITY] ?: 82).coerceIn(55, 96),
            pinnedTaskbarPackages = decodeCsv(prefs[Keys.PINNED_TASKBAR]),
            pinnedStartPackages = decodeCsv(prefs[Keys.PINNED_START]),
            pinnedDesktopPackages = decodeCsv(prefs[Keys.PINNED_DESKTOP]),
            hiddenPackages = prefs[Keys.HIDDEN_PACKAGES] ?: emptySet(),
            recentPackages = decodeCsv(prefs[Keys.RECENT_PACKAGES]),
            defaultPromptDismissed = prefs[Keys.DEFAULT_PROMPT_DISMISSED] ?: false
        )
    }

    suspend fun setTheme(theme: ThemePreference) {
        context.launcherDataStore.edit { it[Keys.THEME] = theme.name }
    }

    suspend fun setAccent(accent: AccentOption) {
        context.launcherDataStore.edit { it[Keys.ACCENT] = accent.name }
    }

    suspend fun setWallpaper(wallpaper: WallpaperOption) {
        context.launcherDataStore.edit { it[Keys.WALLPAPER] = wallpaper.key }
    }

    suspend fun setCustomWallpaperPath(path: String) {
        context.launcherDataStore.edit {
            it[Keys.CUSTOM_WALLPAPER_PATH] = path
            it[Keys.WALLPAPER] = WallpaperOption.CUSTOM.key
        }
    }

    suspend fun setTaskbarAlignment(alignment: TaskbarAlignment) {
        context.launcherDataStore.edit { it[Keys.TASKBAR_ALIGNMENT] = alignment.name }
    }

    suspend fun setIconSize(size: IconSizePreference) {
        context.launcherDataStore.edit { it[Keys.ICON_SIZE] = size.name }
    }

    suspend fun setShowDesktopSystemIcons(show: Boolean) {
        context.launcherDataStore.edit { it[Keys.SHOW_DESKTOP_SYSTEM_ICONS] = show }
    }

    suspend fun setShowTaskbarSearch(show: Boolean) {
        context.launcherDataStore.edit { it[Keys.SHOW_TASKBAR_SEARCH] = show }
    }

    suspend fun setGlassOpacity(percent: Int) {
        context.launcherDataStore.edit { it[Keys.GLASS_OPACITY] = percent.coerceIn(55, 96) }
    }

    suspend fun setDefaultPromptDismissed(dismissed: Boolean) {
        context.launcherDataStore.edit { it[Keys.DEFAULT_PROMPT_DISMISSED] = dismissed }
    }

    suspend fun togglePinnedTaskbar(packageName: String) {
        context.launcherDataStore.edit { prefs ->
            val current = decodeCsv(prefs[Keys.PINNED_TASKBAR]).toMutableList()
            if (packageName in current) {
                current.remove(packageName)
            } else {
                if (current.size >= 5) current.removeAt(0)
                current.add(packageName)
            }
            prefs[Keys.PINNED_TASKBAR] = current.joinToString(",")
        }
    }

    suspend fun seedInitialPinsIfEmpty(
        taskbar: List<String>,
        start: List<String>,
        desktop: List<String>
    ) {
        context.launcherDataStore.edit { prefs ->
            if (prefs[Keys.PINNED_TASKBAR] == null && taskbar.isNotEmpty()) {
                prefs[Keys.PINNED_TASKBAR] = taskbar.take(4).joinToString(",")
            }
            if (prefs[Keys.PINNED_START] == null && start.isNotEmpty()) {
                prefs[Keys.PINNED_START] = start.take(12).joinToString(",")
            }
            if (prefs[Keys.PINNED_DESKTOP] == null && desktop.isNotEmpty()) {
                prefs[Keys.PINNED_DESKTOP] = desktop.take(6).joinToString(",")
            }
        }
    }

    suspend fun togglePinnedStart(packageName: String) {
        context.launcherDataStore.edit { prefs ->
            val current = decodeCsv(prefs[Keys.PINNED_START]).toMutableList()
            if (packageName in current) current.remove(packageName) else current.add(packageName)
            prefs[Keys.PINNED_START] = current.joinToString(",")
        }
    }

    suspend fun togglePinnedDesktop(packageName: String) {
        context.launcherDataStore.edit { prefs ->
            val current = decodeCsv(prefs[Keys.PINNED_DESKTOP]).toMutableList()
            if (packageName in current) current.remove(packageName) else current.add(packageName)
            prefs[Keys.PINNED_DESKTOP] = current.joinToString(",")
        }
    }

    suspend fun toggleHidden(packageName: String) {
        context.launcherDataStore.edit { prefs ->
            val current = (prefs[Keys.HIDDEN_PACKAGES] ?: emptySet()).toMutableSet()
            if (packageName in current) current.remove(packageName) else current.add(packageName)
            prefs[Keys.HIDDEN_PACKAGES] = current
        }
    }

    suspend fun recordRecentLaunch(packageName: String) {
        context.launcherDataStore.edit { prefs ->
            val current = decodeCsv(prefs[Keys.RECENT_PACKAGES]).toMutableList()
            current.remove(packageName)
            current.add(0, packageName)
            prefs[Keys.RECENT_PACKAGES] = current.take(8).joinToString(",")
        }
    }

    private fun decodeCsv(raw: String?): List<String> =
        raw?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
}
