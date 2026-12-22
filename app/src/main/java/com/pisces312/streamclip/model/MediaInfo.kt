package com.pisces312.streamclip.model

import org.json.JSONObject

data class MediaInfo(
    val path: String,
    val durationMs: Long = -1,          // -1 if unknown
    val formatName: String = "",
    val formatTags: JSONObject = JSONObject(),

    // First video stream (null if no video)
    val video: VideoStreamInfo? = null,

    // First audio stream (null if no audio)
    val audio: AudioStreamInfo? = null,

    /**
     * "Type-2" metadata: the mdta `keys`/`ilst` table in `moov/meta`, where vendors keep camera
     * and lens data (`com.honor.lens.model`, `com.apple.quicktime.model`, ...). Parsed from the
     * container instead of ffprobe's format tags so every key is listed.
     */
    val mdtaTags: Map<String, String> = emptyMap(),

    /**
     * Absolute input stream index of the embedded cover (`disposition.attached_pic == 1`, the
     * stream mov/mkv demuxers synthesise from the `covr` atom / attached picture). -1 = none.
     *
     * This is the thumbnail image apps like CapCut bake into the file; file managers that honour
     * it show the cover instead of a generated frame. Removal works by excluding this stream
     * on a `-c copy` remux.
     */
    val coverStreamIndex: Int = -1,

    /** Codec of the cover stream ("mjpeg", "png", ...); empty when there is no cover. */
    val coverCodec: String = ""
) {
    val hasEmbeddedCover: Boolean get() = coverStreamIndex >= 0
    /** Duration in seconds, -1.0 if unknown */
    val durationSec: Double get() = if (durationMs >= 0) durationMs / 1000.0 else -1.0

    // Convenience accessors for common video fields (return defaults if no video)
    val width: Int get() = video?.width ?: 0
    val height: Int get() = video?.height ?: 0
    val videoCodec: String get() = video?.codec ?: ""
    val audioCodec: String get() = audio?.codec ?: ""
    val frameRate: String get() = video?.frameRate ?: ""
    val pixelFormat: String get() = video?.pixelFormat ?: ""
    val rotation: Int get() = video?.rotation ?: 0
    val videoBitrate: Long get() = video?.bitRate ?: 0
    val audioSampleRate: Int get() = audio?.sampleRate ?: 0
    val audioBitrate: Long get() = audio?.bitRate ?: 0

    // Convenience accessors for tags
    val creationTime: String get() = formatTags.optString("creation_time", "")
    val location: String get() = formatTags.optString("location", "")
        .ifEmpty { formatTags.optString("location-eng", "") }

    // Orientation & aspect ratio (considering rotation)
    // rotation comes from ffprobe side_data and can be negative
    // (e.g. -90 for Android portrait videos); normalize before comparing.
    val normalizedRotation: Int get() = ((rotation % 360) + 360) % 360
    val displayWidth: Int get() = if (normalizedRotation == 90 || normalizedRotation == 270) height else width
    val displayHeight: Int get() = if (normalizedRotation == 90 || normalizedRotation == 270) width else height
    val isLandscape: Boolean get() = displayWidth >= displayHeight
    val isPortrait: Boolean get() = displayHeight > displayWidth
    val pixelCount: Int get() = displayWidth * displayHeight
    val aspectRatio: String get() = simplifyRatio(displayWidth, displayHeight)

    private fun simplifyRatio(w: Int, h: Int): String {
        if (w <= 0 || h <= 0) return "N/A"
        val gcd = gcd(w, h)
        val rw = w / gcd
        val rh = h / gcd
        // Common ratios
        return when {
            rw == 16 && rh == 9 -> "16:9"
            rw == 9 && rh == 16 -> "9:16"
            rw == 4 && rh == 3 -> "4:3"
            rw == 3 && rh == 4 -> "3:4"
            rw == 1 && rh == 1 -> "1:1"
            rw == 21 && rh == 9 -> "21:9"
            rw == 9 && rh == 21 -> "9:21"
            else -> "${rw}:${rh}"
        }
    }

    private fun gcd(a: Int, b: Int): Int {
        var x = a
        var y = b
        while (y != 0) {
            val t = y
            y = x % y
            x = t
        }
        return x
    }

    // Formatted helpers
    val resolution: String get() = if (width > 0 && height > 0) "${width}x${height}" else "N/A"
    val videoBitrateKbps: String get() = if (videoBitrate > 0) "${videoBitrate / 1000}kbps" else "N/A"
    val audioSampleRateStr: String get() = if (audioSampleRate > 0) "${audioSampleRate}Hz" else "N/A"
    val audioBitrateKbps: String get() = if (audioBitrate > 0) "${audioBitrate / 1000}kbps" else "N/A"

    // File creation time: prefer tag, fallback to filesystem
    val fileCreationTime: String by lazy {
        val ct = creationTime
        if (ct.isNotEmpty()) ct else ""
    }

    // Color info
    val colorSpace: String get() = video?.colorSpace ?: ""
    val colorPrimaries: String get() = video?.colorPrimaries ?: ""
    val colorTransfer: String get() = video?.colorTransfer ?: ""

    // HDR detection
    val is10bit: Boolean get() = video?.pixelFormat?.contains("10") == true
    val isHdr: Boolean get() = video?.colorTransfer == "arib-std-b67" || video?.colorTransfer == "smpte2084"
    val hdrTag: String get() = when {
        is10bit && isHdr -> " [10-bit HDR]"
        is10bit -> " [10-bit]"
        isHdr -> " [HDR]"
        else -> ""
    }

    // Compatibility check for merging
    fun isCompatibleWith(other: MediaInfo): Boolean {
        return width == other.width &&
                height == other.height &&
                videoCodec == other.videoCodec &&
                audioCodec == other.audioCodec &&
                frameRate == other.frameRate &&
                pixelFormat == other.pixelFormat &&
                normalizedRotation == other.normalizedRotation
    }

    fun getIncompatibleFields(other: MediaInfo): List<Pair<String, String>> {
        val fields = mutableListOf<Pair<String, String>>()
        if (width != other.width || height != other.height) fields.add("resolution" to "${width}x${height} ≠ ${other.width}x${other.height}")
        if (videoCodec != other.videoCodec) fields.add("videoCodec" to "$videoCodec ≠ ${other.videoCodec}")
        if (audioCodec != other.audioCodec) fields.add("audioCodec" to "$audioCodec ≠ ${other.audioCodec}")
        if (frameRate != other.frameRate) fields.add("frameRate" to "$frameRate ≠ ${other.frameRate}")
        if (pixelFormat != other.pixelFormat) fields.add("pixelFormat" to "$pixelFormat ≠ ${other.pixelFormat}")
        if (normalizedRotation != other.normalizedRotation) fields.add("rotation" to "$rotation° ≠ ${other.rotation}°")
        return fields
    }

    // Audio extension mapping
    val audioExtension: String get() = codecToExtension(audio?.codec ?: "")

    private fun codecToExtension(codec: String): String = when (codec.lowercase()) {
        "aac" -> "aac"
        "mp3float", "mp3" -> "mp3"
        "flac" -> "flac"
        "pcm_s16le", "pcm_s24le", "pcm_s32le", "pcm_f32le" -> "wav"
        "opus" -> "opus"
        "vorbis" -> "ogg"
        "ac3" -> "ac3"
        "eac3" -> "eac3"
        "dts" -> "dts"
        "truehd" -> "thd"
        "alac" -> "m4a"
        "wmav2", "wmapro" -> "wma"
        else -> "audio"
    }

    /** Build VideoMetadata from format tags for metadata editing */
    fun toVideoMetadata(): VideoMetadata = VideoMetadata.fromTags(formatTags)
}

data class VideoStreamInfo(
    val width: Int,
    val height: Int,
    val codec: String,
    val frameRate: String,
    val pixelFormat: String,
    val bitRate: Long = 0,
    val rotation: Int = 0,
    val colorPrimaries: String = "",
    val colorTransfer: String = "",
    val colorSpace: String = "",
    val streamIndex: Int = -1
)

data class AudioStreamInfo(
    val codec: String,
    val sampleRate: Int = 0,
    val bitRate: Long = 0,
    val channelLayout: String = ""
)
