#!/usr/bin/env python3
"""Fail when common code creates a ViewModel through the default factory.

`viewModel()` with no factory resolves the class reflectively on Android
(`ViewModelProvider.AndroidViewModelFactory`). The common fallback is
`ViewModelProvider.Factory`, whose `create` throws
`UnsupportedOperationException: Factory.create(String, CreationExtras) is not
implemented` — so a screen that works on Android kills the entire web build the
moment it is opened (Skills, 2026-12-28: the bundle froze on "Pylon hit an error").

Rules:
  * every `viewModel(` call in common production code passes `factory = ...` or
    the trailing-initializer lambda form `viewModel { ... }`;
  * Android-only source sets are exempt: the reflective factory is real there.

Usage: python3 scripts/check_viewmodel_factories.py [--repo-root PATH]
Exit 0 clean, 1 violations.
"""

from __future__ import annotations

import argparse
import re
import sys
from pathlib import Path

# Only code that must run on every target is at risk; Android's own source sets
# have a working reflective default factory.
COMMON_GLOBS = (
    "ui/src/commonMain/**/*.kt",
    "shared/src/commonMain/**/*.kt",
)

CALL_RE = re.compile(r"(?<![A-Za-z0-9_])viewModel\s*(?:<[^<>()]*>\s*)?\(")
FACTORY_ARG_RE = re.compile(r"\bfactory\s*=")
LINE_COMMENT_RE = re.compile(r"//[^\n]*")
BLOCK_COMMENT_RE = re.compile(r"/\*.*?\*/", re.DOTALL)


def strip_comments(text: str) -> str:
    """Drop comments but keep newlines so reported line numbers stay exact."""

    def keep_newlines(match: re.Match[str]) -> str:
        return "\n" * match.group(0).count("\n")

    return LINE_COMMENT_RE.sub("", BLOCK_COMMENT_RE.sub(keep_newlines, text))


def matching_paren(code: str, open_index: int) -> int:
    """Index of the `)` closing the `(` at `open_index`, or -1 when unbalanced."""
    depth = 0
    i = open_index
    in_string: str | None = None
    while i < len(code):
        ch = code[i]
        if in_string:
            if ch == "\\":
                i += 1
            elif ch == in_string:
                in_string = None
        elif ch in ("'", '"'):
            in_string = ch
        elif ch == "(":
            depth += 1
        elif ch == ")":
            depth -= 1
            if depth == 0:
                return i
        i += 1
    return -1


def common_sources(root: Path) -> list[Path]:
    found: list[Path] = []
    for pattern in COMMON_GLOBS:
        for path in root.glob(pattern):
            if "build/" in path.parts or path.name.endswith("Test.kt"):
                continue
            found.append(path)
    return sorted(set(found))


def find_violations(root: Path) -> tuple[int, list[str]]:
    """Return (calls_checked, problems)."""
    problems: list[str] = []
    checked = 0
    for path in common_sources(root):
        try:
            code = strip_comments(path.read_text(encoding="utf-8"))
        except (OSError, UnicodeDecodeError):
            continue
        rel = path.relative_to(root).as_posix()
        for match in CALL_RE.finditer(code):
            prefix = code[max(0, match.start() - 12) : match.start()]
            if re.search(r"\bfun\s+$", prefix):
                continue  # a declaration, not a call
            open_index = match.end() - 1
            close_index = matching_paren(code, open_index)
            if close_index < 0:
                line = code.count("\n", 0, match.start()) + 1
                problems.append(f"{rel}:{line}: unbalanced viewModel( call")
                continue
            checked += 1
            args = code[open_index + 1 : close_index]
            if FACTORY_ARG_RE.search(args):
                continue
            rest = code[close_index + 1 :].lstrip()
            if rest.startswith("{"):
                continue  # trailing-initializer form: viewModel { ... }
            line = code.count("\n", 0, match.start()) + 1
            problems.append(
                f"{rel}:{line}: viewModel() without a factory — the common default factory "
                "throws UnsupportedOperationException on wasm/desktop; pass factory = ... "
                "(or the trailing-initializer lambda)"
            )
    return checked, problems


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--repo-root", default=Path(__file__).resolve().parent.parent)
    args = parser.parse_args()
    root = Path(args.repo_root).resolve()

    checked, problems = find_violations(root)
    if problems:
        for problem in problems:
            print(f"FAIL {problem}")
        return 1
    print(f"OK {checked} common viewModel( call(s) pass an explicit factory")
    return 0


if __name__ == "__main__":
    sys.exit(main())
