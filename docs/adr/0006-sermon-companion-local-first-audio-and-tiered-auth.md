# ADR 0006: Sermon Companion Local-First Audio, Normalized Dual Processing, and Tiered User Authentication

## Status

Accepted for `release/3.3`

## Context

Church members want to record sermons from their pews and revisit scripture references afterward, yet phone microphones in large rooms pick up reverberation and uneven loudness between speech and singing. At the same time:

1. **Zero Cloud Media Hosting Cost & Privacy:** Storing long-form sermon recordings on server object storage would multiply egress, storage, and moderation liabilities while exposing private church audio to third-party hosting costs.
2. **Distant Pew Acoustics:** Raw phone audio recorded several rows back from loudspeakers suffers from room echo, low-frequency HVAC rumble, and sharp peaks during music compared with the pastor's speaking sections.
3. **Abuse & Cost Control Without Blocking Casual Users:** Accepting up to ~60 minutes of audio and invoking Gemini transcription, scripture extraction, and Cloud TTS recaps requires strong rate limits, media validation, and circuit breakers, alongside an optional free account tier for regular listeners.

## Decisions

### 1. Local-First Sermon Storage (Zero Cloud Audio Hosting)

* Full user recordings stay strictly on the user's device and are indexed in local SQLDelight schema v15 (`SavedSermon` and `SermonScriptureTimestamp` tables).
* The backend processes uploaded audio only in an ephemeral temporary workspace and deletes the uploaded source file and intermediates once processing finishes or fails.
* No downloadable public URLs are hosted by BibleBible. Instead, the app delivers processed outputs inline for local storage and instant playback via `PlatformChapterAudioPlayer` (`NSURL.fileURLWithPath` on iOS and `Uri.fromFile` on Android).

### 2. Dual Audio Outputs Normalized to -19 LUFS + Distant Pew Mitigation

To balance fidelity and convenience, Sermon Companion offers both user-requested processing tracks, each loudness-normalized to a comfortable `-19 LUFS` (`SERMON_TARGET_LUFS = -19`):

1. **Track 4: Google Cloud AI Studio Recap (`max 2:00`, spoken preaching only):** Gemini identifies spoken sermon segments (skipping music, song introductions, and announcements), builds a concise recap capped at 2 minutes (or proportional to shorter recordings), extracts scripture references with exact start timestamps (`SermonScriptureTimestamp`), and synthesizes a clear spoken recap via Cloud TTS Chirp 3 HD (with Gemini Flash TTS fallback), normalized with `RECAP_LOUDNORM_FILTER`.
2. **Option 3: Aggressive Pew De-Reverb (Voice Focus):** At capture time, Android uses `MediaRecorder.AudioSource.VOICE_RECOGNITION` and iOS configures `AVAudioSessionModeVoiceChat` to suppress stationary pew noise and off-axis echo before encoding. On the backend, FFmpeg applies `OPTION3_DEREVERB_FILTER` and normalizes output to `-19 LUFS`.
3. **Phase 2 Neural De-Reverb Hook:** `sermonService` supports an optional `NEURAL_DEREVERB_WORKER_URL` Cloud Run Job / GPU sidecar (such as DeepFilterNet3) so intra-syllable room reverb removal can be enabled server-side without changing the client contract.

### 3. Five Server Security Gates Before Paid Gemini / TTS Work

1. **Gate 1 (Caller Attestation & Tiered Auth):** Requires valid Firebase App Check / Play Integrity / App Attest or verified Firebase ID token, classifying callers into `anonymous_attested` vs `signed_in`.
2. **Gate 2 (Tiered Quotas):** Enforces `1/week` for `anonymous_attested` callers and `1/day` (up to `3/week`) for `signed_in` callers via Firestore / in-memory quota store (`GET /v1/sermons/quota`). HTTP `429` with upgrade flag prompts `SignInDialog` directly in the client.
3. **Gate 3 (Global Daily Circuit Breaker):** Caps daily total backend spend/invocations globally to protect the project billing plan from coordinated abuse.
4. **Gate 4 (Upload, Magic-Byte, Duration & Ephemeral Cleanup):** Enforces body size limit (`62 MB`), validates real audio container magic bytes (`validateAudioMagicBytes`), checks duration bounds, and cleans temporary files in `finally`.
5. **Gate 5 (Gemini Non-Sermon Content Gate Before TTS):** Screens out non-sermon uploads with HTTP `422` before synthesis (`SermonProcessOutcome.NonSermonRejected`) so TTS credits are never spent on unrelated audio.

### 4. Authentication Architecture (Email/Password, Google Sign-In, Apple Sign-In)

* **Providers:** Supports Firebase Email + Password (sign up, sign in, password reset, `emailPasswordEnabled: true`), Google Sign-In (`PlatformOAuthProvider` with Android Credential Manager / Google ID token flow and iOS ASWebAuthenticationSession / native bridge), and Sign in with Apple (`AuthenticationServices` + `CryptoKit` SHA-256 nonce via `AppleSignInBridge` in `iOSApp.swift`).
* **Hardened Client Token Persistence (`SecureTokenStore`):**
  * Android: `AndroidKeyStore` AES-GCM encrypted storage.
  * iOS: Apple Keychain Services (`Security` framework).
  * Desktop: Preferences store for development/test targets.
* **Tiered UX Integration:** Users can still browse scriptures and try 1 weekly sermon without signing in, while account sign-in (`TopBarAccountButton`, `SignInDialog`, `AccountDialog`) upgrades quotas to `1/day` (`3/week`) and supports account deletion (`AuthRepository.deleteAccount()`).

### 5. Blend 1 Home UX Without a Bottom Navigation Bar

* Preserves the clean home scrolling canvas with **no bottom bar**:
  * **Top Bar (`HomeTopBar`):** Two-tone `BibleBible` title (`Bible` White, `Bible` Gold `#FBD38D`), persistent `Rec` pill (available 7 days a week), Account button, and sort toggle.
  * **Sunday-Only Banner (`SundayServiceCompanionBanner`):** Displayed only when `isLocalSunday()` is true in the device's local timezone and feature flags enable it.
  * **Compact Action Strip (`HomeBlendActionStrip`):** `Plans`, `Words`, and `Sermons` pills directly above `Study the Word` (omitting a redundant `Read` tile since scripture cards remain directly below).

## Consequences

* Zero long-term media storage costs on Cloud Storage and reduced privacy risk for churches.
* Bounded daily and per-user LLM/TTS spend even under unauthenticated abusive traffic.
* Smooth incremental path to swap in neural de-reverb (`NEURAL_DEREVERB_WORKER_URL`) without shipping another mobile client release.

### 6. Automatic Build-Variant Privacy & Gate Isolation + Cloud Run Sizing

* **Automatic Debug vs Release Gate Isolation:** Every `/v1/sermons/process` upload includes `debugMode = DebugBuildFlag.isDebug` (`true` on V3 Debug / local debug builds, `false` on release store builds). On the Cloud Run backend (`sermonService.js`), `relaxGates = Boolean(debugMode && allowDebugRelaxGates)` and `doCloudBackup = Boolean(debugMode && allowDebugCloudBackup)` only take effect when the calling binary itself is a debug build AND the server debug feature flags are enabled.
* **Production Server Baseline:** Setting `SERMON_ALLOW_DEV_ANON=false` and `SERMON_MIN_DURATION_SEC=120` enforces strict Play Integrity / App Attest or Sign-In checks, 2-minute minimum sermon duration, and zero GCS cloud audio retention automatically for all Release builds (TestFlight, Play Internal Testing, and Production) even while `FEATURE_SERMON_DEBUG_RELAX_GATES=true` and `FEATURE_SERMON_DEBUG_CLOUD_BACKUP=true` remain active for V3 Debug device testing.
* **Cloud Run Resource Sizing:** `biblebible-api` runs with `2Gi` memory / `2` vCPU and `biblebible-dereverb` runs with `4Gi` memory / `2` vCPU / `concurrency=1` so long 35 to 60 minute sermons complete DeepFilterNet3 processing reliably without HTTP 503 container OOM kills.
