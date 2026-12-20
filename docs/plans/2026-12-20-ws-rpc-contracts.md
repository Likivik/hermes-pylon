# WS RPC Contracts & Error-Handling Unification

**Date:** 2026-12-20
**Status:** plan (unimplemented)
**Trigger:** user message sent mid-turn from the preview server failed with
`Error (session.redirect): invalid_params` and the optimistic bubbles were
removed after a few seconds (text silently dropped).

---

## 0. Root cause (pinned, read from the running gateway)

- Running gateway build: nix env `v5dbgpbxryhdh1l4llmngbkywv6pibqb` (pid on port 9119), `tui_gateway/contracts/canonical_sessions.py`:
  `CanonicalCorrectionParams(CanonicalControlParams)` where
  `CanonicalControlParams = {session_id, execution_generation: int (required)}` and
  `CanonicalCorrectionParams` adds `text: str (required)`.
- Canonical dispatcher (`contracts/registry.py`, `canonical_param_problems`) refuses unknown
  keys with `4001 invalid_params`; for verbs that are also legacy shared methods it exempts
  *missing* keys. `session.redirect` is one, so the refusal pylon saw came from the handler:
  `gateway/session_busy_controls.py` `correct()` raises `AuthorityRefusal("invalid_params")`
  when `execution_generation` is not an int (or unknown keys are present). Value checks stay in handlers.
- Pylon sends `session.redirect` with `{session_id, text}` only
  (`HermesWsClient.kt:~1412 sendRedirectForConnection`, `HermesWsClient.kt:~1468 sendRedirect`,
  `ChatViewModel.kt:~3611` — three hand-rolled maps, all identical).
  → the **missing key** is `execution_generation`, not an extra param. Direction of fix: **add** the token.
- Fallback gap: `ChatViewModel.kt:~615` resends the parked text as `prompt.submit`
  **only** when `errorCode == REDIRECT_UNSUPPORTED_CODE` (4010). A `4001` is not
  fallback-eligible, so the reducer's parked error banner stays and the
  optimistic bubbles are rolled back → user text vanishes.
- Execution generation already arrives from the gateway on session lifecycle
  events (authoritative epoch for `interrupt`/`steer`/`redirect`); pylon currently
  neither stores nor echoes it.

**Non-goals:** never patch hermes-agent/gateway upstream (client-side only).
Long-tail verbs (billing, commands catalog, config) migrate mechanically later.

---

## 1. Design

Four pillars, one direction: **the type system owns the wire, data owns the policy.**

### Pillar A — typed endpoints, one declaration per verb

- New `shared/.../data/ws/rpc/RpcEndpoint.kt`:

  ```kotlin
  class RpcEndpoint<P, R>(
      val method: String,
      val paramsSerializer: KSerializer<P>,
      val resultSerializer: KSerializer<R>,
  )
  ```

- Result types are sealed `RpcResult<R>`: `Ok(value)` | `Refused(RpcRefusal)` —
  refusals are values, not exceptions, matching how the gateway already answers.
- `HermesWsClient` gains one generic entry point
  (`suspend fun <P, R> call(endpoint, params, binding?, timeout): RpcResult<R>`)
  that owns: id allocation, JSON-RPC envelope, connection-binding checks,
  serialization, timeout, and error→`RpcRefusal` mapping. The existing
  `send(...)/sendForConnection(...)` raw-map API is deleted after migration;
  no call site may construct a param `Map` again (ktlint/enforced by review).
- Verbs declared once in `WsContracts.kt` next to `WsMethods`
  (`SessionRedirect : RpcEndpoint<RedirectParams, CorrectionAck>` etc.).
  The three duplicate redirect builders collapse into one call.

### Pillar B — sealed refusal model + policy table

- `RpcRefusal(code: Int, reason: String?, method: String, data: JsonElement?)`
  mapped centrally from the JSON-RPC error object; keep the numeric code.
- One **policy table** maps `(method family, code)` → action:
  `FALLBACK_PROMPT` (4010, 4001 for corrections), `RETRY_IDEMPOTENT`
  (reads: list/status/history/events), `SURFACE` (permission, billing),
  `IGNORE` (ping). The current inline 4010 branch in the ViewModel becomes one
  row of this table; 4001-on-corrections becomes another row (stage 1).
- Non-idempotent verbs (`prompt.submit`, approvals, cancels) are never
  auto-retried; on transport failure they surface a retry chip instead.

### Pillar C — contract drift detection

- Golden JSON fixtures per migrated verb (`shared/src/jvmTest/resources/rpc/*.json`),
  round-tripped: encode typed params → compare to fixture; decode fixture → typed.
- A small generator script (`tools/gen-rpc-fixtures.py`, read-only against the
  nix store) dumps param/result models from the installed gateway's pydantic
  contracts and prints a diff against the fixtures. Run it after every
  `hermes update`; a wire change fails tests loudly instead of in production.
- On `4001` the gateway's own hint ("client and backend are out of sync")
  is surfaced verbatim in the error banner.

### Pillar D — optimistic-send state machine (no user text is ever dropped)

- Per outbound user text: `Pending → Acknowledged | Failed(retry chip)`.
  Invariant, test-enforced: **no code path can discard user-entered text** —
  every terminal state except `Acknowledged` keeps the text reachable in the UI.
- Correction verdicts are modeled, not opaque: `redirected`, `queued`,
  `rejected` (idle steer → admit as next prompt), `voice_stopped`.

---

## 2. Stages — one PR, staged commits

No separate hotfix PR (decided 2026-12-20): everything below lands as one PR
whose commit history is the staging; the full gate runs once at the end.

### Stage 1 — redirect fix (first commit of the PR)

1. Test first (`ChatViewModelTest`): mid-turn send while `execution_generation`
   is known → `session.redirect` params include the token; gateway answers
   `4001` → text resent as `prompt.submit`, banner cleared, bubbles kept.
2. Track `executionGeneration` from the session snapshot (`CanonicalSnapshot`
   carries it) and turn-lifecycle events; store the latest value per session.
3. Add it to the redirect param maps (all three call sites; they collapse in
   stage 2).
4. Widen fallback eligibility **for correction verbs only**
   (`session.redirect`/`session.steer`): `4010 || 4001 || 4000` → resend the
   parked text as `prompt.submit`. A 4001/4000 on `prompt.submit` or approvals
   must surface, never silently resend.
5. Send redirect only when a non-null, current generation is held; otherwise
   go straight to plain send (never a stale token).
6. Gate: `./tools/build.sh :shared:jvmTest :ui:jvmTest :app:testDebugUnitTest ktlintCheck`;
   manual repro against preview server (127.0.0.1:8080 → 9119): send while a
   turn is running → message appears, no banner, nothing vanishes.

### Stage 2 — typed core + first verb

- `RpcEndpoint`, `RpcResult`, `RpcRefusal`, generic `call()` in `HermesWsClient`.
- Migrate **one** low-risk read verb end-to-end (fixture test, ViewModel untouched
  semantics), then `session.redirect`/`session.steer` on top of the stage-1 types
  (deletes the duplicate builders).
- Tests: fixture round-trips; refusal mapping; timeout; binding mismatch returns
  `Refused(Transport)` without throwing.

### Stage 3 — policy table + optimistic-send machine

- Policy table replaces the inline 4010/4001 branch; every row unit-tested.
- Optimistic-send states in the reducer: refused → retry chip; transport failure
  → retry chip; ack → confirmed. Property-style test: simulate every refusal
  code from the gateway contract table against a pending message; assert text
  survives in all of them.
- Verdict matrix: `redirected` / `queued` / `rejected`-idle / `voice_stopped`
  each mapped to a UI state.

### Stage 4 — migrate the interaction-critical verbs

`prompt.submit`, `clarify.respond`, `approval.respond/cancel`, `sudo`, `secret`,
`session.interrupt`, `session.events.since` — mechanical, one fixture + one
policy row each. Generations threaded on all `CanonicalControlParams` verbs.

### Stage 5 — long tail + cleanup

Remaining verbs, delete raw-map `send` overloads and the `PendingRpcRequest`
ad-hoc fields, fixture generator wired into a check task. No behavior change.

---

## 3. Tests / verification

- JVM: fixture round-trips, refusal table, redirect fallback matrix, optimistic-send invariant.
- `ChatScrollController`-style compose tests unchanged; no UI-layer churn expected.
- Manual regression gate each slice: preview server, send mid-turn (the exact
  scenario from 2026-12-20 03:23), send while idle, kill gateway mid-send
  (transport) → retry chip, text kept.

## 4. Resolved decisions (closed 2026-12-20, evidence from the running gateway)

Compatibility target: **single deployment** — Hermes Agent **v1.0.6** (env
`v5dbgpbxryhdh1l4llmngbkywv6pibqb`, the build serving 9119). Pillar C fixtures
pin its contracts; regenerate after every `hermes update`.

1. **Which gateway versions?** Single-target policy, no capability negotiation.
   The widened correction fallback (4000/4001/4010 → plain send) is the safety
   belt for any older gateway either way.
2. **Is `execution_generation` reliably available?** Yes, it already arrives and
   is dropped: `CanonicalSnapshot` carries it (canonical_sessions.py:172 in the
   running env), and `CanonicalReplayEvent.execution_generation` puts it on
   every replayed event (:368); pylon has zero Kotlin references today. Value
   semantics: the canonical dispatcher only checks keys — value checks like
   `stale_generation` live in handlers — so stage 1's rule (send only the
   current generation, else plain send) is mandatory, not optional.
3. **Canonical vs legacy dispatcher?** The observed `4001 invalid_params` on
   `session.redirect` proves the running gateway routes corrections through the
   canonical dispatcher (`canonical_param_problems` refuses missing keys →
   4001). Token is therefore sent unconditionally; the correction-scoped
   fallback covers the legacy direction (base `Params` models are
   `extra="forbid"`, so a legacy gateway would refuse the extra key with 4000 —
   same fallback row, same outcome: user text survives).

**Residual risk:** fixture regeneration stays manual until stage 5 wires the
generator into a check task; until then a gateway update can pass CI with stale
fixtures if the script is not run.

## 5. Residual risks

- Scope control: stages are ordered commits of the one PR; stage 1 is first so
  its fix is reviewable independently even though nothing merges separately.

## 6. Stage 4b — canonical approval/clarify prompts (built 2026-12-20)

The canonical gateway (`gateway/session_pending_controls.py`, `gateway/session_prompt_hooks.py`)
publishes pending prompts as **events** whose payload is
`{kind, prompt_id, execution_generation, command|question, choices, timeout_s?}` and accepts answers
only via `approval.respond {session_id, execution_generation, prompt_id, choice}` /
`clarify.respond {session_id, execution_generation, prompt_id, answer}` → `{status, prompt_id}`.
`sudo`/`secret`/native `clarify` server requests stay server→client frames (`PERSON_METHODS`,
answered by a response frame or `clarify.lock {request_id, question_id, answer}`).

Pylon today reads `approval.request` / `clarify.request` payloads expecting legacy `request_id` /
`clarify_id` and a required `timeout_seconds`, has **zero** references to `prompt_id` or
`execution_generation` on that path, and answers clarify with a polyglot key map
(`clarify_id`, `request_id`, `response`, `answer`, `question_id`) that canonical refuses as
extra keys. So a canonical prompt is currently dropped at the parser (`PrivilegedRequestRejected`)
or refused on answer.

Planned steps:
1. EventParser: accept `prompt_id` (alias of `request_id`) and `timeout_s` (alias of
   `timeout_seconds`, optional → no local expiry when absent) on `approval.request` / `clarify.request`;
   carry `execution_generation` on the event.
2. Binding: carry `promptId` + `promptGeneration` next to `serverRequestBinding`, so a prompt reached
   by event answers with the canonical respond verb while a server-frame prompt answers with a
   response frame.
3. View model: route answers by binding kind; send the typed `PromptResponseParams` endpoints
   (`WsContracts.approvalRespond` / `clarifyRespond`, already declared and drift-checked).
4. Tests: parser canonical fixtures (with and without `timeout_s`), answer routing, refusal rows
   (`Surfaced`, never fallback).

Status: steps 1-4 done. `prompt_id`/`execution_generation`/`timeout_s` are parsed (legacy frames
without a timeout still reject), `approval.settled` / `clarify.settled` withdraw cards, and answers
route to the typed canonical endpoints when a prompt carries a generation; server-frame prompts keep
the response-frame path. Multi-question canonical batches are not part of the canonical payload
(one prompt = one question), so the single-answer path covers them.
