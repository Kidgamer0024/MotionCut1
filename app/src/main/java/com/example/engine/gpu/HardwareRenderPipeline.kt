package com.example.engine.gpu

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.example.data.DeviceMediaScanner
import com.example.engine.ColorGradingCompositor
import com.example.engine.KeyframeEvaluator
import com.example.model.ClipItem
import com.example.model.ClipType
import com.example.model.ColorGradingSettings
import com.example.model.Project
import com.example.model.ProxyStatus
import com.example.model.TransformState
import com.example.model.TransitionType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

private data class CachedColorMatrixEntry(
    val colorFilter: ColorFilter,
    val matrixValues: FloatArray
)

/**
 * Hardware-accelerated timeline rendering coordinator.
 * Responsibilities:
 * 1. Pre-evaluates RenderFramePlan with track/time/alpha culling and RAM-cache fast paths.
 * 2. Caches ColorMatrix/ColorFilter allocations per ColorGradingSettings in a bounded LRU cache.
 * 3. Streams resolution-capped video/photo frames via GpuTexturePool for smooth 60fps scrubbing.
 * 4. Tracks real-time pipeline telemetry (frame build ms, GPU draw ms, FPS, cache hits, culled count).
 */
class HardwareRenderPipeline {

    private val _hardwareAccelerationEnabled = MutableStateFlow(true)
    val hardwareAccelerationEnabled: StateFlow<Boolean> = _hardwareAccelerationEnabled.asStateFlow()

    private val _previewRenderScale = MutableStateFlow(PreviewRenderScale.FULL)
    val previewRenderScale: StateFlow<PreviewRenderScale> = _previewRenderScale.asStateFlow()

    private val _backend = MutableStateFlow(HardwareBackend.RENDER_NODE_HW)
    val backend: StateFlow<HardwareBackend> = _backend.asStateFlow()

    private val _telemetry = MutableStateFlow(PipelineTelemetry())
    val telemetry: StateFlow<PipelineTelemetry> = _telemetry.asStateFlow()

    private val defaultGrading = ColorGradingSettings()
    private val oesFailedUris = ConcurrentHashMap.newKeySet<String>()
    private val activeOesUris = ConcurrentHashMap.newKeySet<String>()

    private val colorFilterCache = object : LruCache<ColorGradingSettings, CachedColorMatrixEntry>(64) {
        override fun sizeOf(key: ColorGradingSettings, value: CachedColorMatrixEntry): Int = 1
    }

    private val decodedResourceImageCache = object : LruCache<String, ImageBitmap>(96) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = 1
    }

    @Volatile
    private var glSurfaceAttached = false

    @Volatile
    private var lastGpuDrawTimeMs = 0f

    @Volatile
    private var lastTelemetryEmitNs = 0L

    fun markOesFailed(uriString: String) {
        oesFailedUris.add(uriString)
        activeOesUris.remove(uriString)
    }

    fun isOesFailed(uriString: String): Boolean = oesFailedUris.contains(uriString)

    fun markOesActive(uriString: String, active: Boolean) {
        if (active) activeOesUris.add(uriString) else activeOesUris.remove(uriString)
    }

    fun isOesActive(uriString: String): Boolean = activeOesUris.contains(uriString)

    fun setHardwareAccelerationEnabled(enabled: Boolean) {
        _hardwareAccelerationEnabled.value = enabled
        updateTelemetrySnapshot(
            activeLayers = _telemetry.value.activeLayerCount,
            culledLayers = _telemetry.value.culledLayerCount,
            buildTimeMs = _telemetry.value.lastFrameBuildMs,
            forceEmit = true
        )
    }

    fun setPreviewRenderScale(scale: PreviewRenderScale) {
        _previewRenderScale.value = scale
        updateTelemetrySnapshot(
            activeLayers = _telemetry.value.activeLayerCount,
            culledLayers = _telemetry.value.culledLayerCount,
            buildTimeMs = _telemetry.value.lastFrameBuildMs,
            forceEmit = true
        )
    }

    fun cyclePreviewRenderScale(): PreviewRenderScale {
        val next = _previewRenderScale.value.next()
        setPreviewRenderScale(next)
        return next
    }

    fun markGlSurfaceState(attached: Boolean) {
        glSurfaceAttached = attached
        updateTelemetrySnapshot(
            activeLayers = _telemetry.value.activeLayerCount,
            culledLayers = _telemetry.value.culledLayerCount,
            buildTimeMs = _telemetry.value.lastFrameBuildMs,
            forceEmit = true
        )
    }

    fun reportGpuFrameDrawn(gpuDrawMs: Float) {
        lastGpuDrawTimeMs = gpuDrawMs
        updateTelemetrySnapshot(
            activeLayers = _telemetry.value.activeLayerCount,
            culledLayers = _telemetry.value.culledLayerCount,
            buildTimeMs = _telemetry.value.lastFrameBuildMs,
            forceEmit = false
        )
    }

    fun getCachedColorFilterEntry(settings: ColorGradingSettings): Pair<ColorFilter, FloatArray> {
        val cached = colorFilterCache.get(settings)
        if (cached != null) {
            return cached.colorFilter to cached.matrixValues
        }
        val cm = ColorGradingCompositor.createColorMatrix(settings)
        val filter = ColorFilter.colorMatrix(cm)
        val values = cm.values.copyOf()
        colorFilterCache.put(settings, CachedColorMatrixEntry(filter, values))
        return filter to values
    }

    /**
     * Evaluates the entire timeline at [currentTimeMs] into an immutable [RenderFramePlan],
     * culling invisible/off-range/zero-opacity layers and resolving speed-ramped source timestamps.
     */
    fun buildFramePlan(
        project: Project,
        currentTimeMs: Long,
        selectedClipId: String? = null,
        cachedTransformLookup: ((String) -> TransformState?)? = null
    ): RenderFramePlan {
        val tStartNs = System.nanoTime()
        val scale = _previewRenderScale.value
        val activeCamera = KeyframeEvaluator.evaluateActiveCameraTransform(project, currentTimeMs)

        var culledCount = 0
        var encounteredComposeOnlyLayer = false
        val layerPlans = mutableListOf<RenderLayerPlan>()

        data class IndexedRenderClip(
            val clip: ClipItem,
            val trackWeight: Int,
            val trackIndex: Int,
            val clipIndex: Int
        )

        val candidateClips = mutableListOf<IndexedRenderClip>()
        project.tracks.forEachIndexed { trackIdx, track ->
            if (!track.isVisible) {
                culledCount += track.clips.size
                return@forEachIndexed
            }
            val trackWeight = when (track.type) {
                com.example.model.TrackType.MAIN_VIDEO -> 0
                com.example.model.TrackType.OVERLAY -> 1
                com.example.model.TrackType.TEXT_STICKER -> 2
                com.example.model.TrackType.EFFECTS -> 3
                com.example.model.TrackType.AUDIO -> 4
            }
            track.clips.forEachIndexed { clipIdx, clip ->
                candidateClips.add(
                    IndexedRenderClip(
                        clip = clip,
                        trackWeight = trackWeight,
                        trackIndex = trackIdx,
                        clipIndex = clipIdx
                    )
                )
            }
        }
        val orderedCandidates = candidateClips.sortedWith(
            compareBy<IndexedRenderClip> { it.clip.zOrder }
                .thenBy { it.trackWeight }
                .thenBy { it.trackIndex }
                .thenBy { it.clipIndex }
        )

        for (entry in orderedCandidates) {
            val clip = entry.clip
            if (clip.type == ClipType.CAMERA) {
                culledCount++
                continue
            }
            if (currentTimeMs < clip.startTimeMs || currentTimeMs > clip.endTimeMs) {
                culledCount++
                continue
            }

            val transform = cachedTransformLookup?.invoke(clip.id)
                ?: KeyframeEvaluator.evaluateClipWorldTransform(
                    clip = clip,
                    project = project,
                    currentTimeMs = currentTimeMs
                )

            val isSelected = clip.id == selectedClipId
            val activeTr = KeyframeEvaluator.evaluateInTransition(clip, currentTimeMs)
            val trType = activeTr?.first ?: TransitionType.NONE
            val trProg = activeTr?.second ?: 1f

            val trAlpha = when (trType) {
                TransitionType.CROSS_FADE -> trProg
                TransitionType.WHIP_PAN -> (trProg * 1.4f).coerceIn(0.25f, 1f)
                else -> 1f
            }
            val effAlpha = (transform.opacity * trAlpha).coerceIn(0f, 1f)

            // Alpha culling: skip completely transparent non-selected non-null layers
            if (effAlpha <= 0.004f && !isSelected && clip.type != ClipType.NULL_OBJECT) {
                culledCount++
                continue
            }

            val trOffsetXRatio = when (trType) {
                TransitionType.SLIDE_LEFT -> (1f - trProg)
                TransitionType.SLIDE_RIGHT -> -(1f - trProg)
                TransitionType.WHIP_PAN -> (1f - trProg) * 1.2f
                else -> 0f
            }
            val trOffsetYRatio = when (trType) {
                TransitionType.SLIDE_UP -> (1f - trProg)
                else -> 0f
            }
            val trScale = when (trType) {
                TransitionType.ZOOM_IN -> 0.45f + 0.55f * trProg
                TransitionType.ZOOM_OUT -> 1.55f - 0.55f * trProg
                else -> 1f
            }
            val wipeFraction = if (trType == TransitionType.WIPE_RIGHT) {
                trProg.coerceIn(0.02f, 1f)
            } else 1f

            val clipGrading = if (clip.colorGrading != defaultGrading) {
                clip.colorGrading
            } else {
                project.masterColorGrading
            }
            val (colorFilter, matrixVals) = getCachedColorFilterEntry(clipGrading)

            val (velDx, velDy) = KeyframeEvaluator.evaluateClipVelocityDelta(clip, project, currentTimeMs)
            val sourceTimeMs = KeyframeEvaluator.mapTimelineToSourceTimeMs(clip, currentTimeMs)

            // Contiguous bottom layers (VIDEO_SAMPLE, COLOR_BG, LIGHT) without masks/effects/motion-blur
            // can execute purely on the GLES20 surface pass while preserving exact z-order.
            val eligibleForGl = !encounteredComposeOnlyLayer &&
                _hardwareAccelerationEnabled.value &&
                glSurfaceAttached &&
                (clip.type == ClipType.VIDEO_SAMPLE || clip.type == ClipType.COLOR_BG || clip.type == ClipType.LIGHT) &&
                clip.masks.isEmpty() &&
                clip.effects.none { it.isEnabled } &&
                !(clip.motionBlur.enabled && (abs(velDx) > 0.4f || abs(velDy) > 0.4f))

            if (!eligibleForGl) {
                encounteredComposeOnlyLayer = true
            }

            val zScale = KeyframeEvaluator.perspectiveScaleForZ(transform.positionZ)
            layerPlans.add(
                RenderLayerPlan(
                    clip = clip,
                    isSelected = isSelected,
                    worldTransform = transform,
                    effectiveAlpha = effAlpha,
                    effectiveScaleX = transform.scaleX * trScale * zScale,
                    effectiveScaleY = transform.scaleY * trScale * zScale,
                    colorGrading = clipGrading,
                    colorFilter = colorFilter,
                    colorMatrixValues = matrixVals,
                    transitionType = trType,
                    transitionProgress = trProg,
                    wipeFraction = wipeFraction,
                    transitionOffsetXRatio = trOffsetXRatio,
                    transitionOffsetYRatio = trOffsetYRatio,
                    motionBlurVelDx = velDx,
                    motionBlurVelDy = velDy,
                    sourceTimeMs = sourceTimeMs,
                    isRenderableByGlBasePass = eligibleForGl
                )
            )
        }

        val buildMs = ((System.nanoTime() - tStartNs) / 1_000_000.0).toFloat()
        updateTelemetrySnapshot(
            activeLayers = layerPlans.size,
            culledLayers = culledCount,
            buildTimeMs = buildMs,
            forceEmit = false
        )

        return RenderFramePlan(
            timeMs = currentTimeMs,
            projectId = project.id,
            previewScale = scale,
            activeCamera = activeCamera,
            layers = layerPlans,
            culledCount = culledCount,
            buildTimeMs = buildMs
        )
    }

    /**
     * Resolves a preview-scaled ImageBitmap for a clip from GpuTexturePool or resource cache.
     */
    fun getFrameImageBitmapForClip(
        clip: ClipItem,
        sourceTimeMs: Long,
        useProxies: Boolean,
        previewScale: PreviewRenderScale,
        resourceBitmaps: Map<Int, ImageBitmap>
    ): ImageBitmap? {
        val preferredUri = if (useProxies && clip.proxyStatus == ProxyStatus.READY && !clip.proxyUri.isNullOrBlank()) {
            clip.proxyUri
        } else {
            clip.mediaUri
        }
        if (!preferredUri.isNullOrBlank()) {
            val intervalMs = GpuTexturePool.getCachedClipFrameIntervalMs(preferredUri).coerceAtLeast(8L)
            val bucket = (sourceTimeMs / intervalMs) * intervalMs
            val maxEdge = if (useProxies && clip.proxyStatus == ProxyStatus.READY) {
                minOf(720, previewScale.maxEdgePx)
            } else {
                previewScale.maxEdgePx
            }
            val best = GpuTexturePool.getBestCachedPreviewFrame(
                uriString = preferredUri,
                timeBucketMs = bucket,
                maxEdgePx = maxEdge,
                sourceTimeMs = sourceTimeMs
            )
            if (best != null && !best.second.isRecycled) {
                val cacheKey = "${preferredUri}@${best.first}@$maxEdge"
                return synchronized(decodedResourceImageCache) {
                    decodedResourceImageCache.get(cacheKey)
                        ?: best.second.asImageBitmap().also { decodedResourceImageCache.put(cacheKey, it) }
                }
            }
        }
        return clip.assetResId?.let { resourceBitmaps[it] }
    }

    /**
     * Decodes/streams visible clip frames and 3D texture URIs on Dispatchers.IO into GpuTexturePool.
     * Returns only the count of newly decoded frames/sequences so Compose only invalidates when new data lands.
     */
    suspend fun preloadFramesForPlan(
        context: Context,
        plan: RenderFramePlan,
        useProxies: Boolean,
        isPlaying: Boolean = false
    ): Int = withContext(Dispatchers.IO) {
        var newlyLoadedCount = 0
        val appCtx = context.applicationContext
        val scale = plan.previewScale
        for (layer in plan.layers) {
            val clip = layer.clip
            val targetUri = if (useProxies && clip.proxyStatus == ProxyStatus.READY && !clip.proxyUri.isNullOrBlank()) {
                clip.proxyUri
            } else {
                clip.mediaUri
            }
            if (!targetUri.isNullOrBlank()) {
                val likelyVideoHint = clip.type == ClipType.VIDEO_SAMPLE &&
                    clip.colorHex != 0x00000000L &&
                    !targetUri.contains("/images/")
                val isVid = clip.type == ClipType.VIDEO_SAMPLE &&
                    DeviceMediaScanner.isVideoUri(appCtx, targetUri, isVideoHint = likelyVideoHint)
                val isGif = !isVid && DeviceMediaScanner.isGifUri(appCtx, targetUri)

                // Zero-copy OES path handles forward base-pass videos directly on GL hardware without CPU readback.
                val handledByOes = layer.isRenderableByGlBasePass &&
                    isVid &&
                    !clip.isReversed &&
                    clip.speedRampPoints.isEmpty() &&
                    !isOesFailed(targetUri)

                if (handledByOes) {
                    // OES MediaPlayer handles both paused frame-0 and active continuous playback directly on GL hardware;
                    // probe lightweight container FPS without allocating a competing SequentialVideoDecoder MediaCodec.
                    GpuTexturePool.getClipMaxFps(appCtx, targetUri, isVideoHint = true)
                    continue
                }

                val effectiveScale = if (isVid && isPlaying && scale.maxEdgePx > PreviewRenderScale.HALF.maxEdgePx) {
                    PreviewRenderScale.HALF
                } else {
                    scale
                }
                val maxEdge = if (useProxies && clip.proxyStatus == ProxyStatus.READY) {
                    minOf(720, effectiveScale.maxEdgePx)
                } else {
                    effectiveScale.maxEdgePx
                }
                val intervalMs = if (isVid || isGif) {
                    GpuTexturePool.getClipFrameIntervalMs(appCtx, targetUri, isVid).coerceAtLeast(8L)
                } else {
                    0L
                }
                val bucket = if (isVid || isGif) {
                    (layer.sourceTimeMs / intervalMs.coerceAtLeast(8L)) * intervalMs.coerceAtLeast(8L)
                } else {
                    0L
                }

                val alreadyCached = GpuTexturePool.getCachedPreviewFrame(targetUri, bucket, maxEdge) != null ||
                    (isGif && com.example.engine.GifFrameDecoder.getCachedFrameAt(targetUri, maxEdge, layer.sourceTimeMs) != null)
                if (alreadyCached) {
                    continue
                }

                val bmp = GpuTexturePool.decodeOrFetchPreviewFrame(
                    context = appCtx,
                    uriString = targetUri,
                    isVideoHint = isVid,
                    sourceTimeMs = layer.sourceTimeMs,
                    previewScale = effectiveScale,
                    frameBucketMs = intervalMs
                )
                if (bmp != null && !bmp.isRecycled) {
                    val key = GpuTexturePool.cacheKey(targetUri, bucket, maxEdge)
                    synchronized(decodedResourceImageCache) {
                        decodedResourceImageCache.put(key, bmp.asImageBitmap())
                    }
                    newlyLoadedCount++
                }
            }
            val modelTexUri = clip.model3dConfig?.imageUri
            if (!modelTexUri.isNullOrBlank()) {
                val cachedTex = GpuTexturePool.getCachedPreviewFrame(modelTexUri, 0L, scale.maxEdgePx)
                if (cachedTex == null) {
                    val bmp = GpuTexturePool.decodeOrFetchPreviewFrame(
                        context = appCtx,
                        uriString = modelTexUri,
                        isVideoHint = false,
                        sourceTimeMs = 0L,
                        previewScale = scale
                    )
                    if (bmp != null && !bmp.isRecycled) {
                        val key = GpuTexturePool.cacheKey(modelTexUri, 0L, scale.maxEdgePx)
                        synchronized(decodedResourceImageCache) {
                            decodedResourceImageCache.put(key, bmp.asImageBitmap())
                        }
                        newlyLoadedCount++
                    }
                }
            }
        }
        updateTelemetrySnapshot(
            activeLayers = plan.layers.size,
            culledLayers = plan.culledCount,
            buildTimeMs = plan.buildTimeMs,
            forceEmit = false
        )
        newlyLoadedCount
    }

    fun getCachedTextureImageBitmap(uriString: String, previewScale: PreviewRenderScale): ImageBitmap? {
        val key = GpuTexturePool.cacheKey(uriString, 0L, previewScale.maxEdgePx)
        return synchronized(decodedResourceImageCache) { decodedResourceImageCache.get(key) }
    }

    fun decodeResourceScaled(
        context: Context,
        resId: Int,
        previewScale: PreviewRenderScale
    ): ImageBitmap? {
        val key = "res:$resId@${previewScale.maxEdgePx}"
        synchronized(decodedResourceImageCache) { decodedResourceImageCache.get(key) }?.let { return it }
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeResource(context.resources, resId, bounds)
            var sampleSize = 1
            while ((bounds.outWidth / sampleSize) > previewScale.maxEdgePx * 2 ||
                (bounds.outHeight / sampleSize) > previewScale.maxEdgePx * 2
            ) {
                sampleSize *= 2
            }
            val opts = DeviceMediaScanner.transparentBitmapOptions(sampleSize)
            BitmapFactory.decodeResource(context.resources, resId, opts)?.asImageBitmap()?.also {
                synchronized(decodedResourceImageCache) { decodedResourceImageCache.put(key, it) }
            }
        }.getOrNull()
    }

    private fun updateTelemetrySnapshot(
        activeLayers: Int,
        culledLayers: Int,
        buildTimeMs: Float,
        forceEmit: Boolean = false
    ) {
        val resolvedBackend = when {
            !_hardwareAccelerationEnabled.value -> HardwareBackend.SOFTWARE_COMPAT
            glSurfaceAttached -> HardwareBackend.GLES20_GPU
            else -> HardwareBackend.RENDER_NODE_HW
        }
        if (_backend.value != resolvedBackend) {
            _backend.value = resolvedBackend
        }
        val prev = _telemetry.value
        val nowNs = System.nanoTime()
        val structuralChange = prev.backend != resolvedBackend ||
            prev.isHardwareAccelerated != _hardwareAccelerationEnabled.value ||
            prev.previewScale != _previewRenderScale.value ||
            prev.activeLayerCount != activeLayers
        if (!forceEmit && !structuralChange && (nowNs - lastTelemetryEmitNs) < 450_000_000L) {
            return
        }
        lastTelemetryEmitNs = nowNs

        val totalFrameCostMs = (buildTimeMs + lastGpuDrawTimeMs).coerceAtLeast(0.5f)
        val estFps = (1000f / totalFrameCostMs).coerceIn(1f, 120f)
        _telemetry.value = PipelineTelemetry(
            backend = resolvedBackend,
            isHardwareAccelerated = _hardwareAccelerationEnabled.value,
            previewScale = _previewRenderScale.value,
            activeLayerCount = activeLayers,
            culledLayerCount = culledLayers,
            gpuTextureCount = GpuTexturePool.activeGlTextureCount(),
            framePoolHits = GpuTexturePool.hits.get(),
            framePoolMisses = GpuTexturePool.misses.get(),
            lastFrameBuildMs = buildTimeMs,
            lastGpuDrawMs = lastGpuDrawTimeMs,
            estimatedFps = estFps,
            textureMemoryKb = GpuTexturePool.estimatedMemoryKb(),
            hardwareVideoFramesDecoded = GpuTexturePool.decodedVideoFrames.get()
        )
    }

    fun release() {
        synchronized(decodedResourceImageCache) { decodedResourceImageCache.evictAll() }
        colorFilterCache.evictAll()
    }
}
