package ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import data.auth.AuthRepository
import data.bible.BibleBooksResponse
import data.bible.BibleState
import data.bible.DailyVerse
import data.bible.DailyVerseData
import data.bible.DailyVerseRepository
import data.bible.json.BUNDLED_BIBLE_BOOKS_JSON
import data.config.CloudFeatureFlagsDto
import data.config.CloudRuntimeConfigDto
import data.config.CloudSessionManager
import email.kevinphillips.biblebible.DebugBuildFlag
import kotlinx.serialization.json.Json
import ui.auth.SignInDialog
import ui.sermon.SermonRecorderView
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class SermonCompanionAndAuthUiTest {

    @AfterTest
    fun resetState() {
        DebugBuildFlag.overrideForTesting = null
        AuthRepository.resetForTesting()
        CloudSessionManager.resetForTesting()
        BibleState.showSermonCompanion = false
        BibleState.openSermonRecorderOnEntry = false
        BibleState.showSignInDialog = false
        BibleState.signInPromptReason = null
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
            assertEquals(true, BibleState.showSermonCompanion)
            assertEquals(true, BibleState.openSermonRecorderOnEntry)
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

        listOf("home_top_rec_btn", "home_top_account_btn", "book_sort_segmented_toggle").forEach { tag ->
            val node = onNodeWithTag(tag)
            node.assertIsDisplayed()
            val bounds = node.getUnclippedBoundsInRoot()
            assertTrue(bounds.right > bounds.left, "$tag had zero width: $bounds")
            assertTrue(bounds.right <= 360.dp, "$tag clipped past 360dp: $bounds")
        }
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
}
