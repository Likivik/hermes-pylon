# Contract hardening after live-gateway recording

Follow-up to `docs/plans/2026-12-21-live-gateway-fixture-recording.md` (R0–R3 merged:
record mode, SupportedServers range, 33 recorded HTTP fixtures, WS recorder + recorded
WS fixtures, one-command `deploy/test/record.sh`).

Goal: close the remaining contract gaps the live probes exposed, in small PRs.
Reordered after review: live defects first, diagnostics after.

## Verified open items (2026-12-22)

1. **Live-defect risk:** nix-env gateway is 1.0.6 (`bfc3c81c`); recorded/tested floor
   is 1.0.8 (`a6a70598`). The connect policy's Refuse branch can fire against the only
   real deployment target.
2. **Generation-gated verbs:** live requires `execution_generation` for
   `session.redirect`/`session.steer` (4001) and rejects `session.interrupt` without
   it (`stale_generation`). Pylon sends it only when known and otherwise falls back to
   plain prompt — unverified that no path sends the verbs bare.
3. **Replay epoch source:** live replay needs the **per-session** `replay_epoch` (from
   `session.create`/event frames), not `gateway.ready`'s process epoch. Pylon's resume
   path must be audited or replays come back empty on 1.0.8.
4. **Retry semantics untested:** nobody has resent the *same* `submission_id` after a
   refusal; if the gateway dedupes on it, byte-identical retry could silently no-op —
   or silently skip a turn that was actually admitted.
5. Routes vs live `/openapi.json` were never cross-checked (358 paths live; typed
   HttpRoute descriptors cover only the recorded subset). WS verbs were pruned earlier
   on introspection evidence but never diffed against the live method list either.
6. `/api/health` itself has no recorded fixture; the connect-time support probe is
   tested only with a MockEngine body.
7. Manual CI recording job from R3 was optional and is not wired.

## Stages (one PR each)

### S1 — Live-defect closure: floor decision + generation-gated verbs
- Decide the 1.0.6 question explicitly, with evidence: boot the nix-env gateway,
  record a minimal envelope set for the Tier-0 routes (or at minimum `/api/health`
  + the recorded-drift-prone routes), and either lower the floor to a tested 1.0.6 or
  keep 1.0.8 with an explicit "known-untested-below" note in the supported-range doc
  comment AND soften the Refuse branch (Refuse only below a hard floor that is itself
  evidence-backed; between untested-lower and floor → WarnOnce, never brick the only
  real target). Acceptance: no configuration where the declared policy refuses the
  nix-env gateway; the decision and evidence are in the plan.
- Audit every call site of redirect/steer/interrupt: prove the fallback never sends
  the verb without `execution_generation`; where the generation is unknown the client
  must degrade to plain prompt or refuse with a clear message. Acceptance: tests
  assert pylon can never emit these verbs without the generation.

### S2 — Byte-identical retry, with a live dedupe experiment first
- **Experiment before design:** against a fresh pod, submit a prompt with a fixed
  `submission_id`, then resend the identical params after (a) a refused attempt and
  (b) an already-admitted attempt. Record what the gateway does: duplicate turn,
  deduped no-op, or error. Acceptance: the experiment's result is documented in the
  plan and drives the rule.
- Then implement: `PromptDeliveryTracker` stores the original `submission_id` with the
  pending prompt; `retryPrompt` resends the exact stored params. Rules (adjust to
  experiment outcome): reuse the id only when no receipt arrived; if the gateway
  dedupes an admitted-but-unacked turn, surface the existing turn instead of a silent
  no-op. Acceptance: tests — retry sends the identical id; a new prompt never reuses
  an old id; the dedupe case is handled per the experiment.

### S3 — OpenAPI + WS verb cross-check (diagnostic)
- The route manifest is **emitted by the generator** (`gen-rpc-fixtures.py` already
  renders HttpRoute descriptors) — no Kotlin regex parsing. Add a sibling manifest for
  WS verbs from `WsContracts.all`.
- `tools/check_openapi_routes.py`: boot-agnostic; logs in, fetches `/openapi.json`,
  normalizes path templates, diffs against the manifest; same for the live WS method
  list (from the gateway contract/source snapshot in scratch or a live probe) against
  `WsContracts.all`. Prints covered / typed-mismatch / uncovered / live-only, with an
  optional `--write-report` to docs.
- Acceptance: the uncovered/live-only lists are committed into this plan; any
  covered-but-wrong route is fixed in the same PR; no new routes otherwise.

### S4 — Replay epoch audit
- Trace pylon's resume/replay path end to end: confirm the per-session `replay_epoch`
  (from `session.create` result or event frames) is what `session.events.since` is
  called with, never `gateway.ready`'s process epoch. Acceptance: a test (recorded
  fixture or unit) asserting the resume path uses the per-session epoch; fix if not.

### S5 — Fixture + probe closure
- Add a recorded `/api/health` envelope (recorded in the same recorder path) and use
  it in the support-probe test alongside the MockEngine case. Acceptance: the probe
  test runs against a real recorded body.

### S6 — Optional manual CI record job
- `workflow_dispatch` job: boot pinned pod, run `deploy/test/record.sh` to staging,
  run `ws-fixtures --check`/`http-fixtures --check`/`check_supported_range.py`.
- Acceptance: "unexplained drift" is defined as any check failure where the staged
  envelope differs from committed beyond the documented scrub list and the
  `recordedFrom` version/commit is unchanged; the job's summary lists the differing
  fixture ids; a human adjudicates (fixtures are never auto-committed, the job never
  merges).

## Conventions
- One PR per stage; gates: `PYLON_MIN_FREE_MB=0`, shared `.gradle-home`,
  `./tools/build.sh` only; fresh pod per recording run; `pod.sh down` after; no
  container/image pruning without explicit approval.
