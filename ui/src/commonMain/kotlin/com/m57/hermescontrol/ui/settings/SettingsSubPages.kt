package com.m57.hermescontrol.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.m57.hermescontrol.data.config.ChatPrefs
import com.m57.hermescontrol.generated.resources.Res
import com.m57.hermescontrol.generated.resources.settings_sec_about
import com.m57.hermescontrol.generated.resources.settings_sec_appearance
import com.m57.hermescontrol.generated.resources.settings_sec_behavior
import com.m57.hermescontrol.generated.resources.settings_sec_chat
import com.m57.hermescontrol.generated.resources.settings_sec_diagnostics
import com.m57.hermescontrol.generated.resources.settings_sec_language
import com.m57.hermescontrol.theme.Spacing
import com.m57.hermescontrol.ui.common.HermesScaffold
import com.m57.hermescontrol.ui.common.NavIcon
import com.m57.hermescontrol.ui.diagnostics.DiagnosticsScreen
import com.m57.hermescontrol.ui.settings.components.AboutSection
import com.m57.hermescontrol.ui.settings.components.AppearanceSection
import com.m57.hermescontrol.ui.settings.components.BehaviorSection
import com.m57.hermescontrol.ui.settings.components.ChatSection
import com.m57.hermescontrol.ui.settings.components.LanguageSection
import org.jetbrains.compose.resources.stringResource

/**
 * Drill-down sub-pages for Settings. Each is its own NavKey destination
 * (see Navigation.kt) so the native back stack handles navigation — no
 * manual routing. The SettingsViewModel stays the single source of truth.
 *
 * All sub-pages pass `drawerGesturesEnabled = false` to [HermesScaffold] so the
 * modal drawer's swipe gestures are disabled and the drawer auto-closes when a
 * sub-page is entered — the single source of truth introduced in issue #619.
 */

@Composable
fun SettingsAppearancePage(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = viewModel { SettingsViewModel() },
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    HermesScaffold(
        title = { Text(stringResource(Res.string.settings_sec_appearance)) },
        navigationIcon = NavIcon.Back(onBack),
        drawerGesturesEnabled = false,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Spacing.md, vertical = Spacing.sm),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            AppearanceSection(
                themePreference = state.themePreference,
                onThemeChange = viewModel::onThemeChange,
                useDynamicColors = state.useDynamicColors,
                onUseDynamicColorsChange = viewModel::onUseDynamicColorsChange,
                themePreset = state.themePreset,
                onThemePresetChange = viewModel::onThemePresetChange,
                uiFont = state.uiFont,
                onUiFontChange = viewModel::onUiFontChange,
            )
        }
    }
}

@Composable
fun SettingsLanguagePage(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = viewModel { SettingsViewModel() },
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    HermesScaffold(
        title = { Text(stringResource(Res.string.settings_sec_language)) },
        navigationIcon = NavIcon.Back(onBack),
        drawerGesturesEnabled = false,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Spacing.md, vertical = Spacing.sm),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            LanguageSection(
                appLanguage = state.appLanguage,
                onAppLanguageChange = viewModel::onAppLanguageChange,
            )
        }
    }
}

@Composable
fun SettingsChatPage(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = viewModel { SettingsViewModel() },
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    HermesScaffold(
        title = { Text(stringResource(Res.string.settings_sec_chat)) },
        navigationIcon = NavIcon.Back(onBack),
        drawerGesturesEnabled = false,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Spacing.md, vertical = Spacing.sm),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            ChatSection(
                chatFontScale = state.chatPrefs.fontScale,
                onChatFontScaleChange = viewModel::onChatFontScaleChange,
                typingEffectEnabled = state.chatPrefs.typingEffectEnabled,
                onTypingEffectEnabledChange = viewModel::onTypingEffectEnabledChange,
                typingEffectDelayMs = state.chatPrefs.typingDelayMs,
                onTypingEffectDelayMsChange = viewModel::onTypingEffectDelayMsChange,
                reasoningVisibility = state.chatPrefs.reasoningVisibility,
                onReasoningVisibilityChange = viewModel::onReasoningVisibilityChange,
                toolVisibility = state.chatPrefs.toolVisibility,
                onToolVisibilityChange = viewModel::onToolVisibilityChange,
                onReset = viewModel::onResetChatPrefs,
                isDefault = state.chatPrefs == ChatPrefs(),
            )
        }
    }
}

@Composable
fun SettingsBehaviorPage(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = viewModel { SettingsViewModel() },
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    HermesScaffold(
        title = { Text(stringResource(Res.string.settings_sec_behavior)) },
        navigationIcon = NavIcon.Back(onBack),
        drawerGesturesEnabled = false,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Spacing.md, vertical = Spacing.sm),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            BehaviorSection(
                autoReconnect = state.autoReconnect,
                onAutoReconnectChange = viewModel::onAutoReconnectChange,
            )
        }
    }
}

@Composable
fun SettingsAboutPage(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = viewModel { SettingsViewModel() },
) {
    HermesScaffold(
        title = { Text(stringResource(Res.string.settings_sec_about)) },
        navigationIcon = NavIcon.Back(onBack),
        drawerGesturesEnabled = false,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Spacing.md, vertical = Spacing.sm),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            AboutSection()
        }
    }
}

/**
 * Diagnostics on Android: the same commonMain screen the web build shows, so a
 * user reporting "it can't reach the gateway" has the probe verdicts and the
 * live log on the device that has the problem — no `adb logcat` in the loop.
 */
@Composable
fun SettingsDiagnosticsPage(onBack: () -> Unit) {
    HermesScaffold(
        title = { Text(stringResource(Res.string.settings_sec_diagnostics)) },
        navigationIcon = NavIcon.Back(onBack),
        drawerGesturesEnabled = false,
    ) {
        DiagnosticsScreen()
    }
}
