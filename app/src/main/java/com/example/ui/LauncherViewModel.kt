package com.example.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.data.AccentOption
import com.example.data.ActiveFlyout
import com.example.data.ActiveWindow
import com.example.data.AppsLoadState
import com.example.data.DesktopWindowState
import com.example.data.FileSystemEntry
import com.example.data.IconSizePreference
import com.example.data.InstalledApp
import com.example.data.LauncherPreferencesRepository
import com.example.data.LauncherSettings
import com.example.data.LinuxDistro
import com.example.data.LinuxKernelBridge
import com.example.data.LinuxKernelSnapshot
import com.example.data.LinuxRootfsManager
import com.example.data.PhantomProcessGuard
import com.example.data.ElevatedModeManager
import com.example.data.PrivilegeBridge
import com.example.data.PrivilegeBridgeState
import com.example.data.RootfsEnvironmentState
import com.example.data.SpecialPermissionStatus
import com.example.data.SpecialPermissionType
import com.example.data.SpecialPermissionsManager
import com.example.data.SystemIntegrationHelper
import com.example.data.SystemStatus
import com.example.data.TaskbarAlignment
import com.example.data.TerminalEntry
import com.example.data.ThemePreference
import com.example.data.WallpaperOption
import com.example.data.WindowSnapMode
import com.example.service.FluentAccessibilityService
import com.example.service.SessionKeepAliveService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class LauncherUiState(
    val appsState: AppsLoadState = AppsLoadState.Loading,
    val settings: LauncherSettings = LauncherSettings(),
    val systemStatus: SystemStatus = SystemStatus(),
    val customWallpaperBitmap: ImageBitmap? = null,
    val activeFlyout: ActiveFlyout = ActiveFlyout.NONE,
    val activeWindow: ActiveWindow = ActiveWindow.NONE,
    val openWindows: List<DesktopWindowState> = emptyList(),
    val searchQuery: String = "",
    val toastMessage: String? = null,
    val kernelSnapshot: LinuxKernelSnapshot = LinuxKernelSnapshot(),
    val ramHistory: List<Float> = emptyList(),
    val loadHistory: List<Float> = emptyList(),
    val terminalEntries: List<TerminalEntry> = emptyList(),
    val terminalCwd: String = "/",
    val terminalRunning: Boolean = false,
    val explorerPath: String = "/",
    val explorerEntries: List<FileSystemEntry> = emptyList(),
    val explorerError: String? = null,
    val explorerPreviewTitle: String? = null,
    val explorerPreviewContent: String? = null,
    val activeTerminalDistro: LinuxDistro = LinuxDistro.ANDROID_SH,
    val rootfsEnv: RootfsEnvironmentState = RootfsEnvironmentState(),
    val specialPermissions: List<SpecialPermissionStatus> = emptyList(),
    val usageRecentPackages: List<String> = emptyList(),
    val privilegeBridge: PrivilegeBridgeState = PrivilegeBridgeState()
)

class LauncherViewModel(application: Application) : AndroidViewModel(application) {

    val systemHelper = SystemIntegrationHelper(application.applicationContext)
    val kernelBridge = LinuxKernelBridge(application.applicationContext)
    val rootfsManager = LinuxRootfsManager(application.applicationContext)
    val permissionsManager = SpecialPermissionsManager(application.applicationContext)
    val privilegeBridge = PrivilegeBridge(application.applicationContext)
    private val preferences = LauncherPreferencesRepository(application.applicationContext)

    private val _uiState = MutableStateFlow(
        LauncherUiState(
            terminalCwd = kernelBridge.defaultHomeDir,
            explorerPath = kernelBridge.defaultHomeDir
        )
    )
    val uiState: StateFlow<LauncherUiState> = _uiState.asStateFlow()

    private var initialSeedsApplied = false
    private var terminalEntrySeq = 1L
    private var windowZSeq = 1L
    private var monitorJob: Job? = null
    private var rootfsJob: Job? = null

    init {
        refreshSystemSnapshot()
        refreshKernelSnapshot()
        refreshRootfsEnvironment()
        seedTerminalWelcome()
        observeSettings()
        observeBattery()
        observeNetwork()
        observePackages()
        reloadApps()
    }

    private fun seedTerminalWelcome() {
        val welcome = TerminalEntry(
            id = terminalEntrySeq++,
            cwd = kernelBridge.defaultHomeDir,
            command = "",
            output = "Windows Mobile Shell — Kernel Linux Asli Android (/system/bin/sh)\nTidak memerlukan Termux. Ketik 'help' atau tekan chip perintah di bawah."
        )
        _uiState.update { it.copy(terminalEntries = listOf(welcome)) }
    }

    private fun observeSettings() {
        viewModelScope.launch {
            preferences.settingsFlow.collect { settings ->
                val currentPath = _uiState.value.settings.customWallpaperPath
                _uiState.update { it.copy(settings = settings) }
                if (settings.customWallpaperPath != null && settings.customWallpaperPath != currentPath) {
                    val bmp = systemHelper.loadCustomWallpaperBitmap(settings.customWallpaperPath)
                    _uiState.update { it.copy(customWallpaperBitmap = bmp) }
                }
            }
        }
    }

    private fun observeBattery() {
        viewModelScope.launch {
            systemHelper.observeBatteryChanges().collect { battery ->
                _uiState.update { state ->
                    state.copy(
                        systemStatus = state.systemStatus.copy(
                            batteryLevel = battery.batteryLevel,
                            isCharging = battery.isCharging,
                            batteryTempC = battery.batteryTempC,
                            batteryHealthLabel = battery.batteryHealthLabel
                        )
                    )
                }
            }
        }
    }

    private fun observeNetwork() {
        viewModelScope.launch {
            systemHelper.observeNetworkStatus().collect { (wifi, cell, label) ->
                _uiState.update { state ->
                    state.copy(
                        systemStatus = state.systemStatus.copy(
                            isWifiConnected = wifi,
                            isCellularConnected = cell,
                            isOffline = !wifi && !cell,
                            networkLabel = label
                        )
                    )
                }
            }
        }
    }

    private fun observePackages() {
        viewModelScope.launch {
            systemHelper.observePackageChanges().collect {
                reloadApps()
            }
        }
    }

    fun reloadApps() {
        viewModelScope.launch {
            runCatching { systemHelper.loadInstalledApps() }
                .onSuccess { apps ->
                    _uiState.update { it.copy(appsState = AppsLoadState.Ready(apps)) }
                    if (!initialSeedsApplied && apps.isNotEmpty()) {
                        initialSeedsApplied = true
                        val taskbarSeed = pickSeedPackages(apps, listOf("dial", "phone", "message", "chrome", "browser", "camera", "play"))
                        val startSeed = apps.take(12).map { it.packageName }
                        val desktopSeed = pickSeedPackages(apps, listOf("camera", "gallery", "photo", "chrome", "browser", "map", "clock", "calc"))
                        preferences.seedInitialPinsIfEmpty(taskbarSeed, startSeed, desktopSeed)
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(appsState = AppsLoadState.Error(err.localizedMessage ?: "Gagal memuat aplikasi"))
                    }
                }
        }
    }

    private fun pickSeedPackages(apps: List<InstalledApp>, hints: List<String>): List<String> {
        val chosen = mutableListOf<String>()
        hints.forEach { hint ->
            val found = apps.firstOrNull { app ->
                app.packageName !in chosen &&
                    (app.packageName.lowercase().contains(hint) || app.label.lowercase().contains(hint))
            }
            if (found != null) chosen.add(found.packageName)
        }
        return chosen
    }

    fun refreshSystemSnapshot() {
        val (vol, maxVol) = systemHelper.getVolumeState()
        val isDefault = systemHelper.isDefaultLauncher()
        val launcherName = systemHelper.currentDefaultLauncherName()
        val storage = systemHelper.readStorageInfo()
        val memory = systemHelper.readMemoryInfo()
        val details = systemHelper.readDeviceDetails()
        val canWrite = permissionsManager.canWriteSystemSettings()
        val brightness = permissionsManager.readScreenBrightness()
        val permList = permissionsManager.checkAll(isDefault)
        val usageRecents = permissionsManager.readRecentUsedPackages(6)
        val a11yOn = FluentAccessibilityService.isEnabledInSettings(getApplication())
        val privState = privilegeBridge.inspect(a11yOn)

        _uiState.update { state ->
            state.copy(
                systemStatus = state.systemStatus.copy(
                    mediaVolume = vol,
                    maxMediaVolume = maxVol,
                    isMuted = vol == 0,
                    screenBrightness = brightness,
                    canWriteSettings = canWrite,
                    isDefaultLauncher = isDefault,
                    currentLauncherName = launcherName,
                    storageInfo = storage,
                    memoryInfo = memory,
                    deviceDetails = details
                ),
                specialPermissions = permList,
                usageRecentPackages = usageRecents,
                privilegeBridge = privState
            )
        }
    }

    fun openAccessibilitySettings() {
        FluentAccessibilityService.openAccessibilitySettings(getApplication())
    }

    fun performGlobalActionOrPrompt(actionName: String, action: (FluentAccessibilityService) -> Boolean) {
        dismissOverlays()
        val svc = FluentAccessibilityService.instance
        if (svc != null && action(svc)) return
        openWindow(ActiveWindow.PERMISSIONS)
        showToast("Aktifkan Aksesibilitas Windows Mobile untuk menjalankan $actionName")
    }

    fun lockScreen() = performGlobalActionOrPrompt("Kunci Layar") { it.lockScreen() }
    fun takeScreenshot() = performGlobalActionOrPrompt("Screenshot") { it.takeScreenshot() }
    fun openRecents() = performGlobalActionOrPrompt("Recent Apps") { it.openRecents() }
    fun openPowerDialog() = performGlobalActionOrPrompt("Dialog Daya Sistem") { it.openPowerDialog() }

    fun copyAdbGrantScript() {
        privilegeBridge.copyToClipboard("ADB Grant Windows Mobile", _uiState.value.privilegeBridge.adbGrantScript)
        showToast("Perintah ADB disalin ke clipboard")
    }

    fun copyAdbProotCommand() {
        privilegeBridge.copyToClipboard("ADB Push PRoot", _uiState.value.privilegeBridge.adbProotPushCommand)
        showToast("Perintah push proot disalin ke clipboard")
    }

    fun grantAllPermissionsViaRoot() {
        viewModelScope.launch {
            privilegeBridge.grantAllViaRoot()
                .onSuccess { msg ->
                    refreshSystemSnapshot()
                    showToast(msg)
                }
                .onFailure { err ->
                    showToast(err.localizedMessage ?: "Gagal mengaktifkan izin via root")
                }
        }
    }

    fun openDeveloperSettings() = privilegeBridge.openDeveloperSettings()

    fun openShizukuApp() {
        if (!privilegeBridge.openShizukuApp()) {
            showToast("Aplikasi Shizuku tidak ditemukan")
        }
    }

    fun setScreenBrightness(value: Int) {
        if (permissionsManager.setScreenBrightness(value)) {
            _uiState.update { state ->
                state.copy(
                    systemStatus = state.systemStatus.copy(
                        screenBrightness = value.coerceIn(1, 255)
                    )
                )
            }
        } else {
            permissionsManager.openPermissionScreen(SpecialPermissionType.WRITE_SETTINGS)
            showToast("Aktifkan izin Ubah Setelan Sistem untuk mengatur kecerahan")
        }
    }

    fun requestSpecialPermission(type: SpecialPermissionType) {
        permissionsManager.openPermissionScreen(type)
    }

    fun toggleFlyout(target: ActiveFlyout) {
        _uiState.update { state ->
            val next = if (state.activeFlyout == target) ActiveFlyout.NONE else target
            state.copy(
                activeFlyout = next,
                searchQuery = if (next == ActiveFlyout.NONE) "" else state.searchQuery
            )
        }
        if (target == ActiveFlyout.QUICK_SETTINGS || target == ActiveFlyout.WIDGETS) {
            refreshSystemSnapshot()
        }
    }

    fun dismissOverlays() {
        _uiState.update {
            it.copy(
                activeFlyout = ActiveFlyout.NONE,
                searchQuery = ""
            )
        }
    }

    fun handleHomePressed() {
        stopKernelMonitorLoop()
        _uiState.update {
            it.copy(
                activeFlyout = ActiveFlyout.NONE,
                activeWindow = ActiveWindow.NONE,
                openWindows = it.openWindows.map { w -> w.copy(isMinimized = true) },
                searchQuery = ""
            )
        }
    }

    fun openWindow(window: ActiveWindow) {
        if (window == ActiveWindow.NONE) return
        refreshSystemSnapshot()
        if (window == ActiveWindow.TASK_MANAGER || window == ActiveWindow.THIS_PC) {
            refreshKernelSnapshot()
        }
        if (window == ActiveWindow.TASK_MANAGER) {
            startKernelMonitorLoop()
        }
        if (window == ActiveWindow.FILE_EXPLORER) {
            navigateExplorer(_uiState.value.explorerPath)
        }
        if (window == ActiveWindow.LINUX_MANAGER) {
            refreshRootfsEnvironment()
        }
        val nextZ = windowZSeq++
        _uiState.update { state ->
            val existing = state.openWindows.firstOrNull { it.window == window }
            val updatedList = if (existing != null) {
                state.openWindows.map { w ->
                    if (w.window == window) w.copy(isMinimized = false, zIndex = nextZ) else w
                }
            } else {
                val cascade = (state.openWindows.size % 5) * 26f
                state.openWindows + DesktopWindowState(
                    window = window,
                    isMinimized = false,
                    snapMode = WindowSnapMode.FLOATING,
                    offsetX = cascade,
                    offsetY = cascade * 0.55f,
                    zIndex = nextZ
                )
            }
            state.copy(
                activeFlyout = ActiveFlyout.NONE,
                activeWindow = window,
                openWindows = updatedList,
                searchQuery = ""
            )
        }
    }

    fun focusOrToggleWindow(window: ActiveWindow) {
        val state = _uiState.value
        val existing = state.openWindows.firstOrNull { it.window == window }
        if (existing == null) {
            openWindow(window)
            return
        }
        if (!existing.isMinimized && state.activeWindow == window && state.activeFlyout == ActiveFlyout.NONE) {
            minimizeWindow(window)
        } else {
            focusWindow(window)
        }
    }

    fun focusWindow(window: ActiveWindow) {
        val nextZ = windowZSeq++
        if (window == ActiveWindow.TASK_MANAGER) {
            startKernelMonitorLoop()
        }
        _uiState.update { state ->
            val updated = state.openWindows.map { w ->
                if (w.window == window) w.copy(isMinimized = false, zIndex = nextZ) else w
            }
            state.copy(
                activeFlyout = ActiveFlyout.NONE,
                activeWindow = window,
                openWindows = updated
            )
        }
    }

    fun minimizeWindow(window: ActiveWindow) {
        if (window == ActiveWindow.TASK_MANAGER) {
            stopKernelMonitorLoop()
        }
        _uiState.update { state ->
            val updated = state.openWindows.map { w ->
                if (w.window == window) w.copy(isMinimized = true) else w
            }
            val nextTop = updated.filter { !it.isMinimized }.maxByOrNull { it.zIndex }?.window ?: ActiveWindow.NONE
            state.copy(
                openWindows = updated,
                activeWindow = nextTop
            )
        }
    }

    fun toggleMaximizeWindow(window: ActiveWindow) {
        val nextZ = windowZSeq++
        _uiState.update { state ->
            val updated = state.openWindows.map { w ->
                if (w.window == window) {
                    val nextSnap = if (w.snapMode == WindowSnapMode.MAXIMIZED) {
                        WindowSnapMode.FLOATING
                    } else {
                        WindowSnapMode.MAXIMIZED
                    }
                    w.copy(snapMode = nextSnap, isMinimized = false, zIndex = nextZ)
                } else w
            }
            state.copy(
                openWindows = updated,
                activeWindow = window
            )
        }
    }

    fun snapWindow(window: ActiveWindow, mode: WindowSnapMode) {
        val nextZ = windowZSeq++
        _uiState.update { state ->
            val updated = state.openWindows.map { w ->
                if (w.window == window) {
                    val target = if (w.snapMode == mode && mode != WindowSnapMode.FLOATING) {
                        WindowSnapMode.FLOATING
                    } else mode
                    w.copy(snapMode = target, isMinimized = false, zIndex = nextZ)
                } else w
            }
            state.copy(
                openWindows = updated,
                activeWindow = window
            )
        }
    }

    fun moveWindowBy(window: ActiveWindow, dx: Float, dy: Float, maxAbsX: Float, maxAbsY: Float) {
        _uiState.update { state ->
            val updated = state.openWindows.map { w ->
                if (w.window == window) {
                    val restored = if (w.snapMode != WindowSnapMode.FLOATING) {
                        w.copy(snapMode = WindowSnapMode.FLOATING, offsetX = 0f, offsetY = 0f)
                    } else w
                    restored.copy(
                        offsetX = (restored.offsetX + dx).coerceIn(-maxAbsX, maxAbsX),
                        offsetY = (restored.offsetY + dy).coerceIn(-maxAbsY, maxAbsY)
                    )
                } else w
            }
            state.copy(openWindows = updated)
        }
    }

    fun toggleShowDesktop() {
        _uiState.update { state ->
            val anyVisible = state.openWindows.any { !it.isMinimized }
            if (anyVisible) {
                stopKernelMonitorLoop()
                state.copy(
                    activeFlyout = ActiveFlyout.NONE,
                    activeWindow = ActiveWindow.NONE,
                    openWindows = state.openWindows.map { it.copy(isMinimized = true) }
                )
            } else if (state.openWindows.isNotEmpty()) {
                val restored = state.openWindows.map { it.copy(isMinimized = false) }
                val top = restored.maxByOrNull { it.zIndex }?.window ?: ActiveWindow.NONE
                if (top == ActiveWindow.TASK_MANAGER) startKernelMonitorLoop()
                state.copy(
                    activeFlyout = ActiveFlyout.NONE,
                    activeWindow = top,
                    openWindows = restored
                )
            } else {
                state.copy(activeFlyout = ActiveFlyout.NONE)
            }
        }
    }

    fun closeWindow(window: ActiveWindow? = null) {
        _uiState.update { state ->
            val target = window ?: state.activeWindow
            if (target == ActiveWindow.TASK_MANAGER) {
                stopKernelMonitorLoop()
            }
            val remaining = state.openWindows.filterNot { it.window == target }
            val nextTop = remaining.filter { !it.isMinimized }.maxByOrNull { it.zIndex }?.window ?: ActiveWindow.NONE
            if (nextTop == ActiveWindow.TASK_MANAGER) startKernelMonitorLoop()
            state.copy(
                activeWindow = nextTop,
                openWindows = remaining
            )
        }
    }

    fun refreshKernelSnapshot() {
        viewModelScope.launch {
            val snap = kernelBridge.readKernelSnapshot()
            val normalizedLoad = (snap.loadAvg1m / snap.cpuCores.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
            _uiState.update { state ->
                val nextRam = (state.ramHistory + snap.memUsedFraction).takeLast(28)
                val nextLoad = (state.loadHistory + normalizedLoad).takeLast(28)
                state.copy(
                    kernelSnapshot = snap,
                    ramHistory = nextRam,
                    loadHistory = nextLoad
                )
            }
        }
    }

    private fun startKernelMonitorLoop() {
        if (monitorJob?.isActive == true) return
        monitorJob = viewModelScope.launch {
            while (isActive) {
                refreshKernelSnapshot()
                delay(2_000L)
            }
        }
    }

    private fun stopKernelMonitorLoop() {
        monitorJob?.cancel()
        monitorJob = null
    }

    fun runTerminalCommand(rawCommand: String) {
        val cmd = rawCommand.trim()
        if (cmd.isEmpty()) return
        val distro = _uiState.value.activeTerminalDistro
        val cwd = if (distro == LinuxDistro.ANDROID_SH) _uiState.value.terminalCwd else "/root"
        _uiState.update { it.copy(terminalRunning = true) }
        viewModelScope.launch {
            // "elevated <perintah>" di Android /sh dijalankan lewat server Shizuku (UID shell).
            val res = if (distro == LinuxDistro.ANDROID_SH && cmd.startsWith("elevated ")) {
                runElevatedCommand(cmd.removePrefix("elevated ").trim(), cwd)
            } else if (distro == LinuxDistro.ANDROID_SH) {
                kernelBridge.executeCommand(cmd, cwd)
            } else {
                rootfsManager.executeInDistro(distro, cmd)
            }
            if (res.clearRequested) {
                _uiState.update {
                    it.copy(
                        terminalEntries = emptyList(),
                        terminalCwd = res.cwd,
                        terminalRunning = false
                    )
                }
            } else {
                val entry = TerminalEntry(
                    id = terminalEntrySeq++,
                    cwd = if (distro == LinuxDistro.ANDROID_SH) cwd else "${distro.id}:/root",
                    command = cmd,
                    output = res.output,
                    exitCode = res.exitCode,
                    isError = res.isError
                )
                _uiState.update {
                    it.copy(
                        terminalEntries = (it.terminalEntries + entry).takeLast(120),
                        terminalCwd = if (distro == LinuxDistro.ANDROID_SH) res.cwd else it.terminalCwd,
                        terminalRunning = false
                    )
                }
            }
        }
    }

    private suspend fun runElevatedCommand(command: String, cwd: String): LinuxKernelBridge.CommandResult {
        val manager = ElevatedModeManager(getApplication())
        return manager.runViaServer(command).fold(
            onSuccess = {
                LinuxKernelBridge.CommandResult(cwd = cwd, output = it.output, exitCode = it.exitCode, isError = it.exitCode != 0)
            },
            onFailure = {
                LinuxKernelBridge.CommandResult(cwd = cwd, output = manager.describe(it), exitCode = 1, isError = true)
            }
        )
    }

    fun selectTerminalDistro(distro: LinuxDistro) {
        val env = _uiState.value.rootfsEnv
        val installed = distro == LinuxDistro.ANDROID_SH || env.statusOf(distro).installed
        if (!installed) {
            openWindow(ActiveWindow.LINUX_MANAGER)
            showToast("Pasang ${distro.displayName} terlebih dahulu")
            return
        }
        _uiState.update { it.copy(activeTerminalDistro = distro) }
        val welcome = TerminalEntry(
            id = terminalEntrySeq++,
            cwd = if (distro == LinuxDistro.ANDROID_SH) _uiState.value.terminalCwd else "${distro.id}:/root",
            command = "",
            output = "Beralih ke ${distro.displayName} (${if (distro == LinuxDistro.ANDROID_SH) "/system/bin/sh" else env.preferredLinuxBackend.label})"
        )
        _uiState.update { it.copy(terminalEntries = (it.terminalEntries + welcome).takeLast(120)) }
    }

    fun refreshRootfsEnvironment() {
        viewModelScope.launch {
            val env = rootfsManager.inspectEnvironment()
            _uiState.update { state ->
                state.copy(
                    rootfsEnv = env.copy(
                        isBusy = state.rootfsEnv.isBusy,
                        progressFraction = state.rootfsEnv.progressFraction,
                        progressMessage = state.rootfsEnv.progressMessage,
                        lastError = state.rootfsEnv.lastError
                    )
                )
            }
        }
    }

    fun downloadDistro(distro: LinuxDistro) {
        if (_uiState.value.rootfsEnv.isBusy) return
        _uiState.update {
            it.copy(
                rootfsEnv = it.rootfsEnv.copy(
                    isBusy = true,
                    progressFraction = null,
                    progressMessage = "Menyiapkan unduhan ${distro.displayName}...",
                    lastError = null
                )
            )
        }
        rootfsJob = viewModelScope.launch {
            val result = rootfsManager.downloadAndInstall(distro) { fraction, message ->
                _uiState.update { state ->
                    state.copy(
                        rootfsEnv = state.rootfsEnv.copy(
                            isBusy = true,
                            progressFraction = fraction,
                            progressMessage = message
                        )
                    )
                }
            }
            val updated = rootfsManager.inspectEnvironment()
            result.onSuccess {
                _uiState.update { it.copy(rootfsEnv = updated) }
                showToast("${distro.displayName} siap digunakan!")
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        rootfsEnv = updated.copy(
                            lastError = err.localizedMessage ?: "Gagal mengunduh ${distro.displayName}"
                        )
                    )
                }
            }
        }
    }

    fun importLocalRootfs(uri: Uri, distro: LinuxDistro) {
        if (_uiState.value.rootfsEnv.isBusy) return
        _uiState.update {
            it.copy(
                rootfsEnv = it.rootfsEnv.copy(
                    isBusy = true,
                    progressFraction = null,
                    progressMessage = "Mengimpor ${distro.displayName}...",
                    lastError = null
                )
            )
        }
        rootfsJob = viewModelScope.launch {
            val result = rootfsManager.importLocalArchive(uri, distro) { fraction, message ->
                _uiState.update { state ->
                    state.copy(
                        rootfsEnv = state.rootfsEnv.copy(
                            isBusy = true,
                            progressFraction = fraction,
                            progressMessage = message
                        )
                    )
                }
            }
            val updated = rootfsManager.inspectEnvironment()
            result.onSuccess {
                _uiState.update { it.copy(rootfsEnv = updated) }
                showToast("Arsip ${distro.displayName} berhasil diekstrak")
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        rootfsEnv = updated.copy(
                            lastError = err.localizedMessage ?: "Gagal mengimpor arsip"
                        )
                    )
                }
            }
        }
    }

    fun importProotBinary(uri: Uri) {
        viewModelScope.launch {
            val result = rootfsManager.importProotBinary(uri)
            val updated = rootfsManager.inspectEnvironment()
            result.onSuccess {
                _uiState.update { it.copy(rootfsEnv = updated) }
                showToast("Binary proot berhasil dipasang!")
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        rootfsEnv = updated.copy(
                            lastError = err.localizedMessage ?: "Gagal memasang binary proot"
                        )
                    )
                }
            }
        }
    }

    fun cancelRootfsOperation() {
        rootfsJob?.cancel()
        rootfsJob = null
        viewModelScope.launch {
            val updated = rootfsManager.inspectEnvironment()
            _uiState.update { it.copy(rootfsEnv = updated) }
            showToast("Proses dibatalkan")
        }
    }

    fun removeDistro(distro: LinuxDistro) {
        viewModelScope.launch {
            if (!rootfsManager.removeDistro(distro)) {
                showToast("${distro.displayName} tidak dihapus. Bila masih ada mount, mulai ulang perangkat lalu coba lagi.")
                return@launch
            }
            val updated = rootfsManager.inspectEnvironment()
            _uiState.update { state ->
                state.copy(
                    rootfsEnv = updated,
                    activeTerminalDistro = if (state.activeTerminalDistro == distro) {
                        LinuxDistro.ANDROID_SH
                    } else state.activeTerminalDistro
                )
            }
            showToast("${distro.displayName} dihapus")
        }
    }

    fun openTerminalWithDistro(distro: LinuxDistro) {
        _uiState.update { it.copy(activeTerminalDistro = distro) }
        openWindow(ActiveWindow.TERMINAL)
        selectTerminalDistro(distro)
    }

    fun exploreRootfsAt(path: String) {
        openWindow(ActiveWindow.FILE_EXPLORER)
        navigateExplorer(path)
    }

    /** True bila POST_NOTIFICATIONS (Android 13+) perlu diminta sebelum menyalakan sesi latar belakang. */
    fun shouldAskNotificationPermission(): Boolean {
        if (SessionKeepAliveService.running) return false
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU) return false
        val ctx = getApplication<Application>()
        return ctx.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
    }

    /** Menyalakan/mematikan Foreground Service penjaga sesi Linux. Dipanggil dari aksi pengguna di UI. */
    fun toggleKeepAlive() {
        val ctx = getApplication<Application>()
        if (SessionKeepAliveService.running) {
            SessionKeepAliveService.stop(ctx)
        } else {
            runCatching { SessionKeepAliveService.start(ctx) }
                .onFailure { showToast("Gagal menyalakan layanan latar belakang: ${it.localizedMessage}") }
        }
        viewModelScope.launch {
            delay(600)
            refreshRootfsEnvironment()
        }
    }

    fun copyAdbCommand(text: String) {
        val cm = getApplication<Application>()
            .getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        cm.setPrimaryClip(android.content.ClipData.newPlainText("adb", text))
        showToast("Perintah ADB disalin")
    }

    /** Mematikan pemantauan proses fantom lewat Settings.Global (butuh WRITE_SECURE_SETTINGS via ADB). */
    fun applyPhantomFix() {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                PhantomProcessGuard(getApplication<Application>()).applyMonitorFix()
            }
            result.onSuccess { showToast("Pemantauan proses fantom dimatikan") }
                .onFailure { showToast(it.localizedMessage ?: "Gagal mengubah pengaturan") }
            refreshRootfsEnvironment()
        }
    }

    fun launchAvfTerminal() {
        val intent = rootfsManager.buildAvfTerminalIntent()
        if (intent != null) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { getApplication<Application>().startActivity(intent) }
        } else {
            showToast("VM Debian AVF tidak tersedia di perangkat ini")
        }
    }

    fun stopTerminalCommand() {
        kernelBridge.stopActiveCommand()
        _uiState.update { it.copy(terminalRunning = false) }
    }

    fun clearTerminal() {
        seedTerminalWelcome()
    }

    fun openTerminalAt(path: String) {
        _uiState.update { it.copy(terminalCwd = path) }
        openWindow(ActiveWindow.TERMINAL)
        runTerminalCommand("ls -la")
    }

    fun navigateExplorer(path: String) {
        viewModelScope.launch {
            val (entries, error) = kernelBridge.listDirectory(path)
            _uiState.update {
                it.copy(
                    explorerPath = path,
                    explorerEntries = entries,
                    explorerError = error,
                    explorerPreviewTitle = null,
                    explorerPreviewContent = null
                )
            }
        }
    }

    fun navigateExplorerUp() {
        val parent = File(_uiState.value.explorerPath).parent ?: "/"
        navigateExplorer(parent)
    }

    fun previewExplorerFile(entry: FileSystemEntry) {
        if (entry.name.lowercase().endsWith(".apk")) {
            val started = permissionsManager.installApkFile(entry.path)
            showToast(
                if (started) "Membuka pemasang APK: ${entry.name}"
                else "Izinkan Instal APK Langsung untuk memasang ${entry.name}"
            )
            return
        }
        viewModelScope.launch {
            val text = kernelBridge.readFilePreview(entry.path)
            _uiState.update {
                it.copy(
                    explorerPreviewTitle = entry.name,
                    explorerPreviewContent = text
                )
            }
        }
    }

    fun closeExplorerPreview() {
        _uiState.update { it.copy(explorerPreviewTitle = null, explorerPreviewContent = null) }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun launchApp(app: InstalledApp) {
        dismissOverlays()
        val ok = systemHelper.launchApp(app.packageName)
        if (ok) {
            viewModelScope.launch { preferences.recordRecentLaunch(app.packageName) }
        } else {
            showToast("Tidak dapat membuka ${app.label}")
        }
    }

    fun setMediaVolume(volume: Int) {
        val updated = systemHelper.setMediaVolume(volume)
        _uiState.update { state ->
            state.copy(
                systemStatus = state.systemStatus.copy(
                    mediaVolume = updated,
                    isMuted = updated == 0
                )
            )
        }
    }

    fun toggleMute() {
        val updated = systemHelper.toggleMuteMedia()
        _uiState.update { state ->
            state.copy(
                systemStatus = state.systemStatus.copy(
                    mediaVolume = updated,
                    isMuted = updated == 0
                )
            )
        }
    }

    fun toggleThemeQuick() {
        viewModelScope.launch {
            val next = when (_uiState.value.settings.themePreference) {
                ThemePreference.DARK -> ThemePreference.LIGHT
                ThemePreference.LIGHT -> ThemePreference.DARK
                ThemePreference.SYSTEM -> ThemePreference.LIGHT
            }
            preferences.setTheme(next)
        }
    }

    fun setTheme(theme: ThemePreference) {
        viewModelScope.launch { preferences.setTheme(theme) }
    }

    fun setAccent(accent: AccentOption) {
        viewModelScope.launch { preferences.setAccent(accent) }
    }

    fun setWallpaper(option: WallpaperOption) {
        viewModelScope.launch { preferences.setWallpaper(option) }
    }

    fun handleCustomWallpaperPicked(uri: Uri) {
        viewModelScope.launch {
            val savedPath = systemHelper.saveCustomWallpaperFromUri(uri)
            if (savedPath != null) {
                val bmp = systemHelper.loadCustomWallpaperBitmap(savedPath)
                preferences.setCustomWallpaperPath(savedPath)
                _uiState.update { it.copy(customWallpaperBitmap = bmp) }
                showToast("Wallpaper desktop diperbarui")
            } else {
                showToast("Gagal memuat foto wallpaper")
            }
        }
    }

    fun applyCurrentWallpaperToSystem() {
        val settings = _uiState.value.settings
        viewModelScope.launch {
            val (resId, customPath) = when (settings.wallpaperOption) {
                WallpaperOption.BLOOM_BLUE -> R.drawable.img_bloom_blue to null
                WallpaperOption.BLOOM_DARK -> R.drawable.img_bloom_dark to null
                WallpaperOption.BLOOM_SUNSET -> R.drawable.img_bloom_sunset to null
                WallpaperOption.BLOOM_AURORA -> R.drawable.img_bloom_aurora to null
                WallpaperOption.CUSTOM -> null to settings.customWallpaperPath
            }
            val ok = systemHelper.applyAsSystemWallpaper(resId, customPath)
            showToast(if (ok) "Wallpaper sistem Android diperbarui" else "Tidak dapat menerapkan wallpaper sistem")
        }
    }

    fun setTaskbarAlignment(alignment: TaskbarAlignment) {
        viewModelScope.launch { preferences.setTaskbarAlignment(alignment) }
    }

    fun setIconSize(size: IconSizePreference) {
        viewModelScope.launch { preferences.setIconSize(size) }
    }

    fun setShowTaskbarSearch(show: Boolean) {
        viewModelScope.launch { preferences.setShowTaskbarSearch(show) }
    }

    fun setShowDesktopSystemIcons(show: Boolean) {
        viewModelScope.launch { preferences.setShowDesktopSystemIcons(show) }
    }

    fun setGlassOpacity(percent: Int) {
        viewModelScope.launch { preferences.setGlassOpacity(percent) }
    }

    fun dismissDefaultPrompt() {
        viewModelScope.launch { preferences.setDefaultPromptDismissed(true) }
    }

    fun togglePinTaskbar(packageName: String) {
        viewModelScope.launch {
            preferences.togglePinnedTaskbar(packageName)
            showToast("Daftar Taskbar diperbarui")
        }
    }

    fun togglePinStart(packageName: String) {
        viewModelScope.launch {
            preferences.togglePinnedStart(packageName)
            showToast("Daftar Start diperbarui")
        }
    }

    fun togglePinDesktop(packageName: String) {
        viewModelScope.launch {
            preferences.togglePinnedDesktop(packageName)
            showToast("Ikon Desktop diperbarui")
        }
    }

    fun toggleHidden(packageName: String) {
        viewModelScope.launch {
            preferences.toggleHidden(packageName)
            showToast("Status visibilitas aplikasi diperbarui")
        }
    }

    fun buildDefaultLauncherIntent(): Intent = systemHelper.buildDefaultLauncherRequestIntent()

    fun openNotificationPanel() {
        dismissOverlays()
        val svc = FluentAccessibilityService.instance
        if (svc != null && svc.openNotifications()) return
        val expanded = systemHelper.expandNotificationShade()
        if (!expanded) {
            systemHelper.openNotificationSettings()
        }
    }

    fun showToast(message: String) {
        _uiState.update { it.copy(toastMessage = message) }
    }

    fun consumeToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }
}
