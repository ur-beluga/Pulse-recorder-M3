package com.pulse.recorder.asr

internal object TinyAsrNative {
    private val loaded: Boolean = try {
        System.loadLibrary("pulse_tinyasr")
        true
    } catch (_: Throwable) {
        false
    }

    fun isLibraryLoaded(): Boolean = loaded && try {
        nativeIsAvailable()
    } catch (_: Throwable) {
        false
    }

    fun apiVersion(): Int = if (loaded) {
        try {
            nativeVersion()
        } catch (_: Throwable) {
            10
        }
    } else {
        10
    }

    @JvmStatic
    external fun nativeIsAvailable(): Boolean

    @JvmStatic
    external fun nativeVersion(): Int

    @JvmStatic
    external fun nativeLoadModels(
        asrPath: String,
        vadPath: String,
        paraPath: String?,
        threads: Int,
        errOut: Array<String?>
    ): Long

    @JvmStatic
    external fun nativeFreeModels(handle: Long)

    @JvmStatic
    external fun nativeTranscribeFile(
        handle: Long,
        lang: String,
        pcm16k: FloatArray,
        beam: Int,
        errOut: Array<String?>
    ): ByteArray?
}
