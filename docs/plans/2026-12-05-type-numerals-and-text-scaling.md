# Two type issues, two PRs: tabular numerals, and text that survives a 2× font scale

**Status:** plan, not started.
**Depends on:** nothing — both are independent of the M3 scale (#311) and the mono/weights work (#312).

Two PRs, in this order. A is small and self-contained; B is an audit that needs a harness
before it needs fixes.

Neither PR re-records Roborazzi goldens. A is proven by measuring text widths; B is proven by
`TextLayoutResult.hasVisualOverflow`, which is a boolean the layout engine already computes. If a
change can be asserted, it does not need a picture.

---

# PR A — Numbers stop moving

## Goal

A column of numbers keeps its column width while the digits change: `%`, token counts, timings,
costs, byte sizes, chart labels.

## Verified facts

- **Onest carries `tnum`.** `GSUB` features on `onest_variable.ttf`:
  `aalt afrc calt case ccmp locl ordn pnum salt ss01 ss02 sups tnum`, scripts `DFLT cyrl latn`.
  So tabular figures exist in the bundled font — no new asset, no different typeface.
- **`TextStyle.fontFeatureSettings` exists in Compose 1.12.2.** The symbol is in
  `androidx/compose/ui/text/TextStyle.class` in the resolved `ui-text-api.jar`.
- JetBrains Mono needs nothing: monospace digits are already fixed width. This PR touches only the
  proportional UI font.

## Architecture

**Tabular figures are a property of the scale, not of a few call sites.**

The cheaper-looking design is a `numeric` role used at today's metric surfaces. It fixes the
instances and leaves the class open: the next counter added anywhere jitters again, and nobody
notices until a value ticks from 99 to 100. It also duplicates sizes — a "numeric" role restates
14 sp and 12 sp, which is exactly the drift the M3 work removed.

So `tnum` goes on **every role** of `pylonTypography()`:

```kotlin
private fun TextStyle.tabular(): TextStyle = copy(fontFeatureSettings = "tnum")
```

Applied once per role. `tnum` changes only digit advance widths, so the visible delta is confined to
text containing digits — which in a control panel is most of it, and that is the point: one rule, no
per-site decisions, no duplicated role, nothing for a guard to police, and no way to add a jittering
counter later. Spans inherit the paragraph's features, so no `PylonSpans.numeric` is needed either.

## Tasks

### Task 1 — Prove the digits move today (RED)

**File:** `ui/src/commonTest/kotlin/com/m57/hermescontrol/theme/NumericFigureTest.kt` (new)

```kotlin
package com.m57.hermescontrol.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.rememberTextMeasurer
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class NumericFigureTest {
    @Test
    fun digits_have_one_width() =
        runComposeUiTest {
            var measurer: TextMeasurer? = null
            var role: androidx.compose.ui.text.TextStyle? = null
            setContent {
                HermesControlTheme {
                    measurer = rememberTextMeasurer()
                    // Today's metric style: a body role, no feature string.
                    role = MaterialTheme.typography.bodyMedium
                }
            }
            val m = requireNotNull(measurer)
            val r = requireNotNull(role)
            // 111 vs 888: same glyph count, different ink. Equal width only with tabular figures.
            val a = m.measure("111", r).size.width
            val b = m.measure("888", r).size.width
            assertEquals(a, b, "digits are proportional: $a vs $b px")
        }
}
```

**Run:** `./tools/build.sh :ui:jvmTest --tests "*NumericFigureTest*" --console=plain`
**Expect:** FAILED — `digits are proportional: <w1> vs <w2> px`. That failure is the bug, measured.
Tasks 2 then turns the feature on for every role and this test must go green **without changing
the line it measures** — the scale moved, not the assertion.

### Task 2 — Turn it on for the whole scale (GREEN)

**File:** `ui/src/commonMain/kotlin/com/m57/hermescontrol/theme/Type.kt`

```kotlin
private fun TextStyle.tabular(): TextStyle = copy(fontFeatureSettings = "tnum")
```

Then every `TextStyle(` inside `pylonTypography()` is built through `.tabular()`, e.g.

```kotlin
        bodyMedium =
            TextStyle(
                fontFamily = onestFamily(),
                fontWeight = FontWeight.Normal,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                letterSpacing = 0.25.sp,
            ).tabular(),
```

**File:** `ui/src/commonTest/kotlin/com/m57/hermescontrol/theme/NumericFigureTest.kt`

```kotlin
    @Test
    fun every_role_is_tabular() =
        runComposeUiTest {
            var type: Typography? = null
            setContent { type = pylonTypography() }
            val t = requireNotNull(type)
            val roles =
                listOf(
                    t.displayLarge, t.displayMedium, t.displaySmall,
                    t.headlineLarge, t.headlineMedium, t.headlineSmall,
                    t.titleLarge, t.titleMedium, t.titleSmall,
                    t.bodyLarge, t.bodyMedium, t.bodySmall,
                    t.labelLarge, t.labelMedium, t.labelSmall,
                )
            roles.forEachIndexed { i, role ->
                assertEquals("tnum", role.fontFeatureSettings, "role #$i has no tabular figures")
            }
        }
```

Task 1's width test now points at `MaterialTheme.typography.bodyMedium` and goes green, which is the
proof that the scale changed rather than the test.

**Run:** `./tools/build.sh :ui:jvmTest --tests "*NumericFigureTest*" --console=plain`
**Expect:** BUILD SUCCESSFUL (both tests).

### Task 3 — Nothing overrides the feature

```bash
grep -rn "fontFeatureSettings" ui/src shared/src app/src --include='*.kt' | grep -v /theme/
```

**Expect:** empty. A call site that sets its own feature string is either duplicating the scale or
fighting it; both are the bug this PR removes.

### Task 4 — One visual pass, once

Digits get ~4 % wider at the same size. Look at the context meter chip and one cron row at
390×844 — the two densest numeric surfaces — and confirm nothing wraps that should not. This is the
only visual check in the PR, and it is a spot-check, not a golden re-record.

### Task 5 — Prove it on the renderer that differs

```bash
CHROME_BIN=$(nix shell nixpkgs#chromium -c which chromium | tail -1) \
  ./tools/build.sh :ui:wasmJsBrowserTest --tests "*NumericFigureTest*" --console=plain
```

Green here means Skiko honours `tnum`, not just Android. If it fails, stop: the role must not claim
a guarantee the web renderer does not keep, and the plan returns to review rather than to a hack.

### Task 6 — Gate and PR

```bash
python3 scripts/check_raw_font_sizes.py
cd scripts && python3 -m unittest test_check_raw_font_sizes
./tools/build.sh :ui:jvmTest :shared:jvmTest ktlintCheck --console=plain
./tools/build.sh :app:testDebugUnitTest --console=plain   # background, ~4 min
```

Branch `feat/tabular-numerals`, PR body naming: the feature string, the measurement test, the wasm
proof, and the list of surfaces moved.

**Exit criteria:** both width assertions pass on JVM *and* wasm; no literal `sp`, mono family or
weight introduced (guard at 0); `:app` suite green with **no golden re-recorded**.

## Risks

- **`tnum` is a shaping feature, and shaping is per-platform.** The wasm test in Task 5 is the only
  honest proof; Android is assumed, not verified, until a device screenshot exists.
- **Wider digits can change a fixed-width row.** A chip that fit `99%` may not fit `100%`; that is
  the bug this fixes, but it also means one pass of eyeballing the meter chip is warranted.
- **Prose gets tabular digits too.** `tnum` makes "2 files" marginally looser than proportional
  figures would. That is the price of one rule; if it ever reads badly in body copy, the fix is a
  body-role exception with a reason, not a per-site choice.

---

# PR B — Text that survives a 2× font scale

## Goal

At Android's maximum font scale, no text is clipped by a container that was sized in dp.

## Current context

- 230 `.height(` / `.heightIn(` / `.size(` calls across `ui/src/commonMain`. Not all are text
  containers — avatars, icons and dividers are legitimately fixed. The audit is about which ones
  hold text.
- Top files by raw count: `system/SystemScreen.kt` 47, `chat/ChatBubble.kt` 44,
  `mcp/McpServersScreen.kt` 32, `sessions/SessionsScreen.kt` 25, `plugins/PluginsScreen.kt` 21.
- Chat is the one place with **two** multipliers: `effectiveChatDensity = systemFontScale *
  chatFontScale` (`theme/Theme.kt`). At system 2.0 and chat 1.5 that is 3×, and nothing clamps it.

## Architecture

Two pieces, and the first is a component rather than an edit.

**A text-row primitive.** Editing 230 sites to `heightIn` fixes today's clipping and leaves the
pattern: the next row someone writes with `height(44.dp)` clips again. The durable answer is
`PylonTextRow` — min height, vertical padding, one baseline — so a row that holds text cannot be
given a fixed height by construction. Rows migrate to it as they are touched, and the harness keeps
the old ones honest in the meantime.

**A harness with a measured assertion.** ~~`TextLayoutResult.hasVisualOverflow`~~ — **corrected
2026-12-05, after implementing it.** That flag is unreliable here in both directions: on JVM it
returns true for `Text("hello")` in an unconstrained parent, and on `wasmJsBrowserTest` it returns
false for 28 sp text inside a 24 dp box. The predicate is instead the paragraph's measured height
against its laid-out height, which catches the clipping on JVM and sees nothing on wasm.

So the harness lives in `ui/src/jvmTest` and protects the JVM/Android layout path only. Its KDoc
says so, and it carries two self-tests — a plain `Text` that must stay clean, and a clipped box that
must be reported — because a harness that cannot fail is worse than no harness.

`TextLayoutResult.hasVisualOverflow` is the assertion: it is true when the text was ellipsised or
cut by its box, so the test measures the actual failure rather than a screenshot of it.

## Tasks

### Task 1 — The harness (RED)

**File:** `ui/src/commonTest/kotlin/com/m57/hermescontrol/ui/common/TextScaleTest.kt` (new)

```kotlin
package com.m57.hermescontrol.ui.common

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.Density
import com.m57.hermescontrol.theme.HermesControlTheme
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Renders content at a font scale and fails if any text was clipped by its container.
 *
 * `hasVisualOverflow` is set by the layout engine when text is ellipsised or cut, so this catches
 * the real defect — a fixed dp box meeting larger type — without a screenshot per screen.
 */
@OptIn(ExperimentalTestApi::class)
fun assertNoClippedTextAtScale(
    fontScale: Float,
    content: @androidx.compose.runtime.Composable () -> Unit,
) = runComposeUiTest {
    setContent {
        val base = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
            HermesControlTheme {
                content()
            }
        }
    }
    val clipped = clippedTexts()
    assertTrue(clipped.isEmpty(), "clipped at $fontScale×: $clipped")
}

/** Every text node whose layout reports `hasVisualOverflow`, with the text for the failure message. */
private fun ComposeUiTest.clippedTexts(): List<String> =
    onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult))
        .fetchSemanticsNodes()
        .map { node ->
            val text =
                node.config.getOrNull(SemanticsProperties.Text).orEmpty()
                    .joinToString("") { it.text }
            val results = mutableListOf<TextLayoutResult>()
            node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
            text to results.any { it.hasVisualOverflow }
        }
        .filter { it.second }
        .map { it.first }
```

The node walk needs the text values: iterate `onAllNodes(hasText("", substring = true))`, read
`SemanticsProperties.Text` and `SemanticsActions.GetTextLayoutResult`, invoke the action, and
collect `layout.hasVisualOverflow` plus the string for the failure message. Write that helper once
in this file; every later test is three lines.

**First failing case — pick one known offender and prove the harness bites.** Start with the
context meter chip (`chat/components/ContextMeterChip`, which wraps a fixed-height pill):

```kotlin
    @Test
    fun context_meter_chip_survives_two_times_type() =
        assertNoClippedTextAtScale(2.0f) { ContextMeterChip(used = 99_000, total = 128_000) }
```

**Run:** `./tools/build.sh :ui:jvmTest --tests "*TextScaleTest*" --console=plain`
**Expect:** FAILED — the message lists the clipped string. If it passes, the offender guess was
wrong; find a real one before continuing. **Do not proceed with a harness that cannot fail.**

### Task 2 — Inventory, ranked by risk

Classify the 230 call sites into three buckets and write the list into the PR body:

1. **Text container, fixed height** — must change. (`height(40.dp)` around a `Text`/row of text.)
2. **Text container, fixed size with scrolling or `maxLines`** — decide per case: `heightIn(min=)`
   plus `maxLines` keeps the design and lets the box grow.
3. **Not text** — icon, avatar, divider, progress track. Leave alone.

Command for the first pass; read the 20 highest-traffic files by hand:

```bash
grep -rn "\.height(\|heightIn(\|\.size(" ui/src/commonMain --include='*.kt' \
  | grep -v /theme/ | sort > /tmp/fixed-sizes.txt
wc -l /tmp/fixed-sizes.txt
```

### Task 3 — Fix in the order the app is used

Chat → sessions list → settings/system → providers/keys (long values) → the rest.

- Replace `height(40.dp)` on a text row with `heightIn(min = 40.dp)`: the row keeps its resting
  size and grows instead of clipping.
- Never delete a fixed height from an icon or avatar; that is not where the text lives.
- Where a value must stay one line, `maxLines = 1` + `TextOverflow.Ellipsis` is the correct
  compromise, and `hasVisualOverflow` will report it — so such a case needs the harness assertion
  relaxed *in that test, with a comment*, not globally.

### Task 4 — The double multiplier in chat

`effectiveChatDensity = systemFontScale * chatFontScale`. At the extreme that is 3×, which no
phone layout survives.

**File:** `ui/src/commonMain/kotlin/com/m57/hermescontrol/theme/Theme.kt`

Clamp the product and say so in the settings description, or cap `chatFontScale` stops by the
system scale. Decide with one number: what is the largest type the app promises to render? Write
the answer in the code comment, then make the clamp equal it.

```kotlin
// Two multipliers: the system's, and the per-chat one the user chose. Their product is what the
// layout actually sees, so it is what has to be bounded — 3× is past the point where a phone row
// can hold its text.
val effective = (systemFontScale * chatFontScale).coerceAtMost(MAX_EFFECTIVE_CHAT_SCALE)
```

### Task 5 — Cover the screens, then gate

One test per screen added to the harness, each at 2.0×. The suite is the regression: a new fixed
height that clips will fail its screen's test.

```bash
./tools/build.sh :ui:jvmTest :ui:wasmJsBrowserTest :shared:jvmTest ktlintCheck --console=plain
./tools/build.sh :app:testDebugUnitTest --console=plain    # background
```

Branch `fix/text-scale-2x`, PR body: the harness, the bucket counts from Task 2, the clamp decision,
and the screens covered.

**Exit criteria:** the harness fails on `main` before the fixes and passes after, for every screen
in the PR; guard scripts unchanged at 0; no golden re-recorded.

**Delivered so far (PR #314):** the harness, its three self-tests, and one real defect — the landing
screen's Login button was `height(56.dp)` around a `titleMedium` label, which is 41 dp of text in a
40 dp box at 2×. Now `heightIn(min = 56.dp)`. A `verticalScroll` was tried and reverted: at 3× the
content still fits.

## Risks

- **`hasVisualOverflow` is not "looks bad".** Overlapping siblings, or a chip that fits but touches
  its neighbour, will not trip it. This closes the clipping class, not every layout defect at 2×.
- **Some clipping is intentional** (ellipsised session titles). Those assertions must be explicit
  and local, and the PR body should list them rather than hide them.
- **The clamp changes behaviour** for users who set both multipliers high. That is a product
  decision, not a test result — it belongs in the PR description, not in a code comment.
- **This is an audit, not a sweep.** Touching 230 sites with a regex will break icons; the bucket
  list in Task 2 is what keeps the change reviewable.

---

# Out of scope

- RTL shaping audit, emoji fallback on wasm, and the `lineHeight` leftovers in
  `AutoScrollingTitleText` — each is its own question.
- Roborazzi goldens: not re-recorded in either PR. If a change here touches a golden screen, the
  golden is re-recorded only because the *pixels* changed, and that is stated in the PR.
