package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

private fun StrokeStyle(strokePx: Float) = Stroke(
    width = strokePx,
    cap = StrokeCap.Round,
    join = StrokeJoin.Round
)

// --- EXISTING CUSTOM GLYPHS ---

@Composable
internal fun LayoutMosaicGlyph(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val gap = w * 0.10f
        val leftW = (w - gap) * 0.48f
        val rightX = leftW + gap
        val rightW = w - rightX
        val r = CornerRadius(w * 0.08f, w * 0.08f)

        val leftTopH = h * 0.56f
        drawRoundRect(color = color, topLeft = Offset.Zero, size = Size(leftW, leftTopH), cornerRadius = r)
        drawRoundRect(color = color, topLeft = Offset(0f, leftTopH + gap), size = Size(leftW, h - leftTopH - gap), cornerRadius = r)

        val rightTopH = h * 0.34f
        drawRoundRect(color = color, topLeft = Offset(rightX, 0f), size = Size(rightW, rightTopH), cornerRadius = r)
        drawRoundRect(color = color, topLeft = Offset(rightX, rightTopH + gap), size = Size(rightW, h - rightTopH - gap), cornerRadius = r)
    }
}

@Composable
internal fun SplitPartsGlyph(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val gap = w * 0.09f
        val halfW = (w - gap) / 2f
        val halfH = (h - gap) / 2f
        val r = CornerRadius(w * 0.14f, w * 0.14f)

        drawRoundRect(color = color, topLeft = Offset.Zero, size = Size(halfW, h), cornerRadius = r)
        drawRoundRect(color = color, topLeft = Offset(halfW + gap, 0f), size = Size(halfW, halfH), cornerRadius = r)
        drawRoundRect(color = color, topLeft = Offset(halfW + gap, halfH + gap), size = Size(halfW, halfH), cornerRadius = r)
    }
}

@Composable
internal fun DepthMountainsGlyph(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val baseLine = h * 0.86f

        val leftPeak = Path().apply {
            moveTo(w * 0.06f, baseLine)
            lineTo(w * 0.34f, h * 0.38f)
            lineTo(w * 0.62f, baseLine)
            close()
        }
        drawPath(leftPeak, color = color)

        val rightPeak = Path().apply {
            moveTo(w * 0.34f, baseLine)
            lineTo(w * 0.64f, h * 0.16f)
            lineTo(w * 0.94f, baseLine)
            close()
        }
        drawPath(rightPeak, color = color.copy(alpha = 0.85f))
    }
}

// --- DEFAULT EXTENDED DOCK GLYPHS (OUTLINED SLATE LINE ART) ---

@Composable
internal fun EditScissorsGlyph(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = StrokeStyle(1.8.dp.toPx())
        val r = w * 0.15f

        drawCircle(color = color, radius = r, center = Offset(w * 0.27f, h * 0.74f), style = stroke)
        drawCircle(color = color, radius = r, center = Offset(w * 0.73f, h * 0.74f), style = stroke)

        drawLine(color = color, start = Offset(w * 0.37f, h * 0.63f), end = Offset(w * 0.76f, h * 0.16f), strokeWidth = stroke.width, cap = StrokeCap.Round)
        drawLine(color = color, start = Offset(w * 0.63f, h * 0.63f), end = Offset(w * 0.24f, h * 0.16f), strokeWidth = stroke.width, cap = StrokeCap.Round)
    }
}

@Composable
internal fun AudioNoteGlyph(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = StrokeStyle(1.8.dp.toPx())

        val headR = w * 0.18f
        val headCenter = Offset(w * 0.36f, h * 0.72f)
        drawCircle(color = color, radius = headR, center = headCenter, style = stroke)

        val stemX = headCenter.x + headR
        val path = Path().apply {
            moveTo(stemX, headCenter.y)
            lineTo(stemX, h * 0.15f)
            lineTo(w * 0.80f, h * 0.34f)
        }
        drawPath(path, color = color, style = stroke)
    }
}

@Composable
internal fun TextTeeGlyph(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val strokeW = 1.9.dp.toPx()

        drawLine(color = color, start = Offset(w * 0.18f, h * 0.20f), end = Offset(w * 0.82f, h * 0.20f), strokeWidth = strokeW, cap = StrokeCap.Round)
        drawLine(color = color, start = Offset(w * 0.50f, h * 0.20f), end = Offset(w * 0.50f, h * 0.84f), strokeWidth = strokeW, cap = StrokeCap.Round)
    }
}

@Composable
internal fun EffectsStarWandGlyph(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = StrokeStyle(1.8.dp.toPx())

        val cx = w * 0.44f
        val cy = h * 0.45f
        val outerR = w * 0.35f
        val innerR = outerR * 0.48f
        val starPath = Path()
        for (i in 0 until 10) {
            val angleDeg = -102.0 + i * 36.0
            val rad = Math.toRadians(angleDeg)
            val radLen = if (i % 2 == 0) outerR else innerR
            val px = cx + (kotlin.math.cos(rad) * radLen).toFloat()
            val py = cy + (kotlin.math.sin(rad) * radLen).toFloat()
            if (i == 0) starPath.moveTo(px, py) else starPath.lineTo(px, py)
        }
        starPath.close()
        drawPath(starPath, color = color, style = stroke)

        // Wand handle ray extending down-right
        drawLine(
            color = color,
            start = Offset(cx + outerR * 0.46f, cy + outerR * 0.46f),
            end = Offset(w * 0.86f, h * 0.86f),
            strokeWidth = stroke.width,
            cap = StrokeCap.Round
        )
    }
}

@Composable
internal fun CaptionsBoxGlyph(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = StrokeStyle(1.8.dp.toPx())

        drawRect(
            color = color,
            topLeft = Offset(w * 0.10f, h * 0.18f),
            size = Size(w * 0.80f, h * 0.64f),
            style = stroke
        )
        // Two caption bars rows
        drawLine(color = color, start = Offset(w * 0.24f, h * 0.54f), end = Offset(w * 0.56f, h * 0.54f), strokeWidth = stroke.width, cap = StrokeCap.Round)
        drawLine(color = color, start = Offset(w * 0.66f, h * 0.54f), end = Offset(w * 0.76f, h * 0.54f), strokeWidth = stroke.width, cap = StrokeCap.Round)
        drawLine(color = color, start = Offset(w * 0.24f, h * 0.68f), end = Offset(w * 0.38f, h * 0.68f), strokeWidth = stroke.width, cap = StrokeCap.Round)
        drawLine(color = color, start = Offset(w * 0.48f, h * 0.68f), end = Offset(w * 0.76f, h * 0.68f), strokeWidth = stroke.width, cap = StrokeCap.Round)
    }
}

@Composable
internal fun FiltersVennGlyph(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = StrokeStyle(1.8.dp.toPx())
        val r = w * 0.22f

        // Top ring, bottom-left ring, bottom-right ring
        drawCircle(color = color, radius = r, center = Offset(w * 0.50f, h * 0.34f), style = stroke)
        drawCircle(color = color, radius = r, center = Offset(w * 0.34f, h * 0.64f), style = stroke)
        drawCircle(color = color, radius = r, center = Offset(w * 0.66f, h * 0.64f), style = stroke)
    }
}

@Composable
internal fun AdjustSlidersGlyph(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = StrokeStyle(1.8.dp.toPx())
        val knobR = w * 0.11f

        val y1 = h * 0.33f
        val k1x = w * 0.64f
        drawLine(color = color, start = Offset(w * 0.14f, y1), end = Offset(k1x - knobR, y1), strokeWidth = stroke.width, cap = StrokeCap.Round)
        drawLine(color = color, start = Offset(k1x + knobR, y1), end = Offset(w * 0.86f, y1), strokeWidth = stroke.width, cap = StrokeCap.Round)
        drawCircle(color = color, radius = knobR, center = Offset(k1x, y1), style = stroke)

        val y2 = h * 0.67f
        val k2x = w * 0.36f
        drawLine(color = color, start = Offset(w * 0.14f, y2), end = Offset(k2x - knobR, y2), strokeWidth = stroke.width, cap = StrokeCap.Round)
        drawLine(color = color, start = Offset(k2x + knobR, y2), end = Offset(w * 0.86f, y2), strokeWidth = stroke.width, cap = StrokeCap.Round)
        drawCircle(color = color, radius = knobR, center = Offset(k2x, y2), style = stroke)
    }
}

@Composable
internal fun StickersPeelGlyph(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = StrokeStyle(1.8.dp.toPx())
        val r = w * 0.37f
        val cx = w * 0.50f
        val cy = h * 0.50f

        // Circular body from 0 deg to 270 deg, leaving top-right quadrant for peeled corner
        val rect = Rect(cx - r, cy - r, cx + r, cy + r)
        drawArc(
            color = color,
            startAngle = 0f,
            sweepAngle = 270f,
            useCenter = false,
            topLeft = rect.topLeft,
            size = rect.size,
            style = stroke
        )
        // Peeled top-right corner fold
        val foldPath = Path().apply {
            moveTo(cx, cy - r)
            quadraticTo(cx - r * 0.04f, cy + r * 0.04f, cx + r, cy)
            close()
        }
        drawPath(foldPath, color = color, style = stroke)
    }
}

// --- CLIP-SELECTED DOCK GLYPHS (15 OUTLINED SLATE LINE-ART ICONS) ---

@Composable
internal fun ClipSplitGlyph(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = StrokeStyle(1.8.dp.toPx())

        // Left half ']'
        val left = Path().apply {
            moveTo(w * 0.22f, h * 0.16f)
            lineTo(w * 0.42f, h * 0.16f)
            lineTo(w * 0.42f, h * 0.84f)
            lineTo(w * 0.22f, h * 0.84f)
        }
        drawPath(left, color = color, style = stroke)

        // Right half '['
        val right = Path().apply {
            moveTo(w * 0.78f, h * 0.16f)
            lineTo(w * 0.58f, h * 0.16f)
            lineTo(w * 0.58f, h * 0.84f)
            lineTo(w * 0.78f, h * 0.84f)
        }
        drawPath(right, color = color, style = stroke)
    }
}

@Composable
internal fun ClipLayerUpGlyph(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = StrokeStyle(1.8.dp.toPx())

        // Lower stacked layer plane
        val bottomPlane = Path().apply {
            moveTo(w * 0.14f, h * 0.68f)
            lineTo(w * 0.50f, h * 0.86f)
            lineTo(w * 0.86f, h * 0.68f)
        }
        drawPath(bottomPlane, color = color.copy(alpha = 0.75f), style = stroke)

        // Middle stacked layer plane
        val midPlane = Path().apply {
            moveTo(w * 0.14f, h * 0.52f)
            lineTo(w * 0.50f, h * 0.70f)
            lineTo(w * 0.86f, h * 0.52f)
            lineTo(w * 0.66f, h * 0.42f)
        }
        drawPath(midPlane, color = color, style = stroke)
        drawLine(color = color, start = Offset(w * 0.14f, h * 0.52f), end = Offset(w * 0.34f, h * 0.42f), strokeWidth = stroke.width, cap = StrokeCap.Round)

        // Upward promotion arrow above layers
        drawLine(color = color, start = Offset(w * 0.50f, h * 0.46f), end = Offset(w * 0.50f, h * 0.14f), strokeWidth = stroke.width, cap = StrokeCap.Round)
        drawLine(color = color, start = Offset(w * 0.36f, h * 0.28f), end = Offset(w * 0.50f, h * 0.14f), strokeWidth = stroke.width, cap = StrokeCap.Round)
        drawLine(color = color, start = Offset(w * 0.64f, h * 0.28f), end = Offset(w * 0.50f, h * 0.14f), strokeWidth = stroke.width, cap = StrokeCap.Round)
    }
}

@Composable
internal fun ClipVolumeGlyph(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = StrokeStyle(1.8.dp.toPx())

        val speaker = Path().apply {
            moveTo(w * 0.14f, h * 0.36f)
            lineTo(w * 0.32f, h * 0.36f)
            lineTo(w * 0.54f, h * 0.20f)
            lineTo(w * 0.54f, h * 0.80f)
            lineTo(w * 0.32f, h * 0.64f)
            lineTo(w * 0.14f, h * 0.64f)
            close()
        }
        drawPath(speaker, color = color, style = stroke)

        drawLine(color = color, start = Offset(w * 0.70f, h * 0.30f), end = Offset(w * 0.70f, h * 0.70f), strokeWidth = stroke.width, cap = StrokeCap.Round)
        drawLine(color = color, start = Offset(w * 0.84f, h * 0.38f), end = Offset(w * 0.84f, h * 0.62f), strokeWidth = stroke.width, cap = StrokeCap.Round)
    }
}

@Composable
internal fun ClipAnimationsGlyph(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = StrokeStyle(1.8.dp.toPx())

        drawRect(
            color = color,
            topLeft = Offset(w * 0.14f, h * 0.16f),
            size = Size(w * 0.72f, h * 0.68f),
            style = stroke
        )
        val play = Path().apply {
            moveTo(w * 0.43f, h * 0.37f)
            lineTo(w * 0.63f, h * 0.50f)
            lineTo(w * 0.43f, h * 0.63f)
            close()
        }
        drawPath(play, color = color, style = stroke)
    }
}

@Composable
internal fun ClipDeleteGlyph(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = StrokeStyle(1.8.dp.toPx())

        // Top small handle
        drawLine(color = color, start = Offset(w * 0.50f, h * 0.13f), end = Offset(w * 0.50f, h * 0.24f), strokeWidth = stroke.width, cap = StrokeCap.Round)
        // Lid bar
        drawLine(color = color, start = Offset(w * 0.18f, h * 0.24f), end = Offset(w * 0.82f, h * 0.24f), strokeWidth = stroke.width, cap = StrokeCap.Round)
        // Bin rectangle
        drawRect(
            color = color,
            topLeft = Offset(w * 0.26f, h * 0.24f),
            size = Size(w * 0.48f, h * 0.58f),
            style = stroke
        )
    }
}

@Composable
internal fun ClipSpeedGlyph(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = StrokeStyle(1.8.dp.toPx())
        val cx = w * 0.50f
        val cy = h * 0.54f
        val outerR = w * 0.36f
        val dotR = w * 0.08f

        // Open circle gauge
        val rect = Rect(cx - outerR, cy - outerR, cx + outerR, cy + outerR)
        drawArc(
            color = color,
            startAngle = -55f,
            sweepAngle = 315f,
            useCenter = false,
            topLeft = rect.topLeft,
            size = rect.size,
            style = stroke
        )
        drawCircle(color = color, radius = dotR, center = Offset(cx, cy), style = stroke)
        // Needle pointing upper-right
        drawLine(
            color = color,
            start = Offset(cx + dotR * 0.7f, cy - dotR * 0.7f),
            end = Offset(cx + outerR * 0.72f, cy - outerR * 0.72f),
            strokeWidth = stroke.width,
            cap = StrokeCap.Round
        )
    }
}

@Composable
internal fun ClipBeatsGlyph(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = StrokeStyle(1.8.dp.toPx())

        drawLine(color = color, start = Offset(w * 0.24f, h * 0.18f), end = Offset(w * 0.24f, h * 0.84f), strokeWidth = stroke.width, cap = StrokeCap.Round)
        val flag = Path().apply {
            moveTo(w * 0.24f, h * 0.20f)
            lineTo(w * 0.78f, h * 0.20f)
            lineTo(w * 0.64f, h * 0.38f)
            lineTo(w * 0.78f, h * 0.56f)
            lineTo(w * 0.24f, h * 0.56f)
        }
        drawPath(flag, color = color, style = stroke)
    }
}

@Composable
internal fun ClipCropGlyph(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = StrokeStyle(1.8.dp.toPx())

        // Top-left to bottom-left-overhang crop arm
        drawLine(color = color, start = Offset(w * 0.28f, h * 0.14f), end = Offset(w * 0.28f, h * 0.72f), strokeWidth = stroke.width, cap = StrokeCap.Round)
        drawLine(color = color, start = Offset(w * 0.28f, h * 0.72f), end = Offset(w * 0.86f, h * 0.72f), strokeWidth = stroke.width, cap = StrokeCap.Round)

        // Top overhang & right overhang crop arm
        drawLine(color = color, start = Offset(w * 0.14f, h * 0.28f), end = Offset(w * 0.72f, h * 0.28f), strokeWidth = stroke.width, cap = StrokeCap.Round)
        drawLine(color = color, start = Offset(w * 0.72f, h * 0.28f), end = Offset(w * 0.72f, h * 0.86f), strokeWidth = stroke.width, cap = StrokeCap.Round)

        // Dashed diagonal
        drawLine(
            color = color,
            start = Offset(w * 0.30f, h * 0.70f),
            end = Offset(w * 0.70f, h * 0.30f),
            strokeWidth = 1.6.dp.toPx(),
            cap = StrokeCap.Round,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.5.dp.toPx(), 2.5.dp.toPx()), 0f)
        )
    }
}

@Composable
internal fun ClipDuplicateGlyph(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = StrokeStyle(1.8.dp.toPx())

        // Front square
        drawRect(
            color = color,
            topLeft = Offset(w * 0.18f, h * 0.32f),
            size = Size(w * 0.48f, h * 0.48f),
            style = stroke
        )
        // Behind top-right corner L-frame
        val back = Path().apply {
            moveTo(w * 0.34f, h * 0.18f)
            lineTo(w * 0.82f, h * 0.18f)
            lineTo(w * 0.82f, h * 0.66f)
        }
        drawPath(back, color = color, style = stroke)
    }
}

@Composable
internal fun ClipReplaceGlyph(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = StrokeStyle(1.8.dp.toPx())

        // Top loop pointing right
        val topLoop = Path().apply {
            moveTo(w * 0.20f, h * 0.42f)
            lineTo(w * 0.20f, h * 0.28f)
            lineTo(w * 0.80f, h * 0.28f)
        }
        drawPath(topLoop, color = color, style = stroke)
        // Top arrow tip
        drawLine(color = color, start = Offset(w * 0.69f, h * 0.18f), end = Offset(w * 0.80f, h * 0.28f), strokeWidth = stroke.width, cap = StrokeCap.Round)
        drawLine(color = color, start = Offset(w * 0.69f, h * 0.38f), end = Offset(w * 0.80f, h * 0.28f), strokeWidth = stroke.width, cap = StrokeCap.Round)

        // Bottom loop pointing left
        val bottomLoop = Path().apply {
            moveTo(w * 0.80f, h * 0.58f)
            lineTo(w * 0.80f, h * 0.72f)
            lineTo(w * 0.20f, h * 0.72f)
        }
        drawPath(bottomLoop, color = color, style = stroke)
        // Bottom arrow tip
        drawLine(color = color, start = Offset(w * 0.31f, h * 0.62f), end = Offset(w * 0.20f, h * 0.72f), strokeWidth = stroke.width, cap = StrokeCap.Round)
        drawLine(color = color, start = Offset(w * 0.31f, h * 0.82f), end = Offset(w * 0.20f, h * 0.72f), strokeWidth = stroke.width, cap = StrokeCap.Round)
    }
}

@Composable
internal fun ClipFreezeGlyph(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = StrokeStyle(1.8.dp.toPx())

        drawLine(color = color, start = Offset(w * 0.16f, h * 0.20f), end = Offset(w * 0.16f, h * 0.80f), strokeWidth = stroke.width, cap = StrokeCap.Round)
        drawRect(color = color, topLeft = Offset(w * 0.32f, h * 0.20f), size = Size(w * 0.36f, h * 0.60f), style = stroke)
        drawLine(color = color, start = Offset(w * 0.84f, h * 0.20f), end = Offset(w * 0.84f, h * 0.80f), strokeWidth = stroke.width, cap = StrokeCap.Round)
    }
}

@Composable
internal fun ClipReverseGlyph(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = StrokeStyle(1.8.dp.toPx())
        val cx = w * 0.50f
        val cy = h * 0.50f
        val r = w * 0.36f

        val rect = Rect(cx - r, cy - r, cx + r, cy + r)
        drawArc(
            color = color,
            startAngle = 45f,
            sweepAngle = 290f,
            useCenter = false,
            topLeft = rect.topLeft,
            size = rect.size,
            style = stroke
        )
        // Arrowhead near bottom-right of arc
        val ax = cx + r * 0.66f
        val ay = cy + r * 0.66f
        drawLine(color = color, start = Offset(ax - w * 0.01f, ay - h * 0.13f), end = Offset(ax, ay), strokeWidth = stroke.width, cap = StrokeCap.Round)
        drawLine(color = color, start = Offset(ax + w * 0.11f, ay + h * 0.02f), end = Offset(ax, ay), strokeWidth = stroke.width, cap = StrokeCap.Round)

        // Centered outlined play triangle
        val play = Path().apply {
            moveTo(w * 0.43f, h * 0.37f)
            lineTo(w * 0.62f, h * 0.50f)
            lineTo(w * 0.43f, h * 0.63f)
            close()
        }
        drawPath(play, color = color, style = stroke)
    }
}

@Composable
internal fun ClipUnlinkGlyph(
    color: Color,
    backgroundColor: Color = Color(0xFF0E121B),
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = StrokeStyle(1.8.dp.toPx())

        // Top-left frame
        drawRect(
            color = color,
            topLeft = Offset(w * 0.14f, h * 0.18f),
            size = Size(w * 0.42f, h * 0.36f),
            style = stroke
        )
        // Overlapping center-right frame
        drawRect(
            color = color,
            topLeft = Offset(w * 0.38f, h * 0.34f),
            size = Size(w * 0.40f, h * 0.36f),
            style = stroke
        )
        // Bottom-right prohibition circle badge with opaque dock cutout backing
        val bx = w * 0.70f
        val by = h * 0.72f
        val br = w * 0.17f
        drawCircle(color = backgroundColor, radius = br + 2.dp.toPx(), center = Offset(bx, by))
        drawCircle(color = color, radius = br, center = Offset(bx, by), style = stroke)
        drawLine(
            color = color,
            start = Offset(bx - br * 0.68f, by - br * 0.68f),
            end = Offset(bx + br * 0.68f, by + br * 0.68f),
            strokeWidth = stroke.width,
            cap = StrokeCap.Round
        )
    }
}
