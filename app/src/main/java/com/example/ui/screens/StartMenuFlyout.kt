package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AppCategory
import com.example.data.InstalledApp
import com.example.data.LauncherSettings
import com.example.data.SystemStatus
import com.example.ui.components.AppContextMenu
import com.example.ui.components.AppIconImage
import com.example.ui.components.FluentGlassSurface
import com.example.ui.theme.LocalFluentTokens

import androidx.compose.material.icons.rounded.DeveloperBoard
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Terminal

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun StartMenuFlyout(
    allApps: List<InstalledApp>,
    pinnedApps: List<InstalledApp>,
    recentApps: List<InstalledApp>,
    settings: LauncherSettings,
    systemStatus: SystemStatus,
    searchQuery: String,
    showAllAppsInitial: Boolean,
    onSearchQueryChange: (String) -> Unit,
    onLaunchApp: (InstalledApp) -> Unit,
    onWebSearch: (String) -> Unit,
    onTogglePinTaskbar: (String) -> Unit,
    onTogglePinStart: (String) -> Unit,
    onTogglePinDesktop: (String) -> Unit,
    onOpenAppInfo: (String) -> Unit,
    onHideApp: (String) -> Unit,
    onUninstallApp: (String) -> Unit,
    onOpenThisPc: () -> Unit,
    onOpenPowerMenu: () -> Unit,
    modifier: Modifier = Modifier,
    isDesktopLandscape: Boolean = false,
    onOpenUbuntu: () -> Unit = {},
    onOpenTerminal: () -> Unit = {},
    onOpenFiles: () -> Unit = {},
    onOpenSettings: () -> Unit = {}
) {
    val tokens = LocalFluentTokens.current
    var showAllApps by remember(showAllAppsInitial) { mutableStateOf(showAllAppsInitial) }
    var selectedCategory by remember { mutableStateOf<AppCategory?>(null) }

    val visibleApps = remember(allApps, settings.hiddenPackages) {
        allApps.filter { it.packageName !in settings.hiddenPackages }
    }

    val filteredApps = remember(visibleApps, searchQuery, selectedCategory) {
        val q = searchQuery.trim().lowercase()
        visibleApps.filter { app ->
            val matchQuery = q.isEmpty() ||
                app.label.lowercase().contains(q) ||
                app.packageName.lowercase().contains(q)
            val matchCategory = selectedCategory == null || app.categoryHint == selectedCategory
            matchQuery && matchCategory
        }
    }

    val groupedApps = remember(filteredApps) {
        filteredApps.groupBy { app ->
            val first = app.label.firstOrNull()?.uppercaseChar() ?: '#'
            if (first in 'A'..'Z') first.toString() else "#"
        }.toSortedMap()
    }

    val isSearching = searchQuery.isNotBlank()

    FluentGlassSurface(
        modifier = modifier
            .widthIn(max = if (isDesktopLandscape) 640.dp else 520.dp)
            .fillMaxWidth()
            .heightIn(max = if (isDesktopLandscape) 520.dp else 600.dp)
            .testTag("start_menu_flyout"),
        cornerRadius = if (isDesktopLandscape) 14.dp else 22.dp,
        shadowElevation = 20.dp
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Search box
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 16.dp)
                    .height(48.dp),
                shape = RoundedCornerShape(24.dp),
                color = if (tokens.isDark) tokens.subtleFill else tokens.micaElevated,
                border = BorderStroke(
                    1.dp,
                    if (isSearching) tokens.accent else tokens.cardBorder
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = null,
                        tint = tokens.accent,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        if (searchQuery.isEmpty()) {
                            Text(
                                text = stringResource(R.string.search_apps_hint),
                                style = MaterialTheme.typography.bodyMedium,
                                color = tokens.inkSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = onSearchQueryChange,
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(color = tokens.inkPrimary),
                            cursorBrush = SolidColor(tokens.accent),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("start_search_input")
                        )
                    }
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchQueryChange("") }) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = "Hapus pencarian",
                                tint = tokens.inkSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            // Main body
            AnimatedContent(
                targetState = isSearching || showAllApps,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                modifier = Modifier.weight(1f, fill = false),
                label = "start_menu_content"
            ) { showingList ->
                if (!showingList) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = stringResource(R.string.pinned_section),
                                style = MaterialTheme.typography.titleSmall,
                                color = tokens.inkPrimary,
                                modifier = Modifier.padding(start = 6.dp)
                            )
                            TextButton(
                                onClick = { showAllApps = true },
                                modifier = Modifier.testTag("start_all_apps_button")
                            ) {
                                Text(
                                    text = "Semua (${visibleApps.size})",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = tokens.inkPrimary
                                )
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = tokens.inkPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        val displayPinned = if (pinnedApps.isNotEmpty()) {
                            pinnedApps.take(12)
                        } else {
                            visibleApps.take(12)
                        }

                        if (displayPinned.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 32.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(
                                        imageVector = Icons.Rounded.Apps,
                                        contentDescription = null,
                                        tint = tokens.inkSecondary,
                                        modifier = Modifier.size(32.dp)
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        text = "Belum ada aplikasi terdeteksi",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = tokens.inkSecondary
                                    )
                                }
                            }
                        } else {
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(if (isDesktopLandscape) 6 else 4),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = if (isDesktopLandscape) 210.dp else 260.dp),
                                verticalArrangement = Arrangement.spacedBy(if (isDesktopLandscape) 6.dp else 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                items(displayPinned, key = { "pin_${it.packageName}" }) { app ->
                                    var menuOpen by remember(app.packageName) { mutableStateOf(false) }
                                    Box(contentAlignment = Alignment.Center) {
                                        Column(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(10.dp))
                                                .combinedClickable(
                                                    onClick = { onLaunchApp(app) },
                                                    onLongClick = { menuOpen = true }
                                                )
                                                .padding(vertical = 8.dp, horizontal = 4.dp)
                                                .testTag("start_pinned_${app.packageName}"),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            AppIconImage(app = app, size = 40.dp)
                                            Spacer(Modifier.height(6.dp))
                                            Text(
                                                text = app.label,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = tokens.inkPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                textAlign = TextAlign.Center
                                            )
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

                        if (recentApps.isNotEmpty()) {
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = stringResource(R.string.recommended_section),
                                style = MaterialTheme.typography.titleSmall,
                                color = tokens.inkPrimary,
                                modifier = Modifier.padding(start = 6.dp, bottom = 6.dp)
                            )
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(if (isDesktopLandscape) 3 else 2),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = if (isDesktopLandscape) 86.dp else 112.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                items(recentApps.take(if (isDesktopLandscape) 6 else 4), key = { "rec_${it.packageName}" }) { app ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable { onLaunchApp(app) }
                                            .padding(horizontal = 8.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        AppIconImage(app = app, size = 30.dp)
                                        Spacer(Modifier.width(10.dp))
                                        Column {
                                            Text(
                                                text = app.label,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = tokens.inkPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "Baru dibuka",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = tokens.inkSecondary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                    }
                } else {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (isSearching) "Hasil pencarian" else stringResource(R.string.all_apps_section),
                                style = MaterialTheme.typography.titleSmall,
                                color = tokens.inkPrimary,
                                modifier = Modifier.padding(start = 4.dp)
                            )
                            if (!isSearching) {
                                TextButton(
                                    onClick = { showAllApps = false },
                                    modifier = Modifier.testTag("start_back_pinned_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                        contentDescription = stringResource(R.string.cd_back_to_pinned),
                                        tint = tokens.inkPrimary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "Kembali",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = tokens.inkPrimary
                                    )
                                }
                            }
                        }

                        if (!isSearching) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 16.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                FilterChip(
                                    selected = selectedCategory == null,
                                    onClick = { selectedCategory = null },
                                    label = { Text("Semua") },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = tokens.accent.copy(alpha = 0.22f),
                                        selectedLabelColor = tokens.inkPrimary
                                    )
                                )
                                AppCategory.entries.forEach { category ->
                                    FilterChip(
                                        selected = selectedCategory == category,
                                        onClick = {
                                            selectedCategory = if (selectedCategory == category) null else category
                                        },
                                        label = { Text(category.titleId) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = tokens.accent.copy(alpha = 0.22f),
                                            selectedLabelColor = tokens.inkPrimary
                                        )
                                    )
                                }
                            }
                        }

                        if (filteredApps.isEmpty()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 28.dp, horizontal = 20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.SearchOff,
                                    contentDescription = null,
                                    tint = tokens.inkSecondary,
                                    modifier = Modifier.size(36.dp)
                                )
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = stringResource(R.string.empty_search_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = tokens.inkPrimary
                                )
                                Text(
                                    text = stringResource(R.string.empty_search_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = tokens.inkSecondary,
                                    textAlign = TextAlign.Center
                                )
                                if (isSearching) {
                                    Spacer(Modifier.height(12.dp))
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = tokens.accent.copy(alpha = 0.16f),
                                        border = BorderStroke(1.dp, tokens.accent.copy(alpha = 0.4f)),
                                        modifier = Modifier.clickable { onWebSearch(searchQuery) }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Public,
                                                contentDescription = null,
                                                tint = tokens.accent,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                text = "Cari \"$searchQuery\" di web",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = tokens.inkPrimary
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 360.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                            ) {
                                groupedApps.forEach { (letter, appsInLetter) ->
                                    item(key = "hdr_$letter") {
                                        Text(
                                            text = letter,
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = tokens.accent,
                                            modifier = Modifier.padding(start = 10.dp, top = 8.dp, bottom = 2.dp)
                                        )
                                    }
                                    items(appsInLetter, key = { "list_${it.packageName}" }) { app ->
                                        var menuOpen by remember(app.packageName) { mutableStateOf(false) }
                                        Box {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .combinedClickable(
                                                        onClick = { onLaunchApp(app) },
                                                        onLongClick = { menuOpen = true }
                                                    )
                                                    .padding(start = 10.dp, end = 2.dp, top = 6.dp, bottom = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                AppIconImage(app = app, size = 34.dp)
                                                Spacer(Modifier.width(12.dp))
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = app.label,
                                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                                        color = tokens.inkPrimary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = app.categoryHint.titleId,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = tokens.inkSecondary
                                                    )
                                                }
                                                IconButton(onClick = { menuOpen = true }) {
                                                    Icon(
                                                        imageVector = Icons.Outlined.MoreVert,
                                                        contentDescription = stringResource(R.string.cd_more_options),
                                                        tint = tokens.inkSecondary,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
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
                                if (isSearching) {
                                    item(key = "web_search_footer") {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(top = 8.dp, bottom = 6.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(tokens.subtleFill)
                                                .clickable { onWebSearch(searchQuery) }
                                                .padding(horizontal = 14.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Public,
                                                contentDescription = null,
                                                tint = tokens.accent,
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Spacer(Modifier.width(10.dp))
                                            Text(
                                                text = "Cari \"$searchQuery\" di web",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = tokens.inkPrimary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Bottom Start Footer bar
            HorizontalDivider(color = tokens.cardBorder)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(tokens.subtleFill.copy(alpha = 0.55f))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onOpenThisPc() }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(tokens.accent.copy(alpha = 0.22f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Person,
                            contentDescription = null,
                            tint = tokens.accent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(
                            text = systemStatus.deviceDetails.deviceName.ifEmpty { "Perangkat Android" },
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = tokens.inkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (systemStatus.isDefaultLauncher) "Launcher Bawaan Aktif" else "Android ${systemStatus.deviceDetails.androidVersion}",
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.inkSecondary
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isDesktopLandscape) {
                        IconButton(onClick = onOpenUbuntu) {
                            Icon(
                                imageVector = Icons.Rounded.DeveloperBoard,
                                contentDescription = "Buka Ubuntu OS",
                                tint = tokens.inkSecondary,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        IconButton(onClick = onOpenTerminal) {
                            Icon(
                                imageVector = Icons.Rounded.Terminal,
                                contentDescription = "Buka Terminal",
                                tint = tokens.inkSecondary,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        IconButton(onClick = onOpenFiles) {
                            Icon(
                                imageVector = Icons.Rounded.Folder,
                                contentDescription = "Buka File Explorer",
                                tint = tokens.inkSecondary,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        IconButton(onClick = onOpenSettings) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = "Buka Setelan",
                                tint = tokens.inkSecondary,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                    IconButton(
                        onClick = onOpenPowerMenu,
                        modifier = Modifier.testTag("start_power_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.PowerSettingsNew,
                            contentDescription = stringResource(R.string.power_menu_title),
                            tint = tokens.inkPrimary,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }
            }
        }
    }
}
