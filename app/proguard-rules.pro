# Keep Pulse data models and audio effects intact
-keep class com.pulse.recorder.model.** { *; }
-dontwarn android.media.audiofx.**
-keep class com.pulse.recorder.asr.TinyAsrNative { *; }
