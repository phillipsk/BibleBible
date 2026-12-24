package ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Card
import androidx.compose.material.ExperimentalMaterialApi
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.material.pullrefresh.PullRefreshIndicator
import androidx.compose.material.pullrefresh.pullRefresh
import androidx.compose.material.pullrefresh.rememberPullRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import data.GeminiModel
import data.analytics.AnalyticsTracker
import data.bible.BibleState
import data.config.CloudSessionManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterialApi::class)
@Composable
internal fun GeminiSummary(scrollState: ScrollState, selectedFontSize: Float) {
    val summaryText = GeminiModel.geminiDataText
    val refreshScope = rememberCoroutineScope()
    var refreshing by remember { mutableStateOf(false) }
    var lastNonBlankSummary by remember(BibleState.bibleChapter?.bookId, BibleState.bibleChapter?.chapterId) {
        mutableStateOf(summaryText)
    }
    LaunchedEffect(summaryText) {
        if (!summaryText.isNullOrBlank()) {
            lastNonBlankSummary = summaryText
        }
    }

    fun refresh() = refreshScope.launch {
        refreshing = true
        AnalyticsTracker.trackAiSummary(
            "ai_summary_pull_refresh",
            mapOf(
                "bookName" to (BibleState.selectedBook.cleanedName ?: ""),
                "chapter" to (BibleState.bibleChapter?.chapterId?.toString() ?: ""),
            ),
        )
        try {
            GeminiModel.generateAISummary(pullToRefresh = true)
            withContext(Dispatchers.Main) {
                if (!GeminiModel.geminiDataText.isNullOrBlank()) {
                    scrollState.scrollTo(0)
                } else {
                    val errorMsg = GeminiModel.errorMessage ?: "Gemini returned no summary. Please try again."
                    BibleState.updateErrorSnackBar(errorMsg)
                    GeminiModel.cancelPendingSummary(preserveShowSummary = false)
                }
            }
        } finally {
            refreshing = false
        }
    }

    val state = rememberPullRefreshState(refreshing, { refresh() })

    val colors = BibleTheme.colors
    val cardBrush = Brush.verticalGradient(
        colors = listOf(
            colors.aiCardStart,
            colors.aiCardMid,
            colors.aiCardEnd,
        )
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pullRefresh(state)
    ) {
        val visibleSummaryText = summaryText ?: lastNonBlankSummary.takeIf { refreshing }
        if (visibleSummaryText.isNullOrBlank() || (!refreshing && GeminiModel.isLoading)) {
            AiSummaryLoadingView()
        } else {
            val blocks = remember(visibleSummaryText) { parseMarkdownSummaryBlocks(visibleSummaryText) }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .navigationBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 14.dp),
            ) {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, colors.goldBorder),
                    backgroundColor = colors.aiCardStart,
                    elevation = 4.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    val activeMeta = BibleState.activeVersionMetadata()
                    val versionAllowed = BibleState.isActiveVersionAiTextAllowed()
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(cardBrush)
                            .padding(horizontal = 20.dp, vertical = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = colors.goldSoft,
                                elevation = 0.dp,
                            ) {
                                Text(
                                    text = "AI Chapter Summary",
                                    color = colors.gold,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 0.6.sp,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                            }
                            val chapterNum = BibleState.bibleChapter?.chapterId
                            val bookName = BibleState.selectedBook.cleanedName.orEmpty()
                            if (bookName.isNotBlank() && chapterNum != null) {
                                val versionLabel = BibleState.selectedVersion.trim().uppercase()
                                val refLabel = if (versionAllowed && versionLabel.isNotBlank()) {
                                    "$bookName $chapterNum · $versionLabel"
                                } else {
                                    "$bookName $chapterNum"
                                }
                                Text(
                                    text = refLabel,
                                    color = colors.onSurfaceMuted,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(2.dp))

                        blocks.forEach { block ->
                            when (block) {
                                is SummaryBlock.Heading -> {
                                    Text(
                                        text = formatInlineMarkdown(block.text, colors.onSurface, colors.onSurfaceSoft),
                                        color = colors.gold,
                                        fontSize = (selectedFontSize * 1.05f).coerceIn(17f, 26f).sp,
                                        fontWeight = FontWeight.Bold,
                                        lineHeight = (selectedFontSize * 1.4f).sp,
                                        modifier = Modifier.padding(top = 6.dp),
                                    )
                                }
                                is SummaryBlock.Bullet -> {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.Top,
                                        modifier = Modifier.padding(start = 4.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .padding(top = (selectedFontSize * 0.45f).dp)
                                                .size(6.dp)
                                                .clip(CircleShape)
                                                .background(colors.gold)
                                        )
                                        Text(
                                            text = formatInlineMarkdown(block.text, colors.onSurface, colors.onSurfaceSoft),
                                            color = colors.onBackground,
                                            fontSize = selectedFontSize.sp,
                                            lineHeight = (selectedFontSize * 1.48f).sp,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                                is SummaryBlock.Paragraph -> {
                                    Text(
                                        text = formatInlineMarkdown(block.text, colors.onSurface, colors.onSurfaceSoft),
                                        color = colors.onBackground,
                                        fontSize = selectedFontSize.sp,
                                        lineHeight = (selectedFontSize * 1.5f).sp,
                                    )
                                }
                            }
                        }

                        Column(
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp)
                                .testTag("ai_summary_attribution_footer"),
                        ) {
                            Text(
                                text = "AI-generated study aid. Verify against Scripture.",
                                color = colors.onSurfaceMuted,
                                fontSize = 11.sp,
                                lineHeight = 15.sp,
                            )
                            val licensedCopyright = activeMeta?.copyright?.trim().orEmpty()
                            if (
                                CloudSessionManager.licenseAttributionNoticesEnabled &&
                                activeMeta?.isLicensed == true &&
                                versionAllowed &&
                                licensedCopyright.isNotEmpty()
                            ) {
                                Text(
                                    text = licensedCopyright,
                                    color = colors.onSurfaceMuted,
                                    fontSize = 10.5.sp,
                                    lineHeight = 14.sp,
                                )
                            }
                        }
                    }
                }
            }
        }
        PullRefreshIndicator(
            refreshing = refreshing,
            state = state,
            contentColor = colors.gold,
            backgroundColor = colors.cardBgElevated,
            modifier = Modifier.align(Alignment.TopCenter),
        )
    }
}

internal sealed interface SummaryBlock {
    data class Heading(val text: String) : SummaryBlock
    data class Bullet(val text: String) : SummaryBlock
    data class Paragraph(val text: String) : SummaryBlock
}

private val HORIZONTAL_RULE_REGEX = Regex("^\\s*([-*_])(?:\\s*\\1){2,}\\s*$")
private val PUNCT_DASH_SEPARATOR_REGEX = Regex("([,:;!?])\\s*(?:—|-{2,})\\s*")
private val LEADING_DASH_REGEX = Regex("^\\s*(?:—|-{2,})\\s*")
private val TRAILING_DASH_REGEX = Regex("\\s*(?:—|-{2,})\\s*$")
private val DASH_SEPARATOR_REGEX = Regex("\\s*(?:—|-{2,})\\s*")

private fun sanitizeSummaryLine(line: String): String =
    line
        .replace(PUNCT_DASH_SEPARATOR_REGEX, "$1 ")
        .replace(LEADING_DASH_REGEX, "")
        .replace(TRAILING_DASH_REGEX, "")
        .replace(DASH_SEPARATOR_REGEX, ", ")
        .replace(Regex(",\\s*,+"), ",")
        .trim()

internal fun parseMarkdownSummaryBlocks(raw: String): List<SummaryBlock> {
    val result = mutableListOf<SummaryBlock>()
    val lines = raw.replace("\r\n", "\n").split("\n")
    for (line in lines) {
        val trimmed = line.trim()
        if (trimmed.isEmpty() || HORIZONTAL_RULE_REGEX.matches(trimmed)) continue
        when {
            trimmed.startsWith("#") -> {
                val heading = sanitizeSummaryLine(trimmed.trimStart('#').trim())
                if (heading.isNotEmpty()) result.add(SummaryBlock.Heading(heading))
            }
            trimmed.startsWith("* ") || trimmed.startsWith("- ") || trimmed.startsWith("• ") -> {
                val bullet = sanitizeSummaryLine(trimmed.drop(2).trim())
                if (bullet.isNotEmpty()) result.add(SummaryBlock.Bullet(bullet))
            }
            trimmed.startsWith("**") && trimmed.endsWith("**") && trimmed.length > 4 &&
                !trimmed.drop(2).dropLast(2).contains("**") -> {
                val heading = sanitizeSummaryLine(trimmed.drop(2).dropLast(2).trim())
                if (heading.isNotEmpty()) result.add(SummaryBlock.Heading(heading))
            }
            else -> {
                val paragraph = sanitizeSummaryLine(trimmed)
                if (paragraph.isNotEmpty()) result.add(SummaryBlock.Paragraph(paragraph))
            }
        }
    }
    return result
}

private fun formatInlineMarkdown(
    text: String,
    boldColor: Color,
    italicColor: Color,
): AnnotatedString = buildAnnotatedString {
    var i = 0
    while (i < text.length) {
        if (i + 1 < text.length && text[i] == '*' && text[i + 1] == '*') {
            val end = text.indexOf("**", startIndex = i + 2)
            if (end > i + 2) {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = boldColor)) {
                    append(text.substring(i + 2, end))
                }
                i = end + 2
                continue
            }
        }
        if (text[i] == '*') {
            val end = text.indexOf('*', startIndex = i + 1)
            if (end > i + 1) {
                withStyle(SpanStyle(fontStyle = FontStyle.Italic, color = italicColor)) {
                    append(text.substring(i + 1, end))
                }
                i = end + 1
                continue
            }
        }
        append(text[i])
        i++
    }
}
