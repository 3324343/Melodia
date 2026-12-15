package com.melodia.player.ui

import android.net.Uri
import android.view.ContextThemeWrapper
import androidx.compose.runtime.key
import com.melodia.player.R
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.mediarouter.app.MediaRouteButton
import coil.compose.AsyncImage
import com.google.android.gms.cast.framework.CastButtonFactory

@Composable
fun Art(model: Any?, modifier: Modifier = Modifier, shape: Shape = MaterialTheme.shapes.medium) {
    Box(
        modifier.clip(shape).background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            Icons.Rounded.MusicNote, null,
            tint = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.fillMaxSize(0.4f)
        )
        AsyncImage(
            model = model, contentDescription = null,
            contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()
        )
    }
}

/** Standard Cast button; opens the device picker and starts/stops the Cast session. */
@Composable
fun CastButton(modifier: Modifier = Modifier) {
    val dark = LocalIsDark.current
    key(dark) { // re-create so the icon tint follows the app's light/dark choice
        AndroidView(
            modifier = modifier,
            factory = { ctx ->
                val themed = ContextThemeWrapper(
                    ctx,
                    if (dark) R.style.ThemeOverlay_Melodia_CastDark else R.style.ThemeOverlay_Melodia_CastLight
                )
                MediaRouteButton(themed).also { runCatching { CastButtonFactory.setUpMediaRouteButton(ctx, it) } }
            }
        )
    }
}

fun formatTime(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    val sec = s % 60
    return "${s / 60}:${if (sec < 10) "0" else ""}$sec" // String.format is slow in a list
}

/** Scalloped "cookie" outline used for the album art (expressive-style shape). */
class CookieShape(private val lobes: Int = 9, private val depth: Float = 0.06f) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val path = Path()
        val cx = size.width / 2f
        val cy = size.height / 2f
        val r = min(cx, cy) * (1f - depth)
        val steps = 360
        for (i in 0..steps) {
            val t = (i / steps.toFloat()) * 2f * PI.toFloat()
            val rr = r * (1f + depth * cos(lobes * t))
            val x = cx + rr * cos(t)
            val y = cy + rr * sin(t)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        return Outline.Generic(path)
    }
}

val CookieArtShape = CookieShape(9, 0.06f)

/**
 * Wavy progress bar. [progress] is a lambda so the value is read while drawing (no recomposition
 * every position tick). With [animate] = false the wave is static (used by the mini player so
 * nothing redraws every frame while you scroll the list).
 */
@Composable
fun WavyProgress(
    progress: () -> Float,
    playing: Boolean,
    modifier: Modifier = Modifier,
    height: Dp = 16.dp,
    animate: Boolean = true,
) {
    val color = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.secondaryContainer
    val amp by animateFloatAsState(if (playing) 1f else 0f, label = "wave-amp")
    var phase by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(playing, animate) {
        if (playing && animate) {
            var last = withFrameNanos { it }
            while (true) {
                val t = withFrameNanos { it }
                phase = (phase + (t - last) / 1_000_000_000f * 5f) % (2f * PI.toFloat())
                last = t
            }
        }
    }
    val path = remember { Path() }
    Canvas(modifier.fillMaxWidth().height(height)) {
        val stroke = 4.dp.toPx()
        val a = 3.dp.toPx() * amp
        val wavelength = 28.dp.toPx()
        val cy = size.height / 2f
        val endX = size.width * progress().coerceIn(0f, 1f)
        drawLine(track, Offset(endX, cy), Offset(size.width, cy), stroke, StrokeCap.Round)
        if (endX > 0f) {
            path.reset()
            path.moveTo(0f, cy - a * sin(phase))
            var x = 0f
            while (x < endX) {
                x = min(x + 6f, endX)
                path.lineTo(x, cy + a * sin(2f * PI.toFloat() * x / wavelength - phase))
            }
            drawPath(path, color, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}
