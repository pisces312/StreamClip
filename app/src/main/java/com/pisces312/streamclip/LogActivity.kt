package com.pisces312.streamclip

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.ViewGroup
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.pisces312.streamclip.databinding.ActivityLogBinding
import com.pisces312.streamclip.databinding.ItemFfmpegLogBinding
import com.pisces312.streamclip.util.LogCollector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 日志查看页面
 */
class LogActivity : BaseActivity() {

    private lateinit var binding: ActivityLogBinding
    private val adapter = LogAdapter()
    private var logs: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityLogBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.title = getString(R.string.title_logs)

        binding.logList.layoutManager = LinearLayoutManager(this).apply { stackFromEnd = true }
        binding.logList.adapter = adapter
        binding.fabScrollBottom.setOnClickListener {
            if (adapter.itemCount > 0) binding.logList.scrollToPosition(adapter.itemCount - 1)
        }

        loadLogs()
    }

    private fun loadLogs() = lifecycleScope.launch {
        val (text, lines) = withContext(Dispatchers.IO) {
            val text = readLogs()
            text to text.lines()
        }
        logs = text
        adapter.setLines(lines)
        binding.loadingLogs.isVisible = false
        invalidateOptionsMenu()
    }

    private fun readLogs(): String = buildString {
        val crashLogs = LogCollector.getCrashLogs(this@LogActivity)
        if (crashLogs.isNotEmpty()) {
            appendLine(getString(R.string.log_section_crash))
            appendLine(crashLogs)
            appendLine("\n" + getString(R.string.log_section_app))
        }

        val fileLogs = LogCollector.getFileLogs(this@LogActivity)
        if (fileLogs.isNotEmpty()) {
            append(fileLogs)
        } else {
            LogCollector.getMemoryLogs().forEach {
                appendLine(it.format())
            }
        }
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.menu_log, menu)
        return true
    }

    override fun onPrepareOptionsMenu(menu: Menu): Boolean {
        for (index in 0 until menu.size()) menu.getItem(index).isEnabled = logs != null
        return super.onPrepareOptionsMenu(menu)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            android.R.id.home -> {
                finish()
                true
            }
            R.id.action_copy -> {
                copyLogs()
                true
            }
            R.id.action_share -> {
                shareLogs()
                true
            }
            R.id.action_clear -> {
                clearLogs()
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }

    private fun copyLogs() {
        val logs = logs ?: return
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("StreamClip Logs", logs))
        Toast.makeText(this, R.string.logs_copied, Toast.LENGTH_SHORT).show()
    }

    private fun shareLogs() {
        val logs = logs ?: return
        val shareIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(android.content.Intent.EXTRA_SUBJECT, getString(R.string.share_logs_subject))
            putExtra(android.content.Intent.EXTRA_TEXT, logs)
        }
        startActivity(android.content.Intent.createChooser(shareIntent, getString(R.string.share_logs)))
    }

    private fun clearLogs() {
        AlertDialog.Builder(this)
            .setTitle(R.string.clear_logs_title)
            .setMessage(R.string.clear_logs_confirm)
            .setPositiveButton(R.string.yes) { _, _ ->
                logs = null
                invalidateOptionsMenu()
                lifecycleScope.launch {
                    withContext(Dispatchers.IO) { LogCollector.clearLogs(this@LogActivity) }
                    logs = ""
                    adapter.setLines(emptyList())
                    invalidateOptionsMenu()
                    Toast.makeText(this@LogActivity, R.string.logs_cleared, Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton(R.string.no, null)
            .show()
    }

    private class LogAdapter : RecyclerView.Adapter<LogAdapter.Holder>() {
        private var lines: List<String> = emptyList()

        fun setLines(newLines: List<String>) {
            val oldSize = lines.size
            lines = newLines
            notifyItemRangeRemoved(0, oldSize)
            notifyItemRangeInserted(0, newLines.size)
        }

        override fun getItemCount(): Int = lines.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
            Holder(ItemFfmpegLogBinding.inflate(android.view.LayoutInflater.from(parent.context), parent, false))

        override fun onBindViewHolder(holder: Holder, position: Int) {
            holder.binding.root.text = lines[position]
        }

        class Holder(val binding: ItemFfmpegLogBinding) : RecyclerView.ViewHolder(binding.root)
    }
}
