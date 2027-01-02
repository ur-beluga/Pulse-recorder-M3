package com.pulse.recorder.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.pulse.recorder.model.RecState
import com.pulse.recorder.model.StudioWaveStyle
import com.pulse.recorder.ui.theme.LocalPulseColors
import com.pulse.recorder.util.DeviceFeedback
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

private const val TAU = (PI * 2.0).toFloat()
private const val IDLE_ORGANIC_TIME = 1.0f
private const val IDLE_ORGANIC_AMP = 0.28f
private const val PREVIEW_DURATION_SEC = 2.0f
private const val PREVIEW_SETTLE_SEC = 0.45f

/**
 * Renders the 4 Pulse Studio visualizations (Liquid, Blob, Stream, Capsules) with battery-smart
 * frame scheduling:
 * - IDLE: completely still (0 frame ticks) at a balanced resting pose, playing a smooth 2-second
 *   HTML-matched preview whenever the user switches styles or taps the canvas.
 * - RECORDING: animates continuously at display refresh rate driven by live microphone audio.
 * - PAUSED: freezes the exact current frame in paused colors (0 frame ticks).
 */
@Composable
fun StudioWaveCanvas(
    waveStyle: StudioWaveStyle,
    recState: RecState,
    liveAmp: Float,
    previewTrigger: Int = 0,
    onTapPreview: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val colors = LocalPulseColors.current
    val context = LocalContext.current
    val reducedMotion = remember(context) { DeviceFeedback.isReducedMotionEnabled(context) }

    var organicTime by remember { mutableFloatStateOf(IDLE_ORGANIC_TIME) }
    var organicAmp by remember { mutableFloatStateOf(IDLE_ORGANIC_AMP) }
    var frameCounter by remember { mutableLongStateOf(0L) }
    var handledPreviewTrigger by remember { mutableIntStateOf(0) }

    val currentLiveAmp by rememberUpdatedState(liveAmp)

    LaunchedEffect(recState, reducedMotion, previewTrigger) {
        if (reducedMotion) {
            organicTime = IDLE_ORGANIC_TIME
            organicAmp = IDLE_ORGANIC_AMP
            handledPreviewTrigger = previewTrigger
            frameCounter++
            return@LaunchedEffect
        }

        when (recState) {
            RecState.PAUSED -> {
                // Freeze exact current frame without advancing phase or amplitude
                handledPreviewTrigger = previewTrigger
                frameCounter++
            }

            RecState.IDLE -> {
                if (previewTrigger > handledPreviewTrigger) {
                    handledPreviewTrigger = previewTrigger
                    val activePhaseEnd = PREVIEW_DURATION_SEC - PREVIEW_SETTLE_SEC
                    var previewElapsed = 0f
                    var lastNanos = 0L

                    while (previewElapsed < PREVIEW_DURATION_SEC) {
                        withFrameNanos { nowNanos ->
                            val dt = if (lastNanos == 0L) 0f
                            else ((nowNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                            lastNanos = nowNanos
                            previewElapsed += dt

                            val alpha = if (dt <= 0f) 0.18f else 1f - (1f - 0.18f).pow(dt * 60f)
                            if (previewElapsed < activePhaseEnd) {
                                organicTime += dt
                                val htmlPulse = abs(sin(organicTime * 2.1f) * sin(organicTime * 0.7f + 1f))
                                val targetAmp = 0.12f + htmlPulse * 0.80f
                                organicAmp += (targetAmp - organicAmp) * alpha
                            } else {
                                // Smoothly decelerate back to the calm resting pose
                                val settleFrac = ((previewElapsed - activePhaseEnd) / PREVIEW_SETTLE_SEC)
                                    .coerceIn(0f, 1f)
                                organicTime += dt * (1f - settleFrac)
                                organicAmp += (IDLE_ORGANIC_AMP - organicAmp) * alpha
                            }
                            frameCounter++
                        }
                    }

                    organicAmp = IDLE_ORGANIC_AMP
                    frameCounter++
                } else {
                    // Calm static pose with 0 frame ticks until user previews or records
                    organicTime = IDLE_ORGANIC_TIME
                    organicAmp = IDLE_ORGANIC_AMP
                    frameCounter++
                }
            }

            RecState.RECORDING -> {
                handledPreviewTrigger = previewTrigger
                var lastNanos = 0L
                while (true) {
                    withFrameNanos { nowNanos ->
                        val dt = if (lastNanos == 0L) 0f
                        else ((nowNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                        lastNanos = nowNanos

                        organicTime += dt
                        val t = organicTime

                        // Voice-driven surge (0.12..0.98) with subtle living pulse so it stays fluid
                        val htmlPulse = abs(sin(t * 2.1f) * sin(t * 0.7f + 1f))
                        val voiceTarget = 0.12f + currentLiveAmp * 0.86f
                        val livingFloor = 0.12f + htmlPulse * 0.10f
                        val targetAmp = min(0.98f, max(voiceTarget, livingFloor))

                        // Frame-rate-independent smoothing (faster attack, liquid decay)
                        val baseRate = if (targetAmp > organicAmp) 0.24f else 0.12f
                        val alpha = if (dt <= 0f) baseRate else 1f - (1f - baseRate).pow(dt * 60f)
                        organicAmp += (targetAmp - organicAmp) * alpha
                        frameCounter++
                    }
                }
            }
        }
    }

    val a11yLabel = when (waveStyle) {
        StudioWaveStyle.LIQUID -> "Liquid waves animation"
        StudioWaveStyle.BLOB -> "Breathing blob animation"
        StudioWaveStyle.PARTICLES -> "Particle stream animation"
        StudioWaveStyle.CAPSULES -> "Bouncing capsules animation"
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(148.dp)
            .clip(RoundedCornerShape(32.dp))
            .background(colors.surfaceLow)
            .then(
                if (recState == RecState.IDLE && onTapPreview != null) {
                    Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onTapPreview
                    )
                } else {
                    Modifier
                }
            )
            .semantics { contentDescription = a11yLabel }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            @Suppress("UNUSED_VARIABLE")
            val tick = frameCounter

            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@Canvas
            val t = if (reducedMotion) IDLE_ORGANIC_TIME else organicTime
            val a = if (reducedMotion) IDLE_ORGANIC_AMP else organicAmp
            val isPaused = recState == RecState.PAUSED

            when (waveStyle) {
                StudioWaveStyle.LIQUID -> {
                    // Exact Liquid waves HTML: 3 overlapping sine layers tapering to 0 at edges
                    val strokeW = 3.dp.toPx()
                    val stepPx = max(2f, 3.dp.toPx())
                    val layers = if (isPaused) {
                        listOf(
                            Triple(colors.tertiary.copy(alpha = 0.70f), 1.6f, 3f),
                            Triple(colors.primary.copy(alpha = 0.38f), 2.3f, -2f),
                            Triple(colors.tertiary.copy(alpha = 0.28f), 3.1f, 4f)
                        )
                    } else {
                        listOf(
                            Triple(colors.primary.copy(alpha = 0.90f), 1.6f, 3f),
                            Triple(colors.rec.copy(alpha = 0.55f), 2.3f, -2f),
                            Triple(colors.tertiary.copy(alpha = 0.40f), 3.1f, 4f)
                        )
                    }

                    val path = Path()
                    val midY = h / 2f
                    val ampY = h * 0.40f * a
                    for ((strokeColor, freq, vel) in layers) {
                        path.reset()
                        var x = 0f
                        var first = true
                        while (x <= w) {
                            val u = x / w
                            val y = midY + sin(u * freq * TAU + t * vel) * sin(PI.toFloat() * u) * ampY
                            if (first) {
                                path.moveTo(x, y)
                                first = false
                            } else {
                                path.lineTo(x, y)
                            }
                            x += stepPx
                        }
                        if (x - stepPx < w) {
                            path.lineTo(w, midY)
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
                    // Exact Breathing blob HTML: 3 concentric 8-lobe layers rotating at (j+1) speeds
                    val baseColor = if (isPaused) colors.tertiary else colors.primary
                    val cx = w / 2f
                    val cy = h / 2f
                    val dpScale = min(1f, (h / 2f) / 74.dp.toPx())
                    val baseRadiusPx = (30f + a * 20f).dp.toPx() * dpScale
                    val layers = listOf(1.35f to 0.18f, 1.15f to 0.35f, 0.92f to 1.0f)
                    val path = Path()

                    layers.forEachIndexed { j, (m, alpha) ->
                        path.reset()
                        for (i in 0..90) {
                            val q = (i / 90f) * TAU
                            val r = baseRadiusPx * m * (1f + sin(q * 8f + t * (j + 1)) * (0.03f + a * 0.10f))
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
                    // Exact Particle stream HTML: 90 parallax dots flowing left-to-right in a sine ribbon
                    val pColor = if (isPaused) colors.tertiary else colors.primary
                    val qColor = if (isPaused) colors.primary else colors.rec
                    val densityPx = 1.dp.toPx()
                    val midY = h / 2f
                    val ampY = h * 0.42f * a

                    for (i in 0 until 90) {
                        val rawU = i * 0.618f + t * (0.05f + (i % 7) * 0.012f)
                        val u = rawU - floor(rawU)
                        val e = sin(PI.toFloat() * u)
                        val color = (if (i % 3 != 0) pColor else qColor)
                            .copy(alpha = (if (isPaused) e * 0.72f else e).coerceIn(0f, 1f))
                        val cx = u * w
                        val cy = midY + sin(i * 12.9f + t * 2f) * e * ampY
                        val radius = (1.5f + (i % 4) * 0.6f + a * 2f) * densityPx
                        drawCircle(
                            color = color,
                            radius = radius,
                            center = Offset(cx, cy)
                        )
                    }
                }

                StudioWaveStyle.CAPSULES -> {
                    // Exact Bouncing Capsules HTML: 21 alternating pills modulated by sin envelope & traveling wave
                    val pColor = if (isPaused) colors.tertiary.copy(alpha = 0.78f) else colors.primary
                    val aColor = if (isPaused) colors.primary.copy(alpha = 0.78f) else colors.rec
                    val count = 21
                    val padX = 20.dp.toPx()
                    val step = max(1f, (w - padX * 2f) / count)
                    val pillW = step * 0.6f
                    val maxPillH = max(pillW, h - 4.dp.toPx())
                    val corner = CornerRadius(pillW / 2f, pillW / 2f)

                    for (i in 0 until count) {
                        val k = sin(PI.toFloat() * ((i + 0.5f) / count))
                        val v = 0.5f + 0.5f * sin(t * 7f + i * 0.8f)
                        val bh = min(maxPillH, pillW + k * v * a * h * 0.75f)
                        val x = padX + i * step + step * 0.2f
                        val y = (h - bh) / 2f
                        drawRoundRect(
                            color = if (i % 2 != 0) aColor else pColor,
                            topLeft = Offset(x, y),
                            size = Size(pillW, bh),
                            cornerRadius = corner
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun WaveStyleIcon(
    style: StudioWaveStyle,
    tint: Color,
    modifier: Modifier = Modifier.size(16.dp)
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val sw = 1.6.dp.toPx()
        when (style) {
            StudioWaveStyle.LIQUID -> {
                val p1 = Path().apply {
                    moveTo(0f, h * 0.5f)
                    cubicTo(w * 0.25f, h * 0.1f, w * 0.38f, h * 0.1f, w * 0.5f, h * 0.5f)
                    cubicTo(w * 0.62f, h * 0.9f, w * 0.78f, h * 0.9f, w, h * 0.42f)
                }
                drawPath(p1, tint, style = Stroke(width = sw, cap = StrokeCap.Round))
                val p2 = Path().apply {
                    moveTo(0f, h * 0.52f)
                    cubicTo(w * 0.25f, h * 0.85f, w * 0.38f, h * 0.85f, w * 0.5f, h * 0.52f)
                    cubicTo(w * 0.62f, h * 0.2f, w * 0.78f, h * 0.2f, w, h * 0.55f)
                }
                drawPath(p2, tint.copy(alpha = 0.55f), style = Stroke(width = sw * 0.85f, cap = StrokeCap.Round))
            }
            StudioWaveStyle.BLOB -> {
                val path = Path().apply { addWordmarkBlobPath(w, h) }
                drawPath(path, tint)
            }
            StudioWaveStyle.PARTICLES -> {
                val dots = listOf(
                    Triple(0.18f, 0.50f, 0.11f),
                    Triple(0.38f, 0.32f, 0.14f),
                    Triple(0.56f, 0.62f, 0.15f),
                    Triple(0.76f, 0.38f, 0.12f),
                    Triple(0.88f, 0.56f, 0.09f),
                    Triple(0.42f, 0.72f, 0.09f)
                )
                dots.forEachIndexed { idx, (fx, fy, fr) ->
                    drawCircle(
                        color = tint.copy(alpha = if (idx % 2 == 0) 1f else 0.65f),
                        radius = w * fr,
                        center = Offset(w * fx, h * fy)
                    )
                }
            }
            StudioWaveStyle.CAPSULES -> {
                val heights = listOf(0.36f, 0.78f, 0.56f, 0.86f)
                val pillW = w * 0.17f
                val gap = (w - pillW * heights.size) / (heights.size + 1)
                val corner = CornerRadius(pillW / 2f, pillW / 2f)
                heights.forEachIndexed { idx, frac ->
                    val bh = h * frac
                    val x = gap + idx * (pillW + gap)
                    drawRoundRect(
                        color = tint.copy(alpha = if (idx % 2 == 0) 1f else 0.70f),
                        topLeft = Offset(x, (h - bh) / 2f),
                        size = Size(pillW, bh),
                        cornerRadius = corner
                    )
                }
            }
        }
    }
}
