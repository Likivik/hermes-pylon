#!/usr/bin/env python3
"""Behavioural tests for tools/build.sh's locking.

The lock is the thing that decides whether two builds fight over one Gradle daemon, so it is tested by
running it: a stub gradle stands in for the real one, and every case asserts an exit code and a message
rather than an internal variable.

Why these cases exist (each maps to a real failure):
  * a sibling workspace was refused while the *other* workspace's build was running, because the lock
    was keyed to a shared temp directory;
  * the refusal claimed "another build holds it" when the truth was "that directory does not exist";
  * the log was truncated per run, so the refusal was read out of a stranger's build.

Usage: python3 scripts/test_build_lock.py
Exit 0 clean, 1 failures.
"""

from __future__ import annotations

import fcntl
import os
import shutil
import stat
import subprocess
import sys
import tempfile
import time
import unittest
from pathlib import Path

REPO = Path(__file__).resolve().parent.parent
BUILD_SH = REPO / "tools" / "build.sh"


def write_stub(directory: Path, body: str = 'echo "stub ran $*"\n') -> Path:
    stub = directory / "gradlew-stub"
    stub.write_text("#!/usr/bin/env bash\n" + body)
    stub.chmod(stub.stat().st_mode | stat.S_IXUSR | stat.S_IXGRP | stat.S_IXOTH)
    return stub


class BuildLockTest(unittest.TestCase):
    def setUp(self) -> None:
        self.tmp = Path(tempfile.mkdtemp(prefix="pylon-lock-test-"))
        self.stub = write_stub(self.tmp, 'sleep "${STUB_SLEEP:-0}"\necho "stub ran $*"\n')
        self.addCleanup(shutil.rmtree, self.tmp, True)

    def registry(self, name: str) -> Path:
        path = self.tmp / name
        path.mkdir(parents=True, exist_ok=True)
        return path

    def env(self, registry: Path, **extra: str) -> dict[str, str]:
        base = {
            "PATH": os.environ.get("PATH", "/usr/bin:/bin"),
            "HOME": os.environ.get("HOME", str(self.tmp)),
            "PYLON_NO_NIX": "1",
            "PYLON_MIN_FREE_MB": "0",
            "PYLON_GRADLEW": str(self.stub),
            "GRADLE_USER_HOME": str(registry),
            "PYLON_SLOT_DIR": str(self.tmp / "slots"),
        }
        base.update(extra)
        return base

    def start(self, registry: Path, *args: str, **extra: str) -> subprocess.Popen:
        return subprocess.Popen(
            [str(BUILD_SH), *args],
            cwd=REPO,
            env=self.env(registry, **extra),
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            text=True,
        )

    def run_build(self, registry: Path, *args: str, **extra: str) -> subprocess.CompletedProcess:
        return subprocess.run(
            [str(BUILD_SH), *args],
            cwd=REPO,
            env=self.env(registry, **extra),
            capture_output=True,
            text=True,
            timeout=60,
        )

    # ---- cases ---------------------------------------------------------

    def test_two_runs_one_lock(self) -> None:
        registry = self.registry("shared")
        first = self.start(registry, ":app:test", STUB_SLEEP="2")
        time.sleep(0.6)
        second = self.start(registry, ":app:test")
        out2, err2 = second.communicate(timeout=60)
        out1, err1 = first.communicate(timeout=60)

        self.assertEqual(0, first.returncode, err1)
        self.assertEqual(75, second.returncode, out2 + err2)
        combined = out2 + err2
        self.assertIn("held by", combined)
        self.assertIn(str(first.pid), combined)
        self.assertIn("shared", combined)

    def test_different_registries_both_run(self) -> None:
        a = self.registry("a")
        b = self.registry("b")
        first = self.start(a, ":app:test", STUB_SLEEP="2")
        second = self.start(b, ":app:test", STUB_SLEEP="2")
        _, err1 = first.communicate(timeout=60)
        _, err2 = second.communicate(timeout=60)

        self.assertEqual(0, first.returncode, err1)
        self.assertEqual(0, second.returncode, err2)

    def test_missing_dir_is_not_a_busy_lock(self) -> None:
        registry = self.registry("missing")
        # A regular file where a directory is needed: the path cannot be created, and it
        # is certainly not a build holding anything.
        blocker = self.tmp / "blocker"
        blocker.write_text("not a directory\n")
        result = self.run_build(registry, ":app:test", PYLON_LOG_DIR=str(blocker / "logs"))

        self.assertEqual(77, result.returncode, result.stdout + result.stderr)
        combined = result.stdout + result.stderr
        self.assertNotIn("held by", combined)
        self.assertIn("not busy", combined)

    def test_where_names_the_holder(self) -> None:
        registry = self.registry("where")
        holder = self.start(registry, ":ui:compileKotlinJvm", STUB_SLEEP="2")
        time.sleep(0.6)
        try:
            result = self.run_build(registry, "--where")
        finally:
            holder.communicate(timeout=60)

        self.assertEqual(0, result.returncode, result.stdout + result.stderr)
        self.assertIn(str(holder.pid), result.stdout)
        self.assertIn(":ui:compileKotlinJvm", result.stdout)

    def test_stale_holder_is_called_stale(self) -> None:
        registry = self.registry("stale")
        lock = registry / ".pylon-lock"
        # A line from a process that is gone, while a different process actually holds the lock:
        # the lock is genuinely held, and the only holder information available is out of date.
        lock.write_text("pid=999999 ws=/gone started=20260101T000000Z cmd=:old:task\n")
        handle = lock.open("r+")
        fcntl.flock(handle, fcntl.LOCK_EX)
        try:
            second = self.run_build(registry, ":app:test")
        finally:
            fcntl.flock(handle, fcntl.LOCK_UN)
            handle.close()

        self.assertEqual(75, second.returncode, second.stdout + second.stderr)
        self.assertIn("stale", (second.stdout + second.stderr).lower())

    def test_slots_bound_concurrency(self) -> None:
        a = self.registry("slot-a")
        b = self.registry("slot-b")
        first = self.start(a, ":app:test", STUB_SLEEP="2", PYLON_SLOTS="1")
        time.sleep(0.6)
        second = self.run_build(b, ":app:test", PYLON_SLOTS="1")
        first.communicate(timeout=60)

        self.assertEqual(75, second.returncode, second.stdout + second.stderr)
        self.assertIn("slot", (second.stdout + second.stderr).lower())


if __name__ == "__main__":
    unittest.main(verbosity=2)
