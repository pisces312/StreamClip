# StreamClip（轻剪辑）

基于 FFmpeg 的 Android 视频处理工具。

[English](README.md) | **简体中文**

[![GitHub release](https://img.shields.io/github/v/release/pisces312/StreamClip)](https://github.com/pisces312/StreamClip/releases)
[![License](https://img.shields.io/badge/license-Apache--2.0-blue.svg)](LICENSE)

---

## ✨ 核心亮点

### ⚡ 无损瞬间完成

| 功能 | 原理 | 速度 |
|---|---|---|
| 视频裁剪 | `-c copy` 流复制，不重新编码 | 秒级 |
| 音频提取 | 直接抽取音频流，无损导出 | 秒级 |
| 视频合并 | 拼接容器，不触碰音视频数据 | 秒级 |

> 所有无损操作均直接复制原始数据流，**不重新编码**，既保证画质零损失，又实现秒级完成。

### 📸 完整元数据保留

- **拍摄时间** — 保留原始拍摄时间戳
- **GPS 地理位置** — 经纬度信息完整保留，Android 图库可识别
- **设备信息** — 相机型号、制造商等 EXIF 信息
- **旋转角度** — 视频方向标记不丢失

> 即使经过压缩处理，元数据依然通过 `-map_metadata 0` 及 `mdta` / `colr` 盒直接移植保留到输出文件。

### 🚀 硬件编码压缩

- **MediaCodec 硬编码** — 利用手机 GPU 编解码器，速度极快
- **H.264 / H.265 双支持** — 根据需求选择兼容性或压缩率
- **两个版本** — 标准版仅硬编码（Apache-2.0）；GPL 版另含 x264 / x265 软编码
- **压缩后元数据仍在** — 拍摄时间、GPS 等关键信息不丢失

---

## 🛠 功能一览

| 功能 | 说明 |
|---|---|
| 视频裁剪 | 选择时间范围，无损裁剪视频片段 |
| 音频提取 | 无损抽取音频流，保留源编码（AAC / MP3 / FLAC / WAV / Opus） |
| 视频合并 | 将多个视频按顺序拼接为一个文件 |
| 视频压缩 | H.264 / H.265；标准版仅硬编码，GPL 版另含软编码 |
| 音频压缩 | 重新编码为 MP3 / AAC（M4A）/ FLAC / WAV / Opus |
| 音频编辑 | 基于 16-bit PCM 波形：删除或仅保留选区、撤销，导出 MP3 / M4A / FLAC / WAV / Opus |
| 元数据 | 查看与编辑标题、艺术家、拍摄时间、GPS 位置、注释；检测并移除内嵌封面 |
| 自定义 FFmpeg | 输入任意 FFmpeg 参数，带实时日志输出 |

---

## 📊 实时进度

- 百分比
- 已用时间
- 预估剩余时间
- 输出文件大小

## 🔄 批量处理

支持任务队列和状态追踪，多个任务自动排队依次执行。

## 🌐 多语言

- 🇨🇳 简体中文
- 🇺🇸 English

## 🔒 防休眠

执行期间保持屏幕常亮（默认开启），避免后台被系统清理。

---

## 🏗 技术栈

- Kotlin + Android SDK 37（minSdk 26）
- FFmpeg n9.1 + ffmpeg-kit-next（arm64 自编译；标准版 9.1.0-lgpl 为 LGPL，GPL 版 9.1.0-gpl 含 x264/x265）
  - 标准版构建源码：[ffmpeg-kit-next](https://github.com/pisces312/ffmpeg-kit-next) 分支 `pisces/v9.1.0-android`
  - GPL 版构建源码：[ffmpeg-kit-next](https://github.com/pisces312/ffmpeg-kit-next) 分支 `pisces/v9.1.0-android`
- Material Design 3
- ViewPager2 + TabLayout

---

## 📥 下载与构建

前往 [Releases](https://github.com/pisces312/StreamClip/releases) 下载预编译 APK。

| 版本 | 文件 | 编码 | 许可 |
|---|---|---|---|
| 标准版（推荐） | `StreamClip-vX.Y.Z-apache-arm64-signed.apk` | 仅 MediaCodec 硬编码 | 源码 Apache-2.0；随包 FFmpeg / FFmpegKitNext / LAME / libiconv 为 LGPL |
| GPL 版 | `StreamClip-vX.Y.Z-gpl-arm64-signed.apk` | 硬编码 + x264 / x265 软编码 | 整包按 GPL-3.0 分发 |

两版同包名、同一签名，不能并存安装（后装者覆盖前者，本地数据保留）。

```bash
./scripts/build.sh release apache   # 标准版（默认）
./scripts/build.sh release gpl      # GPL 版
```

需要配置签名环境变量：`KEY_STORE_PASSWORD`（`KEY_ALIAS` 默认 `pisces312`）。

---

## 📜 版本历史

详见 [CHANGELOG.md](CHANGELOG.md) 获取完整更新记录。

| 版本 | 更新内容 |
|---|---|
| **v2.4.0** | 双版本：标准版（Apache-2.0，仅硬编码）+ GPL 版（软硬编，x264/x265） |
| **v2.1.2** | 支持“用视频压缩打开”/“用视频剪辑打开”等外部 Intent |
| **v2.1.0** | ffmpeg-kit 8.1 崩溃修复；音频采样率默认“复制” |
| **v2.0.0** | 国际化、标签页排序、UI 改造、实时进度、批处理 |
| **v1.6.0** | FFmpeg Kit 升级至 8.1 |
| **v1.5.0** | 音频文件输入、元数据编辑、自定义命令增强 |
| **v1.4.0** | 二进制 FFmpeg 后端、后端切换、音频压缩独立页 |
| **v1.3.0** | 自定义 FFmpeg 命令页面、GPS 元数据修复 |
| **v1.2.0** | 视频压缩（硬编码 + 软编码）、元数据保留、捐赠页 |
| **v1.1.0** | 压缩功能重构，H.264/H.265 Tab 切换 |
| **v1.0.0** | 初始版本：裁剪 / 音频提取 / 合并 |

---

## ☕ 捐赠

如果这个项目对你有帮助，欢迎支持维护：

<div align="center">
  <table>
    <tr>
      <td align="center" width="50%">
        <img src="app/src/main/assets/donate-alipay.png" width="200" alt="支付宝"><br>
        <b>支付宝</b>
      </td>
      <td align="center" width="50%">
        <img src="app/src/main/assets/donate-wechat.png" width="200" alt="微信"><br>
        <b>微信</b>
      </td>
    </tr>
  </table>
</div>

---

## 📄 许可

应用源码以 [Apache-2.0](LICENSE) 发布。

- **标准版（`apache`）**：仅硬编码，依赖 LGPL 版 ffmpeg-kit-next 9.1.0-lgpl，不含任何 GPL 组件。
- **GPL 版（`gpl`）**：链接 x264 / x265 / FFmpeg，整包按 GPL-3.0 分发；义务与对应源码见 [GPL_COMPLIANCE.md](GPL_COMPLIANCE.md)。

已发布的旧版本（≤ 2.3.1）保持 GPL-3.0，其既有授权不可撤回。
