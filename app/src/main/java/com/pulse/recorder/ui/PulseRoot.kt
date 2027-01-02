package com.pulse.recorder.ui

import android.app.Activity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pulse.recorder.model.AppTab
import com.pulse.recorder.model.PulseTheme
import com.pulse.recorder.model.RecState
import com.pulse.recorder.ui.components.OutlinedMicIcon
import com.pulse.recorder.ui.components.WordmarkScallopCanvas
import com.pulse.recorder.ui.dialogs.AppUpdateDialog
import com.pulse.recorder.ui.dialogs.AudioSettingsDialog
import com.pulse.recorder.ui.dialogs.DiscardRecordingDialog
import com.pulse.recorder.ui.dialogs.RecoverDraftDialog
import com.pulse.recorder.ui.dialogs.RenameDialog
import com.pulse.recorder.ui.dialogs.TranscriptionModelsDialog
import com.pulse.recorder.ui.dialogs.TrimDialog
import com.pulse.recorder.ui.screens.LibraryScreen
import com.pulse.recorder.ui.screens.StudioScreen
import com.pulse.recorder.ui.theme.LocalPulseColors
import com.pulse.recorder.ui.theme.OutfitFontFamily
import com.pulse.recorder.ui.theme.PulseAppTheme
import com.pulse.recorder.ui.theme.swatchGradientColors
import com.pulse.recorder.util.DeviceFeedback
import com.pulse.recorder.viewmodel.PulseViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

private val ThemeRevealEasing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)

@Composable
fun PulseRoot(
    viewModel: PulseViewModel,
    onRequestMicAndStart: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val graphicsLayer = rememberGraphicsLayer()

    var rootSize by remember { mutableStateOf(IntSize(1, 1)) }
    var revealSnapshot by remember { mutableStateOf<ImageBitmap?>(null) }
    var revealOrigin by remember { mutableStateOf(Offset.Zero) }
    var revealMaxRadius by remember { mutableFloatStateOf(1f) }
    val revealProgress = remember { Animatable(0f) }
    var revealJob by remember { mutableStateOf<Job?>(null) }

    // Smooth choreographed entrance animation when opening Pulse
    val reducedMotion = remember(context) { DeviceFeedback.isReducedMotionEnabled(context) }
    val topBarEnter = remember { Animatable(if (reducedMotion) 1f else 0f) }
    val logoPopEnter = remember { Animatable(if (reducedMotion) 1f else 0f) }
    val contentEnter = remember { Animatable(if (reducedMotion) 1f else 0f) }
    val navEnter = remember { Animatable(if (reducedMotion) 1f else 0f) }

    LaunchedEffect(Unit) {
        if (reducedMotion) return@LaunchedEffect
        launch {
            topBarEnter.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing)
            )
        }
        launch {
            logoPopEnter.animateTo(
                targetValue = 1f,
                animationSpec = spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow)
            )
        }
        launch {
            delay(55L)
            contentEnter.animateTo(
                targetValue = 1f,
                animationSpec = spring(dampingRatio = 0.80f, stiffness = Spring.StiffnessMediumLow)
            )
        }
        launch {
            delay(115L)
            navEnter.animateTo(
                targetValue = 1f,
                animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow)
            )
        }
    }

    fun triggerThemeReveal(origin: Offset, applyChange: () -> Unit) {
        if (DeviceFeedback.isReducedMotionEnabled(context) || rootSize.width <= 1 || rootSize.height <= 1) {
            applyChange()
            return
        }
        revealJob?.cancel()
        revealJob = scope.launch {
            val captured = try {
                graphicsLayer.toImageBitmap()
            } catch (_: Throwable) {
                null
            }
            if (captured == null) {
                applyChange()
                return@launch
            }
            val ox = origin.x.coerceIn(0f, rootSize.width.toFloat())
            val oy = origin.y.coerceIn(0f, rootSize.height.toFloat())
            val maxR = hypot(
                max(ox, rootSize.width - ox),
                max(oy, rootSize.height - oy)
            ).coerceAtLeast(1f)

            revealOrigin = Offset(ox, oy)
            revealMaxRadius = maxR
            revealProgress.snapTo(0f)
            revealSnapshot = captured
            applyChange()

            try {
                revealProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 650, easing = ThemeRevealEasing)
                )
            } finally {
                revealSnapshot = null
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.snackbars.collectLatest { event ->
            snackbarHostState.currentSnackbarData?.dismiss()
            val result = snackbarHostState.showSnackbar(
                message = event.message,
                actionLabel = event.actionLabel,
                duration = if (event.durationMs >= 4500L) SnackbarDuration.Long else SnackbarDuration.Short
            )
            if (result == SnackbarResult.ActionPerformed) {
                event.onAction?.invoke()
            }
        }
    }

    PulseAppTheme(
        pulseTheme = uiState.theme,
        themeMode = uiState.themeMode
    ) {
        val colors = LocalPulseColors.current
        val view = LocalView.current
        if (!view.isInEditMode) {
            SideEffect {
                val window = (view.context as? Activity)?.window ?: return@SideEffect
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !colors.isDark
                controller.isAppearanceLightNavigationBars = !colors.isDark
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { rootSize = it }
        ) {
            Box(
                contentAlignment = Alignment.TopCenter,
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithContent {
                        graphicsLayer.record {
                            this@drawWithContent.drawContent()
                        }
                        drawLayer(graphicsLayer)
                    }
                    .background(colors.surface)
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 500.dp)
                        .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 96.dp)
                ) {
                    PulseTopBar(
                        activeTheme = uiState.theme,
                        isDark = colors.isDark,
                        hasUpdate = uiState.availableUpdate != null,
                        logoPopProgress = logoPopEnter.value,
                        onCycleTheme = { origin ->
                            triggerThemeReveal(origin) {
                                viewModel.cycleTheme()
                            }
                        },
                        onOpenSettings = { viewModel.openSettings() },
                        onToggleDarkMode = { origin ->
                            triggerThemeReveal(origin) {
                                viewModel.toggleDarkMode(colors.isDark)
                            }
                        },
                        modifier = Modifier.graphicsLayer {
                            val p = topBarEnter.value.coerceIn(0f, 1f)
                            alpha = p
                            translationY = (1f - p) * (-14.dp.toPx())
                        }
                    )

                    AnimatedContent(
                        targetState = uiState.activeTab,
                        transitionSpec = {
                            val toLibrary = targetState == AppTab.LIBRARY
                            val enterSlide = slideInHorizontally(tween(300)) { full -> if (toLibrary) full / 8 else -full / 8 }
                            val exitSlide = slideOutHorizontally(tween(220)) { full -> if (toLibrary) -full / 10 else full / 10 }
                            (enterSlide + fadeIn(tween(280))) togetherWith (exitSlide + fadeOut(tween(200)))
                        },
                        label = "tabContent",
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .graphicsLayer {
                                val p = contentEnter.value
                                alpha = p.coerceIn(0f, 1f)
                                translationY = (1f - p) * 22.dp.toPx()
                                val s = 0.96f + 0.04f * p
                                scaleX = s
                                scaleY = s
                            }
                    ) { tab ->
                        when (tab) {
                            AppTab.STUDIO -> StudioScreen(
                                uiState = uiState,
                                onRecordOrStop = {
                                    if (uiState.recState == RecState.IDLE) onRequestMicAndStart()
                                    else viewModel.stopRecording()
                                },
                                onTogglePause = { viewModel.togglePauseRecording() },
                                onDiscard = { viewModel.requestDiscardRecording() },
                                onAddFlag = { viewModel.addLiveFlag() },
                                onOpenRecoverDraft = { viewModel.openRecoverDialog() }
                            )
                            AppTab.LIBRARY -> LibraryScreen(
                                uiState = uiState,
                                onReturnToStudio = { viewModel.switchTab(AppTab.STUDIO) },
                                onSearchChange = { viewModel.setSearchQuery(it) },
                                onSortChange = { viewModel.setSortOrder(it) },
                                onToggleSelectMode = { viewModel.setSelectMode(it) },
                                onToggleSelectAll = { viewModel.toggleSelectAllVisible() },
                                onBulkDelete = { viewModel.deleteSelectedClips() },
                                onCardClick = { viewModel.toggleExpandClip(it) },
                                onPlayToggle = { viewModel.playOrToggleClip(it) },
                                onSeekClip = { clip, sec, autoPlay -> viewModel.seekClip(clip, sec, autoPlay) },
                                onSeekBy = { clip, delta -> viewModel.seekBy(clip, delta) },
                                onCycleSpeed = { viewModel.cyclePlaybackSpeed() },
                                onSelectPlayStyle = { viewModel.setPlayStyle(it) },
                                onFlagHere = { viewModel.addFlagAtCurrentPosition(it) },
                                onRenameFlag = { clip, idx -> viewModel.openRenameFlag(clip, idx) },
                                onDeleteFlag = { clip, idx -> viewModel.deleteFlag(clip, idx) },
                                onShare = { viewModel.shareClip(it) },
                                onTrim = { viewModel.openTrim(it) },
                                onRenameClip = { viewModel.openRenameClip(it) },
                                onExport = { viewModel.exportClip(it) },
                                onDeleteClip = { viewModel.deleteClip(it) },
                                onTranscribeClip = { viewModel.transcribeClip(it) },
                                onCopyTranscript = { viewModel.copyTranscript(it) },
                                onOpenAsrModels = { viewModel.openAsrModelsDialog() }
                            )
                        }
                    }
                }

                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 86.dp, start = 16.dp, end = 16.dp)
                ) { data ->
                    Surface(
                        shape = CircleShape,
                        color = colors.onSurface,
                        contentColor = colors.surface,
                        shadowElevation = 6.dp
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 11.dp)
                        ) {
                            Text(
                                text = data.visuals.message,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            val action = data.visuals.actionLabel
                            if (action != null) {
                                Text(
                                    text = action,
                                    color = colors.primaryContainer,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { data.performAction() }
                                        .padding(horizontal = 4.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }

                FloatingBottomNav(
                    activeTab = uiState.activeTab,
                    clipCount = uiState.clips.size,
                    onSelectTab = { tab ->
                        viewModel.switchTab(tab)
                    },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 16.dp)
                        .graphicsLayer {
                            val p = navEnter.value
                            alpha = p.coerceIn(0f, 1f)
                            translationY = (1f - p) * 32.dp.toPx()
                            val s = 0.90f + 0.10f * p
                            scaleX = s
                            scaleY = s
                        }
                )
            }

            val snap = revealSnapshot
            if (snap != null) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val radius = (revealMaxRadius * revealProgress.value).coerceAtLeast(0.5f)
                    val circlePath = Path().apply {
                        addOval(Rect(center = revealOrigin, radius = radius))
                    }
                    clipPath(path = circlePath, clipOp = ClipOp.Difference) {
                        drawImage(
                            image = snap,
                            dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt())
                        )
                    }
                }
            }
        }

        uiState.trimSession?.let { session ->
            TrimDialog(
                session = session,
                previewPlaying = uiState.trimPreviewPlaying,
                previewSec = uiState.trimPreviewSec,
                onPreparePreview = { s, e -> viewModel.prepareTrimPreview(session, s, e) },
                onTogglePreview = { viewModel.toggleTrimPreview() },
                onPausePreview = { viewModel.pauseTrimPreview() },
                onSaveCopy = { s, e -> viewModel.saveTrimmedCopy(s, e) },
                onNoSoundFound = { viewModel.showMessage("No clear sound found") },
                onDismiss = { viewModel.closeTrim() }
            )
        }

        uiState.renameTarget?.let { target ->
            RenameDialog(
                target = target,
                onConfirm = { viewModel.confirmRename(it) },
                onDismiss = { viewModel.closeRename() }
            )
        }

        if (uiState.showSettingsDialog) {
            AudioSettingsDialog(
                settings = uiState.audioSettings,
                waveStyle = uiState.waveStyle,
                asrLanguageName = uiState.asrLanguageName,
                asrLanguageReady = uiState.asrLanguageReady,
                autoTranscribe = uiState.autoTranscribe,
                appVersionName = uiState.appVersionName,
                availableUpdate = uiState.availableUpdate,
                isCheckingUpdate = uiState.isCheckingUpdate,
                onSelectWaveStyle = { viewModel.setWaveStyle(it) },
                onUpdate = { viewModel.updateAudioSettings(it) },
                onToggleAutoTranscribe = { viewModel.setAutoTranscribe(it) },
                onOpenAsrModels = {
                    viewModel.closeSettings()
                    viewModel.openAsrModelsDialog()
                },
                onCheckOrOpenUpdate = {
                    if (uiState.availableUpdate != null) {
                        viewModel.closeSettings()
                        viewModel.openUpdateDialog()
                    } else {
                        viewModel.checkForAppUpdate(manual = true)
                    }
                },
                onDismiss = { viewModel.closeSettings() }
            )
        }

        if (uiState.showUpdateDialog && uiState.availableUpdate != null) {
            val update = uiState.availableUpdate!!
            AppUpdateDialog(
                update = update,
                onDownload = { viewModel.openUpdateDownload(update) },
                onViewReleaseNotes = { viewModel.openUpdateReleaseNotes(update) },
                onDismiss = { viewModel.dismissUpdateDialog(rememberForVersion = true) }
            )
        }

        if (uiState.showAsrModelsDialog) {
            TranscriptionModelsDialog(
                selectedCode = uiState.asrLanguageCode,
                catalog = uiState.asrCatalog,
                isLoadingCatalog = uiState.asrCatalogLoading,
                downloadState = uiState.asrDownload,
                onSelectOrDownload = { viewModel.selectOrDownloadAsrLanguage(it) },
                onDeletePack = { viewModel.deleteAsrLanguagePack(it) },
                onRefresh = { viewModel.refreshAsrCatalog(forceRefresh = true) },
                onDismiss = { viewModel.closeAsrModelsDialog() }
            )
        }

        if (uiState.showRecoverDialog && uiState.pendingDraft != null) {
            RecoverDraftDialog(
                draft = uiState.pendingDraft!!,
                onRecover = { viewModel.recoverPendingDraft() },
                onDiscard = { viewModel.discardPendingDraft() },
                onDismiss = { viewModel.closeRecoverDialog() }
            )
        }

        if (uiState.showDiscardDialog) {
            DiscardRecordingDialog(
                elapsedMs = uiState.elapsedMs,
                onKeep = { viewModel.dismissDiscardDialog() },
                onDiscard = { viewModel.confirmDiscardRecording() }
            )
        }
    }
}

@Composable
private fun PulseTopBar(
    activeTheme: PulseTheme,
    isDark: Boolean,
    hasUpdate: Boolean,
    logoPopProgress: Float,
    onCycleTheme: (Offset) -> Unit,
    onOpenSettings: () -> Unit,
    onToggleDarkMode: (Offset) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalPulseColors.current
    var themeBtnCenter by remember { mutableStateOf(Offset.Zero) }
    var modeBtnCenter by remember { mutableStateOf(Offset.Zero) }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(30.dp)
                    .graphicsLayer {
                        val s = 0.72f + 0.28f * logoPopProgress
                        scaleX = s
                        scaleY = s
                        rotationZ = (1f - logoPopProgress) * (-18f)
                    }
            ) {
                WordmarkScallopCanvas(
                    color = colors.primary,
                    modifier = Modifier.size(30.dp)
                )
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(colors.onPrimary)
                )
            }
            Text(
                text = "Pulse",
                fontFamily = OutfitFontFamily,
                color = colors.onSurface,
                fontSize = 22.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.65).sp
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(40.dp)
                    .onGloballyPositioned { coords ->
                        val pos = coords.positionInRoot()
                        themeBtnCenter = Offset(
                            pos.x + coords.size.width / 2f,
                            pos.y + coords.size.height / 2f
                        )
                    }
                    .clip(CircleShape)
                    .background(colors.surfaceContainer)
                    .semantics { contentDescription = "Switch theme color (${activeTheme.label})" }
                    .clickable(
                        role = Role.Button,
                        onClick = { onCycleTheme(themeBtnCenter) }
                    )
            ) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .border(1.5.dp, colors.onSurface, RoundedCornerShape(8.dp))
                        .padding(2.5.dp)
                        .clip(RoundedCornerShape(5.5.dp))
                        .background(Brush.linearGradient(swatchGradientColors(activeTheme)))
                )
            }

            Box(modifier = Modifier.size(40.dp)) {
                TopIconButton(
                    icon = Icons.Rounded.Tune,
                    contentDescription = "Settings",
                    onClick = onOpenSettings
                )
                if (hasUpdate) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 5.dp, end = 5.dp)
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(colors.primary)
                    )
                }
            }

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(40.dp)
                    .onGloballyPositioned { coords ->
                        val pos = coords.positionInRoot()
                        modeBtnCenter = Offset(
                            pos.x + coords.size.width / 2f,
                            pos.y + coords.size.height / 2f
                        )
                    }
                    .clip(CircleShape)
                    .background(colors.surfaceContainer)
                    .clickable { onToggleDarkMode(modeBtnCenter) }
            ) {
                Icon(
                    imageVector = if (isDark) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                    contentDescription = "Toggle dark mode",
                    tint = colors.onSurface,
                    modifier = Modifier.size(19.dp)
                )
            }
        }
    }
}

@Composable
private fun TopIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit
) {
    val colors = LocalPulseColors.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(colors.surfaceContainer)
            .clickable(onClick = onClick)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = colors.onSurface,
            modifier = Modifier.size(19.dp)
        )
    }
}

@Composable
private fun FloatingBottomNav(
    activeTab: AppTab,
    clipCount: Int,
    onSelectTab: (AppTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalPulseColors.current
    Surface(
        shape = CircleShape,
        color = colors.surfaceHigh.copy(alpha = 0.94f),
        border = BorderStroke(1.dp, colors.outlineSoft),
        shadowElevation = 10.dp,
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(6.dp)
        ) {
            NavPillItem(
                label = "Record",
                active = activeTab == AppTab.STUDIO,
                badgeCount = null,
                onClick = { onSelectTab(AppTab.STUDIO) },
                iconContent = { tint ->
                    OutlinedMicIcon(
                        tint = tint,
                        strokeRatio = 2.3f / 24f,
                        includeStem = false,
                        modifier = Modifier.size(18.dp)
                    )
                }
            )
            NavPillItem(
                label = "Library",
                active = activeTab == AppTab.LIBRARY,
                badgeCount = clipCount,
                onClick = { onSelectTab(AppTab.LIBRARY) },
                iconContent = { tint ->
                    Icon(
                        imageVector = Icons.Rounded.LibraryMusic,
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier.size(18.dp)
                    )
                }
            )
        }
    }
}

@Composable
private fun NavPillItem(
    label: String,
    active: Boolean,
    badgeCount: Int?,
    onClick: () -> Unit,
    iconContent: @Composable (Color) -> Unit
) {
    val colors = LocalPulseColors.current
    val bg by animateColorAsState(
        targetValue = if (active) colors.primaryContainer else Color.Transparent,
        animationSpec = tween(220),
        label = "navBg"
    )
    val fg by animateColorAsState(
        targetValue = if (active) colors.onPrimaryContainer else colors.onSurfaceMuted,
        animationSpec = tween(220),
        label = "navFg"
    )
    val hPad by animateDpAsState(
        targetValue = if (active) 22.dp else 18.dp,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessMedium),
        label = "navPad"
    )

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        modifier = Modifier
            .clip(CircleShape)
            .background(bg)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = hPad, vertical = 10.dp)
    ) {
        iconContent(fg)
        Text(
            text = label,
            color = fg,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Bold
        )
        if (badgeCount != null) {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(
                        if (active) colors.onPrimaryContainer.copy(alpha = 0.14f)
                        else colors.onSurface.copy(alpha = 0.10f)
                    )
                    .padding(horizontal = 7.dp, vertical = 2.dp)
            ) {
                Text(
                    text = badgeCount.toString(),
                    color = fg,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }
    }
}
