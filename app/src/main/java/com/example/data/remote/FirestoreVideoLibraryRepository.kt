package com.example.data.remote

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Base64
import com.example.R
import com.example.data.VideoLibraryAdminManager
import com.example.data.VideoLibraryDownloadStore
import com.example.model.VideoLibraryCategory
import com.example.model.VideoLibraryChunk
import com.example.model.VideoLibraryClip
import com.example.util.OperationType
import com.example.util.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

class FirestoreVideoLibraryRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
    private val httpClient: OkHttpClient = defaultHttpClient()
) {
    constructor(context: Context) : this(
        db = FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        ),
        auth = Firebase.auth
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("Please sign in with Google to access the shared Video Library.")
    }

    private fun sanitizeDocumentId(rawId: String): String {
        val cleaned = rawId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(128)
        return cleaned.ifBlank { UUID.randomUUID().toString() }
    }

    fun observePublicClips(): Flow<List<VideoLibraryClip>> = flow {
        val path = COLLECTION_VIDEO_LIBRARY
        emitAll(
            db.collection(COLLECTION_VIDEO_LIBRARY)
                .whereEqualTo("visibility", VideoLibraryClip.VISIBILITY_PUBLIC)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        VideoLibraryClip::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser != null) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path, auth)
                    }
                    throw error
                }
        )
    }

    fun observeIsAdmin(userId: String): Flow<Boolean> = flow {
        val docRef = db.collection(COLLECTION_ADMINS).document(sanitizeDocumentId(userId))
        emitAll(
            docRef.snapshots()
                .map { it.exists() }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, docRef.path, auth)
                    }
                    emit(false)
                }
        )
    }

    suspend fun unlockAdmin(adminKey: String): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        if (!VideoLibraryAdminManager.verifyAdminKey(adminKey)) {
            return Result.failure(IllegalArgumentException("Invalid admin key."))
        }
        val docRef = db.collection(COLLECTION_ADMINS).document(sanitizeDocumentId(uid))
        return try {
            val payload = mapOf(
                "userId" to uid,
                "keyProof" to adminKey,
                "createdAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path, auth)
            Result.failure(e)
        }
    }

    suspend fun lockAdmin(): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val docRef = db.collection(COLLECTION_ADMINS).document(sanitizeDocumentId(uid))
        return try {
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docRef.path, auth)
            Result.failure(e)
        }
    }

    suspend fun addVideoFromUrl(
        title: String,
        description: String,
        category: String,
        videoUrl: String,
        durationMs: Long = 0L
    ): Result<VideoLibraryClip> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val trimmedTitle = title.trim()
        if (trimmedTitle.isEmpty()) {
            return Result.failure(IllegalArgumentException("Clip name cannot be empty."))
        }
        val trimmedUrl = videoUrl.trim()
        val parsedUri = runCatching { Uri.parse(trimmedUrl) }.getOrNull()
        val scheme = parsedUri?.scheme?.lowercase(Locale.US)
        if ((scheme != "https" && scheme != "http") || parsedUri.host.isNullOrBlank()) {
            return Result.failure(IllegalArgumentException("Enter a valid https:// or http:// video URL."))
        }

        val clipId = "clip_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val clip = VideoLibraryClip(
            id = clipId,
            title = trimmedTitle.take(120),
            description = description.trim().take(500),
            category = VideoLibraryCategory.normalize(category),
            videoUrl = trimmedUrl.take(1000),
            sourceKind = VideoLibraryClip.SOURCE_KIND_URL,
            chunkCount = 0L,
            fileSizeBytes = 0L,
            durationMs = durationMs.coerceIn(0L, VideoLibraryClip.MAX_DURATION_MS),
            mimeType = inferMimeTypeFromUrl(trimmedUrl),
            uploadedByUid = uid,
            visibility = VideoLibraryClip.VISIBILITY_PUBLIC
        )
        val docRef = db.collection(COLLECTION_VIDEO_LIBRARY).document(clipId)
        return try {
            docRef.set(clip.toCreateMap(uid)).await()
            val saved = docRef.get().await().toObject(
                VideoLibraryClip::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ) ?: clip
            Result.success(saved)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path, auth)
            Result.failure(e)
        }
    }

    suspend fun addVideoFromUri(
        context: Context,
        uri: Uri,
        title: String,
        description: String,
        category: String,
        onUploadProgress: (Float) -> Unit = {}
    ): Result<VideoLibraryClip> = withContext(Dispatchers.IO) {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return@withContext Result.failure(e)
        }
        val trimmedTitle = title.trim()
        if (trimmedTitle.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Clip name cannot be empty."))
        }

        val appContext = context.applicationContext
        val rawBytes = try {
            readUriBytesBounded(appContext, uri, MAX_UPLOAD_VIDEO_BYTES)
        } catch (e: Exception) {
            return@withContext Result.failure(e)
        }

        if (rawBytes.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Selected video file is empty."))
        }

        val mimeType = appContext.contentResolver.getType(uri)
            ?.takeIf { it.startsWith("video/") }
            ?: "video/mp4"
        val durationMs = extractDurationMs(appContext, uri)

        val clipId = "clip_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val clipRef = db.collection(COLLECTION_VIDEO_LIBRARY).document(clipId)

        val chunkSlices = rawBytes.toList().chunked(UPLOAD_CHUNK_RAW_BYTES)
        if (chunkSlices.size > VideoLibraryClip.MAX_CHUNK_COUNT) {
            return@withContext Result.failure(
                IllegalArgumentException("Video is too large for database upload (max ${formatMb(MAX_UPLOAD_VIDEO_BYTES)} MB).")
            )
        }

        val uploadedChunkRefs = mutableListOf<String>()
        try {
            chunkSlices.forEachIndexed { index, slice ->
                val sliceBytes = ByteArray(slice.size) { i -> slice[i] }
                val base64 = Base64.encodeToString(sliceBytes, Base64.NO_WRAP)
                val chunkId = "chunk_${index.toString().padStart(3, '0')}"
                val chunk = VideoLibraryChunk(
                    id = chunkId,
                    index = index.toLong(),
                    dataBase64 = base64,
                    uploadedByUid = uid,
                    visibility = VideoLibraryClip.VISIBILITY_PUBLIC
                )
                clipRef.collection(SUBCOLLECTION_CHUNKS)
                    .document(chunkId)
                    .set(chunk.toCreateMap(uid))
                    .await()
                uploadedChunkRefs.add(chunkId)
                onUploadProgress(((index + 1).toFloat() / chunkSlices.size.toFloat()) * 0.9f)
            }

            val clip = VideoLibraryClip(
                id = clipId,
                title = trimmedTitle.take(120),
                description = description.trim().take(500),
                category = VideoLibraryCategory.normalize(category),
                videoUrl = null,
                sourceKind = VideoLibraryClip.SOURCE_KIND_FIRESTORE_CHUNKS,
                chunkCount = chunkSlices.size.toLong(),
                fileSizeBytes = rawBytes.size.toLong(),
                durationMs = durationMs.coerceIn(0L, VideoLibraryClip.MAX_DURATION_MS),
                mimeType = mimeType.take(100),
                uploadedByUid = uid,
                visibility = VideoLibraryClip.VISIBILITY_PUBLIC
            )
            clipRef.set(clip.toCreateMap(uid)).await()
            onUploadProgress(1f)

            val saved = clipRef.get().await().toObject(
                VideoLibraryClip::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ) ?: clip
            Result.success(saved)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            for (chunkId in uploadedChunkRefs) {
                runCatching { clipRef.collection(SUBCOLLECTION_CHUNKS).document(chunkId).delete().await() }
            }
            handleFirestoreError(e, OperationType.CREATE, clipRef.path, auth)
            Result.failure(e)
        }
    }

    suspend fun updateClipMetadata(
        clipId: String,
        title: String,
        description: String,
        category: String
    ): Result<Unit> {
        try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val trimmedTitle = title.trim()
        if (trimmedTitle.isEmpty()) {
            return Result.failure(IllegalArgumentException("Clip name cannot be empty."))
        }
        val docRef = db.collection(COLLECTION_VIDEO_LIBRARY).document(sanitizeDocumentId(clipId))
        return try {
            docRef.update(
                VideoLibraryClip.toEditMetadataMap(
                    title = trimmedTitle,
                    description = description,
                    category = category
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path, auth)
            Result.failure(e)
        }
    }

    suspend fun deleteClip(clip: VideoLibraryClip): Result<Unit> {
        try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val safeId = sanitizeDocumentId(clip.id)
        val clipRef = db.collection(COLLECTION_VIDEO_LIBRARY).document(safeId)
        return try {
            val chunksSnap = clipRef.collection(SUBCOLLECTION_CHUNKS)
                .whereEqualTo("visibility", VideoLibraryClip.VISIBILITY_PUBLIC)
                .get()
                .await()
            for (chunkDoc in chunksSnap.documents) {
                chunkDoc.reference.delete().await()
            }
            clipRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, clipRef.path, auth)
            Result.failure(e)
        }
    }

    suspend fun downloadClipToDevice(
        context: Context,
        clip: VideoLibraryClip,
        onProgress: (Float) -> Unit = {}
    ): Result<Uri> = withContext(Dispatchers.IO) {
        try {
            requireUserId()
        } catch (e: Exception) {
            return@withContext Result.failure(e)
        }
        val appContext = context.applicationContext
        val existingFile = VideoLibraryDownloadStore.getDownloadedFileIfExists(appContext, clip.id)
        if (existingFile != null) {
            val existingUri = Uri.fromFile(existingFile)
            onProgress(1f)
            return@withContext Result.success(existingUri)
        }

        val targetFile = VideoLibraryDownloadStore.targetFileForClip(
            context = appContext,
            clipId = clip.id,
            mimeType = clip.mimeType
        )
        val tempFile = File(targetFile.parentFile, "${targetFile.name}.tmp")

        try {
            if (clip.sourceKind == VideoLibraryClip.SOURCE_KIND_FIRESTORE_CHUNKS) {
                val safeId = sanitizeDocumentId(clip.id)
                val chunksQuery = db.collection(COLLECTION_VIDEO_LIBRARY)
                    .document(safeId)
                    .collection(SUBCOLLECTION_CHUNKS)
                    .whereEqualTo("visibility", VideoLibraryClip.VISIBILITY_PUBLIC)
                val snap = chunksQuery.get().await()
                val chunks = snap.toObjects(
                    VideoLibraryChunk::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ).sortedBy { it.index }

                if (chunks.isEmpty()) {
                    return@withContext Result.failure(
                        IllegalStateException("Video chunks are missing from the database.")
                    )
                }

                FileOutputStream(tempFile).use { fos ->
                    chunks.forEachIndexed { idx, chunk ->
                        val decoded = Base64.decode(chunk.dataBase64, Base64.DEFAULT)
                        fos.write(decoded)
                        onProgress(((idx + 1).toFloat() / chunks.size.toFloat()) * 0.92f)
                    }
                    fos.flush()
                }
            } else {
                val rawUrl = clip.videoUrl?.trim().orEmpty()
                val parsed = runCatching { Uri.parse(rawUrl) }.getOrNull()
                val scheme = parsed?.scheme?.lowercase(Locale.US)
                if ((scheme != "https" && scheme != "http") || parsed.host.isNullOrBlank()) {
                    return@withContext Result.failure(
                        IllegalArgumentException("Clip does not have a valid downloadable URL.")
                    )
                }

                val request = Request.Builder().url(rawUrl).get().build()
                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        return@withContext Result.failure(
                            IllegalStateException("Download failed with HTTP ${response.code}.")
                        )
                    }
                    val body = response.body
                        ?: return@withContext Result.failure(IllegalStateException("Empty response body."))
                    val totalBytes = body.contentLength()
                    body.byteStream().use { input ->
                        FileOutputStream(tempFile).use { fos ->
                            val buffer = ByteArray(16 * 1024)
                            var copied = 0L
                            while (true) {
                                val read = input.read(buffer)
                                if (read <= 0) break
                                fos.write(buffer, 0, read)
                                copied += read
                                if (totalBytes > 0L) {
                                    onProgress((copied.toFloat() / totalBytes.toFloat()).coerceIn(0.05f, 0.95f))
                                } else {
                                    onProgress(0.5f)
                                }
                            }
                            fos.flush()
                        }
                    }
                }
            }

            if (targetFile.exists()) {
                targetFile.delete()
            }
            if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }

            val savedUri = Uri.fromFile(targetFile)
            VideoLibraryDownloadStore.recordDownload(appContext, clip.id, savedUri.toString())
            onProgress(1f)
            Result.success(savedUri)
        } catch (e: CancellationException) {
            if (tempFile.exists()) tempFile.delete()
            throw e
        } catch (e: Exception) {
            if (tempFile.exists()) tempFile.delete()
            val fsError = generateSequence<Throwable>(e) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsError != null) {
                handleFirestoreError(fsError, OperationType.GET, "$COLLECTION_VIDEO_LIBRARY/${clip.id}", auth)
            }
            Result.failure(e)
        }
    }

    private fun readUriBytesBounded(context: Context, uri: Uri, maxBytes: Long): ByteArray {
        val stream = context.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("Unable to read selected video file.")
        return stream.use { input ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            var total = 0L
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                total += read
                if (total > maxBytes) {
                    throw IllegalArgumentException(
                        "Video exceeds the ${formatMb(maxBytes)} MB direct-upload limit. Use a Direct URL instead for large files."
                    )
                }
                out.write(buf, 0, read)
            }
            out.toByteArray()
        }
    }

    private fun inferMimeTypeFromUrl(url: String): String {
        val cleanPath = url.substringBefore('?').lowercase(Locale.US)
        return when {
            cleanPath.endsWith(".webm") -> "video/webm"
            cleanPath.endsWith(".mov") -> "video/quicktime"
            cleanPath.endsWith(".mkv") -> "video/x-matroska"
            else -> "video/mp4"
        }
    }

    private fun extractDurationMs(context: Context, uri: Uri): Long {
        return runCatching {
            val retriever = MediaMetadataRetriever()
            try {
                if (uri.scheme == "file" && uri.path != null) {
                    retriever.setDataSource(uri.path)
                } else {
                    retriever.setDataSource(context, uri)
                }
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 5000L
            } finally {
                retriever.release()
            }
        }.getOrDefault(5000L)
    }

    private fun formatMb(bytes: Long): String {
        return String.format(Locale.US, "%.1f", bytes.toDouble() / (1024.0 * 1024.0))
    }

    companion object {
        const val COLLECTION_VIDEO_LIBRARY = "video_library"
        const val SUBCOLLECTION_CHUNKS = "chunks"
        const val COLLECTION_ADMINS = "admins"
        const val UPLOAD_CHUNK_RAW_BYTES = 350_000
        const val MAX_UPLOAD_VIDEO_BYTES = 4_500_000L

        private fun defaultHttpClient(): OkHttpClient {
            return OkHttpClient.Builder()
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .followRedirects(true)
                .followSslRedirects(true)
                .build()
        }
    }
}
