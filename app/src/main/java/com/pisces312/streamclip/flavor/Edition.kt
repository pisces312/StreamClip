package com.pisces312.streamclip.flavor

import com.pisces312.streamclip.util.OssComponent

/**
 * 发行版（flavor）差异的唯一注入点。
 *
 * - `apache`：源码 Apache-2.0，依赖 LGPL 版 ffmpeg-kit-next 9.1.0-lgpl，仅 MediaCodec 硬编码
 * - `gpl`：源码 Apache-2.0，依赖 GPL 版 ffmpeg-kit-next 9.1.0-gpl，软硬编（整包按 GPL-3.0 分发）
 *
 * 两个 flavor source set（`src/apache` / `src/gpl`）各提供一份 [EditionImpl]；
 * `src/main` 只通过本接口读取差异，不直接引用 flavor 专属内容。
 */
interface Edition {

    /** 是否提供软件编码器（x264 / x265）。 */
    val hasSoftEncoders: Boolean

    /** 软件编码器列表（key 为 FFmpeg 编码器名）；apache 恒为空。 */
    val swEncoders: List<Pair<String, String>>

    /** 关于页「开源许可」末尾的合规声明链接；null 表示不显示该入口。 */
    val complianceDocUrl: String?

    /** 编进 `libffmpegkit.so` / `libav*.so` 的原生组件清单。 */
    fun nativeLibraries(ffmpegVersion: String): List<OssComponent>
}
