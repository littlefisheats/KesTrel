# Contributing to Kestrel

Thank you for your interest in contributing to **Kestrel**!

## Ways to Contribute

- **Bug Fixes**: Edge cases in HLS/MP4 sniffing, range downloads, WebView popups, or MediaMuxer remuxing.
- **Ad & Tracker Filter Rules**: Improving host rules and cosmetic filters in `AdBlockerEngine.kt` without breaking legitimate video players.
- **UI & Accessibility**: Improving Compose layouts, adaptive tablet/foldable support, TalkBack labels, and dark/light contrast.
- **Tests**: Adding JVM unit tests under `app/src/test/`.

## Development Guidelines

1. Write idiomatic **Kotlin** and **Jetpack Compose (Material 3)**.
2. Keep all interactive UI elements accessible (`>= 48.dp` touch target, meaningful `contentDescription`, unique `Modifier.testTag`).
3. Respect user privacy and platform policies:
   - Do not add tracking SDKs or broad storage permissions (use `MediaStore` / Photo Picker).
   - Do not add DRM circumvention code.
4. Run unit tests and verify a clean debug build before opening a Pull Request:
   ```bash
   gradle :app:assembleDebug
   gradle :app:testDebugUnitTest
   ```

## License

By contributing, you agree that your contributions will be licensed under the project's [MIT License](LICENSE).
