package com.example.engine

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.net.Uri
import android.os.Build
import android.util.Log
import com.example.data.DeviceMediaScanner
import com.example.model.ClipItem
import com.example.model.ClipType
import com.example.model.Project
import com.example.model.TrackType
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

private const val AUDIO_PLAYER_TAG = "TimelineAudioPlayer"

/**
 * Synchronizes active timeline audio / voice-over clips with the editor's playhead.
 * Eliminates seek-thrashing, pops, audio clicks, and audio buffer latency distortion.
 */
class TimelineAudioPlayer(context: Context) {

    private val appContext = context.applicationContext ?: context

    private data class PlayerEntry(
        val mediaUri: String,
        val player: MediaPlayer,
        val durationMs: Long,
        var lastSpeed: Float,
        var lastPreservePitch: Boolean,
        var lastVolume: Float,
        var lastEstimatedSourceMs: Long = 0L,
        var lastWallClockNano: Long = 0L,
        var lastHardSeekWallMs: Long = 0L,
        var isSeeking: Boolean = false,
        var completed: Boolean = false
    )

    private data class SyncRequest(
        val project: Project,
        val isPlaying: Boolean,
        val currentTimeMs: Long,
        val globalSpeed: Float
    )

    private val activePlayers = mutableMapOf<String, PlayerEntry>()
    private val playerLock = Any()
    private val pendingSync = java.util.concurrent.atomic.AtomicReference<SyncRequest?>(null)
    private val syncExecutor = java.util.concurrent.Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "NovaCut-AudioSync").apply { isDaemon = true }
    }
    @Volatile
    private var isShutdown = false

    fun syncAsync(
        project: Project,
        isPlaying: Boolean,
        currentTimeMs: Long,
        globalSpeed: Float = 1.0f
    ) {
        if (isShutdown) return
        val wasEmpty = pendingSync.getAndSet(
            SyncRequest(project, isPlaying, currentTimeMs, globalSpeed)
        ) == null
        if (wasEmpty) {
            runCatching {
                syncExecutor.execute {
                    while (!isShutdown) {
                        val req = pendingSync.getAndSet(null) ?: break
                        sync(
                            project = req.project,
                            isPlaying = req.isPlaying,
                            currentTimeMs = req.currentTimeMs,
                            globalSpeed = req.globalSpeed
                        )
                    }
                }
            }
        }
    }

    fun sync(
        project: Project,
        isPlaying: Boolean,
        currentTimeMs: Long,
        globalSpeed: Float = 1.0f
    ) {
        synchronized(playerLock) {
            val activeClips = project.tracks
                .filter { !it.isMuted && (it.type == TrackType.AUDIO || it.isVisible) }
                .flatMap { it.clips }
                .filter { clip ->
                    val uri = clip.mediaUri
                    !uri.isNullOrBlank() &&
                        !clip.isReversed &&
                        clip.volume > 0.001f &&
                        currentTimeMs in clip.startTimeMs until clip.endTimeMs &&
                        (clip.type == ClipType.AUDIO ||
                            (clip.type == ClipType.VIDEO_SAMPLE && hasPlayableAudioTrack(uri)))
                }

            val activeMap = activeClips.associateBy { it.id }

            // Release any clips no longer under the playhead or whose URI changed
            val staleIds = activePlayers.keys.filter { id ->
                val currentClip = activeMap[id]
                currentClip == null || currentClip.mediaUri != activePlayers[id]?.mediaUri
            }
            staleIds.forEach { id ->
                releaseEntry(activePlayers.remove(id))
            }

            for (clip in activeClips) {
                val uriString = clip.mediaUri ?: continue
                val desiredSourceMs = KeyframeEvaluator.mapTimelineToSourceTimeMs(clip, currentTimeMs)
                val targetSpeed = (clip.speed * globalSpeed).coerceIn(0.25f, 4.0f)
                val targetVolume = clip.volume.coerceIn(0f, 1f)

                val existing = activePlayers[clip.id]
                if (existing == null) {
                    val created = createPreparedPlayer(
                        uriString = uriString,
                        initialSeekMs = desiredSourceMs,
                        speed = targetSpeed,
                        preservePitch = clip.preserveAudioPitch,
                        volume = targetVolume,
                        isPlaying = isPlaying
                    )
                    if (created != null) {
                        activePlayers[clip.id] = created
                    }
                } else {
                    if (!isPlaying) {
                        // Paused state: pause playback and synchronize seek position when scrubbed
                        if (existing.player.isPlaying) {
                            runCatching { existing.player.pause() }
                        }
                        val scrubDelta = abs(existing.lastEstimatedSourceMs - desiredSourceMs)
                        if (scrubDelta > 80L && !existing.isSeeking) {
                            existing.isSeeking = true
                            existing.lastEstimatedSourceMs = desiredSourceMs
                            existing.completed = false
                            val targetSeek = desiredSourceMs.coerceIn(0L, (existing.durationMs - 30L).coerceAtLeast(0L))
                            existing.player.setOnSeekCompleteListener {
                                existing.isSeeking = false
                            }
                            runCatching {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                    existing.player.seekTo(targetSeek, MediaPlayer.SEEK_CLOSEST)
                                } else {
                                    existing.player.seekTo(targetSeek.toInt())
                                }
                            }.onFailure {
                                existing.isSeeking = false
                            }
                        }
                    } else {
                        updateExistingPlayer(
                            entry = existing,
                            desiredSourceMs = desiredSourceMs,
                            speed = targetSpeed,
                            preservePitch = clip.preserveAudioPitch,
                            volume = targetVolume
                        )
                    }
                }
            }
        }
    }

    private fun createPreparedPlayer(
        uriString: String,
        initialSeekMs: Long,
        speed: Float,
        preservePitch: Boolean,
        volume: Float,
        isPlaying: Boolean
    ): PlayerEntry? {
        val player = MediaPlayer()
        return try {
            player.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            val parsed = Uri.parse(uriString)
            val directPath = when {
                parsed.scheme == "file" && !parsed.path.isNullOrBlank() -> parsed.path
                parsed.scheme == null && uriString.startsWith("/") -> uriString
                else -> null
            }
            if (directPath != null) {
                val file = File(directPath)
                if (!file.exists() || file.length() <= 44L) {
                    player.release()
                    return null
                }
                player.setDataSource(file.absolutePath)
            } else {
                player.setDataSource(appContext, parsed)
            }
            player.prepare()
            val mediaDuration = player.duration.takeIf { it > 0 }?.toLong() ?: 1000L
            val clampedSeek = initialSeekMs.coerceIn(0L, (mediaDuration - 30L).coerceAtLeast(0L))

            player.setVolume(volume, volume)
            applySpeedParams(player, speed, preservePitch)

            val nowNano = System.nanoTime()
            val nowWallMs = System.currentTimeMillis()

            val entry = PlayerEntry(
                mediaUri = uriString,
                player = player,
                durationMs = mediaDuration,
                lastSpeed = speed,
                lastPreservePitch = preservePitch,
                lastVolume = volume,
                lastEstimatedSourceMs = clampedSeek,
                lastWallClockNano = nowNano,
                lastHardSeekWallMs = nowWallMs,
                isSeeking = false,
                completed = false
            )

            player.setOnCompletionListener {
                entry.completed = true
            }
            player.setOnErrorListener { _, what, extra ->
                Log.w(AUDIO_PLAYER_TAG, "MediaPlayer error on $uriString: what=$what extra=$extra")
                entry.completed = true
                true
            }

            if (clampedSeek > 60L) {
                entry.isSeeking = true
                player.setOnSeekCompleteListener {
                    entry.isSeeking = false
                    entry.lastWallClockNano = System.nanoTime()
                    entry.lastEstimatedSourceMs = clampedSeek
                    if (isPlaying && !entry.completed) {
                        runCatching { player.start() }
                    }
                }
                runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        player.seekTo(clampedSeek, MediaPlayer.SEEK_CLOSEST)
                    } else {
                        player.seekTo(clampedSeek.toInt())
                    }
                }.onFailure {
                    entry.isSeeking = false
                    if (isPlaying) {
                        runCatching { player.start() }
                    }
                }
            } else {
                // Near start (<= 60ms): start cleanly without any seek flush pop
                if (isPlaying) {
                    player.start()
                }
            }
            entry
        } catch (e: Exception) {
            Log.w(AUDIO_PLAYER_TAG, "Unable to play audio clip $uriString: ${e.message}")
            runCatching { player.release() }
            null
        }
    }

    private fun updateExistingPlayer(
        entry: PlayerEntry,
        desiredSourceMs: Long,
        speed: Float,
        preservePitch: Boolean,
        volume: Float
    ) {
        runCatching {
            // 1. Dynamic volume updates (smooth keyframing or slider edits)
            if (abs(entry.lastVolume - volume) > 0.01f) {
                entry.player.setVolume(volume, volume)
                entry.lastVolume = volume
            }

            // 2. Playback speed & pitch changes
            if (abs(entry.lastSpeed - speed) > 0.02f || entry.lastPreservePitch != preservePitch) {
                applySpeedParams(entry.player, speed, preservePitch)
                entry.lastSpeed = speed
                entry.lastPreservePitch = preservePitch
            }

            // 3. Clip duration boundary
            if (desiredSourceMs >= entry.durationMs) {
                if (entry.player.isPlaying) {
                    runCatching { entry.player.pause() }
                }
                return
            }

            val nowNano = System.nanoTime()
            val nowWallMs = System.currentTimeMillis()

            // Calculate expected source time based on wall-clock progression since last baseline
            val elapsedWallMs = ((nowNano - entry.lastWallClockNano).coerceAtLeast(0L) / 1_000_000.0 * entry.lastSpeed).toLong()
            val expectedSourceMs = entry.lastEstimatedSourceMs + elapsedWallMs

            val jumpDelta = abs(desiredSourceMs - expectedSourceMs)
            val loopedBack = desiredSourceMs < 250L && entry.lastEstimatedSourceMs > 1000L
            val backwardJump = desiredSourceMs < (entry.lastEstimatedSourceMs - 500L)
            val forwardJump = jumpDelta > 1400L

            val isDiscontinuousJump = loopedBack || backwardJump || forwardJump
            val cooldownElapsed = (nowWallMs - entry.lastHardSeekWallMs) > 650L

            if (isDiscontinuousJump && cooldownElapsed && !entry.isSeeking) {
                // Genuine user scrub, jump, or project loopback: perform a clean, single seek
                entry.isSeeking = true
                entry.lastHardSeekWallMs = nowWallMs
                entry.lastEstimatedSourceMs = desiredSourceMs
                entry.lastWallClockNano = nowNano
                entry.completed = false

                entry.player.setOnSeekCompleteListener {
                    entry.isSeeking = false
                    entry.lastWallClockNano = System.nanoTime()
                    entry.lastEstimatedSourceMs = desiredSourceMs
                    if (!entry.completed) {
                        runCatching { entry.player.start() }
                    }
                }

                val targetSeek = desiredSourceMs.coerceIn(0L, (entry.durationMs - 30L).coerceAtLeast(0L))
                runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        entry.player.seekTo(targetSeek, MediaPlayer.SEEK_CLOSEST)
                    } else {
                        entry.player.seekTo(targetSeek.toInt())
                    }
                }.onFailure {
                    entry.isSeeking = false
                }
            } else if (!isDiscontinuousJump) {
                // Continuous, smooth forward playback:
                // Periodically realign wall-clock baseline to prevent cumulative drift over multi-minute sessions
                if (nowWallMs - entry.lastHardSeekWallMs > 1200L) {
                    entry.lastEstimatedSourceMs = desiredSourceMs
                    entry.lastWallClockNano = nowNano
                }

                // If the player was paused (e.g., resumed from pause), start it immediately
                if (!entry.completed && !entry.player.isPlaying && !entry.isSeeking) {
                    entry.player.start()
                    entry.lastWallClockNano = nowNano
                    entry.lastEstimatedSourceMs = desiredSourceMs
                }
            }
        }
    }

    private fun applySpeedParams(player: MediaPlayer, speed: Float, preservePitch: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            runCatching {
                val isStandardSpeed = abs(speed - 1.0f) < 0.02f
                if (isStandardSpeed && preservePitch) {
                    // Standard 1.0x playback: only set if player already had custom params
                    val currentParams = runCatching { player.playbackParams }.getOrNull()
                    if (currentParams != null && (currentParams.speed != 1.0f || currentParams.pitch != 1.0f)) {
                        player.playbackParams = PlaybackParams().apply {
                            this.speed = 1.0f
                            this.pitch = 1.0f
                        }
                    }
                } else {
                    player.playbackParams = PlaybackParams().apply {
                        this.speed = speed
                        this.pitch = if (preservePitch) 1.0f else speed
                    }
                }
            }
        }
    }

    private fun releaseEntry(entry: PlayerEntry?) {
        if (entry == null) return
        runCatching {
            entry.player.setOnSeekCompleteListener(null)
            entry.player.setOnCompletionListener(null)
            entry.player.setOnErrorListener(null)
            if (entry.player.isPlaying) {
                entry.player.pause()
            }
            entry.player.stop()
        }
        runCatching { entry.player.release() }
    }

    private val videoAudioPresenceCache = ConcurrentHashMap<String, Boolean>()

    private fun hasPlayableAudioTrack(uriString: String): Boolean {
        if (!DeviceMediaScanner.isVideoUri(appContext, uriString, isVideoHint = false)) {
            return false
        }
        videoAudioPresenceCache[uriString]?.let { return it }
        val extractor = MediaExtractor()
        val hasAudio = try {
            val parsed = Uri.parse(uriString)
            if (parsed.scheme == "file" && !parsed.path.isNullOrBlank()) {
                extractor.setDataSource(parsed.path!!)
            } else {
                extractor.setDataSource(appContext, parsed, null)
            }
            (0 until extractor.trackCount).any { idx ->
                extractor.getTrackFormat(idx)
                    .getString(MediaFormat.KEY_MIME)
                    ?.startsWith("audio/") == true
            }
        } catch (_: Exception) {
            false
        } finally {
            runCatching { extractor.release() }
        }
        if (videoAudioPresenceCache.size > 64) {
            videoAudioPresenceCache.clear()
        }
        videoAudioPresenceCache[uriString] = hasAudio
        return hasAudio
    }

    private fun releaseAllLocked() {
        activePlayers.values.forEach { releaseEntry(it) }
        activePlayers.clear()
    }

    fun releaseAll() {
        synchronized(playerLock) {
            releaseAllLocked()
        }
    }

    fun shutdown() {
        isShutdown = true
        pendingSync.set(null)
        runCatching {
            syncExecutor.execute { releaseAll() }
            syncExecutor.shutdown()
        }
        releaseAll()
    }
}
