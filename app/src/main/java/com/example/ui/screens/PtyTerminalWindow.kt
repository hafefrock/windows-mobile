package com.example.ui.screens

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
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
private const val MAX_TABS = 8
private val UrlRegex = Regex("""https?://[^\s<>"'`)\]]+""")

/**
 * Satu tab terminal: proses PTY + status tampilannya (scrollback, seleksi, kode keluar).
 * Tab yang tidak aktif tetap berjalan; hanya tab aktif yang digambar.
 */
private class TerminalTab(val id: Int, private val homeDir: String) {
    var tick by mutableIntStateOf(0)
    var exitCode by mutableStateOf<Int?>(null)
    var failed by mutableStateOf(false)
    var scrollOffset by mutableIntStateOf(0)
    var selection by mutableStateOf<TerminalSelection?>(null)
    var host by mutableStateOf(newHost())
        private set

    private fun newHost() = PtyTerminalHost(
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

    /** Hentikan proses lama dan mulai sesi baru di tab yang sama. */
    fun restart() {
        host.close()
        exitCode = null
        failed = false
        scrollOffset = 0
        selection = null
        host = newHost()
    }

    fun close() {
        host.close()
    }
}

/** Mencari URL http(s) di baris [ext] (koordinat eksternal emulator) yang mencakup kolom [col]. */
private fun urlAt(host: PtyTerminalHost, ext: Int, col: Int): String? {
    val line = host.withEmulator { it.screen.getSelectedText(0, ext, host.cols - 1, ext) }
        ?: return null
    val match = UrlRegex.findAll(line).firstOrNull { col in it.range } ?: return null
    return match.value.trimEnd('.', ',', ';', ':', '!', '?')
}

/**
 * Terminal interaktif sejati (Phase 2): proses `/system/bin/sh` di PTY asli + emulator Termux.
 * Mendukung warna, kursor, `vim`/`htop` (alternate screen), scrollback (geser vertikal atau scroll
 * wheel mouse), keyboard fisik, baris tombol khusus (Esc/Tab/Ctrl/Alt/panah/F1-F12), seleksi teks
 * dengan sentuhan (tombol Pilih), ketuk URL untuk membukanya, dan multi-tab.
 *
 * Semua sesi dihentikan saat jendela ini keluar dari komposisi (ditutup/diminimalkan).
 */
@Composable
fun PtyTerminalWindow(
    homeDir: String,
    onOpenClassic: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    initialCommand: String? = null,
    onInitialCommandConsumed: () -> Unit = {}
) {
    val controls = LocalDesktopWindowControls.current
    val tabs = remember { mutableStateListOf(TerminalTab(1, homeDir)) }
    var nextId by remember { mutableIntStateOf(2) }
    var activeId by remember { mutableIntStateOf(1) }
    var selectMode by remember { mutableStateOf(false) }
    var showFn by remember { mutableStateOf(false) }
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

    val tab = tabs.firstOrNull { it.id == activeId } ?: tabs.first()
    DisposableEffect(Unit) { onDispose { tabs.forEach { it.close() } } }

    androidx.compose.runtime.LaunchedEffect(initialCommand) {
        if (!initialCommand.isNullOrBlank()) {
            kotlinx.coroutines.delay(250)
            tab.scrollOffset = 0
            tab.host.sendText(initialCommand + "\n", ctrl = false, alt = false)
            onInitialCommandConsumed()
        }
    }

    fun keyMod(): Int =
        (if (ctrl) KeyHandler.KEYMOD_CTRL else 0) or (if (alt) KeyHandler.KEYMOD_ALT else 0)

    fun sendText(t: String) {
        tab.scrollOffset = 0
        tab.host.sendText(t, ctrl, alt)
        ctrl = false
        alt = false
    }

    fun sendKey(code: Int) {
        tab.scrollOffset = 0
        tab.host.sendKey(code, keyMod())
        ctrl = false
        alt = false
    }

    fun addTab() {
        if (tabs.size >= MAX_TABS) return
        val t = TerminalTab(nextId, homeDir)
        nextId++
        tabs.add(t)
        activeId = t.id
        selectMode = false
    }

    fun closeTab(t: TerminalTab) {
        if (tabs.size <= 1) {
            onClose()
            return
        }
        val idx = tabs.indexOf(t)
        tabs.remove(t)
        t.close()
        if (activeId == t.id) {
            activeId = tabs[(idx - 1).coerceAtLeast(0)].id
            selectMode = false
        }
    }

    // Salin seleksi bila ada; bila tidak, seluruh isi terminal (riwayat + layar).
    fun copyText() {
        val sel = tab.selection?.ordered()
        val text = if (sel != null) {
            tab.host.withEmulator {
                it.screen.getSelectedText(sel.startCol, sel.startRow, sel.endCol, sel.endRow)
            }.orEmpty()
        } else {
            tab.host.withEmulator { it.screen.transcriptText }.orEmpty()
        }
        if (text.isBlank()) return
        clipboard.setPrimaryClip(ClipData.newPlainText("terminal", text))
        Toast.makeText(
            context,
            if (sel != null) "Seleksi disalin" else "Isi terminal disalin",
            Toast.LENGTH_SHORT
        ).show()
        tab.selection = null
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
        tab.scrollOffset = 0
        tab.host.paste(text)
    }

    fun openUrl(url: String) {
        try {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(context, "Tidak ada aplikasi untuk membuka tautan", Toast.LENGTH_SHORT).show()
        }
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
                            text = tab.host.title.ifEmpty { "xterm-256color \u2022 ${tab.host.cols}x${tab.host.rows}" },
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

            // Strip tab terminal
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(PtyBg)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                tabs.forEachIndexed { index, t ->
                    TabChip(
                        label = "${index + 1}: ${t.host.title.take(14).ifEmpty { "sh" }}",
                        selected = t.id == tab.id,
                        onSelect = {
                            activeId = t.id
                            selectMode = false
                        },
                        onCloseTab = { closeTab(t) }
                    )
                }
                if (tabs.size < MAX_TABS) {
                    KeyChip("+") { addTab() }
                }
            }

            // Layar terminal
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .heightIn(min = 140.dp)
            ) {
                // Dikunci ke tab + host supaya Canvas baru (dan onGrid) dibuat saat tab ganti / mulai ulang.
                key(tab.id, tab.host) {
                    TerminalCanvas(
                        host = tab.host,
                        tick = tab.tick,
                        scrollOffset = tab.scrollOffset,
                        fontSizeSp = fontSp,
                        defaultBackground = PtyBg,
                        selectMode = selectMode,
                        selection = tab.selection,
                        onGrid = { c, r ->
                            if (!tab.host.started) {
                                tab.failed = !tab.host.start(c, r)
                            } else {
                                tab.host.resize(c, r)
                            }
                        },
                        onTap = { col, row ->
                            if (selectMode) {
                                tab.selection = null
                            } else {
                                focus.requestFocus()
                                keyboard?.show()
                                urlAt(tab.host, -tab.scrollOffset + row, col)?.let { openUrl(it) }
                            }
                        },
                        onScrollRows = { delta ->
                            val inAlt = tab.host.withEmulator { it.isAlternateBufferActive } == true
                            if (!inAlt) {
                                val max = tab.host.withEmulator { it.screen.activeTranscriptRows } ?: 0
                                tab.scrollOffset = (tab.scrollOffset + delta).coerceIn(0, max)
                            }
                        },
                        onSelect = { tab.selection = it }
                    )
                }
                val code = tab.exitCode
                if (tab.failed || code != null) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(10.dp),
                        shape = RoundedCornerShape(10.dp),
                        color = PtySurface,
                        border = BorderStroke(1.dp, if (tab.failed) PtyError else PtyMuted)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = if (tab.failed) {
                                    "PTY native tidak tersedia di perangkat ini"
                                } else {
                                    "Proses selesai (kode $code)"
                                },
                                style = TextStyle(fontSize = 12.sp, color = if (tab.failed) PtyError else PtyText)
                            )
                            KeyChip("Mulai ulang") { tab.restart() }
                        }
                    }
                }
            }

            // Baris F1-F12 (dibuka lewat tombol Fn)
            if (showFn) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(PtySurface)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    for (n in 1..12) {
                        KeyChip("F$n") { sendKey(AndroidKeyEvent.KEYCODE_F1 + n - 1) }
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
                KeyChip("Fn", active = showFn) { showFn = !showFn }
                KeyChip("\u2190") { sendKey(AndroidKeyEvent.KEYCODE_DPAD_LEFT) }
                KeyChip("\u2191") { sendKey(AndroidKeyEvent.KEYCODE_DPAD_UP) }
                KeyChip("\u2193") { sendKey(AndroidKeyEvent.KEYCODE_DPAD_DOWN) }
                KeyChip("\u2192") { sendKey(AndroidKeyEvent.KEYCODE_DPAD_RIGHT) }
                KeyChip("Home") { sendKey(AndroidKeyEvent.KEYCODE_MOVE_HOME) }
                KeyChip("End") { sendKey(AndroidKeyEvent.KEYCODE_MOVE_END) }
                KeyChip("PgUp") { sendKey(AndroidKeyEvent.KEYCODE_PAGE_UP) }
                KeyChip("PgDn") { sendKey(AndroidKeyEvent.KEYCODE_PAGE_DOWN) }
                KeyChip("^C") { tab.scrollOffset = 0; tab.host.sendText("\u0003") }
                KeyChip("^D") { tab.scrollOffset = 0; tab.host.sendText("\u0004") }
                KeyChip("Pilih", active = selectMode) {
                    selectMode = !selectMode
                    if (!selectMode) tab.selection = null
                }
                KeyChip("Salin") { copyText() }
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
                            if (ev.key == Key.V) pasteFromClipboard() else copyText()
                            return@onPreviewKeyEvent true
                        }
                        val native = ev.key.nativeKeyCode
                        var mod = keyMod()
                        if (ev.isCtrlPressed) mod = mod or KeyHandler.KEYMOD_CTRL
                        if (ev.isAltPressed) mod = mod or KeyHandler.KEYMOD_ALT
                        if (ev.isShiftPressed) mod = mod or KeyHandler.KEYMOD_SHIFT
                        val handled = tab.host.sendKey(native, mod)
                        if (handled) {
                            tab.scrollOffset = 0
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
private fun TabChip(label: String, selected: Boolean, onSelect: () -> Unit, onCloseTab: () -> Unit) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(7.dp))
            .background(if (selected) PtyCyan.copy(alpha = 0.22f) else Color(0xFF1F2A3A)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = TextStyle(
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 11.sp,
                color = if (selected) PtyCyan else PtyText
            ),
            maxLines = 1,
            modifier = Modifier
                .clickable(onClick = onSelect)
                .padding(start = 9.dp, end = 4.dp, top = 5.dp, bottom = 5.dp)
        )
        Text(
            text = "\u00D7",
            style = TextStyle(fontSize = 13.sp, color = PtyMuted),
            modifier = Modifier
                .clickable(onClick = onCloseTab)
                .padding(start = 4.dp, end = 9.dp, top = 3.dp, bottom = 3.dp)
        )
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
