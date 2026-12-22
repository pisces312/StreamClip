package com.pisces312.streamclip.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import androidx.core.content.ContextCompat
import com.pisces312.streamclip.R
import com.pisces312.streamclip.model.BatchTaskItem
import com.pisces312.streamclip.model.TaskResult
import com.pisces312.streamclip.model.TaskStatus
import com.pisces312.streamclip.model.TaskType
import com.pisces312.streamclip.util.LogCollector
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

class BatchTaskService : Service() {

    companion object {
        const val ACTION_START = "com.pisces312.streamclip.action.START_BATCH"
        const val ACTION_STOP = "com.pisces312.streamclip.action.STOP_BATCH"
        const val ACTION_CANCEL_TASK = "com.pisces312.streamclip.action.CANCEL_TASK"
        const val EXTRA_TASKS = "tasks"

        const val NOTIFICATION_ID = 1001

        @Volatile
        var isRunning = false
            private set

        fun stop(context: Context) {
            val intent = Intent(context, BatchTaskService::class.java).apply {
                action = ACTION_STOP
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun start(context: Context, tasks: List<BatchTaskItem>) {
            val intent = Intent(context, BatchTaskService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_TASKS, ArrayList(tasks))
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun cancelTask(context: Context, taskId: String) {
            val intent = Intent(context, BatchTaskService::class.java).apply {
                action = ACTION_CANCEL_TASK
                putExtra("task_id", taskId)
            }
            // Control command, not new work: use startService so the service is NOT
            // required to call startForeground() within 5s (handleCancelTask never does,
            // which would crash with ForegroundServiceDidNotStartInTimeException if the
            // service had been started via startForegroundService while already dead).
            // The caller (BatchTaskActivity) runs in the foreground, so startService is allowed.
            context.startService(intent)
        }
    }

    private var serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var notificationManager: BatchNotificationManager
    @Volatile
    private var isQueueProcessing = false

    // Store running task jobs for individual cancellation
    private val runningTaskJobs = ConcurrentHashMap<String, Job>()

    override fun onCreate() {
        super.onCreate()
        notificationManager = BatchNotificationManager(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> handleStart(intent)
            ACTION_STOP -> handleStop()
            ACTION_CANCEL_TASK -> handleCancelTask(intent)
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun handleStart(intent: Intent) {
        @Suppress("DEPRECATION")
        val tasks = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            intent.getSerializableExtra(EXTRA_TASKS, ArrayList::class.java) as? ArrayList<BatchTaskItem>
        } else {
            intent.getSerializableExtra(EXTRA_TASKS) as? ArrayList<BatchTaskItem>
        }

        if (tasks.isNullOrEmpty()) {
            stopSelf()
            return
        }

        isRunning = true
        // Recreate scope if it was cancelled by a previous stop
        if (!serviceScope.isActive) {
            serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        }
        TaskQueueManager.enqueueAll(tasks)

        val notification = notificationManager.createForegroundNotification(
            title = getString(R.string.batch_processing),
            content = getString(R.string.batch_queue_size, tasks.size)
        )
        startForeground(NOTIFICATION_ID, notification)

        serviceScope.launch {
            processQueue()
        }
    }

    private suspend fun processQueue() {
        if (isQueueProcessing) return
        isQueueProcessing = true
        try {
            while (isRunning && TaskQueueManager.hasPending()) {
                val task = TaskQueueManager.next() ?: break

                notificationManager.updateProgress(
                    currentTask = task,
                    completedCount = TaskQueueManager.completedCount,
                    totalCount = TaskQueueManager.totalCount
                )

                // Launch task in a separate coroutine for cancellation support
                val taskJob = serviceScope.launch(start = CoroutineStart.LAZY) {
                    val result = executeTaskWithRetry(task)

                    when {
                        result.success -> TaskQueueManager.markCompleted(task.id)
                        result.isCancelled -> TaskQueueManager.markCancelled(task.id)
                        else -> TaskQueueManager.markFailed(task.id, result.error)
                    }
                }

                // Store the job for individual cancellation
                runningTaskJobs[task.id] = taskJob
                if (TaskQueueManager.taskFlow.value.any { it.id == task.id && it.status == TaskStatus.CANCELLED }) {
                    taskJob.cancel()
                } else {
                    taskJob.start()
                }

                // Wait for task to complete
                taskJob.join()

                // Remove from running jobs
                runningTaskJobs.remove(task.id)
            }

            val summary = TaskQueueManager.getSummary()
            notificationManager.showCompleteNotification(summary)
            stopForeground(STOP_FOREGROUND_REMOVE)
            isRunning = false
        } finally {
            isQueueProcessing = false
            stopSelf()
        }
    }

    private suspend fun executeTaskWithRetry(task: BatchTaskItem): TaskResult {
        val result = executeTask(task)
        if (task.config.taskType == TaskType.COMPRESS || result.success || result.isCancelled) return result
        delay(1000L)
        return executeTask(task)
    }

    private suspend fun executeTask(task: BatchTaskItem): TaskResult {
        val isCompression = task.config.taskType == TaskType.COMPRESS
        return try {
            val info = FFmpegService.probeMediaInfo(task.inputPath)
            val sourceFileTimes = com.pisces312.streamclip.util.FileUtils.readFileTimes(task.inputPath)
            val onProgress: (FFmpegService.Progress) -> Unit = { progress ->
                TaskQueueManager.updateProgress(task.id, progress.percent)
                notificationManager.updateProgress(
                    currentTask = task.copy(progress = progress.percent),
                    completedCount = TaskQueueManager.completedCount,
                    totalCount = TaskQueueManager.totalCount
                )
            }

            val result = if (isCompression) {
                FFmpegService.executeCompression(
                    config = task.config.compressConfig,
                    inputPath = task.inputPath,
                    outputPath = task.outputPath,
                    source = info,
                    retryOtherErrors = true,
                    onProgress = onProgress
                )
            } else {
                val command = if (task.config.taskType == TaskType.EXTRACT_AUDIO) {
                    buildExtractCommand(task)
                } else {
                    task.config.customCommand
                        ?: return TaskResult(success = false, error = "Custom command is null", isCancelled = false)
                }
                FFmpegService.executeCommand(command, task.outputPath, info?.durationMs ?: -1L, onProgress)
            }

            if (result.success) {
                // Apply rotation by modifying MP4 tkhd display matrix (ffmpeg 6.0 can't do this via CLI)
                // rotation >= 0: explicit user choice — overwrite tkhd.
                // rotation == -1 ("保持不变"): FFmpeg 8.1 drops the display matrix on transcode
                // (only -c copy propagates it), so copy the source rotation explicitly.
                // Only COMPRESS produces a video output; running tkhd surgery on
                // EXTRACT_AUDIO (.m4a) or arbitrary CUSTOM_COMMAND outputs is dead logic.
                if (task.type == TaskType.COMPRESS) {
                    if (task.config.compressConfig.rotation >= 0) {
                        com.pisces312.streamclip.util.Mp4RotationUtils.setRotation(
                            task.outputPath, task.config.compressConfig.rotation
                        )
                    } else {
                        com.pisces312.streamclip.util.Mp4RotationUtils.copyRotation(
                            task.inputPath, task.outputPath
                        )
                    }
                    // Vendor camera/lens keys (mdta) cannot be expressed by the mov muxer's
                    // fixed 4cc whitelist — transplant the source `meta` box afterwards.
                    // The `colr` box is likewise rewritten from the bitstream, so copy it too.
                    if (task.config.compressConfig.copyMetadata) {
                        com.pisces312.streamclip.util.Mp4MetadataUtils.copyColorTag(
                            task.inputPath, task.outputPath
                        )
                        com.pisces312.streamclip.util.Mp4MetadataUtils.copyCameraMetadata(
                            task.inputPath, task.outputPath
                        )
                    }
                }
                com.pisces312.streamclip.util.FileUtils.scanFile(
                    this,
                    java.io.File(task.outputPath)
                )
                val shootingDate = info?.creationTime.orEmpty()
                if (shootingDate.isNotEmpty()) {
                    com.pisces312.streamclip.util.FileUtils.applyShootingDate(task.outputPath, shootingDate)
                } else {
                    sourceFileTimes?.let { (creation, modified) ->
                        com.pisces312.streamclip.util.FileUtils.applyFileTimes(task.outputPath, creation, modified)
                    }
                }
            } else if (!isCompression) {
                cleanupOnFailure(task.outputPath)
            }
            TaskResult(
                success = result.success,
                error = result.error,
                isCancelled = result.isCancelled
            )
        } catch (e: CancellationException) {
            if (!isCompression) cleanupOnFailure(task.outputPath)
            TaskResult(success = false, error = null, isCancelled = true)
        } catch (e: Exception) {
            if (!isCompression) cleanupOnFailure(task.outputPath)
            TaskResult(success = false, error = e.message, isCancelled = false)
        }
    }

    private fun buildExtractCommand(task: BatchTaskItem): String {
        return "-i \"${task.inputPath}\" -vn -c:a copy \"${task.outputPath}\""
    }

    private fun cleanupOnFailure(outputPath: String) {
        try {
            java.io.File(outputPath).delete()
        } catch (e: Exception) {
            LogCollector.w("BatchTaskService", "Failed to cleanup: $outputPath")
        }
    }

    private fun handleStop() {
        serviceScope.cancel()
        isRunning = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun handleCancelTask(intent: Intent) {
        val taskId = intent.getStringExtra("task_id") ?: return
        TaskQueueManager.markCancelled(taskId)

        // Cancel the running coroutine and its own FFmpeg session.
        runningTaskJobs[taskId]?.cancel()
        runningTaskJobs.remove(taskId)

        // If this intent (re)started the service just to deliver the cancel,
        // there is nothing left to do — shut down instead of idling.
        if (!isRunning && !TaskQueueManager.hasPending()) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
        isRunning = false
    }
}
