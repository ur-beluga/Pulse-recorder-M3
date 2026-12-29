package com.pulse.recorder.audio

import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.PlaybackParams
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

/**
 * Dual-player manager: main Library player (with variable speed & 60fps progress)
 * plus a dedicated Trim preview player.
 */
class AudioPlayerEngine {

    data class PlaybackState(
        val loadedClipId: String? = null,
        val isPlaying: Boolean = false,
        val currentSec: Double = 0.0,
        val durationSec: Double = 0.0
    )

    data class TrimPreviewState(
        val isPlaying: Boolean = false,
        val currentSec: Double = 0.0
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _playback = MutableStateFlow(PlaybackState())
    val playback: StateFlow<PlaybackState> = _playback.asStateFlow()

    private val _trimPreview = MutableStateFlow(TrimPreviewState())
    val trimPreview: StateFlow<TrimPreviewState> = _trimPreview.asStateFlow()

    private var mediaPlayer: MediaPlayer? = null
    private var playbackSpeed: Float = 1.0f
    private var pollJob: Job? = null

    private var trimPlayer: MediaPlayer? = null
    private var trimPollJob: Job? = null

    private fun buildAudioAttributes(): AudioAttributes =
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()

    fun loadClip(clipId: String, file: File, fallbackDurationSec: Double): Boolean {
        if (_playback.value.loadedClipId == clipId && mediaPlayer != null) return true
        releaseMainPlayer()
        if (!file.exists()) return false

        return try {
            val mp = MediaPlayer().apply {
                setAudioAttributes(buildAudioAttributes())
                setDataSource(file.absolutePath)
                prepare()
                setOnCompletionListener {
                    stopPolling()
                    _playback.value = _playback.value.copy(
                        isPlaying = false,
                        currentSec = _playback.value.durationSec
                    )
                }
            }
            mediaPlayer = mp
            val dur = if (mp.duration > 0) mp.duration / 1000.0 else fallbackDurationSec
            _playback.value = PlaybackState(
                loadedClipId = clipId,
                isPlaying = false,
                currentSec = 0.0,
                durationSec = dur
            )
            true
        } catch (_: Throwable) {
            releaseMainPlayer()
            false
        }
    }

    fun playOrToggle(clipId: String, file: File, fallbackDurationSec: Double) {
        if (_playback.value.loadedClipId != clipId) {
            if (!loadClip(clipId, file, fallbackDurationSec)) return
        }
        val mp = mediaPlayer ?: return
        if (mp.isPlaying) {
            pause()
        } else {
            // Restart from 0 if at end
            if (mp.duration > 0 && mp.currentPosition >= mp.duration - 60) {
                mp.seekTo(0)
            }
            applySpeedToPlayer(mp, playbackSpeed)
            mp.start()
            _playback.value = _playback.value.copy(isPlaying = true)
            startPolling()
        }
    }

    fun playLoaded() {
        val mp = mediaPlayer ?: return
        if (!mp.isPlaying) {
            applySpeedToPlayer(mp, playbackSpeed)
            mp.start()
            _playback.value = _playback.value.copy(isPlaying = true)
            startPolling()
        }
    }

    fun pause() {
        val mp = mediaPlayer
        if (mp != null && mp.isPlaying) {
            try { mp.pause() } catch (_: Throwable) {}
        }
        stopPolling()
        val curSec = try { (mp?.currentPosition ?: 0) / 1000.0 } catch (_: Throwable) { _playback.value.currentSec }
        _playback.value = _playback.value.copy(isPlaying = false, currentSec = curSec)
    }

    fun seekTo(clipId: String, file: File, fallbackDurationSec: Double, targetSec: Double) {
        if (_playback.value.loadedClipId != clipId) {
            if (!loadClip(clipId, file, fallbackDurationSec)) return
        }
        val mp = mediaPlayer ?: return
        val dur = _playback.value.durationSec.coerceAtLeast(0.1)
        val clamped = targetSec.coerceIn(0.0, dur)
        try {
            mp.seekTo((clamped * 1000.0).toInt())
        } catch (_: Throwable) {}
        _playback.value = _playback.value.copy(currentSec = clamped)
    }

    fun setSpeed(speed: Float) {
        playbackSpeed = speed
        val mp = mediaPlayer ?: return
        if (mp.isPlaying) {
            applySpeedToPlayer(mp, speed)
        }
    }

    fun clearIfLoaded(clipId: String) {
        if (_playback.value.loadedClipId == clipId) {
            releaseMainPlayer()
        }
    }

    private fun applySpeedToPlayer(mp: MediaPlayer, speed: Float) {
        try {
            val params = PlaybackParams().setSpeed(speed)
            mp.playbackParams = params
        } catch (_: Throwable) {}
    }

    private fun startPolling() {
        pollJob?.cancel()
        pollJob = scope.launch {
            while (isActive) {
                val mp = mediaPlayer
                if (mp == null || !mp.isPlaying) break
                val posSec = try { mp.currentPosition / 1000.0 } catch (_: Throwable) { break }
                _playback.value = _playback.value.copy(currentSec = posSec)
                delay(16L)
            }
        }
    }

    private fun stopPolling() {
        pollJob?.cancel()
        pollJob = null
    }

    fun releaseMainPlayer() {
        stopPolling()
        try {
            mediaPlayer?.stop()
        } catch (_: Throwable) {}
        try {
            mediaPlayer?.release()
        } catch (_: Throwable) {}
        mediaPlayer = null
        _playback.value = PlaybackState()
    }

    // ---- Trim preview player ----

    fun loadTrimPreview(file: File) {
        releaseTrimPreview()
        if (!file.exists()) return
        try {
            trimPlayer = MediaPlayer().apply {
                setAudioAttributes(buildAudioAttributes())
                setDataSource(file.absolutePath)
                prepare()
                setOnCompletionListener {
                    stopTrimPolling()
                    _trimPreview.value = TrimPreviewState(isPlaying = false, currentSec = 0.0)
                }
            }
            _trimPreview.value = TrimPreviewState(isPlaying = false, currentSec = 0.0)
        } catch (_: Throwable) {
            releaseTrimPreview()
        }
    }

    fun toggleTrimPreview(): Boolean {
        val tp = trimPlayer ?: return false
        return if (tp.isPlaying) {
            pauseTrimPreview()
            true
        } else {
            try {
                if (tp.duration > 0 && tp.currentPosition >= tp.duration - 60) {
                    tp.seekTo(0)
                }
                tp.start()
                _trimPreview.value = _trimPreview.value.copy(isPlaying = true)
                startTrimPolling()
                true
            } catch (_: Throwable) {
                false
            }
        }
    }

    fun pauseTrimPreview() {
        val tp = trimPlayer
        if (tp != null && tp.isPlaying) {
            try { tp.pause() } catch (_: Throwable) {}
        }
        stopTrimPolling()
        _trimPreview.value = _trimPreview.value.copy(isPlaying = false)
    }

    private fun startTrimPolling() {
        trimPollJob?.cancel()
        trimPollJob = scope.launch {
            while (isActive) {
                val tp = trimPlayer
                if (tp == null || !tp.isPlaying) break
                val posSec = try { tp.currentPosition / 1000.0 } catch (_: Throwable) { break }
                _trimPreview.value = TrimPreviewState(isPlaying = true, currentSec = posSec)
                delay(16L)
            }
        }
    }

    private fun stopTrimPolling() {
        trimPollJob?.cancel()
        trimPollJob = null
    }

    fun releaseTrimPreview() {
        stopTrimPolling()
        try { trimPlayer?.stop() } catch (_: Throwable) {}
        try { trimPlayer?.release() } catch (_: Throwable) {}
        trimPlayer = null
        _trimPreview.value = TrimPreviewState()
    }

    fun releaseAll() {
        releaseMainPlayer()
        releaseTrimPreview()
    }
}
