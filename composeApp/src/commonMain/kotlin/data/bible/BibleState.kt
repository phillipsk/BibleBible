package data.bible

import androidx.compose.material.BottomSheetValue
import androidx.compose.material.ExperimentalMaterialApi
import androidx.compose.material.MaterialTheme
import androidx.compose.material.rememberBottomSheetScaffoldState
import androidx.compose.material.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import data.config.CloudSessionManager
import data.diagnostics.DebugLog
import data.GeminiModel
import data.analytics.AnalyticsTracker
import data.appPrefs.PARALLEL_SPLIT_RATIO_DEFAULT
import data.appPrefs.ParallelComparisonPrefs
import data.appPrefs.ReadingSession
import data.auth.AuthRepository
import data.notifications.PushDestinationKind
import data.notifications.ScriptureDeepLink
import data.notifications.bookNumberForUsfm
import data.notifications.usfmForBookNumber
import data.plans.ActivePlanReadingContext
import data.sermon.SermonAudioPlaybackController
import data.sermon.SermonRecordingController
import data.sermon.SermonScriptureTimestampDto
import data.shorts.ShortsPrefsBacking
import data.shorts.platformShortsPrefsBacking
import email.kevinphillips.biblebible.BuildKonfig
import email.kevinphillips.biblebible.db.SelectReadingHistory
import email.kevinphillips.biblebible.isDesktopPlatform
import io.github.aakira.napier.Napier
import kotlinx.coroutines.channels.Channel
import kotlinx.datetime.LocalDate
import kotlin.native.concurrent.ThreadLocal

@ThreadLocal
internal object BibleState {
    val RELEASE_BUILD: Boolean get() = !BuildKonfig.ENABLE_DIAGNOSTIC_LOGGING
    const val DEFAULT_BIBLE_ID = "kjv"
    val singleChapterBooksOrdinal = setOf("31", "57", "63", "64", "65")

    private val pentateuch = setOf(1, 2, 3, 4, 5)
    private val historicalBooks = setOf(6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17)
    private val poetryAndWisdom = setOf(18, 19, 20, 21, 22)
    private val majorProphets = setOf(23, 24, 25, 26, 27)
    private val minorProphets = setOf(28, 29, 30, 31, 32, 33, 34, 35, 36, 37, 38, 39)
    private val gospels = setOf(40, 41, 42, 43)
    private val acts = setOf(44)
    private val paulineEpistles = setOf(45, 46, 47, 48, 49, 50, 51, 52, 53, 54, 55, 56, 57)
    private val generalEpistles = setOf(58, 59, 60, 61, 62, 63, 64, 65)
    private val apocalypticLiterature = setOf(66)

    // Brightened jewel-tone palette harmonized with the navy base for crisp readability
    private val lightGreen = Color(0xFF3E8E89)    // Pentateuch — Luminous Seafoam Teal
    private val lightBlue = Color(0xFF3B76B0)     // Historical — Bright Sapphire Blue
    private val yellow = Color(0xFFB59442)        // Poetry & Wisdom — Warm Sunlit Gold
    private val orange = Color(0xFFB37044)        // Major Prophets — Bright Copper Amber
    private val lightPurple = Color(0xFF7B5FA8)   // Minor Prophets — Vibrant Royal Plum
    private val red = Color(0xFFB04F66)           // Gospels — Bright Crimson Rose
    private val lightRed = Color(0xFFC46854)      // Acts — Warm Terracotta Coral
    private val darkBlue = Color(0xFF4A6BB0)      // Pauline Epistles — Bright Cobalt
    private val darkGreen = Color(0xFF458C6E)     // General Epistles — Vibrant Emerald
    private val darkPurple = Color(0xFF724B99)    // Revelation — Luminous Amethyst
    private val defaultColor = Color(0xFF4F7294)  // Default — Bright Slate Blue

    @Composable
    fun getBibleBookColor(ordinal: Int): Color = when (ordinal) {
        in pentateuch -> lightGreen
        in historicalBooks -> if (sortAZ) MaterialTheme.colors.primary else lightBlue
        in poetryAndWisdom -> if (sortAZ) MaterialTheme.colors.primary else yellow
        in majorProphets -> if (sortAZ) MaterialTheme.colors.primary else orange
        in minorProphets -> if (sortAZ) MaterialTheme.colors.primary else lightPurple
        in gospels -> red
        in acts -> lightRed
        in paulineEpistles -> if (sortAZ) MaterialTheme.colors.primary else darkBlue
        in generalEpistles -> if (sortAZ) MaterialTheme.colors.primary else darkGreen
        in apocalypticLiterature -> if (sortAZ) MaterialTheme.colors.primary else darkPurple
        else -> defaultColor
    }

    var bottomSheetViewCount by mutableStateOf(0)
    var isFirstLaunch by mutableStateOf(true)
    var showHomePage by mutableStateOf(true)
    var showBiblicalShorts by mutableStateOf(false)
    var isSearchActive by mutableStateOf(false)
    var inlineSearchQuery by mutableStateOf("")
    var isInlineSearchFocused by mutableStateOf(false)
    var showReadingPlans by mutableStateOf(false)
    var showSermonCompanion by mutableStateOf(false)
    var openSermonRecorderOnEntry by mutableStateOf(false)
    var selectedSermonIdOnEntry by mutableStateOf<String?>(null)
    var pendingSermonEntryStartRecorder by mutableStateOf<Boolean?>(null)
    var hasDismissedSermonSignInGate by mutableStateOf(false)
    var showSignInDialog by mutableStateOf(false)
    var signInPromptReason by mutableStateOf<String?>(null)
    var showAccountDialog by mutableStateOf(false)
    var signedInCoinIntroCompleted by mutableStateOf(false)
    var guestCoinShimmerCompleted by mutableStateOf(false)
    var selectedShortsCategory by mutableStateOf("All")
    var autoDemoTourEnabled by mutableStateOf(false)
    var activePlanReading by mutableStateOf<ActivePlanReadingContext?>(null)
    var activeReaderScrollProgress by mutableStateOf(0f)

    var pendingDeepLink by mutableStateOf<ScriptureDeepLink?>(null)
        private set
    var navigationGeneration by mutableStateOf(0)
        private set
    var pendingTargetVerse by mutableStateOf<Int?>(null)
        private set
    var pendingTargetBookId by mutableStateOf<String?>(null)
        private set
    var pendingTargetChapter by mutableStateOf<Int?>(null)
        private set

    var highlightedVerseBookId by mutableStateOf<String?>(null)
        private set
    var highlightedVerseChapter by mutableStateOf<Int?>(null)
        private set
    var highlightedVerseStart by mutableStateOf<Int?>(null)
        private set
    var highlightedVerseEnd by mutableStateOf<Int?>(null)
        private set

    internal data class DailyVerseHighlight(
        val bookId: String,
        val bookNumber: Int,
        val chapter: Int,
        val verseStart: Int,
        val verseEnd: Int = verseStart,
        val date: String = "",
        val version: String = "",
    )

    var activeDailyVerseHighlight by mutableStateOf<DailyVerseHighlight?>(null)
        private set

    private const val KEY_ACTIVE_VOTD_BOOK_ID = "active_votd_book_id"
    private const val KEY_ACTIVE_VOTD_BOOK_NUM = "active_votd_book_num"
    private const val KEY_ACTIVE_VOTD_CHAPTER = "active_votd_chapter"
    private const val KEY_ACTIVE_VOTD_VERSE_START = "active_votd_verse_start"
    private const val KEY_ACTIVE_VOTD_VERSE_END = "active_votd_verse_end"
    private const val KEY_ACTIVE_VOTD_DATE = "active_votd_date"
    private const val KEY_ACTIVE_VOTD_VERSION = "active_votd_version"

    fun setActiveDailyVerse(dailyVerse: DailyVerse) {
        val data = dailyVerse.data
        val resolvedUsfm = data.bookUsfm?.trim()?.uppercase()?.takeIf { it.isNotBlank() }
            ?: usfmForBookNumber(data.bookNumber)
            ?: return
        setActiveDailyVerse(
            bookId = resolvedUsfm,
            bookNumber = data.bookNumber,
            chapter = data.chapter,
            verseStart = data.verse,
            verseEnd = data.verse,
            date = dailyVerse.date,
            version = dailyVerse.version,
        )
    }

    fun setActiveDailyVerse(
        bookId: String,
        bookNumber: Int? = null,
        chapter: Int,
        verseStart: Int,
        verseEnd: Int = verseStart,
        date: String = "",
        version: String = "",
    ) {
        val cleanBookId = bookId.trim().uppercase()
        if (cleanBookId.isBlank() || chapter < 1 || verseStart < 1) return
        val resolvedBookNumber = bookNumber ?: bookNumberForUsfm(cleanBookId) ?: 1
        val safeChapter = chapter.coerceAtLeast(1)
        val safeStart = verseStart.coerceAtLeast(1)
        val safeEnd = verseEnd.coerceAtLeast(safeStart)
        val cleanDate = date.trim()
        val cleanVersion = version.trim().uppercase()
        activeDailyVerseHighlight = DailyVerseHighlight(
            bookId = cleanBookId,
            bookNumber = resolvedBookNumber,
            chapter = safeChapter,
            verseStart = safeStart,
            verseEnd = safeEnd,
            date = cleanDate,
            version = cleanVersion,
        )
        runCatching {
            val prefs = platformShortsPrefsBacking()
            prefs.putString(KEY_ACTIVE_VOTD_BOOK_ID, cleanBookId)
            prefs.putInt(KEY_ACTIVE_VOTD_BOOK_NUM, resolvedBookNumber)
            prefs.putInt(KEY_ACTIVE_VOTD_CHAPTER, safeChapter)
            prefs.putInt(KEY_ACTIVE_VOTD_VERSE_START, safeStart)
            prefs.putInt(KEY_ACTIVE_VOTD_VERSE_END, safeEnd)
            prefs.putString(KEY_ACTIVE_VOTD_DATE, cleanDate)
            prefs.putString(KEY_ACTIVE_VOTD_VERSION, cleanVersion)
        }
    }

    fun restorePersistedDailyVerseHighlight() {
        runCatching {
            val prefs = platformShortsPrefsBacking()
            val savedBookId = prefs.getString(KEY_ACTIVE_VOTD_BOOK_ID)?.trim()?.uppercase().orEmpty()
            val savedBookNum = prefs.getInt(KEY_ACTIVE_VOTD_BOOK_NUM, 0)
            val savedChapter = prefs.getInt(KEY_ACTIVE_VOTD_CHAPTER, 0)
            val savedStart = prefs.getInt(KEY_ACTIVE_VOTD_VERSE_START, 0)
            val savedEnd = prefs.getInt(KEY_ACTIVE_VOTD_VERSE_END, savedStart).coerceAtLeast(savedStart)
            val savedDate = prefs.getString(KEY_ACTIVE_VOTD_DATE).orEmpty()
            val savedVersion = prefs.getString(KEY_ACTIVE_VOTD_VERSION).orEmpty()
            if (savedBookId.isNotBlank() && savedChapter >= 1 && savedStart >= 1) {
                activeDailyVerseHighlight = DailyVerseHighlight(
                    bookId = savedBookId,
                    bookNumber = savedBookNum.takeIf { it in 1..66 } ?: bookNumberForUsfm(savedBookId) ?: 1,
                    chapter = savedChapter,
                    verseStart = savedStart,
                    verseEnd = savedEnd,
                    date = savedDate,
                    version = savedVersion,
                )
            }
        }
    }

    fun clearActiveDailyVerseHighlight() {
        activeDailyVerseHighlight = null
        runCatching {
            val prefs = platformShortsPrefsBacking()
            prefs.putString(KEY_ACTIVE_VOTD_BOOK_ID, "")
            prefs.putInt(KEY_ACTIVE_VOTD_BOOK_NUM, 0)
            prefs.putInt(KEY_ACTIVE_VOTD_CHAPTER, 0)
            prefs.putInt(KEY_ACTIVE_VOTD_VERSE_START, 0)
            prefs.putInt(KEY_ACTIVE_VOTD_VERSE_END, 0)
            prefs.putString(KEY_ACTIVE_VOTD_DATE, "")
            prefs.putString(KEY_ACTIVE_VOTD_VERSION, "")
        }
    }

    fun effectiveHighlightRangeForChapter(bookId: String, chapter: Int): IntRange? {
        if (bookId.isBlank() || chapter < 1) return null
        val explicitStart = highlightedVerseStart
        if (highlightedVerseBookId.equals(bookId, ignoreCase = true) &&
            highlightedVerseChapter == chapter &&
            explicitStart != null &&
            explicitStart >= 1
        ) {
            return explicitStart..(highlightedVerseEnd ?: explicitStart).coerceAtLeast(explicitStart)
        }
        val daily = activeDailyVerseHighlight
        if (daily != null &&
            daily.bookId.equals(bookId, ignoreCase = true) &&
            daily.chapter == chapter
        ) {
            return daily.verseStart..daily.verseEnd.coerceAtLeast(daily.verseStart)
        }
        return null
    }

    fun enqueueDeepLink(link: ScriptureDeepLink) {
        pendingDeepLink = link
    }

    fun clearPendingTargetVerse() {
        pendingTargetVerse = null
        pendingTargetBookId = null
        pendingTargetChapter = null
    }

    fun clearHighlightedVerse() {
        highlightedVerseBookId = null
        highlightedVerseChapter = null
        highlightedVerseStart = null
        highlightedVerseEnd = null
    }

    fun focusScriptureVerse(
        bookId: String,
        chapter: Int,
        verseStart: Int,
        verseEnd: Int = verseStart,
    ) {
        val safeChapter = chapter.coerceAtLeast(1)
        val safeStart = verseStart.coerceAtLeast(1)
        val safeEnd = verseEnd.coerceAtLeast(safeStart)
        highlightedVerseBookId = bookId
        highlightedVerseChapter = safeChapter
        highlightedVerseStart = safeStart
        highlightedVerseEnd = safeEnd
        pendingTargetVerse = safeStart
        pendingTargetBookId = bookId
        pendingTargetChapter = safeChapter
    }

    internal suspend fun consumePendingDeepLink(
        fetchDailyVerseData: suspend (String) -> DailyVerseData? = { version ->
            runCatching { fetchDailyVerse(version).data }.getOrNull()
        },
    ): Boolean {
        val link = pendingDeepLink ?: return false
        pendingDeepLink = null

        when (link.destination) {
            PushDestinationKind.BIBLICAL_WORDS -> {
                isSearchActive = false
                showReadingPlans = false
                activePlanReading = null
                showHomePage = true
                openBiblicalShorts(link.shortsCategory ?: "All")
                AnalyticsTracker.track(
                    "push_deeplink_opened",
                    "notifications",
                    mapOf(
                        "destination" to "biblical_words",
                        "category" to (link.shortsCategory ?: "All"),
                    ),
                )
                return true
            }
            PushDestinationKind.HOME -> {
                isSearchActive = false
                showReadingPlans = false
                activePlanReading = null
                returnToShortsOnBack = false
                closeBiblicalShorts()
                showHomePage = true
                AnalyticsTracker.track(
                    "push_deeplink_opened",
                    "notifications",
                    mapOf("destination" to "home"),
                )
                return true
            }
            PushDestinationKind.SCRIPTURE -> Unit
        }

        val targetRef = if (link.fetchDailyIfMissing) {
            val requestedVersion = link.version ?: selectedVersion
            val daily = runCatching { fetchDailyVerseData(requestedVersion) }.getOrNull()
            if (daily != null && daily.chapter >= 1) {
                val usfm = daily.bookUsfm?.trim()?.uppercase()?.takeIf { it.isNotBlank() }
                    ?: usfmForBookNumber(daily.bookNumber)
                    ?: "JHN"
                ScriptureDeepLink(
                    bookUsfm = usfm,
                    bookNumber = daily.bookNumber,
                    chapter = daily.chapter.coerceAtLeast(1),
                    verse = daily.verse.coerceAtLeast(1),
                    version = link.version,
                )
            } else {
                ScriptureDeepLink(
                    bookUsfm = "JHN",
                    bookNumber = 43,
                    chapter = 3,
                    verse = 16,
                    version = link.version,
                )
            }
        } else {
            link
        }

        if (!targetRef.version.isNullOrBlank()) {
            val versions = bibleVersions.data
            if (versions.isEmpty() || versions.any { it.abbreviation.equals(targetRef.version, ignoreCase = true) }) {
                updateSelectedVersion(targetRef.version)
            }
        }

        val books = bibleBooks.data.orEmpty()
        val resolvedUsfm = targetRef.bookUsfm.ifBlank { usfmForBookNumber(targetRef.bookNumber) ?: "JHN" }
        val resolvedNumber = targetRef.bookNumber ?: bookNumberForUsfm(resolvedUsfm)
        val matchedBook = books.find {
            it.bookId.equals(resolvedUsfm, ignoreCase = true)
        } ?: resolvedNumber?.let { num ->
            books.getOrNull(num - 1)
        } ?: BookData(
            id = resolvedUsfm,
            name = resolvedNumber?.let { bibleBooksFull.getOrNull(it - 1) } ?: resolvedUsfm,
            chapters = listOf(Chapter(bookId = "$resolvedUsfm.intro")) +
                (1..targetRef.chapter.coerceAtLeast(1)).map { ch ->
                    Chapter(
                        name = "$resolvedUsfm.$ch",
                        bookId = resolvedUsfm,
                        number = ch.toString(),
                        position = ch,
                    )
                },
        )

        isSearchActive = false
        isInlineSearchFocused = false
        inlineSearchQuery = ""
        showReadingPlans = false
        activePlanReading = null
        returnToShortsOnBack = false
        closeBiblicalShorts()
        restoreReadingLocation(matchedBook, targetRef.chapter.coerceAtLeast(1))
        val targetChapter = targetRef.chapter.coerceAtLeast(1)
        val targetVerse = targetRef.verse.coerceAtLeast(1)
        if (link.isDailyVerse || link.fetchDailyIfMissing) {
            setActiveDailyVerse(
                bookId = matchedBook.bookId,
                bookNumber = resolvedNumber,
                chapter = targetChapter,
                verseStart = targetVerse,
                verseEnd = targetVerse,
                version = targetRef.version ?: selectedVersion,
            )
        }
        focusScriptureVerse(
            bookId = matchedBook.bookId,
            chapter = targetChapter,
            verseStart = targetVerse,
            verseEnd = targetVerse,
        )
        AnalyticsTracker.trackBookSelected(
            bookId = matchedBook.bookId,
            bookName = matchedBook.name ?: resolvedUsfm,
            source = "votd_notification",
        )
        return true
    }

    fun openBiblicalShorts(category: String = "All") {
        if (!CloudSessionManager.biblicalShortsEnabled) return
        SermonAudioPlaybackController.pause()
        selectedShortsCategory = category
        showBiblicalShorts = true
        DebugLog.d("Nav", "open_biblical_shorts", "category" to category)
        AnalyticsTracker.track(
            "shorts_feed_opened",
            "biblical_shorts",
            mapOf("category" to category),
        )
    }

    fun closeBiblicalShorts() {
        if (showBiblicalShorts) {
            DebugLog.d("Nav", "close_biblical_shorts", "category" to selectedShortsCategory)
            AnalyticsTracker.track(
                "shorts_feed_closed",
                "biblical_shorts",
                mapOf("category" to selectedShortsCategory),
            )
        }
        showBiblicalShorts = false
    }

    val snackBarChannel = Channel<String>(capacity = 1)
    private var nextToastId: Long = 0L
    var activeToast by mutableStateOf<AppToastMessage?>(null)
        internal set
    val toastChannel = Channel<AppToastMessage>(Channel.BUFFERED)

    fun showToast(
        message: String,
        tone: AppToastTone = AppToastTone.INFO,
        durationMs: Long = 2800L,
    ) {
        val clean = message.trim()
        if (clean.isEmpty()) return
        nextToastId += 1L
        val toast = AppToastMessage(
            id = nextToastId,
            message = clean,
            tone = tone,
            durationMs = durationMs.coerceAtLeast(1000L),
        )
        activeToast = toast
        toastChannel.trySend(toast)
        DebugLog.d("Toast", "show", "tone" to tone.name.lowercase(), "msg" to clean.take(100))
    }

    fun showSuccessToast(message: String, durationMs: Long = 2800L) {
        showToast(message = message, tone = AppToastTone.SUCCESS, durationMs = durationMs)
    }

    fun showInfoToast(message: String, durationMs: Long = 2600L) {
        showToast(message = message, tone = AppToastTone.INFO, durationMs = durationMs)
    }

    fun showErrorToast(message: String, durationMs: Long = 3600L) {
        showToast(message = message, tone = AppToastTone.ERROR, durationMs = durationMs)
    }

    fun dismissToast() {
        activeToast = null
    }

    @OptIn(ExperimentalMaterialApi::class)
    val bottomSheetScaffoldState
        @Composable
        get() = rememberBottomSheetScaffoldState(
            bottomSheetState = rememberBottomSheetState(BottomSheetValue.Collapsed),
        )

    var bibleVersions by mutableStateOf(BibleVersions())
        private set

    fun updateBibleVersions(newVersions: BibleVersions) {
        bibleVersions = BibleVersions(data = newVersions.data)
        if (newVersions.data.isNotEmpty() && _selectedVersion.value.isNotEmpty()) {
            val stillValid = newVersions.data.any {
                it.abbreviation.equals(_selectedVersion.value, ignoreCase = true)
            }
            if (!stillValid) {
                _selectedVersion.value = normalizedTranslation(_selectedVersion.value)
            }
        }
        if (newVersions.data.isNotEmpty() && secondaryVersion.isNotEmpty()) {
            val secondaryValid = newVersions.data.any {
                it.abbreviation.equals(secondaryVersion, ignoreCase = true)
            } && !secondaryVersion.equals(_selectedVersion.value, ignoreCase = true)
            if (!secondaryValid) {
                val retiredSecondary = secondaryVersion
                secondaryVersion = defaultSecondaryVersionFor(selectedVersion, newVersions.data)
                if (parallelSecondaryChapter?.version.equals(retiredSecondary, ignoreCase = true)) {
                    parallelSecondaryChapter = null
                    parallelSecondaryError = null
                }
            }
        }
    }

    fun versionMetadata(versionAbbr: String = selectedVersion): BibleVersion? =
        bibleVersions.data.firstOrNull {
            it.abbreviation.equals(versionAbbr, ignoreCase = true)
        }

    fun activeVersionMetadata(): BibleVersion? = versionMetadata(selectedVersion)

    fun isActiveVersionAiTextAllowed(versionAbbr: String = selectedVersion): Boolean {
        val meta = versionMetadata(versionAbbr)
        if (meta != null) return meta.aiTextAllowed
        return versionAbbr.trim().uppercase() !in setOf("NKJV", "NLT", "ESV")
    }

    internal var parallelPrefsBackingOverrideForTesting: ShortsPrefsBacking? = null

    private fun resolveParallelPrefsBacking(backing: ShortsPrefsBacking?): ShortsPrefsBacking =
        backing ?: parallelPrefsBackingOverrideForTesting ?: platformShortsPrefsBacking()

    var parallelEnabled by mutableStateOf(false)
        private set

    var secondaryVersion by mutableStateOf("")
        private set

    var parallelSplitRatio by mutableStateOf(PARALLEL_SPLIT_RATIO_DEFAULT)
        private set

    var parallelSyncEnabled by mutableStateOf(true)
        private set

    var parallelSecondaryChapter by mutableStateOf<BibleChapterUIState?>(null)
        private set

    var parallelSecondaryLoading by mutableStateOf(false)
        private set

    var parallelSecondaryError by mutableStateOf<String?>(null)
        private set

    var parallelAudioVersion by mutableStateOf<String?>(null)

    var activeReaderCenteredVerse by mutableStateOf<Int?>(null)

    var quickPeekVerseNumber by mutableStateOf<Int?>(null)
        private set

    var quickPeekBookId by mutableStateOf<String?>(null)
        private set

    var quickPeekChapter by mutableStateOf<Int?>(null)
        private set

    var quickPeekExtraVersion by mutableStateOf("")
        private set

    var quickPeekVersionChapters by mutableStateOf<Map<String, BibleChapterUIState>>(emptyMap())
        private set

    var quickPeekLoadingVersions by mutableStateOf<Set<String>>(emptySet())
        private set

    var quickPeekErrors by mutableStateOf<Map<String, String>>(emptyMap())
        private set

    val isQuickPeekOpen: Boolean
        get() = quickPeekVerseNumber != null && quickPeekBookId != null && quickPeekChapter != null

    val isParallelModeActive: Boolean
        get() = parallelEnabled && data.config.CloudSessionManager.parallelComparisonEnabled

    fun resolvedSecondaryVersion(): String {
        val candidate = secondaryVersion.trim().uppercase()
        if (candidate.isNotEmpty() && !candidate.equals(selectedVersion, ignoreCase = true)) {
            val catalog = bibleVersions.data
            if (catalog.isEmpty() || catalog.any { it.abbreviation.equals(candidate, ignoreCase = true) }) {
                return candidate
            }
        }
        return defaultSecondaryVersionFor(selectedVersion, bibleVersions.data)
    }

    fun isParallelAiTextAllowed(): Boolean =
        isActiveVersionAiTextAllowed(selectedVersion) &&
            (!isParallelModeActive || isActiveVersionAiTextAllowed(resolvedSecondaryVersion()))

    fun restorePersistedParallelPreferences(backing: ShortsPrefsBacking? = null) {
        val resolvedBacking = resolveParallelPrefsBacking(backing)
        val loaded = ParallelComparisonPrefs.load(resolvedBacking)
        parallelSplitRatio = loaded.splitRatio
        parallelSyncEnabled = loaded.syncEnabled
        val candidateSecondary = loaded.secondaryVersion
        secondaryVersion = if (
            candidateSecondary.isNotBlank() &&
            !candidateSecondary.equals(selectedVersion, ignoreCase = true) &&
            (bibleVersions.data.isEmpty() || bibleVersions.data.any {
                it.abbreviation.equals(candidateSecondary, ignoreCase = true)
            })
        ) {
            candidateSecondary
        } else {
            defaultSecondaryVersionFor(selectedVersion, bibleVersions.data)
        }
        parallelEnabled = loaded.enabled
    }

    fun setParallelEnabled(
        enabled: Boolean,
        persist: Boolean = true,
        backing: ShortsPrefsBacking? = null,
    ) {
        val resolvedBacking = resolveParallelPrefsBacking(backing)
        if (enabled) {
            val resolvedSecondary = resolvedSecondaryVersion()
            if (secondaryVersion != resolvedSecondary) {
                secondaryVersion = resolvedSecondary
            }
            if (persist) {
                ParallelComparisonPrefs.saveSecondaryVersion(resolvedSecondary, resolvedBacking)
            }
            if (GeminiModel.showSummary) {
                GeminiModel.cancelPendingSummary(preserveShowSummary = false)
            }
        } else {
            parallelSecondaryLoading = false
            parallelSecondaryError = null
        }
        parallelEnabled = enabled
        if (persist) {
            ParallelComparisonPrefs.saveEnabled(enabled, resolvedBacking)
        }
        AnalyticsTracker.track(
            name = "parallel_mode_toggled",
            category = "reading",
            properties = mapOf(
                "enabled" to enabled.toString(),
                "primary" to selectedVersion,
                "secondary" to resolvedSecondaryVersion(),
            ),
        )
    }

    fun updateSecondaryVersion(
        version: String,
        persist: Boolean = true,
        backing: ShortsPrefsBacking? = null,
    ): Boolean {
        val resolvedBacking = resolveParallelPrefsBacking(backing)
        val target = normalizedTranslation(version)
        val previousPrimary = selectedVersion
        val previousSecondary = resolvedSecondaryVersion()

        if (target.equals(previousPrimary, ignoreCase = true)) {
            val nextPrimary = if (!previousSecondary.equals(target, ignoreCase = true)) {
                previousSecondary
            } else {
                defaultSecondaryVersionFor(target, bibleVersions.data)
            }
            secondaryVersion = target
            _selectedVersion.value = nextPrimary
            swapLoadedChapterStatesIfMatching()
            if (persist) {
                ParallelComparisonPrefs.saveSecondaryVersion(target, resolvedBacking)
            }
            AnalyticsTracker.track(
                name = "parallel_versions_auto_swapped",
                category = "reading",
                properties = mapOf(
                    "source" to "secondary_picker",
                    "primary" to nextPrimary,
                    "secondary" to target,
                ),
            )
            return true
        }

        if (!secondaryVersion.equals(target, ignoreCase = true)) {
            secondaryVersion = target
            parallelSecondaryChapter = null
            parallelSecondaryLoading = false
            parallelSecondaryError = null
        }
        if (persist) {
            ParallelComparisonPrefs.saveSecondaryVersion(target, resolvedBacking)
        }
        AnalyticsTracker.track(
            name = "parallel_secondary_changed",
            category = "reading",
            properties = mapOf(
                "primary" to previousPrimary,
                "secondary" to target,
            ),
        )
        return false
    }

    fun swapParallelVersions(
        persist: Boolean = true,
        backing: ShortsPrefsBacking? = null,
    ): Pair<String, String> {
        val resolvedBacking = resolveParallelPrefsBacking(backing)
        val currentPrimary = selectedVersion
        val currentSecondary = resolvedSecondaryVersion()
        if (currentPrimary.equals(currentSecondary, ignoreCase = true)) {
            return currentPrimary to currentSecondary
        }
        secondaryVersion = currentPrimary
        _selectedVersion.value = currentSecondary
        swapLoadedChapterStatesIfMatching()
        if (persist) {
            ParallelComparisonPrefs.saveSecondaryVersion(currentPrimary, resolvedBacking)
        }
        AnalyticsTracker.track(
            name = "parallel_versions_swapped",
            category = "reading",
            properties = mapOf(
                "primary" to currentSecondary,
                "secondary" to currentPrimary,
            ),
        )
        return currentSecondary to currentPrimary
    }

    fun updateParallelSplitRatio(
        ratio: Float,
        persist: Boolean = false,
        backing: ShortsPrefsBacking? = null,
    ) {
        val clamped = ParallelComparisonPrefs.clampSplitRatio(ratio)
        parallelSplitRatio = clamped
        if (persist) {
            ParallelComparisonPrefs.saveSplitRatio(clamped, resolveParallelPrefsBacking(backing))
        }
    }

    fun setParallelSyncEnabled(
        enabled: Boolean,
        persist: Boolean = true,
        backing: ShortsPrefsBacking? = null,
    ) {
        parallelSyncEnabled = enabled
        if (persist) {
            ParallelComparisonPrefs.saveSyncEnabled(enabled, resolveParallelPrefsBacking(backing))
        }
        AnalyticsTracker.track(
            name = "parallel_sync_toggled",
            category = "reading",
            properties = mapOf("enabled" to enabled.toString()),
        )
    }

    fun setParallelSecondaryLoading(loading: Boolean, error: String? = null) {
        parallelSecondaryLoading = loading
        parallelSecondaryError = error
    }

    fun updateParallelSecondaryChapter(
        newChapter: List<BibleChapter>,
        chapterCount: ChapterCount?,
        version: String,
    ) {
        parallelSecondaryChapter = buildBibleChapterUIState(newChapter, chapterCount, version)
        parallelSecondaryLoading = false
        parallelSecondaryError = null
    }

    fun resolvedQuickPeekVersions(): List<String> =
        resolveQuickPeekVersions(
            primaryVersion = selectedVersion,
            secondaryVersion = resolvedSecondaryVersion(),
            extraVersion = quickPeekExtraVersion,
            availableVersions = bibleVersions.data,
        )

    fun openQuickPeek(
        bookId: String,
        chapter: Int,
        verseNumber: Int,
        source: String = "verse_tap",
    ) {
        if (!CloudSessionManager.parallelComparisonEnabled || bibleVersions.data.size < 2) return
        val cleanBookId = bookId.trim().uppercase()
        if (cleanBookId.isEmpty()) return
        val safeChapter = chapter.coerceAtLeast(1)
        val safeVerse = verseNumber.coerceAtLeast(1)
        if (!quickPeekBookId.equals(cleanBookId, ignoreCase = true) || quickPeekChapter != safeChapter) {
            quickPeekVersionChapters = emptyMap()
            quickPeekLoadingVersions = emptySet()
            quickPeekErrors = emptyMap()
        }
        quickPeekBookId = cleanBookId
        quickPeekChapter = safeChapter
        quickPeekVerseNumber = safeVerse
        AnalyticsTracker.track(
            name = "parallel_quick_peek_opened",
            category = "reading",
            properties = mapOf(
                "source" to source,
                "verse" to safeVerse.toString(),
                "primary" to selectedVersion,
                "secondary" to resolvedSecondaryVersion(),
            ),
        )
    }

    fun openQuickPeekForCurrentChapter(source: String = "settings"): Boolean {
        if (!CloudSessionManager.parallelComparisonEnabled || bibleVersions.data.size < 2) return false
        val cleanBookId = selectedBook.bookId.trim().uppercase()
        if (cleanBookId.isEmpty()) return false
        val chapterNum = bibleChapter?.chapterId
            ?: selectedChapter.substringAfter('.').toIntOrNull()
            ?: 1
        val safeChapter = chapterNum.coerceAtLeast(1)
        val targetVerse = resolveQuickPeekTargetVerse(
            highlightedRange = effectiveHighlightRangeForChapter(cleanBookId, safeChapter),
            centeredVerse = activeReaderCenteredVerse,
            availableVerses = bibleChapter?.verses.orEmpty(),
        )
        openQuickPeek(
            bookId = cleanBookId,
            chapter = safeChapter,
            verseNumber = targetVerse,
            source = source,
        )
        return true
    }

    fun updateQuickPeekVerse(verseNumber: Int) {
        if (!isQuickPeekOpen) return
        quickPeekVerseNumber = verseNumber.coerceAtLeast(1)
    }

    fun updateQuickPeekExtraVersion(version: String) {
        val target = normalizedTranslation(version)
        if (!target.equals(selectedVersion, ignoreCase = true) &&
            !target.equals(resolvedSecondaryVersion(), ignoreCase = true)
        ) {
            quickPeekExtraVersion = target
        }
    }

    fun setQuickPeekVersionLoading(
        version: String,
        loading: Boolean,
        error: String? = null,
    ) {
        val clean = version.trim().uppercase()
        if (clean.isEmpty()) return
        quickPeekLoadingVersions = if (loading) {
            quickPeekLoadingVersions + clean
        } else {
            quickPeekLoadingVersions - clean
        }
        quickPeekErrors = if (error != null) {
            quickPeekErrors + (clean to error)
        } else {
            quickPeekErrors - clean
        }
    }

    fun updateQuickPeekVersionChapter(
        version: String,
        chapterState: BibleChapterUIState,
    ) {
        val clean = version.trim().uppercase()
        if (clean.isEmpty()) return
        quickPeekVersionChapters = quickPeekVersionChapters + (clean to chapterState)
        quickPeekLoadingVersions = quickPeekLoadingVersions - clean
        quickPeekErrors = quickPeekErrors - clean
    }

    fun closeQuickPeek() {
        quickPeekVerseNumber = null
        quickPeekBookId = null
        quickPeekChapter = null
        quickPeekLoadingVersions = emptySet()
        quickPeekErrors = emptyMap()
    }

    fun resetParallelStateForTesting() {
        parallelEnabled = false
        secondaryVersion = ""
        parallelSplitRatio = PARALLEL_SPLIT_RATIO_DEFAULT
        parallelSyncEnabled = true
        parallelSecondaryChapter = null
        parallelSecondaryLoading = false
        parallelSecondaryError = null
        parallelAudioVersion = null
        parallelPrefsBackingOverrideForTesting = null
        activeReaderCenteredVerse = null
        quickPeekExtraVersion = ""
        quickPeekVersionChapters = emptyMap()
        closeQuickPeek()
    }

    private fun swapLoadedChapterStatesIfMatching() {
        val primaryLoaded = bibleChapter
        val secondaryLoaded = parallelSecondaryChapter
        if (primaryLoaded != null &&
            secondaryLoaded != null &&
            primaryLoaded.bookId == secondaryLoaded.bookId &&
            primaryLoaded.chapterId == secondaryLoaded.chapterId &&
            primaryLoaded.text != null &&
            secondaryLoaded.text != null
        ) {
            bibleChapter = secondaryLoaded.copy(chapterList = primaryLoaded.chapterList ?: secondaryLoaded.chapterList)
            parallelSecondaryChapter = primaryLoaded
            parallelSecondaryLoading = false
            parallelSecondaryError = null
        } else {
            parallelSecondaryChapter = null
            parallelSecondaryError = null
        }
    }

    private var _selectedVersion: MutableState<String> = mutableStateOf("")
        get() {
            if (field.value.isEmpty()) {
                field.value = bibleVersions.data.find {
                    it.abbreviation?.contains("KJV") == true
                }?.abbreviation ?: "KJV"
            }
            return field
        }
    val selectedVersion: String by _selectedVersion

    internal fun updateSelectedVersion(version: String? = null) {
        Napier.v("updateSelectedVersion: $version", tag = "AP8243")
        val previousPrimary = _selectedVersion.value.ifBlank { selectedVersion }
        val target = normalizedTranslation(version ?: previousPrimary)
        if (parallelEnabled && target.equals(resolvedSecondaryVersion(), ignoreCase = true)) {
            val candidate = if (!previousPrimary.equals(target, ignoreCase = true) && previousPrimary.isNotBlank()) {
                normalizedTranslation(previousPrimary)
            } else {
                defaultSecondaryVersionFor(target, bibleVersions.data)
            }
            if (!candidate.equals(target, ignoreCase = true)) {
                secondaryVersion = candidate
                ParallelComparisonPrefs.saveSecondaryVersion(candidate, resolveParallelPrefsBacking(null))
                swapLoadedChapterStatesIfMatching()
            }
        }
        _selectedVersion.value = target
    }

    var bibleBooks by mutableStateOf(BibleBooksResponse())
        private set

    val uiBooks: BibleBooksResponse
        get() = if (!sortAZ) {
            bibleBooks
        } else {
            bibleBooks.copy(data = bibleBooks.data?.sortedBy { it.name })
        }

    internal fun updateBooks(newBooks: BibleBooksResponse) {
        bibleBooks = newBooks
    }

    var sortAZ by mutableStateOf(false)
        internal set

    val selectedSortType get() = if (sortAZ) "A-Z" else "OT-NT"

    val fontSizeOptions = if (isDesktopPlatform()) {
        listOf(16f, 20f, 24f, 28f, 32f, 36f, 40f, 44f, 48f, 52f, 56f, 60f, 64f, 68f, 72f)
    } else {
        listOf(16f, 18f, 20f, 22f, 24f, 26f, 28f, 30f)
    }

    var selectedFontSize by mutableStateOf(22f)

    var selectedBook by mutableStateOf(BookData())
        private set

    var selectedChapter by mutableStateOf("")
        private set

    internal fun updateSelectedChapter(chapter: String? = null) {
        Napier.v("updateSelectedChapter: $chapter", tag = "BB2452")
        val resolved = chapter ?: "${selectedBook.bookId}.1"
        val resolvedChapterNum = resolved.substringAfter('.', missingDelimiterValue = "").toIntOrNull()
        if (highlightedVerseBookId != null &&
            (!highlightedVerseBookId.equals(selectedBook.bookId, ignoreCase = true) ||
                (resolvedChapterNum != null && highlightedVerseChapter != resolvedChapterNum))
        ) {
            clearHighlightedVerse()
        }
        if (isQuickPeekOpen &&
            (!quickPeekBookId.equals(selectedBook.bookId, ignoreCase = true) ||
                (resolvedChapterNum != null && quickPeekChapter != resolvedChapterNum))
        ) {
            closeQuickPeek()
            activeReaderCenteredVerse = null
        }
        selectedChapter = resolved
        if (!showHomePage && !showSermonCompanion && !showReadingPlans && !showBiblicalShorts) {
            recordBrowsedSermonChapter(selectedBook, resolvedChapterNum ?: 1)
        }
    }

    internal fun recordBrowsedSermonChapter(
        book: BookData = selectedBook,
        chapter: Int = selectedChapter.substringAfter('.', missingDelimiterValue = "").toIntOrNull() ?: 1,
        verseStart: Int = 1,
    ) {
        if (!SermonRecordingController.isRecording) return
        val usfm = book.bookId.ifBlank { return }
        val displayName = book.name?.takeIf { it.isNotBlank() } ?: book.cleanedName ?: usfm
        SermonRecordingController.recordBrowsedScripture(
            bookUsfm = usfm,
            bookName = displayName,
            chapter = chapter.coerceAtLeast(1),
            verseStart = verseStart,
        )
    }

    fun updateSelectedBook(newBook: BookData) {
        if (newBook.bookId != selectedBook.bookId) {
            dailyVerseSwipeOrigin = null
            GeminiModel.cancelPendingSummary()
            if (highlightedVerseBookId != null &&
                !highlightedVerseBookId.equals(newBook.bookId, ignoreCase = true)
            ) {
                clearHighlightedVerse()
            }
            if (isQuickPeekOpen && !quickPeekBookId.equals(newBook.bookId, ignoreCase = true)) {
                closeQuickPeek()
            }
            activeReaderCenteredVerse = null
        }
        selectedBook = newBook
    }

    private var dailyVerseSwipeOrigin by mutableStateOf<Pair<String, Int>?>(null)
    internal val hasDailyVerseSwipeOrigin: Boolean get() = dailyVerseSwipeOrigin != null

    internal fun returnsHomeFromDailyVerse(book: BookData, chapter: Int): Boolean =
        dailyVerseSwipeOrigin == (book.bookId to chapter)

    internal fun clearDailyVerseSwipeOriginIfMoved(book: BookData, chapter: Int) {
        if (hasDailyVerseSwipeOrigin && !returnsHomeFromDailyVerse(book, chapter)) {
            dailyVerseSwipeOrigin = null
        }
    }

    internal fun restoreReadingLocation(book: BookData, chapter: Int, fromHomeDailyVerse: Boolean = false) {
        // Explicit navigation jumps (home/history/deep links/Shorts Read Now) always start in scripture view
        GeminiModel.cancelPendingSummary(preserveShowSummary = false)
        closeQuickPeek()
        activeReaderCenteredVerse = null
        updateSelectedBook(book)
        dailyVerseSwipeOrigin = if (fromHomeDailyVerse) book.bookId to chapter else null
        updateSelectedChapter("${book.bookId}.$chapter")
        val bookId = getBookOrdinal(book.remoteKey)
        val loaded = bibleChapter
        if (loaded?.bookId != bookId || loaded.chapterId != chapter || loaded.text == null ||
            !loaded.version.equals(selectedVersion, ignoreCase = true)
        ) {
            bibleChapter = BibleChapterUIState(
                bookId = bookId,
                chapterId = chapter,
                chapterList = book.chapterListBookData.orEmpty().mapNotNull { it.number?.toLongOrNull() },
            )
        }
        val loadedSecondary = parallelSecondaryChapter
        if (loadedSecondary != null &&
            (loadedSecondary.bookId != bookId ||
                loadedSecondary.chapterId != chapter ||
                !loadedSecondary.version.equals(resolvedSecondaryVersion(), ignoreCase = true))
        ) {
            parallelSecondaryChapter = null
            parallelSecondaryLoading = false
            parallelSecondaryError = null
        }
        showHomePage = false
        navigationGeneration += 1
        DebugLog.d("Nav", "open_reader", "book" to book.bookId, "chapter" to chapter, "version" to selectedVersion)
        recordBrowsedSermonChapter(book, chapter)
    }

    internal fun discardReadingLocation() {
        bibleChapter = BibleChapterUIState()
        parallelSecondaryChapter = null
        parallelSecondaryLoading = false
        parallelSecondaryError = null
        closeQuickPeek()
        activeReaderCenteredVerse = null
        clearPendingTargetVerse()
        clearHighlightedVerse()
        GeminiModel.cancelPendingSummary()
        showHomePage = true
    }

    var bibleChapter by mutableStateOf<BibleChapterUIState?>(BibleChapterUIState())
        private set

    fun updateBibleChapter(
        newChapter: List<BibleChapter>,
        chapterCount: ChapterCount?,
        version: String,
    ) {
        bibleChapter = buildBibleChapterUIState(newChapter, chapterCount, version)
    }

    internal fun buildBibleChapterUIState(
        newChapter: List<BibleChapter>,
        chapterCount: ChapterCount?,
        version: String,
    ): BibleChapterUIState? {
        val cleanVerses = newChapter.filter { verse ->
            val cleanText = verse.t?.trim().orEmpty()
            cleanText.isNotEmpty() && cleanText != "[]"
        }
        return cleanVerses.firstOrNull()?.b?.toIntOrNull()?.let { bookId ->
            BibleChapterUIState(
                id = cleanVerses.firstOrNull()?.id,
                bookId = bookId,
                chapterId = cleanVerses.firstOrNull()?.c?.toIntOrNull(),
                text = if (version.uppercase() == "SVD") {
                    cleanVerses.joinToString("\n") { "${it.v} ${it.t}" }
                } else {
                    cleanVerses.joinToString(" ") { "[${it.v}] ${it.t}" }
                },
                chapterList = chapterCount?.chapterCount?.let { count ->
                    (1..count).toList()
                },
                version = version,
                verses = cleanVerses,
            )
        }
        val activeChapter = bibleChapter
        if (activeChapter?.bookId != null &&
            activeChapter.chapterId != null &&
            !showHomePage &&
            !showSermonCompanion &&
            !showReadingPlans &&
            !showBiblicalShorts
        ) {
            val usfm = usfmForBookNumber(activeChapter.bookId) ?: selectedBook.bookId
            if (usfm.isNotBlank()) {
                val targetBook = resolveBookData(bookId = usfm, bookNumber = activeChapter.bookId)
                recordBrowsedSermonChapter(targetBook, activeChapter.chapterId)
            }
        }
    }

    fun getBookOrdinal(chapterNumber: String): Int {
        val name = chapterNumber.substringBefore(".")
        return bibleBooks.data
            ?.indexOfFirst { it.bookId.substringBefore(".") == name }
            ?.takeIf { it >= 0 }
            ?.plus(1)
            ?: bookNumberForUsfm(name)
            ?: 1
    }

    var readingHistory by mutableStateOf<List<ReadingHistoryUIState>?>(null)
        private set

    fun updateReadingHistory(newHistory: List<SelectReadingHistory>) {
        readingHistory = newHistory.map {
            if (it.b == null || it.c == null) return@map ReadingHistoryUIState()
            val ordinal = it.b.toIntOrNull()
            ReadingHistoryUIState(
                bookName = ordinal?.let { ord -> bibleBooks.data?.getOrNull(ord - 1)?.name },
                chapterId = it.c.toInt(),
                date = transformDate(it.DATE),
                bookOrdinal = ordinal,
            )
        }
    }

    private fun transformDate(dateString: String): String {
        val localDate = LocalDate.parse(dateString)
        return localDate.month.name.lowercase().replaceFirstChar { it.uppercase() } +
            " " + localDate.day + ", " + localDate.year
    }

    var returnToShortsOnBack by mutableStateOf(false)
    var returnToPlansOnBack by mutableStateOf(false)
    var returnToSermonsOnBack by mutableStateOf(false)
    var resumeShortIdOnReturn by mutableStateOf<String?>(null)

    fun resolveBookData(
        bookId: String,
        bookNumber: Int? = null,
        fallbackName: String? = null,
        minChapters: Int = 1,
    ): BookData {
        val cleanUsfm = bookId.trim().uppercase()
        val resolvedOrdinal = bookNumber ?: bookNumberForUsfm(cleanUsfm)
        val books = bibleBooks.data.orEmpty()
        return books.find { it.bookId.equals(cleanUsfm, ignoreCase = true) }
            ?: resolvedOrdinal?.let { ord -> books.getOrNull(ord - 1) }
            ?: BookData(
                id = cleanUsfm,
                name = fallbackName ?: resolvedOrdinal?.let { bibleBooksFull.getOrNull(it - 1) } ?: cleanUsfm,
                chapters = listOf(Chapter(bookId = "$cleanUsfm.intro")) +
                    (1..minChapters.coerceAtLeast(1)).map { ch ->
                        Chapter(
                            name = "$cleanUsfm.$ch",
                            bookId = cleanUsfm,
                            number = ch.toString(),
                            position = ch,
                        )
                    },
            )
    }

    fun openSpotlightSearch() {
        isSearchActive = false
        isInlineSearchFocused = true
        showReadingPlans = false
        AnalyticsTracker.track("spotlight_search_opened", "search")
    }

    fun closeSpotlightSearch() {
        isSearchActive = false
        isInlineSearchFocused = false
        inlineSearchQuery = ""
    }

    fun openReadingPlans() {
        isSearchActive = false
        isInlineSearchFocused = false
        inlineSearchQuery = ""
        showBiblicalShorts = false
        showSermonCompanion = false
        showReadingPlans = true
        DebugLog.d("Nav", "open_reading_plans")
        AnalyticsTracker.track("reading_plans_opened", "reading_plans")
    }

    fun openSermonCompanion(startRecorder: Boolean = false, sermonId: String? = null) {
        isSearchActive = false
        isInlineSearchFocused = false
        inlineSearchQuery = ""
        showBiblicalShorts = false
        showReadingPlans = false
        openSermonRecorderOnEntry = startRecorder
        selectedSermonIdOnEntry = sermonId
        showSermonCompanion = true
        DebugLog.d("Nav", "open_sermon_companion", "startRecorder" to startRecorder, "sermonId" to (sermonId ?: "none"))
        AnalyticsTracker.track(
            "sermon_companion_opened",
            "sermons",
            mapOf("startRecorder" to startRecorder.toString()),
        )
    }

    fun requestOpenSermonCompanion(startRecorder: Boolean = false, sermonId: String? = null) {
        if (SermonRecordingController.isRecording ||
            sermonId != null ||
            AuthRepository.isSignedIn ||
            AuthRepository.debugAuthBypassEnabled ||
            hasDismissedSermonSignInGate ||
            !CloudSessionManager.userAccountsEnabled
        ) {
            openSermonCompanion(startRecorder = startRecorder, sermonId = sermonId)
        } else {
            pendingSermonEntryStartRecorder = startRecorder
            openSignIn("Sign in for 3 AI Sermon recaps per week (1/day), or continue as Guest (1/week).")
        }
    }

    fun completePendingSermonEntry(asGuest: Boolean = false) {
        if (asGuest) {
            hasDismissedSermonSignInGate = true
        }
        val startRecorder = pendingSermonEntryStartRecorder ?: return
        pendingSermonEntryStartRecorder = null
        openSermonCompanion(startRecorder = startRecorder)
    }

    fun exitSermonCompanionToHome() {
        showSermonCompanion = false
        openSermonRecorderOnEntry = false
        selectedSermonIdOnEntry = null
        returnToSermonsOnBack = false
        showHomePage = true
        ReadingSession.goHome()
        DebugLog.d("Nav", "exit_sermon_to_home")
    }

    internal fun minimizeSermonRecorderToHome() {
        showSermonCompanion = false
        openSermonRecorderOnEntry = false
        selectedSermonIdOnEntry = null
        returnToSermonsOnBack = false
        showHomePage = true
        ReadingSession.goHome()
        DebugLog.d("Nav", "minimize_sermon_to_home")
        AnalyticsTracker.track("sermon_recorder_minimized_to_bible", "sermons")
    }

    fun openSignIn(reason: String? = null) {
        signInPromptReason = reason
        showSignInDialog = true
        DebugLog.d("Nav", "open_sign_in", "hasReason" to !reason.isNullOrBlank())
    }

    fun closeSignIn() {
        showSignInDialog = false
        signInPromptReason = null
        DebugLog.d("Nav", "close_sign_in")
    }

    fun handleSignedOut(toastMessage: String? = "Signed out.") {
        showAccountDialog = false
        hasDismissedSermonSignInGate = false
        pendingSermonEntryStartRecorder = null
        signedInCoinIntroCompleted = false
        if (showSermonCompanion) {
            exitSermonCompanionToHome()
        }
        DebugLog.d("Nav", "handle_signed_out", "toast" to !toastMessage.isNullOrBlank())
        if (!toastMessage.isNullOrBlank()) {
            showInfoToast(toastMessage)
        }
    }

    fun openSermonScripture(ts: SermonScriptureTimestampDto) {
        val targetBook = resolveBookData(
            bookId = ts.bookUsfm,
            minChapters = ts.chapter,
        )
        isSearchActive = false
        isInlineSearchFocused = false
        inlineSearchQuery = ""
        showReadingPlans = false
        showBiblicalShorts = false
        showSermonCompanion = false
        openSermonRecorderOnEntry = false
        returnToShortsOnBack = false
        returnToPlansOnBack = false
        returnToSermonsOnBack = true
        activePlanReading = null
        val safeChapter = ts.chapter.coerceAtLeast(1)
        restoreReadingLocation(targetBook, safeChapter)
        if (ts.verseStart >= 1) {
            focusScriptureVerse(
                bookId = targetBook.bookId,
                chapter = safeChapter,
                verseStart = ts.verseStart,
                verseEnd = ts.verseEnd.coerceAtLeast(ts.verseStart),
            )
        }
        AnalyticsTracker.trackBookSelected(targetBook.bookId, targetBook.name ?: targetBook.bookId, "sermon_timestamp")
    }

    fun exitReadingPlansToHome() {
        showReadingPlans = false
        returnToPlansOnBack = false
        activePlanReading = null
        activeReaderScrollProgress = 0f
        showHomePage = true
        ReadingSession.goHome()
    }

    fun openPlanReading(context: ActivePlanReadingContext) {
        val ref = context.reading
        val targetBook = resolveBookData(
            bookId = ref.bookId,
            bookNumber = ref.bookNumber,
            fallbackName = ref.bookName,
            minChapters = ref.chapter,
        )
        isSearchActive = false
        isInlineSearchFocused = false
        inlineSearchQuery = ""
        showReadingPlans = false
        showBiblicalShorts = false
        returnToShortsOnBack = false
        returnToPlansOnBack = true
        activePlanReading = context
        activeReaderScrollProgress = 0f
        restoreReadingLocation(targetBook, ref.chapter.coerceAtLeast(1))
        if (ref.verseStart != null && ref.verseStart >= 1) {
            focusScriptureVerse(
                bookId = targetBook.bookId,
                chapter = ref.chapter.coerceAtLeast(1),
                verseStart = ref.verseStart,
                verseEnd = (ref.verseEnd ?: ref.verseStart).coerceAtLeast(ref.verseStart),
            )
        } else {
            clearHighlightedVerse()
            clearPendingTargetVerse()
        }
        AnalyticsTracker.track(
            name = "reading_plan_passage_opened",
            category = "reading_plans",
            properties = mapOf(
                "planId" to context.planId,
                "day" to context.dayNumber.toString(),
                "readingId" to ref.id,
            ),
        )
    }

    val onHomeClick: () -> Unit = {
        dailyVerseSwipeOrigin = null
        GeminiModel.cancelPendingSummary()
        Napier.v("onHomeClick", tag = "BB2452")
        AnalyticsTracker.track("home_top_bar_click", "navigation")
        returnToShortsOnBack = false
        returnToPlansOnBack = false
        returnToSermonsOnBack = false
        resumeShortIdOnReturn = null
        activePlanReading = null
        activeReaderScrollProgress = 0f
        isSearchActive = false
        isInlineSearchFocused = false
        inlineSearchQuery = ""
        showReadingPlans = false
        showSermonCompanion = false
        openSermonRecorderOnEntry = false
        selectedSermonIdOnEntry = null
        closeQuickPeek()
        activeReaderCenteredVerse = null
        clearHighlightedVerse()
        clearPendingTargetVerse()
        showBiblicalShorts = false
        showHomePage = true
        ReadingSession.goHome()
        DebugLog.d("Nav", "home_click")
    }

    internal fun exitBiblicalShortsToHome() {
        closeBiblicalShorts()
        GeminiModel.cancelPendingSummary()
        returnToShortsOnBack = false
        returnToPlansOnBack = false
        returnToSermonsOnBack = false
        resumeShortIdOnReturn = null
        activePlanReading = null
        activeReaderScrollProgress = 0f
        isSearchActive = false
        isInlineSearchFocused = false
        inlineSearchQuery = ""
        showReadingPlans = false
        showSermonCompanion = false
        openSermonRecorderOnEntry = false
        selectedSermonIdOnEntry = null
        closeQuickPeek()
        activeReaderCenteredVerse = null
        clearHighlightedVerse()
        clearPendingTargetVerse()
        showBiblicalShorts = false
        showHomePage = true
        ReadingSession.goHome()
        DebugLog.d("Nav", "home_click")
    }

    internal fun navigateBackFromReader() {
        GeminiModel.cancelPendingSummary()
        closeQuickPeek()
        activeReaderCenteredVerse = null
        if (returnToShortsOnBack) {
            returnToShortsOnBack = false
            clearHighlightedVerse()
            clearPendingTargetVerse()
            showHomePage = true
            ReadingSession.goHome()
            AnalyticsTracker.track("reader_back_to_shorts", "navigation")
            openBiblicalShorts()
        } else if (returnToPlansOnBack) {
            returnToPlansOnBack = false
            activePlanReading = null
            activeReaderScrollProgress = 0f
            clearHighlightedVerse()
            clearPendingTargetVerse()
            showHomePage = true
            showReadingPlans = true
            ReadingSession.goHome()
            AnalyticsTracker.track("reader_back_to_plans", "reading_plans")
        } else if (returnToSermonsOnBack) {
            returnToSermonsOnBack = false
            clearHighlightedVerse()
            clearPendingTargetVerse()
            showHomePage = true
            openSermonRecorderOnEntry = false
            showSermonCompanion = true
            ReadingSession.goHome()
            AnalyticsTracker.track("reader_back_to_sermons", "sermons")
        } else {
            onHomeClick()
        }
    }

    internal fun updateErrorSnackBar(error: String) {
        Napier.v("snackBarChannel :: updateErrorSnackBar: $error", tag = "BB2452")
        AnalyticsTracker.track(
            "snackbar_error_shown",
            "error",
            mapOf("message" to error.take(160)),
        )
        snackBarChannel.trySend(error)
        showErrorToast(error)
    }
}
