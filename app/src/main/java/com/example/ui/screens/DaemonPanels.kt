package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.DaemonProcess
import com.example.data.DaemonSession
import com.example.data.WinmobileDaemon
import com.example.ui.components.FluentSectionCard
import com.example.ui.theme.FluentDanger
import com.example.ui.theme.FluentSuccess
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalFluentTokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val DAEMON_MISSING =
    "winmobile-daemon tidak ada di APK ini (ABI tidak didukung atau build native gagal)."

/**
 * Daftar proses real-time dari `winmobile-daemon` (`ps`): PID, PPID, CPU%, RSS. Dimuat ulang tiap
 * 3 detik selama tab terlihat. Ketuk satu proses untuk menghentikannya (TERM) atau memaksa (KILL),
 * dengan opsi menyertakan seluruh proses anak. Hanya proses milik UID aplikasi yang terlihat.
 */
@Composable
fun DaemonProcessesPanel(daemon: WinmobileDaemon, modifier: Modifier = Modifier) {
    val tokens = LocalFluentTokens.current
    val scope = rememberCoroutineScope()
    var procs by remember { mutableStateOf<List<DaemonProcess>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var selectedPid by remember { mutableStateOf<Int?>(null) }
    var info by remember { mutableStateOf<String?>(null) }
    var infoIsError by remember { mutableStateOf(false) }
    var includeChildren by remember { mutableStateOf(true) }
    var refreshTick by remember { mutableStateOf(0) }

    LaunchedEffect(refreshTick) {
        while (true) {
            if (!daemon.isAvailable) {
                error = DAEMON_MISSING
                loading = false
                break
            }
            daemon.processes().fold(
                onSuccess = { list ->
                    procs = list.sortedWith(
                        compareByDescending<DaemonProcess> { it.cpuPercent }.thenByDescending { it.rssKb }
                    )
                    error = null
                },
                onFailure = { error = it.message }
            )
            loading = false
            delay(3000)
        }
    }

    fun terminate(pid: Int, signal: String) {
        scope.launch {
            daemon.kill(pid, signal, includeChildren).fold(
                onSuccess = {
                    info = "Sinyal $signal dikirim ke PID $pid (${it.optInt("sent")} proses)"
                    infoIsError = false
                },
                onFailure = {
                    info = "Gagal mengirim $signal ke PID $pid: ${it.message}"
                    infoIsError = true
                }
            )
            selectedPid = null
            refreshTick++
        }
    }

    Column(modifier = modifier.testTag("daemon_processes_panel"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "Proses aplikasi (via winmobile-daemon) • ${procs.size} proses",
            style = MaterialTheme.typography.titleSmall,
            color = tokens.inkPrimary
        )
        error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = FluentDanger) }
        info?.let {
            Text(
                it,
                style = MaterialTheme.typography.labelSmall,
                color = if (infoIsError) FluentDanger else FluentSuccess
            )
        }
        if (loading && error == null) {
            Text("Memuat...", style = MaterialTheme.typography.bodySmall, color = tokens.inkSecondary)
        }
        procs.take(60).forEach { p ->
            val selected = selectedPid == p.pid
            FluentSectionCard {
                Column(
                    modifier = Modifier
                        .clickable { selectedPid = if (selected) null else p.pid }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                p.name,
                                style = TextStyle(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp,
                                    color = tokens.inkPrimary
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                "PID ${p.pid} • PPID ${p.ppid} • ${p.state}",
                                style = TextStyle(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 10.5.sp,
                                    color = tokens.inkSecondary
                                )
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                "${"%.1f".format(p.cpuPercent)}% CPU",
                                style = TextStyle(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 11.sp,
                                    color = tokens.accent
                                )
                            )
                            Text(
                                "${p.rssKb / 1024} MB",
                                style = TextStyle(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 10.5.sp,
                                    color = tokens.inkSecondary
                                )
                            )
                        }
                    }
                    if (selected) {
                        if (p.cmdline.isNotEmpty()) {
                            Text(
                                p.cmdline,
                                style = TextStyle(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 10.sp,
                                    color = tokens.inkSecondary
                                ),
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = includeChildren, onCheckedChange = { includeChildren = it })
                            Text(
                                "Beserta proses anak",
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.inkSecondary
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { terminate(p.pid, "TERM") },
                                modifier = Modifier.testTag("kill_term_${p.pid}")
                            ) { Text("Hentikan") }
                            Button(
                                onClick = { terminate(p.pid, "KILL") },
                                modifier = Modifier.testTag("kill_kill_${p.pid}")
                            ) { Text("Paksa (KILL)") }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Sesi latar belakang persisten dari `winmobile-daemon`: mulai perintah (dijalankan lewat
 * `/system/bin/sh -c`), lihat daftar + status, baca log, dan hentikan. Proses terlepas lewat
 * `setsid`, jadi tetap berjalan walau jendela ditutup.
 */
@Composable
fun DaemonSessionsPanel(daemon: WinmobileDaemon, modifier: Modifier = Modifier) {
    val tokens = LocalFluentTokens.current
    val scope = rememberCoroutineScope()
    var sessions by remember { mutableStateOf<List<DaemonSession>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<String?>(null) }
    var infoIsError by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var newCommand by remember { mutableStateOf("") }
    var openLog by remember { mutableStateOf<String?>(null) }
    var logText by remember { mutableStateOf("") }
    var refreshTick by remember { mutableStateOf(0) }

    LaunchedEffect(refreshTick) {
        while (true) {
            if (!daemon.isAvailable) {
                error = DAEMON_MISSING
                break
            }
            daemon.sessions().fold(
                onSuccess = { sessions = it; error = null },
                onFailure = { error = it.message }
            )
            val name = openLog
            if (name != null) {
                daemon.sessionLog(name, 8192).onSuccess { logText = it.optString("text") }
            }
            delay(3000)
        }
    }

    fun report(message: String, isError: Boolean) {
        info = message
        infoIsError = isError
    }

    Column(modifier = modifier.testTag("daemon_sessions_panel"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "Sesi latar belakang (via winmobile-daemon)",
            style = MaterialTheme.typography.titleSmall,
            color = tokens.inkPrimary
        )
        error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = FluentDanger) }
        info?.let {
            Text(
                it,
                style = MaterialTheme.typography.labelSmall,
                color = if (infoIsError) FluentDanger else FluentSuccess
            )
        }

        FluentSectionCard {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Mulai sesi baru", style = MaterialTheme.typography.labelLarge, color = tokens.inkPrimary)
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it.take(64) },
                    label = { Text("Nama (huruf, angka, - _ .)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("session_name_field")
                )
                OutlinedTextField(
                    value = newCommand,
                    onValueChange = { newCommand = it },
                    label = { Text("Perintah (dijalankan lewat sh -c)") },
                    modifier = Modifier.fillMaxWidth().testTag("session_command_field")
                )
                Button(
                    onClick = {
                        val name = newName.trim()
                        val cmd = newCommand.trim()
                        scope.launch {
                            daemon.sessionStart(name, listOf("/system/bin/sh", "-c", cmd)).fold(
                                onSuccess = {
                                    report("Sesi '$name' berjalan (PID ${it.optInt("pid")})", false)
                                    newName = ""
                                    newCommand = ""
                                },
                                onFailure = { report("Gagal memulai sesi: ${it.message}", true) }
                            )
                            refreshTick++
                        }
                    },
                    enabled = daemon.isAvailable && newName.isNotBlank() && newCommand.isNotBlank(),
                    modifier = Modifier.testTag("session_start_button")
                ) { Text("Mulai") }
            }
        }

        if (sessions.isEmpty() && error == null) {
            Text("Belum ada sesi.", style = MaterialTheme.typography.bodySmall, color = tokens.inkSecondary)
        }
        sessions.forEach { s ->
            FluentSectionCard {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                s.name,
                                style = TextStyle(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp,
                                    color = tokens.inkPrimary
                                )
                            )
                            Text(
                                if (s.running) "Berjalan • PID ${s.pid}"
                                else "Selesai • kode keluar ${s.exitCode ?: "?"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (s.running) FluentSuccess else tokens.inkSecondary
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = {
                            if (openLog == s.name) {
                                openLog = null
                            } else {
                                openLog = s.name
                                logText = ""
                                refreshTick++
                            }
                        }) { Text(if (openLog == s.name) "Tutup Log" else "Log") }
                        if (s.running) {
                            OutlinedButton(onClick = {
                                scope.launch {
                                    daemon.sessionStop(s.name, force = false).fold(
                                        onSuccess = { report("Sesi '${s.name}' dihentikan (TERM)", false) },
                                        onFailure = { report("Gagal menghentikan: ${it.message}", true) }
                                    )
                                    refreshTick++
                                }
                            }) { Text("Hentikan") }
                            Button(onClick = {
                                scope.launch {
                                    daemon.sessionStop(s.name, force = true).fold(
                                        onSuccess = { report("Sesi '${s.name}' dipaksa berhenti (KILL)", false) },
                                        onFailure = { report("Gagal memaksa berhenti: ${it.message}", true) }
                                    )
                                    refreshTick++
                                }
                            }) { Text("Paksa") }
                        }
                    }
                    if (openLog == s.name) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 180.dp)
                                .verticalScroll(rememberScrollState())
                        ) {
                            Text(
                                logText.ifEmpty { "(log kosong)" },
                                style = TextStyle(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 10.5.sp,
                                    color = tokens.inkSecondary
                                )
                            )
                        }
                    }
                }
            }
        }
    }
}
