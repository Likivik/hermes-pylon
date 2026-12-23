#!/usr/bin/env python3
"""Diff a `deploy/test/record.sh` staging tree against the committed recorded fixtures.

Acceptance (docs/plans/2026-12-22-contract-hardening.md S6):

- A fixture whose staged envelope differs from the committed one beyond the documented
  scrub list while `recordedFrom` (version + commit) is unchanged is **unexplained drift**
  and fails. Both sides are normalized with `tools/fixture_normalize.py`.
- Comparison is two-tier for every fixture (HTTP body and WS frame):
  1. `fixture_normalize.skeleton(committed) != skeleton(captured)` is always unexplained
     drift — keys, JSON types and list lengths must match exactly. Only the explicit
     volatile paths in `tools/fixture_volatility.json` are masked to their type marker
     (never exempted from type checking).
  2. Full normalized values must match, excluding only values at the volatile paths
     listed in `tools/fixture_volatility.json`. No fixture-level exemption and no
     schema-only fixtures exist.
- A difference with a changed `recordedFrom` version/commit is reported as a provenance
  change (expected when the pinned gateway changes) and does not fail by itself.
- WS fixtures are matched by recorded identity `(scenario, frame_kind)` where
  `frame_kind` is shape-derived (e.g. `session.info.full` vs `session.info.runtime`).
  Kind-only matching is a fallback for old fixtures without `frame_kind` metadata; the
  "first frame of kind wins" behaviour is gone.
- `--explain` prints json-pointer diffs per fixture.
- Nothing is auto-committed.

Usage:
    python3 tools/check_recorded_drift.py --staged /tmp/pylon-record-... [--explain]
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
VOLATILITY = pathlib.Path(__file__).resolve().parent / "fixture_volatility.json"


def _load(path: pathlib.Path) -> dict[str, Any]:
    return json.loads(path.read_text(encoding="utf-8"))


def load_volatility(path: pathlib.Path = VOLATILITY) -> dict[str, set[str]]:
    """Return fixture_id -> set of json-pointer paths allowed to vary in value only."""
    if not path.is_file():
        return {}
    data = json.loads(path.read_text(encoding="utf-8"))
    fixtures = data.get("fixtures", {}) if isinstance(data, dict) else {}
    out: dict[str, set[str]] = {}
    for fixture_id, paths in fixtures.items():
        if isinstance(paths, dict):
            pointers = {str(p) for p in paths}
        elif isinstance(paths, list):
            pointers = {str(p) for p in paths}
        else:
            continue
        # RFC 6901 root pointer is the empty string; accept "/" as root too.
        out[str(fixture_id)] = {"" if p == "/" else p for p in pointers}
    return out


def load_optional_paths(path: pathlib.Path = VOLATILITY) -> dict[str, set[str]]:
    """Return fixture_id -> json pointers whose key presence may vary (value type stays strict)."""
    if not path.is_file():
        return {}
    data = json.loads(path.read_text(encoding="utf-8"))
    entries = data.get("optional_paths", {}) if isinstance(data, dict) else {}
    out: dict[str, set[str]] = {}
    for fixture_id, pointers in entries.items():
        if isinstance(pointers, dict):
            out[str(fixture_id)] = {str(p) for p in pointers}
        elif isinstance(pointers, list):
            out[str(fixture_id)] = {str(p) for p in pointers}
    return out


def _strip_optional(value: Any, pointers: set[str], pointer: str = "") -> Any:
    """Drop optional keys that hold a string or null so absence and null/ref agree."""
    if not pointers:
        return value
    if isinstance(value, dict):
        out = {}
        for key, item in value.items():
            child = f"{pointer}/{_escape(str(key))}"
            if child in pointers and (item is None or isinstance(item, str)):
                continue
            out[key] = _strip_optional(item, pointers, child)
        return out
    if isinstance(value, list):
        return [_strip_optional(item, pointers, f"{pointer}/{index}") for index, item in enumerate(value)]
    return value


def _escape(token: str) -> str:
    return token.replace("~", "~0").replace("/", "~1")


def _pointer_under(path: str, volatile: set[str]) -> str | None:
    """Return the volatile ancestor (or self) pointer covering `path`, if any."""
    current = ""
    if current in volatile:
        return current
    for token in path.split("/")[1:] if path else []:
        current = f"{current}/{token}"
        if current in volatile:
            return current
    return None


def _skeleton_masked(value: Any, volatile: set[str], pointer: str = "") -> Any:
    if _pointer_under(pointer, volatile) is not None:
        # A volatile subtree still has a strict JSON type; its internals may vary.
        return {"volatile": fixture_normalize.json_type(value)}
    if isinstance(value, dict):
        return {
            "object": {
                str(key): _skeleton_masked(item, volatile, f"{pointer}/{_escape(str(key))}")
                for key, item in value.items()
            }
        }
    if isinstance(value, list):
        return {
            "array": [
                _skeleton_masked(item, volatile, f"{pointer}/{index}")
                for index, item in enumerate(value)
            ]
        }
    return fixture_normalize.skeleton(value)


def _value_diffs(
    committed: Any,
    captured: Any,
    volatile: set[str],
    pointer: str = "",
    out: list[str] | None = None,
) -> list[str]:
    """Collect json-pointer diffs for normalized values outside volatile paths."""
    if out is None:
        out = []
    if _pointer_under(pointer, volatile) is not None:
        return out
    if isinstance(committed, dict) and isinstance(captured, dict):
        for key in sorted(set(committed) | set(captured)):
            child = f"{pointer}/{_escape(str(key))}"
            if key not in committed:
                out.append(f"{child}: added in staged")
            elif key not in captured:
                out.append(f"{child}: missing from staged")
            else:
                _value_diffs(committed[key], captured[key], volatile, child, out)
        return out
    if isinstance(committed, list) and isinstance(captured, list):
        if len(committed) != len(captured):
            out.append(f"{pointer or '/'}: list length {len(committed)} -> {len(captured)}")
            return out
        for index, (left, right) in enumerate(zip(committed, captured)):
            _value_diffs(left, right, volatile, f"{pointer}/{index}", out)
        return out
    if type(committed) is not type(captured):
        out.append(
            f"{pointer or '/'}: type {fixture_normalize.json_type(committed)}"
            f" -> {fixture_normalize.json_type(captured)}"
        )
    elif committed != captured:
        out.append(f"{pointer or '/'}: value {committed!r} -> {captured!r}")
    return out


def _skeleton_diffs(left: Any, right: Any, pointer: str = "", out: list[str] | None = None) -> list[str]:
    if out is None:
        out = []
    if isinstance(left, dict) and isinstance(right, dict):
        for key in sorted(set(left) | set(right)):
            child = f"{pointer}/{_escape(str(key))}"
            if key not in left:
                out.append(f"{child}: key added in staged")
            elif key not in right:
                out.append(f"{child}: key missing from staged")
            else:
                _skeleton_diffs(left[key], right[key], child, out)
        return out
    if isinstance(left, list) and isinstance(right, list):
        if len(left) != len(right):
            out.append(f"{pointer or '/'}: skeleton list length {len(left)} -> {len(right)}")
            return out
        for index, (a, b) in enumerate(zip(left, right)):
            _skeleton_diffs(a, b, f"{pointer}/{index}", out)
        return out
    if left != right:
        out.append(f"{pointer or '/'}: skeleton {left!r} -> {right!r}")
    return out


def compare_body(
    committed: Any, captured: Any, volatile: set[str], optional: set[str] | frozenset[str] = frozenset()
) -> list[str]:
    """Compare one normalized body/frame pair; return a list of diff descriptions."""
    committed_norm = _strip_optional(fixture_normalize.normalize_body(committed), set(optional))
    captured_norm = _strip_optional(fixture_normalize.normalize_body(captured), set(optional))
    left_skel = _skeleton_masked(committed_norm, volatile)
    right_skel = _skeleton_masked(captured_norm, volatile)
    if left_skel != right_skel:
        return ["schema: " + "; ".join(_skeleton_diffs(left_skel, right_skel))[:2000]]
    diffs = _value_diffs(committed_norm, captured_norm, volatile)
    return diffs


def _provenance(data: dict[str, Any]) -> tuple[str, str]:
    prov = data.get("recordedFrom") or {}
    return (str(prov.get("version", "")), str(prov.get("commit", "")))


def _http_canonical(data: dict[str, Any]) -> dict[str, Any]:
    return {
        "method": data.get("method"),
        "path_template": data.get("path_template"),
        "status": data.get("status"),
        "shape": data.get("shape"),
        "body": data.get("body"),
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


def _ws_frame_kind(data: dict[str, Any]) -> str:
    kind = data.get("frame_kind")
    if isinstance(kind, str) and kind:
        return kind
    frame = data.get("frame")
    if isinstance(frame, dict):
        return fixture_normalize.frame_kind(frame)
    return "unknown"


def _ws_canonical(data: dict[str, Any]) -> dict[str, Any]:
    return {"frame": data.get("frame")}


def compare(
    staged: pathlib.Path,
    fixtures: pathlib.Path = FIXTURES,
    volatility_path: pathlib.Path = VOLATILITY,
    *,
    explain: bool = False,
) -> dict[str, Any]:
    """Return a report dict with drift/explained/missing/checked lists."""
    report: dict[str, Any] = {
        "unexplained": [],
        "provenance_changed": [],
        "missing": [],
        "checked": [],
        "details": {},
        "matched": {},
    }
    volatility = load_volatility(volatility_path)
    optional_paths = load_optional_paths(volatility_path)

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
        vol = volatility.get(fixture_id, set())
        left = _http_canonical(committed)
        right = _http_canonical(captured)
        meta_diffs = [
            f"{key}: {left[key]!r} -> {right[key]!r}"
            for key in ("method", "path_template", "status", "shape")
            if left[key] != right[key]
        ]
        body_diffs = compare_body(left["body"], right["body"], vol, optional_paths.get(fixture_id, set()))
        if meta_diffs or body_diffs:
            report["unexplained"].append(fixture_id)
            report["details"][fixture_id] = meta_diffs + body_diffs
            if explain:
                report["matched"][fixture_id] = str(staged_path)

    staged_ws_by_key: dict[tuple[str, str], list[tuple[str, dict[str, Any]]]] = {}
    staged_ws_by_sig: dict[str, list[tuple[str, dict[str, Any]]]] = {}
    ws_stage_root = staged / "ws"
    if ws_stage_root.is_dir():
        for path in sorted(ws_stage_root.rglob("*.json")):
            data = _load(path)
            frame = data.get("frame")
            if not isinstance(frame, dict):
                continue
            staged_id = str(data.get("id") or path.stem)
            scenario = str(data.get("scenario") or path.parent.name)
            kind = _ws_frame_kind(data)
            staged_ws_by_key.setdefault((scenario, kind), []).append((staged_id, data))
            staged_ws_by_sig.setdefault(_ws_signature(frame), []).append((staged_id, data))

    committed_ws = fixtures / "ws"
    for path in sorted(committed_ws.glob("*.json")):
        committed = _load(path)
        if committed.get("source") != "recorded" or not isinstance(committed.get("frame"), dict):
            continue
        fixture_id = str(committed.get("id") or path.stem)
        scenario = str(committed.get("scenario") or "")
        has_metadata = isinstance(committed.get("frame_kind"), str) and bool(committed.get("frame_kind"))
        if has_metadata:
            kind = str(committed["frame_kind"])
            candidates = staged_ws_by_key.get((scenario, kind), [])
            identity = f"{scenario}/{kind}"
        else:
            sig = _ws_signature(committed["frame"])
            candidates = staged_ws_by_sig.get(sig, [])
            identity = f"fallback:{sig}"
        if not candidates:
            report["missing"].append(fixture_id)
            continue
        staged_id, captured = candidates[0]
        report["checked"].append(fixture_id)
        report["matched"][fixture_id] = staged_id
        if _provenance(committed) != _provenance(captured):
            report["provenance_changed"].append(fixture_id)
            continue
        vol = volatility.get(fixture_id, set())
        diffs = compare_body(
            committed["frame"], captured["frame"], vol, optional_paths.get(fixture_id, set())
        )
        if diffs:
            report["unexplained"].append(fixture_id)
            report["details"][fixture_id] = [
                f"staged WS {staged_id} ({identity}) differs from committed: {d}" for d in diffs
            ]

    return report


def render_report(report: dict[str, Any], *, explain: bool = False) -> str:
    lines = [
        "recorded fixture drift report",
        f"  compared: {len(report['checked'])}",
        f"  provenance changed (human review, not failure): {', '.join(report['provenance_changed']) or 'none'}",
        f"  missing from staging: {', '.join(report['missing']) or 'none'}",
        f"  unexplained drift: {', '.join(report['unexplained']) or 'none'}",
    ]
    if explain:
        matched = report.get("matched", {})
        if matched:
            lines.append("  matched staged frames:")
            for fixture_id in sorted(matched):
                lines.append(f"    - {fixture_id} <- {matched[fixture_id]}")
    for fixture_id in report["unexplained"]:
        details = report["details"].get(fixture_id)
        if isinstance(details, list):
            if explain:
                for detail in details[:40]:
                    lines.append(f"    - {fixture_id}: {detail}")
            else:
                lines.append(f"    - {fixture_id}: {details[0] if details else 'differs'}")
        else:
            lines.append(f"    - {fixture_id}: {details or 'differs'}")
    return "\n".join(lines) + "\n"


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--staged", required=True, help="staging directory from deploy/test/record.sh")
    parser.add_argument("--fixtures", default=str(FIXTURES), help="committed fixture root")
    parser.add_argument(
        "--volatility",
        default=str(VOLATILITY),
        help="volatile telemetry allowlist (tools/fixture_volatility.json)",
    )
    parser.add_argument("--explain", action="store_true", help="print json-pointer diffs per fixture")
    args = parser.parse_args()

    staged = pathlib.Path(args.staged)
    if not staged.is_dir():
        print(f"check_recorded_drift: staging directory not found: {staged}", file=sys.stderr)
        return 1
    report = compare(
        staged,
        pathlib.Path(args.fixtures),
        pathlib.Path(args.volatility),
        explain=args.explain,
    )
    text = render_report(report, explain=args.explain)
    print(text, end="")
    summary = os.environ.get("GITHUB_STEP_SUMMARY")
    if summary:
        with open(summary, "a", encoding="utf-8") as handle:
            handle.write("### Recorded fixture drift\n\n```\n" + text + "```\n")
    return 1 if report["unexplained"] or report["missing"] else 0


if __name__ == "__main__":
    raise SystemExit(main())
