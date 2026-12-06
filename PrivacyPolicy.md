# Privacy Policy for BibleBible

**Last updated: November 30, 2026**

Thank you for choosing **BibleBible** ("we", "us", or "our"). We are deeply committed to protecting your privacy and ensuring you have an uplifting, distraction-free scripture reading experience. This Privacy Policy explains what information our mobile and desktop applications process, how it is used, and how your privacy is protected when you use BibleBible.

---

## 1. Zero Account & No Personal Identity Data (No PII)

BibleBible is designed from the ground up to respect your privacy:
- **No Account Required**: You can read scripture, listen to audio chapters, watch Biblical Shorts, and generate AI chapter summaries without creating an account or providing personal details.
- **No Personal Identifiers**: We do not collect, request, or store your name, email address, phone number, physical address, contacts, photos, or biometrics.
- **No Advertising or Cross-App Tracking**: We do not collect or access device advertising identifiers (such as Apple's IDFA or Google's GAID/AAID). We do not embed third-party session-replay SDKs, track you across other applications or websites, or participate in advertising data networks.

---

## 2. First-Party Operational Analytics & App-Scoped Identifiers

To ensure app stability, detect errors, optimize media streaming, and understand which features provide the most value to readers, BibleBible includes a lightweight, first-party operational telemetry engine (`AnalyticsTracker`):
- **What is Collected**:
  - Feature interactions (e.g., book/chapter selections, active reading duration, Bible translation selections, Biblical Shorts views and completion rates, search queries, and audio playback events).
  - Diagnostic and performance metrics (e.g., AI summary request latencies, network errors, and app startup lifecycle events).
  - Device platform family (e.g., iOS, Android, or Desktop) and operating system version.
- **How Telemetry is Identified**:
  - Telemetry events include an **ephemeral per-launch session identifier** (`sessionId`) generated when the application starts, and a randomly generated, **persistent app-scoped installation identifier** (`X-Client-Device-Id`) stored locally in sandboxed app preferences.
  - This app-scoped installation identifier resets if you uninstall the application or clear app data. It is never linked to your real-world identity, hardware serial numbers, or advertising profiles.
- **First-Party Processing**:
  - All telemetry is transmitted over encrypted HTTPS (TLS 1.3) directly to our own first-party Google Cloud Run infrastructure (`biblebible-api`). Telemetry is never forwarded, rented, or sold to third-party analytics providers.

---

## 3. Remote Push Notifications (Opt-In Reminders & Announcements)

If you opt in to notifications, BibleBible uses platform push delivery services (Firebase Cloud Messaging on Android and Apple Push Notification service on iOS):
- **What is Registered**: When notifications are enabled, the app registers your push notification token paired with your app-scoped installation identifier (`deviceId`), platform, build type, preferred Bible translation, device timezone, chosen daily reminder time, and topic preferences (`votd_daily`, `announcements`, `biblical_words`, and `reading_engagement`) on our first-party Cloud Run backend.
- **Purpose**: This registration is used solely to deliver your scheduled Verse of the Day reminders and optional app announcements without sending duplicate local notifications.
- **Your Control**: You can disable reminders or revoke notification permissions at any time inside BibleBible Settings or your device's system notification settings.

---

## 4. App Integrity & Abuse Prevention

To protect our metered Scripture and AI summary endpoints from automated scraping and abuse without requiring you to sign in:
- **Platform Attestation**: Mobile clients use **Google Play Integrity** (Android) and **Apple App Attest** (iOS) during session token handshakes to verify that requests originate from genuine, unmodified app installations.
- **Transient Rate Limiting**: Our Cloud Run gateway enforces short-lived per-installation (`X-Client-Device-Id`) and transient per-IP rate limits on uncached requests. IP addresses are evaluated transiently for security and rate-limiting enforcement and are not used to build cross-session user profiles.

---

## 5. Scripture Delivery & Artificial Intelligence (AI) Summarization

- **Zero-Secret First-Party Gateway**: Both public-domain and licensed Scripture editions (including translations proxied via API.Bible) are delivered exclusively through our first-party Cloud Run gateway (`biblebible-api`). Your device never communicates directly with third-party Scripture APIs or shares your device identifier or IP address with them.
- **Metadata-Only AI Requests**: When you request an AI chapter summary, only canonical scripture reference metadata (book, chapter, and translation code) is sent to our Google Cloud Gemini service. AI prompts never contain user personal information, reading history, or copyrighted Scripture text, and copyrighted text is never used to train or fine-tune AI models.

---

## 6. Media Streaming (Biblical Shorts) & Bundled Assets

- **Video Streaming**: Biblical Shorts media assets (H.264/AAC MP4 files) are streamed directly from Google Cloud Storage via encrypted HTTPS using standard HTTP Range requests, without linking watch history to a personal identity.
- **Bundled Typography**: BibleBible bundles its serif typography (`Newsreader`) directly inside the application package so no external font-hosting requests leak your IP address to third-party font servers.

---

## 7. Local Device Storage

BibleBible stores your reading preferences and cached Scripture locally on your device using sandboxed app storage (SQLDelight / platform preferences):
- Stored locally: your selected Bible version, font size, theme preference, last-read chapter bookmark, local reading history, app-scoped installation identifier, and cached chapters (with licensed translations subject to bounded storage and automatic 30-day cache refresh/expiration).
- This local state remains on your physical device and is never automatically uploaded to any remote server except for the strictly scoped operational telemetry, push registration, or session security flows described above.

---

## 8. Information Sharing & Third Parties

We do not sell, rent, monetize, or trade your data under any circumstances. We interact only with trusted infrastructure providers (Google Cloud Platform for backend hosting, media storage, and Gemini inference; Apple APNs and Google FCM for opted-in push delivery; and our server-side Scripture gateway upstream) solely to operate the application under strict security and data protection controls.

---

## 9. Children's Privacy

BibleBible is a general-audience scripture reader and does not address anyone under the age of 13 for personal data collection. We do not knowingly collect personal information from children under 13. If you believe any personal information from a child has been transmitted to us, please contact us immediately so we can delete it.

---

## 10. App Store & Google Play Disclosures

### Apple App Store (Privacy Nutrition Labels)
- **Data Used to Track You**: None (0%).
- **Data Linked to You**: None (0%).
- **Data Not Linked to You**:
  - **Identifiers**: App-scoped Device ID (`X-Client-Device-Id`) and optional Push Notification Token (used for App Functionality, Analytics, and Fraud Prevention & Security).
  - **Usage Data**: Product Interaction (feature usage, reading engagement, video reel views).
  - **Diagnostics**: Performance Data & Error Diagnostics.

### Google Play Store (Data Safety)
- **Data Collected**:
  - **Device or other IDs**: App-scoped installation identifier and optional push notification token (used for App Functionality, Analytics, and Fraud Prevention/Security).
  - **App activity**: App interactions (reading navigation, feature interactions, video playback events).
  - **App info and performance**: Diagnostics (latencies, lifecycle, and error diagnostics).
- **Data Sharing**: No data shared with third-party advertisers, analytics brokers, or external data networks.
- **Security Practices**: Data is encrypted in transit over HTTPS (TLS 1.3); no personal account is required; the app-scoped installation identifier resets on uninstall or app-data clear; and push notifications can be disabled anytime.

---

## 11. Changes to this Privacy Policy

We may update our Privacy Policy periodically to reflect app updates or regulatory enhancements. Any changes will be published on this page with an updated "Last updated" date.

---

## 12. Contact Us

If you have questions, feedback, or concerns regarding this Privacy Policy, please reach out to:
- **Email**: support@biblebible.app
- **Repository**: https://github.com/phillipsk/BibleBible
