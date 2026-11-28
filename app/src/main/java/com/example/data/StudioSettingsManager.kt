package com.example.data

import android.content.Context
import com.example.engine.gpu.GpuTexturePool
import com.example.engine.gpu.PreviewRenderScale
import com.example.model.AspectRatio
import com.example.model.ExportResolution
import com.example.model.FrameRate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

data class StudioSettings(
    val defaultAspectRatio: AspectRatio = AspectRatio.PORTRAIT_9_16,
    val defaultFrameRate: FrameRate = FrameRate.FPS_60,
    val defaultExportResolution: ExportResolution = ExportResolution.FHD_1080P,
    val defaultMagneticSnap: Boolean = true,
    val defaultHardwareAcceleration: Boolean = true,
    val defaultPreviewScale: PreviewRenderScale = PreviewRenderScale.FULL,
    val defaultUseProxies: Boolean = false,
    val defaultClipDurationMs: Long = 5000L
)

data class StudioCacheStats(
    val proxyCacheBytes: Long,
    val gpuPoolKb: Int,
    val proxyFileCount: Int
) {
    val totalKb: Long
        get() = (proxyCacheBytes / 1024L) + gpuPoolKb.toLong()
}

object StudioSettingsManager {
    private const val PREFS_NAME = "motioncut_studio_settings"
    private const val KEY_ASPECT = "default_aspect_ratio"
    private const val KEY_FPS = "default_frame_rate"
    private const val KEY_RES = "default_export_resolution"
    private const val KEY_MAGNETIC_SNAP = "default_magnetic_snap"
    private const val KEY_HW_ACCEL = "default_hw_accel"
    private const val KEY_PREVIEW_SCALE = "default_preview_scale"
    private const val KEY_USE_PROXIES = "default_use_proxies"
    private const val KEY_CLIP_DURATION_MS = "default_clip_duration_ms"

    private val _settings = MutableStateFlow(StudioSettings())
    val settings: StateFlow<StudioSettings> = _settings.asStateFlow()

    private var initialized = false

    fun initialize(context: Context, forceReload: Boolean = false) {
        if (initialized && !forceReload) return
        initialized = true
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val aspect = runCatching {
            AspectRatio.valueOf(prefs.getString(KEY_ASPECT, AspectRatio.PORTRAIT_9_16.name) ?: AspectRatio.PORTRAIT_9_16.name)
        }.getOrDefault(AspectRatio.PORTRAIT_9_16)
        val fps = runCatching {
            FrameRate.valueOf(prefs.getString(KEY_FPS, FrameRate.FPS_60.name) ?: FrameRate.FPS_60.name)
        }.getOrDefault(FrameRate.FPS_60)
        val res = runCatching {
            ExportResolution.valueOf(prefs.getString(KEY_RES, ExportResolution.FHD_1080P.name) ?: ExportResolution.FHD_1080P.name)
        }.getOrDefault(ExportResolution.FHD_1080P)
        val scale = runCatching {
            PreviewRenderScale.valueOf(prefs.getString(KEY_PREVIEW_SCALE, PreviewRenderScale.FULL.name) ?: PreviewRenderScale.FULL.name)
        }.getOrDefault(PreviewRenderScale.FULL)

        _settings.value = StudioSettings(
            defaultAspectRatio = aspect,
            defaultFrameRate = fps,
            defaultExportResolution = res,
            defaultMagneticSnap = prefs.getBoolean(KEY_MAGNETIC_SNAP, true),
            defaultHardwareAcceleration = prefs.getBoolean(KEY_HW_ACCEL, true),
            defaultPreviewScale = scale,
            defaultUseProxies = prefs.getBoolean(KEY_USE_PROXIES, false),
            defaultClipDurationMs = prefs.getLong(KEY_CLIP_DURATION_MS, 5000L).coerceIn(1000L, 15_000L)
        )
    }

    fun updateSettings(context: Context? = null, transform: (StudioSettings) -> StudioSettings) {
        val next = transform(_settings.value)
        _settings.value = next
        persist(context, next)
    }

    fun resetToDefaults(context: Context? = null) {
        val defaults = StudioSettings()
        _settings.value = defaults
        persist(context, defaults)
    }

    fun computeCacheStats(context: Context): StudioCacheStats {
        val proxyDir = File(context.applicationContext.cacheDir, "proxies")
        val proxyFiles = proxyDir.listFiles()?.filter { it.isFile }.orEmpty()
        val proxyBytes = proxyFiles.sumOf { it.length() }
        val gpuKb = GpuTexturePool.estimatedMemoryKb()
        return StudioCacheStats(
            proxyCacheBytes = proxyBytes,
            gpuPoolKb = gpuKb,
            proxyFileCount = proxyFiles.size
        )
    }

    fun clearCaches(context: Context): Long {
        val before = computeCacheStats(context)
        GpuTexturePool.clearAll()
        val proxyDir = File(context.applicationContext.cacheDir, "proxies")
        proxyDir.listFiles()?.forEach { file ->
            if (file.isFile) {
                runCatching { file.delete() }
            }
        }
        return before.totalKb
    }

    private fun persist(context: Context?, value: StudioSettings) {
        context?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()
            ?.putString(KEY_ASPECT, value.defaultAspectRatio.name)
            ?.putString(KEY_FPS, value.defaultFrameRate.name)
            ?.putString(KEY_RES, value.defaultExportResolution.name)
            ?.putBoolean(KEY_MAGNETIC_SNAP, value.defaultMagneticSnap)
            ?.putBoolean(KEY_HW_ACCEL, value.defaultHardwareAcceleration)
            ?.putString(KEY_PREVIEW_SCALE, value.defaultPreviewScale.name)
            ?.putBoolean(KEY_USE_PROXIES, value.defaultUseProxies)
            ?.putLong(KEY_CLIP_DURATION_MS, value.defaultClipDurationMs)
            ?.apply()
    }
}
