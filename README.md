# StreamClip（轻剪辑）

An Android video processing app built on FFmpeg — 基于 FFmpeg 的 Android 视频处理工具。

[![GitHub release](https://img.shields.io/github/v/release/pisces312/StreamClip)](https://github.com/pisces312/StreamClip/releases)
[![License](https://img.shields.io/badge/license-Apache--2.0-blue.svg)](LICENSE)

---

## ✨ 核心亮点 / Core Highlights

### ⚡ 无损瞬间完成 / Lossless & Instant

| 功能 / Feature | 原理 / Principle | 速度 / Speed |
|---|---|---|
| 视频裁剪 / Trim | `-c copy` 流复制，不重新编码 | 秒级 / Seconds |
| 音频提取 / Extract Audio | 直接抽取音频流，无损导出 | 秒级 / Seconds |
| 视频合并 / Merge | 拼接容器，不触碰音视频数据 | 秒级 / Seconds |

> 所有无损操作均直接复制原始数据流，**不重新编码**，既保证画质零损失，又实现秒级完成。<br>
> All lossless operations use stream copying, **no re-encoding**, ensuring zero quality loss and near-instant completion.

### 📸 完整元数据保留 / Full Metadata Preservation

- **拍摄时间 / Creation Time** — 保留原始拍摄时间戳
- **GPS 地理位置 / GPS Location** — 经纬度信息完整保留，Android 图库可识别
- **设备信息 / Device Info** — 相机型号、制造商等 EXIF 信息
- **旋转角度 / Rotation** — 视频方向标记不丢失

> 即使经过压缩处理，元数据依然可以通过 `-map_metadata 0` 完整保留到输出文件。<br>
> Even after compression, metadata is preserved via `-map_metadata 0` in the output file.

### 🚀 硬件编码压缩 / Hardware-Accelerated Compression

- **MediaCodec 硬编码 / Hardware Encoding** — 利用手机 GPU 编解码器，速度极快
- **H.264 / H.265 双支持 / Dual Codec** — 根据需求选择兼容性或压缩率
- **两个版本 / Two Editions** — 标准版仅硬编码（Apache-2.0）；GPL 版另含 x264 / x265 软编码
- **压缩后元数据仍在 / Metadata Kept** — 拍摄时间、GPS 等关键信息不丢失

---

## 🛠 功能一览 / Feature Overview

| 功能 / Feature | 说明 / Description |
|---|---|
| 视频裁剪 / Trim | 选择时间范围，无损裁剪视频片段 |
| 音频提取 / Extract Audio | 从视频中提取音频，支持 AAC / MP3 / FLAC / WAV |
| 视频合并 / Merge | 将多个视频按顺序拼接为一个文件 |
| 视频压缩 / Compress | H.264 / H.265；标准版仅硬编码，GPL 版另含软编码 / hardware-only in the standard edition, plus software encoding in the GPL edition |
| 自定义 FFmpeg / Custom FFmpeg | 输入任意 FFmpeg 参数，带实时日志输出 |

---

## 📊 实时进度 / Real-Time Progress

- 百分比 / Percentage
- 已用时间 / Elapsed time
- 预估剩余时间 / Estimated remaining time
- 输出文件大小 / Output file size

## 🔄 批量处理 / Batch Processing

支持任务队列和状态追踪，多个任务自动排队依次执行。<br>
Queue multiple tasks with status tracking, processed sequentially.

## 🌐 多语言 / i18n

- 🇨🇳 简体中文 / Simplified Chinese
- 🇺🇸 English / 英文

## 🔒 防休眠 / Anti-Sleep

执行期间保持屏幕常亮（默认开启），避免后台被系统清理。<br>
Keeps screen awake during processing (enabled by default).

---

## 🏗 技术栈 / Tech Stack

- Kotlin + Android SDK 37
- FFmpeg n9.0.2 + ffmpeg-kit-next（arm64 自编译；标准版 9.0.3 为 LGPL，GPL 版 9.0.2 含 x264/x265）
  - 标准版构建源码：[ffmpeg-kit-next](https://github.com/pisces312/ffmpeg-kit-next) 分支 `pisces/v9.0.3-lgpl`
  - GPL 版构建源码：[ffmpeg-kit-next](https://github.com/pisces312/ffmpeg-kit-next) 分支 `pisces/v9.0.2`
- Material Design 3
- ViewPager2 + TabLayout

---

## 📥 下载与构建 / Download & Build

前往 [Releases](https://github.com/pisces312/StreamClip/releases) 下载预编译 APK。<br>
Visit [Releases](https://github.com/pisces312/StreamClip/releases) for pre-built APKs.

| Edition | File | Encoding | License |
|---|---|---|---|
| 标准版 / Standard（推荐） | `StreamClip-vX.Y.Z-apache-arm64-signed.apk` | MediaCodec hardware only | App source Apache-2.0; bundled FFmpeg / FFmpegKitNext / LAME / libiconv are LGPL |
| GPL 版 / GPL | `StreamClip-vX.Y.Z-gpl-arm64-signed.apk` | Hardware + x264 / x265 software | Combined work distributed under GPL-3.0 |

两版同包名、同一签名，不能并存安装（后装者覆盖前者，本地数据保留）。<br>
Both editions share the same package name and signing key, so they cannot be installed side by side.

```bash
./scripts/build.sh release apache   # 标准版 / standard (default)
./scripts/build.sh release gpl      # GPL 版 / GPL edition
```

需要配置签名环境变量：`KEY_STORE_PASSWORD`（`KEY_ALIAS` 默认 `pisces312`）

---

## 📜 版本历史 / Changelog

详见 [CHANGELOG.md](CHANGELOG.md) 获取完整更新记录。

| 版本 / Version | 更新内容 / Changes |
|---|---|
| **v2.4.0** | 双版本：标准版（Apache-2.0，仅硬编码）+ GPL 版（软硬编，x264/x265）/ Dual editions: standard (Apache-2.0, hardware-only) + GPL (software + hardware) |
| **v2.1.2** | 支持"用视频压缩打开"/"用视频剪辑打开"等外部 Intent / Support external Intent to open video directly in compress/trim/extract/metadata |
| **v2.1.0** | ffmpeg-kit 8.1 崩溃修复、音频采样率默认"复制" / ffmpeg-kit 8.1 crash fix, audio sample rate default "copy" |
| **v2.0.0** | 国际化、标签页排序、UI 改造、实时进度、批处理 / i18n, tab reordering, UI overhaul, real-time progress, batch |
| **v1.6.0** | FFmpeg Kit 升级至 8.1 / FFmpeg Kit upgrade to 8.1 |
| **v1.5.0** | 音频文件输入支持、元数据编辑、自定义命令增强 / Audio file input, metadata editing, custom command |
| **v1.4.0** | 二进制 FFmpeg 支持、后端切换、音频压缩独立页 / Binary FFmpeg, backend switch, audio compression tab |
| **v1.3.0** | 自定义 FFmpeg 命令页面、GPS 元数据修复 / Custom FFmpeg page, GPS metadata fix |
| **v1.2.0** | 视频压缩（硬编码+软编码）、GPS 元数据保留、捐赠功能 / Compression, metadata preservation, donation |
| **v1.1.0** | 压缩功能重构，H.264/H.265 Tab 切换 / Compression refactor, H.264/H.265 tabs |
| **v1.0.0** | 初始版本：裁剪 / 音频提取 / 合并 / Initial release: trim / extract / merge |

---

## ☕ 捐赠 / Donate

如果这个项目对你有帮助，欢迎支持维护：<br>
If this project helps you, consider supporting maintenance:

<div align="center">
  <table>
    <tr>
      <td align="center" width="50%">
        <img src="app/src/main/assets/donate-alipay.png" width="200" alt="支付宝 / Alipay"><br>
        <b>支付宝 / Alipay</b>
      </td>
      <td align="center" width="50%">
        <img src="app/src/main/assets/donate-wechat.png" width="200" alt="微信 / WeChat"><br>
        <b>微信 / WeChat</b>
      </td>
    </tr>
  </table>
</div>

---

## 📄 许可 / License

应用源码以 [Apache-2.0](LICENSE) 发布。<br>
Application source code is licensed under [Apache-2.0](LICENSE).

- **标准版（`apache`）**：仅硬编码，依赖 LGPL 版 ffmpeg-kit-next 9.0.3，不含任何 GPL 组件。<br>
  **Standard edition**: hardware encoding only, built on LGPL ffmpeg-kit-next 9.0.3, no GPL components.
- **GPL 版（`gpl`）**：链接 x264 / x265 / FFmpeg，整包按 GPL-3.0 分发；义务与对应源码见 [GPL_COMPLIANCE.md](GPL_COMPLIANCE.md)。<br>
  **GPL edition**: links x264 / x265 / FFmpeg and is distributed as a GPL-3.0 combined work; see [GPL_COMPLIANCE.md](GPL_COMPLIANCE.md).

已发布的旧版本（≤ 2.3.1）保持 GPL-3.0，其既有授权不可撤回。<br>
Previously released versions (≤ 2.3.1) remain GPL-3.0; their existing grants cannot be revoked.
