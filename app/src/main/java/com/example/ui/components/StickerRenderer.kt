package com.example.ui.components

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import com.example.model.StickerConfig
import com.example.model.StickerType
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Shared Compose + Android Canvas vector sticker renderer so every [StickerType] renders
 * identically across the Sticker Picker grid, live VideoMonitorCanvas, and MP4 VideoExporter.
 */
object StickerRenderer {

    fun DrawScope.drawStickerGraphic(
        config: StickerConfig,
        sizePx: Float,
        alpha: Float = 1.0f,
        center: Offset = Offset.Zero
    ) {
        val primary = Color(config.primaryColorHex).copy(alpha = alpha)
        val accent = Color(config.accentColorHex).copy(alpha = alpha)
        val outlineColor = Color.White.copy(alpha = 0.92f * alpha)
        val darkInk = Color(0xFF111827).copy(alpha = alpha)
        val half = sizePx * 0.5f
        val cx = center.x
        val cy = center.y
        val strokeW = (sizePx * 0.045f).coerceAtLeast(1.5f)

        when (config.type) {
            StickerType.FLAME -> {
                val outer = Path().apply {
                    moveTo(cx, cy - half * 0.90f)
                    cubicTo(cx + half * 0.60f, cy - half * 0.35f, cx + half * 0.72f, cy + half * 0.35f, cx, cy + half * 0.88f)
                    cubicTo(cx - half * 0.72f, cy + half * 0.35f, cx - half * 0.60f, cy - half * 0.35f, cx, cy - half * 0.90f)
                    close()
                }
                if (config.showOutline) drawPath(outer, outlineColor, style = Stroke(width = strokeW * 1.8f, join = StrokeJoin.Round))
                drawPath(outer, primary)
                val inner = Path().apply {
                    moveTo(cx, cy - half * 0.30f)
                    cubicTo(cx + half * 0.32f, cy + half * 0.05f, cx + half * 0.36f, cy + half * 0.55f, cx, cy + half * 0.82f)
                    cubicTo(cx - half * 0.36f, cy + half * 0.55f, cx - half * 0.32f, cy + half * 0.05f, cx, cy - half * 0.30f)
                    close()
                }
                drawPath(inner, accent)
            }

            StickerType.LIGHTNING -> {
                val bolt = Path().apply {
                    moveTo(cx + half * 0.14f, cy - half * 0.88f)
                    lineTo(cx - half * 0.52f, cy + half * 0.06f)
                    lineTo(cx - half * 0.04f, cy + half * 0.06f)
                    lineTo(cx - half * 0.22f, cy + half * 0.88f)
                    lineTo(cx + half * 0.54f, cy - half * 0.12f)
                    lineTo(cx + half * 0.06f, cy - half * 0.12f)
                    close()
                }
                if (config.showOutline) drawPath(bolt, accent, style = Stroke(width = strokeW * 1.8f, join = StrokeJoin.Round))
                drawPath(bolt, primary)
            }

            StickerType.HEART_POP -> {
                val heart = Path().apply {
                    moveTo(cx, cy + half * 0.78f)
                    cubicTo(cx - half * 0.95f, cy + half * 0.15f, cx - half * 0.86f, cy - half * 0.72f, cx, cy - half * 0.26f)
                    cubicTo(cx + half * 0.86f, cy - half * 0.72f, cx + half * 0.95f, cy + half * 0.15f, cx, cy + half * 0.78f)
                    close()
                }
                if (config.showOutline) drawPath(heart, outlineColor, style = Stroke(width = strokeW * 1.8f, join = StrokeJoin.Round))
                drawPath(heart, primary)
                drawCircle(accent.copy(alpha = 0.75f * alpha), radius = half * 0.16f, center = Offset(cx - half * 0.34f, cy - half * 0.22f))
            }

            StickerType.THUMBS_UP -> {
                drawRoundRect(
                    color = accent,
                    topLeft = Offset(cx - half * 0.72f, cy - half * 0.08f),
                    size = Size(half * 0.34f, half * 0.76f),
                    cornerRadius = CornerRadius(half * 0.10f)
                )
                val fist = Path().apply {
                    moveTo(cx - half * 0.34f, cy - half * 0.04f)
                    lineTo(cx - half * 0.06f, cy - half * 0.76f)
                    cubicTo(cx + half * 0.16f, cy - half * 0.80f, cx + half * 0.20f, cy - half * 0.42f, cx + half * 0.08f, cy - half * 0.16f)
                    lineTo(cx + half * 0.64f, cy - half * 0.16f)
                    cubicTo(cx + half * 0.82f, cy - half * 0.16f, cx + half * 0.76f, cy + half * 0.68f, cx + half * 0.48f, cy + half * 0.68f)
                    lineTo(cx - half * 0.34f, cy + half * 0.68f)
                    close()
                }
                if (config.showOutline) drawPath(fist, outlineColor, style = Stroke(width = strokeW * 1.6f, join = StrokeJoin.Round))
                drawPath(fist, primary)
            }

            StickerType.SPARKLE_BURST -> {
                fun starPath(radius: Float, innerR: Float, ox: Float, oy: Float): Path = Path().apply {
                    for (i in 0 until 8) {
                        val a = (i * PI / 4.0) - PI / 2.0
                        val r = if (i % 2 == 0) radius else innerR
                        val px = ox + (r * cos(a)).toFloat()
                        val py = oy + (r * sin(a)).toFloat()
                        if (i == 0) moveTo(px, py) else lineTo(px, py)
                    }
                    close()
                }
                val big = starPath(half * 0.82f, half * 0.22f, cx - half * 0.08f, cy + half * 0.06f)
                if (config.showOutline) drawPath(big, outlineColor, style = Stroke(width = strokeW * 1.5f))
                drawPath(big, primary)
                drawPath(starPath(half * 0.36f, half * 0.10f, cx + half * 0.54f, cy - half * 0.48f), accent)
            }

            StickerType.PARTY_POPPER -> {
                val cone = Path().apply {
                    moveTo(cx - half * 0.68f, cy + half * 0.70f)
                    lineTo(cx + half * 0.24f, cy - half * 0.12f)
                    lineTo(cx - half * 0.04f, cy - half * 0.42f)
                    close()
                }
                if (config.showOutline) drawPath(cone, outlineColor, style = Stroke(width = strokeW * 1.5f, join = StrokeJoin.Round))
                drawPath(cone, primary)
                drawCircle(accent, radius = half * 0.13f, center = Offset(cx + half * 0.44f, cy - half * 0.56f))
                drawCircle(primary, radius = half * 0.10f, center = Offset(cx + half * 0.66f, cy - half * 0.18f))
                drawCircle(Color(0xFF38BDF8).copy(alpha = alpha), radius = half * 0.10f, center = Offset(cx + half * 0.12f, cy - half * 0.72f))
                drawLine(accent, Offset(cx + half * 0.18f, cy - half * 0.26f), Offset(cx + half * 0.58f, cy - half * 0.42f), strokeWidth = strokeW, cap = StrokeCap.Round)
            }

            StickerType.CROWN -> {
                val crown = Path().apply {
                    moveTo(cx - half * 0.76f, cy + half * 0.52f)
                    lineTo(cx - half * 0.82f, cy - half * 0.40f)
                    lineTo(cx - half * 0.32f, cy + half * 0.06f)
                    lineTo(cx, cy - half * 0.68f)
                    lineTo(cx + half * 0.32f, cy + half * 0.06f)
                    lineTo(cx + half * 0.82f, cy - half * 0.40f)
                    lineTo(cx + half * 0.76f, cy + half * 0.52f)
                    close()
                }
                if (config.showOutline) drawPath(crown, outlineColor, style = Stroke(width = strokeW * 1.6f, join = StrokeJoin.Round))
                drawPath(crown, primary)
                drawRoundRect(
                    color = accent,
                    topLeft = Offset(cx - half * 0.74f, cy + half * 0.36f),
                    size = Size(half * 1.48f, half * 0.22f),
                    cornerRadius = CornerRadius(half * 0.08f)
                )
                drawCircle(accent, radius = half * 0.11f, center = Offset(cx, cy - half * 0.68f))
            }

            StickerType.TROPHY -> {
                val cup = Path().apply {
                    moveTo(cx - half * 0.52f, cy - half * 0.68f)
                    lineTo(cx + half * 0.52f, cy - half * 0.68f)
                    cubicTo(cx + half * 0.50f, cy + half * 0.10f, cx + half * 0.18f, cy + half * 0.22f, cx + half * 0.14f, cy + half * 0.40f)
                    lineTo(cx - half * 0.14f, cy + half * 0.40f)
                    cubicTo(cx - half * 0.18f, cy + half * 0.22f, cx - half * 0.50f, cy + half * 0.10f, cx - half * 0.52f, cy - half * 0.68f)
                    close()
                }
                drawArc(
                    color = primary,
                    startAngle = 90f,
                    sweepAngle = 180f,
                    useCenter = false,
                    topLeft = Offset(cx - half * 0.80f, cy - half * 0.56f),
                    size = Size(half * 0.44f, half * 0.54f),
                    style = Stroke(width = strokeW * 1.4f)
                )
                drawArc(
                    color = primary,
                    startAngle = -90f,
                    sweepAngle = 180f,
                    useCenter = false,
                    topLeft = Offset(cx + half * 0.36f, cy - half * 0.56f),
                    size = Size(half * 0.44f, half * 0.54f),
                    style = Stroke(width = strokeW * 1.4f)
                )
                if (config.showOutline) drawPath(cup, outlineColor, style = Stroke(width = strokeW * 1.4f, join = StrokeJoin.Round))
                drawPath(cup, primary)
                drawRoundRect(
                    color = accent,
                    topLeft = Offset(cx - half * 0.42f, cy + half * 0.44f),
                    size = Size(half * 0.84f, half * 0.32f),
                    cornerRadius = CornerRadius(half * 0.08f)
                )
            }

            StickerType.STAR_AWARD -> {
                val star = Path().apply {
                    for (i in 0 until 10) {
                        val a = (i * PI / 5.0) - PI / 2.0
                        val r = if (i % 2 == 0) half * 0.86f else half * 0.40f
                        val px = cx + (r * cos(a)).toFloat()
                        val py = cy + (r * sin(a)).toFloat()
                        if (i == 0) moveTo(px, py) else lineTo(px, py)
                    }
                    close()
                }
                if (config.showOutline) drawPath(star, outlineColor, style = Stroke(width = strokeW * 1.8f, join = StrokeJoin.Round))
                drawPath(star, primary)
                drawCircle(accent, radius = half * 0.24f, center = Offset(cx, cy))
            }

            StickerType.VERIFIED -> {
                val seal = Path().apply {
                    for (i in 0 until 16) {
                        val a = i * (2.0 * PI / 16.0)
                        val r = if (i % 2 == 0) half * 0.84f else half * 0.68f
                        val px = cx + (r * cos(a)).toFloat()
                        val py = cy + (r * sin(a)).toFloat()
                        if (i == 0) moveTo(px, py) else lineTo(px, py)
                    }
                    close()
                }
                if (config.showOutline) drawPath(seal, outlineColor, style = Stroke(width = strokeW * 1.4f, join = StrokeJoin.Round))
                drawPath(seal, primary)
                val check = Path().apply {
                    moveTo(cx - half * 0.34f, cy + half * 0.02f)
                    lineTo(cx - half * 0.08f, cy + half * 0.28f)
                    lineTo(cx + half * 0.38f, cy - half * 0.24f)
                }
                drawPath(check, accent, style = Stroke(width = strokeW * 1.9f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }

            StickerType.LIVE_TAG, StickerType.REC_DOT -> {
                val label = config.badgeText.ifBlank { config.type.defaultBadge.ifBlank { config.type.label } }
                val pillTopLeft = Offset(cx - half * 0.88f, cy - half * 0.42f)
                val pillSize = Size(half * 1.76f, half * 0.84f)
                drawRoundRect(color = primary, topLeft = pillTopLeft, size = pillSize, cornerRadius = CornerRadius(half * 0.24f))
                if (config.showOutline) {
                    drawRoundRect(
                        color = outlineColor,
                        topLeft = pillTopLeft,
                        size = pillSize,
                        cornerRadius = CornerRadius(half * 0.24f),
                        style = Stroke(width = strokeW * 1.2f)
                    )
                }
                drawCircle(accent, radius = half * 0.14f, center = Offset(cx - half * 0.50f, cy))
                drawCanvasText(label, cx + half * 0.12f, cy, sizePx * 0.24f, config.accentColorHex, alpha)
            }

            StickerType.HUNDRED -> {
                val label = config.badgeText.ifBlank { "100" }
                val pillTopLeft = Offset(cx - half * 0.82f, cy - half * 0.56f)
                val pillSize = Size(half * 1.64f, half * 1.12f)
                drawRoundRect(color = primary.copy(alpha = 0.18f * alpha), topLeft = pillTopLeft, size = pillSize, cornerRadius = CornerRadius(half * 0.26f))
                drawCanvasText(label, cx, cy - half * 0.08f, sizePx * 0.36f, config.primaryColorHex, alpha)
                drawLine(primary, Offset(cx - half * 0.56f, cy + half * 0.34f), Offset(cx + half * 0.56f, cy + half * 0.28f), strokeWidth = strokeW * 1.5f, cap = StrokeCap.Round)
                drawLine(accent, Offset(cx - half * 0.48f, cy + half * 0.52f), Offset(cx + half * 0.48f, cy + half * 0.46f), strokeWidth = strokeW * 1.3f, cap = StrokeCap.Round)
            }

            StickerType.WOW_BUBBLE -> {
                val label = config.badgeText.ifBlank { "WOW!" }
                val bubble = Path().apply {
                    for (i in 0 until 14) {
                        val a = i * (2.0 * PI / 14.0)
                        val r = if (i % 2 == 0) half * 0.88f else half * 0.62f
                        val px = cx + (r * cos(a)).toFloat()
                        val py = cy + (r * sin(a) * 0.82).toFloat()
                        if (i == 0) moveTo(px, py) else lineTo(px, py)
                    }
                    close()
                }
                if (config.showOutline) drawPath(bubble, darkInk, style = Stroke(width = strokeW * 1.8f, join = StrokeJoin.Round))
                drawPath(bubble, primary)
                drawCanvasText(label, cx, cy, sizePx * 0.25f, config.accentColorHex, alpha)
            }

            StickerType.ALERT_BADGE -> {
                val tri = Path().apply {
                    moveTo(cx, cy - half * 0.82f)
                    lineTo(cx + half * 0.82f, cy + half * 0.68f)
                    lineTo(cx - half * 0.82f, cy + half * 0.68f)
                    close()
                }
                if (config.showOutline) drawPath(tri, outlineColor, style = Stroke(width = strokeW * 1.7f, join = StrokeJoin.Round))
                drawPath(tri, primary)
                val label = config.badgeText.ifBlank { "!" }
                drawCanvasText(label, cx, cy + half * 0.18f, sizePx * 0.34f, config.accentColorHex, alpha)
            }

            StickerType.ARROW_GLOW -> {
                val arrow = Path().apply {
                    moveTo(cx - half * 0.78f, cy - half * 0.16f)
                    lineTo(cx + half * 0.08f, cy - half * 0.16f)
                    lineTo(cx + half * 0.08f, cy - half * 0.56f)
                    lineTo(cx + half * 0.82f, cy)
                    lineTo(cx + half * 0.08f, cy + half * 0.56f)
                    lineTo(cx + half * 0.08f, cy + half * 0.16f)
                    lineTo(cx - half * 0.78f, cy + half * 0.16f)
                    close()
                }
                if (config.showOutline) drawPath(arrow, accent, style = Stroke(width = strokeW * 1.7f, join = StrokeJoin.Round))
                drawPath(arrow, primary)
            }

            StickerType.TARGET_FOCUS -> {
                drawCircle(primary, radius = half * 0.74f, center = center, style = Stroke(width = strokeW * 1.4f))
                drawCircle(accent, radius = half * 0.42f, center = center, style = Stroke(width = strokeW))
                drawCircle(primary, radius = half * 0.14f, center = center)
                drawLine(primary, Offset(cx - half * 0.90f, cy), Offset(cx - half * 0.50f, cy), strokeWidth = strokeW, cap = StrokeCap.Round)
                drawLine(primary, Offset(cx + half * 0.50f, cy), Offset(cx + half * 0.90f, cy), strokeWidth = strokeW, cap = StrokeCap.Round)
                drawLine(primary, Offset(cx, cy - half * 0.90f), Offset(cx, cy - half * 0.50f), strokeWidth = strokeW, cap = StrokeCap.Round)
                drawLine(primary, Offset(cx, cy + half * 0.50f), Offset(cx, cy + half * 0.90f), strokeWidth = strokeW, cap = StrokeCap.Round)
            }

            StickerType.MUSIC_BEAT -> {
                val note = Path().apply {
                    moveTo(cx - half * 0.18f, cy + half * 0.48f)
                    lineTo(cx - half * 0.18f, cy - half * 0.56f)
                    lineTo(cx + half * 0.56f, cy - half * 0.74f)
                    lineTo(cx + half * 0.56f, cy + half * 0.30f)
                }
                drawPath(note, primary, style = Stroke(width = strokeW * 1.9f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawCircle(accent, radius = half * 0.24f, center = Offset(cx - half * 0.34f, cy + half * 0.48f))
                drawCircle(accent, radius = half * 0.24f, center = Offset(cx + half * 0.40f, cy + half * 0.30f))
            }

            StickerType.ROCKET -> {
                val body = Path().apply {
                    moveTo(cx, cy - half * 0.86f)
                    cubicTo(cx + half * 0.42f, cy - half * 0.40f, cx + half * 0.42f, cy + half * 0.26f, cx + half * 0.24f, cy + half * 0.54f)
                    lineTo(cx - half * 0.24f, cy + half * 0.54f)
                    cubicTo(cx - half * 0.42f, cy + half * 0.26f, cx - half * 0.42f, cy - half * 0.40f, cx, cy - half * 0.86f)
                    close()
                }
                if (config.showOutline) drawPath(body, outlineColor, style = Stroke(width = strokeW * 1.5f, join = StrokeJoin.Round))
                drawPath(body, primary)
                drawCircle(accent, radius = half * 0.18f, center = Offset(cx, cy - half * 0.18f))
                val exhaust = Path().apply {
                    moveTo(cx - half * 0.14f, cy + half * 0.56f)
                    lineTo(cx, cy + half * 0.90f)
                    lineTo(cx + half * 0.14f, cy + half * 0.56f)
                    close()
                }
                drawPath(exhaust, Color(0xFFFACC15).copy(alpha = alpha))
            }

            StickerType.SHADES -> {
                val leftLens = RectF(cx - half * 0.84f, cy - half * 0.28f, cx - half * 0.08f, cy + half * 0.34f)
                val rightLens = RectF(cx + half * 0.08f, cy - half * 0.28f, cx + half * 0.84f, cy + half * 0.34f)
                drawRoundRect(primary, Offset(leftLens.left, leftLens.top), Size(leftLens.width(), leftLens.height()), CornerRadius(half * 0.12f))
                drawRoundRect(primary, Offset(rightLens.left, rightLens.top), Size(rightLens.width(), rightLens.height()), CornerRadius(half * 0.12f))
                if (config.showOutline) {
                    drawRoundRect(accent, Offset(leftLens.left, leftLens.top), Size(leftLens.width(), leftLens.height()), CornerRadius(half * 0.12f), style = Stroke(strokeW * 1.3f))
                    drawRoundRect(accent, Offset(rightLens.left, rightLens.top), Size(rightLens.width(), rightLens.height()), CornerRadius(half * 0.12f), style = Stroke(strokeW * 1.3f))
                }
                drawLine(accent, Offset(cx - half * 0.10f, cy - half * 0.12f), Offset(cx + half * 0.10f, cy - half * 0.12f), strokeWidth = strokeW * 1.4f)
            }
        }
    }

    private fun DrawScope.drawCanvasText(
        text: String,
        x: Float,
        y: Float,
        textSizePx: Float,
        colorHex: Long,
        alpha: Float
    ) {
        val c = colorHex.toInt()
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.argb(
                (alpha * android.graphics.Color.alpha(c)).roundToInt().coerceIn(0, 255),
                android.graphics.Color.red(c),
                android.graphics.Color.green(c),
                android.graphics.Color.blue(c)
            )
            this.textSize = textSizePx
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val yOff = -(p.descent() + p.ascent()) / 2f
        drawContext.canvas.nativeCanvas.drawText(text, x, y + yOff, p)
    }

    fun drawStickerToCanvas(
        canvas: Canvas,
        config: StickerConfig,
        sizePx: Float,
        alpha: Float
    ) {
        val primaryInt = config.primaryColorHex.toInt()
        val accentInt = config.accentColorHex.toInt()
        val aScale = alpha.coerceIn(0f, 1f)
        fun Paint.applyColor(argb: Int) {
            color = android.graphics.Color.argb(
                (aScale * android.graphics.Color.alpha(argb)).roundToInt().coerceIn(0, 255),
                android.graphics.Color.red(argb),
                android.graphics.Color.green(argb),
                android.graphics.Color.blue(argb)
            )
        }
        val half = sizePx * 0.5f
        val strokeW = (sizePx * 0.045f).coerceAtLeast(2f)
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            applyColor(primaryInt)
        }
        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            applyColor(accentInt)
        }
        val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = strokeW * 1.6f
            strokeJoin = Paint.Join.ROUND
            strokeCap = Paint.Cap.ROUND
            applyColor(android.graphics.Color.WHITE)
        }

        when (config.type) {
            StickerType.LIVE_TAG, StickerType.REC_DOT, StickerType.HUNDRED, StickerType.WOW_BUBBLE, StickerType.ALERT_BADGE -> {
                val rect = RectF(-half * 0.86f, -half * 0.44f, half * 0.86f, half * 0.44f)
                canvas.drawRoundRect(rect, half * 0.22f, half * 0.22f, fillPaint)
                if (config.showOutline) canvas.drawRoundRect(rect, half * 0.22f, half * 0.22f, outlinePaint)
                val label = config.badgeText.ifBlank { config.type.defaultBadge.ifBlank { config.type.label } }
                val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    applyColor(accentInt)
                    textSize = sizePx * 0.26f
                    textAlign = Paint.Align.CENTER
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                }
                val yOff = -(tp.descent() + tp.ascent()) / 2f
                canvas.drawText(label, 0f, yOff, tp)
            }
            StickerType.HEART_POP -> {
                val p = AndroidPath().apply {
                    moveTo(0f, half * 0.78f)
                    cubicTo(-half * 0.95f, half * 0.15f, -half * 0.86f, -half * 0.72f, 0f, -half * 0.26f)
                    cubicTo(half * 0.86f, -half * 0.72f, half * 0.95f, half * 0.15f, 0f, half * 0.78f)
                    close()
                }
                if (config.showOutline) canvas.drawPath(p, outlinePaint)
                canvas.drawPath(p, fillPaint)
            }
            StickerType.LIGHTNING -> {
                val p = AndroidPath().apply {
                    moveTo(half * 0.14f, -half * 0.88f)
                    lineTo(-half * 0.52f, half * 0.06f)
                    lineTo(-half * 0.04f, half * 0.06f)
                    lineTo(-half * 0.22f, half * 0.88f)
                    lineTo(half * 0.54f, -half * 0.12f)
                    lineTo(half * 0.06f, -half * 0.12f)
                    close()
                }
                if (config.showOutline) canvas.drawPath(p, outlinePaint)
                canvas.drawPath(p, fillPaint)
            }
            StickerType.CROWN -> {
                val p = AndroidPath().apply {
                    moveTo(-half * 0.76f, half * 0.52f)
                    lineTo(-half * 0.82f, -half * 0.40f)
                    lineTo(-half * 0.32f, half * 0.06f)
                    lineTo(0f, -half * 0.68f)
                    lineTo(half * 0.32f, half * 0.06f)
                    lineTo(half * 0.82f, -half * 0.40f)
                    lineTo(half * 0.76f, half * 0.52f)
                    close()
                }
                if (config.showOutline) canvas.drawPath(p, outlinePaint)
                canvas.drawPath(p, fillPaint)
            }
            StickerType.STAR_AWARD, StickerType.SPARKLE_BURST, StickerType.VERIFIED -> {
                val pts = if (config.type == StickerType.VERIFIED) 16 else 10
                val p = AndroidPath()
                for (i in 0 until pts) {
                    val a = (i * 2.0 * PI / pts) - PI / 2.0
                    val r = if (i % 2 == 0) half * 0.84f else half * 0.44f
                    val px = (r * cos(a)).toFloat()
                    val py = (r * sin(a)).toFloat()
                    if (i == 0) p.moveTo(px, py) else p.lineTo(px, py)
                }
                p.close()
                if (config.showOutline) canvas.drawPath(p, outlinePaint)
                canvas.drawPath(p, fillPaint)
                canvas.drawCircle(0f, 0f, half * 0.22f, accentPaint)
            }
            else -> {
                canvas.drawCircle(0f, 0f, half * 0.78f, fillPaint)
                if (config.showOutline) canvas.drawCircle(0f, 0f, half * 0.78f, outlinePaint)
                canvas.drawCircle(0f, 0f, half * 0.34f, accentPaint)
            }
        }
    }
}
