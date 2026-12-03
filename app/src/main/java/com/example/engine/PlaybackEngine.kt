package com.example.engine

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class PlaybackEngine(
    private val scope: CoroutineScope
) {
    private val _currentTimeMs = MutableStateFlow(0L)
    val currentTimeMs: StateFlow<Long> = _currentTimeMs.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _playbackSpeed = MutableStateFlow(1.0f)
    val playbackSpeed: StateFlow<Float> = _playbackSpeed.asStateFlow()

    private val _isLooping = MutableStateFlow(true)
    val isLooping: StateFlow<Boolean> = _isLooping.asStateFlow()

    private var durationMs = 10_000L
    private var targetTickFps = 60
    private var playbackJob: Job? = null

    fun setDuration(duration: Long) {
        durationMs = duration.coerceAtLeast(1000L)
        if (_currentTimeMs.value > durationMs) {
            _currentTimeMs.value = durationMs
        }
    }

    fun setTargetFps(fps: Int) {
        targetTickFps = fps.coerceIn(24, 120)
    }

    fun play() {
        if (_isPlaying.value) return
        _isPlaying.value = true
        startTicker()
    }

    fun pause() {
        _isPlaying.value = false
        playbackJob?.cancel()
        playbackJob = null
    }

    fun togglePlay() {
        if (_isPlaying.value) pause() else play()
    }

    fun seek(timeMs: Long) {
        _currentTimeMs.value = timeMs.coerceIn(0L, durationMs)
    }

    fun setPlaybackSpeed(speed: Float) {
        _playbackSpeed.value = speed.coerceIn(0.25f, 4.0f)
    }

    fun setLooping(loop: Boolean) {
        _isLooping.value = loop
    }

    fun stepFrame(forward: Boolean, fps: Int = 60) {
        pause()
        val effectiveFps = maxOf(fps, targetTickFps).coerceIn(1, 120)
        val frameDurationMs = (1000L / effectiveFps).coerceAtLeast(1L)
        val delta = if (forward) frameDurationMs else -frameDurationMs
        seek(_currentTimeMs.value + delta)
    }

    private fun startTicker() {
        playbackJob?.cancel()
        playbackJob = scope.launch(Dispatchers.Default) {
            var lastRealNs = System.nanoTime()
            var fractionalNs = 0.0

            while (_isPlaying.value) {
                val frameIntervalMs = (1000L / targetTickFps.coerceIn(24, 120)).coerceIn(8L, 16L)
                delay(frameIntervalMs)
                val nowNs = System.nanoTime()
                val elapsedNs = (nowNs - lastRealNs).coerceAtLeast(0L)
                lastRealNs = nowNs

                fractionalNs += elapsedNs.toDouble() * _playbackSpeed.value.toDouble()
                val scaledDeltaMs = (fractionalNs / 1_000_000.0).toLong()
                if (scaledDeltaMs <= 0L) continue
                fractionalNs -= scaledDeltaMs * 1_000_000.0

                val nextTime = _currentTimeMs.value + scaledDeltaMs

                if (nextTime >= durationMs) {
                    if (_isLooping.value) {
                        _currentTimeMs.value = 0L
                    } else {
                        _currentTimeMs.value = durationMs
                        _isPlaying.value = false
                        break
                    }
                } else {
                    _currentTimeMs.value = nextTime
                }
            }
        }
    }

    fun release() {
        pause()
    }
}
