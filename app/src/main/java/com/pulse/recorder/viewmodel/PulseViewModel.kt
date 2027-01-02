package com.pulse.recorder.viewmodel

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pulse.recorder.asr.TinyAsrManager
import com.pulse.recorder.audio.AudioPlayerEngine
import com.pulse.recorder.audio.AudioRecorderEngine
import com.pulse.recorder.audio.RecordingService
import com.pulse.recorder.audio.WavUtils
import com.pulse.recorder.data.PulseRepository
import com.pulse.recorder.model.AppTab
import com.pulse.recorder.model.AppUpdateInfo
import com.pulse.recorder.model.AsrDownloadState
import com.pulse.recorder.model.AsrLanguageOption
import com.pulse.recorder.model.AudioClip
import com.pulse.recorder.model.AudioSettings
import com.pulse.recorder.model.ClipFlag
import com.pulse.recorder.model.Formatters
import com.pulse.recorder.model.LibraryPlayStyle
import com.pulse.recorder.model.PendingDraft
import com.pulse.recorder.model.PulseTheme
import com.pulse.recorder.model.RecState
import com.pulse.recorder.model.RenameTarget
import com.pulse.recorder.model.SortOrder
import com.pulse.recorder.model.StudioWaveStyle
import com.pulse.recorder.model.ThemeMode
import com.pulse.recorder.model.TrimSession
import com.pulse.recorder.util.AppUpdateChecker
import com.pulse.recorder.util.DeviceFeedback
import com.pulse.recorder.util.UpdateCheckResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

data class SnackbarEvent(
    val id: Long = System.nanoTime(),
    val message: String,
    val actionLabel: String? = null,
    val durationMs: Long = 2600L,
    val onAction: (() -> Unit)? = null
)

data class PulseUiState(
    val activeTab: AppTab = AppTab.STUDIO,
    val theme: PulseTheme = PulseTheme.ROSE,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val waveStyle: StudioWaveStyle = StudioWaveStyle.LIQUID,
    val playStyle: LibraryPlayStyle = LibraryPlayStyle.BARS,
    val sortOrder: SortOrder = SortOrder.NEWEST,
    val audioSettings: AudioSettings = AudioSettings(),
    val recState: RecState = RecState.IDLE,
    val elapsedMs: Long = 0L,
    val liveAmp: Float = 0.08f,
    val liveBars: List<Float> = emptyList(),
    val liveFlags: List<ClipFlag> = emptyList(),
    val clips: List<AudioClip> = emptyList(),
    val expandedClipId: String? = null,
    val loadedClipId: String? = null,
    val isPlaying: Boolean = false,
    val currentPlaySec: Double = 0.0,
    val currentPlayDurSec: Double = 0.0,
    val speedIndex: Int = 0,
    val searchQuery: String = "",
    val selectMode: Boolean = false,
    val selectedIds: Set<String> = emptySet(),
    val pendingDraft: PendingDraft? = null,
    val showRecoverDialog: Boolean = false,
    val showSettingsDialog: Boolean = false,
    val showDiscardDialog: Boolean = false,
    val renameTarget: RenameTarget? = null,
    val trimSession: TrimSession? = null,
    val trimPreviewPlaying: Boolean = false,
    val trimPreviewSec: Double = 0.0,
    val isBusy: Boolean = false,
    val asrLanguageCode: String = "en",
    val asrLanguageName: String = "English",
    val asrLanguageReady: Boolean = false,
    val autoTranscribe: Boolean = false,
    val asrCatalog: List<AsrLanguageOption> = emptyList(),
    val asrCatalogLoading: Boolean = false,
    val asrDownload: AsrDownloadState? = null,
    val transcribingClipIds: Set<String> = emptySet(),
    val showAsrModelsDialog: Boolean = false,
    val appVersionName: String = "1.1.1",
    val availableUpdate: AppUpdateInfo? = null,
    val showUpdateDialog: Boolean = false,
    val isCheckingUpdate: Boolean = false
) {
    val playbackSpeed: Float
        get() = Formatters.PLAYBACK_SPEEDS[speedIndex % Formatters.PLAYBACK_SPEEDS.size]

    val visibleClips: List<AudioClip>
        get() {
            val q = searchQuery.trim().lowercase()
            val filtered = if (q.isEmpty()) {
                clips
            } else {
                clips.filter { clip ->
                    clip.title.lowercase().contains(q) ||
                        (clip.transcript?.text?.lowercase()?.contains(q) == true)
                }
            }
            return when (sortOrder) {
                SortOrder.NEWEST -> filtered.sortedByDescending { it.createdAt }
                SortOrder.OLDEST -> filtered.sortedBy { it.createdAt }
                SortOrder.LONGEST -> filtered.sortedByDescending { it.durationSec }
                SortOrder.SHORTEST -> filtered.sortedBy { it.durationSec }
                SortOrder.AZ -> filtered.sortedBy { it.title.lowercase() }
                SortOrder.ZA -> filtered.sortedByDescending { it.title.lowercase() }
            }
        }
}

class PulseViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    val repository = PulseRepository(appContext)
    private val asrManager = TinyAsrManager(appContext)
    private val player = AudioPlayerEngine()
    private var pendingTranscribeClipId: String? = null
    private val recorder = AudioRecorderEngine(
        draftDir = repository.draftDir,
        onPersistMeta = { draft -> repository.saveDraftMeta(draft) }
    )

    private val _uiState = MutableStateFlow(
        PulseUiState(
            theme = repository.getTheme(),
            themeMode = repository.getThemeMode(),
            waveStyle = repository.getWaveStyle(),
            playStyle = repository.getPlayStyle(),
            sortOrder = repository.getSortOrder(),
            audioSettings = repository.getAudioSettings(),
            asrLanguageCode = repository.getAsrLanguage(),
            asrLanguageName = asrManager.displayNameForCode(repository.getAsrLanguage()),
            autoTranscribe = repository.getAutoTranscribe(),
            appVersionName = AppUpdateChecker.installedVersionName(appContext)
        )
    )
    val uiState: StateFlow<PulseUiState> = _uiState.asStateFlow()

    private val _snackbars = MutableSharedFlow<SnackbarEvent>(extraBufferCapacity = 4)
    val snackbars: SharedFlow<SnackbarEvent> = _snackbars.asSharedFlow()

    private val _shareEvents = MutableSharedFlow<Intent>(extraBufferCapacity = 2)
    val shareEvents: SharedFlow<Intent> = _shareEvents.asSharedFlow()

    private val trimPreviewFile = File(repository.cacheDir, "trim_preview.wav")
    private var pendingDeleteJob: Job? = null

    init {
        viewModelScope.launch {
            recorder.telemetry.collect { tel ->
                _uiState.update {
                    it.copy(
                        recState = tel.recState,
                        elapsedMs = tel.elapsedMs,
                        liveAmp = tel.liveAmp,
                        liveBars = tel.barLevels,
                        liveFlags = tel.flags
                    )
                }
            }
        }

        viewModelScope.launch {
            player.playback.collect { pb ->
                _uiState.update {
                    it.copy(
                        loadedClipId = pb.loadedClipId,
                        isPlaying = pb.isPlaying,
                        currentPlaySec = pb.currentSec,
                        currentPlayDurSec = pb.durationSec
                    )
                }
            }
        }

        viewModelScope.launch {
            player.trimPreview.collect { tp ->
                _uiState.update {
                    it.copy(
                        trimPreviewPlaying = tp.isPlaying,
                        trimPreviewSec = tp.currentSec
                    )
                }
            }
        }

        viewModelScope.launch {
            RecordingService.commands.collect { cmd ->
                when (cmd) {
                    RecordingService.NotificationCommand.TOGGLE_PAUSE -> togglePauseRecording()
                    RecordingService.NotificationCommand.ADD_FLAG -> addLiveFlag()
                    RecordingService.NotificationCommand.STOP_AND_SAVE -> stopRecording()
                }
            }
        }

        viewModelScope.launch {
            refreshAsrCatalog(forceRefresh = false)
        }

        viewModelScope.launch {
            checkForAppUpdate(manual = false)
        }

        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) { repository.loadAllClips() }
            val draft = withContext(Dispatchers.IO) { repository.loadPendingDraft() }
            _uiState.update {
                it.copy(
                    clips = loaded,
                    expandedClipId = loaded.firstOrNull()?.id,
                    pendingDraft = draft,
                    showRecoverDialog = draft != null
                )
            }
        }
    }

    fun showMessage(message: String, durationMs: Long = 2600L) = emitSnackbar(message, durationMs = durationMs)

    fun showNotificationSettingsHint() {
        emitSnackbar(
            message = "Enable notifications to show the live recording bar",
            actionLabel = "Settings",
            durationMs = 5200L,
            onAction = {
                val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                    putExtra(Settings.EXTRA_APP_PACKAGE, appContext.packageName)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                _shareEvents.tryEmit(intent)
            }
        )
    }

    private fun themeAccentColorArgb(theme: PulseTheme = _uiState.value.theme): Int = when (theme) {
        PulseTheme.ROSE -> 0xFFB51E4D.toInt()
        PulseTheme.INDIGO -> 0xFF4A44DF.toInt()
        PulseTheme.SAGE -> 0xFF1A6B42.toInt()
        PulseTheme.AMBER -> 0xFF994600.toInt()
    }

    private fun emitSnackbar(
        message: String,
        actionLabel: String? = null,
        durationMs: Long = 2600L,
        onAction: (() -> Unit)? = null
    ) {
        _snackbars.tryEmit(
            SnackbarEvent(
                message = message,
                actionLabel = actionLabel,
                durationMs = durationMs,
                onAction = onAction
            )
        )
    }

    // ---- Navigation & Preferences ----

    fun switchTab(tab: AppTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun selectTheme(theme: PulseTheme) {
        repository.setTheme(theme)
        DeviceFeedback.vibrateClick(appContext, 8L)
        _uiState.update { it.copy(theme = theme) }
        val st = _uiState.value
        if (st.recState != RecState.IDLE) {
            RecordingService.updateMetadata(
                context = appContext,
                isPaused = st.recState == RecState.PAUSED,
                elapsedMs = st.elapsedMs,
                flagCount = st.liveFlags.size,
                accentColor = themeAccentColorArgb(theme)
            )
        }
    }

    fun cycleTheme() {
        selectTheme(_uiState.value.theme.next())
    }

    fun toggleDarkMode(currentlyDark: Boolean) {
        val next = if (currentlyDark) ThemeMode.LIGHT else ThemeMode.DARK
        repository.setThemeMode(next)
        DeviceFeedback.vibrateClick(appContext, 8L)
        _uiState.update { it.copy(themeMode = next) }
    }

    fun setWaveStyle(style: StudioWaveStyle) {
        if (_uiState.value.waveStyle == style) return
        repository.setWaveStyle(style)
        DeviceFeedback.vibrateClick(appContext, 8L)
        _uiState.update { it.copy(waveStyle = style) }
    }

    fun setPlayStyle(style: LibraryPlayStyle) {
        if (_uiState.value.playStyle == style) return
        repository.setPlayStyle(style)
        DeviceFeedback.vibrateClick(appContext, 8L)
        _uiState.update { it.copy(playStyle = style) }
    }

    fun setSortOrder(order: SortOrder) {
        repository.setSortOrder(order)
        _uiState.update { it.copy(sortOrder = order) }
    }

    fun setSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    // ---- Audio Settings ----

    fun openSettings() = _uiState.update { it.copy(showSettingsDialog = true) }
    fun closeSettings() = _uiState.update { it.copy(showSettingsDialog = false) }

    fun updateAudioSettings(settings: AudioSettings) {
        repository.setAudioSettings(settings)
        DeviceFeedback.vibrateClick(appContext, 8L)
        _uiState.update { it.copy(audioSettings = settings) }
        if (_uiState.value.recState != RecState.IDLE) {
            val applied = recorder.applySettingsLive(settings)
            emitSnackbar(if (applied) "Audio settings applied live" else "Saved — applies on next recording")
        }
    }

    // ---- Recording Controls ----

    fun startRecording() {
        val st = _uiState.value
        if (st.isBusy || st.recState != RecState.IDLE) return

        // Guard unrecovered draft before starting a new recording
        if (st.pendingDraft != null) {
            _uiState.update { it.copy(showRecoverDialog = true) }
            emitSnackbar("Recover or discard your unfinished recording first", durationMs = 3600L)
            return
        }

        if (st.isPlaying) player.pause()
        if (st.trimSession != null) closeTrim()

        _uiState.update { it.copy(isBusy = true) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                recorder.start(_uiState.value.audioSettings)
            }
            if (result.isSuccess) {
                DeviceFeedback.vibrateClick(appContext, 18L)
                RecordingService.startRecordingMode(
                    context = appContext,
                    elapsedMs = 0L,
                    flagCount = 0,
                    accentColor = themeAccentColorArgb()
                )
            } else {
                emitSnackbar("Can’t use the microphone. Check permission and try again.", durationMs = 4500L)
            }
            _uiState.update { it.copy(isBusy = false) }
        }
    }

    fun togglePauseRecording() {
        val st = _uiState.value
        if (st.isBusy || st.recState == RecState.IDLE) return
        DeviceFeedback.vibrateClick(appContext, 14L)
        val tel = recorder.telemetry.value
        if (st.recState == RecState.RECORDING) {
            recorder.pause()
            RecordingService.setPausedMode(
                context = appContext,
                elapsedMs = tel.elapsedMs,
                flagCount = tel.flags.size,
                accentColor = themeAccentColorArgb()
            )
        } else {
            recorder.resume()
            RecordingService.startRecordingMode(
                context = appContext,
                elapsedMs = tel.elapsedMs,
                flagCount = tel.flags.size,
                accentColor = themeAccentColorArgb()
            )
        }
    }

    fun addLiveFlag() {
        val st = _uiState.value
        if (st.recState == RecState.IDLE) return
        DeviceFeedback.vibratePattern(appContext, longArrayOf(0, 10, 30, 10))
        val flag = recorder.addFlag()
        if (flag != null) {
            val tel = recorder.telemetry.value
            RecordingService.updateMetadata(
                context = appContext,
                isPaused = st.recState == RecState.PAUSED,
                elapsedMs = tel.elapsedMs,
                flagCount = tel.flags.size,
                accentColor = themeAccentColorArgb()
            )
            emitSnackbar("Flagged ${Formatters.formatSec(flag.sec)}")
        }
    }

    fun requestDiscardRecording() {
        val st = _uiState.value
        if (st.isBusy || st.recState == RecState.IDLE) return
        if (st.elapsedMs > 5000L) {
            _uiState.update { it.copy(showDiscardDialog = true) }
        } else {
            confirmDiscardRecording()
        }
    }

    fun dismissDiscardDialog() = _uiState.update { it.copy(showDiscardDialog = false) }

    fun confirmDiscardRecording() {
        _uiState.update { it.copy(showDiscardDialog = false, isBusy = true) }
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                recorder.discard()
                repository.clearDraft()
            }
            RecordingService.stopService(appContext)
            _uiState.update { it.copy(isBusy = false) }
            emitSnackbar("Discarded")
        }
    }

    fun stopRecording() {
        val st = _uiState.value
        if (st.isBusy || st.recState == RecState.IDLE) return
        _uiState.update { it.copy(isBusy = true, showDiscardDialog = false) }
        DeviceFeedback.vibratePattern(appContext, longArrayOf(0, 12, 40, 18))

        viewModelScope.launch {
            val finished = withContext(Dispatchers.IO) { recorder.stop() }
            RecordingService.stopService(appContext)

            if (finished == null) {
                withContext(Dispatchers.IO) { repository.clearDraft() }
                _uiState.update { it.copy(isBusy = false) }
                emitSnackbar("Nothing was recorded")
                return@launch
            }

            val clipId = "clip-${System.currentTimeMillis()}"
            val moved = withContext(Dispatchers.IO) {
                repository.moveDraftToClipFile(finished.tempWavFile, clipId)
            }
            if (moved == null) {
                _uiState.update { it.copy(isBusy = false) }
                emitSnackbar("Could not save recording — draft kept on device", durationMs = 4500L)
                return@launch
            }

            val number = repository.nextClipNumber(_uiState.value.clips)
            val title = "${Formatters.defaultTitlePrefix()} Note $number"
            val initialClip = AudioClip(
                id = clipId,
                title = title,
                createdAt = System.currentTimeMillis(),
                durationSec = finished.durationSec,
                fileName = moved.name,
                peaks = WavUtils.downsamplePeaks(finished.rawPeaks, 12),
                wave = WavUtils.makeWave(finished.rawPeaks, 72),
                flags = finished.flags
            )

            val updatedClips = listOf(initialClip) + _uiState.value.clips
            val savedOk = withContext(Dispatchers.IO) { repository.saveAllClips(updatedClips) }
            if (savedOk) {
                withContext(Dispatchers.IO) { repository.clearDraft() }
            }

            _uiState.update {
                it.copy(
                    clips = updatedClips,
                    expandedClipId = initialClip.id,
                    activeTab = AppTab.LIBRARY,
                    pendingDraft = if (savedOk) null else PendingDraft(
                        sessionId = clipId,
                        startedAt = finished.startedAt,
                        elapsedMs = (finished.durationSec * 1000.0).toLong(),
                        filePath = moved.absolutePath,
                        flags = finished.flags,
                        rawPeaks = finished.rawPeaks,
                        unsavedClipId = initialClip.id
                    ),
                    isBusy = false
                )
            }
            emitSnackbar(if (savedOk) "Saved \"$title\"" else "Saved in memory — storage write failed")
            if (_uiState.value.autoTranscribe && _uiState.value.asrLanguageReady) {
                transcribeClip(initialClip, allowModelPrompt = false)
            }

            // Refine waveform & exact duration directly from decoded WAV on background thread
            viewModelScope.launch(Dispatchers.IO) {
                val decoded = WavUtils.computeWaveFromWav(moved) ?: return@launch
                val refinedDur = if (decoded.durationSec > 0.2) decoded.durationSec else initialClip.durationSec
                _uiState.update { cur ->
                    val newList = cur.clips.map { c ->
                        if (c.id == initialClip.id) {
                            c.copy(
                                durationSec = refinedDur,
                                wave = decoded.wave,
                                peaks = decoded.peaks,
                                flags = c.flags.map { f -> f.copy(sec = min(f.sec, refinedDur)) }
                            )
                        } else c
                    }
                    repository.saveAllClips(newList)
                    cur.copy(clips = newList)
                }
            }
        }
    }

    // ---- Crash Recovery ----

    fun openRecoverDialog() {
        if (_uiState.value.pendingDraft != null) {
            _uiState.update { it.copy(showRecoverDialog = true) }
        }
    }

    fun closeRecoverDialog() = _uiState.update { it.copy(showRecoverDialog = false) }

    fun discardPendingDraft() {
        val draft = _uiState.value.pendingDraft
        _uiState.update { it.copy(showRecoverDialog = false, pendingDraft = null) }
        viewModelScope.launch {
            if (draft?.unsavedClipId != null) {
                val target = _uiState.value.clips.firstOrNull { it.id == draft.unsavedClipId }
                if (target != null) {
                    player.clearIfLoaded(target.id)
                    withContext(Dispatchers.IO) { repository.deleteClipFile(target) }
                    _uiState.update { cur ->
                        cur.copy(
                            clips = cur.clips.filterNot { it.id == target.id },
                            expandedClipId = if (cur.expandedClipId == target.id) null else cur.expandedClipId
                        )
                    }
                }
            }
            withContext(Dispatchers.IO) { repository.clearDraft() }
            emitSnackbar("Unfinished recording discarded")
        }
    }

    fun recoverPendingDraft() {
        val draft = _uiState.value.pendingDraft ?: run {
            closeRecoverDialog()
            return
        }
        _uiState.update { it.copy(showRecoverDialog = false, isBusy = true) }

        viewModelScope.launch {
            // If an unsaved in-memory clip already exists, retry saving index in place
            if (draft.unsavedClipId != null && _uiState.value.clips.any { it.id == draft.unsavedClipId }) {
                val ok = withContext(Dispatchers.IO) { repository.saveAllClips(_uiState.value.clips) }
                if (ok) {
                    withContext(Dispatchers.IO) { repository.clearDraft() }
                    _uiState.update { it.copy(pendingDraft = null, isBusy = false) }
                    val title = _uiState.value.clips.firstOrNull { it.id == draft.unsavedClipId }?.title ?: "clip"
                    emitSnackbar("Saved \"$title\"")
                } else {
                    _uiState.update { it.copy(isBusy = false) }
                    emitSnackbar("Still can’t save to storage. Try freeing space.", durationMs = 4000L)
                }
                return@launch
            }

            val draftFile = File(draft.filePath)
            val pcmBytes = withContext(Dispatchers.IO) {
                WavUtils.repairWavHeader(draftFile, WavUtils.SAMPLE_RATE)
            }
            if (pcmBytes <= 0L) {
                withContext(Dispatchers.IO) { repository.clearDraft() }
                _uiState.update { it.copy(pendingDraft = null, isBusy = false) }
                emitSnackbar("Saved draft was empty")
                return@launch
            }

            val clipId = "clip-${System.currentTimeMillis()}"
            val moved = withContext(Dispatchers.IO) { repository.moveDraftToClipFile(draftFile, clipId) }
            if (moved == null) {
                _uiState.update { it.copy(isBusy = false) }
                emitSnackbar("Could not recover recording file")
                return@launch
            }

            val decoded = withContext(Dispatchers.IO) { WavUtils.computeWaveFromWav(moved) }
            val dur = decoded?.durationSec?.takeIf { it > 0.2 }
                ?: max(0.6, draft.elapsedMs / 1000.0)
            val title = "Recovered Note ${repository.nextClipNumber(_uiState.value.clips)}"
            val clip = AudioClip(
                id = clipId,
                title = title,
                createdAt = draft.startedAt,
                durationSec = dur,
                fileName = moved.name,
                peaks = decoded?.peaks ?: WavUtils.downsamplePeaks(draft.rawPeaks, 12),
                wave = decoded?.wave ?: WavUtils.makeWave(draft.rawPeaks, 72),
                flags = draft.flags.map { f -> f.copy(sec = min(f.sec, dur)) }
            )

            val updatedClips = listOf(clip) + _uiState.value.clips
            val stored = withContext(Dispatchers.IO) { repository.saveAllClips(updatedClips) }
            if (stored) {
                withContext(Dispatchers.IO) { repository.clearDraft() }
            }

            _uiState.update {
                it.copy(
                    clips = updatedClips,
                    expandedClipId = clip.id,
                    activeTab = AppTab.LIBRARY,
                    pendingDraft = if (stored) null else draft.copy(
                        filePath = moved.absolutePath,
                        unsavedClipId = clip.id
                    ),
                    isBusy = false
                )
            }
            emitSnackbar(if (stored) "Recovered \"$title\"" else "Recovered in memory — storage save failed")
        }
    }

    // ---- Library Playback & Interactions ----

    private fun guardPlaybackAllowed(): Boolean {
        if (_uiState.value.recState != RecState.IDLE) {
            emitSnackbar("Finish or discard your recording to play clips")
            return false
        }
        return true
    }

    fun toggleExpandClip(clipId: String) {
        if (_uiState.value.selectMode) {
            toggleSelectClip(clipId)
            return
        }
        _uiState.update {
            it.copy(expandedClipId = if (it.expandedClipId == clipId) null else clipId)
        }
    }

    fun playOrToggleClip(clip: AudioClip) {
        if (!guardPlaybackAllowed()) return
        _uiState.update { it.copy(expandedClipId = clip.id) }
        player.playOrToggle(clip.id, repository.clipFile(clip), clip.durationSec)
    }

    fun seekClip(clip: AudioClip, targetSec: Double, autoPlay: Boolean = false) {
        if (!guardPlaybackAllowed()) return
        player.seekTo(clip.id, repository.clipFile(clip), clip.durationSec, targetSec)
        if (autoPlay) player.playLoaded()
    }

    fun seekBy(clip: AudioClip, deltaSec: Double) {
        if (!guardPlaybackAllowed()) return
        val cur = if (_uiState.value.loadedClipId == clip.id) _uiState.value.currentPlaySec else 0.0
        val dur = if (_uiState.value.loadedClipId == clip.id && _uiState.value.currentPlayDurSec > 0.0) {
            _uiState.value.currentPlayDurSec
        } else clip.durationSec
        player.seekTo(clip.id, repository.clipFile(clip), clip.durationSec, (cur + deltaSec).coerceIn(0.0, dur))
    }

    fun cyclePlaybackSpeed() {
        val nextIdx = (_uiState.value.speedIndex + 1) % Formatters.PLAYBACK_SPEEDS.size
        val nextSpeed = Formatters.PLAYBACK_SPEEDS[nextIdx]
        player.setSpeed(nextSpeed)
        DeviceFeedback.vibrateClick(appContext, 8L)
        _uiState.update { it.copy(speedIndex = nextIdx) }
    }

    // ---- Clip Flags ----

    fun addFlagAtCurrentPosition(clip: AudioClip) {
        DeviceFeedback.vibratePattern(appContext, longArrayOf(0, 10, 30, 10))
        val t = if (_uiState.value.loadedClipId == clip.id) _uiState.value.currentPlaySec else 0.0
        val newFlag = ClipFlag(sec = t, label = "Flag ${clip.flags.size + 1}")
        val newFlags = (clip.flags + newFlag).sortedBy { it.sec }
        updateClipInStore(clip.id) { it.copy(flags = newFlags) }
        emitSnackbar("Flagged ${Formatters.formatSec(t)}")
    }

    fun deleteFlag(clip: AudioClip, flagIndex: Int) {
        if (flagIndex !in clip.flags.indices) return
        val removed = clip.flags[flagIndex]
        val remaining = clip.flags.filterIndexed { idx, _ -> idx != flagIndex }
        updateClipInStore(clip.id) { it.copy(flags = remaining) }
        emitSnackbar(
            message = "Flag deleted",
            actionLabel = "Undo",
            durationMs = 4500L,
            onAction = {
                updateClipInStore(clip.id) { c ->
                    c.copy(flags = (c.flags + removed).sortedBy { it.sec })
                }
            }
        )
    }

    // ---- Rename (Clips & Flags) ----

    fun openRenameClip(clip: AudioClip) {
        _uiState.update { it.copy(renameTarget = RenameTarget.Clip(clip.id, clip.title)) }
    }

    fun openRenameFlag(clip: AudioClip, flagIndex: Int) {
        val flag = clip.flags.getOrNull(flagIndex) ?: return
        _uiState.update {
            it.copy(renameTarget = RenameTarget.Flag(clip.id, flagIndex, flag.label))
        }
    }

    fun closeRename() = _uiState.update { it.copy(renameTarget = null) }

    fun confirmRename(newValue: String) {
        val trimmed = newValue.trim()
        val target = _uiState.value.renameTarget
        closeRename()
        if (trimmed.isEmpty() || target == null) return

        when (target) {
            is RenameTarget.Clip -> {
                updateClipInStore(target.clipId) { it.copy(title = trimmed) }
                emitSnackbar("Renamed")
            }
            is RenameTarget.Flag -> {
                updateClipInStore(target.clipId) { clip ->
                    if (target.flagIndex !in clip.flags.indices) clip
                    else {
                        val updated = clip.flags.toMutableList()
                        updated[target.flagIndex] = updated[target.flagIndex].copy(label = trimmed)
                        clip.copy(flags = updated)
                    }
                }
                emitSnackbar("Flag renamed")
            }
        }
    }

    // ---- Share, Download & Delete (with Undo) ----

    fun shareClip(clip: AudioClip) {
        viewModelScope.launch(Dispatchers.IO) {
            val intent = repository.buildShareIntent(clip)
            if (intent != null) {
                _shareEvents.emit(Intent.createChooser(intent, "Share ${clip.title}"))
            } else {
                emitSnackbar("Could not prepare clip for sharing")
            }
        }
    }

    fun exportClip(clip: AudioClip) {
        viewModelScope.launch(Dispatchers.IO) {
            val ok = repository.exportToDownloads(clip)
            emitSnackbar(if (ok) "Saved to Downloads/Pulse" else "Could not export audio")
        }
    }

    fun deleteClip(clip: AudioClip) {
        deleteClipsInternal(listOf(clip))
    }

    fun setSelectMode(enabled: Boolean) {
        val on = enabled && _uiState.value.clips.isNotEmpty()
        _uiState.update {
            it.copy(
                selectMode = on,
                selectedIds = if (on) it.selectedIds else emptySet()
            )
        }
    }

    fun toggleSelectClip(clipId: String) {
        _uiState.update { st ->
            val next = st.selectedIds.toMutableSet()
            if (!next.add(clipId)) next.remove(clipId)
            st.copy(selectedIds = next)
        }
    }

    fun toggleSelectAllVisible() {
        val visibleIds = _uiState.value.visibleClips.map { it.id }.toSet()
        _uiState.update { st ->
            val allSelected = visibleIds.isNotEmpty() && st.selectedIds.containsAll(visibleIds)
            st.copy(selectedIds = if (allSelected) emptySet() else visibleIds)
        }
    }

    fun deleteSelectedClips() {
        val ids = _uiState.value.selectedIds
        if (ids.isEmpty()) return
        val targets = _uiState.value.clips.filter { it.id in ids }
        deleteClipsInternal(targets)
    }

    private fun deleteClipsInternal(targets: List<AudioClip>) {
        if (targets.isEmpty()) return
        val targetIds = targets.map { it.id }.toSet()
        val previousList = _uiState.value.clips
        val clearedDraft = _uiState.value.pendingDraft?.takeIf { it.unsavedClipId in targetIds }

        for (id in targetIds) player.clearIfLoaded(id)

        val remaining = previousList.filterNot { it.id in targetIds }
        _uiState.update { st ->
            st.copy(
                clips = remaining,
                expandedClipId = if (st.expandedClipId in targetIds) null else st.expandedClipId,
                selectMode = false,
                selectedIds = emptySet(),
                pendingDraft = if (clearedDraft != null) null else st.pendingDraft
            )
        }

        viewModelScope.launch(Dispatchers.IO) { repository.saveAllClips(remaining) }

        pendingDeleteJob?.cancel()
        pendingDeleteJob = viewModelScope.launch(Dispatchers.IO) {
            delay(5500L)
            for (c in targets) repository.deleteClipFile(c)
            if (clearedDraft != null) repository.clearDraft()
        }

        val label = if (targets.size == 1) "Deleted" else "Deleted ${targets.size} clips"
        emitSnackbar(
            message = label,
            actionLabel = "Undo",
            durationMs = 5000L,
            onAction = {
                pendingDeleteJob?.cancel()
                pendingDeleteJob = null
                _uiState.update { st ->
                    val existingIds = st.clips.map { it.id }.toSet()
                    val restored = (targets.filter { it.id !in existingIds } + st.clips)
                        .sortedByDescending { it.createdAt }
                    viewModelScope.launch(Dispatchers.IO) { repository.saveAllClips(restored) }
                    st.copy(
                        clips = restored,
                        pendingDraft = clearedDraft ?: st.pendingDraft
                    )
                }
            }
        )
    }

    // ---- Trim Sheet ----

    fun openTrim(clip: AudioClip) {
        if (!guardPlaybackAllowed()) return
        player.pause()
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                val (samples, sr) = WavUtils.readPcm16Mono(repository.clipFile(clip))
                Triple(samples, sr, samples.size.toDouble() / sr.toDouble())
            }
            val (samples, sr, dur) = loaded
            val maxSec = floor(dur * 100.0) / 100.0
            if (samples.isEmpty() || dur < WavUtils.MIN_TRIM_SEC || maxSec < WavUtils.MIN_TRIM_SEC) {
                emitSnackbar("Clip is too short to trim (minimum ${WavUtils.MIN_TRIM_SEC} s)")
                return@launch
            }
            val session = TrimSession(clip = clip, samples = samples, sampleRate = sr, durationSec = maxSec)
            _uiState.update { it.copy(trimSession = session) }
            prepareTrimPreview(session, 0.0, maxSec)
        }
    }

    fun prepareTrimPreview(session: TrimSession, startSec: Double, endSec: Double) {
        player.pauseTrimPreview()
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val sIdx = (startSec * session.sampleRate).toInt().coerceIn(0, session.samples.size)
                val eIdx = (endSec * session.sampleRate).toInt().coerceIn(sIdx, session.samples.size)
                WavUtils.writeFloatSamplesToWav(session.samples, sIdx, eIdx, trimPreviewFile, session.sampleRate)
            }
            if (_uiState.value.trimSession?.clip?.id == session.clip.id) {
                player.loadTrimPreview(trimPreviewFile)
            }
        }
    }

    fun toggleTrimPreview() {
        if (!player.toggleTrimPreview()) {
            emitSnackbar("Couldn’t play the preview")
        }
    }

    fun pauseTrimPreview() = player.pauseTrimPreview()

    fun closeTrim() {
        player.releaseTrimPreview()
        _uiState.update { it.copy(trimSession = null) }
        viewModelScope.launch(Dispatchers.IO) {
            try { trimPreviewFile.delete() } catch (_: Throwable) {}
        }
    }

    fun saveTrimmedCopy(startSec: Double, endSec: Double) {
        val session = _uiState.value.trimSession ?: return
        closeTrim()
        viewModelScope.launch {
            val newClip = withContext(Dispatchers.IO) {
                val sr = session.sampleRate
                val sIdx = (startSec * sr).toInt().coerceIn(0, session.samples.size)
                val eIdx = (endSec * sr).toInt().coerceIn(sIdx, session.samples.size)
                val cutCount = eIdx - sIdx
                if (cutCount <= 0) return@withContext null

                val clipId = "clip-${System.currentTimeMillis()}"
                val dstFile = File(repository.clipsDir, "$clipId.wav")
                WavUtils.writeFloatSamplesToWav(session.samples, sIdx, eIdx, dstFile, sr)

                val step = max(1, sr / 20)
                val raw = ArrayList<Float>()
                var i = sIdx
                while (i < eIdx) {
                    val end = min(eIdx, i + step)
                    var sum = 0.0
                    for (j in i until end) {
                        val v = session.samples[j].toDouble()
                        sum += v * v
                    }
                    val rms = sqrt(sum / max(1, end - i)).toFloat()
                    raw.add((rms * 4.6f).coerceIn(0.08f, 1f))
                    i = end
                }
                val dur = max(0.1, cutCount.toDouble() / sr.toDouble())
                val shiftedFlags = session.clip.flags
                    .filter { it.sec >= startSec && it.sec <= startSec + dur }
                    .map { it.copy(sec = it.sec - startSec) }

                AudioClip(
                    id = clipId,
                    title = "${session.clip.title} (trimmed)",
                    createdAt = System.currentTimeMillis(),
                    durationSec = dur,
                    fileName = dstFile.name,
                    peaks = WavUtils.downsamplePeaks(raw, 12),
                    wave = WavUtils.makeWave(raw, 72),
                    flags = shiftedFlags
                )
            }

            if (newClip == null) {
                emitSnackbar("Could not save trimmed copy")
                return@launch
            }
            val updated = listOf(newClip) + _uiState.value.clips
            withContext(Dispatchers.IO) { repository.saveAllClips(updated) }
            _uiState.update { it.copy(clips = updated, expandedClipId = newClip.id) }
            emitSnackbar("Trimmed copy saved")
        }
    }

    private fun updateClipInStore(clipId: String, transform: (AudioClip) -> AudioClip) {
        _uiState.update { st ->
            val updated = st.clips.map { if (it.id == clipId) transform(it) else it }
            viewModelScope.launch(Dispatchers.IO) { repository.saveAllClips(updated) }
            st.copy(clips = updated)
        }
    }

    // ---- Offline Voice Transcription (TinyASR) ----

    fun openAsrModelsDialog() {
        _uiState.update { it.copy(showAsrModelsDialog = true) }
        refreshAsrCatalog(forceRefresh = _uiState.value.asrCatalog.isEmpty())
    }

    fun closeAsrModelsDialog() {
        pendingTranscribeClipId = null
        _uiState.update { it.copy(showAsrModelsDialog = false) }
    }

    fun setAutoTranscribe(enabled: Boolean) {
        repository.setAutoTranscribe(enabled)
        DeviceFeedback.vibrateClick(appContext, 8L)
        _uiState.update { it.copy(autoTranscribe = enabled) }
        if (enabled && !_uiState.value.asrLanguageReady) {
            emitSnackbar("Download a language pack to enable offline transcription")
        }
    }

    fun refreshAsrCatalog(forceRefresh: Boolean = true) {
        viewModelScope.launch {
            _uiState.update { it.copy(asrCatalogLoading = true) }
            val (options, ready) = withContext(Dispatchers.IO) {
                val list = asrManager.loadCatalog(forceRefresh = forceRefresh)
                val lang = _uiState.value.asrLanguageCode
                list to asrManager.isLanguageReady(lang)
            }
            _uiState.update { st ->
                st.copy(
                    asrCatalog = options,
                    asrLanguageName = asrManager.displayNameForCode(st.asrLanguageCode),
                    asrLanguageReady = ready,
                    asrCatalogLoading = false
                )
            }
        }
    }

    fun selectOrDownloadAsrLanguage(option: AsrLanguageOption) {
        if (option.isDownloaded) {
            repository.setAsrLanguage(option.code)
            DeviceFeedback.vibrateClick(appContext, 10L)
            _uiState.update {
                it.copy(
                    asrLanguageCode = option.code,
                    asrLanguageName = option.displayName,
                    asrLanguageReady = true
                )
            }
            val pendingId = pendingTranscribeClipId
            if (pendingId != null) {
                pendingTranscribeClipId = null
                _uiState.update { it.copy(showAsrModelsDialog = false) }
                val clip = _uiState.value.clips.firstOrNull { it.id == pendingId }
                if (clip != null) transcribeClip(clip, allowModelPrompt = false)
            } else {
                emitSnackbar("Transcription language: ${option.displayName}")
            }
            return
        }

        if (_uiState.value.asrDownload != null) {
            emitSnackbar("Wait for the current model download to finish")
            return
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    asrDownload = AsrDownloadState(
                        packFileName = option.packFileName,
                        languageName = option.displayName,
                        progress = 0f,
                        statusText = "Connecting to Hugging Face…"
                    )
                )
            }

            val result = withContext(Dispatchers.IO) {
                asrManager.downloadLanguagePack(option.code) { prog, status ->
                    _uiState.update { st ->
                        st.copy(
                            asrDownload = AsrDownloadState(
                                packFileName = option.packFileName,
                                languageName = option.displayName,
                                progress = prog,
                                statusText = status
                            )
                        )
                    }
                }
            }

            if (result.isSuccess) {
                repository.setAsrLanguage(option.code)
                val updatedList = withContext(Dispatchers.IO) { asrManager.getCachedOptions() }
                val ready = withContext(Dispatchers.IO) { asrManager.isLanguageReady(option.code) }
                _uiState.update {
                    it.copy(
                        asrDownload = null,
                        asrCatalog = updatedList,
                        asrLanguageCode = option.code,
                        asrLanguageName = option.displayName,
                        asrLanguageReady = ready
                    )
                }
                DeviceFeedback.vibratePattern(appContext, longArrayOf(0, 12, 30, 16))
                emitSnackbar("${option.displayName} model ready offline")

                val pendingId = pendingTranscribeClipId
                if (pendingId != null && ready) {
                    pendingTranscribeClipId = null
                    _uiState.update { it.copy(showAsrModelsDialog = false) }
                    val clip = _uiState.value.clips.firstOrNull { it.id == pendingId }
                    if (clip != null) transcribeClip(clip, allowModelPrompt = false)
                }
            } else {
                val msg = result.exceptionOrNull()?.message ?: "Download failed"
                _uiState.update { it.copy(asrDownload = null) }
                emitSnackbar("Could not download model: $msg", durationMs = 4200L)
            }
        }
    }

    fun deleteAsrLanguagePack(option: AsrLanguageOption) {
        if (_uiState.value.asrDownload != null || _uiState.value.transcribingClipIds.isNotEmpty()) {
            emitSnackbar("Wait until download or transcription finishes")
            return
        }
        viewModelScope.launch {
            asrManager.deleteLanguagePack(option.packFileName)
            val updatedList = withContext(Dispatchers.IO) { asrManager.getCachedOptions() }
            val ready = withContext(Dispatchers.IO) { asrManager.isLanguageReady(_uiState.value.asrLanguageCode) }
            _uiState.update {
                it.copy(
                    asrCatalog = updatedList,
                    asrLanguageReady = ready
                )
            }
            emitSnackbar("Removed ${option.displayName} pack")
        }
    }

    fun transcribeClip(clip: AudioClip, allowModelPrompt: Boolean = true) {
        val st = _uiState.value
        if (clip.id in st.transcribingClipIds) return
        if (!asrManager.isNativeReady()) {
            emitSnackbar("TinyASR engine unavailable in this build", durationMs = 3600L)
            return
        }

        val langCode = st.asrLanguageCode
        if (!st.asrLanguageReady) {
            if (allowModelPrompt) {
                pendingTranscribeClipId = clip.id
                openAsrModelsDialog()
                emitSnackbar("Download a language pack (~32 MB) once for offline transcription")
            }
            return
        }

        DeviceFeedback.vibrateClick(appContext, 10L)
        _uiState.update { it.copy(transcribingClipIds = it.transcribingClipIds + clip.id) }

        viewModelScope.launch {
            val result = asrManager.transcribeWavFile(
                wavFile = repository.clipFile(clip),
                languageCode = langCode
            )
            _uiState.update { it.copy(transcribingClipIds = it.transcribingClipIds - clip.id) }

            if (result.isSuccess) {
                val transcript = result.getOrThrow()
                if (transcript.text.isBlank()) {
                    emitSnackbar("No clear speech detected in \"${clip.title}\"")
                } else {
                    updateClipInStore(clip.id) { it.copy(transcript = transcript) }
                    DeviceFeedback.vibratePattern(appContext, longArrayOf(0, 10, 30, 14))
                    emitSnackbar("Transcript ready")
                }
            } else {
                val err = result.exceptionOrNull()?.message ?: "Transcription failed"
                emitSnackbar(err, durationMs = 4200L)
            }
        }
    }

    fun copyTranscript(clip: AudioClip) {
        val text = clip.transcript?.text?.trim().orEmpty()
        if (text.isEmpty()) return
        val cm = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText(clip.title, text))
        DeviceFeedback.vibrateClick(appContext, 8L)
        emitSnackbar("Transcript copied")
    }

    // ---- App Update Notifications (GitHub Releases) ----

    fun checkForAppUpdate(manual: Boolean) {
        if (_uiState.value.isCheckingUpdate) return
        val now = System.currentTimeMillis()
        val autoCooldownMs = 6L * 60L * 60L * 1000L // 6 hours for silent startup checks
        if (!manual && (now - repository.getLastUpdateCheckMs() < autoCooldownMs)) {
            return
        }

        _uiState.update { it.copy(isCheckingUpdate = true) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                AppUpdateChecker.checkLatestRelease(appContext)
            }
            _uiState.update { it.copy(isCheckingUpdate = false) }

            when (result) {
                is UpdateCheckResult.UpdateAvailable -> {
                    repository.setLastUpdateCheckMs(System.currentTimeMillis())
                    val info = result.info
                    val alreadyNotified = repository.getNotifiedUpdateTag() == info.latestTag
                    if (!alreadyNotified) {
                        val posted = AppUpdateChecker.postUpdateNotification(
                            context = appContext,
                            info = info,
                            accentColor = themeAccentColorArgb()
                        )
                        if (posted) {
                            repository.setNotifiedUpdateTag(info.latestTag)
                        }
                    }

                    val alreadyDismissed = repository.getDismissedUpdateTag() == info.latestTag
                    _uiState.update {
                        it.copy(
                            availableUpdate = info,
                            showUpdateDialog = manual || !alreadyDismissed
                        )
                    }
                }
                is UpdateCheckResult.UpToDate -> {
                    repository.setLastUpdateCheckMs(System.currentTimeMillis())
                    _uiState.update { it.copy(availableUpdate = null) }
                    if (manual) {
                        emitSnackbar("Pulse v${result.currentVersion} is up to date")
                    }
                }
                is UpdateCheckResult.Failed -> {
                    if (manual) {
                        emitSnackbar("Couldn't check for updates. Check your connection.")
                    }
                }
            }
        }
    }

    fun openUpdateDialog() {
        val update = _uiState.value.availableUpdate
        if (update != null) {
            _uiState.update { it.copy(showUpdateDialog = true) }
        } else {
            checkForAppUpdate(manual = true)
        }
    }

    fun dismissUpdateDialog(rememberForVersion: Boolean = true) {
        val tag = _uiState.value.availableUpdate?.latestTag
        if (rememberForVersion && tag != null) {
            repository.setDismissedUpdateTag(tag)
        }
        _uiState.update { it.copy(showUpdateDialog = false) }
    }

    fun openUpdateDownload(info: AppUpdateInfo) {
        val url = info.apkDownloadUrl ?: info.releasePageUrl
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        _shareEvents.tryEmit(intent)
        _uiState.update { it.copy(showUpdateDialog = false) }
    }

    fun openUpdateReleaseNotes(info: AppUpdateInfo) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(info.releasePageUrl)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        _shareEvents.tryEmit(intent)
    }

    override fun onCleared() {
        asrManager.release()
        player.releaseAll()
        if (_uiState.value.recState != RecState.IDLE) {
            RecordingService.stopService(appContext)
        }
        super.onCleared()
    }
}
