# Termux + proot Ubuntu 构建

历史可用环境是 Android arm64 手机、Termux 内的 Ubuntu 24.04 aarch64、AGP 8.9、Android platform 36 与社区 aarch64 build-tools。仓库当前使用 AGP 9.4.0、Gradle 9.6.1、daemon JDK 25、SDK 37。该组合已在 [DSH Go 的 proot Ubuntu 上验证 debug 构建和单测](build-on-dsh-go.md)，Termux 环境需核对下列工具路径。Windows 流程见 [构建与测试](build-and-test.md)。

## 当前脚本前置条件

- 使用 aarch64 的 JDK、SDK 和工具。正常构建遵循 daemon JDK 25 的固定版本。脚本默认的 JDK 21 只供试验回退，使用前需在本地副本临时移走 `gradle/gradle-daemon-jvm.properties`，完成后恢复。当前 AGP 在此回退环境中的兼容性尚待验证。
- [scripts/build-termux.sh](../scripts/build-termux.sh) 检查 `$ANDROID_HOME/platforms/android-37` 和可执行的 `$ANDROID_HOME/build-tools/35.0.0/aapt2`。如果安装包把 SDK 目录命名为 `android-37.0`，脚本的目录检查也需要与安装结果对齐。
- 脚本通过 `-Pandroid.aapt2FromMavenOverride` 指向本地 aarch64 aapt2。此前使用过社区 35.0.2 的静态 aarch64 工具，按脚本预期装入 `build-tools/35.0.0`。该组合与 AGP 9.4.0 / SDK 37 的兼容性尚待验证。签名还需要可执行的 `zipalign` 和 `lib/apksigner.jar`。
- 构建默认单 worker，debug 堆 1536 MB，release 4096 MB。SD 卡共享存储可能不允许执行脚本，用 `bash` 启动，仓库的 wrapper 也由脚本通过 `bash` 调用。

## 调用方式

准备好 Android SDK 后，在仓库根目录执行：

```bash
export ANDROID_HOME="$HOME/android-sdk"
export JAVA_HOME=/path/to/aarch64-jdk-25
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/platform-tools:$PATH"

bash ./scripts/build-termux.sh debug
```

若使用本地 `local.properties`，让 `sdk.dir` 与 `ANDROID_HOME` 指向同一套 SDK。签名构建由 `bash ./scripts/build-termux.sh release` 发起，使用 `STREAMCLIP_KEYSTORE`、`KEY_STORE_PASSWORD` 和可选的 `KEY_ALIAS`（默认 `pisces312`）。

脚本将打包产物复制到仓库根目录，文件名为 `StreamClip-v<版本>-debug.apk` 或 `StreamClip-v<版本>-release-signed.apk`。可以用文件管理器或 `adb install -r <APK>` 安装。Debug 包名以 `.debug` 结尾，可和 release 并存。

历史环境的旧工具下载地址和配置可用 `git show d75029fa70a0:docs/build-on-termux-ubuntu.md` 查阅。
