package com.pulse.recorder.data

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.pulse.recorder.audio.WavUtils
import com.pulse.recorder.model.AudioClip
import com.pulse.recorder.model.AudioSettings
import com.pulse.recorder.model.ClipFlag
import com.pulse.recorder.model.ClipTranscript
import com.pulse.recorder.model.TranscriptWord
import com.pulse.recorder.model.Formatters
import com.pulse.recorder.model.LibraryPlayStyle
import com.pulse.recorder.model.PendingDraft
import com.pulse.recorder.model.PulseTheme
import com.pulse.recorder.model.SortOrder
import com.pulse.recorder.model.StudioWaveStyle
import com.pulse.recorder.model.ThemeMode
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

class PulseRepository(private val context: Context) {

    private val prefs = context.getSharedPreferences("pulse_prefs", Context.MODE_PRIVATE)
    val clipsDir: File = File(context.filesDir, "clips").apply { mkdirs() }
    val draftDir: File = File(context.filesDir, "drafts").apply { mkdirs() }
    val cacheDir: File = context.cacheDir
    private val indexFile: File = File(context.filesDir, "clips_index.json")
    private val draftMetaFile: File = File(draftDir, "active_meta.json")
    private val indexLock = Any()

    // ---- Preferences ----

    fun getTheme(): PulseTheme = PulseTheme.fromKey(prefs.getString("theme", null))
    fun setTheme(theme: PulseTheme) = prefs.edit().putString("theme", theme.key).apply()

    fun getThemeMode(): ThemeMode = ThemeMode.fromKey(prefs.getString("mode", null))
    fun setThemeMode(mode: ThemeMode) = prefs.edit().putString("mode", mode.key).apply()

    fun getWaveStyle(): StudioWaveStyle = StudioWaveStyle.fromKey(prefs.getString("wave_style", null))
    fun setWaveStyle(style: StudioWaveStyle) = prefs.edit().putString("wave_style", style.key).apply()

    fun getPlayStyle(): LibraryPlayStyle = LibraryPlayStyle.fromKey(prefs.getString("play_style", null))
    fun setPlayStyle(style: LibraryPlayStyle) = prefs.edit().putString("play_style", style.key).apply()

    fun getSortOrder(): SortOrder = SortOrder.fromKey(prefs.getString("sort", null))
    fun setSortOrder(order: SortOrder) = prefs.edit().putString("sort", order.key).apply()

    fun getAudioSettings(): AudioSettings = AudioSettings(
        noiseSuppression = prefs.getBoolean("opt_noise", true),
        echoCancellation = prefs.getBoolean("opt_echo", true),
        autoGainControl = prefs.getBoolean("opt_gain", true)
    )

    fun setAudioSettings(settings: AudioSettings) {
        prefs.edit()
            .putBoolean("opt_noise", settings.noiseSuppression)
            .putBoolean("opt_echo", settings.echoCancellation)
            .putBoolean("opt_gain", settings.autoGainControl)
            .apply()
    }

    fun getAsrLanguage(): String = prefs.getString("asr_lang", "en") ?: "en"
    fun setAsrLanguage(code: String) = prefs.edit().putString("asr_lang", code).apply()

    fun getAutoTranscribe(): Boolean = prefs.getBoolean("asr_auto", false)
    fun setAutoTranscribe(enabled: Boolean) = prefs.edit().putBoolean("asr_auto", enabled).apply()

    fun getLastUpdateCheckMs(): Long = prefs.getLong("upd_last_check_ms", 0L)
    fun setLastUpdateCheckMs(ts: Long) = prefs.edit().putLong("upd_last_check_ms", ts).apply()

    fun getNotifiedUpdateTag(): String? = prefs.getString("upd_notified_tag", null)
    fun setNotifiedUpdateTag(tag: String) = prefs.edit().putString("upd_notified_tag", tag).apply()

    fun getDismissedUpdateTag(): String? = prefs.getString("upd_dismissed_tag", null)
    fun setDismissedUpdateTag(tag: String) = prefs.edit().putString("upd_dismissed_tag", tag).apply()

    fun nextClipNumber(existingClips: List<AudioClip> = emptyList()): Int {
        var counter = prefs.getInt("clip_counter", 0)
        val regex = Regex("""(?:Morning|Afternoon|Evening|Recovered) Note (\d+)$""")
        for (c in existingClips) {
            val m = regex.find(c.title)
            if (m != null) {
                val n = m.groupValues[1].toIntOrNull() ?: 0
                if (n > counter) counter = n
            }
        }
        val next = counter + 1
        prefs.edit().putInt("clip_counter", next).apply()
        return next
    }

    // ---- Clips Storage ----

    fun clipFile(clip: AudioClip): File = File(clipsDir, clip.fileName)

    fun loadAllClips(): List<AudioClip> = synchronized(indexLock) {
        if (!indexFile.exists()) return emptyList()
        return try {
            val raw = indexFile.readText(Charsets.UTF_8)
            val arr = JSONArray(raw)
            val out = ArrayList<AudioClip>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val fileName = obj.getString("fileName")
                val file = File(clipsDir, fileName)
                if (!file.exists() || file.length() <= WavUtils.HEADER_BYTES) continue

                val peaks = jsonToFloatList(obj.optJSONArray("peaks"), 12, 0.35f)
                val wave = jsonToFloatList(obj.optJSONArray("wave"), 72, 0.12f)
                val flagsArr = obj.optJSONArray("flags")
                val flags = ArrayList<ClipFlag>()
                if (flagsArr != null) {
                    for (j in 0 until flagsArr.length()) {
                        val f = flagsArr.getJSONObject(j)
                        flags.add(
                            ClipFlag(
                                sec = f.optDouble("sec", 0.0),
                                label = f.optString("label", "Flag ${j + 1}")
                            )
                        )
                    }
                }
                val trObj = obj.optJSONObject("transcript")
                val transcript = if (trObj != null) {
                    val trWords = ArrayList<TranscriptWord>()
                    val wArr = trObj.optJSONArray("words")
                    if (wArr != null) {
                        for (k in 0 until wArr.length()) {
                            val wo = wArr.optJSONObject(k) ?: continue
                            val wt = wo.optString("t", "")
                            if (wt.isEmpty()) continue
                            trWords.add(
                                TranscriptWord(
                                    text = wt,
                                    startSec = wo.optDouble("s", 0.0),
                                    endSec = wo.optDouble("e", 0.0),
                                    join = wo.optBoolean("j", false)
                                )
                            )
                        }
                    }
                    ClipTranscript(
                        languageCode = trObj.optString("lang", "en"),
                        text = trObj.optString("text", ""),
                        words = trWords,
                        createdAt = trObj.optLong("createdAt", System.currentTimeMillis())
                    )
                } else null

                out.add(
                    AudioClip(
                        id = obj.getString("id"),
                        title = obj.getString("title"),
                        createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                        durationSec = obj.optDouble("durationSec", 1.0),
                        fileName = fileName,
                        peaks = peaks,
                        wave = wave,
                        flags = flags,
                        transcript = transcript
                    )
                )
            }
            out.sortedByDescending { it.createdAt }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun saveAllClips(clips: List<AudioClip>): Boolean = synchronized(indexLock) {
        return try {
            val arr = JSONArray()
            for (c in clips) {
                val obj = JSONObject()
                obj.put("id", c.id)
                obj.put("title", c.title)
                obj.put("createdAt", c.createdAt)
                obj.put("durationSec", c.durationSec)
                obj.put("fileName", c.fileName)
                obj.put("peaks", floatListToJson(c.peaks))
                obj.put("wave", floatListToJson(c.wave))
                val flagsArr = JSONArray()
                for (f in c.flags) {
                    val fo = JSONObject()
                    fo.put("sec", f.sec)
                    fo.put("label", f.label)
                    flagsArr.put(fo)
                }
                obj.put("flags", flagsArr)
                c.transcript?.let { tr ->
                    val trObj = JSONObject()
                    trObj.put("lang", tr.languageCode)
                    trObj.put("text", tr.text)
                    trObj.put("createdAt", tr.createdAt)
                    val wArr = JSONArray()
                    for (w in tr.words) {
                        val wo = JSONObject()
                        wo.put("t", w.text)
                        wo.put("s", w.startSec)
                        wo.put("e", w.endSec)
                        if (w.join) wo.put("j", true)
                        wArr.put(wo)
                    }
                    trObj.put("words", wArr)
                    obj.put("transcript", trObj)
                }
                arr.put(obj)
            }
            val tmp = File(context.filesDir, "clips_index.json.tmp")
            tmp.writeText(arr.toString(), Charsets.UTF_8)
            if (indexFile.exists()) indexFile.delete()
            if (!tmp.renameTo(indexFile)) {
                tmp.copyTo(indexFile, overwrite = true)
                tmp.delete()
            }
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun moveDraftToClipFile(draftWav: File, clipId: String): File? {
        clipsDir.mkdirs()
        val dst = File(clipsDir, "$clipId.wav")
        return try {
            if (draftWav.renameTo(dst)) {
                dst
            } else {
                draftWav.copyTo(dst, overwrite = true)
                draftWav.delete()
                dst
            }
        } catch (_: Throwable) {
            null
        }
    }

    fun deleteClipFile(clip: AudioClip) {
        try {
            File(clipsDir, clip.fileName).delete()
        } catch (_: Throwable) {}
    }

    // ---- Crash-Safe Draft Persistence ----

    fun saveDraftMeta(draft: PendingDraft) {
        try {
            draftDir.mkdirs()
            val obj = JSONObject().apply {
                put("sessionId", draft.sessionId)
                put("startedAt", draft.startedAt)
                put("elapsedMs", draft.elapsedMs)
                put("filePath", draft.filePath)
                put("rawPeaks", floatListToJson(draft.rawPeaks))
                val flagsArr = JSONArray()
                for (f in draft.flags) {
                    flagsArr.put(JSONObject().apply {
                        put("sec", f.sec)
                        put("label", f.label)
                    })
                }
                put("flags", flagsArr)
            }
            val tmp = File(draftDir, "active_meta.json.tmp")
            tmp.writeText(obj.toString(), Charsets.UTF_8)
            if (draftMetaFile.exists()) draftMetaFile.delete()
            if (!tmp.renameTo(draftMetaFile)) {
                tmp.copyTo(draftMetaFile, overwrite = true)
                tmp.delete()
            }
        } catch (_: Throwable) {}
    }

    fun loadPendingDraft(): PendingDraft? {
        val defaultAudio = File(draftDir, "active_draft.wav")
        if (!draftMetaFile.exists() && (!defaultAudio.exists() || defaultAudio.length() <= WavUtils.HEADER_BYTES)) {
            return null
        }
        return try {
            if (draftMetaFile.exists()) {
                val obj = JSONObject(draftMetaFile.readText(Charsets.UTF_8))
                val path = obj.optString("filePath", defaultAudio.absolutePath)
                val audioFile = File(path)
                if (!audioFile.exists() || audioFile.length() <= WavUtils.HEADER_BYTES) {
                    clearDraft()
                    return null
                }
                val flagsArr = obj.optJSONArray("flags")
                val flags = ArrayList<ClipFlag>()
                if (flagsArr != null) {
                    for (i in 0 until flagsArr.length()) {
                        val f = flagsArr.getJSONObject(i)
                        flags.add(ClipFlag(f.optDouble("sec", 0.0), f.optString("label", "Flag ${i + 1}")))
                    }
                }
                val rawPeaks = jsonToFloatList(obj.optJSONArray("rawPeaks"), 0, 0.2f)
                val approxMs = obj.optLong(
                    "elapsedMs",
                    ((audioFile.length() - WavUtils.HEADER_BYTES) * 1000L) / (WavUtils.SAMPLE_RATE * 2L)
                )
                PendingDraft(
                    sessionId = obj.optString("sessionId", "recovered"),
                    startedAt = obj.optLong("startedAt", audioFile.lastModified()),
                    elapsedMs = approxMs,
                    filePath = audioFile.absolutePath,
                    flags = flags,
                    rawPeaks = rawPeaks
                )
            } else {
                val approxMs = ((defaultAudio.length() - WavUtils.HEADER_BYTES) * 1000L) / (WavUtils.SAMPLE_RATE * 2L)
                PendingDraft(
                    sessionId = "recovered",
                    startedAt = defaultAudio.lastModified(),
                    elapsedMs = approxMs,
                    filePath = defaultAudio.absolutePath,
                    flags = emptyList(),
                    rawPeaks = emptyList()
                )
            }
        } catch (_: Throwable) {
            null
        }
    }

    fun clearDraft() {
        try { draftMetaFile.delete() } catch (_: Throwable) {}
        try { File(draftDir, "active_draft.wav").delete() } catch (_: Throwable) {}
        try { File(draftDir, "active_meta.json.tmp").delete() } catch (_: Throwable) {}
    }

    // ---- Native Share & Export to Downloads ----

    fun buildShareIntent(clip: AudioClip): Intent? {
        val src = clipFile(clip)
        if (!src.exists()) return null
        val safeName = "${Formatters.sanitizeFileName(clip.title)}.wav"
        val shareCopy = File(cacheDir, safeName)
        return try {
            src.copyTo(shareCopy, overwrite = true)
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                shareCopy
            )
            Intent(Intent.ACTION_SEND).apply {
                type = "audio/wav"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, clip.title)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } catch (_: Throwable) {
            null
        }
    }

    fun exportToDownloads(clip: AudioClip): Boolean {
        val src = clipFile(clip)
        if (!src.exists()) return false
        val displayName = "${Formatters.sanitizeFileName(clip.title)}.wav"
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, displayName)
                    put(MediaStore.Downloads.MIME_TYPE, "audio/wav")
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/Pulse")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: return false
                resolver.openOutputStream(uri)?.use { out ->
                    FileInputStream(src).use { input -> input.copyTo(out) }
                } ?: return false
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                true
            } else {
                @Suppress("DEPRECATION")
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    "Pulse"
                ).apply { mkdirs() }
                val dst = File(dir, displayName)
                FileInputStream(src).use { input ->
                    FileOutputStream(dst).use { out -> input.copyTo(out) }
                }
                true
            }
        } catch (_: Throwable) {
            false
        }
    }

    private fun floatListToJson(list: List<Float>): JSONArray {
        val arr = JSONArray()
        for (v in list) arr.put(v.toDouble())
        return arr
    }

    private fun jsonToFloatList(arr: JSONArray?, fallbackSize: Int, fallbackVal: Float): List<Float> {
        if (arr == null || arr.length() == 0) {
            return if (fallbackSize > 0) List(fallbackSize) { fallbackVal } else emptyList()
        }
        val out = ArrayList<Float>(arr.length())
        for (i in 0 until arr.length()) {
            out.add(arr.optDouble(i, fallbackVal.toDouble()).toFloat())
        }
        return out
    }
}
