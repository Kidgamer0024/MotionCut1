package com.example.data

import com.example.model.EffectKernel
import com.example.model.EffectPreset
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.Locale

internal object CsvEffectCatalogLoader {

    private const val RESOURCE_NAME = "motioncut_2400_effect_ideas.csv"

    val csvCategories: List<String> = listOf(
        "Color & Grading",
        "Light & Glow",
        "Blur & Focus",
        "Distortion",
        "Glitch & Digital",
        "Particles",
        "Film & Texture",
        "Motion Graphics",
        "Transitions",
        "3D & Depth",
        "Typography",
        "Mask & Matte",
        "Backgrounds",
        "Stylized Looks",
        "Nature & Weather",
        "Sci-Fi & Space",
        "Retro & Analog",
        "Camera & Movement",
        "Lens & Optical",
        "Compositing",
        "Audio-Reactive",
        "Portrait & Subject",
        "UI & Overlay",
        "Finishing & Export Looks"
    )

    private data class BaseProfile(
        val kernel: EffectKernel,
        val intensity: Float = 0.62f,
        val speed: Float = 1.0f,
        val paramA: Float = 0.52f,
        val paramB: Float = 0.35f,
        val paramC: Float = 0.48f,
        val colorHex: Long = 0xFF00E5FFL,
        val secondaryColorHex: Long = 0xFFFFFFFFL,
        val supportsSecondaryColor: Boolean = false,
        val paramALabel: String = "Detail",
        val paramBLabel: String = "Phase",
        val paramCLabel: String = "Softness",
        val variantLabel: String = "Alt Mode",
        val defaultVariantEnabled: Boolean = false
    )

    fun loadFromResources(): List<EffectPreset> {
        val stream = CsvEffectCatalogLoader::class.java.classLoader
            ?.getResourceAsStream(RESOURCE_NAME)
            ?: return emptyList()

        val presets = ArrayList<EffectPreset>(2400)
        BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { reader ->
            var isHeader = true
            reader.forEachLine { rawLine ->
                if (isHeader) {
                    isHeader = false
                    return@forEachLine
                }
                val line = rawLine.trim()
                if (line.isEmpty()) return@forEachLine
                val parts = line.split(',', limit = 4)
                if (parts.size < 4) return@forEachLine
                val csvId = parts[0].trim()
                val category = parts[1].trim()
                val name = parts[2].trim()
                val description = parts[3].trim()
                presets += buildPreset(csvId, category, name, description)
            }
        }
        return presets
    }

    private fun buildPreset(
        csvId: String,
        category: String,
        name: String,
        description: String
    ): EffectPreset {
        val treatmentAndBase = extractTreatmentAndBase(name, description)
        val treatment = treatmentAndBase.first
        val base = treatmentAndBase.second
        val baseProfile = resolveBaseProfile(category, base)
        val tuned = applyTreatment(baseProfile, treatment, csvId.toIntOrNull() ?: 1)

        val categoryTokens = category.lowercase(Locale.US)
            .split("&", " ", "-")
            .filter { it.length >= 2 }
        val nameTokens = name.lowercase(Locale.US)
            .split(" ", "-")
            .filter { it.length >= 2 }
        val tags = (listOf(treatment, category.lowercase(Locale.US)) + categoryTokens + nameTokens).distinct()

        return EffectPreset(
            id = "csv_fx_$csvId",
            name = name,
            category = category,
            kernel = tuned.kernel,
            description = description,
            defaultIntensity = tuned.intensity,
            defaultSpeed = tuned.speed,
            defaultParamA = tuned.paramA,
            defaultParamB = tuned.paramB,
            defaultColorHex = tuned.colorHex,
            paramALabel = tuned.paramALabel,
            paramBLabel = tuned.paramBLabel,
            defaultParamC = tuned.paramC,
            paramCLabel = tuned.paramCLabel,
            defaultSecondaryColorHex = tuned.secondaryColorHex,
            supportsSecondaryColor = tuned.supportsSecondaryColor,
            defaultVariantEnabled = tuned.defaultVariantEnabled,
            variantLabel = tuned.variantLabel,
            tags = tags
        )
    }

    private fun extractTreatmentAndBase(name: String, description: String): Pair<String, String> {
        val marker = " treatment to "
        val lowerDesc = description.lowercase(Locale.US)
        val idx = lowerDesc.indexOf(marker)
        if (lowerDesc.startsWith("apply a ") && idx > 8) {
            val treatment = lowerDesc.substring(8, idx).trim()
            val after = lowerDesc.substring(idx + marker.length)
            val base = after.removeSuffix(" for a distinct editable preset.").trim()
            if (treatment.isNotEmpty() && base.isNotEmpty()) {
                return treatment to base
            }
        }
        val firstSpace = name.indexOf(' ')
        return if (firstSpace > 0) {
            name.substring(0, firstSpace).lowercase(Locale.US) to
                name.substring(firstSpace + 1).lowercase(Locale.US)
        } else {
            "standard" to name.lowercase(Locale.US)
        }
    }

    private fun resolveBaseProfile(category: String, base: String): BaseProfile {
        return when {
            // Color & Grading + Color Finishes
            "teal-orange" in base -> BaseProfile(EffectKernel.DUOTONE_GRADE, 0.62f, 0.45f, 0.52f, 0.62f, 0.45f, 0xFF06B6D4L, 0xFFFF6D00L, true, "Warmth", "Teal Mix", "Balance", "Split Tone")
            "crushed black" in base -> BaseProfile(EffectKernel.VIGNETTE, 0.72f, 0.50f, 0.64f, 0.35f, 0.40f, 0xFF090D16L, 0xFF334155L, true, "Shadow Crush", "Feather", "Contrast", "Deep Matte")
            "pastel fade" in base -> BaseProfile(EffectKernel.DUOTONE_GRADE, 0.52f, 0.45f, 0.48f, 0.40f, 0.72f, 0xFFF9A8D4L, 0xFFA5F3FCL, true, "Fade Mix", "Tint Shift", "Softness", "Dream Wash")
            "bleach bypass" in base -> BaseProfile(EffectKernel.SHARPEN_CLARITY, 0.68f, 0.50f, 0.74f, 0.25f, 0.30f, 0xFF94A3B8L, 0xFFE2E8F0L, true, "Contrast", "Silver Mix", "Edge", "High Key")
            "vintage warm" in base -> BaseProfile(EffectKernel.DUOTONE_GRADE, 0.58f, 0.40f, 0.56f, 0.48f, 0.55f, 0xFFF59E0BL, 0xFF92400EL, true, "Amber", "Sepia", "Fade", "Warm Tint")
            "cool moonlight" in base -> BaseProfile(EffectKernel.DUOTONE_GRADE, 0.60f, 0.55f, 0.52f, 0.45f, 0.58f, 0xFF38BDF8L, 0xFF312E81L, true, "Blue Cast", "Night Depth", "Haze", "Silver Moon")
            "golden hour" in base -> BaseProfile(EffectKernel.LIGHT_LEAK, 0.64f, 0.65f, 0.58f, 0.38f, 0.62f, 0xFFFBBF24L, 0xFFFF6B35L, true, "Sun Warmth", "Drift", "Glow", "Horizon Flare")
            "cross-process" in base || "selective color" in base -> BaseProfile(EffectKernel.COLOR_PULSE, 0.60f, 0.75f, 0.62f, 0.40f, 0.45f, 0xFF22D3EEL, 0xFFEC4899L, true, "Chroma", "Hue Shift", "Mix", "Invert Band")
            "matte film" in base -> BaseProfile(EffectKernel.FILM_GRAIN, 0.55f, 0.85f, 0.45f, 0.35f, 0.65f, 0xFFCBD5E1L, 0xFF64748BL, true, "Lift", "Grain", "Matte", "Soft Roll")

            // Light & Glow
            "neon edge" in base || "subject outline" in base || "contour trace" in base || "outline typography" in base || "neon sign" in base ->
                BaseProfile(EffectKernel.NEON_EDGES, 0.74f, 1.1f, 0.60f, 0.45f, 0.45f, 0xFF00E5FFL, 0xFFFF2E93L, true, "Edge Glow", "Pulse", "Spread", "Dual Edge")
            "anamorphic flare" in base -> BaseProfile(EffectKernel.ANAMORPHIC_FLARE, 0.72f, 0.9f, 0.68f, 0.40f, 0.50f, 0xFF38BDF8L, 0xFFFFFFFFL, true, "Streak", "Drift", "Core", "Cinema Blue")
            "light leak" in base -> BaseProfile(EffectKernel.LIGHT_LEAK, 0.70f, 0.85f, 0.60f, 0.35f, 0.58f, 0xFFFF6B35L, 0xFFFBBF24L, true, "Spread", "Flicker", "Feather", "Corner Flip")
            "film burn" in base -> BaseProfile(EffectKernel.FILM_BURN, 0.76f, 1.0f, 0.62f, 0.30f, 0.55f, 0xFFFF5E36L, 0xFFFFE066L, true, "Burn", "Pulse", "Feather", "Opposite Side")
            "halo glow" in base || "subject halo" in base -> BaseProfile(EffectKernel.HALATION_RING, 0.70f, 0.9f, 0.56f, 0.35f, 0.55f, 0xFFFF4D6DL, 0xFFFFB020L, true, "Radius", "Pulse", "Feather", "Inner Ring")
            "prismatic glint" in base || "prism refraction" in base || "rainbow refraction" in base ->
                BaseProfile(EffectKernel.PRISM_SHIFT, 0.66f, 1.15f, 0.65f, 0.45f, 0.50f, 0xFFD580FFL, 0xFF00E5FFL, true, "Dispersion", "Angle", "Spread", "Spectrum")
            "volumetric light rays" in base || "god-ray" in base || "lens starburst" in base || "sunbeam" in base ->
                BaseProfile(EffectKernel.STARBURST, 0.68f, 0.85f, 0.62f, 0.40f, 0.55f, 0xFFFFE066L, 0xFFFFB020L, true, "Ray Span", "Rotation", "Softness", "Multi Ray")
            "laser sweep" in base || "light sweep" in base || "light wrap" in base || "hud sweep" in base ->
                BaseProfile(EffectKernel.LIGHT_SWEEP, 0.72f, 1.1f, 0.50f, 0.30f, 0.45f, 0xFF00E5FFL, 0xFFFFFFFFL, true, "Beam Width", "Offset", "Sheen", "Reverse Sweep")
            "soft bloom" in base || "highlight bloom" in base || "dreamy diffusion" in base || "audio-driven glow" in base || "screen blend glow" in base || "silhouette glow" in base ->
                BaseProfile(EffectKernel.GLOW, 0.62f, 0.9f, 0.60f, 0.35f, 0.65f, 0xFFFDE68AL, 0xFF38BDF8L, true, "Radius", "Pulse", "Bloom", "Soft Veil")
            "soft spotlight" in base -> BaseProfile(EffectKernel.SPOTLIGHT_BEAM, 0.68f, 0.7f, 0.56f, 0.45f, 0.52f, 0xFFFDE047L, 0xFFFFFFFFL, true, "Cone", "Sway", "Falloff", "Dual Cone")

            // Blur & Focus
            "directional motion blur" in base || "pixel smear" in base || "whip pan" in base ->
                BaseProfile(EffectKernel.MOTION_BLUR, 0.66f, 1.35f, 0.62f, 0.45f, 0.45f, 0xFFFFFFFFL, 0xFF38BDF8L, true, "Streak", "Direction", "Trail", "Bi-Directional")
            "radial zoom blur" in base || "zoom through" in base || "snap zoom" in base || "push-in" in base || "pull-out" in base ->
                BaseProfile(EffectKernel.RADIAL_BLUR, 0.68f, 1.25f, 0.60f, 0.45f, 0.50f, 0xFF00E5FFL, 0xFFFFFFFFL, true, "Zoom Blur", "Spin", "Center Clear", "Inward Pull")
            "tilt-shift" in base || "split diopter" in base ->
                BaseProfile(EffectKernel.TILT_SHIFT, 0.70f, 0.55f, 0.52f, 0.50f, 0.55f, 0xFF7DD3FCL, 0xFFFFFFFFL, false, "Focus Band", "Focus Y", "Falloff", "Vertical Axis")
            "soft gaussian" in base || "focus pull" in base || "background defocus" in base || "soft focus" in base || "background separation" in base ->
                BaseProfile(EffectKernel.GAUSSIAN_BLUR, 0.60f, 0.6f, 0.58f, 0.40f, 0.62f, 0xFFE2E8F0L, 0xFF94A3B8L, false, "Radius", "Breath", "Feather", "Creamy")
            "kaleidoscope" in base -> BaseProfile(EffectKernel.KALEIDOSCOPE, 0.68f, 1.0f, 0.62f, 0.35f, 0.50f, 0xFFD580FFL, 0xFF00E5FFL, true, "Segments", "Spin", "Symmetry", "Mirror Flip")
            "swirl blur" in base || "spin transition" in base ->
                BaseProfile(EffectKernel.VORTEX_SWIRL, 0.70f, 1.4f, 0.60f, 0.35f, 0.50f, 0xFFD580FFL, 0xFF38BDF8L, true, "Arms", "Spin", "Twist", "Reverse Spin")

            // Distortion & Water
            "heat haze" in base || "wave distortion" in base || "turbulent displace" in base ->
                BaseProfile(EffectKernel.WAVE_WARP, 0.58f, 1.3f, 0.56f, 0.38f, 0.50f, 0xFFFBBF24L, 0xFF38BDF8L, true, "Frequency", "Phase", "Damping", "Vertical Wave")
            "liquid warp" in base || "fluid background" in base || "liquid shapes" in base || "liquid text" in base || "liquid chrome" in base ->
                BaseProfile(EffectKernel.LIQUID_MESH, 0.72f, 0.95f, 0.58f, 0.35f, 0.55f, 0xFF22D3EEL, 0xFFA855F7L, true, "Blob Scale", "Orbit", "Flow", "Chrome Sheen")
            "ripple" in base || "caustics" in base ->
                BaseProfile(EffectKernel.WATER_RIPPLE, 0.64f, 1.05f, 0.52f, 0.30f, 0.45f, 0xFF38BDF8L, 0xFFFFFFFFL, true, "Ripples", "Phase", "Ring Width", "Dual Drop")
            "fisheye" in base || "bulge" in base || "pinch" in base || "barrel lens" in base || "cosmic lens" in base ->
                BaseProfile(EffectKernel.LENS_DISTORTION, 0.68f, 0.85f, 0.62f, 0.42f, 0.48f, 0xFF38BDF8L, 0xFF10E878L, true, "Curvature", "Ring Size", "Edge Falloff", "Pinch Mode")
            "chromatic" in base || "edge aberration" in base || "rgb split" in base || "analog color bleed" in base ->
                BaseProfile(EffectKernel.CHROMATIC_ABERRATION, 0.66f, 1.15f, 0.56f, 0.35f, 0.42f, 0xFF00E5FFL, 0xFFFF2E63L, true, "Spread", "Angle", "Fringe", "Radial Split")
            "perspective twist" in base || "perspective tunnel" in base || "abstract tunnel" in base || "wormhole tunnel" in base ->
                BaseProfile(EffectKernel.TUNNEL_RINGS, 0.72f, 1.35f, 0.56f, 0.45f, 0.50f, 0xFFA855F7L, 0xFF00E5FFL, true, "Ring Count", "Depth", "Warp", "Reverse Flow")

            // Glitch, Digital, Retro & Analog
            "datamosh" in base || "digital tear" in base || "corrupted frame" in base || "glitch" in base && "tracking" !in base ->
                BaseProfile(EffectKernel.GLITCH_BLOCK, 0.72f, 1.6f, 0.62f, 0.45f, 0.42f, 0xFFFF4D6DL, 0xFF00E5FFL, true, "Slice Size", "Jitter", "Chaos", "Hard Block")
            "scanline" in base || "signal interference" in base || "retro tv roll" in base || "old broadcast" in base ->
                BaseProfile(EffectKernel.SCANLINES, 0.62f, 1.1f, 0.55f, 0.35f, 0.45f, 0xFF38BDF8L, 0xFF0F172AL, true, "Line Pitch", "Roll", "Static", "Thick Bars")
            "vhs tracking" in base || "vhs tape" in base ->
                BaseProfile(EffectKernel.VHS_TRACKING, 0.68f, 1.25f, 0.56f, 0.35f, 0.50f, 0xFF60A5FAL, 0xFFFF2E63L, true, "Tape Wear", "Roll", "Chroma", "Heavy Tracking")
            "crt monitor" in base || "retro computer" in base ->
                BaseProfile(EffectKernel.CRT_CURVATURE, 0.70f, 0.85f, 0.60f, 0.40f, 0.50f, 0xFF22D3EEL, 0xFF10E878L, true, "Bezel Curve", "Phosphor", "Vignette", "Green CRT")
            "bitcrush" in base || "pixel sort" in base || "pixel art" in base ->
                BaseProfile(EffectKernel.PIXELATE, 0.68f, 1.0f, 0.48f, 0.50f, 0.40f, 0xFF38BDF8L, 0xFFA855F7L, true, "Block Size", "Grid Alpha", "Quantize", "Hex Mode")

            // Particles & Nature
            "rain" in base -> BaseProfile(EffectKernel.RAINDROPS, 0.68f, 1.7f, 0.62f, 0.35f, 0.48f, 0xFF93C5FDL, 0xFFFFFFFFL, true, "Rainfall", "Wind Slant", "Streak", "Storm Heavy")
            "confetti" in base -> BaseProfile(EffectKernel.CONFETTI_FALL, 0.74f, 1.2f, 0.66f, 0.45f, 0.50f, 0xFFF472B6L, 0xFFFBBF24L, true, "Density", "Tumble", "Scale", "Wide Burst")
            "stardust" in base || "meteor" in base || "quantum" in base || "spark" in base || "firefly" in base ->
                BaseProfile(EffectKernel.SPARKLE_GLITTER, 0.72f, 1.25f, 0.60f, 0.40f, 0.52f, 0xFFFFFFFFL, 0xFFFFE066L, true, "Count", "Twinkle", "Flare Size", "Diamond")
            "dust motes" in base || "snowfall" in base || "ember" in base || "bubble" in base || "wind leaves" in base || "music particle" in base || "particle backdrop" in base ->
                BaseProfile(EffectKernel.PARTICLE_SPARK, 0.66f, 0.95f, 0.60f, 0.40f, 0.52f, 0xFFFFB020L, 0xFFFFFFFFL, true, "Density", "Drift", "Size", "Upward Float")

            // Film & Texture + Stylized
            "scratched film" in base || "gate weave" in base || "8mm" in base ->
                BaseProfile(EffectKernel.OLD_FILM_SCRATCH, 0.64f, 1.15f, 0.55f, 0.45f, 0.45f, 0xFFD6B98CL, 0xFFF59E0BL, true, "Scratches", "Flicker", "Weave", "Heavy Gate")
            "35mm grain" in base || "fine grain" in base || "color noise" in base || "animated noise" in base ->
                BaseProfile(EffectKernel.FILM_GRAIN, 0.54f, 1.0f, 0.52f, 0.40f, 0.45f, 0xFFF8FAACL, 0xFF94A3B8L, true, "Density", "Texture", "Chroma", "Coarse")
            "halftone" in base || "comic book" in base || "posterized" in base ->
                BaseProfile(EffectKernel.COMIC_INK_DOTS, 0.66f, 0.75f, 0.54f, 0.30f, 0.50f, 0xFF38BDF8L, 0xFFFFB020L, true, "Dot Grid", "Phase", "Dot Size", "Center Pop")
            "watercolor" in base || "oil paint" in base || "pencil sketch" in base || "ink bleed" in base ->
                BaseProfile(EffectKernel.SKETCH_CONTOUR, 0.68f, 0.55f, 0.60f, 0.35f, 0.48f, 0xFFF8FAFCL, 0xFF94A3B8L, true, "Ink Weight", "Hatching", "Wash", "Dark Ink")
            "paper" in base || "canvas" in base || "grunge" in base || "lens dirt" in base ->
                BaseProfile(EffectKernel.FROSTED_GLASS, 0.60f, 0.5f, 0.58f, 0.35f, 0.55f, 0xFFE2E8F0L, 0xFFD6B98CL, true, "Texture", "Grain", "Softness", "Heavy Fiber")

            // Motion Graphics, Sci-Fi, HUD, Audio-Reactive, Camera
            "speed lines" in base || "dynamic streaks" in base || "kinetic lines" in base ->
                BaseProfile(EffectKernel.SPEED_LINES, 0.72f, 1.6f, 0.62f, 0.45f, 0.45f, 0xFFFFFFFFL, 0xFF00E5FFL, true, "Density", "Clear Center", "Length", "Manga Bold")
            "grid" in base || "low-poly" in base || "geometric wallpaper" in base ->
                BaseProfile(EffectKernel.GRID_MATRIX, 0.62f, 0.95f, 0.52f, 0.30f, 0.45f, 0xFF10E878L, 0xFF38BDF8L, true, "Cell Size", "Scroll", "Line Width", "Isometric")
            "hologram" in base || "data stream" in base || "typewriter" in base || "kinetic typography" in base || "text trail" in base ->
                BaseProfile(EffectKernel.HOLOGRAM_SCAN, 0.68f, 1.2f, 0.56f, 0.32f, 0.48f, 0xFF00E5FFL, 0xFFD580FFL, true, "Scan Bars", "Drift", "Band Width", "Vertical Scan")
            "reticle" in base ->
                BaseProfile(EffectKernel.TARGET_RETICLE, 0.74f, 1.0f, 0.52f, 0.28f, 0.50f, 0xFF00E5FFL, 0xFFFF4D6DL, true, "Diameter", "Angle", "Arc Sweep", "Spin Lock")
            "hud" in base || "dashboard" in base || "corner brackets" in base || "scanner interface" in base || "alien interface" in base || "timecode" in base || "progress bar" in base ->
                BaseProfile(EffectKernel.VIEWFINDER_HUD, 0.76f, 1.0f, 0.55f, 0.45f, 0.45f, 0xFF00E5FFL, 0xFFFF4D6DL, true, "Bracket", "Pulse", "Detail", "Telemetry")
            "spectrum" in base || "waveform" in base || "cassette visualizer" in base ->
                BaseProfile(EffectKernel.AUDIO_SPECTRUM, 0.75f, 1.6f, 0.62f, 0.48f, 0.50f, 0xFF00E5FFL, 0xFFD580FFL, true, "Amplitude", "Spread", "Smoothing", "Mirror Bars")
            "beat pulse" in base || "zoom pulse" in base ->
                BaseProfile(EffectKernel.ZOOM_PULSE, 0.66f, 1.45f, 0.56f, 0.32f, 0.45f, 0xFFF43F5EL, 0xFF00E5FFL, true, "Pulse Depth", "Phase", "Decay", "Double Beat")
            "beat flash" in base || "light flash" in base || "lightning" in base ->
                BaseProfile(EffectKernel.STROBE_FLASH, 0.68f, 1.8f, 0.48f, 0.25f, 0.40f, 0xFFFFFFFFL, 0xFF38BDF8L, true, "Duty Cycle", "Phase", "Decay", "Soft Flash")
            "handheld shake" in base || "kick drum" in base || "camera roll" in base || "dutch angle" in base || "smooth dolly" in base || "orbit camera" in base || "speed ramp" in base || "freeze-frame" in base ->
                BaseProfile(EffectKernel.CAMERA_SHAKE, 0.56f, 1.15f, 0.52f, 0.35f, 0.45f, 0xFF38BDF8L, 0xFFD580FFL, true, "Amplitude", "Freq", "Smooth", "Handheld Drift")

            // Backgrounds, Atmospheric Mist, Masks, Framing, 3D
            "aurora" in base -> BaseProfile(EffectKernel.AURORA_RIBBONS, 0.70f, 0.85f, 0.60f, 0.35f, 0.55f, 0xFF10B981L, 0xFF38BDF8L, true, "Ribbon", "Sway", "Glow", "Polar Shift")
            "cloud" in base || "mist" in base -> BaseProfile(EffectKernel.FOG_MIST, 0.64f, 0.55f, 0.60f, 0.40f, 0.65f, 0xFFE2E8F0L, 0xFF94A3B8L, true, "Mist Depth", "Drift", "Softness", "High Fog")
            "starfield" in base || "cosmic nebula" in base -> BaseProfile(EffectKernel.STARFIELD_WARP, 0.76f, 1.2f, 0.65f, 0.48f, 0.50f, 0xFFF8FAFCL, 0xFF818CF8L, true, "Density", "Streak", "Depth", "Hyper Warp")
            "gradient mesh" in base || "fractal" in base || "plasma" in base ->
                BaseProfile(EffectKernel.PLASMA_WAVE, 0.72f, 1.0f, 0.56f, 0.40f, 0.52f, 0xFF38BDF8L, 0xFFD580FFL, true, "Scale", "Flow", "Blend", "Harmonic")
            "bokeh" in base -> BaseProfile(EffectKernel.BOKEH_BACKDROP, 0.64f, 0.75f, 0.60f, 0.35f, 0.58f, 0xFFFFB020L, 0xFFF472B6L, true, "Orb Size", "Motion", "Blur", "Hex Bokeh")
            "letterbox" in base -> BaseProfile(EffectKernel.CINEMA_BARS, 0.90f, 0.5f, 0.45f, 0.0f, 0.15f, 0xFF05070BL, 0xFFFFFFFFL, false, "Bar Height", "Soft Edge", "Margin", "2.39:1")
            "feathered" in base || "matte" in base || "mask" in base || "foreground cutout" in base ->
                BaseProfile(EffectKernel.EDGE_FEATHER, 0.70f, 0.5f, 0.58f, 0.35f, 0.60f, 0xFF090D16L, 0xFF38BDF8L, true, "Feather", "Corner", "Mask Mix", "Invert Matte")
            "split" in base || "mirror" in base || "reflection" in base ->
                BaseProfile(EffectKernel.MIRROR_SPLIT, 0.66f, 0.6f, 0.40f, 0.20f, 0.35f, 0xFF38BDF8L, 0xFFFF4D6DL, true, "Splits", "Tilt", "Offset", "Quad Split")
            "polaroid" in base || "floating" in base || "shadow lift" in base || "paper cutout" in base || "clay render" in base ->
                BaseProfile(EffectKernel.SHADOW_DROP, 0.72f, 0.45f, 0.52f, 0.40f, 0.55f, 0xFF00E5FFL, 0xFFFFFFFFL, true, "Depth", "Border", "Shadow", "Elevated")
            "3d" in base || "extrusion" in base || "volumetric cube" in base || "parallax" in base || "infinite room" in base || "depth" in base ->
                BaseProfile(EffectKernel.PRISM_BEAM, 0.68f, 1.0f, 0.58f, 0.35f, 0.50f, 0xFF38BDF8L, 0xFFD580FFL, true, "Depth", "Orbit", "Beam", "Perspective")
            "vignette" in base -> BaseProfile(EffectKernel.VIGNETTE, 0.68f, 0.8f, 0.58f, 0.45f, 0.55f, 0xFF0A0A0FL, 0xFF1E293BL, false, "Radius", "Feather", "Falloff", "Soft Oval")
            "sharpen" in base || "edge contrast" in base || "clean digital" in base || "highlight roll-off" in base ->
                BaseProfile(EffectKernel.SHARPEN_CLARITY, 0.60f, 0.4f, 0.65f, 0.30f, 0.40f, 0xFF38BDF8L, 0xFFFFFFFFL, false, "Clarity", "Highlight", "Roll-Off", "Micro Edge")

            else -> fallbackByCategory(category)
        }
    }

    private fun fallbackByCategory(category: String): BaseProfile = when (category) {
        "Color & Grading" -> BaseProfile(EffectKernel.DUOTONE_GRADE, 0.60f, 0.5f, 0.52f, 0.45f, 0.50f, 0xFF06B6D4L, 0xFFFFB020L, true)
        "Light & Glow" -> BaseProfile(EffectKernel.GLOW, 0.64f, 0.9f, 0.60f, 0.35f, 0.55f, 0xFFFFB020L, 0xFFFFFFFFL, true)
        "Blur & Focus" -> BaseProfile(EffectKernel.GAUSSIAN_BLUR, 0.60f, 0.6f, 0.58f, 0.40f, 0.60f, 0xFF7DD3FCL, 0xFFFFFFFFL, false)
        "Distortion" -> BaseProfile(EffectKernel.WAVE_WARP, 0.60f, 1.1f, 0.54f, 0.35f, 0.48f, 0xFF38BDF8L, 0xFFD580FFL, true)
        "Glitch & Digital" -> BaseProfile(EffectKernel.GLITCH_BLOCK, 0.70f, 1.5f, 0.60f, 0.40f, 0.45f, 0xFFFF4D6DL, 0xFF00E5FFL, true)
        "Particles" -> BaseProfile(EffectKernel.PARTICLE_SPARK, 0.68f, 1.0f, 0.60f, 0.40f, 0.50f, 0xFFFFB020L, 0xFFFFFFFFL, true)
        "Film & Texture" -> BaseProfile(EffectKernel.FILM_GRAIN, 0.56f, 1.0f, 0.52f, 0.40f, 0.48f, 0xFFD6B98CL, 0xFFF8FAFCL, true)
        "Motion Graphics" -> BaseProfile(EffectKernel.PRISM_BEAM, 0.68f, 1.2f, 0.58f, 0.35f, 0.50f, 0xFF00E5FFL, 0xFFD580FFL, true)
        "Transitions" -> BaseProfile(EffectKernel.LIGHT_SWEEP, 0.72f, 1.3f, 0.55f, 0.30f, 0.45f, 0xFF38BDF8L, 0xFFFFFFFFL, true)
        "3D & Depth" -> BaseProfile(EffectKernel.TUNNEL_RINGS, 0.68f, 1.0f, 0.56f, 0.40f, 0.50f, 0xFFA855F7L, 0xFF38BDF8L, true)
        "Typography" -> BaseProfile(EffectKernel.NEON_EDGES, 0.70f, 1.0f, 0.56f, 0.40f, 0.45f, 0xFF00E5FFL, 0xFFFFB020L, true)
        "Mask & Matte" -> BaseProfile(EffectKernel.EDGE_FEATHER, 0.70f, 0.5f, 0.56f, 0.35f, 0.58f, 0xFF090D16L, 0xFF38BDF8L, true)
        "Backgrounds" -> BaseProfile(EffectKernel.PLASMA_WAVE, 0.72f, 0.95f, 0.56f, 0.40f, 0.52f, 0xFF38BDF8L, 0xFFD580FFL, true)
        "Stylized Looks" -> BaseProfile(EffectKernel.COMIC_INK_DOTS, 0.66f, 0.8f, 0.55f, 0.35f, 0.50f, 0xFF38BDF8L, 0xFFFFB020L, true)
        "Nature & Weather" -> BaseProfile(EffectKernel.FOG_MIST, 0.65f, 0.8f, 0.58f, 0.40f, 0.58f, 0xFF34D399L, 0xFFBAE6FDL, true)
        "Sci-Fi & Space" -> BaseProfile(EffectKernel.STARFIELD_WARP, 0.74f, 1.2f, 0.62f, 0.45f, 0.50f, 0xFF00E5FFL, 0xFFA855F7L, true)
        "Retro & Analog" -> BaseProfile(EffectKernel.VHS_CHROMA_SHIFT, 0.68f, 1.2f, 0.55f, 0.35f, 0.48f, 0xFFFF2E63L, 0xFF00E5FFL, true)
        "Camera & Movement" -> BaseProfile(EffectKernel.CAMERA_SHAKE, 0.58f, 1.2f, 0.52f, 0.35f, 0.45f, 0xFFD580FFL, 0xFF38BDF8L, true)
        "Lens & Optical" -> BaseProfile(EffectKernel.LENS_DISTORTION, 0.66f, 0.9f, 0.58f, 0.40f, 0.50f, 0xFF38BDF8L, 0xFFFFFFFFL, true)
        "Compositing" -> BaseProfile(EffectKernel.AMBIENT_BACKDROP, 0.64f, 0.85f, 0.55f, 0.40f, 0.55f, 0xFF00E5FFL, 0xFFD580FFL, true)
        "Audio-Reactive" -> BaseProfile(EffectKernel.AUDIO_SPECTRUM, 0.74f, 1.5f, 0.60f, 0.45f, 0.50f, 0xFF00E5FFL, 0xFFF43F5EL, true)
        "Portrait & Subject" -> BaseProfile(EffectKernel.HALATION_RING, 0.66f, 0.85f, 0.55f, 0.35f, 0.55f, 0xFFF472B6L, 0xFFFFE066L, true)
        "UI & Overlay" -> BaseProfile(EffectKernel.VIEWFINDER_HUD, 0.74f, 1.0f, 0.55f, 0.45f, 0.45f, 0xFF00E5FFL, 0xFFFBBF24L, true)
        else -> BaseProfile(EffectKernel.SHARPEN_CLARITY, 0.60f, 0.5f, 0.60f, 0.35f, 0.45f, 0xFF38BDF8L, 0xFFFFFFFFL, false)
    }

    private fun applyTreatment(base: BaseProfile, treatment: String, seed: Int): BaseProfile {
        val phaseShift = ((seed % 7) * 0.04f)
        val t = when (treatment) {
            "subtle" -> base.copy(intensity = base.intensity * 0.48f, speed = base.speed * 0.75f, paramC = (base.paramC + 0.16f).coerceIn(0f, 1f))
            "intense" -> base.copy(intensity = (base.intensity + 0.25f).coerceIn(0.76f, 0.96f), paramA = (base.paramA + 0.18f).coerceIn(0f, 1f))
            "soft" -> base.copy(intensity = base.intensity * 0.74f, paramC = 0.84f, defaultVariantEnabled = false)
            "hard" -> base.copy(intensity = (base.intensity + 0.20f).coerceIn(0.75f, 0.94f), paramC = 0.16f, defaultVariantEnabled = true)
            "slow" -> base.copy(speed = (base.speed * 0.42f).coerceIn(0.15f, 2.5f))
            "fast" -> base.copy(speed = (base.speed * 1.85f).coerceIn(0.6f, 2.9f))
            "mini" -> base.copy(intensity = base.intensity * 0.68f, paramA = 0.26f, paramC = 0.28f)
            "wide" -> base.copy(paramA = 0.86f, paramC = 0.74f, intensity = (base.intensity + 0.08f).coerceIn(0f, 1f))
            "fine" -> base.copy(paramA = 0.84f, paramC = 0.22f, intensity = base.intensity * 0.82f)
            "ultra" -> base.copy(intensity = 0.94f, paramA = 0.90f, speed = (base.speed * 1.28f).coerceIn(0.2f, 2.9f))
            "warm" -> base.copy(colorHex = 0xFFFFB020L, secondaryColorHex = 0xFFFF5722L, supportsSecondaryColor = true)
            "cool" -> base.copy(colorHex = 0xFF38BDF8L, secondaryColorHex = 0xFF818CF8L, supportsSecondaryColor = true)
            "monochrome" -> base.copy(colorHex = 0xFFE2E8F0L, secondaryColorHex = 0xFF64748BL, supportsSecondaryColor = true)
            "pastel" -> base.copy(colorHex = 0xFFF9A8D4L, secondaryColorHex = 0xFFA5F3FCL, supportsSecondaryColor = true, intensity = base.intensity * 0.82f)
            "neon" -> base.copy(colorHex = 0xFF00E5FFL, secondaryColorHex = 0xFFFF2E93L, supportsSecondaryColor = true, intensity = (base.intensity + 0.14f).coerceIn(0f, 0.95f))
            "metallic" -> base.copy(colorHex = 0xFFCBD5E1L, secondaryColorHex = 0xFFF59E0BL, supportsSecondaryColor = true, paramC = 0.30f)
            "glass" -> base.copy(colorHex = 0xFFBAE6FDL, secondaryColorHex = 0xFFFFFFFFL, supportsSecondaryColor = true, paramC = 0.72f)
            "liquid" -> base.copy(colorHex = 0xFF22D3EEL, secondaryColorHex = 0xFF38BDF8L, supportsSecondaryColor = true, speed = (base.speed * 1.15f).coerceIn(0.2f, 2.9f))
            "electric" -> base.copy(colorHex = 0xFF00E5FFL, secondaryColorHex = 0xFFA855F7L, supportsSecondaryColor = true, speed = (base.speed * 1.45f).coerceIn(0.2f, 2.9f), intensity = (base.intensity + 0.12f).coerceIn(0f, 0.95f))
            "dream" -> base.copy(colorHex = 0xFFFDE68AL, secondaryColorHex = 0xFFF472B6L, supportsSecondaryColor = true, paramC = 0.88f, speed = (base.speed * 0.65f).coerceIn(0.15f, 2.5f))
            "retro" -> base.copy(colorHex = 0xFFF59E0BL, secondaryColorHex = 0xFFEF4444L, supportsSecondaryColor = true, paramA = (base.paramA + 0.10f).coerceIn(0f, 1f))
            "futuristic" -> base.copy(colorHex = 0xFF00E5FFL, secondaryColorHex = 0xFF10E878L, supportsSecondaryColor = true, speed = (base.speed * 1.2f).coerceIn(0.2f, 2.9f))
            "organic" -> base.copy(colorHex = 0xFF34D399L, secondaryColorHex = 0xFFFBBF24L, supportsSecondaryColor = true, speed = (base.speed * 0.82f).coerceIn(0.2f, 2.5f), paramC = 0.68f)
            "geometric" -> base.copy(paramA = 0.76f, paramC = 0.22f, defaultVariantEnabled = true)
            "minimal" -> base.copy(intensity = base.intensity * 0.56f, paramA = 0.34f)
            "maximal" -> base.copy(intensity = 0.92f, paramA = 0.92f, paramB = 0.76f)
            "clean" -> base.copy(colorHex = 0xFFF8FAFCL, paramC = 0.18f, intensity = base.intensity * 0.80f)
            "grungy" -> base.copy(colorHex = 0xFFD97706L, secondaryColorHex = 0xFF78350FL, supportsSecondaryColor = true, paramA = 0.80f, intensity = 0.82f)
            "glowing" -> base.copy(colorHex = 0xFF38BDF8L, secondaryColorHex = 0xFFFFFFFFL, supportsSecondaryColor = true, intensity = (base.intensity + 0.16f).coerceIn(0f, 0.95f), paramC = 0.78f)
            "matte" -> base.copy(colorHex = 0xFF94A3B8L, paramC = 0.62f, intensity = base.intensity * 0.68f)
            "vertical" -> base.copy(paramB = 0.25f, defaultVariantEnabled = true)
            "horizontal" -> base.copy(paramB = 0.50f, defaultVariantEnabled = false)
            "diagonal" -> base.copy(paramB = 0.38f, paramA = (base.paramA + 0.08f).coerceIn(0f, 1f))
            "circular" -> base.copy(paramB = 0.65f, paramC = 0.60f, defaultVariantEnabled = true)
            "radial" -> base.copy(paramB = 0.72f, paramA = (base.paramA + 0.14f).coerceIn(0f, 1f))
            "layered" -> base.copy(intensity = (base.intensity + 0.10f).coerceIn(0f, 0.95f), paramC = 0.66f, supportsSecondaryColor = true)
            "framed" -> base.copy(paramA = 0.46f, paramC = 0.34f, defaultVariantEnabled = true)
            "floating" -> base.copy(speed = (base.speed * 0.75f).coerceIn(0.2f, 2.5f), paramC = 0.64f)
            "mirrored" -> base.copy(paramB = 0.55f, defaultVariantEnabled = true, supportsSecondaryColor = true)
            "split" -> base.copy(paramB = 0.48f, paramA = 0.52f, defaultVariantEnabled = true, supportsSecondaryColor = true)
            else -> base
        }
        return t.copy(
            intensity = t.intensity.coerceIn(0.20f, 0.98f),
            speed = t.speed.coerceIn(0.15f, 2.95f),
            paramA = t.paramA.coerceIn(0.10f, 0.98f),
            paramB = ((t.paramB + phaseShift) % 1.0f).coerceIn(0.05f, 0.95f),
            paramC = t.paramC.coerceIn(0.08f, 0.95f)
        )
    }
}
