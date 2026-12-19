package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun FluentSystemDesktopIcon(
    id: String,
    size: Dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        when (id) {
            "this_pc" -> drawThisPcIcon()
            "files" -> drawFileExplorerIcon()
            "settings" -> drawSettingsGearIcon()
            "trash" -> drawRecycleBinIcon()
            "terminal" -> drawTerminalIcon()
            "task_manager" -> drawTaskManagerIcon()
            "store" -> drawStoreIcon()
            "personalize" -> drawPersonalizeIcon()
            "ubuntu" -> drawUbuntuIcon()
            else -> drawThisPcIcon()
        }
    }
}

private fun DrawScope.drawSoftGroundShadow(centerX: Float, y: Float, width: Float, height: Float) {
    drawOval(
        color = Color(0x42000000),
        topLeft = Offset(centerX - width / 2f, y - height / 2f),
        size = Size(width, height)
    )
}

private fun DrawScope.drawThisPcIcon() {
    val w = size.width
    val h = size.height
    drawSoftGroundShadow(w * 0.5f, h * 0.90f, w * 0.58f, h * 0.08f)

    // Stand neck
    val neckPath = Path().apply {
        moveTo(w * 0.42f, h * 0.70f)
        lineTo(w * 0.58f, h * 0.70f)
        lineTo(w * 0.61f, h * 0.85f)
        lineTo(w * 0.39f, h * 0.85f)
        close()
    }
    drawPath(
        path = neckPath,
        brush = Brush.verticalGradient(
            listOf(Color(0xFF94A3B8), Color(0xFFCBD5E1), Color(0xFF64748B)),
            startY = h * 0.70f,
            endY = h * 0.86f
        )
    )

    // Stand base
    drawRoundRect(
        brush = Brush.verticalGradient(
            listOf(Color(0xFFE2E8F0), Color(0xFF94A3B8)),
            startY = h * 0.83f,
            endY = h * 0.90f
        ),
        topLeft = Offset(w * 0.28f, h * 0.83f),
        size = Size(w * 0.44f, h * 0.065f),
        cornerRadius = CornerRadius(w * 0.03f, w * 0.03f)
    )

    // Outer silver/dark bezel
    drawRoundRect(
        brush = Brush.linearGradient(
            listOf(Color(0xFF334155), Color(0xFF0F172A)),
            start = Offset(w * 0.08f, h * 0.14f),
            end = Offset(w * 0.92f, h * 0.74f)
        ),
        topLeft = Offset(w * 0.06f, h * 0.14f),
        size = Size(w * 0.88f, h * 0.59f),
        cornerRadius = CornerRadius(w * 0.09f, w * 0.09f)
    )

    // Inner bright rim highlight
    drawRoundRect(
        color = Color(0x55FFFFFF),
        topLeft = Offset(w * 0.06f, h * 0.14f),
        size = Size(w * 0.88f, h * 0.59f),
        cornerRadius = CornerRadius(w * 0.09f, w * 0.09f),
        style = Stroke(width = w * 0.02f)
    )

    // Blue Bloom desktop wallpaper inside screen
    drawRoundRect(
        brush = Brush.linearGradient(
            listOf(Color(0xFF0052A3), Color(0xFF1D9BF0), Color(0xFF60CDFF)),
            start = Offset(w * 0.11f, h * 0.19f),
            end = Offset(w * 0.89f, h * 0.68f)
        ),
        topLeft = Offset(w * 0.11f, h * 0.19f),
        size = Size(w * 0.78f, h * 0.49f),
        cornerRadius = CornerRadius(w * 0.05f, w * 0.05f)
    )

    // Glowing abstract petal curve inside screen
    val bloomPath = Path().apply {
        moveTo(w * 0.15f, h * 0.64f)
        cubicTo(w * 0.28f, h * 0.30f, w * 0.60f, h * 0.25f, w * 0.84f, h * 0.48f)
        lineTo(w * 0.89f, h * 0.68f)
        lineTo(w * 0.11f, h * 0.68f)
        close()
    }
    drawPath(
        path = bloomPath,
        brush = Brush.radialGradient(
            colors = listOf(Color(0xCCFFFFFF), Color(0x9938BDF8), Color(0x330067C0)),
            center = Offset(w * 0.50f, h * 0.44f),
            radius = w * 0.40f
        )
    )

    // Glossy diagonal glass sheen
    val sheenPath = Path().apply {
        moveTo(w * 0.11f, h * 0.19f)
        lineTo(w * 0.52f, h * 0.19f)
        lineTo(w * 0.24f, h * 0.68f)
        lineTo(w * 0.11f, h * 0.68f)
        close()
    }
    drawPath(path = sheenPath, color = Color(0x28FFFFFF))

    // Mini centered taskbar strip at bottom of screen
    drawRoundRect(
        color = Color(0x88FFFFFF),
        topLeft = Offset(w * 0.26f, h * 0.625f),
        size = Size(w * 0.48f, h * 0.032f),
        cornerRadius = CornerRadius(w * 0.016f, w * 0.016f)
    )
}

private fun DrawScope.drawFileExplorerIcon() {
    val w = size.width
    val h = size.height
    drawSoftGroundShadow(w * 0.5f, h * 0.89f, w * 0.72f, h * 0.08f)

    // Back dark amber folder tab + body
    val backPath = Path().apply {
        moveTo(w * 0.08f, h * 0.26f)
        quadraticTo(w * 0.08f, h * 0.16f, w * 0.18f, h * 0.16f)
        lineTo(w * 0.36f, h * 0.16f)
        quadraticTo(w * 0.42f, h * 0.16f, w * 0.46f, h * 0.22f)
        lineTo(w * 0.50f, h * 0.27f)
        lineTo(w * 0.82f, h * 0.27f)
        quadraticTo(w * 0.92f, h * 0.27f, w * 0.92f, h * 0.37f)
        lineTo(w * 0.92f, h * 0.76f)
        quadraticTo(w * 0.92f, h * 0.86f, w * 0.82f, h * 0.86f)
        lineTo(w * 0.18f, h * 0.86f)
        quadraticTo(w * 0.08f, h * 0.86f, w * 0.08f, h * 0.76f)
        close()
    }
    drawPath(
        path = backPath,
        brush = Brush.verticalGradient(
            listOf(Color(0xFFF5B727), Color(0xFFD98A00)),
            startY = h * 0.16f,
            endY = h * 0.86f
        )
    )

    // Peeking white sheet of paper inside folder
    drawRoundRect(
        color = Color(0xFFF8FAFC),
        topLeft = Offset(w * 0.17f, h * 0.29f),
        size = Size(w * 0.66f, h * 0.22f),
        cornerRadius = CornerRadius(w * 0.04f, w * 0.04f)
    )

    // Front glossy curved yellow flap
    val frontPath = Path().apply {
        moveTo(w * 0.07f, h * 0.44f)
        quadraticTo(w * 0.07f, h * 0.36f, w * 0.16f, h * 0.36f)
        lineTo(w * 0.37f, h * 0.36f)
        quadraticTo(w * 0.43f, h * 0.36f, w * 0.47f, h * 0.32f)
        lineTo(w * 0.50f, h * 0.29f)
        lineTo(w * 0.84f, h * 0.29f)
        quadraticTo(w * 0.93f, h * 0.29f, w * 0.93f, h * 0.39f)
        lineTo(w * 0.93f, h * 0.77f)
        quadraticTo(w * 0.93f, h * 0.87f, w * 0.83f, h * 0.87f)
        lineTo(w * 0.17f, h * 0.87f)
        quadraticTo(w * 0.07f, h * 0.87f, w * 0.07f, h * 0.77f)
        close()
    }
    drawPath(
        path = frontPath,
        brush = Brush.verticalGradient(
            listOf(Color(0xFFFFE57F), Color(0xFFFFCA28), Color(0xFFF5A60A)),
            startY = h * 0.29f,
            endY = h * 0.87f
        )
    )

    // Top specular rim highlight on front flap
    drawLine(
        color = Color(0xAAFFFFFF),
        start = Offset(w * 0.50f, h * 0.305f),
        end = Offset(w * 0.86f, h * 0.305f),
        strokeWidth = w * 0.025f,
        cap = StrokeCap.Round
    )

    // Signature Windows 11 File Explorer blue bottom clip bar
    drawRoundRect(
        brush = Brush.horizontalGradient(
            listOf(Color(0xFF0078D4), Color(0xFF28B5F5)),
            startX = w * 0.22f,
            endX = w * 0.78f
        ),
        topLeft = Offset(w * 0.22f, h * 0.77f),
        size = Size(w * 0.56f, h * 0.115f),
        cornerRadius = CornerRadius(w * 0.055f, w * 0.055f)
    )
    drawRoundRect(
        color = Color(0x55FFFFFF),
        topLeft = Offset(w * 0.25f, h * 0.785f),
        size = Size(w * 0.50f, h * 0.03f),
        cornerRadius = CornerRadius(w * 0.015f, w * 0.015f)
    )
}

private fun DrawScope.drawSettingsGearIcon() {
    val w = size.width
    val h = size.height
    val cx = w * 0.5f
    val cy = h * 0.49f
    drawSoftGroundShadow(cx, h * 0.90f, w * 0.56f, h * 0.08f)

    // 8 precision gear teeth
    val teeth = 8
    for (i in 0 until teeth) {
        rotate(degrees = i * (360f / teeth), pivot = Offset(cx, cy)) {
            drawRoundRect(
                brush = Brush.verticalGradient(
                    listOf(Color(0xFFE2E8F0), Color(0xFF64748B)),
                    startY = cy - h * 0.40f,
                    endY = cy + h * 0.40f
                ),
                topLeft = Offset(cx - w * 0.115f, cy - h * 0.40f),
                size = Size(w * 0.23f, h * 0.22f),
                cornerRadius = CornerRadius(w * 0.045f, w * 0.045f)
            )
        }
    }

    // Outer metallic disc
    drawCircle(
        brush = Brush.linearGradient(
            listOf(Color(0xFFF1F5F9), Color(0xFF94A3B8), Color(0xFF475569)),
            start = Offset(w * 0.16f, h * 0.16f),
            end = Offset(w * 0.84f, h * 0.84f)
        ),
        radius = w * 0.31f,
        center = Offset(cx, cy)
    )

    // Inner beveled groove ring
    drawCircle(
        color = Color(0xFF334155),
        radius = w * 0.22f,
        center = Offset(cx, cy),
        style = Stroke(width = w * 0.025f)
    )

    // Deep glossy Fluent core hole
    drawCircle(
        brush = Brush.radialGradient(
            listOf(Color(0xFF475569), Color(0xFF1E293B), Color(0xFF0F172A)),
            center = Offset(cx - w * 0.04f, cy - h * 0.04f),
            radius = w * 0.20f
        ),
        radius = w * 0.155f,
        center = Offset(cx, cy)
    )

    // Subtle crisp blue ring highlight inside gear core
    drawCircle(
        color = Color(0x8860CDFF),
        radius = w * 0.165f,
        center = Offset(cx, cy),
        style = Stroke(width = w * 0.025f)
    )

    // Metallic top-left crescent sheen
    drawArc(
        color = Color(0x88FFFFFF),
        startAngle = 200f,
        sweepAngle = 110f,
        useCenter = false,
        topLeft = Offset(cx - w * 0.28f, cy - w * 0.28f),
        size = Size(w * 0.56f, w * 0.56f),
        style = Stroke(width = w * 0.025f, cap = StrokeCap.Round)
    )
}

private fun DrawScope.drawRecycleBinIcon() {
    val w = size.width
    val h = size.height
    drawSoftGroundShadow(w * 0.5f, h * 0.90f, w * 0.54f, h * 0.08f)

    // Inner crinkled light paper peeking out slightly
    drawCircle(
        brush = Brush.radialGradient(
            listOf(Color(0xFFFFFFFF), Color(0xFFCBD5E1)),
            center = Offset(w * 0.42f, h * 0.26f),
            radius = w * 0.14f
        ),
        radius = w * 0.11f,
        center = Offset(w * 0.42f, h * 0.28f)
    )
    drawCircle(
        brush = Brush.radialGradient(
            listOf(Color(0xFFF1F5F9), Color(0xFF94A3B8)),
            center = Offset(w * 0.58f, h * 0.30f),
            radius = w * 0.12f
        ),
        radius = w * 0.095f,
        center = Offset(w * 0.58f, h * 0.31f)
    )

    // Translucent frosted glass basket body
    val bodyPath = Path().apply {
        moveTo(w * 0.20f, h * 0.27f)
        lineTo(w * 0.80f, h * 0.27f)
        lineTo(w * 0.72f, h * 0.83f)
        quadraticTo(w * 0.71f, h * 0.89f, w * 0.64f, h * 0.89f)
        lineTo(w * 0.36f, h * 0.89f)
        quadraticTo(w * 0.29f, h * 0.89f, w * 0.28f, h * 0.83f)
        close()
    }
    drawPath(
        path = bodyPath,
        brush = Brush.horizontalGradient(
            listOf(Color(0xCCE0F2FE), Color(0xAAFFFFFF), Color(0xCC93C5FD), Color(0xDD64748B)),
            startX = w * 0.20f,
            endX = w * 0.80f
        )
    )
    drawPath(
        path = bodyPath,
        color = Color(0x88FFFFFF),
        style = Stroke(width = w * 0.025f)
    )

    // Subtle glass vertical ribs
    val ribs = listOf(0.36f, 0.50f, 0.64f)
    ribs.forEach { rx ->
        val bx = w * (0.5f + (rx - 0.5f) * 0.72f)
        drawLine(
            color = Color(0x66475569),
            start = Offset(w * rx, h * 0.34f),
            end = Offset(bx, h * 0.83f),
            strokeWidth = w * 0.02f,
            cap = StrokeCap.Round
        )
    }

    // Metallic rim oval at top
    drawOval(
        brush = Brush.verticalGradient(
            listOf(Color(0xFFE2E8F0), Color(0xFF94A3B8)),
            startY = h * 0.20f,
            endY = h * 0.32f
        ),
        topLeft = Offset(w * 0.16f, h * 0.21f),
        size = Size(w * 0.68f, h * 0.11f)
    )
    drawOval(
        color = Color(0x550F172A),
        topLeft = Offset(w * 0.22f, h * 0.235f),
        size = Size(w * 0.56f, h * 0.06f)
    )

    // Small blue recycling chevron accent
    drawArc(
        color = Color(0xCC0284C7),
        startAngle = 30f,
        sweepAngle = 290f,
        useCenter = false,
        topLeft = Offset(w * 0.39f, h * 0.52f),
        size = Size(w * 0.22f, w * 0.22f),
        style = Stroke(width = w * 0.032f, cap = StrokeCap.Round)
    )
}

private fun DrawScope.drawTerminalIcon() {
    val w = size.width
    val h = size.height
    drawSoftGroundShadow(w * 0.5f, h * 0.89f, w * 0.74f, h * 0.08f)

    // Deep obsidian acrylic window body
    drawRoundRect(
        brush = Brush.verticalGradient(
            listOf(Color(0xFF1E293B), Color(0xFF0B0F17)),
            startY = h * 0.16f,
            endY = h * 0.86f
        ),
        topLeft = Offset(w * 0.08f, h * 0.16f),
        size = Size(w * 0.84f, h * 0.70f),
        cornerRadius = CornerRadius(w * 0.11f, w * 0.11f)
    )

    // Windows 11 Terminal top title bar
    val headerPath = Path().apply {
        moveTo(w * 0.08f, h * 0.27f)
        quadraticTo(w * 0.08f, h * 0.16f, w * 0.19f, h * 0.16f)
        lineTo(w * 0.81f, h * 0.16f)
        quadraticTo(w * 0.92f, h * 0.16f, w * 0.92f, h * 0.27f)
        lineTo(w * 0.92f, h * 0.32f)
        lineTo(w * 0.08f, h * 0.32f)
        close()
    }
    drawPath(
        path = headerPath,
        brush = Brush.horizontalGradient(
            listOf(Color(0xFF475569), Color(0xFF334155))
        )
    )
    // Active tab pill on header
    drawRoundRect(
        color = Color(0xFF1E293B),
        topLeft = Offset(w * 0.14f, h * 0.20f),
        size = Size(w * 0.28f, h * 0.12f),
        cornerRadius = CornerRadius(w * 0.04f, w * 0.04f)
    )

    // Outer glass stroke
    drawRoundRect(
        color = Color(0x5594A3B8),
        topLeft = Offset(w * 0.08f, h * 0.16f),
        size = Size(w * 0.84f, h * 0.70f),
        cornerRadius = CornerRadius(w * 0.11f, w * 0.11f),
        style = Stroke(width = w * 0.024f)
    )

    // Glowing ">_" prompt
    val chevron = Path().apply {
        moveTo(w * 0.24f, h * 0.48f)
        lineTo(w * 0.42f, h * 0.59f)
        lineTo(w * 0.24f, h * 0.70f)
    }
    drawPath(
        path = chevron,
        brush = Brush.linearGradient(listOf(Color(0xFF7DD3FC), Color(0xFFFFFFFF))),
        style = Stroke(width = w * 0.075f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
    drawLine(
        brush = Brush.horizontalGradient(listOf(Color(0xFF38BDF8), Color(0xFFFFFFFF))),
        start = Offset(w * 0.48f, h * 0.70f),
        end = Offset(w * 0.73f, h * 0.70f),
        strokeWidth = w * 0.075f,
        cap = StrokeCap.Round
    )
}

private fun DrawScope.drawTaskManagerIcon() {
    val w = size.width
    val h = size.height
    drawSoftGroundShadow(w * 0.5f, h * 0.89f, w * 0.72f, h * 0.08f)

    // Dark emerald-tinted performance card frame
    drawRoundRect(
        brush = Brush.linearGradient(
            listOf(Color(0xFF0F2B28), Color(0xFF0B1622)),
            start = Offset(w * 0.08f, h * 0.16f),
            end = Offset(w * 0.92f, h * 0.86f)
        ),
        topLeft = Offset(w * 0.08f, h * 0.16f),
        size = Size(w * 0.84f, h * 0.68f),
        cornerRadius = CornerRadius(w * 0.12f, w * 0.12f)
    )

    // Subtle metric grid lines
    for (i in 1..3) {
        val gy = h * (0.16f + i * 0.17f)
        drawLine(Color(0x2834D399), Offset(w * 0.14f, gy), Offset(w * 0.86f, gy), w * 0.012f)
        val gx = w * (0.08f + i * 0.21f)
        drawLine(Color(0x2834D399), Offset(gx, h * 0.22f), Offset(gx, h * 0.78f), w * 0.012f)
    }

    // Crisp rim
    drawRoundRect(
        color = Color(0x8834D399),
        topLeft = Offset(w * 0.08f, h * 0.16f),
        size = Size(w * 0.84f, h * 0.68f),
        cornerRadius = CornerRadius(w * 0.12f, w * 0.12f),
        style = Stroke(width = w * 0.025f)
    )

    // Filled area under pulse graph
    val pulseArea = Path().apply {
        moveTo(w * 0.14f, h * 0.64f)
        lineTo(w * 0.30f, h * 0.64f)
        lineTo(w * 0.40f, h * 0.38f)
        lineTo(w * 0.52f, h * 0.69f)
        lineTo(w * 0.64f, h * 0.31f)
        lineTo(w * 0.74f, h * 0.56f)
        lineTo(w * 0.86f, h * 0.56f)
        lineTo(w * 0.86f, h * 0.78f)
        lineTo(w * 0.14f, h * 0.78f)
        close()
    }
    drawPath(
        path = pulseArea,
        brush = Brush.verticalGradient(
            listOf(Color(0x7710B981), Color(0x0010B981)),
            startY = h * 0.30f,
            endY = h * 0.80f
        )
    )

    // Bright ECG/CPU line
    val pulseLine = Path().apply {
        moveTo(w * 0.14f, h * 0.64f)
        lineTo(w * 0.30f, h * 0.64f)
        lineTo(w * 0.40f, h * 0.38f)
        lineTo(w * 0.52f, h * 0.69f)
        lineTo(w * 0.64f, h * 0.31f)
        lineTo(w * 0.74f, h * 0.56f)
        lineTo(w * 0.86f, h * 0.56f)
    }
    drawPath(
        path = pulseLine,
        brush = Brush.horizontalGradient(listOf(Color(0xFF34D399), Color(0xFF6EE7B7))),
        style = Stroke(width = w * 0.055f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )

    // Peak node glow
    drawCircle(Color(0xFFFFFFFF), radius = w * 0.045f, center = Offset(w * 0.64f, h * 0.31f))
}

private fun DrawScope.drawStoreIcon() {
    val w = size.width
    val h = size.height
    drawSoftGroundShadow(w * 0.5f, h * 0.90f, w * 0.62f, h * 0.08f)

    // Arched glossy bag handle
    drawArc(
        brush = Brush.verticalGradient(
            listOf(Color(0xFF60CDFF), Color(0xFF0078D4)),
            startY = h * 0.10f,
            endY = h * 0.38f
        ),
        startAngle = 180f,
        sweepAngle = 180f,
        useCenter = false,
        topLeft = Offset(w * 0.30f, h * 0.12f),
        size = Size(w * 0.40f, h * 0.36f),
        style = Stroke(width = w * 0.065f, cap = StrokeCap.Round)
    )

    // Frosted white shopping bag body
    drawRoundRect(
        brush = Brush.verticalGradient(
            listOf(Color(0xFFFFFFFF), Color(0xFFE2E8F0)),
            startY = h * 0.28f,
            endY = h * 0.88f
        ),
        topLeft = Offset(w * 0.13f, h * 0.28f),
        size = Size(w * 0.74f, h * 0.59f),
        cornerRadius = CornerRadius(w * 0.10f, w * 0.10f)
    )
    drawRoundRect(
        color = Color(0x5594A3B8),
        topLeft = Offset(w * 0.13f, h * 0.28f),
        size = Size(w * 0.74f, h * 0.59f),
        cornerRadius = CornerRadius(w * 0.10f, w * 0.10f),
        style = Stroke(width = w * 0.022f)
    )

    // Classic 4-tile colored app emblem printed on bag front
    val gap = w * 0.035f
    val tile = w * 0.16f
    val startX = (w - (tile * 2f + gap)) / 2f
    val startY = h * 0.44f
    val r = CornerRadius(w * 0.028f, w * 0.028f)
    drawRoundRect(Color(0xFFF25022), Offset(startX, startY), Size(tile, tile), r)
    drawRoundRect(Color(0xFF7FBA00), Offset(startX + tile + gap, startY), Size(tile, tile), r)
    drawRoundRect(Color(0xFF00A4EF), Offset(startX, startY + tile + gap), Size(tile, tile), r)
    drawRoundRect(Color(0xFFFFB900), Offset(startX + tile + gap, startY + tile + gap), Size(tile, tile), r)
}

private fun DrawScope.drawPersonalizeIcon() {
    val w = size.width
    val h = size.height
    drawSoftGroundShadow(w * 0.5f, h * 0.89f, w * 0.68f, h * 0.08f)

    // Layered gradient card (wallpaper swatch)
    drawRoundRect(
        brush = Brush.linearGradient(
            listOf(Color(0xFF6366F1), Color(0xFFA855F7), Color(0xFFEC4899)),
            start = Offset(w * 0.10f, h * 0.18f),
            end = Offset(w * 0.88f, h * 0.84f)
        ),
        topLeft = Offset(w * 0.10f, h * 0.20f),
        size = Size(w * 0.78f, h * 0.64f),
        cornerRadius = CornerRadius(w * 0.14f, w * 0.14f)
    )
    drawRoundRect(
        color = Color(0x66FFFFFF),
        topLeft = Offset(w * 0.10f, h * 0.20f),
        size = Size(w * 0.78f, h * 0.64f),
        cornerRadius = CornerRadius(w * 0.14f, w * 0.14f),
        style = Stroke(width = w * 0.024f)
    )

    // Color swatch dots along bottom-left
    drawCircle(Color(0xFF38BDF8), radius = w * 0.075f, center = Offset(w * 0.28f, h * 0.66f))
    drawCircle(Color(0xFFFDE047), radius = w * 0.075f, center = Offset(w * 0.45f, h * 0.66f))
    drawCircle(Color(0xFF4ADE80), radius = w * 0.075f, center = Offset(w * 0.62f, h * 0.66f))

    // Sleek tilted paintbrush handle + ferrule + bright tip
    rotate(degrees = 38f, pivot = Offset(w * 0.56f, h * 0.44f)) {
        drawRoundRect(
            brush = Brush.horizontalGradient(listOf(Color(0xFFFFFFFF), Color(0xFFCBD5E1))),
            topLeft = Offset(w * 0.50f, h * 0.10f),
            size = Size(w * 0.12f, h * 0.32f),
            cornerRadius = CornerRadius(w * 0.06f, w * 0.06f)
        )
        drawRect(
            color = Color(0xFF94A3B8),
            topLeft = Offset(w * 0.495f, h * 0.38f),
            size = Size(w * 0.13f, h * 0.06f)
        )
        drawOval(
            brush = Brush.verticalGradient(listOf(Color(0xFF38BDF8), Color(0xFF0067C0))),
            topLeft = Offset(w * 0.485f, h * 0.43f),
            size = Size(w * 0.15f, h * 0.16f)
        )
    }
}

private fun DrawScope.drawUbuntuIcon() {
    val w = size.width
    val h = size.height
    val cx = w * 0.5f
    val cy = h * 0.49f
    drawSoftGroundShadow(cx, h * 0.90f, w * 0.56f, h * 0.08f)

    // Classic glossy Ubuntu orange 3D sphere
    drawCircle(
        brush = Brush.radialGradient(
            listOf(Color(0xFFFF7A45), Color(0xFFE95420), Color(0xFFB83214)),
            center = Offset(cx - w * 0.10f, cy - h * 0.12f),
            radius = w * 0.48f
        ),
        radius = w * 0.39f,
        center = Offset(cx, cy)
    )
    drawCircle(
        color = Color(0x44FFFFFF),
        radius = w * 0.39f,
        center = Offset(cx, cy),
        style = Stroke(width = w * 0.024f)
    )

    // White ring
    drawCircle(
        color = Color.White,
        radius = w * 0.21f,
        center = Offset(cx, cy),
        style = Stroke(width = w * 0.055f)
    )

    // 3 evenly spaced white friend nodes with dark orange halo cutouts
    val angles = listOf(180.0, 60.0, 300.0)
    angles.forEach { deg ->
        val rad = deg * PI / 180.0
        val nx = cx + (cos(rad) * w * 0.22f).toFloat()
        val ny = cy + (sin(rad) * w * 0.22f).toFloat()
        drawCircle(color = Color(0xFFE95420), radius = w * 0.095f, center = Offset(nx, ny))
        drawCircle(color = Color.White, radius = w * 0.062f, center = Offset(nx, ny))
    }
}
