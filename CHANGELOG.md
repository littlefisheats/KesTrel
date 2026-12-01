# Changelog

All notable changes to **Kestrel** will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

### Added
- Demo GIF and 4 emulator screenshots (`docs/media/`) embedded at the top of `README.md`.
- Gradle Wrapper (`gradlew`, `gradlew.bat`, `gradle/wrapper/gradle-wrapper.jar`) pinned to Gradle `9.3.1`.
- GitHub Actions CI (`ci.yml`) and tag-triggered release workflow (`release.yml`) with APK SHA-256 checksums.
- Fastlane store metadata (`fastlane/metadata/android/en-US/`) for F-Droid and IzzyOnDroid listings.
- Community governance files (`SECURITY.md`, `CODE_OF_CONDUCT.md`, `CHANGELOG.md`).
- Robolectric + mocked-OkHttp unit tests for `VideoSnifferEngine` (`VideoSnifferEngineTest.kt`).

### Changed
- Updated Android `applicationId` to permanent `io.github.littlefisheats.kestrel`.
- Removed unused Google Services / Secrets plugins and leftover template library entries so builds require zero proprietary SDKs.
- Added AGP default debug-keystore fallback when root `debug.keystore` is absent, and safe conditional release signing.
- Added `@JavascriptInterface` ProGuard/R8 keep rules for the WebView media sniffer bridge.
