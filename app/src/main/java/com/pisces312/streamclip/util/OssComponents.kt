package com.pisces312.streamclip.util

import com.pisces312.streamclip.BuildConfig
import com.pisces312.streamclip.R
import com.pisces312.streamclip.flavor.EditionImpl

/**
 * 一个开源组件在「关于 → 开源许可」里的登记项。
 *
 * [version] 必须是**构建时实际使用的版本**，而不是文档里写过的版本：
 * 原生库以 `ffmpeg-kit/src` 下的源码目录与 Maven 坐标 `io.github.pisces312:ffmpeg-kit-next`
 * 为准，Java 依赖以 `app/build.gradle.kts` 为准。升级依赖时同步改这里，否则关于页会撒谎。
 */
data class OssComponent(
    val name: String,
    val version: String,
    val license: String,
    val licenseRes: Int,
    val url: String,
    /** 详情页顶部的补充说明：Maven 坐标、提交号、构建开关等。 */
    val coordinate: String? = null
) {
    /** 列表项文案，例如 `FFmpeg · 8.1.3 — GPL-3.0` */
    val label: String get() = "$name · $version — $license"
}

/**
 * 开源组件清单 —— 关于页「开源许可」的唯一数据源。
 *
 * 收录范围：**实际打包进 APK 的全部开源代码**。
 * - 原生层：编进 `libffmpegkit.so` / `libav*.so` 的静态库（清单随 flavor 不同，见
 *   `src/apache` / `src/gpl` 的 [EditionImpl]）
 * - Java 层：`app/build.gradle.kts` 里的 `implementation` 与 `coreLibraryDesugaring`
 *
 * 系统框架（Android SDK）与自研代码不在列。新增依赖时，在 [all] 里补一条，
 * 同时把许可全文放进 `res/raw/`。
 */
object OssComponents {

    /** native 未加载或返回值无法解析时的兜底版本（FFmpeg 源码版本，两个 flavor 相同）。 */
    private val FFMPEG_VERSION_FALLBACK = if (BuildConfig.FFMPEG_KIT_LOCAL_91) "9.1" else "9.0.2"

    private val VERSION_PATTERN = Regex("""\d+\.\d+(?:\.\d+)?""")

    /**
     * FFmpeg 版本优先在运行时向 native 层取，换 AAR 时无需改代码；
     * 取不到（native 未加载、ABI 不支持）则回退到编译期已知版本。
     */
    private val ffmpegVersion: String by lazy {
        runCatching {
            com.arthenica.ffmpegkit.FFmpegKitConfig.getFFmpegVersion()
                ?.let { VERSION_PATTERN.find(it)?.value }
        }.getOrNull() ?: FFMPEG_VERSION_FALLBACK
    }

    /**
     * 全部组件，按「原生层 → Java 依赖」排序。
     * 原生层在前，因为它们是许可义务的主要来源。
     */
    fun all(): List<OssComponent> = EditionImpl.nativeLibraries(ffmpegVersion) + javaDependencies + visualAssets

    private val visualAssets = listOf(
        OssComponent(
            name = "Google Material Symbols Outlined",
            version = "movie_edit (24px SVG)",
            license = "Apache-2.0",
            licenseRes = R.raw.license_apache2,
            url = "https://github.com/google/material-design-icons/blob/master/symbols/web/movie_edit/materialsymbolsoutlined/movie_edit_24px.svg",
            coordinate = "Original Google SVG converted to VectorDrawable; color, viewport and scale adapted."
        )
    )

    /** `app/build.gradle.kts` 中声明的第三方 Java/Kotlin 依赖。 */
    private val javaDependencies: List<OssComponent>
        get() = listOf(
            OssComponent(
                name = "AndroidX Core",
                version = "1.18.0",
                license = "Apache-2.0",
                licenseRes = R.raw.license_apache2,
                url = "https://developer.android.com/jetpack/androidx/releases/core",
                coordinate = "androidx.core:core-ktx:1.18.0"
            ),
            OssComponent(
                name = "AndroidX AppCompat",
                version = "1.7.1",
                license = "Apache-2.0",
                licenseRes = R.raw.license_apache2,
                url = "https://developer.android.com/jetpack/androidx/releases/appcompat",
                coordinate = "androidx.appcompat:appcompat:1.7.1"
            ),
            OssComponent(
                name = "AndroidX Activity",
                version = "1.13.0",
                license = "Apache-2.0",
                licenseRes = R.raw.license_apache2,
                url = "https://developer.android.com/jetpack/androidx/releases/activity",
                coordinate = "androidx.activity:activity-ktx:1.13.0"
            ),
            OssComponent(
                name = "AndroidX ConstraintLayout",
                version = "2.2.1",
                license = "Apache-2.0",
                licenseRes = R.raw.license_apache2,
                url = "https://developer.android.com/jetpack/androidx/releases/constraintlayout",
                coordinate = "androidx.constraintlayout:constraintlayout:2.2.1"
            ),
            OssComponent(
                name = "AndroidX Lifecycle",
                version = "2.10.0",
                license = "Apache-2.0",
                licenseRes = R.raw.license_apache2,
                url = "https://developer.android.com/jetpack/androidx/releases/lifecycle",
                coordinate = "androidx.lifecycle:lifecycle-runtime-ktx:2.10.0\n" +
                    "androidx.lifecycle:lifecycle-viewmodel-ktx:2.10.0"
            ),
            OssComponent(
                name = "AndroidX DocumentFile",
                version = "1.0.1",
                license = "Apache-2.0",
                licenseRes = R.raw.license_apache2,
                url = "https://developer.android.com/jetpack/androidx/releases/documentfile",
                coordinate = "androidx.documentfile:documentfile:1.0.1"
            ),
            OssComponent(
                name = "Material Components",
                version = "1.13.0",
                license = "Apache-2.0",
                licenseRes = R.raw.license_apache2,
                url = "https://github.com/material-components/material-components-android",
                coordinate = "com.google.android.material:material:1.13.0"
            ),
            OssComponent(
                name = "AndroidX Media3",
                version = "1.6.1",
                license = "Apache-2.0",
                licenseRes = R.raw.license_apache2,
                url = "https://developer.android.com/jetpack/androidx/releases/media3",
                coordinate = "androidx.media3:media3-exoplayer:1.6.1\n" +
                    "androidx.media3:media3-ui:1.6.1\n" +
                    "androidx.media3:media3-common:1.6.1"
            ),
            OssComponent(
                name = "MP4Parser (isoparser)",
                version = "1.0.6",
                license = "Apache-2.0",
                licenseRes = R.raw.license_apache2,
                url = "https://github.com/sannies/mp4parser",
                coordinate = "com.googlecode.mp4parser:isoparser:1.0.6 — MP4 容器解析"
            ),
            OssComponent(
                name = "AspectJ Runtime",
                version = "1.8.2",
                license = "EPL-1.0",
                licenseRes = R.raw.license_epl1,
                url = "https://eclipse.dev/aspectj/",
                coordinate = "org.aspectj:aspectjrt:1.8.2 — MP4Parser 运行时依赖（由 POM 传递带入）"
            ),
            OssComponent(
                name = "Desugar JDK Libs",
                version = "2.1.4",
                license = "GPL-2.0 (Classpath Exception)",
                licenseRes = R.raw.license_gpl2,
                url = "https://developer.android.com/studio/write/java8-support",
                coordinate = "com.android.tools:desugar_jdk_libs:2.1.4 — core library desugaring"
            )
        )
}
