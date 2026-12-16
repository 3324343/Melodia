package com.melodia.player.ui

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.melodia.player.NowState
import com.melodia.player.PlayerViewModel
import com.melodia.player.data.Playlist
import com.melodia.player.data.Song

private val transparentItem
    @Composable get() = ListItemDefaults.colors(containerColor = Color.Transparent)

@Composable
fun PlaylistsScreen(vm: PlayerViewModel, now: NowState, openId: String?, onOpen: (String?) -> Unit) {
    val lists by vm.playlists.collectAsStateWithLifecycle()
    val byId by vm.byId.collectAsStateWithLifecycle()
    val open = lists.firstOrNull { it.id == openId }
    var creating by remember { mutableStateOf(false) }

    if (open != null) {
        PlaylistDetail(vm, now, open, byId) { onOpen(null) }
    } else {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Text(
                "Playlists", style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.ExtraBold),
                modifier = Modifier.padding(start = 20.dp, top = 16.dp, end = 20.dp)
            )
            Button(onClick = { creating = true }, modifier = Modifier.padding(16.dp)) {
                Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp)); Text("New playlist")
            }
            if (lists.isEmpty()) {
                Hint("No playlists yet. Create one, then add songs from the Library with the + button.")
            } else {
                LazyColumn(Modifier.fillMaxSize()) {
                    items(lists, key = { it.id }) { pl ->
                        val songs = pl.songIds.mapNotNull { byId[it] }
                        val mins = songs.sumOf { it.durationMs } / 60_000
                        ListItem(
                            headlineContent = { Text(pl.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            supportingContent = { Text("${songs.size} songs • $mins min") },
                            leadingContent = { Art(songs.firstOrNull(), Modifier.size(56.dp)) },
                            trailingContent = {
                                IconButton(onClick = { vm.playPlaylist(pl) }, enabled = songs.isNotEmpty()) {
                                    Icon(Icons.Rounded.PlayArrow, "Play ${pl.name}")
                                }
                            },
                            colors = transparentItem,
                            modifier = Modifier.clickable { onOpen(pl.id) }
                        )
                    }
                }
            }
        }
    }

    if (creating) {
        NameDialog("New playlist", "", "Create",
            onConfirm = { name -> onOpen(vm.createPlaylist(name)); creating = false },
            onDismiss = { creating = false })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlaylistDetail(vm: PlayerViewModel, now: NowState, pl: Playlist, byId: Map<Long, Song>, onBack: () -> Unit) {
    val songs = pl.songIds.mapNotNull { byId[it] }
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.padding(horizontal = 4.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Rounded.ArrowBack, "Back") }
            Text(
                pl.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleLarge
            )
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "More") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Rename") }, onClick = { menu = false; renaming = true })
                    DropdownMenuItem(text = { Text("Delete playlist") }, onClick = { menu = false; deleting = true })
                }
            }
        }
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { vm.playPlaylist(pl) }, enabled = songs.isNotEmpty()) {
                Icon(Icons.Rounded.PlayArrow, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Play")
            }
            FilledTonalButton(onClick = { vm.playPlaylist(pl, shuffle = true) }, enabled = songs.isNotEmpty()) {
                Icon(Icons.Rounded.Shuffle, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Shuffle")
            }
            OutlinedButton(onClick = { picking = true }) {
                Icon(Icons.Rounded.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Add")
            }
        }
        Spacer(Modifier.height(8.dp))
        if (songs.isEmpty()) {
            Hint("This playlist is empty. Tap Add to pick songs.")
        } else {
            LazyColumn(Modifier.fillMaxSize()) {
                items(songs, key = { it.id }) { song ->
                    val current = song.id == now.song?.id
                    ListItem(
                        headlineContent = { Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        supportingContent = { Text(song.artist, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        leadingContent = { Art(song, Modifier.size(52.dp)) },
                        trailingContent = {
                            IconButton(onClick = { vm.removeFromPlaylist(pl.id, song.id) }) {
                                Icon(Icons.Rounded.Close, "Remove from playlist")
                            }
                        },
                        colors = ListItemDefaults.colors(
                            containerColor = if (current) MaterialTheme.colorScheme.secondaryContainer
                            else Color.Transparent
                        ),
                        modifier = Modifier.clickable { vm.playPlaylist(pl, start = song) }
                    )
                }
            }
        }
    }

    if (renaming) NameDialog("Rename playlist", pl.name, "Save",
        onConfirm = { vm.renamePlaylist(pl.id, it); renaming = false }, onDismiss = { renaming = false })
    if (deleting) AlertDialog(
        onDismissRequest = { deleting = false },
        title = { Text("Delete “${pl.name}”?") },
        text = { Text("The songs themselves stay on your device.") },
        confirmButton = { TextButton(onClick = { vm.deletePlaylist(pl.id); deleting = false; onBack() }) { Text("Delete") } },
        dismissButton = { TextButton(onClick = { deleting = false }) { Text("Cancel") } }
    )
    if (picking) SongPicker(
        vm, existing = pl.songIds.toSet(),
        onDone = { vm.addToPlaylist(pl.id, it); picking = false },
        onDismiss = { picking = false }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SongPicker(vm: PlayerViewModel, existing: Set<Long>, onDone: (List<Long>) -> Unit, onDismiss: () -> Unit) {
    val all by vm.allSongs.collectAsStateWithLifecycle()
    var q by remember { mutableStateOf("") }
    val selected: SnapshotStateList<Long> = remember { mutableStateListOf() }
    val shown = remember(all, q, existing) {
        all.filter {
            it.id !in existing &&
                (q.isBlank() || it.title.contains(q, true) || it.artist.contains(q, true))
        }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        OutlinedTextField(
            value = q, onValueChange = { q = it }, singleLine = true,
            placeholder = { Text("Search songs") },
            leadingIcon = { Icon(Icons.Rounded.Search, null) },
            shape = MaterialTheme.shapes.extraLarge,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
        )
        LazyColumn(Modifier.weight(1f, fill = false)) {
            items(shown, key = { it.id }) { s ->
                val checked = s.id in selected
                ListItem(
                    headlineContent = { Text(s.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supportingContent = { Text(s.artist, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingContent = { Checkbox(checked = checked, onCheckedChange = null) },
                    colors = transparentItem,
                    modifier = Modifier.clickable { if (checked) selected.remove(s.id) else selected.add(s.id) }
                )
            }
        }
        Button(
            onClick = { onDone(selected.toList()) },
            enabled = selected.isNotEmpty(),
            modifier = Modifier.fillMaxWidth().padding(16.dp)
        ) { Text("Add ${selected.size} songs") }
    }
}

/** "Add to playlist" dialog used by the Library rows. */
@Composable
fun AddToPlaylistDialog(vm: PlayerViewModel, song: Song, onDismiss: () -> Unit) {
    val lists by vm.playlists.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    var creating by remember { mutableStateOf(false) }

    if (creating) {
        NameDialog("New playlist", "", "Create",
            onConfirm = { name ->
                vm.createPlaylist(name, listOf(song.id))
                Toast.makeText(ctx, "Added to $name", Toast.LENGTH_SHORT).show()
                onDismiss()
            },
            onDismiss = { creating = false })
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        text = {
            LazyColumn {
                item {
                    ListItem(
                        headlineContent = { Text("Edit tags") },
                        leadingContent = { Icon(Icons.Rounded.Edit, null) },
                        colors = transparentItem,
                        modifier = Modifier.clickable {
                            vm.openTagEditor(song)
                            onDismiss()
                        }
                    )
                }
                item {
                    ListItem(
                        headlineContent = { Text("Play next") },
                        leadingContent = { Icon(Icons.Rounded.PlaylistPlay, null) },
                        colors = transparentItem,
                        modifier = Modifier.clickable {
                            vm.playNext(song)
                            Toast.makeText(ctx, "Playing next", Toast.LENGTH_SHORT).show()
                            onDismiss()
                        }
                    )
                }
                item {
                    ListItem(
                        headlineContent = { Text("Add to queue") },
                        leadingContent = { Icon(Icons.Rounded.QueueMusic, null) },
                        colors = transparentItem,
                        modifier = Modifier.clickable {
                            vm.addToQueue(song)
                            Toast.makeText(ctx, "Added to queue", Toast.LENGTH_SHORT).show()
                            onDismiss()
                        }
                    )
                }
                item {
                    ListItem(
                        headlineContent = { Text("New playlist") },
                        leadingContent = { Icon(Icons.Rounded.Add, null) },
                        colors = transparentItem,
                        modifier = Modifier.clickable { creating = true }
                    )
                }
                items(lists, key = { it.id }) { pl ->
                    ListItem(
                        headlineContent = { Text(pl.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        supportingContent = if (song.id in pl.songIds) ({ Text("Already added") }) else null,
                        leadingContent = { Icon(Icons.Rounded.PlaylistAdd, null) },
                        colors = transparentItem,
                        modifier = Modifier.clickable {
                            vm.addToPlaylist(pl.id, listOf(song.id))
                            Toast.makeText(ctx, "Added to ${pl.name}", Toast.LENGTH_SHORT).show()
                            onDismiss()
                        }
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
fun NameDialog(title: String, initial: String, confirm: String, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Name") }) },
        confirmButton = { TextButton(onClick = { onConfirm(name) }, enabled = name.isNotBlank()) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun Hint(text: String) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Top, horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(Icons.Rounded.PlaylistAdd, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(12.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge)
    }
}
