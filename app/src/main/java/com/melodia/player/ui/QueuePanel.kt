package com.melodia.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.melodia.player.PlayerViewModel
import kotlinx.coroutines.launch

/**
 * The play queue. Drag the handle to reorder (the order is committed once, when you let go),
 * tap a song to jump to it, tap the cross to remove it. With shuffle on, the list shows the real
 * random play order and reordering is disabled.
 */
@Composable
fun QueuePanel(vm: PlayerViewModel) {
    val queue by vm.queue.collectAsStateWithLifecycle()
    val byId by vm.byId.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val cs = MaterialTheme.colorScheme

    // Local copy of the order so dragging is instant; synced from the player when not dragging.
    var items by remember { mutableStateOf(queue.items) }
    var dragIndex by remember { mutableIntStateOf(-1) }
    var dragFrom by remember { mutableIntStateOf(-1) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    var confirmClear by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val canReorder = !queue.shuffle

    DisposableEffect(Unit) {
        vm.setQueueVisible(true)
        onDispose { vm.setQueueVisible(false) }
    }
    LaunchedEffect(queue.items) { if (dragIndex < 0) items = queue.items }
    // Once, when the queue first arrives: bring the current song into view.
    var scrolledToCurrent by remember { mutableStateOf(false) }
    LaunchedEffect(queue.items) {
        if (!scrolledToCurrent && queue.items.isNotEmpty()) {
            scrolledToCurrent = true
            val cur = queue.items.indexOfFirst { it.key == queue.currentKey }
            if (cur > 1) listState.scrollToItem(cur - 1)
        }
    }

    fun onDragMove() {
        val infos = listState.layoutInfo.visibleItemsInfo
        val info = infos.firstOrNull { it.index == dragIndex } ?: return
        val center = info.offset + info.size / 2f + dragOffset
        val target = infos.firstOrNull {
            it.index != dragIndex && center >= it.offset && center <= it.offset + it.size
        }
        if (target != null) { // swap into the neighbour's slot and keep the item under the finger
            items = items.toMutableList().apply { add(target.index, removeAt(dragIndex)) }
            dragOffset -= (target.offset - info.offset)
            dragIndex = target.index
        }
        val viewportEnd = listState.layoutInfo.viewportEndOffset
        val delta = when {
            center < 80f -> -28f
            center > viewportEnd - 80f -> 28f
            else -> 0f
        }
        if (delta != 0f) scope.launch { dragOffset += listState.scrollBy(delta) } // auto-scroll at the edges
    }

    fun endDrag(commit: Boolean) {
        if (commit) {
            if (dragFrom >= 0 && dragIndex >= 0 && dragIndex != dragFrom) vm.queueMove(dragFrom, dragIndex)
        } else {
            items = queue.items
        }
        dragIndex = -1; dragFrom = -1; dragOffset = 0f
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Queue", style = MaterialTheme.typography.titleMedium)
                Text(
                    plural(items.size, "song"), style = MaterialTheme.typography.labelMedium,
                    color = cs.onSurfaceVariant
                )
            }
            TextButton(onClick = { saving = true }, enabled = items.isNotEmpty()) { Text("Save") }
            TextButton(onClick = { confirmClear = true }, enabled = items.size > 1) { Text("Clear") }
        }
        if (queue.shuffle) {
            Text(
                "Shuffle is on: songs play in this random order. Turn it off to reorder.",
                style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 4.dp)
            )
        }
        if (items.isEmpty()) {
            Box(Modifier.fillMaxSize(), Alignment.Center) {
                Text("Nothing in the queue yet", style = MaterialTheme.typography.bodyLarge)
            }
        } else {
            LazyColumn(state = listState, modifier = Modifier.fillMaxWidth().weight(1f)) {
                itemsIndexed(items, key = { _, e -> e.key }) { index, e ->
                    val dragging = index == dragIndex
                    val current = e.key == queue.currentKey
                    Row(
                        Modifier.fillMaxWidth()
                            .zIndex(if (dragging) 1f else 0f)
                            .graphicsLayer { translationY = if (dragging) dragOffset else 0f }
                            .shadow(if (dragging) 6.dp else 0.dp, MaterialTheme.shapes.medium)
                            .background(
                                when {
                                    dragging -> cs.surfaceContainerHighest
                                    current -> cs.secondaryContainer
                                    else -> Color.Transparent
                                }
                            )
                            .clickable(enabled = dragIndex < 0) { vm.queueJump(e.windowIndex) }
                            .padding(end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (canReorder) {
                            Icon(
                                Icons.Rounded.DragHandle, "Drag to reorder",
                                Modifier
                                    .pointerInput(e.key) {
                                        detectDragGestures(
                                            onDragStart = {
                                                dragIndex = items.indexOfFirst { it.key == e.key }
                                                dragFrom = dragIndex
                                                dragOffset = 0f
                                            },
                                            onDrag = { change, amount ->
                                                change.consume()
                                                dragOffset += amount.y
                                                onDragMove()
                                            },
                                            onDragEnd = { endDrag(true) },
                                            onDragCancel = { endDrag(false) },
                                        )
                                    }
                                    .padding(12.dp).size(24.dp),
                                tint = cs.onSurfaceVariant
                            )
                        } else {
                            Spacer(Modifier.width(12.dp))
                        }
                        Art(byId[e.id], Modifier.size(44.dp))
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 8.dp)) {
                            Text(
                                e.title.ifBlank { "Unknown title" }, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (current) cs.primary else cs.onSurface
                            )
                            Text(
                                e.artist, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { vm.queueRemove(e.windowIndex) }, enabled = dragIndex < 0) {
                            Icon(Icons.Rounded.Close, "Remove from queue")
                        }
                    }
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear the queue?") },
            text = { Text("Everything except the song that is playing now is removed.") },
            confirmButton = { TextButton(onClick = { vm.queueClear(); confirmClear = false }) { Text("Clear") } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } }
        )
    }
    if (saving) {
        NameDialog(
            "Save queue as playlist", "Queue", "Save",
            onConfirm = { name -> vm.saveQueueAsPlaylist(name); saving = false },
            onDismiss = { saving = false }
        )
    }
}
