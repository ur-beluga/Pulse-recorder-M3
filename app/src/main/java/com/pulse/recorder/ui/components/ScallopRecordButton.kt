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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.pulse.recorder.model.RecState
import com.pulse.recorder.ui.theme.LocalPulseColors
import com.pulse.recorder.util.DeviceFeedback
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Iconic M3 Expressive 12-lobe Scallop -> Squircle record trigger with live mic-reactive halo.
 */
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

    val spinTransition = rememberInfiniteTransition(label = "scallopSpin")
    val spinDeg by spinTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 28000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "scallopAngle"
    )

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
        // Live volume halo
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

        // Interactive trigger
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
            // Rotating 12-lobe scallop (idle)
            ScallopShapeCanvas(
                color = colors.primary,
                lobes = 12,
                modifier = Modifier
                    .size(102.dp)
                    .graphicsLayer {
                        rotationZ = if (reducedMotion) 0f else spinDeg
                        scaleX = scallopScale
                        scaleY = scallopScale
                        alpha = scallopAlpha
                    }
            )

            // Active squircle (recording / paused)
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

            // Mic icon (idle)
            Icon(
                imageVector = Icons.Rounded.Mic,
                contentDescription = null,
                tint = colors.onPrimary,
                modifier = Modifier
                    .size(34.dp)
                    .graphicsLayer {
                        alpha = micAlpha
                        scaleX = micScale
                        scaleY = micScale
                    }
            )

            // Stop square (active)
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

@Composable
fun ScallopShapeCanvas(
    color: Color,
    lobes: Int = 12,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val baseR = minOf(cx, cy) * 0.90f
        val amp = minOf(cx, cy) * 0.085f
        val steps = 120
        val path = Path()
        for (i in 0..steps) {
            val a = (i.toFloat() / steps) * (PI * 2.0).toFloat()
            val r = baseR + sin(a * lobes) * amp
            val x = cx + cos(a) * r
            val y = cy + sin(a) * r
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        drawPath(path = path, color = color)
    }
}
