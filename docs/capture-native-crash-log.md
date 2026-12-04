# Native 崩溃排查

适用于 FFmpegKit 和 MediaCodec 等 Android 原生崩溃。尽量保留与 APK 同次构建、同一 ABI 和 Build ID 的未剥离 `.so`，用于将地址还原到函数和源码行。

## 抓日志

通过 USB 或 Android 无线调试连接设备。无线调试中配对端口和连接端口分别以设备显示为准。

```bash
adb devices -l
adb pair '<设备IP>:<配对端口>'
adb connect '<设备IP>:<连接端口>'
```

将下面命令的设备序列号替换为 `adb devices -l` 中的值，用 Bash 开始记录后复现崩溃：

```bash
adb -s '<设备序列号>' logcat -b all -v threadtime | tee crash_log.txt
rg -n 'Fatal signal|backtrace:|SIGSEGV|SIGABRT|BuildId:' crash_log.txt
```

保留崩溃前的 FFmpeg 命令、退出或取消顺序、系统版本、设备 ABI、应用/AAR 版本、线程、信号、fault address 和完整回溯。设备支持时也可用 `adb bugreport bugreport.zip` 导出；如果设备具有 root 权限，可检查 `/data/tombstones/`。

## 符号化

用 NDK 的 `llvm-symbolizer` 把 tombstone 上的模块内 `pc` 地址映射到对应的未剥离库：

```bash
llvm-symbolizer --obj=/path/to/unstripped/libffmpegkit.so --demangle 0x005434c
```

也可用 `ndk-stack -sym <符号目录> -dump crash_log.txt` 一次处理多帧。若只得到 `??` 或可疑的源码行，先核对 APK 与符号库的 Build ID、ABI 和回溯对应的库名。历史 8.1 系列的重复执行与 AAC 重采样案例见 [FFmpeg 集成](ffmpeg-integration.md#历史故障)。
