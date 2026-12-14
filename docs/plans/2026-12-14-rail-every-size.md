# The rail on every width

**Goal:** the session rail is composed in the chat screen at every window size — phone portrait included —
and never silently renders nothing.

**Non-goal:** changing what the rail does (switch, pin, rename, delete, reorder, archive) or making the
Sessions route redundant.

**Verified before writing** (main at `971a9603`, re-verified on `4b13b38e` — #402 — on 2026-12-15; every row below
still held):

| Claim | How it was checked |
|---|---|
| The rail is 64 dp wide, items 56 dp | `RailWidth = 64.dp`, `ItemWidth = RailWidth - 8.dp` in `SessionRail.kt` |
| The gate is width ≥ 840 dp, or ≥ 600 dp with a fine pointer | `chatLayoutMode()` in `shared/.../ChatLayoutMode.kt` |
| Five tests pin that gate | `ChatLayoutModeTest` — `a_phone_gets_a_drawer`, `a_wide_window_gets_the_rail`, `the_breakpoint_belongs_to_the_rail`, `width_alone_is_not_enough_with_a_finger`, `unknown_width_falls_back_to_the_drawer` |
| Chat leaves drawer gestures on, and they respond **anywhere** on the screen, not at the edge | `HermesScaffold` is called without `drawerGesturesEnabled` (default `true`); `Navigation.kt` passes `gesturesEnabled = open || controller.enabled` to `ModalNavigationDrawer`, which makes the whole content draggable |
| Nothing in chat imposes a minimum transcript width | no `widthIn(min…)` / `requiredWidth` under `ui/chat` |
| Empty and Loading both render nothing | `SessionRail`: the empty branch draws only for `Unavailable`, then `return`s |
| The rail is composed conditionally, in one place | `ChatScreen.kt:465` — `if (layoutMode == ChatLayoutMode.RAIL)` |
| `chatLayoutMode` appears 10 times across 3 files; `rememberFinePointer` twice | `grep -rn` over `ui/src shared/src` |
| The old websocket mapper is unused in production | `railSessions(` matches only its declaration and `RailSessionsTest` |

## Decisions

- **DECIDED 2026-12-14: one mode.** The rail is composed at every width; `ChatLayoutMode`, `chatLayoutMode()`
  and `rememberFinePointer()` are deleted. Reason: at 64 dp it is an icon strip, not the "300-odd dp list"
  the KDoc still argues about — a 360 dp phone keeps 296 dp of transcript, which is more than the drawer
  gives back.
- **DECIDED 2026-12-14 (revised same day by the user): drawer gestures stay exactly as they are.** Chat
  keeps the default `drawerGesturesEnabled = true`, so the drawer still opens from a horizontal drag
  anywhere on screen — including across the rail. Reason: the user reconsidered and wants the drag; message
  swipes are a separate, later decision, not something this plan clears the way for. Mechanism verified in
  code: `gesturesEnabled = drawerState.currentValue == Open || gestureController.enabled` goes straight to
  `ModalNavigationDrawer`, which makes the whole content draggable — never an edge gesture.
- **DECIDED 2026-12-14: absence gets a body.** `Empty` and `Loading` draw a muted strip ("No sessions",
  skeleton rows); only then may the rail return early. Reason: today a slow load and an empty account look
  identical to "the feature was removed" — that is the bug the user hit.
- **DECIDED 2026-12-14: the sessions list stays a route.** The rail is a switcher beside the transcript; the
  Sessions screen stays the full-length list with search and paging. No second list inside chat.

## Phase 1 — always composed

- Extract the split into one stateless composable, `ChatSplitLayout(rail: RailUiModel, onRailEvent, content)`,
  which owns the `Row`, the rail and the transcript slot — and composes the rail unconditionally. `ChatScreen`
  passes its existing column as `content`.
- Remove the `chatLayoutMode` gate from `ChatScreen`.
- Delete `ChatLayoutMode.kt`, `ChatLayoutModeUi.kt` and `ChatLayoutModeTest.kt`.

**Why the extraction, not just deleting the `if`:** `ChatViewModel(environment, resolver, startCleanup, …)` has
no test double in the tree, and `ChatScreen` needs a live one. A test that renders the whole screen would
either mock a dozen collaborators or not exist. The seam makes the visibility rule testable with a
`RailUiModel` and nothing else — and it is the same seam a future movable/hideable rail needs.

**Acceptance**

- `:shared:jvmTest` and `:ui:jvmTest` green, with no reference to `chatLayoutMode` left (`grep -r` returns
  nothing).
- A new compose test, `RailAtEveryWidthTest`, renders `ChatSplitLayout` (not `ChatScreen`) at 360×800,
  700×800 and 1280×900 dp with one seeded row, asserting `rail_item_<id>` exists in all three. The row must
  be seeded: with zero rows the rail draws its empty strip and the item tag never appears, which would make
  the test pass for the wrong reason. RED before the change at 360 and 700, GREEN after.
- `:ui:compileKotlinWasmJs` green.

## Phase 2 — a body instead of nothing

- `SessionRail`: `Empty` draws a muted, non-interactive strip; `Loading` draws two skeleton rows; the
  `Unavailable` pill keeps its retry affordance.
- `ChatViewModel.applyRailUpdate(Loaded)`: log the row count and the derived status at info level, so a
  suppressed rail is visible in the console.

**Acceptance**

- `SessionRailStateTest` (new): 0 rows + `Empty` → the strip's text node exists; 0 rows + `Loading` →
  skeleton nodes exist; 0 rows + `Unavailable` → retry node exists; rows > 0 → the rail body, no strip.
- A `ChatRailTest` case asserts the logged line for a zero-row success. (The log is the observable; the
  rail's status is already asserted.)

## Phase 3 — coexistence, not arbitration

No gesture configuration changes. The rail is added under a drawer that keeps its screen-wide drag, so the
work is proving the rail does not steal it:

- The rail's items use tap and long-press only (no horizontal drag handlers), so a horizontal drag that
  starts on the rail still reaches the drawer.
- The rail's vertical scrolling stays vertical: a vertical drag inside the rail must not open the drawer and
  must not be eaten by the reorder handle unless a long-press started it.

**Acceptance**

- `RailDrawerCoexistenceTest` (new): composes `ModalNavigationDrawer` + `HermesScaffold` + `ChatSplitLayout`
  under a `LocalDrawerGestureController`, with one seeded row. A horizontal drag starting inside the rail
  opens the drawer (asserted through `DrawerState.currentValue`), and a vertical drag inside the rail scrolls
  the list with the drawer still closed. This harness is ~30 lines and does not need a view model.
- Manual: on the phone viewport, the drag still opens the drawer from the rail, the transcript and the top
  bar.

**Acceptance**

- `:ui:jvmTest` green.
- Manual, by the user: on a phone viewport, a rightward swipe starting on the rail scrolls or does nothing
  but never opens the drawer; the top-bar menu still opens it.

## Phase 4 — delete what the gate left behind

- `railSessions(raw)` (the websocket row mapper) and its tests are removed; `railSessionOf(SessionInfo)` is
  the only mapper.
- The `session.list` RPC stays only if something else needs the handshake; otherwise the send in
  `loadSessions()` goes and the REST refresh is the sole trigger. Verify with a runtime log before deleting.

**Acceptance**

- `grep -r railSessions(` returns nothing outside git history.
- `:shared:jvmTest` green; `check_ui_declarations` and `check_swallowed_exceptions` still pass.

## Phase 5 — proof

- `:ui:jvmTest`, `:shared:jvmTest`, `:ui:ktlintCheck`, `:ui:compileKotlinWasmJs`, six repo guards.
- Preview server on 8080 rebuilt from the branch; the user looks at 411×900 and 1440×900 and judges the
  pixels. My screenshots are evidence, not acceptance.

## Out of scope, recorded so it is not lost

- **A hideable, repositionable rail.** The user wants it later: collapse it away, and move it to another
  edge. This plan keeps a fixed left rail and builds it as one composable with one placement owner
  (`ChatScreen`), so moving it later is a placement parameter, not a rewrite.
- **Message swipes.** Transcript swipe gestures (reply, actions) belong to a separate PR, and that PR will
  have to negotiate with the drawer's screen-wide drag — a decision deliberately not taken here.

## Risks

- **320 dp phones** get a 296→256 dp transcript. Mitigation: the rail is 64 dp and the composer wraps; if it
  reads badly at 320, shrink the rail to 56 dp rather than reintroducing a breakpoint.
- **Vertical space** with the keyboard open: the rail is `fillMaxHeight` inside the chat body, so it shortens
  with the composer. Nothing scrolls off — the rail body is a `LazyColumn`.
- **RTL/German layout direction:** the rail uses `start` padding, the drawer edge is physical left in
  Material. Accepted: the app ships LTR today; the rail's placement follows layout direction, the drawer's
  follows the platform.
- **The `Empty` strip could be mistaken for a loading state.** Mitigation: different copy and a different
  alpha; both are asserted.
