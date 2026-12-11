package data.bible

import data.bible.json.BUNDLED_BIBLE_BOOKS_JSON
import kotlinx.serialization.json.Json
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RandomBookDiscoveryTest {
    private val all66Books: List<BookData> by lazy {
        Json.decodeFromString<BibleBooksResponse>(BUNDLED_BIBLE_BOOKS_JSON).data.orEmpty()
    }

    @Test
    fun iteratesThroughAll66UniqueBooksBeforeRepeatingACount() {
        assertEquals(66, all66Books.size)
        var now = 1_800_000_000_000L
        val store = InMemoryRandomBookDiscoveryStore()
        val selector = RandomBookDiscoverySelector(
            store = store,
            random = Random(42),
            nowMillis = {
                now += 1000L
                now
            },
        )

        val roundOneIds = mutableListOf<String>()
        repeat(66) {
            val picked = selector.pickNextBook(all66Books)
            assertNotNull(picked)
            roundOneIds.add(picked.bookId.uppercase())
            selector.recordBookOpened(picked.bookId)
        }

        assertEquals(66, roundOneIds.toSet().size)
        val roundOneCounts = store.getAll()
        assertEquals(66, roundOneCounts.size)
        assertTrue(roundOneCounts.values.all { it.openCount == 1L })

        val roundTwoIds = mutableListOf<String>()
        repeat(66) { index ->
            val picked = selector.pickNextBook(all66Books)
            assertNotNull(picked)
            if (index == 0) {
                assertNotEquals(roundOneIds.last(), picked.bookId.uppercase())
            }
            roundTwoIds.add(picked.bookId.uppercase())
            selector.recordBookOpened(picked.bookId)
        }

        assertEquals(66, roundTwoIds.toSet().size)
        val roundTwoCounts = store.getAll()
        assertTrue(roundTwoCounts.values.all { it.openCount == 2L })
    }

    @Test
    fun cancelledPreviewPickDoesNotIncrementCount() {
        val store = InMemoryRandomBookDiscoveryStore()
        val selector = RandomBookDiscoverySelector(store = store, random = Random(7))
        val subset = all66Books.take(3)

        val firstPick = selector.pickNextBook(subset)
        assertNotNull(firstPick)
        assertTrue(store.getAll().isEmpty())

        selector.recordBookOpened("GEN")
        assertEquals(1L, store.get("GEN")?.openCount)
    }

    @Test
    fun emptyAndSingleBookListsAreHandledSafely() {
        val store = InMemoryRandomBookDiscoveryStore()
        val selector = RandomBookDiscoverySelector(store = store, random = Random(99))

        assertNull(selector.pickNextBook(emptyList()))

        val single = listOf(all66Books.first())
        val first = selector.pickNextBook(single)
        assertNotNull(first)
        selector.recordBookOpened(first.bookId)
        val second = selector.pickNextBook(single, avoidBookId = first.bookId)
        assertEquals(first.bookId, second?.bookId)
    }
}
