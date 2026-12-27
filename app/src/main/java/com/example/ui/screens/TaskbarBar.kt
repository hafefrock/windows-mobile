package com.example.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatteryFull
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material.icons.rounded.DesktopWindows
import com.example.data.ActiveFlyout
import com.example.data.ActiveWindow
import com.example.data.DesktopWindowState
import com.example.data.InstalledApp
import com.example.data.LauncherSettings
import com.example.data.SystemStatus
import com.example.data.TaskbarAlignment
import com.example.ui.components.AppContextMenu
import com.example.ui.components.AppIconImage
import com.example.ui.components.FluentStartLogo
import com.example.ui.components.FluentSystemDesktopIcon
import com.example.ui.theme.LocalFluentTokens

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TaskbarBar(
    timeText: String,
    shortDateText: String,
    systemStatus: SystemStatus,
    settings: LauncherSettings,
    pinnedTaskbarApps: List<InstalledApp>,
    activeFlyout: ActiveFlyout,
    onStartClick: () -> Unit,
    onSearchClick: () -> Unit,
    onWidgetsClick: () -> Unit,
    onQuickSettingsClick: () -> Unit,
    onCalendarClick: () -> Unit,
    onLaunchApp: (InstalledApp) -> Unit,
    onTogglePinTaskbar: (String) -> Unit,
    onTogglePinStart: (String) -> Unit,
    onTogglePinDesktop: (String) -> Unit,
    onOpenAppInfo: (String) -> Unit,
    onHideApp: (String) -> Unit,
    onUninstallApp: (String) -> Unit,
    modifier: Modifier = Modifier,
    isDesktopLandscape: Boolean = false,
    openWindows: List<DesktopWindowState> = emptyList(),
    focusedWindow: ActiveWindow = ActiveWindow.NONE,
    onFocusOrToggleWindow: (ActiveWindow) -> Unit = {},
    onShowDesktopClick: () -> Unit = {}
) {
    val tokens = LocalFluentTokens.current
    val startActive = activeFlyout == ActiveFlyout.START
    val searchActive = activeFlyout == ActiveFlyout.SEARCH
    val widgetsActive = activeFlyout == ActiveFlyout.WIDGETS
    val quickActive = activeFlyout == ActiveFlyout.QUICK_SETTINGS
    val calendarActive = activeFlyout == ActiveFlyout.CALENDAR

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)),
        color = tokens.taskbarBase,
        border = BorderStroke(1.dp, tokens.glassBorder)
    ) {
        if (isDesktopLandscape) {
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val barWidth = maxWidth
                val wideSearchBar = barWidth >= 820.dp && settings.showTaskbarSearch
                val maxPinnedVisible = when {
                    barWidth >= 1000.dp -> 8
                    barWidth >= 820.dp -> 6
                    barWidth >= 680.dp -> 5
                    else -> 4
                }
                val visibleOpenWindows = openWindows.take(5)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .padding(start = 4.dp, end = 0.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Left corner: Widgets + live battery/status badge (like Windows 11 Weather badge)
                    Row(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .height(48.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (widgetsActive) tokens.subtleFill else Color.Transparent)
                            .clickable { onWidgetsClick() }
                            .padding(horizontal = 10.dp)
                            .testTag("taskbar_widgets_button"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Dashboard,
                            contentDescription = stringResource(R.string.cd_widgets_button),
                            tint = if (widgetsActive) tokens.accent else Color(0xFF38BDF8),
                            modifier = Modifier.size(18.dp)
                        )
                        if (barWidth >= 700.dp) {
                            Column(verticalArrangement = Arrangement.Center) {
                                Text(
                                    text = "${systemStatus.batteryLevel}%",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 10.5.sp
                                    ),
                                    color = tokens.inkPrimary,
                                    maxLines = 1
                                )
                                Text(
                                    text = if (systemStatus.isCharging) "Mengisi" else "${systemStatus.batteryTempC.toInt()}°C",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                    color = tokens.inkSecondary,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    // Center / Left dock: Start + Search pill + Pinned Apps + Open Windows
                    Row(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = if (settings.taskbarAlignment == TaskbarAlignment.CENTER) {
                            Arrangement.Center
                        } else {
                            Arrangement.Start
                        },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Start button
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (startActive) tokens.subtleFill else Color.Transparent)
                                .clickable { onStartClick() }
                                .testTag("taskbar_start_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            FluentStartLogo(
                                isActive = startActive,
                                modifier = Modifier.size(22.dp)
                            )
                            if (startActive) {
                                ActiveDotIndicator(
                                    color = tokens.accent,
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .padding(bottom = 3.dp)
                                )
                            }
                        }

                        // Windows 11 pill Search Box
                        if (settings.showTaskbarSearch) {
                            if (wideSearchBar) {
                                Surface(
                                    modifier = Modifier
                                        .padding(horizontal = 4.dp)
                                        .width(168.dp)
                                        .height(34.dp)
                                        .clip(RoundedCornerShape(17.dp))
                                        .clickable { onSearchClick() }
                                        .testTag("taskbar_search_button"),
                                    shape = RoundedCornerShape(17.dp),
                                    color = if (searchActive) tokens.accent.copy(alpha = 0.2f) else tokens.subtleFill,
                                    border = BorderStroke(
                                        1.dp,
                                        if (searchActive) tokens.accent else tokens.cardBorder
                                    )
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Search,
                                            contentDescription = stringResource(R.string.cd_search_button),
                                            tint = if (searchActive) tokens.accent else tokens.inkSecondary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = "Cari",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = tokens.inkSecondary,
                                            maxLines = 1
                                        )
                                    }
                                }
                            } else {
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (searchActive) tokens.subtleFill else Color.Transparent)
                                        .clickable { onSearchClick() }
                                        .testTag("taskbar_search_button"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Search,
                                        contentDescription = stringResource(R.string.cd_search_button),
                                        tint = if (searchActive) tokens.accent else tokens.inkPrimary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }

                        // Pinned Android apps
                        pinnedTaskbarApps.take(maxPinnedVisible).forEach { app ->
                            var menuOpen by remember(app.packageName) { mutableStateOf(false) }
                            Box(contentAlignment = Alignment.Center) {
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .combinedClickable(
                                            onClick = { onLaunchApp(app) },
                                            onLongClick = { menuOpen = true }
                                        )
                                        .testTag("taskbar_app_${app.packageName}"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    AppIconImage(app = app, size = 25.dp)
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomCenter)
                                            .padding(bottom = 3.dp)
                                            .width(6.dp)
                                            .height(2.5.dp)
                                            .clip(CircleShape)
                                            .background(tokens.inkSecondary.copy(alpha = 0.55f))
                                    )
                                }
                                AppContextMenu(
                                    expanded = menuOpen,
                                    app = app,
                                    isPinnedTaskbar = true,
                                    isPinnedStart = app.packageName in settings.pinnedStartPackages,
                                    isPinnedDesktop = app.packageName in settings.pinnedDesktopPackages,
                                    onDismiss = { menuOpen = false },
                                    onLaunch = { onLaunchApp(app) },
                                    onToggleTaskbar = { onTogglePinTaskbar(app.packageName) },
                                    onToggleStart = { onTogglePinStart(app.packageName) },
                                    onToggleDesktop = { onTogglePinDesktop(app.packageName) },
                                    onAppInfo = { onOpenAppInfo(app.packageName) },
                                    onHide = { onHideApp(app.packageName) },
                                    onUninstall = { onUninstallApp(app.packageName) }
                                )
                            }
                        }

                        LinuxTaskbarItems(onBeforeShow = {})

                        // Vertical separator + open desktop windows (true Windows 11 taskbar running indicators)
                        if (visibleOpenWindows.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .padding(horizontal = 4.dp)
                                    .width(1.dp)
                                    .height(22.dp)
                                    .background(tokens.cardBorder)
                            )
                            visibleOpenWindows.forEach { winState ->
                                val isFocused = !winState.isMinimized && winState.window == focusedWindow && activeFlyout == ActiveFlyout.NONE
                                val iconId = windowToFluentIconId(winState.window)
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (isFocused) tokens.subtleFill else Color.Transparent)
                                        .clickable { onFocusOrToggleWindow(winState.window) }
                                        .testTag("taskbar_win_${winState.window.name.lowercase()}"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    FluentSystemDesktopIcon(id = iconId, size = 24.dp)
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomCenter)
                                            .padding(bottom = 3.dp)
                                            .width(if (isFocused) 18.dp else 7.dp)
                                            .height(3.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (isFocused) tokens.accent
                                                else if (winState.isMinimized) tokens.inkSecondary.copy(alpha = 0.55f)
                                                else tokens.inkPrimary.copy(alpha = 0.7f)
                                            )
                                    )
                                }
                            }
                        }
                    }

                    // Right corner: System Tray + Clock/Date + Show Desktop sliver
                    val trayBg by animateColorAsState(
                        targetValue = if (quickActive) tokens.subtleFill else Color.Transparent,
                        label = "tray_bg_land"
                    )
                    Row(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .height(48.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(trayBg)
                            .clickable { onQuickSettingsClick() }
                            .padding(horizontal = 8.dp)
                            .testTag("taskbar_quick_settings_button"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = when {
                                systemStatus.isWifiConnected -> Icons.Rounded.Wifi
                                systemStatus.isCellularConnected -> Icons.Rounded.SignalCellularAlt
                                else -> Icons.Rounded.WifiOff
                            },
                            contentDescription = stringResource(R.string.cd_network_status),
                            tint = if (systemStatus.isOffline) tokens.inkSecondary else tokens.inkPrimary,
                            modifier = Modifier.size(15.dp)
                        )
                        Icon(
                            imageVector = if (systemStatus.isMuted || systemStatus.mediaVolume == 0) {
                                Icons.AutoMirrored.Rounded.VolumeOff
                            } else {
                                Icons.AutoMirrored.Rounded.VolumeUp
                            },
                            contentDescription = null,
                            tint = tokens.inkPrimary,
                            modifier = Modifier.size(15.dp)
                        )
                        Icon(
                            imageVector = if (systemStatus.isCharging) {
                                Icons.Rounded.BatteryChargingFull
                            } else {
                                Icons.Rounded.BatteryFull
                            },
                            contentDescription = stringResource(R.string.cd_battery_status),
                            tint = if (systemStatus.isCharging) Color(0xFF34D399) else tokens.inkPrimary,
                            modifier = Modifier.size(15.dp)
                        )
                    }

                    val clockBg by animateColorAsState(
                        targetValue = if (calendarActive) tokens.subtleFill else Color.Transparent,
                        label = "clock_bg_land"
                    )
                    Column(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .height(48.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(clockBg)
                            .clickable { onCalendarClick() }
                            .padding(horizontal = 8.dp)
                            .testTag("taskbar_clock_button"),
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = timeText,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.sp
                            ),
                            color = tokens.inkPrimary,
                            maxLines = 1
                        )
                        Text(
                            text = shortDateText,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                            color = tokens.inkSecondary,
                            maxLines = 1
                        )
                    }

                    // Show Desktop sliver (far right corner, authentic Windows 11 with 48dp touch area)
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(20.dp)
                            .background(tokens.cardBorder)
                    )
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .width(48.dp)
                            .fillMaxHeight()
                            .clickable { onShowDesktopClick() }
                            .testTag("taskbar_show_desktop_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DesktopWindows,
                            contentDescription = "Tampilkan Desktop",
                            tint = if (openWindows.any { !it.isMinimized }) tokens.accent else tokens.inkSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
            return@Surface
        }

        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val maxPinnedVisible = when {
                maxWidth >= 680.dp -> 5
                maxWidth >= 520.dp -> 4
                else -> 3
            }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (settings.taskbarAlignment == TaskbarAlignment.CENTER) {
                IconButton(
                    onClick = onWidgetsClick,
                    modifier = Modifier.testTag("taskbar_widgets_button")
                ) {
                    TaskbarHighlightPill(active = widgetsActive) {
                        Icon(
                            imageVector = Icons.Rounded.Dashboard,
                            contentDescription = stringResource(R.string.cd_widgets_button),
                            tint = if (widgetsActive) tokens.accent else tokens.inkPrimary,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }
            }

            // Center/Left main dock cluster
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = if (settings.taskbarAlignment == TaskbarAlignment.CENTER) {
                    Arrangement.Center
                } else {
                    Arrangement.Start
                },
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Start button
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (startActive) tokens.subtleFill else Color.Transparent)
                        .clickable { onStartClick() }
                        .testTag("taskbar_start_button"),
                    contentAlignment = Alignment.Center
                ) {
                    FluentStartLogo(
                        isActive = startActive,
                        modifier = Modifier.size(24.dp)
                    )
                    if (startActive) {
                        ActiveDotIndicator(
                            color = tokens.accent,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 4.dp)
                        )
                    }
                }

                if (settings.showTaskbarSearch) {
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (searchActive) tokens.subtleFill else Color.Transparent)
                            .clickable { onSearchClick() }
                            .testTag("taskbar_search_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Search,
                            contentDescription = stringResource(R.string.cd_search_button),
                            tint = if (searchActive) tokens.accent else tokens.inkPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                        if (searchActive) {
                            ActiveDotIndicator(
                                color = tokens.accent,
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(bottom = 4.dp)
                            )
                        }
                    }
                }

                pinnedTaskbarApps.take(maxPinnedVisible).forEach { app ->
                    var menuOpen by remember(app.packageName) { mutableStateOf(false) }
                    Box(contentAlignment = Alignment.Center) {
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .combinedClickable(
                                    onClick = { onLaunchApp(app) },
                                    onLongClick = { menuOpen = true }
                                )
                                .testTag("taskbar_app_${app.packageName}"),
                            contentAlignment = Alignment.Center
                        ) {
                            AppIconImage(app = app, size = 28.dp)
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(bottom = 4.dp)
                                    .width(8.dp)
                                    .height(3.dp)
                                    .clip(CircleShape)
                                    .background(tokens.inkSecondary.copy(alpha = 0.6f))
                            )
                        }
                        AppContextMenu(
                            expanded = menuOpen,
                            app = app,
                            isPinnedTaskbar = true,
                            isPinnedStart = app.packageName in settings.pinnedStartPackages,
                            isPinnedDesktop = app.packageName in settings.pinnedDesktopPackages,
                            onDismiss = { menuOpen = false },
                            onLaunch = { onLaunchApp(app) },
                            onToggleTaskbar = { onTogglePinTaskbar(app.packageName) },
                            onToggleStart = { onTogglePinStart(app.packageName) },
                            onToggleDesktop = { onTogglePinDesktop(app.packageName) },
                            onAppInfo = { onOpenAppInfo(app.packageName) },
                            onHide = { onHideApp(app.packageName) },
                            onUninstall = { onUninstallApp(app.packageName) }
                        )
                    }
                }

                // Jendela aplikasi Linux; jendela Windows Mobile yang terbuka diminimalkan dulu.
                LinuxTaskbarItems(onBeforeShow = {
                    if (focusedWindow != ActiveWindow.NONE) onShowDesktopClick()
                })
            }

            // System tray cluster: Network + Volume + Battery
            val trayBg by animateColorAsState(
                targetValue = if (quickActive) tokens.subtleFill else Color.Transparent,
                label = "tray_bg"
            )
            Row(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .height(48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(trayBg)
                    .clickable { onQuickSettingsClick() }
                    .padding(horizontal = 8.dp)
                    .testTag("taskbar_quick_settings_button"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = when {
                        systemStatus.isWifiConnected -> Icons.Rounded.Wifi
                        systemStatus.isCellularConnected -> Icons.Rounded.SignalCellularAlt
                        else -> Icons.Rounded.WifiOff
                    },
                    contentDescription = stringResource(R.string.cd_network_status),
                    tint = if (systemStatus.isOffline) tokens.inkSecondary else tokens.inkPrimary,
                    modifier = Modifier.size(16.dp)
                )
                Icon(
                    imageVector = if (systemStatus.isMuted || systemStatus.mediaVolume == 0) {
                        Icons.AutoMirrored.Rounded.VolumeOff
                    } else {
                        Icons.AutoMirrored.Rounded.VolumeUp
                    },
                    contentDescription = null,
                    tint = tokens.inkPrimary,
                    modifier = Modifier.size(16.dp)
                )
                Icon(
                    imageVector = if (systemStatus.isCharging) {
                        Icons.Rounded.BatteryChargingFull
                    } else {
                        Icons.Rounded.BatteryFull
                    },
                    contentDescription = stringResource(R.string.cd_battery_status),
                    tint = if (systemStatus.isCharging) Color(0xFF34D399) else tokens.inkPrimary,
                    modifier = Modifier.size(16.dp)
                )
            }

            Spacer(Modifier.width(2.dp))

            // Clock / Calendar tray
            val clockBg by animateColorAsState(
                targetValue = if (calendarActive) tokens.subtleFill else Color.Transparent,
                label = "clock_bg"
            )
            Column(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .height(48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(clockBg)
                    .clickable { onCalendarClick() }
                    .padding(horizontal = 8.dp)
                    .testTag("taskbar_clock_button"),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = timeText,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.5.sp
                    ),
                    color = tokens.inkPrimary,
                    maxLines = 1
                )
                Text(
                    text = shortDateText,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = tokens.inkSecondary,
                    maxLines = 1
                )
            }
        }
        }
    }
}

@Composable
private fun TaskbarHighlightPill(
    active: Boolean,
    content: @Composable () -> Unit
) {
    val tokens = LocalFluentTokens.current
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(if (active) tokens.subtleFill else Color.Transparent),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

@Composable
private fun ActiveDotIndicator(
    color: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .width(16.dp)
            .height(3.dp)
            .clip(CircleShape)
            .background(color)
    )
}

private fun windowToFluentIconId(window: ActiveWindow): String = when (window) {
    ActiveWindow.THIS_PC -> "this_pc"
    ActiveWindow.LINUX_MANAGER -> "ubuntu"
    ActiveWindow.TERMINAL -> "terminal"
    ActiveWindow.TASK_MANAGER -> "task_manager"
    ActiveWindow.FILE_EXPLORER -> "files"
    ActiveWindow.PERSONALIZATION -> "personalize"
    ActiveWindow.APP_MANAGER -> "trash"
    ActiveWindow.PERMISSIONS -> "settings"
    ActiveWindow.NONE -> "this_pc"
}
