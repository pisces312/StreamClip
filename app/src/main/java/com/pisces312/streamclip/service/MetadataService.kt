package com.pisces312.streamclip.service

import com.arthenica.ffmpegkit.ReturnCode
import com.pisces312.streamclip.model.MediaInfo
import com.pisces312.streamclip.model.VideoMetadata
import com.pisces312.streamclip.util.LogCollector
import com.pisces312.streamclip.util.Mp4MetadataUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object MetadataService {

    /**
     * Read media info (metadata fields + embedded-cover state) via probeMediaInfo.
     */
    suspend fun readMediaInfo(path: String): Result<MediaInfo> = withContext(Dispatchers.IO) {
        try {
            val info = FFmpegService.probeMediaInfo(path)
                ?: return@withContext Result.failure("FFprobe failed")

            LogCollector.d("MetadataService", "Read metadata: title=${info.formatTags.optString("title", "")}, cover=${if (info.hasEmbeddedCover) info.coverCodec else "none"}")

            Result.success(info)
        } catch (e: Exception) {
            LogCollector.e("MetadataService", "Read metadata failed: ${e.message}")
            Result.failure(e.message ?: "Unknown error")
        }
    }

    /**
     * Save metadata to a new video file using FFmpeg.
     * Uses -c copy for lossless modification.
     */
    suspend fun saveMetadata(
        inputPath: String,
        outputPath: String,
        metadata: VideoMetadata,
        original: VideoMetadata
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val changedArgs = metadata.buildMetadataArgs(original)
            if (changedArgs.isEmpty()) {
                return@withContext Result.failure("No changes to save")
            }

            val command = buildString {
                append("-i \"$inputPath\"")
                append(" -map_metadata 0")
                changedArgs.forEach { append(" $it") }
                append(" -c copy \"$outputPath\"")
            }

            val result = remux(command, inputPath, outputPath)
            if (result != null) return@withContext result

            LogCollector.d("MetadataService", "Metadata saved to $outputPath")
            Result.success(Unit)
        } catch (e: Exception) {
            LogCollector.e("MetadataService", "Save metadata failed: ${e.message}")
            Result.failure(e.message ?: "Unknown error")
        }
    }

    /**
     * Remove the embedded cover (`disposition.attached_pic` stream, i.e. the `covr` atom in
     * `moov/udta/meta/ilst`) by re-muxing without that stream.
     *
     * The cover image some apps (CapCut, tag editors, ...) bake into the file is what
     * cover-honouring file managers and players show instead of a generated frame; excluding
     * the stream makes them fall back to the first-frame thumbnail. Everything else is
     * stream-copied.
     */
    suspend fun removeCover(inputPath: String, outputPath: String, coverStreamIndex: Int): Result<Unit> =
        withContext(Dispatchers.IO) {
            try {
                if (coverStreamIndex < 0) {
                    return@withContext Result.failure("No embedded cover")
                }
                if (outputPath == inputPath) {
                    return@withContext Result.failure("Output path equals input path")
                }

                // -map 0 selects everything, the negative map then drops only the cover stream.
                val command = "-i \"$inputPath\" -map 0 -map -0:$coverStreamIndex -map_metadata 0 -c copy \"$outputPath\""

                val result = remux(command, inputPath, outputPath)
                if (result != null) return@withContext result

                LogCollector.d("MetadataService", "Cover removed, saved to $outputPath")
                Result.success(Unit)
            } catch (e: Exception) {
                LogCollector.e("MetadataService", "Remove cover failed: ${e.message}")
                Result.failure(e.message ?: "Unknown error")
            }
        }

    /**
     * Runs a `-c copy` re-mux and restores what ffmpeg's mov muxer drops on that path:
     * vendor mdta keys (camera/lens data, AGENTS.md trap 8 — `-map_metadata 0` puts them in
     * the format dictionary, but `mov_write_udta_tag()` silently ignores them).
     *
     * @return a failure Result when the command or the mdta transplant failed, null on success.
     */
    private suspend fun remux(command: String, inputPath: String, outputPath: String): Result<Unit>? {
        LogCollector.d("MetadataService", "Executing: $command")

        val session = FFmpegService.executeTrackedSync(command)

        if (!ReturnCode.isSuccess(session.getReturnCode())) {
            return Result.failure("FFmpeg failed: ${session.getAllLogsAsString()}")
        }

        if (!Mp4MetadataUtils.copyCameraMetadata(inputPath, outputPath)) {
            return Result.failure("mdta metadata restore failed")
        }
        return null
    }

    /**
     * Generate output path for metadata-edited file.
     * Appends [suffix] before the extension.
     */
    fun generateOutputPath(inputPath: String, suffix: String = "_meta"): String {
        val lastDot = inputPath.lastIndexOf('.')
        return if (lastDot > 0) {
            "${inputPath.substring(0, lastDot)}$suffix${inputPath.substring(lastDot)}"
        } else {
            "${inputPath}$suffix"
        }
    }

    data class Result<T>(
        val success: Boolean,
        val data: T? = null,
        val error: String? = null
    ) {
        companion object {
            fun <T> success(data: T): Result<T> = Result(true, data)
            fun <T> failure(error: String): Result<T> = Result(false, null, error)
        }
    }
}
