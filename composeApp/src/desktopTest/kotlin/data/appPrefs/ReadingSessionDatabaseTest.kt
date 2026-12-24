package data.appPrefs

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import email.kevinphillips.biblebible.db.BibleBibleDatabase
import email.kevinphillips.biblebible.cache.openDesktopDatabase
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ReadingSessionDatabaseTest {
    private val reading = SavedReadingSession("PSA", 119, "ASV", 5067, 0.5f, lastActiveMillis = 1_800_000_000_000L)

    @Test
    fun readingLocationAndAnchorSurviveClosingAndReopeningTheDatabase() {
        val path = Files.createTempFile("biblebible-reading-", ".db")
        try {
            openDesktopDatabase(path).use { driver ->
                val database = BibleBibleDatabase(driver)
                database.bibleBibleDatabaseQueries.insertUserPrefs()
                database.bibleBibleDatabaseQueries.updateUserPrefs(26.0, "KJV")
                ReadingSessionStore(database).write(reading)
            }
            openDesktopDatabase(path).use { driver ->
                val database = BibleBibleDatabase(driver)
                assertEquals(reading, ReadingSessionStore(database).read())
                val preferences = database.bibleBibleDatabaseQueries.selectUserPrefs().executeAsOne()
                assertEquals(26.0, preferences.fontSize)
                assertEquals("KJV", preferences.bibleVersion)
            }
        } finally {
            Files.deleteIfExists(path)
        }
    }

    @Test
    fun migrationFromReleasedSchemaPreservesPreferencesAndReadingHistory() {
        val path = Files.createTempFile("biblebible-migration-", ".db")
        try {
            JdbcSqliteDriver("jdbc:sqlite:$path").use { driver ->
                BibleBibleDatabase.Schema.create(driver)
                // The released schema contains the same existing tables but no session, seen-words, or reading-plans tables.
                driver.execute(null, "DROP TABLE SavedReadingPosition", 0)
                driver.execute(null, "DROP TABLE SeenBiblicalWords", 0)
                driver.execute(null, "DROP TABLE ActiveReadingPlan", 0)
                driver.execute(null, "DROP TABLE ReadingPlanProgress", 0)
                driver.execute(null, "DROP TABLE BiblicalShortEngagement", 0)
                driver.execute(null, "DROP TABLE ChapterFormatMeta", 0)
                driver.execute(null, "DROP TABLE RandomBookDiscovery", 0)
                driver.execute(null, "DROP TABLE SavedSermon", 0)
                driver.execute(null, "DROP TABLE SermonScriptureTimestamp", 0)
                driver.execute(null, "DROP TABLE BibleVerses", 0)
                driver.execute(
                    null,
                    """
                    CREATE TABLE BibleVerses (
                        uuid TEXT PRIMARY KEY,
                        id TEXT,
                        b TEXT,
                        c TEXT,
                        v TEXT,
                        t TEXT,
                        version TEXT,
                        chapterCount INTEGER,
                        created_at TEXT,
                        updated_at TEXT
                    )
                    """.trimIndent(),
                    0,
                )
                driver.execute(
                    null,
                    "INSERT INTO BibleVerses (uuid, id, b, c, v, t, version, chapterCount, created_at, updated_at) VALUES ('19119001-kjv', '19119001', '19', '119', '1', 'Blessed are the undefiled', 'kjv', 150, '2026-10-28', '2026-10-28')",
                    0,
                )
                driver.execute(null, "PRAGMA user_version = 6", 0)
                val database = BibleBibleDatabase(driver)
                database.bibleBibleDatabaseQueries.insertUserPrefs()
                database.bibleBibleDatabaseQueries.updateUserPrefs(30.0, "SVD")
                database.bibleBibleDatabaseQueries.insertReadingHistory("2026-10-28 12:00:00", "19", "119")
            }
            openDesktopDatabase(path).use { driver ->
                assertEquals(15L, BibleBibleDatabase.Schema.version)
                val database = BibleBibleDatabase(driver)
                val migratedVerse = database.bibleBibleDatabaseQueries.selectVersesByBookId("19", "119", "kjv").executeAsOne()
                assertEquals("Blessed are the undefiled", migratedVerse.t)
                assertNull(migratedVerse.expires_at)
                val preferences = database.bibleBibleDatabaseQueries.selectUserPrefs().executeAsOne()
                assertEquals(30.0, preferences.fontSize)
                assertEquals("SVD", preferences.bibleVersion)
                assertEquals(1, database.bibleBibleDatabaseQueries.selectReadingHistory().executeAsList().size)
                val store = ReadingSessionStore(database)
                assertNull(store.read())
                store.write(reading)
                assertEquals(reading, store.read())
                database.bibleBibleDatabaseQueries.insertSeenBiblicalWord("short-01", 1_800_000_000_000L)
                assertEquals(listOf("short-01"), database.bibleBibleDatabaseQueries.selectSeenBiblicalWordIds().executeAsList())
                database.bibleBibleDatabaseQueries.upsertActiveReadingPlan("peace_in_every_season", 1_800_000_000_000L)
                database.bibleBibleDatabaseQueries.insertReadingPlanProgress(
                    reading_id = "peace_in_every_season:d1:r1",
                    plan_id = "peace_in_every_season",
                    day_number = 1L,
                    completed_at = 1_800_000_000_000L,
                    source = "auto_scroll",
                )
                assertEquals("peace_in_every_season", database.bibleBibleDatabaseQueries.selectActiveReadingPlan().executeAsOne().plan_id)
                assertEquals(1, database.bibleBibleDatabaseQueries.selectAllReadingPlanProgress().executeAsList().size)
                database.bibleBibleDatabaseQueries.upsertShortEngagement(
                    short_id = "short-01",
                    view_count = 3L,
                    same_session_replay_count = 1L,
                    manual_revisit_count = 1L,
                    pause_count = 2L,
                    total_watch_time_ms = 42_000L,
                    last_watched_at = 1_800_000_000_000L,
                    cycle_seen = 1L,
                )
                val engagement = database.bibleBibleDatabaseQueries.selectShortEngagementById("short-01").executeAsOne()
                assertEquals(3L, engagement.view_count)
                assertEquals(42_000L, engagement.total_watch_time_ms)

                // Re-inserting existing primary keys must upsert cleanly rather than throw PK errors.
                database.bibleBibleDatabaseQueries.insertVerse(
                    uuid = "43003016-kjv",
                    id = "43003016",
                    b = "43",
                    c = "3",
                    v = "16",
                    t = "For God so loved the world",
                    version = "kjv",
                    chapterCount = 21L,
                    created_at = "2026-11-25 07:00:00",
                    updated_at = "2026-11-25 07:00:00",
                    expires_at = null,
                )
                database.bibleBibleDatabaseQueries.insertVerse(
                    uuid = "43003016-kjv",
                    id = "43003016",
                    b = "43",
                    c = "3",
                    v = "16",
                    t = "For God so loved the world (updated)",
                    version = "kjv",
                    chapterCount = 21L,
                    created_at = "2026-11-25 07:00:00",
                    updated_at = "2026-11-25 07:05:00",
                    expires_at = null,
                )
                assertEquals(
                    "For God so loved the world (updated)",
                    database.bibleBibleDatabaseQueries.selectVersesByBookId("43", "3", "kjv").executeAsOne().t,
                )
                database.bibleBibleDatabaseQueries.insertChapterCount("43-kjv", "43", "kjv", 21L, "2026-11-25")
                database.bibleBibleDatabaseQueries.insertChapterCount("43-kjv", "43", "kjv", 21L, "2026-11-26")
                assertEquals(21L, database.bibleBibleDatabaseQueries.countVersesByBookId("43", "kjv").executeAsOne().chapterCount)

                database.bibleBibleDatabaseQueries.insertLastCalled(1000L)
                database.bibleBibleDatabaseQueries.insertLastCalled(2000L)
                assertEquals(2000L, database.bibleBibleDatabaseQueries.getLastCalled().executeAsOne().time)

                // ChapterFormatMeta is schema-managed and orphan cleanup prunes entries without matching BibleVerses.
                database.bibleBibleDatabaseQueries.upsertChapterFormatMeta("v2:43:3:kjv", """[{"v":"16","p":true,"r":[[0,5]]}]""")
                database.bibleBibleDatabaseQueries.upsertChapterFormatMeta("v2:1:1:kjv", """[{"v":"1","p":true,"r":[]}]""")
                assertEquals(2L, database.bibleBibleDatabaseQueries.countChapterFormatMeta().executeAsOne())
                database.bibleBibleDatabaseQueries.deleteOrphanChapterFormatMeta()
                assertEquals(1L, database.bibleBibleDatabaseQueries.countChapterFormatMeta().executeAsOne())
                assertEquals(
                    """[{"v":"16","p":true,"r":[[0,5]]}]""",
                    database.bibleBibleDatabaseQueries.selectChapterFormatMeta("v2:43:3:kjv").executeAsOne(),
                )

                // RandomBookDiscovery persists unique book discovery counts across rounds.
                database.bibleBibleDatabaseQueries.upsertRandomBookDiscovery("GEN", 1L, 1_800_000_000_000L)
                database.bibleBibleDatabaseQueries.upsertRandomBookDiscovery("MRK", 1L, 1_800_000_001_000L)
                assertEquals(1L, database.bibleBibleDatabaseQueries.selectRandomBookDiscoveryById("GEN").executeAsOne().open_count)
                assertEquals(2, database.bibleBibleDatabaseQueries.selectAllRandomBookDiscovery().executeAsList().size)

                // SavedSermon and SermonScriptureTimestamp persist local sermon notes and timestamps.
                database.bibleBibleDatabaseQueries.upsertSavedSermon(
                    id = "sermon-01",
                    title = "Enduring Faith",
                    created_at = 1_800_000_000_000L,
                    local_original_path = "/local/sermon-01.m4a",
                    local_recap_path = "/local/sermon-01-recap.mp3",
                    local_voice_focus_path = "/local/sermon-01-vf.mp3",
                    output_mode = "both",
                    original_duration_sec = 2700L,
                    spoken_duration_sec = 2100L,
                    music_skipped_sec = 600L,
                    summary = "Trust God through endurance.",
                    key_takeaway = "Pray with patience today.",
                    recap_script = "Patient endurance inherits the promise.",
                )
                database.bibleBibleDatabaseQueries.insertSermonScriptureTimestamp(
                    id = "sermon-01:ts:0",
                    sermon_id = "sermon-01",
                    reference = "Hebrews 6:15",
                    book_usfm = "HEB",
                    chapter = 6L,
                    verse_start = 15L,
                    verse_end = 15L,
                    timestamp_seconds = 1122L,
                    context_snippet = "after he had patiently endured",
                )
                assertEquals("Enduring Faith", database.bibleBibleDatabaseQueries.selectSavedSermonById("sermon-01").executeAsOne().title)
                assertEquals(1, database.bibleBibleDatabaseQueries.selectTimestampsBySermonId("sermon-01").executeAsList().size)
            }
        } finally {
            Files.deleteIfExists(path)
        }
    }

    @Test
    fun newerNavigationReplacesTheSingleSavedLocationAndHomeCanBeSaved() {
        JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).use { driver ->
            BibleBibleDatabase.Schema.create(driver)
            val store = ReadingSessionStore(BibleBibleDatabase(driver))
            store.write(reading)
            val latest = reading.copy(bookKey = "JHN", chapter = 3, characterOffset = 20, isHome = true)
            store.write(latest)
            assertEquals(latest, store.read())
            store.clear()
            assertNull(store.read())
        }
    }
}
