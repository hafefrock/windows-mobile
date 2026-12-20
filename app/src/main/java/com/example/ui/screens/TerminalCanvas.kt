package com.example.ui.screens

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.sp
import com.example.data.PtyTerminalHost
import com.termux.terminal.TextStyle as TermStyle
import kotlin.math.ceil

/**
 * Seleksi teks di terminal. Baris memakai koordinat "eksternal" emulator Termux:
 * 0 = baris layar teratas, negatif = scrollback. Kolom 0-based, kedua ujung inklusif.
 */
data class TerminalSelection(
    val startRow: Int,
    val startCol: Int,
    val endRow: Int,
    val endCol: Int
) {
    /** Salinan dengan awal <= akhir (urutan baca), apa pun arah geser jarinya. */
    fun ordered(): TerminalSelection =
        if (startRow > endRow || (startRow == endRow && startCol > endCol)) {
            TerminalSelection(endRow, endCol, startRow, startCol)
        } else {
            this
        }

    /** Hanya benar untuk seleksi yang sudah [ordered]. */
    fun contains(row: Int, col: Int): Boolean {
        if (row < startRow || row > endRow) return false
        if (row == startRow && col < startCol) return false
        if (row == endRow && col > endCol) return false
        return true
    }
}

private const val SELECTION_HIGHLIGHT = 0x6660CDFF

/**
 * Renderer layar terminal (buffer emulator Termux) di atas Compose Canvas.
 *
 * @param tick     berubah setiap ada keluaran baru supaya Canvas digambar ulang.
 * @param scrollOffset jumlah baris yang digulir ke atas ke scrollback (0 = paling bawah).
 * @param selectMode bila true, geser jari memilih teks (bukan menggulir).
 * @param selection seleksi aktif (disorot), atau null.
 * @param onGrid   dipanggil saat ukuran area berubah, dengan jumlah kolom & baris yang muat.
 * @param onTap    ketukan pada sel (kolom, baris layar 0-based).
 * @param onScrollRows geser sentuh atau scroll wheel mouse; positif = ke riwayat lama.
 * @param onSelect seleksi berubah selama menggeser di [selectMode] (koordinat baris eksternal).
 */
@Composable
fun TerminalCanvas(
    host: PtyTerminalHost,
    tick: Int,
    scrollOffset: Int,
    fontSizeSp: Float,
    defaultBackground: Color,
    selectMode: Boolean,
    selection: TerminalSelection?,
    onGrid: (cols: Int, rows: Int) -> Unit,
    onTap: (col: Int, row: Int) -> Unit,
    onScrollRows: (Int) -> Unit,
    onSelect: (TerminalSelection) -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val textPaint = remember(fontSizeSp, density) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.MONOSPACE
            textSize = with(density) { fontSizeSp.sp.toPx() }
        }
    }
    val bgPaint = remember { Paint() }
    val cellW = remember(textPaint) { textPaint.measureText("M") }
    val cellH = remember(textPaint) {
        val fm = textPaint.fontMetrics
        ceil(fm.descent - fm.ascent)
    }
    val baseline = remember(textPaint) { -textPaint.fontMetrics.ascent }

    // Lambda dari pemanggil berubah tiap rekomposisi, sedangkan pointerInput hanya dimulai ulang
    // saat kuncinya berubah; rememberUpdatedState mencegah pointerInput memakai lambda basi.
    val currentOnTap by rememberUpdatedState(onTap)
    val currentOnScroll by rememberUpdatedState(onScrollRows)
    val currentOnSelect by rememberUpdatedState(onSelect)
    val currentScrollOffset by rememberUpdatedState(scrollOffset)

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .background(defaultBackground)
            .onSizeChanged { size ->
                val c = (size.width / cellW).toInt().coerceAtLeast(2)
                val r = (size.height / cellH).toInt().coerceAtLeast(2)
                onGrid(c, r)
            }
            .pointerInput(cellW, cellH) {
                detectTapGestures(
                    onTap = { o ->
                        val col = (o.x / cellW).toInt().coerceIn(0, host.cols - 1)
                        val row = (o.y / cellH).toInt().coerceIn(0, host.rows - 1)
                        currentOnTap(col, row)
                    }
                )
            }
            .pointerInput(cellH) {
                // Scroll wheel mouse (USB OTG / Bluetooth): satu takik = 3 baris.
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.type == PointerEventType.Scroll) {
                            val dy = event.changes.firstOrNull()?.scrollDelta?.y ?: 0f
                            if (dy != 0f) {
                                currentOnScroll(if (dy < 0f) 3 else -3)
                                event.changes.forEach { it.consume() }
                            }
                        }
                    }
                }
            }
            .pointerInput(cellW, cellH, selectMode) {
                if (selectMode) {
                    var anchorRow = 0
                    var anchorCol = 0
                    fun cellAt(x: Float, y: Float): Pair<Int, Int> {
                        val col = (x / cellW).toInt().coerceIn(0, host.cols - 1)
                        val row = (y / cellH).toInt().coerceIn(0, host.rows - 1)
                        return (-currentScrollOffset + row) to col
                    }
                    detectDragGestures(
                        onDragStart = { o ->
                            val (r, c) = cellAt(o.x, o.y)
                            anchorRow = r
                            anchorCol = c
                            currentOnSelect(TerminalSelection(r, c, r, c))
                        },
                        onDrag = { change, _ ->
                            change.consume()
                            val (r, c) = cellAt(change.position.x, change.position.y)
                            currentOnSelect(TerminalSelection(anchorRow, anchorCol, r, c))
                        }
                    )
                } else {
                    var acc = 0f
                    detectVerticalDragGestures(
                        onDragEnd = { acc = 0f },
                        onDragCancel = { acc = 0f }
                    ) { change, dy ->
                        change.consume()
                        acc += dy
                        val n = (acc / cellH).toInt()
                        if (n != 0) {
                            currentOnScroll(n)
                            acc -= n * cellH
                        }
                    }
                }
            }
    ) {
        if (tick < 0) return@Canvas // membaca tick agar Canvas ikut digambar ulang
        val sel = selection?.ordered()
        drawIntoCanvas { canvas ->
            val nc = canvas.nativeCanvas
            host.withEmulator { emu ->
                val screen = emu.screen
                val palette = emu.mColors.mCurrentColors
                val defBg = palette[TermStyle.COLOR_INDEX_BACKGROUND]
                val defFg = palette[TermStyle.COLOR_INDEX_FOREGROUND]
                val cols = host.cols
                val rows = host.rows
                val reverseAll = emu.isReverseVideo
                val showCursor = emu.isCursorEnabled && scrollOffset == 0
                val curRow = emu.cursorRow
                val curCol = emu.cursorCol
                val first = -scrollOffset.coerceIn(0, screen.activeTranscriptRows)

                bgPaint.color = defBg
                nc.drawRect(0f, 0f, size.width, size.height, bgPaint)

                for (r in 0 until rows) {
                    val ext = first + r
                    val row = screen.allocateFullLineIfNecessary(screen.externalToInternalRow(ext))
                    val y = r * cellH
                    for (col in 0 until cols) {
                        val style = row.getStyle(col)
                        var fg = TermStyle.decodeForeColor(style)
                        var bg = TermStyle.decodeBackColor(style)
                        val eff = TermStyle.decodeEffect(style)
                        if ((fg.toLong() and 0xff000000L) != 0xff000000L) fg = palette[fg]
                        if ((bg.toLong() and 0xff000000L) != 0xff000000L) bg = palette[bg]

                        var inverse = (eff and TermStyle.CHARACTER_ATTRIBUTE_INVERSE) != 0
                        if (reverseAll) inverse = !inverse
                        if (showCursor && ext == curRow && col == curCol) inverse = !inverse
                        if (inverse) {
                            val t = fg; fg = bg; bg = t
                        }

                        val x = col * cellW
                        if (bg != defBg) {
                            bgPaint.color = bg
                            nc.drawRect(x, y, x + cellW, y + cellH, bgPaint)
                        }
                        if (sel != null && sel.contains(ext, col)) {
                            bgPaint.color = SELECTION_HIGHLIGHT
                            nc.drawRect(x, y, x + cellW, y + cellH, bgPaint)
                        }

                        if ((eff and TermStyle.CHARACTER_ATTRIBUTE_INVISIBLE) != 0) continue
                        val start = row.findStartOfColumn(col)
                        val next = row.findStartOfColumn(col + 1)
                        val count = next - start
                        if (count <= 0) continue // separuh kedua karakter lebar
                        val underline = (eff and TermStyle.CHARACTER_ATTRIBUTE_UNDERLINE) != 0
                        if (count == 1 && row.mText[start] == ' ' && !underline) continue

                        textPaint.color = if (fg == 0) defFg else fg
                        textPaint.isFakeBoldText = (eff and TermStyle.CHARACTER_ATTRIBUTE_BOLD) != 0
                        textPaint.isUnderlineText = underline
                        textPaint.isStrikeThruText = (eff and TermStyle.CHARACTER_ATTRIBUTE_STRIKETHROUGH) != 0
                        nc.drawText(row.mText, start, count, x, y + baseline, textPaint)
                    }
                }
            }
        }
    }
}
