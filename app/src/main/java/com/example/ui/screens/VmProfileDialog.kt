package com.example.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.AvfEnvironmentState
import com.example.data.DiskImageFormat
import com.example.data.VirtualizationManager
import com.example.data.VmAccel
import com.example.data.VmArch
import com.example.data.VmDiskImage
import com.example.data.VmDisplayMode
import com.example.data.VmProfile
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalFluentTokens
import kotlin.math.roundToInt

/**
 * Dialog tambah / ubah profil VM QEMU (Phase 5).
 * Menyediakan slider RAM (dibatasi RAM host), pemilih jumlah core CPU, arsitektur, akselerator,
 * image disk/ISO, serta port forwarding SSH otomatis.
 */
@Composable
fun VmProfileDialog(
    initial: VmProfile?,
    env: AvfEnvironmentState,
    images: List<VmDiskImage>,
    onDismiss: () -> Unit,
    onSave: (VmProfile) -> Unit
) {
    val tokens = LocalFluentTokens.current
    val availableArches = remember(env.isArm64) {
        VmArch.entries.filter { env.isArm64 || !it.arm64Only }
    }
    val safeMaxRam = env.safeMaxVmRamMb.coerceAtLeast(256)
    val maxCores = env.cpuCoreCount.coerceIn(1, 8)

    var name by remember { mutableStateOf(initial?.name ?: "Debian VM") }
    var arch by remember {
        mutableStateOf(
            initial?.arch?.takeIf { it in availableArches } ?: availableArches.first()
        )
    }
    var diskPath by remember { mutableStateOf(initial?.diskImagePath.orEmpty()) }
    var isoPath by remember { mutableStateOf(initial?.isoImagePath.orEmpty()) }
    var ramSlider by remember {
        mutableFloatStateOf(
            (initial?.ramMb ?: minOf(1024, safeMaxRam)).coerceIn(256, safeMaxRam).toFloat()
        )
    }
    var cpuCores by remember {
        mutableIntStateOf((initial?.cpuCores ?: minOf(2, maxCores)).coerceIn(1, maxCores))
    }
    var accel by remember { mutableStateOf(initial?.accel ?: VmAccel.AUTO) }
    var displayMode by remember { mutableStateOf(initial?.displayMode ?: VmDisplayMode.SERIAL_NOGRAPHIC) }
    var sshPortText by remember { mutableStateOf((initial?.sshHostPort ?: 2222).toString()) }
    var sshUser by remember { mutableStateOf(initial?.sshUser ?: "ubuntu") }
    var extraArgs by remember { mutableStateOf(initial?.extraArgs.orEmpty()) }
    var sharedFolderPath by remember { mutableStateOf(initial?.sharedFolderPath.orEmpty()) }
    var sharedFolderTag by remember { mutableStateOf(initial?.sharedFolderTag ?: "hostshare") }

    val roundedRamMb = ((ramSlider / 128f).roundToInt() * 128).coerceIn(256, safeMaxRam)
    val parsedSshPort = sshPortText.toIntOrNull()?.coerceIn(1, 65535) ?: 0
    val diskImages = remember(images) { images.filter { it.format != DiskImageFormat.ISO } }
    val isoImages = remember(images) { images.filter { it.format == DiskImageFormat.ISO } }

    val draftProfile = VmProfile(
        id = initial?.id ?: VirtualizationManager.newProfileId(),
        name = name.trim().ifBlank { "Linux VM" },
        arch = arch,
        diskImagePath = diskPath,
        isoImagePath = isoPath,
        ramMb = roundedRamMb,
        cpuCores = cpuCores,
        accel = accel,
        displayMode = displayMode,
        sshHostPort = parsedSshPort,
        sshUser = sshUser.trim().ifBlank { "ubuntu" },
        extraForwards = initial?.extraForwards.orEmpty(),
        extraArgs = extraArgs.trim(),
        sharedFolderPath = sharedFolderPath.trim(),
        sharedFolderTag = VirtualizationManager.sanitizeMountTag(sharedFolderTag)
    )

    val previewCmd = remember(draftProfile, env.qemuBinaries, env.devKvmAccessible) {
        VirtualizationManager.buildQemuShellLine(
            profile = draftProfile,
            binaryPath = env.qemuBinaries[draftProfile.arch]?.path,
            kvmAccessible = env.devKvmAccessible
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (initial == null) "Tambah Profil VM QEMU" else "Ubah Profil VM QEMU")
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nama VM") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("vm_profile_name_input")
                )

                Text("Arsitektur Guest", style = MaterialTheme.typography.labelMedium, color = tokens.inkSecondary)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    availableArches.forEach { option ->
                        FilterChip(
                            selected = arch == option,
                            onClick = { arch = option },
                            label = { Text(option.label) }
                        )
                    }
                }

                Text(
                    text = "RAM VM: $roundedRamMb MB (maks aman ${safeMaxRam} MB dari ${env.totalRamMb} MB)",
                    style = MaterialTheme.typography.labelMedium,
                    color = tokens.inkPrimary
                )
                Slider(
                    value = ramSlider,
                    onValueChange = { ramSlider = it },
                    valueRange = 256f..safeMaxRam.toFloat(),
                    modifier = Modifier.testTag("vm_ram_slider")
                )

                Text(
                    text = "Core CPU: $cpuCores (host: ${env.cpuCoreCount})",
                    style = MaterialTheme.typography.labelMedium,
                    color = tokens.inkPrimary
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    (1..maxCores).forEach { count ->
                        FilterChip(
                            selected = cpuCores == count,
                            onClick = { cpuCores = count },
                            label = { Text("$count") }
                        )
                    }
                }

                Text("Akselerator", style = MaterialTheme.typography.labelMedium, color = tokens.inkSecondary)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    VmAccel.entries.forEach { option ->
                        val shortLabel = when (option) {
                            VmAccel.AUTO -> "Otomatis"
                            VmAccel.KVM -> if (env.devKvmAccessible) "KVM" else "KVM (t/a)"
                            VmAccel.TCG_MULTI -> "TCG Multi"
                        }
                        FilterChip(
                            selected = accel == option,
                            onClick = { accel = option },
                            label = { Text(shortLabel) }
                        )
                    }
                }

                Text("Mode Tampilan", style = MaterialTheme.typography.labelMedium, color = tokens.inkSecondary)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    VmDisplayMode.entries.forEach { option ->
                        FilterChip(
                            selected = displayMode == option,
                            onClick = { displayMode = option },
                            label = { Text(if (option == VmDisplayMode.SERIAL_NOGRAPHIC) "Serial (PTY)" else "VNC Lokal") }
                        )
                    }
                }

                if (diskImages.isNotEmpty()) {
                    Text("Disk Image (.qcow2 / .img)", style = MaterialTheme.typography.labelMedium, color = tokens.inkSecondary)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = diskPath.isEmpty(),
                            onClick = { diskPath = "" },
                            label = { Text("Tidak ada") }
                        )
                        diskImages.forEach { img ->
                            FilterChip(
                                selected = diskPath == img.path,
                                onClick = { diskPath = img.path },
                                label = { Text(img.name) }
                            )
                        }
                    }
                }

                if (isoImages.isNotEmpty()) {
                    Text("ISO Boot (opsional)", style = MaterialTheme.typography.labelMedium, color = tokens.inkSecondary)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = isoPath.isEmpty(),
                            onClick = { isoPath = "" },
                            label = { Text("Tidak ada") }
                        )
                        isoImages.forEach { iso ->
                            FilterChip(
                                selected = isoPath == iso.path,
                                onClick = { isoPath = iso.path },
                                label = { Text(iso.name) }
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = sshPortText,
                        onValueChange = { sshPortText = it.filter(Char::isDigit).take(5) },
                        label = { Text("Port SSH host") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = sshUser,
                        onValueChange = { sshUser = it },
                        label = { Text("User SSH") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                OutlinedTextField(
                    value = sharedFolderPath,
                    onValueChange = { sharedFolderPath = it },
                    label = { Text("Folder bersama HP (opsional)") },
                    placeholder = { Text("/sdcard/Download") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("vm_shared_folder_input")
                )
                if (sharedFolderPath.isNotBlank()) {
                    OutlinedTextField(
                        value = sharedFolderTag,
                        onValueChange = { sharedFolderTag = it },
                        label = { Text("Nama mount 9p") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = "Di dalam VM: mount -t 9p -o trans=virtio,version=9p2000.L " +
                            "${VirtualizationManager.sanitizeMountTag(sharedFolderTag)} /mnt/hp",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.sp,
                        color = tokens.inkSecondary
                    )
                }

                OutlinedTextField(
                    value = extraArgs,
                    onValueChange = { extraArgs = it },
                    label = { Text("Argumen tambahan (opsional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = "Pratinjau perintah",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                    color = tokens.inkSecondary
                )
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = tokens.subtleFill,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = previewCmd,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.sp,
                        color = tokens.inkPrimary,
                        modifier = Modifier.padding(8.dp)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(draftProfile) },
                modifier = Modifier.testTag("vm_profile_save_button")
            ) {
                Text("Simpan")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal")
            }
        }
    )
}

@Composable
fun CreateRawImageDialog(
    onDismiss: () -> Unit,
    onCreate: (name: String, sizeGb: Int) -> Unit
) {
    var name by remember { mutableStateOf("debian-disk.img") }
    var sizeGb by remember { mutableIntStateOf(4) }
    val sizes = listOf(1, 2, 4, 8, 16)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Buat Disk Image Kosong (.img)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Membuat berkas sparse .img baru di folder VM. Ruang disk fisik hanya terpakai saat diisi data.",
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nama berkas") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("create_image_name_input")
                )
                Text("Ukuran virtual: $sizeGb GB", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    sizes.forEach { gb ->
                        FilterChip(
                            selected = sizeGb == gb,
                            onClick = { sizeGb = gb },
                            label = { Text("${gb}G") }
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
            }
        },
        confirmButton = {
            Button(
                onClick = { onCreate(name, sizeGb) },
                enabled = name.isNotBlank(),
                modifier = Modifier.testTag("create_image_confirm_button")
            ) {
                Text("Buat")
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text("Batal")
            }
        }
    )
}
