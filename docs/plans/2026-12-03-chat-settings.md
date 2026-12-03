# Chat settings Implementation Plan

> **For Hermes:** Use subagent-driven-development skill to implement this plan task-by-task.

**Goal:** the three chat settings change what they claim on every target, the theme is wired once instead of once per platform, and `Settings → Chat` is a page worth using.

**Architecture:** one `ThemeState` read-model behind the `AuthManager` flows, consumed by every platform entry through one composable; one `ChatPrefs` read-model over the existing flat `ServerStoreState` fields (no on-disk change); one `ChatFontScale` application point at chat-content level, with the two bubble-level wrappers removed so the scale cannot apply twice.

**Tech Stack:** Kotlin Multiplatform, Compose Multiplatform (Android + wasmJs), kotlinx.serialization `ServerStore`, Ktor client, JUnit4, `runComposeUiTest`.

---

## Corrected findings (the previous draft of this plan had three wrong rows)

| # | Fact | Where |
|---|---|---|
| 1 | `ChatFontScale { }` **does** have call sites: two, one per bubble. `WithoutChatFontScale { }` already wraps code blocks. The slider is not dead — it scales message text only. | `ui/chat/ChatBubble.kt:257`, `:413`, `ui/chat/MarkdownText.kt:120` |
| 2 | **The browser build applies nothing.** The wasm entry hard-codes `ThemePreference.DARK` and passes no scale, preset or dynamic colour, so on `:8445` the slider is inert. Android collects all four flows. | `ui/src/wasmJsMain/.../ui/Main.kt:142` vs `app/src/main/java/com/m57/hermescontrol/MainActivity.kt:41-48` |
| 3 | Applying the scale at screen level **without** removing the bubble wrappers double-scales (1.5² = 2.25). | same as 1 |
| 4 | Theme settings live in **four** separate `StateFlow`s, and each platform entry re-collects them by hand. That is exactly how wasm drifted. | `AuthManager.kt:123-133` |
| 5 | The stop list exists **twice**: `AuthManager.kt:49` and `InMemoryAuthStore.kt:194`. | both files |
| 6 | Typing delay bounds live in the composable (`valueRange = 10f..100f`, `steps = 8`) and in two label strings. Keep 10–100; do not invent 8–120. | `AppearanceSection.kt:307-308` |
| 7 | Typing effect **is** wired and works (`ChatScreen:627` → `ChatMessageList:124,153`). | verified |
| 8 | `SettingsUiState` defaults disagree with the store (effect off vs on); only `load()` hides it. | `SettingsViewModel.kt:51-52`, `ServerStoreState.kt:25` |
| 9 | `SettingsUiState.isSaved` has **zero readers anywhere** — not even the gateway form. Delete the field. | `grep` across `ui/` and `app/` |
| 10 | Strings must be added to **10 files**: `ui/src/commonMain/composeResources/values{,-ar,-ja,-ko,-zh}/strings.xml` **and** `ui/src/androidMain/res/values{,-ar,-ja,-ko,-zh}/strings.xml`. | both trees exist |
| 11 | A density-math contract already exists (`effectiveChatDensity`). Task 3 adds a *separate* application-point test; keep them apart — one covers the arithmetic, the other covers where it is applied. | `app/src/test/java/com/m57/hermescontrol/theme/ChatFontScaleTest.kt` |

---

## Task 1 — One theme state, four flows collapsed

**Objective:** a single object every entry can consume, so no platform can forget a field again.

**Files:**
- Create: `shared/src/commonMain/kotlin/com/m57/hermescontrol/data/config/ThemeState.kt`
- Modify: `ui/src/commonMain/kotlin/com/m57/hermescontrol/data/local/AuthManager.kt:123-133`
- Test: `app/src/test/java/com/m57/hermescontrol/data/local/ThemeStateTest.kt`

```kotlin
data class ThemeState(
    val preference: ThemePreference = ThemePreference.SYSTEM,
    val preset: ThemePreset = ThemePreset.DEFAULT,
    val useDynamicColors: Boolean = false,
    val chatFontScale: Float = 1.0f,
)
```

**Step 1 — failing test** (`app/src/test/java/com/m57/hermescontrol/data/local/ThemeStateTest.kt`): call the pure function with four flows and assert the emitted value tracks the scale only:

```kotlin
val prefs = MutableStateFlow(ThemePreference.DARK)
val preset = MutableStateFlow(ThemePreset.DEFAULT)
val dynamic = MutableStateFlow(false)
val scale = MutableStateFlow(1.0f)
val state = combineThemeState(prefs, preset, dynamic, scale).first()
assertEquals(1.0f, state.chatFontScale)

scale.value = 1.3f
assertEquals(1.3f, combineThemeState(prefs, preset, dynamic, scale).first().chatFontScale)
```

`AuthManager` is an `object` with no injection point — the existing tests `mockkObject` it, which would stub away the very `combine` under test. So the combine is a **pure function** (`Flow` in, `Flow<ThemeState>` out), unit-testable without any store, and `AuthManager.themeState` is one line over it.

**Step 2 — run:** `./gradlew :app:testDebugUnitTest --tests "*ThemeStateTest*"` → FAIL (function does not exist).

**Step 3 — implement:** `fun combineThemeState(preference, preset, useDynamicColors, chatFontScale): Flow<ThemeState>` with `distinctUntilChanged()`, then `val themeState: StateFlow<ThemeState>` in `AuthManager` built from it; keep the four old flows as delegating views so no call site breaks in this task.

**Step 4 — run again** → PASS.

**Step 5 — commit:** `refactor(theme): one ThemeState instead of four flows`

---

## Task 2 — Wire the wasm entry (the actual browser defect)

**Objective:** the phone build gets the same theme wiring as Android.

**Files:**
- Create: `ui/src/commonMain/kotlin/com/m57/hermescontrol/ui/common/HermesThemedRoot.kt`
- Modify: `ui/src/wasmJsMain/kotlin/com/m57/hermescontrol/ui/Main.kt:142`, `app/src/main/java/com/m57/hermescontrol/MainActivity.kt:41-48`

```kotlin
@Composable
fun HermesThemedRoot(
    themeState: StateFlow<ThemeState> = AuthManager.themeState,
    content: @Composable () -> Unit,
) {
    val theme by themeState.collectAsState()
    HermesControlTheme(
        themePreference = theme.preference,
        useDynamicColors = theme.useDynamicColors,
        themePreset = theme.preset,
        chatFontScale = theme.chatFontScale,
        content = content,
    )
}
```

**Step 1 — failing test** (`ui/src/commonTest/kotlin/com/m57/hermescontrol/ui/common/HermesThemedRootTest.kt`): compose the root with `MutableStateFlow(ThemeState(preference = LIGHT, chatFontScale = 1.3f))` and assert, inside `content`, that `LocalThemePreference.current == LIGHT` and `LocalChatFontScale.current == 1.3f`. Today the wasm entry passes neither, so this test is the contract the entry has to satisfy.

**Step 2 — run** `./gradlew :app:testDebugUnitTest --tests "*HermesThemedRootTest*"` → FAIL.

**Step 3 —** place the composable and switch both entries to it; Android keeps its `Surface` inside the new wrapper.

**Step 4 — run again** → PASS.

**Step 5 — red/green on the real target:** on the current build, open `:8445`, set the slider to 150%, capture that nothing changes. Apply the task, rebuild, capture the same screen changing. Both screenshots go in the PR — this is the only proof the browser target moved.

**Step 6 — commit:** `fix(theme): apply the stored theme on the browser build too`

---

## Task 3 — One application point for the font scale

**Objective:** the scale applies exactly once, to messages and composer, and to nothing else.

**Files:**
- Modify: `ui/.../ui/chat/ChatBubble.kt` (remove `ChatFontScale { }` at 257 and 413)
- Modify: `ui/.../ui/chat/ChatScreen.kt` (wrap message list + composer)
- Test: `ui/src/commonTest/kotlin/com/m57/hermescontrol/ui/chat/ChatFontScaleApplicationTest.kt` (create; this is the source set where `runComposeUiTest` already works — `CmpProofTest`, `FilesScreenTest`)

**Step 1 — failing test** (compose, not a source grep): render one assistant bubble at `chatFontScale = 1.5f` and assert the text node's height is ~1.5× its height at `1.0f`, not ~2.25×. That assertion fails the moment a screen-level wrapper is added while the bubble wrappers remain.

**Step 2 — run** `./gradlew :ui:jvmTest --tests "*ChatFontScaleApplicationTest*"` → FAIL.

**Step 3 — move the wrapper:** `ChatFontScale { ChatMessageList(...); ChatComposer(...) }`. Nothing else needs wrapping: the rail and top bar sit outside that block, so they already render at system scale. Delete the two bubble-level wrappers; leave `MarkdownText`'s code-block opt-out alone.

**Step 4 — run again** → PASS; then 85% vs 150% screenshots on `:8445`.

**Step 5 — commit:** `fix(chat): apply the font scale once, to messages and composer`

---

## Task 4 — One `ChatPrefs`, one stop list

**Objective:** stop threading three loose values through five files, without touching the persisted JSON.

**Files:**
- Create: `shared/src/commonMain/kotlin/com/m57/hermescontrol/data/config/ChatPrefs.kt`
- Modify: `AuthManager.kt:49, 729-741`, `InMemoryAuthStore.kt:194` (delete its copy)
- Test: `app/src/test/java/com/m57/hermescontrol/data/local/ChatPrefsTest.kt`

```kotlin
data class ChatPrefs(
    val fontScale: Float = 1.0f,
    val typingEffectEnabled: Boolean = true,
    val typingDelayMs: Int = 30,
) {
    fun normalized(): ChatPrefs =
        copy(
            fontScale = FONT_SCALE_STOPS.minBy { kotlin.math.abs(it - fontScale) },
            typingDelayMs = typingDelayMs.coerceIn(MIN_DELAY_MS, MAX_DELAY_MS),
        )

    companion object {
        val FONT_SCALE_STOPS = listOf(0.85f, 1.0f, 1.15f, 1.3f, 1.5f)
        const val MIN_DELAY_MS = 10
        const val MAX_DELAY_MS = 100
    }
}
```

**Why a read-model and not a reshaped store:** `ServerStoreState` is the persisted JSON. Nesting these fields would change the on-disk shape for every existing install, which is a compatibility surface, not a code-style question. The better design here is one canonical persisted shape plus one in-code value type that owns the rules — so `ChatPrefs` is a view with `normalized()` as the single place bounds live, and the serializer never changes. That is a design decision, not an effort shortcut: the wrong direction would be leaving the rules scattered across the slider, the store, and two stop lists.

**One write path.** All three settings go through `AuthManager.updateChatPrefs { }`; the individual setters become one-line wrappers so no call site changes in this task:

```kotlin
fun updateChatPrefs(transform: (ChatPrefs) -> ChatPrefs) {
    val next = transform(getChatPrefs()).normalized()
    serverStore.update { it.copy(chatFontScale = next.fontScale, typingEffectEnabled = next.typingEffectEnabled, typingDelayMs = next.typingDelayMs) }
}
```

**Step 1 — failing tests**, two of them:
- `ChatPrefs(fontScale = 0.9f, typingDelayMs = 500).normalized()` → `(0.85f, 100)`.
- `updateChatPrefs` is the only writer: `onTypingEffectEnabledChange(false)` and `onTypingDelayChange(7)` both land normalised in `getChatPrefs()` (delay clamps to 10), with `AuthManager` mocked only at `serverStore`.

**Step 2 — run** `--tests "*ChatPrefsTest*"` → FAIL.

**Step 3 — implement**, delete the duplicated stop list, route every setter through `updateChatPrefs`, make the slider read `MIN_DELAY_MS..MAX_DELAY_MS` instead of literals.

**Step 4 — run** → PASS; `grep -rn "0.85f, 1.0f" ui/src` returns one hit.

**Step 5 — commit:** `refactor(chat): one ChatPrefs, one write path, one stop list`

---

## Task 5 — Rebuild the Chat settings page

**Objective:** the page states what each control does, previews it while you drag, and can be undone.

**Files:**
- Create: `ui/.../ui/settings/components/ChatSettingsSection.kt`
- Modify: `SettingsSubPages.kt:104-137`, `SettingsViewModel.kt` (add `onResetChatPrefs`); delete `ChatSection` from `AppearanceSection.kt:216-333`
- Strings: the 10 files from finding 10, one commit

```
Chat
├── Text size            [85 100 115 130 150]  + preview line rendered at that scale
├── Streaming
│   ├── Typing effect    [switch]
│   └── Speed            [10–100 ms, visible only when the switch is on]
└── Reset chat settings  (text button, disabled when everything is already default)
```

**Step 1 — failing test:** `SettingsViewModelTest` — `onResetChatPrefs()` writes `ChatPrefs()` to the store and the state, and the reset action reads disabled afterwards.

**Step 2 — run** → FAIL.

**Step 3 — implement** the section and the reset action.

**Step 4 — run** → PASS; then on the phone: preview updates while dragging, speed slider appears/disappears without a gap, reset disables itself.

**Step 5 — what is tested and what is not:** the reset action and the preview's *source of truth* are covered by the ViewModel test; the preview's live redraw while dragging is a Compose-presentation behaviour on a canvas target, so it is accepted by the 390×844 screenshot gate, not by an assertion. Say so in the PR instead of implying a test exists.

**Step 6 — commit:** `feat(settings): a chat page that shows what it changes`

---

## Task 6 — Collapse the mirrored state, delete the dead one

**Objective:** `SettingsUiState` stops mirroring the store field by field, and a field nobody reads disappears.

**Files:**
- Modify: `SettingsViewModel.kt` (`SettingsUiState`, every chat setter), `SettingsChatPage` (reads `state.chatPrefs`)

**Step 1 — failing test** (`SettingsViewModelTest`): with a store at defaults, `SettingsUiState().chatPrefs == ChatPrefs()` — this fails today, because the state's `typingEffectEnabled` defaults to `false` while the store says `true`. That mismatch is the whole reason the mirror is a liability.

**Step 2 — run** → FAIL.

**Step 3 — replace the three mirrored fields** with `val chatPrefs: ChatPrefs = ChatPrefs()` in `SettingsUiState`; `load()` fills it from `AuthManager.getChatPrefs()`; setters call `updateChatPrefs` and copy the result into the state. Delete `isSaved` and its writes (no reader anywhere).

**Step 4 — run** → PASS; `grep -rn "isSaved" ui/src app/src` → zero hits.

**Step 5 — commit:** `chore(settings): one state field for chat prefs, and delete isSaved`

---

## Validation gates (from AGENTS.md; no others)

1. `./gradlew :app:testDebugUnitTest :ui:jvmTest :shared:jvmTest` — the app gate caught the last regression; `:ui:jvmTest` is where the Task 2 and Task 3 compose tests actually run, and `:shared:jvmTest` covers anything that moves into `shared/`.
2. `./gradlew ktlintCheck` **standalone**, never combined with compile tasks (AGP 9 implicit-dependency failure); `--rerun-tasks` when you need a real run.
3. Dev bundle, with the box constraint recorded: the daemon dies at `:ui:wasmJsBrowserDevelopmentWebpack` under memory pressure. Use
   `./gradlew :ui:wasmJsDevelopmentExecutableDistribution --console=plain -Dorg.gradle.workers.max=2 -Dorg.gradle.jvmargs=-Xmx2560m`
   with Chromium closed.
4. Phone check on `https://serenity.oryx-galaxy.ts.net:8445` at 390×844: 85% and 150% screenshots of the same message; rail and top bar unmoved.
5. PR body carries the before/after screenshots from Tasks 2 and 3.

## Risks

- **Double scaling** is the whole reason Task 3 exists; the height assertion guards it, a source grep does not.
- **`combine` emits intermediate states** — `distinctUntilChanged()` or the theme recomposes twice per change.
- **wasm store timing:** `AuthManager` is initialised above the composition in `Main.kt`; if the store is empty on the first frame the app paints at defaults and corrects on the first emission. Do not block the first frame on I/O.
- **Strings:** a missing locale is a build failure, not a fallback.
- **Shared rendering:** `ChatMessageList` is also composed by `SessionRailRoboTest.kt:212` and `SessionRailScreenshotTest.kt:166`, and `ChatBubble` by `ReasoningCardPlacementTest.kt:21` and `BubbleWidthContainerTest.kt:92`. At scale 1.0 nothing moves, but Task 3 must keep all four green — if any of them sets a scale, it now depends on the screen-level wrapper instead of the bubble.

## Checked against the AGENTS.md engineering principles

**TDD** — every task opens with a failing test that is *behavioural*: `combineThemeState` wiring (1), provider values inside the root (2), text height at 1.5× not 2.25× (3), normalisation + single write path (4), reset (5), state-equals-store (6). Two gates are deliberately not tests and say so: the browser before/after screenshots (2, 3) and the drag preview (5).

**Best design over effort** — the plan changes shape where the shape is wrong: one root instead of per-platform wiring, one application point instead of two wrappers, one write path instead of five setters, one `ChatPrefs` instead of three loose values plus two stop lists. The one place it keeps the existing shape (flat persisted fields) is argued as the better design, not as the cheaper one, and the argument is in the task.

**Unify where it makes sense** — unified: theme entry, font-scale application point, stop list, write path, settings state. Deliberately **not** unified: the two string trees (`composeResources` and Android `res`) are a build-system requirement, not a duplicated decision; and the two typing-effect render sites in `ChatMessageList` handle different cases (last-but-streaming vs a streaming placeholder), so they stay two call sites behind one `typingDelayMs` source.

## Out of scope

The activity-display setting itself (Compact Worklog / Transparent Stream / Final answer only) — it gets its own field when it gets its screen, not before; per-message collapse; markdown rendering; composer chip visibility.
