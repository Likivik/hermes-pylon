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
import androidx.compose.ui.unit.dp
import com.m57.hermescontrol.generated.resources.Res
import com.m57.hermescontrol.generated.resources.chat_action_more
import com.m57.hermescontrol.generated.resources.chat_action_search
import com.m57.hermescontrol.generated.resources.content_desc_new_chat
import com.m57.hermescontrol.generated.resources.content_desc_refresh
import com.m57.hermescontrol.generated.resources.screen_settings
import com.m57.hermescontrol.ui.icons.HermesIcon
import com.m57.hermescontrol.ui.icons.HermesSymbol
import org.jetbrains.compose.resources.stringResource

/**
 * The chat top bar's right-hand controls, collapsed into one button.
 *
 * Three icons competed with the title at phone width. The menu keeps every action one tap away and
 * carries a glyph per row, so it reads at a glance instead of needing to be read at all.
 *
 * The button has no second state: search owns its own exit (the bar becomes a field with a close),
 * so the kebab cannot be mistaken for one.
 */
@Composable
fun ChatTopBarActions(
    isRefreshing: Boolean,
    onNewSession: () -> Unit,
    onSearch: () -> Unit,
    onRefresh: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenContext: (() -> Unit)? = null,
    onOpenCheckpoints: (() -> Unit)? = null,
) {
    var expanded by remember { mutableStateOf(false) }

    Box(modifier = modifier) {
        IconButton(
            onClick = { expanded = true },
            modifier = Modifier.testTag("chat_actions_button"),
        ) {
            HermesSymbol(
                icon = HermesIcon.MoreVert,
                contentDescription = stringResource(Res.string.chat_action_more),
            )
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.content_desc_new_chat)) },
                leadingIcon = {
                    HermesSymbol(icon = HermesIcon.Add, contentDescription = null, size = 20.dp)
                },
                onClick = {
                    expanded = false
                    onNewSession()
                },
                modifier = Modifier.testTag("chat_actions_new_session"),
            )
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.chat_action_search)) },
                leadingIcon = {
                    HermesSymbol(icon = HermesIcon.Search, contentDescription = null, size = 20.dp)
                },
                onClick = {
                    expanded = false
                    onSearch()
                },
                modifier = Modifier.testTag("chat_actions_search"),
            )
            if (onOpenContext != null) {
                DropdownMenuItem(
                    text = { Text("Context") },
                    leadingIcon = {
                        HermesSymbol(icon = HermesIcon.BarChart, contentDescription = null, size = 20.dp)
                    },
                    onClick = {
                        expanded = false
                        onOpenContext()
                    },
                    modifier = Modifier.testTag("chat_actions_context"),
                )
            }
            if (onOpenCheckpoints != null) {
                DropdownMenuItem(
                    text = { Text("Checkpoints") },
                    leadingIcon = {
                        HermesSymbol(icon = HermesIcon.Backup, contentDescription = null, size = 20.dp)
                    },
                    onClick = {
                        expanded = false
                        onOpenCheckpoints()
                    },
                    modifier = Modifier.testTag("chat_actions_checkpoints"),
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.screen_settings)) },
                leadingIcon = {
                    HermesSymbol(icon = HermesIcon.Tune, contentDescription = null, size = 20.dp)
                },
                onClick = {
                    expanded = false
                    onOpenSettings()
                },
                modifier = Modifier.testTag("chat_actions_settings"),
            )
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.content_desc_refresh)) },
                leadingIcon = {
                    HermesSymbol(icon = HermesIcon.Refresh, contentDescription = null, size = 20.dp)
                },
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
