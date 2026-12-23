package data.bible

import data.AppHttpClientConfig
import data.appPrefs.PARALLEL_SPLIT_RATIO_DEFAULT
import data.appPrefs.PARALLEL_SPLIT_RATIO_MAX
import data.appPrefs.PARALLEL_SPLIT_RATIO_MIN
import data.appPrefs.ParallelComparisonPrefs
import data.bible.json.BUNDLED_BIBLE_VERSIONS_JSON
import data.config.CloudSessionManager
import data.createHttpClient
import data.shorts.InMemoryShortsPrefsBacking
import email.kevinphillips.biblebible.cache.DriverFactory
import email.kevinphillips.biblebible.db.BibleBibleDatabase
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import ui.parallel.ParallelPaneId
import ui.parallel.ParallelScrollSyncCoordinator
import ui.parallel.computeCenteredLazyItemOffset
import ui.parallel.computeSyncedScrollOffset
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ParallelComparisonLogicTest {
    private val originalBooks = BibleState.bibleBooks
    private val originalVersions = BibleState.bibleVersions
    private val originalSelectedVersion = BibleState.selectedVersion

    private lateinit var testBacking: InMemoryShortsPrefsBacking
    private lateinit var bundledVersions: List<BibleVersion>

    @BeforeTest
    fun setUp() {
        testBacking = InMemoryShortsPrefsBacking()
        BibleState.parallelPrefsBackingOverrideForTesting = testBacking
        bundledVersions = Json.decodeFromString(BUNDLED_BIBLE_VERSIONS_JSON)
        BibleState.updateBibleVersions(BibleVersions(bundledVersions))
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
    fun costSmartSecondaryDefaultsAvoidDoubleLicensedCalls() {
        assertEquals("KJV", defaultSecondaryVersionFor("NIV", bundledVersions))
        assertEquals("KJV", defaultSecondaryVersionFor("NKJV", bundledVersions))
        assertEquals("BSB", defaultSecondaryVersionFor("KJV", bundledVersions))
        assertEquals("KJV", defaultSecondaryVersionFor("BSB", bundledVersions))
        assertEquals("KJV", defaultSecondaryVersionFor("SVD", bundledVersions))

        val withoutBsb = bundledVersions.filterNot { it.abbreviation == "BSB" }
        assertEquals("NIV", defaultSecondaryVersionFor("KJV", withoutBsb))
    }

    @Test
    fun parallelComparisonPrefsClampSplitRatioAndRoundTripWithoutSqlMigration() {
        val initial = ParallelComparisonPrefs.load(testBacking)
        assertFalse(initial.enabled)
        assertEquals("", initial.secondaryVersion)
        assertEquals(PARALLEL_SPLIT_RATIO_DEFAULT, initial.splitRatio)
        assertTrue(initial.syncEnabled)

        ParallelComparisonPrefs.saveEnabled(true, testBacking)
        ParallelComparisonPrefs.saveSecondaryVersion("nkjv", testBacking)
        ParallelComparisonPrefs.saveSplitRatio(0.05f, testBacking)
        ParallelComparisonPrefs.saveSyncEnabled(false, testBacking)

        val reloadedLow = ParallelComparisonPrefs.load(testBacking)
        assertTrue(reloadedLow.enabled)
        assertEquals("NKJV", reloadedLow.secondaryVersion)
        assertEquals(PARALLEL_SPLIT_RATIO_MIN, reloadedLow.splitRatio)
        assertFalse(reloadedLow.syncEnabled)

        ParallelComparisonPrefs.saveSplitRatio(0.95f, testBacking)
        assertEquals(PARALLEL_SPLIT_RATIO_MAX, ParallelComparisonPrefs.load(testBacking).splitRatio)

        ParallelComparisonPrefs.saveSplitRatio(Float.NaN, testBacking)
        assertEquals(PARALLEL_SPLIT_RATIO_DEFAULT, ParallelComparisonPrefs.load(testBacking).splitRatio)
    }

    @Test
    fun bibleStateAutoSwapsWhenSelectingDuplicateInEitherSlotAndSwapsLoadedChapters() {
        BibleState.updateSelectedVersion("NIV")
        BibleState.setParallelEnabled(true)
        assertTrue(BibleState.isParallelModeActive)
        assertEquals("KJV", BibleState.resolvedSecondaryVersion())

        val nivVerses = listOf(BibleChapter(id = "43003016", b = "43", c = "3", v = "16", t = "For God so loved the world"))
        val kjvVerses = listOf(BibleChapter(id = "43003016", b = "43", c = "3", v = "16", t = "For God so loved the world, that he gave"))
        BibleState.updateBibleChapter(nivVerses, ChapterCount(21), "NIV")
        BibleState.updateParallelSecondaryChapter(kjvVerses, ChapterCount(21), "KJV")

        // Picking primary in comparison slot auto-swaps both versions and cached chapters.
        val primaryChanged = BibleState.updateSecondaryVersion("NIV")
        assertTrue(primaryChanged)
        assertEquals("KJV", BibleState.selectedVersion)
        assertEquals("NIV", BibleState.resolvedSecondaryVersion())
        assertEquals("KJV", BibleState.bibleChapter?.version)
        assertEquals("NIV", BibleState.parallelSecondaryChapter?.version)

        // Picking secondary in primary slot auto-swaps back cleanly.
        BibleState.updateSelectedVersion("NIV")
        assertEquals("NIV", BibleState.selectedVersion)
        assertEquals("KJV", BibleState.resolvedSecondaryVersion())
        assertEquals("NIV", BibleState.bibleChapter?.version)
        assertEquals("KJV", BibleState.parallelSecondaryChapter?.version)

        val (swappedPrimary, swappedSecondary) = BibleState.swapParallelVersions()
        assertEquals("KJV", swappedPrimary)
        assertEquals("NIV", swappedSecondary)
        assertEquals("KJV", BibleState.bibleChapter?.version)
        assertEquals("NIV", BibleState.parallelSecondaryChapter?.version)
    }

    @Test
    fun parallelAiTextGuardBlocksWhenEitherPaneDisallowsAiText() {
        BibleState.updateSelectedVersion("KJV")
        BibleState.setParallelEnabled(true)
        assertEquals("BSB", BibleState.resolvedSecondaryVersion())
        assertTrue(BibleState.isParallelAiTextAllowed())

        BibleState.updateSecondaryVersion("NIV")
        assertTrue(BibleState.isParallelAiTextAllowed())

        BibleState.updateSelectedVersion("NIV")
        BibleState.updateSecondaryVersion("KJV")
        assertTrue(BibleState.isParallelAiTextAllowed())

        BibleState.updateSecondaryVersion("NKJV")
        assertFalse(BibleState.isParallelAiTextAllowed())

        BibleState.updateSelectedVersion("NKJV")
        BibleState.updateSecondaryVersion("KJV")
        assertFalse(BibleState.isParallelAiTextAllowed())

        BibleState.updateSelectedVersion("KJV")
        BibleState.updateSecondaryVersion("NKJV")
        assertFalse(BibleState.isParallelAiTextAllowed())

        BibleState.setParallelEnabled(false)
        BibleState.updateSelectedVersion("KJV")
        assertTrue(BibleState.isParallelAiTextAllowed())
    }

    @Test
    fun alignParallelVersesKeysByVerseOrdinalForOmittedBbePlaceholders() {
        val niv = BibleChapterUIState(
            bookId = 40,
            chapterId = 17,
            version = "NIV",
            text = "[20] He replied [21] Howbeit omitted note [22] When they came together",
            verses = listOf(
                BibleChapter(b = "40", c = "17", v = "20", t = "He replied, Because you have so little faith."),
                BibleChapter(b = "40", c = "17", v = "21", t = "Verse 21 footnote text."),
                BibleChapter(b = "40", c = "17", v = "22", t = "When they came together in Galilee."),
            ),
        )
        val bbe = BibleChapterUIState(
            bookId = 40,
            chapterId = 17,
            version = "BBE",
            text = "[20] And he said to them [22] And while they were going about",
            verses = listOf(
                BibleChapter(b = "40", c = "17", v = "20", t = "And he said to them, Because of your little faith."),
                BibleChapter(b = "40", c = "17", v = "21", t = "[]"),
                BibleChapter(b = "40", c = "17", v = "22", t = "And while they were going about in Galilee."),
            ),
        )

        val aligned = alignParallelVerses(niv, bbe)
        assertEquals(listOf(20, 21, 22), aligned.map { it.verseNumber })
        assertNotNull(aligned[0].primaryVerse)
        assertNotNull(aligned[0].secondaryVerse)
        assertNotNull(aligned[1].primaryVerse)
        assertNull(aligned[1].secondaryVerse)
        assertEquals("And while they were going about in Galilee.", aligned[2].secondaryVerse?.t)
    }

    @Test
    fun combineParallelFootnotesPrefixesVersionAndSortsByVerseOrdinal() {
        val nivVerses = listOf(
            BibleChapter(v = "16", t = "For God", f = listOf("Or gave his one and only Son")),
            BibleChapter(v = "3", t = "Born again", f = listOf("Also means from above")),
        )
        val nkjvVerses = listOf(
            BibleChapter(v = "16", t = "For God", f = listOf("NU reads only begotten Son")),
        )

        val notes = combineParallelFootnotes("NIV", nivVerses, "NKJV", nkjvVerses)
        assertEquals(
            listOf(
                "NIV v3: Also means from above",
                "NIV v16: Or gave his one and only Son",
                "NKJV v16: NU reads only begotten Son",
            ),
            notes.map { it.formatted },
        )
    }

    @Test
    fun resolveParallelAudioSelectionHandlesSingleDualAndPreferredSwitcher() {
        val niv = bundledVersions.first { it.abbreviation == "NIV" }
        val nkjv = bundledVersions.first { it.abbreviation == "NKJV" }
        val bsb = bundledVersions.first { it.abbreviation == "BSB" }
        val kjv = bundledVersions.first { it.abbreviation == "KJV" }

        val nivKjv = resolveParallelAudioSelection(niv, kjv, parallelActive = true, preferredAudioVersion = null)
        assertEquals("NIV", nivKjv.activeVersion?.shortChipLabel)
        assertEquals(listOf("NIV"), nivKjv.availableAudioVersions.map { it.shortChipLabel })

        val kjvBsb = resolveParallelAudioSelection(kjv, bsb, parallelActive = true, preferredAudioVersion = null)
        assertEquals("BSB", kjvBsb.activeVersion?.shortChipLabel)

        val nivBsbDefault = resolveParallelAudioSelection(niv, bsb, parallelActive = true, preferredAudioVersion = null)
        assertEquals("NIV", nivBsbDefault.activeVersion?.shortChipLabel)
        assertEquals(listOf("NIV", "BSB"), nivBsbDefault.availableAudioVersions.map { it.shortChipLabel })

        val nivBsbPreferred = resolveParallelAudioSelection(niv, bsb, parallelActive = true, preferredAudioVersion = "BSB")
        assertEquals("BSB", nivBsbPreferred.activeVersion?.shortChipLabel)

        val nkjvKjv = resolveParallelAudioSelection(nkjv, kjv, parallelActive = true, preferredAudioVersion = "NIV")
        assertNull(nkjvKjv.activeVersion)
        assertTrue(nkjvKjv.availableAudioVersions.isEmpty())
    }

    @Test
    fun syncScrollOffsetUsesVerseAnchorsAndRatioFallbackWithoutFeedbackLoop() = runTest {
        val sourceVerseTops = mapOf(1 to 0f, 2 to 100f, 3 to 300f)
        val targetVerseTops = mapOf(1 to 0f, 2 to 140f, 3 to 380f)

        val midVerse2 = computeSyncedScrollOffset(
            sourceScroll = 200,
            sourceMaxScroll = 500,
            targetMaxScroll = 700,
            sourceVerseTops = sourceVerseTops,
            targetVerseTops = targetVerseTops,
        )
        // Halfway between verse 2 (100f) and verse 3 (300f) maps halfway between 140f and 380f => 260
        assertEquals(260, midVerse2)

        val fallbackOffset = computeSyncedScrollOffset(
            sourceScroll = 250,
            sourceMaxScroll = 500,
            targetMaxScroll = 800,
            sourceVerseTops = emptyMap(),
            targetVerseTops = emptyMap(),
        )
        assertEquals(400, fallbackOffset)

        val coordinator = ParallelScrollSyncCoordinator()
        coordinator.onUserScrollStateChanged(ParallelPaneId.PRIMARY, true)
        assertTrue(coordinator.shouldSyncFrom(ParallelPaneId.PRIMARY))
        assertFalse(coordinator.shouldSyncFrom(ParallelPaneId.SECONDARY))

        coordinator.runProgrammaticScroll(ParallelPaneId.SECONDARY, 260) { offset ->
            assertFalse(coordinator.shouldSyncFrom(ParallelPaneId.SECONDARY))
            offset
        }
        assertTrue(coordinator.consumeExpectedProgrammaticValue(ParallelPaneId.SECONDARY, 260))
        assertFalse(coordinator.consumeExpectedProgrammaticValue(ParallelPaneId.SECONDARY, 260))
    }

    @Test
    fun fetchParallelChapterLoadsConcurrentlyPreservingCachePolicyAnd401Refresh() = runTest {
        fun clearTestChapterCache() {
            runCatching {
                DriverFactory.createDriver()?.let { driver ->
                    val queries = BibleBibleDatabase(driver).bibleBibleDatabaseQueries
                    queries.deleteChapterVerses("43", "3", "niv")
                    queries.deleteChapterVerses("43", "3", "kjv")
                    queries.deleteOrphanChapterFormatMeta()
                }
            }
        }
        clearChapterMemoryCacheForTesting()
        purgeRetiredLicensedVersions(listOf(BibleVersion(abbreviation = "KJV")))
        clearTestChapterCache()
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        CloudSessionManager.overrideGatewayUrlForTesting("https://biblebible-api.example.run.app")
        CloudSessionManager.sessionToken = "stale-parallel-token"

        val nivPolicy = cachePolicyForVersion("NIV")
        assertEquals(VersionCacheTier.LICENSED_API_BIBLE, nivPolicy.tier)
        assertEquals(450L, nivPolicy.maxSqliteVerses)
        assertEquals(14, nivPolicy.ttlDays)
        assertFalse(nivPolicy.allowPrefetch)

        val kjvPolicy = cachePolicyForVersion("KJV")
        assertEquals(VersionCacheTier.PUBLIC_DOMAIN_OFFLINE, kjvPolicy.tier)
        assertTrue(kjvPolicy.allowPrefetch)

        val requestedVersionsMutex = Mutex()
        val requestedVersions = mutableListOf<String>()
        val client = createHttpClient(
            AppHttpClientConfig(baseUrl = CloudSessionManager.gatewayHost),
            engine = MockEngine { request ->
                when (request.url.encodedPath) {
                    "/v1/auth/token" -> respond(
                        """{"sessionToken":"fresh-parallel-token","tokenExpiresInSeconds":3600}""",
                        HttpStatusCode.OK,
                        headersOf(HttpHeaders.ContentType, "application/json"),
                    )
                    "/GetChapter" -> {
                        val ver = request.url.parameters["versionId"].orEmpty()
                        requestedVersionsMutex.withLock { requestedVersions += ver }
                        val auth = request.headers[HttpHeaders.Authorization]
                        if (ver == "niv" && auth != "Bearer fresh-parallel-token") {
                            respond(
                                """{"error":"Unauthorized"}""",
                                HttpStatusCode.Unauthorized,
                                headersOf(HttpHeaders.ContentType, "application/json"),
                            )
                        } else {
                            val text = if (ver == "niv") "NIV God so loved" else "KJV God so loved"
                            respond(
                                """[{"id":"43003016","b":"43","c":"3","v":"16","t":"$text"}]""",
                                HttpStatusCode.OK,
                                headersOf(HttpHeaders.ContentType, "application/json"),
                            )
                        }
                    }
                    "/GetChapterCount" -> respond(
                        """{"chapterCount":21}""",
                        HttpStatusCode.OK,
                        headersOf(HttpHeaders.ContentType, "application/json"),
                    )
                    else -> error("Unexpected path: ${request.url.encodedPath}")
                }
            },
            enableLogging = false,
        )

        try {
            val john = BookData(
                id = "JHN",
                name = "John",
                chapters = listOf(Chapter(bookId = "JHN.intro"), Chapter(bookId = "JHN.3", number = "3", position = 3)),
            )
            fetchParallelChapter(
                book = john,
                chapter = 3,
                primaryVersion = "NIV",
                secondaryVersion = "KJV",
                updateReadingHistory = false,
                client = client,
            )
            assertEquals("NIV", BibleState.bibleChapter?.version)
            assertEquals("KJV", BibleState.parallelSecondaryChapter?.version)
            assertTrue(BibleState.bibleChapter?.text?.contains("NIV God so loved") == true)
            assertTrue(BibleState.parallelSecondaryChapter?.text?.contains("KJV God so loved") == true)
            assertTrue(requestedVersions.contains("niv"))
            assertTrue(requestedVersions.contains("kjv"))
        } finally {
            clearChapterMemoryCacheForTesting()
            purgeRetiredLicensedVersions(listOf(BibleVersion(abbreviation = "KJV")))
            clearTestChapterCache()
            client.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun quickPeekHelpersResolvePublicDomainThirdSlotTargetVerseAndAdjacentSteps() {
        assertEquals(
            listOf("NIV", "KJV", "BSB"),
            resolveQuickPeekVersions("NIV", "KJV", "", bundledVersions),
        )
        assertEquals(
            listOf("NIV", "KJV", "RV1909"),
            resolveQuickPeekVersions("NIV", "KJV", "rv1909", bundledVersions),
        )

        val verses = listOf(
            BibleChapter(b = "40", c = "17", v = "20", t = "Faith"),
            BibleChapter(b = "40", c = "17", v = "21", t = "[]"),
            BibleChapter(b = "40", c = "17", v = "22", t = "Galilee"),
        )
        val chapterState = BibleChapterUIState(
            bookId = 40,
            chapterId = 17,
            version = "BBE",
            verses = verses,
        )
        assertNotNull(extractVerseFromChapter(chapterState, 20))
        assertNull(extractVerseFromChapter(chapterState, 21))
        assertEquals(28, resolveQuickPeekTargetVerse(28..28, 5, verses))
        assertEquals(5, resolveQuickPeekTargetVerse(null, 5, verses))
        assertEquals(20, resolveQuickPeekTargetVerse(null, null, verses))

        // Stepping skips omitted placeholder verse 21 and clamps at bounds.
        assertEquals(22, adjacentQuickPeekVerse(20, 1, verses))
        assertEquals(20, adjacentQuickPeekVerse(22, -1, verses))
        assertNull(adjacentQuickPeekVerse(20, -1, verses))
        assertNull(adjacentQuickPeekVerse(22, 1, verses))

        assertEquals(-250, computeCenteredLazyItemOffset(viewportHeightPx = 600, itemHeightPx = 100))
        assertEquals(0, computeCenteredLazyItemOffset(viewportHeightPx = 100, itemHeightPx = 200))
    }
}
