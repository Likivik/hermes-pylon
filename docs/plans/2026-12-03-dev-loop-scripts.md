# Dev-loop scripts Implementation Plan

> **For Hermes:** Use subagent-driven-development skill to implement this plan task-by-task.

**Goal:** two things I currently improvise become commands — "is the served build the one I just built?" and "does it work at phone size?".

**Architecture:** `tools/dev-server/served-bundle.sh` compares what the server hands out with what is on disk and with the newest source file. `deploy/test/browser/phone.spec.ts` runs Playwright at 390×844 and asserts the font scale reaches the composition through a small, read-only wasm hook.

**Tech Stack:** bash + curl + sha256sum, Playwright (already in `deploy/test/browser/`), Kotlin/wasmJs.

---

## Facts this plan is built on (verified in the tree)

| Fact | Where |
|---|---|
| `serve.py` serves `DIST_ROOT` (env, default `/srv`); everything else is proxied | `tools/dev-server/serve.py:13,126` |
| The dist is `ui.js` + **two** wasm files (app bundle + skiko runtime); `ui.js` names both | `ui/build/dist/wasmJs/developmentExecutable/ui.js` |
| Playwright config has no device projects and a single `baseURL` (`PYLON_URL ?? 127.0.0.1:19119`) | `deploy/test/browser/playwright.config.ts:5-9` |
| The app is canvas-drawn: there is no DOM text to assert, so a phone spec cannot read labels | existing specs use DOM only for the shell |
| The wasm entry already publishes diagnostics onto `window` for tests | `ui/src/wasmJsMain/kotlin/com/m57/hermescontrol/ui/Main.kt:144` (`publishWsState`, `window.__pylonSession`) |
| **Playwright is not installed on this box**: no `node_modules`, and `npx` would download 1.65.2 plus browsers (~300 MB). The existing specs cannot run here today. | `deploy/test/browser/` |

---

## Task 0 — provision Playwright offline (blocks Task 2)

**Objective:** the browser specs become runnable on this box without a 300 MB download per session.

**Files:** `deploy/test/browser/package.json` (add a `providers` note if needed), `playwright.config.ts` (`use.executablePath` from `PYLON_CHROMIUM`)

**Step 1 — red:** `npx playwright test guard.spec.ts` → `npx canceled due to missing packages`. Recorded: the existing specs are dead code locally today.
**Step 2 — install the package only:** `npm ci` in `deploy/test/browser` (network, one time), and point `executablePath` at `nix shell nixpkgs#chromium -c which chromium`, so no browser download happens.
**Step 3 — green:** `guard.spec.ts` passes against a stub — proving the toolchain, not the new spec.
**Step 4 — commit:** `chore(browser): run the existing specs with the system chromium`

---

## Task 1 — `served-bundle.sh`

**Objective:** one command answers "is the running server serving the build I just made?" and exits non-zero when it is not.

**Files:**
- Create: `tools/dev-server/served-bundle.sh` (+ `chmod +x`)
- Test: the script itself is the test; the red step is a deliberately stale `DIST_ROOT`

Behaviour:

```
served-bundle.sh [--url http://127.0.0.1:8080] [--dist ui/build/dist/wasmJs/developmentExecutable]
```

- every `<hash>.wasm` referenced by `$DIST/ui.js` must answer 200 (there are two: the app bundle and the skiko runtime)
- the app bundle is the larger of the two; that is the one printed as "served"
- served `ui.js` sha256 must equal the on-disk `ui.js` sha256 (otherwise: stale server, exit 1)
- `GET $URL/$hash.wasm` must answer 200 (otherwise: dist root mismatch, exit 1)
- no other `*.wasm` present in the dist may answer 200 (otherwise: the server is pinning something the current build does not reference, exit 1)
- prints `served: <hash>  on-disk: <hash>  ui.js: match  stale: no` and the build time of the wasm

**Step 1 — red:** run it against a copy of the dist with an older `ui.js` (`--dist /tmp/stale-copy`) → must exit 1 with "ui.js differs". Today the script does not exist, so this is a missing-file failure; record it.
**Step 2 — implement** the four checks above, no flags beyond the two.
**Step 3 — green:** against the live `:8080` with the current dist → exit 0; then re-run with `--dist` pointed at the stale copy → exit 1.
**Step 4 — commit:** `chore(dev): a command that answers "is this the build I made?"`

---

## Task 2 — `phone.spec.ts` and the read-only hook

**Objective:** the 390×844 path is a spec, not three python probes rewritten per session.

**Files:**
- Create: `deploy/test/browser/phone.spec.ts`
- Modify: `ui/src/wasmJsMain/kotlin/com/m57/hermescontrol/ui/Main.kt` — publish `window.__pylon.chatFontScale`
- Test: the spec

**What the spec can honestly assert.** The app draws to a canvas, so Playwright cannot read a label or a preview line. The spec therefore asserts the *wiring*, which is what was broken: the value the composition uses for chat text.

1. `test.use({ viewport: { width: 390, height: 844 }, hasTouch: true, isMobile: true })`
2. Load `/`, wait for `window.__pylon` to exist, then read `window.__pylon.chatFontScale` → must be a number in `0.85..1.5` (defaults to 1.0)
3. Call the app's own setter through the page (`window.__pylon.setChatFontScale(1.5)`) — the same `AuthManager` path the slider uses
4. Re-read the value → must be 1.5; assert the canvas element still fills the viewport (no layout spill at phone size) and take a screenshot
5. One negative: `setChatFontScale(9.0)` must land on 1.5, not 9.0 — the stop list is enforced in the browser, not only in tests

**Step 1 — red:** write the spec; it fails because `window.__pylon` does not exist. Record the failure text.
**Step 2 — implement the hook** — a `LaunchedEffect` that publishes `chatFontScale` and a `setChatFontScale` lambda delegating to `AuthManager`; nothing else is exposed, nothing is mutable from the page except through the app's own API.
**Step 2 — green:** `npx playwright test phone.spec.ts` with `PYLON_URL=http://127.0.0.1:8080` (the serve.py instance). No gateway is needed: the hook is published before any authenticated call.
**Step 4 — commit:** `test(browser): phone-size spec that proves the theme wiring`

---

## Gates

1. `./tools/build.sh :ui:wasmJsDevelopmentExecutableDistribution` — the hook is wasm-only code.
2. `cd deploy/test/browser && npx playwright test guard.spec.ts phone.spec.ts` — the existing guard must stay green, so the hook does not change the shell contract. Requires Task 0.
3. `./tools/dev-server/served-bundle.sh` — exit 0 against the freshly built dist.
4. `./tools/build.sh ktlintCheck --rerun-tasks` — standalone.

## Risks

- **Hook surface.** Expose exactly two members. Anything that writes prefs other than through `AuthManager` becomes a second owner of the setting.
- **`isMobile: true` on Chromium** changes `devicePixelRatio`; the screenshot gate must use the same setting as the human check, or the two disagree.
- **Playwright needs a login** for anything past the landing screen. The hook test deliberately stays before the login wall; the authenticated path is a separate follow-on, not a silent skip.
- **`ui.js` names two wasm files today.** The script must iterate what the loader references and fail loudly on zero, rather than assume one — an assumption that would have passed vacuously.
- **Playwright's browser download is the hidden cost.** Without `executablePath`, `npx playwright install` pulls ~300 MB; on a box that swaps, that is the difference between a spec and a paperweight.

## Out of scope

Authenticated phone flows (login, chat, settings taps); pixel-diffing text size; replacing the existing python probes in scratch.
