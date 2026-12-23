#!/usr/bin/env python3
"""List HTTP operations that cannot be captured by a generic live walk.

This is intentionally conservative: it reads the vendored OpenAPI surface and flags
destructive verbs, path-parameter routes, and routes whose success response has no
declared schema (the plain-dict handlers). A human reviews the resulting checklist
and can mark entries as covered elsewhere.

Usage:
    python3 tools/contracts/static_gaps.py
"""

from __future__ import annotations

import argparse
import json
import pathlib

ROOT = pathlib.Path(__file__).resolve().parent.parent.parent
CONTRACTS = ROOT / "tools" / "contracts"
SURFACE_HTTP = CONTRACTS / "surface.http.json"
GAPS = CONTRACTS / "gaps.json"
DESTRUCTIVE_HINTS = (
    "delete",
    "remove",
    "reset",
    "restart",
    "kill",
    "truncate",
    "wipe",
    "logout",
    "revoke",
    "pause",
    "resume",
    "uninstall",
    "upgrade",
    "clear",
    "shutdown",
)
EXTERNAL_HINTS = (
    "/oauth",
    "/billing",
    "/cloud",
    "/providers",
    "/plugins/install",
    "/upgrade",
    "/backup",
)


def _success_schema(response: dict) -> dict | None:
    responses = response.get("responses") or {}
    for status in ("200", "201", "202", "204"):
        entry = responses.get(status)
        if not isinstance(entry, dict):
            continue
        content = entry.get("content") or {}
        for media in content.values():
            if isinstance(media, dict) and isinstance(media.get("schema"), dict):
                return media["schema"]
    return None


def _is_untyped(schema: dict | None) -> bool:
    if schema is None:
        return True
    if schema.get("$ref"):
        return False
    schema_type = schema.get("type")
    if schema_type == "object":
        properties = schema.get("properties")
        return not properties
    return False


def classify(operation: dict) -> list[str]:
    verb = operation["verb"].upper()
    path = operation["path"]
    reasons: list[str] = []
    if verb == "DELETE" or any(hint in path.lower() for hint in DESTRUCTIVE_HINTS):
        reasons.append("destructive")
    if "{" in path:
        reasons.append("path-parameter")
    if any(hint in path.lower() for hint in EXTERNAL_HINTS):
        reasons.append("external-or-provider")
    if _is_untyped(_success_schema(operation)):
        reasons.append("untyped-success-response")
    return reasons


def build_gaps(surface: dict) -> dict:
    entries = []
    for operation in surface.get("operations", []):
        reasons = classify(operation)
        if not reasons:
            continue
        entries.append(
            {
                "routeId": operation["routeId"],
                "verb": operation["verb"],
                "path": operation["path"],
                "reasons": reasons,
                "decision": "review",
            }
        )
    return {
        "recordedFrom": surface.get("recordedFrom"),
        "entries": sorted(entries, key=lambda item: (item["path"], item["verb"])),
    }


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument("--out", default=GAPS, type=pathlib.Path)
    ap.add_argument("--check", action="store_true")
    args = ap.parse_args()
    surface = json.loads(SURFACE_HTTP.read_text(encoding="utf-8"))
    gaps = build_gaps(surface)
    rendered = json.dumps(gaps, indent=2, sort_keys=True) + "\n"
    if args.check:
        existing = args.out.read_text(encoding="utf-8") if args.out.exists() else ""
        if existing != rendered:
            raise SystemExit(f"static-gaps: {args.out.relative_to(ROOT)} is stale; run tools/contracts/static_gaps.py")
        print(f"static-gaps: {args.out.relative_to(ROOT)} is up to date")
        return 0
    args.out.parent.mkdir(parents=True, exist_ok=True)
    args.out.write_text(rendered, encoding="utf-8")
    print(f"static-gaps: wrote {args.out.relative_to(ROOT)} ({len(gaps['entries'])} entries)")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
