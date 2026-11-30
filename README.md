# Kestrel

[![License: MIT](https://img.shields.io/badge/License-MIT-0F766E.svg)](LICENSE)
[![Platform](https://img.shields.io/badge/Platform-Android%207.0%2B-3DDC84.svg?logo=android&logoColor=white)](https://github.com/littlefisheats/KesTrel)
[![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF.svg?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Privacy](https://img.shields.io/badge/Telemetry-Zero-EA580C.svg)](#privacy--drm-policy)

**Kestrel** is an open-source, privacy-first Android browser featuring an **OkHttp ad & third-party script shield**, **universal MP4/HLS stream sniffer**, **multi-threaded resumable download manager**, and **offline Media3 player** — with zero ads, zero trackers, and zero paywalls.

---

## Key Features

- **Clean Native Mobile Browser**: Multi-tab browsing, bookmarks, history, desktop-site toggle, HTML5 fullscreen video playback, Share-to-Kestrel intent support, and a popup-ad firewall blocking `window.open` / `target="_blank"` traps.
- **OkHttp Ad & Tracker Shield**: Custom `AdBlockInterceptor` bridged into the WebView session to drop ad networks, trackers, popunders, and untrusted third-party scripts before they hit the wire, paired with cosmetic CSS injection, clickjacking-overlay neutralization, and per-site whitelists.
- **Universal Media Detection**: Header-aware network sniffing (`Sec-Fetch-Dest`, `Range`), magic-byte probing (`#EXTM3U`, `<MPD`, `ftyp`, EBML), `DownloadListener` capture for direct file hosters, and JavaScript DOM / same-origin iframe / inline-script scanning.
- **Resolution & Format Picker Sheet**: Automatically slides up when downloadable media is detected, offering format chips (`MP4`, `HLS`, `WEBM`, `AUDIO`), quality selection (`4K`, `1080P`, `720P`, `480P`, `360P`), live preview, and custom filename editing.
- **Fast Resumable Download Engine**:
  - 4-thread parallel HTTP Range downloading (HTTP `206 Partial Content`) with automatic single-stream fallback and persistent pause/resume via Room SQLite.
  - Concurrent HLS (`.m3u8`) segment downloading with `#EXT-X-BYTERANGE`, clear-key AES-128 decryption, disguised header stripping before `0x47` MPEG-TS sync, and separate `#EXT-X-MEDIA:TYPE=AUDIO` muxing.
  - Native Android `MediaExtractor` + `MediaMuxer` zero-re-encode MP4 remuxing (preserving portrait/landscape rotation metadata).
  - Zero-permission `MediaStore` Gallery export and built-in offline `Media3 ExoPlayer` playback.

## Installation

- **GitHub Releases**: Download the latest APK from [Releases](https://github.com/littlefisheats/KesTrel/releases).
- **Obtainium**: Track automatic updates directly from GitHub by adding `https://github.com/littlefisheats/KesTrel` in [Obtainium](https://github.com/ImranR98/Obtainium).

> **Tip:** Once you publish your first GitHub Release (`v1.0.0`) with a signed APK attached, you can also add 3–4 screenshots right below this section to showcase the Browser, Resolution Picker, Download Manager, and Ad Shield.

## Privacy & DRM Policy

- **100% On-Device**: Kestrel collects zero analytics, crash telemetry, or browsing history externally. All filter lists, downloads, bookmarks, and preferences remain locally on your device.
- **Respects DRM**: Kestrel detects DRM-protected streams (Widevine, FairPlay, `SAMPLE-AES`) and marks them as unavailable rather than attempting circumvention. Only download media you have permission or the right to save offline.

## Tech Stack & Architecture

- **UI**: Kotlin + Jetpack Compose + Material 3 (`Plus Jakarta Sans` & `JetBrains Mono`)
- **State & Persistence**: MVVM (`MainViewModel`, `StateFlow`), Room SQLite (indexed download queue, bookmarks, history), Jetpack DataStore (preferences)
- **Networking**: OkHttp 4 (`AdBlockInterceptor` for WebView sessions + separate clean client sharing a connection pool for downloads)
- **Media**: AndroidX Media3 ExoPlayer + native `MediaExtractor`/`MediaMuxer`

## Building from Source

Open the project in **Android Studio** or build from the command line:

```bash
# Build debug APK
gradle :app:assembleDebug

# Run JVM unit tests (Room schema, download models, OkHttp AdBlockInterceptor)
gradle :app:testDebugUnitTest --tests com.example.DownloadSchemaTest --tests com.example.AdBlockInterceptorTest
```

*(If cloning locally with a Gradle wrapper configured, you can also use `./gradlew`.)*

## Contributing

Bug reports, site-compatibility reports, ad-filter improvements, and pull requests are all welcome!

- Found a website where video detection or ad-blocking needs tuning? Open a [**Site Compatibility Issue**](https://github.com/littlefisheats/KesTrel/issues/new?template=site_compatibility.md).
- Ready to contribute code? Read [CONTRIBUTING.md](CONTRIBUTING.md).

## License

Kestrel is released under the [MIT License](LICENSE).
