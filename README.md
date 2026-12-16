🌐 **English** | [Tiếng Việt](README.vi.md)

# Dual Subtitle TV

A native **Android TV / Google TV** application (`.apk`) for learning languages while watching YouTube on your living-room TV (TCL, Sony, Xiaomi, Chromecast with Google TV, Nvidia Shield).

## Features

- **10-Foot Cinema Dual Subtitles**: Crisp large-screen original + translated subtitles synced directly to the YouTube video timeline.
- **Direct Residential Caption Fetch**: Fetches YouTube subtitles directly from your TV's Wi-Fi connection (no datacenter IP blocks).
- **Zero-Latency Pre-Translation**: Pre-translates upcoming lines in the background (even while paused) with a circular `%` progress indicator and 20-video local cache.
- **Translation Engines**:
  - **Microsoft Translate (Natural)** — Free default, no API key required.
  - **Google Translate** — Free alternative.
  - **Private Cloud AI (Claude / Gemini)** — Password-protected cloud translation with automatic fallback to Microsoft Translate when unavailable.
- **Standard IPA Phonetics & Karaoke Highlight**: Per-word IPA pronunciation powered by Datamuse CMU dictionary + real-time word-by-word highlight.
- **Built-in iPhone / Laptop LAN Remote**: Scan the QR code shown on your TV (`http://<TV-IP>:8765`) on the same Wi-Fi to paste YouTube links, configure settings, and control playback from your phone.
- **TV Remote D-Pad Controls**:
  - `OK` — Play / Pause
  - `←` / `→` — Previous / Next sentence
  - `↑` — Repeat current sentence
  - `↓` — Blur / Reveal translation
  - `Back` / `Menu` — Open / Close Home & QR menu

## Installation on Android TV / TCL Smart TV

1. Download `dual-subtitle-tv-v1.0.0.apk` from the [Releases](https://github.com/cuongcody/dual-subtitle-tv/releases) page.
2. **Option A (Downloader app on TV)**: Install **Downloader by AFTVnews** from Google Play on your TV, enable *Install unknown apps* for Downloader in TV Settings, enter the Release APK URL, and install.
3. **Option B (Send Files to TV)**: Download the `.apk` on your phone, send it to your TV via **Send Files to TV**, and open it to install.

## Build from Source

APKs are automatically built and published via [GitHub Actions](.github/workflows/build-apk.yml) using JDK 17 and Gradle 8.10.2.
