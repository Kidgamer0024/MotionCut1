package com.example.engine

import android.graphics.Bitmap
import android.util.Log
import com.example.model.ColorGradingSettings
import com.example.model.ColorWheelValue
import com.example.model.EffectType
import com.example.model.LutPreset
import com.example.model.MaskConfig
import com.example.model.MaskShapeType
import com.example.model.MaskVertex
import com.example.model.VideoEffect
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.util.UUID

private const val TAG = "AiVideoToolsManager"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

data class AiCutoutResult(
    val mask: MaskConfig,
    val subjectLabel: String,
    val auraColorHex: Long,
    val confidence: Float
)

data class AiCaptionItem(
    val text: String,
    val startOffsetMs: Long,
    val durationMs: Long,
    val colorHex: Long,
    val isEmphasis: Boolean
)

data class AiSceneSuggestion(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val splitTimeMs: Long,
    val transitionVibe: String,
    val rationale: String
)

data class AiDepthCloudResult(
    val depthMask: MaskConfig,
    val depthEffect: VideoEffect,
    val parallaxScale: Float,
    val summary: String
)

data class AiUpscaleProfile(
    val contrastBoost: Float,
    val saturationBoost: Float,
    val clarityNote: String
)

open class AiVideoToolsManager {

    private fun createJsonModel(
        modelName: String,
        level: ThinkingLevel,
        schema: Schema,
        maxTokens: Int = 4096
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        generationConfig = generationConfig {
            responseMimeType = "application/json"
            responseSchema = schema
            maxOutputTokens = maxTokens
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
        }
    )

    private val cutoutSchema by lazy {
        val vertexSchema = Schema.obj(
            properties = mapOf(
                "x" to Schema.double(description = "Normalized offset X from -220 to 220"),
                "y" to Schema.double(description = "Normalized offset Y from -220 to 220")
            )
        )
        Schema.obj(
            properties = mapOf(
                "subject" to Schema.string(description = "Identified primary subject name"),
                "confidence" to Schema.double(description = "Segmentation confidence 0.5 to 1.0"),
                "featherPx" to Schema.double(description = "Mask edge feathering in px 2.0 to 30.0"),
                "expansion" to Schema.double(description = "Mask expansion in px -20.0 to 30.0"),
                "auraColorHex" to Schema.string(description = "ARGB hex string e.g. 0xFF00E5FF"),
                "vertices" to Schema.array(
                    items = vertexSchema,
                    description = "5 to 8 polygon vertices outlining the subject"
                )
            )
        )
    }

    private val cutoutPrimaryModel by lazy {
        createJsonModel(PRIMARY_MODEL, ThinkingLevel.LOW, cutoutSchema)
    }
    private val cutoutFallbackModel by lazy {
        createJsonModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, cutoutSchema)
    }

    private val colorGradeSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "styleName" to Schema.string(description = "Descriptive film style title"),
                "exposure" to Schema.double(description = "Exposure adjustment from -1.5 to 1.5"),
                "contrast" to Schema.double(description = "Contrast multiplier from 0.8 to 1.8"),
                "temperature" to Schema.double(description = "Color temperature from -80 to 80 (negative cool, positive warm)"),
                "tint" to Schema.double(description = "Tint from -50 to 50 (negative green, positive magenta)"),
                "saturation" to Schema.double(description = "Saturation multiplier from 0.0 to 1.8"),
                "vignette" to Schema.double(description = "Vignette percentage from 0 to 80"),
                "liftHue" to Schema.double(description = "Shadows hue angle in degrees 0 to 360"),
                "liftSat" to Schema.double(description = "Shadows saturation 0.0 to 0.8"),
                "gainHue" to Schema.double(description = "Highlights hue angle in degrees 0 to 360"),
                "gainSat" to Schema.double(description = "Highlights saturation 0.0 to 0.8"),
                "recommendedLut" to Schema.string(description = "One of TEAL_AND_ORANGE, CYBER_NEON, BLEACH_BYPASS, KODACHROME, FUJI_ETERNA, GOLDEN_HOUR, BLACK_AND_GOLD, NONE")
            )
        )
    }

    private val colorGradePrimaryModel by lazy {
        createJsonModel(PRIMARY_MODEL, ThinkingLevel.LOW, colorGradeSchema)
    }
    private val colorGradeFallbackModel by lazy {
        createJsonModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, colorGradeSchema)
    }

    private val captionSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "captions" to Schema.array(
                    items = Schema.obj(
                        properties = mapOf(
                            "text" to Schema.string(description = "Short punchy caption (1-4 words)"),
                            "startMs" to Schema.integer(description = "Start offset in ms"),
                            "durationMs" to Schema.integer(description = "Duration in ms"),
                            "isEmphasis" to Schema.boolean(description = "Whether to emphasize with accent color")
                        )
                    )
                )
            )
        )
    }

    private val captionPrimaryModel by lazy {
        createJsonModel(PRIMARY_MODEL, ThinkingLevel.LOW, captionSchema, maxTokens = 8192)
    }
    private val captionFallbackModel by lazy {
        createJsonModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, captionSchema, maxTokens = 8192)
    }

    private val depthSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "depthFocusScale" to Schema.double(description = "Focus mask scale 0.40 to 0.95"),
                "featherPx" to Schema.double(description = "Bokeh edge feather px 8.0 to 45.0"),
                "parallaxScale" to Schema.double(description = "Parallax zoom multiplier 1.02 to 1.18"),
                "hazeIntensity" to Schema.double(description = "Atmospheric glow intensity 0.15 to 0.85"),
                "summary" to Schema.string(description = "Concise depth separation summary")
            )
        )
    }

    private val depthPrimaryModel by lazy {
        createJsonModel(PRIMARY_MODEL, ThinkingLevel.LOW, depthSchema)
    }
    private val depthFallbackModel by lazy {
        createJsonModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, depthSchema)
    }

    private val upscaleSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "contrastBoost" to Schema.double(description = "Micro-contrast multiplier 1.0 to 1.35"),
                "saturationBoost" to Schema.double(description = "Vibrance/saturation multiplier 1.0 to 1.25"),
                "clarityNote" to Schema.string(description = "Concise detail enhancement summary")
            )
        )
    }

    private val upscalePrimaryModel by lazy {
        createJsonModel(PRIMARY_MODEL, ThinkingLevel.LOW, upscaleSchema)
    }
    private val upscaleFallbackModel by lazy {
        createJsonModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, upscaleSchema)
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun streamJsonWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        promptContent: Content
    ): String {
        suspend fun collectStream(model: GenerativeModel): String {
            val buffer = StringBuilder()
            model.generateContentStream(promptContent).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            return buffer.toString()
        }

        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { collectStream(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model ($PRIMARY_MODEL) timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back to $FALLBACK_MODEL", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model ($PRIMARY_MODEL) hit transient error; falling back to $FALLBACK_MODEL", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { collectStream(fallback) }
    }

    /**
     * AI Background Removal & Subject Segmentation:
     * Analyzes video scene semantics (and optional video/image frame bitmap) via Gemini API
     * and generates an AI polygon mask with soft edge feathering.
     */
    open suspend fun removeBackgroundAndGenerateMask(
        clipTitle: String,
        targetSubject: String,
        cutoutMode: String,
        frameBitmap: Bitmap? = null
    ): AiCutoutResult = withContext(Dispatchers.IO) {
        val prompt = """
            You are an advanced mobile video compositor AI for video subject isolation and background removal.
            Video Clip: "$clipTitle"
            Target Subject: "$targetSubject"
            Cutout Mode: "$cutoutMode"
            ${if (frameBitmap != null) "Analyze the attached frame image and outline the main foreground subject." else "Analyze the primary subject implied by this clip and outline it."}
        """.trimIndent()

        try {
            val jsonString = streamJsonWithFallback(
                primary = cutoutPrimaryModel,
                fallback = cutoutFallbackModel,
                promptContent = content {
                    if (frameBitmap != null) image(frameBitmap)
                    text(prompt)
                }
            ).takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("Gemini returned an empty response for subject cutout.")
            val json = JSONObject(jsonString)

            val subject = json.optString("subject", targetSubject).ifBlank { targetSubject }
            val conf = json.optDouble("confidence", 0.92).toFloat().coerceIn(0.4f, 1.0f)
            val feather = json.optDouble("featherPx", 10.0).toFloat().coerceIn(0f, 40f)
            val expansion = json.optDouble("expansion", 0.0).toFloat().coerceIn(-30f, 40f)

            val auraHexStr = json.optString("auraColorHex", "0xFF00E5FF")
            val auraColorHex = runCatching { java.lang.Long.decode(auraHexStr) }.getOrDefault(0xFF00E5FFL)

            val vertices = mutableListOf<MaskVertex>()
            val verticesArr = json.optJSONArray("vertices")
            if (verticesArr != null) {
                for (i in 0 until verticesArr.length()) {
                    val vObj = verticesArr.optJSONObject(i) ?: continue
                    vertices.add(
                        MaskVertex(
                            x = vObj.optDouble("x", 0.0).toFloat().coerceIn(-240f, 240f),
                            y = vObj.optDouble("y", 0.0).toFloat().coerceIn(-240f, 240f)
                        )
                    )
                }
            }
            if (vertices.size < 3) {
                throw IllegalStateException("Gemini returned insufficient polygon vertices (${vertices.size}).")
            }

            val generatedMask = MaskConfig(
                name = "AI Cutout ($subject)",
                shapeType = MaskShapeType.FREEFORM_POLYGON,
                isEnabled = true,
                isInverted = false,
                featherPx = feather,
                expansion = expansion,
                vertices = vertices
            )

            AiCutoutResult(
                mask = generatedMask,
                subjectLabel = subject,
                auraColorHex = auraColorHex,
                confidence = conf
            )
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Gemini AI cutout timed out", e)
            throw IllegalStateException("Gemini AI cutout timed out. Please retry.", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Gemini AI background removal failed", e)
            throw e
        }
    }

    /**
     * AI Colorist & Look Matcher:
     * Generates 3-Way color wheels, contrast, temperature, and LUT curves using Gemini AI.
     */
    open suspend fun generateAiColorGrade(
        clipTitle: String,
        desiredMood: String,
        frameBitmap: Bitmap? = null
    ): ColorGradingSettings = withContext(Dispatchers.IO) {
        val prompt = buildString {
            append("You are a professional Hollywood colorist. ")
            append("Create an advanced color grade for the clip '$clipTitle' achieving the aesthetic look: '$desiredMood'.")
            if (frameBitmap != null) {
                append(" Calibrate exposure, temperature, and color wheels based on the attached reference frame.")
            }
        }

        try {
            val jsonString = streamJsonWithFallback(
                primary = colorGradePrimaryModel,
                fallback = colorGradeFallbackModel,
                promptContent = content {
                    if (frameBitmap != null) image(frameBitmap)
                    text(prompt)
                }
            ).takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("Gemini returned an empty response for color grading.")
            val json = JSONObject(jsonString)

            val exp = json.optDouble("exposure", 0.0).toFloat().coerceIn(-1.5f, 1.5f)
            val cont = json.optDouble("contrast", 1.0).toFloat().coerceIn(0.7f, 1.8f)
            val temp = json.optDouble("temperature", 0.0).toFloat().coerceIn(-80f, 80f)
            val tint = json.optDouble("tint", 0.0).toFloat().coerceIn(-50f, 50f)
            val sat = json.optDouble("saturation", 1.0).toFloat().coerceIn(0.1f, 1.8f)
            val vig = json.optDouble("vignette", 0.0).toFloat().coerceIn(0f, 80f)

            val liftHue = json.optDouble("liftHue", 0.0).toFloat().coerceIn(0f, 360f)
            val liftSat = json.optDouble("liftSat", 0.0).toFloat().coerceIn(0f, 0.8f)
            val gainHue = json.optDouble("gainHue", 0.0).toFloat().coerceIn(0f, 360f)
            val gainSat = json.optDouble("gainSat", 0.0).toFloat().coerceIn(0f, 0.8f)

            val lutName = json.optString("recommendedLut", "TEAL_AND_ORANGE").uppercase()
            val matchedLut = LutPreset.entries.find { it.name == lutName } ?: LutPreset.TEAL_AND_ORANGE

            ColorGradingSettings(
                exposure = exp,
                contrast = cont,
                temperature = temp,
                tint = tint,
                saturation = sat,
                vignette = vig,
                lift = ColorWheelValue(hue = liftHue, saturation = liftSat, luminance = -0.05f),
                gain = ColorWheelValue(hue = gainHue, saturation = gainSat, luminance = 0.08f),
                lutPreset = matchedLut,
                lutIntensity = 0.9f
            )
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Gemini AI color grading timed out", e)
            throw IllegalStateException("Gemini AI color grading timed out. Please retry.", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Gemini AI color grading failed", e)
            throw e
        }
    }

    /**
     * AI Kinetic Captions & Viral Subtitle Generator:
     * Generates timed text phrases with emphasis highlights via Gemini AI.
     */
    open suspend fun generateKineticCaptions(
        sceneDescription: String,
        styleTheme: String,
        frameBitmap: Bitmap? = null
    ): List<AiCaptionItem> = withContext(Dispatchers.IO) {
        val prompt = buildString {
            append("Generate punchy mobile video captions (1-4 words each) timed for a clip about: '$sceneDescription', in the style: '$styleTheme'.")
            if (frameBitmap != null) {
                append(" Reference the visual scene in the attached frame.")
            }
        }

        try {
            val jsonString = streamJsonWithFallback(
                primary = captionPrimaryModel,
                fallback = captionFallbackModel,
                promptContent = content {
                    if (frameBitmap != null) image(frameBitmap)
                    text(prompt)
                }
            ).takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("Gemini returned an empty response for captions.")
            val json = JSONObject(jsonString)
            val captionsArr = json.getJSONArray("captions")
            val result = mutableListOf<AiCaptionItem>()

            for (i in 0 until captionsArr.length()) {
                val item = captionsArr.getJSONObject(i)
                val text = item.getString("text")
                if (text.isBlank()) continue
                val start = item.optLong("startMs", i * 1500L).coerceAtLeast(0L)
                val dur = item.optLong("durationMs", 1200L).coerceAtLeast(350L)
                val isEmp = item.optBoolean("isEmphasis", i % 2 == 0)

                val color = if (isEmp) 0xFF00E5FF else 0xFFFFFFFF
                result.add(
                    AiCaptionItem(
                        text = text,
                        startOffsetMs = start,
                        durationMs = dur,
                        colorHex = color,
                        isEmphasis = isEmp
                    )
                )
            }
            if (result.isEmpty()) {
                throw IllegalStateException("Gemini generated zero caption items.")
            }
            result
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Gemini AI caption generation timed out", e)
            throw IllegalStateException("Gemini AI caption generation timed out. Please retry.", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Gemini AI caption generation failed", e)
            throw e
        }
    }

    /**
     * Cloud Depth Map & 3D Parallax Synthesis:
     * Uses Gemini AI to estimate foreground/background depth planes and generate a soft oval depth mask + bokeh diffusion pass.
     */
    open suspend fun generateCloudDepthPass(
        clipTitle: String,
        focusSubject: String = "Foreground Subject",
        frameBitmap: Bitmap? = null
    ): AiDepthCloudResult = withContext(Dispatchers.IO) {
        val prompt = """
            You are a cloud computer-vision depth estimation engine for mobile video editing.
            Clip: "$clipTitle"
            Focus Plane: "$focusSubject"
            ${if (frameBitmap != null) "Estimate foreground/background depth separation from the attached frame." else "Estimate optimal foreground/background depth separation parameters."}
        """.trimIndent()

        try {
            val jsonString = streamJsonWithFallback(
                primary = depthPrimaryModel,
                fallback = depthFallbackModel,
                promptContent = content {
                    if (frameBitmap != null) image(frameBitmap)
                    text(prompt)
                }
            ).takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("Gemini returned an empty response for depth pass.")
            val json = JSONObject(jsonString)

            val focusScale = json.optDouble("depthFocusScale", 0.72).toFloat().coerceIn(0.4f, 0.95f)
            val feather = json.optDouble("featherPx", 26.0).toFloat().coerceIn(8f, 45f)
            val parallax = json.optDouble("parallaxScale", 1.06).toFloat().coerceIn(1.02f, 1.18f)
            val haze = json.optDouble("hazeIntensity", 0.42).toFloat().coerceIn(0.15f, 0.85f)
            val summary = json.optString("summary", "Cloud Depth Map applied (2-plane parallax & bokeh)")
                .ifBlank { "Cloud Depth Map applied (2-plane parallax & bokeh)" }

            AiDepthCloudResult(
                depthMask = MaskConfig(
                    name = "Cloud Depth Focus",
                    shapeType = MaskShapeType.ELLIPSE,
                    isEnabled = true,
                    isInverted = false,
                    featherPx = feather,
                    scaleX = focusScale,
                    scaleY = focusScale
                ),
                depthEffect = VideoEffect(
                    type = EffectType.GLOW,
                    isEnabled = true,
                    intensity = haze,
                    speed = 0.8f
                ),
                parallaxScale = parallax,
                summary = summary
            )
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Gemini cloud depth estimation timed out", e)
            throw IllegalStateException("Gemini depth estimation timed out. Please retry.", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Gemini cloud depth estimation failed", e)
            throw e
        }
    }

    /**
     * AI Super-Resolution Detail Enhancement:
     * Computes micro-contrast and vibrance tuning paired with timeline output resolution upscale via Gemini AI.
     */
    open suspend fun generateHdUpscaleProfile(
        clipTitle: String,
        targetResolutionLabel: String,
        frameBitmap: Bitmap? = null
    ): AiUpscaleProfile = withContext(Dispatchers.IO) {
        val prompt = """
            You are an AI video super-resolution & remastering engine.
            Clip: "$clipTitle"
            Target Output: "$targetResolutionLabel"
            ${if (frameBitmap != null) "Inspect the attached frame sharpness and color dynamic range to recommend micro-contrast and vibrance boost values." else "Recommend micro-contrast and vibrance boost values calibrated for the target output."}
        """.trimIndent()

        try {
            val jsonString = streamJsonWithFallback(
                primary = upscalePrimaryModel,
                fallback = upscaleFallbackModel,
                promptContent = content {
                    if (frameBitmap != null) image(frameBitmap)
                    text(prompt)
                }
            ).takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("Gemini returned an empty response for HD upscale.")
            val json = JSONObject(jsonString)
            AiUpscaleProfile(
                contrastBoost = json.optDouble("contrastBoost", 1.12).toFloat().coerceIn(1.0f, 1.35f),
                saturationBoost = json.optDouble("saturationBoost", 1.08).toFloat().coerceIn(1.0f, 1.25f),
                clarityNote = json.optString("clarityNote", "Remastered in $targetResolutionLabel")
                    .ifBlank { "Remastered in $targetResolutionLabel" }
            )
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Gemini AI HD upscale profile timed out", e)
            throw IllegalStateException("Gemini HD upscale timed out. Please retry.", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Gemini AI HD upscale profile failed", e)
            throw e
        }
    }
}
