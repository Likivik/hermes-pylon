package com.m57.hermescontrol.ui.chat

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.m57.hermescontrol.ui.chat.rail.RailEvent
import com.m57.hermescontrol.ui.chat.rail.RailUiModel
import com.m57.hermescontrol.ui.chat.rail.SessionRail

/**
 * The chat shell's split: the session rail on the leading edge, the transcript beside it.
 *
 * The rail is composed at every width — a phone is not a lesser device, and a session list that
 * only exists on a tablet is a session list most users never see. At 64 dp the rail is an icon
 * strip; on a 360 dp phone the transcript still gets 282 dp (78 dp of rail, gutter included).
 *
 * Extracted from [ChatScreen] so the visibility rule can be tested with a [RailUiModel] and
 * nothing else — the screen itself needs a live view model. The same seam is what a future
 * hideable or repositionable rail will hang from: placement lives here, not in the screen.
 */
@Composable
internal fun ChatSplitLayout(
    rail: RailUiModel,
    onRailEvent: (RailEvent) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    Row(modifier = modifier.fillMaxSize()) {
        SessionRail(state = rail, onEvent = onRailEvent)
        content()
    }
}
