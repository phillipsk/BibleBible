# Release 4.0 Icon Rebrand & Cutover Guide

Mandatory start-here runbook for agents and contributors working on the `release/4.0` branch.

---

## 1. Branch Purpose & Starting Baseline

`release/4.0` preserves the navy and gold app icon suite introduced in commit `d3bf348` and intentionally deferred out of `release/3.2` so minor releases never ship split branding across app binaries, store listings, social profiles, and short-form video watermarks.

Preserved Release 4.0 icon assets on this branch:
- `iosApp/iosApp/Assets.xcassets/AppIcon.appiconset/BibleBible_ico_iv.png`
- `composeApp/src/commonMain/composeResources/drawable/BibleBible_ico_iv.png` (rendered in-app by `composeApp/src/commonMain/kotlin/ui/configs/home/HomeTitle.kt`)
- `composeApp/src/androidMain/res/` (`drawable/ic_launcher_background.xml`, `drawable-v24/ic_launcher_foreground.xml`, `mipmap-anydpi-v26/ic_launcher*.xml`, and 5-density `mipmap-{mdpi,hdpi,xhdpi,xxhdpi,xxxhdpi}/*.webp`)
- `desktopApp/desktop-icons/BibleBible_ico_iv_rounded.{icns,ico,png}`
- `previews/*.png`

---

## 2. Step 1: Sync Latest `release/3.2` or `main` Without Overwriting the 4.0 Icon

`release/3.2` includes commit `325fafb`, which rolled back the navy and gold icon to the legacy cyan and navy icon for the `3.2` release. When merging `release/3.2` (or `main`) into `release/4.0`:

1. Keep all Kotlin, SwiftUI, UI, test, build, and documentation updates from `release/3.2`.
2. Resolve any merge conflict on the icon paths listed in Section 1 in favor of `release/4.0` using ``git checkout --ours`` on those icon files so the navy and gold icon suite is preserved:
   ```bash
   git checkout --ours -- \
     iosApp/iosApp/Assets.xcassets/AppIcon.appiconset/BibleBible_ico_iv.png \
     composeApp/src/commonMain/composeResources/drawable/BibleBible_ico_iv.png \
     composeApp/src/androidMain/res/ \
     desktopApp/desktop-icons/
   ```
3. If `HomeScreen` or `HomeTitle` changed on `release/3.2`, re-capture `previews/home-mobile.png` and `previews/home-tablet.png` (at native `>= 1.0x` DPI) so `HomeTitle.kt` displays the Release 4.0 icon alongside the latest Home UI.

---

## 3. Step 2: Binary Icon & Version Pre-Flight Checks

Before building or rendering store media on `release/4.0`:

1. **iOS AppIcon Alpha & Size:** Confirm `iosApp/iosApp/Assets.xcassets/AppIcon.appiconset/BibleBible_ico_iv.png` is `1024x1024` opaque RGB with `hasAlpha: no`:
   ```bash
   sips -g pixelWidth -g pixelHeight -g hasAlpha \
     iosApp/iosApp/Assets.xcassets/AppIcon.appiconset/BibleBible_ico_iv.png
   ```
2. **Android Adaptive Icon Geometry & Cleanliness:**
   - Verify all essential emblem geometry fits inside the central `66%` safe circle (`22..86` on a `108dp x 108dp` viewport).
   - Confirm zero `#3DDC84` stock template residue exists in `composeApp/src/androidMain/res/`:
     ```bash
     grep -rn -i "#3ddc84" composeApp/src/androidMain/res/
     ```
   - Verify `mipmap-anydpi-v26/ic_launcher*.xml` and all 5-density `mipmap-*/*.webp` layers align cleanly without double-clipping.
3. **In-App Header Pairing:** Inspect `composeApp/src/commonMain/kotlin/ui/configs/home/HomeTitle.kt` on physical Android and iOS Debug builds to verify crisp shape clipping and contrast against the Home top bar.
4. **Major Version & Build Number Bump:** Update `versionName` (`"4.0"`) and increment `versionCode` in `androidApp/build.gradle.kts`, and update `MARKETING_VERSION` and `CURRENT_PROJECT_VERSION` in `iosApp/BibleBible.xcodeproj/project.pbxproj`.

---

## 4. Step 3: Mandatory 5-Surface Icon Rebrand Blast-Radius Cutover

Complete all five surfaces together so no live channel shows a mismatched legacy icon alongside the Release 4.0 mark:

1. **App Binaries, `HomeTitle.kt` & Repo Previews:** iOS `AppIcon.appiconset`, Android adaptive XMLs and 5-density WebPs, shared `composeResources/drawable/BibleBible_ico_iv.png`, desktop icons (`.icns`, `.ico`, `.png`), and `previews/*.png`.
2. **Store Listings & App Previews:** Google Play `512x512` icon, `1024x500` Feature Graphic, 6x phone/7-in/10-in Play screenshots, Apple App Store screenshots (`APP_IPHONE_69`, `APP_IPHONE_67`, `APP_IPHONE_61`, `APP_IPAD_PRO_3GEN_129`), and Apple App Previews (`886x1920` and `1600x1200`).
3. **YouTube Promo Trailer & Custom `16:9` Thumbnail:** Re-render the `1920x1080` promo MP4 and full-bleed `1920x1080` (`< 2 MB` JPG) thumbnail with the 4.0 icon, and update the YouTube video linked in Google Play Console so Play never falls back to `480x360` letterboxed thumbnails.
4. **Social Profiles & Web Surfaces:** Update YouTube, Instagram, TikTok, and Facebook avatars and channel banners plus web landing page icons and Open Graph cards.
5. **Short-Form Video Watermarks & End Cards:** Audit and re-render all active social video exports and mobile `/v1/shorts` clips that embed `BibleBible_ico_iv.png` in corner badges and end cards before promoting Release 4.0 live.

---

## 5. Step 4: Formal Store-Asset Pass Gate

Every Release 4.0 store asset package must pass the rubric in [docs/STORE_ASSET_RUBRIC_4_0.md](STORE_ASSET_RUBRIC_4_0.md) before any upload:
- **Required Score:** `>= 90/100` with **`0` Hard Fail Gates**.
- **Anti-Blur & Fidelity:** True source-to-target scale `>= 1.0x` (target `>= 1.1x` native `3x` UI captures), real `1080p` video frames (zero CSS-gradient placeholders), and full-resolution Play `=s0` API verification.
- **Accessibility & Legibility:** WCAG 2.1 AA contrast (`>= 4.5:1` body, `>= 3.0:1` large text and icon graphics) and `300px` mobile store-card legibility (`<= 2` lines, `4-6` words, `< 1.5s` read time).
- **Visual QA Artifact:** Review all refreshed icons, screenshots, and extracted video frames in a self-contained inline base64 HTML comparison report before store upload.

---

## 6. Step 5: Build Verification, Testing & Managed/Manual Submission

1. Run full local verification:
   ```bash
   python3 tools/verify_no_client_secrets.py
   ./gradlew :composeApp:desktopTest :composeApp:testAndroidHostTest :composeApp:compileKotlinIosArm64 :androidApp:assembleDebug --console=plain --max-workers=2
   ```
2. Publish test builds first via [docs/mobile-test-release.md](mobile-test-release.md) and `.github/workflows/mobile-test-release.yml` (Google Play Internal Testing and Apple TestFlight).
3. Smoke-test Debug/Internal/TestFlight builds on physical Android and iOS devices.
4. Submit for production review with **Google Play Managed Publishing** enabled and **App Store Connect Manual Release** (`releaseType = MANUAL`) selected so approved builds wait for coordinated go-live across all five rebrand surfaces.
