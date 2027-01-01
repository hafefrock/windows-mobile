package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.LinuxApp
import com.example.data.LinuxAppLauncher
import com.example.data.LinuxDistro
import com.example.data.WaylandSession

/** Daftar aplikasi Linux: pasang dan buka tanpa terminal. */
class LinuxAppsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    AppsScreen(
                        onShowWindows = { startActivity(Intent(this, LinuxGuiActivity::class.java)) },
                        onClose = { finish() }
                    )
                }
            }
        }
    }
}

@Composable
private fun AppsScreen(onShowWindows: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val running by WaylandSession.running.collectAsState()
    val activeDistro by WaylandSession.distro.collectAsState()
    val windows by WaylandSession.windows.collectAsState()
    val installing by LinuxAppLauncher.installing.collectAsState()
    val message by LinuxAppLauncher.message.collectAsState()
    val revision by LinuxAppLauncher.revision.collectAsState()
    val distros = remember { WaylandSession.installedDistros(context) }
    var chosen by remember { mutableStateOf(distros.firstOrNull()) }
    var other by remember { mutableStateOf("") }
    val distro = activeDistro ?: chosen
    val gpuAvailable = remember { WaylandSession.gpuAvailable(context) }
    var gpu by remember { mutableStateOf(WaylandSession.gpuEnabled(context)) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Aplikasi Linux",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onClose) { Text("Tutup") }
        }

        if (distro == null) {
            Text("Belum ada distro. Pasang dari Linux Manager.")
            return@Column
        }

        if (distros.size > 1 && !running) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                distros.take(3).forEach { d -> DistroButton(d, d == distro) { chosen = d } }
            }
        }

        if (gpuAvailable) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Akselerasi GPU (uji coba)", modifier = Modifier.weight(1f))
                Switch(
                    checked = gpu,
                    enabled = !running,
                    onCheckedChange = {
                        gpu = it
                        WaylandSession.setGpuEnabled(context, it)
                    }
                )
            }
        }

        if (running) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onShowWindows) { Text("Jendela (${windows.size})") }
                OutlinedButton(onClick = { WaylandSession.stop() }) { Text("Hentikan") }
            }
        }

        if (installing != null) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        if (message.isNotBlank()) Text(message, style = MaterialTheme.typography.bodySmall)
        HorizontalDivider()

        LinuxAppLauncher.catalog.forEach { app ->
            val installed = remember(distro, revision) {
                LinuxAppLauncher.isInstalled(context, distro, app)
            }
            AppRow(app, installed, installing != null,
                onInstall = { LinuxAppLauncher.install(context, distro, app) },
                onOpen = { LinuxAppLauncher.open(context, distro, app, onShowWindows) })
        }

        HorizontalDivider()
        OutlinedTextField(
            value = other,
            onValueChange = { other = it },
            singleLine = true,
            label = { Text("Aplikasi lain (nama paket)") },
            modifier = Modifier.fillMaxWidth()
        )
        val custom = LinuxAppLauncher.custom(other)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { custom?.let { LinuxAppLauncher.install(context, distro, it) } },
                enabled = custom != null && installing == null
            ) { Text("Pasang") }
            Button(
                onClick = { custom?.let { LinuxAppLauncher.open(context, distro, it, onShowWindows) } },
                enabled = custom != null && installing == null
            ) { Text("Buka") }
        }
    }
}

@Composable
private fun DistroButton(distro: LinuxDistro, selected: Boolean, onClick: () -> Unit) {
    if (selected) {
        Button(onClick = onClick) { Text(distro.displayName, maxLines = 1) }
    } else {
        OutlinedButton(onClick = onClick) { Text(distro.displayName, maxLines = 1) }
    }
}

@Composable
private fun AppRow(
    app: LinuxApp,
    installed: Boolean,
    busy: Boolean,
    onInstall: () -> Unit,
    onOpen: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("linux_app_${app.binary}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(app.name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        if (installed) {
            Button(onClick = onOpen, enabled = !busy) { Text("Buka") }
        } else {
            OutlinedButton(onClick = onInstall, enabled = !busy) { Text("Pasang") }
        }
    }
}
