package com.example

import com.example.data.DiskImageFormat
import com.example.data.SharedFolderConfig
import com.example.data.SshBridgeConfig
import com.example.data.VirtualizationManager
import com.example.data.VmAccel
import com.example.data.VmArch
import com.example.data.VmDisplayMode
import com.example.data.VmPortForward
import com.example.data.VmProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

class VirtualizationManagerTest {

    @Test
    fun qcow2HeaderParserReadsFormatAndVirtualSize() {
        val temp = File.createTempFile("test-disk", ".bin")
        try {
            val expectedBytes = 10L * 1024L * 1024L * 1024L
            val header = ByteArray(32)
            header[0] = 'Q'.code.toByte()
            header[1] = 'F'.code.toByte()
            header[2] = 'I'.code.toByte()
            header[3] = 0xfb.toByte()
            ByteBuffer.wrap(header, 24, 8).order(ByteOrder.BIG_ENDIAN).putLong(expectedBytes)
            RandomAccessFile(temp, "rw").use { it.write(header) }

            assertEquals(DiskImageFormat.QCOW2, VirtualizationManager.detectImageFormat(temp))
            assertEquals(expectedBytes, VirtualizationManager.readQcow2VirtualSize(temp))
        } finally {
            temp.delete()
        }
    }

    @Test
    fun buildQemuCommandUsesTcgMultiAndPortForwardingWhenNoKvm() {
        val profile = VmProfile(
            id = "p1",
            name = "Debian Test",
            arch = VmArch.AARCH64,
            diskImagePath = "/tmp/debian.qcow2",
            ramMb = 2048,
            cpuCores = 4,
            accel = VmAccel.AUTO,
            displayMode = VmDisplayMode.SERIAL_NOGRAPHIC,
            sshHostPort = 2222,
            extraForwards = listOf(VmPortForward(hostPort = 8080, guestPort = 80))
        )

        val cmd = VirtualizationManager.buildQemuCommand(profile, binaryPath = null, kvmAccessible = false)
        assertEquals("qemu-system-aarch64", cmd.first())
        assertTrue(cmd.contains("tcg,thread=multi"))
        assertTrue(cmd.contains("2048M"))
        assertTrue(cmd.contains("4"))
        assertTrue(cmd.any { it.contains("format=qcow2") })
        assertTrue(cmd.any { it.contains("hostfwd=tcp:127.0.0.1:2222-:22") })
        assertTrue(cmd.any { it.contains("hostfwd=tcp:127.0.0.1:8080-:80") })
        assertTrue(cmd.contains("-nographic"))
    }

    @Test
    fun buildQemuCommandUsesKvmHostCpuWhenAccessible() {
        val profile = VmProfile(
            id = "p2",
            name = "Fast VM",
            arch = VmArch.AARCH64,
            accel = VmAccel.AUTO,
            displayMode = VmDisplayMode.VNC_LOCAL
        )
        val cmd = VirtualizationManager.buildQemuCommand(profile, binaryPath = "/usr/bin/qemu", kvmAccessible = true)
        assertEquals("/usr/bin/qemu", cmd.first())
        assertTrue(cmd.contains("kvm"))
        assertTrue(cmd.contains("host"))
        assertTrue(cmd.contains("127.0.0.1:0"))
        assertFalse(cmd.contains("-nographic"))
    }

    @Test
    fun buildQemuCommandAddsVirtfsOnlyWhenSharedFolderSet() {
        val base = VmProfile(id = "p3", name = "Share VM")
        assertFalse(VirtualizationManager.buildQemuCommand(base).contains("-virtfs"))
        assertFalse(
            VirtualizationManager.buildQemuCommand(base, sharedFolder = SharedFolderConfig())
                .contains("-virtfs")
        )

        val shared = SharedFolderConfig(path = "/sdcard/My,Files", tag = "my share!")
        val cmd = VirtualizationManager.buildQemuCommand(base, sharedFolder = shared)
        val idx = cmd.indexOf("-virtfs")
        assertTrue(idx >= 0)
        assertEquals(
            "local,path=/sdcard/My,,Files,mount_tag=myshare,security_model=none,id=fs0",
            cmd[idx + 1]
        )
    }

    @Test
    fun sharedFolderIsGlobalAndAppliesToEveryProfile() {
        val shared = SharedFolderConfig(path = "/sdcard/Download", tag = "hostshare")
        val first = VmProfile(id = "a", name = "VM A")
        val second = VmProfile(id = "b", name = "VM B", arch = VmArch.ARM)

        listOf(first, second).forEach { profile ->
            val cmd = VirtualizationManager.buildQemuCommand(profile, sharedFolder = shared)
            val idx = cmd.indexOf("-virtfs")
            assertTrue(idx >= 0)
            assertEquals(
                "local,path=/sdcard/Download,mount_tag=hostshare,security_model=none,id=fs0",
                cmd[idx + 1]
            )
        }
    }

    @Test
    fun sanitizeMountTagLimitsLengthAndCharacters() {
        assertEquals("hostshare", VirtualizationManager.sanitizeMountTag("!!!"))
        assertEquals(31, VirtualizationManager.sanitizeMountTag("a".repeat(50)).length)
        assertEquals("my_share-1", VirtualizationManager.sanitizeMountTag("my_share-1"))
    }

    @Test
    fun sshAndSftpCommandsSanitizeFields() {
        val cfg = SshBridgeConfig(host = "127.0.0.1; rm -rf /", port = 2222, user = "droid$(id)")
        assertEquals("ssh -p 2222 droidid@127.0.0.1rm-rf", VirtualizationManager.buildSshCommand(cfg))
        assertEquals("sftp -P 2222 droidid@127.0.0.1rm-rf", VirtualizationManager.buildSftpCommand(cfg))
    }

    @Test
    fun sanitizeFileNameStripsTraversalAndSpecialChars() {
        assertEquals("disk.qcow2", VirtualizationManager.sanitizeFileName("../../disk.qcow2"))
        assertEquals("my_vm_1.img", VirtualizationManager.sanitizeFileName("my vm (1).img"))
    }

    @Test
    fun arm64OnlyFlagGatesAarch64AndX86_64() {
        assertTrue(VmArch.AARCH64.arm64Only)
        assertTrue(VmArch.X86_64.arm64Only)
        assertFalse(VmArch.ARM.arm64Only)
    }
}
