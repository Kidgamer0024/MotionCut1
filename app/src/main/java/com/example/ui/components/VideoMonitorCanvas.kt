package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.DeviceMediaScanner
import com.example.engine.EffectRenderer
import com.example.engine.KeyframeEvaluator
import com.example.engine.MaskCompositor
import com.example.engine.Mesh3DParser
import com.example.engine.Mesh3DRenderer.drawModel3D
import com.example.engine.gpu.GLTextureView
import com.example.engine.gpu.GpuTexturePool
import com.example.engine.gpu.GpuTimelineRenderer
import com.example.engine.gpu.HardwareBackend
import com.example.engine.gpu.HardwareRenderPipeline
import com.example.engine.gpu.PipelineTelemetry
import com.example.engine.gpu.PreviewRenderScale
import com.example.model.ClipBlendMode
import com.example.model.ClipItem
import com.example.model.ClipType
import com.example.model.LightConfig
import com.example.model.LightType
import com.example.model.MaskShapeType
import com.example.model.NullConfig
import com.example.model.NullMarkerStyle
import com.example.model.Project
import com.example.model.ProxyStatus
import com.example.model.StickerConfig
import com.example.model.TransformState
import com.example.ui.theme.studioPalette
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

@Composable
fun VideoMonitorCanvas(
    project: Project,
    currentTimeMs: Long = 0L,
    currentTimeMsFlow: StateFlow<Long>? = null,
    selectedClipId: String?,
    isPlaying: Boolean,
    showScopes: Boolean,
    onTogglePlay: () -> Unit,
    onStepFrame: (Boolean) -> Unit,
    onToggleScopes: () -> Unit,
    onUpdateClipTransform: (String, Float, Float, Float, Float) -> Unit,
    useProxies: Boolean = false,
    ramPreviewEnabled: Boolean = false,
    renderPipeline: HardwareRenderPipeline? = null,
    hardwareAccelerationEnabled: Boolean = true,
    previewRenderScale: PreviewRenderScale = PreviewRenderScale.FULL,
    playbackSpeed: Float = 1.0f,
    pipelineTelemetry: PipelineTelemetry? = null,
    cachedTransformLookup: ((String) -> TransformState?)? = null,
    ramTransformLookup: ((Long, String) -> TransformState?)? = null,
    onCyclePreviewScale: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val palette = studioPalette()
    val context = LocalContext.current
    val textMeasurer = rememberTextMeasurer()
    val activePipeline = renderPipeline ?: remember { HardwareRenderPipeline() }
    val observedBackend by activePipeline.backend.collectAsState()
    val activeBackend = pipelineTelemetry?.backend ?: observedBackend

    val latestFallbackMs by rememberUpdatedState(currentTimeMs)
    val latestUseProxies by rememberUpdatedState(useProxies)
    val currentTimeMsProvider: () -> Long = remember(currentTimeMsFlow) {
        { currentTimeMsFlow?.value ?: latestFallbackMs }
    }
    val lookupTransform: ((Long, String) -> TransformState?)? = remember(
        ramPreviewEnabled,
        ramTransformLookup,
        cachedTransformLookup
    ) {
        if (!ramPreviewEnabled) {
            null
        } else {
            ramTransformLookup ?: cachedTransformLookup?.let { legacy ->
                { _, clipId -> legacy(clipId) }
            }
        }
    }

    val latestProject by rememberUpdatedState(project)
    val latestSelectedClipId by rememberUpdatedState(selectedClipId)
    val latestIsPlaying by rememberUpdatedState(isPlaying)
    val latestPlaybackSpeed by rememberUpdatedState(playbackSpeed)
    val latestLookupTransform by rememberUpdatedState(lookupTransform)
    val latestOnUpdateClipTransform by rememberUpdatedState(onUpdateClipTransform)

    // Bounded TextLayoutResult cache to avoid redundant text measurement at 60fps
    val textLayoutCache = remember { mutableMapOf<String, TextLayoutResult>() }

    // Interactive Pinch-to-Zoom & Pan viewport state (1.0x .. 5.0x)
    var viewportZoom by remember { mutableFloatStateOf(1f) }
    var viewportPan by remember { mutableStateOf(Offset.Zero) }
    var isInspectZoomMode by remember { mutableStateOf(false) }

    val resourceAssetIds = remember(project) {
        project.tracks
            .asSequence()
            .flatMap { it.clips.asSequence() }
            .mapNotNull { it.assetResId }
            .distinct()
            .toList()
    }

    // Resolution-capped drawables via HardwareRenderPipeline (never rebuild on transform-only drags)
    val clipBitmaps = remember(resourceAssetIds, previewRenderScale) {
        val map = mutableMapOf<Int, ImageBitmap>()
        resourceAssetIds.forEach { resId ->
            activePipeline.decodeResourceScaled(context, resId, previewRenderScale)?.let { bmp ->
                map[resId] = bmp
            }
        }
        map
    }

    // Background texture/GIF preloader (runs strictly on IO without cancelling on transform edits)
    var frameRevision by remember { mutableIntStateOf(0) }
    var glPair by remember { mutableStateOf<Pair<GLTextureView, GpuTimelineRenderer>?>(null) }
    var lastGlBasePassEnabled by remember { mutableStateOf<Boolean?>(null) }

    val mediaPreloadSignature = remember(project) {
        buildString {
            project.tracks.forEach { tr ->
                append(tr.id).append(':').append(tr.isVisible).append('|')
                if (tr.isVisible) {
                    tr.clips.forEach { c ->
                        append(c.id).append(':')
                            .append(c.type.ordinal).append(':')
                            .append(c.zOrder).append(':')
                            .append(c.startTimeMs).append(':')
                            .append(c.durationMs).append(':')
                            .append(c.speed).append(':')
                            .append(c.isReversed).append(':')
                            .append(c.mediaUri.orEmpty()).append(':')
                            .append(c.proxyUri.orEmpty()).append(':')
                            .append(c.proxyStatus.ordinal).append(':')
                            .append(c.model3dConfig?.imageUri.orEmpty()).append(';')
                    }
                }
            }
        }
    }

    val hasPreloadableMedia = remember(mediaPreloadSignature) {
        project.tracks.any { track ->
            track.isVisible && track.clips.any { c ->
                !c.mediaUri.isNullOrBlank() || !c.model3dConfig?.imageUri.isNullOrBlank()
            }
        }
    }

    // Synchronously push transform/project changes to GL on UI commit (never cancelled by LaunchedEffect)
    SideEffect {
        val pair = glPair
        if (pair != null && hardwareAccelerationEnabled) {
            val (glView, renderer) = pair
            val tMs = currentTimeMsProvider()
            val curPlan = activePipeline.buildFramePlan(
                project = project,
                currentTimeMs = tMs,
                selectedClipId = selectedClipId,
                cachedTransformLookup = if (lookupTransform != null) { cid -> lookupTransform(tMs, cid) } else null
            )
            val composeOwnsBasePass = canComposeRenderBasePass(
                isPlaying = isPlaying,
                framePlan = curPlan,
                activePipeline = activePipeline,
                useProxies = useProxies,
                previewScale = previewRenderScale,
                clipBitmaps = clipBitmaps
            )
            val needsGlBasePass = !composeOwnsBasePass
            renderer.submitLiveScene(
                project = project,
                selectedClipId = selectedClipId,
                isPlaying = isPlaying,
                playbackSpeed = playbackSpeed,
                cachedTransformLookup = lookupTransform,
                renderGlBasePass = needsGlBasePass
            )
            if (needsGlBasePass || lastGlBasePassEnabled != false) {
                glView.requestRenderIfIdle()
            }
            lastGlBasePassEnabled = needsGlBasePass
        } else {
            lastGlBasePassEnabled = null
        }
    }

    LaunchedEffect(
        activePipeline,
        mediaPreloadSignature,
        previewRenderScale,
        hardwareAccelerationEnabled,
        useProxies,
        isPlaying,
        hasPreloadableMedia,
        glPair
    ) {
        val preloadAt: suspend (Long) -> Unit = { tMs ->
            val proj = latestProject
            val selId = latestSelectedClipId
            val lookup = latestLookupTransform
            val plan = activePipeline.buildFramePlan(
                project = proj,
                currentTimeMs = tMs,
                selectedClipId = selId,
                cachedTransformLookup = if (lookup != null) { cid -> lookup(tMs, cid) } else null
            )
            if (hasPreloadableMedia) {
                val loaded = activePipeline.preloadFramesForPlan(
                    context = context,
                    plan = plan,
                    useProxies = latestUseProxies,
                    isPlaying = latestIsPlaying
                )
                if (loaded > 0) {
                    glPair?.first?.requestRenderIfIdle()
                    frameRevision++
                }
            }
        }

        if (isPlaying) {
            preloadAt(currentTimeMsProvider())
            if (hasPreloadableMedia) {
                // Warm-decode any animated GIFs in the project on IO once so VSync GL never pops blank
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    val scale = activePipeline.previewRenderScale.value
                    val proj = latestProject
                    for (track in proj.tracks) {
                        if (!track.isVisible) continue
                        for (clip in track.clips) {
                            val u = if (latestUseProxies && clip.proxyStatus == ProxyStatus.READY && !clip.proxyUri.isNullOrBlank()) {
                                clip.proxyUri
                            } else {
                                clip.mediaUri
                            }
                            if (!u.isNullOrBlank() && DeviceMediaScanner.isGifUri(context, u)) {
                                GpuTexturePool.decodeOrFetchPreviewFrame(
                                    context = context.applicationContext,
                                    uriString = u,
                                    isVideoHint = false,
                                    sourceTimeMs = 0L,
                                    previewScale = scale
                                )
                            }
                        }
                    }
                }
                glPair?.first?.requestRenderIfIdle()
                // Periodically preload newly entered non-OES clips without triggering Compose recomposition
                while (true) {
                    delay(120L)
                    val tNow = currentTimeMsProvider()
                    val proj = latestProject
                    val selId = latestSelectedClipId
                    val lookup = latestLookupTransform
                    val planNow = activePipeline.buildFramePlan(
                        project = proj,
                        currentTimeMs = tNow,
                        selectedClipId = selId,
                        cachedTransformLookup = if (lookup != null) { cid -> lookup(tNow, cid) } else null
                    )
                    val loaded = activePipeline.preloadFramesForPlan(
                        context = context,
                        plan = planNow,
                        useProxies = latestUseProxies,
                        isPlaying = true
                    )
                    if (loaded > 0) {
                        glPair?.first?.requestRenderIfIdle()
                        frameRevision++
                    }
                }
            }
        } else {
            if (currentTimeMsFlow != null) {
                currentTimeMsFlow.collect { tMs ->
                    val proj = latestProject
                    val selId = latestSelectedClipId
                    val lookup = latestLookupTransform
                    val plan = activePipeline.buildFramePlan(
                        project = proj,
                        currentTimeMs = tMs,
                        selectedClipId = selId,
                        cachedTransformLookup = if (lookup != null) { cid -> lookup(tMs, cid) } else null
                    )
                    val composeOwnsBasePass = canComposeRenderBasePass(
                        isPlaying = false,
                        framePlan = plan,
                        activePipeline = activePipeline,
                        useProxies = latestUseProxies,
                        previewScale = previewRenderScale,
                        clipBitmaps = clipBitmaps
                    )
                    val needsGlBasePass = !composeOwnsBasePass
                    glPair?.let { (glView, renderer) ->
                        renderer.submitFramePlan(
                            plan = plan,
                            isPlaying = false,
                            playbackSpeed = latestPlaybackSpeed,
                            project = proj,
                            selectedClipId = selId,
                            cachedTransformLookup = lookup,
                            renderGlBasePass = needsGlBasePass
                        )
                        if (needsGlBasePass || lastGlBasePassEnabled != false) {
                            glView.requestRenderIfIdle()
                        }
                        lastGlBasePassEnabled = needsGlBasePass
                    }
                    if (hasPreloadableMedia) {
                        val loaded = activePipeline.preloadFramesForPlan(
                            context = context,
                            plan = plan,
                            useProxies = latestUseProxies,
                            isPlaying = false
                        )
                        if (loaded > 0) {
                            val composeOwnsAfterLoad = canComposeRenderBasePass(
                                isPlaying = false,
                                framePlan = plan,
                                activePipeline = activePipeline,
                                useProxies = latestUseProxies,
                                previewScale = previewRenderScale,
                                clipBitmaps = clipBitmaps
                            )
                            val needsGlAfterLoad = !composeOwnsAfterLoad
                            glPair?.let { (glView, renderer) ->
                                renderer.submitFramePlan(
                                    plan = plan,
                                    isPlaying = false,
                                    playbackSpeed = latestPlaybackSpeed,
                                    project = proj,
                                    selectedClipId = selId,
                                    cachedTransformLookup = lookup,
                                    renderGlBasePass = needsGlAfterLoad
                                )
                                glView.requestRenderIfIdle()
                                lastGlBasePassEnabled = needsGlAfterLoad
                            }
                            frameRevision++
                        }
                    }
                }
            } else {
                preloadAt(currentTimeMs)
            }
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .background(palette.darkBg)
            .border(1.dp, palette.border)
            .clipToBounds(),
        contentAlignment = Alignment.Center
    ) {
        val containerAspectRatio = maxWidth / maxHeight
        val projectRatio = project.aspectRatio.ratioFloat

        Box(
            modifier = Modifier
                .aspectRatio(projectRatio, matchHeightConstraintsFirst = (projectRatio < containerAspectRatio))
                .graphicsLayer {
                    scaleX = viewportZoom
                    scaleY = viewportZoom
                    translationX = viewportPan.x
                    translationY = viewportPan.y
                }
                .clip(RoundedCornerShape(4.dp))
                .background(Color.Black)
                .pointerInput(selectedClipId, isInspectZoomMode) {
                    detectTransformGestures { _, pan, zoom, rotation ->
                        if (isInspectZoomMode || selectedClipId == null) {
                            val nextZoom = (viewportZoom * zoom).coerceIn(1f, 5f)
                            viewportZoom = nextZoom
                            viewportPan = if (nextZoom > 1.02f) {
                                viewportPan + pan
                            } else {
                                Offset.Zero
                            }
                        } else {
                            val (localDx, localDy) = mapViewportPanToClipLocalDelta(
                                project = latestProject,
                                clipId = selectedClipId,
                                currentTimeMs = currentTimeMsProvider(),
                                panX = pan.x,
                                panY = pan.y
                            )
                            latestOnUpdateClipTransform(
                                selectedClipId,
                                localDx,
                                localDy,
                                zoom,
                                rotation
                            )
                        }
                    }
                }
                .testTag("video_monitor_viewport")
        ) {
            // 0. Cached transparency checkerboard & safety margins behind GL & Compose layers
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithCache {
                        val canvasW = size.width
                        val canvasH = size.height
                        val checkSize = 12.dp.toPx()
                        val cols = (canvasW / checkSize).toInt() + 1
                        val rows = (canvasH / checkSize).toInt() + 1
                        val lightCheckerPath = Path().apply {
                            for (r in 0 until rows) {
                                for (c in 0 until cols) {
                                    if (((r + c) % 2) == 0) {
                                        addRect(
                                            Rect(
                                                c * checkSize,
                                                r * checkSize,
                                                (c + 1) * checkSize,
                                                (r + 1) * checkSize
                                            )
                                        )
                                    }
                                }
                            }
                        }
                        onDrawBehind {
                            drawRect(color = Color(0xFF0A0A0A))
                            drawPath(lightCheckerPath, color = Color(0xFF141414))
                            drawRect(
                                color = Color(0x15FFFFFF),
                                topLeft = Offset(canvasW * 0.05f, canvasH * 0.05f),
                                size = Size(canvasW * 0.90f, canvasH * 0.90f),
                                style = Stroke(width = 1f)
                            )
                            drawRect(
                                color = Color(0x10FFFFFF),
                                topLeft = Offset(canvasW * 0.10f, canvasH * 0.10f),
                                size = Size(canvasW * 0.80f, canvasH * 0.80f),
                                style = Stroke(width = 1f)
                            )
                        }
                    }
            )

            LaunchedEffect(glPair, isPlaying, hardwareAccelerationEnabled) {
                glPair?.first?.setContinuousRender(isPlaying && hardwareAccelerationEnabled)
            }
            if (hardwareAccelerationEnabled) {
                AndroidView(
                    factory = { ctx ->
                        val glView = GLTextureView(ctx)
                        val renderer = GpuTimelineRenderer(
                            context = ctx,
                            pipeline = activePipeline,
                            useProxiesProvider = { latestUseProxies },
                            onRequestRender = { glView.requestRenderIfIdle() },
                            currentTimeMsProvider = currentTimeMsProvider
                        ).also { r ->
                            val tMs = currentTimeMsProvider()
                            val initPlan = activePipeline.buildFramePlan(
                                project = project,
                                currentTimeMs = tMs,
                                selectedClipId = selectedClipId,
                                cachedTransformLookup = if (lookupTransform != null) { cid -> lookupTransform(tMs, cid) } else null
                            )
                            val composeOwnsBasePass = canComposeRenderBasePass(
                                isPlaying = isPlaying,
                                framePlan = initPlan,
                                activePipeline = activePipeline,
                                useProxies = useProxies,
                                previewScale = previewRenderScale,
                                clipBitmaps = clipBitmaps
                            )
                            r.submitFramePlan(
                                plan = initPlan,
                                isPlaying = isPlaying,
                                playbackSpeed = playbackSpeed,
                                project = project,
                                selectedClipId = selectedClipId,
                                cachedTransformLookup = lookupTransform,
                                renderGlBasePass = !composeOwnsBasePass
                            )
                        }
                        glView.setRenderer(renderer)
                        glView.setContinuousRender(isPlaying)
                        glPair = glView to renderer
                        glView
                    },
                    update = { _ ->
                        // Synchronous live scene sync handled via SideEffect + Choreographer VSync
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("gpu_gl_surface_view")
                )
            }
            DisposableEffect(hardwareAccelerationEnabled) {
                onDispose {
                    glPair?.let { (glView, renderer) ->
                        glView.setContinuousRender(false)
                        glView.queueEvent { renderer.releaseOnGlThread() }
                        glView.shutdown()
                    }
                    glPair = null
                }
            }

            // Isolated Compose overlay Canvas (zero recomposition & zero Main-Thread GL-layer work during playback)
            val canvasTimeState = remember(currentTimeMsFlow) {
                mutableLongStateOf(currentTimeMsProvider())
            }
            val hasComposeOnlyLayers = remember(project) {
                var needsCompose = false
                for (track in project.tracks) {
                    if (!track.isVisible) continue
                    for (clip in track.clips) {
                        if (clip.type == ClipType.CAMERA) continue
                        val isGlType = clip.type == ClipType.VIDEO_SAMPLE ||
                            clip.type == ClipType.COLOR_BG ||
                            clip.type == ClipType.LIGHT
                        if (!isGlType || clip.masks.isNotEmpty() || clip.effects.any { it.isEnabled } || clip.motionBlur.enabled) {
                            needsCompose = true
                            break
                        }
                    }
                    if (needsCompose) break
                }
                needsCompose
            }
            val allGlCompatible = remember(project, selectedClipId, hardwareAccelerationEnabled, activeBackend, isPlaying, hasComposeOnlyLayers) {
                hardwareAccelerationEnabled &&
                    activeBackend == HardwareBackend.GLES20_GPU &&
                    isPlaying &&
                    !hasComposeOnlyLayers &&
                    selectedClipId == null
            }
            val selectedClipObj = remember(project, selectedClipId) {
                selectedClipId?.let { project.findClip(it) }
            }
            val selectionHudStaticDuringPlay = remember(project, selectedClipObj, hardwareAccelerationEnabled, activeBackend, isPlaying, hasComposeOnlyLayers) {
                if (!hardwareAccelerationEnabled || activeBackend != HardwareBackend.GLES20_GPU || !isPlaying || hasComposeOnlyLayers || selectedClipObj == null) {
                    false
                } else {
                    val camStatic = project.tracks.none { tr ->
                        tr.isVisible && tr.clips.any { it.type == ClipType.CAMERA && it.keyframeTracks.isNotEmpty() }
                    }
                    camStatic &&
                        selectedClipObj.keyframeTracks.isEmpty() &&
                        selectedClipObj.parentClipId == null &&
                        (selectedClipObj.inTransition == null || selectedClipObj.inTransition.type == com.example.model.TransitionType.NONE)
                }
            }

            if (currentTimeMsFlow != null) {
                LaunchedEffect(currentTimeMsFlow, allGlCompatible, selectionHudStaticDuringPlay) {
                    if (!allGlCompatible && !selectionHudStaticDuringPlay) {
                        currentTimeMsFlow.collect { canvasTimeState.longValue = it }
                    }
                }
            } else {
                canvasTimeState.longValue = currentTimeMs
            }

            if (!allGlCompatible) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    @Suppress("UNUSED_VARIABLE")
                    val rev = frameRevision
                    val drawTimeMs = if (selectionHudStaticDuringPlay) {
                        selectedClipObj?.startTimeMs ?: 0L
                    } else {
                        canvasTimeState.longValue
                    }
                    val framePlan = activePipeline.buildFramePlan(
                        project = project,
                        currentTimeMs = drawTimeMs,
                        selectedClipId = selectedClipId,
                        cachedTransformLookup = if (lookupTransform != null) { cid -> lookupTransform(drawTimeMs, cid) } else null
                    )
                    val canvasW = size.width
                    val canvasH = size.height

                    val composeOwnsBasePass = canComposeRenderBasePass(
                        isPlaying = isPlaying,
                        framePlan = framePlan,
                        activePipeline = activePipeline,
                        useProxies = useProxies,
                        previewScale = previewRenderScale,
                        clipBitmaps = clipBitmaps
                    )
                    val glHandlesBasePass = !composeOwnsBasePass &&
                        hardwareAccelerationEnabled &&
                        activeBackend == HardwareBackend.GLES20_GPU &&
                        framePlan.layers.any { it.isRenderableByGlBasePass }

                    val activeCamera = framePlan.activeCamera

                    fun DrawScope.renderScenePass() {
                        for (layer in framePlan.layers) {
                            val clip = layer.clip
                            val transform = layer.worldTransform
                            val isSelected = layer.isSelected
                            val clipColorFilter = layer.colorFilter
                            val wipeFraction = layer.wipeFraction
                            val effScaleX = layer.effectiveScaleX
                            val effScaleY = layer.effectiveScaleY

                            val centerX = canvasW / 2f + transform.positionX + layer.transitionOffsetXRatio * canvasW
                            val centerY = canvasH / 2f + transform.positionY + layer.transitionOffsetYRatio * canvasH

                            // Draw visual parent link line when parent exists
                            val parentId = clip.parentClipId
                            if (parentId != null) {
                                val parentClip = project.findClip(parentId)
                                val showLine = (parentClip?.nullConfig?.showLinkLines != false) || isSelected || parentId == selectedClipId
                                if (parentClip != null && showLine) {
                                    val parentT = KeyframeEvaluator.evaluateClipWorldTransform(parentClip, project, drawTimeMs)
                                    val px = canvasW / 2f + parentT.positionX
                                    val py = canvasH / 2f + parentT.positionY
                                    drawLine(
                                        color = Color(parentClip.nullConfig?.markerColorHex ?: 0xFFFFFFFF).copy(alpha = 0.65f),
                                        start = Offset(px, py),
                                        end = Offset(centerX, centerY),
                                        strokeWidth = 1.6.dp.toPx(),
                                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                                    )
                                }
                            }

                            val boundsSize = computeClipBounds(
                                clip = clip,
                                currentTimeMs = drawTimeMs,
                                sourceTimeMs = layer.sourceTimeMs,
                                canvasW = canvasW,
                                canvasH = canvasH,
                                clipBitmaps = clipBitmaps,
                                activePipeline = activePipeline,
                                previewScale = previewRenderScale,
                                textMeasurer = textMeasurer,
                                textLayoutCache = textLayoutCache,
                                useProxies = useProxies
                            )
                            val bw = boundsSize.width.coerceAtLeast(16f)
                            val bh = boundsSize.height.coerceAtLeast(16f)

                            val effectiveTransform = transform.copy(
                                opacity = layer.effectiveAlpha
                            )
                            val resolvedBlend = resolveComposeBlendMode(clip)
                            val preferredUri = if (useProxies && !clip.proxyUri.isNullOrBlank()) clip.proxyUri else clip.mediaUri
                            val glTextureReady = if (clip.type == ClipType.VIDEO_SAMPLE && !preferredUri.isNullOrBlank()) {
                                activePipeline.isOesActive(preferredUri) ||
                                    com.example.engine.GifFrameDecoder.getCachedSequence(preferredUri, previewRenderScale.maxEdgePx) != null ||
                                    GpuTexturePool.getCachedPreviewFrame(
                                        uriString = preferredUri,
                                        timeBucketMs = 0L,
                                        maxEdgePx = previewRenderScale.maxEdgePx
                                    ) != null
                            } else {
                                true
                            }
                            val skipDrawBecauseGlRendered = glHandlesBasePass && layer.isRenderableByGlBasePass && glTextureReady

                            // Motion Blur directional ghost passes (Compose pass only when not handled by GL)
                            if (!skipDrawBecauseGlRendered && clip.motionBlur.enabled && (abs(layer.motionBlurVelDx) > 0.4f || abs(layer.motionBlurVelDy) > 0.4f)) {
                                val steps = 3
                                for (step in 1..steps) {
                                    val frac = step.toFloat() / steps.toFloat()
                                    val ghostAlpha = (effectiveTransform.opacity * clip.motionBlur.intensity * 0.24f / step).coerceIn(0f, 0.5f)
                                    val ghostT = effectiveTransform.copy(opacity = ghostAlpha)
                                    translate(
                                        left = centerX - layer.motionBlurVelDx * frac * clip.motionBlur.intensity + transform.pivotX,
                                        top = centerY - layer.motionBlurVelDy * frac * clip.motionBlur.intensity + transform.pivotY
                                    ) {
                                        rotate(degrees = transform.rotation) {
                                            val hasSkew = abs(transform.skewX) > 0.01f || abs(transform.skewY) > 0.01f
                                            if (hasSkew) {
                                                drawContext.canvas.nativeCanvas.save()
                                                drawContext.canvas.nativeCanvas.skew(
                                                    tan(Math.toRadians(transform.skewX.toDouble())).toFloat(),
                                                    tan(Math.toRadians(transform.skewY.toDouble())).toFloat()
                                                )
                                            }
                                            try {
                                                scale(scaleX = effScaleX, scaleY = effScaleY) {
                                                    translate(left = -transform.pivotX, top = -transform.pivotY) {
                                                        clipRect(-bw / 2f, -bh / 2f, -bw / 2f + bw * wipeFraction, bh / 2f) {
                                                            drawClipLayerContent(
                                                                context = context,
                                                                clip = clip,
                                                                currentTimeMs = drawTimeMs,
                                                                sourceTimeMs = layer.sourceTimeMs,
                                                                canvasW = canvasW,
                                                                canvasH = canvasH,
                                                                clipBitmaps = clipBitmaps,
                                                                activePipeline = activePipeline,
                                                                previewScale = previewRenderScale,
                                                                clipColorFilter = clipColorFilter,
                                                                transform = ghostT,
                                                                textMeasurer = textMeasurer,
                                                                textLayoutCache = textLayoutCache,
                                                                useProxies = useProxies
                                                            )
                                                        }
                                                    }
                                                }
                                            } finally {
                                                if (hasSkew) {
                                                    drawContext.canvas.nativeCanvas.restore()
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            // Main layer render with Pivot-anchored rotation/skew/scale + BlendMode layer
                            translate(
                                left = centerX + transform.pivotX,
                                top = centerY + transform.pivotY
                            ) {
                                rotate(degrees = transform.rotation) {
                                    val hasSkew = abs(transform.skewX) > 0.01f || abs(transform.skewY) > 0.01f
                                    if (hasSkew) {
                                        drawContext.canvas.nativeCanvas.save()
                                        drawContext.canvas.nativeCanvas.skew(
                                            tan(Math.toRadians(transform.skewX.toDouble())).toFloat(),
                                            tan(Math.toRadians(transform.skewY.toDouble())).toFloat()
                                        )
                                    }
                                    try {
                                    scale(scaleX = effScaleX, scaleY = effScaleY) {
                                        translate(left = -transform.pivotX, top = -transform.pivotY) {
                                            if (!skipDrawBecauseGlRendered) {
                                                val layerPaint = if (resolvedBlend != BlendMode.SrcOver) {
                                                    Paint().apply { blendMode = resolvedBlend }
                                                } else null
                                                if (layerPaint != null) {
                                                    drawContext.canvas.saveLayer(
                                                        Rect(-bw, -bh, bw, bh),
                                                        layerPaint
                                                    )
                                                }
                                                try {
                                                    val enabledMask = clip.masks.firstOrNull { it.isEnabled }
                                                    if (enabledMask != null) {
                                                        val evaluatedMask = MaskCompositor.evaluateMask(
                                                            mask = enabledMask,
                                                            currentTimeMs = drawTimeMs,
                                                            clipStartTimeMs = clip.startTimeMs,
                                                            clipWidth = bw,
                                                            clipHeight = bh
                                                        )
                                                        val transformedMaskPath = Path().apply {
                                                            addPath(evaluatedMask.path)
                                                            val maskMatrix = androidx.compose.ui.graphics.Matrix()
                                                            maskMatrix.translate(evaluatedMask.positionX, evaluatedMask.positionY)
                                                            maskMatrix.rotateZ(evaluatedMask.rotation)
                                                            transform(maskMatrix)
                                                        }
                                                        val maskedTransform = effectiveTransform.copy(
                                                            opacity = (effectiveTransform.opacity * evaluatedMask.opacity).coerceIn(0f, 1f)
                                                        )

                                                        clipPath(transformedMaskPath) {
                                                            clipRect(-bw / 2f, -bh / 2f, -bw / 2f + bw * wipeFraction, bh / 2f) {
                                                                drawClipLayerContent(
                                                                    context = context,
                                                                    clip = clip,
                                                                    currentTimeMs = drawTimeMs,
                                                                    sourceTimeMs = layer.sourceTimeMs,
                                                                    canvasW = canvasW,
                                                                    canvasH = canvasH,
                                                                    clipBitmaps = clipBitmaps,
                                                                    activePipeline = activePipeline,
                                                                    previewScale = previewRenderScale,
                                                                    clipColorFilter = clipColorFilter,
                                                                    transform = maskedTransform,
                                                                    textMeasurer = textMeasurer,
                                                                    textLayoutCache = textLayoutCache,
                                                                    useProxies = useProxies
                                                                )
                                                                clip.effects.filter { it.isEnabled }.forEach { fx ->
                                                                    EffectRenderer.run {
                                                                        drawEffectOverlay(
                                                                            effect = fx,
                                                                            canvasW = bw,
                                                                            canvasH = bh,
                                                                            currentTimeMs = drawTimeMs
                                                                        )
                                                                    }
                                                                }
                                                            }
                                                        }

                                                        if (evaluatedMask.borderWidthPx > 0.5f) {
                                                            drawPath(
                                                                path = transformedMaskPath,
                                                                color = Color(evaluatedMask.borderColorHex).copy(alpha = evaluatedMask.opacity.coerceIn(0f, 1f)),
                                                                style = Stroke(width = evaluatedMask.borderWidthPx)
                                                            )
                                                        }

                                                        if (isSelected) {
                                                            drawPath(
                                                                path = transformedMaskPath,
                                                                color = palette.accentSecondary,
                                                                style = Stroke(
                                                                    width = 2.dp.toPx(),
                                                                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f)
                                                                )
                                                            )
                                                            if (enabledMask.shapeType == MaskShapeType.FREEFORM_POLYGON) {
                                                                enabledMask.vertices.forEach { v ->
                                                                    val pt = Offset(
                                                                        v.x * evaluatedMask.scaleX + evaluatedMask.positionX,
                                                                        v.y * evaluatedMask.scaleY + evaluatedMask.positionY
                                                                    )
                                                                    drawCircle(Color.White, 5.dp.toPx(), pt)
                                                                    drawCircle(palette.accentSecondary, 5.dp.toPx(), pt, style = Stroke(2.dp.toPx()))
                                                                }
                                                            }
                                                        }
                                                    } else {
                                                        clipRect(-bw / 2f, -bh / 2f, -bw / 2f + bw * wipeFraction, bh / 2f) {
                                                            drawClipLayerContent(
                                                                context = context,
                                                                clip = clip,
                                                                currentTimeMs = drawTimeMs,
                                                                sourceTimeMs = layer.sourceTimeMs,
                                                                canvasW = canvasW,
                                                                canvasH = canvasH,
                                                                clipBitmaps = clipBitmaps,
                                                                activePipeline = activePipeline,
                                                                previewScale = previewRenderScale,
                                                                clipColorFilter = clipColorFilter,
                                                                transform = effectiveTransform,
                                                                textMeasurer = textMeasurer,
                                                                textLayoutCache = textLayoutCache,
                                                                useProxies = useProxies
                                                            )
                                                            clip.effects.filter { it.isEnabled }.forEach { fx ->
                                                                EffectRenderer.run {
                                                                    drawEffectOverlay(
                                                                        effect = fx,
                                                                        canvasW = bw,
                                                                        canvasH = bh,
                                                                        currentTimeMs = drawTimeMs
                                                                    )
                                                                }
                                                            }
                                                        }
                                                    }
                                                } finally {
                                                    if (layerPaint != null) {
                                                        drawContext.canvas.restore()
                                                    }
                                                }
                                            }

                                            // Selection Bounding Box & Pivot Reticle (always rendered on Compose HUD overlay)
                                            if (isSelected) {
                                                val bboxW = when (clip.type) {
                                                    ClipType.SHAPE, ClipType.STICKER -> 150.dp.toPx()
                                                    ClipType.MODEL_3D -> 185.dp.toPx()
                                                    ClipType.NULL_OBJECT, ClipType.LIGHT -> 74.dp.toPx()
                                                    else -> bw.coerceAtMost(canvasW * 0.92f)
                                                }
                                                val bboxH = when (clip.type) {
                                                    ClipType.SHAPE, ClipType.STICKER -> 150.dp.toPx()
                                                    ClipType.MODEL_3D -> 185.dp.toPx()
                                                    ClipType.NULL_OBJECT, ClipType.LIGHT -> 74.dp.toPx()
                                                    else -> bh.coerceAtMost(canvasH * 0.85f)
                                                }
                                                val halfBw = bboxW / 2f
                                                val halfBh = bboxH / 2f

                                                drawRect(
                                                    color = palette.accentPrimary,
                                                    topLeft = Offset(-halfBw, -halfBh),
                                                    size = Size(bboxW, bboxH),
                                                    style = Stroke(width = 2.dp.toPx())
                                                )

                                                val handleR = 6.dp.toPx()
                                                drawCircle(Color.White, handleR, Offset(-halfBw, -halfBh))
                                                drawCircle(palette.accentPrimary, handleR, Offset(-halfBw, -halfBh), style = Stroke(2f))
                                                drawCircle(Color.White, handleR, Offset(halfBw, -halfBh))
                                                drawCircle(palette.accentPrimary, handleR, Offset(halfBw, -halfBh), style = Stroke(2f))
                                                drawCircle(Color.White, handleR, Offset(-halfBw, halfBh))
                                                drawCircle(palette.accentPrimary, handleR, Offset(-halfBw, halfBh), style = Stroke(2f))
                                                drawCircle(Color.White, handleR, Offset(halfBw, halfBh))
                                                drawCircle(palette.accentPrimary, handleR, Offset(halfBw, halfBh), style = Stroke(2f))

                                                val rotHandleY = -halfBh - 28.dp.toPx()
                                                drawLine(
                                                    color = palette.accentPrimary,
                                                    start = Offset(0f, -halfBh),
                                                    end = Offset(0f, rotHandleY),
                                                    strokeWidth = 2f
                                                )
                                                drawCircle(Color.White, handleR + 2f, Offset(0f, rotHandleY))
                                                drawCircle(palette.accentTertiary, handleR + 2f, Offset(0f, rotHandleY), style = Stroke(2f))

                                                // Draw Pivot Point Target Reticle at (pivotX, pivotY)
                                                val piv = Offset(transform.pivotX, transform.pivotY)
                                                drawCircle(palette.accentTertiary.copy(alpha = 0.25f), 11.dp.toPx(), piv)
                                                drawCircle(palette.accentTertiary, 7.dp.toPx(), piv, style = Stroke(2.dp.toPx()))
                                                drawLine(palette.accentTertiary, piv + Offset(-11.dp.toPx(), 0f), piv + Offset(11.dp.toPx(), 0f), strokeWidth = 2f)
                                                drawLine(palette.accentTertiary, piv + Offset(0f, -11.dp.toPx()), piv + Offset(0f, 11.dp.toPx()), strokeWidth = 2f)
                                            }
                                        }
                                    }
                                    } finally {
                                        if (hasSkew) {
                                            drawContext.canvas.nativeCanvas.restore()
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (activeCamera.isActive) {
                        translate(left = canvasW / 2f, top = canvasH / 2f) {
                            rotate(degrees = -activeCamera.rollDegrees) {
                                scale(scaleX = activeCamera.zoom, scaleY = activeCamera.zoom) {
                                    translate(left = -canvasW / 2f - activeCamera.panX, top = -canvasH / 2f - activeCamera.panY) {
                                        renderScenePass()
                                    }
                                }
                            }
                        }
                        if (activeCamera.vignette > 0.01f) {
                            drawRect(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        Color.Black.copy(alpha = (0.72f * activeCamera.vignette).coerceIn(0f, 0.9f))
                                    ),
                                    center = Offset(canvasW / 2f, canvasH / 2f),
                                    radius = maxOf(canvasW, canvasH) * 0.65f
                                ),
                                topLeft = Offset.Zero,
                                size = Size(canvasW, canvasH)
                            )
                        }
                        val camSelected = activeCamera.activeCameraClipId == selectedClipId
                        if (camSelected || !isPlaying) {
                            val inset = 14.dp.toPx()
                            val arm = 18.dp.toPx()
                            val hudColor = palette.accentPrimary.copy(alpha = if (camSelected) 0.9f else 0.35f)
                            drawLine(hudColor, Offset(inset, inset), Offset(inset + arm, inset), strokeWidth = 2.dp.toPx())
                            drawLine(hudColor, Offset(inset, inset), Offset(inset, inset + arm), strokeWidth = 2.dp.toPx())
                            drawLine(hudColor, Offset(canvasW - inset, inset), Offset(canvasW - inset - arm, inset), strokeWidth = 2.dp.toPx())
                            drawLine(hudColor, Offset(canvasW - inset, inset), Offset(canvasW - inset, inset + arm), strokeWidth = 2.dp.toPx())
                            drawLine(hudColor, Offset(inset, canvasH - inset), Offset(inset + arm, canvasH - inset), strokeWidth = 2.dp.toPx())
                            drawLine(hudColor, Offset(inset, canvasH - inset), Offset(inset, canvasH - inset - arm), strokeWidth = 2.dp.toPx())
                            drawLine(hudColor, Offset(canvasW - inset, canvasH - inset), Offset(canvasW - inset - arm, canvasH - inset), strokeWidth = 2.dp.toPx())
                            drawLine(hudColor, Offset(canvasW - inset, canvasH - inset), Offset(canvasW - inset, canvasH - inset - arm), strokeWidth = 2.dp.toPx())
                        }
                    } else {
                        renderScenePass()
                    }
                }
            }
        }

        // Overlay HUD Controls (Metadata, HW Pipeline Pill, Zoom Toggle/Reset, Scopes, Step Back/Forward)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Surface(
                        color = if (hardwareAccelerationEnabled) palette.accentPrimary.copy(alpha = 0.16f) else palette.darkBg.copy(alpha = 0.88f),
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(
                            1.dp,
                            if (hardwareAccelerationEnabled) palette.accentPrimary.copy(alpha = 0.55f) else palette.border
                        ),
                        modifier = Modifier
                            .clickable { onCyclePreviewScale() }
                            .testTag("canvas_hw_pipeline_pill")
                    ) {
                        Text(
                            text = if (hardwareAccelerationEnabled) "GPU • ${previewRenderScale.label}" else "CPU • ${previewRenderScale.label}",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (hardwareAccelerationEnabled) palette.accentPrimary else palette.textSecondary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // Canvas Pinch-to-Zoom Inspect Toggle & Reset
                    Surface(
                        color = if (isInspectZoomMode || viewportZoom > 1.02f) palette.accentPrimary.copy(alpha = 0.22f) else palette.darkBg.copy(alpha = 0.88f),
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(
                            1.dp,
                            if (isInspectZoomMode || viewportZoom > 1.02f) palette.accentPrimary else palette.border
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .clickable { isInspectZoomMode = !isInspectZoomMode }
                                .padding(horizontal = 7.dp, vertical = 4.dp)
                                .testTag("canvas_zoom_toggle_button"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.ZoomIn,
                                contentDescription = "Toggle Canvas Pinch Zoom",
                                tint = if (isInspectZoomMode || viewportZoom > 1.02f) palette.accentPrimary else palette.textSecondary,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = String.format(Locale.US, "%.1fx", viewportZoom),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isInspectZoomMode || viewportZoom > 1.02f) palette.accentPrimary else palette.textSecondary,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    if (viewportZoom > 1.02f || viewportPan != Offset.Zero) {
                        Surface(
                            color = palette.darkBg.copy(alpha = 0.9f),
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, palette.accentPrimary.copy(alpha = 0.6f))
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Reset Canvas Zoom",
                                tint = palette.accentPrimary,
                                modifier = Modifier
                                    .clickable {
                                        viewportZoom = 1f
                                        viewportPan = Offset.Zero
                                    }
                                    .padding(4.dp)
                                    .size(14.dp)
                                    .testTag("canvas_zoom_reset_button")
                            )
                        }
                    }

                    Surface(
                        color = if (showScopes) palette.accentPrimary.copy(alpha = 0.22f) else palette.darkBg.copy(alpha = 0.88f),
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, if (showScopes) palette.accentPrimary else palette.border)
                    ) {
                        Row(
                            modifier = Modifier
                                .clickable { onToggleScopes() }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Analytics,
                                contentDescription = "Toggle Pro Scopes",
                                tint = if (showScopes) palette.accentPrimary else palette.textSecondary,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Scopes",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (showScopes) palette.accentPrimary else palette.textSecondary,
                                fontSize = 10.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun canComposeRenderBasePass(
    isPlaying: Boolean,
    framePlan: com.example.engine.gpu.RenderFramePlan,
    activePipeline: HardwareRenderPipeline,
    useProxies: Boolean,
    previewScale: PreviewRenderScale,
    clipBitmaps: Map<Int, ImageBitmap>
): Boolean {
    if (isPlaying) return false
    for (layer in framePlan.layers) {
        if (!layer.isRenderableByGlBasePass) continue
        val clip = layer.clip
        if (clip.type == ClipType.VIDEO_SAMPLE && (!clip.mediaUri.isNullOrBlank() || clip.assetResId != null)) {
            val bmp = activePipeline.getFrameImageBitmapForClip(
                clip = clip,
                sourceTimeMs = layer.sourceTimeMs,
                useProxies = useProxies,
                previewScale = previewScale,
                resourceBitmaps = clipBitmaps
            )
            if (bmp == null) return false
        }
    }
    return true
}

internal fun mapViewportPanToClipLocalDelta(
    project: Project,
    clipId: String,
    currentTimeMs: Long,
    panX: Float,
    panY: Float
): Pair<Float, Float> {
    var dx = panX
    var dy = panY

    val cam = KeyframeEvaluator.evaluateActiveCameraTransform(project, currentTimeMs)
    if (cam.isActive) {
        val invZoom = 1f / cam.zoom.coerceAtLeast(0.05f)
        dx *= invZoom
        dy *= invZoom
        if (abs(cam.rollDegrees) > 0.01f) {
            val rad = Math.toRadians(cam.rollDegrees.toDouble())
            val cosR = cos(rad).toFloat()
            val sinR = sin(rad).toFloat()
            val rx = dx * cosR - dy * sinR
            val ry = dx * sinR + dy * cosR
            dx = rx
            dy = ry
        }
    }

    val clip = project.findClip(clipId) ?: return dx to dy
    val chain = mutableListOf<ClipItem>()
    val visited = mutableSetOf(clip.id)
    var cursorParentId = clip.parentClipId
    while (!cursorParentId.isNullOrBlank() && chain.size < 16) {
        if (!visited.add(cursorParentId)) break
        val parent = project.findClip(cursorParentId) ?: break
        chain.add(parent)
        cursorParentId = parent.parentClipId
    }
    for (i in chain.indices.reversed()) {
        val parent = chain[i]
        val pt = KeyframeEvaluator.evaluateClipTransform(parent, currentTimeMs)
        val nullCfg = parent.nullConfig ?: NullConfig()
        val w = nullCfg.influence.coerceIn(0f, 2f)
        val pRot = if (nullCfg.inheritRotation) pt.rotation * w else 0f
        if (abs(pRot) > 0.01f) {
            val rad = Math.toRadians(-pRot.toDouble())
            val cosR = cos(rad).toFloat()
            val sinR = sin(rad).toFloat()
            val rx = dx * cosR - dy * sinR
            val ry = dx * sinR + dy * cosR
            dx = rx
            dy = ry
        }
        val pScaleX = if (nullCfg.inheritScale) (1f + (pt.scaleX - 1f) * w) else 1f
        val pScaleY = if (nullCfg.inheritScale) (1f + (pt.scaleY - 1f) * w) else 1f
        dx /= if (abs(pScaleX) < 0.01f) 0.01f else pScaleX
        dy /= if (abs(pScaleY) < 0.01f) 0.01f else pScaleY
    }
    return dx to dy
}

private fun resolveComposeBlendMode(clip: ClipItem): BlendMode {
    if (clip.blendMode == ClipBlendMode.NORMAL) {
        return if (clip.type == ClipType.LIGHT && clip.lightConfig?.blendAdd == true) {
            BlendMode.Plus
        } else {
            BlendMode.SrcOver
        }
    }
    return when (clip.blendMode) {
        ClipBlendMode.NORMAL -> BlendMode.SrcOver
        ClipBlendMode.MULTIPLY -> BlendMode.Multiply
        ClipBlendMode.SCREEN -> BlendMode.Screen
        ClipBlendMode.OVERLAY -> BlendMode.Overlay
        ClipBlendMode.SOFT_LIGHT -> BlendMode.Softlight
        ClipBlendMode.ADD -> BlendMode.Plus
        ClipBlendMode.DARKEN -> BlendMode.Darken
        ClipBlendMode.LIGHTEN -> BlendMode.Lighten
    }
}

private fun DrawScope.computeClipBounds(
    clip: ClipItem,
    currentTimeMs: Long,
    sourceTimeMs: Long,
    canvasW: Float,
    canvasH: Float,
    clipBitmaps: Map<Int, ImageBitmap>,
    activePipeline: HardwareRenderPipeline,
    previewScale: PreviewRenderScale,
    textMeasurer: TextMeasurer,
    textLayoutCache: MutableMap<String, TextLayoutResult>,
    useProxies: Boolean = false
): Size {
    return when (clip.type) {
        ClipType.VIDEO_SAMPLE -> {
            val preferredUri = if (useProxies && !clip.proxyUri.isNullOrBlank()) clip.proxyUri else clip.mediaUri
            val ratio = if (!preferredUri.isNullOrBlank()) {
                val vidMeta = com.example.engine.gpu.SequentialVideoDecoder.getCachedMetadata(preferredUri)
                if (vidMeta != null && vidMeta.displayHeight > 0) {
                    vidMeta.displayWidth.toFloat() / vidMeta.displayHeight.toFloat()
                } else {
                    val gifSeq = com.example.engine.GifFrameDecoder.getCachedSequence(preferredUri, previewScale.maxEdgePx)
                    if (gifSeq != null && gifSeq.height > 0) {
                        gifSeq.width.toFloat() / gifSeq.height.toFloat()
                    } else null
                }
            } else null
            val resolvedRatio = ratio ?: activePipeline.getFrameImageBitmapForClip(
                clip = clip,
                sourceTimeMs = sourceTimeMs,
                useProxies = useProxies,
                previewScale = previewScale,
                resourceBitmaps = clipBitmaps
            )?.let { bmp -> bmp.width.toFloat() / bmp.height.toFloat().coerceAtLeast(1f) }
            if (resolvedRatio != null) {
                val canvasRatio = canvasW / canvasH.coerceAtLeast(1f)
                val dstW: Float
                val dstH: Float
                if (resolvedRatio > canvasRatio) {
                    dstW = canvasW
                    dstH = canvasW / resolvedRatio
                } else {
                    dstH = canvasH
                    dstW = canvasH * resolvedRatio
                }
                Size(dstW, dstH)
            } else {
                Size(canvasW, canvasH)
            }
        }
        ClipType.SHAPE -> {
            val s = 160.dp.toPx()
            Size(s, s)
        }
        ClipType.STICKER -> {
            val s = 156.dp.toPx()
            Size(s, s)
        }
        ClipType.MODEL_3D -> {
            val s = minOf(canvasW, canvasH) * 0.78f
            Size(s, s)
        }
        ClipType.TEXT -> {
            val tc = clip.textConfig
            if (tc != null && tc.text.isNotBlank()) {
                val relTime = (currentTimeMs - clip.startTimeMs).coerceIn(0L, clip.durationMs)
                val anim = TextStyleRegistry.evaluateAnimatedText(tc, relTime, clip.durationMs)
                val visible = anim.visibleText.ifEmpty { " " }
                val spacing = tc.letterSpacing + anim.letterSpacingDelta
                val cacheKey = "fill|$visible|${tc.fontSizeSp}|${tc.isBold}|${tc.fontChoice.name}|$spacing|${tc.textColor}"
                if (textLayoutCache.size > 96) textLayoutCache.clear()
                val layout = textLayoutCache.getOrPut(cacheKey) {
                    textMeasurer.measure(
                        text = visible,
                        style = TextStyle(
                            fontSize = tc.fontSizeSp.sp,
                            fontWeight = if (tc.isBold) FontWeight.Bold else FontWeight.Normal,
                            fontFamily = TextStyleRegistry.composeFontFamily(tc.fontChoice),
                            letterSpacing = spacing.sp,
                            color = Color(tc.textColor)
                        )
                    )
                }
                Size(
                    width = (layout.size.width * anim.scaleMultiplier + 56.dp.toPx()).coerceAtLeast(120.dp.toPx()),
                    height = (layout.size.height * anim.scaleMultiplier + 40.dp.toPx()).coerceAtLeast(64.dp.toPx())
                )
            } else {
                Size(canvasW * 0.7f, canvasH * 0.25f)
            }
        }
        ClipType.NULL_OBJECT -> {
            val s = 84.dp.toPx()
            Size(s, s)
        }
        ClipType.LIGHT -> Size(canvasW, canvasH)
        else -> Size(canvasW, canvasH)
    }
}

private fun DrawScope.drawClipLayerContent(
    context: android.content.Context,
    clip: ClipItem,
    currentTimeMs: Long,
    sourceTimeMs: Long,
    canvasW: Float,
    canvasH: Float,
    clipBitmaps: Map<Int, ImageBitmap>,
    activePipeline: HardwareRenderPipeline,
    previewScale: PreviewRenderScale,
    clipColorFilter: ColorFilter,
    transform: TransformState,
    textMeasurer: TextMeasurer,
    textLayoutCache: MutableMap<String, TextLayoutResult>,
    useProxies: Boolean = false
) {
    when (clip.type) {
        ClipType.VIDEO_SAMPLE -> {
            val bmp = activePipeline.getFrameImageBitmapForClip(
                clip = clip,
                sourceTimeMs = sourceTimeMs,
                useProxies = useProxies,
                previewScale = previewScale,
                resourceBitmaps = clipBitmaps
            )
            if (bmp != null) {
                val bmpRatio = bmp.width.toFloat() / bmp.height.toFloat().coerceAtLeast(1f)
                val canvasRatio = canvasW / canvasH.coerceAtLeast(1f)
                val dstW: Float
                val dstH: Float
                if (bmpRatio > canvasRatio) {
                    dstW = canvasW
                    dstH = canvasW / bmpRatio
                } else {
                    dstH = canvasH
                    dstW = canvasH * bmpRatio
                }
                val dstTopLeft = Offset(-dstW / 2f, -dstH / 2f)

                drawImage(
                    image = bmp,
                    dstOffset = androidx.compose.ui.unit.IntOffset(dstTopLeft.x.toInt(), dstTopLeft.y.toInt()),
                    dstSize = androidx.compose.ui.unit.IntSize(dstW.toInt().coerceAtLeast(1), dstH.toInt().coerceAtLeast(1)),
                    colorFilter = clipColorFilter,
                    alpha = transform.opacity
                )
            } else if (clip.mediaUri == null && clip.assetResId == null) {
                drawRoundRect(
                    color = Color(clip.colorHex),
                    topLeft = Offset(-canvasW / 2f, -canvasH / 2f),
                    size = Size(canvasW, canvasH),
                    colorFilter = clipColorFilter,
                    alpha = transform.opacity
                )
            }
        }
        ClipType.COLOR_BG -> {
            drawRoundRect(
                color = Color(clip.colorHex),
                topLeft = Offset(-canvasW / 2f, -canvasH / 2f),
                size = Size(canvasW, canvasH),
                colorFilter = clipColorFilter,
                alpha = transform.opacity
            )
        }
        ClipType.SHAPE -> {
            val shape = clip.shapeConfig
            if (shape != null) {
                val shapeSize = 140.dp.toPx()
                drawVectorShapeGeometry(
                    type = shape.type,
                    shapeSize = shapeSize,
                    fillColor = Color(shape.fillColor),
                    strokeColor = Color(shape.strokeColor),
                    strokeWidth = shape.strokeWidth,
                    cornerRadius = shape.cornerRadius,
                    alpha = transform.opacity
                )
            }
        }
        ClipType.STICKER -> {
            val st = clip.stickerConfig ?: StickerConfig()
            StickerRenderer.run {
                drawStickerGraphic(
                    config = st,
                    sizePx = 128.dp.toPx(),
                    alpha = transform.opacity,
                    center = Offset.Zero
                )
            }
        }
        ClipType.MODEL_3D -> {
            val evaluated3D = KeyframeEvaluator.evaluateModel3D(clip, currentTimeMs)
            if (evaluated3D != null) {
                val mesh = Mesh3DParser.getOrBuildMesh(context, evaluated3D, evaluated3D.extrusionDepth)
                val planeBmp = (evaluated3D.imageUri ?: clip.mediaUri)?.let {
                    activePipeline.getCachedTextureImageBitmap(it, previewScale)
                }
                drawModel3D(
                    mesh = mesh,
                    config = evaluated3D,
                    viewportSize = minOf(canvasW, canvasH) * 0.72f,
                    alpha = transform.opacity,
                    planeImageBitmap = planeBmp,
                    colorFilter = clipColorFilter
                )
            }
        }
        ClipType.TEXT -> {
            val textConfig = clip.textConfig
            if (textConfig != null) {
                val relTime = (currentTimeMs - clip.startTimeMs).coerceIn(0L, clip.durationMs)
                val anim = TextStyleRegistry.evaluateAnimatedText(textConfig, relTime, clip.durationMs)
                val finalAlpha = (transform.opacity * anim.alphaMultiplier).coerceIn(0f, 1f)
                val fontFamily = TextStyleRegistry.composeFontFamily(textConfig.fontChoice)
                val spacingFloat = textConfig.letterSpacing + anim.letterSpacingDelta
                val spacing = spacingFloat.sp
                val weight = if (textConfig.isBold) FontWeight.Bold else FontWeight.Normal

                if (textLayoutCache.size > 96) textLayoutCache.clear()
                val visible = anim.visibleText
                val baseKey = "$visible|${textConfig.fontSizeSp}|${textConfig.isBold}|${textConfig.fontChoice.name}|$spacingFloat"
                val textLayout = textLayoutCache.getOrPut("fill|$baseKey|${textConfig.textColor}") {
                    textMeasurer.measure(
                        text = visible,
                        style = TextStyle(
                            fontSize = textConfig.fontSizeSp.sp,
                            fontWeight = weight,
                            fontFamily = fontFamily,
                            letterSpacing = spacing,
                            color = Color(textConfig.textColor)
                        )
                    )
                }

                val textOffset = Offset(-textLayout.size.width / 2f, -textLayout.size.height / 2f)
                translate(left = anim.offsetX + anim.glitchXShift, top = anim.offsetY) {
                    scale(scaleX = anim.scaleMultiplier, scaleY = anim.scaleMultiplier) {
                        if (textConfig.hasBackgroundPill) {
                            drawRoundRect(
                                color = Color(textConfig.backgroundColor).copy(
                                    alpha = Color(textConfig.backgroundColor).alpha * finalAlpha
                                ),
                                topLeft = textOffset.copy(x = textOffset.x - 16f, y = textOffset.y - 10f),
                                size = Size(textLayout.size.width + 32f, textLayout.size.height + 20f),
                                cornerRadius = CornerRadius(textConfig.backgroundCornerRadius.dp.toPx())
                            )
                        }
                        if (textConfig.shadowEnabled) {
                            val shadowLayout = textLayoutCache.getOrPut("shadow|$baseKey") {
                                textMeasurer.measure(
                                    text = visible,
                                    style = TextStyle(
                                        fontSize = textConfig.fontSizeSp.sp,
                                        fontWeight = weight,
                                        fontFamily = fontFamily,
                                        letterSpacing = spacing,
                                        color = Color.Black.copy(alpha = 0.65f)
                                    )
                                )
                            }
                            drawText(
                                textLayoutResult = shadowLayout,
                                topLeft = textOffset + Offset(3.dp.toPx(), 3.dp.toPx()),
                                alpha = finalAlpha
                            )
                        }
                        if (textConfig.strokeWidth > 0f) {
                            val strokeLayout = textLayoutCache.getOrPut("stroke|$baseKey|${textConfig.strokeWidth}|${textConfig.strokeColor}") {
                                textMeasurer.measure(
                                    text = visible,
                                    style = TextStyle(
                                        fontSize = textConfig.fontSizeSp.sp,
                                        fontWeight = weight,
                                        fontFamily = fontFamily,
                                        letterSpacing = spacing,
                                        color = Color(textConfig.strokeColor),
                                        drawStyle = Stroke(width = textConfig.strokeWidth * 2f)
                                    )
                                )
                            }
                            drawText(
                                textLayoutResult = strokeLayout,
                                topLeft = textOffset,
                                alpha = finalAlpha
                            )
                        }
                        drawText(
                            textLayoutResult = textLayout,
                            topLeft = textOffset,
                            alpha = finalAlpha
                        )
                    }
                }
            }
        }
        ClipType.LIGHT -> {
            val lc = clip.lightConfig ?: LightConfig()
            val pulseMult = if (lc.pulsing) {
                0.68f + 0.32f * sin((currentTimeMs / 1000f) * lc.pulseSpeed * 4.0f)
            } else 1f
            val effIntensity = (lc.intensity * pulseMult * transform.opacity).coerceIn(0f, 2f)
            val baseCol = Color(lc.colorHex)
            val radiusPx = (lc.radius * 0.65f).dp.toPx().coerceAtLeast(32f)
            val featherStop = (0.15f + lc.feather * 0.65f).coerceIn(0.15f, 0.85f)

            when (lc.type) {
                LightType.POINT -> {
                    drawCircle(
                        brush = Brush.radialGradient(
                            0f to Color.White.copy(alpha = (0.72f * effIntensity).coerceIn(0f, 0.95f)),
                            featherStop to baseCol.copy(alpha = (0.58f * effIntensity).coerceIn(0f, 0.9f)),
                            1f to Color.Transparent,
                            center = Offset.Zero,
                            radius = radiusPx
                        ),
                        radius = radiusPx,
                        center = Offset.Zero
                    )
                }
                LightType.SPOTLIGHT -> {
                    val beamLen = radiusPx * 2.1f
                    val halfSpreadRad = Math.toRadians((lc.coneSpreadDegrees * 0.5f).toDouble().coerceIn(8.0, 80.0))
                    val halfEndW = (beamLen * tan(halfSpreadRad)).toFloat()
                    rotate(degrees = lc.angleDegrees, pivot = Offset.Zero) {
                        val beamPath = Path().apply {
                            moveTo(0f, 0f)
                            lineTo(beamLen, -halfEndW)
                            lineTo(beamLen, halfEndW)
                            close()
                        }
                        drawPath(
                            path = beamPath,
                            brush = Brush.linearGradient(
                                0f to Color.White.copy(alpha = (0.75f * effIntensity).coerceIn(0f, 0.95f)),
                                featherStop to baseCol.copy(alpha = (0.48f * effIntensity).coerceIn(0f, 0.85f)),
                                1f to Color.Transparent,
                                start = Offset.Zero,
                                end = Offset(beamLen, 0f)
                            )
                        )
                        drawCircle(
                            color = Color.White.copy(alpha = (0.85f * effIntensity).coerceIn(0f, 1f)),
                            radius = 12.dp.toPx(),
                            center = Offset.Zero
                        )
                    }
                }
                LightType.SUNBEAM -> {
                    rotate(degrees = lc.angleDegrees, pivot = Offset.Zero) {
                        for (rIdx in -2..2) {
                            val yOff = rIdx * 24.dp.toPx()
                            val rayW = (18f + (2 - abs(rIdx)) * 10f).dp.toPx()
                            drawRect(
                                brush = Brush.linearGradient(
                                    0f to Color.White.copy(alpha = (0.50f * effIntensity).coerceIn(0f, 0.8f)),
                                    featherStop to baseCol.copy(alpha = (0.35f * effIntensity).coerceIn(0f, 0.7f)),
                                    1f to Color.Transparent,
                                    start = Offset(-radiusPx * 0.4f, yOff),
                                    end = Offset(radiusPx * 1.6f, yOff)
                                ),
                                topLeft = Offset(-radiusPx * 0.4f, yOff - rayW / 2f),
                                size = Size(radiusPx * 2f, rayW)
                            )
                        }
                    }
                }
                LightType.LIGHT_LEAK -> {
                    val radA = radiusPx * 1.35f
                    drawCircle(
                        brush = Brush.radialGradient(
                            0f to baseCol.copy(alpha = (0.65f * effIntensity).coerceIn(0f, 0.92f)),
                            featherStop to Color(0xFFFF4D6D).copy(alpha = (0.36f * effIntensity).coerceIn(0f, 0.7f)),
                            1f to Color.Transparent,
                            center = Offset(-canvasW * 0.18f, -canvasH * 0.14f),
                            radius = radA
                        ),
                        radius = radA,
                        center = Offset(-canvasW * 0.18f, -canvasH * 0.14f)
                    )
                }
                LightType.AMBIENT -> {
                    drawRect(
                        brush = Brush.radialGradient(
                            0f to baseCol.copy(alpha = (0.42f * effIntensity).coerceIn(0f, 0.85f)),
                            featherStop to baseCol.copy(alpha = (0.20f * effIntensity).coerceIn(0f, 0.55f)),
                            1f to Color.Transparent,
                            center = Offset.Zero,
                            radius = maxOf(canvasW, canvasH) * 0.75f
                        ),
                        topLeft = Offset(-canvasW / 2f, -canvasH / 2f),
                        size = Size(canvasW, canvasH)
                    )
                }
            }
        }
        ClipType.ADJUSTMENT -> {
            drawRect(
                color = Color(clip.colorHex).copy(alpha = 0.08f * transform.opacity),
                topLeft = Offset(-canvasW / 2f, -canvasH / 2f),
                size = Size(canvasW, canvasH)
            )
        }
        ClipType.NULL_OBJECT -> {
            val nc = clip.nullConfig ?: NullConfig()
            if (nc.showGuide) {
                val col = Color(nc.markerColorHex).copy(alpha = 0.85f * transform.opacity)
                val r = 20.dp.toPx()
                val ax = nc.anchorOffsetX
                val ay = nc.anchorOffsetY
                when (nc.markerStyle) {
                    NullMarkerStyle.CROSSHAIR -> {
                        drawCircle(col, r, Offset(ax, ay), style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)))
                        drawLine(col, Offset(ax - r * 1.4f, ay), Offset(ax + r * 1.4f, ay), strokeWidth = 2f)
                        drawLine(col, Offset(ax, ay - r * 1.4f), Offset(ax, ay + r * 1.4f), strokeWidth = 2f)
                    }
                    NullMarkerStyle.BOX -> {
                        drawRect(col, Offset(ax - r, ay - r), Size(r * 2f, r * 2f), style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 6f), 0f)))
                        drawCircle(col, 3.dp.toPx(), Offset(ax, ay))
                    }
                    NullMarkerStyle.CIRCLE -> {
                        drawCircle(col, r, Offset(ax, ay), style = Stroke(2.2.dp.toPx()))
                        drawCircle(col, r * 0.45f, Offset(ax, ay), style = Stroke(1.5.dp.toPx()))
                    }
                    NullMarkerStyle.DIAMOND -> {
                        val diamond = Path().apply {
                            moveTo(ax, ay - r)
                            lineTo(ax + r, ay)
                            lineTo(ax, ay + r)
                            lineTo(ax - r, ay)
                            close()
                        }
                        drawPath(diamond, col, style = Stroke(2.dp.toPx()))
                    }
                }
            }
        }
        ClipType.CAMERA, ClipType.AUDIO -> Unit
    }
}
