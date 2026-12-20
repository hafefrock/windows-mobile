package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.PrivilegeBridgeState
import com.example.data.SpecialPermissionStatus
import com.example.data.SpecialPermissionType
import com.example.ui.components.FluentGlassSurface
import com.example.ui.components.FluentSectionCard
import com.example.ui.components.FluentWindowChrome
import com.example.ui.components.fluentWindowSize
import com.example.ui.theme.FluentSuccess
import com.example.ui.theme.FluentWarning
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalFluentTokens

@Composable
fun PermissionsHubWindow(
    permissions: List<SpecialPermissionStatus>,
    privilegeBridge: PrivilegeBridgeState,
    isDefaultLauncher: Boolean,
    onRequestPermission: (SpecialPermissionType) -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onSetDefaultLauncher: () -> Unit,
    onCopyAdbGrantScript: () -> Unit,
    onCopyAdbProotPush: () -> Unit,
    onGrantAllViaRoot: () -> Unit,
    onOpenDeveloperSettings: () -> Unit,
    onOpenShizuku: () -> Unit,
    onRefresh: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalFluentTokens.current
    val grantedCount = permissions.count { it.granted } +
        (if (isDefaultLauncher) 1 else 0) +
        (if (privilegeBridge.isAccessibilityEnabled) 1 else 0)
    val totalCount = permissions.size + 2

    FluentGlassSurface(
        modifier = modifier
            .fluentWindowSize(portraitMaxWidth = 560.dp, portraitMaxHeight = 640.dp)
            .testTag("permissions_hub_window"),
        cornerRadius = 20.dp,
        shadowElevation = 22.dp,
        isWindowSurface = true
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            FluentWindowChrome(
                title = "Pusat Izin Sistem ($grantedCount/$totalCount)",
                icon = Icons.Rounded.AdminPanelSettings,
                onClose = onClose,
                accentStart = Color(0xFF0EA5E9),
                accentEnd = Color(0xFF0369A1)
            )
            HorizontalDivider(color = tokens.cardBorder)

            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = tokens.accent.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, tokens.accent.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = null,
                            tint = tokens.accent,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "Ini adalah seluruh izin tingkat tinggi resmi Android untuk aplikasi non-Play Store tanpa root. Pembatasan kernel SELinux tetap dijaga oleh OS dan tidak dapat dihapus tanpa akses root.",
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.inkPrimary
                        )
                    }
                }

                // Default HOME role card
                PermissionRowCard(
                    title = "Launcher Beranda Bawaan (HOME)",
                    description = "Hubungkan Windows Mobile penuh ke tombol Beranda & navigasi Android.",
                    granted = isDefaultLauncher,
                    onClick = onSetDefaultLauncher
                )

                // Accessibility Service for native desktop global actions
                PermissionRowCard(
                    title = "Aksesibilitas (Aksi Global Desktop)",
                    description = "Aktifkan Kunci Layar, Screenshot, Recent Apps, Panel Notifikasi, & Dialog Daya dari Power Menu.",
                    granted = privilegeBridge.isAccessibilityEnabled,
                    onClick = onOpenAccessibilitySettings
                )

                permissions.forEach { perm ->
                    PermissionRowCard(
                        title = perm.title,
                        description = perm.description,
                        granted = perm.granted,
                        onClick = { onRequestPermission(perm.type) }
                    )
                }

                // Shizuku / Wireless ADB / Root Bridge
                FluentSectionCard {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Terminal, contentDescription = null, tint = tokens.accent, modifier = Modifier.size(19.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Shizuku / Wireless ADB / Root",
                                style = MaterialTheme.typography.titleSmall,
                                color = tokens.inkPrimary
                            )
                        }
                        Text(
                            text = buildString {
                                append("WRITE_SECURE_SETTINGS: ${if (privilegeBridge.hasWriteSecureSettings) "Aktif" else "Belum"}")
                                append(" • DUMP: ${if (privilegeBridge.hasDumpPermission) "Aktif" else "Belum"}")
                                append(" • ADB: ${if (privilegeBridge.isAdbEnabled) "Aktif" else "Mati"}")
                                append(" • Server elevated: ${if (privilegeBridge.isElevatedServerRunning) "Aktif" else "Mati"}")
                            },
                            style = TextStyle(fontFamily = JetBrainsMonoFontFamily, fontSize = 10.5.sp, color = tokens.inkSecondary)
                        )
                        if (privilegeBridge.isRootAvailable) {
                            Button(
                                onClick = onGrantAllViaRoot,
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = FluentSuccess, contentColor = Color.White),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Aktifkan Semua Izin via Root (su)")
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = onCopyAdbGrantScript,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Salin ADB Izin", maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = onCopyAdbProotPush,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Salin PRoot", maxLines = 1)
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = onOpenDeveloperSettings,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Wireless ADB", maxLines = 1)
                            }
                            if (privilegeBridge.isShizukuInstalled) {
                                OutlinedButton(
                                    onClick = onOpenShizuku,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Buka Shizuku", maxLines = 1)
                                }
                            }
                        }
                    }
                }

                // Phase 4: mode elevated bawaan aplikasi (pairing, server Shizuku tertanam, izin via ADB)
                ElevatedModeCard()

                Spacer(Modifier.height(4.dp))
                OutlinedButton(
                    onClick = onRefresh,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Periksa Ulang Status Izin")
                }
            }
        }
    }
}

@Composable
private fun PermissionRowCard(
    title: String,
    description: String,
    granted: Boolean,
    onClick: () -> Unit
) {
    val tokens = LocalFluentTokens.current
    FluentSectionCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        color = tokens.inkPrimary
                    )
                    if (granted) {
                        Spacer(Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = "Aktif",
                            tint = FluentSuccess,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.inkSecondary
                )
            }
            Spacer(Modifier.width(10.dp))
            if (granted) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = FluentSuccess.copy(alpha = 0.16f)
                ) {
                    Text(
                        text = "Aktif",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = FluentSuccess,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            } else {
                Button(
                    onClick = onClick,
                    shape = RoundedCornerShape(9.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = FluentWarning,
                        contentColor = Color(0xFF1A1200)
                    )
                ) {
                    Text("Izinkan", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}
