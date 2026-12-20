package com.example.ui.screens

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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.ElevatedModeViewModel
import com.example.ui.components.FluentSectionCard
import com.example.ui.theme.FluentSuccess
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalFluentTokens

/**
 * Kartu "Mode Elevated" di Pusat Izin: pairing Wireless Debugging, menyalakan server Shizuku yang
 * ditanam, dan mengaktifkan seluruh izin sistem lewat ADB, tanpa PC dan tanpa root.
 */
@Composable
fun ElevatedModeCard(viewModel: ElevatedModeViewModel = viewModel()) {
    val tokens = LocalFluentTokens.current
    val ui by viewModel.state.collectAsState()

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

            if (!ui.supported) {
                Text(
                    text = "Mode elevated memakai Debugging nirkabel sehingga butuh Android 11 atau lebih baru.",
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.inkSecondary
                )
            } else {
                Text(
                    text = "1) Aktifkan Debugging nirkabel (Opsi Pengembang), lalu buka \"Pairing perangkat dengan kode\". " +
                        "Dialog itu hilang bila Anda pindah aplikasi, jadi tampilkan bersama aplikasi ini (layar terbagi atau jendela mengambang). " +
                        "2) Isi port dan kode, tekan Pairing (cukup sekali). 3) Nyalakan server atau aktifkan izin.",
                    style = MaterialTheme.typography.bodySmall,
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
                    Button(
                        onClick = viewModel::pair,
                        enabled = !ui.busy && ui.pairingPort.isNotEmpty() && ui.pairingCode.length == 6,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Pairing", maxLines = 1)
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
                        onClick = viewModel::grantAllViaAdb,
                        enabled = !ui.busy,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Aktifkan izin (ADB)", maxLines = 1)
                    }
                }

                if (ui.log.isNotEmpty()) {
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
                    OutlinedButton(
                        onClick = viewModel::clearLog,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Bersihkan log", maxLines = 1)
                    }
                }
            }
        }
    }
}
