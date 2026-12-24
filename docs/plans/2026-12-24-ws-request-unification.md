# WS Request Unification Plan

**Goal:** centralize outbound JSON-RPC request/response mechanics without collapsing the existing, intentionally different request policies.

**Architecture:** keep `HermesWsClient` as the public facade and policy layer. Extract an internal `WsRpcEngine` to own the mechanics shared by every response-expecting request: frame id allocation, pending-call registration/matching, timeout, cancellation, close-time rejection, and exactly-once completion. Keep connection acquisition, stale-generation rejection, replay admission, queueing/reconnectability, profile scoping, and privileged no-retry semantics as explicit policy at the facade, not Boolean flags or one universal `request()`.

**Non-goals:** no server changes, no capture changes, no public API churn, no endpoint migration, no CI/push in this change.

---

## PR1 — mechanics-only unification

### Scope

- Add `shared/src/commonMain/kotlin/com/m57/hermescontrol/data/ws/rpc/WsRpcEngine.kt`.
- Keep `shared/src/commonMain/kotlin/com/m57/hermescontrol/data/ws/HermesWsClient.kt` as facade and policy layer.
- Preserve existing public signatures and observable behavior for:
  - `request`
  - `requestForConnection`
  - `requestForProfileConnection`
  - `requestForProfileConnectionAwaited`
  - `send`
  - `sendMessage`
  - `sendMessageForConnection`
  - `sendRedirect`
  - `sendRedirectForConnection`
  - `privilegedRequest`
  - `respondToServerRequest`
- Do **not** route notifications, redirects, or inbound server-request responses through the pending-call engine merely for uniformity. They may share a low-level frame sink, but they must not gain pending-call or timeout semantics.

### Intended shape

```text
HermesWsClient   = public facade + policy selection + stale binding checks
WsRpcEngine      = internal request/response engine
WsTransport      = existing raw socket/frame seam
RpcEndpoint<P,R> = existing typed params/result contract
```

`WsRpcEngine` should own only:

- JSON-RPC frame construction and id minting
- pending-call registration and id matching
- result/error completion
- timeout and cancellation
- close-time rejection
- exactly-once completion
- raw frame transmission

`WsRpcEngine` should not decide:

- whether to queue on disconnect
- whether a call is socket-bound
- whether a call is profile-bound
- whether replay admission applies
- whether a request is privileged
- whether foreground/profile/session state is acceptable

Those remain explicit facade policies.

### TDD sequence

1. **Characterize current behavior** with `RecordingWsTransport` and `RecordingWsSocket` before production changes.
   - New/extended tests in `shared/src/commonTest/kotlin/com/m57/hermescontrol/data/ws/HermesWsClientStaleStateTest.kt` or a sibling focused test file.
   - Cover:
     - active request sends once and resolves its result
     - RPC error rejects exactly once
     - timeout rejects and cancels the pending call
     - socket close rejects all pending calls
     - unique ids and no cross-request completion
     - connection-bound stale profile/generation/session fails closed before sending
     - profile-bound stale binding fails closed before sending
     - replay admission remains paired to profile + generation + session
     - privileged path does not queue or retry
     - notification send does not create a pending call
     - existing callers retain wire shape and ordering
   - Expected: these tests should pass before the refactor.

2. **RED — engine behavior tests**
   - Add `shared/src/commonTest/kotlin/com/m57/hermescontrol/data/ws/rpc/WsRpcEngineTest.kt`.
   - Test only engine-owned mechanics:
     - pending-call registration and id match
     - timeout and cancellation
     - close-time rejection
     - exactly-once completion
     - no pending-call leakage across engine instances
   - Expected: tests fail because `WsRpcEngine` does not exist.

3. **GREEN — extract engine**
   - Implement minimal `WsRpcEngine` with an injectable frame sink, coroutine scope/clock where practical, and no `HermesWsClient` singleton coupling.
   - Make the response-expecting facade methods delegate to the engine while preserving their existing policy checks.
   - Expected: the new engine tests pass; existing facade tests still pass.

4. **REFACTOR — remove duplicated mechanics only**
   - Move duplicated id minting, pending-call bookkeeping, timeout arming, and close rejection out of `HermesWsClient`.
   - Keep policy checks and public signatures unchanged.
   - Add one typed adapter proof, e.g. an internal `call(endpoint, params, policy)` path, but do not migrate the endpoint registry.
   - Expected: no behavior change; all tests remain green.

`HermesWsClient` remains the public facade. No public `WsRpcClient` interface is required in PR1; the engine is internal and the existing `GatewayEdge` seam remains the typed layer.

### Baseline

- WS typed coverage: 30/272 methods.
- HTTP typed coverage: 23/442 routes.
- HTTP captures that decode through typed Pylon routes: 11/135.

These numbers stay unchanged in PR1 and are the measurable starting point for PR2 expansion.

### Files likely touched

- `shared/src/commonMain/kotlin/com/m57/hermescontrol/data/ws/rpc/WsRpcEngine.kt` — new.
- `shared/src/commonMain/kotlin/com/m57/hermescontrol/data/ws/HermesWsClient.kt` — facade delegation only.
- `shared/src/commonTest/kotlin/com/m57/hermescontrol/data/ws/rpc/WsRpcEngineTest.kt` — new.
- `shared/src/commonTest/kotlin/com/m57/hermescontrol/data/ws/HermesWsClientStaleStateTest.kt` — extend only if needed.
- `shared/src/commonTest/kotlin/com/m57/hermescontrol/data/ws/RecordingWsTransport.kt` — extend only if needed.

### Verification

- Focused engine tests.
- `:shared:jvmTest`.
- `ktlintCheck`.
- Existing `HermesWsClientStaleStateTest` and JVM smoke tests.
- No push, no CI, no server-side change.

---

## PR2 — surface expansion, not engine redesign

Detailed sweep plan: [2026-12-24-endpoint-sweep.md](2026-12-24-endpoint-sweep.md).

With the engine in place, expand coverage by adding typed endpoint adapters per domain, gated by the existing contract drift CI:

- each domain adds `RpcEndpoint<P,R>` contracts
- each domain adds capture-backed decode tests
- each domain updates conformance coverage and `docs/contract-coverage.md`
- each domain keeps policy-specific entry points; there is still no universal unsafe `request()`

This keeps PR1 a pure mechanics refactor and lets later work grow mechanically without re-litigating request semantics.
