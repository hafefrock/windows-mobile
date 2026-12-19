package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.DeveloperBoard
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.InstalledApp
import com.example.data.LauncherSettings
import com.example.data.SystemStatus
import com.example.ui.components.AppContextMenu
import com.example.ui.components.AppIconImage
import com.example.ui.components.FluentSystemDesktopIcon
import com.example.ui.components.SystemDesktopGlyph
import com.example.ui.components.WallpaperLabel
import com.example.ui.theme.LocalFluentTokens

private data class DesktopSystemEntry(
    val id: String,
    val labelRes: Int,
    val icon: ImageVector,
    val colorStart: Color,
    val colorEnd: Color,
    val onClick: () -> Unit
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DesktopWorkspace(
    timeText: String,
    dateText: String,
    systemStatus: SystemStatus,
    settings: LauncherSettings,
    desktopApps: List<InstalledApp>,
    onClockClick: () -> Unit,
    onSetDefaultLauncher: () -> Unit,
    onDismissDefaultBanner: () -> Unit,
    onOpenThisPc: () -> Unit,
    onOpenUbuntu: () -> Unit,
    onOpenTerminal: () -> Unit,
    onOpenTaskManager: () -> Unit,
    onOpenPersonalization: () -> Unit,
    onOpenSystemSettings: () -> Unit,
    onOpenFiles: () -> Unit,
    onOpenStore: () -> Unit,
    onOpenAppManager: () -> Unit,
    onLaunchApp: (InstalledApp) -> Unit,
    onTogglePinTaskbar: (String) -> Unit,
    onTogglePinStart: (String) -> Unit,
    onTogglePinDesktop: (String) -> Unit,
    onOpenAppInfo: (String) -> Unit,
    onHideApp: (String) -> Unit,
    onUninstallApp: (String) -> Unit,
    onDesktopLongPress: () -> Unit,
    onDesktopTap: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalFluentTokens.current
    val systemEntries = remember(
        onOpenThisPc,
        onOpenUbuntu,
        onOpenTerminal,
        onOpenTaskManager,
        onOpenSystemSettings,
        onOpenPersonalization,
        onOpenFiles,
        onOpenStore,
        onOpenAppManager
    ) {
        listOf(
            DesktopSystemEntry(
                id = "this_pc",
                labelRes = R.string.desktop_this_pc,
                icon = Icons.Rounded.Computer,
                colorStart = Color(0xFF33A3FF),
                colorEnd = Color(0xFF005FB8),
                onClick = onOpenThisPc
            ),
            DesktopSystemEntry(
                id = "ubuntu",
                labelRes = R.string.desktop_ubuntu,
                icon = Icons.Rounded.DeveloperBoard,
                colorStart = Color(0xFFE95420),
                colorEnd = Color(0xFF77216F),
                onClick = onOpenUbuntu
            ),
            DesktopSystemEntry(
                id = "terminal",
                labelRes = R.string.desktop_terminal,
                icon = Icons.Rounded.Terminal,
                colorStart = Color(0xFF1F2937),
                colorEnd = Color(0xFF0F172A),
                onClick = onOpenTerminal
            ),
            DesktopSystemEntry(
                id = "task_manager",
                labelRes = R.string.desktop_task_manager,
                icon = Icons.Rounded.MonitorHeart,
                colorStart = Color(0xFF10B981),
                colorEnd = Color(0xFF047857),
                onClick = onOpenTaskManager
            ),
            DesktopSystemEntry(
                id = "files",
                labelRes = R.string.desktop_files,
                icon = Icons.Rounded.Folder,
                colorStart = Color(0xFFFFCA3A),
                colorEnd = Color(0xFFE08E00),
                onClick = onOpenFiles
            ),
            DesktopSystemEntry(
                id = "settings",
                labelRes = R.string.desktop_control_panel,
                icon = Icons.Rounded.Settings,
                colorStart = Color(0xFF64748B),
                colorEnd = Color(0xFF334155),
                onClick = onOpenSystemSettings
            ),
            DesktopSystemEntry(
                id = "personalize",
                labelRes = R.string.desktop_personalize,
                icon = Icons.Rounded.Brush,
                colorStart = Color(0xFF8B5CF6),
                colorEnd = Color(0xFF4F46E5),
                onClick = onOpenPersonalization
            ),
            DesktopSystemEntry(
                id = "store",
                labelRes = R.string.desktop_app_store,
                icon = Icons.Rounded.Storefront,
                colorStart = Color(0xFF14B8A6),
                colorEnd = Color(0xFF0284C7),
                onClick = onOpenStore
            ),
            DesktopSystemEntry(
                id = "trash",
                labelRes = R.string.desktop_recycle_bin,
                icon = Icons.Rounded.DeleteSweep,
                colorStart = Color(0xFF94A3B8),
                colorEnd = Color(0xFF475569),
                onClick = onOpenAppManager
            )
        )
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .combinedClickable(
                interactionSource = null,
                indication = null,
                onClick = onDesktopTap,
                onLongClick = onDesktopLongPress
            )
    ) {
        val isDesktopLandscape = maxWidth > maxHeight

        if (isDesktopLandscape) {
            var selectedDesktopKey by remember { mutableStateOf<String?>(null) }

            val desktopEntries = remember(settings.showDesktopSystemIcons, systemEntries, desktopApps) {
                buildList {
                    if (settings.showDesktopSystemIcons) {
                        systemEntries.forEach { add("sys_${it.id}" to it) }
                    }
                    desktopApps.forEach { add("app_${it.packageName}" to it) }
                }
            }

            // Compute authentic vertical Windows 11 column packing so nothing clips on short landscape screens
            val bottomReserveDp = 56.dp
            val topPadDp = 8.dp
            val availableHeightDp = (maxHeight - bottomReserveDp - topPadDp).coerceAtLeast(180.dp)
            val iconVisualDp = if (availableHeightDp < 320.dp) {
                settings.iconSize.iconDp.coerceAtMost(40).dp
            } else {
                settings.iconSize.iconDp.dp
            }
            val cellHeightDp = iconVisualDp + 38.dp
            val cellWidthDp = (iconVisualDp + 36.dp).coerceAtLeast(78.dp)
            val rowsPerColumn = (availableHeightDp.value / (cellHeightDp.value + 4f)).toInt().coerceAtLeast(3)
            val columns = remember(desktopEntries, rowsPerColumn) {
                desktopEntries.chunked(rowsPerColumn)
            }

            Box(modifier = Modifier.fillMaxSize()) {
                // Left-anchored vertical Windows 11 icon columns
                Row(
                    modifier = Modifier
                        .fillMaxHeight()
                        .horizontalScroll(rememberScrollState())
                        .padding(
                            start = 8.dp,
                            end = 12.dp,
                            top = topPadDp,
                            bottom = bottomReserveDp
                        ),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    columns.forEach { colItems ->
                        Column(
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.width(cellWidthDp)
                        ) {
                            colItems.forEach { (key, item) ->
                                val isSelected = selectedDesktopKey == key
                                when (item) {
                                    is DesktopSystemEntry -> {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(
                                                    if (isSelected) Color(0x3860CDFF) else Color.Transparent
                                                )
                                                .border(
                                                    width = if (isSelected) 1.dp else 0.dp,
                                                    color = if (isSelected) Color(0x8860CDFF) else Color.Transparent,
                                                    shape = RoundedCornerShape(6.dp)
                                                )
                                                .combinedClickable(
                                                    onClick = {
                                                        selectedDesktopKey = key
                                                        item.onClick()
                                                    },
                                                    onLongClick = {
                                                        selectedDesktopKey = key
                                                        onDesktopLongPress()
                                                    }
                                                )
                                                .padding(vertical = 5.dp, horizontal = 3.dp)
                                                .testTag("desktop_item_${item.id}"),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            FluentSystemDesktopIcon(
                                                id = item.id,
                                                size = iconVisualDp
                                            )
                                            Spacer(Modifier.height(4.dp))
                                            WallpaperLabel(
                                                text = stringResource(item.labelRes),
                                                maxLines = 2
                                            )
                                        }
                                    }
                                    is InstalledApp -> {
                                        var menuOpen by remember(item.packageName) { mutableStateOf(false) }
                                        Box(contentAlignment = Alignment.TopCenter) {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(
                                                        if (isSelected) Color(0x3860CDFF) else Color.Transparent
                                                    )
                                                    .border(
                                                        width = if (isSelected) 1.dp else 0.dp,
                                                        color = if (isSelected) Color(0x8860CDFF) else Color.Transparent,
                                                        shape = RoundedCornerShape(6.dp)
                                                    )
                                                    .combinedClickable(
                                                        onClick = {
                                                            selectedDesktopKey = key
                                                            onLaunchApp(item)
                                                        },
                                                        onLongClick = {
                                                            selectedDesktopKey = key
                                                            menuOpen = true
                                                        }
                                                    )
                                                    .padding(vertical = 5.dp, horizontal = 3.dp)
                                                    .testTag("desktop_app_${item.packageName}"),
                                                horizontalAlignment = Alignment.CenterHorizontally
                                            ) {
                                                AppIconImage(
                                                    app = item,
                                                    size = iconVisualDp
                                                )
                                                Spacer(Modifier.height(4.dp))
                                                WallpaperLabel(
                                                    text = item.label,
                                                    maxLines = 2
                                                )
                                            }
                                            AppContextMenu(
                                                expanded = menuOpen,
                                                app = item,
                                                isPinnedTaskbar = item.packageName in settings.pinnedTaskbarPackages,
                                                isPinnedStart = item.packageName in settings.pinnedStartPackages,
                                                isPinnedDesktop = item.packageName in settings.pinnedDesktopPackages,
                                                onDismiss = { menuOpen = false },
                                                onLaunch = { onLaunchApp(item) },
                                                onToggleTaskbar = { onTogglePinTaskbar(item.packageName) },
                                                onToggleStart = { onTogglePinStart(item.packageName) },
                                                onToggleDesktop = { onTogglePinDesktop(item.packageName) },
                                                onAppInfo = { onOpenAppInfo(item.packageName) },
                                                onHide = { onHideApp(item.packageName) },
                                                onUninstall = { onUninstallApp(item.packageName) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Subtle optional top-right chip only when Windows Mobile isn't yet the default launcher
                AnimatedVisibility(
                    visible = !systemStatus.isDefaultLauncher && !settings.defaultPromptDismissed,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 10.dp, end = 12.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = tokens.micaBase.copy(alpha = 0.86f),
                        border = BorderStroke(1.dp, tokens.glassBorder),
                        modifier = Modifier.testTag("default_launcher_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 12.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Home,
                                contentDescription = null,
                                tint = tokens.accent,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.set_default_banner_title),
                                style = MaterialTheme.typography.labelMedium,
                                color = tokens.inkPrimary
                            )
                            Spacer(Modifier.width(8.dp))
                            Button(
                                onClick = onSetDefaultLauncher,
                                shape = RoundedCornerShape(8.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = tokens.accent,
                                    contentColor = tokens.onAccent
                                ),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier.testTag("set_default_launcher_button")
                            ) {
                                Text(
                                    text = stringResource(R.string.set_default_action),
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold)
                                )
                            }
                            IconButton(onClick = onDismissDefaultBanner) {
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = "Tutup pengingat",
                                    tint = tokens.inkSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
            return@BoxWithConstraints
        }

        val columnCount = (maxWidth.value / settings.iconSize.cellDp.toFloat())
            .toInt()
            .coerceIn(4, 8)

        LazyVerticalGrid(
            columns = GridCells.Fixed(columnCount),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = 12.dp,
                bottom = 96.dp
            ),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(span = { GridItemSpan(columnCount) }) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .combinedClickable(
                                    onClick = onClockClick,
                                    onLongClick = onDesktopLongPress
                                )
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                                .testTag("desktop_clock_widget")
                        ) {
                            Text(
                                text = timeText,
                                style = MaterialTheme.typography.displayLarge.copy(
                                    fontSize = 46.sp,
                                    shadow = Shadow(
                                        color = tokens.desktopShadow,
                                        offset = Offset(0f, 2f),
                                        blurRadius = 10f
                                    )
                                ),
                                color = tokens.desktopText
                            )
                            Text(
                                text = dateText,
                                style = MaterialTheme.typography.titleSmall.copy(
                                    shadow = Shadow(
                                        color = tokens.desktopShadow,
                                        offset = Offset(0f, 1.5f),
                                        blurRadius = 6f
                                    )
                                ),
                                color = tokens.desktopText.copy(alpha = 0.92f)
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = tokens.micaBase.copy(alpha = 0.72f),
                            border = BorderStroke(1.dp, tokens.glassBorder)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Wifi,
                                    contentDescription = null,
                                    tint = if (systemStatus.isOffline) tokens.inkSecondary else tokens.accent,
                                    modifier = Modifier.size(16.dp)
                                )
                                Icon(
                                    imageVector = Icons.Rounded.BatteryChargingFull,
                                    contentDescription = null,
                                    tint = if (systemStatus.isCharging) Color(0xFF34D399) else tokens.inkPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "${systemStatus.batteryLevel}%",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = tokens.inkPrimary
                                )
                            }
                        }
                    }

                    AnimatedVisibility(
                        visible = !systemStatus.isDefaultLauncher && !settings.defaultPromptDismissed,
                        enter = fadeIn(),
                        exit = fadeOut()
                    ) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 14.dp)
                                .testTag("default_launcher_banner"),
                            shape = RoundedCornerShape(16.dp),
                            color = tokens.micaBase,
                            border = BorderStroke(1.dp, tokens.glassBorder)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                SystemDesktopGlyph(
                                    icon = Icons.Rounded.Home,
                                    tintStart = tokens.accent,
                                    tintEnd = Color(0xFF005FB8),
                                    size = 38.dp
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.set_default_banner_title),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = tokens.inkPrimary
                                    )
                                    Text(
                                        text = stringResource(R.string.set_default_banner_desc),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = tokens.inkSecondary
                                    )
                                }
                                Spacer(Modifier.width(6.dp))
                                Button(
                                    onClick = onSetDefaultLauncher,
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = tokens.accent,
                                        contentColor = tokens.onAccent
                                    ),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier.testTag("set_default_launcher_button")
                                ) {
                                    Text(
                                        text = stringResource(R.string.set_default_action),
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
                                    )
                                }
                                IconButton(onClick = onDismissDefaultBanner) {
                                    Icon(
                                        imageVector = Icons.Outlined.Close,
                                        contentDescription = "Tutup pengingat",
                                        tint = tokens.inkSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (settings.showDesktopSystemIcons) {
                items(systemEntries, key = { "sys_${it.id}" }) { entry ->
                    Column(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .combinedClickable(
                                onClick = entry.onClick,
                                onLongClick = onDesktopLongPress
                            )
                            .padding(vertical = 8.dp, horizontal = 4.dp)
                            .testTag("desktop_item_${entry.id}"),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        FluentSystemDesktopIcon(
                            id = entry.id,
                            size = settings.iconSize.iconDp.dp
                        )
                        Spacer(Modifier.height(6.dp))
                        WallpaperLabel(text = stringResource(entry.labelRes))
                    }
                }
            }

            items(desktopApps, key = { "app_${it.packageName}" }) { app ->
                var menuOpen by remember(app.packageName) { mutableStateOf(false) }
                Box(contentAlignment = Alignment.Center) {
                    Column(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .combinedClickable(
                                onClick = { onLaunchApp(app) },
                                onLongClick = { menuOpen = true }
                            )
                            .padding(vertical = 8.dp, horizontal = 4.dp)
                            .testTag("desktop_app_${app.packageName}"),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        AppIconImage(
                            app = app,
                            size = settings.iconSize.iconDp.dp
                        )
                        Spacer(Modifier.height(6.dp))
                        WallpaperLabel(text = app.label)
                    }

                    AppContextMenu(
                        expanded = menuOpen,
                        app = app,
                        isPinnedTaskbar = app.packageName in settings.pinnedTaskbarPackages,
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
        }
    }
}
