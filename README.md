<div align="center">

<img src="app/src/main/res/drawable/kestrel_icon_fg_1795802105392.jpg" alt="Kestrel App Icon" width="104" height="104" style="border-radius: 24px;" />

# Kestrel

**Fast, private, open-source Android browser with built-in ad-blocking, universal MP4/HLS stream detection, and multi-threaded resumable downloads.**

[![License: MIT](https://img.shields.io/badge/License-MIT-0F766E.svg)](LICENSE)
[![Android CI](https://github.com/littlefisheats/KesTrel/actions/workflows/ci.yml/badge.svg)](https://github.com/littlefisheats/KesTrel/actions/workflows/ci.yml)
[![Latest Release](https://img.shields.io/github/v/release/littlefisheats/KesTrel?color=EA580C&label=Release)](https://github.com/littlefisheats/KesTrel/releases)
[![Platform](https://img.shields.io/badge/Android-7.0%2B%20(API%2024)-3DDC84.svg?logo=android&logoColor=white)](https://github.com/littlefisheats/KesTrel)
[![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF.svg?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Privacy](https://img.shields.io/badge/Telemetry-Zero-0F766E.svg)](#privacy-permissions--drm-policy)

[Demo](#demo--screenshots) • [Features](#key-features) • [How It Works](#how-it-works) • [Installation](#installation) • [Architecture](#project-architecture) • [Build from Source](#building-from-source) • [Contributing](#contributing)

</div>

---

## Demo & Screenshots

<div align="center">

<p><strong>Browse → Auto-Detect Quality Picker → 4x Multi-Threaded Download</strong><br /><sub>Captured on Android emulator using Kestrel's built-in <strong>Test Streams</strong> lab (<code>kestrel.local/lab</code>)</sub></p>

<img src="docs/media/demo.gif" alt="Kestrel Demo — Browse, Auto-Detect Quality Picker, Fast Download" width="300" />

<br /><br />

| Browser & Quick Access | Auto-Detected Quality Picker | Multi-Threaded Downloads | OkHttp Ad & Script Shield |
| :---: | :---: | :---: | :---: |
| <img src="docs/media/01_browser.png" alt="Kestrel Browser & Quick Access" width="190" /> | <img src="docs/media/02_quality_picker.png" alt="Auto-Detected Quality Picker Sheet" width="190" /> | <img src="docs/media/03_downloads.png" alt="4x Multi-Threaded HLS Download Progress" width="190" /> | <img src="docs/media/04_ad_shield.png" alt="OkHttp Ad Shield & Custom Rules" width="190" /> |

</div>

---

## Why Kestrel?

Most mobile "video downloader" apps are packed with intrusive pop-up ads, paywalled HD quality, broken single-threaded downloads, and opaque background tracking. **Kestrel** replaces that with a clean, inspectable, 100% on-device Kotlin & Jetpack Compose browser built for speed and privacy.

| Capability | Typical Store Downloaders | Kestrel |
| :--- | :--- | :--- |
| **Ads & Trackers** | Full-screen interstitials & ad SDKs | **Zero ads** + built-in OkHttp network & script shield |
| **Resolution & Speed** | HD/1080p or multi-thread locked behind paywalls | **4K / 1080p / 720p** + **4-thread parallel HTTP 206** free |
| **Stream Coverage** | Only a handful of mainstream hosts | **Universal sniffer** (headers, magic bytes, HLS `.m3u8`, DOM/iframe) |
| **Offline Playback** | Requires external players or broken `.ts` files | **Zero-re-encode MP4 remuxing** + built-in **Media3 ExoPlayer** |
| **Storage Permissions** | Demands broad "All Files" access | **Zero storage permissions** (Android `MediaStore` Gallery export) |
| **Open Source** | Closed binary | **MIT Licensed** — inspect, audit, and extend freely |

---

## Key Features

### Native Mobile Browser
- **Multi-Tab Workspace**: Switch tabs cleanly with live page titles, SSL indicators, bookmarks, browsing history, and quick-access shortcuts.
- **Desktop Site & Fullscreen Video**: One-tap desktop user-agent switching, native HTML5 fullscreen video support, and Android **Share-to-Kestrel** URL handling.
- **Popup & Redirect Firewall**: Blocks hostile `window.open` / `target="_blank"` ad tabs and invisible clickjacking overlays before they hijack your screen.

### OkHttp Ad & Third-Party Script Shield
- **Network-Level Interception**: Custom `AdBlockInterceptor` bridged directly into the WebView session drops known ad domains, trackers, popunder networks, and untrusted third-party scripts before bytes leave the wire.
- **Cosmetic Cleanup**: Injects non-destructive CSS rules to hide leftover ad frames and banner placeholders.
- **Per-Site Controls**: Live blocked-request counter and instant per-domain whitelisting if a site requires scripts to play media.

### Universal Video Stream Detection
- **Header & Network Sniffing**: Monitors `Sec-Fetch-Dest`, `Range`, `Content-Type`, and `Content-Disposition` signals across page requests without breaking video playback.
- **Magic-Byte Probing**: Peeks disguised or extensionless URLs for `#EXTM3U`, `<MPD`, ISO BMFF `ftyp` (MP4/M4S), and EBML (WebM/MKV) signatures.
- **DOM, Same-Origin Iframe & Script Scanning**: Debounced `MutationObserver` and JavaScript bridge catch dynamically injected `<video>`, `<source>`, and inline player manifests.
- **Resolution & Format Picker Sheet**: Automatically surfaces detected media with format filters (`MP4`, `HLS`, `WEBM`, `AUDIO`), resolution choices (`4K`, `1080P`, `720P`, `480P`, `360P`), preview playback, and editable filenames.

### Multi-Threaded Resumable Download Engine
- **Parallel HTTP Range Downloads**: Splits large direct videos across up to **4 concurrent HTTP `206 Partial Content` streams**, with automatic single-stream fallback when servers ignore ranges.
- **Advanced HLS (`.m3u8`) Pipeline**: Concurrent segment fetching, `#EXT-X-BYTERANGE` support, clear-key AES-128 decryption, disguised-header stripping before `0x47` MPEG-TS sync bytes, and separate `#EXT-X-MEDIA:TYPE=AUDIO` stream muxing.
- **Zero-Re-Encode MP4 Remuxing**: Uses native Android `MediaExtractor` + `MediaMuxer` to produce standard `.mp4` files while preserving portrait/landscape rotation metadata.
- **Persistent Room Queue**: Full pause, resume, retry, cancel, and foreground-service progress notifications backed by an indexed Room SQLite database.

---

## How It Works

```mermaid
flowchart LR
    A[WebView Browser] -->|Session Requests| B[OkHttp AdBlockInterceptor]
    B -->|Blocked| X[Drop Ad / 3P Script]
    B -->|Allowed| C[VideoSnifferEngine]
    A -->|DOM / JS Bridge| C
    C -->|Magic-Byte & M3U8 Probe| D[Quality Picker Bottom Sheet]
    D -->|User Selects Format & Quality| E[DownloadEngine]
    E -->|4x HTTP 206 or HLS Segments| F[MediaRemuxer]
    F -->|Clean MP4| G[(Room DB + MediaStore)]
    G --> H[Media3 ExoPlayer & Gallery]
```

---

## Installation

### Option 1 — GitHub Releases
Download the latest APK directly from the [**Releases**](https://github.com/littlefisheats/KesTrel/releases) page and install it on any device running **Android 7.0 (API 24) or higher**.

### Option 2 — Obtainium (Auto-Updates)
Keep Kestrel automatically updated directly from GitHub using [**Obtainium**](https://github.com/ImranR98/Obtainium):
1. Open Obtainium and tap **Add App**.
2. Paste `https://github.com/littlefisheats/KesTrel` as the App Source URL.
3. Tap **Add** — Obtainium will track new GitHub Releases automatically.

---

## Project Architecture

Kestrel follows **MVVM** with reactive Kotlin `Flow` / `StateFlow` pipelines, clean separation between the ad-filtered browser OkHttp client and the download client (sharing a single connection pool), and local Room + DataStore persistence.

```text
app/src/main/java/com/example/
├── MainActivity.kt                  # Edge-to-edge Compose host & Share-intent receiver
├── StreamVaultApp.kt                # Application graph (OkHttp pools, Room, engines)
├── engine/
│   ├── AdBlockInterceptor.kt        # OkHttp interceptor for ad domains & 3P scripts
│   ├── AdBlockerEngine.kt           # Host rules, cosmetic CSS, per-site whitelists
│   └── VideoSnifferEngine.kt        # Header/magic-byte sniffer, M3U8 parser, JS hooks
├── download/
│   ├── DownloadEngine.kt            # 4-thread HTTP 206 & concurrent HLS downloader
│   ├── DownloadForegroundService.kt # Persistent foreground service & notifications
│   └── MediaRemuxer.kt              # Native MediaExtractor/MediaMuxer MP4 remuxer
├── data/
│   ├── local/                       # Room v4 DB, Converters, Entities, DAOs, DataStore
│   ├── model/                       # Typed domain models (DownloadStatus, StreamFormat)
│   └── repository/                  # Reactive DownloadRepository
└── ui/
    ├── MainViewModel.kt             # Unified browser, sniffer, shield & queue state
    ├── StreamVaultRoot.kt           # Adaptive NavigationBar / NavigationRail root scaffold
    ├── screens/                     # BrowserScreen, ProgressScreen, FinishedScreen (Library), ShieldScreen
    ├── components/                  # WebBrowserView, StreamPickerSheet, BrowserDialogs, VideoPlayerOverlay
    └── theme/                       # Material 3 Ocean-Teal / Coral theme & typography
```

### Tech Stack

| Layer | Libraries |
| :--- | :--- |
| **UI & Design** | Jetpack Compose, Material 3, Edge-to-Edge, `Plus Jakarta Sans` & `JetBrains Mono` |
| **Concurrency & State** | Kotlin Coroutines, `StateFlow`, Lifecycle `collectAsStateWithLifecycle` |
| **Networking** | OkHttp 4 (`AdBlockInterceptor` + shared `ConnectionPool`) |
| **Persistence** | Room SQLite (KSP) + Jetpack Preferences DataStore |
| **Media & Images** | AndroidX Media3 ExoPlayer (MP4 & HLS), `MediaExtractor`/`MediaMuxer`, Coil |
| **Testing** | JUnit 4, Robolectric, Kotlinx Coroutines Test (Sniffer, AdBlockInterceptor & Room suites) |

---

## Building from Source

### Prerequisites
- **JDK 21** (required by Robolectric SDK 36 unit tests; matches CI)
- **Android Studio** or Android SDK (`compileSdk 36.1`, `minSdk 24`, `targetSdk 36`)

### Build & Test Commands

```bash
# Clone the repository
git clone https://github.com/littlefisheats/KesTrel.git
cd KesTrel

# Ensure ANDROID_HOME is set (or point local.properties to your Android SDK)
echo "sdk.dir=/path/to/Android/Sdk" > local.properties

# Run the JVM unit test suite (sniffer, ad-block interceptor, Room schema & models)
./gradlew :app:testDebugUnitTest

# Build the debug APK using the bundled Gradle Wrapper (9.3.1)
./gradlew :app:assembleDebug
```

> **Note:** On a fresh clone, debug builds fall back automatically to Android's standard debug keystore (or use `debug.keystore` at the repo root if provided). Release APKs can be signed via `KEYSTORE_PATH`, `STORE_PASSWORD`, `KEY_ALIAS`, and `KEY_PASSWORD`.

---

## Privacy, Permissions & DRM Policy

- **100% On-Device**: Kestrel collects **zero** analytics, crash telemetry, ads, or browsing data. Downloads, history, bookmarks, and filter rules never leave your phone.
- **Minimal Permissions**:

| Permission | Why It Is Requested |
| :--- | :--- |
| `INTERNET` / `ACCESS_NETWORK_STATE` | Web browsing and media downloads |
| `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_DATA_SYNC` | Keeping active downloads reliable in the background |
| `POST_NOTIFICATIONS` | Optional download progress and completion alerts (Android 13+) |

- **Respects DRM**: Kestrel explicitly detects DRM-protected streams (Widevine, FairPlay, `SAMPLE-AES`) and flags them as unavailable instead of attempting circumvention. Please only download media you have permission or the legal right to store offline.

---

## Contributing

Contributions, filter-list refinements, bug fixes, and site-compatibility reports make Kestrel better for everyone!

- **Site Not Working?** Open a [**Site Compatibility Report**](https://github.com/littlefisheats/KesTrel/issues/new?template=site_compatibility.md)
- **Found a Bug?** File a [**Bug Report**](https://github.com/littlefisheats/KesTrel/issues/new?template=bug_report.md)
- **Security Issue?** Review [**SECURITY.md**](SECURITY.md) for private disclosure steps
- **Want to Submit Code?** Read [**CONTRIBUTING.md**](CONTRIBUTING.md), our [**Code of Conduct**](CODE_OF_CONDUCT.md), and [**CHANGELOG.md**](CHANGELOG.md)

---

## License

Kestrel is free and open-source software licensed under the [**MIT License**](LICENSE).
