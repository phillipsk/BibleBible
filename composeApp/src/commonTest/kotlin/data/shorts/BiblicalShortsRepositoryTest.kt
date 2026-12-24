package data.shorts

import data.AppHttpClientConfig
import data.config.CloudSessionManager
import data.createHttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BiblicalShortsRepositoryTest {

    @AfterTest
    fun resetGateway() {
        CloudSessionManager.resetForTesting()
    }

    @Test
    fun defaultCatalogContainsCuratedSubThirtySecondShortsWithValidCategories() {
        val catalog = defaultBiblicalShortsCatalog("https://biblebible.example.run.app")
        assertEquals(24, catalog.size)
        assertEquals(24, catalog.map { it.id }.toSet().size)

        val validCategories = biblicalShortsCategories.filter { it != "All" }.toSet()
        catalog.forEachIndexed { idx, item ->
            assertEquals(idx + 1, item.order)
            assertTrue(item.durationSeconds in 15..29, "Duration out of range for ${item.id}")
            assertTrue(item.bodyDurationSeconds != null && item.bodyDurationSeconds > 0.0, "Missing bodyDurationSeconds for ${item.id}")
            assertEquals(2.5, item.promoEndCardSeconds)
            assertTrue(item.bookId in 1..66, "Book ID out of range for ${item.id}")
            assertTrue(item.chapter >= 1 && item.verse >= 1)
            assertTrue(item.lesson.isNotBlank())
            assertTrue(item.narrative.isNotBlank())
            assertTrue(item.scriptureReference.isNotBlank())
            assertTrue(item.category in validCategories, "Category ${item.category} missing for ${item.id}")
            assertEquals(3, item.scenes.size)
            assertTrue(
                item.videoUrl.startsWith("https://"),
                "Expected HTTPS GCS or gateway URL for ${item.id}, got ${item.videoUrl}",
            )
        }

        // Every displayed category chip has at least one matching Bible clip
        val repo = BiblicalShortsRepository()
        validCategories.forEach { category ->
            assertTrue(
                repo.filterByCategory(catalog, category).isNotEmpty(),
                "Category $category must map to at least one clip",
            )
        }
    }

    @Test
    fun repositoryFetchesFromGatewayCachesAndFiltersByCategory() = runTest {
        CloudSessionManager.overrideGatewayUrlForTesting("https://biblebible.example.run.app")
        val sampleShorts = defaultBiblicalShortsCatalog("https://biblebible.example.run.app")
        var networkCalls = 0
        val client = createHttpClient(
            AppHttpClientConfig(baseUrl = CloudSessionManager.gatewayHost),
            engine = MockEngine { request ->
                networkCalls++
                assertEquals("/GetBiblicalShorts", request.url.encodedPath)
                respond(
                    Json.encodeToString(
                        BiblicalShortsFeedDto(
                            schemaVersion = 1,
                            totalCount = sampleShorts.size,
                            maxDurationSeconds = 30,
                            categories = biblicalShortsCategories.drop(1),
                            shorts = sampleShorts,
                        )
                    ),
                    HttpStatusCode.OK,
                    headersOf(HttpHeaders.ContentType, "application/json"),
                )
            },
        )

        try {
            val repo = BiblicalShortsRepository(
                fetch = { fetchBiblicalShortsFeed(client) },
            )
            val first = repo.getShorts()
            val second = repo.getShorts()
            assertEquals(24, first.size)
            assertEquals(24, second.size)
            assertEquals(1, networkCalls)

            val faithOnly = repo.filterByCategory(first, "Faith & Courage")
            assertEquals(6, faithOnly.size)
            assertTrue(faithOnly.all { it.category == "Faith & Courage" })
            assertEquals(24, repo.filterByCategory(first, "All").size)
        } finally {
            client.close()
        }
    }

    @Test
    fun repositoryFallsBackToOfflineCatalogOnNetworkFailure() = runTest {
        val repo = BiblicalShortsRepository(
            fetch = { throw IllegalStateException("Offline") },
            fallbackProvider = { defaultBiblicalShortsCatalog("") },
        )
        val shorts = repo.getShorts()
        assertEquals(24, shorts.size)
        assertEquals("01-col3-bond-that-holds", shorts.first().id)
        assertEquals(null, repo.peekCachedRemoteShorts())
    }

    @Test
    fun fallbackResultDoesNotPoisonCacheAndSubsequentFetchRecoversRemoteCatalog() = runTest {
        val baseCatalog = defaultBiblicalShortsCatalog("https://biblebible.example.run.app")
        val promoted = baseCatalog.first().copy(
            id = "tr-01-genesis35-strange-gods",
            order = 1,
            priority = 100,
            publishedAt = "2026-12-23",
        )
        var attempts = 0
        val repo = BiblicalShortsRepository(
            fetch = {
                attempts++
                if (attempts == 1) throw IllegalStateException("Transient network error")
                BiblicalShortsFeedDto(shorts = listOf(promoted) + baseCatalog)
            },
            fallbackProvider = { baseCatalog },
        )

        val first = repo.getShorts()
        assertEquals(24, first.size)
        assertEquals(1, attempts)
        assertEquals(null, repo.peekCachedRemoteShorts())

        val second = repo.getShorts()
        assertEquals(25, second.size)
        assertEquals("tr-01-genesis35-strange-gods", second.first().id)
        assertEquals(100, second.first().priority)
        assertEquals("2026-12-23", second.first().publishedAt)
        assertEquals(2, attempts)
        assertEquals(25, repo.peekCachedRemoteShorts()?.size)
    }

    @Test
    fun forceRefreshUpdatesCachedRemoteCatalogAndKeepsPreviousRemoteOnFailure() = runTest {
        val json = Json { ignoreUnknownKeys = true }
        val baseCatalog = defaultBiblicalShortsCatalog("https://biblebible.example.run.app")
        val initialRemote = baseCatalog.take(2)
        val promotedRemote = listOf(
            baseCatalog.last().copy(
                id = "tr-02-joshua7-every-treasure",
                order = 1,
                priority = 100,
                publishedAt = "2026-12-23",
            ),
        ) + initialRemote

        var phase = 0
        val repo = BiblicalShortsRepository(
            fetch = {
                phase++
                when (phase) {
                    1 -> BiblicalShortsFeedDto(shorts = initialRemote)
                    2 -> {
                        val raw = """
                            {
                              "schemaVersion": 1,
                              "totalCount": 3,
                              "maxDurationSeconds": 45,
                              "categories": ["Faith & Courage"],
                              "shorts": ${json.encodeToString(promotedRemote)}
                            }
                        """.trimIndent()
                        json.decodeFromString<BiblicalShortsFeedDto>(raw)
                    }
                    else -> throw IllegalStateException("Offline during refresh")
                }
            },
            fallbackProvider = { baseCatalog },
        )

        val first = repo.getShorts()
        assertEquals(2, first.size)

        val refreshed = repo.getShorts(forceRefresh = true)
        assertEquals(3, refreshed.size)
        assertEquals("tr-02-joshua7-every-treasure", refreshed.first().id)
        assertEquals(100, refreshed.first().priority)
        assertEquals("2026-12-23", refreshed.first().publishedAt)

        val failedRefresh = repo.getShorts(forceRefresh = true)
        assertEquals(3, failedRefresh.size)
        assertEquals("tr-02-joshua7-every-treasure", failedRefresh.first().id)
    }
}
