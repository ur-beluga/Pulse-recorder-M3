package com.pulse.recorder.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pulse.recorder.model.AudioClip
import com.pulse.recorder.model.Formatters
import com.pulse.recorder.model.LibraryPlayStyle
import com.pulse.recorder.model.RecState
import com.pulse.recorder.model.SortOrder
import com.pulse.recorder.ui.components.LibraryWaveScrubber
import com.pulse.recorder.ui.components.PlayPauseMorphButton
import com.pulse.recorder.ui.theme.LocalPulseColors
import com.pulse.recorder.ui.theme.OutfitFontFamily
import com.pulse.recorder.viewmodel.PulseUiState
import kotlin.math.max

@Composable
fun LibraryScreen(
    uiState: PulseUiState,
    onReturnToStudio: () -> Unit,
    onSearchChange: (String) -> Unit,
    onSortChange: (SortOrder) -> Unit,
    onToggleSelectMode: (Boolean) -> Unit,
    onToggleSelectAll: () -> Unit,
    onBulkDelete: () -> Unit,
    onCardClick: (String) -> Unit,
    onPlayToggle: (AudioClip) -> Unit,
    onSeekClip: (AudioClip, Double, Boolean) -> Unit,
    onSeekBy: (AudioClip, Double) -> Unit,
    onCycleSpeed: () -> Unit,
    onSelectPlayStyle: (LibraryPlayStyle) -> Unit,
    onFlagHere: (AudioClip) -> Unit,
    onRenameFlag: (AudioClip, Int) -> Unit,
    onDeleteFlag: (AudioClip, Int) -> Unit,
    onShare: (AudioClip) -> Unit,
    onTrim: (AudioClip) -> Unit,
    onRenameClip: (AudioClip) -> Unit,
    onExport: (AudioClip) -> Unit,
    onDeleteClip: (AudioClip) -> Unit,
    onTranscribeClip: (AudioClip) -> Unit,
    onCopyTranscript: (AudioClip) -> Unit,
    onOpenAsrModels: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalPulseColors.current
    val visibleClips = uiState.visibleClips
    val recActive = uiState.recState != RecState.IDLE
    var sortMenuExpanded by remember { mutableStateOf(false) }

    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxSize()
            .padding(top = 12.dp)
    ) {
        // Active recording banner when browsing Library mid-recording
        if (recActive) {
            val isPaused = uiState.recState == RecState.PAUSED
            Surface(
                shape = CircleShape,
                color = if (isPaused) colors.tertiaryContainer else colors.errorContainer,
                contentColor = if (isPaused) colors.onTertiaryContainer else colors.onErrorContainer,
                onClick = onReturnToStudio,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (isPaused) colors.tertiary else colors.rec)
                        )
                        Text(
                            text = if (isPaused) "Paused" else "Recording",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = Formatters.formatSec(uiState.elapsedMs / 1000.0),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Return",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        // Library header + Search pill
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "Library",
                fontFamily = OutfitFontFamily,
                color = colors.onSurface,
                fontSize = 24.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.7).sp
            )
            SearchField(
                value = uiState.searchQuery,
                onValueChange = onSearchChange,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .widthIn(min = 140.dp, max = 220.dp)
            )
        }

        // Sort + Select row OR Bulk Selection bar
        if (uiState.clips.isNotEmpty() && !uiState.selectMode) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(colors.surfaceContainer)
                            .clickable { sortMenuExpanded = true }
                            .padding(start = 14.dp, end = 10.dp, top = 7.dp, bottom = 7.dp)
                    ) {
                        Text(
                            text = uiState.sortOrder.label,
                            color = colors.onSurface,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = "Sort recordings",
                            tint = colors.onSurfaceMuted,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    DropdownMenu(
                        expanded = sortMenuExpanded,
                        onDismissRequest = { sortMenuExpanded = false }
                    ) {
                        SortOrder.entries.forEach { order ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = order.label,
                                        fontWeight = if (order == uiState.sortOrder) FontWeight.ExtraBold else FontWeight.Medium
                                    )
                                },
                                onClick = {
                                    sortMenuExpanded = false
                                    onSortChange(order)
                                }
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(colors.surfaceContainer)
                        .clickable { onToggleSelectMode(true) }
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = "Select",
                        color = colors.onSurface,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        } else if (uiState.selectMode) {
            val selectedCount = uiState.selectedIds.size
            val allSelected = visibleClips.isNotEmpty() && selectedCount == visibleClips.size
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(CircleShape)
                    .background(colors.surfaceContainer)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Text(
                    text = "$selectedCount selected",
                    color = colors.onSurface,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.padding(start = 4.dp)
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = if (allSelected) "Deselect all" else "Select all",
                        color = colors.primary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable(onClick = onToggleSelectAll)
                            .padding(horizontal = 8.dp, vertical = 5.dp)
                    )
                    Box(
                        modifier = Modifier
                            .alpha(if (selectedCount > 0) 1f else 0.45f)
                            .clip(CircleShape)
                            .background(colors.errorContainer)
                            .clickable(enabled = selectedCount > 0, onClick = onBulkDelete)
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "Delete",
                            color = colors.onErrorContainer,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(colors.surfaceHigh)
                            .clickable { onToggleSelectMode(false) }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "Done",
                            color = colors.onSurface,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // Clips list
        if (visibleClips.isEmpty()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                Text(
                    text = if (uiState.clips.isNotEmpty()) "No matching recordings" else "No recordings yet",
                    color = colors.onSurfaceMuted,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                items(visibleClips, key = { it.id }) { clip ->
                    val isExpanded = !uiState.selectMode && uiState.expandedClipId == clip.id
                    val isSelected = uiState.selectMode && clip.id in uiState.selectedIds
                    val isLoaded = uiState.loadedClipId == clip.id
                    val isPlaying = isLoaded && uiState.isPlaying
                    val curSec = if (isLoaded) uiState.currentPlaySec else 0.0
                    val durSec = if (isLoaded && uiState.currentPlayDurSec > 0.0) uiState.currentPlayDurSec else clip.durationSec

                    ClipCard(
                        clip = clip,
                        expanded = isExpanded,
                        selectMode = uiState.selectMode,
                        selected = isSelected,
                        isPlaying = isPlaying,
                        currentSec = curSec,
                        durationSec = durSec,
                        playbackSpeed = uiState.playbackSpeed,
                        playStyle = uiState.playStyle,
                        recActive = recActive,
                        onHeaderClick = { onCardClick(clip.id) },
                        onPlayToggle = { onPlayToggle(clip) },
                        onSeekRatio = { ratio -> onSeekClip(clip, ratio * durSec, false) },
                        onSeekToSec = { sec -> onSeekClip(clip, sec, true) },
                        onSeekBy = { delta -> onSeekBy(clip, delta) },
                        onCycleSpeed = onCycleSpeed,
                        onSelectPlayStyle = onSelectPlayStyle,
                        onFlagHere = { onFlagHere(clip) },
                        onRenameFlag = { idx -> onRenameFlag(clip, idx) },
                        onDeleteFlag = { idx -> onDeleteFlag(clip, idx) },
                        onShare = { onShare(clip) },
                        onTrim = { onTrim(clip) },
                        onRenameClip = { onRenameClip(clip) },
                        onExport = { onExport(clip) },
                        onDeleteClip = { onDeleteClip(clip) },
                        isTranscribing = clip.id in uiState.transcribingClipIds,
                        asrLanguageLabel = uiState.asrLanguageName,
                        onTranscribe = { onTranscribeClip(clip) },
                        onCopyTranscript = { onCopyTranscript(clip) },
                        onOpenAsrModels = onOpenAsrModels
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalPulseColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .clip(CircleShape)
            .background(colors.surfaceContainer)
            .padding(horizontal = 13.dp, vertical = 9.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = null,
            tint = colors.onSurfaceMuted,
            modifier = Modifier.size(16.dp)
        )
        Box(modifier = Modifier.weight(1f)) {
            if (value.isEmpty()) {
                Text(
                    text = "Search...",
                    color = colors.onSurfaceMuted.copy(alpha = 0.8f),
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TextStyle(
                    color = colors.onSurface,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold
                ),
                cursorBrush = SolidColor(colors.primary),
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (value.isNotEmpty()) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "Clear search",
                tint = colors.onSurfaceMuted,
                modifier = Modifier
                    .size(15.dp)
                    .clickable { onValueChange("") }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ClipCard(
    clip: AudioClip,
    expanded: Boolean,
    selectMode: Boolean,
    selected: Boolean,
    isPlaying: Boolean,
    currentSec: Double,
    durationSec: Double,
    playbackSpeed: Float,
    playStyle: LibraryPlayStyle,
    recActive: Boolean,
    onHeaderClick: () -> Unit,
    onPlayToggle: () -> Unit,
    onSeekRatio: (Float) -> Unit,
    onSeekToSec: (Double) -> Unit,
    onSeekBy: (Double) -> Unit,
    onCycleSpeed: () -> Unit,
    onSelectPlayStyle: (LibraryPlayStyle) -> Unit,
    onFlagHere: () -> Unit,
    onRenameFlag: (Int) -> Unit,
    onDeleteFlag: (Int) -> Unit,
    onShare: () -> Unit,
    onTrim: () -> Unit,
    onRenameClip: () -> Unit,
    onExport: () -> Unit,
    onDeleteClip: () -> Unit,
    isTranscribing: Boolean,
    asrLanguageLabel: String,
    onTranscribe: () -> Unit,
    onCopyTranscript: () -> Unit,
    onOpenAsrModels: () -> Unit
) {
    val colors = LocalPulseColors.current
    val cardBg by animateColorAsState(
        targetValue = when {
            selected -> colors.primaryContainer
            expanded -> colors.surfaceContainer
            else -> colors.surfaceLow
        },
        animationSpec = tween(220),
        label = "cardBg"
    )
    val cardRadius by animateDpAsState(
        targetValue = if (expanded) 32.dp else 26.dp,
        animationSpec = tween(280),
        label = "cardRadius"
    )
    val titleColor = if (selected) colors.onPrimaryContainer else colors.onSurface
    val subColor = if (selected) colors.onPrimaryContainer.copy(alpha = 0.82f) else colors.onSurfaceMuted

    Surface(
        shape = RoundedCornerShape(cardRadius),
        color = cardBg,
        border = if (selected) BorderStroke(2.dp, colors.primary) else null,
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow))
    ) {
        Column(
            modifier = Modifier.padding(if (expanded) 18.dp else 14.dp)
        ) {
            // Card Header — tapping header toggles expand/collapse (or selection in selectMode)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(13.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onHeaderClick
                    )
            ) {
                if (selectMode) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(if (selected) colors.primary else Color.Transparent)
                            .border(
                                width = 2.dp,
                                color = if (selected) colors.primary else colors.onSurfaceMuted,
                                shape = CircleShape
                            )
                    ) {
                        if (selected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "Selected",
                                tint = colors.onPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                } else {
                    PlayPauseMorphButton(
                        isPlaying = isPlaying,
                        emphasized = expanded,
                        enabled = !recActive,
                        size = 46.dp,
                        onClick = onPlayToggle
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = clip.title,
                        fontFamily = OutfitFontFamily,
                        color = titleColor,
                        fontSize = 16.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.25).sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = Formatters.formatSec(clip.durationSec),
                            color = subColor,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                        Text("·", color = subColor, fontSize = 12.sp)
                        Text(
                            text = Formatters.formatRelativeDate(clip.createdAt),
                            color = subColor,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (clip.flags.isNotEmpty()) {
                            Text(
                                text = "· ⚑ ${clip.flags.size}",
                                color = subColor,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        if (clip.transcript != null && clip.transcript.text.isNotBlank()) {
                            Text(
                                text = "· CC",
                                color = colors.primary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }

                if (!expanded) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.5.dp),
                        modifier = Modifier
                            .width(56.dp)
                            .height(22.dp)
                    ) {
                        clip.peaks.take(12).forEach { p ->
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight(p.coerceIn(0.18f, 1f))
                                    .clip(CircleShape)
                                    .background(subColor.copy(alpha = 0.42f))
                            )
                        }
                    }
                }
            }

            // Smoothly Expanding Player Drawer — clicks on empty drawer space never collapse the card
            AnimatedVisibility(
                visible = expanded && !selectMode,
                enter = expandVertically(tween(300)) + fadeIn(tween(240)),
                exit = shrinkVertically(tween(240)) + fadeOut(tween(180))
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp)
                ) {
                    // Bars / Blocks playback style switcher
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .clip(CircleShape)
                            .background(colors.surfaceCard)
                            .padding(4.dp)
                    ) {
                        LibraryPlayStyle.entries.forEach { st ->
                            val on = st == playStyle
                            val radius by animateDpAsState(if (on) 12.dp else 99.dp, spring(0.65f), label = "psRad")
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(radius))
                                    .background(if (on) colors.primaryContainer else Color.Transparent)
                                    .clickable { onSelectPlayStyle(st) }
                                    .padding(horizontal = 20.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = st.label,
                                    color = if (on) colors.onPrimaryContainer else colors.onSurfaceMuted,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    // Interactive waveform scrubber + timestamps
                    Column {
                        LibraryWaveScrubber(
                            wave = clip.wave,
                            flags = clip.flags,
                            progress = (currentSec / max(0.1, durationSec)).toFloat().coerceIn(0f, 1f),
                            durationSec = durationSec,
                            playStyle = playStyle,
                            enabled = !recActive,
                            onSeekRatio = onSeekRatio,
                            modifier = Modifier.alpha(if (recActive) 0.42f else 1f)
                        )
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 2.dp)
                        ) {
                            Text(
                                text = Formatters.formatSec(currentSec),
                                color = colors.onSurfaceMuted,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                style = TextStyle(fontFeatureSettings = "tnum")
                            )
                            Text(
                                text = Formatters.formatSec(durationSec),
                                color = colors.onSurfaceMuted,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                style = TextStyle(fontFeatureSettings = "tnum")
                            )
                        }
                    }

                    // Editable & deletable flag chips
                    if (clip.flags.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            clip.flags.forEachIndexed { idx, flag ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(colors.surfaceCard)
                                        .padding(end = 3.dp)
                                ) {
                                    Text(
                                        text = "⚑ ${flag.label} · ${Formatters.formatSec(flag.sec)}",
                                        color = colors.onSurface,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier
                                            .alpha(if (recActive) 0.42f else 1f)
                                            .clickable(enabled = !recActive) { onSeekToSec(flag.sec) }
                                            .padding(start = 10.dp, end = 6.dp, top = 5.dp, bottom = 5.dp)
                                    )
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(24.dp)
                                            .clip(CircleShape)
                                            .clickable { onRenameFlag(idx) }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Edit,
                                            contentDescription = "Rename flag",
                                            tint = colors.onSurfaceMuted,
                                            modifier = Modifier.size(12.dp)
                                        )
                                    }
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(24.dp)
                                            .clip(CircleShape)
                                            .clickable { onDeleteFlag(idx) }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "Delete flag",
                                            tint = colors.onSurfaceMuted,
                                            modifier = Modifier.size(12.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Transport row: -10s | Speed | +10s
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        SmallPillButton(
                            text = "−10s",
                            enabled = !recActive,
                            onClick = { onSeekBy(-10.0) }
                        )
                        SmallPillButton(
                            text = Formatters.formatSpeed(playbackSpeed),
                            enabled = true,
                            onClick = onCycleSpeed
                        )
                        SmallPillButton(
                            text = "+10s",
                            enabled = !recActive,
                            onClick = { onSeekBy(10.0) }
                        )
                    }

                    // Offline TinyASR Transcript Card (interactive word timestamps + copy + re-run)
                    if (isTranscribing || (clip.transcript != null && clip.transcript.text.isNotBlank())) {
                        TranscriptPanel(
                            clip = clip,
                            isTranscribing = isTranscribing,
                            isLoaded = isPlaying || currentSec > 0.0,
                            isPlaying = isPlaying,
                            currentSec = currentSec,
                            recActive = recActive,
                            asrLanguageLabel = asrLanguageLabel,
                            onSeekToSec = onSeekToSec,
                            onCopy = onCopyTranscript,
                            onRetranscribe = onTranscribe,
                            onOpenAsrModels = onOpenAsrModels
                        )
                    }

                    // Action bar: Flag | Transcribe | Share | Trim | Rename | Download | Delete
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 2.dp)
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            SmallPillButton(
                                text = "⚑ Flag",
                                enabled = true,
                                onClick = onFlagHere
                            )
                            Box(
                                modifier = Modifier
                                    .alpha(if (!isTranscribing) 1f else 0.55f)
                                    .clip(CircleShape)
                                    .background(
                                        if (clip.transcript != null) colors.secondaryContainer
                                        else colors.primaryContainer
                                    )
                                    .clickable(enabled = !isTranscribing, onClick = onTranscribe)
                                    .padding(horizontal = 12.dp, vertical = 7.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Subtitles,
                                        contentDescription = "Transcribe",
                                        tint = if (clip.transcript != null) colors.onSecondaryContainer else colors.onPrimaryContainer,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = if (isTranscribing) "Working…" else "Transcribe",
                                        color = if (clip.transcript != null) colors.onSecondaryContainer else colors.onPrimaryContainer,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            DrawerIconAction(Icons.Rounded.Share, "Share", enabled = true, onClick = onShare)
                            DrawerIconAction(Icons.Rounded.ContentCut, "Trim", enabled = !recActive, onClick = onTrim)
                            DrawerIconAction(Icons.Rounded.Edit, "Rename", enabled = true, onClick = onRenameClip)
                            DrawerIconAction(Icons.Rounded.Download, "Download", enabled = true, onClick = onExport)
                            DrawerIconAction(
                                icon = Icons.Rounded.DeleteOutline,
                                contentDescription = "Delete",
                                enabled = true,
                                destructive = true,
                                onClick = onDeleteClip
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SmallPillButton(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val colors = LocalPulseColors.current
    Box(
        modifier = Modifier
            .alpha(if (enabled) 1f else 0.42f)
            .clip(CircleShape)
            .background(colors.surfaceCard)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp)
    ) {
        Text(
            text = text,
            color = colors.onSurface,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.ExtraBold,
            style = TextStyle(fontFeatureSettings = "tnum")
        )
    }
}

@Composable
private fun DrawerIconAction(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean,
    destructive: Boolean = false,
    onClick: () -> Unit
) {
    val colors = LocalPulseColors.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(36.dp)
            .alpha(if (enabled) 1f else 0.42f)
            .clip(CircleShape)
            .background(colors.surfaceCard)
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (destructive) colors.rec else colors.onSurfaceMuted,
            modifier = Modifier.size(16.dp)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TranscriptPanel(
    clip: AudioClip,
    isTranscribing: Boolean,
    isLoaded: Boolean,
    isPlaying: Boolean,
    currentSec: Double,
    recActive: Boolean,
    asrLanguageLabel: String,
    onSeekToSec: (Double) -> Unit,
    onCopy: () -> Unit,
    onRetranscribe: () -> Unit,
    onOpenAsrModels: () -> Unit
) {
    val colors = LocalPulseColors.current
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(colors.surfaceCard)
            .padding(14.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .clip(CircleShape)
                    .background(colors.surfaceContainer)
                    .clickable { onOpenAsrModels() }
                    .padding(horizontal = 9.dp, vertical = 4.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Translate,
                    contentDescription = "Choose transcription language",
                    tint = colors.primary,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = if (isTranscribing) asrLanguageLabel else (clip.transcript?.languageCode?.uppercase() ?: asrLanguageLabel),
                    color = colors.onSurface,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }

            if (!isTranscribing && clip.transcript != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(colors.surfaceContainer)
                            .clickable { onCopy() }
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = "Copy transcript",
                            tint = colors.onSurfaceMuted,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(colors.surfaceContainer)
                            .clickable { onRetranscribe() }
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Re-transcribe",
                            tint = colors.onSurfaceMuted,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }

        if (isTranscribing) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(vertical = 4.dp)
            ) {
                CircularProgressIndicator(
                    color = colors.primary,
                    strokeWidth = 2.5.dp,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Transcribing offline with TinyASR…",
                    color = colors.onSurfaceMuted,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        } else {
            val tr = clip.transcript
            if (tr != null) {
                val clickableWords = tr.words.filter { it.text != "\n" && it.text != "\n\n" }
                if (clickableWords.isNotEmpty() && clickableWords.size <= 160) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        clickableWords.forEach { w ->
                            val isActiveWord = isLoaded && (isPlaying || currentSec > 0.0) &&
                                currentSec >= w.startSec - 0.06 && currentSec <= w.endSec + 0.12
                            Text(
                                text = w.text,
                                color = if (isActiveWord) colors.onPrimaryContainer else colors.onSurface,
                                fontSize = 13.5.sp,
                                fontWeight = if (isActiveWord) FontWeight.ExtraBold else FontWeight.Medium,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (isActiveWord) colors.primaryContainer else Color.Transparent)
                                    .clickable(enabled = !recActive) { onSeekToSec(w.startSec) }
                                    .padding(horizontal = if (isActiveWord) 4.dp else 1.dp, vertical = 1.dp)
                            )
                        }
                    }
                } else {
                    Text(
                        text = tr.text,
                        color = colors.onSurface,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Medium,
                        lineHeight = 20.sp
                    )
                }
            }
        }
    }
}
