package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.RestoreFromTrash
import androidx.compose.material.icons.outlined.Wallpaper
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AccentOption
import com.example.data.IconSizePreference
import com.example.data.InstalledApp
import com.example.data.LauncherSettings
import com.example.data.SystemIntegrationHelper
import com.example.data.SystemStatus
import com.example.data.TaskbarAlignment
import com.example.data.ThemePreference
import com.example.data.WallpaperOption
import com.example.ui.components.AppIconImage
import com.example.ui.components.FluentGlassSurface
import com.example.ui.components.FluentSectionCard
import com.example.ui.components.FluentWindowChrome
import com.example.ui.components.fluentWindowSize
import com.example.ui.theme.FluentDanger
import com.example.ui.theme.FluentSuccess
import com.example.ui.theme.LocalFluentTokens

@Composable
fun ThisPcWindow(
    systemStatus: SystemStatus,
    installedAppCount: Int,
    onClose: () -> Unit,
    onOpenFiles: () -> Unit,
    onOpenSystemSettings: () -> Unit,
    onSetDefaultLauncher: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalFluentTokens.current
    val details = systemStatus.deviceDetails

    FluentGlassSurface(
        modifier = modifier
            .fluentWindowSize(portraitMaxWidth = 540.dp, portraitMaxHeight = 620.dp)
            .testTag("this_pc_window"),
        cornerRadius = 20.dp,
        shadowElevation = 22.dp,
        isWindowSurface = true
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            FluentWindowChrome(
                title = "PC Ini",
                icon = Icons.Rounded.Computer,
                onClose = onClose,
                accentStart = Color(0xFF33A3FF),
                accentEnd = Color(0xFF005FB8)
            )
            HorizontalDivider(color = tokens.cardBorder)

            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Storage & RAM cards
                FluentSectionCard {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Storage, contentDescription = null, tint = tokens.accent)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Penyimpanan Internal (C:)",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = tokens.inkPrimary
                                )
                                Text(
                                    text = "${SystemIntegrationHelper.formatBytes(systemStatus.storageInfo.usedBytes)} terpakai dari ${SystemIntegrationHelper.formatBytes(systemStatus.storageInfo.totalBytes)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = tokens.inkSecondary
                                )
                            }
                            Text(
                                text = "${(systemStatus.storageInfo.usedFraction * 100).toInt()}%",
                                style = MaterialTheme.typography.titleSmall,
                                color = tokens.accent
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        LinearProgressIndicator(
                            progress = { systemStatus.storageInfo.usedFraction },
                            color = tokens.accent,
                            trackColor = tokens.cardBorder,
                            strokeCap = StrokeCap.Round,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                        )
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = onOpenFiles,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Buka File Explorer Sistem")
                        }
                    }
                }

                FluentSectionCard {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Memory, contentDescription = null, tint = FluentSuccess)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Memori Sistem (RAM)",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = tokens.inkPrimary
                                )
                                Text(
                                    text = "${SystemIntegrationHelper.formatBytes(systemStatus.memoryInfo.usedBytes)} digunakan dari ${SystemIntegrationHelper.formatBytes(systemStatus.memoryInfo.totalBytes)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = tokens.inkSecondary
                                )
                            }
                            Text(
                                text = "${(systemStatus.memoryInfo.usedFraction * 100).toInt()}%",
                                style = MaterialTheme.typography.titleSmall,
                                color = FluentSuccess
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        LinearProgressIndicator(
                            progress = { systemStatus.memoryInfo.usedFraction },
                            color = FluentSuccess,
                            trackColor = tokens.cardBorder,
                            strokeCap = StrokeCap.Round,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                        )
                    }
                }

                // Battery + Network live metrics
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FluentSectionCard(modifier = Modifier.weight(1f)) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Icon(
                                Icons.Rounded.BatteryChargingFull,
                                contentDescription = null,
                                tint = if (systemStatus.isCharging) FluentSuccess else tokens.accent
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "${systemStatus.batteryLevel}%",
                                style = MaterialTheme.typography.titleMedium,
                                color = tokens.inkPrimary
                            )
                            Text(
                                text = "${systemStatus.batteryHealthLabel} • ${systemStatus.batteryTempC}°C",
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.inkSecondary
                            )
                        }
                    }
                    FluentSectionCard(modifier = Modifier.weight(1f)) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Icon(
                                Icons.Rounded.Wifi,
                                contentDescription = null,
                                tint = if (systemStatus.isOffline) tokens.inkSecondary else tokens.accent
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = if (systemStatus.isOffline) "Offline" else "Terhubung",
                                style = MaterialTheme.typography.titleMedium,
                                color = tokens.inkPrimary
                            )
                            Text(
                                text = systemStatus.networkLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.inkSecondary
                            )
                        }
                    }
                }

                // Real Android device specs
                FluentSectionCard {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Spesifikasi Perangkat",
                            style = MaterialTheme.typography.titleSmall,
                            color = tokens.inkPrimary
                        )
                        SpecRow("Perangkat", details.deviceName.ifEmpty { "-" })
                        SpecRow("Versi Android", "Android ${details.androidVersion} (API ${details.sdkInt})")
                        SpecRow("Kernel Linux", details.kernelVersion.ifEmpty { "Linux" })
                        SpecRow("Shell Native", details.toyboxVersion.ifEmpty { "/system/bin/sh" })
                        SpecRow("Arsitektur", details.architecture)
                        SpecRow("UID Proses", details.uid.toString())
                        SpecRow("Patch Keamanan", details.securityPatch)
                        SpecRow("Aplikasi Terpasang", "$installedAppCount aplikasi")
                        SpecRow(
                            "Launcher Bawaan",
                            if (systemStatus.isDefaultLauncher) "Windows Mobile (Aktif)" else systemStatus.currentLauncherName
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onSetDefaultLauncher,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = tokens.accent,
                            contentColor = tokens.onAccent
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Home, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (systemStatus.isDefaultLauncher) "Kelola Home" else "Jadikan Default")
                    }
                    OutlinedButton(
                        onClick = onOpenSystemSettings,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Setelan Sistem")
                    }
                }
            }
        }
    }
}

@Composable
private fun SpecRow(label: String, value: String) {
    val tokens = LocalFluentTokens.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, style = MaterialTheme.typography.bodySmall, color = tokens.inkSecondary)
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            color = tokens.inkPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun PersonalizationWindow(
    settings: LauncherSettings,
    systemStatus: SystemStatus,
    customWallpaperBitmap: ImageBitmap?,
    onClose: () -> Unit,
    onSetTheme: (ThemePreference) -> Unit,
    onSetAccent: (AccentOption) -> Unit,
    onSetWallpaper: (WallpaperOption) -> Unit,
    onPickCustomWallpaper: () -> Unit,
    onApplySystemWallpaper: () -> Unit,
    onSetTaskbarAlignment: (TaskbarAlignment) -> Unit,
    onSetIconSize: (IconSizePreference) -> Unit,
    onSetShowSearch: (Boolean) -> Unit,
    onSetShowSystemIcons: (Boolean) -> Unit,
    onSetGlassOpacity: (Int) -> Unit,
    onSetDefaultLauncher: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalFluentTokens.current
    FluentGlassSurface(
        modifier = modifier
            .fluentWindowSize(portraitMaxWidth = 560.dp, portraitMaxHeight = 640.dp)
            .testTag("personalization_window"),
        cornerRadius = 20.dp,
        shadowElevation = 22.dp,
        isWindowSurface = true
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            FluentWindowChrome(
                title = "Personalisasi",
                icon = Icons.Rounded.Brush,
                onClose = onClose,
                accentStart = Color(0xFF8B5CF6),
                accentEnd = Color(0xFF4F46E5)
            )
            HorizontalDivider(color = tokens.cardBorder)

            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Default launcher connection card
                FluentSectionCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Integrasi Launcher Bawaan",
                                style = MaterialTheme.typography.titleSmall,
                                color = tokens.inkPrimary
                            )
                            Text(
                                text = if (systemStatus.isDefaultLauncher) {
                                    "Windows Mobile sudah terhubung ke tombol Beranda"
                                } else {
                                    "Saat ini: ${systemStatus.currentLauncherName}"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (systemStatus.isDefaultLauncher) FluentSuccess else tokens.inkSecondary
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Button(
                            onClick = onSetDefaultLauncher,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = tokens.accent,
                                contentColor = tokens.onAccent
                            )
                        ) {
                            Text(if (systemStatus.isDefaultLauncher) "Atur" else "Aktifkan")
                        }
                    }
                }

                // Wallpaper Gallery
                FluentSectionCard {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = "Wallpaper Desktop",
                            style = MaterialTheme.typography.titleSmall,
                            color = tokens.inkPrimary
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            WallpaperThumb(
                                label = "Bloom Cerah",
                                resId = R.drawable.img_bloom_blue,
                                selected = settings.wallpaperOption == WallpaperOption.BLOOM_BLUE,
                                onClick = { onSetWallpaper(WallpaperOption.BLOOM_BLUE) }
                            )
                            WallpaperThumb(
                                label = "Bloom Gelap",
                                resId = R.drawable.img_bloom_dark,
                                selected = settings.wallpaperOption == WallpaperOption.BLOOM_DARK,
                                onClick = { onSetWallpaper(WallpaperOption.BLOOM_DARK) }
                            )
                            WallpaperThumb(
                                label = "Senja Kaca",
                                resId = R.drawable.img_bloom_sunset,
                                selected = settings.wallpaperOption == WallpaperOption.BLOOM_SUNSET,
                                onClick = { onSetWallpaper(WallpaperOption.BLOOM_SUNSET) }
                            )
                            WallpaperThumb(
                                label = "Aurora Teal",
                                resId = R.drawable.img_bloom_aurora,
                                selected = settings.wallpaperOption == WallpaperOption.BLOOM_AURORA,
                                onClick = { onSetWallpaper(WallpaperOption.BLOOM_AURORA) }
                            )
                            if (customWallpaperBitmap != null) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.clickable { onSetWallpaper(WallpaperOption.CUSTOM) }
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(width = 72.dp, height = 104.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                    ) {
                                        Image(
                                            bitmap = customWallpaperBitmap,
                                            contentDescription = "Wallpaper kustom",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.matchParentSize()
                                        )
                                        if (settings.wallpaperOption == WallpaperOption.CUSTOM) {
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .padding(6.dp)
                                                    .size(20.dp)
                                                    .clip(CircleShape)
                                                    .background(tokens.accent),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    Icons.Rounded.Check,
                                                    contentDescription = null,
                                                    tint = tokens.onAccent,
                                                    modifier = Modifier.size(13.dp)
                                                )
                                            }
                                        }
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = "Galeri",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = tokens.inkPrimary
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = onPickCustomWallpaper,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("pick_custom_wallpaper_button")
                            ) {
                                Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(17.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Foto Galeri", maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = onApplySystemWallpaper,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Outlined.Wallpaper, contentDescription = null, modifier = Modifier.size(17.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Set Sistem", maxLines = 1)
                            }
                        }
                    }
                }

                // Theme & Accent
                FluentSectionCard {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Tema & Warna Aksen",
                            style = MaterialTheme.typography.titleSmall,
                            color = tokens.inkPrimary
                        )
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            ThemePreference.entries.forEachIndexed { idx, mode ->
                                SegmentedButton(
                                    selected = settings.themePreference == mode,
                                    onClick = { onSetTheme(mode) },
                                    shape = SegmentedButtonDefaults.itemShape(
                                        index = idx,
                                        count = ThemePreference.entries.size
                                    )
                                ) {
                                    Text(mode.label, maxLines = 1)
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            AccentOption.entries.forEach { option ->
                                val swatchColor = Color(if (tokens.isDark) option.darkHex else option.lightHex)
                                val selected = settings.accentOption == option
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .clickable { onSetAccent(option) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(if (selected) 36.dp else 30.dp)
                                            .clip(CircleShape)
                                            .background(swatchColor),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (selected) {
                                            Icon(
                                                Icons.Rounded.Check,
                                                contentDescription = option.label,
                                                tint = if (tokens.isDark) Color(0xFF071A26) else Color.White,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Transparansi Kaca Mica",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = tokens.inkPrimary
                                )
                                Text(
                                    text = "${settings.glassOpacityPercent}%",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tokens.accent
                                )
                            }
                            Slider(
                                value = settings.glassOpacityPercent.toFloat(),
                                onValueChange = { onSetGlassOpacity(it.toInt()) },
                                valueRange = 55f..96f,
                                colors = SliderDefaults.colors(
                                    thumbColor = tokens.accent,
                                    activeTrackColor = tokens.accent
                                )
                            )
                        }
                    }
                }

                // Taskbar & Desktop layout controls
                FluentSectionCard {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Taskbar & Ikon Desktop",
                            style = MaterialTheme.typography.titleSmall,
                            color = tokens.inkPrimary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Posisi Taskbar", style = MaterialTheme.typography.bodyMedium, color = tokens.inkPrimary)
                            SingleChoiceSegmentedButtonRow {
                                TaskbarAlignment.entries.forEachIndexed { idx, align ->
                                    SegmentedButton(
                                        selected = settings.taskbarAlignment == align,
                                        onClick = { onSetTaskbarAlignment(align) },
                                        shape = SegmentedButtonDefaults.itemShape(idx, TaskbarAlignment.entries.size)
                                    ) {
                                        Text(align.label)
                                    }
                                }
                            }
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Ukuran Ikon Desktop", style = MaterialTheme.typography.bodyMedium, color = tokens.inkPrimary)
                            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                IconSizePreference.entries.forEachIndexed { idx, sz ->
                                    SegmentedButton(
                                        selected = settings.iconSize == sz,
                                        onClick = { onSetIconSize(sz) },
                                        shape = SegmentedButtonDefaults.itemShape(idx, IconSizePreference.entries.size)
                                    ) {
                                        Text(sz.label)
                                    }
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Tombol Pencarian di Taskbar", style = MaterialTheme.typography.bodyMedium, color = tokens.inkPrimary)
                            Switch(checked = settings.showTaskbarSearch, onCheckedChange = onSetShowSearch)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Tampilkan Ikon Sistem Desktop", style = MaterialTheme.typography.bodyMedium, color = tokens.inkPrimary)
                            Switch(checked = settings.showDesktopSystemIcons, onCheckedChange = onSetShowSystemIcons)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WallpaperThumb(
    label: String,
    resId: Int,
    selected: Boolean,
    onClick: () -> Unit
) {
    val tokens = LocalFluentTokens.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.clickable { onClick() }
    ) {
        Surface(
            modifier = Modifier.size(width = 72.dp, height = 104.dp),
            shape = RoundedCornerShape(12.dp),
            border = if (selected) BorderStroke(2.dp, tokens.accent) else BorderStroke(1.dp, tokens.cardBorder)
        ) {
            Box {
                Image(
                    painter = painterResource(id = resId),
                    contentDescription = label,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize()
                )
                if (selected) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(tokens.accent),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.Check,
                            contentDescription = null,
                            tint = tokens.onAccent,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = tokens.inkPrimary,
            maxLines = 1
        )
    }
}

@Composable
fun AppManagerWindow(
    allApps: List<InstalledApp>,
    hiddenPackages: Set<String>,
    onClose: () -> Unit,
    onUnhideApp: (String) -> Unit,
    onOpenAppInfo: (String) -> Unit,
    onUninstallApp: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalFluentTokens.current
    val hiddenApps = allApps.filter { it.packageName in hiddenPackages }
    val userApps = allApps.filter { !it.isSystemApp }

    FluentGlassSurface(
        modifier = modifier
            .fluentWindowSize(portraitMaxWidth = 520.dp, portraitMaxHeight = 580.dp)
            .testTag("app_manager_window"),
        cornerRadius = 20.dp,
        shadowElevation = 22.dp,
        isWindowSurface = true
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            FluentWindowChrome(
                title = "Sampah & Kelola Aplikasi",
                icon = Icons.Rounded.DeleteSweep,
                onClose = onClose,
                accentStart = Color(0xFF94A3B8),
                accentEnd = Color(0xFF475569)
            )
            HorizontalDivider(color = tokens.cardBorder)

            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                FluentSectionCard {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = "Aplikasi Tersembunyi (${hiddenApps.size})",
                            style = MaterialTheme.typography.titleSmall,
                            color = tokens.inkPrimary
                        )
                        Spacer(Modifier.height(6.dp))
                        if (hiddenApps.isEmpty()) {
                            Text(
                                text = "Keranjang kosong. Tahan ikon aplikasi lalu pilih Sembunyikan untuk memindahkannya ke sini.",
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.inkSecondary
                            )
                        } else {
                            hiddenApps.forEach { app ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    AppIconImage(app = app, size = 34.dp)
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        text = app.label,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = tokens.inkPrimary,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(onClick = { onUnhideApp(app.packageName) }) {
                                        Icon(
                                            Icons.Outlined.RestoreFromTrash,
                                            contentDescription = "Pulihkan aplikasi",
                                            tint = tokens.accent
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                FluentSectionCard {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = "Aplikasi Terpasang (${userApps.size})",
                            style = MaterialTheme.typography.titleSmall,
                            color = tokens.inkPrimary
                        )
                        Spacer(Modifier.height(6.dp))
                        if (userApps.isEmpty()) {
                            Text(
                                text = "Tidak ada aplikasi pengguna tambahan yang terdeteksi.",
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.inkSecondary
                            )
                        } else {
                            userApps.take(20).forEach { app ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    AppIconImage(app = app, size = 34.dp)
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = app.label,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = tokens.inkPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "v${app.versionName} • UID ${app.uid} • SDK ${app.targetSdkVersion}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = tokens.inkSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (app.sourceDir.isNotEmpty()) {
                                            Text(
                                                text = app.sourceDir,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = tokens.inkSecondary.copy(alpha = 0.72f),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    IconButton(onClick = { onOpenAppInfo(app.packageName) }) {
                                        Icon(
                                            Icons.Outlined.Info,
                                            contentDescription = "Info aplikasi",
                                            tint = tokens.inkSecondary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    IconButton(onClick = { onUninstallApp(app.packageName) }) {
                                        Icon(
                                            Icons.Outlined.DeleteOutline,
                                            contentDescription = "Copot pemasangan",
                                            tint = FluentDanger,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
