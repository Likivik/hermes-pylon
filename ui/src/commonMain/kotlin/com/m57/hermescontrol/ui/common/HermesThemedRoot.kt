package com.m57.hermescontrol.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.m57.hermescontrol.data.local.AuthManager
import com.m57.hermescontrol.data.theme.ThemeState
import com.m57.hermescontrol.theme.HermesControlTheme
import com.m57.hermescontrol.theme.LocalPylonType
import com.m57.hermescontrol.theme.rememberPylonType
import kotlinx.coroutines.flow.Flow

/**
 * The one place a platform entry turns the stored theme into a composition.
 *
 * Both entries used to collect the four theme flows themselves. Android collected all four; the
 * browser entry collected none and hard-coded dark, so a stored font scale or preset never reached
 * the screen. Adding a fifth theme input now means changing this file, not every entry point.
 */
@Composable
fun HermesThemedRoot(
    themeState: Flow<ThemeState> = AuthManager.themeState,
    content: @Composable () -> Unit,
) {
    val theme by themeState.collectAsState(initial = ThemeState())
    HermesControlTheme(
        themePreference = theme.preference,
        useDynamicColors = theme.useDynamicColors,
        themePreset = theme.preset,
        chatFontScale = theme.chatFontScale,
    ) {
        // The type roles are built from the theme this root already applies, so a screen never has
        // to reach for `MaterialTheme.typography` itself. Reading them outside this root throws.
        CompositionLocalProvider(LocalPylonType provides rememberPylonType()) {
            content()
        }
    }
}
