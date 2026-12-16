package com.m57.hermescontrol.ui.icons

import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.m57.hermescontrol.generated.resources.Res
import com.m57.hermescontrol.generated.resources.material_symbols_subset
import org.jetbrains.compose.resources.Font

/**
 * Renders an already-resolved glyph.
 *
 * The typed [HermesIcon] path calls this directly with the glyph constant baked into the enum
 * entry: synchronous and total — no codepoints table, no coroutine, no subset-membership check
 * and no fallback to the full 10.7 MB font (which is no longer shipped to the browser).
 */
@Composable
internal fun SymbolGlyph(
    glyph: String,
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    tint: Color = LocalContentColor.current,
    filled: Boolean = true,
    contentDescription: String? = null,
) {
    val density = LocalDensity.current
    val fontSize = with(density) { size.toSp() }
    val slotPx = with(density) { size.toPx() }
    // Seeded with the shipped font's own line box so the first frame is already centred, then
    // refreshed from what the paragraph measured; a replacement font moves the number with it.
    var naturalPx by remember(size) { mutableStateOf(slotPx * LINE_BOX_EM) }
    // The icon is drawn as a Text whose *content is the ligature glyph* — without this
    // the semantics tree reads a stray letter for every icon, and a labelled icon-only
    // button ends up with no name at all (the label sat on an unmerged sibling node).
    // Clearing first keeps the glyph out of the tree; the label, when there is one, is the
    // whole semantics of the icon and merges up into the button that owns it.
    val semanticsModifier =
        modifier.clearAndSetSemantics {
            contentDescription?.let { this.contentDescription = it }
        }
    Text(
        text = glyph,
        modifier =
            semanticsModifier
                .size(size)
                .drawWithContent {
                    val slack = (naturalPx - slotPx) / 2f
                    clipRect {
                        translate(top = -slack) { this@drawWithContent.drawContent() }
                    }
                },
        color = tint,
        fontFamily = materialSymbolsSubsetFamily(filled),
        // An icon is a glyph, not text: this font's line box must equal its point size or the taller
        // symbols are cut. The one place where a size is allowed to set a line height.
        fontSize = fontSize,
        lineHeight = fontSize,
        maxLines = 1,
        // The paragraph is taller than the slot by design; the draw modifier above trims the slack
        // evenly. Clipping here would cut the bottom of the glyph before it could be centred.
        overflow = TextOverflow.Visible,
        onTextLayout = { naturalPx = it.multiParagraph.height },
    )
}

/**
 * The shipped icon font: the subset (one TTF, variable FILL axis). The full 10.7 MB font and the
 * codepoints tables are build-time inputs only; they never ship to the browser.
 */
@Composable
fun materialSymbolsSubsetFamily(filled: Boolean = true): FontFamily {
    // Do NOT wrap this in `remember`: `Font(...)` is a @Composable that
    // recomposes once the resource finishes loading (async on web). Caching the
    // family would pin the pre-load Font instance and leave private-use glyphs
    // rendering as tofu forever.
    val font =
        Font(
            Res.font.material_symbols_subset,
            variationSettings =
                FontVariation.Settings(
                    // FILL is a custom Material Symbols axis, not one of Compose's
                    // built-in ones, so it is addressed by tag.
                    FontVariation.Setting("FILL", if (filled) 1f else 0f),
                ),
        )
    return FontFamily(font)
}

/** The shipped icon font's line box: (ascent 1056 + descent 96) / upem 960. Pinned by IconSizeTest. */
private const val LINE_BOX_EM = 1.2f
