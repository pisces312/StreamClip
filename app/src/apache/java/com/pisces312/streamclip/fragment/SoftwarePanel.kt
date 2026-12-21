package com.pisces312.streamclip.fragment

import android.view.View
import com.pisces312.streamclip.databinding.FragmentCompressBinding
import com.pisces312.streamclip.model.CompressConfig

/**
 * Apache flavor：仅 MediaCodec 硬编码。
 *
 * 压缩页只有「硬编码」一个页签：初始化时移除 XML 里的软编页签并隐藏软编面板，
 * 其余入口退化为空操作。
 */
internal object SoftwarePanel {

    fun localizeEncoderLabel(fragment: CompressFragment, key: String): String? = null

    fun setup(fragment: CompressFragment, binding: FragmentCompressBinding) {
        while (binding.tabLayout.tabCount > 1) {
            binding.tabLayout.removeTabAt(binding.tabLayout.tabCount - 1)
        }
        binding.panelSoftware.visibility = View.GONE
    }

    fun setupHelpButtons(fragment: CompressFragment, binding: FragmentCompressBinding) = Unit

    fun updateResolutionOptions(binding: FragmentCompressBinding, options: List<String>) = Unit

    fun resetRotation(binding: FragmentCompressBinding) = Unit

    fun buildConfig(fragment: CompressFragment, binding: FragmentCompressBinding): CompressConfig =
        error("Apache flavor has no software encoders")
}
