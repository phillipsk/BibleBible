package ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.BottomSheetValue
import androidx.compose.material.ExperimentalMaterialApi
import androidx.compose.material.rememberBottomSheetScaffoldState
import androidx.compose.material.rememberBottomSheetState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import data.appPrefs.ReadingSession
import data.bible.BibleBooksResponse
import data.bible.BibleChapter
import data.bible.BibleChapterUIState
import data.bible.BibleState
import data.bible.BibleVersions
import data.bible.BookData
import data.bible.Chapter
import data.bible.DailyVerse
import data.bible.DailyVerseData
import data.bible.DailyVerseRepository
import data.bible.ReadingHistoryUIState
import data.bible.json.BUNDLED_BIBLE_BOOKS_JSON
import data.config.CloudFeatureFlagsDto
import data.config.CloudRuntimeConfigDto
import data.config.CloudSessionManager
import email.kevinphillips.biblebible.db.SelectReadingHistory
import kotlin.math.abs
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import ui.configs.ChapterTopBar
import ui.configs.DRAWER_AUTO_DISMISS_MS

@OptIn(ExperimentalTestApi::class, ExperimentalMaterialApi::class)
class ReaderPolishAndDeepLinkUiTest {

    @AfterTest
    fun tearDown() {
        CloudSessionManager.resetForTesting()
        BibleState.sortAZ = false
        BibleState.showHomePage = true
        BibleState.clearPendingTargetVerse()
        BibleState.clearHighlightedVerse()
    }

    @Test
    fun deepLinkCentersTargetVerseAndUsesGoldTextWithoutBackgroundFill() = runComposeUiTest {
        val books = Json.decodeFromString<BibleBooksResponse>(BUNDLED_BIBLE_BOOKS_JSON)
        BibleState.updateBooks(books)
        val psalms = books.data!!.first { it.bookId == "PSA" }
        BibleState.updateSelectedBook(psalms)

        val chapterText = (1..40).joinToString(" ") { v ->
            "[$v] Blessed are the undefiled in the way, who walk in the law of the Lord verse $v."
        }
        val chapter = BibleChapterUIState(
            bookId = 19,
            chapterId = 119,
            text = chapterText,
            version = "KJV",
        )
        BibleState.focusScriptureVerse(bookId = "PSA", chapter = 119, verseStart = 20, verseEnd = 20)

        lateinit var scrollState: ScrollState
        lateinit var readingState: ScriptureReadingState
        setContent {
            BibleBibleTheme {
                scrollState = rememberScrollState()
                readingState = rememberScriptureReadingState()
                Box(modifier = Modifier.size(360.dp, 400.dp)) {
                    BibleScriptures(
                        chapters = chapter,
                        scrollState = scrollState,
                        selectedFontSize = 20f,
                        onFontSizeChanged = {},
                        readingState = readingState,
                    )
                }
            }
        }

        mainClock.advanceTimeBy(120)
        waitForIdle()

        runOnIdle {
            assertNull(BibleState.pendingTargetVerse)
            val layout = requireNotNull(readingState.layout)
            val verseStartIdx = chapterText.indexOf("[20]")
            val line = layout.getLineForOffset(verseStartIdx)
            val verseScreenMidY = (layout.getLineTop(line) + layout.getLineBottom(line)) / 2f +
                readingState.contentInset - scrollState.value
            val viewportMidY = layout.size.height.coerceAtLeast(1)
            // Viewport box is 400dp tall at 1f density on Skiko (~400px)
            assertTrue(scrollState.value > 0, "Should scroll down to verse 20")
            assertTrue(abs(verseScreenMidY - 200f) < 60f, "Expected verse 20 near center (~200px), got $verseScreenMidY (viewport=${viewportMidY})")
        }

        val textNode = onNodeWithTag("ScriptureText").fetchSemanticsNode()
        val annotated = textNode.config[SemanticsProperties.Text].first()
        val goldSpans = annotated.spanStyles.filter { it.item.color == Color(0xFFFBD38D) }
        assertTrue(goldSpans.isNotEmpty(), "Expected gold text SpanStyle on deep-linked verse")
        assertTrue(
            goldSpans.all { it.item.background == Color.Unspecified },
            "Gold verse highlight must not apply a background box fill"
        )
    }

    @Test
    fun chapterTopBarShowsFullBookNameAndRemovesBibleBibleCenterMarketing() = runComposeUiTest {
        val chronBook = BookData(
            id = "2CH",
            name = "2 Chronicles",
            abbreviation = "2CH",
            chapters = listOf(
                Chapter(bookId = "2CH.intro"),
                Chapter(bookId = "2CH.1", number = "1", position = 1),
            ),
        )
        BibleState.updateSelectedBook(chronBook)

        setContent {
            BibleBibleTheme {
                ChapterTopBar(
                    showHomePage = false,
                    onBackClick = {},
                    showBottomSheet = {},
                )
            }
        }

        onNodeWithText("2 Chronicles").assertIsDisplayed()
        onNodeWithText("2 Chron").assertDoesNotExist()
        onNodeWithTag("chapter_top_bar_emblem").assertDoesNotExist()
        onNodeWithText("BibleBible").assertDoesNotExist()
    }

    @Test
    fun bookGridSectionSpacersFollowOtNtOrderAndFeatureFlag() = runComposeUiTest {
        val books = Json.decodeFromString<BibleBooksResponse>(BUNDLED_BIBLE_BOOKS_JSON)
        CloudSessionManager.applyRuntimeConfig(
            CloudRuntimeConfigDto(
                features = CloudFeatureFlagsDto(bookSectionPaddingDp = 12)
            )
        )
        BibleState.sortAZ = false

        setContent {
            BibleBibleTheme {
                Box(modifier = Modifier.size(412.dp, 915.dp)) {
                    BibleBookList(bookData = books.data)
                }
            }
        }

        waitForIdle()
        onNodeWithTag("book_section_spacer_0").assertExists()

        runOnIdle { BibleState.sortAZ = true }
        waitForIdle()
        onNodeWithTag("book_section_spacer_0").assertDoesNotExist()
    }

    @Test
    fun tabletBookGridSplitsOldAndNewTestamentsBalancedThreeByThree() = runComposeUiTest {
        val books = Json.decodeFromString<BibleBooksResponse>(BUNDLED_BIBLE_BOOKS_JSON)
        CloudSessionManager.applyRuntimeConfig(
            CloudRuntimeConfigDto(
                features = CloudFeatureFlagsDto(
                    bookSectionPaddingDp = 12,
                    bookGridTabletLayout = "split_testaments",
                )
            )
        )
        BibleState.sortAZ = false

        setContent {
            BibleBibleTheme {
                Box(modifier = Modifier.size(1200.dp, 860.dp)) {
                    BibleBookList(bookData = books.data)
                }
            }
        }

        waitForIdle()
        onNodeWithTag("tablet_split_testaments_grid").assertIsDisplayed()
        onNodeWithText("Old Testament").assertIsDisplayed()
        onNodeWithText("New Testament").assertIsDisplayed()
        onNodeWithTag("split_old_testament_spacer_0").assertExists()
    }

    @Test
    fun settingsBottomSheetHas20sTimeoutAndNavigatesOnHistoryTap() = runComposeUiTest {
        assertEquals(20_000L, DRAWER_AUTO_DISMISS_MS)
        val books = Json.decodeFromString<BibleBooksResponse>(BUNDLED_BIBLE_BOOKS_JSON)
        BibleState.updateBooks(books)
        BibleState.showHomePage = true
        BibleState.updateReadingHistory(
            listOf(SelectReadingHistory(DATE = "2026-11-23", b = "43", c = "3"))
        )

        lateinit var scaffoldState: androidx.compose.material.BottomSheetScaffoldState
        setContent {
            BibleBibleTheme {
                scaffoldState = androidx.compose.material.rememberBottomSheetScaffoldState(
                    bottomSheetState = rememberBottomSheetState(BottomSheetValue.Expanded)
                )
                Box(modifier = Modifier.size(420.dp, 680.dp)) {
                    androidx.compose.material.BottomSheetScaffold(
                        scaffoldState = scaffoldState,
                        sheetPeekHeight = 0.dp,
                        sheetContent = {
                            ui.configs.BottomSheetConfigView(
                                bibleVersionsList = BibleVersions(),
                                showAISummary = false,
                                bottomSheetState = scaffoldState.bottomSheetState,
                                autoDismissDelayMs = 0L,
                                onInitialLoad = {},
                            )
                        },
                    ) {
                        Box(modifier = Modifier.size(420.dp, 680.dp))
                    }
                }
            }
        }

        waitForIdle()
        onNodeWithTag("reading_history_item_0").assertIsDisplayed().performClick()
        mainClock.advanceTimeBy(300)
        waitForIdle()

        runOnIdle {
            assertFalse(BibleState.showHomePage)
            assertEquals("JHN", BibleState.selectedBook.bookId)
            assertEquals("JHN.3", BibleState.selectedChapter)
            assertFalse(scaffoldState.bottomSheetState.isExpanded)
        }
    }

    @Test
    fun bottomSheetConfigViewScrollsAsUnifiedContainerThroughHistory() = runComposeUiTest {
        val books = Json.decodeFromString<BibleBooksResponse>(BUNDLED_BIBLE_BOOKS_JSON)
        BibleState.updateBooks(books)
        BibleState.updateSelectedBook(books.data!!.first { it.bookId == "JHN" })
        val history = (1..10).map { ch ->
            SelectReadingHistory(DATE = "2026-12-23", b = "43", c = ch.toString())
        }
        BibleState.updateReadingHistory(history)

        lateinit var scaffoldState: androidx.compose.material.BottomSheetScaffoldState
        setContent {
            BibleBibleTheme {
                scaffoldState = androidx.compose.material.rememberBottomSheetScaffoldState(
                    bottomSheetState = rememberBottomSheetState(BottomSheetValue.Expanded)
                )
                Box(modifier = Modifier.size(420.dp, 680.dp)) {
                    androidx.compose.material.BottomSheetScaffold(
                        scaffoldState = scaffoldState,
                        sheetPeekHeight = 0.dp,
                        sheetContent = {
                            ui.configs.BottomSheetConfigView(
                                bibleVersionsList = BibleVersions(),
                                showAISummary = false,
                                bottomSheetState = scaffoldState.bottomSheetState,
                                autoDismissDelayMs = 0L,
                                onInitialLoad = {},
                            )
                        },
                    ) {
                        Box(modifier = Modifier.size(420.dp, 680.dp))
                    }
                }
            }
        }

        waitForIdle()
        onNodeWithTag("bottom_sheet_scroll_container").assertIsDisplayed()
        onNodeWithTag("bottom_sheet_scroll_container")
            .performScrollToNode(hasTestTag("reading_history_item_9"))
        waitForIdle()
        onNodeWithTag("reading_history_item_9").assertIsDisplayed()
    }

    @Test
    fun literarySerifRendersParagraphsAndRedLetterWhenEnabledAndFallsBackWithoutParagraphs() = runComposeUiTest {
        val books = Json.decodeFromString<BibleBooksResponse>(BUNDLED_BIBLE_BOOKS_JSON)
        BibleState.updateBooks(books)
        val john = books.data!!.first { it.bookId == "JHN" }
        BibleState.updateSelectedBook(john)
        CloudSessionManager.applyRuntimeConfig(
            CloudRuntimeConfigDto(
                features = CloudFeatureFlagsDto(
                    readerLayoutStyle = "literary_serif",
                    readerRedLetterEnabled = true,
                )
            )
        )

        val proseChapter = BibleChapterUIState(
            bookId = 43,
            chapterId = 3,
            version = "KJV",
            text = "[1] There was a man. [2] The same came. [3] Jesus answered, Verily I say.",
            verses = listOf(
                BibleChapter(id = "1", b = "43", c = "3", v = "1", t = "There was a man.", p = false),
                BibleChapter(id = "2", b = "43", c = "3", v = "2", t = "The same came.", p = false),
                BibleChapter(
                    id = "3",
                    b = "43",
                    c = "3",
                    v = "3",
                    t = "Jesus answered, Verily I say.",
                    p = true,
                    r = listOf(listOf(16, 29)),
                ),
            ),
        )

        setContent {
            BibleBibleTheme {
                Box(modifier = Modifier.size(380.dp, 500.dp)) {
                    BibleScriptures(
                        chapters = proseChapter,
                        scrollState = rememberScrollState(),
                        selectedFontSize = 20f,
                        onFontSizeChanged = {},
                    )
                }
            }
        }

        waitForIdle()
        val proseNode = onNodeWithTag("ScriptureText").fetchSemanticsNode()
        val proseAnnotated = proseNode.config[SemanticsProperties.Text].first()
        // Verses 1 and 2 share paragraph 1 (single space join), verse 3 starts paragraph 2 (\n\n break)
        assertTrue(proseAnnotated.text.contains("1\u00A0There was a man. 2\u00A0The same came.\n\n3\u00A0Jesus answered, Verily I say."))
        val redSpans = proseAnnotated.spanStyles.filter { it.item.color == Color(0xFFF48B8B) }
        assertEquals(1, redSpans.size)
        assertEquals("Verily I say.", proseAnnotated.text.substring(redSpans[0].start, redSpans[0].end))

        // Chapter with no paragraph markers falls back to verse-per-line cleanly
        val psalmFallback = buildScriptureContent(
            chapters = BibleChapterUIState(
                bookId = 19,
                chapterId = 23,
                version = "KJV",
                verses = listOf(
                    BibleChapter(id = "1", b = "19", c = "23", v = "1", t = "The LORD is my shepherd."),
                    BibleChapter(id = "2", b = "19", c = "23", v = "2", t = "He maketh me to lie down."),
                ),
            ),
            activeVersion = "KJV",
            selectedFontSize = 22f,
            layoutStyle = "literary_serif",
            verseGapDp = 14,
            redLetterEnabled = false,
            highlightStart = null,
            highlightEnd = null,
        )!!
        assertEquals("1\u00A0The LORD is my shepherd.\n2\u00A0He maketh me to lie down.", psalmFallback.text.text)
    }

    @Test
    fun aiLockedChapterLoadingShowsAiCardInsteadOfScriptureShimmer() = runComposeUiTest {
        mainClock.autoAdvance = false
        val deutBook = BookData(
            id = "DEU",
            name = "Deuteronomy",
            chapters = (1..3).map { ch ->
                Chapter(name = "DEU.$ch", bookId = "DEU", number = ch.toString(), position = ch)
            },
        )
        BibleState.updateSelectedBook(deutBook)

        setContent {
            BibleBibleTheme {
                Box(modifier = Modifier.size(412.dp, 860.dp)) {
                    BibleScripturesPager(
                        chapters = BibleChapterUIState(
                            bookId = 5,
                            chapterId = null,
                            chapterList = listOf(1, 2, 3),
                            version = "KJV",
                            text = null,
                        ),
                        bibleVersion = "KJV",
                        selectedBook = deutBook,
                        isAISummaryLoading = true,
                        showAISummary = true,
                        bottomSheetScaffoldState = rememberBottomSheetScaffoldState(
                            bottomSheetState = rememberBottomSheetState(BottomSheetValue.Collapsed)
                        ),
                        loadChapter = { _, _, _, _ -> },
                        initialShowGestureTutorial = true,
                        onDismissGestureTutorial = {},
                    )
                }
            }
        }

        mainClock.advanceTimeBy(120)
        onNodeWithTag("ai_summary_loading_view").assertIsDisplayed()
        onNodeWithTag("scripture_shimmer_loading").assertDoesNotExist()
        onNodeWithTag("reader_gesture_tutorial_card").assertDoesNotExist()
    }

    @Test
    fun readerGestureTutorialCardDisplaysAndDismissesOnGotItTap() = runComposeUiTest {
        val deutBook = BookData(
            id = "DEU",
            name = "Deuteronomy",
            chapters = (1..3).map { ch ->
                Chapter(name = "DEU.$ch", bookId = "DEU", number = ch.toString(), position = ch)
            },
        )
        BibleState.updateSelectedBook(deutBook)
        var dismissedCount = 0

        setContent {
            BibleBibleTheme {
                Box(modifier = Modifier.size(412.dp, 860.dp)) {
                    BibleScripturesPager(
                        chapters = BibleChapterUIState(
                            bookId = 5,
                            chapterId = 2,
                            chapterList = listOf(1, 2, 3),
                            version = "KJV",
                            text = "[1] Then we turned, and took our journey into the wilderness.",
                            verses = listOf(
                                BibleChapter(
                                    id = "1",
                                    b = "5",
                                    c = "2",
                                    v = "1",
                                    t = "Then we turned, and took our journey into the wilderness.",
                                )
                            ),
                        ),
                        bibleVersion = "KJV",
                        selectedBook = deutBook,
                        isAISummaryLoading = false,
                        showAISummary = false,
                        bottomSheetScaffoldState = rememberBottomSheetScaffoldState(
                            bottomSheetState = rememberBottomSheetState(BottomSheetValue.Collapsed)
                        ),
                        loadChapter = { _, _, _, _ -> },
                        initialShowGestureTutorial = true,
                        onDismissGestureTutorial = { dismissedCount++ },
                    )
                }
            }
        }

        waitForIdle()
        onNodeWithTag("reader_gesture_tutorial_card").assertIsDisplayed()
        onNodeWithText("Pinch to zoom").assertIsDisplayed()
        onNodeWithText("Double-tap text").assertIsDisplayed()

        onNodeWithTag("reader_tutorial_dismiss_btn")
            .assertHeightIsAtLeast(40.dp)
            .performClick()
        mainClock.advanceTimeBy(300)
        waitForIdle()

        runOnIdle { assertEquals(1, dismissedCount) }
        onNodeWithTag("reader_gesture_tutorial_card").assertDoesNotExist()
    }

    @Test
    fun readerGestureTutorialCardIsSuppressedWhenRecordingOrPlaybackBarIsActive() = runComposeUiTest {
        val deutBook = BookData(
            id = "DEU",
            name = "Deuteronomy",
            chapters = (1..3).map { ch ->
                Chapter(name = "DEU.$ch", bookId = "DEU", number = ch.toString(), position = ch)
            },
        )
        BibleState.updateSelectedBook(deutBook)

        setContent {
            BibleBibleTheme {
                Box(modifier = Modifier.size(412.dp, 860.dp)) {
                    BibleScripturesPager(
                        chapters = BibleChapterUIState(
                            bookId = 5,
                            chapterId = 2,
                            chapterList = listOf(1, 2, 3),
                            version = "KJV",
                            text = "[1] Then we turned, and took our journey into the wilderness.",
                            verses = listOf(
                                BibleChapter(
                                    id = "1",
                                    b = "5",
                                    c = "2",
                                    v = "1",
                                    t = "Then we turned, and took our journey into the wilderness.",
                                )
                            ),
                        ),
                        bibleVersion = "KJV",
                        selectedBook = deutBook,
                        isAISummaryLoading = false,
                        showAISummary = false,
                        bottomSheetScaffoldState = rememberBottomSheetScaffoldState(
                            bottomSheetState = rememberBottomSheetState(BottomSheetValue.Collapsed)
                        ),
                        loadChapter = { _, _, _, _ -> },
                        initialShowGestureTutorial = true,
                        suppressGestureTutorial = true,
                    )
                }
            }
        }

        waitForIdle()
        onNodeWithTag("reader_gesture_tutorial_card").assertDoesNotExist()
    }
    @Test
    fun firstChapterBackSwipeRevealsHomeAndCommitsOnlyAfterRelease() = runComposeUiTest {
        lateinit var backSwipe: SwipeTransition
        var backCount = 0
        setContent {
            val scope = rememberCoroutineScope()
            backSwipe = remember(scope) { SwipeTransition(scope) }
            Box(
                Modifier.size(400.dp, 400.dp)
                    .onSizeChanged { backSwipe.extent = it.width }
                    .readerRightBackSwipe(
                        canStart = { true },
                        onDrag = backSwipe::drag,
                        onFinish = { backSwipe.finish(it) { backCount++ } },
                    )
                    .testTag("reader_back_swipe"),
            )
        }

        val reader = onNodeWithTag("reader_back_swipe")
        reader.performTouchInput { swipe(center, Offset(width * 0.25f, centerY)) }
        runOnIdle { assertEquals(0, backCount) }
        reader.performTouchInput { swipe(center, Offset(width * 0.6f, centerY)) }
        runOnIdle {
            assertEquals(0, backCount)
            assertEquals(0f, backSwipe.offset)
        }
        reader.performTouchInput {
            down(Offset(width * 0.2f, centerY))
            moveTo(Offset(width * 0.65f, centerY))
        }
        runOnIdle {
            assertTrue(backSwipe.offset > 0f)
            assertEquals(0, backCount)
        }
        reader.performTouchInput { up() }
        runOnIdle { assertEquals(1, backCount) }
    }

    @Test
    fun edgeNavigationPreviewsOnTheFirstSwipeAndCancelsShortReleases() = runComposeUiTest {
        var atGridEnd = false
        var wordsOpened = 0
        var chaptersOpened = 0
        var homeOpened = 0
        lateinit var transition: SwipeTransition
        setContent {
            val scope = rememberCoroutineScope()
            transition = remember(scope) { SwipeTransition(scope) }
            Box(
                Modifier.size(400.dp, 400.dp)
                    .onSizeChanged { transition.extent = it.height }
                    .homeSwipeToWords { wordsOpened++ }
                    .verticalEdgeTurns(
                        upward = {
                            if (atGridEnd) EdgeTurn(transition, onCommit = { chaptersOpened++ }) else null
                        },
                        downward = { EdgeTurn(transition, onCommit = { homeOpened++ }) },
                    )
                    .testTag("edge_navigation_gestures"),
            )
        }
        val reader = onNodeWithTag("edge_navigation_gestures")
        reader.performTouchInput { swipe(centerRight - Offset(12f, 0f), centerLeft + Offset(12f, 0f)) }
        runOnIdle { assertEquals(1, wordsOpened) }
        reader.performTouchInput { swipe(bottomCenter - Offset(0f, 12f), topCenter + Offset(0f, 12f)) }
        runOnIdle {
            assertEquals(0, chaptersOpened)
            atGridEnd = true
        }

        reader.performTouchInput {
            down(center)
            moveTo(center - Offset(0f, height * 0.1f))
        }
        runOnIdle {
            assertTrue(transition.progress > 0f)
            assertEquals(0, chaptersOpened)
        }
        reader.performTouchInput { up() }
        runOnIdle {
            assertEquals(0f, transition.progress)
            assertEquals(0, chaptersOpened)
        }
        reader.performTouchInput { swipe(bottomCenter - Offset(0f, 12f), topCenter + Offset(0f, 12f)) }
        runOnIdle { assertEquals(1, chaptersOpened) }
        reader.performTouchInput { swipe(topCenter + Offset(0f, 12f), bottomCenter - Offset(0f, 12f)) }
        runOnIdle { assertEquals(1, homeOpened) }
    }

    @Test
    fun readerBottomSwipeLoadsTheNextChapterOnlyAfterCommit() = runComposeUiTest {
        val book = BookData(id = "JAS", name = "James")
        BibleState.updateSelectedBook(book)
        BibleState.updateSelectedChapter("JAS.1")
        val requestedChapters = mutableListOf<Int>()
        setContent {
            val scope = rememberCoroutineScope()
            val transition = remember(scope) { SwipeTransition(scope) }
            BibleBibleTheme {
                Box(Modifier.size(400.dp, 760.dp).onSizeChanged { transition.extent = it.height }) {
                    BibleScripturesPager(
                        chapters = BibleChapterUIState(
                            bookId = 59,
                            chapterId = 1,
                            chapterList = listOf(1, 2, 3, 4, 5),
                            version = "KJV",
                            text = "[1] James, a servant of God.",
                            verses = listOf(BibleChapter(id = "1", v = "1", t = "James, a servant of God.")),
                        ),
                        bibleVersion = "KJV",
                        selectedBook = book,
                        isAISummaryLoading = false,
                        showAISummary = false,
                        bottomSheetScaffoldState = rememberBottomSheetScaffoldState(
                            bottomSheetState = rememberBottomSheetState(BottomSheetValue.Collapsed)
                        ),
                        loadChapter = { _, chapter, _, _ -> requestedChapters.add(chapter) },
                        initialShowGestureTutorial = false,
                        chapterTurn = { _, _, open -> EdgeTurn(transition, onCommit = open) },
                    )
                }
            }
        }
        val pager = onNodeWithTag("reader_chapter_pager")
        pager.performTouchInput { swipe(center, center - Offset(0f, 40f)) }
        runOnIdle { assertTrue(requestedChapters.isEmpty()) }
        pager.performTouchInput { swipe(center, center - Offset(0f, height * 0.4f)) }
        runOnIdle { assertEquals(listOf(2), requestedChapters) }
    }

    @Test
    fun canonicalSuccessorUsesKjvOrderRegardlessOfHomeSort() {
        val books = Json.decodeFromString<BibleBooksResponse>(BUNDLED_BIBLE_BOOKS_JSON).data.orEmpty()
            .sortedBy { it.name }
        val malachi = books.first { it.bookId == "MAL" }
        val revelation = books.first { it.bookId == "REV" }
        assertEquals("MAT", nextCanonicalBook(malachi, books)?.bookId)
        assertNull(nextCanonicalBook(revelation, books))
    }

    @Test
    fun homeAppBarBecomesFloatingOnTheFirstScrollAndKeepsSortAccessible() = runComposeUiTest {
        BibleState.updateBooks(Json.decodeFromString<BibleBooksResponse>(BUNDLED_BIBLE_BOOKS_JSON))
        CloudSessionManager.applyRuntimeConfig(
            CloudRuntimeConfigDto(
                features = CloudFeatureFlagsDto(
                    biblicalShortsEnabled = false,
                    bookShimmerStyle = "none",
                ),
            ),
        )
        val repository = DailyVerseRepository(
            fetch = { DailyVerse(it, "2026-11-24", DailyVerseData(23, 40, 31, "Daily verse", "ISA")) },
        )
        lateinit var grid: LazyGridState
        lateinit var scope: CoroutineScope
        setContent {
            grid = rememberLazyGridState()
            scope = rememberCoroutineScope()
            BibleBibleTheme {
                Box(Modifier.size(400.dp, 760.dp)) { BibleHomeContent(grid, verseRepository = repository) }
            }
        }

        onNodeWithTag("floating_home_top_bar").assertIsDisplayed()
        onNodeWithText("Daily verse").assertIsDisplayed()
        runOnIdle {
            assertEquals(0f, homeBarGlassProgress(grid, 48f))
            scope.launch { grid.scrollToItem(0, scrollOffset = 8) }
        }
        waitForIdle()
        runOnIdle {
            assertEquals(0, grid.firstVisibleItemIndex)
            assertTrue(homeBarGlassProgress(grid, 48f) > 0f)
            scope.launch { grid.scrollToItem(12) }
        }
        waitForIdle()
        runOnIdle { assertEquals(1f, homeBarGlassProgress(grid, 48f)) }
        onNodeWithText("A-Z").assertIsDisplayed().performClick()
        runOnIdle {
            assertTrue(BibleState.sortAZ)
            scope.launch { grid.scrollToItem(0) }
        }
        waitForIdle()
        runOnIdle { assertEquals(0f, homeBarGlassProgress(grid, 48f)) }
    }

    @Test
    fun switchingVersionPreservesCurrentChapterAfterSwiping() = runComposeUiTest {
        val books = Json.decodeFromString<BibleBooksResponse>(BUNDLED_BIBLE_BOOKS_JSON)
        BibleState.updateBooks(books)
        val john = books.data!!.first { it.bookId == "JHN" }
        val chapterList = (1L..21L).toList()

        fun buildChapterState(chapter: Int, version: String) = BibleChapterUIState(
            bookId = 43,
            chapterId = chapter,
            chapterList = chapterList,
            version = version,
            text = "[1] $version John chapter $chapter verse 1.",
            verses = listOf(BibleChapter(id = "1", v = "1", t = "$version John chapter $chapter verse 1.")),
        )

        val loadRequests = mutableListOf<Triple<Int, String, Boolean>>()
        val currentVersion = androidx.compose.runtime.mutableStateOf("KJV")
        val currentChapters = androidx.compose.runtime.mutableStateOf(buildChapterState(1, "KJV"))

        BibleState.restoreReadingLocation(john, 1)

        setContent {
            BibleBibleTheme {
                Box(Modifier.size(400.dp, 760.dp)) {
                    BibleScripturesPager(
                        chapters = currentChapters.value,
                        bibleVersion = currentVersion.value,
                        selectedBook = john,
                        isAISummaryLoading = false,
                        showAISummary = false,
                        bottomSheetScaffoldState = rememberBottomSheetScaffoldState(
                            bottomSheetState = rememberBottomSheetState(BottomSheetValue.Collapsed)
                        ),
                        loadChapter = { _, chapter, version, updateHistory ->
                            loadRequests.add(Triple(chapter, version, updateHistory))
                            currentChapters.value = buildChapterState(chapter, version)
                        },
                        initialShowGestureTutorial = false,
                    )
                }
            }
        }

        waitForIdle()
        onNodeWithText("KJV John chapter 1 verse 1.", substring = true).assertIsDisplayed()

        // Navigate to chapter 4 via chapter strip (simulating user continuing through chapters)
        onNodeWithText("4").performClick()
        waitForIdle()

        runOnIdle {
            assertEquals("JHN.4", BibleState.selectedChapter)
            assertTrue(loadRequests.any { it.first == 4 && it.second == "KJV" })
        }
        onNodeWithText("KJV John chapter 4 verse 1.", substring = true).assertIsDisplayed()

        // Switch Bible version from KJV to BBE while on Chapter 4
        val requestCountBeforeSwitch = loadRequests.size
        runOnIdle { currentVersion.value = "BBE" }
        waitForIdle()

        val requestsAfterSwitch = loadRequests.drop(requestCountBeforeSwitch)
        assertEquals(listOf(Triple(4, "BBE", false)), requestsAfterSwitch)
        assertFalse(requestsAfterSwitch.any { it.first == 1 }, "Must not reset back to chapter 1 on version switch")
        assertEquals("JHN.4", BibleState.selectedChapter)
        onNodeWithText("BBE John chapter 4 verse 1.", substring = true).assertIsDisplayed()
    }

    @Test
    fun readerPrefetchesNextChapterAfterSettling() = runComposeUiTest {
        val books = Json.decodeFromString<BibleBooksResponse>(BUNDLED_BIBLE_BOOKS_JSON)
        BibleState.updateBooks(books)
        val john = books.data!!.first { it.bookId == "JHN" }
        BibleState.restoreReadingLocation(john, 2)
        val prefetched = mutableListOf<Triple<String, Int, String>>()

        setContent {
            BibleBibleTheme {
                Box(Modifier.size(400.dp, 760.dp)) {
                    BibleScripturesPager(
                        chapters = BibleChapterUIState(
                            bookId = 43,
                            chapterId = 2,
                            chapterList = (1L..21L).toList(),
                            version = "KJV",
                            text = "[1] KJV John chapter 2 verse 1.",
                            verses = listOf(BibleChapter(id = "1", v = "1", t = "KJV John chapter 2 verse 1.")),
                        ),
                        bibleVersion = "KJV",
                        selectedBook = john,
                        isAISummaryLoading = false,
                        showAISummary = false,
                        bottomSheetScaffoldState = rememberBottomSheetScaffoldState(
                            bottomSheetState = rememberBottomSheetState(BottomSheetValue.Collapsed)
                        ),
                        prefetchChapter = { book, chapter, version ->
                            prefetched.add(Triple(book.bookId, chapter, version))
                        },
                        initialShowGestureTutorial = false,
                    )
                }
            }
        }

        mainClock.advanceTimeBy(1_500)
        waitForIdle()
        assertEquals(listOf(Triple("JHN", 3, "KJV")), prefetched)
    }

    private fun build2CorinthiansChapter(
        version: String,
        verseTextBuilder: (Int) -> String,
    ): BibleChapterUIState {
        val verses = (1..24).map { v ->
            val body = verseTextBuilder(v)
            BibleChapter(
                id = v.toString(),
                b = "47",
                c = "1",
                v = v.toString(),
                t = body,
            )
        }
        return BibleChapterUIState(
            bookId = 47,
            chapterId = 1,
            chapterList = (1L..13L).toList(),
            version = version,
            text = verses.joinToString(" ") { "[${it.v}] ${it.t}" },
            verses = verses,
        )
    }

    private fun androidx.compose.ui.test.ComposeUiTest.measureVerseScreenMidY(verseNumber: Int): Float {
        val textNode = onNodeWithTag("ScriptureText").fetchSemanticsNode()
        val layouts = mutableListOf<TextLayoutResult>()
        textNode.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
        val layout = layouts.first()
        val raw = layout.layoutInput.text.text
        val verseRanges = extractVerseRangesFromRawText(raw, "KJV")
        val range = verseRanges[verseNumber] ?: run {
            val marker = "${verseNumber}\u00A0"
            val idx = raw.indexOf(marker)
            assertTrue(idx >= 0, "Verse $verseNumber not found in rendered text")
            val nextIdx = raw.indexOf("${verseNumber + 1}\u00A0", startIndex = idx + marker.length)
                .takeIf { it >= 0 } ?: raw.length
            idx until nextIdx
        }
        val maxIdx = (raw.length - 1).coerceAtLeast(0)
        val startLine = layout.getLineForOffset(range.first.coerceIn(0, maxIdx))
        val endLine = layout.getLineForOffset(range.last.coerceIn(0, maxIdx))
        return textNode.positionInRoot.y + (layout.getLineTop(startLine) + layout.getLineBottom(endLine)) / 2f
    }

    private fun androidx.compose.ui.test.ComposeUiTest.readerCenterY(): Float {
        val bounds = onNodeWithTag("ScriptureReader").fetchSemanticsNode().boundsInRoot
        return (bounds.top + bounds.bottom) / 2f
    }

    private fun androidx.compose.ui.test.ComposeUiTest.scrollVerseToViewportCenter(verseNumber: Int) {
        repeat(4) {
            val delta = measureVerseScreenMidY(verseNumber) - readerCenterY()
            if (abs(delta) <= 18f) return
            onNodeWithTag("ScriptureReader").performTouchInput {
                down(center)
                moveBy(Offset(0f, if (delta > 0) -24f else 24f))
                moveBy(Offset(0f, -delta))
                advanceEventTime(300)
                up()
            }
            mainClock.advanceTimeBy(100)
            waitForIdle()
        }
        val finalDelta = abs(measureVerseScreenMidY(verseNumber) - readerCenterY())
        assertTrue(finalDelta <= 35f, "Failed to center verse $verseNumber before test action (delta=$finalDelta)")
    }

    @Test
    fun switchingVersionPreservesCenteredVerseAcrossDifferentTranslationLengths() = runComposeUiTest {
        val books = Json.decodeFromString<BibleBooksResponse>(BUNDLED_BIBLE_BOOKS_JSON)
        BibleState.updateBooks(books)
        val secondCor = books.data!!.first { it.bookId == "2CO" }
        BibleState.updateSelectedVersion("KJV")
        BibleState.restoreReadingLocation(secondCor, 1)

        val chaptersByVersion = mapOf(
            "KJV" to build2CorinthiansChapter("KJV") { v ->
                if (v < 9) {
                    "Paul, an apostle of Jesus Christ by the will of God, and Timothy our brother, unto the church of God which is at Corinth, with all the saints in Achaia verse $v."
                } else {
                    "But we had the sentence of death in ourselves, that we should not trust in ourselves, but in God which raiseth the dead verse $v."
                }
            },
            "BBE" to build2CorinthiansChapter("BBE") { v ->
                if (v < 9) {
                    "Short BBE opening $v."
                } else {
                    "Yes, we ourselves have had the answer of death in our hearts, so that we might not put our faith in ourselves, but in God who makes the dead come back to life verse $v."
                }
            },
        )
        val currentVersion = androidx.compose.runtime.mutableStateOf("KJV")
        val currentChapters = androidx.compose.runtime.mutableStateOf(chaptersByVersion.getValue("KJV"))

        setContent {
            BibleBibleTheme {
                Box(Modifier.size(400.dp, 600.dp)) {
                    BibleScripturesPager(
                        chapters = currentChapters.value,
                        bibleVersion = currentVersion.value,
                        selectedBook = secondCor,
                        isAISummaryLoading = false,
                        showAISummary = false,
                        bottomSheetScaffoldState = rememberBottomSheetScaffoldState(
                            bottomSheetState = rememberBottomSheetState(BottomSheetValue.Collapsed)
                        ),
                        loadChapter = { _, _, version, _ ->
                            currentChapters.value = chaptersByVersion.getValue(version)
                        },
                        initialShowGestureTutorial = false,
                    )
                }
            }
        }

        mainClock.advanceTimeBy(120)
        waitForIdle()
        scrollVerseToViewportCenter(9)

        runOnIdle { currentVersion.value = "BBE" }
        mainClock.advanceTimeBy(400)
        waitForIdle()

        val deltaAfterSwitch = abs(measureVerseScreenMidY(9) - readerCenterY())
        assertTrue(
            deltaAfterSwitch <= 40f,
            "Verse 9 must remain centered after switching from KJV to BBE (delta=$deltaAfterSwitch)",
        )
        runOnIdle {
            assertEquals("BBE", ReadingSession.current?.version)
            assertTrue((ReadingSession.current?.characterOffset ?: 0) > 0)
        }
    }

    @Test
    fun chainedVersionSwitchesWithoutScrollingKeepCenteredVerse() = runComposeUiTest {
        val books = Json.decodeFromString<BibleBooksResponse>(BUNDLED_BIBLE_BOOKS_JSON)
        BibleState.updateBooks(books)
        val secondCor = books.data!!.first { it.bookId == "2CO" }
        BibleState.updateSelectedVersion("KJV")
        BibleState.restoreReadingLocation(secondCor, 1)

        val chaptersByVersion = mapOf(
            "KJV" to build2CorinthiansChapter("KJV") { v ->
                "KJV extended rendering for verse $v of Second Corinthians chapter one so that the chapter scrolls deeply."
            },
            "BBE" to build2CorinthiansChapter("BBE") { v ->
                if (v < 9) "BBE concise verse $v." else "BBE fuller verse $v with extra words to shift character offsets."
            },
            "ASV" to build2CorinthiansChapter("ASV") { v ->
                "ASV American Standard Version wording for verse $v with additional narrative detail across lines."
            },
        )
        val currentVersion = androidx.compose.runtime.mutableStateOf("KJV")
        val currentChapters = androidx.compose.runtime.mutableStateOf(chaptersByVersion.getValue("KJV"))

        setContent {
            BibleBibleTheme {
                Box(Modifier.size(400.dp, 600.dp)) {
                    BibleScripturesPager(
                        chapters = currentChapters.value,
                        bibleVersion = currentVersion.value,
                        selectedBook = secondCor,
                        isAISummaryLoading = false,
                        showAISummary = false,
                        bottomSheetScaffoldState = rememberBottomSheetScaffoldState(
                            bottomSheetState = rememberBottomSheetState(BottomSheetValue.Collapsed)
                        ),
                        loadChapter = { _, _, version, _ ->
                            currentChapters.value = chaptersByVersion.getValue(version)
                        },
                        initialShowGestureTutorial = false,
                    )
                }
            }
        }

        mainClock.advanceTimeBy(120)
        waitForIdle()
        scrollVerseToViewportCenter(9)

        runOnIdle { currentVersion.value = "BBE" }
        mainClock.advanceTimeBy(400)
        waitForIdle()
        val deltaBbe = abs(measureVerseScreenMidY(9) - readerCenterY())
        assertTrue(deltaBbe <= 40f, "Verse 9 must remain centered after KJV -> BBE (delta=$deltaBbe)")

        runOnIdle { currentVersion.value = "ASV" }
        mainClock.advanceTimeBy(400)
        waitForIdle()
        val deltaAsV = abs(measureVerseScreenMidY(9) - readerCenterY())
        assertTrue(deltaAsV <= 40f, "Verse 9 must remain centered after BBE -> ASV without scrolling (delta=$deltaAsV)")
    }

    @Test
    fun switchingVersionAtTopOfChapterStaysAtTop() = runComposeUiTest {
        val books = Json.decodeFromString<BibleBooksResponse>(BUNDLED_BIBLE_BOOKS_JSON)
        BibleState.updateBooks(books)
        val secondCor = books.data!!.first { it.bookId == "2CO" }
        BibleState.updateSelectedVersion("KJV")
        BibleState.restoreReadingLocation(secondCor, 1)

        val chaptersByVersion = mapOf(
            "KJV" to build2CorinthiansChapter("KJV") { v -> "KJV verse $v text for chapter scroll verification." },
            "BBE" to build2CorinthiansChapter("BBE") { v -> "BBE verse $v text for chapter scroll verification." },
        )
        val currentVersion = androidx.compose.runtime.mutableStateOf("KJV")
        val currentChapters = androidx.compose.runtime.mutableStateOf(chaptersByVersion.getValue("KJV"))

        setContent {
            BibleBibleTheme {
                Box(Modifier.size(400.dp, 600.dp)) {
                    BibleScripturesPager(
                        chapters = currentChapters.value,
                        bibleVersion = currentVersion.value,
                        selectedBook = secondCor,
                        isAISummaryLoading = false,
                        showAISummary = false,
                        bottomSheetScaffoldState = rememberBottomSheetScaffoldState(
                            bottomSheetState = rememberBottomSheetState(BottomSheetValue.Collapsed)
                        ),
                        loadChapter = { _, _, version, _ ->
                            currentChapters.value = chaptersByVersion.getValue(version)
                        },
                        initialShowGestureTutorial = false,
                    )
                }
            }
        }

        mainClock.advanceTimeBy(120)
        waitForIdle()
        val topBefore = onNodeWithTag("ScriptureText").fetchSemanticsNode().positionInRoot.y

        runOnIdle { currentVersion.value = "BBE" }
        mainClock.advanceTimeBy(400)
        waitForIdle()

        val topAfter = onNodeWithTag("ScriptureText").fetchSemanticsNode().positionInRoot.y
        assertEquals(topBefore, topAfter, 2f, "Top of chapter must stay at top when switching versions")
    }

    @Test
    fun rapidVersionSwitchBeforeFirstVersionFinishesLoadsPreservesOriginalVerse() = runComposeUiTest {
        val books = Json.decodeFromString<BibleBooksResponse>(BUNDLED_BIBLE_BOOKS_JSON)
        BibleState.updateBooks(books)
        val secondCor = books.data!!.first { it.bookId == "2CO" }
        BibleState.updateSelectedVersion("KJV")
        BibleState.restoreReadingLocation(secondCor, 1)

        val kjvChapter = build2CorinthiansChapter("KJV") { v ->
            "KJV verse $v in Second Corinthians chapter one with enough length for realistic scrolling."
        }
        val asvChapter = build2CorinthiansChapter("ASV") { v ->
            if (v < 9) "ASV short $v." else "ASV fuller verse $v text to verify verse centering across rapid switches."
        }
        val currentVersion = androidx.compose.runtime.mutableStateOf("KJV")
        val currentChapters = androidx.compose.runtime.mutableStateOf(kjvChapter)

        setContent {
            BibleBibleTheme {
                Box(Modifier.size(400.dp, 600.dp)) {
                    BibleScripturesPager(
                        chapters = currentChapters.value,
                        bibleVersion = currentVersion.value,
                        selectedBook = secondCor,
                        isAISummaryLoading = false,
                        showAISummary = false,
                        bottomSheetScaffoldState = rememberBottomSheetScaffoldState(
                            bottomSheetState = rememberBottomSheetState(BottomSheetValue.Collapsed)
                        ),
                        loadChapter = { _, _, version, _ ->
                            if (version == "ASV") {
                                currentChapters.value = asvChapter
                            }
                            // Simulate BBE still in-flight (not yet delivered) before user selects ASV
                        },
                        initialShowGestureTutorial = false,
                    )
                }
            }
        }

        mainClock.advanceTimeBy(120)
        waitForIdle()
        scrollVerseToViewportCenter(9)

        runOnIdle { currentVersion.value = "BBE" }
        mainClock.advanceTimeBy(50)
        waitForIdle()

        runOnIdle { currentVersion.value = "ASV" }
        mainClock.advanceTimeBy(400)
        waitForIdle()

        val deltaAsv = abs(measureVerseScreenMidY(9) - readerCenterY())
        assertTrue(deltaAsv <= 40f, "Verse 9 must remain centered after rapid KJV -> BBE -> ASV switch (delta=$deltaAsv)")
    }

    @Test
    fun doubleTapEnlargeAndShrinkKeepCenterVerseCentered() = runComposeUiTest {
        val books = Json.decodeFromString<BibleBooksResponse>(BUNDLED_BIBLE_BOOKS_JSON)
        BibleState.updateBooks(books)
        val secondCor = books.data!!.first { it.bookId == "2CO" }
        BibleState.updateSelectedBook(secondCor)
        BibleState.updateSelectedVersion("KJV")

        val chapter = build2CorinthiansChapter("KJV") { v ->
            "For we would not, brethren, have you ignorant of our trouble which came to us in Asia, verse $v."
        }
        val fontSizeState = androidx.compose.runtime.mutableStateOf(22f)
        lateinit var scrollState: ScrollState
        lateinit var readingState: ScriptureReadingState

        setContent {
            BibleBibleTheme {
                scrollState = rememberScrollState()
                readingState = rememberScriptureReadingState()
                Box(Modifier.size(380.dp, 540.dp)) {
                    BibleScriptures(
                        chapters = chapter,
                        scrollState = scrollState,
                        selectedFontSize = fontSizeState.value,
                        onFontSizeChanged = { fontSizeState.value = it },
                        readingState = readingState,
                    )
                }
            }
        }

        mainClock.advanceTimeBy(120)
        waitForIdle()
        scrollVerseToViewportCenter(9)

        onNodeWithTag("ScriptureReader").performTouchInput { doubleClick() }
        mainClock.advanceTimeBy(300)
        waitForIdle()

        runOnIdle { assertEquals(30f, fontSizeState.value) }
        val deltaEnlarged = abs(measureVerseScreenMidY(9) - readerCenterY())
        assertTrue(
            deltaEnlarged <= 40f,
            "Verse 9 must stay centered after double-tap enlarge (delta=$deltaEnlarged)",
        )

        onNodeWithTag("ScriptureReader").performTouchInput { doubleClick() }
        mainClock.advanceTimeBy(300)
        waitForIdle()

        runOnIdle { assertEquals(22f, fontSizeState.value) }
        val deltaShrunk = abs(measureVerseScreenMidY(9) - readerCenterY())
        assertTrue(
            deltaShrunk <= 40f,
            "Verse 9 must stay centered after double-tap return to normal size (delta=$deltaShrunk)",
        )
    }

    @Test
    fun extractVerseRangesAndMissingVerseFallback() = runComposeUiTest {
        val englishRaw = "[1] First verse. [2] Second verse. [3] Third verse."
        val englishRanges = extractVerseRangesFromRawText(englishRaw, "KJV")
        assertEquals(listOf(1, 2, 3), englishRanges.keys.toList())
        assertEquals("[2] Second verse.", englishRaw.substring(englishRanges.getValue(2)))

        val svdRaw = "1 في البدء خلق الله.\n2 وكانت الأرض خربة.\n3 وقال الله ليكن نور."
        val svdRanges = extractVerseRangesFromRawText(svdRaw, "SVD")
        assertEquals(listOf(1, 2, 3), svdRanges.keys.toList())
        assertEquals("2 وكانت الأرض خربة.", svdRaw.substring(svdRanges.getValue(2)))

        val sparseText = "[1] Alpha. [10] Verse ten is here. [14] Verse fourteen."
        lateinit var layout: TextLayoutResult
        setContent {
            androidx.compose.material.Text(
                text = sparseText,
                onTextLayout = { layout = it },
            )
        }
        waitForIdle()

        val sparseRanges = extractVerseRangesFromRawText(sparseText, "KJV")
        val targetForMissing12 = resolveCenteredScrollOffset(
            anchor = CenteredReadingAnchor(verseNumber = 12, verseFraction = 0.5f),
            textLayout = layout,
            verseRanges = sparseRanges,
            viewportHeight = 400,
            contentInset = 12,
            maxScroll = 1000,
            preferVerse = true,
        )
        val targetForNearest10 = resolveCenteredScrollOffset(
            anchor = CenteredReadingAnchor(verseNumber = 10, verseFraction = 0.5f),
            textLayout = layout,
            verseRanges = sparseRanges,
            viewportHeight = 400,
            contentInset = 12,
            maxScroll = 1000,
            preferVerse = true,
        )
        assertEquals(targetForNearest10, targetForMissing12)
    }

}
