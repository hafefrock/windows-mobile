package com.example

import android.content.Context
import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.ViewConfiguration
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.WaylandNative
import com.example.data.WaylandSession
import com.example.ui.screens.LinuxInputMode
import com.example.ui.screens.TrackpadCursor
import com.example.ui.screens.TrackpadGestures
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Layar "Aplikasi Linux" (Phase 6): menampilkan aplikasi Wayland dari distro Linux. Tiap jendela
 * aplikasi (`xdg_toplevel`) menjadi satu tab yang digambar compositor native ke SurfaceView.
 *
 * Sentuhan → pointer: ketuk = klik kiri, tahan = klik kanan, geser = seret, dua jari = scroll.
 */
class LinuxGuiActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    LinuxGuiScreen(onClose = { finish() })
                }
            }
        }
    }
}

@Composable
private fun LinuxGuiScreen(onClose: () -> Unit) {
    val running by WaylandSession.running.collectAsState()
    val starting by WaylandSession.starting.collectAsState()
    val windows by WaylandSession.windows.collectAsState()
    val error by WaylandSession.error.collectAsState()
    val activeDistro by WaylandSession.distro.collectAsState()
    var selected by remember { mutableStateOf(-1) }

    LaunchedEffect(windows) {
        if (windows.none { it.id == selected }) {
            selected = windows.lastOrNull()?.id ?: -1
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .imePadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Aplikasi Linux",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f)
            )
            if (running) {
                TextButton(onClick = { LinuxInputMode.trackpad = !LinuxInputMode.trackpad }) {
                    Text(if (LinuxInputMode.trackpad) "Sentuh" else "Trackpad")
                }
                TextButton(onClick = { WaylandSession.stop() }) { Text("Hentikan server") }
            }
            TextButton(onClick = onClose) { Text("Tutup") }
        }
        HorizontalDivider()

        when {
            !WaylandNative.isAvailable -> InfoPane(
                "Tidak tersedia di APK ini."
            )

            !running -> SetupPane(starting = starting, error = error)

            else -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    windows.forEach { w ->
                        TextButton(
                            onClick = {
                                selected = w.id
                                WaylandNative.nativeFocus(w.id)
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp)
                        ) {
                            Text(
                                text = w.label,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontWeight = if (w.id == selected) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    }
                    if (selected > 0) {
                        TextButton(
                            onClick = { WaylandNative.nativeClose(selected) },
                            contentPadding = PaddingValues(horizontal = 10.dp)
                        ) { Text("Tutup tab") }
                    }
                }
                HorizontalDivider()

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    if (selected > 0) {
                        val id = selected
                        key(id) {
                            AndroidView(
                                factory = { ctx -> GuiSurfaceView(ctx, id) },
                                modifier = Modifier.fillMaxSize()
                            )
                            TrackpadCursor(id)
                        }
                    } else {
                        val distro = activeDistro
                        InfoPane(
                            "Jalankan di terminal distro:\n\n" +
                                (if (distro != null) WaylandSession.exampleCommands(distro)
                                else "${WaylandSession.GUEST_HELPER} foot")
                        )
                    }
                }

                HorizontalDivider()
                InputBar(enabled = selected > 0)
            }
        }
    }
}

@Composable
private fun SetupPane(starting: Boolean, error: String) {
    val context = LocalContext.current
    val distros = remember { WaylandSession.installedDistros(context) }
    var chosen by remember { mutableStateOf(distros.firstOrNull()) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Server mati", style = MaterialTheme.typography.titleSmall)
        if (distros.isEmpty()) {
            Text(
                "Belum ada distro. Pasang dari Linux Manager.",
                style = MaterialTheme.typography.bodyMedium
            )
        } else {
            Text("Pilih distro", style = MaterialTheme.typography.bodyMedium)
            distros.forEach { d ->
                if (d == chosen) {
                    Button(onClick = { chosen = d }, modifier = Modifier.fillMaxWidth()) { Text(d.displayName) }
                } else {
                    OutlinedButton(onClick = { chosen = d }, modifier = Modifier.fillMaxWidth()) { Text(d.displayName) }
                }
            }
            Button(
                onClick = { chosen?.let { WaylandSession.start(context, it) } },
                enabled = chosen != null && !starting,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("start_display_server_button")
            ) {
                Text(if (starting) "Memulai..." else "Mulai Server Display")
            }
            chosen?.let { d ->
                Text(
                    "Di terminal ${d.displayName}:",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    WaylandSession.exampleCommands(d),
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace
                )
            }
        }
        if (error.isNotBlank()) {
            Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun InfoPane(text: String) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

private fun tapKey(code: Int) {
    WaylandNative.nativeKey(code, true)
    WaylandNative.nativeKey(code, false)
}

/** Baris input: kolom ketik (keyboard layar) + tombol khusus + salin/tempel clipboard. */
@Composable
private fun InputBar(enabled: Boolean) {
    val context = LocalContext.current
    var typed by remember { mutableStateOf("") }
    var ctrl by remember { mutableStateOf(false) }

    fun sendText(text: String) {
        if (text.isEmpty()) return
        if (ctrl) WaylandNative.nativeKey(KeyEvent.KEYCODE_CTRL_LEFT, true)
        WaylandNative.nativeText(text)
        if (ctrl) {
            WaylandNative.nativeKey(KeyEvent.KEYCODE_CTRL_LEFT, false)
            ctrl = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 4.dp)
    ) {
        OutlinedTextField(
            value = typed,
            onValueChange = { new ->
                val old = typed
                when {
                    new.length > old.length && new.startsWith(old) -> sendText(new.substring(old.length))
                    new.length < old.length && old.startsWith(new) ->
                        repeat(old.length - new.length) { tapKey(KeyEvent.KEYCODE_DEL) }
                    else -> sendText(new)
                }
                typed = if (new.length > 40) "" else new
            },
            enabled = enabled,
            singleLine = true,
            placeholder = { Text("Ketik ke aplikasi Linux...") },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = {
                tapKey(KeyEvent.KEYCODE_ENTER)
                typed = ""
            }),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("linux_gui_input")
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val pad = PaddingValues(horizontal = 8.dp)
            TextButton(onClick = { tapKey(KeyEvent.KEYCODE_ESCAPE) }, enabled = enabled, contentPadding = pad) { Text("Esc") }
            TextButton(onClick = { tapKey(KeyEvent.KEYCODE_TAB) }, enabled = enabled, contentPadding = pad) { Text("Tab") }
            TextButton(onClick = { ctrl = !ctrl }, enabled = enabled, contentPadding = pad) {
                Text("Ctrl", fontWeight = if (ctrl) FontWeight.Bold else FontWeight.Normal)
            }
            TextButton(onClick = { tapKey(KeyEvent.KEYCODE_DEL) }, enabled = enabled, contentPadding = pad) { Text("⌫") }
            TextButton(onClick = { tapKey(KeyEvent.KEYCODE_ENTER) }, enabled = enabled, contentPadding = pad) { Text("↵") }
            TextButton(onClick = { tapKey(KeyEvent.KEYCODE_DPAD_UP) }, enabled = enabled, contentPadding = pad) { Text("↑") }
            TextButton(onClick = { tapKey(KeyEvent.KEYCODE_DPAD_DOWN) }, enabled = enabled, contentPadding = pad) { Text("↓") }
            TextButton(onClick = { tapKey(KeyEvent.KEYCODE_DPAD_LEFT) }, enabled = enabled, contentPadding = pad) { Text("←") }
            TextButton(onClick = { tapKey(KeyEvent.KEYCODE_DPAD_RIGHT) }, enabled = enabled, contentPadding = pad) { Text("→") }
            TextButton(onClick = { WaylandSession.copyToAndroid() }, enabled = enabled, contentPadding = pad) { Text("Salin") }
            TextButton(onClick = { WaylandSession.pasteFromAndroid(context) }, enabled = enabled, contentPadding = pad) { Text("Tempel") }
        }
    }
}

/**
 * SurfaceView satu jendela Wayland. Menerjemahkan sentuhan ke pointer dan tombol fisik ke keyboard,
 * dan memberi tahu compositor ukuran permukaan agar klien Linux menggambar pas satu layar penuh.
 */
private class GuiSurfaceView(
    context: Context,
    private val windowId: Int
) : SurfaceView(context), SurfaceHolder.Callback {

    private val slop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private var downX = 0f
    private var downY = 0f
    private var dragging = false
    private var longPressed = false
    private var twoFinger = false
    private var lastMidY = 0f

    private val pad = TrackpadGestures(this, windowId)

    private val longPress = Runnable {
        if (!dragging && !twoFinger) {
            longPressed = true
            WaylandNative.nativePointerButton(1, true)
            WaylandNative.nativePointerButton(1, false)
        }
    }

    init {
        holder.addCallback(this)
        isFocusable = true
        isFocusableInTouchMode = true
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        WaylandNative.nativeAttachSurface(windowId, holder.surface)
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        WaylandNative.nativeResize(windowId, width, height)
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        WaylandNative.nativeAttachSurface(windowId, null)
    }

    private fun midY(e: MotionEvent): Float = (e.getY(0) + e.getY(1)) / 2f

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (LinuxInputMode.trackpad) return pad.onTouch(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                requestFocus()
                twoFinger = false
                dragging = false
                longPressed = false
                downX = e.x
                downY = e.y
                WaylandNative.nativeFocus(windowId)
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
                            // Jari ke atas = konten ke atas = scroll turun (nilai positif).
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
}
