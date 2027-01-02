package com.pulse.recorder.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pulse.recorder.model.Formatters
import com.pulse.recorder.model.RecState
import com.pulse.recorder.ui.components.ScallopRecordButton
import com.pulse.recorder.ui.components.StudioWaveCanvas
import com.pulse.recorder.ui.theme.LocalPulseColors
import com.pulse.recorder.ui.theme.OutfitFontFamily
import com.pulse.recorder.viewmodel.PulseUiState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StudioScreen(
    uiState: PulseUiState,
    onRecordOrStop: () -> Unit,
    onTogglePause: () -> Unit,
    onDiscard: () -> Unit,
    onAddFlag: () -> Unit,
    onOpenRecoverDraft: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalPulseColors.current
    val isRec = uiState.recState == RecState.RECORDING
    val isPaused = uiState.recState == RecState.PAUSED
    val isActive = isRec || isPaused
    var previewTrigger by remember { mutableIntStateOf(0) }
    var lastObservedStyle by remember { mutableStateOf(uiState.waveStyle) }

    // Play a smooth 2-second preview whenever the user picks a new visualizer style in Settings
    LaunchedEffect(uiState.waveStyle) {
        if (uiState.waveStyle != lastObservedStyle) {
            lastObservedStyle = uiState.waveStyle
            if (uiState.recState == RecState.IDLE) {
                previewTrigger++
            }
        }
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
        modifier = modifier
            .fillMaxSize()
            .padding(top = 14.dp, bottom = 12.dp)
    ) {
        // Top status & unfinished draft pills
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            StatusPill(recState = uiState.recState)
            if (uiState.pendingDraft != null && uiState.recState == RecState.IDLE) {
                Surface(
                    shape = CircleShape,
                    color = colors.tertiaryContainer,
                    contentColor = colors.onTertiaryContainer,
                    onClick = onOpenRecoverDraft
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Restore,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "Unfinished draft",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }
        }

        // Giant expressive tabular timer
        val timerColor by animateColorAsState(
            targetValue = if (isRec) colors.primary else colors.onSurface,
            animationSpec = tween(260),
            label = "timerColor"
        )
        val timerScale by animateFloatAsState(
            targetValue = if (isRec) 1.03f else 1f,
            animationSpec = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow),
            label = "timerScale"
        )
        Text(
            text = buildAnnotatedString {
                withStyle(
                    SpanStyle(
                        fontFamily = OutfitFontFamily,
                        fontSize = 70.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = timerColor,
                        letterSpacing = (-3.1).sp
                    )
                ) {
                    append(Formatters.formatTimerMain(uiState.elapsedMs))
                }
                withStyle(
                    SpanStyle(
                        fontFamily = OutfitFontFamily,
                        fontSize = 31.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurfaceMuted
                    )
                ) {
                    append(Formatters.formatTimerTenth(uiState.elapsedMs))
                }
            },
            style = androidx.compose.ui.text.TextStyle(
                fontFamily = OutfitFontFamily,
                fontFeatureSettings = "tnum"
            ),
            modifier = Modifier.graphicsLayer {
                scaleX = timerScale
                scaleY = timerScale
            }
        )

        // Clean waveform stage + live flag chips (visualizer style selector now lives in Settings)
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            StudioWaveCanvas(
                waveStyle = uiState.waveStyle,
                recState = uiState.recState,
                liveAmp = uiState.liveAmp,
                previewTrigger = previewTrigger,
                onTapPreview = {
                    if (uiState.recState == RecState.IDLE) {
                        previewTrigger++
                    }
                }
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 28.dp)
            ) {
                uiState.liveFlags.forEach { flag ->
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(colors.tertiaryContainer)
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "⚑ ${Formatters.formatSec(flag.sec)}",
                            color = colors.onTertiaryContainer,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // Morphing controls dock
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier
                .fillMaxWidth()
                .height(124.dp)
        ) {
            AnimatedVisibility(
                visible = isActive,
                enter = fadeIn(tween(220)) + expandHorizontally() + scaleIn(spring(0.65f)),
                exit = fadeOut(tween(180)) + shrinkHorizontally() + scaleOut()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AuxDockButton(
                        icon = Icons.Rounded.DeleteOutline,
                        contentDescription = "Discard recording",
                        containerColor = colors.errorContainer,
                        contentColor = colors.onErrorContainer,
                        onClick = onDiscard
                    )
                    Spacer(Modifier.width(14.dp))
                    AuxDockButton(
                        icon = if (isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                        contentDescription = if (isPaused) "Resume recording" else "Pause recording",
                        containerColor = colors.surfaceContainer,
                        contentColor = colors.onSurface,
                        onClick = onTogglePause
                    )
                    Spacer(Modifier.width(14.dp))
                }
            }

            ScallopRecordButton(
                recState = uiState.recState,
                liveAmp = uiState.liveAmp,
                onClick = onRecordOrStop
            )

            AnimatedVisibility(
                visible = isActive,
                enter = fadeIn(tween(220)) + expandHorizontally() + scaleIn(spring(0.65f)),
                exit = fadeOut(tween(180)) + shrinkHorizontally() + scaleOut()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.width(14.dp))
                    AuxDockButton(
                        icon = Icons.Rounded.Flag,
                        contentDescription = "Add timestamp marker",
                        containerColor = colors.tertiaryContainer,
                        contentColor = colors.onTertiaryContainer,
                        onClick = onAddFlag
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusPill(recState: RecState) {
    val colors = LocalPulseColors.current
    val bg by animateColorAsState(
        targetValue = when (recState) {
            RecState.RECORDING -> colors.errorContainer
            RecState.PAUSED -> colors.tertiaryContainer
            RecState.IDLE -> colors.surfaceContainer
        },
        animationSpec = tween(260),
        label = "pillBg"
    )
    val fg by animateColorAsState(
        targetValue = when (recState) {
            RecState.RECORDING -> colors.onErrorContainer
            RecState.PAUSED -> colors.onTertiaryContainer
            RecState.IDLE -> colors.onSurfaceMuted
        },
        animationSpec = tween(260),
        label = "pillFg"
    )
    val dotColor = when (recState) {
        RecState.RECORDING -> colors.rec
        RecState.PAUSED -> colors.tertiary
        RecState.IDLE -> colors.onSurfaceMuted.copy(alpha = 0.6f)
    }

    val dotScale: Float
    val dotAlpha: Float
    if (recState == RecState.RECORDING) {
        val blink = rememberInfiniteTransition(label = "recDotBlink")
        val s by blink.animateFloat(
            initialValue = 1f,
            targetValue = 1.45f,
            animationSpec = infiniteRepeatable(
                animation = tween(550),
                repeatMode = RepeatMode.Reverse
            ),
            label = "dotScale"
        )
        val a by blink.animateFloat(
            initialValue = 1f,
            targetValue = 0.4f,
            animationSpec = infiniteRepeatable(
                animation = tween(550),
                repeatMode = RepeatMode.Reverse
            ),
            label = "dotAlpha"
        )
        dotScale = s
        dotAlpha = a
    } else {
        dotScale = 1f
        dotAlpha = 1f
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .clip(CircleShape)
            .background(bg)
            .padding(horizontal = 14.dp, vertical = 7.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .graphicsLayer {
                    if (recState == RecState.RECORDING) {
                        scaleX = dotScale
                        scaleY = dotScale
                        alpha = dotAlpha
                    }
                }
                .clip(CircleShape)
                .background(dotColor)
        )
        Text(
            text = when (recState) {
                RecState.RECORDING -> "Recording"
                RecState.PAUSED -> "Paused"
                RecState.IDLE -> "Ready"
            },
            color = fg,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun AuxDockButton(
    icon: ImageVector,
    contentDescription: String,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(54.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(containerColor)
            .clickable(onClick = onClick)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = contentColor,
            modifier = Modifier.size(22.dp)
        )
    }
}
