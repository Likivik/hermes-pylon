package com.m57.hermescontrol.ui.common

import androidx.compose.runtime.Composable

/**
 * Runs [onBack] when the platform's back affordance is used, while [enabled] is true.
 *
 * Android has a back button and an in-app back stack, so search must yield to it before the screen
 * does. The browser targets do not: their back gesture is navigation, and swallowing it would strand
 * the user inside the app, so there the handler is deliberately a no-op.
 */
@Composable
expect fun CloseOnBackHandler(
    enabled: Boolean,
    onBack: () -> Unit,
)
