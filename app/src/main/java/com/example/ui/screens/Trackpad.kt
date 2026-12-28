package com.example.ui.screens

import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.sp
import com.example.data.WaylandNative
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/** Mode input jendela Linux: sentuh langsung (bawaan) atau trackpad dengan kursor. */
object LinuxInputMode {
    var trackpad by mutableStateOf(false)

    /** Posisi kursor tiap jendela dalam piksel view. */
    val cursors = mutableStateMapOf<Int, Offset>()
}

/** Kursor mode trackpad; letakkan di Box yang sudut kiri atasnya sama dengan view jendela. */
@Composable
fun TrackpadCursor(windowId: Int) {
    if (!LinuxInputMode.trackpad) return
    val pos = LinuxInputMode.cursors[windowId] ?: return
    Text(
        text = "\u2196",
        color = Color.White,
        style = TextStyle(fontSize = 20.sp, shadow = Shadow(Color.Black, Offset(2f, 2f), 3f)),
        modifier = Modifier.offset { IntOffset(pos.x.roundToInt() - 4, pos.y.roundToInt() - 6) }
    )
}

/**
 * Gestur trackpad: geser satu jari = gerakkan kursor, ketuk = klik kiri, ketuk dua jari = klik kanan,
 * ketuk tiga jari = klik tengah, geser dua jari = scroll, ketuk lalu tahan-geser = seret.
 */
class TrackpadGestures(private val view: View, private val windowId: Int) {
    private val slop = ViewConfiguration.get(view.context).scaledTouchSlop.toFloat()
    private var lastX = 0f
    private var lastY = 0f
    private var travelled = 0f
    private var fingers = 0
    private var downAt = 0L
    private var lastTapAt = 0L
    private var dragging = false

    private fun position(): Offset =
        LinuxInputMode.cursors[windowId] ?: Offset(view.width / 2f, view.height / 2f)

    private fun moveBy(dx: Float, dy: Float) {
        val p = position()
        val next = Offset(
            (p.x + dx).coerceIn(0f, (view.width - 1).coerceAtLeast(0).toFloat()),
            (p.y + dy).coerceIn(0f, (view.height - 1).coerceAtLeast(0).toFloat())
        )
        LinuxInputMode.cursors[windowId] = next
        WaylandNative.nativePointerMotion(windowId, next.x.toDouble(), next.y.toDouble())
    }

    private fun click(button: Int) {
        WaylandNative.nativePointerButton(button, true)
        WaylandNative.nativePointerButton(button, false)
    }

    private fun centerX(e: MotionEvent) = (0 until e.pointerCount).map { e.getX(it) }.average().toFloat()

    private fun centerY(e: MotionEvent) = (0 until e.pointerCount).map { e.getY(it) }.average().toFloat()

    fun onTouch(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                view.parent?.requestDisallowInterceptTouchEvent(true)
                view.requestFocus()
                WaylandNative.nativeFocus(windowId)
                downAt = SystemClock.uptimeMillis()
                travelled = 0f
                fingers = 1
                lastX = e.x
                lastY = e.y
                moveBy(0f, 0f)
                // Ketuk lalu segera sentuh lagi = mulai menyeret.
                if (downAt - lastTapAt < 250) {
                    dragging = true
                    WaylandNative.nativePointerButton(0, true)
                }
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                fingers = maxOf(fingers, e.pointerCount)
                lastX = centerX(e)
                lastY = centerY(e)
            }

            MotionEvent.ACTION_MOVE -> {
                val x = centerX(e)
                val y = centerY(e)
                val dx = x - lastX
                val dy = y - lastY
                if (e.pointerCount >= 2) {
                    if (abs(dy) >= 8f) {
                        travelled += abs(dy)
                        WaylandNative.nativePointerAxis(0.0, (-dy / 40f).toDouble())
                        lastX = x
                        lastY = y
                    }
                } else if (fingers == 1) {
                    travelled += hypot(dx, dy)
                    moveBy(dx * 1.4f, dy * 1.4f)
                    WaylandNative.nativePointerRelative((dx * 1.4f).toDouble(), (dy * 1.4f).toDouble())
                    lastX = x
                    lastY = y
                }
            }

            // Satu jari terangkat: acuan posisi berubah, hindari lompatan.
            MotionEvent.ACTION_POINTER_UP -> {
                val skip = e.actionIndex
                val rest = (0 until e.pointerCount).filter { it != skip }
                lastX = rest.map { e.getX(it) }.average().toFloat()
                lastY = rest.map { e.getY(it) }.average().toFloat()
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val now = SystemClock.uptimeMillis()
                val tap = e.actionMasked == MotionEvent.ACTION_UP && travelled <= slop && now - downAt < 300
                if (dragging) {
                    WaylandNative.nativePointerButton(0, false)
                    dragging = false
                } else if (tap) {
                    when (fingers) {
                        1 -> {
                            click(0)
                            lastTapAt = now
                        }
                        2 -> click(1)
                        else -> click(2)
                    }
                }
            }
        }
        return true
    }
}
