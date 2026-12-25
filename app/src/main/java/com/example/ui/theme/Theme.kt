package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.example.data.AccentOption
import com.example.data.ThemePreference

/** Lebar sisi terpendek layar (dp) yang memakai ukuran asli 1x. */
private const val DESIGN_WIDTH_DP = 410f

/** Batas pengecilan agar tombol dan teks tetap bisa disentuh dan dibaca. */
private const val MIN_UI_SCALE = 0.85f

@Immutable
data class FluentVisualTokens(
    val isDark: Boolean,
    val accent: Color,
    val onAccent: Color,
    val micaBase: Color,
    val micaElevated: Color,
    val taskbarBase: Color,
    val glassBorder: Color,
    val subtleFill: Color,
    val cardBorder: Color,
    val inkPrimary: Color,
    val inkSecondary: Color,
    val desktopText: Color,
    val desktopShadow: Color,
    val glassAlpha: Float
)

val LocalFluentTokens = staticCompositionLocalOf {
    FluentVisualTokens(
        isDark = true,
        accent = FluentBlueDark,
        onAccent = Color(0xFF061B29),
        micaBase = Color(0xCC1C2029),
        micaElevated = Color(0xFF282E3A),
        taskbarBase = Color(0xC8141821),
        glassBorder = Color(0x38FFFFFF),
        subtleFill = Color(0x18FFFFFF),
        cardBorder = Color(0x22FFFFFF),
        inkPrimary = FluentInkDark,
        inkSecondary = FluentMutedDark,
        desktopText = Color.White,
        desktopShadow = Color(0xB8000000),
        glassAlpha = 0.82f
    )
}

@Composable
fun FluentTheme(
    themePreference: ThemePreference = ThemePreference.DARK,
    accentOption: AccentOption = AccentOption.AZURE,
    glassOpacityPercent: Int = 82,
    lightWallpaperActive: Boolean = false,
    content: @Composable () -> Unit
) {
    val isDark = when (themePreference) {
        ThemePreference.SYSTEM -> isSystemInDarkTheme()
        ThemePreference.LIGHT -> false
        ThemePreference.DARK -> true
    }

    val accentColor = Color(if (isDark) accentOption.darkHex else accentOption.lightHex)
    val onAccent = if (isDark) Color(0xFF071A26) else Color.White
    val alpha = (glassOpacityPercent / 100f).coerceIn(0.55f, 0.96f)

    val colorScheme = if (isDark) {
        darkColorScheme(
            primary = accentColor,
            onPrimary = onAccent,
            secondary = accentColor.copy(alpha = 0.85f),
            background = FluentBgDark,
            onBackground = FluentInkDark,
            surface = FluentSurfaceDark,
            onSurface = FluentInkDark,
            surfaceVariant = FluentSurfaceAltDark,
            onSurfaceVariant = FluentMutedDark,
            outline = FluentOutlineDark,
            error = FluentDanger
        )
    } else {
        lightColorScheme(
            primary = accentColor,
            onPrimary = onAccent,
            secondary = accentColor.copy(alpha = 0.85f),
            background = FluentBgLight,
            onBackground = FluentInkLight,
            surface = FluentSurfaceLight,
            onSurface = FluentInkLight,
            surfaceVariant = FluentSurfaceAltLight,
            onSurfaceVariant = FluentMutedLight,
            outline = FluentOutlineLight,
            error = FluentDanger
        )
    }

    val desktopInk = if (lightWallpaperActive) Color(0xFF101828) else Color.White
    val desktopShadow = if (lightWallpaperActive) Color(0xAAFFFFFF) else Color(0xCC000000)

    val tokens = FluentVisualTokens(
        isDark = isDark,
        accent = accentColor,
        onAccent = onAccent,
        micaBase = (if (isDark) Color(0xFF1A1F29) else Color(0xFFF3F6FC)).copy(alpha = alpha),
        micaElevated = if (isDark) Color(0xFF28303E) else Color(0xFFFFFFFF),
        taskbarBase = (if (isDark) Color(0xFF131822) else Color(0xFFF4F7FD)).copy(
            alpha = (alpha + 0.04f).coerceAtMost(0.95f)
        ),
        glassBorder = if (isDark) Color(0x36FFFFFF) else Color(0x99FFFFFF),
        subtleFill = if (isDark) Color(0x16FFFFFF) else Color(0x120D1A2B),
        cardBorder = if (isDark) Color(0x20FFFFFF) else Color(0x1C0D1A2B),
        inkPrimary = if (isDark) FluentInkDark else FluentInkLight,
        inkSecondary = if (isDark) FluentMutedDark else FluentMutedLight,
        desktopText = desktopInk,
        desktopShadow = desktopShadow,
        glassAlpha = alpha
    )

    // Skala adaptif: patokannya lebar sisi terpendek (sama di potret maupun landscape).
    val density = LocalDensity.current
    val uiScale = (LocalConfiguration.current.smallestScreenWidthDp / DESIGN_WIDTH_DP)
        .coerceIn(MIN_UI_SCALE, 1f)

    CompositionLocalProvider(
        LocalFluentTokens provides tokens,
        LocalDensity provides Density(density.density * uiScale, density.fontScale)
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = FluentTypography,
            content = content
        )
    }
}
