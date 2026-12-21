package com.example.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import com.example.service.SessionKeepAliveService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.BufferedInputStream
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale
import org.tukaani.xz.XZInputStream
import kotlin.coroutines.coroutineContext

enum class LinuxDistro(
    val id: String,
    val displayName: String,
    val defaultShell: String,
    val packageTool: String,
    val approxSizeLabel: String,
    val description: String = "",
    /** True bila sumber resmi hanya menyediakan arm64 (tidak ada armhf). */
    val arm64Only: Boolean = false
) {
    ANDROID_SH(
        id = "android",
        displayName = "Android /sh",
        defaultShell = "/system/bin/sh",
        packageTool = "toybox",
        approxSizeLabel = "Bawaan"
    ),
    UBUNTU(
        id = "ubuntu",
        displayName = "Ubuntu 24.04",
        defaultShell = "/bin/bash",
        packageTool = "apt",
        approxSizeLabel = "~30 MB",
        description = "Ubuntu Base resmi dari Canonical dengan bash & apt package manager. Tanpa Termux."
    ),
    ALPINE(
        id = "alpine",
        displayName = "Alpine Linux",
        defaultShell = "/bin/sh",
        packageTool = "apk",
        approxSizeLabel = "~4 MB",
        description = "Linux super ringan (~4 MB) dengan musl libc & apk package manager. Cocok untuk pengujian cepat."
    ),
    DEBIAN(
        id = "debian",
        displayName = "Debian 12 Bookworm",
        defaultShell = "/bin/bash",
        packageTool = "apt",
        approxSizeLabel = "~60 MB (perkiraan)",
        description = "Debian 12 Bookworm (image rootfs LXC resmi, arm64 & armhf) dengan apt."
    ),
    ARCH(
        id = "arch",
        displayName = "Arch Linux",
        defaultShell = "/bin/bash",
        packageTool = "pacman",
        approxSizeLabel = "~150 MB (perkiraan)",
        description = "Arch Linux rolling-release dengan pacman (image rootfs LXC, hanya arm64).",
        arm64Only = true
    ),
    FEDORA(
        id = "fedora",
        displayName = "Fedora Minimal",
        defaultShell = "/bin/bash",
        packageTool = "dnf",
        approxSizeLabel = "~100 MB (perkiraan)",
        description = "Fedora rilis terbaru (image rootfs LXC, hanya arm64) dengan dnf.",
        arm64Only = true
    ),
    KALI(
        id = "kali",
        displayName = "Kali NetHunter (Rootless)",
        defaultShell = "/bin/bash",
        packageTool = "apt",
        approxSizeLabel = "~200 MB (perkiraan)",
        description = "Kali Linux NetHunter rootfs minimal (arm64 & armhf) untuk mode tanpa root, dengan apt."
    )
}

enum class LinuxBackend(val label: String) {
    ROOT_CHROOT("Root chroot (su)"),
    PROOT("PRoot (Non-Root)"),
    ANDROID_SH("Android /system/bin/sh"),
    UNAVAILABLE("Butuh su atau binary proot")
}

data class DistroStatus(
    val distro: LinuxDistro,
    val installed: Boolean = false,
    val rootfsPath: String = "",
    val sizeBytes: Long = 0L,
    val osReleasePretty: String = "",
    val packageCount: Int = 0
)

data class RootfsEnvironmentState(
    val cpuAbi: String = "arm64-v8a",
    val androidSdk: Int = Build.VERSION.SDK_INT,
    val nativeLibDir: String = "",
    val isRootAvailable: Boolean = false,
    val suPath: String? = null,
    val isProotAvailable: Boolean = false,
    val prootPath: String? = null,
    val prootSourceLabel: String = "Belum ada",
    val isFilesDirExecBlocked: Boolean = false,
    val isShizukuInstalled: Boolean = false,
    val isElevatedServerRunning: Boolean = false,
    val isAvfTerminalInstalled: Boolean = false,
    val statuses: Map<LinuxDistro, DistroStatus> = emptyMap(),
    val phantom: PhantomState = PhantomState(),
    val keepAliveRunning: Boolean = false,
    val isBusy: Boolean = false,
    val progressFraction: Float? = null,
    val progressMessage: String = "",
    val lastError: String? = null
) {
    fun statusOf(distro: LinuxDistro): DistroStatus = statuses[distro] ?: DistroStatus(distro)

    val ubuntuStatus: DistroStatus get() = statusOf(LinuxDistro.UBUNTU)
    val alpineStatus: DistroStatus get() = statusOf(LinuxDistro.ALPINE)

    val preferredLinuxBackend: LinuxBackend
        get() = when {
            isRootAvailable -> LinuxBackend.ROOT_CHROOT
            isProotAvailable -> LinuxBackend.PROOT
            else -> LinuxBackend.UNAVAILABLE
        }
}

/** Arsitektur rootfs Linux yang cocok dengan ABI perangkat. */
internal enum class RootfsArch(val ubuntu: String, val alpine: String, val lxc: String, val kali: String) {
    ARM64(ubuntu = "arm64", alpine = "aarch64", lxc = "arm64", kali = "arm64"),   // arm64-v8a (armv8a)
    ARMHF(ubuntu = "armhf", alpine = "armv7", lxc = "armhf", kali = "armhf"),     // armeabi-v7a (armv7a)
    AMD64(ubuntu = "amd64", alpine = "x86_64", lxc = "amd64", kali = "amd64")     // hanya untuk emulator/pengembangan
}

/** Memilih arsitektur rootfs dari daftar ABI perangkat (urutan = prioritas Android). */
internal fun detectRootfsArch(abis: Array<String>): RootfsArch? =
    abis.firstNotNullOfOrNull { abi ->
        when (abi.lowercase()) {
            "arm64-v8a" -> RootfsArch.ARM64
            "armeabi-v7a" -> RootfsArch.ARMHF
            "x86_64" -> RootfsArch.AMD64
            else -> null
        }
    }

class LinuxRootfsManager(private val context: Context) {

    private val baseDir: File
        get() = File(context.filesDir, "linux").apply { mkdirs() }

    private val binDir: File
        get() = File(context.filesDir, "bin").apply { mkdirs() }

    private val prootBinaryFile: File
        get() = File(binDir, "proot")

    private val avfPackageName = "com.android.virtualization.terminal"
    private val shizukuPackageName = "moe.shizuku.privileged.api"

    private val nativeLibDir: String
        get() = context.applicationInfo.nativeLibraryDir.orEmpty()

    /** Daemon Rust bersama (Phase 3): dipakai untuk unduh dan ekstrak rootfs. */
    private val daemon: WinmobileDaemon
        get() = WinmobileDaemon.shared(context)

    /**
     * True bila `winmobile-daemon` ada di APK dan berhasil dijalankan. Bila tidak, unduh/ekstrak
     * memakai jalur Kotlin lama (`downloadFile` / `extractTarXzIntoDistro` / `tar`).
     */
    private suspend fun daemonReady(): Boolean =
        daemon.isAvailable && daemon.ensureRunning().isSuccess

    fun rootfsDir(distro: LinuxDistro): File = File(baseDir, distro.id)

    suspend fun inspectEnvironment(): RootfsEnvironmentState = withContext(Dispatchers.IO) {
        val abi = Build.SUPPORTED_ABIS.firstOrNull().orEmpty().ifEmpty { "arm64-v8a" }
        val su = findSuBinary()
        val (proot, prootSource) = findProotBinaryWithSource()
        val avfInstalled = isPackageInstalled(avfPackageName)
        val shizukuInstalled = isPackageInstalled(shizukuPackageName)
        val wxBlocked = checkFilesDirExecBlocked()
        RootfsEnvironmentState(
            cpuAbi = abi,
            androidSdk = Build.VERSION.SDK_INT,
            nativeLibDir = nativeLibDir,
            isRootAvailable = su != null,
            suPath = su,
            isProotAvailable = proot != null,
            prootPath = proot,
            prootSourceLabel = prootSource,
            isFilesDirExecBlocked = wxBlocked,
            isShizukuInstalled = shizukuInstalled,
            isElevatedServerRunning = runCatching { rikka.shizuku.Shizuku.pingBinder() }.getOrDefault(false),
            isAvfTerminalInstalled = avfInstalled,
            statuses = LinuxDistro.entries
                .filter { it != LinuxDistro.ANDROID_SH }
                .associateWith { inspectDistro(it) },
            phantom = PhantomProcessGuard(context).inspect(),
            keepAliveRunning = SessionKeepAliveService.running
        )
    }

    private fun inspectDistro(distro: LinuxDistro): DistroStatus {
        val dir = rootfsDir(distro)
        val osReleaseFile = File(dir, "etc/os-release")
        val shFile = File(dir, "bin/sh")
        val installed = dir.exists() && (osReleaseFile.exists() || shFile.exists())
        val pretty = if (osReleaseFile.exists()) {
            runCatching {
                osReleaseFile.readLines()
                    .firstOrNull { it.startsWith("PRETTY_NAME=") }
                    ?.substringAfter("=")
                    ?.trim('"')
                    .orEmpty()
            }.getOrDefault(distro.displayName)
        } else ""
        val size = if (installed) computeFolderSize(dir) else 0L
        val pkgCount = if (installed) countDistroPackages(distro, dir) else 0
        return DistroStatus(
            distro = distro,
            installed = installed,
            rootfsPath = dir.absolutePath,
            sizeBytes = size,
            osReleasePretty = pretty.ifEmpty { distro.displayName },
            packageCount = pkgCount
        )
    }

    private fun countDistroPackages(distro: LinuxDistro, dir: File): Int {
        return runCatching {
            when (distro) {
                LinuxDistro.UBUNTU, LinuxDistro.DEBIAN, LinuxDistro.KALI -> {
                    val status = File(dir, "var/lib/dpkg/status")
                    if (!status.exists()) 0
                    else status.useLines { lines -> lines.count { it.startsWith("Package: ") } }
                }
                LinuxDistro.ALPINE -> {
                    val installed = File(dir, "lib/apk/db/installed")
                    if (!installed.exists()) 0
                    else installed.useLines { lines -> lines.count { it.startsWith("P:") } }
                }
                LinuxDistro.ARCH ->
                    File(dir, "var/lib/pacman/local").list()?.count { it != "ALPM_DB_VERSION" } ?: 0
                LinuxDistro.FEDORA, LinuxDistro.ANDROID_SH -> 0 // rpmdb (sqlite) tidak dibaca
            }
        }.getOrDefault(0)
    }

    suspend fun downloadAndInstall(
        distro: LinuxDistro,
        onProgress: (Float?, String) -> Unit
    ): Result<DistroStatus> = withContext(Dispatchers.IO) {
        runCatching {
            val arch = detectRootfsArch(Build.SUPPORTED_ABIS)
                ?: error("ABI perangkat tidak didukung: ${Build.SUPPORTED_ABIS.joinToString()}")
            if (distro.arm64Only && arch == RootfsArch.ARMHF) {
                error("${distro.displayName} hanya tersedia untuk arm64-v8a. Di perangkat armeabi-v7a gunakan Alpine, Debian, atau Kali.")
            }
            onProgress(null, "Menghubungi mirror resmi untuk ${distro.displayName}...")
            val source = resolveSource(distro, arch)

            // Laporan progres unduhan; dipakai jalur daemon maupun jalur Kotlin.
            fun reportDownload(fraction: Float, downloaded: Long, total: Long) {
                val pct = if (total > 0) "${(fraction * 100).toInt()}%" else ""
                val msg = if (total > 0) {
                    "Mengunduh ${distro.displayName}: ${SystemIntegrationHelper.formatBytes(downloaded)} / ${SystemIntegrationHelper.formatBytes(total)} $pct"
                } else {
                    "Mengunduh ${distro.displayName}: ${SystemIntegrationHelper.formatBytes(downloaded)}"
                }
                onProgress(fraction.takeIf { total > 0 }, msg)
            }

            if (daemonReady()) {
                // Jalur daemon (Phase 3): checksum resmi diambil lebih dulu, lalu daemon mengunduh
                // (resumable lewat <berkas>.part) dan memverifikasi SHA-256 sendiri; checksum tidak
                // cocok = unduhan gagal dan .part dihapus oleh daemon.
                onProgress(null, "Mengambil checksum SHA-256 ${source.filename}...")
                val expectedSha256 = resolveExpectedSha256(source)
                // Awalan checksum pada nama berkas: .part dari build mirror lain (mis. rootfs.tar.xz
                // LXC yang namanya selalu sama) tidak pernah dilanjutkan ke build yang berbeda.
                val archiveFile = File(context.cacheDir, "${distro.id}-${expectedSha256.take(12)}-${source.filename}")
                daemon.download(source.url, archiveFile, expectedSha256) { p ->
                    val fraction = if (p.total > 0) (p.done.toFloat() / p.total.toFloat()).coerceIn(0f, 1f) else 0f
                    reportDownload(fraction, p.done, p.total)
                }.getOrThrow()
                try {
                    extractArchive(archiveFile, distro, onProgress)
                } finally {
                    archiveFile.delete()
                }
            } else {
                // Jalur Kotlin lama (daemon tidak ada di APK atau gagal dijalankan).
                val archiveFile = File(context.cacheDir, "${distro.id}-${source.filename}")
                downloadFile(source.url, archiveFile) { fraction, downloaded, total ->
                    reportDownload(fraction, downloaded, total)
                }

                try {
                    onProgress(null, "Memverifikasi SHA-256 ${source.filename}...")
                    val expectedSha256 = resolveExpectedSha256(source)
                    val actualSha256 = computeSha256(archiveFile)
                    if (!actualSha256.equals(expectedSha256, ignoreCase = true)) {
                        error(
                            "SHA-256 tidak cocok untuk ${source.filename}. " +
                                "Diharapkan $expectedSha256, didapat $actualSha256. Instalasi dibatalkan."
                        )
                    }
                    extractArchive(archiveFile, distro, onProgress)
                } finally {
                    archiveFile.delete()
                }
            }
            configureBaseSystemFiles(distro)

            val status = inspectDistro(distro)
            if (!status.installed) {
                error("Ekstraksi selesai tetapi /bin/sh atau /etc/os-release tidak ditemukan.")
            }
            onProgress(1f, "${distro.displayName} berhasil dipasang!")
            status
        }
    }

    suspend fun importLocalArchive(
        uri: Uri,
        distro: LinuxDistro,
        onProgress: (Float?, String) -> Unit
    ): Result<DistroStatus> = withContext(Dispatchers.IO) {
        runCatching {
            onProgress(null, "Menyalin arsip rootfs lokal...")
            val archiveFile = File(context.cacheDir, "import_${distro.id}.tar.gz")
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(archiveFile).use { output ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buf)
                        if (read <= 0) break
                        output.write(buf, 0, read)
                    }
                }
            } ?: error("Tidak dapat membaca file yang dipilih.")

            try {
                extractArchive(archiveFile, distro, onProgress)
            } finally {
                archiveFile.delete()
            }
            configureBaseSystemFiles(distro)

            val status = inspectDistro(distro)
            if (!status.installed) {
                error("Arsip tidak berisi struktur rootfs Linux yang valid (/bin/sh atau /etc/os-release).")
            }
            status
        }
    }

    suspend fun importProotBinary(uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val dest = prootBinaryFile
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(dest).use { output ->
                    input.copyTo(output)
                }
            } ?: error("Tidak dapat membaca binary proot.")
            dest.setExecutable(true, false)
            dest.setReadable(true, false)
            if (!dest.canExecute()) {
                runCatching {
                    ProcessBuilder("/system/bin/sh", "-c", "chmod 755 '${dest.absolutePath}'")
                        .start()
                        .waitFor()
                }
            }
            dest.absolutePath
        }
    }

    suspend fun removeDistro(distro: LinuxDistro): Boolean = withContext(Dispatchers.IO) {
        val dir = rootfsDir(distro)
        if (!dir.exists()) return@withContext true
        // Menghapus rootfs yang masih punya mount bisa ikut menghapus isi mount tersebut.
        if (hasActiveMounts(distro)) return@withContext false
        runCatching {
            dir.deleteRecursively()
        }.getOrDefault(false)
    }

    suspend fun executeInDistro(
        distro: LinuxDistro,
        command: String,
        timeoutMs: Long = 15_000L,
        maxOutputChars: Int = 28_000
    ): LinuxKernelBridge.CommandResult = withContext(Dispatchers.IO) {
        val status = inspectDistro(distro)
        if (!status.installed) {
            return@withContext LinuxKernelBridge.CommandResult(
                cwd = "/",
                output = "${distro.displayName} belum terpasang. Buka ikon Ubuntu OS di desktop untuk mengunduh atau mengimpor rootfs.",
                exitCode = 1,
                isError = true
            )
        }

        val suPath = findSuBinary()
        val prootPath = findProotBinary()
        val rootPath = status.rootfsPath
        val shellBin = if (File(rootfsDir(distro), "bin/bash").exists()) "/bin/bash" else "/bin/sh"

        if (suPath != null) {
            val script = buildChrootScript(rootPath, shellBin, command)
            return@withContext runProcess(listOf(suPath, "-c", script), timeoutMs, maxOutputChars)
        }

        if (prootPath != null) {
            // Non-root real userspace execution via PRoot
            val tmpDir = File(context.cacheDir, "proot_tmp").apply { mkdirs() }
            val extraEnv = mutableMapOf(
                "PROOT_TMP_DIR" to tmpDir.absolutePath,
                "LD_LIBRARY_PATH" to nativeLibDir
            )
            val loaderCandidate = File(nativeLibDir, "libproot-loader.so")
            if (loaderCandidate.exists()) {
                extraEnv["PROOT_LOADER"] = loaderCandidate.absolutePath
            }
            val args = buildProotArgs(prootPath, rootPath, shellBin, command)
            return@withContext runProcess(
                args,
                timeoutMs,
                maxOutputChars,
                extraEnv = extraEnv
            )
        }

        // Neither root nor proot available yet — give honest, crystal clear feedback
        LinuxKernelBridge.CommandResult(
            cwd = rootPath,
            output = """
                RootFS ${distro.displayName} sudah terpasang (${status.packageCount} paket terdeteksi) di:
                $rootPath

                Untuk menjalankan bash/apt TANPA ROOT di Android ${Build.VERSION.RELEASE}:
                1. (Direkomendasikan) Taruh binary libproot.so (+ libproot-loader.so)
                   ke app/src/main/jniLibs/${Build.SUPPORTED_ABIS.firstOrNull() ?: "arm64-v8a"}/ lalu build APK.
                2. (Alternatif via Wireless ADB) Push proot ke /data/local/tmp/proot && chmod 755.
                3. (Android 15+/16) Aktifkan VM Debian resmi (AVF) di Developer Options.
                4. Sementara itu, mode "Android /sh" tetap aktif 100% di kernel Linux bawaan.
            """.trimIndent(),
            exitCode = 126,
            isError = true
        )
    }

    /**
     * Skrip root: chroot di dalam namespace privat (`unshare`), sehingga semua mount hilang sendiri saat
     * perintah selesai. PID/UTS/IPC ikut dipisah bila kernel mengizinkan. `/sdcard` HANYA di-bind bila
     * mount sudah dipastikan privat, supaya penghapusan rootfs tidak pernah menyentuh penyimpanan pengguna.
     */
    private fun buildChrootScript(rootPath: String, shellBin: String, command: String): String {
        val root = shellQuote(rootPath)
        val inner = listOf(
            "ROOT=$root",
            "PRIV=0",
            "if [ \"\$NS\" = 1 ]; then { mount --make-rprivate / || mount -o rprivate none /; } 2>/dev/null && PRIV=1; fi",
            "mkdir -p \"\$ROOT/proc\" \"\$ROOT/sys\" \"\$ROOT/dev\" \"\$ROOT/tmp\" \"\$ROOT/sdcard\"",
            "mountpoint -q \"\$ROOT/proc\" || mount -t proc proc \"\$ROOT/proc\" 2>/dev/null",
            "mountpoint -q \"\$ROOT/sys\" || mount -t sysfs sys \"\$ROOT/sys\" 2>/dev/null",
            "mountpoint -q \"\$ROOT/dev\" || mount -o bind /dev \"\$ROOT/dev\" 2>/dev/null",
            "mountpoint -q \"\$ROOT/dev/pts\" || mount -o bind /dev/pts \"\$ROOT/dev/pts\" 2>/dev/null",
            "if [ \"\$PRIV\" = 1 ]; then mount -o bind /sdcard \"\$ROOT/sdcard\" 2>/dev/null; fi",
            "exec chroot \"\$ROOT\" /usr/bin/env -i HOME=/root LANG=C.UTF-8 TERM=xterm-256color " +
                "PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin $shellBin -c ${shellQuote(command)}"
        ).joinToString("; ")
        val quoted = shellQuote(inner)
        return "if unshare -m -u -i -p -f true 2>/dev/null; then NS=1 exec unshare -m -u -i -p -f sh -c $quoted; " +
            "elif unshare -m true 2>/dev/null; then NS=1 exec unshare -m sh -c $quoted; " +
            "else NS=0 exec sh -c $quoted; fi"
    }

    private fun shellQuote(value: String): String = "'" + value.replace("'", "'\\''") + "'"

    /** True bila masih ada mount di dalam rootfs (mis. sisa chroot versi lama sebelum perangkat dimulai ulang). */
    private fun hasActiveMounts(distro: LinuxDistro): Boolean =
        runCatching {
            File("/proc/self/mounts").readText().contains("/files/linux/${distro.id}/")
        }.getOrDefault(false)

    fun buildAvfTerminalIntent(): Intent? =
        context.packageManager.getLaunchIntentForPackage(avfPackageName)

    /**
     * Menyusun argumen PRoot non-root:
     * - `--link2symlink` agar `dpkg`/`apt` bisa mengekstrak hardlink di filesystem Android.
     * - `--kill-on-exit` agar proses anak ikut berhenti saat sesi selesai.
     * - Bind-mount esensial (/dev, /dev/pts, /proc, /sys, /sdcard) hanya jika sumbernya ada.
     * - Fake /proc/stat, /proc/uptime, /proc/version bila Android memblokir pembacaan aslinya.
     * - Environment bersih: HOME=/root, LANG=C.UTF-8, TERM, PATH.
     */
    private fun buildProotArgs(
        prootPath: String,
        rootPath: String,
        shellBin: String,
        command: String
    ): List<String> = buildList {
        add(prootPath)
        add("-0")
        add("--link2symlink")
        add("--kill-on-exit")
        add("-r"); add(rootPath)
        add("-w"); add("/root")
        listOf("/dev", "/dev/pts", "/proc", "/sys", "/sdcard")
            .filter { File(it).exists() }
            .forEach { add("-b"); add(it) }
        prepareFakeProcFiles().forEach { (hostPath, guestPath) ->
            add("-b"); add("$hostPath:$guestPath")
        }
        add("/usr/bin/env"); add("-i")
        add("HOME=/root")
        add("LANG=C.UTF-8")
        add("TERM=xterm-256color")
        add("PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin")
        add(shellBin); add("-c"); add(command)
    }

    /** True bila berkas /proc dapat dibuka dan dibaca (Android 10+ sering memblokirnya untuk app biasa). */
    private fun isProcFileReadable(path: String): Boolean =
        runCatching { File(path).inputStream().use { it.read() } }.isSuccess

    /**
     * Membuat pengganti /proc/stat, /proc/uptime, /proc/version hanya untuk berkas yang tidak bisa dibaca.
     * Mengembalikan pasangan (path host, path di dalam guest) untuk di-bind oleh PRoot.
     */
    private fun prepareFakeProcFiles(): List<Pair<String, String>> {
        val dir = File(baseDir, ".fakeproc").apply { mkdirs() }
        val result = mutableListOf<Pair<String, String>>()
        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)

        fun fake(name: String, content: () -> String) {
            if (isProcFileReadable("/proc/$name")) return
            val f = File(dir, name)
            runCatching { f.writeText(content()) }
                .onSuccess { result += f.absolutePath to "/proc/$name" }
        }

        fake("stat") {
            val ticks = SystemClock.elapsedRealtime() / 10
            val bootTime = System.currentTimeMillis() / 1000 - SystemClock.elapsedRealtime() / 1000
            buildString {
                append("cpu  $ticks 0 0 $ticks 0 0 0 0 0 0\n")
                for (i in 0 until cores) append("cpu$i $ticks 0 0 $ticks 0 0 0 0 0 0\n")
                append("intr 0\nctxt 0\nbtime $bootTime\nprocesses 1\nprocs_running 1\nprocs_blocked 0\n")
            }
        }
        fake("uptime") {
            val up = SystemClock.elapsedRealtime() / 1000.0
            String.format(Locale.US, "%.2f %.2f\n", up, up * cores)
        }
        fake("version") {
            "Linux version ${System.getProperty("os.version") ?: "5.10"}-winmobile (winmobile@android) #1 SMP PREEMPT\n"
        }
        return result
    }

    private fun resolveSource(distro: LinuxDistro, arch: RootfsArch): ArchiveSource = when (distro) {
        LinuxDistro.UBUNTU -> {
            val archName = arch.ubuntu
            val indexUrl = "https://cdimage.ubuntu.com/ubuntu-base/releases/24.04/release/"
            val html = runCatching { fetchText(indexUrl) }.getOrDefault("")
            val regex = Regex("""ubuntu-base-24\.04(?:\.\d+)?-base-$archName\.tar\.gz""")
            val found = regex.findAll(html)
                .map { it.value }
                .distinct()
                .sortedDescending()
                .firstOrNull()
            val filename = when {
                found != null -> found
                // armhf belum terverifikasi tersedia: jangan menebak nama berkas.
                arch == RootfsArch.ARMHF -> error(
                    "Ubuntu 24.04 armhf tidak ditemukan di mirror resmi. " +
                        "Gunakan Alpine (armv7), Debian (armhf), atau impor rootfs armhf."
                )
                else -> "ubuntu-base-24.04-base-$archName.tar.gz"
            }
            ArchiveSource(indexUrl + filename, filename, ChecksumSource.SumsFile(indexUrl + "SHA256SUMS", filename))
        }
        LinuxDistro.ALPINE -> {
            val archName = arch.alpine
            val indexUrl = "https://dl-cdn.alpinelinux.org/alpine/latest-stable/releases/$archName/"
            val html = runCatching { fetchText(indexUrl) }.getOrDefault("")
            val regex = Regex("""alpine-minirootfs-\d+\.\d+\.\d+-$archName\.tar\.gz""")
            val filename = regex.findAll(html)
                .map { it.value }
                .distinct()
                .sortedDescending()
                .firstOrNull()
                ?: "alpine-minirootfs-3.21.0-$archName.tar.gz"
            ArchiveSource(indexUrl + filename, filename, ChecksumSource.Sidecar("$indexUrl$filename.sha256"))
        }
        LinuxDistro.DEBIAN, LinuxDistro.ARCH, LinuxDistro.FEDORA -> resolveLxcSource(distro, arch)
        LinuxDistro.KALI -> resolveKaliSource(arch)
        LinuxDistro.ANDROID_SH -> error("Android /sh adalah bawaan sistem.")
    }

    /**
     * Image rootfs LXC resmi (images.linuxcontainers.org). Nama build terbaru dicari lewat
     * `meta/1.0/index-system` (fallback: listing direktori), bukan ditebak; checksum diambil dari
     * `SHA256SUMS` pada direktori build yang sama.
     */
    private fun resolveLxcSource(distro: LinuxDistro, arch: RootfsArch): ArchiveSource {
        val lxcName = when (distro) {
            LinuxDistro.DEBIAN -> "debian"
            LinuxDistro.ARCH -> "archlinux"
            LinuxDistro.FEDORA -> "fedora"
            else -> error("Bukan distro LXC: ${distro.displayName}")
        }
        val base = RootfsSources.LXC_BASE
        val index = runCatching { fetchText("$base/meta/1.0/index-system", timeoutMs = 30_000) }.getOrNull()
        val release = when (distro) {
            LinuxDistro.DEBIAN -> "bookworm"
            LinuxDistro.ARCH -> "current"
            else -> index?.let { RootfsSources.latestNumericRelease(it, lxcName, arch.lxc) }
                ?: runCatching { RootfsSources.highestNumericDirFromListing(fetchText("$base/images/$lxcName/")) }.getOrNull()
                ?: error("Tidak dapat menentukan rilis ${distro.displayName} dari server image LXC ($base). Periksa koneksi atau impor rootfs manual.")
        }
        val buildBase = index
            ?.let { RootfsSources.latestLxcBuildPath(it, lxcName, release, arch.lxc) }
            ?.let { base + it }
            ?: run {
                val dirUrl = "$base/images/$lxcName/$release/${arch.lxc}/default/"
                val html = runCatching { fetchText(dirUrl) }.getOrNull()
                    ?: error("Image ${distro.displayName} untuk ${arch.lxc} tidak ditemukan di server image LXC ($base).")
                val dir = RootfsSources.latestBuildDirFromListing(html)
                    ?: error("Tidak ada build ${distro.displayName} untuk ${arch.lxc} di server image LXC.")
                "$dirUrl$dir/"
            }
        return ArchiveSource(
            url = buildBase + "rootfs.tar.xz",
            filename = "rootfs.tar.xz",
            checksum = ChecksumSource.SumsFile(buildBase + "SHA256SUMS", "rootfs.tar.xz")
        )
    }

    /** Kali NetHunter rootfs minimal; nama berkas dicari di SHA256SUMS resmi (bukan ditebak). */
    private fun resolveKaliSource(arch: RootfsArch): ArchiveSource {
        val sumsUrl = RootfsSources.KALI_NETHUNTER_BASE + "SHA256SUMS"
        val text = runCatching { fetchText(sumsUrl, timeoutMs = 30_000) }
            .getOrElse { error("Tidak dapat mengambil daftar checksum Kali: $sumsUrl (${it.message})") }
        val name = RootfsSources.findKaliMinimal(RootfsSources.parseSha256Sums(text), arch.kali)
            ?: error("Rootfs Kali NetHunter minimal untuk ${arch.kali} tidak ada di daftar checksum resmi. Impor arsip secara manual.")
        return ArchiveSource(RootfsSources.KALI_NETHUNTER_BASE + name, name, ChecksumSource.SumsFile(sumsUrl, name))
    }

    /**
     * Mengambil checksum SHA-256 resmi dari mirror yang sama dengan arsipnya.
     * Gagal mengambil checksum = instalasi dibatalkan (tidak memasang arsip tanpa verifikasi).
     */
    private fun resolveExpectedSha256(source: ArchiveSource): String {
        val hex64 = Regex("[0-9a-fA-F]{64}")
        val hash = when (val c = source.checksum) {
            is ChecksumSource.SumsFile -> {
                val text = runCatching { fetchText(c.url, timeoutMs = 30_000) }
                    .getOrElse { error("Tidak dapat mengambil daftar checksum: ${c.url} (${it.message})") }
                RootfsSources.parseSha256Sums(text)[c.entryName]
                    ?: error("Daftar checksum tidak memuat entri untuk ${c.entryName}")
            }
            is ChecksumSource.Sidecar -> {
                val text = runCatching { fetchText(c.url) }
                    .getOrElse { error("Tidak dapat mengambil checksum: ${c.url} (${it.message})") }
                text.trim().split(Regex("\\s+")).firstOrNull()
                    ?: error("Berkas checksum kosong: ${c.url}")
            }
        }
        if (!hex64.matches(hash)) error("Format checksum SHA-256 tidak valid untuk ${source.filename}")
        return hash.lowercase()
    }

    private suspend fun computeSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                coroutineContext.ensureActive()
                val read = input.read(buf)
                if (read <= 0) break
                digest.update(buf, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun fetchText(urlString: String, timeoutMs: Int = 10_000): String {
        val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = timeoutMs
            instanceFollowRedirects = true
        }
        return try {
            conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private suspend fun downloadFile(
        urlString: String,
        target: File,
        onProgress: (Float, Long, Long) -> Unit
    ) {
        val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 20_000
            instanceFollowRedirects = true
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                error("Gagal mengunduh (HTTP $code): $urlString")
            }
            val total = conn.contentLengthLong
            var downloaded = 0L
            var lastReportMs = 0L
            conn.inputStream.use { input ->
                FileOutputStream(target).use { output ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buf)
                        if (read <= 0) break
                        output.write(buf, 0, read)
                        downloaded += read
                        val now = System.currentTimeMillis()
                        if (now - lastReportMs > 180L || downloaded == total) {
                            lastReportMs = now
                            val fraction = if (total > 0L) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                            onProgress(fraction, downloaded, total)
                        }
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
    }

    private enum class ArchiveKind { GZIP, XZ, UNKNOWN }

    private fun sniffArchive(file: File): ArchiveKind {
        val head = ByteArray(6)
        val n = FileInputStream(file).use { it.read(head) }
        return when {
            n >= 2 && head[0] == 0x1F.toByte() && head[1] == 0x8B.toByte() -> ArchiveKind.GZIP
            n >= 6 && head[0] == 0xFD.toByte() && head[1] == 0x37.toByte() && head[2] == 0x7A.toByte() &&
                head[3] == 0x58.toByte() && head[4] == 0x5A.toByte() && head[5] == 0x00.toByte() -> ArchiveKind.XZ
            else -> ArchiveKind.UNKNOWN
        }
    }

    /**
     * Mengekstrak .tar.gz atau .tar.xz (dikenali dari isi berkas). Bila `winmobile-daemon` siap, ekstraksi
     * dilakukan olehnya; bila tidak, jalur Kotlin lama (tar bawaan Android / pengekstrak sendiri).
     */
    private suspend fun extractArchive(
        archive: File,
        distro: LinuxDistro,
        onProgress: (Float?, String) -> Unit
    ) {
        val kind = sniffArchive(archive)
        if (kind == ArchiveKind.UNKNOWN) error("Format arsip tidak dikenali. Gunakan .tar.gz atau .tar.xz.")
        if (daemonReady()) {
            extractWithDaemon(archive, distro, onProgress)
        } else when (kind) {
            ArchiveKind.GZIP -> {
                onProgress(null, "Mengekstrak rootfs ${distro.displayName} (tar -xzf)...")
                extractTarGzIntoDistro(archive, distro)
            }
            ArchiveKind.XZ -> extractTarXzIntoDistro(archive, distro, onProgress)
            ArchiveKind.UNKNOWN -> Unit // sudah ditolak di atas
        }
        flattenSingleTopDir(rootfsDir(distro))
    }

    /**
     * Ekstraksi lewat `winmobile-daemon` (streaming tanpa berkas sementara; symlink dipertahankan,
     * hardlink diganti salinan). Hasil ditulis ke direktori sementara lalu dipindah ke rootfs, jadi
     * pembatalan atau kegagalan di tengah jalan tidak meninggalkan rootfs setengah jadi yang
     * terbaca "terpasang".
     */
    private suspend fun extractWithDaemon(
        archive: File,
        distro: LinuxDistro,
        onProgress: (Float?, String) -> Unit
    ) {
        val dest = rootfsDir(distro)
        val staging = File(baseDir, ".${distro.id}.extracting")
        if (staging.exists()) staging.deleteRecursively()
        staging.mkdirs()
        try {
            onProgress(null, "Mengekstrak rootfs ${distro.displayName} (daemon)...")
            daemon.extract(archive, staging) { p ->
                val fraction = if (p.total > 0) (p.done.toFloat() / p.total.toFloat()).coerceIn(0f, 1f) else null
                onProgress(
                    fraction,
                    "Mengekstrak ${distro.displayName}: ${SystemIntegrationHelper.formatBytes(p.done)} / ${SystemIntegrationHelper.formatBytes(p.total)}"
                )
            }.getOrThrow()
            if (dest.exists()) dest.deleteRecursively()
            if (!staging.renameTo(dest)) {
                error("Gagal memindahkan hasil ekstraksi ke ${dest.absolutePath}")
            }
        } catch (t: Throwable) {
            // Setelah koneksi putus, daemon baru berhenti pada pesan progres berikutnya: tunggu
            // sebentar lalu hapus lagi supaya tidak ada sisa tulisan terakhirnya.
            withContext(NonCancellable) {
                staging.deleteRecursively()
                delay(800)
                staging.deleteRecursively()
            }
            throw t
        }
    }

    private suspend fun extractTarXzIntoDistro(
        archive: File,
        distro: LinuxDistro,
        onProgress: (Float?, String) -> Unit
    ) {
        val dest = rootfsDir(distro)
        if (dest.exists()) dest.deleteRecursively()
        dest.mkdirs()
        val ctx = coroutineContext
        val total = archive.length().coerceAtLeast(1L)
        val counting = CountingInputStream(BufferedInputStream(FileInputStream(archive), 128 * 1024))
        var lastReportMs = 0L
        try {
            XZInputStream(counting, -1).use { xz ->
                RootfsTarExtractor.extract(
                    input = xz,
                    destRoot = dest,
                    fs = AndroidRootfsFsOps,
                    checkCancelled = { ctx.ensureActive() },
                    onEntry = { entries ->
                        val now = SystemClock.elapsedRealtime()
                        if (now - lastReportMs > 250L) {
                            lastReportMs = now
                            onProgress(
                                (counting.count.toFloat() / total.toFloat()).coerceIn(0f, 1f),
                                "Mengekstrak ${distro.displayName}: $entries entri"
                            )
                        }
                    }
                )
            }
        } catch (oom: OutOfMemoryError) {
            dest.deleteRecursively()
            error("Memori tidak cukup untuk mendekompresi arsip .tar.xz. Tutup aplikasi lain lalu coba lagi.")
        } catch (t: Throwable) {
            dest.deleteRecursively() // jangan tinggalkan rootfs setengah jadi yang terbaca "terpasang"
            throw t
        }
    }

    /**
     * Beberapa arsip (mis. Kali NetHunter) membungkus rootfs dalam satu direktori teratas.
     * Bila root belum berisi etc/bin/usr tetapi tepat satu subdirektori yang berisi, isinya dinaikkan.
     */
    private fun flattenSingleTopDir(root: File) {
        fun looksLikeRoot(d: File) = File(d, "etc").exists() || File(d, "bin").exists() || File(d, "usr").exists()
        if (looksLikeRoot(root)) return
        val children = root.listFiles() ?: return
        val only = children.singleOrNull() ?: return
        if (!only.isDirectory || !looksLikeRoot(only)) return
        val tmp = File(root, ".flatten_tmp")
        if (!only.renameTo(tmp)) return
        tmp.listFiles()?.forEach { it.renameTo(File(root, it.name)) }
        tmp.deleteRecursively()
    }

    private fun extractTarGzIntoDistro(archive: File, distro: LinuxDistro) {
        val dest = rootfsDir(distro)
        if (dest.exists()) dest.deleteRecursively()
        dest.mkdirs()

        val cmd = "tar -xzf '${archive.absolutePath}' -C '${dest.absolutePath}' 2>&1"
        val p = ProcessBuilder("/system/bin/sh", "-c", cmd)
            .redirectErrorStream(true)
            .start()
        val output = p.inputStream.bufferedReader().readText()
        val code = p.waitFor()
        // Note: on non-root Android, tar may return non-zero solely due to /dev node mknod warnings
        if (code != 0 && !File(dest, "bin/sh").exists() && !File(dest, "etc/os-release").exists()) {
            error("Ekstraksi tar gagal (exit $code): ${output.take(400)}")
        }
    }

    private fun configureBaseSystemFiles(distro: LinuxDistro) {
        val dest = rootfsDir(distro)
        val etc = File(dest, "etc").apply { mkdirs() }
        // Di Debian/Fedora/Arch (rootfs LXC) berkas ini bisa berupa symlink; hapus dulu agar tidak
        // menulis lewat symlink yang menggantung.
        fun writeReplacing(f: File, text: String) {
            runCatching {
                if (java.nio.file.Files.isSymbolicLink(f.toPath())) f.delete()
                f.writeText(text)
            }
        }
        writeReplacing(File(etc, "resolv.conf"), "nameserver 1.1.1.1\nnameserver 8.8.8.8\n")
        writeReplacing(File(etc, "hosts"), "127.0.0.1 localhost\n::1 localhost\n")
        writeReplacing(File(etc, "hostname"), "winmobile-${distro.id}\n")
        if (distro.packageTool == "apt") {
            // PRoot tidak mendukung setgroups/ganti user untuk sandbox apt (user `_apt`);
            // tanpa ini `apt update` gagal dengan "Couldn't drop privileges".
            runCatching {
                val confDir = File(etc, "apt/apt.conf.d").apply { mkdirs() }
                File(confDir, "99winmobile-proot").writeText("APT::Sandbox::User \"root\";\n")
            }
        }
        File(dest, "root").mkdirs()
        File(dest, "tmp").mkdirs()
    }

    private suspend fun runProcess(
        command: List<String>,
        timeoutMs: Long,
        maxOutputChars: Int,
        extraEnv: Map<String, String> = emptyMap()
    ): LinuxKernelBridge.CommandResult {
        val sb = StringBuilder()
        var proc: java.lang.Process? = null
        var exitCode = -1
        var timedOut = false
        var truncated = false
        try {
            val pb = ProcessBuilder(command).redirectErrorStream(true)
            extraEnv.forEach { (k, v) -> pb.environment()[k] = v }
            proc = pb.start()
            val waited = withTimeoutOrNull(timeoutMs) {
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
            if (waited == null) {
                timedOut = true
                proc.destroyForcibly()
                exitCode = 124
            } else {
                exitCode = waited
            }
        } catch (t: Throwable) {
            return LinuxKernelBridge.CommandResult(
                cwd = "/",
                output = "Gagal menjalankan runtime Linux: ${t.localizedMessage ?: t.javaClass.simpleName}",
                exitCode = 126,
                isError = true
            )
        } finally {
            runCatching { proc?.destroy() }
        }
        val text = buildString {
            append(sb.toString().trimEnd())
            if (truncated) append("\n[...output dipotong pada ${maxOutputChars / 1000}K karakter...]")
            if (timedOut) append("\n[Proses dihentikan otomatis: melewati batas ${timeoutMs / 1000} detik]")
        }
        return LinuxKernelBridge.CommandResult(
            cwd = "/root",
            output = text,
            exitCode = exitCode,
            isError = exitCode != 0
        )
    }

    private fun findSuBinary(): String? {
        val candidates = listOf(
            "/system/bin/su",
            "/system/xbin/su",
            "/sbin/su",
            "/su/bin/su",
            "/data/local/xbin/su",
            "/data/local/bin/su"
        )
        return candidates.firstOrNull { File(it).exists() && File(it).canExecute() }
            ?: runCatching {
                val p = ProcessBuilder("/system/bin/sh", "-c", "command -v su").start()
                val out = p.inputStream.bufferedReader().readText().trim()
                p.waitFor()
                out.takeIf { it.isNotEmpty() && File(it).exists() }
            }.getOrNull()
    }

    private fun findProotBinary(): String? = findProotBinaryWithSource().first

    private fun findProotBinaryWithSource(): Pair<String?, String> {
        // 1. Best for Android 10–16 non-root: nativeLibraryDir (SELinux executable)
        if (nativeLibDir.isNotEmpty()) {
            val bundled = File(nativeLibDir, "libproot.so")
            if (bundled.exists()) return bundled.absolutePath to "Bundled (nativeLibraryDir)"
        }
        // 2. Wireless ADB / shell-pushed proot
        val tmpProot = File("/data/local/tmp/proot")
        if (tmpProot.exists() && tmpProot.canExecute()) {
            return tmpProot.absolutePath to "/data/local/tmp/proot"
        }
        // 3. Imported inside app filesDir (works on Android 9 or permissive SELinux)
        if (prootBinaryFile.exists() && prootBinaryFile.canExecute()) {
            return prootBinaryFile.absolutePath to "filesDir/bin/proot"
        }
        return null to "Belum terpasang"
    }

    private fun checkFilesDirExecBlocked(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        val probe = File(binDir, ".exec_probe.sh")
        return runCatching {
            probe.writeText("#!/system/bin/sh\necho ok\n")
            probe.setExecutable(true, false)
            val p = ProcessBuilder(probe.absolutePath).start()
            val code = p.waitFor()
            probe.delete()
            code != 0
        }.getOrDefault(true)
            .also { runCatching { probe.delete() } }
    }

    private fun isPackageInstalled(pkg: String): Boolean = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(pkg, 0)
        }
        true
    }.getOrDefault(false)

    private fun computeFolderSize(dir: File): Long {
        var total = 0L
        val stack = ArrayDeque<File>()
        stack.add(dir)
        var visited = 0
        while (stack.isNotEmpty() && visited < 4000) {
            val current = stack.removeLast()
            visited++
            val children = current.listFiles() ?: continue
            for (child in children) {
                if (child.isDirectory) stack.add(child) else total += child.length()
            }
        }
        return total
    }
}
