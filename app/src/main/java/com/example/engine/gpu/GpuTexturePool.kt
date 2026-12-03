package com.example.engine.gpu

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.opengl.GLES20
import android.opengl.GLUtils
import android.os.Build
import android.util.LruCache
import com.example.data.DeviceMediaScanner
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.roundToInt

/**
 * Memory-budgeted LRU texture & hardware video frame pool.
 * Decodes high-resolution (4K+) images and video frames downsampled to the active preview render budget,
 * caches decoded frames by quantized timestamp bucket, and manages GL_TEXTURE_2D uploads.
 */
object GpuTexturePool {
    private const val PREVIEW_CACHE_BYTES = 48 * 1024 * 1024 // 48 MB bounded frame pool
    private const val THUMB_CACHE_BYTES = 8 * 1024 * 1024   // 8 MB timeline filmstrip thumbnail cache

    private val previewFrameCache = object : LruCache<String, Bitmap>(PREVIEW_CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount.coerceAtLeast(1024)
    }

    private val timelineThumbCache = object : LruCache<String, Bitmap>(THUMB_CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount.coerceAtLeast(1024)
    }

    private val retrieverPool = ConcurrentHashMap<String, MediaMetadataRetriever>()
    private val glTextureIds = ConcurrentHashMap<String, Int>()

    val hits = AtomicInteger(0)
    val misses = AtomicInteger(0)
    val decodedVideoFrames = AtomicInteger(0)

    fun cacheKey(uriString: String, timeBucketMs: Long, maxEdgePx: Int): String =
        "$uriString@$timeBucketMs@$maxEdgePx"

    fun getCachedPreviewFrame(uriString: String, timeBucketMs: Long, maxEdgePx: Int): Bitmap? {
        val key = cacheKey(uriString, timeBucketMs, maxEdgePx)
        val bmp = previewFrameCache.get(key)
        if (bmp != null && !bmp.isRecycled) {
            hits.incrementAndGet()
            return bmp
        }
        return null
    }

    private val gifDataCache = ConcurrentHashMap<String, ByteArray>()

    /**
     * Decodes a preview-resolution-capped bitmap for either an image, GIF, or a video frame at [sourceTimeMs].
     * Uses two-pass inSampleSize for images, Movie frame seek for GIFs, and scaled hardware MediaMetadataRetriever frame extraction for videos.
     */
    fun decodeOrFetchPreviewFrame(
        context: Context,
        uriString: String,
        isVideoHint: Boolean,
        sourceTimeMs: Long,
        previewScale: PreviewRenderScale,
        frameBucketMs: Long = 66L
    ): Bitmap? {
        val isVideo = DeviceMediaScanner.isVideoUri(context, uriString, isVideoHint)
        val isGif = !isVideo && DeviceMediaScanner.isGifUri(context, uriString)
        val bucket = if (isVideo || isGif) (sourceTimeMs / frameBucketMs.coerceAtLeast(16L)) * frameBucketMs.coerceAtLeast(16L) else 0L
        val maxEdge = previewScale.maxEdgePx
        val key = cacheKey(uriString, bucket, maxEdge)

        previewFrameCache.get(key)?.let { cached ->
            if (!cached.isRecycled) {
                hits.incrementAndGet()
                return cached
            }
        }
        misses.incrementAndGet()

        val decoded = if (isVideo) {
            decodeScaledVideoFrame(context, uriString, sourceTimeMs, maxEdge)?.also {
                decodedVideoFrames.incrementAndGet()
            }
        } else if (isGif) {
            decodeGifFrame(context, uriString, sourceTimeMs, maxEdge)
        } else {
            decodeDownsampledImage(context, uriString, maxEdge)
        }

        if (decoded != null && !decoded.isRecycled) {
            previewFrameCache.put(key, decoded)
        }
        return decoded
    }

    /**
     * Returns a compact micro-thumbnail (96x54) cached for fast 60fps timeline track scrolling.
     */
    fun decodeOrFetchTimelineThumbnail(
        context: Context,
        uriString: String,
        isVideoHint: Boolean
    ): Bitmap? {
        val key = "thumb::$uriString"
        timelineThumbCache.get(key)?.let { cached ->
            if (!cached.isRecycled) return cached
        }
        val isVideo = DeviceMediaScanner.isVideoUri(context, uriString, isVideoHint)
        val isGif = !isVideo && DeviceMediaScanner.isGifUri(context, uriString)
        val bmp = if (isVideo) {
            decodeScaledVideoFrame(context, uriString, 0L, 112)
        } else if (isGif) {
            decodeGifFrame(context, uriString, 0L, 112)
        } else {
            decodeDownsampledImage(context, uriString, 112)
        }
        if (bmp != null && !bmp.isRecycled) {
            timelineThumbCache.put(key, bmp)
        }
        return bmp
    }

    fun decodeGifFrame(
        context: Context,
        uriString: String,
        sourceTimeMs: Long,
        maxEdgePx: Int
    ): Bitmap? {
        return runCatching {
            val uri = Uri.parse(uriString)
            val bytes = gifDataCache[uriString] ?: run {
                val read = openInputStream(context, uri)?.use { it.readBytes() }
                if (read != null && read.isNotEmpty()) {
                    if (gifDataCache.size > 8) {
                        gifDataCache.keys.firstOrNull()?.let { gifDataCache.remove(it) }
                    }
                    gifDataCache[uriString] = read
                    read
                } else null
            } ?: return@runCatching null

            val movie = android.graphics.Movie.decodeByteArray(bytes, 0, bytes.size) ?: return@runCatching null
            val movieW = movie.width().coerceAtLeast(1)
            val movieH = movie.height().coerceAtLeast(1)
            val movieDur = movie.duration().coerceAtLeast(1)
            val seekTime = (sourceTimeMs % movieDur).toInt()
            movie.setTime(seekTime)

            val baseBitmap = Bitmap.createBitmap(movieW, movieH, Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(baseBitmap)
            movie.draw(canvas, 0f, 0f)

            val maxDim = maxOf(baseBitmap.width, baseBitmap.height)
            if (maxDim > maxEdgePx) {
                val scale = maxEdgePx.toFloat() / maxDim.toFloat()
                val scaled = Bitmap.createScaledBitmap(
                    baseBitmap,
                    (baseBitmap.width * scale).roundToInt().coerceAtLeast(1),
                    (baseBitmap.height * scale).roundToInt().coerceAtLeast(1),
                    true
                )
                if (scaled !== baseBitmap) baseBitmap.recycle()
                scaled
            } else {
                baseBitmap
            }
        }.getOrNull()
    }

    private fun decodeDownsampledImage(context: Context, uriString: String, maxEdgePx: Int): Bitmap? {
        return runCatching {
            val uri = Uri.parse(uriString)
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            openInputStream(context, uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOpts)
            }
            val srcW = boundsOpts.outWidth
            val srcH = boundsOpts.outHeight
            var sampleSize = 1
            if (srcW > 0 && srcH > 0) {
                while ((srcW / sampleSize) > maxEdgePx * 2 || (srcH / sampleSize) > maxEdgePx * 2) {
                    sampleSize *= 2
                }
            }
            val decodeOpts = DeviceMediaScanner.transparentBitmapOptions(sampleSize)
            val raw = openInputStream(context, uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            }
            val oriented = if (raw != null) {
                DeviceMediaScanner.applyExifOrientation(context, uri, raw)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val src = if (uri.scheme == "file" && uri.path != null) {
                    android.graphics.ImageDecoder.createSource(java.io.File(uri.path!!))
                } else {
                    android.graphics.ImageDecoder.createSource(context.contentResolver, uri)
                }
                android.graphics.ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
                    decoder.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
                    decoder.isMutableRequired = false
                    val maxSrc = maxOf(info.size.width, info.size.height)
                    if (maxSrc > maxEdgePx) {
                        val s = maxEdgePx.toFloat() / maxSrc.toFloat()
                        decoder.setTargetSize(
                            (info.size.width * s).roundToInt().coerceAtLeast(1),
                            (info.size.height * s).roundToInt().coerceAtLeast(1)
                        )
                    }
                }.let { bmp ->
                    if (bmp.config != Bitmap.Config.ARGB_8888) {
                        bmp.copy(Bitmap.Config.ARGB_8888, false)?.also { bmp.recycle() } ?: bmp
                    } else bmp
                }
            } else {
                return@runCatching null
            }

            val maxDim = maxOf(oriented.width, oriented.height)
            if (maxDim > maxEdgePx) {
                val scale = maxEdgePx.toFloat() / maxDim.toFloat()
                val scaled = Bitmap.createScaledBitmap(
                    oriented,
                    (oriented.width * scale).roundToInt().coerceAtLeast(1),
                    (oriented.height * scale).roundToInt().coerceAtLeast(1),
                    true
                )
                if (scaled !== oriented) oriented.recycle()
                scaled
            } else {
                oriented
            }
        }.getOrNull()
    }

    private fun decodeScaledVideoFrame(
        context: Context,
        uriString: String,
        sourceTimeMs: Long,
        maxEdgePx: Int
    ): Bitmap? {
        return runCatching {
            val retriever = getOrCreateRetriever(context, uriString) ?: return@runCatching null
            val timeUs = sourceTimeMs.coerceAtLeast(0L) * 1000L
            synchronized(retriever) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                    retriever.getScaledFrameAtTime(
                        timeUs,
                        MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                        maxEdgePx,
                        maxEdgePx
                    ) ?: retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                } else {
                    val raw = retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    raw?.let { bmp ->
                        val maxDim = maxOf(bmp.width, bmp.height)
                        if (maxDim > maxEdgePx) {
                            val scale = maxEdgePx.toFloat() / maxDim.toFloat()
                            val scaled = Bitmap.createScaledBitmap(
                                bmp,
                                (bmp.width * scale).roundToInt().coerceAtLeast(1),
                                (bmp.height * scale).roundToInt().coerceAtLeast(1),
                                true
                            )
                            if (scaled !== bmp) bmp.recycle()
                            scaled
                        } else bmp
                    }
                }
            }
        }.getOrNull()
    }

    private fun getOrCreateRetriever(context: Context, uriString: String): MediaMetadataRetriever? {
        retrieverPool[uriString]?.let { return it }
        return runCatching {
            val uri = Uri.parse(uriString)
            val r = MediaMetadataRetriever()
            if (uri.scheme == "file" && uri.path != null) {
                r.setDataSource(uri.path)
            } else {
                r.setDataSource(context.applicationContext, uri)
            }
            if (retrieverPool.size > 16) {
                val oldestKey = retrieverPool.keys.firstOrNull()
                if (oldestKey != null) {
                    runCatching { retrieverPool.remove(oldestKey)?.release() }
                }
            }
            retrieverPool.putIfAbsent(uriString, r) ?: r
        }.getOrNull()
    }

    private fun openInputStream(context: Context, uri: Uri) = when (uri.scheme) {
        "file" -> uri.path?.let { java.io.File(it).takeIf { f -> f.exists() }?.inputStream() }
        else -> context.applicationContext.contentResolver.openInputStream(uri)
    }

    /**
     * Uploads or retrieves a GL_TEXTURE_2D handle on the active GL context thread.
     */
    fun bindOrUploadGlTexture(key: String, bitmap: Bitmap): Int {
        if (bitmap.isRecycled) return 0
        val existing = glTextureIds[key]
        if (existing != null && existing != 0) {
            return existing
        }
        if (glTextureIds.size > 36) {
            val evictKey = glTextureIds.keys.firstOrNull()
            val evictId = evictKey?.let { glTextureIds.remove(it) }
            if (evictId != null && evictId != 0) {
                GLES20.glDeleteTextures(1, intArrayOf(evictId), 0)
            }
        }
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        val texId = ids[0]
        if (texId == 0) return 0
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0)
        glTextureIds[key] = texId
        return texId
    }

    fun releaseGlTexturesOnGlThread() {
        val ids = glTextureIds.values.filter { it != 0 }.toIntArray()
        if (ids.isNotEmpty()) {
            GLES20.glDeleteTextures(ids.size, ids, 0)
        }
        glTextureIds.clear()
    }

    fun clearGlTextureMapOnly() {
        glTextureIds.clear()
    }

    fun clearAll() {
        previewFrameCache.evictAll()
        timelineThumbCache.evictAll()
        gifDataCache.clear()
        retrieverPool.values.forEach { runCatching { it.release() } }
        retrieverPool.clear()
        glTextureIds.clear()
        hits.set(0)
        misses.set(0)
        decodedVideoFrames.set(0)
    }

    fun estimatedMemoryKb(): Int =
        ((previewFrameCache.size() + timelineThumbCache.size()) / 1024).coerceAtLeast(0)

    fun activeGlTextureCount(): Int = glTextureIds.size
}
