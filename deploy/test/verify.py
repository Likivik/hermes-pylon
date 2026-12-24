#!/usr/bin/env python3
"""Assert the seed actually landed, before any browser test runs.

A half-seeded instance must fail here, loudly, rather than let a test assert nothing
and pass. Counts come from the same endpoints the app calls.

Each count covers only the names this fixture owns. A pod that a human or another session
also used carries extra profiles, jobs or hooks; that is not a seed failure, and a total
count would report one.

    PYLON_TEST_BASE=http://127.0.0.1:19119 PYLON_TEST_PASSWORD=... python3 verify.py
"""

from __future__ import annotations

import sys

from seed import (
    CRON_FIXTURE_NAMES,
    FIXTURE_FILES,
    FIXTURES_DIR,
    KANBAN_BOARD_SLUG,
    KANBAN_TASK_TITLE,
    PLUGIN_ABSENT_NAME,
    PLUGIN_FIXTURE_NAME,
    PROFILE_FIXTURE_NAMES,
    WEBHOOK_FIXTURE_NAMES,
    call,
    login,
)

EXPECTED = {
    "files": len(FIXTURE_FILES),
    "env": 2,
    "cron": len(CRON_FIXTURE_NAMES),
    "webhooks": len(WEBHOOK_FIXTURE_NAMES),
    "kanban": 2,
    "plugins": 2,
    "profiles": len(PROFILE_FIXTURE_NAMES),
}


def count_files() -> int:
    _, payload = call("GET", f"api/files?path={FIXTURES_DIR}")
    if not isinstance(payload, dict):
        return -1
    entries = payload.get("entries") or payload.get("files") or []
    return sum(1 for entry in entries if not (entry.get("is_directory") or entry.get("isDirectory")) and entry.get("name") in FIXTURE_FILES)


FIXTURE_ENV = {"OPENROUTER_API_KEY", "ANTHROPIC_API_KEY", "TELEGRAM_BOT_TOKEN"}


def count_env() -> int:
    # /api/env returns every variable in the container (392 of them); count only ours.
    _, payload = call("GET", "api/env")
    if isinstance(payload, dict):
        return sum(1 for name in FIXTURE_ENV if name in payload)
    return -1


def _names(payload: object, *keys: str) -> set[str]:
    """Every `name` in a list payload or in one of its wrapper keys."""
    if isinstance(payload, dict):
        for key in keys:
            if key in payload:
                payload = payload[key]
                break
        else:
            return set()
    if not isinstance(payload, list):
        return set()
    return {str(row["name"]) for row in payload if isinstance(row, dict) and row.get("name")}


def count_cron() -> int:
    _, payload = call("GET", "api/cron/jobs")
    return len(_names(payload, "jobs") & set(CRON_FIXTURE_NAMES))


def count_webhooks() -> int:
    _, payload = call("GET", "api/webhooks")
    return len(_names(payload, "subscriptions", "webhooks") & set(WEBHOOK_FIXTURE_NAMES))


def count_profiles() -> int:
    _, payload = call("GET", "api/profiles")
    return len(_names(payload, "profiles") & set(PROFILE_FIXTURE_NAMES))


def count_kanban() -> int:
    status, payload = call("GET", "api/plugins/kanban/boards")
    if status != 200 or not isinstance(payload, dict):
        return -1
    boards = payload.get("boards") or []
    has_board = any(
        isinstance(row, dict) and row.get("slug") == KANBAN_BOARD_SLUG for row in boards
    )
    status, board = call("GET", f"api/plugins/kanban/board?board={KANBAN_BOARD_SLUG}")
    if status != 200 or not isinstance(board, dict):
        return -1
    has_task = any(
        isinstance(task, dict) and task.get("title") == KANBAN_TASK_TITLE
        for column in board.get("columns", [])
        for task in column.get("tasks", [])
    )
    return int(has_board) + int(has_task)


def count_plugins() -> int:
    status, payload = call("GET", "api/dashboard/plugins")
    if status != 200 or not isinstance(payload, list):
        return -1
    names = {row.get("name") for row in payload if isinstance(row, dict)}
    return int(PLUGIN_FIXTURE_NAME in names) + int(PLUGIN_ABSENT_NAME not in names)


def main() -> None:
    checks = {
        "files": count_files,
        "env": count_env,
        "cron": count_cron,
        "webhooks": count_webhooks,
        "kanban": count_kanban,
        "plugins": count_plugins,
        "profiles": count_profiles,
    }
    login()
    failures = []
    seen: dict[str, int] = {}
    for name, expected in EXPECTED.items():
        actual = checks[name]()
        seen[name] = actual
        mark = "ok" if actual == expected else "MISMATCH"
        print(f"{name:10} expected {expected:2} actual {actual:2}  {mark}", flush=True)
        if actual != expected:
            failures.append(name)

    if failures:
        print(f"FAILED: {', '.join(failures)}", flush=True)
        sys.exit(1)
    print("seed verified", flush=True)


if __name__ == "__main__":
    main()
