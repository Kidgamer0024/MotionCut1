package com.example.model

import java.util.UUID

enum class EffectKernel {
    CHROMATIC_ABERRATION,
    GLOW,
    MOTION_BLUR,
    WAVE_WARP,
    FILM_GRAIN,
    SCANLINES,
    LENS_DISTORTION,
    CAMERA_SHAKE,
    VIGNETTE,
    PIXELATE,
    KALEIDOSCOPE,
    PRISM_SHIFT,
    COLOR_PULSE,
    HALFTONE,
    NEON_EDGES,
    LIGHT_SWEEP,
    STARBURST,
    MIRROR_SPLIT,
    GLITCH_BLOCK,
    PARTICLE_SPARK,
    GAUSSIAN_BLUR,
    RADIAL_BLUR,
    AMBIENT_BACKDROP,
    BOKEH_BACKDROP,
    GRID_MATRIX,
    // Expanded Internet & Pro VFX Kernels
    VHS_TRACKING,
    LIGHT_LEAK,
    ANAMORPHIC_FLARE,
    TILT_SHIFT,
    SPEED_LINES,
    STROBE_FLASH,
    DUOTONE_GRADE,
    SHARPEN_CLARITY,
    RAINDROPS,
    CONFETTI_FALL,
    SHADOW_DROP,
    CINEMA_BARS,
    VIEWFINDER_HUD,
    THERMAL_HEAT,
    NIGHT_VISION,
    OLD_FILM_SCRATCH,
    SKETCH_CONTOUR,
    CRT_CURVATURE,
    AUDIO_SPECTRUM,
    SPOTLIGHT_BEAM,
    EDGE_FEATHER,
    ZOOM_PULSE,
    SOLARIZE_INVERT,
    FROSTED_GLASS,
    FOG_MIST,
    // Animated Backgrounds
    PLASMA_WAVE,
    AURORA_RIBBONS,
    TUNNEL_RINGS,
    STARFIELD_WARP,
    LIQUID_MESH,
    RADIAL_CHECKER,
    // Additional Custom VFX Kernels
    HOLOGRAM_SCAN,
    WATER_RIPPLE,
    HEX_PIXELATE,
    HALATION_RING,
    SPARKLE_GLITTER,
    VHS_CHROMA_SHIFT,
    TARGET_RETICLE,
    FILM_BURN,
    ORTON_DIFFUSION,
    VORTEX_SWIRL,
    COMIC_INK_DOTS,
    PRISM_BEAM;

    fun toLegacyEffectType(): EffectType = when (this) {
        CHROMATIC_ABERRATION, PRISM_SHIFT, GLITCH_BLOCK, VHS_TRACKING, SOLARIZE_INVERT, VHS_CHROMA_SHIFT -> EffectType.CHROMATIC_ABERRATION
        GLOW, LIGHT_SWEEP, STARBURST, PARTICLE_SPARK, AMBIENT_BACKDROP, BOKEH_BACKDROP,
        LIGHT_LEAK, ANAMORPHIC_FLARE, STROBE_FLASH, SPOTLIGHT_BEAM, CONFETTI_FALL,
        PLASMA_WAVE, AURORA_RIBBONS, STARFIELD_WARP, HALATION_RING, SPARKLE_GLITTER,
        FILM_BURN, ORTON_DIFFUSION, PRISM_BEAM -> EffectType.GLOW
        MOTION_BLUR, GAUSSIAN_BLUR, RADIAL_BLUR, TILT_SHIFT, FROSTED_GLASS, FOG_MIST, EDGE_FEATHER -> EffectType.MOTION_BLUR
        WAVE_WARP, KALEIDOSCOPE, MIRROR_SPLIT, SPEED_LINES, ZOOM_PULSE,
        TUNNEL_RINGS, LIQUID_MESH, WATER_RIPPLE, VORTEX_SWIRL -> EffectType.WAVE_WARP
        FILM_GRAIN, VIGNETTE, COLOR_PULSE, DUOTONE_GRADE, SHARPEN_CLARITY,
        THERMAL_HEAT, NIGHT_VISION, OLD_FILM_SCRATCH, SHADOW_DROP, RAINDROPS -> EffectType.FILM_GRAIN
        SCANLINES, PIXELATE, HALFTONE, NEON_EDGES, GRID_MATRIX,
        CINEMA_BARS, VIEWFINDER_HUD, SKETCH_CONTOUR, CRT_CURVATURE, AUDIO_SPECTRUM,
        RADIAL_CHECKER, HOLOGRAM_SCAN, HEX_PIXELATE, TARGET_RETICLE, COMIC_INK_DOTS -> EffectType.SCANLINES
        LENS_DISTORTION -> EffectType.LENS_DISTORTION
        CAMERA_SHAKE -> EffectType.CAMERA_SHAKE
    }
}

enum class EffectType(val displayName: String, val category: String, val iconDescription: String) {
    CHROMATIC_ABERRATION("RGB Split", "Filters", "Separates red and cyan channels for chromatic fringe"),
    GLOW("Diffusion Glow", "Lighting", "Soft highlight bloom and ambient studio haze"),
    MOTION_BLUR("Directional Blur", "Blur", "Dynamic velocity blur along directional vectors"),
    WAVE_WARP("Wave Warp", "Distortion", "Liquid oscillation wave distortion"),
    FILM_GRAIN("35mm Film Grain", "Filters", "Authentic analog cinematic silver halide grain"),
    SCANLINES("CRT Scanlines", "Glitch & Retro", "Vintage arcade cathode ray monitor lines"),
    LENS_DISTORTION("Anamorphic Lens", "Distortion", "Curved glass optical barrel distortion"),
    CAMERA_SHAKE("Action Cam Shake", "Motion & Shake", "Handheld camera movement turbulence");

    fun toKernel(): EffectKernel = when (this) {
        CHROMATIC_ABERRATION -> EffectKernel.CHROMATIC_ABERRATION
        GLOW -> EffectKernel.GLOW
        MOTION_BLUR -> EffectKernel.MOTION_BLUR
        WAVE_WARP -> EffectKernel.WAVE_WARP
        FILM_GRAIN -> EffectKernel.FILM_GRAIN
        SCANLINES -> EffectKernel.SCANLINES
        LENS_DISTORTION -> EffectKernel.LENS_DISTORTION
        CAMERA_SHAKE -> EffectKernel.CAMERA_SHAKE
    }
}

data class EffectPreset(
    val id: String,
    val name: String,
    val category: String,
    val kernel: EffectKernel,
    val description: String,
    val defaultIntensity: Float = 0.60f,
    val defaultSpeed: Float = 1.0f,
    val defaultParamA: Float = 0.50f,
    val defaultParamB: Float = 0.50f,
    val defaultColorHex: Long = 0xFF00E5FF,
    val paramALabel: String = "Detail",
    val paramBLabel: String = "Phase",
    val defaultParamC: Float = 0.50f,
    val paramCLabel: String = "Softness",
    val defaultSecondaryColorHex: Long = 0xFFFFFFFFL,
    val supportsSecondaryColor: Boolean = false,
    val defaultVariantEnabled: Boolean = false,
    val variantLabel: String = "Alt Mode",
    val tags: List<String> = emptyList()
)

data class VideoEffect(
    val id: String = UUID.randomUUID().toString(),
    val type: EffectType,
    val isEnabled: Boolean = true,
    val intensity: Float = 0.5f,
    val speed: Float = 1.0f,
    val presetId: String? = null,
    val customName: String? = null,
    val category: String? = null,
    val kernel: EffectKernel? = null,
    val paramA: Float = 0.5f,
    val paramB: Float = 0.5f,
    val colorHex: Long = 0xFF00E5FF,
    val paramALabel: String = "Detail",
    val paramBLabel: String = "Phase",
    val paramC: Float = 0.5f,
    val paramCLabel: String = "Softness",
    val secondaryColorHex: Long = 0xFFFFFFFFL,
    val supportsSecondaryColor: Boolean = false,
    val variantEnabled: Boolean = false,
    val variantLabel: String = "Alt Mode"
) {
    val effectiveName: String
        get() = customName ?: type.displayName

    val effectiveCategory: String
        get() = category ?: type.category

    val effectiveKernel: EffectKernel
        get() = kernel ?: type.toKernel()
}
