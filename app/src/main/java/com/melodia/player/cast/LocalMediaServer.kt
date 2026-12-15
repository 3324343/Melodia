package com.melodia.player.cast

import android.content.ContentUris
import android.content.Context
import android.net.ConnectivityManager
import android.provider.MediaStore
import fi.iki.elonen.NanoHTTPD
import fi.iki.elonen.NanoHTTPD.IHTTPSession
import fi.iki.elonen.NanoHTTPD.Method
import fi.iki.elonen.NanoHTTPD.Response
import fi.iki.elonen.NanoHTTPD.Response.Status
import fi.iki.elonen.NanoHTTPD.newFixedLengthResponse
import java.net.Inet4Address
import java.util.UUID

/**
 * A Chromecast can't read content:// URIs, so while casting we expose the song files over HTTP
 * on the local network (with Range support). Every URL contains a random per-session token and
 * the server only runs while a Cast session is active.
 */
class LocalMediaServer(private val ctx: Context, private val host: String) : NanoHTTPD(0) {
    private val token = UUID.randomUUID().toString().replace("-", "")

    fun urlFor(id: Long) = "http://$host:$listeningPort/$token/$id"

    override fun serve(session: IHTTPSession): Response {
        if (session.method == Method.OPTIONS) return cors(newFixedLengthResponse(Status.OK, "text/plain", ""))

        val parts = session.uri.trim('/').split('/')
        if (parts.size != 2 || parts[0] != token) return notFound()
        val id = parts[1].toLongOrNull() ?: return notFound()
        val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
        val afd = runCatching { ctx.contentResolver.openAssetFileDescriptor(uri, "r") }.getOrNull()
            ?: return notFound()

        var total = afd.length
        if (total < 0) total = afd.parcelFileDescriptor.statSize
        val mime = ctx.contentResolver.getType(uri) ?: "audio/mpeg"

        var start = 0L
        var end = total - 1
        var partial = false
        val range = session.headers["range"]
        if (range != null && range.startsWith("bytes=")) {
            val spec = range.removePrefix("bytes=").substringBefore(',')
            val s = spec.substringBefore('-')
            val e = spec.substringAfter('-', "")
            if (s.isEmpty()) {
                start = (total - (e.toLongOrNull() ?: 0L)).coerceAtLeast(0)
            } else {
                start = s.toLongOrNull() ?: 0L
                if (e.isNotEmpty()) end = (e.toLongOrNull() ?: end).coerceAtMost(total - 1)
            }
            if (start > end || start >= total) {
                afd.close()
                val r = newFixedLengthResponse(Status.RANGE_NOT_SATISFIABLE, "text/plain", "")
                r.addHeader("Content-Range", "bytes */$total")
                return cors(r)
            }
            partial = true
        }

        val stream = afd.createInputStream()
        var left = start
        while (left > 0) {
            val skipped = stream.skip(left)
            if (skipped <= 0) break
            left -= skipped
        }
        val res = newFixedLengthResponse(
            if (partial) Status.PARTIAL_CONTENT else Status.OK, mime, stream, end - start + 1
        )
        res.addHeader("Accept-Ranges", "bytes")
        if (partial) res.addHeader("Content-Range", "bytes $start-$end/$total")
        return cors(res)
    }

    private fun notFound() = cors(newFixedLengthResponse(Status.NOT_FOUND, "text/plain", "Not found"))

    private fun cors(r: Response): Response {
        r.addHeader("Access-Control-Allow-Origin", "*")
        r.addHeader("Access-Control-Allow-Headers", "Range, Content-Type")
        r.addHeader("Access-Control-Expose-Headers", "Content-Range, Accept-Ranges, Content-Length")
        return r
    }

    companion object {
        fun localIpv4(ctx: Context): String? {
            val cm = ctx.getSystemService(ConnectivityManager::class.java) ?: return null
            val lp = cm.getLinkProperties(cm.activeNetwork ?: return null) ?: return null
            return lp.linkAddresses.map { it.address }
                .firstOrNull { it is Inet4Address && !it.isLoopbackAddress }?.hostAddress
        }
    }
}
