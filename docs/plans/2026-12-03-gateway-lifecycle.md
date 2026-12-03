# Gateway Lifecycle: one truthful, profile-correct action path

> **For Hermes:** implement task-by-task; each step is one commit-able unit.

**Goal:** every start / stop / restart button reports what actually happened, targets the profile the user is looking at, and exists once — not four times.

**Architecture:** one `GatewayLifecycle` use case in `shared/` owns the request, the profile and the outcome (poll `api/actions/gateway-<verb>/status` until terminal). The UI observes one state holder. The test pod runs dashboard and gateway in one container so the s6 slot the restart path needs actually exists.

**Stack:** Kotlin Multiplatform, Ktor + MockEngine, Compose, podman.

---

## Verified findings (2026-12-03)

### 1. Transport unified, app not

| Layer | Count | Evidence |
| --- | --- | --- |
| HTTP endpoint | 1 | `POST api/gateway/restart` — `HermesApi.kt:574` |
| Source interfaces | 4 | `Channels.kt:38`, `Gateways.kt:17`, `Host.kt:74`, `Keys.kt:21` |
| Adapter delegations | 4 | `Adapters.kt:160, 217, 245, 480` |
| UI entry points | 4 | `ChannelsViewModel:250`, `KeysViewModel:317`, `SystemViewModel:239`, `GatewayViewModel:98` |
| `runGatewayAction` copies | 2, divergent | `SystemViewModel:243` (no fencing), `GatewayViewModel:102` (generation fence + in-flight guard) |

`startGateway`/`stopGateway`/`restartGateway` take no profile (`HermesApi.kt:570-574`), while other endpoints already pass one (`HermesApi.kt:217, 236, 292, 561, 567, 797, 891`).

### 2. The endpoint reports "started"; the app reports "succeeded"

`POST api/gateway/restart` returns `200 {"ok":true,"pid":…}` immediately, before the child runs (`web_routers/actions.py:157-166`). The outcome lives only at `GET api/actions/{name}/status` (`actions.py:385`) → `{running, exit_code, pid, lines}`. `start`/`stop` return `409` for refusals synchronously (`ops.py:296, 309`); `restart` has no refusal path.

The app polls that endpoint for `hermes-update` already (`SystemViewModel:674`, 1.2 s) and never mentions `gateway-restart` (`grep -rn "gateway-restart" shared/src ui/src` → no hits).

### 3. The pod cannot restart — and the cause is the s6 slot, not the PID namespace

The log is unambiguous: every attempt in `<volume>/logs/gateway-restart.log` ends with

```
✗ no such gateway 'default': register it with `hermes profile create default` first
```

The mechanism, from the image source:

- `_dispatch_via_service_manager_if_s6` resolves the target as the s6 service `gateway-<profile>` (`gateway.py:4829-4837`).
- A missing slot raises `GatewayNotRegisteredError`, which only `start` repairs (`gateway.py:4838-4851`); `stop`/`restart` re-raise. The message is built at `service_manager.py:437-446`.
- Slots live under `S6_DYNAMIC_SCANDIR = /run/hermes-service` (`service_manager.py:232`) and are created by the boot reconciler (`container_boot.py:87-147`).
- The reconciler **refuses to run in a dashboard container** (`container_boot.py:234-237`, `357-360`), and `pod.sh` runs the dashboard as its own container. That container has no `/run/hermes-service` at all.

So the dashboard serves the API, spawns the child, and the child looks for a slot that only the *gateway* container has. **Sharing the PID namespace would not fix this** — the slot is a filesystem path and the s6 control FIFOs live inside the gateway container. My earlier PID-namespace explanation was wrong; this section replaces it.

`/proc/184` present in one container and absent in the other was a true observation with the wrong explanation attached.

---

## Design

```
UI (4 screens) → one GatewayActionState
                        ↑
            GatewayLifecycle.run(verb, profile)
              ├─ POST api/gateway/<verb>?profile=<name> → 409/404 ⇒ Refused
              └─ poll api/actions/gateway-<verb>/status → Succeeded | Failed | TimedOut
```

Four rules the types enforce:

1. A restart is an asynchronous job: no "ok" exists without an exit code.
2. The profile is part of the request identity — `run(verb, profile)`, no other entry point.
3. One poller, shared with the update flow that already has one.
4. Latest request wins: a generation fence and one in-flight slot per (verb, profile).

---

## Tasks

### Task 1: profile on the three verbs

**Files:** `shared/.../data/remote/HermesApi.kt:570-574`; the four `source/*.kt` interfaces; `source/Adapters.kt:160,217,245,480`; `shared/src/commonTest/.../HermesApiTest.kt`.

**1a. Failing test — named profile lands in the query.** Use the file's real helpers, `api(engine)` (`HermesApiTest.kt:61`) and `jsonResponder` (`:63`):

```kotlin
@Test
fun restartGateway_sendsProfile() = runTest {
    val api = api(jsonResponder { 200, "{\"ok\":true}" })
    api.restartGateway(profile = "probe2")
    assertEquals("/api/gateway/restart?profile=probe2", lastPathAndQuery())
}
```

**1b.** Run `:shared:jvmTest --tests '*HermesApiTest.restartGateway_sendsProfile*'` → FAIL (no such parameter).

**1c.** Implement: `queryPath("api/gateway/start"|"stop"|"restart", "profile" to profile)`, `stop` gains `interrupt` as well.

**1d.** Run the whole `HermesApiTest` class → green, including `restartGateway_postsAndAcceptsEmptyBody:965`, which must now assert the null-profile path stays `/api/gateway/restart` (no `?profile=`).

**1e.** Commit.

---

### Task 2: `GatewayOutcome` and the refusal path

**Files:** create `shared/.../data/gateway/GatewayOutcome.kt`; test `shared/src/commonTest/.../data/gateway/GatewayOutcomeTest.kt`.

**2a.** Failing tests for the mapping only (no polling yet):

```kotlin
@Test fun a_409_is_a_refusal_with_the_server_detail()   // start/stop: multiplexer refusal
@Test fun a_404_is_a_refusal_too()                       // ?profile=<name not on disk> → HTTPException 404
@Test fun a_200_starts_the_job()                         // outcome Requested(pid)
```

**2b.** Run → FAIL (unresolved).

**2c.** Implement:

```kotlin
sealed interface GatewayOutcome {
    data class Requested(val pid: Int?) : GatewayOutcome
    data object Succeeded : GatewayOutcome
    data class Failed(val exitCode: Int?, val lines: List<String>) : GatewayOutcome
    data class Refused(val status: Int, val detail: String) : GatewayOutcome
    data class TimedOut(val lines: List<String>) : GatewayOutcome
}
```

404 matters: `profile_exists("default")` is unconditional, but a named profile must exist on disk or the route raises 404 — so `Refused` carries the status, not a boolean.

**2d.** Run → green. **2e.** Commit.

---

### Task 3: `GatewayLifecycle.run`

**Files:** create `shared/.../data/gateway/GatewayLifecycle.kt` + test.

**3a.** One failing test per behaviour: polls until `running=false`; stops polling immediately (exactly 2 status reads, not 40); `exit_code==0` → Succeeded; non-zero → Failed with the log tail; stuck `running=true` → TimedOut; a second `run` supersedes the first (generation fence).

**3b.** Run → FAIL.

**3c.** Implement `GatewayLifecycle(api, delayMs, pollIntervalMs = 1_200, timeoutMs = 45_000)` composed of `request()` (Task 2) + `awaitTerminal(action)`.

**3d.** Run → green. **3e.** Commit.

---

### Task 4: one poller for update and gateway verbs

**Files:** `SystemViewModel.kt:674-697`; the poller extracted in Task 3.

**4a.** Test that the update path and a gateway verb share one poll implementation and both stop on `running=false`.
**4b.** Red. **4c.** Replace the inline loop, keep `shouldLoadUpdateReceipt` behaviour. **4d.** `:ui:jvmTest` green. **4e.** Commit.

---

### Task 5: one UI state, four screens

**Files:** create `ui/.../gateway/GatewayActionController.kt`; rewrite the four entry points (`ChannelsViewModel:250`, `KeysViewModel:317`, `SystemViewModel:239`, `GatewayViewModel:98`); screens unchanged (they already take lambdas).

**5a.** Test: a `Failed` outcome produces a failure message from all four call sites.
**5b.** Red. **5c.** Implement the controller (`StateFlow<GatewayActionState>`, generation fence, single flight per profile); toast text derives from `GatewayOutcome` only.
**5d.** `:ui:jvmTest` green and `grep -rn "runGatewayAction" ui/src` empty. **5e.** Commit.

---

### Task 6: the pod can restart

**Files:** `deploy/test/pod.sh:77` (the `podman pod create` call), `deploy/test/restart_probe.py` (new).

**6a.** Write `restart_probe.py`: log in with the fixture password, `POST api/gateway/restart?profile=default`, poll `api/actions/gateway-restart/status`, assert `exit_code == 0` and a changed gateway PID. Run it against the current pod → expect `exit_code=1` (pins the defect).
**6b.** Change the fixture to run the dashboard **inside** the gateway container, so it sees `/run/hermes-service` and the `gateway-<profile>` slot. Do **not** add `--share pid`; that changes process visibility, not the slot.
**6c.** `pod.sh up`, run the probe → `exit_code=0`, PID changes, `/api/status` recovers.
**6d.** `seed.py` + `verify.py` still pass (`cron 2, profiles 2`) — proves the fixture still seeds.
**6e.** If the dashboard cannot run in the gateway container, fall back to one container booting both under s6, and record the reason in `AGENTS.md`.
**6f.** Commit.

---

## Validation gates

- `pylon-build.sh :shared:jvmTest`, `:ui:jvmTest`, `:app:testDebugUnitTest` — all three, not just one.
- `pylon-build.sh ktlintCheck` — run on its own, never with the compile tasks (the AGP 9 implicit-dependency failure).
- KMP boundary: `grep -rl '^import \(android\|androidx\|java\.\|javax\|okhttp3\|retrofit2\)' shared/src/commonMain` must be empty after Tasks 1-3.
- wasmJs compile of `:ui` — `GatewayLifecycle` lands in `commonMain`; a green JVM tier does not prove portability.
- Live: `restart_probe.py` → `200`, `exit_code=0`, gateway PID changes; then the app's System and Gateway screens must show the same toast and the same final state.

## Risks

- **`?profile=` semantics.** A profile served by the default multiplexer gets its restart rewritten to `-p default` (`web_server_gateway.py:580-595`). Verify against `probe2`, not only `default`.
- **`profileId` vs gateway name.** `authStore` holds a dashboard profile id. Confirm it is the string `hermes -p` accepts; if not, resolve the gateway name from `api/profiles`.
- **Two processes, one HERMES_HOME.** Task 6 puts the dashboard beside the gateway in one container. They already share that home today, so the change is namespaces, not data — but watch for lock contention (`auth.lock`, `.env.lock`).
- **Restart is `--interrupt`.** It supersedes live sessions by design; the UI must say so.

## Open questions

1. Should `stop` prompt when sessions are live, given the server accepts `?interrupt=true`?
2. One shared toast across the four screens, or the same state with per-screen copy?
