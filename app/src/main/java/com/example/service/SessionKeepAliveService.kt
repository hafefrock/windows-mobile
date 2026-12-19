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
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

/**
 * Foreground Service untuk menjaga proses aplikasi (dan anak-anaknya: sesi PRoot/Linux) tetap hidup
 * di latar belakang. Tanpa ini Android 12+ mudah mematikan proses anak yang tidak punya UI.
 *
 * Tipe `specialUse` dipakai karena aplikasi didistribusikan lewat sideload/GitHub Releases
 * (bukan Play Store), sesuai ROADMAP bagian 6.
 *
 * Hanya boleh DIMULAI saat aplikasi sedang tampil (pembatasan start-FGS di latar belakang
 * Android 12+): panggil [start] dari aksi pengguna di UI.
 */
class SessionKeepAliveService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            running = false
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        ensureChannel()
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MANIFEST
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(), type)
        running = true
        // Tidak sticky: restart otomatis dari latar belakang dilarang Android 12+ (FGS start restriction).
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        running = false
        super.onDestroy()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "Sesi Linux di latar belakang",
                    NotificationManager.IMPORTANCE_LOW
                ).apply { description = "Menjaga sesi Linux (PRoot) tetap hidup saat aplikasi di latar belakang." }
            )
        }
    }

    private fun buildNotification(): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stop = PendingIntent.getService(
            this,
            1,
            Intent(this, SessionKeepAliveService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Sesi Linux aktif")
            .setContentText("Windows Mobile menjaga proses Linux tetap hidup di latar belakang.")
            .setContentIntent(openApp)
            .addAction(0, "Hentikan", stop)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "linux_session_keepalive"
        private const val NOTIFICATION_ID = 4201
        private const val ACTION_STOP = "com.example.service.action.STOP_KEEPALIVE"

        @Volatile
        var running: Boolean = false
            private set

        fun start(context: Context) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, SessionKeepAliveService::class.java)
            )
        }

        fun stop(context: Context) {
            // Aksi STOP dikirim sebagai start biasa agar service sempat memanggil stopForeground().
            if (!running) return
            context.startService(
                Intent(context, SessionKeepAliveService::class.java).setAction(ACTION_STOP)
            )
        }
    }
}
