# StreamClip

An Android video processing app built on FFmpeg.

**English** | [简体中文](README.zh.md)

[![GitHub release](https://img.shields.io/github/v/release/pisces312/StreamClip)](https://github.com/pisces312/StreamClip/releases)
[![License](https://img.shields.io/badge/license-Apache--2.0-blue.svg)](LICENSE)

---

## ✨ Core Highlights

### ⚡ Lossless & Instant

| Feature | Principle | Speed |
|---|---|---|
| Trim | `-c copy` stream copy, no re-encoding | Seconds |
| Extract Audio | Copy the audio stream directly, lossless export | Seconds |
| Merge | Concatenate the container without touching audio/video data | Seconds |

> All lossless operations copy the original data streams directly with **no re-encoding**, keeping zero quality loss while completing in seconds.

### 📸 Full Metadata Preservation

- **Creation Time** — original capture timestamp preserved
- **GPS Location** — latitude/longitude retained and recognized by the Android gallery
- **Device Info** — camera model, manufacturer and other EXIF info
- **Rotation** — video orientation tag kept intact

> Even after compression, metadata is preserved via `-map_metadata 0` and direct `mdta` / `colr` box transplant into the output container.

### 🚀 Hardware-Accelerated Compression

- **MediaCodec Hardware Encoding** — uses the phone's GPU codec for very fast encoding
- **H.264 / H.265 Support** — choose compatibility or compression ratio as needed
- **Two Editions** — Standard edition is hardware-only (Apache-2.0); the GPL edition adds x264 / x265 software encoding
- **Metadata Kept After Compression** — creation time, GPS and other key info remain

---

## 🛠 Feature Overview

| Feature | Description |
|---|---|
| Trim | Pick a time range and trim the clip losslessly |
| Extract Audio | Extract the audio stream losslessly, keeping the source codec (AAC / MP3 / FLAC / WAV / Opus) |
| Merge | Concatenate multiple videos in order into one file |
| Compress Video | H.264 / H.265; Standard edition is hardware-only, GPL edition also offers software encoding |
| Compress Audio | Re-encode audio to MP3 / AAC (M4A) / FLAC / WAV / Opus |
| Edit Audio | Edit on a 16-bit PCM waveform: delete or keep the selection, undo, and export to MP3 / M4A / FLAC / WAV / Opus |
| Metadata | View and edit title, artist, creation time, GPS location and comment; also detects and removes embedded cover art |
| Custom FFmpeg | Run arbitrary FFmpeg arguments with live log output |

---

## 📊 Real-Time Progress

- Percentage
- Elapsed time
- Estimated remaining time
- Output file size

## 🔄 Batch Processing

Queue multiple tasks with status tracking, processed sequentially.

## 🌐 Multi-language

- 🇨🇳 Simplified Chinese
- 🇺🇸 English

## 🔒 Anti-Sleep

Keeps the screen awake during processing (enabled by default).

---

## 🏗 Tech Stack

- Kotlin + Android SDK 37 (minSdk 26)
- FFmpeg n9.1 + ffmpeg-kit-next (arm64 self-built; standard edition 9.1.0-lgpl is LGPL, GPL edition 9.1.0-gpl includes x264/x265)
  - Standard edition source: [ffmpeg-kit-next](https://github.com/pisces312/ffmpeg-kit-next) branch `pisces/v9.1.0-android`
  - GPL edition source: [ffmpeg-kit-next](https://github.com/pisces312/ffmpeg-kit-next) branch `pisces/v9.1.0-android`
- Material Design 3
- ViewPager2 + TabLayout

---

## 📥 Download & Build

Visit [Releases](https://github.com/pisces312/StreamClip/releases) for pre-built APKs.

| Edition | File | Encoding | License |
|---|---|---|---|
| Standard (recommended) | `StreamClip-vX.Y.Z-apache-arm64-signed.apk` | MediaCodec hardware only | App source Apache-2.0; bundled FFmpeg / FFmpegKitNext / LAME / libiconv are LGPL |
| GPL | `StreamClip-vX.Y.Z-gpl-arm64-signed.apk` | Hardware + x264 / x265 software | Combined work distributed under GPL-3.0 |

Both editions share the same package name and signing key, so they cannot be installed side by side (installing one over the other replaces it while keeping local data).

```bash
./scripts/build.sh release apache   # standard edition (default)
./scripts/build.sh release gpl      # GPL edition
```

Signing environment variable required: `KEY_STORE_PASSWORD` (`KEY_ALIAS` defaults to `pisces312`).

---

## 📜 Changelog

See [CHANGELOG.md](CHANGELOG.md) for the full history.

| Version | Changes |
|---|---|
| **v2.4.0** | Dual editions: Standard (Apache-2.0, hardware-only) + GPL (software + hardware, x264/x265) |
| **v2.1.2** | External Intents such as "Open with video compress / trim" |
| **v2.1.0** | ffmpeg-kit 8.1 crash fix; audio sample rate defaults to "copy" |
| **v2.0.0** | i18n, tab reordering, UI overhaul, real-time progress, batch processing |
| **v1.6.0** | FFmpeg Kit upgrade to 8.1 |
| **v1.5.0** | Audio file input, metadata editing, custom command enhancements |
| **v1.4.0** | Binary FFmpeg backend, backend switch, standalone audio compress tab |
| **v1.3.0** | Custom FFmpeg page, GPS metadata fix |
| **v1.2.0** | Video compression (hardware + software), metadata preservation, donation page |
| **v1.1.0** | Compression refactor, H.264/H.265 tabs |
| **v1.0.0** | Initial release: trim / extract audio / merge |

---

## ☕ Donate

If this project helps you, consider supporting maintenance:

<div align="center">
  <table>
    <tr>
      <td align="center" width="50%">
        <img src="app/src/main/assets/donate-alipay.png" width="200" alt="Alipay"><br>
        <b>Alipay</b>
      </td>
      <td align="center" width="50%">
        <img src="app/src/main/assets/donate-wechat.png" width="200" alt="WeChat"><br>
        <b>WeChat</b>
      </td>
    </tr>
  </table>
</div>

---

## 📄 License

Application source code is licensed under [Apache-2.0](LICENSE).

- **Standard edition (`apache`)**: hardware encoding only, built on LGPL ffmpeg-kit-next 9.1.0-lgpl, no GPL components.
- **GPL edition (`gpl`)**: links x264 / x265 / FFmpeg and is distributed as a GPL-3.0 combined work; see [GPL_COMPLIANCE.md](GPL_COMPLIANCE.md).

Previously released versions (≤ 2.3.1) remain GPL-3.0; their existing grants cannot be revoked.
