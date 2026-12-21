package com.example.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.provider.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.io.RandomAccessFile
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread

/**
 * Pengelola Phase 5: deteksi AVF/pKVM, jembatan SSH/vsock lokal, serta pengelola image & profil
 * VM QEMU (tanpa mock data: hanya menjalankan proses QEMU bila binary benar-benar tersedia).
 */
class VirtualizationManager(private val context: Context) {

    val vmsDir: File
        get() = File(context.filesDir, "vms").apply { mkdirs() }

    val imagesDir: File
        get() = File(vmsDir, "images").apply { mkdirs() }

    private val profilesFile: File
        get() = File(vmsDir, "profiles.json")

    private val sshConfigFile: File
        get() = File(vmsDir, "ssh_config.json")

    private val sharedFolderConfigFile: File
        get() = File(vmsDir, "shared_folder.json")

    private val binDir: File
        get() = File(context.filesDir, "bin").apply { mkdirs() }

    private val avfTerminalPackage = "com.android.virtualization.terminal"
    private val avfServicePackage = "com.android.virtualization.system"

    private val activeProcesses = ConcurrentHashMap<String, Process>()

    suspend fun inspectEnvironment(): AvfEnvironmentState = withContext(Dispatchers.IO) {
        val abi = Build.SUPPORTED_ABIS.firstOrNull().orEmpty().ifEmpty { "arm64-v8a" }
        val isArm64 = abi.startsWith("arm64")
        val pm = context.packageManager
        val hasVirtFeature = pm.hasSystemFeature("android.software.virtualization_framework")
        val avfTerminal = isPackageInstalled(avfTerminalPackage)
        val avfService = isPackageInstalled(avfServicePackage)
        val hypVm = readSystemProperty("ro.boot.hypervisor.vm.supported")
        val hypProtected = readSystemProperty("ro.boot.hypervisor.protected_vm.supported")
        val kvmFile = File("/dev/kvm")
        val kvmExists = kvmFile.exists()
        val kvmAccessible = kvmExists && kvmFile.canRead() && kvmFile.canWrite()
        val (totalRamMb, availRamMb) = readHostMemoryMb()
        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        val wxBlocked = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

        val qemuMap = buildMap {
            for (arch in VmArch.entries) {
                findQemuBinary(arch)?.let { put(arch, it) }
            }
        }
        val qemuImg = findNamedBinary("qemu-img", "libqemu-img.so")?.first

        AvfEnvironmentState(
            androidSdk = Build.VERSION.SDK_INT,
            cpuAbi = abi,
            isArm64 = isArm64,
            hasVirtualizationFeature = hasVirtFeature,
            isAvfTerminalInstalled = avfTerminal,
            isVirtualizationServiceInstalled = avfService,
            hypervisorVmSupported = hypVm,
            hypervisorProtectedVmSupported = hypProtected,
            devKvmExists = kvmExists,
            devKvmAccessible = kvmAccessible,
            qemuBinaries = qemuMap,
            qemuImgPath = qemuImg,
            totalRamMb = totalRamMb,
            availableRamMb = availRamMb,
            cpuCoreCount = cores,
            filesDirExecBlocked = wxBlocked
        )
    }

    private fun findQemuBinary(arch: VmArch): QemuBinaryInfo? {
        val found = findNamedBinary(arch.binaryName, arch.bundledLibName) ?: return null
        return QemuBinaryInfo(arch = arch, path = found.first, sourceLabel = found.second)
    }

    private fun findNamedBinary(name: String, bundledLibName: String): Pair<String, String>? {
        val nativeLibDir = context.applicationInfo.nativeLibraryDir.orEmpty()
        if (nativeLibDir.isNotEmpty()) {
            val bundled = File(nativeLibDir, bundledLibName)
            if (bundled.exists() && bundled.canExecute()) return bundled.absolutePath to "APK jniLibs"
        }
        val tmp = File("/data/local/tmp", name)
        if (tmp.exists() && tmp.canExecute()) return tmp.absolutePath to "/data/local/tmp/$name"
        val local = File(binDir, name)
        if (local.exists() && local.canExecute()) return local.absolutePath to "filesDir/bin/$name"
        val pathDirs = System.getenv("PATH").orEmpty().split(':')
        for (dir in pathDirs) {
            if (dir.isBlank()) continue
            val candidate = File(dir, name)
            if (candidate.exists() && candidate.canExecute()) return candidate.absolutePath to candidate.absolutePath
        }
        return null
    }

    fun buildAdbPushQemuCommand(arch: VmArch): String =
        "adb push ${arch.binaryName} /data/local/tmp/${arch.binaryName} && " +
            "adb shell chmod 755 /data/local/tmp/${arch.binaryName}"

    suspend fun importQemuBinary(uri: Uri, arch: VmArch): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val dest = File(binDir, arch.binaryName)
            val tmp = File(binDir, "${arch.binaryName}.tmp")
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tmp).use { output -> input.copyTo(output) }
            } ?: error("Tidak dapat membaca binary QEMU.")
            if (tmp.length() < 1024L) {
                tmp.delete()
                error("Ukuran berkas terlalu kecil untuk binary QEMU.")
            }
            if (!tmp.renameTo(dest)) {
                tmp.copyTo(dest, overwrite = true)
                tmp.delete()
            }
            dest.setExecutable(true, false)
            dest
        }
    }

    suspend fun listDiskImages(): List<VmDiskImage> = withContext(Dispatchers.IO) {
        imagesDir.listFiles()
            ?.filter { it.isFile && !it.name.endsWith(".tmp") }
            ?.sortedBy { it.name.lowercase() }
            ?.map { file ->
                val format = detectImageFormat(file)
                val virtualBytes = if (format == DiskImageFormat.QCOW2) readQcow2VirtualSize(file) else null
                VmDiskImage(
                    name = file.name,
                    path = file.absolutePath,
                    sizeBytes = file.length(),
                    format = format,
                    virtualSizeBytes = virtualBytes
                )
            }
            .orEmpty()
    }

    suspend fun importDiskImage(uri: Uri): Result<VmDiskImage> = withContext(Dispatchers.IO) {
        runCatching {
            val rawName = queryDisplayName(uri) ?: "disk-${System.currentTimeMillis()}.img"
            val safeName = sanitizeFileName(rawName)
            val dest = ensureUniqueFile(imagesDir, safeName)
            val tmp = File(imagesDir, "${dest.name}.tmp")
            try {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(tmp).use { output -> input.copyTo(output) }
                } ?: error("Tidak dapat membuka berkas image.")
                if (tmp.length() == 0L) error("Berkas image kosong.")
                if (!tmp.renameTo(dest)) {
                    tmp.copyTo(dest, overwrite = true)
                    tmp.delete()
                }
            } catch (t: Throwable) {
                tmp.delete()
                throw t
            }
            val format = detectImageFormat(dest)
            VmDiskImage(
                name = dest.name,
                path = dest.absolutePath,
                sizeBytes = dest.length(),
                format = format,
                virtualSizeBytes = if (format == DiskImageFormat.QCOW2) readQcow2VirtualSize(dest) else null
            )
        }
    }

    suspend fun createSparseRawImage(rawName: String, sizeGb: Int): Result<VmDiskImage> =
        withContext(Dispatchers.IO) {
            runCatching {
                val safeGb = sizeGb.coerceIn(1, 32)
                val base = sanitizeFileName(rawName.ifBlank { "linux-disk" })
                val fileName = if (base.endsWith(".img", true) || base.endsWith(".raw", true)) base else "$base.img"
                val dest = File(imagesDir, fileName)
                require(!dest.exists()) { "Image '${dest.name}' sudah ada." }
                val bytes = safeGb.toLong() * 1024L * 1024L * 1024L
                RandomAccessFile(dest, "rw").use { raf -> raf.setLength(bytes) }
                VmDiskImage(
                    name = dest.name,
                    path = dest.absolutePath,
                    sizeBytes = dest.length(),
                    format = DiskImageFormat.RAW,
                    virtualSizeBytes = bytes
                )
            }
        }

    suspend fun deleteDiskImage(image: VmDiskImage): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val baseCanonical = imagesDir.canonicalFile
            val targetCanonical = File(image.path).canonicalFile
            if (targetCanonical.parentFile == baseCanonical && targetCanonical.isFile) {
                targetCanonical.delete()
            } else {
                false
            }
        }.getOrDefault(false)
    }

    suspend fun loadProfiles(): List<VmProfile> = withContext(Dispatchers.IO) {
        if (!profilesFile.exists()) return@withContext emptyList()
        runCatching {
            val arr = JSONArray(profilesFile.readText())
            List(arr.length()) { i -> jsonToProfile(arr.getJSONObject(i)) }
        }.getOrDefault(emptyList())
    }

    suspend fun saveProfiles(profiles: List<VmProfile>) = withContext(Dispatchers.IO) {
        val arr = JSONArray()
        profiles.forEach { arr.put(profileToJson(it)) }
        val tmp = File(vmsDir, "profiles.json.tmp")
        tmp.writeText(arr.toString(2))
        if (!tmp.renameTo(profilesFile)) {
            tmp.copyTo(profilesFile, overwrite = true)
            tmp.delete()
        }
    }

    suspend fun loadSshConfig(): SshBridgeConfig = withContext(Dispatchers.IO) {
        if (!sshConfigFile.exists()) return@withContext SshBridgeConfig()
        runCatching {
            val o = JSONObject(sshConfigFile.readText())
            SshBridgeConfig(
                host = o.optString("host", "127.0.0.1").ifBlank { "127.0.0.1" },
                port = o.optInt("port", 2222).coerceIn(1, 65535),
                user = o.optString("user", "droid").ifBlank { "droid" }
            )
        }.getOrDefault(SshBridgeConfig())
    }

    suspend fun saveSshConfig(config: SshBridgeConfig) = withContext(Dispatchers.IO) {
        val o = JSONObject()
            .put("host", config.host.trim().ifBlank { "127.0.0.1" })
            .put("port", config.port.coerceIn(1, 65535))
            .put("user", config.user.trim().ifBlank { "droid" })
        sshConfigFile.writeText(o.toString(2))
    }

    /**
     * Konfigurasi folder bersama global. Bila berkas belum ada, ambil folder dari profil lama
     * (versi per-VM) yang pertama kali terisi supaya pengaturan yang sudah dibuat tidak hilang.
     */
    suspend fun loadSharedFolderConfig(): SharedFolderConfig = withContext(Dispatchers.IO) {
        if (sharedFolderConfigFile.exists()) {
            return@withContext runCatching {
                val o = JSONObject(sharedFolderConfigFile.readText())
                SharedFolderConfig(
                    path = o.optString("path", "").trim(),
                    tag = sanitizeMountTag(o.optString("tag", "hostshare"))
                )
            }.getOrDefault(SharedFolderConfig())
        }
        runCatching {
            if (!profilesFile.exists()) return@runCatching SharedFolderConfig()
            val arr = JSONArray(profilesFile.readText())
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val legacyPath = o.optString("sharedFolderPath", "").trim()
                if (legacyPath.isNotEmpty()) {
                    val migrated = SharedFolderConfig(
                        path = legacyPath,
                        tag = sanitizeMountTag(o.optString("sharedFolderTag", "hostshare"))
                    )
                    // Simpan segera: profil yang disimpan ulang tidak lagi membawa field lama.
                    runCatching {
                        sharedFolderConfigFile.writeText(
                            JSONObject().put("path", migrated.path).put("tag", migrated.tag).toString(2)
                        )
                    }
                    return@runCatching migrated
                }
            }
            SharedFolderConfig()
        }.getOrDefault(SharedFolderConfig())
    }

    suspend fun saveSharedFolderConfig(config: SharedFolderConfig) = withContext(Dispatchers.IO) {
        val o = JSONObject()
            .put("path", config.path.trim())
            .put("tag", sanitizeMountTag(config.tag))
        val tmp = File(vmsDir, "shared_folder.json.tmp")
        tmp.writeText(o.toString(2))
        if (!tmp.renameTo(sharedFolderConfigFile)) {
            tmp.copyTo(sharedFolderConfigFile, overwrite = true)
            tmp.delete()
        }
    }

    suspend fun probeTcpPort(host: String, port: Int, timeoutMs: Int = 2000): TcpProbeResult =
        withContext(Dispatchers.IO) {
            val cleanHost = host.trim().ifBlank { "127.0.0.1" }
            val cleanPort = port.coerceIn(1, 65535)
            val start = System.currentTimeMillis()
            runCatching {
                Socket().use { socket ->
                    socket.soTimeout = timeoutMs
                    socket.connect(InetSocketAddress(cleanHost, cleanPort), timeoutMs)
                    val latency = System.currentTimeMillis() - start
                    val banner = runCatching {
                        val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
                        reader.readLine()?.take(80)
                    }.getOrNull()
                    TcpProbeResult(
                        host = cleanHost,
                        port = cleanPort,
                        reachable = true,
                        latencyMs = latency,
                        banner = banner
                    )
                }
            }.getOrElse { err ->
                TcpProbeResult(
                    host = cleanHost,
                    port = cleanPort,
                    reachable = false,
                    latencyMs = System.currentTimeMillis() - start,
                    error = err.localizedMessage ?: err.javaClass.simpleName
                )
            }
        }

    fun startVmProcess(
        profile: VmProfile,
        binaryPath: String,
        kvmAccessible: Boolean,
        sharedFolder: SharedFolderConfig? = null,
        onLogLine: (String) -> Unit,
        onStarted: (Long?) -> Unit,
        onExit: (Int) -> Unit
    ): Result<Unit> = runCatching {
        stopVmProcess(profile.id)
        val cmd = buildQemuCommand(profile, binaryPath, kvmAccessible, sharedFolder)
        val pb = ProcessBuilder(cmd)
            .directory(vmsDir)
            .redirectErrorStream(true)
        val process = pb.start()
        activeProcesses[profile.id] = process
        val pid = runCatching {
            val method = process.javaClass.getMethod("pid")
            method.invoke(process) as? Long
        }.getOrNull()
        onStarted(pid)

        thread(isDaemon = true, name = "qemu-log-${profile.id.take(6)}") {
            runCatching {
                process.inputStream.bufferedReader().forEachLine { line ->
                    onLogLine(line)
                }
            }
            val code = runCatching { process.waitFor() }.getOrDefault(-1)
            activeProcesses.remove(profile.id, process)
            onExit(code)
        }
    }

    fun stopVmProcess(profileId: String) {
        val process = activeProcesses.remove(profileId) ?: return
        runCatching { process.destroy() }
        thread(isDaemon = true) {
            Thread.sleep(1_500)
            if (process.isAlive) runCatching { process.destroyForcibly() }
        }
    }

    fun stopAllVms() {
        val ids = activeProcesses.keys().toList()
        ids.forEach { stopVmProcess(it) }
    }

    fun buildAvfTerminalIntent(): Intent? =
        context.packageManager.getLaunchIntentForPackage(avfTerminalPackage)

    fun buildDeveloperSettingsIntent(): Intent =
        Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)

    private fun isPackageInstalled(pkg: String): Boolean = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(pkg, 0)
        }
        true
    }.getOrDefault(false)

    private fun readSystemProperty(key: String): String? = runCatching {
        val cls = Class.forName("android.os.SystemProperties")
        val method = cls.getMethod("get", String::class.java, String::class.java)
        (method.invoke(null, key, "") as? String)?.trim()?.takeIf { it.isNotEmpty() }
    }.getOrNull()

    private fun readHostMemoryMb(): Pair<Int, Int> {
        var totalKb = 0L
        var availKb = 0L
        runCatching {
            File("/proc/meminfo").forEachLine { line ->
                when {
                    line.startsWith("MemTotal:") -> totalKb = line.filter { it.isDigit() }.toLongOrNull() ?: 0L
                    line.startsWith("MemAvailable:") -> availKb = line.filter { it.isDigit() }.toLongOrNull() ?: 0L
                }
            }
        }
        val totalMb = (totalKb / 1024L).toInt().coerceAtLeast(1024)
        val availMb = (availKb / 1024L).toInt().coerceAtLeast(256)
        return totalMb to availMb
    }

    private fun queryDisplayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    private fun ensureUniqueFile(dir: File, name: String): File {
        val initial = File(dir, name)
        if (!initial.exists()) return initial
        val dot = name.lastIndexOf('.')
        val stem = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var i = 1
        while (i < 1000) {
            val candidate = File(dir, "$stem-$i$ext")
            if (!candidate.exists()) return candidate
            i++
        }
        return File(dir, "$stem-${System.currentTimeMillis()}$ext")
    }

    companion object {
        fun newProfileId(): String = UUID.randomUUID().toString()

        fun sanitizeFileName(raw: String): String {
            val base = raw.substringAfterLast('/').substringAfterLast('\\').trim()
            val cleaned = base.replace(Regex("[^A-Za-z0-9._-]+"), "_")
                .replace(Regex("_+\\."), ".")
                .trimStart('.', '_')
            return cleaned.ifBlank { "disk.img" }
        }

        fun detectImageFormat(file: File): DiskImageFormat {
            val lower = file.name.lowercase()
            if (file.isFile && file.length() >= 4L) {
                val magic = runCatching {
                    RandomAccessFile(file, "r").use { raf ->
                        val b = ByteArray(4)
                        raf.readFully(b)
                        b
                    }
                }.getOrNull()
                if (magic != null &&
                    magic[0] == 'Q'.code.toByte() &&
                    magic[1] == 'F'.code.toByte() &&
                    magic[2] == 'I'.code.toByte() &&
                    magic[3] == 0xfb.toByte()
                ) {
                    return DiskImageFormat.QCOW2
                }
            }
            return when {
                lower.endsWith(".qcow2") || lower.endsWith(".qcow") -> DiskImageFormat.QCOW2
                lower.endsWith(".iso") -> DiskImageFormat.ISO
                lower.endsWith(".img") || lower.endsWith(".raw") -> DiskImageFormat.RAW
                else -> DiskImageFormat.OTHER
            }
        }

        /** Membaca ukuran virtual disk dari header qcow2 (offset 24, uint64 big-endian). */
        fun readQcow2VirtualSize(file: File): Long? = runCatching {
            if (file.length() < 32L) return null
            RandomAccessFile(file, "r").use { raf ->
                val header = ByteArray(32)
                raf.readFully(header)
                val isQcow2 = header[0] == 'Q'.code.toByte() &&
                    header[1] == 'F'.code.toByte() &&
                    header[2] == 'I'.code.toByte() &&
                    header[3] == 0xfb.toByte()
                if (!isQcow2) return null
                ByteBuffer.wrap(header, 24, 8).order(ByteOrder.BIG_ENDIAN).long.takeIf { it > 0L }
            }
        }.getOrNull()

        fun buildQemuCommand(
            profile: VmProfile,
            binaryPath: String? = null,
            kvmAccessible: Boolean = false,
            sharedFolder: SharedFolderConfig? = null
        ): List<String> {
            val args = mutableListOf<String>()
            args += (binaryPath?.takeIf { it.isNotBlank() } ?: profile.arch.binaryName)
            args += listOf("-name", profile.name.ifBlank { "WinMobileVM" })
            args += listOf("-machine", profile.arch.defaultMachine)
            val useKvm = when (profile.accel) {
                VmAccel.KVM -> true
                VmAccel.TCG_MULTI -> false
                VmAccel.AUTO -> kvmAccessible
            }
            if (useKvm) {
                args += listOf("-accel", "kvm")
                args += listOf("-cpu", "host")
            } else {
                args += listOf("-accel", "tcg,thread=multi")
                args += listOf("-cpu", profile.arch.defaultCpu)
            }
            args += listOf("-smp", profile.cpuCores.coerceIn(1, 16).toString())
            args += listOf("-m", "${profile.ramMb.coerceIn(128, 16384)}M")

            if (profile.diskImagePath.isNotBlank()) {
                val lower = profile.diskImagePath.lowercase()
                val fmt = if (lower.endsWith(".qcow2") || lower.endsWith(".qcow")) "qcow2" else "raw"
                args += listOf("-drive", "file=${profile.diskImagePath},if=virtio,format=$fmt")
            }
            if (profile.isoImagePath.isNotBlank()) {
                args += listOf("-cdrom", profile.isoImagePath)
                args += listOf("-boot", "order=dc")
            }

            val forwards = buildList {
                if (profile.sshHostPort in 1..65535) {
                    add("hostfwd=tcp:127.0.0.1:${profile.sshHostPort}-:22")
                }
                profile.extraForwards.forEach { fw ->
                    if (fw.hostPort in 1..65535 && fw.guestPort in 1..65535) {
                        val proto = if (fw.protocol.equals("udp", true)) "udp" else "tcp"
                        add("hostfwd=$proto:127.0.0.1:${fw.hostPort}-:${fw.guestPort}")
                    }
                }
            }
            val netdev = if (forwards.isEmpty()) {
                "user,id=net0"
            } else {
                "user,id=net0,${forwards.joinToString(",")}"
            }
            args += listOf("-netdev", netdev)
            args += listOf("-device", "virtio-net-pci,netdev=net0")

            if (sharedFolder != null && sharedFolder.enabled) {
                // Folder bersama bersifat global (satu konfigurasi untuk semua VM).
                // Koma pada nilai opsi QEMU harus digandakan. security_model=none: aplikasi tidak
                // berjalan sebagai root sehingga mapped/passthrough tidak bisa mengubah kepemilikan.
                val sharedPath = sharedFolder.path.trim().replace(",", ",,")
                val tag = sanitizeMountTag(sharedFolder.tag)
                args += listOf("-virtfs", "local,path=$sharedPath,mount_tag=$tag,security_model=none,id=fs0")
            }

            when (profile.displayMode) {
                VmDisplayMode.SERIAL_NOGRAPHIC -> {
                    args += "-nographic"
                    args += listOf("-serial", "mon:stdio")
                }
                VmDisplayMode.VNC_LOCAL -> {
                    args += listOf("-vnc", "127.0.0.1:0")
                }
            }

            if (profile.extraArgs.isNotBlank()) {
                args += profile.extraArgs.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
            }
            return args
        }

        /** mount_tag 9p maksimal 31 byte; sisakan huruf, angka, '_' dan '-'. */
        fun sanitizeMountTag(raw: String): String =
            raw.filter { it.isLetterOrDigit() && it.code < 128 || it == '_' || it == '-' }
                .take(31)
                .ifEmpty { "hostshare" }

        fun buildQemuShellLine(
            profile: VmProfile,
            binaryPath: String? = null,
            kvmAccessible: Boolean = false,
            sharedFolder: SharedFolderConfig? = null
        ): String = buildQemuCommand(profile, binaryPath, kvmAccessible, sharedFolder)
            .joinToString(" ") { shellQuote(it) }

        fun buildSshCommand(config: SshBridgeConfig): String {
            val safeUser = config.user.trim().replace(Regex("[^A-Za-z0-9._-]"), "").ifBlank { "droid" }
            val safeHost = config.host.trim().replace(Regex("[^A-Za-z0-9.:-]"), "").ifBlank { "127.0.0.1" }
            val safePort = config.port.coerceIn(1, 65535)
            return "ssh -p $safePort $safeUser@$safeHost"
        }

        fun buildSftpCommand(config: SshBridgeConfig): String {
            val safeUser = config.user.trim().replace(Regex("[^A-Za-z0-9._-]"), "").ifBlank { "droid" }
            val safeHost = config.host.trim().replace(Regex("[^A-Za-z0-9.:-]"), "").ifBlank { "127.0.0.1" }
            val safePort = config.port.coerceIn(1, 65535)
            return "sftp -P $safePort $safeUser@$safeHost"
        }

        fun shellQuote(value: String): String {
            if (value.isEmpty()) return "''"
            if (value.matches(Regex("[A-Za-z0-9_./:=,@+-]+"))) return value
            return "'" + value.replace("'", "'\"'\"'") + "'"
        }

        internal fun profileToJson(p: VmProfile): JSONObject {
            val fwArr = JSONArray()
            p.extraForwards.forEach { fw ->
                fwArr.put(
                    JSONObject()
                        .put("hostPort", fw.hostPort)
                        .put("guestPort", fw.guestPort)
                        .put("protocol", fw.protocol)
                )
            }
            return JSONObject()
                .put("id", p.id)
                .put("name", p.name)
                .put("arch", p.arch.id)
                .put("diskImagePath", p.diskImagePath)
                .put("isoImagePath", p.isoImagePath)
                .put("ramMb", p.ramMb)
                .put("cpuCores", p.cpuCores)
                .put("accel", p.accel.id)
                .put("displayMode", p.displayMode.id)
                .put("sshHostPort", p.sshHostPort)
                .put("sshUser", p.sshUser)
                .put("extraForwards", fwArr)
                .put("extraArgs", p.extraArgs)
        }

        internal fun jsonToProfile(o: JSONObject): VmProfile {
            val fwArr = o.optJSONArray("extraForwards") ?: JSONArray()
            val forwards = List(fwArr.length()) { i ->
                val f = fwArr.getJSONObject(i)
                VmPortForward(
                    hostPort = f.optInt("hostPort", 0),
                    guestPort = f.optInt("guestPort", 0),
                    protocol = f.optString("protocol", "tcp")
                )
            }.filter { it.hostPort in 1..65535 && it.guestPort in 1..65535 }
            return VmProfile(
                id = o.optString("id", newProfileId()),
                name = o.optString("name", "Linux VM"),
                arch = VmArch.fromId(o.optString("arch", VmArch.AARCH64.id)),
                diskImagePath = o.optString("diskImagePath", ""),
                isoImagePath = o.optString("isoImagePath", ""),
                ramMb = o.optInt("ramMb", 1024).coerceIn(128, 16384),
                cpuCores = o.optInt("cpuCores", 2).coerceIn(1, 16),
                accel = VmAccel.fromId(o.optString("accel", VmAccel.AUTO.id)),
                displayMode = VmDisplayMode.fromId(o.optString("displayMode", VmDisplayMode.SERIAL_NOGRAPHIC.id)),
                sshHostPort = o.optInt("sshHostPort", 2222).coerceIn(0, 65535),
                sshUser = o.optString("sshUser", "ubuntu").ifBlank { "ubuntu" },
                extraForwards = forwards,
                extraArgs = o.optString("extraArgs", "")
            )
        }
    }
}
