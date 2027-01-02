package com.pisces312.streamclip.util

import com.pisces312.streamclip.flavor.EditionImpl
import com.pisces312.streamclip.model.CompressConfig
import com.pisces312.streamclip.model.SW_ENCODERS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * GPL flavor 守门测试：软硬编齐全，原生清单覆盖 9.1.0-gpl AAR 实际编入的全部静态库。
 */
class GplEditionTest {

    private val components: List<OssComponent> = OssComponents.all()

    @Test
    fun software_encoders_are_available() {
        assertTrue(EditionImpl.hasSoftEncoders)
        assertEquals(listOf("libx264", "libx265"), CompressConfig.SW_ENCODERS.map { it.first })
        assertEquals(CompressConfig.SW_ENCODERS, EditionImpl.swEncoders)
    }

    @Test
    fun native_section_covers_every_statically_linked_library() {
        val names = components.map { it.name }
        listOf("FFmpeg", "FFmpegKitNext", "x264", "x265", "LAME", "libiconv", "cpu_features").forEach {
            assertTrue("原生库清单缺少 $it", it in names)
        }
        val ffmpeg = components.first { it.name == "FFmpeg" }
        assertEquals("GPL-3.0", ffmpeg.license)
        val kit = components.first { it.name == "FFmpegKitNext" }
        assertEquals("9.1.0", kit.version)
        assertTrue(kit.coordinate.orEmpty().startsWith("io.github.pisces312:ffmpeg-kit-next:9.1.0-gpl —"))
    }

    @Test
    fun gpl_compliance_link_is_present() {
        assertTrue(EditionImpl.complianceDocUrl.orEmpty().endsWith("GPL_COMPLIANCE.md"))
    }
}
