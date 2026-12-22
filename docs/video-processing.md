# 视频处理与元数据

## 探测、裁剪和合并

- `FFmpegService.probeMediaInfo()` 调用 ffprobe，`MediaProbeParser` 将流和格式 JSON 映射到 `MediaInfo`，并从容器读取 `mdta`。色彩矩阵的 JSON 字段为 `color_space`，字段缺失或为 `unknown` 时按空值处理。
- 视频信息取 ffprobe 返回的第一条非封面视频流。压缩页的拍摄日期取格式标签 `creation_time`。当前 `MediaInfo.fileCreationTime` 也返回这一标签，界面上的文件创建日期可能和拍摄日期相同。
- 裁剪走 `-c copy -map_metadata 0 -f mov`。合并走 concat demuxer 和流复制，再尝试用首个输入的格式标签重新封装。两条路径均未实现厂商 `mdta` box 移植。

## 压缩、缩放与旋转

`CompressConfig` 生成命令，`CompressFragment` 和 `BatchTaskService` 负责 FFmpeg 成功后的容器处理。

- 确认源视频是 8-bit 4:2:0 且未标记为 HDR 时，MediaCodec 先用 `yuv420p`。编码器配置失败时用 `nv12` 重试一次。其他输入用 `-pix_fmt +<源像素格式>` 和 `format` 滤镜锁定格式，无法探测时用 `-pix_fmt +`。编码器不支持该格式时任务失败，以免 FFmpeg 自动降低位深或色度采样。
- 单项和批量压缩共用重试逻辑。批量仍可将其他失败按原命令重试一次。取消会结束对应任务的 FFmpeg 会话和待执行的重试。FFmpeg 写入同目录临时文件，编码成功后才发布输出。
- 压缩显式映射探测到的主视频流。启用音频时映射所有音轨，无音轨的输入也可压缩。「复制」按原样复制各音轨，选择其他音频编码器时对每条音轨应用设置。
- 选择原始分辨率时不加缩放滤镜。1.5×、2.25×、3× 选项按输入编码尺寸缩放并向下对齐至偶数。`scale=trunc(iw/factor/2)*2:trunc(ih/factor/2)*2` 避免 MediaCodec 收到奇数宽高。例如 720×1582 缩小 2.25× 为 320×702。
- 单选 UI 根据 `MediaInfo.displayWidth` / `displayHeight` 预览缩放尺寸。多选按各自的输入尺寸处理，UI 只显示倍率与近似比例。
- `-noautorotate` 保持输入像素方向。FFmpeg 重编码路径不会像流复制一样转带 display matrix，所以选择“保持不变”时用 `Mp4RotationUtils.copyRotation()` 恢复源矩阵。90°、180°、270° 用 `setRotation()` 写矩阵。0° 当前直接返回成功，依赖重编码后的默认单位矩阵。
- ffprobe 的 rotation 符号与 `setRotation()` 的顺时针角度相反。例如 ffprobe 的 -90° 对应顺时针 90°。判断 UI 横竖方向使用 `MediaInfo.normalizedRotation`。复制旋转时使用源矩阵的 9 个字段，编码尺寸改变时按比例调整 tx/ty。同样的旋转也可能有不同的平移量，例如微信样本的 tx 为 `2160 << 16`，相机样本为 0。
- `tkhd` 宽高始终保持编码尺寸，旋转由矩阵表达。Android 缩略图可能按 `tkhd` 宽高缩放画面，交换宽高会压扁竖拍缩略图。解析视频轨优先根据 `mdia/hdlr = vide` 识别，只有缺少 handler 时才回退到音量和尺寸启发式。
- 解析 ISO BMFF box 头时，先识别 `size == 1` 对应的 64 位 `largesize`，再检查普通 box 的最小长度。`size == 0` 表示延伸至末尾。小文件同样可能有 64 位 `mdat`，早期实现曾因此跳过后续的 `moov`。

## 容器色彩与厂商元数据

压缩启用元数据复制时，单项和批量路径都在旋转处理后调用 `Mp4MetadataUtils.copyColorTag()`、`copyCameraMetadata()`，然后扫描输出、处理时间戳。

- **厂商 mdta。** 相机和镜头键位于 `moov/meta` 或 `moov/udta/meta` 的 `keys` / `ilst`，例如 `com.honor.lens.model`、`com.honor.product.model` 和 `com.apple.quicktime.lens_model`。MOV muxer 默认只写固定的 4cc 标签，`-map_metadata 0` 无法写出这些厂商键。`copyCameraMetadata()` 追加 handler 为 `mdta` 的原始 `meta`，跳过 iTunes 的 `mdir`。
- **位置。** 压缩用 `-f mov` 让 muxer 写入 Android 读取位置使用的 `©xyz`。保持默认的 MOV 元数据写法，`-movflags +use_metadata_tags` 会切换写入分支并丢掉 `©xyz`，还可能把品牌字段写成重复键。
- **色彩。** 容器 `colr` 与码流 VUI 可以不同。荣耀样本的容器字段为 bt470bg / bt709 / smpte170m，HEVC VUI 为 bt709 / sRGB / bt709。MOV/MP4 的 ffprobe 流信息可反映容器标签，裸流探测可用来单独核对 VUI。项目复制源 `colr`，保留编码器写出的 VUI。不要为保留标签在压缩命令中重新加入 `-color_*` 参数。
- **容器结构。** 两种移植都要求目标 `moov` 是最后一个顶层 box，遇到前置 `moov` 时返回失败，以免移动媒体数据并破坏 `stco` / `co64` 偏移。压缩默认不加 `+faststart`。`colr` 位于 VisualSampleEntry 头部后的 78 字节固定数据之后。插入或替换时，sample entry、`stsd`、`stbl`、`minf`、`mdia`、`trak` 和 `moov` 都需要更新尺寸。

## 编辑标签

元数据页用 `MetadataService` 将变更的标签写入新文件。命令使用 `-map_metadata 0` 和 `-c copy`，结果以 FFmpeg 返回码为准。这条路径目前没有额外的厂商 `mdta` box 移植。

## 回归样本

- 跑 `:app:testApacheDebugUnitTest` 与 `:app:testGplDebugUnitTest`，重点关注 `Mp4RotationUtilsTest`、`Mp4MetadataUtilsTest`、`Mp4ColorTagTest`、`MediaProbeParserTest`、`MediaInfoColorTest` 和 `CompressConfigTest`。
- 真机比较单项与批量压缩的方向、缩略图、拍摄时间和容器标签。覆盖竖拍源文件、`moov` 在 64 位 `mdat` 之后的文件，以及 `colr` 和 VUI 不一致的素材。验证信息卡时也可用一份内嵌封面与实际画面尺寸不同的素材。
- 用双音轨素材核对音轨数量和语言标签。用 10-bit SDR 与 HDR 素材核对输出位深或明确的失败结果。MediaCodec 兼容性回归覆盖首次配置失败、NV12 重试和取消。
- 手动复核可准备 `test_data/neg90_mdat32.mp4` 和 `test_data/neg90_mdat64_raw.mp4`。前者为前置 `moov` 加 32 位 `mdat`，后者为 64 位 `mdat` 加后置 `moov`。Windows 上可先按下面的命令流复制裁出样本。

```powershell
$streamclipFfmpeg = "D:\dev\ffmpeg\bin\ffmpeg.exe"
New-Item -ItemType Directory -Path test_data -Force | Out-Null
& $streamclipFfmpeg -y -ss 3 -t 1 -i "E:\mmexport1793363542958.mp4" `
    -map 0:v:0 -map 0:a:0 -c copy -movflags +faststart test_data/neg90_mdat32.mp4
& $streamclipFfmpeg -y -ss 3 -t 1.5 -i "E:\VID_20261026_202905.mp4" `
    -map 0 -c copy test_data/neg90_mdat64_raw.mp4
```

如果第二份输出的 `mdat` 是普通 32 位头，需将它改为 `[size=1]["mdat"][64 位 largesize]`，并给指向该 `mdat` 的样本块偏移加 8 字节。完成后用 ffprobe 确认显示矩阵对应 -90°，并完整解码一次。真实样本的尺寸、矩阵与预期值见 `Mp4RotationUtilsTest`。
