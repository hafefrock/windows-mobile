package com.example.data

enum class VmArch(
    val id: String,
    val label: String,
    val binaryName: String,
    val bundledLibName: String,
    val defaultMachine: String,
    val defaultCpu: String,
    val arm64Only: Boolean
) {
    AARCH64(
        id = "aarch64",
        label = "ARM64 (aarch64)",
        binaryName = "qemu-system-aarch64",
        bundledLibName = "libqemu-system-aarch64.so",
        defaultMachine = "virt",
        defaultCpu = "max",
        arm64Only = true
    ),
    X86_64(
        id = "x86_64",
        label = "x86_64 (amd64)",
        binaryName = "qemu-system-x86_64",
        bundledLibName = "libqemu-system-x86_64.so",
        defaultMachine = "q35",
        defaultCpu = "max",
        arm64Only = true
    ),
    ARM(
        id = "arm",
        label = "ARM 32-bit (armv7)",
        binaryName = "qemu-system-arm",
        bundledLibName = "libqemu-system-arm.so",
        defaultMachine = "virt",
        defaultCpu = "cortex-a15",
        arm64Only = false
    );

    companion object {
        fun fromId(id: String): VmArch = entries.firstOrNull { it.id == id } ?: AARCH64
    }
}

enum class VmAccel(val id: String, val label: String) {
    AUTO("auto", "Otomatis (KVM jika ada, selain itu TCG)"),
    KVM("kvm", "KVM (butuh /dev/kvm)"),
    TCG_MULTI("tcg", "TCG Multi-Thread (software)");

    companion object {
        fun fromId(id: String): VmAccel = entries.firstOrNull { it.id == id } ?: AUTO
    }
}

enum class VmDisplayMode(val id: String, val label: String) {
    SERIAL_NOGRAPHIC("nographic", "Konsol Serial (Terminal PTY)"),
    VNC_LOCAL("vnc", "VNC Lokal (127.0.0.1:5900)");

    companion object {
        fun fromId(id: String): VmDisplayMode = entries.firstOrNull { it.id == id } ?: SERIAL_NOGRAPHIC
    }
}

enum class DiskImageFormat(val label: String) {
    QCOW2("QCOW2"),
    RAW("RAW/IMG"),
    ISO("ISO"),
    OTHER("Lainnya")
}

data class VmDiskImage(
    val name: String,
    val path: String,
    val sizeBytes: Long,
    val format: DiskImageFormat,
    val virtualSizeBytes: Long? = null
)

data class VmPortForward(
    val hostPort: Int,
    val guestPort: Int,
    val protocol: String = "tcp"
)

data class VmProfile(
    val id: String,
    val name: String,
    val arch: VmArch = VmArch.AARCH64,
    val diskImagePath: String = "",
    val isoImagePath: String = "",
    val ramMb: Int = 1024,
    val cpuCores: Int = 2,
    val accel: VmAccel = VmAccel.AUTO,
    val displayMode: VmDisplayMode = VmDisplayMode.SERIAL_NOGRAPHIC,
    val sshHostPort: Int = 2222,
    val sshUser: String = "ubuntu",
    val extraForwards: List<VmPortForward> = emptyList(),
    val extraArgs: String = ""
)

/**
 * Folder di HP yang dibagikan ke SEMUA VM lewat 9p (-virtfs). Disimpan sekali (bukan per profil).
 * [path] kosong = tidak dibagikan. [tag] = mount_tag yang dipakai guest saat
 * `mount -t 9p <tag> <titik-mount>`.
 */
data class SharedFolderConfig(
    val path: String = "",
    val tag: String = "hostshare"
) {
    val enabled: Boolean
        get() = path.isNotBlank()
}

data class QemuBinaryInfo(
    val arch: VmArch,
    val path: String,
    val sourceLabel: String
)

data class SshBridgeConfig(
    val host: String = "127.0.0.1",
    val port: Int = 2222,
    val user: String = "droid"
)

data class TcpProbeResult(
    val host: String,
    val port: Int,
    val reachable: Boolean,
    val latencyMs: Long = 0L,
    val banner: String? = null,
    val error: String? = null
)

data class AvfEnvironmentState(
    val androidSdk: Int = 0,
    val cpuAbi: String = "arm64-v8a",
    val isArm64: Boolean = true,
    val hasVirtualizationFeature: Boolean = false,
    val isAvfTerminalInstalled: Boolean = false,
    val isVirtualizationServiceInstalled: Boolean = false,
    val hypervisorVmSupported: String? = null,
    val hypervisorProtectedVmSupported: String? = null,
    val devKvmExists: Boolean = false,
    val devKvmAccessible: Boolean = false,
    val qemuBinaries: Map<VmArch, QemuBinaryInfo> = emptyMap(),
    val qemuImgPath: String? = null,
    val totalRamMb: Int = 2048,
    val availableRamMb: Int = 1024,
    val cpuCoreCount: Int = 4,
    val filesDirExecBlocked: Boolean = false
) {
    val isAvfCapable: Boolean
        get() = isArm64 && (
            hasVirtualizationFeature ||
                isAvfTerminalInstalled ||
                isVirtualizationServiceInstalled ||
                hypervisorVmSupported == "1" ||
                hypervisorVmSupported.equals("true", ignoreCase = true)
            )

    val safeMaxVmRamMb: Int
        get() = ((totalRamMb * 0.55).toInt() / 128 * 128).coerceIn(256, 8192)
}

data class VmRuntimeState(
    val profileId: String,
    val isRunning: Boolean = false,
    val pid: Long? = null,
    val exitCode: Int? = null,
    val logTail: String = ""
)
