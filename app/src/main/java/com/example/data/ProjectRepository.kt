package com.example.data

import com.example.data.local.ProjectDao
import com.example.data.local.ProjectEntity
import com.example.data.local.ProjectJsonCodec
import com.example.data.local.ProjectMappers
import com.example.engine.KeyframeEvaluator
import com.example.model.AnimatableProperty
import com.example.model.AspectRatio
import com.example.model.ClipItem
import com.example.model.EasingType
import com.example.model.ExportResolution
import com.example.model.Keyframe
import com.example.model.KeyframeTrack
import com.example.model.MarketplaceItem
import com.example.model.MaskConfig
import com.example.model.MaskKeyframe
import com.example.model.MusicTrack
import com.example.model.Project
import com.example.model.ReviewItem
import com.example.model.Track
import com.example.model.TrackType
import com.example.model.VideoEffect
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import java.util.Collections
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

class ProjectRepository(
    private val projectDao: ProjectDao? = null,
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.IO + SupervisorJob()),
    private val seedSampleProjects: Boolean = false
) {
    private val emptyDraftProject = Project(
        id = "__empty_draft__",
        title = "Untitled Project",
        aspectRatio = AspectRatio.PORTRAIT_9_16,
        durationMs = 10_000L,
        tracks = listOf(
            Track(
                name = "Main Video",
                type = TrackType.MAIN_VIDEO,
                clips = emptyList()
            )
        )
    )

    // In-memory full Project models cache (no auto-seeded random projects unless explicitly requested)
    private val _projects = MutableStateFlow<List<Project>>(
        if (seedSampleProjects) SampleProjects.getAllInitialProjects() else emptyList()
    )
    val projects: StateFlow<List<Project>> = _projects.asStateFlow()

    private val _currentProject = MutableStateFlow<Project>(
        _projects.value.firstOrNull() ?: emptyDraftProject
    )
    val currentProject: StateFlow<Project> = _currentProject.asStateFlow()

    // Fallback in-memory entities if projectDao is null (e.g. lightweight tests)
    private val _fallbackEntities = MutableStateFlow<List<ProjectEntity>>(
        if (seedSampleProjects) ProjectMappers.getInitialEntities() else emptyList()
    )

    // Room Database Flow of project entities for the landing view
    val savedProjectEntities: Flow<List<ProjectEntity>> = projectDao?.getAllProjects() ?: _fallbackEntities.asStateFlow()

    // Marketplace state
    private val _marketplaceItems = MutableStateFlow<List<MarketplaceItem>>(SampleMarketplaceData.getInitialMarketplaceItems())
    val marketplaceItems: StateFlow<List<MarketplaceItem>> = _marketplaceItems.asStateFlow()

    // Royalty-free Music Library state
    private val _musicTracks = MutableStateFlow<List<MusicTrack>>(SampleMusicLibrary.getAllTracks())
    val musicTracks: StateFlow<List<MusicTrack>> = _musicTracks.asStateFlow()

    // Action Stack for global Undo & Redo
    val actionStack = ActionStack()
    val canUndo: StateFlow<Boolean> = actionStack.canUndo
    val canRedo: StateFlow<Boolean> = actionStack.canRedo
    val lastUndoDescription: StateFlow<String?> = actionStack.lastUndoDescription
    val lastRedoDescription: StateFlow<String?> = actionStack.lastRedoDescription

    private val locallyDeletedIds = Collections.synchronizedSet(mutableSetOf<String>())
    private val unacknowledgedLocalEdits = ConcurrentHashMap<String, Long>()
    private val updateLock = Any()
    private var deferredPersistJob: Job? = null

    fun markProjectSyncedToCloud(projectId: String, syncedUpdatedAt: Long) {
        val currentDirtyTs = unacknowledgedLocalEdits[projectId] ?: return
        if (currentDirtyTs <= syncedUpdatedAt) {
            unacknowledgedLocalEdits.remove(projectId, currentDirtyTs)
        }
    }

    init {
        if (projectDao != null) {
            scope.launch {
                if (seedSampleProjects) {
                    if (projectDao.getProjectCount() == 0) {
                        projectDao.insertProjects(ProjectMappers.getInitialEntities())
                    }
                } else {
                    // Remove any previously auto-seeded random sample projects user didn't create
                    SampleProjects.SEEDED_SAMPLE_IDS.forEach { sampleId ->
                        projectDao.deleteProjectById(sampleId)
                    }
                }
            }
            // Synchronize in-memory list whenever Room database changes
            projectDao.getAllProjects().onEach { entities ->
                val visibleEntities = if (seedSampleProjects) {
                    entities
                } else {
                    entities.filterNot { it.id in SampleProjects.SEEDED_SAMPLE_IDS }
                }
                val currentMemoryProjects = _projects.value
                val updatedProjects = visibleEntities.map { entity ->
                    val existing = currentMemoryProjects.find { it.id == entity.id }
                    ProjectMappers.toProject(entity, existing)
                }
                _projects.value = updatedProjects
                val cur = _currentProject.value
                val matchingCur = updatedProjects.find { it.id == cur.id }
                if (matchingCur != null && matchingCur.title != cur.title && matchingCur.updatedAt >= cur.updatedAt) {
                    _currentProject.value = cur.copy(title = matchingCur.title, updatedAt = matchingCur.updatedAt)
                } else if (cur.id == emptyDraftProject.id &&
                    cur.tracks.none { it.clips.isNotEmpty() } &&
                    updatedProjects.isNotEmpty()
                ) {
                    _currentProject.value = updatedProjects.first()
                }
            }.launchIn(scope)
        }
    }

    private fun mergeEntitiesNonDestructive(
        localEntities: List<ProjectEntity>,
        cloudEntities: List<ProjectEntity>
    ): Pair<List<ProjectEntity>, List<Project>> {
        val visibleLocal = localEntities.filterNot {
            (!seedSampleProjects && it.id in SampleProjects.SEEDED_SAMPLE_IDS) || it.id in locallyDeletedIds
        }
        val visibleCloud = cloudEntities.filterNot {
            (!seedSampleProjects && it.id in SampleProjects.SEEDED_SAMPLE_IDS) || it.id in locallyDeletedIds
        }
        val localById = visibleLocal.associateBy { it.id }
        val cloudById = visibleCloud.associateBy { it.id }
        val allIds = (localById.keys + cloudById.keys).distinct()
        val currentMemoryProjects = _projects.value

        val mergedEntities = mutableListOf<ProjectEntity>()
        val toUpload = mutableListOf<Project>()

        for (id in allIds) {
            val local = localById[id]
            val cloud = cloudById[id]
            when {
                local != null && cloud == null -> {
                    mergedEntities.add(local)
                    toUpload.add(ProjectMappers.toProject(local, currentMemoryProjects.find { it.id == id }))
                }
                local == null && cloud != null -> {
                    mergedEntities.add(cloud)
                }
                local != null && cloud != null -> {
                    val hasUnackedLocalEdit = unacknowledgedLocalEdits[id] != null &&
                        abs(cloud.updatedAt - local.updatedAt) < 60_000L
                    val localClipCount = currentMemoryProjects.find { it.id == id }
                        ?.tracks?.sumOf { it.clips.size }
                        ?: ProjectJsonCodec.decode(local.projectJson)?.tracks?.sumOf { it.clips.size }
                        ?: 0
                    val cloudClipCount = ProjectJsonCodec.decode(cloud.projectJson)
                        ?.tracks?.sumOf { it.clips.size }
                        ?: 0
                    val localWins = when {
                        hasUnackedLocalEdit -> true
                        local.updatedAt > cloud.updatedAt -> true
                        local.updatedAt == cloud.updatedAt -> localClipCount >= cloudClipCount
                        else -> false
                    }
                    if (localWins) {
                        val safeEntity = if (local.projectJson.isBlank() && cloud.projectJson.isNotBlank()) {
                            local.copy(projectJson = cloud.projectJson)
                        } else local
                        mergedEntities.add(safeEntity)
                        toUpload.add(ProjectMappers.toProject(safeEntity, currentMemoryProjects.find { it.id == id }))
                    } else {
                        val safeEntity = if (cloud.projectJson.isBlank() && local.projectJson.isNotBlank()) {
                            cloud.copy(projectJson = local.projectJson)
                        } else cloud
                        mergedEntities.add(safeEntity)
                    }
                }
            }
        }
        return mergedEntities.sortedByDescending { it.updatedAt } to toUpload
    }

    private fun applyMergedEntities(mergedEntities: List<ProjectEntity>) {
        val currentMemoryProjects = _projects.value
        val updatedProjects = mergedEntities.map { entity ->
            val existing = currentMemoryProjects.find { it.id == entity.id }
            ProjectMappers.toProject(entity, existing)
        }
        _projects.value = updatedProjects

        val cur = _currentProject.value
        val curHasClips = cur.tracks.any { it.clips.isNotEmpty() }
        val matchingCur = updatedProjects.find { it.id == cur.id }
        if (matchingCur != null) {
            val matchingHasClips = matchingCur.tracks.any { it.clips.isNotEmpty() }
            val localEditProtected = unacknowledgedLocalEdits[cur.id] != null &&
                curHasClips && !matchingHasClips
            if (!localEditProtected && (
                    matchingCur.updatedAt > cur.updatedAt ||
                    matchingCur.tracks != cur.tracks ||
                    matchingCur.title != cur.title
                )
            ) {
                _currentProject.value = if (matchingHasClips || !curHasClips) {
                    matchingCur
                } else {
                    cur.copy(title = matchingCur.title, updatedAt = matchingCur.updatedAt)
                }
            }
        } else if (cur.id == emptyDraftProject.id && curHasClips) {
            // Preserve edits started on an unsaved draft instead of discarding them
            updateCurrentProject(cur)
        } else if (updatedProjects.isNotEmpty()) {
            actionStack.clear()
            _currentProject.value = updatedProjects.first()
        } else {
            actionStack.clear()
            _currentProject.value = emptyDraftProject
        }
    }

    suspend fun mergeFromCloud(cloudEntities: List<ProjectEntity>): List<Project> {
        val dbSnapshot = projectDao?.getAllProjectsSnapshot() ?: _fallbackEntities.value
        val memoryEntities = _projects.value
            .filter { it.id != emptyDraftProject.id }
            .map { ProjectMappers.toEntity(it) }
        val combinedLocal = (dbSnapshot + memoryEntities)
            .groupBy { it.id }
            .values
            .map { group -> group.maxBy { it.updatedAt } }

        val (mergedEntities, toUpload) = mergeEntitiesNonDestructive(combinedLocal, cloudEntities)
        applyMergedEntities(mergedEntities)

        if (projectDao != null) {
            if (mergedEntities.isNotEmpty()) {
                projectDao.insertProjects(mergedEntities)
            }
        } else {
            _fallbackEntities.value = mergedEntities
        }
        return toUpload
    }

    fun syncFromCloud(cloudEntities: List<ProjectEntity>) {
        val memoryEntities = _projects.value
            .filter { it.id != emptyDraftProject.id }
            .map { ProjectMappers.toEntity(it) }
        val combinedLocal = (_fallbackEntities.value + memoryEntities)
            .groupBy { it.id }
            .values
            .map { group -> group.maxBy { it.updatedAt } }

        val (mergedEntities, _) = mergeEntitiesNonDestructive(combinedLocal, cloudEntities)
        applyMergedEntities(mergedEntities)

        if (projectDao != null) {
            if (mergedEntities.isNotEmpty()) {
                scope.launch {
                    projectDao.insertProjects(mergedEntities)
                }
            }
        } else {
            _fallbackEntities.value = mergedEntities
        }
    }

    fun selectProject(projectId: String) {
        val found = _projects.value.find { it.id == projectId }
        if (found != null) {
            actionStack.clear()
            _currentProject.value = found
        }
    }

    fun updateCurrentProject(
        updated: Project,
        actionDescription: String? = null,
        coalesceIntervalMs: Long = 0L,
        deferPersistence: Boolean = false
    ) {
        val newUpdated = synchronized(updateLock) {
            val cur = _currentProject.value
            if (actionDescription != null) {
                actionStack.pushAction(actionDescription, cur, coalesceIntervalMs)
            }
            val wasEmptyDraft = updated.id == emptyDraftProject.id
            val resolvedId = if (wasEmptyDraft) UUID.randomUUID().toString() else updated.id
            val now = System.currentTimeMillis().coerceAtLeast(cur.updatedAt + 1L)
            val resolved = updated.copy(id = resolvedId, updatedAt = now)
            unacknowledgedLocalEdits[resolved.id] = now
            _currentProject.value = resolved
            val existsInList = _projects.value.any { it.id == resolved.id }
            _projects.value = if (existsInList) {
                _projects.value.map { if (it.id == resolved.id) resolved else it }
            } else {
                listOf(resolved) + _projects.value
            }
            resolved
        }

        // Persist update in Room Database (defer JSON encoding + SQLite insert during continuous drags)
        if (projectDao != null) {
            deferredPersistJob?.cancel()
            if (deferPersistence) {
                deferredPersistJob = scope.launch {
                    delay(120L)
                    val latest = _currentProject.value
                    val toSave = if (latest.id == newUpdated.id) latest else newUpdated
                    val entity = ProjectMappers.toEntity(toSave)
                    projectDao.insertProject(entity)
                }
            } else {
                val entity = ProjectMappers.toEntity(newUpdated)
                scope.launch {
                    projectDao.insertProject(entity)
                }
            }
        } else {
            val entity = ProjectMappers.toEntity(newUpdated)
            val fallbackHas = _fallbackEntities.value.any { it.id == entity.id }
            _fallbackEntities.value = if (fallbackHas) {
                _fallbackEntities.value.map { if (it.id == entity.id) entity else it }
            } else {
                listOf(entity) + _fallbackEntities.value
            }
        }
    }

    fun renameProject(projectId: String, newTitle: String) {
        val trimmed = newTitle.trim()
        if (trimmed.isEmpty()) return
        val now = System.currentTimeMillis()

        // 1. Update in Room Database
        if (projectDao != null) {
            scope.launch {
                projectDao.renameProject(projectId, trimmed, now)
            }
        } else {
            _fallbackEntities.value = _fallbackEntities.value.map {
                if (it.id == projectId) it.copy(title = trimmed, updatedAt = now) else it
            }
        }

        // 2. Update in memory
        _projects.value = _projects.value.map {
            if (it.id == projectId) it.copy(title = trimmed, updatedAt = now) else it
        }
        if (_currentProject.value.id == projectId) {
            _currentProject.value = _currentProject.value.copy(title = trimmed, updatedAt = now)
        }
    }

    fun deleteProject(projectId: String) {
        locallyDeletedIds.add(projectId)
        // 1. Delete from Room Database
        if (projectDao != null) {
            scope.launch {
                projectDao.deleteProjectById(projectId)
            }
        } else {
            _fallbackEntities.value = _fallbackEntities.value.filter { it.id != projectId }
        }

        // 2. Remove from memory
        val remaining = _projects.value.filter { it.id != projectId }
        _projects.value = remaining
        if (_currentProject.value.id == projectId) {
            actionStack.clear()
            _currentProject.value = remaining.firstOrNull() ?: emptyDraftProject
        }
    }

    fun duplicateProject(projectId: String) {
        val source = _projects.value.find { it.id == projectId } ?: return
        val newId = UUID.randomUUID().toString()
        val duplicated = source.copy(
            id = newId,
            title = "${source.title} (Copy)",
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis()
        )
        createNewProject(duplicated)
    }

    fun undo(): String? {
        val result = actionStack.undo(_currentProject.value) ?: return null
        val (restored, desc) = result
        _currentProject.value = restored
        _projects.value = _projects.value.map { if (it.id == restored.id) restored else it }
        val entity = ProjectMappers.toEntity(restored)
        if (projectDao != null) {
            scope.launch { projectDao.insertProject(entity) }
        } else {
            _fallbackEntities.value = _fallbackEntities.value.map { if (it.id == entity.id) entity else it }
        }
        return desc
    }

    fun redo(): String? {
        val result = actionStack.redo(_currentProject.value) ?: return null
        val (restored, desc) = result
        _currentProject.value = restored
        _projects.value = _projects.value.map { if (it.id == restored.id) restored else it }
        val entity = ProjectMappers.toEntity(restored)
        if (projectDao != null) {
            scope.launch { projectDao.insertProject(entity) }
        } else {
            _fallbackEntities.value = _fallbackEntities.value.map { if (it.id == entity.id) entity else it }
        }
        return desc
    }

    fun createNewProject(project: Project) {
        locallyDeletedIds.remove(project.id)
        val updatedList = listOf(project) + _projects.value
        _projects.value = updatedList
        actionStack.clear()
        _currentProject.value = project

        val entity = ProjectMappers.toEntity(project)
        if (projectDao != null) {
            scope.launch {
                projectDao.insertProject(entity)
            }
        } else {
            _fallbackEntities.value = listOf(entity) + _fallbackEntities.value
        }
    }

    fun addClipToTrack(trackId: String, clip: ClipItem) {
        val cur = _currentProject.value
        val lowerHint = (clip.mediaUri ?: clip.title).lowercase(Locale.US).substringBefore('?')
        val ext = lowerHint.substringAfterLast('.', "")
        val isStillImage = clip.type == com.example.model.ClipType.VIDEO_SAMPLE &&
            (ext in setOf("png", "jpg", "jpeg", "webp", "heic", "heif", "gif", "bmp") ||
                lowerHint.contains("/images/") ||
                lowerHint.contains("/imported_media/images/") ||
                clip.colorHex == 0x00000000L)
        val mainTrack = cur.tracks.find { it.type == TrackType.MAIN_VIDEO }
        val mainHasOverlap = mainTrack?.clips?.any { existing ->
            existing.startTimeMs < clip.endTimeMs && clip.startTimeMs < existing.endTimeMs
        } == true

        val desiredType = when (clip.type) {
            com.example.model.ClipType.AUDIO -> TrackType.AUDIO
            com.example.model.ClipType.TEXT,
            com.example.model.ClipType.SHAPE,
            com.example.model.ClipType.STICKER,
            com.example.model.ClipType.MODEL_3D -> TrackType.TEXT_STICKER
            com.example.model.ClipType.ADJUSTMENT,
            com.example.model.ClipType.NULL_OBJECT,
            com.example.model.ClipType.CAMERA,
            com.example.model.ClipType.LIGHT -> TrackType.EFFECTS
            com.example.model.ClipType.VIDEO_SAMPLE -> {
                if (isStillImage && mainHasOverlap) TrackType.OVERLAY else TrackType.MAIN_VIDEO
            }
            else -> TrackType.MAIN_VIDEO
        }
        val targetTrack = cur.tracks.find { it.id == trackId }
            ?: cur.tracks.find { it.type == desiredType }

        val resolvedTrackType = targetTrack?.type ?: desiredType
        val allExistingClips = cur.tracks.flatMap { it.clips }
        val hasCustomZOrder = allExistingClips.any { it.zOrder != 0 }
        val resolvedZOrder = if (clip.zOrder != 0 || !hasCustomZOrder) {
            clip.zOrder
        } else if (resolvedTrackType == TrackType.MAIN_VIDEO) {
            minOf(0, allExistingClips.minOfOrNull { it.zOrder } ?: 0)
        } else {
            (allExistingClips.maxOfOrNull { it.zOrder } ?: 0) + 1
        }
        val normalizedClip = if (clip.zOrder == resolvedZOrder) clip else clip.copy(zOrder = resolvedZOrder)

        val finalClip: ClipItem
        val updatedTracks = if (targetTrack != null) {
            finalClip = if (normalizedClip.trackId == targetTrack.id) normalizedClip else normalizedClip.copy(trackId = targetTrack.id)
            cur.tracks.map { track ->
                if (track.id == targetTrack.id) {
                    track.copy(clips = track.clips + finalClip)
                } else track
            }
        } else {
            val newTrackId = "track_${desiredType.name.lowercase()}_${UUID.randomUUID().toString().take(4)}"
            finalClip = normalizedClip.copy(trackId = newTrackId)
            val newTrack = Track(
                id = newTrackId,
                name = desiredType.label,
                type = desiredType,
                clips = listOf(finalClip)
            )
            cur.tracks + newTrack
        }
        val updatedDurationMs = maxOf(cur.durationMs, finalClip.endTimeMs)
        val label = if (clip.title.isNotBlank()) "Add '${clip.title}'" else "Add ${clip.type.label}"
        updateCurrentProject(cur.copy(tracks = updatedTracks, durationMs = updatedDurationMs), label)
    }

    fun addQuickTextClip(
        text: String = "Tap to edit text",
        playheadTimeMs: Long
    ): ClipItem {
        val newClip = ClipItem(
            id = UUID.randomUUID().toString(),
            trackId = "",
            title = text.take(28).ifBlank { "New Text" },
            type = com.example.model.ClipType.TEXT,
            startTimeMs = playheadTimeMs.coerceAtLeast(0L),
            durationMs = 4000L,
            textConfig = com.example.model.TextConfig(
                text = text.ifBlank { "Tap to edit text" },
                fontSizeSp = 30f,
                textColor = 0xFFFFFFFF,
                isBold = true,
                strokeColor = 0xFF000000,
                strokeWidth = 3f,
                shadowEnabled = true
            )
        )
        addClipToTrack("", newClip)
        return _currentProject.value.findClip(newClip.id) ?: newClip
    }

    fun updateClip(
        clipId: String,
        actionDescription: String? = "Edit Clip",
        coalesceIntervalMs: Long = 0L,
        deferPersistence: Boolean = false,
        transform: (ClipItem) -> ClipItem
    ) {
        synchronized(updateLock) {
            val cur = _currentProject.value
            val updatedTracks = cur.tracks.map { track ->
                val updatedClips = track.clips.map { clip ->
                    if (clip.id == clipId) transform(clip) else clip
                }
                track.copy(clips = updatedClips)
            }
            updateCurrentProject(
                updated = cur.copy(tracks = updatedTracks),
                actionDescription = actionDescription,
                coalesceIntervalMs = coalesceIntervalMs,
                deferPersistence = deferPersistence
            )
        }
    }

    fun splitClipAtPlayhead(clipId: String, splitTimeMs: Long) {
        val cur = _currentProject.value
        val updatedTracks = cur.tracks.map { track ->
            val clip = track.clips.find { it.id == clipId }
            if (clip != null && splitTimeMs > clip.startTimeMs && splitTimeMs < clip.endTimeMs) {
                val firstDuration = splitTimeMs - clip.startTimeMs
                val secondDuration = clip.endTimeMs - splitTimeMs

                val firstClip = clip.copy(
                    durationMs = firstDuration,
                    beatMarkersMs = clip.beatMarkersMs.filter { it < firstDuration }
                )
                val secondClip = clip.copy(
                    id = UUID.randomUUID().toString(),
                    title = "${clip.title} (Part 2)",
                    startTimeMs = splitTimeMs,
                    durationMs = secondDuration,
                    beatMarkersMs = clip.beatMarkersMs
                        .filter { it >= firstDuration }
                        .map { (it - firstDuration).coerceIn(0L, secondDuration) }
                )
                val newClips = track.clips.flatMap {
                    if (it.id == clipId) listOf(firstClip, secondClip) else listOf(it)
                }
                track.copy(clips = newClips)
            } else track
        }
        updateCurrentProject(cur.copy(tracks = updatedTracks), "Split Clip")
    }

    fun splitClipIntoParts(clipId: String, partCount: Int) {
        val count = partCount.coerceIn(2, 8)
        val cur = _currentProject.value
        val targetClip = cur.findClip(clipId) ?: return
        if (targetClip.durationMs < count * 200L) return

        val partDuration = targetClip.durationMs / count
        val remainder = targetClip.durationMs % count

        val updatedTracks = cur.tracks.map { track ->
            if (track.clips.any { it.id == clipId }) {
                val newClips = track.clips.flatMap { clip ->
                    if (clip.id == clipId) {
                        var offset = clip.startTimeMs
                        var relOffset = 0L
                        (0 until count).map { idx ->
                            val segDur = partDuration + if (idx == count - 1) remainder else 0L
                            val segEndRel = relOffset + segDur
                            val segMarkers = clip.beatMarkersMs
                                .filter { it in relOffset until segEndRel }
                                .map { (it - relOffset).coerceIn(0L, segDur) }
                            val seg = clip.copy(
                                id = if (idx == 0) clip.id else UUID.randomUUID().toString(),
                                title = "${clip.title.substringBefore(" (")} (${idx + 1}/$count)",
                                startTimeMs = offset,
                                durationMs = segDur,
                                beatMarkersMs = segMarkers
                            )
                            offset += segDur
                            relOffset += segDur
                            seg
                        }
                    } else {
                        listOf(clip)
                    }
                }
                track.copy(clips = newClips)
            } else {
                track
            }
        }
        updateCurrentProject(cur.copy(tracks = updatedTracks), "Split into $count Parts")
    }

    fun toggleClipLink(clipId: String): Boolean? {
        val cur = _currentProject.value
        val clip = cur.findClip(clipId) ?: return null
        val newLinkedState = !clip.isLocked
        val label = if (newLinkedState) "Link & Sync Lock '${clip.title}'" else "Unlink '${clip.title}'"
        updateClip(clipId, label) { c ->
            c.copy(isLocked = newLinkedState)
        }
        return newLinkedState
    }

    fun updateProjectLayout(
        aspectRatio: AspectRatio,
        clipId: String?,
        layoutPresetLabel: String,
        scale: Float,
        offsetX: Float,
        offsetY: Float
    ) {
        val cur = _currentProject.value
        val updatedTracks = if (clipId != null) {
            cur.tracks.map { track ->
                track.copy(
                    clips = track.clips.map { clip ->
                        if (clip.id == clipId) {
                            clip.copy(
                                baseTransform = clip.baseTransform.copy(
                                    scaleX = scale,
                                    scaleY = scale,
                                    positionX = offsetX,
                                    positionY = offsetY
                                )
                            )
                        } else clip
                    }
                )
            }
        } else {
            cur.tracks
        }
        updateCurrentProject(
            cur.copy(aspectRatio = aspectRatio, tracks = updatedTracks),
            "Layout ($layoutPresetLabel • ${aspectRatio.ratioText})"
        )
    }

    fun upscaleProjectResolution(
        targetResolution: ExportResolution,
        clipId: String?,
        contrastBoost: Float,
        saturationBoost: Float
    ) {
        val cur = _currentProject.value
        val updatedTracks = if (clipId != null) {
            cur.tracks.map { track ->
                track.copy(
                    clips = track.clips.map { clip ->
                        if (clip.id == clipId) {
                            val newContrast = (clip.colorGrading.contrast * contrastBoost).coerceIn(0.8f, 1.8f)
                            val newSat = (clip.colorGrading.saturation * saturationBoost).coerceIn(0.8f, 1.8f)
                            clip.copy(
                                colorGrading = clip.colorGrading.copy(
                                    contrast = newContrast,
                                    saturation = newSat
                                )
                            )
                        } else clip
                    }
                )
            }
        } else {
            cur.tracks
        }
        updateCurrentProject(
            cur.copy(resolution = targetResolution, tracks = updatedTracks),
            "Upscale ${targetResolution.label}"
        )
    }

    fun applyDepthCloudPass(
        clipId: String,
        depthMask: MaskConfig,
        depthEffect: VideoEffect,
        parallaxScale: Float
    ) {
        updateClip(clipId, "Cloud Depth Map") { clip ->
            val filteredMasks = clip.masks.filterNot { it.name == depthMask.name }
            val filteredEffects = clip.effects.filterNot { it.type == depthEffect.type && it.speed == 0.8f }
            clip.copy(
                masks = filteredMasks + depthMask,
                effects = filteredEffects + depthEffect,
                baseTransform = clip.baseTransform.copy(
                    scaleX = (clip.baseTransform.scaleX * parallaxScale).coerceAtMost(2.5f),
                    scaleY = (clip.baseTransform.scaleY * parallaxScale).coerceAtMost(2.5f)
                )
            )
        }
    }

    fun duplicateClip(clipId: String) {
        val cur = _currentProject.value
        val updatedTracks = cur.tracks.map { track ->
            val clip = track.clips.find { it.id == clipId }
            if (clip != null) {
                val duplicated = clip.copy(
                    id = UUID.randomUUID().toString(),
                    title = "${clip.title} (Copy)",
                    startTimeMs = clip.endTimeMs + 200L
                )
                track.copy(clips = track.clips + duplicated)
            } else track
        }
        updateCurrentProject(cur.copy(tracks = updatedTracks), "Duplicate Clip")
    }

    fun deleteClip(clipId: String) {
        val cur = _currentProject.value
        val deletedClip = cur.findClip(clipId)
        val updatedTracks = cur.tracks.map { track ->
            track.copy(clips = track.clips.filter { it.id != clipId })
        }
        val label = if (deletedClip != null) "Delete '${deletedClip.title}'" else "Delete Clip"
        updateCurrentProject(cur.copy(tracks = updatedTracks), label)
    }

    fun toggleKeyframe(clipId: String, property: AnimatableProperty, playheadTimeMs: Long, currentValue: Float) {
        updateClip(clipId, "Toggle ${property.displayName} Keyframe") { clip ->
            val relTime = (playheadTimeMs - clip.startTimeMs).coerceIn(0L, clip.durationMs)
            val track = clip.keyframeTracks[property] ?: KeyframeTrack(property = property)
            val existing = track.getKeyframeAt(relTime, toleranceMs = 160L)

            val newKeyframes = if (existing != null) {
                track.keyframes.filter { it.id != existing.id }
            } else {
                val newKeyframe = Keyframe(
                    timeMs = relTime,
                    value = currentValue.coerceIn(property.minVal, property.maxVal),
                    easing = EasingType.CubicBezier(0.42f, 0.0f, 0.58f, 1.0f)
                )
                (track.keyframes + newKeyframe).sortedBy { it.timeMs }
            }

            val updatedMap = clip.keyframeTracks.toMutableMap()
            if (newKeyframes.isEmpty()) {
                updatedMap.remove(property)
            } else {
                updatedMap[property] = track.copy(keyframes = newKeyframes)
            }
            clip.copy(keyframeTracks = updatedMap)
        }
    }

    fun deleteKeyframe(clipId: String, property: AnimatableProperty, keyframeId: String) {
        updateClip(clipId, "Delete ${property.displayName} Keyframe") { clip ->
            val track = clip.keyframeTracks[property] ?: return@updateClip clip
            val remaining = track.keyframes.filter { it.id != keyframeId }
            val updatedMap = clip.keyframeTracks.toMutableMap()
            if (remaining.isEmpty()) {
                updatedMap.remove(property)
            } else {
                updatedMap[property] = track.copy(keyframes = remaining)
            }
            clip.copy(keyframeTracks = updatedMap)
        }
    }

    fun deleteKeyframeAtTime(clipId: String, property: AnimatableProperty, playheadTimeMs: Long) {
        updateClip(clipId, "Delete ${property.displayName} Keyframe") { clip ->
            val relTime = (playheadTimeMs - clip.startTimeMs).coerceIn(0L, clip.durationMs)
            val track = clip.keyframeTracks[property] ?: return@updateClip clip
            val target = track.getKeyframeAt(relTime, toleranceMs = 160L) ?: return@updateClip clip
            val remaining = track.keyframes.filter { it.id != target.id }
            val updatedMap = clip.keyframeTracks.toMutableMap()
            if (remaining.isEmpty()) {
                updatedMap.remove(property)
            } else {
                updatedMap[property] = track.copy(keyframes = remaining)
            }
            clip.copy(keyframeTracks = updatedMap)
        }
    }

    fun setKeyframeValue(
        clipId: String,
        property: AnimatableProperty,
        playheadTimeMs: Long,
        newValue: Float,
        autoCreateIfTrackExists: Boolean = true,
        forceCreateKeyframe: Boolean = false
    ) {
        val clamped = newValue.coerceIn(property.minVal, property.maxVal)
        updateClip(clipId, "Adjust ${property.displayName}", coalesceIntervalMs = 200L, deferPersistence = true) { clip ->
            val relTime = (playheadTimeMs - clip.startTimeMs).coerceIn(0L, clip.durationMs)
            val track = clip.keyframeTracks[property]
            val hasTrackKeyframes = track != null && track.keyframes.isNotEmpty()

            val updatedTransform = when (property) {
                AnimatableProperty.POSITION_X -> clip.baseTransform.copy(positionX = clamped)
                AnimatableProperty.POSITION_Y -> clip.baseTransform.copy(positionY = clamped)
                AnimatableProperty.POSITION_Z -> clip.baseTransform.copy(positionZ = clamped)
                AnimatableProperty.PIVOT_X -> clip.baseTransform.copy(pivotX = clamped)
                AnimatableProperty.PIVOT_Y -> clip.baseTransform.copy(pivotY = clamped)
                AnimatableProperty.SCALE -> clip.baseTransform.copy(scaleX = clamped, scaleY = clamped)
                AnimatableProperty.SCALE_Y -> clip.baseTransform.copy(scaleY = clamped)
                AnimatableProperty.ROTATION -> clip.baseTransform.copy(rotation = clamped)
                AnimatableProperty.SKEW_X -> clip.baseTransform.copy(skewX = clamped)
                AnimatableProperty.SKEW_Y -> clip.baseTransform.copy(skewY = clamped)
                AnimatableProperty.OPACITY -> clip.baseTransform.copy(opacity = clamped)
                else -> clip.baseTransform
            }

            val updatedModel3d = clip.model3dConfig?.let { m3 ->
                when (property) {
                    AnimatableProperty.ROTATION_X_3D -> m3.copy(rotationX = clamped)
                    AnimatableProperty.ROTATION_Y_3D -> m3.copy(rotationY = clamped)
                    AnimatableProperty.ROTATION_Z_3D -> m3.copy(rotationZ = clamped)
                    AnimatableProperty.DEPTH_Z_3D -> m3.copy(depthZ = clamped)
                    AnimatableProperty.EXTRUSION_3D -> m3.copy(extrusionDepth = clamped)
                    AnimatableProperty.FOV_3D -> m3.copy(fovDegrees = clamped)
                    else -> m3
                }
            }

            val updatedMap = clip.keyframeTracks.toMutableMap()
            if (hasTrackKeyframes || forceCreateKeyframe) {
                val activeTrack = track ?: KeyframeTrack(property = property)
                val existing = activeTrack.getKeyframeAt(relTime, toleranceMs = 160L)
                val nextKeyframes = when {
                    existing != null -> activeTrack.keyframes.map { kf ->
                        if (kf.id == existing.id) kf.copy(value = clamped) else kf
                    }
                    autoCreateIfTrackExists || forceCreateKeyframe -> (
                        activeTrack.keyframes + Keyframe(
                            timeMs = relTime,
                            value = clamped,
                            easing = EasingType.CubicBezier(0.42f, 0.0f, 0.58f, 1.0f)
                        )
                    ).sortedBy { it.timeMs }
                    else -> activeTrack.keyframes
                }
                updatedMap[property] = activeTrack.copy(keyframes = nextKeyframes)
            }

            clip.copy(
                baseTransform = if (hasTrackKeyframes) clip.baseTransform else updatedTransform,
                model3dConfig = if (hasTrackKeyframes) clip.model3dConfig else updatedModel3d,
                keyframeTracks = updatedMap
            )
        }
    }

    fun updateClipTransformByDelta(
        clipId: String,
        playheadTimeMs: Long,
        panDeltaX: Float,
        panDeltaY: Float,
        zoomFactor: Float,
        rotationDelta: Float
    ) {
        updateClip(clipId, "Transform Clip", coalesceIntervalMs = 200L, deferPersistence = true) { clip ->
            val current = KeyframeEvaluator.evaluateClipTransform(clip, playheadTimeMs)
            val newPosX = (current.positionX + panDeltaX)
                .coerceIn(AnimatableProperty.POSITION_X.minVal, AnimatableProperty.POSITION_X.maxVal)
            val newPosY = (current.positionY + panDeltaY)
                .coerceIn(AnimatableProperty.POSITION_Y.minVal, AnimatableProperty.POSITION_Y.maxVal)
            val newScaleX = (current.scaleX * zoomFactor)
                .coerceIn(AnimatableProperty.SCALE.minVal, AnimatableProperty.SCALE.maxVal)
            val newScaleY = (current.scaleY * zoomFactor)
                .coerceIn(AnimatableProperty.SCALE_Y.minVal, AnimatableProperty.SCALE_Y.maxVal)
            val newRot = (current.rotation + rotationDelta)
                .coerceIn(AnimatableProperty.ROTATION.minVal, AnimatableProperty.ROTATION.maxVal)

            val relTime = (playheadTimeMs - clip.startTimeMs).coerceIn(0L, clip.durationMs)
            val updatedMap = clip.keyframeTracks.toMutableMap()

            fun upsertIfAnimated(prop: AnimatableProperty, value: Float) {
                val track = updatedMap[prop] ?: return
                if (track.keyframes.isEmpty()) return
                val existing = track.getKeyframeAt(relTime, toleranceMs = 160L)
                val updatedKfs = if (existing != null) {
                    track.keyframes.map { if (it.id == existing.id) it.copy(value = value) else it }
                } else {
                    (track.keyframes + Keyframe(timeMs = relTime, value = value)).sortedBy { it.timeMs }
                }
                updatedMap[prop] = track.copy(keyframes = updatedKfs)
            }

            upsertIfAnimated(AnimatableProperty.POSITION_X, newPosX)
            upsertIfAnimated(AnimatableProperty.POSITION_Y, newPosY)
            upsertIfAnimated(AnimatableProperty.SCALE, newScaleX)
            upsertIfAnimated(AnimatableProperty.SCALE_Y, newScaleY)
            upsertIfAnimated(AnimatableProperty.ROTATION, newRot)

            clip.copy(
                baseTransform = clip.baseTransform.copy(
                    positionX = if (updatedMap[AnimatableProperty.POSITION_X]?.keyframes?.isNotEmpty() == true) clip.baseTransform.positionX else newPosX,
                    positionY = if (updatedMap[AnimatableProperty.POSITION_Y]?.keyframes?.isNotEmpty() == true) clip.baseTransform.positionY else newPosY,
                    scaleX = if (updatedMap[AnimatableProperty.SCALE]?.keyframes?.isNotEmpty() == true) clip.baseTransform.scaleX else newScaleX,
                    scaleY = if (updatedMap[AnimatableProperty.SCALE_Y]?.keyframes?.isNotEmpty() == true || updatedMap[AnimatableProperty.SCALE]?.keyframes?.isNotEmpty() == true) clip.baseTransform.scaleY else newScaleY,
                    rotation = if (updatedMap[AnimatableProperty.ROTATION]?.keyframes?.isNotEmpty() == true) clip.baseTransform.rotation else newRot
                ),
                keyframeTracks = updatedMap
            )
        }
    }

    fun clearKeyframesForProperty(clipId: String, property: AnimatableProperty) {
        updateClip(clipId, "Clear ${property.displayName} Keyframes") { clip ->
            val updatedMap = clip.keyframeTracks.toMutableMap()
            updatedMap.remove(property)
            clip.copy(keyframeTracks = updatedMap)
        }
    }

    fun updateKeyframeEasing(clipId: String, property: AnimatableProperty, keyframeId: String, easing: EasingType) {
        updateClip(clipId, "Change Keyframe Curve") { clip ->
            val track = clip.keyframeTracks[property] ?: return@updateClip clip
            val updatedKeyframes = track.keyframes.map {
                if (it.id == keyframeId) it.copy(easing = easing) else it
            }
            val updatedMap = clip.keyframeTracks.toMutableMap()
            updatedMap[property] = track.copy(keyframes = updatedKeyframes)
            clip.copy(keyframeTracks = updatedMap)
        }
    }

    fun toggleMoveKeyframe(clipId: String, playheadTimeMs: Long, currentX: Float, currentY: Float): Boolean {
        var added = false
        updateClip(clipId, "Toggle Move Keyframe") { clip ->
            val relTime = (playheadTimeMs - clip.startTimeMs).coerceIn(0L, clip.durationMs)
            val xTrack = clip.keyframeTracks[AnimatableProperty.POSITION_X] ?: KeyframeTrack(AnimatableProperty.POSITION_X)
            val yTrack = clip.keyframeTracks[AnimatableProperty.POSITION_Y] ?: KeyframeTrack(AnimatableProperty.POSITION_Y)
            val existingX = xTrack.getKeyframeAt(relTime, toleranceMs = 160L)
            val existingY = yTrack.getKeyframeAt(relTime, toleranceMs = 160L)
            val updatedMap = clip.keyframeTracks.toMutableMap()

            if (existingX != null || existingY != null) {
                added = false
                val remX = xTrack.keyframes.filter { it.id != existingX?.id }
                val remY = yTrack.keyframes.filter { it.id != existingY?.id }
                if (remX.isEmpty()) updatedMap.remove(AnimatableProperty.POSITION_X)
                else updatedMap[AnimatableProperty.POSITION_X] = xTrack.copy(keyframes = remX)
                if (remY.isEmpty()) updatedMap.remove(AnimatableProperty.POSITION_Y)
                else updatedMap[AnimatableProperty.POSITION_Y] = yTrack.copy(keyframes = remY)
            } else {
                added = true
                val bez = EasingType.CubicBezier(0.42f, 0.0f, 0.58f, 1.0f)
                val newX = Keyframe(
                    timeMs = relTime,
                    value = currentX.coerceIn(AnimatableProperty.POSITION_X.minVal, AnimatableProperty.POSITION_X.maxVal),
                    easing = bez
                )
                val newY = Keyframe(
                    timeMs = relTime,
                    value = currentY.coerceIn(AnimatableProperty.POSITION_Y.minVal, AnimatableProperty.POSITION_Y.maxVal),
                    easing = bez
                )
                updatedMap[AnimatableProperty.POSITION_X] = xTrack.copy(keyframes = (xTrack.keyframes + newX).sortedBy { it.timeMs })
                updatedMap[AnimatableProperty.POSITION_Y] = yTrack.copy(keyframes = (yTrack.keyframes + newY).sortedBy { it.timeMs })
            }
            clip.copy(keyframeTracks = updatedMap)
        }
        return added
    }

    fun deleteMoveKeyframeAtTime(clipId: String, playheadTimeMs: Long) {
        updateClip(clipId, "Delete Move Keyframe") { clip ->
            val relTime = (playheadTimeMs - clip.startTimeMs).coerceIn(0L, clip.durationMs)
            val updatedMap = clip.keyframeTracks.toMutableMap()
            listOf(AnimatableProperty.POSITION_X, AnimatableProperty.POSITION_Y).forEach { prop ->
                val track = updatedMap[prop] ?: return@forEach
                val target = track.getKeyframeAt(relTime, toleranceMs = 160L) ?: return@forEach
                val remaining = track.keyframes.filter { it.id != target.id }
                if (remaining.isEmpty()) updatedMap.remove(prop)
                else updatedMap[prop] = track.copy(keyframes = remaining)
            }
            clip.copy(keyframeTracks = updatedMap)
        }
    }

    fun clearMoveKeyframes(clipId: String) {
        updateClip(clipId, "Clear Move Keyframes") { clip ->
            val updatedMap = clip.keyframeTracks.toMutableMap()
            updatedMap.remove(AnimatableProperty.POSITION_X)
            updatedMap.remove(AnimatableProperty.POSITION_Y)
            clip.copy(keyframeTracks = updatedMap)
        }
    }

    fun setMoveValues(clipId: String, playheadTimeMs: Long, posX: Float, posY: Float, posZ: Float? = null) {
        val clampedX = posX.coerceIn(AnimatableProperty.POSITION_X.minVal, AnimatableProperty.POSITION_X.maxVal)
        val clampedY = posY.coerceIn(AnimatableProperty.POSITION_Y.minVal, AnimatableProperty.POSITION_Y.maxVal)
        val clampedZ = posZ?.coerceIn(AnimatableProperty.POSITION_Z.minVal, AnimatableProperty.POSITION_Z.maxVal)
        updateClip(clipId, "Adjust Move", coalesceIntervalMs = 200L, deferPersistence = true) { clip ->
            val relTime = (playheadTimeMs - clip.startTimeMs).coerceIn(0L, clip.durationMs)
            val xTrack = clip.keyframeTracks[AnimatableProperty.POSITION_X]
            val yTrack = clip.keyframeTracks[AnimatableProperty.POSITION_Y]
            val zTrack = clip.keyframeTracks[AnimatableProperty.POSITION_Z]
            val hasAnyMoveKf = !xTrack?.keyframes.isNullOrEmpty() || !yTrack?.keyframes.isNullOrEmpty()
            val hasZKf = !zTrack?.keyframes.isNullOrEmpty()
            val updatedMap = clip.keyframeTracks.toMutableMap()

            if (hasAnyMoveKf) {
                val activeX = xTrack ?: KeyframeTrack(AnimatableProperty.POSITION_X)
                val existingX = activeX.getKeyframeAt(relTime, toleranceMs = 160L)
                val nextX = if (existingX != null) {
                    activeX.keyframes.map { if (it.id == existingX.id) it.copy(value = clampedX) else it }
                } else {
                    (activeX.keyframes + Keyframe(timeMs = relTime, value = clampedX, easing = EasingType.CubicBezier(0.42f, 0.0f, 0.58f, 1.0f))).sortedBy { it.timeMs }
                }
                updatedMap[AnimatableProperty.POSITION_X] = activeX.copy(keyframes = nextX)

                val activeY = yTrack ?: KeyframeTrack(AnimatableProperty.POSITION_Y)
                val existingY = activeY.getKeyframeAt(relTime, toleranceMs = 160L)
                val nextY = if (existingY != null) {
                    activeY.keyframes.map { if (it.id == existingY.id) it.copy(value = clampedY) else it }
                } else {
                    (activeY.keyframes + Keyframe(timeMs = relTime, value = clampedY, easing = EasingType.CubicBezier(0.42f, 0.0f, 0.58f, 1.0f))).sortedBy { it.timeMs }
                }
                updatedMap[AnimatableProperty.POSITION_Y] = activeY.copy(keyframes = nextY)
            }

            if (clampedZ != null && hasZKf) {
                val activeZ = zTrack ?: KeyframeTrack(AnimatableProperty.POSITION_Z)
                val existingZ = activeZ.getKeyframeAt(relTime, toleranceMs = 160L)
                val nextZ = if (existingZ != null) {
                    activeZ.keyframes.map { if (it.id == existingZ.id) it.copy(value = clampedZ) else it }
                } else {
                    (activeZ.keyframes + Keyframe(timeMs = relTime, value = clampedZ, easing = EasingType.CubicBezier(0.42f, 0.0f, 0.58f, 1.0f))).sortedBy { it.timeMs }
                }
                updatedMap[AnimatableProperty.POSITION_Z] = activeZ.copy(keyframes = nextZ)
            }

            clip.copy(
                baseTransform = clip.baseTransform.copy(
                    positionX = if (hasAnyMoveKf) clip.baseTransform.positionX else clampedX,
                    positionY = if (hasAnyMoveKf) clip.baseTransform.positionY else clampedY,
                    positionZ = if (clampedZ != null && !hasZKf) clampedZ else clip.baseTransform.positionZ
                ),
                keyframeTracks = updatedMap
            )
        }
    }

    fun setScaleValues(clipId: String, playheadTimeMs: Long, scaleX: Float, scaleY: Float) {
        val clampedX = scaleX.coerceIn(AnimatableProperty.SCALE.minVal, AnimatableProperty.SCALE.maxVal)
        val clampedY = scaleY.coerceIn(AnimatableProperty.SCALE_Y.minVal, AnimatableProperty.SCALE_Y.maxVal)
        updateClip(clipId, "Adjust Scale", coalesceIntervalMs = 200L, deferPersistence = true) { clip ->
            val relTime = (playheadTimeMs - clip.startTimeMs).coerceIn(0L, clip.durationMs)
            val sxTrack = clip.keyframeTracks[AnimatableProperty.SCALE]
            val syTrack = clip.keyframeTracks[AnimatableProperty.SCALE_Y]
            val hasSxKf = !sxTrack?.keyframes.isNullOrEmpty()
            val hasSyKf = !syTrack?.keyframes.isNullOrEmpty()
            val updatedMap = clip.keyframeTracks.toMutableMap()

            fun upsert(prop: AnimatableProperty, track: KeyframeTrack?, valToSet: Float) {
                val active = track ?: KeyframeTrack(prop)
                val existing = active.getKeyframeAt(relTime, toleranceMs = 160L)
                val next = if (existing != null) {
                    active.keyframes.map { if (it.id == existing.id) it.copy(value = valToSet) else it }
                } else {
                    (active.keyframes + Keyframe(timeMs = relTime, value = valToSet, easing = EasingType.CubicBezier(0.42f, 0.0f, 0.58f, 1.0f))).sortedBy { it.timeMs }
                }
                updatedMap[prop] = active.copy(keyframes = next)
            }

            if (hasSxKf) upsert(AnimatableProperty.SCALE, sxTrack, clampedX)
            if (hasSyKf) upsert(AnimatableProperty.SCALE_Y, syTrack, clampedY)

            clip.copy(
                baseTransform = clip.baseTransform.copy(
                    scaleX = if (hasSxKf) clip.baseTransform.scaleX else clampedX,
                    scaleY = if (hasSyKf) clip.baseTransform.scaleY else clampedY
                ),
                keyframeTracks = updatedMap
            )
        }
    }

    fun setSkewValues(clipId: String, playheadTimeMs: Long, skewX: Float, skewY: Float) {
        val clampedX = skewX.coerceIn(AnimatableProperty.SKEW_X.minVal, AnimatableProperty.SKEW_X.maxVal)
        val clampedY = skewY.coerceIn(AnimatableProperty.SKEW_Y.minVal, AnimatableProperty.SKEW_Y.maxVal)
        updateClip(clipId, "Adjust Skew", coalesceIntervalMs = 200L, deferPersistence = true) { clip ->
            val relTime = (playheadTimeMs - clip.startTimeMs).coerceIn(0L, clip.durationMs)
            val sxTrack = clip.keyframeTracks[AnimatableProperty.SKEW_X]
            val syTrack = clip.keyframeTracks[AnimatableProperty.SKEW_Y]
            val hasAnySkewKf = !sxTrack?.keyframes.isNullOrEmpty() || !syTrack?.keyframes.isNullOrEmpty()
            val updatedMap = clip.keyframeTracks.toMutableMap()

            if (hasAnySkewKf) {
                val activeX = sxTrack ?: KeyframeTrack(AnimatableProperty.SKEW_X)
                val existingX = activeX.getKeyframeAt(relTime, toleranceMs = 160L)
                val nextX = if (existingX != null) {
                    activeX.keyframes.map { if (it.id == existingX.id) it.copy(value = clampedX) else it }
                } else {
                    (activeX.keyframes + Keyframe(timeMs = relTime, value = clampedX, easing = EasingType.CubicBezier(0.42f, 0.0f, 0.58f, 1.0f))).sortedBy { it.timeMs }
                }
                updatedMap[AnimatableProperty.SKEW_X] = activeX.copy(keyframes = nextX)

                val activeY = syTrack ?: KeyframeTrack(AnimatableProperty.SKEW_Y)
                val existingY = activeY.getKeyframeAt(relTime, toleranceMs = 160L)
                val nextY = if (existingY != null) {
                    activeY.keyframes.map { if (it.id == existingY.id) it.copy(value = clampedY) else it }
                } else {
                    (activeY.keyframes + Keyframe(timeMs = relTime, value = clampedY, easing = EasingType.CubicBezier(0.42f, 0.0f, 0.58f, 1.0f))).sortedBy { it.timeMs }
                }
                updatedMap[AnimatableProperty.SKEW_Y] = activeY.copy(keyframes = nextY)
            }

            clip.copy(
                baseTransform = if (hasAnySkewKf) clip.baseTransform else clip.baseTransform.copy(
                    skewX = clampedX,
                    skewY = clampedY
                ),
                keyframeTracks = updatedMap
            )
        }
    }

    fun adjustMoveDelta(
        clipId: String,
        playheadTimeMs: Long,
        deltaX: Float,
        deltaY: Float,
        deltaZ: Float? = null
    ) {
        updateClip(clipId, "Adjust Move", coalesceIntervalMs = 200L, deferPersistence = true) { clip ->
            val cur = KeyframeEvaluator.evaluateClipTransform(clip, playheadTimeMs)
            val nextX = (cur.positionX + deltaX).coerceIn(AnimatableProperty.POSITION_X.minVal, AnimatableProperty.POSITION_X.maxVal)
            val nextY = (cur.positionY + deltaY).coerceIn(AnimatableProperty.POSITION_Y.minVal, AnimatableProperty.POSITION_Y.maxVal)
            val nextZ = deltaZ?.let {
                (cur.positionZ + it).coerceIn(AnimatableProperty.POSITION_Z.minVal, AnimatableProperty.POSITION_Z.maxVal)
            }
            val relTime = (playheadTimeMs - clip.startTimeMs).coerceIn(0L, clip.durationMs)
            val xTrack = clip.keyframeTracks[AnimatableProperty.POSITION_X]
            val yTrack = clip.keyframeTracks[AnimatableProperty.POSITION_Y]
            val zTrack = clip.keyframeTracks[AnimatableProperty.POSITION_Z]
            val hasAnyMoveKf = !xTrack?.keyframes.isNullOrEmpty() || !yTrack?.keyframes.isNullOrEmpty()
            val hasZKf = !zTrack?.keyframes.isNullOrEmpty()
            val updatedMap = clip.keyframeTracks.toMutableMap()

            fun upsert(prop: AnimatableProperty, track: KeyframeTrack?, value: Float) {
                val active = track ?: KeyframeTrack(prop)
                val existing = active.getKeyframeAt(relTime, toleranceMs = 160L)
                val next = if (existing != null) {
                    active.keyframes.map { if (it.id == existing.id) it.copy(value = value) else it }
                } else {
                    (active.keyframes + Keyframe(timeMs = relTime, value = value, easing = EasingType.CubicBezier(0.42f, 0.0f, 0.58f, 1.0f))).sortedBy { it.timeMs }
                }
                updatedMap[prop] = active.copy(keyframes = next)
            }

            if (hasAnyMoveKf) {
                upsert(AnimatableProperty.POSITION_X, xTrack, nextX)
                upsert(AnimatableProperty.POSITION_Y, yTrack, nextY)
            }
            if (nextZ != null && hasZKf) {
                upsert(AnimatableProperty.POSITION_Z, zTrack, nextZ)
            }

            clip.copy(
                baseTransform = clip.baseTransform.copy(
                    positionX = if (hasAnyMoveKf) clip.baseTransform.positionX else nextX,
                    positionY = if (hasAnyMoveKf) clip.baseTransform.positionY else nextY,
                    positionZ = if (nextZ != null && !hasZKf) nextZ else clip.baseTransform.positionZ
                ),
                keyframeTracks = updatedMap
            )
        }
    }

    fun adjustRotationDelta(clipId: String, playheadTimeMs: Long, deltaDegrees: Float) {
        updateClip(clipId, "Adjust Rotation", coalesceIntervalMs = 200L, deferPersistence = true) { clip ->
            val cur = KeyframeEvaluator.evaluateClipTransform(clip, playheadTimeMs)
            var nextRot = cur.rotation + deltaDegrees
            while (nextRot > 360f) nextRot -= 360f
            while (nextRot < -360f) nextRot += 360f
            val clampedRot = nextRot.coerceIn(AnimatableProperty.ROTATION.minVal, AnimatableProperty.ROTATION.maxVal)

            val relTime = (playheadTimeMs - clip.startTimeMs).coerceIn(0L, clip.durationMs)
            val track = clip.keyframeTracks[AnimatableProperty.ROTATION]
            val hasKf = !track?.keyframes.isNullOrEmpty()
            val updatedMap = clip.keyframeTracks.toMutableMap()
            if (hasKf) {
                val active = track!!
                val existing = active.getKeyframeAt(relTime, toleranceMs = 160L)
                val next = if (existing != null) {
                    active.keyframes.map { if (it.id == existing.id) it.copy(value = clampedRot) else it }
                } else {
                    (active.keyframes + Keyframe(timeMs = relTime, value = clampedRot, easing = EasingType.CubicBezier(0.42f, 0.0f, 0.58f, 1.0f))).sortedBy { it.timeMs }
                }
                updatedMap[AnimatableProperty.ROTATION] = active.copy(keyframes = next)
            }

            clip.copy(
                baseTransform = if (hasKf) clip.baseTransform else clip.baseTransform.copy(rotation = clampedRot),
                keyframeTracks = updatedMap
            )
        }
    }

    fun adjustScaleFactor(
        clipId: String,
        playheadTimeMs: Long,
        factorX: Float,
        factorY: Float,
        linked: Boolean
    ) {
        updateClip(clipId, "Adjust Scale", coalesceIntervalMs = 200L, deferPersistence = true) { clip ->
            val cur = KeyframeEvaluator.evaluateClipTransform(clip, playheadTimeMs)
            val nextX = (cur.scaleX * factorX).coerceIn(AnimatableProperty.SCALE.minVal, AnimatableProperty.SCALE.maxVal)
            val nextY = if (linked) {
                nextX
            } else {
                (cur.scaleY * factorY).coerceIn(AnimatableProperty.SCALE_Y.minVal, AnimatableProperty.SCALE_Y.maxVal)
            }

            val relTime = (playheadTimeMs - clip.startTimeMs).coerceIn(0L, clip.durationMs)
            val sxTrack = clip.keyframeTracks[AnimatableProperty.SCALE]
            val syTrack = clip.keyframeTracks[AnimatableProperty.SCALE_Y]
            val hasSxKf = !sxTrack?.keyframes.isNullOrEmpty()
            val hasSyKf = !syTrack?.keyframes.isNullOrEmpty()
            val updatedMap = clip.keyframeTracks.toMutableMap()

            fun upsert(prop: AnimatableProperty, track: KeyframeTrack?, value: Float) {
                val active = track ?: KeyframeTrack(prop)
                val existing = active.getKeyframeAt(relTime, toleranceMs = 160L)
                val next = if (existing != null) {
                    active.keyframes.map { if (it.id == existing.id) it.copy(value = value) else it }
                } else {
                    (active.keyframes + Keyframe(timeMs = relTime, value = value, easing = EasingType.CubicBezier(0.42f, 0.0f, 0.58f, 1.0f))).sortedBy { it.timeMs }
                }
                updatedMap[prop] = active.copy(keyframes = next)
            }

            if (hasSxKf) upsert(AnimatableProperty.SCALE, sxTrack, nextX)
            if (hasSyKf) upsert(AnimatableProperty.SCALE_Y, syTrack, nextY)

            clip.copy(
                baseTransform = clip.baseTransform.copy(
                    scaleX = if (hasSxKf) clip.baseTransform.scaleX else nextX,
                    scaleY = if (hasSyKf) clip.baseTransform.scaleY else nextY
                ),
                keyframeTracks = updatedMap
            )
        }
    }

    fun adjustSkewDelta(clipId: String, playheadTimeMs: Long, deltaSkewX: Float, deltaSkewY: Float) {
        updateClip(clipId, "Adjust Skew", coalesceIntervalMs = 200L, deferPersistence = true) { clip ->
            val cur = KeyframeEvaluator.evaluateClipTransform(clip, playheadTimeMs)
            val nextX = (cur.skewX + deltaSkewX).coerceIn(AnimatableProperty.SKEW_X.minVal, AnimatableProperty.SKEW_X.maxVal)
            val nextY = (cur.skewY + deltaSkewY).coerceIn(AnimatableProperty.SKEW_Y.minVal, AnimatableProperty.SKEW_Y.maxVal)

            val relTime = (playheadTimeMs - clip.startTimeMs).coerceIn(0L, clip.durationMs)
            val sxTrack = clip.keyframeTracks[AnimatableProperty.SKEW_X]
            val syTrack = clip.keyframeTracks[AnimatableProperty.SKEW_Y]
            val hasAnySkewKf = !sxTrack?.keyframes.isNullOrEmpty() || !syTrack?.keyframes.isNullOrEmpty()
            val updatedMap = clip.keyframeTracks.toMutableMap()

            if (hasAnySkewKf) {
                val activeX = sxTrack ?: KeyframeTrack(AnimatableProperty.SKEW_X)
                val existingX = activeX.getKeyframeAt(relTime, toleranceMs = 160L)
                val kfsX = if (existingX != null) {
                    activeX.keyframes.map { if (it.id == existingX.id) it.copy(value = nextX) else it }
                } else {
                    (activeX.keyframes + Keyframe(timeMs = relTime, value = nextX, easing = EasingType.CubicBezier(0.42f, 0.0f, 0.58f, 1.0f))).sortedBy { it.timeMs }
                }
                updatedMap[AnimatableProperty.SKEW_X] = activeX.copy(keyframes = kfsX)

                val activeY = syTrack ?: KeyframeTrack(AnimatableProperty.SKEW_Y)
                val existingY = activeY.getKeyframeAt(relTime, toleranceMs = 160L)
                val kfsY = if (existingY != null) {
                    activeY.keyframes.map { if (it.id == existingY.id) it.copy(value = nextY) else it }
                } else {
                    (activeY.keyframes + Keyframe(timeMs = relTime, value = nextY, easing = EasingType.CubicBezier(0.42f, 0.0f, 0.58f, 1.0f))).sortedBy { it.timeMs }
                }
                updatedMap[AnimatableProperty.SKEW_Y] = activeY.copy(keyframes = kfsY)
            }

            clip.copy(
                baseTransform = if (hasAnySkewKf) clip.baseTransform else clip.baseTransform.copy(
                    skewX = nextX,
                    skewY = nextY
                ),
                keyframeTracks = updatedMap
            )
        }
    }

    fun toggleSkewKeyframe(clipId: String, playheadTimeMs: Long, skewX: Float, skewY: Float): Boolean {
        var added = false
        updateClip(clipId, "Toggle Skew Keyframe") { clip ->
            val relTime = (playheadTimeMs - clip.startTimeMs).coerceIn(0L, clip.durationMs)
            val xTrack = clip.keyframeTracks[AnimatableProperty.SKEW_X] ?: KeyframeTrack(AnimatableProperty.SKEW_X)
            val yTrack = clip.keyframeTracks[AnimatableProperty.SKEW_Y] ?: KeyframeTrack(AnimatableProperty.SKEW_Y)
            val existingX = xTrack.getKeyframeAt(relTime, toleranceMs = 160L)
            val existingY = yTrack.getKeyframeAt(relTime, toleranceMs = 160L)
            val updatedMap = clip.keyframeTracks.toMutableMap()

            if (existingX != null || existingY != null) {
                added = false
                val remX = xTrack.keyframes.filter { it.id != existingX?.id }
                val remY = yTrack.keyframes.filter { it.id != existingY?.id }
                if (remX.isEmpty()) updatedMap.remove(AnimatableProperty.SKEW_X)
                else updatedMap[AnimatableProperty.SKEW_X] = xTrack.copy(keyframes = remX)
                if (remY.isEmpty()) updatedMap.remove(AnimatableProperty.SKEW_Y)
                else updatedMap[AnimatableProperty.SKEW_Y] = yTrack.copy(keyframes = remY)
            } else {
                added = true
                val bez = EasingType.CubicBezier(0.42f, 0.0f, 0.58f, 1.0f)
                val newX = Keyframe(
                    timeMs = relTime,
                    value = skewX.coerceIn(AnimatableProperty.SKEW_X.minVal, AnimatableProperty.SKEW_X.maxVal),
                    easing = bez
                )
                val newY = Keyframe(
                    timeMs = relTime,
                    value = skewY.coerceIn(AnimatableProperty.SKEW_Y.minVal, AnimatableProperty.SKEW_Y.maxVal),
                    easing = bez
                )
                updatedMap[AnimatableProperty.SKEW_X] = xTrack.copy(keyframes = (xTrack.keyframes + newX).sortedBy { it.timeMs })
                updatedMap[AnimatableProperty.SKEW_Y] = yTrack.copy(keyframes = (yTrack.keyframes + newY).sortedBy { it.timeMs })
            }
            clip.copy(keyframeTracks = updatedMap)
        }
        return added
    }

    fun updateMoveKeyframeEasing(clipId: String, relTimeMs: Long, easing: EasingType) {
        updateClip(clipId, "Change Move Keyframe Curve") { clip ->
            val updatedMap = clip.keyframeTracks.toMutableMap()
            listOf(AnimatableProperty.POSITION_X, AnimatableProperty.POSITION_Y).forEach { prop ->
                val track = updatedMap[prop] ?: return@forEach
                val target = track.getKeyframeAt(relTimeMs, toleranceMs = 160L) ?: return@forEach
                updatedMap[prop] = track.copy(
                    keyframes = track.keyframes.map { if (it.id == target.id) it.copy(easing = easing) else it }
                )
            }
            clip.copy(keyframeTracks = updatedMap)
        }
    }

    fun togglePivotKeyframe(clipId: String, playheadTimeMs: Long, curPivotX: Float, curPivotY: Float): Boolean {
        var added = false
        updateClip(clipId, "Toggle Pivot Keyframe") { clip ->
            val relTime = (playheadTimeMs - clip.startTimeMs).coerceIn(0L, clip.durationMs)
            val pxTrack = clip.keyframeTracks[AnimatableProperty.PIVOT_X] ?: KeyframeTrack(AnimatableProperty.PIVOT_X)
            val pyTrack = clip.keyframeTracks[AnimatableProperty.PIVOT_Y] ?: KeyframeTrack(AnimatableProperty.PIVOT_Y)
            val existingX = pxTrack.getKeyframeAt(relTime, toleranceMs = 160L)
            val existingY = pyTrack.getKeyframeAt(relTime, toleranceMs = 160L)
            val updatedMap = clip.keyframeTracks.toMutableMap()

            if (existingX != null || existingY != null) {
                added = false
                val remX = pxTrack.keyframes.filter { it.id != existingX?.id }
                val remY = pyTrack.keyframes.filter { it.id != existingY?.id }
                if (remX.isEmpty()) updatedMap.remove(AnimatableProperty.PIVOT_X)
                else updatedMap[AnimatableProperty.PIVOT_X] = pxTrack.copy(keyframes = remX)
                if (remY.isEmpty()) updatedMap.remove(AnimatableProperty.PIVOT_Y)
                else updatedMap[AnimatableProperty.PIVOT_Y] = pyTrack.copy(keyframes = remY)
            } else {
                added = true
                val bez = EasingType.CubicBezier(0.42f, 0.0f, 0.58f, 1.0f)
                val newX = Keyframe(
                    timeMs = relTime,
                    value = curPivotX.coerceIn(AnimatableProperty.PIVOT_X.minVal, AnimatableProperty.PIVOT_X.maxVal),
                    easing = bez
                )
                val newY = Keyframe(
                    timeMs = relTime,
                    value = curPivotY.coerceIn(AnimatableProperty.PIVOT_Y.minVal, AnimatableProperty.PIVOT_Y.maxVal),
                    easing = bez
                )
                updatedMap[AnimatableProperty.PIVOT_X] = pxTrack.copy(keyframes = (pxTrack.keyframes + newX).sortedBy { it.timeMs })
                updatedMap[AnimatableProperty.PIVOT_Y] = pyTrack.copy(keyframes = (pyTrack.keyframes + newY).sortedBy { it.timeMs })
            }
            clip.copy(keyframeTracks = updatedMap)
        }
        return added
    }

    fun deletePivotKeyframeAtTime(clipId: String, playheadTimeMs: Long) {
        updateClip(clipId, "Delete Pivot Keyframe") { clip ->
            val relTime = (playheadTimeMs - clip.startTimeMs).coerceIn(0L, clip.durationMs)
            val updatedMap = clip.keyframeTracks.toMutableMap()
            listOf(AnimatableProperty.PIVOT_X, AnimatableProperty.PIVOT_Y).forEach { prop ->
                val track = updatedMap[prop] ?: return@forEach
                val target = track.getKeyframeAt(relTime, toleranceMs = 160L) ?: return@forEach
                val remaining = track.keyframes.filter { it.id != target.id }
                if (remaining.isEmpty()) updatedMap.remove(prop)
                else updatedMap[prop] = track.copy(keyframes = remaining)
            }
            clip.copy(keyframeTracks = updatedMap)
        }
    }

    fun clearPivotKeyframes(clipId: String) {
        updateClip(clipId, "Clear Pivot Keyframes") { clip ->
            val updatedMap = clip.keyframeTracks.toMutableMap()
            updatedMap.remove(AnimatableProperty.PIVOT_X)
            updatedMap.remove(AnimatableProperty.PIVOT_Y)
            clip.copy(keyframeTracks = updatedMap)
        }
    }

    fun setPivotValues(clipId: String, playheadTimeMs: Long, pivotX: Float, pivotY: Float) {
        val clampedX = pivotX.coerceIn(AnimatableProperty.PIVOT_X.minVal, AnimatableProperty.PIVOT_X.maxVal)
        val clampedY = pivotY.coerceIn(AnimatableProperty.PIVOT_Y.minVal, AnimatableProperty.PIVOT_Y.maxVal)
        updateClip(clipId, "Adjust Pivot", coalesceIntervalMs = 200L) { clip ->
            val relTime = (playheadTimeMs - clip.startTimeMs).coerceIn(0L, clip.durationMs)
            val pxTrack = clip.keyframeTracks[AnimatableProperty.PIVOT_X]
            val pyTrack = clip.keyframeTracks[AnimatableProperty.PIVOT_Y]
            val hasAnyPivotKf = !pxTrack?.keyframes.isNullOrEmpty() || !pyTrack?.keyframes.isNullOrEmpty()
            val updatedMap = clip.keyframeTracks.toMutableMap()

            if (hasAnyPivotKf) {
                val activeX = pxTrack ?: KeyframeTrack(AnimatableProperty.PIVOT_X)
                val existingX = activeX.getKeyframeAt(relTime, toleranceMs = 160L)
                val nextX = if (existingX != null) {
                    activeX.keyframes.map { if (it.id == existingX.id) it.copy(value = clampedX) else it }
                } else {
                    (activeX.keyframes + Keyframe(timeMs = relTime, value = clampedX, easing = EasingType.CubicBezier(0.42f, 0.0f, 0.58f, 1.0f))).sortedBy { it.timeMs }
                }
                updatedMap[AnimatableProperty.PIVOT_X] = activeX.copy(keyframes = nextX)

                val activeY = pyTrack ?: KeyframeTrack(AnimatableProperty.PIVOT_Y)
                val existingY = activeY.getKeyframeAt(relTime, toleranceMs = 160L)
                val nextY = if (existingY != null) {
                    activeY.keyframes.map { if (it.id == existingY.id) it.copy(value = clampedY) else it }
                } else {
                    (activeY.keyframes + Keyframe(timeMs = relTime, value = clampedY, easing = EasingType.CubicBezier(0.42f, 0.0f, 0.58f, 1.0f))).sortedBy { it.timeMs }
                }
                updatedMap[AnimatableProperty.PIVOT_Y] = activeY.copy(keyframes = nextY)
            }

            clip.copy(
                baseTransform = if (hasAnyPivotKf) clip.baseTransform else clip.baseTransform.copy(
                    pivotX = clampedX,
                    pivotY = clampedY
                ),
                keyframeTracks = updatedMap
            )
        }
    }

    fun updatePivotKeyframeEasing(clipId: String, relTimeMs: Long, easing: EasingType) {
        updateClip(clipId, "Change Pivot Keyframe Curve") { clip ->
            val updatedMap = clip.keyframeTracks.toMutableMap()
            listOf(AnimatableProperty.PIVOT_X, AnimatableProperty.PIVOT_Y).forEach { prop ->
                val track = updatedMap[prop] ?: return@forEach
                val target = track.getKeyframeAt(relTimeMs, toleranceMs = 160L) ?: return@forEach
                updatedMap[prop] = track.copy(
                    keyframes = track.keyframes.map { if (it.id == target.id) it.copy(easing = easing) else it }
                )
            }
            clip.copy(keyframeTracks = updatedMap)
        }
    }

    fun updateLightConfig(clipId: String, lightConfig: com.example.model.LightConfig) {
        updateClip(clipId, "Adjust Light", coalesceIntervalMs = 200L) { clip ->
            clip.copy(lightConfig = lightConfig)
        }
    }

    fun updateClipBlendMode(clipId: String, blendMode: com.example.model.ClipBlendMode) {
        updateClip(clipId, "Blend Mode: ${blendMode.label}") { clip ->
            clip.copy(blendMode = blendMode)
        }
    }

    fun updateClipMotionBlur(clipId: String, motionBlur: com.example.model.MotionBlurConfig) {
        val label = if (motionBlur.enabled) "Enable Motion Blur" else "Disable Motion Blur"
        updateClip(clipId, label, coalesceIntervalMs = 200L) { clip ->
            clip.copy(motionBlur = motionBlur)
        }
    }

    fun setClipTransition(clipId: String, transition: com.example.model.ClipTransition?) {
        val label = transition?.takeIf { it.type != com.example.model.TransitionType.NONE }
            ?.let { "Transition: ${it.type.label}" } ?: "Clear Transition"
        updateClip(clipId, label) { clip ->
            clip.copy(inTransition = transition?.takeIf { it.type != com.example.model.TransitionType.NONE })
        }
    }

    fun updateClipSpeedRamp(clipId: String, points: List<com.example.model.SpeedRampPoint>) {
        updateClip(clipId, "Speed Ramp Curve", coalesceIntervalMs = 200L) { clip ->
            clip.copy(speedRampPoints = points.sortedBy { it.positionFraction })
        }
    }

    fun updateClipProxy(clipId: String, status: com.example.model.ProxyStatus, proxyUri: String?) {
        updateClip(clipId, "Proxy ${status.label}") { clip ->
            clip.copy(proxyStatus = status, proxyUri = proxyUri)
        }
    }

    fun moveClipTime(clipId: String, newStartTimeMs: Long) {
        val cur = _currentProject.value
        val clampedStart = newStartTimeMs.coerceAtLeast(0L)
        val updatedTracks = cur.tracks.map { track ->
            track.copy(
                clips = track.clips.map { clip ->
                    if (clip.id == clipId) clip.copy(startTimeMs = clampedStart) else clip
                }
            )
        }
        val maxEnd = updatedTracks.flatMap { it.clips }.maxOfOrNull { it.endTimeMs } ?: cur.durationMs
        updateCurrentProject(
            cur.copy(tracks = updatedTracks, durationMs = maxOf(cur.durationMs, maxEnd)),
            "Move Clip",
            coalesceIntervalMs = 250L
        )
    }

    fun updateClipSpeed(
        clipId: String,
        speed: Float,
        preserveAudioPitch: Boolean,
        isReversed: Boolean,
        adjustDuration: Boolean = true
    ) {
        val safeSpeed = speed.coerceIn(0.25f, 4.0f)
        val cur = _currentProject.value
        val existingClip = cur.findClip(clipId) ?: return
        val newDuration = if (adjustDuration && existingClip.speed > 0f) {
            ((existingClip.durationMs * existingClip.speed) / safeSpeed).toLong().coerceIn(300L, 600_000L)
        } else {
            existingClip.durationMs
        }
        val ratio = if (existingClip.durationMs > 0L) {
            newDuration.toFloat() / existingClip.durationMs.toFloat()
        } else 1f

        val updatedTracks = cur.tracks.map { track ->
            track.copy(
                clips = track.clips.map { clip ->
                    if (clip.id == clipId) {
                        val rescaledKfs = if (adjustDuration && ratio != 1f) {
                            clip.keyframeTracks.mapValues { (_, kfTrack) ->
                                kfTrack.copy(
                                    keyframes = kfTrack.keyframes.map { kf ->
                                        kf.copy(timeMs = (kf.timeMs * ratio).toLong().coerceIn(0L, newDuration))
                                    }
                                )
                            }
                        } else clip.keyframeTracks
                        val rescaledMarkers = if (adjustDuration && ratio != 1f) {
                            clip.beatMarkersMs.map { m ->
                                (m * ratio).toLong().coerceIn(0L, newDuration)
                            }.distinct().sorted()
                        } else clip.beatMarkersMs
                        clip.copy(
                            speed = safeSpeed,
                            preserveAudioPitch = preserveAudioPitch,
                            isReversed = isReversed,
                            durationMs = newDuration,
                            keyframeTracks = rescaledKfs,
                            beatMarkersMs = rescaledMarkers
                        )
                    } else clip
                }
            )
        }
        val maxEnd = updatedTracks.flatMap { it.clips }.maxOfOrNull { it.endTimeMs } ?: cur.durationMs
        val newProjDur = maxOf(cur.durationMs, maxEnd)
        updateCurrentProject(
            cur.copy(tracks = updatedTracks, durationMs = newProjDur),
            "Clip Speed ${String.format(java.util.Locale.US, "%.2fx", safeSpeed)}",
            coalesceIntervalMs = 200L
        )
    }

    fun updateClipTextConfig(clipId: String, textConfig: com.example.model.TextConfig) {
        updateClip(clipId, "Update Text Style", coalesceIntervalMs = 250L) { clip ->
            clip.copy(
                title = textConfig.text.take(28).ifBlank { clip.title },
                textConfig = textConfig
            )
        }
    }

    fun applyCameraTracking(
        sourceClipId: String,
        targetClipId: String,
        points: List<com.example.model.CameraTrackPoint>,
        applyTranslation: Boolean,
        applyScale: Boolean,
        stabilizeMode: Boolean = false
    ) {
        val cur = _currentProject.value
        val updatedTracks = cur.tracks.map { track ->
            track.copy(
                clips = track.clips.map { clip ->
                    var next = clip
                    if (clip.id == sourceClipId) {
                        next = next.copy(cameraTrackPoints = points)
                    }
                    if (clip.id == targetClipId && points.isNotEmpty()) {
                        val updatedMap = next.keyframeTracks.toMutableMap()
                        val sign = if (stabilizeMode) -1f else 1f
                        if (applyTranslation) {
                            val pxKfs = points.map { pt ->
                                Keyframe(
                                    timeMs = pt.timeMs.coerceIn(0L, next.durationMs),
                                    value = (next.baseTransform.positionX + sign * pt.x)
                                        .coerceIn(AnimatableProperty.POSITION_X.minVal, AnimatableProperty.POSITION_X.maxVal),
                                    easing = EasingType.Linear
                                )
                            }
                            val pyKfs = points.map { pt ->
                                Keyframe(
                                    timeMs = pt.timeMs.coerceIn(0L, next.durationMs),
                                    value = (next.baseTransform.positionY + sign * pt.y)
                                        .coerceIn(AnimatableProperty.POSITION_Y.minVal, AnimatableProperty.POSITION_Y.maxVal),
                                    easing = EasingType.Linear
                                )
                            }
                            updatedMap[AnimatableProperty.POSITION_X] = KeyframeTrack(AnimatableProperty.POSITION_X, pxKfs)
                            updatedMap[AnimatableProperty.POSITION_Y] = KeyframeTrack(AnimatableProperty.POSITION_Y, pyKfs)
                        }
                        if (applyScale) {
                            val scKfs = points.map { pt ->
                                val targetScale = if (stabilizeMode) (2f - pt.scale) else pt.scale
                                Keyframe(
                                    timeMs = pt.timeMs.coerceIn(0L, next.durationMs),
                                    value = (next.baseTransform.scaleX * targetScale)
                                        .coerceIn(AnimatableProperty.SCALE.minVal, AnimatableProperty.SCALE.maxVal),
                                    easing = EasingType.Linear
                                )
                            }
                            updatedMap[AnimatableProperty.SCALE] = KeyframeTrack(AnimatableProperty.SCALE, scKfs)
                        }
                        next = next.copy(keyframeTracks = updatedMap, cameraTrackPoints = points)
                    }
                    next
                }
            )
        }
        val modeLabel = if (stabilizeMode) "Stabilize" else "Camera Track"
        updateCurrentProject(cur.copy(tracks = updatedTracks), "$modeLabel (${points.size} pts)")
    }

    // --- MASKING MANAGEMENT ---
    fun addMaskToClip(clipId: String, mask: MaskConfig) {
        updateClip(clipId, "Add Mask (${mask.name})") { clip ->
            clip.copy(masks = clip.masks + mask)
        }
    }

    fun updateMaskOnClip(clipId: String, updatedMask: MaskConfig) {
        updateClip(clipId, "Update Mask (${updatedMask.name})", coalesceIntervalMs = 250L) { clip ->
            clip.copy(masks = clip.masks.map { if (it.id == updatedMask.id) updatedMask else it })
        }
    }

    fun deleteMaskFromClip(clipId: String, maskId: String) {
        updateClip(clipId, "Delete Mask") { clip ->
            clip.copy(masks = clip.masks.filter { it.id != maskId })
        }
    }

    fun toggleMaskKeyframe(clipId: String, maskId: String, playheadTimeMs: Long) {
        updateClip(clipId, "Toggle Mask Keyframe") { clip ->
            val relTime = (playheadTimeMs - clip.startTimeMs).coerceIn(0L, clip.durationMs)
            val updatedMasks = clip.masks.map { mask ->
                if (mask.id == maskId) {
                    val existing = mask.keyframes.find { kotlin.math.abs(it.timeMs - relTime) <= 160L }
                    val newKfs = if (existing != null) {
                        mask.keyframes.filter { it.id != existing.id }
                    } else {
                        val newKf = MaskKeyframe(
                            timeMs = relTime,
                            positionX = mask.positionX,
                            positionY = mask.positionY,
                            scale = mask.scaleX,
                            rotation = mask.rotation,
                            featherPx = mask.featherPx
                        )
                        (mask.keyframes + newKf).sortedBy { it.timeMs }
                    }
                    mask.copy(isAnimated = true, keyframes = newKfs)
                } else mask
            }
            clip.copy(masks = updatedMasks)
        }
    }

    // --- MARKETPLACE & REVIEWS ---
    fun addReviewToMarketplaceItem(itemId: String, review: ReviewItem) {
        val items = _marketplaceItems.value.map { item ->
            if (item.id == itemId) {
                val newReviews = listOf(review) + item.reviews
                val newAvg = newReviews.map { it.rating }.average().toFloat()
                item.copy(reviews = newReviews, averageRating = newAvg)
            } else item
        }
        _marketplaceItems.value = items
    }

    fun publishCreationToMarketplace(item: MarketplaceItem) {
        _marketplaceItems.value = listOf(item) + _marketplaceItems.value
    }

    fun incrementDownloadCount(itemId: String) {
        _marketplaceItems.value = _marketplaceItems.value.map {
            if (it.id == itemId) it.copy(downloadsCount = it.downloadsCount + 1) else it
        }
    }

    // --- MUSIC IMPORT TO PROJECT ---
    fun importMusicTrackToProject(track: MusicTrack, playheadTimeMs: Long) {
        val cur = _currentProject.value
        val audioTrack = cur.tracks.find { it.type == TrackType.AUDIO }

        val newClip = ClipItem(
            id = UUID.randomUUID().toString(),
            trackId = audioTrack?.id ?: "track_audio_imported",
            title = "${track.title} (${track.artist})",
            type = com.example.model.ClipType.AUDIO,
            colorHex = track.coverColorHex,
            startTimeMs = playheadTimeMs,
            durationMs = (track.durationSec * 1000L).coerceAtMost(cur.durationMs - playheadTimeMs).coerceAtLeast(4000L),
            volume = 0.9f,
            waveformSamples = track.waveformSamples
        )

        val updatedTracks = if (audioTrack != null) {
            cur.tracks.map {
                if (it.id == audioTrack.id) it.copy(clips = it.clips + newClip) else it
            }
        } else {
            val createdTrack = Track(
                id = "track_audio_imported",
                name = "Audio Soundtrack",
                type = TrackType.AUDIO,
                clips = listOf(newClip)
            )
            cur.tracks + createdTrack
        }

        updateCurrentProject(cur.copy(tracks = updatedTracks), "Import Music (${track.title})")
    }

    // --- VOICE-OVER RECORDING IMPORT ---
    fun importVoiceOverToProject(voiceOver: com.example.engine.RecordedVoiceOver, playheadTimeMs: Long) {
        val cur = _currentProject.value
        val audioTrack = cur.tracks.find { it.type == TrackType.AUDIO }

        val newClip = ClipItem(
            id = UUID.randomUUID().toString(),
            trackId = audioTrack?.id ?: "track_voiceovers",
            title = "🎙️ ${voiceOver.title}",
            type = com.example.model.ClipType.AUDIO,
            mediaUri = voiceOver.fileUri,
            colorHex = 0xFF8E24AA,
            startTimeMs = playheadTimeMs,
            durationMs = voiceOver.durationMs,
            volume = 1.0f,
            waveformSamples = voiceOver.waveformPoints
        )

        val updatedTracks = if (audioTrack != null) {
            cur.tracks.map {
                if (it.id == audioTrack.id) it.copy(clips = it.clips + newClip) else it
            }
        } else {
            val createdTrack = Track(
                id = "track_voiceovers",
                name = "Voice-overs & Audio",
                type = TrackType.AUDIO,
                clips = listOf(newClip)
            )
            cur.tracks + createdTrack
        }

        val updatedDuration = maxOf(cur.durationMs, playheadTimeMs + voiceOver.durationMs)
        updateCurrentProject(
            cur.copy(tracks = updatedTracks, durationMs = updatedDuration),
            "Record ${voiceOver.title}"
        )
    }

    // --- AI KINETIC CAPTIONS INSERTION ---
    fun addCaptionsToProject(captions: List<com.example.engine.AiCaptionItem>, baseTimeMs: Long) {
        val cur = _currentProject.value
        val textTrack = cur.tracks.find { it.type == TrackType.TEXT_STICKER }

        val newClips = captions.mapIndexed { index, cap ->
            val clipStartTime = (baseTimeMs + cap.startOffsetMs).coerceIn(0L, (cur.durationMs - 500L).coerceAtLeast(0L))
            val clipDur = cap.durationMs.coerceAtMost(cur.durationMs - clipStartTime).coerceAtLeast(600L)
            ClipItem(
                id = UUID.randomUUID().toString(),
                trackId = textTrack?.id ?: "track_text_captions",
                title = cap.text,
                type = com.example.model.ClipType.TEXT,
                startTimeMs = clipStartTime,
                durationMs = clipDur,
                baseTransform = com.example.model.TransformState(
                    positionY = 120f,
                    scaleX = if (cap.isEmphasis) 1.25f else 1.0f,
                    scaleY = if (cap.isEmphasis) 1.25f else 1.0f
                ),
                textConfig = com.example.model.TextConfig(
                    text = cap.text,
                    fontSizeSp = if (cap.isEmphasis) 32f else 24f,
                    textColor = cap.colorHex,
                    isBold = true,
                    strokeColor = 0xFF000000,
                    strokeWidth = if (cap.isEmphasis) 4f else 2f
                )
            )
        }

        val updatedTracks = if (textTrack != null) {
            cur.tracks.map {
                if (it.id == textTrack.id) it.copy(clips = it.clips + newClips) else it
            }
        } else {
            val createdTrack = Track(
                id = "track_text_captions",
                name = "AI Kinetic Captions",
                type = TrackType.TEXT_STICKER,
                clips = newClips
            )
            cur.tracks + createdTrack
        }

        updateCurrentProject(cur.copy(tracks = updatedTracks), "Add AI Captions (${captions.size})")
    }

    // --- CLIP-SELECTED DOCK ACTIONS ---
    fun updateClipVolume(clipId: String, volume: Float) {
        val safeVol = volume.coerceIn(0f, 2.0f)
        updateClip(clipId, "Adjust Volume", coalesceIntervalMs = 200L) { clip ->
            clip.copy(volume = safeVol)
        }
    }

    fun applyClipAnimation(clipId: String, animId: String, label: String) {
        updateClip(clipId, "Animation: $label") { clip ->
            val updatedText = clip.textConfig?.let { tc ->
                val mapped = when (animId) {
                    "fade_in" -> com.example.model.TextAnimationType.FADE_POP
                    "pop_zoom" -> com.example.model.TextAnimationType.BOUNCE_IN
                    "slide_up" -> com.example.model.TextAnimationType.SLIDE_UP
                    "pulse_loop" -> com.example.model.TextAnimationType.ZOOM_BURST
                    "rotate_in" -> com.example.model.TextAnimationType.TRACKING_REVEAL
                    else -> com.example.model.TextAnimationType.NONE
                }
                tc.copy(animationType = mapped)
            }
            val updatedTracks = clip.keyframeTracks.toMutableMap()
            val dur = clip.durationMs.coerceAtLeast(300L)
            val introEnd = (dur / 3L).coerceIn(250L, 650L)
            when (animId) {
                "none" -> {
                    updatedTracks.remove(AnimatableProperty.OPACITY)
                    updatedTracks.remove(AnimatableProperty.SCALE)
                    updatedTracks.remove(AnimatableProperty.POSITION_Y)
                    updatedTracks.remove(AnimatableProperty.ROTATION)
                }
                "fade_in" -> {
                    updatedTracks[AnimatableProperty.OPACITY] = KeyframeTrack(
                        property = AnimatableProperty.OPACITY,
                        keyframes = listOf(
                            Keyframe(timeMs = 0L, value = 0f, easing = EasingType.EaseOut),
                            Keyframe(timeMs = introEnd, value = 1f, easing = EasingType.Linear)
                        )
                    )
                }
                "pop_zoom" -> {
                    updatedTracks[AnimatableProperty.SCALE] = KeyframeTrack(
                        property = AnimatableProperty.SCALE,
                        keyframes = listOf(
                            Keyframe(timeMs = 0L, value = 0.65f, easing = EasingType.Bounce),
                            Keyframe(timeMs = introEnd, value = 1.0f, easing = EasingType.EaseOut)
                        )
                    )
                }
                "slide_up" -> {
                    val baseY = clip.baseTransform.positionY
                    updatedTracks[AnimatableProperty.POSITION_Y] = KeyframeTrack(
                        property = AnimatableProperty.POSITION_Y,
                        keyframes = listOf(
                            Keyframe(timeMs = 0L, value = (baseY + 140f).coerceIn(AnimatableProperty.POSITION_Y.minVal, AnimatableProperty.POSITION_Y.maxVal), easing = EasingType.EaseOut),
                            Keyframe(timeMs = introEnd, value = baseY, easing = EasingType.Linear)
                        )
                    )
                }
                "pulse_loop" -> {
                    val mid = dur / 2L
                    updatedTracks[AnimatableProperty.SCALE] = KeyframeTrack(
                        property = AnimatableProperty.SCALE,
                        keyframes = listOf(
                            Keyframe(timeMs = 0L, value = 1.0f, easing = EasingType.EaseInOut),
                            Keyframe(timeMs = mid, value = 1.14f, easing = EasingType.EaseInOut),
                            Keyframe(timeMs = dur, value = 1.0f, easing = EasingType.Linear)
                        )
                    )
                }
                "rotate_in" -> {
                    updatedTracks[AnimatableProperty.ROTATION] = KeyframeTrack(
                        property = AnimatableProperty.ROTATION,
                        keyframes = listOf(
                            Keyframe(timeMs = 0L, value = -25f, easing = EasingType.EaseOut),
                            Keyframe(timeMs = introEnd, value = 0f, easing = EasingType.Linear)
                        )
                    )
                }
            }
            clip.copy(textConfig = updatedText, keyframeTracks = updatedTracks)
        }
    }

    fun addBeatPulseAtTime(clipId: String, playheadTimeMs: Long, withPulse: Boolean = true) {
        updateClip(clipId, "Add Beat Marker") { clip ->
            val relTime = (playheadTimeMs - clip.startTimeMs).coerceIn(0L, clip.durationMs)
            val updatedMarkers = (clip.beatMarkersMs.filterNot { kotlin.math.abs(it - relTime) <= 80L } + relTime).sorted()
            val updatedMap = clip.keyframeTracks.toMutableMap()
            if (withPulse) {
                val existing = clip.keyframeTracks[AnimatableProperty.SCALE]?.keyframes.orEmpty().toMutableList()
                val beatEnd = (relTime + 140L).coerceAtMost(clip.durationMs)
                existing.removeAll { kotlin.math.abs(it.timeMs - relTime) <= 80L }
                existing.add(Keyframe(timeMs = relTime, value = 1.12f, easing = EasingType.EaseOut))
                if (beatEnd > relTime) {
                    existing.removeAll { kotlin.math.abs(it.timeMs - beatEnd) <= 40L }
                    existing.add(Keyframe(timeMs = beatEnd, value = 1.0f, easing = EasingType.EaseInOut))
                }
                updatedMap[AnimatableProperty.SCALE] = KeyframeTrack(
                    property = AnimatableProperty.SCALE,
                    keyframes = existing.sortedBy { it.timeMs }
                )
            }
            clip.copy(keyframeTracks = updatedMap, beatMarkersMs = updatedMarkers)
        }
    }

    fun applyBeatMarkersToClip(clipId: String, bpm: Int, withPulse: Boolean = true) {
        val safeBpm = bpm.coerceIn(60, 200)
        val intervalMs = (60_000L / safeBpm).coerceAtLeast(250L)
        updateClip(clipId, "Beats $safeBpm BPM") { clip ->
            val markers = mutableListOf<Long>()
            val kfs = mutableListOf<Keyframe>()
            var t = 0L
            while (t < clip.durationMs) {
                markers.add(t)
                if (withPulse) {
                    kfs.add(Keyframe(timeMs = t, value = 1.12f, easing = EasingType.EaseOut))
                    val settle = (t + 140L).coerceAtMost(clip.durationMs)
                    if (settle > t && settle < t + intervalMs) {
                        kfs.add(Keyframe(timeMs = settle, value = 1.0f, easing = EasingType.Linear))
                    }
                }
                t += intervalMs
            }
            val updatedMap = clip.keyframeTracks.toMutableMap()
            if (withPulse) {
                updatedMap[AnimatableProperty.SCALE] = KeyframeTrack(
                    property = AnimatableProperty.SCALE,
                    keyframes = kfs.sortedBy { it.timeMs }
                )
            }
            clip.copy(keyframeTracks = updatedMap, beatMarkersMs = markers)
        }
    }

    fun removeBeatMarkerAtTime(clipId: String, markerRelMs: Long) {
        updateClip(clipId, "Remove Beat Marker") { clip ->
            val updatedMarkers = clip.beatMarkersMs.filterNot { kotlin.math.abs(it - markerRelMs) <= 80L }
            val updatedMap = clip.keyframeTracks.toMutableMap()
            val scaleTrack = updatedMap[AnimatableProperty.SCALE]
            if (scaleTrack != null) {
                val filteredScale = scaleTrack.keyframes.filterNot { kf ->
                    val atBeat = kotlin.math.abs(kf.timeMs - markerRelMs) <= 80L && kotlin.math.abs(kf.value - 1.12f) < 0.02f
                    val atSettle = kotlin.math.abs(kf.timeMs - (markerRelMs + 140L).coerceAtMost(clip.durationMs)) <= 40L && kotlin.math.abs(kf.value - 1.0f) < 0.02f
                    atBeat || atSettle
                }
                if (filteredScale.isEmpty()) updatedMap.remove(AnimatableProperty.SCALE)
                else updatedMap[AnimatableProperty.SCALE] = scaleTrack.copy(keyframes = filteredScale)
            }
            clip.copy(keyframeTracks = updatedMap, beatMarkersMs = updatedMarkers)
        }
    }

    fun clearBeatMarkers(clipId: String) {
        updateClip(clipId, "Clear Beat Markers") { clip ->
            val updatedMap = clip.keyframeTracks.toMutableMap()
            updatedMap.remove(AnimatableProperty.SCALE)
            clip.copy(keyframeTracks = updatedMap, beatMarkersMs = emptyList())
        }
    }

    fun replaceClipContent(clipId: String, replacement: ClipItem) {
        val cur = _currentProject.value
        val existing = cur.findClip(clipId) ?: return
        updateClip(clipId, "Replace '${existing.title}'") { old ->
            old.copy(
                title = replacement.title,
                type = replacement.type,
                assetResId = replacement.assetResId,
                mediaUri = replacement.mediaUri,
                colorHex = replacement.colorHex,
                textConfig = replacement.textConfig,
                shapeConfig = replacement.shapeConfig,
                stickerConfig = replacement.stickerConfig,
                nullConfig = replacement.nullConfig,
                cameraConfig = replacement.cameraConfig,
                model3dConfig = replacement.model3dConfig,
                lightConfig = replacement.lightConfig,
                waveformSamples = replacement.waveformSamples
            )
        }
    }

    fun wouldCreateParentCycle(project: Project, childClipId: String, candidateParentId: String?): Boolean {
        if (candidateParentId.isNullOrBlank()) return false
        if (candidateParentId == childClipId) return true
        val visited = mutableSetOf(childClipId)
        var cursorId: String? = candidateParentId
        var depth = 0
        while (!cursorId.isNullOrBlank() && depth < 32) {
            if (!visited.add(cursorId)) return true
            cursorId = project.findClip(cursorId)?.parentClipId
            depth++
        }
        return false
    }

    fun linkClipToParent(childClipId: String, parentClipId: String?): Boolean {
        val cur = _currentProject.value
        val child = cur.findClip(childClipId) ?: return false
        if (parentClipId != null) {
            if (cur.findClip(parentClipId) == null) return false
            if (wouldCreateParentCycle(cur, childClipId, parentClipId)) return false
        }
        val parentTitle = parentClipId?.let { cur.findClip(it)?.title }
        val actionLabel = if (parentTitle != null) {
            "Link '${child.title}' to '$parentTitle'"
        } else {
            "Unlink '${child.title}' Parent"
        }
        updateClip(childClipId, actionLabel) { clip ->
            clip.copy(parentClipId = parentClipId)
        }
        return true
    }

    fun updateNullConfig(clipId: String, nullConfig: com.example.model.NullConfig) {
        updateClip(clipId, "Null Options", coalesceIntervalMs = 250L) { clip ->
            clip.copy(nullConfig = nullConfig)
        }
    }

    fun updateCameraConfig(clipId: String, cameraConfig: com.example.model.CameraConfig) {
        updateClip(clipId, "Camera Options", coalesceIntervalMs = 250L) { clip ->
            clip.copy(cameraConfig = cameraConfig)
        }
    }

    fun resetClipTransform(clipId: String) {
        updateClip(clipId, "Reset Transform") { clip ->
            clip.copy(baseTransform = com.example.model.TransformState())
        }
    }

    fun toggleClipOverlayTrack(clipId: String): TrackType? {
        val cur = _currentProject.value
        val sourceTrack = cur.tracks.find { t -> t.clips.any { it.id == clipId } } ?: return null
        val clip = sourceTrack.clips.find { it.id == clipId } ?: return null
        val targetType = if (sourceTrack.type == TrackType.OVERLAY) TrackType.MAIN_VIDEO else TrackType.OVERLAY
        val existingTarget = cur.tracks.find { it.type == targetType }

        val targetTrackId = existingTarget?.id
            ?: "track_${targetType.name.lowercase()}_${UUID.randomUUID().toString().take(4)}"
        val movedClip = clip.copy(trackId = targetTrackId)

        val tracksWithoutClip = cur.tracks.map { track ->
            if (track.id == sourceTrack.id) {
                track.copy(clips = track.clips.filter { it.id != clipId })
            } else track
        }

        val finalTracks = if (existingTarget != null) {
            tracksWithoutClip.map { track ->
                if (track.id == targetTrackId) {
                    track.copy(clips = track.clips + movedClip)
                } else track
            }
        } else {
            tracksWithoutClip + Track(
                id = targetTrackId,
                name = targetType.label,
                type = targetType,
                clips = listOf(movedClip)
            )
        }

        val actionLabel = if (targetType == TrackType.OVERLAY) "Move '${clip.title}' to Overlay" else "Move '${clip.title}' to Main Track"
        updateCurrentProject(cur.copy(tracks = finalTracks), actionLabel)
        return targetType
    }

    fun freezeClipAtPlayhead(clipId: String, playheadTimeMs: Long): ClipItem? {
        val cur = _currentProject.value
        val sourceTrack = cur.tracks.find { t -> t.clips.any { it.id == clipId } } ?: return null
        val clip = sourceTrack.clips.find { it.id == clipId } ?: return null
        val freezeDurationMs = 2000L
        val insertStart = playheadTimeMs.coerceIn(clip.startTimeMs, clip.endTimeMs)

        val frozenClip = clip.copy(
            id = UUID.randomUUID().toString(),
            title = "${clip.title} (Freeze)",
            startTimeMs = insertStart,
            durationMs = freezeDurationMs,
            speed = 1.0f,
            isReversed = false,
            volume = 0f,
            keyframeTracks = emptyMap()
        )

        val updatedTracks = cur.tracks.map { track ->
            if (track.id != sourceTrack.id) track
            else {
                val rebuilt = mutableListOf<ClipItem>()
                track.clips.forEach { c ->
                    if (c.id != clipId) {
                        rebuilt.add(
                            if (c.startTimeMs >= insertStart) c.copy(startTimeMs = c.startTimeMs + freezeDurationMs) else c
                        )
                    } else if (insertStart > c.startTimeMs && insertStart < c.endTimeMs) {
                        val beforeDur = insertStart - c.startTimeMs
                        val afterDur = c.endTimeMs - insertStart
                        rebuilt.add(c.copy(durationMs = beforeDur))
                        rebuilt.add(frozenClip)
                        rebuilt.add(
                            c.copy(
                                id = UUID.randomUUID().toString(),
                                title = "${c.title} (Resumed)",
                                startTimeMs = insertStart + freezeDurationMs,
                                durationMs = afterDur
                            )
                        )
                    } else {
                        rebuilt.add(c)
                        rebuilt.add(frozenClip.copy(startTimeMs = c.endTimeMs))
                    }
                }
                track.copy(clips = rebuilt)
            }
        }
        val maxEnd = updatedTracks.flatMap { it.clips }.maxOfOrNull { it.endTimeMs } ?: cur.durationMs
        updateCurrentProject(
            cur.copy(tracks = updatedTracks, durationMs = maxOf(cur.durationMs, maxEnd)),
            "Freeze Frame '${clip.title}'"
        )
        return frozenClip
    }

    fun unlinkClipAudioOrLock(clipId: String): String? {
        val cur = _currentProject.value
        val clip = cur.findClip(clipId) ?: return null
        if (clip.isLocked) {
            updateClip(clipId, "Unlink '${clip.title}'") { it.copy(isLocked = false) }
            return "Unlinked '${clip.title}'"
        }
        if (clip.type == com.example.model.ClipType.VIDEO_SAMPLE && clip.volume > 0.001f) {
            val existingAudioTrack = cur.tracks.find { it.type == TrackType.AUDIO }
            val audioTrackId = existingAudioTrack?.id
                ?: "track_detached_audio_${UUID.randomUUID().toString().take(4)}"
            val detachedAudio = ClipItem(
                id = UUID.randomUUID().toString(),
                trackId = audioTrackId,
                title = "${clip.title} (Audio)",
                type = com.example.model.ClipType.AUDIO,
                mediaUri = clip.mediaUri,
                colorHex = 0xFF00BFA5,
                startTimeMs = clip.startTimeMs,
                durationMs = clip.durationMs,
                volume = clip.volume,
                waveformSamples = clip.waveformSamples.ifEmpty {
                    listOf(0.25f, 0.55f, 0.8f, 0.45f, 0.7f, 0.9f, 0.5f, 0.35f)
                }
            )
            val mutedTracks = cur.tracks.map { track ->
                track.copy(
                    clips = track.clips.map {
                        if (it.id == clipId) it.copy(volume = 0f, isLocked = false) else it
                    }
                )
            }
            val finalTracks = if (existingAudioTrack != null) {
                mutedTracks.map { track ->
                    if (track.id == audioTrackId) track.copy(clips = track.clips + detachedAudio) else track
                }
            } else {
                mutedTracks + Track(
                    id = audioTrackId,
                    name = "Audio",
                    type = TrackType.AUDIO,
                    clips = listOf(detachedAudio)
                )
            }
            updateCurrentProject(cur.copy(tracks = finalTracks), "Unlink Audio '${clip.title}'")
            return "Detached audio from '${clip.title}'"
        }
        updateClip(clipId, "Unlink '${clip.title}'") { it.copy(isLocked = false) }
        return "Unlinked '${clip.title}'"
    }

    fun moveClipLayerUp(clipId: String): Boolean {
        val cur = _currentProject.value
        val layers = cur.orderedVisualLayers(includeAudioTracks = false)
        val currentIdx = layers.indexOfFirst { it.clip.id == clipId }
        if (currentIdx < 0 || currentIdx >= layers.lastIndex) return false

        val currentLayer = layers[currentIdx]
        val currentClip = currentLayer.clip
        val overlappingHigherIdx = ((currentIdx + 1)..layers.lastIndex).firstOrNull { j ->
            val other = layers[j].clip
            other.startTimeMs < currentClip.endTimeMs && currentClip.startTimeMs < other.endTimeMs
        }
        val targetIdx = overlappingHigherIdx ?: (currentIdx + 1)

        val reordered = layers.toMutableList()
        val moved = reordered.removeAt(currentIdx)
        reordered.add(targetIdx, moved)

        val zMap = reordered.withIndex().associate { (idx, item) -> item.clip.id to idx }
        val targetLayer = layers[targetIdx]
        val sameTrack = currentLayer.track.id == targetLayer.track.id

        val updatedTracks = cur.tracks.map { track ->
            val updatedClips = if (sameTrack && track.id == currentLayer.track.id) {
                val mutableClips = track.clips.toMutableList()
                val oldClipPos = mutableClips.indexOfFirst { it.id == currentClip.id }
                val targetClipPos = mutableClips.indexOfFirst { it.id == targetLayer.clip.id }
                if (oldClipPos >= 0 && targetClipPos >= 0 && oldClipPos < targetClipPos) {
                    val c = mutableClips.removeAt(oldClipPos)
                    mutableClips.add(targetClipPos, c)
                }
                mutableClips.map { c -> c.copy(zOrder = zMap[c.id] ?: c.zOrder) }
            } else {
                track.clips.map { c -> c.copy(zOrder = zMap[c.id] ?: c.zOrder) }
            }
            track.copy(clips = updatedClips)
        }
        updateCurrentProject(cur.copy(tracks = updatedTracks), "Move '${currentClip.title}' Layer Up")
        return true
    }

    fun moveClipLayerDown(clipId: String): Boolean {
        val cur = _currentProject.value
        val layers = cur.orderedVisualLayers(includeAudioTracks = false)
        val currentIdx = layers.indexOfFirst { it.clip.id == clipId }
        if (currentIdx <= 0) return false

        val currentLayer = layers[currentIdx]
        val currentClip = currentLayer.clip
        val overlappingLowerIdx = (currentIdx - 1 downTo 0).firstOrNull { j ->
            val other = layers[j].clip
            other.startTimeMs < currentClip.endTimeMs && currentClip.startTimeMs < other.endTimeMs
        }
        val targetIdx = overlappingLowerIdx ?: (currentIdx - 1)

        val reordered = layers.toMutableList()
        val moved = reordered.removeAt(currentIdx)
        reordered.add(targetIdx, moved)

        val zMap = reordered.withIndex().associate { (idx, item) -> item.clip.id to idx }
        val targetLayer = layers[targetIdx]
        val sameTrack = currentLayer.track.id == targetLayer.track.id

        val updatedTracks = cur.tracks.map { track ->
            val updatedClips = if (sameTrack && track.id == currentLayer.track.id) {
                val mutableClips = track.clips.toMutableList()
                val oldClipPos = mutableClips.indexOfFirst { it.id == currentClip.id }
                val targetClipPos = mutableClips.indexOfFirst { it.id == targetLayer.clip.id }
                if (oldClipPos >= 0 && targetClipPos >= 0 && oldClipPos > targetClipPos) {
                    val c = mutableClips.removeAt(oldClipPos)
                    mutableClips.add(targetClipPos, c)
                }
                mutableClips.map { c -> c.copy(zOrder = zMap[c.id] ?: c.zOrder) }
            } else {
                track.clips.map { c -> c.copy(zOrder = zMap[c.id] ?: c.zOrder) }
            }
            track.copy(clips = updatedClips)
        }
        updateCurrentProject(cur.copy(tracks = updatedTracks), "Move '${currentClip.title}' Layer Down")
        return true
    }

    fun moveTrackUp(trackId: String): Boolean {
        val cur = _currentProject.value
        val idx = cur.tracks.indexOfFirst { it.id == trackId }
        if (idx <= 0) return false
        val mutable = cur.tracks.toMutableList()
        val track = mutable.removeAt(idx)
        mutable.add(idx - 1, track)
        updateCurrentProject(cur.copy(tracks = mutable), "Move Layer '${track.name}' Up")
        return true
    }

    fun moveTrackDown(trackId: String): Boolean {
        val cur = _currentProject.value
        val idx = cur.tracks.indexOfFirst { it.id == trackId }
        if (idx < 0 || idx >= cur.tracks.lastIndex) return false
        val mutable = cur.tracks.toMutableList()
        val track = mutable.removeAt(idx)
        mutable.add(idx + 1, track)
        updateCurrentProject(cur.copy(tracks = mutable), "Move Layer '${track.name}' Down")
        return true
    }
}
