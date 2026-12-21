package com.example.ui

import android.app.Application
import android.content.pm.PackageManager
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ElevatedAutoApply
import com.example.data.ElevatedModeManager
import com.example.data.PhantomProcessGuard
import com.example.data.PrivilegeBridge
import com.example.service.ElevatedPairingService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import rikka.shizuku.Shizuku

data class ElevatedUiState(
    val supported: Boolean = false,
    val serverRunning: Boolean = false,
    val busy: Boolean = false,
    val pairingPort: String = "",
    val pairingCode: String = "",
    val connectPort: String = "",
    val log: String = "",
    // Terapkan izin + matikan Phantom Process Killer otomatis saat server menyala (lihat ElevatedAutoApply).
    val autoApply: Boolean = true
)

/** State dan aksi kartu "Mode Elevated" di Pusat Izin. Terpisah dari LauncherViewModel. */
class ElevatedModeViewModel(application: Application) : AndroidViewModel(application) {

    private val manager = ElevatedModeManager(application.applicationContext)
    private val privilege = PrivilegeBridge(application.applicationContext)
    private val phantom = PhantomProcessGuard(application.applicationContext)

    private val _state = MutableStateFlow(
        ElevatedUiState(
            supported = manager.isSupported,
            serverRunning = manager.isServerRunning(),
            autoApply = ElevatedAutoApply.isEnabled(application.applicationContext)
        )
    )
    val state: StateFlow<ElevatedUiState> = _state.asStateFlow()

    private val receivedListener = Shizuku.OnBinderReceivedListener {
        _state.update { it.copy(serverRunning = true) }
    }
    private val deadListener = Shizuku.OnBinderDeadListener {
        log("Server elevated berhenti (binder putus). Bila Debugging nirkabel baru dimatikan, itu penyebab yang paling mungkin. Nyalakan lagi lalu tekan \"Nyalakan server\".")
        _state.update { it.copy(serverRunning = false) }
    }

    init {
        Shizuku.addBinderReceivedListenerSticky(receivedListener)
        Shizuku.addBinderDeadListener(deadListener)
        // Hasil pairing lewat notifikasi (ElevatedPairingService) ditampilkan di log kartu.
        viewModelScope.launch {
            ElevatedPairingService.events.collect { log(it) }
        }
        // Hasil penerapan otomatis saat server menyala (ElevatedAutoApply), termasuk yang terjadi saat kartu tertutup.
        viewModelScope.launch {
            ElevatedAutoApply.report.collect { if (it.isNotEmpty()) log(it) }
        }
    }

    override fun onCleared() {
        Shizuku.removeBinderReceivedListener(receivedListener)
        Shizuku.removeBinderDeadListener(deadListener)
        super.onCleared()
    }

    // Kolom port menerima juga alamat lengkap seperti "192.168.1.5:37115": yang diambil hanya angka
    // setelah titik dua terakhir (IP tidak dipakai, aplikasi menyambung ke 127.0.0.1).
    private fun portDigits(raw: String): String =
        raw.substringAfterLast(':').filter(Char::isDigit).take(5)

    fun onPairingPortChange(value: String) =
        _state.update { it.copy(pairingPort = portDigits(value)) }

    fun onPairingCodeChange(value: String) =
        _state.update { it.copy(pairingCode = value.filter(Char::isDigit).take(6)) }

    fun onConnectPortChange(value: String) =
        _state.update { it.copy(connectPort = portDigits(value)) }

    fun onAutoApplyChange(enabled: Boolean) {
        ElevatedAutoApply.setEnabled(getApplication(), enabled)
        _state.update { it.copy(autoApply = enabled) }
        log(
            if (enabled) "Penerapan otomatis dinyalakan: izin dan Phantom Process Killer diatur sendiri saat server menyala."
            else "Penerapan otomatis dimatikan. Gunakan tombol \"Aktifkan izin\" dan \"Matikan Phantom Process Killer\" bila perlu."
        )
    }

    fun refresh() {
        _state.update { it.copy(serverRunning = manager.isServerRunning()) }
    }

    fun clearLog() {
        _state.update { it.copy(log = "") }
    }

    fun openDeveloperSettings() = privilege.openDeveloperSettings()

    /** Pairing lewat notifikasi: layanan mencari port, lalu kode diketik di kolom notifikasi. */
    fun startNotificationPairing() {
        if (!manager.isSupported) {
            log("Pairing Wireless Debugging butuh Android 11 ke atas.")
            return
        }
        runCatching { ElevatedPairingService.start(getApplication()) }
            .onSuccess {
                log("Pencarian dimulai. Buka Pengaturan \u2192 Opsi pengembang \u2192 Debugging nirkabel \u2192 Pairing perangkat dengan kode, tetap di layar itu, lalu tarik layar notifikasi dan ketik kode di notifikasi.")
            }
            .onFailure { log("Gagal memulai layanan pairing: ${it.localizedMessage ?: it.javaClass.simpleName}") }
    }

    fun onNotificationPermissionDenied() {
        log("Izin notifikasi ditolak, jadi kolom kode tidak bisa tampil. Izinkan notifikasi untuk aplikasi ini, atau isi port dan kode secara manual di bawah (butuh layar terbagi).")
    }

    fun detectPairingPort() = launchBusy {
        log("Mencari port pairing... Buka dialog \"Pairing perangkat dengan kode\" di Debugging nirkabel dan biarkan tampil.")
        val port = manager.discoverPairingPort()
        if (port != null) {
            _state.update { it.copy(pairingPort = port.toString()) }
            log("Port pairing ditemukan: $port")
        } else {
            log("Port pairing tidak ditemukan. Isi manual dari dialog (angka setelah titik dua pada Alamat IP & Port).")
        }
    }

    fun pair() {
        val s = _state.value
        val port = s.pairingPort.toIntOrNull()
        if (port == null || s.pairingCode.length != 6) {
            log("Isi port pairing dan kode 6 angka dari dialog \"Pairing perangkat dengan kode\".")
            return
        }
        launchBusy {
            log("Pairing ke ${ElevatedModeManager.LOCAL_HOST}:$port ...")
            manager.pair(port, s.pairingCode)
                .onSuccess {
                    _state.update { it.copy(pairingCode = "") }
                    log("Pairing berhasil. Sekarang nyalakan server atau aktifkan izin.")
                }
                .onFailure { log("Pairing gagal: ${manager.describe(it)}") }
        }
    }

    fun startServer() = launchBusy {
        val port = _state.value.connectPort.toIntOrNull()
        manager.startServer(port) { appendRaw(it) }
            .onSuccess { log("Server elevated aktif.") }
            .onFailure { log("Gagal menyalakan server: ${manager.describe(it)}") }
    }

    /**
     * Memberi seluruh izin sistem, lalu MEMERIKSA hasilnya: log menampilkan status menurut aplikasi
     * sendiri, menurut dumpsys package, dan mode appops tiap izin khusus. Perintah pm/appops diam bila
     * berhasil, jadi tanpa pemeriksaan ini "selesai dijalankan" tidak membuktikan apa-apa.
     * Perintah dijalankan lewat [runPrivileged]: server Shizuku bila aktif (tanpa Debugging nirkabel),
     * selain itu shell ADB.
     */
    fun grantAll() = launchBusy {
        log("Mengaktifkan izin sistem...")
        val grant = runPrivileged(privilege.grantCommandLine())
        if (grant.isFailure) {
            log("Gagal mengaktifkan izin: ${manager.describe(grant.exceptionOrNull()!!)}")
            return@launchBusy
        }
        log("Perintah izin dijalankan. Memeriksa hasilnya...")
        appendRaw(selfCheck())
        runPrivileged(privilege.verifyCommandLine())
            .onFailure { log("Pemeriksaan lewat shell gagal: ${manager.describe(it)}") }
        log("Selesai. Tekan \"Periksa Ulang Status Izin\" di bagian bawah Pusat Izin.")
    }

    /**
     * Mematikan Phantom Process Killer (Android 12+), lalu membaca balik nilainya. Berbeda dengan tombol di
     * kartu Sesi Latar Belakang (hanya bisa mengubah opsi pengembang), jalur ini juga menaikkan
     * `max_phantom_processes` di DeviceConfig. Bila server Shizuku aktif, perintah dijalankan lewat server
     * (user service, tanpa Debugging nirkabel); selain itu lewat shell Debugging nirkabel.
     */
    fun disablePhantomKiller() = launchBusy {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            log("Android di bawah 12: Phantom Process Killer belum ada, tidak perlu diubah.")
            return@launchBusy
        }
        log("Mematikan Phantom Process Killer...")
        val run = runPrivileged(phantom.shellCommandLine())
        if (run.isFailure) {
            log("Gagal: ${manager.describe(run.exceptionOrNull()!!)}")
            return@launchBusy
        }
        log("Perintah dijalankan. Nilai sekarang menurut sistem:")
        runPrivileged(phantom.shellVerifyCommandLine())
            .onFailure { log("Pemeriksaan gagal: ${manager.describe(it)}") }
        log("Berhasil bila max_phantom_processes=2147483647 dan ${PhantomProcessGuard.MONITOR_KEY}=false.")
    }

    /**
     * Menjalankan satu perintah shell dengan hak shell: lewat server Shizuku bila aktif (tanpa Debugging
     * nirkabel), dan bila itu gagal atau server mati, lewat ADB. Keluaran ditulis ke log kartu.
     */
    private suspend fun runPrivileged(command: String): Result<Unit> {
        if (manager.isServerRunning()) {
            log("Lewat server Shizuku (user service)...")
            val viaServer = manager.runViaServer(command)
            val result = viaServer.getOrNull()
            if (result != null) {
                appendRaw(if (result.output.endsWith("\n") || result.output.isEmpty()) result.output else result.output + "\n")
                if (result.exitCode != 0) log("(kode keluar ${result.exitCode})")
                return Result.success(Unit)
            }
            log("Lewat server gagal: ${manager.describe(viaServer.exceptionOrNull()!!)}. Mencoba lewat ADB...")
        } else {
            log("Server elevated tidak aktif. Mencoba lewat ADB (butuh Debugging nirkabel menyala)...")
        }
        val port = _state.value.connectPort.toIntOrNull()
        return manager.runShell(port, command) { appendRaw(it) }
    }

    private fun selfCheck(): String {
        val app = getApplication<Application>()
        fun status(permission: String) =
            if (app.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) "AKTIF" else "BELUM"
        return "Cek aplikasi: WRITE_SECURE_SETTINGS=${status("android.permission.WRITE_SECURE_SETTINGS")}, " +
            "DUMP=${status("android.permission.DUMP")}\n"
    }

    private fun launchBusy(block: suspend () -> Unit) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            try {
                block()
            } finally {
                _state.update { it.copy(busy = false, serverRunning = manager.isServerRunning()) }
            }
        }
    }

    private fun log(line: String) = appendRaw(if (line.endsWith("\n")) line else line + "\n")

    private fun appendRaw(text: String) {
        _state.update { it.copy(log = (it.log + text).takeLast(4000)) }
    }
}
