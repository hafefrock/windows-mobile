package com.example.ui.screens

import android.content.Context
import android.graphics.SurfaceTexture
import android.text.InputType
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import android.view.TextureView
import android.view.ViewConfiguration
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import com.example.data.ActiveWindow
import com.example.data.LinuxGuiWindowInfo
import com.example.data.WaylandNative
import com.example.data.WaylandSession
import com.example.ui.theme.LocalFluentTokens
import kotlin.math.abs
import kotlin.math.hypot

private enum class LinuxWindowMode { FLOATING, MAXIMIZED, SNAP_LEFT, SNAP_RIGHT }

/** Posisi/ukuran satu jendela Linux di desktop (bertahan selama proses hidup). */
private class LinuxWindowState(step: Int) {
    var x by mutableStateOf((48 + step * 28).dp)
    var y by mutableStateOf((16 + step * 24).dp)
    var width by mutableStateOf(520.dp)
    var height by mutableStateOf(330.dp)
    var mode by mutableStateOf(LinuxWindowMode.FLOATING)
    var minimized by mutableStateOf(false)
    var z by mutableStateOf(0f)
}

private object LinuxWindowStore {
    private val states = HashMap<Int, LinuxWindowState>()
    private var topZ = 0f

    /** True bila jendela Linux terakhir disentuh (lapisannya di atas jendela Windows Mobile). */
    var layerOnTop by mutableStateOf(true)

    fun state(id: Int): LinuxWindowState = states.getOrPut(id) {
        LinuxWindowState(states.size % 6).also { it.z = ++topZ }
    }

    fun isTop(id: Int): Boolean = state(id).z == topZ

    fun raise(id: Int) {
        val s = state(id)
        if (s.z != topZ) s.z = ++topZ
        layerOnTop = true
        WaylandNative.nativeFocus(id)
    }
}

/**
 * Mode *seamless* (Phase 6 Tahap 2): tiap jendela aplikasi Linux menjadi jendela sendiri di desktop
 * landscape, bisa digeser, diubah ukurannya, di-snap, dimaksimalkan, dan diminimalkan ke taskbar
 * ([LinuxTaskbarItems]).
 */
@Composable
fun BoxScope.LinuxSeamlessWindows(
    workWidth: Dp,
    workHeight: Dp,
    focusedAndroidWindow: ActiveWindow
) {
    val running by WaylandSession.running.collectAsState()
    val windows by WaylandSession.windows.collectAsState()
    if (!running || windows.isEmpty()) return

    // Jendela Windows Mobile yang baru difokuskan naik ke atas lapisan Linux.
    LaunchedEffect(focusedAndroidWindow) {
        if (focusedAndroidWindow != ActiveWindow.NONE) LinuxWindowStore.layerOnTop = false
    }
    // Jendela Linux baru selalu muncul di atas.
    LaunchedEffect(windows.size) { LinuxWindowStore.layerOnTop = true }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(if (LinuxWindowStore.layerOnTop) 1000f else 0f)
    ) {
        windows.forEach { info ->
            key(info.id) {
                val state = LinuxWindowStore.state(info.id)
                if (!state.minimized) {
                    LinuxWindowFrame(info, state, workWidth, workHeight)
                }
            }
        }
    }
}

/**
 * Ikon jendela Linux di taskbar utama. Ketuk untuk memunculkan jendela; ketuk lagi jendela teratas
 * untuk meminimalkannya.
 */
@Composable
fun LinuxTaskbarItems(onBeforeShow: () -> Unit) {
    val running by WaylandSession.running.collectAsState()
    val windows by WaylandSession.windows.collectAsState()
    if (!running) return
    val tokens = LocalFluentTokens.current

    windows.forEach { info ->
        val state = LinuxWindowStore.state(info.id)
        Box(
            modifier = Modifier
                .padding(horizontal = 2.dp)
                .size(36.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(tokens.subtleFill)
                .clickable {
                    if (!state.minimized && LinuxWindowStore.layerOnTop && LinuxWindowStore.isTop(info.id)) {
                        state.minimized = true
                    } else {
                        onBeforeShow()
                        state.minimized = false
                        LinuxWindowStore.raise(info.id)
                    }
                }
                .testTag("taskbar_linux_${info.id}"),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = info.label.take(1).uppercase(),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = tokens.inkPrimary
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 3.dp)
                    .size(width = if (state.minimized) 6.dp else 14.dp, height = 3.dp)
                    .background(tokens.accent)
            )
        }
    }
}

@Composable
private fun LinuxWindowFrame(
    info: LinuxGuiWindowInfo,
    state: LinuxWindowState,
    workWidth: Dp,
    workHeight: Dp
) {
    val tokens = LocalFluentTokens.current
    val density = LocalDensity.current
    val half = workWidth / 2

    val w = when (state.mode) {
        LinuxWindowMode.FLOATING -> state.width.coerceAtMost(workWidth)
        LinuxWindowMode.MAXIMIZED -> workWidth
        else -> half
    }
    val h = if (state.mode == LinuxWindowMode.FLOATING) state.height.coerceAtMost(workHeight) else workHeight
    val x = when (state.mode) {
        LinuxWindowMode.FLOATING -> state.x.coerceIn(0.dp, (workWidth - w).coerceAtLeast(0.dp))
        LinuxWindowMode.SNAP_RIGHT -> half
        else -> 0.dp
    }
    val y = if (state.mode == LinuxWindowMode.FLOATING) {
        state.y.coerceIn(0.dp, (workHeight - h).coerceAtLeast(0.dp))
    } else {
        0.dp
    }
    val shape = RoundedCornerShape(if (state.mode == LinuxWindowMode.FLOATING) 10.dp else 0.dp)
    // Acuan ke view untuk tombol keyboard (bertahan lintas rekomposisi).
    val viewRef = remember { arrayOfNulls<LinuxTextureView>(1) }

    Box(
        modifier = Modifier
            .zIndex(state.z)
            .offset(x = x, y = y)
            .size(w, h)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, tokens.cardBorder, shape)
            .testTag("linux_window_${info.id}")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(34.dp)
                    .pointerInput(info.id, workWidth, workHeight) {
                        detectDragGestures(
                            onDragStart = {
                                LinuxWindowStore.raise(info.id)
                                if (state.mode != LinuxWindowMode.FLOATING) {
                                    state.mode = LinuxWindowMode.FLOATING
                                }
                            }
                        ) { change, drag ->
                            change.consume()
                            with(density) {
                                state.x = (state.x + drag.x.toDp())
                                    .coerceIn(0.dp, (workWidth - state.width).coerceAtLeast(0.dp))
                                state.y = (state.y + drag.y.toDp())
                                    .coerceIn(0.dp, (workHeight - state.height).coerceAtLeast(0.dp))
                            }
                        }
                    },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = info.label,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelLarge,
                    color = tokens.inkPrimary,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 10.dp)
                )
                TitleButton("⌨") {
                    LinuxWindowStore.raise(info.id)
                    viewRef[0]?.showKeyboard()
                }
                TitleButton(if (LinuxInputMode.trackpad) "☝" else "🖱") {
                    LinuxInputMode.trackpad = !LinuxInputMode.trackpad
                }
                TitleButton("—") { state.minimized = true }
                TitleButton("◧") {
                    state.mode = LinuxWindowMode.SNAP_LEFT
                    LinuxWindowStore.raise(info.id)
                }
                TitleButton("◨") {
                    state.mode = LinuxWindowMode.SNAP_RIGHT
                    LinuxWindowStore.raise(info.id)
                }
                TitleButton("□") {
                    state.mode = if (state.mode == LinuxWindowMode.MAXIMIZED) {
                        LinuxWindowMode.FLOATING
                    } else {
                        LinuxWindowMode.MAXIMIZED
                    }
                    LinuxWindowStore.raise(info.id)
                }
                TitleButton("✕") { WaylandNative.nativeClose(info.id) }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                AndroidView(
                    factory = { ctx -> LinuxTextureView(ctx, info.id).also { viewRef[0] = it } },
                    modifier = Modifier.fillMaxSize()
                )
                TrackpadCursor(info.id)
            }
        }

        // Pegangan ubah ukuran (sudut kanan bawah), hanya untuk jendela mengambang.
        if (state.mode == LinuxWindowMode.FLOATING) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(26.dp)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.55f))
                    .pointerInput(info.id, workWidth, workHeight) {
                        detectDragGestures(onDragStart = { LinuxWindowStore.raise(info.id) }) { change, drag ->
                            change.consume()
                            with(density) {
                                state.width = (state.width + drag.x.toDp())
                                    .coerceIn(260.dp, workWidth.coerceAtLeast(260.dp))
                                state.height = (state.height + drag.y.toDp())
                                    .coerceIn(180.dp, workHeight.coerceAtLeast(180.dp))
                            }
                        }
                    }
            )
        }
    }
}

@Composable
private fun TitleButton(symbol: String, onClick: () -> Unit) {
    val tokens = LocalFluentTokens.current
    Box(
        modifier = Modifier
            .size(34.dp)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(symbol, color = tokens.inkPrimary, style = MaterialTheme.typography.titleSmall)
    }
}

/**
 * TextureView satu jendela Wayland (dipakai, bukan SurfaceView, agar jendela yang bertumpuk tersusun
 * benar). Menerjemahkan sentuhan, keyboard fisik, dan keyboard layar ke compositor.
 */
private class LinuxTextureView(
    context: Context,
    private val windowId: Int
) : TextureView(context), TextureView.SurfaceTextureListener {

    private var surface: Surface? = null
    private var attached = false

    private val slop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private var downX = 0f
    private var downY = 0f
    private var dragging = false
    private var longPressed = false
    private var twoFinger = false
    private var lastMidY = 0f

    private val longPress = Runnable {
        if (!dragging && !twoFinger) {
            longPressed = true
            WaylandNative.nativePointerButton(1, true)
            WaylandNative.nativePointerButton(1, false)
        }
    }

    private val pad = TrackpadGestures(this, windowId)

    private val reattach = Runnable { if (hasWindowFocus()) attach() }

    init {
        surfaceTextureListener = this
        isFocusable = true
        isFocusableInTouchMode = true
    }

    private fun attach() {
        val s = surface ?: return
        if (WaylandNative.nativeAttachSurface(windowId, s)) {
            attached = true
            WaylandNative.nativeResize(windowId, width, height)
        }
    }

    private fun detach() {
        if (attached) {
            WaylandNative.nativeAttachSurface(windowId, null)
            attached = false
        }
    }

    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, w: Int, h: Int) {
        surface = Surface(texture)
        attach()
    }

    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, w: Int, h: Int) {
        WaylandNative.nativeResize(windowId, w, h)
    }

    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
        removeCallbacks(reattach)
        detach()
        surface?.release()
        surface = null
        return true
    }

    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit

    /**
     * Layar "Aplikasi Linux" memakai jendela yang sama. Lepas saat kehilangan fokus, dan pasang lagi
     * saat kembali (sekali lagi setelah jeda, karena layar itu baru melepas permukaannya belakangan).
     */
    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        removeCallbacks(reattach)
        if (hasWindowFocus) {
            attach()
            postDelayed(reattach, 800)
        } else {
            detach()
        }
    }

    fun showKeyboard() {
        requestFocus()
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.showSoftInput(this, 0)
    }

    private fun midY(e: MotionEvent): Float = (e.getY(0) + e.getY(1)) / 2f

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (LinuxInputMode.trackpad) {
            if (e.actionMasked == MotionEvent.ACTION_DOWN) LinuxWindowStore.raise(windowId)
            return pad.onTouch(e)
        }
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                requestFocus()
                twoFinger = false
                dragging = false
                longPressed = false
                downX = e.x
                downY = e.y
                LinuxWindowStore.raise(windowId)
                WaylandNative.nativePointerMotion(windowId, e.x.toDouble(), e.y.toDouble())
                postDelayed(longPress, 450)
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                removeCallbacks(longPress)
                if (dragging) {
                    WaylandNative.nativePointerButton(0, false)
                    dragging = false
                }
                twoFinger = true
                if (e.pointerCount >= 2) lastMidY = midY(e)
                // Ketuk tiga jari = klik tengah.
                if (e.pointerCount == 3) {
                    WaylandNative.nativePointerButton(2, true)
                    WaylandNative.nativePointerButton(2, false)
                }
            }

            MotionEvent.ACTION_MOVE -> {
                if (twoFinger) {
                    if (e.pointerCount >= 2) {
                        val my = midY(e)
                        val dy = my - lastMidY
                        if (abs(dy) >= 8f) {
                            WaylandNative.nativePointerAxis(0.0, (-dy / 40f).toDouble())
                            lastMidY = my
                        }
                    }
                } else {
                    if (!dragging && !longPressed && hypot(e.x - downX, e.y - downY) > slop) {
                        removeCallbacks(longPress)
                        dragging = true
                        WaylandNative.nativePointerMotion(windowId, downX.toDouble(), downY.toDouble())
                        WaylandNative.nativePointerButton(0, true)
                    }
                    if (!longPressed) {
                        WaylandNative.nativePointerMotion(windowId, e.x.toDouble(), e.y.toDouble())
                    }
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(longPress)
                if (!twoFinger && !longPressed) {
                    if (dragging) {
                        WaylandNative.nativePointerButton(0, false)
                    } else if (e.actionMasked == MotionEvent.ACTION_UP) {
                        WaylandNative.nativePointerButton(0, true)
                        WaylandNative.nativePointerButton(0, false)
                    }
                }
                dragging = false
                twoFinger = false
            }
        }
        return true
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK) return super.onKeyDown(keyCode, event)
        if (event.repeatCount > 0) return true
        return if (WaylandNative.nativeKey(keyCode, true)) true else super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK) return super.onKeyUp(keyCode, event)
        return if (WaylandNative.nativeKey(keyCode, false)) true else super.onKeyUp(keyCode, event)
    }

    override fun onCheckIsTextEditor(): Boolean = true

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection {
        outAttrs.inputType = InputType.TYPE_CLASS_TEXT or
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD or
            InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        outAttrs.imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI or
            EditorInfo.IME_FLAG_NO_FULLSCREEN or
            EditorInfo.IME_ACTION_NONE

        return object : BaseInputConnection(this, false) {
            private var composing = ""

            private fun backspace(count: Int) {
                repeat(count) {
                    WaylandNative.nativeKey(KeyEvent.KEYCODE_DEL, true)
                    WaylandNative.nativeKey(KeyEvent.KEYCODE_DEL, false)
                }
            }

            private fun replaceComposing(text: String) {
                val common = composing.commonPrefixWith(text)
                backspace(composing.length - common.length)
                WaylandNative.nativeText(text.substring(common.length))
            }

            override fun commitText(text: CharSequence, newCursorPosition: Int): Boolean {
                replaceComposing(text.toString())
                composing = ""
                return true
            }

            override fun setComposingText(text: CharSequence, newCursorPosition: Int): Boolean {
                replaceComposing(text.toString())
                composing = text.toString()
                return true
            }

            override fun finishComposingText(): Boolean {
                composing = ""
                return true
            }

            override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
                backspace(beforeLength)
                return true
            }
        }
    }
}
