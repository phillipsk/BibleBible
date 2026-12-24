# AGENTS.md: BibleBible AI Agent Instructions

Permanent coding rules, verification commands, and workflow conventions for contributors and coding agents working in this repository.

## 1. Persistent Context Workflow
Before starting development on any new task or conversation:
1. Review `AGENTS.md`, `README.md`, `docs/PROJECT_CONTEXT.md`, `docs/API_BIBLE_GUIDELINES.md`, `docs/COMPLIANCE_LEDGER.md`, `docs/HANDOFF.md`, `docs/mobile-test-release.md`, and (for store assets, icons, previews, or Release 4.0 branding) `docs/STORE_ASSET_RUBRIC_4_0.md`.
2. Verify that documented branch state, module boundaries, and file paths match the current codebase.
3. Read relevant records in `docs/adr/` before proposing architectural changes.

When completing a significant milestone or preparing to switch conversations:
1. Update `docs/HANDOFF.md` with completed work, outstanding issues, relevant files, verified test results, and next steps.
2. Update `docs/PROJECT_CONTEXT.md` when meaningful architectural or technical decisions change (or add a numbered ADR under `docs/adr/`).
3. Keep documentation concise and clearly separate verified command results from assumptions.
4. Never overwrite unrelated decisions or existing documentation.

## 2. Architecture & Coding Conventions
- **Stack**: Kotlin Multiplatform, Compose Multiplatform, Ktor, SQLDelight, Kotlinx Serialization, Napier logging (canonical versions pinned in `gradle/libs.versions.toml`).
- **Targets**: `androidMain`, `iosMain`, `desktopMain`, and native SwiftUI wrapper `/iosApp` (Debug builds use `email.kevinphillips.biblebible.debug` so they install side-by-side without overwriting Release installs).
- **State Management**: Shared `@ThreadLocal` state objects (`BibleState`, `GeminiModel`, `CloudSessionManager`, `AnalyticsTracker`) paired with repository helpers (`BibleRepository`, `DailyVerseRepository`, `BiblicalShortsRepository`, `SearchRepository`, `ReadingPlanRepository`, `AppPrefsRepository`).
- **Database Schema**: Whenever adding tables or columns in `BibleBibleDatabase.sq`, add a numbered SQLDelight migration `<n>.sqm` in `composeApp/src/commonMain/sqldelight/email/kevinphillips/biblebible/db/` and verify upgrades in `ReadingSessionDatabaseTest`.
- **Platform Hardware & Gesture Integration**:
  - Keep shared UI in `commonMain` and isolate platform hardware/SDK boundaries behind `expect`/`actual` declarations (`DriverFactory`, `SetSystemBarColor`, `ShortsVideoPlayer`).
  - On iOS `UIKitView` overlays (`ShortsVideoPlayer.ios.kt`), keep `UIKitInteropProperties(isInteractive = false, isNativeAccessibilityEnabled = false)` and `userInteractionEnabled = false` so Compose gestures handle taps/swipes, and configure `AVAudioSessionCategoryPlayback` so video audio plays cleanly on physical devices.
- **UI Animations & Testability**:
  - Do **not** use `rememberInfiniteTransition()` when continuous motion is needed on Android test devices or Compose UI tests: Android developer option `animator_duration_scale = 0` freezes infinite transitions, and `runComposeUiTest` waits on transition idleness. Use wall-clock-driven `Canvas` / coroutine loops (such as `GoldSpinningProgressIndicator` in `LoadingScreen.kt`) or deterministic test flags.
  - Keep AI summary formatting clean on both server and client: strip horizontal rule lines (`---`, `***`, `___`) and avoid em-dashes or double hyphens in user-facing copy.

## 3. Security & Repository Boundaries
- **Zero Client Secrets**: Never embed or commit API keys, tokens, keystores, or `local.properties` values into Git or client `BuildKonfig`. Run `python3 tools/verify_no_client_secrets.py` before pushing.
- **Backend Separation**: `backend/` is intentionally listed in `.gitignore` of this public mobile repository and maintained in a separate private backend repository. Do not remove `backend/` from `.gitignore` or commit cloud credentials here. When working on backend video generation or social publishing inside `backend/`, also follow `backend/AGENTS.md` and `backend/context/BIBLEBIBLE_VIDEO_AND_SOCIAL_PLAYBOOK.md` so finalized safe-zone, privacy, and zero-loop guardrails stay enforced.
- **Bible Content & Licensing**: The first-party Bible API and Biblical Shorts catalog use public-domain translations (`KJV`, `BSB`, `WEB`, `BBE`, `RV1909`, `SVD`) and original devotional summaries/lessons. Any licensed translations served via API.Bible must follow [docs/API_BIBLE_GUIDELINES.md](docs/API_BIBLE_GUIDELINES.md) and [docs/COMPLIANCE_LEDGER.md](docs/COMPLIANCE_LEDGER.md) (Zero-Secret BFF proxy, 30-day max cache refresh, no text modification, no TTS conversion or AI training on copyrighted text, paid non-training Gemini API tier for `NIV` AI study grounding strictly within Biblica Content License v2.0 and Publisher AI Policy with explicit AI disclosure, `NKJV`/`NLT` metadata-only for AI, mandatory copyright/citation links, and strictly non-commercial Starter posture).

## 4. Verification & Release Workflow
- **KMP Desktop & Android Host Unit Tests**:
  ```bash
  ./gradlew :composeApp:desktopTest :composeApp:testAndroidHostTest --console=plain --max-workers=2
  ```
- **iOS & Android Debug Compilation**:
  ```bash
  ./gradlew :composeApp:compileKotlinIosArm64 :androidApp:assembleDebug
  ```
- **Secret Leak Check**:
  ```bash
  python3 tools/verify_no_client_secrets.py
  ```
- **Store Asset & Icon Hard Fail Gates**:
  ```bash
  python3 tools/verify_store_assets.py
  ```
- **Unified Bounded Pre-PR Gate Runner** (secrets, store assets, backend tests, offline Gemini evals, contract fixture parity; add `--with-gradle` for KMP tests):
  ```bash
  python3 tools/bounded_gate_check.py
  ```
- **Cloud Backend Tests & Offline Eval** (run inside git-ignored `backend/`):
  ```bash
  cd backend && npm test && npm run eval:offline
  ```
- **Mobile Store Builds & Assets**: Follow [docs/mobile-test-release.md](docs/mobile-test-release.md) and `.github/workflows/mobile-test-release.yml` to publish Android (`internal` track) and iOS (`TestFlight`) test builds before Managed Publishing / Manual Release submission, and verify all icons, screenshots, trailers, and previews against [docs/STORE_ASSET_RUBRIC_4_0.md](docs/STORE_ASSET_RUBRIC_4_0.md).
- **Release Branch Hold Policy (`release/* -> main`)**: Merge `feature/<release>-*` PRs into their target `release/<x.y>` branch as work completes. Keep `release/<x.y> -> main` PRs **OPEN as Draft / HELD** until that release is approved and shipped to production stores (Google Play and App Store Connect); never merge `release/* -> main` during a general PR cleanup unless the release is explicitly confirmed live.
