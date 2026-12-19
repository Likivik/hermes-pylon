package com.m57.hermescontrol.ui.chat.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.m57.hermescontrol.generated.resources.Res
import com.m57.hermescontrol.generated.resources.content_desc_scroll_to_bottom
import com.m57.hermescontrol.theme.Spacing
import com.m57.hermescontrol.ui.chat.unreadBadgeLabel
import com.m57.hermescontrol.ui.icons.HermesIcon
import com.m57.hermescontrol.ui.icons.HermesSymbol
import org.jetbrains.compose.resources.stringResource

/**
 * Floating action button shown when the message list is not following the
 * bottom (issue #682). Tapping it resumes bottom-follow and clears the unread
 * badge (the seen anchor advances past the loaded tail).
 *
 * @param show when the reader is NOT at the bottom and there is content.
 * @param unreadCount number of keyed messages newer than the last-seen key —
 *   derived state, never a count-delta tally; rendered as a badge on the FAB.
 * @param onScrollToBottom invoked on tap; should call
 *   [ChatScrollController.resumeFollowing].
 */
@Composable
fun BoxScope.ChatScrollToBottomFab(
    show: Boolean,
    unreadCount: Int,
    onScrollToBottom: () -> Unit,
    bottomPadding: Dp = 0.dp,
) {
    AnimatedVisibility(
        visible = show,
        enter = fadeIn() + scaleIn(),
        exit = fadeOut() + scaleOut(),
        modifier =
            Modifier
                .align(Alignment.BottomEnd)
                .padding(end = Spacing.md, bottom = Spacing.md + bottomPadding),
    ) {
        BadgedBox(
            badge = {
                unreadBadgeLabel(unreadCount)?.let { label ->
                    Badge {
                        Text(label)
                    }
                }
            },
        ) {
            FloatingActionButton(
                onClick = onScrollToBottom,
                modifier = Modifier.size(40.dp),
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                contentColor = MaterialTheme.colorScheme.onSurface,
            ) {
                HermesSymbol(
                    icon = HermesIcon.KeyboardArrowDown,
                    contentDescription = stringResource(Res.string.content_desc_scroll_to_bottom),
                )
            }
        }
    }
}
