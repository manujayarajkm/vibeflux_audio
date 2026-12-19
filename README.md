# VibeFlux Audio

A lightweight, offline-first Android local audio player built with Kotlin, Material 3, AndroidX Media3 (ExoPlayer), and an **Obsidian Glass** UI.

## Features

- **Media3 Playback Engine**: Background `MediaSessionService` (`VibeFluxMediaService`) with lock-screen & notification controls, gapless transitions, configurable crossfade, shuffle, repeat modes, variable playback speed (`0.75x`–`2.0x`), and a built-in sleep timer.
- **Obsidian Glass Now Playing & Waveform Scrubber**: Vinyl/album-art centerpiece with `androidx.palette` dynamic ambient glow, real-time audio waveform extraction (`WaveformExtractor`) & `WaveformSeekBar`, and an auto-scrolling **Up Next** Play Queue bottom sheet.
- **Synchronized Lyrics**: Online `.lrc` and plain-lyrics lookup (`LyricsFetcher`) with local caching and a live-sync lyrics overlay.
- **Library, Smart Playlists & Folder Explorer**:
  - Browse by **All Songs**, **Albums**, **Artists**, **Genres**, **Playlists**, and **Folders**.
  - Built-in **Favorites** and a dynamic **Recently Added** smart playlist (tracks added in the last 7 days, pinned at the top of Playlists).
  - Hierarchical storage browser (`FolderExplorerFragment`) with SAF (`DocumentFile`) folder selection, `.nomedia` filtering, and minimum duration filtering.
- **AudioFX Equalizer & Track Actions**: Multi-band equalizer with presets, Bass Boost, and Virtualizer (`VibeFluxMediaService`), plus online cover art search, track sharing, set-as-ringtone, and device file deletion.
- **Compact Footprint**: Targets Android 13+ (`minSdk = 33`) using native hardware/`MediaCodec` audio decoders with R8 minification and resource shrinking.

## Screenshots

> No screenshots are currently checked into the repository (and no Android device/emulator was attached when updating this README).  
> Once you run the app on a device or emulator, you can capture and add screenshots under `docs/screenshots/`:
>
> ```bash
> mkdir -p docs/screenshots
> adb exec-out screencap -p > docs/screenshots/home.png
> adb exec-out screencap -p > docs/screenshots/player.png
> adb exec-out screencap -p > docs/screenshots/equalizer.png
> ```
>
> Then embed them here with standard Markdown (`![Home](docs/screenshots/home.png)`).

## Tech Stack

- **Language**: Kotlin (JVM Toolchain 17)
- **UI**: Android Views, ViewBinding, Material Components (`1.12.0`), RecyclerView, `androidx.palette`
- **Audio & Media**: AndroidX Media3 `1.10.1` (`media3-exoplayer`, `media3-session`, `media3-extractor`, `media3-datasource`)
- **Storage & Async**: `androidx.documentfile`, OkHttp `4.12.0`, Kotlin Coroutines `1.7.3`
- **SDK Targets**: `minSdk = 33` (Android 13), `targetSdk = 35`, `compileSdk = 36`

## Project Structure

```text
app/src/main/java/com/manujayaraj/vibeflux/
├── data/       # AudioPreferences, FavoritesRepository, PlaylistRepository, SessionManager, TrackCacheRepository
├── media/      # VibeFluxMediaService (MediaSessionService) & Media3Controller
├── models/     # AudioTrack, FolderNode, FolderTreeBuilder, MediaFileItem
├── ui/         # AudioHomeActivity, PlayerActivity, FolderExplorerFragment, WaveformSeekBar, TrackActionsSheet, adapters
└── utils/      # ArtworkExtractor, ColorUtils, LyricsFetcher, MediaScannerEngine, WaveformExtractor
```

## Building

1. Clone the repository:
   ```bash
   git clone https://github.com/manujayarajkm/vibeflux_audio.git
   cd vibeflux_audio
   ```
2. Build the debug or release APK using the Gradle wrapper:
   ```bash
   ./gradlew assembleDebug
   ./gradlew assembleRelease
   ```
   *(On Windows PowerShell, use `.\gradlew.bat assembleDebug` / `.\gradlew.bat assembleRelease`.)*

> **Signing note:** `app/build.gradle.kts` reads `keystore.properties` from the project root (`STORE_FILE`, `STORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`) when present to configure release signing.

## License

This project is licensed under the MIT License — see the [LICENSE](LICENSE) file for details.
