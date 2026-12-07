# One knob decides an icon's size

## Goal

An icon must be drawn at the size its call site asked for. Today **104 call sites** ask for a size in
the one place that cannot deliver it, so every one of them draws a 24 sp glyph inside a 14–20 dp box:
the symbol is magnified and cut off, not scaled. After this change the size is expressed once, the
glyph can never exceed the box it was given, and a check fails the build if the old shape comes back.

Not in scope: the 2 px downward baseline offset of the glyph font, colour, the `filled` axis, and
which glyph a screen uses.

## Verified context

Everything below was measured on 2026-12-07 in the workspace working copy, not inferred.

**How the size is applied.** `HermesSymbol` (`ui/.../ui/icons/HermesIcon.kt:142`) delegates to
`MaterialSymbol` (`ui/.../ui/icons/MaterialSymbols.kt:167`), which draws the glyph as a `Text` whose
`fontSize = size.toSp()` and `lineHeight = fontSize`, with `size: Dp = 24.dp` as the only thing that
sets the point size. The layout box comes from the caller's `modifier`. A smaller modifier constrains
the node; it never touches `fontSize`. So a 16 dp slot holds a 33 px paragraph, and the `Text` node
clips it to 16 px.

**What that looks like on screen.** Measured through `:ui:jvmTest` + `runComposeUiTest` +
`captureToImage`, 64 dp white stage, difference threshold 24/765 summed channel delta, compared
against a reference glyph drawn at the same point size (identical picture = `0%`):

- `HermesSymbol(modifier = Modifier.size(X))` versus the correct glyph: **14 dp 51%, 16 dp 55%,
  18 dp 57%, 20 dp 49%, 24 dp 0%** of the slot's pixels differ. Half the icon is the wrong picture.
- `HermesSymbol(size = X)` versus the correct glyph: **0% at every size** — the parameter path was
  always right.
- The app's own row control, `HermesIconButton` (40 dp target, 20 dp glyph requested through the
  modifier): **46%**.

Ink *counts* are a bad assertion (18 dp: 154 px of ink versus 155 px for the correct glyph — the
pictures differ, the area does not). Pixel comparison is the assertion that separates them.

**Census** (production sources only, `jvmTest`/`commonTest`/`androidTest` excluded):

- `HermesSymbol`: 173 call sites — 82 pass size through `Modifier.size(X)`, 2 through
  `Modifier.width(16.dp)`, 1 through a chain (`padding().size(48.dp)`), 2 pass both `size =` and a
  redundant `Modifier.size()` of the same value, 8 use `size =` only, 11 pass a modifier with no
  size, 69 pass neither and correctly take the 24 dp default.
- `MaterialSymbol` (runtime string names): 28 call sites — 12 through `Modifier.size(X)`, 1 through a
  chain (`size(18.dp).padding(top = 1.dp, end = 6.dp)`), 4 pass both (redundant), 4 use `size =`
  only, 6 neither.
- **Total to touch: 104 sites in 38 files** (94 mechanical, 6 drop-redundant, 2 width→size, 2 chains
  decided below).

**Harness facts.** In `runComposeUiTest` on this host the density is `1.0` and the font scale `1.375`
(24 sp lays out at 33 px, `16.dp` at 16 px). Assertions must therefore be slot-relative pixels, never
absolute dp. `:ui:jvmTest` runs in CI (`.github/workflows/unit.yml:82`), and `:ui:wasmJsBrowserTest`
also runs (`:188`) — pixel capture is JVM-only, so the test lives in `ui/src/jvmTest`, exactly like
`TextScaleTest`.

**Guard wiring that already exists**: `.github/workflows/unit.yml:159-160` runs
`check_icon_literals.py` and `--self-test`; `scripts/local-tests.sh` dispatches per check;
`scripts/check_ui_budgets.py` + `scripts/test_check_ui_budgets.py` are the pattern to copy.

**Build**: `tools/build.sh :ui:jvmTest --tests '...'`, run with `PYLON_WS=$PWD`. The lock is
host-wide, so a build queues behind another workspace's (`exit 75` means "wait", not "broken").

## Architecture

- `size: Dp` (default `24.dp`) is the **only** size knob. The icon composable applies it to the layout
  itself — `.size(size)` — so the slot and the point size are the same number by construction and
  cannot drift. It also centres the paragraph's em box in that slot, because the font's natural line
  box is `1.2 em` and 29 of 109 glyphs reach below the em box; centring keeps every glyph whole
  instead of trimming its bottom.
- `modifier` remains for placement only: padding, `testTag`, clickable parents.
- A static check fails the build when an icon call carries `.size(`, `.width(`, `.height(`,
  `.sizeIn(` or `.fillMaxSize(` in its modifier. That is the rule in executable form; the wrapper's
  guarantee covers every call site, the check keeps the next one from re-introducing the old shape.

## Tasks

Each task ends with a command whose output decides it.

### Task 1 — the check, and its self-test (red)

**Files:** create `scripts/check_icon_sizes.py`, `scripts/test_check_icon_sizes.py`.

Steps:

1. Write `check_icon_sizes.py`: walk `ui/src`, `app/src`, `shared/src` for `.kt` files; find every
   `HermesSymbol(` / `MaterialSymbol(` call by matched parentheses; split the argument list on
   top-level commas; fail when the `modifier` argument matches
   `\.(size|width|height|sizeIn|fillMaxSize)\(`. Report `path:line name modifier`. `--self-test` runs
   the matcher over a temporary snippet with one bad and one good call, asserting one finding and
   zero findings respectively, then exits 0 — same contract as `check_icon_literals.py --self-test`.
2. Wire it: `.github/workflows/unit.yml` after the `check_icon_literals` step —
   `python3 scripts/check_icon_sizes.py` then `cd scripts && python3 -m unittest test_check_icon_sizes`
   — and add a `sizes)` case to `scripts/local-tests.sh` beside `boundary)`.

**Acceptance:**

```
python3 scripts/check_icon_sizes.py            # exit 1, exactly 104 findings over 38 files
python3 scripts/check_icon_sizes.py --self-test # exit 0
cd scripts && python3 -m unittest test_check_icon_sizes  # exit 0
```

The count is the census above, so a mismatch means the matcher is wrong, not the tree.

### Task 2 — the wrapper owns both the slot and the em box

**Files:** `ui/src/commonMain/kotlin/com/m57/hermescontrol/ui/icons/MaterialSymbols.kt`,
`ui/src/commonMain/kotlin/com/m57/hermescontrol/ui/icons/HermesIcon.kt` (doc comment only).

Measured today (probe, 200 dp parent): `HermesSymbol(size = 16.dp)` occupies **16×19 px** — the width
is the glyph advance, the height is the font's natural line box at `1.2 em` (ascent `1056`, descent
`96`, `upem 960`). With `Modifier.padding(end = 4.dp)` it occupies **20×19**. The 24 dp default
occupies **25×29**. So the slot is whatever the paragraph happens to be, not what was asked for.

Consequence if the slot is simply forced to `1 em`: **29 of the 109 glyphs in the subset reach below
the em box** — `push_pin` and `keep` by `0.058 em` (1.4 dp at 24 sp, 0.9 dp at 16 sp), `visibility_off`
and `cloud_off` by `0.042 em` — and they would lose their bottoms. The paragraph has to be centred in
the slot, not just clipped to it.

Steps:

1. Write the failing assertions in `ui/src/jvmTest/kotlin/com/m57/hermescontrol/ui/icons/IconSizeTest.kt`:
   for `size = 16.dp` the occupied box is `16×16`; with `padding(end = 4.dp)` it is `20×16`; and the
   ink of `HermesIcon.Settings` has equal top and bottom margins (±1 px) inside the slot. Run it: it
   fails today at `16×19` / `20×19`, and the ink is bottom-flush.
2. In `MaterialSymbol`, wrap the paragraph: keep `fontSize = size.toSp()` and `lineHeight = fontSize`
   as they are, stamp the node with `.size(size)`, and draw the content shifted by
   `-(naturalHeight - sizePx) / 2`, where `naturalHeight` is the paragraph's own height. Seed it with
   `1.2 em` — the shipped font's `ascent + descent` over `upem` (`1152 / 960`), asserted by the test —
   and refresh it from `onTextLayout`'s `multiParagraph.height`, which reports the natural height even
   inside a fixed box (measured: a 16 dp box reports a 33 px paragraph), so a font swap moves the
   number with it and the first frame is already correct instead of flashing.
3. Note in the KDoc: `size` is the only knob; the slot equals `size`; the glyph's em box is centred in
   it; the font's ascend/descent slack is trimmed, never clipped.

**Acceptance:**

```
PYLON_WS=$PWD tools/build.sh :ui:jvmTest --tests '*IconSizeTest*' --console=plain
```

builds and passes, with the two box assertions at `16×16` and `20×16` and the margin assertion within
1 px.

### Task 3 — the regression test that is red today

**Files:** `ui/src/jvmTest/kotlin/com/m57/hermescontrol/ui/icons/IconSizeTest.kt` (same file).

Steps:

1. Add `icon_button_glyph_matches_a_20dp_reference`: render `HermesIconButton(icon = Settings,
   contentDescription = null, onClick = {})` inside `HermesControlTheme` on a white 40 dp stage,
   capture, crop the centred 20 dp square, and compare against a reference `Text` of the same glyph
   at `20.dp.toSp()` tinted `onSurfaceVariant`. Assert **≤ 2%** of the cropped pixels differ
   (threshold 24/765).
2. Run it. Expected: **FAIL at 46%** — the measured today value. If it passes, the assertion is
   looking at the wrong square.
3. Add the harness's two self-tests, because a green here otherwise proves nothing (this repo has been
   burned by unverifiable visual assertions):
   - **control that must pass** — the reference glyph compared against itself, `0%`;
   - **control that must fail** — an explicit 24 sp glyph inside a 20 dp box, `≥ 40%`.
   Both controls live beside the real assertion, so a broken comparator shows up as a control failure
   rather than as a false green.
4. Keep literal `.sp` out of the new files: `scripts/check_raw_font_sizes.py` fails CI on any literal
   point size outside `theme/`, so the reference glyph derives its size with `size.toSp()` exactly like
   the wrapper does. Do not copy `.sp` literals from the probe transcripts.

**Acceptance:** the command from Task 2 shows the component test failing between 40 and 60, the pass
control at `0%`, and the fail control at `≥ 40%`.

### Task 4 — the sweep (94 mechanical + 6 dedupe + 2 width)

**Files:** 38 files, listed with their finding counts:

```
11 sessions/SessionsScreen.kt             10 system/SystemScreen.kt
10 chat/ChatBubble.kt                      6 mcp/McpServersScreen.kt
 5 common/SharedComponents.kt               5 chat/components/SubagentInspectionSheet.kt
 5 model/ModelScreen.kt                     4 chat/components/ChatSearchBar.kt
 3 keys/KeysScreen.kt                       3 common/StateViews.kt
 3 settings/components/GatewayInstancesSection.kt
 3 chat/components/DiffViewCard.kt          3 model/components/ModelPickerDialog.kt
 3 plugins/PluginsScreen.kt                 2 system/components/HookCard.kt
 2 channels/ChannelsScreen.kt               2 chat/components/ChatComposer.kt
 2 chat/components/MessageCards.kt          2 model/components/MoaConfigDialog.kt
 2 profiles/components/SkillsStep.kt        1 config/ConfigScreen.kt
 1 process/ProcessesScreen.kt               1 system/components/CredentialEntryRow.kt
 1 connect/ConnectScreen.kt                 1 common/RestartBanner.kt
 1 common/BotAvatar.kt                      1 common/PressureBanner.kt
 1 channels/ChannelDetailScreen.kt          1 channels/components/TelegramOnboardingDialog.kt
 1 chat/MarkdownText.kt                     1 chat/components/StickySubagentBar.kt
 1 providers/ProvidersScreen.kt             1 skills/SkillsScreen.kt
 1 skills/components/HubSkillsTab.kt        1 billing/BillingScreen.kt
 1 files/FilesScreen.kt                     1 authlogin/AuthLoginScreen.kt
 1 profiles/ProfilesScreen.kt
```

Steps, one rewrite shape per pass:

1. **94 sites** where `modifier = Modifier.size(X)` is the only modifier: drop the modifier argument
   entirely and pass `size = X`. Keep every other named argument untouched. Includes
   `common/BotAvatar.kt`, where `X` is the expression `size * 0.55f`.
2. **6 sites** that already pass `size =` and a `Modifier.size()` of the same value
   (`common/StateViews.kt:104,124`, `system/SystemScreen.kt:1965`, `common/SharedComponents.kt:342`,
   `common/StateViews.kt:157`, `sessions/SessionsScreen.kt:1077`): drop the redundant `.size()` from
   the modifier and keep `size =` (`StateViews.kt:157` passes `Modifier.size(56.dp)` and `size = 56.dp`
   — drop only the modifier half).
3. **2 sites** where the size was expressed as `Modifier.width(16.dp)` next to a 16 dp spinner
   (`config/ConfigScreen.kt:264`, `profiles/ProfilesScreen.kt:386`): replace the modifier with
   `size = 16.dp`.
4. Run the check from Task 1 after each file batch; it must fall by exactly the batch's count.
5. Preserve each call's existing line shape — move the argument, do not flatten a multi-line call onto
   one line. `ktlintCheck` reads the same files, and a wall of 200-column call sites is a review
   rejection, not a fix.

**Acceptance:** `python3 scripts/check_icon_sizes.py` reports exit 0 (104 → 0); `:ui:jvmTest` from
Task 3 now passes at ≤ 2%; no remaining `Modifier.size(` in any icon call; `:ui:ktlintCheck` clean.

### Task 5 — the two chains, decided

1. `billing/BillingScreen.kt:308` — `Modifier.padding(bottom = Spacing.md).size(48.dp)` drew a 24 sp
   glyph in a 48 dp box, i.e. an empty-state icon *smaller* than designed. Rewrite to
   `modifier = Modifier.padding(bottom = Spacing.md), size = 48.dp`: the icon becomes 48 dp, which is
   what the call site asked for.
2. `chat/MarkdownText.kt:240` — `Modifier.size(18.dp).padding(top = 1.dp, end = 6.dp)` drew a 24 sp
   glyph into a 12×17 dp content area. Rewrite to
   `modifier = Modifier.padding(top = 1.dp, end = 6.dp), size = 18.dp`: an 18 dp inline icon with the
   same spacing. This **widens the inline icon by 6 dp** in markdown text; check it in the chat
   render in Task 7 and, if the line breaks read worse, drop the `end` padding instead of the size.

`common/BotAvatar.kt`'s `size * 0.55f` needs no decision — it is a single pure modifier, handled by
Task 4 with the expression moved into `size =`.

**Acceptance:** check green; both call sites read as `size =` with padding left in `modifier`; the
markdown card in the recorded chat render shows no line-break regression.

### Task 6 — full gates

Steps, each in its **own** `tools/build.sh` invocation (`ktlintCheck` and an Android compile in one
invocation fail Gradle 9.7.1's implicit-dependency validation — CI splits them, so do the same):

1. `PYLON_WS=$PWD tools/build.sh :ui:jvmTest :shared:jvmTest --console=plain --rerun`
2. `PYLON_WS=$PWD tools/build.sh :ui:ktlintCheck --console=plain`
3. `python3 scripts/check_icon_sizes.py && python3 scripts/check_ui_budgets.py && python3 scripts/check_ui_declarations.py`
4. `PYLON_WS=$PWD tools/build.sh recordRoborazziDebug --console=plain`

**The wrapper's exit code is not the verdict.** In the default `setsid` path `wait` reaps the setsid
shell, which exits 0 even when Gradle failed. Append the log grep to every build step and read that:

```bash
grep -E 'BUILD (SUCCESSFUL|FAILED)|^e: ' /var/lib/hermes/.hermes/cache/scratch/pylon-build.log
```

`--rerun` (not `--rerun-tasks`) is enough here because the task is named explicitly, but it is
mandatory for a second run of a filtered test — without it Gradle reuses the previous verdict and a
broken compile reads as green.

**Acceptance:** each step's log shows `BUILD SUCCESSFUL` and no `e:` lines; the three checks exit 0;
the Roborazzi task writes renders under `app/build/outputs/roborazzi/`. If a build refuses with exit
75, another workspace holds the lock — wait, do not force it.

### Task 7 — look at it

1. Open the recorded renders for Skills, Cron jobs, MCP servers, Sessions, and the chat screen. These
   are Roborazzi renders — **no APK build**, which this repo requires explicit approval for.
2. Check four facts: row glyphs are smaller than before and are whole shapes, not fragments; tile
   glyphs sit centred in their tiles; the empty-state icon on the billing screen is now large; no icon
   touches its slot edge.
3. Compare against `main` renders for the same screens (record on `main` into a scratch copy if the
   new renders have already overwritten them).

**Acceptance:** a written note in the PR body naming each screen and "glyph whole / glyph cut", plus a
before/after pair for at least Cron jobs and the chat screen.

## Tests / validation

| What | Command | Decides |
| --- | --- | --- |
| Old shape banned | `python3 scripts/check_icon_sizes.py` | 104 → 0 findings |
| Check itself works | `python3 scripts/check_icon_sizes.py --self-test` | exit 0 |
| Wrapper contract | `:ui:jvmTest --tests '*IconSizeTest*'` | box equals `size`, padding respected |
| The bug, in pixels | same test, `icon_button_glyph_matches_a_20dp_reference` | 46% → ≤ 2% of slot pixels |
| Nothing else broke | `:ui:jvmTest :shared:jvmTest` | all green |
| Style | `:ui:ktlintCheck` | green |
| Eyes | `recordRoborazziDebug` | Task 7 note |

The pixel test asserts a *relative* difference against a reference glyph rendered in the same run, so
it does not depend on the harness's `1.375` font scale, on host fonts, or on density.

## Risks and mitigations

- **Visible sizes change, by design.** 20 dp row glyphs were drawn at 24 sp; tiles were 22 dp and drawn
  at 24; the billing empty state was 48 dp and drawn at 24 (it gets bigger). Anyone who likes the old
  look will notice. Mitigation: Task 7 records the five screens before/after; the numbers are the
  argument.
- **Layout shifts at two sites** (`MarkdownText` inline icon +6 dp, `BillingScreen` icon 24 → 48 dp).
  Both are the call sites' stated intent. Mitigation: named in Task 5, checked in Task 7.
- **The check can be bypassed** by a size expressed as `Modifier.then(...)`, a custom modifier, or a
  wrapper composable that builds its own `Text`. Mitigation: the wrapper guarantee (box == size) makes
  the bypass harmless, since the glyph then follows the box.
- **Every icon moves up about `0.1 em`.** The font's ascent is `1.1 em` while the em box is `1.0 em`,
  so today the artwork sits low in its slot — at 24 dp its bottom edge lands on the slot's bottom edge.
  Centring the em box moves every glyph up by `0.1 em` and gives it an even bottom margin. This is a
  global ~1–2 dp shift and it is the point of the change, but it is a visual change on every screen.
  Mitigation: Task 7's before/after pair on Cron jobs and chat shows the shift explicitly.
- **Icon slots stop claiming `1.2 em` of height.** Today the paragraph is 1.2 em tall, so an icon in an
  intrinsic-height row makes that row ~5 dp taller at 24 dp; after the change the slot is exactly
  `size`. Rows with fixed heights (`HermesListDefaults.RowHeight = 88.dp`) are unaffected; rows that
  size to content get slightly shorter. Mitigation: the Task 7 pass names any row that now looks
  cramped, and fixed-height rows are the majority.
- **Host-wide build lock.** `tools/build.sh` refuses with exit 75 while another workspace builds.
  Mitigation: wait for the lock; do not kill the other build.
- **Font-scale-independent test, density-dependent reference.** Both sides of the pixel comparison are
  rendered in the same run, so a host with a different font scale cannot move the numbers. Do not
  hardcode 20 px anywhere; crop by `density` as the probe does.

## What changed while implementing it (2026-12-07)

The plan's shape held. Three things were settled by measurement once the code existed:

- **The pixel assertion is not a slot percentage.** At 20 dp a 24 sp glyph clipped by the box covers
  219 px of ink against the correct 210 px in an 18×16 versus 18×17 box: a size-and-area comparison
  cannot separate them, and a position-sensitive one fails even when the code is right (42%, because
  the reference sat 2 px lower). The test now asserts two separable facts — the glyph is centred in
  its slot, and its ink box matches a reference drawn at the same point size — with two controls.
  The centring assertion is what fails on the old shape (4 px above, 0 px below).
- **`LineBoxEm` became `LINE_BOX_EM`**: ktlint's screaming-snake rule for non-const-looking values.
  Formatting of the new test was fixed with the scoped `:ui:ktlintJvmTestSourceSetFormat`, not a
  module-wide reformat.
- **The sweep was surgical, not a rewrite**: 96 arguments replaced in place, 6 redundant modifiers
  dropped, and the two chains by hand. No call site lost a `testTag` or a padding — verified by
  re-parsing every icon call for duplicate or positional arguments.

`ComposerToolbar`'s `height(28.dp).testTag("reasoning_chip")` belongs to a `FilterChip`, not to an
icon, and was never touched.

## How this plan was verified before it was written

Checked against the pylon skills and the plans already in `docs/plans/` on 2026-12-07:

- **House doctrine already agrees on the shape.** `docs/plans/2026-12-07-chat-search-in-bar.md` states
  that a 20 dp icon is "a named argument, not a wrapper `Box`", and its own menu code writes
  `size = 20.dp`. This plan makes the rest of the tree match that decision instead of inventing one.
- **The pixel assertion lives where the repo says visual assertions can live.** The skills record that
  `hasVisualOverflow` and paragraph-height checks lie on this renderer, so the harness is in
  `ui/src/jvmTest`, carries two controls, and says in its KDoc which layout path it protects.
- **Icons stay out of the fixed-height bucketing rule.** The `height(N.dp)` audit in the skills treats
  text containers as `heightIn` candidates and explicitly leaves icons, avatars and sprites alone;
  this plan changes no `height()` and no `heightIn()`.
- **The `.sp` budget is respected**: the wrapper and the new test derive point size with `size.toSp()`,
  never a literal, because `check_raw_font_sizes.py` holds that budget at 0 outside `theme/`.
- **The gate is run the way the skills demand**: `:ui:jvmTest` (one of the three test tasks, not the
  missing `:ui:testDebugUnitTest`), ktlint in a separate Gradle invocation, `--rerun` on repeat runs,
  and the verdict read from the build log because the wrapper's exit code lies in its `setsid` path.
- **The plan itself is in `docs/plans/`** because `.hermes/plans/` is gitignored — a plan written
  there is invisible to the next reader.
- Census reproduced by an independent matcher (`check_icon_sizes.py` written as a scratch prototype
  and run against this tree): **104 findings, 38 files** — the same numbers as the census, and the same
  per-file spread as Task 4's list.
- The sweep was rehearsed on a **copy** of `ui/src`, `app/src`, `shared/src` (never the working copy):
  after the mechanical rewrite the same check reports **0 findings**, and the two chain cases come out
  as `size = 18.dp` + `modifier = Modifier.padding(top = 1.dp, end = 6.dp)` and
  `size = 48.dp` + `modifier = Modifier.padding(bottom = Spacing.md)` — the shapes Task 5 asks for.
- The check's own `--self-test` shape was exercised: one bad call flagged, one good call clean.
- Red state measured, not predicted: `HermesIconButton` glyph differs from the correct 20 dp glyph in
  **46%** of its slot pixels; `HermesSymbol` through the modifier at 14/16/18/20 dp in **51/55/57/49%**;
  the `size =` path in **0%** at every size; 24 dp in **0%**.
- Box sizes today measured: `size = 16.dp` occupies `16×19`, with `padding(end = 4.dp)` `20×19`, the
  24 dp default `25×29` — so Task 2's assertions are red today, as written.
- The "29 of 109 glyphs are clipped by a 1 em slot" figure comes from the shipped subset font's own
  `glyf` bounding boxes and `hhea` metrics, not from a guess.
- `:ui:jvmTest` runs in CI at `.github/workflows/unit.yml:82`, `check_icon_literals.py --self-test` at
  `:159-160`, `:ui:ktlintCheck` and `recordRoborazziDebug` are both proven task names in this repo.

## Decisions

- **DECIDED 2026-12-07: the `size` parameter wins, the modifier loses.** The layout box is forced to
  `size` inside the wrapper, and a static check forbids sizing an icon through its modifier. Reason:
  one number, one owner, and the failure becomes a build error instead of a screenshot.
- **DECIDED 2026-12-07: keep `size: Dp = 24.dp`.** 75 call sites (69 `HermesSymbol` + 6
  `MaterialSymbol`) already rely on it and render correctly at 24 dp (measured 0% pixel difference).
  Removing the default would churn them for no visible gain.
- **DECIDED 2026-12-07: revert nothing; re-record the renders.** CI only records Roborazzi output
  (`.github/workflows/roborazzi.yml`), it does not compare, so the size change cannot break the gate —
  but the stored PNGs must be re-recorded so the next human sees the new truth.
- **DECIDED 2026-12-07: no documentation page.** The check is the rule; a document that repeats it
  goes stale. The wrapper KDoc states the invariant in one sentence.
