package ui.parallel

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import data.bible.BibleChapterUIState
import data.bible.BibleState
import data.bible.BibleVersion
import data.bible.extractVerseFromChapter
import data.bible.isRtlVersion
import data.config.CloudSessionManager
import ui.BibleTheme
import ui.GoldSpinningProgressIndicator
import ui.configs.MultiVersionAttributionFooter

@Composable
internal fun ParallelQuickPeekSheet(
    bookName: String,
    chapter: Int,
    verseNumber: Int,
    versions: List<String>,
    availableVersions: List<BibleVersion>,
    chaptersByVersion: Map<String, BibleChapterUIState>,
    loadingVersions: Set<String>,
    errorsByVersion: Map<String, String>,
    isWideLayout: Boolean,
    isFullParallelActive: Boolean,
    canStepPrev: Boolean,
    canStepNext: Boolean,
    selectedFontSize: Float,
    onStepVerse: (Int) -> Unit,
    onSelectCompanionVersion: (String) -> Unit,
    onOpenFullParallel: () -> Unit,
    onRetryVersion: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = BibleTheme.colors
    val layoutStyle = CloudSessionManager.readerLayoutStyle
    val lineHeightMultiplier = CloudSessionManager.readerLineHeightMultiplier
    val redLetterEnabled = CloudSessionManager.readerRedLetterEnabled
    val peekFontSize = (selectedFontSize * 0.86f).coerceIn(15f, 24f)
    val sheetScrollState = rememberScrollState()
    val validVersions = remember(availableVersions) {
        availableVersions.filter { !it.abbreviation.isNullOrBlank() }
    }
    val activeVersionMetas = remember(versions, availableVersions) {
        versions.mapNotNull { abbr ->
            availableVersions.firstOrNull { it.abbreviation.equals(abbr, ignoreCase = true) }
                ?: BibleState.versionMetadata(abbr)
        }
    }

    BoxWithConstraints(
        modifier = modifier.fillMaxSize(),
    ) {
        val maxSheetHeight = (maxHeight * 0.72f).coerceAtLeast(320.dp)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.scrim)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                )
                .testTag("quick_peek_scrim"),
        )

        Surface(
            shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
            color = colors.sheetBg,
            border = BorderStroke(1.dp, colors.goldBorder),
            elevation = 16.dp,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .heightIn(max = maxSheetHeight)
                .pointerInput(Unit) {
                    detectTapGestures { }
                }
                .testTag("parallel_quick_peek_sheet"),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 44.dp, height = 4.dp)
                            .clip(RoundedCornerShape(50))
                            .background(colors.gold),
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        QuickPeekStepButton(
                            symbol = "‹",
                            enabled = canStepPrev,
                            contentDescription = "Previous verse",
                            onClick = { onStepVerse(-1) },
                            testTag = "quick_peek_prev_verse",
                        )
                        Text(
                            text = "$bookName $chapter:$verseNumber",
                            color = colors.gold,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .testTag("quick_peek_reference_title"),
                        )
                        QuickPeekStepButton(
                            symbol = "›",
                            enabled = canStepNext,
                            contentDescription = "Next verse",
                            onClick = { onStepVerse(1) },
                            testTag = "quick_peek_next_verse",
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (!isFullParallelActive) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable(onClick = onOpenFullParallel)
                                    .testTag("quick_peek_open_full_parallel"),
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = colors.goldSoft,
                                    border = BorderStroke(1.dp, colors.gold),
                                    elevation = 0.dp,
                                ) {
                                    Text(
                                        text = if (isWideLayout) "Side-by-Side" else "Full Split",
                                        color = colors.gold,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                    )
                                }
                            }
                        }

                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .clickable(onClick = onDismiss)
                                .testTag("quick_peek_close_btn"),
                        ) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = colors.chipBg,
                                border = BorderStroke(1.dp, colors.chipBorder),
                                elevation = 0.dp,
                            ) {
                                Text(
                                    text = "Close",
                                    color = colors.onSurfaceSoft,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                )
                            }
                        }
                    }
                }

                if (validVersions.isNotEmpty()) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        contentPadding = PaddingValues(vertical = 2.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("quick_peek_version_chips"),
                    ) {
                        items(validVersions, key = { it.shortChipLabel }) { version ->
                            val abbr = version.shortChipLabel
                            val isActive = versions.any { it.equals(abbr, ignoreCase = true) }
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .widthIn(min = 48.dp)
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable { onSelectCompanionVersion(abbr) }
                                    .testTag("quick_peek_chip_$abbr"),
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = if (isActive) colors.goldSoft else colors.chipBg,
                                    border = BorderStroke(
                                        width = 1.dp,
                                        color = if (isActive) colors.gold else colors.borderSubtle,
                                    ),
                                    elevation = 0.dp,
                                ) {
                                    Text(
                                        text = abbr,
                                        color = if (isActive) colors.gold else colors.onSurfaceMuted,
                                        fontSize = 12.5.sp,
                                        fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth()
                        .drawWithContent {
                            drawContent()
                            if (sheetScrollState.value > 0) {
                                drawRect(
                                    brush = Brush.verticalGradient(
                                        colors = listOf(colors.sheetBg, Color.Transparent),
                                        startY = 0f,
                                        endY = 20.dp.toPx(),
                                    ),
                                    size = Size(size.width, 20.dp.toPx()),
                                )
                            }
                        }
                        .verticalScroll(sheetScrollState)
                        .testTag("quick_peek_cards_list"),
                ) {
                    versions.forEachIndexed { index, versionAbbr ->
                        val cleanAbbr = versionAbbr.trim().uppercase()
                        val roleLabel = when (index) {
                            0 -> "Primary"
                            1 -> "Comparison"
                            else -> "More"
                        }
                        val meta = availableVersions.firstOrNull {
                            it.abbreviation.equals(cleanAbbr, ignoreCase = true)
                        } ?: BibleState.versionMetadata(cleanAbbr)
                        val chapterState = chaptersByVersion[cleanAbbr]
                        val verseData = remember(chapterState, verseNumber) {
                            extractVerseFromChapter(chapterState, verseNumber)
                        }
                        val isLoading = cleanAbbr in loadingVersions && chapterState == null
                        val errorMessage = errorsByVersion[cleanAbbr].takeIf { chapterState == null }

                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = colors.cardBg,
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (index == 0) colors.goldBorder else colors.borderSubtle,
                            ),
                            elevation = 0.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("quick_peek_card_$cleanAbbr"),
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    VersionChipBadge(cleanAbbr)
                                    Text(
                                        text = roleLabel,
                                        color = if (index == 0) colors.gold else colors.gold.copy(alpha = 0.72f),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        text = meta?.version ?: cleanAbbr,
                                        color = colors.onSurfaceMuted,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                }

                                when {
                                    isLoading -> {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 4.dp)
                                                .testTag("quick_peek_loading_$cleanAbbr"),
                                        ) {
                                            GoldSpinningProgressIndicator(
                                                color = colors.gold,
                                                strokeWidth = 2.dp,
                                                modifier = Modifier.size(16.dp),
                                            )
                                            Text(
                                                text = "Loading $cleanAbbr...",
                                                color = colors.onSurfaceMuted,
                                                fontSize = 12.5.sp,
                                            )
                                        }
                                    }
                                    errorMessage != null -> {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("quick_peek_error_$cleanAbbr"),
                                        ) {
                                            Text(
                                                text = "Unable to load $cleanAbbr.",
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
                                                    .clickable { onRetryVersion(cleanAbbr) }
                                                    .testTag("quick_peek_retry_$cleanAbbr"),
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
                                    else -> {
                                        val direction = if (isRtlVersion(cleanAbbr)) LayoutDirection.Rtl else LayoutDirection.Ltr
                                        val useNewsreader = layoutStyle == "literary_serif" && !isRtlVersion(cleanAbbr)
                                        val readerFontFamily = readerFontFamilyFor(useNewsreader)
                                        CompositionLocalProvider(LocalLayoutDirection provides direction) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .testTag("quick_peek_card_content_$cleanAbbr"),
                                            ) {
                                                if (verseData != null) {
                                                    val annotated = remember(
                                                        verseData,
                                                        cleanAbbr,
                                                        peekFontSize,
                                                        layoutStyle,
                                                        redLetterEnabled,
                                                        colors.gold,
                                                        colors.coral,
                                                        colors.onBackground,
                                                    ) {
                                                        buildSingleVerseAnnotatedString(
                                                            verse = verseData,
                                                            versionAbbr = cleanAbbr,
                                                            selectedFontSize = peekFontSize,
                                                            layoutStyle = layoutStyle,
                                                            redLetterEnabled = redLetterEnabled,
                                                            isHighlighted = false,
                                                            goldColor = colors.gold,
                                                            redLetterColor = colors.coral,
                                                            bodyColor = colors.onBackground,
                                                        )
                                                    }
                                                    Text(
                                                        text = annotated,
                                                        fontSize = peekFontSize.sp,
                                                        lineHeight = (peekFontSize * lineHeightMultiplier).sp,
                                                        fontFamily = readerFontFamily,
                                                        letterSpacing = if (useNewsreader) 0.1.sp else 0.sp,
                                                        modifier = Modifier.fillMaxWidth(),
                                                    )
                                                } else {
                                                    Text(
                                                        text = "Verse $verseNumber omitted in $cleanAbbr",
                                                        color = colors.onSurfaceMuted,
                                                        fontSize = (peekFontSize * 0.8f).coerceIn(12f, 17f).sp,
                                                        fontStyle = FontStyle.Italic,
                                                        modifier = Modifier.fillMaxWidth(),
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    MultiVersionAttributionFooter(
                        versions = activeVersionMetas,
                        testTagPrefix = "quick_peek",
                        compact = true,
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickPeekStepButton(
    symbol: String,
    enabled: Boolean,
    contentDescription: String,
    onClick: () -> Unit,
    testTag: String,
) {
    val colors = BibleTheme.colors
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .semantics { this.contentDescription = contentDescription }
            .testTag(testTag),
    ) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = if (enabled) colors.chipBgStrong else colors.chipBg,
            border = BorderStroke(1.dp, if (enabled) colors.goldBorder else colors.borderSubtle),
            elevation = 0.dp,
            modifier = Modifier.size(36.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = symbol,
                    color = if (enabled) colors.gold else colors.onSurfaceMuted.copy(alpha = 0.45f),
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}
