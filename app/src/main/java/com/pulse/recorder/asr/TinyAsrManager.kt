package com.pulse.recorder.asr

import android.content.Context
import com.pulse.recorder.audio.WavUtils
import com.pulse.recorder.model.AsrLanguageOption
import com.pulse.recorder.model.ClipTranscript
import com.pulse.recorder.model.TranscriptWord
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.util.Locale
import java.util.concurrent.Executors
import java.util.zip.GZIPInputStream
import kotlin.math.max
import kotlin.math.min

/**
 * Manages Telegram TinyASR offline models (catalog resolution, on-demand Hugging Face
 * downloads + gzip unpacking, caching, and dedicated-thread CPU transcription).
 */
class TinyAsrManager(private val context: Context) {

    companion object {
        private const val MODELS_CATALOG_URL =
            "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models.json"
        private const val HF_BASE =
            "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/"
        private const val HELPER_VAD = "silero-vad"
        private const val HELPER_PARA = "tinypar"
        private const val HELPER_LID = "tinylid"
        private val HELPER_CODES = setOf(HELPER_VAD, HELPER_PARA, HELPER_LID)
        private const val CATALOG_TTL_MS = 24L * 60L * 60L * 1000L

        private data class CatalogEntry(
            val languages: List<String>,
            val modelUrl: String,
            val version: Int
        )

        // Built-in fallback catalog so language list works immediately even before first online refresh
        private val FALLBACK_CATALOG = listOf(
            CatalogEntry(listOf(HELPER_VAD), "${HF_BASE}silero_vad.onnx.gz", 10),
            CatalogEntry(listOf(HELPER_PARA), "${HF_BASE}tinypar.tpar.gz", 10),
            CatalogEntry(listOf("en", "ru", "uk"), "${HF_BASE}en-ru-uk.tzf.gz", 10),
            CatalogEntry(listOf("bn"), "${HF_BASE}bn.tzf.gz", 10),
            CatalogEntry(listOf("hi", "hi-Deva", "mr", "mr-Deva", "ur"), "${HF_BASE}hi-mr-ur.tzf.gz", 10),
            CatalogEntry(listOf("es", "pt", "it"), "${HF_BASE}es-pt-it.tzf.gz", 10),
            CatalogEntry(listOf("fr", "de"), "${HF_BASE}fr-de.tzf.gz", 10),
            CatalogEntry(listOf("ar"), "${HF_BASE}ar.tzf.gz", 10),
            CatalogEntry(listOf("id", "ms"), "${HF_BASE}id-ms.tzf.gz", 10),
            CatalogEntry(listOf("tr", "az"), "${HF_BASE}tr-az.tzf.gz", 10),
            CatalogEntry(listOf("zh"), "${HF_BASE}zh.tzf.gz", 10),
            CatalogEntry(listOf("ja"), "${HF_BASE}ja.tzf.gz", 10),
            CatalogEntry(listOf("ko"), "${HF_BASE}ko.tzf.gz", 10)
        )
    }

    private val asrRootDir = File(context.filesDir, "tinyasr").apply { mkdirs() }
    private val modelsDir = File(asrRootDir, "models").apply { mkdirs() }
    private val catalogCacheFile = File(asrRootDir, "models_catalog.json")
    private val metaFile = File(asrRootDir, "installed_meta.json")

    // Single dedicated engine thread so TinyASR native handles are never accessed concurrently
    private val engineExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "PulseTinyASR-Worker").apply { priority = Thread.NORM_PRIORITY }
    }
    private val engineDispatcher = engineExecutor.asCoroutineDispatcher()

    private var loadedHandle: Long = 0L
    private var loadedPackFileName: String? = null
    private var resolvedMap: Map<String, ResolvedPack> = emptyMap()

    private data class ResolvedPack(
        val code: String,
        val modelUrl: String,
        val packFileName: String,
        val version: Int,
        val sharedLanguages: List<String>
    )

    fun isNativeReady(): Boolean = TinyAsrNative.isLibraryLoaded()

    fun loadCatalog(forceRefresh: Boolean = false): List<AsrLanguageOption> {
        val libVersion = TinyAsrNative.apiVersion()
        var entries = parseCachedCatalog()

        val cacheStale = !catalogCacheFile.exists() ||
            (System.currentTimeMillis() - catalogCacheFile.lastModified() > CATALOG_TTL_MS)
        if (forceRefresh || entries.isEmpty() || cacheStale) {
            val fetched = fetchRemoteCatalog()
            if (fetched.isNotEmpty()) {
                entries = fetched
            }
        }
        if (entries.isEmpty()) {
            entries = FALLBACK_CATALOG
        }

        // Apply TinyASR version resolution rule: per code, highest version <= tinyasr_version()
        val bestByCode = LinkedHashMap<String, ResolvedPack>()
        for (entry in entries) {
            if (entry.version > libVersion) continue
            val fileName = unpackedFileNameForUrl(entry.modelUrl)
            for (rawCode in entry.languages) {
                val code = rawCode.trim()
                if (code.isEmpty()) continue
                val existing = bestByCode[code]
                if (existing == null || entry.version >= existing.version) {
                    bestByCode[code] = ResolvedPack(
                        code = code,
                        modelUrl = entry.modelUrl,
                        packFileName = fileName,
                        version = entry.version,
                        sharedLanguages = entry.languages.filter { it !in HELPER_CODES }
                    )
                }
            }
        }
        resolvedMap = bestByCode

        return buildLanguageOptions(bestByCode)
    }

    fun getCachedOptions(): List<AsrLanguageOption> {
        if (resolvedMap.isEmpty()) {
            return loadCatalog(forceRefresh = false)
        }
        return buildLanguageOptions(resolvedMap)
    }

    fun isLanguageReady(code: String): Boolean {
        if (resolvedMap.isEmpty()) loadCatalog(forceRefresh = false)
        val pack = findResolvedPack(code) ?: return false
        val vad = resolvedMap[HELPER_VAD]
        val packFile = File(modelsDir, pack.packFileName)
        val vadFile = vad?.let { File(modelsDir, it.packFileName) }
        return isValidModelFile(packFile, minBytes = 5_000_000L) &&
            (vadFile != null && isValidModelFile(vadFile, minBytes = 100_000L))
    }

    fun displayNameForCode(code: String): String {
        val parts = code.replace('_', '-').split('-')
        val base = parts.firstOrNull().orEmpty().lowercase(Locale.ROOT)
        val locale = Locale.forLanguageTag(base)
        val baseName = locale.getDisplayLanguage(Locale.ENGLISH)
            .takeIf { it.isNotBlank() && !it.equals(base, ignoreCase = true) }
            ?.replaceFirstChar { it.titlecase(Locale.ENGLISH) }
            ?: code
        if (parts.size <= 1) return baseName
        val suffix = parts.drop(1).joinToString(" ")
        val variantLabel = when (suffix.lowercase(Locale.ROOT)) {
            "deva" -> "Devanagari"
            "latn" -> "Latin"
            "cyrl" -> "Cyrillic"
            "arab" -> "Arabic"
            else -> suffix
        }
        return "$baseName ($variantLabel)"
    }

    /**
     * Downloads the language pack plus required Silero VAD and optional tinypar helper models.
     */
    fun downloadLanguagePack(
        code: String,
        onProgress: (progress: Float, statusText: String) -> Unit
    ): Result<Unit> {
        return try {
            if (resolvedMap.isEmpty()) loadCatalog(forceRefresh = true)
            val pack = findResolvedPack(code)
                ?: return Result.failure(IllegalArgumentException("Language '$code' not found in TinyASR catalog."))
            val vad = resolvedMap[HELPER_VAD]
                ?: ResolvedPack(HELPER_VAD, "${HF_BASE}silero_vad.onnx.gz", "silero_vad.onnx", 10, emptyList())
            val para = resolvedMap[HELPER_PARA]

            // 1. Download Silero VAD (~2 MiB) if missing
            val vadFile = File(modelsDir, vad.packFileName)
            if (!isValidModelFile(vadFile, minBytes = 100_000L)) {
                onProgress(0f, "Downloading speech detector (VAD)…")
                downloadAndGunzip(vad.modelUrl, vadFile) { p ->
                    onProgress(if (p < 0f) -1f else p * 0.08f, "Downloading speech detector…")
                }
                saveInstalledMeta(vad.packFileName, vad.modelUrl, vad.version)
            }

            // 2. Download optional paragrapher (~0.7 MiB) if missing (non-fatal if unavailable)
            if (para != null) {
                val paraFile = File(modelsDir, para.packFileName)
                if (!isValidModelFile(paraFile, minBytes = 50_000L)) {
                    try {
                        onProgress(0.08f, "Downloading formatting model…")
                        downloadAndGunzip(para.modelUrl, paraFile) { p ->
                            onProgress(if (p < 0f) -1f else 0.08f + p * 0.04f, "Downloading formatting model…")
                        }
                        saveInstalledMeta(para.packFileName, para.modelUrl, para.version)
                    } catch (_: Throwable) {
                        // Optional paragrapher failure shouldn't block ASR download
                    }
                }
            }

            // 3. Download main language pack (~30-38 MiB)
            val packFile = File(modelsDir, pack.packFileName)
            if (!isValidModelFile(packFile, minBytes = 5_000_000L)) {
                val langLabel = displayNameForCode(code)
                onProgress(0.12f, "Downloading $langLabel model…")
                downloadAndGunzip(pack.modelUrl, packFile) { p ->
                    if (p < 0f) {
                        onProgress(-1f, "Unpacking $langLabel model…")
                    } else {
                        val overall = 0.12f + p * 0.88f
                        val pct = (overall * 100f).toInt().coerceIn(0, 100)
                        onProgress(overall, "Downloading $langLabel ($pct%)…")
                    }
                }
                saveInstalledMeta(pack.packFileName, pack.modelUrl, pack.version)
            }

            onProgress(1f, "Ready offline")
            Result.success(Unit)
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    suspend fun deleteLanguagePack(packFileName: String): Boolean = withContext(engineDispatcher) {
        if (loadedPackFileName == packFileName) {
            unloadLocked()
        }
        val file = File(modelsDir, packFileName)
        val deleted = if (file.exists()) file.delete() else true
        removeInstalledMeta(packFileName)
        deleted
    }

    /**
     * Transcribes a Pulse WAV clip offline on the dedicated native TinyASR worker thread.
     */
    suspend fun transcribeWavFile(
        wavFile: File,
        languageCode: String
    ): Result<ClipTranscript> = withContext(engineDispatcher) {
        if (!TinyAsrNative.isLibraryLoaded()) {
            return@withContext Result.failure(
                IllegalStateException("TinyASR native library is missing in this APK build.")
            )
        }
        if (!wavFile.exists() || wavFile.length() <= WavUtils.HEADER_BYTES) {
            return@withContext Result.failure(IllegalArgumentException("Audio file is empty or missing."))
        }
        if (resolvedMap.isEmpty()) loadCatalog(forceRefresh = false)

        val pack = findResolvedPack(languageCode)
            ?: return@withContext Result.failure(IllegalArgumentException("Unsupported language: $languageCode"))
        val vad = resolvedMap[HELPER_VAD]
            ?: return@withContext Result.failure(IllegalStateException("Speech detector model info missing."))
        val para = resolvedMap[HELPER_PARA]

        val asrFile = File(modelsDir, pack.packFileName)
        val vadFile = File(modelsDir, vad.packFileName)
        if (!isValidModelFile(asrFile, 5_000_000L) || !isValidModelFile(vadFile, 100_000L)) {
            return@withContext Result.failure(IllegalStateException("Model pack is not downloaded yet."))
        }

        val paraFile = para?.let { File(modelsDir, it.packFileName) }
            ?.takeIf { isValidModelFile(it, 50_000L) }

        // Ensure model is loaded into RAM (reuses cached model across clips of same language pack)
        if (loadedHandle == 0L || loadedPackFileName != pack.packFileName) {
            unloadLocked()
            val errOut = arrayOfNulls<String>(1)
            val cores = Runtime.getRuntime().availableProcessors()
            val threads = min(4, max(2, cores / 2))
            val handle = TinyAsrNative.nativeLoadModels(
                asrPath = asrFile.absolutePath,
                vadPath = vadFile.absolutePath,
                paraPath = paraFile?.absolutePath,
                threads = threads,
                errOut = errOut
            )
            if (handle == 0L) {
                val reason = errOut[0] ?: "Could not load TinyASR model."
                return@withContext Result.failure(IllegalStateException(reason))
            }
            loadedHandle = handle
            loadedPackFileName = pack.packFileName
        }

        val pcm16k = WavUtils.readPcm16MonoAs16k(wavFile)
        if (pcm16k.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Could not decode audio samples."))
        }

        val errOut = arrayOfNulls<String>(1)
        val rawUtf8 = TinyAsrNative.nativeTranscribeFile(
            handle = loadedHandle,
            lang = pack.code,
            pcm16k = pcm16k,
            beam = 0, // default full-context beam width (4)
            errOut = errOut
        ) ?: return@withContext Result.failure(
            IllegalStateException(errOut[0] ?: "Transcription failed.")
        )

        val jsonText = rawUtf8.toString(Charsets.UTF_8)
        val transcript = parseTranscriptPieces(pack.code, jsonText)
        Result.success(transcript)
    }

    fun release() {
        engineExecutor.execute {
            unloadLocked()
        }
        engineExecutor.shutdown()
    }

    private fun unloadLocked() {
        if (loadedHandle != 0L) {
            try {
                TinyAsrNative.nativeFreeModels(loadedHandle)
            } catch (_: Throwable) {}
            loadedHandle = 0L
            loadedPackFileName = null
        }
    }

    private fun findResolvedPack(code: String): ResolvedPack? {
        resolvedMap[code]?.let { return it }
        val normalized = code.replace('_', '-').lowercase(Locale.ROOT)
        return resolvedMap.values.firstOrNull {
            it.code.replace('_', '-').lowercase(Locale.ROOT) == normalized
        }
    }

    private fun buildLanguageOptions(map: Map<String, ResolvedPack>): List<AsrLanguageOption> {
        val vadReady = map[HELPER_VAD]?.let {
            isValidModelFile(File(modelsDir, it.packFileName), 100_000L)
        } == true

        // Keep one primary row per base language (default variant first, per INTEGRATION.md)
        val seenBase = HashSet<String>()
        val list = ArrayList<AsrLanguageOption>()
        for ((code, pack) in map) {
            if (code in HELPER_CODES) continue
            val base = code.replace('_', '-').substringBefore('-').lowercase(Locale.ROOT)
            if (!seenBase.add(base)) continue
            val downloaded = vadReady && isValidModelFile(File(modelsDir, pack.packFileName), 5_000_000L)
            list.add(
                AsrLanguageOption(
                    code = code,
                    displayName = displayNameForCode(code),
                    packFileName = pack.packFileName,
                    downloadUrl = pack.modelUrl,
                    version = pack.version,
                    isDownloaded = downloaded,
                    sharedLanguages = pack.sharedLanguages
                )
            )
        }

        val deviceLang = Locale.getDefault().language.lowercase(Locale.ROOT)
        return list.sortedWith(
            compareByDescending<AsrLanguageOption> { it.isDownloaded }
                .thenBy { opt ->
                    val b = opt.code.substringBefore('-').lowercase(Locale.ROOT)
                    when (b) {
                        "en" -> 0
                        "bn" -> 1
                        deviceLang -> 2
                        "hi" -> 3
                        "ar" -> 4
                        "es" -> 5
                        else -> 10
                    }
                }
                .thenBy { it.displayName.lowercase(Locale.ROOT) }
        )
    }

    private fun parseTranscriptPieces(langCode: String, rawJson: String): ClipTranscript {
        val words = ArrayList<TranscriptWord>()
        val outer = JSONArray(rawJson)
        for (i in 0 until outer.length()) {
            val piece = outer.optJSONArray(i) ?: continue
            for (j in 0 until piece.length()) {
                val obj = piece.optJSONObject(j) ?: continue
                val text = obj.optString("text", "")
                if (text.isEmpty()) continue
                words.add(
                    TranscriptWord(
                        text = text,
                        startSec = obj.optDouble("start", 0.0),
                        endSec = obj.optDouble("end", 0.0),
                        join = obj.optBoolean("join", false)
                    )
                )
            }
        }

        val sb = StringBuilder()
        for (w in words) {
            if (w.text == "\n" || w.text == "\n\n") {
                if (sb.isNotEmpty()) sb.append(w.text)
            } else {
                if (sb.isNotEmpty() && !w.join && !sb.endsWith("\n") && !sb.endsWith(" ")) {
                    sb.append(' ')
                }
                sb.append(w.text)
            }
        }

        return ClipTranscript(
            languageCode = langCode,
            text = sb.toString().trim(),
            words = words,
            createdAt = System.currentTimeMillis()
        )
    }

    private fun fetchRemoteCatalog(): List<CatalogEntry> {
        return try {
            val conn = openConnectionFollowingRedirects(MODELS_CATALOG_URL)
            try {
                val raw = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val parsed = parseCatalogJson(raw)
                if (parsed.isNotEmpty()) {
                    catalogCacheFile.writeText(raw, Charsets.UTF_8)
                }
                parsed
            } finally {
                conn.disconnect()
            }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun parseCachedCatalog(): List<CatalogEntry> {
        if (!catalogCacheFile.exists()) return emptyList()
        return try {
            parseCatalogJson(catalogCacheFile.readText(Charsets.UTF_8))
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun parseCatalogJson(raw: String): List<CatalogEntry> {
        val arr = JSONArray(raw)
        val out = ArrayList<CatalogEntry>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val langsArr = obj.optJSONArray("languages") ?: continue
            val langs = ArrayList<String>(langsArr.length())
            for (j in 0 until langsArr.length()) {
                val code = langsArr.optString(j, "").trim()
                if (code.isNotEmpty()) langs.add(code)
            }
            val url = obj.optString("model", "").trim()
            val ver = obj.optInt("version", 10)
            if (langs.isNotEmpty() && url.isNotEmpty()) {
                out.add(CatalogEntry(langs, url, ver))
            }
        }
        return out
    }

    private fun unpackedFileNameForUrl(url: String): String {
        val rawName = url.substringAfterLast('/').substringBefore('?')
        return if (rawName.endsWith(".gz", ignoreCase = true)) {
            rawName.dropLast(3)
        } else {
            rawName
        }
    }

    private fun isValidModelFile(file: File, minBytes: Long): Boolean {
        return file.exists() && file.length() >= minBytes
    }

    private fun downloadAndGunzip(
        url: String,
        dstFile: File,
        onProgress: (Float) -> Unit
    ) {
        modelsDir.mkdirs()
        val gzTmp = File(modelsDir, "${dstFile.name}.gz.tmp")
        val outTmp = File(modelsDir, "${dstFile.name}.tmp")
        if (gzTmp.exists()) gzTmp.delete()
        if (outTmp.exists()) outTmp.delete()

        try {
            val conn = openConnectionFollowingRedirects(url)
            try {
                val totalBytes = conn.contentLengthLong
                var downloaded = 0L
                val buf = ByteArray(32 * 1024)
                BufferedInputStream(conn.inputStream, 32 * 1024).use { input ->
                    BufferedOutputStream(FileOutputStream(gzTmp), 32 * 1024).use { output ->
                        while (true) {
                            val read = input.read(buf)
                            if (read <= 0) break
                            output.write(buf, 0, read)
                            downloaded += read
                            if (totalBytes > 0L) {
                                onProgress((downloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 0.95f))
                            }
                        }
                        output.flush()
                    }
                }
            } finally {
                conn.disconnect()
            }

            onProgress(-1f)
            if (url.endsWith(".gz", ignoreCase = true)) {
                val buf = ByteArray(32 * 1024)
                GZIPInputStream(BufferedInputStream(FileInputStream(gzTmp), 32 * 1024)).use { gis ->
                    BufferedOutputStream(FileOutputStream(outTmp), 32 * 1024).use { fos ->
                        while (true) {
                            val read = gis.read(buf)
                            if (read <= 0) break
                            fos.write(buf, 0, read)
                        }
                        fos.flush()
                    }
                }
                gzTmp.delete()
            } else {
                if (!gzTmp.renameTo(outTmp)) {
                    gzTmp.copyTo(outTmp, overwrite = true)
                    gzTmp.delete()
                }
            }

            if (dstFile.exists()) dstFile.delete()
            if (!outTmp.renameTo(dstFile)) {
                outTmp.copyTo(dstFile, overwrite = true)
                outTmp.delete()
            }
        } catch (t: Throwable) {
            if (gzTmp.exists()) gzTmp.delete()
            if (outTmp.exists()) outTmp.delete()
            throw t
        }
    }

    private fun openConnectionFollowingRedirects(startUrl: String): HttpURLConnection {
        var currentUrl = startUrl
        var redirects = 0
        while (redirects < 6) {
            val conn = (URI(currentUrl).toURL().openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 20_000
                readTimeout = 60_000
                setRequestProperty("User-Agent", "PulseRecorder-Android/1.1")
            }
            val code = conn.responseCode
            if (code in 301..308 && code != 304) {
                val loc = conn.getHeaderField("Location")
                conn.disconnect()
                if (loc.isNullOrBlank()) {
                    throw IllegalStateException("Empty redirect location ($code)")
                }
                currentUrl = URI(currentUrl).resolve(loc).toString()
                redirects++
                continue
            }
            if (code !in 200..299) {
                conn.disconnect()
                throw IllegalStateException("Download failed (HTTP $code)")
            }
            return conn
        }
        throw IllegalStateException("Too many redirects downloading model")
    }

    private fun saveInstalledMeta(fileName: String, url: String, version: Int) {
        try {
            val root = if (metaFile.exists()) JSONObject(metaFile.readText(Charsets.UTF_8)) else JSONObject()
            root.put(fileName, JSONObject().apply {
                put("url", url)
                put("version", version)
                put("installedAt", System.currentTimeMillis())
            })
            metaFile.writeText(root.toString(), Charsets.UTF_8)
        } catch (_: Throwable) {}
    }

    private fun removeInstalledMeta(fileName: String) {
        try {
            if (!metaFile.exists()) return
            val root = JSONObject(metaFile.readText(Charsets.UTF_8))
            root.remove(fileName)
            metaFile.writeText(root.toString(), Charsets.UTF_8)
        } catch (_: Throwable) {}
    }
}
