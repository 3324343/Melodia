package com.melodia.player.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class Playlist(val id: String, val name: String, val songIds: List<Long>)

/** Playlists are stored as a small JSON file in the app's private storage (works fully offline). */
class PlaylistRepository(ctx: Context) {
    private val file = File(ctx.filesDir, "playlists.json")
    private val _all = MutableStateFlow(load())
    val all: StateFlow<List<Playlist>> = _all.asStateFlow()

    fun create(name: String, songIds: List<Long> = emptyList()): String {
        val id = UUID.randomUUID().toString()
        mutate { it + Playlist(id, name.trim().ifBlank { "New playlist" }, songIds.distinct()) }
        return id
    }

    fun rename(id: String, name: String) =
        mutate { list -> list.map { if (it.id == id) it.copy(name = name.trim().ifBlank { it.name }) else it } }

    fun delete(id: String) = mutate { list -> list.filterNot { it.id == id } }

    fun add(id: String, songIds: List<Long>) = mutate { list ->
        list.map { if (it.id == id) it.copy(songIds = (it.songIds + songIds).distinct()) else it }
    }

    fun remove(id: String, songId: Long) = mutate { list ->
        list.map { if (it.id == id) it.copy(songIds = it.songIds - songId) else it }
    }

    @Synchronized
    private fun mutate(f: (List<Playlist>) -> List<Playlist>) {
        _all.value = f(_all.value)
        save()
    }

    private fun load(): List<Playlist> = runCatching {
        val arr = JSONArray(file.readText())
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            val s = o.getJSONArray("songs")
            Playlist(o.getString("id"), o.getString("name"), List(s.length()) { s.getLong(it) })
        }
    }.getOrDefault(emptyList())

    private fun save() {
        runCatching {
            val arr = JSONArray()
            _all.value.forEach { p ->
                arr.put(JSONObject().put("id", p.id).put("name", p.name).put("songs", JSONArray(p.songIds)))
            }
            val tmp = File(file.parentFile, "playlists.json.tmp")
            tmp.writeText(arr.toString())
            tmp.renameTo(file)
        }
    }
}
