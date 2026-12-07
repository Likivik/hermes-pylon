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
        isRefreshing: Boolean = false,
        onNewSession: () -> Unit = {},
        onSearch: () -> Unit = {},
        onRefresh: () -> Unit = {},
        onChatSettings: () -> Unit = {},
    ) {
        compose.setContent {
            HermesControlTheme {
                ChatTopBarActions(
                    isRefreshing = isRefreshing,
                    onNewSession = onNewSession,
                    onSearch = onSearch,
                    onRefresh = onRefresh,
                    onChatSettings = onChatSettings,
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

        compose.onNodeWithTag("chat_actions_new_session").assertExists()
        compose.onNodeWithTag("chat_actions_search").assertExists()
        compose.onNodeWithTag("chat_actions_settings").assertExists()
        compose.onNodeWithTag("chat_actions_refresh").assertExists()
    }

    @Test
    fun searchFiresTheSearchCallback() {
        var searches = 0
        setActions(onSearch = { searches++ })

        compose.onNodeWithTag("chat_actions_button").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("chat_actions_search").performClick()

        assertEquals(1, searches)
    }

    @Test
    fun chatSettingsFiresTheCallback() {
        var opened = 0
        setActions(onChatSettings = { opened++ })

        compose.onNodeWithTag("chat_actions_button").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("chat_actions_settings").performClick()

        assertEquals(1, opened)
    }

    @Test
    fun refreshIsNotClickableWhileRefreshing() {
        setActions(isRefreshing = true)

        compose.onNodeWithTag("chat_actions_button").performClick()
        compose.waitForIdle()

        compose.onNodeWithTag("chat_actions_refresh").assertIsNotEnabled()
    }
}
