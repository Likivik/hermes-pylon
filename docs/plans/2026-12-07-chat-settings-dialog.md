# Chat settings as the fourth menu item

## Goal

The chat top bar's menu gains one row — **Chat settings** — that opens a dialog with the settings that
change how the chat screen behaves, without leaving the conversation.

## Verified context

- The menu is `ChatTopBarActions` (`ui/.../chat/components/ChatTopBarActions.kt`): kebab plus rows for
  New Chat, Search, Refresh, each with a leading glyph and a `chat_actions_*` test tag.
- Every setting the dialog needs is already one value: `ChatPrefs` (`shared/.../data/config/ChatPrefs.kt`)
  — `fontScale`, `typingEffectEnabled`, `typingDelayMs`, `reasoningVisibility`, `toolVisibility`,
  with `normalized()` and the font-scale stops owned by the type itself.
- One reader (`AuthManager.chatPrefsFlow`) and one writer (`authStore.updateChatPrefs { }`) exist.
  `ChatScreen.kt:157` already collects that flow, so no new state plumbing is needed.
- The settings page renders these as `ChatSection(...)` — **fully parameterised, no view model inside**
  (`ui/.../settings/components/AppearanceSection.kt:196`), called once from `SettingsSubPages.kt:126`.
- `ChatSection` wraps its rows in `SectionCard`. Reusing it inside a dialog would nest a card in a
  dialog surface, so the plan splits the rows from the card instead of duplicating them.
- `PylonDialog` (`ui/.../common/PylonDialog.kt:29`) is the owner of dialog shells: it takes
  `confirmLabel`, `onConfirm`, optional `icon`, `title`, and a `content` slot. A settings dialog is a
  "Done"-only dialog: confirm dismisses.
- Strings `action_done` and `settings_sec_chat` exist; only the dialog title is new.
- `HermesIcon.Tune` exists (`HermesIcon.kt:121`), which is the settings-with-sliders glyph rather than
  the gear used by the global settings screen.
- `SettingsSwitchRow` / `SettingsChoiceRow` accept a `modifier`, so a test seam is a tag away.

## Architecture

`ChatSection` becomes two things with one owner each:

- **`ChatSettingsControls(...)`** — the five controls, no card, no title. This is what both the settings
  page and the dialog render.
- **`ChatSection(...)`** — `SectionCard { ChatSettingsControls(...) }`, unchanged for the settings page.

`ChatSettingsDialog` is then a shell: `PylonDialog` with a scrollable `ChatSettingsControls` inside, fed
by `ChatPrefs` and writing through `updateChatPrefs`. The dialog cannot drift from the settings page,
because there is only one copy of the rows.

## Tasks

### Task 1 — the string

One key, all five locale files under `ui/src/commonMain/composeResources/`:

```xml
    <string name="chat_settings_title">Chat settings</string>
```

### Task 2 — split the section (no behaviour change)

In `AppearanceSection.kt`:

1. Rename the current body of `ChatSection` to `fun ChatSettingsControls(...)` keeping **every**
   parameter it has today except none are dropped — the signature is already view-model free.
2. `ChatSection(...)` keeps its signature and becomes:

```kotlin
@Composable
fun ChatSection(/* same parameters */) {
    SectionCard {
        ChatSettingsControls(/* forward every parameter */)
    }
}
```

3. Add test tags while the rows are being touched, one per control:
   `chat_settings_font_scale`, `chat_settings_typing_effect`, `chat_settings_typing_delay`,
   `chat_settings_reasoning`, `chat_settings_tools`. Pass them as `modifier = Modifier.testTag(...)`
   into the existing row composables; do not add tags inside `SettingsSwitchRow` itself.

Verify: `./tools/build.sh :ui:compileKotlinJvm`. The settings page must look identical — this task moves
braces, nothing else.

Commit: `refactor(settings): the chat rows are a component, the card is a wrapper`.

### Task 3 — the dialog

New `ui/.../chat/components/ChatSettingsDialog.kt`:

```kotlin
@Composable
fun ChatSettingsDialog(
    prefs: ChatPrefs,
    onUpdate: ((ChatPrefs) -> ChatPrefs) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    PylonDialog(
        onDismissRequest = onDismiss,
        title = stringResource(Res.string.chat_settings_title),
        icon = HermesIcon.Tune,
        confirmLabel = stringResource(Res.string.action_done),
        onConfirm = onDismiss,
        modifier = modifier,
    ) {
        Column(
            modifier =
                Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState())
                    .testTag("chat_settings_dialog"),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            ChatSettingsControls(
                chatFontScale = prefs.fontScale,
                onChatFontScaleChange = { scale -> onUpdate { it.copy(fontScale = scale) } },
                typingEffectEnabled = prefs.typingEffectEnabled,
                onTypingEffectEnabledChange = { on -> onUpdate { it.copy(typingEffectEnabled = on) } },
                typingEffectDelayMs = prefs.typingDelayMs,
                onTypingEffectDelayMsChange = { ms -> onUpdate { it.copy(typingDelayMs = ms) } },
                reasoningVisibility = prefs.reasoningVisibility,
                onReasoningVisibilityChange = { v -> onUpdate { it.copy(reasoningVisibility = v) } },
                toolVisibility = prefs.toolVisibility,
                onToolVisibilityChange = { v -> onUpdate { it.copy(toolVisibility = v) } },
                onReset = { onUpdate { ChatPrefs() } },
                isDefault = prefs == ChatPrefs(),
            )
        }
    }
}
```

The `max = 420.dp` is deliberate: at a 1.5 font scale the rows are taller than the phone, and a dialog
that cannot scroll hides its own last setting.

Tests — `app/src/test/java/com/m57/hermescontrol/ui/chat/components/ChatSettingsDialogTest.kt`,
Robolectric header as in the neighbouring tests:

1. `theDialogShowsEveryChatSetting` — `chat_settings_dialog` exists, and the five tags exist.
2. `flippingTheTypingSwitchWritesThePrefs` — click `chat_settings_typing_effect`, assert the transform
   produced `typingEffectEnabled = false` from a `true` prefs value.
3. `theDelayRowIsHiddenWhileTheEffectIsOff` — with `typingEffectEnabled = false`,
   `chat_settings_typing_delay` does not exist.
4. `resetWritesTheDefaults` — click the reset row, assert the transform result equals `ChatPrefs()`.

The tests assert **the transform's output**, not a mutable field: the dialog is stateless, and that is
the property worth pinning.

Commit: `feat(chat): a dialog for the chat's own settings`.

### Task 4 — the fourth row, and the screen wiring

`ChatTopBarActions`: add `onChatSettings: () -> Unit` and a fourth `DropdownMenuItem` after Refresh:

```kotlin
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.chat_settings_title)) },
                leadingIcon = { HermesSymbol(icon = HermesIcon.Tune, contentDescription = null, size = 20.dp) },
                onClick = {
                    expanded = false
                    onChatSettings()
                },
                modifier = Modifier.testTag("chat_actions_settings"),
            )
```

Sharp edge: `Res.string.chat_settings_title` is used both as the menu label and the dialog title on
purpose — the row and the thing it opens must say the same words.

`ChatScreen`:

1. `var showChatSettings by rememberSaveable { mutableStateOf(false) }` beside the other screen state.
2. Pass `onChatSettings = { showChatSettings = true }` to `ChatTopBarActions`.
3. After the scaffold's content, inside the same composable:

```kotlin
        if (showChatSettings) {
            ChatSettingsDialog(
                prefs = chatPrefs,
                onUpdate = { transform -> authStore.updateChatPrefs(transform) },
                onDismiss = { showChatSettings = false },
            )
        }
```

`chatPrefs` is the flow `ChatScreen` already collects, so the controls repaint the moment a value is
written, and the message list picks the change up through the same flow.

Tests: extend `ChatTopBarActionsTest` — the menu shows `chat_actions_settings`, and tapping it calls
`onChatSettings` once.

Commit: `feat(chat): chat settings from the top bar`.

### Task 5 — look at it

Rebuild, serve, screenshot at 390×844:

- the menu has four rows, the last one is Chat settings;
- the dialog opens over the conversation, scrolls, and Done closes it;
- moving the font scale changes bubble text **while the dialog is still open** — that is the live-flow
  proof, not a claim;
- at a large system font the dialog still scrolls rather than clipping its last row.

## Tests / validation

```bash
./tools/build.sh ktlintCheck :ui:compileKotlinJvm :ui:compileKotlinWasmJs \
  :app:compileDebugAndroidTestKotlin :app:testDebugUnitTest --console=plain
python3 scripts/check_ui_declarations.py
python3 scripts/check_ui_budgets.py
python3 scripts/check_actuals.py
```

`check_ui_declarations.py` will fail if `ChatSettingsControls` is called only from the dialog or only
from the page — it must be called from both, which is the point.

## Risks and open questions

- **A settings dialog can grow without limit.** Today it holds five controls; the next chat setting must
  either fit this dialog or be argued as a separate screen. The scroll is a safety net, not a licence.
- **Two entry points, one writer**: the page and the dialog both write `ChatPrefs`. They cannot disagree
  because both read `chatPrefsFlow`; a future writer that bypasses `updateChatPrefs` would break that.
- **The reset row inside a dialog** is destructive-ish without being styled as such. If it ever deletes
  more than preferences, it needs the destructive treatment, not a text button.
- **Keyboard**: the dialog has no text field, so no IME inset handling is needed. Adding one later means
  adding the inset modifier the gateway delete dialog already carries.
