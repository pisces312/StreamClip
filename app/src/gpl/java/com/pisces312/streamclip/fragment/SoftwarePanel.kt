package com.pisces312.streamclip.fragment

import android.widget.ArrayAdapter
import android.widget.SeekBar
import com.pisces312.streamclip.R
import com.pisces312.streamclip.databinding.FragmentCompressBinding
import com.pisces312.streamclip.model.CompressConfig
import com.pisces312.streamclip.model.SW_ENCODERS

/**
 * GPL flavor：压缩页「软编码」页签与面板（libx264 / libx265，来自含 GPL 组件的 9.1.0-gpl AAR）。
 *
 * Apache flavor 由 `src/apache` 下的同名对象提供无软编实现。
 */
internal object SoftwarePanel {

    fun localizeEncoderLabel(fragment: CompressFragment, key: String): String? = when (key) {
        "libx264" -> fragment.getString(R.string.encoder_h264_sw)
        "libx265" -> fragment.getString(R.string.encoder_h265_sw)
        else -> null
    }

    fun setup(fragment: CompressFragment, binding: FragmentCompressBinding) {
        val context = fragment.requireContext()

        // Encoder (default H.265)
        binding.spinnerEncoderSw.adapter = ArrayAdapter(
            context,
            android.R.layout.simple_spinner_dropdown_item,
            CompressConfig.SW_ENCODERS.map { fragment.localizeLabel(it.first, it.second) }
        )
        binding.spinnerEncoderSw.setSelection(1) // H.265 default

        // CRF SeekBar
        binding.seekBarCrf.max = 51
        binding.seekBarCrf.progress = 23
        binding.seekBarCrf.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                binding.tvCrfValue.text = progress.toString()
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        // Preset
        binding.spinnerPresetSw.adapter = ArrayAdapter(
            context,
            android.R.layout.simple_spinner_dropdown_item,
            CompressConfig.PRESETS.map { fragment.getPresetName(it.first) }
        )
        binding.spinnerPresetSw.setSelection(5) // medium

        // Frame Rate
        binding.spinnerFrameRateSw.adapter = ArrayAdapter(
            context,
            android.R.layout.simple_spinner_dropdown_item,
            CompressConfig.FRAME_RATES.map { fragment.localizeLabel(it.first, it.second) }
        )
        binding.spinnerFrameRateSw.setSelection(0) // original

        // Resolution (will be updated when video selected)
        binding.spinnerResolutionSw.adapter = ArrayAdapter(
            context,
            android.R.layout.simple_spinner_dropdown_item,
            listOf(fragment.getString(R.string.resolution_copy))
        )

        // Audio
        binding.spinnerAudioSw.adapter = ArrayAdapter(
            context,
            android.R.layout.simple_spinner_dropdown_item,
            CompressConfig.AUDIO_ENCODERS.map { fragment.localizeLabel(it.first, it.second) }
        )
        binding.spinnerAudioSw.setSelection(1) // copy default (index 0 = none)

        // Audio Bitrate
        binding.spinnerAudioBitrateSw.adapter = ArrayAdapter(
            context,
            android.R.layout.simple_spinner_dropdown_item,
            CompressConfig.AUDIO_BITRATES.map { fragment.localizeLabel(it.first, it.second) }
        )
        binding.spinnerAudioBitrateSw.setSelection(3) // 128k

        // Audio Sample Rate
        binding.spinnerAudioSampleRateSw.adapter = ArrayAdapter(
            context,
            android.R.layout.simple_spinner_dropdown_item,
            CompressConfig.AUDIO_SAMPLE_RATES.map { fragment.localizeLabel(it.first, it.second) }
        )
        binding.spinnerAudioSampleRateSw.setSelection(0) // copy default

        // Rotation
        binding.spinnerRotationSw.adapter = ArrayAdapter(
            context,
            android.R.layout.simple_spinner_dropdown_item,
            CompressConfig.ROTATIONS.map { fragment.localizeRotation(it.first, it.second) }
        )
        binding.spinnerRotationSw.setSelection(0) // 保持不变 default

        fragment.setupAudioVisibilityListener(binding.spinnerAudioSw, binding.panelAudioOptionsSw)
    }

    fun setupHelpButtons(fragment: CompressFragment, binding: FragmentCompressBinding) {
        val helpMap = mapOf(
            binding.btnHelpEncoderSw to "encoder",
            binding.btnHelpFrameRateSw to "framerate",
            binding.btnHelpResolutionSw to "resolution",
            binding.btnHelpRotationSw to "rotation",
            binding.btnHelpAudioSw to "audio",
            binding.btnHelpAudioBitrateSw to "audioBitrate",
            binding.btnHelpAudioSampleRateSw to "audioSampleRate"
        )
        helpMap.forEach { (view, key) ->
            view.setOnClickListener { fragment.showHelpDialog(key) }
        }
    }

    fun updateResolutionOptions(binding: FragmentCompressBinding, options: List<String>) {
        val swAdapter = ArrayAdapter(
            binding.root.context,
            android.R.layout.simple_spinner_dropdown_item,
            options
        )
        binding.spinnerResolutionSw.adapter = swAdapter
        binding.spinnerResolutionSw.setSelection(0)
    }

    fun resetRotation(binding: FragmentCompressBinding) {
        binding.spinnerRotationSw.setSelection(0)
    }

    fun buildConfig(fragment: CompressFragment, binding: FragmentCompressBinding): CompressConfig {
        val resPositionSw = binding.spinnerResolutionSw.selectedItemPosition
        val resolutionSw = if (resPositionSw == 0) "original" else {
            CompressConfig.SCALE_FACTORS.getOrNull(resPositionSw - 1)?.id ?: "original"
        }
        return CompressConfig(
            encoder = CompressConfig.SW_ENCODERS[binding.spinnerEncoderSw.selectedItemPosition].first,
            crf = binding.seekBarCrf.progress,
            resolution = resolutionSw,
            preset = CompressConfig.PRESETS[binding.spinnerPresetSw.selectedItemPosition].first,
            frameRate = CompressConfig.FRAME_RATES[binding.spinnerFrameRateSw.selectedItemPosition].first,
            audioEncoder = CompressConfig.AUDIO_ENCODERS[binding.spinnerAudioSw.selectedItemPosition].first,
            audioBitrate = CompressConfig.AUDIO_BITRATES[binding.spinnerAudioBitrateSw.selectedItemPosition].first,
            audioSampleRate = CompressConfig.AUDIO_SAMPLE_RATES[binding.spinnerAudioSampleRateSw.selectedItemPosition].first,
            rotation = CompressConfig.ROTATIONS[binding.spinnerRotationSw.selectedItemPosition].first,
            isHardware = false
        )
    }
}
