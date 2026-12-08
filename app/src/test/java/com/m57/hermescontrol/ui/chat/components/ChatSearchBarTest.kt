package com.m57.hermescontrol.ui.chat.components

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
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
class ChatSearchBarTest {
    @Test
    fun clearEmptiesTheQueryAndKeepsSearchOpen() =
        runComposeUiTest {
            val query = mutableStateOf("wasm")
            var closed = 0
            setContent {
                HermesControlTheme {
                    ChatSearchBar(
                        searchQuery = query.value,
                        onQueryChange = { query.value = it },
                        searchMatchCount = 2,
                        currentMatchIndex = 0,
                        onNavigateUp = {},
                        onNavigateDown = {},
                        onClose = { closed++ },
                    )
                }
            }

            onNodeWithTag("chat_search_clear").performClick()

            assertEquals("", query.value)
            assertEquals(0, closed)
        }

    @Test
    fun clearOnAnEmptyQueryClosesSearch() =
        runComposeUiTest {
            var closed = 0
            setContent {
                HermesControlTheme {
                    ChatSearchBar(
                        searchQuery = "",
                        onQueryChange = {},
                        searchMatchCount = 0,
                        currentMatchIndex = 0,
                        onNavigateUp = {},
                        onNavigateDown = {},
                        onClose = { closed++ },
                    )
                }
            }

            onNodeWithTag("chat_search_clear").performClick()

            assertEquals(1, closed)
        }

    @Test
    fun theCounterIsHiddenWithoutATerm() =
        runComposeUiTest {
            setContent {
                HermesControlTheme {
                    ChatSearchBar(
                        searchQuery = "",
                        onQueryChange = {},
                        searchMatchCount = 3,
                        currentMatchIndex = 0,
                        onNavigateUp = {},
                        onNavigateDown = {},
                        onClose = {},
                    )
                }
            }

            onNodeWithTag("chat_search_counter").assertDoesNotExist()
        }

    @Test
    fun theCounterShowsPositionAndTotal() =
        runComposeUiTest {
            setContent {
                HermesControlTheme {
                    ChatSearchBar(
                        searchQuery = "wasm",
                        onQueryChange = {},
                        searchMatchCount = 3,
                        currentMatchIndex = 1,
                        onNavigateUp = {},
                        onNavigateDown = {},
                        onClose = {},
                    )
                }
            }

            onNodeWithTag("chat_search_counter").assertExists()
        }

    @Test
    fun theFieldTakesFocusWhenTheBarAppears() =
        runComposeUiTest {
            // The user reported the bar "looks inactive": the caret was drawn in the default black. The
            // colour is a paint and cannot be asserted here, but focus is the part that can: without it
            // there would be no caret at all, whatever the colour.
            setContent {
                HermesControlTheme {
                    ChatSearchBar(
                        searchQuery = "",
                        onQueryChange = {},
                        searchMatchCount = 0,
                        currentMatchIndex = 0,
                        onNavigateUp = {},
                        onNavigateDown = {},
                        onClose = {},
                    )
                }
            }

            onNodeWithTag("chat_search_field").assertIsFocused()
        }
}
