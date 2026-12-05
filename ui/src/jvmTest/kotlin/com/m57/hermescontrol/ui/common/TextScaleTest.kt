package com.m57.hermescontrol.ui.common

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.m57.hermescontrol.theme.HermesControlTheme
import com.m57.hermescontrol.ui.landing.LandingScreen
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Text must survive the largest font scale the platform offers.
 *
 * There is no screenshot here on purpose: this asks the layout what happened instead of asking a
 * human to notice it in a picture.
 *
 * A JVM test, not a common one. On `wasmJsBrowserTest` the same 24 dp box holding 28 sp text is
 * reported as fitting — Skiko clips at measure time, so neither `hasVisualOverflow` nor the
 * paragraph-height comparison sees it. The harness therefore protects the JVM and Android layout
 * path only; say so rather than shipping a test that is green on every platform for the wrong
 * reason.
 */
@OptIn(ExperimentalTestApi::class)
class TextScaleTest {
    @Test
    fun a_plain_text_is_not_reported_as_clipped() {
        // Control: if this reports overflow, the flag is unreliable on this renderer and the
        // harness must not be trusted for anything else.
        val clipped = clippedTextAtScale(1.0f) { androidx.compose.material3.Text("hello") }
        assertTrue(clipped.isEmpty(), "control reported clipped: $clipped")
    }

    @Test
    fun text_in_a_fixed_height_box_is_reported() {
        // The harness self-test: a 24 dp box cannot hold 14 sp text at 2x. If this passes, the
        // detection is broken and every other green here is meaningless.
        val clipped =
            clippedTextAtScale(2.0f) {
                androidx.compose.foundation.layout.Box(
                    androidx.compose.ui.Modifier.height(24.dp),
                ) {
                    androidx.compose.material3.Text("clipped", style = MaterialTheme.typography.bodyMedium)
                }
            }
        assertTrue(clipped.isNotEmpty(), "a 24 dp box hid 28 sp text and nothing reported it")
    }

    @Test
    fun a_text_row_grows_instead_of_cutting_its_label() {
        // What PylonTextRow buys: the same row, same text, same scale, one of them with a minimum
        // height instead of a fixed one.
        val withPrimitive =
            clippedTextAtScale(2.0f) {
                PylonTextRow(modifier = androidx.compose.ui.Modifier.fillMaxWidth(), minHeight = 24.dp) {
                    androidx.compose.material3.Text("Save changes", style = MaterialTheme.typography.bodyMedium)
                }
            }
        assertTrue(withPrimitive.isEmpty(), "PylonTextRow cut its label: $withPrimitive")

        val withFixedHeight =
            clippedTextAtScale(2.0f) {
                androidx.compose.foundation.layout.Row(
                    modifier = androidx.compose.ui.Modifier.fillMaxWidth().height(24.dp),
                ) {
                    androidx.compose.material3.Text("Save changes", style = MaterialTheme.typography.bodyMedium)
                }
            }
        assertTrue(
            withFixedHeight.isNotEmpty(),
            "the control did not clip, so this test proves nothing: $withFixedHeight",
        )
    }

    @Test
    fun the_landing_screen_survives_three_times_type() {
        val clipped = clippedTextAtScale(3.0f) { LandingScreen(onAuthLogin = {}) }
        assertTrue(clipped.isEmpty(), "clipped at 2x: $clipped")
    }
}

/**
 * Render [content] through the real theme at [fontScale] and name every clipped text node.
 *
 * Rendered inside `HermesControlTheme` because that is what provides the type roles; the density is
 * provided outside it so non-chat screens get the platform scale without the chat multiplier.
 */
@OptIn(ExperimentalTestApi::class)
fun clippedTextAtScale(
    fontScale: Float,
    content: @Composable () -> Unit,
): List<String> {
    var clipped: List<String> = emptyList()
    runComposeUiTest {
        setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
                HermesControlTheme {
                    content()
                }
            }
        }
        clipped = clippedTexts()
    }
    return clipped
}

/**
 * Text taller or wider than the box it was given.
 *
 * `TextLayoutResult.hasVisualOverflow` cannot be used here: on this renderer it reports overflow for
 * `Text("hello")` in an unconstrained parent, which is a false positive that would have turned the
 * whole harness into noise. The paragraph's own measured size against the laid-out size is the same
 * fact, measured rather than flagged.
 */
@OptIn(ExperimentalTestApi::class)
private fun TextLayoutResult.wasCut(): Boolean = multiParagraph.height > size.height

/** Every text node whose layout was cut by its box, with the text for the failure message. */
@OptIn(ExperimentalTestApi::class)
private fun ComposeUiTest.clippedTexts(): List<String> =
    onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult))
        .fetchSemanticsNodes()
        .mapNotNull { node ->
            val text =
                node.config.getOrNull(SemanticsProperties.Text)
                    .orEmpty()
                    .joinToString("") { it.text }
            val results = mutableListOf<TextLayoutResult>()
            node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
            if (results.any { it.wasCut() }) {
                val r = results.first()
                "$text <box=${r.size.height}dp-ish needed=${r.multiParagraph.height.toInt()} lines=${r.lineCount}>"
            } else {
                null
            }
        }
