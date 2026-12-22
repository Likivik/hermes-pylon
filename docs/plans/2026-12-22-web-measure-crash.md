# Web Measure Crash / Mobile Black Screen — Fix Plan

**Goal:** Stop the mobile web app from crashing with `updateRootConstraints called while measuring`, make boot failures visible, and close the related follow-ups — all in **one PR**.

**Architecture:** Compose owns web root geometry through `ComposeViewport` + `enableBrowserWindowInsets` + `safeDrawingPadding()`. The HTML shell may observe viewport changes but must not synchronously resize the root during a measure pass. The dev server becomes the place where browser-side failures surface.

**Tech Stack:** Kotlin/Wasm + Compose Multiplatform web target, Playwright, Python dev server.

---

## 0. Guardrails

- **No rebuild, CI, push, or PR without explicit approval.**
- Do not disable `enableBrowserWindowInsets`; that regresses #362.
- Do not mix this with `feat/stale-dist-gate`. Start a fresh change off `main@origin`.
- Gateway is out of scope. Pylon is a consumer; all fixes live in the app shell, dev server, or tests.

## 1. Delivery model — one PR, subagents

- **One PR only.** The parent owns the branch/bookmark, reviews every child commit, runs the combined verification, and opens the PR. Children never open PRs, never poll CI, never merge.
- **Children work in isolated jj workspaces.** Each child owns named files; the parent applies commits in order and resolves conflicts once.
- **Wave 1 (parallel, file-disjoint):**
  - `tests` — failing tests only. Owns test additions in `tools/dev-server/test_serve.py` and new `deploy/test/browser/black-screen.spec.ts`.
  - `ws-events` — unknown WS event types. Owns `shared/src/commonMain/kotlin/com/m57/hermescontrol/data/ws/EventParser.kt` + parser tests/fixtures.
  - `toolchain` — WASM `try_table`. Owns `ui/build.gradle.kts` / Gradle compiler options only.
  - `screenshot-tool` — browser preview capture. Owns new `tools/preview-shots-web.sh`.
- **Wave 2 (single writer on shell):** `shell-fix` — minimal viewport fix + single-owner viewport sizing. Owns `ui/src/wasmJsMain/resources/index.html` and `ui/src/wasmJsMain/kotlin/com/m57/hermescontrol/ui/Main.kt`.
- **Wave 3 (single writer on shell + server):** `observability` — error tap, client-error endpoint, stderr capture, boot overlay discipline. Owns `index.html`, `tools/dev-server/serve.py`, and remaining tests in `tools/dev-server/test_serve.py`.
- **Child handoff contract:** commit on the assigned change, report the commit ID, exact commands run, and what is unverified. If blocked, commit what compiles and list what remains. Do not push.

## 2. Current evidence

- Mobile web reports:
  - `Uncaught RuntimeError: dereferencing null pointer`
  - `Uncaught kotlin.IllegalArgumentException: updateRootConstraints called while measuring` (twice)
- WebSocket is healthy: ticket mints, socket opens, `gateway.ping` sends.
- `Main.kt` enables browser insets, but `index.html` lacks `viewport-fit=cover`.
- `index.html` also resizes `body` from `visualViewport` and dispatches `resize`; that can race Compose's measure pass.
- PR #362 introduced the insets flag. PR #464 added `BoxWithConstraints` + `rememberTextMeasurer` in `ChatBubble.kt`.

**Open questions:** Is the null pointer the same bug? Does `viewport-fit=cover` alone clear the crash? Are unknown event types 2/3/4 real frames or console repeat counts?

## 3. Tasks

### Task 1 — Failing shell tests (Wave 1, child `tests`)

**Files:**
- Modify: `tools/dev-server/test_serve.py`
- Create: `deploy/test/browser/black-screen.spec.ts`

1. Add a Python test that fails unless the viewport meta contains `viewport-fit=cover`.
2. Add a Playwright mobile spec (`390x844`, `isMobile: true`, `hasTouch: true`):
   - sign in with the existing `phone.spec.ts` pattern
   - collect `console.error`, `pageerror`, and `unhandledrejection`
   - fail on `updateRootConstraints` or `dereferencing null pointer`
   - assert the app bridge (`window.__pylon`) is present
3. Run:
   ```sh
   cd tools/dev-server && python3 test_serve.py
   cd ../../deploy/test/browser && npx playwright test black-screen.spec.ts
   ```
**Gate:** both fail for the right reasons on current `main`.

### Task 2 — Minimal viewport fix and single-owner geometry (Wave 2, child `shell-fix`)

**Files:** `ui/src/wasmJsMain/resources/index.html`, `ui/src/wasmJsMain/kotlin/com/m57/hermescontrol/ui/Main.kt`

1. Change the viewport meta to:
   ```html
   <meta name="viewport" content="width=device-width, initial-scale=1.0, viewport-fit=cover" />
   ```
   This also removes the `maximum-scale=1.0, user-scalable=no` accessibility smell.
2. Keep `enableBrowserWindowInsets = true`; do not regress #362.
3. If the crash survives, isolate the `visualViewport` resize JS:
   - coalesce work into `requestAnimationFrame`
   - never dispatch `resize` synchronously from a viewport callback during measure
   - if the custom JS is no longer needed after Compose insets work, delete it
4. Re-run the Task 1 tests. **Gate:** green; phone hard-reload confirms the screen paints.
5. Note: hot-patching the served `dist/index.html` is allowed for a quick phone check; the next rebuild reverts it.

### Task 3 — Unknown WS event types (Wave 1, child `ws-events`)

**Files:** `EventParser.kt`, parser tests/fixtures under `shared/src/commonTest/.../ws/`

1. Capture the raw frames producing `Unknown WebSocket event type`.
2. Add fixture tests for each observed shape.
3. If they are known gateway notifications, map them to typed events; otherwise keep `WsEvent.Unknown`, make the log rate-limited/structured, and document the contract gap.
4. Do not edit gateway code.

### Task 4 — WASM `try_table` (Wave 1, child `toolchain`)

**Files:** `ui/build.gradle.kts` or Gradle compiler options only.

1. Confirm the Kotlin 2.5.0 / Compose 1.13.0 flag that emits `try_table` instead of deprecated `try`.
2. Enable it; rebuild in a throwaway check if allowed.
3. Verify the Chrome console no longer prints the deprecation warning and the app still boots.
4. If the toolchain cannot emit `try_table` without a dependency upgrade, report the blocker instead of forcing a version bump.

### Task 5 — Browser preview screenshots (Wave 1, child `screenshot-tool`)

**Files:** create `tools/preview-shots-web.sh`.

1. Mirror `tools/preview-shots.sh`, but drive headless Chromium against `http://127.0.0.1:8080` at phone viewport.
2. Capture one light and one dark screenshot into `build/preview-shots/`.
3. Print paths; fail loudly on an obviously unpainted frame if detectable.

### Task 6 — Make failures visible (Wave 3, child `observability`)

**Files:** `index.html`, `tools/dev-server/serve.py`, `tools/dev-server/test_serve.py`

1. Add a top-level error tap in the shell:
   - `window.onerror`
   - `unhandledrejection`
   - `console.error` wrapper
   - ring buffer of recent errors
2. POST a redaction-safe summary to `POST /__pylon/client-error`.
3. `serve.py` accepts the endpoint and writes one JSON line into the existing request log.
4. Keep a persistent visible error surface after `#boot` is removed. A fatal error after dismissal must not be silent.
5. Replace the mounted-but-unannounced 8-second auto-dismiss with a signal-gated path; keep a true watchdog that shows an error instead of hiding the overlay.
6. Add `SERVE_LOG` (or default state path) to capture `serve.py` stderr to a file; test that startup refusal lands there.

### Task 7 — Final verification (parent)

1. Apply Wave 1 commits, then Wave 2, then Wave 3.
2. Run `python3 tools/dev-server/test_serve.py`.
3. Run the Playwright suite against the signed-in preview.
4. Run a manual phone check: first paint, keyboard, dark/light, reload, post-boot error visibility.
5. Open **one PR** only after all gates pass and the user allows CI; include failed-before/after evidence and the subagent split.

## 4. Non-goals

- No gateway changes.
- No dependency upgrade forced just to silence a warning.
- No CI runs, rebuilds, pushes, or PRs without explicit approval.

## 5. Risks

- `viewport-fit=cover` may fix the warning but not the crash; the viewport JS race remains the fallback.
- The custom `visualViewport` JS may be load-bearing for keyboard behavior on mobile Chrome; verify before deleting.
- Unknown event types may be gateway contract drift, not parser bugs.
- Single-PR integration means the parent must review each child diff before applying.
