package com.pulse.recorder.model

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.floor
import kotlin.math.max

enum class PulseTheme(val key: String, val label: String) {
    ROSE("rose", "Rose"),
    INDIGO("indigo", "Indigo"),
    SAGE("sage", "Sage"),
    AMBER("amber", "Amber");

    fun next(): PulseTheme {
        val all = entries
        return all[(ordinal + 1) % all.size]
    }

    companion object {
        fun fromKey(key: String?): PulseTheme = entries.firstOrNull { it.key == key } ?: ROSE
    }
}

enum class ThemeMode(val key: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark");

    companion object {
        fun fromKey(key: String?): ThemeMode = entries.firstOrNull { it.key == key } ?: SYSTEM
    }
}

enum class StudioWaveStyle(val key: String, val label: String) {
    LIQUID("liquid", "Liquid"),
    BLOB("blob", "Blob"),
    PARTICLES("particles", "Stream"),
    CAPSULES("capsules", "Capsules");

    companion object {
        fun fromKey(key: String?): StudioWaveStyle = entries.firstOrNull { it.key == key } ?: LIQUID
    }
}

enum class LibraryPlayStyle(val key: String, val label: String) {
    BARS("bars", "Bars"),
    BLOCKS("blocks", "Blocks");

    companion object {
        fun fromKey(key: String?): LibraryPlayStyle = entries.firstOrNull { it.key == key } ?: BARS
    }
}

enum class SortOrder(val key: String, val label: String) {
    NEWEST("newest", "Newest first"),
    OLDEST("oldest", "Oldest first"),
    LONGEST("longest", "Longest first"),
    SHORTEST("shortest", "Shortest first"),
    AZ("az", "Title A–Z"),
    ZA("za", "Title Z–A");

    companion object {
        fun fromKey(key: String?): SortOrder = entries.firstOrNull { it.key == key } ?: NEWEST
    }
}

enum class RecState {
    IDLE,
    RECORDING,
    PAUSED
}

enum class AppTab {
    STUDIO,
    LIBRARY
}

data class AudioSettings(
    val noiseSuppression: Boolean = true,
    val echoCancellation: Boolean = true,
    val autoGainControl: Boolean = true
)

data class ClipFlag(
    val sec: Double,
    val label: String
)

data class TranscriptWord(
    val text: String,
    val startSec: Double,
    val endSec: Double,
    val join: Boolean = false
)

data class ClipTranscript(
    val languageCode: String,
    val text: String,
    val words: List<TranscriptWord> = emptyList(),
    val createdAt: Long = System.currentTimeMillis()
)

data class AsrLanguageOption(
    val code: String,
    val displayName: String,
    val packFileName: String,
    val downloadUrl: String,
    val version: Int,
    val isDownloaded: Boolean,
    val sharedLanguages: List<String> = emptyList()
)

data class AsrDownloadState(
    val packFileName: String,
    val languageName: String,
    val progress: Float, // 0f..1f, or -1f when indeterminate/unpacking
    val statusText: String
)

data class AppUpdateInfo(
    val latestTag: String,
    val latestVersion: String,
    val currentVersion: String,
    val releaseName: String,
    val releaseNotes: String,
    val releasePageUrl: String,
    val apkDownloadUrl: String?
)

data class AudioClip(
    val id: String,
    val title: String,
    val createdAt: Long,
    val durationSec: Double,
    val fileName: String,
    val peaks: List<Float>,
    val wave: List<Float>,
    val flags: List<ClipFlag>,
    val transcript: ClipTranscript? = null
)

data class PendingDraft(
    val sessionId: String,
    val startedAt: Long,
    val elapsedMs: Long,
    val filePath: String,
    val flags: List<ClipFlag>,
    val rawPeaks: List<Float>,
    val unsavedClipId: String? = null
)

sealed class RenameTarget {
    data class Clip(val clipId: String, val currentTitle: String) : RenameTarget()
    data class Flag(val clipId: String, val flagIndex: Int, val currentLabel: String) : RenameTarget()
}

data class TrimSession(
    val clip: AudioClip,
    val samples: FloatArray,
    val sampleRate: Int,
    val durationSec: Double
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is TrimSession) return false
        return clip.id == other.clip.id &&
            sampleRate == other.sampleRate &&
            durationSec == other.durationSec &&
            samples.contentEquals(other.samples)
    }

    override fun hashCode(): Int {
        var result = clip.id.hashCode()
        result = 31 * result + samples.contentHashCode()
        result = 31 * result + sampleRate
        result = 31 * result + durationSec.hashCode()
        return result
    }
}

object Formatters {
    val PLAYBACK_SPEEDS = listOf(1.0f, 1.5f, 2.0f, 0.75f)

    fun formatTimerMain(ms: Long): String {
        val totalSec = max(0L, ms / 1000L)
        val m = totalSec / 60L
        val s = totalSec % 60L
        return String.format(Locale.US, "%02d:%02d", m, s)
    }

    fun formatTimerTenth(ms: Long): String {
        val tenth = max(0L, (ms % 1000L) / 100L)
        return ".$tenth"
    }

    fun formatSec(sec: Double): String {
        if (!sec.isFinite() || sec < 0.0) return "00:00"
        val total = floor(sec).toLong()
        val m = total / 60L
        val s = total % 60L
        return String.format(Locale.US, "%02d:%02d", m, s)
    }

    fun formatSpeed(speed: Float): String {
        return when (speed) {
            1.0f -> "1×"
            1.5f -> "1.5×"
            2.0f -> "2×"
            0.75f -> "0.75×"
            else -> "${speed}×"
        }
    }

    fun formatRelativeDate(ts: Long): String {
        val nowCal = Calendar.getInstance()
        val itemCal = Calendar.getInstance().apply { timeInMillis = ts }

        fun startOfDay(cal: Calendar): Long {
            val copy = cal.clone() as Calendar
            copy.set(Calendar.HOUR_OF_DAY, 0)
            copy.set(Calendar.MINUTE, 0)
            copy.set(Calendar.SECOND, 0)
            copy.set(Calendar.MILLISECOND, 0)
            return copy.timeInMillis
        }

        val diffDays = ((startOfDay(nowCal) - startOfDay(itemCal)) / 86_400_000L).toInt()
        return when {
            diffDays <= 0 -> {
                val timeFmt = SimpleDateFormat("h:mm a", Locale.getDefault())
                "Today, ${timeFmt.format(Date(ts))}"
            }
            diffDays == 1 -> "Yesterday"
            else -> {
                val dateFmt = SimpleDateFormat("MMM d", Locale.getDefault())
                dateFmt.format(Date(ts))
            }
        }
    }

    fun sanitizeFileName(title: String): String {
        val cleaned = title.trim()
            .replace(Regex("""[^\p{L}\p{M}\p{N}_-]+"""), "_")
            .trim('_')
            .lowercase(Locale.getDefault())
        return if (cleaned.isNotEmpty()) cleaned else "recording"
    }

    fun defaultTitlePrefix(): String {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return when {
            hour < 12 -> "Morning"
            hour < 17 -> "Afternoon"
            else -> "Evening"
        }
    }
}
