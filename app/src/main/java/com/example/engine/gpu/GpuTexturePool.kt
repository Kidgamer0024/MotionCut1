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
import com.example.engine.GifFrameDecoder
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

    private data class GlTexEntry(
        val texId: Int,
        var bitmapIdentity: Int,
        var width: Int,
        var height: Int
    )

    private val retrieverPool = ConcurrentHashMap<String, MediaMetadataRetriever>()
    private val videoDurationCache = ConcurrentHashMap<String, Long>()
    private val clipFrameIntervalCache = ConcurrentHashMap<String, Long>()
    private val clipMaxFpsCache = ConcurrentHashMap<String, Float>()
    private val latestFrameByUriScale = ConcurrentHashMap<String, Pair<Long, Bitmap>>()
    private val glTextureIds = ConcurrentHashMap<String, GlTexEntry>()

    val hits = AtomicInteger(0)
    val misses = AtomicInteger(0)
    val decodedVideoFrames = AtomicInteger(0)

    fun cacheKey(uriString: String, timeBucketMs: Long, maxEdgePx: Int): String =
        "$uriString@$timeBucketMs@$maxEdgePx"

    fun getCachedClipFrameIntervalMs(uriString: String): Long =
        clipFrameIntervalCache[uriString] ?: 16L

    fun getCachedClipMaxFps(uriString: String): Float =
        clipMaxFpsCache[uriString] ?: 60f

    fun getClipMaxFps(context: Context, uriString: String, isVideoHint: Boolean): Float {
        clipMaxFpsCache[uriString]?.let { return it }
        val isVideo = DeviceMediaScanner.isVideoUri(context, uriString, isVideoHint)
        val fps = if (isVideo) {
            SequentialVideoDecoder.getVideoMaxFps(context, uriString)
        } else if (DeviceMediaScanner.isGifUri(context, uriString)) {
            val cachedSeq = GifFrameDecoder.getCachedSequence(uriString, 1080)
            if (cachedSeq != null) {
                cachedSeq.maxFps
            } else {
                val bytes = getOrReadGifBytes(context, uriString)
                val meta = bytes?.let { GifFrameDecoder.parseMetadata(it) }
                meta?.maxFps ?: 10f
            }
        } else {
            60f
        }.coerceIn(1f, 120f)
        clipMaxFpsCache[uriString] = fps
        val intervalMs = (1000.0 / fps.toDouble()).roundToInt().toLong().coerceIn(8L, 100L)
        clipFrameIntervalCache[uriString] = intervalMs
        return fps
    }

    fun getClipFrameIntervalMs(context: Context, uriString: String, isVideoHint: Boolean): Long {
        clipFrameIntervalCache[uriString]?.let { return it }
        getClipMaxFps(context, uriString, isVideoHint)
        return clipFrameIntervalCache[uriString] ?: 16L
    }

    fun getCachedPreviewFrame(uriString: String, timeBucketMs: Long, maxEdgePx: Int): Bitmap? {
        val key = cacheKey(uriString, timeBucketMs, maxEdgePx)
        val bmp = previewFrameCache.get(key)
        if (bmp != null && !bmp.isRecycled) {
            hits.incrementAndGet()
            return bmp
        }
        return null
    }

    /**
     * Returns `(actualBucketMs, bitmap)` preferring exact decoded GIF/preview frame for [sourceTimeMs],
     * then exact bucket in `previewFrameCache`, then most recently decoded bucket for `(uriString, maxEdgePx)`,
     * then `0L` so playback never flashes blank or drops to 1fps waiting on IO roundtrips.
     */
    fun getBestCachedPreviewFrame(
        uriString: String,
        timeBucketMs: Long,
        maxEdgePx: Int,
        sourceTimeMs: Long = timeBucketMs
    ): Pair<Long, Bitmap>? {
        // Check resident animated GIF sequence first so exact cumulative frame delays take priority over coarse buckets
        GifFrameDecoder.getCachedFrameAt(uriString, maxEdgePx, sourceTimeMs)?.let { gifBmp ->
            if (!gifBmp.isRecycled) {
                latestFrameByUriScale["$uriString@$maxEdgePx"] = timeBucketMs to gifBmp
                return timeBucketMs to gifBmp
            }
        }
        val exactKey = cacheKey(uriString, timeBucketMs, maxEdgePx)
        previewFrameCache.get(exactKey)?.let { bmp ->
            if (!bmp.isRecycled) {
                return timeBucketMs to bmp
            }
        }
        latestFrameByUriScale["$uriString@$maxEdgePx"]?.let { pair ->
            if (!pair.second.isRecycled) {
                return pair
            }
        }
        if (timeBucketMs != 0L) {
            previewFrameCache.get(cacheKey(uriString, 0L, maxEdgePx))?.let { bmp ->
                if (!bmp.isRecycled) {
                    return 0L to bmp
                }
            }
        }
        return null
    }

    private val gifDataCache = ConcurrentHashMap<String, ByteArray>()

    private fun getOrReadGifBytes(context: Context, uriString: String): ByteArray? {
        gifDataCache[uriString]?.let { return it }
        val read = runCatching {
            val uri = Uri.parse(uriString)
            DeviceMediaScanner.openInputStreamForUri(context, uri)?.use { it.readBytes() }
        }.getOrNull()
        if (read != null && read.isNotEmpty()) {
            if (gifDataCache.size > 8) {
                gifDataCache.keys.firstOrNull()?.let { gifDataCache.remove(it) }
            }
            gifDataCache[uriString] = read
            return read
        }
        return null
    }

    /**
     * Decodes a preview-resolution-capped bitmap for either an image, GIF, or a video frame at [sourceTimeMs].
     * Uses two-pass inSampleSize for images, GifFrameDecoder for animated GIFs, and sequential
     * MediaCodec decoding (with MediaMetadataRetriever fallback) for videos at their native clip FPS.
     */
    fun decodeOrFetchPreviewFrame(
        context: Context,
        uriString: String,
        isVideoHint: Boolean,
        sourceTimeMs: Long,
        previewScale: PreviewRenderScale,
        frameBucketMs: Long = 0L
    ): Bitmap? {
        val isVideo = DeviceMediaScanner.isVideoUri(context, uriString, isVideoHint)
        val isGif = !isVideo && DeviceMediaScanner.isGifUri(context, uriString)
        val maxEdge = previewScale.maxEdgePx
        if (isGif) {
            GifFrameDecoder.getCachedFrameAt(uriString, maxEdge, sourceTimeMs)?.let { gifBmp ->
                if (!gifBmp.isRecycled) {
                    hits.incrementAndGet()
                    latestFrameByUriScale["$uriString@$maxEdge"] = sourceTimeMs to gifBmp
                    return gifBmp
                }
            }
        }
        val effectiveBucketMs = when {
            frameBucketMs > 0L -> frameBucketMs.coerceAtLeast(8L)
            isVideo || isGif -> getClipFrameIntervalMs(context, uriString, isVideo)
            else -> 0L
        }
        val bucket = if (isVideo || isGif) {
            (sourceTimeMs / effectiveBucketMs.coerceAtLeast(8L)) * effectiveBucketMs.coerceAtLeast(8L)
        } else {
            0L
        }
        val key = cacheKey(uriString, bucket, maxEdge)

        previewFrameCache.get(key)?.let { cached ->
            if (!cached.isRecycled) {
                hits.incrementAndGet()
                latestFrameByUriScale["$uriString@$maxEdge"] = bucket to cached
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
        }?.let { ensureSoftwareBitmap(it) }

        if (decoded != null && !decoded.isRecycled) {
            previewFrameCache.put(key, decoded)
            latestFrameByUriScale["$uriString@$maxEdge"] = bucket to decoded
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
            val bytes = getOrReadGifBytes(context, uriString) ?: return@runCatching null

            // Primary path: pure-Kotlin GIF87a/89a decoder with full GCE disposal & multi-frame caching
            GifFrameDecoder.getOrDecodeSequence(uriString, bytes, maxEdgePx)?.let { seq ->
                val fps = seq.maxFps.coerceIn(1f, 60f)
                clipMaxFpsCache[uriString] = fps
                clipFrameIntervalCache[uriString] = seq.minFrameDelayMs.coerceIn(16L, 100L)
                seq.frameAt(sourceTimeMs)?.let { return@runCatching ensureSoftwareBitmap(it) }
            }

            // Fallback path 1: Android Movie
            @Suppress("DEPRECATION")
            val movie = android.graphics.Movie.decodeByteArray(bytes, 0, bytes.size)
            if (movie != null && movie.width() > 0 && movie.height() > 0) {
                val movieW = movie.width().coerceAtLeast(1)
                val movieH = movie.height().coerceAtLeast(1)
                val movieDur = movie.duration().coerceAtLeast(1)
                val seekTime = ((sourceTimeMs % movieDur) + movieDur).toInt() % movieDur
                movie.setTime(seekTime)

                val baseBitmap = Bitmap.createBitmap(movieW, movieH, Bitmap.Config.ARGB_8888)
                val canvas = android.graphics.Canvas(baseBitmap)
                canvas.drawColor(android.graphics.Color.TRANSPARENT, android.graphics.PorterDuff.Mode.CLEAR)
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
                    return@runCatching scaled
                }
                return@runCatching baseBitmap
            }

            // Fallback path 2: static frame 0 decode
            decodeDownsampledImage(context, uriString, maxEdgePx)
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
        // Primary path: sequential MediaCodec + SurfaceTexture OES FBO (runs at native clip max FPS)
        SequentialVideoDecoder.decodeFrameSequential(context, uriString, sourceTimeMs, maxEdgePx)?.let {
            return it
        }

        return runCatching {
            val retriever = getOrCreateRetriever(context, uriString) ?: return@runCatching null
            synchronized(retriever) {
                val durMs = videoDurationCache.getOrPut(uriString) {
                    retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                        ?.toLongOrNull()
                        ?.coerceAtLeast(0L) ?: 0L
                }
                val clampedMs = if (durMs > 40L) {
                    sourceTimeMs.coerceIn(0L, durMs - 25L)
                } else {
                    sourceTimeMs.coerceAtLeast(0L)
                }
                val timeUs = clampedMs * 1000L

                val raw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                    retriever.getScaledFrameAtTime(
                        timeUs,
                        MediaMetadataRetriever.OPTION_CLOSEST,
                        maxEdgePx,
                        maxEdgePx
                    ) ?: retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST)
                        ?: retriever.getScaledFrameAtTime(
                            timeUs,
                            MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                            maxEdgePx,
                            maxEdgePx
                        )
                        ?: retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                } else {
                    retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST)
                        ?: retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                } ?: return@runCatching null

                val sw = ensureSoftwareBitmap(raw)
                val maxDim = maxOf(sw.width, sw.height)
                if (maxDim > maxEdgePx) {
                    val scale = maxEdgePx.toFloat() / maxDim.toFloat()
                    val scaled = Bitmap.createScaledBitmap(
                        sw,
                        (sw.width * scale).roundToInt().coerceAtLeast(1),
                        (sw.height * scale).roundToInt().coerceAtLeast(1),
                        true
                    )
                    if (scaled !== sw) sw.recycle()
                    scaled
                } else {
                    sw
                }
            }
        }.getOrNull()
    }

    private fun ensureSoftwareBitmap(bmp: Bitmap): Bitmap {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && bmp.config == Bitmap.Config.HARDWARE) {
            return bmp.copy(Bitmap.Config.ARGB_8888, false)?.also {
                it.setHasAlpha(true)
                bmp.recycle()
            } ?: bmp
        }
        return bmp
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

    private fun openInputStream(context: Context, uri: Uri) =
        DeviceMediaScanner.openInputStreamForUri(context, uri)

    /**
     * Uploads or retrieves a GL_TEXTURE_2D handle on the active GL context thread.
     */
    fun bindOrUploadGlTexture(key: String, bitmap: Bitmap): Int {
        if (bitmap.isRecycled) return 0
        val uploadBmp = ensureSoftwareBitmap(bitmap)
        val bmpId = System.identityHashCode(uploadBmp)
        val bmpW = uploadBmp.width
        val bmpH = uploadBmp.height
        val existing = glTextureIds[key]
        if (existing != null && existing.texId != 0) {
            if (existing.bitmapIdentity != bmpId) {
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, existing.texId)
                if (existing.width == bmpW && existing.height == bmpH) {
                    GLUtils.texSubImage2D(GLES20.GL_TEXTURE_2D, 0, 0, 0, uploadBmp)
                } else {
                    GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, uploadBmp, 0)
                    existing.width = bmpW
                    existing.height = bmpH
                }
                existing.bitmapIdentity = bmpId
            }
            return existing.texId
        }
        if (glTextureIds.size > 36) {
            val evictKey = glTextureIds.keys.firstOrNull()
            val evictEntry = evictKey?.let { glTextureIds.remove(it) }
            if (evictEntry != null && evictEntry.texId != 0) {
                GLES20.glDeleteTextures(1, intArrayOf(evictEntry.texId), 0)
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
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, uploadBmp, 0)
        glTextureIds[key] = GlTexEntry(texId, bmpId, bmpW, bmpH)
        return texId
    }

    fun releaseGlTexturesOnGlThread() {
        val ids = glTextureIds.values.map { it.texId }.filter { it != 0 }.toIntArray()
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
        GifFrameDecoder.clearCache()
        SequentialVideoDecoder.releaseAll()
        clipFrameIntervalCache.clear()
        clipMaxFpsCache.clear()
        latestFrameByUriScale.clear()
        videoDurationCache.clear()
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
