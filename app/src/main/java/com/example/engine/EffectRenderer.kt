package com.example.engine

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import com.example.model.EffectKernel
import com.example.model.VideoEffect
import com.example.ui.theme.KeyframeViolet
import com.example.ui.theme.MotionCyan
import com.example.ui.theme.PlayheadAmber
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Renders live visual effect overlays for any applied [VideoEffect] kernel
 * inside [VideoMonitorCanvas]. Supports animated phase progression during playback.
 */
object EffectRenderer {

    fun DrawScope.drawEffectOverlay(
        effect: VideoEffect,
        canvasW: Float,
        canvasH: Float,
        currentTimeMs: Long
    ) {
        if (!effect.isEnabled || effect.intensity <= 0.01f) return
        val intensity = effect.intensity.coerceIn(0f, 1f)
        val timePhase = (currentTimeMs / 1000f) * effect.speed + effect.paramB * 6.28f
        val detail = effect.paramA.coerceIn(0.05f, 1f)
        val fxColor = Color(effect.colorHex)

        when (effect.effectiveKernel) {
            EffectKernel.SCANLINES -> {
                val spacing = (14f - detail * 9f).coerceAtLeast(4f).dp.toPx()
                val offset = ((timePhase * 12f) % spacing)
                var ly = -canvasH / 2f + offset
                while (ly < canvasH / 2f) {
                    drawLine(
                        color = fxColor.copy(alpha = intensity * 0.38f),
                        start = Offset(-canvasW / 2f, ly),
                        end = Offset(canvasW / 2f, ly),
                        strokeWidth = 2f
                    )
                    ly += spacing
                }
            }

            EffectKernel.CHROMATIC_ABERRATION, EffectKernel.PRISM_SHIFT -> {
                val shift = intensity * (6f + detail * 14f).dp.toPx()
                val angle = timePhase * 0.5f
                val dx = cos(angle) * shift
                val dy = sin(angle) * shift * 0.35f
                drawRect(
                    color = fxColor.copy(alpha = 0.14f * intensity),
                    topLeft = Offset(-canvasW / 2f - dx, -canvasH / 2f - dy),
                    size = Size(canvasW, canvasH)
                )
                drawRect(
                    color = Color(0xFFFF2E63).copy(alpha = 0.14f * intensity),
                    topLeft = Offset(-canvasW / 2f + dx, -canvasH / 2f + dy),
                    size = Size(canvasW, canvasH)
                )
            }

            EffectKernel.GLOW -> {
                val radius = canvasW * (0.45f + detail * 0.40f)
                val pulse = 0.85f + 0.15f * sin(timePhase)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.18f * intensity * pulse),
                            fxColor.copy(alpha = 0.14f * intensity * pulse),
                            Color.Transparent
                        ),
                        center = Offset.Zero,
                        radius = radius
                    ),
                    radius = radius,
                    center = Offset.Zero
                )
            }

            EffectKernel.LIGHT_SWEEP -> {
                val sweepProgress = ((timePhase * 0.45f) % 1.4f) - 0.2f
                val sweepX = -canvasW / 2f + sweepProgress * canvasW
                val barW = canvasW * (0.14f + detail * 0.22f)
                rotate(degrees = 22f) {
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.White.copy(alpha = 0.32f * intensity),
                                fxColor.copy(alpha = 0.22f * intensity),
                                Color.Transparent
                            ),
                            startX = sweepX - barW / 2f,
                            endX = sweepX + barW / 2f
                        ),
                        topLeft = Offset(sweepX - barW / 2f, -canvasH),
                        size = Size(barW, canvasH * 2f)
                    )
                }
            }

            EffectKernel.MOTION_BLUR -> {
                val streaks = (4 + (detail * 8).toInt()).coerceAtMost(12)
                for (i in 0 until streaks) {
                    val yOff = (-canvasH * 0.38f) + (i / streaks.toFloat()) * (canvasH * 0.76f)
                    val dx = sin(timePhase + i) * 18f * intensity
                    drawLine(
                        color = fxColor.copy(alpha = 0.12f * intensity),
                        start = Offset(-canvasW * 0.45f + dx, yOff),
                        end = Offset(canvasW * 0.45f + dx, yOff),
                        strokeWidth = 3.dp.toPx()
                    )
                }
            }

            EffectKernel.GAUSSIAN_BLUR -> {
                val layers = 3
                for (l in 1..layers) {
                    val scaleFrac = 0.90f - l * 0.12f
                    drawRoundRect(
                        color = fxColor.copy(alpha = (0.09f + detail * 0.10f) * intensity / l),
                        topLeft = Offset(-canvasW * scaleFrac / 2f, -canvasH * scaleFrac / 2f),
                        size = Size(canvasW * scaleFrac, canvasH * scaleFrac),
                        cornerRadius = CornerRadius((18f * l).dp.toPx())
                    )
                }
            }

            EffectKernel.RADIAL_BLUR -> {
                val rings = (3 + (detail * 5).toInt()).coerceIn(3, 8)
                for (i in 1..rings) {
                    val radius = (minOf(canvasW, canvasH) * 0.12f) * i
                    drawCircle(
                        color = fxColor.copy(alpha = (0.18f / i) * intensity),
                        radius = radius,
                        center = Offset.Zero,
                        style = Stroke(width = (3f + detail * 4f).dp.toPx())
                    )
                }
            }

            EffectKernel.AMBIENT_BACKDROP -> {
                val radius = maxOf(canvasW, canvasH) * (0.48f + detail * 0.35f)
                val shiftX = sin(timePhase * 0.6f) * canvasW * 0.08f
                val shiftY = cos(timePhase * 0.5f) * canvasH * 0.08f
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            fxColor.copy(alpha = 0.32f * intensity),
                            fxColor.copy(alpha = 0.10f * intensity),
                            Color.Transparent
                        ),
                        center = Offset(shiftX, shiftY),
                        radius = radius
                    ),
                    topLeft = Offset(-canvasW / 2f, -canvasH / 2f),
                    size = Size(canvasW, canvasH)
                )
            }

            EffectKernel.BOKEH_BACKDROP -> {
                val orbCount = (6 + (detail * 10).toInt()).coerceIn(6, 16)
                for (i in 0 until orbCount) {
                    val ox = sin(i * 1.618f + timePhase * 0.4f) * canvasW * 0.38f
                    val oy = cos(i * 2.13f + timePhase * 0.35f) * canvasH * 0.38f
                    val rad = (12f + (i % 4) * 9f + detail * 14f).dp.toPx()
                    drawCircle(
                        color = fxColor.copy(alpha = (0.12f + (i % 3) * 0.06f) * intensity),
                        radius = rad,
                        center = Offset(ox, oy)
                    )
                }
            }

            EffectKernel.GRID_MATRIX -> {
                val cell = (28f - detail * 14f).coerceAtLeast(12f).dp.toPx()
                val shiftY = (timePhase * 10f) % cell
                var gx = -canvasW / 2f
                while (gx <= canvasW / 2f) {
                    drawLine(
                        color = fxColor.copy(alpha = 0.20f * intensity),
                        start = Offset(gx, -canvasH / 2f),
                        end = Offset(gx, canvasH / 2f),
                        strokeWidth = 1f
                    )
                    gx += cell
                }
                var gy = -canvasH / 2f + shiftY
                while (gy <= canvasH / 2f) {
                    drawLine(
                        color = fxColor.copy(alpha = 0.20f * intensity),
                        start = Offset(-canvasW / 2f, gy),
                        end = Offset(canvasW / 2f, gy),
                        strokeWidth = 1f
                    )
                    gy += cell
                }
            }

            EffectKernel.WAVE_WARP -> {
                val waves = 5
                val amp = 14.dp.toPx() * intensity
                val freq = 2f + detail * 4f
                for (w in 0 until waves) {
                    val baseY = -canvasH * 0.35f + (w / (waves - 1f)) * (canvasH * 0.70f)
                    val path = Path()
                    val steps = 20
                    for (s in 0..steps) {
                        val t = s / steps.toFloat()
                        val x = -canvasW / 2f + t * canvasW
                        val y = baseY + sin(t * freq * PI.toFloat() + timePhase + w) * amp
                        if (s == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(
                        path = path,
                        color = fxColor.copy(alpha = 0.24f * intensity),
                        style = Stroke(width = 1.5.dp.toPx())
                    )
                }
            }

            EffectKernel.CAMERA_SHAKE -> {
                val jitter = (4f + detail * 10f) * intensity
                val xOff = sin(timePhase * 7f) * jitter
                val yOff = cos(timePhase * 9f) * jitter
                drawRect(
                    color = fxColor.copy(alpha = 0.16f * intensity),
                    topLeft = Offset(-canvasW * 0.46f + xOff, -canvasH * 0.46f + yOff),
                    size = Size(canvasW * 0.92f, canvasH * 0.92f),
                    style = Stroke(width = 1.5.dp.toPx())
                )
            }

            EffectKernel.FILM_GRAIN -> {
                val count = (18 + (detail * 32).toInt()).coerceAtMost(50)
                for (i in 0 until count) {
                    val gx = (((i * 73 + (currentTimeMs / 50L).toInt() * 31) % 100) / 100f - 0.5f) * canvasW
                    val gy = (((i * 137 + (currentTimeMs / 50L).toInt() * 19) % 100) / 100f - 0.5f) * canvasH
                    drawCircle(
                        color = fxColor.copy(alpha = 0.18f * intensity),
                        radius = (1f + (i % 2)).dp.toPx(),
                        center = Offset(gx, gy)
                    )
                }
            }

            EffectKernel.LENS_DISTORTION -> {
                val radius = canvasW * (0.48f - detail * 0.10f)
                drawCircle(
                    color = fxColor.copy(alpha = 0.24f * intensity),
                    radius = radius,
                    center = Offset.Zero,
                    style = Stroke(width = (1.5f + intensity * 2f).dp.toPx())
                )
            }

            EffectKernel.VIGNETTE -> {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.Transparent,
                            fxColor.copy(alpha = 0.65f * intensity)
                        ),
                        center = Offset.Zero,
                        radius = maxOf(canvasW, canvasH) * (0.65f - detail * 0.18f)
                    ),
                    topLeft = Offset(-canvasW / 2f, -canvasH / 2f),
                    size = Size(canvasW, canvasH)
                )
            }

            EffectKernel.PIXELATE, EffectKernel.HALFTONE -> {
                val step = (24f - detail * 12f).coerceAtLeast(10f).dp.toPx()
                var gx = -canvasW * 0.42f
                while (gx <= canvasW * 0.42f) {
                    var gy = -canvasH * 0.42f
                    while (gy <= canvasH * 0.42f) {
                        if (effect.effectiveKernel == EffectKernel.PIXELATE) {
                            drawRect(
                                color = fxColor.copy(alpha = 0.10f * intensity),
                                topLeft = Offset(gx, gy),
                                size = Size(step * 0.72f, step * 0.72f),
                                style = Stroke(width = 1f)
                            )
                        } else {
                            drawCircle(
                                color = fxColor.copy(alpha = 0.16f * intensity),
                                radius = step * 0.22f,
                                center = Offset(gx, gy)
                            )
                        }
                        gy += step
                    }
                    gx += step
                }
            }

            EffectKernel.KALEIDOSCOPE, EffectKernel.MIRROR_SPLIT -> {
                val slices = (4 + (detail * 6).toInt()).coerceIn(2, 10)
                for (i in 0 until slices) {
                    val deg = (180f / slices) * i + timePhase * 15f
                    rotate(degrees = deg) {
                        drawLine(
                            color = fxColor.copy(alpha = 0.25f * intensity),
                            start = Offset(-canvasW, 0f),
                            end = Offset(canvasW, 0f),
                            strokeWidth = 1.5.dp.toPx()
                        )
                    }
                }
            }

            EffectKernel.COLOR_PULSE -> {
                val hue = ((timePhase * 60f) % 360f).let { if (it < 0f) it + 360f else it }
                val tint = Color.hsv(hue, 0.85f, 1f)
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            fxColor.copy(alpha = 0.18f * intensity),
                            tint.copy(alpha = 0.16f * intensity)
                        )
                    ),
                    topLeft = Offset(-canvasW / 2f, -canvasH / 2f),
                    size = Size(canvasW, canvasH)
                )
            }

            EffectKernel.NEON_EDGES -> {
                drawRoundRect(
                    color = fxColor.copy(alpha = 0.50f * intensity),
                    topLeft = Offset(-canvasW * 0.44f, -canvasH * 0.44f),
                    size = Size(canvasW * 0.88f, canvasH * 0.88f),
                    cornerRadius = CornerRadius(12.dp.toPx()),
                    style = Stroke(width = (2f + detail * 3f).dp.toPx())
                )
            }

            EffectKernel.STARBURST -> {
                val rays = 8
                val r = canvasW * (0.28f + detail * 0.25f)
                for (i in 0 until rays) {
                    val a = (i / rays.toFloat()) * 2f * PI.toFloat() + timePhase * 0.5f
                    drawLine(
                        color = fxColor.copy(alpha = 0.30f * intensity),
                        start = Offset.Zero,
                        end = Offset(cos(a) * r, sin(a) * r),
                        strokeWidth = 2.dp.toPx()
                    )
                }
            }

            EffectKernel.GLITCH_BLOCK -> {
                val bands = 5
                for (b in 0 until bands) {
                    val y = (-canvasH * 0.4f) + ((b * 0.2f + (timePhase * 0.2f) % 0.2f) * canvasH)
                    val xShift = sin(timePhase * 5f + b * 2f) * 28.dp.toPx() * intensity
                    drawRect(
                        color = if (b % 2 == 0) fxColor.copy(alpha = 0.24f * intensity)
                        else Color(0xFFFF2E63).copy(alpha = 0.22f * intensity),
                        topLeft = Offset(-canvasW * 0.35f + xShift, y),
                        size = Size(canvasW * 0.70f, (8f + detail * 10f).dp.toPx())
                    )
                }
            }

            EffectKernel.PARTICLE_SPARK -> {
                val count = (12 + (detail * 18).toInt()).coerceAtMost(30)
                for (p in 0 until count) {
                    val px = sin(p * 1.9f + timePhase * 0.8f) * canvasW * 0.42f
                    val py = cos(p * 2.3f + timePhase * 0.6f) * canvasH * 0.42f
                    val col = if (p % 2 == 0) fxColor else Color.White
                    drawCircle(
                        color = col.copy(alpha = (0.35f + 0.55f * intensity).coerceAtMost(0.9f)),
                        radius = (1.8f + (p % 3)).dp.toPx(),
                        center = Offset(px, py)
                    )
                }
            }

            EffectKernel.VHS_TRACKING -> {
                val bandY = -canvasH * 0.45f + (((timePhase * 0.35f) % 1f) * canvasH * 0.9f)
                val bandH = (16f + detail * 28f).dp.toPx()
                drawRect(
                    color = fxColor.copy(alpha = 0.18f * intensity),
                    topLeft = Offset(-canvasW / 2f, bandY),
                    size = Size(canvasW, bandH)
                )
                for (s in 0 until 8) {
                    val sy = bandY + (s / 8f) * bandH
                    val sx = sin(timePhase * 11f + s * 3f) * 24.dp.toPx() * intensity
                    drawLine(
                        color = Color.White.copy(alpha = 0.36f * intensity),
                        start = Offset(-canvasW * 0.48f + sx, sy),
                        end = Offset(canvasW * 0.48f + sx, sy),
                        strokeWidth = 1.5.dp.toPx()
                    )
                }
            }

            EffectKernel.LIGHT_LEAK -> {
                val pulse = 0.78f + 0.22f * sin(timePhase * 1.3f)
                val center = Offset(-canvasW * 0.36f, -canvasH * 0.32f)
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFFFFD166).copy(alpha = 0.44f * intensity * pulse),
                            fxColor.copy(alpha = 0.32f * intensity * pulse),
                            Color.Transparent
                        ),
                        center = center,
                        radius = maxOf(canvasW, canvasH) * (0.55f + detail * 0.35f)
                    ),
                    topLeft = Offset(-canvasW / 2f, -canvasH / 2f),
                    size = Size(canvasW, canvasH)
                )
            }

            EffectKernel.ANAMORPHIC_FLARE -> {
                val flareY = sin(timePhase * 0.6f) * canvasH * 0.08f
                val barH = (12f + detail * 22f).dp.toPx()
                drawRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color.Transparent,
                            fxColor.copy(alpha = 0.45f * intensity),
                            Color.White.copy(alpha = 0.75f * intensity),
                            fxColor.copy(alpha = 0.45f * intensity),
                            Color.Transparent
                        ),
                        startX = -canvasW / 2f,
                        endX = canvasW / 2f
                    ),
                    topLeft = Offset(-canvasW / 2f, flareY - barH / 2f),
                    size = Size(canvasW, barH)
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.55f * intensity),
                    radius = (10f + detail * 14f).dp.toPx(),
                    center = Offset(0f, flareY)
                )
            }

            EffectKernel.TILT_SHIFT -> {
                val bandH = canvasH * (0.24f + detail * 0.14f)
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(fxColor.copy(alpha = 0.34f * intensity), Color.Transparent),
                        startY = -canvasH / 2f,
                        endY = -canvasH / 2f + bandH
                    ),
                    topLeft = Offset(-canvasW / 2f, -canvasH / 2f),
                    size = Size(canvasW, bandH)
                )
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(Color.Transparent, fxColor.copy(alpha = 0.34f * intensity)),
                        startY = canvasH / 2f - bandH,
                        endY = canvasH / 2f
                    ),
                    topLeft = Offset(-canvasW / 2f, canvasH / 2f - bandH),
                    size = Size(canvasW, bandH)
                )
            }

            EffectKernel.SPEED_LINES -> {
                val lines = (16 + (detail * 20).toInt()).coerceIn(12, 36)
                val innerR = minOf(canvasW, canvasH) * (0.24f + effect.paramB * 0.16f)
                val outerR = maxOf(canvasW, canvasH) * 0.65f
                for (i in 0 until lines) {
                    val a = (i / lines.toFloat()) * 2f * PI.toFloat() + sin(timePhase * 6f + i) * 0.03f
                    val jitter = 0.85f + 0.15f * cos(timePhase * 8f + i * 2f)
                    drawLine(
                        color = fxColor.copy(alpha = 0.38f * intensity),
                        start = Offset(cos(a) * innerR * jitter, sin(a) * innerR * jitter),
                        end = Offset(cos(a) * outerR, sin(a) * outerR),
                        strokeWidth = (1.4f + (i % 2)).dp.toPx()
                    )
                }
            }

            EffectKernel.STROBE_FLASH -> {
                val wave = ((sin(timePhase * 6f) + 1f) * 0.5f)
                val flashAlpha = if (wave > (1f - detail * 0.5f)) intensity * 0.52f else 0f
                if (flashAlpha > 0.01f) {
                    drawRect(
                        color = fxColor.copy(alpha = flashAlpha),
                        topLeft = Offset(-canvasW / 2f, -canvasH / 2f),
                        size = Size(canvasW, canvasH)
                    )
                }
            }

            EffectKernel.DUOTONE_GRADE -> {
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            fxColor.copy(alpha = 0.28f * intensity),
                            Color(0xFF0F172A).copy(alpha = 0.18f * intensity)
                        ),
                        start = Offset(-canvasW / 2f, -canvasH / 2f),
                        end = Offset(canvasW / 2f, canvasH / 2f)
                    ),
                    topLeft = Offset(-canvasW / 2f, -canvasH / 2f),
                    size = Size(canvasW, canvasH)
                )
            }

            EffectKernel.SHARPEN_CLARITY -> {
                drawRoundRect(
                    color = fxColor.copy(alpha = 0.16f * intensity * detail),
                    topLeft = Offset(-canvasW * 0.48f, -canvasH * 0.48f),
                    size = Size(canvasW * 0.96f, canvasH * 0.96f),
                    cornerRadius = CornerRadius(6.dp.toPx()),
                    style = Stroke(width = 1.5.dp.toPx())
                )
            }

            EffectKernel.RAINDROPS -> {
                val drops = (16 + (detail * 24).toInt()).coerceIn(12, 40)
                val slant = (effect.paramB - 0.5f) * 28.dp.toPx()
                for (i in 0 until drops) {
                    val rx = (((i * 53) % 100) / 100f - 0.5f) * canvasW
                    val ry = (((i * 37 + (timePhase * 90f).toInt()) % 100) / 100f - 0.5f) * canvasH
                    val len = (14f + (i % 3) * 8f).dp.toPx()
                    drawLine(
                        color = fxColor.copy(alpha = 0.42f * intensity),
                        start = Offset(rx, ry),
                        end = Offset(rx + slant, ry + len),
                        strokeWidth = 1.4.dp.toPx()
                    )
                }
            }

            EffectKernel.CONFETTI_FALL -> {
                val pieces = (18 + (detail * 20).toInt()).coerceIn(14, 38)
                val palette = listOf(Color(0xFFFF4D6D), Color(0xFF00E5FF), Color(0xFFFFD166), Color(0xFF10E878), fxColor)
                for (i in 0 until pieces) {
                    val cx = (((i * 61) % 100) / 100f - 0.5f) * canvasW + sin(timePhase * 2f + i) * 10.dp.toPx()
                    val cy = (((i * 29 + (timePhase * 45f).toInt()) % 100) / 100f - 0.5f) * canvasH
                    drawRect(
                        color = palette[i % palette.size].copy(alpha = 0.72f * intensity),
                        topLeft = Offset(cx, cy),
                        size = Size(6.dp.toPx(), 4.dp.toPx())
                    )
                }
            }

            EffectKernel.SHADOW_DROP -> {
                drawRoundRect(
                    color = fxColor.copy(alpha = 0.40f * intensity),
                    topLeft = Offset(-canvasW * 0.46f, -canvasH * 0.46f),
                    size = Size(canvasW * 0.92f, canvasH * 0.92f),
                    cornerRadius = CornerRadius(14.dp.toPx()),
                    style = Stroke(width = (2f + detail * 2.5f).dp.toPx())
                )
            }

            EffectKernel.CINEMA_BARS -> {
                val barH = canvasH * (0.08f + detail * 0.12f) * intensity
                drawRect(
                    color = fxColor.copy(alpha = 0.96f),
                    topLeft = Offset(-canvasW / 2f, -canvasH / 2f),
                    size = Size(canvasW, barH)
                )
                drawRect(
                    color = fxColor.copy(alpha = 0.96f),
                    topLeft = Offset(-canvasW / 2f, canvasH / 2f - barH),
                    size = Size(canvasW, barH)
                )
            }

            EffectKernel.VIEWFINDER_HUD -> {
                val padX = canvasW * 0.40f
                val padY = canvasH * 0.40f
                val arm = (16f + detail * 14f).dp.toPx()
                val hudStroke = 2.dp.toPx()
                val col = fxColor.copy(alpha = 0.78f * intensity)
                // Top-left & bottom-right corners
                drawLine(col, Offset(-padX, -padY), Offset(-padX + arm, -padY), hudStroke)
                drawLine(col, Offset(-padX, -padY), Offset(-padX, -padY + arm), hudStroke)
                drawLine(col, Offset(padX, -padY), Offset(padX - arm, -padY), hudStroke)
                drawLine(col, Offset(padX, -padY), Offset(padX, -padY + arm), hudStroke)
                drawLine(col, Offset(-padX, padY), Offset(-padX + arm, padY), hudStroke)
                drawLine(col, Offset(-padX, padY), Offset(-padX, padY - arm), hudStroke)
                drawLine(col, Offset(padX, padY), Offset(padX - arm, padY), hudStroke)
                drawLine(col, Offset(padX, padY), Offset(padX, padY - arm), hudStroke)
                // Center crosshair
                drawLine(col, Offset(-8.dp.toPx(), 0f), Offset(8.dp.toPx(), 0f), 1.5.dp.toPx())
                drawLine(col, Offset(0f, -8.dp.toPx()), Offset(0f, 8.dp.toPx()), 1.5.dp.toPx())
                // Blinking REC dot
                if (sin(timePhase * 3.5f) > -0.2f) {
                    drawCircle(
                        color = Color(0xFFFF3B5C).copy(alpha = 0.90f * intensity),
                        radius = 5.dp.toPx(),
                        center = Offset(padX - 10.dp.toPx(), -padY + 12.dp.toPx())
                    )
                }
            }

            EffectKernel.THERMAL_HEAT -> {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFFFFFF00).copy(alpha = 0.25f * intensity),
                            fxColor.copy(alpha = 0.24f * intensity),
                            Color(0xFF4C1D95).copy(alpha = 0.30f * intensity)
                        ),
                        center = Offset.Zero,
                        radius = maxOf(canvasW, canvasH) * 0.55f
                    ),
                    topLeft = Offset(-canvasW / 2f, -canvasH / 2f),
                    size = Size(canvasW, canvasH)
                )
            }

            EffectKernel.NIGHT_VISION -> {
                drawRect(
                    color = fxColor.copy(alpha = 0.26f * intensity),
                    topLeft = Offset(-canvasW / 2f, -canvasH / 2f),
                    size = Size(canvasW, canvasH)
                )
                drawCircle(
                    color = Color.Black.copy(alpha = 0.45f * intensity),
                    radius = minOf(canvasW, canvasH) * 0.46f,
                    center = Offset.Zero,
                    style = Stroke(width = 18.dp.toPx())
                )
            }

            EffectKernel.OLD_FILM_SCRATCH -> {
                val scratches = (3 + (detail * 5).toInt()).coerceIn(2, 8)
                for (i in 0 until scratches) {
                    val sx = sin(timePhase * 4f + i * 2.1f) * canvasW * 0.42f
                    drawLine(
                        color = fxColor.copy(alpha = 0.32f * intensity),
                        start = Offset(sx, -canvasH / 2f),
                        end = Offset(sx + 2.dp.toPx(), canvasH / 2f),
                        strokeWidth = 1.2.dp.toPx()
                    )
                }
            }

            EffectKernel.SKETCH_CONTOUR -> {
                drawRect(
                    color = fxColor.copy(alpha = 0.42f * intensity),
                    topLeft = Offset(-canvasW * 0.46f, -canvasH * 0.46f),
                    size = Size(canvasW * 0.92f, canvasH * 0.92f),
                    style = Stroke(width = 2.dp.toPx())
                )
                for (i in -3..3) {
                    drawLine(
                        color = fxColor.copy(alpha = 0.12f * intensity),
                        start = Offset(-canvasW * 0.46f, i * canvasH * 0.12f),
                        end = Offset(canvasW * 0.46f, i * canvasH * 0.12f + 12.dp.toPx()),
                        strokeWidth = 1.dp.toPx()
                    )
                }
            }

            EffectKernel.CRT_CURVATURE -> {
                drawRoundRect(
                    color = Color.Black.copy(alpha = 0.55f * intensity),
                    topLeft = Offset(-canvasW * 0.49f, -canvasH * 0.49f),
                    size = Size(canvasW * 0.98f, canvasH * 0.98f),
                    cornerRadius = CornerRadius((18f + detail * 24f).dp.toPx()),
                    style = Stroke(width = 10.dp.toPx())
                )
                drawRoundRect(
                    color = fxColor.copy(alpha = 0.25f * intensity),
                    topLeft = Offset(-canvasW * 0.47f, -canvasH * 0.47f),
                    size = Size(canvasW * 0.94f, canvasH * 0.94f),
                    cornerRadius = CornerRadius((14f + detail * 20f).dp.toPx()),
                    style = Stroke(width = 1.5.dp.toPx())
                )
            }

            EffectKernel.AUDIO_SPECTRUM -> {
                val barCount = 16
                val totalW = canvasW * 0.78f
                val step = totalW / barCount
                for (i in 0 until barCount) {
                    val norm = 0.25f + 0.75f * kotlin.math.abs(sin(timePhase * 3.5f + i * 0.65f))
                    val barH = norm * canvasH * (0.12f + detail * 0.18f) * intensity
                    val bx = -totalW / 2f + i * step
                    drawRect(
                        color = fxColor.copy(alpha = 0.75f * intensity),
                        topLeft = Offset(bx + 1.5.dp.toPx(), canvasH * 0.44f - barH),
                        size = Size((step - 3.dp.toPx()).coerceAtLeast(2f), barH)
                    )
                }
            }

            EffectKernel.SPOTLIGHT_BEAM -> {
                val swayX = sin(timePhase * 0.8f) * canvasW * 0.15f
                val beam = Path().apply {
                    moveTo(swayX - 18.dp.toPx(), -canvasH / 2f)
                    lineTo(swayX + 18.dp.toPx(), -canvasH / 2f)
                    lineTo(canvasW * (0.30f + detail * 0.20f) + swayX, canvasH / 2f)
                    lineTo(-canvasW * (0.30f + detail * 0.20f) + swayX, canvasH / 2f)
                    close()
                }
                drawPath(
                    path = beam,
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            fxColor.copy(alpha = 0.36f * intensity),
                            Color.Transparent
                        )
                    )
                )
            }

            EffectKernel.EDGE_FEATHER -> {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.Transparent,
                            fxColor.copy(alpha = 0.75f * intensity)
                        ),
                        center = Offset.Zero,
                        radius = maxOf(canvasW, canvasH) * (0.62f - detail * 0.18f)
                    ),
                    topLeft = Offset(-canvasW / 2f, -canvasH / 2f),
                    size = Size(canvasW, canvasH)
                )
            }

            EffectKernel.ZOOM_PULSE -> {
                val pulseFrac = 0.28f + 0.14f * ((sin(timePhase * 3f) + 1f) * 0.5f)
                drawCircle(
                    color = fxColor.copy(alpha = 0.38f * intensity),
                    radius = minOf(canvasW, canvasH) * pulseFrac,
                    center = Offset.Zero,
                    style = Stroke(width = (2f + detail * 3f).dp.toPx())
                )
            }

            EffectKernel.SOLARIZE_INVERT -> {
                drawRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color(0xFF00E5FF).copy(alpha = 0.20f * intensity),
                            fxColor.copy(alpha = 0.22f * intensity),
                            Color(0xFFFDE047).copy(alpha = 0.20f * intensity)
                        )
                    ),
                    topLeft = Offset(-canvasW / 2f, -canvasH / 2f),
                    size = Size(canvasW, canvasH)
                )
            }

            EffectKernel.FROSTED_GLASS -> {
                drawRoundRect(
                    color = fxColor.copy(alpha = 0.24f * intensity),
                    topLeft = Offset(-canvasW * 0.45f, -canvasH * 0.45f),
                    size = Size(canvasW * 0.90f, canvasH * 0.90f),
                    cornerRadius = CornerRadius(16.dp.toPx())
                )
            }

            EffectKernel.FOG_MIST -> {
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            fxColor.copy(alpha = 0.34f * intensity),
                            fxColor.copy(alpha = 0.50f * intensity)
                        ),
                        startY = -canvasH * 0.05f,
                        endY = canvasH / 2f
                    ),
                    topLeft = Offset(-canvasW / 2f, -canvasH * 0.05f),
                    size = Size(canvasW, canvasH * 0.55f)
                )
            }

            EffectKernel.PLASMA_WAVE -> {
                val bands = 5
                for (i in 0 until bands) {
                    val phase = timePhase * (1.0f + i * 0.15f) + i * 1.1f
                    val cy = sin(phase) * canvasH * (0.22f + detail * 0.16f)
                    val cx = cos(phase * 0.7f) * canvasW * 0.20f
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                fxColor.copy(alpha = (0.34f * intensity).coerceIn(0f, 0.85f)),
                                Color.Transparent
                            ),
                            center = Offset(cx, cy),
                            radius = maxOf(canvasW, canvasH) * (0.42f + detail * 0.18f)
                        ),
                        center = Offset(cx, cy),
                        radius = maxOf(canvasW, canvasH) * (0.42f + detail * 0.18f)
                    )
                }
            }

            EffectKernel.AURORA_RIBBONS -> {
                val ribbonCount = 4
                for (i in 0 until ribbonCount) {
                    val yBase = -canvasH * 0.25f + i * canvasH * 0.14f
                    val sway = sin(timePhase * 0.9f + i * 1.3f) * canvasH * 0.10f
                    val ribbonH = canvasH * (0.24f + detail * 0.16f)
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                fxColor.copy(alpha = 0.32f * intensity),
                                Color.Transparent
                            ),
                            startY = yBase + sway - ribbonH * 0.5f,
                            endY = yBase + sway + ribbonH * 0.5f
                        ),
                        topLeft = Offset(-canvasW / 2f, yBase + sway - ribbonH * 0.5f),
                        size = Size(canvasW, ribbonH)
                    )
                }
            }

            EffectKernel.TUNNEL_RINGS -> {
                val ringCount = (6 + (detail * 8).toInt()).coerceIn(5, 14)
                val maxR = maxOf(canvasW, canvasH) * 0.65f
                val drift = (timePhase * 0.35f) % 1f
                for (i in 0 until ringCount) {
                    val frac = ((i / ringCount.toFloat()) + drift) % 1f
                    val radius = (frac * maxR).coerceAtLeast(4f)
                    val ringAlpha = (0.55f * (1f - frac * 0.65f) * intensity).coerceIn(0f, 1f)
                    drawCircle(
                        color = fxColor.copy(alpha = ringAlpha),
                        radius = radius,
                        center = Offset(
                            sin(timePhase + i * 0.4f) * canvasW * 0.04f,
                            cos(timePhase + i * 0.4f) * canvasH * 0.04f
                        ),
                        style = Stroke(width = (1.5f + frac * 4.5f).dp.toPx())
                    )
                }
            }

            EffectKernel.STARFIELD_WARP -> {
                val stars = (18 + (detail * 28).toInt()).coerceIn(14, 48)
                val maxR = maxOf(canvasW, canvasH) * 0.65f
                for (i in 0 until stars) {
                    val angle = i * 2.39996f
                    val speedNorm = 0.45f + (i % 5) * 0.15f
                    val progress = ((timePhase * 0.45f * speedNorm + i * 0.13f) % 1f)
                    val r0 = progress * maxR
                    val r1 = ((progress + 0.08f + effect.paramB * 0.08f) * maxR)
                    drawLine(
                        color = fxColor.copy(alpha = (0.80f * progress * intensity).coerceIn(0f, 1f)),
                        start = Offset(cos(angle) * r0, sin(angle) * r0),
                        end = Offset(cos(angle) * r1, sin(angle) * r1),
                        strokeWidth = (1.2f + progress * 2.2f).dp.toPx()
                    )
                }
            }

            EffectKernel.LIQUID_MESH -> {
                val blobs = 4
                val radius = minOf(canvasW, canvasH) * (0.36f + detail * 0.22f)
                for (i in 0 until blobs) {
                    val angle = timePhase * 0.8f + i * (PI.toFloat() / 2f)
                    val bx = cos(angle) * canvasW * 0.22f
                    val by = sin(angle * 1.3f) * canvasH * 0.22f
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                fxColor.copy(alpha = 0.45f * intensity),
                                Color.Transparent
                            ),
                            center = Offset(bx, by),
                            radius = radius
                        ),
                        center = Offset(bx, by),
                        radius = radius
                    )
                }
            }

            EffectKernel.RADIAL_CHECKER -> {
                val cellSize = (28f + (1f - detail) * 44f).dp.toPx().coerceAtLeast(16f)
                val shiftX = (timePhase * 34f) % (cellSize * 2f)
                val shiftY = (timePhase * 22f) % (cellSize * 2f)
                val cols = ((canvasW / cellSize).toInt() + 4).coerceAtMost(24)
                val rows = ((canvasH / cellSize).toInt() + 4).coerceAtMost(24)
                val startX = -canvasW / 2f - cellSize * 2f + shiftX
                val startY = -canvasH / 2f - cellSize * 2f + shiftY
                for (r in 0 until rows) {
                    for (c in 0 until cols) {
                        if ((r + c) % 2 == 0) {
                            drawRect(
                                color = fxColor.copy(alpha = 0.22f * intensity),
                                topLeft = Offset(startX + c * cellSize, startY + r * cellSize),
                                size = Size(cellSize, cellSize)
                            )
                        }
                    }
                }
            }
        }
    }
}
