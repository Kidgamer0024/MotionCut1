package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Diamond
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.KeyframeEvaluator
import com.example.model.AnimatableProperty
import com.example.model.ClipItem
import com.example.model.CurveBreakpoint
import com.example.model.EasingType
import com.example.ui.theme.studioPalette
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot

data class CurvePreset(
    val name: String,
    val p1x: Float,
    val p1y: Float,
    val p2x: Float,
    val p2y: Float
)

val CURVE_PRESETS = listOf(
    CurvePreset("Linear", 0.0f, 0.0f, 1.0f, 1.0f),
    CurvePreset("Ease In", 0.42f, 0.0f, 1.0f, 1.0f),
    CurvePreset("Ease Out", 0.0f, 0.0f, 0.58f, 1.0f),
    CurvePreset("Ease In-Out", 0.42f, 0.0f, 0.58f, 1.0f),
    CurvePreset("Punchy Whip", 0.15f, 0.85f, 0.35f, 1.15f),
    CurvePreset("Overshoot", 0.34f, 1.56f, 0.64f, 1.0f)
)

private fun easingToBezier(easing: EasingType?): EasingType.CubicBezier {
    return when (easing) {
        is EasingType.CubicBezier -> easing
        is EasingType.Linear -> EasingType.CubicBezier(0.0f, 0.0f, 1.0f, 1.0f)
        is EasingType.EaseIn -> EasingType.CubicBezier(0.42f, 0.0f, 1.0f, 1.0f)
        is EasingType.EaseOut -> EasingType.CubicBezier(0.0f, 0.0f, 0.58f, 1.0f)
        is EasingType.EaseInOut -> EasingType.CubicBezier(0.42f, 0.0f, 0.58f, 1.0f)
        is EasingType.Bounce -> EasingType.CubicBezier(0.25f, 0.9f, 0.35f, 1.25f)
        is EasingType.Elastic -> EasingType.CubicBezier(0.2f, 1.35f, 0.45f, 1.0f)
        is EasingType.MultiPoint -> EasingType.CubicBezier(0.42f, 0.0f, 0.58f, 1.0f)
        null -> EasingType.CubicBezier(0.42f, 0.0f, 0.58f, 1.0f)
    }
}

private fun defaultBreakpoints(): List<CurveBreakpoint> = listOf(
    CurveBreakpoint(0.30f, 0.18f),
    CurveBreakpoint(0.70f, 0.86f)
)

@Composable
fun KeyframeGraphEditor(
    clip: ClipItem,
    currentTimeMs: Long,
    selectedProperty: AnimatableProperty,
    onSelectProperty: (AnimatableProperty) -> Unit,
    onToggleKeyframe: () -> Unit = {},
    onDeleteKeyframe: (AnimatableProperty, String) -> Unit = { _, _ -> },
    onClearTrack: (AnimatableProperty) -> Unit = {},
    onJumpToKeyframe: (Boolean) -> Unit = {},
    onSeekInClip: (Long) -> Unit = {},
    onUpdateEasing: (AnimatableProperty, String, EasingType) -> Unit,
    onUpdateValue: (AnimatableProperty, Float) -> Unit,
    onToggleMoveKeyframe: () -> Unit = onToggleKeyframe,
    onDeleteMoveKeyframeAtTime: (Long) -> Unit = {},
    onClearMoveKeyframes: () -> Unit = { onClearTrack(AnimatableProperty.POSITION_X) },
    onUpdateMoveEasing: (Long, EasingType) -> Unit = { _, _ -> },
    onUpdateMoveValues: (Float, Float) -> Unit = { x, _ -> onUpdateValue(AnimatableProperty.POSITION_X, x) },
    onTogglePivotKeyframe: () -> Unit = onToggleKeyframe,
    onDeletePivotKeyframeAtTime: (Long) -> Unit = {},
    onClearPivotKeyframes: () -> Unit = { onClearTrack(AnimatableProperty.PIVOT_X) },
    onUpdatePivotEasing: (Long, EasingType) -> Unit = { _, _ -> },
    onUpdatePivotValues: (Float, Float) -> Unit = { x, _ -> onUpdateValue(AnimatableProperty.PIVOT_X, x) },
    modifier: Modifier = Modifier
) {
    val palette = studioPalette()
    val isMoveMode = selectedProperty == AnimatableProperty.POSITION_X || selectedProperty == AnimatableProperty.POSITION_Y
    val isPivotMode = selectedProperty == AnimatableProperty.PIVOT_X || selectedProperty == AnimatableProperty.PIVOT_Y
    val effectiveProperty = when (selectedProperty) {
        AnimatableProperty.POSITION_Y -> AnimatableProperty.POSITION_X
        AnimatableProperty.PIVOT_Y -> AnimatableProperty.PIVOT_X
        else -> selectedProperty
    }
    val propertyDisplayTitle = when {
        isMoveMode -> "Move"
        isPivotMode -> "Pivot"
        else -> effectiveProperty.displayName
    }

    val clipDuration = clip.durationMs.coerceAtLeast(1L)
    val relTime = (currentTimeMs - clip.startTimeMs).coerceIn(0L, clipDuration)
    val track = clip.keyframeTracks[effectiveProperty]
    val keyframes = track?.keyframes?.sortedBy { it.timeMs }.orEmpty()

    val nearbyKeyframe = keyframes.minByOrNull { abs(it.timeMs - relTime) }
        ?.takeIf { abs(it.timeMs - relTime) <= 160L }
    val hasKeyframeAtPlayhead = nearbyKeyframe != null

    var selectedKeyframeId by remember(clip.id, selectedProperty) { mutableStateOf<String?>(null) }
    val activeIndex = keyframes.indexOfLast { it.timeMs <= relTime + 40L }.coerceAtLeast(0)
    val activeKeyframe = keyframes.find { it.id == selectedKeyframeId }
        ?: nearbyKeyframe
        ?: keyframes.getOrNull(activeIndex)
    val segmentKeyframe = if (keyframes.size >= 2) {
        val idx = activeKeyframe?.let { keyframes.indexOfFirst { k -> k.id == it.id } } ?: activeIndex
        if (idx >= keyframes.lastIndex) keyframes[keyframes.lastIndex - 1]
        else keyframes[idx.coerceAtLeast(0)]
    } else {
        activeKeyframe
    }

    val isMultiPointEasing = segmentKeyframe?.easing is EasingType.MultiPoint
    var useBreakpointMode by remember(segmentKeyframe?.id, isMultiPointEasing) {
        mutableStateOf(isMultiPointEasing)
    }

    val currentBezier = easingToBezier(segmentKeyframe?.easing)
    var p1x by remember(segmentKeyframe?.id, currentBezier) { mutableStateOf(currentBezier.p1x) }
    var p1y by remember(segmentKeyframe?.id, currentBezier) { mutableStateOf(currentBezier.p1y) }
    var p2x by remember(segmentKeyframe?.id, currentBezier) { mutableStateOf(currentBezier.p2x) }
    var p2y by remember(segmentKeyframe?.id, currentBezier) { mutableStateOf(currentBezier.p2y) }
    var draggingHandle by remember { mutableIntStateOf(0) } // 1 = P1, 2 = P2

    val initialPoints = (segmentKeyframe?.easing as? EasingType.MultiPoint)?.points?.ifEmpty { defaultBreakpoints() }
        ?: defaultBreakpoints()
    var breakpoints by remember(segmentKeyframe?.id, initialPoints) { mutableStateOf(initialPoints) }
    var selectedBpIndex by remember(segmentKeyframe?.id) { mutableIntStateOf(0) }
    var draggingBpIndex by remember { mutableIntStateOf(-1) }

    val currentValue = KeyframeEvaluator.evaluateProperty(clip, effectiveProperty, currentTimeMs)
    val currentPosY = if (isMoveMode) KeyframeEvaluator.evaluateProperty(clip, AnimatableProperty.POSITION_Y, currentTimeMs)
                      else if (isPivotMode) KeyframeEvaluator.evaluateProperty(clip, AnimatableProperty.PIVOT_Y, currentTimeMs)
                      else 0f

    val formattedValue = when {
        isMoveMode || isPivotMode -> "(${currentValue.toInt()}px, ${currentPosY.toInt()}px)"
        effectiveProperty == AnimatableProperty.OPACITY -> "${(currentValue * 100f).toInt()}%"
        effectiveProperty == AnimatableProperty.SCALE ||
            effectiveProperty == AnimatableProperty.DEPTH_Z_3D ||
            effectiveProperty == AnimatableProperty.EXTRUSION_3D ->
            String.format(Locale.US, "%.2f%s", currentValue, effectiveProperty.unit)
        else -> String.format(Locale.US, "%.1f%s", currentValue, effectiveProperty.unit)
    }

    var showVelocityCurve by remember { mutableStateOf(false) }

    val applyEasing: (Long, String, EasingType) -> Unit = { timeMs, kfId, easing ->
        when {
            isMoveMode -> onUpdateMoveEasing(timeMs, easing)
            isPivotMode -> onUpdatePivotEasing(timeMs, easing)
            else -> onUpdateEasing(effectiveProperty, kfId, easing)
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .background(palette.darkBg)
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .testTag("keyframe_graph_editor")
    ) {
        // 1. Property Selector Chips (Pos X + Pos Y unified under "Move")
        val props = remember(clip.type) {
            if (clip.type == com.example.model.ClipType.MODEL_3D) {
                AnimatableProperty.entries.filter { it != AnimatableProperty.POSITION_Y && it != AnimatableProperty.PIVOT_Y }
            } else {
                listOf(
                    AnimatableProperty.POSITION_X,
                    AnimatableProperty.POSITION_Z,
                    AnimatableProperty.PIVOT_X,
                    AnimatableProperty.SCALE,
                    AnimatableProperty.SCALE_Y,
                    AnimatableProperty.ROTATION,
                    AnimatableProperty.SKEW_X,
                    AnimatableProperty.SKEW_Y,
                    AnimatableProperty.OPACITY
                )
            }
        }
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(props) { prop ->
                val isSelected = when (prop) {
                    AnimatableProperty.POSITION_X -> isMoveMode
                    AnimatableProperty.PIVOT_X -> isPivotMode
                    else -> prop == effectiveProperty
                }
                val hasKeyframes = when (prop) {
                    AnimatableProperty.POSITION_X -> {
                        clip.keyframeTracks[AnimatableProperty.POSITION_X]?.keyframes?.isNotEmpty() == true ||
                            clip.keyframeTracks[AnimatableProperty.POSITION_Y]?.keyframes?.isNotEmpty() == true
                    }
                    AnimatableProperty.PIVOT_X -> {
                        clip.keyframeTracks[AnimatableProperty.PIVOT_X]?.keyframes?.isNotEmpty() == true ||
                            clip.keyframeTracks[AnimatableProperty.PIVOT_Y]?.keyframes?.isNotEmpty() == true
                    }
                    else -> clip.keyframeTracks[prop]?.keyframes?.isNotEmpty() == true
                }
                val chipLabel = when (prop) {
                    AnimatableProperty.POSITION_X -> "Move"
                    AnimatableProperty.PIVOT_X -> "Pivot"
                    else -> prop.displayName
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isSelected) palette.accentContainer else palette.surfaceVariant)
                        .border(
                            1.dp,
                            if (isSelected) palette.accentPrimary else if (hasKeyframes) palette.accentSecondary.copy(alpha = 0.55f) else palette.border,
                            RoundedCornerShape(8.dp)
                        )
                        .clickable { onSelectProperty(prop) }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                        .testTag(
                            when (prop) {
                                AnimatableProperty.POSITION_X -> "kf_prop_move"
                                AnimatableProperty.PIVOT_X -> "kf_prop_pivot"
                                else -> "kf_prop_${prop.name.lowercase()}"
                            }
                        )
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (hasKeyframes) {
                            Icon(
                                imageVector = Icons.Default.Diamond,
                                contentDescription = null,
                                tint = palette.accentSecondary,
                                modifier = Modifier.size(12.dp)
                            )
                        }
                        Text(
                            text = chipLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSelected) palette.onAccentContainer else palette.textSecondary,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // 2. Value Readout + Keyframe Navigation + Toggle/Delete KF + Clear Track + Reset Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "$propertyDisplayTitle: $formattedValue",
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.accentPrimary,
                    fontWeight = FontWeight.Bold
                )
                Surface(
                    color = if (keyframes.isNotEmpty()) palette.accentContainer else palette.surfaceVariant,
                    shape = RoundedCornerShape(4.dp)
                ) {
                    Text(
                        text = if (keyframes.isNotEmpty()) "KF ${activeIndex + 1}/${keyframes.size}" else "No KFs",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (keyframes.isNotEmpty()) palette.onAccentContainer else palette.textMuted,
                        fontSize = 10.sp,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                IconButton(
                    onClick = { onJumpToKeyframe(false) },
                    enabled = keyframes.isNotEmpty(),
                    modifier = Modifier
                        .size(32.dp)
                        .testTag("prev_keyframe_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.ChevronLeft,
                        contentDescription = "Previous Keyframe",
                        tint = if (keyframes.isNotEmpty()) palette.textPrimary else palette.textMuted.copy(alpha = 0.45f),
                        modifier = Modifier.size(18.dp)
                    )
                }

                Surface(
                    color = if (hasKeyframeAtPlayhead) palette.accentPrimary else palette.surfaceVariant,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, if (hasKeyframeAtPlayhead) palette.accentPrimary else palette.border),
                    modifier = Modifier
                        .clickable {
                            when {
                                isMoveMode -> onToggleMoveKeyframe()
                                isPivotMode -> onTogglePivotKeyframe()
                                else -> onToggleKeyframe()
                            }
                        }
                        .testTag("graph_toggle_keyframe_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Diamond,
                            contentDescription = if (hasKeyframeAtPlayhead) "Remove Keyframe at Playhead" else "Add Keyframe",
                            tint = if (hasKeyframeAtPlayhead) palette.onAccentPrimary else palette.accentPrimary,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = if (hasKeyframeAtPlayhead) "- KF" else "+ KF",
                            color = if (hasKeyframeAtPlayhead) palette.onAccentPrimary else palette.textPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp
                        )
                    }
                }

                IconButton(
                    onClick = { onJumpToKeyframe(true) },
                    enabled = keyframes.isNotEmpty(),
                    modifier = Modifier
                        .size(32.dp)
                        .testTag("next_keyframe_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.ChevronRight,
                        contentDescription = "Next Keyframe",
                        tint = if (keyframes.isNotEmpty()) palette.textPrimary else palette.textMuted.copy(alpha = 0.45f),
                        modifier = Modifier.size(18.dp)
                    )
                }

                // Delete selected or active keyframe explicitly
                val removableKf = nearbyKeyframe ?: activeKeyframe
                IconButton(
                    onClick = {
                        if (removableKf != null) {
                            when {
                                isMoveMode -> onDeleteMoveKeyframeAtTime(clip.startTimeMs + removableKf.timeMs)
                                isPivotMode -> onDeletePivotKeyframeAtTime(clip.startTimeMs + removableKf.timeMs)
                                else -> onDeleteKeyframe(effectiveProperty, removableKf.id)
                            }
                            selectedKeyframeId = null
                        }
                    },
                    enabled = removableKf != null,
                    modifier = Modifier
                        .size(32.dp)
                        .testTag("delete_keyframe_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = "Delete Selected Keyframe",
                        tint = if (removableKf != null) palette.danger else palette.textMuted.copy(alpha = 0.45f),
                        modifier = Modifier.size(16.dp)
                    )
                }

                IconButton(
                    onClick = {
                        when {
                            isMoveMode -> onClearMoveKeyframes()
                            isPivotMode -> onClearPivotKeyframes()
                            else -> onClearTrack(effectiveProperty)
                        }
                        selectedKeyframeId = null
                    },
                    enabled = keyframes.isNotEmpty(),
                    modifier = Modifier
                        .size(32.dp)
                        .testTag("clear_track_keyframe_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteSweep,
                        contentDescription = "Clear All Keyframes on Property",
                        tint = if (keyframes.isNotEmpty()) palette.danger.copy(alpha = 0.85f) else palette.textMuted.copy(alpha = 0.45f),
                        modifier = Modifier.size(16.dp)
                    )
                }

                IconButton(
                    onClick = {
                        when {
                            isMoveMode -> onUpdateMoveValues(0f, 0f)
                            isPivotMode -> onUpdatePivotValues(0f, 0f)
                            else -> onUpdateValue(effectiveProperty, effectiveProperty.defaultValue)
                        }
                    },
                    modifier = Modifier
                        .size(32.dp)
                        .testTag("reset_property_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Reset Property Value",
                        tint = palette.textSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        // 3. Mini Keyframe Scrubber Strip inside Clip Duration (tap diamond to select & seek)
        Surface(
            color = palette.panelBg,
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, palette.border),
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .testTag("keyframe_mini_scrubber")
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(clip.id, clip.startTimeMs, clipDuration, keyframes) {
                        detectTapGestures { offset ->
                            val ratio = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                            val tappedRelMs = (ratio * clipDuration).toLong()
                            val hitKf = keyframes.minByOrNull { abs(it.timeMs - tappedRelMs) }
                                ?.takeIf { abs(it.timeMs - tappedRelMs) <= (clipDuration * 0.045f).toLong().coerceAtLeast(160L) }
                            if (hitKf != null) {
                                selectedKeyframeId = hitKf.id
                                onSeekInClip(clip.startTimeMs + hitKf.timeMs)
                            } else {
                                onSeekInClip(clip.startTimeMs + tappedRelMs)
                            }
                        }
                    }
                    .pointerInput(clip.id, clip.startTimeMs, clipDuration) {
                        detectDragGestures { change, _ ->
                            change.consume()
                            val ratio = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                            val targetMs = clip.startTimeMs + (ratio * clipDuration).toLong()
                            onSeekInClip(targetMs)
                        }
                    }
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp)
                ) {
                    val w = size.width
                    val h = size.height
                    val cy = h / 2f

                    drawLine(
                        color = palette.border,
                        start = Offset(0f, cy),
                        end = Offset(w, cy),
                        strokeWidth = 3.dp.toPx()
                    )

                    keyframes.forEach { kf ->
                        val ratio = (kf.timeMs.toFloat() / clipDuration.toFloat()).coerceIn(0f, 1f)
                        val kx = ratio * w
                        val isNearPlayhead = abs(kf.timeMs - relTime) <= 160L
                        val isSelectedKf = kf.id == activeKeyframe?.id
                        val d = if (isSelectedKf) 7.5.dp.toPx() else 6.dp.toPx()
                        val diamond = Path().apply {
                            moveTo(kx, cy - d)
                            lineTo(kx + d, cy)
                            lineTo(kx, cy + d)
                            lineTo(kx - d, cy)
                            close()
                        }
                        drawPath(
                            path = diamond,
                            color = when {
                                isNearPlayhead -> palette.accentTertiary
                                isSelectedKf -> palette.accentPrimary
                                else -> palette.accentSecondary
                            }
                        )
                        drawPath(
                            path = diamond,
                            color = palette.textPrimary,
                            style = Stroke(width = 1.dp.toPx())
                        )
                    }

                    val playRatio = (relTime.toFloat() / clipDuration.toFloat()).coerceIn(0f, 1f)
                    val px = playRatio * w
                    drawLine(
                        color = palette.accentTertiary,
                        start = Offset(px, 2.dp.toPx()),
                        end = Offset(px, h - 2.dp.toPx()),
                        strokeWidth = 2.dp.toPx()
                    )
                }

                Text(
                    text = String.format(Locale.US, "%.2fs", relTime / 1000f),
                    color = palette.accentTertiary,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 6.dp)
                )
            }
        }

        // 4. Live Value Adjustment Slider(s)
        if (isMoveMode) {
            Row(
                modifier = Modifier.fillMaxWidth().height(30.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("X", color = palette.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Slider(
                    value = currentValue.coerceIn(AnimatableProperty.POSITION_X.minVal, AnimatableProperty.POSITION_X.maxVal),
                    onValueChange = { newX -> onUpdateMoveValues(newX, currentPosY) },
                    valueRange = AnimatableProperty.POSITION_X.minVal..AnimatableProperty.POSITION_X.maxVal,
                    colors = SliderDefaults.colors(
                        thumbColor = palette.accentPrimary,
                        activeTrackColor = palette.accentPrimary,
                        inactiveTrackColor = palette.border
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("keyframe_value_slider")
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().height(30.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Y", color = palette.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Slider(
                    value = currentPosY.coerceIn(AnimatableProperty.POSITION_Y.minVal, AnimatableProperty.POSITION_Y.maxVal),
                    onValueChange = { newY -> onUpdateMoveValues(currentValue, newY) },
                    valueRange = AnimatableProperty.POSITION_Y.minVal..AnimatableProperty.POSITION_Y.maxVal,
                    colors = SliderDefaults.colors(
                        thumbColor = palette.accentSecondary,
                        activeTrackColor = palette.accentSecondary,
                        inactiveTrackColor = palette.border
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("keyframe_move_y_slider")
                )
            }
        } else if (isPivotMode) {
            Row(
                modifier = Modifier.fillMaxWidth().height(30.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Pivot X", color = palette.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Slider(
                    value = currentValue.coerceIn(AnimatableProperty.PIVOT_X.minVal, AnimatableProperty.PIVOT_X.maxVal),
                    onValueChange = { newX -> onUpdatePivotValues(newX, currentPosY) },
                    valueRange = AnimatableProperty.PIVOT_X.minVal..AnimatableProperty.PIVOT_X.maxVal,
                    colors = SliderDefaults.colors(
                        thumbColor = palette.accentPrimary,
                        activeTrackColor = palette.accentPrimary,
                        inactiveTrackColor = palette.border
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("keyframe_pivot_x_slider")
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().height(30.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Pivot Y", color = palette.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Slider(
                    value = currentPosY.coerceIn(AnimatableProperty.PIVOT_Y.minVal, AnimatableProperty.PIVOT_Y.maxVal),
                    onValueChange = { newY -> onUpdatePivotValues(currentValue, newY) },
                    valueRange = AnimatableProperty.PIVOT_Y.minVal..AnimatableProperty.PIVOT_Y.maxVal,
                    colors = SliderDefaults.colors(
                        thumbColor = palette.accentSecondary,
                        activeTrackColor = palette.accentSecondary,
                        inactiveTrackColor = palette.border
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("keyframe_pivot_y_slider")
                )
            }
        } else {
            Slider(
                value = currentValue.coerceIn(effectiveProperty.minVal, effectiveProperty.maxVal),
                onValueChange = { newVal -> onUpdateValue(effectiveProperty, newVal) },
                valueRange = effectiveProperty.minVal..effectiveProperty.maxVal,
                colors = SliderDefaults.colors(
                    thumbColor = palette.accentPrimary,
                    activeTrackColor = palette.accentPrimary,
                    inactiveTrackColor = palette.border
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(34.dp)
                    .testTag("keyframe_value_slider")
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        // 4b. Curve Mode Toggle (Cubic Bezier vs Multi-Point Breakpoints)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Surface(
                    color = if (!useBreakpointMode) palette.accentContainer else palette.surfaceVariant,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, if (!useBreakpointMode) palette.accentPrimary else palette.border),
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            useBreakpointMode = false
                            if (segmentKeyframe != null) {
                                val nextEasing = EasingType.CubicBezier(p1x, p1y, p2x, p2y)
                                applyEasing(segmentKeyframe.timeMs, segmentKeyframe.id, nextEasing)
                            }
                        }
                        .testTag("easing_mode_bezier")
                ) {
                    Text(
                        text = "Cubic Bezier",
                        color = if (!useBreakpointMode) palette.onAccentContainer else palette.textSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }

                Surface(
                    color = if (useBreakpointMode) palette.accentContainer else palette.surfaceVariant,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, if (useBreakpointMode) palette.accentSecondary else palette.border),
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            useBreakpointMode = true
                            if (segmentKeyframe != null) {
                                val nextPts = breakpoints.ifEmpty { defaultBreakpoints() }
                                breakpoints = nextPts
                                val nextEasing = EasingType.MultiPoint(nextPts)
                                applyEasing(segmentKeyframe.timeMs, segmentKeyframe.id, nextEasing)
                            }
                        }
                        .testTag("easing_mode_breakpoints")
                ) {
                    Text(
                        text = "Breakpoints (${breakpoints.size})",
                        color = if (useBreakpointMode) palette.onAccentContainer else palette.textSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }

                Surface(
                    color = if (showVelocityCurve) palette.accentTertiary.copy(alpha = 0.22f) else palette.surfaceVariant,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, if (showVelocityCurve) palette.accentTertiary else palette.border),
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { showVelocityCurve = !showVelocityCurve }
                        .testTag("easing_mode_velocity")
                ) {
                    Text(
                        text = "Velocity",
                        color = if (showVelocityCurve) palette.accentTertiary else palette.textSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }

            if (useBreakpointMode) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Surface(
                        color = palette.accentContainer,
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, palette.accentPrimary.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable {
                                if (breakpoints.size < 8) {
                                    val newX = ((breakpoints.lastOrNull()?.x ?: 0.25f) + 0.15f).coerceIn(0.08f, 0.92f)
                                    val updated = (breakpoints + CurveBreakpoint(newX, newX)).sortedBy { it.x }
                                    breakpoints = updated
                                    selectedBpIndex = updated.indexOfFirst { abs(it.x - newX) < 0.001f }.coerceAtLeast(0)
                                    if (segmentKeyframe != null) {
                                        val nextEasing = EasingType.MultiPoint(updated)
                                        applyEasing(segmentKeyframe.timeMs, segmentKeyframe.id, nextEasing)
                                    }
                                }
                            }
                            .testTag("add_curve_breakpoint_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Add, contentDescription = "Add Breakpoint", tint = palette.onAccentContainer, modifier = Modifier.size(12.dp))
                            Text("Point", color = palette.onAccentContainer, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    Surface(
                        color = palette.danger.copy(alpha = 0.18f),
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, palette.danger.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable {
                                if (breakpoints.isNotEmpty()) {
                                    val idx = selectedBpIndex.coerceIn(0, breakpoints.lastIndex)
                                    val updated = breakpoints.filterIndexed { i, _ -> i != idx }
                                    breakpoints = updated
                                    selectedBpIndex = (idx - 1).coerceAtLeast(0)
                                    if (segmentKeyframe != null) {
                                        val nextEasing = EasingType.MultiPoint(updated)
                                        applyEasing(segmentKeyframe.timeMs, segmentKeyframe.id, nextEasing)
                                    }
                                }
                            }
                            .testTag("remove_curve_breakpoint_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Remove, contentDescription = "Remove Breakpoint", tint = palette.danger, modifier = Modifier.size(12.dp))
                            Text("Del", color = palette.danger, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // 5. Interactive Easing Graph Canvas (Cubic Bezier OR MultiPoint Breakpoints)
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(126.dp)
                .clip(RoundedCornerShape(8.dp))
                .border(1.dp, palette.border, RoundedCornerShape(8.dp)),
            color = palette.panelBg
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp)
                        .pointerInput(segmentKeyframe?.id, useBreakpointMode) {
                            if (useBreakpointMode) {
                                detectTapGestures { tapOffset ->
                                    val w = size.width.toFloat().coerceAtLeast(1f)
                                    val h = size.height.toFloat().coerceAtLeast(1f)
                                    val tx = (tapOffset.x / w).coerceIn(0.05f, 0.95f)
                                    val ty = (1f - tapOffset.y / h).coerceIn(-0.25f, 1.35f)
                                    val nearest = breakpoints.indices.minByOrNull { i ->
                                        hypot(tx - breakpoints[i].x, ty - breakpoints[i].y)
                                    }
                                    val dist = nearest?.let { hypot(tx - breakpoints[it].x, ty - breakpoints[it].y) } ?: 99f
                                    if (nearest != null && dist < 0.08f) {
                                        selectedBpIndex = nearest
                                    } else if (breakpoints.size < 8) {
                                        val updated = (breakpoints + CurveBreakpoint(tx, ty)).sortedBy { it.x }
                                        breakpoints = updated
                                        selectedBpIndex = updated.indexOfFirst { abs(it.x - tx) < 0.001f }.coerceAtLeast(0)
                                        if (segmentKeyframe != null) {
                                            val nextEasing = EasingType.MultiPoint(updated)
                                            applyEasing(segmentKeyframe.timeMs, segmentKeyframe.id, nextEasing)
                                        }
                                    }
                                }
                            }
                        }
                        .pointerInput(segmentKeyframe?.id, useBreakpointMode) {
                            detectDragGestures(
                                onDragStart = { startOffset ->
                                    val w = size.width.toFloat().coerceAtLeast(1f)
                                    val h = size.height.toFloat().coerceAtLeast(1f)
                                    val touchX = startOffset.x / w
                                    val touchY = 1f - (startOffset.y / h)
                                    if (useBreakpointMode) {
                                        draggingBpIndex = breakpoints.indices.minByOrNull { i ->
                                            hypot(touchX - breakpoints[i].x, touchY - breakpoints[i].y)
                                        } ?: -1
                                        if (draggingBpIndex >= 0) selectedBpIndex = draggingBpIndex
                                    } else {
                                        val dist1 = hypot(touchX - p1x, touchY - p1y)
                                        val dist2 = hypot(touchX - p2x, touchY - p2y)
                                        draggingHandle = if (dist1 <= dist2) 1 else 2
                                    }
                                },
                                onDragEnd = {
                                    draggingHandle = 0
                                    draggingBpIndex = -1
                                },
                                onDragCancel = {
                                    draggingHandle = 0
                                    draggingBpIndex = -1
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    val w = size.width.toFloat().coerceAtLeast(1f)
                                    val h = size.height.toFloat().coerceAtLeast(1f)
                                    if (useBreakpointMode && draggingBpIndex in breakpoints.indices) {
                                        val touchX = (change.position.x / w).coerceIn(0.04f, 0.96f)
                                        val touchY = (1f - (change.position.y / h)).coerceIn(-0.25f, 1.35f)
                                        val mutable = breakpoints.toMutableList()
                                        mutable[draggingBpIndex] = CurveBreakpoint(touchX, touchY)
                                        val target = mutable[draggingBpIndex]
                                        val sorted = mutable.sortedBy { it.x }
                                        breakpoints = sorted
                                        draggingBpIndex = sorted.indexOf(target).coerceAtLeast(0)
                                        selectedBpIndex = draggingBpIndex
                                        if (segmentKeyframe != null) {
                                            val nextEasing = EasingType.MultiPoint(sorted)
                                            applyEasing(segmentKeyframe.timeMs, segmentKeyframe.id, nextEasing)
                                        }
                                    } else if (!useBreakpointMode) {
                                        val touchX = (change.position.x / w).coerceIn(0f, 1f)
                                        val touchY = (1f - (change.position.y / h)).coerceIn(-0.5f, 1.8f)
                                        if (draggingHandle == 1) {
                                            p1x = touchX
                                            p1y = touchY
                                        } else {
                                            p2x = touchX
                                            p2y = touchY
                                        }
                                        if (segmentKeyframe != null) {
                                            val nextEasing = EasingType.CubicBezier(p1x, p1y, p2x, p2y)
                                            applyEasing(segmentKeyframe.timeMs, segmentKeyframe.id, nextEasing)
                                        }
                                    }
                                }
                            )
                        }
                ) {
                    val w = size.width
                    val h = size.height

                    // Background Grid Lines
                    val gridLine = palette.textMuted.copy(alpha = 0.22f)
                    drawLine(gridLine, Offset(0f, 0f), Offset(w, 0f), strokeWidth = 1f)
                    drawLine(gridLine, Offset(0f, h / 2f), Offset(w, h / 2f), strokeWidth = 1f)
                    drawLine(gridLine, Offset(0f, h), Offset(w, h), strokeWidth = 1f)
                    drawLine(gridLine, Offset(w / 2f, 0f), Offset(w / 2f, h), strokeWidth = 1f)
                    drawLine(palette.textMuted.copy(alpha = 0.14f), Offset(0f, h), Offset(w, 0f), strokeWidth = 1f)

                    val p0 = Offset(0f, h)
                    val p3 = Offset(w, 0f)

                    if (showVelocityCurve) {
                        val activeEasing: EasingType = if (useBreakpointMode) {
                            EasingType.MultiPoint(breakpoints)
                        } else {
                            EasingType.CubicBezier(p1x, p1y, p2x, p2y)
                        }
                        val profile = KeyframeEvaluator.evaluateVelocityProfile(activeEasing, steps = 56)
                        val maxAbsVel = (profile.maxOfOrNull { abs(it) } ?: 1f).coerceAtLeast(2.0f)
                        val baselineY = h * 0.85f
                        val scaleY = h * 0.72f / maxAbsVel

                        // 1.0x constant speed reference line
                        val unitY = baselineY - 1.0f * scaleY
                        drawLine(palette.textMuted.copy(alpha = 0.35f), Offset(0f, baselineY), Offset(w, baselineY), strokeWidth = 1.5f)
                        drawLine(palette.accentPrimary.copy(alpha = 0.35f), Offset(0f, unitY), Offset(w, unitY), strokeWidth = 1f)

                        val velPath = Path()
                        val fillPath = Path()
                        profile.forEachIndexed { idx, v ->
                            val sx = (idx.toFloat() / (profile.size - 1).coerceAtLeast(1)) * w
                            val sy = (baselineY - v * scaleY).coerceIn(4f, h - 2f)
                            if (idx == 0) {
                                velPath.moveTo(sx, sy)
                                fillPath.moveTo(sx, baselineY)
                                fillPath.lineTo(sx, sy)
                            } else {
                                velPath.lineTo(sx, sy)
                                fillPath.lineTo(sx, sy)
                            }
                            if (idx == profile.lastIndex) {
                                fillPath.lineTo(sx, baselineY)
                                fillPath.close()
                            }
                        }
                        drawPath(fillPath, color = palette.accentTertiary.copy(alpha = 0.18f))
                        drawPath(velPath, color = palette.accentTertiary, style = Stroke(width = 3.dp.toPx()))

                        if (!useBreakpointMode) {
                            // Keep interactive bezier handles visible so users can reshape the velocity curve
                            val p1 = Offset(p1x * w, h - p1y * h)
                            val p2 = Offset(p2x * w, h - p2y * h)
                            drawLine(palette.accentPrimary.copy(alpha = 0.5f), p0, p1, strokeWidth = 1.5.dp.toPx())
                            drawLine(palette.accentSecondary.copy(alpha = 0.5f), p3, p2, strokeWidth = 1.5.dp.toPx())
                            drawCircle(palette.surface, 6.5.dp.toPx(), p1)
                            drawCircle(palette.accentPrimary, 6.5.dp.toPx(), p1, style = Stroke(2.dp.toPx()))
                            drawCircle(palette.surface, 6.5.dp.toPx(), p2)
                            drawCircle(palette.accentSecondary, 6.5.dp.toPx(), p2, style = Stroke(2.dp.toPx()))
                        } else {
                            breakpoints.forEachIndexed { idx, bp ->
                                val pt = Offset(bp.x * w, h - bp.y * h)
                                val active = idx == selectedBpIndex
                                drawCircle(if (active) palette.accentTertiary else palette.surface, 6.dp.toPx(), pt)
                                drawCircle(palette.accentSecondary, 6.dp.toPx(), pt, style = Stroke(2.dp.toPx()))
                            }
                        }
                    } else if (useBreakpointMode) {
                        val samples = 64
                        val path = Path()
                        for (s in 0..samples) {
                            val t = s.toFloat() / samples.toFloat()
                            val yVal = KeyframeEvaluator.evaluateMultiPoint(t, breakpoints)
                            val sx = t * w
                            val sy = h - yVal * h
                            if (s == 0) path.moveTo(sx, sy) else path.lineTo(sx, sy)
                        }
                        drawPath(path, color = palette.accentTertiary, style = Stroke(width = 3.dp.toPx()))

                        breakpoints.forEachIndexed { idx, bp ->
                            val pt = Offset(bp.x * w, h - bp.y * h)
                            val active = idx == selectedBpIndex
                            drawCircle(
                                color = if (active) palette.accentTertiary else palette.surface,
                                radius = if (active) 7.5.dp.toPx() else 6.dp.toPx(),
                                center = pt
                            )
                            drawCircle(
                                color = palette.accentSecondary,
                                radius = if (active) 7.5.dp.toPx() else 6.dp.toPx(),
                                center = pt,
                                style = Stroke(2.dp.toPx())
                            )
                        }
                    } else {
                        val p1 = Offset(p1x * w, h - p1y * h)
                        val p2 = Offset(p2x * w, h - p2y * h)

                        drawLine(palette.accentPrimary.copy(alpha = 0.65f), p0, p1, strokeWidth = 2.dp.toPx())
                        drawLine(palette.accentSecondary.copy(alpha = 0.65f), p3, p2, strokeWidth = 2.dp.toPx())

                        val curvePath = Path().apply {
                            moveTo(p0.x, p0.y)
                            cubicTo(p1.x, p1y * -h + h, p2.x, p2y * -h + h, p3.x, p3.y)
                        }
                        drawPath(curvePath, color = palette.accentPrimary, style = Stroke(width = 3.dp.toPx()))

                        drawCircle(palette.surface, 7.dp.toPx(), p1)
                        drawCircle(palette.accentPrimary, 7.dp.toPx(), p1, style = Stroke(2.dp.toPx()))

                        drawCircle(palette.surface, 7.dp.toPx(), p2)
                        drawCircle(palette.accentSecondary, 7.dp.toPx(), p2, style = Stroke(2.dp.toPx()))
                    }

                    drawCircle(palette.textSecondary, 4.dp.toPx(), p0)
                    drawCircle(palette.textSecondary, 4.dp.toPx(), p3)
                }

                val peakVelText = remember(showVelocityCurve, useBreakpointMode, p1x, p1y, p2x, p2y, breakpoints) {
                    if (!showVelocityCurve) ""
                    else {
                        val activeEasing: EasingType = if (useBreakpointMode) EasingType.MultiPoint(breakpoints) else EasingType.CubicBezier(p1x, p1y, p2x, p2y)
                        val peak = KeyframeEvaluator.evaluateVelocityProfile(activeEasing).maxOrNull() ?: 1f
                        String.format(Locale.US, "Velocity Curve • Peak %.2fx (Drag handles to sculpt speed)", peak)
                    }
                }

                Text(
                    text = when {
                        showVelocityCurve -> peakVelText
                        keyframes.size < 2 -> "Scrub & tap + KF at 2 points to animate curve"
                        useBreakpointMode -> "Tap curve to add breakpoint • Drag dots to shape speed"
                        else -> String.format(Locale.US, "P1: (%.2f, %.2f)  P2: (%.2f, %.2f)", p1x, p1y, p2x, p2y)
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (showVelocityCurve) palette.accentTertiary else if (keyframes.size < 2) palette.accentTertiary.copy(alpha = 0.9f) else palette.textMuted,
                    fontSize = 10.sp,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(6.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // 6. Curve Preset Buttons
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(CURVE_PRESETS) { preset ->
                Surface(
                    color = palette.surfaceVariant,
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, palette.border),
                    modifier = Modifier.clickable {
                        useBreakpointMode = false
                        p1x = preset.p1x
                        p1y = preset.p1y
                        p2x = preset.p2x
                        p2y = preset.p2y
                        if (segmentKeyframe != null) {
                            val nextEasing = EasingType.CubicBezier(p1x, p1y, p2x, p2y)
                            applyEasing(segmentKeyframe.timeMs, segmentKeyframe.id, nextEasing)
                        }
                    }
                ) {
                    Text(
                        text = preset.name,
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.textSecondary,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                    )
                }
            }
        }
    }
}
