package com.melodia.player

import android.app.Application
import android.os.Build
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.memory.MemoryCache
import com.melodia.player.data.HistoryStore
import com.melodia.player.data.PlaybackSettingsStore
import com.melodia.player.data.SongArtFetcher
import com.melodia.player.data.SongArtKeyer
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

class MelodiaApplication : Application(), ImageLoaderFactory {

    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .components {
            add(SongArtKeyer)
            add(SongArtFetcher.Factory(this@MelodiaApplication))
        }
        .memoryCache { MemoryCache.Builder(this).maxSizePercent(0.20).build() }
        .crossfade(false)
        .build()

    override fun onCreate() {
        super.onCreate()
        HistoryStore.init(this)
        PlaybackSettingsStore.init(this)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                val sw = StringWriter()
                error.printStackTrace(PrintWriter(sw))
                File(filesDir, CRASH_FILE).writeText(
                    "Thread: ${thread.name}\n" +
                        "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), " +
                        "${Build.MANUFACTURER} ${Build.MODEL}\n\n$sw"
                )
            }
            previous?.uncaughtException(thread, error)
        }
    }

    companion object {
        const val CRASH_FILE = "last_crash.txt"
    }
}
