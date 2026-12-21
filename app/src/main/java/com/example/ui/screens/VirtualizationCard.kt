package com.example.ui.screens

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.AvfEnvironmentState
import com.example.data.SharedFolderConfig
import com.example.data.SpecialPermissionType
import com.example.data.SpecialPermissionsManager
import com.example.data.SshBridgeConfig
import com.example.data.SystemIntegrationHelper
import com.example.data.TcpProbeResult
import com.example.data.VirtualizationManager
import com.example.data.VmArch
import com.example.data.VmDiskImage
import com.example.data.VmProfile
import com.example.data.VmRuntimeState
import com.example.ui.components.FluentSectionCard
import com.example.ui.theme.FluentDanger
import com.example.ui.theme.FluentSuccess
import com.example.ui.theme.FluentWarning
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalFluentTokens
import kotlinx.coroutines.launch
import java.io.File

/**
 * Kartu Phase 5 di Linux Manager: Virtualisasi Kernel Asli (AVF/pKVM + Jembatan SSH/vsock)
 * dan Fallback QEMU (binary, disk image .qcow2/.img/.iso, profil VM, dan eksekusi nyata).
 */
@Composable
fun VirtualizationCard(
    onLaunchAvfTerminal: () -> Unit,
    onExploreFolder: (String) -> Unit,
    onOpenTerminalCommand: (String) -> Unit,
    onCopyText: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalFluentTokens.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val manager = remember(context) { VirtualizationManager(context.applicationContext) }
    val permissions = remember(context) { SpecialPermissionsManager(context.applicationContext) }

    var env by remember { mutableStateOf(AvfEnvironmentState()) }
    var images by remember { mutableStateOf<List<VmDiskImage>>(emptyList()) }
    var profiles by remember { mutableStateOf<List<VmProfile>>(emptyList()) }
    var sshHost by remember { mutableStateOf("127.0.0.1") }
    var sshPortText by remember { mutableStateOf("2222") }
    var sshUser by remember { mutableStateOf("droid") }
    var sshProbe by remember { mutableStateOf<TcpProbeResult?>(null) }
    var sshProbing by remember { mutableStateOf(false) }
    // Folder bersama 9p global: yang tersimpan (dipakai perintah QEMU) dan isian yang sedang diketik.
    var savedSharedFolder by remember { mutableStateOf(SharedFolderConfig()) }
    var sharedFolderPathText by remember { mutableStateOf("") }
    var sharedFolderTagText by remember { mutableStateOf("hostshare") }

    var selectedTab by remember { mutableIntStateOf(0) } // 0 = AVF/SSH, 1 = QEMU
    var showProfileDialog by remember { mutableStateOf(false) }
    var editingProfile by remember { mutableStateOf<VmProfile?>(null) }
    var showCreateImageDialog by remember { mutableStateOf(false) }
    var confirmDeleteImage by remember { mutableStateOf<String?>(null) }
    var confirmDeleteProfile by remember { mutableStateOf<String?>(null) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var feedbackIsError by remember { mutableStateOf(false) }
    var runStates by remember { mutableStateOf<Map<String, VmRuntimeState>>(emptyMap()) }
    var pendingQemuArch by remember { mutableStateOf(VmArch.AARCH64) }
    var reloadTick by remember { mutableIntStateOf(0) }

    fun setStatus(msg: String, error: Boolean = false) {
        feedback = msg
        feedbackIsError = error
    }

    LaunchedEffect(reloadTick) {
        env = manager.inspectEnvironment()
        images = manager.listDiskImages()
        profiles = manager.loadProfiles()
        val savedSsh = manager.loadSshConfig()
        sshHost = savedSsh.host
        sshPortText = savedSsh.port.toString()
        sshUser = savedSsh.user
        val savedShare = manager.loadSharedFolderConfig()
        savedSharedFolder = savedShare
        sharedFolderPathText = savedShare.path
        sharedFolderTagText = savedShare.tag
    }

    DisposableEffect(manager) {
        onDispose { manager.stopAllVms() }
    }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            setStatus("Mengimpor image disk...")
            scope.launch {
                manager.importDiskImage(uri)
                    .onSuccess {
                        setStatus("Image ${it.name} berhasil diimpor (${SystemIntegrationHelper.formatBytes(it.sizeBytes)})")
                        images = manager.listDiskImages()
                    }
                    .onFailure { setStatus("Gagal impor image: ${it.localizedMessage}", error = true) }
            }
        }
    }

    val qemuBinaryPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                manager.importQemuBinary(uri, pendingQemuArch)
                    .onSuccess {
                        setStatus("Binary ${pendingQemuArch.binaryName} dipasang di ${it.name}")
                        env = manager.inspectEnvironment()
                    }
                    .onFailure { setStatus("Gagal impor binary QEMU: ${it.localizedMessage}", error = true) }
            }
        }
    }

    val currentSshConfig = SshBridgeConfig(
        host = sshHost.trim().ifBlank { "127.0.0.1" },
        port = sshPortText.toIntOrNull()?.coerceIn(1, 65535) ?: 2222,
        user = sshUser.trim().ifBlank { "droid" }
    )

    FluentSectionCard(modifier = modifier.testTag("virtualization_card")) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(
                        Icons.Rounded.Memory,
                        contentDescription = null,
                        tint = if (env.isAvfCapable || env.qemuBinaries.isNotEmpty()) FluentSuccess else tokens.accent,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Virtualisasi Kernel (AVF & QEMU)",
                        style = MaterialTheme.typography.titleSmall,
                        color = tokens.inkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = { reloadTick++ },
                    modifier = Modifier.testTag("virt_refresh_button")
                ) {
                    Icon(
                        Icons.Outlined.Refresh,
                        contentDescription = "Periksa ulang status virtualisasi",
                        tint = tokens.inkSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Tab selector: AVF/SSH vs QEMU
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    label = { Text("AVF / SSH") },
                    modifier = Modifier.testTag("virt_tab_avf")
                )
                FilterChip(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    label = { Text("QEMU (${profiles.size})") },
                    modifier = Modifier.testTag("virt_tab_qemu")
                )
            }

            if (selectedTab == 0) {
                AvfBridgeSection(
                    env = env,
                    sshHost = sshHost,
                    sshPortText = sshPortText,
                    sshUser = sshUser,
                    sshConfig = currentSshConfig,
                    probe = sshProbe,
                    probing = sshProbing,
                    onHostChange = { sshHost = it },
                    onPortChange = { sshPortText = it.filter(Char::isDigit).take(5) },
                    onUserChange = { sshUser = it },
                    onLaunchAvf = onLaunchAvfTerminal,
                    onOpenDevSettings = {
                        runCatching {
                            context.startActivity(manager.buildDeveloperSettingsIntent())
                        }.onFailure { setStatus("Tidak dapat membuka Pengaturan Developer", error = true) }
                    },
                    onProbeSsh = {
                        sshProbing = true
                        scope.launch {
                            manager.saveSshConfig(currentSshConfig)
                            sshProbe = manager.probeTcpPort(currentSshConfig.host, currentSshConfig.port)
                            sshProbing = false
                        }
                    },
                    onCopySsh = {
                        scope.launch { manager.saveSshConfig(currentSshConfig) }
                        onCopyText(VirtualizationManager.buildSshCommand(currentSshConfig))
                    },
                    onCopySftp = {
                        scope.launch { manager.saveSshConfig(currentSshConfig) }
                        onCopyText(VirtualizationManager.buildSftpCommand(currentSshConfig))
                    },
                    onOpenSshTerminal = {
                        scope.launch { manager.saveSshConfig(currentSshConfig) }
                        onOpenTerminalCommand(VirtualizationManager.buildSshCommand(currentSshConfig))
                    }
                )
            } else {
                QemuSection(
                    env = env,
                    images = images,
                    profiles = profiles,
                    runStates = runStates,
                    confirmDeleteImage = confirmDeleteImage,
                    confirmDeleteProfile = confirmDeleteProfile,
                    savedSharedFolder = savedSharedFolder,
                    sharedFolderPathText = sharedFolderPathText,
                    sharedFolderTagText = sharedFolderTagText,
                    allFilesGranted = permissions.isAllFilesGranted(),
                    sharedFolderNeedsAllFiles = pathNeedsAllFilesAccess(sharedFolderPathText, context),
                    onSharedFolderPathChange = { sharedFolderPathText = it },
                    onSharedFolderTagChange = { sharedFolderTagText = it },
                    onSaveSharedFolder = {
                        val cfg = SharedFolderConfig(
                            path = sharedFolderPathText.trim(),
                            tag = VirtualizationManager.sanitizeMountTag(sharedFolderTagText)
                        )
                        scope.launch {
                            manager.saveSharedFolderConfig(cfg)
                            savedSharedFolder = cfg
                            sharedFolderPathText = cfg.path
                            sharedFolderTagText = cfg.tag
                            setStatus(
                                if (cfg.enabled) "Folder bersama disimpan (berlaku untuk semua VM)."
                                else "Folder bersama dinonaktifkan."
                            )
                        }
                    },
                    onRequestAllFiles = {
                        permissions.openPermissionScreen(SpecialPermissionType.ALL_FILES)
                    },
                    onImportImage = { imagePicker.launch(arrayOf("*/*")) },
                    onOpenCreateImage = { showCreateImageDialog = true },
                    onExploreImages = { onExploreFolder(manager.imagesDir.absolutePath) },
                    onDeleteImage = { img ->
                        if (confirmDeleteImage != img.path) {
                            confirmDeleteImage = img.path
                            setStatus("Ketuk hapus sekali lagi untuk menghapus ${img.name}.", error = true)
                        } else {
                            confirmDeleteImage = null
                            scope.launch {
                                if (manager.deleteDiskImage(img)) {
                                    images = manager.listDiskImages()
                                    setStatus("Image ${img.name} dihapus.")
                                } else {
                                    setStatus("Gagal menghapus ${img.name}.", error = true)
                                }
                            }
                        }
                    },
                    onImportBinary = { arch ->
                        pendingQemuArch = arch
                        qemuBinaryPicker.launch(arrayOf("*/*"))
                    },
                    onCopyAdbPush = { arch ->
                        onCopyText(manager.buildAdbPushQemuCommand(arch))
                    },
                    onAddProfile = {
                        editingProfile = null
                        showProfileDialog = true
                    },
                    onEditProfile = { profile ->
                        editingProfile = profile
                        showProfileDialog = true
                    },
                    onDeleteProfile = { profile ->
                        if (confirmDeleteProfile != profile.id) {
                            confirmDeleteProfile = profile.id
                            setStatus("Ketuk hapus sekali lagi untuk menghapus profil ${profile.name}.", error = true)
                        } else {
                            confirmDeleteProfile = null
                            manager.stopVmProcess(profile.id)
                            scope.launch {
                                val next = profiles.filterNot { it.id == profile.id }
                                manager.saveProfiles(next)
                                profiles = next
                                setStatus("Profil ${profile.name} dihapus.")
                            }
                        }
                    },
                    onCopyCommand = { profile ->
                        val bin = env.qemuBinaries[profile.arch]?.path
                        onCopyText(
                            VirtualizationManager.buildQemuShellLine(
                                profile, bin, env.devKvmAccessible, savedSharedFolder
                            )
                        )
                    },
                    onRunInTerminal = { profile ->
                        val bin = env.qemuBinaries[profile.arch]?.path
                        onOpenTerminalCommand(
                            VirtualizationManager.buildQemuShellLine(
                                profile, bin, env.devKvmAccessible, savedSharedFolder
                            )
                        )
                    },
                    onStartVm = { profile ->
                        val binInfo = env.qemuBinaries[profile.arch]
                        if (binInfo == null) {
                            setStatus("Binary ${profile.arch.binaryName} belum terpasang.", error = true)
                        } else {
                            runStates = runStates + (profile.id to VmRuntimeState(profile.id, isRunning = true))
                            val result = manager.startVmProcess(
                                profile = profile,
                                binaryPath = binInfo.path,
                                kvmAccessible = env.devKvmAccessible,
                                sharedFolder = savedSharedFolder,
                                onStarted = { pid ->
                                    runStates = runStates + (
                                        profile.id to VmRuntimeState(
                                            profileId = profile.id,
                                            isRunning = true,
                                            pid = pid,
                                            logTail = "QEMU berjalan (PID ${pid ?: "?"})...\n"
                                        )
                                        )
                                },
                                onLogLine = { line ->
                                    val prev = runStates[profile.id] ?: VmRuntimeState(profile.id, isRunning = true)
                                    val combined = (prev.logTail + line + "\n").takeLast(2500)
                                    runStates = runStates + (profile.id to prev.copy(logTail = combined))
                                },
                                onExit = { code ->
                                    val prev = runStates[profile.id] ?: VmRuntimeState(profile.id)
                                    runStates = runStates + (
                                        profile.id to prev.copy(isRunning = false, exitCode = code)
                                        )
                                }
                            )
                            result.onFailure {
                                runStates = runStates + (
                                    profile.id to VmRuntimeState(profile.id, isRunning = false, logTail = it.localizedMessage.orEmpty())
                                    )
                                setStatus("Gagal menjalankan QEMU: ${it.localizedMessage}", error = true)
                            }
                        }
                    },
                    onStopVm = { profile ->
                        manager.stopVmProcess(profile.id)
                        setStatus("Menghentikan ${profile.name}...")
                    }
                )
            }

            feedback?.let { msg ->
                Text(
                    text = msg,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (feedbackIsError) FluentDanger else FluentSuccess
                )
            }
        }
    }

    if (showProfileDialog) {
        VmProfileDialog(
            initial = editingProfile,
            env = env,
            images = images,
            sharedFolder = savedSharedFolder,
            onDismiss = { showProfileDialog = false },
            onSave = { saved ->
                showProfileDialog = false
                scope.launch {
                    val exists = profiles.any { it.id == saved.id }
                    val next = if (exists) {
                        profiles.map { if (it.id == saved.id) saved else it }
                    } else {
                        profiles + saved
                    }
                    manager.saveProfiles(next)
                    profiles = next
                    setStatus("Profil ${saved.name} disimpan.")
                }
            }
        )
    }

    if (showCreateImageDialog) {
        CreateRawImageDialog(
            onDismiss = { showCreateImageDialog = false },
            onCreate = { name, sizeGb ->
                showCreateImageDialog = false
                scope.launch {
                    manager.createSparseRawImage(name, sizeGb)
                        .onSuccess {
                            images = manager.listDiskImages()
                            setStatus("Image ${it.name} (${sizeGb} GB sparse) dibuat.")
                        }
                        .onFailure { setStatus("Gagal membuat image: ${it.localizedMessage}", error = true) }
                }
            }
        )
    }
}

@Composable
private fun AvfBridgeSection(
    env: AvfEnvironmentState,
    sshHost: String,
    sshPortText: String,
    sshUser: String,
    sshConfig: SshBridgeConfig,
    probe: TcpProbeResult?,
    probing: Boolean,
    onHostChange: (String) -> Unit,
    onPortChange: (String) -> Unit,
    onUserChange: (String) -> Unit,
    onLaunchAvf: () -> Unit,
    onOpenDevSettings: () -> Unit,
    onProbeSsh: () -> Unit,
    onCopySsh: () -> Unit,
    onCopySftp: () -> Unit,
    onOpenSshTerminal: () -> Unit
) {
    val tokens = LocalFluentTokens.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        VirtInfoRow(
            "Dukungan AVF / pKVM",
            when {
                !env.isArm64 -> "Hanya arm64-v8a"
                env.isAvfTerminalInstalled -> "VM Debian Terdeteksi"
                env.isAvfCapable -> "Didukung perangkat"
                else -> "Tidak terdeteksi"
            },
            when {
                !env.isArm64 -> FluentWarning
                env.isAvfTerminalInstalled || env.isAvfCapable -> FluentSuccess
                else -> tokens.inkSecondary
            }
        )
        VirtInfoRow(
            "Fitur Virtualization FW",
            if (env.hasVirtualizationFeature) "Ada" else "Tidak",
            if (env.hasVirtualizationFeature) FluentSuccess else tokens.inkSecondary
        )
        VirtInfoRow(
            "Hypervisor VM Prop",
            env.hypervisorVmSupported ?: "Tidak terbaca",
            if (env.hypervisorVmSupported == "1" || env.hypervisorVmSupported == "true") FluentSuccess else tokens.inkSecondary
        )
        VirtInfoRow(
            "/dev/kvm",
            when {
                env.devKvmAccessible -> "Siap (baca/tulis)"
                env.devKvmExists -> "Ada (dibatasi izin)"
                else -> "Tidak tersedia"
            },
            when {
                env.devKvmAccessible -> FluentSuccess
                env.devKvmExists -> FluentWarning
                else -> tokens.inkSecondary
            }
        )
        VirtInfoRow(
            "Host RAM / CPU",
            "${env.totalRamMb} MB • ${env.cpuCoreCount} core",
            tokens.accent
        )

        if (!env.isArm64) {
            Text(
                text = "AVF/pKVM hanya tersedia pada perangkat arm64-v8a. Gunakan tab QEMU (mode TCG) pada ${env.cpuAbi}.",
                style = MaterialTheme.typography.bodySmall,
                color = FluentWarning
            )
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onLaunchAvf,
                    enabled = env.isAvfTerminalInstalled,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Buka VM AVF")
                }
                OutlinedButton(
                    onClick = onOpenDevSettings,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Outlined.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Developer")
                }
            }
        }

        HorizontalDivider(color = tokens.cardBorder)

        Text(
            text = "Jembatan SSH / vsock Lokal",
            style = MaterialTheme.typography.labelLarge,
            color = tokens.inkPrimary
        )
        Text(
            text = "Hubungkan Terminal PTY ke VM Debian (AVF) atau VM QEMU melalui port TCP/SSH lokal.",
            style = MaterialTheme.typography.bodySmall,
            color = tokens.inkSecondary
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = sshHost,
                onValueChange = onHostChange,
                label = { Text("Host") },
                singleLine = true,
                modifier = Modifier.weight(1.4f)
            )
            OutlinedTextField(
                value = sshPortText,
                onValueChange = onPortChange,
                label = { Text("Port") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(0.8f)
            )
            OutlinedTextField(
                value = sshUser,
                onValueChange = onUserChange,
                label = { Text("User") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onProbeSsh,
                enabled = !probing,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.testTag("virt_ssh_probe_button")
            ) {
                Text(if (probing) "Menguji..." else "Tes TCP")
            }
            OutlinedButton(
                onClick = onOpenSshTerminal,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.testTag("virt_ssh_terminal_button")
            ) {
                Icon(Icons.Rounded.Terminal, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("SSH PTY")
            }
            OutlinedButton(onClick = onCopySsh, shape = RoundedCornerShape(10.dp)) {
                Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Salin SSH")
            }
            OutlinedButton(onClick = onCopySftp, shape = RoundedCornerShape(10.dp)) {
                Text("Salin SFTP")
            }
        }
        Text(
            text = VirtualizationManager.buildSshCommand(sshConfig),
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 11.sp,
            color = tokens.inkSecondary
        )
        probe?.let { res ->
            val msg = if (res.reachable) {
                val b = res.banner?.takeIf { it.isNotBlank() }?.let { " • $it" }.orEmpty()
                "Port ${res.host}:${res.port} aktif (${res.latencyMs} ms)$b"
            } else {
                "Tidak terjangkau (${res.error ?: "ditolak"})"
            }
            Text(
                text = msg,
                style = MaterialTheme.typography.labelSmall,
                color = if (res.reachable) FluentSuccess else FluentWarning
            )
        }
    }
}

@Composable
private fun QemuSection(
    env: AvfEnvironmentState,
    images: List<VmDiskImage>,
    profiles: List<VmProfile>,
    runStates: Map<String, VmRuntimeState>,
    confirmDeleteImage: String?,
    confirmDeleteProfile: String?,
    savedSharedFolder: SharedFolderConfig,
    sharedFolderPathText: String,
    sharedFolderTagText: String,
    allFilesGranted: Boolean,
    sharedFolderNeedsAllFiles: Boolean,
    onSharedFolderPathChange: (String) -> Unit,
    onSharedFolderTagChange: (String) -> Unit,
    onSaveSharedFolder: () -> Unit,
    onRequestAllFiles: () -> Unit,
    onImportImage: () -> Unit,
    onOpenCreateImage: () -> Unit,
    onExploreImages: () -> Unit,
    onDeleteImage: (VmDiskImage) -> Unit,
    onImportBinary: (VmArch) -> Unit,
    onCopyAdbPush: (VmArch) -> Unit,
    onAddProfile: () -> Unit,
    onEditProfile: (VmProfile) -> Unit,
    onDeleteProfile: (VmProfile) -> Unit,
    onCopyCommand: (VmProfile) -> Unit,
    onRunInTerminal: (VmProfile) -> Unit,
    onStartVm: (VmProfile) -> Unit,
    onStopVm: (VmProfile) -> Unit
) {
    val tokens = LocalFluentTokens.current
    val defaultArch = if (env.isArm64) VmArch.AARCH64 else VmArch.ARM
    val defaultBinary = env.qemuBinaries[defaultArch]

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        VirtInfoRow(
            "Binary ${defaultArch.binaryName}",
            defaultBinary?.sourceLabel ?: "Belum terpasang",
            if (defaultBinary != null) FluentSuccess else FluentWarning
        )
        if (defaultBinary == null) {
            Text(
                text = "Binary QEMU belum ditemukan di APK, /data/local/tmp/, atau filesDir/bin/. Impor binary hasil build NDK atau salin perintah adb push.",
                style = MaterialTheme.typography.bodySmall,
                color = tokens.inkSecondary
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = { onImportBinary(defaultArch) },
                shape = RoundedCornerShape(10.dp)
            ) {
                Icon(Icons.Outlined.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Impor Binary")
            }
            OutlinedButton(
                onClick = { onCopyAdbPush(defaultArch) },
                shape = RoundedCornerShape(10.dp)
            ) {
                Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Salin adb push")
            }
        }

        HorizontalDivider(color = tokens.cardBorder)

        // Disk images
        Text(
            text = "Image Disk (${images.size})",
            style = MaterialTheme.typography.labelLarge,
            color = tokens.inkPrimary
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(onClick = onOpenCreateImage, shape = RoundedCornerShape(10.dp)) {
                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Buat .img")
            }
            OutlinedButton(onClick = onImportImage, shape = RoundedCornerShape(10.dp)) {
                Icon(Icons.Outlined.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Impor Image")
            }
            OutlinedButton(onClick = onExploreImages, shape = RoundedCornerShape(10.dp)) {
                Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Folder")
            }
        }
        if (images.isEmpty()) {
            Text(
                text = "Belum ada image .qcow2, .img, atau .iso.",
                style = MaterialTheme.typography.labelSmall,
                color = tokens.inkSecondary
            )
        } else {
            images.forEach { img ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = tokens.subtleFill,
                    border = BorderStroke(1.dp, tokens.cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = img.name,
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                color = tokens.inkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val virtInfo = img.virtualSizeBytes?.let {
                                " • virtual ${SystemIntegrationHelper.formatBytes(it)}"
                            }.orEmpty()
                            Text(
                                text = "${img.format.label} • ${SystemIntegrationHelper.formatBytes(img.sizeBytes)}$virtInfo",
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.inkSecondary
                            )
                        }
                        IconButton(onClick = { onDeleteImage(img) }) {
                            Icon(
                                Icons.Outlined.DeleteOutline,
                                contentDescription = "Hapus image ${img.name}",
                                tint = if (confirmDeleteImage == img.path) FluentDanger else tokens.inkSecondary
                            )
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = tokens.cardBorder)

        SharedFolderSection(
            saved = savedSharedFolder,
            pathText = sharedFolderPathText,
            tagText = sharedFolderTagText,
            allFilesGranted = allFilesGranted,
            needsAllFiles = sharedFolderNeedsAllFiles,
            onPathChange = onSharedFolderPathChange,
            onTagChange = onSharedFolderTagChange,
            onSave = onSaveSharedFolder,
            onRequestAllFiles = onRequestAllFiles
        )

        HorizontalDivider(color = tokens.cardBorder)

        // Profiles
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Profil VM (${profiles.size})",
                style = MaterialTheme.typography.labelLarge,
                color = tokens.inkPrimary
            )
            Button(
                onClick = onAddProfile,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.testTag("virt_add_profile_button")
            ) {
                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Tambah VM")
            }
        }

        if (profiles.isEmpty()) {
            Text(
                text = "Belum ada profil VM. Buat profil untuk mengatur RAM, core CPU, akselerator, dan port forwarding SSH.",
                style = MaterialTheme.typography.labelSmall,
                color = tokens.inkSecondary
            )
        } else {
            profiles.forEach { profile ->
                val binReady = env.qemuBinaries.containsKey(profile.arch)
                val runtime = runStates[profile.id]
                val running = runtime?.isRunning == true
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = tokens.subtleFill,
                    border = BorderStroke(1.dp, if (running) FluentSuccess.copy(alpha = 0.6f) else tokens.cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = profile.name,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = tokens.inkPrimary
                                )
                                Text(
                                    text = "${profile.arch.id} • ${profile.ramMb} MB • ${profile.cpuCores} core • SSH :${profile.sshHostPort}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tokens.inkSecondary
                                )
                            }
                            Row {
                                IconButton(onClick = { onEditProfile(profile) }) {
                                    Icon(Icons.Outlined.Edit, contentDescription = "Ubah ${profile.name}", tint = tokens.inkSecondary)
                                }
                                IconButton(onClick = { onDeleteProfile(profile) }) {
                                    Icon(
                                        Icons.Outlined.DeleteOutline,
                                        contentDescription = "Hapus ${profile.name}",
                                        tint = if (confirmDeleteProfile == profile.id) FluentDanger else tokens.inkSecondary
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (running) {
                                Button(
                                    onClick = { onStopVm(profile) },
                                    colors = ButtonDefaults.buttonColors(containerColor = FluentDanger, contentColor = Color.White),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Hentikan")
                                }
                            } else {
                                Button(
                                    onClick = { onStartVm(profile) },
                                    enabled = binReady,
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Mulai")
                                }
                            }
                            if (binReady) {
                                OutlinedButton(onClick = { onRunInTerminal(profile) }, shape = RoundedCornerShape(10.dp)) {
                                    Icon(Icons.Rounded.Terminal, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("PTY")
                                }
                            }
                            OutlinedButton(onClick = { onCopyCommand(profile) }, shape = RoundedCornerShape(10.dp)) {
                                Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Salin")
                            }
                        }

                        if (runtime != null && (runtime.logTail.isNotBlank() || runtime.exitCode != null)) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = Color(0xFF0C1017),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                SelectionContainer {
                                    Text(
                                        text = buildString {
                                            append(runtime.logTail.trimEnd())
                                            if (runtime.exitCode != null) {
                                                append("\n[keluar dengan kode ${runtime.exitCode}]")
                                            }
                                        },
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 10.sp,
                                        color = Color(0xFFE6EDF3),
                                        modifier = Modifier.padding(8.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(2.dp))
    }
}

/** True bila [path] berada di luar penyimpanan milik aplikasi sehingga butuh izin Akses Semua File. */
private fun pathNeedsAllFilesAccess(path: String, context: Context): Boolean {
    val trimmed = path.trim()
    if (trimmed.isEmpty()) return false
    val canonical = runCatching { File(trimmed).canonicalPath }.getOrDefault(trimmed)
    val appRoots = buildList {
        context.filesDir.parentFile?.canonicalPath?.let { add(it) }
        context.getExternalFilesDirs(null).filterNotNull().forEach { dir ->
            dir.parentFile?.canonicalPath?.let { add(it) }
        }
    }
    return appRoots.none { root -> canonical == root || canonical.startsWith("$root/") }
}

@Composable
private fun SharedFolderSection(
    saved: SharedFolderConfig,
    pathText: String,
    tagText: String,
    allFilesGranted: Boolean,
    needsAllFiles: Boolean,
    onPathChange: (String) -> Unit,
    onTagChange: (String) -> Unit,
    onSave: () -> Unit,
    onRequestAllFiles: () -> Unit
) {
    val tokens = LocalFluentTokens.current
    val draft = SharedFolderConfig(
        path = pathText.trim(),
        tag = VirtualizationManager.sanitizeMountTag(tagText)
    )
    val dirty = draft != saved
    val folderMissing = draft.enabled && !(File(draft.path).isDirectory)

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Folder Bersama HP (semua VM)",
            style = MaterialTheme.typography.labelLarge,
            color = tokens.inkPrimary
        )
        Text(
            text = "Satu folder dibagikan ke semua VM lewat 9p (-virtfs). Kosongkan untuk menonaktifkan.",
            style = MaterialTheme.typography.bodySmall,
            color = tokens.inkSecondary
        )
        OutlinedTextField(
            value = pathText,
            onValueChange = onPathChange,
            label = { Text("Folder di HP") },
            placeholder = { Text("/sdcard/Download") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("vm_shared_folder_input")
        )
        if (pathText.isNotBlank()) {
            OutlinedTextField(
                value = tagText,
                onValueChange = onTagChange,
                label = { Text("Nama mount 9p") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                text = "Di dalam VM: mount -t 9p -o trans=virtio,version=9p2000.L ${draft.tag} /mnt/hp",
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 10.sp,
                color = tokens.inkSecondary
            )
            if (needsAllFiles && !allFilesGranted) {
                Text(
                    text = "Folder ini di luar penyimpanan aplikasi, jadi QEMU butuh izin Akses Semua File. " +
                        "Setelah memberi izin, kembali ke sini; bila peringatan masih tampil, ketuk ikon segarkan.",
                    style = MaterialTheme.typography.labelSmall,
                    color = FluentWarning
                )
                OutlinedButton(
                    onClick = onRequestAllFiles,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.testTag("vm_shared_folder_grant_button")
                ) {
                    Text("Beri akses semua file")
                }
            }
            if (folderMissing) {
                Text(
                    text = "Folder tidak ditemukan atau tidak bisa dibaca. QEMU akan gagal mulai bila path ini salah.",
                    style = MaterialTheme.typography.labelSmall,
                    color = FluentWarning
                )
            }
        }
        Button(
            onClick = onSave,
            enabled = dirty,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.testTag("vm_shared_folder_save_button")
        ) {
            Text(if (dirty) "Simpan folder bersama" else "Tersimpan")
        }
    }
}

@Composable
private fun VirtInfoRow(label: String, value: String, valueColor: Color) {
    val tokens = LocalFluentTokens.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, style = MaterialTheme.typography.bodySmall, color = tokens.inkSecondary)
        Text(
            text = value,
            style = TextStyle(
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                color = valueColor
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
