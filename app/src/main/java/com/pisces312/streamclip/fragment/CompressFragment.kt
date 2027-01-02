package com.pisces312.streamclip.fragment

import com.pisces312.streamclip.BuildConfig
import com.pisces312.streamclip.R
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.pisces312.streamclip.databinding.FragmentCompressBinding
import com.pisces312.streamclip.model.CompressConfig
import com.pisces312.streamclip.model.MediaInfo
import com.pisces312.streamclip.model.toTaskConfig
import com.pisces312.streamclip.service.FFmpegService
import com.pisces312.streamclip.adapter.FfmpegLogAdapter
import com.pisces312.streamclip.util.FileUtils
import com.pisces312.streamclip.util.FileOpenHelper
import com.pisces312.streamclip.util.LogCollector
import com.pisces312.streamclip.util.Mp4MetadataUtils
import com.pisces312.streamclip.util.Mp4RotationUtils
import com.pisces312.streamclip.util.SettingsManager
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible


class CompressFragment : Fragment() {

    interface FfmpegLogDialog {
        fun addLog(log: FFmpegService.LogLine)
        fun onComplete(success: Boolean)
        fun updateProgress(progress: FFmpegService.Progress)
        fun setCommand(command: String)
        var onCancel: (() -> Unit)?
    }

    private var _binding: FragmentCompressBinding? = null
    private val binding get() = _binding!!
    private var videoPath: String? = null
    private var originalVideoProbe: Deferred<MediaInfo?>? = null
    private var studioMediaInfo: MediaInfo? = null
    private var inputVideoUri: Uri? = null
    private var lastOutputPath: String? = null
    private var isHardwareTab = true
    private var useNativeEngine = false

    private companion object {
        const val NATIVE_FRAGMENT_TAG = "native_compress_engine"
        const val STATE_NATIVE_ENGINE = "compress.native_engine"
    }

    private val batchVideoUris = mutableListOf<Uri>()
    private var batchVideoAdapter: com.pisces312.streamclip.adapter.BatchVideoListAdapter? = null
    private var pathResultCache: List<com.pisces312.streamclip.util.FileUtils.PathResult>? = null

    internal fun getPresetName(key: String): String = when (key) {
        "original" -> getString(R.string.preset_original)
        "copy" -> getString(R.string.preset_copy)
        "ultrafast" -> getString(R.string.preset_ultrafast)
        "superfast" -> getString(R.string.preset_superfast)
        "veryfast" -> getString(R.string.preset_veryfast)
        "faster" -> getString(R.string.preset_faster)
        "fast" -> getString(R.string.preset_fast)
        "medium" -> getString(R.string.preset_medium)
        "slow" -> getString(R.string.preset_slow)
        "slower" -> getString(R.string.preset_slower)
        "veryslow" -> getString(R.string.preset_veryslow)
        else -> key
    }

    internal fun localizeLabel(key: String, fallback: String): String = when (key) {
        "h264_mediacodec" -> getString(R.string.encoder_h264_hw)
        "hevc_mediacodec" -> getString(R.string.encoder_h265_hw)
        "none" -> getString(R.string.cfg_none)
        "copy" -> getString(R.string.cfg_copy)
        "original" -> getString(R.string.cfg_original)
        else -> SoftwarePanel.localizeEncoderLabel(this, key) ?: fallback
    }

    internal fun localizeRotation(key: Int, fallback: String): String =
        if (key == -1) getString(R.string.cfg_rotation_keep) else fallback

    private val pickVideo = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.data?.let { uri ->
                handleVideoSelected(uri)
            }
        }
    }

    private val pickMultipleVideos = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            // Clear previous selection and info when starting new batch
            videoPath = null
            originalVideoProbe = null
            studioMediaInfo = null
            inputVideoUri = null
            lastOutputPath = null
            binding.cardOriginalInfo.visibility = View.GONE
            binding.btnStudioDetails.visibility = View.GONE
            binding.cardOutputInfo.visibility = View.GONE
            binding.rowOriginalActions.visibility = View.GONE
            binding.rowOutputActions.visibility = View.GONE
            // Show all resolution options for batch (multiple videos may have different resolutions)
            updateResolutionOptions(null)
            // Reset rotation to "保持不变" for batch
            binding.spinnerRotationHw.setSelection(0)
            SoftwarePanel.resetRotation(binding)
            result.data?.clipData?.let { clipData ->
                for (i in 0 until clipData.itemCount) {
                    val uri = clipData.getItemAt(i).uri
                    batchVideoUris.add(uri)
                    if (i == 0) {
                        SettingsManager.setLastVideoDir(requireContext(), uri)
                    }
                }
                updateBatchUi()
            } ?: result.data?.data?.let { uri ->
                batchVideoUris.add(uri)
                SettingsManager.setLastVideoDir(requireContext(), uri)
                updateBatchUi()
            }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentCompressBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setupTabLayout()
        setupHardwarePanel()
        SoftwarePanel.setup(this, binding)
        setupStudioControls()
        setupButtons()
        setupHelpButtons()
        setupBatchRecyclerView()
        updateStudioSourceCard()
        setupCompressEngineSelector(savedInstanceState)

        // 处理外部传入的视频 URI（通过"用视频压缩打开"）
        val externalUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arguments?.getParcelable(com.pisces312.streamclip.ui.CompressActivity.ARG_EXTERNAL_VIDEO_URI, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            arguments?.getParcelable<Uri>(com.pisces312.streamclip.ui.CompressActivity.ARG_EXTERNAL_VIDEO_URI)
        }
        externalUri?.let { uri ->
            arguments?.remove(com.pisces312.streamclip.ui.CompressActivity.ARG_EXTERNAL_VIDEO_URI)
            view.post {
                handleExternalVideo(uri)
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_NATIVE_ENGINE, useNativeEngine)
    }

    private fun setupCompressEngineSelector(savedInstanceState: Bundle?) {
        if (!BuildConfig.DEBUG) {
            // Do not instantiate the experimental MediaCodec-only implementation in release builds.
            binding.compressEngineSelector.visibility = View.GONE
            renderCompressEngine(false)
            return
        }

        binding.compressEngineSelector.visibility = View.VISIBLE
        val useNative = savedInstanceState?.getBoolean(STATE_NATIVE_ENGINE) ?: useNativeEngine
        // Restore the mode explicitly; the selector itself does not save hierarchy state.
        binding.compressEngineSelector.check(
            if (useNative) R.id.btnCompressNative else R.id.btnCompressFfmpeg
        )
        binding.compressEngineSelector.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isChecked) renderCompressEngine(checkedId == R.id.btnCompressNative)
        }
        renderCompressEngine(useNative)
    }

    /** Keep each implementation's existing form and selected source alive while switching engines. */
    private fun renderCompressEngine(native: Boolean) {
        val active = _binding ?: return
        val selectedNative = native && BuildConfig.DEBUG
        useNativeEngine = selectedNative

        if (selectedNative && childFragmentManager.findFragmentByTag(NATIVE_FRAGMENT_TAG) == null) {
            // Install once on first selection; switching visibility does not destroy the view/job.
            childFragmentManager.beginTransaction()
                .setReorderingAllowed(true)
                .add(R.id.nativeCompressContainer, NativeCompressFragment(), NATIVE_FRAGMENT_TAG)
                .commitNow()
        }

        active.ffmpegCompressPanel.visibility = if (selectedNative) View.GONE else View.VISIBLE
        active.nativeCompressContainer.visibility = if (selectedNative) View.VISIBLE else View.GONE
    }

    /**
     * 处理外部传入的视频（从"用视频压缩打开"Intent）
     */
    fun handleExternalVideo(uri: Uri) {
        // The existing ACTION_VIEW entry remains FFmpeg-based in both editions.
        if (BuildConfig.DEBUG) binding.compressEngineSelector.check(R.id.btnCompressFfmpeg)
        renderCompressEngine(false)
        // 清除批量选择状态，确保单文件模式
        batchVideoUris.clear()
        pathResultCache = null
        updateBatchUi()
        handleVideoSelected(uri)
    }

    private fun setupTabLayout() {
        binding.tabLayout.addOnTabSelectedListener(object : com.google.android.material.tabs.TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: com.google.android.material.tabs.TabLayout.Tab?) {
                isHardwareTab = tab?.position == 0
                binding.panelHardware.visibility = if (isHardwareTab) View.VISIBLE else View.GONE
                binding.panelSoftware.visibility = if (isHardwareTab) View.GONE else View.VISIBLE
                updateStudioEstimate()
            }
            override fun onTabUnselected(tab: com.google.android.material.tabs.TabLayout.Tab?) {}
            override fun onTabReselected(tab: com.google.android.material.tabs.TabLayout.Tab?) {}
        })
        isHardwareTab = true
        binding.panelSoftware.visibility = View.GONE
    }

    private fun setupHardwarePanel() {
        // Encoder (default H.265)
        binding.spinnerEncoderHw.adapter = ArrayAdapter(
            requireContext(),
            android.R.layout.simple_spinner_dropdown_item,
            CompressConfig.HW_ENCODERS.map { localizeLabel(it.first, it.second) }
        )
        binding.spinnerEncoderHw.setSelection(1) // H.265 default

        // Bitrate
        binding.spinnerBitrate.adapter = ArrayAdapter(
            requireContext(),
            android.R.layout.simple_spinner_dropdown_item,
            CompressConfig.BITRATES.map { it.second }
        )
        binding.spinnerBitrate.setSelection(2) // 2 Mbps default

        // Frame Rate
        binding.spinnerFrameRateHw.adapter = ArrayAdapter(
            requireContext(),
            android.R.layout.simple_spinner_dropdown_item,
            CompressConfig.FRAME_RATES.map { localizeLabel(it.first, it.second) }
        )
        binding.spinnerFrameRateHw.setSelection(0) // original

        // Resolution (will be updated when video selected)
        binding.spinnerResolutionHw.adapter = ArrayAdapter(
            requireContext(),
            android.R.layout.simple_spinner_dropdown_item,
            listOf(getString(R.string.resolution_copy))
        )

        // Audio
        binding.spinnerAudioHw.adapter = ArrayAdapter(
            requireContext(),
            android.R.layout.simple_spinner_dropdown_item,
            CompressConfig.AUDIO_ENCODERS.map { localizeLabel(it.first, it.second) }
        )
        binding.spinnerAudioHw.setSelection(1) // copy default (index 0 = none)

        // Audio Bitrate
        binding.spinnerAudioBitrateHw.adapter = ArrayAdapter(
            requireContext(),
            android.R.layout.simple_spinner_dropdown_item,
            CompressConfig.AUDIO_BITRATES.map { localizeLabel(it.first, it.second) }
        )
        binding.spinnerAudioBitrateHw.setSelection(3) // 128k

        // Audio Sample Rate
        binding.spinnerAudioSampleRateHw.adapter = ArrayAdapter(
            requireContext(),
            android.R.layout.simple_spinner_dropdown_item,
            CompressConfig.AUDIO_SAMPLE_RATES.map { localizeLabel(it.first, it.second) }
        )
        binding.spinnerAudioSampleRateHw.setSelection(0) // copy default

        // Rotation
        binding.spinnerRotationHw.adapter = ArrayAdapter(
            requireContext(),
            android.R.layout.simple_spinner_dropdown_item,
            CompressConfig.ROTATIONS.map { localizeRotation(it.first, it.second) }
        )
        binding.spinnerRotationHw.setSelection(0) // 保持不变 default

        setupAudioVisibilityListener(binding.spinnerAudioHw, binding.panelAudioOptionsHw)
    }

    internal fun setupAudioVisibilityListener(spinner: android.widget.Spinner, panel: android.view.View) {
        spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: android.view.View?, position: Int, id: Long) {
                val encoder = CompressConfig.AUDIO_ENCODERS[position].first
                panel.visibility = if (encoder == "copy" || encoder == "none") View.GONE else View.VISIBLE
                updateStudioEstimate()
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
        // Initial state: copy default (index 1), so panel hidden
        panel.visibility = View.GONE
    }

    /**
     * The existing Spinner adapters remain the authoritative, index-based
     * CompressConfig inputs. These native chips mirror every actual option,
     * including all frame rates and the dynamically computed resolution list.
     */
    private fun renderStudioChips(spinner: android.widget.Spinner,
                                  group: com.google.android.material.chip.ChipGroup,
                                  shortResolution: Boolean = false) {
        val adapter = spinner.adapter ?: return
        group.removeAllViews()
        val selection = spinner.selectedItemPosition.coerceAtLeast(0)
        for (index in 0 until adapter.count) {
            val full = adapter.getItem(index).toString()
            val chip = com.google.android.material.chip.Chip(requireContext()).apply {
                id = View.generateViewId()
                text = when {
                    shortResolution && full.contains("×") && full.contains(" (") -> full.substringBefore(" (")
                    !shortResolution && full.endsWith(" fps", ignoreCase = true) -> full.substringBeforeLast(" ")
                    full == "Original" -> "Orig"
                    else -> full
                }
                contentDescription = full
                val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
                chipBackgroundColor = android.content.res.ColorStateList(states, intArrayOf(
                    androidx.core.content.ContextCompat.getColor(requireContext(), R.color.studio_primary_container),
                    androidx.core.content.ContextCompat.getColor(requireContext(), R.color.studio_surface_high)
                ))
                setTextColor(android.content.res.ColorStateList(states, intArrayOf(
                    androidx.core.content.ContextCompat.getColor(requireContext(), R.color.studio_on_primary_container),
                    androidx.core.content.ContextCompat.getColor(requireContext(), R.color.gray_500)
                )))
                textSize = 13f
                isCheckable = true
                isCheckedIconVisible = false
                setEnsureMinTouchTargetSize(true)
                setOnCheckedChangeListener { _, checked ->
                    if (checked && spinner.selectedItemPosition != index) {
                        spinner.setSelection(index)
                    }
                }
            }
            group.addView(chip)
            if (index == selection) group.check(chip.id)
        }
    }

    private fun renderStudioResolutionChips() {
        renderStudioChips(binding.spinnerResolutionHw, binding.studioResolutionHw, true)
        renderStudioChips(binding.spinnerResolutionSw, binding.studioResolutionSw, true)
    }

    private fun setupStudioControls() {
        renderStudioChips(binding.spinnerFrameRateHw, binding.studioFpsHw)
        renderStudioChips(binding.spinnerFrameRateSw, binding.studioFpsSw)
        renderStudioResolutionChips()
        // The slider is an index into the existing six non-linear bitrate presets.
        val initial = binding.spinnerBitrate.selectedItemPosition.coerceIn(0, CompressConfig.BITRATES.lastIndex)
        binding.studioBitrateSlider.value = initial.toFloat()
        binding.tvStudioBitrateValue.text = CompressConfig.BITRATES[initial].second
        binding.studioBitrateSlider.setLabelFormatter { value ->
            CompressConfig.BITRATES[value.toInt().coerceIn(0, CompressConfig.BITRATES.lastIndex)].second
        }
        binding.studioBitrateSlider.addOnChangeListener { _, value, fromUser ->
            val position = value.toInt().coerceIn(0, CompressConfig.BITRATES.lastIndex)
            binding.tvStudioBitrateValue.text = CompressConfig.BITRATES[position].second
            if (fromUser) binding.spinnerBitrate.setSelection(position)
            updateStudioEstimate()
        }
        binding.spinnerAudioBitrateHw.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                updateStudioEstimate()
            }
            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
        binding.btnStudioDetails.setOnClickListener {
            val show = binding.cardOriginalInfo.visibility != View.VISIBLE
            binding.cardOriginalInfo.visibility = if (show) View.VISIBLE else View.GONE
            binding.btnStudioDetails.setText(if (show) R.string.studio_video_hide_details else R.string.studio_video_details)
        }
    }

    override fun onViewStateRestored(savedInstanceState: Bundle?) {
        super.onViewStateRestored(savedInstanceState)
        if (_binding == null) return
        renderStudioChips(binding.spinnerFrameRateHw, binding.studioFpsHw)
        renderStudioChips(binding.spinnerFrameRateSw, binding.studioFpsSw)
        renderStudioResolutionChips()
        val position = binding.spinnerBitrate.selectedItemPosition.coerceIn(0, CompressConfig.BITRATES.lastIndex)
        binding.studioBitrateSlider.value = position.toFloat()
        binding.tvStudioBitrateValue.text = CompressConfig.BITRATES[position].second
        updateStudioEstimate()
    }

    private fun updateStudioSourceCard() {
        val active = _binding ?: return
        val info = studioMediaInfo
        val path = videoPath
        val batch = batchVideoUris.isNotEmpty()
        active.btnSelectVideo.setText(if (path != null || batch) R.string.studio_video_change else R.string.studio_video_select)
        active.tvStudioFileName.text = when {
            batch -> getString(R.string.merge_selected_count, batchVideoUris.size)
            path != null -> java.io.File(path).name
            else -> getString(R.string.studio_video_no_file)
        }
        active.tvStudioFileMeta.text = when {
            batch -> getString(R.string.studio_video_batch_estimate)
            path == null -> getString(R.string.studio_video_select_hint)
            info == null -> getString(R.string.studio_video_loading_info)
            else -> {
                val file = java.io.File(path)
                val fields = mutableListOf(android.text.format.Formatter.formatFileSize(requireContext(), file.length()))
                if (info.durationMs > 0) fields.add(formatTime(info.durationMs / 1000))
                if (info.displayWidth > 0 && info.displayHeight > 0) fields.add("${info.displayWidth}×${info.displayHeight}")
                fields.joinToString(" · ")
            }
        }
        active.btnCompress.setText(if (batch) R.string.start_batch_compress else R.string.studio_video_compress)
        updateStudioEstimate()
    }

    private fun updateStudioEstimate() {
        val active = _binding ?: return
        val info = studioMediaInfo
        val label = when {
            batchVideoUris.isNotEmpty() -> R.string.studio_video_batch_estimate
            videoPath == null -> R.string.studio_video_select_for_estimate
            !isHardwareTab -> R.string.studio_video_crf_estimate
            info == null || info.durationMs <= 0 -> R.string.studio_video_info_unavailable
            else -> null
        }
        if (label != null) {
            active.tvStudioEstimate.setText(label)
            active.tvStudioEstimateNote.visibility = View.GONE
            return
        }
        info ?: return
        val rate = CompressConfig.BITRATES.getOrNull(active.spinnerBitrate.selectedItemPosition)?.first ?: return
        val audio = CompressConfig.AUDIO_ENCODERS.getOrNull(active.spinnerAudioHw.selectedItemPosition)?.first
        val audioRate = when {
            audio == "none" || info.audio == null -> 0L
            audio == "copy" -> info.audioBitrate
            else -> CompressConfig.AUDIO_BITRATES.getOrNull(active.spinnerAudioBitrateHw.selectedItemPosition)
                ?.first?.toLongOrNull()?.times(1000) ?: 0L
        }
        // FLAC is variable-rate and not controlled by a target bitrate, so do not guess.
        val videoOnly = info.audio != null && audio != "none" && (audioRate <= 0 || audio == "flac")
        val bitsPerSecond = rate * 1000L + if (videoOnly) 0L else audioRate
        val bytes = (bitsPerSecond * (info.durationMs / 1000.0) / 8.0).toLong()
        active.tvStudioEstimate.text = "~" + android.text.format.Formatter.formatFileSize(requireContext(), bytes)
        active.tvStudioEstimateNote.setText(if (videoOnly) R.string.studio_video_video_only_note else R.string.studio_video_estimate_note)
        active.tvStudioEstimateNote.visibility = View.VISIBLE
    }

    private fun setupHelpButtons() {
        val helpMap = mapOf(
            binding.btnHelpEncoderHw to "encoder",
            binding.btnHelpBitrate to "bitrate",
            binding.btnHelpFrameRateHw to "framerate",
            binding.btnHelpResolutionHw to "resolution",
            binding.btnHelpAudioHw to "audio",
            binding.btnHelpAudioBitrateHw to "audioBitrate",
            binding.btnHelpAudioSampleRateHw to "audioSampleRate",
            binding.btnHelpRotationHw to "rotation"
        )

        helpMap.forEach { (view, key) ->
            view.setOnClickListener {
                showHelpDialog(key)
            }
        }
        SoftwarePanel.setupHelpButtons(this, binding)
    }

    internal fun showHelpDialog(key: String) {
        val title = when (key) {
            "encoder" -> getString(R.string.cfg_encoder)
            "bitrate" -> getString(R.string.cfg_bitrate)
            "crf" -> "CRF"
            "preset" -> getString(R.string.cfg_preset)
            "framerate" -> getString(R.string.cfg_framerate)
            "resolution" -> getString(R.string.cfg_resolution)
            "audio" -> getString(R.string.cfg_audio)
            "audioBitrate" -> getString(R.string.cfg_audio_bitrate)
            "audioSampleRate" -> getString(R.string.cfg_audio_sample_rate)
            "rotation" -> getString(R.string.cfg_rotation)
            else -> getString(R.string.info_help)
        }
        val messageRes = CompressConfig.HELP_TEXTS[key]
        val message = if (messageRes != null) {
            try { getString(resources.getIdentifier(messageRes, "string", requireContext().packageName)) } catch (e: Exception) { getString(R.string.info_no_help) }
        } else getString(R.string.info_no_help)

        AlertDialog.Builder(requireContext())
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton(getString(R.string.ok), null)
            .show()
    }

    private var sourceFileTimes: Pair<java.nio.file.attribute.FileTime?, java.nio.file.attribute.FileTime?>? = null

    private fun handleVideoSelected(uri: Uri) {
        val path = FileUtils.getPathFromUri(requireContext(), uri)
        if (path != null) {
            // Changing the source to a single file replaces the current batch selection.
            batchVideoUris.clear()
            pathResultCache = null
            studioMediaInfo = null
            videoPath = path
            inputVideoUri = uri
            lastOutputPath = null
            binding.cardOutputInfo.visibility = View.GONE
            binding.rowOutputActions.visibility = View.GONE
            binding.rowOriginalActions.visibility = View.GONE
            SettingsManager.setLastVideoDir(requireContext(), uri)
            sourceFileTimes = FileUtils.readFileTimes(path)

            binding.cardOriginalInfo.visibility = View.GONE
            binding.btnStudioDetails.visibility = View.GONE
            binding.btnStudioDetails.setText(R.string.studio_video_details)
            updateResolutionOptions(null)
            updateBatchUi()
            val scope = viewLifecycleOwner.lifecycleScope
            val probe = scope.async(Dispatchers.IO) { FFmpegService.probeMediaInfo(path) }
            originalVideoProbe = probe
            scope.launch {
                val info = probe.await()
                if (originalVideoProbe !== probe) return@launch
                if (info == null) {
                    binding.tvStudioFileMeta.setText(R.string.studio_video_info_unavailable)
                    return@launch
                }
                studioMediaInfo = info
                showVideoInfoCard(
                    card = binding.cardOriginalInfo,
                    title = binding.tvOriginalInfoTitle,
                    infoView = binding.tvOriginalInfo,
                    info = info
                )
                binding.rowOriginalActions.visibility = View.VISIBLE
                binding.cardOriginalInfo.visibility = View.GONE
                binding.btnStudioDetails.visibility = View.VISIBLE
                updateResolutionOptions(info)
                updateStudioSourceCard()
            }
        } else {
            Toast.makeText(requireContext(), getString(R.string.cannot_get_path), Toast.LENGTH_SHORT).show()
        }
    }

    private fun updateResolutionOptions(info: com.pisces312.streamclip.model.MediaInfo? = null) {
        val options = mutableListOf<String>()
        options.add(getString(R.string.resolution_copy))

        if (info != null) {
            // 单文件：显示计算后的最终分辨率
            val w = info.displayWidth
            val h = info.displayHeight
            options.addAll(CompressConfig.SCALE_FACTORS.map { sf ->
                val finalW = ((w / sf.factor) / 2).toInt() * 2
                val finalH = ((h / sf.factor) / 2).toInt() * 2
                "${finalW}×${finalH} (${getString(R.string.cfg_scale, sf.factor.toString())})"
            })
        } else {
            // 多文件：只显示倍率
            options.addAll(CompressConfig.SCALE_FACTORS.map { sf ->
                val percent = (100.0 / sf.factor).toInt()
                "${getString(R.string.cfg_scale, sf.factor.toString())} ${getString(R.string.approx_percent, percent)}"
            })
        }

        // Update hardware panel
        val hwAdapter = ArrayAdapter(
            requireContext(),
            android.R.layout.simple_spinner_dropdown_item,
            options
        )
        binding.spinnerResolutionHw.adapter = hwAdapter
        binding.spinnerResolutionHw.setSelection(0)

        SoftwarePanel.updateResolutionOptions(binding, options)
        renderStudioResolutionChips()
    }



    private fun showVideoInfoCard(
        card: android.view.View,
        title: android.widget.TextView,
        infoView: android.widget.TextView,
        info: com.pisces312.streamclip.model.MediaInfo
    ) {
        val fileSizeMB = java.io.File(info.path).let { f -> if (f.exists()) "%.1f MB".format(f.length() / (1024.0 * 1024.0)) else "N/A" }
        val lines = mutableListOf<String>()
        lines.add("${getString(R.string.info_path)}: ${info.path}")
        lines.add("${getString(R.string.info_size)}: $fileSizeMB")
        lines.add("${getString(R.string.info_video)}: ${info.videoCodec} ${info.resolution} ${info.frameRate} ${info.videoBitrateKbps}${info.hdrTag}")
        lines.add("${getString(R.string.info_rotation)}: ${info.rotation}°")
        if (info.audioCodec.isNotEmpty()) lines.add("${getString(R.string.info_audio)}: ${info.audioCodec} ${info.audioSampleRateStr} ${info.audioBitrateKbps}")
        if (info.colorSpace.isNotEmpty()) lines.add("${getString(R.string.info_color_space)}: ${info.colorSpace}")
        if (info.colorPrimaries.isNotEmpty()) lines.add("${getString(R.string.info_color_primaries)}: ${info.colorPrimaries}")
        if (info.colorTransfer.isNotEmpty()) lines.add("${getString(R.string.info_color_transfer)}: ${info.colorTransfer}")
        if (info.creationTime.isNotEmpty()) lines.add("${getString(R.string.info_creation_time)}: ${info.creationTime}")
        if (info.fileCreationTime.isNotEmpty()) lines.add("${getString(R.string.info_file_creation_time)}: ${info.fileCreationTime}")
        if (info.location.isNotEmpty()) lines.add("${getString(R.string.info_location)}: ${info.location}")
        // Type-2 (mdta) metadata: camera/lens keys such as com.honor.lens.model or
        // com.apple.quicktime.model, listed verbatim so input and output can be compared.
        if (info.mdtaTags.isNotEmpty()) {
            lines.add("${getString(R.string.info_mdta)} (${info.mdtaTags.size}):")
            info.mdtaTags.forEach { (key, value) -> lines.add("  $key = $value") }
        }
        infoView.text = lines.joinToString("\n")
        card.visibility = android.view.View.VISIBLE
    }

    private fun setupButtons() {
        binding.btnSelectVideo.setOnClickListener {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "video/*"
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                    SettingsManager.getLastVideoDir(requireContext())?.let { uri ->
                        putExtra(android.provider.DocumentsContract.EXTRA_INITIAL_URI, uri)
                    }
                }
            }
            pickVideo.launch(intent)
        }

        binding.btnSelectMultiple.setOnClickListener {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "video/*"
                putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                    SettingsManager.getLastVideoDir(requireContext())?.let { uri ->
                        putExtra(android.provider.DocumentsContract.EXTRA_INITIAL_URI, uri)
                    }
                }
            }
            pickMultipleVideos.launch(intent)
        }

        binding.btnCompress.setOnClickListener {
            when {
                batchVideoUris.isNotEmpty() -> showBatchConfirmDialog()
                videoPath != null -> executeSingleCompress()
                else -> Toast.makeText(requireContext(), getString(R.string.please_select_video), Toast.LENGTH_SHORT).show()
            }
        }

        // 输入视频：优先用用户选中的原始 Uri，缓存副本作为兜底
        binding.btnOpenOriginalVideo.setOnClickListener {
            val uri = inputVideoUri
            val file = videoPath?.let { java.io.File(it) }
            when {
                uri != null -> FileOpenHelper.openVideoUri(requireContext(), uri, file)
                file != null -> FileOpenHelper.openVideo(requireContext(), file)
            }
        }

        binding.btnOpenOriginalLocation.setOnClickListener {
            videoPath?.let { FileOpenHelper.revealWithFeedback(requireContext(), java.io.File(it)) }
        }

        binding.btnOpenOutputVideo.setOnClickListener {
            lastOutputPath?.let { FileOpenHelper.openVideo(requireContext(), java.io.File(it)) }
        }

        binding.btnOpenOutputLocation.setOnClickListener {
            lastOutputPath?.let { FileOpenHelper.revealWithFeedback(requireContext(), java.io.File(it)) }
        }
    }

    private fun setupBatchRecyclerView() {
        batchVideoAdapter = com.pisces312.streamclip.adapter.BatchVideoListAdapter { position ->
            batchVideoUris.removeAt(position)
            batchVideoAdapter?.removeAt(position)
            pathResultCache = null
            updateBatchUi()
        }
        binding.recyclerSelectedVideos.layoutManager = LinearLayoutManager(requireContext())
        binding.recyclerSelectedVideos.adapter = batchVideoAdapter
    }

    private fun updateBatchUi() {
        binding.recyclerSelectedVideos.isVisible = batchVideoUris.isNotEmpty()
        binding.tvBatchStatus.isVisible = batchVideoUris.isNotEmpty()

        batchVideoAdapter?.setItems(ArrayList(batchVideoUris))

        if (pathResultCache == null || pathResultCache?.size != batchVideoUris.size) {
            pathResultCache = batchVideoUris.mapNotNull { uri ->
                FileUtils.getPathResultFromUri(requireContext(), uri)
            }
        }
        val results = pathResultCache ?: emptyList()
        var directCount = 0
        var cacheCount = 0
        for (result in results) {
            if (result.isDirectRead) directCount++ else cacheCount++
        }
        val parts = mutableListOf<String>()
        if (directCount > 0) parts.add(getString(R.string.batch_direct_read, directCount))
        if (cacheCount > 0) parts.add(getString(R.string.batch_cached, cacheCount))
        if (cacheCount > 0) {
            binding.tvBatchStatus.setTextColor(0xFFFF9800.toInt())
        } else {
            binding.tvBatchStatus.setTextColor(0xFF4CAF50.toInt())
        }
        // Show full filenames with extension
        val fileNames = results.joinToString(", ") { java.io.File(it.path).name }
        binding.tvBatchStatus.text = getString(R.string.batch_selected_count, batchVideoUris.size, parts.joinToString(", ")) + "\n" + fileNames
        updateStudioSourceCard()
    }

    private fun showBatchConfirmDialog() {
        if (batchVideoUris.isEmpty()) return

        val config = buildConfig()

        val pathResults = pathResultCache ?: batchVideoUris.mapNotNull { uri ->
            FileUtils.getPathResultFromUri(requireContext(), uri)
        }

        if (pathResults.isEmpty()) {
            Toast.makeText(requireContext(), getString(R.string.cannot_read_videos), Toast.LENGTH_SHORT).show()
            return
        }

        val message = getString(R.string.batch_confirm_message, pathResults.size) + "\n\n"
        AlertDialog.Builder(requireContext())
            .setTitle(getString(R.string.batch_confirm_title))
            .setMessage(message + pathResults.joinToString("\n") { "• ${java.io.File(it.path).name}" })
            .setPositiveButton(R.string.start_batch_compress) { _, _ ->
                val tasks = pathResults.map { pathResult ->
                    val sourceFile = java.io.File(pathResult.path)
                    val outputDir = SettingsManager.getOutputDir(requireContext(), sourceFile)
                    val outputName = SettingsManager.getOutputFileName(
                        requireContext(), sourceFile.name, "compressed", "mp4"
                    )
                    com.pisces312.streamclip.model.BatchTaskItem(
                        type = com.pisces312.streamclip.model.TaskType.COMPRESS,
                        inputPath = pathResult.path,
                        outputPath = java.io.File(outputDir, outputName).absolutePath,
                        config = config.toTaskConfig()
                    )
                }
                com.pisces312.streamclip.service.BatchTaskService.start(requireContext(), tasks)
                batchVideoUris.clear()
                pathResultCache = null
                updateBatchUi()
                startActivity(Intent(requireContext(), com.pisces312.streamclip.ui.BatchTaskActivity::class.java))
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun executeSingleCompress() {
        val path = videoPath ?: return

        val config = buildConfig()
        val sourceFile = java.io.File(path)
        val outputDir = SettingsManager.getOutputDir(requireContext(), sourceFile)
        val outputName = SettingsManager.getOutputFileName(
            requireContext(),
            sourceFile.name,
            "compressed",
            "mp4"
        )
        val outPath = java.io.File(outputDir, outputName).absolutePath

        binding.progressBar.visibility = View.VISIBLE
        binding.tvProgress.visibility = View.VISIBLE
        binding.tvProgress.text = getString(R.string.compressing)
        binding.btnCompress.isEnabled = false

        val window = requireActivity().window
        val keepScreenOn = SettingsManager.isKeepScreenOn(requireContext())
        if (keepScreenOn) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val probe = originalVideoProbe
        val inputFileTimes = sourceFileTimes
        val logDialog = showFfmpegLogDialog()
        val compressJob = viewLifecycleOwner.lifecycleScope.launch(start = CoroutineStart.LAZY) {
            var success = false
            var acceptingUpdates = true
            try {
                val sourceInfo = probe?.await()
                val totalTimeMs = sourceInfo?.durationMs ?: -1L
                val finalResult = FFmpegService.executeCompression(
                    config = config,
                    inputPath = path,
                    outputPath = outPath,
                    source = sourceInfo,
                    onCommand = { logDialog.setCommand(it) },
                    onProgress = { progress ->
                        launch {
                            if (!acceptingUpdates) return@launch
                            binding.progressBar.progress = progress.percent
                            binding.tvProgress.text = "${progress.percent}%"
                            logDialog.updateProgress(progress)
                        }
                    },
                    onLog = { logLine ->
                        launch {
                            if (acceptingUpdates) logDialog.addLog(logLine)
                        }
                    }
                )

                success = finalResult.success
                if (success) {
                    logDialog.updateProgress(
                        FFmpegService.Progress(
                            percent = 100,
                            processedTimeMs = totalTimeMs.coerceAtLeast(0),
                            totalTimeMs = totalTimeMs,
                            outputSizeBytes = java.io.File(outPath).length()
                        )
                    )
                }
                if (finalResult.success) {
                    // Apply rotation by modifying MP4 tkhd display matrix (ffmpeg 6.0 can't do this via CLI)
                    // With -noautorotate, pixels stay in original orientation and tkhd controls display.
                    // config.rotation >= 0 means user explicitly chose a rotation — overwrite tkhd.
                    // config.rotation == -1 ("保持不变"): FFmpeg 8.1 does NOT propagate the source
                    // display matrix through the transcode path (only -c copy propagates it), so the
                    // source rotation must be copied into the output explicitly.
                    if (config.rotation >= 0) {
                        val rotationApplied = Mp4RotationUtils.setRotation(outPath, config.rotation)
                        if (!rotationApplied) {
                            LogCollector.w("Compress", "Failed to apply rotation ${config.rotation}°")
                        }
                    } else {
                        val rotationApplied = Mp4RotationUtils.copyRotation(path, outPath)
                        if (!rotationApplied) {
                            LogCollector.w("Compress", "Failed to preserve source rotation")
                        }
                    }
                    // Camera / lens metadata lives in vendor mdta keys (com.honor.lens.model,
                    // com.apple.quicktime.model, ...). FFmpeg's mov muxer only writes a fixed 4cc
                    // whitelist, so -map_metadata cannot carry them; transplant the source `meta`
                    // box into the output moov instead.
                    if (config.copyMetadata) {
                        // Container colour tags are rewritten from the *bitstream* values, so a
                        // recording whose own colr and VUI disagree would come out labelled
                        // differently from the source. Copy the box; the bitstream stays as the
                        // encoder wrote it, so playback is unchanged.
                        val colorCopied = Mp4MetadataUtils.copyColorTag(path, outPath)
                        if (!colorCopied) {
                            LogCollector.w("Compress", "Failed to preserve colour tags")
                        }
                        val metaCopied = Mp4MetadataUtils.copyCameraMetadata(path, outPath)
                        if (!metaCopied) {
                            LogCollector.w("Compress", "Failed to preserve camera metadata")
                        }
                    }
                    val outFileName = outPath.substring(outPath.lastIndexOf('/') + 1)
                    lastOutputPath = outPath
                    FileUtils.scanFile(requireContext(), java.io.File(outPath))
                    com.pisces312.streamclip.util.ProcessingHistoryStore.recordFile(requireContext(), java.io.File(outPath), "compress")
                    val shootingDate = sourceInfo?.creationTime.orEmpty()
                    if (shootingDate.isNotEmpty()) {
                        FileUtils.applyShootingDate(outPath, shootingDate)
                    } else {
                        inputFileTimes?.let { (creation, modified) ->
                            FileUtils.applyFileTimes(outPath, creation, modified)
                        }
                    }

                    // Probe and display output video info
                    lifecycleScope.launch(Dispatchers.IO) {
                        val outputInfo = FFmpegService.probeMediaInfo(outPath)
                        withContext(Dispatchers.Main) {
                            if (outputInfo != null) {
                                showVideoInfoCard(
                                    card = binding.cardOutputInfo,
                                    title = binding.tvOutputInfoTitle,
                                    infoView = binding.tvOutputInfo,
                                    info = outputInfo
                                )
                                binding.rowOutputActions.visibility = View.VISIBLE
                            }
                        }
                    }

                    Toast.makeText(requireContext(), getString(R.string.compress_complete, outFileName), Toast.LENGTH_LONG).show()
                } else if (finalResult.isCancelled) {
                    logDialog.addLog(FFmpegService.LogLine(getString(R.string.cancelled)))
                } else {
                    Toast.makeText(requireContext(), getString(R.string.compress_failed, finalResult.error), Toast.LENGTH_SHORT).show()
                }
            } finally {
                acceptingUpdates = false
                if (keepScreenOn) window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                _binding?.let {
                    it.progressBar.visibility = View.GONE
                    it.tvProgress.visibility = View.GONE
                    it.btnCompress.isEnabled = true
                }
                logDialog.onComplete(success)
            }
        }
        logDialog.onCancel = { compressJob.cancel() }
        compressJob.start()
    }

    private fun buildConfig(): CompressConfig {
        // Get resolution from spinner (index 0 = "复制", index 1+ = actual resolution)
        val resPositionHw = binding.spinnerResolutionHw.selectedItemPosition

        val resolutionHw = if (resPositionHw == 0) "original" else {
            CompressConfig.SCALE_FACTORS.getOrNull(resPositionHw - 1)?.id ?: "original"
        }

        return if (isHardwareTab) {
            CompressConfig(
                encoder = CompressConfig.HW_ENCODERS[binding.spinnerEncoderHw.selectedItemPosition].first,
                bitrate = CompressConfig.BITRATES[binding.spinnerBitrate.selectedItemPosition].first,
                resolution = resolutionHw,
                frameRate = CompressConfig.FRAME_RATES[binding.spinnerFrameRateHw.selectedItemPosition].first,
                audioEncoder = CompressConfig.AUDIO_ENCODERS[binding.spinnerAudioHw.selectedItemPosition].first,
                audioBitrate = CompressConfig.AUDIO_BITRATES[binding.spinnerAudioBitrateHw.selectedItemPosition].first,
                audioSampleRate = CompressConfig.AUDIO_SAMPLE_RATES[binding.spinnerAudioSampleRateHw.selectedItemPosition].first,
                rotation = CompressConfig.ROTATIONS[binding.spinnerRotationHw.selectedItemPosition].first,
                isHardware = true
            )
        } else {
            SoftwarePanel.buildConfig(this, binding)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private fun showFfmpegLogDialog(totalTimeMs: Long = -1): FfmpegLogDialog {
        val dialogView = layoutInflater.inflate(com.pisces312.streamclip.R.layout.dialog_ffmpeg_log, null)
        val tvCommand = dialogView.findViewById<TextView>(com.pisces312.streamclip.R.id.tvCommand)
        val tvLogs = dialogView.findViewById<TextView>(com.pisces312.streamclip.R.id.tvLogs)
        val btnCopy = dialogView.findViewById<Button>(com.pisces312.streamclip.R.id.btnCopy)
        val btnCancel = dialogView.findViewById<Button>(com.pisces312.streamclip.R.id.btnCancel)
        val progressBar = dialogView.findViewById<android.widget.ProgressBar>(com.pisces312.streamclip.R.id.progressBar)
        val tvPercent = dialogView.findViewById<TextView>(com.pisces312.streamclip.R.id.tvPercent)
        val tvTimeInfo = dialogView.findViewById<TextView>(com.pisces312.streamclip.R.id.tvTimeInfo)
        val tvOutputSize = dialogView.findViewById<TextView>(com.pisces312.streamclip.R.id.tvOutputSize)

        var currentCommand = ""

        val dialog = androidx.appcompat.app.AlertDialog.Builder(requireContext())
            .setView(dialogView)
            .setCancelable(false)
            .create()

        val startTime = System.currentTimeMillis()
        val logBuilder = StringBuilder()

        btnCopy.setOnClickListener {
            val clipboard = requireContext().getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            val clip = android.content.ClipData.newPlainText("FFmpeg Log", "Command:\n$currentCommand\n\nLogs:\n$logBuilder")
            clipboard.setPrimaryClip(clip)
            Toast.makeText(requireContext(), getString(R.string.copied_to_clipboard), Toast.LENGTH_SHORT).show()
        }

        var onCancelCallback: (() -> Unit)? = null
        btnCancel.setOnClickListener {
            val callback = onCancelCallback
            if (callback != null) {
                onCancelCallback = null
                btnCancel.isEnabled = false
                btnCancel.text = getString(R.string.cancelling)
                callback()
            } else {
                // Task is done — dismiss dialog
                dialog.dismiss()
            }
        }

        dialog.show()

        val scrollView = dialogView.findViewById<android.widget.ScrollView>(android.R.id.content)?.findViewById<android.widget.ScrollView>(com.pisces312.streamclip.R.id.tvLogs)?.parent as? android.widget.ScrollView

        return object : FfmpegLogDialog {
            override fun addLog(log: FFmpegService.LogLine) {
                logBuilder.append(log.text).append("\n")
                tvLogs.text = logBuilder.toString()
                (tvLogs.parent as? android.widget.ScrollView)?.post {
                    (tvLogs.parent as? android.widget.ScrollView)?.fullScroll(android.view.View.FOCUS_DOWN)
                }
            }
            override fun onComplete(success: Boolean) {
                onCancelCallback = null
                btnCancel.isEnabled = true
                btnCancel.text = if (success) getString(R.string.done) else getString(R.string.close)
            }
            override var onCancel: (() -> Unit)?
                get() = onCancelCallback
                set(value) { onCancelCallback = value }
            override fun setCommand(command: String) {
                currentCommand = command
                tvCommand.text = command
            }
            override fun updateProgress(progress: FFmpegService.Progress) {
                // percent 为 -1 表示未知总时长
                if (progress.percent >= 0) {
                    progressBar?.progress = progress.percent
                    tvPercent?.text = "${progress.percent}%"
                } else {
                    progressBar?.progress = 0
                    tvPercent?.text = "--%"
                }

                // Calculate elapsed and estimated remaining time
                val elapsedRealMs = System.currentTimeMillis() - startTime

                // Format time info
                val elapsedStr = formatTime(elapsedRealMs / 1000)
                // estimatedRemainingMs 为 -1 表示无法预估
                val remainingStr = if (progress.processedTimeMs >= 0 && progress.percent > 0 && progress.percent < 100) {
                    formatTime((elapsedRealMs / progress.percent.toDouble() * (100 - progress.percent)).toLong() / 1000)
                } else {
                    "--:--"
                }
                tvTimeInfo?.text = "${getString(R.string.progress_elapsed)}: $elapsedStr | ${getString(R.string.progress_remaining)}: $remainingStr"

                // Format output size
                val sizeMB = progress.outputSizeBytes / (1024.0 * 1024.0)
                tvOutputSize?.text = "${getString(R.string.progress_output)}: %.1f MB".format(sizeMB)
            }

        }
    }

    private fun formatTime(seconds: Long): String {
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        val s = seconds % 60
        return if (h > 0) {
            "%d:%02d:%02d".format(h, m, s)
        } else {
            "%02d:%02d".format(m, s)
        }
    }

}
