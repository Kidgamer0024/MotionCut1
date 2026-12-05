package com.example.data

import android.content.Context
import android.net.Uri
import java.io.File
import java.security.MessageDigest
import java.util.Locale

/**
 * Verifies the Video Library admin unlock key via SHA-256 without storing plaintext credentials
 * in source code or SharedPreferences, and tracks downloaded video library clips on device.
 */
object VideoLibraryAdminManager {

    private const val ADMIN_KEY_SHA256_HEX =
        "c1a3c7b6fca3f85ac37a98ef8ecb79db50e6b0a59a4421f0b0fed5b3138cdfe5"

    private val EXPECTED_KEY_DIGEST: ByteArray by lazy {
        ByteArray(ADMIN_KEY_SHA256_HEX.length / 2) { index ->
            ADMIN_KEY_SHA256_HEX.substring(index * 2, index * 2 + 2).toInt(16).toByte()
        }
    }

    fun verifyAdminKey(candidate: String): Boolean {
        if (candidate.isEmpty()) return false
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(candidate.toByteArray(Charsets.UTF_8))
        return MessageDigest.isEqual(digest, EXPECTED_KEY_DIGEST)
    }
}

object VideoLibraryDownloadStore {
    private const val PREFS_NAME = "motioncut_video_library_downloads"
    private const val KEY_CLIP_IDS = "downloaded_clip_ids"
    private const val PREFIX_URI = "clip_uri_"
    private const val DIR_NAME = "video_library"

    fun getLibraryDirectory(context: Context): File {
        val dir = File(context.applicationContext.filesDir, DIR_NAME)
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    fun sanitizeClipId(clipId: String): String {
        val safe = clipId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(96)
        return safe.ifBlank { "clip_${System.currentTimeMillis()}" }
    }

    fun targetFileForClip(context: Context, clipId: String, mimeType: String = "video/mp4"): File {
        val safeId = sanitizeClipId(clipId)
        val ext = when (mimeType.lowercase(Locale.US)) {
            "video/webm" -> "webm"
            "video/quicktime" -> "mov"
            "video/x-matroska" -> "mkv"
            else -> "mp4"
        }
        return File(getLibraryDirectory(context), "${safeId}.$ext")
    }

    fun recordDownload(context: Context, clipId: String, localUriString: String) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val existingIds = prefs.getStringSet(KEY_CLIP_IDS, emptySet()).orEmpty().toMutableSet()
        existingIds.add(clipId)
        prefs.edit()
            .putStringSet(KEY_CLIP_IDS, existingIds)
            .putString("$PREFIX_URI$clipId", localUriString)
            .commit()
    }

    fun removeDownloadRecord(context: Context, clipId: String) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val existingUri = prefs.getString("$PREFIX_URI$clipId", null)
        if (existingUri != null && existingUri.startsWith("file://")) {
            runCatching {
                val path = Uri.parse(existingUri).path
                if (path != null) {
                    val file = File(path)
                    if (file.exists()) file.delete()
                }
            }
        }
        val existingIds = prefs.getStringSet(KEY_CLIP_IDS, emptySet()).orEmpty().toMutableSet()
        existingIds.remove(clipId)
        prefs.edit()
            .putStringSet(KEY_CLIP_IDS, existingIds)
            .remove("$PREFIX_URI$clipId")
            .commit()
    }

    fun getDownloadedUriMap(context: Context): Map<String, String> {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val ids = prefs.getStringSet(KEY_CLIP_IDS, emptySet()).orEmpty()
        val result = linkedMapOf<String, String>()
        for (id in ids) {
            val uriStr = prefs.getString("$PREFIX_URI$id", null) ?: continue
            if (uriStr.startsWith("file://")) {
                val path = Uri.parse(uriStr).path
                if (path != null && File(path).exists()) {
                    result[id] = uriStr
                }
            } else {
                result[id] = uriStr
            }
        }
        return result
    }

    fun getDownloadedFileIfExists(context: Context, clipId: String): File? {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val uriStr = prefs.getString("$PREFIX_URI$clipId", null) ?: return null
        if (!uriStr.startsWith("file://")) return null
        val path = Uri.parse(uriStr).path ?: return null
        return File(path).takeIf { it.exists() && it.isFile && it.length() > 0L }
    }
}
