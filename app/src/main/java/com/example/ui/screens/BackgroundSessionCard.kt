package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.PhantomRisk
import com.example.data.PhantomState
import com.example.ui.components.FluentSectionCard
import com.example.ui.theme.FluentDanger
import com.example.ui.theme.FluentSuccess
import com.example.ui.theme.FluentWarning
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalFluentTokens

/**
 * Kartu "Sesi Latar Belakang" di Linux Manager (Phase 1):
 * - menampilkan status Phantom Process Killer (Android 12+),
 * - tombol menyalakan/mematikan Foreground Service penjaga sesi Linux,
 * - perintah ADB satu baris (atau perbaikan langsung bila WRITE_SECURE_SETTINGS sudah di-grant).
 */
@Composable
fun BackgroundSessionCard(
    phantom: PhantomState,
    keepAliveRunning: Boolean,
    onToggleKeepAlive: () -> Unit,
    onApplyPhantomFix: () -> Unit,
    onCopyAdbCommand: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalFluentTokens.current
    val (riskLabel, riskColor) = when (phantom.risk) {
        PhantomRisk.NOT_APPLICABLE -> "Tidak berlaku (Android < 12)" to tokens.inkSecondary
        PhantomRisk.PROTECTED -> "Terlindungi" to FluentSuccess
        PhantomRisk.AT_RISK -> "Berisiko dimatikan" to FluentDanger
        PhantomRisk.UNKNOWN -> "Belum bisa dipastikan" to FluentWarning
    }
    val needsFix = phantom.risk == PhantomRisk.AT_RISK || phantom.risk == PhantomRisk.UNKNOWN

    FluentSectionCard(modifier = modifier.testTag("background_session_card")) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Rounded.Security,
                    contentDescription = null,
                    tint = riskColor,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Sesi Latar Belakang & Phantom Process Killer",
                    style = MaterialTheme.typography.titleSmall,
                    color = tokens.inkPrimary
                )
            }

            StatusLine("Phantom Process Killer", riskLabel, riskColor)
            StatusLine(
                "max_phantom_processes",
                phantom.maxPhantomProcesses?.toString() ?: "Tidak terbaca",
                tokens.inkSecondary
            )
            StatusLine(
                "Penjaga sesi (foreground service)",
                if (keepAliveRunning) "Aktif" else "Mati",
                if (keepAliveRunning) FluentSuccess else tokens.inkSecondary
            )

            Text(
                text = "Penjaga sesi menjaga proses aplikasi tetap hidup di latar belakang. " +
                    "Proses anak (PRoot) di Android 12+ tetap bisa dimatikan sistem sampai pembatasan " +
                    "proses fantom dimatikan lewat ADB.",
                style = MaterialTheme.typography.bodySmall,
                color = tokens.inkSecondary
            )

            Button(
                onClick = onToggleKeepAlive,
                shape = RoundedCornerShape(10.dp),
                colors = if (keepAliveRunning) {
                    ButtonDefaults.buttonColors(containerColor = FluentDanger, contentColor = Color.White)
                } else {
                    ButtonDefaults.buttonColors()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("toggle_keepalive_button")
            ) {
                Text(if (keepAliveRunning) "Matikan Penjaga Sesi" else "Nyalakan Penjaga Sesi")
            }

            if (needsFix) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { onCopyAdbCommand(phantom.adbCommand) },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Salin ADB Fantom", maxLines = 1)
                    }
                    if (phantom.canWriteSecureSettings) {
                        OutlinedButton(
                            onClick = onApplyPhantomFix,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Matikan Pemantauan", maxLines = 1)
                        }
                    } else {
                        OutlinedButton(
                            onClick = { onCopyAdbCommand(phantom.adbGrantCommand) },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Salin ADB Izin", maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusLine(label: String, value: String, valueColor: Color) {
    val tokens = LocalFluentTokens.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = tokens.inkSecondary,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(8.dp))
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
