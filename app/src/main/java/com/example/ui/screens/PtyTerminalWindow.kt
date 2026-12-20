package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.view.KeyEvent as AndroidKeyEvent
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.PtySession
import com.example.data.PtyTerminalHost
import com.example.data.WindowSnapMode
import com.example.ui.components.DesktopWindowCaptionButtons
import com.example.ui.components.LocalDesktopWindowControls
import com.example.ui.components.fluentWindowSize
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.termux.terminal.KeyHandler

private val PtyBg = Color(0xFF0C1017)
private val PtySurface = Color(0xFF141B25)
private val PtyCyan = Color(0xFF60CDFF)
private val PtyText = Color(0xFFE6EDF3)
private val PtyMuted = Color(0xFF8B98A9)
private val PtyError = Color(0xFFFF7B72)
private const val SENTINEL = "\u200B"

/**
 * Terminal interaktif sejati (Phase 2): proses `/system/bin/sh` di PTY asli + emulator Termux.
 * Mendukung warna, kursor, `vim`/`htop` (alternate screen), scrollback (geser vertikal),
 * keyboard fisik, dan baris tombol khusus (Esc/Tab/Ctrl/Alt/panah).
 *
 * Sesi dihentikan saat jendela ini keluar dari komposisi (ditutup/diminimalkan).
 */
@Composable
fun PtyTerminalWindow(
    homeDir: String,
    onOpenClassic: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val controls = LocalDesktopWindowControls.current
    var tick by remember { mutableIntStateOf(0) }
    var exitCode by remember { mutableStateOf<Int?>(null) }
    var failed by remember { mutableStateOf(false) }
    var sessionKey by remember { mutableIntStateOf(0) }
    var scrollOffset by remember { mutableIntStateOf(0) }
    var ctrl by remember { mutableStateOf(false) }
    var alt by remember { mutableStateOf(false) }
    var fontSp by remember { mutableFloatStateOf(12f) }
    var field by remember { mutableStateOf(TextFieldValue(SENTINEL, TextRange(SENTINEL.length))) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val context = LocalContext.current
    val clipboard = remember(context) {
        context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    }

    val host = remember(sessionKey) {
        PtyTerminalHost(
            command = "/system/bin/sh",
            args = emptyList(),
            env = System.getenv().toMutableMap().apply {
                put("TERM", "xterm-256color")
                put("COLORTERM", "truecolor")
                put("HOME", homeDir)
                put("LANG", "C.UTF-8")
            },
            cwd = homeDir,
            onRedraw = { tick++ },
            onFinished = { exitCode = it }
        )
    }
    DisposableEffect(host) { onDispose { host.close() } }

    fun keyMod(): Int =
        (if (ctrl) KeyHandler.KEYMOD_CTRL else 0) or (if (alt) KeyHandler.KEYMOD_ALT else 0)

    fun sendText(t: String) {
        scrollOffset = 0
        host.sendText(t, ctrl, alt)
        ctrl = false
        alt = false
    }

    fun sendKey(code: Int) {
        scrollOffset = 0
        host.sendKey(code, keyMod())
        ctrl = false
        alt = false
    }

    // Salin seluruh isi terminal (riwayat + layar) ke clipboard Android.
    fun copyAll() {
        val text = host.withEmulator { it.screen.transcriptText }.orEmpty()
        if (text.isBlank()) return
        clipboard.setPrimaryClip(ClipData.newPlainText("terminal", text))
        Toast.makeText(context, "Isi terminal disalin", Toast.LENGTH_SHORT).show()
    }

    // Tempel teks clipboard ke proses (bracketed-paste ditangani emulator bila diminta aplikasi).
    fun pasteFromClipboard() {
        val text = clipboard.primaryClip
            ?.takeIf { it.itemCount > 0 }
            ?.getItemAt(0)
            ?.coerceToText(context)
            ?.toString()
            .orEmpty()
        if (text.isEmpty()) return
        scrollOffset = 0
        host.paste(text)
    }

    val termRadius = when {
        controls.isDesktopMode && controls.snapMode == WindowSnapMode.MAXIMIZED -> 0.dp
        controls.isDesktopMode -> 12.dp
        else -> 20.dp
    }

    Surface(
        modifier = modifier
            .fluentWindowSize(
                portraitMaxWidth = 620.dp,
                portraitMaxHeight = 640.dp,
                portraitMinHeight = 260.dp
            )
            .clickable(
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                indication = null,
                onClick = { if (controls.isDesktopMode) controls.onFocus() }
            )
            .testTag("pty_terminal_window"),
        shape = RoundedCornerShape(termRadius),
        color = PtyBg.copy(alpha = 0.97f),
        border = BorderStroke(1.dp, Color(0x3860CDFF)),
        shadowElevation = if (controls.isDesktopMode && controls.snapMode == WindowSnapMode.MAXIMIZED) 0.dp else 24.dp
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Title bar (bisa digeser di mode desktop landscape)
            val headerMod = if (controls.isDesktopMode) {
                Modifier
                    .fillMaxWidth()
                    .background(PtySurface)
                    .pointerInput(controls.isDesktopMode) {
                        detectTapGestures(
                            onTap = { controls.onFocus() },
                            onDoubleTap = { controls.onToggleMaximize() }
                        )
                    }
                    .pointerInput(controls.isDesktopMode) {
                        detectDragGestures(
                            onDragStart = { controls.onFocus() },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                controls.onDragDelta(dragAmount)
                            }
                        )
                    }
                    .padding(start = 14.dp, end = 2.dp, top = 2.dp, bottom = 2.dp)
            } else {
                Modifier
                    .fillMaxWidth()
                    .background(PtySurface)
                    .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp)
            }
            Row(
                modifier = headerMod,
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .background(Color(0xFF1F2A3A)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Terminal, contentDescription = null, tint = PtyCyan, modifier = Modifier.size(16.dp))
                    }
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "Terminal PTY \u2022 /system/bin/sh",
                            style = MaterialTheme.typography.titleSmall.copy(color = PtyText),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = host.title.ifEmpty { "xterm-256color \u2022 ${host.cols}x${host.rows}" },
                            style = TextStyle(fontFamily = JetBrainsMonoFontFamily, fontSize = 10.sp, color = PtyMuted),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    KeyChip("A-") { fontSp = (fontSp - 1f).coerceAtLeast(8f) }
                    KeyChip("A+") { fontSp = (fontSp + 1f).coerceAtMost(22f) }
                    KeyChip("Klasik") { onOpenClassic() }
                    DesktopWindowCaptionButtons(
                        onClose = onClose,
                        tint = PtyText,
                        closeTestTag = "close_pty_terminal_button"
                    )
                }
            }

            // Layar terminal
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .heightIn(min = 140.dp)
            ) {
                TerminalCanvas(
                    host = host,
                    tick = tick,
                    scrollOffset = scrollOffset,
                    fontSizeSp = fontSp,
                    defaultBackground = PtyBg,
                    onGrid = { c, r ->
                        if (!host.started) {
                            failed = !host.start(c, r)
                        } else {
                            host.resize(c, r)
                        }
                    },
                    onTap = {
                        focus.requestFocus()
                        keyboard?.show()
                    },
                    onScrollRows = { delta ->
                        val inAlt = host.withEmulator { it.isAlternateBufferActive } == true
                        if (!inAlt) {
                            val max = host.withEmulator { it.screen.activeTranscriptRows } ?: 0
                            scrollOffset = (scrollOffset + delta).coerceIn(0, max)
                        }
                    }
                )
                val code = exitCode
                if (failed || code != null) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(10.dp),
                        shape = RoundedCornerShape(10.dp),
                        color = PtySurface,
                        border = BorderStroke(1.dp, if (failed) PtyError else PtyMuted)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = if (failed) {
                                    "PTY native tidak tersedia di perangkat ini"
                                } else {
                                    "Proses selesai (kode $code)"
                                },
                                style = TextStyle(fontSize = 12.sp, color = if (failed) PtyError else PtyText)
                            )
                            KeyChip("Mulai ulang") {
                                exitCode = null
                                failed = false
                                scrollOffset = 0
                                sessionKey++
                            }
                        }
                    }
                }
            }

            // Baris tombol khusus (tidak ada di keyboard layar)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(PtySurface)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                KeyChip("Esc") { sendKey(AndroidKeyEvent.KEYCODE_ESCAPE) }
                KeyChip("Tab") { sendKey(AndroidKeyEvent.KEYCODE_TAB) }
                KeyChip("Ctrl", active = ctrl) { ctrl = !ctrl }
                KeyChip("Alt", active = alt) { alt = !alt }
                KeyChip("\u2190") { sendKey(AndroidKeyEvent.KEYCODE_DPAD_LEFT) }
                KeyChip("\u2191") { sendKey(AndroidKeyEvent.KEYCODE_DPAD_UP) }
                KeyChip("\u2193") { sendKey(AndroidKeyEvent.KEYCODE_DPAD_DOWN) }
                KeyChip("\u2192") { sendKey(AndroidKeyEvent.KEYCODE_DPAD_RIGHT) }
                KeyChip("Home") { sendKey(AndroidKeyEvent.KEYCODE_MOVE_HOME) }
                KeyChip("End") { sendKey(AndroidKeyEvent.KEYCODE_MOVE_END) }
                KeyChip("PgUp") { sendKey(AndroidKeyEvent.KEYCODE_PAGE_UP) }
                KeyChip("PgDn") { sendKey(AndroidKeyEvent.KEYCODE_PAGE_DOWN) }
                KeyChip("^C") { scrollOffset = 0; host.sendText("\u0003") }
                KeyChip("^D") { scrollOffset = 0; host.sendText("\u0004") }
                KeyChip("Salin") { copyAll() }
                KeyChip("Tempel") { pasteFromClipboard() }
            }

            // Penangkap input IME / keyboard fisik (tak terlihat). Karakter sentinel dipertahankan
            // agar Backspace pada keyboard layar tetap terdeteksi saat kolom kosong.
            BasicTextField(
                value = field,
                onValueChange = { nv ->
                    val t = nv.text
                    when {
                        t.isEmpty() -> sendKey(AndroidKeyEvent.KEYCODE_DEL)
                        else -> {
                            val typed = t.removePrefix(SENTINEL).replace('\n', '\r')
                            if (typed.isNotEmpty()) sendText(typed)
                        }
                    }
                    field = TextFieldValue(SENTINEL, TextRange(SENTINEL.length))
                },
                modifier = Modifier
                    .size(1.dp)
                    .focusRequester(focus)
                    .onPreviewKeyEvent { ev ->
                        if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        if (ev.isCtrlPressed && ev.isShiftPressed && (ev.key == Key.C || ev.key == Key.V)) {
                            if (ev.key == Key.V) pasteFromClipboard() else copyAll()
                            return@onPreviewKeyEvent true
                        }
                        val native = ev.key.nativeKeyCode
                        var mod = keyMod()
                        if (ev.isCtrlPressed) mod = mod or KeyHandler.KEYMOD_CTRL
                        if (ev.isAltPressed) mod = mod or KeyHandler.KEYMOD_ALT
                        if (ev.isShiftPressed) mod = mod or KeyHandler.KEYMOD_SHIFT
                        val handled = host.sendKey(native, mod)
                        if (handled) {
                            scrollOffset = 0
                            ctrl = false
                            alt = false
                            true
                        } else if ((ev.isCtrlPressed || ev.isAltPressed) && ev.utf16CodePoint != 0) {
                            sendText(String(Character.toChars(ev.utf16CodePoint)))
                            true
                        } else {
                            false
                        }
                    },
                keyboardOptions = KeyboardOptions(autoCorrect = false, imeAction = ImeAction.None, keyboardType = KeyboardType.Text),
                cursorBrush = SolidColor(Color.Transparent),
                textStyle = TextStyle(color = Color.Transparent)
            )
        }
    }
}

@Composable
private fun KeyChip(label: String, active: Boolean = false, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(7.dp))
            .background(if (active) PtyCyan.copy(alpha = 0.28f) else Color(0xFF1F2A3A))
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = TextStyle(
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 11.sp,
                color = if (active) PtyCyan else PtyText
            ),
            maxLines = 1
        )
    }
}
