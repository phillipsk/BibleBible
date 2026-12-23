# Privacy Policy for BibleBible

**Last updated: December 17, 2026**

Thank you for choosing **BibleBible** ("we", "us", or "our"). We are committed to protecting your privacy and providing a focused, distraction-free scripture study experience across iOS, Android, Desktop, and our web surface at https://mybiblebible.com. This Privacy Policy explains what information BibleBible processes, why it is processed, how long it is retained, and the controls available to you.

## 1. Overview & Privacy-First Design

BibleBible is built to work cleanly without forcing registration or invasive tracking:

- **No Account Required for Core Reading:** You can read public-domain and licensed Scripture, listen to audio chapters, watch Biblical Shorts and In-House Words, view Verse of the Day, run searches, follow reading plans, and generate AI chapter summaries without creating an account.
- **Optional Sign-In:** Optional account sign-in is available only if you want cross-device cloud sync for reading progress and bookmarks or higher Sermon Companion weekly quotas.
- **No Advertising or Cross-App Tracking:** We do not sell personal data, display third-party ads, access Apple's IDFA or Google's GAID/AAID advertising identifiers, embed third-party session-replay SDKs, or track you across third-party apps or websites.

## 2. Optional User Accounts & Cross-Device Cloud Sync

If you choose to sign in, BibleBible uses **Firebase Authentication** (supporting Sign in with Google, Sign in with Apple, Email and Password, and passwordless email sign-in links routed via `/v1/auth/email/complete`).

- **Account Profile Data:** When your Firebase ID token is exchanged with our first-party Cloud Run gateway (`biblebible-api`), we verify the RS256 token and store your profile in Google Cloud Firestore (`users/{uid}.profile`): unique user ID (`uid`), email address (or Apple Hide My Email relay address), display name (if provided), profile photo URL (if provided by your sign-in provider), sign-in provider list, account creation timestamp, and last sign-in timestamp.
- **Cloud Sync Records:** When signed in, BibleBible syncs five bounded preference and progress records in Firestore (`users/{uid}.sync`): `savedPosition`, `preferences`, `readingHistory` (capped at 500 entries), `bookmarks` (capped at 2,000 entries), and `readingPlans`.
- **Session Tokens:** Authenticated sessions receive a short-lived first-party HMAC-SHA256 session token (1-hour expiry) stored securely on your device.

## 3. Sermon Companion Audio Processing & Privacy Isolation

In versions of BibleBible that include Sermon Companion, you may optionally record a live church sermon or process an existing audio file (up to 45 MB; 60 minutes maximum for guest sessions and 75 minutes maximum for signed-in sessions).

- **Microphone Permission:** Microphone access (`RECORD_AUDIO` on Android and `NSMicrophoneUsageDescription` on iOS) is requested strictly when you actively start recording a sermon. Background audio capture stops when you stop or cancel recording.
- **Ephemeral Processing Pipeline:** Audio sent to `/v1/sermons/process` over HTTPS (optionally accompanied by Scripture references you opened inside BibleBible during recording via `browsedScriptures`) is processed in temporary container directories (`os.tmpdir()`) using FFmpeg for speech extraction and audio cleanup, and removed immediately when the request completes or fails. Recordings of 10 minutes or less and 6 MB or less may pass transiently to our private first-party Cloud Run neural de-reverb worker (`biblebible-dereverb`, running DeepFilterNet3) over authenticated HTTPS.
- **AI Analysis & Narration:** Extracted speech audio is sent to Google Gemini (`gemini-2.5-flash`) solely to classify whether the clip is spoken Bible teaching, generate a study summary, list referenced Scriptures with timestamps, and draft a recap script. Audio files over 4 MB uploaded via the Gemini Files API are explicitly deleted via `DELETE` in a `finally` block immediately after analysis. When you request an audio recap, Google Cloud Text-to-Speech (Chirp 3 HD) or Gemini TTS synthesizes narration and streams the resulting MP3 back to your device.
- **Zero Cloud Audio Retention in Release Builds:** All public App Store, Google Play, TestFlight, and Release builds enforce `debugMode = false` and persist zero raw sermon recordings, transcripts, or generated recaps to Google Cloud Storage or Firestore. Saved sermon files remain strictly on your device. Only internal developer Debug builds explicitly authorized by both client debug mode and server debug flags (`FEATURE_SERMON_DEBUG_CLOUD_BACKUP`) may retain diagnostic QA audio samples in private Google Cloud Storage.
- **Quota Accounting Only:** Firestore collection `sermonQuotas` stores only daily, weekly, and monthly processing counts per account (`user:{uid}`) or anonymous device key (`anon:{deviceId}`) to prevent abuse and manage server costs.

## 4. First-Party Operational Analytics & Diagnostics

To keep the service reliable, detect crashes or errors, and improve reading and video playback quality, BibleBible uses a lightweight first-party operational telemetry system (`AnalyticsTracker`) transmitted over HTTPS to `/v1/analytics/events`:

- **Events Collected:** Screen views, book and chapter selections, active chapter reading duration, Bible translation changes, Biblical Shorts playback/pause/watch-summary metrics, AI summary trigger and error counts, search interactions (direct reference or topic card taps), and startup or network latency diagnostics.
- **Identifiers Used:** Each launch generates an ephemeral `sessionId`, paired with a randomly generated app-scoped installation identifier (`X-Client-Device-Id`, stored locally in sandboxed app preferences). Uninstalling the app or clearing app storage resets this identifier. It is never tied to hardware serial numbers or advertising profiles.
- **Server Operational Logs:** Our Cloud Run gateway emits structured request metadata (HTTP method, route path, status code, latency, client platform family, and error code) to Google Cloud Logging for uptime monitoring and troubleshooting.

## 5. Opt-In Push Notifications

If you opt in to notifications, BibleBible delivers Verse of the Day reminders and optional reading or feature updates using Firebase Cloud Messaging (Android) and Apple Push Notification service (iOS):

- **Registration Record:** Calling `/v1/notifications/register` stores your device push token (indexed by a SHA-256 `tokenHash`) in Firestore (`push_devices`) alongside your app-scoped `deviceId`, platform, build type, app version, preferred Bible translation, timezone, chosen reminder hour and minute, and subscribed topics (`votd_daily`, `announcements`, `biblical_words`, and `reading_engagement`).
- **Opt-Out & Automatic Pruning:** You can disable reminders inside BibleBible Settings or your device's operating system settings at any time (`/v1/notifications/unregister`). Invalid or unregistered tokens returned by FCM or APNs are automatically deactivated.

## 6. App Integrity, Security & Rate Limiting

To protect Scripture licensing limits and AI endpoints from automated scraping or credential abuse without forcing every reader to sign in:

- **Hardware App Attestation:** Mobile clients obtain single-use challenge nonces from `/v1/auth/challenge` and verify binary authenticity at `/v1/auth/token` using **Google Play Integrity** (Android) and **Apple App Attest** (iOS). For Apple App Attest, the server retains only the attested public key, replay counter (`signCount`), and a pseudonymous SHA-256 subject identifier in bounded ephemeral server memory (maximum 25,000 keys).
- **Transient Rate Limiting:** Our gateway evaluates client IP addresses and app-scoped `X-Client-Device-Id` values transiently in memory to enforce per-minute rate limits on login, attestation, search, analytics, push registration, and licensed Scripture requests. IP addresses are not used to build cross-session personal profiles.

## 7. Scripture Delivery, Search & Artificial Intelligence

- **Zero-Secret First-Party Gateway:** Both public-domain editions (KJV, Berean Standard Bible, BBE, WEB, RV1909, SVD) and licensed editions served via API.Bible (such as NIV, NKJV, and NLT when enabled) flow exclusively through our Cloud Run gateway. Your device never connects directly to third-party Scripture providers or shares your IP address or device ID with them. Non-identifying API.Bible FUMS usage tokens may accompany licensed responses for publisher compliance reporting.
- **AI Chapter Summaries & Passage Grounding:** Requests to `/v1/gemini/summary` never include user personal identity or reading history. Cloud Gemini inference operates exclusively under Google Cloud's paid, non-training API tier (**Paid Services**), where prompts, system instructions, and responses are processed solely to generate the requested output and are never used to train or improve Google AI models. For public-domain translations and licensed translations whose publisher policy expressly permits AI study grounding (such as NIV under Biblica Content License Version 2.0 and Biblica's Publisher AI Policy), BibleBible may ground chapter study summaries and on-device reflections in the active chapter text strictly for non-commercial study inference, never for AI model training or fine-tuning. Other copyrighted translations (such as NKJV and NLT) remain strictly metadata-only (canonical book and chapter only).
- **Smart Search:** BibleBible performs local and on-device search matching first. If optional cloud topic fallback (`/v1/search`) is invoked, only the trimmed search query (maximum 140 characters, with zero personal identity metadata) is sent to Google Gemini to map curated devotional topics.
- **AI-Assisted Devotional Media:** Biblical Words videos and In-House Words study notes may use AI-assisted visuals, voice narration, or editorial summarization alongside public-domain Scripture. All AI-generated summaries, recaps, and media are informational study tools only.

## 8. Media Streaming, Local Device Storage & Bundled Assets

- **Video Streaming:** Biblical Shorts MP4 videos stream over encrypted HTTPS using HTTP Byte-Range requests from Google Cloud Storage and our gateway without tying watch history to real-world identity.
- **Local Sandboxed Storage:** Your device stores reading preferences, font size, theme, last-read chapter, local reading history, bookmarks, reading plan progress, app-scoped `deviceId`, locally saved sermon notes/audio (if used), and cached Scripture chapters in sandboxed SQLDelight databases and platform preferences. Licensed Scripture caches follow a 14-day refresh cycle and expire after at most 30 days.
- **Bundled Typography:** BibleBible bundles its serif typography (Newsreader) directly inside the application package so no third-party font servers receive your IP address.

## 9. Website (mybiblebible.com) & Cookies

Public pages on https://mybiblebible.com (the landing page, [/legal/privacy](https://mybiblebible.com/legal/privacy), [/legal/terms](https://mybiblebible.com/legal/terms), and [/legal/contact](https://mybiblebible.com/legal/contact)) set zero advertising, analytics, or tracking cookies and load zero third-party tracking scripts. The sole cookie used on the service (`bb_admin_session`, `HttpOnly; SameSite=Strict; Secure`) is restricted strictly to internal administrator authentication at `/admin-login`.

## 10. Official Social Media Channels & Platform API Disclosures

BibleBible operates official automated publishing solely for BibleBible's own brand channels on Facebook Page Reels, Instagram Reels, YouTube Shorts, and TikTok (`@mybiblebible`). End users of the BibleBible app or website are never prompted or required to connect personal Facebook, Instagram, YouTube, or TikTok accounts.

- **Token & Queue Isolation:** Official brand OAuth credentials and rotated TikTok refresh tokens are stored exclusively in Google Cloud Secret Manager. Firestore collection `social_publish_queue` tracks only clip publication status and public post permalinks. Operator dashboards read aggregate post metrics and public comments on BibleBible's own posts for safety moderation.
- **YouTube API Services:** Official channel uploads and video statistics use YouTube API Services, with explicit AI/synthetic media metadata (`containsSyntheticMedia=true`) and `selfDeclaredMadeForKids=false`. By interacting with YouTube content or services, please also review the [Google Privacy Policy](https://policies.google.com/privacy) and [YouTube Terms of Service](https://www.youtube.com/t/terms). Authorized channel permissions can be revoked anytime via [Google Security Settings](https://security.google.com/settings/security/permissions).
- **Meta (Facebook & Instagram):** Official Reels publishing and comment moderation use Meta Graph API permissions strictly for BibleBible's managed Page and Instagram Professional account. BibleBible does not collect or store end-user Meta profile data. Data deletion inquiries may be submitted anytime at https://mybiblebible.com/legal/contact.
- **TikTok:** Official creator publishing uses TikTok Login Kit and Content Posting API (`user.info.basic`, `video.upload`, `video.publish`) with explicit AI-generated content labeling (`is_aigc=true`).

## 11. Information Sharing, Retention & Your Deletion Rights

We never sell, rent, or trade your personal information. Data is shared only with essential infrastructure processors acting under strict security controls: Google Cloud Platform (Cloud Run, Firestore, Cloud Storage, Cloud Logging, paid non-training Gemini API, and Cloud Text-to-Speech), Firebase Authentication and Firebase Cloud Messaging, Apple (APNs, App Attest, Sign in with Apple), Google (Play Integrity, Sign in with Google), and API.Bible (via server-side proxy without user identifiers).

- **Immediate In-App Account Deletion:** If you created an optional account, you can permanently delete it inside the app via **Account -> Delete Account** (calling `DELETE /v1/me`). This immediately deletes your Firestore `users/{uid}` profile and all cloud sync records, and removes your Firebase Authentication user record.
- **Web & Email Deletion Requests:** You may also request account, push registration, or analytics identifier deletion without opening the app by emailing inquiries@kevinphillips.email from your account email address or providing your app-scoped device identifier. Verified deletion requests are processed within 7 days. Full instructions are published at https://mybiblebible.com/legal/contact.
- **Local Data & Device ID Reset:** Uninstalling BibleBible or clearing app storage deletes all local reading history, bookmarks, cached chapters, saved sermon files, and your app-scoped `deviceId`.
- **Regional Privacy Rights (GDPR / UK GDPR / CCPA):** Depending on your jurisdiction, you may request access, correction, export, restriction, or deletion of personal data associated with your account by contacting inquiries@kevinphillips.email.

## 12. Children's Privacy

BibleBible is a general-audience Scripture reading application and is not directed to children under 13 (or the minimum age required in your jurisdiction) for personal data collection. We do not knowingly collect personal information from children under 13. If you believe a child has submitted personal data through an optional account or support inquiry, please contact inquiries@kevinphillips.email immediately so we can delete it.

## 13. App Store & Google Play Disclosures

Store disclosures depend on whether you use BibleBible anonymously (baseline reading mode) or opt into optional features:

- **Apple App Store Privacy Nutrition Labels:** Data Used to Track You: None (0%). Baseline App (Not Linked to You): Device ID (app-scoped `X-Client-Device-Id` and optional push token for App Functionality and Analytics), Product Interaction (Usage Data), and Performance and Other Diagnostic Data. Optional Sign-In & Cloud Sync (Linked to You only if you sign in): Email Address, Name, User ID, and synced bookmarks/reading preferences for App Functionality. Optional Sermon Companion (when introduced): Audio Data processed transiently for App Functionality with zero cloud retention in Release builds.
- **Google Play Data Safety:** Data Collected: Device or other IDs (app-scoped installation ID and optional push token), App activity (interactions and playback metrics), App info and performance (latency and error diagnostics); and optionally Personal info (name, email, user ID) plus app preferences/bookmarks if you sign in; and ephemeral Voice/Audio processing if you use Sermon Companion. Data Sharing: Zero data shared with third-party advertisers or data brokers. Security Practices: All data is encrypted in transit over HTTPS/TLS; accounts are optional; and account deletion is available both in-app and via https://mybiblebible.com/legal/contact.

## 14. Changes to This Policy & Contact Us

We may update this Privacy Policy periodically to reflect new features, infrastructure updates, or legal requirements. Updates are published on this page and in the project repository with an updated "Last updated" date.

- **Support & Privacy Contact:** BibleBible Support
- **Email:** inquiries@kevinphillips.email
- **Support & Data Deletion Page:** https://mybiblebible.com/legal/contact
- **Terms of Service:** https://mybiblebible.com/legal/terms
- **Source Repository:** https://github.com/phillipsk/BibleBible
