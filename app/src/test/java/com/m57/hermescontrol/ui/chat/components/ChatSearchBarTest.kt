package com.m57.hermescontrol.ui.chat.components

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsFocused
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
class ChatSearchBarTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun clearEmptiesTheQueryAndKeepsSearchOpen() {
        val query = mutableStateOf("wasm")
        var closed = 0
        compose.setContent {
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

        compose.onNodeWithTag("chat_search_clear").performClick()

        assertEquals("", query.value)
        assertEquals(0, closed)
    }

    @Test
    fun clearOnAnEmptyQueryClosesSearch() {
        var closed = 0
        compose.setContent {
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

        compose.onNodeWithTag("chat_search_clear").performClick()

        assertEquals(1, closed)
    }

    @Test
    fun theCounterIsHiddenWithoutATerm() {
        compose.setContent {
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

        compose.onNodeWithTag("chat_search_counter").assertDoesNotExist()
    }

    @Test
    fun theCounterShowsPositionAndTotal() {
        compose.setContent {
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

        compose.onNodeWithTag("chat_search_counter").assertExists()
    }

    @Test
    fun theFieldTakesFocusWhenTheBarAppears() {
        // The user reported the bar "looks inactive": the caret was drawn in the default black. The
        // colour is a paint and cannot be asserted here, but focus is the part that can: without it
        // there would be no caret at all, whatever the colour.
        compose.setContent {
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

        compose.onNodeWithTag("chat_search_field").assertIsFocused()
    }
}
