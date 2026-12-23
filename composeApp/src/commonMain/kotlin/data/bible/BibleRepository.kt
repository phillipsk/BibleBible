package data.bible

import data.GeminiModel
import data.analytics.AnalyticsTracker
import data.bible.json.BUNDLED_BIBLE_BOOKS_JSON
import data.bible.json.BUNDLED_BIBLE_VERSIONS_JSON
import data.config.CloudSessionManager
import data.httpClientCloudGateway
import email.kevinphillips.biblebible.cache.DriverFactory
import email.kevinphillips.biblebible.db.BibleBibleDatabase
import email.kevinphillips.biblebible.db.SelectReadingHistory
import io.github.aakira.napier.Napier
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.ClientRequestException
import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.io.IOException
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

const val DATABASE_RETENTION = 250_000L
const val DATABASE_RETENTION_READING_HISTORY = 500L
internal const val CHAPTER_MEMORY_CACHE_MAX_ENTRIES = 48
internal const val LICENSED_VERSION_SQLITE_MAX_VERSES = 450L
internal const val LICENSED_VERSION_DEFAULT_TTL_DAYS = 14
private const val MILLIS_PER_DAY = 86_400_000L
private val KNOWN_LICENSED_VERSIONS = setOf("NIV", "NKJV", "NLT", "ESV")

internal enum class VersionCacheTier {
    PUBLIC_DOMAIN_OFFLINE,
    LICENSED_API_BIBLE,
    ESV_STRICT_MEMORY,
}

internal data class VersionCachePolicy(
    val tier: VersionCacheTier,
    val maxSqliteVerses: Long,
    val ttlDays: Int?,
    val allowSqlite: Boolean,
    val allowPrefetch: Boolean,
)

internal fun cachePolicyForVersion(
    versionAbbr: String,
    metadata: BibleVersion? = BibleState.versionMetadata(versionAbbr),
): VersionCachePolicy {
    val normalized = versionAbbr.trim().uppercase()
    if (metadata?.cachePolicy == "memory_only" || normalized == "ESV") {
        return VersionCachePolicy(
            tier = VersionCacheTier.ESV_STRICT_MEMORY,
            maxSqliteVerses = 0L,
            ttlDays = 0,
            allowSqlite = false,
            allowPrefetch = false,
        )
    }
    if (
        metadata?.isLicensed == true ||
        metadata?.cachePolicy == "licensed_30d" ||
        normalized in setOf("NIV", "NKJV", "NLT")
    ) {
        return VersionCachePolicy(
            tier = VersionCacheTier.LICENSED_API_BIBLE,
            maxSqliteVerses = LICENSED_VERSION_SQLITE_MAX_VERSES,
            ttlDays = (metadata?.cacheTtlDays ?: LICENSED_VERSION_DEFAULT_TTL_DAYS).coerceIn(1, 30),
            allowSqlite = true,
            allowPrefetch = false,
        )
    }
    return VersionCachePolicy(
        tier = VersionCacheTier.PUBLIC_DOMAIN_OFFLINE,
        maxSqliteVerses = DATABASE_RETENTION,
        ttlDays = null,
        allowSqlite = true,
        allowPrefetch = true,
    )
}

@Serializable
private data class VerseFormatMeta(
    @kotlinx.serialization.SerialName("v") val v: String,
    @kotlinx.serialization.SerialName("p") val p: Boolean = false,
    @kotlinx.serialization.SerialName("r") val r: List<List<Int>> = emptyList(),
    @kotlinx.serialization.SerialName("f") val f: List<String> = emptyList(),
)

private val chapterFormatJson = Json { ignoreUnknownKeys = true }

private data class CachedChapterEntry(
    val verses: List<BibleChapter>,
    val chapterCount: ChapterCount?,
    val hasFormatMeta: Boolean,
    val expiresAtMs: Long? = null,
)

private val chapterMemoryMutex = Mutex()
private val chapterMemoryCache = LinkedHashMap<String, CachedChapterEntry>()

private val chapterRequestMutex = Mutex()
private var latestChapterRequestId = 0L

private val secondaryChapterRequestMutex = Mutex()
private var latestSecondaryChapterRequestId = 0L

private val sqliteWriteMutex = Mutex()

private fun chapterMemoryKey(bookId: Int, chapter: Int, version: String): String =
    "$bookId:$chapter:${version.lowercase()}"

internal suspend fun clearChapterMemoryCacheForTesting() {
    chapterMemoryMutex.withLock {
        chapterMemoryCache.clear()
    }
    chapterRequestMutex.withLock {
        latestChapterRequestId = 0L
    }
    secondaryChapterRequestMutex.withLock {
        latestSecondaryChapterRequestId = 0L
    }
}

private suspend fun getChapterFromMemory(key: String): CachedChapterEntry? = chapterMemoryMutex.withLock {
    val hit = chapterMemoryCache.remove(key) ?: return@withLock null
    val expiresAt = hit.expiresAtMs
    if (expiresAt != null && expiresAt < currentTimeMillis()) {
        return@withLock null
    }
    chapterMemoryCache[key] = hit
    hit
}

private suspend fun putChapterInMemory(key: String, entry: CachedChapterEntry) {
    chapterMemoryMutex.withLock {
        chapterMemoryCache.remove(key)
        chapterMemoryCache[key] = entry
        val versionSuffix = key.substringAfterLast(':')
        val policy = cachePolicyForVersion(versionSuffix)
        if (policy.tier != VersionCacheTier.PUBLIC_DOMAIN_OFFLINE) {
            val maxVerses = LICENSED_VERSION_SQLITE_MAX_VERSES.toInt()
            var licensedVerses = chapterMemoryCache.entries
                .filter { it.key.substringAfterLast(':') == versionSuffix }
                .sumOf { it.value.verses.size }
            while (licensedVerses > maxVerses) {
                val eldestSameVersion = chapterMemoryCache.entries
                    .firstOrNull { it.key.substringAfterLast(':') == versionSuffix }
                    ?.key
                    ?: break
                val removed = chapterMemoryCache.remove(eldestSameVersion) ?: break
                licensedVerses -= removed.verses.size
            }
        }
        while (chapterMemoryCache.size > CHAPTER_MEMORY_CACHE_MAX_ENTRIES) {
            val eldestKey = chapterMemoryCache.keys.firstOrNull() ?: break
            chapterMemoryCache.remove(eldestKey)
        }
    }
}

private suspend fun executeWithSessionRefresh(
    client: HttpClient,
    request: suspend () -> HttpResponse,
): HttpResponse {
    return try {
        val response = request()
        if (response.status == HttpStatusCode.Unauthorized) {
            CloudSessionManager.refreshSessionToken(client)
            request()
        } else {
            response
        }
    } catch (e: ClientRequestException) {
        if (e.response.status == HttpStatusCode.Unauthorized) {
            CloudSessionManager.refreshSessionToken(client)
            request()
        } else {
            throw e
        }
    }
}

private suspend fun nextChapterRequestId(): Long = chapterRequestMutex.withLock {
    latestChapterRequestId += 1L
    latestChapterRequestId
}

private suspend fun isLatestChapterRequest(requestId: Long): Boolean = chapterRequestMutex.withLock {
    requestId == latestChapterRequestId
}

private suspend fun nextSecondaryChapterRequestId(): Long = secondaryChapterRequestMutex.withLock {
    latestSecondaryChapterRequestId += 1L
    latestSecondaryChapterRequestId
}

private suspend fun isLatestSecondaryChapterRequest(requestId: Long): Boolean =
    secondaryChapterRequestMutex.withLock {
        requestId == latestSecondaryChapterRequestId
    }

internal suspend fun loadBibleBooks() {
    if (BibleState.bibleBooks.data?.isNotEmpty() == true) {
        Napier.v("loadBibleBooks() :: already loaded", tag = "AL792")
        return
    }
    try {
        val loadedBooks = withContext(Dispatchers.IO) {
            Json.decodeFromString<BibleBooksResponse>(BUNDLED_BIBLE_BOOKS_JSON)
        }
        withContext(Dispatchers.Main) {
            BibleState.updateBooks(loadedBooks)
        }
    } catch (e: Exception) {
        Napier.e("loadBibleBooks Error: ${e.message}", tag = "IQ092")
    }
}

internal suspend fun loadBibleVersions() {
    if (BibleState.bibleVersions.data.isNotEmpty()) {
        Napier.v("loadBibleVersions() :: already loaded", tag = "AL792")
        return
    }
    try {
        val versions = withContext(Dispatchers.IO) {
            Json.decodeFromString<List<BibleVersion>>(BUNDLED_BIBLE_VERSIONS_JSON)
        }
        withContext(Dispatchers.Main) {
            BibleState.updateBibleVersions(BibleVersions(versions))
        }
    } catch (e: Exception) {
        Napier.e("loadBibleVersions Error: ${e.message}", tag = "IQ092")
    }
}

internal suspend fun fetchBibleChapter(
    book: BookData,
    chapter: Int = 1,
    version: String = BibleState.selectedVersion,
    updateReadingHistory: Boolean = true,
    client: HttpClient = httpClientCloudGateway,
) {
    val requestId = nextChapterRequestId()
    try {
        val bookId = BibleState.getBookOrdinal(book.remoteKey)
        val isSameBook = BibleState.bibleChapter?.bookId == bookId
        GeminiModel.cancelPendingSummary(preserveShowSummary = isSameBook)
        Napier.v("fetchBibleChapter: bookId: $bookId :: chapter $chapter", tag = "IQ093")

        fetchAndDeliverChapter(
            bookId = bookId,
            chapter = chapter,
            version = version,
            client = client,
            requestId = requestId,
            isStillLatest = ::isLatestChapterRequest,
            deliver = { verses, chapterCount, resolvedVersion ->
                withContext(Dispatchers.Main) {
                    BibleState.updateBibleChapter(verses, chapterCount, resolvedVersion)
                }
            },
        )
        if (updateReadingHistory && isLatestChapterRequest(requestId)) {
            insertReadingHistory(bookId, chapter)
            fetchReadingHistory()
        }
        Napier.v("BibleRepository :: history count :: ${BibleState.readingHistory?.size}", tag = "RH1283")
    } catch (e: CancellationException) {
        throw e
    } catch (e: IOException) {
        if (!isLatestChapterRequest(requestId)) return
        AnalyticsTracker.trackError("chapter_fetch", e.message ?: "IOException")
        BibleState.updateErrorSnackBar(e.message ?: "Error fetching chapter")
    } catch (e: Exception) {
        if (!isLatestChapterRequest(requestId)) return
        AnalyticsTracker.trackError("chapter_fetch", e.message ?: "Exception")
        Napier.e("Error: ${e.message}", tag = "IQ093")
    }
}

internal suspend fun fetchSecondaryBibleChapter(
    book: BookData,
    chapter: Int = 1,
    version: String = BibleState.resolvedSecondaryVersion(),
    client: HttpClient = httpClientCloudGateway,
) {
    val requestId = nextSecondaryChapterRequestId()
    try {
        val bookId = BibleState.getBookOrdinal(book.remoteKey)
        withContext(Dispatchers.Main) {
            BibleState.setParallelSecondaryLoading(loading = true, error = null)
        }
        Napier.v("fetchSecondaryBibleChapter: bookId: $bookId :: chapter $chapter :: $version", tag = "IQ093")
        fetchAndDeliverChapter(
            bookId = bookId,
            chapter = chapter,
            version = version,
            client = client,
            requestId = requestId,
            isStillLatest = ::isLatestSecondaryChapterRequest,
            deliver = { verses, chapterCount, resolvedVersion ->
                withContext(Dispatchers.Main) {
                    BibleState.updateParallelSecondaryChapter(verses, chapterCount, resolvedVersion)
                }
            },
        )
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        if (!isLatestSecondaryChapterRequest(requestId)) return
        AnalyticsTracker.trackError("parallel_chapter_fetch", e.message ?: "Exception")
        Napier.e("Secondary fetch error ($version): ${e.message}", tag = "IQ093")
        withContext(Dispatchers.Main) {
            BibleState.setParallelSecondaryLoading(
                loading = false,
                error = e.message ?: "Unable to load $version",
            )
        }
    }
}

internal suspend fun fetchParallelChapter(
    book: BookData,
    chapter: Int = 1,
    primaryVersion: String = BibleState.selectedVersion,
    secondaryVersion: String = BibleState.resolvedSecondaryVersion(),
    updateReadingHistory: Boolean = true,
    client: HttpClient = httpClientCloudGateway,
) {
    val resolvedSecondary = if (secondaryVersion.equals(primaryVersion, ignoreCase = true)) {
        defaultSecondaryVersionFor(primaryVersion)
    } else {
        secondaryVersion
    }
    coroutineScope {
        val primaryDeferred = async {
            fetchBibleChapter(
                book = book,
                chapter = chapter,
                version = primaryVersion,
                updateReadingHistory = updateReadingHistory,
                client = client,
            )
        }
        val secondaryDeferred = async {
            fetchSecondaryBibleChapter(
                book = book,
                chapter = chapter,
                version = resolvedSecondary,
                client = client,
            )
        }
        primaryDeferred.await()
        secondaryDeferred.await()
    }
}

internal suspend fun fetchChapterForQuickPeek(
    book: BookData,
    chapter: Int,
    version: String,
    client: HttpClient = httpClientCloudGateway,
): Result<BibleChapterUIState> {
    if (chapter < 1) {
        return Result.failure(IllegalArgumentException("Invalid chapter $chapter"))
    }
    val cleanVersion = version.trim().uppercase().ifEmpty { "KJV" }
    val bookId = BibleState.getBookOrdinal(book.remoteKey)
    return try {
        var deliveredState: BibleChapterUIState? = null
        fetchAndDeliverChapter(
            bookId = bookId,
            chapter = chapter,
            version = cleanVersion,
            client = client,
            requestId = 0L,
            isStillLatest = { true },
            deliver = { verses, chapterCount, resolvedVersion ->
                deliveredState = BibleState.buildBibleChapterUIState(verses, chapterCount, resolvedVersion)
            },
        )
        val result = deliveredState
        if (result != null && result.verses.isNotEmpty()) {
            Result.success(result)
        } else {
            Result.failure(IOException("Unable to load $cleanVersion"))
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Napier.w("fetchChapterForQuickPeek failed ($cleanVersion $bookId:$chapter): ${e.message}", tag = "IQ093")
        Result.failure(e)
    }
}

private suspend fun fetchAndDeliverChapter(
    bookId: Int,
    chapter: Int,
    version: String,
    client: HttpClient,
    requestId: Long,
    isStillLatest: suspend (Long) -> Boolean,
    deliver: suspend (verses: List<BibleChapter>, chapterCount: ChapterCount?, version: String) -> Unit,
) {
    val memoryKey = chapterMemoryKey(bookId, chapter, version)
    val memoryEntry = getChapterFromMemory(memoryKey)
    if (memoryEntry != null && memoryEntry.verses.isNotEmpty()) {
        val resolvedCount = memoryEntry.chapterCount ?: queryBookChapterSize(bookId, version)
        if (!isStillLatest(requestId)) return
        deliver(memoryEntry.verses, resolvedCount, version)
        AnalyticsTracker.trackChapterLoaded(bookId, chapter, version, source = "memory")
        return
    }

    val chapterVerses: List<BibleChapter>
    var chapterCount: ChapterCount?
    val policy = cachePolicyForVersion(version)

    val cachedEntry = loadVerseData(bookId, chapter, version)
    val cachedData = cachedEntry?.first
    val hasFormatMeta = cachedEntry?.second == true

    if (cachedData.isNullOrEmpty()) {
        withContext(Dispatchers.IO) {
            val existingCount = queryBookChapterSize(bookId, version)
            val needChapterCount = existingCount?.chapterCount == 0L || existingCount?.chapterCount == null
            val (fetchedVerses, fetchedCount) = coroutineScope {
                val versesDeferred = async {
                    val response = executeWithSessionRefresh(client) {
                        client.getBibleChapter(
                            bookId = bookId,
                            chapterId = chapter.toString(),
                            versionId = version.lowercase(),
                        )
                    }
                    if (!response.status.isSuccess()) {
                        throw IOException("Error fetching chapter")
                    }
                    response.body<List<BibleChapter>>()
                }
                val countDeferred = if (needChapterCount) {
                    async {
                        try {
                            fetchChapterCount(bookId, client).await()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            null
                        }
                    }
                } else {
                    null
                }
                val verses = versesDeferred.await()
                if (verses.isEmpty()) {
                    countDeferred?.cancel()
                    throw IOException("Error fetching chapter")
                }
                val count = countDeferred?.await() ?: existingCount
                verses to count
            }
            chapterVerses = fetchedVerses
            chapterCount = fetchedCount
            if (needChapterCount && chapterCount != null) {
                insertChapterCount(chapterCount, bookId, version)
            }

            insertBibleVerses(chapterVerses, version, chapterCount, policy)
            saveChapterFormatMeta(bookId, chapter, version, chapterVerses)
            val expiresAtMs = policy.ttlDays?.takeIf { it > 0 }?.let {
                currentTimeMillis() + it.toLong() * MILLIS_PER_DAY
            }
            putChapterInMemory(
                memoryKey,
                CachedChapterEntry(chapterVerses, chapterCount, hasFormatMeta = true, expiresAtMs = expiresAtMs),
            )
            AnalyticsTracker.trackChapterLoaded(bookId, chapter, version, source = "remote")
            if (!isStillLatest(requestId)) return@withContext
            deliver(chapterVerses, chapterCount, version)
        }
    } else {
        chapterCount = queryBookChapterSize(bookId, version)
        putChapterInMemory(memoryKey, CachedChapterEntry(cachedData, chapterCount, hasFormatMeta = hasFormatMeta))
        if (!isStillLatest(requestId)) return
        deliver(cachedData, chapterCount, version)
        updateTimestampBibleVerses(cachedData.firstOrNull(), version)
        AnalyticsTracker.trackChapterLoaded(bookId, chapter, version, source = "cache")
        if (!hasFormatMeta) {
            // Legacy cached chapter lacks paragraph/red-letter/footnote metadata; quietly refresh when online
            withContext(Dispatchers.IO) {
                runCatching {
                    val response = executeWithSessionRefresh(client) {
                        client.getBibleChapter(
                            bookId = bookId,
                            chapterId = chapter.toString(),
                            versionId = version.lowercase(),
                        )
                    }
                    if (!response.status.isSuccess()) return@runCatching
                    val refreshed = response.body<List<BibleChapter>>()
                    if (refreshed.isNotEmpty()) {
                        saveChapterFormatMeta(bookId, chapter, version, refreshed)
                        putChapterInMemory(memoryKey, CachedChapterEntry(refreshed, chapterCount, hasFormatMeta = true))
                        if (!isStillLatest(requestId)) return@runCatching
                        deliver(refreshed, chapterCount, version)
                    }
                }
            }
        }
    }
}

/**
 * Quietly warms [chapter] (for example, `chapter + 1`) into both SQLite and the memory LRU cache
 * without modifying active reader UI state or reading history.
 */
internal suspend fun prefetchBibleChapter(
    book: BookData,
    chapter: Int,
    version: String = BibleState.selectedVersion,
    client: HttpClient = httpClientCloudGateway,
) {
    if (chapter < 1) return
    val policy = cachePolicyForVersion(version)
    if (!policy.allowPrefetch) return
    val bookId = BibleState.getBookOrdinal(book.remoteKey)
    val memoryKey = chapterMemoryKey(bookId, chapter, version)
    getChapterFromMemory(memoryKey)?.takeIf { it.verses.isNotEmpty() && it.hasFormatMeta }?.let { return }

    val cachedEntry = loadVerseData(bookId, chapter, version)
    if (cachedEntry != null && cachedEntry.first.isNotEmpty() && cachedEntry.second) {
        val count = queryBookChapterSize(bookId, version)
        putChapterInMemory(memoryKey, CachedChapterEntry(cachedEntry.first, count, hasFormatMeta = true))
        return
    }

    try {
        withContext(Dispatchers.IO) {
            val existingCount = queryBookChapterSize(bookId, version)
            val needChapterCount = existingCount?.chapterCount == 0L || existingCount?.chapterCount == null
            val (fetchedVerses, fetchedCount) = coroutineScope {
                val versesDeferred = async {
                    val response = executeWithSessionRefresh(client) {
                        client.getBibleChapter(
                            bookId = bookId,
                            chapterId = chapter.toString(),
                            versionId = version.lowercase(),
                        )
                    }
                    if (!response.status.isSuccess()) return@async emptyList()
                    response.body<List<BibleChapter>>()
                }
                val countDeferred = if (needChapterCount) {
                    async { fetchChapterCount(bookId, client).await() }
                } else {
                    null
                }
                versesDeferred.await() to (countDeferred?.await() ?: existingCount)
            }
            if (fetchedVerses.isEmpty()) return@withContext
            if (needChapterCount && fetchedCount != null) {
                insertChapterCount(fetchedCount, bookId, version)
            }
            insertBibleVerses(fetchedVerses, version, fetchedCount, policy)
            saveChapterFormatMeta(bookId, chapter, version, fetchedVerses)
            putChapterInMemory(memoryKey, CachedChapterEntry(fetchedVerses, fetchedCount, hasFormatMeta = true))
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Napier.v("Prefetch skipped for $bookId:$chapter ($version): ${e.message}", tag = "IQ093")
    }
}

internal suspend fun fetchChapterAudio(
    bookId: String,
    chapter: Int,
    version: String = BibleState.selectedVersion,
    client: HttpClient = httpClientCloudGateway,
): Result<ChapterAudioResponse> {
    if (chapter < 1) {
        return Result.failure(IllegalArgumentException("Invalid chapter $chapter"))
    }
    val ordinal = bookId.toIntOrNull() ?: BibleState.getBookOrdinal(bookId)
    return try {
        withContext(Dispatchers.IO) {
            val response = executeWithSessionRefresh(client) {
                client.getChapterAudio(
                    bookId = ordinal,
                    chapterId = chapter,
                    versionId = version.lowercase(),
                )
            }
            if (!response.status.isSuccess()) {
                return@withContext Result.failure(IOException("Audio unavailable (${response.status.value})"))
            }
            val payload = response.body<ChapterAudioResponse>()
            if (payload.audioUrl.isBlank()) {
                Result.failure(IOException("Audio stream URL was empty"))
            } else {
                Result.success(payload)
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Napier.w("fetchChapterAudio failed for $bookId:$chapter ($version): ${e.message}", tag = "Audio")
        Result.failure(e)
    }
}

internal suspend fun fetchReadingHistory() {
    var filteredReadingHistory = emptyList<SelectReadingHistory>()
    try {
        withContext(Dispatchers.IO) {
            DriverFactory.createDriver()?.let { BibleBibleDatabase(driver = it) }
                ?.let { database ->
                    val historyRows = database.bibleBibleDatabaseQueries
                        .selectReadingHistory()
                        .executeAsList()
                    // Filter false-start chapter 1 entries unless immediately preceded by chapter 2
                    // or belonging to a single-chapter book.
                    filteredReadingHistory = historyRows.filterIndexed { index, currentRecord ->
                        if (currentRecord.c == "1" && index > 0 && currentRecord.b !in BibleState.singleChapterBooksOrdinal) {
                            val previousRecord = historyRows[index - 1]
                            currentRecord.b == previousRecord.b && previousRecord.c == "2"
                        } else {
                            true
                        }
                    }
                }
            withContext(Dispatchers.Main) {
                BibleState.updateReadingHistory(filteredReadingHistory)
            }
        }
    } catch (e: Exception) {
        Napier.e("Error: ${e.message}", tag = "IQ094")
    } finally {
        DriverFactory.closeDB()
    }
}

internal suspend fun insertReadingHistory(bookId: Int, chapter: Int) {
    try {
        withContext(Dispatchers.IO) {
            DriverFactory.createDriver()?.let { BibleBibleDatabase(driver = it) }?.let { database ->
                database.transaction {
                    database.bibleBibleDatabaseQueries.insertReadingHistory(
                        created_at = getTimeZone(),
                        b = bookId.toString(),
                        c = chapter.toString(),
                    )
                }
            }
        }
    } catch (e: Exception) {
        Napier.e("Error: ${e.message}", tag = "IQ093")
    } finally {
        DriverFactory.closeDB()
    }
}

internal suspend fun insertChapterCount(chapterCount: ChapterCount?, bookId: Int, version: String) {
    try {
        withContext(Dispatchers.IO) {
            chapterCount?.let {
                sqliteWriteMutex.withLock {
                    DriverFactory.createDriver()?.let { BibleBibleDatabase(driver = it) }
                        ?.let { database ->
                            database.bibleBibleDatabaseQueries.insertChapterCount(
                                uuid = "$bookId-${version.lowercase()}",
                                b = bookId.toString(),
                                version = version.lowercase(),
                                chapterCount = chapterCount.chapterCount,
                                created_at = getTimeZone(),
                            )
                        }
                }
            }
        }
    } catch (e: Exception) {
        Napier.e("Error: ${e.message}", tag = "IQ093")
    } finally {
        DriverFactory.closeDB()
    }
}

private suspend fun fetchChapterCount(bookId: Int, client: HttpClient) = coroutineScope {
    async(Dispatchers.IO) {
        client.getChapterCount(bookId).body<ChapterCount>()
    }
}

private suspend fun insertBibleVerses(
    chapterContent: List<BibleChapter>,
    version: String,
    chapterCount: ChapterCount?,
    policy: VersionCachePolicy = cachePolicyForVersion(version),
) {
    if (!policy.allowSqlite) return
    try {
        withContext(Dispatchers.IO) {
            sqliteWriteMutex.withLock {
                DriverFactory.createDriver()?.let { BibleBibleDatabase(driver = it) }
                    ?.let { database ->
                        val normalizedVersion = version.lowercase()
                        val nowIso = getTimeZone()
                        val expiresAt = policy.ttlDays?.takeIf { it > 0 }?.let {
                            currentTimeMillis() + it.toLong() * MILLIS_PER_DAY
                        }
                        database.transaction {
                            chapterContent.forEach { verse ->
                                database.bibleBibleDatabaseQueries.insertVerse(
                                    uuid = "${verse.id}-$normalizedVersion",
                                    id = verse.id ?: "",
                                    b = verse.b ?: "",
                                    c = verse.c ?: "",
                                    v = verse.v ?: "",
                                    t = verse.t ?: "",
                                    version = normalizedVersion,
                                    chapterCount = chapterCount?.chapterCount ?: 0,
                                    created_at = nowIso,
                                    updated_at = nowIso,
                                    expires_at = expiresAt,
                                )
                            }
                            if (policy.tier == VersionCacheTier.LICENSED_API_BIBLE) {
                                database.bibleBibleDatabaseQueries.removeExcessVersesForVersion(
                                    normalizedVersion,
                                    normalizedVersion,
                                    policy.maxSqliteVerses,
                                )
                                database.bibleBibleDatabaseQueries.deleteOrphanChapterFormatMeta()
                            }
                        }
                    }
            }
        }
    } catch (e: Exception) {
        Napier.e("Error: ${e.message}", tag = "IQ093")
    } finally {
        DriverFactory.closeDB()
    }
}

private suspend fun updateTimestampBibleVerses(
    bibleChapter: BibleChapter?,
    version: String?,
) {
    try {
        withContext(Dispatchers.IO) {
            sqliteWriteMutex.withLock {
                DriverFactory.createDriver()?.let { BibleBibleDatabase(driver = it) }
                    ?.let { database ->
                        database.transaction {
                            database.bibleBibleDatabaseQueries.updateVerseTimestamp(
                                updated_at = getTimeZone(),
                                b = bibleChapter?.b ?: "",
                                c = bibleChapter?.c ?: "",
                                version = version?.lowercase() ?: "",
                            )
                        }
                    }
            }
        }
    } catch (e: Exception) {
        Napier.e("Error: ${e.message}", tag = "IQ093")
    } finally {
        DriverFactory.closeDB()
    }
}

private fun chapterFormatKey(bookId: Int, chapter: Int, version: String): String =
    "v2:$bookId:$chapter:${version.lowercase()}"

private suspend fun saveChapterFormatMeta(
    bookId: Int,
    chapter: Int,
    version: String,
    verses: List<BibleChapter>,
) {
    if (!cachePolicyForVersion(version).allowSqlite) return
    runCatching {
        withContext(Dispatchers.IO) {
            sqliteWriteMutex.withLock {
                val driver = DriverFactory.createDriver() ?: return@withLock
                val database = BibleBibleDatabase(driver = driver)
                val entries = verses.mapNotNull { verse ->
                    val verseNum = verse.v ?: return@mapNotNull null
                    if (!verse.p && verse.r.isEmpty() && verse.f.isEmpty()) return@mapNotNull null
                    VerseFormatMeta(v = verseNum, p = verse.p, r = verse.r, f = verse.f)
                }
                val jsonPayload = chapterFormatJson.encodeToString(entries)
                val key = chapterFormatKey(bookId, chapter, version)
                database.bibleBibleDatabaseQueries.upsertChapterFormatMeta(key, jsonPayload)
            }
        }
    }
}

private suspend fun loadVerseData(
    bookId: Int,
    chapter: Int,
    version: String,
): Pair<List<BibleChapter>, Boolean>? {
    val policy = cachePolicyForVersion(version)
    if (!policy.allowSqlite) return null
    return try {
        withContext(Dispatchers.IO) {
            sqliteWriteMutex.withLock {
                DriverFactory.createDriver()?.let { driver ->
                    val database = BibleBibleDatabase(driver = driver)
                    val queries = database.bibleBibleDatabaseQueries
                    val normalizedVersion = version.lowercase()
                    val bibleQueries = queries
                        .selectVersesByBookId(
                            bookId.toString(),
                            chapter.toString(),
                            normalizedVersion,
                        )
                        .executeAsList()

                    if (bibleQueries.isEmpty()) {
                        return@let null
                    }

                    val nowMs = currentTimeMillis()
                    if (bibleQueries.any { row -> row.expires_at != null && row.expires_at < nowMs }) {
                        queries.deleteChapterVerses(bookId.toString(), chapter.toString(), normalizedVersion)
                        queries.deleteOrphanChapterFormatMeta()
                        return@let null
                    }

                    val metaJson = runCatching {
                        val key = chapterFormatKey(bookId, chapter, version)
                        queries
                            .selectChapterFormatMeta(key)
                            .executeAsOneOrNull()
                    }.getOrNull()

                    val metaByVerse = if (metaJson != null) {
                        runCatching {
                            chapterFormatJson.decodeFromString<List<VerseFormatMeta>>(metaJson)
                                .associateBy { it.v }
                        }.getOrDefault(emptyMap())
                    } else {
                        emptyMap()
                    }

                    val chapters = bibleQueries.map { row ->
                        val meta = metaByVerse[row.v]
                        BibleChapter(
                            id = row.id,
                            b = row.b,
                            c = row.c,
                            v = row.v,
                            t = row.t,
                            p = meta?.p ?: false,
                            r = meta?.r ?: emptyList(),
                            f = meta?.f ?: emptyList(),
                        )
                    }
                    chapters to (metaJson != null)
                }
            }
        }
    } catch (e: Exception) {
        Napier.e("Error: ${e.message}", tag = "IQ093")
        null
    } finally {
        DriverFactory.closeDB()
    }
}

internal suspend fun queryBookChapterSize(bookId: Int, version: String): ChapterCount? {
    return try {
        withContext(Dispatchers.IO) {
            val count = DriverFactory.createDriver()?.let { BibleBibleDatabase(driver = it) }
                ?.bibleBibleDatabaseQueries?.countVersesByBookId(
                    bookId.toString(),
                    version.lowercase(),
                )
                ?.executeAsOneOrNull()?.chapterCount
            ChapterCount(count)
        }
    } catch (e: Exception) {
        Napier.e("Error: ${e.message}", tag = "IQ093")
        null
    } finally {
        DriverFactory.closeDB()
    }
}

internal suspend fun checkDatabaseRetention() {
    try {
        withContext(Dispatchers.IO) {
            DriverFactory.createDriver()?.let { BibleBibleDatabase(driver = it) }?.let { database ->
                database.bibleBibleDatabaseQueries.cleanExpiredBibleVerses(currentTimeMillis())
                database.bibleBibleDatabaseQueries.deleteOrphanChapterFormatMeta()
            }
        }
    } catch (e: Exception) {
        Napier.e("Error: ${e.message}", tag = "BB2452")
    } finally {
        DriverFactory.closeDB()
    }
}

internal suspend fun checkDatabaseSize() {
    try {
        withContext(Dispatchers.IO) {
            DriverFactory.createDriver()?.let { BibleBibleDatabase(driver = it) }?.let { database ->
                val queries = database.bibleBibleDatabaseQueries
                val cachedVersions = queries.selectDistinctCachedVersions().executeAsList().mapNotNull { it.LOWER }
                database.transaction {
                    cachedVersions.forEach { ver ->
                        val policy = cachePolicyForVersion(ver)
                        if (!policy.allowSqlite) {
                            queries.deleteVersesByVersion(ver)
                        } else if (policy.tier == VersionCacheTier.LICENSED_API_BIBLE) {
                            queries.removeExcessVersesForVersion(ver, ver, policy.maxSqliteVerses)
                        }
                    }
                    val count = queries.countVerses().executeAsOne()
                    val max = DATABASE_RETENTION
                    if (count > max) {
                        Napier.d(
                            "clean database :: count $count :: max $max :: diff ${count - max}",
                            tag = "BB2452",
                        )
                        queries.removeExcessVerses(max)
                    }
                    queries.deleteOrphanChapterFormatMeta()
                }
            }
        }
    } catch (e: Exception) {
        Napier.e("Error: ${e.message}", tag = "BB2452")
    } finally {
        DriverFactory.closeDB()
    }
}

internal suspend fun purgeRetiredLicensedVersions(activeVersions: List<BibleVersion>) {
    val activeNormalized = activeVersions
        .mapNotNull { it.abbreviation?.trim()?.uppercase()?.takeIf(String::isNotEmpty) }
        .toSet()
    if (activeNormalized.isEmpty()) return

    chapterMemoryMutex.withLock {
        val keysToRemove = chapterMemoryCache.keys.filter { key ->
            val versionUpper = key.substringAfterLast(':').uppercase()
            versionUpper in KNOWN_LICENSED_VERSIONS && versionUpper !in activeNormalized
        }
        keysToRemove.forEach { chapterMemoryCache.remove(it) }
    }

    try {
        withContext(Dispatchers.IO) {
            DriverFactory.createDriver()?.let { BibleBibleDatabase(driver = it) }?.let { database ->
                val queries = database.bibleBibleDatabaseQueries
                val cachedVersions = queries.selectDistinctCachedVersions().executeAsList().mapNotNull { it.LOWER }
                database.transaction {
                    cachedVersions.forEach { ver ->
                        val versionUpper = ver.trim().uppercase()
                        if (versionUpper in KNOWN_LICENSED_VERSIONS && versionUpper !in activeNormalized) {
                            queries.deleteVersesByVersion(ver)
                        }
                    }
                    queries.deleteOrphanChapterFormatMeta()
                }
            }
        }
    } catch (e: Exception) {
        Napier.w("Retired licensed version cleanup skipped: ${e.message}", tag = "BB2452")
    } finally {
        DriverFactory.closeDB()
    }
}

internal suspend fun cleanReadingHistory() {
    try {
        withContext(Dispatchers.IO) {
            val count = countReadingHistory()
            val max = DATABASE_RETENTION_READING_HISTORY
            if (count != null && count > max) {
                DriverFactory.createDriver()?.let { BibleBibleDatabase(driver = it) }
                    ?.bibleBibleDatabaseQueries?.cleanReadingHistory(count - max)
            }
        }
    } catch (e: Exception) {
        Napier.e("Error: ${e.message}", tag = "BB2452")
    } finally {
        DriverFactory.closeDB()
    }
}

private suspend fun countReadingHistory(): Long? {
    return try {
        withContext(Dispatchers.IO) {
            DriverFactory.createDriver()?.let { BibleBibleDatabase(driver = it) }
                ?.bibleBibleDatabaseQueries?.countReadingHistory()?.executeAsOne()
        }
    } catch (e: Exception) {
        Napier.e("Error: ${e.message}", tag = "BB2452")
        null
    } finally {
        DriverFactory.closeDB()
    }
}
