# Local-only plan, rewritten against its own mistakes

**Rewritten 2026-12-12** after main moved from 8 December to 11 December (`#387`). Every assumption below
was re-checked against that base with a command, not remembered.

**Rules.** Local by default: nothing leaves the machine — no branch on origin, no PR, no merge — and
nothing is served either: no bundle, no dev server, no browser, no port. Visual judgement is the human's.
The gates are tests, types, guards and a compile.

**The one exception, dated.** On 2026-12-12 the human lifted the publishing rule for this change: it is
published as two pull requests that nobody merges on my side. Everything else in this document still
holds — nothing is served, and no pixel claim is made.

**Rules that did.** Nothing is committed as fact until it is re-read from the current tree. A plan older
than the code it describes is a rumour.

---

## 1. What the previous version got wrong

| Mistake | What it cost | What this version does |
|---|---|---|
| Acceptance by my own screenshot hashes | Slow, and it is exactly the judgement the human wants to own; a hash proves "unchanged", not "correct" | Gates are tests and guards only; no pixel claims anywhere |
| Promised a handoff: "serve the bundle on a local port" | A capability the human explicitly did not want | §6 forbids serving anything |
| Assumed chat needed a session drawer | The app already owns a modal drawer that every screen receives; a second one is a design decision | Slice dropped, with the evidence recorded |
| Assumed prefetch was free performance | The no-prefetch strategy is a deliberate ANR mitigation for very large Markdown blocks, with a test enforcing it | Slice dropped; the question moved to an issue (#367) instead of a patch |
| Assumed the font preload was already correct | The entry warms `FontFamily.Default` — the fallback — while the type scale paints in the theme family, and the machine font is never warmed | Became the one slice that survived, now with a guard that fails on the defect |
| Wrote the plan once and trusted it | Main moved 4 days and ~25 merges; the "verified context" section silently aged | §3 is re-verified with dates and commands; §7 says when to re-check |

---

## 2. Where the work stands, checked 2026-12-12

Base: `main@origin` at `#387` ("chat and connect tests inject their dispatchers"), 2026-12-11 20:49 MSK.

| Shipped earlier | Still in the tree |
|---|---|
| Rail-or-drawer decision (#359) | yes — `chatLayoutMode` + the container-width read + pointer probe all present |
| Web keyboard insets (#362) | yes — the viewport flag and the safe-drawing padding both present |
| The five-slice plan (#357) | yes — `2026-12-08-cmp-113-payoffs.md` |
| The status table (#364) | **not merged** — PR still open, `BEHIND` |

---

## 3. Assumptions, re-verified rather than remembered

Each row was produced today by a command on the current base. A row without a command is not an assumption,
it is a guess, and guesses do not belong in a plan.

| # | Assumption | Verdict 2026-12-12 |
|---|---|---|
| A1 | The web entry still fails to preload the families the type scale paints with | **TRUE.** Main preloads `FontFamily.Default` and the icon subset. The guard's own rules, run against main's entry, report the theme family and the machine font missing. |
| A2 | The rail decision from #359 is intact and was not refactored away | **TRUE.** Decision function, container-width read and pointer probe are all on main. |
| A3 | The web inset handling from #362 is intact | **TRUE.** Viewport flag and safe-drawing padding present. |
| A4 | Prefetch is still deliberately disabled, with a test | **TRUE.** The strategy and its test are on main. |
| A5 | My local stack applies cleanly to the new base | **TRUE.** Rebased onto `#387` with no conflicts; 159 files arrived from main without touching my two changes. |
| A6 | The gates still pass on the new base | **TRUE.** `:ui` 218 and `:shared` 553 tests, ktlint green, wasm target compiles. |
| A7 | The font guard passes with the fix and fails without it | **TRUE.** Green on my change; red with exactly two names when run against main's entry. |
| A8 | The earlier issue about prefetch is still open | **TRUE.** #367 open, unassigned. |

---

## 4. What is actually left

One slice, and it is already written:

### S1 — Preload the families the type scale paints with

**The defect.** The entry warms the fallback family and the icon subset. Every text role resolves to the
theme's bundled family, and code blocks resolve to the machine font — neither was preloaded, so the first
words can paint in a face that is about to be replaced.

**The fix.** Build the theme family and the machine font in composition, preload both next to the icon
subset. Done in the local change on this branch.

**The guard.** `scripts/check_font_preload.py` derives the first-paint families from the theme itself — the
typography builder's default argument and the machine-font style — and fails when the entry does not
preload one. It follows the alias the entry must use, because family builders are composable and cannot be
called inside a coroutine. A self-check proves the matcher can fail, and `local-tests.sh fonts` runs both.

**Its gate.** Guard red on main, green on the change; 218 + 553 tests; ktlint; wasm compile. No pixel claim.

**What it does not claim.** That first paint is now correct or fast. Only that the families the design uses
are resident before text is drawn, and that a future family cannot be forgotten silently.

**Review findings, 2026-12-12.** Two were found while verifying this slice, and both are recorded here so
they are not re-discovered:

- The guard could pass **vacuously**: if its pattern stopped matching the theme, it derived zero families
  and reported success. It now fails with "the rule has gone stale" instead of congratulating itself.
  Proven by feeding it a theme it cannot parse.
- The guard runs **only** through `local-tests.sh`, which no workflow invokes. If this change ever ships,
  wiring it into CI is part of shipping it — otherwise the protection exists on one machine and expires
  with it.

---

## 5. What is not a slice, and why

- **A chat drawer.** The app-level drawer already exists and every screen is handed the way to open it. A
  second drawer on one screen is a product decision.
- **Prefetch.** It is an ANR mitigation, not an oversight. #367 holds the question and the conditions for
  reopening it.
- **The browser-test DSL.** Refused by the compiler plugin for the wasm target.
- **Renders.** The pinned Android SDK on this host is older than the project's compile target.

---

## 6. No handoff, no server

This plan ends when the gates are green and the workspace holds the change. It serves nothing, opens no
port, and starts no pod. What a person runs, they run themselves.

---

## 7. When this plan expires

Re-verify §3 before acting on it if any of these is true: more than three days have passed since the date in
its header; main has gained merges touching the chat shell, the web entry, or the theme; or a gate in §4
stops passing for reasons this document does not explain.

A plan that cannot say when it is stale will be believed long after it is wrong. That is the mistake this
version exists to correct.
