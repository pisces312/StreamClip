# StreamClip 开发文档

仓库级开发约定见 [AGENTS.md](../AGENTS.md)，版本记录见 [CHANGELOG.md](../CHANGELOG.md)，面向用户的功能说明见 [README.zh.md](../README.zh.md)。

| 主题 | 文档 |
| --- | --- |
| Windows 构建、签名、模拟器、单测 | [构建与测试](build-and-test.md) |
| 手机上的 aarch64 构建 | [Termux + proot Ubuntu](build-on-termux-ubuntu.md)、[DSH Go 构建实测](build-on-dsh-go.md) |
| 本地 AAR、依赖、集成与历史问题 | [FFmpeg 集成](ffmpeg-integration.md) |
| 分辨率、旋转、色彩、相机数据与封面 | [视频处理与元数据](video-processing.md) |
| 队列状态、取消与重试 | [批量任务](batch-task-fix-plan.md) |
| 波形、选区、PCM 与导出 | [音频编辑器](audio-editor-design.md) |
| MediaCodec 实验路径 | [Native 压缩](native-video-compress-design.md) |
| JNI 日志、tombstone 与符号化 | [Native 崩溃排查](capture-native-crash-log.md) |
| AGP / Gradle / JDK 升级实测 | [2026-10 工具链升级记录](toolchain-upgrade-2026-10-agp94-gradle96-jdk25.md) |

## 查阅归并前的文档

旧设计、实施计划和原始故障日志可从归并前的提交 `d75029fa70a0` 查阅。例如：

```bash
git ls-tree -r --name-only d75029fa70a0 docs
git show d75029fa70a0:docs/rotation-design.md
```
