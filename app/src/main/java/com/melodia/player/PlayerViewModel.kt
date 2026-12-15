package com.melodia.player

import android.app.Application
import android.content.ComponentName
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.DeviceInfo
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.palette.graphics.Palette
import androidx.media3.session.SessionToken
import com.melodia.player.data.Lyrics
import com.melodia.player.data.LyricsRepository
import com.melodia.player.data.ExportFormat
import com.melodia.player.data.HistoryIo
import com.melodia.player.data.HistoryStore
import com.melodia.player.data.PendingImport
import com.melodia.player.data.PlaybackSettings
import com.melodia.player.data.PlaybackSettingsStore
import com.melodia.player.data.LibraryIndex
import com.melodia.player.data.LibrarySettings
import com.melodia.player.data.LibrarySettingsRepository
import com.melodia.player.data.MusicRepository
import com.melodia.player.data.ThemeSettings
import com.melodia.player.data.ThemeSettingsRepository
import com.melodia.player.data.Playlist
import com.melodia.player.data.PlaylistRepository
import com.melodia.player.data.Song
import com.melodia.player.data.Stats
import com.melodia.player.data.StatsCalculator
import com.melodia.player.data.StatsRange
import com.melodia.player.data.toMediaItem
import com.melodia.player.playback.PlaybackService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class NowState(
    val song: Song? = null,
    val playing: Boolean = false,
    val durationMs: Long = 0L,
    val shuffle: Boolean = false,
    val repeat: Int = Player.REPEAT_MODE_OFF,
    val casting: Boolean = false,
)

/** One row of the play queue. [windowIndex] is its position in the player's own (unshuffled) list. */
data class QueueEntry(val key: String, val windowIndex: Int, val id: Long, val title: String, val artist: String)

/** The queue in *play order* (the real random order when shuffle is on). */
data class QueueState(
    val items: List<QueueEntry> = emptyList(),
    val currentKey: String? = null,
    val shuffle: Boolean = false,
)

class PlayerViewModel(app: Application) : AndroidViewModel(app) {
    private val lyricsRepo = LyricsRepository(app)

    // Library model: everything MediaStore found -> filtered by the user's folder/length filters -> indexed.
    private val settingsRepo = LibrarySettingsRepository(app)
    val settings: StateFlow<LibrarySettings> = settingsRepo.settings
    val rawSongs = MutableStateFlow<List<Song>>(emptyList())
    val allSongs: StateFlow<List<Song>> = combine(rawSongs, settingsRepo.settings) { raw, s ->
        raw.filter { s.accepts(it) }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val index: StateFlow<LibraryIndex> = allSongs
        .map { LibraryIndex.build(it) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, LibraryIndex.EMPTY)

    // ---- appearance ----
    private val themeRepo = ThemeSettingsRepository(app)
    val theme: StateFlow<ThemeSettings> = themeRepo.settings
    fun updateTheme(f: (ThemeSettings) -> ThemeSettings) = themeRepo.update(f)

    // ---- statistics ----
    val statsRange = MutableStateFlow(StatsRange.WEEK)
    val historyEnabled: StateFlow<Boolean> = HistoryStore.enabledFlow
    /** Recomputed (off the main thread) when the range changes or new history is written. */
    val stats: StateFlow<Stats?> = combine(statsRange, HistoryStore.changes) { r, _ -> r }
        .map { StatsCalculator.compute(it) as Stats? }
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setStatsRange(r: StatsRange) { statsRange.value = r }
    fun setHistoryEnabled(on: Boolean) = HistoryStore.setEnabled(on)
    fun clearHistory() = HistoryStore.clear()

    // ---- playback settings ----
    val playbackSettings: StateFlow<PlaybackSettings> = PlaybackSettingsStore.settings
    fun updatePlayback(f: (PlaybackSettings) -> PlaybackSettings) = PlaybackSettingsStore.update(f)

    // ---- queue ----
    val queue = MutableStateFlow(QueueState())

    private var queueVisible = false

    /** The queue list is only built while the queue panel is open (it isn't free with 500 songs). */
    fun setQueueVisible(visible: Boolean) {
        queueVisible = visible
        if (visible) rebuildQueue()
    }

    private fun rebuildQueue() {
        if (!queueVisible) return
        val c = controller ?: return
        val n = c.mediaItemCount
        if (n == 0) { queue.value = QueueState(); return }
        val shuffle = c.shuffleModeEnabled
        val tl = c.currentTimeline

        // Unique key per row: the n-th occurrence of the same song stays "the same row" while it moves.
        val seen = HashMap<String, Int>()
        val keys = Array(n) { i ->
            val id = c.getMediaItemAt(i).mediaId
            val k = seen[id] ?: 0
            seen[id] = k + 1
            "$id#$k"
        }
        val order = ArrayList<Int>(n)
        if (shuffle) { // follow the player's real shuffle order
            var i = tl.getFirstWindowIndex(true)
            while (i != C.INDEX_UNSET && order.size < n) {
                order += i
                i = tl.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, true)
            }
        }
        if (order.size != n) { order.clear(); for (i in 0 until n) order += i }

        queue.value = QueueState(
            items = order.map { i ->
                val item = c.getMediaItemAt(i)
                QueueEntry(
                    keys[i], i, item.mediaId.toLongOrNull() ?: 0L,
                    item.mediaMetadata.title?.toString().orEmpty(),
                    item.mediaMetadata.artist?.toString().orEmpty()
                )
            },
            currentKey = keys.getOrNull(c.currentMediaItemIndex),
            shuffle = shuffle,
        )
    }

    fun queueMove(from: Int, to: Int) { controller?.moveMediaItem(from, to) }
    fun queueRemove(windowIndex: Int) { controller?.removeMediaItem(windowIndex) }
    fun queueJump(windowIndex: Int) { controller?.let { it.seekToDefaultPosition(windowIndex); it.play() } }

    /** Removes everything except the song that is playing. */
    fun queueClear() {
        val c = controller ?: return
        val cur = c.currentMediaItemIndex
        if (cur + 1 < c.mediaItemCount) c.removeMediaItems(cur + 1, c.mediaItemCount)
        if (cur > 0) c.removeMediaItems(0, cur)
    }

    fun playNext(song: Song) {
        val c = controller ?: return
        if (c.mediaItemCount == 0) play(song, listOf(song))
        else c.addMediaItem(c.currentMediaItemIndex + 1, song.toMediaItem())
    }

    fun addToQueue(song: Song) {
        val c = controller ?: return
        if (c.mediaItemCount == 0) play(song, listOf(song)) else c.addMediaItem(song.toMediaItem())
    }

    fun saveQueueAsPlaylist(name: String) {
        val ids = queue.value.items.sortedBy { it.windowIndex }.map { it.id }
        createPlaylist(name, ids)
    }

    // ---- history import / export ----
    /** One-off messages for the UI (toasts). */
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    /** A parsed import file waiting for the user to choose merge or replace. */
    val pendingImport = MutableStateFlow<PendingImport?>(null)

    fun exportHistory(uri: Uri, format: ExportFormat) {
        viewModelScope.launch(Dispatchers.IO) {
            val result = runCatching {
                val out = getApplication<Application>().contentResolver.openOutputStream(uri, "wt")
                    ?: error("Can't open the destination")
                out.use {
                    when (format) {
                        ExportFormat.HISTORY_JSON -> HistoryIo.writeJson(it, HistoryStore.load(0L))
                        ExportFormat.HISTORY_CSV -> HistoryIo.writeCsv(it, HistoryStore.load(0L))
                        ExportFormat.SUMMARY_JSON -> {
                            HistoryIo.writeSummary(it, stats.value ?: StatsCalculator.compute(statsRange.value))
                            -1
                        }
                    }
                }
            }
            messages.tryEmit(
                result.fold(
                    onSuccess = { n -> if (n >= 0) "Exported $n listens" else "Stats summary exported" },
                    onFailure = { "Export failed: ${it.message ?: "unknown error"}" }
                )
            )
        }
    }

    /** Reads the chosen file and shows the merge / replace dialog. Nothing is changed yet. */
    fun prepareImport(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val parsed = runCatching {
                val input = getApplication<Application>().contentResolver.openInputStream(uri)
                    ?: error("Can't open the file")
                input.use { HistoryIo.read(it) }
            }
            val p = parsed.getOrNull()
            when {
                p == null -> messages.tryEmit("Couldn't read that file: ${parsed.exceptionOrNull()?.message ?: "unknown format"}")
                p.isSummary -> messages.tryEmit("That file is a stats summary, which can't be imported. Use a history backup (JSON) or CSV.")
                p.records.isEmpty() -> messages.tryEmit("No listening records found in that file")
                else -> pendingImport.value = PendingImport(p.records, p.skippedRows, HistoryStore.countNew(p.records))
            }
        }
    }

    fun confirmImport(replace: Boolean) {
        val pending = pendingImport.value ?: return
        pendingImport.value = null
        viewModelScope.launch(Dispatchers.IO) {
            val r = runCatching { HistoryStore.importRecords(pending.records, replace) }.getOrNull()
            messages.tryEmit(
                if (r == null) "Import failed"
                else if (replace) "Replaced history with ${r.added} listens"
                else "Imported ${r.added} new listens (${r.duplicates} already existed)"
            )
        }
    }

    fun cancelImport() { pendingImport.value = null }

    /** Dominant colour of the current song's artwork (null = no colourful art). */
    val artSeed = MutableStateFlow<Int?>(null)
    private val seedCache = HashMap<Long, Int>() // albumId -> colour, 0 = none
    private var seedFor: Long? = null
    private var seedJob: Job? = null

    private fun updateArtSeed(song: Song?) {
        if (song == null) { artSeed.value = null; seedFor = null; return }
        if (song.albumId == seedFor) return
        seedFor = song.albumId
        seedJob?.cancel()
        seedCache[song.albumId]?.let { artSeed.value = it.takeIf { c -> c != 0 }; return }
        seedJob = viewModelScope.launch {
            val seed = withContext(Dispatchers.Default) { runCatching { extractSeed(song) }.getOrNull() }
            seedCache[song.albumId] = seed ?: 0
            artSeed.value = seed
        }
    }

    private fun extractSeed(song: Song): Int? {
        val bmp = getApplication<Application>().contentResolver
            .loadThumbnail(song.uri, android.util.Size(160, 160), null)
        val p = Palette.from(bmp).maximumColorCount(16).generate()
        val swatch = p.vibrantSwatch ?: p.lightVibrantSwatch ?: p.darkVibrantSwatch
            ?: p.dominantSwatch ?: p.mutedSwatch ?: return null
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(swatch.rgb, hsv)
        return if (hsv[1] < 0.12f) null else swatch.rgb // grayscale cover -> keep the theme colours
    }
    val query = MutableStateFlow("")
    val loaded = MutableStateFlow(false)
    @OptIn(FlowPreview::class)
    val songs: StateFlow<List<Song>> = combine(allSongs, query.debounce(150)) { list, q ->
        if (q.isBlank()) list else list.filter {
            it.title.contains(q, true) || it.artist.contains(q, true) || it.album.contains(q, true)
        }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val now = MutableStateFlow(NowState())
    val position = MutableStateFlow(0L)
    val lyrics = MutableStateFlow<Lyrics?>(null)

    private var controller: MediaController? = null
    val byId = MutableStateFlow<Map<Long, Song>>(emptyMap())
    private var lyricsFor: Long? = null
    private var lyricsJob: Job? = null

    init {
        val ctx = getApplication<Application>()
        val token = SessionToken(ctx, ComponentName(ctx, PlaybackService::class.java))
        val future = MediaController.Builder(ctx, token).buildAsync()
        future.addListener({
            val c = runCatching { future.get() }.getOrNull() ?: return@addListener
            controller = c
            c.addListener(object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) {
                    sync()
                    if (events.containsAny(
                            Player.EVENT_TIMELINE_CHANGED, Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                            Player.EVENT_REPEAT_MODE_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION
                        )
                    ) rebuildQueue()
                }
            })
            sync()
            rebuildQueue()
        }, ContextCompat.getMainExecutor(ctx))

        viewModelScope.launch {
            while (true) {
                delay(250)
                controller?.takeIf { it.isPlaying }?.let { position.value = it.currentPosition }
            }
        }
    }

    fun refresh() {
        viewModelScope.launch {
            val list = MusicRepository.load(getApplication())
            byId.value = list.associateBy { it.id }
            rawSongs.value = list
            loaded.value = true
            sync()
        }
    }

    private fun sync() {
        val c = controller ?: return
        val song = c.currentMediaItem?.mediaId?.toLongOrNull()?.let { byId.value[it] }
        val dur = c.duration.takeIf { it > 0 } ?: song?.durationMs ?: 0L
        now.value = NowState(
            song = song,
            playing = c.isPlaying,
            durationMs = dur,
            shuffle = c.shuffleModeEnabled,
            repeat = c.repeatMode,
            casting = c.deviceInfo.playbackType == DeviceInfo.PLAYBACK_TYPE_REMOTE,
        )
        position.value = c.currentPosition
        if (song?.id != lyricsFor) loadLyrics(song)
        updateArtSeed(song)
    }

    private fun loadLyrics(song: Song?) {
        lyricsFor = song?.id
        lyricsJob?.cancel()
        lyrics.value = null
        if (song == null) return
        lyricsJob = viewModelScope.launch { lyrics.value = lyricsRepo.load(song) }
    }

    // ---- playback controls ----
    fun play(song: Song, queue: List<Song>) {
        val c = controller ?: return
        val idx = queue.indexOfFirst { it.id == song.id }.coerceAtLeast(0)
        // Sending thousands of items to the player freezes the UI: use a window around the song.
        var from = (idx - 100).coerceAtLeast(0)
        val to = (from + MAX_QUEUE).coerceAtMost(queue.size)
        from = (to - MAX_QUEUE).coerceAtLeast(0)
        val window = queue.subList(from, to)
        viewModelScope.launch {
            val items = withContext(Dispatchers.Default) { window.map { it.toMediaItem() } }
            c.setMediaItems(items, idx - from, 0L)
            c.prepare(); c.play()
        }
    }

    fun shuffleAll() = playSongs(songs.value, shuffle = true)

    /** Play [list] from [start], or shuffled. Big lists are windowed inside [play]. */
    fun playSongs(list: List<Song>, start: Song? = null, shuffle: Boolean = false) {
        if (list.isEmpty()) return
        val c = controller ?: return
        if (start == null) c.shuffleModeEnabled = shuffle
        if (shuffle && start == null) {
            val q = list.shuffled().take(MAX_QUEUE)
            play(q.first(), q)
        } else {
            play(start ?: list.first(), list)
        }
    }

    fun togglePlay() { controller?.let { if (it.isPlaying) it.pause() else it.play() } }
    fun next() { controller?.seekToNextMediaItem() }
    fun previous() { controller?.let { if (it.currentPosition > 3000) it.seekTo(0) else it.seekToPreviousMediaItem() } }
    fun seekTo(ms: Long) { controller?.seekTo(ms); position.value = ms }
    fun toggleShuffle() { controller?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled } }
    fun cycleRepeat() {
        controller?.let {
            it.repeatMode = when (it.repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
        }
    }

    // ---- library filters ----
    fun setFolderIncluded(path: String, included: Boolean) = settingsRepo.setFolderIncluded(path, included)
    fun includeAllFolders() = settingsRepo.includeAll()
    fun setMinSeconds(v: Int) = settingsRepo.setMinSeconds(v)
    fun setHideSystemSounds(v: Boolean) = settingsRepo.setHideSystemSounds(v)

    // ---- playlists ----
    private val playlistRepo = PlaylistRepository(app)
    val playlists: StateFlow<List<Playlist>> = playlistRepo.all

    fun createPlaylist(name: String, songIds: List<Long> = emptyList()): String = playlistRepo.create(name, songIds)
    fun renamePlaylist(id: String, name: String) = playlistRepo.rename(id, name)
    fun deletePlaylist(id: String) = playlistRepo.delete(id)
    fun addToPlaylist(id: String, songIds: List<Long>) = playlistRepo.add(id, songIds)
    fun removeFromPlaylist(id: String, songId: Long) = playlistRepo.remove(id, songId)

    fun playPlaylist(pl: Playlist, start: Song? = null, shuffle: Boolean = false) {
        val map = byId.value
        val list = pl.songIds.mapNotNull { map[it] }.ifEmpty { return }
        val c = controller ?: return
        if (start == null) c.shuffleModeEnabled = shuffle
        play(start ?: if (shuffle) list.random() else list.first(), list)
    }

    // ---- lyrics ----
    fun setLyricsFolder(uri: Uri) {
        lyricsRepo.setFolder(uri)
        lyricsFor = null
        sync()
    }

    fun importLyrics(uri: Uri) {
        val song = now.value.song ?: return
        viewModelScope.launch {
            lyricsRepo.import(song, uri)
            lyrics.value = lyricsRepo.load(song)
        }
    }

    private companion object {
        const val MAX_QUEUE = 500
    }

    override fun onCleared() {
        controller?.release()
        super.onCleared()
    }
}
