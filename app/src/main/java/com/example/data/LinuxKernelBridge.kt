package com.example.data

import android.content.Context
import android.os.Process
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.util.Locale

data class TerminalEntry(
    val id: Long,
    val cwd: String,
    val command: String,
    val output: String,
    val exitCode: Int = 0,
    val isError: Boolean = false
)

data class LinuxKernelSnapshot(
    val kernelRelease: String = "",
    val procVersion: String = "",
    val architecture: String = "",
    val uptimeLabel: String = "-",
    val cpuCores: Int = 1,
    val cpuHardware: String = "-",
    val cpuModel: String = "-",
    val loadAvg1m: Float = 0f,
    val loadAvg5m: Float = 0f,
    val loadAvg15m: Float = 0f,
    val runnableTasks: String = "-",
    val memTotalKb: Long = 0L,
    val memAvailableKb: Long = 0L,
    val memFreeKb: Long = 0L,
    val buffersKb: Long = 0L,
    val cachedKb: Long = 0L,
    val swapTotalKb: Long = 0L,
    val swapFreeKb: Long = 0L,
    val selinuxStatus: String = "Enforcing / Restricted",
    val toyboxVersion: String = "-",
    val shellPath: String = "/system/bin/sh",
    val uid: Int = 0,
    val userName: String = "android",
    val coreFreqsMhz: List<Int> = emptyList(),
    val mounts: List<LinuxMount> = emptyList()
) {
    val memUsedFraction: Float
        get() = if (memTotalKb > 0L) {
            ((memTotalKb - memAvailableKb).coerceAtLeast(0L).toFloat() / memTotalKb.toFloat()).coerceIn(0f, 1f)
        } else 0f

    val swapUsedFraction: Float
        get() = if (swapTotalKb > 0L) {
            ((swapTotalKb - swapFreeKb).coerceAtLeast(0L).toFloat() / swapTotalKb.toFloat()).coerceIn(0f, 1f)
        } else 0f
}

data class LinuxMount(
    val device: String,
    val mountPoint: String,
    val fsType: String,
    val options: String
)

data class FileSystemEntry(
    val path: String,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val canRead: Boolean,
    val canWrite: Boolean
)

class LinuxKernelBridge(private val context: Context) {

    @Volatile
    private var activeProcess: java.lang.Process? = null

    val defaultHomeDir: String
        get() = context.filesDir.absolutePath

    fun readShellUserLabel(): String {
        val uid = Process.myUid()
        return if (uid == 0) "root" else "u0_a${uid % 10000}"
    }

    suspend fun readKernelSnapshot(): LinuxKernelSnapshot = withContext(Dispatchers.IO) {
        val procVersion = readTextSafe("/proc/version").ifEmpty {
            System.getProperty("os.version").orEmpty()
        }
        val kernelRelease = System.getProperty("os.version").orEmpty()
            .ifEmpty { runQuickCommand("uname -r").ifEmpty { "Linux" } }
        val arch = System.getProperty("os.arch").orEmpty()
            .ifEmpty { runQuickCommand("uname -m").ifEmpty { "aarch64" } }

        val uptimeRaw = readTextSafe("/proc/uptime")
        val uptimeSeconds = uptimeRaw.split(" ").firstOrNull()?.toDoubleOrNull()?.toLong() ?: 0L
        val uptimeLabel = formatUptime(uptimeSeconds)

        val memMap = parseMemInfo(readTextSafe("/proc/meminfo"))
        val cpuInfo = parseCpuInfo(readTextSafe("/proc/cpuinfo"))
        val loadInfo = parseLoadAvg(readTextSafe("/proc/loadavg"))
        val coreFreqs = readCoreFrequencies(cpuInfo.coreCount)
        val mounts = parseMounts(readTextSafe("/proc/mounts"))
        val selinux = readSelinuxMode()
        val toybox = runQuickCommand("toybox --version").ifEmpty { "toybox" }

        LinuxKernelSnapshot(
            kernelRelease = kernelRelease,
            procVersion = procVersion,
            architecture = arch,
            uptimeLabel = uptimeLabel,
            cpuCores = cpuInfo.coreCount,
            cpuHardware = cpuInfo.hardware,
            cpuModel = cpuInfo.modelName,
            loadAvg1m = loadInfo.one,
            loadAvg5m = loadInfo.five,
            loadAvg15m = loadInfo.fifteen,
            runnableTasks = loadInfo.tasks,
            memTotalKb = memMap["MemTotal"] ?: 0L,
            memAvailableKb = memMap["MemAvailable"] ?: (memMap["MemFree"] ?: 0L),
            memFreeKb = memMap["MemFree"] ?: 0L,
            buffersKb = memMap["Buffers"] ?: 0L,
            cachedKb = memMap["Cached"] ?: 0L,
            swapTotalKb = memMap["SwapTotal"] ?: 0L,
            swapFreeKb = memMap["SwapFree"] ?: 0L,
            selinuxStatus = selinux,
            toyboxVersion = toybox,
            shellPath = resolveShellPath(),
            uid = Process.myUid(),
            userName = readShellUserLabel(),
            coreFreqsMhz = coreFreqs,
            mounts = mounts
        )
    }

    suspend fun executeCommand(
        rawCommand: String,
        currentDir: String,
        timeoutMs: Long = 10_000L,
        maxOutputChars: Int = 24_000
    ): CommandResult = withContext(Dispatchers.IO) {
        val cmd = rawCommand.trim()
        if (cmd.isEmpty()) {
            return@withContext CommandResult(cwd = currentDir, output = "", exitCode = 0)
        }

        // Built-in interactive helpers
        if (cmd == "clear" || cmd == "cls") {
            return@withContext CommandResult(cwd = currentDir, output = "", exitCode = 0, clearRequested = true)
        }
        if (cmd == "pwd") {
            return@withContext CommandResult(cwd = currentDir, output = currentDir, exitCode = 0)
        }
        if (cmd == "help") {
            val helpText = """
                Shell Linux Asli Android (${resolveShellPath()})
                Tidak memerlukan Termux — berjalan langsung di kernel Linux perangkat.

                Perintah bawaan populer:
                  uname -a          Info kernel Linux lengkap
                  cat /proc/version Versi kompilasi kernel
                  cat /proc/meminfo Info RAM & Swap kernel
                  cat /proc/cpuinfo Info core & fitur CPU
                  free -m           Ringkasan memori (MB)
                  df -h             Kapasitas partisi mount
                  ls -la /sdcard    Daftar file penyimpanan
                  ps -A             Daftar proses yang terlihat
                  id / whoami       UID/GID shell saat ini
                  ip addr           Antarmuka jaringan Linux
                  getprop           Properti sistem Android
                  toybox            Daftar utilitas POSIX tersedia
                  cd <path>         Pindah direktori kerja
                  clear             Bersihkan layar terminal
            """.trimIndent()
            return@withContext CommandResult(cwd = currentDir, output = helpText, exitCode = 0)
        }

        // Handle cd cleanly so working directory persists between commands
        if (cmd == "cd" || cmd.startsWith("cd ")) {
            val targetRaw = if (cmd == "cd") defaultHomeDir else cmd.removePrefix("cd ").trim().trim('"', '\'')
            val resolved = when {
                targetRaw == "~" -> defaultHomeDir
                targetRaw.startsWith("~/") -> "$defaultHomeDir/${targetRaw.removePrefix("~/")}"
                targetRaw.startsWith("/") -> File(targetRaw).canonicalFileOrSelf().absolutePath
                else -> File(currentDir, targetRaw).canonicalFileOrSelf().absolutePath
            }
            val dir = File(resolved)
            return@withContext if (dir.exists() && dir.isDirectory) {
                CommandResult(cwd = dir.absolutePath, output = "", exitCode = 0)
            } else {
                CommandResult(
                    cwd = currentDir,
                    output = "cd: $targetRaw: Direktori tidak ditemukan atau akses dibatasi",
                    exitCode = 1,
                    isError = true
                )
            }
        }

        // Real Linux shell execution directly on Android's /system/bin/sh
        val shell = resolveShellPath()
        val workingDir = File(currentDir).takeIf { it.exists() && it.isDirectory } ?: context.filesDir
        val pb = ProcessBuilder(shell, "-c", cmd).apply {
            directory(workingDir)
            redirectErrorStream(true)
            environment()["HOME"] = defaultHomeDir
            environment()["TERM"] = "xterm-256color"
        }

        var proc: java.lang.Process? = null
        val sb = StringBuilder()
        var truncated = false
        var exitCode = -1
        var timedOut = false

        try {
            proc = pb.start()
            activeProcess = proc
            val result = withTimeoutOrNull(timeoutMs) {
                BufferedReader(InputStreamReader(proc.inputStream)).use { reader ->
                    val buf = CharArray(1024)
                    while (true) {
                        val read = reader.read(buf)
                        if (read <= 0) break
                        if (sb.length + read > maxOutputChars) {
                            val remain = (maxOutputChars - sb.length).coerceAtLeast(0)
                            if (remain > 0) sb.append(buf, 0, remain)
                            truncated = true
                            proc.destroyForcibly()
                            break
                        }
                        sb.append(buf, 0, read)
                    }
                }
                proc.waitFor()
            }
            if (result == null) {
                timedOut = true
                proc.destroyForcibly()
                exitCode = 124
            } else {
                exitCode = result
            }
        } catch (t: Throwable) {
            return@withContext CommandResult(
                cwd = currentDir,
                output = "Error menjalankan shell: ${t.localizedMessage ?: t.javaClass.simpleName}",
                exitCode = 126,
                isError = true
            )
        } finally {
            activeProcess = null
            runCatching { proc?.destroy() }
        }

        val finalOut = buildString {
            append(sb.toString().trimEnd())
            if (truncated) append("\n[...output dipotong pada ${maxOutputChars / 1000}K karakter...]")
            if (timedOut) append("\n[Proses dihentikan otomatis: melewati batas ${timeoutMs / 1000} detik]")
        }
        CommandResult(
            cwd = workingDir.absolutePath,
            output = finalOut,
            exitCode = exitCode,
            isError = exitCode != 0
        )
    }

    fun stopActiveCommand() {
        runCatching {
            activeProcess?.destroyForcibly()
            activeProcess = null
        }
    }

    suspend fun listDirectory(path: String): Pair<List<FileSystemEntry>, String?> =
        withContext(Dispatchers.IO) {
            val dir = File(path)
            if (!dir.exists()) {
                return@withContext emptyList<FileSystemEntry>() to "Direktori tidak ditemukan: $path"
            }
            val files = runCatching { dir.listFiles() }.getOrNull()
            if (files == null) {
                return@withContext emptyList<FileSystemEntry>() to
                    "Akses direktori dibatasi oleh izin SELinux/Android ($path). Gunakan Terminal atau direktori lain seperti /sdcard atau Folder Aplikasi."
            }
            val entries = files.map { file ->
                FileSystemEntry(
                    path = file.absolutePath,
                    name = file.name,
                    isDirectory = file.isDirectory,
                    sizeBytes = if (file.isDirectory) 0L else runCatching { file.length() }.getOrDefault(0L),
                    lastModifiedMs = runCatching { file.lastModified() }.getOrDefault(0L),
                    canRead = runCatching { file.canRead() }.getOrDefault(false),
                    canWrite = runCatching { file.canWrite() }.getOrDefault(false)
                )
            }.sortedWith(compareByDescending<FileSystemEntry> { it.isDirectory }.thenBy { it.name.lowercase(Locale.getDefault()) })
            entries to null
        }

    suspend fun readFilePreview(path: String, maxBytes: Int = 8192): String =
        withContext(Dispatchers.IO) {
            val file = File(path)
            if (!file.exists() || !file.canRead() || file.isDirectory) {
                return@withContext "File tidak dapat dibaca secara langsung."
            }
            runCatching {
                file.inputStream().use { input ->
                    val buf = ByteArray(maxBytes)
                    val read = input.read(buf)
                    if (read <= 0) "(File kosong)"
                    else String(buf, 0, read, Charsets.UTF_8)
                }
            }.getOrElse { "Gagal membaca file: ${it.localizedMessage}" }
        }

    private fun resolveShellPath(): String {
        val candidates = listOf("/system/bin/sh", "/bin/sh", "/system/xbin/sh")
        return candidates.firstOrNull { File(it).exists() } ?: "sh"
    }

    private fun readTextSafe(path: String): String =
        runCatching { File(path).readText().trim() }.getOrDefault("")

    private fun runQuickCommand(command: String): String =
        runCatching {
            val p = ProcessBuilder(resolveShellPath(), "-c", command)
                .redirectErrorStream(true)
                .start()
            val out = p.inputStream.bufferedReader().readText().trim()
            p.waitFor()
            out.lineSequence().firstOrNull().orEmpty()
        }.getOrDefault("")

    private fun parseMemInfo(raw: String): Map<String, Long> {
        val map = mutableMapOf<String, Long>()
        raw.lineSequence().forEach { line ->
            val parts = line.split(":")
            if (parts.size == 2) {
                val key = parts[0].trim()
                val value = parts[1].trim().split(Regex("\\s+")).firstOrNull()?.toLongOrNull()
                if (value != null) map[key] = value
            }
        }
        return map
    }

    private data class CpuParsed(val coreCount: Int, val hardware: String, val modelName: String)

    private fun parseCpuInfo(raw: String): CpuParsed {
        var cores = 0
        var hardware = ""
        var modelName = ""
        raw.lineSequence().forEach { line ->
            when {
                line.startsWith("processor") -> cores++
                line.startsWith("Hardware", ignoreCase = true) && hardware.isEmpty() ->
                    hardware = line.substringAfter(":").trim()
                line.startsWith("model name", ignoreCase = true) && modelName.isEmpty() ->
                    modelName = line.substringAfter(":").trim()
                line.startsWith("CPU implementer", ignoreCase = true) && modelName.isEmpty() ->
                    modelName = "ARM (${line.substringAfter(":").trim()})"
            }
        }
        val fallbackCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        return CpuParsed(
            coreCount = if (cores > 0) cores else fallbackCores,
            hardware = hardware.ifEmpty { android.os.Build.HARDWARE.orEmpty().ifEmpty { "ARM SoC" } },
            modelName = modelName.ifEmpty { android.os.Build.SOC_MODEL.takeIf { android.os.Build.VERSION.SDK_INT >= 31 } ?: android.os.Build.BOARD.orEmpty() }
        )
    }

    private data class LoadParsed(val one: Float, val five: Float, val fifteen: Float, val tasks: String)

    private fun parseLoadAvg(raw: String): LoadParsed {
        val tokens = raw.trim().split(Regex("\\s+"))
        return if (tokens.size >= 4) {
            LoadParsed(
                one = tokens[0].toFloatOrNull() ?: 0f,
                five = tokens[1].toFloatOrNull() ?: 0f,
                fifteen = tokens[2].toFloatOrNull() ?: 0f,
                tasks = tokens[3]
            )
        } else {
            LoadParsed(0f, 0f, 0f, "-")
        }
    }

    private fun readCoreFrequencies(coreCount: Int): List<Int> {
        val count = coreCount.coerceAtMost(12)
        return (0 until count).mapNotNull { idx ->
            val raw = readTextSafe("/sys/devices/system/cpu/cpu$idx/cpufreq/scaling_cur_freq")
            raw.toLongOrNull()?.let { (it / 1000L).toInt() }
        }
    }

    private fun parseMounts(raw: String): List<LinuxMount> {
        val priorityPrefixes = listOf("/", "/system", "/vendor", "/product", "/data", "/storage", "/proc", "/sys", "/dev")
        return raw.lineSequence()
            .mapNotNull { line ->
                val parts = line.trim().split(Regex("\\s+"))
                if (parts.size >= 4) {
                    LinuxMount(
                        device = parts[0],
                        mountPoint = parts[1],
                        fsType = parts[2],
                        options = parts[3].take(40)
                    )
                } else null
            }
            .filter { mount ->
                mount.mountPoint == "/" || priorityPrefixes.any { mount.mountPoint.startsWith(it) && mount.mountPoint.count { ch -> ch == '/' } <= 2 }
            }
            .distinctBy { it.mountPoint }
            .take(36)
            .toList()
    }

    private fun readSelinuxMode(): String {
        val out = runQuickCommand("getenforce")
        if (out.isNotEmpty()) return out
        val raw = readTextSafe("/sys/fs/selinux/enforce")
        return when (raw) {
            "1" -> "Enforcing"
            "0" -> "Permissive"
            else -> "Enforcing (Kernel Android)"
        }
    }

    private fun formatUptime(seconds: Long): String {
        if (seconds <= 0L) return "-"
        val days = seconds / 86_400
        val hours = (seconds % 86_400) / 3_600
        val minutes = (seconds % 3_600) / 60
        val secs = seconds % 60
        return buildString {
            if (days > 0) append("${days}h ")
            if (hours > 0 || days > 0) append("${hours}j ")
            append("${minutes}m ${secs}d")
        }.trim()
    }

    private fun File.canonicalFileOrSelf(): File = runCatching { canonicalFile }.getOrDefault(absoluteFile)

    data class CommandResult(
        val cwd: String,
        val output: String,
        val exitCode: Int,
        val isError: Boolean = false,
        val clearRequested: Boolean = false
    )

    companion object {
        fun formatKb(kb: Long): String {
            if (kb <= 0L) return "0 MB"
            val mb = kb / 1024.0
            return if (mb >= 1024.0) {
                String.format(Locale.getDefault(), "%.2f GB", mb / 1024.0)
            } else {
                String.format(Locale.getDefault(), "%.0f MB", mb)
            }
        }
    }
}
