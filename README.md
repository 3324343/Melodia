# Melodia — offline Material 3 Expressive music player (Kotlin / Jetpack Compose)

Features
- Plays local files (MediaStore) with Media3 ExoPlayer, background playback + media notification, gapless.
- Material 3 Expressive UI: expressive theme + motion scheme, wavy seek bar, loading indicator,
  morphing play button, cookie-shaped rotating album art, Material You dynamic colour.
- Synced lyrics (.lrc incl. offset + multi-timestamp): auto-scroll, active-line highlight, tap a line to seek.
  Import an .lrc per song, or pick a folder of .lrc files (matched by file name, "Artist - Title" or title).
- Embedded lyrics: if no .lrc is found, reads lyrics from the file's own tags — MP3 ID3v2 (SYLT synced, USLT plain or
  LRC-text), FLAC / Ogg / Opus Vorbis comments, M4A ©lyr. Lookup order: imported .lrc > lyrics folder > embedded tags.
- Sleep timer (Now Playing > moon button): 5-90 min or "end of track"; fades out over the last 8 s, can be extended
  or cancelled, and runs inside the playback service so it works with the app closed.
- Playlists tab: create / rename / delete, add songs from the Library (+ button) or a multi-select picker,
  remove songs, play or shuffle. Stored privately as JSON, fully offline.
- Library management:
  * Formats: MP3, FLAC, AAC, M4A, OGG, Opus, WAV, AMR, MKA, 3GP (everything MediaStore indexes, not just "music").
  * Browse by Songs / Albums / Artists (track or album artists) / Genres / Folders (real folder tree).
  * Albums are grouped by title + album artist (tag, "Various Artists" for untagged compilations, dominant artist
    otherwise), multi-disc aware, sorted by disc/track.
  * Library settings (gear icon): per-folder include/exclude with sub-folder inheritance, hide ringtones/alarms,
    minimum track length, per-format counts, rescan.
- Modern UI/UX (Settings tab):
  * Material You dynamic colors (wallpaper) on Android 12+, or pick an accent color on older versions.
  * Light / Dark / Auto theme, optional pure-black (AMOLED) dark mode; status-bar icons follow the choice.
  * Album art colors: the dominant color of the current cover themes the Now Playing screen (or the whole app).
  * Adjustable corner radius (0-40 dp) applied across cards, sheets, dialogs and artwork.
  * Navigation bar: label mode (always / selected / hidden) and an optional floating pill bar.
  * Smooth animations: tab / page / section transitions, press-scale micro-interactions, animated play icon,
    mini-player slide-in; one switch (default follows the system "remove animations" setting) turns them off.
- Statistics (Stats tab): listening history recorded by the playback service (works with the app closed and while
  casting). Counts real listening time (not just plays), plays vs skips, top songs/artists/albums/genres,
  daily/monthly charts, when-you-listen habits (hour of day, day of week), sessions, streaks, and comparison with
  the previous period. Ranges: Today / 7 days / 30 days / Year / All time. A "play" = 30 s or half the track.
  Everything is stored locally in SQLite; recording can be switched off and the history cleared.
- Backup & transfer (Stats tab): export listening history as a JSON backup or a CSV for Excel/Sheets, or export a
  stats-summary report (habits, charts, top lists) for the selected range. JSON and CSV files can be imported back:
  duplicates (same song + start time) are skipped; choose Merge or Replace. Streamed, so large histories are fine.
- Powerful playback:
  * Media3 ExoPlayer with background playback (MediaSession, notification, headset buttons) and optional FFmpeg decoders
    (set melodia.ffmpeg=true in gradle.properties; Off / Fallback / Prefer in Settings).
  * Resumes where you left off: queue, position, shuffle and repeat are remembered.
  * Queue (Now Playing > queue button): drag-and-drop reordering, remove, jump, clear, save as playlist; "Play next" and
    "Add to queue" from every song's menu. With shuffle on it shows the real random order.
  * Shuffle and repeat (off / all / one) in any combination.
  * Gapless playback always; optional equal-power crossfade of 1-12 s between tracks (a second player fades out the
    previous track's tail), with an option to keep albums gapless.
- Equalizer: device-adaptive N-band fine-tuning, 12 built-in presets, save/delete your own presets,
  pre-amp, bass boost, virtualizer. Settings persist.
- Cast: standard Cast button. While casting, a tiny token-protected HTTP server (NanoHTTPD) streams the
  local file to the Cast device over your Wi-Fi; queue/position hand over both ways.

Build the APK
(Smoothness tip: the DEBUG build of a Compose app is several times slower than RELEASE. Judge speed on the release APK.)
(For smooth scrolling/animation build the **release** variant: `./gradlew assembleRelease` -> app/build/outputs/apk/release/app-release.apk.
 Debug builds are noticeably laggy with Compose.)
1. Install Android Studio (Narwhal or newer) with JDK 17+.
2. File > Open > this folder. Let Gradle sync (needs internet once, to download dependencies).
3. Run on a device, or Build > Build Bundle(s)/APK(s) > Build APK(s).
   CLI: `gradle wrapper && ./gradlew assembleDebug`
   Output: app/build/outputs/apk/debug/app-debug.apk
4. For a release APK: Build > Generate Signed App Bundle / APK.

Notes
- Not compiled in the authoring environment. Compose Material 3 Expressive APIs are still marked experimental
  and move between releases; if a signature differs, bump/adjust per the compiler message.
- The equalizer acts on this device's audio session only (Cast plays the original audio).
- Cast needs the phone and Cast device on the same Wi-Fi.
- Embedded-lyrics limits: MP3 SYLT only in millisecond format; Ogg comment headers larger than the first page may not parse.
- Sleep-timer fade only applies to local playback (not Cast).
- Add launcher icons (res/mipmap) before publishing.
