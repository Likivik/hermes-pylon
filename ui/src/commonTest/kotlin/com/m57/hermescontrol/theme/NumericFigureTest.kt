package com.m57.hermescontrol.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Digits are tabular everywhere: `1` occupies the same advance as `8`.
 *
 * The failure this prevents is visible, not theoretical. A counter that reads `99%` and then `100%`
 * with proportional figures gets wider by a digit's worth of ink, and every row, chip and column
 * beside it shifts. There is no layout test that catches that, so the feature is pinned here and
 * measured: two strings of equal length must have equal width.
 */
@OptIn(ExperimentalTestApi::class)
class NumericFigureTest {
    @Test
    fun digits_have_one_width() =
        runComposeUiTest {
            var measurer: TextMeasurer? = null
            var style: TextStyle? = null
            setContent {
                HermesControlTheme {
                    measurer = rememberTextMeasurer()
                    style = MaterialTheme.typography.bodyMedium
                }
            }
            val m = requireNotNull(measurer)
            val s = requireNotNull(style)
            // 111 and 888: same glyph count, very different ink. Equal width only with `tnum`.
            val narrow = m.measure("111", s).size.width
            val wide = m.measure("888", s).size.width
            assertEquals(narrow, wide, "digits are proportional: $narrow vs $wide px")
        }

    @Test
    fun every_role_is_tabular() =
        runComposeUiTest {
            var type: Typography? = null
            setContent { type = pylonTypography() }
            val t = requireNotNull(type)
            val roles =
                mapOf(
                    "displayLarge" to t.displayLarge,
                    "displayMedium" to t.displayMedium,
                    "displaySmall" to t.displaySmall,
                    "headlineLarge" to t.headlineLarge,
                    "headlineMedium" to t.headlineMedium,
                    "headlineSmall" to t.headlineSmall,
                    "titleLarge" to t.titleLarge,
                    "titleMedium" to t.titleMedium,
                    "titleSmall" to t.titleSmall,
                    "bodyLarge" to t.bodyLarge,
                    "bodyMedium" to t.bodyMedium,
                    "bodySmall" to t.bodySmall,
                    "labelLarge" to t.labelLarge,
                    "labelMedium" to t.labelMedium,
                    "labelSmall" to t.labelSmall,
                )
            roles.forEach { (name, role) ->
                assertEquals("tnum", role.fontFeatureSettings, "$name has no tabular figures")
            }
        }
}
