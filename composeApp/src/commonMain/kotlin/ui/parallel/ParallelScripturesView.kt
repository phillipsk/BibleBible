package ui.parallel

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Divider
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import biblebible.composeapp.generated.resources.Res
import biblebible.composeapp.generated.resources.newsreader_regular
import biblebible.composeapp.generated.resources.newsreader_semibold
import data.analytics.AnalyticsTracker
import data.appPrefs.PARALLEL_SPLIT_RATIO_MAX
import data.appPrefs.PARALLEL_SPLIT_RATIO_MIN
import data.appPrefs.updateUserPreferences
import data.bible.AlignedParallelVerseRow
import data.bible.BibleChapter
import data.bible.BibleChapterUIState
import data.bible.BibleState
import data.bible.LabeledFootnote
import data.bible.alignParallelVerses
import data.bible.combineParallelFootnotes
import data.bible.isRtlVersion
import data.config.CloudSessionManager
import data.plans.ActivePlanReadingContext
import data.plans.ReadingPlanRepository
import email.kevinphillips.biblebible.isDesktopPlatform
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import org.jetbrains.compose.resources.Font
import ui.BibleTheme
import ui.GoldSpinningProgressIndicator
import ui.RenderedScriptureContent
import ui.buildScriptureContent
import ui.configs.DualVersionAttributionFooter
import ui.configs.ObserveReaderRow2Scroll
import ui.plans.PlanReaderReflectionCard
import kotlin.math.abs
import kotlin.math.roundToInt

private val ParallelGold = Color(0xFFFBD38D)
private val ParallelCoral = Color(0xFFF48B8B)
private val ParallelBodyText = Color(0xFFF1F5F9)

@OptIn(kotlinx.coroutines.FlowPreview::class)
@Composable
internal fun ParallelScripturesView(
    primaryChapter: BibleChapterUIState,
    secondaryChapter: BibleChapterUIState?,
    primaryVersion: String,
    secondaryVersion: String,
    secondaryLoading: Boolean,
    secondaryError: String?,
    splitRatio: Float,
    syncEnabled: Boolean,
    selectedFontSize: Float,
    onFontSizeChanged: (Float) -> Unit,
    onSplitRatioChange: (Float) -> Unit,
    onSplitRatioCommit: (Float) -> Unit,
    onToggleSync: () -> Unit,
    onSwapVersions: () -> Unit,
    onRetrySecondary: () -> Unit,
    onVerseTap: ((Int) -> Unit)? = null,
    onFontGestureUsed: () -> Unit = {},
    onScrollInteraction: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val currentFontSize by rememberUpdatedState(selectedFontSize)
    LaunchedEffect(Unit) {
        snapshotFlow { currentFontSize }
            .distinctUntilChanged()
            .drop(1)
            .debounce(300)
            .collect { updateUserPreferences(it, BibleState.selectedVersion) }
    }

    val effectiveHighlight = BibleState.effectiveHighlightRangeForChapter(
        bookId = BibleState.selectedBook.bookId,
        chapter = primaryChapter.chapterId ?: -1,
    )
    val activePlanContext = BibleState.activePlanReading?.takeIf {
        CloudSessionManager.readingPlansEnabled &&
            (it.reading.bookNumber == primaryChapter.bookId ||
                it.reading.bookId.equals(BibleState.selectedBook.bookId, ignoreCase = true)) &&
            it.reading.chapter == primaryChapter.chapterId
    }

    val combinedFootnotes = remember(
        primaryVersion,
        primaryChapter.verses,
        secondaryVersion,
        secondaryChapter?.verses,
    ) {
        combineParallelFootnotes(
            primaryVersion = primaryVersion,
            primaryVerses = primaryChapter.verses,
            secondaryVersion = secondaryVersion,
            secondaryVerses = secondaryChapter?.verses.orEmpty(),
        )
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .testTag("parallel_scriptures_root"),
    ) {
        if (isParallelWideLayout(maxWidth)) {
            ParallelColumnsView(
                primaryChapter = primaryChapter,
                secondaryChapter = secondaryChapter,
                primaryVersion = primaryVersion,
                secondaryVersion = secondaryVersion,
                secondaryLoading = secondaryLoading,
                secondaryError = secondaryError,
                highlightRange = effectiveHighlight,
                activePlanContext = activePlanContext,
                footnotes = combinedFootnotes,
                selectedFontSize = selectedFontSize,
                onFontSizeChanged = onFontSizeChanged,
                onSwapVersions = onSwapVersions,
                onRetrySecondary = onRetrySecondary,
                onVerseTap = onVerseTap,
                onFontGestureUsed = onFontGestureUsed,
                onScrollInteraction = onScrollInteraction,
            )
        } else {
            ParallelSplitView(
                primaryChapter = primaryChapter,
                secondaryChapter = secondaryChapter,
                primaryVersion = primaryVersion,
                secondaryVersion = secondaryVersion,
                secondaryLoading = secondaryLoading,
                secondaryError = secondaryError,
                splitRatio = splitRatio,
                syncEnabled = syncEnabled,
                highlightRange = effectiveHighlight,
                activePlanContext = activePlanContext,
                footnotes = combinedFootnotes,
                selectedFontSize = selectedFontSize,
                onFontSizeChanged = onFontSizeChanged,
                onSplitRatioChange = onSplitRatioChange,
                onSplitRatioCommit = onSplitRatioCommit,
                onToggleSync = onToggleSync,
                onSwapVersions = onSwapVersions,
                onRetrySecondary = onRetrySecondary,
                onVerseTap = onVerseTap,
                onFontGestureUsed = onFontGestureUsed,
                onScrollInteraction = onScrollInteraction,
            )
        }
    }
}

@Composable
private fun ParallelSplitView(
    primaryChapter: BibleChapterUIState,
    secondaryChapter: BibleChapterUIState?,
    primaryVersion: String,
    secondaryVersion: String,
    secondaryLoading: Boolean,
    secondaryError: String?,
    splitRatio: Float,
    syncEnabled: Boolean,
    highlightRange: IntRange?,
    activePlanContext: ActivePlanReadingContext?,
    footnotes: List<LabeledFootnote>,
    selectedFontSize: Float,
    onFontSizeChanged: (Float) -> Unit,
    onSplitRatioChange: (Float) -> Unit,
    onSplitRatioCommit: (Float) -> Unit,
    onToggleSync: () -> Unit,
    onSwapVersions: () -> Unit,
    onRetrySecondary: () -> Unit,
    onVerseTap: ((Int) -> Unit)?,
    onFontGestureUsed: () -> Unit,
    onScrollInteraction: () -> Unit,
) {
    val colors = BibleTheme.colors
    val layoutStyle = CloudSessionManager.readerLayoutStyle
    val lineHeightMultiplier = CloudSessionManager.readerLineHeightMultiplier
    val verseGapDp = CloudSessionManager.readerVerseGapDp
    val redLetterEnabled = CloudSessionManager.readerRedLetterEnabled

    val primaryContent = remember(
        primaryChapter.text,
        primaryChapter.verses,
        primaryChapter.chapterId,
        highlightRange,
        primaryVersion,
        selectedFontSize,
        layoutStyle,
        verseGapDp,
        redLetterEnabled,
        colors.gold,
        colors.coral,
        colors.onBackground,
    ) {
        buildScriptureContent(
            chapters = primaryChapter,
            activeVersion = primaryVersion,
            selectedFontSize = selectedFontSize,
            layoutStyle = layoutStyle,
            verseGapDp = verseGapDp,
            redLetterEnabled = redLetterEnabled,
            highlightStart = highlightRange?.first,
            highlightEnd = highlightRange?.last,
            goldColor = colors.gold,
            redLetterColor = colors.coral,
            bodyColor = colors.onBackground,
        )
    }
    val secondaryContent = remember(
        secondaryChapter?.text,
        secondaryChapter?.verses,
        secondaryChapter?.chapterId,
        highlightRange,
        secondaryVersion,
        selectedFontSize,
        layoutStyle,
        verseGapDp,
        redLetterEnabled,
        colors.gold,
        colors.coral,
        colors.onBackground,
    ) {
        secondaryChapter?.let {
            buildScriptureContent(
                chapters = it,
                activeVersion = secondaryVersion,
                selectedFontSize = selectedFontSize,
                layoutStyle = layoutStyle,
                verseGapDp = verseGapDp,
                redLetterEnabled = redLetterEnabled,
                highlightStart = highlightRange?.first,
                highlightEnd = highlightRange?.last,
                goldColor = colors.gold,
                redLetterColor = colors.coral,
                bodyColor = colors.onBackground,
            )
        }
    }

    val primaryScrollState = key(primaryChapter.bookId, primaryChapter.chapterId, primaryVersion) {
        rememberScrollState()
    }
    ObserveReaderRow2Scroll(primaryScrollState)
    val secondaryScrollState = key(primaryChapter.bookId, primaryChapter.chapterId, secondaryVersion) {
        rememberScrollState()
    }
    var primaryTextLayout by remember(primaryChapter.bookId, primaryChapter.chapterId, primaryVersion) {
        mutableStateOf<TextLayoutResult?>(null)
    }
    var secondaryTextLayout by remember(primaryChapter.bookId, primaryChapter.chapterId, secondaryVersion) {
        mutableStateOf<TextLayoutResult?>(null)
    }
    var primaryViewportHeight by remember { mutableIntStateOf(0) }
    var secondaryViewportHeight by remember { mutableIntStateOf(0) }
    var primaryTargetScrolledKey by remember { mutableStateOf<String?>(null) }
    var secondaryTargetScrolledKey by remember { mutableStateOf<String?>(null) }
    val primaryVerseTops = remember(primaryTextLayout, primaryContent?.verseRanges, primaryChapter.text, primaryVersion) {
        extractVerseLineTops(
            textLayout = primaryTextLayout,
            verseRanges = primaryContent?.verseRanges.orEmpty(),
            rawText = primaryChapter.text,
            version = primaryVersion,
        )
    }
    val secondaryVerseTops = remember(
        secondaryTextLayout,
        secondaryContent?.verseRanges,
        secondaryChapter?.text,
        secondaryVersion,
    ) {
        extractVerseLineTops(
            textLayout = secondaryTextLayout,
            verseRanges = secondaryContent?.verseRanges.orEmpty(),
            rawText = secondaryChapter?.text,
            version = secondaryVersion,
        )
    }

    val syncCoordinator = remember(primaryChapter.bookId, primaryChapter.chapterId) {
        ParallelScrollSyncCoordinator()
    }
    val latestSyncEnabled by rememberUpdatedState(syncEnabled)
    val latestPrimaryTops by rememberUpdatedState(primaryVerseTops)
    val latestSecondaryTops by rememberUpdatedState(secondaryVerseTops)
    val density = LocalDensity.current
    val contentInsetPx = with(density) { 10.dp.toPx() }
    val bottomThresholdPx = with(density) { 140.dp.roundToPx() }

    LaunchedEffect(primaryScrollState) {
        primaryScrollState.interactionSource.interactions.collect { onScrollInteraction() }
    }
    LaunchedEffect(secondaryScrollState) {
        secondaryScrollState.interactionSource.interactions.collect { onScrollInteraction() }
    }

    LaunchedEffect(primaryScrollState, secondaryScrollState, syncCoordinator) {
        snapshotFlow {
            Triple(
                primaryScrollState.value,
                primaryScrollState.isScrollInProgress,
                primaryScrollState.maxValue,
            )
        }.collect { (value, inProgress, maxVal) ->
            syncCoordinator.onUserScrollStateChanged(ParallelPaneId.PRIMARY, inProgress)
            if (syncCoordinator.consumeExpectedProgrammaticValue(ParallelPaneId.PRIMARY, value)) {
                return@collect
            }
            if (!latestSyncEnabled) return@collect
            if (!syncCoordinator.shouldSyncFrom(ParallelPaneId.PRIMARY, secondaryScrollState.isScrollInProgress)) {
                return@collect
            }
            val targetMax = secondaryScrollState.maxValue
            if (targetMax == Int.MAX_VALUE || maxVal == Int.MAX_VALUE) return@collect
            val targetOffset = computeSyncedScrollOffset(
                sourceScroll = value,
                sourceMaxScroll = maxVal,
                targetMaxScroll = targetMax,
                sourceVerseTops = latestPrimaryTops,
                targetVerseTops = latestSecondaryTops,
                contentInsetPx = contentInsetPx,
            )
            if (abs(secondaryScrollState.value - targetOffset) > 1) {
                syncCoordinator.runProgrammaticScroll(ParallelPaneId.SECONDARY, targetOffset) { offset ->
                    secondaryScrollState.scrollTo(offset)
                    secondaryScrollState.value
                }
            }
        }
    }

    LaunchedEffect(secondaryScrollState, primaryScrollState, syncCoordinator) {
        snapshotFlow {
            Triple(
                secondaryScrollState.value,
                secondaryScrollState.isScrollInProgress,
                secondaryScrollState.maxValue,
            )
        }.collect { (value, inProgress, maxVal) ->
            syncCoordinator.onUserScrollStateChanged(ParallelPaneId.SECONDARY, inProgress)
            if (syncCoordinator.consumeExpectedProgrammaticValue(ParallelPaneId.SECONDARY, value)) {
                return@collect
            }
            if (!latestSyncEnabled) return@collect
            if (!syncCoordinator.shouldSyncFrom(ParallelPaneId.SECONDARY, primaryScrollState.isScrollInProgress)) {
                return@collect
            }
            val targetMax = primaryScrollState.maxValue
            if (targetMax == Int.MAX_VALUE || maxVal == Int.MAX_VALUE) return@collect
            val targetOffset = computeSyncedScrollOffset(
                sourceScroll = value,
                sourceMaxScroll = maxVal,
                targetMaxScroll = targetMax,
                sourceVerseTops = latestSecondaryTops,
                targetVerseTops = latestPrimaryTops,
                contentInsetPx = contentInsetPx,
            )
            if (abs(primaryScrollState.value - targetOffset) > 1) {
                syncCoordinator.runProgrammaticScroll(ParallelPaneId.PRIMARY, targetOffset) { offset ->
                    primaryScrollState.scrollTo(offset)
                    primaryScrollState.value
                }
            }
        }
    }

    LaunchedEffect(syncEnabled, secondaryChapter?.text, secondaryTextLayout) {
        val hasActiveDeepLinkForChapter = BibleState.pendingTargetVerse != null &&
            BibleState.selectedBook.bookId.equals(BibleState.pendingTargetBookId, ignoreCase = true) &&
            primaryChapter.chapterId == BibleState.pendingTargetChapter
        if (!syncEnabled || hasActiveDeepLinkForChapter) return@LaunchedEffect
        val pMax = primaryScrollState.maxValue
        val sMax = secondaryScrollState.maxValue
        if (pMax == Int.MAX_VALUE || sMax == Int.MAX_VALUE) return@LaunchedEffect
        val targetOffset = computeSyncedScrollOffset(
            sourceScroll = primaryScrollState.value,
            sourceMaxScroll = pMax,
            targetMaxScroll = sMax,
            sourceVerseTops = latestPrimaryTops,
            targetVerseTops = latestSecondaryTops,
            contentInsetPx = contentInsetPx,
        )
        if (abs(secondaryScrollState.value - targetOffset) > 1) {
            syncCoordinator.runProgrammaticScroll(ParallelPaneId.SECONDARY, targetOffset) { offset ->
                secondaryScrollState.scrollTo(offset)
                secondaryScrollState.value
            }
        }
    }

    LaunchedEffect(
        primaryTextLayout,
        primaryViewportHeight,
        primaryScrollState.maxValue,
        primaryContent,
        BibleState.pendingTargetVerse,
        BibleState.pendingTargetBookId,
        BibleState.pendingTargetChapter,
        BibleState.highlightedVerseEnd,
        BibleState.navigationGeneration,
    ) {
        val targetVerse = BibleState.pendingTargetVerse ?: return@LaunchedEffect
        val targetBookId = BibleState.pendingTargetBookId ?: return@LaunchedEffect
        val targetChapter = BibleState.pendingTargetChapter ?: return@LaunchedEffect
        if (!BibleState.selectedBook.bookId.equals(targetBookId, ignoreCase = true) ||
            primaryChapter.chapterId != targetChapter
        ) {
            return@LaunchedEffect
        }
        val targetKey = "${targetBookId.uppercase()}:$targetChapter:$targetVerse:${BibleState.navigationGeneration}"
        if (primaryTargetScrolledKey == targetKey) return@LaunchedEffect
        val pLayout = primaryTextLayout ?: return@LaunchedEffect
        if (pLayout.lineCount == 0 || primaryViewportHeight <= 0 || primaryScrollState.maxValue == Int.MAX_VALUE) {
            return@LaunchedEffect
        }
        withFrameNanos { }
        if (primaryScrollState.maxValue == Int.MAX_VALUE) return@LaunchedEffect
        val verseEnd = BibleState.highlightedVerseEnd?.coerceAtLeast(targetVerse) ?: targetVerse
        val centeredOffset = computeCenteredVerseScrollOffset(
            textLayout = pLayout,
            verseRanges = primaryContent?.verseRanges.orEmpty(),
            rawText = primaryChapter.text,
            version = primaryVersion,
            targetVerseStart = targetVerse,
            targetVerseEnd = verseEnd,
            viewportHeightPx = primaryViewportHeight,
            maxScroll = primaryScrollState.maxValue,
            contentInsetPx = contentInsetPx,
        ) ?: return@LaunchedEffect
        syncCoordinator.runProgrammaticScroll(ParallelPaneId.PRIMARY, centeredOffset) { offset ->
            primaryScrollState.scrollTo(offset)
            primaryScrollState.value
        }
        primaryTargetScrolledKey = targetKey
    }

    LaunchedEffect(
        secondaryTextLayout,
        secondaryViewportHeight,
        secondaryScrollState.maxValue,
        secondaryContent,
        BibleState.pendingTargetVerse,
        BibleState.pendingTargetBookId,
        BibleState.pendingTargetChapter,
        BibleState.highlightedVerseEnd,
        BibleState.navigationGeneration,
    ) {
        val targetVerse = BibleState.pendingTargetVerse ?: return@LaunchedEffect
        val targetBookId = BibleState.pendingTargetBookId ?: return@LaunchedEffect
        val targetChapter = BibleState.pendingTargetChapter ?: return@LaunchedEffect
        if (!BibleState.selectedBook.bookId.equals(targetBookId, ignoreCase = true) ||
            primaryChapter.chapterId != targetChapter
        ) {
            return@LaunchedEffect
        }
        val targetKey = "${targetBookId.uppercase()}:$targetChapter:$targetVerse:${BibleState.navigationGeneration}"
        if (secondaryTargetScrolledKey == targetKey) return@LaunchedEffect
        val sLayout = secondaryTextLayout ?: return@LaunchedEffect
        if (sLayout.lineCount == 0 || secondaryViewportHeight <= 0 || secondaryScrollState.maxValue == Int.MAX_VALUE) {
            return@LaunchedEffect
        }
        withFrameNanos { }
        if (secondaryScrollState.maxValue == Int.MAX_VALUE) return@LaunchedEffect
        val verseEnd = BibleState.highlightedVerseEnd?.coerceAtLeast(targetVerse) ?: targetVerse
        val centeredOffset = computeCenteredVerseScrollOffset(
            textLayout = sLayout,
            verseRanges = secondaryContent?.verseRanges.orEmpty(),
            rawText = secondaryChapter?.text,
            version = secondaryVersion,
            targetVerseStart = targetVerse,
            targetVerseEnd = verseEnd,
            viewportHeightPx = secondaryViewportHeight,
            maxScroll = secondaryScrollState.maxValue,
            contentInsetPx = contentInsetPx,
        ) ?: return@LaunchedEffect
        syncCoordinator.runProgrammaticScroll(ParallelPaneId.SECONDARY, centeredOffset) { offset ->
            secondaryScrollState.scrollTo(offset)
            secondaryScrollState.value
        }
        secondaryTargetScrolledKey = targetKey
    }

    LaunchedEffect(
        primaryTargetScrolledKey,
        secondaryTargetScrolledKey,
        secondaryError,
        BibleState.pendingTargetVerse,
        BibleState.pendingTargetBookId,
        BibleState.pendingTargetChapter,
        BibleState.navigationGeneration,
    ) {
        val targetVerse = BibleState.pendingTargetVerse ?: return@LaunchedEffect
        val targetBookId = BibleState.pendingTargetBookId ?: return@LaunchedEffect
        val targetChapter = BibleState.pendingTargetChapter ?: return@LaunchedEffect
        if (!BibleState.selectedBook.bookId.equals(targetBookId, ignoreCase = true) ||
            primaryChapter.chapterId != targetChapter
        ) {
            return@LaunchedEffect
        }
        val targetKey = "${targetBookId.uppercase()}:$targetChapter:$targetVerse:${BibleState.navigationGeneration}"
        if (primaryTargetScrolledKey == targetKey &&
            (secondaryTargetScrolledKey == targetKey || secondaryError != null)
        ) {
            BibleState.clearPendingTargetVerse()
        }
    }

    PlanReadingScrollProgressObserver(
        activePlanContext = activePlanContext,
        scrollState = primaryScrollState,
        hasChapterText = primaryChapter.text != null,
        bottomThresholdPx = bottomThresholdPx,
    )

    val dividerHeight = 48.dp
    val clampedRatio = splitRatio.coerceIn(PARALLEL_SPLIT_RATIO_MIN, PARALLEL_SPLIT_RATIO_MAX)

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .testTag("parallel_mode_a_split"),
    ) {
        val availableHeight = (maxHeight - dividerHeight).coerceAtLeast(160.dp)
        val availableHeightPx = with(density) { availableHeight.toPx() }
        val primaryHeight = availableHeight * clampedRatio
        val secondaryHeight = availableHeight * (1f - clampedRatio)
        val latestRatio by rememberUpdatedState(clampedRatio)
        var dragRatio by remember { mutableFloatStateOf(clampedRatio) }

        Column(modifier = Modifier.fillMaxSize()) {
            // Top Primary Pane
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(primaryHeight)
                    .testTag("parallel_primary_pane"),
            ) {
                ParallelPaneHeader(
                    versionAbbr = primaryVersion,
                    roleLabel = "Primary",
                    testTag = "parallel_primary_header",
                )
                ParallelPaneScrollBody(
                    scrollState = primaryScrollState,
                    versionAbbr = primaryVersion,
                    renderedContent = primaryContent,
                    selectedFontSize = selectedFontSize,
                    layoutStyle = layoutStyle,
                    lineHeightMultiplier = lineHeightMultiplier,
                    onFontSizeChanged = onFontSizeChanged,
                    onFontGestureUsed = onFontGestureUsed,
                    onTextLayout = { result -> primaryTextLayout = result },
                    onVerseTap = onVerseTap,
                    onViewportHeightChanged = { primaryViewportHeight = it },
                    contentTestTag = "parallel_pane_primary_content",
                    textTestTag = "parallel_primary_text",
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
            }

            // Draggable Gold Divider
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(dividerHeight)
                    .background(colors.dividerBg)
                    .drawBehind {
                        val lineColor = colors.goldBorder
                        drawLine(lineColor, Offset(0f, 0f), Offset(size.width, 0f), strokeWidth = 1.dp.toPx())
                        drawLine(lineColor, Offset(0f, size.height), Offset(size.width, size.height), strokeWidth = 1.dp.toPx())
                    }
                    .pointerInput(availableHeightPx) {
                        detectVerticalDragGestures(
                            onDragStart = { dragRatio = latestRatio },
                            onDragEnd = { onSplitRatioCommit(dragRatio) },
                            onDragCancel = { onSplitRatioCommit(dragRatio) },
                            onVerticalDrag = { change, dragAmount ->
                                change.consume()
                                if (availableHeightPx > 0f) {
                                    dragRatio = (dragRatio + dragAmount / availableHeightPx)
                                        .coerceIn(PARALLEL_SPLIT_RATIO_MIN, PARALLEL_SPLIT_RATIO_MAX)
                                    onSplitRatioChange(dragRatio)
                                }
                            },
                        )
                    }
                    .padding(horizontal = 6.dp)
                    .testTag("parallel_split_divider"),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .widthIn(min = 78.dp)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .clickable(onClick = onToggleSync)
                        .testTag("parallel_sync_toggle"),
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (syncEnabled) colors.goldSoft else colors.chipBg,
                        border = BorderStroke(1.dp, if (syncEnabled) colors.gold else colors.chipBorder),
                        elevation = 0.dp,
                    ) {
                        Text(
                            text = if (syncEnabled) "Sync: On" else "Sync: Off",
                            color = if (syncEnabled) colors.gold else colors.onSurfaceSoft,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 46.dp, height = 5.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(colors.gold),
                    )
                    Box(
                        modifier = Modifier
                            .size(width = 34.dp, height = 2.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(colors.goldBorder),
                    )
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .widthIn(min = 78.dp)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .clickable(onClick = onSwapVersions)
                        .testTag("parallel_divider_swap_btn"),
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = colors.goldSoft,
                        border = BorderStroke(1.dp, colors.goldBorder),
                        elevation = 0.dp,
                    ) {
                        Text(
                            text = "Swap ⇄",
                            color = colors.gold,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
            }

            // Bottom Secondary Pane
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(secondaryHeight)
                    .testTag("parallel_secondary_pane"),
            ) {
                ParallelPaneHeader(
                    versionAbbr = secondaryVersion,
                    roleLabel = "Comparison",
                    testTag = "parallel_secondary_header",
                )
                ParallelPaneScrollBody(
                    scrollState = secondaryScrollState,
                    versionAbbr = secondaryVersion,
                    renderedContent = secondaryContent,
                    selectedFontSize = selectedFontSize,
                    layoutStyle = layoutStyle,
                    lineHeightMultiplier = lineHeightMultiplier,
                    onFontSizeChanged = onFontSizeChanged,
                    onFontGestureUsed = onFontGestureUsed,
                    onTextLayout = { result -> secondaryTextLayout = result },
                    onVerseTap = onVerseTap,
                    onViewportHeightChanged = { secondaryViewportHeight = it },
                    loading = secondaryLoading && secondaryContent == null,
                    error = if (secondaryContent == null) secondaryError else null,
                    onRetry = onRetrySecondary,
                    contentTestTag = "parallel_pane_secondary_content",
                    textTestTag = "parallel_secondary_text",
                    footerContent = {
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                if (CloudSessionManager.planReflectionCardEnabled &&
                                    activePlanContext != null &&
                                    primaryChapter.text != null
                                ) {
                                    PlanReaderReflectionCard(
                                        context = activePlanContext,
                                        chapterExcerpt = primaryChapter.text.orEmpty().take(1200),
                                    )
                                }
                                if (CloudSessionManager.chapterFootnotesEnabled && footnotes.isNotEmpty()) {
                                    ParallelChapterNotesCard(
                                        footnotes = footnotes,
                                        chapterKey = "${primaryChapter.bookId}:${primaryChapter.chapterId}:$primaryVersion:$secondaryVersion",
                                    )
                                }
                                DualVersionAttributionFooter(
                                    primaryVersion = BibleState.versionMetadata(primaryVersion),
                                    secondaryVersion = BibleState.versionMetadata(secondaryVersion),
                                    testTagPrefix = "parallel_chapter",
                                    compact = false,
                                )
                            }
                        }
                    },
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun ParallelColumnsView(
    primaryChapter: BibleChapterUIState,
    secondaryChapter: BibleChapterUIState?,
    primaryVersion: String,
    secondaryVersion: String,
    secondaryLoading: Boolean,
    secondaryError: String?,
    highlightRange: IntRange?,
    activePlanContext: ActivePlanReadingContext?,
    footnotes: List<LabeledFootnote>,
    selectedFontSize: Float,
    onFontSizeChanged: (Float) -> Unit,
    onSwapVersions: () -> Unit,
    onRetrySecondary: () -> Unit,
    onVerseTap: ((Int) -> Unit)?,
    onFontGestureUsed: () -> Unit,
    onScrollInteraction: () -> Unit,
) {
    val layoutStyle = CloudSessionManager.readerLayoutStyle
    val lineHeightMultiplier = CloudSessionManager.readerLineHeightMultiplier
    val redLetterEnabled = CloudSessionManager.readerRedLetterEnabled

    val alignedRows = remember(
        primaryChapter,
        secondaryChapter,
    ) {
        alignParallelVerses(primaryChapter, secondaryChapter)
    }

    val listState = key(primaryChapter.bookId, primaryChapter.chapterId, primaryVersion, secondaryVersion) {
        rememberLazyListState()
    }
    var listViewportHeight by remember { mutableIntStateOf(0) }

    LaunchedEffect(listState) {
        listState.interactionSource.interactions.collect { onScrollInteraction() }
    }

    LaunchedEffect(
        alignedRows,
        listViewportHeight,
        secondaryChapter?.text,
        secondaryLoading,
        secondaryError,
        BibleState.pendingTargetVerse,
        BibleState.pendingTargetBookId,
        BibleState.pendingTargetChapter,
        BibleState.navigationGeneration,
    ) {
        val targetVerse = BibleState.pendingTargetVerse ?: return@LaunchedEffect
        val targetBookId = BibleState.pendingTargetBookId ?: return@LaunchedEffect
        val targetChapter = BibleState.pendingTargetChapter ?: return@LaunchedEffect
        if (!BibleState.selectedBook.bookId.equals(targetBookId, ignoreCase = true) ||
            primaryChapter.chapterId != targetChapter
        ) {
            return@LaunchedEffect
        }
        if (alignedRows.isEmpty() || listViewportHeight <= 0) return@LaunchedEffect
        val matchIdx = alignedRows.indexOfFirst { it.verseNumber == targetVerse }
            .takeIf { it >= 0 }
            ?: alignedRows.indexOfFirst { it.verseNumber >= targetVerse }
        if (matchIdx >= 0) {
            withFrameNanos { }
            listState.scrollToItem(matchIdx, -(listViewportHeight / 3))
            withFrameNanos { }
            val itemHeight = listState.layoutInfo.visibleItemsInfo
                .firstOrNull { it.index == matchIdx }
                ?.size
                ?: 0
            val centerOffset = computeCenteredLazyItemOffset(listViewportHeight, itemHeight)
            listState.scrollToItem(matchIdx, centerOffset)
        }
        val secondarySettled = secondaryChapter?.text != null || secondaryError != null || !secondaryLoading
        if (secondarySettled && matchIdx >= 0) {
            BibleState.clearPendingTargetVerse()
        }
    }

    if (activePlanContext != null && primaryChapter.text != null) {
        var dwellSatisfied by remember(activePlanContext.reading.id) { mutableStateOf(false) }
        var reachedPlanBottom by remember(activePlanContext.reading.id) { mutableStateOf(false) }
        LaunchedEffect(activePlanContext.reading.id) {
            delay(3000L)
            dwellSatisfied = true
        }
        LaunchedEffect(listState, alignedRows.size, activePlanContext.reading.id) {
            snapshotFlow {
                val layoutInfo = listState.layoutInfo
                val total = layoutInfo.totalItemsCount.coerceAtLeast(1)
                val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                lastVisible to total
            }.collect { (lastVisible, total) ->
                val progress = ((lastVisible + 1).toFloat() / total.toFloat()).coerceIn(0f, 1f)
                BibleState.activeReaderScrollProgress = progress
                if (lastVisible >= total - 2) {
                    reachedPlanBottom = true
                }
            }
        }
        LaunchedEffect(
            activePlanContext.reading.id,
            dwellSatisfied,
            reachedPlanBottom,
            CloudSessionManager.readingPlansAutoCheckoffEnabled,
        ) {
            if (CloudSessionManager.readingPlansAutoCheckoffEnabled && dwellSatisfied && reachedPlanBottom) {
                ReadingPlanRepository.markReadingCompleted(
                    planId = activePlanContext.planId,
                    dayNumber = activePlanContext.dayNumber,
                    readingId = activePlanContext.reading.id,
                    source = "auto_scroll",
                )
            }
        }
    }

    val primaryDirection = if (isRtlVersion(primaryVersion)) LayoutDirection.Rtl else LayoutDirection.Ltr
    val secondaryDirection = if (isRtlVersion(secondaryVersion)) LayoutDirection.Rtl else LayoutDirection.Ltr
    val primaryMeta = BibleState.versionMetadata(primaryVersion)
    val secondaryMeta = BibleState.versionMetadata(secondaryVersion)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .then(fontZoomGestureModifier(selectedFontSize, onFontSizeChanged, onFontGestureUsed))
            .testTag("parallel_mode_c_columns"),
    ) {
        val colors = BibleTheme.colors
        // Sticky 2-Column Header
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.paneHeaderBg)
                .drawBehind {
                    drawLine(
                        color = colors.goldBorder,
                        start = Offset(0f, size.height),
                        end = Offset(size.width, size.height),
                        strokeWidth = 1.dp.toPx(),
                    )
                }
                .heightIn(min = 54.dp)
                .padding(horizontal = 16.dp, vertical = 3.dp)
                .testTag("parallel_columns_header"),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f),
            ) {
                VersionChipBadge(primaryVersion)
                Text(
                    text = primaryMeta?.version ?: primaryVersion,
                    color = colors.onSurfaceSoft,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .widthIn(min = 56.dp)
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .clickable(onClick = onSwapVersions)
                    .testTag("parallel_columns_swap_btn"),
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = colors.goldSoft,
                    border = BorderStroke(1.dp, colors.gold),
                    elevation = 0.dp,
                ) {
                    Text(
                        text = "⇄",
                        color = colors.gold,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f),
            ) {
                VersionChipBadge(secondaryVersion)
                Text(
                    text = secondaryMeta?.version ?: secondaryVersion,
                    color = colors.onSurfaceSoft,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (secondaryLoading) {
                    GoldSpinningProgressIndicator(
                        color = colors.gold,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }

        if (secondaryError != null && secondaryChapter?.text == null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.coralSoft)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Text(
                    text = "Unable to load $secondaryVersion right now.",
                    color = colors.coral,
                    fontSize = 12.5.sp,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .widthIn(min = 56.dp)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onRetrySecondary)
                        .testTag("parallel_secondary_retry_btn"),
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = colors.goldSoft,
                        border = BorderStroke(1.dp, colors.gold),
                        elevation = 0.dp,
                    ) {
                        Text(
                            text = "Retry",
                            color = colors.gold,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        )
                    }
                }
            }
        }

        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 120.dp),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .onSizeChanged { listViewportHeight = it.height }
                .navigationBarsPadding()
                .testTag("parallel_columns_list"),
        ) {
            items(alignedRows, key = { it.verseNumber }) { row ->
                val isHighlighted = highlightRange != null && row.verseNumber in highlightRange
                ParallelColumnVerseRow(
                    row = row,
                    primaryVersion = primaryVersion,
                    secondaryVersion = secondaryVersion,
                    primaryDirection = primaryDirection,
                    secondaryDirection = secondaryDirection,
                    secondaryLoading = secondaryLoading,
                    secondaryHasError = secondaryError != null && secondaryChapter?.text == null,
                    isHighlighted = isHighlighted,
                    selectedFontSize = selectedFontSize,
                    layoutStyle = layoutStyle,
                    lineHeightMultiplier = lineHeightMultiplier,
                    redLetterEnabled = redLetterEnabled,
                    onVerseTap = onVerseTap,
                )
            }

            if (CloudSessionManager.planReflectionCardEnabled &&
                activePlanContext != null &&
                primaryChapter.text != null
            ) {
                item(key = "parallel_plan_reflection") {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        PlanReaderReflectionCard(
                            context = activePlanContext,
                            chapterExcerpt = primaryChapter.text.orEmpty().take(1200),
                        )
                    }
                }
            }

            if (CloudSessionManager.chapterFootnotesEnabled && footnotes.isNotEmpty()) {
                item(key = "parallel_chapter_notes") {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        ParallelChapterNotesCard(
                            footnotes = footnotes,
                            chapterKey = "${primaryChapter.bookId}:${primaryChapter.chapterId}:$primaryVersion:$secondaryVersion",
                        )
                    }
                }
            }

            item(key = "parallel_attribution_footer") {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    DualVersionAttributionFooter(
                        primaryVersion = primaryMeta,
                        secondaryVersion = secondaryMeta,
                        testTagPrefix = "parallel_chapter",
                        compact = false,
                    )
                }
            }
        }
    }
}

@Composable
private fun ParallelColumnVerseRow(
    row: AlignedParallelVerseRow,
    primaryVersion: String,
    secondaryVersion: String,
    primaryDirection: LayoutDirection,
    secondaryDirection: LayoutDirection,
    secondaryLoading: Boolean,
    secondaryHasError: Boolean,
    isHighlighted: Boolean,
    selectedFontSize: Float,
    layoutStyle: String,
    lineHeightMultiplier: Float,
    redLetterEnabled: Boolean,
    onVerseTap: ((Int) -> Unit)? = null,
) {
    val colors = BibleTheme.colors
    val rowBg = if (isHighlighted) colors.goldSoft else Color.Transparent
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(rowBg, RoundedCornerShape(10.dp))
            .then(
                if (onVerseTap != null) {
                    Modifier.clickable { onVerseTap(row.verseNumber) }
                } else {
                    Modifier
                }
            )
            .drawBehind {
                val centerX = size.width / 2f
                drawLine(
                    color = colors.separator,
                    start = Offset(centerX, 6.dp.toPx()),
                    end = Offset(centerX, size.height - 6.dp.toPx()),
                    strokeWidth = 1.dp.toPx(),
                )
                drawLine(
                    color = colors.borderSubtle,
                    start = Offset(0f, size.height),
                    end = Offset(size.width, size.height),
                    strokeWidth = 1.dp.toPx(),
                )
            }
            .padding(vertical = 8.dp),
    ) {
        CompositionLocalProvider(LocalLayoutDirection provides primaryDirection) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 10.dp)
                    .testTag("parallel_col_primary_cell_${row.verseNumber}"),
            ) {
                ParallelCellVerseText(
                    verse = row.primaryVerse,
                    verseLabel = row.verseLabel,
                    versionAbbr = primaryVersion,
                    isHighlighted = isHighlighted,
                    isLoading = false,
                    hideMissing = false,
                    selectedFontSize = selectedFontSize,
                    layoutStyle = layoutStyle,
                    lineHeightMultiplier = lineHeightMultiplier,
                    redLetterEnabled = redLetterEnabled,
                )
            }
        }
        CompositionLocalProvider(LocalLayoutDirection provides secondaryDirection) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 10.dp)
                    .testTag("parallel_col_secondary_cell_${row.verseNumber}"),
            ) {
                ParallelCellVerseText(
                    verse = row.secondaryVerse,
                    verseLabel = row.verseLabel,
                    versionAbbr = secondaryVersion,
                    isHighlighted = isHighlighted,
                    isLoading = secondaryLoading,
                    hideMissing = secondaryHasError,
                    selectedFontSize = selectedFontSize,
                    layoutStyle = layoutStyle,
                    lineHeightMultiplier = lineHeightMultiplier,
                    redLetterEnabled = redLetterEnabled,
                )
            }
        }
    }
}

@Composable
private fun ParallelCellVerseText(
    verse: BibleChapter?,
    verseLabel: String,
    versionAbbr: String,
    isHighlighted: Boolean,
    isLoading: Boolean,
    hideMissing: Boolean,
    selectedFontSize: Float,
    layoutStyle: String,
    lineHeightMultiplier: Float,
    redLetterEnabled: Boolean,
) {
    val colors = BibleTheme.colors
    if (verse == null) {
        val placeholder = when {
            isLoading -> "Loading $versionAbbr..."
            hideMissing -> ""
            else -> "Verse $verseLabel omitted in $versionAbbr"
        }
        if (placeholder.isNotEmpty()) {
            Text(
                text = placeholder,
                color = colors.onSurfaceMuted,
                fontSize = (selectedFontSize * 0.72f).coerceIn(12f, 18f).sp,
                fontStyle = FontStyle.Italic,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        return
    }

    val useNewsreader = layoutStyle == "literary_serif" && !isRtlVersion(versionAbbr)
    val readerFontFamily = readerFontFamilyFor(useNewsreader)
    val annotated = remember(
        verse,
        versionAbbr,
        selectedFontSize,
        layoutStyle,
        redLetterEnabled,
        isHighlighted,
        colors.gold,
        colors.coral,
        colors.onBackground,
    ) {
        buildSingleVerseAnnotatedString(
            verse = verse,
            versionAbbr = versionAbbr,
            selectedFontSize = selectedFontSize,
            layoutStyle = layoutStyle,
            redLetterEnabled = redLetterEnabled,
            isHighlighted = isHighlighted,
            goldColor = colors.gold,
            redLetterColor = colors.coral,
            bodyColor = colors.onBackground,
        )
    }
    Text(
        text = annotated,
        fontSize = selectedFontSize.sp,
        lineHeight = (selectedFontSize * lineHeightMultiplier).sp,
        fontFamily = readerFontFamily,
        letterSpacing = if (useNewsreader) 0.1.sp else 0.sp,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun ParallelPaneHeader(
    versionAbbr: String,
    roleLabel: String,
    testTag: String,
) {
    val colors = BibleTheme.colors
    val cleanAbbr = versionAbbr.trim().uppercase().ifEmpty { "KJV" }
    val versionName = BibleState.versionMetadata(cleanAbbr)?.version ?: cleanAbbr
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.paneHeaderBg)
            .drawBehind {
                drawLine(
                    color = colors.borderSubtle,
                    start = Offset(0f, size.height),
                    end = Offset(size.width, size.height),
                    strokeWidth = 1.dp.toPx(),
                )
            }
            .padding(horizontal = 12.dp, vertical = 5.dp)
            .testTag(testTag),
    ) {
        VersionChipBadge(cleanAbbr)
        Text(
            text = roleLabel,
            color = colors.gold.copy(alpha = 0.85f),
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = versionName,
            color = colors.onSurfaceMuted,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
internal fun VersionChipBadge(versionAbbr: String) {
    val colors = BibleTheme.colors
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = colors.goldSoft,
        border = BorderStroke(1.dp, colors.goldBorder),
        elevation = 0.dp,
    ) {
        Text(
            text = versionAbbr.trim().uppercase(),
            color = colors.gold,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun ParallelPaneScrollBody(
    scrollState: ScrollState,
    versionAbbr: String,
    renderedContent: RenderedScriptureContent?,
    selectedFontSize: Float,
    layoutStyle: String,
    lineHeightMultiplier: Float,
    onFontSizeChanged: (Float) -> Unit,
    onFontGestureUsed: () -> Unit,
    onTextLayout: (TextLayoutResult) -> Unit,
    onVerseTap: ((Int) -> Unit)? = null,
    onViewportHeightChanged: (Int) -> Unit = {},
    contentTestTag: String,
    textTestTag: String,
    loading: Boolean = false,
    error: String? = null,
    onRetry: () -> Unit = {},
    footerContent: @Composable () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val direction = if (isRtlVersion(versionAbbr)) LayoutDirection.Rtl else LayoutDirection.Ltr
    val useNewsreader = layoutStyle == "literary_serif" && !isRtlVersion(versionAbbr)
    val readerFontFamily = readerFontFamilyFor(useNewsreader)
    var localTextLayout by remember(renderedContent?.text) { mutableStateOf<TextLayoutResult?>(null) }
    val latestTextLayout by rememberUpdatedState(localTextLayout)
    val latestRenderedContent by rememberUpdatedState(renderedContent)
    val latestOnVerseTap by rememberUpdatedState(onVerseTap)
    val currentFontSize by rememberUpdatedState(selectedFontSize)
    val changeFontSize by rememberUpdatedState(onFontSizeChanged)
    val notifyFontGestureUsed by rememberUpdatedState(onFontGestureUsed)
    var previousDoubleTapSize by remember {
        mutableStateOf(
            if (selectedFontSize >= 29.5f) CloudSessionManager.readerDefaultFontSizeSp else selectedFontSize
        )
    }

    Box(
        modifier = modifier.onSizeChanged { size ->
            onViewportHeightChanged(size.height)
        },
    ) {
        when {
            loading -> {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("parallel_secondary_loading"),
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        GoldSpinningProgressIndicator(
                            color = BibleTheme.colors.gold,
                            strokeWidth = 3.dp,
                            modifier = Modifier.size(32.dp),
                        )
                        Text(
                            text = "Loading $versionAbbr...",
                            color = BibleTheme.colors.onSurfaceSoft,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
            error != null -> {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "Unable to load $versionAbbr.",
                            color = BibleTheme.colors.coral,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .widthIn(min = 56.dp)
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(onClick = onRetry)
                                .testTag("parallel_secondary_retry_btn"),
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = BibleTheme.colors.goldSoft,
                                border = BorderStroke(1.dp, BibleTheme.colors.gold),
                                elevation = 0.dp,
                            ) {
                                Text(
                                    text = "Retry",
                                    color = BibleTheme.colors.gold,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                )
                            }
                        }
                    }
                }
            }
            else -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(scrollState)
                        .then(fontZoomGestureModifier(selectedFontSize, onFontSizeChanged, onFontGestureUsed))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    CompositionLocalProvider(LocalLayoutDirection provides direction) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag(contentTestTag),
                        ) {
                            renderedContent?.let { content ->
                                Text(
                                    text = content.text,
                                    fontSize = selectedFontSize.sp,
                                    lineHeight = (selectedFontSize * lineHeightMultiplier).sp,
                                    fontFamily = readerFontFamily,
                                    letterSpacing = if (useNewsreader) 0.1.sp else 0.sp,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .then(
                                            if (onVerseTap != null) {
                                                Modifier.pointerInput(Unit) {
                                                    detectTapGestures(
                                                        onTap = { tapOffset ->
                                                            resolveTappedVerseNumber(
                                                                tapOffset = tapOffset,
                                                                textLayout = latestTextLayout,
                                                                verseRanges = latestRenderedContent?.verseRanges.orEmpty(),
                                                            )?.let { tappedVerse ->
                                                                latestOnVerseTap?.invoke(tappedVerse)
                                                            }
                                                        },
                                                        onDoubleTap = {
                                                            previousDoubleTapSize = performParallelDoubleTapZoom(
                                                                currentFontSize = currentFontSize,
                                                                previousFontSize = previousDoubleTapSize,
                                                                changeFontSize = changeFontSize,
                                                                notifyFontGestureUsed = notifyFontGestureUsed,
                                                            )
                                                        },
                                                    )
                                                }
                                            } else {
                                                Modifier
                                            }
                                        )
                                        .testTag(textTestTag),
                                    onTextLayout = { result ->
                                        localTextLayout = result
                                        onTextLayout(result)
                                    },
                                )
                            }
                        }
                    }
                    footerContent()
                }
            }
        }
    }
}

@Composable
private fun ParallelChapterNotesCard(
    footnotes: List<LabeledFootnote>,
    chapterKey: String,
    modifier: Modifier = Modifier,
) {
    val colors = BibleTheme.colors
    var expanded by remember(chapterKey) { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = colors.chipBg,
        border = BorderStroke(1.dp, colors.goldBorder),
        elevation = 0.dp,
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 14.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .testTag("parallel_footnotes_toggle"),
            ) {
                Text(
                    text = "Chapter Notes (${footnotes.size})",
                    color = colors.gold,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = if (expanded) "Hide" else "Show",
                    color = colors.onSurfaceMuted,
                    fontSize = 12.sp,
                )
            }
            if (expanded) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, bottom = 12.dp)
                        .testTag("parallel_footnotes_list"),
                ) {
                    footnotes.forEach { note ->
                        Text(
                            text = note.formatted,
                            color = colors.onSurfaceSoft,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlanReadingScrollProgressObserver(
    activePlanContext: ActivePlanReadingContext?,
    scrollState: ScrollState,
    hasChapterText: Boolean,
    bottomThresholdPx: Int,
) {
    var dwellSatisfied by remember(activePlanContext?.reading?.id) { mutableStateOf(false) }
    var reachedPlanBottom by remember(activePlanContext?.reading?.id) { mutableStateOf(false) }

    LaunchedEffect(activePlanContext?.reading?.id, hasChapterText) {
        if (activePlanContext != null && hasChapterText) {
            delay(3000L)
            dwellSatisfied = true
        }
    }

    LaunchedEffect(activePlanContext?.reading?.id, scrollState, hasChapterText) {
        if (activePlanContext == null || !hasChapterText) {
            BibleState.activeReaderScrollProgress = 0f
            return@LaunchedEffect
        }
        snapshotFlow { scrollState.value to scrollState.maxValue }.collect { (value, max) ->
            if (max != Int.MAX_VALUE) {
                val progress = if (max <= 0) 1f else (value.toFloat() / max.toFloat()).coerceIn(0f, 1f)
                BibleState.activeReaderScrollProgress = progress
                if (max == 0 || value >= (max - bottomThresholdPx).coerceAtLeast(0)) {
                    reachedPlanBottom = true
                }
            }
        }
    }

    LaunchedEffect(
        activePlanContext?.reading?.id,
        dwellSatisfied,
        reachedPlanBottom,
        CloudSessionManager.readingPlansAutoCheckoffEnabled,
    ) {
        val ctx = activePlanContext ?: return@LaunchedEffect
        if (CloudSessionManager.readingPlansAutoCheckoffEnabled && dwellSatisfied && reachedPlanBottom) {
            ReadingPlanRepository.markReadingCompleted(
                planId = ctx.planId,
                dayNumber = ctx.dayNumber,
                readingId = ctx.reading.id,
                source = "auto_scroll",
            )
        }
    }
}

@Composable
internal fun readerFontFamilyFor(useNewsreader: Boolean): FontFamily? =
    if (useNewsreader) {
        FontFamily(
            Font(Res.font.newsreader_regular, FontWeight.Normal, FontStyle.Normal),
            Font(Res.font.newsreader_regular, FontWeight.Medium, FontStyle.Normal),
            Font(Res.font.newsreader_semibold, FontWeight.SemiBold, FontStyle.Normal),
            Font(Res.font.newsreader_semibold, FontWeight.Bold, FontStyle.Normal),
        )
    } else {
        null
    }

@Composable
private fun fontZoomGestureModifier(
    selectedFontSize: Float,
    onFontSizeChanged: (Float) -> Unit,
    onFontGestureUsed: () -> Unit,
): Modifier {
    val currentFontSize by rememberUpdatedState(selectedFontSize)
    val changeFontSize by rememberUpdatedState(onFontSizeChanged)
    val notifyFontGestureUsed by rememberUpdatedState(onFontGestureUsed)
    var previousFontSize by remember {
        mutableStateOf(
            if (selectedFontSize >= 29.5f) CloudSessionManager.readerDefaultFontSizeSp else selectedFontSize
        )
    }
    var zooming by remember { mutableStateOf(false) }

    return Modifier
        .pointerInput(Unit) {
            try {
                awaitPointerEventScope {
                    var gestureFontSize = currentFontSize
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.changes.count { it.pressed } > 1) {
                            if (!zooming) {
                                gestureFontSize = currentFontSize
                                zooming = true
                            }
                            val zoom = event.calculateZoom()
                            if (zoom.isFinite() && zoom != 1f) {
                                val maximum = if (isDesktopPlatform()) 72f else 40f
                                gestureFontSize = (gestureFontSize * zoom).coerceIn(12f, maximum)
                                changeFontSize(gestureFontSize)
                                event.changes.forEach { it.consume() }
                            }
                        } else {
                            if (zooming) {
                                AnalyticsTracker.track(
                                    "scripture_pinch_zoom",
                                    "preferences",
                                    mapOf("fontSize" to gestureFontSize.toInt().toString()),
                                )
                                notifyFontGestureUsed()
                            }
                            zooming = false
                        }
                    }
                }
            } finally {
                zooming = false
            }
        }
        .pointerInput(Unit) {
            detectTapGestures(onDoubleTap = {
                previousFontSize = performParallelDoubleTapZoom(
                    currentFontSize = currentFontSize,
                    previousFontSize = previousFontSize,
                    changeFontSize = changeFontSize,
                    notifyFontGestureUsed = notifyFontGestureUsed,
                )
            })
        }
}

private fun performParallelDoubleTapZoom(
    currentFontSize: Float,
    previousFontSize: Float,
    changeFontSize: (Float) -> Unit,
    notifyFontGestureUsed: () -> Unit,
): Float {
    val largeFontSize = 30f
    val fallbackNormalSize = CloudSessionManager.readerDefaultFontSizeSp
    val updatedPrevious: Float
    val nextSize = if (currentFontSize >= 29.5f) {
        updatedPrevious = previousFontSize
        previousFontSize.takeIf { it < 29.5f } ?: fallbackNormalSize
    } else {
        updatedPrevious = currentFontSize
        largeFontSize
    }
    AnalyticsTracker.track(
        "scripture_double_tap_zoom",
        "preferences",
        mapOf("fontSize" to nextSize.toInt().toString()),
    )
    changeFontSize(nextSize)
    notifyFontGestureUsed()
    return updatedPrevious
}

internal fun buildSingleVerseAnnotatedString(
    verse: BibleChapter,
    versionAbbr: String,
    selectedFontSize: Float,
    layoutStyle: String,
    redLetterEnabled: Boolean,
    isHighlighted: Boolean,
    goldColor: Color = ParallelGold,
    redLetterColor: Color = ParallelCoral,
    bodyColor: Color = ParallelBodyText,
): AnnotatedString = buildAnnotatedString {
    val verseText = verse.t?.trim().orEmpty()
    val verseLabel = verse.v?.trim().orEmpty()
    val isSvdArabic = isRtlVersion(versionAbbr)

    when {
        layoutStyle == "literary_serif" && !isSvdArabic -> {
            if (verseLabel.isNotEmpty()) {
                withStyle(
                    SpanStyle(
                        color = goldColor,
                        fontSize = (selectedFontSize * 0.66f).sp,
                        fontWeight = FontWeight.Bold,
                        baselineShift = BaselineShift.Superscript,
                    )
                ) {
                    append(verseLabel)
                }
                append("\u00A0")
            }
        }
        isSvdArabic -> {
            if (verseLabel.isNotEmpty()) {
                withStyle(
                    SpanStyle(
                        color = goldColor,
                        fontWeight = FontWeight.Bold,
                    )
                ) {
                    append("$verseLabel ")
                }
            }
        }
        else -> {
            if (verseLabel.isNotEmpty()) {
                withStyle(
                    SpanStyle(
                        color = goldColor,
                        fontWeight = FontWeight.Bold,
                    )
                ) {
                    append("[$verseLabel] ")
                }
            }
        }
    }

    val bodyStart = length
    if (isHighlighted) {
        withStyle(
            SpanStyle(
                color = goldColor,
                fontWeight = FontWeight.SemiBold,
            )
        ) {
            append(verseText)
        }
    } else {
        withStyle(SpanStyle(color = bodyColor)) {
            append(verseText)
        }
        if (redLetterEnabled && verse.r.isNotEmpty()) {
            for (span in verse.r) {
                if (span.size < 2) continue
                val relStart = span[0].coerceIn(0, verseText.length)
                val relEnd = span[1].coerceIn(relStart, verseText.length)
                if (relEnd > relStart) {
                    addStyle(
                        style = SpanStyle(color = redLetterColor),
                        start = bodyStart + relStart,
                        end = bodyStart + relEnd,
                    )
                }
            }
        }
    }
}
