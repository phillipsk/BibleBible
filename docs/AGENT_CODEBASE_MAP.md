# BibleBible Agent Codebase Map

Quick navigation index for coding agents and contributors working across `composeApp`, `iosApp`, and `tools`. Keep this file concise and update it whenever module boundaries or shared singletons change.

## 1. Fast File Index by Feature

| Feature Area | Primary Files (`composeApp/src/commonMain/kotlin/...`) |
| :--- | :--- |
| App Entry & Lifecycle | `App.kt`, `Common.kt`, `email/kevinphillips/biblebible/DebugBuildFlag.kt` |
| Home & Living Top Bar | `ui/BibleHomeScreen.kt`, `ui/configs/BibleBibleTopBar.kt`, `ui/configs/home/HomeTopBar.kt`, `ui/configs/home/HomeTitle.kt`, `ui/HomeNavigationGestures.kt`, `ui/HomePullRefresh.kt` |
| Scripture Reader & AI | `ui/BibleScripturesPager.kt`, `ui/BibleScriptures.kt`, `ui/ChapterEntryPreview.kt`, `ui/GeminiSummary.kt`, `data/GeminiModel.kt`, `data/gemini/GeminiRepository.kt` |
| Auth & Profile Drawer | `data/auth/AuthModels.kt`, `data/auth/AuthRepository.kt`, `data/auth/FirebaseAuthRestClient.kt`, `data/auth/PlatformOAuthProvider.kt`, `data/auth/SecureTokenStore.kt`, `ui/auth/SignInSheet.kt`, `ui/auth/ProfileDrawer.kt`, `ui/auth/AccountScreen.kt` |
| Sermon Companion | `data/sermon/SermonModels.kt`, `data/sermon/SermonRepository.kt`, `data/sermon/SermonRecordingController.kt`, `data/sermon/SermonAudioPlaybackController.kt`, `data/sermon/SermonDebugOptions.kt`, `ui/sermon/SermonCompanionScreen.kt`, `ui/sermon/SermonRecorderScreen.kt`, `ui/sermon/HomeBlendComponents.kt` |
| Reading Plans | `data/plans/ReadingPlanModels.kt`, `data/plans/ReadingPlanRepository.kt`, `data/plans/BundledReadingPlans.kt`, `ui/plans/ReadingPlansScreen.kt`, `ui/plans/ReadingPlanEntryCard.kt`, `ui/plans/PlanReaderBanner.kt` |
| Biblical Words / Shorts | `data/shorts/BiblicalShortsRepository.kt`, `data/shorts/ShortsPlaybackLogic.kt`, `data/shorts/ShortsPreferencesStore.kt`, `ui/shorts/BiblicalShortsScreen.kt`, `ui/shorts/ShortsVideoPlayer.kt` |
| Cloud Gateway & Security | `data/HttpClient.kt`, `data/config/CloudConfigRepository.kt`, `data/security/AppIntegrityProvider.kt`, `data/analytics/AnalyticsTracker.kt` |
| Reader Settings & History | `ui/configs/BottomSheetConfigView.kt`, `ui/configs/BibleMenu.kt`, `ui/configs/BookMenu.kt`, `ui/configs/FontMenu.kt`, `ui/configs/DailyReminderTimePicker.kt` |
| Toasts & Notifications | `data/bible/AppToast.kt`, `ui/CustomSnackbarHost.kt`, `data/notifications/VotdNotificationController.kt`, `data/notifications/ScriptureDeepLink.kt` |
| Debug Diagnostics | `data/diagnostics/DebugLog.kt` |
| iOS Native Bridges | `iosApp/iosApp/iOSApp.swift` (`AppleSignInBridge`, `GoogleSignInBridge`, `NotificationAppDelegate`, `FoundationModelsBridge`) |

## 2. State & Singleton Ownership

| Singleton | Responsibility |
| :--- | :--- |
| `data.bible.BibleState` | Navigation flags (`showHomePage`, `showBiblicalShorts`, `showReadingPlans`, `showSermonCompanion`, `showSignInDialog`, `showAccountDialog`), active toast state/channel, session coin animation flags, selected book/chapter/translation, Verse of the Day highlight. |
| `data.auth.AuthRepository` | Firebase ID token exchange (`exchangeAndApplySession`), refresh token storage (`SecureTokenStore`), email/Apple/Google sign-in, debug bypass state, sign-out and account deletion. |
| `data.config.CloudSessionManager` | Gateway URL validation, `/v1/config` runtime feature flags, anonymous and authenticated bearer tokens, `attestationRequired`, `userAccountsEnabled`, shimmer/layout config. |
| `data.sermon.SermonRepository` | SQLDelight + sidecar persistence for saved sermons, orphan `.m4a` recovery, quota status, `/v1/sermon/process` upload/retry, GCS debug backup. |
| `data.sermon.SermonRecordingController` | Active recording timer, bookmarks, and browsed scripture tracking while minimized. |
| `data.sermon.SermonAudioPlaybackController` | Cross-screen playback controller powering the floating bottom bar on Home and Reader. |
| `data.plans.ReadingPlanRepository` | Bundled + remote reading plan catalog and completed reading IDs in SQLDelight. |
| `data.notifications.VotdNotificationController` | Platform notification permission status, opt-in prompt visibility, daily reminder scheduling. |

## 3. Screen Routing & Overlay Z-Order (`BibleHomeScreen.kt`)

`BibleHomeScreen` renders inside `BottomSheetScaffold` (settings sheet holds `BibleMenu`, font slider, notifications, and reading history). Inside its root `Box`, layers render bottom to top:

1. Primary content stack: Home grid (`BibleHomeContent` + `FloatingHomeTopBar`) with horizontal/vertical transitions to Reader (`BibleScripturesPager`), `BiblicalShortsScreen`, `ReadingPlansScreen`, or `SermonCompanionScreen`.
2. Floating bottom status bar: `ActiveSermonRecordingBar` or `ActiveSermonPlaybackBar`.
3. `SignInDialog` modal when `BibleState.showSignInDialog` is true.
4. `ProfileDrawerOverlay` left drawer when `BibleState.showAccountDialog` is true.
5. `ChapterEntryPreview` swipe transition overlay.
6. `AppToastOverlay` pinned above bottom chrome (raises to `86.dp` when a bottom floating bar is visible).

Back handling flows through `PlatformBackHandler`, dismissing in priority order: `SignInDialog`, `ProfileDrawerOverlay`, expanded settings sheet, active inline search, Sermons, Reading Plans, Biblical Words, and Reader.

## 4. UI `testTag` Registry

| Tag | Location |
| :--- | :--- |
| `floating_home_top_bar` | `ui/configs/BibleBibleTopBar.kt` |
| `home_top_account_btn` | `ui/configs/home/HomeTitle.kt` (top-left brand coin) |
| `home_top_signed_in_dot` | `ui/configs/home/HomeTitle.kt` (emerald indicator when signed in) |
| `home_top_rec_btn` | `ui/configs/home/HomeTopBar.kt` |
| `home_top_sign_in_btn` | `ui/configs/home/HomeTopBar.kt` (visible when signed out at top of Home) |
| `home_top_docked_sort_slot` | `ui/configs/home/HomeTopBar.kt` (visible when scrolled past heading) |
| `study_heading_row` | `ui/BibleHomeScreen.kt` |
| `book_sort_segmented_toggle` | Active `SortBibleBooksToggle` (inline at top of Home, or docked in top bar on scroll) |
| `profile_drawer`, `profile_drawer_close_btn`, `profile_drawer_edge_divider`, `profile_drawer_sign_in_btn`, `profile_drawer_sermons_btn` | `ui/auth/ProfileDrawer.kt` |
| `account_sign_out_btn`, `account_delete_btn`, `account_sermon_debug_toggle` | `ui/auth/ProfileDrawer.kt` and `ui/auth/AccountScreen.kt` |
| `sign_in_dialog`, `sign_in_email_input`, `sign_in_password_input`, `sign_in_password_visibility_toggle`, `sign_in_submit_btn`, `sign_in_apple_btn`, `sign_in_google_btn`, `sign_in_debug_skip_btn` | `ui/auth/SignInSheet.kt` |
| `app_toast_banner` | `ui/CustomSnackbarHost.kt` |

## 5. Debug Logging Cheatsheet (`DebugLog`)

`DebugLog` (`data/diagnostics/DebugLog.kt`) initializes Napier `DebugAntilog` automatically whenever `DebugBuildFlag.isDebug` or `BuildKonfig.ENABLE_DIAGNOSTIC_LOGGING` is true, and never logs tokens, passwords, or raw email addresses (`redactUid`, `redactEmail`).

- `[BB][App]` (`BB.App`): `startup_begin`, `startup_complete`
- `[BB][Auth]` (`BB.Auth`): `restore_start`, `restore_ok`, `restore_failed`, `sign_up_start`, `sign_in_start`, `sign_in_ok`, `sign_in_error`, `sign_out`, `delete_account_ok`, `delete_account_error`
- `[BB][Gateway]` (`BB.Gateway`): `config_loaded`, `config_http_error`, `config_fallback`, `session_token_refreshed`
- `[BB][Nav]` (`BB.Nav`): `home_click`, `open_reader`, `open_biblical_shorts`, `open_reading_plans`, `open_sermon_companion`, `open_sign_in`, `handle_signed_out`
- `[BB][Sermon]` (`BB.Sermon`): `record_start`, `record_stop`, `process_start`, `process_ok`, `process_http_error`, `quota_loaded`, `delete_local`
- `[BB][Toast]` (`BB.Toast`): `show`

Filter on Android: `adb logcat | grep "\[BB\]"`
Filter on iOS console: `log stream` or Xcode/devicectl console filtered for `[BB][`

## 6. Fast Verification Commands

- Secret leak check: `python3 tools/verify_no_client_secrets.py`
- Desktop & Compose UI unit tests: `./gradlew :composeApp:desktopTest`
- Android host tests: `./gradlew :composeApp:testAndroidHostTest`
- iOS Kotlin compilation: `./gradlew :composeApp:compileKotlinIosArm64`
- Combined fast verification: `./gradlew :composeApp:desktopTest :composeApp:testAndroidHostTest :composeApp:compileKotlinIosArm64`
