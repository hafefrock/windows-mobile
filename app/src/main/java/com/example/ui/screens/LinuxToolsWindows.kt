package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.FileSystemEntry
import com.example.data.LinuxDistro
import com.example.data.LinuxKernelBridge
import com.example.data.LinuxKernelSnapshot
import com.example.data.SystemIntegrationHelper
import com.example.data.TerminalEntry
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import com.example.data.WindowSnapMode
import com.example.data.WinmobileDaemon
import com.example.ui.components.DesktopWindowCaptionButtons
import com.example.ui.components.FluentGlassSurface
import com.example.ui.components.FluentSectionCard
import com.example.ui.components.FluentWindowChrome
import com.example.ui.components.LocalDesktopWindowControls
import com.example.ui.components.fluentWindowSize
import com.example.ui.theme.FluentDanger
import com.example.ui.theme.FluentSuccess
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalFluentTokens

private val TerminalBg = Color(0xFF0C1017)
private val TerminalSurface = Color(0xFF141B25)
private val TerminalPromptGreen = Color(0xFF4ADE80)
private val TerminalCyan = Color(0xFF60CDFF)
private val TerminalText = Color(0xFFE6EDF3)
private val TerminalMuted = Color(0xFF8B98A9)
private val TerminalError = Color(0xFFFF7B72)

@Composable
fun TerminalWindow(
    entries: List<TerminalEntry>,
    activeDistro: LinuxDistro,
    cwd: String,
    userLabel: String,
    kernelRelease: String,
    ubuntuInstalled: Boolean,
    alpineInstalled: Boolean,
    isRunning: Boolean,
    onSelectDistro: (LinuxDistro) -> Unit,
    onOpenLinuxManager: () -> Unit,
    onRunCommand: (String) -> Unit,
    onStopCommand: () -> Unit,
    onClear: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    var input by remember { mutableStateOf("") }
    var historyIdx by remember { mutableIntStateOf(-1) }
    val commandHistory = remember(entries) {
        entries.map { it.command }.filter { it.isNotBlank() }.reversed()
    }
    val listState = rememberLazyListState()

    LaunchedEffect(entries.size) {
        if (entries.isNotEmpty()) {
            listState.animateScrollToItem(entries.size - 1)
        }
    }

    val quickCommands = remember(activeDistro) {
        when (activeDistro) {
            LinuxDistro.UBUNTU -> listOf(
                "cat /etc/os-release",
                "uname -a",
                "whoami",
                "bash --version",
                "apt update",
                "apt list --installed",
                "ls -la /",
                "free -m"
            )
            LinuxDistro.ALPINE -> listOf(
                "cat /etc/os-release",
                "uname -a",
                "whoami",
                "apk update",
                "apk info",
                "ls -la /"
            )
            LinuxDistro.ANDROID_SH -> listOf(
                "uname -a",
                "id",
                "free -m",
                "df -h",
                "ls -la /sdcard",
                "cat /proc/version",
                "cat /proc/cpuinfo",
                "ps -A",
                "ip addr",
                "toybox",
                "help"
            )
            else -> listOf(
                "cat /etc/os-release",
                "uname -a",
                "whoami",
                "${activeDistro.packageTool} --version",
                "ls -la /"
            )
        }
    }

    val controls = LocalDesktopWindowControls.current
    val termRadius = when {
        controls.isDesktopMode && controls.snapMode == WindowSnapMode.MAXIMIZED -> 0.dp
        controls.isDesktopMode -> 12.dp
        else -> 20.dp
    }
    val termBorder = when {
        controls.isDesktopMode && !controls.isFocused -> Color(0x2860CDFF)
        else -> Color(0x3860CDFF)
    }

    Surface(
        modifier = modifier
            .fluentWindowSize(
                portraitMaxWidth = 620.dp,
                portraitMaxHeight = 640.dp,
                portraitMinHeight = 220.dp
            )
            .clickable(
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                indication = null,
                onClick = { if (controls.isDesktopMode) controls.onFocus() }
            )
            .testTag("linux_terminal_window"),
        shape = RoundedCornerShape(termRadius),
        color = TerminalBg.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, termBorder),
        shadowElevation = if (controls.isDesktopMode && controls.snapMode == WindowSnapMode.MAXIMIZED) 0.dp else 24.dp
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Terminal title bar (draggable + double-tap maximize in landscape desktop mode)
            val headerMod = if (controls.isDesktopMode) {
                Modifier
                    .fillMaxWidth()
                    .background(TerminalSurface)
                    .pointerInput(controls.isDesktopMode) {
                        detectTapGestures(
                            onTap = { controls.onFocus() },
                            onDoubleTap = { controls.onToggleMaximize() }
                        )
                    }
                    .pointerInput(controls.isDesktopMode) {
                        detectDragGestures(
                            onDragStart = { controls.onFocus() },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                controls.onDragDelta(dragAmount)
                            }
                        )
                    }
                    .padding(start = 14.dp, end = 2.dp, top = 2.dp, bottom = 2.dp)
            } else {
                Modifier
                    .fillMaxWidth()
                    .background(TerminalSurface)
                    .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp)
            }
            Row(
                modifier = headerMod,
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .background(Color(0xFF1F2A3A)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Terminal,
                            contentDescription = null,
                            tint = TerminalCyan,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "Terminal Linux • /system/bin/sh",
                            style = MaterialTheme.typography.titleSmall.copy(color = TerminalText),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Kernel $kernelRelease • Tanpa Termux",
                            style = TextStyle(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 10.sp,
                                color = TerminalMuted
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isRunning) {
                        IconButton(onClick = onStopCommand) {
                            Icon(
                                imageVector = Icons.Outlined.StopCircle,
                                contentDescription = "Hentikan perintah",
                                tint = TerminalError,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    IconButton(onClick = onClear) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteSweep,
                            contentDescription = "Bersihkan terminal",
                            tint = TerminalMuted,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    DesktopWindowCaptionButtons(
                        onClose = onClose,
                        tint = TerminalText,
                        closeTestTag = "close_terminal_button"
                    )
                }
            }

            // Distro selector strip + working dir
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF101620))
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                LinuxDistro.entries.forEach { distro ->
                    val selected = activeDistro == distro
                    val installed = when (distro) {
                        LinuxDistro.ANDROID_SH -> true
                        LinuxDistro.UBUNTU -> ubuntuInstalled
                        LinuxDistro.ALPINE -> alpineInstalled
                        // Distro baru: status pasang tidak diteruskan ke jendela ini; jika belum
                        // terpasang, terminal menampilkan pesan "belum terpasang".
                        else -> true
                    }
                    val accent = when (distro) {
                        LinuxDistro.UBUNTU -> Color(0xFFE95420)
                        LinuxDistro.ALPINE -> Color(0xFF38BDF8)
                        LinuxDistro.ANDROID_SH -> TerminalCyan
                        LinuxDistro.DEBIAN -> Color(0xFFD70A53)
                        LinuxDistro.ARCH -> Color(0xFF1793D1)
                        LinuxDistro.FEDORA -> Color(0xFF51A2DA)
                        LinuxDistro.KALI -> Color(0xFF367BF0)
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (selected) accent.copy(alpha = 0.22f) else Color(0xFF18202D),
                        border = BorderStroke(1.dp, if (selected) accent else Color(0x22FFFFFF)),
                        modifier = Modifier.clickable { onSelectDistro(distro) }
                    ) {
                        Text(
                            text = if (installed) distro.displayName else "${distro.displayName} (Pasang)",
                            style = TextStyle(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 10.5.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (selected) accent else TerminalMuted
                            ),
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Color(0xFF18202D),
                    border = BorderStroke(1.dp, Color(0x22FFFFFF)),
                    modifier = Modifier.clickable { onOpenLinuxManager() }
                ) {
                    Text(
                        text = "Kelola OS",
                        style = TextStyle(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 10.5.sp,
                            color = TerminalText
                        ),
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF0E141C))
                    .padding(horizontal = 14.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "cwd: $cwd",
                    style = TextStyle(
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.5.sp,
                        color = TerminalMuted
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            HorizontalDivider(color = Color(0x22FFFFFF))

            // Scrollable console output
            SelectionContainer(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(entries, key = { it.id }) { entry ->
                        Column {
                            if (entry.command.isNotEmpty()) {
                                Text(
                                    text = "$userLabel@android:${entry.cwd.substringAfterLast('/').ifEmpty { "/" }} $ ${entry.command}",
                                    style = TextStyle(
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = TerminalPromptGreen
                                    )
                                )
                            }
                            if (entry.output.isNotEmpty()) {
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    text = entry.output,
                                    style = TextStyle(
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 11.5.sp,
                                        lineHeight = 16.sp,
                                        color = if (entry.isError) TerminalError else TerminalText
                                    )
                                )
                            }
                        }
                    }
                    if (isRunning) {
                        item(key = "running_indicator") {
                            Text(
                                text = "Menjalankan perintah di kernel Linux...",
                                style = TextStyle(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 11.sp,
                                    color = TerminalCyan
                                )
                            )
                        }
                    }
                }
            }

            // Quick preset chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF101620))
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                quickCommands.forEach { preset ->
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = Color(0xFF1A2332),
                        border = BorderStroke(1.dp, Color(0x28FFFFFF)),
                        modifier = Modifier.clickable {
                            historyIdx = -1
                            onRunCommand(preset)
                        }
                    ) {
                        Text(
                            text = preset,
                            style = TextStyle(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 11.sp,
                                color = TerminalCyan
                            ),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            HorizontalDivider(color = Color(0x22FFFFFF))

            // Input bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(TerminalSurface)
                    .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "$ ",
                    style = TextStyle(
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = TerminalPromptGreen
                    )
                )
                BasicTextField(
                    value = input,
                    onValueChange = { input = it },
                    singleLine = true,
                    textStyle = TextStyle(
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 13.sp,
                        color = TerminalText
                    ),
                    cursorBrush = SolidColor(TerminalCyan),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(
                        onSend = {
                            if (input.isNotBlank()) {
                                val cmd = input
                                input = ""
                                historyIdx = -1
                                onRunCommand(cmd)
                            }
                        }
                    ),
                    decorationBox = { inner ->
                        Box(modifier = Modifier.fillMaxWidth()) {
                            if (input.isEmpty()) {
                                Text(
                                    text = "Ketik perintah Linux (contoh: uname -a)",
                                    style = TextStyle(
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 12.sp,
                                        color = TerminalMuted
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            inner()
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("terminal_command_input")
                )
                if (commandHistory.isNotEmpty()) {
                    IconButton(onClick = {
                        val next = (historyIdx + 1).coerceAtMost(commandHistory.lastIndex)
                        historyIdx = next
                        input = commandHistory[next]
                    }) {
                        Text("▲", color = TerminalMuted, fontSize = 11.sp)
                    }
                }
                IconButton(
                    onClick = {
                        if (input.isNotBlank()) {
                            val cmd = input
                            input = ""
                            historyIdx = -1
                            onRunCommand(cmd)
                        }
                    },
                    modifier = Modifier.testTag("terminal_send_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Send,
                        contentDescription = "Jalankan perintah",
                        tint = TerminalCyan,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun TaskManagerWindow(
    snapshot: LinuxKernelSnapshot,
    ramHistory: List<Float>,
    loadHistory: List<Float>,
    onRefresh: () -> Unit,
    onOpenTerminal: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalFluentTokens.current
    val context = LocalContext.current
    val daemon = remember { WinmobileDaemon.shared(context) }
    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Kinerja", "Mount FS", "Kernel", "Proses", "Sesi")

    FluentGlassSurface(
        modifier = modifier
            .fluentWindowSize(portraitMaxWidth = 580.dp, portraitMaxHeight = 640.dp)
            .testTag("task_manager_window"),
        cornerRadius = 20.dp,
        shadowElevation = 22.dp,
        isWindowSurface = true
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            FluentWindowChrome(
                title = "Manajer Tugas (Kernel Linux)",
                icon = Icons.Rounded.MonitorHeart,
                onClose = onClose,
                accentStart = Color(0xFF10B981),
                accentEnd = Color(0xFF047857)
            )
            PrimaryScrollableTabRow(
                selectedTabIndex = selectedTab,
                containerColor = Color.Transparent,
                contentColor = tokens.accent,
                edgePadding = 8.dp
            ) {
                tabs.forEachIndexed { idx, title ->
                    Tab(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        text = {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (selectedTab == idx) FontWeight.SemiBold else FontWeight.Normal
                                )
                            )
                        }
                    )
                }
            }
            HorizontalDivider(color = tokens.cardBorder)

            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (selectedTab) {
                    0 -> {
                        // RAM Live Card + Sparkline
                        FluentSectionCard {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Rounded.Memory, contentDescription = null, tint = tokens.accent)
                                        Spacer(Modifier.width(8.dp))
                                        Text("Memori RAM (/proc/meminfo)", style = MaterialTheme.typography.titleSmall, color = tokens.inkPrimary)
                                    }
                                    Text(
                                        text = "${(snapshot.memUsedFraction * 100).toInt()}%",
                                        style = TextStyle(fontFamily = JetBrainsMonoFontFamily, fontWeight = FontWeight.Bold, color = tokens.accent, fontSize = 14.sp)
                                    )
                                }
                                Spacer(Modifier.height(8.dp))
                                SparklineGraph(
                                    values = ramHistory,
                                    lineColor = tokens.accent,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(64.dp)
                                )
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = "Tersedia: ${LinuxKernelBridge.formatKb(snapshot.memAvailableKb)} / ${LinuxKernelBridge.formatKb(snapshot.memTotalKb)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = tokens.inkSecondary
                                )
                                Text(
                                    text = "Buffers: ${LinuxKernelBridge.formatKb(snapshot.buffersKb)} • Cached: ${LinuxKernelBridge.formatKb(snapshot.cachedKb)}",
                                    style = TextStyle(fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp, color = tokens.inkSecondary)
                                )
                                if (snapshot.swapTotalKb > 0) {
                                    Spacer(Modifier.height(8.dp))
                                    LinearProgressIndicator(
                                        progress = { snapshot.swapUsedFraction },
                                        color = Color(0xFFF59E0B),
                                        trackColor = tokens.cardBorder,
                                        strokeCap = StrokeCap.Round,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(6.dp)
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = "Swap: ${LinuxKernelBridge.formatKb(snapshot.swapTotalKb - snapshot.swapFreeKb)} / ${LinuxKernelBridge.formatKb(snapshot.swapTotalKb)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = tokens.inkSecondary
                                    )
                                }
                            }
                        }

                        // CPU & Load Average Live Card
                        FluentSectionCard {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("CPU & Load Average", style = MaterialTheme.typography.titleSmall, color = tokens.inkPrimary)
                                    Text(
                                        text = "${snapshot.cpuCores} Core",
                                        style = TextStyle(fontFamily = JetBrainsMonoFontFamily, fontWeight = FontWeight.Bold, color = FluentSuccess, fontSize = 12.sp)
                                    )
                                }
                                Spacer(Modifier.height(6.dp))
                                SparklineGraph(
                                    values = loadHistory,
                                    lineColor = FluentSuccess,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(54.dp)
                                )
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = "Hardware: ${snapshot.cpuHardware} • ${snapshot.architecture}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = tokens.inkPrimary
                                )
                                Text(
                                    text = "Load (1/5/15m): ${snapshot.loadAvg1m} / ${snapshot.loadAvg5m} / ${snapshot.loadAvg15m} • Task: ${snapshot.runnableTasks}",
                                    style = TextStyle(fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp, color = tokens.inkSecondary)
                                )
                                if (snapshot.coreFreqsMhz.isNotEmpty()) {
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = "Frekuensi: " + snapshot.coreFreqsMhz.mapIndexed { i, mhz -> "C$i:${mhz}MHz" }.joinToString(" "),
                                        style = TextStyle(fontFamily = JetBrainsMonoFontFamily, fontSize = 10.5.sp, color = tokens.accent)
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            FluentSectionCard(modifier = Modifier.weight(1f)) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text("Uptime Kernel", style = MaterialTheme.typography.labelSmall, color = tokens.inkSecondary)
                                    Spacer(Modifier.height(4.dp))
                                    Text(snapshot.uptimeLabel, style = MaterialTheme.typography.titleSmall, color = tokens.inkPrimary)
                                }
                            }
                            FluentSectionCard(modifier = Modifier.weight(1f)) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text("SELinux / UID", style = MaterialTheme.typography.labelSmall, color = tokens.inkSecondary)
                                    Spacer(Modifier.height(4.dp))
                                    Text("${snapshot.selinuxStatus} (${snapshot.uid})", style = MaterialTheme.typography.titleSmall, color = tokens.inkPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }

                    1 -> {
                        if (snapshot.mounts.isEmpty()) {
                            Text(
                                "Tidak ada entri /proc/mounts yang dapat dibaca.",
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.inkSecondary
                            )
                        } else {
                            snapshot.mounts.forEach { mount ->
                                FluentSectionCard {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            Icons.Rounded.Storage,
                                            contentDescription = null,
                                            tint = tokens.accent,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = mount.mountPoint,
                                                style = TextStyle(fontFamily = JetBrainsMonoFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = tokens.inkPrimary),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${mount.device} • ${mount.options}",
                                                style = TextStyle(fontFamily = JetBrainsMonoFontFamily, fontSize = 10.5.sp, color = tokens.inkSecondary),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = tokens.accent.copy(alpha = 0.16f)
                                        ) {
                                            Text(
                                                text = mount.fsType,
                                                style = TextStyle(fontFamily = JetBrainsMonoFontFamily, fontSize = 10.sp, color = tokens.accent),
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    2 -> {
                        FluentSectionCard {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Versi Kernel (/proc/version)", style = MaterialTheme.typography.titleSmall, color = tokens.inkPrimary)
                                SelectionContainer {
                                    Text(
                                        text = snapshot.procVersion.ifEmpty { snapshot.kernelRelease },
                                        style = TextStyle(fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp, lineHeight = 16.sp, color = tokens.inkPrimary)
                                    )
                                }
                            }
                        }
                        FluentSectionCard {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                KernelInfoRow("Shell", snapshot.shellPath)
                                KernelInfoRow("Toybox", snapshot.toyboxVersion)
                                KernelInfoRow("Arsitektur", snapshot.architecture)
                                KernelInfoRow("User / UID", "${snapshot.userName} (${snapshot.uid})")
                                KernelInfoRow("Uptime", snapshot.uptimeLabel)
                                KernelInfoRow("SELinux", snapshot.selinuxStatus)
                            }
                        }
                    }

                    // Proses & sesi latar belakang lewat winmobile-daemon (Phase 3). Panel dimuat ulang
                    // sendiri tiap 3 detik selama tabnya terlihat.
                    3 -> DaemonProcessesPanel(daemon = daemon, modifier = Modifier.fillMaxWidth())

                    4 -> DaemonSessionsPanel(daemon = daemon, modifier = Modifier.fillMaxWidth())
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(onClick = onRefresh, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Segarkan")
                    }
                    OutlinedButton(onClick = onOpenTerminal, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Terminal, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Buka Terminal")
                    }
                }
            }
        }
    }
}

@Composable
private fun KernelInfoRow(label: String, value: String) {
    val tokens = LocalFluentTokens.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = tokens.inkSecondary)
        Text(
            value,
            style = TextStyle(fontFamily = JetBrainsMonoFontFamily, fontSize = 11.5.sp, color = tokens.inkPrimary),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SparklineGraph(
    values: List<Float>,
    lineColor: Color,
    modifier: Modifier = Modifier
) {
    val bg = LocalFluentTokens.current.subtleFill
    Canvas(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
    ) {
        val w = size.width
        val h = size.height
        // subtle grid lines
        for (i in 1..3) {
            val y = h * (i / 4f)
            drawLine(
                color = Color.White.copy(alpha = 0.08f),
                start = Offset(0f, y),
                end = Offset(w, y),
                strokeWidth = 1f
            )
        }
        val pts = if (values.size >= 2) values else listOf(0.2f, 0.2f)
        val stepX = w / (pts.size - 1).coerceAtLeast(1)
        val linePath = Path()
        val fillPath = Path()
        pts.forEachIndexed { idx, raw ->
            val v = raw.coerceIn(0f, 1f)
            val x = idx * stepX
            val y = h - (v * h * 0.85f) - h * 0.06f
            if (idx == 0) {
                linePath.moveTo(x, y)
                fillPath.moveTo(x, h)
                fillPath.lineTo(x, y)
            } else {
                linePath.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
        }
        fillPath.lineTo(w, h)
        fillPath.close()

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                listOf(lineColor.copy(alpha = 0.30f), Color.Transparent)
            )
        )
        drawPath(
            path = linePath,
            color = lineColor,
            style = Stroke(width = 3f, cap = StrokeCap.Round)
        )
    }
}

@Composable
fun FileExplorerWindow(
    currentPath: String,
    entries: List<FileSystemEntry>,
    errorMessage: String?,
    previewTitle: String?,
    previewContent: String?,
    appFilesPath: String,
    onNavigate: (String) -> Unit,
    onNavigateUp: () -> Unit,
    onOpenFilePreview: (FileSystemEntry) -> Unit,
    onClosePreview: () -> Unit,
    onOpenTerminalHere: (String) -> Unit,
    onOpenSystemFiles: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalFluentTokens.current
    val quickRoots = remember(appFilesPath) {
        listOf(
            "App" to appFilesPath,
            "/sdcard" to "/sdcard",
            "/proc" to "/proc",
            "/system" to "/system",
            "/" to "/"
        )
    }

    FluentGlassSurface(
        modifier = modifier
            .fluentWindowSize(
                portraitMaxWidth = 580.dp,
                portraitMaxHeight = 640.dp,
                portraitMinHeight = 220.dp
            )
            .testTag("file_explorer_window"),
        cornerRadius = 20.dp,
        shadowElevation = 22.dp,
        isWindowSurface = true
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            FluentWindowChrome(
                title = "File Explorer Linux",
                icon = Icons.Rounded.Folder,
                onClose = onClose,
                accentStart = Color(0xFFFFCA3A),
                accentEnd = Color(0xFFE08E00)
            )

            // Toolbar + Path bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onNavigateUp) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Folder induk",
                        tint = tokens.inkPrimary
                    )
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = tokens.subtleFill,
                    border = BorderStroke(1.dp, tokens.cardBorder),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = currentPath,
                        style = TextStyle(fontFamily = JetBrainsMonoFontFamily, fontSize = 11.5.sp, color = tokens.inkPrimary),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }
                IconButton(onClick = { onOpenTerminalHere(currentPath) }) {
                    Icon(
                        imageVector = Icons.Rounded.Terminal,
                        contentDescription = "Buka terminal di direktori ini",
                        tint = tokens.accent
                    )
                }
            }

            // Quick root chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                quickRoots.forEach { (label, path) ->
                    val active = currentPath == path
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (active) tokens.accent.copy(alpha = 0.22f) else tokens.subtleFill,
                        border = BorderStroke(1.dp, if (active) tokens.accent else tokens.cardBorder),
                        modifier = Modifier.clickable { onNavigate(path) }
                    ) {
                        Text(
                            text = label,
                            style = TextStyle(fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp, color = tokens.inkPrimary),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            HorizontalDivider(color = tokens.cardBorder)

            if (previewTitle != null && previewContent != null) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = previewTitle,
                            style = MaterialTheme.typography.titleSmall,
                            color = tokens.inkPrimary
                        )
                        OutlinedButton(onClick = onClosePreview) {
                            Text("Tutup")
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    SelectionContainer(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(TerminalBg)
                            .verticalScroll(rememberScrollState())
                            .padding(12.dp)
                    ) {
                        Text(
                            text = previewContent,
                            style = TextStyle(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 11.sp,
                                lineHeight = 16.sp,
                                color = TerminalText
                            )
                        )
                    }
                }
            } else if (errorMessage != null) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = FluentDanger
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { onOpenTerminalHere(currentPath) }) {
                            Text("Buka Terminal")
                        }
                        OutlinedButton(onClick = onOpenSystemFiles) {
                            Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("File Sistem")
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    if (entries.isEmpty()) {
                        item {
                            Text(
                                text = "Folder kosong.",
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.inkSecondary,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                    items(entries, key = { it.path }) { entry ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    if (entry.isDirectory) onNavigate(entry.path) else onOpenFilePreview(entry)
                                }
                                .padding(horizontal = 10.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(
                                        if (entry.isDirectory) Color(0x33FFCA3A) else tokens.subtleFill
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (entry.isDirectory) Icons.Rounded.Folder else Icons.Outlined.Description,
                                    contentDescription = null,
                                    tint = if (entry.isDirectory) Color(0xFFFFCA3A) else tokens.accent,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = entry.name,
                                    style = TextStyle(fontFamily = JetBrainsMonoFontFamily, fontSize = 12.sp, color = tokens.inkPrimary),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = buildString {
                                        append(if (entry.isDirectory) "DIR" else SystemIntegrationHelper.formatBytes(entry.sizeBytes))
                                        append(" • ")
                                        append(if (entry.canRead) "r" else "-")
                                        append(if (entry.canWrite) "w" else "-")
                                    },
                                    style = TextStyle(fontFamily = JetBrainsMonoFontFamily, fontSize = 10.sp, color = tokens.inkSecondary)
                                )
                            }
                            if (entry.isDirectory) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(tokens.accent.copy(alpha = 0.5f))
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
