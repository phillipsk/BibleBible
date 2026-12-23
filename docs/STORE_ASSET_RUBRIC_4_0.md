# Release 4.0 Store Asset & Icon Grading Rubric

Canonical quality standards, platform specifications, and Release 4.0 rebrand verification criteria for BibleBible app icons, store screenshots, Google Play Feature Graphics, promotional trailers, and Apple App Previews.

---

## 1. Grounding Standards

This rubric combines four objective industry and engineering baselines:

1. **Apple Human Interface Guidelines (HIG):** App Icons (single bold focal silhouette, zero baked corner masks, opaque `1024x1024` RGB without transparency) and App Store Product Pages (authentic current-release UI, scannable benefit headlines, no misleading device chrome).
2. **Google Play Store Asset Specifications & Android Adaptive Icon Guidelines:** Exact raster dimensions for icons, Feature Graphics, phone/tablet screenshots, `16:9` promo hero thumbnails, and `108dp x 108dp` Adaptive Icons with all essential mark geometry inside the central `66%` safe circle (`22..86` on a `108dp` viewport).
3. **WCAG 2.1 Level AA Contrast & `300px` Store-Card Legibility:**
   - **Normal/body text (`< 18pt` / `< 24px` regular, or `< 14pt` / `< 18.67px` bold):** relative luminance contrast ratio `>= 4.5:1`.
   - **Large text (`>= 18pt` / `24px` regular, or `>= 14pt` / `18.67px` bold) & non-text icon/UI graphics:** contrast ratio `>= 3.0:1` against adjacent backgrounds.
   - **`300px` Mobile Store-Card Legibility:** When downscaled to `300px` width (matching mobile search and store carousel cards), each screenshot headline must remain readable in under `1.5s`, fit cleanly in `<= 2` lines (`4` to `6` words), and maintain headline cap-height `>= 10px` at `300px` card width.
4. **True Source-to-Target DPR & Inner-Crop Fidelity (Anti-Blur Standard):**
   - Require `min(sourceWidth / frameInnerWidth, sourceHeight / frameInnerHeight) >= 1.0x` (target `>= 1.1x` using native `3x` UI captures). Never upscale `412x768` captures or `420x782` walkthrough videos.
   - **Why Naive Single-Pixel Laplacian Variance Misleads:** Raw single-pixel Laplacian variance scores aliased `1x` low-resolution UI captures higher than smooth anti-aliased `3x` native renders because sharp `1x` stair-step pixel transitions inflate second-derivative variance. Quality audits must measure **effective source-to-target scale ratio (`>= 1.0x`)** and **inner-device-crop sharpness** separately from outer marketing headlines, plus full-resolution Play `=s0` downloads.

---

## 2. Verified Store Asset Specifications

| Surface / Asset | Required Dimensions | Technical & Visual Rules |
| :--- | :--- | :--- |
| **iOS AppIcon** | `1024x1024` PNG | Opaque RGB only (`hasAlpha: no` verified via `sips -g hasAlpha`). Square canvas; iOS applies the superellipse mask. |
| **Android Adaptive Icon** | `108dp x 108dp` | Keep critical emblem geometry inside the central `66%` safe circle (`22..86` on a `108dp` viewport). Zero `#3DDC84` Android Studio green bugdroid residue in `ic_launcher_background.xml` or `ic_launcher_foreground.xml`. Align `mipmap-anydpi-v26` XMLs and all 5-density `mipmap-*/*.webp` assets without double-clipping. |
| **Google Play Store Icon** | `512x512` PNG | Full-bleed square; Google Play applies its dynamic rounded mask. |
| **Google Play Feature Graphic** | `1024x500` PNG / JPEG | Opaque, full-bleed landscape; keep headline, badge, and focal UI well clear of edge crops. |
| **Google Play Screenshots (6 each)** | Phone `1080x2160`, 7-in `1600x2280`, 10-in `2048x1536` | Native `>= 1.0x` inner UI captures; inspect live Play API `lh3.googleusercontent.com` URLs using `=s0` full-resolution suffix. |
| **Apple App Store Screenshots (6 each)** | `APP_IPHONE_69` (`1320x2868`), `APP_IPHONE_67` (`1290x2796`), `APP_IPHONE_61` (`1206x2622`), `APP_IPAD_PRO_3GEN_129` (`2732x2048`) | Opaque PNG or JPEG; native `>= 1.0x` UI screens matching current release features. |
| **Apple App Previews** | iPhone `886x1920`, iPad `1600x1200` | `15s` to `30s` duration, `H.264` High Profile (`yuv420p`), `30 fps`, `48 kHz` stereo `AAC` audio (2 channels), poster frame set at `>= 0.5s` (never black `0.0s`). |
| **YouTube Promo Trailer & Thumbnail** | `1920x1080` (`16:9`) | Upload a custom full-bleed `1920x1080` (`16:9`) thumbnail (`JPG < 2 MB` + `PNG` master) alongside the `1920x1080` MP4 so Google Play never falls back to YouTube's `480x360` `4:3` black-letterboxed `hqdefault.jpg`. |
| **Biblical Words / Shorts Visuals** | Real `1080p` video frames | Zero CSS-gradient or flat placeholder backgrounds; always extract real `1080p` rendered B-roll frames. |

---

## 3. Release 4.0 Weighted Grading Rubric (100 Points)

**Release Gate:**
- **90 to 100 points + 0 Hard Fail Gates:** **PASS** (approved for Managed Publishing / Manual Release).
- **80 to 89 points (0 Hard Fail Gates):** **REVISE** (fix deductions before store submission).
- **Below 80 points OR any Hard Fail Gate:** **REJECT** (blocked from release).

| Dimension | Weight | Target Standard (`18-20` pts) | Common Deductions |
| :--- | :--- | :--- | :--- |
| **1. Platform Spec & Encoding Compliance** | **20 pts** | Exact pixel sizes across all Play & App Store sets, opaque iOS icon (`hasAlpha: no`), valid App Preview codecs (`H.264`, `48 kHz` stereo AAC, `15s-30s`, `>= 0.5s` poster), and `1920x1080` `16:9` promo thumb (`< 2 MB`). | Minor bitrate/profile mismatch, oversized thumbnail, missing optional locale/tier, or tight Feature Graphic margins. |
| **2. True Resolution & Anti-Blur Fidelity** | **20 pts** | Effective source-to-target scale ratio `>= 1.1x` on every framed screen; zero upscaled `412x768` or `420x782` captures; crisp inner-crop UI text; verified via Play `=s0` downloads. | Scale ratio between `1.0x` and `1.09x`, minor JPEG compression artifacts in inner UI crop, or soft secondary badges. |
| **3. WCAG 2.1 AA & `300px` Legibility** | **20 pts** | `>= 4.5:1` body contrast and `>= 3.0:1` large headline/icon contrast; `<= 2` lines (`4-6` words) per headline; cap-height `>= 10px` at `300px` store-card width; readable in `< 1.5s`. | Verbose `3+` line captions, subtext below `4.5:1`, or crowded badge layouts at `300px` width. |
| **4. Icon Craft & Multi-Scale Recognizability** | **20 pts** | Distinct, uncluttered emblem readable at `26px` video watermark, `48dp` Android launcher, `112px` end card, and `1024px` App Store card; centered in Android `66%` (`22..86`) safe zone; balanced pairing with `HomeTitle.kt`. | Fine details collapsing below `48px`, awkward cropping under OEM squircle/circle masks, or weak figure-ground contrast on dark/light store themes. |
| **5. Cross-Channel Brand Cohesion & Truthfulness** | **20 pts** | Single unified icon across app binaries, `HomeTitle`, repository `previews/`, store listings, social avatars/banners, and short-form video watermarks/end cards; real Veo B-roll frames; accurate current-version UI screens. | Minor palette inconsistency between Feature Graphic and App Store screenshots, or stale secondary marketing blurb. |

---

## 4. Hard Fail Gates (Automatic Reject)

Any single gate failure triggers an automatic **REJECT** regardless of numeric score:

1. **Upscaled UI Capture:** Any screenshot or preview frame where `sourceWidth < frameInnerWidth` or `sourceHeight < frameInnerHeight` (including `412x768` PNGs or `420x782` videos).
2. **iOS Icon Alpha Channel:** `1024x1024` iOS AppIcon reports `hasAlpha: yes`.
3. **Android `#3DDC84` Residue or Safe-Zone Clipping:** Stock `#3DDC84` green bugdroid colors present in `ic_launcher_background.xml` or `ic_launcher_foreground.xml`, or critical emblem paths extending outside the `66%` (`22..86` on `108dp`) safe circle.
4. **Placeholder Video Graphics:** Flat CSS gradient or synthetic card used in place of real `1080p` Biblical Words / Shorts video frames.
5. **Letterboxed YouTube Promo Hero:** Linking a YouTube promo video in Play Console without a verified `16:9` (`1920x1080`, `< 2 MB`) custom thumbnail.
6. **App Preview Spec Violation:** Video duration outside `15s-30s`, mono or non-`48 kHz` AAC audio, non-`H.264` stream, or black `0.0s` poster frame.
7. **Split-Icon Release:** Mixing two different icons across app binaries, store listings, social profiles, or video watermarks/end cards within one release.

---

## 5. Icon Rebrand Blast-Radius Checklist

Never swap the app icon partially inside a minor release (`release/3.x`). Breaking icon rebrands belong on a dedicated major release branch (`release/4.0`) and require synchronized updates across all five surfaces:

- [ ] **App Binaries & In-App UI:** `iosApp` `AppIcon.appiconset` (`1024x1024`, `hasAlpha: no`), shared `composeResources/drawable/BibleBible_ico_iv.png` (rendered in `HomeTitle.kt`), Android adaptive XMLs and 5-density `mipmap-*/*.webp` resources, desktop icons (`.icns`, `.ico`, `.png`), and repository `previews/*.png`.
- [ ] **Store Listings & Promo Media:** Google Play `512x512` icon, `1024x500` Feature Graphic, all Play and App Store screenshot sets showing `HomeTitle`, `1920x1080` YouTube promo trailer and `16:9` custom thumbnail, and Apple App Previews.
- [ ] **Social Profiles & Web Landing Pages:** YouTube, Instagram, TikTok, and Facebook profile avatars/banners plus web landing page icons and Open Graph cards.
- [ ] **Short-Form Video Watermarks & End Cards:** Audit and re-render all active social video exports and mobile `/v1/shorts` clips that embed `BibleBible_ico_iv.png` in corner watermarks and end cards.
- [ ] **Visual QA Verification:** Verify all refreshed assets in a standalone inline-base64 HTML comparison artifact before Managed Publishing or Manual Release submission.
