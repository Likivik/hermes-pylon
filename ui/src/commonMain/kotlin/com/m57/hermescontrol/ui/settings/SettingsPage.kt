package com.m57.hermescontrol.ui.settings

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.m57.hermescontrol.NavigationController
import com.m57.hermescontrol.generated.resources.Res
import com.m57.hermescontrol.generated.resources.screen_settings
import com.m57.hermescontrol.ui.common.HermesScaffold
import com.m57.hermescontrol.ui.common.NavIcon
import org.jetbrains.compose.resources.stringResource

/**
 * Settings, the whole of it: one scroll, two doors.
 *
 * The drawer opens it as a top-level section (stack reset, so no way back — the icon is the menu).
 * The chat's gear pushes it on top of the conversation, so the icon is a back arrow. Which door was
 * used is read from the stack itself; nothing about the arrival travels in the key.
 */
@Composable
fun SettingsPage(
    onOpenDrawer: (() -> Unit)? = null,
    onBack: () -> Unit = { NavigationController.goBack() },
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = viewModel { SettingsViewModel() },
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    // Depth, not a flag: the drawer resets the stack (depth 1 → menu), the chat gear pushes
    // (depth 2 → back). Nothing about the door travels in the key.
    val showBack = (NavigationController.backStack?.size ?: 0) > 1

    HermesScaffold(
        title = { Text(stringResource(Res.string.screen_settings)) },
        navigationIcon = if (showBack) NavIcon.Back(onBack) else onOpenDrawer?.let { NavIcon.Menu(it) },
        // A pushed Settings page keeps the drawer gestures of its host screen: the chat door is a
        // drill-down, the drawer door is not.
        drawerGesturesEnabled = !showBack,
    ) { insets ->
        SettingsContent(
            state = state,
            callbacks = viewModel.callbacks(),
            modifier = modifier,
            insets = insets,
        )
    }
}

/** Lookup, not translation: the data class names mirror the ViewModel methods one for one. */
fun SettingsViewModel.callbacks(): SettingsCallbacks =
    SettingsCallbacks(
        onChatFontScaleChange = ::onChatFontScaleChange,
        onSendKeyModeChange = ::onSendKeyModeChange,
        onTypingEffectEnabledChange = ::onTypingEffectEnabledChange,
        onTypingEffectDelayMsChange = ::onTypingEffectDelayMsChange,
        onReasoningVisibilityChange = ::onReasoningVisibilityChange,
        onToolVisibilityChange = ::onToolVisibilityChange,
        onResetChatPrefs = ::onResetChatPrefs,
        onThemeChange = ::onThemeChange,
        onUseDynamicColorsChange = ::onUseDynamicColorsChange,
        onThemePresetChange = ::onThemePresetChange,
        onUiFontChange = ::onUiFontChange,
        onAppLanguageChange = ::onAppLanguageChange,
        onAutoReconnectChange = ::onAutoReconnectChange,
    )
