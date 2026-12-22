#!/usr/bin/env python3
"""Diff a `deploy/test/record.sh` staging tree against the committed recorded fixtures.

Acceptance (docs/plans/2026-12-22-contract-hardening.md S6):

- A fixture whose staged envelope differs from the committed one **beyond the documented scrub
  list** while `recordedFrom` (version + commit) is unchanged is **unexplained drift** and fails.
  Both sides are normalized with `tools/fixture_normalize.py` (the documented scrub list) before
  comparison.
- A difference with a changed `recordedFrom` version/commit is reported as a provenance change
  (expected when the pinned gateway changes) and does not fail by itself — a human adjudicates.
- The summary lists the differing fixture ids; nothing is auto-committed.
- WS staging holds many frames per scenario; committed WS fixtures are the hand-picked recorded
  ones. They are matched by frame kind (`event` params.type, or `session.events.since.result`).

Usage:
    python3 tools/check_recorded_drift.py --staged /tmp/pylon-record-...
Exit status: 0 when no unexplained drift / missing fixture, 1 otherwise.
"""

from __future__ import annotations

import argparse
import json
import os
import pathlib
import sys
from typing import Any

ROOT = pathlib.Path(__file__).resolve().parent.parent
sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import fixture_normalize  # noqa: E402

FIXTURES = ROOT / "shared/src/commonTest/fixtures"


def _load(path: pathlib.Path) -> dict[str, Any]:
    return json.loads(path.read_text(encoding="utf-8"))


def _provenance(data: dict[str, Any]) -> tuple[str, str]:
    prov = data.get("recordedFrom") or {}
    return (str(prov.get("version", "")), str(prov.get("commit", "")))


def _http_canonical(data: dict[str, Any]) -> dict[str, Any]:
    return {
        "method": data.get("method"),
        "path_template": data.get("path_template"),
        "status": data.get("status"),
        "shape": data.get("shape"),
        "body": fixture_normalize.normalize_body(data.get("body")),
    }


def _ws_signature(frame: dict[str, Any]) -> str:
    if frame.get("method") == "event":
        params = frame.get("params")
        if isinstance(params, dict) and isinstance(params.get("type"), str):
            return f"event:{params['type']}"
    if isinstance(frame.get("result"), dict):
        result = frame["result"]
        if "events" in result and "latest_seq" in result:
            return "result:session.events.since"
    return "unknown"


def _ws_canonical(data: dict[str, Any]) -> dict[str, Any]:
    return {"frame": fixture_normalize.normalize_body(data.get("frame"))}


def compare(staged: pathlib.Path, fixtures: pathlib.Path = FIXTURES) -> dict[str, Any]:
    """Return a report dict with drift/explained/missing/checked lists."""
    report: dict[str, Any] = {
        "unexplained": [],
        "provenance_changed": [],
        "missing": [],
        "checked": [],
        "details": {},
    }

    committed_http = fixtures / "http"
    for path in sorted(committed_http.glob("*.json")):
        committed = _load(path)
        fixture_id = str(committed.get("id") or path.stem)
        staged_path = staged / "http" / path.name
        if not staged_path.is_file():
            report["missing"].append(fixture_id)
            continue
        captured = _load(staged_path)
        report["checked"].append(fixture_id)
        if _provenance(committed) != _provenance(captured):
            report["provenance_changed"].append(fixture_id)
            continue
        if _http_canonical(committed) != _http_canonical(captured):
            report["unexplained"].append(fixture_id)
            report["details"][fixture_id] = "staged HTTP envelope differs from committed"

    staged_ws: dict[str, tuple[str, dict[str, Any]]] = {}
    ws_stage_root = staged / "ws"
    if ws_stage_root.is_dir():
        for path in sorted(ws_stage_root.rglob("*.json")):
            data = _load(path)
            frame = data.get("frame")
            if isinstance(frame, dict):
                sig = _ws_signature(frame)
                if sig not in staged_ws:
                    staged_ws[sig] = (str(data.get("id") or path.stem), data)

    committed_ws = fixtures / "ws"
    for path in sorted(committed_ws.glob("*.json")):
        committed = _load(path)
        if committed.get("source") != "recorded" or not isinstance(committed.get("frame"), dict):
            continue
        fixture_id = str(committed.get("id") or path.stem)
        sig = _ws_signature(committed["frame"])
        match = staged_ws.get(sig)
        if match is None:
            report["missing"].append(fixture_id)
            continue
        staged_id, captured = match
        report["checked"].append(fixture_id)
        if _provenance(committed) != _provenance(captured):
            report["provenance_changed"].append(fixture_id)
            continue
        if _ws_canonical(committed) != _ws_canonical(captured):
            report["unexplained"].append(fixture_id)
            report["details"][fixture_id] = f"staged WS {staged_id} ({sig}) differs from committed"

    return report


def render_report(report: dict[str, Any]) -> str:
    lines = [
        "recorded fixture drift report",
        f"  compared: {len(report['checked'])}",
        f"  provenance changed (human review, not failure): {', '.join(report['provenance_changed']) or 'none'}",
        f"  missing from staging: {', '.join(report['missing']) or 'none'}",
        f"  unexplained drift: {', '.join(report['unexplained']) or 'none'}",
    ]
    for fixture_id in report["unexplained"]:
        lines.append(f"    - {fixture_id}: {report['details'].get(fixture_id, 'differs')}")
    return "\n".join(lines) + "\n"


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--staged", required=True, help="staging directory from deploy/test/record.sh")
    parser.add_argument("--fixtures", default=str(FIXTURES), help="committed fixture root")
    args = parser.parse_args()

    staged = pathlib.Path(args.staged)
    if not staged.is_dir():
        print(f"check_recorded_drift: staging directory not found: {staged}", file=sys.stderr)
        return 1
    report = compare(staged, pathlib.Path(args.fixtures))
    text = render_report(report)
    print(text, end="")
    summary = os.environ.get("GITHUB_STEP_SUMMARY")
    if summary:
        with open(summary, "a", encoding="utf-8") as handle:
            handle.write("### Recorded fixture drift\n\n```\n" + text + "```\n")
    return 1 if report["unexplained"] or report["missing"] else 0


if __name__ == "__main__":
    raise SystemExit(main())
