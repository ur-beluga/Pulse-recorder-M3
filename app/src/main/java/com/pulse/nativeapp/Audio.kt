package com.pulse.nativeapp

import android.app.*
import android.content.Context
import android.content.Intent
import android.media.*
import android.os.*
import androidx.compose.runtime.*
import java.io.File
import java.nio.ByteBuffer

// Recorder lives here so it survives screen rotation
object Rec {
    private var recorder: MediaRecorder? = null
    var file: File? = null
        private set
    private var banked = 0L
    private var since = 0L
    var active by mutableStateOf(false)
        private set
    var paused by mutableStateOf(false)
        private set
    val levels = mutableStateListOf<Float>()

    fun elapsed() = banked + if (active && !paused) SystemClock.elapsedRealtime() - since else 0

    fun start(context: Context) {
        val out = File(context.filesDir, "Note ${System.currentTimeMillis()}.m4a")
        @Suppress("DEPRECATION")
        val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context.applicationContext) else MediaRecorder()
        try {
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioEncodingBitRate(96000)
            r.setAudioSamplingRate(44100)
            r.setOutputFile(out.path)
            r.prepare()
            r.start()
        } catch (e: Exception) {
            r.release()
            out.delete()
            return
        }
        recorder = r
        file = out
        banked = 0
        since = SystemClock.elapsedRealtime()
        levels.clear()
        paused = false
        active = true
        context.startForegroundService(Intent(context, RecService::class.java))
    }

    fun togglePause() {
        val r = recorder ?: return
        if (paused) {
            r.resume()
            since = SystemClock.elapsedRealtime()
        } else {
            r.pause()
            banked = elapsed()
        }
        paused = !paused
    }

    fun stop(context: Context) {
        val r = recorder ?: return
        if (runCatching { r.stop() }.isFailure) file?.delete()
        r.release()
        recorder = null
        active = false
        context.stopService(Intent(context, RecService::class.java))
    }

    fun sample() {
        if (!active || paused) return
        levels.add((recorder?.maxAmplitude ?: 0) / 32767f)
        if (levels.size > 48) levels.removeAt(0)
    }
}

class RecService : Service() {
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel("rec", "Recording", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE)
        startForeground(1, Notification.Builder(this, "rec")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Pulse is recording")
            .setContentIntent(open)
            .build())
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null
}

fun durationMs(file: File): Long = runCatching {
    val m = MediaMetadataRetriever()
    try {
        m.setDataSource(file.path)
        m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong()
    } finally {
        m.release()
    }
}.getOrDefault(0L)

// Copies the selected part without re-encoding, so there is no quality loss
fun trim(source: File, startMs: Long, endMs: Long): Boolean {
    var target = File(source.parentFile, "${source.nameWithoutExtension} (trimmed).m4a")
    var n = 2
    while (target.exists()) target = File(source.parentFile, "${source.nameWithoutExtension} (trimmed ${n++}).m4a")
    val extractor = MediaExtractor()
    var muxer: MediaMuxer? = null
    return try {
        extractor.setDataSource(source.path)
        val format = extractor.getTrackFormat(0)
        extractor.selectTrack(0)
        val out = MediaMuxer(target.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        muxer = out
        val track = out.addTrack(format)
        out.start()
        extractor.seekTo(startMs * 1000, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
        val first = extractor.sampleTime
        val buffer = ByteBuffer.allocate(256 * 1024)
        val info = MediaCodec.BufferInfo()
        while (extractor.sampleTime in 0..endMs * 1000) {
            val size = extractor.readSampleData(buffer, 0)
            if (size < 0) break
            info.set(0, size, extractor.sampleTime - first, MediaCodec.BUFFER_FLAG_KEY_FRAME)
            out.writeSampleData(track, buffer, info)
            extractor.advance()
        }
        out.stop()
        true
    } catch (e: Exception) {
        target.delete()
        false
    } finally {
        runCatching { muxer?.release() }
        extractor.release()
    }
}
