package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.engine.TimelineAudioPlayer
import com.example.model.AnimatableProperty
import com.example.model.AspectRatio
import com.example.model.ColorGradingSettings
import com.example.model.ExportResolution
import com.example.model.TrackType
import com.example.ui.EditorToolTab
import com.example.ui.EditorViewModel
import com.example.ui.components.Add3DModelDialog
import com.example.ui.components.AddLayerDialog
import com.example.ui.components.AddLayerTab
import com.example.ui.components.AiStudioModal
import com.example.ui.components.BeatMarkersDialog
import com.example.ui.components.CameraTrackerPanel
import com.example.ui.components.ClipAnimationsDialog
import com.example.ui.components.ClipSpeedPanel
import com.example.ui.components.ClipVolumeDialog
import com.example.ui.components.ColorGradingMainPanel
import com.example.ui.components.EditorBottomBar
import com.example.ui.components.EditorDockOption
import com.example.ui.components.EffectLibraryDialog
import com.example.ui.components.ExportRenderDialog
import com.example.ui.components.KeyframeGraphEditor
import com.example.ui.components.LayoutConfigDialog
import com.example.ui.components.Model3DEditorPanel
import com.example.ui.components.MoveTransformPanel
import com.example.ui.components.ScopesVisualizer
import com.example.ui.components.SettingsDialog
import com.example.ui.components.SplitIntoPartsDialog
import com.example.ui.components.TextEditorPanel
import com.example.ui.components.ThemePickerDialog
import com.example.ui.components.TimelineView
import com.example.ui.components.TransitionsPanelDialog
import com.example.ui.components.UpscaleResolutionDialog
import com.example.ui.components.VideoLibrarySheet
import com.example.ui.components.VideoMonitorCanvas
import com.example.ui.components.VoiceOverRecordSheet
import com.example.ui.theme.ThemeManager
import com.example.ui.theme.studioPalette

@Composable
fun EditorScreen(
    viewModel: EditorViewModel,
    modifier: Modifier = Modifier,
    onNavigateToLanding: (() -> Unit)? = null
) {
    if (onNavigateToLanding != null) {
        androidx.activity.compose.BackHandler {
            onNavigateToLanding()
        }
    }
    val project by viewModel.currentProject.collectAsState()
    val allProjects by viewModel.allProjects.collectAsState()
    val isPlaying by viewModel.playbackEngine.isPlaying.collectAsState()

    val selectedClipId by viewModel.selectedClipId.collectAsState()
    val activeToolTab by viewModel.activeToolTab.collectAsState()
    val activeProperty by viewModel.activeProperty.collectAsState()

    val showScopes by viewModel.showScopes.collectAsState()
    val selectedScope by viewModel.selectedScope.collectAsState()
    val showExportDialog by viewModel.showExportDialog.collectAsState()
    val showAddLayerDialog by viewModel.showAddLayerDialog.collectAsState()
    val initialAddLayerTab by viewModel.initialAddLayerTab.collectAsState()
    val showProjectPicker by viewModel.showProjectPicker.collectAsState()

    val isPlayingMusicPreview by viewModel.audioSynthesizerEngine.isPlayingPreview.collectAsState()
    val currentMusicPreviewTrackId by viewModel.audioSynthesizerEngine.currentTrackId.collectAsState()

    val isAiProcessing by viewModel.isAiProcessing.collectAsState()
    val aiStatusMessage by viewModel.aiStatusMessage.collectAsState()
    val aiSuccessFeedback by viewModel.aiSuccessFeedback.collectAsState()
    val showAiStudioModal by viewModel.showAiStudioModal.collectAsState()
    val aiStudioInitialTab by viewModel.aiStudioInitialTab.collectAsState()

    val showEffectLibrarySheet by viewModel.showEffectLibrarySheet.collectAsState()
    val initialEffectCategory by viewModel.initialEffectCategory.collectAsState()
    val favoriteEffectIds by viewModel.favoriteEffectIds.collectAsState()
    val showLayoutDialog by viewModel.showLayoutDialog.collectAsState()
    val showSplitPartsDialog by viewModel.showSplitPartsDialog.collectAsState()
    val showUpscaleDialog by viewModel.showUpscaleDialog.collectAsState()
    val showVolumeDialog by viewModel.showVolumeDialog.collectAsState()
    val showAnimationsDialog by viewModel.showAnimationsDialog.collectAsState()
    val showBeatsDialog by viewModel.showBeatsDialog.collectAsState()

    var showAdd3DModelDialog by remember { mutableStateOf(false) }
    var showThemePicker by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var showVideoLibrarySheet by remember { mutableStateOf(false) }

    val showVoiceOverSheet by viewModel.showVoiceOverSheet.collectAsState()
    val currentTheme by ThemeManager.currentTheme.collectAsStateWithLifecycle()
    val activeThemeName by ThemeManager.activeThemeName.collectAsStateWithLifecycle()
    val palette = studioPalette()

    val canUndo by viewModel.canUndo.collectAsState()
    val canRedo by viewModel.canRedo.collectAsState()
    val lastUndoDesc by viewModel.lastUndoDescription.collectAsState()
    val lastRedoDesc by viewModel.lastRedoDescription.collectAsState()
    val undoToastMessage by viewModel.undoToastMessage.collectAsState()

    val playbackSpeed by viewModel.playbackEngine.playbackSpeed.collectAsState()
    val isCameraTracking by viewModel.isCameraTracking.collectAsState()
    val cameraTrackingStatus by viewModel.cameraTrackingStatus.collectAsState()
    val isMagneticSnapEnabled by viewModel.isMagneticSnapEnabled.collectAsState()
    val ramPreviewEnabled by viewModel.ramPreviewEnabled.collectAsState()
    val ramCacheProgress by viewModel.ramCacheProgress.collectAsState()
    val useProxies by viewModel.useProxies.collectAsState()
    val transitionEditingClipId by viewModel.transitionEditingClipId.collectAsState()
    val exportPresets by viewModel.exportPresets.collectAsState()
    val batchExportQueue by viewModel.batchExportQueue.collectAsState()
    val isBatchExporting by viewModel.isBatchExporting.collectAsState()
    val hardwareAccelerationEnabled by viewModel.hardwareAccelerationEnabled.collectAsState()
    val previewRenderScale by viewModel.previewRenderScale.collectAsState()
    val context = androidx.compose.ui.platform.LocalContext.current

    val timelineAudioPlayer = remember(context) { TimelineAudioPlayer(context) }
    DisposableEffect(timelineAudioPlayer) {
        onDispose {
            timelineAudioPlayer.shutdown()
        }
    }
    LaunchedEffect(timelineAudioPlayer, isPlaying, project, playbackSpeed) {
        if (isPlaying) {
            while (true) {
                timelineAudioPlayer.syncAsync(
                    project = project,
                    isPlaying = true,
                    currentTimeMs = viewModel.playbackEngine.currentTimeMs.value,
                    globalSpeed = playbackSpeed
                )
                kotlinx.coroutines.delay(90L)
            }
        } else {
            viewModel.playbackEngine.currentTimeMs.collect { pausedTimeMs ->
                timelineAudioPlayer.syncAsync(
                    project = project,
                    isPlaying = false,
                    currentTimeMs = pausedTimeMs,
                    globalSpeed = playbackSpeed
                )
            }
        }
    }

    val resolvedTargetClipId = viewModel.resolveTargetClipId()
    val resolvedTargetClip = resolvedTargetClipId?.let { project.findClip(it) }
    val selectedClip = selectedClipId?.let { project.findClip(it) }

    LaunchedEffect(undoToastMessage) {
        val currentMsg = undoToastMessage
        if (currentMsg != null) {
            val isErr = currentMsg.contains("failed", ignoreCase = true) ||
                currentMsg.contains("error", ignoreCase = true)
            kotlinx.coroutines.delay(if (isErr) 4500L else 2200L)
            viewModel.clearUndoToast()
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = palette.darkBg,
        bottomBar = {
            EditorBottomBar(
                hasSelectedClip = selectedClip != null,
                isSelectedClipLinked = resolvedTargetClip?.isLocked == true,
                isSelectedClipReversed = selectedClip?.isReversed == true,
                isTransformActive = activeToolTab == EditorToolTab.TRANSFORM,
                is4kUpscaled = project.resolution == ExportResolution.UHD_4K,
                isAiProcessing = isAiProcessing,
                onOptionClick = { option ->
                    when (option) {
                        EditorDockOption.ADD -> viewModel.openAddLayerOnTab(AddLayerTab.MEDIA)
                        EditorDockOption.LINK -> viewModel.toggleSelectedClipLink()
                        EditorDockOption.LAYOUT -> viewModel.setShowLayoutDialog(true)
                        EditorDockOption.REMOVE_BG -> viewModel.applyQuickRemoveBg(context)
                        EditorDockOption.SPLIT_PARTS -> viewModel.setShowSplitPartsDialog(true)
                        EditorDockOption.UPSCALE -> viewModel.setShowUpscaleDialog(true)
                        EditorDockOption.COLORIZE -> viewModel.setToolTab(EditorToolTab.COLOR_GRADING)
                        EditorDockOption.DEPTH_CLOUD -> viewModel.applyCloudDepthPass(context)
                        EditorDockOption.EDIT -> viewModel.setToolTab(EditorToolTab.TIMELINE)
                        EditorDockOption.EFFECTS -> viewModel.openEffectLibraryCategory("All")
                        EditorDockOption.CAPTIONS -> viewModel.autoCaptionFromAudioTracks(context = context)
                        EditorDockOption.FILTERS -> viewModel.openEffectLibraryCategory("Filters")

                        // Clip-selected dock actions
                        EditorDockOption.CLIP_SPLIT -> viewModel.splitActiveClipAtPlayhead()
                        EditorDockOption.CLIP_TRANSFORM -> viewModel.setToolTab(EditorToolTab.TRANSFORM)
                        EditorDockOption.CLIP_LAYER_UP -> viewModel.moveSelectedClipLayerUp()
                        EditorDockOption.CLIP_VOLUME -> viewModel.setShowVolumeDialog(true)
                        EditorDockOption.CLIP_ANIMATIONS -> viewModel.setShowAnimationsDialog(true)
                        EditorDockOption.CLIP_EFFECTS -> viewModel.openEffectLibraryCategory("All")
                        EditorDockOption.CLIP_DELETE -> viewModel.deleteSelectedClip()
                        EditorDockOption.CLIP_SPEED -> viewModel.setToolTab(EditorToolTab.SPEED)
                        EditorDockOption.CLIP_BEATS -> viewModel.setShowBeatsDialog(true)
                        EditorDockOption.CLIP_CROP -> viewModel.setShowLayoutDialog(true)
                        EditorDockOption.CLIP_DUPLICATE -> viewModel.duplicateSelectedClip()
                        EditorDockOption.CLIP_REPLACE -> viewModel.openReplaceClipPicker()
                        EditorDockOption.CLIP_FREEZE -> viewModel.freezeSelectedClipAtPlayhead()
                        EditorDockOption.CLIP_REVERSE -> viewModel.toggleSelectedClipReverse()
                        EditorDockOption.CLIP_UNLINK -> viewModel.unlinkSelectedClip()
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Column(
                modifier = Modifier.fillMaxSize()
            ) {
            // 1. Studio Top Navigation Bar (Primary row keeps Export always pinned on-screen; sub-row scrolls hub tools)
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = palette.surface,
                border = androidx.compose.foundation.BorderStroke(1.dp, palette.border)
            ) {
                Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .padding(horizontal = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Left: Projects Back + Truncatable Project Selector
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (onNavigateToLanding != null) {
                                Surface(
                                    color = palette.surfaceVariant,
                                    shape = RoundedCornerShape(8.dp),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, palette.border),
                                    modifier = Modifier
                                        .clickable { onNavigateToLanding() }
                                        .testTag("back_to_landing_button")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Folder,
                                            contentDescription = "Back to Projects",
                                            tint = palette.accentPrimary,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = "Projects",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = palette.textPrimary,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }
                            Surface(
                                color = palette.surfaceVariant,
                                shape = RoundedCornerShape(8.dp),
                                border = androidx.compose.foundation.BorderStroke(1.dp, palette.border),
                                modifier = Modifier
                                    .weight(1f, fill = false)
                                    .clickable { viewModel.setShowProjectPicker(true) }
                                    .testTag("project_picker_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = project.title,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = palette.textPrimary,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        fontSize = 11.sp,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    Icon(
                                        imageVector = Icons.Default.KeyboardArrowDown,
                                        contentDescription = "Select Project",
                                        tint = palette.textSecondary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }

                        // Right: Undo / Redo + Always-Visible Export Button
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Surface(
                                color = if (canUndo) palette.surfaceVariant else Color.Transparent,
                                shape = RoundedCornerShape(6.dp),
                                border = androidx.compose.foundation.BorderStroke(1.dp, if (canUndo) palette.border else Color.Transparent),
                                modifier = Modifier
                                    .clickable(enabled = canUndo) { viewModel.undo() }
                                    .testTag("global_undo_button")
                            ) {
                                Box(
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 6.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.Undo,
                                        contentDescription = lastUndoDesc?.let { "Undo $it" } ?: "Undo",
                                        tint = if (canUndo) palette.textPrimary else palette.textMuted.copy(alpha = 0.4f),
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }

                            Surface(
                                color = if (canRedo) palette.surfaceVariant else Color.Transparent,
                                shape = RoundedCornerShape(6.dp),
                                border = androidx.compose.foundation.BorderStroke(1.dp, if (canRedo) palette.border else Color.Transparent),
                                modifier = Modifier
                                    .clickable(enabled = canRedo) { viewModel.redo() }
                                    .testTag("global_redo_button")
                            ) {
                                Box(
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 6.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.Redo,
                                        contentDescription = lastRedoDesc?.let { "Redo $it" } ?: "Redo",
                                        tint = if (canRedo) palette.textPrimary else palette.textMuted.copy(alpha = 0.4f),
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }

                            Surface(
                                color = palette.surfaceVariant,
                                shape = RoundedCornerShape(6.dp),
                                border = androidx.compose.foundation.BorderStroke(1.dp, palette.border),
                                modifier = Modifier
                                    .clickable { showThemePicker = true }
                                    .testTag("editor_theme_button")
                            ) {
                                Box(
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 6.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Palette,
                                        contentDescription = "App Theme: $activeThemeName",
                                        tint = palette.accentPrimary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }

                            Surface(
                                color = palette.surfaceVariant,
                                shape = RoundedCornerShape(6.dp),
                                border = androidx.compose.foundation.BorderStroke(1.dp, palette.border),
                                modifier = Modifier
                                    .clickable { showVideoLibrarySheet = true }
                                    .testTag("editor_video_library_button")
                            ) {
                                Box(
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 6.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.VideoLibrary,
                                        contentDescription = "Video Library",
                                        tint = palette.accentPrimary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }

                            Surface(
                                color = palette.surfaceVariant,
                                shape = RoundedCornerShape(6.dp),
                                border = androidx.compose.foundation.BorderStroke(1.dp, palette.border),
                                modifier = Modifier
                                    .clickable { showSettingsDialog = true }
                                    .testTag("editor_settings_button")
                            ) {
                                Box(
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 6.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Settings,
                                        contentDescription = "Studio Settings",
                                        tint = palette.textPrimary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }

                            Button(
                                onClick = { viewModel.setShowExport(true) },
                                modifier = Modifier
                                    .height(34.dp)
                                    .testTag("open_export_dialog_button"),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = palette.accentPrimary,
                                    contentColor = palette.onAccentPrimary
                                ),
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                            ) {
                                Icon(Icons.Default.Download, contentDescription = "Export Video", modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Export", fontWeight = FontWeight.ExtraBold, fontSize = 12.sp, maxLines = 1, softWrap = false)
                            }
                        }
                    }
            }

            // 2. Video Monitor Canvas (Preview Monitor with Direct Manipulation & Masks)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1.05f)
            ) {
                VideoMonitorCanvas(
                    project = project,
                    currentTimeMsFlow = viewModel.playbackEngine.currentTimeMs,
                    selectedClipId = selectedClipId,
                    isPlaying = isPlaying,
                    showScopes = showScopes,
                    onTogglePlay = { viewModel.togglePlay() },
                    onStepFrame = { forward -> viewModel.stepFrame(forward) },
                    onToggleScopes = { viewModel.toggleScopes() },
                    onUpdateClipTransform = { clipId, panX, panY, zoom, rot ->
                        viewModel.updateClipTransform(clipId, panX, panY, zoom, rot)
                    },
                    useProxies = useProxies,
                    ramPreviewEnabled = ramPreviewEnabled,
                    renderPipeline = viewModel.renderPipeline,
                    hardwareAccelerationEnabled = hardwareAccelerationEnabled,
                    previewRenderScale = previewRenderScale,
                    playbackSpeed = playbackSpeed,
                    ramTransformLookup = { timeMs, clipId -> viewModel.getCachedRamTransform(timeMs, clipId) },
                    onCyclePreviewScale = { viewModel.cyclePreviewRenderScale() },
                    modifier = Modifier.fillMaxSize()
                )

                // Pro Scopes floating HUD overlay
                if (showScopes) {
                    val activeGrading = selectedClip?.colorGrading ?: project.masterColorGrading
                    ScopesVisualizer(
                        colorGradingSettings = activeGrading,
                        selectedScope = selectedScope,
                        onSelectScope = { viewModel.setScopeMode(it) },
                        onClose = { viewModel.toggleScopes() },
                        modifier = Modifier
                            .fillMaxWidth(0.92f)
                            .align(Alignment.TopCenter)
                            .padding(top = 10.dp)
                    )
                }
            }

            // 3. Mode Switcher Tabs (Timeline, Keyframe Graph, Text, Speed, Track, Color, 3D, Null & Cam)
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp),
                color = palette.surface,
                border = androidx.compose.foundation.BorderStroke(1.dp, palette.border)
            ) {
                ScrollableTabRow(
                    selectedTabIndex = activeToolTab.ordinal,
                    containerColor = palette.surface,
                    contentColor = palette.accentPrimary,
                    edgePadding = 8.dp,
                    indicator = { tabPositions ->
                        TabRowDefaults.SecondaryIndicator(
                            modifier = Modifier.tabIndicatorOffset(tabPositions[activeToolTab.ordinal]),
                            color = palette.accentPrimary,
                            height = 2.dp
                        )
                    },
                    divider = {}
                ) {
                    EditorToolTab.values().forEach { tab ->
                        val isSelected = tab == activeToolTab
                        Tab(
                            selected = isSelected,
                            onClick = { viewModel.setToolTab(tab) },
                            modifier = Modifier.testTag("tab_${tab.name.lowercase()}"),
                            text = {
                                Text(
                                    text = tab.label,
                                    fontSize = 11.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isSelected) palette.accentPrimary else palette.textSecondary
                                )
                            }
                        )
                    }
                }
            }

            // 4. Mode Content Workspace
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1.15f)
                    .background(palette.darkBg)
            ) {
                when (activeToolTab) {
                    EditorToolTab.TIMELINE -> {
                        TimelineView(
                            project = project,
                            currentTimeMsFlow = viewModel.playbackEngine.currentTimeMs,
                            selectedClipId = selectedClipId,
                            activeProperty = activeProperty,
                            isPlaying = isPlaying,
                            onTogglePlay = { viewModel.togglePlay() },
                            canUndo = canUndo,
                            canRedo = canRedo,
                            onUndo = { viewModel.undo() },
                            onRedo = { viewModel.redo() },
                            onSeek = { viewModel.seek(it) },
                            onSelectClip = { viewModel.selectClip(it) },
                            onSelectProperty = { viewModel.setActiveProperty(it) },
                            onSplitClip = { id, time -> viewModel.splitClip(id, time) },
                            onDuplicateClip = { id -> viewModel.duplicateClip(id) },
                            onDeleteClip = { id -> viewModel.deleteClip(id) },
                            onToggleKeyframe = {
                                if (activeProperty == AnimatableProperty.POSITION_X || activeProperty == AnimatableProperty.POSITION_Y) {
                                    viewModel.toggleMoveKeyframe()
                                } else if (activeProperty == AnimatableProperty.PIVOT_X || activeProperty == AnimatableProperty.PIVOT_Y) {
                                    viewModel.togglePivotKeyframe()
                                } else {
                                    viewModel.toggleKeyframeOnSelectedClip()
                                }
                            },
                            onAddClipRequested = { viewModel.setShowAddLayer(true) },
                            onRecordVoiceOverRequested = { viewModel.setShowVoiceOverSheet(true) },
                            isMagneticSnapEnabled = isMagneticSnapEnabled,
                            onToggleMagneticSnap = { viewModel.toggleMagneticSnap() },
                            ramPreviewEnabled = ramPreviewEnabled,
                            ramCacheProgress = ramCacheProgress,
                            onToggleRamPreview = { viewModel.toggleRamPreview() },
                            onMoveClip = { id, newStartMs -> viewModel.moveClipWithMagneticSnap(id, newStartMs) },
                            onOpenTransitionEditor = { id -> viewModel.openTransitionEditor(id) },
                            onMoveTrackUp = { id -> viewModel.moveTrackUp(id) },
                            onMoveTrackDown = { id -> viewModel.moveTrackDown(id) },
                            onMoveClipLayerUp = { id -> viewModel.moveClipLayerUp(id) },
                            onMoveClipLayerDown = { id -> viewModel.moveClipLayerDown(id) },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    EditorToolTab.TRANSFORM -> {
                        val transformTimeMs by viewModel.playbackEngine.currentTimeMs.collectAsState()
                        MoveTransformPanel(
                            selectedClip = selectedClip ?: resolvedTargetClip,
                            currentTimeMs = transformTimeMs,
                            onSetMoveValues = { x, y, z -> viewModel.setMovePosition(x, y, z) },
                            onSetRotationValue = { deg -> viewModel.setRotationValue(deg) },
                            onSetScaleValues = { sx, sy -> viewModel.setScaleValues(sx, sy) },
                            onSetSkewValues = { sx, sy -> viewModel.setSkewValues(sx, sy) },
                            onToggleKeyframe = { mode -> viewModel.toggleTransformPadKeyframe(mode) },
                            onResetMode = { mode -> viewModel.resetTransformPadMode(mode) },
                            onOpenTimeline = { viewModel.setToolTab(EditorToolTab.TIMELINE) },
                            modifier = Modifier.fillMaxSize(),
                            onAdjustMoveDelta = { dx, dy, dz -> viewModel.adjustMoveDelta(dx, dy, dz) },
                            onAdjustRotationDelta = { deltaDeg -> viewModel.adjustRotationDelta(deltaDeg) },
                            onAdjustScaleFactor = { fx, fy, linked -> viewModel.adjustScaleFactor(fx, fy, linked) },
                            onAdjustSkewDelta = { dSkewX, dSkewY -> viewModel.adjustSkewDelta(dSkewX, dSkewY) }
                        )
                    }
                    EditorToolTab.KEYFRAMES -> {
                        if (selectedClip != null) {
                            val kfTimeMs by viewModel.playbackEngine.currentTimeMs.collectAsState()
                            KeyframeGraphEditor(
                                clip = selectedClip,
                                currentTimeMs = kfTimeMs,
                                selectedProperty = activeProperty,
                                onSelectProperty = { viewModel.setActiveProperty(it) },
                                onToggleKeyframe = { viewModel.toggleKeyframeOnSelectedClip() },
                                onDeleteKeyframe = { prop, kfId -> viewModel.deleteKeyframe(prop, kfId) },
                                onClearTrack = { prop -> viewModel.clearKeyframesForProperty(prop) },
                                onJumpToKeyframe = { next -> viewModel.jumpToAdjacentKeyframe(next) },
                                onSeekInClip = { timeMs -> viewModel.seek(timeMs) },
                                onUpdateEasing = { prop, kfId, easing ->
                                    viewModel.updateKeyframeEasing(prop, kfId, easing)
                                },
                                onUpdateValue = { prop, newVal ->
                                    viewModel.updatePropertyValue(prop, newVal)
                                },
                                onToggleMoveKeyframe = { viewModel.toggleMoveKeyframe() },
                                onDeleteMoveKeyframeAtTime = { targetTimeMs ->
                                    viewModel.seek(targetTimeMs)
                                    viewModel.deleteMoveKeyframeAtPlayhead()
                                },
                                onClearMoveKeyframes = { viewModel.clearMoveKeyframes() },
                                onUpdateMoveEasing = { relTimeMs, easing ->
                                    viewModel.updateMoveKeyframeEasing(relTimeMs, easing)
                                },
                                onUpdateMoveValues = { x, y ->
                                    viewModel.setMovePosition(x, y)
                                },
                                onTogglePivotKeyframe = { viewModel.togglePivotKeyframe() },
                                onDeletePivotKeyframeAtTime = { targetTimeMs ->
                                    viewModel.seek(targetTimeMs)
                                    viewModel.deletePivotKeyframeAtPlayhead()
                                },
                                onClearPivotKeyframes = { viewModel.clearPivotKeyframes() },
                                onUpdatePivotEasing = { relTimeMs, easing ->
                                    viewModel.updatePivotKeyframeEasing(relTimeMs, easing)
                                },
                                onUpdatePivotValues = { px, py ->
                                    viewModel.setPivotPosition(px, py)
                                },
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Select a clip on the timeline to edit keyframe curves",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = palette.textMuted
                                )
                            }
                        }
                    }
                    EditorToolTab.SPEED -> {
                        ClipSpeedPanel(
                            selectedClip = selectedClip ?: resolvedTargetClip,
                            onApplySpeed = { speed, preservePitch, reversed, adjustDur ->
                                viewModel.updateClipSpeed(speed, preservePitch, reversed, adjustDur)
                            },
                            onApplySpeedRamp = { points -> viewModel.updateClipSpeedRamp(points) },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    EditorToolTab.CAMERA_TRACK -> {
                        CameraTrackerPanel(
                            project = project,
                            selectedClip = selectedClip ?: resolvedTargetClip,
                            isTracking = isCameraTracking,
                            statusMessage = cameraTrackingStatus,
                            onRunTracking = { srcId, tgtId, rx, ry, applyPos, applyScale, stabilize ->
                                viewModel.runCameraTracking(
                                    context = context,
                                    sourceClipId = srcId,
                                    targetClipId = tgtId,
                                    roiNormX = rx,
                                    roiNormY = ry,
                                    applyTranslation = applyPos,
                                    applyScale = applyScale,
                                    stabilizeMode = stabilize
                                )
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    EditorToolTab.COLOR_GRADING -> {
                        val activeGrading = selectedClip?.colorGrading ?: project.masterColorGrading
                        ColorGradingMainPanel(
                            settings = activeGrading,
                            onUpdateSettings = { viewModel.updateColorGrading(it) },
                            onOpenAiColorist = { viewModel.openAiStudioAtTab(1) },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    EditorToolTab.MODEL_3D -> {
                        val modelTimeMs by viewModel.playbackEngine.currentTimeMs.collectAsState()
                        Model3DEditorPanel(
                            selectedClip = selectedClip,
                            currentTimeMs = modelTimeMs,
                            onUpdateModel3D = { clipId, cfg -> viewModel.updateClipModel3D(clipId, cfg) },
                            onUpdateKeyframeProperty = { prop, newVal -> viewModel.updatePropertyValue(prop, newVal) },
                            onToggleKeyframeProperty = { prop -> viewModel.toggleKeyframeForProperty(prop) },
                            onOpenAdd3DModal = { showAdd3DModelDialog = true },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }

        // Floating Undo / Redo Toast HUD
        AnimatedVisibility(
                visible = undoToastMessage != null,
                enter = fadeIn() + slideInVertically(initialOffsetY = { -20 }),
                exit = fadeOut() + slideOutVertically(targetOffsetY = { -20 }),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 54.dp)
            ) {
                if (undoToastMessage != null) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = palette.cardBg.copy(alpha = 0.95f),
                        border = androidx.compose.foundation.BorderStroke(1.dp, palette.accentPrimary.copy(alpha = 0.6f)),
                        shadowElevation = 8.dp
                    ) {
                        Row(
                            modifier = Modifier
                                .padding(horizontal = 14.dp, vertical = 6.dp)
                                .clickable { viewModel.clearUndoToast() },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (undoToastMessage!!.startsWith("Undone")) Icons.AutoMirrored.Filled.Undo else Icons.AutoMirrored.Filled.Redo,
                                contentDescription = null,
                                tint = palette.accentPrimary,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = undoToastMessage!!,
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.textPrimary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }

            // Floating Processing HUD (Remove BG & Depth Cloud)
            AnimatedVisibility(
                visible = isAiProcessing && !showUpscaleDialog,
                enter = fadeIn() + slideInVertically(initialOffsetY = { -20 }),
                exit = fadeOut() + slideOutVertically(targetOffsetY = { -20 }),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 92.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = palette.cardBg.copy(alpha = 0.96f),
                    border = androidx.compose.foundation.BorderStroke(1.dp, palette.accentSecondary),
                    shadowElevation = 8.dp
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = palette.accentPrimary
                        )
                        Text(
                            text = aiStatusMessage ?: "Processing effect...",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }

        // Dialogs & Sheets
        if (showExportDialog) {
            ExportRenderDialog(
                project = project,
                allProjects = allProjects,
                customPresets = exportPresets,
                batchQueue = batchExportQueue,
                isBatchExporting = isBatchExporting,
                onSaveExportPreset = { name, res, fps, mbps ->
                    viewModel.saveExportPreset(name, res, fps, mbps)
                },
                onAddBatchJob = { proj, res, fps, mbps ->
                    viewModel.addProjectToBatchQueue(proj, res, fps, mbps)
                },
                onRemoveBatchJob = { jobId -> viewModel.removeBatchJob(jobId) },
                onRunBatchExport = { ctx -> viewModel.runBatchExportQueue(ctx) },
                onDismiss = { viewModel.setShowExport(false) }
            )
        }

        if (showAddLayerDialog) {
            AddLayerDialog(
                currentTimeMs = viewModel.playbackEngine.currentTimeMs.value,
                initialTab = initialAddLayerTab,
                onAddClip = { clip ->
                    viewModel.onAddLayerClipConfirmed(clip)
                },
                onAddClipsBatch = { clips ->
                    viewModel.onAddLayerClipsConfirmed(clips)
                },
                onDismiss = {
                    viewModel.stopMusicPreview()
                    viewModel.setShowAddLayer(false)
                },
                audioSynthesizerEngine = viewModel.audioSynthesizerEngine,
                isPlayingPreview = isPlayingMusicPreview,
                currentPreviewTrackId = currentMusicPreviewTrackId,
                onOpenFullMusicLibrary = {
                    viewModel.setShowAddLayer(false)
                    viewModel.setShowMusicLibrary(true)
                },
                onOpenVoiceRecorder = {
                    viewModel.setShowAddLayer(false)
                    viewModel.setShowVoiceOverSheet(true)
                },
                onAutoCaptionAudio = {
                    viewModel.setShowAddLayer(false)
                    viewModel.autoCaptionFromAudioTracks(context = context)
                }
            )
        }

        if (showProjectPicker) {
            ProjectListDialog(
                projects = allProjects,
                currentProjectId = project.id,
                onSelectProject = { viewModel.selectProject(it) },
                onCreateProject = { title, ratio -> viewModel.createProject(title, ratio) },
                onDismiss = { viewModel.setShowProjectPicker(false) }
            )
        }

        if (showEffectLibrarySheet) {
            EffectLibraryDialog(
                favoriteIds = favoriteEffectIds,
                initialCategory = initialEffectCategory,
                activeEffects = (selectedClip ?: resolvedTargetClip)?.effects.orEmpty(),
                selectedClipTitle = (selectedClip ?: resolvedTargetClip)?.title,
                onUpdateEffect = { viewModel.updateEffect(it) },
                onDeleteEffect = { viewModel.deleteEffect(it) },
                onToggleFavorite = { viewModel.toggleFavoriteEffect(it) },
                onSelectEffect = { preset ->
                    viewModel.addEffectPreset(preset)
                },
                onDismiss = { viewModel.setShowEffectLibrary(false) }
            )
        }

        if (showThemePicker) {
            ThemePickerDialog(
                currentTheme = currentTheme,
                onSelectTheme = { showThemePicker = false },
                onDismiss = { showThemePicker = false }
            )
        }

        if (showSettingsDialog) {
            SettingsDialog(
                viewModel = viewModel,
                onOpenThemePicker = {
                    showSettingsDialog = false
                    showThemePicker = true
                },
                onOpenVideoLibrary = {
                    showSettingsDialog = false
                    showVideoLibrarySheet = true
                },
                onAddVideoToLibrary = {
                    showSettingsDialog = false
                    showVideoLibrarySheet = true
                },
                onDismiss = { showSettingsDialog = false }
            )
        }

        if (showVideoLibrarySheet) {
            VideoLibrarySheet(
                viewModel = viewModel,
                onDismiss = { showVideoLibrarySheet = false },
                onImportClipToProject = { clip, localUri ->
                    viewModel.importDownloadedVideoClipToTimeline(clip, localUri)
                    showVideoLibrarySheet = false
                }
            )
        }

        if (showAdd3DModelDialog) {
            Add3DModelDialog(
                currentTimeMs = viewModel.playbackEngine.currentTimeMs.value,
                onCreate3DClip = { clip3d ->
                    viewModel.addClip(clip3d)
                    showAdd3DModelDialog = false
                },
                onDismiss = { showAdd3DModelDialog = false }
            )
        }

        if (showLayoutDialog) {
            LayoutConfigDialog(
                currentAspectRatio = project.aspectRatio,
                selectedClipTitle = resolvedTargetClip?.title,
                onApplyLayout = { ratio, preset, scale, offX, offY ->
                    viewModel.applyProjectLayout(ratio, preset, scale, offX, offY)
                },
                onDismiss = { viewModel.setShowLayoutDialog(false) }
            )
        }

        if (showSplitPartsDialog) {
            SplitIntoPartsDialog(
                targetClipTitle = resolvedTargetClip?.title,
                targetClipDurationMs = resolvedTargetClip?.durationMs,
                onSplitAtPlayhead = { viewModel.splitActiveClipAtPlayhead() },
                onSplitIntoParts = { parts -> viewModel.splitActiveClipIntoParts(parts) },
                onDismiss = { viewModel.setShowSplitPartsDialog(false) }
            )
        }

        if (showUpscaleDialog) {
            UpscaleResolutionDialog(
                currentResolution = project.resolution,
                isProcessing = isAiProcessing,
                statusMessage = aiStatusMessage,
                onApplyUpscale = { targetRes -> viewModel.applyAiUpscale(targetRes, context) },
                onDismiss = { viewModel.setShowUpscaleDialog(false) }
            )
        }

        if (showAiStudioModal) {
            AiStudioModal(
                selectedClip = selectedClip ?: resolvedTargetClip,
                isProcessing = isAiProcessing,
                statusMessage = aiStatusMessage,
                successFeedback = aiSuccessFeedback,
                onApplyCutout = { clipId, subject, mode, feather, expansion ->
                    viewModel.applyAiCutout(clipId, subject, mode, feather, expansion, context)
                },
                onApplyColorGrade = { clipId, moodPrompt ->
                    viewModel.applyAiColorGrade(clipId, moodPrompt, context)
                },
                onApplyCaptions = { sceneDesc, styleTheme ->
                    viewModel.applyAiCaptions(sceneDesc, styleTheme, context)
                },
                onClearFeedback = { viewModel.clearAiFeedback() },
                onDismiss = { viewModel.setShowAiStudioModal(false) },
                initialTab = aiStudioInitialTab
            )
        }

        if (showVoiceOverSheet) {
            VoiceOverRecordSheet(
                recorderEngine = viewModel.voiceOverRecorderEngine,
                playheadTimeMs = viewModel.playbackEngine.currentTimeMs.value,
                onImportVoiceOver = { voiceOver ->
                    viewModel.importRecordedVoiceOverToTimeline(voiceOver)
                },
                onDismiss = { viewModel.setShowVoiceOverSheet(false) },
                audioSynthesizerEngine = viewModel.audioSynthesizerEngine
            )
        }

        if (showVolumeDialog) {
            val volTarget = selectedClip ?: resolvedTargetClip
            if (volTarget != null) {
                ClipVolumeDialog(
                    clip = volTarget,
                    onApplyVolume = { vol -> viewModel.updateSelectedClipVolume(vol) },
                    onDismiss = { viewModel.setShowVolumeDialog(false) }
                )
            } else {
                viewModel.setShowVolumeDialog(false)
            }
        }

        if (showAnimationsDialog) {
            val animTarget = selectedClip ?: resolvedTargetClip
            if (animTarget != null) {
                ClipAnimationsDialog(
                    clip = animTarget,
                    onApplyAnimation = { animId, label -> viewModel.applySelectedClipAnimation(animId, label) },
                    onUpdateMotionBlur = { mb -> viewModel.updateClipMotionBlur(animTarget.id, mb) },
                    onDismiss = { viewModel.setShowAnimationsDialog(false) }
                )
            } else {
                viewModel.setShowAnimationsDialog(false)
            }
        }

        val transitionTarget = transitionEditingClipId?.let { project.findClip(it) }
        if (transitionTarget != null) {
            TransitionsPanelDialog(
                clip = transitionTarget,
                onApplyTransition = { trans ->
                    viewModel.setClipTransition(transitionTarget.id, trans)
                },
                onDismiss = { viewModel.dismissTransitionEditor() }
            )
        }

        if (showBeatsDialog) {
            val beatsTarget = selectedClip ?: resolvedTargetClip
            if (beatsTarget != null) {
                val beatsTimeMs by viewModel.playbackEngine.currentTimeMs.collectAsState()
                BeatMarkersDialog(
                    clip = beatsTarget,
                    currentTimeMs = beatsTimeMs,
                    onAddBeatAtPlayhead = { withPulse -> viewModel.addBeatAtPlayheadForSelectedClip(withPulse) },
                    onAutoBeatBpm = { bpm, withPulse -> viewModel.autoGenerateBeatsForSelectedClip(bpm, withPulse) },
                    onRemoveBeatMarker = { relMs -> viewModel.removeBeatMarkerForSelectedClip(relMs) },
                    onSeekToMarker = { absMs -> viewModel.seek(absMs) },
                    onClearBeats = { viewModel.clearBeatsForSelectedClip() },
                    onDismiss = { viewModel.setShowBeatsDialog(false) }
                )
            } else {
                viewModel.setShowBeatsDialog(false)
            }
        }
    }
}

@Composable
private fun ProjectListDialog(
    projects: List<com.example.model.Project>,
    currentProjectId: String,
    onSelectProject: (String) -> Unit,
    onCreateProject: (String, AspectRatio) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = com.example.ui.theme.studioPalette()
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .border(1.dp, palette.border, RoundedCornerShape(16.dp)),
            color = palette.darkBg
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "NovaCut Projects",
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.textPrimary,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(10.dp))

                if (projects.isEmpty()) {
                    Text(
                        text = "No saved projects yet. Create one below to start editing.",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textMuted,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 260.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        projects.forEach { proj ->
                            val isSel = proj.id == currentProjectId
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .border(1.dp, if (isSel) palette.accentPrimary else palette.border, RoundedCornerShape(8.dp))
                                    .clickable { onSelectProject(proj.id) },
                                color = if (isSel) palette.accentPrimary.copy(alpha = 0.2f) else palette.surfaceVariant
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(
                                            text = proj.title,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (isSel) palette.accentPrimary else palette.textPrimary,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "${proj.aspectRatio.ratioText} • ${proj.durationMs / 1000}s • ${proj.tracks.size} Tracks",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = palette.textMuted,
                                            fontSize = 10.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Button(
                    onClick = {
                        onCreateProject(
                            "New Cinematic Edit",
                            com.example.data.StudioSettingsManager.settings.value.defaultAspectRatio
                        )
                    },
                    modifier = Modifier.fillMaxWidth().height(42.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.accentPrimary,
                        contentColor = palette.onAccentPrimary
                    ),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("+ Create New Project", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
