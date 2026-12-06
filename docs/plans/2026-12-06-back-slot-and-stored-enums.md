# One owner for the web back slot, and stored enums as a rule

Status: planned. Depends on PR #323 (`feat/nav` web back gesture); land that first — Task 3 edits the
file it adds.

## Goal

Three things, all about a seam that currently relies on memory: make the store→flow publication
testable (so a load-path bug cannot pass again), give the web back hook exactly one owner, and enforce
"a stored enum decodes leniently" with a guard instead of a habit.

## Current context (verified)

- `ui/src/wasmJsMain/kotlin/com/m57/hermescontrol/ui/nav/BackGestureWasmJs.kt` assigns
  `window.onpopstate = { … }` and its disposer sets it to `null`. It is a single global slot.
  `EventListener` cannot be used there: it is an external `JsAny` interface in Kotlin/Wasm, a Kotlin
  class may not implement it (`Non-external type extends external type`), and `@JsFun` is absent from
  `kotlin-stdlib-wasm-js` (checked in the klib).
- Today only `MainNavigation` installs the hook (`ui/src/commonMain/.../Navigation.kt`, in a
  `DisposableEffect(Unit)` outside `key(startScreen)`), so the code is correct. Nothing enforces it.
- `shared/src/commonMain/com/m57/hermescontrol/data/config/CoercingEnumSerializer.kt` already holds
  `ChatItemVisibilitySerializer`; `ServerStoreState` annotates two fields with it.
  `themePreference` (`ThemePreference`) and `themePreset` (`ThemePreset`) are **still raw enums**, so
  an unknown name from a newer build still decodes to `ServerStoreSerializer.defaultValue` and wipes
  base URL, profiles and pinned models.
- CI already runs a family of static guards in `.github/workflows/unit.yml` (`check_entry_seams.py`,
  `check_actuals.py`, `check_swallowed_exceptions.py`), each with a `scripts/test_*.py` unittest.
  A new guard belongs in that family, not in a comment.
- A test harness **already exists**, and it does not cover the load path:
  `deploy/test/pod.sh` runs a real gateway in a rootless pod, and
  `app/src/androidTest/.../e2e/E2eHarness.kt` seeds the store through the **public save API** — that is
  the setter path, which already worked. The load path (file → `DataStore` → `AuthManager`'s collector
  → flows) is never exercised, because the process is not restarted inside a test.
  `app/src/test/.../e2e/ScriptedGateway.kt` is a WS fake for the network, unrelated to the store.
- The pieces needed for a real load test are already public:
  `ServerStore(dataStore, scope, dispatcher = ioDispatcher)` — the dispatcher is injectable
  "so tests can run the load deterministically instead of sleeping" — and `AuthPlatform` has four
  members (`createServerStore`, `createSecretStore`, `initializeCookieStore`, `cookies`).

## Architecture

Two small pieces with a test each, plus one static guard:

1. `BackGestureSlot` — a pure claim/release object in `:ui:commonMain`. The wasm actual claims it
   before touching the DOM; a second install is refused instead of silently replacing the first
   handler. Claim/release logic is plain Kotlin, so it is tested on the JVM.
2. `CheckStoredEnums` — every field of `ServerStoreState` whose type is an enum declared in `shared`
   must carry `@Serializable(with = …)`. A script enforces it, so the next added enum fails CI
   instead of failing a user's downgrade.
3. `FakeStorePlatform` — a test-only `AuthPlatform` that **delegates** (`by base`) to the real Android
   platform and overrides only `createServerStore`, pointing it at a real `DataStore` over a temp
   file. Delegation is the whole trick: no cookie/secret fakes to keep in sync, and the store path
   under test is the production one. The device-level check that proves the fake tells the truth is
   parked in issue #324 — it needs an emulator or a phone, so it is not part of this plan.

## Task 0a — RED: a load path test that the harness does not have

**File (new):** `app/src/test/java/com/m57/hermescontrol/data/local/FakeStorePlatform.kt`

`AndroidAuthPlatform` is `internal` to `:ui`, so a test in `:app` cannot wrap it. The three interfaces
it implements are public and small (`AuthPlatform` 4 members, `CookiePlatform` 5, `SecretStore` 3), so
the fake is written out directly — no production visibility is widened for a test.

```kotlin
package com.m57.hermescontrol.data.local

import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.okio.OkioStorage
import com.m57.hermescontrol.data.config.ServerStore
import com.m57.hermescontrol.data.config.ServerStoreSerializer
import com.m57.hermescontrol.data.remote.CookiePlatform
import com.m57.hermescontrol.data.remote.ServerEndpoint
import com.m57.hermescontrol.data.security.SecretStore
import kotlinx.coroutines.CoroutineScope
import okio.FileSystem
import okio.Path.Companion.toOkioPath
import java.io.File

/**
 * [AuthPlatform] whose only real part is the server store: a `DataStore` over [file], using the same
 * `OkioStorage` and the same serializer the Android platform uses. Secrets and cookies are no-ops —
 * the load path under test never touches them.
 */
class FakeStorePlatform(
    private val file: File,
) : AuthPlatform {
    override fun createServerStore(scope: CoroutineScope): ServerStore =
        ServerStore(
            DataStoreFactory.create(
                storage =
                    OkioStorage(
                        fileSystem = FileSystem.SYSTEM,
                        serializer = ServerStoreSerializer,
                        producePath = { file.toOkioPath() },
                    ),
                // No migrations: the file is already in the current shape.
                migrations = emptyList(),
            ),
            scope,
        )

    override fun createSecretStore(): SecretStore = InMemorySecrets()

    override fun initializeCookieStore(initialServerId: String) = Unit

    override val cookies: CookiePlatform =
        object : CookiePlatform {
            override fun getSessionCookie(): String? = null

            override fun setSessionCookie(
                cookie: String?,
                endpoint: ServerEndpoint,
            ) = Unit

            override fun pruneServerCache() = Unit

            override fun currentServerOrNull(): String? = null

            override fun useStore(serverId: String) = Unit
        }

    private class InMemorySecrets : SecretStore {
        private val values = mutableMapOf<String, String>()

        override fun getString(logicalKey: String): String? = values[logicalKey]

        override fun putString(
            logicalKey: String,
            value: String?,
        ) {
            if (value == null) values.remove(logicalKey) else values[logicalKey] = value
        }

        override fun deletePrefix(prefix: String) = values.keys.removeAll { it.startsWith(prefix) }
    }
}
```

**File (new):** `app/src/test/java/com/m57/hermescontrol/data/local/AuthManagerStoreLoadTest.kt`

```kotlin
package com.m57.hermescontrol.data.local

import com.m57.hermescontrol.data.config.ChatItemVisibility
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.io.File

/**
 * The path the pod harness cannot reach: a store file that already holds user choices, read back
 * into the flows the UI observes. `E2eHarness` writes through the save API, which is the path that
 * already worked — this one is the load.
 */
class AuthManagerStoreLoadTest {
    private val file = File.createTempFile("server_store", ".json").apply { deleteOnExit() }

    // `init` is a singleton and returns early when a store already exists, so a test that skipped
    // this would silently run against the previous test's store.
    @Before
    fun setUp() {
        AuthManager.resetAuthStateForTest()
    }

    @After
    fun tearDown() {
        AuthManager.resetAuthStateForTest()
        file.delete()
    }

    @Test
    fun a_stored_visibility_reaches_the_flow_on_a_cold_start() =
        runBlocking {
            file.writeText(
                """{"baseUrl":"https://keep.example","reasoningVisibility":"HIDDEN","toolVisibility":"SHOWN","chatFontScale":1.3}""",
            )

            AuthManager.init(FakeStorePlatform(androidPlatform(), file))

            val restored =
                withTimeout(5_000) {
                    AuthManager.chatPrefsFlow.first { it.reasoningVisibility == ChatItemVisibility.HIDDEN }
                }
            assertEquals(ChatItemVisibility.SHOWN, restored.toolVisibility)
            assertEquals(1.3f, restored.fontScale, 0.001f)
        }
}
```

`AuthManager.init(platform)` takes the interface, so no `Context` and no Robolectric `TestContext` is
involved in this test at all — that is the point of the fake.

**Verify (must fail):**

```bash
./tools/build.sh :app:testDebugUnitTest --tests "*AuthManagerStoreLoadTest*" --console=plain
```

Expected with the fix from `cbb93835` present: it passes. To prove the test has teeth, comment out
`_chatPrefsFlow.value = state.toChatPrefs()` in `AuthManager.kt` and run again — expected:
`TimeoutCancellationException` after 5 s (the flow never reaches HIDDEN). Restore the line.

## Task 0b — the same test for the font scale and the base URL

**File:** `AuthManagerStoreLoadTest.kt`, one more case:

```kotlin
    @Test
    fun a_stored_base_url_survives_the_load() =
        runBlocking {
            file.writeText("""{"baseUrl":"https://keep.example"}""")

            AuthManager.init(FakeStorePlatform(androidPlatform(), file))

            val url =
                withTimeout(5_000) {
                    AuthManager.serverStore.stateFlow.first { it.baseUrl == "https://keep.example" }.baseUrl
                }
            assertEquals("https://keep.example", url)
        }
```

**Verify:** `./tools/build.sh :app:testDebugUnitTest --tests "*AuthManagerStoreLoadTest*" --console=plain`
→ 2 tests, `BUILD SUCCESSFUL`.

**Commit:** `test(store): exercise the load path the pod harness cannot reach`.

## Task 1 — RED: the two unguarded enums

**File:** `app/src/test/java/com/m57/hermescontrol/data/config/StoreDecodeTest.kt`

Add, after the existing cases:

```kotlin
    @Test
    fun `an unknown theme preference does not reset the rest of the store`() =
        runBlocking {
            val json = """{"baseUrl":"https://keep.example","themePreference":"FUTURE_THEME"}"""

            val state = ServerStoreSerializer.readFrom(Buffer().writeUtf8(json))

            assertEquals("https://keep.example", state.baseUrl)
            assertEquals(ThemePreference.SYSTEM, state.themePreference)
        }

    @Test
    fun `an unknown theme preset does not reset the rest of the store`() =
        runBlocking {
            val json = """{"baseUrl":"https://keep.example","themePreset":"FUTURE_PRESET"}"""

            val state = ServerStoreSerializer.readFrom(Buffer().writeUtf8(json))

            assertEquals("https://keep.example", state.baseUrl)
            assertEquals(ThemePreset.DEFAULT, state.themePreset)
        }
```

Imports to add: `com.m57.hermescontrol.data.theme.ThemePreference`,
`com.m57.hermescontrol.data.theme.ThemePreset`.

**Verify (must fail):**

```bash
./tools/build.sh :app:testDebugUnitTest --tests "*StoreDecodeTest*" --console=plain
```

Expected: 2 failures, both `expected:<https://[keep.example]> but was:<https://[127.0.0.1:9119/]>`.
That failure *is* the bug: the whole store reset over one unknown name. Do not proceed until you see
it.

**Commit:** none (commit at the end of Task 2) — or `test(store): prove the theme enums still reset the
store`, your call.

## Task 2 — GREEN: coerce the remaining stored enums

**File:** `shared/src/commonMain/kotlin/com/m57/hermescontrol/data/config/CoercingEnumSerializer.kt`

Append:

```kotlin
/** [ThemePreference] stored by name, tolerant of a name written by a newer build. */
object ThemePreferenceSerializer :
    KSerializer<ThemePreference> by CoercingEnumSerializer(
        ThemePreference.serializer(),
        ThemePreference.SYSTEM,
    )

/** [ThemePreset] stored by name, tolerant of a name written by a newer build. */
object ThemePresetSerializer :
    KSerializer<ThemePreset> by CoercingEnumSerializer(
        ThemePreset.serializer(),
        ThemePreset.DEFAULT,
    )
```

Imports: `com.m57.hermescontrol.data.theme.ThemePreference`,
`com.m57.hermescontrol.data.theme.ThemePreset`.

Both enums are already `@Serializable` (`shared/src/commonMain/.../data/theme/ThemePreference.kt:10`,
`ThemePreset.kt:10`), so `.serializer()` exists — no annotation to add there.

**File:** `shared/src/commonMain/kotlin/com/m57/hermescontrol/data/config/ServerStoreState.kt`

```kotlin
    @Serializable(with = ThemePreferenceSerializer::class)
    val themePreference: ThemePreference = ThemePreference.SYSTEM,
    ...
    @Serializable(with = ThemePresetSerializer::class)
    val themePreset: ThemePreset = ThemePreset.DEFAULT,
```

Keep the fields on the line immediately after the annotation: ktlint's `no-blank-line-in-list`
rejects a blank line inside the parameter list.

**Verify:**

```bash
./tools/build.sh :app:testDebugUnitTest --tests "*StoreDecodeTest*" :shared:jvmTest ktlintCheck --console=plain
```

Expected: `StoreDecodeTest` 4/4, `BUILD SUCCESSFUL`.

**Commit:** `fix(store): coerce every stored enum, not just the chat one`.

## Task 3 — the guard, as a test-first script

**File (new):** `scripts/test_check_stored_enums.py`

```python
#!/usr/bin/env python3
"""Unit tests for check_stored_enums.py — the enum names are read, never guessed."""

import textwrap
import tempfile
import unittest
from pathlib import Path



from check_stored_enums import SHARED, STATE, check


def _repo(fields: str, enums: list[tuple[str, str]]) -> Path:
    root = Path(tempfile.mkdtemp())
    state = root / STATE
    state.parent.mkdir(parents=True)
    state.write_text("package x\n\nclass ServerStoreState(\n" + fields + ")\n", encoding="utf-8")
    for name, path in enums:
        p = root / SHARED / path
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(f"package x\n\nenum class {name} {{ A, B }}\n", encoding="utf-8")
    return root


class CheckStoredEnumsTest(unittest.TestCase):
    def test_a_raw_enum_field_is_reported(self):
        root = _repo("    val theme: Theme = Theme.A,\n", [("Theme", "Theme.kt")])
        self.assertEqual([f"{STATE}:theme"], check(root))

    def test_an_annotated_enum_field_passes(self):
        root = _repo(
            "    @Serializable(with = ThemeSerializer::class)\n"
            "    val theme: Theme = Theme.A,\n",
            [("Theme", "Theme.kt")],
        )
        self.assertEqual([], check(root))

    def test_a_plain_string_field_is_ignored(self):
        root = _repo('    val language: String = "system",\n', [("Theme", "Theme.kt")])
        self.assertEqual([], check(root))


if __name__ == "__main__":
    unittest.main()
```

**File (new):** `scripts/check_stored_enums.py`

```python
#!/usr/bin/env python3
"""Every enum field of ServerStoreState must decode leniently.

A stored enum is decoded by name. If a name arrives that this build does not know — an older client
reading a newer store — kotlinx throws, `ServerStoreSerializer` catches it and returns
`defaultValue`, and the user loses the base URL, the profiles and the pinned models over one field.
The fix is always the same annotation, so the rule is enforced rather than remembered.

Usage: python3 scripts/check_stored_enums.py [--repo-root PATH]
Exit 0 clean, 1 violations.
"""

from __future__ import annotations

import argparse
import re
import sys
from pathlib import Path

STATE = "shared/src/commonMain/kotlin/com/m57/hermescontrol/data/config/ServerStoreState.kt"
SHARED = "shared/src/commonMain/kotlin/com/m57/hermescontrol"

FIELD = re.compile(r"^\s*val\s+(\w+)\s*:\s*(\w+)")
ENUM = re.compile(r"^\s*(?:@\w+\s*)*enum class\s+(\w+)")


def _enum_names(root: Path) -> set[str]:
    names: set[str] = set()
    for path in (root / SHARED).rglob("*.kt"):
        for line in path.read_text(encoding="utf-8").splitlines():
            m = ENUM.match(line)
            if m:
                names.add(m.group(1))
    return names


def check(root: Path) -> list[str]:
    state = root / STATE
    enums = _enum_names(root)
    violations: list[str] = []
    annotated = False
    for line in state.read_text(encoding="utf-8").splitlines():
        if line.strip().startswith("@Serializable(with ="):
            annotated = True
            continue
        m = FIELD.match(line)
        if m:
            name, type_name = m.group(1), m.group(2)
            if type_name in enums and not annotated:
                violations.append(f"{STATE}:{name}")
            annotated = False
        elif line.strip():
            annotated = False
    return violations


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--repo-root", default=Path(__file__).resolve().parent.parent)
    args = parser.parse_args()
    violations = check(Path(args.repo_root))
    for v in violations:
        print(
            f"FAIL {v}: raw enum in the store — annotate it with "
            f"@Serializable(with = <CoercingEnumSerializer>) or an unknown value will reset the store"
        )
    if violations:
        return 1
    print("OK every stored enum decodes leniently")
    return 0


if __name__ == "__main__":
    sys.exit(main())
```

**Verify (RED first — the guard must find the two fields if Task 2 is not done):**

```bash
git stash -- shared/src/commonMain/kotlin/com/m57/hermescontrol/data/config/ServerStoreState.kt
python3 scripts/check_stored_enums.py   # expect FAIL for themePreference and themePreset, exit 1
git stash pop
python3 scripts/check_stored_enums.py   # expect: OK every stored enum decodes leniently
cd scripts && python3 -m unittest test_check_stored_enums   # 3 tests, OK
```

If `check` reports nothing on the first call, the regexes are wrong — fix them before trusting the
green.

**Commit:** `chore(ci): a guard that keeps stored enums lenient`.

## Task 4 — wire the guard into CI

**File:** `.github/workflows/unit.yml`, after the `Check the actual implementations` step:

```yaml
      # A stored enum that decodes strictly resets the whole store on an unknown name; the
      # annotation is the whole fix, so it is checked rather than remembered.
      - name: Check stored enums
        run: |
          python3 scripts/check_stored_enums.py
          cd scripts && python3 -m unittest test_check_stored_enums
```

**Verify:** push and confirm the job lists `Check stored enums` as a step. Locally the same commands
already ran in Task 3.

**Commit:** `ci: run the stored-enum guard on every push`.

## Task 5 — RED: the back slot refuses a second owner

**File (new):** `ui/src/jvmTest/kotlin/com/m57/hermescontrol/ui/nav/BackGestureSlotTest.kt`

```kotlin
package com.m57.hermescontrol.ui.nav

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BackGestureSlotTest {
    @Test
    fun the_first_claim_wins() = assertTrue(BackGestureSlot().claim())

    @Test
    fun a_second_claim_is_refused_while_held() {
        val slot = BackGestureSlot()
        slot.claim()
        assertFalse(slot.claim())
    }

    @Test
    fun releasing_lets_the_next_claim_through() {
        val slot = BackGestureSlot()
        slot.claim()
        slot.release()
        assertTrue(slot.claim())
    }

    @Test
    fun releasing_an_unclaimed_slot_is_harmless() {
        val slot = BackGestureSlot()
        slot.release()
        assertTrue(slot.claim())
    }
}
```

**Verify (must fail to compile):**

```bash
./tools/build.sh :ui:compileTestKotlinJvm --console=plain
```

Expected: `Unresolved reference 'BackGestureSlot'`.

## Task 6 — GREEN: the slot

**File (new):** `ui/src/commonMain/kotlin/com/m57/hermescontrol/ui/nav/BackGestureSlot.kt`

```kotlin
package com.m57.hermescontrol.ui.nav

/**
 * Ownership of the platform's single back-gesture hook.
 *
 * The web has one `popstate` slot. Two installers would silently replace each other and the first
 * screen would lose its back gesture with no error anywhere. Claiming makes that impossible: the
 * second install is refused, and its disposer is a no-op.
 *
 * Not thread-safe on purpose: install and dispose both happen on the UI thread, in composition.
 */
internal class BackGestureSlot {
    private var claimed = false

    fun claim(): Boolean {
        if (claimed) return false
        claimed = true
        return true
    }

    fun release() {
        claimed = false
    }
}
```

**Verify:**

```bash
./tools/build.sh :ui:jvmTest --tests "*BackGestureSlotTest*" --console=plain
```

Expected: 4 tests, `BUILD SUCCESSFUL`.

## Task 7 — use the slot in the wasm actual

**File:** `ui/src/wasmJsMain/kotlin/com/m57/hermescontrol/ui/nav/BackGestureWasmJs.kt`

```kotlin
private val backSlot = BackGestureSlot()

internal actual fun installBackGesture(handler: () -> Boolean): () -> Unit {
    if (!backSlot.claim()) {
        HermesLog.w(TAG, "back gesture already installed; refusing a second owner")
        return {}
    }

    window.history.pushState(null, "", window.location.href)
    window.onpopstate = { _: Event ->
        if (handler()) window.history.pushState(null, "", window.location.href)
    }

    return {
        window.onpopstate = null
        backSlot.release()
    }
}
```

Notes:

- `HermesLog` is in **`:shared`** (`shared/src/commonMain/kotlin/com/m57/hermescontrol/util/HermesLog.kt`)
  with `fun w(tag: String, message: String)` — import `com.m57.hermescontrol.util.HermesLog`.
  `SignOutWasmJs.kt` has no `TAG` to copy; declare it at the top of the file:
  `private const val TAG = "BackGesture"`.
- The disposer stays idempotent enough for the slot: a second call clears an already-cleared
  `onpopstate` and releases an unclaimed slot, which is harmless and covered by Task 5's last test.

**Verify:**

```bash
./tools/build.sh :ui:compileKotlinWasmJs :ui:jvmTest ktlintCheck --console=plain
```

Expected: `BUILD SUCCESSFUL`.

**Commit:** `feat(nav): one owner for the web back slot`.

## Tests and validation

- `:app:testDebugUnitTest --tests "*AuthManagerStoreLoadTest*"` — 2 cases, the load path.
- `:app:testDebugUnitTest --tests "*StoreDecodeTest*"` — 4 cases (2 old, 2 new).
- `:ui:jvmTest` — `BackIntentTest` 4/4 and `BackGestureSlotTest` 4/4.
- `python3 scripts/check_stored_enums.py` — `OK`, and it must FAIL when an annotation is removed.
- `ktlintCheck`, `:ui:compileKotlinWasmJs` — clean.
- Manual: back gesture still works on the phone (same four steps as the #323 plan); a double install
  cannot be triggered by hand anyway — the log line is the evidence.
- **Not covered here:** the device-level cold-start check, parked in issue #324 because it needs an
  emulator or an attached phone.

## How this plan was verified before it was written

Every claim above was checked in the tree, not assumed:

| Claim | Where it was checked | Result |
|---|---|---|
| The web hook is a single `window.onpopstate` slot | `ui/src/wasmJsMain/.../ui/nav/BackGestureWasmJs.kt` (PR #323) | true |
| `EventListener` cannot be implemented from Kotlin/Wasm | compiler: `Non-external type extends external type 'EventListener'` | true, reproduced |
| `@JsFun` is absent from the wasm stdlib | `kotlin-stdlib-wasm-js-2.4.21.klib`, searched for the symbol | absent |
| `AuthPlatform`, `CookiePlatform`, `SecretStore` are public; the platform classes are not | `ui/src/commonMain/.../AuthPlatform.kt:16`, `CookiePlatform.kt:11`, `SecretStore.kt:11`; `AndroidAuthPlatform.kt:18` and `WebAuthPlatform.kt:40` are `internal` | as stated — hence the hand-written fake |
| `ServerStore` takes an injectable dispatcher | `ui/src/commonMain/.../config/ServerStore.kt:30–35` | true |
| The production `DataStore` call shape | `AndroidAuthPlatform.kt:26–34`, `JvmAuthPlatform.kt:26–32` | `DataStoreFactory.create(storage = …, migrations = …)` |
| `HermesLog.w(tag, message)` exists | `shared/src/commonMain/.../util/HermesLog.kt:28` | true |
| `ThemePreference`/`ThemePreset` are `@Serializable` | `data/theme/ThemePreference.kt:10`, `ThemePreset.kt:10` | true |
| `check_stored_enums.py` logic finds the right fields | ran the extraction against the real `ServerStoreState.kt` | flags exactly `themePreference` and `themePreset` |
| CI has a guard-step family to join | `.github/workflows/unit.yml:92–110` | `check_entry_seams`, `check_actuals`, `check_swallowed_exceptions` |
| The pod harness cannot cover the load path | `deploy/test/pod.sh`, `app/src/androidTest/.../e2e/E2eHarness.kt` (seeds through the save API) | true |

Two things remain unproven until code exists, and each task says how to prove it:
the fake platform's `DataStore` actually reads the seeded file (Task 0a's falsification step), and
`BackGestureSlot` refuses the second claim (Task 6's tests).

## Risks and tradeoffs

- **The slot prevents our own double install, not a foreign one.** `window.onpopstate` remains a
  single global; a third-party script could still overwrite it. The real fix is
  `addEventListener("popstate", …)`, which needs a JS shim loaded by `index.html` (Kotlin/Wasm cannot
  build an `EventListener`). That is more moving parts than the risk justifies, and the app loads no
  third-party scripts.
- **A refused install is logged, not thrown.** Throwing would turn a composition-order mistake into a
  dead screen; losing only the *second* back hook is the smaller loss. If the guard ever fires, it is
  a bug to fix, not a state to tolerate.
- **The enum guard is textual.** It reads `ServerStoreState.kt` and the enum declarations in
  `shared`; it will not see an enum nested inside a serializable class. That is deliberate: the
  store's own fields are the surface that resets everything, and a nested enum costs the field, not
  the store.
- **Fallback choice for themes is a product decision.** `SYSTEM` and `DEFAULT` match a new install.
  If a future theme makes a worse fallback, change the object, not the rule.
