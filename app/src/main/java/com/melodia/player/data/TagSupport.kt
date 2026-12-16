package com.melodia.player.data

/** File types TagLib can write tags to. (AAC/ADTS, AMR, MKA and 3GP can't hold TagLib-style tags.) */
val TAG_EDITABLE: Set<String> = setOf("mp3", "flac", "m4a", "m4b", "mp4", "ogg", "oga", "opus", "wav")

/**
 * Editable fields, using TagLib's format-independent property names: the same key maps to the right
 * native tag in MP3 (ID3v2), FLAC (Vorbis comments) and M4A (MP4 atoms).
 */
val TAG_FIELDS: List<Pair<String, String>> = listOf(
    "TITLE" to "Title",
    "ARTIST" to "Artist",
    "ALBUM" to "Album",
    "ALBUMARTIST" to "Album artist",
    "GENRE" to "Genre",
    "DATE" to "Year / date",
    "TRACKNUMBER" to "Track (e.g. 3 or 3/12)",
    "DISCNUMBER" to "Disc (e.g. 1 or 1/2)",
    "COMPOSER" to "Composer",
    "COMMENT" to "Comment",
    "LYRICS" to "Lyrics",
)
