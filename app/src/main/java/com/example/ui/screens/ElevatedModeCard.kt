package com.example.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.PrivilegeBridgeState
import com.example.ui.ElevatedModeViewModel
import com.example.ui.components.FluentSectionCard
import com.example.ui.theme.FluentSuccess
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalFluentTokens

/**
 * Kartu "Mode Elevated" di Pusat Izin: pairing Wireless Debugging (lewat notifikasi), menyalakan
 * server Shizuku yang ditanam, dan mengaktifkan seluruh izin sistem (lewat server bila aktif, selain itu
 * lewat ADB), tanpa PC dan tanpa root.
 * Di bagian bawah ada "cara lain" (root, atau perintah untuk dijalankan dari PC) yang dulu berada di
 * kartu terpisah "Shizuku / Wireless ADB / Root".
 */
@Composable
fun ElevatedModeCard(
    privilegeBridge: PrivilegeBridgeState = PrivilegeBridgeState(),
    onGrantAllViaRoot: () -> Unit = {},
    onCopyAdbGrantScript: () -> Unit = {},
    onCopyAdbProotPush: () -> Unit = {},
    viewModel: ElevatedModeViewModel = viewModel()
) {
    val tokens = LocalFluentTokens.current
    val ui by viewModel.state.collectAsState()
    val context = LocalContext.current

    // Android 13+: kolom kode ada di notifikasi, jadi izin notifikasi wajib.
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) viewModel.startNotificationPairing() else viewModel.onNotificationPermissionDenied()
    }
    val onPairViaNotification: () -> Unit = {
        val needsPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        if (needsPermission) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            viewModel.startNotificationPairing()
        }
    }
    val onCopyLog: () -> Unit = {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("Log Mode Elevated", ui.log))
    }

    FluentSectionCard {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Rounded.Terminal,
                    contentDescription = null,
                    tint = tokens.accent,
                    modifier = Modifier.size(19.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Mode Elevated (tanpa PC)",
                    style = MaterialTheme.typography.titleSmall,
                    color = tokens.inkPrimary,
                    modifier = Modifier.weight(1f)
                )
                if (ui.serverRunning) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = FluentSuccess.copy(alpha = 0.16f)
                    ) {
                        Text(
                            text = "Server aktif",
                            style = MaterialTheme.typography.labelSmall,
                            color = FluentSuccess,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            Text(
                text = buildString {
                    append("WRITE_SECURE_SETTINGS: ${if (privilegeBridge.hasWriteSecureSettings) "Aktif" else "Belum"}")
                    append(" \u2022 DUMP: ${if (privilegeBridge.hasDumpPermission) "Aktif" else "Belum"}")
                    append(" \u2022 ADB: ${if (privilegeBridge.isAdbEnabled) "Aktif" else "Mati"}")
                    append(" \u2022 Server: ${if (ui.serverRunning) "Aktif" else "Mati"}")
                },
                style = TextStyle(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 10.5.sp,
                    color = tokens.inkSecondary
                )
            )

            if (!ui.supported) {
                Text(
                    text = "Mode elevated memakai Debugging nirkabel sehingga butuh Android 11 atau lebih baru.",
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.inkSecondary
                )
            } else {
                Text(
                    text = "Pairing (cukup sekali): 1) Aktifkan Debugging nirkabel di Opsi Pengembang. " +
                        "2) Tekan \"Pairing lewat notifikasi\" di bawah. " +
                        "3) Buka Pengaturan \u2192 Opsi pengembang \u2192 Debugging nirkabel \u2192 Pairing perangkat dengan kode, lalu TETAP di layar itu. " +
                        "4) Tarik layar notifikasi, ketuk \"Masukkan kode pairing\", ketik 6 angka dari dialog. " +
                        "5) Setelah ada pesan berhasil, kembali ke sini untuk menyalakan server atau mengaktifkan izin.",
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.inkSecondary
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onPairViaNotification,
                        enabled = !ui.busy,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Pairing lewat notifikasi", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = viewModel::openDeveloperSettings,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Buka Opsi Pengembang", maxLines = 1)
                    }
                }

                Text(
                    text = "Cara manual (butuh layar terbagi atau jendela mengambang):",
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.inkSecondary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = ui.pairingPort,
                        onValueChange = viewModel::onPairingPortChange,
                        label = { Text("Port pairing") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = ui.pairingCode,
                        onValueChange = viewModel::onPairingCodeChange,
                        label = { Text("Kode 6 angka") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = viewModel::detectPairingPort,
                        enabled = !ui.busy,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Deteksi port", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = viewModel::pair,
                        enabled = !ui.busy && ui.pairingPort.isNotEmpty() && ui.pairingCode.length == 6,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Pairing manual", maxLines = 1)
                    }
                }

                OutlinedTextField(
                    value = ui.connectPort,
                    onValueChange = viewModel::onConnectPortChange,
                    label = { Text("Port koneksi (kosong = otomatis)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = viewModel::startServer,
                        enabled = !ui.busy,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(if (ui.serverRunning) "Mulai ulang server" else "Nyalakan server", maxLines = 1)
                    }
                    Button(
                        onClick = viewModel::grantAll,
                        enabled = !ui.busy,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Aktifkan izin", maxLines = 1)
                    }
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    OutlinedButton(
                        onClick = viewModel::disablePhantomKiller,
                        enabled = !ui.busy,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Matikan Phantom Process Killer", maxLines = 1)
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Otomatis saat server menyala: aktifkan izin dan matikan Phantom Process Killer bila belum.",
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.inkSecondary,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Switch(
                        checked = ui.autoApply,
                        onCheckedChange = viewModel::onAutoApplyChange
                    )
                }

                if (ui.log.isNotEmpty()) {
                    SelectionContainer {
                        Text(
                            text = ui.log,
                            style = TextStyle(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 10.sp,
                                color = tokens.inkSecondary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 140.dp)
                                .verticalScroll(rememberScrollState())
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onCopyLog,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Salin log", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = viewModel::clearLog,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Bersihkan log", maxLines = 1)
                        }
                    }
                }
            }

            // Cara lain: root (bila ada) dan perintah untuk dijalankan dari komputer.
            Text(
                text = "Cara lain (root atau komputer):",
                style = MaterialTheme.typography.labelSmall,
                color = tokens.inkSecondary
            )
            if (privilegeBridge.isRootAvailable) {
                Button(
                    onClick = onGrantAllViaRoot,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = FluentSuccess, contentColor = Color.White),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Aktifkan semua izin via Root (su)")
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
        }
    }
}
