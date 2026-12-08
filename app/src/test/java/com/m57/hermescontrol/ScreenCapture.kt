package com.m57.hermescontrol

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.runComposeUiTest
import com.github.takahirom.roborazzi.captureRoboImage
import com.m57.hermescontrol.theme.HermesControlTheme
import com.m57.hermescontrol.theme.ThemePreference
import com.m57.hermescontrol.theme.ThemePreset

/**
 * The one owner of how a screen becomes a pixel capture.
 *
 * Every screen capture used to repeat the theme, the content lambda and the asset path. That
 * is fifteen lines of coincidence per class, and one owner is what stops the captures from
 * drifting apart — a theme change is one edit here, not twelve.
 *
 * The qualifier lives on each class via @Config, because Robolectric reads it before the test
 * body runs; [CAPTURE_QUALIFIERS] is here so the string has a name instead of twelve copies.
 */
internal const val CAPTURE_QUALIFIERS = "w460dp-h920dp-420dpi"

@OptIn(ExperimentalTestApi::class)
internal fun captureScreen(
    name: String,
    themePreference: ThemePreference = ThemePreference.DARK,
    themePreset: ThemePreset = ThemePreset.DEFAULT,
    content: @Composable () -> Unit,
) = runComposeUiTest {
    setContent {
        HermesControlTheme(
            themePreference = themePreference,
            useDynamicColors = false,
            themePreset = themePreset,
        ) {
            content()
        }
    }
    onRoot().captureRoboImage("src/test/assets/roborazzi/$name.png")
}
