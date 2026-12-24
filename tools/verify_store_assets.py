#!/usr/bin/env python3
"""Deterministic Store Asset & Release Gate CLI for BibleBible.

Checks objective Hard Fail Gates from docs/STORE_ASSET_RUBRIC_4_0.md using
Python stdlib only (plus optional ffprobe for --app-preview). Works identically
on macOS and Ubuntu Linux CI.
"""

from __future__ import annotations

import argparse
import json
import re
import struct
import subprocess
import sys
from pathlib import Path
from typing import List, Optional, Tuple

PNG_SIGNATURE = b"\x89PNG\r\n\x1a\n"
MIPMAP_DENSITIES = ("mipmap-mdpi", "mipmap-hdpi", "mipmap-xhdpi", "mipmap-xxhdpi", "mipmap-xxxhdpi")
MIPMAP_FILES = ("ic_launcher.webp", "ic_launcher_round.webp", "ic_launcher_foreground.webp")
SAFE_ZONE_MIN = 22.0
SAFE_ZONE_MAX = 86.0
BUGDROID_GREEN = "#3ddc84"
MAX_PROMO_THUMB_BYTES = 2 * 1024 * 1024  # 2 MB


def read_png_info(path: Path) -> Tuple[int, int, bool]:
    """Return (width, height, has_alpha) parsed directly from PNG IHDR and tRNS chunks."""
    data = path.read_bytes()
    if len(data) < 24 or data[:8] != PNG_SIGNATURE:
        raise ValueError(f"{path}: not a valid PNG file")

    pos = 8
    width: Optional[int] = None
    height: Optional[int] = None
    color_type: Optional[int] = None
    has_trns = False

    while pos + 8 <= len(data):
        length = struct.unpack(">I", data[pos : pos + 4])[0]
        chunk_type = data[pos + 4 : pos + 8]
        chunk_start = pos + 8
        chunk_end = chunk_start + length
        if chunk_end + 4 > len(data):
            break
        if chunk_type == b"IHDR":
            if length < 13:
                raise ValueError(f"{path}: truncated IHDR chunk")
            width, height, _bit_depth, color_type = struct.unpack(">IIBB", data[chunk_start : chunk_start + 10])
        elif chunk_type == b"tRNS":
            has_trns = True
        elif chunk_type == b"IEND":
            break
        pos = chunk_end + 4

    if width is None or height is None or color_type is None:
        raise ValueError(f"{path}: missing IHDR chunk")
    has_alpha = color_type in (4, 6) or has_trns
    return width, height, has_alpha


def read_jpeg_size(path: Path) -> Tuple[int, int]:
    """Return (width, height) parsed from JPEG SOF marker using stdlib only."""
    data = path.read_bytes()
    if len(data) < 4 or data[:2] != b"\xff\xd8":
        raise ValueError(f"{path}: not a valid JPEG file")
    pos = 2
    while pos + 9 < len(data):
        if data[pos] != 0xFF:
            pos += 1
            continue
        while pos < len(data) and data[pos] == 0xFF:
            pos += 1
        if pos >= len(data):
            break
        marker = data[pos]
        pos += 1
        if marker in (0xD8, 0xD9, 0x01) or (0xD0 <= marker <= 0xD7):
            continue
        if pos + 2 > len(data):
            break
        seg_len = struct.unpack(">H", data[pos : pos + 2])[0]
        if marker in (0xC0, 0xC1, 0xC2, 0xC3, 0xC5, 0xC6, 0xC7, 0xC9, 0xCA, 0xCB, 0xCD, 0xCE, 0xCF):
            if pos + 7 > len(data):
                break
            height, width = struct.unpack(">HH", data[pos + 3 : pos + 7])
            return width, height
        pos += seg_len
    raise ValueError(f"{path}: could not determine JPEG dimensions")


def _extract_viewport(xml_text: str) -> Tuple[Optional[float], Optional[float]]:
    w_match = re.search(r'android:viewportWidth="([0-9.]+)"', xml_text)
    h_match = re.search(r'android:viewportHeight="([0-9.]+)"', xml_text)
    return (
        float(w_match.group(1)) if w_match else None,
        float(h_match.group(1)) if h_match else None,
    )


def _check_foreground_safe_zone(path: Path, xml_text: str) -> List[str]:
    errors: List[str] = []
    vw, vh = _extract_viewport(xml_text)
    if vw != 108.0 or vh != 108.0:
        errors.append(f"{path}: expected 108x108 viewport, got {vw}x{vh}")
        return errors

    token_re = re.compile(r"[MLQCSmlqcsZzHhVv]|-?(?:\d+\.?\d*|\.\d+)(?:[eE][+-]?\d+)?")
    pair_cmds = {"M", "L", "Q", "C", "S", "T"}
    for path_idx, path_data in enumerate(re.findall(r'android:pathData="([^"]+)"', xml_text), start=1):
        tokens = token_re.findall(path_data)
        cmd: Optional[str] = None
        i = 0
        while i < len(tokens):
            tok = tokens[i]
            if len(tok) == 1 and tok.isalpha():
                cmd = tok
                i += 1
                continue
            if cmd in pair_cmds and i + 1 < len(tokens):
                try:
                    x = float(tokens[i])
                    y = float(tokens[i + 1])
                except ValueError:
                    errors.append(f"{path} (path {path_idx}): invalid coordinate pair near {tok}")
                    break
                if not (SAFE_ZONE_MIN <= x <= SAFE_ZONE_MAX and SAFE_ZONE_MIN <= y <= SAFE_ZONE_MAX):
                    errors.append(
                        f"{path} (path {path_idx}): coordinate ({x}, {y}) outside 66% safe zone [{SAFE_ZONE_MIN:g}..{SAFE_ZONE_MAX:g}]"
                    )
                i += 2
            else:
                i += 1
    return errors


def verify_repo_assets(repo_root: Path) -> Tuple[int, List[str]]:
    """Run all deterministic repository icon, adaptive XML, and preview checks."""
    checks = 0
    errors: List[str] = []

    # 1. iOS AppIcon: 1024x1024 opaque RGB (no alpha)
    checks += 1
    ios_icon = repo_root / "iosApp/iosApp/Assets.xcassets/AppIcon.appiconset/BibleBible_ico_iv.png"
    if not ios_icon.is_file():
        errors.append(f"Missing iOS AppIcon: {ios_icon.relative_to(repo_root)}")
    else:
        try:
            w, h, has_alpha = read_png_info(ios_icon)
            if (w, h) != (1024, 1024):
                errors.append(f"iOS AppIcon must be 1024x1024, got {w}x{h}")
            if has_alpha:
                errors.append("Hard Fail: iOS AppIcon has an alpha channel (must be opaque RGB)")
        except ValueError as exc:
            errors.append(str(exc))

    # 2. Google Play Store Icon: 512x512
    checks += 1
    play_icon = repo_root / "composeApp/src/androidMain/ic_launcher-playstore.png"
    if not play_icon.is_file():
        errors.append(f"Missing Play Store icon: {play_icon.relative_to(repo_root)}")
    else:
        try:
            w, h, _ = read_png_info(play_icon)
            if (w, h) != (512, 512):
                errors.append(f"Play Store icon must be 512x512, got {w}x{h}")
        except ValueError as exc:
            errors.append(str(exc))

    # 3. Shared Compose icon: square >= 512x512
    checks += 1
    shared_icon = repo_root / "composeApp/src/commonMain/composeResources/drawable/BibleBible_ico_iv.png"
    if not shared_icon.is_file():
        errors.append(f"Missing shared Compose icon: {shared_icon.relative_to(repo_root)}")
    else:
        try:
            w, h, _ = read_png_info(shared_icon)
            if w != h or w < 512:
                errors.append(f"Shared Compose icon must be square and >= 512x512, got {w}x{h}")
        except ValueError as exc:
            errors.append(str(exc))

    # 4. Android adaptive XMLs (#3DDC84 check + viewport + safe zone + mipmaps)
    checks += 1
    xml_roots = [
        repo_root / "composeApp/src/androidMain/res",
        repo_root / "androidApp/src/main/res",
    ]
    for root in xml_roots:
        if not root.is_dir():
            continue
        for xml_path in sorted(root.rglob("ic_launcher*.xml")):
            text = xml_path.read_text(encoding="utf-8", errors="replace")
            if BUGDROID_GREEN in text.lower():
                errors.append(
                    f"Hard Fail: stock Android green residue ({BUGDROID_GREEN.upper()}) in {xml_path.relative_to(repo_root)}"
                )

    bg_xml = repo_root / "composeApp/src/androidMain/res/drawable/ic_launcher_background.xml"
    fg_xml = repo_root / "composeApp/src/androidMain/res/drawable-v24/ic_launcher_foreground.xml"
    checks += 1
    if not bg_xml.is_file():
        errors.append(f"Missing adaptive background XML: {bg_xml.relative_to(repo_root)}")
    else:
        vw, vh = _extract_viewport(bg_xml.read_text(encoding="utf-8"))
        if vw != 108.0 or vh != 108.0:
            errors.append(f"Adaptive background XML must use 108x108 viewport, got {vw}x{vh}")

    checks += 1
    if not fg_xml.is_file():
        errors.append(f"Missing adaptive foreground XML: {fg_xml.relative_to(repo_root)}")
    else:
        errors.extend(_check_foreground_safe_zone(fg_xml, fg_xml.read_text(encoding="utf-8")))

    checks += 1
    anydpi = repo_root / "composeApp/src/androidMain/res/mipmap-anydpi-v26"
    for name in ("ic_launcher.xml", "ic_launcher_round.xml"):
        p = anydpi / name
        if not p.is_file():
            errors.append(f"Missing adaptive launcher definition: {p.relative_to(repo_root)}")

    checks += 1
    android_res = repo_root / "composeApp/src/androidMain/res"
    for density in MIPMAP_DENSITIES:
        for fname in MIPMAP_FILES:
            p = android_res / density / fname
            if not p.is_file() or p.stat().st_size == 0:
                errors.append(f"Missing or empty mipmap asset: {p.relative_to(repo_root)}")

    # 5. Desktop icons
    checks += 1
    for ext in ("icns", "ico", "png"):
        p = repo_root / f"desktopApp/desktop-icons/BibleBible_ico_iv_rounded.{ext}"
        if not p.is_file() or p.stat().st_size == 0:
            errors.append(f"Missing or empty desktop icon: {p.relative_to(repo_root)}")

    # 6. Previews anti-blur floor
    checks += 1
    previews_dir = repo_root / "previews"
    if not previews_dir.is_dir():
        errors.append("Missing previews/ directory")
    else:
        pngs = sorted(previews_dir.glob("*.png"))
        if not pngs:
            errors.append("No PNG screenshots found in previews/")
        for png in pngs:
            try:
                w, h, _ = read_png_info(png)
                if min(w, h) < 1000:
                    errors.append(
                        f"Hard Fail: low-resolution preview capture {png.relative_to(repo_root)} ({w}x{h}; min dimension must be >= 1000px)"
                    )
            except ValueError as exc:
                errors.append(str(exc))

    return checks, errors


def _parse_fps(rate_str: str) -> float:
    if not rate_str or "/" not in rate_str:
        return float(rate_str or 0)
    num_s, den_s = rate_str.split("/", 1)
    num, den = float(num_s), float(den_s)
    return num / den if den else 0.0


def verify_app_preview(path: Path) -> List[str]:
    if not path.is_file():
        return [f"Missing App Preview video: {path}"]
    proc = subprocess.run(
        ["ffprobe", "-v", "error", "-show_format", "-show_streams", "-of", "json", str(path)],
        capture_output=True,
        text=True,
        check=False,
    )
    if proc.returncode != 0:
        return [f"ffprobe failed for {path}: {proc.stderr.strip() or proc.stdout.strip()}"]
    info = json.loads(proc.stdout)
    errors: List[str] = []
    duration = float(info.get("format", {}).get("duration", 0.0))
    if not (15.0 <= duration <= 30.0):
        errors.append(f"Hard Fail: App Preview {path} duration {duration:.2f}s outside 15s-30s")

    streams = info.get("streams", [])
    v_stream = next((s for s in streams if s.get("codec_type") == "video"), None)
    a_stream = next((s for s in streams if s.get("codec_type") == "audio"), None)
    if not v_stream:
        errors.append(f"Hard Fail: App Preview {path} missing video stream")
    else:
        if v_stream.get("codec_name") != "h264":
            errors.append(f"Hard Fail: App Preview {path} codec must be h264, got {v_stream.get('codec_name')}")
        if v_stream.get("pix_fmt") != "yuv420p":
            errors.append(f"Hard Fail: App Preview {path} pix_fmt must be yuv420p, got {v_stream.get('pix_fmt')}")
        fps = _parse_fps(v_stream.get("avg_frame_rate") or v_stream.get("r_frame_rate") or "0")
        if not (29.5 <= fps <= 30.5):
            errors.append(f"Hard Fail: App Preview {path} fps {fps:.2f} must be ~30 fps")
    if not a_stream:
        errors.append(f"Hard Fail: App Preview {path} missing audio stream")
    else:
        if a_stream.get("codec_name") != "aac":
            errors.append(f"Hard Fail: App Preview {path} audio must be aac, got {a_stream.get('codec_name')}")
        if int(a_stream.get("sample_rate", 0)) != 48000:
            errors.append(f"Hard Fail: App Preview {path} audio sample_rate must be 48000, got {a_stream.get('sample_rate')}")
        if int(a_stream.get("channels", 0)) != 2:
            errors.append(f"Hard Fail: App Preview {path} audio must be stereo (2 channels), got {a_stream.get('channels')}")
    return errors


def verify_promo_thumb(path: Path) -> List[str]:
    if not path.is_file():
        return [f"Missing promo thumbnail: {path}"]
    errors: List[str] = []
    size = path.stat().st_size
    if size >= MAX_PROMO_THUMB_BYTES:
        errors.append(f"Hard Fail: promo thumbnail {path} is {size} bytes (must be < 2 MB)")
    suffix = path.suffix.lower()
    try:
        if suffix == ".png":
            w, h, _ = read_png_info(path)
        elif suffix in (".jpg", ".jpeg"):
            w, h = read_jpeg_size(path)
        else:
            return [f"Unsupported promo thumbnail format: {path}"]
        if (w, h) != (1920, 1080):
            errors.append(f"Hard Fail: promo thumbnail {path} must be 1920x1080, got {w}x{h}")
    except ValueError as exc:
        errors.append(str(exc))
    return errors


def main(argv: Optional[List[str]] = None) -> int:
    parser = argparse.ArgumentParser(description="Verify BibleBible Release 4.0 store asset gates.")
    parser.add_argument("--repo-root", type=Path, default=Path(__file__).resolve().parents[1])
    parser.add_argument("--app-preview", action="append", default=[], type=Path, help="Optional App Preview MP4 to validate with ffprobe.")
    parser.add_argument("--promo-thumb", action="append", default=[], type=Path, help="Optional 1920x1080 promo thumbnail (<2 MB).")
    parser.add_argument("--json", action="store_true", help="Emit concise machine-readable JSON output.")
    args = parser.parse_args(argv)

    checks, errors = verify_repo_assets(args.repo_root.resolve())
    for mp4 in args.app_preview:
        checks += 1
        errors.extend(verify_app_preview(mp4))
    for thumb in args.promo_thumb:
        checks += 1
        errors.extend(verify_promo_thumb(thumb))

    ok = len(errors) == 0
    if args.json:
        print(json.dumps({"ok": ok, "checks": checks, "errors": errors}, indent=2))
    else:
        if ok:
            print(f"PASS: {checks} store asset gate checks passed with 0 errors.")
        else:
            print(f"FAIL: {len(errors)} error(s) across {checks} store asset gate checks:")
            for err in errors:
                print(f"  - {err}")
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main())
