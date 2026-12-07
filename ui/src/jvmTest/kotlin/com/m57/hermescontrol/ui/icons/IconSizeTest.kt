package com.m57.hermescontrol.ui.icons

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.m57.hermescontrol.theme.HermesControlTheme
import com.m57.hermescontrol.ui.common.HermesIconButton
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * An icon is drawn at the size its call site asked for, and never larger than the slot it was given.
 *
 * The bug this protects against: the glyph's point size came from the `size` parameter while the
 * layout box came from the caller's modifier, so `modifier = Modifier.size(16.dp)` drew a 24 sp glyph
 * clipped to 16 dp. Measured at 14–20 dp, half of the icon's own pixels were the wrong picture.
 *
 * A JVM test, not a common one: it captures pixels, and the browser renderer clips at measure time, so
 * the same assertions would report a false green there (the reason `TextScaleTest` is also `jvmTest`).
 * The two controls at the end keep the comparator honest — one glyph that must match, one that must
 * not. Without them a green here proves only that the comparison ran.
 */
@OptIn(ExperimentalTestApi::class)
class IconSizeTest {
    @Test
    fun an_icon_occupies_exactly_its_size() {
        for (size in listOf(14, 16, 20, 24)) {
            val box = iconBox(size)
            assertEquals(px(size), box.width, "width at $size dp")
            assertEquals(px(size), box.height, "height at $size dp")
        }
    }

    @Test
    fun a_placement_modifier_adds_its_space_without_shrinking_the_glyph() {
        val box = iconBox(size = 16, modifier = Modifier.padding(end = 4.dp))

        assertEquals(px(20), box.width)
        assertEquals(px(16), box.height)
    }

    @Test
    fun the_glyph_sits_centred_in_its_slot() {
        val slot = 24
        val ink =
            inkBox(
                shot(slot) { HermesSymbol(icon = HermesIcon.Settings, contentDescription = null, size = slot.dp) },
                0,
                px(slot),
            )

        val above = ink.top
        val below = px(slot) - 1 - ink.bottom
        assertTrue(
            abs(above - below) <= 1,
            "glyph is not centred: ${above}px above, ${below}px below (bbox ${ink.bbox()})",
        )
    }

    @Test
    fun the_shipped_font_line_box_is_one_and_a_fifth_em() {
        // The wrapper seeds its em-box shift from this ratio. If the font is replaced, this fails
        // before every icon in the app drifts off centre.
        val glyph = 24
        val results = mutableListOf<TextLayoutResult>()
        var lineBox = 0f
        runComposeUiTest {
            setContent {
                Box(modifier = Modifier.size(glyph.dp)) { ReferenceGlyph(glyph.dp) }
            }
            onNodeWithTag("glyph").fetchSemanticsNode().config
                .getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
            lineBox = results.single().multiParagraph.height
        }

        val ratio = lineBox / px(glyph)
        assertTrue(ratio in 1.15..1.25, "line box is ${ratio}em, expected 1.2em")
    }

    @Test
    fun an_icon_button_draws_a_twenty_dp_glyph() {
        // The shape every row in the app uses: a 40 dp target with a 20 dp glyph.
        val target = 40
        val glyph = 20
        val button =
            shot(target) { HermesIconButton(icon = HermesIcon.Settings, contentDescription = null, onClick = {}) }
        val reference = shot(glyph) { ReferenceGlyph(glyph.dp) }

        val origin = px((target - glyph) / 2)
        val drawn = glyph(button, origin)
        val expected = glyph(reference, 0)

        assertTrue(
            drawn.centredIn(origin, px(glyph)),
            "the button's glyph is not centred in its $glyph dp slot: ${drawn.describe()}",
        )
        assertTrue(
            drawn.sameSizeAs(expected),
            "the button draws ${drawn.describe()} where a $glyph dp glyph is ${expected.describe()}",
        )
    }

    @Test
    fun control_the_metric_accepts_an_identical_glyph() {
        val reference = shot(20) { ReferenceGlyph(20.dp) }
        val drawn = glyph(reference, 0)

        assertTrue(drawn.sameSizeAs(drawn), "the metric rejected a glyph against itself: ${drawn.describe()}")
    }

    @Test
    fun control_the_metric_rejects_an_oversized_glyph() {
        // 24 sp inside a 20 dp box is exactly the shape the old call sites produced.
        val em = 24.dp
        val oversized =
            shot(20) {
                Text(
                    text = GLYPH,
                    modifier = Modifier.size(20.dp),
                    fontFamily = materialSymbolsSubsetFamily(),
                    fontSize = with(LocalDensity.current) { em.toSp() },
                    lineHeight = with(LocalDensity.current) { em.toSp() },
                    maxLines = 1,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        val drawn = glyph(oversized, 0)

        assertFalse(
            drawn.centredIn(0, px(20)),
            "the metric accepted an oversized glyph as centred: ${drawn.describe()}",
        )
    }

    // ── helpers ─────────────────────────────────────────────────────────────

    private class BoxSize(val width: Int, val height: Int)

    private fun iconBox(
        size: Int,
        modifier: Modifier = Modifier,
    ): BoxSize {
        var box = BoxSize(0, 0)
        runComposeUiTest {
            setContent {
                captureDensity()
                Box(Modifier.size(200.dp)) {
                    Box(Modifier.testTag("wrap")) {
                        HermesSymbol(
                            icon = HermesIcon.Settings,
                            contentDescription = null,
                            modifier = modifier,
                            size = size.dp,
                        )
                    }
                }
            }
            val node = onNodeWithTag("wrap").fetchSemanticsNode()
            box = BoxSize(node.size.width, node.size.height)
        }
        return box
    }

    /** The glyph drawn the way the wrapper must draw it: point size equals the slot. */
    @Composable
    private fun ReferenceGlyph(size: Dp) {
        Text(
            text = GLYPH,
            modifier = Modifier.testTag("glyph").size(size),
            fontFamily = materialSymbolsSubsetFamily(),
            fontSize = with(LocalDensity.current) { size.toSp() },
            lineHeight = with(LocalDensity.current) { size.toSp() },
            maxLines = 1,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    @Composable
    private fun captureDensity() {
        density = LocalDensity.current.density
    }

    private class Shot(val pixels: IntArray, val width: Int)

    private fun shot(
        stageDp: Int,
        content: @Composable () -> Unit,
    ): Shot {
        var shot: Shot? = null
        runComposeUiTest {
            setContent {
                HermesControlTheme {
                    captureDensity()
                    Box(
                        modifier = Modifier.background(Color.White).testTag("stage").size(stageDp.dp),
                        contentAlignment = Alignment.TopStart,
                    ) {
                        content()
                    }
                }
            }
            val pixels = onNodeWithTag("stage").captureToImage().toPixelMap()
            shot =
                Shot(
                    IntArray(pixels.width * pixels.height) { index ->
                        val colour = pixels[index % pixels.width, index / pixels.width]
                        ((colour.red * 255).roundToInt() shl 16) or
                            ((colour.green * 255).roundToInt() shl 8) or
                            (colour.blue * 255).roundToInt()
                    },
                    pixels.width,
                )
        }
        return shot ?: error("stage captured nothing")
    }

    private class InkBox(val left: Int, val top: Int, val width: Int, val height: Int) {
        val bottom: Int get() = top + height - 1

        fun bbox(): String = "($left,$top) ${width}x$height"
    }

    /** The ink of whatever was drawn inside the [span]-square starting at ([origin], [origin]). */
    private fun inkBox(
        shot: Shot,
        origin: Int,
        span: Int,
    ): InkBox {
        var left = Int.MAX_VALUE
        var top = Int.MAX_VALUE
        var right = -1
        var bottom = -1
        for (y in origin until origin + span) {
            for (x in origin until origin + span) {
                if (shot.pixels[y * shot.width + x] != WHITE) {
                    if (x < left) left = x
                    if (y < top) top = y
                    if (x > right) right = x
                    if (y > bottom) bottom = y
                }
            }
        }
        return if (right < 0) InkBox(origin, origin, 0, 0) else InkBox(left, top, right - left + 1, bottom - top + 1)
    }

    /** A drawn glyph: where its ink is, and how much of it there is. */
    private class Glyph(val box: InkBox, val area: Int) {
        /** Within a pixel of the reference's ink box — the same picture at the same point size. */
        fun sameSizeAs(other: Glyph): Boolean =
            abs(box.width - other.box.width) <= 1 && abs(box.height - other.box.height) <= 1

        /**
         * Equal space above and below, left and right, inside the slot that starts at [origin].
         *
         * This is what the old call sites failed: a 24 sp glyph clipped by a 16–20 dp box sat flush
         * against the bottom edge while the box's own top carried the slack.
         */
        fun centredIn(
            origin: Int,
            slotPx: Int,
        ): Boolean {
            val above = box.top - origin
            val below = origin + slotPx - 1 - box.bottom
            val left = box.left - origin
            val right = origin + slotPx - 1 - (box.left + box.width - 1)
            return abs(above - below) <= 1 && abs(left - right) <= 1
        }

        fun describe(): String = "${box.bbox()}, ${area}px of ink"
    }

    private fun glyph(
        shot: Shot,
        origin: Int,
    ): Glyph {
        val span = shot.width - origin
        var area = 0
        for (y in origin until origin + span) {
            for (x in origin until origin + span) {
                if (shot.pixels[y * shot.width + x] != WHITE) area++
            }
        }
        return Glyph(inkBox(shot, origin, span), area)
    }

    private fun px(value: Int): Int = (value * density).roundToInt()

    private companion object {
        const val GLYPH = "\uE8B8"
        const val WHITE = 0xFFFFFF
        var density = 1f
    }
}
