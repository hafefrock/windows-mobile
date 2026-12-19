package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.outlined.Brightness6
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.AirplanemodeActive
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Screenshot
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.LauncherSettings
import com.example.data.SystemIntegrationHelper
import com.example.data.SystemStatus
import com.example.data.ThemePreference
import com.example.ui.components.FluentGlassSurface
import com.example.ui.components.FluentSectionCard
import com.example.ui.theme.LocalFluentTokens
import java.text.DateFormatSymbols
import java.util.Calendar
import java.util.Locale

@Composable
fun QuickSettingsFlyout(
    systemStatus: SystemStatus,
    settings: LauncherSettings,
    onVolumeChange: (Int) -> Unit,
    onBrightnessChange: (Int) -> Unit,
    onToggleMute: () -> Unit,
    onOpenInternet: () -> Unit,
    onOpenBluetooth: () -> Unit,
    onOpenAirplane: () -> Unit,
    onOpenLocation: () -> Unit,
    onOpenDisplay: () -> Unit,
    onOpenBatterySaver: () -> Unit,
    onOpenSystemSettings: () -> Unit,
    onOpenPermissionsHub: () -> Unit,
    onOpenVolumePanel: () -> Unit,
    onToggleTheme: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalFluentTokens.current
    val isDarkActive = tokens.isDark

    FluentGlassSurface(
        modifier = modifier
            .widthIn(max = 370.dp)
            .fillMaxWidth()
            .testTag("quick_settings_flyout"),
        cornerRadius = 20.dp
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.quick_settings_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = tokens.inkPrimary
                )
                Text(
                    text = systemStatus.networkLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.inkSecondary
                )
            }
            Spacer(Modifier.height(12.dp))

            // 3x2 Real Quick Action Tiles
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                QuickTile(
                    icon = when {
                        systemStatus.isWifiConnected -> Icons.Rounded.Wifi
                        systemStatus.isCellularConnected -> Icons.Rounded.SignalCellularAlt
                        else -> Icons.Rounded.WifiOff
                    },
                    label = if (systemStatus.isWifiConnected) "Wi-Fi" else if (systemStatus.isCellularConnected) "Seluler" else "Jaringan",
                    active = !systemStatus.isOffline,
                    onClick = onOpenInternet,
                    modifier = Modifier.weight(1f)
                )
                QuickTile(
                    icon = Icons.Rounded.Bluetooth,
                    label = "Bluetooth",
                    active = false,
                    onClick = onOpenBluetooth,
                    modifier = Modifier.weight(1f)
                )
                QuickTile(
                    icon = Icons.Rounded.AirplanemodeActive,
                    label = "Pesawat",
                    active = false,
                    onClick = onOpenAirplane,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                QuickTile(
                    icon = if (isDarkActive) Icons.Rounded.DarkMode else Icons.Rounded.LightMode,
                    label = when (settings.themePreference) {
                        ThemePreference.DARK -> "Mode Gelap"
                        ThemePreference.LIGHT -> "Mode Terang"
                        ThemePreference.SYSTEM -> "Otomatis"
                    },
                    active = isDarkActive,
                    onClick = onToggleTheme,
                    modifier = Modifier.weight(1f)
                )
                QuickTile(
                    icon = Icons.Rounded.BatterySaver,
                    label = "Hemat Daya",
                    active = false,
                    onClick = onOpenBatterySaver,
                    modifier = Modifier.weight(1f)
                )
                QuickTile(
                    icon = Icons.Rounded.LocationOn,
                    label = "Lokasi",
                    active = false,
                    onClick = onOpenLocation,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(Modifier.height(16.dp))

            // Real Media Volume Slider
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onToggleMute) {
                    Icon(
                        imageVector = if (systemStatus.isMuted || systemStatus.mediaVolume == 0) {
                            Icons.AutoMirrored.Rounded.VolumeOff
                        } else {
                            Icons.AutoMirrored.Rounded.VolumeUp
                        },
                        contentDescription = stringResource(R.string.volume_label),
                        tint = tokens.inkPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Slider(
                    value = systemStatus.mediaVolume.toFloat(),
                    onValueChange = { onVolumeChange(it.toInt()) },
                    valueRange = 0f..systemStatus.maxMediaVolume.coerceAtLeast(1).toFloat(),
                    colors = SliderDefaults.colors(
                        thumbColor = tokens.accent,
                        activeTrackColor = tokens.accent,
                        inactiveTrackColor = tokens.cardBorder
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("quick_volume_slider")
                )
                TextButton(onClick = onOpenVolumePanel) {
                    Text(
                        text = "${((systemStatus.mediaVolume * 100f) / systemStatus.maxMediaVolume.coerceAtLeast(1)).toInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.inkSecondary
                    )
                }
            }

            // Real System Screen Brightness Slider (or tap to grant WRITE_SETTINGS)
            if (systemStatus.canWriteSettings) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onOpenDisplay) {
                        Icon(
                            imageVector = Icons.Outlined.Brightness6,
                            contentDescription = stringResource(R.string.brightness_label),
                            tint = tokens.inkPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Slider(
                        value = systemStatus.screenBrightness.toFloat(),
                        onValueChange = { onBrightnessChange(it.toInt()) },
                        valueRange = 1f..255f,
                        colors = SliderDefaults.colors(
                            thumbColor = tokens.accent,
                            activeTrackColor = tokens.accent,
                            inactiveTrackColor = tokens.cardBorder
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("quick_brightness_slider")
                    )
                    TextButton(onClick = onOpenDisplay) {
                        Text(
                            text = "${((systemStatus.screenBrightness * 100f) / 255f).toInt()}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.inkSecondary
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onOpenPermissionsHub() }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Outlined.Brightness6,
                            contentDescription = null,
                            tint = tokens.inkPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(
                                text = stringResource(R.string.brightness_label),
                                style = MaterialTheme.typography.bodyMedium,
                                color = tokens.inkPrimary
                            )
                            Text(
                                text = "Ketuk untuk aktifkan kontrol penuh izin sistem",
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.inkSecondary
                            )
                        }
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = tokens.inkSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Spacer(Modifier.height(6.dp))
            HorizontalDivider(color = tokens.cardBorder)
            Spacer(Modifier.height(4.dp))

            // Footer: Battery status + Settings icon
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onOpenBatterySaver() }
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BatteryChargingFull,
                        contentDescription = null,
                        tint = if (systemStatus.isCharging) Color(0xFF34D399) else tokens.inkPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "${systemStatus.batteryLevel}% • ${if (systemStatus.isCharging) "Mengisi" else systemStatus.batteryHealthLabel}",
                        style = MaterialTheme.typography.labelMedium,
                        color = tokens.inkPrimary
                    )
                }

                IconButton(onClick = onOpenSystemSettings) {
                    Icon(
                        imageVector = Icons.Outlined.Settings,
                        contentDescription = "Buka pengaturan sistem",
                        tint = tokens.inkPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickTile(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalFluentTokens.current
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clip(RoundedCornerShape(10.dp))
                .clickable { onClick() },
            shape = RoundedCornerShape(10.dp),
            color = if (active) tokens.accent else tokens.subtleFill,
            border = BorderStroke(1.dp, if (active) tokens.accent else tokens.cardBorder)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = if (active) tokens.onAccent else tokens.inkPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = tokens.inkPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
fun CalendarFlyout(
    fullDateLabel: String,
    onOpenNotificationPanel: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalFluentTokens.current
    var monthOffset by remember { mutableIntStateOf(0) }
    val today = remember { Calendar.getInstance() }
    val displayCal = remember(monthOffset) {
        Calendar.getInstance().apply {
            set(Calendar.DAY_OF_MONTH, 1)
            add(Calendar.MONTH, monthOffset)
        }
    }
    val monthNames = remember { DateFormatSymbols(Locale.forLanguageTag("id-ID")).months }
    val monthTitle = "${monthNames[displayCal.get(Calendar.MONTH)]} ${displayCal.get(Calendar.YEAR)}"
    val daysInMonth = displayCal.getActualMaximum(Calendar.DAY_OF_MONTH)
    val startDayOffset = (displayCal.get(Calendar.DAY_OF_WEEK) + 5) % 7 // Monday = 0
    val isCurrentMonth = displayCal.get(Calendar.YEAR) == today.get(Calendar.YEAR) &&
        displayCal.get(Calendar.MONTH) == today.get(Calendar.MONTH)
    val todayDay = today.get(Calendar.DAY_OF_MONTH)
    val dayHeaders = listOf("Sn", "Sl", "Rb", "Km", "Jm", "Sb", "Mg")

    FluentGlassSurface(
        modifier = modifier
            .widthIn(max = 360.dp)
            .fillMaxWidth()
            .testTag("calendar_flyout"),
        cornerRadius = 20.dp
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            // Notifications header card
            FluentSectionCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenNotificationPanel() }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(
                            imageVector = Icons.Outlined.Notifications,
                            contentDescription = null,
                            tint = tokens.accent,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                text = stringResource(R.string.notifications_title),
                                style = MaterialTheme.typography.titleSmall,
                                color = tokens.inkPrimary
                            )
                            Text(
                                text = "Ketuk untuk tarik panel notifikasi Android",
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.inkSecondary
                            )
                        }
                    }
                    IconButton(onClick = onOpenNotificationSettings) {
                        Icon(
                            imageVector = Icons.Outlined.Settings,
                            contentDescription = "Setelan notifikasi",
                            tint = tokens.inkSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            Text(
                text = fullDateLabel,
                style = MaterialTheme.typography.titleMedium,
                color = tokens.inkPrimary,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
            Spacer(Modifier.height(8.dp))

            // Month navigation
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = monthTitle,
                    style = MaterialTheme.typography.titleSmall,
                    color = tokens.inkPrimary,
                    modifier = Modifier.padding(start = 4.dp)
                )
                Row {
                    IconButton(onClick = { monthOffset -= 1 }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                            contentDescription = "Bulan sebelumnya",
                            tint = tokens.inkPrimary
                        )
                    }
                    IconButton(onClick = { monthOffset += 1 }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = "Bulan berikutnya",
                            tint = tokens.inkPrimary
                        )
                    }
                }
            }

            // Day labels
            Row(modifier = Modifier.fillMaxWidth()) {
                dayHeaders.forEach { header ->
                    Text(
                        text = header,
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = tokens.inkSecondary
                    )
                }
            }
            Spacer(Modifier.height(6.dp))

            val totalCells = startDayOffset + daysInMonth
            val rows = (totalCells + 6) / 7
            for (r in 0 until rows) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp)
                ) {
                    for (c in 0 until 7) {
                        val idx = r * 7 + c
                        val day = idx - startDayOffset + 1
                        val inMonth = day in 1..daysInMonth
                        val isToday = inMonth && isCurrentMonth && day == todayDay
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(34.dp)
                                .clip(CircleShape)
                                .background(if (isToday) tokens.accent else Color.Transparent),
                            contentAlignment = Alignment.Center
                        ) {
                            if (inMonth) {
                                Text(
                                    text = day.toString(),
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal
                                    ),
                                    color = if (isToday) tokens.onAccent else tokens.inkPrimary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun WidgetsFlyout(
    timeText: String,
    dateText: String,
    systemStatus: SystemStatus,
    onOpenThisPc: () -> Unit,
    onOpenDialer: () -> Unit,
    onOpenFiles: () -> Unit,
    onOpenStore: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalFluentTokens.current
    FluentGlassSurface(
        modifier = modifier
            .widthIn(max = 380.dp)
            .fillMaxWidth()
            .testTag("widgets_flyout"),
        cornerRadius = 20.dp
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Widget Desktop",
                    style = MaterialTheme.typography.titleMedium,
                    color = tokens.inkPrimary
                )
                Text(
                    text = timeText,
                    style = MaterialTheme.typography.labelMedium,
                    color = tokens.accent
                )
            }

            FluentSectionCard {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = dateText,
                        style = MaterialTheme.typography.titleSmall,
                        color = tokens.inkPrimary
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "${systemStatus.networkLabel} • Baterai ${systemStatus.batteryLevel}% (${systemStatus.batteryTempC}°C)",
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.inkSecondary
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FluentSectionCard(modifier = Modifier.weight(1f)) {
                    Column(
                        modifier = Modifier
                            .clickable { onOpenThisPc() }
                            .padding(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Rounded.Storage,
                                contentDescription = null,
                                tint = tokens.accent,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "Penyimpanan",
                                style = MaterialTheme.typography.labelMedium,
                                color = tokens.inkPrimary
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = { systemStatus.storageInfo.usedFraction },
                            color = tokens.accent,
                            trackColor = tokens.cardBorder,
                            strokeCap = StrokeCap.Round,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "${SystemIntegrationHelper.formatBytes(systemStatus.storageInfo.availableBytes)} tersedia",
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.inkSecondary
                        )
                    }
                }

                FluentSectionCard(modifier = Modifier.weight(1f)) {
                    Column(
                        modifier = Modifier
                            .clickable { onOpenThisPc() }
                            .padding(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Rounded.Memory,
                                contentDescription = null,
                                tint = tokens.accent,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "Memori RAM",
                                style = MaterialTheme.typography.labelMedium,
                                color = tokens.inkPrimary
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = { systemStatus.memoryInfo.usedFraction },
                            color = Color(0xFF34D399),
                            trackColor = tokens.cardBorder,
                            strokeCap = StrokeCap.Round,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "${SystemIntegrationHelper.formatBytes(systemStatus.memoryInfo.availableBytes)} bebas",
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.inkSecondary
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                QuickTile(Icons.Rounded.Call, "Telepon", false, onOpenDialer, Modifier.weight(1f))
                QuickTile(Icons.Rounded.Folder, "File", false, onOpenFiles, Modifier.weight(1f))
                QuickTile(Icons.Rounded.Storefront, "Toko App", false, onOpenStore, Modifier.weight(1f))
                QuickTile(Icons.Outlined.Settings, "Setelan", false, onOpenSettings, Modifier.weight(1f))
            }
        }
    }
}

@Composable
fun PowerMenuFlyout(
    isDefaultLauncher: Boolean,
    isAccessibilityEnabled: Boolean,
    onLockScreen: () -> Unit,
    onTakeScreenshot: () -> Unit,
    onOpenRecents: () -> Unit,
    onOpenPowerDialog: () -> Unit,
    onSetDefaultLauncher: () -> Unit,
    onOpenPermissionsHub: () -> Unit,
    onOpenNotificationPanel: () -> Unit,
    onOpenSystemSettings: () -> Unit,
    onRefreshApps: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalFluentTokens.current
    FluentGlassSurface(
        modifier = modifier
            .widthIn(max = 290.dp)
            .fillMaxWidth()
            .testTag("power_menu_flyout"),
        cornerRadius = 16.dp
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            MenuActionRow(
                icon = Icons.Rounded.Lock,
                label = if (isAccessibilityEnabled) "Kunci layar" else "Kunci layar (Aktifkan Aksesibilitas)",
                onClick = onLockScreen
            )
            MenuActionRow(
                icon = Icons.Rounded.Screenshot,
                label = "Tangkapan layar",
                onClick = onTakeScreenshot
            )
            MenuActionRow(
                icon = Icons.Rounded.ViewCarousel,
                label = "Aplikasi terbaru (Recents)",
                onClick = onOpenRecents
            )
            MenuActionRow(
                icon = Icons.Rounded.PowerSettingsNew,
                label = "Dialog daya sistem",
                onClick = onOpenPowerDialog
            )
            HorizontalDivider(color = tokens.cardBorder, modifier = Modifier.padding(vertical = 4.dp))
            MenuActionRow(
                icon = Icons.Rounded.Home,
                label = if (isDefaultLauncher) "Atur Launcher Bawaan" else "Jadikan Launcher Bawaan",
                onClick = onSetDefaultLauncher
            )
            MenuActionRow(
                icon = Icons.Outlined.Settings,
                label = "Pusat Izin Sistem",
                onClick = onOpenPermissionsHub
            )
            MenuActionRow(
                icon = Icons.Outlined.Notifications,
                label = stringResource(R.string.open_notification_panel),
                onClick = onOpenNotificationPanel
            )
            MenuActionRow(
                icon = Icons.Outlined.Refresh,
                label = "Segarkan daftar aplikasi",
                onClick = onRefreshApps
            )
            HorizontalDivider(color = tokens.cardBorder, modifier = Modifier.padding(vertical = 4.dp))
            MenuActionRow(
                icon = Icons.Outlined.Settings,
                label = "Pengaturan sistem Android",
                onClick = onOpenSystemSettings
            )
        }
    }
}

@Composable
fun DesktopContextFlyout(
    isDefaultLauncher: Boolean,
    onOpenPersonalization: () -> Unit,
    onPickWallpaper: () -> Unit,
    onOpenThisPc: () -> Unit,
    onRefreshApps: () -> Unit,
    onOpenSystemSettings: () -> Unit,
    onSetDefaultLauncher: () -> Unit,
    modifier: Modifier = Modifier,
    isDesktopLandscape: Boolean = false,
    onOpenTerminal: () -> Unit = {},
    onOpenFiles: () -> Unit = {},
    onShowDesktop: () -> Unit = {}
) {
    val tokens = LocalFluentTokens.current
    FluentGlassSurface(
        modifier = modifier
            .widthIn(max = 280.dp)
            .fillMaxWidth()
            .testTag("desktop_context_flyout"),
        cornerRadius = 16.dp
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(8.dp)
        ) {
            MenuActionRow(Icons.Rounded.Brush, "Personalisasi", onOpenPersonalization)
            MenuActionRow(Icons.Rounded.Wallpaper, "Ganti wallpaper", onPickWallpaper)
            MenuActionRow(Icons.Rounded.Computer, "PC Ini (Info perangkat)", onOpenThisPc)
            if (isDesktopLandscape) {
                MenuActionRow(Icons.Rounded.Folder, "Buka File Explorer", onOpenFiles)
                MenuActionRow(Icons.Outlined.Settings, "Buka Terminal Linux", onOpenTerminal)
                MenuActionRow(Icons.Rounded.ViewCarousel, "Minimalkan / Pulihkan semua jendela", onShowDesktop)
            }
            MenuActionRow(Icons.Outlined.Refresh, "Segarkan desktop", onRefreshApps)
            HorizontalDivider(color = tokens.cardBorder, modifier = Modifier.padding(vertical = 4.dp))
            MenuActionRow(
                Icons.Rounded.Home,
                if (isDefaultLauncher) "Launcher bawaan aktif" else "Jadikan launcher bawaan",
                onSetDefaultLauncher
            )
            MenuActionRow(Icons.Outlined.Settings, "Pengaturan Android", onOpenSystemSettings)
        }
    }
}

@Composable
private fun MenuActionRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    val tokens = LocalFluentTokens.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable { onClick() }
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tokens.inkPrimary,
            modifier = Modifier.size(19.dp)
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = tokens.inkPrimary
        )
    }
}
