# Contract hardening after live-gateway recording

Follow-up to `docs/plans/2026-12-21-live-gateway-fixture-recording.md` (R0–R3 merged:
record mode, SupportedServers range, 33 recorded HTTP fixtures, WS recorder + recorded
WS fixtures, one-command `deploy/test/record.sh`).

Goal: close the remaining contract gaps the live probes exposed, in small PRs.

## Verified open items (2026-12-22)

1. Routes vs live `/openapi.json` were never cross-checked (358 paths live; typed
   HttpRoute descriptors cover only the recorded subset). Missing/renamed routes are
   unknown until diffed.
2. Generation-gated verbs: live requires `execution_generation` for
   `session.redirect`/`session.steer` (4001) and rejects `session.interrupt` without
   it (`stale_generation`). Pylon sends it only when known and otherwise falls back to
   plain prompt — confirm no path sends these verbs without the generation.
3. Retry chip resends a fresh `submission_id` (generated per call in
   `HermesWsClient`), so retries are not byte-identical.
4. `/api/health` itself has no recorded fixture; the connect-time support probe is
   tested only with a MockEngine body.
5. Nix-env gateway is 1.0.6 (`bfc3c81c`); recorded/tested floor is 1.0.8
   (`a6a70598`). 1.0.6 is untested-below by declaration only.
6. Manual CI recording job from R3 was optional and is not wired.

## Stages

### S1 — OpenAPI route cross-check (diagnostic PR)
- `tools/check_openapi_routes.py`: boot-agnostic; takes a base URL + credentials,
  logs in, fetches `/openapi.json`, normalizes path templates, and compares against
  the typed `HttpRoute` descriptors (extract from `HttpRoute.kt` or a small manifest
  the generator already knows). Prints: covered / typed-mismatch / uncovered /
  live-only. Optional `--write-report` to docs.
- Run against a fresh 1.0.8 pod; commit the report's uncovered/live-only list into
  the plan. No new routes in this PR unless a covered route is wrong.

### S2 — Generation-gated verbs audit
- Audit every call site of redirect/steer/interrupt: prove the fallback never sends
  the verb without `execution_generation`; where the generation is unknown the client
  must degrade to plain prompt (or refuse with a clear message).
- Add tests asserting 4001 cannot be produced by pylon itself (params always carry
  the generation or the verb is not sent).

### S3 — Byte-identical retry
- Carry the original `submission_id` through the prompt attempt:
  `PromptDeliveryTracker` stores it with the pending prompt; `retryPrompt` resends the
  exact stored params (`session_id`, `text`, same `submission_id`); only a new user
  prompt generates a new id. Tests: retry sends the identical id; new prompt does not
  reuse an old one.

### S4 — Fixture + range closure
- Add a recorded `/api/health` envelope (provenance stays truthful: record it in the
  same recorder path) and use it in the support-probe test.
- Decide the 1.0.6 question explicitly: either record a 1.0.6 envelope set (lower the
  floor with evidence) or keep the floor at 1.0.8 and note 1.0.6 as unsupported in
  the supported-range doc comment. No silent narrowing.

### S5 — Optional manual CI record job
- `workflow_dispatch` job: boot pinned pod, run `deploy/test/record.sh` to staging,
  run `ws-fixtures --check`/`http-fixtures --check`/`check_supported_range.py`, fail on
  unexplained drift; never auto-commit fixtures.

## Conventions
- One PR per stage; gates: `PYLON_MIN_FREE_MB=0`, shared `.gradle-home`,
  `./tools/build.sh` only; fresh pod per recording run; `pod.sh down` after; no
  container/image pruning without explicit approval.
