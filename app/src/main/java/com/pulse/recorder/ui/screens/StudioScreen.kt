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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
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
import com.pulse.recorder.model.StudioWaveStyle
import com.pulse.recorder.ui.components.ScallopRecordButton
import com.pulse.recorder.ui.components.StudioWaveCanvas
import com.pulse.recorder.ui.components.addWordmarkBlobPath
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
    onSelectWaveStyle: (StudioWaveStyle) -> Unit,
    onOpenRecoverDraft: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalPulseColors.current
    val isRec = uiState.recState == RecState.RECORDING
    val isPaused = uiState.recState == RecState.PAUSED
    val isActive = isRec || isPaused
    var previewTrigger by remember { mutableIntStateOf(0) }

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

        // Waveform stage + 4-way animation switcher + live flag chips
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

            WaveStyleSwitcher(
                selected = uiState.waveStyle,
                onSelect = { style ->
                    onSelectWaveStyle(style)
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WaveStyleSwitcher(
    selected: StudioWaveStyle,
    onSelect: (StudioWaveStyle) -> Unit
) {
    val colors = LocalPulseColors.current
    Surface(
        shape = CircleShape,
        color = colors.surfaceContainer,
        border = BorderStroke(1.dp, colors.outlineSoft)
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(3.dp),
            modifier = Modifier.padding(4.dp)
        ) {
            StudioWaveStyle.entries.forEach { style ->
                val isSelected = style == selected
                val bg by animateColorAsState(
                    if (isSelected) colors.primaryContainer else Color.Transparent,
                    tween(200),
                    label = "swBg"
                )
                val fg by animateColorAsState(
                    if (isSelected) colors.onPrimaryContainer else colors.onSurfaceMuted,
                    tween(200),
                    label = "swFg"
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(bg)
                        .clickable { onSelect(style) }
                        .padding(horizontal = 11.dp, vertical = 6.dp)
                ) {
                    WaveStyleIcon(style = style, tint = fg)
                    Text(
                        text = style.label,
                        color = fg,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun WaveStyleIcon(style: StudioWaveStyle, tint: Color) {
    Canvas(modifier = Modifier.size(14.dp)) {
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
