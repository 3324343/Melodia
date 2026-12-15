package com.melodia.player.ui

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.melodia.player.NowState
import com.melodia.player.PlayerViewModel
import com.melodia.player.data.Album
import com.melodia.player.data.FolderTree
import com.melodia.player.data.LibraryIndex
import com.melodia.player.data.Song

internal fun plural(n: Int, one: String, many: String = one + "s") = "$n ${if (n == 1) one else many}"

// ------------------------------------------------------------------ Albums

@Composable
internal fun AlbumsSection(vm: PlayerViewModel, nav: LibraryNav) {
    val index by vm.index.collectAsStateWithLifecycle()
    if (index.albums.isEmpty()) {
        EmptyState("No albums found.", null, {})
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        gridItems(index.albums, key = { it.key }, contentType = { "album" }) { a ->
            AlbumCard(a) { nav.open("album:" + a.key) }
        }
    }
}

@Composable
private fun AlbumCard(a: Album, onClick: () -> Unit) {
    val shape = MaterialTheme.shapes.large
    val src = remember { MutableInteractionSource() }
    Column(
        Modifier.pressScale(src, 0.95f).clip(shape)
            .clickable(interactionSource = src, indication = LocalIndication.current, onClick = onClick)
    ) {
        Art(a.cover, Modifier.fillMaxWidth().aspectRatio(1f), shape)
        Text(
            a.title, maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(top = 8.dp)
        )
        Text(
            listOfNotNull(a.artist, a.year.takeIf { it > 0 }?.toString()).joinToString(" \u2022 "),
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun AlbumRow(a: Album, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Art(a.cover, Modifier.size(52.dp))
        Column(Modifier.padding(start = 14.dp)) {
            Text(a.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
            Text(
                listOfNotNull(a.year.takeIf { it > 0 }?.toString(), plural(a.songs.size, "song")).joinToString(" \u2022 "),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

// ------------------------------------------------------------------ Artists

@Composable
internal fun ArtistsSection(vm: PlayerViewModel, nav: LibraryNav) {
    val index by vm.index.collectAsStateWithLifecycle()
    val albumMode = nav.artistMode == 1
    val list = if (albumMode) index.albumArtists else index.artists

    Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = !albumMode, onClick = { nav.artistMode = 0 }, label = { Text("Artists") })
        FilterChip(selected = albumMode, onClick = { nav.artistMode = 1 }, label = { Text("Album artists") })
    }
    if (list.isEmpty()) {
        EmptyState("No artists found.", null, {})
        return
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 8.dp)) {
        items(list, key = { it.name }, contentType = { "artist" }) { a ->
            Row(
                Modifier.fillMaxWidth()
                    .clickable { nav.open((if (albumMode) "aartist:" else "artist:") + a.name) }
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Art(a.songs.first(), Modifier.size(52.dp), CircleShape)
                Column(Modifier.padding(start = 14.dp)) {
                    Text(a.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                    Text(
                        plural(a.albumCount, "album") + " \u2022 " + plural(a.songs.size, "song"),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

// ------------------------------------------------------------------ Genres

@Composable
internal fun GenresSection(vm: PlayerViewModel, nav: LibraryNav) {
    val index by vm.index.collectAsStateWithLifecycle()
    if (index.genres.isEmpty()) {
        EmptyState("No genres found.", null, {})
        return
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 8.dp)) {
        items(index.genres, key = { it.name }, contentType = { "genre" }) { g ->
            Row(
                Modifier.fillMaxWidth().clickable { nav.open("genre:" + g.name) }
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier.size(52.dp).clip(CircleShape).background(MaterialTheme.colorScheme.tertiaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.MusicNote, null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
                }
                Column(Modifier.padding(start = 14.dp)) {
                    Text(g.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                    Text(
                        plural(g.songs.size, "song"),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

// ------------------------------------------------------------------ Folders

@Composable
internal fun FoldersSection(vm: PlayerViewModel, now: NowState, nav: LibraryNav, onAdd: (Song) -> Unit) {
    val all by vm.allSongs.collectAsStateWithLifecycle()
    val path = nav.folder
    val listing = remember(all, path) { FolderTree.browse(all, path) }
    val subs = listing.first
    val here = listing.second
    val under = remember(all, path) { all.filter { it.folder.startsWith(path) } }
    val onPlay = remember(here) { { s: Song -> vm.play(s, here) } }
    val currentId = now.song?.id
    val playing = now.playing

    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.Folder, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        Text(
            if (path.isEmpty()) "All folders" else path.trimEnd('/'),
            Modifier.weight(1f).padding(start = 8.dp),
            maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge
        )
        if (under.isNotEmpty()) {
            IconButton(onClick = { vm.playSongs(under) }) { Icon(Icons.Rounded.PlayArrow, "Play folder") }
            IconButton(onClick = { vm.playSongs(under, shuffle = true) }) { Icon(Icons.Rounded.Shuffle, "Shuffle folder") }
        }
    }
    if (subs.isEmpty() && here.isEmpty()) {
        EmptyState("No music in this folder.", null, {})
        return
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 8.dp)) {
        if (path.isNotEmpty()) {
            item(key = "up") { FolderLine("..", "Up one level") { nav.folder = FolderTree.parent(path) } }
        }
        items(subs, key = { "f:" + it.path }) { f ->
            FolderLine(f.name, plural(f.songCount, "song")) { nav.folder = f.path }
        }
        items(here, key = { it.id }, contentType = { "song" }) { song ->
            val current = song.id == currentId
            SongRow(song, current, current && playing, onPlay, onAdd)
        }
    }
}

@Composable
private fun FolderLine(name: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            Icons.Rounded.Folder, null, tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(52.dp).padding(10.dp)
        )
        Column(Modifier.padding(start = 14.dp)) {
            Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ------------------------------------------------------------------ Detail pages

private class DetailData(
    val title: String,
    val subtitle: String,
    val songs: List<Song>,
    val albums: List<Album>,
    val cover: Song?,
    val showTrackNo: Boolean,
)

private fun buildDetail(ix: LibraryIndex, kind: String, value: String): DetailData? = when (kind) {
    "album" -> ix.albumByKey[value]?.let { a ->
        val meta = listOfNotNull(a.artist, a.year.takeIf { it > 0 }?.toString(), plural(a.songs.size, "song"))
        DetailData(a.title, meta.joinToString(" \u2022 "), a.songs, emptyList(), a.cover, true)
    }
    "artist" -> ix.artists.firstOrNull { it.name == value }?.let { a ->
        DetailData(
            a.name, plural(a.albumCount, "album") + " \u2022 " + plural(a.songs.size, "song"), a.songs,
            ix.albums.filter { al -> al.songs.any { it.artist == a.name } }, a.songs.first(), false
        )
    }
    "aartist" -> ix.albumArtists.firstOrNull { it.name == value }?.let { a ->
        DetailData(
            a.name, plural(a.albumCount, "album") + " \u2022 " + plural(a.songs.size, "song"), a.songs,
            ix.albums.filter { it.artist == a.name }, a.songs.first(), false
        )
    }
    "genre" -> ix.genres.firstOrNull { it.name == value }?.let { g ->
        DetailData(g.name, plural(g.songs.size, "song"), g.songs, emptyList(), g.songs.first(), false)
    }
    else -> null
}

@Composable
internal fun DetailScreen(vm: PlayerViewModel, now: NowState, entry: String, nav: LibraryNav, onAdd: (Song) -> Unit) {
    val index by vm.index.collectAsStateWithLifecycle()
    val data = remember(index, entry) { buildDetail(index, entry.substringBefore(':'), entry.substringAfter(':')) }
    if (data == null) { // e.g. its folder was just filtered out
        LaunchedEffect(entry) { nav.back() }
        return
    }
    val onPlay = remember(data) { { s: Song -> vm.playSongs(data.songs, start = s) } }
    val currentId = now.song?.id
    val playing = now.playing

    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { nav.back() }) { Icon(Icons.Rounded.ArrowBack, "Back") }
        Text(
            data.title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.titleLarge
        )
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
        item(key = "header") {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                data.cover?.let {
                    Art(it, Modifier.size(112.dp), MaterialTheme.shapes.large)
                    Spacer(Modifier.width(16.dp))
                }
                Column {
                    Text(data.subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { vm.playSongs(data.songs) }) {
                            Icon(Icons.Rounded.PlayArrow, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Play")
                        }
                        FilledTonalButton(onClick = { vm.playSongs(data.songs, shuffle = true) }) {
                            Icon(Icons.Rounded.Shuffle, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Shuffle")
                        }
                    }
                }
            }
        }
        if (data.albums.isNotEmpty()) {
            item(key = "albums-title") { SectionTitle("Albums") }
            items(data.albums, key = { "a:" + it.key }) { a -> AlbumRow(a) { nav.open("album:" + a.key) } }
            item(key = "songs-title") { SectionTitle("All songs") }
        }
        items(data.songs, key = { it.id }, contentType = { "song" }) { song ->
            val current = song.id == currentId
            SongRow(song, current, current && playing, onPlay, onAdd, showTrackNo = data.showTrackNo)
        }
    }
}

@Composable
internal fun SectionTitle(text: String) {
    Text(
        text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp)
    )
}
