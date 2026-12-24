# ADR 0005: Licensed Bible Versions, Zero-Login Abuse Protection, and Streamlined Lineup

- **Status**: Implemented (Release 3.2)
- **Date**: 2026-12-06

## Context
BibleBible is expanding from public-domain translations to mainstream licensed editions (`NIV` text, `NKJV` text, and `NIV` *The Listener's Bible* audio) via API.Bible (`https://rest.api.bible`), operating on the `$0/month` non-commercial Starter tier (up to 3 licensed selections, 5,000 upstream calls/month, 1,000 to 5,000 MAU tier) with optional future promotion to Pro (e.g., `20OFF_3MONS` for `NLT` and 150,000 calls/month), while keeping `BSB` text and direct CC0 audio alongside `KJV`, `BBE`, `RV1909`, and `SVD`.

Moving to metered, copyrighted Scripture introduces four engineering requirements:
1. Keep third-party credentials completely out of client binaries.
2. Protect metered upstream quotas and billing against scrapers/bad actors without forcing users to create an account just to read Scripture.
3. Simplify the Bible version selector and allow clean runtime additions or downgrade rollbacks without app store resubmissions.
4. Enforce per-license caching, audio format, attribution, and AI isolation rules across server and client.

## Decisions
1. **Zero-Secret BFF Proxy:**
   - Store `API_BIBLE_KEY` exclusively in Google Cloud Secret Manager (`BIBLEBIBLE_API_BIBLE_KEY`) mounted on Cloud Run `biblebible-api` alongside `API_BIBLE_BASE_URL=https://rest.api.bible` (and git-ignored local `backend/.env`), never in `composeApp/`, `BuildKonfig`, or mobile binaries.
2. **Zero-Login Bad-Actor Protection (`requireTokenForBible = true`):**
   - Keep Scripture reading completely sign-in-free (user accounts remain strictly optional).
   - Enforce `requireTokenForBible = true` on licensed Bible endpoints in Cloud Run so every client must hold a short-lived HMAC-SHA256 `sessionToken` obtained via `GET /v1/config` or `POST /v1/auth/token`, backed by Apple App Attest / Google Play Integrity (`attestationService.js`).
   - Layer three additional server-side controls: shared Cloud Run caching with in-flight request deduplication (so thousands of readers share one upstream call per TTL window), a hard monthly/daily upstream circuit breaker (e.g., `< 4,500` calls/month on Starter), and per-device (`X-Client-Device-Id`) + per-IP rate limits on uncached fetches.
3. **Curated 7-Version Lineup & Ordering:**
   - Retire `WEB` into `LEGACY_COMPAT_VERSIONS` on the backend while retaining `BSB` (text + CC0 human audio) and `BBE`.
   - Ordered lineup: `NIV` (text + *The Listener's Bible* audio), `NKJV` (text), `BSB` (text + Barry Hays CC0 audio), `KJV`, `BBE`, with `RV1909` (Spanish) and `SVD` (Arabic) always pinned last in scrollable version lists.
4. **Dynamic Version Registry & Pro/Starter Downgrade Fallback:**
   - Serve active versions dynamically from Cloud Run (`GET /v1/config` / `GET /GetVersions`, controlled by `API_BIBLE_ENABLED_VERSIONS`) rather than hardcoding licensed versions solely in client bundles.
   - If the app trials a Pro tier (such as `20OFF_3MONS` to add `NLT`) and later downgrades back to Starter, updating the server env var automatically removes retired versions from `/GetVersions` and triggers immediate SQLite + memory cache purge on app startup with zero app store resubmission.
5. **Tiered Cache, Direct Streaming Audio, and AI Compliance Guardrails:**
   - Replace the global 60-day SQLite eviction with per-version `VersionCachePolicy` (`PUBLIC_DOMAIN_OFFLINE`: up to `250,000` verses, no expiration; `LICENSED_API_BIBLE`: 14-day soft refresh, 30-day hard purge via `expires_at` column in SQLDelight `13.sqm`, `450`-verse LRU cap per licensed version; `ESV_STRICT_MEMORY`: memory-only).
   - Fetch licensed text with `include-notes=true` so footnotes remain accessible in an expandable chapter notes card, and render publisher copyright notices plus a clickable `https://api.bible` citation link in both the reader footer and bottom settings drawer.
   - Enforce per-publisher AI compliance: `geminiGateway.js` grounds chapter study summaries in active chapter verses for public-domain translations and `NIV` (`aiTextAllowed: true` under Biblica Content License v2.0 effective December 17, 2026 and Biblica's Publisher AI Policy, with `GEMINI_VERSE_GROUNDING_ENABLED` kill switch, explicit AI study disclosure, and no model training or divine/pastoral impersonation), while keeping `NKJV` and `NLT` (`aiTextAllowed: false`) strictly metadata-only (`{ book, chapter }` only) and skipping `OnDeviceAiAssistant.generateGroundedReflection` whenever `BibleState.isActiveVersionAiTextAllowed()` is `false`.
   - Stream official direct audio (`NIV` *The Listener's Bible* via `/v1/bible/audio` and `BSB` CC0 human audio via ExoPlayer / AVPlayer) lazily on Play tap without converting copyrighted text (`NKJV`, `NIV`) via TTS.

## Rejected Alternatives
- **Mandatory user sign-in to read Scripture:** Rejected because login walls create high drop-off on first launch when App Attest / Play Integrity + session tokens + shared server caching already block automated abuse.
- **Client-embedded API keys or direct client calls to `rest.api.bible`:** Rejected due to binary reverse-engineering exposure and inability to share caches or enforce global quota circuit breakers.
- **Programmatic Starter license swapping via API:** Rejected because `rest.api.bible` is read-only (license changes are dashboard-only) and rotating slots to circumvent the 3-Bible Starter cap would violate API.Bible Terms.
- **AI TTS audio generation on copyrighted translations (`NKJV`, `NIV`):** Rejected due to API.Bible Format Restrictions prohibiting text-to-audio conversion without separate rights.

## Consequences
- Readers enjoy mainstream translations (`NIV`, `NKJV`) and official `NIV` audio with zero login friction, while unauthenticated scripts and scrapers are blocked at the Cloud Run gateway.
- Cloud Run shared caching stretches API.Bible's 5,000 calls/month Starter allowance cleanly across 1,000 to 5,000 MAU.
- Future coding agents have an explicit contract in `docs/adr/` preventing accidental regressions (such as disabling `requireTokenForBible`, omitting required attributions/footnotes, or wiring TTS onto `NKJV`).
