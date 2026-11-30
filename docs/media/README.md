# Kestrel Media Assets (Screenshots & Demo GIF)

Drop real device or emulator captures into this folder using these exact filenames, then uncomment the **Demo & Screenshots** section at the top of the root [`README.md`](../../README.md).

## Expected Files

| File | What to Capture |
| :--- | :--- |
| `demo.gif` | 10–15 second screen recording showing: **Browse a video page → Auto-detected quality picker sheet → 4-thread download progress** (target width ~360–480px, < 5 MB) |
| `01_browser.png` | Home / Browser screen showing the address bar, Ad Shield pill, tabs, and Quick Access |
| `02_quality_picker.png` | Auto-detected Resolution & Format Picker bottom sheet (`1080P`, `720P`, `480P`, `MP4`/`HLS` chips) |
| `03_downloads.png` | Progress tab showing active multi-threaded speed/ETA and pause/resume controls |
| `04_ad_shield.png` | Shield tab showing blocked ads/trackers counter, 3P script toggle, and per-site whitelist |

## Quick Capture Tips

1. **Screenshots**: Capture 4 portrait screenshots from your Android phone or the AI Studio Streaming Emulator preview.
2. **Demo GIF**: Record a 10–15s MP4 screen recording (Android built-in Screen Recorder or `adb shell screenrecord`), then convert to a lightweight GIF with `ffmpeg`:
   ```bash
   ffmpeg -i recording.mp4 -vf "fps=12,scale=360:-1:flags=lanczos,split[s0][s1];[s0]palettegen[p];[s1][p]paletteuse" -loop 0 demo.gif
   ```
3. Upload the files to `docs/media/` on GitHub and remove the `<!--` and `-->` lines around `## Demo & Screenshots` in `README.md`.
