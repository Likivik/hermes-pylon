package com.m57.hermescontrol.ui.chat

import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalMediaQueryApi
import androidx.compose.ui.UiMediaScope
import androidx.compose.ui.mediaQuery

/**
 * Whether the pointer can aim at a small target.
 *
 * This is the one thing that has to come from the platform: input hardware is not visible to layout.
 * Width, by contrast, comes from the container — the chat shell reads `maxWidth` from a
 * `BoxWithConstraints` and passes it to [chatLayoutMode] — because `mediaQuery`'s `windowWidth`
 * reports nothing usable for the browser target as of CMP 1.13.0 (measured: a 1280 dp window still
 * resolved to the narrow case), which would silently pin every window to a drawer.
 *
 * Unknown input (`Unknown`, `None`) is treated as coarse: the drawer is the safe shape.
 */
@OptIn(ExperimentalMediaQueryApi::class)
@Composable
fun rememberFinePointer(): Boolean = mediaQuery { pointerPrecision == UiMediaScope.PointerPrecision.Fine }
