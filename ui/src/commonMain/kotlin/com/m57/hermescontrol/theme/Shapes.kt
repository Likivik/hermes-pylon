package com.m57.hermescontrol.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/**
 * Unified shape system — aligned to 8 dp rhythm (4/8/12/16/28).
 *
 * | Token        | Radius | Use case                              |
 * |--------------|--------|---------------------------------------|
 * | extraSmall   | 4 dp   | Chips, badges, inline toggles         |
 * | small        | 8 dp   | Text fields, small cards, small FAB   |
 * | medium       | 12 dp  | Standard cards, list rows, dialogs    |
 * | large        | 16 dp  | Large cards, bottom sheets, FAB       |
 * | extraLarge   | 28 dp  | Feature cards, full-bleed surfaces   |
 *
 * Declared here, once; [Radius] exposes them as plain values because `MaterialTheme.shapes` needs a
 * composable to read, but a shape is also built at top level — a
 * `Modifier.clip`, a constant in a defaults object, a `val` beside the composable that uses it.
 * Those sites take [Radius] and stay out of the composition, with the same numbers behind both.
 */
object Radius {
    val extraSmall = 4.dp
    val small = 8.dp
    val medium = 12.dp
    val large = 16.dp
    val extraLarge = 28.dp
}

/** The Material3 shape set, derived from [Radius] so the tokens have one source. */
val HermesShapes =
    Shapes(
        extraSmall = RoundedCornerShape(Radius.extraSmall),
        small = RoundedCornerShape(Radius.small),
        medium = RoundedCornerShape(Radius.medium),
        large = RoundedCornerShape(Radius.large),
        extraLarge = RoundedCornerShape(Radius.extraLarge),
    )
