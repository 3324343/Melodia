package com.melodia.player.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.melodia.player.PlayerViewModel
import com.melodia.player.data.ChartBar
import com.melodia.player.data.RankedItem
import com.melodia.player.data.Song
import com.melodia.player.data.Stats
import com.melodia.player.data.StatsRange
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

internal fun formatDuration(ms: Long): String {
    val totalMin = ms / 60_000
    val h = totalMin / 60
    return when {
        h > 0 -> "${h}h ${(totalMin % 60).toString().padStart(2, '0')}m"
        totalMin > 0 -> "${totalMin}m"
        else -> "${ms / 1000}s"
    }
}

@Composable
fun StatsScreen(vm: PlayerViewModel) {
    val range by vm.statsRange.collectAsStateWithLifecycle()
    val stats by vm.stats.collectAsStateWithLifecycle()
    val enabled by vm.historyEnabled.collectAsStateWithLifecycle()
    val byId by vm.byId.collectAsStateWithLifecycle()
    var confirmClear by remember { mutableStateOf(false) }

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text(
                "Statistics",
                style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.ExtraBold),
                modifier = Modifier.padding(start = 20.dp, top = 16.dp, end = 20.dp)
            )
        }
        item {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(StatsRange.values().toList()) { r ->
                    FilterChip(selected = r == range, onClick = { vm.setStatsRange(r) }, label = { Text(r.label) })
                }
            }
        }

        val s = stats
        when {
            s == null -> item {
                Box(Modifier.fillMaxWidth().padding(48.dp), Alignment.Center) { CircularProgressIndicator() }
            }
            s.plays + s.skips == 0 -> item { EmptyStats(enabled) }
            else -> {
                item { HeroCard(s) }
                item { TileGrid(s) }
                item { ChartCard(s) }
                item { HabitsCard(s) }
                item { TopSection("Top songs", s.topSongs, byId, MaterialTheme.shapes.medium) }
                item { TopSection("Top artists", s.topArtists, byId, CircleShape) }
                item { TopSection("Top albums", s.topAlbums, byId, MaterialTheme.shapes.medium) }
                item { TopSection("Top genres", s.topGenres, byId, null) }
            }
        }

        item { BackupCard(vm) }
        item {
            PrivacyCard(
                enabled = enabled,
                onToggle = vm::setHistoryEnabled,
                onClear = { confirmClear = true }
            )
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear listening history?") },
            text = { Text("All statistics will be deleted from this device. This can't be undone.") },
            confirmButton = {
                TextButton(onClick = { vm.clearHistory(); confirmClear = false }) { Text("Clear") }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun EmptyStats(enabled: Boolean) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(Icons.Rounded.BarChart, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(16.dp))
        Text(
            if (enabled) "No listening history for this period yet.\nPlay some music and your habits will show up here."
            else "Listening history is turned off.\nTurn it on below to start collecting statistics.",
            style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun HeroCard(s: Stats) {
    val cs = MaterialTheme.colorScheme
    Surface(
        Modifier.padding(horizontal = 16.dp).fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge, color = cs.primaryContainer
    ) {
        Column(Modifier.padding(20.dp)) {
            Text("Time listened", style = MaterialTheme.typography.labelLarge, color = cs.onPrimaryContainer.copy(alpha = 0.8f))
            Text(
                formatDuration(s.totalMs),
                style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.ExtraBold),
                color = cs.onPrimaryContainer
            )
            Text(
                "${s.plays} plays \u2022 ${s.skips} skips \u2022 ${s.activeDays} active ${if (s.activeDays == 1) "day" else "days"}",
                style = MaterialTheme.typography.bodyMedium, color = cs.onPrimaryContainer
            )
            val prev = s.previousMs
            if (prev != null && prev > 0) {
                val pct = ((s.totalMs - prev) * 100.0 / prev).roundToInt()
                Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        if (pct >= 0) Icons.Rounded.TrendingUp else Icons.Rounded.TrendingDown, null,
                        Modifier.size(18.dp), tint = cs.onPrimaryContainer
                    )
                    Text(
                        "  ${abs(pct)}% ${if (pct >= 0) "more" else "less"} than the period before",
                        style = MaterialTheme.typography.labelLarge, color = cs.onPrimaryContainer
                    )
                }
            }
        }
    }
}

@Composable
private fun TileGrid(s: Stats) {
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatTile(Modifier.weight(1f), "${s.uniqueSongs}", "Different songs")
            StatTile(Modifier.weight(1f), "${s.uniqueArtists}", "Different artists")
            StatTile(Modifier.weight(1f), formatDuration(s.avgPerActiveDayMs), "Avg per active day")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatTile(Modifier.weight(1f), "${s.streak} d", "Current streak")
            StatTile(Modifier.weight(1f), "${s.bestStreak} d", "Best streak")
            StatTile(Modifier.weight(1f), "${s.sessions}", "Sessions")
        }
    }
}

@Composable
private fun StatTile(modifier: Modifier, value: String, label: String) {
    Surface(modifier, shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 14.dp)) {
            Text(
                value, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
            )
            Text(
                label, style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ChartCard(s: Stats) {
    Surface(
        Modifier.padding(horizontal = 16.dp).fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(s.barsTitle, style = MaterialTheme.typography.titleMedium)
            val peak = s.bars.maxOfOrNull { it.valueMs } ?: 0L
            Text(
                "Busiest: ${formatDuration(peak)}", style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))
            BarChart(s.bars, 130.dp)
        }
    }
}

@Composable
private fun HabitsCard(s: Stats) {
    if (s.totalMs <= 0L) return
    val locale = Locale.getDefault()
    val peakHour = s.hourMs.withIndex().maxByOrNull { it.value }?.index ?: 0
    val peakDay = s.weekdayMs.withIndex().maxByOrNull { it.value }?.index ?: 0
    val hourText = LocalTime.of(peakHour, 0).format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))
    val dayText = DayOfWeek.of(peakDay + 1).getDisplayName(TextStyle.FULL, locale)

    Surface(
        Modifier.padding(horizontal = 16.dp).fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Column(Modifier.padding(16.dp)) {
            Text("When you listen", style = MaterialTheme.typography.titleMedium)
            Text(
                "Peak hour: $hourText  \u2022  Favourite day: $dayText",
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))
            BarChart(
                s.hourMs.mapIndexed { h, ms -> ChartBar(if (h % 6 == 0) "$h" else "", ms) },
                64.dp, labelStep = 1
            )
            Spacer(Modifier.height(14.dp))
            BarChart(
                s.weekdayMs.mapIndexed { i, ms ->
                    ChartBar(DayOfWeek.of(i + 1).getDisplayName(TextStyle.NARROW, locale), ms)
                },
                64.dp, labelStep = 1
            )
        }
    }
}

/** Simple animated bar chart; the tallest bar is highlighted. */
@Composable
private fun BarChart(bars: List<ChartBar>, height: Dp, labelStep: Int? = null) {
    if (bars.isEmpty()) return
    val cs = MaterialTheme.colorScheme
    val highlight = cs.primary
    val normal = cs.primaryContainer
    val anim = LocalAnimations.current
    val progress = remember(bars) { Animatable(if (anim) 0f else 1f) }
    LaunchedEffect(bars) { if (anim) progress.animateTo(1f, tween(650)) else progress.snapTo(1f) }

    val maxMs = (bars.maxOfOrNull { it.valueMs } ?: 0L).coerceAtLeast(1L)
    val step = labelStep ?: when {
        bars.size <= 12 -> 1
        bars.size <= 24 -> 3
        else -> 5
    }
    Column {
        Canvas(Modifier.fillMaxWidth().height(height)) {
            val n = bars.size
            val slot = size.width / n
            val gap = if (n > 14) 3.dp.toPx() else 8.dp.toPx()
            val barW = (slot - gap).coerceAtLeast(2f)
            val minH = 3.dp.toPx()
            bars.forEachIndexed { i, b ->
                val h = (b.valueMs.toFloat() / maxMs * size.height * progress.value).coerceAtLeast(minH)
                drawRoundRect(
                    color = if (b.valueMs == maxMs) highlight else normal,
                    topLeft = Offset(i * slot + (slot - barW) / 2f, size.height - h),
                    size = Size(barW, h),
                    cornerRadius = CornerRadius(minOf(barW / 2f, 8.dp.toPx()))
                )
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            bars.forEachIndexed { i, b ->
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Text(
                        if (i % step == 0) b.label else "",
                        Modifier.wrapContentWidth(unbounded = true),
                        maxLines = 1, softWrap = false,
                        style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun TopSection(title: String, items: List<RankedItem>, byId: Map<Long, Song>, artShape: Shape?) {
    if (items.isEmpty()) return
    var expanded by remember { mutableStateOf(false) }
    val shown = if (expanded) items else items.take(5)
    val maxMs = items.maxOf { it.listenedMs }.coerceAtLeast(1L)

    Column {
        SectionTitle(title)
        shown.forEachIndexed { i, item ->
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "${i + 1}", Modifier.width(26.dp),
                    style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary
                )
                if (artShape != null) {
                    Art(byId[item.songId], Modifier.size(48.dp), artShape)
                    Spacer(Modifier.width(12.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(item.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                    if (item.subtitle.isNotBlank()) {
                        Text(
                            item.subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    LinearProgressIndicator(
                        progress = { item.listenedMs.toFloat() / maxMs },
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp).height(4.dp)
                    )
                }
                Column(Modifier.padding(start = 12.dp), horizontalAlignment = Alignment.End) {
                    Text("${item.plays}\u00D7", style = MaterialTheme.typography.titleSmall)
                    Text(
                        formatDuration(item.listenedMs), style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        if (items.size > 5) {
            TextButton(onClick = { expanded = !expanded }, Modifier.padding(start = 8.dp)) {
                Text(if (expanded) "Show less" else "Show all ${items.size}")
            }
        }
    }
}

@Composable
private fun PrivacyCard(enabled: Boolean, onToggle: (Boolean) -> Unit, onClear: () -> Unit) {
    Surface(
        Modifier.padding(horizontal = 16.dp).fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text("Record listening history", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "Stored only on this device. Nothing is uploaded.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = enabled, onCheckedChange = onToggle)
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onClear) {
                Icon(Icons.Rounded.Delete, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Clear history")
            }
        }
    }
}
