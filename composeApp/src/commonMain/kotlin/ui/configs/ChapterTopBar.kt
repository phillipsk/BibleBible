package ui.configs

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import data.GeminiModel
import data.analytics.AnalyticsTracker
import data.appPrefs.updateUserPrefsBibleVersion
import data.bible.BibleState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.launch

@Composable
internal fun ChapterTopBar(
    showHomePage: Boolean,
    onBackClick: () -> Unit,
    @Suppress("UNUSED_PARAMETER") onHomeEmblemClick: () -> Unit = BibleState.onHomeClick,
    showBottomSheet: () -> Unit,
) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val railMaxWidth = when {
            maxWidth < 360.dp -> 96.dp
            maxWidth < 420.dp -> 124.dp
            else -> 168.dp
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
                    TopBarVersionRail(maxWidth = railMaxWidth)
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
        contentPadding = PaddingValues(horizontal = 8.dp),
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
                        0.08f to Color.Black,
                        0.92f to Color.Black,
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
                    modifier = Modifier.padding(horizontal = 9.dp),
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
