#!/usr/bin/env python3
"""Unit tests for tools/check_recorded_drift.py.

Covers identity matching by (scenario, frame_kind), two-tier skeleton + value
comparison, the named volatile telemetry allowlist, and synthetic schema/status
mutations that must always fail.
"""

from __future__ import annotations

import json
import pathlib
import shutil
import sys
import tempfile
import unittest

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import check_recorded_drift  # noqa: E402


def _write(path: pathlib.Path, data: dict) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data), encoding="utf-8")


def _http_fixture(
    body: object,
    fixture_id: str = "sessions.get",
    version: str = "1.0.8",
    commit: str = "abc",
) -> dict:
    return {
        "id": fixture_id,
        "method": "GET",
        "path_template": "/api/sessions/{session_id}",
        "request": "GET /api/sessions/session-abc",
        "status": 200,
        "shape": "object" if isinstance(body, dict) else "list" if isinstance(body, list) else "any",
        "source": "recorded",
        "recorded": True,
        "recordedFrom": {"version": version, "commit": commit},
        "body": body,
    }


def _ws_fixture(
    event_type: str,
    payload: dict | None = None,
    *,
    scenario: str = "ready",
    frame_kind: str | None = None,
    fixture_id: str | None = None,
) -> dict:
    data = {
        "id": fixture_id or f"{event_type}.event",
        "scenario": scenario,
        "source": "recorded",
        "recorded": True,
        "recordedFrom": {"version": "1.0.8", "commit": "abc"},
        "frame": {
            "jsonrpc": "2.0",
            "method": "event",
            "params": {"type": event_type, "payload": payload or {}},
        },
    }
    if frame_kind is not None:
        data["frame_kind"] = frame_kind
    return data


class CheckRecordedDriftTest(unittest.TestCase):
    def _tree(self) -> tuple[tempfile.TemporaryDirectory, pathlib.Path, pathlib.Path]:
        tmp = tempfile.TemporaryDirectory()
        root = pathlib.Path(tmp.name)
        fixtures = root / "committed"
        staged = root / "staged"
        _write(fixtures / "http" / "sessions.get.json", _http_fixture({"session_id": "scrubbed-id-1"}))
        _write(staged / "http" / "sessions.get.json", _http_fixture({"session_id": "scrubbed-id-1"}))
        _write(fixtures / "ws" / "gateway.ready.event.json", _ws_fixture("gateway.ready"))
        _write(staged / "ws" / "ready" / "001.gateway.ready.json", _ws_fixture("gateway.ready"))
        return tmp, staged, fixtures

    def _with_status(self, body_committed: dict, body_staged: dict, volatility: dict | None = None):
        tmp = self._tree()
        tmpdir, staged, fixtures = tmp
        self.addCleanup(tmpdir.cleanup)
        vol_path = pathlib.Path(tmpdir.name) / "volatility.json"
        _write(
            fixtures / "http" / "status.get.json",
            _http_fixture(body_committed, fixture_id="status.get"),
        )
        _write(
            staged / "http" / "status.get.json",
            _http_fixture(body_staged, fixture_id="status.get"),
        )
        if volatility is not None:
            vol_path.write_text(json.dumps({"fixtures": volatility}), encoding="utf-8")
        return staged, fixtures, vol_path

    def test_identical_scaffold_is_clean(self) -> None:
        tmp, staged, fixtures = self._tree()
        try:
            report = check_recorded_drift.compare(staged, fixtures)
            self.assertEqual([], report["unexplained"])
            self.assertEqual([], report["missing"])
            self.assertEqual(2, len(report["checked"]))
        finally:
            tmp.cleanup()

    def test_same_provenance_different_body_is_unexplained_drift(self) -> None:
        tmp, staged, fixtures = self._tree()
        try:
            _write(
                staged / "http" / "sessions.get.json",
                _http_fixture({"session_id": "scrubbed-id-1", "running": True}),
            )
            report = check_recorded_drift.compare(staged, fixtures)
            self.assertEqual(["sessions.get"], report["unexplained"])
        finally:
            tmp.cleanup()

    def test_changed_provenance_is_reported_not_unexplained(self) -> None:
        tmp, staged, fixtures = self._tree()
        try:
            _write(
                staged / "http" / "sessions.get.json",
                _http_fixture(
                    {"session_id": "scrubbed-id-1", "running": True},
                    version="1.0.9",
                    commit="def",
                ),
            )
            report = check_recorded_drift.compare(staged, fixtures)
            self.assertEqual([], report["unexplained"])
            self.assertEqual(["sessions.get"], report["provenance_changed"])
        finally:
            tmp.cleanup()

    # --- D2.2 two-tier comparison + volatility policy -------------------------------

    def test_added_key_inside_scrubbed_field_fails(self) -> None:
        staged, fixtures, vol_path = self._with_status(
            {"usage": {"input_tokens": 10, "output_tokens": 5}},
            {"usage": {"input_tokens": 20, "output_tokens": 5, "extra": 1}},
        )
        report = check_recorded_drift.compare(staged, fixtures, vol_path)
        self.assertIn("status.get", report["unexplained"])
        self.assertIn("schema:", " ".join(report["details"]["status.get"]))

    def test_removed_key_fails_even_at_volatile_path(self) -> None:
        staged, fixtures, vol_path = self._with_status(
            {"disk": {"used_percent": 1.0, "total_mb": 100}},
            {"disk": {"used_percent": 2.0}},
            {"status.get": {"/disk/used_percent": "live"}},
        )
        report = check_recorded_drift.compare(staged, fixtures, vol_path)
        self.assertIn("status.get", report["unexplained"])

    def test_type_change_in_replay_epoch_fails(self) -> None:
        staged, fixtures, vol_path = self._with_status(
            {"replay_epoch": "abcdef0123456789"},
            {"replay_epoch": 5},
        )
        report = check_recorded_drift.compare(staged, fixtures, vol_path)
        self.assertIn("status.get", report["unexplained"])

    def test_enum_or_status_change_in_status_get_fails(self) -> None:
        staged, fixtures, vol_path = self._with_status(
            {"overall": "ok", "disk": {"used_percent": 1.0}},
            {"overall": "degraded", "disk": {"used_percent": 99.0}},
            {"status.get": {"/disk/used_percent": "live host filesystem usage percent"}},
        )
        report = check_recorded_drift.compare(staged, fixtures, vol_path)
        self.assertIn("status.get", report["unexplained"])
        self.assertTrue(
            any("/overall" in d for d in report["details"]["status.get"]),
            report["details"]["status.get"],
        )

    def test_changed_volatile_telemetry_value_passes(self) -> None:
        staged, fixtures, vol_path = self._with_status(
            {"overall": "ok", "memory": {"gateway_rss_mb": 100, "system_total_mb": 2048}},
            {"overall": "ok", "memory": {"gateway_rss_mb": 250, "system_total_mb": 4096}},
            {
                "status.get": {
                    "/memory/gateway_rss_mb": "live RSS sample",
                    "/memory/system_total_mb": "live host total",
                }
            },
        )
        report = check_recorded_drift.compare(staged, fixtures, vol_path)
        self.assertEqual([], report["unexplained"])

    def test_type_change_at_volatile_path_still_fails(self) -> None:
        staged, fixtures, vol_path = self._with_status(
            {"disk": {"used_percent": 1.0}},
            {"disk": {"used_percent": "1.0"}},
            {"status.get": {"/disk/used_percent": "live"}},
        )
        report = check_recorded_drift.compare(staged, fixtures, vol_path)
        self.assertIn("status.get", report["unexplained"])

    def test_list_length_change_fails_unless_list_is_volatile(self) -> None:
        tmp = self._tree()
        tmpdir, staged, fixtures = tmp
        self.addCleanup(tmpdir.cleanup)
        vol_path = pathlib.Path(tmpdir.name) / "volatility.json"
        vol_path.write_text(json.dumps({"fixtures": {}}), encoding="utf-8")
        _write(
            fixtures / "http" / "cron.jobs.list.json",
            _http_fixture([{"id": "scrubbed-id-1"}], fixture_id="cron.jobs.list"),
        )
        _write(
            staged / "http" / "cron.jobs.list.json",
            _http_fixture(
                [{"id": "scrubbed-id-1"}, {"id": "scrubbed-id-2"}],
                fixture_id="cron.jobs.list",
            ),
        )
        report = check_recorded_drift.compare(staged, fixtures, vol_path)
        self.assertIn("cron.jobs.list", report["unexplained"])

        vol_path.write_text(
            json.dumps({"fixtures": {"cron.jobs.list": {"/": "declared volatile list"}}}),
            encoding="utf-8",
        )
        report = check_recorded_drift.compare(staged, fixtures, vol_path)
        self.assertEqual([], report["unexplained"])

    def test_no_schema_only_policy_for_listed_fixture(self) -> None:
        staged, fixtures, vol_path = self._with_status(
            {"overall": "ok", "disk": {"used_percent": 1.0}},
            {"overall": "ok", "disk": {"used_percent": 50.0}, "unexpected": True},
            {"status.get": {"/disk/used_percent": "live"}},
        )
        report = check_recorded_drift.compare(staged, fixtures, vol_path)
        self.assertIn("status.get", report["unexplained"])

    def test_explain_prints_json_pointer_diffs(self) -> None:
        staged, fixtures, vol_path = self._with_status(
            {"overall": "ok"},
            {"overall": "degraded"},
        )
        report = check_recorded_drift.compare(staged, fixtures, vol_path, explain=True)
        text = check_recorded_drift.render_report(report, explain=True)
        self.assertIn("/overall", text)
        self.assertIn("value 'ok' -> 'degraded'", text)

    def test_two_identical_staged_trees_compare_clean(self) -> None:
        tmp = self._tree()
        tmpdir, staged_a, fixtures = tmp
        self.addCleanup(tmpdir.cleanup)
        staged_b = pathlib.Path(tmpdir.name) / "staged-b"
        shutil.copytree(staged_a, staged_b)
        # A structured fixture tree layout (ws/<fixture>.json) for the comparison base.
        shutil.copyfile(
            staged_b / "ws" / "ready" / "001.gateway.ready.json",
            staged_b / "ws" / "gateway.ready.event.json",
        )
        report = check_recorded_drift.compare(staged_a, staged_b)
        self.assertEqual([], report["unexplained"])
        self.assertEqual([], report["missing"])
        self.assertEqual(2, len(report["checked"]))
        self.assertEqual([], check_recorded_drift.compare(staged_b, staged_a)["unexplained"])

    # --- D2.1 WS frame identity matching ---------------------------------------------

    def _ws_shapes_tree(self):
        tmp = tempfile.TemporaryDirectory()
        root = pathlib.Path(tmp.name)
        fixtures = root / "committed"
        staged = root / "staged"
        full = {"source": "gui", "model": "stub-1", "api_mode": "chat_completions", "cwd": "/opt/data"}
        runtime = {
            "stored_session_id": "s1",
            "pending": [],
            "queue_held": False,
            "running": False,
            "revision": 0,
        }
        _write(
            fixtures / "ws" / "session.info.full.event.json",
            _ws_fixture(
                "session.info",
                full,
                scenario="turn",
                frame_kind="session.info.full",
                fixture_id="session.info.full.event",
            ),
        )
        _write(
            fixtures / "ws" / "session.info.runtime.event.json",
            _ws_fixture(
                "session.info",
                runtime,
                scenario="turn",
                frame_kind="session.info.runtime",
                fixture_id="session.info.runtime.event",
            ),
        )
        return tmp, staged, fixtures, full, runtime

    def test_scenario_with_both_session_info_shapes_matches_each_role(self) -> None:
        tmp, staged, fixtures, full, runtime = self._ws_shapes_tree()
        try:
            _write(
                staged / "ws" / "turn" / "004.session.info.json",
                _ws_fixture(
                    "session.info", full, scenario="turn", frame_kind="session.info.full",
                    fixture_id="turn.004.session.info",
                ),
            )
            _write(
                staged / "ws" / "turn" / "005.session.info.json",
                _ws_fixture(
                    "session.info", runtime, scenario="turn", frame_kind="session.info.runtime",
                    fixture_id="turn.005.session.info",
                ),
            )
            report = check_recorded_drift.compare(staged, fixtures)
            self.assertEqual([], report["unexplained"])
            self.assertEqual([], report["missing"])
            self.assertEqual("turn.004.session.info", report["matched"]["session.info.full.event"])
            self.assertEqual("turn.005.session.info", report["matched"]["session.info.runtime.event"])
        finally:
            tmp.cleanup()

    def test_swapped_role_metadata_fails(self) -> None:
        tmp, staged, fixtures, full, runtime = self._ws_shapes_tree()
        try:
            # Roles swapped: the lean runtime shape claims the full role, the full shape
            # claims the runtime role, so neither committed fixture matches its shape.
            _write(
                staged / "ws" / "turn" / "004.session.info.json",
                _ws_fixture(
                    "session.info", runtime, scenario="turn", frame_kind="session.info.full",
                    fixture_id="turn.004.session.info",
                ),
            )
            _write(
                staged / "ws" / "turn" / "005.session.info.json",
                _ws_fixture(
                    "session.info", full, scenario="turn", frame_kind="session.info.runtime",
                    fixture_id="turn.005.session.info",
                ),
            )
            report = check_recorded_drift.compare(staged, fixtures)
            self.assertEqual([], report["missing"])
            self.assertIn("session.info.runtime.event", report["unexplained"])
            self.assertIn("session.info.full.event", report["unexplained"])
        finally:
            tmp.cleanup()

    def test_missing_role_fails(self) -> None:
        tmp, staged, fixtures, full, runtime = self._ws_shapes_tree()
        try:
            _write(
                staged / "ws" / "turn" / "004.session.info.json",
                _ws_fixture(
                    "session.info", full, scenario="turn", frame_kind="session.info.full",
                    fixture_id="turn.004.session.info",
                ),
            )
            report = check_recorded_drift.compare(staged, fixtures)
            self.assertEqual(["session.info.runtime.event"], report["missing"])
        finally:
            tmp.cleanup()


class OptionalPathTest(unittest.TestCase):
    def test_optional_envelope_key_presence_may_differ(self) -> None:
        committed = {"params": {"admission_id": "adm-1", "type": "session.info", "payload": {"running": True}}}
        captured = {"params": {"type": "session.info", "payload": {"running": True}}}
        self.assertEqual([], check_recorded_drift.compare_body(committed, captured, set(), {"/params/admission_id"}))
        self.assertTrue(check_recorded_drift.compare_body(committed, captured, set(), set()))
        wrong_type = {"params": {"admission_id": 7, "type": "session.info", "payload": {"running": True}}}
        self.assertTrue(check_recorded_drift.compare_body(committed, wrong_type, set(), {"/params/admission_id"}))


if __name__ == "__main__":
    unittest.main()
