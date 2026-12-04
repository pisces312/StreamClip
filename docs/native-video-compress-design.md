# 实验性 Native 视频压缩

`native_compress` 仅出现在 debug 默认标签中，路径独立于 [FFmpeg 压缩](video-processing.md#压缩缩放与旋转)，未接入批量队列。

## 实现入口

| 组件 | 职责 |
| --- | --- |
| `NativeCompressFragment` | 枚举编码器、探测输入信息、收集尺寸等参数、管理 UI 与进度 |
| `NativeVideoCompressor` | 包装 Android 编码器查询与 Java 转换调用，为 Fragment 提供协程接口 |
| `VideoController` | 用 MediaExtractor 读取轨道，按需经 MediaCodec 与 OpenGL Surface 解码、缩放并重编码，音频轨走流复制 |
| `MP4Builder` | 写 MP4 容器，依赖本地 isoparser 1.0.6 与 aspectjrt 1.7.3 |

Java 实现源自 [vincentmi/VideoCompressor](https://github.com/vincentmi/VideoCompressor)，StreamClip 在此基础上增加 H.265、可选编码器和可调编码参数。

## 当前边界

- `VideoController.convertVideo()` 仅在目标宽高与原尺寸不同的情况下重编码视频。同尺寸分支复制视频轨，此时编码器、码率、帧率和 I 帧间隔等设置不会驱动重编码。音频也走轨道复制。
- 实际可用的 H.264 / H.265 编码器因设备而异。指定编码器时按名称创建，未指定时按 MIME 类型请求系统编码器。
- Java 方法目前固定返回 `true`，异常可能在内部捕获。验证输出时检查文件、轨道、时长及能否完整播放。取消 Fragment 协程后，已在 Java 循环运行的转换可能继续。
- 设备回归覆盖同尺寸流复制、H.264 / H.265 缩放输出，以及退页或中途取消后文件与进度的实际状态。
