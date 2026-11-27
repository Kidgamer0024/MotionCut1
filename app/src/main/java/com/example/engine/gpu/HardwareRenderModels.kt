package com.example.engine.gpu

import androidx.compose.ui.graphics.ColorFilter
import com.example.engine.EvaluatedCameraFrame
import com.example.model.ClipItem
import com.example.model.ColorGradingSettings
import com.example.model.TransformState
import com.example.model.TransitionType

enum class PreviewRenderScale(
    val label: String,
    val scaleFactor: Float,
    val maxEdgePx: Int
) {
    FULL("Full", 1.0f, 1920),
    HALF("1/2x", 0.5f, 960),
    QUARTER("1/4x", 0.25f, 540);

    fun next(): PreviewRenderScale = when (this) {
        FULL -> HALF
        HALF -> QUARTER
        QUARTER -> FULL
    }
}

enum class HardwareBackend(val label: String) {
    GLES20_GPU("GPU GLES 2.0"),
    RENDER_NODE_HW("HW RenderNode"),
    SOFTWARE_COMPAT("CPU Compat")
}

data class PipelineTelemetry(
    val backend: HardwareBackend = HardwareBackend.RENDER_NODE_HW,
    val isHardwareAccelerated: Boolean = true,
    val previewScale: PreviewRenderScale = PreviewRenderScale.FULL,
    val activeLayerCount: Int = 0,
    val culledLayerCount: Int = 0,
    val gpuTextureCount: Int = 0,
    val framePoolHits: Int = 0,
    val framePoolMisses: Int = 0,
    val lastFrameBuildMs: Float = 0f,
    val lastGpuDrawMs: Float = 0f,
    val estimatedFps: Float = 60f,
    val textureMemoryKb: Int = 0,
    val hardwareVideoFramesDecoded: Int = 0
)

data class RenderLayerPlan(
    val clip: ClipItem,
    val isSelected: Boolean,
    val worldTransform: TransformState,
    val effectiveAlpha: Float,
    val effectiveScaleX: Float,
    val effectiveScaleY: Float,
    val colorGrading: ColorGradingSettings,
    val colorFilter: ColorFilter,
    val colorMatrixValues: FloatArray,
    val transitionType: TransitionType,
    val transitionProgress: Float,
    val wipeFraction: Float,
    val transitionOffsetXRatio: Float,
    val transitionOffsetYRatio: Float,
    val motionBlurVelDx: Float,
    val motionBlurVelDy: Float,
    val sourceTimeMs: Long,
    val isRenderableByGlBasePass: Boolean
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is RenderLayerPlan) return false
        return clip.id == other.clip.id &&
            isSelected == other.isSelected &&
            worldTransform == other.worldTransform &&
            effectiveAlpha == other.effectiveAlpha &&
            effectiveScaleX == other.effectiveScaleX &&
            effectiveScaleY == other.effectiveScaleY &&
            sourceTimeMs == other.sourceTimeMs &&
            transitionType == other.transitionType &&
            transitionProgress == other.transitionProgress
    }

    override fun hashCode(): Int = clip.id.hashCode() * 31 + sourceTimeMs.hashCode()
}

data class RenderFramePlan(
    val timeMs: Long,
    val projectId: String,
    val previewScale: PreviewRenderScale,
    val activeCamera: EvaluatedCameraFrame,
    val layers: List<RenderLayerPlan>,
    val culledCount: Int,
    val buildTimeMs: Float
)
