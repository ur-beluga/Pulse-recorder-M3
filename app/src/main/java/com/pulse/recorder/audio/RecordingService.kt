package com.pulse.recorder.audio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.pulse.recorder.MainActivity
import com.pulse.recorder.R

/**
 * Keeps microphone recording alive when the screen turns off or Pulse is
 * backgrounded, holding a PARTIAL_WAKE_LOCK while actively recording.
 */
class RecordingService : Service() {

    companion object {
        const val CHANNEL_ID = "pulse_recording_channel"
        private const val NOTIF_ID = 1001
        private const val ACTION_START = "com.pulse.recorder.ACTION_START"
        private const val ACTION_PAUSE = "com.pulse.recorder.ACTION_PAUSE"
        private const val ACTION_STOP = "com.pulse.recorder.ACTION_STOP"

        fun createChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(NotificationManager::class.java)
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.notif_channel_name),
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = context.getString(R.string.notif_channel_desc)
                    setShowBadge(false)
                }
                nm.createNotificationChannel(channel)
            }
        }

        fun startRecordingMode(context: Context) {
            val intent = Intent(context, RecordingService::class.java).setAction(ACTION_START)
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (_: Throwable) {}
        }

        fun setPausedMode(context: Context) {
            val intent = Intent(context, RecordingService::class.java).setAction(ACTION_PAUSE)
            try {
                context.startService(intent)
            } catch (_: Throwable) {}
        }

        fun stopService(context: Context) {
            val intent = Intent(context, RecordingService::class.java).setAction(ACTION_STOP)
            try {
                context.stopService(intent)
            } catch (_: Throwable) {}
        }
    }

    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                acquireWakeLock()
                promoteForeground(isPaused = false)
            }
            ACTION_PAUSE -> {
                releaseWakeLock()
                promoteForeground(isPaused = true)
            }
            ACTION_STOP -> {
                releaseWakeLock()
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun promoteForeground(isPaused: Boolean) {
        val notification = buildNotification(isPaused)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceCompat.startForeground(
                    this,
                    NOTIF_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                )
            } else {
                startForeground(NOTIF_ID, notification)
            }
        } catch (_: Throwable) {
            // If foreground promotion fails on restricted OEM states, audio capture still runs in-process
        }
    }

    private fun buildNotification(isPaused: Boolean): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(if (isPaused) "Pulse — Paused" else "Pulse — Recording")
            .setContentText(
                if (isPaused) "Tap to resume or finish your recording"
                else "Microphone active · Tap to return"
            )
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(pi)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun acquireWakeLock() {
        try {
            if (wakeLock == null) {
                val pm = getSystemService(PowerManager::class.java)
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "PulseRecorder::RecordingLock")
                    .apply { setReferenceCounted(false) }
            }
            if (wakeLock?.isHeld == false) {
                wakeLock?.acquire(4 * 60 * 60 * 1000L) // 4h safety cap
            }
        } catch (_: Throwable) {}
    }

    private fun releaseWakeLock() {
        try {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        } catch (_: Throwable) {}
    }

    override fun onDestroy() {
        releaseWakeLock()
        super.onDestroy()
    }
}
