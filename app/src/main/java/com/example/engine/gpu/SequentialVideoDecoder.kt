package com.example.engine.gpu

import android.content.Context
import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.Matrix
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLContext
import javax.microedition.khronos.egl.EGLDisplay
import javax.microedition.khronos.egl.EGLSurface
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.roundToLong

data class VideoMetadataInfo(
    val width: Int,
    val height: Int,
    val rotationDegrees: Int,
    val durationMs: Long,
    val maxFps: Float
) {
    val displayWidth: Int
        get() = if (rotationDegrees % 180 != 0) height else width

    val displayHeight: Int
        get() = if (rotationDegrees % 180 != 0) width else height

    val frameIntervalMs: Long
        get() = (1000.0 / maxFps.coerceIn(1f, 120f)).roundToLong().coerceIn(8L, 100L)
}

/**
 * Hardware/sequential MediaExtractor + MediaCodec + offscreen EGL SurfaceTexture video decoder.
 * Eliminates MediaMetadataRetriever's per-frame GOP keyframe re-decoding bottleneck (which drops
 * playback to ~1 fps) by stepping forward sequentially through decoded frames and rendering scaled
 * RGBA frames via GPU OES FBO at the clip's actual native frame rate (24/30/60/120 fps).
 */
object SequentialVideoDecoder {

    private const val MAX_CONCURRENT_SESSIONS = 4
    private const val FORWARD_STEP_THRESHOLD_US = 2_000_000L

    private val metadataCache = ConcurrentHashMap<String, VideoMetadataInfo>()
    private val sessions = ConcurrentHashMap<String, VideoStreamSession>()

    private val callbackThread: HandlerThread by lazy {
        HandlerThread("NovaCut-VideoST-Callback").apply { start() }
    }
    private val callbackHandler: Handler by lazy { Handler(callbackThread.looper) }

    fun getCachedMetadata(uriString: String): VideoMetadataInfo? = metadataCache[uriString]

    fun probeVideoMetadata(context: Context, uriString: String): VideoMetadataInfo? {
        metadataCache[uriString]?.let { return it }
        val appCtx = context.applicationContext
        val extractor = MediaExtractor()
        return try {
            val uri = Uri.parse(uriString)
            if (uri.scheme == "file" && uri.path != null) {
                extractor.setDataSource(uri.path!!)
            } else {
                extractor.setDataSource(appCtx, uri, null)
            }
            var videoTrackIndex = -1
            var videoFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("video/")) {
                    videoTrackIndex = i
                    videoFormat = fmt
                    break
                }
            }
            if (videoTrackIndex < 0 || videoFormat == null) return null
            extractor.selectTrack(videoTrackIndex)

            var width = if (videoFormat.containsKey(MediaFormat.KEY_WIDTH)) videoFormat.getInteger(MediaFormat.KEY_WIDTH) else 0
            var height = if (videoFormat.containsKey(MediaFormat.KEY_HEIGHT)) videoFormat.getInteger(MediaFormat.KEY_HEIGHT) else 0
            var rotation = if (videoFormat.containsKey(MediaFormat.KEY_ROTATION)) videoFormat.getInteger(MediaFormat.KEY_ROTATION) else 0
            var durationUs = if (videoFormat.containsKey(MediaFormat.KEY_DURATION)) videoFormat.getLong(MediaFormat.KEY_DURATION) else 0L
            var fps = readFormatFrameRate(videoFormat)

            if (fps <= 0f) {
                fps = estimateFpsFromSamples(extractor)
            }

            if (durationUs <= 0L || width <= 0 || height <= 0 || fps <= 0f) {
                val retriever = MediaMetadataRetriever()
                try {
                    if (uri.scheme == "file" && uri.path != null) {
                        retriever.setDataSource(uri.path)
                    } else {
                        retriever.setDataSource(appCtx, uri)
                    }
                    if (durationUs <= 0L) {
                        val durMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                        durationUs = durMs * 1000L
                    }
                    if (width <= 0) {
                        width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 1280
                    }
                    if (height <= 0) {
                        height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 720
                    }
                    if (rotation == 0) {
                        rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
                    }
                    if (fps <= 0f) {
                        val capFps = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE)?.toFloatOrNull() ?: 0f
                        if (capFps > 0f) fps = capFps
                    }
                    if (fps <= 0f && durationUs > 0L) {
                        val frameCount = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)?.toLongOrNull() ?: 0L
                        if (frameCount > 1L) {
                            fps = (frameCount * 1_000_000.0 / durationUs.toDouble()).toFloat()
                        }
                    }
                } catch (_: Throwable) {
                } finally {
                    runCatching { retriever.release() }
                }
            }

            val resolvedFps = if (fps > 0.5f) fps.coerceIn(1f, 120f) else 30f
            val info = VideoMetadataInfo(
                width = width.coerceAtLeast(1),
                height = height.coerceAtLeast(1),
                rotationDegrees = ((rotation % 360) + 360) % 360,
                durationMs = (durationUs / 1000L).coerceAtLeast(0L),
                maxFps = resolvedFps
            )
            metadataCache[uriString] = info
            info
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { extractor.release() }
        }
    }

    fun getVideoMaxFps(context: Context, uriString: String): Float =
        probeVideoMetadata(context, uriString)?.maxFps ?: 30f

    fun getVideoFrameIntervalMs(context: Context, uriString: String): Long =
        probeVideoMetadata(context, uriString)?.frameIntervalMs ?: 33L

    /**
     * Decodes a scaled RGBA preview bitmap at [sourceTimeMs] using sequential MediaCodec playback.
     * Returns null if MediaCodec/EGL is unavailable in the current runtime (caller falls back cleanly).
     */
    fun decodeFrameSequential(
        context: Context,
        uriString: String,
        sourceTimeMs: Long,
        maxEdgePx: Int
    ): Bitmap? {
        val meta = probeVideoMetadata(context, uriString) ?: return null
        val session = sessions[uriString] ?: run {
            if (sessions.size >= MAX_CONCURRENT_SESSIONS) {
                val oldestKey = sessions.entries.minByOrNull { it.value.lastUsedNs }?.key
                if (oldestKey != null) {
                    sessions.remove(oldestKey)?.close()
                }
            }
            val created = VideoStreamSession(context.applicationContext, uriString, meta)
            sessions.putIfAbsent(uriString, created) ?: created
        }
        return session.decodeAt(sourceTimeMs, maxEdgePx)
    }

    fun releaseUri(uriString: String) {
        sessions.remove(uriString)?.close()
        metadataCache.remove(uriString)
    }

    fun releaseAll() {
        val keys = sessions.keys.toList()
        keys.forEach { key -> sessions.remove(key)?.close() }
        metadataCache.clear()
    }

    private fun readFormatFrameRate(format: MediaFormat): Float {
        if (!format.containsKey(MediaFormat.KEY_FRAME_RATE)) return 0f
        return runCatching { format.getInteger(MediaFormat.KEY_FRAME_RATE).toFloat() }
            .recoverCatching { format.getFloat(MediaFormat.KEY_FRAME_RATE) }
            .getOrDefault(0f)
    }

    private fun estimateFpsFromSamples(extractor: MediaExtractor): Float {
        return runCatching {
            val ptsList = ArrayList<Long>(32)
            extractor.seekTo(0L, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
            var count = 0
            while (count < 32) {
                val pts = extractor.sampleTime
                if (pts < 0L) break
                ptsList.add(pts)
                count++
                if (!extractor.advance()) break
            }
            if (ptsList.size < 4) return@runCatching 0f
            val sorted = ptsList.sorted()
            val deltas = ArrayList<Long>(sorted.size - 1)
            for (i in 1 until sorted.size) {
                val d = sorted[i] - sorted[i - 1]
                if (d in 4_000L..250_000L) {
                    deltas.add(d)
                }
            }
            if (deltas.isEmpty()) return@runCatching 0f
            deltas.sort()
            val medianUs = deltas[deltas.size / 2]
            (1_000_000.0 / medianUs.toDouble()).toFloat()
        }.getOrDefault(0f)
    }

    private class VideoStreamSession(
        private val context: Context,
        private val uriString: String,
        private val meta: VideoMetadataInfo
    ) {
        @Volatile
        var lastUsedNs: Long = System.nanoTime()

        @Volatile
        private var closed = false

        @Volatile
        private var permanentlyFailed = false

        private val executor = Executors.newSingleThreadExecutor { r ->
            Thread(r, "NovaCut-VidDec-${uriString.hashCode()}").apply { isDaemon = true }
        }

        // Owned strictly by executor thread
        private var initialized = false
        private var extractor: MediaExtractor? = null
        private var codec: MediaCodec? = null
        private var trackIndex = -1
        private var egl: EGL10? = null
        private var eglDisplay: EGLDisplay = EGL10.EGL_NO_DISPLAY
        private var eglContext: EGLContext = EGL10.EGL_NO_CONTEXT
        private var eglSurface: EGLSurface = EGL10.EGL_NO_SURFACE

        private var oesTexId = 0
        private var surfaceTexture: SurfaceTexture? = null
        private var outputSurface: Surface? = null
        private val frameLock = Object()
        private var frameAvailable = false

        private var fboId = 0
        private var fboTexId = 0
        private var fboW = 0
        private var fboH = 0
        private var pixelBuf: ByteBuffer? = null

        private var programId = 0
        private var aPosLoc = -1
        private var aTexLoc = -1
        private var uMvpLoc = -1
        private var uTexMatLoc = -1
        private var uSamplerLoc = -1
        private val quadBuf: FloatBuffer = ByteBuffer
            .allocateDirect(QUAD_VERTICES.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply {
                put(QUAD_VERTICES)
                position(0)
            }

        private val stMatrix = FloatArray(16)
        private val mvpMatrix = FloatArray(16)
        private val bufferInfo = MediaCodec.BufferInfo()
        private var inputEos = false
        private var outputEos = false
        private var lastDecodedPtsUs = Long.MIN_VALUE
        private var lastRequestedTargetUs = Long.MIN_VALUE
        private var lastRenderedBitmap: Bitmap? = null
        private var lastRenderedMaxEdge = 0

        fun decodeAt(sourceTimeMs: Long, maxEdgePx: Int): Bitmap? {
            if (closed || permanentlyFailed) return null
            lastUsedNs = System.nanoTime()
            return try {
                val future = executor.submit(Callable {
                    decodeOnThread(sourceTimeMs, maxEdgePx)
                })
                future.get(1500L, TimeUnit.MILLISECONDS)
            } catch (_: Throwable) {
                null
            }
        }

        fun close() {
            if (closed) return
            closed = true
            runCatching {
                executor.submit { releaseResourcesOnThread() }.get(500L, TimeUnit.MILLISECONDS)
            }
            executor.shutdownNow()
        }

        private fun ensureInitialized(): Boolean {
            if (initialized) return true
            if (permanentlyFailed) return false
            return try {
                if (!initEgl()) {
                    permanentlyFailed = true
                    releaseResourcesOnThread()
                    return false
                }
                if (!initGlProgram()) {
                    permanentlyFailed = true
                    releaseResourcesOnThread()
                    return false
                }

                val ext = MediaExtractor()
                val uri = Uri.parse(uriString)
                if (uri.scheme == "file" && uri.path != null) {
                    ext.setDataSource(uri.path!!)
                } else {
                    ext.setDataSource(context, uri, null)
                }
                var vTrack = -1
                var vFmt: MediaFormat? = null
                for (i in 0 until ext.trackCount) {
                    val fmt = ext.getTrackFormat(i)
                    val mime = fmt.getString(MediaFormat.KEY_MIME) ?: ""
                    if (mime.startsWith("video/")) {
                        vTrack = i
                        vFmt = fmt
                        break
                    }
                }
                if (vTrack < 0 || vFmt == null) {
                    ext.release()
                    permanentlyFailed = true
                    releaseResourcesOnThread()
                    return false
                }
                ext.selectTrack(vTrack)
                trackIndex = vTrack
                extractor = ext

                val textures = IntArray(1)
                GLES20.glGenTextures(1, textures, 0)
                oesTexId = textures[0]
                if (oesTexId == 0) {
                    permanentlyFailed = true
                    releaseResourcesOnThread()
                    return false
                }
                GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTexId)
                GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
                GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
                GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
                GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

                val st = SurfaceTexture(oesTexId)
                st.setDefaultBufferSize(meta.width, meta.height)
                st.setOnFrameAvailableListener({
                    synchronized(frameLock) {
                        frameAvailable = true
                        frameLock.notifyAll()
                    }
                }, callbackHandler)
                surfaceTexture = st
                val surf = Surface(st)
                outputSurface = surf

                val mime = vFmt.getString(MediaFormat.KEY_MIME)!!
                val dec = MediaCodec.createDecoderByType(mime)
                dec.configure(vFmt, surf, null, 0)
                dec.start()
                codec = dec

                lastDecodedPtsUs = Long.MIN_VALUE
                lastRequestedTargetUs = Long.MIN_VALUE
                lastRenderedBitmap = null
                inputEos = false
                outputEos = false
                initialized = true
                true
            } catch (_: Throwable) {
                permanentlyFailed = true
                releaseResourcesOnThread()
                false
            }
        }

        private fun decodeOnThread(sourceTimeMs: Long, maxEdgePx: Int): Bitmap? {
            if (!ensureInitialized()) return null
            val ext = extractor ?: return null
            val dec = codec ?: return null
            val st = surfaceTexture ?: return null

            val frameStepUs = (meta.frameIntervalMs * 1000L).coerceIn(8_000L, 100_000L)
            val clampedMs = if (meta.durationMs > 30L) {
                sourceTimeMs.coerceIn(0L, meta.durationMs - 16L)
            } else {
                sourceTimeMs.coerceAtLeast(0L)
            }
            val targetUs = clampedMs * 1000L
            val movingForward = lastRequestedTargetUs != Long.MIN_VALUE && targetUs >= lastRequestedTargetUs

            // If target timestamp still belongs to the frame already decoded (or ahead of first B-frame PTS), reuse immediately
            val prevBmp = lastRenderedBitmap
            if (prevBmp != null &&
                !prevBmp.isRecycled &&
                lastRenderedMaxEdge == maxEdgePx &&
                lastDecodedPtsUs != Long.MIN_VALUE &&
                (
                    (movingForward && targetUs < lastDecodedPtsUs + frameStepUs * 3L / 4L) ||
                        (targetUs >= (lastDecodedPtsUs - frameStepUs / 2L) &&
                            targetUs < (lastDecodedPtsUs + frameStepUs * 3L / 4L))
                    )
            ) {
                lastRequestedTargetUs = targetUs
                return prevBmp
            }

            // Decide between sequential advance vs sync seek (never flush backward if timeline is moving forward!)
            val needSeek = lastDecodedPtsUs == Long.MIN_VALUE ||
                (!movingForward && targetUs < (lastDecodedPtsUs - frameStepUs / 2L)) ||
                (targetUs - lastDecodedPtsUs) > FORWARD_STEP_THRESHOLD_US

            lastRequestedTargetUs = targetUs

            if (needSeek) {
                runCatching {
                    ext.seekTo(targetUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                    dec.flush()
                }.onFailure { return null }
                synchronized(frameLock) { frameAvailable = false }
                inputEos = false
                outputEos = false
                lastDecodedPtsUs = Long.MIN_VALUE
                lastRenderedBitmap = null
            }

            // Compute scaled output dimensions matching display orientation
            val dispW = meta.displayWidth.coerceAtLeast(1)
            val dispH = meta.displayHeight.coerceAtLeast(1)
            val maxDim = max(dispW, dispH)
            val scale = if (maxDim > maxEdgePx) maxEdgePx.toFloat() / maxDim.toFloat() else 1f
            val outW = (dispW * scale).roundToInt().coerceAtLeast(2)
            val outH = (dispH * scale).roundToInt().coerceAtLeast(2)

            if (!ensureFboSize(outW, outH)) return null

            var iterations = 0
            val maxIterations = 240
            while (!outputEos && iterations++ < maxIterations) {
                if (closed) return null

                if (!inputEos) {
                    val inIdx = dec.dequeueInputBuffer(4_000L)
                    if (inIdx >= 0) {
                        val inBuf = dec.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            val sampleSize = ext.readSampleData(inBuf, 0)
                            if (sampleSize < 0) {
                                dec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputEos = true
                            } else {
                                val pts = ext.sampleTime
                                dec.queueInputBuffer(inIdx, 0, sampleSize, pts, 0)
                                ext.advance()
                            }
                        }
                    }
                }

                val outIdx = dec.dequeueOutputBuffer(bufferInfo, 6_000L)
                when {
                    outIdx >= 0 -> {
                        val ptsUs = bufferInfo.presentationTimeUs
                        val isEos = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                        if (isEos) outputEos = true

                        if (bufferInfo.size <= 0) {
                            dec.releaseOutputBuffer(outIdx, false)
                            if (isEos) break
                            continue
                        }

                        val reachTarget = ptsUs >= (targetUs - frameStepUs / 2L) || isEos
                        if (!reachTarget) {
                            dec.releaseOutputBuffer(outIdx, false)
                            lastDecodedPtsUs = ptsUs
                            continue
                        }

                        synchronized(frameLock) { frameAvailable = false }
                        dec.releaseOutputBuffer(outIdx, true)
                        if (!awaitAndUpdateTexImage(st)) {
                            continue
                        }
                        lastDecodedPtsUs = ptsUs
                        val bmp = readFboBitmap(st, outW, outH)
                        if (bmp != null) {
                            lastRenderedBitmap = bmp
                            lastRenderedMaxEdge = maxEdgePx
                        }
                        return bmp
                    }
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> Unit
                    outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                        if (inputEos && iterations > 60) break
                    }
                }
            }
            return null
        }

        private fun awaitAndUpdateTexImage(st: SurfaceTexture): Boolean {
            synchronized(frameLock) {
                val deadline = System.currentTimeMillis() + 250L
                while (!frameAvailable) {
                    val remaining = deadline - System.currentTimeMillis()
                    if (remaining <= 0L) return false
                    try {
                        frameLock.wait(remaining)
                    } catch (_: InterruptedException) {
                        Thread.currentThread().interrupt()
                        return false
                    }
                }
                frameAvailable = false
            }
            st.updateTexImage()
            return true
        }

        private fun readFboBitmap(st: SurfaceTexture, outW: Int, outH: Int): Bitmap? {
            st.getTransformMatrix(stMatrix)
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fboId)
            GLES20.glViewport(0, 0, outW, outH)
            GLES20.glClearColor(0f, 0f, 0f, 1f)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)

            GLES20.glUseProgram(programId)

            // Apply display rotation in upright GL space, then flip Y so glReadPixels matches Bitmap top-down rows
            Matrix.setIdentityM(mvpMatrix, 0)
            Matrix.scaleM(mvpMatrix, 0, 1f, -1f, 1f)
            if (meta.rotationDegrees != 0) {
                Matrix.rotateM(mvpMatrix, 0, -meta.rotationDegrees.toFloat(), 0f, 0f, 1f)
            }

            quadBuf.position(0)
            GLES20.glEnableVertexAttribArray(aPosLoc)
            GLES20.glVertexAttribPointer(aPosLoc, 2, GLES20.GL_FLOAT, false, 16, quadBuf)

            quadBuf.position(2)
            GLES20.glEnableVertexAttribArray(aTexLoc)
            GLES20.glVertexAttribPointer(aTexLoc, 2, GLES20.GL_FLOAT, false, 16, quadBuf)

            GLES20.glUniformMatrix4fv(uMvpLoc, 1, false, mvpMatrix, 0)
            GLES20.glUniformMatrix4fv(uTexMatLoc, 1, false, stMatrix, 0)

            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTexId)
            GLES20.glUniform1i(uSamplerLoc, 0)

            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

            GLES20.glDisableVertexAttribArray(aPosLoc)
            GLES20.glDisableVertexAttribArray(aTexLoc)

            val buf = pixelBuf ?: return null
            buf.rewind()
            GLES20.glReadPixels(0, 0, outW, outH, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, buf)
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)

            buf.rewind()
            val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
            bmp.copyPixelsFromBuffer(buf)
            bmp.setHasAlpha(false)
            return bmp
        }

        private fun ensureFboSize(w: Int, h: Int): Boolean {
            if (fboId != 0 && fboW == w && fboH == h && pixelBuf != null) return true
            if (fboTexId != 0) {
                GLES20.glDeleteTextures(1, intArrayOf(fboTexId), 0)
                fboTexId = 0
            }
            if (fboId != 0) {
                GLES20.glDeleteFramebuffers(1, intArrayOf(fboId), 0)
                fboId = 0
            }

            val fbos = IntArray(1)
            val texs = IntArray(1)
            GLES20.glGenFramebuffers(1, fbos, 0)
            GLES20.glGenTextures(1, texs, 0)
            fboId = fbos[0]
            fboTexId = texs[0]
            if (fboId == 0 || fboTexId == 0) return false

            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, fboTexId)
            GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fboId)
            GLES20.glFramebufferTexture2D(
                GLES20.GL_FRAMEBUFFER,
                GLES20.GL_COLOR_ATTACHMENT0,
                GLES20.GL_TEXTURE_2D,
                fboTexId,
                0
            )
            val status = GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER)
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
            if (status != GLES20.GL_FRAMEBUFFER_COMPLETE) return false

            fboW = w
            fboH = h
            pixelBuf = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.LITTLE_ENDIAN)
            return true
        }

        private fun initEgl(): Boolean {
            val eglObj = EGLContext.getEGL() as? EGL10 ?: return false
            val display = eglObj.eglGetDisplay(EGL10.EGL_DEFAULT_DISPLAY)
            if (display == EGL10.EGL_NO_DISPLAY) return false
            val ver = IntArray(2)
            if (!eglObj.eglInitialize(display, ver)) return false

            val configSpec = intArrayOf(
                EGL10.EGL_RENDERABLE_TYPE, 4,
                EGL10.EGL_SURFACE_TYPE, EGL10.EGL_PBUFFER_BIT,
                EGL10.EGL_RED_SIZE, 8,
                EGL10.EGL_GREEN_SIZE, 8,
                EGL10.EGL_BLUE_SIZE, 8,
                EGL10.EGL_ALPHA_SIZE, 8,
                EGL10.EGL_NONE
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val num = IntArray(1)
            if (!eglObj.eglChooseConfig(display, configSpec, configs, 1, num) || num[0] <= 0) return false
            val cfg = configs[0] ?: return false

            val ctx = eglObj.eglCreateContext(display, cfg, EGL10.EGL_NO_CONTEXT, intArrayOf(0x3098, 2, EGL10.EGL_NONE))
            if (ctx == EGL10.EGL_NO_CONTEXT) return false

            val surf = eglObj.eglCreatePbufferSurface(
                display,
                cfg,
                intArrayOf(EGL10.EGL_WIDTH, 1, EGL10.EGL_HEIGHT, 1, EGL10.EGL_NONE)
            )
            if (surf == EGL10.EGL_NO_SURFACE) return false

            if (!eglObj.eglMakeCurrent(display, surf, surf, ctx)) return false
            egl = eglObj
            eglDisplay = display
            eglContext = ctx
            eglSurface = surf
            return true
        }

        private fun initGlProgram(): Boolean {
            val vs = compileShader(GLES20.GL_VERTEX_SHADER, OES_VERTEX_SHADER)
            val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, OES_FRAGMENT_SHADER)
            if (vs == 0 || fs == 0) return false
            val prog = GLES20.glCreateProgram()
            GLES20.glAttachShader(prog, vs)
            GLES20.glAttachShader(prog, fs)
            GLES20.glLinkProgram(prog)
            GLES20.glDeleteShader(vs)
            GLES20.glDeleteShader(fs)
            val linked = IntArray(1)
            GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, linked, 0)
            if (linked[0] == 0) {
                GLES20.glDeleteProgram(prog)
                return false
            }
            programId = prog
            aPosLoc = GLES20.glGetAttribLocation(prog, "aPosition")
            aTexLoc = GLES20.glGetAttribLocation(prog, "aTexCoord")
            uMvpLoc = GLES20.glGetUniformLocation(prog, "uMvpMatrix")
            uTexMatLoc = GLES20.glGetUniformLocation(prog, "uTexMatrix")
            uSamplerLoc = GLES20.glGetUniformLocation(prog, "uTexture")
            return true
        }

        private fun compileShader(type: Int, src: String): Int {
            val s = GLES20.glCreateShader(type)
            GLES20.glShaderSource(s, src)
            GLES20.glCompileShader(s)
            val compiled = IntArray(1)
            GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, compiled, 0)
            if (compiled[0] == 0) {
                GLES20.glDeleteShader(s)
                return 0
            }
            return s
        }

        private fun releaseResourcesOnThread() {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            codec = null
            runCatching { extractor?.release() }
            extractor = null
            runCatching { outputSurface?.release() }
            outputSurface = null
            runCatching { surfaceTexture?.release() }
            surfaceTexture = null
            if (eglDisplay != EGL10.EGL_NO_DISPLAY) {
                runCatching {
                    if (fboTexId != 0) GLES20.glDeleteTextures(1, intArrayOf(fboTexId), 0)
                    if (oesTexId != 0) GLES20.glDeleteTextures(1, intArrayOf(oesTexId), 0)
                    if (fboId != 0) GLES20.glDeleteFramebuffers(1, intArrayOf(fboId), 0)
                    if (programId != 0) GLES20.glDeleteProgram(programId)
                }
                egl?.let { e ->
                    runCatching {
                        e.eglMakeCurrent(eglDisplay, EGL10.EGL_NO_SURFACE, EGL10.EGL_NO_SURFACE, EGL10.EGL_NO_CONTEXT)
                        if (eglSurface != EGL10.EGL_NO_SURFACE) e.eglDestroySurface(eglDisplay, eglSurface)
                        if (eglContext != EGL10.EGL_NO_CONTEXT) e.eglDestroyContext(eglDisplay, eglContext)
                        e.eglTerminate(eglDisplay)
                    }
                }
            }
            fboTexId = 0
            oesTexId = 0
            fboId = 0
            programId = 0
            pixelBuf = null
            eglSurface = EGL10.EGL_NO_SURFACE
            eglContext = EGL10.EGL_NO_CONTEXT
            eglDisplay = EGL10.EGL_NO_DISPLAY
            egl = null
            initialized = false
        }
    }

    private val QUAD_VERTICES = floatArrayOf(
        -1f, -1f, 0f, 0f,
         1f, -1f, 1f, 0f,
        -1f,  1f, 0f, 1f,
         1f,  1f, 1f, 1f
    )

    private const val OES_VERTEX_SHADER = """
        attribute vec2 aPosition;
        attribute vec2 aTexCoord;
        uniform mat4 uMvpMatrix;
        uniform mat4 uTexMatrix;
        varying vec2 vTexCoord;
        void main() {
            gl_Position = uMvpMatrix * vec4(aPosition, 0.0, 1.0);
            vTexCoord = (uTexMatrix * vec4(aTexCoord, 0.0, 1.0)).xy;
        }
    """

    private const val OES_FRAGMENT_SHADER = """
        #extension GL_OES_EGL_image_external : require
        precision mediump float;
        varying vec2 vTexCoord;
        uniform samplerExternalOES uTexture;
        void main() {
            gl_FragColor = texture2D(uTexture, vTexCoord);
        }
    """
}
