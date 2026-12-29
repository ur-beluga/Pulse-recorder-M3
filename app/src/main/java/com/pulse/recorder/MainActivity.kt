package com.pulse.recorder

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.pulse.recorder.ui.PulseRoot
import com.pulse.recorder.viewmodel.PulseViewModel
import kotlinx.coroutines.flow.collectLatest

class MainActivity : ComponentActivity() {

    private val viewModel: PulseViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            var askedNotifThisSession by remember { mutableStateOf(false) }
            var warnedNotifBlocked by remember { mutableStateOf(false) }

            fun checkAndHintIfNotificationsBlocked() {
                if (!warnedNotifBlocked && !NotificationManagerCompat.from(this@MainActivity).areNotificationsEnabled()) {
                    warnedNotifBlocked = true
                    viewModel.showNotificationSettingsHint()
                }
            }

            val permissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestMultiplePermissions()
            ) { results ->
                val micGranted = results[Manifest.permission.RECORD_AUDIO] == true ||
                    ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
                    PackageManager.PERMISSION_GRANTED
                if (micGranted) {
                    viewModel.startRecording()
                    checkAndHintIfNotificationsBlocked()
                } else {
                    viewModel.showMessage("Microphone permission is needed to record", durationMs = 4000L)
                }
            }

            LaunchedEffect(Unit) {
                viewModel.shareEvents.collectLatest { intent ->
                    try {
                        startActivity(intent)
                    } catch (_: Throwable) {}
                }
            }

            PulseRoot(
                viewModel = viewModel,
                onRequestMicAndStart = {
                    val micGranted = ContextCompat.checkSelfPermission(
                        this,
                        Manifest.permission.RECORD_AUDIO
                    ) == PackageManager.PERMISSION_GRANTED

                    val notifGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                        ContextCompat.checkSelfPermission(
                            this,
                            Manifest.permission.POST_NOTIFICATIONS
                        ) == PackageManager.PERMISSION_GRANTED

                    if (micGranted && (notifGranted || askedNotifThisSession)) {
                        viewModel.startRecording()
                        checkAndHintIfNotificationsBlocked()
                    } else {
                        val perms = buildList {
                            if (!micGranted) add(Manifest.permission.RECORD_AUDIO)
                            if (!notifGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                askedNotifThisSession = true
                                add(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        }
                        permissionLauncher.launch(perms.toTypedArray())
                    }
                }
            )
        }
    }
}
