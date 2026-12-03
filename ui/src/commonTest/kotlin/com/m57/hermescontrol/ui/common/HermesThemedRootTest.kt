package com.m57.hermescontrol.ui.common

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runComposeUiTest
import com.m57.hermescontrol.data.theme.ThemePreference
import com.m57.hermescontrol.data.theme.ThemeState
import com.m57.hermescontrol.theme.LocalChatFontScale
import com.m57.hermescontrol.theme.LocalThemePreference
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The browser entry painted `ThemePreference.DARK` regardless of the stored theme, so the font
 * scale slider did nothing on the phone. The root is the contract both entries must satisfy.
 */
@OptIn(ExperimentalTestApi::class)
class HermesThemedRootTest {
    @Test
    fun root_provides_the_stored_theme() =
        runComposeUiTest {
            val state =
                MutableStateFlow(
                    ThemeState(preference = ThemePreference.LIGHT, chatFontScale = 1.3f),
                )
            var seenPreference: ThemePreference? = null
            var seenScale: Float? = null

            setContent {
                HermesThemedRoot(themeState = state) {
                    seenPreference = LocalThemePreference.current
                    seenScale = LocalChatFontScale.current
                }
            }

            waitForIdle()

            assertEquals(ThemePreference.LIGHT, seenPreference)
            assertEquals(1.3f, seenScale)
        }

    @Test
    fun root_follows_later_changes() =
        runComposeUiTest {
            val state = MutableStateFlow(ThemeState(chatFontScale = 1.0f))
            var seenScale by mutableStateOf(0f)

            setContent {
                HermesThemedRoot(themeState = state) {
                    seenScale = LocalChatFontScale.current
                }
            }

            waitForIdle()
            assertEquals(1.0f, seenScale)

            state.value = state.value.copy(chatFontScale = 1.5f)
            waitForIdle()

            assertEquals(1.5f, seenScale)
        }
}
