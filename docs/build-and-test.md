# 构建与测试

## Windows 开发

从仓库根目录运行：

```powershell
$env:JAVA_HOME = "D:\dev\jdk-25"
$env:ANDROID_HOME = "D:\dev\android_sdk"
$env:PATH = "$env:JAVA_HOME\bin;$env:ANDROID_HOME\platform-tools;$env:PATH"

.\gradlew.bat --version
.\gradlew.bat :app:assembleApacheDebug :app:assembleGplDebug
.\gradlew.bat :app:testApacheDebugUnitTest :app:testGplDebugUnitTest
```

| 配置 | 来源 |
| --- | --- |
| AGP 9.4.0 | [根 build.gradle.kts](../build.gradle.kts) |
| Gradle 9.6.1、腾讯云镜像 | [Wrapper 配置](../gradle/wrapper/gradle-wrapper.properties) |
| daemon JDK 25，本地安装 | [Daemon JVM 配置](../gradle/gradle-daemon-jvm.properties) |
| compileSdk / targetSdk 37、minSdk 26、Java / Kotlin 目标 17 | [app/build.gradle.kts](../app/build.gradle.kts) |
| Maven 镜像 | [settings.gradle.kts](../settings.gradle.kts) |

`gradle-daemon-jvm.properties` 的版本要求优先于 `JAVA_HOME`。该文件没有工具链下载 URL，需要预装 JDK 25。工具链变更与 Android 17 运行时回归记录见 [2026-10 工具链升级记录](toolchain-upgrade-2026-10-agp94-gradle96-jdk25.md)。

## APK、AAB 与签名

- 项目有两个 `edition` flavor：`apache`（默认，未加后缀）与 `gpl`（`versionName` 加 `-gpl`）。任务名一律带 flavor 前缀：`assemble<Flavor><BuildType>`、`test<Flavor><BuildType>UnitTest`、`bundle<Flavor>Release`。
- debug APK 在 `app/build/outputs/apk/<flavor>/debug/app-<flavor>-debug.apk`（每个 flavor 两个构建类型各一份）。`:app:assemble<Flavor>Release` 生成未签名 release APK `app/build/outputs/apk/<flavor>/release/app-<flavor>-release-unsigned.apk`。Release 默认启用 R8 和资源缩减。
- 生成 AAB 可用 `.\gradlew.bat :app:bundle<Flavor>Release`，未签名产物位于 `app/build/outputs/bundle/<flavor>Release/app-<flavor>-release.aab`（`scripts/build-aab.sh [apache|gpl]`）。发布时走该应用的上传签名流程。
- Release APK 的对齐与签名参数见 [scripts/build.sh](../scripts/build.sh)（用法 `./scripts/build.sh [debug|release] [arm64] [apache|gpl] [--no-minify]`，默认 release apache）。脚本用本机 SDK 的 build-tools 34.0.0，读取 `KEY_STORE_PASSWORD`，`KEY_ALIAS` 默认 `pisces312`；产物在 `releases/StreamClip-vX.Y.Z-<flavor>-arm64-signed.apk`。可用同版本 build-tools 的 `apksigner verify --verbose <apk>` 核验签名。
- [scripts/build.sh](../scripts/build.sh) 和 [scripts/build-aab.sh](../scripts/build-aab.sh) 从脚本目录解析项目根目录。也可通过 `adb -s <设备序列号> install -r <APK 路径>` 安装。构建并安装入口见 [scripts/build-and-push.sh](../scripts/build-and-push.sh)（同样接受 `apache|gpl`，按 flavor 匹配刚生成的 APK）。
- Gradle 参数 `-PenableMinify=false -PenableShrinkResources=false` 可同时关闭 R8 和资源缩减。脚本传入的 `-PbuildAbi` 当前无 Gradle 配置读取，ABI 由 AAR 内容决定。
- 手机上的构建入口与限制见 [Termux 构建](build-on-termux-ubuntu.md)和 [DSH Go 构建实测](build-on-dsh-go.md)。

## 模拟器 UI 验证

准备一个支持 ARM 转译的 AVD。Windows 下通过 SDK 的 `emulator.exe -list-avds` 和 `emulator.exe -avd <AVD名称>` 查看和启动 AVD。通过 `adb devices` 确认设备序列号。以下示例使用本机 Android CLI：

```powershell
$streamclipAndroidCli = "D:\dev\AndroidCLI\android.exe"
& $streamclipAndroidCli run --apks=app/build/outputs/apk/apache/debug/app-apache-debug.apk --device=emulator-5554
& $streamclipAndroidCli layout --device=emulator-5554 --flat -o D:/Temp/ui.json
& $streamclipAndroidCli screen capture --device=emulator-5554 -o D:/Temp/screen.png
& $streamclipAndroidCli input tap "text=设置" --device=emulator-5554 --wait=1500
adb -s emulator-5554 shell cmd locale set-app-locales com.pisces312.streamclip.debug --user 0 --locales en-US
```

`layout` 首次运行会安装 instrumentation helper，保存树和截图时用 `-o` 写文件。点击优先用 `text=`、`id=` 或 `desc=` 选择器。语言验证至少覆盖默认中文和英文。

## 回归范围

| 改动 | 现有 host JVM 测试 |
| --- | --- |
| tkhd 旋转、64 位 box、视频轨选择 | `Mp4RotationUtilsTest` |
| 厂商 mdta、`colr` 移植与祖先 box 尺寸 | `Mp4MetadataUtilsTest`、`Mp4ColorTagTest` |
| ffprobe JSON、色彩/HDR、压缩命令 | `MediaProbeParserTest`、`MediaInfoColorTest`、`CompressConfigTest` |
| 批量取消、终态、重试 | `TaskQueueManagerTest` |
| 开源组件清单（flavor 无关部分） | `OssComponentsTest` |
| flavor 差异守门（软编/组件/GPL 入口） | `ApacheEditionTest`（`src/testApache`）、`GplEditionTest`（`src/testGpl`） |

容器测试由 `Mp4Fixture` 合成最小 MP4，无需准备真实视频。可选的手动验证素材可放在已忽略的 `test_data/`。JSON 单测依赖独立的 `org.json:json`，`unitTests.isReturnDefaultValues` 只提供 Android 桩的默认返回值。

仓库只有 host JVM 测试。实际 FFmpeg 会话、硬解/硬编、音频 PCM 播放与编辑、后台批量任务、外部 Intent、SAF 授权和相册缩略图需要设备验证。
