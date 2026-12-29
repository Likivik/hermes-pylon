#!/usr/bin/env python3
"""Fail when production code builds a raw WS request from a WsMethods constant.

Typed verbs live in `WsContracts` (shared/.../data/ws/rpc/RpcContracts.kt) and are
encoded by the generated serializers. A call like

    HermesWsClient.request(WsMethods.SUBSCRIPTION_STATE, mapOf("x" to 1))

bypasses the typed contract and the contract-drift test can no longer see it.
The only allowed raw request is the inline read-loop liveness probe
`gateway.ping` in HermesWsClient.kt.

Usage: python3 scripts/check_ws_typed_calls.py [--repo-root PATH]
Exit 0 clean, 1 violations.
"""

from __future__ import annotations

import argparse
import re
import sys
from pathlib import Path

PRODUCTION_GLOBS = (
    "shared/src/commonMain/**/*.kt",
    "shared/src/jvmMain/**/*.kt",
    "shared/src/wasmJsMain/**/*.kt",
    "shared/src/androidMain/**/*.kt",
    "ui/src/commonMain/**/*.kt",
    "ui/src/jvmMain/**/*.kt",
    "ui/src/wasmJsMain/**/*.kt",
    "ui/src/androidMain/**/*.kt",
    "app/src/main/**/*.kt",
)

ALLOWLIST = {
    ("shared/src/commonMain/kotlin/com/m57/hermescontrol/data/ws/HermesWsClient.kt", "GATEWAY_PING"),
}

LINE_COMMENT_RE = re.compile(r"//[^\n]*")
BLOCK_COMMENT_RE = re.compile(r"/\*.*?\*/", re.DOTALL)
RAW_CALL_RE = re.compile(
    r"(?<![A-Za-z0-9_])(?:[A-Za-z0-9_]+\.)?(?:request|privilegedRequest)\s*"
    r"\(\s*(?:method\s*=\s*)?WsMethods\.([A-Z0-9_]+)",
)


def strip_comments(text: str) -> str:
    """Drop comments but keep newlines so reported line numbers stay exact."""

    def keep_newlines(match: re.Match[str]) -> str:
        return "\n" * match.group(0).count("\n")

    return LINE_COMMENT_RE.sub("", BLOCK_COMMENT_RE.sub(keep_newlines, text))


def production_sources(root: Path) -> list[Path]:
    found: list[Path] = []
    for pattern in PRODUCTION_GLOBS:
        for path in root.glob(pattern):
            if "build/" in path.parts or path.name.endswith("Test.kt"):
                continue
            found.append(path)
    return sorted(set(found))


def violations(root: Path) -> list[tuple[str, int, str]]:
    hits: list[tuple[str, int, str]] = []
    for path in production_sources(root):
        rel = path.relative_to(root).as_posix()
        text = strip_comments(path.read_text(encoding="utf-8", errors="ignore"))
        for match in RAW_CALL_RE.finditer(text):
            constant = match.group(1)
            if (rel, constant) in ALLOWLIST:
                continue
            line = text.count("\n", 0, match.start()) + 1
            hits.append((rel, line, constant))
    return hits


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--repo-root", type=Path, default=Path(__file__).resolve().parent.parent)
    args = parser.parse_args(argv)

    root = args.repo_root.resolve()
    hits = violations(root)
    for rel, line, constant in hits:
        print(f"{rel}:{line}: raw WS request built from WsMethods.{constant}; use WsContracts")
    if hits:
        print(f"found {len(hits)} untyped WS request construction(s)", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
