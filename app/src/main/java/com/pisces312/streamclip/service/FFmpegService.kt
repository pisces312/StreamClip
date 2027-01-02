package com.pisces312.streamclip.service

import android.content.Context
import android.os.SystemClock
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.FFmpegKitConfig
import com.arthenica.ffmpegkit.FFmpegSession
import com.arthenica.ffmpegkit.FFprobeKit
import com.arthenica.ffmpegkit.ReturnCode
import com.arthenica.ffmpegkit.SessionState
import com.arthenica.ffmpegkit.StatisticsCallback
import com.pisces312.streamclip.BuildConfig
import com.pisces312.streamclip.model.CompressConfig
import com.pisces312.streamclip.util.LogCollector
import com.pisces312.streamclip.util.Mp4MetadataUtils
import com.pisces312.streamclip.model.MediaInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

object FFmpegService {

    /**
     * All FFmpeg sessions started via [executeCommand], keyed by sessionId.
     * Value = start timestamp, used to pick the most recent one on cancel.
     *
     * Replaces the old single `currentSessionId` field: with concurrent sessions
     * (e.g. batch queue + a tab the user started manually) a single field was
     * overwritten by the newest session, and a completing session cleared the
     * id of a still-running one — both made cancelCurrentSession() miss.
     *
     * cancelCurrentSession() cancels the MOST RECENTLY STARTED session: the
     * single-task cancel buttons are pressed for the task the user just started
     * in that tab. Known limitation (same as the old behavior): if a batch task
     * started after the user's manual task, the batch session is the most recent
     * one. Video compression cancels its own coroutine and session id.
     */
    private val activeSessions =
        java.util.concurrent.ConcurrentHashMap<Long, Long>()

    /** Read-only guard against restarting the UI during active processing. */
    fun hasActiveSessions(): Boolean = activeSessions.isNotEmpty()

    fun cancelCurrentSession() {
        val latest = activeSessions.entries.maxByOrNull { it.value }
        if (latest != null) {
            FFmpegKit.cancel(latest.key)
            activeSessions.remove(latest.key)
            LogCollector.i("FFmpegService", "Cancelled session ${latest.key}")
        }
    }

    data class Result(
        val success: Boolean,
        val outputPath: String? = null,
        val error: String? = null,
        val isCancelled: Boolean = false
    )

    data class Progress(
        val percent: Int = 0,
        val processedTimeMs: Long = 0,
        val totalTimeMs: Long = -1,
        val outputSizeBytes: Long = 0,
        val message: String = "",
        val estimatedRemainingMs: Long? = null
    )

    data class LogLine(
        val text: String,
        val isError: Boolean = false
    )

    suspend fun executeCompression(
        config: CompressConfig,
        inputPath: String,
        outputPath: String,
        source: MediaInfo?,
        retryOtherErrors: Boolean = false,
        onCommand: ((String) -> Unit)? = null,
        onProgress: ((Progress) -> Unit)? = null,
        onLog: ((LogLine) -> Unit)? = null
    ): Result {
        val outputFile = File(outputPath).absoluteFile
        val workingFile = try {
            File.createTempFile(".streamclip-", ".tmp", outputFile.parentFile)
        } catch (e: IOException) {
            return Result(success = false, error = e.message)
        }
        try {
            val result = runCompressionAttempts(config.canRetryWithNv12(source?.video), retryOtherErrors) { retryWithNv12 ->
                val command = config.toFFmpegCommand(inputPath, workingFile.path, source?.video, retryWithNv12)
                if (retryWithNv12) {
                    val message = "MediaCodec configure failed, retrying with -pix_fmt nv12"
                    LogCollector.i("FFmpegService", message)
                    onLog?.invoke(LogLine(message))
                }
                onCommand?.invoke(command)
                onProgress?.invoke(Progress())
                executeCommand(command, workingFile.path, source?.durationMs ?: -1L, onProgress, onLog)
            }
            if (!result.success) return result

            currentCoroutineContext().ensureActive()
            Files.move(workingFile.toPath(), outputFile.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            return result.copy(outputPath = outputPath)
        } catch (e: IOException) {
            return Result(success = false, error = e.message)
        } finally {
            workingFile.delete()
        }
    }

    internal suspend fun runCompressionAttempts(
        canRetryWithNv12: Boolean,
        retryOtherErrors: Boolean,
        execute: suspend (retryWithNv12: Boolean) -> Result
    ): Result {
        currentCoroutineContext().ensureActive()
        val result = execute(false)
        if (result.success || result.isCancelled) return result

        val retryWithNv12 = canRetryWithNv12 && result.error?.lineSequence()?.any { entry ->
            val line = entry.trimStart()
            (line.startsWith("[h264_mediacodec @") || line.startsWith("[hevc_mediacodec @")) &&
                line.contains("MediaCodec configure failed")
        } == true
        if (!retryWithNv12 && !retryOtherErrors) return result

        if (retryOtherErrors) delay(1000L)
        currentCoroutineContext().ensureActive()
        return execute(retryWithNv12)
    }

    /**
     * Probe all media info in a single ffprobe JSON call.
     * Returns MediaInfo with video/audio streams, format tags, duration, etc.
     */
    fun probeMediaInfo(path: String): MediaInfo? {
        return try {
            val session = FFprobeKit.execute(
                "-v quiet -print_format json -show_format -show_streams \"$path\""
            )
            if (!ReturnCode.isSuccess(session.getReturnCode())) {
                LogCollector.e("FFmpegService", "probeMediaInfo: ffprobe failed, rc=${session.getReturnCode()}")
                return null
            }

            val output = session.getOutput().trim()
            if (output.isEmpty()) {
                LogCollector.e("FFmpegService", "probeMediaInfo: empty output")
                return null
            }

            // Field mapping lives in MediaProbeParser so it can be unit-tested on the host JVM.
            MediaProbeParser.parse(path, output)?.also {
                LogCollector.i("FFmpegService", "probeMediaInfo: ${it.videoCodec} ${it.resolution} ${it.audioCodec} dur=${it.durationMs}ms")
            }
        } catch (e: Exception) {
            LogCollector.e("FFmpegService", "probeMediaInfo failed: ${e.message}")
            null
        }
    }

    /**
     * Execute FFmpeg command with ffmpeg-kit
     */
    suspend fun executeCommand(
        command: String,
        outputPath: String? = null,
        totalTimeMs: Long = -1,
        onProgress: ((Progress) -> Unit)? = null,
        onLog: ((LogLine) -> Unit)? = null
    ): Result = withContext(Dispatchers.IO) {
        val completion = CompletableDeferred<Result>()
        LogCollector.i("FFmpegService", "Executing: $command")
        val startTime = System.currentTimeMillis()
        val startedAtMs = SystemClock.elapsedRealtime()
        val statisticsCallback = onProgress?.let { reportProgress ->
            StatisticsCallback { statistics ->
                val time = statistics.time.toLong()
                if (time > 0) {
                    val percent = if (totalTimeMs > 0) {
                        ((time.toDouble() / totalTimeMs) * 100).toInt().coerceIn(0, 100)
                    } else {
                        -1
                    }
                    reportProgress(
                        Progress(
                            percent = percent,
                            processedTimeMs = time,
                            totalTimeMs = totalTimeMs,
                            outputSizeBytes = outputPath?.let { File(it).length() } ?: 0L,
                            message = "Processing: ${time}ms",
                            estimatedRemainingMs = if (time < totalTimeMs) {
                                val elapsedMs = SystemClock.elapsedRealtime() - startedAtMs
                                (elapsedMs * ((totalTimeMs - time).toDouble() / time)).toLong()
                            } else null
                        )
                    )
                }
            }
        }
        val session = FFmpegSession.create(
            FFmpegKitConfig.parseArguments(command),
            { finished ->
                activeSessions.remove(finished.getSessionId())
                val returnCode = finished.getReturnCode()
                val success = ReturnCode.isSuccess(returnCode)
                val error = if (success) null else finished.getOutput().ifEmpty { "Unknown error" }

                LogCollector.i("FFmpegService", "Completed: success=$success, code=$returnCode, error=$error")
                completion.complete(Result(success, outputPath, error, ReturnCode.isCancel(returnCode)))
            },
            if (onLog != null || onProgress != null) {
                { log ->
                    LogCollector.i("FFmpegService", log.message)
                    onLog?.invoke(LogLine(log.message))
                }
            } else null,
            statisticsCallback
        )

        val sessionId = session.getSessionId()
        activeSessions[sessionId] = startTime
        try {
            FFmpegKitConfig.asyncFFmpegExecute(session)
            completion.await()
        } catch (e: CancellationException) {
            // The native session may still be queued when its job is cancelled. Wait for its
            // completion callback before callers clean up the output, and cancel once it starts.
            withContext(NonCancellable) {
                while (!completion.isCompleted) {
                    if (BuildConfig.FFMPEG_KIT_LOCAL_91 || session.getState() == SessionState.RUNNING) {
                        FFmpegKit.cancel(sessionId)
                    }
                    withTimeoutOrNull(50L) { completion.await() }
                }
            }
            throw e
        } finally {
            activeSessions.remove(sessionId)
        }
    }

    /**
     * Session-tracked synchronous execution for callers that need the raw
     * [FFmpegSession] (log output, astats parsing) instead of a [Result].
     *
     * Uses executeAsync + a latch rather than FFmpegKit.execute() so the session
     * id is known up-front: the session is registered in activeSessions while
     * running, making cancelCurrentSession() work for these paths too.
     * Previously MetadataService / AudioEncoder / FFmpegWaveformLoader called
     * FFmpegKit.execute() directly — invisible to session tracking, and
     * AudioEncoder's own cancel() was dead code because it only captured the
     * session AFTER the blocking execute() returned.
     *
     * [onSessionStarted] fires while the session is running, so callers with
     * their own cancel path (AudioEncoder) can capture the live session.
     *
     * Blocking: call from a background thread only.
     */
    fun executeTrackedSync(
        command: String,
        onSessionStarted: ((FFmpegSession) -> Unit)? = null
    ): FFmpegSession {
        val latch = java.util.concurrent.CountDownLatch(1)
        var completed: FFmpegSession? = null
        val session = FFmpegKit.executeAsync(command, { s ->
            completed = s
            latch.countDown()
        })
        activeSessions[session.getSessionId()] = System.currentTimeMillis()
        onSessionStarted?.invoke(session)
        try {
            latch.await()
        } finally {
            activeSessions.remove(session.getSessionId())
        }
        return completed ?: session
    }

    /**
     * Trim video without re-encoding (-c copy)
     */
    suspend fun trimVideo(
        context: Context,
        inputPath: String,
        outputPath: String,
        startSec: Double,
        durationSec: Double,
        onProgress: ((Progress) -> Unit)? = null
    ): Result {
        File(outputPath).parentFile?.mkdirs()

        val command = buildString {
            append("-y ")
            append("-i ")
            append("\"$inputPath\" ")
            append("-map_metadata 0 ")
            // Output-side seeking at zero can skip the first GOP when its DTS is negative.
            if (startSec > 0) append("-ss $startSec ")
            append("-t $durationSec ")
            append("-c copy ")
            if (startSec > 0) append("-avoid_negative_ts make_zero ")
            append("-fflags +genpts ")
            append("-f mov ")
            append("\"$outputPath\"")
        }

        LogCollector.i("FFmpegService", "Command: $command")
        val result = executeCommand(command, outputPath, (durationSec * 1000).toLong(), onProgress)
        if (result.success) {
            withContext(Dispatchers.IO) { preserveVideoTags(inputPath, outputPath) }
        }
        return result
    }

    /**
     * Merge videos using concat demuxer (lossless, no re-encode).
     * Preserves metadata (GPS etc.) from the first video.
     */
    suspend fun mergeVideos(
        context: Context,
        inputPaths: List<String>,
        outputPath: String,
        onProgress: ((Progress) -> Unit)? = null
    ): Result = withContext(Dispatchers.IO) {
        if (inputPaths.size < 2) {
            return@withContext Result(false, error = "MERGE_NEED_2")
        }

        val sourcePath = inputPaths.first()
        val concatFile = File.createTempFile("concat_list", ".txt", context.cacheDir)
        val result = try {
            concatFile.writeText(inputPaths.joinToString("\n") { "file '${it.replace("'", "'\\''")}'" })
            // The second input supplies format metadata only. Keep stream selection on the concat input.
            val command = "-y -f concat -safe 0 -i \"${concatFile.absolutePath}\" " +
                "-vn -an -sn -dn -i \"$sourcePath\" -map_metadata 1 -c copy " +
                "-fflags +genpts -avoid_negative_ts make_zero -f mov \"$outputPath\""
            executeCommand(command, outputPath, onProgress = onProgress)
        } finally {
            concatFile.delete()
        }
        if (result.success) preserveVideoTags(sourcePath, outputPath)
        result
    }

    private fun preserveVideoTags(inputPath: String, outputPath: String) {
        if (!Mp4MetadataUtils.copyColorTag(inputPath, outputPath)) {
            LogCollector.w("FFmpegService", "Could not preserve source colr: $outputPath")
        }
        if (!Mp4MetadataUtils.copyCameraMetadata(inputPath, outputPath)) {
            LogCollector.w("FFmpegService", "Could not preserve source mdta: $outputPath")
        }
    }

    /**
     * Extract audio from video (lossless, -c:a copy)
     */
    suspend fun extractAudio(
        context: Context,
        inputPath: String,
        outputPath: String,
        onProgress: ((Progress) -> Unit)? = null
    ): Result {
        File(outputPath).parentFile?.mkdirs()

        val command = "-y -i \"$inputPath\" -vn -c:a copy \"$outputPath\""
        LogCollector.i("FFmpegService", "Command: $command")
        return executeCommand(command, outputPath, onProgress = onProgress)
    }

    /**
     * Compress audio (re-encode to lower bitrate)
     */
    suspend fun compressAudio(
        context: Context,
        inputPath: String,
        outputPath: String,
        audioBitrate: Int,
        onProgress: ((Progress) -> Unit)? = null
    ): Result {
        File(outputPath).parentFile?.mkdirs()

        val command = buildString {
            append("-y -i \"$inputPath\"")
            append(" -map_metadata 0")
            append(" -c:a aac -b:a ${audioBitrate}k")
            append(" -vn")
            append(" \"$outputPath\"")
        }

        LogCollector.i("FFmpegService", "Command: $command")
        val totalTimeMs = probeMediaInfo(inputPath)?.durationMs ?: -1L
        return executeCommand(command, outputPath, totalTimeMs, onProgress = onProgress)
    }
}
