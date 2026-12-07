# The build lock, done properly

## Goal

`tools/build.sh` protects one Gradle daemon and one host's memory. Today its lock and log are keyed to
`$TMPDIR`, so two workspaces on the same machine lie to each other: one is refused while reading the
other's log, and a missing directory is reported as "another build holds it". Fix the key, make the
refusal name the holder, keep one log per run, and give the distinct failures distinct codes.

## What is actually wrong (verified, not guessed)

1. **The lock is keyed to the wrong thing.** It protects the daemon registry (`GRADLE_USER_HOME`), but
   lives in `$TMPDIR` — a directory that two workspaces share by accident. Two workspaces with
   *different* registries are refused even though they share no daemon; two with the same registry and
   different `TMPDIR` would both proceed.
2. **The log is truncated by every run.** `tee "$LOG"` opens the same path in write mode, so a sibling
   workspace's build silently replaces the evidence you are about to read. That is exactly how I read a
   stranger's `BUILD SUCCESSFUL in 45s` while my own build was refused.
3. **The refusal message is a guess.** `flock -n` returns non-zero both when the lock is held and when
   the descriptor is invalid, and the script prints "another pylon build holds…" for both. The observed
   case was `Bad file descriptor` from a missing directory.
4. **Exit 75 means two things**, and neither says who holds the lock, since when, or running what.

Only `tools/build.sh` references these paths (checked across `*.sh`, `*.py`, `*.md`, `*.yml`). Nothing
else parses them, so the redesign is contained. `AGENTS.md:656` documents 75 and 76 and would need an
explicitly approved edit — it is protected.

## Design

**Key everything by the resource it protects.**

- `LOCK="$GRADLE_USER_HOME/.pylon-lock"` — one lock per daemon registry. Different registries build
  concurrently, which is correct: they do not share a daemon.
- `LOGDIR="$GRADLE_USER_HOME/build-logs"`, `LOG="$LOGDIR/$(date -u +%Y%m%dT%H%M%SZ)-$$.log"`, plus a
  `latest` symlink for humans. One run, one file, nothing truncated.
- **A holder line inside the lock**, written immediately after acquisition and removed on release:

  ```
  pid=1234 ws=/Git/.../hermes-pylon-5a302b started=2026-12-07T15:22:07Z cmd=:app:testDebugUnitTest
  ```

  On refusal, print it. If that pid is gone, say **stale** instead of pretending a build is running —
  a lock is worth less than the truth about it.

**Distinct outcomes, distinct codes.**

| code | meaning | message |
|---|---|---|
| 0 | ran | — |
| 74 | `flock` itself failed | "cannot lock $LOCK: <errno> — not blaming a build" |
| 75 | held | "held by <holder line>" |
| 76 | low memory | unchanged |
| 77 | cannot create lock/log dir | "cannot create $LOCK. The directory is missing, not busy." |

**A `--where` verb** prints registry, lock, log dir, latest log, holder, and live daemon count. The
failure in this session took a dozen commands to diagnose; it must take one.

**Concurrency bounded by RAM, not by luck.** The memory guard is advisory across registries: two builds
can both read `MemAvailable` before either allocates. Add a slot semaphore — `SLOTS = clamp(MemTotal /
2800 MB, 1, 3)` — taken *before* the memory check, one extra `flock` on `$GRADLE_USER_HOME/.pylon-slot-N`.
The per-registry lock stays: it is a different guarantee (one daemon), not a duplicate.

**A test seam**: `PYLON_GRADLEW` (default `./gradlew`) and `PYLON_LOG_DIR`. Tests point them at a stub,
so no suite of lock tests ever starts a real build.

## Tasks

### Task 1 — the tests, written first

New `scripts/test_build_lock.py` (stdlib `subprocess`, no pytest — matches the existing `scripts/test_*.py`
style). A stub gradlew in `tmp_path`:

```sh
#!/usr/bin/env bash
sleep ${STUB_SLEEP:-0}
echo "stub ran $*"
```

Cases:

1. `two_runs_one_lock` — start two with `STUB_SLEEP=2`; exactly one exits 0, the other 75, and the
   refusal's stderr contains the winner's pid and workspace path.
2. `different_registries_both_run` — two `GRADLE_USER_HOME`s, both exit 0 **concurrently**; asserts the
   lock is keyed to the registry, not to the machine.
3. `missing_dir_is_not_a_busy_lock` — `PYLON_LOG_DIR` pointing into a nonexistent path → exit 77 and the
   message contains "not busy" / does not contain "held by".
4. `holder_is_named` — while one run holds the lock, `--where` exits 0 and its output contains the
   holder's pid and command.
5. `stale_holder_is_called_stale` — write a holder line with a dead pid into the lock, then run → 75 but
   the message says stale.
6. `slots_bound_concurrency` — `PYLON_SLOTS=1`, two registries, `STUB_SLEEP=2` → one 75 (slot), not both.

Run: `python3 scripts/test_build_lock.py` → **FAIL** (no `--where`, no holder, no slots, `PYLON_GRADLEW`
ignored).

### Task 2 — the lock, keyed and honest

In `tools/build.sh`:

1. Replace `SCRATCH`/`LOCK`/`LOG` with `GRADLE_USER_HOME`-derived paths (`PYLON_LOG_DIR` override for tests).
2. `mkdir -p "$LOGDIR"`; on failure print the 77 message and exit 77.
3. Acquire with ownership distinction:

```bash
exec 9>"$LOCK" || { echo "pylon-build: cannot create $LOCK" >&2; exit 77; }
if ! flock -n 9; then
    holder=$(cat "$LOCK" 2>/dev/null)
    ...
fi
```

   Note the `exec` check: that is the case that produced "Bad file descriptor" and the lie.
4. Write the holder line after acquiring, and clear it in the release trap.
5. Exit 74 if `flock` reports an error other than "would block" (detect by re-testing the descriptor,
   and by `command -v flock` up front).
6. Point the build at `PYLON_GRADLEW` (default `./gradlew`) and log to the per-run path; `ln -sfn` the
   `latest` link after the run starts.

Run the tests → green.

Commit: `fix(build): the lock is keyed to the daemon, and it names its holder`.

### Task 3 — `--where`

Add the verb next to `--stop`: print registry, lock path, holder (or "free"), log dir, latest log, number
of live `GradleDaemon` processes, and free MB. Tests 4 and 5 already specify it.

Commit: `feat(build): --where says who holds the build`.

### Task 4 — memory slots

`SLOTS="${PYLON_SLOTS:-$(( $(MemTotal/2800MB), clamped 1..3 ))}"`; try slots 1..N with `flock -n` and hold
the first that opens, releasing on exit. Refusal exits 75 with "all N slots busy", naming holders as in
Task 2. Test 6 covers it.

Commit: `fix(build): concurrency is bounded by RAM, not by timing`.

### Task 5 — the docs, with approval

`AGENTS.md:656` documents 75/76 only. The edit adds 74 and 77, the `--where` verb, and the slot rule.
**AGENTS.md is protected: ask for explicit approval before touching it.** Until then the script's own
`--help` carries the table.

## Risks and open questions

- **`flock` availability**: it is util-linux, present on NixOS and CI images; the script should still
  refuse clearly (74) rather than silently proceeding unlocked.
- **Holder line staleness is unavoidable**: a `kill -9` leaves it behind. The plan treats that as a
  message problem ("stale"), not as correctness — the lock itself is released by the kernel.
- **Slots could starve a legitimate third build.** Cap at 3 and print the slot count in `--where` so the
  bound is visible instead of mysterious.
- **`PYLON_SCRATCH` disappears.** It was never documented; the only user in this session was me working
  around the bug this plan fixes.
- **The tests spawn shells**, so they are slower than a pure unit test (~6 s with sleeps). Acceptable:
  the alternative is testing a lock by reading it.
