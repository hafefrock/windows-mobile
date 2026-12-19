package com.example.data

/** Cara mendapatkan checksum SHA-256 resmi sebuah arsip rootfs. */
internal sealed interface ChecksumSource {
    /** Berkas daftar checksum (format `sha256sum`) yang memuat entri bernama [entryName]. */
    data class SumsFile(val url: String, val entryName: String) : ChecksumSource

    /** Berkas checksum tunggal di samping arsip (mis. `<arsip>.sha256`). */
    data class Sidecar(val url: String) : ChecksumSource
}

internal data class ArchiveSource(
    val url: String,
    /** Nama berkas lokal sementara (tanpa path). */
    val filename: String,
    val checksum: ChecksumSource
)

/**
 * Fungsi murni (tanpa Android/jaringan) untuk membaca indeks & daftar checksum dari mirror rootfs.
 * Dipisah dari [LinuxRootfsManager] agar bisa diuji di JVM.
 */
internal object RootfsSources {

    const val LXC_BASE = "https://images.linuxcontainers.org"
    const val KALI_NETHUNTER_BASE = "https://kali.download/nethunter-images/current/rootfs/"

    private val HEX64 = Regex("^[0-9a-fA-F]{64}$")

    /** Mem-parse berkas format `sha256sum` menjadi peta nama-berkas -> hash (huruf kecil). */
    fun parseSha256Sums(text: String): Map<String, String> {
        val result = LinkedHashMap<String, String>()
        for (raw in text.lineSequence()) {
            val parts = raw.trim().split(Regex("\\s+"), limit = 2)
            if (parts.size < 2) continue
            val hash = parts[0]
            val name = parts[1].trim().removePrefix("*")
            if (HEX64.matches(hash) && name.isNotEmpty()) result[name] = hash.lowercase()
        }
        return result
    }

    private data class LxcRow(val distro: String, val release: String, val arch: String, val variant: String, val serial: String, val path: String)

    /**
     * Baris `meta/1.0/index-system` server image LXC berformat:
     * `distro;release;arch;variant;serial;path` (dipisah titik koma).
     */
    private fun parseLxcIndex(csv: String): List<LxcRow> = csv.lineSequence().mapNotNull { line ->
        val f = line.trim().split(';')
        if (f.size < 6) null else LxcRow(f[0], f[1], f[2], f[3], f[4], f[5])
    }.toList()

    /** Path build terbaru (`/images/.../<serial>/`) untuk kombinasi tertentu, atau null. */
    fun latestLxcBuildPath(indexCsv: String, distro: String, release: String, arch: String): String? =
        parseLxcIndex(indexCsv)
            .filter { it.distro == distro && it.release == release && it.arch == arch && it.variant == "default" }
            .maxByOrNull { it.serial }
            ?.path
            ?.let { if (it.endsWith("/")) it else "$it/" }

    /** Rilis dengan nomor tertinggi (mis. Fedora) yang punya build untuk [arch], atau null. */
    fun latestNumericRelease(indexCsv: String, distro: String, arch: String): String? =
        parseLxcIndex(indexCsv)
            .filter { it.distro == distro && it.arch == arch && it.variant == "default" }
            .mapNotNull { r -> r.release.toIntOrNull()?.let { it to r.release } }
            .maxByOrNull { it.first }
            ?.second

    /** Dari listing HTML direktori build (`20261219_05:24/`), ambil entri terbaru apa adanya (tanpa decode). */
    fun latestBuildDirFromListing(html: String): String? =
        Regex("""href="(\d{8}_\d{2}(?::|%3A)\d{2})/?"""")
            .findAll(html)
            .map { it.groupValues[1] }
            .distinct()
            .maxByOrNull { it.replace("%3A", ":") }

    /** Dari listing HTML, ambil nama direktori angka tertinggi (mis. nomor rilis Fedora). */
    fun highestNumericDirFromListing(html: String): String? =
        Regex("""href="(\d+)/"""")
            .findAll(html)
            .map { it.groupValues[1] }
            .distinct()
            .maxByOrNull { it.toInt() }

    /** Mencari nama berkas Kali NetHunter minimal untuk [arch] di dalam daftar checksum. */
    fun findKaliMinimal(sums: Map<String, String>, arch: String): String? {
        val exact = "kali-nethunter-rootfs-minimal-$arch.tar.xz"
        if (exact in sums) return exact
        val loose = Regex("""^[\w.\-]*rootfs-minimal-${Regex.escape(arch)}\.tar\.xz$""")
        return sums.keys.firstOrNull { loose.matches(it) }
    }
}
