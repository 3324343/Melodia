package com.melodia.player.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import com.melodia.player.PlayerViewModel
import com.melodia.player.data.Lyrics
import com.melodia.player.data.Song
import com.melodia.player.playback.SleepTimer

@Composable
fun NowPlayingScreen(vm: PlayerViewModel, onClose: () -> Unit, onPickFolder: () -> Unit, onImportLrc: () -> Unit) {
    val now by vm.now.collectAsStateWithLifecycle()
    val lyrics by vm.lyrics.collectAsStateWithLifecycle()
    var panel by rememberSaveable { mutableIntStateOf(0) } // 0 = artwork, 1 = lyrics, 2 = queue
    var showSleep by remember { mutableStateOf(false) }
    val sleep by SleepTimer.state.collectAsStateWithLifecycle()
    val song = now.song
    val anim = LocalAnimations.current
    val cs = MaterialTheme.colorScheme
    // The glow cross-fades between songs, but only the draw phase re-runs (no recomposition per frame).
    val glow by animateColorAsState(
        cs.primaryContainer.copy(alpha = 0.55f), tween(if (anim) 600 else 0), label = "glow"
    )
    val surfaceColor = cs.surface

    Surface(Modifier.fillMaxSize(), color = cs.surface) {
        Column(
            Modifier.fillMaxSize()
                .drawBehind { drawRect(Brush.verticalGradient(listOf(glow, surfaceColor))) }
                .systemBarsPadding().padding(horizontal = 24.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.Rounded.KeyboardArrowDown, "Close") }
                Text(
                    if (now.casting) "Casting" else "Now playing",
                    modifier = Modifier.weight(1f), textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.titleMedium
                )
                CastButton(Modifier.size(48.dp))
            }

            Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                AnimatedContent(panel, label = "panel") { p ->
                    when (p) {
                        1 -> LyricsView(vm, lyrics, onPickFolder, onImportLrc)
                        2 -> QueuePanel(vm)
                        else -> SpinningArt(song, now.playing)
                    }
                }
            }

            Text(
                song?.title.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.ExtraBold)
            )
            Text(
                song?.artist.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))

            SeekBar(vm, now.durationMs, now.playing)
            Spacer(Modifier.height(8.dp))

            Row(
                Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconToggleButton(checked = now.shuffle, onCheckedChange = { vm.toggleShuffle() }) {
                    Icon(
                        Icons.Rounded.Shuffle, "Shuffle",
                        tint = if (now.shuffle) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                val prevSrc = remember { MutableInteractionSource() }
                IconButton(
                    onClick = vm::previous, interactionSource = prevSrc,
                    modifier = Modifier.size(56.dp).pressScale(prevSrc, 0.85f)
                ) { Icon(Icons.Rounded.SkipPrevious, "Previous", Modifier.size(36.dp)) }
                // Expressive: the play button morphs between a circle and a squircle.
                val corner by animateDpAsState(
                    if (now.playing) 28.dp else 44.dp,
                    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow), label = "corner"
                )
                val playSrc = remember { MutableInteractionSource() }
                FilledIconButton(
                    onClick = vm::togglePlay,
                    shape = RoundedCornerShape(corner),
                    interactionSource = playSrc,
                    modifier = Modifier.size(88.dp).pressScale(playSrc, 0.92f)
                ) {
                    Crossfade(targetState = now.playing, animationSpec = tween(if (anim) 200 else 0)) { playing ->
                        Icon(
                            if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            "Play/Pause", Modifier.size(44.dp)
                        )
                    }
                }
                val nextSrc = remember { MutableInteractionSource() }
                IconButton(
                    onClick = vm::next, interactionSource = nextSrc,
                    modifier = Modifier.size(56.dp).pressScale(nextSrc, 0.85f)
                ) { Icon(Icons.Rounded.SkipNext, "Next", Modifier.size(36.dp)) }
                IconToggleButton(checked = now.repeat != Player.REPEAT_MODE_OFF, onCheckedChange = { vm.cycleRepeat() }) {
                    Icon(
                        if (now.repeat == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                        "Repeat",
                        tint = if (now.repeat != Player.REPEAT_MODE_OFF) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally)
            ) {
                FilledTonalIconToggleButton(checked = panel == 1, onCheckedChange = { panel = if (it) 1 else 0 }) {
                    Icon(Icons.Rounded.Lyrics, "Lyrics")
                }
                FilledTonalIconToggleButton(checked = panel == 2, onCheckedChange = { panel = if (it) 2 else 0 }) {
                    Icon(Icons.Rounded.QueueMusic, "Queue")
                }
                FilledTonalIconToggleButton(checked = sleep.active, onCheckedChange = { showSleep = true }) {
                    Icon(Icons.Rounded.Bedtime, "Sleep timer")
                }
            }
            if (showSleep) SleepTimerSheet { showSleep = false }
        }
    }
}

@Composable
private fun SpinningArt(song: Song?, playing: Boolean) {
    // A single spring on play/pause instead of rotating a clipped bitmap on every frame.
    val scale by animateFloatAsState(
        if (playing) 1f else 0.86f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
        label = "art-scale"
    )
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val side = minOf(maxWidth, maxHeight)
        Art(
            song,
            Modifier.size(side).graphicsLayer { scaleX = scale; scaleY = scale },
            CookieArtShape
        )
    }
}

/** Wavy progress bar that you can tap or drag to seek. */
@Composable
private fun SeekBar(vm: PlayerViewModel, durationMs: Long, playing: Boolean) {
    val pos by vm.position.collectAsStateWithLifecycle()
    var width by remember { mutableIntStateOf(1) }
    var drag by remember { mutableStateOf<Float?>(null) }
    val frac = if (durationMs > 0) (pos.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    val shown = drag ?: frac

    Column {
        Box(
            Modifier.fillMaxWidth().height(40.dp).onSizeChanged { width = it.width.coerceAtLeast(1) }
                .pointerInput(durationMs) {
                    detectTapGestures { vm.seekTo((it.x / width).coerceIn(0f, 1f).times(durationMs).toLong()) }
                }
                .pointerInput(durationMs) {
                    detectHorizontalDragGestures(
                        onDragStart = { drag = (it.x / width).coerceIn(0f, 1f) },
                        onDragEnd = { drag?.let { f -> vm.seekTo((f * durationMs).toLong()) }; drag = null },
                        onDragCancel = { drag = null },
                    ) { change, _ -> drag = (change.position.x / width).coerceIn(0f, 1f) }
                },
            contentAlignment = Alignment.Center
        ) {
            WavyProgress({ shown }, playing, animate = LocalAnimations.current)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(formatTime((shown * durationMs).toLong()), style = MaterialTheme.typography.labelMedium)
            Text(formatTime(durationMs), style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun LyricsView(vm: PlayerViewModel, lyrics: Lyrics?, onPickFolder: () -> Unit, onImportLrc: () -> Unit) {
    if (lyrics == null || lyrics.lines.isEmpty()) {
        Column(
            Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(Icons.Rounded.Lyrics, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(12.dp))
            Text("No lyrics for this song", style = MaterialTheme.typography.titleMedium)
            Text(
                "No lyrics in the file's tags either. Import an .lrc file, or choose a folder of .lrc files named like your songs.",
                style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
                modifier = Modifier.padding(vertical = 8.dp)
            )
            FilledTonalButton(onClick = onImportLrc) { Text("Import .lrc") }
            OutlinedButton(onClick = onPickFolder) { Text("Choose lyrics folder") }
        }
        return
    }

    val posState = vm.position.collectAsStateWithLifecycle()
    // Only recompose when the highlighted line changes, not on every position tick.
    val idx by remember(lyrics) { derivedStateOf { if (lyrics.synced) lyrics.indexAt(posState.value) else -1 } }
    val state = rememberLazyListState()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val pad = maxHeight / 3
        LaunchedEffect(idx) { if (idx >= 0) state.animateScrollToItem(idx) }
        LazyColumn(state = state, contentPadding = PaddingValues(top = pad, bottom = pad)) {
            itemsIndexed(lyrics.lines) { i, line ->
                val active = i == idx
                val color by animateColorAsState(
                    when {
                        active -> MaterialTheme.colorScheme.primary
                        idx < 0 -> MaterialTheme.colorScheme.onSurface
                        else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
                    }, label = "lyric-color"
                )
                Text(
                    line.text.ifBlank { "♪" },
                    color = color,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = if (active) FontWeight.ExtraBold else FontWeight.SemiBold,
                    modifier = Modifier.fillMaxWidth()
                        .clickable(enabled = lyrics.synced) { vm.seekTo(line.timeMs) }
                        .padding(vertical = 10.dp, horizontal = 4.dp)
                )
            }
        }
    }
}
