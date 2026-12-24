#!/usr/bin/env python3
"""Fill the test Hermes with fake-but-fixed data.

Every write goes through the same HTTP endpoint the app uses, so a change in the
gateway's API breaks the seed loudly instead of silently rotting.

    PYLON_TEST_BASE=http://127.0.0.1:19119 PYLON_TEST_TOKEN=... python3 seed.py

Each function returns how many records it wrote; `verify.py` asserts those counts.
"""

from __future__ import annotations

import base64
import http.cookiejar
import time
import json
import os
import shlex
import subprocess
import sys
import urllib.error
import urllib.parse
import urllib.request

import session_fixtures as fixtures
import session_store as store

BASE = os.environ.get("PYLON_TEST_BASE", "http://127.0.0.1:19119").rstrip("/")
# Needed only by `sessions`: turns are run inside the pod, through the gateway itself.
POD = os.environ.get("PYLON_TEST_POD", "")
TOKEN = os.environ.get("PYLON_TEST_TOKEN", "")
TIMEOUT = 15

# The harness signs in the way a human would: the fixture password against the
# registered `basic` provider. No token extraction, no manual step.
LOGIN_USER = os.environ.get("PYLON_TEST_USER", "seed")
# No default on purpose: pod.sh generates a password per run and exports it.
# A fallback here would quietly ship a known credential.
LOGIN_PASSWORD = os.environ.get("PYLON_TEST_PASSWORD")
JAR = http.cookiejar.CookieJar()
OPENER = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(JAR))


def login() -> None:
    if not LOGIN_PASSWORD:
        raise SystemExit("PYLON_TEST_PASSWORD is not set; pod.sh generates it per run")
    body = json.dumps({"provider": "basic", "username": LOGIN_USER, "password": LOGIN_PASSWORD}).encode()
    request = urllib.request.Request(f"{BASE}/auth/password-login", data=body, method="POST")
    request.add_header("content-type", "application/json")
    try:
        with OPENER.open(request, timeout=TIMEOUT) as response:
            if response.status >= 300:
                raise SystemExit(f"login failed: {response.status}")
    except urllib.error.HTTPError as error:
        raise SystemExit(f"login failed: {error.code} {error.read().decode(errors='replace')[:200]}") from error
    if not JAR:
        raise SystemExit("login returned no session cookies")

# Fixed content: same names, same sizes, every run.
FIXTURES_DIR = "/opt/data/seed"
FIXTURE_FILES = {
    "notes.md": b"# Seeded notes\n\nFixed content for the Files screen.\n" * 20,
    "diagram.png": b"\x89PNG\r\n\x1a\n" + b"seed-fixture" * 2500,
    "archive.zip": b"PK\x05\x06" + b"\x00" * 18 + b"seed" * 5000,
}

# The names this fixture owns. `verify.py` counts only these, so a pod that carries other
# profiles, jobs or hooks (a human used it, another session added one) still verifies.
CRON_FIXTURE_NAMES = ("daily-digest", "weekly-report", "interval-digest")
WEBHOOK_FIXTURE_NAMES = ("seed-message", "seed-session")
PROFILE_FIXTURE_NAMES = ("default", "seed-bot")
KANBAN_BOARD_SLUG = "seed-board"
KANBAN_TASK_TITLE = "Seed task"
PLUGIN_FIXTURE_NAME = "kanban"
PLUGIN_ABSENT_NAME = "seed-absent-plugin"


def call(method: str, path: str, body: dict | None = None) -> tuple[int, object]:
    url = f"{BASE}/{path.lstrip('/')}"
    data = json.dumps(body).encode() if body is not None else None
    request = urllib.request.Request(url, data=data, method=method)
    request.add_header("content-type", "application/json")
    if TOKEN:
        request.add_header("authorization", f"Bearer {TOKEN}")
    try:
        with OPENER.open(request, timeout=TIMEOUT) as response:
            raw = response.read()
            return response.status, (json.loads(raw) if raw else None)
    except urllib.error.HTTPError as error:
        return error.code, error.read().decode(errors="replace")
    except urllib.error.URLError as error:
        raise SystemExit(f"cannot reach {url}: {error.reason}") from error


def require(method: str, path: str, body: dict | None = None) -> object:
    status, payload = call(method, path, body)
    if status >= 300:
        raise SystemExit(f"{method} {path} -> {status}: {payload}")
    return payload


def seed_files() -> int:
    require("POST", "api/files/mkdir", {"path": FIXTURES_DIR})
    require("POST", "api/files/mkdir", {"path": f"{FIXTURES_DIR}/empty"})
    for name, content in FIXTURE_FILES.items():
        mime = "image/png" if name.endswith(".png") else "application/zip" if name.endswith(".zip") else "text/markdown"
        require(
            "POST",
            "api/files/upload",
            {
                "path": f"{FIXTURES_DIR}/{name}",
                # The app sends a data URL; base64 keeps this text-only.
                "data_url": f"data:{mime};base64,{base64.b64encode(content).decode()}",
                "overwrite": True,
            },
        )
    return len(FIXTURE_FILES)


def seed_env() -> int:
    variables = {
        "OPENROUTER_API_KEY": "seed-not-a-real-key",
        "ANTHROPIC_API_KEY": "seed-not-a-real-key",
    }
    for name, value in variables.items():
        require("PUT", "api/env", {"key": name, "value": value})
    return len(variables)


def seed_cron() -> int:
    jobs = [
        {
            "name": "daily-digest",
            "schedule": "0 9 * * *",
            "prompt": "Summarise yesterday.",
            "enabled": True,
        },
        {
            "name": "weekly-report",
            "schedule": "0 9 * * 1",
            "prompt": "Write the weekly report.",
            "enabled": False,
        },
        {
            "name": "interval-digest",
            "schedule": "every 2h",
            "prompt": "Check the queue.",
            "enabled": True,
        },
    ]
    # The endpoint appends and has no upsert: a second run used to leave two jobs per name and
    # `verify.py` then failed on a pod that was merely seeded twice. Delete this fixture's own
    # names first, so a re-run converges on exactly two jobs and other jobs are left alone.
    status, existing = call("GET", "api/cron/jobs")
    if status == 200:
        rows = existing if isinstance(existing, list) else (
            existing.get("jobs") or [] if isinstance(existing, dict) else [])
        for row in rows:
            if isinstance(row, dict) and row.get("name") in CRON_FIXTURE_NAMES and row.get("id"):
                require("DELETE", f"api/cron/jobs/{row['id']}")
    for job in jobs:
        require("POST", "api/cron/jobs", job)
    return len(jobs)


def seed_webhooks() -> int:
    # The platform ships disabled; the app enables it from the Webhooks page.
    require("POST", "api/webhooks/enable", {"enabled": True})
    hooks = [
        {"name": WEBHOOK_FIXTURE_NAMES[0], "url": "https://example.test/hook", "events": ["message.created"]},
        {"name": WEBHOOK_FIXTURE_NAMES[1], "url": "https://example.test/done", "events": ["session.finished"]},
    ]
    for hook in hooks:
        require("POST", "api/webhooks", hook)
    return len(hooks)


def seed_kanban() -> int:
    status, body = call("GET", "api/plugins/kanban/boards")
    if status != 200 or not isinstance(body, dict):
        raise SystemExit(f"GET api/plugins/kanban/boards -> {status}")
    boards = body.get("boards") or []
    if not any(isinstance(row, dict) and row.get("slug") == KANBAN_BOARD_SLUG for row in boards):
        require(
            "POST",
            "api/plugins/kanban/boards",
            {
                "slug": KANBAN_BOARD_SLUG,
                "name": "Seed Board",
                "description": "Fixed board for contract captures.",
                "switch": False,
            },
        )
    status, board = call("GET", f"api/plugins/kanban/board?board={KANBAN_BOARD_SLUG}")
    if status != 200 or not isinstance(board, dict):
        raise SystemExit(f"GET api/plugins/kanban/board?board={KANBAN_BOARD_SLUG} -> {status}")
    tasks = [task for column in board.get("columns", []) for task in column.get("tasks", [])]
    if not any(isinstance(task, dict) and task.get("title") == KANBAN_TASK_TITLE for task in tasks):
        require(
            "POST",
            f"api/plugins/kanban/tasks?board={KANBAN_BOARD_SLUG}",
            {"title": KANBAN_TASK_TITLE, "body": "Fixed task for contract captures.", "priority": 1},
        )
    return 2


def seed_plugins() -> int:
    status, payload = call("GET", "api/dashboard/plugins")
    if status != 200 or not isinstance(payload, list):
        raise SystemExit(f"GET api/dashboard/plugins -> {status}")
    names = {row.get("name") for row in payload if isinstance(row, dict)}
    if PLUGIN_FIXTURE_NAME not in names:
        raise SystemExit(f"bundled plugin {PLUGIN_FIXTURE_NAME!r} is missing")
    if PLUGIN_ABSENT_NAME in names:
        raise SystemExit(f"unexpected plugin {PLUGIN_ABSENT_NAME!r} is installed")
    require(
        "POST",
        f"api/dashboard/plugins/{PLUGIN_FIXTURE_NAME}/visibility",
        {"hidden": False},
    )
    return 2


def seed_profiles() -> int:
    """Make sure the fixture profiles exist.

    The gateway answers 400, not 409, for both cases a fixture hits: `default` is the built-in
    profile and cannot be created, and a name that already exists is refused with an explanation.
    Both mean the profile is there, which is all a fixture needs, so the presence check decides.
    """
    status, body = call("GET", "api/profiles")
    if status != 200 or not isinstance(body, dict):
        raise SystemExit(f"GET api/profiles -> {status}")
    present = {row.get("name") for row in body.get("profiles", [])}
    wanted = list(PROFILE_FIXTURE_NAMES)
    for name in wanted:
        if name in present:
            continue
        status, detail = call("POST", "api/profiles", {"name": name})
        if status >= 300 and "already exists" not in json.dumps(detail):
            raise SystemExit(f"POST api/profiles {name} -> {status}: {detail}")
    return len(wanted)


def wait_gateway_ready() -> None:
    """Profiles are registered in the running gateway and it restarts to serve them; the
    session list answers 503 gateway_not_ready until that settles."""
    deadline = time.monotonic() + 90
    while time.monotonic() < deadline:
        try:
            with urllib.request.urlopen(f"{BASE}/api/health", timeout=5) as response:
                if response.status == 200:
                    return
        except (OSError, urllib.error.URLError):
            pass
        time.sleep(1)
    raise SystemExit("gateway did not become ready after profile seeding")


def seed_sessions() -> int:
    """Build the chat fixture: twenty sessions, realistic lengths, every message shape.

    The split is deliberate: transcripts are written into the store in one pass (a turn costs two
    seconds of process startup, and there is nothing to learn from the thousandth one), while two
    shapes are still produced by real turns as a guard that our rows match the gateway's.
    """
    if not POD:
        raise SystemExit("seed sessions needs PYLON_TEST_POD=<pod name>")
    wait_gateway_ready()
    pod = fixtures.Pod(POD)
    summary = store.build(pod, _session_ids, pod.remember)
    print(f"sessions: {summary['sessions']}, messages: {summary['messages']}, "
          f"written in {summary['seconds']}s", flush=True)
    return summary["sessions"]


def _session_ids() -> list[str]:
    """Every session id, paged. The endpoint rejects a limit above 100, so this walks pages."""
    ids: list[str] = []
    offset = 0
    while True:
        status, body = call("GET", f"api/sessions?limit=100&offset={offset}")
        if status != 200 or not isinstance(body, dict):
            raise SystemExit(f"GET api/sessions -> {status}")
        page = [row["id"] for row in body.get("sessions", []) if row.get("id")]
        ids.extend(page)
        if len(page) < 100:
            return ids
        offset += len(page)


SEEDS = {
    "files": seed_files,
    "env": seed_env,
    "cron": seed_cron,
    "webhooks": seed_webhooks,
    "kanban": seed_kanban,
    "plugins": seed_plugins,
    "profiles": seed_profiles,
    "sessions": seed_sessions,
}


def main() -> None:
    if not TOKEN:
        login()
    wanted = sys.argv[1:] or list(SEEDS)
    counts: dict[str, int] = {}
    failures: dict[str, str] = {}
    for name in wanted:
        if name not in SEEDS:
            raise SystemExit(f"unknown domain {name}; known: {', '.join(SEEDS)}")
        # One broken domain must not hide the ones after it: a seed that dies in `profiles`
        # left the sessions unwritten, and the rail simply looked empty. Report, carry on,
        # and fail the run at the end.
        try:
            counts[name] = SEEDS[name]()
        except SystemExit as exc:
            failures[name] = str(exc)
            print(f"FAILED {name}: {exc}", flush=True)
        except Exception as exc:  # noqa: BLE001 — the point is to survive any domain's failure
            failures[name] = f"{type(exc).__name__}: {exc}"
            print(f"FAILED {name}: {failures[name]}", flush=True)
        else:
            print(f"seeded {name}: {counts[name]}", flush=True)
    print("counts: " + json.dumps(counts), flush=True)
    if failures:
        print("failed: " + json.dumps(failures), flush=True)
        raise SystemExit(1)


if __name__ == "__main__":
    main()
