package com.m57.hermescontrol.ui.common

import androidx.compose.runtime.Composable

/** No-op: on the web the back gesture belongs to the browser's history, not to an in-app mode. */
@Composable
actual fun CloseOnBackHandler(
    enabled: Boolean,
    onBack: () -> Unit,
) {
    // Intentionally empty. See the expect declaration.
}
