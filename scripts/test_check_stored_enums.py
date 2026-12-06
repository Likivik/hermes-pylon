#!/usr/bin/env python3
"""Unit tests for check_stored_enums.py."""

import tempfile
import unittest
from pathlib import Path

from check_stored_enums import SHARED, STATE, check


def _repo(fields: str, enums: list[tuple[str, str]]) -> Path:
    """A throwaway repo whose ServerStoreState and enums sit where the checker looks."""
    root = Path(tempfile.mkdtemp())
    state = root / STATE
    state.parent.mkdir(parents=True)
    state.write_text(
        "package x\n\nclass ServerStoreState(\n" + fields + ")\n", encoding="utf-8"
    )
    for name, filename in enums:
        enum_file = root / SHARED / filename
        enum_file.parent.mkdir(parents=True, exist_ok=True)
        enum_file.write_text(f"package x\n\nenum class {name} {{ A, B }}\n", encoding="utf-8")
    return root


class CheckStoredEnumsTest(unittest.TestCase):
    def test_a_raw_enum_field_is_reported(self):
        root = _repo("    val theme: Theme = Theme.A,\n", [("Theme", "Theme.kt")])
        self.assertEqual([f"{STATE}:theme"], check(root))

    def test_an_annotated_enum_field_passes(self):
        root = _repo(
            "    @Serializable(with = ThemeSerializer::class)\n"
            "    val theme: Theme = Theme.A,\n",
            [("Theme", "Theme.kt")],
        )
        self.assertEqual([], check(root))

    def test_a_plain_string_field_is_ignored(self):
        root = _repo('    val language: String = "system",\n', [("Theme", "Theme.kt")])
        self.assertEqual([], check(root))


if __name__ == "__main__":
    unittest.main()
