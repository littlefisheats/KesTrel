---
name: Site Compatibility / Stream Not Detected
about: Report a non-DRM website where Kestrel failed to detect or download a video, or where ad-blocking broke playback
title: "[Site]: "
labels: site-compatibility
assignees: ''
---

> **Note:** Kestrel intentionally respects DRM (Widevine, FairPlay, `SAMPLE-AES`) and will not bypass encrypted commercial streaming platforms. Please only report public/non-DRM sites.

### Website URL
<!-- Paste the page URL where the video is hosted -->

### What Happened?
- [ ] Video was not detected at all
- [ ] Video was detected, but download failed
- [ ] Ad Shield broke the video player (works when site is whitelisted)
- [ ] Audio is missing in the downloaded MP4
- [ ] Other (describe below)

### Stream Details (if known)
- Stream format (MP4 / HLS `.m3u8` / WebM / Unknown):
- Does toggling **Desktop Site** change the result? (Yes / No)
- Does whitelisting the site in **Ad Shield** change the result? (Yes / No)

### Environment
- Android version:
- Kestrel version:

### Additional Context
<!-- Add error message shown in the Progress tab or screenshots if helpful -->
