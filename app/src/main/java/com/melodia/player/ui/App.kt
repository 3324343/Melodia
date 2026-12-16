package com.melodia.player.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.melodia.player.NowState
import com.melodia.player.PlayerViewModel
import com.melodia.player.data.AlbumColorMode
import com.melodia.player.data.NavLabels
import com.melodia.player.data.ThemeSettings

@Composable
fun MelodiaApp(
    vm: PlayerViewModel,
    granted: Boolean,
    onRequestPermission: () -> Unit,
    onPickFolder: () -> Unit,
    onImportLrc: () -> Unit,
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var showNow by rememberSaveable { mutableStateOf(false) }
    var openPlaylist by rememberSaveable { mutableStateOf<String?>(null) }
    val libNav = remember { LibraryNav() }
    val now by vm.now.collectAsStateWithLifecycle()
    val theme by vm.theme.collectAsStateWithLifecycle()
    val artSeed by vm.artSeed.collectAsStateWithLifecycle()
    val anim = theme.animations
    val editor by vm.tagEditor.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    LaunchedEffect(Unit) { vm.messages.collect { Toast.makeText(ctx, it, Toast.LENGTH_LONG).show() } }

    BackHandler(enabled = showNow || (tab == 0 && libNav.canGoBack) || (tab == 1 && openPlaylist != null)) {
        when {
            showNow -> showNow = false
            tab == 0 -> libNav.back()
            else -> openPlaylist = null
        }
    }

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            bottomBar = {
                Column {
                    AnimatedVisibility(
                        visible = now.song != null,
                        enter = if (anim) slideInVertically(tween(300)) { it } + fadeIn(tween(200)) else EnterTransition.None,
                        exit = if (anim) slideOutVertically(tween(250)) { it } + fadeOut(tween(150)) else ExitTransition.None,
                    ) { MiniPlayer(vm, now) { showNow = true } }
                    AppNavigationBar(tab, theme) { tab = it }
                }
            }
        ) { pad ->
            AnimatedContent(
                targetState = tab,
                modifier = Modifier.padding(pad).fillMaxSize(),
                transitionSpec = { slideTransition(forward = targetState > initialState, enabled = anim) },
                label = "tabs"
            ) { t ->
                when (t) {
                    0 -> LibraryScreen(vm, now, granted, onRequestPermission, libNav)
                    1 -> PlaylistsScreen(vm, now, openPlaylist) { openPlaylist = it }
                    2 -> EqualizerScreen()
                    3 -> StatsScreen(vm)
                    else -> SettingsScreen(vm) { tab = 0; libNav.showSettings = true }
                }
            }
        }

        AnimatedVisibility(
            visible = showNow,
            enter = if (anim) slideInVertically(tween(380)) { it } + fadeIn(tween(220)) else EnterTransition.None,
            exit = if (anim) slideOutVertically(tween(300)) { it } + fadeOut(tween(200)) else ExitTransition.None,
        ) {
            // "Now Playing" mode re-themes just the player from the album art.
            AlbumTheme(seed = artSeed, active = theme.albumColors == AlbumColorMode.NOW_PLAYING) {
                NowPlayingScreen(vm, onClose = { showNow = false }, onPickFolder, onImportLrc)
            }
        }

        editor?.let { TagEditorDialog(vm, it) }
    }
}

private class NavItem(val label: String, val icon: ImageVector)

@Composable
private fun AppNavigationBar(selected: Int, theme: ThemeSettings, onSelect: (Int) -> Unit) {
    val items = remember {
        listOf(
            NavItem("Library", Icons.Rounded.LibraryMusic),
            NavItem("Playlists", Icons.Rounded.QueueMusic),
            NavItem("Equalizer", Icons.Rounded.Equalizer),
            NavItem("Stats", Icons.Rounded.BarChart),
            NavItem("Settings", Icons.Rounded.Settings),
        )
    }
    val itemsContent: @Composable RowScope.() -> Unit = {
        items.forEachIndexed { i, item ->
            NavigationBarItem(
                selected = selected == i,
                onClick = { onSelect(i) },
                icon = { Icon(item.icon, item.label) },
                label = if (theme.navLabels == NavLabels.HIDDEN) null else ({ Text(item.label) }),
                alwaysShowLabel = theme.navLabels == NavLabels.ALWAYS,
            )
        }
    }
    if (theme.floatingNav) {
        Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp)) {
            NavigationBar(
                modifier = Modifier.clip(MaterialTheme.shapes.extraLarge),
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                windowInsets = WindowInsets(0.dp, 0.dp, 0.dp, 0.dp),
                content = itemsContent
            )
        }
    } else {
        NavigationBar(content = itemsContent)
    }
}

@Composable
private fun MiniPlayer(vm: PlayerViewModel, now: NowState, onOpen: () -> Unit) {
    val song = now.song ?: return
    val pos = vm.position.collectAsStateWithLifecycle() // read inside the draw lambda only
    val src = remember { MutableInteractionSource() }
    val anim = LocalAnimations.current

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = MaterialTheme.shapes.extraLarge,
        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
            .pressScale(src, 0.98f)
            .clip(MaterialTheme.shapes.extraLarge)
            .clickable(interactionSource = src, indication = LocalIndication.current, onClick = onOpen)
    ) {
        Column {
            Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Art(song, Modifier.size(48.dp))
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (now.casting) "Casting \u2022 ${song.artist}" else song.artist,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                FilledIconButton(onClick = vm::togglePlay) {
                    Crossfade(targetState = now.playing, animationSpec = tween(if (anim) 180 else 0)) { playing ->
                        Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Play/Pause")
                    }
                }
                IconButton(onClick = vm::next) { Icon(Icons.Rounded.SkipNext, "Next") }
            }
            WavyProgress(
                progress = {
                    if (now.durationMs > 0) (pos.value.toFloat() / now.durationMs).coerceIn(0f, 1f) else 0f
                },
                playing = now.playing,
                modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp),
                height = 12.dp,
                animate = false
            )
        }
    }
}
