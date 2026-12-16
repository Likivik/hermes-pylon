package com.m57.hermescontrol.ui.icons

import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Draws [icon].
 *
 * The enum entry carries its glyph constant (see the generated `HermesIcon.gen.kt`), so this
 * path is synchronous and total: no codepoints lookup, no coroutine, no subset-membership check
 * and no fallback to the full font. [MaterialSymbol] remains for names only known at runtime.
 */
@Composable
fun HermesSymbol(
    icon: HermesIcon,
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    tint: Color = LocalContentColor.current,
    filled: Boolean = true,
    contentDescription: String? = null,
) {
    SymbolGlyph(
        glyph = icon.glyph,
        useSubset = true,
        modifier = modifier,
        size = size,
        tint = tint,
        filled = filled,
        contentDescription = contentDescription,
    )
}
