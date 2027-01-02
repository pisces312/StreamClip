package com.pisces312.streamclip.util

import android.content.Context
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** Only registered by completed processing paths. No device/media scan is performed. */
object ProcessingHistoryStore {
    enum class MediaKind { VIDEO, AUDIO }
    data class Entry(
        val id: String,
        val locator: String,
        val contentUri: Boolean,
        val name: String,
        val kind: MediaKind,
        val operation: String,
        val completedAt: Long,
        val bytes: Long
    ) {
        fun accessibleUri(context: Context): Uri? = runCatching {
            if (contentUri) {
                val uri = Uri.parse(locator)
                context.contentResolver.openFileDescriptor(uri, "r")?.use { uri }
            } else {
                val file = File(locator)
                if (!file.isFile || !file.canRead() || file.length() <= 0) null
                else FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            }
        }.getOrNull()
    }

    private const val PREFS = "processing_history"
    private const val KEY = "entries"

    @Synchronized
    fun entries(context: Context): List<Entry> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                runCatching {
                    val obj = array.getJSONObject(index)
                    Entry(obj.getString("id"), obj.getString("locator"), obj.getBoolean("contentUri"),
                        obj.getString("name"), MediaKind.valueOf(obj.getString("kind")),
                        obj.getString("operation"), obj.getLong("completedAt"), obj.optLong("bytes", -1L))
                }.getOrNull()
            }.sortedByDescending { it.completedAt }
        }.getOrDefault(emptyList())
    }

    private fun save(context: Context, records: List<Entry>) {
        val json = JSONArray()
        records.forEach { e ->
            json.put(JSONObject().put("id", e.id).put("locator", e.locator).put("contentUri", e.contentUri)
                .put("name", e.name).put("kind", e.kind.name).put("operation", e.operation)
                .put("completedAt", e.completedAt).put("bytes", e.bytes))
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, json.toString()).apply()
    }

    @Synchronized
    private fun add(context: Context, locator: String, isUri: Boolean, name: String, kind: MediaKind,
                    operation: String, size: Long) {
        // If a file was overwritten, the older bytes cannot be recovered; keep the current output record.
        val entry = Entry(UUID.randomUUID().toString(), locator, isUri, name, kind, operation,
            System.currentTimeMillis(), size)
        save(context, listOf(entry) + entries(context).filterNot { it.locator == locator && it.contentUri == isUri })
    }

    @Synchronized
    fun remove(context: Context, ids: Set<String>) {
        save(context, entries(context).filterNot { it.id in ids })
    }

    fun kindFor(name: String): MediaKind? {
        val ext = name.substringAfterLast('.', "").lowercase(java.util.Locale.ROOT)
        return when (ext) {
            "m4a","aac","mp3","wav","flac","opus","ogg","oga","ac3","eac3","dts","thd","wma","aiff","alac","amr","mka","audio" -> MediaKind.AUDIO
            "mp4","mkv","mov","webm","avi","3gp","3g2","m4v","ts","mts","m2ts","wmv","flv","mpg","mpeg","vob" -> MediaKind.VIDEO
            else -> when {
                MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)?.startsWith("video/") == true -> MediaKind.VIDEO
                MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)?.startsWith("audio/") == true -> MediaKind.AUDIO
                else -> null
            }
        }
    }

    fun recordFile(context: Context, file: File, operation: String, kindHint: MediaKind? = null) {
        // History is optional: an I/O failure must not change the successful processing result.
        runCatching {
            if (!file.isFile || file.length() <= 0) return
            val kind = kindHint ?: kindFor(file.name) ?: return
            add(context.applicationContext, file.canonicalPath, false, file.name, kind, operation, file.length())
        }
    }

    fun recordUri(context: Context, uri: Uri, name: String, operation: String, size: Long, kind: MediaKind) {
        if (uri.scheme != "content" || size <= 0L) return
        runCatching { add(context.applicationContext, uri.toString(), true, name, kind, operation, size) }
    }
}
