package com.example.data

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/**
 * Operasi filesystem yang tidak ada di `java.io` (symlink dan chmod).
 * Di Android memakai [AndroidRootfsFsOps] (berkas RootfsAndroidFsOps.kt); di unit test JVM dapat diganti implementasi `java.nio`.
 */
internal interface RootfsFsOps {
    fun symlink(target: String, link: File)
    fun chmod(file: File, mode: Int)
}

/** Pembungkus yang menghitung byte terbaca, dipakai untuk progres ekstraksi (byte terkompresi). */
internal class CountingInputStream(input: InputStream) : FilterInputStream(input) {
    @Volatile
    var count: Long = 0L
        private set

    override fun read(): Int {
        val b = super.read()
        if (b >= 0) count++
        return b
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        val n = super.read(b, off, len)
        if (n > 0) count += n
        return n
    }
}

internal data class TarExtractResult(
    val files: Int,
    val directories: Int,
    val symlinks: Int,
    val hardlinks: Int,
    val skipped: Int
)

/**
 * Pengekstrak tar minimal (ustar + GNU long name/link + pax) untuk rootfs Linux.
 *
 * Dibuat sendiri karena `tar` bawaan Android (toybox) tidak bisa membuka `.tar.xz`, sedangkan
 * image rootfs LXC (Debian, Kali, Arch, Fedora) dikirim sebagai `.tar.xz`. Aliran yang diberikan
 * harus sudah berupa tar mentah (dekompresi dilakukan pemanggil).
 *
 * Keamanan:
 * - Entri dengan komponen `..` ditolak (arsip dianggap rusak/berbahaya).
 * - Sebelum membuat/menulis apa pun, direktori induk dipastikan tetap di dalam [destRoot] setelah
 *   semua symlink diselesaikan, sehingga symlink absolut milik guest (mis. `/usr/lib`) tidak bisa
 *   dipakai untuk menulis ke filesystem host.
 * - Bit setuid/setgid/sticky dibuang; pemilik selalu mendapat izin baca-tulis supaya berkas tetap
 *   bisa dihapus/diperbarui oleh aplikasi.
 *
 * Tidak didukung (dilewati dan dihitung di `skipped`): device node, FIFO, dan hardlink yang
 * sumbernya tidak ditemukan. Hardlink diwujudkan sebagai salinan berkas.
 */
internal object RootfsTarExtractor {

    private const val BLOCK = 512
    private const val MAX_META_BYTES = 1L shl 20
    private const val MODE_MASK = 0x1FF       // 0777
    private const val OWNER_RW = 0x180        // 0600
    private const val OWNER_RWX = 0x1C0       // 0700

    fun extract(
        input: InputStream,
        destRoot: File,
        stripComponents: Int = 0,
        fs: RootfsFsOps,
        checkCancelled: () -> Unit = {},
        onEntry: (entries: Int) -> Unit = {}
    ): TarExtractResult {
        destRoot.mkdirs()
        val root = destRoot.canonicalFile
        val rootPrefix = root.path + File.separator

        var files = 0
        var dirs = 0
        var symlinks = 0
        var hardlinks = 0
        var skipped = 0
        var entries = 0

        val header = ByteArray(BLOCK)
        var longName: String? = null
        var longLink: String? = null
        var paxPath: String? = null
        var paxLink: String? = null
        var paxSize = -1L

        while (true) {
            checkCancelled()
            if (!readBlock(input, header)) break // EOF bersih tanpa blok penutup
            if (isZeroBlock(header)) break

            verifyChecksum(header)
            var size = parseNumeric(header, 124, 12)
            val type = (header[156].toInt() and 0xFF).toChar()
            var name = cString(header, 0, 100)
            var link = cString(header, 157, 100)
            val mode = parseNumeric(header, 100, 8).toInt()
            if (cString(header, 257, 6).startsWith("ustar")) {
                val prefix = cString(header, 345, 155)
                if (prefix.isNotEmpty()) name = "$prefix/$name"
            }

            when (type) {
                'L' -> {
                    longName = readTextEntry(input, size)
                    continue
                }
                'K' -> {
                    longLink = readTextEntry(input, size)
                    continue
                }
                'x' -> {
                    val pax = parsePax(readBytesEntry(input, size))
                    pax["path"]?.let { paxPath = it }
                    pax["linkpath"]?.let { paxLink = it }
                    pax["size"]?.toLongOrNull()?.let { paxSize = it }
                    continue
                }
                'g' -> {
                    skipEntryData(input, size)
                    continue
                }
            }

            longName?.let { name = it }
            paxPath?.let { name = it }
            longLink?.let { link = it }
            paxLink?.let { link = it }
            if (paxSize >= 0) size = paxSize
            longName = null; longLink = null; paxPath = null; paxLink = null; paxSize = -1L

            entries++
            onEntry(entries)

            val rel = normalize(name, stripComponents)
            if (rel == null) {
                skipEntryData(input, size)
                continue
            }
            val target = File(root, rel)

            when (type) {
                '5' -> {
                    ensureParentInside(root, rootPrefix, target)
                    if (!target.isDirectory) {
                        clear(target)
                        if (!target.mkdirs() && !target.isDirectory) {
                            throw IOException("Gagal membuat direktori: $rel")
                        }
                    }
                    if (!isSymlink(target)) safeChmod(fs, target, (mode and MODE_MASK) or OWNER_RWX)
                    dirs++
                    skipEntryData(input, size)
                }
                '0', '\u0000', '7' -> {
                    ensureParentInside(root, rootPrefix, target)
                    clear(target)
                    FileOutputStream(target).use { out ->
                        copyExactly(input, out, size, checkCancelled)
                    }
                    skipPadding(input, size)
                    safeChmod(fs, target, (mode and MODE_MASK) or OWNER_RW)
                    files++
                }
                '2' -> {
                    ensureParentInside(root, rootPrefix, target)
                    if (link.isEmpty()) {
                        skipped++
                    } else {
                        clear(target)
                        fs.symlink(link, target)
                        symlinks++
                    }
                    skipEntryData(input, size)
                }
                '1' -> {
                    ensureParentInside(root, rootPrefix, target)
                    val srcRel = normalize(link, stripComponents)
                    val src = srcRel?.let { File(root, it) }
                    if (src != null && src.isFile && isInside(root, rootPrefix, src)) {
                        clear(target)
                        copyFile(src, target)
                        safeChmod(fs, target, (mode and MODE_MASK) or OWNER_RW)
                        hardlinks++
                    } else {
                        skipped++
                    }
                    skipEntryData(input, size)
                }
                else -> {
                    // Device node, FIFO, dan tipe tak dikenal: tidak bisa dibuat tanpa root.
                    skipped++
                    skipEntryData(input, size)
                }
            }
        }
        return TarExtractResult(files, dirs, symlinks, hardlinks, skipped)
    }

    // ---------------------------------------------------------------------------------------
    // Path & keamanan
    // ---------------------------------------------------------------------------------------

    /** Mengembalikan path relatif yang sudah dinormalkan, atau null bila entri harus dilewati. */
    internal fun normalize(raw: String, strip: Int): String? {
        var parts = raw.split('/').filter { it.isNotEmpty() && it != "." }
        if (parts.any { it == ".." }) throw IOException("Entri arsip tidak aman: $raw")
        if (strip > 0) {
            if (parts.size <= strip) return null
            parts = parts.drop(strip)
        }
        if (parts.isEmpty()) return null
        return parts.joinToString("/")
    }

    private fun isInside(root: File, rootPrefix: String, file: File): Boolean {
        val canonical = file.canonicalPath
        return canonical == root.path || canonical.startsWith(rootPrefix)
    }

    /** Memastikan induk target (setelah semua symlink diselesaikan) tetap di dalam root, lalu membuatnya. */
    private fun ensureParentInside(root: File, rootPrefix: String, target: File) {
        val parent = target.parentFile ?: throw IOException("Path tanpa induk: ${target.path}")
        if (!isInside(root, rootPrefix, parent)) {
            throw IOException("Entri arsip keluar dari rootfs lewat symlink: ${target.path}")
        }
        if (!parent.isDirectory && !parent.mkdirs() && !parent.isDirectory) {
            throw IOException("Gagal membuat direktori induk: ${parent.path}")
        }
    }

    /** True bila [f] sendiri adalah symlink (tidak mengikuti link). */
    private fun isSymlink(f: File): Boolean {
        val parent = f.absoluteFile.parentFile ?: return false
        val real = File(parent.canonicalFile, f.name)
        return real.canonicalPath != real.absolutePath
    }

    /** Menghapus berkas/symlink/direktori yang menghalangi (symlink dihapus tanpa diikuti). */
    private fun clear(target: File) {
        if (isSymlink(target)) {
            target.delete()
        } else if (target.isDirectory) {
            target.deleteRecursively()
        } else if (target.exists()) {
            target.delete()
        }
    }

    private fun safeChmod(fs: RootfsFsOps, file: File, mode: Int) {
        runCatching { fs.chmod(file, mode) }
    }

    // ---------------------------------------------------------------------------------------
    // Pembacaan header & data
    // ---------------------------------------------------------------------------------------

    /** Membaca tepat satu blok. False bila EOF di awal blok; melempar bila arsip terpotong di tengah blok. */
    private fun readBlock(input: InputStream, buf: ByteArray): Boolean {
        var off = 0
        while (off < buf.size) {
            val n = input.read(buf, off, buf.size - off)
            if (n < 0) {
                if (off == 0) return false
                throw IOException("Arsip tar terpotong (blok tidak lengkap)")
            }
            off += n
        }
        return true
    }

    private fun isZeroBlock(b: ByteArray): Boolean = b.all { it.toInt() == 0 }

    private fun verifyChecksum(h: ByteArray) {
        val stored = parseNumeric(h, 148, 8)
        var unsigned = 0L
        var signed = 0L
        for (i in h.indices) {
            val v = if (i in 148..155) ' '.code else (h[i].toInt() and 0xFF)
            val sv = if (i in 148..155) ' '.code else h[i].toInt()
            unsigned += v
            signed += sv
        }
        if (stored != unsigned && stored != signed) {
            throw IOException("Checksum header tar tidak cocok (arsip rusak?)")
        }
    }

    private fun cString(buf: ByteArray, off: Int, len: Int): String {
        var end = off
        val limit = off + len
        while (end < limit && buf[end].toInt() != 0) end++
        return String(buf, off, end - off, Charsets.UTF_8)
    }

    private fun parseNumeric(buf: ByteArray, off: Int, len: Int): Long {
        if (buf[off].toInt() and 0x80 != 0) { // GNU base-256
            var v = (buf[off].toLong() and 0x7F)
            for (i in 1 until len) v = (v shl 8) or (buf[off + i].toLong() and 0xFF)
            return v
        }
        var v = 0L
        var started = false
        for (i in off until off + len) {
            val c = buf[i].toInt() and 0xFF
            if (c == 0 || c == ' '.code) {
                if (started) break else continue
            }
            if (c < '0'.code || c > '7'.code) throw IOException("Header tar rusak (angka tidak valid)")
            v = v * 8 + (c - '0'.code)
            started = true
        }
        return v
    }

    private fun readBytesEntry(input: InputStream, size: Long): ByteArray {
        if (size < 0 || size > MAX_META_BYTES) throw IOException("Metadata tar terlalu besar: $size")
        val data = ByteArray(size.toInt())
        var off = 0
        while (off < data.size) {
            val n = input.read(data, off, data.size - off)
            if (n < 0) throw IOException("Arsip tar terpotong (metadata)")
            off += n
        }
        skipPadding(input, size)
        return data
    }

    private fun readTextEntry(input: InputStream, size: Long): String {
        val bytes = readBytesEntry(input, size)
        var end = 0
        while (end < bytes.size && bytes[end].toInt() != 0) end++
        return String(bytes, 0, end, Charsets.UTF_8)
    }

    /** Parser record pax: `<panjang> <kunci>=<nilai>\n`. */
    private fun parsePax(data: ByteArray): Map<String, String> {
        val result = HashMap<String, String>()
        var pos = 0
        while (pos < data.size) {
            var sp = pos
            while (sp < data.size && data[sp] != ' '.code.toByte()) sp++
            if (sp >= data.size) break
            val len = String(data, pos, sp - pos, Charsets.UTF_8).toIntOrNull() ?: break
            if (len <= 0 || pos + len > data.size) break
            val recStart = sp + 1
            val recEnd = pos + len - 1 // buang '\n' penutup
            if (recEnd > recStart) {
                val rec = String(data, recStart, recEnd - recStart, Charsets.UTF_8)
                val eq = rec.indexOf('=')
                if (eq > 0) result[rec.substring(0, eq)] = rec.substring(eq + 1)
            }
            pos += len
        }
        return result
    }

    private fun skipEntryData(input: InputStream, size: Long) {
        skipFully(input, size)
        skipPadding(input, size)
    }

    private fun skipPadding(input: InputStream, size: Long) {
        val rem = (size % BLOCK).toInt()
        if (rem != 0) skipFully(input, (BLOCK - rem).toLong())
    }

    private fun skipFully(input: InputStream, count: Long) {
        var left = count
        val buf = ByteArray(8192)
        while (left > 0) {
            val n = input.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
            if (n < 0) throw IOException("Arsip tar terpotong (data berkas)")
            left -= n
        }
    }

    private fun copyExactly(input: InputStream, out: OutputStream, size: Long, checkCancelled: () -> Unit) {
        var left = size
        val buf = ByteArray(64 * 1024)
        while (left > 0) {
            checkCancelled()
            val n = input.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
            if (n < 0) throw IOException("Arsip tar terpotong (isi berkas)")
            out.write(buf, 0, n)
            left -= n
        }
    }

    private fun copyFile(src: File, dst: File) {
        FileInputStream(src).use { input ->
            FileOutputStream(dst).use { output -> input.copyTo(output) }
        }
    }
}
