package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.studioPalette
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.sin

private val LOADING_STATUS_LINES = listOf(
    "Warming up keyframe curves...",
    "Calibrating cosmic color wheels...",
    "Initializing multi-track timeline...",
    "Launching NovaCut Studio..."
)

@Composable
fun NovaCutLoadingScreen(
    durationMs: Long = 1800L,
    modifier: Modifier = Modifier
) {
    val palette = studioPalette()
    val progress = remember { Animatable(0f) }
    var statusIndex by remember { mutableIntStateOf(0) }

    val infiniteTransition = rememberInfiniteTransition(label = "NovaCutLoadingPulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "LogoPulse"
    )
    val orbitAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "OrbitAngle"
    )

    LaunchedEffect(durationMs) {
        val safeDuration = durationMs.coerceAtLeast(300L).toInt()
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = safeDuration, easing = FastOutSlowInEasing)
        )
    }

    LaunchedEffect(durationMs) {
        val stepDelay = (durationMs / LOADING_STATUS_LINES.size).coerceAtLeast(250L)
        for (idx in 1 until LOADING_STATUS_LINES.size) {
            delay(stepDelay)
            statusIndex = idx
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(palette.darkBg)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .testTag("novacut_loading_screen"),
        contentAlignment = Alignment.Center
    ) {
        // Atmospheric radial glow + rotating orbital shimmer ring
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height * 0.44f)
            val glowRadius = size.minDimension * 0.48f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        palette.accentPrimary.copy(alpha = 0.24f),
                        palette.accentSecondary.copy(alpha = 0.10f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = glowRadius
                ),
                radius = glowRadius,
                center = center
            )

            val ringRadius = 92.dp.toPx()
            drawCircle(
                color = palette.accentPrimary.copy(alpha = 0.16f),
                radius = ringRadius,
                center = center,
                style = Stroke(width = 1.5.dp.toPx())
            )
            drawArc(
                brush = Brush.sweepGradient(
                    colors = listOf(
                        Color.Transparent,
                        palette.accentPrimary,
                        palette.accentSecondary,
                        Color.Transparent
                    ),
                    center = center
                ),
                startAngle = orbitAngle,
                sweepAngle = 110f,
                useCenter = false,
                topLeft = Offset(center.x - ringRadius, center.y - ringRadius),
                size = Size(ringRadius * 2f, ringRadius * 2f),
                style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
            )

            val rad = Math.toRadians((orbitAngle + 95f).toDouble())
            val dotCenter = Offset(
                x = center.x + (ringRadius * cos(rad)).toFloat(),
                y = center.y + (ringRadius * sin(rad)).toFloat()
            )
            drawCircle(
                color = palette.accentPrimary,
                radius = 4.dp.toPx(),
                center = dotCenter
            )
        }

        Column(
            modifier = Modifier
                .widthIn(max = 380.dp)
                .fillMaxWidth()
                .padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = Color.Transparent,
                border = androidx.compose.foundation.BorderStroke(
                    width = 1.5.dp,
                    brush = Brush.linearGradient(
                        listOf(palette.accentPrimary, palette.accentSecondary)
                    )
                ),
                modifier = Modifier
                    .size(120.dp)
                    .scale(pulseScale)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.novacut_app_icon),
                    contentDescription = "NovaCut Studio Icon",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(28.dp))
                )
            }

            Spacer(modifier = Modifier.height(26.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Text(
                    text = "NovaCut",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = palette.textPrimary,
                    letterSpacing = 0.6.sp
                )
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = palette.accentContainer,
                    border = androidx.compose.foundation.BorderStroke(1.dp, palette.border)
                ) {
                    Text(
                        text = "PRO",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.onAccentContainer,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            AnimatedContent(
                targetState = LOADING_STATUS_LINES[statusIndex],
                transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(180)) },
                label = "LoadingStatusText"
            ) { statusText ->
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag("novacut_loading_status")
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            // Smooth cosmic gradient progress bar
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.76f)
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(palette.surfaceVariant)
                    .border(0.5.dp, palette.border, RoundedCornerShape(3.dp))
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val fillW = (size.width * progress.value.coerceIn(0.05f, 1f))
                    drawRoundRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(palette.accentPrimary, palette.accentSecondary)
                        ),
                        size = Size(fillW, size.height),
                        cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = "${(progress.value * 100).toInt().coerceIn(0, 100)}%",
                style = MaterialTheme.typography.labelSmall,
                color = palette.textMuted,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}
