package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ElevatedModeManager
import com.example.data.PrivilegeBridge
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
    val log: String = ""
)

/** State dan aksi kartu "Mode Elevated" di Pusat Izin. Terpisah dari LauncherViewModel. */
class ElevatedModeViewModel(application: Application) : AndroidViewModel(application) {

    private val manager = ElevatedModeManager(application.applicationContext)
    private val privilege = PrivilegeBridge(application.applicationContext)

    private val _state = MutableStateFlow(
        ElevatedUiState(supported = manager.isSupported, serverRunning = manager.isServerRunning())
    )
    val state: StateFlow<ElevatedUiState> = _state.asStateFlow()

    private val receivedListener = Shizuku.OnBinderReceivedListener {
        _state.update { it.copy(serverRunning = true) }
    }
    private val deadListener = Shizuku.OnBinderDeadListener {
        _state.update { it.copy(serverRunning = false) }
    }

    init {
        Shizuku.addBinderReceivedListenerSticky(receivedListener)
        Shizuku.addBinderDeadListener(deadListener)
    }

    override fun onCleared() {
        Shizuku.removeBinderReceivedListener(receivedListener)
        Shizuku.removeBinderDeadListener(deadListener)
        super.onCleared()
    }

    fun onPairingPortChange(value: String) =
        _state.update { it.copy(pairingPort = value.filter(Char::isDigit).take(5)) }

    fun onPairingCodeChange(value: String) =
        _state.update { it.copy(pairingCode = value.filter(Char::isDigit).take(6)) }

    fun onConnectPortChange(value: String) =
        _state.update { it.copy(connectPort = value.filter(Char::isDigit).take(5)) }

    fun refresh() {
        _state.update { it.copy(serverRunning = manager.isServerRunning()) }
    }

    fun clearLog() {
        _state.update { it.copy(log = "") }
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

    fun grantAllViaAdb() = launchBusy {
        val port = _state.value.connectPort.toIntOrNull()
        manager.runShell(port, privilege.grantCommandLine()) { appendRaw(it) }
            .onSuccess { log("Perintah izin selesai dijalankan. Tekan \"Periksa Ulang Status Izin\".") }
            .onFailure { log("Gagal mengaktifkan izin: ${manager.describe(it)}") }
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
