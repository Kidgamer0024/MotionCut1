package com.example

import com.example.data.ProjectRepository
import com.example.data.SampleMarketplaceData
import com.example.data.SampleMusicLibrary
import com.example.data.SampleProjects
import com.example.engine.ColorGradingCompositor
import com.example.engine.KeyframeEvaluator
import com.example.engine.MaskCompositor
import com.example.model.AnimatableProperty
import com.example.model.ColorGradingSettings
import com.example.model.EasingType
import com.example.model.Keyframe
import com.example.model.KeyframeTrack
import com.example.model.LutPreset
import com.example.model.MaskConfig
import com.example.model.MaskKeyframe
import com.example.model.MaskShapeType
import com.example.model.MusicCategory
import com.example.model.ReviewItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.ProjectEntity
import com.example.data.local.ProjectMappers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MotionCutTest {

    @Test
    fun testKeyframeInterpolation() {
        val track = KeyframeTrack(
            property = AnimatableProperty.SCALE,
            keyframes = listOf(
                Keyframe(timeMs = 0L, value = 1.0f, easing = EasingType.Linear),
                Keyframe(timeMs = 1000L, value = 2.0f, easing = EasingType.Linear)
            )
        )

        // At midpoint 500ms -> should be 1.5f
        val midVal = KeyframeEvaluator.interpolate(track, 500L, 1.0f)
        assertEquals(1.5f, midVal, 0.01f)

        // Before start -> clamp to first
        val beforeVal = KeyframeEvaluator.interpolate(track, -100L, 1.0f)
        assertEquals(1.0f, beforeVal, 0.01f)

        // After end -> clamp to last
        val afterVal = KeyframeEvaluator.interpolate(track, 1500L, 1.0f)
        assertEquals(2.0f, afterVal, 0.01f)
    }

    @Test
    fun testCubicBezierGraphEvaluation() {
        // Standard ease in-out
        val yMid = KeyframeEvaluator.solveCubicBezier(0.5f, 0.42f, 0.0f, 0.58f, 1.0f)
        assertEquals(0.5f, yMid, 0.05f)

        // Endpoint boundary checks
        val yZero = KeyframeEvaluator.solveCubicBezier(0f, 0.25f, 0.1f, 0.25f, 1f)
        assertEquals(0f, yZero, 0.01f)

        val yOne = KeyframeEvaluator.solveCubicBezier(1f, 0.25f, 0.1f, 0.25f, 1f)
        assertEquals(1f, yOne, 0.01f)
    }

    @Test
    fun testColorGradingMatrixAndScopes() {
        val settings = ColorGradingSettings(
            lutPreset = LutPreset.CYBER_NEON,
            exposure = 0.5f,
            contrast = 1.2f,
            temperature = -20f
        )

        val matrix = ColorGradingCompositor.createColorMatrix(settings)
        assertNotNull(matrix)

        val scopes = ColorGradingCompositor.computeScopeSamples(settings, 64)
        assertEquals(64, scopes.lumaWaveform.size)
        assertEquals(64, scopes.rParade.size)
        assertEquals(64, scopes.gParade.size)
        assertEquals(64, scopes.bParade.size)

        // Values should be normalized between 0 and 1
        assertTrue(scopes.lumaWaveform.all { it in 0.0f..1.0f })
    }

    @Test
    fun testMaskEvaluationAndAnimation() {
        val animatedMask = MaskConfig(
            id = "mask_test",
            shapeType = MaskShapeType.RECTANGLE,
            featherPx = 10f,
            isAnimated = true,
            keyframes = listOf(
                MaskKeyframe(timeMs = 0L, positionX = 0f, positionY = 0f, scale = 1.0f, rotation = 0f, featherPx = 0f),
                MaskKeyframe(timeMs = 1000L, positionX = 100f, positionY = 50f, scale = 2.0f, rotation = 90f, featherPx = 20f)
            )
        )

        val evalMid = MaskCompositor.evaluateMask(animatedMask, currentTimeMs = 500L, clipStartTimeMs = 0L, clipWidth = 400f, clipHeight = 800f)
        assertEquals(50f, evalMid.positionX, 0.1f)
        assertEquals(25f, evalMid.positionY, 0.1f)
        assertEquals(1.5f, evalMid.scaleX, 0.01f)
        assertEquals(45f, evalMid.rotation, 0.1f)
        assertEquals(10f, evalMid.featherPx, 0.1f)
        assertNotNull(evalMid.path)
        assertFalse(evalMid.isInverted)
    }

    @Test
    fun testMarketplaceReviewSystem() {
        val repo = ProjectRepository()
        val items = repo.marketplaceItems.value
        assertTrue(items.isNotEmpty())

        val firstItem = items.first()
        val initialReviewCount = firstItem.reviews.size

        val newReview = ReviewItem(
            userName = "Pro Director",
            userHandle = "@director_x",
            rating = 5,
            comment = "Astonishing preset quality and smooth transitions!"
        )
        repo.addReviewToMarketplaceItem(firstItem.id, newReview)

        val updated = repo.marketplaceItems.value.find { it.id == firstItem.id }
        assertNotNull(updated)
        assertEquals(initialReviewCount + 1, updated!!.reviews.size)
        assertEquals("Pro Director", updated.reviews.first().userName)
    }

    @Test
    fun testMusicLibraryCategoriesAndImport() {
        val tracks = SampleMusicLibrary.getAllTracks()
        assertTrue(tracks.any { it.category == MusicCategory.UPBEAT })
        assertTrue(tracks.any { it.category == MusicCategory.CINEMATIC })
        assertTrue(tracks.any { it.category == MusicCategory.AMBIENT })
        assertTrue(tracks.any { it.category == MusicCategory.ELECTRONIC })

        val upbeatTrack = tracks.first { it.category == MusicCategory.UPBEAT }
        assertTrue(upbeatTrack.bpm > 100)
        assertTrue(upbeatTrack.waveformSamples.isNotEmpty())

        // Test project audio track import
        val repo = ProjectRepository(seedSampleProjects = true)
        repo.importMusicTrackToProject(upbeatTrack, 1000L)

        val proj = repo.currentProject.value
        val hasImportedTrack = proj.tracks.any { track ->
            track.clips.any { it.title.contains(upbeatTrack.title) }
        }
        assertTrue(hasImportedTrack)
    }

    @Test
    fun testAiVideoCaptionsImportToProject() {
        val repo = ProjectRepository(seedSampleProjects = true)
        val sampleCaptions = listOf(
            com.example.engine.AiCaptionItem(
                text = "VIRAL CUT",
                startOffsetMs = 0L,
                durationMs = 1500L,
                colorHex = 0xFF00E5FF,
                isEmphasis = true
            ),
            com.example.engine.AiCaptionItem(
                text = "NEXT LEVEL SPEED",
                startOffsetMs = 1800L,
                durationMs = 1600L,
                colorHex = 0xFFFFFFFF,
                isEmphasis = false
            )
        )

        repo.addCaptionsToProject(sampleCaptions, baseTimeMs = 500L)

        val proj = repo.currentProject.value
        val textTrack = proj.tracks.find { it.type == com.example.model.TrackType.TEXT_STICKER }
        assertNotNull(textTrack)
        assertTrue(textTrack!!.clips.any { it.title == "VIRAL CUT" && it.textConfig?.isBold == true })
        assertTrue(textTrack.clips.any { it.title == "NEXT LEVEL SPEED" })
    }

    @Test
    fun testAiCutoutMaskStructure() {
        val mask = MaskConfig(
            name = "AI Cutout (Dancer)",
            shapeType = MaskShapeType.FREEFORM_POLYGON,
            featherPx = 14f,
            vertices = listOf(
                com.example.model.MaskVertex(x = -100f, y = -120f),
                com.example.model.MaskVertex(x = 100f, y = -120f),
                com.example.model.MaskVertex(x = 120f, y = 100f),
                com.example.model.MaskVertex(x = 0f, y = 160f),
                com.example.model.MaskVertex(x = -120f, y = 100f)
            )
        )
        val cutoutResult = com.example.engine.AiCutoutResult(
            mask = mask,
            subjectLabel = "Dancer",
            auraColorHex = 0xFF00E5FF,
            confidence = 0.96f
        )

        assertEquals("Dancer", cutoutResult.subjectLabel)
        assertEquals(5, cutoutResult.mask.vertices.size)
        assertEquals(14f, cutoutResult.mask.featherPx, 0.01f)
        assertTrue(cutoutResult.confidence > 0.9f)
    }

    @Test
    fun testActionStackUndoAndRedo() {
        val stack = com.example.data.ActionStack(maxStackSize = 10)
        assertFalse(stack.canUndo.value)
        assertFalse(stack.canRedo.value)

        val projectA = SampleProjects.createCyberpunkProject()
        val projectB = projectA.copy(title = "Edited Title")
        val projectC = projectB.copy(title = "Final Title")

        // 1. Perform edit 1: A -> B
        stack.pushAction("Edit Title 1", projectA)
        assertTrue(stack.canUndo.value)
        assertFalse(stack.canRedo.value)
        assertEquals("Edit Title 1", stack.lastUndoDescription.value)

        // 2. Perform edit 2: B -> C
        stack.pushAction("Edit Title 2", projectB)
        assertEquals(2, stack.undoCount)
        assertEquals(0, stack.redoCount)

        // 3. Undo edit 2 -> restores projectB, pushes current projectC to redo
        val undoResult1 = stack.undo(projectC)
        assertNotNull(undoResult1)
        assertEquals("Edited Title", undoResult1!!.first.title)
        assertEquals("Edit Title 2", undoResult1.second)
        assertTrue(stack.canUndo.value)
        assertTrue(stack.canRedo.value)
        assertEquals("Edit Title 2", stack.lastRedoDescription.value)

        // 4. Undo edit 1 -> restores projectA
        val undoResult2 = stack.undo(undoResult1.first)
        assertNotNull(undoResult2)
        assertEquals(projectA.title, undoResult2!!.first.title)
        assertFalse(stack.canUndo.value)
        assertTrue(stack.canRedo.value)

        // 5. Redo edit 1 -> restores projectB
        val redoResult1 = stack.redo(undoResult2.first)
        assertNotNull(redoResult1)
        assertEquals("Edited Title", redoResult1!!.first.title)
        assertTrue(stack.canUndo.value)

        // 6. Redo edit 2 -> restores projectC
        val redoResult2 = stack.redo(redoResult1.first)
        assertNotNull(redoResult2)
        assertEquals("Final Title", redoResult2!!.first.title)
        assertFalse(stack.canRedo.value)
    }

    @Test
    fun testRepositoryGlobalUndoRedoOperations() {
        val repo = ProjectRepository(seedSampleProjects = true)
        assertFalse(repo.canUndo.value)

        val initialClipsCount = repo.currentProject.value.tracks.first().clips.size
        val targetClip = repo.currentProject.value.tracks.first().clips.first()

        // 1. Duplicate clip
        repo.duplicateClip(targetClip.id)
        val afterDupClipsCount = repo.currentProject.value.tracks.first().clips.size
        assertEquals(initialClipsCount + 1, afterDupClipsCount)
        assertTrue(repo.canUndo.value)

        // 2. Undo duplication
        val undoneDesc = repo.undo()
        assertEquals("Duplicate Clip", undoneDesc)
        assertEquals(initialClipsCount, repo.currentProject.value.tracks.first().clips.size)
        assertTrue(repo.canRedo.value)

        // 3. Redo duplication
        val redoneDesc = repo.redo()
        assertEquals("Duplicate Clip", redoneDesc)
        assertEquals(initialClipsCount + 1, repo.currentProject.value.tracks.first().clips.size)

        // 4. Delete clip
        repo.deleteClip(targetClip.id)
        assertFalse(repo.currentProject.value.tracks.first().clips.any { it.id == targetClip.id })

        // 5. Undo deletion
        val undoDeleteDesc = repo.undo()
        assertNotNull(undoDeleteDesc)
        assertTrue(repo.currentProject.value.tracks.first().clips.any { it.id == targetClip.id })
    }

    @Test
    fun testVoiceOverRecordingImport() {
        val repo = ProjectRepository(seedSampleProjects = true)
        val recordedVoiceOver = com.example.engine.RecordedVoiceOver(
            title = "Voiceover 1",
            durationMs = 4200L,
            waveformPoints = listOf(0.1f, 0.45f, 0.8f, 0.6f, 0.2f),
            fileUri = "file:///data/user/0/com.aistudio.motioncut.vfxpro/files/voiceovers/voiceover_test.wav"
        )

        repo.importVoiceOverToProject(recordedVoiceOver, playheadTimeMs = 2000L)

        val proj = repo.currentProject.value
        val audioTrack = proj.tracks.find { it.type == com.example.model.TrackType.AUDIO }
        assertNotNull(audioTrack)

        val voClip = audioTrack!!.clips.find { it.title.contains("Voiceover 1") }
        assertNotNull(voClip)
        assertEquals(2000L, voClip!!.startTimeMs)
        assertEquals(4200L, voClip.durationMs)
        assertEquals(recordedVoiceOver.fileUri, voClip.mediaUri)
        assertEquals(5, voClip.waveformSamples.size)
        assertTrue(proj.durationMs >= 6200L)
        assertTrue(repo.canUndo.value)

        // Test undoing voice-over insertion
        val undoDesc = repo.undo()
        assertEquals("Record Voiceover 1", undoDesc)
        val audioTrackAfterUndo = repo.currentProject.value.tracks.find { it.type == com.example.model.TrackType.AUDIO }
        assertFalse(audioTrackAfterUndo?.clips?.any { it.title.contains("Voiceover 1") } == true)
    }

    @Test
    fun testRoomDatabaseDaoOperations() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = AppDatabase.createInMemory(context)
        val dao = db.projectDao()

        assertEquals(0, dao.getProjectCount())

        // 1. Insert initial sample projects
        val sampleEntities = ProjectMappers.getInitialEntities()
        assertTrue(sampleEntities.isNotEmpty())
        dao.insertProjects(sampleEntities)

        assertEquals(sampleEntities.size, dao.getProjectCount())
        val fetchedList = dao.getAllProjects().first()
        assertEquals(sampleEntities.size, fetchedList.size)

        val firstProject = fetchedList.first()
        assertNotNull(firstProject.thumbnailResId)
        assertTrue(firstProject.durationMs > 0)
        assertTrue(firstProject.updatedAt > 0)

        // 2. Rename existing project in Room
        val renamedTitle = "Studio Timeline Cut"
        val newTimestamp = System.currentTimeMillis() + 1000L
        dao.renameProject(firstProject.id, renamedTitle, newTimestamp)

        val updatedProject = dao.getProjectById(firstProject.id)
        assertNotNull(updatedProject)
        assertEquals(renamedTitle, updatedProject!!.title)
        assertEquals(newTimestamp, updatedProject.updatedAt)

        // 3. Delete project from Room
        dao.deleteProjectById(firstProject.id)
        val afterDeleteCount = dao.getProjectCount()
        assertEquals(sampleEntities.size - 1, afterDeleteCount)
        val checkDeleted = dao.getProjectById(firstProject.id)
        assertTrue(checkDeleted == null)

        db.close()
    }

    @Test
    fun testProjectTimestampAndDurationFormatting() {
        val now = System.currentTimeMillis()

        val justNow = ProjectMappers.formatProjectTimestamp(now - 15_000L)
        assertEquals("Just now", justNow)

        val fiveMins = ProjectMappers.formatProjectTimestamp(now - 5 * 60_000L)
        assertEquals("5m ago", fiveMins)

        val threeHours = ProjectMappers.formatProjectTimestamp(now - 3 * 3600_000L)
        assertEquals("3h ago", threeHours)

        // Duration formatting
        val dur10s = ProjectMappers.formatDuration(10_000L)
        assertEquals("00:10", dur10s)

        val dur85s = ProjectMappers.formatDuration(85_000L)
        assertEquals("01:25", dur85s)
    }

    @Test
    fun testRepositoryWithRoomDaoIntegration() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = AppDatabase.createInMemory(context)
        val dao = db.projectDao()
        val repo = ProjectRepository(dao)

        // Create a user-authored project (not auto-seeded sample IDs)
        val userProject = ProjectMappers.toEntity(
            com.example.model.Project(
                id = "user_proj_1",
                title = "My Real Edit",
                aspectRatio = com.example.model.AspectRatio.PORTRAIT_9_16
            )
        )
        dao.insertProjects(listOf(userProject))

        val projectsFlow = repo.savedProjectEntities.first()
        assertTrue(projectsFlow.isNotEmpty())

        val targetProj = projectsFlow.first()
        repo.renameProject(targetProj.id, "Renamed in Repo")

        // Allow async IO persistence to commit
        kotlinx.coroutines.delay(300L)

        val renamedInDao = dao.getProjectById(targetProj.id)
        assertEquals("Renamed in Repo", renamedInDao?.title)

        repo.deleteProject(targetProj.id)
        kotlinx.coroutines.delay(300L)

        val deletedFromDao = dao.getProjectById(targetProj.id)
        assertTrue(deletedFromDao == null)

        db.close()
    }

    @Test
    fun testEditorViewModelCreationViaFactory() {
        val factory = androidx.lifecycle.viewmodel.viewModelFactory {
            addInitializer(com.example.ui.EditorViewModel::class) {
                com.example.ui.EditorViewModel(repository = ProjectRepository())
            }
        }
        val vm = androidx.lifecycle.ViewModelProvider.create(
            store = androidx.lifecycle.ViewModelStore(),
            factory = factory
        )[com.example.ui.EditorViewModel::class.java]
        assertNotNull(vm)
    }

    @Test
    fun testBottomDockOperationsAndUndoRedo() {
        val repo = ProjectRepository(seedSampleProjects = true)
        val targetClip = repo.currentProject.value.tracks.first().clips.first()
        val origCount = repo.currentProject.value.tracks.first().clips.size

        // 1. Split into 3 equal parts + undo
        repo.splitClipIntoParts(targetClip.id, 3)
        val afterSplit = repo.currentProject.value.tracks.first().clips
        assertEquals(origCount + 2, afterSplit.size)
        assertTrue(afterSplit.any { it.title.contains("(1/3)") })
        assertTrue(afterSplit.any { it.title.contains("(3/3)") })
        assertEquals("Split into 3 Parts", repo.undo())
        assertEquals(origCount, repo.currentProject.value.tracks.first().clips.size)

        // 2. Link toggle
        assertFalse(repo.currentProject.value.findClip(targetClip.id)!!.isLocked)
        val linked = repo.toggleClipLink(targetClip.id)
        assertEquals(true, linked)
        assertTrue(repo.currentProject.value.findClip(targetClip.id)!!.isLocked)

        // 3. Layout aspect ratio + frame preset
        repo.updateProjectLayout(
            aspectRatio = com.example.model.AspectRatio.LANDSCAPE_16_9,
            clipId = targetClip.id,
            layoutPresetLabel = "Split Left",
            scale = 0.65f,
            offsetX = -140f,
            offsetY = 0f
        )
        assertEquals(com.example.model.AspectRatio.LANDSCAPE_16_9, repo.currentProject.value.aspectRatio)
        assertEquals(0.65f, repo.currentProject.value.findClip(targetClip.id)!!.baseTransform.scaleX, 0.01f)

        // 4. Upscale resolution to 4K
        repo.upscaleProjectResolution(
            targetResolution = com.example.model.ExportResolution.UHD_4K,
            clipId = targetClip.id,
            contrastBoost = 1.12f,
            saturationBoost = 1.08f
        )
        assertEquals(com.example.model.ExportResolution.UHD_4K, repo.currentProject.value.resolution)

        // 5. Cloud depth pass
        repo.applyDepthCloudPass(
            clipId = targetClip.id,
            depthMask = MaskConfig(name = "Cloud Depth Focus", shapeType = MaskShapeType.ELLIPSE, featherPx = 26f),
            depthEffect = com.example.model.VideoEffect(type = com.example.model.EffectType.GLOW, intensity = 0.42f, speed = 0.8f),
            parallaxScale = 1.06f
        )
        val depthClip = repo.currentProject.value.findClip(targetClip.id)!!
        assertTrue(depthClip.masks.any { it.name == "Cloud Depth Focus" })
        assertTrue(depthClip.effects.any { it.type == com.example.model.EffectType.GLOW })
    }

    @Test
    fun testAddLayerAutoTrackRoutingAndNewShapes() {
        val repo = ProjectRepository()
        val singleTrackProj = com.example.model.Project(
            title = "Single Track Project",
            aspectRatio = com.example.model.AspectRatio.PORTRAIT_9_16,
            tracks = listOf(
                com.example.model.Track(
                    id = "main_1",
                    name = "Video 1",
                    type = com.example.model.TrackType.MAIN_VIDEO
                )
            )
        )
        repo.createNewProject(singleTrackProj)

        // Add clips via blank trackId ("") matching AddLayerDialog behavior
        val audioClip = com.example.model.ClipItem(
            trackId = "",
            title = "Device Track.mp3",
            type = com.example.model.ClipType.AUDIO,
            mediaUri = "content://media/external/audio/media/42",
            startTimeMs = 500L,
            durationMs = 4000L,
            waveformSamples = listOf(0.2f, 0.7f, 0.5f)
        )
        val moonShapeClip = com.example.model.ClipItem(
            trackId = "",
            title = "Moon",
            type = com.example.model.ClipType.SHAPE,
            startTimeMs = 1000L,
            durationMs = 3000L,
            shapeConfig = com.example.model.ShapeConfig(type = com.example.model.ShapeType.MOON)
        )
        val adjustmentClip = com.example.model.ClipItem(
            trackId = "",
            title = "Adjustment Layer",
            type = com.example.model.ClipType.ADJUSTMENT,
            startTimeMs = 0L,
            durationMs = 5000L
        )
        val nullClip = com.example.model.ClipItem(
            trackId = "",
            title = "Null Object",
            type = com.example.model.ClipType.NULL_OBJECT,
            startTimeMs = 0L,
            durationMs = 5000L
        )

        repo.addClipToTrack("", audioClip)
        repo.addClipToTrack("", moonShapeClip)
        repo.addClipToTrack("", adjustmentClip)
        repo.addClipToTrack("", nullClip)

        val updated = repo.currentProject.value
        val audioTrack = updated.tracks.find { it.type == com.example.model.TrackType.AUDIO }
        val shapeTrack = updated.tracks.find { it.type == com.example.model.TrackType.TEXT_STICKER }
        val fxTrack = updated.tracks.find { it.type == com.example.model.TrackType.EFFECTS }

        assertNotNull(audioTrack)
        assertTrue(audioTrack!!.clips.any { it.title == "Device Track.mp3" && it.mediaUri == "content://media/external/audio/media/42" })
        assertNotNull(shapeTrack)
        assertTrue(shapeTrack!!.clips.any { it.shapeConfig?.type == com.example.model.ShapeType.MOON })
        assertNotNull(fxTrack)
        assertTrue(fxTrack!!.clips.any { it.type == com.example.model.ClipType.ADJUSTMENT })
        assertTrue(fxTrack.clips.any { it.type == com.example.model.ClipType.NULL_OBJECT })
        assertTrue(com.example.model.ShapeType.entries.size >= 22)
    }

    @Test
    fun testDeviceMediaScannerFallbackAndPersistence() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val mediaItems = com.example.data.DeviceMediaScanner.loadDeviceAndStudioMedia(context)
        val audioItems = com.example.data.DeviceMediaScanner.loadDeviceAndStudioAudio(context)

        // Studio sample video fixtures are completely removed; only real device/imported items appear
        assertTrue(mediaItems.none { it.folderName.equals("Studio", ignoreCase = true) })
        assertTrue(mediaItems.none { it.title.contains("Studio", ignoreCase = true) && !it.isDeviceFile })

        // Verify transparent PNG bitmap decoding preserves ARGB_8888 alpha & detects .png as image
        val opts = com.example.data.DeviceMediaScanner.transparentBitmapOptions(1)
        assertEquals(android.graphics.Bitmap.Config.ARGB_8888, opts.inPreferredConfig)
        assertTrue(opts.inPremultiplied)
        assertFalse(com.example.data.DeviceMediaScanner.isVideoUri(context, "file:///tmp/logo_cutout.png", isVideoHint = true))
        assertTrue(com.example.data.DeviceMediaScanner.isVideoUri(context, "file:///tmp/scene.mp4", isVideoHint = false))

        assertTrue(audioItems.all { it.waveformSamples.isNotEmpty() })
    }

    @Test
    fun testGuestModeViewModelWithoutSignIn() {
        val vm = com.example.ui.EditorViewModel(
            repository = ProjectRepository(),
            firestoreRepository = null,
            currentUserId = null
        )
        assertEquals(com.example.ui.CloudSyncState.LocalOnly, vm.cloudSyncState.value)

        vm.createProject("Offline Local Edit", com.example.model.AspectRatio.PORTRAIT_9_16)
        assertEquals("Offline Local Edit", vm.currentProject.value.title)

        val videoClip = com.example.model.ClipItem(
            trackId = "",
            title = "CameraClip.mp4",
            type = com.example.model.ClipType.VIDEO_SAMPLE,
            mediaUri = "content://media/external/video/media/99",
            startTimeMs = 0L,
            durationMs = 4000L
        )
        vm.addClip(videoClip)
        val mainTrack = vm.currentProject.value.tracks.find { it.type == com.example.model.TrackType.MAIN_VIDEO }
        assertNotNull(mainTrack)
        assertTrue(mainTrack!!.clips.any { it.title == "CameraClip.mp4" })
    }

    @Test
    fun testKeyframeSliderAutoKeyframeAndInterpolation() {
        val repo = ProjectRepository()
        val vm = com.example.ui.EditorViewModel(repository = repo)

        // Create a fresh clip with no keyframes yet
        val clip = com.example.model.ClipItem(
            id = "kf_test_clip",
            trackId = "",
            title = "Hero Clip",
            startTimeMs = 0L,
            durationMs = 4000L
        )
        vm.addClip(clip)
        assertEquals("kf_test_clip", vm.selectedClipId.value)

        // 1. Adjusting unkeyframed clip sets absolute value (not delta!)
        vm.setActiveProperty(AnimatableProperty.OPACITY)
        vm.updatePropertyValue(AnimatableProperty.OPACITY, 0.5f)
        val afterOpacity = vm.currentProject.value.findClip("kf_test_clip")!!
        assertEquals(0.5f, afterOpacity.baseTransform.opacity, 0.01f)

        // 2. Toggle first Scale keyframe at 0ms (scale = 1.0f)
        vm.setActiveProperty(AnimatableProperty.SCALE)
        vm.seek(0L)
        vm.toggleKeyframeOnSelectedClip()
        assertTrue(vm.currentProject.value.findClip("kf_test_clip")!!.hasKeyframeAt(AnimatableProperty.SCALE, 0L))

        // 3. Seek to 2000ms and drag slider to 2.0f -> should auto-insert keyframe at 2000ms with value 2.0f
        vm.seek(2000L)
        vm.updatePropertyValue(AnimatableProperty.SCALE, 2.0f)
        val afterSecondKf = vm.currentProject.value.findClip("kf_test_clip")!!
        val scaleKfs = afterSecondKf.keyframeTracks[AnimatableProperty.SCALE]?.keyframes.orEmpty()
        assertEquals(2, scaleKfs.size)
        assertEquals(1.0f, scaleKfs[0].value, 0.01f)
        assertEquals(2.0f, scaleKfs[1].value, 0.01f)

        // 4. Evaluate midpoint (1000ms) -> should interpolate strictly between 1.0 and 2.0 (~1.5)
        val midTransform = KeyframeEvaluator.evaluateClipTransform(afterSecondKf, 1000L)
        assertTrue(midTransform.scaleX > 1.3f && midTransform.scaleX < 1.7f)

        // 5. Jump to previous / next keyframe
        vm.seek(1000L)
        vm.jumpToAdjacentKeyframe(next = true)
        assertEquals(2000L, vm.playbackEngine.currentTimeMs.value)
        vm.jumpToAdjacentKeyframe(next = false)
        assertEquals(0L, vm.playbackEngine.currentTimeMs.value)

        // 6. Toggling off both keyframes cleans up track
        vm.toggleKeyframeOnSelectedClip()
        vm.seek(2000L)
        vm.toggleKeyframeOnSelectedClip()
        val afterClear = vm.currentProject.value.findClip("kf_test_clip")!!
        assertFalse(afterClear.keyframeTracks.containsKey(AnimatableProperty.SCALE))
    }

    @Test
    fun testCanvasTransformDeltasUpdateKeyframes() {
        val repo = ProjectRepository()
        val vm = com.example.ui.EditorViewModel(repository = repo)

        val clip = com.example.model.ClipItem(
            id = "canvas_kf_clip",
            trackId = "",
            title = "Motion Shape",
            type = com.example.model.ClipType.SHAPE,
            startTimeMs = 0L,
            durationMs = 4000L,
            shapeConfig = com.example.model.ShapeConfig(type = com.example.model.ShapeType.STAR)
        )
        vm.addClip(clip)

        // Add initial Position X keyframe at 0ms
        vm.setActiveProperty(AnimatableProperty.POSITION_X)
        vm.seek(0L)
        vm.toggleKeyframeOnSelectedClip()

        // Move playhead to 1500ms and pan +50px twice -> should accumulate to +100px at 1500ms keyframe
        vm.seek(1500L)
        vm.updateClipTransform("canvas_kf_clip", panX = 50f, panY = 0f, zoom = 1.0f, rot = 0f)
        vm.updateClipTransform("canvas_kf_clip", panX = 50f, panY = 0f, zoom = 1.0f, rot = 0f)

        val updatedClip = vm.currentProject.value.findClip("canvas_kf_clip")!!
        val posXKfs = updatedClip.keyframeTracks[AnimatableProperty.POSITION_X]?.keyframes.orEmpty()
        assertEquals(2, posXKfs.size)
        assertEquals(0f, posXKfs[0].value, 0.1f)
        assertEquals(100f, posXKfs[1].value, 0.1f)

        val midPos = KeyframeEvaluator.evaluateClipTransform(updatedClip, 750L)
        assertEquals(50f, midPos.positionX, 2f)
    }

    @Test
    fun testDeviceMediaScannerDirectoryDiscovery() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val photosDir = java.io.File(context.filesDir, "photos").apply { mkdirs() }
        val videosDir = java.io.File(context.filesDir, "videos").apply { mkdirs() }
        val audiosDir = java.io.File(context.filesDir, "audios").apply { mkdirs() }

        val testPhoto = java.io.File(photosDir, "sunset_snap.jpg").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
        val testVideo = java.io.File(videosDir, "clip_take1.mp4").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
        val testAudio = java.io.File(audiosDir, "voice_beat.mp3").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }

        try {
            val mediaItems = com.example.data.DeviceMediaScanner.loadDeviceAndStudioMedia(context)
            val audioItems = com.example.data.DeviceMediaScanner.loadDeviceAndStudioAudio(context)

            val foundPhoto = mediaItems.find { it.title == "sunset_snap.jpg" }
            val foundVideo = mediaItems.find { it.title == "clip_take1.mp4" }
            val foundAudio = audioItems.find { it.title == "voice_beat" }

            assertNotNull(foundPhoto)
            assertFalse(foundPhoto!!.isVideo)
            assertEquals("photos", foundPhoto.folderName)

            assertNotNull(foundVideo)
            assertTrue(foundVideo!!.isVideo)
            assertEquals("videos", foundVideo.folderName)

            assertNotNull(foundAudio)
            assertEquals("audios", foundAudio!!.folderName)
        } finally {
            testPhoto.delete()
            testVideo.delete()
            testAudio.delete()
        }
    }

    @Test
    fun testMultiSuiteCuratedEffectCatalogAndApplication() {
        val all = com.example.data.EffectCatalog.allPresets
        assertTrue("Expected curated effects >= 60, got ${all.size}", all.size >= 60)
        assertEquals("Curated preset names must be distinct", all.size, all.map { it.name }.distinct().size)
        assertEquals("Curated preset IDs must be distinct", all.size, all.map { it.id }.distinct().size)

        // All 50 EffectKernel entries should be covered in the catalog
        val coveredKernels = all.map { it.kernel }.toSet()
        assertEquals(com.example.model.EffectKernel.entries.toSet(), coveredKernels)

        val rgbMatches = com.example.data.EffectCatalog.filterPresets(
            category = "Filters",
            query = "Chromatic"
        )
        assertTrue(rgbMatches.isNotEmpty())

        val vm = com.example.ui.EditorViewModel(repository = ProjectRepository(seedSampleProjects = true))
        val firstClip = vm.currentProject.value.tracks.first().clips.first()
        vm.selectClip(firstClip.id)
        val initialFxCount = firstClip.effects.size

        vm.addEffectPreset(rgbMatches.first())
        val updatedClip = vm.currentProject.value.findClip(firstClip.id)!!
        assertEquals(initialFxCount + 1, updatedClip.effects.size)
        assertEquals(rgbMatches.first().name, updatedClip.effects.last().effectiveName)
    }

    @Test
    fun testMesh3DPrimitivesObjParsingAndKeyframeEvaluation() {
        // 1. Built-in primitives & extruded 3D text
        val cube = com.example.engine.Mesh3DParser.buildPrimitiveMesh(com.example.model.Primitive3DShape.CUBE)
        assertEquals(8, cube.vertices.size)
        assertEquals(12, cube.faces.size)

        val textMesh = com.example.engine.Mesh3DParser.buildExtrudedTextMesh("NOVA", 0.6f)
        assertTrue(textMesh.vertices.isNotEmpty())
        assertTrue(textMesh.faces.isNotEmpty())

        // 2. Wavefront .obj parser (with quad triangulation & vertex normalization)
        val objSource = """
            # Simple quad prism
            v 0 0 0
            v 2 0 0
            v 2 2 0
            v 0 2 0
            v 0 0 2
            f 1 2 3 4
            f 1 2 5
        """.trimIndent()
        val parsedObj = com.example.engine.Mesh3DParser.parseObj(objSource, "custom_quad.obj")
        assertEquals(5, parsedObj.vertices.size)
        assertEquals(3, parsedObj.faces.size) // quad -> 2 tris + 1 tri

        // 3. 3D Model Clip Keyframe Evaluation (Yaw Y 0 -> 180 deg linearly)
        val repo = ProjectRepository()
        val vm = com.example.ui.EditorViewModel(repository = repo)
        val clip3d = com.example.model.ClipItem(
            id = "mesh_3d_kf",
            trackId = "",
            title = "3D Cube",
            type = com.example.model.ClipType.MODEL_3D,
            startTimeMs = 0L,
            durationMs = 2000L,
            model3dConfig = com.example.model.Model3DConfig(
                source = com.example.model.Model3DSource.PRIMITIVE,
                primitiveShape = com.example.model.Primitive3DShape.CUBE,
                rotationY = 0f
            )
        )
        vm.addClip(clip3d)
        assertEquals(com.example.ui.EditorToolTab.MODEL_3D, vm.activeToolTab.value)

        vm.seek(0L)
        vm.toggleKeyframeForProperty(AnimatableProperty.ROTATION_Y_3D)
        vm.seek(2000L)
        vm.updatePropertyValue(AnimatableProperty.ROTATION_Y_3D, 180f)

        val updated3dClip = vm.currentProject.value.findClip("mesh_3d_kf")!!
        val mid3d = KeyframeEvaluator.evaluateModel3D(updated3dClip, 1000L)!!
        assertEquals(90f, mid3d.rotationY, 3f)
    }

    @Test
    fun testNoAutoSeededRandomProjectsAndPurge() = runBlocking {
        // 1. Default ProjectRepository has zero auto-seeded random projects
        val inMemoryRepo = ProjectRepository()
        assertTrue(inMemoryRepo.projects.value.isEmpty())
        assertTrue(inMemoryRepo.savedProjectEntities.first().isEmpty())

        // 2. Room-backed ProjectRepository purges old SEEDED_SAMPLE_IDS while keeping user projects
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = AppDatabase.createInMemory(context)
        val dao = db.projectDao()
        val userProject = ProjectMappers.toEntity(
            com.example.model.Project(
                id = "custom_user_project",
                title = "My Personal Vlog",
                aspectRatio = com.example.model.AspectRatio.LANDSCAPE_16_9
            )
        )
        dao.insertProjects(ProjectMappers.getInitialEntities() + userProject)

        val repo = ProjectRepository(dao)
        kotlinx.coroutines.delay(300L)

        val remaining = dao.getAllProjects().first()
        assertEquals(1, remaining.size)
        assertEquals("custom_user_project", remaining.first().id)
        assertTrue(repo.projects.value.none { it.id in SampleProjects.SEEDED_SAMPLE_IDS })

        // Deleting the last user project leaves 0 projects
        repo.deleteProject("custom_user_project")
        kotlinx.coroutines.delay(250L)
        assertTrue(repo.projects.value.isEmpty())

        db.close()
    }

    @Test
    fun testVideoExporterDimensionsAndFileNameSanitization() {
        val portrait1080 = com.example.engine.VideoExporter.computeExportDimensions(
            com.example.model.AspectRatio.PORTRAIT_9_16,
            com.example.model.ExportResolution.FHD_1080P
        )
        assertEquals(1080 to 1920, portrait1080)

        val landscape720 = com.example.engine.VideoExporter.computeExportDimensions(
            com.example.model.AspectRatio.LANDSCAPE_16_9,
            com.example.model.ExportResolution.HD_720P
        )
        assertEquals(1280 to 720, landscape720)

        val square4k = com.example.engine.VideoExporter.computeExportDimensions(
            com.example.model.AspectRatio.SQUARE_1_1,
            com.example.model.ExportResolution.UHD_4K
        )
        assertEquals(2160 to 2160, square4k)

        val cinematic = com.example.engine.VideoExporter.computeExportDimensions(
            com.example.model.AspectRatio.CINEMATIC_21_9,
            com.example.model.ExportResolution.FHD_1080P
        )
        assertEquals(0, cinematic.first % 2)
        assertEquals(0, cinematic.second % 2)

        assertEquals("My_Summer_Vlog_2026", com.example.engine.VideoExporter.sanitizeFileName("  My Summer Vlog! (2026) "))
        assertEquals("NovaCut_Export", com.example.engine.VideoExporter.sanitizeFileName("   ///   "))
    }

    @Test
    fun testKeyframeDeletionByIdAndAtPlayhead() {
        val repo = ProjectRepository()
        val vm = com.example.ui.EditorViewModel(repository = repo)
        val clip = com.example.model.ClipItem(
            id = "kf_del_clip",
            trackId = "",
            title = "Logo PNG",
            type = com.example.model.ClipType.VIDEO_SAMPLE,
            startTimeMs = 0L,
            durationMs = 4000L
        )
        vm.addClip(clip)
        vm.setActiveProperty(AnimatableProperty.POSITION_X)

        vm.seek(0L)
        vm.toggleKeyframeOnSelectedClip()
        vm.seek(1000L)
        vm.updatePropertyValue(AnimatableProperty.POSITION_X, 120f)
        vm.seek(2500L)
        vm.updatePropertyValue(AnimatableProperty.POSITION_X, 240f)

        val beforeDel = vm.currentProject.value.findClip("kf_del_clip")!!
        val kfs = beforeDel.keyframeTracks[AnimatableProperty.POSITION_X]?.keyframes.orEmpty()
        assertEquals(3, kfs.size)

        // Delete middle keyframe explicitly by ID (bugfix verification)
        vm.deleteKeyframe(AnimatableProperty.POSITION_X, kfs[1].id)
        val afterMidDel = vm.currentProject.value.findClip("kf_del_clip")!!
        assertEquals(2, afterMidDel.keyframeTracks[AnimatableProperty.POSITION_X]?.keyframes?.size)

        // Delete remaining keyframe at time within 160ms tolerance
        vm.seek(2420L)
        vm.deleteKeyframeAtPlayhead(AnimatableProperty.POSITION_X)
        val afterPlayheadDel = vm.currentProject.value.findClip("kf_del_clip")!!
        assertEquals(1, afterPlayheadDel.keyframeTracks[AnimatableProperty.POSITION_X]?.keyframes?.size)

        // Undo restores keyframe
        vm.undo()
        val afterUndo = vm.currentProject.value.findClip("kf_del_clip")!!
        assertEquals(2, afterUndo.keyframeTracks[AnimatableProperty.POSITION_X]?.keyframes?.size)

        // Clear track removes property keyframe track completely
        vm.clearKeyframesForProperty(AnimatableProperty.POSITION_X)
        assertFalse(vm.currentProject.value.findClip("kf_del_clip")!!.keyframeTracks.containsKey(AnimatableProperty.POSITION_X))
    }

    @Test
    fun testMultiPointBreakpointEasingEvaluation() {
        val easing = EasingType.MultiPoint(
            points = listOf(
                com.example.model.CurveBreakpoint(0.25f, 0.85f),
                com.example.model.CurveBreakpoint(0.75f, 0.15f)
            )
        )
        assertEquals(0.0f, KeyframeEvaluator.evaluateEasing(0f, easing), 0.001f)
        assertEquals(1.0f, KeyframeEvaluator.evaluateEasing(1f, easing), 0.001f)
        assertEquals(0.85f, KeyframeEvaluator.evaluateEasing(0.25f, easing), 0.01f)
        assertEquals(0.15f, KeyframeEvaluator.evaluateEasing(0.75f, easing), 0.01f)
        assertEquals(0.50f, KeyframeEvaluator.evaluateEasing(0.50f, easing), 0.02f)
    }

    @Test
    fun testClipSpeedPitchAndReverseIncludingAudio() {
        val repo = ProjectRepository()
        val vm = com.example.ui.EditorViewModel(repository = repo)
        val audioClip = com.example.model.ClipItem(
            id = "audio_speed_clip",
            trackId = "",
            title = "Beat_120BPM.wav",
            type = com.example.model.ClipType.AUDIO,
            startTimeMs = 1000L,
            durationMs = 4000L,
            speed = 1.0f,
            preserveAudioPitch = true,
            isReversed = false
        )
        vm.addClip(audioClip)
        vm.selectClip("audio_speed_clip")

        vm.updateClipSpeed(
            speed = 2.0f,
            preserveAudioPitch = false,
            isReversed = true,
            adjustDuration = true
        )

        val updated = vm.currentProject.value.findClip("audio_speed_clip")!!
        assertEquals(2.0f, updated.speed, 0.01f)
        assertFalse(updated.preserveAudioPitch)
        assertTrue(updated.isReversed)
        assertEquals(2000L, updated.durationMs)

        // Source time mapping in reverse at 2x speed (local t=0 -> end=4000ms; local t=1000ms -> 2000ms)
        assertEquals(4000L, KeyframeEvaluator.mapTimelineToSourceTimeMs(updated, 1000L))
        assertEquals(2000L, KeyframeEvaluator.mapTimelineToSourceTimeMs(updated, 2000L))
    }

    @Test
    fun testTextTemplatesFontsAnimationsAndEvaluation() {
        val templates = com.example.ui.components.TextStyleRegistry.templates
        assertTrue(templates.size >= 8)
        com.example.model.TextFontChoice.entries.forEach { choice ->
            val fam = com.example.ui.components.TextStyleRegistry.composeFontFamily(choice)
            assertNotNull(fam)
        }

        val typewriterCfg = com.example.model.TextConfig(
            text = "HELLO WORLD",
            fontChoice = com.example.model.TextFontChoice.BEBAS_NEUE,
            animationType = com.example.model.TextAnimationType.TYPEWRITER,
            animationSpeed = 1.0f
        )
        val startFrame = com.example.ui.components.TextStyleRegistry.evaluateAnimatedText(typewriterCfg, 50L, 2000L)
        val endFrame = com.example.ui.components.TextStyleRegistry.evaluateAnimatedText(typewriterCfg, 1900L, 2000L)
        assertTrue(startFrame.visibleText.length < endFrame.visibleText.length)
        assertEquals("HELLO WORLD", endFrame.visibleText)
    }

    @Test
    fun testLibrary3DModelsTextureMixAndProjectJsonRoundtrip() {
        // 1. All library 3D models produce valid triangulated meshes
        com.example.model.Library3DModel.entries.forEach { model ->
            val mesh = com.example.engine.Mesh3DParser.buildLibraryMesh(model, 0.4f)
            assertTrue("${model.displayName} vertices empty", mesh.vertices.isNotEmpty())
            assertTrue("${model.displayName} faces empty", mesh.faces.isNotEmpty())
        }

        // 2. ProjectJsonCodec full lossless roundtrip for all new features
        val customClip = com.example.model.ClipItem(
            id = "clip_full_json",
            trackId = "t_main",
            title = "3D Rocket Textured",
            type = com.example.model.ClipType.MODEL_3D,
            startTimeMs = 500L,
            durationMs = 3000L,
            speed = 1.5f,
            preserveAudioPitch = false,
            isReversed = true,
            model3dConfig = com.example.model.Model3DConfig(
                source = com.example.model.Model3DSource.LIBRARY_MODEL,
                libraryModel = com.example.model.Library3DModel.ROCKET,
                imageUri = "content://media/external/images/media/77",
                textureMix = 0.72f
            ),
            textConfig = com.example.model.TextConfig(
                text = "MOTION TITLE",
                fontChoice = com.example.model.TextFontChoice.CINZEL,
                animationType = com.example.model.TextAnimationType.GLITCH_FLICKER,
                hasBackgroundPill = true
            ),
            keyframeTracks = mapOf(
                AnimatableProperty.SCALE to KeyframeTrack(
                    property = AnimatableProperty.SCALE,
                    keyframes = listOf(
                        Keyframe(
                            timeMs = 0L,
                            value = 1f,
                            easing = EasingType.MultiPoint(
                                listOf(com.example.model.CurveBreakpoint(0.4f, 0.9f))
                            )
                        ),
                        Keyframe(timeMs = 1500L, value = 2f)
                    )
                )
            ),
            cameraTrackPoints = listOf(
                com.example.model.CameraTrackPoint(timeMs = 0L, x = 0f, y = 0f, scale = 1f, confidence = 1f),
                com.example.model.CameraTrackPoint(timeMs = 1000L, x = 24f, y = -12f, scale = 1.05f, confidence = 0.92f)
            )
        )
        val project = com.example.model.Project(
            id = "proj_roundtrip",
            title = "Roundtrip Test",
            tracks = listOf(
                com.example.model.Track(
                    id = "t_main",
                    name = "Main",
                    type = com.example.model.TrackType.MAIN_VIDEO,
                    clips = listOf(customClip)
                )
            )
        )

        val json = com.example.data.local.ProjectJsonCodec.encode(project)
        val decoded = com.example.data.local.ProjectJsonCodec.decode(json)
        assertNotNull(decoded)
        val dc = decoded!!.findClip("clip_full_json")!!
        assertEquals(1.5f, dc.speed, 0.01f)
        assertFalse(dc.preserveAudioPitch)
        assertTrue(dc.isReversed)
        assertEquals(com.example.model.Model3DSource.LIBRARY_MODEL, dc.model3dConfig?.source)
        assertEquals(com.example.model.Library3DModel.ROCKET, dc.model3dConfig?.libraryModel)
        assertEquals("content://media/external/images/media/77", dc.model3dConfig?.imageUri)
        assertEquals(0.72f, dc.model3dConfig?.textureMix ?: 0f, 0.01f)
        assertEquals(com.example.model.TextFontChoice.CINZEL, dc.textConfig?.fontChoice)
        assertEquals(com.example.model.TextAnimationType.GLITCH_FLICKER, dc.textConfig?.animationType)
        assertTrue(dc.textConfig?.hasBackgroundPill == true)
        val easing = dc.keyframeTracks[AnimatableProperty.SCALE]?.keyframes?.first()?.easing
        assertTrue(easing is EasingType.MultiPoint)
        assertEquals(0.4f, (easing as EasingType.MultiPoint).points.first().x, 0.01f)
        assertEquals(2, dc.cameraTrackPoints.size)
        assertEquals(24f, dc.cameraTrackPoints[1].x, 0.01f)
    }

    @Test
    fun testOpticalCameraTrackingAndApplyKeyframes() {
        val w = 96
        val h = 96
        fun makeFrame(featureX: Int, featureY: Int): IntArray {
            val grid = IntArray(w * h) { 20 }
            for (y in (featureY - 4)..(featureY + 4)) {
                for (x in (featureX - 4)..(featureX + 4)) {
                    if (x in 0 until w && y in 0 until h) {
                        grid[y * w + x] = 240
                    }
                }
            }
            return grid
        }
        val frames = listOf(
            0L to makeFrame(48, 48),
            500L to makeFrame(52, 49),
            1000L to makeFrame(56, 50)
        )
        val points = com.example.engine.CameraTracker.computeOpticalTrackPoints(
            lumaFrames = frames,
            gridW = w,
            gridH = h,
            roiNormX = 0.5f,
            roiNormY = 0.5f
        )
        assertEquals(3, points.size)
        assertEquals(0f, points[0].x, 0.01f)
        assertTrue("Expected positive X motion displacement, got ${points[2].x}", points[2].x > 5f)

        val repo = ProjectRepository()
        val srcClip = com.example.model.ClipItem(id = "src_vid", trackId = "", title = "Vid", startTimeMs = 0L, durationMs = 2000L)
        val tgtClip = com.example.model.ClipItem(id = "tgt_txt", trackId = "", title = "Tag", type = com.example.model.ClipType.TEXT, startTimeMs = 0L, durationMs = 2000L)
        repo.addClipToTrack("", srcClip)
        repo.addClipToTrack("", tgtClip)

        repo.applyCameraTracking(
            sourceClipId = "src_vid",
            targetClipId = "tgt_txt",
            points = points,
            applyTranslation = true,
            applyScale = false,
            stabilizeMode = false
        )
        val tracked = repo.currentProject.value.findClip("tgt_txt")!!
        assertEquals(3, tracked.cameraTrackPoints.size)
        val xKfs = tracked.keyframeTracks[AnimatableProperty.POSITION_X]?.keyframes.orEmpty()
        assertEquals(3, xKfs.size)
        assertTrue(xKfs.last().value > 5f)
    }

    @Test
    fun testEffectCatalogCategoriesAndColorCustomization() {
        val expectedBaseCategories = listOf(
            "All",
            "Animated Backgrounds",
            "Filters",
            "Blur",
            "Lighting",
            "Glitch & Retro",
            "Motion & Shake",
            "Distortion",
            "Atmosphere",
            "Color & Stylize",
            "Framing & HUD",
            "Background"
        )
        expectedBaseCategories.forEach { cat ->
            assertTrue("Missing base category $cat", com.example.data.EffectCatalog.categories.contains(cat))
        }
        val bannedBrands = listOf("alight", "gold motion", "ultra motion", "node video", "capcut")
        com.example.data.EffectCatalog.categories.forEach { cat ->
            bannedBrands.forEach { brand ->
                assertFalse("Unexpected brand '$brand' in category $cat", cat.contains(brand, ignoreCase = true))
            }
        }
        com.example.data.EffectCatalog.allPresets.forEach { preset ->
            assertFalse("Unexpected 'cyber' in ${preset.name}", preset.name.contains("cyber", ignoreCase = true))
            assertFalse("Unexpected 'cyber' in ${preset.description}", preset.description.contains("cyber", ignoreCase = true))
            bannedBrands.forEach { brand ->
                assertFalse("Unexpected brand '$brand' in ${preset.name}", preset.name.contains(brand, ignoreCase = true))
                assertFalse("Unexpected brand '$brand' in ${preset.description}", preset.description.contains(brand, ignoreCase = true))
            }
        }

        val vm = com.example.ui.EditorViewModel(repository = ProjectRepository(seedSampleProjects = true))
        val firstClip = vm.currentProject.value.tracks.first().clips.first()
        vm.selectClip(firstClip.id)
        val preset = com.example.data.EffectCatalog.allPresets.first()
        vm.addEffectPreset(preset)
        val addedFx = vm.currentProject.value.findClip(firstClip.id)!!.effects.last()
        vm.updateEffect(
            addedFx.copy(
                intensity = 0.8f,
                speed = 1.2f,
                paramA = 0.5f,
                paramB = 0.5f,
                colorHex = 0xFFFF2A85
            )
        )
        val updatedFx = vm.currentProject.value.findClip(firstClip.id)!!.effects.last()
        assertEquals(0xFFFF2A85, updatedFx.colorHex)
    }

    @Test
    fun testUnlimitedMultiLineExtruded3DText() {
        val longText = "MOTION STUDIO 3D\nPRO CREATOR EDITION 2026"
        assertTrue(longText.length > 20)
        val mesh = com.example.engine.Mesh3DParser.buildExtrudedTextMesh(longText, 0.45f)
        assertTrue(mesh.vertices.isNotEmpty())
        assertTrue(mesh.faces.isNotEmpty())

        val cfg = com.example.model.Model3DConfig(
            source = com.example.model.Model3DSource.EXTRUDED_TEXT,
            extrudedText = longText
        )
        assertEquals(longText, cfg.extrudedText)
    }

    @Test
    fun testMaskingCircleCornerBorderAndAspectCustomization() {
        val circleMask = MaskConfig(
            id = "circle_mask_1",
            shapeType = MaskShapeType.CIRCLE,
            positionX = 12f,
            positionY = -18f,
            aspectWidth = 1.4f,
            aspectHeight = 0.8f,
            cornerRadiusPx = 28f,
            opacity = 0.75f,
            borderWidthPx = 6f,
            borderColorHex = 0xFFFF4D6D
        )
        val evaluated = MaskCompositor.evaluateMask(
            mask = circleMask,
            currentTimeMs = 500L,
            clipStartTimeMs = 0L,
            clipWidth = 400f,
            clipHeight = 400f
        )
        assertEquals(12f, evaluated.positionX, 0.01f)
        assertEquals(-18f, evaluated.positionY, 0.01f)
        assertEquals(0.75f, evaluated.opacity, 0.01f)
        assertEquals(6f, evaluated.borderWidthPx, 0.01f)
        assertEquals(0xFFFF4D6D, evaluated.borderColorHex)
        assertFalse(evaluated.path.isEmpty)
    }

    @Test
    fun testUnifiedMoveKeyframePairingAndDeletion() {
        val repo = ProjectRepository()
        val clip = com.example.model.ClipItem(
            id = "move_clip",
            trackId = "",
            title = "Layer",
            startTimeMs = 0L,
            durationMs = 4000L
        )
        repo.addClipToTrack("", clip)

        // Toggling Move adds keyframes to both POSITION_X and POSITION_Y
        val added = repo.toggleMoveKeyframe("move_clip", 0L, currentX = 10f, currentY = -20f)
        assertTrue(added)
        repo.setMoveValues("move_clip", 1500L, posX = 110f, posY = 80f)

        val midEval = KeyframeEvaluator.evaluateClipTransform(repo.currentProject.value.findClip("move_clip")!!, 750L)
        assertEquals(60f, midEval.positionX, 2f)
        assertEquals(30f, midEval.positionY, 2f)

        // Delete Move keyframe at 1500ms removes both X and Y keyframes at that timestamp
        repo.deleteMoveKeyframeAtTime("move_clip", 1500L)
        val afterDelete = repo.currentProject.value.findClip("move_clip")!!
        assertEquals(1, afterDelete.keyframeTracks[AnimatableProperty.POSITION_X]?.keyframes?.size)
        assertEquals(1, afterDelete.keyframeTracks[AnimatableProperty.POSITION_Y]?.keyframes?.size)

        repo.clearMoveKeyframes("move_clip")
        val afterClear = repo.currentProject.value.findClip("move_clip")!!
        assertFalse(afterClear.keyframeTracks.containsKey(AnimatableProperty.POSITION_X))
        assertFalse(afterClear.keyframeTracks.containsKey(AnimatableProperty.POSITION_Y))
    }

    @Test
    fun testAutoBackgroundRemoverPreservesForegroundAndStripsBorder() {
        val bmp = android.graphics.Bitmap.createBitmap(16, 16, android.graphics.Bitmap.Config.ARGB_8888)
        // White uniform background with opaque red center square
        for (y in 0 until 16) {
            for (x in 0 until 16) {
                val isCenter = x in 5..10 && y in 5..10
                bmp.setPixel(x, y, if (isCenter) android.graphics.Color.RED else android.graphics.Color.WHITE)
            }
        }
        val cutout = com.example.engine.AutoBackgroundRemover.stripBorderBackground(bmp)
        assertEquals(0, android.graphics.Color.alpha(cutout.getPixel(0, 0)))
        assertEquals(255, android.graphics.Color.alpha(cutout.getPixel(8, 8)))
        bmp.recycle()
        if (cutout !== bmp) cutout.recycle()
    }

    @Test
    fun testStillImageOverlayRoutingAndQuickTextLayer() {
        val repo = ProjectRepository()
        val vm = com.example.ui.EditorViewModel(repository = repo)

        // Main video first
        vm.addClip(
            com.example.model.ClipItem(
                id = "main_v1",
                trackId = "",
                title = "Scene.mp4",
                type = com.example.model.ClipType.VIDEO_SAMPLE,
                mediaUri = "content://media/video/1",
                startTimeMs = 0L,
                durationMs = 5000L
            )
        )
        // Transparent PNG overlapping main video should auto-route to OVERLAY track
        vm.addClip(
            com.example.model.ClipItem(
                id = "png_overlay",
                trackId = "",
                title = "badge.png",
                type = com.example.model.ClipType.VIDEO_SAMPLE,
                mediaUri = "file:///tmp/badge.png",
                startTimeMs = 500L,
                durationMs = 4000L
            )
        )
        val overlayTrack = vm.currentProject.value.tracks.find { it.type == com.example.model.TrackType.OVERLAY }
        assertNotNull(overlayTrack)
        assertTrue(overlayTrack!!.clips.any { it.id == "png_overlay" })

        // One-tap addQuickTextLayer creates a selectable TEXT clip without switching away from TIMELINE
        vm.addQuickTextLayer()
        val textTrack = vm.currentProject.value.tracks.find { it.type == com.example.model.TrackType.TEXT_STICKER }
        assertNotNull(textTrack)
        assertTrue(textTrack!!.clips.any { it.type == com.example.model.ClipType.TEXT })
        assertEquals(com.example.ui.EditorToolTab.TIMELINE, vm.activeToolTab.value)
    }

    @Test
    fun testMergeFromCloudPreservesLocalProjectsAndDeletedIds() = runBlocking {
        val repo = ProjectRepository()
        val localOnly = com.example.model.Project(id = "local_only", title = "Local Edit", updatedAt = 200L)
        val deletedLocal = com.example.model.Project(id = "deleted_id", title = "Old Edit", updatedAt = 100L)
        repo.createNewProject(localOnly)
        repo.createNewProject(deletedLocal)
        repo.deleteProject("deleted_id")

        val cloudProj = com.example.model.Project(id = "cloud_proj", title = "Cloud Edit", updatedAt = 300L)
        val staleDeletedFromCloud = com.example.model.Project(id = "deleted_id", title = "Old Edit", updatedAt = 150L)

        repo.mergeFromCloud(
            listOf(
                ProjectMappers.toEntity(cloudProj),
                ProjectMappers.toEntity(staleDeletedFromCloud)
            )
        )
        val ids = repo.projects.value.map { it.id }.toSet()
        assertTrue("Expected local_only preserved", "local_only" in ids)
        assertTrue("Expected cloud_proj merged", "cloud_proj" in ids)
        assertFalse("Expected deleted_id suppressed", "deleted_id" in ids)
    }

    @Test
    fun testMediaPermissionHelperAndManifestDeclarations() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val pkgInfo = app.packageManager.getPackageInfo(
            app.packageName,
            android.content.pm.PackageManager.GET_PERMISSIONS
        )
        val requested = pkgInfo.requestedPermissions?.toSet().orEmpty()
        assertTrue("Expected CAMERA permission in manifest", android.Manifest.permission.CAMERA in requested)
        assertTrue("Expected RECORD_AUDIO permission in manifest", android.Manifest.permission.RECORD_AUDIO in requested)

        val shadowApp = org.robolectric.Shadows.shadowOf(app)
        val helper = com.example.util.MediaPermissionHelper(app)

        // Initially neither permission granted
        shadowApp.denyPermissions(android.Manifest.permission.CAMERA, android.Manifest.permission.RECORD_AUDIO)
        assertFalse(helper.hasCameraPermission())
        assertFalse(helper.hasMicrophonePermission())
        assertEquals(2, helper.getMissingPermissions(com.example.util.MediaRecordingFeature.CAMERA_AND_MICROPHONE).size)
        assertTrue(helper.isPermanentlyDenied(activity = null, feature = com.example.util.MediaRecordingFeature.CAMERA_ONLY, hasRequestedBefore = true))
        assertFalse(helper.isPermanentlyDenied(activity = null, feature = com.example.util.MediaRecordingFeature.CAMERA_ONLY, hasRequestedBefore = false))

        // Grant microphone only
        shadowApp.grantPermissions(android.Manifest.permission.RECORD_AUDIO)
        assertTrue(helper.hasRequiredPermissions(com.example.util.MediaRecordingFeature.MICROPHONE_ONLY))
        assertFalse(helper.hasRequiredPermissions(com.example.util.MediaRecordingFeature.CAMERA_AND_MICROPHONE))
        assertEquals(listOf(android.Manifest.permission.CAMERA), helper.getMissingPermissions(com.example.util.MediaRecordingFeature.CAMERA_AND_MICROPHONE).toList())

        // Grant camera as well
        shadowApp.grantPermissions(android.Manifest.permission.CAMERA)
        val fullSnapshot = helper.evaluateFeature(com.example.util.MediaRecordingFeature.CAMERA_AND_MICROPHONE)
        assertTrue(fullSnapshot.hasCameraPermission)
        assertTrue(fullSnapshot.hasMicrophonePermission)
        assertTrue(fullSnapshot.isFullyGranted)
        assertTrue(fullSnapshot.missingPermissions.isEmpty())

        // Verify App Settings fallback intent
        val settingsIntent = helper.createAppSettingsIntent()
        assertEquals(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, settingsIntent.action)
        assertEquals("package:${app.packageName}", settingsIntent.dataString)
    }

    @Test
    fun testVoiceOverEngineLifecycleAndTimelineAudioSync() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val shadowApp = org.robolectric.Shadows.shadowOf(app)
        val recorder = com.example.engine.VoiceOverRecorderEngine(this)

        // Denied permission blocks recording with descriptive error
        shadowApp.denyPermissions(android.Manifest.permission.RECORD_AUDIO)
        assertFalse(recorder.startRecording(app))
        assertFalse(recorder.isRecording.value)
        assertNotNull(recorder.recorderError.value)

        // Granted permission starts recording; pause/resume/stop/clear work cleanly
        shadowApp.grantPermissions(android.Manifest.permission.RECORD_AUDIO)
        assertTrue(recorder.startRecording(app))
        assertTrue(recorder.isRecording.value)

        recorder.pauseRecording()
        assertTrue(recorder.isPaused.value)
        recorder.resumeRecording()
        assertFalse(recorder.isPaused.value)

        val stopped = recorder.stopRecording()
        assertNotNull(stopped)
        assertFalse(recorder.isRecording.value)
        assertTrue(stopped!!.durationMs >= 800L)

        recorder.clearLastRecording()
        assertTrue(recorder.lastRecordedVoiceOver.value == null)

        // TimelineAudioPlayer handles paused state and nonexistent/active clips safely
        val audioPlayer = com.example.engine.TimelineAudioPlayer(app)
        val repo = ProjectRepository(seedSampleProjects = true)
        repo.importVoiceOverToProject(
            com.example.engine.RecordedVoiceOver(
                title = "Voiceover Missing File",
                durationMs = 2000L,
                waveformPoints = listOf(0.2f, 0.5f),
                fileUri = "file:///tmp/does_not_exist_vo.wav"
            ),
            playheadTimeMs = 0L
        )
        audioPlayer.sync(repo.currentProject.value, isPlaying = true, currentTimeMs = 500L)
        audioPlayer.sync(repo.currentProject.value, isPlaying = false, currentTimeMs = 500L)
        audioPlayer.releaseAll()
    }

    @Test
    fun testFirebaseResourcesAndInitializationConfigured() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val dbIdRes = app.resources.getIdentifier("firestore_database_id", "string", app.packageName)
        assertTrue("Expected firestore_database_id resource", dbIdRes != 0)
        assertTrue(app.getString(dbIdRes).isNotBlank())

        val googleAppIdRes = app.resources.getIdentifier("google_app_id", "string", app.packageName)
        val clientIdRes = app.resources.getIdentifier("default_web_client_id", "string", app.packageName)
        assertTrue("Expected google_app_id generated from google-services.json", googleAppIdRes != 0)
        assertTrue("Expected default_web_client_id generated from google-services.json", clientIdRes != 0)
        assertTrue(com.example.ui.auth.ensureFirebaseInitialized(app))
    }

    @Test
    fun testAppCheckConfigurationAndStaleDebugTokenCleanup() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        assertTrue(com.example.ui.auth.ensureFirebaseInitialized(app))
        val recaptchaRes = app.resources.getIdentifier("recaptcha_site_key", "string", app.packageName)
        assertTrue("Expected recaptcha_site_key resource from Firebase provisioning", recaptchaRes != 0)
        assertTrue(app.getString(recaptchaRes).isNotBlank())

        val persistenceKey = com.google.firebase.FirebaseApp.getInstance().persistenceKey
        val debugPrefs = app.getSharedPreferences("com.google.firebase.appcheck.debug.store.$persistenceKey", Context.MODE_PRIVATE)
        val metaPrefs = app.getSharedPreferences("motioncut_appcheck_meta", Context.MODE_PRIVATE)

        // 1. Stale unverified debug secret (e.g. from older physical-device install) is cleared when launching without intent token
        debugPrefs.edit().putString("com.google.firebase.appcheck.debug.DEBUG_SECRET", "stale-random-uuid").commit()
        metaPrefs.edit().clear().commit()
        com.example.util.configureAppCheck(app, android.content.Intent())
        assertEquals(null, debugPrefs.getString("com.google.firebase.appcheck.debug.DEBUG_SECRET", null))

        // 2. Verified emulator intent token persists synchronously and survives subsequent launches without intent extra
        val intentWithToken = android.content.Intent().putExtra("FIREBASE_APPCHECK_DEBUG_TOKEN", "verified-harness-token-123")
        com.example.util.configureAppCheck(app, intentWithToken)
        assertEquals("verified-harness-token-123", debugPrefs.getString("com.google.firebase.appcheck.debug.DEBUG_SECRET", null))
        assertTrue(metaPrefs.getBoolean("has_verified_intent_debug_token", false))

        com.example.util.configureAppCheck(app, android.content.Intent())
        assertEquals("verified-harness-token-123", debugPrefs.getString("com.google.firebase.appcheck.debug.DEBUG_SECRET", null))
    }

    @Test
    fun testEditorDockOptionsForDefaultAndClipSelectedStates() {
        val defaultOptions = com.example.ui.components.EditorDockOption.forSelectionState(hasSelectedClip = false)
        assertEquals(
            listOf(
                com.example.ui.components.EditorDockOption.ADD,
                com.example.ui.components.EditorDockOption.LAYOUT,
                com.example.ui.components.EditorDockOption.REMOVE_BG,
                com.example.ui.components.EditorDockOption.SPLIT_PARTS,
                com.example.ui.components.EditorDockOption.UPSCALE,
                com.example.ui.components.EditorDockOption.COLORIZE,
                com.example.ui.components.EditorDockOption.DEPTH_CLOUD,
                com.example.ui.components.EditorDockOption.EDIT,
                com.example.ui.components.EditorDockOption.EFFECTS,
                com.example.ui.components.EditorDockOption.CAPTIONS,
                com.example.ui.components.EditorDockOption.FILTERS
            ),
            defaultOptions
        )

        val clipSelectedOptions = com.example.ui.components.EditorDockOption.forSelectionState(hasSelectedClip = true)
        assertEquals(
            listOf(
                com.example.ui.components.EditorDockOption.ADD,
                com.example.ui.components.EditorDockOption.CLIP_SPLIT,
                com.example.ui.components.EditorDockOption.CLIP_TRANSFORM,
                com.example.ui.components.EditorDockOption.CLIP_LAYER_UP,
                com.example.ui.components.EditorDockOption.CLIP_VOLUME,
                com.example.ui.components.EditorDockOption.CLIP_ANIMATIONS,
                com.example.ui.components.EditorDockOption.CLIP_EFFECTS,
                com.example.ui.components.EditorDockOption.CLIP_DELETE,
                com.example.ui.components.EditorDockOption.CLIP_SPEED,
                com.example.ui.components.EditorDockOption.CLIP_BEATS,
                com.example.ui.components.EditorDockOption.CLIP_CROP,
                com.example.ui.components.EditorDockOption.CLIP_DUPLICATE,
                com.example.ui.components.EditorDockOption.CLIP_REPLACE,
                com.example.ui.components.EditorDockOption.CLIP_FREEZE,
                com.example.ui.components.EditorDockOption.CLIP_REVERSE,
                com.example.ui.components.EditorDockOption.LINK,
                com.example.ui.components.EditorDockOption.CLIP_UNLINK
            ),
            clipSelectedOptions
        )

        val tabLabels = com.example.ui.EditorToolTab.entries.map { it.label }
        assertTrue(tabLabels.contains("Transform"))
        assertFalse(tabLabels.contains("FX Stack"))
        assertFalse(tabLabels.contains("Masking"))
        assertFalse(tabLabels.contains("Text Studio"))
        assertFalse(tabLabels.contains("Null, Cam & Light"))
    }

    @Test
    fun testDefaultAndClipSelectedDockViewModelAndRepositoryActions() {
        val repo = ProjectRepository()
        val vm = com.example.ui.EditorViewModel(repository = repo)

        val mainClip = com.example.model.ClipItem(
            id = "dock_vid_1",
            trackId = "",
            title = "HeroShot.mp4",
            type = com.example.model.ClipType.VIDEO_SAMPLE,
            mediaUri = "content://media/video/501",
            startTimeMs = 0L,
            durationMs = 4000L,
            volume = 1.0f
        )
        vm.addClip(mainClip)
        vm.selectClip("dock_vid_1")

        // 1. AddLayerDialog tab targeting & reset
        vm.openAddLayerOnTab(com.example.ui.components.AddLayerTab.SHAPE)
        assertTrue(vm.showAddLayerDialog.value)
        assertEquals(com.example.ui.components.AddLayerTab.SHAPE, vm.initialAddLayerTab.value)
        vm.setShowAddLayer(false)
        assertFalse(vm.showAddLayerDialog.value)
        assertEquals(com.example.ui.components.AddLayerTab.MEDIA, vm.initialAddLayerTab.value)

        // 2. EffectLibrary category targeting & reset
        vm.openEffectLibraryCategory("Filters")
        assertTrue(vm.showEffectLibrarySheet.value)
        assertEquals("Filters", vm.initialEffectCategory.value)
        vm.setShowEffectLibrary(false)
        assertEquals("All", vm.initialEffectCategory.value)

        // 3. Volume update
        vm.updateSelectedClipVolume(1.5f)
        assertEquals(1.5f, vm.currentProject.value.findClip("dock_vid_1")!!.volume, 0.01f)

        // 4. Animations preset + reset
        vm.applySelectedClipAnimation("pop_zoom", "Pop Zoom")
        assertTrue(vm.currentProject.value.findClip("dock_vid_1")!!.keyframeTracks.containsKey(AnimatableProperty.SCALE))
        vm.applySelectedClipAnimation("none", "None")
        assertFalse(vm.currentProject.value.findClip("dock_vid_1")!!.keyframeTracks.containsKey(AnimatableProperty.SCALE))

        // 5. Beat markers (playhead pulse, BPM grid, clear)
        vm.seek(1000L)
        vm.addBeatAtPlayheadForSelectedClip()
        assertTrue(vm.currentProject.value.findClip("dock_vid_1")!!.keyframeTracks[AnimatableProperty.SCALE]!!.keyframes.isNotEmpty())
        vm.autoGenerateBeatsForSelectedClip(120)
        val beatKfs = vm.currentProject.value.findClip("dock_vid_1")!!.keyframeTracks[AnimatableProperty.SCALE]!!.keyframes
        assertTrue(beatKfs.size >= 6)
        vm.clearBeatsForSelectedClip()
        assertFalse(vm.currentProject.value.findClip("dock_vid_1")!!.keyframeTracks.containsKey(AnimatableProperty.SCALE))

        // 6. Replace clip picker & confirm replacement preserves clip ID & timing
        vm.openReplaceClipPicker()
        assertEquals("dock_vid_1", vm.replacingClipId.value)
        assertEquals(com.example.ui.components.AddLayerTab.MEDIA, vm.initialAddLayerTab.value)
        vm.onAddLayerClipConfirmed(
            com.example.model.ClipItem(
                trackId = "",
                title = "ReplacementTake.mp4",
                type = com.example.model.ClipType.VIDEO_SAMPLE,
                mediaUri = "content://media/video/999",
                startTimeMs = 0L,
                durationMs = 2500L
            )
        )
        val replaced = vm.currentProject.value.findClip("dock_vid_1")!!
        assertEquals("ReplacementTake.mp4", replaced.title)
        assertEquals("content://media/video/999", replaced.mediaUri)
        assertEquals(4000L, replaced.durationMs)
        assertTrue(vm.replacingClipId.value == null)

        // 7. Overlay toggle moves clip to OVERLAY track and back to MAIN_VIDEO
        vm.toggleSelectedClipOverlay()
        val overlayTrack = vm.currentProject.value.tracks.find { it.type == com.example.model.TrackType.OVERLAY }
        assertNotNull(overlayTrack)
        assertTrue(overlayTrack!!.clips.any { it.id == "dock_vid_1" })
        vm.toggleSelectedClipOverlay()
        val mainTrack = vm.currentProject.value.tracks.find { it.type == com.example.model.TrackType.MAIN_VIDEO }
        assertTrue(mainTrack!!.clips.any { it.id == "dock_vid_1" })

        // 8. Reverse toggle
        assertFalse(vm.currentProject.value.findClip("dock_vid_1")!!.isReversed)
        vm.toggleSelectedClipReverse()
        assertTrue(vm.currentProject.value.findClip("dock_vid_1")!!.isReversed)

        // 9. Unlink detaches audio from video clip with audible volume and mutes source video clip
        vm.unlinkSelectedClip()
        val afterUnlinkVid = vm.currentProject.value.findClip("dock_vid_1")!!
        assertEquals(0f, afterUnlinkVid.volume, 0.001f)
        val audioTrack = vm.currentProject.value.tracks.find { it.type == com.example.model.TrackType.AUDIO }
        assertNotNull(audioTrack)
        assertTrue(audioTrack!!.clips.any { it.title == "ReplacementTake.mp4 (Audio)" && it.volume > 0f })

        // 10. Freeze frame at midpoint creates Freeze + Resumed clips & supports Undo
        vm.seek(1500L)
        vm.freezeSelectedClipAtPlayhead()
        val afterFreezeMain = vm.currentProject.value.tracks.find { it.type == com.example.model.TrackType.MAIN_VIDEO }!!
        assertTrue(afterFreezeMain.clips.any { it.title.contains("(Freeze)") && it.durationMs == 2000L })
        assertTrue(afterFreezeMain.clips.any { it.title.contains("(Resumed)") })
        vm.undo()
        assertFalse(vm.currentProject.value.tracks.find { it.type == com.example.model.TrackType.MAIN_VIDEO }!!.clips.any { it.title.contains("(Freeze)") })
    }

    @Test
    fun testAnimatedBackgroundsCategoryStickersAndTemplates() {
        val animBgPresets = com.example.data.EffectCatalog.filterPresets(category = "Animated Backgrounds")
        assertTrue(animBgPresets.size >= 6)
        val expectedKernels = setOf(
            com.example.model.EffectKernel.PLASMA_WAVE,
            com.example.model.EffectKernel.AURORA_RIBBONS,
            com.example.model.EffectKernel.TUNNEL_RINGS,
            com.example.model.EffectKernel.STARFIELD_WARP,
            com.example.model.EffectKernel.LIQUID_MESH,
            com.example.model.EffectKernel.RADIAL_CHECKER
        )
        assertTrue(animBgPresets.map { it.kernel }.toSet().containsAll(expectedKernels))

        // Sticker enum & JSON roundtrip + track routing
        assertTrue(com.example.model.StickerType.entries.size >= 20)
        assertTrue(com.example.ui.components.AddLayerTab.entries.contains(com.example.ui.components.AddLayerTab.STICKERS))

        val repo = ProjectRepository()
        val stickerClip = com.example.model.ClipItem(
            id = "stk_1",
            trackId = "",
            title = "NEW DROP",
            type = com.example.model.ClipType.STICKER,
            startTimeMs = 0L,
            durationMs = 3000L,
            stickerConfig = com.example.model.StickerConfig(
                type = com.example.model.StickerType.STAR_AWARD,
                primaryColorHex = 0xFFFFB020,
                accentColorHex = 0xFF111827,
                badgeText = "FRESH"
            )
        )
        repo.addClipToTrack("", stickerClip)
        val stickerTrack = repo.currentProject.value.tracks.find { it.type == com.example.model.TrackType.TEXT_STICKER }
        assertNotNull(stickerTrack)
        assertEquals("FRESH", stickerTrack!!.clips.first().stickerConfig?.badgeText)

        // Expanded marketplace templates + template project factory
        assertTrue(SampleMarketplaceData.getInitialMarketplaceItems().count { it.category == com.example.model.MarketplaceCategory.TEMPLATES } >= 5)
        val vm = com.example.ui.EditorViewModel(repository = ProjectRepository())
        vm.createProjectFromTemplate(
            templateKey = "camera_rig",
            title = "Cam Rig Test",
            ratio = com.example.model.AspectRatio.LANDSCAPE_16_9,
            frameRate = com.example.model.FrameRate.FPS_24,
            resolution = com.example.model.ExportResolution.UHD_4K
        )
        val proj = vm.currentProject.value
        val allClips = proj.tracks.flatMap { it.clips }
        assertTrue(allClips.any { it.type == com.example.model.ClipType.NULL_OBJECT })
        assertTrue(allClips.any { it.type == com.example.model.ClipType.CAMERA })
        assertTrue(allClips.any { it.parentClipId != null })
    }

    @Test
    fun testNullParentLinkingCameraOptionsAndJsonCodecRoundtrip() {
        val repo = ProjectRepository()
        val vm = com.example.ui.EditorViewModel(repository = repo)

        val nullClip = com.example.model.ClipItem(
            id = "null_rig",
            trackId = "",
            title = "Master Null",
            type = com.example.model.ClipType.NULL_OBJECT,
            startTimeMs = 0L,
            durationMs = 5000L,
            baseTransform = com.example.model.TransformState(positionX = 40f, positionY = -20f, scaleX = 1.5f, scaleY = 1.5f, rotation = 15f),
            nullConfig = com.example.model.NullConfig(
                markerStyle = com.example.model.NullMarkerStyle.DIAMOND,
                influence = 1.0f,
                anchorOffsetX = 10f
            )
        )
        val childClip = com.example.model.ClipItem(
            id = "child_layer",
            trackId = "",
            title = "Child Badge",
            type = com.example.model.ClipType.SHAPE,
            startTimeMs = 0L,
            durationMs = 5000L,
            baseTransform = com.example.model.TransformState(positionX = 20f, positionY = 5f, scaleX = 1.0f, scaleY = 1.0f, rotation = 5f)
        )
        val cameraClip = com.example.model.ClipItem(
            id = "cam_rig",
            trackId = "",
            title = "Main Cam",
            type = com.example.model.ClipType.CAMERA,
            startTimeMs = 0L,
            durationMs = 5000L,
            cameraConfig = com.example.model.CameraConfig(
                zoom = 1.4f,
                panX = 25f,
                motionPreset = com.example.model.CameraMotionPreset.PUSH_IN,
                vignette = 0.35f
            )
        )

        vm.addClip(nullClip)
        vm.addClip(childClip)
        vm.addClip(cameraClip)
        assertEquals(com.example.ui.EditorToolTab.TIMELINE, vm.activeToolTab.value)

        // Link child -> null, verify cycle rejection
        vm.linkClipToParent("child_layer", "null_rig")
        assertEquals("null_rig", vm.currentProject.value.findClip("child_layer")?.parentClipId)
        assertFalse(repo.linkClipToParent("null_rig", "child_layer"))
        assertFalse(repo.linkClipToParent("child_layer", "child_layer"))

        // Evaluate world transform inherits Null position, scale, rotation, anchor pivot
        val world = KeyframeEvaluator.evaluateClipWorldTransform(
            clip = vm.currentProject.value.findClip("child_layer")!!,
            project = vm.currentProject.value,
            currentTimeMs = 1000L
        )
        // rel = ((20 - 10) * 1.5, (5 - 0) * 1.5) = (15, 7.5), rotated +15 deg around pivot(10, 0) + (40, -20)
        val rad15 = Math.toRadians(15.0)
        val expectedX = 10f + (15f * kotlin.math.cos(rad15).toFloat() - 7.5f * kotlin.math.sin(rad15).toFloat()) + 40f
        val expectedY = 0f + (15f * kotlin.math.sin(rad15).toFloat() + 7.5f * kotlin.math.cos(rad15).toFloat()) - 20f
        assertEquals(expectedX, world.positionX, 0.5f)
        assertEquals(expectedY, world.positionY, 0.5f)
        assertEquals(1.5f, world.scaleX, 0.05f)
        assertEquals(20f, world.rotation, 0.5f)

        // Active camera evaluation applies zoom + motion preset
        val camEval = KeyframeEvaluator.evaluateActiveCameraTransform(vm.currentProject.value, 2500L)
        assertTrue(camEval.zoom > 1.4f)
        assertEquals(25f, camEval.panX, 0.5f)
        assertEquals(0.35f, camEval.vignette, 0.01f)

        // JSON persistence roundtrip
        val encoded = com.example.data.local.ProjectJsonCodec.encode(vm.currentProject.value)
        val decoded = com.example.data.local.ProjectJsonCodec.decode(encoded)!!
        assertEquals("null_rig", decoded.findClip("child_layer")?.parentClipId)
        assertEquals(com.example.model.NullMarkerStyle.DIAMOND, decoded.findClip("null_rig")?.nullConfig?.markerStyle)
        assertEquals(com.example.model.CameraMotionPreset.PUSH_IN, decoded.findClip("cam_rig")?.cameraConfig?.motionPreset)
    }

    @Test
    fun testClipScopedEffectsAndColorGradingIsolation() {
        val repo = ProjectRepository()
        val vm = com.example.ui.EditorViewModel(repository = repo)

        val clipA = com.example.model.ClipItem(id = "clip_a", trackId = "", title = "Clip A", startTimeMs = 0L, durationMs = 3000L)
        val clipB = com.example.model.ClipItem(id = "clip_b", trackId = "", title = "Clip B", startTimeMs = 3000L, durationMs = 3000L)
        vm.addClip(clipA)
        vm.addClip(clipB)

        vm.selectClip("clip_a")
        val fxPreset = com.example.data.EffectCatalog.allPresets.first()
        vm.addEffectPreset(fxPreset)
        vm.updateColorGrading(ColorGradingSettings(contrast = 1.6f, saturation = 0.2f))

        val loadedA = vm.currentProject.value.findClip("clip_a")!!
        val loadedB = vm.currentProject.value.findClip("clip_b")!!
        assertEquals(1, loadedA.effects.size)
        assertEquals(0, loadedB.effects.size)
        assertEquals(1.6f, loadedA.colorGrading.contrast, 0.01f)
        assertEquals(1.0f, loadedB.colorGrading.contrast, 0.01f)
        assertEquals(1.0f, vm.currentProject.value.masterColorGrading.contrast, 0.01f)
    }

    @Test
    fun testAppThemesDefaultMonochromeAndPersistence() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        app.getSharedPreferences("motioncut_theme_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        // Default theme preset is MONOCHROME (Black & White)
        assertEquals(com.example.ui.theme.AppThemePreset.MONOCHROME, com.example.ui.theme.ThemeManager.currentTheme.value)
        val bwPalette = com.example.ui.theme.paletteForPreset(com.example.ui.theme.AppThemePreset.MONOCHROME)
        assertEquals(androidx.compose.ui.graphics.Color(0xFF000000), bwPalette.darkBg)
        assertEquals(androidx.compose.ui.graphics.Color(0xFFFFFFFF), bwPalette.accentPrimary)

        com.example.ui.theme.ThemeManager.setTheme(com.example.ui.theme.AppThemePreset.MINIMAL_LIGHT, app)
        assertEquals(com.example.ui.theme.AppThemePreset.MINIMAL_LIGHT, com.example.ui.theme.ThemeManager.currentTheme.value)
        assertTrue(com.example.ui.theme.paletteForPreset(com.example.ui.theme.AppThemePreset.MINIMAL_LIGHT).isLight)

        // Restore default Monochrome for subsequent tests
        com.example.ui.theme.ThemeManager.setTheme(com.example.ui.theme.AppThemePreset.MONOCHROME, app)
    }

    @Test
    fun testLightElementCustomizationPivotKeyframesAndVelocityCurves() {
        val repo = ProjectRepository()
        val vm = com.example.ui.EditorViewModel(repository = repo)

        vm.createQuickLightClip()
        assertEquals(com.example.ui.EditorToolTab.TIMELINE, vm.activeToolTab.value)
        val lightClip = vm.currentProject.value.tracks.flatMap { it.clips }
            .firstOrNull { it.type == com.example.model.ClipType.LIGHT }
        assertNotNull(lightClip)

        val customLight = com.example.model.LightConfig(
            type = com.example.model.LightType.SPOTLIGHT,
            colorHex = 0xFF38BDF8,
            intensity = 1.6f,
            radius = 280f,
            angleDegrees = -30f,
            coneSpreadDegrees = 55f,
            feather = 0.45f
        )
        vm.updateLightConfig(lightClip!!.id, customLight)
        val updatedLight = vm.currentProject.value.findClip(lightClip.id)!!
        assertEquals(com.example.model.LightType.SPOTLIGHT, updatedLight.lightConfig?.type)
        assertEquals(1.6f, updatedLight.lightConfig?.intensity ?: 0f, 0.01f)

        // Pivot keyframes & evaluation (first toggle creates anchor KF; subsequent setPivotPosition auto-keyframes)
        vm.selectClip(lightClip.id)
        vm.seek(0L)
        vm.setPivotPosition(-100f, 50f)
        vm.togglePivotKeyframe()
        vm.seek(2000L)
        vm.setPivotPosition(100f, -50f)

        val midTransform = KeyframeEvaluator.evaluateClipTransform(
            vm.currentProject.value.findClip(lightClip.id)!!,
            1000L
        )
        assertEquals(0f, midTransform.pivotX, 1.5f)
        assertEquals(0f, midTransform.pivotY, 1.5f)

        // Velocity curve profile on EaseInOut easing
        val profile = KeyframeEvaluator.evaluateVelocityProfile(EasingType.EaseInOut, steps = 30)
        assertEquals(31, profile.size)
        // EaseInOut has peak velocity around the midpoint and near-zero velocity at ends
        val startVel = profile.first()
        val midVel = profile[profile.size / 2]
        val endVel = profile.last()
        assertTrue("Midpoint velocity ($midVel) should exceed start ($startVel) & end ($endVel)", midVel > startVel && midVel > endVel)

        // JSON persistence roundtrip preserves LightConfig + Pivot keyframes
        val encoded = com.example.data.local.ProjectJsonCodec.encode(vm.currentProject.value)
        val decoded = com.example.data.local.ProjectJsonCodec.decode(encoded)!!
        val decodedLight = decoded.findClip(lightClip.id)!!
        assertEquals(com.example.model.LightType.SPOTLIGHT, decodedLight.lightConfig?.type)
        assertEquals(55f, decodedLight.lightConfig?.coneSpreadDegrees ?: 0f, 0.1f)
        assertTrue(decodedLight.keyframeTracks.containsKey(AnimatableProperty.PIVOT_X))
        assertTrue(decodedLight.keyframeTracks.containsKey(AnimatableProperty.PIVOT_Y))
    }

    @Test
    fun testTransitionsBlendModesMotionBlurSpeedRampAndJsonRoundtrip() {
        val repo = ProjectRepository()
        val vm = com.example.ui.EditorViewModel(repository = repo)

        val clip = com.example.model.ClipItem(
            id = "pro_clip_1",
            trackId = "",
            title = "Action Shot",
            type = com.example.model.ClipType.SHAPE,
            startTimeMs = 0L,
            durationMs = 4000L,
            keyframeTracks = mapOf(
                AnimatableProperty.POSITION_X to KeyframeTrack(
                    property = AnimatableProperty.POSITION_X,
                    keyframes = listOf(
                        Keyframe(timeMs = 0L, value = 0f),
                        Keyframe(timeMs = 1000L, value = 300f)
                    )
                )
            )
        )
        vm.addClip(clip)
        vm.selectClip("pro_clip_1")

        // Blend Mode + Motion Blur + Transition + Speed Ramp
        vm.updateClipBlendMode("pro_clip_1", com.example.model.ClipBlendMode.SCREEN)
        vm.updateClipMotionBlur("pro_clip_1", com.example.model.MotionBlurConfig(enabled = true, intensity = 0.7f, shutterAngle = 220f))
        vm.setClipTransition("pro_clip_1", com.example.model.ClipTransition(type = com.example.model.TransitionType.ZOOM_IN, durationMs = 800L))
        val ramp = listOf(
            com.example.model.SpeedRampPoint(0.0f, 1.0f),
            com.example.model.SpeedRampPoint(0.5f, 3.0f),
            com.example.model.SpeedRampPoint(1.0f, 1.0f)
        )
        vm.updateClipSpeedRamp(ramp)

        val updated = vm.currentProject.value.findClip("pro_clip_1")!!
        assertEquals(com.example.model.ClipBlendMode.SCREEN, updated.blendMode)
        assertTrue(updated.motionBlur.enabled)
        assertEquals(220f, updated.motionBlur.shutterAngle, 0.1f)
        assertEquals(com.example.model.TransitionType.ZOOM_IN, updated.inTransition?.type)
        assertEquals(3, updated.speedRampPoints.size)

        // Transition evaluation at t = 400ms (halfway through 800ms ZOOM_IN)
        val transEval = KeyframeEvaluator.evaluateInTransition(updated, 400L)
        assertNotNull(transEval)
        assertEquals(com.example.model.TransitionType.ZOOM_IN, transEval!!.first)
        assertEquals(0.5f, transEval.second, 0.02f)

        // Speed ramp evaluation at normalized 0.5 -> ~3.0x; source time advances faster than 1x
        assertEquals(3.0f, KeyframeEvaluator.evaluateSpeedRampFactor(updated.speedRampPoints, 0.5f), 0.05f)
        val srcMid = KeyframeEvaluator.mapTimelineToSourceTimeMs(updated, 2000L)
        assertTrue("Expected speed-ramped source time > 2000ms, got $srcMid", srcMid > 2000L)

        // Motion blur velocity delta should be positive while moving on X
        val (dx, _) = KeyframeEvaluator.evaluateClipVelocityDelta(updated, vm.currentProject.value, 500L)
        assertTrue("Expected positive X velocity delta, got $dx", dx > 0f)

        // JSON persistence roundtrip
        val encoded = com.example.data.local.ProjectJsonCodec.encode(vm.currentProject.value)
        val decoded = com.example.data.local.ProjectJsonCodec.decode(encoded)!!
        val decodedClip = decoded.findClip("pro_clip_1")!!
        assertEquals(com.example.model.ClipBlendMode.SCREEN, decodedClip.blendMode)
        assertTrue(decodedClip.motionBlur.enabled)
        assertEquals(com.example.model.TransitionType.ZOOM_IN, decodedClip.inTransition?.type)
        assertEquals(3, decodedClip.speedRampPoints.size)
    }

    @Test
    fun testMagneticSnappingRamPreviewProxiesAudioAutoCaptionsAndBatchExport() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val shadowMainLooper = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
        val repo = ProjectRepository()
        val vm = com.example.ui.EditorViewModel(repository = repo)

        val clipA = com.example.model.ClipItem(
            id = "snap_a",
            trackId = "",
            title = "Clip A",
            type = com.example.model.ClipType.COLOR_BG,
            startTimeMs = 0L,
            durationMs = 2000L
        )
        val clipB = com.example.model.ClipItem(
            id = "snap_b",
            trackId = "",
            title = "Clip B",
            type = com.example.model.ClipType.SHAPE,
            startTimeMs = 3000L,
            durationMs = 1500L
        )
        val audioClip = com.example.model.ClipItem(
            id = "aud_voice",
            trackId = "",
            title = "Host Intro Audio",
            type = com.example.model.ClipType.AUDIO,
            startTimeMs = 500L,
            durationMs = 2500L,
            waveformSamples = listOf(0.2f, 0.85f, 0.9f, 0.4f)
        )
        vm.addClip(clipA)
        vm.addClip(clipB)
        vm.addClip(audioClip)

        // Magnetic Snapping pulls 2090ms directly to Clip A end edge 2000ms
        assertTrue(vm.isMagneticSnapEnabled.value)
        vm.moveClipWithMagneticSnap("snap_b", 2090L)
        assertEquals(2000L, vm.currentProject.value.findClip("snap_b")?.startTimeMs)

        // With snap off, free placement preserves exact timestamp
        vm.toggleMagneticSnap()
        assertFalse(vm.isMagneticSnapEnabled.value)
        vm.moveClipWithMagneticSnap("snap_b", 2090L)
        assertEquals(2090L, vm.currentProject.value.findClip("snap_b")?.startTimeMs)

        // 720p Proxy generation creates real local file and marks clip READY
        vm.generateProxyForClip(app, "snap_a")
        val deadline = System.currentTimeMillis() + 4000L
        while (vm.currentProject.value.findClip("snap_a")?.proxyStatus != com.example.model.ProxyStatus.READY &&
            System.currentTimeMillis() < deadline
        ) {
            Thread.sleep(25)
            shadowMainLooper.idle()
        }
        val proxiedClip = vm.currentProject.value.findClip("snap_a")!!
        assertEquals(com.example.model.ProxyStatus.READY, proxiedClip.proxyStatus)
        assertNotNull(proxiedClip.proxyUri)
        assertTrue(vm.useProxies.value)

        // RAM Preview builds transform cache slices
        vm.toggleRamPreview()
        val ramDeadline = System.currentTimeMillis() + 3000L
        while (vm.ramCacheProgress.value < 1f && System.currentTimeMillis() < ramDeadline) {
            Thread.sleep(20)
            shadowMainLooper.idle()
        }
        assertTrue(vm.ramPreviewEnabled.value)
        assertEquals(1f, vm.ramCacheProgress.value, 0.01f)
        assertNotNull(vm.getCachedRamTransform(500L, "snap_a"))

        // Auto-caption from audio tracks inserts kinetic captions at audio start
        vm.autoCaptionFromAudioTracks("Bold Highlight")
        val capDeadline = System.currentTimeMillis() + 4000L
        while (vm.isAiProcessing.value && System.currentTimeMillis() < capDeadline) {
            Thread.sleep(25)
            shadowMainLooper.idle()
        }
        shadowMainLooper.idle()
        val textClips = vm.currentProject.value.tracks
            .filter { it.type == com.example.model.TrackType.TEXT_STICKER }
            .flatMap { it.clips }
        assertTrue("Expected auto-captions added to TEXT_STICKER track", textClips.isNotEmpty())

        // Export Presets & Batch Queue management
        val initialPresetCount = vm.exportPresets.value.size
        vm.saveExportPreset("Custom 24Mbps", com.example.model.ExportResolution.FHD_1080P, com.example.model.FrameRate.FPS_60, 24f)
        assertEquals(initialPresetCount + 1, vm.exportPresets.value.size)
        assertTrue(vm.exportPresets.value.any { it.name == "Custom 24Mbps" && it.bitrateMbps == 24f })

        vm.addProjectToBatchQueue(vm.currentProject.value, com.example.model.ExportResolution.HD_720P, com.example.model.FrameRate.FPS_30, 8f)
        assertEquals(1, vm.batchExportQueue.value.size)
        val jobId = vm.batchExportQueue.value.first().id
        vm.removeBatchJob(jobId)
        assertTrue(vm.batchExportQueue.value.isEmpty())
    }

    @Test
    fun testHardwareRenderPipelineCullingCachingScaleAndTexturePool() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        com.example.engine.gpu.GpuTexturePool.clearAll()

        val visibleActive = com.example.model.ClipItem(
            id = "vis_active",
            trackId = "t_main",
            title = "Active BG",
            type = com.example.model.ClipType.COLOR_BG,
            startTimeMs = 0L,
            durationMs = 4000L,
            baseTransform = com.example.model.TransformState(positionX = 10f, opacity = 0.9f),
            colorGrading = ColorGradingSettings(contrast = 1.25f, saturation = 1.15f)
        )
        val zeroAlphaUnselected = com.example.model.ClipItem(
            id = "alpha_culled",
            trackId = "t_main",
            title = "Zero Alpha",
            type = com.example.model.ClipType.SHAPE,
            startTimeMs = 0L,
            durationMs = 4000L,
            baseTransform = com.example.model.TransformState(opacity = 0f)
        )
        val outOfRange = com.example.model.ClipItem(
            id = "out_of_range",
            trackId = "t_main",
            title = "Future Clip",
            type = com.example.model.ClipType.SHAPE,
            startTimeMs = 2500L,
            durationMs = 1500L
        )
        val hiddenTrackClip = com.example.model.ClipItem(
            id = "hidden_track_clip",
            trackId = "t_hidden",
            title = "Hidden Layer",
            type = com.example.model.ClipType.SHAPE,
            startTimeMs = 0L,
            durationMs = 4000L
        )
        val cameraClip = com.example.model.ClipItem(
            id = "cam_1",
            trackId = "t_main",
            title = "Main Cam",
            type = com.example.model.ClipType.CAMERA,
            startTimeMs = 0L,
            durationMs = 4000L
        )

        val project = com.example.model.Project(
            id = "hw_test_proj",
            title = "HW Pipeline Test",
            tracks = listOf(
                com.example.model.Track(
                    id = "t_main",
                    name = "Main",
                    type = com.example.model.TrackType.MAIN_VIDEO,
                    isVisible = true,
                    clips = listOf(visibleActive, zeroAlphaUnselected, outOfRange, cameraClip)
                ),
                com.example.model.Track(
                    id = "t_hidden",
                    name = "Hidden",
                    type = com.example.model.TrackType.OVERLAY,
                    isVisible = false,
                    clips = listOf(hiddenTrackClip)
                )
            )
        )

        val pipeline = com.example.engine.gpu.HardwareRenderPipeline()

        // 1. Track visibility, time-range, camera, and zero-alpha culling
        val plan = pipeline.buildFramePlan(
            project = project,
            currentTimeMs = 500L,
            selectedClipId = null
        )
        assertEquals(1, plan.layers.size)
        assertEquals("vis_active", plan.layers.first().clip.id)
        assertEquals(4, plan.culledCount)

        // Zero-alpha clip stays visible when selected (so user can inspect selection box)
        val selectedPlan = pipeline.buildFramePlan(
            project = project,
            currentTimeMs = 500L,
            selectedClipId = "alpha_culled"
        )
        assertEquals(2, selectedPlan.layers.size)
        assertEquals(3, selectedPlan.culledCount)

        // 2. LRU ColorFilter / ColorMatrix cache reuses identical entry
        val grading = ColorGradingSettings(contrast = 1.35f, saturation = 0.8f)
        val entry1 = pipeline.getCachedColorFilterEntry(grading)
        val entry2 = pipeline.getCachedColorFilterEntry(grading)
        assertTrue("Expected cached ColorFilter identity reuse", entry1.first === entry2.first)
        assertTrue("Expected cached ColorMatrix float array reuse", entry1.second === entry2.second)

        // 3. RAM transform lookup fast-path overrides evaluated world transform
        val ramOverride = com.example.model.TransformState(positionX = 123f, positionY = -45f, scaleX = 2.2f, opacity = 0.8f)
        val fastPlan = pipeline.buildFramePlan(
            project = project,
            currentTimeMs = 500L,
            selectedClipId = null,
            cachedTransformLookup = { id -> if (id == "vis_active") ramOverride else null }
        )
        assertEquals(123f, fastPlan.layers.first().worldTransform.positionX, 0.01f)
        assertEquals(2.2f, fastPlan.layers.first().effectiveScaleX, 0.01f)

        // 4. PreviewRenderScale cycling & ViewModel hardware toggle telemetry
        val vm = com.example.ui.EditorViewModel(repository = ProjectRepository())
        assertTrue(vm.hardwareAccelerationEnabled.value)
        assertEquals(com.example.engine.gpu.PreviewRenderScale.FULL, vm.previewRenderScale.value)
        assertEquals(com.example.engine.gpu.HardwareBackend.RENDER_NODE_HW, vm.pipelineTelemetry.value.backend)

        vm.cyclePreviewRenderScale()
        assertEquals(com.example.engine.gpu.PreviewRenderScale.HALF, vm.previewRenderScale.value)
        vm.cyclePreviewRenderScale()
        assertEquals(com.example.engine.gpu.PreviewRenderScale.QUARTER, vm.previewRenderScale.value)
        vm.cyclePreviewRenderScale()
        assertEquals(com.example.engine.gpu.PreviewRenderScale.FULL, vm.previewRenderScale.value)

        vm.toggleHardwareAcceleration()
        assertFalse(vm.hardwareAccelerationEnabled.value)
        assertEquals(com.example.engine.gpu.HardwareBackend.SOFTWARE_COMPAT, vm.pipelineTelemetry.value.backend)
        vm.toggleHardwareAcceleration()
        assertTrue(vm.hardwareAccelerationEnabled.value)

        // 5. GpuTexturePool downsamples high-res image for QUARTER scale and tracks hits/misses + micro-thumbs
        val tmpPng = java.io.File(app.cacheDir, "hw_highres_test.png")
        val bigBmp = android.graphics.Bitmap.createBitmap(2048, 1024, android.graphics.Bitmap.Config.ARGB_8888)
        java.io.FileOutputStream(tmpPng).use { fos ->
            bigBmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 90, fos)
        }
        bigBmp.recycle()

        try {
            val uriStr = android.net.Uri.fromFile(tmpPng).toString()
            val quarterBmp = com.example.engine.gpu.GpuTexturePool.decodeOrFetchPreviewFrame(
                context = app,
                uriString = uriStr,
                isVideoHint = false,
                sourceTimeMs = 0L,
                previewScale = com.example.engine.gpu.PreviewRenderScale.QUARTER
            )
            assertNotNull(quarterBmp)
            assertTrue(
                "Expected QUARTER max edge <= 540, got ${quarterBmp!!.width}x${quarterBmp.height}",
                maxOf(quarterBmp.width, quarterBmp.height) <= 540
            )
            assertEquals(1, com.example.engine.gpu.GpuTexturePool.misses.get())

            // Second lookup hits LRU cache without re-decoding
            val cachedBmp = com.example.engine.gpu.GpuTexturePool.decodeOrFetchPreviewFrame(
                context = app,
                uriString = uriStr,
                isVideoHint = false,
                sourceTimeMs = 0L,
                previewScale = com.example.engine.gpu.PreviewRenderScale.QUARTER
            )
            assertTrue(cachedBmp === quarterBmp)
            assertEquals(1, com.example.engine.gpu.GpuTexturePool.hits.get())

            // Timeline micro-thumbnail capped at <= 112px
            val thumbBmp = com.example.engine.gpu.GpuTexturePool.decodeOrFetchTimelineThumbnail(
                context = app,
                uriString = uriStr,
                isVideoHint = false
            )
            assertNotNull(thumbBmp)
            assertTrue(
                "Expected timeline thumb max edge <= 112, got ${thumbBmp!!.width}x${thumbBmp.height}",
                maxOf(thumbBmp.width, thumbBmp.height) <= 112
            )
            assertTrue(com.example.engine.gpu.GpuTexturePool.estimatedMemoryKb() > 0)
            val keyframeResId = app.resources.getIdentifier("ic_keyframe_custom", "drawable", app.packageName)
            assertTrue("Expected ic_keyframe_custom drawable resource to exist", keyframeResId != 0)
        } finally {
            tmpPng.delete()
            com.example.engine.gpu.GpuTexturePool.clearAll()
        }
    }

    @Test
    fun testExpanded68EffectCatalogCustomizationsAndJsonRoundtrip() {
        val presets = com.example.data.EffectCatalog.allPresets
        assertEquals(68, com.example.model.EffectKernel.entries.size)
        assertEquals(com.example.model.EffectKernel.entries.toSet(), presets.map { it.kernel }.toSet())

        val bannedTokens = listOf("cyber", "alight", "gold motion", "ultra motion", "node video", "capcut")
        presets.forEach { preset ->
            val blob = "${preset.name} ${preset.description} ${preset.tags.joinToString(" ")}".lowercase()
            bannedTokens.forEach { token ->
                assertFalse("Preset '${preset.name}' contains banned token '$token'", blob.contains(token))
            }
        }

        val customPreset = presets.first { it.kernel == com.example.model.EffectKernel.PRISM_BEAM }
        val repo = ProjectRepository()
        val vm = com.example.ui.EditorViewModel(repository = repo)
        val clip = com.example.model.ClipItem(
            id = "fx_cust_clip",
            trackId = "",
            title = "Shot 1",
            startTimeMs = 0L,
            durationMs = 3000L
        )
        vm.addClip(clip)
        vm.selectClip("fx_cust_clip")
        vm.addEffectPreset(customPreset)

        val applied = vm.currentProject.value.findClip("fx_cust_clip")!!.effects.last()
        assertEquals(customPreset.defaultParamC, applied.paramC, 0.001f)
        assertEquals(customPreset.paramCLabel, applied.paramCLabel)
        assertEquals(customPreset.defaultSecondaryColorHex, applied.secondaryColorHex)
        assertEquals(customPreset.supportsSecondaryColor, applied.supportsSecondaryColor)
        assertEquals(customPreset.defaultVariantEnabled, applied.variantEnabled)
        assertEquals(customPreset.variantLabel, applied.variantLabel)

        val edited = applied.copy(
            paramC = 0.88f,
            secondaryColorHex = 0xFFFF3366L,
            variantEnabled = !applied.variantEnabled
        )
        vm.updateEffect(edited)

        val encoded = com.example.data.local.ProjectJsonCodec.encode(vm.currentProject.value)
        val decoded = com.example.data.local.ProjectJsonCodec.decode(encoded)!!
        val decodedFx = decoded.findClip("fx_cust_clip")!!.effects.last()
        assertEquals(0.88f, decodedFx.paramC, 0.001f)
        assertEquals(0xFFFF3366L, decodedFx.secondaryColorHex)
        assertEquals(edited.variantEnabled, decodedFx.variantEnabled)
    }

    @Test
    fun testBeatMarkersPlacementTogglePulseAndRemoval() {
        val repo = ProjectRepository()
        val vm = com.example.ui.EditorViewModel(repository = repo)
        val clip = com.example.model.ClipItem(
            id = "beat_clip",
            trackId = "",
            title = "Dance Cut",
            startTimeMs = 500L,
            durationMs = 4000L
        )
        vm.addClip(clip)
        vm.selectClip("beat_clip")

        // Marker-only placement adds beat marker without creating SCALE keyframes
        vm.seek(1500L)
        vm.addBeatAtPlayheadForSelectedClip(withPulse = false)
        val afterMarkerOnly = vm.currentProject.value.findClip("beat_clip")!!
        assertEquals(listOf(1000L), afterMarkerOnly.beatMarkersMs)
        assertFalse(afterMarkerOnly.keyframeTracks.containsKey(AnimatableProperty.SCALE))

        // Marker + pulse adds both marker and SCALE keyframe
        vm.seek(2500L)
        vm.addBeatAtPlayheadForSelectedClip(withPulse = true)
        val afterPulse = vm.currentProject.value.findClip("beat_clip")!!
        assertEquals(listOf(1000L, 2000L), afterPulse.beatMarkersMs)
        assertTrue(afterPulse.keyframeTracks[AnimatableProperty.SCALE]?.keyframes?.isNotEmpty() == true)

        // Removing a single marker preserves others
        vm.removeBeatMarkerForSelectedClip(1000L)
        val afterSingleRemove = vm.currentProject.value.findClip("beat_clip")!!
        assertEquals(listOf(2000L), afterSingleRemove.beatMarkersMs)

        // Auto-generate BPM markers populates grid & persists via ProjectJsonCodec
        vm.autoGenerateBeatsForSelectedClip(120, withPulse = false)
        val afterGrid = vm.currentProject.value.findClip("beat_clip")!!
        assertTrue(afterGrid.beatMarkersMs.size >= 6)
        val decoded = com.example.data.local.ProjectJsonCodec.decode(
            com.example.data.local.ProjectJsonCodec.encode(vm.currentProject.value)
        )!!
        assertEquals(afterGrid.beatMarkersMs, decoded.findClip("beat_clip")!!.beatMarkersMs)
    }

    @Test
    fun testAllAiFeaturesRouteThroughGeminiAiVideoToolsManager() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val shadowMainLooper = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
        val calls = mutableListOf<String>()

        val spyAiManager = object : com.example.engine.AiVideoToolsManager() {
            override suspend fun removeBackgroundAndGenerateMask(
                clipTitle: String,
                targetSubject: String,
                cutoutMode: String,
                frameBitmap: android.graphics.Bitmap?
            ): com.example.engine.AiCutoutResult {
                calls += "cutout:$targetSubject"
                return com.example.engine.AiCutoutResult(
                    mask = MaskConfig(name = "Gemini Cutout", shapeType = MaskShapeType.FREEFORM_POLYGON),
                    subjectLabel = targetSubject,
                    auraColorHex = 0xFF00E5FF,
                    confidence = 0.95f
                )
            }

            override suspend fun generateAiColorGrade(
                clipTitle: String,
                desiredMood: String,
                frameBitmap: android.graphics.Bitmap?
            ): ColorGradingSettings {
                calls += "color:$desiredMood"
                return ColorGradingSettings(contrast = 1.35f, saturation = 1.2f)
            }

            override suspend fun generateKineticCaptions(
                sceneDescription: String,
                styleTheme: String,
                frameBitmap: android.graphics.Bitmap?
            ): List<com.example.engine.AiCaptionItem> {
                calls += "captions:$styleTheme"
                return listOf(
                    com.example.engine.AiCaptionItem("GEMINI TEST", 0L, 1200L, 0xFF00E5FF, true)
                )
            }

            override suspend fun generateCloudDepthPass(
                clipTitle: String,
                focusSubject: String,
                frameBitmap: android.graphics.Bitmap?
            ): com.example.engine.AiDepthCloudResult {
                calls += "depth:$clipTitle"
                return com.example.engine.AiDepthCloudResult(
                    depthMask = MaskConfig(name = "Gemini Depth", shapeType = MaskShapeType.ELLIPSE),
                    depthEffect = com.example.model.VideoEffect(type = com.example.model.EffectType.GLOW),
                    parallaxScale = 1.08f,
                    summary = "Gemini depth applied"
                )
            }

            override suspend fun generateHdUpscaleProfile(
                clipTitle: String,
                targetResolutionLabel: String,
                frameBitmap: android.graphics.Bitmap?
            ): com.example.engine.AiUpscaleProfile {
                calls += "upscale:$targetResolutionLabel"
                return com.example.engine.AiUpscaleProfile(1.15f, 1.1f, "Gemini clarity boosted")
            }
        }

        val repo = ProjectRepository()
        val vm = com.example.ui.EditorViewModel(repository = repo, aiToolsManager = spyAiManager)
        val clip = com.example.model.ClipItem(
            id = "ai_clip",
            trackId = "",
            title = "Action Shot",
            type = com.example.model.ClipType.VIDEO_SAMPLE,
            startTimeMs = 0L,
            durationMs = 3000L
        )
        vm.addClip(clip)
        vm.selectClip("ai_clip")

        fun awaitCalls(expectedCount: Int) {
            val deadline = System.currentTimeMillis() + 3000L
            while ((calls.size < expectedCount || vm.isAiProcessing.value) && System.currentTimeMillis() < deadline) {
                shadowMainLooper.idle()
                Thread.sleep(15)
            }
            shadowMainLooper.idle()
        }

        vm.applyQuickRemoveBg(app); awaitCalls(1)
        vm.applyCloudDepthPass(app); awaitCalls(2)
        vm.applyAiUpscale(com.example.model.ExportResolution.UHD_4K, app); awaitCalls(3)
        vm.applyAiCutout("ai_clip", "Runner", "Transparent", 10f, 0f, app); awaitCalls(4)
        vm.applyAiColorGrade("ai_clip", "Moody Teal", app); awaitCalls(5)
        vm.applyAiCaptions("Street Run", "Impact", app); awaitCalls(6)
        vm.autoCaptionFromAudioTracks("Bold", app); awaitCalls(7)

        assertTrue(calls.any { it.startsWith("cutout:") })
        assertTrue(calls.contains("depth:Action Shot"))
        assertTrue(calls.contains("upscale:${com.example.model.ExportResolution.UHD_4K.label}"))
        assertTrue(calls.contains("cutout:Runner"))
        assertTrue(calls.contains("color:Moody Teal"))
        assertTrue(calls.contains("captions:Impact"))
        assertTrue(calls.contains("captions:Bold"))
    }

    @Test
    fun testCustomThemeCreationContrastPersistenceAndDeletion() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        app.getSharedPreferences("motioncut_theme_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        com.example.ui.theme.ThemeManager.initialize(app, forceReload = true)

        val neonCustom = com.example.ui.theme.CustomThemeDefinition(
            id = "custom_neon_test",
            name = "Cyber Neon",
            isLight = false,
            backgroundHex = 0xFF080B12,
            surfaceHex = 0xFF121826,
            accentPrimaryHex = 0xFF00E5FF,
            accentSecondaryHex = 0xFFA855F7,
            accentTertiaryHex = 0xFFFFB020
        )
        com.example.ui.theme.ThemeManager.saveCustomTheme(neonCustom, applyImmediately = true, context = app)

        assertEquals("custom_neon_test", com.example.ui.theme.ThemeManager.activeCustomThemeId.value)
        assertEquals("Cyber Neon", com.example.ui.theme.ThemeManager.activeThemeName.value)
        val neonPalette = com.example.ui.theme.ThemeManager.activePalette.value
        assertFalse(neonPalette.isLight)
        assertEquals(androidx.compose.ui.graphics.Color(0xFF00E5FF), neonPalette.accentPrimary)
        // Bright cyan accent requires dark foreground text for contrast
        assertEquals(androidx.compose.ui.graphics.Color(0xFF0A0F18), neonPalette.onAccentPrimary)

        val paperCustom = com.example.ui.theme.CustomThemeDefinition(
            id = "custom_paper_test",
            name = "Editorial Paper",
            isLight = true,
            backgroundHex = 0xFFF4F6FA,
            surfaceHex = 0xFFFFFFFF,
            accentPrimaryHex = 0xFF1E293B,
            accentSecondaryHex = 0xFF4F46E5,
            accentTertiaryHex = 0xFFD97706
        )
        com.example.ui.theme.ThemeManager.saveCustomTheme(paperCustom, applyImmediately = true, context = app)
        assertTrue(com.example.ui.theme.ThemeManager.activePalette.value.isLight)
        assertEquals(androidx.compose.ui.graphics.Color(0xFFFFFFFF), com.example.ui.theme.ThemeManager.activePalette.value.onAccentPrimary)

        // Force reload from SharedPreferences
        com.example.ui.theme.ThemeManager.initialize(app, forceReload = true)
        assertEquals(2, com.example.ui.theme.ThemeManager.customThemes.value.size)
        assertEquals("custom_paper_test", com.example.ui.theme.ThemeManager.activeCustomThemeId.value)
        assertEquals("Editorial Paper", com.example.ui.theme.ThemeManager.activeThemeName.value)

        // Switching to built-in clears custom selection
        com.example.ui.theme.ThemeManager.setTheme(com.example.ui.theme.AppThemePreset.MONOCHROME, app)
        assertNull(com.example.ui.theme.ThemeManager.activeCustomThemeId.value)
        assertEquals(com.example.ui.theme.AppThemePreset.MONOCHROME.displayName, com.example.ui.theme.ThemeManager.activeThemeName.value)

        // Re-select then delete custom theme falls back to built-in preset
        assertTrue(com.example.ui.theme.ThemeManager.selectCustomTheme("custom_neon_test", app))
        com.example.ui.theme.ThemeManager.deleteCustomTheme("custom_neon_test", app)
        assertNull(com.example.ui.theme.ThemeManager.activeCustomThemeId.value)
        assertEquals(1, com.example.ui.theme.ThemeManager.customThemes.value.size)

        // Clean up
        com.example.ui.theme.ThemeManager.deleteCustomTheme("custom_paper_test", app)
        com.example.ui.theme.ThemeManager.setTheme(com.example.ui.theme.AppThemePreset.MONOCHROME, app)
    }

    @Test
    fun testStudioSettingsPersistenceViewModelSyncAndCacheClear() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        app.getSharedPreferences("motioncut_studio_settings", Context.MODE_PRIVATE).edit().clear().commit()
        com.example.data.StudioSettingsManager.initialize(app, forceReload = true)

        com.example.data.StudioSettingsManager.updateSettings(app) {
            it.copy(
                defaultAspectRatio = com.example.model.AspectRatio.LANDSCAPE_16_9,
                defaultFrameRate = com.example.model.FrameRate.FPS_24,
                defaultExportResolution = com.example.model.ExportResolution.UHD_4K,
                defaultMagneticSnap = false,
                defaultHardwareAcceleration = false,
                defaultPreviewScale = com.example.engine.gpu.PreviewRenderScale.QUARTER,
                defaultUseProxies = true,
                defaultClipDurationMs = 6000L
            )
        }

        // Verify persistence roundtrip
        com.example.data.StudioSettingsManager.initialize(app, forceReload = true)
        val loaded = com.example.data.StudioSettingsManager.settings.value
        assertEquals(com.example.model.AspectRatio.LANDSCAPE_16_9, loaded.defaultAspectRatio)
        assertEquals(com.example.model.FrameRate.FPS_24, loaded.defaultFrameRate)
        assertEquals(com.example.model.ExportResolution.UHD_4K, loaded.defaultExportResolution)
        assertFalse(loaded.defaultMagneticSnap)
        assertFalse(loaded.defaultHardwareAcceleration)
        assertEquals(com.example.engine.gpu.PreviewRenderScale.QUARTER, loaded.defaultPreviewScale)
        assertTrue(loaded.defaultUseProxies)
        assertEquals(6000L, loaded.defaultClipDurationMs)

        // Verify EditorViewModel inherits StudioSettingsManager defaults
        val repo = ProjectRepository()
        val vm = com.example.ui.EditorViewModel(repository = repo)
        assertFalse(vm.isMagneticSnapEnabled.value)
        assertFalse(vm.hardwareAccelerationEnabled.value)
        assertEquals(com.example.engine.gpu.PreviewRenderScale.QUARTER, vm.previewRenderScale.value)
        assertTrue(vm.useProxies.value)

        vm.createProject("Studio Defaults Test")
        assertEquals(com.example.model.AspectRatio.LANDSCAPE_16_9, vm.currentProject.value.aspectRatio)
        assertEquals(com.example.model.FrameRate.FPS_24, vm.currentProject.value.frameRate)
        assertEquals(com.example.model.ExportResolution.UHD_4K, vm.currentProject.value.resolution)

        vm.createQuickLightClip()
        val addedLight = vm.currentProject.value.tracks.flatMap { it.clips }
            .firstOrNull { it.type == com.example.model.ClipType.LIGHT }
        assertNotNull(addedLight)
        assertEquals(6000L, addedLight!!.durationMs)

        // Verify cache stats & cleanup
        val proxyDir = java.io.File(app.cacheDir, "proxies").apply { mkdirs() }
        val dummyProxy = java.io.File(proxyDir, "proxy_720_test.jpg")
        dummyProxy.writeBytes(ByteArray(4096) { 1 })
        val beforeStats = com.example.data.StudioSettingsManager.computeCacheStats(app)
        assertTrue(beforeStats.proxyFileCount >= 1)
        assertTrue(beforeStats.proxyCacheBytes >= 4096L)

        com.example.data.StudioSettingsManager.clearCaches(app)
        val afterStats = com.example.data.StudioSettingsManager.computeCacheStats(app)
        assertEquals(0, afterStats.proxyFileCount)
        assertEquals(0L, afterStats.proxyCacheBytes)

        // Restore default settings
        com.example.data.StudioSettingsManager.resetToDefaults(app)
        assertTrue(com.example.data.StudioSettingsManager.settings.value.defaultMagneticSnap)
        assertTrue(com.example.data.StudioSettingsManager.settings.value.defaultHardwareAcceleration)
    }

    @Test
    fun testCsv2400EffectsLoadedDistinctEditableAndRoundtrippable() {
        val all = com.example.data.EffectCatalog.allPresets
        val csvPresets = all.filter { it.id.startsWith("csv_fx_") }
        assertEquals("Expected all 2,400 CSV presets loaded", 2400, csvPresets.size)
        assertTrue("Expected total presets >= 2468, got ${all.size}", all.size >= 2468)
        assertEquals("All preset IDs must be unique", all.size, all.map { it.id }.distinct().size)
        assertEquals("All preset names must be unique", all.size, all.map { it.name }.distinct().size)

        val csvCategories = listOf(
            "Color & Grading", "Light & Glow", "Blur & Focus", "Distortion",
            "Glitch & Digital", "Particles", "Film & Texture", "Motion Graphics",
            "Transitions", "3D & Depth", "Typography", "Mask & Matte",
            "Backgrounds", "Stylized Looks", "Nature & Weather", "Sci-Fi & Space",
            "Retro & Analog", "Camera & Movement", "Lens & Optical", "Compositing",
            "Audio-Reactive", "Portrait & Subject", "UI & Overlay", "Finishing & Export Looks"
        )
        csvCategories.forEach { cat ->
            assertTrue("Missing CSV category $cat", com.example.data.EffectCatalog.categories.contains(cat))
            assertTrue(
                "Expected >= 100 effects in $cat, got ${com.example.data.EffectCatalog.countForCategory(cat)}",
                com.example.data.EffectCatalog.countForCategory(cat) >= 100
            )
        }

        // Verify distinct treatment parameters
        val subtleTeal = com.example.data.EffectCatalog.findById("csv_fx_1")!!
        val intenseTeal = com.example.data.EffectCatalog.findById("csv_fx_2")!!
        assertEquals("Subtle Teal-Orange Grade", subtleTeal.name)
        assertEquals("Intense Teal-Orange Grade", intenseTeal.name)
        assertTrue(intenseTeal.defaultIntensity > subtleTeal.defaultIntensity)

        val warmBloom = com.example.data.EffectCatalog.findById("csv_fx_108")!!
        val coolBloom = com.example.data.EffectCatalog.findById("csv_fx_109")!!
        assertTrue(warmBloom.defaultColorHex != coolBloom.defaultColorHex)

        // Apply, customize, and JSON roundtrip CSV presets
        val repo = ProjectRepository()
        val vm = com.example.ui.EditorViewModel(repository = repo)
        val clip = com.example.model.ClipItem(
            id = "csv_fx_test_clip",
            trackId = "",
            title = "CSV FX Clip",
            startTimeMs = 0L,
            durationMs = 4000L
        )
        vm.addClip(clip)
        vm.selectClip("csv_fx_test_clip")
        vm.addEffectPreset(subtleTeal)
        vm.addEffectPreset(com.example.data.EffectCatalog.findById("csv_fx_1501")!!) // Sci-Fi & Space
        vm.addEffectPreset(com.example.data.EffectCatalog.findById("csv_fx_2001")!!) // Audio-Reactive

        val updatedClip = vm.currentProject.value.findClip("csv_fx_test_clip")!!
        assertEquals(3, updatedClip.effects.size)
        val firstFx = updatedClip.effects.first()
        vm.updateEffect(firstFx.copy(intensity = 0.77f, speed = 1.6f, colorHex = 0xFFFF8800L))

        val encoded = com.example.data.local.ProjectJsonCodec.encode(vm.currentProject.value)
        val decoded = com.example.data.local.ProjectJsonCodec.decode(encoded)!!
        val decodedEffects = decoded.findClip("csv_fx_test_clip")!!.effects
        assertEquals(3, decodedEffects.size)
        assertEquals("csv_fx_1", decodedEffects[0].presetId)
        assertEquals(0.77f, decodedEffects[0].intensity, 0.001f)
        assertEquals(1.6f, decodedEffects[0].speed, 0.001f)
        assertEquals(0xFFFF8800L, decodedEffects[0].colorHex)
        assertEquals("Sci-Fi & Space", decodedEffects[1].effectiveCategory)
        assertEquals("Audio-Reactive", decodedEffects[2].effectiveCategory)
    }

    @Test
    fun testFirstAttemptMediaVideoAudioImportAndCloudMergeProtection() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()

        // 1. Editing from initial empty draft promotes it immediately on first import and keeps clip
        val repo = ProjectRepository()
        val vm = com.example.ui.EditorViewModel(repository = repo)
        vm.openAddLayerOnTab(com.example.ui.components.AddLayerTab.MEDIA)

        val videoClip = com.example.model.ClipItem(
            id = "imp_vid_1",
            trackId = "",
            title = "intro_clip.mp4",
            type = com.example.model.ClipType.VIDEO_SAMPLE,
            mediaUri = "file:///tmp/intro_clip.mp4",
            startTimeMs = 0L,
            durationMs = 14_000L
        )
        val imageOverlay = com.example.model.ClipItem(
            id = "imp_img_1",
            trackId = "",
            title = "logo_overlay.png",
            type = com.example.model.ClipType.VIDEO_SAMPLE,
            mediaUri = "file:///data/user/0/com.example/files/imported_media/images/123_logo.png",
            colorHex = 0x00000000L,
            startTimeMs = 0L,
            durationMs = 5_000L
        )
        val audioClip = com.example.model.ClipItem(
            id = "imp_aud_1",
            trackId = "",
            title = "bg_track",
            type = com.example.model.ClipType.AUDIO,
            mediaUri = "file:///tmp/bg_track.m4a",
            startTimeMs = 0L,
            durationMs = 16_000L
        )

        // Batch confirm adds all 3 clips atomically on the very first call and closes dialog
        vm.onAddLayerClipsConfirmed(listOf(videoClip, imageOverlay, audioClip))
        assertFalse(vm.showAddLayerDialog.value)

        val projAfterImport = vm.currentProject.value
        assertTrue(projAfterImport.id != "__empty_draft__")
        assertNotNull("Video must exist on first import", projAfterImport.findClip("imp_vid_1"))
        assertNotNull("Image overlay must exist on first import", projAfterImport.findClip("imp_img_1"))
        assertNotNull("Audio clip must exist on first import", projAfterImport.findClip("imp_aud_1"))
        assertEquals(com.example.model.TrackType.OVERLAY, projAfterImport.tracks.find { it.clips.any { c -> c.id == "imp_img_1" } }?.type)
        assertEquals(com.example.model.TrackType.AUDIO, projAfterImport.tracks.find { it.clips.any { c -> c.id == "imp_aud_1" } }?.type)

        // PlaybackEngine duration must immediately reflect 16_000L so seeking beyond 10s works on 1st import
        assertEquals(16_000L, projAfterImport.durationMs)
        vm.playbackEngine.seek(15_500L)
        assertEquals(15_500L, vm.playbackEngine.currentTimeMs.value)

        // 2. Simulate Firestore echoing a stale empty snapshot within 500ms (or +500ms server clock skew)
        val staleEmptyCloudSnapshot = projAfterImport.copy(
            tracks = listOf(com.example.model.Track(name = "Main Video", type = com.example.model.TrackType.MAIN_VIDEO, clips = emptyList())),
            updatedAt = projAfterImport.updatedAt + 450L
        )
        val toUpload = repo.mergeFromCloud(listOf(ProjectMappers.toEntity(staleEmptyCloudSnapshot)))
        assertTrue("Local dirty project with imported clips must be queued for upload", toUpload.any { it.id == projAfterImport.id })
        assertNotNull("First-import video must NOT be wiped by cloud echo", repo.currentProject.value.findClip("imp_vid_1"))
        assertNotNull("First-import image must NOT be wiped by cloud echo", repo.currentProject.value.findClip("imp_img_1"))
        assertNotNull("First-import audio must NOT be wiped by cloud echo", repo.currentProject.value.findClip("imp_aud_1"))

        // 3. Verify DeviceMediaScanner materialization & RenderFramePlan GL attach update
        val dummyPng = java.io.File(app.cacheDir, "sample_import_test.png").apply {
            writeBytes(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        }
        val fileUri = android.net.Uri.fromFile(dummyPng)
        val materialized = com.example.data.DeviceMediaScanner.materializeUriToAppStorage(app, fileUri, "images")
        assertEquals(fileUri, materialized)

        val pipeline = com.example.engine.gpu.HardwareRenderPipeline()
        val planBeforeGl = pipeline.buildFramePlan(repo.currentProject.value, 1000L)
        assertTrue(planBeforeGl.layers.none { it.isRenderableByGlBasePass })
        pipeline.markGlSurfaceState(true)
        val planAfterGl = pipeline.buildFramePlan(repo.currentProject.value, 1000L)
        assertTrue(planAfterGl.layers.any { it.isRenderableByGlBasePass })
        assertEquals(com.example.engine.gpu.HardwareBackend.GLES20_GPU, pipeline.telemetry.value.backend)
    }

    @Test
    fun testNovaCutBrandingResourcesAndPersistentOnboardingPrefs() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        // 1. App name and launcher resources point to NovaCut assets
        assertEquals("NovaCut", context.getString(R.string.app_name))
        assertNotNull(context.getDrawable(R.drawable.novacut_app_icon))
        assertNotNull(context.getDrawable(R.drawable.ic_launcher_foreground))
        assertNotNull(context.getDrawable(R.drawable.ic_launcher_background))

        // 2. OnboardingPrefs shows sign-up screen only once on first launch
        com.example.ui.auth.OnboardingPrefs.reset(context)
        assertFalse("Fresh install must show sign-up screen initially", com.example.ui.auth.OnboardingPrefs.hasSeenSignUp(context))

        com.example.ui.auth.OnboardingPrefs.markSignUpSeen(context)
        assertTrue("Subsequent launches must skip sign-up screen after completion or skip", com.example.ui.auth.OnboardingPrefs.hasSeenSignUp(context))

        // Re-reading from SharedPreferences directly confirms disk persistence
        val rawPrefs = context.getSharedPreferences("novacut_onboarding_prefs", Context.MODE_PRIVATE)
        assertTrue(rawPrefs.getBoolean("has_seen_signup_screen", false))
    }

    @Test
    fun testCredentialManagerFallbackErrorClassification() {
        assertTrue(
            com.example.ui.auth.isCredentialManagerConfigOrBlockedError(
                androidx.credentials.exceptions.NoCredentialException("No credentials available")
            )
        )
        assertTrue(
            com.example.ui.auth.isCredentialManagerConfigOrBlockedError(
                androidx.credentials.exceptions.GetCredentialCancellationException("[16] Caller has been temporarily blocked due to too many canceled sign-in prompts")
            )
        )
        assertTrue(
            com.example.ui.auth.isCredentialManagerConfigOrBlockedError(
                androidx.credentials.exceptions.GetCredentialCancellationException("[28444] Developer console is not set up correctly")
            )
        )
        assertFalse(
            com.example.ui.auth.isCredentialManagerConfigOrBlockedError(
                androidx.credentials.exceptions.GetCredentialCancellationException("activity is cancelled by the user.")
            )
        )

        val mismatchMsg = com.example.ui.auth.formatCertificateHashErrorMessage(
            rawError = "There was an error while trying to get your package certificate hash.",
            installedSha1 = "11:22:33:44"
        )
        assertTrue(mismatchMsg.contains("DEBUG_KEYSTORE_BASE64"))
        assertTrue(mismatchMsg.contains("11:22:33:44"))

        val matchingMsg = com.example.ui.auth.formatCertificateHashErrorMessage(
            rawError = "There was an error while trying to get your package certificate hash.",
            installedSha1 = com.example.ui.auth.EXPECTED_FIREBASE_SHA1_COLON
        )
        assertTrue(matchingMsg.contains("Installed APK SHA-1 matches"))
    }

    @Test
    fun testGifDecoderAndExtensionlessMediaSniffingAndTexturePool() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        com.example.engine.GifFrameDecoder.clearCache()
        com.example.engine.gpu.GpuTexturePool.clearAll()

        // 2x2 2-frame GIF89a: Frame 0 = Red (#FF0000, 10cs = 100ms), Frame 1 = Blue (#0000FF, 20cs = 200ms)
        val gifBytes = byteArrayOf(
            // Header GIF89a
            0x47, 0x49, 0x46, 0x38, 0x39, 0x61,
            // Logical Screen Descriptor: 2x2, GCT flag=1, 4 colors
            0x02, 0x00, 0x02, 0x00, 0x91.toByte(), 0x00, 0x00,
            // Global Color Table (4 entries * 3 bytes): Black, Red, Blue, White
            0x00, 0x00, 0x00,
            0xFF.toByte(), 0x00, 0x00,
            0x00, 0x00, 0xFF.toByte(),
            0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(),
            // GCE Frame 0: delay = 10cs (100ms)
            0x21, 0xF9.toByte(), 0x04, 0x04, 0x0A, 0x00, 0x00, 0x00,
            // Image Descriptor Frame 0: 0,0 2x2
            0x2C, 0x00, 0x00, 0x00, 0x00, 0x02, 0x00, 0x02, 0x00, 0x00,
            // LZW minCodeSize=2 + 4x color index 1
            0x02, 0x02, 0x8C.toByte(), 0x53, 0x00,
            // GCE Frame 1: delay = 20cs (200ms)
            0x21, 0xF9.toByte(), 0x04, 0x04, 0x14, 0x00, 0x00, 0x00,
            // Image Descriptor Frame 1: 0,0 2x2
            0x2C, 0x00, 0x00, 0x00, 0x00, 0x02, 0x00, 0x02, 0x00, 0x00,
            // LZW minCodeSize=2 + 4x color index 2
            0x02, 0x02, 0x94.toByte(), 0x55, 0x00,
            // GIF Trailer
            0x3B
        )

        // 1. Metadata & full frame decoding
        val meta = com.example.engine.GifFrameDecoder.parseMetadata(gifBytes)
        assertNotNull(meta)
        assertEquals(2, meta!!.width)
        assertEquals(2, meta.height)
        assertEquals(2, meta.frameCount)
        assertEquals(300L, meta.totalDurationMs)

        val seq = com.example.engine.GifFrameDecoder.decodeSequence(gifBytes, maxEdgePx = 1080)
        assertNotNull(seq)
        assertEquals(2, seq!!.frames.size)
        assertEquals(android.graphics.Color.RED, seq.frameAt(20L)!!.getPixel(0, 0))
        assertEquals(android.graphics.Color.BLUE, seq.frameAt(150L)!!.getPixel(0, 0))
        // Looping wrap-around past 300ms
        assertEquals(android.graphics.Color.RED, seq.frameAt(320L)!!.getPixel(0, 0))

        // 2. Magic-byte sniffing for extensionless GIF & MP4 files
        val extensionlessGif = java.io.File(context.cacheDir, "mystery_anim_upload").apply {
            writeBytes(gifBytes)
        }
        val mysteryGifUri = android.net.Uri.fromFile(extensionlessGif)
        assertTrue(com.example.data.DeviceMediaScanner.isGifUri(context, mysteryGifUri.toString()))
        assertFalse(com.example.data.DeviceMediaScanner.isVideoUri(context, mysteryGifUri.toString(), isVideoHint = false))
        assertEquals(300L, com.example.data.DeviceMediaScanner.readGifDurationMs(context, mysteryGifUri))

        val extensionlessMp4 = java.io.File(context.cacheDir, "mystery_video_upload").apply {
            writeBytes(
                byteArrayOf(
                    0x00, 0x00, 0x00, 0x18,
                    'f'.code.toByte(), 't'.code.toByte(), 'y'.code.toByte(), 'p'.code.toByte(),
                    'i'.code.toByte(), 's'.code.toByte(), 'o'.code.toByte(), 'm'.code.toByte(),
                    0x00, 0x00, 0x02, 0x00
                )
            )
        }
        val mysteryMp4Uri = android.net.Uri.fromFile(extensionlessMp4)
        assertTrue(com.example.data.DeviceMediaScanner.isVideoUri(context, mysteryMp4Uri.toString(), isVideoHint = false))
        assertFalse(com.example.data.DeviceMediaScanner.isGifUri(context, mysteryMp4Uri.toString()))

        // 3. GpuTexturePool multi-frame GIF caching & non-poisoning fallback lookup
        val gifFile = java.io.File(context.filesDir, "sample_anim.gif").apply {
            writeBytes(gifBytes)
        }
        val gifUriStr = android.net.Uri.fromFile(gifFile).toString()
        val f0 = com.example.engine.gpu.GpuTexturePool.decodeOrFetchPreviewFrame(
            context = context,
            uriString = gifUriStr,
            isVideoHint = false,
            sourceTimeMs = 20L,
            previewScale = com.example.engine.gpu.PreviewRenderScale.FULL
        )
        assertNotNull(f0)
        assertEquals(android.graphics.Color.RED, f0!!.getPixel(0, 0))

        // Since f0 cached the decoded GIF sequence, asking for 132ms immediately returns frame 1 (BLUE) with zero lag
        val immediateF1 = com.example.engine.gpu.GpuTexturePool.getBestCachedPreviewFrame(
            uriString = gifUriStr,
            timeBucketMs = 132L,
            maxEdgePx = com.example.engine.gpu.PreviewRenderScale.FULL.maxEdgePx,
            sourceTimeMs = 132L
        )
        assertNotNull(immediateF1)
        assertEquals(132L, immediateF1!!.first)
        assertEquals(android.graphics.Color.BLUE, immediateF1.second.getPixel(0, 0))

        val f1 = com.example.engine.gpu.GpuTexturePool.decodeOrFetchPreviewFrame(
            context = context,
            uriString = gifUriStr,
            isVideoHint = false,
            sourceTimeMs = 150L,
            previewScale = com.example.engine.gpu.PreviewRenderScale.FULL
        )
        assertNotNull(f1)
        assertEquals(android.graphics.Color.BLUE, f1!!.getPixel(0, 0))

        val exactF1 = com.example.engine.gpu.GpuTexturePool.getBestCachedPreviewFrame(
            uriString = gifUriStr,
            timeBucketMs = 100L,
            maxEdgePx = com.example.engine.gpu.PreviewRenderScale.FULL.maxEdgePx,
            sourceTimeMs = 150L
        )
        assertNotNull(exactF1)
        assertEquals(100L, exactF1!!.first)
        assertEquals(android.graphics.Color.BLUE, exactF1.second.getPixel(0, 0))
    }

    @Test
    fun testHighFpsGifAndVideoMetadataFrameRates() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        com.example.engine.GifFrameDecoder.clearCache()
        com.example.engine.gpu.GpuTexturePool.clearAll()

        // 50fps GIF (delayCs = 2 -> 20ms per frame) & 60fps GIF (delayCs = 1 -> 16ms per frame)
        val fast50FpsGifBytes = byteArrayOf(
            0x47, 0x49, 0x46, 0x38, 0x39, 0x61,
            0x02, 0x00, 0x02, 0x00, 0x91.toByte(), 0x00, 0x00,
            0x00, 0x00, 0x00,
            0xFF.toByte(), 0x00, 0x00,
            0x00, 0x00, 0xFF.toByte(),
            0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(),
            // Frame 0: 2cs (20ms)
            0x21, 0xF9.toByte(), 0x04, 0x04, 0x02, 0x00, 0x00, 0x00,
            0x2C, 0x00, 0x00, 0x00, 0x00, 0x02, 0x00, 0x02, 0x00, 0x00,
            0x02, 0x02, 0x8C.toByte(), 0x53, 0x00,
            // Frame 1: 2cs (20ms)
            0x21, 0xF9.toByte(), 0x04, 0x04, 0x02, 0x00, 0x00, 0x00,
            0x2C, 0x00, 0x00, 0x00, 0x00, 0x02, 0x00, 0x02, 0x00, 0x00,
            0x02, 0x02, 0x94.toByte(), 0x55, 0x00,
            0x3B
        )

        val fastMeta = com.example.engine.GifFrameDecoder.parseMetadata(fast50FpsGifBytes)
        assertNotNull(fastMeta)
        assertEquals(20L, fastMeta!!.minFrameDelayMs)
        assertEquals(50f, fastMeta.maxFps, 0.5f)
        assertEquals(20L, fastMeta.frameIntervalMs)

        val fastGifFile = java.io.File(context.filesDir, "fast_50fps.gif").apply {
            writeBytes(fast50FpsGifBytes)
        }
        val fastUri = android.net.Uri.fromFile(fastGifFile).toString()
        val detectedFps = com.example.engine.gpu.GpuTexturePool.getClipMaxFps(context, fastUri, isVideoHint = false)
        assertEquals(50f, detectedFps, 0.5f)
        assertEquals(20L, com.example.engine.gpu.GpuTexturePool.getClipFrameIntervalMs(context, fastUri, isVideoHint = false))

        // Decode once -> full sequence must remain cached & serve 20ms-cadence frames synchronously
        val f0 = com.example.engine.gpu.GpuTexturePool.decodeOrFetchPreviewFrame(
            context = context,
            uriString = fastUri,
            isVideoHint = false,
            sourceTimeMs = 5L,
            previewScale = com.example.engine.gpu.PreviewRenderScale.FULL
        )
        assertEquals(android.graphics.Color.RED, f0!!.getPixel(0, 0))
        val f1Sync = com.example.engine.GifFrameDecoder.getCachedFrameAt(fastUri, 1080, 25L)
        assertEquals(android.graphics.Color.BLUE, f1Sync!!.getPixel(0, 0))

        // Verify VideoMetadataInfo calculates native intervals up to 120fps without 15fps clamping
        val vid30 = com.example.engine.gpu.VideoMetadataInfo(1920, 1080, 0, 5000L, 30f)
        val vid60 = com.example.engine.gpu.VideoMetadataInfo(1920, 1080, 0, 5000L, 60f)
        val vid120 = com.example.engine.gpu.VideoMetadataInfo(1920, 1080, 0, 5000L, 120f)
        assertEquals(33L, vid30.frameIntervalMs)
        assertEquals(17L, vid60.frameIntervalMs)
        assertEquals(8L, vid120.frameIntervalMs)

        // Verify PlaybackEngine supports stepping at native clip max FPS (120fps = 8ms step)
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined)
        val engine = com.example.engine.PlaybackEngine(scope)
        engine.setDuration(5000L)
        engine.setTargetFps(120)
        engine.stepFrame(forward = true, fps = 120)
        assertEquals(8L, engine.currentTimeMs.value)
        engine.release()
    }

    @Test
    fun testPipelineTelemetryThrottlingOesTrackingAndAsyncAudioSync() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pipeline = com.example.engine.gpu.HardwareRenderPipeline()

        // Backend transitions emit immediately
        assertEquals(com.example.engine.gpu.HardwareBackend.RENDER_NODE_HW, pipeline.backend.value)
        pipeline.markGlSurfaceState(true)
        assertEquals(com.example.engine.gpu.HardwareBackend.GLES20_GPU, pipeline.backend.value)
        assertEquals(com.example.engine.gpu.HardwareBackend.GLES20_GPU, pipeline.telemetry.value.backend)

        // Rapid reportGpuFrameDrawn ticks must throttle telemetry StateFlow updates (avoiding 60fps UI storms)
        pipeline.reportGpuFrameDrawn(1.2f)
        val firstSnapshot = pipeline.telemetry.value
        pipeline.reportGpuFrameDrawn(4.8f)
        assertEquals(firstSnapshot, pipeline.telemetry.value)

        // OES active & failed tracking
        val testVidUri = "file:///tmp/oes_test_60fps.mp4"
        assertFalse(pipeline.isOesActive(testVidUri))
        assertFalse(pipeline.isOesFailed(testVidUri))
        pipeline.markOesActive(testVidUri, true)
        assertTrue(pipeline.isOesActive(testVidUri))
        pipeline.markOesFailed(testVidUri)
        assertTrue(pipeline.isOesFailed(testVidUri))
        assertFalse(pipeline.isOesActive(testVidUri))

        // TimelineAudioPlayer async sync & clean shutdown never throw or block
        val repo = ProjectRepository(seedSampleProjects = true)
        val audioPlayer = com.example.engine.TimelineAudioPlayer(context)
        audioPlayer.syncAsync(repo.currentProject.value, isPlaying = false, currentTimeMs = 0L, globalSpeed = 1f)
        audioPlayer.syncAsync(repo.currentProject.value, isPlaying = true, currentTimeMs = 150L, globalSpeed = 1.25f)
        audioPlayer.shutdown()

        // Downscaled GIF scratch-bitmap path preserves exact dimensions & colors
        val gif4x4Bytes = byteArrayOf(
            0x47, 0x49, 0x46, 0x38, 0x39, 0x61,
            0x04, 0x00, 0x04, 0x00, 0x91.toByte(), 0x00, 0x00,
            0x00, 0x00, 0x00,
            0x00, 0xFF.toByte(), 0x00,
            0xFF.toByte(), 0x00, 0xFF.toByte(),
            0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(),
            // GCE Frame 0: 1cs (16ms = 60fps)
            0x21, 0xF9.toByte(), 0x04, 0x04, 0x01, 0x00, 0x00, 0x00,
            0x2C, 0x00, 0x00, 0x00, 0x00, 0x02, 0x00, 0x02, 0x00, 0x00,
            0x02, 0x02, 0x8C.toByte(), 0x53, 0x00,
            // GCE Frame 1: 1cs (16ms = 60fps)
            0x21, 0xF9.toByte(), 0x04, 0x04, 0x01, 0x00, 0x00, 0x00,
            0x2C, 0x00, 0x00, 0x00, 0x00, 0x02, 0x00, 0x02, 0x00, 0x00,
            0x02, 0x02, 0x94.toByte(), 0x55, 0x00,
            0x3B
        )
        val scaledSeq = com.example.engine.GifFrameDecoder.decodeSequence(gif4x4Bytes, maxEdgePx = 2)
        assertNotNull(scaledSeq)
        assertEquals(2, scaledSeq!!.width)
        assertEquals(2, scaledSeq.height)
        assertEquals(16L, scaledSeq.minFrameDelayMs)
        assertTrue(scaledSeq.maxFps >= 59f)
        assertEquals(2, scaledSeq.frames.size)
        pipeline.release()
    }

    @Test
    fun testSmoothPlaybackPipelineTrackOrderGifPriorityAndLiveRenderer() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        com.example.engine.GifFrameDecoder.clearCache()
        com.example.engine.gpu.GpuTexturePool.clearAll()

        val pipeline = com.example.engine.gpu.HardwareRenderPipeline()
        pipeline.markGlSurfaceState(true)

        // Even when TEXT_STICKER appears before MAIN_VIDEO in project.tracks, MAIN_VIDEO must stay bottom z-order for GL base pass
        val textTrack = com.example.model.Track(
            id = "t_text",
            name = "Overlay Text",
            type = com.example.model.TrackType.TEXT_STICKER,
            clips = listOf(
                com.example.model.ClipItem(
                    id = "c_text",
                    trackId = "t_text",
                    title = "Title",
                    type = com.example.model.ClipType.TEXT,
                    startTimeMs = 0L,
                    durationMs = 3000L
                )
            )
        )
        val mainTrack = com.example.model.Track(
            id = "t_main",
            name = "Main Video",
            type = com.example.model.TrackType.MAIN_VIDEO,
            clips = listOf(
                com.example.model.ClipItem(
                    id = "c_vid",
                    trackId = "t_main",
                    title = "Clip60fps.mp4",
                    type = com.example.model.ClipType.VIDEO_SAMPLE,
                    mediaUri = "file:///tmp/smooth_60.mp4",
                    startTimeMs = 0L,
                    durationMs = 3000L
                )
            )
        )
        val project = com.example.model.Project(
            id = "p_zorder",
            title = "ZOrder Test",
            tracks = listOf(textTrack, mainTrack)
        )

        val plan = pipeline.buildFramePlan(project, currentTimeMs = 500L)
        assertEquals(2, plan.layers.size)
        assertEquals("c_vid", plan.layers[0].clip.id)
        assertTrue(plan.layers[0].isRenderableByGlBasePass)
        assertEquals("c_text", plan.layers[1].clip.id)
        assertFalse(plan.layers[1].isRenderableByGlBasePass)

        // Verify live GpuTimelineRenderer submission with live time provider & GLTextureView idle guard
        var liveTime = 500L
        val renderer = com.example.engine.gpu.GpuTimelineRenderer(
            context = context,
            pipeline = pipeline,
            useProxiesProvider = { false },
            currentTimeMsProvider = { liveTime }
        )
        renderer.submitFramePlan(
            plan = plan,
            isPlaying = true,
            playbackSpeed = 1.0f,
            project = project,
            selectedClipId = "c_vid"
        )
        liveTime = 750L
        // Calling requestRenderIfIdle & onDrawFrame pre-surface must never throw
        val glView = com.example.engine.gpu.GLTextureView(context)
        glView.setContinuousRender(true)
        glView.requestRenderIfIdle()
        glView.setContinuousRender(false)
        renderer.onDrawFrame(null)
        renderer.releaseOnGlThread()

        // Verify GifFrameDecoder resident sequence takes priority over stale bucket cache
        val gif2Frames = byteArrayOf(
            0x47, 0x49, 0x46, 0x38, 0x39, 0x61,
            0x02, 0x00, 0x02, 0x00, 0x91.toByte(), 0x00, 0x00,
            0x00, 0x00, 0x00,
            0xFF.toByte(), 0x00, 0x00, // Index 1: RED
            0x00, 0x00, 0xFF.toByte(), // Index 2: BLUE
            0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(),
            // Frame 0: 3cs (30ms), RED
            0x21, 0xF9.toByte(), 0x04, 0x04, 0x03, 0x00, 0x00, 0x00,
            0x2C, 0x00, 0x00, 0x00, 0x00, 0x02, 0x00, 0x02, 0x00, 0x00,
            0x02, 0x02, 0x8C.toByte(), 0x53, 0x00,
            // Frame 1: 3cs (30ms), BLUE
            0x21, 0xF9.toByte(), 0x04, 0x04, 0x03, 0x00, 0x00, 0x00,
            0x2C, 0x00, 0x00, 0x00, 0x00, 0x02, 0x00, 0x02, 0x00, 0x00,
            0x02, 0x02, 0x94.toByte(), 0x55, 0x00,
            0x3B
        )
        val seq = com.example.engine.GifFrameDecoder.getOrDecodeSequence("file:///tmp/priority.gif", gif2Frames, 540)
        assertNotNull(seq)
        // Even if caller passes coarse bucket=0L, sourceTimeMs=35L must resolve Frame 1 (BLUE), not stale frame 0!
        val frameAt35 = com.example.engine.gpu.GpuTexturePool.getBestCachedPreviewFrame(
            uriString = "file:///tmp/priority.gif",
            timeBucketMs = 0L,
            maxEdgePx = 540,
            sourceTimeMs = 35L
        )
        assertNotNull(frameAt35)
        assertEquals(android.graphics.Color.BLUE, frameAt35!!.second.getPixel(0, 0))
        pipeline.release()
    }

    @Test
    fun testTimelineAudioPlayerGlitchFreePlaybackAndLifecycle() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val audioPlayer = com.example.engine.TimelineAudioPlayer(context)
        val testProject = com.example.model.Project(
            id = "proj_audio_test",
            title = "Audio Sync Test",
            tracks = listOf(
                com.example.model.Track(
                    id = "track_audio_1",
                    name = "Voice Track",
                    type = com.example.model.TrackType.AUDIO,
                    isMuted = false,
                    clips = listOf(
                        com.example.model.ClipItem(
                            id = "clip_vo_normal",
                            title = "Normal Voice",
                            type = com.example.model.ClipType.AUDIO,
                            mediaUri = "file:///tmp/sample_vo.wav",
                            startTimeMs = 0L,
                            durationMs = 5000L,
                            volume = 0.85f,
                            speed = 1.0f,
                            isReversed = false
                        ),
                        com.example.model.ClipItem(
                            id = "clip_vo_reversed",
                            title = "Reversed Voice",
                            type = com.example.model.ClipType.AUDIO,
                            mediaUri = "file:///tmp/sample_reverse.wav",
                            startTimeMs = 0L,
                            durationMs = 5000L,
                            volume = 1.0f,
                            speed = 1.0f,
                            isReversed = true
                        )
                    )
                ),
                com.example.model.Track(
                    id = "track_muted_audio",
                    name = "Muted Track",
                    type = com.example.model.TrackType.AUDIO,
                    isMuted = true,
                    clips = listOf(
                        com.example.model.ClipItem(
                            id = "clip_muted",
                            title = "Muted Clip",
                            type = com.example.model.ClipType.AUDIO,
                            mediaUri = "file:///tmp/sample_muted.wav",
                            startTimeMs = 0L,
                            durationMs = 5000L
                        )
                    )
                )
            )
        )

        // 1. Initial play tick (initializes players safely without throwing)
        audioPlayer.sync(testProject, isPlaying = true, currentTimeMs = 0L)

        // 2. Continuous playback ticks (steady-state forward playback; zero seek thrashing)
        for (t in listOf(90L, 180L, 270L, 360L, 450L)) {
            audioPlayer.sync(testProject, isPlaying = true, currentTimeMs = t)
        }

        // 3. User scrub / jump (discontinuous jump > 1400ms handled with cooldown)
        audioPlayer.sync(testProject, isPlaying = true, currentTimeMs = 3500L)

        // 4. Project loop back (playhead wraps around to start < 250ms)
        audioPlayer.sync(testProject, isPlaying = true, currentTimeMs = 50L)

        // 5. Paused playhead scrubbing (syncs position without starting playback)
        audioPlayer.sync(testProject, isPlaying = false, currentTimeMs = 800L)
        audioPlayer.sync(testProject, isPlaying = false, currentTimeMs = 1200L)

        // 6. Asynchronous batch sync and clean shutdown
        audioPlayer.syncAsync(testProject, isPlaying = true, currentTimeMs = 1500L)
        audioPlayer.releaseAll()
        audioPlayer.shutdown()
    }

    @Test
    fun testMoveLayersUpZOrderTrackReorderAndSerialization() {
        val repo = ProjectRepository()
        val mainTrack = com.example.model.Track(
            id = "track_main",
            name = "Main Video",
            type = com.example.model.TrackType.MAIN_VIDEO,
            clips = listOf(
                com.example.model.ClipItem(
                    id = "clip_bg",
                    trackId = "track_main",
                    title = "Background Video",
                    type = com.example.model.ClipType.VIDEO_SAMPLE,
                    startTimeMs = 0L,
                    durationMs = 5000L
                )
            )
        )
        val overlayTrack = com.example.model.Track(
            id = "track_overlay",
            name = "Overlay",
            type = com.example.model.TrackType.OVERLAY,
            clips = listOf(
                com.example.model.ClipItem(
                    id = "clip_overlay",
                    trackId = "track_overlay",
                    title = "Overlay Card",
                    type = com.example.model.ClipType.VIDEO_SAMPLE,
                    startTimeMs = 0L,
                    durationMs = 5000L
                )
            )
        )
        val textTrack = com.example.model.Track(
            id = "track_text",
            name = "Text & Stickers",
            type = com.example.model.TrackType.TEXT_STICKER,
            clips = listOf(
                com.example.model.ClipItem(
                    id = "clip_text_a",
                    trackId = "track_text",
                    title = "Title A",
                    type = com.example.model.ClipType.TEXT,
                    startTimeMs = 0L,
                    durationMs = 5000L
                ),
                com.example.model.ClipItem(
                    id = "clip_text_b",
                    trackId = "track_text",
                    title = "Sticker B",
                    type = com.example.model.ClipType.STICKER,
                    startTimeMs = 0L,
                    durationMs = 5000L
                )
            )
        )

        val initialProject = com.example.model.Project(
            id = "proj_layers_test",
            title = "Layer Reorder Project",
            tracks = listOf(mainTrack, overlayTrack, textTrack)
        )
        repo.createNewProject(initialProject)

        val vm = com.example.ui.EditorViewModel(repository = repo)
        val pipeline = com.example.engine.gpu.HardwareRenderPipeline()

        // Default render order: clip_bg -> clip_overlay -> clip_text_a -> clip_text_b
        val initialPlan = pipeline.buildFramePlan(repo.currentProject.value, 500L)
        assertEquals(
            listOf("clip_bg", "clip_overlay", "clip_text_a", "clip_text_b"),
            initialPlan.layers.map { it.clip.id }
        )

        // Move clip_overlay up over clip_text_a
        vm.selectClip("clip_overlay")
        vm.moveSelectedClipLayerUp()
        val afterFirstUp = pipeline.buildFramePlan(repo.currentProject.value, 500L)
        assertEquals(
            listOf("clip_bg", "clip_text_a", "clip_overlay", "clip_text_b"),
            afterFirstUp.layers.map { it.clip.id }
        )

        // Move clip_text_a (same-track overlap with clip_text_b) up all the way to the top
        assertTrue(repo.moveClipLayerUp("clip_text_a"))
        assertTrue(repo.moveClipLayerUp("clip_text_a"))
        val afterTextUp = pipeline.buildFramePlan(repo.currentProject.value, 500L)
        assertEquals(
            listOf("clip_bg", "clip_overlay", "clip_text_b", "clip_text_a"),
            afterTextUp.layers.map { it.clip.id }
        )

        // Already at top returns false and posts feedback
        vm.moveClipLayerUp("clip_text_a")
        assertFalse(repo.moveClipLayerUp("clip_text_a"))

        // Adding a new non-main clip places it above existing custom zOrder layers
        val extraText = com.example.model.ClipItem(
            id = "clip_text_c",
            trackId = "track_text",
            title = "Top Caption C",
            type = com.example.model.ClipType.TEXT,
            startTimeMs = 0L,
            durationMs = 5000L
        )
        repo.addClipToTrack("track_text", extraText)
        val afterAddPlan = pipeline.buildFramePlan(repo.currentProject.value, 500L)
        assertEquals("clip_text_c", afterAddPlan.layers.last().clip.id)

        // Move clip_text_c down one layer
        assertTrue(repo.moveClipLayerDown("clip_text_c"))
        val afterDownPlan = pipeline.buildFramePlan(repo.currentProject.value, 500L)
        assertEquals("clip_text_a", afterDownPlan.layers.last().clip.id)

        // JSON codec round-trip preserves zOrder
        val encodedJson = com.example.data.local.ProjectJsonCodec.encode(repo.currentProject.value)
        val decodedProject = com.example.data.local.ProjectJsonCodec.decode(encodedJson)
        assertNotNull(decodedProject)
        val decodedC = decodedProject!!.findClip("clip_text_c")!!
        val currentC = repo.currentProject.value.findClip("clip_text_c")!!
        assertEquals(currentC.zOrder, decodedC.zOrder)

        // Timeline track reordering: move track_text up -> swaps with track_overlay
        assertTrue(repo.moveTrackUp("track_text"))
        assertEquals(
            listOf("track_main", "track_text", "track_overlay"),
            repo.currentProject.value.tracks.map { it.id }
        )
        assertTrue(repo.moveTrackDown("track_text"))
        assertEquals(
            listOf("track_main", "track_overlay", "track_text"),
            repo.currentProject.value.tracks.map { it.id }
        )

        // Undo track move restores order
        assertTrue(repo.undo() != null)
        assertEquals(
            listOf("track_main", "track_text", "track_overlay"),
            repo.currentProject.value.tracks.map { it.id }
        )
        assertTrue(repo.redo() != null)
        assertEquals(
            listOf("track_main", "track_overlay", "track_text"),
            repo.currentProject.value.tracks.map { it.id }
        )

        pipeline.release()
    }

    @Test
    fun testMoveTransformValuesSkewPerspectiveZAndSerialization() {
        val repo = ProjectRepository()
        val clip = com.example.model.ClipItem(
            id = "transform_pad_clip",
            trackId = "",
            title = "SubjectCutout.png",
            type = com.example.model.ClipType.VIDEO_SAMPLE,
            startTimeMs = 0L,
            durationMs = 4000L
        )
        repo.createNewProject(
            com.example.model.Project(
                id = "proj_transform",
                title = "Transform Test",
                tracks = listOf(
                    com.example.model.Track(
                        id = "track_main",
                        name = "Main Track",
                        type = com.example.model.TrackType.MAIN_VIDEO,
                        clips = listOf(clip.copy(trackId = "track_main"))
                    )
                )
            )
        )

        val vm = com.example.ui.EditorViewModel(repository = repo)
        vm.selectClip("transform_pad_clip")
        vm.setToolTab(com.example.ui.EditorToolTab.TRANSFORM)
        assertEquals(com.example.ui.EditorToolTab.TRANSFORM, vm.activeToolTab.value)

        // Move (X, Y, Z) + perspective scale helper
        vm.seek(0L)
        vm.setMovePosition(125f, -64f, 180f)
        val afterMove = repo.currentProject.value.findClip("transform_pad_clip")!!
        assertEquals(125f, afterMove.baseTransform.positionX, 0.01f)
        assertEquals(-64f, afterMove.baseTransform.positionY, 0.01f)
        assertEquals(180f, afterMove.baseTransform.positionZ, 0.01f)
        assertTrue(KeyframeEvaluator.perspectiveScaleForZ(180f) > 1.15f)
        assertTrue(KeyframeEvaluator.perspectiveScaleForZ(-180f) < 0.9f)

        // Rotation + non-uniform Scale X/Y + Skew X/Y
        vm.setRotationValue(-32.5f)
        vm.setScaleValues(1.75f, 0.85f)
        vm.setSkewValues(22f, -14f)

        val eval = KeyframeEvaluator.evaluateClipTransform(
            repo.currentProject.value.findClip("transform_pad_clip")!!,
            0L
        )
        assertEquals(-32.5f, eval.rotation, 0.01f)
        assertEquals(1.75f, eval.scaleX, 0.01f)
        assertEquals(0.85f, eval.scaleY, 0.01f)
        assertEquals(22f, eval.skewX, 0.01f)
        assertEquals(-14f, eval.skewY, 0.01f)

        // Toggle keyframes for all 4 TransformPadModes at t = 0 and interpolate at t = 2000ms
        vm.toggleTransformPadKeyframe(com.example.ui.components.TransformPadMode.MOVE)
        vm.toggleTransformPadKeyframe(com.example.ui.components.TransformPadMode.ROTATE)
        vm.toggleTransformPadKeyframe(com.example.ui.components.TransformPadMode.SCALE)
        vm.toggleTransformPadKeyframe(com.example.ui.components.TransformPadMode.SKEW)

        vm.seek(2000L)
        vm.setMovePosition(25f, 36f, 0f)
        vm.setRotationValue(32.5f)
        vm.setScaleValues(1.25f, 1.35f)
        vm.setSkewValues(-10f, 6f)

        val midEval = KeyframeEvaluator.evaluateClipTransform(
            repo.currentProject.value.findClip("transform_pad_clip")!!,
            1000L
        )
        assertEquals(75f, midEval.positionX, 2f)
        assertEquals(-14f, midEval.positionY, 2f)
        assertEquals(90f, midEval.positionZ, 2f)
        assertEquals(0f, midEval.rotation, 2f)
        assertEquals(1.50f, midEval.scaleX, 0.05f)
        assertEquals(1.10f, midEval.scaleY, 0.05f)
        assertEquals(6f, midEval.skewX, 1.5f)
        assertEquals(-4f, midEval.skewY, 1.5f)

        // JSON codec round-trip preserves positionZ, scaleX, scaleY, skewX, skewY
        val json = com.example.data.local.ProjectJsonCodec.encode(repo.currentProject.value)
        val decoded = com.example.data.local.ProjectJsonCodec.decode(json)!!
        val decodedClip = decoded.findClip("transform_pad_clip")!!
        val decodedMid = KeyframeEvaluator.evaluateClipTransform(decodedClip, 1000L)
        assertEquals(midEval.positionZ, decodedMid.positionZ, 0.01f)
        assertEquals(midEval.scaleX, decodedMid.scaleX, 0.01f)
        assertEquals(midEval.scaleY, decodedMid.scaleY, 0.01f)
        assertEquals(midEval.skewX, decodedMid.skewX, 0.01f)
        assertEquals(midEval.skewY, decodedMid.skewY, 0.01f)

        // Reset modes at t = 2000ms
        vm.resetTransformPadMode(com.example.ui.components.TransformPadMode.SKEW)
        vm.resetTransformPadMode(com.example.ui.components.TransformPadMode.SCALE)
        val afterReset = KeyframeEvaluator.evaluateClipTransform(
            repo.currentProject.value.findClip("transform_pad_clip")!!,
            2000L
        )
        assertEquals(0f, afterReset.skewX, 0.01f)
        assertEquals(0f, afterReset.skewY, 0.01f)
        assertEquals(1.0f, afterReset.scaleX, 0.01f)
        assertEquals(1.0f, afterReset.scaleY, 0.01f)
    }

    @Test
    fun testRapidLayerDragAtomicDeltasLiveGlSyncAndPanMapping() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = ProjectRepository()
        val clip = com.example.model.ClipItem(
            id = "drag_clip",
            trackId = "t_main",
            title = "Layer",
            type = com.example.model.ClipType.VIDEO_SAMPLE,
            startTimeMs = 0L,
            durationMs = 4000L
        )
        val nullRig = com.example.model.ClipItem(
            id = "parent_null",
            trackId = "t_null",
            title = "Parent Null",
            type = com.example.model.ClipType.NULL_OBJECT,
            startTimeMs = 0L,
            durationMs = 4000L,
            baseTransform = com.example.model.TransformState(rotation = 90f, scaleX = 2.0f, scaleY = 1.0f),
            nullConfig = com.example.model.NullConfig()
        )
        val cameraClip = com.example.model.ClipItem(
            id = "cam_rig",
            trackId = "t_null",
            title = "Camera",
            type = com.example.model.ClipType.CAMERA,
            startTimeMs = 0L,
            durationMs = 4000L,
            cameraConfig = com.example.model.CameraConfig(zoom = 2.0f, rollDegrees = 90f, isActive = true)
        )
        val childClip = clip.copy(id = "child_clip", parentClipId = "parent_null")
        repo.createNewProject(
            com.example.model.Project(
                id = "drag_proj",
                title = "Drag Sync",
                tracks = listOf(
                    com.example.model.Track(
                        id = "t_main",
                        name = "Main Track",
                        type = com.example.model.TrackType.MAIN_VIDEO,
                        clips = listOf(clip, childClip)
                    ),
                    com.example.model.Track(
                        id = "t_null",
                        name = "Rig Track",
                        type = com.example.model.TrackType.OVERLAY,
                        clips = listOf(nullRig, cameraClip)
                    )
                )
            )
        )

        val vm = com.example.ui.EditorViewModel(repository = repo)
        vm.selectClip("drag_clip")
        vm.seek(0L)

        // 1. Rapid sequential atomic deltas (simulating multiple pointer events within one frame)
        repeat(25) {
            vm.adjustMoveDelta(4.5f, -3.0f, 2.0f)
            vm.adjustRotationDelta(3.0f)
            vm.adjustScaleFactor(1.02f, 1.01f, linked = false)
            vm.adjustSkewDelta(0.8f, -0.4f)
        }
        val evalAfterBase = KeyframeEvaluator.evaluateClipTransform(
            repo.currentProject.value.findClip("drag_clip")!!,
            0L
        )
        assertEquals(112.5f, evalAfterBase.positionX, 0.05f)
        assertEquals(-75.0f, evalAfterBase.positionY, 0.05f)
        assertEquals(50.0f, evalAfterBase.positionZ, 0.05f)
        assertEquals(75.0f, evalAfterBase.rotation, 0.05f)
        assertEquals(Math.pow(1.02, 25.0).toFloat(), evalAfterBase.scaleX, 0.01f)
        assertEquals(Math.pow(1.01, 25.0).toFloat(), evalAfterBase.scaleY, 0.01f)
        assertEquals(20.0f, evalAfterBase.skewX, 0.05f)
        assertEquals(-10.0f, evalAfterBase.skewY, 0.05f)

        // Also verify atomic deltas when keyframes are active at the playhead
        vm.toggleTransformPadKeyframe(com.example.ui.components.TransformPadMode.MOVE)
        vm.toggleTransformPadKeyframe(com.example.ui.components.TransformPadMode.ROTATE)
        vm.seek(1000L)
        repeat(10) {
            vm.adjustMoveDelta(-2.0f, 5.0f, null)
            vm.adjustRotationDelta(-1.5f)
        }
        val evalAt1s = KeyframeEvaluator.evaluateClipTransform(
            repo.currentProject.value.findClip("drag_clip")!!,
            1000L
        )
        assertEquals(92.5f, evalAt1s.positionX, 0.1f)
        assertEquals(-25.0f, evalAt1s.positionY, 0.1f)
        assertEquals(60.0f, evalAt1s.rotation, 0.1f)

        // 2. Verify paused GpuTimelineRenderer live scene submission & base-pass gating
        val pipeline = com.example.engine.gpu.HardwareRenderPipeline()
        val renderer = com.example.engine.gpu.GpuTimelineRenderer(
            context = context,
            pipeline = pipeline,
            useProxiesProvider = { false },
            currentTimeMsProvider = { 1000L }
        )
        renderer.submitLiveScene(
            project = repo.currentProject.value,
            selectedClipId = "drag_clip",
            isPlaying = false,
            renderGlBasePass = false
        )
        renderer.onDrawFrame(null)
        renderer.submitLiveScene(
            project = repo.currentProject.value,
            selectedClipId = "drag_clip",
            isPlaying = false,
            renderGlBasePass = true
        )
        renderer.onDrawFrame(null)
        renderer.releaseOnGlThread()

        // 3. Verify inverse screen-to-local pan mapping compensates for camera zoom/roll + parent Null rig
        // Camera zoom = 2, roll = +90deg: viewport (40, 0) -> after invZoom (20, 0) -> after rot(+90deg): (0, 20).
        // Parent Null rot = +90deg, scaleX = 2, scaleY = 1: unrotate(-90deg) -> (20, 0) -> div scale (2, 1) -> (10, 0).
        val (localDx, localDy) = com.example.ui.components.mapViewportPanToClipLocalDelta(
            project = repo.currentProject.value,
            clipId = "child_clip",
            currentTimeMs = 0L,
            panX = 40f,
            panY = 0f
        )
        assertEquals(10.0f, localDx, 0.05f)
        assertEquals(0.0f, localDy, 0.05f)
    }

    @Test
    fun testVideoLibraryAdminKeyAndModels() {
        val validKey = "84yo9&j@e+n(s0d7u6mfrQ2lzh)ai3bct-gwkx5pb$#_1"
        assertTrue(com.example.data.VideoLibraryAdminManager.verifyAdminKey(validKey))
        assertFalse(com.example.data.VideoLibraryAdminManager.verifyAdminKey(""))
        assertFalse(com.example.data.VideoLibraryAdminManager.verifyAdminKey("wrong_admin_key"))

        val clip = com.example.model.VideoLibraryClip(
            id = "clip_123",
            title = "Cyberpunk VFX Overlay",
            description = "Neon light leak overlay for transitions",
            category = com.example.model.VideoLibraryCategory.VFX.label,
            videoUrl = "https://example.com/assets/neon.mp4",
            sourceKind = com.example.model.VideoLibraryClip.SOURCE_KIND_URL,
            fileSizeBytes = 5000000L,
            durationMs = 6000L,
            mimeType = "video/mp4"
        )
        val createMap = clip.toCreateMap("admin_uid_1")
        assertEquals("Cyberpunk VFX Overlay", createMap["title"])
        assertEquals("VFX & Overlays", createMap["category"])
        assertEquals("public", createMap["visibility"])
        assertEquals("admin_uid_1", createMap["uploadedByUid"])

        val editMap = com.example.model.VideoLibraryClip.toEditMetadataMap(
            title = "Updated Title",
            description = "New description",
            category = "Cinematic"
        )
        assertEquals("Updated Title", editMap["title"])
        assertEquals("New description", editMap["description"])
        assertEquals("Cinematic", editMap["category"])
        assertNotNull(editMap["updatedAt"])

        val safeId = com.example.data.VideoLibraryDownloadStore.sanitizeClipId("clip/bad#name!123")
        assertTrue(safeId.matches(Regex("^[a-zA-Z0-9_\\-]+$")))
    }
}




