package com.pisces312.streamclip.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pins the command shape produced by [CompressConfig.toFFmpegCommand].
 *
 * The colour block (`-color_primaries` / `-color_trc` / `-colorspace` / `-color_range`) was removed
 * on purpose: measured against a real HONOR recording those options were either input-side no-ops
 * or rewrote only the matrix, leaving the container contradicting the bitstream VUI. Encoding with
 * and without the block produced byte-identical files, so the removal is behaviour-preserving and
 * must not be "helpfully" reintroduced.
 */
class CompressConfigTest {

    private fun source(format: String, transfer: String = "bt709") = VideoStreamInfo(
        width = 1920, height = 1080, codec = "hevc", frameRate = "30/1",
        pixelFormat = format, bitRate = 0, colorTransfer = transfer, streamIndex = 2
    )

    @Test
    fun no_colour_tags_are_forced() {
        val cmd = CompressConfig(encoder = "libx264", isHardware = false)
            .toFFmpegCommand("/in.mp4", "/out.mp4", source("yuv420p"))

        listOf("-color_primaries", "-color_trc", "-colorspace", "-color_range").forEach {
            assertFalse("$it must not be forced, got: $cmd", cmd.contains(it))
        }
    }

    @Test
    fun hdr_detection_still_switches_the_encoder_profile() {
        val hardware = CompressConfig(encoder = "hevc_mediacodec")
            .toFFmpegCommand("/in.mp4", "/out.mp4", source("yuv420p10le", "smpte2084"))
        assertTrue(hardware.contains("-profile:v main10"))
        assertTrue(hardware.contains("-pix_fmt +yuv420p10le"))

        val software = CompressConfig(encoder = "libx265", isHardware = false)
            .toFFmpegCommand("/in.mp4", "/out.mp4", source("yuv420p12le", "arib-std-b67"))
        assertTrue(software.contains("-pix_fmt +yuv420p12le"))
    }

    @Test
    fun mov_container_and_metadata_copy_are_kept() {
        val cmd = CompressConfig().toFFmpegCommand("/in.mp4", "/out.mp4")

        assertTrue(cmd.contains("-noautorotate"))
        assertTrue(cmd.contains("-map_metadata 0"))
        assertTrue(cmd.contains("-f mov"))
    }

    @Test
    fun known_8bit_420_hardware_tries_yuv420p_then_nv12() {
        val config = CompressConfig()
        val video = source("yuv420p", transfer = "")
        assertTrue(config.canRetryWithNv12(video))

        val normal = config.toFFmpegCommand("/in.mp4", "/out.mp4", video)
        assertTrue(normal.contains("-c:v h264_mediacodec -pix_fmt yuv420p "))

        val fallback = config.toFFmpegCommand("/in.mp4", "/out.mp4", video, retryWithNv12 = true)
        assertTrue(fallback.contains("-c:v h264_mediacodec -pix_fmt nv12 "))
    }

    @Test
    fun other_inputs_disable_pixel_format_substitution() {
        val config = CompressConfig(encoder = "hevc_mediacodec")
        val sources = listOf(
            source("yuv420p10le"), source("p010le"), source("yuv422p"),
            source("yuv420p", "smpte2084"), source(""), source("unknown"), null
        )
        for (video in sources) {
            assertFalse(config.canRetryWithNv12(video))
            val expectedFormat = video?.pixelFormat.orEmpty().takeUnless { it == "unknown" }.orEmpty()
            assertTrue(config.toFFmpegCommand("/in.mp4", "/out.mp4", video, retryWithNv12 = true)
                .contains("-pix_fmt +$expectedFormat "))
        }
        val software = config.copy(encoder = "libx264", isHardware = false)
        assertFalse(software.canRetryWithNv12(source("yuv420p")))
    }

    @Test
    fun scaling_uses_the_probed_format_even_if_the_encoder_prefers_another() {
        val cmd = CompressConfig(resolution = "scale_1_5")
            .toFFmpegCommand("/in.mp4", "/out.mp4", source("yuv420p10le"))
        assertTrue(cmd.contains("-vf scale=trunc(iw/1.5/2)*2:trunc(ih/1.5/2)*2,format=yuv420p10le "))
    }

    @Test
    fun command_maps_the_probed_video_and_all_optional_audio_tracks() {
        val config = CompressConfig()
        val video = source("yuv420p")
        val copy = config.toFFmpegCommand("/in.mp4", "/out.mp4", video)
        assertTrue(copy.contains("-map 0:2 "))
        assertTrue(copy.contains("-map 0:a? -c:a copy "))
        val encode = config.copy(audioEncoder = "aac").toFFmpegCommand("/in.mp4", "/out.mp4", video)
        assertTrue(encode.contains("-map 0:a? -c:a aac "))
        val muted = config.copy(audioEncoder = "none").toFFmpegCommand("/in.mp4", "/out.mp4", video)
        assertTrue(muted.contains("-an "))
        assertFalse(muted.contains("-map 0:a? "))
    }
}
