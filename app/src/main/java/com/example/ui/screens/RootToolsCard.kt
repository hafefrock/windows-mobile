package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.ui.components.FluentSectionCard
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalFluentTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

// Phase 4: alat khusus root (LXC, iptables, USB). Perintahnya tetap, kecuali nama container yang divalidasi.

private val CONTAINER_NAME = Regex("[A-Za-z0-9_][A-Za-z0-9_.-]{0,63}")

private const val LXC_LIST =
    "command -v lxc-ls >/dev/null || { echo 'LXC tidak terpasang (butuh kernel custom dan paket lxc).'; exit 1; }; lxc-ls -f"

private const val IPTABLES_LIST = "echo '== filter =='; iptables -S; echo '== nat =='; iptables -t nat -S"

private const val USB_LIST =
    "for d in /sys/bus/usb/devices/*; do [ -f \"\$d/idVendor\" ] || continue; " +
        "echo \"\$(cat \$d/idVendor):\$(cat \$d/idProduct) \$(cat \$d/product 2>/dev/null)\"; done; " +
        "echo '== /dev/bus/usb =='; ls -lR /dev/bus/usb"

private suspend fun runAsRoot(command: String): String = withContext(Dispatchers.IO) {
    runCatching {
        val process = ProcessBuilder("su", "-c", command).redirectErrorStream(true).start()
        val output = StringBuilder()
        // Keluaran dibaca di thread lain agar batas waktu tetap berlaku.
        val reader = thread(isDaemon = true) {
            runCatching {
                process.inputStream.bufferedReader().forEachLine {
                    synchronized(output) { if (output.length < 20_000) output.appendLine(it) }
                }
            }
        }
        val finished = process.waitFor(30, TimeUnit.SECONDS)
        if (!finished) process.destroy()
        reader.join(1_000)
        val text = synchronized(output) { output.toString().trim() }
        when {
            !finished -> "$text\n[dihentikan: lebih dari 30 detik]"
            text.isEmpty() -> "Selesai (kode keluar ${process.exitValue()})."
            else -> text
        }
    }.getOrElse { "Gagal menjalankan su: ${it.localizedMessage}" }
}

@Composable
fun RootToolsCard(isRootAvailable: Boolean) {
    // Sebagian pengelola root tidak menaruh su di jalur yang dikenal; cek juga PATH.
    val hasRoot = isRootAvailable || remember {
        System.getenv("PATH").orEmpty().split(':').any { File(it, "su").exists() }
    }
    if (!hasRoot) return

    val tokens = LocalFluentTokens.current
    val scope = rememberCoroutineScope()
    var container by remember { mutableStateOf("") }
    var output by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val validName = CONTAINER_NAME.matches(container)

    fun run(command: String) {
        busy = true
        output = "Menjalankan..."
        scope.launch {
            output = runAsRoot(command)
            busy = false
        }
    }

    FluentSectionCard {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Alat Root", style = MaterialTheme.typography.titleSmall, color = tokens.inkPrimary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { run(LXC_LIST) }, enabled = !busy) { Text("LXC") }
                OutlinedButton(onClick = { run(IPTABLES_LIST) }, enabled = !busy) { Text("iptables") }
                OutlinedButton(onClick = { run(USB_LIST) }, enabled = !busy) { Text("USB") }
            }
            OutlinedTextField(
                value = container,
                onValueChange = { container = it.trim() },
                label = { Text("Nama container LXC") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { run("lxc-start -n $container && lxc-info -n $container") },
                    enabled = !busy && validName
                ) { Text("Mulai") }
                OutlinedButton(
                    onClick = { run("lxc-stop -n $container && lxc-info -n $container") },
                    enabled = !busy && validName
                ) { Text("Hentikan") }
            }
            if (output.isNotEmpty()) {
                SelectionContainer {
                    Text(
                        text = output,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = JetBrainsMonoFontFamily,
                        color = tokens.inkSecondary
                    )
                }
            }
        }
    }
}
