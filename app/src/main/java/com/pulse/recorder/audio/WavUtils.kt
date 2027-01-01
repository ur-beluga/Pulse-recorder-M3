package com.pulse.recorder.audio

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

object WavUtils {
    const val SAMPLE_RATE = 22050
    const val CHANNELS = 1
    const val BITS_PER_SAMPLE = 16
    const val HEADER_BYTES = 44
    const val MIN_TRIM_SEC = 0.5

    data class DecodedWave(
        val wave: List<Float>,
        val peaks: List<Float>,
        val durationSec: Double
    )

    fun buildHeader(pcmDataBytes: Long, sampleRate: Int = SAMPLE_RATE): ByteArray {
        val byteRate = sampleRate * CHANNELS * (BITS_PER_SAMPLE / 8)
        val blockAlign = CHANNELS * (BITS_PER_SAMPLE / 8)
        val riffChunkSize = (36L + pcmDataBytes).coerceAtMost(0xFFFFFFFFL).toInt()
        val dataSize = pcmDataBytes.coerceAtMost(0xFFFFFFFFL).toInt()

        val buf = ByteBuffer.allocate(HEADER_BYTES).order(ByteOrder.LITTLE_ENDIAN)
        buf.put("RIFF".toByteArray(Charsets.US_ASCII))
        buf.putInt(riffChunkSize)
        buf.put("WAVE".toByteArray(Charsets.US_ASCII))
        buf.put("fmt ".toByteArray(Charsets.US_ASCII))
        buf.putInt(16) // PCM chunk size
        buf.putShort(1) // PCM format
        buf.putShort(CHANNELS.toShort())
        buf.putInt(sampleRate)
        buf.putInt(byteRate)
        buf.putShort(blockAlign.toShort())
        buf.putShort(BITS_PER_SAMPLE.toShort())
        buf.put("data".toByteArray(Charsets.US_ASCII))
        buf.putInt(dataSize)
        return buf.array()
    }

    /**
     * Patches the WAV RIFF + data length fields in place so even an interrupted
     * recording becomes a valid, playable WAV file.
     */
    fun repairWavHeader(file: File, sampleRate: Int = SAMPLE_RATE): Long {
        if (!file.exists() || file.length() <= HEADER_BYTES) return 0L
        var pcmBytes = file.length() - HEADER_BYTES
        // Align to 16-bit sample boundary
        if (pcmBytes % 2L != 0L) pcmBytes -= 1L
        RandomAccessFile(file, "rw").use { raf ->
            if (raf.length() != HEADER_BYTES + pcmBytes) {
                raf.setLength(HEADER_BYTES + pcmBytes)
            }
            raf.seek(0L)
            raf.write(buildHeader(pcmBytes, sampleRate))
        }
        return pcmBytes
    }

    fun readSampleRate(file: File): Int {
        if (!file.exists() || file.length() < HEADER_BYTES) return SAMPLE_RATE
        return try {
            val header = ByteArray(HEADER_BYTES)
            FileInputStream(file).use { it.read(header) }
            val sr = ByteBuffer.wrap(header, 24, 4).order(ByteOrder.LITTLE_ENDIAN).int
            if (sr in 8000..96000) sr else SAMPLE_RATE
        } catch (_: Exception) {
            SAMPLE_RATE
        }
    }

    fun readPcm16Mono(file: File): Pair<FloatArray, Int> {
        if (!file.exists() || file.length() <= HEADER_BYTES) {
            return FloatArray(0) to SAMPLE_RATE
        }
        val sampleRate = readSampleRate(file)
        val pcmBytes = (file.length() - HEADER_BYTES).coerceAtLeast(0L)
        val sampleCount = (pcmBytes / 2L).toInt()
        val samples = FloatArray(sampleCount)
        val chunk = ByteArray(16384)
        var outIdx = 0

        BufferedInputStream(FileInputStream(file)).use { bis ->
            var skipped = 0L
            while (skipped < HEADER_BYTES) {
                val s = bis.skip(HEADER_BYTES - skipped)
                if (s <= 0) break
                skipped += s
            }
            while (outIdx < sampleCount) {
                val read = bis.read(chunk)
                if (read <= 0) break
                val pairs = min(read / 2, sampleCount - outIdx)
                for (i in 0 until pairs) {
                    val lo = chunk[i * 2].toInt() and 0xFF
                    val hi = chunk[i * 2 + 1].toInt()
                    val s16 = (hi shl 8) or lo
                    samples[outIdx++] = (s16 / 32768f).coerceIn(-1f, 1f)
                }
            }
        }
        return samples to sampleRate
    }

    fun writeFloatSamplesToWav(
        samples: FloatArray,
        startIdx: Int,
        endIdx: Int,
        dstFile: File,
        sampleRate: Int = SAMPLE_RATE
    ) {
        val safeStart = startIdx.coerceIn(0, samples.size)
        val safeEnd = endIdx.coerceIn(safeStart, samples.size)
        val count = safeEnd - safeStart
        val pcmBytes = count.toLong() * 2L
        dstFile.parentFile?.mkdirs()

        BufferedOutputStream(FileOutputStream(dstFile), 16384).use { bos ->
            bos.write(buildHeader(pcmBytes, sampleRate))
            val outBuf = ByteArray(8192)
            var pos = 0
            for (i in safeStart until safeEnd) {
                val clamped = samples[i].coerceIn(-1f, 1f)
                val s16 = (if (clamped < 0f) clamped * 32768f else clamped * 32767f).toInt()
                outBuf[pos++] = (s16 and 0xFF).toByte()
                outBuf[pos++] = ((s16 shr 8) and 0xFF).toByte()
                if (pos == outBuf.size) {
                    bos.write(outBuf, 0, pos)
                    pos = 0
                }
            }
            if (pos > 0) bos.write(outBuf, 0, pos)
            bos.flush()
        }
    }

    fun makeWave(raw: List<Float>, bins: Int = 72): List<Float> {
        if (raw.isEmpty()) return List(bins) { 0.12f }
        val out = FloatArray(bins)
        val step = raw.size.toFloat() / bins
        var top = 1e-6f
        for (i in 0 until bins) {
            val s = floor(i * step).toInt()
            val e = max(s + 1, floor((i + 1) * step).toInt())
            var mx = 0f
            for (j in s until min(e, raw.size)) {
                if (raw[j] > mx) mx = raw[j]
            }
            out[i] = mx
            if (mx > top) top = mx
        }
        return out.map { (it / top).coerceIn(0.08f, 1f) }
    }

    fun downsamplePeaks(raw: List<Float>, count: Int = 12): List<Float> {
        if (raw.isEmpty()) return List(count) { 0.35f }
        val out = ArrayList<Float>(count)
        val step = raw.size.toFloat() / count
        for (i in 0 until count) {
            val s = floor(i * step).toInt()
            val e = max(s + 1, floor((i + 1) * step).toInt())
            var sum = 0f
            var n = 0
            for (j in s until min(e, raw.size)) {
                sum += raw[j]
                n++
            }
            val avg = if (n > 0) sum / n else 0.2f
            out.add(avg.coerceIn(0.2f, 1f))
        }
        return out
    }

    fun computeWaveFromWav(file: File, waveBins: Int = 72, peakCount: Int = 12): DecodedWave? {
        if (!file.exists() || file.length() <= HEADER_BYTES) return null
        return try {
            val sampleRate = readSampleRate(file)
            val totalSamples = ((file.length() - HEADER_BYTES) / 2L).toInt()
            if (totalSamples <= 0) return null

            val sumSq = DoubleArray(waveBins)
            val counts = IntArray(waveBins)
            val chunk = ByteArray(16384)
            var sampleIdx = 0

            BufferedInputStream(FileInputStream(file), 16384).use { bis ->
                var skipped = 0L
                while (skipped < HEADER_BYTES) {
                    val s = bis.skip(HEADER_BYTES - skipped)
                    if (s <= 0) break
                    skipped += s
                }
                while (sampleIdx < totalSamples) {
                    val read = bis.read(chunk)
                    if (read <= 0) break
                    val pairs = min(read / 2, totalSamples - sampleIdx)
                    for (i in 0 until pairs) {
                        val lo = chunk[i * 2].toInt() and 0xFF
                        val hi = chunk[i * 2 + 1].toInt()
                        val v = ((hi shl 8) or lo) / 32768.0
                        val bin = ((sampleIdx.toLong() * waveBins) / totalSamples).toInt()
                            .coerceIn(0, waveBins - 1)
                        sumSq[bin] += v * v
                        counts[bin]++
                        sampleIdx++
                    }
                }
            }

            val rms = FloatArray(waveBins) { i ->
                if (counts[i] > 0) sqrt(sumSq[i] / counts[i]).toFloat() else 0f
            }
            val top = max(rms.maxOrNull() ?: 0f, 1e-6f)
            val wave = rms.map { v ->
                val norm = (v / top).coerceIn(0f, 1f)
                norm.toDouble().pow(0.72).toFloat().coerceIn(0.08f, 1f)
            }
            val peaks = downsamplePeaks(wave, peakCount)
            val durationSec = totalSamples.toDouble() / sampleRate.toDouble()
            DecodedWave(wave = wave, peaks = peaks, durationSec = durationSec)
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Exact port of Cut Silence from Pulse web prototype (threshold = max(0.02, peak * 0.08),
     * 0.15s margin on each side, enforcing MIN_TRIM_SEC).
     */
    fun detectNonSilenceBounds(
        samples: FloatArray,
        sampleRate: Int,
        maxSec: Double
    ): Pair<Double, Double>? {
        if (samples.isEmpty()) return null
        var peak = 0f
        for (v in samples) {
            val av = abs(v)
            if (av > peak) peak = av
        }
        val limit = max(0.02f, peak * 0.08f)
        var a = 0
        var b = samples.size - 1
        while (a < b && abs(samples[a]) < limit) a++
        while (b > a && abs(samples[b]) < limit) b--
        if (b - a < sampleRate * MIN_TRIM_SEC) return null

        var start = max(0.0, a.toDouble() / sampleRate - 0.15)
        var end = min(maxSec, b.toDouble() / sampleRate + 0.15)
        if (end - start < MIN_TRIM_SEC) {
            end = min(maxSec, start + MIN_TRIM_SEC)
            start = max(0.0, end - MIN_TRIM_SEC)
        }
        return start to end
    }

    /**
     * Reads a 16-bit mono WAV file and resamples to 16 kHz mono float [-1, 1] for TinyASR.
     */
    fun readPcm16MonoAs16k(file: File): FloatArray {
        val (src, srcRate) = readPcm16Mono(file)
        if (src.isEmpty()) return FloatArray(0)
        if (srcRate == 16000) return src
        val ratio = srcRate.toDouble() / 16000.0
        val outLen = max(1, (src.size.toDouble() / ratio).toInt())
        val out = FloatArray(outLen)
        val lastIdx = src.size - 1
        for (i in 0 until outLen) {
            val pos = i * ratio
            val idx = pos.toInt().coerceIn(0, lastIdx)
            val next = min(idx + 1, lastIdx)
            val frac = (pos - idx).toFloat()
            out[i] = src[idx] + (src[next] - src[idx]) * frac
        }
        return out
    }
}
