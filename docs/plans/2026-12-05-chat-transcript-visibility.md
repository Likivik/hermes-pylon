# Hide the machine's working: reasoning and tool activity

**Status:** plan, third revision. One PR.

## The problem

The transcript shows everything the agent did: a `🧠 Reasoning` card per turn and a `ToolBubble` per
tool call. On a phone that is most of the screen, and none of it is the answer.

## Decisions

- **Default `COLLAPSED` for both.** Nothing is lost; the noise goes.
- **Global, not per-chat.**
- **Two settings, not one.** Reasoning is the model's thinking; tool activity is what it executed.

## Shape

```kotlin
enum class ChatItemVisibility { SHOWN, COLLAPSED, HIDDEN }

ChatPrefs(
    reasoningVisibility: ChatItemVisibility = ChatItemVisibility.COLLAPSED,
    toolVisibility: ChatItemVisibility = ChatItemVisibility.COLLAPSED,
    …
)
```

`COLLAPSED` is today's behaviour, but it is **not** free: `ReasoningCard` (`MessageCards.kt:92`) and
`ToolBubble` (`ChatBubble.kt:2176`) each keep `expanded` in their own `remember`. `SHOWN` means
"expanded initially", which neither card can express — both take a parameter.

## The design decision that removes most of the work

The first two drafts filtered the message list before composition. That is the wrong seam, and it is
why they needed paragraphs about `rowKeys`, `searchMatchIndices`, `chatListItemCount` and a search
exception.

**Suppress inside the item instead.** The list stays whole; an item that should not be seen composes
nothing.

- `ChatMessageList`'s `LazyColumn` has **no `verticalArrangement`** — spacing lives in each bubble's
  own padding, so an item that emits nothing leaves no gap.
- `rowKeys`, `searchMatchIndices`, `chatListItemCount` and both `state.messages.size` call sites stay
  correct **by construction**, because the list never changes.
- Search needs no exception at all: it matches `USER`/`ASSISTANT` content only
  (`ChatSearchController.kt:22`), so nothing that can be hidden can hold a match.

The cost is honest: hidden items still occupy a slot in the lazy list and compose once (empty), and
"item exists" no longer means "row is visible". Both are cheaper than an index-mapping layer that four
separate counts must agree with.

## One function, not three

```kotlin
enum class Fold { OPEN, FOLDED, NONE }
enum class ToolMode { NONE, PROGRESS, CARD }

data class MessagePresentation(
    val bubble: Boolean,        // false → the item renders nothing
    val reasoning: Fold,        // NONE → no reasoning card
    val tool: ToolMode,         // NONE → nothing, PROGRESS → one line, CARD → the bubble
)

fun presentationFor(message: ChatMessage, prefs: ChatPrefs): MessagePresentation
```

One pure function, one table of cases, in `shared/.../ui/chat/TranscriptPresentation.kt` — beside
`TranscriptMerge.kt`, the existing precedent for chat logic that tests in `:shared:jvmTest`.

Rules:

| Message | Condition | Result |
|---|---|---|
| `ASSISTANT` | content blank, reasoning `HIDDEN`, not streaming | `bubble = false` |
| `ASSISTANT` | otherwise | `bubble = true`, `reasoning = OPEN · FOLDED · NONE` |
| `TOOL` | `HIDDEN` and running | `tool = PROGRESS` — one line, never silence |
| `TOOL` | `HIDDEN` and finished | `tool = NONE` |
| `TOOL` | `SHOWN` / `COLLAPSED` | `tool = CARD`, fold per setting |
| `SYSTEM`, `USER` | always | `bubble = true`, no reasoning |

`SYSTEM` is untouched on purpose: approvals live in `SystemBubble` (`ChatBubble.kt:589–645`) on a
`SYSTEM` message (`ChatServerRequests.kt:274`), so no setting can hide a pending approval. That is a
property of the design, not an exception in code — and it still gets a test.

## Persistence: one mapping, not five copies

The failure both reviews found is structural. `AuthManager.getChatPrefs()`/`updateChatPrefs()` and
`SettingsViewModel.currentChatPrefs()`/`onResetChatPrefs()`/`save()` each rebuild `ChatPrefs` field by
field. A new field added to the data class persists **nothing** and says nothing.

Fix the shape, not the five sites:

```kotlin
fun ServerStoreState.toChatPrefs(): ChatPrefs
fun ServerStoreState.withChatPrefs(prefs: ChatPrefs): ServerStoreState
```

Both live in `ChatPrefs.kt`, both list every field exactly once, and every caller becomes one line.
The round-trip test is then `assertEquals(prefs, state.withChatPrefs(prefs).toChatPrefs())` — a
whole-object comparison that fails the day someone adds a field and forgets one side, which is exactly
the bug the five copies were hiding.

Both new `ServerStoreState` fields need **defaults**: `ServerStore` decodes with
`ignoreUnknownKeys = true` (`ServerStore.kt:134`) and `ServerStoreMigration` uses
`currentData.copy(...)` (`:97`), so old blobs and migrations carry the defaults. No migration code.
`ChatItemVisibility` stays a plain enum — kotlinx serialises it without annotation, and a future custom
serial name would need a decoder for values already on disk.

## Files

- `shared/.../data/config/ChatPrefs.kt` — enum, two fields, and the two mapping functions.
- `shared/.../data/config/ServerStoreState.kt` — two flat fields with defaults.
- `shared/.../ui/chat/TranscriptPresentation.kt` *(new)* — the rules.
- `ui/chat/components/MessageCards.kt` — `ReasoningCard(initiallyExpanded = …)`.
- `ui/chat/ChatBubble.kt` — `ToolBubble(initiallyExpanded, mode = …)`; `AssistantBubble` carries the
  reasoning fold; the item root returns early when `bubble == false`.
- `ui/chat/components/ChatMessageList.kt` — compute the presentation per item and pass it down. No
  filtering, and no changes to keys, counts or indices.
- `data/local/AuthManager.kt:753–780`, `ui/settings/SettingsViewModel.kt:395–465` — collapse onto the
  mapping functions; three comments that read "the three chat settings" get corrected.
- `data/local/AuthStore.kt` (44 members), `AuthManagerAuthStore.kt`, `InMemoryAuthStore.kt` — two
  getters and two setters each. `InMemoryAuthStore` keeps flat fields (`:41–43`) and has no
  `ChatPrefs` view, so the accessors are the only contract the settings screen can use on desktop and
  web.
- `ui/settings/components/AppearanceSection.kt:~300` — two `SingleChoiceSegmentedButtonRow`s, the same
  control the theme picker already uses at `:87`. No new component, no new dependency.

## Tasks

### Task 1 — The rules (RED)

**File:** `shared/src/commonTest/.../ui/chat/TranscriptPresentationTest.kt` — one test per row of the
table above, including `a_running_tool_keeps_one_line_when_hidden` and
`an_answer_with_no_visible_text_renders_nothing`.

**Run:** `./tools/build.sh :shared:jvmTest --tests "*TranscriptPresentationTest*"` → FAILED.

### Task 2 — Implement the rules

Write `presentationFor` and the three small types. No Compose, no platform imports.

### Task 3 — One mapping, and the round trip

Add the fields and the two mapping functions; rewrite the five call sites onto them. Test:
`assertEquals(prefs, state.withChatPrefs(prefs).toChatPrefs())` with every field set to something other
than its default.

### Task 4 — Cards take the fold

`initiallyExpanded` on both cards, default `false`, so existing call sites and goldens are unaffected.
Compose test: `OPEN` shows the body without a tap, `FOLDED` does not.

### Task 5 — Apply in the item

`ChatMessageList` computes `presentationFor(message, prefs)`; the item returns early when
`bubble == false`; `ChatBubble` passes the folds to `AssistantBubble`/`ReasoningCard` and to
`ToolBubble`. `ToolMode.PROGRESS` renders the header plus the `progressPreview` line only.

### Task 6 — Settings UI

Two segmented rows under "What the chat shows", labels in all five locales, existing type roles, no
new literal sizes.

### Task 7 — Gate

```bash
./tools/build.sh :ui:jvmTest :shared:jvmTest ktlintCheck --console=plain
./tools/build.sh :app:testDebugUnitTest --console=plain      # background; no golden should move
python3 scripts/check_raw_font_sizes.py
```

**Exit criteria:** every table row has a passing test and at least one failed before the change; the
round-trip test compares whole objects; `SHOWN` is expanded without a tap; no golden re-recorded.

## Risks

- **Empty items.** A suppressed message still composes once and still counts in `chatListItemCount`.
  That is deliberate — it is what keeps keys, match indices and scroll math intact — so a future
  reader must not "optimise" it back into a filter.
- **A running tool under `HIDDEN`** shows one progress line (`progressPreview`, `ChatBubble.kt:2225`),
  because `isThinking` is not guaranteed for a tool-only turn. Pinned by its own test.
- **`ReasoningCard`'s header is hardcoded English** ("Reasoning · 13 steps"). Pre-existing; it will sit
  beside newly localised labels and look like a regression.
- **`HIDDEN` for tools changes what the transcript records.** The default stays `COLLAPSED` for that
  reason, and the settings description should say what is being hidden rather than leave it to
  discovery.

## Out of scope

- Per-chat overrides.
- Hiding tool output separately from the tool call.
- Anything the gateway stores — this is display only.
