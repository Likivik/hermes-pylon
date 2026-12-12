#!/usr/bin/env python3
"""Fail when a test report shows a crashed instrumentation or fewer tests than the floor.

AGP records a crashed instrumentation as a passing *test result* named `testRunFailed`, so a build
that ran nothing can still print BUILD SUCCESSFUL. This checks the reports, not the exit code.
"""
from __future__ import annotations

import argparse
import glob
import os
import sys
import xml.etree.ElementTree as ET

CRASH_MARKERS = {"testRunFailed"}


def find_reports(directory: str, pattern: str) -> list[str]:
    return sorted(glob.glob(os.path.join(directory, "**", pattern), recursive=True))


def parse_report(path: str) -> ET.Element:
    # These reports come from our own build, but a DTD inside one is never legitimate, and stdlib
    # ElementTree expands internal entities (the billion-laughs vector). Refusing the doctype keeps
    # stdlib parsing - no defusedxml dependency - with no reachable expansion path.
    with open(path, "rb") as handle:
        blob = handle.read()
    if b"<!DOCTYPE" in blob or b"<!ENTITY" in blob:
        raise ValueError(f"{path} declares a doctype or entities; refusing to parse")
    return ET.fromstring(blob)


def summarise(paths: list[str]) -> tuple[int, int, int, list[tuple[str, str]]]:
    tests = failures = errors = 0
    crashed: list[tuple[str, str]] = []
    for path in paths:
        root = parse_report(path)
        for suite in root.iter("testsuite"):
            tests += int(suite.get("tests", 0) or 0)
            failures += int(suite.get("failures", 0) or 0)
            errors += int(suite.get("errors", 0) or 0)
        for case in root.iter("testcase"):
            if case.get("name") in CRASH_MARKERS:
                crashed.append((path, case.get("name") or ""))
    return tests, failures, errors, crashed


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--dir", required=True, help="directory that holds the report XML")
    parser.add_argument("--pattern", default="*.xml")
    parser.add_argument("--min-tests", type=int, default=1)
    parser.add_argument(
        "--allow-missing",
        action="store_true",
        help="a missing directory is fine (jobs that legitimately run no tests)",
    )
    args = parser.parse_args(argv)

    paths = find_reports(args.dir, args.pattern)
    if not paths:
        if args.allow_missing:
            print(f"no reports under {args.dir} (allowed)")
            return 0
        print(f"FAIL: no test reports under {args.dir}")
        return 1

    tests, failures, errors, crashed = summarise(paths)
    if crashed:
        path, name = crashed[0]
        print(f"FAIL: the run crashed instead of running tests ({name}) in {path}")
        return 1
    if tests < args.min_tests:
        print(f"FAIL: {tests} tests reported, floor is {args.min_tests}")
        return 1

    print(f"OK: {tests} tests, {failures} failures, {errors} errors, {len(paths)} report(s)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
