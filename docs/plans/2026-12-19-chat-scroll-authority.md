# Chat scroll & layout authority — plan, 2026-12-19

Scope: hermes-pylon client only (UI + tests). No gateway, WS or REST changes.

## Context

Three symptoms reported on the wasm phone preview, 2026-12-19:

1. **Jump on page load.** Screen geometry is built from measured feedback: `topBarHeightPx`, `bannerHeightPx`,
   `composerHeightPx` start at 0 and are filled by `onSizeChanged` after first layout (`ChatScreen.kt:376-381,
   454-455, 663, 676, 801`), then feed the column padding, rail padding, list `contentPadding` and FAB
   `bottomPadding`. Frame 1 draws with zero insets; frame 2 shifts the whole list. On top of that the bottom
   is repaired by three independent paths: `LaunchedEffect(currentSessionId) → jumpToBottom` (`ChatLifecycleEffects.kt:98-102`),
   `onTailChanged → scheduleTailFollow` and its correction pass (`ChatScrollController.kt:196-219`:
   `scrollToBottom`, wait for a layout boundary, wait a frame, `scrollToBottom` again), and the older-page
   anchor restore (`ChatScreen.kt:212-244`).
2. **Stagger while scrolling.** A forward-order `LazyColumn` makes the bottom the far end: tail growth needs
   `scrollToItem(lastIndex)` plus `afterContentPadding` math, and every prepended older page shifts every index,
   so the viewport must be re-anchored after the fact.
3. **Click moves the screen.** Tap sets `showCopyButton`; the copy overlay (`AnimatedVisibility` wrapping a
   32dp `Surface`, `ChatBubble.kt:420-451`) is a layout child of the bubble's `Box`. For short bubbles the Box
   grows by a few dp on tap and shrinks again after the 4 s auto-dismiss; rows below shift and the list scrolls
   under the finger.

Root cause behind 1 and 2: **the scroll position is repaired after layout by several independent coroutines**,
each with its own guard — `programmaticScrolls` counter, `tailFollowGeneration`, `tailFollowJob`,
`LAYOUT_WAIT_TIMEOUT_MS`, `awaitLayoutAfter`, `awaitFrameBeforeRemeasure`, `isAtBottom(tolerance)` viewport math.
Every new feature (send jump, search jump, older anchor, session switch) adds another repair loop.

## Design

One sentence: **the transcript is bottom-anchored by construction, one component owns every scroll change, and
the list sits between chrome that is measured in the same layout pass; nothing inside a row changes row size
after a tap.**

### D1. Bottom-anchored timeline (`reverseLayout`)

- `ChatMessageList` renders with `LazyColumn(reverseLayout = true)` over one ordered list produced by a new
  pure builder, `chatTimelineItems(...)`, tail-first: index 0 is the newest tail item (clarify bubble → thinking
  → streaming → messages last→first), older pages and the loading-older row at the far end.
- "At the bottom" becomes a position test: `firstVisibleItemIndex == 0 && firstVisibleItemScrollOffset == 0`.
  No pixel tolerance, no `viewportEndOffset`/`afterContentPadding` arithmetic, no `isAtBottom(tolerance)`.
- Tail growth while following = exactly one `scrollToItem(0, 0)`. Index 0 rests on the bottom edge by
  construction, so no post-layout correction pass exists.
- Older-page prepend appends at the far end. Visible items keep their indices and offsets → the viewport does
  not move. Anchor capture/restore (`pagingAnchor`, `captureAnchorOffset`, the restore `LaunchedEffect`), the
  layout boundary wait and the second scroll are **deleted**.
- Session switch: the list state is keyed per session
  (`rememberSaveable(currentSessionId, stateSaver = LazyListState.Saver)`), so the fresh state is born at
  index 0 = bottom — zero intermediate frames, no scroll command on open. Returning to a previously visited
  session restores that session's own read position from saved state.
- **Tail-reveal bound:** the `TailGrew` scroll is dispatched from the timeline effect and may land one frame
  after the new row composes. Acceptance bar, stated up front: *existing rows never move downward, and at
  most one row-height shift per tail event* (the new row revealing at the bottom edge). Reveal is instant;
  only the finalize swap of a tall streamed reply may animate.
- One mapping module (`ChatTimeline.kt`) owns list-index ↔ message-index translation and replaces
  `chatListItemCount`; paging triggers, search jumps and the empty-state test read it instead of counting items.

### D2. One scroll authority (intent loop)

`ChatScrollController` stops being a bag of public methods that each launch a coroutine. It becomes a single
consumer of a `Channel<ScrollIntent>` (conflated where safe), with **no follow flag at all**: following is
*derived* continuously — `following ≡ (firstVisibleItemIndex == 0 && firstVisibleItemScrollOffset == 0)` —
never latched. A latched flag would fight the finger: a tail message arriving mid-drag, before a settle event,
would still see `follow = true` and yank the list. Derived position cannot desync; leaving (0, 0) by 1 px
unfollows instantly, returning to exactly (0, 0) re-follows.

| Intent | Effect |
|---|---|
| `TailGrew` | only if the derived position is exactly (0, 0): `scrollToItem(0, 0)` (instant); otherwise **no scroll command** |
| `UserSent` | `animateScrollToItem(0)` |
| `ResumeFollowing` (FAB, sticky bar) | `animateScrollToItem(0)` |
| `JumpToSearch(timelineIndex)` | `scrollToItem(timelineIndex, animated)` |

The `SessionOpened` intent disappears with D1's per-session state key (the list is born at index 0); `follow`
is derived by the controller and the screen (FAB, unread) from the same list position.

- The loop is the **only** caller of `scrollToItem` / `animateScrollToItem`. Therefore: no `programmaticScrolls`
  counter, no generation number, no job cancel/relaunch, no timeout, no frame waits.
- The controller's own scroll must not be reclassified as a user drag: it is issued through
  `listState.scroll {}` inside the consumer, and user drags are observed via `interactionSource`
  interactions — a user drag that ends away from (0, 0) simply makes the derived position non-bottom; no
  settle event is needed to unfollow.
- `isFollowingBottom`, `showFab` and unread stay derived from the same (0, 0) test and `lastSeenKey` (PR #440 rules).
- `ChatLifecycleEffects` and `ChatScreen` send intents and stop launching scroll coroutines; the tail-key
  computation stays where it is and feeds one `TailGrew` intent.
- `ChatScrollableState` (the test seam) shrinks to the primitives this design needs: visible index + offset,
  layout-ready signal, `scrollToItem(index, offset, animated)`, `interactionSource` drags. The
  `awaitLayoutAfter`/`awaitFrameBeforeRemeasure` members disappear.

### D3. Insets from the layout pass, not from measurement feedback

- New `ChatScreenLayout` (custom `Layout` in `ui/.../ui/chat/`) measures once per pass: top chrome slot
  (`PylonTopBar` + connection banner + credential warning + sticky subagent bar), bottom chrome slot
  (composer), the rail, and the transcript. The transcript is placed inside the middle rect with
  `contentPadding` equal to that rect's chrome heights — the same numbers, in the same pass.
- Delete every `onSizeChanged` → state → dp feedback (`topBarHeightPx`, `bannerHeightPx`, `composerHeightPx`,
  `topDp`, `topBarDp`, `bottomDp`). Frame 1 already has the final geometry, so the load shift disappears.
- Glass gradient and fade constants that read top-bar height use placement/provider values computed inside the
  layout (subcomposition or `Modifier.layout`), not a state round-trip.
- Overlay chrome (status pill, FAB, search bar, loading bar) is positioned from the same slot rects and never
  reflows the list.

### D4. Overlays never measure

- The copy button moves into a `Box(Modifier.matchParentSize())` inside the bubble's `Box`; `matchParentSize`
  children do not contribute to the Box's size, so showing/hiding it cannot change the row height. All future
  bubble overlays follow this rule.
- `animateContentSize` stays only for real content changes (streaming text, expand/collapse), never triggered
  by an overlay appearing.

### D5. Delete the debug leftovers

`CHATDIAG` `println`s in `ChatScreen.kt:214,221` and `ChatViewModel.kt:1125` go away with the code that
surrounds them (the paging effect is rewritten in D1/D2).

## Why this is the simpler design

- Position is defined once (index 0, offset 0) instead of being computed with viewport math and corrected after
  layout; tail growth, session open and older prepend become locally obvious.
- One writer of scroll state removes all guard machinery (counter, generation, job, timeout, frame wait) and
  removes the race class between the session-switch jump, tail follow and anchor restore.
- Row geometry is independent of transient overlays by construction.
- Chrome geometry enters the list in the same measure pass it is placed in, so no screen element depends on a
  previous frame's heights.

## Rollout

Slices, each shippable and test-covered. 1 is independent; 2 → 3 land together; 4 is independent of 3 once 2
is in; 5 is cleanup.

1. **Non-measuring copy overlay (D4).** Wrap the copy button (user + assistant bubbles) in `matchParentSize`.
   Test: click a short bubble → row height and list `firstVisibleItemIndex`/offset unchanged; 4 s later unchanged.
2. **Timeline builder + reverse layout (D1).** Add `ChatTimeline.kt` with `chatTimelineItems` and index mapping;
   switch `ChatMessageList` to `reverseLayout = true`; port paging trigger (`firstVisibleItemIndex > 2` becomes
   the distance from the end), search jump and empty-state checks to the mapping. Delete `pagingAnchor`,
   anchor restore, `awaitLayoutAfter` correction pass. Tests: older prepend leaves visible index/offset
   untouched; tail growth while following lands on index 0, offset 0.
   Before this slice lands: run the screenrecord frame-timing capture on the current build to baseline how much
   of the reported stagger is layout repair vs per-row compose cost — bottom-anchoring removes anchor
   corrections, not compose cost, and the credit must be measurable. Also re-evaluate
   `ChatTimelineNoPrefetchStrategy` under `reverseLayout`: prefetch direction flips with the layout, and the
   strategy's no-prefetch rationale (large markdown blocks monopolising the main thread during prefetch) needs
   re-confirmation in the new geometry; scroll smoothness is judged by the frame analysis, not by feel.
3. **Intent loop (D2).** Replace the controller's public API with `send(ScrollIntent)` + the table above; wire
   `ChatLifecycleEffects`, composer send, FAB, sticky bar, search; delete the guard machinery and the
   `LaunchedEffect(currentSessionId)` jump. Tests: full intent table, drag-away holds the anchor under tail
   growth, drag-to-bottom re-follows, session switch is index 0 with `follow = true`.
4. **Layout-pass insets (D3).** Introduce `ChatScreenLayout`; move top/bottom/rail placement into it; delete the
   six state variables and `onSizeChanged` callbacks; pass the middle rect as `contentPadding`. Tests: first
   composition's list placement equals post-layout placement (no inset delta), banner appearing/disappearing
   re-measures in the same pass.
5. **Cleanup.** Delete `CHATDIAG` prints, dead `ChatScrollController` members, stale comments in
   `ChatLifecycleEffects` referencing issue #682 repair loops.

## Files likely to change

- `ui/src/commonMain/kotlin/com/m57/hermescontrol/ui/chat/ChatScreen.kt` — layout, intents, deletes.
- `ui/src/commonMain/kotlin/com/m57/hermescontrol/ui/chat/components/ChatMessageList.kt` — reverse list, timeline items.
- `ui/src/commonMain/kotlin/com/m57/hermescontrol/ui/chat/components/ChatScrollController.kt` — intent loop, shrunk seam.
- `ui/src/commonMain/kotlin/com/m57/hermescontrol/ui/chat/ChatBubble.kt` — `matchParentSize` overlay (user + assistant).
- `ui/src/commonMain/kotlin/com/m57/hermescontrol/ui/chat/components/ChatLifecycleEffects.kt` — intents, remove jump/search coroutines.
- `ui/src/commonMain/kotlin/com/m57/hermescontrol/ui/chat/ChatTimeline.kt` (new) — builder + index mapping.
- `ui/src/commonMain/kotlin/com/m57/hermescontrol/ui/chat/ChatScreenLayout.kt` (new) — one-pass layout.
- Tests: `app/src/test/java/com/m57/hermescontrol/ui/chat/components/ChatScrollControllerTest.kt` (rewritten),
  `app/src/androidTest/java/com/m57/hermescontrol/ui/chat/components/ChatScrollControllerComposeTest.kt`,
  `app/src/androidTest/java/com/m57/hermescontrol/ui/chat/ChatScreenTest.kt`,
  `app/src/test/java/com/m57/hermescontrol/ChatScreenRoboTest.kt`.

## Verification

- Rewritten controller tests cover the intent table and: older prepend never moves the viewport; tail growth
  when unfollowed is a no-op (FAB + unread unchanged); send re-follows; user drag away then drag back;
  session switch resets to bottom.
- Compose test: tap a short bubble → item height and visible index/offset identical before and after.
- Compose test: first frame of a session is placed below the top bar and above the composer (no zero-inset
  frame); toggling the connection banner grows the top slot **over** the list without moving the
  bottom-anchored tail (banner-toggle invariance).
- Compose test: **finalize while scrolled up** — a streamed reply finalizing (streaming slot removed, message
  joined into the keyed list) leaves the first visible item's on-screen position invariant (key anchoring holds).
- Compose test: `lastAnimatedMessageId` typing effect animates only the newest streaming assistant message; a
  finalize while it is not the visible tail does not animate or re-measure any visible row.
- Roborazzi `ChatScreenRoboTest` captures re-recorded only if pixels legitimately change (expected: none beyond
  the removed copy-button inset).
- Gate: `python3 scripts/check_kmp_boundary.py`, CI scripts (`check_ui_declarations`, `check_entry_seams`,
  `check_actuals`, `check_ui_budgets`, `check_percent_escapes`, `check_shape_tokens`, `check_raw_font_sizes`,
  `check_route_scope`), `./tools/build.sh :shared:jvmTest :ui:jvmTest :app:testDebugUnitTest ktlintCheck`.
- Manual: wasm phone preview — open a long session (no first-frame jump), tap messages (no shift), scroll to the
  top fast (no stagger), older page prepend while scrolled up (content stays under the finger), FAB/send.

## Design check

The new controller is a single-writer state machine, small enough for a bounded TLA+ model under
`docs/design/tla/ScrollAuthority.tla` (TLC 1.8.0), following the 2026-12-19 precedent:

- Vars: `follow`, `anchor` (visible index/offset), `items` (tail count, older pages), `sessionGen`.
- Actions: `TailGrow`, `OlderPrepend`, `UserDrag(toIndex)`, `Send`, `Resume`, `SessionSwitch`,
  `ControllerConsumesIntent`.
- Vars: `anchor` (visible index/offset), `items` (tail count, older pages), `sessionGen`. `follow` is **not** a
  variable: it is derived as `anchor = (0, 0)`.
- Invariants: `TailGrowOnlyWhenAtBottom` (**no scroll command executes while the anchor ≠ (0, 0)**),
  `UnfollowedTailLeavesAnchor` (TailGrow away from bottom changes nothing), `OlderPrependLeavesAnchor`,
  `SessionSwitchResets` (fresh state, anchor 0), `OneWriter` (no user-visible scroll outside the consumer).
- Mutations that must fail: scroll on `TailGrow` without the (0, 0) guard; reset anchor on `OlderPrepend`;
  keep the old session's anchor across a session switch.

Outcomes of the check are recorded in this file before slice 2 starts, as the previous plan did.

## Risks and tradeoffs

- **`reverseLayout` flips scroll semantics**: `canScrollForward`/`canScrollBackward`, tests reading
  `firstVisibleItemIndex` and paging triggers ("near top" becomes "near the end of the timeline"). All index
  call sites must go through `ChatTimeline.kt`; the plan lists them so none is ported by feel.
- **Key-anchoring on tail insert:** LazyColumn keeps the previously visible item when a new item is inserted at
  index 0; when following, the controller's `scrollToItem(0, 0)` must still win. Covered by a dedicated test in
  slice 2. While scrolled up, a finalize that removes the streaming slot and joins the keyed list must hold the
  anchor by key — covered by the finalize-while-scrolled-up test.
- **Per-session saved list state:** `rememberSaveable` keyed by session id must not resurrect a stale position
  for a session whose transcript changed underneath (older pages loaded, compaction); the saver stores
  index/offset only, and index 0 is the tail, so the worst case is a restored position pointing past the
  current first item — verify the state clamps (LazyListState does) and add a test for restore-after-trim.
- **`matchParentSize` overlay:** the overlay is a sibling of the bubble surface inside a Box; it is not clipped
  and stays out of measurement. Confirm the bubble's `clip` stays on the Surface, not the Box.
- **Custom layout:** must honour RTL, `imePadding`, navigation bars and the 78 dp rail gutter; keep `Scaffold`
  semantics (`HermesScaffold` still hosts snackbars) — the new layout replaces only the inner placement Box.
- **Roborazzi baselines** may shift by the removed 8 dp copy-button offset; treat any other pixel diff as a bug.
- **Not in scope:** persisting a read position per session (would be an explicit `JumpToItem` intent), unread
  badge design (already derived), gateway notification rendering (tracked separately as issue #444).
