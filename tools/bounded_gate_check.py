#!/usr/bin/env python3
"""Compact pre-PR and bounded repair-loop verification gate runner for BibleBible.

Chains deterministic security, store-asset, backend, eval, contract-sync, and
optional Gradle KMP tests. Prints one concise status line per gate and only the
last 35 lines of output on failure so bounded agent repair loops stay lean.
"""

from __future__ import annotations

import argparse
import json
import subprocess
import sys
import time
from pathlib import Path
from typing import Dict, List, Optional, Tuple


def run_gate(name: str, cmd: List[str], cwd: Path, tail_lines: int = 35) -> Dict[str, object]:
    started = time.monotonic()
    proc = subprocess.run(
        cmd,
        cwd=str(cwd),
        capture_output=True,
        text=True,
        check=False,
    )
    elapsed_ms = round((time.monotonic() - started) * 1000)
    ok = proc.returncode == 0
    combined = ((proc.stdout or "") + "\n" + (proc.stderr or "")).strip()
    lines = combined.splitlines()
    tail = "\n".join(lines[-tail_lines:]) if (not ok and lines) else ""
    return {
        "name": name,
        "ok": ok,
        "exitCode": proc.returncode,
        "durationMs": elapsed_ms,
        "tail": tail,
    }


def build_gates(repo_root: Path, with_gradle: bool) -> List[Tuple[str, List[str], Path]]:
    gates: List[Tuple[str, List[str], Path]] = [
        ("secrets_check", [sys.executable, "tools/verify_no_client_secrets.py"], repo_root),
        ("store_assets_gate", [sys.executable, "tools/verify_store_assets.py"], repo_root),
        (
            "store_assets_unit_tests",
            [sys.executable, "-m", "unittest", "tools/test_verify_store_assets.py"],
            repo_root,
        ),
    ]
    backend_dir = repo_root / "backend"
    if (backend_dir / "package.json").is_file():
        gates.extend(
            [
                ("backend_unit_tests", ["npm", "--prefix", "backend", "test"], repo_root),
                ("gemini_eval_offline", ["npm", "--prefix", "backend", "run", "eval:offline"], repo_root),
                (
                    "contract_fixtures_check",
                    ["node", "backend/test/export-contract-fixtures.mjs", "--check"],
                    repo_root,
                ),
            ]
        )
    if with_gradle:
        gates.append(
            (
                "kmp_desktop_and_android_tests",
                [
                    "./gradlew",
                    ":composeApp:desktopTest",
                    ":composeApp:testAndroidHostTest",
                    "--console=plain",
                    "--max-workers=2",
                ],
                repo_root,
            )
        )
    return gates


def main(argv: Optional[List[str]] = None) -> int:
    parser = argparse.ArgumentParser(description="Run bounded BibleBible verification gates.")
    parser.add_argument("--repo-root", type=Path, default=Path(__file__).resolve().parents[1])
    parser.add_argument("--with-gradle", action="store_true", help="Also run KMP desktop and Android host tests.")
    parser.add_argument("--json", action="store_true", help="Emit concise machine-readable JSON output.")
    parser.add_argument("--fail-fast", action="store_true", help="Stop on the first failing gate.")
    args = parser.parse_args(argv)

    repo_root = args.repo_root.resolve()
    results: List[Dict[str, object]] = []
    for name, cmd, cwd in build_gates(repo_root, args.with_gradle):
        res = run_gate(name, cmd, cwd)
        results.append(res)
        if args.fail_fast and not res["ok"]:
            break

    all_ok = all(bool(r["ok"]) for r in results)
    if args.json:
        print(json.dumps({"ok": all_ok, "results": results}, indent=2))
    else:
        for r in results:
            status = "PASS" if r["ok"] else "FAIL"
            print(f"[{status}] {r['name']} ({r['durationMs']} ms)")
            if not r["ok"] and r["tail"]:
                print("--- tail ---")
                print(r["tail"])
                print("------------")
        passed = sum(1 for r in results if r["ok"])
        print(f"\nSUMMARY: {passed}/{len(results)} gates passed.")
    return 0 if all_ok else 1


if __name__ == "__main__":
    sys.exit(main())
