# Chat top bar: three icons into one menu

## Goal

Replace the chat screen's three top-right icons with one kebab button whose menu holds the same
actions, so the title stops competing for space at phone width.

## Verified context (not assumed)

- The three icons are **not** all in `ChatScreen`. Two are: search (`ChatScreen.kt:426`) and new
  session (`:439`). The third is drawn by `HermesScaffold`: `HermesScaffold.kt:194` renders a refresh
  `IconButton` whenever `onRefresh != null`, tagged `refresh_button`.
- The rail does **not** draw a refresh button. Its only refresh glyph is the
  "sessions unavailable" placeholder (`rail/SessionRail.kt:143`), which appears when loading failed.
- `HermesScaffold` gates **both** refresh behaviours on that same callback: the bar icon at `:194` and
  the `PullToRefreshBox` at `:233`. Passing `null` removes both, which is why this plan adds **no
  scaffold parameter** — the earlier draft's `showRefreshAction` flag is gone.
- Chat is the only screen that loses pull-to-refresh, and its content is a message list: pulling there
  mostly fires while scrolling up through history, not to re-list sessions.
- An E2E helper clicks `refresh_button` by tag
  (`app/src/androidTest/java/com/m57/hermescontrol/e2e/E2eHarness.kt:330`). Moving the icon breaks it
  unless the helper opens the menu first.
- A vertical-dots icon already exists (`HermesIcon.kt:91 MoreVert("more_vert")`); `MaterialSymbol`
  is already used in this bar for the search glyph.
- Menu pattern to copy: `achievements/AchievementsScreen.kt:173` — `DropdownMenu` + `DropdownMenuItem`
  with `enabled` and a `testTag`.

## Architecture

One composable owns the bar's right side: a button plus its anchored menu. While search is active the
button stops being a menu and becomes "close search", because a hidden exit from a mode is a trap.
Chat stops passing a refresh callback to the scaffold, so the menu becomes the single entry point for
refresh and the shared scaffold is not touched at all.

## Tasks

### Task 1 — strings

Add **one** key to all five locale files under `ui/src/commonMain/composeResources/`
(`values`, `values-ar`, `values-ja`, `values-ko`, `values-zh`) — that is the tree `Res.string`
resolves from; `androidMain/res` is legacy and unused by the UI:

```xml
    <string name="chat_action_more">More actions</string>
```

`content_desc_new_chat` ("New Chat") and `content_desc_refresh` ("Refresh") already exist and are
reused; do not add near-duplicates.

Do not invent translations: if a locale file exists without these, add the English text and leave a
`<!-- TODO -->` note only if that file already does that for other keys. If it does not, add English.

### Task 2 — failing test

New file `app/src/test/java/com/m57/hermescontrol/ui/chat/components/ChatTopBarActionsTest.kt`:

```kotlin
package com.m57.hermescontrol.ui.chat.components

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.m57.hermescontrol.theme.HermesControlTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi", application = android.app.Application::class)
class ChatTopBarActionsTest {
    @get:Rule
    val compose = createComposeRule()

    private fun setActions(
        isSearchActive: Boolean = false,
        isRefreshing: Boolean = false,
        onToggleSearch: () -> Unit = {},
        onNewSession: () -> Unit = {},
        onRefresh: () -> Unit = {},
    ) {
        compose.setContent {
            HermesControlTheme {
                ChatTopBarActions(
                    isSearchActive = isSearchActive,
                    isRefreshing = isRefreshing,
                    onToggleSearch = onToggleSearch,
                    onNewSession = onNewSession,
                    onRefresh = onRefresh,
                )
            }
        }
    }

    @Test
    fun menuIsClosedUntilTheButtonIsTapped() {
        setActions()

        compose.onNodeWithTag("chat_actions_refresh").assertDoesNotExist()
    }

    @Test
    fun theButtonOpensTheMenu() {
        setActions()

        compose.onNodeWithTag("chat_actions_button").performClick()
        compose.waitForIdle()

        compose.onNodeWithTag("chat_actions_refresh").assertExists()
        compose.onNodeWithTag("chat_actions_new_session").assertExists()
        compose.onNodeWithTag("chat_actions_search").assertExists()
    }

    @Test
    fun anItemFiresOnceAndClosesTheMenu() {
        var calls = 0
        setActions(onRefresh = { calls++ })

        compose.onNodeWithTag("chat_actions_button").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("chat_actions_refresh").performClick()
        compose.waitForIdle()

        assertEquals(1, calls)
        compose.onNodeWithTag("chat_actions_refresh").assertDoesNotExist()
    }

    @Test
    fun refreshIsNotClickableWhileRefreshing() {
        var calls = 0
        setActions(isRefreshing = true, onRefresh = { calls++ })

        compose.onNodeWithTag("chat_actions_button").performClick()
        compose.waitForIdle()

        // Clicking a disabled item throws instead of reporting zero calls, so assert the state.
        compose.onNodeWithTag("chat_actions_refresh").assertIsNotEnabled()
        assertEquals(0, calls)
    }

    @Test
    fun whileSearchIsActiveTheButtonClosesSearchInsteadOfOpeningTheMenu() {
        var toggles = 0
        setActions(isSearchActive = true, onToggleSearch = { toggles++ })

        compose.onNodeWithTag("chat_actions_button").performClick()

        assertEquals(1, toggles)
        compose.onNodeWithTag("chat_actions_refresh").assertDoesNotExist()
    }
}
```

Run: `./tools/build.sh :app:testDebugUnitTest --tests "*ChatTopBarActionsTest*"`
Expected: **FAIL** — `Unresolved reference 'ChatTopBarActions'`.

### Task 3 — the component

New file `ui/src/commonMain/kotlin/com/m57/hermescontrol/ui/chat/components/ChatTopBarActions.kt`:

```kotlin
package com.m57.hermescontrol.ui.chat.components

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.m57.hermescontrol.generated.resources.Res
import com.m57.hermescontrol.generated.resources.chat_action_close_search
import com.m57.hermescontrol.generated.resources.chat_action_more
import com.m57.hermescontrol.generated.resources.chat_action_new_session
import com.m57.hermescontrol.generated.resources.chat_action_search
import com.m57.hermescontrol.generated.resources.content_desc_refresh
import com.m57.hermescontrol.ui.icons.HermesIcon
import com.m57.hermescontrol.ui.icons.HermesSymbol
import org.jetbrains.compose.resources.stringResource

/**
 * The chat top bar's right-hand controls, collapsed into one button.
 *
 * Three icons competed with the title at phone width. The menu keeps every action one tap away.
 * While search is active the button is not a menu: it closes search, because a mode whose exit is
 * hidden behind the thing that opened it is a trap.
 */
@Composable
fun ChatTopBarActions(
    isSearchActive: Boolean,
    isRefreshing: Boolean,
    onToggleSearch: () -> Unit,
    onNewSession: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }

    Box(modifier = modifier) {
        IconButton(
            onClick = {
                if (isSearchActive) {
                    onToggleSearch()
                } else {
                    expanded = true
                }
            },
            modifier = Modifier.testTag("chat_actions_button"),
        ) {
            HermesSymbol(
                icon = if (isSearchActive) HermesIcon.Close else HermesIcon.MoreVert,
                contentDescription =
                    stringResource(
                        if (isSearchActive) {
                            Res.string.chat_action_close_search
                        } else {
                            Res.string.chat_action_more
                        },
                    ),
            )
        }

        DropdownMenu(
            expanded = expanded && !isSearchActive,
            onDismissRequest = { expanded = false },
        ) {
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.chat_action_new_session)) },
                onClick = {
                    expanded = false
                    onNewSession()
                },
                modifier = Modifier.testTag("chat_actions_new_session"),
            )
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.chat_action_search)) },
                onClick = {
                    expanded = false
                    onToggleSearch()
                },
                modifier = Modifier.testTag("chat_actions_search"),
            )
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.content_desc_refresh)) },
                onClick = {
                    expanded = false
                    onRefresh()
                },
                enabled = !isRefreshing,
                modifier = Modifier.testTag("chat_actions_refresh"),
            )
        }
    }
}
```

Typed icons, not string names: `HermesIcon.MoreVert` and `HermesIcon.Close` both exist, so the
component cannot ask the font for a glyph that is not in it. `MaterialSymbol` stays where string
names are genuinely dynamic.

Run the same command. Expected: 5 tests, 0 failures.

Commit: `feat(chat): one top-bar button instead of three icons`.

### Task 4 — wire the chat screen

In `ui/src/commonMain/kotlin/com/m57/hermescontrol/ui/chat/ChatScreen.kt`:

1. Delete both lines from the `HermesScaffold` call:

```kotlin
        onRefresh = { viewModel.refreshSessions() },
        isRefreshing = state.railRefreshing,
```

   Removing the callback removes the icon **and** the pull gesture on this screen only; every other
   screen keeps both.
2. Replace both `IconButton` blocks in `actions = { … }` (the search toggle at `:425-437` and the add
   button at `:439-446`) with:

```kotlin
            ChatTopBarActions(
                isSearchActive = state.isSearchActive,
                isRefreshing = state.railRefreshing,
                onToggleSearch = { viewModel.toggleSearch() },
                onNewSession = { viewModel.createNewSession() },
                onRefresh = { viewModel.refreshSessions() },
            )
```

3. Remove imports the deleted block no longer needs; let `ktlintFormat` do it, then `ktlintCheck`.

Verify: `./tools/build.sh :ui:compileKotlinJvm` → `BUILD SUCCESSFUL`.

Commit: `refactor(chat): the top bar has one action button`.

### Task 5 — the E2E helper

`app/src/androidTest/java/com/m57/hermescontrol/e2e/E2eHarness.kt:330` clicks `refresh_button`, which
no longer exists on chat. Change `refreshSessions` to open the menu first:

```kotlin
        composeRule.onNodeWithTag("chat_actions_button", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("chat_actions_refresh", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()
```

Keep the settle loop. If another screen's E2E uses `refresh_button`, leave that path alone — this
helper is chat-only; check callers before renaming anything.

Verify: `./tools/build.sh :app:compileDebugAndroidTestKotlin` → `BUILD SUCCESSFUL`.

Commit: `test(e2e): refresh reaches the chat bar through its menu`.

### Task 6 — look at it

Rebuild the bundle, serve it, and capture at 390×844 (the pod flow in AGENTS.md):

```bash
./tools/build.sh :ui:wasmJsBrowserDevelopmentWebpack
```

Copy the link output **and** `ui/build/processedResources/wasmJs/main/` into the served directory —
skipping the resources is what produced the favicon/icon 404s earlier. Then open the chat, tap
`chat_actions_button`, screenshot with the menu open, and confirm:

- three icons are gone, one kebab is present;
- the menu lists New session, Search, Refresh;
- while search is open the button shows a close glyph and exits search.

## Tests / validation

Per task, then one final gate:

```bash
./tools/build.sh ktlintCheck :ui:compileKotlinJvm :ui:compileKotlinWasmJs \
  :app:compileDebugAndroidTestKotlin :app:testDebugUnitTest --console=plain
```

and the guards, which a new file can trip:

```bash
python3 scripts/check_ui_declarations.py
python3 scripts/check_ui_budgets.py
```



#### Where this plan gets committed

`.hermes/plans/` is ignored (`.gitignore:17`). When this plan is executed, copy it to
`docs/plans/2026-12-07-chat-topbar-overflow-menu.md` and commit it with the work, the way
`docs/plans/2026-12-06-gradle-ktlint-task-wiring.md` was. A plan that only exists in an ignored
directory is invisible to the next reader.

## Risks and open questions

- **Losing pull-to-refresh on chat** is deliberate. If it turns out to be missed, the fix is not to
  re-add the callback — it is to decide whether the rail should own a visible refresh control, which
  is a design question about the rail, not a flag on the scaffold.
- **Search toggle inside a menu** is one tap more than today when starting a search. Accepted.
- **Menu placement**: `DropdownMenu` anchors to the button's box; on a narrow bar it can extend past
  the right edge. Check the screenshot, not the preview.
- **Chat settings (next step)** becomes a fourth item with a separator, and opens a dialog — no shape
  change to this component.
- **Test tags**: `chat_actions_*` are new names; do not reuse `refresh_button` for the menu item or the
  E2E becomes ambiguous across screens.
- **Popup menus and Robolectric**: menu content is composed in a popup window. If the tags are not
  reachable in the Robolectric tree, do not abandon the tests — assert the button's own state
  (`onNodeWithTag("chat_actions_button")` plus the semantics) and cover the menu behaviour in the
  phone capture from Task 6. Prove reachability in Task 2 before writing the remaining assertions.
