package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties

enum class VideoLibraryCategory(val label: String) {
    ALL("All"),
    CINEMATIC("Cinematic"),
    VFX("VFX & Overlays"),
    TRANSITIONS("Transitions"),
    BACKGROUNDS("Backgrounds"),
    NATURE("Nature"),
    ACTION("Action"),
    OTHER("Other");

    companion object {
        val editableCategories: List<VideoLibraryCategory>
            get() = entries.filter { it != ALL }

        fun normalize(raw: String): String {
            val trimmed = raw.trim().take(40)
            return if (trimmed.isEmpty()) OTHER.label else trimmed
        }
    }
}

@Keep
@IgnoreExtraProperties
data class VideoLibraryClip(
    @DocumentId val id: String = "",
    val title: String = "",
    val description: String = "",
    val category: String = VideoLibraryCategory.OTHER.label,
    val videoUrl: String? = null,
    val sourceKind: String = SOURCE_KIND_URL,
    val chunkCount: Long = 0L,
    val fileSizeBytes: Long = 0L,
    val durationMs: Long = 0L,
    val mimeType: String = "video/mp4",
    val uploadedByUid: String = "",
    val visibility: String = VISIBILITY_PUBLIC,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    fun toCreateMap(ownerUid: String): Map<String, Any> {
        val safeTitle = title.trim().ifBlank { "Untitled Clip" }.take(120)
        val safeDescription = description.trim().take(500)
        val safeCategory = VideoLibraryCategory.normalize(category)
        val safeSourceKind = if (sourceKind == SOURCE_KIND_FIRESTORE_CHUNKS) {
            SOURCE_KIND_FIRESTORE_CHUNKS
        } else {
            SOURCE_KIND_URL
        }
        val cleanUrl = videoUrl?.trim()?.takeIf { it.isNotBlank() }?.take(1000)

        val raw = mutableMapOf<String, Any?>(
            "title" to safeTitle,
            "description" to safeDescription,
            "category" to safeCategory,
            "videoUrl" to if (safeSourceKind == SOURCE_KIND_URL) cleanUrl else cleanUrl,
            "sourceKind" to safeSourceKind,
            "chunkCount" to chunkCount.coerceIn(0L, MAX_CHUNK_COUNT),
            "fileSizeBytes" to fileSizeBytes.coerceIn(0L, MAX_FILE_SIZE_BYTES),
            "durationMs" to durationMs.coerceIn(0L, MAX_DURATION_MS),
            "mimeType" to mimeType.trim().ifBlank { "video/mp4" }.take(100),
            "uploadedByUid" to ownerUid.take(128),
            "visibility" to VISIBILITY_PUBLIC,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        @Suppress("UNCHECKED_CAST")
        return raw.filterValues { it != null } as Map<String, Any>
    }

    companion object {
        const val SOURCE_KIND_URL = "url"
        const val SOURCE_KIND_FIRESTORE_CHUNKS = "firestore_chunks"
        const val VISIBILITY_PUBLIC = "public"
        const val MAX_CHUNK_COUNT = 50L
        const val MAX_FILE_SIZE_BYTES = 524_288_000L
        const val MAX_DURATION_MS = 3_600_000L

        fun toEditMetadataMap(
            title: String,
            description: String,
            category: String
        ): Map<String, Any> {
            val safeTitle = title.trim().ifBlank { "Untitled Clip" }.take(120)
            val safeDescription = description.trim().take(500)
            val safeCategory = VideoLibraryCategory.normalize(category)
            return mapOf(
                "title" to safeTitle,
                "description" to safeDescription,
                "category" to safeCategory,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        }
    }
}

@Keep
@IgnoreExtraProperties
data class VideoLibraryChunk(
    @DocumentId val id: String = "",
    val index: Long = 0L,
    val dataBase64: String = "",
    val uploadedByUid: String = "",
    val visibility: String = VideoLibraryClip.VISIBILITY_PUBLIC,
    val createdAt: Timestamp? = null
) {
    fun toCreateMap(ownerUid: String): Map<String, Any> {
        val raw = mutableMapOf<String, Any?>(
            "index" to index.coerceIn(0L, VideoLibraryClip.MAX_CHUNK_COUNT),
            "dataBase64" to dataBase64,
            "uploadedByUid" to ownerUid.take(128),
            "visibility" to VideoLibraryClip.VISIBILITY_PUBLIC,
            "createdAt" to FieldValue.serverTimestamp()
        )
        @Suppress("UNCHECKED_CAST")
        return raw.filterValues { it != null } as Map<String, Any>
    }
}
