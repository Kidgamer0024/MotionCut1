package com.example.engine.gpu

import android.content.Context
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.net.Uri
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.Matrix
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

/**
 * Zero-copy GL_TEXTURE_EXTERNAL_OES hardware video player manager owned by GpuTimelineRenderer.
 * Streams video frames directly from Android's hardware MediaPlayer decoder into GLES20 SurfaceTextures
 * at full native clip frame rates (24/30/60/120 fps) with zero glReadPixels or CPU Bitmap roundtrips.
 */
class VideoOesPlayerManager(
    context: Context,
    private val pipeline: HardwareRenderPipeline,
    private val onRequestRender: () -> Unit
) {
    data class OesFrameResult(
        val oesTexId: Int,
        val hasFrame: Boolean,
        val videoWidth: Int,
        val videoHeight: Int,
        val texMatrix: FloatArray
    )

    private val appContext = context.applicationContext ?: context

    private val callbackThread = HandlerThread("NovaCut-OES-Callback").apply { isDaemon = true; start() }
    private val callbackHandler = Handler(callbackThread.looper)
    private val controlExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "NovaCut-OES-Control").apply { isDaemon = true }
    }

    @Volatile
    private var released = false

    private class OesSlot(
        val key: String,
        val uriString: String,
        val oesTexId: Int,
        val surfaceTexture: SurfaceTexture,
        val surface: Surface
    ) {
        val framePending = AtomicBoolean(false)
        @Volatile var hasValidFrame = false
        @Volatile var prepared = false
        @Volatile var preparing = false
        @Volatile var failed = false
        @Volatile var videoWidth = 0
        @Volatile var videoHeight = 0
        @Volatile var durationMs = 0L
        @Volatile var lastSyncedPlaying = false
        @Volatile var lastSeekSourceMs = Long.MIN_VALUE
        @Volatile var lastSyncWallMs = 0L
        @Volatile var lastHardSeekWallMs = 0L
        @Volatile var lastSpeed = -1f
        @Volatile var lastAppliedSpeed = 1f
        @Volatile var player: MediaPlayer? = null
        val rawStMatrix = FloatArray(16)
        val combinedTexMatrix = FloatArray(16)
    }

    private val slots = ConcurrentHashMap<String, OesSlot>()

    // Pre-flip V for GL_TEXTURE_EXTERNAL_OES because GpuTimelineRenderer uses top-down orthoM (+h/2 bottom, -h/2 top).
    // Multiplying stMatrix * FLIP_V_MATRIX converts v=0 (top of quad) -> v_gl=1 -> stMatrix maps to top row of SurfaceTexture.
    private val flipVMatrix = FloatArray(16).apply {
        Matrix.setIdentityM(this, 0)
        Matrix.translateM(this, 0, 0f, 1f, 0f)
        Matrix.scaleM(this, 0, 1f, -1f, 1f)
    }

    fun acquireAndSyncFrame(
        slotKey: String,
        uriString: String,
        sourceTimeMs: Long,
        isPlaying: Boolean,
        speed: Float
    ): OesFrameResult? {
        if (released || pipeline.isOesFailed(uriString)) return null

        var slot = slots[slotKey]
        if (slot != null && slot.uriString != uriString) {
            releaseSlotOnGlThread(slots.remove(slotKey))
            slot = null
        }

        if (slot == null) {
            if (slots.size >= MAX_OES_SLOTS) {
                val evictKey = slots.keys.firstOrNull()
                if (evictKey != null) {
                    releaseSlotOnGlThread(slots.remove(evictKey))
                }
            }
            slot = createSlotOnGlThread(slotKey, uriString) ?: return null
            slots[slotKey] = slot
        }

        if (slot.failed) return null

        // Latch newly available hardware frame on GL thread without blocking
        if (slot.framePending.compareAndSet(true, false)) {
            runCatching {
                slot.surfaceTexture.updateTexImage()
                slot.hasValidFrame = true
                pipeline.markOesActive(uriString, true)
            }.onFailure {
                slot.failed = true
                pipeline.markOesFailed(uriString)
                return null
            }
        }

        // Seed display dimensions from probed video metadata if MediaPlayer isn't prepared yet
        if (slot.videoWidth <= 0 || slot.videoHeight <= 0) {
            val meta = SequentialVideoDecoder.probeVideoMetadata(appContext, uriString)
            if (meta != null) {
                slot.videoWidth = meta.displayWidth
                slot.videoHeight = meta.displayHeight
                if (slot.durationMs <= 0L) slot.durationMs = meta.durationMs
            }
        }

        // Dispatch MediaPlayer prepare / start / pause / seek onto dedicated control thread
        schedulePlayerControl(slot, sourceTimeMs, isPlaying, speed.coerceIn(0.25f, 4.0f))

        if (!slot.hasValidFrame) {
            return null
        }

        slot.surfaceTexture.getTransformMatrix(slot.rawStMatrix)
        Matrix.multiplyMM(slot.combinedTexMatrix, 0, slot.rawStMatrix, 0, flipVMatrix, 0)

        return OesFrameResult(
            oesTexId = slot.oesTexId,
            hasFrame = true,
            videoWidth = slot.videoWidth.coerceAtLeast(16),
            videoHeight = slot.videoHeight.coerceAtLeast(16),
            texMatrix = slot.combinedTexMatrix
        )
    }

    fun retainOnlyKeys(activeKeys: Set<String>) {
        val toRemove = slots.keys.filter { it !in activeKeys }
        toRemove.forEach { key ->
            releaseSlotOnGlThread(slots.remove(key))
        }
    }

    fun releaseAllOnGlThread() {
        released = true
        val keys = slots.keys.toList()
        keys.forEach { key ->
            releaseSlotOnGlThread(slots.remove(key))
        }
        runCatching { controlExecutor.shutdownNow() }
        runCatching { callbackThread.quitSafely() }
    }

    private fun createSlotOnGlThread(slotKey: String, uriString: String): OesSlot? {
        val textures = IntArray(1)
        GLES20.glGenTextures(1, textures, 0)
        val texId = textures[0]
        if (texId == 0) return null

        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, texId)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

        val st = SurfaceTexture(texId)
        val surf = Surface(st)
        val slot = OesSlot(slotKey, uriString, texId, st, surf)

        st.setOnFrameAvailableListener({
            slot.framePending.set(true)
            if (!released) {
                onRequestRender()
            }
        }, callbackHandler)

        return slot
    }

    private fun schedulePlayerControl(
        slot: OesSlot,
        sourceTimeMs: Long,
        isPlaying: Boolean,
        speed: Float
    ) {
        if (released || slot.failed) return

        // Quick coalesce check on GL thread to avoid flooding controlExecutor at 60/120fps
        val alreadyPreparing = slot.preparing && !slot.prepared
        if (alreadyPreparing) {
            slot.lastSeekSourceMs = sourceTimeMs
            slot.lastSyncedPlaying = isPlaying
            slot.lastSpeed = speed
            return
        }

        val nowMs = System.currentTimeMillis()
        val playingChanged = slot.lastSyncedPlaying != isPlaying
        val speedChanged = abs(slot.lastSpeed - speed) > 0.03f
        val needInitialPrepare = slot.player == null && !slot.preparing
        val estimatedPosMs = if (isPlaying && slot.lastSeekSourceMs >= 0L && slot.lastSyncWallMs > 0L) {
            slot.lastSeekSourceMs + ((nowMs - slot.lastSyncWallMs) * speed).toLong()
        } else {
            slot.lastSeekSourceMs
        }
        val seekDelta = abs(sourceTimeMs - estimatedPosMs)
        val needPausedSeek = !isPlaying && abs(sourceTimeMs - slot.lastSeekSourceMs) >= 12L
        val cooldownElapsed = (nowMs - slot.lastSyncWallMs) > 450L
        val loopedToStart = isPlaying && sourceTimeMs < 240L && estimatedPosMs > 900L
        val needPlayingResync = isPlaying && (
            slot.lastSeekSourceMs == Long.MIN_VALUE ||
                loopedToStart ||
                (cooldownElapsed && (seekDelta > 750L || sourceTimeMs < (estimatedPosMs - 450L)))
            )

        if (!needInitialPrepare && !playingChanged && !speedChanged && !needPausedSeek && !needPlayingResync) {
            return
        }

        // Record desired state immediately so next GL frame doesn't re-enqueue duplicates
        val requestedSeekMs = sourceTimeMs
        slot.lastSyncedPlaying = isPlaying
        slot.lastSpeed = speed
        if (!isPlaying || needPlayingResync || needInitialPrepare) {
            slot.lastSeekSourceMs = requestedSeekMs
            slot.lastSyncWallMs = nowMs
        }

        runCatching {
            controlExecutor.execute {
                if (released || slot.failed) return@execute
                syncPlayerOnControlThread(slot, requestedSeekMs, isPlaying, speed)
            }
        }
    }

    private fun syncPlayerOnControlThread(
        slot: OesSlot,
        sourceTimeMs: Long,
        isPlaying: Boolean,
        speed: Float
    ) {
        if (slot.player == null && !slot.preparing) {
            slot.preparing = true
            // Release any idle offscreen MediaCodec session on this URI to avoid OEM codec pool contention
            runCatching { SequentialVideoDecoder.releaseUri(slot.uriString) }
            val mp = MediaPlayer()
            try {
                val parsed = Uri.parse(slot.uriString)
                val directPath = when {
                    parsed.scheme == "file" && !parsed.path.isNullOrBlank() -> parsed.path
                    parsed.scheme == null && slot.uriString.startsWith("/") -> slot.uriString
                    else -> null
                }
                if (directPath != null) {
                    val f = File(directPath)
                    if (!f.exists() || f.length() <= 0L) {
                        mp.release()
                        slot.failed = true
                        pipeline.markOesFailed(slot.uriString)
                        return
                    }
                    mp.setDataSource(f.absolutePath)
                } else {
                    mp.setDataSource(appContext, parsed)
                }
                mp.setSurface(slot.surface)
                mp.setVolume(0f, 0f)
                mp.isLooping = false
                mp.setOnVideoSizeChangedListener { _, w, h ->
                    if (w > 0 && h > 0) {
                        slot.videoWidth = w
                        slot.videoHeight = h
                        onRequestRender()
                    }
                }
                mp.setOnErrorListener { _, _, _ ->
                    slot.failed = true
                    pipeline.markOesFailed(slot.uriString)
                    pipeline.markOesActive(slot.uriString, false)
                    true
                }
                mp.setOnPreparedListener { player ->
                    if (released || slot.failed) {
                        runCatching { player.release() }
                        return@setOnPreparedListener
                    }
                    slot.prepared = true
                    slot.preparing = false
                    slot.durationMs = player.duration.takeIf { it > 0 }?.toLong() ?: slot.durationMs
                    if (player.videoWidth > 0 && player.videoHeight > 0) {
                        slot.videoWidth = player.videoWidth
                        slot.videoHeight = player.videoHeight
                    }
                    runCatching {
                        controlExecutor.execute {
                            applyPlaybackAndSeekLocked(slot, slot.lastSeekSourceMs.coerceAtLeast(0L), slot.lastSyncedPlaying, slot.lastSpeed)
                        }
                    }
                }
                slot.player = mp
                mp.prepareAsync()
            } catch (_: Throwable) {
                slot.preparing = false
                slot.failed = true
                pipeline.markOesFailed(slot.uriString)
                runCatching { mp.release() }
            }
            return
        }

        if (slot.prepared) {
            applyPlaybackAndSeekLocked(slot, sourceTimeMs, isPlaying, speed)
        }
    }

    private fun applyPlaybackAndSeekLocked(
        slot: OesSlot,
        sourceTimeMs: Long,
        isPlaying: Boolean,
        speed: Float
    ) {
        val player = slot.player ?: return
        if (released || !slot.prepared || slot.failed) return
        val maxDur = (slot.durationMs - 20L).coerceAtLeast(0L)
        val clampedMs = if (maxDur > 0L) sourceTimeMs.coerceIn(0L, maxDur) else sourceTimeMs.coerceAtLeast(0L)
        val nowMs = System.currentTimeMillis()

        runCatching {
            if (isPlaying) {
                val actualPos = runCatching { player.currentPosition.toLong() }.getOrDefault(clampedMs)
                val loopedBack = clampedMs < 240L && actualPos > 900L
                val largeDrift = abs(actualPos - clampedMs) > 1500L && (nowMs - slot.lastHardSeekWallMs) > 1400L
                val initialNonZeroStart = !player.isPlaying && !slot.hasValidFrame && clampedMs >= 600L

                if (loopedBack || largeDrift || initialNonZeroStart) {
                    if (initialNonZeroStart) {
                        seekPlayerClosest(player, clampedMs)
                    } else {
                        seekPlayerSync(player, clampedMs)
                    }
                    slot.lastSeekSourceMs = clampedMs
                    slot.lastSyncWallMs = nowMs
                    slot.lastHardSeekWallMs = nowMs
                } else if (!player.isPlaying) {
                    slot.lastSeekSourceMs = actualPos
                    slot.lastSyncWallMs = nowMs
                }
                if (!player.isPlaying) {
                    player.start()
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && (abs(speed - 1f) > 0.02f || abs(slot.lastAppliedSpeed - 1f) > 0.02f)) {
                    runCatching {
                        player.playbackParams = PlaybackParams().apply {
                            this.speed = speed
                        }
                        slot.lastAppliedSpeed = speed
                    }
                }
            } else {
                if (player.isPlaying) {
                    player.pause()
                }
                val actualPos = runCatching { player.currentPosition.toLong() }.getOrDefault(-1000L)
                if (!slot.hasValidFrame || abs(actualPos - clampedMs) >= 12L) {
                    seekPlayerClosest(player, clampedMs)
                    slot.lastSeekSourceMs = clampedMs
                    slot.lastSyncWallMs = nowMs
                }
            }
        }
    }

    private fun seekPlayerSync(player: MediaPlayer, targetMs: Long) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            player.seekTo(targetMs, MediaPlayer.SEEK_PREVIOUS_SYNC)
        } else {
            player.seekTo(targetMs.toInt())
        }
    }

    private fun seekPlayerClosest(player: MediaPlayer, targetMs: Long) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            player.seekTo(targetMs, MediaPlayer.SEEK_CLOSEST)
        } else {
            player.seekTo(targetMs.toInt())
        }
    }

    private fun releaseSlotOnGlThread(slot: OesSlot?) {
        if (slot == null) return
        pipeline.markOesActive(slot.uriString, false)
        val mp = slot.player
        slot.player = null
        if (mp != null) {
            runCatching {
                controlExecutor.execute {
                    runCatching { if (mp.isPlaying) mp.stop() }
                    runCatching { mp.release() }
                }
            }.onFailure {
                runCatching { mp.release() }
            }
        }
        runCatching { slot.surface.release() }
        runCatching { slot.surfaceTexture.release() }
        if (slot.oesTexId != 0) {
            runCatching { GLES20.glDeleteTextures(1, intArrayOf(slot.oesTexId), 0) }
        }
    }

    companion object {
        private const val MAX_OES_SLOTS = 3
    }
}
