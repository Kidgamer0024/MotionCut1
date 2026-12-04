package com.example.ui.components

import android.os.Debug
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.window.Dialog
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.engine.gpu.GpuTexturePool
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import com.example.model.AnimatableProperty
import com.example.model.ClipItem
import com.example.model.ClipType
import com.example.model.Project
import com.example.model.Track
import com.example.model.TrackType
import com.example.model.TransitionType
import com.example.ui.theme.studioPalette
import kotlin.math.abs
import kotlin.math.roundToLong

@Composable
fun TimelineView(
    project: Project,
    currentTimeMs: Long = 0L,
    currentTimeMsFlow: StateFlow<Long>? = null,
    selectedClipId: String?,
    activeProperty: AnimatableProperty,
    isPlaying: Boolean = false,
    onTogglePlay: () -> Unit = {},
    canUndo: Boolean = false,
    canRedo: Boolean = false,
    onUndo: () -> Unit = {},
    onRedo: () -> Unit = {},
    onSeek: (Long) -> Unit,
    onSelectClip: (String?) -> Unit,
    onSelectProperty: (AnimatableProperty) -> Unit = {},
    onSplitClip: (String, Long) -> Unit = { _, _ -> },
    onDuplicateClip: (String) -> Unit = {},
    onDeleteClip: (String) -> Unit = {},
    onToggleKeyframe: (String) -> Unit,
    onAddClipRequested: () -> Unit,
    onRecordVoiceOverRequested: () -> Unit = {},
    isMagneticSnapEnabled: Boolean = true,
    onToggleMagneticSnap: () -> Unit = {},
    ramPreviewEnabled: Boolean = false,
    ramCacheProgress: Float = 0f,
    onToggleRamPreview: () -> Unit = {},
    onMoveClip: (String, Long) -> Unit = { _, _ -> },
    onOpenTransitionEditor: (String) -> Unit = {},
    onMoveTrackUp: (String) -> Unit = {},
    onMoveTrackDown: (String) -> Unit = {},
    onMoveClipLayerUp: (String) -> Unit = {},
    onMoveClipLayerDown: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()
    val verticalScrollState = rememberScrollState()
    var showLayersDialog by remember { mutableStateOf(false) }
    var snapGuideTimeMs by remember { mutableStateOf<Long?>(null) }
    val pxPerSecond = 80f // 80dp per second zoom level
    val totalWidthDp = (project.durationMs / 1000f * pxPerSecond).coerceAtLeast(360f).dp
    val selectedClip = selectedClipId?.let { project.findClip(it) }
    val playheadTimeProvider: () -> Long = remember(currentTimeMsFlow, currentTimeMs) {
        { currentTimeMsFlow?.value ?: currentTimeMs }
    }

    // Collect all snap points (playhead + whole seconds + clip start/end edges)
    val allClipEdges = remember(project) {
        project.tracks.flatMap { t -> t.clips }.map { Triple(it.id, it.startTimeMs, it.endTimeMs) }
    }

    var showLiveRamUsage by remember { mutableStateOf(false) }
    var liveRamMb by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(showLiveRamUsage) {
        if (showLiveRamUsage) {
            while (true) {
                val runtime = Runtime.getRuntime()
                val jvmUsedMb = (runtime.totalMemory() - runtime.freeMemory()).coerceAtLeast(0L) / (1024f * 1024f)
                val nativeUsedMb = Debug.getNativeHeapAllocatedSize().coerceAtLeast(0L) / (1024f * 1024f)
                val gpuPoolMb = GpuTexturePool.estimatedMemoryKb() / 1024f
                liveRamMb = jvmUsedMb + nativeUsedMb + gpuPoolMb
                delay(500L)
            }
        }
    }

    val palette = studioPalette()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(palette.darkBg)
    ) {
        // Minimalist Timeline Action Bar (Timecode Left, Centered Play & Keyframe Right-of-Play, Live RAM Toggle Right)
        Surface(
            color = palette.surfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .border(1.dp, palette.border)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 10.dp)
            ) {
                // Left: Isolated 1Hz Timecode display (never triggers 60fps TimelineView recompositions)
                TimelineTimecodeDisplay(
                    timeMsFlow = currentTimeMsFlow,
                    fallbackTimeMs = currentTimeMs,
                    totalDurationMs = project.durationMs,
                    textColor = palette.dockForeground.copy(alpha = 0.72f),
                    modifier = Modifier.align(Alignment.CenterStart)
                )

                // Center: Minimalist Play/Pause button + Keyframe Diamond button to its right
                Row(
                    modifier = Modifier.align(Alignment.Center),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        onClick = onTogglePlay,
                        shape = CircleShape,
                        color = if (isPlaying) palette.accentPrimary else palette.dockForeground.copy(alpha = 0.12f),
                        contentColor = if (isPlaying) palette.onAccentPrimary else palette.dockForeground,
                        modifier = Modifier
                            .size(32.dp)
                            .testTag("play_pause_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = if (isPlaying) "Pause" else "Play",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    TimelineKeyframeButton(
                        selectedClipId = selectedClipId,
                        selectedClip = selectedClip,
                        activeProperty = activeProperty,
                        timeMsFlow = currentTimeMsFlow,
                        fallbackTimeMs = currentTimeMs,
                        onToggleKeyframe = onToggleKeyframe,
                        onSelectProperty = onSelectProperty
                    )
                }

                // Right: Live RAM usage toggle
                Surface(
                    color = if (showLiveRamUsage) palette.success.copy(alpha = 0.16f) else palette.darkBg.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(
                        1.dp,
                        if (showLiveRamUsage) palette.success.copy(alpha = 0.6f) else palette.border
                    ),
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .clickable { showLiveRamUsage = !showLiveRamUsage }
                        .testTag("timeline_live_ram_toggle_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Memory,
                            contentDescription = "Toggle Live RAM Usage",
                            tint = if (showLiveRamUsage) palette.success else palette.textSecondary,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = if (showLiveRamUsage) String.format(java.util.Locale.US, "%.0f MB", liveRamMb) else "RAM",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (showLiveRamUsage) palette.success else palette.textSecondary,
                            fontFamily = if (showLiveRamUsage) FontFamily.Monospace else FontFamily.Default,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 10.sp,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        // Compact Timeline Assist Bar: Magnetic Snap Toggle & RAM Preview Cache Progress
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(palette.surface)
                .padding(horizontal = 10.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    color = if (isMagneticSnapEnabled) palette.accentPrimary.copy(alpha = 0.16f) else palette.surfaceVariant,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(
                        1.dp,
                        if (isMagneticSnapEnabled) palette.accentPrimary.copy(alpha = 0.55f) else palette.border
                    ),
                    modifier = Modifier
                        .clickable { onToggleMagneticSnap() }
                        .testTag("timeline_snap_toggle_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Straighten,
                            contentDescription = "Toggle Magnetic Snap",
                            tint = if (isMagneticSnapEnabled) palette.accentPrimary else palette.textMuted,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = if (isMagneticSnapEnabled) "Snap On" else "Snap Off",
                            color = if (isMagneticSnapEnabled) palette.accentPrimary else palette.textMuted,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                Surface(
                    color = if (ramPreviewEnabled) palette.success.copy(alpha = 0.16f) else palette.surfaceVariant,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(
                        1.dp,
                        if (ramPreviewEnabled) palette.success.copy(alpha = 0.55f) else palette.border
                    ),
                    modifier = Modifier
                        .clickable { onToggleRamPreview() }
                        .testTag("timeline_ram_preview_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Memory,
                            contentDescription = "Toggle RAM Preview Cache",
                            tint = if (ramPreviewEnabled) palette.success else palette.textMuted,
                            modifier = Modifier.size(12.dp)
                        )
                        val pct = (ramCacheProgress * 100f).toInt().coerceIn(0, 100)
                        Text(
                            text = if (ramPreviewEnabled) "RAM $pct%" else "RAM Cache",
                            color = if (ramPreviewEnabled) palette.success else palette.textMuted,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                Surface(
                    color = if (showLayersDialog) palette.accentPrimary.copy(alpha = 0.16f) else palette.surfaceVariant,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(
                        1.dp,
                        if (showLayersDialog) palette.accentPrimary.copy(alpha = 0.55f) else palette.border
                    ),
                    modifier = Modifier
                        .clickable { showLayersDialog = true }
                        .testTag("timeline_layers_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Layers,
                            contentDescription = "Manage Layer Order",
                            tint = palette.accentPrimary,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = "Layers",
                            color = palette.accentPrimary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            if (ramPreviewEnabled) {
                LinearProgressIndicator(
                    progress = { ramCacheProgress.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .width(86.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .testTag("timeline_ram_cache_progress"),
                    color = palette.success,
                    trackColor = palette.border
                )
            } else {
                Text(
                    text = "Drag clip to move • Tap Tr for transition",
                    color = palette.textMuted.copy(alpha = 0.65f),
                    fontSize = 9.sp
                )
            }
        }

        // Timeline Body: Left Pinned Track Header Rail + Right Scrollable Tracks
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            Column(
                modifier = Modifier
                    .width(56.dp)
                    .fillMaxHeight()
                    .background(palette.surface)
                    .border(1.dp, palette.border)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(24.dp)
                        .background(palette.darkBg)
                        .border(0.5.dp, palette.border),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "LYR",
                        color = palette.textMuted,
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(verticalScrollState)
                ) {
                    project.tracks.forEachIndexed { trackIdx, track ->
                        val shortLabel = when (track.type) {
                            TrackType.MAIN_VIDEO -> "Main"
                            TrackType.OVERLAY -> "Ovly"
                            TrackType.TEXT_STICKER -> "Text"
                            TrackType.EFFECTS -> "FX"
                            TrackType.AUDIO -> "Aud"
                        }
                        Surface(
                            color = Color(track.type.colorHex).copy(alpha = 0.22f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .border(0.5.dp, palette.divider)
                                .then(
                                    if (trackIdx > 0) {
                                        Modifier
                                            .clickable { onMoveTrackUp(track.id) }
                                            .testTag("timeline_track_move_up_${track.id}")
                                    } else Modifier
                                )
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 4.dp, vertical = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = shortLabel,
                                    color = palette.textPrimary,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                if (trackIdx > 0) {
                                    Surface(
                                        color = palette.surfaceVariant.copy(alpha = 0.9f),
                                        shape = RoundedCornerShape(4.dp),
                                        border = BorderStroke(0.5.dp, palette.accentPrimary.copy(alpha = 0.45f))
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.KeyboardArrowUp,
                                            contentDescription = "Move ${track.name} Layer Up",
                                            tint = palette.accentPrimary,
                                            modifier = Modifier
                                                .padding(horizontal = 6.dp, vertical = 1.dp)
                                                .size(13.dp)
                                        )
                                    }
                                } else {
                                    Text(
                                        text = "TOP",
                                        color = palette.textMuted.copy(alpha = 0.65f),
                                        fontSize = 7.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                    }
                }
            }

            // Timeline Scroll Container
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .horizontalScroll(scrollState)
            ) {
                Column(
                    modifier = Modifier
                        .width(totalWidthDp)
                        .fillMaxHeight()
                ) {
                    // 1. Time Ruler Bar (plus RAM Preview green cache line along bottom edge)
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(24.dp)
                            .background(palette.darkBg)
                            .pointerInput(project.durationMs) {
                                detectTapGestures { offset ->
                                    val timeMs = (offset.x / (pxPerSecond * density) * 1000f).toLong()
                                    onSeek(timeMs.coerceIn(0L, project.durationMs))
                                }
                            }
                    ) {
                        val w = size.width
                        val h = size.height
                        val pxSec = pxPerSecond * density
                        val totalSec = (project.durationMs / 1000).toInt()

                        drawLine(palette.border, Offset(0f, h), Offset(w, h), strokeWidth = 1f)

                        if (ramPreviewEnabled && ramCacheProgress > 0.01f) {
                            val cachedW = (project.durationMs / 1000f * pxSec) * ramCacheProgress.coerceIn(0f, 1f)
                            drawLine(
                                color = palette.success,
                                start = Offset(0f, h - 2.dp.toPx()),
                                end = Offset(cachedW.coerceAtMost(w), h - 2.dp.toPx()),
                                strokeWidth = 3.dp.toPx()
                            )
                        }

                        for (sec in 0..totalSec) {
                            val x = sec * pxSec
                            drawLine(
                                color = palette.textPrimary.copy(alpha = 0.55f),
                                start = Offset(x, h - 10.dp.toPx()),
                                end = Offset(x, h),
                                strokeWidth = 1.5f
                            )
                            for (sub in 1..3) {
                                val subX = x + (sub / 4f) * pxSec
                                if (subX < w) {
                                    drawLine(
                                        color = Color(0x33FFFFFF),
                                        start = Offset(subX, h - 5.dp.toPx()),
                                        end = Offset(subX, h),
                                        strokeWidth = 1f
                                    )
                                }
                            }
                        }
                    }

                    // 2. Track Rows (vertically synced with left track header rail)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .verticalScroll(verticalScrollState)
                    ) {
                        project.tracks.forEach { track ->
                            TrackRow(
                                track = track,
                                projectDurationMs = project.durationMs,
                                currentTimeMsFlow = currentTimeMsFlow,
                                fallbackTimeMs = currentTimeMs,
                                playheadTimeProvider = playheadTimeProvider,
                                activeProperty = activeProperty,
                                pxPerSecond = pxPerSecond,
                                selectedClipId = selectedClipId,
                                isMagneticSnapEnabled = isMagneticSnapEnabled,
                                allClipEdges = allClipEdges,
                                onSnapGuideChange = { snapGuideTimeMs = it },
                                onMoveClip = onMoveClip,
                                onOpenTransitionEditor = onOpenTransitionEditor,
                                onSelectClip = onSelectClip,
                                onSeek = onSeek,
                                onSelectProperty = onSelectProperty
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                        }
                    }
                }

                // Active Magnetic Snap Guide Line (GPU graphicsLayer translation — zero layout pass)
                val activeSnap = snapGuideTimeMs
                if (activeSnap != null) {
                    Box(
                        modifier = Modifier
                            .graphicsLayer {
                                translationX = (activeSnap / 1000f * pxPerSecond).dp.toPx()
                            }
                            .width(2.dp)
                            .fillMaxHeight()
                            .background(palette.accentPrimary)
                    )
                }

                // 3. Playhead Indicator Line (Isolated layer-phase graphicsLayer translation — zero Compose recomposition)
                TimelinePlayheadOverlay(
                    timeMsFlow = currentTimeMsFlow,
                    fallbackTimeMs = currentTimeMs,
                    projectDurationMs = project.durationMs,
                    pxPerSecond = pxPerSecond,
                    accentColor = palette.accentTertiary,
                    onSeek = onSeek
                )
            }
        }
    }

    if (showLayersDialog) {
        LayersOrderDialog(
            project = project,
            selectedClipId = selectedClipId,
            onSelectClip = onSelectClip,
            onMoveClipLayerUp = onMoveClipLayerUp,
            onMoveClipLayerDown = onMoveClipLayerDown,
            onMoveTrackUp = onMoveTrackUp,
            onMoveTrackDown = onMoveTrackDown,
            onDismiss = { showLayersDialog = false }
        )
    }
}

@Composable
private fun TimelineTimecodeDisplay(
    timeMsFlow: StateFlow<Long>?,
    fallbackTimeMs: Long,
    totalDurationMs: Long,
    textColor: Color,
    modifier: Modifier = Modifier
) {
    val curWholeSecState = remember { mutableLongStateOf((fallbackTimeMs / 1000L).coerceAtLeast(0L)) }
    if (timeMsFlow != null) {
        LaunchedEffect(timeMsFlow) {
            timeMsFlow.collect { t ->
                val sec = (t / 1000L).coerceAtLeast(0L)
                if (curWholeSecState.longValue != sec) {
                    curWholeSecState.longValue = sec
                }
            }
        }
    } else {
        curWholeSecState.longValue = (fallbackTimeMs / 1000L).coerceAtLeast(0L)
    }
    val curSec = curWholeSecState.longValue
    val totSec = (totalDurationMs / 1000L).coerceAtLeast(1L)
    val timecodeText = String.format(
        java.util.Locale.US,
        "%02d:%02d / %02d:%02d",
        (curSec / 60L).toInt(),
        (curSec % 60L).toInt(),
        (totSec / 60L).toInt(),
        (totSec % 60L).toInt()
    )
    Text(
        text = timecodeText,
        style = MaterialTheme.typography.labelSmall,
        color = textColor,
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 10.sp,
        modifier = modifier.testTag("timeline_timecode_display")
    )
}

@Composable
private fun TimelineKeyframeButton(
    selectedClipId: String?,
    selectedClip: ClipItem?,
    activeProperty: AnimatableProperty,
    timeMsFlow: StateFlow<Long>?,
    fallbackTimeMs: Long,
    onToggleKeyframe: (String) -> Unit,
    onSelectProperty: (AnimatableProperty) -> Unit
) {
    val palette = studioPalette()
    var showPropMenu by remember { mutableStateOf(false) }
    val isMoveActive = activeProperty == AnimatableProperty.POSITION_X || activeProperty == AnimatableProperty.POSITION_Y
    val isPivotActive = activeProperty == AnimatableProperty.PIVOT_X || activeProperty == AnimatableProperty.PIVOT_Y
    val activePropertyLabel = when {
        isMoveActive -> "Move"
        isPivotActive -> "Pivot"
        else -> activeProperty.displayName
    }
    val hasAnyKeyframes = selectedClip != null && selectedClip.keyframeTracks.isNotEmpty()
    val sampledTimeMs = if (hasAnyKeyframes && timeMsFlow != null) {
        timeMsFlow.collectAsState().value
    } else {
        fallbackTimeMs
    }
    val hasKeyframeAtPlayhead = if (!hasAnyKeyframes) {
        false
    } else {
        when {
            isMoveActive -> {
                selectedClip?.hasKeyframeAt(AnimatableProperty.POSITION_X, sampledTimeMs) == true ||
                    selectedClip?.hasKeyframeAt(AnimatableProperty.POSITION_Y, sampledTimeMs) == true
            }
            isPivotActive -> {
                selectedClip?.hasKeyframeAt(AnimatableProperty.PIVOT_X, sampledTimeMs) == true ||
                    selectedClip?.hasKeyframeAt(AnimatableProperty.PIVOT_Y, sampledTimeMs) == true
            }
            else -> selectedClip?.hasKeyframeAt(activeProperty, sampledTimeMs) == true
        }
    }

    Box {
        Surface(
            onClick = {
                if (selectedClipId != null) {
                    onToggleKeyframe(selectedClipId)
                }
            },
            enabled = selectedClipId != null,
            shape = RoundedCornerShape(16.dp),
            color = if (hasKeyframeAtPlayhead) palette.accentSecondary
            else if (selectedClipId != null) palette.accentSecondary.copy(alpha = 0.14f)
            else Color.Transparent,
            border = if (selectedClipId != null) BorderStroke(
                1.dp,
                if (hasKeyframeAtPlayhead) palette.accentSecondary else palette.accentSecondary.copy(alpha = 0.45f)
            ) else BorderStroke(1.dp, palette.border.copy(alpha = 0.3f)),
            modifier = Modifier
                .height(32.dp)
                .testTag("keyframe_diamond_button")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_keyframe_custom),
                    contentDescription = "Add or Remove Keyframe",
                    colorFilter = ColorFilter.tint(
                        if (selectedClipId == null) palette.dockForeground.copy(alpha = 0.3f)
                        else if (hasKeyframeAtPlayhead) palette.onAccentPrimary
                        else palette.accentSecondary
                    ),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = if (hasKeyframeAtPlayhead) "$activePropertyLabel ●" else "+ $activePropertyLabel",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (selectedClipId == null) palette.dockForeground.copy(alpha = 0.3f)
                    else if (hasKeyframeAtPlayhead) palette.onAccentPrimary else palette.accentSecondary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp
                )
                Icon(
                    imageVector = Icons.Default.ArrowDropDown,
                    contentDescription = "Choose Keyframe Property",
                    tint = if (selectedClipId == null) palette.dockForeground.copy(alpha = 0.3f) else palette.accentSecondary,
                    modifier = Modifier
                        .size(16.dp)
                        .clickable(enabled = selectedClipId != null) { showPropMenu = true }
                        .testTag("timeline_keyframe_property_button")
                )
            }
        }

        DropdownMenu(
            expanded = showPropMenu,
            onDismissRequest = { showPropMenu = false }
        ) {
            AnimatableProperty.entries
                .filter { it != AnimatableProperty.POSITION_Y && it != AnimatableProperty.PIVOT_Y }
                .forEach { prop ->
                    val label = when (prop) {
                        AnimatableProperty.POSITION_X -> "Move (X/Y)"
                        AnimatableProperty.PIVOT_X -> "Pivot (X/Y)"
                        else -> prop.displayName
                    }
                    val isCur = when (prop) {
                        AnimatableProperty.POSITION_X -> isMoveActive
                        AnimatableProperty.PIVOT_X -> isPivotActive
                        else -> prop == activeProperty
                    }
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = label,
                                fontWeight = if (isCur) FontWeight.Bold else FontWeight.Normal,
                                color = if (isCur) palette.accentSecondary else Color.Unspecified
                            )
                        },
                        onClick = {
                            onSelectProperty(prop)
                            showPropMenu = false
                        }
                    )
                }
        }
    }
}

@Composable
private fun TimelinePlayheadOverlay(
    timeMsFlow: StateFlow<Long>?,
    fallbackTimeMs: Long,
    projectDurationMs: Long,
    pxPerSecond: Float,
    accentColor: Color,
    onSeek: (Long) -> Unit
) {
    val playheadState = remember { mutableLongStateOf(fallbackTimeMs) }
    if (timeMsFlow != null) {
        LaunchedEffect(timeMsFlow) {
            timeMsFlow.collect { playheadState.longValue = it }
        }
    } else {
        playheadState.longValue = fallbackTimeMs
    }

    Box(
        modifier = Modifier
            .graphicsLayer {
                translationX = (playheadState.longValue / 1000f * pxPerSecond).dp.toPx() - 7.dp.toPx()
            }
            .width(14.dp)
            .fillMaxHeight()
            .pointerInput(projectDurationMs) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    val deltaMs = (dragAmount.x / (pxPerSecond * density) * 1000f).toLong()
                    val cur = timeMsFlow?.value ?: playheadState.longValue
                    onSeek((cur + deltaMs).coerceIn(0L, projectDurationMs))
                }
            }
    ) {
        Canvas(
            modifier = Modifier
                .size(14.dp)
                .align(Alignment.TopCenter)
        ) {
            val path = Path().apply {
                moveTo(size.width / 2f, 0f)
                lineTo(size.width, size.height / 2f)
                lineTo(size.width / 2f, size.height)
                lineTo(0f, size.height / 2f)
                close()
            }
            drawPath(path, color = accentColor)
        }

        Box(
            modifier = Modifier
                .width(2.dp)
                .fillMaxHeight()
                .align(Alignment.TopCenter)
                .background(accentColor)
        )
    }
}

internal fun computeMagneticSnapTime(
    rawStartMs: Long,
    clipDurationMs: Long,
    clipId: String,
    playheadTimeMs: Long,
    projectDurationMs: Long,
    allClipEdges: List<Triple<String, Long, Long>>,
    enabled: Boolean,
    thresholdMs: Long = 180L
): Pair<Long, Long?> {
    val clamped = rawStartMs.coerceAtLeast(0L)
    if (!enabled) return clamped to null

    val targets = mutableListOf<Long>()
    targets.add(0L)
    targets.add(playheadTimeMs)
    val maxSec = (projectDurationMs / 1000L).toInt().coerceAtMost(600)
    for (s in 1..maxSec) {
        targets.add(s * 1000L)
    }
    allClipEdges.forEach { (id, s, e) ->
        if (id != clipId) {
            targets.add(s)
            targets.add(e)
        }
    }

    var bestStart = clamped
    var bestDist = thresholdMs + 1L
    var guideMs: Long? = null

    for (t in targets) {
        val dStart = abs(clamped - t)
        if (dStart < bestDist) {
            bestDist = dStart
            bestStart = t
            guideMs = t
        }
        val endCandidate = clamped + clipDurationMs
        val dEnd = abs(endCandidate - t)
        if (dEnd < bestDist && t >= clipDurationMs) {
            bestDist = dEnd
            bestStart = t - clipDurationMs
            guideMs = t
        }
    }
    return bestStart.coerceAtLeast(0L) to guideMs
}

@Composable
private fun TrackRow(
    track: Track,
    projectDurationMs: Long,
    currentTimeMsFlow: StateFlow<Long>?,
    fallbackTimeMs: Long,
    playheadTimeProvider: () -> Long,
    activeProperty: AnimatableProperty,
    pxPerSecond: Float,
    selectedClipId: String?,
    isMagneticSnapEnabled: Boolean,
    allClipEdges: List<Triple<String, Long, Long>>,
    onSnapGuideChange: (Long?) -> Unit,
    onMoveClip: (String, Long) -> Unit,
    onOpenTransitionEditor: (String) -> Unit,
    onSelectClip: (String?) -> Unit,
    onSeek: (Long) -> Unit,
    onSelectProperty: (AnimatableProperty) -> Unit
) {
    val palette = studioPalette()
    Surface(
        color = Color(track.type.colorHex).copy(alpha = 0.25f),
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .border(1.dp, palette.divider)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    onSelectClip(null)
                }
        ) {
            val context = LocalContext.current
            track.clips.forEach { clip ->
                var dragTargetStartMs by remember(clip.id, clip.startTimeMs) {
                    mutableLongStateOf(clip.startTimeMs)
                }
                var isDragging by remember(clip.id) { mutableStateOf(false) }
                val effectiveStartMs = if (isDragging) dragTargetStartMs else clip.startTimeMs
                val clipStartXDp = (effectiveStartMs / 1000f * pxPerSecond).dp
                val clipWidthDp = (clip.durationMs / 1000f * pxPerSecond).coerceAtLeast(44f).dp
                val isSelected = clip.id == selectedClipId
                val canTransition = track.type != TrackType.AUDIO &&
                    clip.type != ClipType.AUDIO &&
                    clip.type != ClipType.CAMERA &&
                    clip.type != ClipType.NULL_OBJECT

                val thumbUri = clip.proxyUri?.takeIf { it.isNotBlank() } ?: clip.mediaUri
                val microThumb by produceState<ImageBitmap?>(initialValue = null, key1 = thumbUri, key2 = clip.type) {
                    value = if (!thumbUri.isNullOrBlank() && clip.type == ClipType.VIDEO_SAMPLE) {
                        withContext(Dispatchers.IO) {
                            GpuTexturePool.decodeOrFetchTimelineThumbnail(
                                context = context,
                                uriString = thumbUri,
                                isVideoHint = true
                            )?.asImageBitmap()
                        }
                    } else null
                }

                Surface(
                    modifier = Modifier
                        .offset(x = clipStartXDp)
                        .width(clipWidthDp)
                        .height(48.dp)
                        .padding(vertical = 2.dp)
                        .graphicsLayer {
                            compositingStrategy = CompositingStrategy.Auto
                        }
                        .clip(RoundedCornerShape(6.dp))
                        .border(
                            width = if (isDragging) 2.dp else if (isSelected) 2.dp else 1.dp,
                            color = if (isDragging) palette.accentTertiary else if (isSelected) palette.accentPrimary else Color(track.type.colorHex),
                            shape = RoundedCornerShape(6.dp)
                        )
                        .pointerInput(clip.id, clip.startTimeMs, isMagneticSnapEnabled, allClipEdges) {
                            var accumMs = 0f
                            detectDragGestures(
                                onDragStart = {
                                    accumMs = 0f
                                    dragTargetStartMs = clip.startTimeMs
                                    isDragging = true
                                    onSelectClip(clip.id)
                                },
                                onDragEnd = {
                                    if (isDragging && dragTargetStartMs != clip.startTimeMs) {
                                        onMoveClip(clip.id, dragTargetStartMs)
                                    }
                                    isDragging = false
                                    onSnapGuideChange(null)
                                },
                                onDragCancel = {
                                    isDragging = false
                                    dragTargetStartMs = clip.startTimeMs
                                    onSnapGuideChange(null)
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    val pxSec = pxPerSecond * density
                                    accumMs += (dragAmount.x / pxSec) * 1000f
                                    val rawStart = (clip.startTimeMs + accumMs.roundToLong()).coerceAtLeast(0L)
                                    val (snapped, guide) = computeMagneticSnapTime(
                                        rawStartMs = rawStart,
                                        clipDurationMs = clip.durationMs,
                                        clipId = clip.id,
                                        playheadTimeMs = playheadTimeProvider(),
                                        projectDurationMs = projectDurationMs,
                                        allClipEdges = allClipEdges,
                                        enabled = isMagneticSnapEnabled
                                    )
                                    dragTargetStartMs = snapped
                                    onSnapGuideChange(guide)
                                }
                            )
                        }
                        .clickable {
                            onSelectClip(if (isSelected) null else clip.id)
                        }
                        .testTag("timeline_clip_${clip.id}"),
                    color = Color(track.type.colorHex).copy(alpha = 0.85f)
                ) {
                    Box(modifier = Modifier.fillMaxSize().padding(horizontal = 6.dp, vertical = 2.dp)) {
                        if (microThumb != null) {
                            Image(
                                bitmap = microThumb!!,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                alpha = 0.28f,
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        // Incoming Transition Visual Seam Shading
                        val tr = clip.inTransition
                        if (tr != null && tr.type != TransitionType.NONE) {
                            val trWidthDp = ((tr.durationMs.coerceAtMost(clip.durationMs)) / 1000f * pxPerSecond)
                                .coerceIn(10f, 96f).dp
                            Box(
                                modifier = Modifier
                                    .width(trWidthDp)
                                    .fillMaxHeight()
                                    .align(Alignment.CenterStart)
                                    .background(palette.accentPrimary.copy(alpha = 0.22f))
                            )
                        }

                        // Mini Waveform Background for Audio / Voiceover clips
                        if (clip.waveformSamples.isNotEmpty()) {
                            Canvas(modifier = Modifier.fillMaxSize().padding(top = 16.dp, bottom = 4.dp)) {
                                val w = size.width
                                val h = size.height
                                val samples = clip.waveformSamples
                                val step = w / samples.size.toFloat()
                                for (i in samples.indices) {
                                    val amp = samples[i].coerceIn(0.1f, 1.0f)
                                    val barH = amp * h
                                    val x = i * step + step / 2f
                                    drawLine(
                                        color = Color.White.copy(alpha = 0.45f),
                                        start = Offset(x, h - barH),
                                        end = Offset(x, h),
                                        strokeWidth = (step * 0.7f).coerceIn(1.5f, 4f)
                                    )
                                }
                            }
                        }

                        // Title + Parent Link Indicator
                        Row(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(end = if (canTransition) 34.dp else 0.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (clip.parentClipId != null) {
                                Icon(
                                    imageVector = Icons.Default.Link,
                                    contentDescription = "Linked to Parent",
                                    tint = palette.accentTertiary,
                                    modifier = Modifier.size(11.dp)
                                )
                            }
                            Text(
                                text = clip.title,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                fontWeight = FontWeight.Medium,
                                fontSize = 11.sp,
                                maxLines = 1
                            )
                        }

                        // Clickable Incoming Transition Badge
                        if (canTransition) {
                            val hasTr = tr != null && tr.type != TransitionType.NONE
                            Surface(
                                color = if (hasTr) palette.accentPrimary else Color.Black.copy(alpha = 0.35f),
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (hasTr) Color.White.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.28f)
                                ),
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .clickable {
                                        onSelectClip(clip.id)
                                        onOpenTransitionEditor(clip.id)
                                    }
                                    .testTag("timeline_transition_badge_${clip.id}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    if (hasTr) {
                                        Icon(
                                            imageVector = Icons.Default.AutoAwesome,
                                            contentDescription = "Edit Transition",
                                            tint = palette.onAccentPrimary,
                                            modifier = Modifier.size(9.dp)
                                        )
                                    }
                                    Text(
                                        text = if (hasTr) tr!!.type.label.take(4) else "+Tr",
                                        color = if (hasTr) palette.onAccentPrimary else Color.White.copy(alpha = 0.85f),
                                        fontSize = 8.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        // Duration & speed badge
                        val speedLabel = buildString {
                            append(String.format(java.util.Locale.US, "%.1fs", clip.durationMs / 1000f))
                            if (clip.speedRampPoints.size >= 2) {
                                append(" • RAMP")
                            } else if (abs(clip.speed - 1.0f) > 0.02f) {
                                append(String.format(java.util.Locale.US, " • %.2gx", clip.speed))
                            }
                            if (clip.isReversed) {
                                append(" REV")
                            }
                        }
                        Text(
                            text = speedLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (clip.speed != 1.0f || clip.isReversed || clip.speedRampPoints.size >= 2) palette.accentTertiary else Color.LightGray,
                            fontSize = 9.sp,
                            modifier = Modifier.align(Alignment.BottomStart)
                        )

                        // Consolidated single-Canvas Keyframe Diamonds & Beat Marker Flags (zero TrackRow recomposition)
                        val keyframeMarkers = remember(clip.keyframeTracks) {
                            clip.keyframeTracks.entries.flatMap { (prop, kTrack) ->
                                kTrack.keyframes.map { kf -> prop to kf.timeMs }
                            }
                        }
                        val beatMarkers = clip.beatMarkersMs
                        if (keyframeMarkers.isNotEmpty() || beatMarkers.isNotEmpty()) {
                            TrackClipKeyframeOverlay(
                                clipId = clip.id,
                                clipStartTimeMs = clip.startTimeMs,
                                isSelected = isSelected,
                                activeProperty = activeProperty,
                                pxPerSecond = pxPerSecond,
                                keyframeMarkers = keyframeMarkers,
                                beatMarkers = beatMarkers,
                                currentTimeMsFlow = currentTimeMsFlow,
                                fallbackTimeMs = fallbackTimeMs,
                                accentTertiary = palette.accentTertiary,
                                accentSecondary = palette.accentSecondary,
                                onSelectClip = onSelectClip,
                                onSelectProperty = onSelectProperty,
                                onSeek = onSeek
                            )
                        }

                        // Trim handles if selected
                        if (isSelected) {
                            Box(
                                modifier = Modifier
                                    .width(4.dp)
                                    .fillMaxHeight()
                                    .background(palette.accentPrimary)
                                    .align(Alignment.CenterStart)
                            )
                            Box(
                                modifier = Modifier
                                    .width(4.dp)
                                    .fillMaxHeight()
                                    .background(palette.accentPrimary)
                                    .align(Alignment.CenterEnd)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TrackClipKeyframeOverlay(
    clipId: String,
    clipStartTimeMs: Long,
    isSelected: Boolean,
    activeProperty: AnimatableProperty,
    pxPerSecond: Float,
    keyframeMarkers: List<Pair<AnimatableProperty, Long>>,
    beatMarkers: List<Long>,
    currentTimeMsFlow: StateFlow<Long>?,
    fallbackTimeMs: Long,
    accentTertiary: Color,
    accentSecondary: Color,
    onSelectClip: (String?) -> Unit,
    onSelectProperty: (AnimatableProperty) -> Unit,
    onSeek: (Long) -> Unit
) {
    val kfPlayheadState = remember { mutableLongStateOf(fallbackTimeMs) }
    if (keyframeMarkers.isNotEmpty() && currentTimeMsFlow != null) {
        LaunchedEffect(currentTimeMsFlow, clipId) {
            currentTimeMsFlow.collect { t ->
                kfPlayheadState.longValue = t
            }
        }
    } else {
        kfPlayheadState.longValue = fallbackTimeMs
    }

    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(clipId, clipStartTimeMs, keyframeMarkers, beatMarkers) {
                detectTapGestures { tapOffset ->
                    val pxSec = pxPerSecond * density
                    val kfHit = keyframeMarkers.minByOrNull { (_, relMs) ->
                        val x = (relMs / 1000f) * pxSec
                        abs(tapOffset.x - x)
                    }
                    val beatHit = beatMarkers.minByOrNull { relMs ->
                        val x = (relMs / 1000f) * pxSec
                        abs(tapOffset.x - x)
                    }
                    val kfDist = kfHit?.let { abs(tapOffset.x - (it.second / 1000f) * pxSec) } ?: Float.MAX_VALUE
                    val beatDist = beatHit?.let { abs(tapOffset.x - (it / 1000f) * pxSec) } ?: Float.MAX_VALUE
                    val hitThreshold = 18.dp.toPx()
                    when {
                        beatHit != null && beatDist <= hitThreshold && beatDist <= kfDist -> {
                            onSelectClip(clipId)
                            onSeek(clipStartTimeMs + beatHit)
                        }
                        kfHit != null && kfDist <= hitThreshold -> {
                            onSelectClip(clipId)
                            onSelectProperty(kfHit.first)
                            onSeek(clipStartTimeMs + kfHit.second)
                        }
                        else -> {
                            onSelectClip(if (isSelected) null else clipId)
                        }
                    }
                }
            }
    ) {
        val kfPlayheadMs = kfPlayheadState.longValue
        val cy = size.height / 2f
        val r = 5.5.dp.toPx()
        val pxSec = pxPerSecond * density
        beatMarkers.forEach { relBeatMs ->
            val bx = (relBeatMs / 1000f) * pxSec
            drawLine(
                color = accentTertiary.copy(alpha = 0.85f),
                start = Offset(bx, 0f),
                end = Offset(bx, size.height),
                strokeWidth = 1.5.dp.toPx()
            )
            val flag = Path().apply {
                moveTo(bx - 4.dp.toPx(), 0f)
                lineTo(bx + 4.dp.toPx(), 0f)
                lineTo(bx, 6.dp.toPx())
                close()
            }
            drawPath(flag, color = accentTertiary)
        }
        keyframeMarkers.forEach { (prop, relTimeMs) ->
            val cx = (relTimeMs / 1000f) * pxSec
            val kfAbsTime = clipStartTimeMs + relTimeMs
            val isAtPlayhead = abs(kfAbsTime - kfPlayheadMs) <= 160L
            val diamondColor = when {
                isAtPlayhead -> accentTertiary
                prop == activeProperty -> Color.White
                else -> accentSecondary
            }
            val path = Path().apply {
                moveTo(cx, cy - r)
                lineTo(cx + r, cy)
                lineTo(cx, cy + r)
                lineTo(cx - r, cy)
                close()
            }
            drawPath(path, color = diamondColor)
            drawPath(
                path = path,
                color = Color.Black.copy(alpha = 0.55f),
                style = Stroke(width = 1.dp.toPx())
            )
        }
    }
}

@Composable
private fun LayersOrderDialog(
    project: Project,
    selectedClipId: String?,
    onSelectClip: (String?) -> Unit,
    onMoveClipLayerUp: (String) -> Unit,
    onMoveClipLayerDown: (String) -> Unit,
    onMoveTrackUp: (String) -> Unit,
    onMoveTrackDown: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = studioPalette()
    val visualLayers = remember(project) {
        project.orderedVisualLayers(includeAudioTracks = false).asReversed()
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .border(1.dp, palette.border, RoundedCornerShape(16.dp))
                .testTag("layers_order_dialog"),
            color = palette.darkBg
        ) {
            Column(
                modifier = Modifier
                    .padding(16.dp)
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Layers,
                            contentDescription = null,
                            tint = palette.accentPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Layers & Track Order",
                            style = MaterialTheme.typography.titleMedium,
                            color = palette.textPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("layers_dialog_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close Layers Dialog",
                            tint = palette.textSecondary
                        )
                    }
                }

                Text(
                    text = "Visual Layers (Front to Back)",
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.accentPrimary,
                    fontWeight = FontWeight.Bold
                )

                if (visualLayers.isEmpty()) {
                    Text(
                        text = "No visual layers on timeline yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textMuted
                    )
                } else {
                    visualLayers.forEachIndexed { revIdx, layer ->
                        val isSel = layer.clip.id == selectedClipId
                        val canMoveUp = revIdx > 0
                        val canMoveDown = revIdx < visualLayers.lastIndex
                        Surface(
                            color = if (isSel) palette.accentPrimary.copy(alpha = 0.16f) else palette.surfaceVariant,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(
                                1.dp,
                                if (isSel) palette.accentPrimary else palette.border
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectClip(layer.clip.id) }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = layer.clip.title.ifBlank { layer.clip.type.label },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = palette.textPrimary,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${layer.track.name} • ${layer.clip.type.label} • #${visualLayers.size - revIdx}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = palette.textMuted,
                                        fontSize = 10.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = { onMoveClipLayerUp(layer.clip.id) },
                                        enabled = canMoveUp,
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("layer_dialog_move_up_${layer.clip.id}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.KeyboardArrowUp,
                                            contentDescription = "Move ${layer.clip.title} Layer Up",
                                            tint = if (canMoveUp) palette.accentPrimary else palette.textMuted.copy(alpha = 0.3f)
                                        )
                                    }
                                    IconButton(
                                        onClick = { onMoveClipLayerDown(layer.clip.id) },
                                        enabled = canMoveDown,
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("layer_dialog_move_down_${layer.clip.id}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.KeyboardArrowDown,
                                            contentDescription = "Move ${layer.clip.title} Layer Down",
                                            tint = if (canMoveDown) palette.textSecondary else palette.textMuted.copy(alpha = 0.3f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = palette.divider)

                Text(
                    text = "Timeline Tracks (Top to Bottom)",
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.accentSecondary,
                    fontWeight = FontWeight.Bold
                )

                project.tracks.forEachIndexed { idx, track ->
                    val canMoveUp = idx > 0
                    val canMoveDown = idx < project.tracks.lastIndex
                    Surface(
                        color = Color(track.type.colorHex).copy(alpha = 0.18f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, palette.border),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = track.name,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = palette.textPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${track.clips.size} clip(s)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = palette.textMuted,
                                    fontSize = 10.sp
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = { onMoveTrackUp(track.id) },
                                    enabled = canMoveUp,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("track_dialog_move_up_${track.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.KeyboardArrowUp,
                                        contentDescription = "Move ${track.name} Track Up",
                                        tint = if (canMoveUp) palette.accentSecondary else palette.textMuted.copy(alpha = 0.3f)
                                    )
                                }
                                IconButton(
                                    onClick = { onMoveTrackDown(track.id) },
                                    enabled = canMoveDown,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("track_dialog_move_down_${track.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.KeyboardArrowDown,
                                        contentDescription = "Move ${track.name} Track Down",
                                        tint = if (canMoveDown) palette.textSecondary else palette.textMuted.copy(alpha = 0.3f)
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

