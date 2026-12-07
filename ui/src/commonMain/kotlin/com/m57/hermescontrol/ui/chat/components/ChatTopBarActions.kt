package com.m57.hermescontrol.ui.chat.components

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.m57.hermescontrol.generated.resources.Res
import com.m57.hermescontrol.generated.resources.chat_action_close_search
import com.m57.hermescontrol.generated.resources.chat_action_more
import com.m57.hermescontrol.generated.resources.chat_action_search
import com.m57.hermescontrol.generated.resources.content_desc_new_chat
import com.m57.hermescontrol.generated.resources.content_desc_refresh
import com.m57.hermescontrol.ui.icons.HermesIcon
import com.m57.hermescontrol.ui.icons.HermesSymbol
import org.jetbrains.compose.resources.stringResource

/**
 * The chat top bar's right-hand controls, collapsed into one button.
 *
 * Three icons competed with the title at phone width. The menu keeps every action one tap away.
 * While search is active the button is not a menu: it closes search, because a mode whose exit is
 * hidden behind the thing that opened it is a trap.
 */
@Composable
fun ChatTopBarActions(
    isSearchActive: Boolean,
    isRefreshing: Boolean,
    onToggleSearch: () -> Unit,
    onNewSession: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }

    Box(modifier = modifier) {
        IconButton(
            onClick = {
                if (isSearchActive) {
                    onToggleSearch()
                } else {
                    expanded = true
                }
            },
            modifier = Modifier.testTag("chat_actions_button"),
        ) {
            HermesSymbol(
                icon = if (isSearchActive) HermesIcon.Close else HermesIcon.MoreVert,
                contentDescription =
                    stringResource(
                        if (isSearchActive) {
                            Res.string.chat_action_close_search
                        } else {
                            Res.string.chat_action_more
                        },
                    ),
            )
        }

        DropdownMenu(
            expanded = expanded && !isSearchActive,
            onDismissRequest = { expanded = false },
        ) {
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.content_desc_new_chat)) },
                onClick = {
                    expanded = false
                    onNewSession()
                },
                modifier = Modifier.testTag("chat_actions_new_session"),
            )
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.chat_action_search)) },
                onClick = {
                    expanded = false
                    onToggleSearch()
                },
                modifier = Modifier.testTag("chat_actions_search"),
            )
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.content_desc_refresh)) },
                onClick = {
                    expanded = false
                    onRefresh()
                },
                enabled = !isRefreshing,
                modifier = Modifier.testTag("chat_actions_refresh"),
            )
        }
    }
}
