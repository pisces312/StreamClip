# 音频编辑器

`AudioEditorFragment` 负责选文件和选择加载模式，`AudioEditorActivity` 持有播放、选区、撤销和导出状态。录音入口目前是占位。

## 解码、波形与播放

| 模式 | 当前路径 |
| --- | --- |
| A | 流式模式占位，运行时回退到 C |
| B | `FastWaveformLoader` 先抽样生成近似波形，随后完成 PCM 解码 |
| C | `AudioDecoder` 通过 MediaExtractor / MediaCodec 解码，`WaveformProcessor` 从 PCM 生成波形 |
| D | `FFmpegWaveformLoader` 先用 FFmpeg 算波形，随后解码完整 PCM |

播放和剪辑使用完整的 16-bit PCM，B/D 的预览可以先显示，PCM 就绪后才能播放。`AudioPlayer` 用 `AudioTrack` 和播放线程输出，`WaveformView` 管理波形绘制和缩放。Activity 将选区像素换算为播放与导出的时间范围。

## 选区与编辑

| 操作 | 当前行为 |
| --- | --- |
| 加载或全选 | 选中整段音频，光标位于开头 |
| 播放及暂停 | 有有效选区时每次点播放从选区起点开始，无有效选区时从光标播到末尾。暂停停在当前光标，轮询到终点后界面回到选区起点或开头 |
| 波形触摸 | 播放中触摸会提示先暂停。暂停后可拖出选区、拖动边界，或点击选区内定位光标并保留选区，长按选区可打开编辑菜单 |
| 删除或仅保留选区 | Activity 修改 PCM 并重建波形。删/留按钮始终显示，仅在选区有效时启用。撤销当前只恢复范围和选区坐标，未保存或恢复已剪掉的 PCM |
| 视图操作 | 支持缩放、适应屏幕、滚动。验证操作前后光标和选区依旧对应预期时间 |

当前 `startPlayback()` 有选区时重新从选区起点播，早期场景表里“暂停后从光标继续”的条目属于原设计。修改播放范围时一并核对 `AudioPlayer` 和 Activity 的终点轮询。

## 导出

1. `OpenDocumentTree` 获取目标目录，尝试持久化 URI 授权，并记住上次目录。无法复用目录时重新弹出选择器。
2. 有有效选区时导出选区，否则导出当前音频范围。`AudioEncoder` 把该段 PCM 写成临时 WAV，然后走 `FFmpegService.executeTrackedSync()`。编码会话启动时传入会话句柄供取消。
3. 编码成功后将缓存文件复制到 SAF 目标。编码失败或发生异常时清理临时输出和已创建的目标文档。
4. 支持 MP3、FLAC、M4A/AAC、WAV 和 Opus。Opus 使用 AAR 内置的实验编码器，命令保留 `-strict -2` 和 48 kHz 重采样。

设备回归覆盖 B/D 的预览和就绪状态、反向拖选和边界调整、选区播到终点、删/留与撤销、目录复用、44.1 kHz 源转 Opus、导出失败后的目标清理。
