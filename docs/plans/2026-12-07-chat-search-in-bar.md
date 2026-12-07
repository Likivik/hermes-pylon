# Chat search moves into the top bar, and the menu gets icons

## Goal

Two changes to the chat top bar, both from the phone screenshot:

1. Menu rows carry leading icons.
2. Search stops being an expandable row under the bar. Picking it turns the bar itself into the search
   field, Telegram-style. One trailing × does both jobs — clear while there is text, close while there
   is none — and the system back closes search.

## Verified context

- The bar's actions are now `ChatTopBarActions` (`ui/.../chat/components/ChatTopBarActions.kt`), added in
  #332: kebab plus menu with New session / Search / Refresh. Its `isSearchActive` branch made the kebab
  morph into a close button — that branch dies in this change, because search owns its own exit now.
- Search today renders **below** the bar: `AnimatedVisibility` at `ChatScreen.kt:504` wrapping
  `SearchBarRow` (`:519`), which lives in `ui/.../chat/components/ChatSearchBar.kt`.
  `SearchBarRow` has exactly one caller (this one) and no test references it.
- `SearchBarRow` today shows **four** controls after the text: match counter, up, down, close — plus an
  inline clear × inside the field, enabled only when non-empty. Two clear-ish buttons; the plan merges
  them into one.
- The bar's title slot is supplied by `HermesScaffold(title = …)` at `ChatScreen.kt:361`; the search UI
  goes there, so it inherits the bar's height and paddings instead of inventing its own.
- Icons exist for every row and control: `HermesIcon.Add`, `.Search`, `.Refresh`, `.Close`,
  `.KeyboardArrowUp`, `.KeyboardArrowDown` (`HermesIcon.kt:25,107,102,46`).
- `HermesSymbol(icon, modifier, size = 24.dp, tint, filled, contentDescription)` — verified, so a 20 dp
  row icon is a named argument, not a wrapper `Box`. `DropdownMenuItem` takes `leadingIcon`.
- Strings already exist for every label used here: `content_desc_new_chat`, `chat_action_search`,
  `content_desc_refresh`, `chat_search_placeholder`, `chat_clear_search_desc`, `chat_close_search_desc`,
  `chat_prev_match_desc`, `chat_next_match_desc`. **No new string is needed.**
- **No `BackHandler` is used anywhere in `ui/`** (`grep` returns nothing), so system-back is new
  behaviour and its availability on common code must be proven, not assumed — see Task 5.

## Architecture

The bar has two modes, and one composable owns each:

- **Browsing**: title + kebab.
- **Searching**: search field fills the title slot, kebab hidden, one × at the end.

The search query state does not move: `setSearchQuery`/`clearSearch` and the match indices stay in
`ChatViewModel`. Only the input's home changes, which is why highlighting in the message list keeps
working untouched.

## Tasks

### Task 1 — failing tests for the menu

Rewrite `app/src/test/java/com/m57/hermescontrol/ui/chat/components/ChatTopBarActionsTest.kt`:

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
        isRefreshing: Boolean = false,
        onNewSession: () -> Unit = {},
        onSearch: () -> Unit = {},
        onRefresh: () -> Unit = {},
    ) {
        compose.setContent {
            HermesControlTheme {
                ChatTopBarActions(
                    isRefreshing = isRefreshing,
                    onNewSession = onNewSession,
                    onSearch = onSearch,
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

        compose.onNodeWithTag("chat_actions_new_session").assertExists()
        compose.onNodeWithTag("chat_actions_search").assertExists()
        compose.onNodeWithTag("chat_actions_refresh").assertExists()
    }

    @Test
    fun searchFiresTheSearchCallback() {
        var searches = 0
        setActions(onSearch = { searches++ })

        compose.onNodeWithTag("chat_actions_button").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("chat_actions_search").performClick()

        assertEquals(1, searches)
    }

    @Test
    fun refreshIsNotClickableWhileRefreshing() {
        setActions(isRefreshing = true)

        compose.onNodeWithTag("chat_actions_button").performClick()
        compose.waitForIdle()

        compose.onNodeWithTag("chat_actions_refresh").assertIsNotEnabled()
    }
}
```

Run: `./tools/build.sh :app:testDebugUnitTest --tests "*ChatTopBarActionsTest*"`
Expected: **FAIL** — no parameter `onSearch`, no `isRefreshing` without `isSearchActive`.

### Task 2 — the menu, with icons

In `ChatTopBarActions.kt`: drop `isSearchActive` and `onToggleSearch`, add `onSearch`, and give every
item a leading icon:

```kotlin
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.content_desc_new_chat)) },
                leadingIcon = { HermesSymbol(icon = HermesIcon.Add, contentDescription = null, size = 20.dp) },
                onClick = { expanded = false; onNewSession() },
                modifier = Modifier.testTag("chat_actions_new_session"),
            )
```

…same shape for Search (`HermesIcon.Search`, `onSearch`) and Refresh (`HermesIcon.Refresh`). The button
is a plain kebab again — no state, no close glyph, so its `onClick` is just `expanded = true` and its
description is always "More actions".

Run the same command. Expected: 4 tests, 0 failures.

Commit: `feat(chat): the actions menu carries icons`.

### Task 3 — failing tests for the search field

New `app/src/test/java/com/m57/hermescontrol/ui/chat/components/ChatSearchBarTest.kt`:

```kotlin
    @Test
    fun clearEmptiesTheQueryAndKeepsSearchOpen() {
        var query = "wasm"
        var closed = 0
        setSearchBar(queryProvider = { query }, onQueryChange = { query = it }, onClose = { closed++ })

        compose.onNodeWithTag("chat_search_clear").performClick()

        assertEquals("", query)
        assertEquals(0, closed)
    }

    @Test
    fun clearOnAnEmptyQueryClosesSearch() {
        var closed = 0
        setSearchBar(onClose = { closed++ })

        compose.onNodeWithTag("chat_search_clear").performClick()

        assertEquals(1, closed)
    }

    @Test
    fun theCounterShowsPositionAndTotalOnlyWhenThereIsATerm() {
        setSearchBar(matchCount = 3, currentIndex = 1)

        compose.onNodeWithTag("chat_search_counter").assertDoesNotExist()

        setSearchBar(query = "wasm", matchCount = 3, currentIndex = 1)
        compose.onNodeWithTag("chat_search_counter").assertExists()
    }
```

Full file uses the same Robolectric header as Task 1 and a `setSearchBar(...)` helper that renders
`ChatSearchBar` inside `HermesControlTheme`, with a mutable `query` state.

Run: expected **FAIL** — unresolved `ChatSearchBar`.

### Task 4 — rewrite the bar-shaped search input

Replace `SearchBarRow` in `ChatSearchBar.kt` with:

```kotlin
@Composable
fun ChatSearchBar(
    searchQuery: String,
    onQueryChange: (String) -> Unit,
    searchMatchCount: Int,
    currentMatchIndex: Int,
    onNavigateUp: () -> Unit,
    onNavigateDown: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        CompactSearchInput(          // now takes a focusRequester and a testTag
            value = searchQuery,
            onValueChange = onQueryChange,
            modifier = Modifier.weight(1f).focusRequester(focusRequester),
            isError = searchQuery.isNotEmpty() && searchMatchCount == 0,
        )
        if (searchQuery.isNotEmpty()) {
            Text(/* "n/total" as today */, modifier = Modifier.testTag("chat_search_counter"))
            IconButton(onClick = onNavigateUp, enabled = searchMatchCount > 0, …) { … }
            IconButton(onClick = onNavigateDown, enabled = searchMatchCount > 0, …) { … }
        }
        IconButton(
            onClick = { if (searchQuery.isEmpty()) onClose() else onQueryChange("") },
            modifier = Modifier.testTag("chat_search_clear"),
        ) {
            HermesSymbol(
                icon = HermesIcon.Close,
                contentDescription =
                    stringResource(
                        if (searchQuery.isEmpty()) {
                            Res.string.chat_close_search_desc
                        } else {
                            Res.string.chat_clear_search_desc
                        },
                    ),
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
```

Two details that matter:

- **The inline clear × inside the field is removed.** Leaving it there would ship two buttons that look
  identical and do different things on the same row.
- **The description changes with the action**, so a screen reader says "Clear search" or "Close search"
  and the visible control never lies about what a tap does.

Run the tests. Expected: green. Then delete `SearchBarRow` (no other callers).

Commit: `feat(chat): one search field with one exit`.

### Task 5 — put it in the bar

`ChatScreen.kt`:

1. In `title = { … }`, branch on the state:

```kotlin
        title = {
            if (state.isSearchActive) {
                ChatSearchBar(
                    searchQuery = state.searchQuery,
                    onQueryChange = { viewModel.setSearchQuery(it) },
                    searchMatchCount = state.searchMatchIndices.size,
                    currentMatchIndex = state.currentSearchMatchIndex,
                    onNavigateUp = { viewModel.navigateSearchMatch(-1) },
                    onNavigateDown = { viewModel.navigateSearchMatch(1) },
                    onClose = { viewModel.clearSearch() },
                )
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) { /* unchanged title */ }
            }
        },
```

2. In `actions = { … }`, render the kebab only when not searching:

```kotlin
        actions = {
            if (!state.isSearchActive) {
                ChatTopBarActions(
                    isRefreshing = state.railRefreshing,
                    onNewSession = { viewModel.createNewSession() },
                    onSearch = { viewModel.toggleSearch() },
                    onRefresh = { viewModel.refreshSessions() },
                )
            }
        },
```

3. Delete the whole `AnimatedVisibility(visible = state.isSearchActive, …)` block at `:504-531` and the
   `SearchBarRow` import.

`onSearch` keeps calling `toggleSearch()`; it only ever runs while the bar is in browse mode, so it can
only turn search on.

Verify: `./tools/build.sh :ui:compileKotlinJvm` → `BUILD SUCCESSFUL`.

Commit: `refactor(chat): search is the top bar, not a row under it`.

### Task 6 — system back closes search

Try the multiplatform handler first:

```kotlin
import androidx.compose.ui.backhandler.BackHandler
…
    BackHandler(enabled = state.isSearchActive) { viewModel.clearSearch() }
```

placed **inside** the chat content, so it is the innermost handler and wins over the drawer's.

**Prove it compiles before relying on it**: `./tools/build.sh :ui:compileKotlinJvm :ui:compileKotlinWasmJs`.
If the import is unresolved on this Compose version, do not fake it — add a tiny `expect/actual`
(`closeOnBack(enabled, onBack)`: `androidx.activity.compose.BackHandler` on Android, no-op on wasm) and
say so in the commit. Back is an Android affordance; the browser has its own gesture and must not be
hijacked.

Commit: `feat(chat): back closes search`.

### Task 7 — look at it

Rebuild the bundle and serve it (pod flow in AGENTS.md), then at 390×844:

- kebab → menu shows **three rows with icons**;
- pick Search → bar becomes the field, kebab gone, keyboard up, cursor in the field;
- type a term → counter and arrows appear, matches highlight;
- × with text clears but stays; × again (now empty) closes; system back also closes;
- no layout jump: the bar keeps its height, the message list does not shift twice.

Capture the menu and the search state. Commit the plan as
`docs/plans/2026-12-07-chat-search-in-bar.md` with the work.

## Tests / validation

```bash
./tools/build.sh ktlintCheck :ui:compileKotlinJvm :ui:compileKotlinWasmJs \
  :app:compileDebugAndroidTestKotlin :app:testDebugUnitTest --console=plain
python3 scripts/check_ui_declarations.py
python3 scripts/check_ui_budgets.py
```

`check_ui_declarations.py` matters here: `ChatSearchBar` replaces a component that is deleted, and the
guard fails on an uncalled one.

## Risks and open questions

- **Bar height**: the search field has a 40 dp minimum and the bar is ~56 dp. If the field grows the bar,
  confirm on the screenshot rather than in the preview.
- **Autofocus and the keyboard** on wasm: `requestFocus` should raise the IME on Android; on iOS Safari
  it may not without a user gesture. The tap on the menu item *is* the gesture, so it should carry
  through — verify on the phone, not the desktop.
- **Search no longer covers the rail**: the old row sat below the bar and spanned the content; the new
  field occupies the title slot only. The rail is still filtered by the same query, so the visual result
  is the same — but if the rail is meant to show "N results", that is a separate decision.
- **`toggleSearch()` semantics**: it flips. If any future caller renders the search entry while search
  is already active, it would close it. Acceptable now; a `startSearch()` on the view model would be
  cleaner if a second caller appears.
- **Two clear buttons must not come back**: the field's inline × is deleted deliberately. A reviewer
  adding "a clear button for convenience" would recreate the exact confusion this task removes.
