package com.example.engine

import com.example.model.AnimatableProperty
import com.example.model.CameraConfig
import com.example.model.CameraMotionPreset
import com.example.model.ClipItem
import com.example.model.ClipType
import com.example.model.CurveBreakpoint
import com.example.model.EasingType
import com.example.model.Keyframe
import com.example.model.KeyframeTrack
import com.example.model.Model3DConfig
import com.example.model.NullConfig
import com.example.model.Project
import com.example.model.SpeedRampPoint
import com.example.model.TransformState
import com.example.model.TransitionType
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

data class EvaluatedCameraFrame(
    val zoom: Float = 1f,
    val panX: Float = 0f,
    val panY: Float = 0f,
    val rollDegrees: Float = 0f,
    val fovDegrees: Float = 50f,
    val depthBlur: Float = 0f,
    val handheldShake: Float = 0f,
    val vignette: Float = 0f,
    val isActive: Boolean = false,
    val activeCameraClipId: String? = null
)

object KeyframeEvaluator {

    fun interpolate(track: KeyframeTrack?, relativeTimeMs: Long, defaultValue: Float): Float {
        if (track == null || track.keyframes.isEmpty()) return defaultValue
        val keyframes = track.keyframes.sortedBy { it.timeMs }

        if (relativeTimeMs <= keyframes.first().timeMs) {
            return keyframes.first().value
        }
        if (relativeTimeMs >= keyframes.last().timeMs) {
            return keyframes.last().value
        }

        // Find the bounding segment
        for (i in 0 until keyframes.size - 1) {
            val kA = keyframes[i]
            val kB = keyframes[i + 1]
            if (relativeTimeMs in kA.timeMs..kB.timeMs) {
                val span = (kB.timeMs - kA.timeMs).toFloat()
                if (span <= 0f) return kA.value
                val rawProgress = ((relativeTimeMs - kA.timeMs) / span).coerceIn(0f, 1f)
                val easedProgress = evaluateEasing(rawProgress, kA.easing)
                return kA.value + easedProgress * (kB.value - kA.value)
            }
        }
        return defaultValue
    }

    fun evaluateEasing(t: Float, easing: EasingType): Float {
        return when (easing) {
            is EasingType.Linear -> t
            is EasingType.EaseIn -> t * t * t
            is EasingType.EaseOut -> 1f - (1f - t).pow(3)
            is EasingType.EaseInOut -> {
                if (t < 0.5f) 4f * t * t * t
                else 1f - (-2f * t + 2f).pow(3) / 2f
            }
            is EasingType.CubicBezier -> solveCubicBezier(t, easing.p1x, easing.p1y, easing.p2x, easing.p2y)
            is EasingType.MultiPoint -> evaluateMultiPoint(t, easing.points)
            is EasingType.Bounce -> evaluateBounce(t)
            is EasingType.Elastic -> evaluateElastic(t)
        }
    }

    fun evaluateMultiPoint(t: Float, breakpoints: List<CurveBreakpoint>): Float {
        val clampedT = t.coerceIn(0f, 1f)
        if (clampedT <= 0f) return 0f
        if (clampedT >= 1f) return 1f
        val interior = breakpoints
            .map { CurveBreakpoint(it.x.coerceIn(0.01f, 0.99f), it.y.coerceIn(-0.4f, 1.4f)) }
            .sortedBy { it.x }
        val anchors = listOf(CurveBreakpoint(0f, 0f)) + interior + listOf(CurveBreakpoint(1f, 1f))
        for (i in 0 until anchors.size - 1) {
            val a = anchors[i]
            val b = anchors[i + 1]
            if (clampedT <= b.x || i == anchors.size - 2) {
                val span = (b.x - a.x).coerceAtLeast(1e-4f)
                val localT = ((clampedT - a.x) / span).coerceIn(0f, 1f)
                // Smooth Hermite blend inside segment so curve passes through every breakpoint seamlessly
                val smooth = localT * localT * (3f - 2f * localT)
                return a.y + (b.y - a.y) * smooth
            }
        }
        return clampedT
    }

    fun evaluateSpeedRampFactor(points: List<SpeedRampPoint>, fraction: Float): Float {
        if (points.isEmpty()) return 1.0f
        val sorted = points.sortedBy { it.positionFraction }
        val f = fraction.coerceIn(0f, 1f)
        if (f <= sorted.first().positionFraction) return sorted.first().speed.coerceIn(0.1f, 8.0f)
        if (f >= sorted.last().positionFraction) return sorted.last().speed.coerceIn(0.1f, 8.0f)
        for (i in 0 until sorted.lastIndex) {
            val a = sorted[i]
            val b = sorted[i + 1]
            if (f in a.positionFraction..b.positionFraction) {
                val span = (b.positionFraction - a.positionFraction).coerceAtLeast(1e-4f)
                val t = ((f - a.positionFraction) / span).coerceIn(0f, 1f)
                val smooth = t * t * (3f - 2f * t)
                return (a.speed + (b.speed - a.speed) * smooth).coerceIn(0.1f, 8.0f)
            }
        }
        return 1.0f
    }

    fun mapTimelineToSourceTimeMs(clip: ClipItem, globalTimeMs: Long): Long {
        val dur = clip.durationMs.coerceAtLeast(1L)
        val localMs = (globalTimeMs - clip.startTimeMs).coerceIn(0L, dur)
        val safeSpeed = clip.speed.coerceIn(0.1f, 8.0f)
        val scaledMs = if (clip.speedRampPoints.size >= 2) {
            val steps = 24
            val targetFrac = localMs.toFloat() / dur.toFloat()
            val dtFrac = targetFrac / steps
            var accMs = 0f
            for (s in 0 until steps) {
                val f0 = s * dtFrac
                val f1 = (s + 1) * dtFrac
                val midSpeed = evaluateSpeedRampFactor(clip.speedRampPoints, (f0 + f1) * 0.5f) * safeSpeed
                accMs += dtFrac * dur.toFloat() * midSpeed
            }
            accMs.toLong()
        } else {
            (localMs * safeSpeed).toLong()
        }
        val totalSourceSpan = (dur * safeSpeed).toLong().coerceAtLeast(1L)
        val clamped = scaledMs.coerceAtLeast(0L)
        return if (clip.isReversed) {
            (totalSourceSpan - clamped.coerceAtMost(totalSourceSpan)).coerceIn(0L, totalSourceSpan)
        } else {
            clamped
        }
    }

    /**
     * Computes instantaneous normalized velocity d(eased)/dt along [0..1] for graph visualization.
     */
    fun evaluateVelocityProfile(easing: EasingType, steps: Int = 48): List<Float> {
        val count = steps.coerceIn(8, 128)
        val eps = 1f / count.toFloat()
        return (0..count).map { i ->
            val t = i.toFloat() / count.toFloat()
            val t0 = (t - eps * 0.5f).coerceIn(0f, 1f)
            val t1 = (t + eps * 0.5f).coerceIn(0f, 1f)
            val dt = (t1 - t0).coerceAtLeast(1e-4f)
            val v = (evaluateEasing(t1, easing) - evaluateEasing(t0, easing)) / dt
            v.coerceIn(-3f, 6f)
        }
    }

    /**
     * Returns pixel velocity delta (dx, dy) over a short shutter window for motion blur rendering.
     */
    fun evaluateClipVelocityDelta(
        clip: ClipItem,
        project: Project,
        currentTimeMs: Long
    ): Pair<Float, Float> {
        if (!clip.motionBlur.enabled || clip.motionBlur.intensity <= 0.01f) return 0f to 0f
        val shutterFactor = (clip.motionBlur.shutterAngle / 360f).coerceIn(0.1f, 1.0f)
        val windowMs = (36L * shutterFactor).toLong().coerceAtLeast(12L)
        val tPrev = (currentTimeMs - windowMs).coerceAtLeast(clip.startTimeMs)
        val curT = evaluateClipWorldTransform(clip, project, currentTimeMs)
        val prevT = evaluateClipWorldTransform(clip, project, tPrev)
        val dx = curT.positionX - prevT.positionX
        val dy = curT.positionY - prevT.positionY
        return dx to dy
    }

    /**
     * Returns active incoming transition type and normalized progress [0..1] if [currentTimeMs]
     * lies within the clip's incoming transition window.
     */
    fun evaluateInTransition(clip: ClipItem, currentTimeMs: Long): Pair<TransitionType, Float>? {
        val tr = clip.inTransition ?: return null
        if (tr.type == TransitionType.NONE || tr.durationMs <= 0L) return null
        val elapsed = currentTimeMs - clip.startTimeMs
        val effectiveDur = tr.durationMs.coerceAtMost(clip.durationMs).coerceAtLeast(1L)
        if (elapsed !in 0L..effectiveDur) return null
        val progress = (elapsed.toFloat() / effectiveDur.toFloat()).coerceIn(0f, 1f)
        return tr.type to progress
    }

    /**
     * Solves parametric Cubic Bezier for x = t, then returns y(u).
     * B(u) = (1-u)^3*P0 + 3(1-u)^2*u*P1 + 3(1-u)*u^2*P2 + u^3*P3
     * where P0=(0,0), P3=(1,1).
     */
    fun solveCubicBezier(xTarget: Float, p1x: Float, p1y: Float, p2x: Float, p2y: Float): Float {
        if (xTarget <= 0f) return 0f
        if (xTarget >= 1f) return 1f

        // Newton-Raphson iteration with bisection fallback
        var u = xTarget
        for (iter in 0 until 8) {
            val currentX = sampleCubicBezier(u, p1x, p2x) - xTarget
            if (abs(currentX) < 1e-4f) break
            val dX = sampleCubicBezierDerivative(u, p1x, p2x)
            if (abs(dX) < 1e-4f) break
            u -= currentX / dX
            u = u.coerceIn(0f, 1f)
        }
        return sampleCubicBezier(u, p1y, p2y)
    }

    private fun sampleCubicBezier(u: Float, p1: Float, p2: Float): Float {
        // (1-u)^3*0 + 3(1-u)^2*u*p1 + 3(1-u)*u^2*p2 + u^3*1
        val oneMinusU = 1f - u
        return 3f * oneMinusU * oneMinusU * u * p1 +
               3f * oneMinusU * u * u * p2 +
               u * u * u
    }

    private fun sampleCubicBezierDerivative(u: Float, p1: Float, p2: Float): Float {
        val oneMinusU = 1f - u
        return 3f * oneMinusU * oneMinusU * p1 +
               6f * oneMinusU * u * (p2 - p1) +
               3f * u * u * (1f - p2)
    }

    private fun evaluateBounce(t: Float): Float {
        var n1 = t
        if (n1 < (1 / 2.75f)) {
            return 7.5625f * n1 * n1
        } else if (n1 < (2 / 2.75f)) {
            n1 -= (1.5f / 2.75f)
            return 7.5625f * n1 * n1 + 0.75f
        } else if (n1 < (2.5 / 2.75f)) {
            n1 -= (2.25f / 2.75f)
            return 7.5625f * n1 * n1 + 0.9375f
        } else {
            n1 -= (2.625f / 2.75f)
            return 7.5625f * n1 * n1 + 0.984375f
        }
    }

    private fun evaluateElastic(t: Float): Float {
        if (t == 0f || t == 1f) return t
        val p = 0.3f
        val s = p / 4f
        return (2.0.pow(-10.0 * t) * sin((t - s) * (2 * Math.PI) / p) + 1.0).toFloat()
    }

    /**
     * Computes the effective TransformState for a clip at a given global timecode.
     */
    fun evaluateClipTransform(clip: ClipItem, currentTimeMs: Long): TransformState {
        val relTime = currentTimeMs - clip.startTimeMs
        val posX = interpolate(clip.keyframeTracks[AnimatableProperty.POSITION_X], relTime, clip.baseTransform.positionX)
        val posY = interpolate(clip.keyframeTracks[AnimatableProperty.POSITION_Y], relTime, clip.baseTransform.positionY)
        val posZ = interpolate(clip.keyframeTracks[AnimatableProperty.POSITION_Z], relTime, clip.baseTransform.positionZ)
        val scaleX = interpolate(clip.keyframeTracks[AnimatableProperty.SCALE], relTime, clip.baseTransform.scaleX)
        val scaleYTrack = clip.keyframeTracks[AnimatableProperty.SCALE_Y]
        val scaleY = when {
            scaleYTrack != null && scaleYTrack.keyframes.isNotEmpty() ->
                interpolate(scaleYTrack, relTime, clip.baseTransform.scaleY)
            abs(clip.baseTransform.scaleY - clip.baseTransform.scaleX) > 0.001f ->
                clip.baseTransform.scaleY
            else -> scaleX
        }
        val rot = interpolate(clip.keyframeTracks[AnimatableProperty.ROTATION], relTime, clip.baseTransform.rotation)
        val skewX = interpolate(clip.keyframeTracks[AnimatableProperty.SKEW_X], relTime, clip.baseTransform.skewX)
        val skewY = interpolate(clip.keyframeTracks[AnimatableProperty.SKEW_Y], relTime, clip.baseTransform.skewY)
        val op = interpolate(clip.keyframeTracks[AnimatableProperty.OPACITY], relTime, clip.baseTransform.opacity)
        val pivX = interpolate(clip.keyframeTracks[AnimatableProperty.PIVOT_X], relTime, clip.baseTransform.pivotX)
        val pivY = interpolate(clip.keyframeTracks[AnimatableProperty.PIVOT_Y], relTime, clip.baseTransform.pivotY)

        return TransformState(
            positionX = posX,
            positionY = posY,
            positionZ = posZ,
            scaleX = scaleX,
            scaleY = scaleY,
            rotation = rot,
            skewX = skewX,
            skewY = skewY,
            opacity = op.coerceIn(0f, 1f),
            pivotX = pivX,
            pivotY = pivY
        )
    }

    fun perspectiveScaleForZ(positionZ: Float): Float {
        if (abs(positionZ) < 0.01f) return 1f
        val norm = (positionZ / 900f).coerceIn(-0.85f, 0.72f)
        return (1f / (1f - norm)).coerceIn(0.25f, 4.0f)
    }

    fun evaluateModel3D(clip: ClipItem, currentTimeMs: Long): Model3DConfig? {
        val base = clip.model3dConfig ?: return null
        val relTime = currentTimeMs - clip.startTimeMs
        val rx = interpolate(clip.keyframeTracks[AnimatableProperty.ROTATION_X_3D], relTime, base.rotationX)
        val ry = interpolate(clip.keyframeTracks[AnimatableProperty.ROTATION_Y_3D], relTime, base.rotationY)
        val rz = interpolate(clip.keyframeTracks[AnimatableProperty.ROTATION_Z_3D], relTime, base.rotationZ)
        val dz = interpolate(clip.keyframeTracks[AnimatableProperty.DEPTH_Z_3D], relTime, base.depthZ)
        val ext = interpolate(clip.keyframeTracks[AnimatableProperty.EXTRUSION_3D], relTime, base.extrusionDepth)
        val fov = interpolate(clip.keyframeTracks[AnimatableProperty.FOV_3D], relTime, base.fovDegrees)
        return base.copy(
            rotationX = rx,
            rotationY = ry,
            rotationZ = rz,
            depthZ = dz.coerceIn(AnimatableProperty.DEPTH_Z_3D.minVal, AnimatableProperty.DEPTH_Z_3D.maxVal),
            extrusionDepth = ext.coerceIn(AnimatableProperty.EXTRUSION_3D.minVal, AnimatableProperty.EXTRUSION_3D.maxVal),
            fovDegrees = fov.coerceIn(AnimatableProperty.FOV_3D.minVal, AnimatableProperty.FOV_3D.maxVal)
        )
    }

    fun evaluateProperty(clip: ClipItem, property: AnimatableProperty, currentTimeMs: Long): Float {
        val t = evaluateClipTransform(clip, currentTimeMs)
        val m = evaluateModel3D(clip, currentTimeMs)
        return when (property) {
            AnimatableProperty.POSITION_X -> t.positionX
            AnimatableProperty.POSITION_Y -> t.positionY
            AnimatableProperty.POSITION_Z -> t.positionZ
            AnimatableProperty.SCALE -> t.scaleX
            AnimatableProperty.SCALE_Y -> t.scaleY
            AnimatableProperty.ROTATION -> t.rotation
            AnimatableProperty.SKEW_X -> t.skewX
            AnimatableProperty.SKEW_Y -> t.skewY
            AnimatableProperty.OPACITY -> t.opacity
            AnimatableProperty.PIVOT_X -> t.pivotX
            AnimatableProperty.PIVOT_Y -> t.pivotY
            AnimatableProperty.ROTATION_X_3D -> m?.rotationX ?: property.defaultValue
            AnimatableProperty.ROTATION_Y_3D -> m?.rotationY ?: property.defaultValue
            AnimatableProperty.ROTATION_Z_3D -> m?.rotationZ ?: property.defaultValue
            AnimatableProperty.DEPTH_Z_3D -> m?.depthZ ?: property.defaultValue
            AnimatableProperty.EXTRUSION_3D -> m?.extrusionDepth ?: property.defaultValue
            AnimatableProperty.FOV_3D -> m?.fovDegrees ?: property.defaultValue
        }
    }

    /**
     * Evaluates a clip's transform including any hierarchical [ClipItem.parentClipId] chain
     * (such as Null Objects or parent objects linked to Nulls).
     */
    fun evaluateClipWorldTransform(
        clip: ClipItem,
        project: Project,
        currentTimeMs: Long
    ): TransformState {
        val local = evaluateClipTransform(clip, currentTimeMs)
        val chain = mutableListOf<ClipItem>()
        val visited = mutableSetOf(clip.id)
        var cursorParentId = clip.parentClipId
        while (!cursorParentId.isNullOrBlank() && chain.size < 16) {
            if (!visited.add(cursorParentId)) break
            val parent = project.findClip(cursorParentId) ?: break
            chain.add(parent)
            cursorParentId = parent.parentClipId
        }
        if (chain.isEmpty()) return local

        var x = local.positionX
        var y = local.positionY
        var z = local.positionZ
        var scaleX = local.scaleX
        var scaleY = local.scaleY
        var rotation = local.rotation
        var opacity = local.opacity

        // Apply nearest parent first up to root ancestor
        for (parent in chain) {
            val pt = evaluateClipTransform(parent, currentTimeMs)
            val nullCfg = parent.nullConfig ?: NullConfig()
            val w = nullCfg.influence.coerceIn(0f, 2f)

            val pPosX = if (nullCfg.inheritPosition) pt.positionX * w else 0f
            val pPosY = if (nullCfg.inheritPosition) pt.positionY * w else 0f
            val pPosZ = if (nullCfg.inheritPosition) pt.positionZ * w else 0f
            val pScaleX = if (nullCfg.inheritScale) (1f + (pt.scaleX - 1f) * w) else 1f
            val pScaleY = if (nullCfg.inheritScale) (1f + (pt.scaleY - 1f) * w) else 1f
            val pRot = if (nullCfg.inheritRotation) pt.rotation * w else 0f

            val pivotX = nullCfg.anchorOffsetX
            val pivotY = nullCfg.anchorOffsetY
            val relX = (x - pivotX) * pScaleX
            val relY = (y - pivotY) * pScaleY
            val rad = Math.toRadians(pRot.toDouble())
            val cosR = cos(rad).toFloat()
            val sinR = sin(rad).toFloat()
            x = pivotX + (relX * cosR - relY * sinR) + pPosX
            y = pivotY + (relX * sinR + relY * cosR) + pPosY
            z += pPosZ
            scaleX *= pScaleX
            scaleY *= pScaleY
            rotation += pRot
            opacity *= pt.opacity
        }

        return TransformState(
            positionX = x,
            positionY = y,
            positionZ = z,
            scaleX = scaleX.coerceIn(0.05f, 12f),
            scaleY = scaleY.coerceIn(0.05f, 12f),
            rotation = rotation,
            skewX = local.skewX,
            skewY = local.skewY,
            opacity = opacity.coerceIn(0f, 1f),
            pivotX = local.pivotX,
            pivotY = local.pivotY
        )
    }

    /**
     * Evaluates the active [ClipType.CAMERA] rig at [currentTimeMs], combining manual CameraConfig
     * parameters, procedural CameraMotionPreset motion, keyframed transforms, and parent Null rig.
     */
    fun evaluateActiveCameraTransform(
        project: Project,
        currentTimeMs: Long
    ): EvaluatedCameraFrame {
        val activeCamera = project.tracks
            .asSequence()
            .filter { it.isVisible }
            .flatMap { it.clips.asSequence() }
            .firstOrNull { clip ->
                clip.type == ClipType.CAMERA &&
                    currentTimeMs in clip.startTimeMs..clip.endTimeMs &&
                    (clip.cameraConfig?.isActive != false)
            } ?: return EvaluatedCameraFrame()

        val cfg = activeCamera.cameraConfig ?: CameraConfig()
        val worldT = evaluateClipWorldTransform(activeCamera, project, currentTimeMs)
        val spanMs = activeCamera.durationMs.coerceAtLeast(1L).toFloat()
        val progress = ((currentTimeMs - activeCamera.startTimeMs) / spanMs).coerceIn(0f, 1f)
        val timeSec = (currentTimeMs - activeCamera.startTimeMs) / 1000f

        var motionZoom = 1f
        var motionPanX = 0f
        var motionPanY = 0f
        var motionRoll = 0f
        when (cfg.motionPreset) {
            CameraMotionPreset.STATIC -> Unit
            CameraMotionPreset.PUSH_IN -> {
                motionZoom = 1f + 0.18f * progress
            }
            CameraMotionPreset.PULL_OUT -> {
                motionZoom = 1.20f - 0.20f * progress
            }
            CameraMotionPreset.DOLLY_PAN -> {
                motionZoom = 1.08f
                motionPanX = (progress - 0.5f) * 90f
            }
            CameraMotionPreset.HANDHELD_BREATHE -> {
                motionZoom = 1.04f + 0.02f * sin(timeSec * 1.4f)
                motionPanX = 8f * sin(timeSec * 2.3f)
                motionPanY = 6f * cos(timeSec * 1.9f)
                motionRoll = 1.2f * sin(timeSec * 1.6f)
            }
            CameraMotionPreset.ORBIT_SWAY -> {
                motionZoom = 1.10f + 0.04f * cos(progress * 2f * PI.toFloat())
                motionPanX = 28f * sin(progress * 2f * PI.toFloat())
                motionPanY = 14f * cos(progress * 2f * PI.toFloat())
                motionRoll = 2.4f * sin(progress * 2f * PI.toFloat())
            }
        }

        val shakeAmp = cfg.handheldShake.coerceIn(0f, 1f)
        val shakeX = if (shakeAmp > 0.001f) shakeAmp * 18f * sin(timeSec * 19.3f) else 0f
        val shakeY = if (shakeAmp > 0.001f) shakeAmp * 14f * cos(timeSec * 23.7f) else 0f
        val shakeRoll = if (shakeAmp > 0.001f) shakeAmp * 2.8f * sin(timeSec * 15.1f) else 0f

        val fovScale = (50f / cfg.fovDegrees.coerceIn(20f, 120f)).coerceIn(0.45f, 2.5f)
        val totalZoom = (cfg.zoom * worldT.scaleX * motionZoom * fovScale).coerceIn(0.25f, 5.0f)

        return EvaluatedCameraFrame(
            zoom = totalZoom,
            panX = cfg.panX + worldT.positionX + motionPanX + shakeX,
            panY = cfg.panY + worldT.positionY + motionPanY + shakeY,
            rollDegrees = cfg.rollDegrees + worldT.rotation + motionRoll + shakeRoll,
            fovDegrees = cfg.fovDegrees.coerceIn(20f, 120f),
            depthBlur = cfg.depthBlur.coerceIn(0f, 1f),
            handheldShake = shakeAmp,
            vignette = cfg.vignette.coerceIn(0f, 1f),
            isActive = true,
            activeCameraClipId = activeCamera.id
        )
    }
}
