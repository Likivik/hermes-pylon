#!/usr/bin/env python3
"""Every production `runCatching` must be logged, documented, or on a shrinking budget.

The inventory (docs/plans/2026-11-17-runCatching-inventory.md) classified the existing
sites. This check makes that classification enforceable: a *new* silent swallow fails CI,
and the number of unclassified sites may only go down.

A site counts as classified when either:
  * a log call appears within the block (HermesLog / println / Logger), or
  * one of the markers `inventory: intentional-ignore` / `inventory: handled` appears
    within three lines above it (the reviewed decision, written next to the code).

A second rule covers the shape that bites in coroutines: `runCatching` swallows
`CancellationException`, so a cancelled scope keeps running and its readiness signal can
still fire — or never fire, if cancellation was the reason the work stopped. A `runCatching`
inside a `suspend fun` therefore also needs either a `CancellationException` rethrow in the
same function or the marker `inventory: rethrows-cancellation`.

A third rule rejects an exception handler (`catch`, `onFailure`, `getOrElse`) that turns
the caught exception into a visible UI error without reporting it: a `UiFailure.expected(...)`,
a raw `ErrorState(message = ...)`, or a raw exception-message assignment such as
`state.errorMessage = it.message` / `toast = e.message`. visible technical exception needs
UiFailure.unexpected, or mark an expected domain outcome inventory: expected-ui-error —
the legacy `inventory: handled` marker does not excuse exposing a technical exception, and
the marker only counts for a typed catch or a typed `is ... ->` branch. A fourth rule keeps
raw `ErrorState(message = ...)` constructions at zero: pass a `UiFailure` instead.

This is a lexical rule, not a proof: it cannot see a suspending lambda passed into a plain
function, and it does not follow a site out of the `suspend fun` that holds it. It catches the
common case — work wrapped where cancellation matters — and the AGENTS.md rule supplies the
judgement for the rest.

The budget below is the current tail. Lower it whenever you classify a site; the check
fails if the budget is stale in either direction, so it cannot quietly drift.
"""

from __future__ import annotations

import argparse
import re
import sys
from pathlib import Path

# Current number of unclassified production sites. Only ever decrease.
MAX_UNCLASSIFIED = 0

# Current number of `runCatching` sites lexically inside a `suspend fun` without a
# CancellationException rethrow or the rethrow marker. Only ever decrease.
MAX_UNSWEPT_IN_SUSPEND = 12

# Current number of catch/onFailure/getOrElse handlers that turn an exception into a
# visible UI error without reporting it or marking a truly expected outcome.
MAX_VISIBLE_EXCEPTION_SITES = 0

# Current number of raw `ErrorState(message = ...)` constructions. Only ever decrease.
MAX_RAW_ERROR_STATE_SITES = 0

LOG_RE = re.compile(r"HermesLog\.|println\(|Logger\.")
MARKERS = ("inventory: intentional-ignore", "inventory: handled")
RUN_CATCHING_RE = re.compile(r"runCatching\s*\{")
SUSPEND_FUN_RE = re.compile(r"\bsuspend\s+fun\b")
CANCELLATION_RE = re.compile(r"\bCancellationException\b")
RETHROW_MARKER = "inventory: rethrows-cancellation"
EXPECTED_UI_ERROR_MARKER = "inventory: expected-ui-error"

GENERIC_EXCEPTION_TYPES = frozenset({"Exception", "Throwable", "RuntimeException", "Error", "Any"})
HANDLER_RE = re.compile(
    r"(?:\bcatch\s*\((?P<catch>[^)]*)\)\s*\{)|(?:\.\s*(?P<call>onFailure|getOrElse)\s*\{)"
)
UI_FAILURE_EXPECTED_RE = re.compile(r"\bUiFailure\s*\.\s*expected\s*\(")
UI_FAILURE_UNEXPECTED_RE = re.compile(r"\bUiFailure\s*\.\s*unexpected\b")
ERROR_STATE_RE = re.compile(r"\bErrorState\s*\(")
UI_MESSAGE_ASSIGNMENT_RE = re.compile(
    r"\b(?:[A-Za-z_]\w*\.)?(?P<target>errorMessage|toast|toastMessage|dialog\w*Error|banner|snackbar)"
    r"\s*=(?!=)\s*"
)


def production_files(root: Path) -> list[Path]:
    files: list[Path] = []
    for pattern in ("*/src/*Main/**/*.kt",):
        for path in root.glob(pattern):
            if "build/" in path.parts:
                continue
            files.append(path)
    return sorted(set(files))


def unclassified_sites(root: Path) -> list[str]:
    sites: list[str] = []
    for path in production_files(root):
        rel = path.relative_to(root).as_posix()
        text = path.read_text(encoding="utf-8", errors="ignore")
        lines = text.split("\n")
        for match in RUN_CATCHING_RE.finditer(text):
            line_no = text[: match.start()].count("\n") + 1
            block_tail = text[match.end() : match.end() + 700]
            if LOG_RE.search(block_tail):
                continue
            context = "\n".join(lines[max(0, line_no - 4) : line_no + 1])
            if any(marker in context for marker in MARKERS):
                continue
            sites.append(f"{rel}:{line_no}")
    return sites


def suspend_bodies(text: str) -> list[tuple[int, int]]:
    """Span of every `suspend fun` body that uses braces; expression bodies are skipped."""
    spans: list[tuple[int, int]] = []
    for match in SUSPEND_FUN_RE.finditer(text):
        opening = text.find("{", match.end())
        if opening < 0:
            continue
        depth = 0
        for index in range(opening, len(text)):
            char = text[index]
            if char == "{":
                depth += 1
            elif char == "}":
                depth -= 1
                if depth == 0:
                    spans.append((opening, index))
                    break
    return spans


def unswept_in_suspend_sites(root: Path) -> list[str]:
    """Sites inside a `suspend fun` whose function never mentions cancellation."""
    sites: list[str] = []
    for path in production_files(root):
        rel = path.relative_to(root).as_posix()
        text = path.read_text(encoding="utf-8", errors="ignore")
        for start, end in suspend_bodies(text):
            body = text[start:end]
            if CANCELLATION_RE.search(body) or RETHROW_MARKER in body:
                continue
            for match in RUN_CATCHING_RE.finditer(body):
                line_no = text[: start + match.start()].count("\n") + 1
                sites.append(f"{rel}:{line_no}")
    return sites


def balanced_end(text: str, start: int, open_char: str, close_char: str, limit: int = 4000) -> int:
    """End index of the balanced group beginning at `start`, skipping strings and comments."""
    depth = 0
    index = start
    end = min(len(text), start + limit)
    quote: str | None = None
    line_comment = False
    block_comment = False
    escape = False
    while index < end:
        char = text[index]
        following = text[index + 1] if index + 1 < end else ""
        if line_comment:
            if char == "\n":
                line_comment = False
        elif block_comment:
            if char == "*" and following == "/":
                block_comment = False
                index += 1
        elif quote is not None:
            if quote == '"""':
                if text.startswith('"""', index):
                    quote = None
                    index += 2
            elif escape:
                escape = False
            elif char == "\\":
                escape = True
            elif char == quote:
                quote = None
        elif char == "/" and following == "/":
            line_comment = True
            index += 1
        elif char == "/" and following == "*":
            block_comment = True
            index += 1
        elif char == '"':
            if text.startswith('"""', index):
                quote = '"""'
                index += 2
            else:
                quote = '"'
        elif char == "'":
            quote = "'"
        elif char == open_char:
            depth += 1
        elif char == close_char:
            depth -= 1
            if depth == 0:
                return index
        index += 1
    return -1


def handler_blocks(text: str) -> list[tuple[str, str, str, int, int]]:
    """(kind, catch_type, variable, start, end) for every catch/onFailure/getOrElse handler."""
    handlers: list[tuple[str, str, str, int, int]] = []
    for match in HANDLER_RE.finditer(text):
        opening = match.end() - 1
        closing = balanced_end(text, opening, "{", "}")
        if closing < 0:
            continue
        body = text[opening + 1 : closing]
        if match.group("catch") is not None:
            kind = "catch"
            signature = re.match(r"\s*(?:val\s+)?([A-Za-z_]\w*)\s*:\s*([\w.]+)", match.group("catch"))
            if signature is None:
                continue
            variable, catch_type = signature.group(1), signature.group(2)
        else:
            kind = match.group("call")
            catch_type = ""
            parameter = re.match(r"\s*(?:\(\s*)?([A-Za-z_]\w*)\s*(?::[^->]+)?(?:\))?\s*->", body)
            variable = parameter.group(1) if parameter else "it"
        handlers.append((kind, catch_type, variable, opening, closing))
    return handlers


def references_exception(text: str, variable: str) -> bool:
    if not variable or variable == "_":
        return False
    escaped = re.escape(variable)
    if re.search(rf"\b{escaped}\b\s*(?:\.\s*(?:message|localizedMessage|toString)\b|::\s*class\b)", text):
        return True
    return re.search(rf"\$\{{?\s*{escaped}\b", text) is not None


def marker_above(lines: list[str], line_no: int, marker: str) -> bool:
    context = "\n".join(lines[max(0, line_no - 4) : line_no + 1])
    return marker in context


def is_expected_typed_outcome(kind: str, catch_type: str) -> bool:
    """A typed catch is an expected domain outcome, not a generic technical handler."""
    if kind != "catch":
        return False
    simple = catch_type.split(".")[-1]
    return bool(simple) and simple not in GENERIC_EXCEPTION_TYPES and simple != "CancellationException"


def expected_marker_allows(kind: str, catch_type: str, body: str, site_kind: str) -> bool:
    if site_kind == "raw_error_state":
        return False
    if is_expected_typed_outcome(kind, catch_type):
        return True
    return re.search(r"\bis\s+[A-Z][\w.]*\s*->", body) is not None


def assignment_exposes_exception(rhs: str, variable: str) -> bool:
    """The assigned value surfaces the caught exception's message/type, including interpolation."""
    return references_exception(rhs, variable)


UI_MESSAGE_CALL_RE = re.compile(
    r"\b(?:showToast|showSnackbar|showBanner)\s*\("
)


def is_cancellation_rethrow(kind: str, catch_type: str, variable: str, body: str) -> bool:
    if kind != "catch" or catch_type.split(".")[-1] != "CancellationException":
        return False
    return re.search(rf"\bthrow\s+{re.escape(variable)}\b", body) is not None


def visible_exception_sites(root: Path) -> list[str]:
    """Exception handlers that expose a technical exception to UI without reporting it.

    A handler is reported/logged when it calls `UiFailure.unexpected`,
    `reportUnexpectedFailure`, or a logger. The legacy `inventory: handled` marker does
    not excuse exposing a technical exception; only `inventory: expected-ui-error` does,
    and only when the handler is a specific expected outcome (a typed catch or a typed
    `is ... ->` branch).
    """
    sites: list[str] = []
    for path in production_files(root):
        rel = path.relative_to(root).as_posix()
        text = path.read_text(encoding="utf-8", errors="ignore")
        lines = text.split("\n")
        for kind, catch_type, variable, opening, closing in handler_blocks(text):
            body = text[opening + 1 : closing]
            if is_cancellation_rethrow(kind, catch_type, variable, body):
                continue
            logged = LOG_RE.search(body) is not None or "reportUnexpectedFailure" in body
            reported = logged or UI_FAILURE_UNEXPECTED_RE.search(body) is not None
            found: list[tuple[int, str]] = []
            for expected in UI_FAILURE_EXPECTED_RE.finditer(body):
                paren = expected.end() - 1
                paren_end = balanced_end(body, paren, "(", ")", limit=800)
                arguments = body[paren + 1 : paren_end if paren_end >= 0 else min(len(body), paren + 800)]
                if variable != "_" and (
                    re.search(rf"\b{re.escape(variable)}\b", arguments) is not None
                    or references_exception(body, variable)
                ):
                    found.append((expected.start(), "expected_ui"))
            if logged:
                found = []
            if not found and not reported and references_exception(body, variable):
                for error_state in ERROR_STATE_RE.finditer(body):
                    paren = error_state.end() - 1
                    paren_end = balanced_end(body, paren, "(", ")")
                    arguments = body[paren + 1 : paren_end if paren_end >= 0 else min(len(body), paren + 2000)]
                    if re.search(rf"\b{re.escape(variable)}\b", arguments) is not None:
                        found.append((error_state.start(), "raw_error_state"))
                        break
                if not found and not is_expected_typed_outcome(kind, catch_type):
                    for assignment in UI_MESSAGE_ASSIGNMENT_RE.finditer(body):
                        rhs = body[assignment.end() : assignment.end() + 300]
                        if assignment_exposes_exception(rhs, variable):
                            found.append((assignment.start(), "raw_message_exposure"))
                            break
                    if not found:
                        for call in UI_MESSAGE_CALL_RE.finditer(body):
                            paren = call.end() - 1
                            paren_end = balanced_end(body, paren, "(", ")", limit=1200)
                            arguments = body[
                                paren + 1 : paren_end if paren_end >= 0 else min(len(body), paren + 1200)
                            ]
                            if references_exception(arguments, variable):
                                found.append((call.start(), "raw_message_call"))
                                break
            for offset, site_kind in found:
                absolute = opening + 1 + offset
                line_no = text[:absolute].count("\n") + 1
                if marker_above(lines, line_no, EXPECTED_UI_ERROR_MARKER) and expected_marker_allows(
                    kind, catch_type, body, site_kind
                ):
                    continue
                sites.append(f"{rel}:{line_no}")
    return sites


def raw_error_state_sites(root: Path) -> list[str]:
    """Raw `ErrorState(message = ...)` calls; `ErrorState(failure = ...)` is the only shape."""
    sites: list[str] = []
    for path in production_files(root):
        rel = path.relative_to(root).as_posix()
        text = path.read_text(encoding="utf-8", errors="ignore")
        for match in ERROR_STATE_RE.finditer(text):
            if re.search(r"\bfun\s+$", text[max(0, match.start() - 8) : match.start()]):
                continue
            opening = match.end() - 1
            closing = balanced_end(text, opening, "(", ")", limit=2000)
            arguments = text[opening + 1 : closing if closing >= 0 else min(len(text), opening + 2000)]
            if re.search(r"\bmessage\s*=", arguments) or not re.search(r"\bfailure\b", arguments):
                line_no = text[: match.start()].count("\n") + 1
                sites.append(f"{rel}:{line_no}")
    return sites


def check(
    root: Path,
    budget: int,
    suspend_budget: int | None = None,
    visible_budget: int = 0,
    raw_error_budget: int = 0,
) -> tuple[list[str], list[str]]:
    sites = unclassified_sites(root)
    problems: list[str] = []
    notes: list[str] = []
    if len(sites) > budget:
        problems.append(
            f"{len(sites)} unclassified silent catches, budget is {budget} — "
            "log it, or mark it `inventory: intentional-ignore` / `inventory: handled`"
        )
        for site in sites:
            notes.append(f"  unclassified {site}")
    elif len(sites) < budget:
        problems.append(
            f"{len(sites)} unclassified silent catches but the budget is {budget} — "
            f"lower MAX_UNCLASSIFIED to {len(sites)} so the ratchet keeps its value"
        )
    if suspend_budget is not None:
        unswept = unswept_in_suspend_sites(root)
        if len(unswept) > suspend_budget:
            problems.append(
                f"{len(unswept)} `runCatching` sites inside a `suspend fun` without a cancellation "
                f"rethrow, budget is {suspend_budget} — rethrow CancellationException, or mark it "
                f"`{RETHROW_MARKER}`"
            )
            for site in unswept:
                notes.append(f"  unswept {site}")
        elif len(unswept) < suspend_budget:
            problems.append(
                f"{len(unswept)} unswept sites in suspending code but the budget is {suspend_budget} — "
                f"lower MAX_UNSWEPT_IN_SUSPEND to {len(unswept)}"
            )

    visible = visible_exception_sites(root)
    if len(visible) > visible_budget:
        problems.append(
            f"{len(visible)} visible exception sites, budget is {visible_budget} — "
            f"visible technical exception needs UiFailure.unexpected, or mark an expected domain "
            f"outcome {EXPECTED_UI_ERROR_MARKER}"
        )
        for site in visible:
            notes.append(f"  visible {site}")
    elif len(visible) < visible_budget:
        problems.append(
            f"{len(visible)} visible exception sites but the budget is {visible_budget} — "
            f"lower MAX_VISIBLE_EXCEPTION_SITES to {len(visible)}"
        )

    raw = raw_error_state_sites(root)
    if len(raw) > raw_error_budget:
        problems.append(
            f"{len(raw)} raw ErrorState(message = ...) sites, budget is {raw_error_budget} — "
            "pass `failure: UiFailure` instead"
        )
        for site in raw:
            notes.append(f"  raw-error-state {site}")
    elif len(raw) < raw_error_budget:
        problems.append(
            f"{len(raw)} raw ErrorState(message = ...) sites but the budget is {raw_error_budget} — "
            f"lower MAX_RAW_ERROR_STATE_SITES to {len(raw)}"
        )
    return problems, notes


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--repo-root", default=Path(__file__).resolve().parent.parent)
    args = parser.parse_args()
    root = Path(args.repo_root).resolve()

    problems, notes = check(
        root,
        MAX_UNCLASSIFIED,
        MAX_UNSWEPT_IN_SUSPEND,
        MAX_VISIBLE_EXCEPTION_SITES,
        MAX_RAW_ERROR_STATE_SITES,
    )
    if problems:
        for problem in problems:
            print(f"FAIL {problem}")
        for note in notes[:20]:
            print(note)
        if len(notes) > 20:
            print(f"  ... and {len(notes) - 20} more")
        return 1

    print(
        f"OK {MAX_UNCLASSIFIED} unclassified silent catches, "
        f"{MAX_UNSWEPT_IN_SUSPEND} unswept sites in suspending code, "
        f"{MAX_VISIBLE_EXCEPTION_SITES} visible exception sites and "
        f"{MAX_RAW_ERROR_STATE_SITES} raw ErrorState sites, no new ones (budget is a ratchet)"
    )
    return 0


if __name__ == "__main__":
    sys.exit(main())
