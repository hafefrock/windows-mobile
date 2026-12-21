package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeveloperBoard
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.DistroStatus
import com.example.data.LinuxDistro
import com.example.data.RootfsEnvironmentState
import com.example.data.SystemIntegrationHelper
import com.example.ui.components.FluentGlassSurface
import com.example.ui.components.FluentSectionCard
import com.example.ui.components.FluentWindowChrome
import com.example.ui.components.fluentWindowSize
import com.example.ui.theme.FluentDanger
import com.example.ui.theme.FluentSuccess
import com.example.ui.theme.FluentWarning
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalFluentTokens

private val UbuntuOrange = Color(0xFFE95420)
private val UbuntuAubergine = Color(0xFF77216F)
private val AlpineBlue = Color(0xFF0D597F)

private fun distroBrandColor(distro: LinuxDistro): Color = when (distro) {
    LinuxDistro.ANDROID_SH -> Color(0xFF3DDC84)
    LinuxDistro.UBUNTU -> UbuntuOrange
    LinuxDistro.ALPINE -> AlpineBlue
    LinuxDistro.DEBIAN -> Color(0xFFD70A53)
    LinuxDistro.ARCH -> Color(0xFF1793D1)
    LinuxDistro.FEDORA -> Color(0xFF51A2DA)
    LinuxDistro.KALI -> Color(0xFF367BF0)
}

@Composable
fun LinuxRootfsWindow(
    env: RootfsEnvironmentState,
    onRefresh: () -> Unit,
    onDownloadDistro: (LinuxDistro) -> Unit,
    onImportArchive: (LinuxDistro) -> Unit,
    onRemoveDistro: (LinuxDistro) -> Unit,
    onImportProot: () -> Unit,
    onCancelOperation: () -> Unit,
    onOpenTerminalDistro: (LinuxDistro) -> Unit,
    onExploreRootfs: (String) -> Unit,
    onLaunchAvfTerminal: () -> Unit,
    onToggleKeepAlive: () -> Unit,
    onApplyPhantomFix: () -> Unit,
    onCopyAdbCommand: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalFluentTokens.current

    FluentGlassSurface(
        modifier = modifier
            .fluentWindowSize(portraitMaxWidth = 580.dp, portraitMaxHeight = 650.dp)
            .testTag("linux_rootfs_window"),
        cornerRadius = 20.dp,
        shadowElevation = 22.dp,
        isWindowSurface = true
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            FluentWindowChrome(
                title = "Ubuntu OS & Linux RootFS",
                icon = Icons.Rounded.DeveloperBoard,
                onClose = onClose,
                accentStart = UbuntuOrange,
                accentEnd = UbuntuAubergine
            )
            HorizontalDivider(color = tokens.cardBorder)

            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Active Progress banner
                if (env.isBusy) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = UbuntuOrange.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, UbuntuOrange.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = env.progressMessage.ifEmpty { "Memproses..." },
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                    color = tokens.inkPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = onCancelOperation) {
                                    Text("Batal", color = FluentDanger)
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            if (env.progressFraction != null) {
                                LinearProgressIndicator(
                                    progress = { env.progressFraction },
                                    color = UbuntuOrange,
                                    trackColor = tokens.cardBorder,
                                    strokeCap = StrokeCap.Round,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                )
                            } else {
                                LinearProgressIndicator(
                                    color = UbuntuOrange,
                                    trackColor = tokens.cardBorder,
                                    strokeCap = StrokeCap.Round,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                )
                            }
                        }
                    }
                }

                if (env.lastError != null && !env.isBusy) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = FluentDanger.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, FluentDanger.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = env.lastError,
                            style = MaterialTheme.typography.bodySmall,
                            color = FluentDanger,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                // Environment / Runtime status card
                FluentSectionCard {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Status Mesin Linux",
                                style = MaterialTheme.typography.titleSmall,
                                color = tokens.inkPrimary
                            )
                            IconButton(onClick = onRefresh) {
                                Icon(
                                    Icons.Outlined.Refresh,
                                    contentDescription = "Periksa ulang lingkungan",
                                    tint = tokens.inkSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        EnvStatusRow("Arsitektur CPU", "${env.cpuAbi} (API ${env.androidSdk})", tokens.accent)
                        EnvStatusRow(
                            "Backend Aktif",
                            env.preferredLinuxBackend.label,
                            if (env.isRootAvailable || env.isProotAvailable) FluentSuccess else FluentWarning
                        )
                        EnvStatusRow(
                            "Akses Root (su)",
                            if (env.isRootAvailable) "Tersedia (${env.suPath})" else "Tidak (Non-Root)",
                            if (env.isRootAvailable) FluentSuccess else tokens.inkSecondary
                        )
                        EnvStatusRow(
                            "Sumber PRoot",
                            env.prootSourceLabel,
                            if (env.isProotAvailable) FluentSuccess else FluentWarning
                        )
                        EnvStatusRow(
                            "Exec filesDir (W^X)",
                            if (env.isFilesDirExecBlocked) "Dibatasi SELinux" else "Diizinkan",
                            if (env.isFilesDirExecBlocked) FluentWarning else FluentSuccess
                        )
                        EnvStatusRow(
                            "Server elevated",
                            if (env.isElevatedServerRunning) "Aktif (Android /sh: elevated <perintah>)" else "Mati (nyalakan di Pusat Izin)",
                            if (env.isElevatedServerRunning) FluentSuccess else tokens.inkSecondary
                        )
                    }
                }

                // Kartu semua distro (Ubuntu, Alpine, Debian, Arch, Fedora, Kali)
                LinuxDistro.entries.filter { it != LinuxDistro.ANDROID_SH }.forEach { distro ->
                    val status = env.statusOf(distro)
                    val unsupportedAbi = distro.arm64Only && !env.cpuAbi.startsWith("arm64")
                    DistroCard(
                        status = status,
                        brandColor = distroBrandColor(distro),
                        description = if (unsupportedAbi) {
                            "${distro.description} Tidak tersedia untuk ABI ${env.cpuAbi}; gunakan Alpine/Debian."
                        } else {
                            distro.description
                        },
                        busy = env.isBusy,
                        onDownload = { onDownloadDistro(distro) },
                        onImport = { onImportArchive(distro) },
                        onOpenTerminal = { onOpenTerminalDistro(distro) },
                        onExplore = { onExploreRootfs(status.rootfsPath) },
                        onRemove = { onRemoveDistro(distro) }
                    )
                }

                // Non-Root PRoot Helper Card
                FluentSectionCard {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Rounded.Security,
                                contentDescription = null,
                                tint = if (env.isProotAvailable) FluentSuccess else FluentWarning,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Mode Non-Root (PRoot Binary)",
                                style = MaterialTheme.typography.titleSmall,
                                color = tokens.inkPrimary
                            )
                        }
                        Text(
                            text = when {
                                env.isProotAvailable -> "Binary proot aktif dari ${env.prootSourceLabel}. Ubuntu & Alpine siap menjalankan bash/apt tanpa root!"
                                env.isFilesDirExecBlocked -> "Android API ${env.androidSdk} memblokir eksekusi dari filesDir (W^X SELinux). Untuk jalan maksimal TANPA ROOT, taruh libproot.so (+ libproot-loader.so & libtalloc.so) ke app/src/main/jniLibs/${env.cpuAbi}/ lalu build ulang APK, atau push binary ke /data/local/tmp/proot lewat Wireless Debugging."
                                else -> "Impor binary 'proot' (${env.cpuAbi}) agar Ubuntu & Alpine bisa menjalankan apt/bash langsung tanpa root dan tanpa Termux."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.inkSecondary
                        )
                        OutlinedButton(
                            onClick = onImportProot,
                            enabled = !env.isBusy,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("import_proot_button")
                        ) {
                            Icon(Icons.Outlined.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(if (env.isProotAvailable) "Ganti Binary proot" else "Impor Binary proot")
                        }
                    }
                }

                // Sesi latar belakang: penjaga sesi + status Phantom Process Killer (Phase 1)
                BackgroundSessionCard(
                    phantom = env.phantom,
                    keepAliveRunning = env.keepAliveRunning,
                    onToggleKeepAlive = onToggleKeepAlive,
                    onApplyPhantomFix = onApplyPhantomFix,
                    onCopyAdbCommand = onCopyAdbCommand
                )

                // Snapshot / Backup / Restore rootfs lewat winmobile-daemon (Phase 3)
                SnapshotCard(env = env)

                // Official Android 15/16 AVF Debian VM detection
                if (env.isAvfTerminalInstalled) {
                    FluentSectionCard {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Rounded.Memory, contentDescription = null, tint = FluentSuccess)
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text(
                                        "Debian VM Resmi (Android AVF)",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = tokens.inkPrimary
                                    )
                                    Text(
                                        "Terdeteksi di sistem perangkat ini",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = FluentSuccess
                                    )
                                }
                            }
                            Button(
                                onClick = onLaunchAvfTerminal,
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Buka")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DistroCard(
    status: DistroStatus,
    brandColor: Color,
    description: String,
    busy: Boolean,
    onDownload: () -> Unit,
    onImport: () -> Unit,
    onOpenTerminal: () -> Unit,
    onExplore: () -> Unit,
    onRemove: () -> Unit
) {
    val tokens = LocalFluentTokens.current
    val distro = status.distro

    FluentSectionCard {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(brandColor),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = distro.displayName.take(1),
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            text = status.osReleasePretty.ifEmpty { distro.displayName },
                            style = MaterialTheme.typography.titleSmall,
                            color = tokens.inkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (status.installed) {
                                val pkgSuffix = if (status.packageCount > 0) " • ${status.packageCount} paket" else ""
                                "Terpasang • ${SystemIntegrationHelper.formatBytes(status.sizeBytes)}$pkgSuffix • ${distro.packageTool}"
                            } else {
                                "Belum terpasang • Unduhan ${distro.approxSizeLabel} • ${distro.packageTool}"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (status.installed) FluentSuccess else tokens.inkSecondary
                        )
                    }
                }
                if (status.installed) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = "Terpasang",
                        tint = FluentSuccess,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = tokens.inkSecondary
            )
            Spacer(Modifier.height(10.dp))

            if (status.installed) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onOpenTerminal,
                        enabled = !busy,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = brandColor,
                            contentColor = Color.White
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Terminal, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Terminal")
                    }
                    OutlinedButton(
                        onClick = onExplore,
                        enabled = !busy,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("RootFS")
                    }
                    IconButton(
                        onClick = onRemove,
                        enabled = !busy
                    ) {
                        Icon(
                            Icons.Outlined.DeleteOutline,
                            contentDescription = "Hapus rootfs",
                            tint = FluentDanger
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onDownload,
                        enabled = !busy,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = brandColor,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("download_${distro.id}_button")
                    ) {
                        Icon(Icons.Outlined.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Unduh")
                    }
                    OutlinedButton(
                        onClick = onImport,
                        enabled = !busy,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Outlined.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Impor .tar.gz")
                    }
                }
            }
        }
    }
}

@Composable
private fun EnvStatusRow(label: String, value: String, valueColor: Color) {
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
