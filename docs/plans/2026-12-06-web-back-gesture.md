# The web back gesture pops the app, not the tab's history

Status: planned, not implemented.
Supersedes the untracked draft in `.hermes/plans/2026-12-05_235800-web-back-gesture.md`.

## Goal

On the web build a back gesture pops one screen inside Pylon; at the app's root a second gesture
leaves the page, which is what a website should do.

## What is true in this tree (checked, not assumed)

- Navigation is **Navigation 3**: `rememberNavBackStack(...)` at
  `ui/src/commonMain/kotlin/com/m57/hermescontrol/Navigation.kt:227`, inside
  `fun MainNavigation()` (`:206`), rendered by
  `NavDisplay(backStack = backStack, onBack = { NavigationController.goBack() }, …)` (`:351`).
- `NavigationController` (`ui/src/commonMain/kotlin/com/m57/hermescontrol/NavigationController.kt`)
  owns the stack: `var backStack: NavBackStack<NavKey>?`, `navigateTo`, `resetTo`, and
  `goBack(fallback = ChatScreen)` at `:89–110`. `goBack` never empties the stack: at `size == 1` it
  clears and adds `effectiveFallback` (`LandingScreen` when signed out). `size > 1` is the only
  state where "there is a screen behind this one".
- No `window.history`, no `popstate`, no `BackHandler` anywhere in the repo. On Android the system
  back is already served by `NavDisplay`; **only the web target is broken.**
- Source-set topology of `:ui` (`ui/build.gradle.kts:182–210`):
  `commonMain → jvmAndroidMain → {androidMain, jvmMain}` and
  `commonMain → desktopWebMain → {jvmMain, wasmJsMain}`. `jvmMain` therefore sees **both**
  `jvmAndroidMain` and `desktopWebMain`. An `expect` in `:ui:commonMain` needs exactly **two**
  actuals: `jvmAndroidMain` (Android + JVM) and `wasmJsMain`. Adding a third actual in
  `desktopWebMain` is a duplicate-actual compile error. `handleSignOut` is the precedent
  (`wasmJsMain/.../SignOutWasmJs.kt` + `jvmAndroidMain/.../SignOut.jvmAndroid.kt`).
- `kotlinx.browser.window` is already imported in `wasmJsMain` (`ui/Main.kt:45`,
  `SignOutWasmJs.kt:3`). `window.history.pushState` and `addEventListener("popstate", …)` are used
  nowhere yet, so their exact argument shapes must be proven by the compiler in Task 3, not assumed.

## Architecture

One `expect` function installs a platform back-gesture hook and returns its disposer; on wasm it arms
a single sentinel entry and swallows `popstate`, popping the app stack and re-arming. The decision
"pop or leave" is a pure function, unit-tested without a browser, so the JS layer is ten lines of
wiring. History is a **gesture trap**, never a mirror of navigation: mirroring would force every
programmatic pop to call `history.back()`, race with double pops, and break the "primary screens
clear the stack" policy.

## Why the exit takes two gestures (decided, not a bug)

History looks like `[document, sentinel]`. A gesture at a deep stack pops the sentinel, the app
pops one screen, and the handler re-arms the sentinel. At the root the sentinel is consumed and the
handler declines: the browser is now on the original document entry and the page stays. A second
gesture leaves. That is the agreed behaviour — the first gesture is the app's, the second is the
browser's.

## Tasks

Each task ends with a commit. Branch off `main`.

### Task 1 — the policy, as a pure function (RED first)

**File (new):** `ui/src/commonMain/kotlin/com/m57/hermescontrol/ui/nav/BackIntent.kt`

```kotlin
package com.m57.hermescontrol.ui.nav

/** What a back gesture means, decided by the app's own stack and nothing else. */
enum class BackIntent {
    /** Pop one screen inside the app. */
    POP,

    /** Root: consume nothing further, the browser leaves on the next gesture. */
    LEAVE,
}

/**
 * [stackSize] is `NavigationController.backStack?.size`.
 *
 * A stack of one is the root. It is *not* the place `goBack`'s fallback branch runs: that branch
 * exists for the Android system back, which must never drop the user onto a blank screen. On the web
 * the root is a real place to leave from, so this function stops before it.
 */
fun backIntent(stackSize: Int): BackIntent = if (stackSize > 1) BackIntent.POP else BackIntent.LEAVE
```

**File (new):** `ui/src/jvmTest/kotlin/com/m57/hermescontrol/ui/nav/BackIntentTest.kt`
(plain JVM unit test — the policy has no Compose or resource dependency, which is why it lives here
and not in `:shared`; the seam it serves is in `:ui`).

```kotlin
package com.m57.hermescontrol.ui.nav

import kotlin.test.Test
import kotlin.test.assertEquals

class BackIntentTest {
    @Test
    fun a_deep_stack_pops_inside_the_app() = assertEquals(BackIntent.POP, backIntent(3))

    @Test
    fun a_two_deep_stack_pops() = assertEquals(BackIntent.POP, backIntent(2))

    @Test
    fun the_root_leaves() = assertEquals(BackIntent.LEAVE, backIntent(1))

    @Test
    fun a_missing_stack_leaves() = assertEquals(BackIntent.LEAVE, backIntent(0))
}
```

**Verify (red, then green):**

```bash
./tools/build.sh :ui:jvmTest --tests "*BackIntentTest*" --console=plain
```

First run: the class does not exist yet — `Unresolved reference: BackIntent`. Add the file from
above; second run: `BUILD SUCCESSFUL`, 4 tests.

**Commit:** `feat(nav): decide what a back gesture means, in one pure function`.

### Task 2 — the seam

**File (new):** `ui/src/commonMain/kotlin/com/m57/hermescontrol/ui/nav/BackGesture.kt`

```kotlin
package com.m57.hermescontrol.ui.nav

/**
 * Install the platform back-gesture hook. [handler] returns true when it consumed the gesture.
 *
 * The returned function removes the hook; call it from `DisposableEffect`'s `onDispose`. Android and
 * desktop return an empty implementation: `NavDisplay` already handles their system back and calling
 * [handler] there would pop twice.
 */
internal expect fun installBackGesture(handler: () -> Boolean): () -> Unit
```

**File (new):** `ui/src/jvmAndroidMain/kotlin/com/m57/hermescontrol/ui/nav/BackGesture.jvmAndroid.kt`

```kotlin
package com.m57.hermescontrol.ui.nav

internal actual fun installBackGesture(handler: () -> Boolean): () -> Unit = {}
```

**Verify:**

```bash
./tools/build.sh :ui:compileKotlinJvm :ui:compileKotlinAndroid --console=plain
```

Expected: `BUILD SUCCESSFUL`. If this fails with `Expected function 'installBackGesture' has no actual
declaration`, the actual is in the wrong source set — it belongs in `jvmAndroidMain`, not
`androidMain`/`jvmMain` (both inherit it; a second copy is a duplicate-actual error).

**Commit:** `feat(nav): a back-gesture seam with nothing behind it yet`.

### Task 3 — the wasm actual

**File (new):** `ui/src/wasmJsMain/kotlin/com/m57/hermescontrol/ui/nav/BackGestureWasmJs.kt`

```kotlin
package com.m57.hermescontrol.ui.nav

import kotlinx.browser.window
import org.w3c.dom.events.Event
import org.w3c.dom.events.EventListener

internal actual fun installBackGesture(handler: () -> Boolean): () -> Unit {
    // The extra entry is the gesture's landing pad. It is re-armed after every consumed gesture and
    // never grows: the browser consumed the sentinel, so pushing one back keeps the pair at two.
    window.history.pushState(null, "", window.location.href)

    val listener =
        EventListener { _: Event ->
            if (handler()) window.history.pushState(null, "", window.location.href)
        }

    window.addEventListener("popstate", listener)

    return { window.removeEventListener("popstate", listener) }
}
```

Implementer notes, in order of likely failure:

1. `EventListener { … }` — if the binding rejects the lambda (`Argument type mismatch`), use a class:

   ```kotlin
   private class PopStateListener(private val onBack: () -> Boolean) : EventListener {
       override fun handleEvent(event: Event) {
           if (onBack()) window.history.pushState(null, "", window.location.href)
       }
   }
   ```

2. `pushState` — the DOM signature is `(data, title, url)`; `url` is optional in `kotlinx-browser`,
   but pass `window.location.href` so the call is valid under either binding. If the compiler asks
   for three arguments, this is already it.
3. `window.location` needs `kotlinx.browser.window`; `location.href` is a plain property.

**Verify:**

```bash
./tools/build.sh :ui:compileKotlinWasmJs --console=plain
```

Expected: `BUILD SUCCESSFUL`, no warnings about `expect`/`actual`.

**Commit:** `feat(nav): the web back gesture pops the app stack`.

### Task 4 — wire it where the stack lives

**File:** `ui/src/commonMain/kotlin/com/m57/hermescontrol/Navigation.kt`, at the top of
`fun MainNavigation()`, **above** `val backStack = key(startScreen) { … }`:

```kotlin
    // The browser pops its own history and the app never hears about it: this is the only place the
    // stack's owner can catch the gesture. Android and desktop are no-ops.
    DisposableEffect(Unit) {
        val dispose =
            installBackGesture {
                val size = NavigationController.backStack?.size ?: 0
                if (backIntent(size) == BackIntent.POP) {
                    NavigationController.goBack()
                    true
                } else {
                    // Root: consume nothing, so the *next* gesture leaves the page.
                    false
                }
            }
        onDispose { dispose() }
    }
```

Placement matters: `key(startScreen)` below it re-keys the stack, not `MainNavigation`, so
`DisposableEffect(Unit)` installs once and disposes when the whole navigation host leaves. Do **not**
put it inside the `key` block — it would re-install on every sign-in/sign-out and arm a second
sentinel.

Imports to add:

```kotlin
import androidx.compose.runtime.DisposableEffect
import com.m57.hermescontrol.ui.nav.BackIntent
import com.m57.hermescontrol.ui.nav.backIntent
import com.m57.hermescontrol.ui.nav.installBackGesture
```

**Verify:**

```bash
./tools/build.sh ktlintCheck :ui:compileKotlinJvm :ui:compileKotlinWasmJs --console=plain
```

Expected: `BUILD SUCCESSFUL`, no ktlint findings.

**Commit:** `feat(nav): consume the web back gesture in MainNavigation`.

### Task 5 — prove it against the running bundle

```bash
./tools/build.sh :ui:wasmJsBrowserDevelopmentExecutableDistribution --console=plain
grep -c "popstate" ui/build/dist/wasmJs/developmentExecutable/*.wasm
```

Expected: a non-zero count in the large bundle. **Zero means Gradle relinked a stale build** — check
`git log --oneline -1` first; a green build from the wrong tree is the failure mode that already bit
this repo once.

Then serve and check on https://serenity.oryx-galaxy.ts.net:8445/ (hard reload; the wasm name
changes):

1. Sessions → open a chat → gesture back: Sessions, page stays.
2. In a chat → Settings → gesture back: the chat, not the sessions list (the stack, not the tab).
3. At the sessions root → gesture back: nothing visible happens (sentinel consumed).
4. From the root → gesture back again: the page leaves.

**Commit:** none.

## Tests and validation

- `:ui:jvmTest --tests "*BackIntentTest*"` — 4 cases, the only logic worth a test.
- `:ui:jvmTest :shared:jvmTest` — no regressions; navigation on Android/JVM is untouched (no-op
  actual).
- `:ui:wasmJsBrowserTest` — the existing wasm suite still passes.
- `:app:testDebugUnitTest` — goldens must not move; this change adds no UI.
- Manual steps above are the only proof the JS hook works; there is no headless harness for
  `popstate` in this repo, and inventing one is more machinery than the feature.

## Risks and tradeoffs

- **Two gestures to leave at the root.** Agreed; the alternative (one gesture) would require
  declining the first `popstate` without a sentinel, which the browser does not offer.
- **The sentinel is invisible but real.** If the user opens a deep link or refreshes mid-chat, the
  sentinel is re-armed on start, so behaviour is identical after a refresh. URLs are not routes and
  are explicitly out of scope.
- **Downgrade safety for the persisted policy** is already handled on this branch: an unknown
  visibility name is coerced to `COLLAPSED` instead of resetting the whole store
  (`ChatItemVisibilitySerializer`). The same hazard remains for `ThemePreference`/`ThemePreset` — a
  follow-up, not this PR's job.
- **If a future CMP starts forwarding `popstate` itself**, delete this hook rather than layering on
  it; a double pop would be silent.
- **`goBack` stays the only pop path.** It clamps at the fallback and handles the signed-out branch;
  `backStack.removeLastOrNull()` here would bypass both.
