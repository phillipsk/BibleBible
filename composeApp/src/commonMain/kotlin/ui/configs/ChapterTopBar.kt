package ui.configs

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Divider
import androidx.compose.material.DropdownMenu
import androidx.compose.material.DropdownMenuItem
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import data.GeminiModel
import data.analytics.AnalyticsTracker
import data.appPrefs.updateUserPrefsBibleVersion
import data.bible.BibleState
import data.config.CloudSessionManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.launch
import ui.BibleTheme
import ui.parallel.isParallelWideLayout

internal data class ScaledTopBarMetrics(
    val titleSp: Float,
    val chipSp: Float,
)

/**
 * Gently scales top-bar chrome alongside scripture font size (18sp to 30sp)
 * while keeping titles dignified and chips comfortably readable above 48dp touch height.
 */
internal fun computeScaledTopBarSizes(readerFontSizeSp: Float): ScaledTopBarMetrics {
    val clamped = readerFontSizeSp.coerceIn(18f, 30f)
    val progress = (clamped - 18f) / 12f
    return ScaledTopBarMetrics(
        titleSp = 20f + progress * 2.5f,
        chipSp = 12.5f + progress * 1.5f,
    )
}

/**
 * Option BC-2 scroll rule:
 * Row 2 disappears as the user scrolls down and reappears ONLY when scrolled all the way
 * back to the top (never on minor upward scroll).
 */
internal fun resolveReaderRow2Visibility(
    currentVisible: Boolean,
    scrollOffsetPx: Int,
    previousOffsetPx: Int,
    hideThresholdPx: Int,
    showAtTopPx: Int,
): Boolean = when {
    scrollOffsetPx <= showAtTopPx -> true
    scrollOffsetPx > previousOffsetPx && scrollOffsetPx > hideThresholdPx -> false
    else -> currentVisible
}

@Composable
internal fun ObserveReaderRow2Scroll(scrollState: ScrollState) {
    val collapsibleEnabled = CloudSessionManager.readerRow2CollapsibleEnabled
    val density = LocalDensity.current
    val hideThresholdPx = with(density) { 64.dp.roundToPx() }
    val showAtTopPx = with(density) { 4.dp.roundToPx() }
    var previousOffset by remember(scrollState) { mutableIntStateOf(scrollState.value) }

    LaunchedEffect(scrollState, collapsibleEnabled) {
        if (!collapsibleEnabled) {
            if (!BibleState.readerRow2Visible) {
                BibleState.readerRow2Visible = true
            }
            return@LaunchedEffect
        }
        snapshotFlow { scrollState.value }.collect { offset ->
            val next = resolveReaderRow2Visibility(
                currentVisible = BibleState.readerRow2Visible,
                scrollOffsetPx = offset,
                previousOffsetPx = previousOffset,
                hideThresholdPx = hideThresholdPx,
                showAtTopPx = showAtTopPx,
            )
            if (BibleState.readerRow2Visible != next) {
                BibleState.readerRow2Visible = next
            }
            previousOffset = offset
        }
    }
}

@Composable
internal fun ChapterTopBar(
    showHomePage: Boolean,
    onBackClick: () -> Unit,
    @Suppress("UNUSED_PARAMETER") onHomeEmblemClick: () -> Unit = BibleState.onHomeClick,
    showBottomSheet: () -> Unit,
    row2Visible: Boolean = BibleState.readerRow2Visible,
) {
    val colors = BibleTheme.colors
    val scope = rememberCoroutineScope { Dispatchers.IO }
    var versionPickerOpen by remember { mutableStateOf(false) }
    var creditsDialogOpen by remember { mutableStateOf(false) }
    var moreMenuExpanded by remember { mutableStateOf(false) }
    val scaled = computeScaledTopBarSizes(BibleState.selectedFontSize)
    val bookTitle = BibleState.selectedBook.name
        ?.takeIf { it.isNotBlank() }
        ?: BibleState.selectedBook.cleanedName.orEmpty()
    val versions = remember(BibleState.bibleVersions.data) {
        BibleState.bibleVersions.data.filter { !it.abbreviation.isNullOrBlank() }
    }
    val activeVersionMeta = BibleState.activeVersionMetadata()

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val parallelFeatureEnabled = CloudSessionManager.parallelComparisonEnabled &&
            BibleState.bibleVersions.data.size >= 2
        val quickPeekFeatureEnabled = parallelFeatureEnabled && CloudSessionManager.parallelQuickPeekEnabled
        val versionPickerEnabled = CloudSessionManager.versionPickerEnabled
        val translationCreditsEnabled = CloudSessionManager.translationCreditsEnabled
        val chapterAudioEnabled = CloudSessionManager.chapterAudioEnabled
        val isWideScreen = isParallelWideLayout(maxWidth)
        val isParallelActive = parallelFeatureEnabled && BibleState.isParallelModeActive
        val isQuickPeekOpen = quickPeekFeatureEnabled && BibleState.isQuickPeekOpen

        val onCompareClick: () -> Unit = {
            when {
                isParallelActive -> BibleState.setParallelEnabled(false)
                isWideScreen || !quickPeekFeatureEnabled -> BibleState.setParallelEnabled(true)
                isQuickPeekOpen -> BibleState.closeQuickPeek()
                else -> BibleState.openQuickPeekForCurrentChapter(source = "top_bar")
            }
        }

        if (isWideScreen) {
            // Tablet / Desktop (>=600dp): single calm 58dp row
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 58.dp)
                    .padding(horizontal = 8.dp)
                    .testTag("reader_topbar_single_row"),
            ) {
                BackIconButton(onClick = onBackClick)
                Text(
                    text = bookTitle,
                    fontFamily = MaterialTheme.typography.h1.fontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = scaled.titleSp.sp,
                    lineHeight = (scaled.titleSp * 1.15f).sp,
                    color = colors.onTopBar,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(28.dp)
                        .background(colors.separator),
                )
                if (versionPickerEnabled && versions.isNotEmpty()) {
                    VersionPillButton(
                        label = if (isParallelActive) {
                            "${BibleState.selectedVersion.uppercase()} | ${BibleState.resolvedSecondaryVersion()}"
                        } else {
                            BibleState.selectedVersion.uppercase()
                        },
                        hasAudio = chapterAudioEnabled && activeVersionMeta?.hasAudio == true,
                        fontSize = scaled.chipSp.sp,
                        isParallel = isParallelActive,
                        onClick = { versionPickerOpen = true },
                        modifier = Modifier.testTag(
                            if (isParallelActive) "top_bar_parallel_pair_chip" else "top_bar_version_pill",
                        ),
                    )
                }
                if (parallelFeatureEnabled) {
                    TopBarCompareChip(
                        active = isParallelActive,
                        label = if (isParallelActive) "Split On" else "Compare",
                        fontSize = scaled.chipSp.sp,
                        onClick = onCompareClick,
                    )
                }
                key(
                    BibleState.selectedBook.bookId,
                    BibleState.bibleChapter?.chapterId,
                    BibleState.selectedVersion,
                ) {
                    AISummaryChipButton(
                        label = "AI",
                        fontSize = scaled.chipSp.sp,
                    )
                }
                BottomSheetToggle(showBottomSheet)
            }
        } else {
            // Phone (<600dp): Option BC-2 two-tier header
            Column(modifier = Modifier.fillMaxWidth()) {
                // Row 1 (pinned): Back (48dp) + Book Title + Version Pill (48dp) + Settings (48dp)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                        .testTag("reader_topbar_row_1"),
                ) {
                    BackIconButton(onClick = onBackClick)
                    Text(
                        text = bookTitle,
                        fontFamily = MaterialTheme.typography.h1.fontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = scaled.titleSp.sp,
                        lineHeight = (scaled.titleSp * 1.15f).sp,
                        color = colors.onTopBar,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 4.dp),
                    )
                    if (versionPickerEnabled && versions.isNotEmpty()) {
                        VersionPillButton(
                            label = if (isParallelActive) {
                                "${BibleState.selectedVersion.uppercase()} | ${BibleState.resolvedSecondaryVersion()}"
                            } else {
                                BibleState.selectedVersion.uppercase()
                            },
                            hasAudio = chapterAudioEnabled && activeVersionMeta?.hasAudio == true,
                            fontSize = scaled.chipSp.sp,
                            isParallel = isParallelActive,
                            onClick = { versionPickerOpen = true },
                            modifier = Modifier.testTag(
                                if (isParallelActive) "top_bar_parallel_pair_chip" else "top_bar_version_pill",
                            ),
                        )
                    }
                    BottomSheetToggle(showBottomSheet)
                }

                // Row 2 (collapsible): hides on scroll down, reappears ONLY at scroll top
                AnimatedVisibility(
                    visible = row2Visible,
                    enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
                    exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut(),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(colors.topBarSubBg)
                            .padding(start = 10.dp, end = 10.dp, top = 4.dp, bottom = 8.dp)
                            .testTag("reader_topbar_row_2"),
                    ) {
                        if (parallelFeatureEnabled) {
                            TopBarCompareChip(
                                active = isParallelActive || isQuickPeekOpen,
                                label = if (isParallelActive) "Exit Split" else "Compare",
                                fontSize = scaled.chipSp.sp,
                                onClick = onCompareClick,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        key(
                            BibleState.selectedBook.bookId,
                            BibleState.bibleChapter?.chapterId,
                            BibleState.selectedVersion,
                        ) {
                            AISummaryChipButton(
                                label = "AI Summary",
                                fontSize = scaled.chipSp.sp,
                                modifier = Modifier.weight(1.18f),
                            )
                        }
                        Box {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = colors.chipBg,
                                border = BorderStroke(1.dp, colors.chipBorder),
                                elevation = 0.dp,
                                modifier = Modifier
                                    .widthIn(min = 68.dp)
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { moreMenuExpanded = true }
                                    .testTag("top_bar_more_btn"),
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 10.dp),
                                ) {
                                    Text(
                                        text = "More",
                                        color = colors.onTopBar,
                                        fontSize = scaled.chipSp.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                    )
                                }
                            }

                            DropdownMenu(
                                expanded = moreMenuExpanded,
                                onDismissRequest = { moreMenuExpanded = false },
                                modifier = Modifier.background(colors.menuBg),
                            ) {
                                if (isParallelActive) {
                                    DropdownMenuItem(
                                        onClick = {
                                            moreMenuExpanded = false
                                            BibleState.swapParallelVersions()
                                            scope.launch {
                                                updateUserPrefsBibleVersion(BibleState.selectedVersion)
                                            }
                                        },
                                    ) {
                                        Text(
                                            text = "Swap ${BibleState.selectedVersion.uppercase()} / ${BibleState.resolvedSecondaryVersion()}",
                                            color = colors.gold,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                    DropdownMenuItem(
                                        onClick = {
                                            moreMenuExpanded = false
                                            BibleState.setParallelSyncEnabled(!BibleState.parallelSyncEnabled)
                                        },
                                    ) {
                                        Text(
                                            text = if (BibleState.parallelSyncEnabled) "Scroll Sync: On" else "Scroll Sync: Off",
                                            color = colors.onBackground,
                                            fontSize = 14.sp,
                                        )
                                    }
                                    Divider(color = colors.separator)
                                }
                                if (CloudSessionManager.readingPlansEnabled) {
                                    DropdownMenuItem(
                                        onClick = {
                                            moreMenuExpanded = false
                                            BibleState.openReadingPlans()
                                        },
                                    ) {
                                        Text(
                                            text = "Reading Plans",
                                            color = colors.onBackground,
                                            fontSize = 14.sp,
                                        )
                                    }
                                }
                                if (versionPickerEnabled) {
                                    DropdownMenuItem(
                                        onClick = {
                                            moreMenuExpanded = false
                                            versionPickerOpen = true
                                        },
                                    ) {
                                        Text(
                                            text = "Switch Bible Version",
                                            color = colors.onBackground,
                                            fontSize = 14.sp,
                                        )
                                    }
                                }
                                DropdownMenuItem(
                                    onClick = {
                                        moreMenuExpanded = false
                                        showBottomSheet()
                                    },
                                ) {
                                    Text(
                                        text = "Font Size & Theme",
                                        color = colors.onBackground,
                                        fontSize = 14.sp,
                                    )
                                }
                                if (translationCreditsEnabled) {
                                    Divider(color = colors.separator)
                                    DropdownMenuItem(
                                        onClick = {
                                            moreMenuExpanded = false
                                            creditsDialogOpen = true
                                        },
                                        modifier = Modifier.testTag("more_menu_credits_item"),
                                    ) {
                                        Text(
                                            text = "Translation Credits & Licenses",
                                            color = colors.gold,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (versionPickerOpen && CloudSessionManager.versionPickerEnabled) {
        VersionPickerDialog(
            versions = versions,
            selectedVersion = BibleState.selectedVersion,
            isParallelActive = CloudSessionManager.parallelComparisonEnabled &&
                versions.size >= 2 &&
                BibleState.isParallelModeActive,
            secondaryVersion = BibleState.resolvedSecondaryVersion(),
            parallelSyncEnabled = BibleState.parallelSyncEnabled,
            onSelectPrimaryVersion = { abbr ->
                if (!BibleState.selectedVersion.equals(abbr, ignoreCase = true)) {
                    val previousVersion = BibleState.selectedVersion
                    BibleState.updateSelectedVersion(abbr)
                    AnalyticsTracker.trackTranslationChanged(previousVersion, abbr)
                    scope.launch {
                        updateUserPrefsBibleVersion(BibleState.selectedVersion)
                    }
                }
            },
            onSelectSecondaryVersion = { abbr ->
                if (!BibleState.resolvedSecondaryVersion().equals(abbr, ignoreCase = true)) {
                    val primaryChanged = BibleState.updateSecondaryVersion(abbr)
                    if (primaryChanged) {
                        scope.launch {
                            updateUserPrefsBibleVersion(BibleState.selectedVersion)
                        }
                    }
                }
            },
            onSwapParallelVersions = {
                BibleState.swapParallelVersions()
                scope.launch {
                    updateUserPrefsBibleVersion(BibleState.selectedVersion)
                }
            },
            onToggleParallelSync = {
                BibleState.setParallelSyncEnabled(!BibleState.parallelSyncEnabled)
            },
            onDismiss = { versionPickerOpen = false },
        )
    }

    if (creditsDialogOpen && CloudSessionManager.translationCreditsEnabled) {
        TranslationCreditsDialog(onDismiss = { creditsDialogOpen = false })
    }
}

@Composable
private fun BackIconButton(onClick: () -> Unit) {
    val colors = BibleTheme.colors
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag("top_bar_back_btn"),
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = "Back",
            tint = colors.onTopBar,
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
private fun VersionPillButton(
    label: String,
    hasAudio: Boolean,
    fontSize: TextUnit,
    isParallel: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = BibleTheme.colors
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = colors.goldSoft,
        border = BorderStroke(1.5.dp, colors.gold),
        elevation = 0.dp,
        modifier = modifier
            .widthIn(min = 58.dp)
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .semantics {
                contentDescription = if (isParallel) "Change parallel Bible translations" else "Change Bible version"
            },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier.padding(horizontal = 10.dp),
        ) {
            Text(
                text = label,
                color = colors.gold,
                fontSize = fontSize,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
            if (hasAudio && !isParallel) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(colors.gold),
                )
            }
        }
    }
}

@Composable
private fun TopBarCompareChip(
    active: Boolean,
    label: String,
    fontSize: TextUnit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = BibleTheme.colors
    val contentTint = if (active) colors.gold else colors.onTopBar
    val desc = if (active) "Exit Parallel Comparison" else "Compare Bible Versions"
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (active) colors.goldSoft else colors.chipBg,
        border = BorderStroke(
            width = if (active) 1.5.dp else 1.dp,
            color = if (active) colors.gold else colors.chipBorder,
        ),
        elevation = 0.dp,
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .semantics { contentDescription = desc }
            .testTag("top_bar_parallel_toggle"),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            modifier = Modifier.padding(horizontal = 10.dp),
        ) {
            Canvas(modifier = Modifier.size(14.dp)) {
                val stroke = 1.4.dp.toPx()
                val inset = stroke / 2f
                drawRoundRect(
                    color = contentTint,
                    topLeft = Offset(inset, inset),
                    size = Size(size.width - stroke, size.height - stroke),
                    cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
                    style = Stroke(width = stroke),
                )
                drawLine(
                    color = contentTint,
                    start = Offset(inset, size.height / 2f),
                    end = Offset(size.width - inset, size.height / 2f),
                    strokeWidth = stroke,
                )
            }
            Text(
                text = label,
                color = contentTint,
                fontSize = fontSize,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun AISummaryChipButton(
    label: String,
    fontSize: TextUnit,
    modifier: Modifier = Modifier,
) {
    val colors = BibleTheme.colors
    val enabled = GeminiModel.isAvailable && (!GeminiModel.isLoading || GeminiModel.showSummary)
    val isLoadedActive = GeminiModel.isAiButtonHighlighted
    val contentTint = when {
        !enabled -> colors.onTopBar.copy(alpha = 0.45f)
        isLoadedActive || GeminiModel.showSummary -> colors.gold
        else -> colors.onTopBar
    }
    val borderColor = when {
        !enabled -> colors.chipBorder.copy(alpha = 0.45f)
        isLoadedActive || GeminiModel.showSummary -> colors.gold
        else -> colors.chipBorder
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = when {
            !enabled -> colors.chipBg.copy(alpha = 0.5f)
            isLoadedActive || GeminiModel.showSummary -> colors.goldSoft
            else -> colors.chipBg
        },
        border = BorderStroke(
            width = if (isLoadedActive || GeminiModel.showSummary) 1.5.dp else 1.dp,
            color = borderColor,
        ),
        elevation = 0.dp,
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled) {
                if (!GeminiModel.showSummary) {
                    AnalyticsTracker.trackAiSummary(
                        "ai_summary_toggled",
                        mapOf(
                            "visible" to "true",
                            "bookName" to (BibleState.selectedBook.cleanedName ?: ""),
                            "chapter" to (BibleState.bibleChapter?.chapterId?.toString() ?: ""),
                        ),
                    )
                    GeminiModel.cancelPendingSummary(preserveShowSummary = false)
                    GeminiModel.showSummary = true
                } else {
                    AnalyticsTracker.trackAiSummary(
                        "ai_summary_toggled",
                        mapOf("visible" to "false"),
                    )
                    GeminiModel.cancelPendingSummary(preserveShowSummary = false)
                }
            }
            .testTag("top_bar_ai_summary_btn"),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
            modifier = Modifier.padding(horizontal = 10.dp),
        ) {
            if (isLoadedActive) {
                Icon(
                    imageVector = Icons.Filled.Done,
                    contentDescription = "AI Summary Active",
                    tint = contentTint,
                    modifier = Modifier.size(14.dp),
                )
            }
            Text(
                text = label,
                color = contentTint,
                fontSize = fontSize,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun BottomSheetToggle(showBottomSheet: () -> Unit) {
    val colors = BibleTheme.colors
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = showBottomSheet)
            .testTag("top_bar_settings_btn"),
    ) {
        Icon(
            imageVector = Icons.Default.Settings,
            contentDescription = "Open Bottom Drawer",
            tint = colors.onTopBar,
            modifier = Modifier.size(22.dp),
        )
    }
}
