package com.melodia.player.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.melodia.player.NowState
import com.melodia.player.PlayerViewModel
import com.melodia.player.data.FolderTree
import com.melodia.player.data.Song

const val SECTION_FOLDERS = 4
private data class Page(val depth: Int, val key: String)

private val SECTIONS = listOf("Songs", "Albums", "Artists", "Genres", "Folders")

/** Navigation state of the Library tab (kept above the screen so system Back can drive it). */
class LibraryNav {
    var section by mutableIntStateOf(0)
    var artistMode by mutableIntStateOf(0)          // 0 = track artists, 1 = album artists
    var folder by mutableStateOf("")                // current folder in the Folders section
    var showSettings by mutableStateOf(false)
    /** Detail pages: "album:<key>", "artist:<name>", "aartist:<name>", "genre:<name>". */
    val stack = mutableStateListOf<String>()

    val canGoBack: Boolean
        get() = showSettings || stack.isNotEmpty() || (section == SECTION_FOLDERS && folder.isNotEmpty())

    fun open(entry: String) { stack.add(entry) }

    fun back() {
        when {
            showSettings -> showSettings = false
            stack.isNotEmpty() -> stack.removeAt(stack.lastIndex)
            folder.isNotEmpty() -> folder = FolderTree.parent(folder)
        }
    }
}

@Composable
fun LibraryScreen(
    vm: PlayerViewModel,
    now: NowState,
    granted: Boolean,
    onRequestPermission: () -> Unit,
    nav: LibraryNav,
) {
    var addTo by remember { mutableStateOf<Song?>(null) }
    val onAdd = remember { { s: Song -> addTo = s } }

    val anim = LocalAnimations.current
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        if (!granted) {
            LibraryHeader(onSettings = null)
            EmptyState("Melodia needs access to the music on your device.", "Grant access", onRequestPermission)
        } else {
            val page = when {
                nav.showSettings -> Page(1, "settings")
                nav.stack.isNotEmpty() -> Page(nav.stack.size, "d:" + nav.stack.last())
                else -> Page(0, "root")
            }
            // Pages push in from the right and pop back to the left.
            AnimatedContent(
                targetState = page,
                modifier = Modifier.fillMaxSize(),
                transitionSpec = {
                    slideTransition(forward = targetState.depth > initialState.depth, enabled = anim, fraction = 1)
                },
                label = "library-pages"
            ) { p ->
                Column(Modifier.fillMaxSize()) {
                    when {
                        p.key == "settings" -> LibrarySettingsScreen(vm) { nav.showSettings = false }
                        p.key.startsWith("d:") -> DetailScreen(vm, now, p.key.removePrefix("d:"), nav, onAdd)
                        else -> LibraryRoot(vm, now, nav, onAdd)
                    }
                }
            }
        }
    }

    addTo?.let { AddToPlaylistDialog(vm, it) { addTo = null } }
}

@Composable
private fun LibraryHeader(onSettings: (() -> Unit)?) {
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            "Library", Modifier.weight(1f),
            style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.ExtraBold)
        )
        if (onSettings != null) {
            IconButton(onClick = onSettings) { Icon(Icons.Rounded.Settings, "Library settings") }
        }
    }
}

@Composable
private fun LibraryRoot(vm: PlayerViewModel, now: NowState, nav: LibraryNav, onAdd: (Song) -> Unit) {
    val loaded by vm.loaded.collectAsStateWithLifecycle()

    LibraryHeader(onSettings = { nav.showSettings = true })
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        itemsIndexed(SECTIONS) { i, label ->
            FilterChip(selected = nav.section == i, onClick = { nav.section = i }, label = { Text(label) })
        }
    }
    if (!loaded) {
        Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
        return
    }
    val anim = LocalAnimations.current
    AnimatedContent(
        targetState = nav.section,
        modifier = Modifier.fillMaxSize(),
        transitionSpec = { slideTransition(forward = targetState > initialState, enabled = anim, fraction = 6) },
        label = "library-sections"
    ) { s ->
        Column(Modifier.fillMaxSize()) {
            when (s) {
                0 -> SongsSection(vm, now, onAdd)
                1 -> AlbumsSection(vm, nav)
                2 -> ArtistsSection(vm, nav)
                3 -> GenresSection(vm, nav)
                else -> FoldersSection(vm, now, nav, onAdd)
            }
        }
    }
}

@Composable
private fun SongsSection(vm: PlayerViewModel, now: NowState, onAdd: (Song) -> Unit) {
    val songs by vm.songs.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val currentId = now.song?.id
    val playing = now.playing
    // Stable callback so unchanged rows are skipped when playback state changes.
    val onPlay = remember(songs) { { s: Song -> vm.play(s, songs) } }

    OutlinedTextField(
        value = query, onValueChange = { vm.query.value = it },
        leadingIcon = { Icon(Icons.Rounded.Search, null) },
        placeholder = { Text("Search songs, artists, albums") },
        singleLine = true,
        shape = MaterialTheme.shapes.extraLarge,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
    )
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Button(onClick = vm::shuffleAll, enabled = songs.isNotEmpty()) {
            Icon(Icons.Rounded.Shuffle, null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Shuffle all")
        }
        Spacer(Modifier.weight(1f))
        Text(plural(songs.size, "song"), style = MaterialTheme.typography.labelLarge)
    }
    if (songs.isEmpty()) {
        EmptyState(
            if (query.isBlank()) "No songs found. Check the folder filters in Library settings."
            else "No matches.",
            null, {}
        )
    } else {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 8.dp)) {
            items(songs, key = { it.id }, contentType = { "song" }) { song ->
                val current = song.id == currentId
                SongRow(song, current, current && playing, onPlay, onAdd)
            }
        }
    }
}

/** Plain Row instead of ListItem: fewer layout passes per row, and skippable (Song is stable). */
@Composable
internal fun SongRow(
    song: Song,
    current: Boolean,
    playing: Boolean,
    onPlay: (Song) -> Unit,
    onAdd: (Song) -> Unit,
    showTrackNo: Boolean = false,
) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth()
            .background(if (current) cs.secondaryContainer else Color.Transparent)
            .clickable { onPlay(song) }
            .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (showTrackNo) {
            Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) {
                Text(
                    if (song.track > 0) song.track.toString() else "\u2013",
                    style = MaterialTheme.typography.titleMedium, color = cs.onSurfaceVariant
                )
            }
        } else {
            Art(song, Modifier.size(52.dp))
        }
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
            Text(
                if (showTrackNo) song.artist else song.artist + " \u2022 " + song.album,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            if (current) {
                Icon(if (playing) Icons.Rounded.GraphicEq else Icons.Rounded.Pause, null, tint = cs.primary)
            } else {
                Text(formatTime(song.durationMs), style = MaterialTheme.typography.labelMedium)
            }
            Text(song.format, style = MaterialTheme.typography.labelSmall, color = cs.outline)
        }
        IconButton(onClick = { onAdd(song) }) { Icon(Icons.Rounded.MoreVert, "More actions") }
    }
}

@Composable
internal fun EmptyState(message: String, action: String?, onAction: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(Icons.Rounded.LibraryMusic, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(16.dp))
        Text(message, style = MaterialTheme.typography.bodyLarge)
        if (action != null) {
            Spacer(Modifier.height(16.dp))
            Button(onClick = onAction) { Text(action) }
        }
    }
}
