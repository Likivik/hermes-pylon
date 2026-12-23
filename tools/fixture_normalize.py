#!/usr/bin/env python3
"""Normalize live HTTP fixture recordings for staging.

Pure standard library. The recorder (`tools/gen-rpc-fixtures.py record`) calls this to
turn a raw gateway response into a deterministic fixture envelope: volatile values are
replaced by stable placeholders while keys, value types and list lengths are preserved.

Scrub policy
------------
`SCRUB_FIELDS` maps a category to the key names that carry volatile values. A key is
also matched by the documented suffix rules in `SUFFIX_RULES`, so newly added fields
such as `runtime_revision` or `skin_etag` are scrubbed without a code change.

- ``id``: object identifiers (``id``, ``session_id``, ``message_uid`` ...). Equal input
  values map to the same placeholder inside one document, so references between fields
  remain visible after normalisation.
- ``timestamp``: wall-clock values. ISO strings become a fixed instant, numeric epochs
  become ``0`` (``0.0`` for floats), numeric strings become ``"0"``.
- ``counter``: usage/flakiness counters. Numeric values become ``0`` / ``0.0``; counters
  that are objects or lists are recursed into rather than replaced wholesale.
- ``hash``: content hashes and ETags. Strings become ``scrubbed-hash-N``.

Everything else — including error envelopes such as ``{"detail": "invalid password"}`` —
is preserved verbatim. Only the response ``body`` is normalised; fixture metadata
(``id``, ``method``, ``path_template``, ``request``, ``status``, ``shape``) is owned by
the fixture file and is never scrubbed.
"""

from __future__ import annotations

import base64
import copy
import json
import re
from typing import Any

# Documented scrub list. Keep keys lowercase; matching is exact on the key name.
SCRUB_FIELDS: dict[str, frozenset[str]] = {
    "id": frozenset(
        {
            "id",
            "session_id",
            "resolved_id",
            "parent_session_id",
            "lineage_root_id",
            "_lineage_root_id",
            "message_uid",
            "tool_call_id",
            "job_id",
            "request_id",
            "user_id",
            "source_id",
            "turn_id",
            "run_id",
            "call_id",
            "agent_id",
            "profile_id",
            "active_profile_id",
            "requested_session_id",
            "gateway_input_owner",
            "lineage_root",
            "session_key",
        }
    ),
    "timestamp": frozenset(
        {
            "created_at",
            "updated_at",
            "started_at",
            "ended_at",
            "completed_at",
            "last_active",
            "timestamp",
            "mtime",
            "next_run",
            "last_run",
            "session_started",
            "created",
            "updated",
            "last_heartbeat",
            "retrying_since",
            "last_error_at",
            "day",
        }
    ),
    "counter": frozenset(
        {
            "total",
            "count",
            "message_count",
            "active_sessions",
            "messages",
            "returned",
            "total_models",
            "skill_count",
            "usage",
            "tokens",
            "input_tokens",
            "output_tokens",
            "cost",
            "duration",
            "elapsed",
            "scheduler_heartbeat_age_s",
            "active_store",
            "tool_call_count",
            "api_call_count",
            "cache_read_tokens",
            "cache_write_tokens",
            "reasoning_tokens",
            "archived",
            "expiry_finalized",
            "rewind_count",
            "failure_streak",
            "completed",
            "stored_runs",
            "active_runs",
            "requests",
            "latency_p95_ms",
            "configured",
            "connected",
            "peer_access",
            "active_agents",
            "recent_unhandled_errors",
            "gateway_rss_mb",
            "system_total_mb",
            "system_available_mb",
            "swap_used_mb",
            "free_mb",
            "used_percent",
            # Live process / host telemetry: placeholdered by name, key stays visible
            # so the skeleton still sees it. The explicit allowlist lives in
            # tools/fixture_volatility.json and is reviewed separately.
            "total_mb",
            "gateway_heartbeat_stale_s",
            "uptime_s",
            "heartbeat_age_s",
            "avg_tps",
            "tokens_per_s",
        }
    ),
    "hash": frozenset(
        {
            "etag",
            "skin_etag",
            "hash",
            "sha256",
            "sha1",
            "md5",
            "checksum",
            "content_hash",
            "tool_names",
            "next_cursor",
            "canonical_completions",
            "epoch",
            # Replay epochs are opaque hex strings (not numeric); mapped consistently
            # within a document so cross-references stay visible.
            "replay_epoch",
        }
    ),
    "json_text": frozenset(
        {
            "origin_json",
            "model_config",
        }
    ),
    "numeric_state": frozenset(
        {
            "runtime_revision",
            "runtime_generation",
            "revision",
            "generation",
            "authority_epoch",
            "execution_generation",
            "seq",
        }
    ),
}

# Suffix rules applied when an exact key is not listed above.
SUFFIX_RULES: tuple[tuple[str, str], ...] = (
    ("_id", "id"),
    ("_ids", "id"),
    ("_uid", "id"),
    ("_uids", "id"),
    ("_at", "timestamp"),
    ("_time", "timestamp"),
    ("_ts", "timestamp"),
    ("_etag", "hash"),
    ("_hash", "hash"),
    ("_sha256", "hash"),
    ("_fp", "hash"),
)

FIXED_TIMESTAMP_STRING = "2026-01-01T00:00:00Z"
LOCAL_ID_RE = re.compile(r"local-[0-9a-f]{24,}")


def _category(key: str) -> str | None:
    lowered = key.lower()
    for category, names in SCRUB_FIELDS.items():
        if lowered in names:
            return category
    for suffix, category in SUFFIX_RULES:
        if lowered.endswith(suffix):
            return category
    return None


def _is_number(value: Any) -> bool:
    return isinstance(value, (int, float)) and not isinstance(value, bool)


class _Scrubber:
    """Stateful scrubbing for one document; maps keep repeated ids consistent."""

    def __init__(self) -> None:
        self._maps: dict[str, dict[Any, Any]] = {
            "id": {},
            "hash": {},
        }
        self._next: dict[str, int] = {"id": 0, "hash": 0}

    def scrub(self, value: Any, key: str | None = None) -> Any:
        if isinstance(value, dict):
            return {k: self._scrub_field(k, v) for k, v in value.items()}
        if isinstance(value, list):
            return [self.scrub(item) for item in value]
        if key is not None:
            return self._placeholder(_category(key), value, key)
        if isinstance(value, str):
            return LOCAL_ID_RE.sub("local-scrubbed", value)
        return value

    def _scrub_field(self, key: str, value: Any) -> Any:
        category = _category(key)
        if category is None:
            return self.scrub(value)
        return self._placeholder(category, value, key)

    def _placeholder(self, category: str | None, value: Any, key: str) -> Any:
        if category is None:
            return self.scrub(value)
        if category == "json_text" and isinstance(value, str):
            try:
                parsed = json.loads(value)
            except json.JSONDecodeError:
                return self._mapped("id", value, "scrubbed-id")
            return json.dumps(self.scrub(parsed), ensure_ascii=False)
        if isinstance(value, dict):
            # Only scalar leaves are volatile; an object-valued key such as
            # `canonical_session` keeps its shape and has its nested ids scrubbed.
            return self.scrub(value)
        if isinstance(value, list):
            if category in ("id", "hash"):
                return [self._placeholder(category, item, key) for item in value]
            return self.scrub(value)
        if value is None:
            return None
        if category == "id":
            return self._mapped("id", value, "scrubbed-id")
        if category == "hash":
            if isinstance(value, str):
                return self._mapped("hash", value, "scrubbed-hash")
            return value
        if category == "timestamp":
            if isinstance(value, bool):
                return value
            if _is_number(value):
                return 0.0 if isinstance(value, float) else 0
            if isinstance(value, str):
                stripped = value.strip()
                if stripped.isdigit():
                    return "0"
                return FIXED_TIMESTAMP_STRING
            return value
        if category == "counter":
            if _is_number(value):
                return 0.0 if isinstance(value, float) else 0
            if isinstance(value, str) and value.strip().isdigit():
                return "0"
            return value
        if category == "numeric_state":
            if _is_number(value):
                return 0.0 if isinstance(value, float) else 0
            return value
        return value

    def _mapped(self, category: str, value: Any, prefix: str) -> Any:
        cache = self._maps[category]
        if value in cache:
            return cache[value]
        self._next[category] += 1
        ordinal = self._next[category]
        if isinstance(value, bool):
            replacement: Any = value
        elif isinstance(value, int):
            replacement = ordinal
        else:
            replacement = f"{prefix}-{ordinal}"
        cache[value] = replacement
        return replacement


def normalize_body(body: Any) -> Any:
    """Return a scrubbed deep copy of a decoded response body."""
    return _Scrubber().scrub(copy.deepcopy(body))


# Shape-derived frame identity for WS drift matching. `session.info` has two legitimate
# emitters: the full settings snapshot (`server._session_info`) and the lean runtime state
# (`SessionAuthority._publish_pending`). The role is derived from the payload shape, never
# from sequence number or filename.
SESSION_INFO_RUNTIME_KEYS = frozenset({"stored_session_id", "pending", "queue_held", "running"})
SESSION_INFO_FULL_KEYS = frozenset(
    {
        "api_mode",
        "approval_mode",
        "cwd",
        "model",
        "launch_request",
        "title",
        "source",
        "provider",
        "reasoning_effort",
        "tool_count",
        "lazy",
        "fast",
        "yolo",
    }
)


def frame_kind(frame: Any) -> str:
    """Stable role key derived from a WS frame's kind and payload shape."""
    if not isinstance(frame, dict):
        return "unknown"
    if frame.get("method") == "event":
        params = frame.get("params")
        if isinstance(params, dict) and isinstance(params.get("type"), str):
            type_ = params["type"]
            if type_ == "session.info":
                payload = params.get("payload")
                if isinstance(payload, dict):
                    if SESSION_INFO_RUNTIME_KEYS & set(payload):
                        # Runtime frames carry an admission id / pending rows while a turn is
                        # queued or running; idle snapshots have neither. Subdividing keeps the
                        # role deterministic when a scenario emits both.
                        pending = payload.get("pending")
                        if params.get("admission_id") or (isinstance(pending, list) and pending):
                            return "session.info.runtime.pending"
                        return "session.info.runtime.idle"
                    if SESSION_INFO_FULL_KEYS & set(payload):
                        return "session.info.full"
                return "session.info.unknown"
            return type_
        return "event"
    if isinstance(frame.get("result"), dict):
        result = frame["result"]
        if "events" in result and "latest_seq" in result:
            return "session.events.since.result"
        return "result"
    if frame.get("id") is not None:
        return "response"
    return "unknown"


def skeleton(value: Any) -> Any:
    """Recursive structure of keys + JSON types; values replaced by type markers.

    Object keys and order are preserved as a set (dict comparison ignores order),
    list lengths and element order/shape are preserved. ``bool`` is distinct from
    ``int`` and ``float`` is distinct from ``int`` so a type change is always visible.
    """
    if isinstance(value, dict):
        return {"object": {str(key): skeleton(item) for key, item in value.items()}}
    if isinstance(value, list):
        return {"array": [skeleton(item) for item in value]}
    if value is None:
        return "null"
    if isinstance(value, bool):
        return "bool"
    if isinstance(value, int):
        return "int"
    if isinstance(value, float):
        return "float"
    if isinstance(value, str):
        return "str"
    return type(value).__name__


def json_type(value: Any) -> str:
    """Scalar JSON type name, matching the markers emitted by ``skeleton``."""
    if value is None:
        return "null"
    if isinstance(value, bool):
        return "bool"
    if isinstance(value, int):
        return "int"
    if isinstance(value, float):
        return "float"
    if isinstance(value, str):
        return "str"
    if isinstance(value, dict):
        return "object"
    if isinstance(value, list):
        return "array"
    return type(value).__name__


def decode_response(raw: bytes, content_type: str | None, status: int) -> Any:
    """Decode an HTTP response body into the fixture body vocabulary.

    - Empty / 204 responses become the empty-string marker ``""`` (shape ``any``).
    - JSON responses become their parsed value.
    - Non-JSON bytes (for example ``GET /api/files/download``) become
      ``{"bytes": "<base64>"}`` so the envelope stays JSON-serialisable.
    - Anything else is decoded as UTF-8 text when possible.
    """
    if not raw or status == 204:
        return ""
    looks_json = content_type is None or "json" in content_type.lower()
    if looks_json:
        try:
            return json.loads(raw.decode("utf-8"))
        except (UnicodeDecodeError, json.JSONDecodeError):
            if "json" in (content_type or "").lower():
                return {"bytes": base64.b64encode(raw).decode("ascii")}
    try:
        return raw.decode("utf-8")
    except UnicodeDecodeError:
        return {"bytes": base64.b64encode(raw).decode("ascii")}


def shape_for(body: Any, original_shape: str | None = None) -> str:
    """Select the fixture shape that matches the recorded body."""
    if body == "":
        return "any"
    if original_shape == "any":
        return "any"
    if isinstance(body, dict):
        return "object"
    if isinstance(body, list):
        return "list"
    return "any"


def build_envelope(
    fixture: dict[str, Any],
    *,
    status: int,
    body: Any,
    recorded_from: dict[str, str | None],
    scrub: bool = True,
) -> dict[str, Any]:
    """Build a staged fixture envelope from a committed fixture and a live response."""
    normalized = normalize_body(body) if scrub else body
    provenance: dict[str, str] = {}
    if recorded_from.get("version") is not None:
        provenance["version"] = str(recorded_from["version"])
    if recorded_from.get("commit") is not None:
        provenance["commit"] = str(recorded_from["commit"])
    if recorded_from.get("imageDigest"):
        provenance["imageDigest"] = str(recorded_from["imageDigest"])
    return {
        "id": fixture["id"],
        "method": fixture["method"],
        "path_template": fixture["path_template"],
        "request": fixture["request"],
        "status": status,
        "gateway_version": provenance.get("version", "unknown"),
        "source": "recorded",
        "shape": shape_for(normalized, fixture.get("shape")),
        "body": normalized,
        "recorded": True,
        "recordedFrom": provenance,
    }


def envelope_json(envelope: dict[str, Any]) -> str:
    """Serialise a staged envelope the same way committed fixtures are formatted."""
    return json.dumps(envelope, indent=2, ensure_ascii=False) + "\n"
