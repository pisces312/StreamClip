package com.pisces312.streamclip.model

/**
 * GPL flavor 专属：软件编码器列表（依赖含 x264 / x265 的 ffmpeg-kit-next 9.1.0-gpl）。
 * `src/apache` 不提供这些编码器。
 */
val CompressConfig.Companion.SW_ENCODERS: List<Pair<String, String>>
    get() = listOf(
        "libx264" to "H.264 软件",
        "libx265" to "H.265 软件"
    )
