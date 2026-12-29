package com.pulse.recorder.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.pulse.recorder.audio.AudioRecorderEngine
import com.pulse.recorder.model.RecState
import com.pulse.recorder.model.StudioWaveStyle
import com.pulse.recorder.ui.theme.LocalPulseColors
import com.pulse.recorder.util.DeviceFeedback
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

private const val TAU = (PI * 2.0).toFloat()
private const val IDLE_ORGANIC_AMP = 0.18f
private const val IDLE_ORGANIC_TIME = 1.0f

/**
 * Renders all 4 Pulse Studio visualizations (Bars, Liquid, Blob, Stream).
 * Strictly animates ONLY while recording:
 * - IDLE: resets to calm static pose with zero frame ticks.
 * - RECORDING: advances smoothly at display refresh rate driven by live RMS mic amplitude.
 * - PAUSED: freezes the current frame immediately in paused colors with zero frame ticks.
 */
@Composable
fun StudioWaveCanvas(
    waveStyle: StudioWaveStyle,
    recState: RecState,
    liveAmp: Float,
    targetBars: List<Float>,
    modifier: Modifier = Modifier
) {
    val colors = LocalPulseColors.current
    val context = LocalContext.current
    val reducedMotion = remember(context) { DeviceFeedback.isReducedMotionEnabled(context) }

    var organicTime by remember { mutableFloatStateOf(IDLE_ORGANIC_TIME) }
    var organicAmp by remember { mutableFloatStateOf(IDLE_ORGANIC_AMP) }
    val smoothBars = remember {
        FloatArray(AudioRecorderEngine.BAR_COUNT) { idx ->
            val centerFalloff = 1f - abs((idx.toFloat() / (AudioRecorderEngine.BAR_COUNT - 1)) * 2f - 1f) * 0.55f
            0.12f * centerFalloff
        }
    }
    var frameCounter by remember { mutableStateOf(0L) }

    // Keep latest mic inputs accessible inside frame loop without restarting LaunchedEffect
    var latestAmp by remember { mutableFloatStateOf(liveAmp) }
    var latestTargets by remember { mutableStateOf(targetBars) }
    latestAmp = liveAmp
    latestTargets = targetBars

    LaunchedEffect(recState, reducedMotion) {
        when (recState) {
            RecState.IDLE -> {
                organicAmp = IDLE_ORGANIC_AMP
                organicTime = IDLE_ORGANIC_TIME
                for (i in smoothBars.indices) {
                    val centerFalloff = 1f - abs((i.toFloat() / (smoothBars.size - 1)) * 2f - 1f) * 0.55f
                    smoothBars[i] = 0.12f * centerFalloff
                }
                frameCounter++
            }
            RecState.PAUSED -> {
                // Freeze exact current frame without advancing phase or amplitude
                frameCounter++
            }
            RecState.RECORDING -> {
                var lastNanos = 0L
                while (true) {
                    withFrameNanos { nowNanos ->
                        val dt = if (lastNanos == 0L) 0f
                        else ((nowNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                        lastNanos = nowNanos

                        if (!reducedMotion) {
                            organicTime += dt
                        }
                        val targetOrganic = min(1f, 0.14f + latestAmp * 0.88f)
                        val diff = targetOrganic - organicAmp
                        organicAmp = if (reducedMotion || abs(diff) < 0.002f) {
                            targetOrganic
                        } else {
                            organicAmp + diff * 0.18f
                        }

                        val targets = latestTargets
                        if (targets.size == smoothBars.size) {
                            for (i in smoothBars.indices) {
                                val bd = targets[i] - smoothBars[i]
                                smoothBars[i] = if (reducedMotion || abs(bd) < 0.0015f) {
                                    targets[i]
                                } else {
                                    smoothBars[i] + bd * 0.24f
                                }
                            }
                        }
                        frameCounter++
                    }
                }
            }
        }
    }

    val horizontalPad = when (waveStyle) {
        StudioWaveStyle.BARS -> 18.dp
        StudioWaveStyle.LIQUID -> 8.dp
        StudioWaveStyle.BLOB, StudioWaveStyle.PARTICLES -> 0.dp
    }
    val verticalPad = when (waveStyle) {
        StudioWaveStyle.BARS -> 14.dp
        StudioWaveStyle.LIQUID -> 6.dp
        StudioWaveStyle.BLOB, StudioWaveStyle.PARTICLES -> 0.dp
    }

    val a11yLabel = when (waveStyle) {
        StudioWaveStyle.BARS -> "Live waveform bars"
        StudioWaveStyle.LIQUID -> "Liquid waves animation"
        StudioWaveStyle.BLOB -> "Breathing blob animation"
        StudioWaveStyle.PARTICLES -> "Particle stream animation"
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(148.dp)
            .clip(RoundedCornerShape(32.dp))
            .background(colors.surfaceLow)
            .padding(horizontal = horizontalPad, vertical = verticalPad)
            .semantics { contentDescription = a11yLabel }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            // Read frameCounter so Compose invalidates cleanly each frame while recording
            @Suppress("UNUSED_VARIABLE")
            val tick = frameCounter

            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@Canvas
            val t = if (reducedMotion) IDLE_ORGANIC_TIME else organicTime

            when (waveStyle) {
                StudioWaveStyle.BARS -> {
                    val count = smoothBars.size
                    val gap = 5.dp.toPx()
                    val barW = max(3.5.dp.toPx(), (w - gap * (count - 1)) / count)
                    val midY = h / 2f
                    val minBarH = 7.dp.toPx()

                    for (i in 0 until count) {
                        val v = smoothBars[i]
                        val barH = max(minBarH, v * h * 0.9f)
                        val x = i * (barW + gap)
                        val y = midY - barH / 2f

                        val barColor = when (recState) {
                            RecState.RECORDING -> {
                                val base = if (i >= count - 5) colors.rec else colors.primary
                                base.copy(alpha = 0.32f + (i.toFloat() / count) * 0.68f)
                            }
                            RecState.PAUSED -> colors.tertiary.copy(alpha = 0.55f)
                            RecState.IDLE -> colors.primary.copy(alpha = 0.24f)
                        }
                        drawRoundRect(
                            color = barColor,
                            topLeft = Offset(x, y),
                            size = Size(barW, barH),
                            cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                        )
                    }
                }

                StudioWaveStyle.LIQUID -> {
                    val strokeW = 3.dp.toPx()
                    val stepPx = max(2f, 3.dp.toPx())
                    val layers = when (recState) {
                        RecState.RECORDING -> listOf(
                            Triple(colors.primary.copy(alpha = 0.90f), 1.6f, 3f),
                            Triple(colors.rec.copy(alpha = 0.55f), 2.3f, -2f),
                            Triple(colors.tertiary.copy(alpha = 0.40f), 3.1f, 4f)
                        )
                        RecState.PAUSED -> listOf(
                            Triple(colors.tertiary.copy(alpha = 0.68f), 1.6f, 3f),
                            Triple(colors.primary.copy(alpha = 0.36f), 2.3f, -2f),
                            Triple(colors.tertiary.copy(alpha = 0.26f), 3.1f, 4f)
                        )
                        RecState.IDLE -> listOf(
                            Triple(colors.primary.copy(alpha = 0.78f), 1.6f, 3f),
                            Triple(colors.rec.copy(alpha = 0.46f), 2.3f, -2f),
                            Triple(colors.tertiary.copy(alpha = 0.34f), 3.1f, 4f)
                        )
                    }

                    val path = Path()
                    for ((strokeColor, freq, vel) in layers) {
                        path.reset()
                        var x = 0f
                        var first = true
                        while (x <= w) {
                            val u = x / w
                            val y = h / 2f + sin(u * freq * TAU + t * vel) *
                                sin(PI.toFloat() * u) * h * 0.4f * organicAmp
                            if (first) {
                                path.moveTo(x, y)
                                first = false
                            } else {
                                path.lineTo(x, y)
                            }
                            x += stepPx
                        }
                        drawPath(
                            path = path,
                            color = strokeColor,
                            style = Stroke(
                                width = strokeW,
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round
                            )
                        )
                    }
                }

                StudioWaveStyle.BLOB -> {
                    val isPaused = recState == RecState.PAUSED
                    val baseColor = if (isPaused) colors.tertiary else colors.primary
                    val cx = w / 2f
                    val cy = h / 2f
                    val baseRadiusPx = (30f + organicAmp * 20f).dp.toPx()
                    val layers = listOf(1.35f to 0.18f, 1.15f to 0.35f, 0.92f to 1.0f)
                    val path = Path()

                    layers.forEachIndexed { j, (m, alpha) ->
                        path.reset()
                        for (i in 0..90) {
                            val q = (i / 90f) * TAU
                            val r = baseRadiusPx * m * (1f + sin(q * 8f + t * (j + 1)) * (0.03f + organicAmp * 0.1f))
                            val x = cx + cos(q) * r
                            val y = cy + sin(q) * r
                            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        path.close()
                        drawPath(
                            path = path,
                            color = baseColor.copy(alpha = if (isPaused) alpha * 0.75f else alpha)
                        )
                    }
                }

                StudioWaveStyle.PARTICLES -> {
                    val isPaused = recState == RecState.PAUSED
                    val pColor = if (isPaused) colors.tertiary else colors.primary
                    val qColor = if (isPaused) colors.primary else colors.rec
                    val densityPx = 1.dp.toPx()

                    for (i in 0 until 90) {
                        val rawU = i * 0.618f + t * (0.05f + (i % 7) * 0.012f)
                        val u = rawU - kotlin.math.floor(rawU)
                        val e = sin(PI.toFloat() * u)
                        val color = (if (i % 3 != 0) pColor else qColor)
                            .copy(alpha = (if (isPaused) e * 0.72f else e).coerceIn(0f, 1f))
                        val cx = u * w
                        val cy = h / 2f + sin(i * 12.9f + t * 2f) * e * h * 0.42f * organicAmp
                        val radius = (1.5f + (i % 4) * 0.6f + organicAmp * 2f) * densityPx
                        drawCircle(
                            color = color,
                            radius = radius,
                            center = Offset(cx, cy)
                        )
                    }
                }
            }
        }
    }
}
