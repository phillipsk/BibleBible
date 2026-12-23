# PROJECT_CONTEXT.md: BibleBible Technical Context

Long-term architectural context, module responsibilities, constraints, and technical tradeoffs for BibleBible.

## 1. Platform & Toolchain Baseline
- **Kotlin Multiplatform**: `2.1.21`
- **Compose Multiplatform**: `1.7.3` (Compose Material + Material3 dependencies)
- **Android SDK**: `minSdk = 24`, `compileSdk = 37`, `targetSdk = 37` (`versionCode = 24`, `versionName = "3.1"`)
- **iOS Target**: `MARKETING_VERSION = 5.8`, `CURRENT_PROJECT_VERSION = 20`
- **Networking**: Ktor `2.3.12` (`okhttp` on Android, `darwin` on iOS, `cio` on Desktop) with `Resources`, `ContentNegotiation` (`kotlinx-serialization-json` `1.11.0`), and `X-Client-Device-Id` / HMAC `Authorization` headers
- **Persistence**: SQLDelight `2.3.2` (`BibleBibleDatabase`, schema version `8`) storing cached chapters, chapter counts, reading history, user preferences, and `ChapterFormatMeta` (literary paragraph breaks & red-letter `wordsOfJesus` ranges)
- **Build Configuration**: `BuildKonfig` `0.15.1` injects `CLOUD_GATEWAY_URL`, `AI_SUMMARIES_ENABLED`, and `ENABLE_DIAGNOSTIC_LOGGING` (no secrets); Debug builds use `.debug` applicationId suffix for side-by-side installation

## 2. Module Responsibilities
| Path | Responsibility |
| :--- | :--- |
| `composeApp/src/commonMain` | Shared UI screens, literary Newsreader reader (`BibleScriptures`, `BibleScripturesPager`, `GeminiSummary`, `LoadingScreen`), navigation state (`BibleState`, `GeminiModel`), Cloud runtime config & session management (`CloudSessionManager`), Ktor repositories, analytics (`AnalyticsTracker`), and SQLDelight queries. |
| `composeApp/src/androidMain` | `MainActivity`, Android SQLDelight `DriverFactory`, `SetSystemBarColor`, and `ShortsVideoPlayer` using `AndroidView` + `TextureView` + Media3/ExoPlayer. |
| `composeApp/src/iosMain` | `MainViewController`, Native SQLDelight `DriverFactory`, and `ShortsVideoPlayer` using non-interactive `UIKitView` overlays + `AVPlayer` with `AVAudioSessionCategoryPlayback`. |
| `composeApp/src/desktopMain` | Desktop JVM SQLite `DriverFactory`, desktop font scaling, and deterministic `ShortsVideoPlayer` rendering for Desktop and Compose UI tests. |
| `iosApp/` | Xcode SwiftUI entry point wrapping `ComposeApp` framework. |
| `backend/` *(git-ignored)* | First-party Cloud Run API (`biblebible-api` in `us-central1`), HelloAO scripture normalization (`v2` paragraph + `wordsOfJesus` spans), Gemini summary gateway & sanitizer, 24 curated Biblical Shorts clips + MP4 byte-range streaming, and per-book/deviceId analytics collector & HTML dashboard. |

## 3. Core Runtime Endpoints (Cloud Gateway)
- `GET /v1/config` & `POST /v1/auth/token`: Returns runtime configuration (`aiSummariesEnabled`, `geminiModel`, `supportedVersions`, reader layout/font/red-letter flags, book grid/shimmer flags, Biblical Shorts/VOTD toggles) and short-lived HMAC-SHA256 `sessionToken`.
- `GET /GetVersions`, `GET /GetBooks`, `GET /GetChapterCount`, `GET /GetChapter`, `GET /GetChapterAudio`: Serves normalized public-domain scripture data (`KJV`, `BSB`, `BBE`, `RV1909`, `SVD`, plus legacy `WEB`) with literary paragraph breaks (`p`), `wordsOfJesus` ranges (`r`), and immutable edge caching, alongside session-authenticated licensed editions via API.Bible (`NIV` text + *The Listener's Bible* audio, `NKJV` text, plus `NLT` when enabled) with `include-notes=true` footnotes and 14-day/30-day cache bounds.
- `GET /GetVerseOfTheDay`: Serves deterministic daily verse data for the active translation.
- `GET /GetBiblicalShorts` & `GET /v1/shorts`: Serves the 24 curated Biblical Words / Shorts (<30s) catalog with timed scenes, scripture metadata, Practice Today takeaways, and video stream URLs.
- `GET /v1/shorts/media/:fileName`: Streams H.264/AAC MP4 shorts with HTTP byte-range (`206 Partial Content`) support.
- `POST /v1/gemini/summary`: Session-authenticated gateway to Gemini chapter summaries on a paid, non-training Cloud Billing Gemini API tier (`Paid Services`) with server-side rate limiting, sanitized markdown (no `---` horizontal rules, em-dashes, or double hyphens), and `:v4` in-memory caching. Grounds summaries in active chapter text for public-domain editions and `NIV` (`aiTextAllowed: true` under Biblica Content License v2.0 and Biblica's Publisher AI Policy, controlled by `GEMINI_VERSE_GROUNDING_ENABLED`), while keeping `NKJV`/`NLT`/`ESV` strictly canonical `{ book, chapter }` metadata-only.
- `POST /v1/analytics/events`, `GET /v1/analytics/summary`, `GET /analytics`: First-party KMP telemetry batch collector tracking `deviceId`, active chapter/book reading time, autoplay idle advances, and live auto-refreshing HTML dashboard.

## 4. Known Constraints & Tradeoffs
- **Navigation Pattern**: Uses `@ThreadLocal` observable state flags (`showHomePage`, `showBiblicalShorts`, `restoreReadingLocation`) on `BibleState` for deterministic KMP state restoration and deep links. Sticky AI summary mode (`aiModeLocked`) persists across same-book chapter swipes and resets on summary failure, toggle off, Home/back navigation, book changes, or explicit navigation jumps.
- **Animation Scale & Compose UI Test Clock**: Spinners in `LoadingScreen.kt` use wall-clock `Canvas` loops so rotation continues even when Android `animator_duration_scale = 0`; continuous idle `rememberInfiniteTransition()` animations are avoided where they stall `runComposeUiTest` clocks.
- **Spend Cap Discipline**: All Cloud Run, GCS media hosting, and Gemini summary workloads are sized and rate-limited under the Cloud Billing budget cap.
- **Licensed Bible Guardrails**: Expanding beyond public-domain texts via API.Bible follows [docs/API_BIBLE_GUIDELINES.md](API_BIBLE_GUIDELINES.md) and [docs/COMPLIANCE_LEDGER.md](COMPLIANCE_LEDGER.md) (server-side `API_BIBLE_KEY` only, 30-day max cache refresh, no TTS on copyrighted text, paid non-training Gemini API tier required for `NIV` passage grounding under Biblica Content License v2.0 with explicit AI study disclosure and Biblica attribution, `NKJV`/`NLT`/`ESV` strictly metadata-only, and full attribution/footnote display).

## 5. Store Assets, Icon Rebranding & Release 4.0 Rubric
- **Store Asset & Anti-Blur Standard:** Every App Store and Google Play screenshot and preview frame must achieve `>= 1.0x` source-to-target pixel ratio (`sourceWidth >= frameInnerWidth`, targeting native `3x` captures rather than upscaling `412x768` / `420x782` assets) and embed real `1080p` video frames instead of CSS-gradient placeholders. Raw single-pixel Laplacian variance alone is never used as a pass/fail gate because aliased `1x` captures artificially inflate Laplacian scores compared to anti-aliased `3x` renders; audits evaluate true DPR scale ratio, inner-crop sharpness, WCAG 2.1 AA contrast (`>= 4.5:1` body, `>= 3.0:1` large text and icon graphics), `300px` mobile store-card legibility, and full-resolution `=s0` Google Play API downloads.
- **Icon & Video Compliance:** iOS `1024x1024` `AppIcon` PNGs must remain opaque RGB (`hasAlpha: no`); Android Adaptive Icons keep critical geometry inside the `66%` safe circle (`22..86` on a `108dp` viewport) with zero `#3DDC84` bugdroid template residue; Google Play promo trailers require a custom `16:9` (`1920x1080`, `< 2 MB` JPG) YouTube thumbnail to prevent `480x360` `hqdefault.jpg` letterboxing; and Apple App Previews (`886x1920` iPhone, `1600x1200` iPad) require `15s-30s` `H.264` (`30 fps`, `48 kHz` stereo AAC) with a `>= 0.5s` poster frame.
- **Icon Rebrand Blast-Radius Rule:** Breaking icon rebrands are deferred to a dedicated major release branch (`release/4.0`) so minor releases (`release/3.x`) never mix conflicting icons across app binaries (`HomeTitle.kt`, `AppIcon.appiconset`, Android adaptive/mipmap icons, desktop icons), store listings, social profiles, and short-form video watermarks/end cards.
- **Official Grading Rubric:** See [docs/STORE_ASSET_RUBRIC_4_0.md](STORE_ASSET_RUBRIC_4_0.md) for the full 100-point weighted rubric and hard fail gates.

## 6. Architecture Decision Records & Codebase Map
- [Agent Codebase Map](AGENT_CODEBASE_MAP.md)
- [ADR 0001: First-Party Cloud Gateway & Session Tokens](adr/0001-first-party-cloud-gateway-and-session-tokens.md)
- [ADR 0002: Compose Multiplatform vs. Native iOS/Android for Video Shorts](adr/0002-compose-multiplatform-vs-native-for-video-shorts.md)
- [ADR 0003: Biblical Shorts Google Cloud Pipeline & Monthly Budget Cap](adr/0003-biblical-shorts-google-cloud-pipeline-and-budget-cap.md)
- [ADR 0004: First-Party Cloud Analytics & Live Dashboard](adr/0004-first-party-cloud-analytics-and-live-dashboard.md)
- [ADR 0005: Licensed Bible Versions, Zero-Login Abuse Protection, and Streamlined Lineup](adr/0005-licensed-bible-versions-bff-and-zero-login-abuse-protection.md)
