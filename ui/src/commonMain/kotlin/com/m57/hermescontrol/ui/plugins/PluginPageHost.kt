package com.m57.hermescontrol.ui.plugins

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import com.m57.hermescontrol.data.local.AuthManager
import com.m57.hermescontrol.data.local.AuthSessionState
import com.m57.hermescontrol.data.remote.WardenPromptClient
import com.m57.hermescontrol.ui.common.EmptyState
import com.m57.hermescontrol.ui.common.HermesScaffold
import com.m57.hermescontrol.ui.common.NavIcon

data class PluginPageRequest(
    val pluginId: String,
    val pageId: String,
    val title: String,
    val gatewayBaseUrl: String,
    val url: String,
)

enum class PluginPageError {
    NotFound,
    Unauthorized,
    LoadFailed,
}

/**
 * Platform host for one Hermes Webapp plugin page.
 *
 * Android renders the real hosted WebView. Targets without a host render the unavailable state
 * instead of pretending the page works.
 */
@Composable
expect fun PluginPageHost(
    request: PluginPageRequest,
    onError: (PluginPageError) -> Unit,
    modifier: Modifier = Modifier,
)

expect val pluginPageHostAvailable: Boolean

@Composable
fun PluginPageUnavailable(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    HermesScaffold(
        modifier = modifier,
        title = { Text(title) },
        navigationIcon = NavIcon.Back(onBack),
        drawerGesturesEnabled = false,
    ) { insets ->
        EmptyState(
            title = "Plugin pages are not available on this platform",
            actionLabel = "Back",
            onAction = onBack,
            modifier = Modifier.padding(top = insets.top),
        )
    }
}

@Composable
fun PluginPageRoute(
    pluginId: String,
    pageId: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PluginsViewModel = viewModel { PluginsViewModel() },
) {
    val state by viewModel.uiState.collectAsState()
    var hostError by remember(pluginId, pageId) { mutableStateOf<String?>(null) }

    LaunchedEffect(pluginId) {
        viewModel.loadPlugins()
    }

    DisposableEffect(pluginId) {
        val pausesWarden = pluginId == WardenPromptClient.PLUGIN_ID
        if (pausesWarden) WardenPollingGate.enterPage()
        onDispose {
            if (pausesWarden) WardenPollingGate.leavePage()
        }
    }

    val plugin = state.plugins.firstOrNull { it.name == pluginId }
    val page = plugin?.pluginPages?.firstOrNull { it.pageId == pageId } ?: plugin?.pluginPages?.firstOrNull()
    val title = page?.title ?: pluginId
    if (!pluginPageHostAvailable) {
        PluginPageUnavailable(title = title, onBack = onBack, modifier = modifier)
        return
    }
    val gatewayBaseUrl =
        remember(pluginId) {
            try {
                AuthManager.baseUrl()
            } catch (_: IllegalArgumentException) {
                ""
            }
        }
    val url = page?.let { PluginPageUrlPolicy.resolveGatewayPage(gatewayBaseUrl, it.route) }

    if (hostError != null) {
        HermesScaffold(
            modifier = modifier,
            title = { Text(title) },
            navigationIcon = NavIcon.Back(onBack),
            drawerGesturesEnabled = false,
        ) { insets ->
            EmptyState(
                title = hostError ?: "",
                actionLabel = "Back",
                onAction = onBack,
                modifier = Modifier.padding(top = insets.top),
            )
        }
        return
    }

    if (state.isLoading && state.plugins.isEmpty()) {
        HermesScaffold(
            modifier = modifier,
            title = { Text(title) },
            navigationIcon = NavIcon.Back(onBack),
            drawerGesturesEnabled = false,
        ) { insets ->
            Box(
                modifier = Modifier.fillMaxSize().padding(top = insets.top),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
        }
        return
    }

    if (plugin == null || page == null || url == null) {
        HermesScaffold(
            modifier = modifier,
            title = { Text(title) },
            navigationIcon = NavIcon.Back(onBack),
            drawerGesturesEnabled = false,
        ) { insets ->
            EmptyState(
                title = "Plugin page is not available",
                actionLabel = "Back",
                onAction = onBack,
                modifier = Modifier.padding(top = insets.top),
            )
        }
        return
    }

    HermesScaffold(
        modifier = modifier,
        title = { Text(page.title) },
        navigationIcon = NavIcon.Back(onBack),
        drawerGesturesEnabled = false,
    ) { insets ->
        PluginPageHost(
            request =
                PluginPageRequest(
                    pluginId = pluginId,
                    pageId = page.pageId,
                    title = page.title,
                    gatewayBaseUrl = gatewayBaseUrl,
                    url = url,
                ),
            onError = { error ->
                when (error) {
                    PluginPageError.NotFound -> hostError = "Plugin pages need a newer Hermes gateway"
                    PluginPageError.Unauthorized -> AuthSessionState.requireSignIn()
                    PluginPageError.LoadFailed -> hostError = "Plugin page could not be loaded"
                }
            },
            modifier = Modifier.fillMaxSize().padding(top = insets.top),
        )
    }
}
