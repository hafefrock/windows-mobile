package com.example.ui.screens

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.sp
import com.example.data.PtyTerminalHost
import com.termux.terminal.TextStyle as TermStyle
import kotlin.math.ceil

/**
 * Renderer layar terminal (buffer emulator Termux) di atas Compose Canvas.
 *
 * @param tick     berubah setiap ada keluaran baru supaya Canvas digambar ulang.
 * @param scrollOffset jumlah baris yang digulir ke atas ke scrollback (0 = paling bawah).
 * @param onGrid   dipanggil saat ukuran area berubah, dengan jumlah kolom & baris yang muat.
 */
@Composable
fun TerminalCanvas(
    host: PtyTerminalHost,
    tick: Int,
    scrollOffset: Int,
    fontSizeSp: Float,
    defaultBackground: Color,
    onGrid: (cols: Int, rows: Int) -> Unit,
    onTap: () -> Unit,
    onScrollRows: (Int) -> Unit,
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

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .background(defaultBackground)
            .onSizeChanged { size ->
                val c = (size.width / cellW).toInt().coerceAtLeast(2)
                val r = (size.height / cellH).toInt().coerceAtLeast(2)
                onGrid(c, r)
            }
            .pointerInput(Unit) { detectTapGestures(onTap = { onTap() }) }
            .pointerInput(cellH) {
                var acc = 0f
                detectVerticalDragGestures(
                    onDragEnd = { acc = 0f },
                    onDragCancel = { acc = 0f }
                ) { change, dy ->
                    change.consume()
                    acc += dy
                    val n = (acc / cellH).toInt()
                    if (n != 0) {
                        onScrollRows(n)
                        acc -= n * cellH
                    }
                }
            }
    ) {
        if (tick < 0) return@Canvas // membaca tick agar Canvas ikut digambar ulang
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
