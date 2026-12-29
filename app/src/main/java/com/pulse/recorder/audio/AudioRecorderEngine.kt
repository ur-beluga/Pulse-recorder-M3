package com.pulse.recorder.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.os.Process
import com.pulse.recorder.model.AudioSettings
import com.pulse.recorder.model.ClipFlag
import com.pulse.recorder.model.PendingDraft
import com.pulse.recorder.model.RecState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Native low-latency AudioRecord engine that streams 22.05 kHz 16-bit mono PCM
 * directly to a crash-safe WAV draft file on disk, applies hardware/DSP audio
 * effects live, and emits 20 Hz RMS amplitude + 38-bar waveform snapshots.
 */
class AudioRecorderEngine(
    private val draftDir: File,
    private val onPersistMeta: (PendingDraft) -> Unit
) {
    companion object {
        const val BAR_COUNT = 38
        private const val LIVE_SLOT_MS = 25L
        private const val PEAK_SLOT_MS = 50L
        private const val META_PERSIST_INTERVAL_MS = 2000L

        private fun idleBarValue(index: Int): Float {
            val centerFalloff = 1f - kotlin.math.abs((index.toFloat() / (BAR_COUNT - 1)) * 2f - 1f) * 0.55f
            return 0.12f * centerFalloff
        }

        private fun defaultIdleBars(): List<Float> = List(BAR_COUNT) { idx -> idleBarValue(idx) }
    }

    data class LiveTelemetry(
        val recState: RecState = RecState.IDLE,
        val elapsedMs: Long = 0L,
        val liveAmp: Float = 0.08f,
        val barLevels: List<Float> = defaultIdleBars(),
        val flags: List<ClipFlag> = emptyList()
    )

    data class FinishedRecording(
        val tempWavFile: File,
        val durationSec: Double,
        val startedAt: Long,
        val rawPeaks: List<Float>,
        val flags: List<ClipFlag>
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _telemetry = MutableStateFlow(LiveTelemetry())
    val telemetry: StateFlow<LiveTelemetry> = _telemetry.asStateFlow()

    private var audioRecord: AudioRecord? = null
    private var noiseSuppressor: NoiseSuppressor? = null
    private var echoCanceler: AcousticEchoCanceler? = null
    private var gainControl: AutomaticGainControl? = null
    private var recordJob: Job? = null

    private val isPaused = AtomicBoolean(false)
    private val isStopped = AtomicBoolean(true)

    @Volatile private var currentSessionId: String? = null
    @Volatile private var startedAtMs: Long = 0L
    @Volatile private var activeDraftFile: File? = null
    @Volatile private var totalPcmBytesWritten: Long = 0L
    @Volatile private var lastMetaPersistMs: Long = 0L

    private val rawPeaksLock = Any()
    private val rawPeaks = ArrayList<Float>()
    private val flagsList = ArrayList<ClipFlag>()
    private val slidingBars = FloatArray(BAR_COUNT) { idleBarValue(it) }

    @SuppressLint("MissingPermission")
    fun start(settings: AudioSettings): Result<Unit> {
        if (!isStopped.get()) return Result.failure(IllegalStateException("Already recording"))

        draftDir.mkdirs()
        val draftFile = File(draftDir, "active_draft.wav")
        if (draftFile.exists()) draftFile.delete()

        val minBuf = AudioRecord.getMinBufferSize(
            WavUtils.SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) {
            return Result.failure(IllegalStateException("Microphone buffer unavailable"))
        }
        val bufferSize = max(minBuf * 2, WavUtils.SAMPLE_RATE / 5 * 2) // >= 200ms buffer

        val recorder = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                WavUtils.SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSize
            ).let { candidate ->
                if (candidate.state == AudioRecord.STATE_INITIALIZED) candidate
                else {
                    candidate.release()
                    AudioRecord(
                        MediaRecorder.AudioSource.MIC,
                        WavUtils.SAMPLE_RATE,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        bufferSize
                    )
                }
            }
        } catch (t: Throwable) {
            return Result.failure(t)
        }

        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            return Result.failure(IllegalStateException("Could not initialize microphone"))
        }

        attachEffects(recorder.audioSessionId, settings)

        synchronized(rawPeaksLock) {
            rawPeaks.clear()
            flagsList.clear()
            for (i in 0 until BAR_COUNT) slidingBars[i] = idleBarValue(i)
        }

        currentSessionId = "rec-${System.currentTimeMillis()}"
        startedAtMs = System.currentTimeMillis()
        activeDraftFile = draftFile
        totalPcmBytesWritten = 0L
        lastMetaPersistMs = 0L
        isPaused.set(false)
        isStopped.set(false)

        try {
            recorder.startRecording()
        } catch (t: Throwable) {
            releaseAudioHardware()
            isStopped.set(true)
            return Result.failure(t)
        }

        audioRecord = recorder
        _telemetry.value = LiveTelemetry(
            recState = RecState.RECORDING,
            elapsedMs = 0L,
            liveAmp = 0.08f,
            barLevels = slidingBars.toList(),
            flags = emptyList()
        )
        persistMetaSnapshot()

        recordJob = scope.launch {
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
            runCaptureLoop(recorder, draftFile)
        }
        return Result.success(Unit)
    }

    private fun runCaptureLoop(recorder: AudioRecord, draftFile: File) {
        // Read in 25ms chunks (~40 Hz) for smooth live visualizer response while keeping 50ms peak slots
        val samplesPerRead = (WavUtils.SAMPLE_RATE * LIVE_SLOT_MS / 1000L).toInt() // 551 samples = 25ms
        val readShorts = ShortArray(samplesPerRead)
        val byteChunk = ByteArray(samplesPerRead * 2)

        try {
            BufferedOutputStream(FileOutputStream(draftFile), 16384).use { bos ->
                bos.write(WavUtils.buildHeader(0L, WavUtils.SAMPLE_RATE))
                bos.flush()

                var flushCounter = 0
                var peakSlotTick = 0
                var peakSlotAccum = 0f
                while (scope.isActive && !isStopped.get()) {
                    val read = recorder.read(readShorts, 0, readShorts.size)
                    if (read <= 0) {
                        if (read == AudioRecord.ERROR_DEAD_OBJECT) break
                        continue
                    }

                    if (isPaused.get()) {
                        // Drain hardware buffer while paused so resume is instant without stale audio
                        continue
                    }

                    var sumSq = 0.0
                    var bIdx = 0
                    for (i in 0 until read) {
                        val s = readShorts[i].toInt()
                        byteChunk[bIdx++] = (s and 0xFF).toByte()
                        byteChunk[bIdx++] = ((s shr 8) and 0xFF).toByte()
                        val norm = s / 32768.0
                        sumSq += norm * norm
                    }
                    bos.write(byteChunk, 0, read * 2)
                    totalPcmBytesWritten += read * 2L
                    flushCounter++
                    if (flushCounter >= 8) { // flush to disk every ~200ms for crash safety
                        bos.flush()
                        flushCounter = 0
                    }

                    val rms = sqrt(sumSq / read).toFloat()
                    val peakAmp = (rms * 4.6f).coerceIn(0.08f, 1.0f)
                    // Perceptual voice curve tuned for Android VOICE_RECOGNITION / MIC gain levels
                    val gated = ((rms - 0.004f) / 0.17f).coerceIn(0f, 1f)
                    val visualAmp = gated.pow(0.55f).coerceIn(0f, 1f)
                    val elapsedMs = (totalPcmBytesWritten * 1000L) / (WavUtils.SAMPLE_RATE * 2L)

                    peakSlotAccum = max(peakSlotAccum, peakAmp)
                    peakSlotTick++

                    val barSnapshot: List<Float>
                    val flagSnapshot: List<ClipFlag>
                    synchronized(rawPeaksLock) {
                        if (peakSlotTick >= 2) { // 50ms peak slot for saved waveform
                            rawPeaks.add(peakSlotAccum)
                            for (i in 0 until BAR_COUNT - 1) slidingBars[i] = slidingBars[i + 1]
                            slidingBars[BAR_COUNT - 1] = peakSlotAccum
                            peakSlotAccum = 0f
                            peakSlotTick = 0
                        }
                        barSnapshot = slidingBars.toList()
                        flagSnapshot = flagsList.toList()
                    }

                    _telemetry.value = LiveTelemetry(
                        recState = RecState.RECORDING,
                        elapsedMs = elapsedMs,
                        liveAmp = visualAmp,
                        barLevels = barSnapshot,
                        flags = flagSnapshot
                    )

                    if (elapsedMs - lastMetaPersistMs >= META_PERSIST_INTERVAL_MS) {
                        lastMetaPersistMs = elapsedMs
                        persistMetaSnapshot()
                    }
                }
                bos.flush()
            }
        } catch (_: Throwable) {
            // Draft bytes flushed so far remain safely on disk for recovery
        } finally {
            WavUtils.repairWavHeader(draftFile, WavUtils.SAMPLE_RATE)
        }
    }

    fun applySettingsLive(settings: AudioSettings): Boolean {
        return try {
            noiseSuppressor?.enabled = settings.noiseSuppression
            echoCanceler?.enabled = settings.echoCancellation
            gainControl?.enabled = settings.autoGainControl
            noiseSuppressor != null || echoCanceler != null || gainControl != null
        } catch (_: Throwable) {
            false
        }
    }

    fun pause() {
        if (isStopped.get() || isPaused.get()) return
        isPaused.set(true)
        val cur = _telemetry.value
        _telemetry.value = cur.copy(recState = RecState.PAUSED)
        persistMetaSnapshot()
    }

    fun resume() {
        if (isStopped.get() || !isPaused.get()) return
        isPaused.set(false)
        val cur = _telemetry.value
        _telemetry.value = cur.copy(recState = RecState.RECORDING)
    }

    fun addFlag(): ClipFlag? {
        if (isStopped.get()) return null
        val sec = _telemetry.value.elapsedMs / 1000.0
        val flag: ClipFlag
        val flagsSnapshot: List<ClipFlag>
        synchronized(rawPeaksLock) {
            flag = ClipFlag(sec = sec, label = "Flag ${flagsList.size + 1}")
            flagsList.add(flag)
            flagsSnapshot = flagsList.toList()
        }
        _telemetry.value = _telemetry.value.copy(flags = flagsSnapshot)
        persistMetaSnapshot()
        return flag
    }

    suspend fun stop(): FinishedRecording? {
        if (isStopped.getAndSet(true)) return null
        isPaused.set(false)
        try {
            audioRecord?.stop()
        } catch (_: Throwable) {}
        recordJob?.join()
        recordJob = null
        releaseAudioHardware()

        val draftFile = activeDraftFile
        val peaksCopy: List<Float>
        val flagsCopy: List<ClipFlag>
        synchronized(rawPeaksLock) {
            peaksCopy = rawPeaks.toList()
            flagsCopy = flagsList.toList()
            rawPeaks.clear()
            flagsList.clear()
            for (i in 0 until BAR_COUNT) slidingBars[i] = idleBarValue(i)
        }

        val elapsed = _telemetry.value.elapsedMs
        val started = startedAtMs
        activeDraftFile = null
        currentSessionId = null

        _telemetry.value = LiveTelemetry()

        if (draftFile == null || !draftFile.exists() || draftFile.length() <= WavUtils.HEADER_BYTES) {
            return null
        }

        val pcmBytes = WavUtils.repairWavHeader(draftFile, WavUtils.SAMPLE_RATE)
        if (pcmBytes <= 0L) return null
        val durSec = max(0.6, pcmBytes.toDouble() / (WavUtils.SAMPLE_RATE * 2.0))
            .coerceAtLeast(elapsed / 1000.0)

        return FinishedRecording(
            tempWavFile = draftFile,
            durationSec = durSec,
            startedAt = started,
            rawPeaks = peaksCopy,
            flags = flagsCopy
        )
    }

    suspend fun discard() {
        if (isStopped.getAndSet(true)) return
        isPaused.set(false)
        try {
            audioRecord?.stop()
        } catch (_: Throwable) {}
        recordJob?.join()
        recordJob = null
        releaseAudioHardware()

        activeDraftFile?.delete()
        activeDraftFile = null
        currentSessionId = null

        synchronized(rawPeaksLock) {
            rawPeaks.clear()
            flagsList.clear()
            for (i in 0 until BAR_COUNT) slidingBars[i] = idleBarValue(i)
        }
        _telemetry.value = LiveTelemetry()
    }

    private fun persistMetaSnapshot() {
        val sid = currentSessionId ?: return
        val file = activeDraftFile ?: return
        val peaksCopy: List<Float>
        val flagsCopy: List<ClipFlag>
        synchronized(rawPeaksLock) {
            // Downsample draft meta peaks if long so JSON stays tiny
            peaksCopy = if (rawPeaks.size > 400) WavUtils.makeWave(rawPeaks, 120) else rawPeaks.toList()
            flagsCopy = flagsList.toList()
        }
        onPersistMeta(
            PendingDraft(
                sessionId = sid,
                startedAt = startedAtMs,
                elapsedMs = _telemetry.value.elapsedMs,
                filePath = file.absolutePath,
                flags = flagsCopy,
                rawPeaks = peaksCopy
            )
        )
    }

    private fun attachEffects(sessionId: Int, settings: AudioSettings) {
        try {
            if (NoiseSuppressor.isAvailable()) {
                noiseSuppressor = NoiseSuppressor.create(sessionId)?.apply {
                    enabled = settings.noiseSuppression
                }
            }
        } catch (_: Throwable) {}
        try {
            if (AcousticEchoCanceler.isAvailable()) {
                echoCanceler = AcousticEchoCanceler.create(sessionId)?.apply {
                    enabled = settings.echoCancellation
                }
            }
        } catch (_: Throwable) {}
        try {
            if (AutomaticGainControl.isAvailable()) {
                gainControl = AutomaticGainControl.create(sessionId)?.apply {
                    enabled = settings.autoGainControl
                }
            }
        } catch (_: Throwable) {}
    }

    private fun releaseAudioHardware() {
        try { noiseSuppressor?.release() } catch (_: Throwable) {}
        try { echoCanceler?.release() } catch (_: Throwable) {}
        try { gainControl?.release() } catch (_: Throwable) {}
        noiseSuppressor = null
        echoCanceler = null
        gainControl = null
        try { audioRecord?.release() } catch (_: Throwable) {}
        audioRecord = null
    }

}
