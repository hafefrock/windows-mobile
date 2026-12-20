package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.DaemonMessage
import com.example.data.LinuxDistro
import com.example.data.RootfsEnvironmentState
import com.example.data.WinmobileDaemon
import com.example.ui.components.FluentSectionCard
import com.example.ui.theme.FluentDanger
import com.example.ui.theme.FluentSuccess
import com.example.ui.theme.LocalFluentTokens
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class SnapshotItem(val name: String, val path: String, val bytes: Long)

/**
 * Kartu Snapshot / Backup / Restore rootfs (Phase 3), memakai `winmobile-daemon`.
 *
 * Mandiri: tidak butuh perubahan ViewModel. Snapshot disimpan di `filesDir/snapshots/<distro>/`
 * sebagai `.tar.zst`. Memulihkan snapshot MENGGANTI rootfs yang ada, jadi butuh ketukan kedua
 * sebagai konfirmasi.
 */
@Composable
fun SnapshotCard(
    env: RootfsEnvironmentState,
    modifier: Modifier = Modifier
) {
    val tokens = LocalFluentTokens.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val daemon = remember { WinmobileDaemon(context.applicationContext) }

    val installed = env.statuses.values
        .filter { it.installed && it.rootfsPath.isNotEmpty() && it.distro != LinuxDistro.ANDROID_SH }
        .sortedBy { it.distro.displayName }

    var busyDistro by remember { mutableStateOf<String?>(null) }
    var stage by remember { mutableStateOf("") }
    var fraction by remember { mutableStateOf<Float?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var messageIsError by remember { mutableStateOf(false) }
    var confirmRestoreId by remember { mutableStateOf<String?>(null) }
    var snapshots by remember { mutableStateOf<Map<String, List<SnapshotItem>>>(emptyMap()) }
    var reloadTick by remember { mutableStateOf(0) }

    fun snapshotDir(distro: LinuxDistro) = File(context.filesDir, "snapshots/${distro.id}")

    LaunchedEffect(env.statuses, reloadTick) {
        if (!daemon.isAvailable) return@LaunchedEffect
        val result = mutableMapOf<String, List<SnapshotItem>>()
        for (s in installed) {
            daemon.snapshotList(snapshotDir(s.distro)).onSuccess { data ->
                val arr = data.optJSONArray("snapshots")
                result[s.distro.id] = List(arr?.length() ?: 0) { i ->
                    val o = arr!!.getJSONObject(i)
                    SnapshotItem(o.optString("name"), o.optString("path"), o.optLong("bytes", 0L))
                }
            }
        }
        snapshots = result
    }

    fun onProgress(p: DaemonMessage.Progress) {
        stage = p.stage
        fraction = if (p.total > 0) (p.done.toFloat() / p.total.toFloat()).coerceIn(0f, 1f) else null
    }

    FluentSectionCard(modifier = modifier.testTag("snapshot_card")) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Rounded.Memory,
                    contentDescription = null,
                    tint = FluentSuccess,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "Snapshot & Backup RootFS",
                    style = MaterialTheme.typography.titleSmall,
                    color = tokens.inkPrimary
                )
            }

            when {
                !daemon.isAvailable -> Text(
                    "winmobile-daemon tidak ada di APK ini (ABI tidak didukung atau build native gagal).",
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.inkSecondary
                )
                installed.isEmpty() -> Text(
                    "Belum ada distro terpasang untuk dibackup.",
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.inkSecondary
                )
                else -> installed.forEach { s ->
                    val distro = s.distro
                    val list = snapshots[distro.id].orEmpty()
                    val latest = list.firstOrNull()
                    val thisBusy = busyDistro == distro.id
                    val anyBusy = busyDistro != null || env.isBusy

                    Text(
                        distro.displayName,
                        style = MaterialTheme.typography.labelLarge,
                        color = tokens.inkPrimary
                    )
                    Text(
                        if (latest == null) "Belum ada snapshot"
                        else "${list.size} snapshot, terbaru: ${latest.name} (${latest.bytes / 1_048_576} MB)",
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.inkSecondary
                    )
                    if (thisBusy) {
                        val f = fraction
                        if (f != null) {
                            LinearProgressIndicator(
                                progress = { f },
                                strokeCap = StrokeCap.Round,
                                modifier = Modifier.fillMaxWidth().height(6.dp)
                            )
                        } else {
                            LinearProgressIndicator(
                                strokeCap = StrokeCap.Round,
                                modifier = Modifier.fillMaxWidth().height(6.dp)
                            )
                        }
                        Text(stage, style = MaterialTheme.typography.labelSmall, color = tokens.inkSecondary)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                confirmRestoreId = null
                                message = null
                                busyDistro = distro.id
                                fraction = null
                                scope.launch {
                                    val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
                                    val out = File(snapshotDir(distro), "${distro.id}-$stamp.tar.zst")
                                    daemon.snapshotCreate(File(s.rootfsPath), out, ::onProgress)
                                        .onSuccess {
                                            message = "Snapshot ${distro.displayName} dibuat: ${out.name}"
                                            messageIsError = false
                                        }
                                        .onFailure {
                                            message = "Gagal membuat snapshot: ${it.message}"
                                            messageIsError = true
                                        }
                                    busyDistro = null
                                    reloadTick++
                                }
                            },
                            enabled = !anyBusy,
                            modifier = Modifier.testTag("snapshot_create_${distro.id}")
                        ) { Text("Buat Snapshot") }

                        OutlinedButton(
                            onClick = {
                                if (confirmRestoreId != distro.id) {
                                    confirmRestoreId = distro.id
                                    message = "Memulihkan akan MENGGANTI isi ${distro.displayName} saat ini. Ketuk sekali lagi untuk melanjutkan."
                                    messageIsError = true
                                } else {
                                    confirmRestoreId = null
                                    message = null
                                    busyDistro = distro.id
                                    fraction = null
                                    scope.launch {
                                        daemon.snapshotRestore(File(latest!!.path), File(s.rootfsPath), ::onProgress)
                                            .onSuccess {
                                                message = "${distro.displayName} dipulihkan dari ${latest.name}"
                                                messageIsError = false
                                            }
                                            .onFailure {
                                                message = "Gagal memulihkan: ${it.message}"
                                                messageIsError = true
                                            }
                                        busyDistro = null
                                        reloadTick++
                                    }
                                }
                            },
                            enabled = !anyBusy && latest != null,
                            modifier = Modifier.testTag("snapshot_restore_${distro.id}")
                        ) {
                            Text(if (confirmRestoreId == distro.id) "Yakin? Ketuk lagi" else "Pulihkan Terbaru")
                        }
                    }
                }
            }

            message?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (messageIsError) FluentDanger else FluentSuccess
                )
            }
        }
    }
}
