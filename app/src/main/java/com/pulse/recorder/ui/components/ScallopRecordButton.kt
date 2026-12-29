package com.pulse.recorder.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.pulse.recorder.model.RecState
import com.pulse.recorder.ui.theme.LocalPulseColors
import com.pulse.recorder.util.DeviceFeedback

/**
 * Exact 8-lobe M3 Expressive scallop path from HTML (.scallop-svg, viewBox 0 0 100 100).
 */
fun Path.addRecordScallopPath(w: Float, h: Float) {
    val sx = w / 100f
    val sy = h / 100f
    moveTo(50f * sx, 2f * sy)
    cubicTo(56.5f * sx, 2f * sy, 60.5f * sx, 9.5f * sy, 66.8f * sx, 11.5f * sy)
    cubicTo(73.1f * sx, 13.5f * sy, 80.8f * sx, 9.2f * sy, 85.6f * sx, 14.4f * sy)
    cubicTo(90.4f * sx, 19.6f * sy, 86.5f * sx, 27.3f * sy, 88.5f * sx, 33.6f * sy)
    cubicTo(90.5f * sx, 39.9f * sy, 98f * sx, 43.5f * sy, 98f * sx, 50f * sy)
    cubicTo(98f * sx, 56.5f * sy, 90.5f * sx, 60.1f * sy, 88.5f * sx, 66.4f * sy)
    cubicTo(86.5f * sx, 72.7f * sy, 90.4f * sx, 80.4f * sy, 85.6f * sx, 85.6f * sy)
    cubicTo(80.8f * sx, 90.8f * sy, 73.1f * sx, 86.5f * sy, 66.8f * sx, 88.5f * sy)
    cubicTo(60.5f * sx, 90.5f * sy, 56.5f * sx, 98f * sy, 50f * sx, 98f * sy)
    cubicTo(43.5f * sx, 98f * sy, 39.5f * sx, 90.5f * sy, 33.2f * sx, 88.5f * sy)
    cubicTo(26.9f * sx, 86.5f * sy, 19.2f * sx, 90.8f * sy, 14.4f * sx, 85.6f * sy)
    cubicTo(9.6f * sx, 80.4f * sy, 13.5f * sx, 72.7f * sy, 11.5f * sx, 66.4f * sy)
    cubicTo(9.5f * sx, 60.1f * sy, 2f * sx, 56.5f * sy, 2f * sx, 50f * sy)
    cubicTo(2f * sx, 43.5f * sy, 9.5f * sx, 39.9f * sy, 11.5f * sx, 33.6f * sy)
    cubicTo(13.5f * sx, 27.3f * sy, 9.6f * sx, 19.6f * sy, 14.4f * sx, 14.4f * sy)
    cubicTo(19.2f * sx, 9.2f * sy, 26.9f * sx, 13.5f * sy, 33.2f * sx, 11.5f * sy)
    cubicTo(39.5f * sx, 9.5f * sy, 43.5f * sx, 2f * sy, 50f * sx, 2f * sy)
    close()
}

/**
 * Exact 8-lobe M3 Expressive wordmark blob path from HTML (.wordmark-shape svg.blob, viewBox 0 0 100 100).
 */
fun Path.addWordmarkBlobPath(w: Float, h: Float) {
    val sx = w / 100f
    val sy = h / 100f
    moveTo(50f * sx, 3f * sy)
    cubicTo(57f * sx, 3f * sy, 62f * sx, 11f * sy, 69f * sx, 13f * sy)
    cubicTo(76f * sx, 15f * sy, 84f * sx, 11f * sy, 88f * sx, 17f * sy)
    cubicTo(92f * sx, 23f * sy, 89f * sx, 31f * sy, 93f * sx, 38f * sy)
    cubicTo(97f * sx, 45f * sy, 97f * sx, 55f * sy, 93f * sx, 62f * sy)
    cubicTo(89f * sx, 69f * sy, 92f * sx, 77f * sy, 88f * sx, 83f * sy)
    cubicTo(84f * sx, 89f * sy, 76f * sx, 85f * sy, 69f * sx, 87f * sy)
    cubicTo(62f * sx, 89f * sy, 57f * sx, 97f * sy, 50f * sx, 97f * sy)
    cubicTo(43f * sx, 97f * sy, 38f * sx, 89f * sy, 31f * sx, 87f * sy)
    cubicTo(24f * sx, 85f * sy, 16f * sx, 89f * sy, 12f * sx, 83f * sy)
    cubicTo(8f * sx, 77f * sy, 11f * sx, 69f * sy, 7f * sx, 62f * sy)
    cubicTo(3f * sx, 55f * sy, 3f * sx, 45f * sy, 7f * sx, 38f * sy)
    cubicTo(11f * sx, 31f * sy, 8f * sx, 23f * sy, 12f * sx, 17f * sy)
    cubicTo(16f * sx, 11f * sy, 24f * sx, 15f * sy, 31f * sx, 13f * sy)
    cubicTo(38f * sx, 11f * sy, 43f * sx, 3f * sy, 50f * sx, 3f * sy)
    close()
}

/**
 * Exact outlined Lucide microphone glyph from HTML (.glyph-mic & bottom nav Record icon, viewBox 0 0 24 24).
 */
@Composable
fun OutlinedMicIcon(
    tint: Color,
    strokeRatio: Float = 2.4f / 24f,
    includeStem: Boolean = true,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val sx = size.width / 24f
        val sy = size.height / 24f
        val sw = size.width * strokeRatio
        val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)

        drawRoundRect(
            color = tint,
            topLeft = Offset(9f * sx, 2f * sy),
            size = Size(6f * sx, 13f * sy),
            cornerRadius = CornerRadius(3f * sx, 3f * sy),
            style = stroke
        )
        drawLine(
            color = tint,
            start = Offset(5f * sx, 10f * sy),
            end = Offset(5f * sx, 12f * sy),
            strokeWidth = sw,
            cap = StrokeCap.Round
        )
        drawLine(
            color = tint,
            start = Offset(19f * sx, 10f * sy),
            end = Offset(19f * sx, 12f * sy),
            strokeWidth = sw,
            cap = StrokeCap.Round
        )
        drawArc(
            color = tint,
            startAngle = 0f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(5f * sx, 5f * sy),
            size = Size(14f * sx, 14f * sy),
            style = stroke
        )
        if (includeStem) {
            drawLine(
                color = tint,
                start = Offset(12f * sx, 19f * sy),
                end = Offset(12f * sx, 22f * sy),
                strokeWidth = sw,
                cap = StrokeCap.Round
            )
        }
    }
}

@Composable
fun WordmarkScallopCanvas(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val path = Path().apply { addWordmarkBlobPath(size.width, size.height) }
        drawPath(path = path, color = color)
    }
}

@Composable
fun RecordScallopCanvas(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val path = Path().apply { addRecordScallopPath(size.width, size.height) }
        drawPath(path = path, color = color)
    }
}

@Composable
fun ScallopRecordButton(
    recState: RecState,
    liveAmp: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalPulseColors.current
    val context = LocalContext.current
    val reducedMotion = remember(context) { DeviceFeedback.isReducedMotionEnabled(context) }

    val isRecording = recState == RecState.RECORDING
    val isPaused = recState == RecState.PAUSED
    val isActive = isRecording || isPaused

    val spinDeg = if (!isActive && !reducedMotion) {
        val spinTransition = rememberInfiniteTransition(label = "scallopSpin")
        val angle by spinTransition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 28000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "scallopAngle"
        )
        angle
    } else {
        0f
    }

    val haloScale by animateFloatAsState(
        targetValue = when {
            !isRecording -> 0.8f
            reducedMotion -> 1.0f
            else -> 0.94f + liveAmp * 0.36f
        },
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
        label = "haloScale"
    )
    val haloAlpha by animateFloatAsState(if (isRecording) 1f else 0f, tween(260), label = "haloAlpha")

    val scallopScale by animateFloatAsState(
        targetValue = if (isActive) 0.55f else 1f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessMediumLow),
        label = "scallopScale"
    )
    val scallopAlpha by animateFloatAsState(if (isActive) 0f else 1f, tween(240), label = "scallopAlpha")

    val squircleScale by animateFloatAsState(
        targetValue = if (isActive) 1f else 0.55f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow),
        label = "squircleScale"
    )
    val squircleAlpha by animateFloatAsState(if (isActive) 1f else 0f, tween(240), label = "squircleAlpha")
    val squircleRot by animateFloatAsState(
        targetValue = if (isActive) 0f else -20f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMediumLow),
        label = "squircleRot"
    )
    val squircleCorner by animateDpAsState(
        targetValue = if (isPaused) 36.dp else 28.dp,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMediumLow),
        label = "squircleCorner"
    )
    val squircleColor by animateColorAsState(
        targetValue = if (isPaused) colors.primary else colors.rec,
        animationSpec = tween(260),
        label = "squircleColor"
    )

    val micAlpha by animateFloatAsState(if (isActive) 0f else 1f, tween(180), label = "micAlpha")
    val micScale by animateFloatAsState(if (isActive) 0.35f else 1f, spring(0.65f), label = "micScale")
    val stopAlpha by animateFloatAsState(if (isActive) 1f else 0f, tween(180), label = "stopAlpha")
    val stopScale by animateFloatAsState(if (isActive) 1f else 0f, spring(0.58f), label = "stopScale")
    val stopRot by animateFloatAsState(if (isActive) 0f else 45f, spring(0.65f), label = "stopRot")

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.size(116.dp)
    ) {
        Box(
            modifier = Modifier
                .size(116.dp)
                .graphicsLayer {
                    scaleX = haloScale
                    scaleY = haloScale
                    alpha = haloAlpha
                }
                .clip(CircleShape)
                .background(colors.recGlow)
        )

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(102.dp)
                .semantics {
                    contentDescription = if (isActive) "Stop recording" else "Start recording"
                }
                .clickable(
                    role = Role.Button,
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClick
                )
        ) {
            RecordScallopCanvas(
                color = colors.primary,
                modifier = Modifier
                    .size(102.dp)
                    .graphicsLayer {
                        rotationZ = if (reducedMotion) 0f else spinDeg
                        scaleX = scallopScale
                        scaleY = scallopScale
                        alpha = scallopAlpha
                    }
            )

            Box(
                modifier = Modifier
                    .size(86.dp)
                    .graphicsLayer {
                        scaleX = squircleScale
                        scaleY = squircleScale
                        rotationZ = squircleRot
                        alpha = squircleAlpha
                    }
                    .clip(RoundedCornerShape(squircleCorner))
                    .background(squircleColor)
            )

            OutlinedMicIcon(
                tint = colors.onPrimary,
                strokeRatio = 2.4f / 24f,
                includeStem = true,
                modifier = Modifier
                    .size(34.dp)
                    .graphicsLayer {
                        alpha = micAlpha
                        scaleX = micScale
                        scaleY = micScale
                    }
            )

            Box(
                modifier = Modifier
                    .size(28.dp)
                    .graphicsLayer {
                        alpha = stopAlpha
                        scaleX = stopScale
                        scaleY = stopScale
                        rotationZ = stopRot
                    }
                    .clip(RoundedCornerShape(9.dp))
                    .background(Color.White)
            )
        }
    }
}
