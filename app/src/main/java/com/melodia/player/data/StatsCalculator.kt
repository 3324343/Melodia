package com.melodia.player.data

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

enum class StatsRange(val label: String) {
    TODAY("Today"), WEEK("7 days"), MONTH("30 days"), YEAR("Year"), ALL("All time")
}

data class RankedItem(
    val title: String,
    val subtitle: String,
    val plays: Int,
    val listenedMs: Long,
    /** A song of this item, used to show artwork. */
    val songId: Long,
)

data class ChartBar(val label: String, val valueMs: Long)

data class Stats(
    val range: StatsRange,
    val totalMs: Long,
    /** Listening time in the period just before this one (null for "All time"). */
    val previousMs: Long?,
    val plays: Int,
    val skips: Int,
    val uniqueSongs: Int,
    val uniqueArtists: Int,
    val activeDays: Int,
    val avgPerActiveDayMs: Long,
    val sessions: Int,
    val longestSessionMs: Long,
    val streak: Int,
    val bestStreak: Int,
    val barsTitle: String,
    val bars: List<ChartBar>,
    val hourMs: List<Long>,
    val weekdayMs: List<Long>,
    val topSongs: List<RankedItem>,
    val topArtists: List<RankedItem>,
    val topAlbums: List<RankedItem>,
    val topGenres: List<RankedItem>,
)

object StatsCalculator {
    private const val SESSION_GAP_MS = 30 * 60 * 1000L

    private class Dated(val r: PlayRecord, val z: ZonedDateTime)

    fun compute(range: StatsRange, zone: ZoneId = ZoneId.systemDefault()): Stats {
        val today = LocalDate.now(zone)
        val first: LocalDate? = when (range) {
            StatsRange.TODAY -> today
            StatsRange.WEEK -> today.minusDays(6)
            StatsRange.MONTH -> today.minusDays(29)
            StatsRange.YEAR -> today.minusDays(364)
            StatsRange.ALL -> null
        }
        fun startOf(d: LocalDate) = d.atStartOfDay(zone).toInstant().toEpochMilli()
        val startMs = first?.let { startOf(it) } ?: 0L
        val spanDays = first?.let { ChronoUnit.DAYS.between(it, today) + 1 } ?: 0L
        val prevStartMs = first?.let { startOf(it.minusDays(spanDays)) }

        val loaded = HistoryStore.load(prevStartMs ?: 0L)
        val cur = if (first == null) loaded else loaded.filter { it.startedAt >= startMs }
        val prevMs = if (first == null) null else loaded.filter { it.startedAt < startMs }.sumOf { it.listenedMs }
        val dated = cur.map { Dated(it, java.time.Instant.ofEpochMilli(it.startedAt).atZone(zone)) }
        val locale = Locale.getDefault()

        // ---- headline numbers
        val totalMs = cur.sumOf { it.listenedMs }
        val plays = cur.count { it.counted }
        val skips = cur.size - plays
        val days = dated.map { it.z.toLocalDate() }.toSet()

        // ---- chart for the selected range
        val barsTitle: String
        val bars: List<ChartBar>
        when (range) {
            StatsRange.TODAY -> {
                val h = LongArray(24)
                dated.forEach { h[it.z.hour] += it.r.listenedMs }
                bars = (0..23).map { ChartBar(if (it % 6 == 0) "$it" else "", h[it]) }
                barsTitle = "Listening by hour"
            }
            StatsRange.WEEK, StatsRange.MONTH -> {
                val n = if (range == StatsRange.WEEK) 7 else 30
                val byDay = dated.groupBy { it.z.toLocalDate() }.mapValues { e -> e.value.sumOf { it.r.listenedMs } }
                bars = (n - 1 downTo 0).map { off ->
                    val d = today.minusDays(off.toLong())
                    ChartBar(
                        if (n == 7) d.dayOfWeek.getDisplayName(TextStyle.SHORT, locale) else d.dayOfMonth.toString(),
                        byDay[d] ?: 0L
                    )
                }
                barsTitle = "Daily listening"
            }
            StatsRange.YEAR, StatsRange.ALL -> {
                val nowMonth = YearMonth.from(today)
                val n = if (range == StatsRange.YEAR) 12 else {
                    val firstMonth = dated.minOfOrNull { YearMonth.from(it.z) } ?: nowMonth
                    (ChronoUnit.MONTHS.between(firstMonth, nowMonth).toInt() + 1).coerceIn(1, 24)
                }
                val byMonth = dated.groupBy { YearMonth.from(it.z) }.mapValues { e -> e.value.sumOf { it.r.listenedMs } }
                bars = (n - 1 downTo 0).map { off ->
                    val ym = nowMonth.minusMonths(off.toLong())
                    ChartBar(ym.month.getDisplayName(TextStyle.SHORT, locale), byMonth[ym] ?: 0L)
                }
                barsTitle = "Monthly listening"
            }
        }

        // ---- habits: hour of day / day of week
        val hourMs = LongArray(24)
        val weekdayMs = LongArray(7)
        dated.forEach {
            hourMs[it.z.hour] += it.r.listenedMs
            weekdayMs[it.z.dayOfWeek.value - 1] += it.r.listenedMs
        }

        // ---- sessions (a gap of 30 min or more starts a new one)
        var sessions = 0
        var longest = 0L
        var curSession = 0L
        var lastEnd = Long.MIN_VALUE
        for (r in cur) {
            if (sessions == 0 || r.startedAt - lastEnd > SESSION_GAP_MS) {
                if (sessions > 0) longest = maxOf(longest, curSession)
                sessions++
                curSession = 0L
            }
            curSession += r.listenedMs
            lastEnd = maxOf(lastEnd, r.startedAt + r.listenedMs)
        }
        longest = maxOf(longest, curSession)

        // ---- streaks always use the whole history
        val activeSet = HistoryStore.activeDays().toSet()
        var streak = 0
        var d = if (today in activeSet) today else today.minusDays(1)
        while (d in activeSet) { streak++; d = d.minusDays(1) }
        var best = 0
        var run = 0
        var prev: LocalDate? = null
        for (day in activeSet.sorted()) {
            run = if (prev != null && prev.plusDays(1) == day) run + 1 else 1
            best = maxOf(best, run)
            prev = day
        }

        return Stats(
            range = range,
            totalMs = totalMs,
            previousMs = prevMs,
            plays = plays,
            skips = skips,
            uniqueSongs = cur.map { it.songId }.toSet().size,
            uniqueArtists = cur.map { it.artist.lowercase() }.toSet().size,
            activeDays = days.size,
            avgPerActiveDayMs = if (days.isEmpty()) 0L else totalMs / days.size,
            sessions = sessions,
            longestSessionMs = longest,
            streak = streak,
            bestStreak = best,
            barsTitle = barsTitle,
            bars = bars,
            hourMs = hourMs.toList(),
            weekdayMs = weekdayMs.toList(),
            topSongs = top(cur, { it.songId }) { _, v ->
                val last = v.last()
                RankedItem(last.title.ifBlank { "Unknown title" }, last.artist, v.count { it.counted }, v.sumOf { it.listenedMs }, last.songId)
            },
            topArtists = top(cur, { it.artist.lowercase() }) { _, v ->
                val favourite = v.groupBy { it.songId }.maxByOrNull { it.value.size }?.key ?: 0L
                RankedItem(v.last().artist.ifBlank { UNKNOWN_ARTIST }, plural(v.map { it.songId }.toSet().size, "song"), v.count { it.counted }, v.sumOf { it.listenedMs }, favourite)
            },
            topAlbums = top(cur, { it.album.lowercase() + "\u0000" + it.albumArtist.lowercase() }) { _, v ->
                val last = v.last()
                RankedItem(last.album.ifBlank { UNKNOWN_ALBUM }, last.albumArtist.ifBlank { last.artist }, v.count { it.counted }, v.sumOf { it.listenedMs }, last.songId)
            },
            topGenres = top(cur, { it.genre.lowercase() }, byTime = true) { _, v ->
                RankedItem(v.last().genre.ifBlank { UNKNOWN_GENRE }, "", v.count { it.counted }, v.sumOf { it.listenedMs }, v.last().songId)
            },
        )
    }

    private fun plural(n: Int, one: String) = "$n ${if (n == 1) one else one + "s"}"

    private fun <K> top(
        records: List<PlayRecord>,
        key: (PlayRecord) -> K,
        byTime: Boolean = false,
        make: (K, List<PlayRecord>) -> RankedItem,
    ): List<RankedItem> {
        val items = records.groupBy(key).map { (k, v) -> make(k, v) }.filter { it.plays > 0 }
        val sorted = if (byTime) items.sortedByDescending { it.listenedMs }
        else items.sortedWith(compareByDescending<RankedItem> { it.plays }.thenByDescending { it.listenedMs })
        return sorted.take(10)
    }
}
