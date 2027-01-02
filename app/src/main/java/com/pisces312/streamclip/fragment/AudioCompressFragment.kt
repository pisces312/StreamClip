package com.pisces312.streamclip.fragment

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.pisces312.streamclip.R
import com.pisces312.streamclip.databinding.FragmentAudioCompressBinding
import com.pisces312.streamclip.model.CompressConfig
import com.pisces312.streamclip.service.FFmpegService
import com.pisces312.streamclip.util.FileUtils
import com.pisces312.streamclip.util.LogCollector
import com.pisces312.streamclip.util.SettingsManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AudioCompressFragment : Fragment() {

    interface FfmpegLogDialog {
        fun addLog(log: FFmpegService.LogLine)
        fun onComplete(success: Boolean)
        fun updateProgress(progress: FFmpegService.Progress)
        var onCancel: (() -> Unit)?
    }

    private var _binding: FragmentAudioCompressBinding? = null
    private val binding get() = _binding!!
    private var videoPath: String? = null
    private var originalMediaInfo: com.pisces312.streamclip.model.MediaInfo? = null
    private var isAudioOnlyInput: Boolean = false
    private var sourceFileTimes: Pair<java.nio.file.attribute.FileTime?, java.nio.file.attribute.FileTime?>? = null

    private val pickVideo = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.data?.let { uri ->
                handleVideoSelected(uri)
            }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentAudioCompressBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setupSpinners()
        setupButtons()
        setupHelpButtons()
        arguments?.getString(ARG_HISTORY_URI)?.let { handleVideoSelected(Uri.parse(it)) }
    }

    companion object { const val ARG_HISTORY_URI = "history_audio_uri" }

    private fun setupSpinners() {
        // Audio Encoder
        binding.spinnerAudioEncoder.adapter = ArrayAdapter(
            requireContext(),
            android.R.layout.simple_spinner_dropdown_item,
            CompressConfig.AUDIO_ENCODERS.map { localizeLabel(it.first, it.second) }
        )
        binding.spinnerAudioEncoder.setSelection(2) // AAC default (index 0=none, 1=copy)

        // Audio Bitrate
        binding.spinnerAudioBitrate.adapter = ArrayAdapter(
            requireContext(),
            android.R.layout.simple_spinner_dropdown_item,
            CompressConfig.AUDIO_BITRATES.map { localizeLabel(it.first, it.second) }
        )
        binding.spinnerAudioBitrate.setSelection(3) // 128k

        // Audio Sample Rate
        binding.spinnerAudioSampleRate.adapter = ArrayAdapter(
            requireContext(),
            android.R.layout.simple_spinner_dropdown_item,
            CompressConfig.AUDIO_SAMPLE_RATES.map { localizeLabel(it.first, it.second) }
        )
        binding.spinnerAudioSampleRate.setSelection(0) // copy default

        setupAudioVisibilityListener()
    }

    private fun localizeLabel(key: String, fallback: String): String = when (key) {
        "none" -> getString(R.string.cfg_none)
        "copy" -> getString(R.string.cfg_copy)
        else -> fallback
    }

    private fun setupAudioVisibilityListener() {
        binding.spinnerAudioEncoder.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val encoder = CompressConfig.AUDIO_ENCODERS[position].first
                binding.panelAudioOptions.visibility = if (encoder == "copy" || encoder == "none") View.GONE else View.VISIBLE
                updateEstimate()
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
        binding.spinnerAudioBitrate.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) { updateEstimate() }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
        binding.panelAudioOptions.visibility = View.VISIBLE // AAC default (index 2)
    }

    private fun setupHelpButtons() {
        val helpMap = mapOf(
            binding.btnHelpAudioEncoder to "audio",
            binding.btnHelpAudioBitrate to "audioBitrate",
            binding.btnHelpAudioSampleRate to "audioSampleRate"
        )
        helpMap.forEach { (view, key) ->
            view.setOnClickListener { showHelpDialog(key) }
        }
    }

    private fun showHelpDialog(key: String) {
        val title = when (key) {
            "audio" -> getString(R.string.cfg_audio)
            "audioBitrate" -> getString(R.string.cfg_audio_bitrate)
            "audioSampleRate" -> getString(R.string.cfg_audio_sample_rate)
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

    private fun setupButtons() {
        binding.btnSelectVideo.setOnClickListener {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "audio/*"
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                    SettingsManager.getLastVideoDir(requireContext())?.let { uri ->
                        putExtra(android.provider.DocumentsContract.EXTRA_INITIAL_URI, uri)
                    }
                }
            }
            // Also allow video files
            intent.putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("video/*", "audio/*"))
            pickVideo.launch(intent)
        }

        binding.btnCompress.setOnClickListener {
            if (videoPath != null) {
                executeCompress()
            } else {
                Toast.makeText(requireContext(), getString(R.string.please_select_video), Toast.LENGTH_SHORT).show()
            }
        }

        binding.btnCompress.text = getString(R.string.start_audio_compress)
    }

    private fun handleVideoSelected(uri: Uri) {
        val path = FileUtils.getPathFromUri(requireContext(), uri)
        if (path != null) {
            videoPath = path
            binding.btnSelectVideo.text = getString(R.string.studio_audio_change)
            binding.tvOriginalPath.text = inputDisplayName(uri, path)
            binding.tvOriginalInfo.text = getString(R.string.studio_audio_loading)
            binding.cardOutputInfo.visibility = View.GONE
            SettingsManager.setLastVideoDir(requireContext(), uri)
            sourceFileTimes = FileUtils.readFileTimes(path)
            isAudioOnlyInput = false
            originalMediaInfo = null
            updateEstimate()

            lifecycleScope.launch(Dispatchers.IO) {
                val info = FFmpegService.probeMediaInfo(path)
                withContext(Dispatchers.Main) {
                    if (_binding == null || videoPath != path) return@withContext
                    if (info != null) {
                        originalMediaInfo = info
                        isAudioOnlyInput = info.video == null
                        if (info.video != null) {
                            showVideoInfo()
                        } else if (info.audio != null) {
                            showAudioInfo(path, info)
                        } else {
                            Toast.makeText(requireContext(), R.string.info_format_error, Toast.LENGTH_SHORT).show()
                        }
                        updateEstimate()
                    } else {
                        binding.tvOriginalInfo.text = getString(R.string.studio_audio_select_hint)
                    }
                }
            }
        } else {
            Toast.makeText(requireContext(), getString(R.string.cannot_get_path), Toast.LENGTH_SHORT).show()
        }
    }

    private fun inputDisplayName(uri: Uri, path: String): String {
        return runCatching {
            requireContext().contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull() ?: java.io.File(path).name
    }

    private fun showAudioInfo(path: String, info: com.pisces312.streamclip.model.MediaInfo) {
        val fileSizeMB = java.io.File(path).let { f -> if (f.exists()) "%.1f MB".format(f.length() / (1024.0 * 1024.0)) else "N/A" }
        val lines = mutableListOf<String>()
        lines.add(listOfNotNull(fileSizeMB, info.durationMs.takeIf { it >= 0 }?.let { "%02d:%02d".format(it / 60000, (it / 1000) % 60) }).joinToString(" • "))
        val audio = info.audio
        lines.add("${getString(R.string.info_audio)}: ${audio?.codec ?: ""} ${info.audioSampleRate}Hz ${audio?.channelLayout ?: ""}")
        if (info.creationTime.isNotEmpty()) lines.add("${getString(R.string.info_creation_time)}: ${info.creationTime}")
        binding.tvOriginalInfo.text = lines.joinToString("\n")
    }

    private fun showVideoInfo() {
        val info = originalMediaInfo ?: return
        val fileSizeMB = java.io.File(info.path).let { f -> if (f.exists()) "%.1f MB".format(f.length() / (1024.0 * 1024.0)) else "N/A" }
        val lines = mutableListOf<String>()
        lines.add(listOfNotNull(fileSizeMB, info.durationMs.takeIf { it >= 0 }?.let { "%02d:%02d".format(it / 60000, (it / 1000) % 60) }).joinToString(" • "))
        lines.add("${getString(R.string.info_video)}: ${info.videoCodec} ${info.resolution} ${info.frameRate}")
        if (info.audioCodec.isNotEmpty()) lines.add("${getString(R.string.info_audio)}: ${info.audioCodec} ${info.audioSampleRateStr} ${info.audioBitrateKbps}")
        binding.tvOriginalInfo.text = lines.joinToString("\n")
    }

    private fun updateEstimate() {
        val view = _binding ?: return
        val info = originalMediaInfo
        val encoder = CompressConfig.AUDIO_ENCODERS.getOrNull(view.spinnerAudioEncoder.selectedItemPosition)?.first
        val bitrate = CompressConfig.AUDIO_BITRATES.getOrNull(view.spinnerAudioBitrate.selectedItemPosition)?.first
        val videoRate = if (info?.video == null) 0L else info.videoBitrate.takeIf { it > 0 }
        val audioRate = when (encoder) {
            "none" -> 0L
            "copy" -> if (info?.audio == null) 0L else info.audioBitrate.takeIf { it > 0 }
            "aac", "libmp3lame" -> bitrate?.toLongOrNull()?.times(1000)
            else -> null
        }
        val estimate = if (info != null && info.durationMs > 0 && videoRate != null && audioRate != null && videoRate + audioRate > 0) {
            (videoRate.toDouble() + audioRate.toDouble()) * info.durationSec / 8_000_000.0
        } else null
        view.tvEstimate.text = if (estimate != null) getString(R.string.studio_audio_estimate, estimate)
        else getString(R.string.studio_audio_estimate_unknown)
    }

    private fun executeCompress() {
        val path = videoPath ?: return

        val audioEncoder = CompressConfig.AUDIO_ENCODERS[binding.spinnerAudioEncoder.selectedItemPosition].first
        val audioBitrate = CompressConfig.AUDIO_BITRATES[binding.spinnerAudioBitrate.selectedItemPosition].first
        val audioSampleRate = CompressConfig.AUDIO_SAMPLE_RATES[binding.spinnerAudioSampleRate.selectedItemPosition].first

        val sourceFile = java.io.File(path)
        val outputDir = SettingsManager.getOutputDir(requireContext(), sourceFile)

        // Determine output extension based on input type and encoder
        val outputExt = if (isAudioOnlyInput) {
            when (audioEncoder) {
                "aac" -> "m4a"
                "libmp3lame" -> "mp3"
                "flac" -> "flac"
                else -> originalMediaInfo?.audioExtension ?: "m4a"
            }
        } else {
            "mp4"
        }

        val outputName = SettingsManager.getOutputFileName(
            requireContext(), sourceFile.name, "audio_compressed", outputExt
        )
        val outPath = java.io.File(outputDir, outputName).absolutePath

        val cmd = buildString {
            append("-y -i \"$path\" ")
            if (!isAudioOnlyInput) {
                append("-c:v copy ")
            }
            if (audioEncoder == "none") {
                append("-an ")
            } else {
                append("-c:a $audioEncoder ")
                if (audioEncoder != "copy") {
                    if (audioBitrate != "copy") {
                        append("-b:a ${audioBitrate}k ")
                    }
                    if (audioSampleRate != "copy") {
                        append("-ar $audioSampleRate ")
                    }
                }
            }
            if (isAudioOnlyInput) {
                append("-vn ")
            }
            append("\"$outPath\"")
        }

        binding.progressBar.visibility = View.VISIBLE
        binding.tvProgress.visibility = View.VISIBLE
        binding.tvProgress.text = getString(R.string.compressing)
        binding.btnCompress.isEnabled = false

        if (SettingsManager.isKeepScreenOn(requireContext())) {
            requireActivity().window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }

        val logDialog = showFfmpegLogDialog(cmd)

        val compressJob = viewLifecycleOwner.lifecycleScope.launch {
            val totalTimeMs = originalMediaInfo?.durationMs ?: -1L
            LogCollector.d("AudioCompress", "Command: $cmd")

            logDialog.onCancel = {
                FFmpegService.cancelCurrentSession()
            }

            val result = FFmpegService.executeCommand(
                cmd,
                outPath,
                totalTimeMs = totalTimeMs,
                onProgress = { progress ->
                    viewLifecycleOwner.lifecycleScope.launch(Dispatchers.Main) {
                        if (_binding == null) return@launch
                        binding.progressBar.progress = progress.percent
                        binding.tvProgress.text = "${progress.percent}%"
                        logDialog.updateProgress(progress)
                    }
                },
                onLog = { logLine ->
                    viewLifecycleOwner.lifecycleScope.launch(Dispatchers.Main) {
                        if (_binding == null) return@launch
                        logDialog.addLog(logLine)
                    }
                }
            )

            withContext(Dispatchers.Main) {
                binding.progressBar.visibility = View.GONE
                binding.tvProgress.visibility = View.GONE
                binding.btnCompress.isEnabled = true
                binding.progressBar.progress = 100
                requireActivity().window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                logDialog.updateProgress(
                    FFmpegService.Progress(
                        percent = 100,
                        processedTimeMs = totalTimeMs.coerceAtLeast(0),
                        totalTimeMs = totalTimeMs,
                        outputSizeBytes = java.io.File(outPath).length()
                    )
                )
                logDialog.onComplete(result.success)

                if (result.success) {
                    val outFileName = outPath.substring(outPath.lastIndexOf('/') + 1)
                    FileUtils.scanFile(requireContext(), java.io.File(outPath))
                    com.pisces312.streamclip.util.ProcessingHistoryStore.recordFile(requireContext(), java.io.File(outPath), "audio_compress")
                    val shootingDate = originalMediaInfo?.creationTime.orEmpty()
                    if (shootingDate.isNotEmpty()) {
                        FileUtils.applyShootingDate(outPath, shootingDate)
                    } else {
                        sourceFileTimes?.let { (creation, modified) ->
                            FileUtils.applyFileTimes(outPath, creation, modified)
                        }
                    }
                    Toast.makeText(requireContext(), getString(R.string.compress_complete, outFileName), Toast.LENGTH_LONG).show()
                } else {
                    Toast.makeText(requireContext(), getString(R.string.compress_failed, result.error), Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun showFfmpegLogDialog(command: String): FfmpegLogDialog {
        val dialogView = layoutInflater.inflate(R.layout.dialog_ffmpeg_log, null)
        val tvCommand = dialogView.findViewById<TextView>(R.id.tvCommand)
        val tvLogs = dialogView.findViewById<TextView>(R.id.tvLogs)
        val btnCopy = dialogView.findViewById<Button>(R.id.btnCopy)
        val btnCancel = dialogView.findViewById<Button>(R.id.btnCancel)

        tvCommand.text = command

        val dialog = AlertDialog.Builder(requireContext())
            .setView(dialogView)
            .setCancelable(false)
            .create()

        val logBuilder = StringBuilder()

        btnCopy.setOnClickListener {
            val clipboard = requireContext().getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            val clip = android.content.ClipData.newPlainText("FFmpeg Log", "Command:\n$command\n\nLogs:\n$logBuilder")
            clipboard.setPrimaryClip(clip)
            Toast.makeText(requireContext(), getString(R.string.copied_to_clipboard), Toast.LENGTH_SHORT).show()
        }

        var onCancelCallback: (() -> Unit)? = null
        val cancelHandler = Handler(Looper.getMainLooper())
        btnCancel.setOnClickListener {
            val callback = onCancelCallback
            if (callback != null) {
                callback()
                onCancelCallback = null
                btnCancel.isEnabled = false
                btnCancel.text = getString(R.string.cancelling)
                cancelHandler.postDelayed({
                    if (dialog.isShowing) {
                        btnCancel.isEnabled = true
                        btnCancel.text = getString(R.string.close)
                    }
                }, 500)
            } else {
                dialog.dismiss()
            }
        }

        dialog.show()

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
            override fun updateProgress(progress: FFmpegService.Progress) {}
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
