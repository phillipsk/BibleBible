
import androidx.compose.material.ExperimentalMaterialApi
import androidx.compose.material.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import data.analytics.AnalyticsTracker
import data.appPrefs.ObserveReadingSessionLifecycle
import data.appPrefs.ReadingSession
import data.appPrefs.getUserPreferences
import data.auth.AuthRepository
import data.bible.BibleState
import data.bible.checkDatabaseRetention
import data.bible.checkDatabaseSize
import data.bible.cleanReadingHistory
import data.bible.dailyVerseRepository
import data.bible.loadBibleBooks
import data.bible.loadBibleVersions
import data.config.CloudSessionManager
import data.diagnostics.DebugLog
import data.plans.ReadingPlanRepository
import data.sermon.SermonRepository
import email.kevinphillips.biblebible.DebugBuildFlag
import email.kevinphillips.biblebible.SetSystemBarColor
import email.kevinphillips.biblebible.cache.DriverFactory
import io.github.aakira.napier.Napier
import kotlin.experimental.ExperimentalObjCRefinement
import kotlin.native.HiddenFromObjC
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import ui.BibleBibleTheme
import ui.BibleHomeScreen
import ui.LoadingScreen

@OptIn(ExperimentalMaterialApi::class, ExperimentalObjCRefinement::class)
@HiddenFromObjC
@Composable
fun App(modifier: Modifier = Modifier) {
    BibleBibleTheme {
        ObserveReadingSessionLifecycle()

        remember {
            initializeNapier()
            true
        }
        val isLoading = remember { mutableStateOf(true) }

        SetSystemBarColor(MaterialTheme.colors.background)

        LaunchedEffect(Unit) {
            DebugLog.d(
                "App",
                "startup_begin",
                "isDebug" to DebugBuildFlag.isDebug,
                "gatewayConfigured" to CloudSessionManager.isGatewayConfigured,
            )
            AnalyticsTracker.track("app_launch", "lifecycle")
            BibleState.restorePersistedDailyVerseHighlight()
            // Warm up the singleton SQLite driver once on IO before concurrent startup tasks access it.
            withContext(Dispatchers.IO) {
                runCatching { DriverFactory.createDriver() }
            }
            launch {
                supervisorScope {
                    async {
                        runCatching { checkDatabaseRetention() }
                        runCatching { checkDatabaseSize() }
                    }
                    async { runCatching { cleanReadingHistory() } }
                    async { ReadingPlanRepository.loadLocalState() }
                    async { runCatching { SermonRepository.loadLocalSermons() } }
                    async {
                        CloudSessionManager.initializeStartupConfig()
                        AuthRepository.restoreSession()
                        if (CloudSessionManager.sessionToken.isNotBlank()) {
                            runCatching { SermonRepository.clearStaleSessionTokenErrors() }
                        }
                        ReadingPlanRepository.refreshRemoteCatalog()
                        if (CloudSessionManager.verseOfTheDayEnabled) {
                            runCatching {
                                dailyVerseRepository.get(BibleState.selectedVersion)
                            }.getOrNull()?.let { dailyVerse ->
                                BibleState.setActiveDailyVerse(dailyVerse)
                            }
                        }
                    }
                }
            }
            val versionsJob = async { loadBibleVersions() }
            val booksJob = async { loadBibleBooks() }
            versionsJob.await()
            booksJob.await()

            getUserPreferences()
            BibleState.restorePersistedParallelPreferences()
            val handledDeepLink = BibleState.consumePendingDeepLink()
            if (!handledDeepLink) {
                ReadingSession.restore()
            }

            Napier.v("App :: LaunchedEffect", tag = "BB2452")
            isLoading.value = false
            DebugLog.d(
                "App",
                "startup_complete",
                "version" to BibleState.selectedVersion,
                "startScreen" to if (BibleState.showHomePage) "home" else "scripture_reader",
                "signedIn" to AuthRepository.isSignedIn,
            )
            AnalyticsTracker.track(
                name = "app_startup_complete",
                category = "lifecycle",
                properties = mapOf(
                    "version" to BibleState.selectedVersion,
                    "startScreen" to if (BibleState.showHomePage) "home" else "scripture_reader",
                ),
            )
        }

        LaunchedEffect(isLoading.value, BibleState.pendingDeepLink) {
            if (!isLoading.value && BibleState.pendingDeepLink != null) {
                BibleState.consumePendingDeepLink()
            }
        }

        if (isLoading.value) {
            LoadingScreen(true)
        } else {
            BibleHomeScreen(
                scaffoldState = BibleState.bottomSheetScaffoldState,
                modifier = modifier,
            )
        }
    }
}


private val napierInitialized: Boolean by lazy {
    configureNapier()
}

internal fun initializeNapier() {
    if (!DebugLog.isEnabled) {
        println("Release build")
    } else if (!napierInitialized) {
        println("Napier initialization error: Napier is not initialized.")
    }
}

internal fun configureNapier(): Boolean = DebugLog.ensureNapierInitialized()
