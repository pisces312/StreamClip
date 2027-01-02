package com.pisces312.streamclip.ui

import com.pisces312.streamclip.R
import com.pisces312.streamclip.model.BatchTaskItem
import com.pisces312.streamclip.model.TaskStatus
import com.google.android.material.tabs.TabLayout
import android.os.Bundle
import com.pisces312.streamclip.BaseActivity
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.pisces312.streamclip.adapter.BatchTaskAdapter
import com.pisces312.streamclip.databinding.ActivityBatchTaskBinding
import com.pisces312.streamclip.service.BatchTaskService
import com.pisces312.streamclip.service.TaskQueueManager
import com.pisces312.streamclip.util.FileOpenHelper
import kotlinx.coroutines.launch

class BatchTaskActivity : BaseActivity() {

    private lateinit var binding: ActivityBatchTaskBinding
    private lateinit var adapter: BatchTaskAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityBatchTaskBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        adapter = BatchTaskAdapter(
            onRetry = { taskId ->
                // Enqueue alone is not enough: the service may have already stopped
                // itself when the queue drained, so (re)start it with the new task.
                TaskQueueManager.retryTask(taskId)?.let { task ->
                    BatchTaskService.start(this, listOf(task))
                }
                refreshTasks()
            },
            onCancel = { taskId ->
                try {
                    if (BatchTaskService.isRunning) {
                        // Real cancellation: kills the running coroutine + FFmpeg session.
                        BatchTaskService.cancelTask(this, taskId)
                    } else {
                        // Service already gone — just fix the stored status / dequeue.
                        TaskQueueManager.markCancelled(taskId)
                    }
                } catch (e: Exception) {
                    // startService can throw if the app somehow left the foreground.
                    TaskQueueManager.markCancelled(taskId)
                }
                refreshTasks()
            },
            onOpen = { outputPath ->
                FileOpenHelper.openVideo(this, java.io.File(outputPath))
            }
        )

        binding.recyclerTasks.layoutManager = LinearLayoutManager(this)
        binding.recyclerTasks.adapter = adapter

        binding.fabClear.setOnClickListener {
            TaskQueueManager.clearCompleted()
            refreshTasks()
        }

        binding.queueFilter.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) = refreshTasks()
            override fun onTabUnselected(tab: TabLayout.Tab) = Unit
            override fun onTabReselected(tab: TabLayout.Tab) = Unit
        })
        observeTasks()
    }

    private fun observeTasks() {
        lifecycleScope.launch {
            TaskQueueManager.taskFlow.collect { tasks ->
                renderTasks(tasks)
            }
        }
    }

    private fun refreshTasks() {
        renderTasks(TaskQueueManager.getAllTasks())
    }

    private fun renderTasks(tasks: List<BatchTaskItem>) {
        fun isFinished(task: BatchTaskItem): Boolean = when (task.status) {
            TaskStatus.RUNNING, TaskStatus.PENDING -> false
            else -> true
        }
        val running = tasks.count { it.status == TaskStatus.RUNNING }
        val pending = tasks.count { it.status == TaskStatus.PENDING }
        val finished = tasks.count(::isFinished)
        binding.tvQueueSummary.text = getString(R.string.queue_summary, tasks.size, running, pending, finished)
        val percent = if (tasks.isEmpty()) 0 else (100L * finished / tasks.size).toInt()
        binding.queueProgress.progress = percent
        binding.tvQueueProgress.text = getString(R.string.queue_progress, finished, tasks.size)
        val filtered = when (binding.queueFilter.selectedTabPosition) {
            1 -> tasks.filter { it.status == TaskStatus.RUNNING }
            2 -> tasks.filter { it.status == TaskStatus.PENDING }
            3 -> tasks.filter(::isFinished)
            else -> tasks
        }
        adapter.submitList(filtered)
        binding.emptyView.isVisible = filtered.isEmpty()
    }

    override fun finish() {
        super.finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }
}
