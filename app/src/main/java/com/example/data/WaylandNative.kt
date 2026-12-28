package com.example.data

import android.view.Surface

/**
 * Jembatan JNI ke display server Wayland (`libwinmobile_display.so`, Phase 6). Semua fungsi
 * adalah pembungkus tipis atas compositor Rust di `display-server/`; logika sesi ada di [WaylandSession].
 * Koordinat pointer dan ukuran memakai piksel fisik.
 */
object WaylandNative {
    /** False bila `libwinmobile_display.so` tidak termuat (mis. tidak ada di APK). */
    val isAvailable: Boolean = try {
        System.loadLibrary("winmobile_display")
        true
    } catch (_: UnsatisfiedLinkError) {
        false
    }

    /** @return string kosong bila berhasil, atau pesan galat. */
    @JvmStatic
    external fun nativeStart(
        runtimeDir: String,
        socketName: String,
        xkbRoot: String,
        width: Int,
        height: Int,
        scale: Int
    ): String

    @JvmStatic external fun nativeStop()

    @JvmStatic external fun nativeIsRunning(): Boolean

    /** JSON: `{"version":N,"windows":[{"id":1,"title":"..","app_id":"..","width":..,"height":..}]}` */
    @JvmStatic external fun nativeWindows(): String

    /** Pasang [surface] sebagai tujuan gambar jendela [id]; null untuk melepas. */
    @JvmStatic external fun nativeAttachSurface(id: Int, surface: Surface?): Boolean

    @JvmStatic external fun nativeResize(id: Int, width: Int, height: Int)

    @JvmStatic external fun nativePointerMotion(id: Int, x: Double, y: Double)

    /** Gerakan relatif (piksel) untuk game yang mengunci kursor. */
    @JvmStatic external fun nativePointerRelative(dx: Double, dy: Double)

    /** [button]: 0 = kiri, 1 = kanan, 2 = tengah. */
    @JvmStatic external fun nativePointerButton(button: Int, pressed: Boolean)

    @JvmStatic external fun nativePointerAxis(dx: Double, dy: Double)

    /** Kode dari `KeyEvent.getKeyCode()`. @return true bila dikenali. */
    @JvmStatic external fun nativeKey(androidKey: Int, pressed: Boolean): Boolean

    @JvmStatic external fun nativeText(text: String)

    @JvmStatic external fun nativeFocus(id: Int)

    @JvmStatic external fun nativeClose(id: Int)

    @JvmStatic external fun nativeSetClipboard(text: String)

    /** Teks clipboard terakhir dari aplikasi Linux, atau null. */
    @JvmStatic external fun nativeClipboard(): String?

    @JvmStatic external fun nativeClipboardVersion(): Long

    @JvmStatic external fun nativeLastError(): String
}
