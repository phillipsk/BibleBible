package ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.BottomSheetScaffold
import androidx.compose.material.BottomSheetValue
import androidx.compose.material.ExperimentalMaterialApi
import androidx.compose.material.rememberBottomSheetScaffoldState
import androidx.compose.material.rememberBottomSheetState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import data.appPrefs.AppThemeMode
import data.appPrefs.ThemePrefs
import data.bible.BibleChapter
import data.bible.BibleChapterUIState
import data.bible.BibleState
import data.bible.BibleVersion
import data.bible.BibleVersions
import data.bible.BookData
import data.bible.Chapter
import data.config.CloudFeatureFlagsDto
import data.config.CloudRuntimeConfigDto
import data.config.CloudSessionManager
import data.shorts.ShortsPrefsBacking
import ui.configs.BottomSheetConfigView
import ui.configs.ChapterTopBar
import ui.configs.computeScaledTopBarSizes
import ui.configs.resolveReaderRow2Visibility
import ui.configs.resolveTranslationCredits
import ui.parallel.ParallelQuickPeekSheet
import ui.parallel.ParallelScripturesView
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class, ExperimentalMaterialApi::class)
class ReaderTopBarThemeCreditsTest {

    private class InMemoryPrefsBacking : ShortsPrefsBacking {
        private val strings = mutableMapOf<String, String>()
        private val ints = mutableMapOf<String, Int>()
        private val longs = mutableMapOf<String, Long>()
        override fun getString(key: String): String? = strings[key]
        override fun putString(key: String, value: String) { strings[key] = value }
        override fun getInt(key: String, defaultValue: Int): Int = ints[key] ?: defaultValue
        override fun putInt(key: String, value: Int) { ints[key] = value }
        override fun getLong(key: String, defaultValue: Long): Long = longs[key] ?: defaultValue
        override fun putLong(key: String, value: Long) { longs[key] = value }
    }

    private val testVersions = listOf(
        BibleVersion(
            abbreviation = "NIV",
            version = "New International Version",
            language = "english",
            hasAudio = true,
            audioNarrator = "Max McLean",
            isLicensed = true,
            aiTextAllowed = true,
            requiresStarterLink = true,
            attributionLabel = "Biblica",
            attributionUrl = "https://www.Biblica.com",
        ),
        BibleVersion(
            abbreviation = "NKJV",
            version = "New King James Version",
            language = "english",
            hasAudio = false,
            isLicensed = true,
            aiTextAllowed = false,
            requiresStarterLink = true,
            attributionLabel = "Thomas Nelson",
            attributionUrl = "https://www.thomasnelsonbibles.com",
        ),
        BibleVersion(
            abbreviation = "BSB",
            version = "Berean Standard Bible",
            language = "english",
            hasAudio = true,
            audioNarrator = "Barry Hays",
            isLicensed = false,
            aiTextAllowed = true,
            attributionLabel = "Berean Bible",
            attributionUrl = "https://berean.bible",
        ),
        BibleVersion(
            abbreviation = "KJV",
            version = "King James Version",
            language = "english",
            isLicensed = false,
            aiTextAllowed = true,
        ),
    )

    private lateinit var prefsBacking: InMemoryPrefsBacking

    @BeforeTest
    fun setUp() {
        prefsBacking = InMemoryPrefsBacking()
        BibleState.themePrefsBackingOverrideForTesting = prefsBacking
        BibleState.updateThemeMode(AppThemeMode.SYSTEM, persist = false)
        BibleState.updateBibleVersions(BibleVersions(testVersions))
        BibleState.updateSelectedVersion("NIV")
        BibleState.resetReaderRow2Visible()
        CloudSessionManager.applyRuntimeConfig(
            CloudRuntimeConfigDto(
                features = CloudFeatureFlagsDto(
                    parallelComparisonEnabled = true,
                    licenseAttributionNoticesEnabled = false,
                ),
            ),
        )
    }

    @AfterTest
    fun tearDown() {
        BibleState.themePrefsBackingOverrideForTesting = null
        BibleState.updateThemeMode(AppThemeMode.SYSTEM, persist = false)
        BibleState.resetParallelStateForTesting()
    }

    @Test
    fun scaledTopBarMetricsClampAndScaleGently() {
        val min = computeScaledTopBarSizes(12f)
        val mid = computeScaledTopBarSizes(24f)
        val max = computeScaledTopBarSizes(40f)
        assertEquals(20f, min.titleSp, 0.001f)
        assertEquals(12.5f, min.chipSp, 0.001f)
        assertEquals(21.25f, mid.titleSp, 0.001f)
        assertEquals(13.25f, mid.chipSp, 0.001f)
        assertEquals(22.5f, max.titleSp, 0.001f)
        assertEquals(14f, max.chipSp, 0.001f)
    }

    @Test
    fun readerRow2HidesOnScrollDownAndReturnsOnlyAtScrollTop() {
        // Starts visible at top
        assertTrue(resolveReaderRow2Visibility(true, 0, 0, 120, 8))
        // Downward scroll past threshold hides Row 2
        assertFalse(resolveReaderRow2Visibility(true, 180, 100, 120, 8))
        // Minor upward scroll MUST keep Row 2 hidden
        assertFalse(resolveReaderRow2Visibility(false, 110, 180, 120, 8))
        assertFalse(resolveReaderRow2Visibility(false, 30, 110, 120, 8))
        // Returning all the way to the top brings Row 2 back
        assertTrue(resolveReaderRow2Visibility(false, 0, 30, 120, 8))
    }

    @Test
    fun themeModeDefaultsToSystemAndPersistsAcrossReload() {
        assertEquals(AppThemeMode.SYSTEM, ThemePrefs.load(prefsBacking))
        BibleState.updateThemeMode(AppThemeMode.LIGHT, backing = prefsBacking)
        assertEquals(AppThemeMode.LIGHT, ThemePrefs.load(prefsBacking))
        BibleState.updateThemeMode(AppThemeMode.DARK, backing = prefsBacking)
        assertEquals(AppThemeMode.DARK, ThemePrefs.load(prefsBacking))
        BibleState.updateThemeMode(AppThemeMode.SYSTEM, backing = prefsBacking)
        assertEquals(AppThemeMode.SYSTEM, ThemePrefs.load(prefsBacking))
    }

    @Test
    fun bundledAndCatalogCreditsIncludeAllPublishersAndApiBible() {
        val credits = resolveTranslationCredits(testVersions)
        val abbrs = credits.map { it.abbreviation }
        assertTrue("NIV" in abbrs)
        assertTrue("NKJV" in abbrs)
        assertTrue("BSB" in abbrs)
        assertTrue("KJV" in abbrs)
        assertTrue(credits.first { it.abbreviation == "NIV" }.noticeText.contains("Biblica"))
        assertTrue(credits.first { it.abbreviation == "NKJV" }.noticeText.contains("Thomas Nelson"))
        assertTrue(credits.first { it.abbreviation == "BSB" }.noticeText.contains("Berean"))
        assertTrue(credits.first { it.abbreviation == "NIV" }.showApiBibleLink)
        assertTrue(credits.first { it.abbreviation == "NKJV" }.showApiBibleLink)
    }

    @Test
    fun optionBc2PhoneAndTabletCollapseAndVersionPickerMetadata() = runComposeUiTest {
        val johnBook = BookData(
            id = "JHN",
            name = "John",
            abbreviation = "JHN",
            chapters = listOf(Chapter(bookId = "JHN.intro"), Chapter(bookId = "JHN.3", number = "3", position = 3)),
        )
        BibleState.updateSelectedBook(johnBook)

        setContent {
            BibleBibleTheme {
                Box(modifier = Modifier.size(390.dp, 140.dp)) {
                    ChapterTopBar(showHomePage = false, onBackClick = {}, showBottomSheet = {})
                }
            }
        }

        onNodeWithTag("reader_topbar_row_1").assertIsDisplayed()
        onNodeWithTag("reader_topbar_row_2").assertIsDisplayed()
        onNodeWithTag("top_bar_version_pill").assertIsDisplayed()
        onNodeWithTag("top_bar_more_btn").assertIsDisplayed()

        onNodeWithTag("top_bar_version_pill").performClick()
        waitForIdle()
        onNodeWithTag("version_picker_dialog").assertIsDisplayed()
        onNodeWithTag("version_picker_row_NKJV").assertIsDisplayed()
        onNodeWithText("English · AI notes off (license)").assertIsDisplayed()
        onNodeWithTag("version_picker_row_BSB").performClick()
        waitForIdle()
        assertEquals("BSB", BibleState.selectedVersion)
    }

    @Test
    fun settingsSheetSwitchesThemeAndOpensFullCreditsDialog() = runComposeUiTest {
        lateinit var scaffoldState: androidx.compose.material.BottomSheetScaffoldState
        setContent {
            BibleBibleTheme {
                scaffoldState = rememberBottomSheetScaffoldState(
                    bottomSheetState = rememberBottomSheetState(BottomSheetValue.Expanded),
                )
                Box(modifier = Modifier.size(440.dp, 720.dp)) {
                    BottomSheetScaffold(
                        scaffoldState = scaffoldState,
                        sheetPeekHeight = 0.dp,
                        sheetContent = {
                            BottomSheetConfigView(
                                bibleVersionsList = BibleVersions(testVersions),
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

        onNodeWithTag("bottom_sheet_scroll_container")
            .performScrollToNode(hasTestTag("theme_mode_light"))
        onNodeWithTag("theme_mode_light").performClick()
        waitForIdle()
        assertEquals(AppThemeMode.LIGHT, BibleState.themeMode)

        onNodeWithTag("bottom_sheet_scroll_container")
            .performScrollToNode(hasTestTag("bottom_sheet_translation_credits_row"))
        onNodeWithTag("bottom_sheet_translation_credits_row").performClick()
        waitForIdle()
        onNodeWithTag("translation_credits_dialog").assertIsDisplayed()
        onNodeWithTag("credit_entry_NIV").assertIsDisplayed()
        onNodeWithTag("credit_entry_NKJV").assertIsDisplayed()
        onNodeWithTag("credit_entry_BSB").assertIsDisplayed()
        onNodeWithTag("translation_credits_close_btn").performClick()
        waitForIdle()
        onNodeWithTag("translation_credits_dialog").assertDoesNotExist()
    }

    @Test
    fun quietEndOfChapterLineShowsWhenLegacyFlagIsOffAndOpensCredits() = runComposeUiTest {
        val johnBook = BookData(
            id = "JHN",
            name = "John",
            abbreviation = "JHN",
            chapters = listOf(Chapter(bookId = "JHN.intro"), Chapter(bookId = "JHN.3", number = "3", position = 3)),
        )
        BibleState.updateSelectedBook(johnBook)
        val chapterState = BibleChapterUIState(
            id = "43:3:niv",
            bookId = 43,
            chapterId = 3,
            text = "[16] For God so loved the world.",
            chapterList = listOf(3L),
            version = "NIV",
            verses = listOf(
                BibleChapter(id = "43003016", b = "43", c = "3", v = "16", t = "For God so loved the world."),
            ),
        )

        setContent {
            BibleBibleTheme {
                Box(modifier = Modifier.size(412.dp, 800.dp)) {
                    BibleScriptures(
                        chapters = chapterState,
                        scrollState = rememberScrollState(),
                        selectedFontSize = 22f,
                        onFontSizeChanged = {},
                    )
                }
            }
        }

        onNodeWithTag("chapter_attribution_footer").assertDoesNotExist()
        onNodeWithTag("chapter_quiet_attribution_line").assertIsDisplayed()
        onNodeWithText("NIV · Biblica · API.Bible").assertIsDisplayed()
        onNodeWithTag("chapter_quiet_attribution_line").performClick()
        waitForIdle()
        onNodeWithTag("translation_credits_dialog").assertIsDisplayed()
    }

    @Test
    fun warmLightUsesSoftLinenPalette() {
        assertEquals(Color(0xFFF4EFE6), WarmLightBibleColors.background)
        assertEquals(Color(0xFFEFEAE0), WarmLightBibleColors.topBarBg)
        assertEquals(Color(0xFF825206), WarmLightBibleColors.gold)
        assertEquals(Color(0xFFA32C2C), WarmLightBibleColors.coral)
    }

    @Test
    fun quickPeekInteractiveTargetsMeet48dpMinimum() = runComposeUiTest {
        val sampleChapter = BibleChapterUIState(
            id = "43:3:niv",
            bookId = 43,
            chapterId = 3,
            text = "[16] For God so loved the world.",
            chapterList = listOf(3L),
            version = "NIV",
            verses = listOf(
                BibleChapter(id = "43003016", b = "43", c = "3", v = "16", t = "For God so loved the world."),
            ),
        )
        setContent {
            BibleBibleTheme(themeMode = AppThemeMode.LIGHT) {
                Box(modifier = Modifier.size(390.dp, 844.dp)) {
                    ParallelQuickPeekSheet(
                        bookName = "John",
                        chapter = 3,
                        verseNumber = 16,
                        versions = listOf("NIV", "KJV"),
                        availableVersions = testVersions,
                        chaptersByVersion = mapOf("NIV" to sampleChapter, "KJV" to sampleChapter.copy(version = "KJV")),
                        loadingVersions = emptySet(),
                        errorsByVersion = emptyMap(),
                        isWideLayout = false,
                        isFullParallelActive = false,
                        canStepPrev = true,
                        canStepNext = true,
                        selectedFontSize = 22f,
                        onStepVerse = {},
                        onSelectCompanionVersion = {},
                        onOpenFullParallel = {},
                        onRetryVersion = {},
                        onDismiss = {},
                    )
                }
            }
        }

        waitForIdle()
        listOf(
            "quick_peek_prev_verse",
            "quick_peek_next_verse",
            "quick_peek_open_full_parallel",
            "quick_peek_close_btn",
            "quick_peek_chip_NIV",
        ).forEach { tag ->
            val bounds = onNodeWithTag(tag).getUnclippedBoundsInRoot()
            assertTrue(bounds.height >= 48.dp, "Expected $tag height >= 48.dp, got ${bounds.height}")
        }
    }

    @Test
    fun parallelSplitDividerAndTabletColumnSwapMeet48dpMinimum() = runComposeUiTest {
        val sampleChapter = BibleChapterUIState(
            id = "43:3:niv",
            bookId = 43,
            chapterId = 3,
            text = "[1] In the beginning.",
            chapterList = listOf(3L),
            version = "NIV",
            verses = listOf(
                BibleChapter(id = "43003001", b = "43", c = "3", v = "1", t = "In the beginning."),
            ),
        )
        setContent {
            BibleBibleTheme(themeMode = AppThemeMode.LIGHT) {
                Box(modifier = Modifier.size(390.dp, 800.dp)) {
                    ParallelScripturesView(
                        primaryChapter = sampleChapter,
                        secondaryChapter = sampleChapter.copy(version = "KJV"),
                        primaryVersion = "NIV",
                        secondaryVersion = "KJV",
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
        listOf("parallel_split_divider", "parallel_sync_toggle", "parallel_divider_swap_btn").forEach { tag ->
            val bounds = onNodeWithTag(tag).getUnclippedBoundsInRoot()
            assertTrue(bounds.height >= 48.dp, "Expected $tag height >= 48.dp, got ${bounds.height}")
        }
    }

    @Test
    fun parallelTabletColumnHeaderSwapMeets56x48dpMinimum() = runComposeUiTest {
        val sampleChapter = BibleChapterUIState(
            id = "43:3:niv",
            bookId = 43,
            chapterId = 3,
            text = "[1] In the beginning.",
            chapterList = listOf(3L),
            version = "NIV",
            verses = listOf(
                BibleChapter(id = "43003001", b = "43", c = "3", v = "1", t = "In the beginning."),
            ),
        )
        setContent {
            BibleBibleTheme(themeMode = AppThemeMode.LIGHT) {
                Box(modifier = Modifier.size(720.dp, 800.dp)) {
                    ParallelScripturesView(
                        primaryChapter = sampleChapter,
                        secondaryChapter = sampleChapter.copy(version = "KJV"),
                        primaryVersion = "NIV",
                        secondaryVersion = "KJV",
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
        val swapBounds = onNodeWithTag("parallel_columns_swap_btn").getUnclippedBoundsInRoot()
        assertTrue(swapBounds.height >= 48.dp, "Expected swap height >= 48.dp, got ${swapBounds.height}")
        assertTrue(swapBounds.width >= 56.dp, "Expected swap width >= 56.dp, got ${swapBounds.width}")
    }
}
