package com.m57.hermescontrol.data.theme

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The theme is four independent inputs. Every platform entry used to collect them by hand, and
 * the browser entry collected none of them — so the stored theme never reached the screen.
 * One snapshot makes "forgot a field" impossible to express.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ThemeStateTest {
    @Test
    fun state_carries_every_input() =
        runTest {
            val preference = MutableStateFlow(ThemePreference.SYSTEM)
            val preset = MutableStateFlow(ThemePreset.DEFAULT)
            val useDynamicColors = MutableStateFlow(false)
            val chatFontScale = MutableStateFlow(1.0f)
            val uiFont = MutableStateFlow("ONEST")

            val states = mutableListOf<ThemeState>()
            val job =
                launch(UnconfinedTestDispatcher(testScheduler)) {
                    combineThemeState(preference, preset, useDynamicColors, chatFontScale, uiFont)
                        .collect { states += it }
                }

            assertEquals(listOf(ThemeState()), states, "defaults must not invent a theme")

            chatFontScale.value = 1.3f
            preference.value = ThemePreference.LIGHT
            preset.value = ThemePreset.AMOLED
            useDynamicColors.value = true
            uiFont.value = "ROBOTO"

            assertEquals(
                ThemeState(
                    preference = ThemePreference.LIGHT,
                    preset = ThemePreset.AMOLED,
                    useDynamicColors = true,
                    chatFontScale = 1.3f,
                    uiFont = "ROBOTO",
                ),
                states.last(),
            )

            job.cancel()
        }

    @Test
    fun repeated_identical_inputs_emit_once() =
        runTest {
            val preference = MutableStateFlow(ThemePreference.DARK)
            val preset = MutableStateFlow(ThemePreset.DEFAULT)
            val useDynamicColors = MutableStateFlow(false)
            val chatFontScale = MutableStateFlow(1.15f)
            val uiFont = MutableStateFlow("ONEST")

            var emissions = 0
            val job =
                launch(UnconfinedTestDispatcher(testScheduler)) {
                    combineThemeState(preference, preset, useDynamicColors, chatFontScale, uiFont)
                        .collect { emissions++ }
                }

            chatFontScale.value = 1.15f
            chatFontScale.value = 1.15f

            assertEquals(1, emissions, "an unchanged value must not recompose the theme")

            job.cancel()
        }
}
