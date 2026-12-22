#!/usr/bin/env python3
"""Unit tests for tools/check_recorded_drift.py."""

from __future__ import annotations

import json
import pathlib
import sys
import tempfile
import unittest

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import check_recorded_drift  # noqa: E402


def _write(path: pathlib.Path, data: dict) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data), encoding="utf-8")


def _http_fixture(body: dict, version: str = "1.0.8", commit: str = "abc") -> dict:
    return {
        "id": "sessions.get",
        "method": "GET",
        "path_template": "/api/sessions/{session_id}",
        "status": 200,
        "shape": "object",
        "source": "recorded",
        "recorded": True,
        "recordedFrom": {"version": version, "commit": commit},
        "body": body,
    }


def _ws_fixture(event_type: str) -> dict:
    return {
        "id": f"{event_type}.event",
        "scenario": "ready",
        "source": "recorded",
        "recorded": True,
        "recordedFrom": {"version": "1.0.8", "commit": "abc"},
        "frame": {"jsonrpc": "2.0", "method": "event", "params": {"type": event_type, "payload": {}}},
    }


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


if __name__ == "__main__":
    unittest.main()
