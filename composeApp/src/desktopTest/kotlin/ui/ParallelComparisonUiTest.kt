package ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.BottomSheetScaffold
import androidx.compose.material.BottomSheetValue
import androidx.compose.material.ExperimentalMaterialApi
import androidx.compose.material.rememberBottomSheetScaffoldState
import androidx.compose.material.rememberBottomSheetState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import data.appPrefs.PARALLEL_SPLIT_RATIO_MAX
import data.appPrefs.PARALLEL_SPLIT_RATIO_MIN
import data.bible.BibleBooksResponse
import data.bible.BibleChapter
import data.bible.BibleChapterUIState
import data.bible.BibleState
import data.bible.BibleVersion
import data.bible.BibleVersions
import data.bible.BookData
import data.bible.Chapter
import data.bible.ChapterAudioResponse
import data.bible.json.BUNDLED_BIBLE_BOOKS_JSON
import data.bible.json.BUNDLED_BIBLE_VERSIONS_JSON
import data.config.CloudFeatureFlagsDto
import data.config.CloudRuntimeConfigDto
import data.config.CloudSessionManager
import data.shorts.InMemoryShortsPrefsBacking
import kotlinx.serialization.json.Json
import ui.audio.ChapterAudioMiniBar
import ui.audio.PlatformChapterAudioPlayer
import ui.configs.BottomSheetConfigView
import ui.configs.ChapterTopBar
import ui.parallel.ParallelQuickPeekSheet
import ui.parallel.ParallelScripturesView
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class, ExperimentalMaterialApi::class)
class ParallelComparisonUiTest {
    private val originalBooks = BibleState.bibleBooks
    private val originalVersions = BibleState.bibleVersions
    private val originalSelectedVersion = BibleState.selectedVersion

    private lateinit var bundledVersions: List<BibleVersion>
    private lateinit var bundledBooks: BibleBooksResponse

    @BeforeTest
    fun setUp() {
        BibleState.parallelPrefsBackingOverrideForTesting = InMemoryShortsPrefsBacking()
        bundledVersions = Json.decodeFromString(BUNDLED_BIBLE_VERSIONS_JSON)
        bundledBooks = Json.decodeFromString(BUNDLED_BIBLE_BOOKS_JSON)
        BibleState.updateBibleVersions(BibleVersions(bundledVersions))
        BibleState.updateBooks(bundledBooks)
    }

    @AfterTest
    fun tearDown() {
        CloudSessionManager.resetForTesting()
        BibleState.resetParallelStateForTesting()
        BibleState.updateBooks(originalBooks)
        BibleState.updateBibleVersions(originalVersions)
        BibleState.updateSelectedVersion(originalSelectedVersion)
        BibleState.updateBibleChapter(emptyList(), null, "KJV")
    }

    @Test
    fun modeASplitRendersOnPhoneWithSyncToggleAndRatioClamp() = runComposeUiTest {
        val johnBook = bundledBooks.data!!.first { it.bookId == "JHN" }
        BibleState.updateSelectedBook(johnBook)
        BibleState.updateSelectedVersion("NIV")

        val primary = BibleChapterUIState(
            bookId = 43,
            chapterId = 3,
            version = "NIV",
            text = "[16] For God so loved the world that he gave his one and only Son.",
            verses = listOf(
                BibleChapter(b = "43", c = "3", v = "16", t = "For God so loved the world that he gave his one and only Son."),
            ),
        )
        val secondary = BibleChapterUIState(
            bookId = 43,
            chapterId = 3,
            version = "KJV",
            text = "[16] For God so loved the world, that he gave his only begotten Son.",
            verses = listOf(
                BibleChapter(b = "43", c = "3", v = "16", t = "For God so loved the world, that he gave his only begotten Son."),
            ),
        )

        var latestRatio = 0.5f
        var committedRatio = 0.5f
        runOnIdle { }

        setContent {
            BibleBibleTheme {
                var ratio by remember { mutableFloatStateOf(0.5f) }
                var syncOn by remember { mutableStateOf(true) }
                Box(modifier = Modifier.size(390.dp, 780.dp)) {
                    ParallelScripturesView(
                        primaryChapter = primary,
                        secondaryChapter = secondary,
                        primaryVersion = "NIV",
                        secondaryVersion = "KJV",
                        secondaryLoading = false,
                        secondaryError = null,
                        splitRatio = ratio,
                        syncEnabled = syncOn,
                        selectedFontSize = 22f,
                        onFontSizeChanged = {},
                        onSplitRatioChange = {
                            ratio = it
                            latestRatio = it
                        },
                        onSplitRatioCommit = { committedRatio = it },
                        onToggleSync = { syncOn = !syncOn },
                        onSwapVersions = {},
                        onRetrySecondary = {},
                    )
                }
            }
        }

        waitForIdle()
        onNodeWithTag("parallel_mode_a_split").assertIsDisplayed()
        onNodeWithTag("parallel_primary_header").assertIsDisplayed()
        onNodeWithTag("parallel_secondary_header").assertIsDisplayed()
        onNodeWithText("Primary").assertIsDisplayed()
        onNodeWithText("Comparison").assertIsDisplayed()
        onNodeWithTag("parallel_split_divider").assertIsDisplayed()
        onNodeWithText("Sync: On").assertIsDisplayed()

        onNodeWithTag("parallel_sync_toggle").performClick()
        waitForIdle()
        onNodeWithText("Sync: Off").assertIsDisplayed()

        onNodeWithTag("parallel_split_divider").performTouchInput {
            swipeDown(startY = centerY, endY = centerY + 600f)
        }
        waitForIdle()
        assertEquals(PARALLEL_SPLIT_RATIO_MAX, latestRatio)
        assertEquals(PARALLEL_SPLIT_RATIO_MAX, committedRatio)

        onNodeWithTag("parallel_split_divider").performTouchInput {
            swipeUp(startY = centerY, endY = centerY - 900f)
        }
        waitForIdle()
        assertEquals(PARALLEL_SPLIT_RATIO_MIN, latestRatio)
        assertEquals(PARALLEL_SPLIT_RATIO_MIN, committedRatio)
    }

    @Test
    fun modeCColumnsActivatesAtWideWidthAndAlignsOmittedBbeVerses() = runComposeUiTest {
        val matthew = bundledBooks.data!!.first { it.bookId == "MAT" }
        BibleState.updateSelectedBook(matthew)
        BibleState.updateSelectedVersion("NIV")

        val primary = BibleChapterUIState(
            bookId = 40,
            chapterId = 17,
            version = "NIV",
            text = "[20] He replied [21] Omitted note [22] When they came together",
            verses = listOf(
                BibleChapter(b = "40", c = "17", v = "20", t = "He replied, Because you have so little faith."),
                BibleChapter(b = "40", c = "17", v = "21", t = "Omitted verse marker."),
                BibleChapter(b = "40", c = "17", v = "22", t = "When they came together in Galilee."),
            ),
        )
        val secondary = BibleChapterUIState(
            bookId = 40,
            chapterId = 17,
            version = "BBE",
            text = "[20] And he said [22] And while they were going",
            verses = listOf(
                BibleChapter(b = "40", c = "17", v = "20", t = "And he said to them."),
                BibleChapter(b = "40", c = "17", v = "21", t = "[]"),
                BibleChapter(b = "40", c = "17", v = "22", t = "And while they were going about in Galilee."),
            ),
        )

        setContent {
            BibleBibleTheme {
                Box(modifier = Modifier.size(720.dp, 900.dp)) {
                    ParallelScripturesView(
                        primaryChapter = primary,
                        secondaryChapter = secondary,
                        primaryVersion = "NIV",
                        secondaryVersion = "BBE",
                        secondaryLoading = false,
                        secondaryError = null,
                        splitRatio = 0.5f,
                        syncEnabled = true,
                        selectedFontSize = 22f,
                        onFontSizeChanged = {},
                        onSplitRatioChange = {},
                        onSplitRatioCommit = {},
                        onToggleSync = {},
                        onSwapVersions = {},
                        onRetrySecondary = {},
                    )
                }
            }
        }

        waitForIdle()
        onNodeWithTag("parallel_mode_c_columns").assertIsDisplayed()
        onNodeWithTag("parallel_mode_a_split").assertDoesNotExist()
        onNodeWithTag("parallel_columns_header").assertIsDisplayed()
        onNodeWithTag("parallel_col_primary_cell_20").assertIsDisplayed()
        onNodeWithTag("parallel_col_secondary_cell_21").assertIsDisplayed()
        onNodeWithText("Verse 21 omitted in BBE").assertIsDisplayed()
        onNodeWithTag("parallel_col_secondary_cell_22").assertIsDisplayed()
    }

    @Test
    fun topBarToggleOpensQuickPeekOnPhoneAndModeCOnTabletWithAutoSwap() = runComposeUiTest {
        val chronBook = BookData(
            id = "2CH",
            name = "2 Chronicles",
            abbreviation = "2CH",
            chapters = listOf(Chapter(bookId = "2CH.intro"), Chapter(bookId = "2CH.1", number = "1", position = 1)),
        )
        BibleState.updateSelectedBook(chronBook)
        BibleState.updateSelectedVersion("NIV")
        var useWide by mutableStateOf(false)

        setContent {
            BibleBibleTheme {
                Box(modifier = Modifier.size(if (useWide) 720.dp else 390.dp, 140.dp)) {
                    ChapterTopBar(
                        showHomePage = false,
                        onBackClick = {},
                        showBottomSheet = {},
                    )
                }
            }
        }

        waitForIdle()
        onNodeWithText("2 Chronicles").assertIsDisplayed()
        onNodeWithTag("reader_topbar_row_1").assertIsDisplayed()
        onNodeWithTag("reader_topbar_row_2").assertIsDisplayed()
        onNodeWithTag("top_bar_version_pill").assertIsDisplayed()
        onNodeWithTag("top_bar_parallel_toggle").assertIsDisplayed()

        // On compact phone width (<600dp), top-bar compare toggle opens Mode D Quick-Peek.
        onNodeWithTag("top_bar_parallel_toggle").performClick()
        waitForIdle()
        assertTrue(BibleState.isQuickPeekOpen)
        assertFalse(BibleState.isParallelModeActive)
        onNodeWithTag("top_bar_parallel_toggle").performClick()
        waitForIdle()
        assertFalse(BibleState.isQuickPeekOpen)

        // On wide tablet width (>=600dp), Option BC-2 collapses to one single 58dp row.
        useWide = true
        waitForIdle()
        onNodeWithTag("reader_topbar_single_row").assertIsDisplayed()
        onNodeWithTag("reader_topbar_row_2").assertDoesNotExist()
        onNodeWithTag("top_bar_parallel_toggle").performClick()
        waitForIdle()
        assertTrue(BibleState.isParallelModeActive)
        onNodeWithTag("top_bar_version_pill").assertDoesNotExist()
        onNodeWithTag("top_bar_parallel_pair_chip").assertIsDisplayed()
        onNodeWithText("NIV | KJV").assertIsDisplayed()
        onNodeWithText("2 Chronicles").assertIsDisplayed()

        // Open version picker dialog and select NIV as comparison -> auto-swaps to KJV | NIV
        onNodeWithTag("top_bar_parallel_pair_chip").performClick()
        waitForIdle()
        onNodeWithTag("version_picker_tab_secondary").performClick()
        waitForIdle()
        onNodeWithTag("version_picker_row_NIV").performClick()
        waitForIdle()
        assertEquals("KJV", BibleState.selectedVersion)
        assertEquals("NIV", BibleState.resolvedSecondaryVersion())
        onNodeWithText("KJV | NIV").assertIsDisplayed()

        // Re-open version picker dialog and select NIV as primary -> auto-swaps back to NIV | KJV
        onNodeWithTag("top_bar_parallel_pair_chip").performClick()
        waitForIdle()
        onNodeWithTag("version_picker_row_NIV").performClick()
        waitForIdle()
        assertEquals("NIV", BibleState.selectedVersion)
        assertEquals("KJV", BibleState.resolvedSecondaryVersion())
        onNodeWithText("NIV | KJV").assertIsDisplayed()

        onNodeWithTag("top_bar_parallel_toggle").performClick()
        waitForIdle()
        assertFalse(BibleState.isParallelModeActive)
        onNodeWithTag("top_bar_version_pill").assertIsDisplayed()
    }

    @Test
    fun bottomSheetControlsToggleParallelPickSecondarySwapAndSync() = runComposeUiTest {
        BibleState.updateSelectedVersion("NIV")
        lateinit var scaffoldState: androidx.compose.material.BottomSheetScaffoldState

        setContent {
            BibleBibleTheme {
                scaffoldState = rememberBottomSheetScaffoldState(
                    bottomSheetState = rememberBottomSheetState(BottomSheetValue.Expanded)
                )
                Box(modifier = Modifier.size(440.dp, 720.dp)) {
                    BottomSheetScaffold(
                        scaffoldState = scaffoldState,
                        sheetPeekHeight = 0.dp,
                        sheetContent = {
                            BottomSheetConfigView(
                                bibleVersionsList = BibleVersions(bundledVersions),
                                showAISummary = false,
                                bottomSheetState = scaffoldState.bottomSheetState,
                                autoDismissDelayMs = 0L,
                                onInitialLoad = {},
                            )
                        },
                    ) {
                        Box(modifier = Modifier.size(440.dp, 720.dp))
                    }
                }
            }
        }

        waitForIdle()
        onNodeWithTag("bottom_sheet_parallel_switch").assertIsDisplayed().performClick()
        waitForIdle()
        assertTrue(BibleState.isParallelModeActive)
        onNodeWithTag("bottom_sheet_secondary_version_row").assertIsDisplayed()

        onNodeWithTag("bottom_sheet_secondary_version_BSB").performClick()
        waitForIdle()
        assertEquals("BSB", BibleState.resolvedSecondaryVersion())

        onNodeWithTag("bottom_sheet_parallel_swap_btn").performClick()
        waitForIdle()
        assertEquals("BSB", BibleState.selectedVersion)
        assertEquals("NIV", BibleState.resolvedSecondaryVersion())

        onNodeWithTag("bottom_sheet_parallel_sync_toggle").performClick()
        waitForIdle()
        assertFalse(BibleState.parallelSyncEnabled)
        onNodeWithText("Sync: Off").assertIsDisplayed()
    }

    @Test
    fun svdArabicIsolatesRtlLayoutDirectionInBothModeAAndModeC() = runComposeUiTest {
        val johnBook = bundledBooks.data!!.first { it.bookId == "JHN" }
        BibleState.updateSelectedBook(johnBook)
        BibleState.updateSelectedVersion("NIV")

        val niv = BibleChapterUIState(
            bookId = 43,
            chapterId = 3,
            version = "NIV",
            text = "[1] Now there was a Pharisee.",
            verses = listOf(BibleChapter(b = "43", c = "3", v = "1", t = "Now there was a Pharisee.")),
        )
        val svd = BibleChapterUIState(
            bookId = 43,
            chapterId = 3,
            version = "SVD",
            text = "1 كان إنسان من الفريسيين.",
            verses = listOf(BibleChapter(b = "43", c = "3", v = "1", t = "كان إنسان من الفريسيين.")),
        )

        var useWide by mutableStateOf(false)
        setContent {
            BibleBibleTheme {
                Box(modifier = Modifier.size(if (useWide) 720.dp else 390.dp, 820.dp)) {
                    ParallelScripturesView(
                        primaryChapter = niv,
                        secondaryChapter = svd,
                        primaryVersion = "NIV",
                        secondaryVersion = "SVD",
                        secondaryLoading = false,
                        secondaryError = null,
                        splitRatio = 0.5f,
                        syncEnabled = true,
                        selectedFontSize = 22f,
                        onFontSizeChanged = {},
                        onSplitRatioChange = {},
                        onSplitRatioCommit = {},
                        onToggleSync = {},
                        onSwapVersions = {},
                        onRetrySecondary = {},
                    )
                }
            }
        }

        waitForIdle()
        val modeAPrimaryDir = onNodeWithTag("parallel_pane_primary_content").fetchSemanticsNode().layoutInfo.layoutDirection
        val modeASecondaryDir = onNodeWithTag("parallel_pane_secondary_content").fetchSemanticsNode().layoutInfo.layoutDirection
        assertEquals(LayoutDirection.Ltr, modeAPrimaryDir)
        assertEquals(LayoutDirection.Rtl, modeASecondaryDir)

        useWide = true
        waitForIdle()
        val modeCPrimaryDir = onNodeWithTag("parallel_col_primary_cell_1").fetchSemanticsNode().layoutInfo.layoutDirection
        val modeCSecondaryDir = onNodeWithTag("parallel_col_secondary_cell_1").fetchSemanticsNode().layoutInfo.layoutDirection
        assertEquals(LayoutDirection.Ltr, modeCPrimaryDir)
        assertEquals(LayoutDirection.Rtl, modeCSecondaryDir)
    }

    @Test
    fun dualChapterNotesAndDualAttributionFooterRenderRequiredLinks() = runComposeUiTest {
        val johnBook = bundledBooks.data!!.first { it.bookId == "JHN" }
        BibleState.updateSelectedBook(johnBook)
        BibleState.updateSelectedVersion("NIV")

        val niv = BibleChapterUIState(
            bookId = 43,
            chapterId = 3,
            version = "NIV",
            text = "[16] For God so loved the world.",
            verses = listOf(
                BibleChapter(
                    b = "43",
                    c = "3",
                    v = "16",
                    t = "For God so loved the world.",
                    f = listOf("Or gave his one and only Son"),
                ),
            ),
        )
        val nkjv = BibleChapterUIState(
            bookId = 43,
            chapterId = 3,
            version = "NKJV",
            text = "[16] For God so loved the world that He gave.",
            verses = listOf(
                BibleChapter(
                    b = "43",
                    c = "3",
                    v = "16",
                    t = "For God so loved the world that He gave.",
                    f = listOf("NU reads only begotten Son"),
                ),
            ),
        )

        setContent {
            BibleBibleTheme {
                Box(modifier = Modifier.size(720.dp, 900.dp)) {
                    ParallelScripturesView(
                        primaryChapter = niv,
                        secondaryChapter = nkjv,
                        primaryVersion = "NIV",
                        secondaryVersion = "NKJV",
                        secondaryLoading = false,
                        secondaryError = null,
                        splitRatio = 0.5f,
                        syncEnabled = true,
                        selectedFontSize = 22f,
                        onFontSizeChanged = {},
                        onSplitRatioChange = {},
                        onSplitRatioCommit = {},
                        onToggleSync = {},
                        onSwapVersions = {},
                        onRetrySecondary = {},
                    )
                }
            }
        }

        waitForIdle()
        onNodeWithTag("parallel_columns_list").performScrollToIndex(1)
        waitForIdle()
        onNodeWithTag("parallel_footnotes_toggle").assertIsDisplayed().performClick()
        waitForIdle()
        onNodeWithTag("parallel_footnotes_list").assertIsDisplayed()
        onNodeWithText("NIV v16: Or gave his one and only Son").assertIsDisplayed()
        onNodeWithText("NKJV v16: NU reads only begotten Son").assertIsDisplayed()

        onNodeWithTag("parallel_columns_list").performScrollToIndex(2)
        waitForIdle()
        onNodeWithTag("parallel_chapter_attribution_footer").assertDoesNotExist()
        runOnIdle {
            CloudSessionManager.applyRuntimeConfig(
                CloudRuntimeConfigDto(
                    features = CloudFeatureFlagsDto(licenseAttributionNoticesEnabled = true),
                ),
            )
        }
        waitForIdle()
        onNodeWithTag("parallel_chapter_attribution_footer").assertIsDisplayed()
        onNodeWithTag("parallel_chapter_attribution_publisher_link_NIV").assertIsDisplayed()
        onNodeWithTag("parallel_chapter_attribution_publisher_link_NKJV").assertIsDisplayed()
        onNodeWithTag("parallel_chapter_attribution_apibible_link").assertIsDisplayed()
        onNodeWithText("Powered by API.Bible").assertIsDisplayed()
    }

    @Test
    fun dualAudioBarShowsVersionSwitcherAndFetchesLazily() = runComposeUiTest {
        val niv = bundledVersions.first { it.abbreviation == "NIV" }
        val bsb = bundledVersions.first { it.abbreviation == "BSB" }
        val stubPlayer = PlatformChapterAudioPlayer()
        var fetchCalls = 0
        var activeAudio by mutableStateOf(niv)

        setContent {
            BibleBibleTheme {
                ChapterAudioMiniBar(
                    bookId = "43",
                    chapter = 3,
                    version = activeAudio,
                    alternateAudioVersions = listOf(niv, bsb),
                    onSelectAudioVersion = { activeAudio = it },
                    fetchAudio = { _, _, ver ->
                        fetchCalls++
                        Result.success(
                            ChapterAudioResponse(
                                version = ver,
                                bookId = 43,
                                chapter = 3,
                                audioUrl = "https://audio.example/${ver.lowercase()}_jhn3.mp3",
                                narrator = if (ver == "BSB") "Barry Hays" else "Max McLean",
                            )
                        )
                    },
                    player = stubPlayer,
                )
            }
        }

        waitForIdle()
        onNodeWithTag("chapter_audio_version_switcher").assertIsDisplayed()
        onNodeWithTag("chapter_audio_version_chip_NIV").assertIsDisplayed()
        onNodeWithTag("chapter_audio_version_chip_BSB").assertIsDisplayed()
        onNodeWithText("Listen · Max McLean").assertIsDisplayed()
        assertEquals(0, fetchCalls)

        onNodeWithTag("chapter_audio_version_chip_BSB").performClick()
        waitForIdle()
        onNodeWithText("Listen · Barry Hays").assertIsDisplayed()
        assertEquals(0, fetchCalls)

        onNodeWithTag("chapter_audio_play_pause").performClick()
        waitForIdle()
        assertEquals(1, fetchCalls)
        assertEquals("https://audio.example/bsb_jhn3.mp3", stubPlayer.lastPlayedUrl)
    }

    @Test
    fun quickPeekSheetRendersThreeVersionsStepsVersesIsolatesRtlAndEscalates() = runComposeUiTest {
        var currentVerse by mutableStateOf(28)
        var escalated = false
        var selectedExtra by mutableStateOf("")
        val romNiv = BibleChapterUIState(
            bookId = 45,
            chapterId = 8,
            version = "NIV",
            verses = listOf(
                BibleChapter(b = "45", c = "8", v = "27", t = "He who searches our hearts knows the mind of the Spirit."),
                BibleChapter(b = "45", c = "8", v = "28", t = "And we know that in all things God works for the good."),
                BibleChapter(b = "45", c = "8", v = "29", t = "For those God foreknew he also predestined."),
            ),
        )
        val romKjv = BibleChapterUIState(
            bookId = 45,
            chapterId = 8,
            version = "KJV",
            verses = listOf(
                BibleChapter(b = "45", c = "8", v = "27", t = "And he that searcheth the hearts knoweth."),
                BibleChapter(b = "45", c = "8", v = "28", t = "And we know that all things work together for good."),
                BibleChapter(b = "45", c = "8", v = "29", t = "For whom he did foreknow, he also did predestinate."),
            ),
        )
        val romSvd = BibleChapterUIState(
            bookId = 45,
            chapterId = 8,
            version = "SVD",
            verses = listOf(
                BibleChapter(b = "45", c = "8", v = "27", t = "ولكن الذي يفحص القلوب يعلم."),
                BibleChapter(b = "45", c = "8", v = "28", t = "ونحن نعلم أن كل الأشياء تعمل معا للخير."),
                BibleChapter(b = "45", c = "8", v = "29", t = "لأن الذين سبق فعرفهم سبق فعينهم."),
            ),
        )

        setContent {
            BibleBibleTheme {
                Box(modifier = Modifier.size(390.dp, 780.dp)) {
                    ParallelQuickPeekSheet(
                        bookName = "Romans",
                        chapter = 8,
                        verseNumber = currentVerse,
                        versions = listOf("NIV", "KJV", "SVD"),
                        availableVersions = bundledVersions,
                        chaptersByVersion = mapOf(
                            "NIV" to romNiv,
                            "KJV" to romKjv,
                            "SVD" to romSvd,
                        ),
                        loadingVersions = emptySet(),
                        errorsByVersion = emptyMap(),
                        isWideLayout = false,
                        isFullParallelActive = false,
                        canStepPrev = currentVerse > 27,
                        canStepNext = currentVerse < 29,
                        selectedFontSize = 22f,
                        onStepVerse = { delta -> currentVerse += delta },
                        onSelectCompanionVersion = { selectedExtra = it },
                        onOpenFullParallel = { escalated = true },
                        onRetryVersion = {},
                        onDismiss = {},
                    )
                }
            }
        }

        waitForIdle()
        onNodeWithTag("parallel_quick_peek_sheet").assertIsDisplayed()
        onNodeWithTag("quick_peek_reference_title").assertIsDisplayed()
        onNodeWithText("Romans 8:28").assertIsDisplayed()
        onNodeWithTag("quick_peek_card_NIV").assertIsDisplayed()
        onNodeWithTag("quick_peek_card_KJV").assertIsDisplayed()
        onNodeWithTag("quick_peek_card_SVD").assertIsDisplayed()
        assertEquals(
            LayoutDirection.Ltr,
            onNodeWithTag("quick_peek_card_content_NIV").fetchSemanticsNode().layoutInfo.layoutDirection,
        )
        assertEquals(
            LayoutDirection.Rtl,
            onNodeWithTag("quick_peek_card_content_SVD").fetchSemanticsNode().layoutInfo.layoutDirection,
        )

        onNodeWithTag("quick_peek_next_verse").performClick()
        waitForIdle()
        assertEquals(29, currentVerse)
        onNodeWithText("Romans 8:29").assertIsDisplayed()

        onNodeWithTag("quick_peek_chip_BSB").performClick()
        waitForIdle()
        assertEquals("BSB", selectedExtra)

        onNodeWithTag("quick_peek_open_full_parallel").performClick()
        waitForIdle()
        assertTrue(escalated)
    }

    @Test
    fun bottomSheetQuickPeekButtonOpensSheetOnHighlightedVerse() = runComposeUiTest {
        val romans = bundledBooks.data!!.first { it.bookId == "ROM" }
        BibleState.showHomePage = false
        BibleState.updateSelectedBook(romans)
        BibleState.updateSelectedVersion("KJV")
        BibleState.updateBibleChapter(
            listOf(
                BibleChapter(b = "45", c = "8", v = "1", t = "There is therefore now no condemnation."),
                BibleChapter(b = "45", c = "8", v = "28", t = "And we know that all things work together for good."),
            ),
            null,
            "KJV",
        )
        BibleState.focusScriptureVerse("ROM", 8, 28, 28)
        lateinit var scaffoldState: androidx.compose.material.BottomSheetScaffoldState

        setContent {
            BibleBibleTheme {
                scaffoldState = rememberBottomSheetScaffoldState(
                    bottomSheetState = rememberBottomSheetState(BottomSheetValue.Expanded)
                )
                Box(modifier = Modifier.size(440.dp, 720.dp)) {
                    BottomSheetScaffold(
                        scaffoldState = scaffoldState,
                        sheetPeekHeight = 0.dp,
                        sheetContent = {
                            BottomSheetConfigView(
                                bibleVersionsList = BibleVersions(bundledVersions),
                                showAISummary = false,
                                bottomSheetState = scaffoldState.bottomSheetState,
                                autoDismissDelayMs = 0L,
                                onInitialLoad = {},
                            )
                        },
                    ) {
                        Box(modifier = Modifier.size(440.dp, 720.dp))
                    }
                }
            }
        }

        waitForIdle()
        onNodeWithTag("bottom_sheet_quick_peek_btn").assertIsDisplayed().performClick()
        waitForIdle()
        assertTrue(BibleState.isQuickPeekOpen)
        assertEquals("ROM", BibleState.quickPeekBookId)
        assertEquals(8, BibleState.quickPeekChapter)
        assertEquals(28, BibleState.quickPeekVerseNumber)
        BibleState.showHomePage = true
    }

    @Test
    fun modeASplitCentersTargetVerseEvenWhenSecondaryLoadsAsynchronously() = runComposeUiTest {
        val romans = bundledBooks.data!!.first { it.bookId == "ROM" }
        BibleState.updateSelectedBook(romans)
        BibleState.updateSelectedVersion("NIV")
        val primaryVerses = (1..39).map { v ->
            BibleChapter(
                b = "45",
                c = "8",
                v = v.toString(),
                t = "Primary Romans chapter 8 verse $v with enough commentary words to wrap across multiple reader lines.",
            )
        }
        val secondaryVerses = (1..39).map { v ->
            BibleChapter(
                b = "45",
                c = "8",
                v = v.toString(),
                t = "Comparison Romans chapter 8 verse $v rendered asynchronously with multiple wrapped lines in bottom pane.",
            )
        }
        val primary = BibleChapterUIState(
            bookId = 45,
            chapterId = 8,
            version = "NIV",
            text = primaryVerses.joinToString(" ") { "[${it.v}] ${it.t}" },
            verses = primaryVerses,
        )
        val secondary = BibleChapterUIState(
            bookId = 45,
            chapterId = 8,
            version = "KJV",
            text = secondaryVerses.joinToString(" ") { "[${it.v}] ${it.t}" },
            verses = secondaryVerses,
        )
        var loadedSecondary by mutableStateOf<BibleChapterUIState?>(null)
        var loadingSecondary by mutableStateOf(true)

        BibleState.focusScriptureVerse("ROM", 8, 28, 28)

        setContent {
            BibleBibleTheme {
                Box(modifier = Modifier.size(390.dp, 780.dp)) {
                    ParallelScripturesView(
                        primaryChapter = primary,
                        secondaryChapter = loadedSecondary,
                        primaryVersion = "NIV",
                        secondaryVersion = "KJV",
                        secondaryLoading = loadingSecondary,
                        secondaryError = null,
                        splitRatio = 0.5f,
                        syncEnabled = true,
                        selectedFontSize = 22f,
                        onFontSizeChanged = {},
                        onSplitRatioChange = {},
                        onSplitRatioCommit = {},
                        onToggleSync = {},
                        onSwapVersions = {},
                        onRetrySecondary = {},
                    )
                }
            }
        }

        waitForIdle()
        // Primary scrolled to verse 28, while pendingTargetVerse remains active until secondary loads.
        val primaryTextTop = onNodeWithTag("parallel_primary_text").fetchSemanticsNode().positionInRoot.y
        assertTrue(primaryTextTop < -100f, "Expected primary pane to scroll down to verse 28, top=$primaryTextTop")
        assertEquals(28, BibleState.pendingTargetVerse)

        // Secondary chapter arrives asynchronously.
        loadedSecondary = secondary
        loadingSecondary = false
        waitForIdle()

        val secondaryHeaderBottom = onNodeWithTag("parallel_secondary_header").fetchSemanticsNode().boundsInRoot.bottom
        val secondaryTextTop = onNodeWithTag("parallel_secondary_text").fetchSemanticsNode().positionInRoot.y
        assertTrue(
            secondaryTextTop < secondaryHeaderBottom - 100f,
            "Expected secondary pane to scroll down to verse 28, textTop=$secondaryTextTop headerBottom=$secondaryHeaderBottom",
        )
        assertNull(BibleState.pendingTargetVerse)
    }

    @Test
    fun modeCColumnsCentersTargetVerseWhenRowsAndSecondaryLoad() = runComposeUiTest {
        val romans = bundledBooks.data!!.first { it.bookId == "ROM" }
        BibleState.updateSelectedBook(romans)
        BibleState.updateSelectedVersion("NIV")
        val primaryVerses = (1..39).map { v ->
            BibleChapter(
                b = "45",
                c = "8",
                v = v.toString(),
                t = "Primary Romans chapter 8 verse $v with multiple lines of text in tablet column.",
            )
        }
        val secondaryVerses = (1..39).map { v ->
            BibleChapter(
                b = "45",
                c = "8",
                v = v.toString(),
                t = "Comparison Romans chapter 8 verse $v with multiple lines of text in tablet column.",
            )
        }
        val primary = BibleChapterUIState(
            bookId = 45,
            chapterId = 8,
            version = "NIV",
            text = primaryVerses.joinToString(" ") { "[${it.v}] ${it.t}" },
            verses = primaryVerses,
        )
        val secondary = BibleChapterUIState(
            bookId = 45,
            chapterId = 8,
            version = "KJV",
            text = secondaryVerses.joinToString(" ") { "[${it.v}] ${it.t}" },
            verses = secondaryVerses,
        )
        var loadedSecondary by mutableStateOf<BibleChapterUIState?>(null)
        var loadingSecondary by mutableStateOf(true)

        BibleState.focusScriptureVerse("ROM", 8, 28, 28)

        setContent {
            BibleBibleTheme {
                Box(modifier = Modifier.size(720.dp, 900.dp)) {
                    ParallelScripturesView(
                        primaryChapter = primary,
                        secondaryChapter = loadedSecondary,
                        primaryVersion = "NIV",
                        secondaryVersion = "KJV",
                        secondaryLoading = loadingSecondary,
                        secondaryError = null,
                        splitRatio = 0.5f,
                        syncEnabled = true,
                        selectedFontSize = 22f,
                        onFontSizeChanged = {},
                        onSplitRatioChange = {},
                        onSplitRatioCommit = {},
                        onToggleSync = {},
                        onSwapVersions = {},
                        onRetrySecondary = {},
                    )
                }
            }
        }

        waitForIdle()
        assertEquals(28, BibleState.pendingTargetVerse)

        loadedSecondary = secondary
        loadingSecondary = false
        waitForIdle()

        onNodeWithTag("parallel_col_primary_cell_28").assertIsDisplayed()
        onNodeWithTag("parallel_col_secondary_cell_28").assertIsDisplayed()
        assertNull(BibleState.pendingTargetVerse)
    }
}
