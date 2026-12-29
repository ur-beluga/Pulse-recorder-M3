# Pulse — Native Kotlin Android Recorder (Jetpack Compose + Material 3 Expressive)

Full native Kotlin Android conversion of `pulse-minimal-recorder-v15.html` designed to run smoothly on physical Android devices (Android 8.0 / API 26 through Android 15 / API 35).

## Architecture & Native Feature Parity

| Web Prototype (`v15`) | Native Kotlin Android Implementation |
| :--- | :--- |
| `MediaRecorder` + `AudioContext` RMS | `AudioRecorderEngine.kt` (`AudioRecord` @ 22.05 kHz 16-bit mono PCM + real-time 20 Hz RMS) |
| IndexedDB crash-safe chunks | Streaming WAV flush every ~200 ms + atomic `active_meta.json` + automatic `WavUtils.repairWavHeader()` on recovery |
| Screen WakeLock | `RecordingService.kt` (`FOREGROUND_SERVICE_TYPE_MICROPHONE` + `PARTIAL_WAKE_LOCK`) for screen-off recording |
| Web Audio constraints | Hardware/DSP `NoiseSuppressor`, `AcousticEchoCanceler`, `AutomaticGainControl` applied live on `audioSessionId` |
| 4 Studio animations (Bars, Liquid, Blob, Stream) | `StudioWaveCanvas.kt` — hardware-accelerated Compose `Canvas` moving **only** while actively recording, freezing on pause, resting statically on idle |
| M3 Scallop -> Squircle record button | `ScallopRecordButton.kt` with spring morphing & live volume halo |
| Library Bars / Blocks playback scrubber | `LibraryWaveScrubber.kt` with tap/drag seeking, top flag headroom, and single-bar clip optimization |
| Morphing Play/Pause + transient ripple | `PlayPauseMorphButton.kt` with counter-rotating spring icons & transition-only ripple |
| Trim sheet + Cut silence + `0.01s` sliders | `TrimDialog` in `PulseDialogs.kt` with eased handles, high-contrast `onPrimary` grips, landscape grid, and live WAV preview |
| 4 Themes × Light/Dark + System mode | `PulseTheme.kt` (Rose, Indigo, Sage, Amber — exact hex tokens) |
| Share & Download | `FileProvider` native Android share sheet + `MediaStore.Downloads` export to `Downloads/Pulse/` |

## How to Build & Run

1. Unzip `pulse-android-kotlin.zip`.
2. Open the extracted `pulse-android-kotlin` folder in **Android Studio** (Ladybug / Meerkat or newer, JDK 17).
3. Wait for Gradle sync to finish (uses Kotlin 2.0.21, AGP 8.7.3, Compose BOM 2024.12.01, zero KSP/KAPT codegen).
4. Connect an Android device (or launch an emulator with microphone input enabled) and press **Run**.
