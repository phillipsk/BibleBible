# Mobile test releases

The `Mobile test release` GitHub Actions workflow builds signed releases and
publishes them to Google Play internal testing and Apple TestFlight. A
`test-release-*` tag runs both jobs. A `testflight-release-*` tag runs only the
iOS job, and a `play-release-*` tag runs only Android. Platform-specific tags
allow retries without reusing a build number in the other store. A manual
workflow run can publish `both`, `android`, or `ios`. Every release run is
gated behind the cloud test suite (`build.yml` runs `desktop-and-android`
and/or `ios-simulator` matching the target platform before signing and
uploading to Google Play internal testing or Apple TestFlight).

## One-time repository setup

Release credentials belong in **Settings > Secrets and variables > Actions >
Repository secrets**. They are not GitHub Codespaces secrets, environment
secrets, or local shell values. The workflow requires these names:

- `ANDROID_UPLOAD_KEYSTORE_BASE64`
- `ANDROID_UPLOAD_STORE_PASSWORD`
- `ANDROID_UPLOAD_KEY_ALIAS`
- `ANDROID_UPLOAD_KEY_PASSWORD`
- `GOOGLE_PLAY_SERVICE_ACCOUNT_JSON`
- `IOS_DISTRIBUTION_CERTIFICATE_BASE64`
- `IOS_DISTRIBUTION_CERTIFICATE_PASSWORD`
- `ASC_PRIVATE_KEY`
- `ASC_KEY_ID`
- `ASC_ISSUER_ID`
- `GEMINI_API_KEY`
- `IQ_BIBLE_API_KEY`
- `API_BIBLE_KEY`

The repository includes the public App Store provisioning profile used for
manual distribution signing. Use an **Admin** role App Store Connect API key
for all App Store Connect automation: TestFlight uploads, provisioning profile
renewal, creating App Store versions, configuring manual release, and
submitting for App Review. A Developer-only key can upload builds to TestFlight
but returns `403 Forbidden` on profile creation and App Store version/review
submission. Releases display a warning when the profile has fewer than 30 days
remaining, but continue until Apple considers the profile expired.

Maintainers with GitHub CLI repository-secret permission can install all of
them without exposing values in command arguments or logs:

```bash
python3 tools/configure_mobile_release_secrets.py \
  --signing-dir /secure/path/BibleBible-Cloud-Signing \
  --google-service-account /secure/path/google-play-service-account.json
```

The caller must be authenticated with `gh` and have repository `Secrets: read
and write` permission. The script reads application API keys from
`GEMINI_API_KEY`, `IQ_BIBLE_API_KEY`, and `API_BIBLE_KEY` in its environment.
Google Play authentication uses the service account's signed JWT OAuth flow,
so it does not depend on the optional IAM Service Account Credentials API.

## Publishing

Update Android `versionCode` and iOS `CURRENT_PROJECT_VERSION` before every
new build; both stores reject reused build numbers. Update `versionName` and
`MARKETING_VERSION` for a public version change. Push a unique tag from the
release commit:

```bash
git tag test-release-<version>-<build>
git push origin test-release-<version>-<build>
```

For an iOS-only retry or release:

```bash
git tag testflight-release-<version>-<build>
git push origin testflight-release-<version>-<build>
```

For an Android-only release:

```bash
git tag play-release-<version>-<build>
git push origin play-release-<version>-<build>
```

GitHub's macOS runner archives the iOS app with App Store Connect API-key
authentication and uploads the exported archive to TestFlight. Apple then
processes the build before it appears for internal testers.

The delivery workflow currently lives in the stacked delivery PR. Merge the
stack in order—platform/reading-state base, UI modernization, then mobile
delivery—so the workflow is available from the repository's default branch.

## Android internal testers

Tester membership is managed in Google Play Console under **Testing > Internal
testing > Testers**. Add the Google account used by the Android device to an
email list or Google Group, save the track, and open the displayed opt-in link
while signed into that account. After opting in, install or update BibleBible
from Google Play. The Android Publisher API used by this workflow publishes
bundles and track releases but does not administer tester email lists.

## Store Asset & Release 4.0 Formal Pass Gate

Before uploading store assets or submitting a release for Google Play Managed
Publishing or App Store Connect Manual Release review, verify all icons,
screenshots, Feature Graphics, promotional trailers, and Apple App Previews
against [docs/STORE_ASSET_RUBRIC_4_0.md](STORE_ASSET_RUBRIC_4_0.md).

- **Mandatory Pass Gate:** Assets must score `>= 90/100` with `0` Hard Fail
  Gates (including `>= 1.0x` true source-to-target scale ratio, `hasAlpha: no`
  on the iOS `1024x1024` icon, Android `66%` adaptive safe circle with zero
  `#3DDC84` residue, real `1080p` video frames, `16:9` custom YouTube promo
  thumbnail, compliant App Previews, and WCAG 2.1 AA / `300px` store-card
  legibility).
- **Major-Release Icon Cutover (`release/4.0`):** Complete the 5-surface icon
  rebrand blast-radius audit in `docs/STORE_ASSET_RUBRIC_4_0.md` (app binaries
  and `HomeTitle.kt`, store listings, social profiles/web pages, short-form
  video watermarks/end cards, and visual QA review) before shipping a new brand
  icon.

## Release Branch Hold Policy (`release/* -> main`)

- **Feature PRs (`feature/<release>-* -> release/<x.y>`):** Merge feature and
  bugfix PRs into their active target release branch (`release/3.2`,
  `release/3.3`, etc.) as work is verified.
- **Release PRs (`release/<x.y> -> main`):** Keep `release/<x.y> -> main` PRs
  **OPEN as Draft / HELD** until that release is approved and shipped to
  production stores (Google Play and App Store Connect). Never merge
  `release/* -> main` during a general PR cleanup unless the release is
  explicitly confirmed live.
- **Main Branch Protection:** `main` is protected by a GitHub Ruleset that
  blocks direct pushes, force-pushes, and branch deletion, requires a Pull
  Request with approval, and requires `desktop-and-android` and `ios-simulator`
  CI checks (`build.yml`).
