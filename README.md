# VibeFlux Audio

A lightweight, modern Android audio player built with Kotlin, Material 3, and AndroidX Media3 (ExoPlayer).

## Features

- **Media3 Playback Engine**: Background `MediaSessionService` (`VibeFluxMediaService`) with lock-screen & notification controls, gapless transitions, crossfade support, shuffle, and repeat modes.
- **Dynamic Ambient UI**: Extracts vibrant palette colors from album art via `androidx.palette` to theme the player and custom `WaveformSeekBar`.
- **Synchronized Lyrics**: Online `.lrc` and plain-lyrics lookup (`LyricsFetcher`) with local caching and a live lyrics overlay.
- **Library & Folder Explorer**: Browse by All Songs, Albums, Artists, Genres, custom Playlists, or hierarchical storage folders (`FolderExplorerFragment`) with SAF (`DocumentFile`) support.
- **Equalizer & Playback Controls**: Built-in equalizer dialog, mini-player bar, and support for opening local or streamed audio URIs (`content://`, `file://`, `http://`, `https://`, `rtsp://`).
- **Compact Footprint**: Uses Android 13+ native hardware/MediaCodec audio decoders and R8 minification/resource shrinking (~4.3 MB release APK).

## Tech Stack

- **Language**: Kotlin (JVM Toolchain 17)
- **UI**: Android Views, ViewBinding, Material Components (`com.google.android.material`), RecyclerView, `androidx.palette`
- **Audio & Media**: AndroidX Media3 (`media3-exoplayer`, `media3-session`, `media3-extractor`, `media3-datasource`)
- **Networking & Async**: OkHttp 4, Kotlin Coroutines
- **SDK Targets**: `minSdk = 33` (Android 13), `targetSdk = 35`, `compileSdk = 36`

## Project Structure

```text
app/src/main/java/com/manujayaraj/vibeflux/
├── data/       # Preferences, playlists, session & track cache repositories
├── media/      # VibeFluxMediaService (MediaSessionService) & Media3Controller
├── models/     # AudioTrack, FolderNode, FolderTreeBuilder, MediaFileItem
├── ui/         # AudioHomeActivity, PlayerActivity, FolderExplorerFragment, WaveformSeekBar, adapters
└── utils/      # ArtworkExtractor, ColorUtils, LyricsFetcher, MediaScannerEngine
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
   *(On Windows, use `.\gradlew.bat`.)*

> **Note:** `buildTypes.release` currently uses the debug signing config for local testing. Configure a release keystore before publishing to a store.

## License

This project is licensed under the MIT License — see the [LICENSE](LICENSE) file for details.
