# API.Bible Engineering & Compliance Guidelines

Technical guardrails for integrating licensed Bible translations into BibleBible via the Cloud Run Backend-for-Frontend (BFF) gateway.

## 1. Zero-Secret BFF Architecture
- **No Client API Keys:** `API_BIBLE_KEY` and `API_BIBLE_BASE_URL` live exclusively in Google Cloud Secret Manager and Cloud Run environment variables (plus git-ignored `backend/.env` for local development). Never embed external publisher API keys in `composeApp/`, `androidApp/`, `iosApp/`, `desktopApp/`, or `BuildKonfig`.
- **Session Handshake:** Mobile and desktop clients obtain a short-lived HMAC-SHA256 `sessionToken` via `GET /v1/config` or `POST /v1/auth/token`, and request Scripture only through the first-party Cloud Run gateway (`biblebible-api`), which proxies upstream requests to `https://rest.api.bible`.

## 2. Mandatory Acceptable-Use & Licensing Guardrails
1. **Strictly Non-Commercial Posture (Starter Plan):** While operating under the API.Bible Starter / Strictly Non-Commercial agreement, BibleBible must remain 100% free of advertisements, in-app purchases, paid subscriptions, paywalls, or revenue-generating features.
2. **Content Integrity & Format Lock:**
   - Never alter, rewrite, or paraphrase Scripture text returned by API.Bible.
   - Do not convert licensed text into audio (no cloud or cached TTS narration for copyrighted translations) and do not transcribe audio into text.
   - Preserve footnotes (`include-notes=true` on upstream fetches where required by publisher metadata) so users can inspect translator/textual notes.
3. **30-Day Cache Refresh & Bounded Caching:**
   - Licensed chapters cached for performance must be refreshed at least every **30 days** (target 14-day soft refresh, 30-day hard purge via `expires_at` in SQLite).
   - Keep client storage of licensed translations bounded and protected (no unrestricted full-Bible offline dumps for restricted versions), and support fast remote purge/disablement via `/v1/config`.
4. **AI & Machine Learning Restrictions:**
   - Never use licensed Scripture text to train, fine-tune, or build derivative translations or standalone AI models.
   - **Paid Non-Training Gemini API Tier Required:** Cloud AI inference (`generativelanguage.googleapis.com`) MUST use a `GEMINI_API_KEY` owned by a Google Cloud project with active Cloud Billing (`billingEnabled: true`) so requests operate under Gemini API **Paid Services** terms (zero prompt/response model training). Never configure an unbilled Google AI Studio free-tier key, enable search grounding tools on licensed text, or log raw prompts/verses.
   - **NIV (Biblica Content License v2.0, effective December 17, 2026):** Within [Biblica's Publisher AI Policy](https://www.biblica.com/publisher-ai-policy/) and [API.Bible Terms of Use](https://api.bible/terms-and-conditions#terms_of_service), `aiTextAllowed: true` permits non-commercial, non-training chapter study grounding in `geminiGateway.js` (controlled by `GEMINI_VERSE_GROUNDING_ENABLED`, requiring a paid non-training Gemini API tier) and on-device reflections in `OnDeviceAiAssistant.generateGroundedReflection`, with explicit AI study aid disclosure, Biblica copyright attribution, and strict prohibitions on divine/pastoral impersonation, large verbatim text dumps, and voice cloning or audio transcription.
   - **NKJV, NLT, and ESV:** Remain `aiTextAllowed: false`. `geminiGateway.js` sends only canonical `{ book, chapter }` metadata (never Scripture text or version code), and `OnDeviceAiAssistant.generateGroundedReflection` skips copyrighted passage grounding.
5. **Attribution, Hyperlinks & Branding:**
   - Display the exact publisher copyright/trademark notice from API metadata on chapter views, AI study summary footers (when `NIV` is active), and in Settings/About.
   - Off-reader surfaces delivering licensed Scripture (including daily Verse of the Day push notifications when a device selects a licensed translation) must also be reviewed for publisher translation/copyright attribution compliance (see [docs/COMPLIANCE_LEDGER.md](COMPLIANCE_LEDGER.md)).
   - On the Starter Plan, include a visible citation and clickable hyperlink to `https://api.bible` inside the application UI, plus any required publisher link.
   - Do not use publisher, American Bible Society, or API.Bible logos without prior written consent.
6. **Ministry Consistency:** Present all Scripture in accordance with Christian moral integrity and the Statement of Orthodoxy agreed during API.Bible onboarding.

## 3. Official Reference Links
- [API.Bible Reference](https://api.bible/api-reference#description/introduction)
- [API.Bible Getting Started](https://api.bible/getting-started)
- [API.Bible Official SDKs](https://github.com/americanbible/api-bible-sdks)
