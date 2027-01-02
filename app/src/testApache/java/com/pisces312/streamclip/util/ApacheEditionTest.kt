package com.pisces312.streamclip.util

import com.pisces312.streamclip.flavor.EditionImpl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Apache flavor 守门测试：仅硬编码、依赖 LGPL 版 ffmpeg-kit-next 9.1.0-lgpl，
 * 清单里不得出现任何 GPL 组件或软件编码器。
 */
class ApacheEditionTest {

    private val components: List<OssComponent> = OssComponents.all()

    @Test
    fun no_software_encoders() {
        assertFalse(EditionImpl.hasSoftEncoders)
        assertTrue(EditionImpl.swEncoders.isEmpty())
    }

    @Test
    fun native_section_has_no_gpl_components() {
        val names = components.map { it.name }
        listOf("x264", "x265").forEach {
            assertTrue("Apache flavor 不应登记 GPL 组件 $it", it !in names)
        }
        val ffmpeg = components.first { it.name == "FFmpeg" }
        assertEquals("LGPL-3.0", ffmpeg.license)
        assertFalse(
            "FFmpeg configure 不应含 --enable-gpl",
            ffmpeg.coordinate.orEmpty().contains("--enable-gpl --")
        )
        val kit = components.first { it.name == "FFmpegKitNext" }
        assertEquals("9.1.0", kit.version)
        assertTrue(kit.coordinate.orEmpty().startsWith("io.github.pisces312:ffmpeg-kit-next:9.1.0-lgpl —"))
    }

    @Test
    fun no_gpl_compliance_link() {
        assertEquals(null, EditionImpl.complianceDocUrl)
    }
}
