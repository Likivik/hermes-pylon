package com.m57.hermescontrol.ui.icons

import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.m57.hermescontrol.generated.resources.material_symbols_outlined
import com.m57.hermescontrol.generated.resources.material_symbols_subset
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.jetbrains.compose.resources.Font

/**
 * Material Symbols rendered as a variable font.
 *
 * Why a font instead of `ImageVector`s: the Material Icons artifacts
 * (`androidx.compose.material:material-icons-extended`) are Android-only and
 * were pinned at 1.7.3 when JetBrains moved to K2, so they are unavailable to
 * wasmJs/JVM. Material Symbols is the maintained successor and ships as a
 * variable font, which Compose Multiplatform supports on every target
 * (variable fonts landed on all platforms in CMP 1.8.0; `FontVariation.Settings`
 * is supported in the resources library).
 *
 * The asset is `material_symbols_outlined.ttf` in `composeResources/font`
 * (variable axes FILL/GRAD/opsz/wght), and `files/material_symbols.codepoints`
 * maps symbol name -> Unicode code point for all 4,301 symbols.
 *
 * The TTF is used rather than the smaller WOFF2 because WOFF2 is web-only:
 * Android's font stack cannot load it, and this is commonMain.
 */
object MaterialSymbols {
    /** Symbol name -> glyph string. Parsed once from the bundled codepoints file. */
    private var cache: Map<String, String>? = null

    /**
     * Names covered by the subset font (`material_symbols_subset.ttf`, built by
     * `scripts/make-icon-subset.sh` from the [HermesIcon] enum plus every
     * catalog-name string literal in `ui/src`). A glyph in this set renders from
     * the ~300 KB subset; anything else falls through to the full 10.7 MB font,
     * which the browser then fetches on demand — once per session, cached after.
     */
    private var subsetNames: Set<String>? = null

    /** One parse at a time: a screen composes dozens of icons at once, and each used to
     *  re-read and re-parse the 4,301-line codepoints file before the first cache fill landed. */
    private val lock = Mutex()

    /**
     * Parse `files/material_symbols.codepoints` (`<name> <hex>` per line) into
     * an ordered name -> glyph map. The file is ~79 KB / 4,301 entries; it is
     * read through Compose resources so it is fetched on demand on web.
     */
    suspend fun entries(): Map<String, String> {
        cache?.let { return it }
        return lock.withLock {
            cache?.let { return@withLock it }
            val parsed =
                Res
                    .readBytes("files/material_symbols.codepoints")
                    .decodeToString()
                    .lineSequence()
                    .mapNotNull { line ->
                        val parts = line.trim().split(' ')
                        if (parts.size != 2) return@mapNotNull null
                        val code = parts[1].toIntOrNull(16) ?: return@mapNotNull null
                        parts[0] to codePointToString(code)
                    }.toMap()
            cache = parsed
            parsed
        }
    }

    /** Look up a symbol's glyph, or null when the name is unknown. */
    suspend fun glyph(name: String): String? = entries()[name]

    private suspend fun loadSubset(): Set<String> {
        subsetNames?.let { return it }
        return lock.withLock {
            subsetNames?.let { return@withLock it }
            val parsed =
                Res
                    .readBytes("files/material_symbols_subset.codepoints")
                    .decodeToString()
                    .lineSequence()
                    .mapNotNull { line -> line.trim().split(' ').firstOrNull()?.takeIf { it.isNotEmpty() } }
                    .toSet()
            subsetNames = parsed
            parsed
        }
    }

    /** True when [name] is covered by the subset font. */
    suspend fun inSubset(name: String): Boolean = name in loadSubset()

    /** Synchronous lookups for composition: non-null once [warm] (or any prior lookup) has run. */
    fun glyphCached(name: String): String? = cache?.get(name)

    fun subsetCached(name: String): Boolean? = subsetNames?.let { name in it }

    /** Fetch and parse both tables ahead of first paint, so the first icon composes with a glyph. */
    suspend fun warm() {
        entries()
        loadSubset()
    }

    /**
     * Code point -> String.
     *
     * Material Symbols live in the private-use area and ~a dozen of them sit
     * above U+FFFF (max is U+FFFFD), so a bare `Char` cannot represent them.
     * Build the UTF-16 surrogate pair explicitly — portable across JVM,
     * Android and wasm (no `Character.toChars` in common code).
     */
    private fun codePointToString(codePoint: Int): String =
        if (codePoint <= 0xFFFF) {
            codePoint.toChar().toString()
        } else {
            val v = codePoint - 0x10000
            val high = (0xD800 + (v shr 10)).toChar()
            val low = (0xDC00 + (v and 0x3FF)).toChar()
            buildString(2) {
                append(high)
                append(low)
            }
        }
}

/**
 * The Material Symbols font family for the given fill state.
 *
 * `@Composable` because the font resource is loaded asynchronously by Compose
 * resources. `filled` drives the FILL axis (0 = outlined, 1 = filled).
 */
@Composable
fun materialSymbolsFamily(filled: Boolean = true): FontFamily {
    // Do NOT wrap this in `remember`: `Font(...)` is a @Composable that
    // recomposes once the resource finishes loading (async on web). Caching the
    // family would pin the pre-load Font instance and leave private-use glyphs
    // rendering as tofu forever.
    val font =
        Font(
            Res.font.material_symbols_outlined,
            variationSettings =
                FontVariation.Settings(
                    // FILL is a custom Material Symbols axis, not one of Compose's
                    // built-in ones, so it is addressed by tag.
                    FontVariation.Setting("FILL", if (filled) 1f else 0f),
                ),
        )
    return FontFamily(font)
}

/**
 * The subset family: same variable axes, 108 known glyphs, ~200 KB instead of
 * 10.7 MB. See [MaterialSymbols.inSubset] for the selection rule — this family
 * must be preferred whenever the glyph is covered, because on web the full font
 * is a main-thread parse of 10.7 MB that stalls every frame in the same second.
 */
@Composable
fun materialSymbolsSubsetFamily(filled: Boolean = true): FontFamily {
    val font =
        Font(
            Res.font.material_symbols_subset,
            variationSettings =
                FontVariation.Settings(
                    FontVariation.Setting("FILL", if (filled) 1f else 0f),
                ),
        )
    return FontFamily(font)
}

/**
 * Render a single Material Symbol by name.
 *
 * [size] is the only knob: the node is laid out at exactly [size] and the glyph is drawn at that
 * point size. The caller's [modifier] is for placement — padding, `testTag`, a clickable parent —
 * never for sizing; `Modifier.size()` here would shrink the slot and cut the glyph instead of
 * scaling it (which is what every 14–20 dp icon did before this).
 *
 * The glyph font's own line box is `1.2 em` (ascent 1056 + descent 96 over upem 960), so the
 * paragraph is centred in the slot rather than clipped to it: without that, 29 of the 109 glyphs in
 * the subset lose their bottoms, because they reach below the em box.
 *
 * Renders nothing when [name] is not in the catalog — callers should not be handed unknown names,
 * but a missing glyph must never crash a rail row.
 */
@Composable
fun MaterialSymbol(
    name: String,
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    tint: Color = LocalContentColor.current,
    filled: Boolean = true,
    contentDescription: String? = null,
) {
    // Seeded synchronously: once `MaterialSymbols.warm()` ran (the entry gate awaits it),
    // the first composition already has the glyph and paints it on the first frame — no
    // one-frame hole per icon. A cache miss (a late or unknown name) falls back to the effect.
    var glyph by remember(name) { mutableStateOf(MaterialSymbols.glyphCached(name)) }
    var useSubset by remember(name) { mutableStateOf(MaterialSymbols.subsetCached(name) ?: true) }
    LaunchedEffect(name) {
        if (glyph == null) glyph = MaterialSymbols.glyph(name)
        // Default true so the common (subset-covered) path never flashes; a
        // name outside the subset flips to the full family, whose first
        // composition triggers its one-time fetch.
        useSubset = MaterialSymbols.inSubset(name)
    }
    val symbol = glyph ?: return
    SymbolGlyph(
        glyph = symbol,
        useSubset = useSubset,
        modifier = modifier,
        size = size,
        tint = tint,
        filled = filled,
        contentDescription = contentDescription,
    )
}

/**
 * Renders an already-resolved glyph. The typed [HermesIcon] path calls this directly, so a
 * compiled-in icon never consults the codepoints tables or awaits a coroutine.
 */
@Composable
internal fun SymbolGlyph(
    glyph: String,
    useSubset: Boolean,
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
        fontFamily = if (useSubset) materialSymbolsSubsetFamily(filled) else materialSymbolsFamily(filled),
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

/** The shipped icon font's line box: (ascent 1056 + descent 96) / upem 960. Pinned by IconSizeTest. */
private const val LINE_BOX_EM = 1.2f
