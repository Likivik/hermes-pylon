package com.m57.hermescontrol.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

/** Width of the hairline around floating card surfaces and message bubbles. */
val HermesCardBorderWidth = 1.dp

/** Alpha applied to `outline` for the unified card/bubble hairline. */
const val HERMES_CARD_BORDER_ALPHA = 0.12f

/**
 * The one hairline for floating chrome (top bar, rail, composer) and message bubbles.
 *
 * State borders (focused input, dismissible chips) stay separate: they signal interaction, not
 * card edges.
 */
@Composable
fun HermesCardBorder(): BorderStroke =
    BorderStroke(
        width = HermesCardBorderWidth,
        color = MaterialTheme.colorScheme.outline.copy(alpha = HERMES_CARD_BORDER_ALPHA),
    )
