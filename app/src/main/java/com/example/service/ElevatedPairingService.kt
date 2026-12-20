package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import androidx.core.app.RemoteInput
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Observer
import com.example.MainActivity
import com.example.R
import com.example.data.ElevatedModeManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import moe.shizuku.manager.adb.AdbMdns

/**
 * Pairing Wireless Debugging lewat notifikasi (cara yang sama dengan manager Shizuku asli).
 *
 * Dialog "Pairing perangkat dengan kode" di Pengaturan hilang bila pengguna pindah aplikasi, sehingga
 * kode tidak bisa diketik di aplikasi ini tanpa layar terbagi. Layanan ini mencari port pairing lewat
 * mDNS lalu menampilkan notifikasi dengan kolom ketik: pengguna tetap di dialog Pengaturan, menarik
 * layar notifikasi, dan mengetik kode di sana.
 *
 * Hanya boleh DIMULAI saat aplikasi tampil (batas start-FGS Android 12+): panggil [start] dari aksi
 * pengguna di UI. Butuh Android 11+ dan izin notifikasi (Android 13+). Belum diuji di perangkat.
 */
class ElevatedPairingService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var manager: ElevatedModeManager
    private var mdns: AdbMdns? = null
    private var timeoutJob: Job? = null

    private val nm: NotificationManager
        get() = getSystemService(NotificationManager::class.java)

    private val portObserver = Observer<Int> { port ->
        if (port > 0) nm.notify(NOTIFICATION_ID, inputNotification(port))
    }

    override fun onCreate() {
        super.onCreate()
        manager = ElevatedModeManager(applicationContext)
        ensureChannel()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                    foreground(resultNotification("Pairing Wireless Debugging butuh Android 11 ke atas."))
                    finishWith("Pairing Wireless Debugging butuh Android 11 ke atas.")
                } else {
                    foreground(searchingNotification())
                    startSearch()
                }
            }
            ACTION_REPLY -> {
                // Dimulai lewat PendingIntent.getForegroundService, jadi wajib startForeground() dulu.
                foreground(workingNotification())
                timeoutJob?.cancel()
                val code = RemoteInput.getResultsFromIntent(intent)
                    ?.getCharSequence(KEY_CODE)?.toString().orEmpty().filter(Char::isDigit)
                val port = intent.getIntExtra(EXTRA_PORT, -1)
                if (port <= 0 || code.length != 6) {
                    finishWith("Kode harus 6 angka. Tekan \"Pairing lewat notifikasi\" untuk mengulang.")
                } else {
                    pair(port, code)
                }
            }
            ACTION_STOP -> {
                stopSearch()
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                nm.cancel(NOTIFICATION_ID)
                stopSelf()
            }
            else -> stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        stopSearch()
        scope.cancel()
        super.onDestroy()
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun startSearch() {
        if (mdns != null) return
        mdns = AdbMdns(applicationContext, AdbMdns.TLS_PAIRING, portObserver).also { it.start() }
        timeoutJob = scope.launch {
            delay(SEARCH_TIMEOUT_MS)
            finishWith("Waktu pencarian habis. Tekan \"Pairing lewat notifikasi\" untuk mengulang.")
        }
    }

    private fun stopSearch() {
        runCatching { mdns?.stop() }
        mdns = null
    }

    private fun pair(port: Int, code: String) {
        scope.launch {
            manager.pair(port, code).fold(
                onSuccess = {
                    finishWith("Pairing berhasil. Buka aplikasi, lalu tekan \"Nyalakan server\" atau \"Aktifkan izin (ADB)\".")
                },
                onFailure = { finishWith("Pairing gagal: ${manager.describe(it)}") }
            )
        }
    }

    /** Menghentikan layanan dan meninggalkan satu notifikasi hasil (id terpisah dari notifikasi foreground). */
    private fun finishWith(message: String) {
        timeoutJob?.cancel()
        stopSearch()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        nm.notify(RESULT_ID, resultNotification(message))
        _events.tryEmit(message)
        stopSelf()
    }

    private fun foreground(notification: Notification) {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MANIFEST
        }
        runCatching { ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type) }
            .onFailure { nm.notify(NOTIFICATION_ID, notification) }
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "Pairing Debugging nirkabel",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Menerima kode pairing Debugging nirkabel lewat notifikasi untuk Mode Elevated."
                    setSound(null, null)
                    setShowBadge(false)
                }
            )
        }
    }

    private fun openAppIntent(): PendingIntent = PendingIntent.getActivity(
        this,
        REQ_OPEN,
        Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    private fun stopAction(): NotificationCompat.Action {
        val pi = PendingIntent.getService(
            this,
            REQ_STOP,
            Intent(this, ElevatedPairingService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Action.Builder(0, "Berhenti", pi).build()
    }

    private fun builder(title: String, text: String): NotificationCompat.Builder =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(openAppIntent())
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)

    private fun searchingNotification(): Notification =
        builder(
            "Mencari layanan pairing...",
            "Buka Pengaturan \u2192 Opsi pengembang \u2192 Debugging nirkabel \u2192 Pairing perangkat dengan kode, lalu tetap di layar itu."
        ).setOngoing(true).addAction(stopAction()).build()

    private fun inputNotification(port: Int): Notification {
        val replyIntent = Intent(this, ElevatedPairingService::class.java)
            .setAction(ACTION_REPLY)
            .putExtra(EXTRA_PORT, port)
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val replyPi = PendingIntent.getForegroundService(this, REQ_REPLY, replyIntent, flags)
        val remoteInput = RemoteInput.Builder(KEY_CODE).setLabel("Kode pairing (6 angka)").build()
        val reply = NotificationCompat.Action.Builder(0, "Masukkan kode pairing", replyPi)
            .addRemoteInput(remoteInput)
            .build()
        return builder(
            "Layanan pairing ditemukan",
            "Jangan tutup dialog di Pengaturan. Ketuk \"Masukkan kode pairing\", lalu ketik 6 angka yang tampil di dialog."
        ).setOngoing(true).addAction(reply).addAction(stopAction()).build()
    }

    private fun workingNotification(): Notification =
        builder("Sedang pairing...", "Mohon tunggu sebentar.").setOngoing(true).build()

    private fun resultNotification(message: String): Notification =
        builder("Mode Elevated", message).setAutoCancel(true).build()

    companion object {
        private const val CHANNEL_ID = "elevated_pairing"
        private const val NOTIFICATION_ID = 4202
        private const val RESULT_ID = 4203
        private const val REQ_OPEN = 10
        private const val REQ_STOP = 11
        private const val REQ_REPLY = 12
        private const val KEY_CODE = "pairing_code"
        private const val EXTRA_PORT = "pairing_port"
        private const val SEARCH_TIMEOUT_MS = 180_000L

        private const val ACTION_START = "com.example.service.action.PAIRING_START"
        private const val ACTION_REPLY = "com.example.service.action.PAIRING_REPLY"
        private const val ACTION_STOP = "com.example.service.action.PAIRING_STOP"

        private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)

        /** Pesan hasil pairing, untuk ditampilkan di log kartu Mode Elevated. */
        val events: SharedFlow<String> = _events.asSharedFlow()

        fun start(context: Context) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, ElevatedPairingService::class.java).setAction(ACTION_START)
            )
        }
    }
}
