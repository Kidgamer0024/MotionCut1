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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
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
import com.example.ui.theme.CutRose
import com.example.ui.theme.KeyframeViolet
import com.example.ui.theme.MotionCyan
import com.example.ui.theme.PlayheadAmber
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioCardBg
import com.example.ui.theme.StudioDarkBg
import com.example.ui.theme.StudioSurfaceVariant
import com.example.ui.theme.SuccessEmerald
import kotlin.math.roundToInt

@Composable
fun ClipVolumeDialog(
    clip: ClipItem,
    onApplyVolume: (Float) -> Unit,
    onDismiss: () -> Unit
) {
    var draftVol by remember(clip.id, clip.volume) {
        mutableFloatStateOf(clip.volume.coerceIn(0f, 2f))
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .testTag("clip_volume_dialog"),
            color = StudioDarkBg,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, StudioBorder)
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
                            tint = MotionCyan,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Clip Volume",
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.LightGray)
                    }
                }

                Text(
                    text = "${clip.title} • ${(draftVol * 100f).roundToInt()}%",
                    color = Color.LightGray,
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
                        thumbColor = MotionCyan,
                        activeTrackColor = MotionCyan,
                        inactiveTrackColor = StudioBorder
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
                        Surface(
                            color = if (kotlin.math.abs(draftVol - preset) < 0.04f) MotionCyan.copy(alpha = 0.2f) else StudioSurfaceVariant,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(
                                1.dp,
                                if (kotlin.math.abs(draftVol - preset) < 0.04f) MotionCyan else StudioBorder
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { draftVol = preset }
                                .testTag("volume_preset_${(preset * 100).roundToInt()}")
                        ) {
                            Text(
                                text = label,
                                color = Color.White,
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
                    colors = ButtonDefaults.buttonColors(containerColor = MotionCyan, contentColor = Color.Black),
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
    val options = remember {
        listOf(
            ClipAnimationOption("fade_in", "Fade In", "Smooth opacity reveal at clip start", MotionCyan),
            ClipAnimationOption("pop_zoom", "Pop Zoom", "Bouncy scale entrance from 65% to 100%", SuccessEmerald),
            ClipAnimationOption("slide_up", "Slide Up", "Glides vertically into frame", KeyframeViolet),
            ClipAnimationOption("pulse_loop", "Pulse Beat", "Subtle rhythmic zoom swell across clip", PlayheadAmber),
            ClipAnimationOption("rotate_in", "Spin Drift", "Gentle -25° rotational settle", MotionCyan),
            ClipAnimationOption("none", "None (Reset)", "Clear entrance/loop motion curves", CutRose)
        )
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .testTag("clip_animations_dialog"),
            color = StudioDarkBg,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, StudioBorder)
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
                        Icon(Icons.Default.Animation, contentDescription = null, tint = KeyframeViolet, modifier = Modifier.size(20.dp))
                        Text(
                            text = "Clip Animations",
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.LightGray)
                    }
                }

                Text(
                    text = "Target: ${clip.title}",
                    color = Color.Gray,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(12.dp))

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    options.forEach { anim ->
                        Surface(
                            color = StudioSurfaceVariant,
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
                                    Text(anim.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    Text(anim.description, color = Color.LightGray, fontSize = 11.sp)
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))
                    Surface(
                        color = StudioCardBg,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, if (clip.motionBlur.enabled) MotionCyan else StudioBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Motion Blur", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                    Text("Velocity shutter streak on animated motion", color = Color.Gray, fontSize = 10.sp)
                                }
                                Switch(
                                    checked = clip.motionBlur.enabled,
                                    onCheckedChange = { enabled ->
                                        onUpdateMotionBlur(clip.motionBlur.copy(enabled = enabled))
                                    },
                                    colors = SwitchDefaults.colors(checkedThumbColor = MotionCyan),
                                    modifier = Modifier.testTag("animation_motion_blur_switch")
                                )
                            }
                            if (clip.motionBlur.enabled) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text("Intensity", color = Color.LightGray, fontSize = 10.sp)
                                    Slider(
                                        value = clip.motionBlur.intensity.coerceIn(0f, 1f),
                                        onValueChange = { onUpdateMotionBlur(clip.motionBlur.copy(intensity = it)) },
                                        valueRange = 0f..1f,
                                        colors = SliderDefaults.colors(
                                            thumbColor = MotionCyan,
                                            activeTrackColor = MotionCyan,
                                            inactiveTrackColor = StudioBorder
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(28.dp)
                                            .testTag("animation_motion_blur_slider")
                                    )
                                    Text(
                                        text = "${(clip.motionBlur.intensity * 100).roundToInt()}%",
                                        color = MotionCyan,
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

@Composable
fun BeatMarkersDialog(
    clip: ClipItem,
    onAddBeatAtPlayhead: () -> Unit,
    onAutoBeatBpm: (Int) -> Unit,
    onClearBeats: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .testTag("clip_beats_dialog"),
            color = StudioDarkBg,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, StudioBorder)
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
                        Icon(Icons.Default.Flag, contentDescription = null, tint = PlayheadAmber, modifier = Modifier.size(20.dp))
                        Text(
                            text = "Beat Markers",
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.LightGray)
                    }
                }

                Text(
                    text = "Add rhythmic beat markers & micro-pulse keyframes on '${clip.title}'.",
                    color = Color.Gray,
                    fontSize = 11.sp
                )

                Spacer(modifier = Modifier.height(12.dp))

                Button(
                    onClick = {
                        onAddBeatAtPlayhead()
                        onDismiss()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .testTag("add_beat_playhead_button"),
                    colors = ButtonDefaults.buttonColors(containerColor = PlayheadAmber, contentColor = Color.Black),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Default.Flag, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Mark Beat at Playhead", fontWeight = FontWeight.Bold)
                }

                Spacer(modifier = Modifier.height(10.dp))
                Text("AUTO-GENERATE RHYTHM MARKERS", color = MotionCyan, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(95, 120, 140).forEach { bpm ->
                        Surface(
                            color = StudioCardBg,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, MotionCyan.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    onAutoBeatBpm(bpm)
                                    onDismiss()
                                }
                                .testTag("auto_beat_${bpm}_button")
                        ) {
                            Column(
                                modifier = Modifier.padding(vertical = 10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text("$bpm BPM", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                Text("Pulse Grid", color = MotionCyan, fontSize = 10.sp)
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
                    border = BorderStroke(1.dp, CutRose.copy(alpha = 0.6f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp)
                        .testTag("clear_beats_button")
                ) {
                    Text("Clear Beat Markers", color = CutRose, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
