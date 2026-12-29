package com.pulse.recorder.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.pulse.recorder.model.ClipFlag
import com.pulse.recorder.model.LibraryPlayStyle
import com.pulse.recorder.ui.theme.LocalPulseColors
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Interactive Library playback scrubber supporting both Hollow Bars and Hollow Blocks
 * with reserved top headroom for timestamp flags and single-bar clip optimization.
 */
@Composable
fun LibraryWaveScrubber(
    wave: List<Float>,
    flags: List<ClipFlag>,
    progress: Float,
    durationSec: Double,
    playStyle: LibraryPlayStyle,
    enabled: Boolean,
    onSeekRatio: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalPulseColors.current
    val density = LocalDensity.current
    val padPx = with(density) { 7.dp.toPx() }
    var widthPx by remember { mutableFloatStateOf(1f) }

    fun ratioForX(x: Float): Float {
        val span = max(1f, widthPx - padPx * 2f)
        return ((x - padPx) / span).coerceIn(0f, 1f)
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(76.dp)
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(enabled, durationSec) {
                detectTapGestures { offset ->
                    if (enabled) onSeekRatio(ratioForX(offset.x))
                }
            }
            .pointerInput(enabled, durationSec) {
                detectHorizontalDragGestures { change, _ ->
                    if (enabled) {
                        change.consume()
                        onSeekRatio(ratioForX(change.position.x))
                    }
                }
            }
    ) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        val pad = 7.dp.toPx()
        val trackW = max(1f, w - pad * 2f)
        val hasFlags = flags.isNotEmpty()
        val topPad = (if (hasFlags) 11.dp else 4.dp).toPx()
        val botPad = 4.dp.toPx()
        val waveH = max(24.dp.toPx(), h - topPad - botPad)
        val midY = topPad + waveH / 2f
        val pct = progress.coerceIn(0f, 1f)

        if (playStyle == LibraryPlayStyle.BLOCKS) {
            val cols = floor(trackW / 12.dp.toPx()).toInt().coerceIn(14, 30)
            val cw = trackW / cols
            val rowH = 9.dp.toPx()
            val maxRows = max(2, floor(waveH / rowH).toInt())
            val strokeW = 1.2.dp.toPx()
            val corner = 2.dp.toPx()

            for (i in 0 until cols) {
                val level = sampleBinMax(wave, i, cols)
                val rows = max(2, (level * maxRows).roundToInt())
                val lit = (pct * cols - i).coerceIn(0f, 1f) * rows

                for (k in 0 until rows) {
                    val x = pad + cw * i + 1.5.dp.toPx()
                    val y = midY + (rows * rowH) / 2f - (k + 1) * rowH + 1.dp.toPx()
                    val rw = max(1f, cw - 3.dp.toPx())
                    val rh = max(1f, rowH - 2.5.dp.toPx())

                    if (k < lit) {
                        val fillCol = if (k + 1 > lit) colors.rec else colors.primary
                        drawRoundRect(
                            color = fillCol,
                            topLeft = Offset(x, y),
                            size = Size(rw, rh),
                            cornerRadius = CornerRadius(corner, corner)
                        )
                    } else {
                        drawRoundRect(
                            color = colors.onSurfaceMuted.copy(alpha = 0.55f),
                            topLeft = Offset(x, y),
                            size = Size(rw, rh),
                            cornerRadius = CornerRadius(corner, corner),
                            style = Stroke(width = strokeW)
                        )
                    }
                }
            }
        } else {
            val count = floor(trackW / 9.dp.toPx()).toInt().coerceIn(16, 40)
            val slot = trackW / count
            val barW = slot * 0.66f
            val strokeW = 1.3.dp.toPx()
            val minBarH = 12.dp.toPx()
            val clipP = Path()

            for (i in 0 until count) {
                val level = sampleBinMax(wave, i, count)
                val barH = max(minBarH, level * (waveH - 4.dp.toPx()))
                val x = pad + slot * i + (slot - barW) / 2f
                val y = midY - barH / 2f
                val fill = (pct * count - i).coerceIn(0f, 1f)
                val r = barW / 2f

                if (fill >= 1f) {
                    drawRoundRect(
                        color = colors.primary,
                        topLeft = Offset(x, y),
                        size = Size(barW, barH),
                        cornerRadius = CornerRadius(r, r)
                    )
                } else {
                    drawRoundRect(
                        color = colors.onSurfaceMuted.copy(alpha = 0.60f),
                        topLeft = Offset(x, y),
                        size = Size(barW, barH),
                        cornerRadius = CornerRadius(r, r),
                        style = Stroke(width = strokeW)
                    )
                    if (fill > 0f) {
                        clipP.reset()
                        clipP.addRoundRect(
                            RoundRect(
                                rect = Rect(x, y, x + barW, y + barH),
                                cornerRadius = CornerRadius(r, r)
                            )
                        )
                        clipPath(clipP) {
                            drawRect(
                                color = colors.rec,
                                topLeft = Offset(x, y + barH * (1f - fill)),
                                size = Size(barW, barH * fill)
                            )
                        }
                    }
                }
            }
        }

        if (hasFlags) {
            val safeDur = max(0.1, durationSec)
            val dotRadius = 3.dp.toPx()
            val dotY = 4.dp.toPx()
            for (f in flags) {
                val mx = pad + trackW * min(1.0, max(0.0, f.sec / safeDur)).toFloat()
                drawCircle(
                    color = colors.tertiary,
                    radius = dotRadius,
                    center = Offset(mx, dotY)
                )
            }
        }
    }
}

private fun sampleBinMax(wave: List<Float>, index: Int, totalBins: Int): Float {
    if (wave.isEmpty()) return 0.3f
    val from = (index * wave.size) / totalBins
    val to = max(from + 1, ((index + 1) * wave.size) / totalBins)
    var level = 0f
    for (j in from until min(to, wave.size)) {
        if (wave[j] > level) level = wave[j]
    }
    return level
}
