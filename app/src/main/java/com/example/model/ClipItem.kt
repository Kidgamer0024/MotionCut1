package com.example.model

import java.util.UUID

enum class ClipType(val label: String) {
    VIDEO_SAMPLE("Video"),
    COLOR_BG("Solid Background"),
    TEXT("Kinetic Text"),
    SHAPE("Vector Shape"),
    STICKER("Sticker"),
    AUDIO("Audio Track"),
    ADJUSTMENT("Adjustment Layer"),
    NULL_OBJECT("Null Object"),
    CAMERA("Camera Rig"),
    MODEL_3D("3D Model"),
    LIGHT("Light Source")
}

enum class ShapeType(val label: String) {
    CIRCLE("Circle"),
    SQUARE("Square"),
    ROUNDED("Rounded"),
    RECTANGLE("Rectangle"),
    TRIANGLE("Triangle"),
    DIAMOND("Diamond"),
    PENTAGON("Pentagon"),
    HEXAGON("Hexagon"),
    OCTAGON("Octagon"),
    STAR("Star"),
    STAR_6("6-point star"),
    SPARKLE("Sparkle"),
    QUAD("Quad"),
    IRREGULAR("Irregular"),
    MULTIFOIL("Multifoil"),
    PLUS("Plus"),
    TEARDROP("Teardrop"),
    PIE("Pie"),
    ARC("Arc"),
    MOON("Moon"),
    STAMP("Stamp"),
    CALLOUT("Callout"),
    POLYGON("Hexagon"),
    HEART("Heart")
}

data class ShapeConfig(
    val type: ShapeType = ShapeType.RECTANGLE,
    val fillColor: Long = 0xFF00E5FF,
    val strokeColor: Long = 0xFFFFFFFF,
    val strokeWidth: Float = 4f,
    val cornerRadius: Float = 16f
)

enum class StickerType(val label: String, val category: String, val defaultPrimaryHex: Long, val defaultAccentHex: Long, val defaultBadge: String = "") {
    FLAME("Flame", "Reactions", 0xFFFF5722, 0xFFFFD54F),
    LIGHTNING("Lightning", "Reactions", 0xFFFFD600, 0xFFFF6D00),
    HEART_POP("Heart Pop", "Reactions", 0xFFFF2E63, 0xFFFFB3C6),
    THUMBS_UP("Thumbs Up", "Reactions", 0xFF38BDF8, 0xFFFFFFFF),
    SPARKLE_BURST("Sparkle", "Reactions", 0xFFFDE047, 0xFF38BDF8),
    PARTY_POPPER("Party", "Reactions", 0xFFEC4899, 0xFFFACC15),
    CROWN("Crown", "Awards", 0xFFFBBF24, 0xFFFEF08A),
    TROPHY("Trophy", "Awards", 0xFFF59E0B, 0xFFFEF3C7),
    STAR_AWARD("Star Badge", "Awards", 0xFFFACC15, 0xFFEA580C),
    VERIFIED("Verified", "Badges", 0xFF3B82F6, 0xFFFFFFFF),
    LIVE_TAG("LIVE", "Badges", 0xFFEF4444, 0xFFFFFFFF, "LIVE"),
    REC_DOT("REC", "Badges", 0xFFDC2626, 0xFFFFFFFF, "REC"),
    HUNDRED("100%", "Badges", 0xFFFF1744, 0xFFFFF176, "100"),
    WOW_BUBBLE("WOW!", "Callouts", 0xFFFACC15, 0xFF111827, "WOW!"),
    ALERT_BADGE("ALERT", "Callouts", 0xFFF97316, 0xFFFFFFFF, "!"),
    ARROW_GLOW("Pointer", "Callouts", 0xFF10B981, 0xFFFFFFFF),
    TARGET_FOCUS("Target", "HUD", 0xFF00E5FF, 0xFFFFFFFF),
    MUSIC_BEAT("Music Note", "Audio", 0xFFA855F7, 0xFF38BDF8),
    ROCKET("Rocket", "Motion", 0xFFF97316, 0xFF38BDF8),
    SHADES("Cool Shades", "Motion", 0xFF111827, 0xFF00E5FF)
}

data class StickerConfig(
    val type: StickerType = StickerType.FLAME,
    val primaryColorHex: Long = StickerType.FLAME.defaultPrimaryHex,
    val accentColorHex: Long = StickerType.FLAME.defaultAccentHex,
    val badgeText: String = "",
    val showOutline: Boolean = true
)

enum class NullMarkerStyle(val label: String) {
    CROSSHAIR("Crosshair"),
    BOX("Bracket Box"),
    CIRCLE("Reticle Ring"),
    DIAMOND("Diamond Pivot")
}

data class NullConfig(
    val markerStyle: NullMarkerStyle = NullMarkerStyle.CROSSHAIR,
    val markerColorHex: Long = 0xFFFFFFFF,
    val showGuide: Boolean = true,
    val showLinkLines: Boolean = true,
    val anchorOffsetX: Float = 0f,
    val anchorOffsetY: Float = 0f,
    val inheritPosition: Boolean = true,
    val inheritScale: Boolean = true,
    val inheritRotation: Boolean = true,
    val influence: Float = 1.0f
)

enum class CameraMotionPreset(val label: String) {
    STATIC("Manual / Static"),
    PUSH_IN("Slow Push In"),
    PULL_OUT("Slow Pull Out"),
    DOLLY_PAN("Dolly Pan"),
    HANDHELD_BREATHE("Handheld Breathe"),
    ORBIT_SWAY("Orbit Sway")
}

data class CameraConfig(
    val zoom: Float = 1.0f,
    val panX: Float = 0f,
    val panY: Float = 0f,
    val rollDegrees: Float = 0f,
    val fovDegrees: Float = 50f,
    val depthBlur: Float = 0f,
    val handheldShake: Float = 0f,
    val vignette: Float = 0.15f,
    val isActive: Boolean = true,
    val motionPreset: CameraMotionPreset = CameraMotionPreset.PUSH_IN
)

enum class TextFontChoice(val displayName: String, val fontKey: String) {
    SYSTEM_SANS("Modern Sans", "sans"),
    SYSTEM_SERIF("Editorial Serif", "serif"),
    SYSTEM_MONO("Studio Mono", "mono"),
    BEBAS_NEUE("Bebas Neue", "bebas_neue"),
    CINZEL("Cinzel Display", "cinzel"),
    PACIFICO("Pacifico Script", "pacifico"),
    PLAYFAIR_DISPLAY("Playfair Display", "playfair_display"),
    SPACE_GROTESK("Space Grotesk", "space_grotesk"),
    JETBRAINS_MONO("JetBrains Mono", "jetbrains_mono"),
    OSWALD("Oswald Impact", "oswald"),
    MONTSERRAT("Montserrat Pro", "montserrat"),
    RIGHTEOUS("Righteous Retro", "righteous"),
    PERMANENT_MARKER("Marker Brush", "permanent_marker")
}

enum class TextAnimationType(val label: String) {
    NONE("Static"),
    TYPEWRITER("Typewriter"),
    FADE_POP("Fade & Pop"),
    SLIDE_UP("Slide Up"),
    BOUNCE_IN("Bounce In"),
    GLITCH_FLICKER("Glitch Flicker"),
    KARAOKE_WAVE("Wave Reveal"),
    ZOOM_BURST("Zoom Burst"),
    TRACKING_REVEAL("Tracking Expand")
}

data class TextConfig(
    val text: String = "MOTION CUT",
    val fontSizeSp: Float = 32f,
    val textColor: Long = 0xFFFFFFFF,
    val isBold: Boolean = true,
    val strokeColor: Long = 0xFF000000,
    val strokeWidth: Float = 2f,
    val letterSpacing: Float = 2f,
    val fontChoice: TextFontChoice = TextFontChoice.MONTSERRAT,
    val animationType: TextAnimationType = TextAnimationType.NONE,
    val animationSpeed: Float = 1.0f,
    val hasBackgroundPill: Boolean = false,
    val backgroundColor: Long = 0xAA0A0E17,
    val backgroundCornerRadius: Float = 14f,
    val shadowEnabled: Boolean = true,
    val templateId: String? = null
)

data class CameraTrackPoint(
    val timeMs: Long,
    val x: Float,
    val y: Float,
    val scale: Float = 1f,
    val rotation: Float = 0f,
    val confidence: Float = 1f
)

enum class LightType(val label: String) {
    POINT("Point Glow"),
    SPOTLIGHT("Spotlight Beam"),
    SUNBEAM("Directional Ray"),
    LIGHT_LEAK("Film Light Leak"),
    AMBIENT("Ambient Wash")
}

data class LightConfig(
    val type: LightType = LightType.POINT,
    val colorHex: Long = 0xFFFFB020,
    val intensity: Float = 1.0f,
    val radius: Float = 220f,
    val angleDegrees: Float = 45f,
    val coneSpreadDegrees: Float = 60f,
    val feather: Float = 0.65f,
    val pulsing: Boolean = false,
    val pulseSpeed: Float = 1.0f,
    val blendAdd: Boolean = true
)

enum class ClipBlendMode(val label: String) {
    NORMAL("Normal"),
    MULTIPLY("Multiply"),
    SCREEN("Screen"),
    OVERLAY("Overlay"),
    SOFT_LIGHT("Soft Light"),
    ADD("Add"),
    DARKEN("Darken"),
    LIGHTEN("Lighten")
}

enum class TransitionType(val label: String, val desc: String) {
    NONE("Cut (None)", "Direct cut without transition"),
    CROSS_FADE("Cross-Fade", "Smooth opacity dissolve between clips"),
    SLIDE_LEFT("Slide Left", "Incoming clip slides in from right"),
    SLIDE_RIGHT("Slide Right", "Incoming clip slides in from left"),
    SLIDE_UP("Slide Up", "Incoming clip glides upward into frame"),
    ZOOM_IN("Zoom In", "Scales up dynamically into frame"),
    ZOOM_OUT("Zoom Out", "Pulls back smoothly into frame"),
    WIPE_RIGHT("Linear Wipe", "Directional reveal wipe left-to-right"),
    WHIP_PAN("Whip Pan", "High-energy horizontal sweep pan")
}

data class ClipTransition(
    val type: TransitionType = TransitionType.CROSS_FADE,
    val durationMs: Long = 500L
)

data class SpeedRampPoint(
    val positionFraction: Float,
    val speed: Float
)

data class MotionBlurConfig(
    val enabled: Boolean = false,
    val intensity: Float = 0.55f,
    val shutterAngle: Float = 180f
)

enum class ProxyStatus(val label: String) {
    NONE("Original"),
    GENERATING("Building Proxy..."),
    READY("720p Proxy Ready")
}

data class TransformState(
    val positionX: Float = 0f,
    val positionY: Float = 0f,
    val positionZ: Float = 0f,
    val scaleX: Float = 1.0f,
    val scaleY: Float = 1.0f,
    val rotation: Float = 0f,
    val skewX: Float = 0f,
    val skewY: Float = 0f,
    val opacity: Float = 1.0f,
    val pivotX: Float = 0f,
    val pivotY: Float = 0f
)

data class ClipItem(
    val id: String = UUID.randomUUID().toString(),
    val trackId: String = "",
    val title: String,
    val type: ClipType = ClipType.VIDEO_SAMPLE,
    val assetResId: Int? = null,
    val mediaUri: String? = null,
    val colorHex: Long = 0xFF121722,
    val startTimeMs: Long,
    val durationMs: Long,
    val speed: Float = 1.0f,
    val preserveAudioPitch: Boolean = true,
    val isReversed: Boolean = false,
    val volume: Float = 1.0f,
    val isLocked: Boolean = false,
    val parentClipId: String? = null,
    val baseTransform: TransformState = TransformState(),
    val keyframeTracks: Map<AnimatableProperty, KeyframeTrack> = emptyMap(),
    val colorGrading: ColorGradingSettings = ColorGradingSettings(),
    val effects: List<VideoEffect> = emptyList(),
    val masks: List<MaskConfig> = emptyList(),
    val textConfig: TextConfig? = null,
    val shapeConfig: ShapeConfig? = null,
    val stickerConfig: StickerConfig? = null,
    val nullConfig: NullConfig? = null,
    val cameraConfig: CameraConfig? = null,
    val model3dConfig: Model3DConfig? = null,
    val lightConfig: LightConfig? = null,
    val blendMode: ClipBlendMode = ClipBlendMode.NORMAL,
    val inTransition: ClipTransition? = null,
    val speedRampPoints: List<SpeedRampPoint> = emptyList(),
    val motionBlur: MotionBlurConfig = MotionBlurConfig(),
    val proxyStatus: ProxyStatus = ProxyStatus.NONE,
    val proxyUri: String? = null,
    val waveformSamples: List<Float> = emptyList(),
    val cameraTrackPoints: List<CameraTrackPoint> = emptyList(),
    val beatMarkersMs: List<Long> = emptyList(),
    val zOrder: Int = 0
) {
    val endTimeMs: Long
        get() = startTimeMs + durationMs

    fun hasKeyframeAt(property: AnimatableProperty, timeMs: Long): Boolean {
        if (timeMs !in startTimeMs..endTimeMs) return false
        val relTime = (timeMs - startTimeMs).coerceIn(0L, durationMs)
        return keyframeTracks[property]?.getKeyframeAt(relTime, toleranceMs = 160L) != null
    }

    fun hasAnyKeyframeAt(timeMs: Long): Boolean {
        if (timeMs !in startTimeMs..endTimeMs) return false
        val relTime = (timeMs - startTimeMs).coerceIn(0L, durationMs)
        return keyframeTracks.values.any { it.getKeyframeAt(relTime, toleranceMs = 160L) != null }
    }
}
