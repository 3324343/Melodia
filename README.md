# Melodia

**An offline-first music player for Android, written in Kotlin with Jetpack Compose and Media3.**

Melodia plays the music already on your phone: no account, no cloud, no ads, no tracking. It combines a
Material You interface with a real audio engine: gapless playback and crossfade, a parametric-style equalizer,
synced lyrics, Chromecast, a tag editor, and detailed listening statistics that never leave your device.

![Platform](https://img.shields.io/badge/platform-Android%2010%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.2-7F52FF?logo=kotlin&logoColor=white)
![Compose](https://img.shields.io/badge/UI-Jetpack%20Compose-4285F4?logo=jetpackcompose&logoColor=white)
![Media3](https://img.shields.io/badge/audio-Media3%20ExoPlayer-FF6F00)

> **Project status:** feature-complete but young. It has been built and debugged iteratively and has not been
> through a broad device-testing pass. Expect rough edges, and please report them. See
> [Known limitations](#known-limitations).

---

## Contents

- [Features](#features)
- [A quick tour](#a-quick-tour)
- [Requirements](#requirements)
- [Build and install](#build-and-install)
- [Build options](#build-options)
- [Continuous integration](#continuous-integration-github-actions)
- [Permissions](#permissions)
- [Where your data lives](#where-your-data-lives)
- [Architecture](#architecture)
- [Project layout](#project-layout)
- [Tech stack](#tech-stack)
- [Troubleshooting](#troubleshooting)
- [Known limitations](#known-limitations)
- [Contributing](#contributing)
- [License](#license)

---

## Features

### Playback

| | |
|---|---|
| **Audio engine** | Media3 ExoPlayer with optional FFmpeg decoders for formats Android can't decode itself |
| **Background playback** | Full `MediaSession`: lock-screen and notification controls, headset and Bluetooth buttons, audio focus, "becoming noisy" pause |
| **Resume** | Remembers your queue, position, shuffle and repeat, so a headset button can continue where you left off |
| **Gapless** | Always on; tracks join seamlessly when the files carry gap information (for example a LAME header in MP3s) |
| **Crossfade** | Optional 1-12 s equal-power crossfade between tracks, with an option to keep albums gapless |
| **Shuffle and repeat** | Shuffle plus repeat off / all / one, in any combination |
| **Queue** | Drag-and-drop reordering, remove, jump to a track, *Play next*, *Add to queue*, clear, save as playlist |
| **Sleep timer** | 5-90 minutes or *end of track*, with a fade-out; keeps working with the app closed |
| **Cast** | Chromecast support; local files are served to the device over your Wi-Fi by a temporary, token-protected server |

### Library

- Reads everything Android has indexed: **MP3, FLAC, AAC, M4A/M4B, OGG, Opus, WAV, AMR, MKA, 3GP**
  (formats ExoPlayer can't play, such as WMA, APE and WavPack, are skipped).
- Browse by **Songs, Albums, Artists, Genres and Folders** (a real folder tree).
- **Proper album grouping:** albums are identified by title *and* album artist, so two different "Greatest Hits"
  never merge. Untagged compilations become "Various Artists", "feat." tracks don't split an album, and multi-disc
  albums sort by disc and track.
- **Folder filtering:** include or exclude folders (exclusions cover sub-folders), hide ringtones/alarms/notifications,
  and hide very short tracks.
- Search, format badges on every row, and a per-format count in the library settings.

### Lyrics

- **Synced lyrics** (`.lrc`, including offsets, multiple timestamps and enhanced word tags) with auto-scroll,
  active-line highlighting and tap-to-seek.
- Lyrics are found in this order: an `.lrc` you imported for the song, then a lyrics folder you chose, then the
  **tags inside the audio file** (ID3 `SYLT`/`USLT`, Vorbis `LYRICS`, MP4 `©lyr`).

### Equalizer

- Band count adapts to your device; 12 built-in presets plus your own saved presets.
- Pre-amp, bass boost and virtualizer; settings persist.

### Playlists and tag editing

- Create, rename and delete playlists; add songs from any song menu or a multi-select picker.
- **Tag editor** (song menu, *Edit tags*), powered by [TagLib](https://taglib.org): title, artist, album, album artist,
  genre, year, track, disc, composer, comment and embedded lyrics in MP3, FLAC and M4A (also Ogg, Opus and WAV).
  Android asks for write permission once per file.

### Statistics

The playback service records how long each track is *actually* played, even with the app closed or while casting.

- Time listened, plays vs skips (a *play* is 30 s or half the track), active days, sessions and streaks.
- Top songs, artists, albums and genres; daily, hourly and monthly charts; "when you listen" habits (hour of day,
  day of week); comparison with the previous period.
- Ranges: Today, 7 days, 30 days, Year, All time.
- **Backup and transfer:** export history as JSON or CSV (opens in Excel/Sheets), or export a stats summary report.
  JSON and CSV files can be imported again (duplicates are skipped; choose *Merge* or *Replace*).
- Recording can be turned off and the history cleared at any time.

### Look and feel

- **Material You** dynamic color (Android 12+), or pick an accent color.
- **Light, dark or automatic** theme, optional pure-black (AMOLED) dark mode.
- **Album-art colors:** the cover's dominant color themes the player, or the whole app.
- Adjustable **corner radius**, configurable **navigation bar** (label mode, floating bar).
- Smooth, switchable animations: page transitions, press feedback, a wavy progress bar, morphing play button.

---

## A quick tour

| Where | What you'll find |
|---|---|
| **Library** tab | Songs / Albums / Artists / Genres / Folders chips; the gear icon opens *Library settings* (folders, filters, formats, rescan) |
| **Song menu** (the three dots) | Edit tags, Play next, Add to queue, Add to playlist |
| **Playlists** tab | Your playlists |
| **Equalizer** tab | Presets, band sliders, pre-amp, bass boost, virtualizer |
| **Stats** tab | Listening statistics, *Backup and transfer*, privacy controls |
| **Settings** tab | Theme, colors, shape, navigation bar, motion, playback (crossfade, resume, FFmpeg) |
| **Now Playing** (tap the mini player) | Seek bar, controls, and buttons for **lyrics**, **queue**, **sleep timer**; the cast button is in the top corner |

---

## Requirements

| | |
|---|---|
| Device | Android 10 (API 29) or newer |
| Build tools | Android Studio (recent), JDK 17+ |
| Gradle / AGP | Gradle 8.14.3, Android Gradle Plugin 8.11.1 |
| Kotlin | 2.2 (with the Compose compiler plugin) |
| SDK | `compileSdk` 36, `targetSdk` 36, `minSdk` 29 |
| Cast | Google Play services, and the phone and the Cast device on the same Wi-Fi |

---

## Build and install

1. **Open** the project folder in Android Studio and let Gradle sync (internet is needed once to download
   dependencies).
2. **Run** it on a device or emulator, or build an APK from the command line.

```bash
# The repository contains gradle-wrapper.properties but not the wrapper JAR. Generate it once:
gradle wrapper

# Debug build (slower, for development)
./gradlew assembleDebug        # -> app/build/outputs/apk/debug/app-debug.apk

# Release build (recommended for normal use)
./gradlew assembleRelease      # -> app/build/outputs/apk/release/app-release.apk
```

> **Use the release build to judge performance.** A debug build of a Compose app is several times slower than a
> release build. The release type has R8 shrinking enabled and is signed with the debug key so it installs without
> creating a keystore. If R8 fails or runs out of memory, set `isMinifyEnabled = false` in `app/build.gradle.kts`;
> it will still be much faster than debug.

For a Play Store or public release, create your own signing configuration instead of the debug key.

---

## Build options

Two optional native libraries are controlled by flags in `gradle.properties`.

| Property | Default | Purpose |
|---|---|---|
| `melodia.taglib` | `true` | Include [TagLib for Android](https://github.com/Kyant0/taglib) (`io.github.kyant0:taglib`) for the tag editor. Set to `false` to build without it; the tag editor then reports that it is unavailable. |
| `melodia.taglibVersion` | `1.0.+` | Version of the TagLib dependency. |
| `melodia.ffmpeg` | `false` | Include the optional FFmpeg audio decoders (Jellyfin's Media3 build, `org.jellyfin.media3:media3-ffmpeg-decoder`). |
| `melodia.ffmpegVersion` | `1.8.0+1` | Must match your Media3 version exactly. |

Notes:

- Media3 publishes **no official prebuilt FFmpeg artifact**, which is why FFmpeg is opt-in. When it is on, *Settings >
  Playback > FFmpeg decoders* can be set to *Off*, *Fallback* (only for audio Android can't decode) or *Prefer*.
  If the library is missing or mismatched, the player falls back to the platform decoders instead of crashing.
- FFmpeg helps with audio **inside containers ExoPlayer can already open** (for example ALAC in M4A). It does not
  add support for container formats such as WMA or APE.
- Switching `melodia.taglib` swaps a source set (`app/src/taglib` vs `app/src/notaglib`), so the project always
  compiles either way.

---

## Continuous integration (GitHub Actions)

`.github/workflows/build-apk.yml` builds the app on GitHub's servers, so you get an installable APK without opening
Android Studio.

![Build APK](https://github.com/OWNER/REPO/actions/workflows/build-apk.yml/badge.svg)
<!-- Replace OWNER/REPO with your repository to make the badge work. -->

### What runs when

| Trigger | What happens |
|---|---|
| Push to `main` / `master`, or a pull request | Builds the **debug** APK and uploads it as a workflow artifact |
| Push a tag like `v1.2.0` | Builds the **release** APK and publishes it, with a `SHA256SUMS.txt`, as a GitHub Release (a tag with a `-`, such as `v1.2.0-beta1`, is marked as a pre-release) |
| *Actions > Build APK > Run workflow* | Choose **debug**, **release** or **both**, and whether to include TagLib and FFmpeg |

Download debug builds from the run's **Artifacts** section (kept for 30 days). Each run also prints the APK sizes and
checksums in its summary. The version name comes from the tag (`v1.2.0` becomes `1.2.0`) and the version code is the
run number, so every build can update the previous one.

```bash
git tag v1.0.0
git push origin v1.0.0     # builds and publishes the release
```

### Signing releases with your own key

Without any setup the release APK is signed with the **debug key** (the log shows a warning). That is fine for
testing, but an app signed that way can't be updated by a build signed with a different key. For real releases, create
a keystore once:

```bash
keytool -genkeypair -v -keystore melodia-release.jks -alias melodia \
        -keyalg RSA -keysize 2048 -validity 10000
base64 -w0 melodia-release.jks      # macOS: base64 -i melodia-release.jks
```

Then add four **repository secrets** (*Settings > Secrets and variables > Actions*):

| Secret | Value |
|---|---|
| `KEYSTORE_BASE64` | the base64 text printed above |
| `KEYSTORE_PASSWORD` | the keystore password |
| `KEY_ALIAS` | `melodia` (or the alias you chose) |
| `KEY_PASSWORD` | the key password |

Keep a safe backup of the `.jks` file and its passwords: if you lose them, nobody can install an update over your
app. Never commit the keystore (`.gitignore` already excludes `*.jks`). Secrets are not available to pull requests
from forks, so those builds only produce debug APKs.

To sign a release on your own machine, set `MELODIA_KEYSTORE`, `MELODIA_KEYSTORE_PASSWORD`, `MELODIA_KEY_ALIAS` and
`MELODIA_KEY_PASSWORD` in the environment (or the matching `melodia.*` Gradle properties) and run
`./gradlew assembleRelease`.

### Notes

- The workflow installs Gradle 8.14.3 itself, so it works even though the repository has no Gradle wrapper JAR.
  You can generate and commit one with `gradle wrapper` if you prefer.
- If the TagLib dependency can't be resolved, run the workflow manually with **Include TagLib** switched off, or set
  `melodia.taglib=false` in `gradle.properties`.
- When a build fails, the **build-reports** artifact contains Gradle's reports, and the `e:` lines in the log show the
  Kotlin compile errors.

---

## Permissions

| Permission | Why |
|---|---|
| `READ_MEDIA_AUDIO` (Android 13+), `READ_EXTERNAL_STORAGE` (up to Android 12) | Read your music library |
| `POST_NOTIFICATIONS` | Media notification on Android 13+ |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK` | Background playback |
| `WAKE_LOCK` | Keep the CPU awake while playing (required by ExoPlayer's wake mode) |
| `MODIFY_AUDIO_SETTINGS` | Equalizer and audio effects |
| `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`, `CHANGE_WIFI_MULTICAST_STATE` | **Casting only**: discover Cast devices and serve files on your local network |

Melodia has no accounts, analytics or advertising. The network permissions are used only for local-network casting.
Editing tags additionally uses Android's per-file write-access prompt; no broad storage permission is requested.

---

## Where your data lives

Everything is stored privately on the device.

| Data | Location |
|---|---|
| Listening history | SQLite database `history.db` |
| Playlists | `playlists.json` in the app's files directory |
| Imported lyrics | `lyrics/` in the app's files directory |
| Settings (theme, library, playback, equalizer), saved queue | `SharedPreferences` |
| Last crash report | `last_crash.txt`; shown in a dialog on the next launch, with a *Copy* button |

Uninstalling the app removes all of it. Use *Stats > Backup and transfer > Export* first if you want to keep your
history.

---

## Architecture

Melodia is a single-module app. The UI talks to the player through a `MediaController`, exactly like any other
media client, so playback survives the activity being closed.

```mermaid
flowchart LR
    UI["Compose UI<br/>(ui/)"] <--> VM["PlayerViewModel"]
    VM <-->|MediaController| SVC

    subgraph SVC["PlaybackService (MediaSessionService)"]
        EXO["ExoPlayer<br/>(local, gapless)"]
        CAST["CastPlayer<br/>(when casting)"]
        XF["CrossfadeManager<br/>(second 'tail' player)"]
        TRK["ListeningTracker"]
        EQ["EqualizerManager"]
    end

    EXO --- XF
    EXO --- EQ
    SVC --> HIST[("HistoryStore<br/>SQLite")]
    CAST --> SRV["LocalMediaServer<br/>(NanoHTTPD)"]

    MS[("MediaStore")] --> REPO["MusicRepository"] --> VM
    VM --> IDX["LibraryIndex<br/>albums / artists / genres"]
```

Key ideas:

- **One session player.** The `MediaSession` is bound to a single player at a time: ExoPlayer locally, `CastPlayer`
  while casting. The service moves the queue and position between them when a Cast session starts or ends.
- **Crossfade without breaking the session.** A second ExoPlayer pre-loads the tail of the current track. When the
  fade starts, it plays that tail (fading out) while the main player jumps to the next track (fading in), using
  equal-power curves. The session, notification, queue and statistics only ever see the main player. If the tail isn't
  ready in time, the transition is simply the normal gapless one.
- **Cast needs HTTP.** A Chromecast can't read `content://` URIs, so while casting the service starts a small
  NanoHTTPD server (random per-session token, range requests, CORS) and hands the device an `http://` URL.
- **Library pipeline.** `MediaStore` -> `MusicRepository` (format filter, album-artist resolution) -> user filters ->
  `LibraryIndex` (albums, artists, genres), all computed off the main thread.
- **Statistics are measured, not inferred.** `ListeningTracker` accumulates real playing time per track and updates
  one SQLite row in place as it grows, so one listen is always one record, even across pauses.
- **Album art** is loaded through a custom Coil fetcher that asks MediaStore for a thumbnail of the size the UI needs,
  with limited parallelism, and caches per album.
- **Theming** is built from stable Material 3 APIs plus a seed-colour scheme generator (used for accent presets and
  album-art colors), so it does not depend on experimental "Expressive" components.

---

## Project layout

```text
app/src/main/java/com/melodia/player/
├── MainActivity.kt, MelodiaApplication.kt, PlayerViewModel.kt
├── audio/        EqualizerManager
├── cast/         CastOptionsProvider, LocalMediaServer
├── data/         Music (MediaStore + models), LibraryIndex, LibrarySettings, Lyrics, EmbeddedLyrics,
│                 Playlists, History, HistoryIo, StatsCalculator, ThemeSettings, PlaybackSettings,
│                 SongArt, TagSupport
├── playback/     PlaybackService, CrossfadeManager, ListeningTracker, SleepTimer
└── ui/           App (shell + navigation), Library, Browse, NowPlaying, QueuePanel, Playlists,
                  EqualizerScreen, StatsScreen, HistoryBackup, SettingsScreen, LibrarySettingsScreen,
                  TagEditor, Theme, ColorSchemes, Motion, Common

app/src/taglib/      TagBackend backed by TagLib        (used when melodia.taglib=true)
app/src/notaglib/    TagBackend stub with the same API  (used when melodia.taglib=false)
```

---

## Tech stack

- **Language / UI:** Kotlin, Jetpack Compose, Material 3, Navigation by hand (state hoisted in `MelodiaApp`)
- **Audio:** AndroidX Media3 (`exoplayer`, `session`, `cast`), Android `audiofx` (Equalizer, BassBoost, Virtualizer,
  LoudnessEnhancer), optional FFmpeg decoders
- **Cast:** Google Cast framework, AndroidX MediaRouter, NanoHTTPD
- **Images / color:** Coil 2, AndroidX Palette
- **Tags:** TagLib (via `io.github.kyant0:taglib`)
- **Storage:** SQLite (history), JSON (playlists), SharedPreferences (settings)
- **Concurrency:** Kotlin coroutines and Flow

---

## Troubleshooting

<details>
<summary><strong>Gradle can't resolve the TagLib dependency</strong></summary>

Set `melodia.taglib=false` in `gradle.properties` and sync. The app builds without TagLib and the tag editor shows
that it is unavailable. If the dependency resolves but `TagBackend.kt` doesn't compile, the TagLib API differs from
what the code expects; that file is the only place the library is used.
</details>

<details>
<summary><strong>The app feels laggy</strong></summary>

Install the **release** build (`./gradlew assembleRelease`). Debug builds of Compose apps are far slower. You can also
turn off *Settings > Motion > Smooth animations*. The reduced-motion default is applied automatically on low-RAM phones.
</details>

<details>
<summary><strong>No songs appear</strong></summary>

Grant the audio permission, then check *Library > gear icon > Library settings*: a folder may be unticked, or the
minimum track length may hide short files. Files that Android hasn't indexed yet won't appear until it scans them;
use *Rescan* in the library settings.
</details>

<details>
<summary><strong>Casting doesn't find my device</strong></summary>

The phone and the Cast device must be on the same Wi-Fi network (and guest/client-isolation features must be off).
The equalizer and crossfade don't apply while casting; the device receives the original audio.
</details>

<details>
<summary><strong>Lyrics don't show</strong></summary>

Import an `.lrc` for the song, pick a lyrics folder (files named like your songs), or add lyrics to the file's tags
with the tag editor. Android doesn't let apps read arbitrary files beside your music, which is why a folder pick is
needed.
</details>

<details>
<summary><strong>The app crashed</strong></summary>

Reopen it: a dialog shows the last crash's stack trace with a *Copy* button. Include it when reporting the problem.
</details>

<details>
<summary><strong>Editing tags failed</strong></summary>

Android asks for permission to modify each file the first time; if you decline, nothing is changed. AAC, AMR, MKA and
3GP files can't hold these tags. Tags are written into the file itself, so keep a backup of music you can't replace.
</details>

---

## Known limitations

- **Cast:** the equalizer, crossfade and sleep-timer fade don't apply while casting; only the first 200 queue items are
  sent to the Cast device.
- **Queue size:** starting playback queues a window of up to 500 songs around the one you tapped, not the whole library.
- **Shuffle:** with shuffle on, the queue shows the real random order and can't be reordered; *Play next* is
  best-effort because ExoPlayer places inserted items randomly.
- **Crossfade:** skipped for repeat-one, for tracks shorter than four times the fade length, with the sleep timer's
  *end of track* mode, and whenever the second player isn't ready in time (it then stays gapless).
- **Formats:** WMA, APE, WavPack and DSD are not supported. FFmpeg widens codec support, not container support.
- **Tag editor:** no cover-art editing and no batch editing yet. Changes are written in place.
- **Statistics:** a track's whole listening time is attributed to the hour in which it started. Only listening after
  installation is recorded.
- **Folder filtering** hides folders from the library; it doesn't change what Android indexes.
- **Wallpaper colors** need Android 12+; older versions use the accent presets.

---

## Contributing

Issues and pull requests are welcome. When reporting a bug, please include your Android version and device model, the
build type (debug or release), and the crash report text if the app crashed. For build problems, the lines starting
with `e:` in the Gradle output are the useful part.

Code style: official Kotlin style, Compose state hoisted to the screen level, and no work on the main thread that
touches storage or MediaStore.

---

## License

No license has been chosen for this project yet; add a `LICENSE` file before distributing it.

Third-party components keep their own licenses. In particular, **TagLib** (LGPL/MPL) and **FFmpeg** (LGPL, when the
optional decoders are enabled) carry obligations for distributors: check them before publishing a build that
includes those libraries.
