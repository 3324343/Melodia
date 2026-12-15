package com.melodia.player.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.melodia.player.data.AlbumColorMode
import com.melodia.player.data.ThemeMode
import com.melodia.player.data.ThemeSettings

val LocalIsDark = staticCompositionLocalOf { false }
val LocalAmoled = staticCompositionLocalOf { false }
val LocalAnimations = staticCompositionLocalOf { true }

/** Corner radii scale with the user's "corner radius" setting (28 = default look). */
fun shapesFor(radius: Int): Shapes {
    val k = radius / 28f
    return Shapes(
        extraSmall = RoundedCornerShape((8 * k).dp),
        small = RoundedCornerShape((14 * k).dp),
        medium = RoundedCornerShape((22 * k).dp),
        large = RoundedCornerShape((30 * k).dp),
        extraLarge = RoundedCornerShape((40 * k).dp),
    )
}

@Composable
fun MelodiaTheme(settings: ThemeSettings, albumSeed: Int?, content: @Composable () -> Unit) {
    val systemDark = isSystemInDarkTheme()
    val dark = when (settings.mode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val amoled = dark && settings.amoled
    val ctx = LocalContext.current
    val wholeAppSeed = if (settings.albumColors == AlbumColorMode.APP) albumSeed else null

    val scheme = remember(dark, amoled, settings.dynamicColor, settings.accentSeed, wholeAppSeed) {
        val base = when {
            wholeAppSeed != null -> schemeFromSeed(wholeAppSeed, dark)
            settings.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
                if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
            else -> schemeFromSeed(settings.accentSeed, dark)
        }
        if (amoled) base.toAmoled() else base
    }
    val shapes = remember(settings.cornerRadius) { shapesFor(settings.cornerRadius) }

    // Status/navigation bar icons must match the chosen theme, not just the system one.
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = view.context.findActivity()?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !dark
            controller.isAppearanceLightNavigationBars = !dark
        }
    }

    CompositionLocalProvider(
        LocalIsDark provides dark,
        LocalAmoled provides amoled,
        LocalAnimations provides settings.animations,
    ) {
        MaterialTheme(colorScheme = scheme, shapes = shapes, content = content)
    }
}

/**
 * Re-colours [content] from the current song's artwork. When [active] is false (or the art has no
 * colour) the surrounding theme is used unchanged. The scheme switches at once; only the background
 * glow cross-fades (in the draw phase), so a song change doesn't re-compose the whole screen per frame.
 */
@Composable
fun AlbumTheme(seed: Int?, active: Boolean, content: @Composable () -> Unit) {
    val dark = LocalIsDark.current
    val amoled = LocalAmoled.current
    val base = MaterialTheme.colorScheme
    val albumScheme = remember(seed, dark, amoled) {
        seed?.let { schemeFromSeed(it, dark).let { s -> if (amoled) s.toAmoled() else s } }
    }
    MaterialTheme(
        colorScheme = if (active && albumScheme != null) albumScheme else base,
        shapes = MaterialTheme.shapes,
        typography = MaterialTheme.typography,
        content = content
    )
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
