# Test retrofit: paging / hasOlderMessages regression suite

Date: 2026-12-02
Status: planned — nothing runs until "go"

## Goal

Make the Room-gap fix (unify `hasOlderMessages` to one source of truth) durable by retrofitting
the existing tests into a regression suite that fails on `508e26a3` and passes after the fix.
Then commit fix + tests and push.

- Time: 2:30 total. Phases 0-6 about 1:50. Phase 8 is the proof. Phase 9 delivers.
- In: shared reducer tests (order permutations, hydrate edges, boundaries), one `loadOlder` gate
  test, one ViewModel wiring test, one browser E2E rewrite.
- Out: new browser permutations, API-level tests, anything beyond the paging defect.

## Architecture

- **Fix (uncommitted):** `hasOlderMessages` collapses from 3 writers / 3 gates to one reducer
  decision: `hasOlder == server-has-more && local window does not reach global oldest`.
- **Test shape:** fixtures first, then invariant helpers. Every later test calls
  `assertHasOlderInvariant(...)` + `assertContiguous(...)` instead of spot `assertEquals`.
- **Layering:** shared reducer tests (Phases 2-5) carry the state machine; one ViewModel test
  (Phase 6) carries the wiring; one E2E (Phase 7) carries the real reload path. The E2E asserts
  the mechanism (resume path taken, `loadOlder` cursor sent, contiguous ids), never the symptom
  ("old text eventually appears" can pass via the cold-open fallback that hides the bug).

## Workspace rules

- Working copy: `/Git/hermes/.workspaces/hermes-pylon/hermes-pylon-8a31b1-mp6`.
- jj workspace: never `git stash`, never `git checkout`. Phase 8 red-run uses a **fresh git
  worktree** at `508e26a3` instead.
- Stage only: the 6 modified source/test files + `deploy/test/browser/paging.spec.ts`. The ~130
  `D` entries in `git status` are jj workspace noise — leave untouched.
- Test pod: `http://127.0.0.1:18080` via `deploy/test/pod.sh`; seed via `deploy/test/seed.py`.
  Test token comes from env (`PYLON_TEST_TOKEN`) only — no default, never hardcoded.

## Tasks

### Task 0: baseline (5 min)

- [ ] Read `shared/src/commonMain/kotlin/com/m57/hermescontrol/ui/chat/TranscriptReducer.kt`.
      Confirm the event surface (`HistoryLoaded`, `ResumeHydrate`, older-page result, sync) and
      where `hasOlderMessages` lives after the fix.
- [ ] Confirm the server page size (test assumes N=30) — check the seed/pod config or the
      loader's request size.
- [ ] Record `git diff` for the 6 modified files as the fix-of-record.
- Files: `TranscriptReducer.kt`, `git diff`.
- Verify: event names and page size written down before any test code.

### Task 1: shared fixtures (10 min)

- [ ] Create `shared/src/commonTest/kotlin/com/m57/hermescontrol/ui/chat/ChatTestFixtures.kt`:
      `msg(id)`, `page(n, hasMore, startAt)`, `assertContiguous(state)`,
      `assertHasOlderInvariant(state, serverHasMore, localOldestId, globalOldestId)`.
- [ ] Invariant text in the helper KDoc: `hasOlder == serverHasMore && localOldestId > globalOldestId`.
- Files: `ChatTestFixtures.kt` (new).
- Verify: compiles; a dummy test calling both helpers passes.

### Task 2: order independence (25 min)

- [ ] `HistoryPagingTest.kt`: permutation table over the four events (resume hydrate, older
      page, sync, cold load). Assert **equality of final state** across orderings:
      `resume -> sync` == `sync -> resume`; `older -> hydrate` == `hydrate -> older`.
- [ ] `cold -> sync` must not clear a server-confirmed `hasOlder=true`.
- [ ] Duplicate `HistoryLoaded` / duplicate older page is idempotent.
- Files: `shared/src/commonTest/kotlin/com/m57/hermescontrol/ui/chat/HistoryPagingTest.kt`.
- Verify: table-driven; every ordering lands on the invariant helper.

### Task 3: hydrate edges (20 min)

- [ ] Four named cases in `TranscriptReducerTest.kt`, each asserting the flag directly:
      1. hydrate window ends above local oldest -> gap remains, flag stays true;
      2. hydrate covers through global oldest -> flag false;
      3. hydrate empty -> flag from server metadata, not page length;
      4. partial overlap -> no duplicate ids, contiguity holds.
- Files: `shared/src/commonTest/kotlin/com/m57/hermescontrol/ui/chat/TranscriptReducerTest.kt`.
- Verify: each case fails on the pre-fix gate logic (checked in Task 8).

### Task 4: boundary seeds (10 min)

- [ ] Against page size N: seed N-1, N, N+1. Assert first request, flag value, and that no
      empty page request fires at the boundary.
- Files: `TranscriptReducerTest.kt` (or `HistoryPagingTest.kt`, wherever first-page planning
      lives — `ChatHistoryLoader.kt` / `HistoryLoadFence.kt` are the related mains).
- Verify: all three seeds run; N and N+1 both covered.

### Task 5: loadOlder gate (10 min)

- [ ] New `shared/src/commonTest/kotlin/com/m57/hermescontrol/ui/chat/OlderPageRequestTest.kt`:
      `loadOlder` fires in the partial-hydrate state where pre-fix produced `flag=false`;
      refuses only when flag is false **and** window reaches the oldest.
- Files: `OlderPageRequestTest.kt` (new).
- Verify: this is the cheap pin of the exact regression — must be red on `508e26a3`.

### Task 6: ViewModel wiring (15 min)

- [ ] One test in `app/src/test/java/com/m57/hermescontrol/ui/chat/ChatViewModelTest.kt`:
      reload -> resume emits `ResumeHydrate` with the right `olderAvailable`, next `loadOlder`
      is allowed. Assert resulting ids + flag via public state only (no private poking).
- [ ] Here decide E2E re-click: if the auto-restore path needs it, keep; else drop.
- Files: `ChatViewModelTest.kt`; read `ui/src/commonMain/kotlin/com/m57/hermescontrol/ui/chat/ChatViewModel.kt`.
- Verify: passes on the fix; behavioral (not timing) failure on pre-fix.

### Task 7: E2E rewrite (25 min)

- [ ] `deploy/test/browser/paging.spec.ts`: delete the ~2s sleep and the blind re-click; wait
      on the resume-ack signal instead. One scroll-to-top.
- [ ] Assert: rendered ids contiguous across the seeded range; `CHATDIAG resumeHydrate` present
      (diagnostics only, not pass/fail); no cold-open fallback request masking the resume path.
- Files: `deploy/test/browser/paging.spec.ts`.
- Verify: `npx playwright test deploy/test/browser/paging.spec.ts` green on the fix.

### Task 8: prove red (10 min) — THE GATE

- [ ] Fresh worktree at `508e26a3` (NOT stash/checkout in the jj workspace):
      `git worktree add /tmp/pylon-red 508e26a3`.
- [ ] Port only the new/changed test files into the worktree; run shared tests there.
- [ ] Expect behavioral failure (missing range / wrong cursor / wrong flag) — never a timeout.
- If a test does not fail on `508e26a3`, rewrite that test before anything else.
- Verify: red output recorded; `git worktree remove /tmp/pylon-red` afterwards.

### Task 9: green and deliver (15 min)

- [ ] Focused shared tests -> `ChatViewModelTest` -> one browser run.
- [ ] `git diff --check`; stage only the 6 files + `paging.spec.ts`; commit fix + tests; push.

## Commands

```sh
cd /Git/hermes/.workspaces/hermes-pylon/hermes-pylon-8a31b1-mp6

# Task 9 — focused tests (names adjusted to the module layout confirmed in Task 0)
./gradlew :shared:desktopTest --tests '*TranscriptReducerTest*' --tests '*HistoryPagingTest*' --tests '*OlderPageRequestTest*'
./gradlew :app:testDebugUnitTest --tests '*ChatViewModelTest*'   # or the JVM equivalent

# Task 7 — browser E2E (pod at 127.0.0.1:18080 must be up)
npx playwright test deploy/test/browser/paging.spec.ts

# Task 8 — red proof in an isolated worktree
git worktree add /tmp/pylon-red 508e26a3
# (copy test files over, run the focused tests inside /tmp/pylon-red, expect behavioral failures)
git worktree remove /tmp/pylon-red

# Task 9 — deliver
git diff --check
git add <the 6 modified files> deploy/test/browser/paging.spec.ts
git commit -m 'fix(chat): unify hasOlderMessages to one source of truth; add paging regression tests'
git push
```

## Verification

- [ ] `./gradlew :shared:desktopTest` green for the three shared test classes.
- [ ] `ChatViewModelTest` green, asserting public state only.
- [ ] `npx playwright test deploy/test/browser/paging.spec.ts` green against the seeded pod;
      no fixed sleeps remain in the spec.
- [ ] Red proof: every carried test fails behaviorally on `508e26a3` worktree (Task 8 recorded).
- [ ] `git diff --check` clean; commit contains exactly the 6 files + `paging.spec.ts`.
- [ ] Push confirmed on the remote; then HOLD for the user.

## Decisions needed

1. **Plan location:** written to `docs/plans/` per repo convention. Move to `.hermes/plans/` if
   you want it out of the repo.
2. **E2E re-click:** keep only if Task 6 shows the auto-restore path needs it (default: drop).

## Open questions

- Server page size vs the test's N=30 assumption — Task 0 settles it.
- Exact gradle test task names for shared commonTest — Task 0 settles it.
