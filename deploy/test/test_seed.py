#!/usr/bin/env python3
"""The seed must survive one broken domain.

A seed that died in `profiles` never reached `sessions`, and the only symptom was an empty session
rail in the app: no error on screen, no clue in the log unless you read the last line. These tests
pin the two behaviours that prevent it — a failed domain is reported and skipped, and the domains
after it still run.
"""

from __future__ import annotations

import contextlib
import importlib
import io
import json
import os
import unittest
from unittest import mock

os.environ.setdefault("PYLON_TEST_TOKEN", "test-token")
seed = importlib.import_module("seed")


def run_main(domains: list[str], extra: dict | None = None) -> tuple[str, int]:
    """Run main() over the given domains and return (stdout, exit code)."""
    out = io.StringIO()
    code = 0
    with mock.patch.object(seed, "SEEDS", {**seed_map(), **(extra or {})}), \
            mock.patch.object(seed.sys, "argv", ["seed.py", *domains]), \
            contextlib.redirect_stdout(out):
        try:
            seed.main()
        except SystemExit as exc:
            code = exc.code if isinstance(exc.code, int) else 1
    return out.getvalue(), code


def seed_map():
    calls: list[str] = []

    def ok(name: str):
        def run():
            calls.append(name)
            return 1
        return run

    def boom(name: str):
        def run():
            calls.append(name)
            raise SystemExit(f"{name} is broken")
        return run

    return {
        "first": ok("first"),
        "broken": boom("broken"),
        "last": ok("last"),
    }


class SeedResilienceTest(unittest.TestCase):
    def test_a_broken_domain_does_not_stop_the_ones_after_it(self) -> None:
        out, code = run_main(["first", "broken", "last"])
        self.assertIn("seeded first: 1", out)
        self.assertIn("FAILED broken: broken is broken", out)
        self.assertIn("seeded last: 1", out)
        self.assertEqual(code, 1, "a run with a failed domain must still exit non-zero")

    def test_a_clean_run_exits_zero_and_reports_counts(self) -> None:
        out, code = run_main(["first", "last"])
        self.assertEqual(code, 0)
        self.assertIn('"first": 1', out)
        self.assertNotIn("FAILED", out)

    def test_an_unexpected_exception_is_reported_not_raised(self) -> None:
        def explode() -> int:
            raise ValueError("socket closed")

        out, code = run_main(["oops"], extra={"oops": explode})
        self.assertIn("FAILED oops: ValueError: socket closed", out)
        self.assertEqual(code, 1)


class SeedProfilesTest(unittest.TestCase):
    """The gateway answers 400 for "built-in" and "already exists"; both mean the profile is there."""

    def test_absent_profile_is_created(self) -> None:
        seen: list[tuple[str, str]] = []

        def call(method: str, path: str, body=None):
            seen.append((method, path))
            if method == "GET":
                return 200, {"profiles": [{"name": "default"}]}
            return 200, {"ok": True}

        with mock.patch.object(seed, "call", call):
            self.assertEqual(seed.seed_profiles(), 2)
        self.assertIn(("POST", "api/profiles"), seen)

    def test_existing_profiles_are_not_posted_again(self) -> None:
        posted: list[str] = []

        def call(method: str, path: str, body=None):
            if method == "GET":
                return 200, {"profiles": [{"name": "default"}, {"name": "seed-bot"}]}
            posted.append(str(body))
            return 200, {"ok": True}

        with mock.patch.object(seed, "call", call):
            self.assertEqual(seed.seed_profiles(), 2)
        self.assertEqual(posted, [], "nothing to create when both profiles are present")

    def test_a_400_that_is_not_about_existence_still_fails(self) -> None:
        def call(method: str, path: str, body=None):
            if method == "GET":
                return 200, {"profiles": []}
            return 400, {"detail": "invalid profile name"}

        with mock.patch.object(seed, "call", call):
            with self.assertRaises(SystemExit):
                seed.seed_profiles()


class SeedKanbanTest(unittest.TestCase):
    def test_absent_board_and_task_are_created(self) -> None:
        seen: list[tuple[str, str]] = []

        def call(method: str, path: str, body=None):
            seen.append((method, path))
            if path == "api/plugins/kanban/boards":
                return 200, {"boards": []}
            if path.startswith("api/plugins/kanban/board?board="):
                return 200, {"columns": [{"tasks": []}]}
            return 200, {"ok": True}

        with mock.patch.object(seed, "call", call):
            self.assertEqual(seed.seed_kanban(), 2)
        self.assertIn(("POST", "api/plugins/kanban/boards"), seen)
        self.assertIn(("POST", "api/plugins/kanban/tasks?board=seed-board"), seen)

    def test_existing_board_and_task_are_not_posted_again(self) -> None:
        posted: list[str] = []

        def call(method: str, path: str, body=None):
            if method == "GET" and path == "api/plugins/kanban/boards":
                return 200, {"boards": [{"slug": "seed-board"}]}
            if method == "GET" and path.startswith("api/plugins/kanban/board?board="):
                return 200, {"columns": [{"tasks": [{"title": "Seed task"}]}]}
            posted.append(f"{method} {path}")
            return 200, {"ok": True}

        with mock.patch.object(seed, "call", call):
            self.assertEqual(seed.seed_kanban(), 2)
        self.assertEqual(posted, [], "nothing to create when board and task already exist")


class SeedPluginsTest(unittest.TestCase):
    def test_installed_plugin_is_present_and_absent_plugin_is_not(self) -> None:
        seen: list[tuple[str, str, object]] = []

        def call(method: str, path: str, body=None):
            seen.append((method, path, body))
            if method == "GET" and path == "api/dashboard/plugins":
                return 200, [{"name": "kanban"}, {"name": "hermes-achievements"}]
            return 200, {"ok": True}

        with mock.patch.object(seed, "call", call):
            self.assertEqual(seed.seed_plugins(), 2)
        self.assertIn(("POST", "api/dashboard/plugins/kanban/visibility", {"hidden": False}), seen)

    def test_missing_bundled_plugin_fails(self) -> None:
        def call(method: str, path: str, body=None):
            return 200, [{"name": "hermes-achievements"}]

        with mock.patch.object(seed, "call", call):
            with self.assertRaises(SystemExit):
                seed.seed_plugins()


class SeedCronTest(unittest.TestCase):
    """The endpoint appends, so a second seed used to leave two jobs per name."""

    def test_a_rerun_replaces_its_own_jobs(self) -> None:
        seen: list[tuple[str, str]] = []

        def call(method: str, path: str, body=None):
            seen.append((method, path))
            if method == "GET":
                return 200, [
                    {"id": "a1", "name": "daily-digest"},
                    {"id": "a2", "name": "weekly-report"},
                    {"id": "a3", "name": "interval-digest"},
                ]
            return 200, {"ok": True}

        with mock.patch.object(seed, "call", call):
            self.assertEqual(seed.seed_cron(), 3)

        deletes = [path for method, path in seen if method == "DELETE"]
        self.assertEqual(
            deletes,
            ["api/cron/jobs/a1", "api/cron/jobs/a2", "api/cron/jobs/a3"],
        )
        self.assertEqual(sum(1 for method, _ in seen if method == "POST"), 3)

    def test_other_jobs_are_left_alone(self) -> None:
        seen: list[tuple[str, str]] = []

        def call(method: str, path: str, body=None):
            seen.append((method, path))
            if method == "GET":
                return 200, [{"id": "keep", "name": "human-made-job"}]
            return 200, {"ok": True}

        with mock.patch.object(seed, "call", call):
            seed.seed_cron()
        self.assertFalse([p for m, p in seen if m == "DELETE"], "a foreign job must not be deleted")


if __name__ == "__main__":
    unittest.main()
