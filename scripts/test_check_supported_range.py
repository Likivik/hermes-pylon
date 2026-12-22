#!/usr/bin/env python3
"""The supported-range guard fails when constants drift from fixture provenance."""

from __future__ import annotations

import json
import tempfile
import unittest
from pathlib import Path

from check_supported_range import divergences

SERVERS = "shared/src/commonMain/kotlin/com/m57/hermescontrol/data/remote/SupportedServers.kt"
FIXTURE = "shared/src/commonTest/fixtures/http/a.json"


def write_fixture(root: Path, provenance: dict, recorded: bool = True) -> None:
    path = root / FIXTURE
    path.parent.mkdir(parents=True, exist_ok=True)
    payload = {
        "id": "a",
        "recorded": recorded,
        "recordedFrom": provenance,
    }
    path.write_text(json.dumps(payload), encoding="utf-8")


def write_servers(root: Path, **constants: str) -> None:
    path = root / SERVERS
    path.parent.mkdir(parents=True, exist_ok=True)
    lines = ["object SupportedServers {"]
    for name, value in constants.items():
        lines.append(f'    const val {name} = "{value}"')
    lines.append("}")
    path.write_text("\n".join(lines) + "\n", encoding="utf-8")


def clean_constants() -> dict[str, str]:
    return {
        "MIN_SERVER_VERSION": "1.0.8",
        "TESTED_THROUGH_VERSION": "1.0.8",
        "TESTED_COMMIT": "a6a705983d77be85fa50121eb5f7768f4f6c321d",
        "TESTED_IMAGE_DIGEST": "",
    }


class SupportedRangeTest(unittest.TestCase):
    def test_clean_tree_passes(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            write_fixture(
                root,
                {
                    "version": "1.0.8",
                    "commit": "a6a705983d77be85fa50121eb5f7768f4f6c321d",
                },
            )
            write_servers(root, **clean_constants())
            self.assertEqual([], divergences(root))

    def test_floor_divergence_fails(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            write_fixture(root, {"version": "1.0.8", "commit": "a6a705983d77be85fa50121eb5f7768f4f6c321d"})
            write_servers(root, **{**clean_constants(), "MIN_SERVER_VERSION": "1.0.6"})
            problems = divergences(root)
            self.assertEqual(1, len(problems))
            self.assertIn("MIN_SERVER_VERSION", problems[0])

    def test_commit_divergence_fails(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            write_fixture(root, {"version": "1.0.8", "commit": "a6a705983d77be85fa50121eb5f7768f4f6c321d"})
            write_servers(root, **{**clean_constants(), "TESTED_COMMIT": "deadbeef"})
            problems = divergences(root)
            self.assertEqual(1, len(problems))
            self.assertIn("TESTED_COMMIT", problems[0])

    def test_recorded_fixture_without_provenance_fails(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            path = root / FIXTURE
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(json.dumps({"id": "a", "recorded": True}), encoding="utf-8")
            write_servers(root, **clean_constants())
            problems = divergences(root)
            self.assertEqual(1, len(problems))
            self.assertIn("recordedFrom", problems[0])

    def test_unparseable_provenance_version_fails(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            write_fixture(root, {"version": "0.0.0", "commit": "abc"})
            write_servers(root, **clean_constants())
            problems = divergences(root)
            self.assertEqual(1, len(problems))
            self.assertIn("0.0.0", problems[0])

    def test_missing_constant_fails(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            write_fixture(root, {"version": "1.0.8", "commit": "a6a705983d77be85fa50121eb5f7768f4f6c321d"})
            constants = clean_constants()
            del constants["TESTED_IMAGE_DIGEST"]
            write_servers(root, **constants)
            problems = divergences(root)
            self.assertEqual(1, len(problems))
            self.assertIn("TESTED_IMAGE_DIGEST", problems[0])


if __name__ == "__main__":
    unittest.main()
