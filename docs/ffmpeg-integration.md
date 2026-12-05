# FFmpeg 集成

## 依赖与构建

StreamClip 2.3.1 起从 Maven Central 引入 `io.github.pisces312:ffmpeg-kit-next:9.0.2`（本项目自编译，源码见 [pisces312/ffmpeg-kit-next](https://github.com/pisces312/ffmpeg-kit-next) 的 `pisces/v9.0.2` 分支），内含 FFmpeg n9.0.2，仅提供 `arm64-v8a`。Android API 包名仍为 `com.arthenica.ffmpegkit`。仓库内不再附带 AAR（预编译二进制会被 F-Droid scanner 拒收）；POM 声明的 `com.arthenica:smart-exception-java:0.2.1` 由传递依赖带入，[app/build.gradle.kts](../app/build.gradle.kts) 仍显式声明一份以固定版本。

| 组件 | 当前构建 |
| --- | --- |
| FFmpegKitNext | 9.0.2，`pisces312/ffmpeg-kit-next` 的 `pisces/v9.0.2` 分支 |
| FFmpeg | n9.0.2，启用 GPL、version3、MediaCodec、JNI、zlib |
| x264 / x265 | x264 `b35605a`（BUILD 165），x265 4.2（BUILD 216） |
| LAME / libiconv | LAME 4.0（`RELEASE__4_0`，禁用 decoder）、libiconv 1.17 |
| cpu_features | 0.11.0 |
| 工具链 | WSL Ubuntu、NDK r27d（API 26）；AAR 子项目用 AGP 8.13.2 / Gradle 9.4.1 |

本机 AAR 源码在 `D:\3rd-party-projects\ffmpeg-kit-next`，构建参数、产物和已跑的验收项见该仓库的 `docs/android-aar-build-plan-v9.0.2.md`。其中首轮构建用 LAME 3.100，当前 AAR 使用后续重编的 4.0。源码地址、许可和分发信息以 [GPL_COMPLIANCE.md](../GPL_COMPLIANCE.md) 为准。AAR 未内置 libopus，音频编辑器使用 FFmpeg 内置 Opus 编码器。

## 调用与取消

- `FFmpegService.executeCommand()` 把 `FFmpegKit.executeAsync()` 包在可取消协程中。协程取消时按对应 session ID 调用 FFmpegKit 取消。
- `executeTrackedSync()` 用异步会话和 latch 同步等待，提供原始 `FFmpegSession` 并跟踪运行中的会话。需从后台线程调用，现有调用方为 `MetadataService`、`AudioEncoder` 和 `FFmpegWaveformLoader`。
- `activeSessions` 跟踪活跃会话。`cancelCurrentSession()` 按启动先后取消最新的会话，批量任务并行于单任务时可能被全局取消按钮命中。
- `FFmpegService.probeMediaInfo()` 用 `FFprobeKit.execute()` 同步探测，JSON 映射与容器读取由 `MediaProbeParser` 负责。旋转与容器标签约束见 [视频处理与元数据](video-processing.md)。

## 升级、回退与验证

升级次序为本地 8.1 → 8.1.3 → FFmpegKitNext 9.0.2。迁移到 next 后由上游维护 fftools 的适配。next 为会话隔离部分 fftools 状态，并在 worker 线程间传递上下文，设备上仍需回归实际并发和取消流程。

回退到旧版 8.1.3 时需要自行准备 AAR（仓库内已不再保留任何预编译二进制）：放到 `app/libs/` 后把依赖改回 `files("libs/ffmpeg-kit-8.1.3.aar")` 并移除 next 新增的 smart-exception 依赖，同时核对开源组件清单与构建记录。切换 AAR 后，在 arm64 设备上核对：

- FFmpeg / FFprobe 命令可运行，连续两次压缩稳定，批量与单项并行时取消指定任务。
- 快速裁剪、concat 合并、音频提取、软件编码和 MediaCodec 编码，检查时长、时间戳、关键帧和播放。
- 检查旋转、GPS、`mdta`、`colr` 和设备缩略图。试跑音频重采样、Opus 导出及用户常用自定义命令。重点检查依赖旧 CLI 选项的命令。

## 历史故障

| 旧版症状 | 证据与排查方向 |
| --- | --- |
| 自编译 8.1 在同进程第二次压缩触发 SIGSEGV | 两份记录指向同一回溯 `map_auto_video → create_streams → of_open`。排查指向 `ffmpeg_cleanup()` 释放全局数组后仍残留计数。旧分析建议核对 `nb_input_files`、`nb_output_files` 等状态是否随会话重置。 |
| 旧版 AAC 某些重采样组合会闪退 | 实验中同一素材保持原采样率、仅改码率可成功，添加 `-ar` 后复现。重采样路径是排查重点，NEON、编译参数与具体崩溃函数仍需同版本 tombstone 验证。压缩配置默认复制音频采样率。 |
| 早期 8.1.3 压缩一开始就 abort | 日志为 `Binder threadpool cannot be shrunk after starting`。后续 AAR 只确保 Binder 线程池已启动。 |

故障取证见 [Native 崩溃排查](capture-native-crash-log.md)。完整旧调研、堆栈及各候选方案可从[归并前的版本](README.md#查阅归并前的文档)查阅。
