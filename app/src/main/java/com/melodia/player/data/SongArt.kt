package com.melodia.player.data

import android.content.Context
import android.graphics.drawable.BitmapDrawable
import android.util.Size
import coil.ImageLoader
import coil.decode.DataSource
import coil.fetch.DrawableResult
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.key.Keyer
import coil.request.Options
import coil.size.Dimension
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** Only a few thumbnails are decoded at once, so a fast fling can't flood the CPU and storage. */
private val gate = Semaphore(4)

/**
 * Loads album art with ContentResolver.loadThumbnail (the supported way on Android 10+), at the size
 * the UI actually needs: a 52 dp list row asks for ~150 px instead of decoding a 1000 px bitmap.
 */
class SongArtFetcher(
    private val ctx: Context,
    private val song: Song,
    private val options: Options,
) : Fetcher {
    override suspend fun fetch(): FetchResult? {
        val px = (options.size.width as? Dimension.Pixels)?.px ?: 512
        val side = px.coerceIn(96, 1024)
        val bmp = gate.withPermit {
            runCatching { ctx.contentResolver.loadThumbnail(song.uri, Size(side, side), null) }.getOrNull()
        } ?: return null
        return DrawableResult(
            drawable = BitmapDrawable(ctx.resources, bmp),
            isSampled = true, // lets Coil re-fetch when a bigger version is needed later
            dataSource = DataSource.DISK
        )
    }

    class Factory(private val ctx: Context) : Fetcher.Factory<Song> {
        override fun create(data: Song, options: Options, imageLoader: ImageLoader): Fetcher =
            SongArtFetcher(ctx, data, options)
    }
}

/** One memory-cache entry per album, shared by all its songs. */
object SongArtKeyer : Keyer<Song> {
    override fun key(data: Song, options: Options): String? = "art:${data.albumId}"
}
