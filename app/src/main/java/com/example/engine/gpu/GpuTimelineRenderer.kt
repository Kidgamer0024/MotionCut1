package com.example.engine.gpu

import android.content.Context
import android.graphics.BitmapFactory
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import com.example.data.DeviceMediaScanner
import com.example.engine.GifFrameDecoder
import com.example.model.ClipBlendMode
import com.example.model.ClipType
import com.example.model.LightConfig
import com.example.model.LightType
import com.example.model.Project
import com.example.model.ProxyStatus
import com.example.model.TransformState
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/**
 * Hardware-accelerated OpenGL ES 2.0 GLSurfaceView.Renderer for timeline preview compositing.
 * Streams video clips directly via zero-copy GL_TEXTURE_EXTERNAL_OES (VideoOesPlayerManager) at
 * native clip FPS (24/30/60/120 fps), while rendering GIFs/images/lights/color mattes via a
 * single persistent GL_TEXTURE_2D handle per clip.
 */
class GpuTimelineRenderer(
    private val context: Context,
    private val pipeline: HardwareRenderPipeline,
    private val useProxiesProvider: () -> Boolean,
    private val onRequestRender: () -> Unit = {},
    private val currentTimeMsProvider: (() -> Long)? = null
) : GLSurfaceView.Renderer {

    private data class SubmittedState(
        val revision: Long,
        val plan: RenderFramePlan?,
        val project: Project? = null,
        val selectedClipId: String? = null,
        val cachedTransformLookup: ((Long, String) -> TransformState?)? = null,
        val isPlaying: Boolean,
        val playbackSpeed: Float,
        val renderGlBasePass: Boolean = true
    )

    private val sceneRevision = AtomicLong(0L)
    private val latestState = AtomicReference<SubmittedState?>(null)
    private var lastBuiltRevision = -1L
    private var lastBuiltPlan: RenderFramePlan? = null
    private var shader2d: GpuShaderProgram? = null
    private var shaderOes: GpuShaderProgram? = null
    private var oesManager: VideoOesPlayerManager? = null
    private var viewportW = 1
    private var viewportH = 1

    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val tempMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)

    fun submitFramePlan(
        plan: RenderFramePlan,
        isPlaying: Boolean = false,
        playbackSpeed: Float = 1.0f,
        project: Project? = null,
        selectedClipId: String? = null,
        cachedTransformLookup: ((Long, String) -> TransformState?)? = null,
        renderGlBasePass: Boolean = true
    ) {
        val rev = sceneRevision.incrementAndGet()
        latestState.set(
            SubmittedState(
                revision = rev,
                plan = plan,
                project = project,
                selectedClipId = selectedClipId,
                cachedTransformLookup = cachedTransformLookup,
                isPlaying = isPlaying,
                playbackSpeed = playbackSpeed,
                renderGlBasePass = renderGlBasePass
            )
        )
    }

    fun submitLiveScene(
        project: Project,
        selectedClipId: String? = null,
        isPlaying: Boolean = false,
        playbackSpeed: Float = 1.0f,
        cachedTransformLookup: ((Long, String) -> TransformState?)? = null,
        renderGlBasePass: Boolean = true
    ) {
        val rev = sceneRevision.incrementAndGet()
        latestState.set(
            SubmittedState(
                revision = rev,
                plan = null,
                project = project,
                selectedClipId = selectedClipId,
                cachedTransformLookup = cachedTransformLookup,
                isPlaying = isPlaying,
                playbackSpeed = playbackSpeed,
                renderGlBasePass = renderGlBasePass
            )
        )
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.0f, 0.0f, 0.0f, 0.0f)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        shader2d = GpuShaderProgram(useExternalOes = false).apply { compile() }
        shaderOes = GpuShaderProgram(useExternalOes = true).apply { compile() }
        oesManager = VideoOesPlayerManager(context, pipeline, onRequestRender)
        pipeline.markGlSurfaceState(true)
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewportW = width.coerceAtLeast(1)
        viewportH = height.coerceAtLeast(1)
        GLES20.glViewport(0, 0, viewportW, viewportH)
    }

    override fun onDrawFrame(gl: GL10?) {
        val startNs = System.nanoTime()
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)

        val submitted = latestState.get() ?: return
        if (!submitted.renderGlBasePass) {
            lastBuiltRevision = submitted.revision
            lastBuiltPlan = null
            return
        }
        val liveTimeMs = currentTimeMsProvider?.invoke() ?: submitted.plan?.timeMs ?: 0L
        val cachedMatchesRevision = lastBuiltRevision == submitted.revision && lastBuiltPlan != null
        val timeChanged = cachedMatchesRevision &&
            submitted.isPlaying &&
            kotlin.math.abs(liveTimeMs - (lastBuiltPlan?.timeMs ?: liveTimeMs)) >= 1L
        val plan = when {
            submitted.plan != null &&
                (!submitted.isPlaying || kotlin.math.abs(liveTimeMs - submitted.plan.timeMs) < 1L) -> {
                lastBuiltRevision = submitted.revision
                lastBuiltPlan = submitted.plan
                submitted.plan
            }
            cachedMatchesRevision && !timeChanged -> lastBuiltPlan!!
            submitted.project != null -> {
                val lookup = submitted.cachedTransformLookup
                val rebuilt = pipeline.buildFramePlan(
                    project = submitted.project,
                    currentTimeMs = liveTimeMs,
                    selectedClipId = submitted.selectedClipId,
                    cachedTransformLookup = if (lookup != null) { cid -> lookup(liveTimeMs, cid) } else null
                )
                lastBuiltRevision = submitted.revision
                lastBuiltPlan = rebuilt
                rebuilt
            }
            else -> submitted.plan ?: return
        }
        val program2d = shader2d ?: return
        val programOes = shaderOes ?: program2d
        val w = viewportW.toFloat()
        val h = viewportH.toFloat()
        val useProxies = useProxiesProvider()

        // Orthographic pixel-space projection matching Compose Canvas coordinate system
        Matrix.orthoM(projMatrix, 0, -w / 2f, w / 2f, h / 2f, -h / 2f, -1f, 1f)
        Matrix.setIdentityM(viewMatrix, 0)

        val cam = plan.activeCamera
        if (cam.isActive) {
            Matrix.rotateM(viewMatrix, 0, -cam.rollDegrees, 0f, 0f, 1f)
            Matrix.scaleM(viewMatrix, 0, cam.zoom, cam.zoom, 1f)
            Matrix.translateM(viewMatrix, 0, -cam.panX, -cam.panY, 0f)
        }

        val glLayers = plan.layers.filter { it.isRenderableByGlBasePass }
        val activeOesKeys = HashSet<String>(glLayers.size)
        for (layer in glLayers) {
            val c = layer.clip
            if (c.type == ClipType.VIDEO_SAMPLE && !c.isReversed && c.speedRampPoints.isEmpty()) {
                val u = if (useProxies && c.proxyStatus == ProxyStatus.READY && !c.proxyUri.isNullOrBlank()) {
                    c.proxyUri
                } else {
                    c.mediaUri
                }
                if (!u.isNullOrBlank() && DeviceMediaScanner.isVideoUri(context, u, isVideoHint = true)) {
                    activeOesKeys.add("${c.id}::$u")
                }
            }
        }
        oesManager?.retainOnlyKeys(activeOesKeys)

        for (layer in glLayers) {
            val clip = layer.clip
            applyGlBlendMode(clip.blendMode, clip.type, clip.lightConfig)

            val t = layer.worldTransform
            val tx = t.positionX + layer.transitionOffsetXRatio * w
            val ty = t.positionY + layer.transitionOffsetYRatio * h

            var quadW = w / 2f
            var quadH = h / 2f
            var texId = 0
            var useTexture = false
            var useOesForLayer = false
            var texMatrix = GpuShaderProgram.IDENTITY_MATRIX

            when (clip.type) {
                ClipType.VIDEO_SAMPLE -> {
                    val preferredUri = if (useProxies && clip.proxyStatus == ProxyStatus.READY && !clip.proxyUri.isNullOrBlank()) {
                        clip.proxyUri
                    } else {
                        clip.mediaUri
                    }
                    if (!preferredUri.isNullOrBlank()) {
                        val likelyVideoHint = clip.colorHex != 0x00000000L && !preferredUri.contains("/images/")
                        val isVideo = DeviceMediaScanner.isVideoUri(context, preferredUri, isVideoHint = likelyVideoHint)
                        val canUseOes = isVideo && !clip.isReversed && clip.speedRampPoints.isEmpty() && !pipeline.isOesFailed(preferredUri)

                        val oesResult = if (canUseOes) {
                            oesManager?.acquireAndSyncFrame(
                                slotKey = "${clip.id}::$preferredUri",
                                uriString = preferredUri,
                                sourceTimeMs = layer.sourceTimeMs,
                                isPlaying = submitted.isPlaying,
                                speed = (clip.speed * submitted.playbackSpeed).coerceIn(0.25f, 4.0f)
                            )
                        } else {
                            null
                        }

                        if (oesResult != null && oesResult.hasFrame && oesResult.oesTexId != 0) {
                            texId = oesResult.oesTexId
                            useTexture = true
                            useOesForLayer = true
                            texMatrix = oesResult.texMatrix
                            val vidRatio = oesResult.videoWidth.toFloat() / oesResult.videoHeight.toFloat().coerceAtLeast(1f)
                            val canvasRatio = w / h.coerceAtLeast(1f)
                            if (vidRatio > canvasRatio) {
                                quadW = w / 2f
                                quadH = (w / vidRatio) / 2f
                            } else {
                                quadH = h / 2f
                                quadW = (h * vidRatio) / 2f
                            }
                        } else {
                            val intervalMs = GpuTexturePool.getCachedClipFrameIntervalMs(preferredUri).coerceAtLeast(8L)
                            val bucket = (layer.sourceTimeMs / intervalMs) * intervalMs
                            val maxEdge = plan.previewScale.maxEdgePx
                            val best = GpuTexturePool.getBestCachedPreviewFrame(
                                uriString = preferredUri,
                                timeBucketMs = bucket,
                                maxEdgePx = maxEdge,
                                sourceTimeMs = layer.sourceTimeMs
                            )
                            val bmp = best?.second
                            if (bmp != null && !bmp.isRecycled) {
                                // Single persistent GL texture key per (URI, maxEdge) eliminates glGenTextures/glDeleteTextures churn
                                val persistentTexKey = "${preferredUri}@${maxEdge}"
                                texId = GpuTexturePool.bindOrUploadGlTexture(persistentTexKey, bmp)
                                useTexture = texId != 0
                                val bmpRatio = bmp.width.toFloat() / bmp.height.toFloat().coerceAtLeast(1f)
                                val canvasRatio = w / h.coerceAtLeast(1f)
                                if (bmpRatio > canvasRatio) {
                                    quadW = w / 2f
                                    quadH = (w / bmpRatio) / 2f
                                } else {
                                    quadH = h / 2f
                                    quadW = (h * bmpRatio) / 2f
                                }
                            } else {
                                // Still preparing asynchronously; skip drawing solid block so first-import doesn't flash/occlude
                                continue
                            }
                        }
                    } else if (clip.assetResId != null) {
                        val resKey = "res:${clip.assetResId}@${plan.previewScale.maxEdgePx}"
                        val cached = GpuTexturePool.getCachedPreviewFrame(resKey, 0L, plan.previewScale.maxEdgePx)
                        val bmp = cached ?: runCatching {
                            BitmapFactory.decodeResource(
                                context.resources,
                                clip.assetResId,
                                DeviceMediaScanner.transparentBitmapOptions(1)
                            )
                        }.getOrNull()
                        if (bmp != null && !bmp.isRecycled) {
                            texId = GpuTexturePool.bindOrUploadGlTexture(resKey, bmp)
                            useTexture = texId != 0
                            val bmpRatio = bmp.width.toFloat() / bmp.height.toFloat().coerceAtLeast(1f)
                            val canvasRatio = w / h.coerceAtLeast(1f)
                            if (bmpRatio > canvasRatio) {
                                quadW = w / 2f
                                quadH = (w / bmpRatio) / 2f
                            } else {
                                quadH = h / 2f
                                quadW = (h * bmpRatio) / 2f
                            }
                        }
                    }
                }
                ClipType.LIGHT -> {
                    val lc = clip.lightConfig ?: LightConfig()
                    val rad = (lc.radius * 1.4f).coerceAtLeast(96f)
                    quadW = if (lc.type == LightType.AMBIENT) w / 2f else rad
                    quadH = if (lc.type == LightType.AMBIENT) h / 2f else rad
                }
                else -> Unit
            }

            // Pivot-anchored model transform: T(center + pivot) -> R(rot) -> Skew(sx, sy) -> S(sx, sy) -> T(-pivot) -> S(quadW, quadH)
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, tx + t.pivotX, ty + t.pivotY, 0f)
            Matrix.rotateM(modelMatrix, 0, t.rotation, 0f, 0f, 1f)
            if (kotlin.math.abs(t.skewX) > 0.01f || kotlin.math.abs(t.skewY) > 0.01f) {
                val skewMatrix = FloatArray(16)
                Matrix.setIdentityM(skewMatrix, 0)
                skewMatrix[4] = kotlin.math.tan(Math.toRadians(t.skewX.toDouble())).toFloat()
                skewMatrix[1] = kotlin.math.tan(Math.toRadians(t.skewY.toDouble())).toFloat()
                Matrix.multiplyMM(tempMatrix, 0, modelMatrix, 0, skewMatrix, 0)
                System.arraycopy(tempMatrix, 0, modelMatrix, 0, 16)
            }
            Matrix.scaleM(modelMatrix, 0, layer.effectiveScaleX, layer.effectiveScaleY, 1f)
            Matrix.translateM(modelMatrix, 0, -t.pivotX, -t.pivotY, 0f)
            Matrix.scaleM(modelMatrix, 0, quadW, quadH, 1f)

            Matrix.multiplyMM(tempMatrix, 0, viewMatrix, 0, modelMatrix, 0)
            Matrix.multiplyMM(mvpMatrix, 0, projMatrix, 0, tempMatrix, 0)

            val argb = if (clip.type == ClipType.LIGHT) {
                clip.lightConfig?.colorHex ?: clip.colorHex
            } else {
                clip.colorHex
            }
            val solidColor = floatArrayOf(
                ((argb shr 16) and 0xFF) / 255f,
                ((argb shr 8) and 0xFF) / 255f,
                (argb and 0xFF) / 255f,
                ((argb shr 24) and 0xFF) / 255f
            )

            val lc = clip.lightConfig
            val lightIdx = when (lc?.type) {
                LightType.POINT -> 0
                LightType.SPOTLIGHT -> 1
                LightType.SUNBEAM -> 2
                LightType.LIGHT_LEAK -> 3
                LightType.AMBIENT -> 4
                null -> 0
            }

            val activeProgram = if (useOesForLayer) programOes else program2d
            activeProgram.drawQuad(
                mvpMatrix = mvpMatrix,
                textureId = texId,
                solidColorRgba = solidColor,
                useTexture = useTexture,
                opacity = layer.effectiveAlpha,
                wipeProgress = layer.wipeFraction,
                colorMatrixValues = layer.colorMatrixValues,
                saturation = layer.colorGrading.saturation,
                texMatrix = texMatrix,
                isLight = clip.type == ClipType.LIGHT,
                lightTypeIndex = lightIdx,
                lightIntensity = lc?.intensity ?: 1f,
                lightFeather = lc?.feather ?: 0.65f,
                lightAngleRad = Math.toRadians((lc?.angleDegrees ?: 45f).toDouble()).toFloat(),
                lightConeHalfRad = Math.toRadians(((lc?.coneSpreadDegrees ?: 60f) * 0.5f).toDouble()).toFloat()
            )
        }

        val drawMs = ((System.nanoTime() - startNs) / 1_000_000.0).toFloat()
        pipeline.reportGpuFrameDrawn(drawMs)
    }

    private fun applyGlBlendMode(blendMode: ClipBlendMode, type: ClipType, lightConfig: LightConfig?) {
        val effective = if (blendMode == ClipBlendMode.NORMAL && type == ClipType.LIGHT && lightConfig?.blendAdd == true) {
            ClipBlendMode.ADD
        } else {
            blendMode
        }
        when (effective) {
            ClipBlendMode.ADD -> GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE)
            ClipBlendMode.SCREEN -> GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_COLOR)
            ClipBlendMode.MULTIPLY -> GLES20.glBlendFunc(GLES20.GL_DST_COLOR, GLES20.GL_ONE_MINUS_SRC_ALPHA)
            else -> GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        }
    }

    fun releaseOnGlThread() {
        oesManager?.releaseAllOnGlThread()
        oesManager = null
        shader2d?.release()
        shader2d = null
        shaderOes?.release()
        shaderOes = null
        GpuTexturePool.releaseGlTexturesOnGlThread()
        pipeline.markGlSurfaceState(false)
    }
}
