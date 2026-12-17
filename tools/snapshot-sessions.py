#!/usr/bin/env python3
"""Snapshot sanitized session metadata from the Hermes gateway's state.db.

Reads the database read-only and writes a JSON fixture for the pylon preview.
Only display metadata is exported: no prompts, message bodies, tokens, costs,
user ids, chat ids or session keys. Titles are kept; nothing else is copied.

Usage:
  tools/snapshot-sessions.py --db /var/lib/hermes/.hermes/state.db \
      --out app/src/chatFixtures/resources/fixtures/sessions.snapshot.json
"""

from __future__ import annotations

import argparse
import json
import sqlite3
from datetime import datetime, timezone
from pathlib import Path

# Columns that are safe to publish to the fixture. Never add prompt bodies,
# tokens, cost figures, user ids, chat ids, session keys or file paths.
SAFE_COLUMNS = (
    "id",
    "source",
    "title",
    "model",
    "parent_session_id",
    "started_at",
    "ended_at",
    "last_activity_at",
    "last_activity_description",
    "message_count",
    "tool_call_count",
    "archived",
    "pinned",
)

# Edge cases the preview exercises, picked from the live rows when they exist.
EDGE_PICKS = (
    ("nameless", "title IS NULL OR trim(title) = ''"),
    ("long-title", "length(title) >= 60"),
    ("cyrillic-emoji", "title GLOB '*[А-я]*' OR title GLOB '*[😀-🙏]*'"),
    ("subagent-child", "source = 'subagent' AND parent_session_id IS NOT NULL"),
    ("cron", "source = 'cron'"),
    ("oneshot", "source = 'oneshot'"),
    ("telegram", "source = 'telegram'"),
    ("large-thread", "message_count >= 100"),
)


def connect_ro(db: Path) -> sqlite3.Connection:
    con = sqlite3.connect(f"file:{db}?mode=ro", uri=True)
    con.row_factory = sqlite3.Row
    return con


def state_mix(con: sqlite3.Connection) -> dict[str, int]:
    rows = con.execute("SELECT source, COUNT(*) AS n FROM sessions GROUP BY source").fetchall()
    return {r["source"] or "unknown": r["n"] for r in rows}


def pick(con: sqlite3.Connection, where: str, order: str, limit: int) -> list[sqlite3.Row]:
    cols = ", ".join(SAFE_COLUMNS)
    sql = f"SELECT {cols} FROM sessions WHERE {where} ORDER BY {order} LIMIT ?"
    return con.execute(sql, (limit,)).fetchall()


def row_to_dict(row: sqlite3.Row) -> dict:
    out = {}
    for col in SAFE_COLUMNS:
        value = row[col]
        if col == "title" and isinstance(value, str):
            # Light scrub: collapse whitespace, drop control characters.
            value = "".join(ch for ch in value if ch >= " " or ch == "\t")
            value = " ".join(value.split())
        out[col] = value
    out["archived"] = bool(out["archived"])
    out["pinned"] = bool(out["pinned"])
    return out


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--db", required=True, type=Path)
    parser.add_argument("--out", required=True, type=Path)
    parser.add_argument("--recent", type=int, default=20)
    parser.add_argument("--old", type=int, default=30)
    args = parser.parse_args()

    con = connect_ro(args.db)
    total = con.execute("SELECT COUNT(*) FROM sessions").fetchone()[0]

    recent = pick(
        con,
        "archived = 0 AND ended_at IS NULL",
        "COALESCE(last_activity_at, started_at) DESC",
        args.recent,
    )
    old = pick(
        con,
        "archived = 1 OR ended_at IS NOT NULL",
        "COALESCE(last_activity_at, started_at) ASC",
        args.old,
    )

    seen: set[str] = set()
    sessions: list[dict] = []

    def add(rows: list[sqlite3.Row], tag: str) -> None:
        for row in rows:
            if row["id"] in seen:
                continue
            seen.add(row["id"])
            item = row_to_dict(row)
            item["fixture_bucket"] = tag
            sessions.append(item)

    add(recent, "recent-active")
    add(old, "old-archived")

    edge_ids: dict[str, str] = {}
    for label, where in EDGE_PICKS:
        cols = ", ".join(SAFE_COLUMNS)
        row = con.execute(
            f"SELECT {cols} FROM sessions WHERE {where} "
            "ORDER BY COALESCE(last_activity_at, started_at) DESC LIMIT 1"
        ).fetchone()
        if row is None:
            edge_ids[label] = "absent-in-live-data"
            continue
        edge_ids[label] = row["id"]
        if row["id"] in seen:
            # Mark the existing entry instead of duplicating the row.
            for item in sessions:
                if item["id"] == row["id"]:
                    item.setdefault("fixture_tags", []).append(label)
            continue
        seen.add(row["id"])
        item = row_to_dict(row)
        item["fixture_bucket"] = "edge"
        item["fixture_tags"] = [label]
        sessions.append(item)

    fixture = {
        "generated_at": datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
        "source_total_sessions": total,
        "source_state_mix": state_mix(con),
        "edge_picks": edge_ids,
        "sessions": sessions,
    }
    args.out.parent.mkdir(parents=True, exist_ok=True)
    args.out.write_text(json.dumps(fixture, ensure_ascii=False, indent=2) + "\n")
    print(f"wrote {len(sessions)} sessions to {args.out}")
    print("edge picks:", json.dumps(edge_ids, ensure_ascii=False))


if __name__ == "__main__":
    main()
