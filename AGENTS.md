# AGENTS.md

## 项目概览

StreamClip（轻剪辑）是基于 FFmpeg 的 Android 音视频工具，支持无损裁剪与合并、音频提取与编辑、视频压缩、自定义 FFmpeg/FFprobe 命令和元数据查看与编辑。

- 单 Kotlin 模块 `:app`，包名 `com.pisces312.streamclip`，debug 包名追加 `.debug`。版本以 [app/build.gradle.kts](app/build.gradle.kts) 为准。
- 同一源码产出两个 product flavor（`edition` 维度）：`apache`（默认，源码 Apache-2.0，依赖 `io.github.pisces312:ffmpeg-kit-next:9.1.0-lgpl` —— 去掉 `--enable-gpl`/x264/x265 的 LGPL-3.0 构建，仅 MediaCodec 硬编码）与 `gpl`（`versionName` 带 `-gpl`，源码 Apache-2.0 但整包按 GPL-3.0 分发，依赖含 x264/x265 的 `9.1.0-gpl`，软硬编）。均只含 `arm64-v8a`，Gradle 未配置 ABI 过滤或拆包；仓库内不含任何预编译二进制。flavor 差异集中在 `flavor/EditionImpl.kt` 与 `fragment/SoftwarePanel.kt`（各在 `src/apache` / `src/gpl` 一份），`src/main` 只通过 `Edition` 接口与 `SoftwarePanel` 访问。依赖、回退和可复现构建约束见 [FFmpeg 集成](D:/workspace/design/StreamClip/docs/ffmpeg-integration.md)。
- 主界面是 `MainActivity` + Fragment，使用 ViewPager2、TabLayout 和 View Binding。Fragment 直接持有 UI 状态，异步操作优先用协程。Service / Manager 的进程级单例用 Kotlin `object`。

## 构建与回归测试

本机 Windows 示例，从仓库根目录用 PowerShell 执行：

```powershell
$env:JAVA_HOME = "D:\dev\jdk-25"
$env:PATH = "$env:JAVA_HOME\bin;$env:PATH"
$env:ANDROID_HOME = "D:\dev\android_sdk"
.\gradlew.bat :app:assembleApacheDebug :app:assembleGplDebug
.\gradlew.bat :app:testApacheDebugUnitTest :app:testGplDebugUnitTest
```

- 任务名带 flavor 前缀：`assemble<Flavor><BuildType>`、`test<Flavor><BuildType>UnitTest`、`bundle<Flavor>Release`。单测按 flavor 源集分三处：`src/test`（flavor 无关）、`src/testApache`、`src/testGpl`。

- AGP 9.4.0、Gradle 9.6.1、daemon JDK 25、compileSdk / targetSdk 37、minSdk 26，Java 和 Kotlin 的字节码目标为 17。daemon 版本由 [gradle-daemon-jvm.properties](gradle/gradle-daemon-jvm.properties) 固定，其优先级高于 `JAVA_HOME`。修改 SDK、JDK 或 Gradle 配置前先确认。
- 修改旋转、MP4 容器、探测字段、压缩命令或任务队列时跑 host JVM 单测。实际 FFmpeg、MediaCodec、音频播放与编辑、批量取消和外部 Intent 用设备回归。可选旋转素材的制备命令见 [回归样本](D:/workspace/design/StreamClip/docs/video-processing.md#回归样本)。
- 签名、产物路径、模拟器和 Android CLI 用法见 [构建与测试](docs/build-and-test.md)。手机编译见 [Termux 构建](docs/build-on-termux-ubuntu.md)和 [DSH Go 实测](D:/workspace/design/StreamClip/docs/build-on-dsh-go.md)。

## 修改入口

| 范围 | 入口与约束 |
| --- | --- |
| 标签顺序 | 同步维护 TabOrderManager.DEFAULT_ORDER / TAB_ICONS、MainPagerAdapter、MainActivity 和 TabOrderActivity。Native 已合并为 debug 压缩页内模式（旧 native_compress 排序自动迁移）；保留 trim2 历史映射。 |
| 外部视频 | `CompressActivity`、`TrimActivity`、`ExtractActivity`、`MetadataActivity` 接收 `video/*` 的 `ACTION_VIEW`，通过 `external_video_uri` 将 URI 交给对应 Fragment。 |
| 文件选择 | SAF URI 经 `FileUtils.getPathResultFromUri()` 尝试直读，无法取得可读路径时复制到缓存。通过 `PathResult.isDirectRead` 区分两条路径。 |
| FFmpeg / FFprobe | 异步命令用 `FFmpegService.executeCommand()`。需要阻塞等待 `FFmpegSession` 的现有调用方在后台线程走 `executeTrackedSync()`，确保会话参与取消跟踪。探测字段在 `MediaProbeParser` 解析。 |
| 视频压缩与元数据 | 同步检查 `CompressConfig`、`CompressFragment` 和 `BatchTaskService`。保持 `-noautorotate`、tkhd 编码宽高、偶数缩放和单项/批量容器后处理一致。`mdta`（原陷阱 8）与 `colr`（原陷阱 9）的移植要求输出 `moov` 位于文件末尾。软编面板在 `SoftwarePanel`（`src/apache` / `src/gpl` 两份），`CompressConfig.SW_ENCODERS` 只在 `src/gpl`。见 [视频处理与元数据](D:/workspace/design/StreamClip/docs/video-processing.md)。 |
| 批量任务 | `BatchTaskService` 串行消费内存队列，取消经任务协程传到自身 FFmpeg 会话。单任务界面的 `cancelCurrentSession()` 仍会取全局最近启动的会话。见 [批量任务](D:/workspace/design/StreamClip/docs/batch-task-fix-plan.md)。 |
| 音频编辑 | `AudioEditorActivity` 基于完整 16-bit PCM 编辑。B/D 模式先显示波形，A 回退到 C。导出使用 `AudioEncoder`，播放使用 `AudioTrack`。见 [音频编辑器](D:/workspace/design/StreamClip/docs/audio-editor-design.md)。 |
| 实验性 Native 压缩 | `NativeCompressFragment` 经 `NativeVideoCompressor` 调用 `VideoController`。目标尺寸相同时复制视频流，返回值及取消有局限。见 [Native 压缩](D:/workspace/design/StreamClip/docs/native-video-compress-design.md)。 |

## 编码与协作

- 常规布局用 View Binding。新增 UI 文案同时更新中文 `res/values/strings.xml` 和英文 `res/values-en/strings.xml`。应用语言切换由 `LocaleHelper` 处理。flavor 专属文案（许可摘要、自定义命令示例）放 `src/apache/res` 与 `src/gpl/res` 同名 key 覆盖。
- 许可：仓库 [LICENSE](LICENSE) 为 Apache-2.0；`apache` flavor 仅含 LGPL 组件，`gpl` flavor 整包按 GPL-3.0 分发（[GPL_COMPLIANCE.md](GPL_COMPLIANCE.md) 仅适用于它）。组件清单在 `src/<flavor>` 的 `EditionImpl.kt`，许可全文在 `res/raw/`（x264/x265 与 GPL 版 FFmpeg 许可文本只在 `src/gpl/res/raw/`）。
- 复杂改动先规划。修改范围以任务为准，沿用现有代码风格，避免顺带重构。
- 根目录 [CHANGELOG.md](CHANGELOG.md) 与[应用内更新日志](app/src/main/assets/CHANGELOG.md) 分别维护，关于页读取后者。
- 主分支为 `main`，远程包括 GitHub 和阿里云 Codeup。提交或推送前先请用户确认。
- 仓库的 [docs 索引](docs/README.md) 收录软件说明和构建、测试等基础资料。
- 设计文档、调研、实施计划和排障记录存放在 `D:/workspace/design/StreamClip`，从 [设计文档索引](D:/workspace/design/StreamClip/docs/README.md) 进入。
