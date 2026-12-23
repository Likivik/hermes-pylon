#!/usr/bin/env python3
"""Capture safe GET responses from a running Hermes gateway.

This is the deterministic-ish HTTP limb of the contract capture:

  * walks `tools/contracts/surface.http.json`;
  * takes GET routes, resolving known seeded ids for path/required query params;
  * records status + normalized JSON body under `<out>/http/`;
  * writes `<out>/capture-gaps.json` for routes skipped or not returning JSON.

Mutating, external and untyped routes are intentionally left to the reviewed
checklist in `tools/contracts/gaps.json`.

Usage:
    PYLON_TEST_PASSWORD=... python3 tools/contracts/capture.py \\
        --base-url http://127.0.0.1:19119 --user seed --out /tmp/contract-capture
"""

from __future__ import annotations

import argparse
import http.cookiejar
import json
import os
import pathlib
import re
import sys
import urllib.error
import urllib.parse
import urllib.request

ROOT = pathlib.Path(__file__).resolve().parent.parent.parent
SURFACE_HTTP = ROOT / "tools" / "contracts" / "surface.http.json"
sys.path.insert(0, str(ROOT / "tools"))
import fixture_normalize  # noqa: E402


def _login(opener: urllib.request.OpenerDirector, base_url: str, user: str, password: str) -> None:
    body = json.dumps({"provider": "basic", "username": user, "password": password}).encode()
    request = urllib.request.Request(f"{base_url}/auth/password-login", data=body, method="POST")
    request.add_header("content-type", "application/json")
    with opener.open(request, timeout=15) as response:
        if response.status >= 300:
            raise SystemExit(f"login failed: {response.status}")


SEED_FILE = "/opt/data/seed/notes.md"
SEED_DIR = "/opt/data/seed"


def _quote(value: object) -> str:
    return urllib.parse.quote(str(value), safe="")


class _Resolver:
    """Ids from the kitchen-sink seed used to exercise parameterized GET routes."""

    def __init__(self, opener: urllib.request.OpenerDirector, base_url: str, timeout: float):
        self.opener = opener
        self.base_url = base_url
        self.timeout = timeout
        self.session_id = ""
        self.message_id = ""
        self.job_id = ""
        self.task_id = ""
        self.profile = "default"

    def _get(self, path: str) -> object:
        with self.opener.open(f"{self.base_url}{path}", timeout=self.timeout) as response:
            return json.loads(response.read())

    def load(self) -> None:
        try:
            sessions = self._get("/api/sessions?limit=100")
            rows = sessions.get("sessions", []) if isinstance(sessions, dict) else []
            chosen = next((row for row in rows if isinstance(row, dict) and row.get("message_count")), None)
            if chosen and chosen.get("id"):
                self.session_id = str(chosen["id"])
                messages = self._get(f"/api/sessions/{_quote(self.session_id)}/messages?limit=5")
                items = messages.get("messages", []) if isinstance(messages, dict) else []
                first = next((row for row in items if isinstance(row, dict)), None)
                if first:
                    self.message_id = str(first.get("id") or first.get("row_id") or "")
        except Exception:
            pass
        try:
            jobs = self._get("/api/cron/jobs")
            rows = jobs if isinstance(jobs, list) else []
            chosen = next(
                (row for row in rows if isinstance(row, dict) and row.get("name") == "daily-digest"),
                None,
            ) or next((row for row in rows if isinstance(row, dict) and row.get("id")), None)
            if chosen:
                self.job_id = str(chosen.get("id", ""))
        except Exception:
            pass
        try:
            raw_board = self._get("/api/plugins/kanban/board?board=seed-board")
            board = raw_board if isinstance(raw_board, dict) else {}
            tasks = [
                task
                for column in board.get("columns", [])
                for task in column.get("tasks", [])
                if isinstance(task, dict)
            ]
            chosen = next((task for task in tasks if task.get("title") == "Seed task"), None) or (
                tasks[0] if tasks else None
            )
            if chosen:
                self.task_id = str(chosen.get("id", ""))
        except Exception:
            pass

    def _path_value(self, path_template: str, name: str) -> str | None:
        if name == "session_id" and (
            path_template.startswith("/api/sessions/")
            or "/sessions/{session_id}/" in path_template
        ):
            return self.session_id or None
        if name == "message_id" and path_template.startswith("/api/sessions/"):
            return self.message_id or None
        if name == "job_id" and path_template.startswith("/api/cron/"):
            return self.job_id or None
        if name == "task_id" and path_template.startswith("/api/plugins/kanban/tasks/"):
            return self.task_id or None
        if name == "name" and path_template.startswith("/api/profiles/"):
            return self.profile
        return None

    def _query_value(self, path_template: str, name: str) -> str | None:
        if name == "profile":
            return self.profile
        if name == "row_id" and path_template.startswith("/api/sessions/"):
            return self.message_id or None
        if name == "path":
            if path_template.startswith(("/api/fs/list", "/api/git/", "/api/fs/git-root")):
                return SEED_DIR
            if path_template.startswith(("/api/files/", "/api/fs/", "/api/media")):
                return SEED_FILE
            return None
        if name == "file" and path_template.startswith("/api/git/"):
            return "notes.md"
        return None

    def url(self, operation: dict) -> str | None:
        path_template = operation["path"]
        filled = path_template
        for name in re.findall(r"{([^}]+)}", path_template):
            value = self._path_value(path_template, name)
            if value is None:
                return None
            filled = filled.replace("{" + name + "}", _quote(value))
        query: list[tuple[str, str]] = []
        for param in _required_params(operation):
            if param.get("in") != "query":
                return None
            name = str(param.get("name", ""))
            value = self._query_value(path_template, name)
            if value is None:
                return None
            query.append((name, value))
        if query:
            filled += "?" + urllib.parse.urlencode(query)
        return f"{self.base_url}{filled}"


def _required_params(operation: dict) -> list[dict]:
    return [
        param
        for param in operation.get("parameters", [])
        if isinstance(param, dict)
        and param.get("in") in ("query", "header", "cookie")
        and param.get("required")
    ]


def _safe_name(operation: dict) -> str:
    raw = f"{operation['verb'].lower()}-{operation['path'].strip('/')}"
    return re.sub(r"[^a-zA-Z0-9._-]+", "_", raw).strip("_")[:140]


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument("--base-url", default="http://127.0.0.1:19119")
    ap.add_argument("--user", default="seed")
    ap.add_argument("--password", default=os.environ.get("PYLON_TEST_PASSWORD", ""))
    ap.add_argument("--out", required=True, type=pathlib.Path)
    ap.add_argument("--timeout", type=float, default=15.0)
    ap.add_argument("--max-bytes", type=int, default=256 * 1024)
    args = ap.parse_args()
    if not args.password:
        raise SystemExit("--password or PYLON_TEST_PASSWORD is required")
    base_url = args.base_url.rstrip("/")
    out = args.out.resolve()
    out.mkdir(parents=True, exist_ok=True)
    (out / "http").mkdir(parents=True, exist_ok=True)

    surface = json.loads(SURFACE_HTTP.read_text(encoding="utf-8"))
    jar = http.cookiejar.CookieJar()
    opener = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(jar))
    _login(opener, base_url, args.user, args.password)
    resolver = _Resolver(opener, base_url, args.timeout)
    resolver.load()

    captured = 0
    gaps: list[dict] = []
    for operation in surface.get("operations", []):
        route_id = operation["routeId"]
        if operation.get("verb") != "GET":
            gaps.append({"routeId": route_id, "reason": "not-a-get"})
            continue
        if operation["path"] in ("/api/config/raw",):
            gaps.append({"routeId": route_id, "reason": "sensitive-agent-config"})
            continue
        url = resolver.url(operation)
        if url is None:
            reason = (
                "unresolved-parameters"
                if "{" in operation.get("path", "") or _required_params(operation)
                else "unsupported-parameters"
            )
            gaps.append({"routeId": route_id, "reason": reason})
            continue
        try:
            with opener.open(url, timeout=args.timeout) as response:
                status = response.status
                content_type = response.headers.get("content-type", "")
                raw = response.read(args.max_bytes + 1)
        except urllib.error.HTTPError as error:
            gaps.append({"routeId": route_id, "reason": f"http-{error.code}"})
            continue
        except (urllib.error.URLError, TimeoutError, OSError) as error:
            gaps.append({"routeId": route_id, "reason": f"transport: {error}"})
            continue
        if len(raw) > args.max_bytes:
            gaps.append(
                {
                    "routeId": route_id,
                    "reason": f"response-too-large (> {args.max_bytes} bytes)",
                }
            )
            continue
        if status != 200 or "json" not in content_type.lower():
            gaps.append(
                {
                    "routeId": route_id,
                    "reason": f"non-json-or-non-200 (status={status}, content-type={content_type})",
                }
            )
            continue
        try:
            body = json.loads(raw)
        except json.JSONDecodeError:
            gaps.append({"routeId": route_id, "reason": "invalid-json"})
            continue
        normalized = fixture_normalize.normalize_body(body)
        filename = _safe_name(operation) + ".json"
        envelope = {
            "routeId": route_id,
            "verb": operation["verb"],
            "path": operation["path"],
            "status": status,
            "recordedFrom": surface.get("recordedFrom"),
            "body": normalized,
        }
        (out / "http" / filename).write_text(
            json.dumps(envelope, indent=2, ensure_ascii=False) + "\n",
            encoding="utf-8",
        )
        captured += 1

    (out / "capture-gaps.json").write_text(
        json.dumps({"recordedFrom": surface.get("recordedFrom"), "gaps": gaps}, indent=2, sort_keys=True)
        + "\n",
        encoding="utf-8",
    )
    print(f"capture: wrote {captured} HTTP captures; {len(gaps)} gaps")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
