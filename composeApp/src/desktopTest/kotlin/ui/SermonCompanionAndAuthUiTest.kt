package ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import data.auth.AuthRepository
import data.auth.AuthUser
import data.bible.BibleBooksResponse
import data.bible.BibleState
import data.bible.DailyVerse
import data.bible.DailyVerseData
import data.bible.DailyVerseRepository
import data.bible.json.BUNDLED_BIBLE_BOOKS_JSON
import data.config.CloudFeatureFlagsDto
import data.config.CloudRuntimeConfigDto
import data.config.CloudSessionManager
import data.sermon.InMemorySermonStore
import data.sermon.PlatformSermonRecorder
import data.sermon.SavedSermonRecord
import data.sermon.SermonAudioPlaybackController
import data.sermon.SermonDebugOptions
import data.sermon.SermonOutputMode
import data.sermon.SermonRecordingController
import data.sermon.SermonRepository
import email.kevinphillips.biblebible.DebugBuildFlag
import kotlinx.serialization.json.Json
import ui.audio.ChapterAudioStatus
import ui.audio.PlatformChapterAudioPlayer
import ui.auth.AccountDialog
import ui.auth.ProfileDrawerOverlay
import ui.auth.SignInDialog
import ui.sermon.ActiveSermonPlaybackBar
import ui.sermon.ActiveSermonRecordingBar
import ui.sermon.SermonCompanionScreen
import ui.sermon.SermonRecorderView
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class SermonCompanionAndAuthUiTest {

    @BeforeTest
    @AfterTest
    fun resetState() {
        DebugBuildFlag.overrideForTesting = null
        SermonDebugOptions.resetForTesting()
        SermonAudioPlaybackController.resetForTesting()
        AuthRepository.resetForTesting()
        CloudSessionManager.resetForTesting()
        SermonRecordingController.resetForTesting()
        SermonRepository.configureForTesting(store = InMemorySermonStore(), httpClient = null, recorder = null)
        BibleState.showSermonCompanion = false
        BibleState.openSermonRecorderOnEntry = false
        BibleState.selectedSermonIdOnEntry = null
        BibleState.pendingSermonEntryStartRecorder = null
        BibleState.hasDismissedSermonSignInGate = false
        BibleState.showSignInDialog = false
        BibleState.signInPromptReason = null
        BibleState.showAccountDialog = false
        BibleState.signedInCoinIntroCompleted = false
        BibleState.guestCoinShimmerCompleted = false
        BibleState.sortAZ = false
        BibleState.dismissToast()
        while (BibleState.toastChannel.tryReceive().isSuccess) { }
    }

    private fun testVerseRepo(): DailyVerseRepository {
        val day = "2026-12-06"
        return DailyVerseRepository(
            fetch = { DailyVerse(it, day, DailyVerseData(19, 23, 1, "The Lord is my shepherd", "PSA")) },
            today = { day },
        )
    }

    @Test
    fun blend1HomeShowsSundayBannerOnlyOnSundayAndRendersCompactPillsAboveStudyTheWord() = runComposeUiTest {
        CloudSessionManager.applyRuntimeConfig(
            CloudRuntimeConfigDto(
                features = CloudFeatureFlagsDto(
                    homeBlendLayout = "blend_1",
                    homeSundayBannerEnabled = true,
                    sermonCompanionEnabled = true,
                    biblicalShortsEnabled = true,
                    readingPlansEnabled = true,
                    bookShimmerStyle = "none",
                ),
            )
        )
        BibleState.updateBooks(Json.decodeFromString<BibleBooksResponse>(BUNDLED_BIBLE_BOOKS_JSON))

        setContent {
            BibleBibleTheme {
                Box(Modifier.size(412.dp, 860.dp).testTag("home_blend_test_root")) {
                    BibleHomeContent(
                        gridState = rememberLazyGridState(),
                        verseRepository = testVerseRepo(),
                        isSundayOverride = true,
                    )
                }
            }
        }

        onNodeWithTag("sunday_service_companion_banner").assertIsDisplayed()
        onNodeWithText("Sunday Service Companion").assertIsDisplayed()
        onNodeWithTag("home_blend_action_strip").assertIsDisplayed()
        onNodeWithTag("home_blend_plans_pill").assertIsDisplayed()
        onNodeWithTag("home_blend_words_pill").assertIsDisplayed()
        onNodeWithTag("home_blend_sermons_pill").assertIsDisplayed()
        onNodeWithText("Read").assertDoesNotExist()
        onNodeWithText("Study the Word").assertIsDisplayed()
    }

    @Test
    fun blend1HomeHidesSundayBannerOnWeekdaysWhileKeepingTopBarRecSevenDays() = runComposeUiTest {
        CloudSessionManager.applyRuntimeConfig(
            CloudRuntimeConfigDto(
                features = CloudFeatureFlagsDto(
                    homeBlendLayout = "blend_1",
                    homeSundayBannerEnabled = true,
                    sermonCompanionEnabled = true,
                    userAccountsEnabled = true,
                    biblicalShortsEnabled = true,
                    readingPlansEnabled = true,
                    bookShimmerStyle = "none",
                ),
            )
        )
        BibleState.updateBooks(Json.decodeFromString<BibleBooksResponse>(BUNDLED_BIBLE_BOOKS_JSON))

        setContent {
            BibleBibleTheme {
                Box(Modifier.size(412.dp, 860.dp)) {
                    BibleHomeContent(
                        gridState = rememberLazyGridState(),
                        verseRepository = testVerseRepo(),
                        isSundayOverride = false,
                    )
                }
            }
        }

        onNodeWithTag("sunday_service_companion_banner").assertDoesNotExist()
        onNodeWithTag("home_blend_action_strip").assertIsDisplayed()
        onNodeWithTag("home_top_rec_btn").assertIsDisplayed()
        onNodeWithTag("home_top_account_btn").assertIsDisplayed()
        onNodeWithTag("book_sort_segmented_toggle").assertIsDisplayed()
        onNodeWithText("BibleBible").assertIsDisplayed()

        onNodeWithTag("home_top_rec_btn").performClick()
        runOnIdle {
            assertEquals(true, BibleState.showSignInDialog)
            assertEquals(true, BibleState.pendingSermonEntryStartRecorder)
            assertEquals(false, BibleState.showSermonCompanion)
        }
    }

    @Test
    fun compactPhone360dpKeepsTopBarControlsVisibleWithoutClipping() = runComposeUiTest {
        CloudSessionManager.applyRuntimeConfig(
            CloudRuntimeConfigDto(
                features = CloudFeatureFlagsDto(
                    homeBlendLayout = "blend_1",
                    homeSundayBannerEnabled = true,
                    sermonCompanionEnabled = true,
                    userAccountsEnabled = true,
                    biblicalShortsEnabled = true,
                    readingPlansEnabled = true,
                    bookShimmerStyle = "none",
                ),
            )
        )
        BibleState.updateBooks(Json.decodeFromString<BibleBooksResponse>(BUNDLED_BIBLE_BOOKS_JSON))

        setContent {
            BibleBibleTheme {
                Box(Modifier.size(360.dp, 740.dp)) {
                    BibleHomeContent(
                        gridState = rememberLazyGridState(),
                        verseRepository = testVerseRepo(),
                        isSundayOverride = false,
                    )
                }
            }
        }

        listOf(
            "home_top_account_btn",
            "home_top_rec_btn",
            "home_top_sign_in_btn",
            "book_sort_segmented_toggle",
        ).forEach { tag ->
            val node = onNodeWithTag(tag)
            node.assertIsDisplayed()
            val bounds = node.getUnclippedBoundsInRoot()
            assertTrue(bounds.left >= 0.dp, "$tag clipped past left edge: $bounds")
            assertTrue(bounds.right > bounds.left, "$tag had zero width: $bounds")
            assertTrue(bounds.right <= 360.dp, "$tag clipped past 360dp: $bounds")
        }
    }

    @Test
    fun scrollingPastStudyHeadingDocksSortToggleIntoTopBar() = runComposeUiTest {
        CloudSessionManager.applyRuntimeConfig(
            CloudRuntimeConfigDto(
                features = CloudFeatureFlagsDto(
                    homeBlendLayout = "blend_1",
                    homeSundayBannerEnabled = false,
                    sermonCompanionEnabled = true,
                    userAccountsEnabled = true,
                    biblicalShortsEnabled = true,
                    readingPlansEnabled = true,
                    bookShimmerStyle = "none",
                ),
            )
        )
        BibleState.updateBooks(Json.decodeFromString<BibleBooksResponse>(BUNDLED_BIBLE_BOOKS_JSON))

        var gridStateRef: androidx.compose.foundation.lazy.grid.LazyGridState? = null
        setContent {
            BibleBibleTheme {
                val state = rememberLazyGridState()
                gridStateRef = state
                Box(Modifier.size(360.dp, 740.dp)) {
                    BibleHomeContent(
                        gridState = state,
                        verseRepository = testVerseRepo(),
                        isSundayOverride = false,
                    )
                }
            }
        }

        onNodeWithTag("home_top_rec_btn").assertIsDisplayed()
        onNodeWithTag("home_top_sign_in_btn").assertIsDisplayed()
        onNodeWithTag("study_heading_row").assertIsDisplayed()
        onNodeWithTag("book_sort_segmented_toggle").assertIsDisplayed()
        onNodeWithTag("home_top_docked_sort_slot").assertDoesNotExist()

        runOnIdle {
            kotlinx.coroutines.runBlocking {
                gridStateRef!!.scrollToItem(4)
            }
        }
        waitForIdle()

        onNodeWithTag("home_top_docked_sort_slot").assertIsDisplayed()
        val dockedBounds = onNodeWithTag("book_sort_segmented_toggle").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(dockedBounds.right <= 360.dp, "Docked sort toggle clipped past 360dp: $dockedBounds")
        onNodeWithTag("home_top_sign_in_btn").assertDoesNotExist()
    }

    @Test
    fun signInDialogSupportsModeToggleAndEmailValidation() = runComposeUiTest {
        setContent {
            BibleBibleTheme {
                SignInDialog(
                    reasonMessage = "Sign in to unlock 3 AI Sermon recaps per week.",
                    onDismissRequest = {},
                )
            }
        }

        onNodeWithTag("sign_in_dialog").assertIsDisplayed()
        onNodeWithText("Sign in to unlock 3 AI Sermon recaps per week.").assertIsDisplayed()
        onNodeWithTag("sign_in_email_input").assertIsDisplayed()
        onNodeWithTag("sign_in_password_input").assertIsDisplayed()
        onNodeWithText("Sign In with Email").assertIsDisplayed()

        onNodeWithTag("sign_in_submit_btn").performClick()
        onNodeWithText("Please enter a valid email address.").assertIsDisplayed()

        onNodeWithTag("sign_in_mode_toggle").performClick()
        onAllNodesWithText("Create Account").onFirst().assertIsDisplayed()
        onNodeWithText("Name (optional)").assertIsDisplayed()
    }

    @Test
    fun signInDialogShowsDebugSkipButtonOnlyWhenDebugBuild() = runComposeUiTest {
        DebugBuildFlag.overrideForTesting = false
        setContent {
            BibleBibleTheme {
                SignInDialog(onDismissRequest = {})
            }
        }
        onNodeWithTag("sign_in_debug_skip_btn").assertDoesNotExist()
    }

    @Test
    fun signInDialogDebugSkipButtonEnablesBypassAndDismisses() = runComposeUiTest {
        DebugBuildFlag.overrideForTesting = true
        var dismissed = false
        setContent {
            BibleBibleTheme {
                SignInDialog(onDismissRequest = { dismissed = true })
            }
        }
        onNodeWithTag("sign_in_debug_skip_btn").assertIsDisplayed()
        onNodeWithText("Skip Sign-In (V3 Debug Test)").assertIsDisplayed()
        onNodeWithTag("sign_in_debug_skip_btn").performClick()
        runOnIdle {
            assertTrue(AuthRepository.debugAuthBypassEnabled)
            assertTrue(dismissed)
        }
        assertFalse(AuthRepository.isSignedIn)
    }

    @Test
    fun sermonRecorderShowsDebugGateMonitorOnlyInDebugWithDiagnosticsEnabled() = runComposeUiTest {
        mainClock.autoAdvance = false
        CloudSessionManager.applyRuntimeConfig(
            CloudRuntimeConfigDto(
                features = CloudFeatureFlagsDto(
                    sermonCompanionEnabled = true,
                    sermonDebugRelaxGatesEnabled = true,
                    sermonDebugCloudBackupEnabled = true,
                    sermonDebugDiagnosticsEnabled = true,
                ),
            )
        )
        DebugBuildFlag.overrideForTesting = true
        SermonDebugOptions.setEnabled(false)
        setContent {
            BibleBibleTheme {
                SermonRecorderView(
                    isProcessing = false,
                    errorMessage = null,
                    onCancel = {},
                    onStopAndProcess = { _, _, _ -> },
                )
            }
        }
        mainClock.advanceTimeBy(100L)
        onNodeWithTag("sermon_debug_gate_monitor").assertDoesNotExist()

        runOnIdle { SermonDebugOptions.setEnabled(true) }
        mainClock.advanceTimeBy(100L)
        onNodeWithTag("sermon_debug_gate_monitor").assertIsDisplayed()
        onNodeWithText("V3 DEBUG GATE MONITOR").assertIsDisplayed()
        onNodeWithText("Relaxed (Logs Gemini Verdict)").assertIsDisplayed()
        onNodeWithText("GCS Archive ON").assertIsDisplayed()
    }

    @Test
    fun sermonRecorderHidesDebugGateMonitorInReleaseBuild() = runComposeUiTest {
        mainClock.autoAdvance = false
        CloudSessionManager.applyRuntimeConfig(
            CloudRuntimeConfigDto(
                features = CloudFeatureFlagsDto(
                    sermonCompanionEnabled = true,
                    sermonDebugRelaxGatesEnabled = true,
                    sermonDebugCloudBackupEnabled = true,
                    sermonDebugDiagnosticsEnabled = true,
                ),
            )
        )
        DebugBuildFlag.overrideForTesting = false
        setContent {
            BibleBibleTheme {
                SermonRecorderView(
                    isProcessing = false,
                    errorMessage = null,
                    onCancel = {},
                    onStopAndProcess = { _, _, _ -> },
                )
            }
        }
        mainClock.advanceTimeBy(100L)
        onNodeWithTag("sermon_debug_gate_monitor").assertDoesNotExist()
    }

    @Test
    fun minimizingRecorderToBrowseBibleKeepsRecordingActiveAndShowsFloatingBar() = runComposeUiTest {
        mainClock.autoAdvance = false
        var minimized by mutableStateOf(false)
        setContent {
            BibleBibleTheme {
                Box(Modifier.size(412.dp, 860.dp)) {
                    if (!minimized) {
                        SermonRecorderView(
                            recorder = PlatformSermonRecorder(),
                            isProcessing = false,
                            errorMessage = null,
                            onCancel = {},
                            onMinimizeToBible = { minimized = true },
                        )
                    } else {
                        ActiveSermonRecordingBar(
                            onOpenRecorder = { minimized = false },
                            onStopNow = {},
                        )
                    }
                }
            }
        }
        mainClock.advanceTimeBy(100L)
        assertTrue(SermonRecordingController.isRecording)

        onNodeWithTag("sermon_browse_bible_btn").performClick()
        mainClock.advanceTimeBy(100L)

        runOnIdle {
            assertTrue(minimized)
            assertTrue(SermonRecordingController.isRecording)
            SermonRecordingController.recordBrowsedScripture("ROM", "Romans", 8)
        }
        mainClock.advanceTimeBy(100L)
        onNodeWithTag("active_sermon_recording_bar").assertIsDisplayed()
        onNodeWithText("Tap to return to Sanctuary Recorder").assertIsDisplayed()

        SermonRecordingController.discardRecording(PlatformSermonRecorder())
    }

    @Test
    fun savedSermonsLibraryListsAllRecordingsAndOpensDetail() = runComposeUiTest {
        val records = (1..6).map { idx ->
            SavedSermonRecord(
                id = "sermon-lib-$idx",
                title = "Sunday Message Part $idx",
                createdAt = 1_700_000_000_000L + idx * 1000L,
                localOriginalPath = "",
                localRecapPath = null,
                localVoiceFocusPath = null,
                outputMode = SermonOutputMode.BOTH,
                originalDurationSec = 600 + idx * 60,
                spokenDurationSec = 500 + idx * 60,
                musicSkippedSec = 100,
                summary = "Teaching summary number $idx.",
                keyTakeaway = "Practice point $idx.",
                recapScript = "",
                pendingCloudSync = false,
            )
        }
        SermonRepository.configureForTesting(
            store = InMemorySermonStore(records),
            httpClient = null,
            recorder = PlatformSermonRecorder(),
        )

        setContent {
            BibleBibleTheme {
                Box(Modifier.size(412.dp, 860.dp)) {
                    SermonCompanionScreen(
                        startRecorderImmediately = false,
                        onBack = {},
                        onOpenScripture = {},
                        onRequestSignIn = {},
                    )
                }
            }
        }

        onNodeWithTag("saved_sermons_library_list").assertIsDisplayed()
        onNodeWithTag("saved_sermon_card_sermon-lib-6").assertIsDisplayed()
        onNodeWithTag("saved_sermons_library_list").performScrollToIndex(6)
        onNodeWithTag("saved_sermon_card_sermon-lib-1").performClick()
        onNodeWithTag("sermon_detail_view").assertIsDisplayed()
        onNodeWithText("Sunday Message Part 1").assertIsDisplayed()
    }

    @Test
    fun signInDialogSupportsSermonDebugToggleInDebugOnlyAndGuestContinuation() = runComposeUiTest {
        DebugBuildFlag.overrideForTesting = true
        var continuedAsGuest = false
        setContent {
            BibleBibleTheme {
                SignInDialog(
                    reasonMessage = "Sign in or continue as Guest.",
                    onContinueAsGuest = { continuedAsGuest = true },
                    onDismissRequest = {},
                )
            }
        }

        assertFalse(SermonDebugOptions.enabled)
        onNodeWithTag("sign_in_sermon_debug_toggle").assertIsDisplayed()
        onNodeWithTag("sign_in_sermon_debug_toggle").performClick()
        runOnIdle { assertTrue(SermonDebugOptions.enabled) }

        onNodeWithTag("sign_in_continue_guest_btn").assertIsDisplayed()
        onNodeWithTag("sign_in_continue_guest_btn").performClick()
        runOnIdle { assertTrue(continuedAsGuest) }
    }

    @Test
    fun signInDialogHidesSermonDebugToggleInReleaseBuild() = runComposeUiTest {
        DebugBuildFlag.overrideForTesting = false
        setContent {
            BibleBibleTheme {
                SignInDialog(onDismissRequest = {})
            }
        }
        onNodeWithTag("sign_in_sermon_debug_toggle").assertDoesNotExist()
    }

    @Test
    fun activeSermonPlaybackBarControlsGlobalPlaybackNavigationAndStop() = runComposeUiTest {
        val desktopPlayer = PlatformChapterAudioPlayer()
        SermonAudioPlaybackController.configureForTesting(desktopPlayer)
        val sermon = SavedSermonRecord(
            id = "sermon-bar-1",
            title = "Hope Anchored in Christ",
            createdAt = 1_700_000_000_000L,
            localOriginalPath = "/tmp/orig.m4a",
            localRecapPath = "/tmp/recap.mp3",
            localVoiceFocusPath = null,
            outputMode = SermonOutputMode.BOTH,
            originalDurationSec = 1800,
            spokenDurationSec = 1500,
            musicSkippedSec = 300,
            summary = "Summary.",
            keyTakeaway = "Takeaway.",
            recapScript = "Script.",
            pendingCloudSync = false,
        )
        SermonAudioPlaybackController.playTrack(sermon)

        var openedId: String? = null
        setContent {
            BibleBibleTheme {
                Box(Modifier.size(412.dp, 180.dp)) {
                    ActiveSermonPlaybackBar(
                        onOpenSermon = { openedId = it },
                    )
                }
            }
        }

        onNodeWithTag("active_sermon_playback_bar").assertIsDisplayed()
        onNodeWithText("Hope Anchored in Christ").assertIsDisplayed()
        onNodeWithTag("active_sermon_playback_toggle_btn").assertIsDisplayed()
        onNodeWithText("Pause").assertIsDisplayed()

        onNodeWithTag("active_sermon_playback_toggle_btn").performClick()
        runOnIdle { assertEquals(ChapterAudioStatus.PAUSED, SermonAudioPlaybackController.playbackState.value.status) }
        onNodeWithText("Play").assertIsDisplayed()

        onNodeWithTag("active_sermon_playback_bar").performClick()
        runOnIdle { assertEquals("sermon-bar-1", openedId) }

        onNodeWithTag("active_sermon_playback_close_btn").performClick()
        runOnIdle { assertFalse(SermonAudioPlaybackController.hasActiveSession) }
        onNodeWithTag("active_sermon_playback_bar").assertDoesNotExist()
    }

    @Test
    fun signInDialogTogglesPasswordVisibilityInSignInAndCreateAccountModes() = runComposeUiTest {
        setContent {
            BibleBibleTheme {
                SignInDialog(onDismissRequest = {})
            }
        }

        onNodeWithTag("sign_in_password_visibility_toggle").assertIsDisplayed()
        onNodeWithText("Show").assertIsDisplayed()
        onNodeWithTag("sign_in_password_visibility_toggle").performClick()
        onNodeWithText("Hide").assertIsDisplayed()

        onNodeWithTag("sign_in_mode_toggle").performClick()
        onNodeWithText("Hide").assertIsDisplayed()
        onNodeWithTag("sign_in_password_visibility_toggle").performClick()
        onNodeWithText("Show").assertIsDisplayed()
    }

    @Test
    fun accountDialogSignOutInvokesOnSignedOutAndDismiss() = runComposeUiTest {
        CloudSessionManager.overrideGatewayUrlForTesting("")
        var signedOutCalled = false
        var dismissed = false
        setContent {
            BibleBibleTheme {
                AccountDialog(
                    user = AuthUser(uid = "uid-1", email = "kp12@aol.com"),
                    onSignedOut = { signedOutCalled = true },
                    onDismissRequest = { dismissed = true },
                )
            }
        }

        onNodeWithTag("account_dialog").assertIsDisplayed()
        onNodeWithTag("account_sign_out_btn").assertIsDisplayed()
        onNodeWithTag("account_sign_out_btn").performClick()

        waitUntil(timeoutMillis = 3000) { signedOutCalled && dismissed }
        assertTrue(signedOutCalled)
        assertTrue(dismissed)
    }

    @Test
    fun profileDrawerShowsSignedInStateQuotaAndSignsOutWithToast() = runComposeUiTest {
        CloudSessionManager.overrideGatewayUrlForTesting("")
        CloudSessionManager.applyRuntimeConfig(
            CloudRuntimeConfigDto(
                features = CloudFeatureFlagsDto(
                    sermonCompanionEnabled = true,
                    userAccountsEnabled = true,
                    bookShimmerStyle = "none",
                ),
            )
        )
        var drawerVisible by mutableStateOf(true)
        var signedOutCalled = false
        setContent {
            BibleBibleTheme {
                Box(Modifier.size(412.dp, 860.dp)) {
                    ProfileDrawerOverlay(
                        visible = drawerVisible,
                        user = AuthUser(
                            uid = "uid-kp-1",
                            email = "phillipskevin386@gmail.com",
                            displayName = "Kevin Phillips",
                            providers = listOf("apple.com"),
                        ),
                        onOpenSignIn = {},
                        onOpenSermons = {},
                        onSignedOut = {
                            signedOutCalled = true
                            BibleState.handleSignedOut("Signed out.")
                        },
                        onAccountDeleted = {},
                        onDismissRequest = { drawerVisible = false },
                    )
                    AppToastOverlay(
                        toast = BibleState.activeToast,
                        onDismiss = { BibleState.dismissToast() },
                    )
                }
            }
        }

        onNodeWithTag("profile_drawer").assertIsDisplayed()
        onNodeWithText("Kevin Phillips").assertIsDisplayed()
        onNodeWithText("KP").assertIsDisplayed()
        onNodeWithText("Signed In").assertIsDisplayed()
        onNodeWithText("Apple").assertIsDisplayed()
        onNodeWithTag("profile_drawer_sermons_btn").assertIsDisplayed()
        onNodeWithTag("account_sign_out_btn").performClick()

        waitUntil(timeoutMillis = 3000) { signedOutCalled && !drawerVisible }
        assertEquals("Signed out.", BibleState.activeToast?.message)
        onNodeWithTag("app_toast_banner").assertIsDisplayed()
        onNodeWithText("Signed out.").assertIsDisplayed()
    }

    @Test
    fun profileDrawerGuestModeOpensSignIn() = runComposeUiTest {
        var drawerVisible by mutableStateOf(true)
        var openSignInCalled = false
        setContent {
            BibleBibleTheme {
                Box(Modifier.size(412.dp, 860.dp)) {
                    ProfileDrawerOverlay(
                        visible = drawerVisible,
                        user = null,
                        onOpenSignIn = { openSignInCalled = true },
                        onOpenSermons = {},
                        onSignedOut = {},
                        onAccountDeleted = {},
                        onDismissRequest = { drawerVisible = false },
                    )
                }
            }
        }

        onNodeWithTag("profile_drawer").assertIsDisplayed()
        onNodeWithText("Guest Mode").assertIsDisplayed()
        onNodeWithTag("profile_drawer_sign_in_btn").performClick()

        runOnIdle {
            assertTrue(openSignInCalled)
            assertFalse(drawerVisible)
        }
    }

    @Test
    fun profileDrawerStaysFlushWithEdgesAndDismissesOnScrimTap() = runComposeUiTest {
        var drawerVisible by mutableStateOf(true)
        setContent {
            BibleBibleTheme {
                Box(Modifier.size(412.dp, 720.dp)) {
                    ProfileDrawerOverlay(
                        visible = drawerVisible,
                        user = AuthUser(
                            uid = "uid-kp-2",
                            email = "phillipskevin386@gmail.com",
                            displayName = "Kevin Phillips",
                            providers = listOf("apple.com"),
                        ),
                        onOpenSignIn = {},
                        onOpenSermons = {},
                        onSignedOut = {},
                        onAccountDeleted = {},
                        onDismissRequest = { drawerVisible = false },
                    )
                }
            }
        }

        onNodeWithTag("profile_drawer").assertIsDisplayed()
        val scrimBounds = onNodeWithTag("profile_drawer_scrim").getUnclippedBoundsInRoot()
        val bounds = onNodeWithTag("profile_drawer").getUnclippedBoundsInRoot()
        assertEquals(0.dp, bounds.left)
        assertEquals(0.dp, bounds.top)
        assertEquals(720.dp, bounds.bottom)
        assertEquals(scrimBounds.bottom, bounds.bottom)
        assertTrue(bounds.right in 309.5.dp..310.5.dp, "Expected right edge near 310.dp, got ${bounds.right}")

        onNodeWithTag("profile_drawer_edge_divider", useUnmergedTree = true).assertIsDisplayed()
        val dividerBounds = onNodeWithTag("profile_drawer_edge_divider", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        assertTrue(
            dividerBounds.right in (bounds.right - 2.dp)..(bounds.right + 1.dp),
            "Expected divider at right edge ${bounds.right}, got ${dividerBounds.right}",
        )
        assertTrue(
            (dividerBounds.right - dividerBounds.left) <= 2.dp,
            "Expected hairline divider width <= 2.dp, got ${dividerBounds.right - dividerBounds.left}",
        )

        onNodeWithTag("profile_drawer_scrim").performTouchInput {
            click(Offset(width * 0.92f, height * 0.5f))
        }
        waitUntil(timeoutMillis = 3000) { !drawerVisible }
        onNodeWithTag("profile_drawer").assertDoesNotExist()
    }

    @Test
    fun appToastOverlayDisplaysSuccessAndErrorToasts() = runComposeUiTest {
        setContent {
            BibleBibleTheme {
                Box(Modifier.size(412.dp, 200.dp)) {
                    AppToastOverlay(
                        toast = BibleState.activeToast,
                        onDismiss = { BibleState.dismissToast() },
                    )
                }
            }
        }

        onNodeWithTag("app_toast_banner").assertDoesNotExist()
        runOnIdle { BibleState.showSuccessToast("Daily reminder enabled for 6:00 AM.") }
        onNodeWithTag("app_toast_banner").assertIsDisplayed()
        onNodeWithText("Daily reminder enabled for 6:00 AM.").assertIsDisplayed()

        runOnIdle { BibleState.showErrorToast("Network unavailable.") }
        onNodeWithText("Network unavailable.").assertIsDisplayed()
    }
}
