package com.example.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.DeviceMediaScanner
import com.example.data.ProjectRepository
import com.example.data.StudioSettingsManager
import com.example.data.VideoLibraryAdminManager
import com.example.data.VideoLibraryDownloadStore
import com.example.data.local.ProjectEntity
import com.example.data.remote.FirestoreProjectRepository
import com.example.data.remote.FirestoreVideoLibraryRepository
import com.example.engine.AiVideoToolsManager
import com.example.engine.AudioSynthesizerEngine
import com.example.engine.AutoBackgroundRemover
import com.example.engine.CameraTracker
import com.example.engine.KeyframeEvaluator
import com.example.engine.PlaybackEngine
import com.example.engine.RecordedVoiceOver
import com.example.engine.VideoExporter
import com.example.engine.VoiceOverRecorderEngine
import com.example.engine.gpu.HardwareRenderPipeline
import com.example.engine.gpu.PipelineTelemetry
import com.example.engine.gpu.PreviewRenderScale
import com.example.model.AnimatableProperty
import com.example.model.AspectRatio
import com.example.model.BatchExportJob
import com.example.model.ClipBlendMode
import com.example.model.ClipItem
import com.example.model.ClipTransition
import com.example.model.CloudProject
import com.example.model.ColorGradingSettings
import com.example.model.EasingType
import com.example.model.EffectPreset
import com.example.model.EffectType
import com.example.model.ExportPreset
import com.example.model.ExportResolution
import com.example.model.FrameRate
import com.example.model.MarketplaceCategory
import com.example.model.MarketplaceItem
import com.example.model.MaskConfig
import com.example.model.MaskShapeType
import com.example.model.Model3DConfig
import com.example.model.MotionBlurConfig
import com.example.model.MusicTrack
import com.example.model.Project
import com.example.model.ProxyStatus
import com.example.model.ReviewItem
import com.example.model.SpeedRampPoint
import com.example.model.TextConfig
import com.example.model.Track
import com.example.model.TrackType
import com.example.model.TransformState
import com.example.model.VideoEffect
import com.example.model.VideoLibraryCategory
import com.example.model.VideoLibraryClip
import com.example.ui.components.AddLayerTab
import com.example.ui.components.ScopeMode
import com.example.ui.components.computeMagneticSnapTime
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Collections
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max
import kotlin.math.roundToInt

enum class EditorToolTab(val label: String) {
    TIMELINE("Timeline"),
    TRANSFORM("Transform"),
    KEYFRAMES("Keyframe Graph"),
    SPEED("Speed"),
    CAMERA_TRACK("Tracker"),
    COLOR_GRADING("Color Grading"),
    MODEL_3D("3D Studio")
}

enum class ProjectSortMode(val label: String) {
    RECENT("Recently Edited"),
    NAME("Name A-Z"),
    DURATION("Duration")
}

sealed interface CloudSyncState {
    data object LocalOnly : CloudSyncState
    data object Syncing : CloudSyncState
    data class Synced(val count: Int, val lastSyncedAtMs: Long = System.currentTimeMillis()) : CloudSyncState
    data class Error(val message: String) : CloudSyncState
}

class EditorViewModel(
    val repository: ProjectRepository,
    private val firestoreRepository: FirestoreProjectRepository? = null,
    val currentUserId: String? = null,
    val currentUserDisplayName: String? = null,
    val currentUserPhotoUrl: String? = null,
    val aiToolsManager: AiVideoToolsManager = AiVideoToolsManager(),
    private val videoLibraryRepository: FirestoreVideoLibraryRepository? = null
) : ViewModel() {

    val playbackEngine = PlaybackEngine(viewModelScope)
    val audioSynthesizerEngine = AudioSynthesizerEngine(viewModelScope)
    val voiceOverRecorderEngine = VoiceOverRecorderEngine(viewModelScope)
    val renderPipeline = HardwareRenderPipeline()

    val hardwareAccelerationEnabled: StateFlow<Boolean> = renderPipeline.hardwareAccelerationEnabled
    val previewRenderScale: StateFlow<PreviewRenderScale> = renderPipeline.previewRenderScale
    val pipelineTelemetry: StateFlow<PipelineTelemetry> = renderPipeline.telemetry

    val currentProject: StateFlow<Project> = repository.currentProject
    val allProjects: StateFlow<List<Project>> = repository.projects

    // Room Database Flow of saved video projects for the landing view
    val savedProjects: StateFlow<List<ProjectEntity>> = repository.savedProjectEntities
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    private val _initialSeedFinished = MutableStateFlow(false)
    private val _cloudSyncRetryTrigger = MutableStateFlow(0)
    private val uploadedVersionKeys = Collections.synchronizedSet(mutableSetOf<String>())

    // Real-time Firestore listener with two-tier Flow error handling and manual retry trigger
    @OptIn(ExperimentalCoroutinesApi::class)
    val cloudSyncState: StateFlow<CloudSyncState> = if (firestoreRepository != null && currentUserId != null) {
        _cloudSyncRetryTrigger
            .flatMapLatest {
                firestoreRepository.observeCloudProjects(currentUserId)
                    .onEach { cloudProjects ->
                        val userCreatedProjects = cloudProjects.filterNot {
                            it.id in com.example.data.SampleProjects.SEEDED_SAMPLE_IDS
                        }
                        val localToUpload = repository.mergeFromCloud(userCreatedProjects.map { it.toRoomEntity() })
                        if (_initialSeedFinished.value && localToUpload.isNotEmpty()) {
                            viewModelScope.launch {
                                localToUpload.forEach { localProj ->
                                    val key = "${localProj.id}:${localProj.updatedAt}"
                                    if (uploadedVersionKeys.add(key)) {
                                        val res = firestoreRepository.upsertCloudProject(localProj)
                                        if (res.isSuccess) {
                                            repository.markProjectSyncedToCloud(localProj.id, localProj.updatedAt)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    .map<List<CloudProject>, CloudSyncState> { cloudProjects ->
                        val userCount = cloudProjects.count {
                            it.id !in com.example.data.SampleProjects.SEEDED_SAMPLE_IDS
                        }
                        CloudSyncState.Synced(count = userCount)
                    }
                    .catch { error ->
                        val firestoreError = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (firestoreError == null && error is CancellationException) throw error
                        val rootError = firestoreError ?: error
                        Log.w(TAG, "Error observing cloud projects", rootError)
                        emit(CloudSyncState.Error(rootError.localizedMessage ?: "Failed to sync cloud projects"))
                    }
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = CloudSyncState.Syncing
            )
    } else {
        flowOf(CloudSyncState.LocalOnly).stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = CloudSyncState.LocalOnly
        )
    }

    val isCloudVideoLibraryAvailable: Boolean
        get() = videoLibraryRepository != null && currentUserId != null

    private val _videoLibraryLoading = MutableStateFlow(false)
    val videoLibraryLoading: StateFlow<Boolean> = _videoLibraryLoading.asStateFlow()

    private val _videoLibraryError = MutableStateFlow<String?>(null)
    val videoLibraryError: StateFlow<String?> = _videoLibraryError.asStateFlow()

    private val _videoLibraryRetryTrigger = MutableStateFlow(0)
    private val _localVideoLibraryClips = MutableStateFlow<List<VideoLibraryClip>>(emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val videoLibraryClips: StateFlow<List<VideoLibraryClip>> =
        if (videoLibraryRepository != null && currentUserId != null) {
            _videoLibraryRetryTrigger
                .flatMapLatest {
                    _videoLibraryLoading.value = true
                    _videoLibraryError.value = null
                    videoLibraryRepository.observePublicClips()
                        .onEach {
                            _videoLibraryLoading.value = false
                            _videoLibraryError.value = null
                        }
                        .catch { error ->
                            val firestoreError = generateSequence(error) { it.cause }
                                .filterIsInstance<FirebaseFirestoreException>()
                                .firstOrNull()
                            if (firestoreError == null && error is CancellationException) throw error
                            val rootError = firestoreError ?: error
                            Log.w(TAG, "Error observing video library clips", rootError)
                            _videoLibraryLoading.value = false
                            _videoLibraryError.value = rootError.localizedMessage
                                ?: "Failed to load shared video library"
                            emit(emptyList())
                        }
                }
                .stateIn(
                    scope = viewModelScope,
                    started = SharingStarted.WhileSubscribed(5000L),
                    initialValue = emptyList()
                )
        } else {
            _localVideoLibraryClips.asStateFlow()
        }

    private val _localAdminUnlocked = MutableStateFlow(false)
    val videoLibraryAdminUnlocked: StateFlow<Boolean> =
        if (videoLibraryRepository != null && currentUserId != null) {
            videoLibraryRepository.observeIsAdmin(currentUserId)
                .stateIn(
                    scope = viewModelScope,
                    started = SharingStarted.WhileSubscribed(5000L),
                    initialValue = false
                )
        } else {
            _localAdminUnlocked.asStateFlow()
        }

    private val _downloadingClipProgress = MutableStateFlow<Map<String, Float>>(emptyMap())
    val downloadingClipProgress: StateFlow<Map<String, Float>> = _downloadingClipProgress.asStateFlow()

    private val _downloadedClipUris = MutableStateFlow<Map<String, String>>(emptyMap())
    val downloadedClipUris: StateFlow<Map<String, String>> = _downloadedClipUris.asStateFlow()

    private val _isVideoLibraryBusy = MutableStateFlow(false)
    val isVideoLibraryBusy: StateFlow<Boolean> = _isVideoLibraryBusy.asStateFlow()

    // Landing View search & sorting state
    private val _projectSearchQuery = MutableStateFlow("")
    val projectSearchQuery: StateFlow<String> = _projectSearchQuery.asStateFlow()

    private val _projectSortMode = MutableStateFlow(ProjectSortMode.RECENT)
    val projectSortMode: StateFlow<ProjectSortMode> = _projectSortMode.asStateFlow()

    val filteredProjects: StateFlow<List<ProjectEntity>> = combine(
        savedProjects,
        _projectSearchQuery,
        _projectSortMode
    ) { list, query, sort ->
        val filtered = if (query.isBlank()) {
            list
        } else {
            list.filter { it.title.contains(query, ignoreCase = true) }
        }
        when (sort) {
            ProjectSortMode.RECENT -> filtered.sortedByDescending { it.updatedAt }
            ProjectSortMode.NAME -> filtered.sortedBy { it.title.lowercase() }
            ProjectSortMode.DURATION -> filtered.sortedByDescending { it.durationMs }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val marketplaceItems: StateFlow<List<MarketplaceItem>> = repository.marketplaceItems
    val musicTracks: StateFlow<List<MusicTrack>> = repository.musicTracks

    private val _selectedClipId = MutableStateFlow<String?>(null)
    val selectedClipId: StateFlow<String?> = _selectedClipId.asStateFlow()

    private val _activeToolTab = MutableStateFlow(EditorToolTab.TIMELINE)
    val activeToolTab: StateFlow<EditorToolTab> = _activeToolTab.asStateFlow()

    private val _activeProperty = MutableStateFlow(AnimatableProperty.SCALE)
    val activeProperty: StateFlow<AnimatableProperty> = _activeProperty.asStateFlow()

    private val _showScopes = MutableStateFlow(false)
    val showScopes: StateFlow<Boolean> = _showScopes.asStateFlow()

    private val _selectedScope = MutableStateFlow(ScopeMode.WAVEFORM)
    val selectedScope: StateFlow<ScopeMode> = _selectedScope.asStateFlow()

    private val _showExportDialog = MutableStateFlow(false)
    val showExportDialog: StateFlow<Boolean> = _showExportDialog.asStateFlow()

    private val _showAddLayerDialog = MutableStateFlow(false)
    val showAddLayerDialog: StateFlow<Boolean> = _showAddLayerDialog.asStateFlow()

    private val _initialAddLayerTab = MutableStateFlow(AddLayerTab.MEDIA)
    val initialAddLayerTab: StateFlow<AddLayerTab> = _initialAddLayerTab.asStateFlow()

    private val _replacingClipId = MutableStateFlow<String?>(null)
    val replacingClipId: StateFlow<String?> = _replacingClipId.asStateFlow()

    private val _showProjectPicker = MutableStateFlow(false)
    val showProjectPicker: StateFlow<Boolean> = _showProjectPicker.asStateFlow()

    // Marketplace & Music Library sheets
    private val _showMarketplaceSheet = MutableStateFlow(false)
    val showMarketplaceSheet: StateFlow<Boolean> = _showMarketplaceSheet.asStateFlow()

    private val _showMusicLibrarySheet = MutableStateFlow(false)
    val showMusicLibrarySheet: StateFlow<Boolean> = _showMusicLibrarySheet.asStateFlow()

    // Voice-over Sheet State
    private val _showVoiceOverSheet = MutableStateFlow(false)
    val showVoiceOverSheet: StateFlow<Boolean> = _showVoiceOverSheet.asStateFlow()

    // Bottom Editing Dock & FX Browser Sheet/Dialog States
    private val _showLibraryHubSheet = MutableStateFlow(false)
    val showLibraryHubSheet: StateFlow<Boolean> = _showLibraryHubSheet.asStateFlow()

    private val _showEffectLibrarySheet = MutableStateFlow(false)
    val showEffectLibrarySheet: StateFlow<Boolean> = _showEffectLibrarySheet.asStateFlow()

    private val _initialEffectCategory = MutableStateFlow("All")
    val initialEffectCategory: StateFlow<String> = _initialEffectCategory.asStateFlow()

    private val _showVolumeDialog = MutableStateFlow(false)
    val showVolumeDialog: StateFlow<Boolean> = _showVolumeDialog.asStateFlow()

    private val _showAnimationsDialog = MutableStateFlow(false)
    val showAnimationsDialog: StateFlow<Boolean> = _showAnimationsDialog.asStateFlow()

    private val _showBeatsDialog = MutableStateFlow(false)
    val showBeatsDialog: StateFlow<Boolean> = _showBeatsDialog.asStateFlow()

    private val _favoriteEffectIds = MutableStateFlow<Set<String>>(emptySet())
    val favoriteEffectIds: StateFlow<Set<String>> = _favoriteEffectIds.asStateFlow()

    private val _showLayoutDialog = MutableStateFlow(false)
    val showLayoutDialog: StateFlow<Boolean> = _showLayoutDialog.asStateFlow()

    private val _showSplitPartsDialog = MutableStateFlow(false)
    val showSplitPartsDialog: StateFlow<Boolean> = _showSplitPartsDialog.asStateFlow()

    private val _showUpscaleDialog = MutableStateFlow(false)
    val showUpscaleDialog: StateFlow<Boolean> = _showUpscaleDialog.asStateFlow()

    // AI Studio Modal State
    private val _showAiStudioModal = MutableStateFlow(false)
    val showAiStudioModal: StateFlow<Boolean> = _showAiStudioModal.asStateFlow()

    private val _aiStudioInitialTab = MutableStateFlow(0)
    val aiStudioInitialTab: StateFlow<Int> = _aiStudioInitialTab.asStateFlow()

    private val _isAiProcessing = MutableStateFlow(false)
    val isAiProcessing: StateFlow<Boolean> = _isAiProcessing.asStateFlow()

    private val _aiStatusMessage = MutableStateFlow<String?>(null)
    val aiStatusMessage: StateFlow<String?> = _aiStatusMessage.asStateFlow()

    private val _aiSuccessFeedback = MutableStateFlow<String?>(null)
    val aiSuccessFeedback: StateFlow<String?> = _aiSuccessFeedback.asStateFlow()

    // Global Undo & Redo Action Stack State
    val canUndo: StateFlow<Boolean> = repository.canUndo
    val canRedo: StateFlow<Boolean> = repository.canRedo
    val lastUndoDescription: StateFlow<String?> = repository.lastUndoDescription
    val lastRedoDescription: StateFlow<String?> = repository.lastRedoDescription

    private val _undoToastMessage = MutableStateFlow<String?>(null)
    val undoToastMessage: StateFlow<String?> = _undoToastMessage.asStateFlow()

    private val _isCameraTracking = MutableStateFlow(false)
    val isCameraTracking: StateFlow<Boolean> = _isCameraTracking.asStateFlow()

    private val _cameraTrackingStatus = MutableStateFlow<String?>(null)
    val cameraTrackingStatus: StateFlow<String?> = _cameraTrackingStatus.asStateFlow()

    // Pro Timeline & Editing Feature States
    private val _isMagneticSnapEnabled = MutableStateFlow(StudioSettingsManager.settings.value.defaultMagneticSnap)
    val isMagneticSnapEnabled: StateFlow<Boolean> = _isMagneticSnapEnabled.asStateFlow()

    private val _ramPreviewEnabled = MutableStateFlow(false)
    val ramPreviewEnabled: StateFlow<Boolean> = _ramPreviewEnabled.asStateFlow()

    private val _ramCacheProgress = MutableStateFlow(0f)
    val ramCacheProgress: StateFlow<Float> = _ramCacheProgress.asStateFlow()

    private var ramCacheJob: Job? = null
    private val cachedRamTransforms = ConcurrentHashMap<Long, Map<String, TransformState>>()

    private val _useProxies = MutableStateFlow(StudioSettingsManager.settings.value.defaultUseProxies)
    val useProxies: StateFlow<Boolean> = _useProxies.asStateFlow()

    private val _transitionEditingClipId = MutableStateFlow<String?>(null)
    val transitionEditingClipId: StateFlow<String?> = _transitionEditingClipId.asStateFlow()

    private val _exportPresets = MutableStateFlow(
        listOf(
            ExportPreset("ig_reels", "Reels 1080p", ExportResolution.FHD_1080P, FrameRate.FPS_60, 16f, isBuiltIn = true),
            ExportPreset("yt_standard", "YouTube HD", ExportResolution.FHD_1080P, FrameRate.FPS_30, 12f, isBuiltIn = true),
            ExportPreset("cinema_4k", "Cinema 4K", ExportResolution.UHD_4K, FrameRate.FPS_24, 35f, isBuiltIn = true)
        )
    )
    val exportPresets: StateFlow<List<ExportPreset>> = _exportPresets.asStateFlow()

    private val _batchExportQueue = MutableStateFlow<List<BatchExportJob>>(emptyList())
    val batchExportQueue: StateFlow<List<BatchExportJob>> = _batchExportQueue.asStateFlow()

    private val _isBatchExporting = MutableStateFlow(false)
    val isBatchExporting: StateFlow<Boolean> = _isBatchExporting.asStateFlow()

    init {
        val studioDefaults = StudioSettingsManager.settings.value
        renderPipeline.setHardwareAccelerationEnabled(studioDefaults.defaultHardwareAcceleration)
        renderPipeline.setPreviewRenderScale(studioDefaults.defaultPreviewScale)
        playbackEngine.setDuration(currentProject.value.durationMs)
        if (firestoreRepository != null && currentUserId != null) {
            viewModelScope.launch {
                firestoreRepository.ensureUserProfile(
                    displayName = currentUserDisplayName ?: "NovaCut Creator",
                    photoUrl = currentUserPhotoUrl
                )
                com.example.data.SampleProjects.SEEDED_SAMPLE_IDS.forEach { sampleId ->
                    firestoreRepository.deleteCloudProject(sampleId)
                }
                _initialSeedFinished.value = true

                val initialCloud = firestoreRepository.getCloudProjects(currentUserId).getOrNull()
                    ?.filterNot { it.id in com.example.data.SampleProjects.SEEDED_SAMPLE_IDS }
                    ?.map { it.toRoomEntity() }
                if (initialCloud != null) {
                    val toUpload = repository.mergeFromCloud(initialCloud)
                    toUpload.forEach { localProj ->
                        val key = "${localProj.id}:${localProj.updatedAt}"
                        if (uploadedVersionKeys.add(key)) {
                            val res = firestoreRepository.upsertCloudProject(localProj)
                            if (res.isSuccess) {
                                repository.markProjectSyncedToCloud(localProj.id, localProj.updatedAt)
                            }
                        }
                    }
                }
            }
            @OptIn(FlowPreview::class)
            viewModelScope.launch {
                repository.currentProject
                    .drop(1)
                    .debounce(700L)
                    .collect { proj ->
                        if (proj.id != "__empty_draft__") {
                            val key = "${proj.id}:${proj.updatedAt}"
                            if (uploadedVersionKeys.add(key)) {
                                val res = firestoreRepository.upsertCloudProject(proj)
                                if (res.isSuccess) {
                                    repository.markProjectSyncedToCloud(proj.id, proj.updatedAt)
                                }
                            }
                        }
                    }
            }
        } else {
            _initialSeedFinished.value = true
        }
    }

    private fun syncCurrentProjectToCloud() {
        val repo = firestoreRepository ?: return
        val proj = currentProject.value
        if (proj.id == "__empty_draft__") return
        val key = "${proj.id}:${proj.updatedAt}"
        uploadedVersionKeys.add(key)
        viewModelScope.launch {
            val res = repo.upsertCloudProject(proj)
            if (res.isSuccess) {
                repository.markProjectSyncedToCloud(proj.id, proj.updatedAt)
            }
        }
    }

    fun retryCloudSync() {
        val repo = firestoreRepository ?: return
        viewModelScope.launch {
            repo.ensureUserProfile(
                displayName = currentUserDisplayName ?: "NovaCut Creator",
                photoUrl = currentUserPhotoUrl
            )
            val cur = currentProject.value
            if (cur.id != "__empty_draft__") {
                repo.upsertCloudProject(cur)
            }
            _cloudSyncRetryTrigger.value += 1
        }
    }

    // --- LANDING VIEW ACTIONS ---
    fun setProjectSearchQuery(query: String) {
        _projectSearchQuery.value = query
    }

    fun setProjectSortMode(mode: ProjectSortMode) {
        _projectSortMode.value = mode
    }

    fun renameProject(projectId: String, newTitle: String) {
        repository.renameProject(projectId, newTitle)
        firestoreRepository?.let { repo ->
            viewModelScope.launch {
                repo.renameCloudProject(projectId, newTitle)
            }
        }
    }

    fun deleteProject(projectId: String) {
        repository.deleteProject(projectId)
        firestoreRepository?.let { repo ->
            viewModelScope.launch {
                repo.deleteCloudProject(projectId)
            }
        }
    }

    fun duplicateProject(projectId: String) {
        repository.duplicateProject(projectId)
        syncCurrentProjectToCloud()
    }

    fun selectProject(projectId: String) {
        playbackEngine.pause()
        audioSynthesizerEngine.stop()
        repository.selectProject(projectId)
        val proj = repository.currentProject.value
        playbackEngine.setDuration(proj.durationMs)
        playbackEngine.seek(0L)
        _selectedClipId.value = proj.tracks.firstOrNull()?.clips?.firstOrNull()?.id
        _showProjectPicker.value = false
    }

    fun createProject(
        title: String,
        ratio: AspectRatio = StudioSettingsManager.settings.value.defaultAspectRatio,
        frameRate: FrameRate = StudioSettingsManager.settings.value.defaultFrameRate,
        resolution: ExportResolution = StudioSettingsManager.settings.value.defaultExportResolution
    ) {
        val newProj = Project(
            title = title,
            aspectRatio = ratio,
            frameRate = frameRate,
            resolution = resolution,
            durationMs = 10_000L,
            tracks = listOf(
                Track(
                    name = "Main Video",
                    type = TrackType.MAIN_VIDEO,
                    clips = emptyList()
                )
            )
        )
        repository.createNewProject(newProj)
        selectProject(newProj.id)
        syncCurrentProjectToCloud()
    }

    fun createProjectFromTemplate(
        templateKey: String,
        title: String,
        ratio: AspectRatio,
        frameRate: FrameRate,
        resolution: ExportResolution
    ) {
        val mainTrackId = "track_main_${UUID.randomUUID().toString().take(4)}"
        val overlayTrackId = "track_overlay_${UUID.randomUUID().toString().take(4)}"
        val textTrackId = "track_text_${UUID.randomUUID().toString().take(4)}"
        val fxTrackId = "track_fx_${UUID.randomUUID().toString().take(4)}"

        val tracks = mutableListOf<Track>()
        when (templateKey) {
            "monochrome_noir" -> {
                tracks += Track(
                    id = mainTrackId,
                    name = "Main Video",
                    type = TrackType.MAIN_VIDEO,
                    clips = listOf(
                        ClipItem(
                            trackId = mainTrackId,
                            title = "Noir Film Matte",
                            type = com.example.model.ClipType.COLOR_BG,
                            colorHex = 0xFF141414,
                            startTimeMs = 0L,
                            durationMs = 6000L,
                            colorGrading = ColorGradingSettings(contrast = 1.35f, saturation = 0.0f)
                        )
                    )
                )
                tracks += Track(
                    id = textTrackId,
                    name = "Text & Stickers",
                    type = TrackType.TEXT_STICKER,
                    clips = listOf(
                        ClipItem(
                            trackId = textTrackId,
                            title = "NOIR TITLE",
                            type = com.example.model.ClipType.TEXT,
                            colorHex = 0xFFFFFFFF,
                            startTimeMs = 400L,
                            durationMs = 4800L,
                            textConfig = TextConfig(
                                text = "MONOCHROME",
                                fontSizeSp = 34f,
                                textColor = 0xFFFFFFFF,
                                isBold = true,
                                letterSpacing = 4f
                            )
                        )
                    )
                )
            }
            "animated_intro" -> {
                val plasmaPreset = com.example.data.EffectCatalog.allPresets.firstOrNull {
                    it.category == "Animated Backgrounds"
                }
                val bgEffects = if (plasmaPreset != null) {
                    listOf(
                        VideoEffect(
                            type = plasmaPreset.kernel.toLegacyEffectType(),
                            isEnabled = true,
                            intensity = plasmaPreset.defaultIntensity,
                            speed = plasmaPreset.defaultSpeed,
                            presetId = plasmaPreset.id,
                            customName = plasmaPreset.name,
                            category = plasmaPreset.category,
                            kernel = plasmaPreset.kernel,
                            colorHex = plasmaPreset.defaultColorHex,
                            paramA = plasmaPreset.defaultParamA,
                            paramB = plasmaPreset.defaultParamB,
                            paramALabel = plasmaPreset.paramALabel,
                            paramBLabel = plasmaPreset.paramBLabel,
                            paramC = plasmaPreset.defaultParamC,
                            paramCLabel = plasmaPreset.paramCLabel,
                            secondaryColorHex = plasmaPreset.defaultSecondaryColorHex,
                            supportsSecondaryColor = plasmaPreset.supportsSecondaryColor,
                            variantEnabled = plasmaPreset.defaultVariantEnabled,
                            variantLabel = plasmaPreset.variantLabel
                        )
                    )
                } else emptyList()
                tracks += Track(
                    id = mainTrackId,
                    name = "Main Video",
                    type = TrackType.MAIN_VIDEO,
                    clips = listOf(
                        ClipItem(
                            trackId = mainTrackId,
                            title = "Aurora Opener",
                            type = com.example.model.ClipType.COLOR_BG,
                            colorHex = 0xFF101824,
                            startTimeMs = 0L,
                            durationMs = 6000L,
                            effects = bgEffects
                        )
                    )
                )
                tracks += Track(
                    id = textTrackId,
                    name = "Text & Stickers",
                    type = TrackType.TEXT_STICKER,
                    clips = listOf(
                        ClipItem(
                            trackId = textTrackId,
                            title = "Intro Headline",
                            type = com.example.model.ClipType.TEXT,
                            colorHex = 0xFFFFFFFF,
                            startTimeMs = 300L,
                            durationMs = 5000L,
                            textConfig = TextConfig(
                                text = "STUDIO REEL",
                                fontSizeSp = 32f,
                                textColor = 0xFFFFFFFF,
                                isBold = true
                            )
                        )
                    )
                )
            }
            "camera_rig" -> {
                val nullId = "clip_null_${UUID.randomUUID().toString().take(6)}"
                tracks += Track(
                    id = mainTrackId,
                    name = "Main Video",
                    type = TrackType.MAIN_VIDEO,
                    clips = listOf(
                        ClipItem(
                            trackId = mainTrackId,
                            title = "Scene Backdrop",
                            type = com.example.model.ClipType.COLOR_BG,
                            colorHex = 0xFF1B2330,
                            startTimeMs = 0L,
                            durationMs = 7000L,
                            parentClipId = nullId
                        )
                    )
                )
                tracks += Track(
                    id = overlayTrackId,
                    name = "Overlay Layers",
                    type = TrackType.OVERLAY,
                    clips = listOf(
                        ClipItem(
                            id = nullId,
                            trackId = overlayTrackId,
                            title = "Master Null Rig",
                            type = com.example.model.ClipType.NULL_OBJECT,
                            colorHex = 0xFF00E5FF,
                            startTimeMs = 0L,
                            durationMs = 7000L,
                            nullConfig = com.example.model.NullConfig()
                        )
                    )
                )
                tracks += Track(
                    id = fxTrackId,
                    name = "Effects & Filters",
                    type = TrackType.EFFECTS,
                    clips = listOf(
                        ClipItem(
                            trackId = fxTrackId,
                            title = "Cinema Push Camera",
                            type = com.example.model.ClipType.CAMERA,
                            colorHex = 0xFF38BDF8,
                            startTimeMs = 0L,
                            durationMs = 7000L,
                            cameraConfig = com.example.model.CameraConfig(
                                motionPreset = com.example.model.CameraMotionPreset.PUSH_IN,
                                vignette = 0.25f
                            )
                        )
                    )
                )
            }
            "beat_sync" -> {
                tracks += Track(
                    id = mainTrackId,
                    name = "Main Video",
                    type = TrackType.MAIN_VIDEO,
                    clips = listOf(
                        ClipItem(
                            trackId = mainTrackId,
                            title = "Beat Canvas",
                            type = com.example.model.ClipType.COLOR_BG,
                            colorHex = 0xFF1E1E28,
                            startTimeMs = 0L,
                            durationMs = 6000L
                        )
                    )
                )
                tracks += Track(
                    id = textTrackId,
                    name = "Text & Stickers",
                    type = TrackType.TEXT_STICKER,
                    clips = listOf(
                        ClipItem(
                            trackId = textTrackId,
                            title = "Beat Badge",
                            type = com.example.model.ClipType.STICKER,
                            colorHex = 0xFFFFB020,
                            startTimeMs = 0L,
                            durationMs = 6000L,
                            stickerConfig = com.example.model.StickerConfig(
                                type = com.example.model.StickerType.STAR_AWARD,
                                primaryColorHex = 0xFFFFB020,
                                accentColorHex = 0xFF111827,
                                badgeText = "DROP"
                            )
                        )
                    )
                )
            }
            else -> {
                tracks += Track(
                    id = mainTrackId,
                    name = "Main Video",
                    type = TrackType.MAIN_VIDEO,
                    clips = emptyList()
                )
            }
        }

        val newProj = Project(
            title = title,
            aspectRatio = ratio,
            frameRate = frameRate,
            resolution = resolution,
            durationMs = 10_000L,
            tracks = tracks
        )
        repository.createNewProject(newProj)
        selectProject(newProj.id)
        syncCurrentProjectToCloud()
    }

    fun setToolTab(tab: EditorToolTab) {
        _activeToolTab.value = tab
    }

    fun selectClip(clipId: String?) {
        _selectedClipId.value = clipId
    }

    fun setActiveProperty(prop: AnimatableProperty) {
        _activeProperty.value = prop
    }

    fun toggleScopes() {
        _showScopes.value = !_showScopes.value
    }

    fun setScopeMode(mode: ScopeMode) {
        _selectedScope.value = mode
    }

    fun setShowExport(show: Boolean) {
        _showExportDialog.value = show
    }

    fun setShowAddLayer(show: Boolean) {
        if (!show) {
            _initialAddLayerTab.value = AddLayerTab.MEDIA
            _replacingClipId.value = null
        }
        _showAddLayerDialog.value = show
    }

    fun openAddLayerOnTab(tab: AddLayerTab) {
        _replacingClipId.value = null
        _initialAddLayerTab.value = tab
        _showAddLayerDialog.value = true
    }

    fun openReplaceClipPicker() {
        val clipId = resolveTargetClipId()
        if (clipId == null) {
            _undoToastMessage.value = "Select a clip first to replace"
            return
        }
        val target = currentProject.value.findClip(clipId)
        _replacingClipId.value = clipId
        _initialAddLayerTab.value = when (target?.type) {
            com.example.model.ClipType.AUDIO -> AddLayerTab.AUDIO
            com.example.model.ClipType.SHAPE -> AddLayerTab.SHAPE
            else -> AddLayerTab.MEDIA
        }
        _showAddLayerDialog.value = true
    }

    fun onAddLayerClipConfirmed(clip: ClipItem) {
        onAddLayerClipsConfirmed(listOf(clip))
    }

    fun onAddLayerClipsConfirmed(clips: List<ClipItem>) {
        if (clips.isEmpty()) {
            setShowAddLayer(false)
            return
        }
        val replaceTargetId = _replacingClipId.value
        if (replaceTargetId != null) {
            val first = clips.first()
            repository.replaceClipContent(replaceTargetId, first)
            _replacingClipId.value = null
            clips.drop(1).forEach { extra ->
                repository.addClipToTrack(extra.trackId, extra)
            }
            playbackEngine.setDuration(currentProject.value.durationMs)
            _undoToastMessage.value = "Replaced clip with '${first.title}'"
            syncCurrentProjectToCloud()
        } else {
            clips.forEach { clip ->
                repository.addClipToTrack(clip.trackId, clip)
                if (clip.type != com.example.model.ClipType.AUDIO) {
                    _selectedClipId.value = clip.id
                }
                when (clip.type) {
                    com.example.model.ClipType.MODEL_3D -> _activeToolTab.value = EditorToolTab.MODEL_3D
                    com.example.model.ClipType.NULL_OBJECT,
                    com.example.model.ClipType.CAMERA,
                    com.example.model.ClipType.LIGHT -> _activeToolTab.value = EditorToolTab.TIMELINE
                    else -> Unit
                }
            }
            playbackEngine.setDuration(currentProject.value.durationMs)
            _undoToastMessage.value = if (clips.size == 1) {
                "Imported '${clips.first().title}'"
            } else {
                "Imported ${clips.size} clips"
            }
            syncCurrentProjectToCloud()
        }
        setShowAddLayer(false)
    }

    fun setShowProjectPicker(show: Boolean) {
        _showProjectPicker.value = show
    }

    fun setShowMarketplace(show: Boolean) {
        _showMarketplaceSheet.value = show
    }

    fun setShowMusicLibrary(show: Boolean) {
        _showMusicLibrarySheet.value = show
        if (!show) {
            audioSynthesizerEngine.stop()
        }
    }

    fun setShowEffectLibrary(show: Boolean) {
        if (!show) {
            _initialEffectCategory.value = "All"
        }
        _showEffectLibrarySheet.value = show
    }

    fun openEffectLibraryCategory(category: String = "All") {
        _initialEffectCategory.value = category
        _showEffectLibrarySheet.value = true
    }

    fun setShowVolumeDialog(show: Boolean) {
        _showVolumeDialog.value = show
    }

    fun setShowAnimationsDialog(show: Boolean) {
        _showAnimationsDialog.value = show
    }

    fun setShowBeatsDialog(show: Boolean) {
        _showBeatsDialog.value = show
    }

    fun toggleFavoriteEffect(presetId: String) {
        val cur = _favoriteEffectIds.value
        _favoriteEffectIds.value = if (cur.contains(presetId)) cur - presetId else cur + presetId
    }

    // --- GLOBAL UNDO & REDO ACTIONS ---
    fun undo() {
        val desc = repository.undo()
        if (desc != null) {
            playbackEngine.setDuration(currentProject.value.durationMs)
            _undoToastMessage.value = "Undone: $desc"
            syncCurrentProjectToCloud()
        }
    }

    fun redo() {
        val desc = repository.redo()
        if (desc != null) {
            playbackEngine.setDuration(currentProject.value.durationMs)
            _undoToastMessage.value = "Redone: $desc"
            syncCurrentProjectToCloud()
        }
    }

    fun clearUndoToast() {
        _undoToastMessage.value = null
    }

    fun togglePlay() {
        var maxFps = currentProject.value.frameRate.fps
        currentProject.value.tracks.forEach { track ->
            track.clips.forEach { clip ->
                clip.mediaUri?.let { uri ->
                    val clipFps = kotlin.math.round(com.example.engine.gpu.GpuTexturePool.getCachedClipMaxFps(uri)).toInt()
                    if (clipFps > maxFps) maxFps = clipFps
                }
            }
        }
        playbackEngine.setTargetFps(maxFps.coerceIn(24, 120))
        playbackEngine.togglePlay()
    }

    fun seek(timeMs: Long) {
        playbackEngine.seek(timeMs)
    }

    fun stepFrame(forward: Boolean) {
        var maxFps = currentProject.value.frameRate.fps
        currentProject.value.tracks.forEach { track ->
            track.clips.forEach { clip ->
                clip.mediaUri?.let { uri ->
                    val clipFps = kotlin.math.round(com.example.engine.gpu.GpuTexturePool.getCachedClipMaxFps(uri)).toInt()
                    if (clipFps > maxFps) maxFps = clipFps
                }
            }
        }
        playbackEngine.stepFrame(forward, maxFps.coerceIn(24, 120))
    }

    fun splitClip(clipId: String, splitTimeMs: Long) {
        repository.splitClipAtPlayhead(clipId, splitTimeMs)
        syncCurrentProjectToCloud()
    }

    fun duplicateClip(clipId: String) {
        repository.duplicateClip(clipId)
        syncCurrentProjectToCloud()
    }

    fun deleteClip(clipId: String) {
        repository.deleteClip(clipId)
        if (_selectedClipId.value == clipId) {
            _selectedClipId.value = null
        }
        syncCurrentProjectToCloud()
    }

    fun toggleKeyframeOnSelectedClip() {
        toggleKeyframeForProperty(_activeProperty.value)
    }

    fun toggleKeyframeForProperty(prop: AnimatableProperty) {
        val clipId = resolveTargetClipId() ?: return
        _selectedClipId.value = clipId
        _activeProperty.value = prop
        val clip = currentProject.value.findClip(clipId) ?: return
        val curTime = playbackEngine.currentTimeMs.value

        val curVal = KeyframeEvaluator.evaluateProperty(clip, prop, curTime)
        val wasPresent = clip.hasKeyframeAt(prop, curTime)
        repository.toggleKeyframe(clipId, prop, curTime, curVal)
        _undoToastMessage.value = if (wasPresent) {
            "Removed ${prop.displayName} keyframe"
        } else {
            "Added ${prop.displayName} keyframe"
        }
        syncCurrentProjectToCloud()
    }

    fun jumpToAdjacentKeyframe(next: Boolean) {
        val clipId = resolveTargetClipId() ?: return
        val clip = currentProject.value.findClip(clipId) ?: return
        val prop = _activeProperty.value
        val keyframes = clip.keyframeTracks[prop]?.keyframes?.sortedBy { it.timeMs }.orEmpty()
        if (keyframes.isEmpty()) return

        val relTime = playbackEngine.currentTimeMs.value - clip.startTimeMs
        val targetKf = if (next) {
            keyframes.firstOrNull { it.timeMs > relTime + 40L } ?: keyframes.last()
        } else {
            keyframes.lastOrNull { it.timeMs < relTime - 40L } ?: keyframes.first()
        }
        playbackEngine.pause()
        playbackEngine.seek(clip.startTimeMs + targetKf.timeMs)
    }

    fun clearKeyframesForProperty(property: AnimatableProperty) {
        val clipId = resolveTargetClipId() ?: return
        repository.clearKeyframesForProperty(clipId, property)
        _undoToastMessage.value = "Cleared ${property.displayName} keyframes"
        syncCurrentProjectToCloud()
    }

    fun deleteKeyframe(property: AnimatableProperty, keyframeId: String) {
        val clipId = resolveTargetClipId() ?: return
        repository.deleteKeyframe(clipId, property, keyframeId)
        _undoToastMessage.value = "Removed ${property.displayName} keyframe"
        syncCurrentProjectToCloud()
    }

    fun deleteKeyframeAtPlayhead(property: AnimatableProperty) {
        val clipId = resolveTargetClipId() ?: return
        repository.deleteKeyframeAtTime(clipId, property, playbackEngine.currentTimeMs.value)
        _undoToastMessage.value = "Removed ${property.displayName} keyframe"
        syncCurrentProjectToCloud()
    }

    fun updateKeyframeEasing(property: AnimatableProperty, keyframeId: String, easing: EasingType) {
        val clipId = resolveTargetClipId() ?: return
        repository.updateKeyframeEasing(clipId, property, keyframeId, easing)
        syncCurrentProjectToCloud()
    }

    fun toggleMoveKeyframe() {
        val clipId = resolveTargetClipId() ?: return
        _selectedClipId.value = clipId
        _activeProperty.value = AnimatableProperty.POSITION_X
        val clip = currentProject.value.findClip(clipId) ?: return
        val curTime = playbackEngine.currentTimeMs.value
        val curX = KeyframeEvaluator.evaluateProperty(clip, AnimatableProperty.POSITION_X, curTime)
        val curY = KeyframeEvaluator.evaluateProperty(clip, AnimatableProperty.POSITION_Y, curTime)
        val added = repository.toggleMoveKeyframe(clipId, curTime, curX, curY)
        _undoToastMessage.value = if (added) "Added Move keyframe" else "Removed Move keyframe"
        syncCurrentProjectToCloud()
    }

    fun deleteMoveKeyframeAtPlayhead() {
        val clipId = resolveTargetClipId() ?: return
        repository.deleteMoveKeyframeAtTime(clipId, playbackEngine.currentTimeMs.value)
        _undoToastMessage.value = "Removed Move keyframe"
        syncCurrentProjectToCloud()
    }

    fun clearMoveKeyframes() {
        val clipId = resolveTargetClipId() ?: return
        repository.clearMoveKeyframes(clipId)
        _undoToastMessage.value = "Cleared Move keyframes"
        syncCurrentProjectToCloud()
    }

    fun setMovePosition(posX: Float, posY: Float, posZ: Float? = null) {
        val clipId = resolveTargetClipId() ?: return
        _selectedClipId.value = clipId
        repository.setMoveValues(clipId, playbackEngine.currentTimeMs.value, posX, posY, posZ)
    }

    fun adjustMoveDelta(deltaX: Float, deltaY: Float, deltaZ: Float? = null) {
        val clipId = resolveTargetClipId() ?: return
        _selectedClipId.value = clipId
        repository.adjustMoveDelta(clipId, playbackEngine.currentTimeMs.value, deltaX, deltaY, deltaZ)
    }

    fun setRotationValue(degrees: Float) {
        val clipId = resolveTargetClipId() ?: return
        _selectedClipId.value = clipId
        repository.setKeyframeValue(
            clipId = clipId,
            property = AnimatableProperty.ROTATION,
            playheadTimeMs = playbackEngine.currentTimeMs.value,
            newValue = degrees,
            autoCreateIfTrackExists = true
        )
    }

    fun adjustRotationDelta(deltaDegrees: Float) {
        val clipId = resolveTargetClipId() ?: return
        _selectedClipId.value = clipId
        repository.adjustRotationDelta(clipId, playbackEngine.currentTimeMs.value, deltaDegrees)
    }

    fun setScaleValues(scaleX: Float, scaleY: Float) {
        val clipId = resolveTargetClipId() ?: return
        _selectedClipId.value = clipId
        repository.setScaleValues(clipId, playbackEngine.currentTimeMs.value, scaleX, scaleY)
    }

    fun adjustScaleFactor(factorX: Float, factorY: Float, linked: Boolean) {
        val clipId = resolveTargetClipId() ?: return
        _selectedClipId.value = clipId
        repository.adjustScaleFactor(clipId, playbackEngine.currentTimeMs.value, factorX, factorY, linked)
    }

    fun setSkewValues(skewX: Float, skewY: Float) {
        val clipId = resolveTargetClipId() ?: return
        _selectedClipId.value = clipId
        repository.setSkewValues(clipId, playbackEngine.currentTimeMs.value, skewX, skewY)
    }

    fun adjustSkewDelta(deltaSkewX: Float, deltaSkewY: Float) {
        val clipId = resolveTargetClipId() ?: return
        _selectedClipId.value = clipId
        repository.adjustSkewDelta(clipId, playbackEngine.currentTimeMs.value, deltaSkewX, deltaSkewY)
    }

    fun toggleTransformPadKeyframe(mode: com.example.ui.components.TransformPadMode) {
        val clipId = resolveTargetClipId() ?: return
        _selectedClipId.value = clipId
        val clip = currentProject.value.findClip(clipId) ?: return
        val curTime = playbackEngine.currentTimeMs.value
        val eval = KeyframeEvaluator.evaluateClipTransform(clip, curTime)
        when (mode) {
            com.example.ui.components.TransformPadMode.MOVE -> {
                _activeProperty.value = AnimatableProperty.POSITION_X
                val added = repository.toggleMoveKeyframe(clipId, curTime, eval.positionX, eval.positionY)
                if (kotlin.math.abs(eval.positionZ) > 0.01f || clip.hasKeyframeAt(AnimatableProperty.POSITION_Z, curTime)) {
                    repository.toggleKeyframe(clipId, AnimatableProperty.POSITION_Z, curTime, eval.positionZ)
                }
                _undoToastMessage.value = if (added) "Added Move keyframe" else "Removed Move keyframe"
                syncCurrentProjectToCloud()
            }
            com.example.ui.components.TransformPadMode.ROTATE -> toggleKeyframeForProperty(AnimatableProperty.ROTATION)
            com.example.ui.components.TransformPadMode.SCALE -> {
                _activeProperty.value = AnimatableProperty.SCALE
                val wasPresent = clip.hasKeyframeAt(AnimatableProperty.SCALE, curTime) ||
                    clip.hasKeyframeAt(AnimatableProperty.SCALE_Y, curTime)
                repository.toggleKeyframe(clipId, AnimatableProperty.SCALE, curTime, eval.scaleX)
                if (kotlin.math.abs(eval.scaleY - eval.scaleX) > 0.005f || clip.hasKeyframeAt(AnimatableProperty.SCALE_Y, curTime)) {
                    repository.toggleKeyframe(clipId, AnimatableProperty.SCALE_Y, curTime, eval.scaleY)
                }
                _undoToastMessage.value = if (wasPresent) "Removed Scale keyframe" else "Added Scale keyframe"
                syncCurrentProjectToCloud()
            }
            com.example.ui.components.TransformPadMode.SKEW -> {
                _activeProperty.value = AnimatableProperty.SKEW_X
                val added = repository.toggleSkewKeyframe(clipId, curTime, eval.skewX, eval.skewY)
                _undoToastMessage.value = if (added) "Added Transform skew keyframe" else "Removed Transform skew keyframe"
                syncCurrentProjectToCloud()
            }
        }
    }

    fun resetTransformPadMode(mode: com.example.ui.components.TransformPadMode) {
        val clipId = resolveTargetClipId() ?: return
        _selectedClipId.value = clipId
        val curTime = playbackEngine.currentTimeMs.value
        when (mode) {
            com.example.ui.components.TransformPadMode.MOVE -> {
                repository.setMoveValues(clipId, curTime, 0f, 0f, 0f)
                _undoToastMessage.value = "Reset Move (X, Y, Z)"
            }
            com.example.ui.components.TransformPadMode.ROTATE -> {
                repository.setKeyframeValue(clipId, AnimatableProperty.ROTATION, curTime, 0f)
                _undoToastMessage.value = "Reset Rotation"
            }
            com.example.ui.components.TransformPadMode.SCALE -> {
                repository.setScaleValues(clipId, curTime, 1.0f, 1.0f)
                _undoToastMessage.value = "Reset Scale"
            }
            com.example.ui.components.TransformPadMode.SKEW -> {
                repository.setSkewValues(clipId, curTime, 0f, 0f)
                _undoToastMessage.value = "Reset Skew"
            }
        }
        syncCurrentProjectToCloud()
    }

    fun updateMoveKeyframeEasing(relTimeMs: Long, easing: EasingType) {
        val clipId = resolveTargetClipId() ?: return
        repository.updateMoveKeyframeEasing(clipId, relTimeMs, easing)
        syncCurrentProjectToCloud()
    }

    fun togglePivotKeyframe() {
        val clipId = resolveTargetClipId() ?: return
        val clip = currentProject.value.findClip(clipId) ?: return
        val curTime = playbackEngine.currentTimeMs.value
        val curX = KeyframeEvaluator.evaluateProperty(clip, AnimatableProperty.PIVOT_X, curTime)
        val curY = KeyframeEvaluator.evaluateProperty(clip, AnimatableProperty.PIVOT_Y, curTime)
        val added = repository.togglePivotKeyframe(clipId, curTime, curX, curY)
        _undoToastMessage.value = if (added) "Added Pivot keyframe" else "Removed Pivot keyframe"
        syncCurrentProjectToCloud()
    }

    fun deletePivotKeyframeAtPlayhead() {
        val clipId = resolveTargetClipId() ?: return
        repository.deletePivotKeyframeAtTime(clipId, playbackEngine.currentTimeMs.value)
        _undoToastMessage.value = "Removed Pivot keyframe"
        syncCurrentProjectToCloud()
    }

    fun clearPivotKeyframes() {
        val clipId = resolveTargetClipId() ?: return
        repository.clearPivotKeyframes(clipId)
        _undoToastMessage.value = "Cleared Pivot keyframes"
        syncCurrentProjectToCloud()
    }

    fun setPivotPosition(pX: Float, pY: Float) {
        val clipId = resolveTargetClipId() ?: return
        _selectedClipId.value = clipId
        repository.setPivotValues(clipId, playbackEngine.currentTimeMs.value, pX, pY)
    }

    fun updatePivotKeyframeEasing(relTimeMs: Long, easing: EasingType) {
        val clipId = resolveTargetClipId() ?: return
        repository.updatePivotKeyframeEasing(clipId, relTimeMs, easing)
        syncCurrentProjectToCloud()
    }

    fun updateLightConfig(clipId: String, config: com.example.model.LightConfig) {
        repository.updateLightConfig(clipId, config)
        syncCurrentProjectToCloud()
    }

    fun addQuickTextLayer() {
        val created = repository.addQuickTextClip(playheadTimeMs = playbackEngine.currentTimeMs.value)
        _selectedClipId.value = created.id
        _activeToolTab.value = EditorToolTab.TIMELINE
        _undoToastMessage.value = "Added Text Layer"
        syncCurrentProjectToCloud()
    }

    fun updateClipTransform(clipId: String, panX: Float, panY: Float, zoom: Float, rot: Float) {
        val curTime = playbackEngine.currentTimeMs.value
        repository.updateClipTransformByDelta(
            clipId = clipId,
            playheadTimeMs = curTime,
            panDeltaX = panX,
            panDeltaY = panY,
            zoomFactor = zoom,
            rotationDelta = rot
        )
    }

    fun updatePropertyValue(property: AnimatableProperty, newValue: Float) {
        val clipId = resolveTargetClipId() ?: return
        _selectedClipId.value = clipId
        val curTime = playbackEngine.currentTimeMs.value
        repository.setKeyframeValue(
            clipId = clipId,
            property = property,
            playheadTimeMs = curTime,
            newValue = newValue,
            autoCreateIfTrackExists = true
        )
    }

    fun updateColorGrading(grading: ColorGradingSettings) {
        val clipId = _selectedClipId.value
        if (clipId != null) {
            repository.updateClip(clipId, "Color Grade Clip", coalesceIntervalMs = 250L) { clip ->
                clip.copy(colorGrading = grading)
            }
        } else {
            val cur = currentProject.value
            repository.updateCurrentProject(cur.copy(masterColorGrading = grading), "Master Color Grade")
        }
    }

    fun addEffect(type: EffectType) {
        val clipId = resolveTargetClipId() ?: return
        _selectedClipId.value = clipId
        repository.updateClip(clipId, "Add ${type.displayName} Effect") { clip ->
            clip.copy(effects = clip.effects + VideoEffect(type = type))
        }
        syncCurrentProjectToCloud()
    }

    fun addEffectPreset(preset: EffectPreset) {
        val effect = VideoEffect(
            type = preset.kernel.toLegacyEffectType(),
            isEnabled = true,
            intensity = preset.defaultIntensity,
            speed = preset.defaultSpeed,
            presetId = preset.id,
            customName = preset.name,
            category = preset.category,
            kernel = preset.kernel,
            colorHex = preset.defaultColorHex,
            paramA = preset.defaultParamA,
            paramB = preset.defaultParamB,
            paramALabel = preset.paramALabel,
            paramBLabel = preset.paramBLabel,
            paramC = preset.defaultParamC,
            paramCLabel = preset.paramCLabel,
            secondaryColorHex = preset.defaultSecondaryColorHex,
            supportsSecondaryColor = preset.supportsSecondaryColor,
            variantEnabled = preset.defaultVariantEnabled,
            variantLabel = preset.variantLabel
        )
        val clipId = resolveTargetClipId()
        if (clipId != null) {
            _selectedClipId.value = clipId
            val clipTitle = currentProject.value.findClip(clipId)?.title ?: "Clip"
            repository.updateClip(clipId, "Add ${preset.name}") { clip ->
                clip.copy(effects = clip.effects + effect)
            }
            _undoToastMessage.value = "Applied ${preset.name} to '$clipTitle'"
        } else {
            val fxClip = ClipItem(
                title = preset.name,
                type = com.example.model.ClipType.ADJUSTMENT,
                colorHex = com.example.data.EffectCatalog.accentHexForCategory(preset.category),
                startTimeMs = playbackEngine.currentTimeMs.value,
                durationMs = 4000L,
                effects = listOf(effect)
            )
            addClip(fxClip)
            _undoToastMessage.value = "Created ${preset.name} clip"
        }
        syncCurrentProjectToCloud()
    }

    fun updateEffect(effect: VideoEffect) {
        val clipId = _selectedClipId.value ?: resolveTargetClipId() ?: return
        repository.updateClip(clipId, "Adjust Effect", coalesceIntervalMs = 200L) { clip ->
            clip.copy(effects = clip.effects.map { if (it.id == effect.id) effect else it })
        }
    }

    fun deleteEffect(effectId: String) {
        val clipId = _selectedClipId.value ?: resolveTargetClipId() ?: return
        repository.updateClip(clipId, "Remove Effect") { clip ->
            clip.copy(effects = clip.effects.filter { it.id != effectId })
        }
    }

    fun updateClipModel3D(clipId: String, updatedConfig: Model3DConfig, actionDescription: String? = "Edit 3D Model") {
        repository.updateClip(clipId, actionDescription, coalesceIntervalMs = 200L) { clip ->
            clip.copy(model3dConfig = updatedConfig)
        }
    }

    fun updateClipTextConfig(textConfig: TextConfig) {
        val clipId = _selectedClipId.value ?: return
        repository.updateClipTextConfig(clipId, textConfig)
        syncCurrentProjectToCloud()
    }

    fun updateClipSpeed(
        speed: Float,
        preserveAudioPitch: Boolean,
        isReversed: Boolean,
        adjustDuration: Boolean = true
    ) {
        val clipId = resolveTargetClipId() ?: return
        _selectedClipId.value = clipId
        repository.updateClipSpeed(clipId, speed, preserveAudioPitch, isReversed, adjustDuration)
        playbackEngine.setDuration(currentProject.value.durationMs)
        _undoToastMessage.value = if (isReversed) {
            "Speed ${String.format(java.util.Locale.US, "%.2fx", speed)} • Reversed"
        } else {
            "Clip speed set to ${String.format(java.util.Locale.US, "%.2fx", speed)}"
        }
        syncCurrentProjectToCloud()
    }

    fun runCameraTracking(
        context: Context,
        sourceClipId: String,
        targetClipId: String,
        roiNormX: Float,
        roiNormY: Float,
        applyTranslation: Boolean,
        applyScale: Boolean,
        stabilizeMode: Boolean
    ) {
        val sourceClip = currentProject.value.findClip(sourceClipId) ?: return
        viewModelScope.launch {
            _isCameraTracking.value = true
            _cameraTrackingStatus.value = "Tracking motion patches across video frames..."
            try {
                val result = CameraTracker.trackClipMotion(
                    context = context,
                    clip = sourceClip,
                    roiNormX = roiNormX,
                    roiNormY = roiNormY
                )
                if (result.points.size >= 2) {
                    repository.applyCameraTracking(
                        sourceClipId = sourceClipId,
                        targetClipId = targetClipId,
                        points = result.points,
                        applyTranslation = applyTranslation,
                        applyScale = applyScale,
                        stabilizeMode = stabilizeMode
                    )
                    _cameraTrackingStatus.value = result.summary
                    _undoToastMessage.value = if (stabilizeMode) {
                        "Stabilized ${result.points.size} frames"
                    } else {
                        "Applied ${result.points.size} camera track points"
                    }
                    syncCurrentProjectToCloud()
                } else {
                    _cameraTrackingStatus.value = result.summary
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _cameraTrackingStatus.value = "Tracking failed: ${e.localizedMessage ?: "Unknown error"}"
            } finally {
                _isCameraTracking.value = false
            }
        }
    }

    fun addClip(clip: ClipItem) {
        val targetTrackId = clip.trackId
        repository.addClipToTrack(targetTrackId, clip)
        playbackEngine.setDuration(currentProject.value.durationMs)
        if (clip.type != com.example.model.ClipType.AUDIO) {
            _selectedClipId.value = clip.id
        }
        when (clip.type) {
            com.example.model.ClipType.MODEL_3D -> _activeToolTab.value = EditorToolTab.MODEL_3D
            com.example.model.ClipType.NULL_OBJECT,
            com.example.model.ClipType.CAMERA,
            com.example.model.ClipType.LIGHT -> _activeToolTab.value = EditorToolTab.TIMELINE
            else -> Unit
        }
        syncCurrentProjectToCloud()
    }

    // --- MASKING ACTIONS ---
    fun addMaskToSelectedClip(mask: MaskConfig) {
        val clipId = _selectedClipId.value ?: return
        repository.addMaskToClip(clipId, mask)
    }

    fun updateMaskOnSelectedClip(mask: MaskConfig) {
        val clipId = _selectedClipId.value ?: return
        repository.updateMaskOnClip(clipId, mask)
    }

    fun deleteMaskFromSelectedClip(maskId: String) {
        val clipId = _selectedClipId.value ?: return
        repository.deleteMaskFromClip(clipId, maskId)
    }

    fun toggleMaskKeyframeOnSelectedClip(maskId: String) {
        val clipId = _selectedClipId.value ?: return
        val curTime = playbackEngine.currentTimeMs.value
        repository.toggleMaskKeyframe(clipId, maskId, curTime)
    }

    // --- MARKETPLACE ACTIONS ---
    fun downloadAndApplyMarketplaceItem(item: MarketplaceItem) {
        repository.incrementDownloadCount(item.id)
        when (item.category) {
            MarketplaceCategory.PRESETS -> {
                item.presetColorGrading?.let { preset ->
                    val clipId = _selectedClipId.value
                    if (clipId != null) {
                        repository.updateClip(clipId, "Apply Preset (${item.title})") { clip ->
                            clip.copy(colorGrading = preset)
                        }
                    }
                }
            }
            MarketplaceCategory.TRANSITIONS, MarketplaceCategory.TEMPLATES, MarketplaceCategory.ALL -> {
                val cur = currentProject.value
                val mainTrack = cur.tracks.find { it.type == TrackType.MAIN_VIDEO }
                if (mainTrack != null) {
                    val newClip = ClipItem(
                        id = UUID.randomUUID().toString(),
                        trackId = mainTrack.id,
                        title = item.title,
                        type = com.example.model.ClipType.COLOR_BG,
                        colorHex = 0xFF8A2BE2,
                        startTimeMs = playbackEngine.currentTimeMs.value,
                        durationMs = 3000L
                    )
                    repository.addClipToTrack(mainTrack.id, newClip)
                    syncCurrentProjectToCloud()
                }
            }
        }
    }

    fun addMarketplaceReview(itemId: String, review: ReviewItem) {
        repository.addReviewToMarketplaceItem(itemId, review)
    }

    fun publishCreation(item: MarketplaceItem) {
        repository.publishCreationToMarketplace(item)
    }

    // --- MUSIC LIBRARY ACTIONS ---
    fun playMusicPreview(track: MusicTrack) {
        audioSynthesizerEngine.playTrack(track)
    }

    fun stopMusicPreview() {
        audioSynthesizerEngine.stop()
    }

    fun importMusicTrackToTimeline(track: MusicTrack) {
        repository.importMusicTrackToProject(track, playbackEngine.currentTimeMs.value)
        setShowMusicLibrary(false)
        syncCurrentProjectToCloud()
    }

    // --- VOICE-OVER RECORDING ACTIONS ---
    fun setShowVoiceOverSheet(show: Boolean) {
        _showVoiceOverSheet.value = show
        if (show) {
            playbackEngine.pause()
            audioSynthesizerEngine.stop()
            voiceOverRecorderEngine.clearLastRecording()
        } else {
            audioSynthesizerEngine.stop()
            if (voiceOverRecorderEngine.isRecording.value) {
                voiceOverRecorderEngine.stopRecording()
            }
        }
    }

    fun importRecordedVoiceOverToTimeline(voiceOver: RecordedVoiceOver) {
        val playhead = playbackEngine.currentTimeMs.value
        repository.importVoiceOverToProject(voiceOver, playhead)
        playbackEngine.setDuration(currentProject.value.durationMs)
        val inserted = currentProject.value.tracks
            .filter { it.type == com.example.model.TrackType.AUDIO }
            .flatMap { it.clips }
            .lastOrNull()
        if (inserted != null) {
            _selectedClipId.value = inserted.id
        }
        playbackEngine.seek(playhead)
        voiceOverRecorderEngine.clearLastRecording()
        setShowVoiceOverSheet(false)
        syncCurrentProjectToCloud()
    }

    // --- BOTTOM DOCK MODAL CONTROLS & ACTIONS ---
    fun setShowLibraryHub(show: Boolean) {
        _showLibraryHubSheet.value = show
    }

    fun setShowLayoutDialog(show: Boolean) {
        _showLayoutDialog.value = show
    }

    fun setShowSplitPartsDialog(show: Boolean) {
        _showSplitPartsDialog.value = show
    }

    fun setShowUpscaleDialog(show: Boolean) {
        _showUpscaleDialog.value = show
    }

    fun resolveTargetClipId(): String? {
        val proj = currentProject.value
        val selected = _selectedClipId.value
        if (selected != null && proj.findClip(selected) != null) return selected
        val playhead = playbackEngine.currentTimeMs.value
        val atPlayhead = proj.tracks
            .flatMap { it.clips }
            .firstOrNull { playhead in it.startTimeMs..it.endTimeMs }
        return atPlayhead?.id ?: proj.tracks.firstOrNull()?.clips?.firstOrNull()?.id
    }

    fun toggleSelectedClipLink() {
        val clipId = resolveTargetClipId()
        if (clipId == null) {
            _undoToastMessage.value = "Add or select a clip first to link"
            return
        }
        _selectedClipId.value = clipId
        val linked = repository.toggleClipLink(clipId)
        val clipTitle = currentProject.value.findClip(clipId)?.title ?: "Clip"
        if (linked != null) {
            _undoToastMessage.value = if (linked) {
                "Linked & sync-locked '$clipTitle'"
            } else {
                "Unlinked '$clipTitle'"
            }
            syncCurrentProjectToCloud()
        }
    }

    fun applyProjectLayout(
        aspectRatio: AspectRatio,
        layoutPresetLabel: String,
        scale: Float,
        offsetX: Float,
        offsetY: Float
    ) {
        val clipId = resolveTargetClipId()
        repository.updateProjectLayout(
            aspectRatio = aspectRatio,
            clipId = clipId,
            layoutPresetLabel = layoutPresetLabel,
            scale = scale,
            offsetX = offsetX,
            offsetY = offsetY
        )
        _showLayoutDialog.value = false
        _undoToastMessage.value = "Layout: $layoutPresetLabel (${aspectRatio.ratioText})"
        syncCurrentProjectToCloud()
    }

    fun splitActiveClipIntoParts(partCount: Int) {
        val clipId = resolveTargetClipId()
        if (clipId == null) {
            _showSplitPartsDialog.value = false
            _undoToastMessage.value = "Add or select a clip to split"
            return
        }
        _selectedClipId.value = clipId
        repository.splitClipIntoParts(clipId, partCount)
        _showSplitPartsDialog.value = false
        _undoToastMessage.value = "Split clip into $partCount parts"
        syncCurrentProjectToCloud()
    }

    fun splitActiveClipAtPlayhead() {
        val clipId = resolveTargetClipId()
        if (clipId == null) {
            _showSplitPartsDialog.value = false
            _undoToastMessage.value = "Add or select a clip to split"
            return
        }
        val clip = currentProject.value.findClip(clipId) ?: return
        val splitPoint = playbackEngine.currentTimeMs.value.let { cur ->
            if (cur > clip.startTimeMs && cur < clip.endTimeMs) cur
            else clip.startTimeMs + (clip.durationMs / 2L)
        }
        _selectedClipId.value = clipId
        repository.splitClipAtPlayhead(clipId, splitPoint)
        _showSplitPartsDialog.value = false
        _undoToastMessage.value = "Split '${clip.title}' at playhead"
        syncCurrentProjectToCloud()
    }

    private suspend fun extractClipFrameBitmap(context: Context?, clip: ClipItem?): Bitmap? {
        val appCtx = context?.applicationContext ?: return null
        if (clip == null) return null
        return withContext(Dispatchers.IO) {
            runCatching {
                val isVideoHint = clip.type == com.example.model.ClipType.VIDEO_SAMPLE
                val raw = when {
                    !clip.mediaUri.isNullOrBlank() -> {
                        DeviceMediaScanner.loadFullBitmap(appCtx, clip.mediaUri, isVideoHint)
                    }
                    clip.assetResId != null -> {
                        BitmapFactory.decodeResource(appCtx.resources, clip.assetResId)
                    }
                    else -> null
                } ?: return@runCatching null
                val maxEdge = maxOf(raw.width, raw.height)
                if (maxEdge > 768) {
                    val scale = 768f / maxEdge.toFloat()
                    Bitmap.createScaledBitmap(
                        raw,
                        (raw.width * scale).roundToInt().coerceAtLeast(1),
                        (raw.height * scale).roundToInt().coerceAtLeast(1),
                        true
                    ).also {
                        if (it !== raw && !raw.isRecycled) raw.recycle()
                    }
                } else {
                    raw
                }
            }.getOrNull()
        }
    }

    fun applyAiUpscale(targetResolution: ExportResolution, context: Context? = null) {
        val clipId = resolveTargetClipId()
        val targetClip = clipId?.let { currentProject.value.findClip(it) }
        val clipTitle = targetClip?.title ?: currentProject.value.title
        viewModelScope.launch {
            _isAiProcessing.value = true
            _aiStatusMessage.value = "Optimizing resolution to ${targetResolution.label} with Gemini..."
            var frameBmp: Bitmap? = null
            try {
                frameBmp = extractClipFrameBitmap(context, targetClip)
                val profile = aiToolsManager.generateHdUpscaleProfile(
                    clipTitle = clipTitle,
                    targetResolutionLabel = targetResolution.label,
                    frameBitmap = frameBmp
                )
                repository.upscaleProjectResolution(
                    targetResolution = targetResolution,
                    clipId = clipId,
                    contrastBoost = profile.contrastBoost,
                    saturationBoost = profile.saturationBoost
                )
                _showUpscaleDialog.value = false
                _aiSuccessFeedback.value = "Output set to ${targetResolution.label} — ${profile.clarityNote}"
                _undoToastMessage.value = "Upscaled output to ${targetResolution.label}"
                syncCurrentProjectToCloud()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = "Upscale error: ${e.message ?: "Request failed"}"
                _aiStatusMessage.value = msg
                _undoToastMessage.value = msg
            } finally {
                if (frameBmp != null && !frameBmp.isRecycled) frameBmp.recycle()
                _isAiProcessing.value = false
            }
        }
    }

    fun applyQuickRemoveBg(context: Context? = null) {
        val clipId = resolveTargetClipId()
        if (clipId == null) {
            _undoToastMessage.value = "Add or select an image or video clip first"
            return
        }
        _selectedClipId.value = clipId
        val clip = currentProject.value.findClip(clipId) ?: return
        viewModelScope.launch {
            _isAiProcessing.value = true
            _aiSuccessFeedback.value = null
            _aiStatusMessage.value = "Segmenting '${clip.title}' via Gemini AI..."
            var frameBmp: Bitmap? = null
            try {
                val appContext = context?.applicationContext
                frameBmp = extractClipFrameBitmap(appContext, clip)

                val aiResult = aiToolsManager.removeBackgroundAndGenerateMask(
                    clipTitle = clip.title,
                    targetSubject = "Foreground Subject",
                    cutoutMode = "Transparent Cutout (Remove BG)",
                    frameBitmap = frameBmp
                )

                val isStillImageClip = clip.type != com.example.model.ClipType.VIDEO_SAMPLE ||
                    (!clip.mediaUri.isNullOrBlank() && appContext != null && !DeviceMediaScanner.isVideoUri(appContext, clip.mediaUri, isVideoHint = false))

                val cutoutUri = if (
                    appContext != null &&
                    isStillImageClip &&
                    (clip.mediaUri != null || clip.assetResId != null)
                ) {
                    AutoBackgroundRemover.removeBackground(appContext, clip).getOrNull()
                } else null

                if (cutoutUri != null) {
                    repository.updateClip(clipId, "Gemini Remove Background") { c ->
                        c.copy(
                            mediaUri = cutoutUri,
                            assetResId = null,
                            colorHex = 0x00000000L
                        )
                    }
                }
                repository.addMaskToClip(clipId, aiResult.mask)
                _aiSuccessFeedback.value = "Gemini segmented '${aiResult.subjectLabel}' (${(aiResult.confidence * 100).roundToInt()}%)"
                _aiStatusMessage.value = null
                _undoToastMessage.value = "Gemini BG cutout applied to '${clip.title}'"
                syncCurrentProjectToCloud()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("EditorViewModel", "Remove BG failed", e)
                val msg = "Remove BG failed: ${e.message ?: "Gemini request failed"}"
                _aiStatusMessage.value = msg
                _undoToastMessage.value = msg
            } finally {
                if (frameBmp != null && !frameBmp.isRecycled) frameBmp.recycle()
                _isAiProcessing.value = false
            }
        }
    }

    fun applyCloudDepthPass(context: Context? = null) {
        val clipId = resolveTargetClipId()
        if (clipId == null) {
            _undoToastMessage.value = "Add or select a clip for Cloud Depth"
            return
        }
        _selectedClipId.value = clipId
        val clip = currentProject.value.findClip(clipId) ?: return
        viewModelScope.launch {
            _isAiProcessing.value = true
            _aiStatusMessage.value = "Computing Gemini cloud depth map & parallax for '${clip.title}'..."
            var frameBmp: Bitmap? = null
            try {
                frameBmp = extractClipFrameBitmap(context, clip)
                val depth = aiToolsManager.generateCloudDepthPass(
                    clipTitle = clip.title,
                    focusSubject = "Foreground Subject",
                    frameBitmap = frameBmp
                )
                repository.applyDepthCloudPass(
                    clipId = clipId,
                    depthMask = depth.depthMask,
                    depthEffect = depth.depthEffect,
                    parallaxScale = depth.parallaxScale
                )
                _aiSuccessFeedback.value = depth.summary
                _aiStatusMessage.value = null
                _undoToastMessage.value = "Cloud Depth Map applied to '${clip.title}'"
                syncCurrentProjectToCloud()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = "Cloud Depth error: ${e.message ?: "Request failed"}"
                _aiStatusMessage.value = msg
                _undoToastMessage.value = msg
            } finally {
                if (frameBmp != null && !frameBmp.isRecycled) frameBmp.recycle()
                _isAiProcessing.value = false
            }
        }
    }

    // --- AI VIDEO TOOLS ACTIONS ---
    fun setShowAiStudioModal(show: Boolean) {
        if (show) {
            _aiStudioInitialTab.value = 0
        }
        _showAiStudioModal.value = show
        if (!show) {
            _aiStatusMessage.value = null
            _aiSuccessFeedback.value = null
        }
    }

    fun openAiStudioAtTab(tabIndex: Int) {
        _aiStudioInitialTab.value = tabIndex.coerceIn(0, 2)
        _showAiStudioModal.value = true
    }

    fun applyAiCutout(
        clipId: String?,
        subject: String,
        mode: String,
        feather: Float,
        expansion: Float,
        context: Context? = null
    ) {
        val targetId = clipId ?: resolveTargetClipId() ?: run {
            _aiStatusMessage.value = "Select or add a clip first"
            return
        }
        val clip = currentProject.value.findClip(targetId) ?: return
        viewModelScope.launch {
            _isAiProcessing.value = true
            _aiSuccessFeedback.value = null
            _aiStatusMessage.value = "Analyzing subject bounds for '$subject' with Gemini..."
            var frameBmp: Bitmap? = null
            try {
                frameBmp = extractClipFrameBitmap(context, clip)
                val result = aiToolsManager.removeBackgroundAndGenerateMask(
                    clipTitle = clip.title,
                    targetSubject = subject,
                    cutoutMode = mode,
                    frameBitmap = frameBmp
                )
                val customizedMask = result.mask.copy(
                    featherPx = feather,
                    expansion = expansion
                )
                repository.addMaskToClip(targetId, customizedMask)
                _aiSuccessFeedback.value = "Extracted '${result.subjectLabel}' with Gemini AI mask"
                _aiStatusMessage.value = null
                _undoToastMessage.value = "Gemini AI cutout applied to '${clip.title}'"
                syncCurrentProjectToCloud()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = "AI Cutout error: ${e.message ?: "Request failed"}"
                _aiStatusMessage.value = msg
                _undoToastMessage.value = msg
            } finally {
                if (frameBmp != null && !frameBmp.isRecycled) frameBmp.recycle()
                _isAiProcessing.value = false
            }
        }
    }

    fun applyAiColorGrade(clipId: String?, moodDescription: String, context: Context? = null) {
        val targetId = clipId ?: resolveTargetClipId() ?: run {
            _aiStatusMessage.value = "Select or add a clip first"
            return
        }
        val clip = currentProject.value.findClip(targetId) ?: return
        viewModelScope.launch {
            _isAiProcessing.value = true
            _aiSuccessFeedback.value = null
            _aiStatusMessage.value = "Synthesizing color look: '$moodDescription' with Gemini..."
            var frameBmp: Bitmap? = null
            try {
                frameBmp = extractClipFrameBitmap(context, clip)
                val grading = aiToolsManager.generateAiColorGrade(
                    clipTitle = clip.title,
                    desiredMood = moodDescription,
                    frameBitmap = frameBmp
                )
                repository.updateClip(targetId, "AI Color Grade ($moodDescription)") { it.copy(colorGrading = grading) }
                _aiSuccessFeedback.value = "Applied custom AI color grade for '$moodDescription'"
                _aiStatusMessage.value = null
                _undoToastMessage.value = "Applied Gemini AI color grade"
                syncCurrentProjectToCloud()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = "AI Color grading error: ${e.message ?: "Request failed"}"
                _aiStatusMessage.value = msg
                _undoToastMessage.value = msg
            } finally {
                if (frameBmp != null && !frameBmp.isRecycled) frameBmp.recycle()
                _isAiProcessing.value = false
            }
        }
    }

    fun applyAiCaptions(sceneDescription: String, styleTheme: String, context: Context? = null) {
        val targetClip = resolveTargetClipId()?.let { currentProject.value.findClip(it) }
        viewModelScope.launch {
            _isAiProcessing.value = true
            _aiSuccessFeedback.value = null
            _aiStatusMessage.value = "Generating kinetic animated captions ($styleTheme) with Gemini..."
            var frameBmp: Bitmap? = null
            try {
                frameBmp = extractClipFrameBitmap(context, targetClip)
                val captions = aiToolsManager.generateKineticCaptions(
                    sceneDescription = sceneDescription,
                    styleTheme = styleTheme,
                    frameBitmap = frameBmp
                )
                repository.addCaptionsToProject(captions, baseTimeMs = playbackEngine.currentTimeMs.value)
                _aiSuccessFeedback.value = "Inserted ${captions.size} Gemini AI animated captions"
                _aiStatusMessage.value = null
                _undoToastMessage.value = "Generated ${captions.size} Gemini captions"
                syncCurrentProjectToCloud()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = "AI Captions error: ${e.message ?: "Request failed"}"
                _aiStatusMessage.value = msg
                _undoToastMessage.value = msg
            } finally {
                if (frameBmp != null && !frameBmp.isRecycled) frameBmp.recycle()
                _isAiProcessing.value = false
            }
        }
    }

    fun clearAiFeedback() {
        _aiStatusMessage.value = null
        _aiSuccessFeedback.value = null
    }

    // --- CLIP-SELECTED DOCK HANDLERS ---
    fun updateSelectedClipVolume(volume: Float) {
        val clipId = resolveTargetClipId() ?: return
        repository.updateClipVolume(clipId, volume)
        _undoToastMessage.value = "Volume set to ${(volume.coerceIn(0f, 2f) * 100f).toInt()}%"
        syncCurrentProjectToCloud()
    }

    fun applySelectedClipAnimation(animId: String, label: String) {
        val clipId = resolveTargetClipId() ?: return
        repository.applyClipAnimation(clipId, animId, label)
        _undoToastMessage.value = "Animation: $label"
        syncCurrentProjectToCloud()
    }

    fun addBeatAtPlayheadForSelectedClip(withPulse: Boolean = true) {
        val clipId = resolveTargetClipId() ?: return
        repository.addBeatPulseAtTime(clipId, playbackEngine.currentTimeMs.value, withPulse = withPulse)
        _undoToastMessage.value = if (withPulse) "Added beat pulse at playhead" else "Placed beat marker at playhead"
        syncCurrentProjectToCloud()
    }

    fun autoGenerateBeatsForSelectedClip(bpm: Int, withPulse: Boolean = true) {
        val clipId = resolveTargetClipId() ?: return
        repository.applyBeatMarkersToClip(clipId, bpm, withPulse = withPulse)
        _undoToastMessage.value = "Generated $bpm BPM beat markers"
        syncCurrentProjectToCloud()
    }

    fun removeBeatMarkerForSelectedClip(markerRelMs: Long) {
        val clipId = resolveTargetClipId() ?: return
        repository.removeBeatMarkerAtTime(clipId, markerRelMs)
        _undoToastMessage.value = "Removed beat marker"
        syncCurrentProjectToCloud()
    }

    fun clearBeatsForSelectedClip() {
        val clipId = resolveTargetClipId() ?: return
        repository.clearBeatMarkers(clipId)
        _undoToastMessage.value = "Cleared beat markers"
        syncCurrentProjectToCloud()
    }

    fun duplicateSelectedClip() {
        val clipId = resolveTargetClipId() ?: return
        val beforeIds = currentProject.value.tracks.flatMap { it.clips }.map { it.id }.toSet()
        duplicateClip(clipId)
        val created = currentProject.value.tracks.flatMap { it.clips }.firstOrNull { it.id !in beforeIds }
        if (created != null) {
            _selectedClipId.value = created.id
        }
        _undoToastMessage.value = "Duplicated clip"
    }

    fun deleteSelectedClip() {
        val clipId = _selectedClipId.value ?: resolveTargetClipId() ?: return
        val title = currentProject.value.findClip(clipId)?.title ?: "Clip"
        deleteClip(clipId)
        _undoToastMessage.value = "Deleted '$title'"
    }

    fun toggleSelectedClipOverlay() {
        val clipId = resolveTargetClipId() ?: return
        val newType = repository.toggleClipOverlayTrack(clipId) ?: return
        _undoToastMessage.value = if (newType == TrackType.OVERLAY) {
            "Moved to Overlay track"
        } else {
            "Moved to Main Video track"
        }
        syncCurrentProjectToCloud()
    }

    fun freezeSelectedClipAtPlayhead() {
        val clipId = resolveTargetClipId() ?: return
        val frozen = repository.freezeClipAtPlayhead(clipId, playbackEngine.currentTimeMs.value) ?: return
        playbackEngine.setDuration(currentProject.value.durationMs)
        _selectedClipId.value = frozen.id
        _undoToastMessage.value = "Inserted 2.0s freeze frame"
        syncCurrentProjectToCloud()
    }

    fun toggleSelectedClipReverse() {
        val clipId = resolveTargetClipId() ?: return
        val clip = currentProject.value.findClip(clipId) ?: return
        updateClipSpeed(
            speed = clip.speed,
            preserveAudioPitch = clip.preserveAudioPitch,
            isReversed = !clip.isReversed,
            adjustDuration = false
        )
    }

    fun unlinkSelectedClip() {
        val clipId = resolveTargetClipId() ?: return
        val msg = repository.unlinkClipAudioOrLock(clipId) ?: return
        _undoToastMessage.value = msg
        syncCurrentProjectToCloud()
    }

    fun moveSelectedClipLayerUp() {
        val clipId = resolveTargetClipId() ?: return
        moveClipLayerUp(clipId)
    }

    fun moveClipLayerUp(clipId: String) {
        val title = currentProject.value.findClip(clipId)?.title ?: "Clip"
        val moved = repository.moveClipLayerUp(clipId)
        if (moved) {
            _undoToastMessage.value = "Moved '$title' up a layer"
            syncCurrentProjectToCloud()
        } else {
            _undoToastMessage.value = "'$title' is already at the top layer"
        }
    }

    fun moveClipLayerDown(clipId: String) {
        val title = currentProject.value.findClip(clipId)?.title ?: "Clip"
        val moved = repository.moveClipLayerDown(clipId)
        if (moved) {
            _undoToastMessage.value = "Moved '$title' down a layer"
            syncCurrentProjectToCloud()
        } else {
            _undoToastMessage.value = "'$title' is already at the bottom layer"
        }
    }

    fun moveTrackUp(trackId: String) {
        val trackName = currentProject.value.tracks.find { it.id == trackId }?.name ?: "Track"
        val moved = repository.moveTrackUp(trackId)
        if (moved) {
            _undoToastMessage.value = "Moved '$trackName' layer up"
            syncCurrentProjectToCloud()
        } else {
            _undoToastMessage.value = "'$trackName' is already the top track"
        }
    }

    fun moveTrackDown(trackId: String) {
        val trackName = currentProject.value.tracks.find { it.id == trackId }?.name ?: "Track"
        val moved = repository.moveTrackDown(trackId)
        if (moved) {
            _undoToastMessage.value = "Moved '$trackName' layer down"
            syncCurrentProjectToCloud()
        } else {
            _undoToastMessage.value = "'$trackName' is already the bottom track"
        }
    }

    // --- NULL OBJECT, CAMERA & PARENTING RIG ACTIONS ---
    fun linkClipToParent(childClipId: String, parentClipId: String?) {
        val ok = repository.linkClipToParent(childClipId, parentClipId)
        if (!ok) {
            _undoToastMessage.value = "Cannot create circular parent link"
            return
        }
        val childTitle = currentProject.value.findClip(childClipId)?.title ?: "Clip"
        val parentTitle = parentClipId?.let { currentProject.value.findClip(it)?.title }
        _undoToastMessage.value = if (parentTitle != null) {
            "Linked '$childTitle' to '$parentTitle'"
        } else {
            "Unlinked '$childTitle' from parent"
        }
        syncCurrentProjectToCloud()
    }

    fun updateNullConfig(clipId: String, nullConfig: com.example.model.NullConfig) {
        repository.updateNullConfig(clipId, nullConfig)
        syncCurrentProjectToCloud()
    }

    fun updateCameraConfig(clipId: String, cameraConfig: com.example.model.CameraConfig) {
        repository.updateCameraConfig(clipId, cameraConfig)
        syncCurrentProjectToCloud()
    }

    fun resetClipTransform(clipId: String) {
        repository.resetClipTransform(clipId)
        _undoToastMessage.value = "Reset clip transform"
        syncCurrentProjectToCloud()
    }

    fun createQuickNullClip() {
        val start = playbackEngine.currentTimeMs.value
        val dur = StudioSettingsManager.settings.value.defaultClipDurationMs
        val nullClip = ClipItem(
            title = "Null Controller",
            type = com.example.model.ClipType.NULL_OBJECT,
            colorHex = 0xFF00E5FF,
            startTimeMs = start,
            durationMs = dur,
            nullConfig = com.example.model.NullConfig()
        )
        addClip(nullClip)
        _undoToastMessage.value = "Added Null Controller"
    }

    fun createQuickCameraClip() {
        val start = playbackEngine.currentTimeMs.value
        val dur = StudioSettingsManager.settings.value.defaultClipDurationMs
        val camClip = ClipItem(
            title = "Camera Rig",
            type = com.example.model.ClipType.CAMERA,
            colorHex = 0xFF38BDF8,
            startTimeMs = start,
            durationMs = dur,
            cameraConfig = com.example.model.CameraConfig()
        )
        addClip(camClip)
        _undoToastMessage.value = "Added Camera Rig"
    }

    fun createQuickLightClip() {
        val start = playbackEngine.currentTimeMs.value
        val dur = StudioSettingsManager.settings.value.defaultClipDurationMs
        val lightClip = ClipItem(
            title = "Light Source",
            type = com.example.model.ClipType.LIGHT,
            colorHex = 0xFFFFB020,
            startTimeMs = start,
            durationMs = dur,
            lightConfig = com.example.model.LightConfig()
        )
        addClip(lightClip)
        _undoToastMessage.value = "Added Light Source"
    }

    // --- PRO WORKFLOW FEATURES: MAGNETIC SNAP, RAM CACHE, PROXIES, TRANSITIONS, BLEND, BLUR, SPEED RAMP, AUTO CAPTIONS, BATCH EXPORT ---
    fun toggleMagneticSnap() {
        setMagneticSnapEnabled(!_isMagneticSnapEnabled.value)
    }

    fun setMagneticSnapEnabled(enabled: Boolean) {
        _isMagneticSnapEnabled.value = enabled
        _undoToastMessage.value = if (enabled) "Magnetic Snapping On" else "Magnetic Snapping Off"
    }

    fun moveClipWithMagneticSnap(clipId: String, rawStartTimeMs: Long) {
        val proj = currentProject.value
        val targetClip = proj.findClip(clipId) ?: return
        val edges = proj.tracks.flatMap { it.clips }.map { Triple(it.id, it.startTimeMs, it.endTimeMs) }
        val (snappedStart, _) = computeMagneticSnapTime(
            rawStartMs = rawStartTimeMs,
            clipDurationMs = targetClip.durationMs,
            clipId = clipId,
            playheadTimeMs = playbackEngine.currentTimeMs.value,
            projectDurationMs = proj.durationMs,
            allClipEdges = edges,
            enabled = _isMagneticSnapEnabled.value
        )
        if (snappedStart != targetClip.startTimeMs) {
            repository.moveClipTime(clipId, snappedStart)
            playbackEngine.setDuration(currentProject.value.durationMs)
            syncCurrentProjectToCloud()
        }
    }

    fun toggleRamPreview() {
        val next = !_ramPreviewEnabled.value
        ramCacheJob?.cancel()
        _ramPreviewEnabled.value = next
        if (!next) {
            cachedRamTransforms.clear()
            _ramCacheProgress.value = 0f
            _undoToastMessage.value = "RAM Preview Cache Cleared"
            return
        }
        val proj = currentProject.value
        val stepMs = 100L
        val totalDuration = proj.durationMs.coerceAtLeast(1000L)
        val totalBuckets = max(1, (totalDuration / stepMs).toInt() + 1)
        cachedRamTransforms.clear()
        _ramCacheProgress.value = 0f
        _undoToastMessage.value = "Building RAM Preview Cache..."
        ramCacheJob = viewModelScope.launch {
            withContext(Dispatchers.Default) {
                var done = 0
                var t = 0L
                while (t <= totalDuration) {
                    val frameMap = HashMap<String, TransformState>()
                    proj.tracks.forEach { track ->
                        track.clips.forEach { clip ->
                            if (t in clip.startTimeMs..clip.endTimeMs) {
                                frameMap[clip.id] = KeyframeEvaluator.evaluateClipWorldTransform(clip, proj, t)
                            }
                        }
                    }
                    cachedRamTransforms[t] = frameMap
                    done++
                    _ramCacheProgress.value = (done.toFloat() / totalBuckets.toFloat()).coerceIn(0f, 1f)
                    t += stepMs
                }
            }
            _ramCacheProgress.value = 1f
            _undoToastMessage.value = "RAM Cache Ready (${cachedRamTransforms.size} slices)"
        }
    }

    fun getCachedRamTransform(timeMs: Long, clipId: String): TransformState? {
        if (!_ramPreviewEnabled.value) return null
        val bucket = (timeMs / 100L) * 100L
        return cachedRamTransforms[bucket]?.get(clipId)
    }

    fun toggleUseProxies() {
        setUseProxiesEnabled(!_useProxies.value)
    }

    fun setUseProxiesEnabled(enabled: Boolean) {
        _useProxies.value = enabled
        _undoToastMessage.value = if (enabled) "720p Proxy Playback Enabled" else "Full-Res Playback Enabled"
    }

    fun generateProxyForClip(context: Context, clipId: String) {
        val clip = currentProject.value.findClip(clipId) ?: return
        repository.updateClipProxy(clipId, ProxyStatus.GENERATING, clip.proxyUri)
        viewModelScope.launch {
            val proxyUri = withContext(Dispatchers.IO) {
                runCatching {
                    val proxyDir = File(context.applicationContext.cacheDir, "proxies").apply { mkdirs() }
                    val outFile = File(proxyDir, "proxy_720_${clip.id}.jpg")
                    val isVideoHint = clip.type == com.example.model.ClipType.VIDEO_SAMPLE
                    val sourceBmp: Bitmap? = when {
                        !clip.mediaUri.isNullOrBlank() -> {
                            DeviceMediaScanner.loadFullBitmap(context.applicationContext, clip.mediaUri, isVideoHint)
                        }
                        clip.assetResId != null -> {
                            BitmapFactory.decodeResource(context.applicationContext.resources, clip.assetResId)
                        }
                        else -> null
                    }
                    val bmp = if (sourceBmp != null) {
                        val maxDim = maxOf(sourceBmp.width, sourceBmp.height)
                        if (maxDim > 720) {
                            val scale = 720f / maxDim.toFloat()
                            val scaled = Bitmap.createScaledBitmap(
                                sourceBmp,
                                (sourceBmp.width * scale).roundToInt().coerceAtLeast(1),
                                (sourceBmp.height * scale).roundToInt().coerceAtLeast(1),
                                true
                            )
                            if (scaled !== sourceBmp) sourceBmp.recycle()
                            scaled
                        } else {
                            sourceBmp
                        }
                    } else {
                        Bitmap.createBitmap(720, 405, Bitmap.Config.ARGB_8888).apply {
                            val c = Canvas(this)
                            c.drawColor(clip.colorHex.toInt())
                        }
                    }
                    FileOutputStream(outFile).use { fos ->
                        bmp.compress(Bitmap.CompressFormat.JPEG, 82, fos)
                    }
                    bmp.recycle()
                    Uri.fromFile(outFile).toString()
                }.getOrNull()
            }
            if (proxyUri != null) {
                repository.updateClipProxy(clipId, ProxyStatus.READY, proxyUri)
                _useProxies.value = true
                _undoToastMessage.value = "720p Proxy Ready for '${clip.title}'"
                syncCurrentProjectToCloud()
            } else {
                repository.updateClipProxy(clipId, ProxyStatus.NONE, null)
                _undoToastMessage.value = "Could not build 720p proxy"
            }
        }
    }

    fun openTransitionEditor(clipId: String) {
        _selectedClipId.value = clipId
        _transitionEditingClipId.value = clipId
    }

    fun dismissTransitionEditor() {
        _transitionEditingClipId.value = null
    }

    fun setClipTransition(clipId: String, transition: ClipTransition?) {
        repository.setClipTransition(clipId, transition)
        _transitionEditingClipId.value = null
        _undoToastMessage.value = if (transition != null) {
            "Applied ${transition.type.label} (${transition.durationMs}ms)"
        } else {
            "Removed clip transition"
        }
        syncCurrentProjectToCloud()
    }

    fun updateClipBlendMode(clipId: String, blendMode: ClipBlendMode) {
        repository.updateClipBlendMode(clipId, blendMode)
        _undoToastMessage.value = "Blend mode: ${blendMode.label}"
        syncCurrentProjectToCloud()
    }

    fun updateClipMotionBlur(clipId: String, motionBlur: MotionBlurConfig) {
        repository.updateClipMotionBlur(clipId, motionBlur)
        _undoToastMessage.value = if (motionBlur.enabled) {
            "Motion Blur (${motionBlur.shutterAngle.roundToInt()}°)"
        } else {
            "Motion Blur Off"
        }
        syncCurrentProjectToCloud()
    }

    fun updateClipSpeedRamp(points: List<SpeedRampPoint>) {
        val clipId = resolveTargetClipId() ?: return
        _selectedClipId.value = clipId
        repository.updateClipSpeedRamp(clipId, points)
        _undoToastMessage.value = if (points.isEmpty()) {
            "Cleared Speed Ramp"
        } else {
            "Applied ${points.size}-point Speed Ramp"
        }
        syncCurrentProjectToCloud()
    }

    fun autoCaptionFromAudioTracks(styleTheme: String = "Bold Highlight", context: Context? = null) {
        val proj = currentProject.value
        val audioTracksClips = proj.tracks
            .filter { it.type == TrackType.AUDIO }
            .flatMap { it.clips }
        val audibleVideoClips = proj.tracks
            .filter { it.type == TrackType.MAIN_VIDEO || it.type == TrackType.OVERLAY }
            .flatMap { it.clips }
            .filter { it.volume > 0.05f }

        val combinedAudio = (audioTracksClips + audibleVideoClips)
            .sortedBy { it.startTimeMs }

        val sceneSummary = if (combinedAudio.isNotEmpty()) {
            combinedAudio.joinToString("; ") { clip ->
                val sec = String.format(java.util.Locale.US, "%.1fs", clip.durationMs / 1000f)
                val peaks = clip.waveformSamples.count { it > 0.6f }
                "${clip.title} ($sec, $peaks vocal/beat peaks)"
            }
        } else {
            selectedClipId.value?.let { proj.findClip(it)?.title } ?: proj.title
        }
        val baseStartMs = combinedAudio.firstOrNull()?.startTimeMs ?: playbackEngine.currentTimeMs.value
        val visualClip = resolveTargetClipId()?.let { proj.findClip(it) }
            ?: audibleVideoClips.firstOrNull()

        viewModelScope.launch {
            _isAiProcessing.value = true
            _aiSuccessFeedback.value = null
            _aiStatusMessage.value = "Synthesizing Gemini captions for ${combinedAudio.size.coerceAtLeast(1)} audio track(s)..."
            var frameBmp: Bitmap? = null
            try {
                frameBmp = extractClipFrameBitmap(context, visualClip)
                val captions = aiToolsManager.generateKineticCaptions(
                    sceneDescription = sceneSummary,
                    styleTheme = styleTheme,
                    frameBitmap = frameBmp
                )
                repository.addCaptionsToProject(captions, baseTimeMs = baseStartMs)
                playbackEngine.setDuration(currentProject.value.durationMs)
                _aiSuccessFeedback.value = "Auto-captioned ${captions.size} lines with Gemini"
                _aiStatusMessage.value = null
                _undoToastMessage.value = "Generated ${captions.size} Gemini captions"
                syncCurrentProjectToCloud()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = "Auto-caption error: ${e.message ?: "Request failed"}"
                _aiStatusMessage.value = msg
                _undoToastMessage.value = msg
            } finally {
                if (frameBmp != null && !frameBmp.isRecycled) frameBmp.recycle()
                _isAiProcessing.value = false
            }
        }
    }

    fun saveExportPreset(
        name: String,
        resolution: ExportResolution,
        frameRate: FrameRate,
        bitrateMbps: Float
    ) {
        val cleanName = name.trim().ifBlank { "${resolution.label} ${frameRate.fps}fps" }
        val preset = ExportPreset(
            name = cleanName,
            resolution = resolution,
            frameRate = frameRate,
            bitrateMbps = bitrateMbps.coerceIn(2f, 60f),
            isBuiltIn = false
        )
        _exportPresets.value = _exportPresets.value + preset
        _undoToastMessage.value = "Saved preset '$cleanName'"
    }

    fun addProjectToBatchQueue(
        project: Project,
        resolution: ExportResolution,
        frameRate: FrameRate,
        bitrateMbps: Float
    ) {
        val job = BatchExportJob(
            projectId = project.id,
            projectTitle = project.title,
            resolution = resolution,
            frameRate = frameRate,
            bitrateMbps = bitrateMbps.coerceIn(2f, 60f),
            status = "Queued",
            progress = 0f
        )
        _batchExportQueue.value = _batchExportQueue.value + job
        _undoToastMessage.value = "Queued '${project.title}' for batch export"
    }

    fun removeBatchJob(jobId: String) {
        _batchExportQueue.value = _batchExportQueue.value.filterNot { it.id == jobId }
    }

    fun runBatchExportQueue(context: Context) {
        if (_isBatchExporting.value) return
        val queued = _batchExportQueue.value.filter { it.status == "Queued" || it.status.startsWith("Failed") }
        if (queued.isEmpty()) return
        _isBatchExporting.value = true
        viewModelScope.launch {
            try {
                for (job in queued) {
                    val targetProject = allProjects.value.find { it.id == job.projectId }
                        ?: currentProject.value.takeIf { it.id == job.projectId }
                    if (targetProject == null) {
                        _batchExportQueue.value = _batchExportQueue.value.map {
                            if (it.id == job.id) it.copy(status = "Failed: Project missing") else it
                        }
                        continue
                    }
                    _batchExportQueue.value = _batchExportQueue.value.map {
                        if (it.id == job.id) it.copy(status = "Rendering...", progress = 0.02f) else it
                    }
                    try {
                        val res = VideoExporter.exportProjectToMp4(
                            context = context,
                            project = targetProject,
                            resolution = job.resolution,
                            frameRate = job.frameRate,
                            bitrateMbpsOverride = job.bitrateMbps
                        ) { prog, _, _ ->
                            _batchExportQueue.value = _batchExportQueue.value.map {
                                if (it.id == job.id) it.copy(progress = prog.coerceIn(0f, 1f)) else it
                            }
                        }
                        _batchExportQueue.value = _batchExportQueue.value.map {
                            if (it.id == job.id) {
                                it.copy(
                                    status = "Completed",
                                    progress = 1f,
                                    outputPath = res.localFile.absolutePath
                                )
                            } else it
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        _batchExportQueue.value = _batchExportQueue.value.map {
                            if (it.id == job.id) it.copy(status = "Failed: ${e.message ?: "Error"}") else it
                        }
                    }
                }
                _undoToastMessage.value = "Batch export finished"
            } finally {
                _isBatchExporting.value = false
            }
        }
    }

    fun toggleHardwareAcceleration() {
        setHardwareAccelerationEnabled(!renderPipeline.hardwareAccelerationEnabled.value)
    }

    fun setHardwareAccelerationEnabled(enabled: Boolean) {
        renderPipeline.setHardwareAccelerationEnabled(enabled)
        _undoToastMessage.value = if (enabled) "Hardware GPU Pipeline On" else "CPU Compatibility Mode"
    }

    fun setPreviewRenderScale(scale: PreviewRenderScale) {
        renderPipeline.setPreviewRenderScale(scale)
        _undoToastMessage.value = "Preview Quality: ${scale.label}"
    }

    fun cyclePreviewRenderScale() {
        val next = renderPipeline.cyclePreviewRenderScale()
        _undoToastMessage.value = "Preview Quality: ${next.label}"
    }

    fun refreshDownloadedVideoClips(context: Context) {
        viewModelScope.launch(Dispatchers.IO) {
            _downloadedClipUris.value = VideoLibraryDownloadStore.getDownloadedUriMap(context)
        }
    }

    fun retryVideoLibrarySync() {
        _videoLibraryError.value = null
        _videoLibraryRetryTrigger.value = _videoLibraryRetryTrigger.value + 1
    }

    fun unlockVideoLibraryAdmin(
        adminKey: String,
        onResult: (Result<Unit>) -> Unit = {}
    ) {
        if (!VideoLibraryAdminManager.verifyAdminKey(adminKey)) {
            onResult(Result.failure(IllegalArgumentException("Incorrect admin key.")))
            return
        }
        val repo = videoLibraryRepository
        if (repo != null && currentUserId != null) {
            viewModelScope.launch {
                _isVideoLibraryBusy.value = true
                try {
                    val res = repo.unlockAdmin(adminKey)
                    if (res.isSuccess) {
                        _undoToastMessage.value = "Video Library Admin Unlocked"
                    }
                    onResult(res)
                } finally {
                    _isVideoLibraryBusy.value = false
                }
            }
        } else {
            _localAdminUnlocked.value = true
            _undoToastMessage.value = "Video Library Admin Unlocked"
            onResult(Result.success(Unit))
        }
    }

    fun lockVideoLibraryAdmin(onResult: (Result<Unit>) -> Unit = {}) {
        val repo = videoLibraryRepository
        if (repo != null && currentUserId != null) {
            viewModelScope.launch {
                _isVideoLibraryBusy.value = true
                try {
                    val res = repo.lockAdmin()
                    if (res.isSuccess) {
                        _undoToastMessage.value = "Video Library Admin Locked"
                    }
                    onResult(res)
                } finally {
                    _isVideoLibraryBusy.value = false
                }
            }
        } else {
            _localAdminUnlocked.value = false
            _undoToastMessage.value = "Video Library Admin Locked"
            onResult(Result.success(Unit))
        }
    }

    fun addVideoLibraryUrlClip(
        title: String,
        description: String,
        category: String,
        videoUrl: String,
        onResult: (Result<VideoLibraryClip>) -> Unit = {}
    ) {
        val repo = videoLibraryRepository
        if (repo != null && currentUserId != null) {
            viewModelScope.launch {
                _isVideoLibraryBusy.value = true
                try {
                    val res = repo.addVideoFromUrl(
                        title = title,
                        description = description,
                        category = category,
                        videoUrl = videoUrl
                    )
                    if (res.isSuccess) {
                        _undoToastMessage.value = "Added '${res.getOrNull()?.title}' to Video Library"
                    }
                    onResult(res)
                } finally {
                    _isVideoLibraryBusy.value = false
                }
            }
        } else {
            if (!_localAdminUnlocked.value) {
                onResult(Result.failure(SecurityException("Admin key required to add videos.")))
                return
            }
            val cleanTitle = title.trim()
            if (cleanTitle.isEmpty()) {
                onResult(Result.failure(IllegalArgumentException("Clip name cannot be empty.")))
                return
            }
            val cleanUrl = videoUrl.trim()
            if (!cleanUrl.startsWith("https://") && !cleanUrl.startsWith("http://")) {
                onResult(Result.failure(IllegalArgumentException("Enter a valid https:// or http:// video URL.")))
                return
            }
            val clip = VideoLibraryClip(
                id = "clip_${UUID.randomUUID().toString().replace("-", "").take(16)}",
                title = cleanTitle.take(120),
                description = description.trim().take(500),
                category = VideoLibraryCategory.normalize(category),
                videoUrl = cleanUrl.take(1000),
                sourceKind = VideoLibraryClip.SOURCE_KIND_URL,
                uploadedByUid = currentUserId ?: "local_admin",
                visibility = VideoLibraryClip.VISIBILITY_PUBLIC
            )
            _localVideoLibraryClips.value = listOf(clip) + _localVideoLibraryClips.value
            onResult(Result.success(clip))
        }
    }

    fun addVideoLibraryUriClip(
        context: Context,
        uri: Uri,
        title: String,
        description: String,
        category: String,
        onProgress: (Float) -> Unit = {},
        onResult: (Result<VideoLibraryClip>) -> Unit = {}
    ) {
        val repo = videoLibraryRepository
        if (repo != null && currentUserId != null) {
            viewModelScope.launch {
                _isVideoLibraryBusy.value = true
                try {
                    val res = repo.addVideoFromUri(
                        context = context,
                        uri = uri,
                        title = title,
                        description = description,
                        category = category,
                        onUploadProgress = onProgress
                    )
                    if (res.isSuccess) {
                        _undoToastMessage.value = "Uploaded '${res.getOrNull()?.title}' to Video Library"
                    }
                    onResult(res)
                } finally {
                    _isVideoLibraryBusy.value = false
                }
            }
        } else {
            if (!_localAdminUnlocked.value) {
                onResult(Result.failure(SecurityException("Admin key required to add videos.")))
                return
            }
            val cleanTitle = title.trim()
            if (cleanTitle.isEmpty()) {
                onResult(Result.failure(IllegalArgumentException("Clip name cannot be empty.")))
                return
            }
            val clip = VideoLibraryClip(
                id = "clip_${UUID.randomUUID().toString().replace("-", "").take(16)}",
                title = cleanTitle.take(120),
                description = description.trim().take(500),
                category = VideoLibraryCategory.normalize(category),
                videoUrl = null,
                sourceKind = VideoLibraryClip.SOURCE_KIND_FIRESTORE_CHUNKS,
                uploadedByUid = currentUserId ?: "local_admin",
                visibility = VideoLibraryClip.VISIBILITY_PUBLIC
            )
            _localVideoLibraryClips.value = listOf(clip) + _localVideoLibraryClips.value
            onResult(Result.success(clip))
        }
    }

    fun updateVideoLibraryClipMetadata(
        clipId: String,
        title: String,
        description: String,
        category: String,
        onResult: (Result<Unit>) -> Unit = {}
    ) {
        val repo = videoLibraryRepository
        if (repo != null && currentUserId != null) {
            viewModelScope.launch {
                _isVideoLibraryBusy.value = true
                try {
                    val res = repo.updateClipMetadata(
                        clipId = clipId,
                        title = title,
                        description = description,
                        category = category
                    )
                    if (res.isSuccess) {
                        _undoToastMessage.value = "Updated '${title.trim()}'"
                    }
                    onResult(res)
                } finally {
                    _isVideoLibraryBusy.value = false
                }
            }
        } else {
            if (!_localAdminUnlocked.value) {
                onResult(Result.failure(SecurityException("Admin key required to edit clips.")))
                return
            }
            val cleanTitle = title.trim()
            if (cleanTitle.isEmpty()) {
                onResult(Result.failure(IllegalArgumentException("Clip name cannot be empty.")))
                return
            }
            _localVideoLibraryClips.value = _localVideoLibraryClips.value.map { clip ->
                if (clip.id == clipId) {
                    clip.copy(
                        title = cleanTitle.take(120),
                        description = description.trim().take(500),
                        category = VideoLibraryCategory.normalize(category)
                    )
                } else clip
            }
            onResult(Result.success(Unit))
        }
    }

    fun deleteVideoLibraryClip(
        clip: VideoLibraryClip,
        context: Context? = null,
        onResult: (Result<Unit>) -> Unit = {}
    ) {
        val repo = videoLibraryRepository
        if (repo != null && currentUserId != null) {
            viewModelScope.launch {
                _isVideoLibraryBusy.value = true
                try {
                    val res = repo.deleteClip(clip)
                    if (res.isSuccess) {
                        if (context != null) {
                            VideoLibraryDownloadStore.removeDownloadRecord(context, clip.id)
                            _downloadedClipUris.value = _downloadedClipUris.value - clip.id
                        }
                        _undoToastMessage.value = "Deleted '${clip.title}'"
                    }
                    onResult(res)
                } finally {
                    _isVideoLibraryBusy.value = false
                }
            }
        } else {
            if (!_localAdminUnlocked.value) {
                onResult(Result.failure(SecurityException("Admin key required to delete clips.")))
                return
            }
            _localVideoLibraryClips.value = _localVideoLibraryClips.value.filterNot { it.id == clip.id }
            if (context != null) {
                VideoLibraryDownloadStore.removeDownloadRecord(context, clip.id)
                _downloadedClipUris.value = _downloadedClipUris.value - clip.id
            }
            onResult(Result.success(Unit))
        }
    }

    fun downloadVideoLibraryClip(
        context: Context,
        clip: VideoLibraryClip,
        onResult: (Result<Uri>) -> Unit = {}
    ) {
        val repo = videoLibraryRepository
        if (repo == null || currentUserId == null) {
            onResult(Result.failure(IllegalStateException("Sign in with Google to download shared clips.")))
            return
        }
        if (_downloadingClipProgress.value.containsKey(clip.id)) return
        viewModelScope.launch {
            _downloadingClipProgress.value = _downloadingClipProgress.value + (clip.id to 0.05f)
            try {
                val res = repo.downloadClipToDevice(context, clip) { prog ->
                    _downloadingClipProgress.value = _downloadingClipProgress.value + (clip.id to prog.coerceIn(0.05f, 1f))
                }
                res.getOrNull()?.let { savedUri ->
                    _downloadedClipUris.value = _downloadedClipUris.value + (clip.id to savedUri.toString())
                    _undoToastMessage.value = "Downloaded '${clip.title}'"
                }
                onResult(res)
            } finally {
                _downloadingClipProgress.value = _downloadingClipProgress.value - clip.id
            }
        }
    }

    fun importDownloadedVideoClipToTimeline(
        clip: VideoLibraryClip,
        localUri: Uri
    ) {
        val clipDuration = clip.durationMs.takeIf { it > 0L }?.coerceIn(1000L, 120_000L) ?: 5000L
        val editorClip = ClipItem(
            title = clip.title,
            type = com.example.model.ClipType.VIDEO_SAMPLE,
            mediaUri = localUri.toString(),
            startTimeMs = playbackEngine.currentTimeMs.value,
            durationMs = clipDuration
        )
        onAddLayerClipConfirmed(editorClip)
    }

    override fun onCleared() {
        super.onCleared()
        ramCacheJob?.cancel()
        renderPipeline.release()
        audioSynthesizerEngine.release()
        voiceOverRecorderEngine.release()
    }

    private companion object {
        const val TAG = "EditorViewModel"
    }
}
