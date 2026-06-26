# YTDL Android

A YouTube downloader app for Android — download videos (MP4) or audio (MP3) directly to your device.

Built with Kotlin, Jetpack Compose, and [youtubedl-android](https://github.com/yausername/youtubedl-android).

## Features

- 🎬 **Video + Audio** — Download MP4 with video and audio combined (up to 4K)
- 🎵 **Audio Only** — Extract audio as MP3 with embedded thumbnail
- 📋 **Paste & Share** — Paste URL or share directly from YouTube app
- 📊 **Live Progress** — Download progress with ETA
- 🔧 **Auto-updates** — yt-dlp updates automatically on launch
- 🎨 **Material 3** — Modern Android UI with dynamic colors

## Screenshots

*Coming soon*

## Download

Grab the latest APK from [Releases](https://github.com/amanzano05/ytdl-android/releases).

## Build from Source

### Prerequisites

- Android SDK (compileSdk 35)
- JDK 17
- Node.js (for yt-dlp JS runtime)

### Clone & Build

```bash
git clone https://github.com/amanzano05/ytdl-android.git
cd ytdl-android

# Set SDK path
echo "sdk.dir=/path/to/android-sdk" > local.properties

# Build (ARM64 servers need QEMU_LD_PREFIX)
export ANDROID_HOME=/path/to/android-sdk
export QEMU_LD_PREFIX=/usr/x86_64-linux-gnu  # ARM64 servers only
./gradlew assembleDebug
```

The debug APK will be at `app/build/outputs/apk/debug/app-debug.apk`.

### ARM64 Server Build

This project is built on an Oracle Cloud ARM64 server. The Android SDK's build tools are x86-64 only, so you need:

1. `qemu-user-static` installed
2. `libc6-amd64-cross` installed (provides x86-64 shared libraries)
3. `QEMU_LD_PREFIX=/usr/x86_64-linux-gnu` env var before building

See the [android-app-builder skill](.hermes/skills/) for full details.

## Tech Stack

| Component | Tech |
|-----------|------|
| Language | Kotlin |
| UI | Jetpack Compose + Material 3 |
| Download Engine | youtubedl-android (yt-dlp) |
| Audio/Video Processing | FFmpeg (via youtubedl-android:ffmpeg) |
| Async | Kotlin Coroutines + Flow |

## Version History

### v1.0.0 (June 2026)

- Initial release
- Video+Audio download (MP4)
- Audio-only download (MP3)
- Quality selector (4K/1080p/720p/480p)
- Clipboard paste & share intent support
- Auto yt-dlp + ffmpeg initialization
- Download progress with ETA

## License

MIT
