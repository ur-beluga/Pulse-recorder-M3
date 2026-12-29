package com.pulse.recorder

import android.app.Application
import com.pulse.recorder.audio.RecordingService

class PulseApp : Application() {
    override fun onCreate() {
        super.onCreate()
        RecordingService.createChannel(this)
    }
}
