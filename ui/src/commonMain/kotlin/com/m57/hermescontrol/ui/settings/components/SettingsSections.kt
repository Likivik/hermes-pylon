package com.m57.hermescontrol.ui.settings.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.m57.hermescontrol.data.config.ChatItemVisibility
import com.m57.hermescontrol.data.config.ComposerSendMode
import com.m57.hermescontrol.data.local.authStore
import com.m57.hermescontrol.data.theme.ThemePreference
import com.m57.hermescontrol.data.theme.ThemePreset
import com.m57.hermescontrol.generated.resources.Res
import com.m57.hermescontrol.generated.resources.settings_chat_collapsed_state
import com.m57.hermescontrol.generated.resources.settings_chat_font_scale
import com.m57.hermescontrol.generated.resources.settings_chat_font_scale_description
import com.m57.hermescontrol.generated.resources.settings_chat_font_scale_limited
import com.m57.hermescontrol.generated.resources.settings_chat_font_scale_value
import com.m57.hermescontrol.generated.resources.settings_chat_hidden_state
import com.m57.hermescontrol.generated.resources.settings_chat_preview
import com.m57.hermescontrol.generated.resources.settings_chat_reasoning
import com.m57.hermescontrol.generated.resources.settings_chat_reset
import com.m57.hermescontrol.generated.resources.settings_chat_send_keys
import com.m57.hermescontrol.generated.resources.settings_chat_send_keys_enter_sends
import com.m57.hermescontrol.generated.resources.settings_chat_send_keys_shift_enter_sends
import com.m57.hermescontrol.generated.resources.settings_chat_shows
import com.m57.hermescontrol.generated.resources.settings_chat_shows_state
import com.m57.hermescontrol.generated.resources.settings_chat_tool_activity
import com.m57.hermescontrol.generated.resources.settings_delay_100ms
import com.m57.hermescontrol.generated.resources.settings_delay_10ms
import com.m57.hermescontrol.generated.resources.settings_desc_chat_shows
import com.m57.hermescontrol.generated.resources.settings_desc_typing_effect
import com.m57.hermescontrol.generated.resources.settings_desc_use_dynamic_colors
import com.m57.hermescontrol.generated.resources.settings_item_theme
import com.m57.hermescontrol.generated.resources.settings_item_theme_preset
import com.m57.hermescontrol.generated.resources.settings_item_typeface
import com.m57.hermescontrol.generated.resources.settings_item_typing_delay
import com.m57.hermescontrol.generated.resources.settings_item_typing_effect
import com.m57.hermescontrol.generated.resources.settings_item_use_dynamic_colors
import com.m57.hermescontrol.generated.resources.theme_dark
import com.m57.hermescontrol.generated.resources.theme_light
import com.m57.hermescontrol.generated.resources.theme_preset_amoled
import com.m57.hermescontrol.generated.resources.theme_preset_catppuccin
import com.m57.hermescontrol.generated.resources.theme_preset_default
import com.m57.hermescontrol.generated.resources.theme_preset_gruvbox
import com.m57.hermescontrol.generated.resources.theme_preset_monochrome
import com.m57.hermescontrol.generated.resources.theme_preset_neon_noir
import com.m57.hermescontrol.generated.resources.theme_system
import com.m57.hermescontrol.theme.ChatFontScale
import com.m57.hermescontrol.theme.MAX_EFFECTIVE_CHAT_SCALE
import com.m57.hermescontrol.theme.UiFont
import com.m57.hermescontrol.ui.common.SettingsChoiceRow
import com.m57.hermescontrol.ui.common.SettingsSwitchRow
import com.m57.hermescontrol.ui.common.formatPercent
import com.m57.hermescontrol.ui.settings.SectionCard
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

@Composable
fun AppearanceSection(
    themePreference: ThemePreference,
    onThemeChange: (ThemePreference) -> Unit,
    useDynamicColors: Boolean,
    onUseDynamicColorsChange: (Boolean) -> Unit,
    themePreset: ThemePreset,
    onThemePresetChange: (ThemePreset) -> Unit,
    uiFont: UiFont,
    onUiFontChange: (UiFont) -> Unit,
) {
    SectionCard {
        SettingsChoiceRow(
            title = stringResource(Res.string.settings_item_theme),
            options =
                ThemePreference.entries.map { pref ->
                    pref to
                        stringResource(
                            when (pref) {
                                ThemePreference.SYSTEM -> Res.string.theme_system
                                ThemePreference.LIGHT -> Res.string.theme_light
                                ThemePreference.DARK -> Res.string.theme_dark
                            },
                        )
                },
            selected = themePreference,
            onSelect = onThemeChange,
            modifier = Modifier.testTag("appearance_theme"),
        )
        Spacer(modifier = Modifier.height(16.dp))
        // Each option is drawn in the face it selects, so the choice reads before it is made. The
        // sample is the same string for all three, or the comparison would prove nothing.
        SettingsChoiceRow(
            title = stringResource(Res.string.settings_item_typeface),
            options = UiFont.entries.map { font -> font to font.label },
            selected = uiFont,
            onSelect = onUiFontChange,
        )
        Spacer(modifier = Modifier.height(16.dp))
        SettingsSwitchRow(
            title = stringResource(Res.string.settings_item_use_dynamic_colors),
            description = stringResource(Res.string.settings_desc_use_dynamic_colors),
            checked = useDynamicColors,
            onCheckedChange = onUseDynamicColorsChange,
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = stringResource(Res.string.settings_item_theme_preset),
            style = MaterialTheme.typography.bodyLarge,
        )
        Spacer(modifier = Modifier.height(8.dp))
        var presetsExpanded by remember { mutableStateOf(false) }
        Box(modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = { presetsExpanded = true },
                enabled = !useDynamicColors,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    when (themePreset) {
                        ThemePreset.DEFAULT -> stringResource(Res.string.theme_preset_default)
                        ThemePreset.MONOCHROME -> stringResource(Res.string.theme_preset_monochrome)
                        ThemePreset.GRUVBOX -> stringResource(Res.string.theme_preset_gruvbox)
                        ThemePreset.CATPPUCCIN -> stringResource(Res.string.theme_preset_catppuccin)
                        ThemePreset.AMOLED -> stringResource(Res.string.theme_preset_amoled)
                        ThemePreset.NEON_NOIR -> stringResource(Res.string.theme_preset_neon_noir)
                    },
                )
            }
            DropdownMenu(
                expanded = presetsExpanded,
                onDismissRequest = { presetsExpanded = false },
                modifier = Modifier.fillMaxWidth(0.85f),
            ) {
                ThemePreset.entries.forEach { preset ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                when (preset) {
                                    ThemePreset.DEFAULT -> {
                                        stringResource(
                                            Res.string.theme_preset_default,
                                        )
                                    }
                                    ThemePreset.MONOCHROME -> {
                                        stringResource(
                                            Res.string.theme_preset_monochrome,
                                        )
                                    }
                                    ThemePreset.GRUVBOX -> {
                                        stringResource(
                                            Res.string.theme_preset_gruvbox,
                                        )
                                    }
                                    ThemePreset.CATPPUCCIN -> {
                                        stringResource(
                                            Res.string.theme_preset_catppuccin,
                                        )
                                    }
                                    ThemePreset.AMOLED -> {
                                        stringResource(
                                            Res.string.theme_preset_amoled,
                                        )
                                    }
                                    ThemePreset.NEON_NOIR -> {
                                        stringResource(
                                            Res.string.theme_preset_neon_noir,
                                        )
                                    }
                                },
                            )
                        },
                        onClick = {
                            onThemePresetChange(preset)
                            presetsExpanded = false
                        },
                    )
                }
            }
        }
    }
}

private fun ChatItemVisibility.labelRes(): StringResource =
    when (this) {
        ChatItemVisibility.SHOWN -> Res.string.settings_chat_shows_state
        ChatItemVisibility.COLLAPSED -> Res.string.settings_chat_collapsed_state
        ChatItemVisibility.HIDDEN -> Res.string.settings_chat_hidden_state
    }

@Composable
private fun ChatSettingsControls(
    chatFontScale: Float,
    onChatFontScaleChange: (Float) -> Unit,
    sendMode: ComposerSendMode,
    onSendKeyModeChange: (ComposerSendMode) -> Unit,
    typingEffectEnabled: Boolean,
    onTypingEffectEnabledChange: (Boolean) -> Unit,
    typingEffectDelayMs: Int,
    onTypingEffectDelayMsChange: (Int) -> Unit,
    reasoningVisibility: ChatItemVisibility,
    onReasoningVisibilityChange: (ChatItemVisibility) -> Unit,
    toolVisibility: ChatItemVisibility,
    onToolVisibilityChange: (ChatItemVisibility) -> Unit,
    onReset: () -> Unit,
    isDefault: Boolean,
) {
    val fontScaleStops = authStore.chatFontScaleStops
    val selectedFontScaleIndex = fontScaleStops.indexOf(chatFontScale).coerceAtLeast(0)
    val fontScalePercent = (fontScaleStops[selectedFontScaleIndex] * 100).toInt()
    val fontScaleDescription = stringResource(Res.string.settings_chat_font_scale)
    val fontScaleState = stringResource(Res.string.settings_chat_font_scale_value, "$fontScalePercent%")
    Text(
        text = fontScaleDescription,
        style = MaterialTheme.typography.bodyLarge,
    )
    Text(
        text = stringResource(Res.string.settings_chat_font_scale_description),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    // Two multipliers stack: the system's and this slider. Say the effective ceiling out loud
    // instead of letting the top of the slider do nothing.
    val systemFontScale = LocalDensity.current.fontScale
    val effective = (systemFontScale * chatFontScale).coerceAtMost(MAX_EFFECTIVE_CHAT_SCALE)
    if (effective < systemFontScale * chatFontScale) {
        Text(
            text =
                stringResource(
                    Res.string.settings_chat_font_scale_limited,
                    formatPercent((effective * 100).toInt()),
                ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Slider(
        value = selectedFontScaleIndex.toFloat(),
        onValueChange = { index -> onChatFontScaleChange(fontScaleStops[index.roundToInt()]) },
        valueRange = 0f..fontScaleStops.lastIndex.toFloat(),
        steps = fontScaleStops.size - 2,
        modifier =
            Modifier
                .fillMaxWidth()
                .testTag("chat_settings_font_scale")
                .semantics {
                    contentDescription = fontScaleDescription
                    stateDescription = fontScaleState
                },
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(stringResource(Res.string.settings_chat_font_scale_value, "85%"))
        Text(stringResource(Res.string.settings_chat_font_scale_value, "150%"))
    }
    ChatFontScale {
        Text(
            text = stringResource(Res.string.settings_chat_preview),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
    Spacer(modifier = Modifier.height(16.dp))
    Text(
        text = stringResource(Res.string.settings_chat_send_keys),
        style = MaterialTheme.typography.bodyLarge,
    )
    Spacer(modifier = Modifier.height(8.dp))
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth().testTag("chat_settings_send_keys")) {
        SegmentedButton(
            selected = sendMode == ComposerSendMode.ENTER_SENDS,
            onClick = { onSendKeyModeChange(ComposerSendMode.ENTER_SENDS) },
            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
            modifier = Modifier.testTag("chat_settings_send_mode_enter"),
        ) {
            Text(
                text = stringResource(Res.string.settings_chat_send_keys_enter_sends),
                style = MaterialTheme.typography.labelSmall,
                textAlign = TextAlign.Center,
            )
        }
        SegmentedButton(
            selected = sendMode == ComposerSendMode.SHIFT_ENTER_SENDS,
            onClick = { onSendKeyModeChange(ComposerSendMode.SHIFT_ENTER_SENDS) },
            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
            modifier = Modifier.testTag("chat_settings_send_mode_shift_enter"),
        ) {
            Text(
                text = stringResource(Res.string.settings_chat_send_keys_shift_enter_sends),
                style = MaterialTheme.typography.labelSmall,
                textAlign = TextAlign.Center,
            )
        }
    }
    Spacer(modifier = Modifier.height(16.dp))
    SettingsSwitchRow(
        title = stringResource(Res.string.settings_item_typing_effect),
        description = stringResource(Res.string.settings_desc_typing_effect),
        checked = typingEffectEnabled,
        onCheckedChange = onTypingEffectEnabledChange,
        modifier = Modifier.testTag("chat_settings_typing_effect"),
    )
    // Delay slider — only visible when effect is enabled
    AnimatedVisibility(visible = typingEffectEnabled) {
        Column(modifier = Modifier.padding(top = 12.dp).testTag("chat_settings_typing_delay")) {
            Text(
                text =
                    stringResource(
                        Res.string.settings_item_typing_delay,
                        typingEffectDelayMs,
                    ),
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Slider(
                value = typingEffectDelayMs.toFloat(),
                onValueChange = { onTypingEffectDelayMsChange(it.toInt()) },
                valueRange = 10f..100f,
                steps = 8, // 10, 20, 30, 40, 50, 60, 70, 80, 90, 100
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(Res.string.settings_delay_10ms),
                    style =
                        MaterialTheme.typography.labelSmall.copy(
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                )
                Text(
                    text = stringResource(Res.string.settings_delay_100ms),
                    style =
                        MaterialTheme.typography.labelSmall.copy(
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                )
            }
        }
    }
    // What the transcript shows. Two rows, because reasoning is the model's thinking and tool
    // activity is what it executed: wanting to see one and not the other is normal.
    Spacer(modifier = Modifier.height(16.dp))
    Text(
        text = stringResource(Res.string.settings_chat_shows),
        style = MaterialTheme.typography.bodyLarge,
    )
    Text(
        text = stringResource(Res.string.settings_desc_chat_shows),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(modifier = Modifier.height(8.dp))
    SettingsChoiceRow(
        title = stringResource(Res.string.settings_chat_reasoning),
        options = ChatItemVisibility.entries.map { it to stringResource(it.labelRes()) },
        selected = reasoningVisibility,
        onSelect = onReasoningVisibilityChange,
        modifier = Modifier.testTag("chat_settings_reasoning"),
    )
    Spacer(modifier = Modifier.height(12.dp))
    SettingsChoiceRow(
        title = stringResource(Res.string.settings_chat_tool_activity),
        options = ChatItemVisibility.entries.map { it to stringResource(it.labelRes()) },
        selected = toolVisibility,
        onSelect = onToolVisibilityChange,
        modifier = Modifier.testTag("chat_settings_tools"),
    )
    TextButton(
        onClick = onReset,
        enabled = !isDefault,
        modifier = Modifier.padding(top = 8.dp).testTag("chat_settings_reset"),
    ) {
        Text(text = stringResource(Res.string.settings_chat_reset))
    }
}

/**
 * The settings page's card around the chat rows.
 *
 * The card is a layout decision; the rows are the settings. Splitting them is what lets the chat
 * screen's dialog render the same controls instead of a copy that drifts.
 */
@Composable
fun ChatSection(
    chatFontScale: Float,
    onChatFontScaleChange: (Float) -> Unit,
    sendMode: ComposerSendMode,
    onSendKeyModeChange: (ComposerSendMode) -> Unit,
    typingEffectEnabled: Boolean,
    onTypingEffectEnabledChange: (Boolean) -> Unit,
    typingEffectDelayMs: Int,
    onTypingEffectDelayMsChange: (Int) -> Unit,
    reasoningVisibility: ChatItemVisibility,
    onReasoningVisibilityChange: (ChatItemVisibility) -> Unit,
    toolVisibility: ChatItemVisibility,
    onToolVisibilityChange: (ChatItemVisibility) -> Unit,
    onReset: () -> Unit,
    isDefault: Boolean,
) {
    SectionCard {
        ChatSettingsControls(
            chatFontScale = chatFontScale,
            onChatFontScaleChange = onChatFontScaleChange,
            sendMode = sendMode,
            onSendKeyModeChange = onSendKeyModeChange,
            typingEffectEnabled = typingEffectEnabled,
            onTypingEffectEnabledChange = onTypingEffectEnabledChange,
            typingEffectDelayMs = typingEffectDelayMs,
            onTypingEffectDelayMsChange = onTypingEffectDelayMsChange,
            reasoningVisibility = reasoningVisibility,
            onReasoningVisibilityChange = onReasoningVisibilityChange,
            toolVisibility = toolVisibility,
            onToolVisibilityChange = onToolVisibilityChange,
            onReset = onReset,
            isDefault = isDefault,
        )
    }
}
