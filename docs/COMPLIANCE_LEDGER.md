# BibleBible Compliance Learning Ledger

Public engineering ledger of licensing, AI non-training, privacy, and API.Bible compliance guardrails verified for BibleBible. Keep private credentials, billing account numbers, and confidential licensor clauses out of this public repository (those remain in the private backend repository only).

## 1. Permanent Compliance Invariants

1. **Paid Non-Training Gemini API Tier Only:**
   - Cloud AI requests (`generativelanguage.googleapis.com`) must use a server-side `GEMINI_API_KEY` owned by a Google Cloud project with active Cloud Billing (`billingEnabled: true`) so traffic operates under Gemini API **Paid Services** terms (Google does not use prompts, system instructions, or responses to train or improve models).
   - Never use an unbilled Google AI Studio free-tier key for backend inference, local testing with licensed passages, or CI. Never enable search-grounding tools or log raw prompts or licensed verses.
2. **Per-Translation AI Isolation (`aiTextAllowed`):**
   - **`NIV` (`aiTextAllowed: true`, effective December 17, 2026 under Biblica Content License v2.0 & [Biblica's Publisher AI Policy](https://www.biblica.com/publisher-ai-policy/)):** Bounded chapter text grounding permitted strictly for non-commercial study summaries (`geminiGateway.js`, runtime kill switch `GEMINI_VERSE_GROUNDING_ENABLED=false`) and on-device reflections (`OnDeviceAiAssistant.generateGroundedReflection`), with explicit AI study aid disclosure (`"AI-generated study aid. Verify against Scripture."`), Biblica copyright attribution, no divine/pastoral persona impersonation, no derivative translations or large verbatim blocks, and no AI voice cloning or audio transcription.
   - **`NKJV`, `NLT`, `ESV` (`aiTextAllowed: false`):** Strictly canonical `{ book, chapter }` metadata only (`CANONICAL` cache key in `geminiGateway.js`; no version code or Scripture text sent) and skip on-device passage grounding (`BibleState.isActiveVersionAiTextAllowed() == false`).
   - **Public-domain editions (`KJV`, `BSB`, `WEB`, `BBE`, `RV1909`, `SVD`):** `aiTextAllowed: true`.
3. **API.Bible Starter & Non-Commercial Guardrails:**
   - Strictly non-commercial app posture (zero ads, zero IAP, zero paid subscriptions or paywalls).
   - Zero-Secret BFF proxy (`API_BIBLE_KEY` only in Cloud Secret Manager / Cloud Run; short-lived HMAC `sessionToken` + Play Integrity / App Attest via `REQUIRE_TOKEN_FOR_LICENSED_BIBLE=true`).
   - Preserve footnotes (`include-notes=true`), avoid altering Scripture text, never convert copyrighted text to TTS audio, enforce 14-day refresh / 30-day hard `expires_at` SQLite purge (`450`-verse LRU cap per licensed version), and display publisher copyright notices plus a clickable `https://api.bible` link.
4. **Legal & Copy Synchronization:**
   - `PrivacyPolicy.md`, `TermsOfService.md`, and `ContactUs.md` must match `backend/src/legalDocuments.js` (`renderLegalMarkdown`) 100% with zero em-dashes, en-dashes, or double hyphens.
   - Never deploy Cloud Run updates with `--set-env-vars` (which wipes existing secrets); always use `--update-env-vars`.

## 2. Dated Audit & Learning Log

### `2026-12-06` | Release 3.2 Licensed Versions BFF Baseline (ADR 0005)
- **What shipped:** Added session-authenticated API.Bible proxy for `NIV` (text + *The Listener's Bible* audio) and `NKJV` (text), SQLite `expires_at` 14d/30d cache policy (`13.sqm`), footnotes panel, clickable `https://api.bible` + publisher attribution links, and initial `aiTextAllowed: false` isolation across all licensed translations.
- **Key lesson:** Enforce `REQUIRE_TOKEN_FOR_LICENSED_BIBLE=true` and shared Cloud Run caching so licensed Starter quotas stay protected without forcing reader logins.

### `2026-12-17` | Biblica Content License v2.0 (`NIV` Grounding) & Paid Gemini Tier Audit
- **What changed:** Enabled `NIV` `aiTextAllowed: true` with bounded passage grounding (`GEMINI_VERSE_GROUNDING_ENABLED` kill switch), Biblica Policy `systemInstruction`, on-device reflection policy alignment, `GeminiSummary` AI study disclosure + Biblica copyright footer, and legal policy updates.
- **GCP Billing & Key Ownership Audit:** Verified `biblebible-api` (`gen-lang-client-0150678391`, `us-central1`) mounts `BIBLEBIBLE_GEMINI_API_KEY:latest` from Secret Manager, confirmed in memory without printing secret values that it matches an API key owned by `gen-lang-client-0150678391` restricted to `generativelanguage.googleapis.com`, and verified `billingEnabled: true` on `gen-lang-client-0150678391`. Confirmed `Paid Services` non-training terms apply.
- **Key lessons:**
  1. Always verify both Secret Manager key ownership and `gcloud billing projects describe <PROJECT_ID>` (`billingEnabled: true`) whenever rotating `BIBLEBIBLE_GEMINI_API_KEY` rather than relying on secret labels or timestamps alone.
  2. Audit off-reader Scripture surfaces too: daily Verse of the Day push notifications for `NIV`-registered devices currently omit translation/publisher copyright attribution in the push payload text (tracked below).

## 3. Release & Deploy Compliance Checklist

- [ ] Run `./gradlew :composeApp:desktopTest :composeApp:testAndroidHostTest --console=plain --max-workers=2`
- [ ] Run `cd backend && npm test` (includes `test/api-bible.test.js` and `test/legal-documents.test.js`)
- [ ] Run `python3 tools/verify_no_client_secrets.py` (0 leaks)
- [ ] Verify any rotated `BIBLEBIBLE_GEMINI_API_KEY` belongs to a `billingEnabled: true` GCP project (`Paid Services`, non-training)
- [ ] Deploy backend with `--update-env-vars` (never `--set-env-vars`) and keep `GEMINI_VERSE_GROUNDING_ENABLED=false` ready as a runtime kill switch

## 4. Tracked Open Compliance Items

- Review full custom terms at `https://api.bible/terms-and-conditions#custom_terms` while logged into API.Bible.
- Evaluate adding `NIV` translation code / Biblica copyright attribution to `notificationService.js` VOTD push payloads when a registered device uses a licensed translation.
- Merge `feature/3.2-biblica-niv-ai-grounding` PR into `release/3.2` after the off-hours push/PR flush.
