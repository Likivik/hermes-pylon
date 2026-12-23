#!/usr/bin/env python3
"""Unit tests for deterministic selection helpers in tools/gen-rpc-fixtures.py."""

from __future__ import annotations

import importlib.util
import pathlib
import sys
import unittest

TOOLS = pathlib.Path(__file__).resolve().parent
sys.path.insert(0, str(TOOLS))


def _load(module_name: str, filename: str):
    spec = importlib.util.spec_from_file_location(module_name, TOOLS / filename)
    assert spec and spec.loader
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


gen = _load("gen_rpc_fixtures", "gen-rpc-fixtures.py")


class SelectionTest(unittest.TestCase):
    def test_select_session_picks_fixed_title_from_shuffled_rows(self) -> None:
        rows = [
            {"id": "b", "title": "Overnight build triage"},
            {"id": "a", "title": gen.SEED_SESSION_TITLE},
            {"id": "c", "title": "Wasm boot guard"},
        ]
        self.assertEqual("a", gen.select_session(rows))
        self.assertEqual("a", gen.select_session(list(reversed(rows))))

    def test_select_session_missing_fixed_title_fails(self) -> None:
        with self.assertRaises(SystemExit) as ctx:
            gen.select_session([{"id": "b", "title": "Other"}])
        self.assertIn(gen.SEED_SESSION_TITLE, str(ctx.exception))

    def test_select_session_duplicate_title_fails_loudly(self) -> None:
        rows = [
            {"id": "a", "title": gen.SEED_SESSION_TITLE},
            {"id": "b", "title": gen.SEED_SESSION_TITLE},
        ]
        with self.assertRaises(SystemExit):
            gen.select_session(rows)

    def test_select_cron_jobs_uses_fixed_names_not_row_order(self) -> None:
        rows = [
            {"id": "j2", "name": "weekly-report"},
            {"id": "j1", "name": "daily-digest"},
            {"id": "j3", "name": "other"},
        ]
        self.assertEqual(("j1", "j2"), gen.select_cron_jobs(rows))
        self.assertEqual(("j1", "j2"), gen.select_cron_jobs(list(reversed(rows))))

    def test_select_cron_jobs_missing_fixed_job_fails(self) -> None:
        with self.assertRaises(SystemExit) as ctx:
            gen.select_cron_jobs([{"id": "j1", "name": "daily-digest"}])
        self.assertIn("weekly-report", str(ctx.exception))


if __name__ == "__main__":
    unittest.main()
