package com.melodia.player.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.core.graphics.ColorUtils

private fun hsl(h: Float, s: Float, l: Float): Color {
    val hue = ((h % 360f) + 360f) % 360f
    return Color(ColorUtils.HSLToColor(floatArrayOf(hue, s.coerceIn(0f, 1f), l.coerceIn(0f, 1f))))
}

/**
 * Builds a full Material 3 colour scheme from one seed colour (an accent preset or a colour
 * extracted from album art). Tonal palettes are derived from the seed's hue.
 */
fun schemeFromSeed(seed: Int, dark: Boolean): ColorScheme {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(seed, hsv)
    val h = hsv[0]
    val s = hsv[1].coerceIn(0.35f, 0.90f)
    val sSec = s * 0.35f
    val sTer = s * 0.60f
    val th = h + 60f
    val n = 0.10f // neutral surfaces carry a hint of the seed hue

    return if (!dark) {
        lightColorScheme(
            primary = hsl(h, s, 0.40f), onPrimary = Color.White,
            primaryContainer = hsl(h, s, 0.90f), onPrimaryContainer = hsl(h, s, 0.12f),
            inversePrimary = hsl(h, s, 0.80f),
            secondary = hsl(h, sSec, 0.40f), onSecondary = Color.White,
            secondaryContainer = hsl(h, sSec + 0.05f, 0.90f), onSecondaryContainer = hsl(h, sSec, 0.12f),
            tertiary = hsl(th, sTer, 0.40f), onTertiary = Color.White,
            tertiaryContainer = hsl(th, sTer, 0.90f), onTertiaryContainer = hsl(th, sTer, 0.12f),
            background = hsl(h, n, 0.98f), onBackground = hsl(h, n, 0.10f),
            surface = hsl(h, n, 0.98f), onSurface = hsl(h, n, 0.10f),
            surfaceVariant = hsl(h, n + 0.04f, 0.90f), onSurfaceVariant = hsl(h, n, 0.30f),
            surfaceTint = hsl(h, s, 0.40f),
            inverseSurface = hsl(h, n, 0.20f), inverseOnSurface = hsl(h, n, 0.95f),
            outline = hsl(h, 0.06f, 0.46f), outlineVariant = hsl(h, n, 0.80f),
            surfaceContainerLowest = Color.White,
            surfaceContainerLow = hsl(h, n, 0.96f),
            surfaceContainer = hsl(h, n, 0.94f),
            surfaceContainerHigh = hsl(h, n, 0.92f),
            surfaceContainerHighest = hsl(h, n, 0.90f),
        )
    } else {
        darkColorScheme(
            primary = hsl(h, s, 0.80f), onPrimary = hsl(h, s, 0.20f),
            primaryContainer = hsl(h, s, 0.30f), onPrimaryContainer = hsl(h, s, 0.90f),
            inversePrimary = hsl(h, s, 0.40f),
            secondary = hsl(h, sSec, 0.80f), onSecondary = hsl(h, sSec, 0.20f),
            secondaryContainer = hsl(h, sSec, 0.30f), onSecondaryContainer = hsl(h, sSec, 0.90f),
            tertiary = hsl(th, sTer, 0.80f), onTertiary = hsl(th, sTer, 0.20f),
            tertiaryContainer = hsl(th, sTer, 0.30f), onTertiaryContainer = hsl(th, sTer, 0.90f),
            background = hsl(h, n, 0.07f), onBackground = hsl(h, n, 0.90f),
            surface = hsl(h, n, 0.07f), onSurface = hsl(h, n, 0.90f),
            surfaceVariant = hsl(h, n + 0.04f, 0.26f), onSurfaceVariant = hsl(h, n, 0.78f),
            surfaceTint = hsl(h, s, 0.80f),
            inverseSurface = hsl(h, n, 0.90f), inverseOnSurface = hsl(h, n, 0.20f),
            outline = hsl(h, 0.05f, 0.58f), outlineVariant = hsl(h, n, 0.26f),
            surfaceContainerLowest = hsl(h, n, 0.04f),
            surfaceContainerLow = hsl(h, n, 0.10f),
            surfaceContainer = hsl(h, n, 0.12f),
            surfaceContainerHigh = hsl(h, n, 0.17f),
            surfaceContainerHighest = hsl(h, n, 0.22f),
        )
    }
}

/** True-black surfaces for OLED screens (dark theme only). */
fun ColorScheme.toAmoled(): ColorScheme = copy(
    background = Color.Black,
    surface = Color.Black,
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF080808),
    surfaceContainer = Color(0xFF101010),
    surfaceContainerHigh = Color(0xFF181818),
    surfaceContainerHighest = Color(0xFF202020),
)
