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
            if (!isPlaying) {
                if (activePlayers.isNotEmpty()) {
                    releaseAllLocked()
                }
                return
            }

            val activeClips = project.tracks
                .filter { !it.isMuted && (it.type == TrackType.AUDIO || it.isVisible) }
                .flatMap { it.clips }
                .filter { clip ->
                    val uri = clip.mediaUri
                    !uri.isNullOrBlank() &&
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
                        volume = targetVolume
                    )
                    if (created != null) {
                        activePlayers[clip.id] = created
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

    private fun createPreparedPlayer(
        uriString: String,
        initialSeekMs: Long,
        speed: Float,
        preservePitch: Boolean,
        volume: Float
    ): PlayerEntry? {
        val player = MediaPlayer()
        return try {
            player.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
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
            if (clampedSeek > 0L) {
                player.seekTo(clampedSeek.toInt())
            }
            player.setVolume(volume, volume)
            applySpeedParams(player, speed, preservePitch)

            lateinit var entry: PlayerEntry
            entry = PlayerEntry(
                mediaUri = uriString,
                player = player,
                durationMs = mediaDuration,
                lastSpeed = speed,
                lastPreservePitch = preservePitch,
                lastVolume = volume
            )
            player.setOnCompletionListener {
                entry.completed = true
            }
            player.start()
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
            if (abs(entry.lastVolume - volume) > 0.01f) {
                entry.player.setVolume(volume, volume)
                entry.lastVolume = volume
            }
            if (abs(entry.lastSpeed - speed) > 0.02f || entry.lastPreservePitch != preservePitch) {
                applySpeedParams(entry.player, speed, preservePitch)
                entry.lastSpeed = speed
                entry.lastPreservePitch = preservePitch
            }

            if (desiredSourceMs >= entry.durationMs) return

            val currentPos = entry.player.currentPosition.toLong()
            val drift = abs(currentPos - desiredSourceMs)
            if (drift > 380L) {
                entry.completed = false
                entry.player.seekTo(desiredSourceMs.toInt())
                if (!entry.player.isPlaying) {
                    entry.player.start()
                }
            } else if (!entry.completed && !entry.player.isPlaying) {
                entry.player.start()
            }
        }
    }

    private fun applySpeedParams(player: MediaPlayer, speed: Float, preservePitch: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            runCatching {
                player.playbackParams = PlaybackParams().apply {
                    this.speed = speed
                    this.pitch = if (preservePitch) 1.0f else speed
                }
            }
        }
    }

    private fun releaseEntry(entry: PlayerEntry?) {
        if (entry == null) return
        runCatching {
            if (entry.player.isPlaying) {
                entry.player.stop()
            }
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
