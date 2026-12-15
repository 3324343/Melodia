package com.melodia.player.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.melodia.player.PlayerViewModel
import com.melodia.player.data.FolderRow
import com.melodia.player.data.FolderTree
import com.melodia.player.data.LibrarySettings

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LibrarySettingsScreen(vm: PlayerViewModel, onClose: () -> Unit) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val raw by vm.rawSongs.collectAsStateWithLifecycle()
    val visible by vm.allSongs.collectAsStateWithLifecycle()
    val rows = remember(raw) { FolderTree.rows(raw) }
    val formats = remember(raw) {
        raw.groupingBy { it.format }.eachCount().toList().sortedByDescending { it.second }
    }

    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onClose) { Icon(Icons.Rounded.ArrowBack, "Back") }
        Text("Library settings", style = MaterialTheme.typography.titleLarge)
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Text(
                "Showing ${visible.size} of ${raw.size} tracks",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
            SectionTitle("Formats found")
            FlowRow(
                Modifier.padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (formats.isEmpty()) Text("Nothing scanned yet.", style = MaterialTheme.typography.bodyMedium)
                formats.forEach { (fmt, n) -> AssistChip(onClick = {}, label = { Text("$fmt  $n") }) }
            }
            Text(
                "Supported: MP3, FLAC, AAC, M4A, OGG, Opus, WAV, AMR, MKA, 3GP. " +
                    "Formats Android can't decode (WMA, APE, WavPack, DSD) are skipped.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp)
            )
        }
        item {
            SectionTitle("Filters")
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Hide ringtones, alarms & notifications", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                Switch(checked = settings.hideSystemSounds, onCheckedChange = vm::setHideSystemSounds)
            }
            Text(
                "Hide tracks shorter than", style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp)
            )
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0, 15, 30, 60).forEach { v ->
                    FilterChip(
                        selected = settings.minSeconds == v, onClick = { vm.setMinSeconds(v) },
                        label = { Text(if (v == 0) "Off" else "$v s") }
                    )
                }
            }
        }
        item {
            SectionTitle("Folders to scan")
            Text(
                "Untick a folder to hide it and everything inside it from your library.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
            Row(Modifier.padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = vm::includeAllFolders, enabled = settings.excluded.isNotEmpty()) { Text("Include all") }
                TextButton(onClick = vm::refresh) {
                    Icon(Icons.Rounded.Refresh, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Rescan")
                }
            }
        }
        if (rows.isEmpty()) {
            item { Text("No folders yet.", Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium) }
        }
        items(rows, key = { it.path }) { row -> FolderCheckRow(row, settings) { vm.setFolderIncluded(row.path, it) } }
    }
}

@Composable
private fun FolderCheckRow(row: FolderRow, settings: LibrarySettings, onIncluded: (Boolean) -> Unit) {
    val by = settings.excludedBy(row.path)
    val hiddenByParent = by != null && by != row.path
    val included = by == null
    Row(
        Modifier.fillMaxWidth()
            .clickable(enabled = !hiddenByParent) { onIncluded(!included) }
            .padding(start = (12 + 18 * row.depth.coerceAtMost(6)).dp, end = 16.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = included, onCheckedChange = null, enabled = !hiddenByParent)
        Column(Modifier.padding(start = 10.dp)) {
            Text(row.label, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
            Text(
                if (hiddenByParent) "Hidden by a parent folder" else plural(row.songCount, "track"),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
