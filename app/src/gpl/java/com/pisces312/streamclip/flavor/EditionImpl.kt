package com.pisces312.streamclip.flavor

import com.pisces312.streamclip.BuildConfig
import com.pisces312.streamclip.R
import com.pisces312.streamclip.model.CompressConfig
import com.pisces312.streamclip.model.SW_ENCODERS
import com.pisces312.streamclip.util.OssComponent

/**
 * GPL flavor：软硬编。
 *
 * 依赖的 ffmpeg-kit-next 9.0.2 编入了 x264 / x265（`--enable-gpl`），
 * 与 FFmpeg 链接后整包按 GPL-3.0 分发；应用源码本身仍为 Apache-2.0。
 */
object EditionImpl : Edition {

    override val hasSoftEncoders: Boolean = true

    override val swEncoders: List<Pair<String, String>> = CompressConfig.SW_ENCODERS

    override val complianceDocUrl: String? =
        "https://github.com/pisces312/StreamClip/blob/main/GPL_COMPLIANCE.md"

    override fun nativeLibraries(ffmpegVersion: String): List<OssComponent> = listOf(
        OssComponent(
            name = "FFmpeg",
            version = ffmpegVersion,
            license = "GPL-3.0",
            licenseRes = R.raw.license_ffmpeg,
            url = "https://github.com/FFmpeg/FFmpeg",
            coordinate = "configure: --enable-gpl --enable-version3 " +
                "--enable-libx264 --enable-libx265 --enable-libmp3lame " +
                "--enable-libiconv --enable-zlib --enable-mediacodec"
        ),
        OssComponent(
            name = "FFmpegKitNext",
            version = if (BuildConfig.FFMPEG_KIT_LOCAL_91) "9.1.0" else "9.0.2",
            license = "LGPL-3.0",
            licenseRes = R.raw.license_ffmpegkit,
            url = "https://github.com/pisces312/ffmpeg-kit-next",
            coordinate = if (BuildConfig.FFMPEG_KIT_LOCAL_91) "Local 9.1.0 GPL AAR; pisces/v9.1.0-android, NDK r27d / API 26" else "pisces312 fork @ pisces/v9.0.2，NDK r27d / aarch64-linux-android26"
        ),
        OssComponent(
            name = "x264",
            version = "165 (b35605a)",
            license = "GPL-2.0+",
            licenseRes = R.raw.license_x264,
            url = "https://code.videolan.org/videolan/x264",
            coordinate = "arthenica/x264 @ b35605a，X264_BUILD 165"
        ),
        OssComponent(
            name = "x265",
            version = "4.2 (BUILD 216)",
            license = "GPL-2.0+",
            licenseRes = R.raw.license_x265,
            url = "https://bitbucket.org/multicoreware/x265_git",
            coordinate = "multicoreware/x265_git tag 4.2，X265_BUILD 216"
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
