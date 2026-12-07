package com.m57.hermescontrol.data.theme

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * Every input that decides how the app looks, in one snapshot.
 *
 * The four values lived in four separate flows, and each platform entry collected them by hand.
 * Android collected all four; the browser entry collected none, so a stored font scale never
 * reached the screen there. A single snapshot makes "forgot one" impossible to express.
 */
data class ThemeState(
    val preference: ThemePreference = ThemePreference.SYSTEM,
    val preset: ThemePreset = ThemePreset.DEFAULT,
    val useDynamicColors: Boolean = false,
    val chatFontScale: Float = 1.0f,
    val uiFont: String = "ONEST",
)

/**
 * Combines the four stored inputs into one state.
 *
 * Kept a pure function so it can be tested without a store: `AuthManager` is an object, and
 * stubbing it in a test would stub away the very combining this function exists to prove.
 * `distinctUntilChanged` matters — `combine` re-emits on every upstream emission, including
 * values that did not change.
 */
fun combineThemeState(
    preference: Flow<ThemePreference>,
    preset: Flow<ThemePreset>,
    useDynamicColors: Flow<Boolean>,
    chatFontScale: Flow<Float>,
    uiFont: Flow<String>,
): Flow<ThemeState> =
    combine(
        preference,
        preset,
        useDynamicColors,
        chatFontScale,
        uiFont,
    ) { themePreference, themePreset, dynamicColors, fontScale, typeface ->
        ThemeState(
            preference = themePreference,
            preset = themePreset,
            useDynamicColors = dynamicColors,
            chatFontScale = fontScale,
            uiFont = typeface,
        )
    }.distinctUntilChanged()
