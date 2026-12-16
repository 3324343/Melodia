package com.melodia.player.data

import android.content.Context
import android.net.Uri

/** Placeholder used when the build is made without TagLib (melodia.taglib=false). */
object TagBackend {
    const val available = false

    @Suppress("UNUSED_PARAMETER")
    fun read(ctx: Context, uri: Uri): Map<String, List<String>>? = null

    @Suppress("UNUSED_PARAMETER")
    fun write(ctx: Context, uri: Uri, properties: Map<String, List<String>>): Boolean = false
}
