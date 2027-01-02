package com.pulse.recorder

import android.app.Application
import com.pulse.recorder.audio.RecordingService
import com.pulse.recorder.util.AppUpdateChecker

class PulseApp : Application() {
    override fun onCreate() {
        super.onCreate()
        RecordingService.createChannel(this)
        AppUpdateChecker.createChannel(this)
    }
}
