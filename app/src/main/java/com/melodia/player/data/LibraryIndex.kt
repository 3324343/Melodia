package com.melodia.player.data

data class Album(
    val key: String,
    val title: String,
    val artist: String,
    val year: Int,
    val songs: List<Song>,
) {
    val cover: Song get() = songs.first()
}

data class Artist(val name: String, val songs: List<Song>, val albumCount: Int)
data class Genre(val name: String, val songs: List<Song>)

/** Everything the Albums / Artists / Genres browsers need, built once per library change. */
class LibraryIndex(
    val albums: List<Album>,
    val artists: List<Artist>,
    val albumArtists: List<Artist>,
    val genres: List<Genre>,
) {
    val albumByKey: Map<String, Album> = albums.associateBy { it.key }

    companion object {
        val EMPTY = LibraryIndex(emptyList(), emptyList(), emptyList(), emptyList())

        private val trackOrder = compareBy<Song>({ it.disc }, { it.track }, { it.title.lowercase() })
        private val albumThenTrack =
            compareBy<Song>({ it.album.lowercase() }, { it.disc }, { it.track }, { it.title.lowercase() })

        fun build(songs: List<Song>): LibraryIndex {
            val byAlbum = LinkedHashMap<String, MutableList<Song>>()
            for (s in songs) byAlbum.getOrPut(s.albumKey) { ArrayList() }.add(s)
            val albums = byAlbum.map { (key, list) ->
                val sorted = list.sortedWith(trackOrder)
                Album(key, sorted.first().album, sorted.first().albumArtist, sorted.maxOf { it.year }, sorted)
            }.sortedBy { it.title.lowercase() }

            fun group(selector: (Song) -> String): List<Artist> {
                val map = LinkedHashMap<String, MutableList<Song>>()
                val names = HashMap<String, String>()
                for (s in songs) {
                    val name = selector(s)
                    val k = name.lowercase()
                    names.putIfAbsent(k, name)
                    map.getOrPut(k) { ArrayList() }.add(s)
                }
                return map.map { (k, list) ->
                    val sorted = list.sortedWith(albumThenTrack)
                    Artist(names.getValue(k), sorted, sorted.map { it.albumKey }.distinct().size)
                }.sortedBy { it.name.lowercase() }
            }

            val genreMap = LinkedHashMap<String, MutableList<Song>>()
            val genreNames = HashMap<String, String>()
            for (s in songs) {
                val k = s.genre.lowercase()
                genreNames.putIfAbsent(k, s.genre)
                genreMap.getOrPut(k) { ArrayList() }.add(s)
            }
            val genres = genreMap.map { (k, list) -> Genre(genreNames.getValue(k), list.sortedWith(albumThenTrack)) }
                .sortedBy { it.name.lowercase() }

            return LibraryIndex(albums, group { it.artist }, group { it.albumArtist }, genres)
        }
    }
}
