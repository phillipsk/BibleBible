package data.appPrefs

import data.bible.BibleState
import data.config.CloudSessionManager
import email.kevinphillips.biblebible.cache.DriverFactory
import email.kevinphillips.biblebible.db.BibleBibleDatabase
import io.github.aakira.napier.Napier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext

internal suspend fun updateUserPreferences(fontSize: Float, selectedVersion: String) {
    try {
        withContext(Dispatchers.IO) {
            DriverFactory.createDriver()?.let { BibleBibleDatabase(driver = it) }?.let { database ->
                database.bibleBibleDatabaseQueries.updateUserPrefs(
                    fontSize = fontSize.toDouble(),
                    bibleVersion = selectedVersion,
                )
                Napier.v("updateUserPrefs :: fontSize $fontSize", tag = "AP8243")
            }
        }
    } catch (e: Exception) {
        Napier.e("Error: ${e.message}", tag = "AP8243")
    } finally {
        DriverFactory.closeDB()
    }
}

internal suspend fun updateUserPrefsBibleVersion(selectedVersion: String) {
    try {
        withContext(Dispatchers.IO) {
            DriverFactory.createDriver()?.let { BibleBibleDatabase(driver = it) }?.let { database ->
                database.bibleBibleDatabaseQueries.updateUserPrefsBibleVersion(
                    bibleVersion = selectedVersion,
                )
                Napier.v(
                    "updateUserPrefsBibleVersion :: selectedVersion $selectedVersion",
                    tag = "AP8243"
                )
            }
        }
    } catch (e: Exception) {
        Napier.e("Error: ${e.message}", tag = "AP8243")
    } finally {
        DriverFactory.closeDB()
    }
}

internal suspend fun getUserPreferences() {
    try {
        withContext(Dispatchers.IO) {
            DriverFactory.createDriver()?.let { BibleBibleDatabase(driver = it) }?.let { database ->
                val data = database.bibleBibleDatabaseQueries.selectUserPrefs().executeAsList()
                Napier.v("getUserPreferences :: data :: $data", tag = "AP8243")
                if (data.isEmpty()) {
                    val defaultFont = CloudSessionManager.readerDefaultFontSizeSp
                    database.bibleBibleDatabaseQueries.insertUserPrefs()
                    database.bibleBibleDatabaseQueries.updateUserPrefs(
                        fontSize = defaultFont.toDouble(),
                        bibleVersion = BibleState.selectedVersion,
                    )
                    withContext(Dispatchers.Main) {
                        BibleState.selectedFontSize = defaultFont
                        BibleState.restorePersistedThemeMode()
                    }
                    Napier.v("init app load user prefs :: INSERT init load font=$defaultFont", tag = "AP8243")
                } else {
                    withContext(Dispatchers.Main) {
                        BibleState.selectedFontSize = data[0].fontSize.toFloat()
                        BibleState.updateSelectedVersion(data[0].bibleVersion)
                        BibleState.restorePersistedThemeMode()
                        Napier.v(
                            "getUserPreferences :: fontSize ${BibleState.selectedFontSize} " +
                                    " bibleVersion :: ${BibleState.selectedVersion}" +
                                    " themeMode :: ${BibleState.themeMode}",
                            tag = "AP8243"
                        )
                    }
                }
            }
        }
    } catch (e: Exception) {
        Napier.e("Error: ${e.message}", tag = "AP8243")
    } finally {
        DriverFactory.closeDB()
    }
}