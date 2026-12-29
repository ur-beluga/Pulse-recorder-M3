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
import com.pulse.recorder.model.Formatters
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * Foreground microphone service that displays an immediate, interactive live recording bar
 * in the phone's notification shade (live timer + Pause/Resume, Flag, and Stop buttons) and
 * keeps audio capture alive with a PARTIAL_WAKE_LOCK while actively recording.
 */
class RecordingService : Service() {

    enum class NotificationCommand {
        TOGGLE_PAUSE,
        ADD_FLAG,
        STOP_AND_SAVE
    }

    companion object {
        private const val LEGACY_CHANNEL_ID = "pulse_recording_channel"
        const val CHANNEL_ID = "pulse_recording_live_v2"
        private const val NOTIF_ID = 1001

        private const val ACTION_START = "com.pulse.recorder.ACTION_START"
        private const val ACTION_PAUSE = "com.pulse.recorder.ACTION_PAUSE"
        private const val ACTION_UPDATE = "com.pulse.recorder.ACTION_UPDATE"
        private const val ACTION_STOP = "com.pulse.recorder.ACTION_STOP"

        private const val ACTION_CMD_TOGGLE_PAUSE = "com.pulse.recorder.CMD_TOGGLE_PAUSE"
        private const val ACTION_CMD_ADD_FLAG = "com.pulse.recorder.CMD_ADD_FLAG"
        private const val ACTION_CMD_STOP = "com.pulse.recorder.CMD_STOP"

        private const val EXTRA_IS_PAUSED = "extra_is_paused"
        private const val EXTRA_ELAPSED_MS = "extra_elapsed_ms"
        private const val EXTRA_FLAG_COUNT = "extra_flag_count"
        private const val EXTRA_ACCENT_COLOR = "extra_accent_color"

        private const val DEFAULT_ACCENT_COLOR = 0xFFB51E4D.toInt()

        @Volatile
        private var isForegroundActive: Boolean = false

        private val _commands = MutableSharedFlow<NotificationCommand>(extraBufferCapacity = 8)
        val commands: SharedFlow<NotificationCommand> = _commands.asSharedFlow()

        fun createChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(NotificationManager::class.java) ?: return
                try {
                    nm.deleteNotificationChannel(LEGACY_CHANNEL_ID)
                } catch (_: Throwable) {}

                val channel = NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.notif_channel_name),
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = context.getString(R.string.notif_channel_desc)
                    setSound(null, null)
                    enableVibration(false)
                    enableLights(false)
                    setShowBadge(false)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                }
                nm.createNotificationChannel(channel)
            }
        }

        fun startRecordingMode(
            context: Context,
            elapsedMs: Long = 0L,
            flagCount: Int = 0,
            accentColor: Int = DEFAULT_ACCENT_COLOR
        ) {
            createChannel(context)
            val intent = Intent(context, RecordingService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_ELAPSED_MS, elapsedMs)
                putExtra(EXTRA_FLAG_COUNT, flagCount)
                putExtra(EXTRA_ACCENT_COLOR, accentColor)
            }
            dispatchServiceIntent(context, intent, preferForegroundStart = !isForegroundActive)
        }

        fun setPausedMode(
            context: Context,
            elapsedMs: Long = 0L,
            flagCount: Int = 0,
            accentColor: Int = DEFAULT_ACCENT_COLOR
        ) {
            createChannel(context)
            val intent = Intent(context, RecordingService::class.java).apply {
                action = ACTION_PAUSE
                putExtra(EXTRA_ELAPSED_MS, elapsedMs)
                putExtra(EXTRA_FLAG_COUNT, flagCount)
                putExtra(EXTRA_ACCENT_COLOR, accentColor)
            }
            dispatchServiceIntent(context, intent, preferForegroundStart = false)
        }

        fun updateMetadata(
            context: Context,
            isPaused: Boolean,
            elapsedMs: Long,
            flagCount: Int,
            accentColor: Int = DEFAULT_ACCENT_COLOR
        ) {
            if (!isForegroundActive) return
            val intent = Intent(context, RecordingService::class.java).apply {
                action = ACTION_UPDATE
                putExtra(EXTRA_IS_PAUSED, isPaused)
                putExtra(EXTRA_ELAPSED_MS, elapsedMs)
                putExtra(EXTRA_FLAG_COUNT, flagCount)
                putExtra(EXTRA_ACCENT_COLOR, accentColor)
            }
            dispatchServiceIntent(context, intent, preferForegroundStart = false)
        }

        fun stopService(context: Context) {
            isForegroundActive = false
            try {
                val nm = context.getSystemService(NotificationManager::class.java)
                nm?.cancel(NOTIF_ID)
            } catch (_: Throwable) {}
            try {
                context.stopService(Intent(context, RecordingService::class.java).setAction(ACTION_STOP))
            } catch (_: Throwable) {}
        }

        private fun dispatchServiceIntent(context: Context, intent: Intent, preferForegroundStart: Boolean) {
            try {
                if (preferForegroundStart) {
                    ContextCompat.startForegroundService(context, intent)
                } else {
                    context.startService(intent)
                }
            } catch (_: Throwable) {
                try {
                    ContextCompat.startForegroundService(context, intent)
                } catch (_: Throwable) {}
            }
        }
    }

    private var wakeLock: PowerManager.WakeLock? = null
    private var lastPaused: Boolean = false
    private var lastElapsedMs: Long = 0L
    private var lastFlagCount: Int = 0
    private var lastAccentColor: Int = DEFAULT_ACCENT_COLOR

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        createChannel(this)

        when (intent?.action) {
            ACTION_START -> {
                lastPaused = false
                lastElapsedMs = intent.getLongExtra(EXTRA_ELAPSED_MS, 0L).coerceAtLeast(0L)
                lastFlagCount = intent.getIntExtra(EXTRA_FLAG_COUNT, 0).coerceAtLeast(0)
                lastAccentColor = intent.getIntExtra(EXTRA_ACCENT_COLOR, DEFAULT_ACCENT_COLOR)
                acquireWakeLock()
                promoteForeground()
            }

            ACTION_PAUSE -> {
                lastPaused = true
                lastElapsedMs = intent.getLongExtra(EXTRA_ELAPSED_MS, lastElapsedMs).coerceAtLeast(0L)
                lastFlagCount = intent.getIntExtra(EXTRA_FLAG_COUNT, lastFlagCount).coerceAtLeast(0)
                lastAccentColor = intent.getIntExtra(EXTRA_ACCENT_COLOR, lastAccentColor)
                releaseWakeLock()
                promoteForeground()
            }

            ACTION_UPDATE -> {
                lastPaused = intent.getBooleanExtra(EXTRA_IS_PAUSED, lastPaused)
                lastElapsedMs = intent.getLongExtra(EXTRA_ELAPSED_MS, lastElapsedMs).coerceAtLeast(0L)
                lastFlagCount = intent.getIntExtra(EXTRA_FLAG_COUNT, lastFlagCount).coerceAtLeast(0)
                lastAccentColor = intent.getIntExtra(EXTRA_ACCENT_COLOR, lastAccentColor)
                promoteForeground()
            }

            ACTION_STOP -> {
                stopAndCleanUp()
            }

            ACTION_CMD_TOGGLE_PAUSE -> {
                _commands.tryEmit(NotificationCommand.TOGGLE_PAUSE)
            }

            ACTION_CMD_ADD_FLAG -> {
                _commands.tryEmit(NotificationCommand.ADD_FLAG)
            }

            ACTION_CMD_STOP -> {
                if (_commands.subscriptionCount.value > 0) {
                    _commands.tryEmit(NotificationCommand.STOP_AND_SAVE)
                } else {
                    stopAndCleanUp()
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun promoteForeground() {
        val notification = buildNotification(
            isPaused = lastPaused,
            elapsedMs = lastElapsedMs,
            flagCount = lastFlagCount,
            accentColor = lastAccentColor
        )
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                ServiceCompat.startForeground(
                    this,
                    NOTIF_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                )
            } else {
                startForeground(NOTIF_ID, notification)
            }
            isForegroundActive = true
        } catch (_: Throwable) {
            // Fallback: try updating notification directly if already promoted
            try {
                val nm = getSystemService(NotificationManager::class.java)
                nm?.notify(NOTIF_ID, notification)
            } catch (_: Throwable) {}
        }
    }

    private fun stopAndCleanUp() {
        isForegroundActive = false
        releaseWakeLock()
        try {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        } catch (_: Throwable) {}
        try {
            val nm = getSystemService(NotificationManager::class.java)
            nm?.cancel(NOTIF_ID)
        } catch (_: Throwable) {}
        stopSelf()
    }

    private fun buildNotification(
        isPaused: Boolean,
        elapsedMs: Long,
        flagCount: Int,
        accentColor: Int
    ): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPi = PendingIntent.getActivity(
            this,
            100,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val togglePausePi = serviceActionPendingIntent(ACTION_CMD_TOGGLE_PAUSE, 101)
        val flagPi = serviceActionPendingIntent(ACTION_CMD_ADD_FLAG, 102)
        val stopPi = serviceActionPendingIntent(ACTION_CMD_STOP, 103)

        val flagText = when {
            flagCount <= 0 -> null
            flagCount == 1 -> "1 flag"
            else -> "$flagCount flags"
        }

        val title = if (isPaused) {
            "Paused · ${Formatters.formatSec(elapsedMs / 1000.0)}"
        } else {
            "Recording"
        }

        val body = if (isPaused) {
            if (flagText != null) "$flagText · Tap Resume or Stop"
            else "Tap Resume to continue or Stop to save"
        } else {
            if (flagText != null) "$flagText · Tap to return to Pulse"
            else "Microphone active · Tap to return to Pulse"
        }

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif_mic)
            .setColor(accentColor)
            .setContentTitle(title)
            .setContentText(body)
            .setOngoing(true)
            .setAutoCancel(false)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(openPi)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(
                if (isPaused) R.drawable.ic_notif_play else R.drawable.ic_notif_pause,
                if (isPaused) "Resume" else "Pause",
                togglePausePi
            )
            .addAction(
                R.drawable.ic_notif_flag,
                "Flag",
                flagPi
            )
            .addAction(
                R.drawable.ic_notif_stop,
                "Stop",
                stopPi
            )

        if (!isPaused) {
            builder
                .setShowWhen(true)
                .setUsesChronometer(true)
                .setWhen(System.currentTimeMillis() - elapsedMs)
        } else {
            builder
                .setShowWhen(false)
                .setUsesChronometer(false)
        }

        return builder.build()
    }

    private fun serviceActionPendingIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, RecordingService::class.java).setAction(action)
        return PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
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
        isForegroundActive = false
        releaseWakeLock()
        try {
            val nm = getSystemService(NotificationManager::class.java)
            nm?.cancel(NOTIF_ID)
        } catch (_: Throwable) {}
        super.onDestroy()
    }
}
