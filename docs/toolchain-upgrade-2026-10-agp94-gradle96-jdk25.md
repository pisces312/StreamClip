# 2026-10 工具链升级记录

本页记录 2026-10-31 的 Windows 验证。日常命令见 [构建与测试](build-and-test.md)。

| 项目 | 升级前 | 升级后 |
| --- | --- | --- |
| AGP | 9.2.0 | 9.4.0 |
| Gradle | 9.4.1 | 9.6.1 |
| daemon JVM | Gradle 托管的 JetBrains Java 21 | 本机 JDK 25 |
| compileSdk / targetSdk | 36 | 37 |
| Java / Kotlin 字节码 | 17 | 17 |

AGP 9.4.0 要求 Gradle 至少 9.6.0，需同时更新插件和 wrapper。仅调整 `JAVA_HOME` 时，Gradle 仍读 `gradle/gradle-daemon-jvm.properties` 的 daemon 版本约束。升级时把 `toolchainVersion` 改为 25，并去除绑定自动下载来源的 `toolchainUrl.*`，由本机 JDK 满足约束。

## 当时的验收记录

| 检查 | 结果 |
| --- | --- |
| `gradlew --version` | Gradle 9.6.1，daemon 要求 Java 25 |
| daemon 进程 | Windows 进程路径为 `D:\dev\jdk-25\bin\java.exe` |
| `:app:assembleDebug` | Kotlin、Java 编译，D8 和 desugaring 均成功 |
| `:app:testDebugUnitTest` | 15 项中 14 项通过，1 项因缺可选真视频素材跳过 |
| `:app:assembleRelease` | R8、资源缩减、lintVital 和 desugaring 均成功 |
| APK 元数据 | compileSdk / targetSdk 均为 37 |
| build-tools 36.0.0 / 37.0.0 | `zipalign`、`apksigner sign` 和 `verify` 退出码均为 0，JDK 25 下出现 Conscrypt 的原生访问告警 |

编译与签名验证是在 Windows 完成。Android 17 的存储、权限、后台 Service 和外部 Intent 行为需在设备上检查。aarch64 手机构建的限制见 [Termux + proot Ubuntu](build-on-termux-ubuntu.md)。原始日志摘要与升级方案可用 `git show d75029fa70a0:docs/toolchain-upgrade-2026-10-agp94-gradle96-jdk25.md` 查阅。
