package com.pisces312.streamclip.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.PlaybackException
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.tabs.TabLayout
import com.pisces312.streamclip.BaseActivity
import com.pisces312.streamclip.R
import com.pisces312.streamclip.databinding.ActivityProcessingHistoryBinding
import com.pisces312.streamclip.databinding.ItemProcessingHistoryBinding
import com.pisces312.streamclip.util.FileUtils
import com.pisces312.streamclip.util.ProcessingHistoryStore
import com.pisces312.streamclip.util.ProcessingHistoryStore.Entry
import com.pisces312.streamclip.util.ProcessingHistoryStore.MediaKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

class ProcessingHistoryActivity : BaseActivity() {
    private lateinit var binding: ActivityProcessingHistoryBinding
    private val selected = linkedSetOf<String>()
    private var records = emptyList<Entry>()
    private var uriById = emptyMap<String, Uri?>()
    private var refreshJob: Job? = null
    private var player: ExoPlayer? = null
    private var playbackDialog: AlertDialog? = null
    private val adapter = HistoryAdapter()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityProcessingHistoryBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.toolbar.setNavigationOnClickListener { finish() }
        binding.filterTabs.apply {
            listOf(R.string.history_all, R.string.history_video, R.string.history_audio).forEach {
                addTab(newTab().setText(it))
            }
            addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
                override fun onTabSelected(tab: TabLayout.Tab) = render()
                override fun onTabUnselected(tab: TabLayout.Tab) = Unit
                override fun onTabReselected(tab: TabLayout.Tab) = Unit
            })
        }
        binding.recyclerHistory.layoutManager = LinearLayoutManager(this)
        binding.recyclerHistory.adapter = adapter
        binding.btnMerge.setOnClickListener { mergeSelected() }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    override fun onStop() {
        playbackDialog?.dismiss()
        releasePlayer()
        super.onStop()
    }

    private fun releasePlayer() {
        player?.release()
        player = null
    }

    private fun refresh() {
        refreshJob?.cancel()
        refreshJob = lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                val items = ProcessingHistoryStore.entries(this@ProcessingHistoryActivity)
                items to items.associate { it.id to it.accessibleUri(this@ProcessingHistoryActivity) }
            }
            records = result.first
            uriById = result.second
            selected.retainAll(records.filter { uriById[it.id] != null }.map { it.id }.toSet())
            render()
        }
    }

    private fun render() {
        if (!::binding.isInitialized) return
        val list = when (binding.filterTabs.selectedTabPosition) {
            1 -> records.filter { it.kind == MediaKind.VIDEO }
            2 -> records.filter { it.kind == MediaKind.AUDIO }
            else -> records
        }
        adapter.items = list
        adapter.notifyDataSetChanged()
        binding.tvEmpty.isVisible = list.isEmpty()
        binding.recyclerHistory.isVisible = list.isNotEmpty()
        updateSelection()
    }

    private fun updateSelection() {
        binding.tvSummary.text = getString(R.string.history_summary, records.size, selected.size)
        binding.btnMerge.isEnabled = selected.size >= 2
        binding.btnMerge.isVisible = binding.filterTabs.selectedTabPosition != 2 || selected.isNotEmpty()
    }

    private fun getUri(entry: Entry, action: (Uri) -> Unit) {
        lifecycleScope.launch {
            val uri = withContext(Dispatchers.IO) { entry.accessibleUri(this@ProcessingHistoryActivity) }
            if (uri == null) {
                Toast.makeText(this@ProcessingHistoryActivity, R.string.history_missing, Toast.LENGTH_SHORT).show()
                refresh()
            } else action(uri)
        }
    }

    private fun mergeSelected() {
        val ordered = selected.mapNotNull { id -> records.firstOrNull { it.id == id && it.kind == MediaKind.VIDEO } }
        lifecycleScope.launch {
            val uris = withContext(Dispatchers.IO) { ordered.mapNotNull { it.accessibleUri(this@ProcessingHistoryActivity) } }
            if (uris.size != ordered.size || uris.size < 2) {
                Toast.makeText(this@ProcessingHistoryActivity, R.string.history_missing, Toast.LENGTH_SHORT).show()
                refresh()
            } else {
                startActivity(Intent(this@ProcessingHistoryActivity, HistoryMergeActivity::class.java).apply {
                    putStringArrayListExtra(HistoryMergeActivity.EXTRA_URIS, ArrayList(uris.map { it.toString() }))
                })
            }
        }
    }

    private fun play(entry: Entry) = getUri(entry) { uri ->
        playbackDialog?.dismiss()
        releasePlayer()
        val view = PlayerView(this).apply {
            useController = true
            setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
            minimumHeight = (260 * resources.displayMetrics.density).toInt()
        }
        val instance = ExoPlayer.Builder(this).build()
        player = instance
        view.player = instance
        val dialog = AlertDialog.Builder(this)
            .setTitle(entry.name).setView(view).setPositiveButton(R.string.close, null).create()
        playbackDialog = dialog
        dialog.setOnDismissListener {
            view.player = null
            releasePlayer()
            playbackDialog = null
        }
        instance.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                Toast.makeText(this@ProcessingHistoryActivity, R.string.history_play_error, Toast.LENGTH_LONG).show()
            }
        })
        dialog.show()
        instance.setMediaItem(MediaItem.fromUri(uri))
        instance.prepare()
        instance.playWhenReady = true
    }

    private fun reuse(entry: Entry, target: Class<*>) = getUri(entry) { uri ->
        try {
            startActivity(Intent(this, target).apply {
                if (target == AudioEditorActivity::class.java) {
                    putExtra(AudioEditorActivity.EXTRA_AUDIO_URI, uri.toString())
                    putExtra(AudioEditorActivity.EXTRA_MODE, AudioEditorActivity.MODE_EDIT)
                } else if (target == HistoryAudioCompressActivity::class.java) {
                    putExtra(HistoryAudioCompressActivity.EXTRA_URI, uri.toString())
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                } else {
                    setDataAndType(uri, "video/*")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            })
        } catch (_: Exception) {
            Toast.makeText(this, R.string.history_missing, Toast.LENGTH_SHORT).show()
        }
    }

    private fun actions(entry: Entry) {
        val actions = mutableListOf<Pair<Int, () -> Unit>>()
        if (uriById[entry.id] != null) {
            if (entry.kind == MediaKind.VIDEO) {
                actions.add(R.string.history_reuse_trim to { reuse(entry, TrimActivity::class.java) })
                actions.add(R.string.history_reuse_compress to { reuse(entry, CompressActivity::class.java) })
                actions.add(R.string.history_reuse_extract to { reuse(entry, ExtractActivity::class.java) })
                actions.add(R.string.history_reuse_metadata to { reuse(entry, MetadataActivity::class.java) })
            } else {
                actions.add(R.string.history_reuse_audio to { reuse(entry, AudioEditorActivity::class.java) })
                actions.add(R.string.history_reuse_audio_compress to { reuse(entry, HistoryAudioCompressActivity::class.java) })
            }
        }
        actions.add(R.string.history_remove to {
            AlertDialog.Builder(this)
                .setTitle(R.string.history_remove)
                .setMessage(R.string.history_remove_confirm)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.history_remove) { _, _ ->
                    ProcessingHistoryStore.remove(this, setOf(entry.id))
                    selected.remove(entry.id)
                    refresh()
                }.show()
        })
        AlertDialog.Builder(this).setTitle(entry.name)
            .setItems(actions.map { getString(it.first) }.toTypedArray()) { _, which -> actions[which].second() }
            .show()
    }

    private fun operationLabel(operation: String): String = getString(when (operation) {
        "trim" -> R.string.history_operation_trim
        "merge" -> R.string.history_operation_merge
        "compress", "native_compress" -> R.string.history_operation_compress
        "extract" -> R.string.history_operation_extract
        "audio_compress" -> R.string.history_operation_audio_compress
        "audio_edit" -> R.string.history_operation_audio_edit
        "metadata" -> R.string.history_operation_metadata
        "batch" -> R.string.history_operation_batch
        else -> R.string.history_operation_custom
    })

    private inner class HistoryAdapter : RecyclerView.Adapter<HistoryAdapter.Holder>() {
        var items = emptyList<Entry>()
        inner class Holder(val row: ItemProcessingHistoryBinding) : RecyclerView.ViewHolder(row.root)
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            Holder(ItemProcessingHistoryBinding.inflate(LayoutInflater.from(parent.context), parent, false))
        override fun getItemCount(): Int = items.size
        override fun onBindViewHolder(holder: Holder, position: Int) {
            val entry = items[position]
            val row = holder.row
            val available = uriById[entry.id] != null
            row.tvName.text = entry.name
            row.tvInfo.text = listOfNotNull(operationLabel(entry.operation),
                DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(entry.completedAt)),
                entry.bytes.takeIf { it > 0 }?.let { FileUtils.formatFileSize(it) }).joinToString(" · ")
            row.ivType.setImageResource(if (entry.kind == MediaKind.VIDEO) R.drawable.ic_video else R.drawable.ic_audio)
            row.tvMissing.isVisible = !available
            row.btnPlay.isEnabled = available
            row.btnPlay.setOnClickListener { play(entry) }
            row.btnActions.setOnClickListener { actions(entry) }
            row.root.setOnLongClickListener { actions(entry); true }
            row.checkSelect.setOnCheckedChangeListener(null)
            row.checkSelect.isVisible = entry.kind == MediaKind.VIDEO
            row.checkSelect.isEnabled = available
            row.checkSelect.isChecked = entry.id in selected
            row.checkSelect.setOnCheckedChangeListener { _, checked ->
                if (checked && available) selected.add(entry.id) else selected.remove(entry.id)
                updateSelection()
            }
        }
    }
}
