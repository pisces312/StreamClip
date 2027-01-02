package com.pisces312.streamclip.flavor

import com.pisces312.streamclip.R
import com.pisces312.streamclip.util.OssComponent

/**
 * Apache flavor：仅 MediaCodec 硬编码。
 *
 * 依赖的 ffmpeg-kit-next 9.1.0-lgpl 去掉了 `--enable-gpl` / x264 / x265，
 * FFmpeg 与 FFmpegKitNext 均为 LGPL-3.0，因此组件清单里没有 GPL 条目。
 */
object EditionImpl : Edition {

    override val hasSoftEncoders: Boolean = false

    override val swEncoders: List<Pair<String, String>> = emptyList()

    override val complianceDocUrl: String? = null

    override fun nativeLibraries(ffmpegVersion: String): List<OssComponent> = listOf(
        OssComponent(
            name = "FFmpeg",
            version = ffmpegVersion,
            license = "LGPL-3.0",
            licenseRes = R.raw.license_ffmpeg,
            url = "https://github.com/FFmpeg/FFmpeg",
            coordinate = "configure: --enable-version3 --enable-libmp3lame " +
                "--enable-libiconv --enable-zlib --enable-mediacodec（无 --enable-gpl）"
        ),
        OssComponent(
            name = "FFmpegKitNext",
            version = "9.1.0",
            license = "LGPL-3.0",
            licenseRes = R.raw.license_ffmpegkit,
            url = "https://github.com/pisces312/ffmpeg-kit-next",
            coordinate = "io.github.pisces312:ffmpeg-kit-next:9.1.0-lgpl — " +
                "pisces312 fork @ b8c79892 (pisces/v9.1.0-android), NDK r27d / aarch64-linux-android26"
        ),
        OssComponent(
            name = "LAME",
            version = "4.0",
            license = "LGPL-2.0",
            licenseRes = R.raw.license_lame,
            url = "https://lame.sourceforge.io",
            coordinate = "libmp3lame @ RELEASE__4_0，configure 需 --disable-decoder"
        ),
        OssComponent(
            name = "libiconv",
            version = "1.17",
            license = "LGPL-2.1",
            licenseRes = R.raw.license_libiconv,
            url = "https://www.gnu.org/software/libiconv/",
            coordinate = "gnu libiconv 1.17，lame 依赖链静态链接"
        ),
        OssComponent(
            name = "cpu_features",
            version = "0.11.0",
            license = "Apache-2.0",
            licenseRes = R.raw.license_cpu_features,
            url = "https://github.com/google/cpu_features",
            coordinate = "google/cpu_features v0.11.0"
        )
    )
}
