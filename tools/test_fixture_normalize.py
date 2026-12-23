#!/usr/bin/env python3
"""Unit tests for tools/fixture_normalize.py.

Run with either:
    python3 -m unittest discover -s tools -p 'test_*.py'
    python3 tools/test_fixture_normalize.py
"""

from __future__ import annotations

import base64
import copy
import json
import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import fixture_normalize as norm  # noqa: E402


class NormalizeBodyTest(unittest.TestCase):
    def test_scrubs_ids_consistently_and_preserves_structure(self) -> None:
        body = {
            "id": "session-abc",
            "parent_session_id": "root-1",
            "last_session": {"id": "session-abc", "last_active": 1718449200},
            "ok": True,
        }
        out = norm.normalize_body(body)
        self.assertEqual(set(out), set(body))
        self.assertIsInstance(out["id"], str)
        self.assertTrue(out["id"].startswith("scrubbed-id-"))
        # Repeated ids keep a shared placeholder so cross-references stay visible.
        self.assertEqual(out["last_session"]["id"], out["id"])
        self.assertNotEqual(out["parent_session_id"], out["id"])
        self.assertEqual(out["last_session"]["last_active"], 0)
        self.assertTrue(out["ok"])

    def test_scrubs_timestamps_preserving_types(self) -> None:
        body = {
            "created_at": "2026-06-15T10:00:00Z",
            "started_at": 1718445600.0,
            "mtime": 1718449200,
            "timestamp": "1718000000",
            "next_run": None,
        }
        out = norm.normalize_body(body)
        self.assertEqual(out["created_at"], norm.FIXED_TIMESTAMP_STRING)
        self.assertEqual(out["started_at"], 0.0)
        self.assertIsInstance(out["started_at"], float)
        self.assertEqual(out["mtime"], 0)
        self.assertIsInstance(out["mtime"], int)
        self.assertEqual(out["timestamp"], "0")
        self.assertIsNone(out["next_run"])

    def test_scrubs_counters_and_hashes(self) -> None:
        body = {
            "total": 12,
            "message_count": 42,
            "usage": {"input_tokens": 10, "output_tokens": 5},
            "messages": 345,
            "etag": "abc123",
            "skin_etag": "def456",
            "runtime_revision": 4,
        }
        out = norm.normalize_body(body)
        self.assertEqual(out["total"], 0)
        self.assertEqual(out["message_count"], 0)
        self.assertEqual(out["messages"], 0)
        self.assertEqual(out["usage"], {"input_tokens": 0, "output_tokens": 0})
        self.assertTrue(out["etag"].startswith("scrubbed-hash-"))
        self.assertNotEqual(out["etag"], out["skin_etag"])
        self.assertEqual(out["runtime_revision"], 0)

    def test_counter_key_with_list_value_recurses_instead_of_wiping(self) -> None:
        body = {"messages": [{"role": "user", "content": "hi", "message_uid": "m-1"}]}
        out = norm.normalize_body(body)
        self.assertEqual(len(out["messages"]), 1)
        self.assertEqual(out["messages"][0]["role"], "user")
        self.assertEqual(out["messages"][0]["content"], "hi")
        self.assertTrue(out["messages"][0]["message_uid"].startswith("scrubbed-id-"))

    def test_error_envelope_preserved_verbatim(self) -> None:
        for body in (
            {"detail": "invalid password"},
            {"detail": "revision_conflict"},
            {"detail": "Unauthorized"},
            {"error": "gateway_not_ready", "state": "starting"},
        ):
            self.assertEqual(norm.normalize_body(body), body)

    def test_does_not_mutate_input(self) -> None:
        body = {"id": "x", "created_at": "2026-01-01T00:00:00Z", "nested": [{"mtime": 5}]}
        original = copy.deepcopy(body)
        out = norm.normalize_body(body)
        self.assertEqual(body, original)
        self.assertIsNot(out, body)

    def test_non_volatile_business_fields_stay(self) -> None:
        body = {
            "name": "default",
            "title": "Chat about APIs",
            "status": "active",
            "provider": "openai",
            "is_default": True,
            "profiles": [{"name": "seed-bot", "has_env": True}],
        }
        self.assertEqual(norm.normalize_body(body), body)


class SkeletonAndRoleTest(unittest.TestCase):
    def test_skeleton_preserves_keys_types_and_list_lengths(self) -> None:
        value = {"id": "x", "count": 3, "ok": True, "ratio": 1.5, "items": [1, "a"], "none": None}
        skel = norm.skeleton(value)
        self.assertEqual({"object": {"id": "str", "count": "int", "ok": "bool", "ratio": "float", "items": {"array": ["int", "str"]}, "none": "null"}}, skel)
        changed = dict(value)
        changed["items"] = [1]
        self.assertNotEqual(skel, norm.skeleton(changed))
        changed = dict(value)
        changed["count"] = "3"
        self.assertNotEqual(skel, norm.skeleton(changed))

    def test_replay_epoch_authority_epoch_execution_generation_are_scrubbed(self) -> None:
        body = {
            "replay_epoch": "fb545f43545545cab506aa7a0a6e4b48",
            "epoch": "fb545f43545545cab506aa7a0a6e4b48",
            "authority_epoch": 22,
            "execution_generation": 4,
        }
        out = norm.normalize_body(body)
        self.assertTrue(out["replay_epoch"].startswith("scrubbed-hash-"))
        self.assertEqual(out["replay_epoch"], out["epoch"])
        self.assertEqual(out["authority_epoch"], 0)
        self.assertEqual(out["execution_generation"], 0)

    def test_frame_kind_derives_session_info_shapes(self) -> None:
        full = {
            "method": "event",
            "params": {"type": "session.info", "payload": {"source": "gui", "api_mode": "chat_completions"}},
        }
        runtime = {
            "method": "event",
            "params": {
                "type": "session.info",
                "payload": {"stored_session_id": "s", "pending": [], "queue_held": False, "running": False},
            },
        }
        ready = {"method": "event", "params": {"type": "gateway.ready", "payload": {}}}
        replay = {"id": "1", "result": {"events": [], "latest_seq": 1}}
        self.assertEqual("session.info.full", norm.frame_kind(full))
        self.assertEqual("session.info.runtime.idle", norm.frame_kind(runtime))
        pending = {
            "method": "event",
            "params": {
                "type": "session.info",
                "admission_id": "adm-1",
                "payload": {"stored_session_id": "s", "pending": [{"id": "p"}], "running": True},
            },
        }
        self.assertEqual("session.info.runtime.pending", norm.frame_kind(pending))
        self.assertEqual("gateway.ready", norm.frame_kind(ready))
        self.assertEqual("session.events.since.result", norm.frame_kind(replay))


class EnvelopeTest(unittest.TestCase):
    def fixture(self) -> dict:
        return {
            "id": "sessions.get",
            "method": "GET",
            "path_template": "/api/sessions/{session_id}",
            "request": "GET /api/sessions/session-abc",
            "status": 200,
            "gateway_version": "synthetic",
            "source": "mockwebserver",
            "shape": "object",
            "body": {"id": "session-abc"},
        }

    def test_build_envelope_stamps_provenance_and_scrubs(self) -> None:
        envelope = norm.build_envelope(
            self.fixture(),
            status=200,
            body={"id": "real-session", "created_at": "2026-12-22T00:00:00Z"},
            recorded_from={
                "version": "1.0.8",
                "commit": "a6a70598",
                "imageDigest": "sha256:9e2becbb",
            },
        )
        self.assertTrue(envelope["recorded"])
        self.assertEqual(
            envelope["recordedFrom"],
            {"version": "1.0.8", "commit": "a6a70598", "imageDigest": "sha256:9e2becbb"},
        )
        self.assertEqual(envelope["gateway_version"], "1.0.8")
        self.assertEqual(envelope["source"], "recorded")
        self.assertEqual(envelope["status"], 200)
        self.assertEqual(envelope["request"], "GET /api/sessions/session-abc")
        self.assertTrue(envelope["body"]["id"].startswith("scrubbed-id-"))
        self.assertEqual(envelope["body"]["created_at"], norm.FIXED_TIMESTAMP_STRING)

    def test_build_envelope_omits_image_digest_when_absent(self) -> None:
        envelope = norm.build_envelope(
            self.fixture(),
            status=200,
            body={},
            recorded_from={"version": "1.0.8", "commit": "a6a70598", "imageDigest": None},
        )
        self.assertEqual(envelope["recordedFrom"], {"version": "1.0.8", "commit": "a6a70598"})

    def test_shape_tracks_live_body_except_any(self) -> None:
        fixture = self.fixture()
        self.assertEqual(norm.shape_for({"ok": True}, fixture["shape"]), "object")
        self.assertEqual(norm.shape_for([1, 2], fixture["shape"]), "list")
        self.assertEqual(norm.shape_for("", fixture["shape"]), "any")
        self.assertEqual(norm.shape_for({"bytes": "aGk="}, "any"), "any")
        self.assertEqual(norm.shape_for("detail", "object"), "any")

    def test_decode_response_variants(self) -> None:
        self.assertEqual(norm.decode_response(b"", "application/json", 204), "")
        self.assertEqual(
            norm.decode_response(b'{"ok":true}', "application/json", 200), {"ok": True}
        )
        raw = b"\x89PNG\r\n\x1a\n" + b"\xff" * 8
        decoded = norm.decode_response(raw, "application/octet-stream", 200)
        self.assertEqual(decoded, {"bytes": base64.b64encode(raw).decode("ascii")})
        self.assertEqual(
            norm.decode_response(b'{"detail":"no"}', "application/json", 401),
            {"detail": "no"},
        )

    def test_envelope_json_is_pretty_with_trailing_newline(self) -> None:
        envelope = norm.build_envelope(
            self.fixture(),
            status=200,
            body={"ok": True},
            recorded_from={"version": "1.0.8", "commit": "c"},
        )
        text = norm.envelope_json(envelope)
        self.assertTrue(text.endswith("\n"))
        self.assertEqual(json.loads(text), envelope)
        self.assertIn('\n  "id": "sessions.get"', text)


if __name__ == "__main__":
    unittest.main()
