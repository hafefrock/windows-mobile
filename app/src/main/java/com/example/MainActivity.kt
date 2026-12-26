package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.ActiveFlyout
import com.example.data.ActiveWindow
import com.example.data.AppsLoadState
import com.example.data.LinuxDistro
import com.example.data.PtyNative
import com.example.data.ThemePreference
import com.example.data.WallpaperOption
import com.example.ui.LauncherViewModel
import com.example.ui.screens.AppManagerWindow
import com.example.ui.screens.CalendarFlyout
import com.example.ui.screens.DesktopContextFlyout
import com.example.ui.screens.DesktopWindowHost
import com.example.ui.screens.DesktopWorkspace
import com.example.ui.screens.FileExplorerWindow
import com.example.ui.screens.LinuxRootfsWindow
import com.example.ui.screens.LinuxSeamlessWindows
import com.example.ui.screens.PermissionsHubWindow
import com.example.ui.screens.PersonalizationWindow
import com.example.ui.screens.PowerMenuFlyout
import com.example.ui.screens.PtyTerminalWindow
import com.example.ui.screens.QuickSettingsFlyout
import com.example.ui.screens.StartMenuFlyout
import com.example.ui.screens.TaskManagerWindow
import com.example.ui.screens.TaskbarBar
import com.example.ui.screens.TerminalWindow
import com.example.ui.screens.ThisPcWindow
import com.example.ui.screens.WidgetsFlyout
import com.example.ui.theme.FluentTheme
import com.example.ui.theme.LocalFluentTokens
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {

    private val viewModel: LauncherViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            ),
            navigationBarStyle = SystemBarStyle.auto(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            )
        )
        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            val lightWallpaper = state.settings.wallpaperOption == WallpaperOption.BLOOM_BLUE

            FluentTheme(
                themePreference = state.settings.themePreference,
                accentOption = state.settings.accentOption,
                glassOpacityPercent = state.settings.glassOpacityPercent,
                lightWallpaperActive = lightWallpaper
            ) {
                FluentLauncherRoot(
                    viewModel = viewModel,
                    onRequestDefaultLauncher = { intent ->
                        runCatching { startActivity(intent) }
                            .onFailure { viewModel.systemHelper.openHomeSettings() }
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_HOME)) {
            viewModel.handleHomePressed()
        }
    }
}

@Composable
private fun FluentLauncherRoot(
    viewModel: LauncherViewModel,
    onRequestDefaultLauncher: (Intent) -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val tokens = LocalFluentTokens.current
    val snackbarHostState = remember { SnackbarHostState() }
    val lifecycleOwner = LocalLifecycleOwner.current

    val roleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.refreshSystemSnapshot()
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.handleCustomWallpaperPicked(uri)
        }
    }

    var pendingImportDistro by remember { mutableStateOf(LinuxDistro.UBUNTU) }
    val rootfsArchivePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importLocalRootfs(uri, pendingImportDistro)
        }
    }

    val prootBinaryPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importProotBinary(uri)
        }
    }

    // Android 13+: minta POST_NOTIFICATIONS sebelum menyalakan penjaga sesi. Layanan tetap dinyalakan
    // apa pun jawabannya (bila ditolak, notifikasi foreground service saja yang tidak tampil).
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        viewModel.toggleKeepAlive()
    }

    // Terminal: default memakai jendela PTY (Android sh). "Klasik" = mode satu-perintah lama,
    // dibutuhkan untuk distro PRoot sampai PTY untuk distro tersedia. Direset saat jendela ditutup.
    var terminalClassic by remember { mutableStateOf(false) }
    var pendingPtyCommand by remember { mutableStateOf<String?>(null) }

    val triggerDefaultLauncherFlow: () -> Unit = {
        val intent = viewModel.buildDefaultLauncherIntent()
        runCatching { roleLauncher.launch(intent) }
            .onFailure { onRequestDefaultLauncher(intent) }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshSystemSnapshot()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Live ticking clock
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            nowMillis = System.currentTimeMillis()
            val delayMs = 60_000L - (nowMillis % 60_000L)
            delay(delayMs.coerceIn(1_000L, 60_000L))
        }
    }

    val idLocale = remember { Locale.forLanguageTag("id-ID") }
    val timeText = remember(nowMillis) {
        SimpleDateFormat("HH:mm", idLocale).format(Date(nowMillis))
    }
    val shortDateText = remember(nowMillis) {
        SimpleDateFormat("dd/MM/yy", idLocale).format(Date(nowMillis))
    }
    val desktopDateText = remember(nowMillis) {
        SimpleDateFormat("EEEE, d MMMM yyyy", idLocale).format(Date(nowMillis))
    }

    LaunchedEffect(state.toastMessage) {
        val msg = state.toastMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.consumeToast()
    }

    // Back button closes active flyouts or windows; stays on desktop like a true HOME launcher
    BackHandler(enabled = state.activeFlyout != ActiveFlyout.NONE || state.activeWindow != ActiveWindow.NONE) {
        if (state.activeFlyout != ActiveFlyout.NONE) {
            viewModel.dismissOverlays()
        } else {
            viewModel.closeWindow()
        }
    }

    val allApps = remember(state.appsState) {
        (state.appsState as? AppsLoadState.Ready)?.apps.orEmpty()
    }
    val appByPkg = remember(allApps) { allApps.associateBy { it.packageName } }

    val pinnedTaskbarApps = remember(state.settings.pinnedTaskbarPackages, appByPkg, allApps) {
        val mapped = state.settings.pinnedTaskbarPackages.mapNotNull { appByPkg[it] }
        if (mapped.isNotEmpty()) mapped else allApps.take(3)
    }
    val pinnedStartApps = remember(state.settings.pinnedStartPackages, appByPkg, state.settings.hiddenPackages) {
        state.settings.pinnedStartPackages
            .filter { it !in state.settings.hiddenPackages }
            .mapNotNull { appByPkg[it] }
    }
    val desktopApps = remember(state.settings.pinnedDesktopPackages, appByPkg, state.settings.hiddenPackages) {
        state.settings.pinnedDesktopPackages
            .filter { it !in state.settings.hiddenPackages }
            .mapNotNull { appByPkg[it] }
    }
    val recentApps = remember(
        state.settings.recentPackages,
        state.usageRecentPackages,
        appByPkg,
        state.settings.hiddenPackages
    ) {
        (state.usageRecentPackages + state.settings.recentPackages)
            .distinct()
            .filter { it !in state.settings.hiddenPackages }
            .mapNotNull { appByPkg[it] }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isDesktopLandscape = maxWidth > maxHeight
        val taskbarClearanceDp = if (isDesktopLandscape) 54.dp else 68.dp
        // Wallpaper layer (full edge-to-edge bleed)
        val wallpaperOption = state.settings.wallpaperOption
        if (wallpaperOption == WallpaperOption.CUSTOM && state.customWallpaperBitmap != null) {
            Image(
                bitmap = state.customWallpaperBitmap!!,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            val resId = when (wallpaperOption) {
                WallpaperOption.BLOOM_BLUE -> R.drawable.img_bloom_blue
                WallpaperOption.BLOOM_DARK -> R.drawable.img_bloom_dark
                WallpaperOption.BLOOM_SUNSET -> R.drawable.img_bloom_sunset
                WallpaperOption.BLOOM_AURORA -> R.drawable.img_bloom_aurora
                WallpaperOption.CUSTOM -> if (state.settings.themePreference == ThemePreference.LIGHT) {
                    R.drawable.img_bloom_blue
                } else {
                    R.drawable.img_bloom_dark
                }
            }
            Image(
                painter = painterResource(id = resId),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }

        // Subtle scrim for legibility over bright wallpapers in dark theme
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    if (wallpaperOption == WallpaperOption.BLOOM_BLUE) {
                        Color.White.copy(alpha = 0.04f)
                    } else {
                        Color.Black.copy(alpha = 0.14f)
                    }
                )
        )

        // Desktop workspace respects top status bar
        DesktopWorkspace(
            timeText = timeText,
            dateText = desktopDateText,
            systemStatus = state.systemStatus,
            settings = state.settings,
            desktopApps = desktopApps,
            onClockClick = { viewModel.toggleFlyout(ActiveFlyout.CALENDAR) },
            onSetDefaultLauncher = triggerDefaultLauncherFlow,
            onDismissDefaultBanner = { viewModel.dismissDefaultPrompt() },
            onOpenThisPc = { viewModel.openWindow(ActiveWindow.THIS_PC) },
            onOpenUbuntu = { viewModel.openWindow(ActiveWindow.LINUX_MANAGER) },
            onOpenTerminal = { viewModel.openWindow(ActiveWindow.TERMINAL) },
            onOpenTaskManager = { viewModel.openWindow(ActiveWindow.TASK_MANAGER) },
            onOpenPersonalization = { viewModel.openWindow(ActiveWindow.PERSONALIZATION) },
            onOpenSystemSettings = { viewModel.systemHelper.openSystemSettings() },
            onOpenFiles = { viewModel.openWindow(ActiveWindow.FILE_EXPLORER) },
            onOpenStore = { viewModel.systemHelper.openAppStore() },
            onOpenAppManager = { viewModel.openWindow(ActiveWindow.APP_MANAGER) },
            onLaunchApp = { viewModel.launchApp(it) },
            onTogglePinTaskbar = { viewModel.togglePinTaskbar(it) },
            onTogglePinStart = { viewModel.togglePinStart(it) },
            onTogglePinDesktop = { viewModel.togglePinDesktop(it) },
            onOpenAppInfo = { viewModel.systemHelper.openAppInfo(it) },
            onHideApp = { viewModel.toggleHidden(it) },
            onUninstallApp = { viewModel.systemHelper.uninstallApp(it) },
            onDesktopLongPress = { viewModel.toggleFlyout(ActiveFlyout.DESKTOP_MENU) },
            onDesktopTap = { viewModel.dismissOverlays() },
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
        )

        if (state.appsState is AppsLoadState.Loading) {
            Surface(
                shape = androidx.compose.foundation.shape.CircleShape,
                color = tokens.micaBase,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(16.dp)
            ) {
                CircularProgressIndicator(
                    color = tokens.accent,
                    modifier = Modifier.padding(14.dp)
                )
            }
        }

        // Window content renderer shared between Portrait single-window and Landscape multi-window PC mode
        val renderWindow: @Composable (ActiveWindow) -> Unit = { windowType ->
            when (windowType) {
                ActiveWindow.THIS_PC -> ThisPcWindow(
                    systemStatus = state.systemStatus,
                    installedAppCount = allApps.size,
                    onClose = { viewModel.closeWindow(windowType) },
                    onOpenFiles = { viewModel.openWindow(ActiveWindow.FILE_EXPLORER) },
                    onOpenSystemSettings = { viewModel.systemHelper.openSystemSettings() },
                    onSetDefaultLauncher = triggerDefaultLauncherFlow
                )
                ActiveWindow.TERMINAL -> if (
                    !terminalClassic &&
                    PtyNative.isAvailable &&
                    state.activeTerminalDistro == LinuxDistro.ANDROID_SH
                ) {
                    PtyTerminalWindow(
                        homeDir = viewModel.kernelBridge.defaultHomeDir,
                        onOpenClassic = { terminalClassic = true },
                        onClose = { viewModel.closeWindow(windowType) },
                        initialCommand = pendingPtyCommand,
                        onInitialCommandConsumed = { pendingPtyCommand = null }
                    )
                } else {
                    TerminalWindow(
                        entries = state.terminalEntries,
                        activeDistro = state.activeTerminalDistro,
                        cwd = state.terminalCwd,
                        userLabel = if (state.activeTerminalDistro == LinuxDistro.ANDROID_SH) {
                            state.kernelSnapshot.userName
                        } else "root",
                        kernelRelease = state.kernelSnapshot.kernelRelease.ifEmpty { state.systemStatus.deviceDetails.kernelVersion },
                        ubuntuInstalled = state.rootfsEnv.ubuntuStatus.installed,
                        alpineInstalled = state.rootfsEnv.alpineStatus.installed,
                        isRunning = state.terminalRunning,
                        onSelectDistro = {
                            terminalClassic = true
                            viewModel.selectTerminalDistro(it)
                        },
                        onOpenLinuxManager = { viewModel.openWindow(ActiveWindow.LINUX_MANAGER) },
                        onRunCommand = { viewModel.runTerminalCommand(it) },
                        onStopCommand = { viewModel.stopTerminalCommand() },
                        onClear = { viewModel.clearTerminal() },
                        onClose = {
                            terminalClassic = false
                            viewModel.closeWindow(windowType)
                        }
                    )
                }
                ActiveWindow.LINUX_MANAGER -> LinuxRootfsWindow(
                    env = state.rootfsEnv,
                    onRefresh = { viewModel.refreshRootfsEnvironment() },
                    onDownloadDistro = { viewModel.downloadDistro(it) },
                    onImportArchive = { distro ->
                        pendingImportDistro = distro
                        rootfsArchivePicker.launch(arrayOf("application/gzip", "application/x-gzip", "application/x-tar", "*/*"))
                    },
                    onRemoveDistro = { viewModel.removeDistro(it) },
                    onImportProot = { prootBinaryPicker.launch(arrayOf("*/*")) },
                    onCancelOperation = { viewModel.cancelRootfsOperation() },
                    onOpenTerminalDistro = {
                        terminalClassic = true
                        viewModel.openTerminalWithDistro(it)
                    },
                    onExploreRootfs = { viewModel.exploreRootfsAt(it) },
                    onLaunchAvfTerminal = { viewModel.launchAvfTerminal() },
                    onToggleKeepAlive = {
                        if (viewModel.shouldAskNotificationPermission()) {
                            notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            viewModel.toggleKeepAlive()
                        }
                    },
                    onApplyPhantomFix = { viewModel.applyPhantomFix() },
                    onCopyAdbCommand = { viewModel.copyAdbCommand(it) },
                    onOpenTerminalCommand = { cmd ->
                        terminalClassic = false
                        pendingPtyCommand = cmd
                        viewModel.selectTerminalDistro(LinuxDistro.ANDROID_SH)
                        viewModel.openWindow(ActiveWindow.TERMINAL)
                    },
                    onClose = { viewModel.closeWindow(windowType) }
                )
                ActiveWindow.TASK_MANAGER -> TaskManagerWindow(
                    snapshot = state.kernelSnapshot,
                    ramHistory = state.ramHistory,
                    loadHistory = state.loadHistory,
                    onRefresh = { viewModel.refreshKernelSnapshot() },
                    onOpenTerminal = { viewModel.openWindow(ActiveWindow.TERMINAL) },
                    onClose = { viewModel.closeWindow(windowType) }
                )
                ActiveWindow.FILE_EXPLORER -> FileExplorerWindow(
                    currentPath = state.explorerPath,
                    entries = state.explorerEntries,
                    errorMessage = state.explorerError,
                    previewTitle = state.explorerPreviewTitle,
                    previewContent = state.explorerPreviewContent,
                    appFilesPath = viewModel.kernelBridge.defaultHomeDir,
                    onNavigate = { viewModel.navigateExplorer(it) },
                    onNavigateUp = { viewModel.navigateExplorerUp() },
                    onOpenFilePreview = { viewModel.previewExplorerFile(it) },
                    onClosePreview = { viewModel.closeExplorerPreview() },
                    onOpenTerminalHere = { viewModel.openTerminalAt(it) },
                    onOpenSystemFiles = { viewModel.systemHelper.openSystemFiles() },
                    onClose = { viewModel.closeWindow(windowType) }
                )
                ActiveWindow.PERSONALIZATION -> PersonalizationWindow(
                    settings = state.settings,
                    systemStatus = state.systemStatus,
                    customWallpaperBitmap = state.customWallpaperBitmap,
                    onClose = { viewModel.closeWindow(windowType) },
                    onSetTheme = { viewModel.setTheme(it) },
                    onSetAccent = { viewModel.setAccent(it) },
                    onSetWallpaper = { viewModel.setWallpaper(it) },
                    onPickCustomWallpaper = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    onApplySystemWallpaper = { viewModel.applyCurrentWallpaperToSystem() },
                    onSetTaskbarAlignment = { viewModel.setTaskbarAlignment(it) },
                    onSetIconSize = { viewModel.setIconSize(it) },
                    onSetShowSearch = { viewModel.setShowTaskbarSearch(it) },
                    onSetShowSystemIcons = { viewModel.setShowDesktopSystemIcons(it) },
                    onSetGlassOpacity = { viewModel.setGlassOpacity(it) },
                    onSetDefaultLauncher = triggerDefaultLauncherFlow
                )
                ActiveWindow.PERMISSIONS -> PermissionsHubWindow(
                    permissions = state.specialPermissions,
                    privilegeBridge = state.privilegeBridge,
                    isDefaultLauncher = state.systemStatus.isDefaultLauncher,
                    onRequestPermission = { viewModel.requestSpecialPermission(it) },
                    onOpenAccessibilitySettings = { viewModel.openAccessibilitySettings() },
                    onSetDefaultLauncher = triggerDefaultLauncherFlow,
                    onCopyAdbGrantScript = { viewModel.copyAdbGrantScript() },
                    onCopyAdbProotPush = { viewModel.copyAdbProotCommand() },
                    onGrantAllViaRoot = { viewModel.grantAllPermissionsViaRoot() },
                    onOpenDeveloperSettings = { viewModel.openDeveloperSettings() },
                    onOpenShizuku = { viewModel.openShizukuApp() },
                    onRefresh = {
                        viewModel.refreshSystemSnapshot()
                        viewModel.showToast("Status izin diperbarui")
                    },
                    onClose = { viewModel.closeWindow(windowType) }
                )
                ActiveWindow.APP_MANAGER -> AppManagerWindow(
                    allApps = allApps,
                    hiddenPackages = state.settings.hiddenPackages,
                    onClose = { viewModel.closeWindow(windowType) },
                    onUnhideApp = { viewModel.toggleHidden(it) },
                    onOpenAppInfo = { viewModel.systemHelper.openAppInfo(it) },
                    onUninstallApp = { viewModel.systemHelper.uninstallApp(it) }
                )
                ActiveWindow.NONE -> Unit
            }
        }

        if (isDesktopLandscape) {
            // Full Windows 11 multi-window desktop layer (above desktop icons, below taskbar & flyouts)
            DesktopWindowHost(
                openWindows = state.openWindows,
                focusedWindow = state.activeWindow,
                onFocusWindow = { viewModel.focusWindow(it) },
                onMinimizeWindow = { viewModel.minimizeWindow(it) },
                onToggleMaximizeWindow = { viewModel.toggleMaximizeWindow(it) },
                onSnapWindow = { win, mode -> viewModel.snapWindow(win, mode) },
                onMoveWindowBy = { win, dx, dy, maxX, maxY ->
                    viewModel.moveWindowBy(win, dx, dy, maxX, maxY)
                },
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only(
                            WindowInsetsSides.Top + WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal
                        )
                    )
                    .padding(bottom = 48.dp),
                windowContent = renderWindow
            )
        } else {
            // Portrait single floating window (unchanged)
            AnimatedVisibility(
                visible = state.activeWindow != ActiveWindow.NONE && state.activeFlyout == ActiveFlyout.NONE,
                enter = fadeIn() + scaleIn(initialScale = 0.94f),
                exit = fadeOut() + scaleOut(targetScale = 0.96f),
                modifier = Modifier
                    .align(Alignment.Center)
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only(
                            WindowInsetsSides.Top + WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal
                        )
                    )
                    .padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 68.dp)
            ) {
                renderWindow(state.activeWindow)
            }

            // Jendela aplikasi Linux di mode potret: tampil saat tidak ada jendela Windows Mobile yang aktif.
            if (state.activeWindow == ActiveWindow.NONE) {
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(
                            WindowInsets.safeDrawing.only(
                                WindowInsetsSides.Top + WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal
                            )
                        )
                        .padding(bottom = 68.dp)
                ) {
                    LinuxSeamlessWindows(
                        workWidth = maxWidth,
                        workHeight = maxHeight,
                        focusedAndroidWindow = state.activeWindow
                    )
                }
            }
        }

        // Scrim tap catcher when any flyout is open
        if (state.activeFlyout != ActiveFlyout.NONE) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.22f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { viewModel.dismissOverlays() }
                    )
            )
        }

        // Floating flyouts anchored smoothly above the Taskbar
        AnimatedVisibility(
            visible = state.activeFlyout != ActiveFlyout.NONE,
            enter = slideInVertically(initialOffsetY = { it / 5 }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it / 5 }) + fadeOut(),
            modifier = Modifier
                .align(
                    when (state.activeFlyout) {
                        ActiveFlyout.QUICK_SETTINGS,
                        ActiveFlyout.CALENDAR,
                        ActiveFlyout.POWER_MENU -> Alignment.BottomEnd
                        ActiveFlyout.WIDGETS -> Alignment.BottomStart
                        else -> Alignment.BottomCenter
                    }
                )
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(
                        WindowInsetsSides.Top + WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal
                    )
                )
                .padding(start = 12.dp, end = 12.dp, bottom = taskbarClearanceDp, top = 8.dp)
        ) {
            when (state.activeFlyout) {
                ActiveFlyout.START, ActiveFlyout.SEARCH -> StartMenuFlyout(
                    allApps = allApps,
                    pinnedApps = pinnedStartApps,
                    recentApps = recentApps,
                    settings = state.settings,
                    systemStatus = state.systemStatus,
                    searchQuery = state.searchQuery,
                    showAllAppsInitial = state.activeFlyout == ActiveFlyout.SEARCH,
                    onSearchQueryChange = { viewModel.updateSearchQuery(it) },
                    onLaunchApp = { viewModel.launchApp(it) },
                    onWebSearch = {
                        viewModel.dismissOverlays()
                        viewModel.systemHelper.openWebSearch(it)
                    },
                    onTogglePinTaskbar = { viewModel.togglePinTaskbar(it) },
                    onTogglePinStart = { viewModel.togglePinStart(it) },
                    onTogglePinDesktop = { viewModel.togglePinDesktop(it) },
                    onOpenAppInfo = { viewModel.systemHelper.openAppInfo(it) },
                    onHideApp = { viewModel.toggleHidden(it) },
                    onUninstallApp = { viewModel.systemHelper.uninstallApp(it) },
                    onOpenThisPc = { viewModel.openWindow(ActiveWindow.THIS_PC) },
                    onOpenPowerMenu = { viewModel.toggleFlyout(ActiveFlyout.POWER_MENU) },
                    isDesktopLandscape = isDesktopLandscape,
                    onOpenUbuntu = { viewModel.openWindow(ActiveWindow.LINUX_MANAGER) },
                    onOpenTerminal = { viewModel.openWindow(ActiveWindow.TERMINAL) },
                    onOpenFiles = { viewModel.openWindow(ActiveWindow.FILE_EXPLORER) },
                    onOpenSettings = { viewModel.systemHelper.openSystemSettings() }
                )
                ActiveFlyout.QUICK_SETTINGS -> QuickSettingsFlyout(
                    systemStatus = state.systemStatus,
                    settings = state.settings,
                    onVolumeChange = { viewModel.setMediaVolume(it) },
                    onBrightnessChange = { viewModel.setScreenBrightness(it) },
                    onToggleMute = { viewModel.toggleMute() },
                    onOpenInternet = { viewModel.systemHelper.openInternetPanel() },
                    onOpenBluetooth = { viewModel.systemHelper.openBluetoothSettings() },
                    onOpenAirplane = { viewModel.systemHelper.openAirplaneSettings() },
                    onOpenLocation = { viewModel.systemHelper.openLocationSettings() },
                    onOpenDisplay = { viewModel.systemHelper.openDisplaySettings() },
                    onOpenBatterySaver = { viewModel.systemHelper.openBatterySaverSettings() },
                    onOpenSystemSettings = { viewModel.systemHelper.openSystemSettings() },
                    onOpenPermissionsHub = { viewModel.openWindow(ActiveWindow.PERMISSIONS) },
                    onOpenVolumePanel = { viewModel.systemHelper.openVolumePanel() },
                    onToggleTheme = { viewModel.toggleThemeQuick() }
                )
                ActiveFlyout.CALENDAR -> CalendarFlyout(
                    fullDateLabel = desktopDateText,
                    onOpenNotificationPanel = { viewModel.openNotificationPanel() },
                    onOpenNotificationSettings = { viewModel.systemHelper.openNotificationSettings() }
                )
                ActiveFlyout.WIDGETS -> WidgetsFlyout(
                    timeText = timeText,
                    dateText = desktopDateText,
                    systemStatus = state.systemStatus,
                    onOpenThisPc = { viewModel.openWindow(ActiveWindow.THIS_PC) },
                    onOpenDialer = {
                        viewModel.dismissOverlays()
                        viewModel.systemHelper.openDialer()
                    },
                    onOpenFiles = {
                        viewModel.openWindow(ActiveWindow.FILE_EXPLORER)
                    },
                    onOpenStore = {
                        viewModel.dismissOverlays()
                        viewModel.systemHelper.openAppStore()
                    },
                    onOpenSettings = {
                        viewModel.openWindow(ActiveWindow.PERMISSIONS)
                    }
                )
                ActiveFlyout.POWER_MENU -> PowerMenuFlyout(
                    isDefaultLauncher = state.systemStatus.isDefaultLauncher,
                    isAccessibilityEnabled = state.privilegeBridge.isAccessibilityEnabled,
                    onLockScreen = { viewModel.lockScreen() },
                    onTakeScreenshot = { viewModel.takeScreenshot() },
                    onOpenRecents = { viewModel.openRecents() },
                    onOpenPowerDialog = { viewModel.openPowerDialog() },
                    onSetDefaultLauncher = {
                        viewModel.dismissOverlays()
                        triggerDefaultLauncherFlow()
                    },
                    onOpenPermissionsHub = { viewModel.openWindow(ActiveWindow.PERMISSIONS) },
                    onOpenNotificationPanel = { viewModel.openNotificationPanel() },
                    onOpenSystemSettings = {
                        viewModel.dismissOverlays()
                        viewModel.systemHelper.openSystemSettings()
                    },
                    onRefreshApps = {
                        viewModel.dismissOverlays()
                        viewModel.reloadApps()
                        viewModel.showToast("Daftar aplikasi diperbarui")
                    }
                )
                ActiveFlyout.DESKTOP_MENU -> DesktopContextFlyout(
                    isDefaultLauncher = state.systemStatus.isDefaultLauncher,
                    onOpenPersonalization = { viewModel.openWindow(ActiveWindow.PERSONALIZATION) },
                    onPickWallpaper = {
                        viewModel.dismissOverlays()
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    onOpenThisPc = { viewModel.openWindow(ActiveWindow.THIS_PC) },
                    onRefreshApps = {
                        viewModel.dismissOverlays()
                        viewModel.reloadApps()
                        viewModel.refreshSystemSnapshot()
                        viewModel.showToast("Desktop disegarkan")
                    },
                    onOpenSystemSettings = {
                        viewModel.dismissOverlays()
                        viewModel.systemHelper.openSystemSettings()
                    },
                    onSetDefaultLauncher = {
                        viewModel.dismissOverlays()
                        triggerDefaultLauncherFlow()
                    },
                    isDesktopLandscape = isDesktopLandscape,
                    onOpenTerminal = { viewModel.openWindow(ActiveWindow.TERMINAL) },
                    onOpenFiles = { viewModel.openWindow(ActiveWindow.FILE_EXPLORER) },
                    onShowDesktop = { viewModel.toggleShowDesktop() }
                )
                ActiveFlyout.NONE -> Unit
            }
        }

        // Snackbar feedback above taskbar
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(bottom = if (isDesktopLandscape) 56.dp else 72.dp, start = 16.dp, end = 16.dp)
        )

        // Authentic bottom Windows Mobile Taskbar (sleek 48dp desktop PC bar in landscape, full mobile bar in portrait)
        TaskbarBar(
            timeText = timeText,
            shortDateText = shortDateText,
            systemStatus = state.systemStatus,
            settings = state.settings,
            pinnedTaskbarApps = pinnedTaskbarApps,
            activeFlyout = state.activeFlyout,
            onStartClick = { viewModel.toggleFlyout(ActiveFlyout.START) },
            onSearchClick = { viewModel.toggleFlyout(ActiveFlyout.SEARCH) },
            onWidgetsClick = { viewModel.toggleFlyout(ActiveFlyout.WIDGETS) },
            onQuickSettingsClick = { viewModel.toggleFlyout(ActiveFlyout.QUICK_SETTINGS) },
            onCalendarClick = { viewModel.toggleFlyout(ActiveFlyout.CALENDAR) },
            onLaunchApp = { viewModel.launchApp(it) },
            onTogglePinTaskbar = { viewModel.togglePinTaskbar(it) },
            onTogglePinStart = { viewModel.togglePinStart(it) },
            onTogglePinDesktop = { viewModel.togglePinDesktop(it) },
            onOpenAppInfo = { viewModel.systemHelper.openAppInfo(it) },
            onHideApp = { viewModel.toggleHidden(it) },
            onUninstallApp = { viewModel.systemHelper.uninstallApp(it) },
            isDesktopLandscape = isDesktopLandscape,
            openWindows = state.openWindows,
            focusedWindow = state.activeWindow,
            onFocusOrToggleWindow = { viewModel.focusOrToggleWindow(it) },
            onShowDesktopClick = { viewModel.toggleShowDesktop() },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
        )
    }
}
