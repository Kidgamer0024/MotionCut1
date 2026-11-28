package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Animation
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.window.Dialog
import com.example.model.ClipItem
import com.example.model.MotionBlurConfig
import com.example.ui.theme.studioPalette
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun ClipVolumeDialog(
    clip: ClipItem,
    onApplyVolume: (Float) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = studioPalette()
    var draftVol by remember(clip.id, clip.volume) {
        mutableFloatStateOf(clip.volume.coerceIn(0f, 2f))
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .testTag("clip_volume_dialog"),
            color = palette.darkBg,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, palette.border)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = if (draftVol <= 0.01f) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = null,
                            tint = palette.accentPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Clip Volume",
                            style = MaterialTheme.typography.titleMedium,
                            color = palette.textPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = palette.textSecondary)
                    }
                }

                Text(
                    text = "${clip.title} • ${(draftVol * 100f).roundToInt()}%",
                    color = palette.textSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(12.dp))

                Slider(
                    value = draftVol,
                    onValueChange = { draftVol = it.coerceIn(0f, 2f) },
                    valueRange = 0f..2f,
                    colors = SliderDefaults.colors(
                        thumbColor = palette.accentPrimary,
                        activeTrackColor = palette.accentPrimary,
                        inactiveTrackColor = palette.border
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("clip_volume_slider")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        "Mute (0%)" to 0f,
                        "100%" to 1.0f,
                        "Boost (150%)" to 1.5f
                    ).forEach { (label, preset) ->
                        val isActive = kotlin.math.abs(draftVol - preset) < 0.04f
                        Surface(
                            color = if (isActive) palette.accentPrimary.copy(alpha = 0.2f) else palette.surfaceVariant,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(
                                1.dp,
                                if (isActive) palette.accentPrimary else palette.border
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { draftVol = preset }
                                .testTag("volume_preset_${(preset * 100).roundToInt()}")
                        ) {
                            Text(
                                text = label,
                                color = if (isActive) palette.accentPrimary else palette.textPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Button(
                    onClick = {
                        onApplyVolume(draftVol)
                        onDismiss()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .testTag("apply_volume_button"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.accentPrimary,
                        contentColor = palette.onAccentPrimary
                    ),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("Apply Volume (${(draftVol * 100f).roundToInt()}%)", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

private data class ClipAnimationOption(
    val id: String,
    val title: String,
    val description: String,
    val accent: Color
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ClipAnimationsDialog(
    clip: ClipItem,
    onApplyAnimation: (animId: String, label: String) -> Unit,
    onUpdateMotionBlur: (MotionBlurConfig) -> Unit = {},
    onDismiss: () -> Unit
) {
    val palette = studioPalette()
    val options = remember(palette) {
        listOf(
            ClipAnimationOption("fade_in", "Fade In", "Smooth opacity reveal at clip start", palette.accentPrimary),
            ClipAnimationOption("pop_zoom", "Pop Zoom", "Bouncy scale entrance from 65% to 100%", palette.success),
            ClipAnimationOption("slide_up", "Slide Up", "Glides vertically into frame", palette.accentSecondary),
            ClipAnimationOption("pulse_loop", "Pulse Beat", "Subtle rhythmic zoom swell across clip", palette.accentTertiary),
            ClipAnimationOption("rotate_in", "Spin Drift", "Gentle -25° rotational settle", palette.accentPrimary),
            ClipAnimationOption("none", "None (Reset)", "Clear entrance/loop motion curves", palette.danger)
        )
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .testTag("clip_animations_dialog"),
            color = palette.darkBg,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, palette.border)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Animation, contentDescription = null, tint = palette.accentSecondary, modifier = Modifier.size(20.dp))
                        Text(
                            text = "Clip Animations",
                            style = MaterialTheme.typography.titleMedium,
                            color = palette.textPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = palette.textSecondary)
                    }
                }

                Text(
                    text = "Target: ${clip.title}",
                    color = palette.textMuted,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(12.dp))

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    options.forEach { anim ->
                        Surface(
                            color = palette.surfaceVariant,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, anim.accent.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    onApplyAnimation(anim.id, anim.title)
                                    onDismiss()
                                }
                                .testTag("clip_anim_${anim.id}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(anim.title, color = palette.textPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    Text(anim.description, color = palette.textSecondary, fontSize = 11.sp)
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))
                    Surface(
                        color = palette.cardBg,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, if (clip.motionBlur.enabled) palette.accentPrimary else palette.border),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Motion Blur", color = palette.textPrimary, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                    Text("Velocity shutter streak on animated motion", color = palette.textMuted, fontSize = 10.sp)
                                }
                                Switch(
                                    checked = clip.motionBlur.enabled,
                                    onCheckedChange = { enabled ->
                                        onUpdateMotionBlur(clip.motionBlur.copy(enabled = enabled))
                                    },
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = palette.onAccentPrimary,
                                        checkedTrackColor = palette.accentPrimary,
                                        uncheckedThumbColor = palette.textMuted,
                                        uncheckedTrackColor = palette.surfaceVariant
                                    ),
                                    modifier = Modifier.testTag("animation_motion_blur_switch")
                                )
                            }
                            if (clip.motionBlur.enabled) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text("Intensity", color = palette.textSecondary, fontSize = 10.sp)
                                    Slider(
                                        value = clip.motionBlur.intensity.coerceIn(0f, 1f),
                                        onValueChange = { onUpdateMotionBlur(clip.motionBlur.copy(intensity = it)) },
                                        valueRange = 0f..1f,
                                        colors = SliderDefaults.colors(
                                            thumbColor = palette.accentPrimary,
                                            activeTrackColor = palette.accentPrimary,
                                            inactiveTrackColor = palette.border
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(28.dp)
                                            .testTag("animation_motion_blur_slider")
                                    )
                                    Text(
                                        text = "${(clip.motionBlur.intensity * 100).roundToInt()}%",
                                        color = palette.accentPrimary,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BeatMarkersDialog(
    clip: ClipItem,
    currentTimeMs: Long = 0L,
    onAddBeatAtPlayhead: (withPulse: Boolean) -> Unit,
    onAutoBeatBpm: (bpm: Int, withPulse: Boolean) -> Unit,
    onRemoveBeatMarker: (markerRelMs: Long) -> Unit = {},
    onSeekToMarker: (absTimeMs: Long) -> Unit = {},
    onClearBeats: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = studioPalette()
    var withPulse by remember { mutableStateOf(true) }
    val relPlayheadMs = (currentTimeMs - clip.startTimeMs).coerceIn(0L, clip.durationMs)

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .testTag("clip_beats_dialog"),
            color = palette.darkBg,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, palette.border)
        ) {
            Column(
                modifier = Modifier
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Flag, contentDescription = null, tint = palette.accentTertiary, modifier = Modifier.size(20.dp))
                        Text(
                            text = "Beat Markers (${clip.beatMarkersMs.size})",
                            style = MaterialTheme.typography.titleMedium,
                            color = palette.textPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = palette.textSecondary)
                    }
                }

                Text(
                    text = "Place beat markers on '${clip.title}' at ${String.format(Locale.US, "%.2fs", relPlayheadMs / 1000f)}.",
                    color = palette.textMuted,
                    fontSize = 11.sp
                )

                Spacer(modifier = Modifier.height(10.dp))

                Surface(
                    color = palette.surfaceVariant,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, palette.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Add Scale Pulse on Beat",
                                color = palette.textPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = if (withPulse) "Places marker + 112% bounce keyframe" else "Places timeline beat flag only",
                                color = palette.textMuted,
                                fontSize = 10.sp
                            )
                        }
                        Switch(
                            checked = withPulse,
                            onCheckedChange = { withPulse = it },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = palette.onAccentPrimary,
                                checkedTrackColor = palette.accentTertiary,
                                uncheckedThumbColor = palette.textMuted,
                                uncheckedTrackColor = palette.cardBg
                            ),
                            modifier = Modifier.testTag("beat_pulse_toggle")
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Button(
                    onClick = {
                        onAddBeatAtPlayhead(withPulse)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .testTag("add_beat_playhead_button"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.accentTertiary,
                        contentColor = if (palette.isLight) Color.White else Color.Black
                    ),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Default.Flag, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Place Beat Marker at Playhead", fontWeight = FontWeight.Bold)
                }

                Spacer(modifier = Modifier.height(10.dp))
                Text("AUTO-GENERATE RHYTHM MARKERS", color = palette.accentPrimary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(95, 120, 140).forEach { bpm ->
                        Surface(
                            color = palette.cardBg,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, palette.accentPrimary.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    onAutoBeatBpm(bpm, withPulse)
                                    onDismiss()
                                }
                                .testTag("auto_beat_${bpm}_button")
                        ) {
                            Column(
                                modifier = Modifier.padding(vertical = 10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text("$bpm BPM", color = palette.textPrimary, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                Text(if (withPulse) "Pulse Grid" else "Flags Grid", color = palette.accentPrimary, fontSize = 10.sp)
                            }
                        }
                    }
                }

                if (clip.beatMarkersMs.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "PLACED BEAT MARKERS (TAP TO SEEK)",
                        color = palette.accentTertiary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 120.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        clip.beatMarkersMs.forEachIndexed { idx, relMs ->
                            Surface(
                                color = palette.surfaceVariant,
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, palette.accentTertiary.copy(alpha = 0.55f)),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { onSeekToMarker(clip.startTimeMs + relMs) }
                                    .testTag("beat_marker_chip_$idx")
                            ) {
                                Row(
                                    modifier = Modifier.padding(start = 8.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Flag,
                                        contentDescription = null,
                                        tint = palette.accentTertiary,
                                        modifier = Modifier.size(11.dp)
                                    )
                                    Text(
                                        text = String.format(Locale.US, "%.2fs", relMs / 1000f),
                                        color = palette.textPrimary,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Remove Beat Marker",
                                        tint = palette.textMuted,
                                        modifier = Modifier
                                            .size(14.dp)
                                            .clickable { onRemoveBeatMarker(relMs) }
                                            .testTag("remove_beat_marker_$idx")
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = {
                        onClearBeats()
                        onDismiss()
                    },
                    border = BorderStroke(1.dp, palette.danger.copy(alpha = 0.6f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp)
                        .testTag("clear_beats_button")
                ) {
                    Text("Clear Beat Markers", color = palette.danger, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
