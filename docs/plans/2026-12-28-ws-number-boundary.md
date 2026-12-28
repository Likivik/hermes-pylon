# WS RPC number boundary — results must not lose number types

**Goal:** kill the bug class where a JSON-RPC result's integer fields are destroyed in transit (`2` → `2.0` → `Failed to parse literal '2.0' as an int value` — the rail outage on the live preview) by giving the RPC result boundary one lossless representation, then moving affected consumers onto typed contracts. Two PRs: PR1 ships the rail fix through the typed seam; PR2 makes the remaining untyped boundary explicit and deletes the repair layers.

**Architecture:** today one wire frame is degraded and repaired twice. `EventParser` passes results through `toAny()` (every JSON number → `Double`); consumers rebuild `JsonElement` via `anyToJsonElement` (Doubles stay `2.0`); the typed path papers over the damage with `toContractElement` (integral Doubles → Long). The end state: **an RPC result is a `JsonElement` from socket to decoder**; `toAny()` survives only where a consumer explicitly asks for a `Map`, and number normalization exists only at typed decode edges.

**Evidence (2026-12-28, verified):**

- Live rail: `Unavailable` with `Failed to parse literal '2…` — the kotlinx-serialization tree-decoder message; full form `Failed to parse literal '2.0' as an int value`, pinned by disassembling the `AbstractJsonTreeDecoder` bytecode in `kotlinx-serialization-json` 1.13.0.
- Chain: `projects.tree` result (server emits exact integers, e.g. `sessionCount: 2`) → `response.result?.toAny()` → `Double 2.0` → `ProjectTreeDecoder.rawToJsonElement` → `SessionLiveStatusDecoder.anyToJsonElement` → `JsonPrimitive(2.0)` → hand-written `Int` field throws → `ProjectTreeRepository` maps the exception to `Unavailable` → the red pill.
- The typed path is already immune: `RpcEndpoint.decodeResult` routes through `toContractElement` (added in #462). Only untyped `request()` consumers are exposed, and the rail's tree arrives through the untyped path.
- Reproduced against the installed gateway code on the real `state.db`: the Python side emits wire-exact integers (both plain and paged tree handlers, `per_project_limit` path included). The corruption is entirely client-side, in `toAny()`.

**Questions closed with evidence:**

1. **Typed decoder already normalizes integral doubles?** Yes — `RpcEndpoint.decodeResult` calls `toContractElement`; no new normalizer is needed anywhere.
2. **Who consumes untyped `request().await()` results?** `BillingRepository`, `ProjectTreeClient`, `ChatViewModel` (several methods plus the `open_requests` replay scan), `ChatTransport`, `ProcessesViewModel`, `ProfilesViewModel`. Real set, not one call site — this decides the PR order.
3. **Does anything pin the current `Double` behavior of `toAny()`?** Yes, indirectly: `ContextUsage` and `ProcessesViewModel` document numbers-arrive-as-Double, `BillingRepository` re-normalizes around it, `ChatViewModel` re-casts `Map`/`List` shapes. Changing `toAny()` globally is a refactor with those consumers in scope — not a free bugfix.
4. **Generated vs hand-written tree shape?** `ProjectsTreeResult`/`ProjectTreeNode` use `Long` counts and nullable lists; the hand-written `ProjectTree` uses `Int` with non-null defaults. A mapper is required — a drop-in model swap is not possible.
5. **Can the gateway emit fractional values for integer-typed fields?** No — the tree handlers cast with Python `int()`/`float()` per field; stored sessions are typed columns. Integral normalization is provably safe for these payloads.

**Non-goals:** no server changes; no decoder leniency (`isLenient`/`coerceInputValues` stay off — accepting `2.0` for `Int` would mask real type drift, the opposite of the contract work); no notification-params decoding change in PR1 (same latent pattern, owned by the typed-events migration); no HTTP sweep; no generator change; no retry/policy changes.

## PR1 — rail onto the typed seam (small, ships the fix)

1. **RED:** decoder-level test feeding `sessionCount: 2`, other integer fields as `2.0`, and a `Long` beyond 2^53; assert `ProjectTree` decodes with exact values. Fails today with the literal `'2.0'` message — pins the diagnosis before any production change.
2. **Wire-level RED:** frame → `EventParser` → `request().await()` → `ProjectTreeDecoder`, mirroring the real `projects.tree` path (paged params included). Fails today the same way.
3. **GREEN:** `ProjectTreeClient` moves from untyped `request()` to `callEndpoint` over a `mappedEndpoint` wrapping `GeneratedWsContracts.projectsTree` / `projects.project_sessions` — the #494 pattern: the generated wire DTO owns the schema, an explicit mapper reconciles `Long` counts and nullable lists onto the hand-written `ProjectTree` (with a comment on the reconcile). The `rawToJsonElement`/`anyToJsonElement` hop disappears for these two calls.
4. **Pin:** the rail keeps mapping decode failures to `Unavailable` (never silently empty) — assert `RailStatusMapping`'s mapping stays.
5. No other consumer moves. Untyped path unchanged in PR1.

**Verification:** `tools/build.sh :shared:jvmTest`; `ktlintCheck`; `python3 tools/contracts/check_drift.py`. Live smoke: rebuild the wasm dist from this branch, restart `serve.py`, reload the phone page — the rail renders the tree instead of the red pill; before/after screenshots in the PR body.

**Merge danger:** two-way door. Blast radius: `ProjectTreeClient`, its repository, the rail mapping. The mapper is the only place where generated and hand-written shapes meet — review it field by field.

## PR2 — boundary hygiene for the remaining untyped consumers

1. Audit every remaining `HermesWsClient.request(` / `RpcResult.result` consumer (the PR1 evidence list): each either moves to the typed seam or keeps its `Any?` consumption explicitly at its own edge. `toAny()` itself stays — too many sites pin the `Map` behavior for a drive-by; its retirement folds into the typed-events migration.
2. Delete now-dead repair code where the typed seam replaced it: the `Map`/`String` fallbacks in `SessionLiveStatusDecoder.decodeResponse`, dead branches in `ProjectTreeDecoder`. `toContractElement` is retired only if the PR2 audit shows no remaining callers.
3. **Guard test (the class-killer):** one contract test asserting an integral-double payload survives frame → resolve → decode for every still-untyped decoder, so a future `toAny`-style regression fails in CI, not on a phone.
4. Burn-down inventory in the PR body: each remaining untyped call site listed with typed/not-typed status — the checklist for later sweeps.

**Verification:** PR1 gates plus the #494 wire-mapping suites and the new guard test.

## Decisions

- **Typed seam first, boundary cleanup second.** PR1 ships the outage fix in one seam; PR2 pays the (real, evidenced) blast radius of the boundary change deliberately, with the consumer list already enumerated.
- **No decoder loosening, ever:** masking `2.0`-for-`Int` would hide genuine contract drift; reject explicitly.
- **Mapper, not model swap:** generated `Long`/nullable shape vs hand-written `Int`/defaulted shape reconciles in one explicit function.
- **Workspace:** clean checkout off `origin/main` (`5cb11c05`); not the dirty sibling workspace with overlapping `HermesWsClientTest` changes.
