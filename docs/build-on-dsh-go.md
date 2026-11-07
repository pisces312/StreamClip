# 在 DSH Go（手机 proot Ubuntu）上编译 StreamClip

> 适用场景：不装 Termux，直接在 DSH Go 手机 App 自带的 Ubuntu 24.04（proot、免 Root、aarch64）环境里搭建开发环境、编译、构建 APK，全程不出手机。
> 与 `build-on-termux-ubuntu.md` 互补：SDK 做法相通，但本文记录 2026-11-07 的实测过程，多了 JDK 25 直装、SDK Minor 版本目录命名等新情况和几个坑。
>
> 实测环境：DSH Go 内置 Ubuntu 24.04 (noble) aarch64 · AGP 9.4.0 · Gradle 9.6.1 · compileSdk 37 · JDK 25

## 0. 环境概览

- DSH Go App 内置 Ubuntu 24.04（proot，免 Root），默认工作目录 `/root/workspace`，手机内部存储挂载在 `/sdcard`。
- 磁盘、内存充足（实测机器 363 GB 空闲 / 3.5 GB 可用内存），无需像小内存机器那样缩手缩脚，但 Gradle 仍按脚本限单 worker。
- 产出 APK 放到 `/sdcard/Download/DSH-Go/`，手机文件管理器即可点开安装。

## 1. 基础包

```bash
export DEBIAN_FRONTEND=noninteractive
apt-get update
apt-get install -y openjdk-25-jdk-headless android-sdk android-sdk-platform-tools \
  unzip curl ca-certificates
```

### 坑 1：proot 环境缺 man 目录，dpkg 配置失败

`openjdk-*` 的 postinst 里 `update-alternatives` 要建 `/usr/share/man/man1/java.1.gz` 软链，
proot 环境里该目录不存在，报 `error creating symbolic link ... No such file or directory`，
之后所有依赖它的包（gradle、android-sdk 等）都停在 "not fully installed"。
修复：

```bash
mkdir -p /usr/share/man/man1
dpkg --configure -a
```

### 关于 JDK 版本

- **JDK 25 已进入 Ubuntu 24.04 源**（`openjdk-25-jdk-headless` 25.0.4.1），直接装即可。
  因此**不需要**像 `build-on-termux-ubuntu.md` 第 6 节说的临时移走
  `gradle/gradle-daemon-jvm.properties`：`JAVA_HOME` 指向 JDK 25 就满足 `toolchainVersion=25`。
- `android-sdk` 包自带的 build-tools 只有 29.0.3，且 `29.0.3` 是指向 `debian` 的符号链接，
  后面复制时要用 `cp -rL` 否则拷过去是悬空链接。

## 2. Android SDK（platform 37 + build-tools 37）

Google 的 cmdline-tools 是纯 Java，aarch64 上可以直接跑，比手工拼 SDK 目录可靠：

```bash
export ANDROID_HOME=$HOME/android-sdk
mkdir -p $ANDROID_HOME/cmdline-tools

curl -sSL -o /tmp/clt.zip \
  https://dl.google.com/android/repository/commandlinetools-linux-13114758_latest.zip
unzip -q /tmp/clt.zip -d /tmp/clt
mv /tmp/clt/cmdline-tools $ANDROID_HOME/cmdline-tools/latest

yes | $ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager --sdk_root=$ANDROID_HOME --licenses

$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager --sdk_root=$ANDROID_HOME \
  "platforms;android-37.0" "build-tools;37.0.0" "platform-tools"
```

### 坑 2：平台目录名是 `android-37.0`，不是 `android-37`

compileSdk 37 对应 SDK Minor 版本命名，sdkmanager 装出来的目录是 `platforms/android-37.0`。
而 `build-termux.sh` 检查的是 `platforms/android-37`，补一个软链兼容（AGP 日志会提示
`inconsistent location` 警告，无害）：

```bash
ln -sfn android-37.0 $ANDROID_HOME/platforms/android-37
```

## 3. aarch64 aapt2 覆盖（必须）

AGP 默认从 Maven 下载的 aapt2 是 x86_64，手机上跑不起来（`AAPT2 ... Daemon startup failed`）。
用社区 aarch64 版覆盖（lzhiyong 35.0.2，社区目前最新）：

```bash
curl -sSL -o /tmp/sdk-tools.zip \
  https://github.com/lzhiyong/android-sdk-tools/releases/download/35.0.2/android-sdk-tools-static-aarch64.zip
unzip -q /tmp/sdk-tools.zip -d /tmp/sdk-tools

# build-termux.sh 硬编码使用 build-tools/35.0.0：
# 以 Debian 包的 jar/脚本为基底（apksigner.jar 等架构无关），再用 aarch64 native 覆盖
cp -rL /usr/lib/android-sdk/build-tools/29.0.3 $ANDROID_HOME/build-tools/35.0.0
for f in aapt aapt2 aidl zipalign dexdump split-select; do
  cp -f /tmp/sdk-tools/build-tools/$f $ANDROID_HOME/build-tools/35.0.0/$f
  cp -f /tmp/sdk-tools/build-tools/$f $ANDROID_HOME/build-tools/37.0.0/$f
done
chmod +x $ANDROID_HOME/build-tools/35.0.0/* $ANDROID_HOME/build-tools/37.0.0/aapt2

# release 签名要用的 apksigner.jar 补到脚本期望的位置
mkdir -p $ANDROID_HOME/build-tools/35.0.0/lib
cp -f /usr/share/java/apksigner.jar $ANDROID_HOME/build-tools/35.0.0/lib/apksigner.jar
```

验证：

```bash
$ANDROID_HOME/build-tools/37.0.0/aapt2 version   # 能打印版本即 aarch64 可执行
ls $ANDROID_HOME/platforms/android-37.0/android.jar
```

## 4. 环境变量与项目配置

`~/.bashrc`：

```bash
export JAVA_HOME=/usr/lib/jvm/java-25-openjdk-arm64
export ANDROID_HOME=$HOME/android-sdk
export ANDROID_SDK_ROOT=$ANDROID_HOME
export PATH=$JAVA_HOME/bin:$ANDROID_HOME/platform-tools:$ANDROID_HOME/cmdline-tools/latest/bin:$PATH
```

`local.properties`（已 gitignore）：

```properties
sdk.dir=/root/android-sdk
```

## 5. 构建

```bash
bash ./scripts/build-termux.sh debug      # 或 release（需签名环境变量）
```

### 坑 3（2026-11-07 已修）：build-termux.sh 的 PROJECT_DIR

原写法 `PROJECT_DIR="$(cd "$(dirname "$0")" && pwd)"` 取到的是 `scripts/` 自身，
`$PROJECT_DIR/app`、`./gradlew` 全部找不到。已改为：

```bash
PROJECT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
```

### 实测结果与可忽略警告

- 首次构建 `assembleDebug`：4 分 54 秒，产物 `StreamClip-v2.3.0-debug.apk`（41 MB）。
- `:app:testDebugUnitTest`：43 秒，全部通过。
- 日志里这些警告可忽略：
  - `The option setting 'android.aapt2FromMavenOverride=...' is experimental`；
  - `Observed package id ... in inconsistent location`（软链 / Debian 基底所致）；
  - AGP 自动安装 build-tools 36（x86_64 二进制）：只有 aapt2 会被真正执行，已 override，不影响；
  - `Unable to strip the following libraries ...`（ffmpeg .so 原样打包，正常）。

## 6. 安装到手机

```bash
mkdir -p /sdcard/Download/DSH-Go
cp -f StreamClip-v2.3.0-debug.apk /sdcard/Download/DSH-Go/
```

文件管理器进入「下载/DSH-Go」点开安装。debug 包名带 `.debug` 后缀，可与正式版共存。

## 7. DSH Go 环境特性备忘

- **会话共享**：同一台手机上所有对话/会话共用这个 Linux 环境——JDK、Android SDK、apt 包、
  `/root/workspace` 下的项目互相可见，搭一次到处能用。
- **App 更新换了运行时**：只保留 `/root`。`/root/android-sdk` 和项目代码都在 `/root` 下不受影响，
  但 apt 装的 JDK 会丢，重跑第 1 节的安装命令即可（注意坑 1 可能重现）。
- **重置 / 卸载运行环境**：删除整个 `/root`，SDK、项目、配置全部丢失，需要按本文重搭。
- 给手机用户的产出放 `/sdcard/Download/DSH-Go/`，文件管理器才能直接看到。
