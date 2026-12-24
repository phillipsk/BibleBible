@file:OptIn(ExperimentalMaterialApi::class)

package ui.search

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.ExperimentalMaterialApi
import androidx.compose.material.Icon
import androidx.compose.material.LinearProgressIndicator
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import data.analytics.AnalyticsTracker
import data.bible.BibleState
import data.bible.BookData
import data.config.CloudSessionManager
import data.plans.ReadingPlanRepository
import data.search.BundledTopicIndex
import data.search.SearchBookHitDto
import data.search.SearchDirectReferenceDto
import data.search.SearchFilterTab
import data.search.SearchMasonryCardDto
import data.search.SearchRepository
import data.search.SearchResultUiState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ui.BibleTheme

private val GoldAccent = Color(0xFFFBD38D)
private val DeepNavy = Color(0xFF17293D)

private fun parseAccentColor(hex: String?, fallback: Color = Color(0xFF24426B)): Color {
    val clean = hex?.trim()?.removePrefix("#") ?: return fallback
    if (clean.length != 6) return fallback
    val rgb = clean.toLongOrNull(16) ?: return fallback
    return Color((0xFF000000L or rgb).toInt())
}

@Composable
internal fun InlineElasticSearchBox(
    query: String,
    isFocused: Boolean,
    onQueryChange: (String) -> Unit,
    onFocusChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = BibleTheme.colors
    val goldAccent = colors.gold
    val focusManager = LocalFocusManager.current
    val active = isFocused || query.isNotEmpty()
    val quickPrompts = remember {
        listOf("Peace", "Anxiety", "Grace", "Overwhelmed at work", "Wisdom", "John 3:16")
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colors.inputBg,
        border = BorderStroke(
            width = if (active) 1.8.dp else 1.4.dp,
            color = if (active) goldAccent else colors.goldBorder,
        ),
        elevation = if (active) 6.dp else 3.dp,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 4.dp)
            .testTag("elastic_search_box"),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 32.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = "Search Bible",
                    tint = goldAccent,
                    modifier = Modifier.size(22.dp),
                )
                Box(modifier = Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text(
                            text = "Book, verse (John 3:16), topic, or mood...",
                            color = colors.onSurfaceMuted,
                            fontSize = 15.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        textStyle = TextStyle(
                            color = colors.onSurface,
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        cursorBrush = SolidColor(goldAccent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { onFocusChanged(it.isFocused) }
                            .testTag("inline_search_input"),
                    )
                }
                if (query.isNotEmpty()) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(colors.chipBgStrong)
                            .clickable { onQueryChange("") }
                            .testTag("inline_search_clear_btn"),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Clear search",
                            tint = goldAccent,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
                if (active) {
                    Text(
                        text = "Done",
                        color = goldAccent,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                onFocusChanged(false)
                                focusManager.clearFocus()
                            }
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                            .testTag("inline_search_done_btn"),
                    )
                }
            }

            if (CloudSessionManager.searchQuickPromptsEnabled && isFocused && query.isBlank()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                ) {
                    quickPrompts.forEach { label ->
                        Surface(
                            onClick = { onQueryChange(label) },
                            shape = RoundedCornerShape(50),
                            color = colors.goldSoft,
                            border = BorderStroke(1.dp, colors.goldBorder),
                            elevation = 0.dp,
                        ) {
                            Text(
                                text = label,
                                color = goldAccent,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun InlineElasticSearchResults(
    query: String,
    onSelectBook: (BookData) -> Unit,
    onJumpToReference: (bookId: String, bookNumber: Int, bookName: String, chapter: Int, verseStart: Int, verseEnd: Int, source: String) -> Unit,
    onOpenPlan: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var activeFilter by remember { mutableStateOf(SearchFilterTab.ALL) }
    var searchState by remember { mutableStateOf(SearchResultUiState()) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(
        query,
        BibleState.selectedVersion,
        CloudSessionManager.onDeviceAiEnabled,
        CloudSessionManager.cloudSearchAiFallbackEnabled,
        CloudSessionManager.searchMasonryTopicsEnabled,
    ) {
        val clean = query.trim()
        if (clean.isEmpty()) {
            searchState = SearchResultUiState()
            return@LaunchedEffect
        }

        val immediate = SearchRepository.searchImmediateLocal(
            query = clean,
            availableBooks = BibleState.uiBooks.data.orEmpty(),
            includeMasonry = CloudSessionManager.searchMasonryTopicsEnabled,
        )
        searchState = immediate.copy(isLoadingCloud = CloudSessionManager.isGatewayConfigured)

        delay(160L)
        val enriched = SearchRepository.searchEnriched(
            query = clean,
            versionId = BibleState.selectedVersion,
            availableBooks = BibleState.uiBooks.data.orEmpty(),
        )
        searchState = enriched
    }

    val clean = query.trim()
    val showBooks = activeFilter == SearchFilterTab.ALL || activeFilter == SearchFilterTab.BOOKS
    val showVerses = activeFilter == SearchFilterTab.ALL || activeFilter == SearchFilterTab.VERSES
    val showTopics = (activeFilter == SearchFilterTab.ALL || activeFilter == SearchFilterTab.TOPICS || activeFilter == SearchFilterTab.VERSES) &&
        CloudSessionManager.searchMasonryTopicsEnabled

    val colors = BibleTheme.colors
    val goldAccent = colors.gold
    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("inline_search_results"),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
        ) {
            SearchFilterTab.entries.forEach { tab ->
                val selected = activeFilter == tab
                Surface(
                    onClick = { activeFilter = tab },
                    shape = RoundedCornerShape(50),
                    color = if (selected) goldAccent else colors.chipBg,
                    border = if (selected) null else BorderStroke(1.dp, colors.goldBorder),
                    elevation = 0.dp,
                    modifier = Modifier.testTag("spotlight_filter_${tab.name.lowercase()}"),
                ) {
                    Text(
                        text = tab.label,
                        color = if (selected) colors.onAccent else colors.onSurfaceSoft,
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    )
                }
            }
        }

        if (searchState.isLoadingCloud) {
            LinearProgressIndicator(
                color = goldAccent,
                backgroundColor = colors.goldTrack,
                modifier = Modifier.fillMaxWidth().height(2.dp),
            )
        }

        if (showBooks && searchState.books.isNotEmpty()) {
            PinnedHorizontalBookStrip(
                books = searchState.books,
                isFiltered = clean.isNotEmpty(),
                onSelectBook = onSelectBook,
            )
        }

        if (CloudSessionManager.searchAiPillEnabled && searchState.mappedTopics.isNotEmpty() && showTopics) {
            SearchAiRoutingPill(
                aiSource = searchState.aiSource,
                providerLabel = searchState.aiProviderLabel,
                mappedTopics = searchState.mappedTopics,
            )
        }

        if (showVerses && searchState.directReference != null) {
            DirectReferenceJumpCard(
                ref = searchState.directReference!!,
                onClick = {
                    val r = searchState.directReference!!
                    AnalyticsTracker.track(
                        "search_direct_ref_clicked",
                        "search",
                        mapOf("reference" to r.reference),
                    )
                    onJumpToReference(
                        r.bookId,
                        r.bookNumber,
                        r.bookName,
                        r.chapter,
                        r.verseStart,
                        r.verseEnd,
                        "search_direct_ref",
                    )
                },
            )
        }

        if (showTopics && searchState.masonryCards.isNotEmpty()) {
            val filteredCards = when (activeFilter) {
                SearchFilterTab.VERSES -> searchState.masonryCards.filter { it.kind == "verse" || it.reference.isNotBlank() }
                else -> searchState.masonryCards
            }
            if (filteredCards.isNotEmpty()) {
                StaggeredMasonryWall(
                    heading = "Topics & Passages",
                    cards = filteredCards,
                    onCardClick = { card ->
                        AnalyticsTracker.track(
                            "search_masonry_card_clicked",
                            "search",
                            mapOf("id" to card.id, "ref" to card.reference),
                        )
                        if (card.size == "wide" && !card.planId.isNullOrBlank() && CloudSessionManager.readingPlansEnabled) {
                            scope.launch { ReadingPlanRepository.selectActivePlan(card.planId) }
                            onOpenPlan(card.planId)
                        } else {
                            onJumpToReference(
                                card.bookId,
                                card.bookNumber,
                                card.reference.substringBeforeLast(" ").ifBlank { card.bookId },
                                card.chapter,
                                card.verseStart,
                                card.verseEnd,
                                "search_masonry",
                            )
                        }
                    },
                )
            }
        }

        val hasAnyResults = (showVerses && searchState.directReference != null) ||
            (showBooks && searchState.books.isNotEmpty()) ||
            (showTopics && searchState.masonryCards.isNotEmpty())

        if (!hasAnyResults && !searchState.isLoadingCloud) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = colors.chipBg,
                border = BorderStroke(1.dp, colors.goldBorder),
                modifier = Modifier.fillMaxWidth().testTag("search_empty_results"),
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(18.dp),
                ) {
                    Text(
                        text = "No exact matches yet for \"$clean\"",
                        color = colors.onSurface,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Try a book name (John, Psalms), a topic (Peace, Grace, Wisdom), or a verse reference (Philippians 4:6).",
                        color = colors.onSurfaceMuted,
                        fontSize = 12.5.sp,
                    )
                }
            }
        }
    }
}

@Composable
internal fun ElasticSearchTriggerBar(
    onActivateSearch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = BibleTheme.colors
    Surface(
        onClick = onActivateSearch,
        shape = RoundedCornerShape(18.dp),
        color = colors.inputBg,
        border = BorderStroke(1.5.dp, colors.goldBorder),
        elevation = 4.dp,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 4.dp)
            .heightIn(min = 60.dp)
            .testTag("elastic_search_trigger"),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 16.dp),
        ) {
            Icon(
                imageVector = Icons.Default.Search,
                contentDescription = "Search Bible",
                tint = colors.gold,
                modifier = Modifier.size(22.dp),
            )
            Text(
                text = "Search books, verses, topics, or how you feel...",
                color = colors.onSurfaceSoft,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
internal fun SpotlightSearchScreen(
    onBack: () -> Unit,
    onSelectBook: (BookData) -> Unit,
    onJumpToReference: (bookId: String, bookNumber: Int, bookName: String, chapter: Int, verseStart: Int, verseEnd: Int, source: String) -> Unit,
    onOpenPlan: (String) -> Unit,
    autoFocusInput: Boolean = true,
    modifier: Modifier = Modifier,
) {
    var query by remember { mutableStateOf("") }
    var activeFilter by remember { mutableStateOf(SearchFilterTab.ALL) }
    var searchState by remember { mutableStateOf(SearchResultUiState()) }
    val focusRequester = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    LaunchedEffect(autoFocusInput) {
        if (autoFocusInput) {
            runCatching { focusRequester.requestFocus() }
        }
    }

    LaunchedEffect(
        query,
        BibleState.selectedVersion,
        CloudSessionManager.onDeviceAiEnabled,
        CloudSessionManager.cloudSearchAiFallbackEnabled,
        CloudSessionManager.searchMasonryTopicsEnabled,
    ) {
        val clean = query.trim()
        if (clean.isEmpty()) {
            searchState = SearchResultUiState()
            return@LaunchedEffect
        }

        // Immediate 0 ms local pass
        val immediate = SearchRepository.searchImmediateLocal(
            query = clean,
            availableBooks = BibleState.uiBooks.data.orEmpty(),
            includeMasonry = CloudSessionManager.searchMasonryTopicsEnabled,
        )
        searchState = immediate.copy(isLoadingCloud = CloudSessionManager.isGatewayConfigured)

        // Debounced Tier 1 (On-Device AI) + Tier 2/3 (GCP Cloud Run) enrichment
        delay(160L)
        val enriched = SearchRepository.searchEnriched(
            query = clean,
            versionId = BibleState.selectedVersion,
            availableBooks = BibleState.uiBooks.data.orEmpty(),
        )
        searchState = enriched
    }

    val colors = BibleTheme.colors
    val goldAccent = colors.gold
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.screenBgAlt)
            .padding(top = statusBarTop)
            .testTag("spotlight_search_screen"),
    ) {
        // Pinned Spotlight Top Bar
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.topBarBg)
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Surface(
                    onClick = onBack,
                    shape = RoundedCornerShape(10.dp),
                    color = colors.goldSoft,
                    elevation = 0.dp,
                    modifier = Modifier.testTag("spotlight_back_btn"),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back to Home",
                            tint = goldAccent,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = "Back",
                            color = goldAccent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
                Text(
                    text = "Spotlight Search",
                    color = goldAccent,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "Cancel",
                    color = colors.onTopBarSoft,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clickable { onBack() }
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                )
            }

            // Gold-Rimmed Search Box
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = colors.inputBg,
                border = BorderStroke(1.5.dp, goldAccent),
                elevation = 0.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 60.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 16.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = null,
                        tint = goldAccent,
                        modifier = Modifier.size(22.dp),
                    )
                    Box(modifier = Modifier.weight(1f)) {
                        if (query.isEmpty()) {
                            Text(
                                text = "Book, verse (John 3:16), topic, or mood...",
                                color = colors.onSurfaceMuted,
                                fontSize = 16.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            textStyle = TextStyle(
                                color = colors.onSurface,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                            cursorBrush = SolidColor(goldAccent),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(focusRequester)
                                .testTag("spotlight_search_input"),
                        )
                    }
                    if (query.isNotEmpty()) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(colors.chipBgStrong)
                                .clickable { query = "" }
                                .testTag("spotlight_clear_btn"),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Clear search",
                                tint = goldAccent,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                }
            }

            // Sample C Filter Tabs
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
            ) {
                SearchFilterTab.entries.forEach { tab ->
                    val selected = activeFilter == tab
                    Surface(
                        onClick = { activeFilter = tab },
                        shape = RoundedCornerShape(50),
                        color = if (selected) goldAccent else colors.chipBg,
                        border = if (selected) null else BorderStroke(1.dp, colors.goldBorder),
                        elevation = 0.dp,
                        modifier = Modifier.testTag("spotlight_filter_${tab.name.lowercase()}"),
                    ) {
                        Text(
                            text = tab.label,
                            color = if (selected) colors.onAccent else colors.onTopBarSoft,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        }

        if (searchState.isLoadingCloud) {
            LinearProgressIndicator(
                color = goldAccent,
                backgroundColor = colors.goldTrack,
                modifier = Modifier.fillMaxWidth().height(2.dp),
            )
        }

        val showPinnedStrip = activeFilter == SearchFilterTab.ALL || activeFilter == SearchFilterTab.BOOKS
        val availableBookHits = remember(BibleState.uiBooks.data) {
            BundledTopicIndex.allBookHits(BibleState.uiBooks.data.orEmpty())
        }
        val stripBooks = if (query.trim().isEmpty()) {
            availableBookHits
        } else {
            searchState.books
        }
        if (showPinnedStrip && stripBooks.isNotEmpty()) {
            PinnedHorizontalBookStrip(
                books = stripBooks,
                isFiltered = query.trim().isNotEmpty(),
                onSelectBook = onSelectBook,
            )
        }

        // Scrollable 2-Column Staggered Masonry Wall Area
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 20.dp + navBarBottom),
        ) {
            if (query.trim().isEmpty()) {
                if (CloudSessionManager.searchQuickPromptsEnabled) {
                    SpotlightEmptySuggestions(
                        onPickQuery = { picked -> query = picked },
                    )
                }
                if (CloudSessionManager.searchMasonryTopicsEnabled) {
                    val starterCards = remember { BundledTopicIndex.featuredStarterCards() }
                    StaggeredMasonryWall(
                        heading = "Explore by Topic or Mood",
                        cards = starterCards,
                        onCardClick = { card ->
                            AnalyticsTracker.track(
                                "search_masonry_card_clicked",
                                "search",
                                mapOf("id" to card.id, "ref" to card.reference),
                            )
                            if (card.size == "wide" && !card.planId.isNullOrBlank() && CloudSessionManager.readingPlansEnabled) {
                                scope.launch { ReadingPlanRepository.selectActivePlan(card.planId) }
                                onOpenPlan(card.planId)
                            } else {
                                onJumpToReference(
                                    card.bookId,
                                    card.bookNumber,
                                    card.reference.substringBeforeLast(" ").ifBlank { card.bookId },
                                    card.chapter,
                                    card.verseStart,
                                    card.verseEnd,
                                    "search_masonry_starter",
                                )
                            }
                        },
                    )
                }
            } else {
                val showVerses = activeFilter == SearchFilterTab.ALL || activeFilter == SearchFilterTab.VERSES
                val showTopics = (activeFilter == SearchFilterTab.ALL || activeFilter == SearchFilterTab.TOPICS || activeFilter == SearchFilterTab.VERSES) &&
                    CloudSessionManager.searchMasonryTopicsEnabled

                if (CloudSessionManager.searchAiPillEnabled && searchState.mappedTopics.isNotEmpty() && showTopics) {
                    SearchAiRoutingPill(
                        aiSource = searchState.aiSource,
                        providerLabel = searchState.aiProviderLabel,
                        mappedTopics = searchState.mappedTopics,
                    )
                }

                if (showVerses && searchState.directReference != null) {
                    DirectReferenceJumpCard(
                        ref = searchState.directReference!!,
                        onClick = {
                            val r = searchState.directReference!!
                            AnalyticsTracker.track(
                                "search_direct_ref_clicked",
                                "search",
                                mapOf("reference" to r.reference),
                            )
                            onJumpToReference(
                                r.bookId,
                                r.bookNumber,
                                r.bookName,
                                r.chapter,
                                r.verseStart,
                                r.verseEnd,
                                "search_direct_ref",
                            )
                        },
                    )
                }

                if (showTopics && searchState.masonryCards.isNotEmpty()) {
                    val filteredCards = when (activeFilter) {
                        SearchFilterTab.VERSES -> searchState.masonryCards.filter { it.kind == "verse" || it.reference.isNotBlank() }
                        else -> searchState.masonryCards
                    }
                    if (filteredCards.isNotEmpty()) {
                        StaggeredMasonryWall(
                            heading = "Topics & Passages",
                            cards = filteredCards,
                            onCardClick = { card ->
                                AnalyticsTracker.track(
                                    "search_masonry_card_clicked",
                                    "search",
                                    mapOf("id" to card.id, "ref" to card.reference),
                                )
                                if (card.size == "wide" && !card.planId.isNullOrBlank() && CloudSessionManager.readingPlansEnabled) {
                                    scope.launch { ReadingPlanRepository.selectActivePlan(card.planId) }
                                    onOpenPlan(card.planId)
                                } else {
                                    onJumpToReference(
                                        card.bookId,
                                        card.bookNumber,
                                        card.reference.substringBeforeLast(" ").ifBlank { card.bookId },
                                        card.chapter,
                                        card.verseStart,
                                        card.verseEnd,
                                        "search_masonry",
                                    )
                                }
                            },
                        )
                    }
                }

                val hasAnyResults = (showVerses && searchState.directReference != null) ||
                    (showPinnedStrip && stripBooks.isNotEmpty()) ||
                    (showTopics && searchState.masonryCards.isNotEmpty())

                if (!hasAnyResults && !searchState.isLoadingCloud) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = colors.chipBg,
                        border = BorderStroke(1.dp, colors.goldBorder),
                        modifier = Modifier.fillMaxWidth().testTag("search_empty_results"),
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(18.dp),
                        ) {
                            Text(
                                text = "No exact matches yet for \"${query.trim()}\"",
                                color = colors.onSurface,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "Try a book name (John, Psalms), a topic (Peace, Grace, Wisdom), or a verse reference (Philippians 4:6).",
                                color = colors.onSurfaceMuted,
                                fontSize = 12.5.sp,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PinnedHorizontalBookStrip(
    books: List<SearchBookHitDto>,
    isFiltered: Boolean,
    onSelectBook: (BookData) -> Unit,
) {
    val colors = BibleTheme.colors
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.paneHeaderBg)
            .padding(top = 10.dp, bottom = 12.dp)
            .testTag("search_pinned_book_strip"),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp),
        ) {
            Text(
                text = if (isFiltered) "Books Matching Query" else "Books of the Bible",
                color = colors.gold,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "${books.size} ${if (books.size == 1) "book" else "books"}",
                color = colors.onSurfaceMuted,
                fontSize = 11.5.sp,
            )
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            items(books, key = { it.bookId }) { hit ->
                val rawColor = BibleState.getBibleBookColor(hit.bookNumber)
                val solid = rawColor.compositeOver(Color(0xFF1A2838))
                Surface(
                    onClick = {
                        val resolved = BibleState.resolveBookData(
                            bookId = hit.bookId,
                            bookNumber = hit.bookNumber,
                            fallbackName = hit.bookName,
                            minChapters = hit.chapters,
                        )
                        AnalyticsTracker.trackBookSelected(
                            bookId = resolved.bookId,
                            bookName = resolved.name ?: hit.bookName,
                            source = "spotlight_search_strip",
                        )
                        onSelectBook(resolved)
                    },
                    shape = RoundedCornerShape(12.dp),
                    color = solid,
                    border = BorderStroke(1.dp, Color(0x40FFFFFF)),
                    elevation = 2.dp,
                    modifier = Modifier.testTag("search_book_tile_${hit.bookId}"),
                ) {
                    Text(
                        text = hit.bookName,
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SpotlightEmptySuggestions(
    onPickQuery: (String) -> Unit,
) {
    val quickPrompts = listOf(
        "Peace",
        "Anxiety",
        "Grace",
        "Overwhelmed at work",
        "Wisdom",
        "Forgiveness",
        "John 3:16",
        "Psalms",
    )
    val colors = BibleTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = "Try searching by book, reference, topic, or mood",
            color = colors.gold,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Bold,
        )
        quickPrompts.chunked(3).forEach { rowChips ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                rowChips.forEach { label ->
                    Surface(
                        onClick = { onPickQuery(label) },
                        shape = RoundedCornerShape(50),
                        color = colors.goldSoft,
                        border = BorderStroke(1.dp, colors.goldBorder),
                        elevation = 0.dp,
                    ) {
                        Text(
                            text = label,
                            color = colors.gold,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchAiRoutingPill(
    aiSource: String,
    providerLabel: String,
    mappedTopics: List<String>,
) {
    val colors = BibleTheme.colors
    val isOnDevice = aiSource == "on_device"
    val isCloudAi = aiSource == "cloud_gemini"
    val pillColor = if (isOnDevice) colors.mintBgSubtle else colors.goldSoft
    val borderColor = if (isOnDevice) colors.mintBorder else colors.goldBorder
    val textColor = if (isOnDevice) colors.mint else colors.gold
    val prefix = when {
        isOnDevice -> providerLabel.ifBlank { "On-Device AI" }
        isCloudAi -> "Cloud Run AI"
        else -> "Topic Match"
    }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = pillColor,
        border = BorderStroke(1.dp, borderColor),
        elevation = 0.dp,
        modifier = Modifier.fillMaxWidth().testTag("search_ai_routing_pill"),
    ) {
        Text(
            text = "$prefix · Mapped to ${mappedTopics.joinToString(", ")}",
            color = textColor,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun DirectReferenceJumpCard(
    ref: SearchDirectReferenceDto,
    onClick: () -> Unit,
) {
    val colors = BibleTheme.colors
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = colors.votdBrushStart,
        border = BorderStroke(1.5.dp, colors.gold),
        elevation = 4.dp,
        modifier = Modifier.fillMaxWidth().testTag("search_direct_ref_card"),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .background(Brush.horizontalGradient(listOf(colors.votdBrushStart, colors.votdBrushEnd)))
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.weight(1f)) {
                Text(
                    text = "DIRECT SCRIPTURE JUMP",
                    color = colors.gold,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp,
                )
                Text(
                    text = ref.reference,
                    color = colors.onSurface,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = ref.excerpt.ifBlank {
                        "Open in ${BibleState.selectedVersion} and center on this passage"
                    },
                    color = colors.onSurfaceSoft,
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = "Open passage",
                tint = colors.gold,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun StaggeredMasonryWall(
    heading: String,
    cards: List<SearchMasonryCardDto>,
    onCardClick: (SearchMasonryCardDto) -> Unit,
) {
    val wideCard = cards.firstOrNull { it.size == "wide" }
    val masonryPool = cards.filter { it !== wideCard }
    val leftColumn = masonryPool.filterIndexed { idx, _ -> idx % 2 == 0 }
    val rightColumn = masonryPool.filterIndexed { idx, _ -> idx % 2 == 1 }

    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth().testTag("search_masonry_wall"),
    ) {
        Text(
            text = heading,
            color = BibleTheme.colors.gold,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Bold,
        )

        if (masonryPool.isNotEmpty()) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    leftColumn.forEachIndexed { localIdx, card ->
                        MasonryTopicCard(
                            card = card,
                            isTall = localIdx % 2 == 0,
                            onClick = { onCardClick(card) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    rightColumn.forEachIndexed { localIdx, card ->
                        MasonryTopicCard(
                            card = card,
                            isTall = localIdx % 2 == 1,
                            onClick = { onCardClick(card) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }

        if (wideCard != null) {
            MasonryTopicCard(
                card = wideCard,
                isTall = false,
                onClick = { onCardClick(wideCard) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun MasonryTopicCard(
    card: SearchMasonryCardDto,
    isTall: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val baseColor = parseAccentColor(card.accentHex)
    val topColor = baseColor.copy(alpha = 0.96f).compositeOver(Color(0xFF1A293B))
    val bottomColor = lerp(topColor, Color(0xFF0E1B2A), 0.34f)
    val brush = Brush.verticalGradient(
        colors = listOf(topColor, bottomColor),
    )

    val minCardHeight = when {
        card.size == "wide" -> 92.dp
        isTall -> 168.dp
        else -> 104.dp
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = topColor,
        border = BorderStroke(
            width = if (card.size == "wide") 1.2.dp else 1.dp,
            color = if (card.size == "wide") GoldAccent else Color(0x52FBD38D),
        ),
        elevation = 3.dp,
        modifier = modifier
            .heightIn(min = minCardHeight)
            .testTag("masonry_card_${card.id}"),
    ) {
        Column(
            verticalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .background(brush)
                .padding(horizontal = 14.dp, vertical = if (isTall) 15.dp else 12.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = card.tag.uppercase(),
                    color = GoldAccent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.6.sp,
                )
                Text(
                    text = card.title,
                    color = Color.White,
                    fontSize = if (isTall) 14.5.sp else 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (card.excerpt.isNotBlank()) {
                    Text(
                        text = card.excerpt,
                        color = Color(0xFFE2E8F0),
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        maxLines = if (isTall) 4 else 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            ) {
                Text(
                    text = if (card.size == "wide" && !card.planId.isNullOrBlank()) "Open Plan" else card.reference,
                    color = GoldAccent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = GoldAccent,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}
