package data.bible

import email.kevinphillips.biblebible.cache.DriverFactory
import email.kevinphillips.biblebible.db.BibleBibleDatabase
import kotlin.native.concurrent.ThreadLocal
import kotlin.random.Random

internal data class RandomBookDiscoveryRecord(
    val bookId: String,
    val openCount: Long = 0L,
    val lastOpenedAt: Long = 0L,
)

internal interface RandomBookDiscoveryStore {
    fun getAll(): Map<String, RandomBookDiscoveryRecord>
    fun get(bookId: String): RandomBookDiscoveryRecord?
    fun upsert(record: RandomBookDiscoveryRecord)
    fun clearAll()
}

internal class InMemoryRandomBookDiscoveryStore(
    initial: Map<String, RandomBookDiscoveryRecord> = emptyMap(),
) : RandomBookDiscoveryStore {
    private val records = initial.entries
        .associate { (key, value) -> key.trim().uppercase() to value.copy(bookId = key.trim().uppercase()) }
        .toMutableMap()

    override fun getAll(): Map<String, RandomBookDiscoveryRecord> = records.toMap()

    override fun get(bookId: String): RandomBookDiscoveryRecord? {
        val key = bookId.trim().uppercase()
        return if (key.isEmpty()) null else records[key]
    }

    override fun upsert(record: RandomBookDiscoveryRecord) {
        val key = record.bookId.trim().uppercase()
        if (key.isEmpty()) return
        records[key] = record.copy(bookId = key)
    }

    override fun clearAll() {
        records.clear()
    }
}

internal class SqlDelightRandomBookDiscoveryStore : RandomBookDiscoveryStore {
    private val database: BibleBibleDatabase? by lazy {
        runCatching {
            DriverFactory.createDriver()?.let { BibleBibleDatabase(it) }
        }.getOrNull()
    }

    override fun getAll(): Map<String, RandomBookDiscoveryRecord> = runCatching {
        database?.bibleBibleDatabaseQueries
            ?.selectAllRandomBookDiscovery()
            ?.executeAsList()
            ?.associate { row ->
                val normalized = row.book_id.trim().uppercase()
                normalized to RandomBookDiscoveryRecord(
                    bookId = normalized,
                    openCount = row.open_count,
                    lastOpenedAt = row.last_opened_at,
                )
            }
            ?: emptyMap()
    }.getOrDefault(emptyMap())

    override fun get(bookId: String): RandomBookDiscoveryRecord? {
        val key = bookId.trim().uppercase()
        if (key.isEmpty()) return null
        return runCatching {
            database?.bibleBibleDatabaseQueries
                ?.selectRandomBookDiscoveryById(key)
                ?.executeAsOneOrNull()
                ?.let { row ->
                    RandomBookDiscoveryRecord(
                        bookId = row.book_id.trim().uppercase(),
                        openCount = row.open_count,
                        lastOpenedAt = row.last_opened_at,
                    )
                }
        }.getOrNull()
    }

    override fun upsert(record: RandomBookDiscoveryRecord) {
        val key = record.bookId.trim().uppercase()
        if (key.isEmpty()) return
        runCatching {
            database?.bibleBibleDatabaseQueries?.upsertRandomBookDiscovery(
                book_id = key,
                open_count = record.openCount,
                last_opened_at = record.lastOpenedAt,
            )
        }
    }

    override fun clearAll() {
        runCatching {
            database?.bibleBibleDatabaseQueries?.clearRandomBookDiscovery()
        }
    }
}

/**
 * Selects a unique Bible book on each Home bottom-scroll discovery cycle.
 * Every book in the list is visited once before counts increment for the next round.
 */
internal class RandomBookDiscoverySelector(
    private val store: RandomBookDiscoveryStore,
    private val random: Random = Random.Default,
    private val nowMillis: () -> Long = ::currentTimeMillis,
) {
    fun pickNextBook(books: List<BookData>, avoidBookId: String? = null): BookData? {
        if (books.isEmpty()) return null
        val records = store.getAll()
        fun countFor(book: BookData): Long =
            records[book.bookId.trim().uppercase()]?.openCount ?: 0L

        val minCount = books.minOf(::countFor)
        val candidates = books.filter { countFor(it) == minCount }
        val lastBookId = avoidBookId?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }
            ?: records.values
                .maxByOrNull { it.lastOpenedAt }
                ?.takeIf { it.lastOpenedAt > 0L }
                ?.bookId
                ?.trim()
                ?.uppercase()
        val filtered = if (candidates.size > 1 && lastBookId != null) {
            candidates.filterNot { it.bookId.trim().equals(lastBookId, ignoreCase = true) }
                .ifEmpty { candidates }
        } else {
            candidates
        }
        return filtered[random.nextInt(filtered.size)]
    }

    fun recordBookOpened(bookId: String): RandomBookDiscoveryRecord {
        val key = bookId.trim().uppercase()
        val existing = store.get(key)
        val updated = RandomBookDiscoveryRecord(
            bookId = key,
            openCount = (existing?.openCount ?: 0L) + 1L,
            lastOpenedAt = nowMillis(),
        )
        store.upsert(updated)
        return updated
    }
}

@ThreadLocal
internal object RandomBookDiscoveryRepository {
    private val defaultStore: RandomBookDiscoveryStore by lazy { SqlDelightRandomBookDiscoveryStore() }
    private var overrideStore: RandomBookDiscoveryStore? = null

    private fun activeSelector(): RandomBookDiscoverySelector =
        RandomBookDiscoverySelector(overrideStore ?: defaultStore)

    internal fun overrideStoreForTesting(store: RandomBookDiscoveryStore?) {
        overrideStore = store
    }

    fun pickNextBook(books: List<BookData>, avoidBookId: String? = null): BookData? =
        activeSelector().pickNextBook(books, avoidBookId)

    fun recordBookOpened(bookId: String): RandomBookDiscoveryRecord =
        activeSelector().recordBookOpened(bookId)
}
