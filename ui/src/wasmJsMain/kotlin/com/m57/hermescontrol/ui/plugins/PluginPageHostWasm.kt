package com.m57.hermescontrol.ui.plugins

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

actual val pluginPageHostAvailable: Boolean = false

@Composable
actual fun PluginPageHost(
    request: PluginPageRequest,
    onError: (PluginPageError) -> Unit,
    modifier: Modifier,
) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text("Plugin pages are not available on this platform")
    }
}
