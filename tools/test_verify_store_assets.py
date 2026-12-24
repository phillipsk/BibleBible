"""Unit tests for tools/verify_store_assets.py (stdlib only)."""

from __future__ import annotations

import struct
import sys
import tempfile
import unittest
import zlib
from pathlib import Path

TOOLS_DIR = Path(__file__).resolve().parent
if str(TOOLS_DIR) not in sys.path:
    sys.path.insert(0, str(TOOLS_DIR))

import verify_store_assets as gate  # noqa: E402


def _make_png(width: int, height: int, color_type: int = 2) -> bytes:
    """Create a valid minimal PNG with the requested dimensions and color type."""
    def chunk(ctype: bytes, payload: bytes) -> bytes:
        crc = zlib.crc32(ctype + payload) & 0xFFFFFFFF
        return struct.pack(">I", len(payload)) + ctype + payload + struct.pack(">I", crc)

    ihdr = struct.pack(">IIBBBBB", width, height, 8, color_type, 0, 0, 0)
    raw = b"\x00" * (1)  # minimal compressed stream placeholder; IHDR carries size/type
    idat = zlib.compress(raw)
    return gate.PNG_SIGNATURE + chunk(b"IHDR", ihdr) + chunk(b"IDAT", idat) + chunk(b"IEND", b"")


def _build_valid_fixture(root: Path) -> None:
    ios_icon = root / "iosApp/iosApp/Assets.xcassets/AppIcon.appiconset/BibleBible_ico_iv.png"
    ios_icon.parent.mkdir(parents=True, exist_ok=True)
    ios_icon.write_bytes(_make_png(1024, 1024, color_type=2))

    play_icon = root / "composeApp/src/androidMain/ic_launcher-playstore.png"
    play_icon.parent.mkdir(parents=True, exist_ok=True)
    play_icon.write_bytes(_make_png(512, 512, color_type=6))

    shared_icon = root / "composeApp/src/commonMain/composeResources/drawable/BibleBible_ico_iv.png"
    shared_icon.parent.mkdir(parents=True, exist_ok=True)
    shared_icon.write_bytes(_make_png(1024, 1024, color_type=6))

    bg_xml = root / "composeApp/src/androidMain/res/drawable/ic_launcher_background.xml"
    bg_xml.parent.mkdir(parents=True, exist_ok=True)
    bg_xml.write_text(
        '<vector xmlns:android="http://schemas.android.com/apk/res/android" '
        'android:width="108dp" android:height="108dp" '
        'android:viewportWidth="108" android:viewportHeight="108">'
        '<path android:fillColor="#062235" android:pathData="M0,0h108v108h-108z"/></vector>',
        encoding="utf-8",
    )

    fg_xml = root / "composeApp/src/androidMain/res/drawable-v24/ic_launcher_foreground.xml"
    fg_xml.parent.mkdir(parents=True, exist_ok=True)
    fg_xml.write_text(
        '<vector xmlns:android="http://schemas.android.com/apk/res/android" '
        'android:width="108dp" android:height="108dp" '
        'android:viewportWidth="108" android:viewportHeight="108">'
        '<path android:fillColor="#FFFFFF" android:pathData="M 30,30 L 78,30 L 78,78 L 30,78 Z"/></vector>',
        encoding="utf-8",
    )

    anydpi = root / "composeApp/src/androidMain/res/mipmap-anydpi-v26"
    anydpi.mkdir(parents=True, exist_ok=True)
    for fname in ("ic_launcher.xml", "ic_launcher_round.xml"):
        (anydpi / fname).write_text("<adaptive-icon/>", encoding="utf-8")

    for density in gate.MIPMAP_DENSITIES:
        d = root / "composeApp/src/androidMain/res" / density
        d.mkdir(parents=True, exist_ok=True)
        for fname in gate.MIPMAP_FILES:
            (d / fname).write_bytes(b"RIFF0000WEBP")

    desktop = root / "desktopApp/desktop-icons"
    desktop.mkdir(parents=True, exist_ok=True)
    for ext in ("icns", "ico", "png"):
        (desktop / f"BibleBible_ico_iv_rounded.{ext}").write_bytes(b"ICONDATA")

    previews = root / "previews"
    previews.mkdir(parents=True, exist_ok=True)
    (previews / "home-mobile.png").write_bytes(_make_png(1080, 2340, color_type=2))


class VerifyStoreAssetsTest(unittest.TestCase):
    def test_valid_fixture_passes(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            _build_valid_fixture(root)
            checks, errors = gate.verify_repo_assets(root)
            self.assertGreaterEqual(checks, 8)
            self.assertEqual(errors, [])

    def test_ios_icon_alpha_channel_fails(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            _build_valid_fixture(root)
            ios_icon = root / "iosApp/iosApp/Assets.xcassets/AppIcon.appiconset/BibleBible_ico_iv.png"
            ios_icon.write_bytes(_make_png(1024, 1024, color_type=6))
            _, errors = gate.verify_repo_assets(root)
            self.assertTrue(any("alpha channel" in e for e in errors), errors)

    def test_android_bugdroid_green_residue_fails(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            _build_valid_fixture(root)
            bg_xml = root / "composeApp/src/androidMain/res/drawable/ic_launcher_background.xml"
            bg_xml.write_text(bg_xml.read_text(encoding="utf-8").replace("#062235", "#3DDC84"), encoding="utf-8")
            _, errors = gate.verify_repo_assets(root)
            self.assertTrue(any("#3DDC84" in e for e in errors), errors)

    def test_foreground_safe_zone_violation_fails(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            _build_valid_fixture(root)
            fg_xml = root / "composeApp/src/androidMain/res/drawable-v24/ic_launcher_foreground.xml"
            fg_xml.write_text(
                fg_xml.read_text(encoding="utf-8").replace("M 30,30", "M 10,30"),
                encoding="utf-8",
            )
            _, errors = gate.verify_repo_assets(root)
            self.assertTrue(any("safe zone" in e for e in errors), errors)

    def test_low_resolution_preview_capture_fails(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            _build_valid_fixture(root)
            (root / "previews/home-mobile.png").write_bytes(_make_png(412, 768, color_type=2))
            _, errors = gate.verify_repo_assets(root)
            self.assertTrue(any("low-resolution preview" in e for e in errors), errors)


if __name__ == "__main__":
    unittest.main()
