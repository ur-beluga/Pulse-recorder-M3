package com.pulse.recorder.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pulse.recorder.ui.theme.LocalPulseColors
import com.pulse.recorder.util.DeviceFeedback

/**
 * M3 Expressive play/pause morphing button:
 * - Circle (23dp+) -> Rounded Squircle (16dp) while playing
 * - Counter-rotating spring morph between Play and Pause icons
 * - One transient ripple ring ONLY on actual paused -> playing transition
 */
@Composable
fun PlayPauseMorphButton(
    isPlaying: Boolean,
    emphasized: Boolean,
    enabled: Boolean = true,
    size: Dp = 46.dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalPulseColors.current
    val context = LocalContext.current
    val reducedMotion = remember(context) { DeviceFeedback.isReducedMotionEnabled(context) }

    val cornerRadius by animateDpAsState(
        targetValue = if (isPlaying) 16.dp else size / 2,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow),
        label = "playCorner"
    )
    val bgColor by animateColorAsState(
        targetValue = if (emphasized) colors.primary else colors.secondaryContainer,
        animationSpec = tween(240),
        label = "playBg"
    )
    val fgColor by animateColorAsState(
        targetValue = if (emphasized) colors.onPrimary else colors.onSecondaryContainer,
        animationSpec = tween(240),
        label = "playFg"
    )

    val playAlpha by animateFloatAsState(if (isPlaying) 0f else 1f, tween(180), label = "playAlpha")
    val pauseAlpha by animateFloatAsState(if (isPlaying) 1f else 0f, tween(180), label = "pauseAlpha")
    val playScale by animateFloatAsState(
        targetValue = if (isPlaying) 0.3f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium),
        label = "playScale"
    )
    val pauseScale by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0.3f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium),
        label = "pauseScale"
    )
    val playRot by animateFloatAsState(
        targetValue = if (isPlaying) 90f else 0f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium),
        label = "playRot"
    )
    val pauseRot by animateFloatAsState(
        targetValue = if (isPlaying) 0f else -90f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium),
        label = "pauseRot"
    )

    // Transient ripple triggered only when transitioning false -> true
    var prevPlaying by remember { mutableStateOf(isPlaying) }
    val rippleProgress = remember { Animatable(1f) }
    LaunchedEffect(isPlaying) {
        if (isPlaying && !prevPlaying && !reducedMotion) {
            rippleProgress.snapTo(0f)
            rippleProgress.animateTo(1f, animationSpec = tween(durationMillis = 560))
        }
        prevPlaying = isPlaying
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .alpha(if (enabled) 1f else 0.42f)
    ) {
        if (rippleProgress.value < 1f) {
            val p = rippleProgress.value
            Canvas(modifier = Modifier.size(size)) {
                val scale = 1f + p * 0.5f
                val strokeAlpha = (1f - p) * 0.8f
                val rad = (cornerRadius.toPx() * scale)
                val basePx = this.size.width
                val sw = basePx * scale
                val offset = (basePx - sw) / 2f
                drawRoundRect(
                    color = colors.primary.copy(alpha = strokeAlpha),
                    topLeft = androidx.compose.ui.geometry.Offset(offset, offset),
                    size = androidx.compose.ui.geometry.Size(sw, sw),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(rad, rad),
                    style = Stroke(width = 2.dp.toPx())
                )
            }
        }

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(cornerRadius))
                .background(bgColor)
                .semantics { contentDescription = if (isPlaying) "Pause" else "Play" }
                .clickable(
                    enabled = enabled,
                    role = Role.Button,
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClick
                )
        ) {
            Icon(
                imageVector = Icons.Rounded.PlayArrow,
                contentDescription = null,
                tint = fgColor,
                modifier = Modifier
                    .size(size * 0.46f)
                    .graphicsLayer {
                        alpha = playAlpha
                        scaleX = playScale
                        scaleY = playScale
                        rotationZ = playRot
                        translationX = 1.dp.toPx()
                    }
            )
            Icon(
                imageVector = Icons.Rounded.Pause,
                contentDescription = null,
                tint = fgColor,
                modifier = Modifier
                    .size(size * 0.46f)
                    .graphicsLayer {
                        alpha = pauseAlpha
                        scaleX = pauseScale
                        scaleY = pauseScale
                        rotationZ = pauseRot
                    }
            )
        }
    }
}
