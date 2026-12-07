package com.m57.hermescontrol.ui.chat.components

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.m57.hermescontrol.theme.HermesControlTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi", application = android.app.Application::class)
class ChatTopBarActionsTest {
    @get:Rule
    val compose = createComposeRule()

    private fun setActions(
        isSearchActive: Boolean = false,
        isRefreshing: Boolean = false,
        onToggleSearch: () -> Unit = {},
        onNewSession: () -> Unit = {},
        onRefresh: () -> Unit = {},
    ) {
        compose.setContent {
            HermesControlTheme {
                ChatTopBarActions(
                    isSearchActive = isSearchActive,
                    isRefreshing = isRefreshing,
                    onToggleSearch = onToggleSearch,
                    onNewSession = onNewSession,
                    onRefresh = onRefresh,
                )
            }
        }
    }

    @Test
    fun menuIsClosedUntilTheButtonIsTapped() {
        setActions()

        compose.onNodeWithTag("chat_actions_refresh").assertDoesNotExist()
    }

    @Test
    fun theButtonOpensTheMenu() {
        setActions()

        compose.onNodeWithTag("chat_actions_button").performClick()
        compose.waitForIdle()

        compose.onNodeWithTag("chat_actions_refresh").assertExists()
        compose.onNodeWithTag("chat_actions_new_session").assertExists()
        compose.onNodeWithTag("chat_actions_search").assertExists()
    }

    @Test
    fun anItemFiresOnceAndClosesTheMenu() {
        var calls = 0
        setActions(onRefresh = { calls++ })

        compose.onNodeWithTag("chat_actions_button").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("chat_actions_refresh").performClick()
        compose.waitForIdle()

        assertEquals(1, calls)
        compose.onNodeWithTag("chat_actions_refresh").assertDoesNotExist()
    }

    @Test
    fun refreshIsNotClickableWhileRefreshing() {
        var calls = 0
        setActions(isRefreshing = true, onRefresh = { calls++ })

        compose.onNodeWithTag("chat_actions_button").performClick()
        compose.waitForIdle()

        // Clicking a disabled item throws instead of reporting zero calls, so assert the state.
        compose.onNodeWithTag("chat_actions_refresh").assertIsNotEnabled()
        assertEquals(0, calls)
    }

    @Test
    fun whileSearchIsActiveTheButtonClosesSearchInsteadOfOpeningTheMenu() {
        var toggles = 0
        setActions(isSearchActive = true, onToggleSearch = { toggles++ })

        compose.onNodeWithTag("chat_actions_button").performClick()

        assertEquals(1, toggles)
        compose.onNodeWithTag("chat_actions_refresh").assertDoesNotExist()
    }
}
