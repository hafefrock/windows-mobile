package com.example.data

import android.annotation.SuppressLint
import android.os.Bundle
import android.util.Log
import moe.shizuku.api.BinderContainer
import rikka.shizuku.Shizuku
import rikka.shizuku.ShizukuProvider

/**
 * Phase 4: ShizukuProvider yang juga menangani `sendUserService`, seperti ShizukuManagerProvider di
 * manager Shizuku asli. `ShizukuProvider` bawaan hanya menangani `sendBinder` dan `getBinder`.
 *
 * Alurnya: proses user service (ElevatedShellService) yang dimulai server memanggil provider ini dan
 * membawa binder-nya beserta token. Binder itu diteruskan ke server lewat `Shizuku.attachUserService`
 * (server hanya mengizinkan manager, dan aplikasi ini adalah manager), lalu provider membalas dengan
 * binder server supaya proses user service mati bersama server.
 *
 * Authority dan atribut provider di manifest tidak berubah (exported=true, multiprocess=false, izin
 * INTERACT_ACROSS_USERS_FULL yang hanya dimiliki shell/server).
 *
 * Provider dibuat saat proses aplikasi dibuat, jadi `onCreate` dipakai untuk memasang penerapan otomatis
 * ([ElevatedAutoApply]) yang jalan begitu server menyala, walaupun UI tidak dibuka.
 */
class ElevatedShizukuProvider : ShizukuProvider() {

    override fun onCreate(): Boolean {
        val created = super.onCreate()
        context?.let { ElevatedAutoApply.install(it) }
        return created
    }

    @SuppressLint("RestrictedApi")
    @Suppress("DEPRECATION")
    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        if (method != METHOD_SEND_USER_SERVICE) {
            return super.call(method, arg, extras)
        }
        if (extras == null) return null
        extras.classLoader = BinderContainer::class.java.classLoader
        return try {
            val userServiceBinder = extras.getParcelable<BinderContainer>(EXTRA_BINDER)?.binder
            val serverBinder = Shizuku.getBinder()
            if (userServiceBinder == null || !userServiceBinder.pingBinder() || serverBinder == null) {
                Log.w(TAG, "sendUserService: binder user service atau binder server tidak tersedia")
                null
            } else {
                Shizuku.attachUserService(userServiceBinder, extras)
                Bundle().apply { putParcelable(EXTRA_BINDER, BinderContainer(serverBinder)) }
            }
        } catch (t: Throwable) {
            Log.e(TAG, "sendUserService gagal", t)
            null
        }
    }

    private companion object {
        const val TAG = "ElevatedShizukuProvider"
        const val METHOD_SEND_USER_SERVICE = "sendUserService"
        // Sama dengan EXTRA_BINDER privat di ShizukuProvider dan ServiceStarter.
        const val EXTRA_BINDER = "moe.shizuku.privileged.api.intent.extra.BINDER"
    }
}
