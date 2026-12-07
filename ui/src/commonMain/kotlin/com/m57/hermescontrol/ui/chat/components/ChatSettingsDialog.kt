package com.m57.hermescontrol.ui.chat.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.m57.hermescontrol.data.config.ChatPrefs
import com.m57.hermescontrol.generated.resources.Res
import com.m57.hermescontrol.generated.resources.action_done
import com.m57.hermescontrol.generated.resources.chat_settings_title
import com.m57.hermescontrol.theme.Spacing
import com.m57.hermescontrol.ui.common.PylonDialog
import com.m57.hermescontrol.ui.icons.HermesIcon
import com.m57.hermescontrol.ui.settings.components.ChatSettingsControls
import org.jetbrains.compose.resources.stringResource

/**
 * The chat screen's own settings, reachable without leaving the conversation.
 *
 * The rows are [ChatSettingsControls] — the same composable the settings page renders — so this dialog
 * cannot drift from that page: one copy of the controls, one writer behind both (`updateChatPrefs`).
 *
 * The body scrolls with a ceiling: at a large font scale the rows are taller than the phone, and a
 * dialog that cannot scroll hides its own last setting.
 */
@Composable
fun ChatSettingsDialog(
    prefs: ChatPrefs,
    onUpdate: ((ChatPrefs) -> ChatPrefs) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    PylonDialog(
        onDismissRequest = onDismiss,
        title = stringResource(Res.string.chat_settings_title),
        icon = HermesIcon.Tune,
        confirmLabel = stringResource(Res.string.action_done),
        onConfirm = onDismiss,
        modifier = modifier,
    ) {
        Column(
            modifier =
                Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState())
                    .testTag("chat_settings_dialog"),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            ChatSettingsControls(
                chatFontScale = prefs.fontScale,
                onChatFontScaleChange = { scale -> onUpdate { it.copy(fontScale = scale) } },
                typingEffectEnabled = prefs.typingEffectEnabled,
                onTypingEffectEnabledChange = { on -> onUpdate { it.copy(typingEffectEnabled = on) } },
                typingEffectDelayMs = prefs.typingDelayMs,
                onTypingEffectDelayMsChange = { delay -> onUpdate { it.copy(typingDelayMs = delay) } },
                reasoningVisibility = prefs.reasoningVisibility,
                onReasoningVisibilityChange = { v -> onUpdate { it.copy(reasoningVisibility = v) } },
                toolVisibility = prefs.toolVisibility,
                onToolVisibilityChange = { v -> onUpdate { it.copy(toolVisibility = v) } },
                onReset = { onUpdate { ChatPrefs() } },
                isDefault = prefs == ChatPrefs(),
            )
        }
    }
}
