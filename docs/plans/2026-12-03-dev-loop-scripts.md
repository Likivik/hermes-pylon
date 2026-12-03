# Dev-loop scripts Implementation Plan

> **For Hermes:** Use subagent-driven-development skill to implement this plan task-by-task.

**Goal:** two things I currently improvise become commands — "is the server handing out the build I just made?" and "does the app work at phone size?" — and both answer with an exit code.

**Architecture:** the dev server becomes the one authority on *what it is serving* (`GET /__pylon/served`), and `tools/dev-server/served-bundle.sh` compares that answer with the dist on disk. The phone spec reads a test-only, **read-only** bridge (`window.__pylon`), with state seeded into the app's real store blob in `localStorage` instead of through a setter.

**Tech Stack:** Python (`serve.py`, stdlib http.server), bash + curl + sha256sum, Playwright, Kotlin/wasmJs.

---

## Design decisions this plan is built on

1. **No second write path.** The obvious test hook is `window.__pylon.setChatFontScale(1.5)`. That would write prefs through a path the UI never uses, which is the exact drift the project rules forbid. Instead the spec seeds the store and asserts what the composition reads.
2. **The server owns "what am I serving".** Re-deriving it in bash from `ui.js` string-matching duplicates knowledge the server already has, and breaks the moment the loader changes. One route, one parser, and the check also works over the tailnet from a phone.
3. **A browser test must resolve the same Playwright everywhere.** That needs a committed lockfile.
4. **The bridge is its own file.** `Main.kt` is the largest file in the module; a test bridge appended to it is invisible to the next reader.

## Facts this plan is built on (verified in the tree)

| Fact | Where |
|---|---|
| `serve.py` serves `DIST_ROOT` (env, default `/srv`) and proxies `/api`, `/auth`, `/ws`, `/webhook` | `tools/dev-server/serve.py:13,126,157` |
| The dist is `ui.js` + **two hashed** wasm files (48 MB app, 8.6 MB skiko); `ui.js` also names `skiko.wasm`, `kotlin.wasm`, `module.wasm`, `HermesControl-ui.wasm`, `kotlin.wasm.unsafe.wasm` as `locateFile` literals — those files do not exist | `ui/build/dist/wasmJs/developmentExecutable/ui.js` |
| Playwright config has no device projects, one `baseURL` (`PYLON_URL ?? 127.0.0.1:19119`) | `deploy/test/browser/playwright.config.ts:5-9` |
| The app is canvas-drawn: no DOM text to assert | existing specs use DOM only for the shell |
| The wasm entry already publishes to `window` for tests | `ui/src/wasmJsMain/.../ui/Main.kt:144` (`publishWsState`), `:449` (`window.__pylonSession`) |
| The server store is a **single serialized `ServerStoreState` blob** named `server_store.json`, not one key per field; `pylon.prefs.*` is a different, generic prefs store | `ui/src/wasmJsMain/.../data/config/ServerStoreStorageWasm.kt:11-17`, `.../data/local/PreferencesStoreWasm.kt:9` |
| **Playwright is not installed here**: no `node_modules`, no `package-lock.json`; `npx` would fetch 1.65.2 + browsers | `deploy/test/browser/` |

---

## Task 0 — make the browser suite reproducible

**Objective:** `npm ci` works on any machine and no browser is downloaded on this one.

**Files:** `deploy/test/browser/package-lock.json` (new, committed), `deploy/test/browser/playwright.config.ts`

**Step 1 — red:** `cd deploy/test/browser && npx playwright test guard.spec.ts` → `npx canceled due to missing packages`. Recorded: the existing specs are dead code locally today.
**Step 2 —** `npm install` once to generate the lockfile, commit it; from then on the documented command is `npm ci`. Add `use.executablePath = process.env.PYLON_CHROMIUM` (unset → Playwright's own resolution, which is what CI uses), and a `PYLON_CHROMIUM` note in `deploy/test/browser/README.md`.
**Step 3 — green:** `npm ci && PYLON_CHROMIUM=$(nix shell nixpkgs#chromium -c which chromium) npx playwright test guard.spec.ts` passes.
**Step 4 — commit:** `chore(browser): lock the Playwright version and use the system chromium`

---

## Task 1 — the server says what it serves

**Objective:** `GET /__pylon/served` answers with facts; one script turns that into a pass/fail.

**Files:**
- Modify: `tools/dev-server/serve.py` — new route, handled before proxying
- Create: `tools/dev-server/served-bundle.sh` (+ `chmod +x`)
- Test: `deploy/test/pod` is not involved; the red step is a stale dist

Route response (JSON, dev server only):

```json
{ "dist": "/abs/path", "ui_js_sha256": "…", "wasm": ["91618966….wasm", "658820f7….wasm"], "index_mtime": "2026-12-03T15:55:12Z" }
```

- `wasm` is derived by matching `[0-9a-f]{20}\.wasm` in `ui.js` — the `locateFile` literals never appear, so the list cannot rot.
- If `ui.js` yields zero hashed names, the route answers **500** with the reason: a silent empty list is a check that cannot fail.

Script behaviour:

```
served-bundle.sh [--url http://127.0.0.1:8080] [--dist ui/build/dist/wasmJs/developmentExecutable]
```

1. `GET /__pylon/served`; absent (404) means an old server → exit 1 with "restart serve.py".
2. `sha256sum $DIST/ui.js` must equal `ui_js_sha256` → otherwise "server is serving a different dist".
3. Every name in `wasm` must answer 200 through `$URL`.
4. Every **other** hashed wasm on disk must answer 404 → otherwise the server still exposes an old bundle.
5. Prints `served: 91618966…  on-disk: 91618966…  ui.js: match  built: 15:55`; exit 0.

**Step 1 — red:** run the script before the route exists → 404 → exit 1 "no /__pylon/served". Record it.
**Step 2 — implement the route**, then the script.
**Step 3 — green:** against a live `serve.py` → exit 0. Then copy the dist to `/tmp/stale`, point the server's `DIST_ROOT` at it, rebuild `ui.js` time → script exits 1 naming the mismatch.
**Step 4 — commit:** `feat(dev): the server reports what it serves`

---

## Task 2 — `phone.spec.ts` with a read-only bridge

**Objective:** the 390×844 path becomes a spec, and it proves the stored setting reaches the composition without adding a write path.

**Files:**
- Create: `ui/src/wasmJsMain/kotlin/com/m57/hermescontrol/ui/WasmTestBridge.kt`
- Modify: `ui/src/wasmJsMain/.../ui/Main.kt` — one call to install the bridge
- Create: `deploy/test/browser/phone.spec.ts`

Bridge — **read only**, no setter:

```kotlin
// Publishes what the composition actually resolved. Nothing here can change state.
fun installTestBridge() {
    js("window.__pylon = window.__pylon || {};")
    js("window.__pylon.chatFontScale = $resolvedScale;")
}
```

Spec:

1. `test.use({ viewport: { width: 390, height: 844 }, hasTouch: true, isMobile: true })`
2. Fresh context → load `/` → `window.__pylon.chatFontScale` is `1.0` (the default, proven end to end)
3. Seed the real store: read the existing `ServerStoreState` JSON blob from `localStorage` (key derived from `SERVER_STORE_FILE = "server_store.json"` — **confirm the actual key with `Object.keys(localStorage)` during implementation**; it is one blob, not one key per field), set `chatFontScale: 1.5`, write it back, reload → the value becomes `1.5`. This is the store → `ThemeState` → theme → composition chain, not a shortcut past it.
4. Negative: seed `9.0`, reload → the composition reports `1.5`, because `ChatPrefs.normalized()` snaps to the stop list (`shared/.../ChatPrefs.kt`). Proves normalisation holds in the browser too.
5. Assert the canvas fills 390×844 (no spill) and take a screenshot for human review.

**Step 1 — red:** write the spec → `window.__pylon` undefined. Record the failure text.
**Step 2 — implement the bridge** and install it in `Main.kt` next to `publishWsState`.
**Step 3 — green:** `PYLON_URL=http://127.0.0.1:8080 npx playwright test phone.spec.ts`. No gateway needed: the bridge is published before any authenticated call.
**Step 4 — commit:** `test(browser): phone-size spec proved from the stored setting`

---

## Gates

1. `./tools/build.sh :ui:wasmJsDevelopmentExecutableDistribution` — the bridge is wasm-only code.
2. `cd deploy/test/browser && npm ci && npx playwright test guard.spec.ts phone.spec.ts` — the guard must stay green, so the bridge does not change the shell contract.
3. `./tools/dev-server/served-bundle.sh` → exit 0 against the freshly built dist.
4. `./tools/build.sh ktlintCheck --rerun-tasks` — standalone.

## Risks

- **Route surface.** `/__pylon/served` must sit before the proxy branch and must never be reachable in a production server; `serve.py` is the dev server only, so state that in its docstring.
- **Store blob, not a field key.** The wasm store is one serialized JSON object; seeding a per-field key would write into a store nothing reads. Confirm the key from `Object.keys(localStorage)` before writing the spec, and keep the default-1.0 assertion first so a wrong key fails loudly instead of passing.
- **Zero hashed wasm** must be a 500, not an empty list.
- **`isMobile: true` changes `devicePixelRatio`**; the screenshot gate must use the same setting as the human check.
- **Auth wall.** Everything here stays before login; the authenticated phone flow is a separate follow-on, not a silent skip.

## Out of scope

Authenticated phone flows (login, chat, settings taps); pixel-diffing text size; replacing the scratch python probes.
