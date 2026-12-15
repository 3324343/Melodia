package com.melodia.player.data

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.MediaStore.Audio.Genres
import android.provider.MediaStore.Audio.Media
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

const val UNKNOWN_ARTIST = "Unknown artist"
const val UNKNOWN_ALBUM = "Unknown album"
const val UNKNOWN_GENRE = "Unknown genre"

data class Song(
    val id: Long,
    val title: String,
    val artist: String,
    /** Resolved album artist (tag, or "Various Artists" for compilations, or the track artist). */
    val albumArtist: String,
    val album: String,
    val albumId: Long,
    val track: Int,
    val disc: Int,
    val year: Int,
    val genre: String,
    /** Folder relative to the volume, e.g. "Music/Rock/" (non-primary volumes are prefixed). */
    val folder: String,
    val durationMs: Long,
    val mime: String,
    val fileName: String,
    /** Ringtone / alarm / notification sound. */
    val system: Boolean,
) {
    val uri: Uri get() = ContentUris.withAppendedId(Media.EXTERNAL_CONTENT_URI, id)
    val artUri: Uri
        get() = ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), albumId)
    val format: String get() = fileName.substringAfterLast('.', "").uppercase()
    val albumKey: String get() = album.lowercase() + "\u0000" + albumArtist.lowercase()
}

fun Song.toMediaItem(): MediaItem = MediaItem.Builder()
    .setMediaId(id.toString())
    .setUri(uri)
    .setMimeType(mime) // required so the Cast receiver knows the codec
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setAlbumTitle(album)
            .setAlbumArtist(albumArtist)
            .setGenre(genre)
            .setArtworkUri(artUri)
            .setIsPlayable(true)
            .setIsBrowsable(false)
            .build()
    )
    .build()

/** Containers/codecs ExoPlayer can play natively. Others (WMA, APE, WavPack, DSD...) are skipped. */
object AudioFormats {
    val mimeByExtension: Map<String, String> = linkedMapOf(
        "mp3" to "audio/mpeg",
        "flac" to "audio/flac",
        "aac" to "audio/aac",
        "adts" to "audio/aac",
        "m4a" to "audio/mp4",
        "m4b" to "audio/mp4",
        "mp4" to "audio/mp4",
        "ogg" to "audio/ogg",
        "oga" to "audio/ogg",
        "opus" to "audio/ogg",
        "wav" to "audio/wav",
        "wave" to "audio/wav",
        "amr" to "audio/amr",
        "awb" to "audio/amr-wb",
        "mka" to "audio/x-matroska",
        "3gp" to "audio/3gpp",
        "3ga" to "audio/3gpp",
    )
}

object MusicRepository {

    suspend fun load(ctx: Context): List<Song> = withContext(Dispatchers.IO) { loadBlocking(ctx, null) }

    /** [ids] = only those songs (used to restore the saved queue); null = the whole library. */
    fun loadBlocking(ctx: Context, ids: List<Long>?): List<Song> {
        if (ids != null && ids.isEmpty()) return emptyList()
        val modern = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R // ALBUM_ARTIST / GENRE columns
        val cols = mutableListOf(
            Media._ID, Media.TITLE, Media.ARTIST, Media.ALBUM, Media.ALBUM_ID, Media.DURATION,
            Media.MIME_TYPE, Media.DISPLAY_NAME, Media.TRACK, Media.YEAR,
            Media.RELATIVE_PATH, Media.VOLUME_NAME,
            Media.IS_RINGTONE, Media.IS_NOTIFICATION, Media.IS_ALARM,
        )
        if (modern) { cols += Media.ALBUM_ARTIST; cols += Media.GENRE }
        val legacyGenres: Map<Long, String> = if (modern) emptyMap() else loadLegacyGenres(ctx)

        val out = ArrayList<Song>()
        runCatching {
            // No IS_MUSIC filter: every audio file MediaStore knows about, then filtered by format.
            ctx.contentResolver.query(
                Media.EXTERNAL_CONTENT_URI, cols.toTypedArray(),
                if (ids == null) null else "${Media._ID} IN (${ids.joinToString(",")})", null,
                "${Media.TITLE} COLLATE NOCASE ASC"
            )?.use { c ->
                val iId = c.getColumnIndexOrThrow(Media._ID)
                val iTitle = c.getColumnIndexOrThrow(Media.TITLE)
                val iArtist = c.getColumnIndexOrThrow(Media.ARTIST)
                val iAlbum = c.getColumnIndexOrThrow(Media.ALBUM)
                val iAlbumId = c.getColumnIndexOrThrow(Media.ALBUM_ID)
                val iDur = c.getColumnIndexOrThrow(Media.DURATION)
                val iMime = c.getColumnIndexOrThrow(Media.MIME_TYPE)
                val iName = c.getColumnIndexOrThrow(Media.DISPLAY_NAME)
                val iTrack = c.getColumnIndexOrThrow(Media.TRACK)
                val iYear = c.getColumnIndexOrThrow(Media.YEAR)
                val iRel = c.getColumnIndexOrThrow(Media.RELATIVE_PATH)
                val iVol = c.getColumnIndexOrThrow(Media.VOLUME_NAME)
                val iRing = c.getColumnIndexOrThrow(Media.IS_RINGTONE)
                val iNotif = c.getColumnIndexOrThrow(Media.IS_NOTIFICATION)
                val iAlarm = c.getColumnIndexOrThrow(Media.IS_ALARM)
                val iAA = if (modern) c.getColumnIndex(Media.ALBUM_ARTIST) else -1
                val iGenre = if (modern) c.getColumnIndex(Media.GENRE) else -1

                fun clean(s: String?, fallback: String) =
                    if (s.isNullOrBlank() || s == "<unknown>") fallback else s.trim()

                while (c.moveToNext()) {
                    val fileName = c.getString(iName).orEmpty()
                    val ext = fileName.substringAfterLast('.', "").lowercase()
                    val extMime = AudioFormats.mimeByExtension[ext] ?: continue // unsupported format
                    val id = c.getLong(iId)
                    val rawMime = c.getString(iMime)
                    val mime = if (rawMime != null && rawMime.startsWith("audio/")) rawMime else extMime
                    val trackRaw = c.getInt(iTrack) // disc * 1000 + track
                    val rel = c.getString(iRel).orEmpty()
                    val vol = c.getString(iVol) ?: MediaStore.VOLUME_EXTERNAL_PRIMARY
                    val tagAlbumArtist =
                        if (iAA >= 0) clean(c.getString(iAA), "") else ""
                    val genreRaw = if (iGenre >= 0) c.getString(iGenre) else legacyGenres[id]

                    out += Song(
                        id = id,
                        title = clean(c.getString(iTitle), fileName.substringBeforeLast('.')),
                        artist = clean(c.getString(iArtist), UNKNOWN_ARTIST),
                        albumArtist = tagAlbumArtist,
                        album = clean(c.getString(iAlbum), UNKNOWN_ALBUM),
                        albumId = c.getLong(iAlbumId),
                        track = trackRaw % 1000,
                        disc = trackRaw / 1000,
                        year = c.getInt(iYear),
                        genre = clean(genreRaw, UNKNOWN_GENRE),
                        folder = if (vol == MediaStore.VOLUME_EXTERNAL_PRIMARY) rel else "$vol/$rel",
                        durationMs = c.getLong(iDur),
                        mime = mime,
                        fileName = fileName,
                        system = c.getInt(iRing) != 0 || c.getInt(iNotif) != 0 || c.getInt(iAlarm) != 0,
                    )
                }
            }
        }
        return resolveAlbumArtists(out)
    }

    /**
     * Proper album organisation. An album is identified by (title, album artist), not by title alone:
     *  - the Album Artist tag is used when present;
     *  - otherwise tracks of the same album in the same folder with many different artists are a
     *    compilation -> "Various Artists";
     *  - otherwise the album's dominant artist, so "feat." tracks don't split the album.
     */
    private fun resolveAlbumArtists(list: List<Song>): List<Song> {
        fun groupKey(s: Song) = s.album.lowercase() + "\u0000" + s.folder
        val counts = HashMap<String, HashMap<String, Int>>()
        val names = HashMap<String, String>()
        for (s in list) {
            if (s.albumArtist.isNotBlank() || s.album == UNKNOWN_ALBUM) continue
            val a = s.artist.lowercase()
            names.putIfAbsent(a, s.artist)
            val m = counts.getOrPut(groupKey(s)) { HashMap() }
            m[a] = (m[a] ?: 0) + 1
        }
        val resolved = HashMap<String, String>()
        for ((key, m) in counts) {
            val total = m.values.sum()
            val distinct = m.size
            resolved[key] = when {
                distinct >= 3 || (distinct == 2 && total <= 3) || (distinct >= 2 && distinct.toFloat() / total > 0.5f) ->
                    "Various Artists"
                else -> names[m.maxByOrNull { it.value }!!.key] ?: UNKNOWN_ARTIST
            }
        }
        return list.map { s ->
            val aa = when {
                s.albumArtist.isNotBlank() -> s.albumArtist
                s.album == UNKNOWN_ALBUM -> s.artist
                else -> resolved[groupKey(s)] ?: s.artist
            }
            s.copy(albumArtist = aa)
        }
    }

    /** Android 10 has no GENRE column; read it through the Genres/Members tables instead. */
    private fun loadLegacyGenres(ctx: Context): Map<Long, String> {
        val map = HashMap<Long, String>()
        runCatching {
            ctx.contentResolver.query(
                Genres.EXTERNAL_CONTENT_URI, arrayOf(Genres._ID, Genres.NAME), null, null, null
            )?.use { gc ->
                while (gc.moveToNext()) {
                    val gid = gc.getLong(0)
                    val name = gc.getString(1) ?: continue
                    ctx.contentResolver.query(
                        Genres.Members.getContentUri("external", gid),
                        arrayOf(Genres.Members.AUDIO_ID), null, null, null
                    )?.use { mc -> while (mc.moveToNext()) map[mc.getLong(0)] = name }
                }
            }
        }
        return map
    }
}
