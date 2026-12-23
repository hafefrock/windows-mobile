package com.example.ui.screens

import android.content.Intent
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
import androidx.compose.material.icons.rounded.DeveloperBoard
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.LinuxGuiActivity
import com.example.data.WaylandNative
import com.example.data.WaylandSession
import com.example.ui.components.FluentSectionCard
import com.example.ui.theme.FluentSuccess
import com.example.ui.theme.LocalFluentTokens

/**
 * Kartu "Aplikasi Linux (GUI)" di Linux Manager (Phase 6): status display server Wayland dan
 * tombol membuka layar Aplikasi Linux ([LinuxGuiActivity]).
 */
@Composable
fun DisplayServerCard(modifier: Modifier = Modifier) {
    val tokens = LocalFluentTokens.current
    val context = LocalContext.current
    val running by WaylandSession.running.collectAsState()
    val windows by WaylandSession.windows.collectAsState()

    FluentSectionCard(modifier = modifier.testTag("display_server_card")) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Rounded.DeveloperBoard,
                    contentDescription = null,
                    tint = if (running) FluentSuccess else tokens.inkSecondary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Aplikasi Linux (GUI, Wayland)",
                    style = MaterialTheme.typography.titleSmall,
                    color = tokens.inkPrimary
                )
            }
            val status = when {
                !WaylandNative.isAvailable -> "Library display server tidak ada di APK"
                running -> "Server berjalan, ${windows.size} jendela terbuka"
                else -> "Server mati"
            }
            Text(
                text = status,
                style = MaterialTheme.typography.bodySmall,
                color = if (running) FluentSuccess else tokens.inkSecondary
            )
            Text(
                text = "Jalankan aplikasi Wayland dari distro lewat perintah `${WaylandSession.GUEST_HELPER} <aplikasi>`. " +
                    "Rendering masih lewat CPU (tanpa akselerasi GPU).",
                style = MaterialTheme.typography.bodySmall,
                color = tokens.inkSecondary
            )
            Button(
                onClick = { context.startActivity(Intent(context, LinuxGuiActivity::class.java)) },
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("open_linux_gui_button")
            ) {
                Text("Buka Aplikasi Linux")
            }
        }
    }
}
