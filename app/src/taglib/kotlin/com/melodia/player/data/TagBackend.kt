package com.melodia.player.data

import android.content.Context
import android.net.Uri
import com.kyant.taglib.TagLib

/** TagLib-backed tag access. Property names are TagLib's cross-format ones (TITLE, ARTIST, ALBUM...). */
object TagBackend {
    const val available = true

    /** Every text property in the file, or null if it can't be read. Needs read access only. */
    fun read(ctx: Context, uri: Uri): Map<String, List<String>>? {
        val pfd = ctx.contentResolver.openFileDescriptor(uri, "r") ?: return null
        val fd = pfd.use { it.dup().detachFd() } // TagLib takes ownership of the descriptor it is given
        val metadata = TagLib.getMetadata(fd) ?: return null
        return metadata.propertyMap.mapValues { entry -> entry.value.toList() }
    }

    /**
     * Writes the complete property map back (TagLib replaces the file's properties with this map, so it must
     * start from [read]'s result). Throws SecurityException if Android hasn't granted write access yet.
     */
    fun write(ctx: Context, uri: Uri, properties: Map<String, List<String>>): Boolean {
        val pfd = ctx.contentResolver.openFileDescriptor(uri, "rw") ?: return false
        val fd = pfd.use { it.dup().detachFd() }
        val map = HashMap<String, Array<String>>()
        for ((key, values) in properties) map[key] = values.toTypedArray()
        val result: Any? = TagLib.savePropertyMap(fd, map)
        return result != false
    }
}
