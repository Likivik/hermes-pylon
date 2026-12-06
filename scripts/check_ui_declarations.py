#!/usr/bin/env python3
"""Two rules the UI tree has to keep, both learned from one bug.

1. One name, one definition. A second copy is either a stale extract or a different component that
   needs its own name. Both deserve a deliberate answer, so this check demands one.
2. A public declaration under `components/` is called from another file — or it is private, or it
   does not exist. `skills/components/HubSkillsTab.kt` was a complete, newer implementation that
   nothing imported: the extraction was finished and never wired, so the screen kept shipping the
   older dialog without the keyboard-inset fix. A name check cannot see that; reachability can.
"""
from __future__ import annotations

import re
import sys
from collections import defaultdict
from pathlib import Path

ROOT = Path("ui/src/commonMain/kotlin")

# Declarations are only made in the UI sources, but they are *called* from app tests and from
# `shared` — a pure function with a unit test has a caller even when no screen uses it. Scanning only
# `ROOT` for call sites made six tested functions look dead, and marking them private broke the
# `:app` test compilation.
CALL_SITE_ROOTS = [Path("ui/src"), Path("app/src"), Path("shared/src")]

# Top-level only: members are indented, top-level declarations start at column 0.
#
# Three shapes this must survive, all present in the tree and all found the hard way:
#   `internal fun ChatViewModel.handleWsEvent(...)`  -> the name is `handleWsEvent`, not the receiver
#   `private fun ProcessInfo.statusIcon()`          -> same; extension functions are not duplicates
#   `fun interface ProfileProvider { ... }`         -> not a function at all, must be skipped
# The optional `(?:[\w.]+\.)?` group swallows a receiver, so the capture is the member name.
DECL = re.compile(
    r"^(?:(?:private|internal|public)\s+)?(?:suspend\s+|inline\s+)*fun\s+(?!interface\b)"
    r"(?:<[^>]*>\s*)?(?:[\w.]+\.)?(\w+)\s*\(",
    re.MULTILINE,
)

# name -> why two definitions are correct. Empty today; entries must carry a reason.
ALLOWED: dict[str, str] = {}

# declaration -> why nothing outside its file calls it. Every entry is a promise someone will wire it.
UNREFERENCED_ALLOWED: dict[str, str] = {}


def scan(sources: dict[str, str]) -> dict[str, set[str]]:
    """Return {declaration name: {files}} for every name defined in more than one file."""
    seen: dict[str, set[str]] = defaultdict(set)
    for path, text in sources.items():
        for match in DECL.finditer(text):
            seen[match.group(1)].add(path)
    return {name: files for name, files in seen.items() if len(files) > 1}


def unreferenced(sources: dict[str, str]) -> list[tuple[str, str]]:
    """Public declarations under a `components/` directory with no call site in another file."""
    findings: list[tuple[str, str]] = []
    for path, text in sources.items():
        if "/components/" not in path:
            continue
        for match in DECL.finditer(text):
            name = match.group(1)
            if match.group(0).lstrip().startswith("private") or name in UNREFERENCED_ALLOWED:
                continue
            # `Name(` covers normal calls; `Name {` covers the composable-with-trailing-lambda shape
            # that made this check report SectionCard as dead while AboutSection was calling it.
            call = re.compile(r"\b" + re.escape(name) + r"\s*[({]")
            if not any(call.search(body) for other, body in sources.items() if other != path):
                findings.append((path, name))
    return findings


def main() -> int:
    sources = {str(p): p.read_text(encoding="utf-8") for p in ROOT.rglob("*.kt")}
    callers = {
        str(p): p.read_text(encoding="utf-8")
        for root in CALL_SITE_ROOTS
        for p in root.rglob("*.kt")
    }
    duplicates = scan(sources)
    orphaned = unreferenced(callers)
    exit_code = 0

    for name in sorted(duplicates):
        files = ", ".join(sorted(duplicates[name]))
        if name in ALLOWED:
            print(f"OK   {name}: {ALLOWED[name]}")
            continue
        print(f"FAIL {name} is declared in {len(duplicates[name])} files: {files}")
        print("     delete the stale copy, or give each one a name that says what it does")
        exit_code = 1

    for path, name in sorted(orphaned):
        print(f"FAIL {name} in {path} is called from no other file")
        print("     make it private, wire it up, or delete it")
        exit_code = 1

    if exit_code == 0:
        print("OK   every top-level UI name has one owner, and every component is called")
    return exit_code


if __name__ == "__main__":
    sys.exit(main())
