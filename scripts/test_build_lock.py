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

The stub blocks on STUB_WAIT_FOR until the test touches that file, so holder/waiter ordering is
polled and deterministic instead of guessed with sleeps.

Usage: python3 scripts/test_build_lock.py
Exit 0 clean, 1 failures.
"""

from __future__ import annotations

import fcntl
import os
import re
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

DEFAULT_STUB = """\
if [ -n "${STUB_WAIT_FOR:-}" ]; then
  while [ ! -e "$STUB_WAIT_FOR" ]; do sleep 0.05; done
else
  sleep "${STUB_SLEEP:-0}"
fi
echo "stub ran $*"
"""


def write_stub(directory: Path, body: str = DEFAULT_STUB) -> Path:
    stub = directory / "gradlew-stub"
    stub.write_text("#!/usr/bin/env bash\n" + body)
    stub.chmod(stub.stat().st_mode | stat.S_IXUSR | stat.S_IXGRP | stat.S_IXOTH)
    return stub


class BuildLockTest(unittest.TestCase):
    def setUp(self) -> None:
        self.tmp = Path(tempfile.mkdtemp(prefix="pylon-lock-test-"))
        self.slots = self.tmp / "slots"
        self.stub = write_stub(self.tmp)
        self.addCleanup(shutil.rmtree, self.tmp, True)

    def registry(self, name: str) -> Path:
        path = self.tmp / name
        path.mkdir(parents=True, exist_ok=True)
        return path

    def release_file(self, name: str) -> Path:
        return self.tmp / f"release-{name}"

    def env(self, registry: Path, **extra: str) -> dict[str, str]:
        base = {
            "PATH": os.environ.get("PATH", "/usr/bin:/bin"),
            "HOME": os.environ.get("HOME", str(self.tmp)),
            "PYLON_NO_NIX": "1",
            "PYLON_MIN_FREE_MB": "0",
            "PYLON_GRADLEW": str(self.stub),
            "GRADLE_USER_HOME": str(registry),
            "PYLON_SLOT_DIR": str(self.slots),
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

    def start_captured(self, name: str, registry: Path, *args: str, **extra: str):
        """Start a build whose output goes to files so it can be polled while it runs."""
        out_path = self.tmp / f"{name}.out"
        err_path = self.tmp / f"{name}.err"
        with out_path.open("w") as out_f, err_path.open("w") as err_f:
            proc = subprocess.Popen(
                [str(BUILD_SH), *args],
                cwd=REPO,
                env=self.env(registry, **extra),
                stdout=out_f,
                stderr=err_f,
            )
        return proc, out_path, err_path

    def run_build(self, registry: Path, *args: str, **extra: str) -> subprocess.CompletedProcess:
        return subprocess.run(
            [str(BUILD_SH), *args],
            cwd=REPO,
            env=self.env(registry, **extra),
            capture_output=True,
            text=True,
            timeout=60,
        )

    # ---- deterministic synchronization ---------------------------------

    def wait_for(self, predicate, message: str, timeout: float = 10.0) -> None:
        deadline = time.monotonic() + timeout
        while time.monotonic() < deadline:
            if predicate():
                return
            time.sleep(0.05)
        self.fail(message)

    def wait_for_holder(self, registry: Path, pid: int, timeout: float = 10.0) -> None:
        lock = registry / ".pylon-lock"

        def stamped() -> bool:
            try:
                return f"pid={pid}" in lock.read_text()
            except FileNotFoundError:
                return False

        self.wait_for(stamped, f"build pid {pid} never stamped its registry lock", timeout)

    def wait_for_slot(self, slot: int, pid: int | None = None, timeout: float = 10.0) -> None:
        path = self.slots / f"slot-{slot}"

        def stamped() -> bool:
            try:
                text = path.read_text()
            except (FileNotFoundError, IsADirectoryError):
                return False
            if pid is None:
                return bool(text)
            return f"pid={pid}" in text

        self.wait_for(stamped, f"slot-{slot} never recorded pid {pid}", timeout)

    def wait_for_text(self, path: Path, needle: str, timeout: float = 10.0) -> None:
        def seen() -> bool:
            try:
                return needle in path.read_text(errors="replace")
            except FileNotFoundError:
                return False

        self.wait_for(seen, f"{path.name} never contained {needle!r}", timeout)

    # ---- cases ---------------------------------------------------------

    def test_two_runs_one_lock(self) -> None:
        registry = self.registry("shared")
        release = self.release_file("two")
        first = self.start(registry, ":app:test", STUB_WAIT_FOR=str(release))
        try:
            self.wait_for_holder(registry, first.pid)
            second = self.start(registry, ":app:test")
            out2, err2 = second.communicate(timeout=60)
        finally:
            release.touch()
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
        first = self.start(
            a, ":app:test", STUB_SLEEP="2", PYLON_SLOTS="2", PYLON_WAIT_SECONDS="0"
        )
        second = self.start(
            b, ":app:test", STUB_SLEEP="2", PYLON_SLOTS="2", PYLON_WAIT_SECONDS="0"
        )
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
        release = self.release_file("where")
        holder = self.start(registry, ":ui:compileKotlinJvm", STUB_WAIT_FOR=str(release))
        try:
            self.wait_for_holder(registry, holder.pid)
            result = self.run_build(registry, "--where")
        finally:
            release.touch()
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

    def test_where_probes_the_lock_instead_of_trusting_stale_contents(self) -> None:
        registry = self.registry("where-stale")
        lock = registry / ".pylon-lock"
        # A dead process's line with no flock behind it: the registry is free.
        lock.write_text("pid=999999 ws=/gone started=20260101T000000Z cmd=:old:task\n")
        result = self.run_build(registry, "--where")

        self.assertEqual(0, result.returncode, result.stdout + result.stderr)
        holder_line = next(
            (line for line in result.stdout.splitlines() if line.startswith("holder:")), ""
        )
        self.assertIn("free", holder_line)
        self.assertNotIn("held by", holder_line)

    def test_where_lists_slot_holders_with_pid_liveness(self) -> None:
        registry = self.registry("where-slots")
        release = self.release_file("slots")
        holder = self.start(
            registry, ":app:test", PYLON_SLOTS="2", STUB_WAIT_FOR=str(release)
        )
        stale_slot = self.slots / "slot-2"
        handle = None
        try:
            self.wait_for_slot(1, holder.pid)
            stale_slot.write_text("pid=999999 ws=/gone started=20260101T000000Z cmd=:old:task\n")
            handle = stale_slot.open("r+")
            fcntl.flock(handle, fcntl.LOCK_EX)
            result = self.run_build(registry, "--where", PYLON_SLOTS="2")
        finally:
            if handle is not None:
                fcntl.flock(handle, fcntl.LOCK_UN)
                handle.close()
            release.touch()
            holder.communicate(timeout=60)

        self.assertEqual(0, result.returncode, result.stdout + result.stderr)
        slot1 = next((line for line in result.stdout.splitlines() if "slot-1" in line), "")
        slot2 = next((line for line in result.stdout.splitlines() if "slot-2" in line), "")
        self.assertIn(str(holder.pid), slot1)
        self.assertIn("alive", slot1)
        self.assertIn("999999", slot2)
        self.assertIn("stale", slot2.lower())

    def test_slot_open_failure_is_not_busy(self) -> None:
        registry = self.registry("slot-open")
        # A directory where a slot file belongs cannot be opened, even by root; it is
        # not another build holding the slot.
        (self.slots / "slot-1").mkdir(parents=True, exist_ok=True)
        result = self.run_build(
            registry, ":app:test", PYLON_SLOTS="1", PYLON_WAIT_SECONDS="0"
        )

        self.assertEqual(77, result.returncode, result.stdout + result.stderr)
        combined = result.stdout + result.stderr
        self.assertIn("slot", combined.lower())
        self.assertIn("not busy", combined)
        self.assertNotIn("held by", combined)
        lock = registry / ".pylon-lock"
        self.assertTrue(
            not lock.exists() or lock.read_text().strip() == "",
            "failed slot acquisition must not leave a stamped registry lock",
        )

    def test_invalid_env_is_a_usage_error_before_the_lock(self) -> None:
        cases = [
            ("PYLON_SLOTS", "0"),
            ("PYLON_SLOTS", "-1"),
            ("PYLON_SLOTS", "two"),
            ("PYLON_SLOTS", "1.5"),
            ("PYLON_WAIT_SECONDS", "-1"),
            ("PYLON_WAIT_SECONDS", "ten"),
            ("PYLON_WAIT_SECONDS", "2.5"),
        ]
        for index, (var, value) in enumerate(cases):
            with self.subTest(var=var, value=value):
                registry = self.registry(f"invalid-{index}")
                extra = {var: value}
                if var == "PYLON_SLOTS":
                    # Keep the unpatched script from spinning on a bogus slot count.
                    extra["PYLON_WAIT_SECONDS"] = "0"
                result = self.run_build(registry, ":app:test", **extra)
                combined = result.stdout + result.stderr
                self.assertEqual(2, result.returncode, combined)
                self.assertIn(var, combined)
                self.assertIn("usage", combined.lower())
                self.assertFalse(
                    (registry / ".pylon-lock").exists(),
                    "invalid env must be rejected before the registry lock is stamped",
                )

    def test_slots_bound_concurrency(self) -> None:
        a = self.registry("slot-a")
        b = self.registry("slot-b")
        release = self.release_file("bound")
        first = self.start(
            a, ":app:test", PYLON_SLOTS="1", STUB_WAIT_FOR=str(release)
        )
        try:
            self.wait_for_slot(1, first.pid)
            second = self.run_build(b, ":app:test", PYLON_SLOTS="1", PYLON_WAIT_SECONDS="0")
        finally:
            release.touch()
            first.communicate(timeout=60)

        self.assertEqual(75, second.returncode, second.stdout + second.stderr)
        self.assertIn("slot", (second.stdout + second.stderr).lower())

    def test_default_is_one_slot_and_second_waits(self) -> None:
        a = self.registry("default-a")
        b = self.registry("default-b")
        release = self.release_file("default")
        first = self.start(a, ":app:test", STUB_WAIT_FOR=str(release))
        try:
            self.wait_for_slot(1, first.pid)
            second, out_path, err_path = self.start_captured("second", b, ":app:test")
            try:
                self.wait_for_text(out_path, "waiting for a build slot")
                self.assertIsNone(second.poll(), "second build must wait, not refuse or run")
            finally:
                release.touch()
                out1, err1 = first.communicate(timeout=60)
                second.wait(timeout=60)
        except BaseException:
            release.touch()
            raise
        out2 = out_path.read_text(errors="replace")
        err2 = err_path.read_text(errors="replace")
        self.assertEqual(0, first.returncode, out1 + err1)
        self.assertEqual(0, second.returncode, out2 + err2)
        self.assertIn("waiting for a build slot", out2 + err2)

    def test_interrupted_waiter_clears_lock_and_where_is_free(self) -> None:
        a = self.registry("interrupt-a")
        b = self.registry("interrupt-b")
        release = self.release_file("interrupt")
        holder = self.start(a, ":app:test", STUB_WAIT_FOR=str(release))
        waiter = None
        try:
            self.wait_for_slot(1, holder.pid)
            waiter, out_path, err_path = self.start_captured(
                "waiter", b, ":app:test", PYLON_WAIT_SECONDS="60"
            )
            try:
                self.wait_for_text(out_path, "waiting for a build slot")
                waiter.terminate()
                waiter.wait(timeout=30)
            finally:
                if waiter.poll() is None:
                    waiter.kill()
                    waiter.wait(timeout=30)
            lock_b = b / ".pylon-lock"
            self.assertTrue(
                not lock_b.exists() or lock_b.read_text().strip() == "",
                "a killed waiter must clear its stamped registry lock",
            )
            where = self.run_build(b, "--where")
        finally:
            release.touch()
            holder.communicate(timeout=60)
        self.assertEqual(0, where.returncode, where.stdout + where.stderr)
        holder_line = next(
            (line for line in where.stdout.splitlines() if line.startswith("holder:")), ""
        )
        self.assertIn("free", holder_line)
        self.assertNotIn("held by", holder_line)
        self.assertNotIn(str(waiter.pid), where.stdout)

    def build_log(self, result: subprocess.CompletedProcess) -> str:
        for line in result.stdout.splitlines():
            if line.startswith("== log: "):
                return Path(line[len("== log: "):]).read_text()
        self.fail(f"no log path in build output: {result.stdout + result.stderr}")

    def test_read_only_dependency_cache_is_forwarded_when_enabled(self) -> None:
        registry = self.registry("ro-registry")
        ro = self.registry("ro-cache")
        (ro / "modules-2").mkdir()
        stub = write_stub(self.tmp, 'echo "RO=${GRADLE_RO_DEP_CACHE:-<unset>}"\n')
        result = self.run_build(
            registry,
            ":app:test",
            PYLON_GRADLEW=str(stub),
            PYLON_RO_DEP_CACHE=str(ro),
        )
        self.assertEqual(0, result.returncode, result.stdout + result.stderr)
        self.assertIn(f"RO={ro}", self.build_log(result))

    def test_read_only_dependency_cache_is_unset_when_absent_or_empty(self) -> None:
        registry = self.registry("ro-registry-unset")
        empty = self.registry("ro-cache-empty")
        stub = write_stub(self.tmp, 'echo "RO=${GRADLE_RO_DEP_CACHE:-<unset>}"\n')
        absent = self.run_build(registry, ":app:test", PYLON_GRADLEW=str(stub))
        self.assertEqual(0, absent.returncode, absent.stdout + absent.stderr)
        self.assertIn("RO=<unset>", self.build_log(absent))
        empty_result = self.run_build(
            registry,
            ":app:test",
            PYLON_GRADLEW=str(stub),
            PYLON_RO_DEP_CACHE=str(empty),
        )
        self.assertEqual(0, empty_result.returncode, empty_result.stdout + empty_result.stderr)
        self.assertIn("RO=<unset>", self.build_log(empty_result))

    def test_default_heap_is_three_gib(self) -> None:
        registry = self.registry("three-gib-heap")
        result = self.run_build(registry, ":app:test")
        self.assertEqual(0, result.returncode, result.stdout + result.stderr)
        properties = (registry / "gradle.properties").read_text()
        self.assertIn(
            "org.gradle.jvmargs=-Xmx3072m -XX:MaxMetaspaceSize=1g -Dfile.encoding=UTF-8",
            properties,
        )

    def test_zero_wait_timeout_is_a_clear_refusal(self) -> None:
        a = self.registry("timeout-a")
        b = self.registry("timeout-b")
        release = self.release_file("zero-timeout")
        first = self.start(a, ":app:test", STUB_WAIT_FOR=str(release))
        try:
            self.wait_for_slot(1, first.pid)
            second = self.run_build(b, ":app:test", PYLON_WAIT_SECONDS="0")
        finally:
            release.touch()
            first.communicate(timeout=60)
        self.assertEqual(75, second.returncode, second.stdout + second.stderr)
        self.assertIn("slot", (second.stdout + second.stderr).lower())

    def test_nonzero_wait_timeout_reports_elapsed_seconds(self) -> None:
        a = self.registry("wait-elapsed-a")
        b = self.registry("wait-elapsed-b")
        release = self.release_file("elapsed")
        holder = self.start(a, ":app:test", STUB_WAIT_FOR=str(release))
        try:
            self.wait_for_slot(1, holder.pid)
            started = time.monotonic()
            second = self.run_build(b, ":app:test", PYLON_WAIT_SECONDS="2")
            elapsed = time.monotonic() - started
        finally:
            release.touch()
            holder.communicate(timeout=60)

        combined = second.stdout + second.stderr
        self.assertEqual(75, second.returncode, combined)
        self.assertGreaterEqual(elapsed, 1.0, f"refused before waiting: {elapsed:.2f}s")
        self.assertIn("waiting for a build slot", combined)
        match = re.search(r"waited\s+(\d+)s", combined)
        if match is None:
            self.fail(f"timeout message did not report waited seconds: {combined}")
        self.assertGreaterEqual(int(match.group(1)), 1, combined)
        self.assertIn("slot", combined.lower())


if __name__ == "__main__":
    unittest.main(verbosity=2)
