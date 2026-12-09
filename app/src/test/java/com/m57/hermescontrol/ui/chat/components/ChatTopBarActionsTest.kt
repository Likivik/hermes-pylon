package com.m57.hermescontrol.ui.chat.components

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import com.m57.hermescontrol.theme.HermesControlTheme
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.junit.jupiter.RobolectricExtension

@ExtendWith(RobolectricExtension::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi", application = android.app.Application::class)
@OptIn(ExperimentalTestApi::class)
class ChatTopBarActionsTest {
    private fun ComposeUiTest.setActions(
        isRefreshing: Boolean = false,
        onNewSession: () -> Unit = {},
        onSearch: () -> Unit = {},
        onRefresh: () -> Unit = {},
        onChatSettings: () -> Unit = {},
    ) {
        setContent {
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
    fun menuIsClosedUntilTheButtonIsTapped() =
        runComposeUiTest {
            setActions()

            onNodeWithTag("chat_actions_refresh").assertDoesNotExist()
        }

    @Test
    fun theButtonOpensTheMenu() =
        runComposeUiTest {
            setActions()

            onNodeWithTag("chat_actions_button").performClick()
            waitForIdle()

            onNodeWithTag("chat_actions_new_session").assertExists()
            onNodeWithTag("chat_actions_search").assertExists()
            onNodeWithTag("chat_actions_settings").assertExists()
            onNodeWithTag("chat_actions_refresh").assertExists()
        }

    @Test
    fun searchFiresTheSearchCallback() =
        runComposeUiTest {
            var searches = 0
            setActions(onSearch = { searches++ })

            onNodeWithTag("chat_actions_button").performClick()
            waitForIdle()
            onNodeWithTag("chat_actions_search").performClick()

            assertEquals(1, searches)
        }

    @Test
    fun chatSettingsFiresTheCallback() =
        runComposeUiTest {
            var opened = 0
            setActions(onChatSettings = { opened++ })

            onNodeWithTag("chat_actions_button").performClick()
            waitForIdle()
            onNodeWithTag("chat_actions_settings").performClick()

            assertEquals(1, opened)
        }

    @Test
    fun refreshIsNotClickableWhileRefreshing() =
        runComposeUiTest {
            setActions(isRefreshing = true)

            onNodeWithTag("chat_actions_button").performClick()
            waitForIdle()

            onNodeWithTag("chat_actions_refresh").assertIsNotEnabled()
        }
}
