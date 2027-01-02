package com.pisces312.streamclip.fragment

import com.pisces312.streamclip.R
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.appcompat.app.AlertDialog
import com.pisces312.streamclip.adapter.VideoListAdapter
import com.pisces312.streamclip.databinding.FragmentMergeBinding
import com.pisces312.streamclip.model.MediaInfo
import com.pisces312.streamclip.service.FFmpegService
import com.pisces312.streamclip.util.FileUtils
import com.pisces312.streamclip.util.ResultDialogHelper
import com.pisces312.streamclip.util.SettingsManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MergeFragment : Fragment() {

    private var _binding: FragmentMergeBinding? = null
    private val binding get() = _binding!!
    private val videoUris = mutableListOf<Uri>()
    private lateinit var adapter: VideoListAdapter
    companion object { const val ARG_HISTORY_URIS = "history_uris" }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putStringArrayList(ARG_HISTORY_URIS, ArrayList(videoUris.map { it.toString() }))
    }

    private val pickVideos = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.clipData?.let { clipData ->
                for (i in 0 until clipData.itemCount) {
                    val uri = clipData.getItemAt(i).uri
                    videoUris.add(uri)
                    if (i == 0) {
                        SettingsManager.setLastVideoDir(requireContext(), uri)
                    }
                }
                adapter.notifyDataSetChanged()
                updateUi()
                updateInputStatus()
            } ?: result.data?.data?.let { uri ->
                videoUris.add(uri)
                SettingsManager.setLastVideoDir(requireContext(), uri)
                adapter.notifyDataSetChanged()
                updateUi()
                updateInputStatus()
            }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentMergeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val initial = savedInstanceState?.getStringArrayList(ARG_HISTORY_URIS)
            ?: arguments?.getStringArrayList(ARG_HISTORY_URIS)
        if (videoUris.isEmpty()) initial?.mapNotNull { raw ->
            runCatching { Uri.parse(raw) }.getOrNull()?.takeIf { it.scheme == "content" }
        }?.let { videoUris.addAll(it) }
        adapter = VideoListAdapter(videoUris) { position ->
            videoUris.removeAt(position)
            adapter.notifyDataSetChanged()
            updateUi()
            updateInputStatus()
        }

        binding.recyclerView.layoutManager = LinearLayoutManager(requireContext())
        binding.recyclerView.adapter = adapter

        binding.btnAddVideo.setOnClickListener {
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
            pickVideos.launch(intent)
        }

        binding.btnExecute.setOnClickListener {
            executeMerge()
        }
        updateUi()
        if (videoUris.isNotEmpty()) updateInputStatus()
    }

    private fun updateUi() {
        binding.tvVideoCount.text = getString(R.string.merge_selected_count, videoUris.size)
        binding.btnExecute.isEnabled = videoUris.size >= 2
        binding.studioMergeEmpty.visibility = if (videoUris.isEmpty()) View.VISIBLE else View.GONE
        binding.recyclerView.visibility = if (videoUris.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun updateInputStatus() {
        if (videoUris.isEmpty()) {
            binding.tvStatus.visibility = View.GONE
            return
        }
        var directCount = 0
        var cacheCount = 0
        for (uri in videoUris) {
            val result = FileUtils.getPathResultFromUri(requireContext(), uri)
            if (result != null) {
                if (result.isDirectRead) directCount++ else cacheCount++
            }
        }
        binding.tvStatus.visibility = View.VISIBLE
        val parts = mutableListOf<String>()
        if (directCount > 0) parts.add("${getString(R.string.merge_direct_read)}: $directCount")
        if (cacheCount > 0) parts.add("${getString(R.string.merge_cached)}: $cacheCount")
        if (cacheCount > 0) {
            binding.tvStatus.text = "⚠️ ${parts.joinToString(", ")}"
            binding.tvStatus.setTextColor(0xFFFF9800.toInt())
        } else {
            binding.tvStatus.text = "✅ ${parts.joinToString(", ")}"
            binding.tvStatus.setTextColor(0xFF4CAF50.toInt())
        }
    }

    private fun updateOutputStatus(outputFile: java.io.File) {
        binding.tvStatus.text = getString(R.string.status_output, outputFile.absolutePath)
        binding.tvStatus.setTextColor(0xFF2196F3.toInt())
    }

    private fun executeMerge() {
        if (videoUris.size < 2) {
            Toast.makeText(requireContext(), getString(R.string.select_at_least_2), Toast.LENGTH_SHORT).show()
            return
        }

        viewLifecycleOwner.lifecycleScope.launch {
            binding.progressBar.visibility = View.VISIBLE
            binding.btnExecute.isEnabled = false
            if (SettingsManager.isKeepScreenOn(requireContext())) {
                requireActivity().window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }

            val paths = mutableListOf<String>()
            for (uri in videoUris) {
                val pathResult = FileUtils.getPathResultFromUri(requireContext(), uri)
                if (pathResult != null) {
                    paths.add(pathResult.path)
                } else {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(requireContext(), getString(R.string.cannot_read_video), Toast.LENGTH_SHORT).show()
                        binding.progressBar.visibility = View.GONE
                        binding.btnExecute.isEnabled = true
                        requireActivity().window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                    return@launch
                }
            }

            // Probe video info for all files
            val mediaInfos = mutableListOf<MediaInfo>()
            for (path in paths) {
                val info = FFmpegService.probeMediaInfo(path)
                if (info == null) {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(requireContext(), getString(R.string.cannot_probe_video, java.io.File(path).name), Toast.LENGTH_SHORT).show()
                        binding.progressBar.visibility = View.GONE
                        binding.btnExecute.isEnabled = true
                        requireActivity().window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                    return@launch
                }
                mediaInfos.add(info)
            }

            // Check compatibility
            val firstInfo = mediaInfos[0]
            val incompatibleFiles = mutableListOf<Pair<String, List<Pair<String, String>>>>()
            for (i in 1 until mediaInfos.size) {
                val info = mediaInfos[i]
                if (!firstInfo.isCompatibleWith(info)) {
                    val fields = firstInfo.getIncompatibleFields(info)
                    incompatibleFiles.add(java.io.File(info.path).name to fields)
                }
            }

            if (incompatibleFiles.isNotEmpty()) {
                withContext(Dispatchers.Main) {
                    binding.progressBar.visibility = View.GONE
                    binding.btnExecute.isEnabled = true
                    requireActivity().window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    showIncompatibleDialog(firstInfo, incompatibleFiles)
                }
                return@launch
            }

            val firstSourceFile = java.io.File(paths[0])
            val outputDir = SettingsManager.getOutputDir(requireContext(), firstSourceFile)
            val outputName = SettingsManager.getOutputFileName(
                requireContext(),
                firstSourceFile.name,
                "merged",
                "mp4"
            )
            val outputFile = java.io.File(outputDir, outputName)

            val result = FFmpegService.mergeVideos(requireContext(), paths, outputFile.absolutePath)

            withContext(Dispatchers.Main) {
                binding.progressBar.visibility = View.GONE
                binding.btnExecute.isEnabled = true
                binding.progressBar.progress = 100
                requireActivity().window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

                if (result.success) {
                    FileUtils.scanFile(requireContext(), outputFile)
                    com.pisces312.streamclip.util.ProcessingHistoryStore.recordFile(requireContext(), outputFile, "merge")
                    updateOutputStatus(outputFile)
                    if (isAdded) {
                        ResultDialogHelper.show(
                            requireContext(),
                            getString(R.string.result_success_merge),
                            outputFile
                        )
                    }
                } else {
                    val errorMsg = when (result.error) {
                        "MERGE_NEED_2" -> getString(R.string.merge_need_2)
                        else -> result.error ?: getString(R.string.trim_unknown_error)
                    }
                    Toast.makeText(requireContext(), getString(R.string.failed, errorMsg), Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun getFieldName(key: String): String = when (key) {
        "resolution" -> getString(R.string.diff_resolution)
        "videoCodec" -> getString(R.string.diff_video_codec)
        "audioCodec" -> getString(R.string.diff_audio_codec)
        "frameRate" -> getString(R.string.diff_framerate)
        "pixelFormat" -> getString(R.string.diff_pixel_format)
        "rotation" -> getString(R.string.diff_rotation)
        else -> key
    }

    private fun showIncompatibleDialog(
        firstInfo: MediaInfo,
        incompatibleFiles: List<Pair<String, List<Pair<String, String>>>>
    ) {
        val message = buildString {
            appendLine(getString(R.string.merge_incompatible))
            appendLine()
            appendLine("${getString(R.string.merge_ref_video)}: ${java.io.File(firstInfo.path).name}")
            appendLine("  ${getString(R.string.diff_resolution)}: ${firstInfo.resolution}")
            appendLine("  ${getString(R.string.diff_video_codec)}: ${firstInfo.videoCodec}")
            appendLine("  ${getString(R.string.diff_audio_codec)}: ${firstInfo.audioCodec}")
            appendLine("  ${getString(R.string.diff_framerate)}: ${firstInfo.frameRate}")
            appendLine("  ${getString(R.string.diff_pixel_format)}: ${firstInfo.pixelFormat}")
            appendLine("  ${getString(R.string.diff_rotation)}: ${firstInfo.rotation}°")
            appendLine()
            appendLine("${getString(R.string.merge_incompatible_videos)}:")
            for ((fileName, fields) in incompatibleFiles) {
                appendLine("  $fileName")
                appendLine("    ${fields.joinToString(", ") { getFieldName(it.first) + ": " + it.second }}")
            }
        }

        AlertDialog.Builder(requireContext())
            .setTitle(getString(R.string.incompatible_params))
            .setMessage(message)
            .setPositiveButton(getString(R.string.ok), null)
            .show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
