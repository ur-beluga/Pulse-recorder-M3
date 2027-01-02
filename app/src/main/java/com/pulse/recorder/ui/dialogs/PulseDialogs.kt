package com.pulse.recorder.ui.dialogs

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.pulse.recorder.audio.WavUtils
import com.pulse.recorder.model.AsrDownloadState
import com.pulse.recorder.model.AsrLanguageOption
import com.pulse.recorder.model.AppUpdateInfo
import com.pulse.recorder.model.AudioSettings
import com.pulse.recorder.model.StudioWaveStyle
import com.pulse.recorder.model.Formatters
import com.pulse.recorder.model.PendingDraft
import com.pulse.recorder.model.RenameTarget
import com.pulse.recorder.model.TrimSession
import com.pulse.recorder.ui.components.PlayPauseMorphButton
import com.pulse.recorder.ui.components.WaveStyleIcon
import com.pulse.recorder.ui.theme.LocalPulseColors
import com.pulse.recorder.ui.theme.OutfitFontFamily
import com.pulse.recorder.util.DeviceFeedback
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

// =============================================================================
// 1. TRIM SHEET / DIALOG
// =============================================================================

@Composable
fun TrimDialog(
    session: TrimSession,
    previewPlaying: Boolean,
    previewSec: Double,
    onPreparePreview: (Double, Double) -> Unit,
    onTogglePreview: () -> Unit,
    onPausePreview: () -> Unit,
    onSaveCopy: (Double, Double) -> Unit,
    onNoSoundFound: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalPulseColors.current
    val context = LocalContext.current
    val config = LocalConfiguration.current
    val density = LocalDensity.current
    val reducedMotion = remember(context) { DeviceFeedback.isReducedMotionEnabled(context) }

    val isSheet = config.screenWidthDp <= 520
    val isShortLandscape = config.screenHeightDp <= 420
    val isCompactHeight = config.screenHeightDp <= 640

    val maxSec = session.durationSec
    val totalDataSec = max(0.01, session.samples.size.toDouble() / session.sampleRate.toDouble())
    val minGap = min(WavUtils.MIN_TRIM_SEC, maxSec)

    var startSec by remember(session.clip.id) { mutableDoubleStateOf(0.0) }
    var endSec by remember(session.clip.id) { mutableDoubleStateOf(maxSec) }
    var draggingEdge by remember(session.clip.id) { mutableStateOf<Int?>(null) } // 0 = start, 1 = end
    var canvasWidthPx by remember { mutableFloatStateOf(1f) }
    val padPx = with(density) { 10.dp.toPx() }

    // Precompute downsampled waveform peaks for the trim canvas
    val waveformBars = remember(session.clip.id, canvasWidthPx) {
        val span = max(1f, canvasWidthPx - padPx * 2f)
        val count = max(1, floor(span / with(density) { 6.dp.toPx() }).toInt())
        val size = session.samples.size.toFloat() / count
        val raw = FloatArray(count) { i ->
            val from = floor(i * size).toInt()
            val to = min(session.samples.size, max(from + 1, floor((i + 1) * size).toInt()))
            var mx = 0f
            for (j in from until to) {
                val av = abs(session.samples[j])
                if (av > mx) mx = av
            }
            mx
        }
        val top = max(0.05f, raw.maxOrNull() ?: 0.05f)
        raw.map { (it / top).coerceIn(0f, 1f) }
    }

    val animatedStart by animateFloatAsState(
        targetValue = startSec.toFloat(),
        animationSpec = if (reducedMotion || draggingEdge != null) {
            spring(stiffness = Spring.StiffnessHigh)
        } else {
            spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow)
        },
        label = "trimFrom"
    )
    val animatedEnd by animateFloatAsState(
        targetValue = endSec.toFloat(),
        animationSpec = if (reducedMotion || draggingEdge != null) {
            spring(stiffness = Spring.StiffnessHigh)
        } else {
            spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow)
        },
        label = "trimTo"
    )

    fun updateRange(newStart: Double, newEnd: Double, movingStart: Boolean) {
        onPausePreview()
        var s = newStart.coerceIn(0.0, max(0.0, maxSec - minGap))
        var e = newEnd.coerceIn(minGap, maxSec)
        if (e - s < minGap) {
            if (movingStart) s = max(0.0, e - minGap)
            else e = min(maxSec, s + minGap)
        }
        startSec = s
        endSec = e
    }

    fun secForX(x: Float): Double {
        val span = max(1f, canvasWidthPx - padPx * 2f)
        val ratio = ((x - padPx) / span).coerceIn(0f, 1f)
        return ratio.toDouble() * maxSec
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            contentAlignment = if (isSheet) Alignment.BottomCenter else Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(if (isSheet) 0.dp else 20.dp)
        ) {
            Surface(
                shape = if (isSheet) RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp) else RoundedCornerShape(32.dp),
                color = colors.surfaceLow,
                tonalElevation = 8.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = if (isShortLandscape) 520.dp else 440.dp)
            ) {
                Column(
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(
                            start = 22.dp,
                            end = 22.dp,
                            top = if (isCompactHeight) 14.dp else 22.dp,
                            bottom = if (isCompactHeight) 14.dp else 20.dp
                        )
                        .navigationBarsPadding()
                ) {
                    Text(
                        text = "Trim clip",
                        fontFamily = OutfitFontFamily,
                        color = colors.onSurface,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Spacer(Modifier.height(if (isCompactHeight) 6.dp else 12.dp))

                    val waveHeight = when {
                        isShortLandscape -> 48.dp
                        isCompactHeight -> 68.dp
                        else -> 112.dp
                    }

                    // Interactive waveform with eased handles & high-contrast onPrimary grips
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(waveHeight)
                            .onSizeChanged { canvasWidthPx = it.width.toFloat().coerceAtLeast(1f) }
                            .pointerInput(maxSec) {
                                detectTapGestures { offset ->
                                    val t = secForX(offset.x)
                                    val moveStart = abs(t - startSec) < abs(t - endSec)
                                    if (moveStart) updateRange(t, endSec, true)
                                    else updateRange(startSec, t, false)
                                    onPreparePreview(startSec, endSec)
                                }
                            }
                            .pointerInput(maxSec) {
                                detectHorizontalDragGestures(
                                    onDragStart = { offset ->
                                        onPausePreview()
                                        val t = secForX(offset.x)
                                        draggingEdge = if (abs(t - startSec) < abs(t - endSec)) 0 else 1
                                        if (draggingEdge == 0) updateRange(t, endSec, true)
                                        else updateRange(startSec, t, false)
                                    },
                                    onHorizontalDrag = { change, _ ->
                                        change.consume()
                                        val t = secForX(change.position.x)
                                        if (draggingEdge == 0) updateRange(t, endSec, true)
                                        else if (draggingEdge == 1) updateRange(startSec, t, false)
                                    },
                                    onDragEnd = {
                                        draggingEdge = null
                                        onPreparePreview(startSec, endSec)
                                    },
                                    onDragCancel = {
                                        draggingEdge = null
                                        onPreparePreview(startSec, endSec)
                                    }
                                )
                            }
                    ) {
                        val w = size.width
                        val h = size.height
                        val pad = 10.dp.toPx()
                        val span = max(1f, w - pad * 2f)
                        fun xOf(t: Double): Float =
                            pad + (t / totalDataSec).toFloat().coerceIn(0f, 1f) * span

                        val x1 = xOf(animatedStart.toDouble())
                        val x2 = xOf(animatedEnd.toDouble())

                        // Selection highlight backdrop
                        drawRoundRect(
                            color = colors.primary.copy(alpha = 0.14f),
                            topLeft = Offset(x1, 0f),
                            size = Size(max(0f, x2 - x1), h),
                            cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx())
                        )

                        // Waveform bars
                        val n = max(1, waveformBars.size)
                        val barW = 3.5.dp.toPx()
                        val barR = 2.dp.toPx()
                        val minH = 4.dp.toPx()
                        val maxBarH = max(minH, h - 24.dp.toPx())
                        waveformBars.forEachIndexed { idx, v ->
                            val x = pad + (idx + 0.5f) * (span / n)
                            val inside = x in x1..x2
                            val bh = max(minH, v * maxBarH)
                            drawRoundRect(
                                color = if (inside) colors.primary else colors.onSurfaceMuted.copy(alpha = 0.30f),
                                topLeft = Offset(x - barW / 2f, (h - bh) / 2f),
                                size = Size(barW, bh),
                                cornerRadius = CornerRadius(barR, barR)
                            )
                        }

                        // Trim handles with high-contrast onPrimary grip bars
                        listOf(x1 to 0, x2 to 1).forEach { (hx, edgeId) ->
                            val half = (if (draggingEdge == edgeId) 8.dp else 5.5.dp).toPx()
                            drawRoundRect(
                                color = colors.primary,
                                topLeft = Offset(hx - half, 0f),
                                size = Size(half * 2f, h),
                                cornerRadius = CornerRadius(half, half)
                            )
                            val gripW = 2.dp.toPx()
                            val gripH = 20.dp.toPx()
                            drawRoundRect(
                                color = colors.onPrimary,
                                topLeft = Offset(hx - gripW / 2f, h / 2f - gripH / 2f),
                                size = Size(gripW, gripH),
                                cornerRadius = CornerRadius(gripW / 2f, gripW / 2f)
                            )
                        }

                        // Clamped preview playhead
                        if (previewPlaying) {
                            val playX = xOf(startSec + previewSec).coerceIn(x1, x2)
                            val pw = 3.dp.toPx()
                            drawRoundRect(
                                color = colors.rec,
                                topLeft = Offset(playX - pw / 2f, 4.dp.toPx()),
                                size = Size(pw, max(4f, h - 8.dp.toPx())),
                                cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                            )
                        }
                    }

                    // Keeping length + Cut silence button
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp)
                    ) {
                        val keeping = max(0.0, endSec - startSec)
                        Text(
                            text = String.format(Locale.US, "Keeping %.2f s", keeping),
                            color = colors.onSurface,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                        Text(
                            text = "Cut silence",
                            color = colors.primary,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable {
                                    val bounds = WavUtils.detectNonSilenceBounds(
                                        session.samples,
                                        session.sampleRate,
                                        maxSec
                                    )
                                    if (bounds == null) {
                                        onNoSoundFound()
                                    } else {
                                        onPausePreview()
                                        startSec = bounds.first
                                        endSec = bounds.second
                                        onPreparePreview(startSec, endSec)
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }

                    Spacer(Modifier.height(4.dp))

                    // Start & End sliders — cleanly side-by-side on short landscape screens
                    if (isShortLandscape) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            TrimSliderControl(
                                label = "Start",
                                value = startSec,
                                maxSec = maxSec,
                                onValueChange = { updateRange(it, endSec, true) },
                                onValueChangeFinished = { onPreparePreview(startSec, endSec) },
                                modifier = Modifier.weight(1f)
                            )
                            TrimSliderControl(
                                label = "End",
                                value = endSec,
                                maxSec = maxSec,
                                onValueChange = { updateRange(startSec, it, false) },
                                onValueChangeFinished = { onPreparePreview(startSec, endSec) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    } else {
                        TrimSliderControl(
                            label = "Start",
                            value = startSec,
                            maxSec = maxSec,
                            onValueChange = { updateRange(it, endSec, true) },
                            onValueChangeFinished = { onPreparePreview(startSec, endSec) },
                            modifier = Modifier.fillMaxWidth()
                        )
                        TrimSliderControl(
                            label = "End",
                            value = endSec,
                            maxSec = maxSec,
                            onValueChange = { updateRange(startSec, it, false) },
                            onValueChangeFinished = { onPreparePreview(startSec, endSec) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    // Custom preview play/pause button
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp)
                    ) {
                        PlayPauseMorphButton(
                            isPlaying = previewPlaying,
                            emphasized = true,
                            size = when {
                                isShortLandscape -> 42.dp
                                isCompactHeight -> 48.dp
                                else -> 58.dp
                            },
                            onClick = onTogglePreview
                        )
                    }

                    Spacer(Modifier.height(if (isCompactHeight) 8.dp else 14.dp))

                    // Action buttons
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        DialogFlatButton(text = "Cancel", onClick = onDismiss)
                        DialogPrimaryButton(
                            text = "Save copy",
                            onClick = { onSaveCopy(startSec, endSec) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TrimSliderControl(
    label: String,
    value: Double,
    maxSec: Double,
    onValueChange: (Double) -> Unit,
    onValueChangeFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalPulseColors.current
    Column(modifier = modifier) {
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = label,
                color = colors.onSurface,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = String.format(Locale.US, "%.2f s", value),
                color = colors.onSurfaceMuted,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                style = TextStyle(fontFeatureSettings = "tnum")
            )
        }
        Slider(
            value = value.toFloat().coerceIn(0f, maxSec.toFloat().coerceAtLeast(0.01f)),
            onValueChange = { onValueChange(it.toDouble()) },
            onValueChangeFinished = onValueChangeFinished,
            valueRange = 0f..maxSec.toFloat().coerceAtLeast(0.01f),
            colors = SliderDefaults.colors(
                thumbColor = colors.primary,
                activeTrackColor = colors.primary,
                inactiveTrackColor = colors.surfaceHigh
            )
        )
    }
}

// =============================================================================
// 2. RENAME DIALOG (REUSED FOR CLIPS & FLAGS)
// =============================================================================

@Composable
fun RenameDialog(
    target: RenameTarget,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalPulseColors.current
    val initialText = when (target) {
        is RenameTarget.Clip -> target.currentTitle
        is RenameTarget.Flag -> target.currentLabel
    }
    val heading = when (target) {
        is RenameTarget.Clip -> "Rename clip"
        is RenameTarget.Flag -> "Rename flag"
    }
    val placeholder = when (target) {
        is RenameTarget.Clip -> "Recording title"
        is RenameTarget.Flag -> "Flag label"
    }

    var textState by remember(target) {
        mutableStateOf(TextFieldValue(initialText, TextRange(0, initialText.length)))
    }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(target) {
        focusRequester.requestFocus()
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(32.dp),
            color = colors.surfaceLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(24.dp)) {
                Text(
                    text = heading,
                    fontFamily = OutfitFontFamily,
                    color = colors.onSurface,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Spacer(Modifier.height(14.dp))
                OutlinedTextField(
                    value = textState,
                    onValueChange = { textState = it },
                    placeholder = { Text(placeholder, color = colors.onSurfaceMuted) },
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.primary,
                        unfocusedBorderColor = colors.outlineSoft,
                        focusedContainerColor = colors.surfaceCard,
                        unfocusedContainerColor = colors.surfaceCard,
                        focusedTextColor = colors.onSurface,
                        unfocusedTextColor = colors.onSurface,
                        cursorColor = colors.primary
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { onConfirm(textState.text) }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                )
                Spacer(Modifier.height(18.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    DialogFlatButton(text = "Cancel", onClick = onDismiss)
                    DialogPrimaryButton(text = "Save", onClick = { onConfirm(textState.text) })
                }
            }
        }
    }
}

// =============================================================================
// 3. AUDIO SETTINGS DIALOG (M3 EXPRESSIVE SWITCHES WITH CHECKMARKS)
// =============================================================================

@Composable
fun AudioSettingsDialog(
    settings: AudioSettings,
    waveStyle: StudioWaveStyle,
    asrLanguageName: String,
    asrLanguageReady: Boolean,
    autoTranscribe: Boolean,
    appVersionName: String,
    availableUpdate: AppUpdateInfo?,
    isCheckingUpdate: Boolean,
    onSelectWaveStyle: (StudioWaveStyle) -> Unit,
    onUpdate: (AudioSettings) -> Unit,
    onToggleAutoTranscribe: (Boolean) -> Unit,
    onOpenAsrModels: () -> Unit,
    onCheckOrOpenUpdate: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalPulseColors.current
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(32.dp),
            color = colors.surfaceLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp)
            ) {
                Text(
                    text = "Settings",
                    fontFamily = OutfitFontFamily,
                    color = colors.onSurface,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold
                )

                Spacer(Modifier.height(14.dp))
                Text(
                    text = "Visualizer style",
                    fontFamily = OutfitFontFamily,
                    color = colors.onSurfaceMuted,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Spacer(Modifier.height(8.dp))

                // 2x2 Material 3 Expressive visualizer selector (Liquid, Blob, Stream, Capsules)
                val styleRows = StudioWaveStyle.entries.chunked(2)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    styleRows.forEach { rowItems ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            rowItems.forEach { style ->
                                val isSelected = style == waveStyle
                                val tileBg by animateColorAsState(
                                    targetValue = if (isSelected) colors.primaryContainer else colors.surfaceCard,
                                    animationSpec = tween(200),
                                    label = "settingsWaveBg"
                                )
                                val tileFg by animateColorAsState(
                                    targetValue = if (isSelected) colors.onPrimaryContainer else colors.onSurface,
                                    animationSpec = tween(200),
                                    label = "settingsWaveFg"
                                )
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = tileBg,
                                    border = if (isSelected) BorderStroke(1.5.dp, colors.primary) else null,
                                    onClick = { onSelectWaveStyle(style) },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)
                                    ) {
                                        WaveStyleIcon(
                                            style = style,
                                            tint = if (isSelected) colors.primary else colors.onSurfaceMuted,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = style.label,
                                            color = tileFg,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (isSelected) {
                                            Icon(
                                                imageVector = Icons.Rounded.Check,
                                                contentDescription = "Selected",
                                                tint = colors.primary,
                                                modifier = Modifier.size(15.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))
                Text(
                    text = "Audio capture",
                    fontFamily = OutfitFontFamily,
                    color = colors.onSurfaceMuted,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Spacer(Modifier.height(8.dp))

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    AudioSettingSwitchRow(
                        title = "Noise suppression",
                        description = "Reduces background hum and room noise",
                        checked = settings.noiseSuppression,
                        onCheckedChange = { onUpdate(settings.copy(noiseSuppression = it)) }
                    )
                    AudioSettingSwitchRow(
                        title = "Echo cancellation",
                        description = "Prevents speaker feedback during capture",
                        checked = settings.echoCancellation,
                        onCheckedChange = { onUpdate(settings.copy(echoCancellation = it)) }
                    )
                    AudioSettingSwitchRow(
                        title = "Auto gain control",
                        description = "Balances microphone volume automatically",
                        checked = settings.autoGainControl,
                        onCheckedChange = { onUpdate(settings.copy(autoGainControl = it)) }
                    )
                }

                Spacer(Modifier.height(16.dp))
                Text(
                    text = "Offline Transcription (TinyASR)",
                    fontFamily = OutfitFontFamily,
                    color = colors.onSurfaceMuted,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Spacer(Modifier.height(8.dp))

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(colors.surfaceCard)
                            .clickable { onOpenAsrModels() }
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(colors.primaryContainer)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Translate,
                                contentDescription = null,
                                tint = colors.onPrimaryContainer,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Language & offline models",
                                color = colors.onSurface,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (asrLanguageReady) "$asrLanguageName · Ready offline"
                                else "$asrLanguageName · Download (~32 MB)",
                                color = if (asrLanguageReady) colors.primary else colors.onSurfaceMuted,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = "Manage languages",
                            tint = colors.onSurfaceMuted,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    AudioSettingSwitchRow(
                        title = "Auto-transcribe clips",
                        description = "Automatically transcribe right after stopping",
                        checked = autoTranscribe,
                        onCheckedChange = onToggleAutoTranscribe
                    )
                }

                Spacer(Modifier.height(16.dp))
                Text(
                    text = "App updates",
                    fontFamily = OutfitFontFamily,
                    color = colors.onSurfaceMuted,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Spacer(Modifier.height(8.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(if (availableUpdate != null) colors.primaryContainer else colors.surfaceCard)
                        .clickable(enabled = !isCheckingUpdate) { onCheckOrOpenUpdate() }
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(if (availableUpdate != null) colors.primary else colors.surfaceContainer)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SystemUpdate,
                            contentDescription = null,
                            tint = if (availableUpdate != null) colors.onPrimary else colors.primary,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (availableUpdate != null) "Update to ${availableUpdate.latestTag}"
                            else "Check for updates",
                            color = if (availableUpdate != null) colors.onPrimaryContainer else colors.onSurface,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = when {
                                isCheckingUpdate -> "Checking GitHub Releases…"
                                availableUpdate != null -> "Installed v$appVersionName · Tap to download"
                                else -> "Pulse v$appVersionName · Up to date"
                            },
                            color = if (availableUpdate != null) colors.onPrimaryContainer.copy(alpha = 0.82f) else colors.onSurfaceMuted,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    if (isCheckingUpdate) {
                        CircularProgressIndicator(
                            color = colors.primary,
                            strokeWidth = 2.2.dp,
                            modifier = Modifier.size(18.dp)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = "Check for updates",
                            tint = if (availableUpdate != null) colors.onPrimaryContainer else colors.onSurfaceMuted,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))
                Row(
                    horizontalArrangement = Arrangement.End,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    DialogPrimaryButton(text = "Done", onClick = onDismiss)
                }
            }
        }
    }
}

@Composable
private fun AudioSettingSwitchRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val colors = LocalPulseColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(colors.surfaceCard)
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = colors.onSurface,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = description,
                color = colors.onSurfaceMuted,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                lineHeight = 16.sp
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            thumbContent = if (checked) {
                {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = colors.onPrimaryContainer,
                        modifier = Modifier.size(16.dp)
                    )
                }
            } else null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = colors.onPrimary,
                checkedTrackColor = colors.primary,
                checkedBorderColor = colors.primary,
                uncheckedThumbColor = colors.onSurfaceMuted,
                uncheckedTrackColor = colors.surfaceHigh,
                uncheckedBorderColor = colors.onSurfaceMuted
            )
        )
    }
}

// =============================================================================
// 4. CRASH RECOVERY DIALOG
// =============================================================================

@Composable
fun RecoverDraftDialog(
    draft: PendingDraft,
    onRecover: () -> Unit,
    onDiscard: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalPulseColors.current
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(32.dp),
            color = colors.surfaceLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(24.dp)) {
                Text(
                    text = "Recover recording?",
                    fontFamily = OutfitFontFamily,
                    color = colors.onSurface,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Spacer(Modifier.height(14.dp))
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(colors.surfaceCard)
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    Text(
                        text = "Duration ~${Formatters.formatSec(draft.elapsedMs / 1000.0)}",
                        color = colors.onSurface,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = Formatters.formatRelativeDate(draft.startedAt),
                        color = colors.onSurfaceMuted,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "An unfinished recording was saved safely on this device. Recover or discard it before starting a new recording.",
                    color = colors.onSurfaceMuted,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    lineHeight = 19.sp
                )
                Spacer(Modifier.height(18.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    DialogFlatButton(text = "Discard", onClick = onDiscard)
                    DialogPrimaryButton(text = "Recover", onClick = onRecover)
                }
            }
        }
    }
}

// =============================================================================
// 5. DISCARD RECORDING CONFIRMATION DIALOG (> 5s)
// =============================================================================

@Composable
fun DiscardRecordingDialog(
    elapsedMs: Long,
    onKeep: () -> Unit,
    onDiscard: () -> Unit
) {
    val colors = LocalPulseColors.current
    Dialog(onDismissRequest = onKeep) {
        Surface(
            shape = RoundedCornerShape(32.dp),
            color = colors.surfaceLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(24.dp)) {
                Text(
                    text = "Discard recording?",
                    fontFamily = OutfitFontFamily,
                    color = colors.onSurface,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "You’ve recorded ${Formatters.formatSec(elapsedMs / 1000.0)}. Discarding will permanently remove this recording and its flags.",
                    color = colors.onSurfaceMuted,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    lineHeight = 19.sp
                )
                Spacer(Modifier.height(18.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    DialogFlatButton(text = "Keep recording", onClick = onKeep)
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(colors.errorContainer)
                            .clickable(onClick = onDiscard)
                            .padding(horizontal = 20.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = "Discard",
                            color = colors.onErrorContainer,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DialogFlatButton(text: String, onClick: () -> Unit) {
    val colors = LocalPulseColors.current
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Text(
            text = text,
            color = colors.primary,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun DialogPrimaryButton(text: String, onClick: () -> Unit) {
    val colors = LocalPulseColors.current
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(colors.primary)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp)
    ) {
        Text(
            text = text,
            color = colors.onPrimary,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

// =============================================================================
// 6. TINYASR OFFLINE LANGUAGE MODELS DIALOG
// =============================================================================

@Composable
fun TranscriptionModelsDialog(
    selectedCode: String,
    catalog: List<AsrLanguageOption>,
    isLoadingCatalog: Boolean,
    downloadState: AsrDownloadState?,
    onSelectOrDownload: (AsrLanguageOption) -> Unit,
    onDeletePack: (AsrLanguageOption) -> Unit,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalPulseColors.current
    var query by remember { mutableStateOf("") }
    val filtered = remember(catalog, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) catalog
        else catalog.filter {
            it.displayName.lowercase().contains(q) || it.code.lowercase().contains(q)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(32.dp),
            color = colors.surfaceLow,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 28.dp)
                .widthIn(max = 460.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(22.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Offline Voice Models",
                            fontFamily = OutfitFontFamily,
                            color = colors.onSurface,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "Telegram TinyASR · 100% on-device (~32 MB/pack)",
                            color = colors.onSurfaceMuted,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(colors.surfaceContainer)
                            .clickable { onDismiss() }
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close",
                            tint = colors.onSurface,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))

                // Active download progress banner
                if (downloadState != null) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(colors.primaryContainer)
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = downloadState.statusText,
                            color = colors.onPrimaryContainer,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                        if (downloadState.progress < 0f) {
                            LinearProgressIndicator(
                                color = colors.primary,
                                trackColor = colors.surfaceCard.copy(alpha = 0.45f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(CircleShape)
                            )
                        } else {
                            LinearProgressIndicator(
                                progress = { downloadState.progress.coerceIn(0f, 1f) },
                                color = colors.primary,
                                trackColor = colors.surfaceCard.copy(alpha = 0.45f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(CircleShape)
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                }

                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    placeholder = {
                        Text(
                            text = "Search 75 languages (English, Bengali…)",
                            fontSize = 13.5.sp,
                            color = colors.onSurfaceMuted
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = colors.onSurfaceMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    trailingIcon = if (query.isNotEmpty()) {
                        {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Clear",
                                tint = colors.onSurfaceMuted,
                                modifier = Modifier
                                    .size(18.dp)
                                    .clickable { query = "" }
                            )
                        }
                    } else null,
                    shape = RoundedCornerShape(18.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.primary,
                        unfocusedBorderColor = colors.outlineSoft,
                        focusedContainerColor = colors.surfaceCard,
                        unfocusedContainerColor = colors.surfaceCard,
                        focusedTextColor = colors.onSurface,
                        unfocusedTextColor = colors.onSurface
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(10.dp))

                if (isLoadingCatalog && catalog.isEmpty()) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp)
                    ) {
                        CircularProgressIndicator(color = colors.primary)
                    }
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(310.dp)
                    ) {
                        items(filtered, key = { it.code }) { option ->
                            val isSelected = option.code.equals(selectedCode, ignoreCase = true)
                            val isDownloadingThis = downloadState?.packFileName == option.packFileName

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(if (isSelected) colors.primaryContainer else colors.surfaceCard)
                                    .clickable(enabled = downloadState == null) {
                                        onSelectOrDownload(option)
                                    }
                                    .padding(horizontal = 13.dp, vertical = 11.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = option.displayName,
                                        color = if (isSelected) colors.onPrimaryContainer else colors.onSurface,
                                        fontSize = 14.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    val sub = when {
                                        isDownloadingThis -> "Downloading pack…"
                                        option.isDownloaded && isSelected -> "Active · Ready offline"
                                        option.isDownloaded -> "Ready offline · Tap to select"
                                        else -> "${option.code} · Tap to download (~32 MB)"
                                    }
                                    Text(
                                        text = sub,
                                        color = if (isSelected) colors.onPrimaryContainer.copy(alpha = 0.8f) else colors.onSurfaceMuted,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }

                                if (isDownloadingThis) {
                                    CircularProgressIndicator(
                                        color = colors.primary,
                                        strokeWidth = 2.5.dp,
                                        modifier = Modifier.size(20.dp)
                                    )
                                } else if (option.isDownloaded) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = "Downloaded",
                                        tint = if (isSelected) colors.onPrimaryContainer else colors.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(30.dp)
                                            .clip(CircleShape)
                                            .background(colors.surfaceContainer)
                                            .clickable(enabled = downloadState == null) {
                                                onDeletePack(option)
                                            }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = "Delete pack",
                                            tint = colors.onSurfaceMuted,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.Download,
                                        contentDescription = "Download",
                                        tint = colors.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    DialogFlatButton(text = "Refresh list", onClick = onRefresh)
                    DialogPrimaryButton(text = "Done", onClick = onDismiss)
                }
            }
        }
    }
}

// =============================================================================
// 7. APP UPDATE AVAILABLE DIALOG
// =============================================================================

@Composable
fun AppUpdateDialog(
    update: AppUpdateInfo,
    onDownload: () -> Unit,
    onViewReleaseNotes: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalPulseColors.current
    val cleanedNotes = remember(update.releaseNotes) {
        update.releaseNotes
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .take(8)
            .joinToString("\n")
            .ifBlank { "A new version of Pulse is ready on GitHub Releases." }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(32.dp),
            color = colors.surfaceLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(24.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(colors.primaryContainer)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SystemUpdate,
                            contentDescription = null,
                            tint = colors.onPrimaryContainer,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Update available",
                            fontFamily = OutfitFontFamily,
                            color = colors.onSurface,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Box(
                            modifier = Modifier
                                .padding(top = 3.dp)
                                .clip(CircleShape)
                                .background(colors.secondaryContainer)
                                .padding(horizontal = 9.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "v${update.currentVersion} → ${update.latestTag}",
                                color = colors.onSecondaryContainer,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(colors.surfaceCard)
                        .padding(14.dp)
                ) {
                    Text(
                        text = update.releaseName,
                        color = colors.onSurface,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = cleanedNotes,
                        color = colors.onSurfaceMuted,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        lineHeight = 18.sp
                    )
                }

                Spacer(Modifier.height(18.dp))

                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    DialogFlatButton(text = "Later", onClick = onDismiss)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (update.apkDownloadUrl != null) {
                            DialogFlatButton(text = "Notes", onClick = onViewReleaseNotes)
                        }
                        DialogPrimaryButton(
                            text = if (update.apkDownloadUrl != null) "Update now" else "Open release",
                            onClick = onDownload
                        )
                    }
                }
            }
        }
    }
}
