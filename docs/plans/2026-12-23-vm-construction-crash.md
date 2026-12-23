# ViewModel Construction Side Effects — Web Boot Crash Fix Plan

> **For Hermes:** implement task-by-task with subagent-driven-development; one PR; red-first gates. No push, CI, or PR without explicit approval. Builds only via `tools/build.sh`.

**Goal:** Kill the signed-in web boot crash (wasm null-pointer trap + trailing `Check failed.`) by making ViewModel construction side-effect-free, and add deterministic gates so the class cannot return.

**Architecture:** Kotlin initialises properties and `init` blocks in declaration order; a `by lazy` delegate field is null until its line runs. `ChatViewModel.init` starts collectors that read lazily-declared collaborators declared ~1700 lines below, and on wasmJs the main dispatcher (`Main.immediate`) runs `launch` bodies inline, so the body executes mid-construction against a null delegate → `RuntimeError: dereferencing null pointer` in `ChatViewModel.<get-projectTreeRepository>`; Compose's render scope then trips its own re-entrancy check ("Check failed."). Fix = invariants, not one-off reorder: (1) construction assigns only — startup lives in one idempotent `start()` the shared factory invokes; (2) nothing an `init` block or `start()` touches may be declared below them.

**Tech Stack:** Kotlin 2.5.0 multiplatform (Android/JVM/wasmJs), Compose Multiplatform 1.13.0, kotlinx-coroutines-test, jj, Python dev server + Playwright boot spec.

---

## 0. Verified facts (evidence in hand)

- Served production bundle (built 2026-12-22 21:07 from checkout `hermes-pylon-617ce9`, commit `27be92e1`) crashes signed-in on desktop Chrome within seconds of load, same wasm stack the phone reported at 21:12:54 / 21:13:27 / 21:13:50 (client-error tap lines in `dev-server-requests.log`).
- Symbolicated dev-bundle stack names the trap: `kotlin.wasm.internal.getInterfaceVTable` ← `ChatViewModel.<get-projectTreeRepository>` ← `ChatViewModel$slambda.invokeCOROUTINE$.doResume` ← coroutine resume chain. The `Check failed.` stack bottoms out in `androidx.compose.ui.scene.SingleComposeSceneRenderingScope.render` ← `ComposeWindow$skiaLayer$lambda` (frame callback).
- `ui/src/commonMain/kotlin/com/m57/hermescontrol/ui/chat/ChatViewModel.kt`: `init` at ~342 starts 10+ coroutines; `projectTreeClient` (~2062), `projectTreeRepository` (~2066), `sessionPinWriter` (~2078) and `transcriptCache` (~1635) are declared below it; `projectTreeRepository.state.collect` (line 344) is the crashing read.
- The file already documents this exact trap (~470–484): a gateway-ready NPE fixed by deferring via `Dispatchers.Main` instead of `Main.immediate` — proof the hazard class is known and half-fixed.
- Construction sites: the shared factory `ChatViewModelProvider.rememberChatViewModel()` (the Compose path) and `app/src/composeHotReload/java/com/m57/hermescontrol/preview/PreviewHost.kt` (direct construction). Two sites — the factory plus one preview host.
- Nine other ViewModels in `ui/src/commonMain` also have `init` blocks (settings, model, diagnostics, analytics, connect, processes, config, authlogin) — census required, same shape may be latent.
- `ui` has a `wasmJsTest` source set — a wasm cold-construction gate is possible without new infrastructure.

## 1. Non-goals

- No gateway changes. No dependency or Kotlin/Compose upgrades.
- Out of scope (separate defects, do not fold in): the gateway returning `{"ticket":"fake"}` to the leftover CDP fetch mock in the 9222 tab (environment artifact — the fake-ticket 403 reconnect loop is NOT app behaviour); `ProfileRepository` failing to parse `{"profiles":[],"active":null}`; the double `connect()` at boot; the Compose `try_table` warning.
- No custom lint/detekt ruleset on the critical path (optional follow-up only).
- The 13-minute dev-bundle build budget: sequence experiments to avoid one rebuild per hypothesis.

## 2. Invariants being established

1. **Side-effect-free construction.** A ViewModel constructor and `init` block only assign fields. All async work (collectors, socket connects, refreshes) lives in one idempotent `start()` invoked by the factory after construction. This removes platform dispatch semantics (inline `Main.immediate` on wasmJs) from the correctness equation.
2. **No declaration after first use.** In any class, nothing read by `init`/`start()`/property initializers may be declared below them. Prefer constructor params over lazies for wiring; lazies that remain must be declared above `init`.

## 3. Tasks

### Task 0 — Evidence exhibit + red gates

**Objective:** Pin the mechanism deterministically and have failing tests that name the defect.

**Files:**
- Modify: `deploy/test/browser/black-screen.spec.ts` (already fails on `dereferencing null pointer` per its header — confirm it gates on a **fresh browser profile**; the current 8080 tab carries a leftover CDP fetch mock that answers `/api/auth/ws-ticket` with `{"ticket":"fake"}` and must not poison the run)
- Create: `ui/src/commonTest/kotlin/com/m57/hermescontrol/ui/chat/ChatViewModelColdConstructionTest.kt` (JVM; `Dispatchers.setMain(UnconfinedTestDispatcher())` — kotlinx-coroutines-test is already in the catalog; construct `ChatViewModel` with the existing fakes from `ui/src/chatFixtures`; assert construction completes and the initial rail/tree state collector ran without throwing)

**Steps:**
1. Re-run the CDP swap harness (`/var/lib/hermes/.hermes/cache/scratch/pylon-sym.mjs`, dev dist at `/var/lib/hermes/.hermes/cache/scratch/devdist`) and capture the **complete** named stack of the null-pointer exception (previous capture was sliced at 6000 chars) into `docs/plans/` evidence — confirm the frames read `ChatViewModel` init-launch → lazy getter, not something else.
2. Record which dispatcher the jetbrains-lifecycle `viewModelScope` wasmJs actual uses (grep the klib/source) and note it in this plan's RESULT section.
3. Write the cold-construction test. Run: `tools/build.sh :ui:jvmTest --tests '*ChatViewModelColdConstructionTest*' --console=plain`.
   - **Red** = inline execution reproduced on unconfined Main → mechanism confirmed, Android latently exposed (raises priority).
   - **Green** = the wasmJs lifecycle actual diverges from androidx semantics → still fix (invariant 1), and record the divergence.
4. Run the Playwright boot spec on a fresh profile against the served bundle. Expected: FAIL on `dereferencing null pointer`.

Gate: the cold test and the boot spec are the two red gates for Task 1.

### Task 1 — The fix (one commit)

**Objective:** Make `ChatViewModel` construction side-effect-free; remove the declaration-order trap.

**Files:**
- Modify: `ui/src/commonMain/kotlin/com/m57/hermescontrol/ui/chat/ChatViewModel.kt`
- Modify: `ui/src/commonMain/kotlin/com/m57/hermescontrol/ui/chat/ChatViewModelProvider.kt`
- Modify: `app/src/composeHotReload/java/com/m57/hermescontrol/preview/PreviewHost.kt`

**Steps:**
1. Hoist `projectTreeClient`, `projectTreeRepository`, `sessionPinWriter` (and `transcriptCache` if the census in Task 2 requires it) above `init` as plain `val`s (they are pure wiring over earlier constructor params — no lazies needed).
2. Move every `viewModelScope.launch { ... }` from `init` into a new `fun start()` preserving exact relative order; make `start()` idempotent (guard flag) so double-calls from the factory and preview host are harmless.
3. Call `start()` from `rememberChatViewModel()`'s factory initializer and from `PreviewHost` right after construction — both sites, before first frame, so first-frame state is byte-identical to today.
4. Delete the gateway-ready deferral workaround **and its explanatory comment** (~470–484) — subsumed by `start()`.
5. Run gates: cold-construction test (expect PASS), `tools/build.sh :ui:jvmTest :ui:wasmJsBrowserTest` per AGENTS.md budget, ktlint.

Gate: both red gates green; diff is mechanical (~40 lines).

### Task 2 — Census sweep (one commit)

**Objective:** Kill sibling instances of the shape across all ViewModels.

**Steps:**
1. For each of the nine other ViewModels with an `init` block (settings, model, diagnostics, analytics, connect, processes, config, authlogin, + any found by `grep -rln`), audit: does `init` launch coroutines, register callbacks, or read `by lazy`/properties declared below it? Record findings in this plan's RESULT section.
2. Apply the same treatment where the shape exists (hoist declarations or move to `start()`); where it does not, leave the file alone — no speculative refactors.
3. Re-run `:ui:jvmTest` and ktlint.

### Task 3 — Verify on the real target

**Objective:** Prove the crash is gone on the served web bundle and the phone.

**Steps:**
1. Rebuild the dev bundle (`tools/build.sh :ui:wasmJsBrowserDevelopmentWebpack`, ~13 min) in the fixed workspace; merge `ui/build/kotlin-webpack/wasmJs/developmentExecutable/` with `ui/build/processedResources/wasmJs/main/` for the swap harness; re-run the boot spec and the CDP swap repro. Expected: zero `dereferencing null pointer` and zero `Check failed.` client-error lines; `window.__pylon` present; first paint at 390×844.
2. Ship to the phone: the served dist guard (`feat/dev-server`: "refuse a bundle built from another checkout") must be satisfied explicitly — cherry-pick the fix onto the checkout `hermes-pylon-617ce9` that `serve.py` serves and rebuild there, OR repoint `DIST_ROOT` to the fixed workspace's production dist and restart `serve.py`. Decide repoint vs cherry-pick at execution time by which touches less; both are listed, not open questions — default: cherry-pick onto the served checkout.
3. Hard-reload `https://serenity.oryx-galaxy.ts.net:8445` on the phone. Gate: screen paints, no error panel, no new client-error lines beyond the known reconnect noise.

### Task 4 — Regime (one commit)

**Objective:** The class cannot come back.

**Steps:**
1. AGENTS.md rule under the web/wasm section: ViewModel constructors assign only; startup lives in `start()` invoked by the factory; never `launch` from `init` — on wasmJs `Main.immediate` runs bodies inline during construction, and any property declared below `init` is still null at that point.
2. `ChatViewModel` kdoc carries the same rule with the crash symptom named (`dereferencing null pointer` from a lazy getter mid-construction).
3. RESULT sections in this plan for every task; one PR only after all gates pass and the user allows CI.

## 4. Risks and rollback

- **Missed construction site** → a silent dead ViewModel. Mitigation: factory + preview host are the only two sites (verified); `start()` is idempotent; the cold test constructs via the factory.
- **Behavioural drift** → collectors start a frame later. Mitigation: `start()` runs synchronously pre-first-frame; cold test asserts the first rail/tree state lands.
- **Android/JVM parity** → Task 0's unconfined-Main test decides whether Android was latently exposed; the fix covers both identically.
- **Rollback:** Task 1 is a small mechanical diff over one file pair — `jj restore` reverts cleanly; the reorder variant (hoisting declarations) is independently revert-safe if Phase-1 needs to be split.

## 5. Acceptance criteria

1. Cold signed-in reload on web: both errors absent; boot spec green on a fresh profile.
2. Phone at `:8445`: paints, no error panel, no new client-error lines.
3. Cold-construction test green on JVM; `:ui` and `:shared` test suites green; ktlint green.
4. Census results recorded; every sibling instance of the shape fixed or explicitly noted absent.
5. No gateway, dependency, or CI changes.
