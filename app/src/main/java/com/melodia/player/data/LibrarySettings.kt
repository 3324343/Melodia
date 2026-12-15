package com.melodia.player.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What the library shows. Excluded folders hide the folder and everything inside it. */
data class LibrarySettings(
    val excluded: Set<String> = emptySet(),
    val minSeconds: Int = 20,
    val hideSystemSounds: Boolean = true,
) {
    fun isExcluded(folder: String) = excluded.any { folder.startsWith(it) }

    /** The shortest excluded prefix that hides [folder], or null if it is visible. */
    fun excludedBy(folder: String): String? =
        excluded.filter { folder.startsWith(it) }.minByOrNull { it.length }

    fun accepts(s: Song) =
        s.durationMs >= minSeconds * 1000L &&
            !(hideSystemSounds && s.system) &&
            !isExcluded(s.folder)
}

class LibrarySettingsRepository(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("library", Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<LibrarySettings> = _settings.asStateFlow()

    private fun load() = LibrarySettings(
        excluded = prefs.getStringSet("excluded", emptySet())?.toSet() ?: emptySet(),
        minSeconds = prefs.getInt("minSeconds", 20),
        hideSystemSounds = prefs.getBoolean("hideSystem", true),
    )

    private fun change(f: (LibrarySettings) -> LibrarySettings) {
        val s = f(_settings.value)
        _settings.value = s
        prefs.edit()
            .putStringSet("excluded", HashSet(s.excluded))
            .putInt("minSeconds", s.minSeconds)
            .putBoolean("hideSystem", s.hideSystemSounds)
            .apply()
    }

    fun setFolderIncluded(path: String, included: Boolean) =
        change { it.copy(excluded = if (included) it.excluded - path else it.excluded + path) }

    fun includeAll() = change { it.copy(excluded = emptySet()) }
    fun setMinSeconds(v: Int) = change { it.copy(minSeconds = v) }
    fun setHideSystemSounds(v: Boolean) = change { it.copy(hideSystemSounds = v) }
}

data class FolderRow(val path: String, val label: String, val depth: Int, val songCount: Int)
data class FolderEntry(val name: String, val path: String, val songCount: Int)

object FolderTree {
    fun segment(path: String) = path.trimEnd('/').substringAfterLast('/')

    fun parent(path: String): String {
        val up = path.trimEnd('/').substringBeforeLast('/', "")
        return if (up.isEmpty()) "" else "$up/"
    }

    /** Immediate sub-folders (with song counts) and the songs directly inside [path]. */
    fun browse(songs: List<Song>, path: String): Pair<List<FolderEntry>, List<Song>> {
        val counts = java.util.TreeMap<String, Int>(String.CASE_INSENSITIVE_ORDER)
        val here = ArrayList<Song>()
        for (s in songs) {
            if (!s.folder.startsWith(path)) continue
            val rest = s.folder.substring(path.length)
            if (rest.isEmpty()) here += s
            else {
                val name = rest.substringBefore('/')
                counts[name] = (counts[name] ?: 0) + 1
            }
        }
        return counts.map { (n, c) -> FolderEntry(n, "$path$n/", c) } to here
    }

    /**
     * Flat, indented folder list for the folder-filter screen. Empty pass-through folders are
     * merged ("Android/media/com.app/") so deep paths don't fill the list.
     */
    fun rows(songs: List<Song>): List<FolderRow> {
        val direct = HashMap<String, Int>()
        val subtree = HashMap<String, Int>()
        val children = HashMap<String, java.util.TreeSet<String>>()
        for (s in songs) {
            val f = s.folder
            if (f.isEmpty()) continue
            direct[f] = (direct[f] ?: 0) + 1
            var parent = ""
            var acc = ""
            for (seg in f.split('/').filter { it.isNotEmpty() }) {
                acc += "$seg/"
                subtree[acc] = (subtree[acc] ?: 0) + 1
                children.getOrPut(parent) { java.util.TreeSet(String.CASE_INSENSITIVE_ORDER) }.add(acc)
                parent = acc
            }
        }
        val out = ArrayList<FolderRow>()
        fun emit(start: String, depth: Int) {
            var p = start
            var label = segment(start)
            while ((direct[p] ?: 0) == 0 && (children[p]?.size ?: 0) == 1) {
                p = children.getValue(p).first()
                label += "/" + segment(p)
            }
            out += FolderRow(p, label, depth, subtree[p] ?: 0)
            children[p]?.forEach { emit(it, depth + 1) }
        }
        children[""]?.forEach { emit(it, 0) }
        return out
    }
}
