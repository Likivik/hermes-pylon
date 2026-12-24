package com.m57.hermescontrol.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.m57.hermescontrol.data.config.ChatItemVisibility
import com.m57.hermescontrol.data.config.ChatPrefs
import com.m57.hermescontrol.data.config.ComposerSendMode
import com.m57.hermescontrol.data.theme.ThemePreference
import com.m57.hermescontrol.data.theme.ThemePreset
import com.m57.hermescontrol.generated.resources.Res
import com.m57.hermescontrol.generated.resources.settings_sec_appearance
import com.m57.hermescontrol.generated.resources.settings_sec_behavior
import com.m57.hermescontrol.generated.resources.settings_sec_chat
import com.m57.hermescontrol.generated.resources.settings_sec_language
import com.m57.hermescontrol.theme.Spacing
import com.m57.hermescontrol.theme.UiFont
import com.m57.hermescontrol.ui.common.ChromeInsets
import com.m57.hermescontrol.ui.common.SectionHeader
import com.m57.hermescontrol.ui.settings.components.AppearanceSection
import com.m57.hermescontrol.ui.settings.components.BehaviorSection
import com.m57.hermescontrol.ui.settings.components.ChatSection
import com.m57.hermescontrol.ui.settings.components.LanguageSection
import org.jetbrains.compose.resources.stringResource

/**
 * Every setting, on one scroll.
 *
 * Stateless on purpose: the page owns the ViewModel, this owns the layout, so a test can render
 * the whole surface without an `AppEnvironment`. Callbacks are injected rather than read from a
 * ViewModel for the same reason.
 */
@Composable
fun SettingsContent(
    state: SettingsUiState,
    callbacks: SettingsCallbacks,
    modifier: Modifier = Modifier,
    insets: ChromeInsets = ChromeInsets.Zero,
) {
    val prefs = state.chatPrefs
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(
                    start = Spacing.md,
                    end = Spacing.md,
                    top = insets.top + Spacing.sm,
                    bottom = Spacing.sm,
                ),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SectionHeader(
            title = stringResource(Res.string.settings_sec_chat),
            modifier = Modifier.testTag("settings_sec_chat"),
        )
        ChatSection(
            chatFontScale = prefs.fontScale,
            onChatFontScaleChange = callbacks.onChatFontScaleChange,
            sendMode = prefs.sendMode,
            onSendKeyModeChange = callbacks.onSendKeyModeChange,
            typingEffectEnabled = prefs.typingEffectEnabled,
            onTypingEffectEnabledChange = callbacks.onTypingEffectEnabledChange,
            typingEffectDelayMs = prefs.typingDelayMs,
            onTypingEffectDelayMsChange = callbacks.onTypingEffectDelayMsChange,
            reasoningVisibility = prefs.reasoningVisibility,
            onReasoningVisibilityChange = callbacks.onReasoningVisibilityChange,
            toolVisibility = prefs.toolVisibility,
            onToolVisibilityChange = callbacks.onToolVisibilityChange,
            onReset = callbacks.onResetChatPrefs,
            isDefault = prefs == ChatPrefs(),
        )

        SectionHeader(
            title = stringResource(Res.string.settings_sec_appearance),
            modifier = Modifier.testTag("settings_sec_appearance"),
        )
        AppearanceSection(
            themePreference = state.themePreference,
            onThemeChange = callbacks.onThemeChange,
            useDynamicColors = state.useDynamicColors,
            onUseDynamicColorsChange = callbacks.onUseDynamicColorsChange,
            themePreset = state.themePreset,
            onThemePresetChange = callbacks.onThemePresetChange,
            uiFont = state.uiFont,
            onUiFontChange = callbacks.onUiFontChange,
        )

        SectionHeader(
            title = stringResource(Res.string.settings_sec_language),
            modifier = Modifier.testTag("settings_sec_language"),
        )
        LanguageSection(
            appLanguage = state.appLanguage,
            onAppLanguageChange = callbacks.onAppLanguageChange,
        )

        SectionHeader(
            title = stringResource(Res.string.settings_sec_behavior),
            modifier = Modifier.testTag("settings_sec_behavior"),
        )
        BehaviorSection(
            autoReconnect = state.autoReconnect,
            onAutoReconnectChange = callbacks.onAutoReconnectChange,
        )
    }
}

/**
 * What the page hands the content. Names mirror the ViewModel methods one for one, so the mapping
 * in [SettingsViewModel.callbacks] stays a lookup instead of a translation table.
 */
data class SettingsCallbacks(
    val onChatFontScaleChange: (Float) -> Unit = {},
    val onSendKeyModeChange: (ComposerSendMode) -> Unit = {},
    val onTypingEffectEnabledChange: (Boolean) -> Unit = {},
    val onTypingEffectDelayMsChange: (Int) -> Unit = {},
    val onReasoningVisibilityChange: (ChatItemVisibility) -> Unit = {},
    val onToolVisibilityChange: (ChatItemVisibility) -> Unit = {},
    val onResetChatPrefs: () -> Unit = {},
    val onThemeChange: (ThemePreference) -> Unit = {},
    val onUseDynamicColorsChange: (Boolean) -> Unit = {},
    val onThemePresetChange: (ThemePreset) -> Unit = {},
    val onUiFontChange: (UiFont) -> Unit = {},
    val onAppLanguageChange: (String) -> Unit = {},
    val onAutoReconnectChange: (Boolean) -> Unit = {},
)
