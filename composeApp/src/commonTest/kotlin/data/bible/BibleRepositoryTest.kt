package data.bible

import data.AppHttpClientConfig
import data.config.CloudSessionManager
import data.createHttpClient
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class BibleRepositoryTest {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    @AfterTest
    fun resetState() {
        CloudSessionManager.resetForTesting()
        BibleState.updateBibleVersions(BibleVersions())
        BibleState.updateBibleChapter(emptyList(), null, "KJV")
    }

    @Test
    fun testFetchBibleChapterSuccess() = runTest {
        val mockVerses = listOf(
            BibleChapter(id = "1", b = "1", c = "1", v = "1", t = "Test Verse Content")
        )

        val mockEngine = MockEngine { _ ->
            respond(
                content = json.encodeToString(mockVerses),
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
            )
        }

        val mockClient = HttpClient(mockEngine) {
            install(ContentNegotiation) {
                json(json)
            }
        }

        val response = mockClient.get("https://test.com")
        val result = response.body<List<BibleChapter>>()

        assertEquals(1, result.size)
        assertEquals("Test Verse Content", result[0].t)
    }

    @Test
    fun testChapterCountingLogic() {
        val chapterCount = ChapterCount(chapterCount = 50)
        val version = "kjv"
        val verses = listOf(
            BibleChapter(id = "1", b = "1", c = "1", v = "1", t = "Genesis 1:1")
        )

        BibleState.updateBibleChapter(verses, chapterCount, version)

        val uiState = BibleState.bibleChapter
        assertNotNull(uiState)
        assertEquals(50L, uiState.chapterList?.size?.toLong())
        assertEquals(1, uiState.bookId)
    }

    @Test
    fun cachePolicyForVersionEnforcesTieredRules() {
        val nivPolicy = cachePolicyForVersion("NIV")
        assertEquals(VersionCacheTier.LICENSED_API_BIBLE, nivPolicy.tier)
        assertEquals(450L, nivPolicy.maxSqliteVerses)
        assertEquals(14, nivPolicy.ttlDays)
        assertTrue(nivPolicy.allowSqlite)
        assertFalse(nivPolicy.allowPrefetch)

        val nkjvPolicy = cachePolicyForVersion("NKJV")
        assertEquals(VersionCacheTier.LICENSED_API_BIBLE, nkjvPolicy.tier)
        assertEquals(450L, nkjvPolicy.maxSqliteVerses)
        assertEquals(14, nkjvPolicy.ttlDays)
        assertFalse(nkjvPolicy.allowPrefetch)

        val bsbPolicy = cachePolicyForVersion("BSB")
        assertEquals(VersionCacheTier.PUBLIC_DOMAIN_OFFLINE, bsbPolicy.tier)
        assertEquals(250_000L, bsbPolicy.maxSqliteVerses)
        assertNull(bsbPolicy.ttlDays)
        assertTrue(bsbPolicy.allowSqlite)
        assertTrue(bsbPolicy.allowPrefetch)

        val kjvPolicy = cachePolicyForVersion("KJV")
        assertEquals(VersionCacheTier.PUBLIC_DOMAIN_OFFLINE, kjvPolicy.tier)
        assertNull(kjvPolicy.ttlDays)
        assertTrue(kjvPolicy.allowPrefetch)

        val esvPolicy = cachePolicyForVersion(
            "ESV",
            BibleVersion(abbreviation = "ESV", isLicensed = true, cachePolicy = "memory_only", cacheTtlDays = 0),
        )
        assertEquals(VersionCacheTier.ESV_STRICT_MEMORY, esvPolicy.tier)
        assertEquals(0L, esvPolicy.maxSqliteVerses)
        assertFalse(esvPolicy.allowSqlite)
        assertFalse(esvPolicy.allowPrefetch)
    }

    @Test
    fun fetchChapterAudioReturnsStreamUrlAndRetriesOnUnauthorized() = runTest {
        CloudSessionManager.overrideGatewayUrlForTesting("https://biblebible-api.example.run.app")
        CloudSessionManager.sessionToken = "stale-token"
        var audioAttempts = 0
        val client = createHttpClient(
            AppHttpClientConfig(baseUrl = CloudSessionManager.gatewayHost),
            engine = MockEngine { request ->
                when (request.url.encodedPath) {
                    "/v1/auth/token" -> respond(
                        """{"sessionToken":"fresh-token-789","tokenExpiresInSeconds":3600}""",
                        HttpStatusCode.OK,
                        headersOf(HttpHeaders.ContentType, "application/json"),
                    )
                    "/v1/bible/audio" -> {
                        audioAttempts++
                        val auth = request.headers[HttpHeaders.Authorization]
                        if (auth == "Bearer fresh-token-789") {
                            respond(
                                """{"version":"NIV","bookId":43,"chapter":3,"audioUrl":"https://audio.example/jhn3.mp3","narrator":"Max McLean"}""",
                                HttpStatusCode.OK,
                                headersOf(HttpHeaders.ContentType, "application/json"),
                            )
                        } else {
                            respond(
                                """{"error":"Valid session token is required."}""",
                                HttpStatusCode.Unauthorized,
                                headersOf(HttpHeaders.ContentType, "application/json"),
                            )
                        }
                    }
                    else -> error("Unexpected path: ${request.url.encodedPath}")
                }
            },
            enableLogging = false,
        )
        try {
            val result = fetchChapterAudio(bookId = "43", chapter = 3, version = "NIV", client = client)
            assertTrue(result.isSuccess)
            assertEquals("https://audio.example/jhn3.mp3", result.getOrNull()?.audioUrl)
            assertEquals(2, audioAttempts)
            assertEquals("fresh-token-789", CloudSessionManager.sessionToken)
        } finally {
            client.close()
        }
    }

    @Test
    fun fetchBibleChapterRetriesOnUnauthorizedAfterSessionRefresh() = runTest {
        clearChapterMemoryCacheForTesting()
        purgeRetiredLicensedVersions(listOf(BibleVersion(abbreviation = "KJV")))
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        CloudSessionManager.overrideGatewayUrlForTesting("https://biblebible-api.example.run.app")
        CloudSessionManager.sessionToken = "expired-token"
        var chapterCalls = 0
        val client = createHttpClient(
            AppHttpClientConfig(baseUrl = CloudSessionManager.gatewayHost),
            engine = MockEngine { request ->
                when (request.url.encodedPath) {
                    "/v1/auth/token" -> respond(
                        """{"sessionToken":"refreshed-chapter-token","tokenExpiresInSeconds":3600}""",
                        HttpStatusCode.OK,
                        headersOf(HttpHeaders.ContentType, "application/json"),
                    )
                    "/GetChapter" -> {
                        chapterCalls++
                        if (request.headers[HttpHeaders.Authorization] == "Bearer refreshed-chapter-token") {
                            respond(
                                """[{"id":"43003016","b":"43","c":"3","v":"16","t":"For God so loved the world"}]""",
                                HttpStatusCode.OK,
                                headersOf(HttpHeaders.ContentType, "application/json"),
                            )
                        } else {
                            respond(
                                """{"error":"Valid session token is required."}""",
                                HttpStatusCode.Unauthorized,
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
            val john = BookData(id = "JHN", name = "John", chapters = listOf(Chapter(bookId = "JHN.intro"), Chapter(bookId = "JHN.3", number = "3", position = 3)))
            fetchBibleChapter(john, chapter = 3, version = "NIV", updateReadingHistory = false, client = client)
            assertEquals(2, chapterCalls)
            assertEquals("refreshed-chapter-token", CloudSessionManager.sessionToken)
            assertTrue(BibleState.bibleChapter?.text?.contains("For God so loved the world") == true)
        } finally {
            clearChapterMemoryCacheForTesting()
            purgeRetiredLicensedVersions(listOf(BibleVersion(abbreviation = "KJV")))
            client.close()
            Dispatchers.resetMain()
        }
    }
}
