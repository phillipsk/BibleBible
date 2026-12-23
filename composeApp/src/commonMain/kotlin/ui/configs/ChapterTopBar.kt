package ui.configs

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Divider
import androidx.compose.material.DropdownMenu
import androidx.compose.material.DropdownMenuItem
import androidx.compose.material.Icon
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import data.GeminiModel
import data.analytics.AnalyticsTracker
import data.appPrefs.updateUserPrefsBibleVersion
import data.bible.BibleState
import data.bible.BibleVersion
import data.config.CloudSessionManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.launch
import ui.parallel.isParallelWideLayout

@Composable
internal fun ChapterTopBar(
    showHomePage: Boolean,
    onBackClick: () -> Unit,
    @Suppress("UNUSED_PARAMETER") onHomeEmblemClick: () -> Unit = BibleState.onHomeClick,
    showBottomSheet: () -> Unit,
) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val parallelFeatureEnabled = CloudSessionManager.parallelComparisonEnabled &&
            BibleState.bibleVersions.data.size >= 2
        val isWideScreen = isParallelWideLayout(maxWidth)
        val isParallelActive = parallelFeatureEnabled && BibleState.isParallelModeActive
        val isQuickPeekOpen = parallelFeatureEnabled && BibleState.isQuickPeekOpen
        val railMaxWidth = when {
            maxWidth < 360.dp -> if (parallelFeatureEnabled) 82.dp else 96.dp
            maxWidth < 420.dp -> if (parallelFeatureEnabled) 104.dp else 124.dp
            maxWidth < 600.dp -> 200.dp
            else -> 280.dp
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
        ) {
            val bookTitle = BibleState.selectedBook.name
                ?.takeIf { it.isNotBlank() }
                ?: BibleState.selectedBook.cleanedName.orEmpty()

            TopBarTitle(
                title = bookTitle,
                showHomePage = showHomePage,
                titleColor = Color.White,
                iconTint = Color.White,
                onClick = onBackClick,
                modifier = Modifier.weight(1f),
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (BibleState.bibleVersions.data.isNotEmpty()) {
                    if (isParallelActive) {
                        TopBarParallelPairChip()
                    } else {
                        TopBarVersionRail(maxWidth = railMaxWidth)
                    }
                }
                if (parallelFeatureEnabled) {
                    TopBarParallelToggleButton(
                        active = isParallelActive || (!isWideScreen && isQuickPeekOpen),
                        onClick = {
                            when {
                                isParallelActive -> BibleState.setParallelEnabled(false)
                                isWideScreen -> BibleState.setParallelEnabled(true)
                                isQuickPeekOpen -> BibleState.closeQuickPeek()
                                else -> BibleState.openQuickPeekForCurrentChapter(source = "top_bar")
                            }
                        },
                    )
                }
                key(
                    BibleState.selectedBook.bookId,
                    BibleState.bibleChapter?.chapterId,
                    BibleState.selectedVersion,
                ) {
                    AISummaryTopBar()
                }
                BottomSheetToggle(showBottomSheet)
            }
        }
    }
}

@Composable
private fun TopBarParallelToggleButton(
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val gold = Color(0xFFFBD38D)
    val iconColor = if (active) gold else Color(0xCCFFFFFF)
    val desc = if (active) "Exit Parallel Comparison" else "Compare Bible Versions"
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (active) Color(0x28FBD38D) else Color(0x16FFFFFF),
        border = BorderStroke(1.dp, if (active) gold else Color(0x38FFFFFF)),
        elevation = 0.dp,
        modifier = modifier
            .size(28.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .semantics { contentDescription = desc }
            .testTag("top_bar_parallel_toggle"),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.size(14.dp)) {
                val stroke = 1.4.dp.toPx()
                val inset = stroke / 2f
                drawRoundRect(
                    color = iconColor,
                    topLeft = Offset(inset, inset),
                    size = Size(size.width - stroke, size.height - stroke),
                    cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
                    style = Stroke(width = stroke),
                )
                drawLine(
                    color = iconColor,
                    start = Offset(inset, size.height / 2f),
                    end = Offset(size.width - inset, size.height / 2f),
                    strokeWidth = stroke,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TopBarParallelPairChip(
    modifier: Modifier = Modifier,
) {
    val gold = Color(0xFFFBD38D)
    val scope = rememberCoroutineScope { Dispatchers.IO }
    var menuExpanded by remember { mutableStateOf(false) }
    val primaryAbbr = BibleState.selectedVersion.trim().uppercase().ifEmpty { "KJV" }
    val secondaryAbbr = BibleState.resolvedSecondaryVersion()
    val versions = remember(BibleState.bibleVersions.data) {
        BibleState.bibleVersions.data.filter { !it.abbreviation.isNullOrBlank() }
    }

    Box(modifier = modifier) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = Color(0x29FBD38D),
            border = BorderStroke(1.dp, gold),
            elevation = 0.dp,
            modifier = Modifier
                .height(28.dp)
                .clip(RoundedCornerShape(14.dp))
                .clickable { menuExpanded = true }
                .testTag("top_bar_parallel_pair_chip"),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(horizontal = 9.dp),
            ) {
                Text(
                    text = "$primaryAbbr | $secondaryAbbr ⇄",
                    color = gold,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
        }

        DropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = { menuExpanded = false },
            modifier = Modifier
                .background(Color(0xFF132238))
                .width(272.dp),
        ) {
            DropdownMenuItem(
                onClick = {
                    BibleState.swapParallelVersions()
                    scope.launch {
                        updateUserPrefsBibleVersion(BibleState.selectedVersion)
                    }
                    menuExpanded = false
                },
                modifier = Modifier.testTag("parallel_pair_swap_action"),
            ) {
                Text(
                    text = "Swap $primaryAbbr ⇄ $secondaryAbbr",
                    color = gold,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                )
            }

            Divider(color = Color(0x26FFFFFF))

            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Text(
                    text = "Primary",
                    color = Color(0xB3F1F5F9),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    versions.forEach { version ->
                        val abbr = version.shortChipLabel
                        val isSelected = primaryAbbr.equals(abbr, ignoreCase = true)
                        PairPickerChip(
                            label = abbr,
                            selected = isSelected,
                            onClick = {
                                if (!isSelected) {
                                    val previousVersion = BibleState.selectedVersion
                                    BibleState.updateSelectedVersion(abbr)
                                    AnalyticsTracker.trackTranslationChanged(previousVersion, abbr)
                                    scope.launch {
                                        updateUserPrefsBibleVersion(BibleState.selectedVersion)
                                    }
                                }
                                menuExpanded = false
                            },
                            tag = "parallel_picker_primary_$abbr",
                        )
                    }
                }

                Text(
                    text = "Comparison",
                    color = Color(0xB3F1F5F9),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 4.dp),
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    versions.forEach { version ->
                        val abbr = version.shortChipLabel
                        val isSelected = secondaryAbbr.equals(abbr, ignoreCase = true)
                        PairPickerChip(
                            label = abbr,
                            selected = isSelected,
                            onClick = {
                                if (!isSelected) {
                                    val primaryChanged = BibleState.updateSecondaryVersion(abbr)
                                    if (primaryChanged) {
                                        scope.launch {
                                            updateUserPrefsBibleVersion(BibleState.selectedVersion)
                                        }
                                    }
                                }
                                menuExpanded = false
                            },
                            tag = "parallel_picker_secondary_$abbr",
                        )
                    }
                }
            }

            Divider(color = Color(0x26FFFFFF))

            DropdownMenuItem(
                onClick = {
                    BibleState.setParallelSyncEnabled(!BibleState.parallelSyncEnabled)
                    menuExpanded = false
                },
                modifier = Modifier.testTag("parallel_picker_sync_toggle"),
            ) {
                Text(
                    text = if (BibleState.parallelSyncEnabled) "Scroll Sync: On" else "Scroll Sync: Off",
                    color = if (BibleState.parallelSyncEnabled) gold else Color(0xFFE2E8F0),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun PairPickerChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    tag: String,
) {
    val gold = Color(0xFFFBD38D)
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) Color(0x2EFBD38D) else Color(0x14FFFFFF),
        border = BorderStroke(1.dp, if (selected) gold else Color(0x28FFFFFF)),
        elevation = 0.dp,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag(tag),
    ) {
        Text(
            text = label,
            color = if (selected) gold else Color(0xFFE2E8F0),
            fontSize = 11.5.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
        )
    }
}

@Composable
internal fun TopBarVersionRail(
    maxWidth: Dp,
    modifier: Modifier = Modifier,
) {
    val versions = remember(BibleState.bibleVersions.data) {
        BibleState.bibleVersions.data.filter { !it.abbreviation.isNullOrBlank() }
    }
    if (versions.isEmpty()) return

    val selectedVersion = BibleState.selectedVersion
    val scope = rememberCoroutineScope { Dispatchers.IO }
    val listState = rememberLazyListState()
    val gold = Color(0xFFFBD38D)

    LaunchedEffect(selectedVersion, versions) {
        val activeIndex = versions.indexOfFirst {
            it.abbreviation.equals(selectedVersion, ignoreCase = true)
        }
        if (activeIndex >= 0) {
            listState.animateScrollToItem(activeIndex)
        }
    }

    LazyRow(
        state = listState,
        contentPadding = PaddingValues(horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .widthIn(max = maxWidth)
            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
            .drawWithContent {
                drawContent()
                drawRect(
                    brush = Brush.horizontalGradient(
                        0.0f to Color.Transparent,
                        0.04f to Color.Black,
                        0.96f to Color.Black,
                        1.0f to Color.Transparent,
                    ),
                    blendMode = BlendMode.DstIn,
                )
            }
            .testTag("top_bar_version_rail"),
    ) {
        items(versions, key = { it.abbreviation ?: it.shortChipLabel }) { version ->
            val abbr = version.abbreviation ?: return@items
            val isSelected = selectedVersion.equals(abbr, ignoreCase = true)
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = if (isSelected) Color(0x26FBD38D) else Color(0x1AFFFFFF),
                border = BorderStroke(1.dp, if (isSelected) gold else Color(0x28FFFFFF)),
                modifier = Modifier
                    .height(28.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable {
                        if (!isSelected) {
                            val previousVersion = BibleState.selectedVersion
                            BibleState.updateSelectedVersion(abbr)
                            AnalyticsTracker.trackTranslationChanged(previousVersion, abbr)
                            scope.launch {
                                updateUserPrefsBibleVersion(abbr)
                            }
                        }
                    }
                    .testTag("top_bar_version_chip_${abbr.uppercase()}"),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(horizontal = 8.dp),
                ) {
                    Text(
                        text = version.shortChipLabel,
                        color = if (isSelected) gold else Color(0xCCFFFFFF),
                        fontSize = 11.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                    )
                    if (version.hasAudio) {
                        Box(
                            modifier = Modifier
                                .size(4.dp)
                                .clip(CircleShape)
                                .background(if (isSelected) gold else Color(0xB3FFFFFF)),
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun BottomSheetToggle(showBottomSheet: () -> Unit) {
    Icon(
        imageVector = Icons.Default.Settings,
        contentDescription = "Open Bottom Drawer",
        tint = Color.White,
        modifier = Modifier
            .padding(start = 4.dp, end = 6.dp)
            .clickable(onClick = showBottomSheet)
    )
}

@Composable
private fun AISummaryTopBar() {
    AISummaryButton(
        generateAISummary = {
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
        },
        isAISummarySuccessful = GeminiModel.isAiButtonHighlighted,
        showSummary = GeminiModel.showSummary
    )
}
