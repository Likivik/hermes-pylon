package com.m57.hermescontrol.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * A row that holds text.
 *
 * Height comes from the content plus [minHeight], never from a fixed dp value, so a larger font scale
 * grows the row instead of cutting the label. A `height(48.dp)` around a `TextField` lays out
 * correctly at 1× and eats the label at 2×, with no crash and no log — the landing screen's Login
 * button did exactly that.
 *
 * Rows that hold no text — icon buttons, bars, dividers — keep their fixed size on purpose: an icon
 * that grows is a layout bug, not a fix.
 */
@Composable
fun PylonTextRow(
    modifier: Modifier = Modifier,
    minHeight: Dp = 44.dp,
    horizontalArrangement: Arrangement.Horizontal = Arrangement.Start,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier = modifier.heightIn(min = minHeight),
        horizontalArrangement = horizontalArrangement,
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}
