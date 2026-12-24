package ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import data.GeminiModel
import data.bible.BibleBooksResponse
import data.bible.BibleChapter
import data.bible.BibleChapterUIState
import data.bible.BibleState
import data.bible.BibleVersion
import data.bible.BibleVersions
import data.bible.BookData
import data.bible.Chapter
import data.bible.ChapterAudioResponse
import data.bible.ChapterCount
import data.config.CloudFeatureFlagsDto
import data.config.CloudRuntimeConfigDto
import data.config.CloudSessionManager
import data.bible.json.BUNDLED_BIBLE_BOOKS_JSON
import data.bible.json.BUNDLED_BIBLE_VERSIONS_JSON
import data.gemini.CandidateDto
import data.gemini.ContentDto
import data.gemini.GeminiResponseDto
import data.gemini.PartDto
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import ui.audio.ChapterAudioMiniBar
import ui.audio.ChapterAudioStatus
import ui.audio.PlatformChapterAudioPlayer
import ui.configs.ChapterTopBar

@OptIn(ExperimentalTestApi::class)
class LicensedVersionsReaderUiTest {
    private val originalBooks = BibleState.bibleBooks
    private val originalVersions = BibleState.bibleVersions
    private val originalSelectedVersion = BibleState.selectedVersion

    @AfterTest
    fun resetState() {
        CloudSessionManager.resetForTesting()
        GeminiModel.cancelPendingSummary(preserveShowSummary = false)
        BibleState.updateBooks(originalBooks)
        BibleState.updateBibleVersions(originalVersions)
        BibleState.updateSelectedVersion(originalSelectedVersion)
        BibleState.updateBibleChapter(emptyList(), null, "KJV")
    }

    @Test
    fun chapterTopBarRendersInlineFadingVersionRailAndPreservesFullBookTitle() = runComposeUiTest {
        val versions = Json.decodeFromString<List<BibleVersion>>(BUNDLED_BIBLE_VERSIONS_JSON)
        BibleState.updateBibleVersions(BibleVersions(versions))
        BibleState.updateSelectedVersion("NIV")
        val chronBook = BookData(
            id = "2CH",
            name = "2 Chronicles",
            abbreviation = "2CH",
            chapters = listOf(Chapter(bookId = "2CH.intro"), Chapter(bookId = "2CH.1", number = "1", position = 1)),
        )
        BibleState.updateSelectedBook(chronBook)

        setContent {
            BibleBibleTheme {
                Box(modifier = Modifier.size(390.dp, 140.dp)) {
                    ChapterTopBar(
                        showHomePage = false,
                        onBackClick = {},
                        showBottomSheet = {},
                    )
                }
            }
        }

        onNodeWithText("2 Chronicles").assertIsDisplayed()
        onNodeWithTag("top_bar_version_pill").assertIsDisplayed()
        onNodeWithTag("top_bar_version_pill").performClick()
        waitForIdle()
        onNodeWithTag("version_picker_dialog").assertIsDisplayed()
        onNodeWithTag("version_picker_row_NKJV").performClick()
        waitForIdle()
        assertEquals("NKJV", BibleState.selectedVersion)
    }

    @Test
    fun bibleScripturesDisplaysExpandableFootnotesAndMandatoryAttributionLinks() = runComposeUiTest {
        val versions = Json.decodeFromString<List<BibleVersion>>(BUNDLED_BIBLE_VERSIONS_JSON)
        BibleState.updateBibleVersions(BibleVersions(versions))
        BibleState.updateSelectedVersion("NIV")
        val books = Json.decodeFromString<BibleBooksResponse>(BUNDLED_BIBLE_BOOKS_JSON)
        BibleState.updateBooks(books)
        val johnBook = books.data!!.first { it.bookId == "JHN" }
        BibleState.updateSelectedBook(johnBook)

        val chapterState = BibleChapterUIState(
            id = "43:3:niv",
            bookId = 43,
            chapterId = 3,
            text = "[16] For God so loved the world.",
            chapterList = (1L..21L).toList(),
            version = "NIV",
            verses = listOf(
                BibleChapter(
                    id = "43003016",
                    b = "43",
                    c = "3",
                    v = "16",
                    t = "For God so loved the world.",
                    f = listOf("Or gave his only Son", "Some manuscripts read one and only"),
                ),
            ),
        )

        setContent {
            BibleBibleTheme {
                Box(modifier = Modifier.size(412.dp, 900.dp)) {
                    BibleScriptures(
                        chapters = chapterState,
                        scrollState = rememberScrollState(),
                        selectedFontSize = 22f,
                        onFontSizeChanged = {},
                    )
                }
            }
        }

        onNodeWithTag("chapter_footnotes_toggle").assertIsDisplayed()
        onNodeWithText("Chapter Notes (2)").assertIsDisplayed()
        onNodeWithTag("chapter_footnotes_list").assertDoesNotExist()
        onNodeWithTag("chapter_footnotes_toggle").performClick()
        waitForIdle()
        onNodeWithTag("chapter_footnotes_list").assertIsDisplayed()
        onNodeWithText("v16: Or gave his only Son").assertIsDisplayed()

        onNodeWithTag("chapter_attribution_footer").assertDoesNotExist()
        runOnIdle {
            CloudSessionManager.applyRuntimeConfig(
                CloudRuntimeConfigDto(
                    features = CloudFeatureFlagsDto(licenseAttributionNoticesEnabled = true),
                ),
            )
        }
        waitForIdle()
        onNodeWithTag("chapter_attribution_footer").assertIsDisplayed()
        onNodeWithTag("chapter_attribution_publisher_link").assertIsDisplayed()
        onNodeWithTag("chapter_attribution_apibible_link").assertIsDisplayed()
        onNodeWithText("Powered by API.Bible").assertIsDisplayed()
    }

    @Test
    fun chapterAudioMiniBarFetchesLazilyOnlyWhenPlayTappedAndGatesOnHasAudio() {
        val versions = Json.decodeFromString<List<BibleVersion>>(BUNDLED_BIBLE_VERSIONS_JSON)
        val niv = versions.first { it.abbreviation == "NIV" }
        val nkjv = versions.first { it.abbreviation == "NKJV" }
        val bsb = versions.first { it.abbreviation == "BSB" }

        assertTrue(shouldShowChapterAudioBar(niv, showAISummary = false, sameBook = true, hasChapterText = true))
        assertTrue(shouldShowChapterAudioBar(bsb, showAISummary = false, sameBook = true, hasChapterText = true))
        assertFalse(shouldShowChapterAudioBar(nkjv, showAISummary = false, sameBook = true, hasChapterText = true))
        assertFalse(shouldShowChapterAudioBar(niv, showAISummary = true, sameBook = true, hasChapterText = true))

        var fetchCount = 0
        val stubPlayer = PlatformChapterAudioPlayer()

        runComposeUiTest {
            setContent {
                BibleBibleTheme {
                    ChapterAudioMiniBar(
                        bookId = "43",
                        chapter = 3,
                        version = niv,
                        fetchAudio = { _, _, _ ->
                            fetchCount++
                            Result.success(
                                ChapterAudioResponse(
                                    version = "NIV",
                                    bookId = 43,
                                    chapter = 3,
                                    audioUrl = "https://audio.example/jhn_003.mp3",
                                    narrator = "Max McLean",
                                )
                            )
                        },
                        player = stubPlayer,
                    )
                }
            }

            waitForIdle()
            onNodeWithTag("chapter_audio_mini_bar").assertIsDisplayed()
            onNodeWithText("Listen · Max McLean").assertIsDisplayed()
            assertEquals(0, fetchCount)

            onNodeWithTag("chapter_audio_play_pause").performClick()
            waitForIdle()
            assertEquals(1, fetchCount)
            assertEquals("https://audio.example/jhn_003.mp3", stubPlayer.lastPlayedUrl)
            assertEquals(ChapterAudioStatus.PLAYING, stubPlayer.state.value.status)
        }
    }

    @Test
    fun geminiSummaryShowsNivVersionAndBiblicaAttributionWhileKeepingNkjvMetadataOnly() = runComposeUiTest {
        val versions = Json.decodeFromString<List<BibleVersion>>(BUNDLED_BIBLE_VERSIONS_JSON)
        BibleState.updateBibleVersions(BibleVersions(versions))
        val books = Json.decodeFromString<BibleBooksResponse>(BUNDLED_BIBLE_BOOKS_JSON)
        BibleState.updateBooks(books)
        val johnBook = books.data!!.first { it.bookId == "JHN" }
        BibleState.updateSelectedBook(johnBook)
        BibleState.updateBibleChapter(
            listOf(BibleChapter(id = "43003016", b = "43", c = "3", v = "16", t = "For God so loved the world.")),
            chapterCount = ChapterCount(chapterCount = 21),
            version = "NIV",
        )
        BibleState.updateSelectedVersion("NIV")
        GeminiModel.showSummary = true
        GeminiModel.updateGeminiData(
            GeminiResponseDto(
                candidates = listOf(
                    CandidateDto(
                        content = ContentDto(
                            parts = listOf(PartDto(text = "## New Birth\nGod's love brings eternal life.")),
                        ),
                    ),
                ),
            ),
        )

        setContent {
            BibleBibleTheme {
                Box(modifier = Modifier.size(412.dp, 720.dp)) {
                    GeminiSummary(scrollState = rememberScrollState(), selectedFontSize = 20f)
                }
            }
        }

        val nivCopyright = versions.first { it.abbreviation == "NIV" }.copyright!!
        onNodeWithText("AI Chapter Summary").assertIsDisplayed()
        onNodeWithText("John 3 · NIV").assertIsDisplayed()
        onNodeWithTag("ai_summary_attribution_footer").assertIsDisplayed()
        onNodeWithText("AI-generated study aid. Verify against Scripture.").assertIsDisplayed()
        onNodeWithText(nivCopyright).assertDoesNotExist()

        runOnIdle {
            CloudSessionManager.applyRuntimeConfig(
                CloudRuntimeConfigDto(
                    features = CloudFeatureFlagsDto(licenseAttributionNoticesEnabled = true),
                ),
            )
        }
        waitForIdle()
        onNodeWithText(nivCopyright).assertIsDisplayed()

        runOnIdle {
            BibleState.updateSelectedVersion("NKJV")
        }
        waitForIdle()

        val nkjvCopyright = versions.first { it.abbreviation == "NKJV" }.copyright!!
        onNodeWithText("John 3").assertIsDisplayed()
        onNodeWithText("John 3 · NKJV").assertDoesNotExist()
        onNodeWithText("AI-generated study aid. Verify against Scripture.").assertIsDisplayed()
        onNodeWithText(nkjvCopyright).assertDoesNotExist()
    }
}
