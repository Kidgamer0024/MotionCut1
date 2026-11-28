package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.ProjectMappers
import com.example.model.ClipItem
import com.example.model.ClipType
import com.example.ui.theme.studioPalette
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import com.example.engine.KeyframeEvaluator
import com.example.model.SpeedRampPoint
import java.util.Locale
import kotlin.math.abs

private data class SpeedPreset(val label: String, val speed: Float)

private data class SpeedRampPreset(val id: String, val label: String, val points: List<SpeedRampPoint>)

private val SPEED_RAMP_PRESETS = listOf(
    SpeedRampPreset(
        "hero",
        "Hero Ramp",
        listOf(
            SpeedRampPoint(0.0f, 1.0f),
            SpeedRampPoint(0.28f, 2.6f),
            SpeedRampPoint(0.55f, 0.35f),
            SpeedRampPoint(0.82f, 2.2f),
            SpeedRampPoint(1.0f, 1.0f)
        )
    ),
    SpeedRampPreset(
        "bullet",
        "Bullet Time",
        listOf(
            SpeedRampPoint(0.0f, 1.8f),
            SpeedRampPoint(0.35f, 0.25f),
            SpeedRampPoint(0.65f, 0.25f),
            SpeedRampPoint(1.0f, 1.8f)
        )
    ),
    SpeedRampPreset(
        "flash",
        "Flash Out",
        listOf(
            SpeedRampPoint(0.0f, 0.6f),
            SpeedRampPoint(0.5f, 1.3f),
            SpeedRampPoint(1.0f, 3.2f)
        )
    ),
    SpeedRampPreset("flat", "Flat 1.0x", emptyList())
)

private val SPEED_PRESETS = listOf(
    SpeedPreset("0.25x", 0.25f),
    SpeedPreset("0.5x", 0.5f),
    SpeedPreset("0.75x", 0.75f),
    SpeedPreset("1.0x", 1.0f),
    SpeedPreset("1.25x", 1.25f),
    SpeedPreset("1.5x", 1.5f),
    SpeedPreset("2.0x", 2.0f),
    SpeedPreset("3.0x", 3.0f),
    SpeedPreset("4.0x", 4.0f)
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ClipSpeedPanel(
    selectedClip: ClipItem?,
    onApplySpeed: (speed: Float, preserveAudioPitch: Boolean, isReversed: Boolean, adjustDuration: Boolean) -> Unit,
    onApplySpeedRamp: (List<SpeedRampPoint>) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val palette = studioPalette()
    if (selectedClip == null) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(palette.darkBg)
                .padding(16.dp)
                .testTag("clip_speed_empty_state"),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Speed,
                    contentDescription = "Clip Speed",
                    tint = palette.accentPrimary,
                    modifier = Modifier.size(34.dp)
                )
                Text(
                    text = "Select any clip (video, audio, text, 3D) to customize playback speed",
                    color = palette.textSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
        return
    }

    var draftSpeed by remember(selectedClip.id, selectedClip.speed) {
        mutableFloatStateOf(selectedClip.speed.coerceIn(0.25f, 4.0f))
    }
    var preservePitch by remember(selectedClip.id, selectedClip.preserveAudioPitch) {
        mutableStateOf(selectedClip.preserveAudioPitch)
    }
    var isReversed by remember(selectedClip.id, selectedClip.isReversed) {
        mutableStateOf(selectedClip.isReversed)
    }
    var adjustDuration by remember(selectedClip.id) {
        mutableStateOf(true)
    }

    val safeOldSpeed = selectedClip.speed.coerceIn(0.25f, 4.0f)
    val safeNewSpeed = draftSpeed.coerceIn(0.25f, 4.0f)
    val projectedDurationMs = if (adjustDuration) {
        ((selectedClip.durationMs * (safeOldSpeed / safeNewSpeed)).toLong()).coerceIn(250L, 120_000L)
    } else {
        selectedClip.durationMs
    }
    val hasAudioStream = selectedClip.type == ClipType.AUDIO || selectedClip.type == ClipType.VIDEO_SAMPLE

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .background(palette.darkBg)
            .padding(10.dp)
            .testTag("clip_speed_panel"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Header & Live Duration Readout
        Surface(
            color = palette.cardBg,
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, palette.border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = if (hasAudioStream) Icons.Default.Audiotrack else Icons.Default.Speed,
                            contentDescription = null,
                            tint = if (hasAudioStream) palette.success else palette.accentPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = selectedClip.title,
                            color = palette.textPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = if (hasAudioStream) {
                            "${selectedClip.type.label} • Audio & Video Timing"
                        } else {
                            "${selectedClip.type.label} • Layer Timing & Motion Speed"
                        },
                        color = if (hasAudioStream) palette.success else palette.accentPrimary,
                        fontSize = 10.sp
                    )
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = String.format(Locale.US, "%.2fx", safeNewSpeed),
                        color = palette.accentTertiary,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 16.sp
                    )
                    Text(
                        text = "${ProjectMappers.formatDuration(selectedClip.durationMs)} -> ${ProjectMappers.formatDuration(projectedDurationMs)}",
                        color = palette.textSecondary,
                        fontSize = 10.sp
                    )
                }
            }
        }

        // Preset Multiplier Chips
        Text("Speed Presets", color = palette.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            SPEED_PRESETS.forEach { preset ->
                val isSelected = abs(draftSpeed - preset.speed) < 0.02f
                Surface(
                    color = if (isSelected) palette.accentContainer else palette.surfaceVariant,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, if (isSelected) palette.accentPrimary else palette.border),
                    modifier = Modifier
                        .height(36.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            draftSpeed = preset.speed
                            onApplySpeed(preset.speed, preservePitch, isReversed, adjustDuration)
                        }
                        .testTag("speed_preset_${preset.label}")
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = preset.label,
                            color = if (isSelected) palette.onAccentContainer else palette.textPrimary,
                            fontSize = 11.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }
        }

        // Fine Speed Slider
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Speed", color = palette.textSecondary, fontSize = 11.sp, modifier = Modifier.width(46.dp))
            Slider(
                value = draftSpeed,
                onValueChange = { draftSpeed = ((it * 20f).toInt() / 20f).coerceIn(0.25f, 4.0f) },
                valueRange = 0.25f..4.0f,
                colors = SliderDefaults.colors(
                    thumbColor = palette.accentPrimary,
                    activeTrackColor = palette.accentPrimary,
                    inactiveTrackColor = palette.border
                ),
                modifier = Modifier
                    .weight(1f)
                    .testTag("clip_speed_slider")
            )
            Text(
                text = String.format(Locale.US, "%.2fx", draftSpeed),
                color = palette.accentPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.width(42.dp)
            )
        }

        // Audio Pitch, Reverse Playback, Auto-Duration Controls
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SpeedToggleRow(
                title = "Preserve Audio Pitch",
                subtitle = if (hasAudioStream) {
                    "Keeps voice & music pitch natural across speed changes"
                } else {
                    "Saved with clip audio metadata"
                },
                checked = preservePitch,
                accentColor = palette.accentPrimary,
                testTag = "preserve_pitch_switch",
                onCheckedChange = {
                    preservePitch = it
                    onApplySpeed(draftSpeed, it, isReversed, adjustDuration)
                }
            )
            SpeedToggleRow(
                title = "Reverse Playback",
                subtitle = "Plays frames, animations, and audio backward",
                checked = isReversed,
                accentColor = palette.danger,
                testTag = "reverse_clip_switch",
                onCheckedChange = {
                    isReversed = it
                    onApplySpeed(draftSpeed, preservePitch, it, adjustDuration)
                }
            )
            SpeedToggleRow(
                title = "Auto-Adjust Clip Duration",
                subtitle = "Scales timeline clip length inversely with speed",
                checked = adjustDuration,
                accentColor = palette.accentPrimary,
                testTag = "adjust_duration_switch",
                onCheckedChange = { adjustDuration = it }
            )
        }

        // Commit Speed Button (for slider adjustments)
        Button(
            onClick = { onApplySpeed(draftSpeed, preservePitch, isReversed, adjustDuration) },
            colors = ButtonDefaults.buttonColors(
                containerColor = palette.accentPrimary,
                contentColor = palette.onAccentPrimary
            ),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("apply_clip_speed_button")
        ) {
            Icon(Icons.Default.SwapHoriz, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "Apply ${String.format(Locale.US, "%.2fx", draftSpeed)} Speed & Timing",
                fontWeight = FontWeight.ExtraBold,
                fontSize = 12.sp
            )
        }

        // Speed Ramping Curve Editor
        var rampPoints by remember(selectedClip.id, selectedClip.speedRampPoints) {
            mutableStateOf(
                selectedClip.speedRampPoints.ifEmpty {
                    listOf(SpeedRampPoint(0f, 1f), SpeedRampPoint(0.5f, 1f), SpeedRampPoint(1f, 1f))
                }
            )
        }
        val startSpeed = rampPoints.firstOrNull()?.speed ?: 1f
        val midSpeed = rampPoints.getOrNull(rampPoints.size / 2)?.speed ?: 1f
        val endSpeed = rampPoints.lastOrNull()?.speed ?: 1f

        Surface(
            color = palette.cardBg,
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, palette.border),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("speed_ramp_section")
        ) {
            Column(
                modifier = Modifier.padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Speed Ramping Curve",
                        color = palette.accentTertiary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                    Text(
                        text = if (selectedClip.speedRampPoints.size >= 2) "Ramp Active" else "Linear 1.0x",
                        color = if (selectedClip.speedRampPoints.size >= 2) palette.accentPrimary else palette.textMuted,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                // Speed Ramp Curve Canvas
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(84.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.panelBg)
                        .padding(10.dp)
                        .testTag("speed_ramp_canvas")
                ) {
                    val w = size.width
                    val h = size.height
                    val baselineY = h - ((1f - 0.2f) / 3.8f) * h
                    drawLine(
                        color = palette.textMuted.copy(alpha = 0.35f),
                        start = Offset(0f, baselineY),
                        end = Offset(w, baselineY),
                        strokeWidth = 1.5f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
                    )
                    val path = Path()
                    val steps = 48
                    for (i in 0..steps) {
                        val frac = i.toFloat() / steps.toFloat()
                        val spd = KeyframeEvaluator.evaluateSpeedRampFactor(rampPoints, frac).coerceIn(0.2f, 4.0f)
                        val sx = frac * w
                        val sy = h - ((spd - 0.2f) / 3.8f) * h
                        if (i == 0) path.moveTo(sx, sy) else path.lineTo(sx, sy)
                    }
                    drawPath(path, color = palette.accentTertiary, style = Stroke(width = 3.dp.toPx()))
                    rampPoints.forEach { pt ->
                        val sx = pt.positionFraction.coerceIn(0f, 1f) * w
                        val sy = h - ((pt.speed.coerceIn(0.2f, 4.0f) - 0.2f) / 3.8f) * h
                        drawCircle(palette.surface, 5.dp.toPx(), Offset(sx, sy))
                        drawCircle(palette.accentPrimary, 5.dp.toPx(), Offset(sx, sy), style = Stroke(2.dp.toPx()))
                    }
                }

                // Speed Ramp Presets
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SPEED_RAMP_PRESETS.forEach { preset ->
                        Surface(
                            color = palette.surfaceVariant,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, palette.border),
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    rampPoints = preset.points.ifEmpty {
                                        listOf(SpeedRampPoint(0f, 1f), SpeedRampPoint(0.5f, 1f), SpeedRampPoint(1f, 1f))
                                    }
                                    onApplySpeedRamp(preset.points)
                                }
                                .testTag("speed_ramp_preset_${preset.id}")
                        ) {
                            Text(
                                text = preset.label,
                                color = palette.textPrimary,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                            )
                        }
                    }
                }

                // Start / Mid / End custom speed point sliders
                listOf(
                    Triple("Start", startSpeed, "speed_ramp_start_slider") to { v: Float ->
                        val updated = listOf(
                            SpeedRampPoint(0f, v),
                            SpeedRampPoint(0.5f, midSpeed),
                            SpeedRampPoint(1f, endSpeed)
                        )
                        rampPoints = updated
                        onApplySpeedRamp(updated)
                    },
                    Triple("Mid", midSpeed, "speed_ramp_mid_slider") to { v: Float ->
                        val updated = listOf(
                            SpeedRampPoint(0f, startSpeed),
                            SpeedRampPoint(0.5f, v),
                            SpeedRampPoint(1f, endSpeed)
                        )
                        rampPoints = updated
                        onApplySpeedRamp(updated)
                    },
                    Triple("End", endSpeed, "speed_ramp_end_slider") to { v: Float ->
                        val updated = listOf(
                            SpeedRampPoint(0f, startSpeed),
                            SpeedRampPoint(0.5f, midSpeed),
                            SpeedRampPoint(1f, v)
                        )
                        rampPoints = updated
                        onApplySpeedRamp(updated)
                    }
                ).forEach { (meta, onSlide) ->
                    val (label, valSpeed, tag) = meta
                    Row(
                        modifier = Modifier.fillMaxWidth().height(28.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(label, color = palette.textSecondary, fontSize = 10.sp, modifier = Modifier.width(34.dp))
                        Slider(
                            value = valSpeed.coerceIn(0.25f, 4.0f),
                            onValueChange = onSlide,
                            valueRange = 0.25f..4.0f,
                            colors = SliderDefaults.colors(
                                thumbColor = palette.accentPrimary,
                                activeTrackColor = palette.accentPrimary,
                                inactiveTrackColor = palette.border
                            ),
                            modifier = Modifier.weight(1f).testTag(tag)
                        )
                        Text(
                            text = String.format(Locale.US, "%.2fx", valSpeed),
                            color = palette.accentPrimary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.width(36.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SpeedToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    accentColor: Color,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    val palette = studioPalette()
    Surface(
        color = palette.surfaceVariant,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, palette.border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(title, color = palette.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Text(subtitle, color = palette.textMuted, fontSize = 10.sp)
            }
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = palette.onAccentPrimary,
                    checkedTrackColor = accentColor,
                    uncheckedThumbColor = palette.textMuted,
                    uncheckedTrackColor = palette.surface
                ),
                modifier = Modifier.testTag(testTag)
            )
        }
    }
}
