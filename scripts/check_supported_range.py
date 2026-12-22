#!/usr/bin/env python3
"""The generated server support range must match the recorded fixtures' provenance.

`SupportedServers` (shared/commonMain) is derived from `recordedFrom` on every recorded
fixture by `tools/gen-rpc-fixtures.py http-fixtures`; this guard fails if the checked-in
constants diverge from that provenance, so widening the supported range stays an evidenced
change (new recordings), never a hand edit.

Usage: python3 scripts/check_supported_range.py
"""

from __future__ import annotations

import argparse
import json
import re
import sys
from pathlib import Path

REPO = Path(__file__).resolve().parent.parent
FIXTURE_DIR = "shared/src/commonTest/fixtures/http"
SERVERS_FILE = "shared/src/commonMain/kotlin/com/m57/hermescontrol/data/remote/SupportedServers.kt"
CONST_RE = re.compile(
    r'const\s+val\s+(MIN_SERVER_VERSION|TESTED_THROUGH_VERSION|TESTED_COMMIT|TESTED_IMAGE_DIGEST)\s*=\s*"([^"]*)"'
)
CONSTANTS = (
    "MIN_SERVER_VERSION",
    "TESTED_THROUGH_VERSION",
    "TESTED_COMMIT",
    "TESTED_IMAGE_DIGEST",
)


def parse_version(raw: str) -> tuple[int, int, int] | None:
    parts = raw.strip().split(".")
    if len(parts) not in (2, 3) or any(not part.isdigit() for part in parts):
        return None
    numbers = [int(part) for part in parts] + [0] * (3 - len(parts))
    if numbers == [0, 0, 0]:
        return None
    return (numbers[0], numbers[1], numbers[2])


def expected(root: Path) -> dict[str, str]:
    """Derive the support range independently from recorded fixture provenance."""
    fixture_dir = root / FIXTURE_DIR
    if not fixture_dir.is_dir():
        raise ValueError(f"missing fixture directory {FIXTURE_DIR}")
    versions: dict[str, tuple[int, int, int]] = {}
    records: list[tuple[str, dict]] = []
    for path in sorted(fixture_dir.glob("*.json")):
        data = json.loads(path.read_text(encoding="utf-8"))
        if data.get("recorded") is not True:
            continue
        provenance = data.get("recordedFrom")
        if not isinstance(provenance, dict):
            raise ValueError(f"{path.name}: recorded fixture has no recordedFrom provenance")
        version = provenance.get("version")
        commit = provenance.get("commit")
        if not isinstance(version, str) or not isinstance(commit, str) or not commit.strip():
            raise ValueError(f"{path.name}: recordedFrom needs non-empty version and commit")
        parsed = parse_version(version)
        if parsed is None:
            raise ValueError(f"{path.name}: recordedFrom version {version!r} is not usable semver")
        versions[version] = parsed
        records.append((path.name, provenance))
    if not records:
        raise ValueError("no recorded fixtures carry provenance")

    ordered = sorted(versions, key=lambda value: versions[value])
    tested = ordered[-1]
    tested_records = [provenance for _, provenance in records if provenance["version"] == tested]
    commits = {str(provenance["commit"]) for provenance in tested_records}
    if len(commits) != 1:
        raise ValueError(f"recordedThrough version {tested!r} has ambiguous commits {sorted(commits)}")
    digests = {
        str(provenance["imageDigest"])
        for provenance in tested_records
        if provenance.get("imageDigest")
    }
    if len(digests) > 1:
        raise ValueError(f"recordedThrough version {tested!r} has ambiguous image digests {sorted(digests)}")
    return {
        "MIN_SERVER_VERSION": ordered[0],
        "TESTED_THROUGH_VERSION": tested,
        "TESTED_COMMIT": commits.pop(),
        "TESTED_IMAGE_DIGEST": digests.pop() if digests else "",
    }


def declared(root: Path) -> dict[str, str]:
    path = root / SERVERS_FILE
    if not path.exists():
        raise ValueError(f"{SERVERS_FILE} is missing")
    text = path.read_text(encoding="utf-8")
    out: dict[str, str] = {}
    for name in CONSTANTS:
        # Accept either a single string literal or adjacent concatenated literals
        # (the generator wraps long constants like TESTED_IMAGE_DIGEST).
        match = re.search(
            rf'const\s+val\s+{name}\s*=\s*((?:"[^"]*"\s*\+?\s*)+)',
            text,
        )
        if match:
            out[name] = "".join(re.findall(r'"([^"]*)"', match.group(1)))
    return out


def divergences(root: Path) -> list[str]:
    try:
        want = expected(root)
        have = declared(root)
    except (OSError, ValueError, json.JSONDecodeError) as exc:
        return [str(exc)]
    problems = []
    for name in CONSTANTS:
        if name not in have:
            problems.append(f"{name} is missing from {SERVERS_FILE}")
        elif have[name] != want[name]:
            problems.append(f"{name}: declared {have[name]!r}, provenance expects {want[name]!r}")
    return problems


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--repo-root", default=REPO)
    args = parser.parse_args()
    problems = divergences(Path(args.repo_root).resolve())
    if problems:
        print("FAIL SupportedServers diverges from recorded fixture provenance:")
        for problem in problems:
            print(f"  {problem}")
        print("Rerun `python3 tools/gen-rpc-fixtures.py http-fixtures`; never hand-edit the constants.")
        return 1
    print("OK SupportedServers matches recorded fixture provenance")
    return 0


if __name__ == "__main__":
    sys.exit(main())
