package com.m57.hermescontrol.ui.plugins

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.m57.hermescontrol.NavigationController
import com.m57.hermescontrol.PluginPageDestination
import com.m57.hermescontrol.data.model.AgentPluginScanFinding
import com.m57.hermescontrol.data.model.PluginCatalogEntry
import com.m57.hermescontrol.data.model.PluginInfo
import com.m57.hermescontrol.generated.resources.Res
import com.m57.hermescontrol.generated.resources.common_cancel
import com.m57.hermescontrol.generated.resources.common_save
import com.m57.hermescontrol.generated.resources.content_desc_refresh
import com.m57.hermescontrol.generated.resources.plugins_action_install
import com.m57.hermescontrol.generated.resources.plugins_action_remove
import com.m57.hermescontrol.generated.resources.plugins_action_uninstall
import com.m57.hermescontrol.generated.resources.plugins_action_update
import com.m57.hermescontrol.generated.resources.plugins_auth_command_hint
import com.m57.hermescontrol.generated.resources.plugins_auth_required
import com.m57.hermescontrol.generated.resources.plugins_context_engine_label
import com.m57.hermescontrol.generated.resources.plugins_dashboard_slots
import com.m57.hermescontrol.generated.resources.plugins_empty_desc
import com.m57.hermescontrol.generated.resources.plugins_empty_title
import com.m57.hermescontrol.generated.resources.plugins_enable_after_install
import com.m57.hermescontrol.generated.resources.plugins_force_reinstall
import com.m57.hermescontrol.generated.resources.plugins_hide_from_sidebar
import com.m57.hermescontrol.generated.resources.plugins_install_heading
import com.m57.hermescontrol.generated.resources.plugins_install_hint
import com.m57.hermescontrol.generated.resources.plugins_memory_provider_label
import com.m57.hermescontrol.generated.resources.plugins_no_desc
import com.m57.hermescontrol.generated.resources.plugins_orphan_heading
import com.m57.hermescontrol.generated.resources.plugins_provider_defaults
import com.m57.hermescontrol.generated.resources.plugins_providers_heading
import com.m57.hermescontrol.generated.resources.plugins_providers_hint
import com.m57.hermescontrol.generated.resources.plugins_remove_confirm_text
import com.m57.hermescontrol.generated.resources.plugins_remove_confirm_title
import com.m57.hermescontrol.generated.resources.plugins_show_in_sidebar
import com.m57.hermescontrol.generated.resources.screen_plugins
import com.m57.hermescontrol.theme.LocalHermesStatusColors
import com.m57.hermescontrol.theme.Spacing
import com.m57.hermescontrol.ui.common.ChromeInsets
import com.m57.hermescontrol.ui.common.DetailDialog
import com.m57.hermescontrol.ui.common.EmptyState
import com.m57.hermescontrol.ui.common.ErrorState
import com.m57.hermescontrol.ui.common.ExposedDropdownField
import com.m57.hermescontrol.ui.common.HermesScaffold
import com.m57.hermescontrol.ui.common.NavIcon
import com.m57.hermescontrol.ui.common.PylonDialog
import com.m57.hermescontrol.ui.common.SearchBar
import com.m57.hermescontrol.ui.common.SkeletonListState
import com.m57.hermescontrol.ui.common.ToastEffect
import com.m57.hermescontrol.ui.common.listContentPadding
import com.m57.hermescontrol.ui.common.listItemSpacing
import com.m57.hermescontrol.ui.common.toDetailRows
import com.m57.hermescontrol.ui.icons.HermesIcon
import com.m57.hermescontrol.ui.icons.HermesSymbol
import org.jetbrains.compose.resources.stringResource

@Composable
fun PluginsRoute(
    modifier: Modifier = Modifier,
    onOpenDrawer: (() -> Unit)? = null,
    viewModel: PluginsViewModel = viewModel { PluginsViewModel() },
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.loadPlugins()
        viewModel.loadPluginCatalog()
        viewModel.loadPluginAutoUpdate()
    }

    ToastEffect(toastMessage = state.toastMessage, onClearToast = viewModel::clearToast)

    PluginsScreen(
        state = state,
        modifier = modifier,
        onOpenDrawer = onOpenDrawer,
        onRefresh = viewModel::loadPlugins,
        onMemoryProviderChange = viewModel::updateMemoryProvider,
        onContextEngineChange = viewModel::updateContextEngine,
        onSaveProviders = viewModel::savePluginProviders,
        onInstallUrlChange = viewModel::updateInstallUrl,
        onInstallForceChange = viewModel::updateInstallForce,
        onInstallEnableChange = viewModel::updateInstallEnable,
        onInstall = { viewModel.installPluginFromUrl() },
        onTogglePlugin = viewModel::togglePlugin,
        onToggleVisibility = viewModel::togglePluginVisibility,
        onUpdatePlugin = { name -> viewModel.updatePlugin(name) },
        onActivatePlugin = viewModel::activatePlugin,
        onRequestRemove = viewModel::requestRemovePlugin,
        onConfirmRemove = viewModel::confirmRemovePlugin,
        onCancelRemove = viewModel::cancelRemovePlugin,
        onConfirmInstallReview = viewModel::confirmInstallReview,
        onCancelInstallReview = viewModel::cancelInstallReview,
        onRequestCatalogInstall = viewModel::requestCatalogInstall,
        onLoadCatalog = viewModel::loadPluginCatalog,
        onUpdateAllPlugins = viewModel::updateAllPlugins,
        onSetAutoUpdate = viewModel::setPluginAutoUpdate,
        onConfirmUpdateConsent = viewModel::confirmUpdateConsent,
        onCancelUpdateConsent = viewModel::cancelUpdateConsent,
        onConfirmUpdateScan = viewModel::confirmUpdateScan,
        onCancelUpdateScan = viewModel::cancelUpdateScan,
        onOpenPluginPage = { pluginId, pageId ->
            NavigationController.navigateTo(PluginPageDestination(pluginId, pageId))
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PluginsScreen(
    state: PluginsUiState,
    modifier: Modifier = Modifier,
    onOpenDrawer: (() -> Unit)? = null,
    onRefresh: () -> Unit,
    onMemoryProviderChange: (String) -> Unit,
    onContextEngineChange: (String) -> Unit,
    onSaveProviders: () -> Unit,
    onInstallUrlChange: (String) -> Unit,
    onInstallForceChange: (Boolean) -> Unit,
    onInstallEnableChange: (Boolean) -> Unit,
    onInstall: () -> Unit,
    onTogglePlugin: (PluginInfo) -> Unit,
    onToggleVisibility: (PluginInfo) -> Unit,
    onUpdatePlugin: (String) -> Unit,
    onActivatePlugin: (PluginInfo) -> Unit,
    onRequestRemove: (String) -> Unit,
    onConfirmRemove: () -> Unit,
    onCancelRemove: () -> Unit,
    onConfirmInstallReview: () -> Unit = {},
    onCancelInstallReview: () -> Unit = {},
    onRequestCatalogInstall: (PluginCatalogEntry) -> Unit = {},
    onLoadCatalog: () -> Unit = {},
    onUpdateAllPlugins: () -> Unit = {},
    onSetAutoUpdate: (Boolean) -> Unit = {},
    onConfirmUpdateConsent: () -> Unit = {},
    onCancelUpdateConsent: () -> Unit = {},
    onConfirmUpdateScan: () -> Unit = {},
    onCancelUpdateScan: () -> Unit = {},
    onOpenPluginPage: (pluginId: String, pageId: String) -> Unit = { _, _ -> },
) {
    var query by remember { mutableStateOf("") }
    var showDetail by remember { mutableStateOf<PluginInfo?>(null) }

    val filteredPlugins =
        remember(query, state.plugins) {
            state.plugins.filter { plugin ->
                plugin.name.contains(query, ignoreCase = true) ||
                    plugin.description?.contains(query, ignoreCase = true) == true
            }
        }
    val loadError = state.error

    // Install capability/scan review dialog
    state.installReview?.let { review ->
        val caution = review.scanVerdict == "caution" && !review.blocking
        PylonDialog(
            onDismissRequest = onCancelInstallReview,
            title =
                when {
                    review.blocking -> "Install blocked"
                    caution -> "Security scan warning"
                    else -> "Install ${review.catalogEntry?.name ?: review.body.identifier}"
                },
            confirmLabel =
                when {
                    review.blocking -> "Close"
                    caution -> "Install anyway"
                    else -> "Install"
                },
            onConfirm = if (review.blocking) onCancelInstallReview else onConfirmInstallReview,
            confirmEnabled = !state.installBusy,
            busy = state.installBusy,
            destructive = caution,
            dismissLabel = if (review.blocking) null else stringResource(Res.string.common_cancel),
            dismissEnabled = !state.installBusy,
            onDismiss = onCancelInstallReview,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                review.catalogEntry?.let { entry ->
                    if (entry.description.isNotBlank()) Text(entry.description)
                    Text(entry.capabilityDisclosure())
                }
                if (review.scanFindings.isNotEmpty()) {
                    Text(formatScanFindings(review.scanFindings))
                }
                if (review.scanVerdict != null) {
                    Text("Scan verdict: ${review.scanVerdict}")
                }
                when {
                    review.blocking -> Text("The security scan blocked this install.")
                    caution -> Text("The scan found warnings. Install anyway?")
                    else -> Text("Install this plugin on the gateway?")
                }
            }
        }
    }

    // Plugin update capability consent dialog
    state.updateConsent?.let { consent ->
        PylonDialog(
            onDismissRequest = onCancelUpdateConsent,
            title = "Capabilities changed for ${consent.name}",
            confirmLabel = "Accept and update",
            onConfirm = onConfirmUpdateConsent,
            dismissLabel = stringResource(Res.string.common_cancel),
            onDismiss = onCancelUpdateConsent,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (consent.sha != null) Text("New revision: ${consent.sha}")
                if (consent.deltaLines.isNotEmpty()) {
                    Text(consent.deltaLines.joinToString("\n"))
                } else {
                    Text("The update changes the capabilities this plugin declares.")
                }
            }
        }
    }

    // Plugin update scan review dialog
    state.updateScan?.let { scan ->
        val caution = scan.verdict == "caution"
        PylonDialog(
            onDismissRequest = onCancelUpdateScan,
            title = if (caution) "Security scan warning" else "Update blocked",
            confirmLabel = if (caution) "Update anyway" else "Close",
            onConfirm = if (caution) onConfirmUpdateScan else onCancelUpdateScan,
            destructive = caution,
            dismissLabel = if (caution) stringResource(Res.string.common_cancel) else null,
            onDismiss = onCancelUpdateScan,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(formatScanFindings(scan.findings))
                if (scan.verdict != null) Text("Scan verdict: ${scan.verdict}")
                Text(
                    if (caution) {
                        "The scan found warnings for ${scan.name}. Update anyway?"
                    } else {
                        "The security scan blocked the update for ${scan.name}."
                    },
                )
            }
        }
    }

    // Remove confirmation dialog
    if (state.removeConfirmPlugin != null) {
        AlertDialog(
            onDismissRequest = onCancelRemove,
            title = { Text(stringResource(Res.string.plugins_remove_confirm_title)) },
            text = {
                Text(
                    stringResource(
                        Res.string.plugins_remove_confirm_text,
                        state.removeConfirmPlugin ?: "",
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = onConfirmRemove,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) {
                    Text(stringResource(Res.string.plugins_action_remove))
                }
            },
            dismissButton = {
                TextButton(onClick = onCancelRemove) {
                    Text(stringResource(Res.string.common_cancel))
                }
            },
        )
    }

    PluginsScaffold(
        isRefreshing = state.isLoading,
        onReload = onRefresh,
        onOpenDrawer = onOpenDrawer,
    ) { insets ->
        when {
            state.isLoading && state.plugins.isEmpty() -> {
                SkeletonListState(modifier = Modifier.padding(top = insets.top))
            }

            loadError != null -> {
                ErrorState(
                    failure = loadError,
                    onRetry = onRefresh,
                    modifier = Modifier.padding(top = insets.top),
                )
            }

            state.plugins.isEmpty() && state.orphanPlugins.isEmpty() -> {
                EmptyState(
                    title = stringResource(Res.string.plugins_empty_title),
                    subtitle = stringResource(Res.string.plugins_empty_desc),
                    onAction = onRefresh,
                    actionLabel = stringResource(Res.string.content_desc_refresh),
                    modifier = Modifier.padding(top = insets.top),
                )
            }

            else -> {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Pinned above the list: as a list item it sat below the provider and
                    // install sections, which scrolled it off the first screen.
                    SearchBar(
                        query = query,
                        onQueryChange = { query = it },
                        placeholder = "Search plugins...",
                        modifier = Modifier.padding(start = Spacing.md, end = Spacing.md, top = insets.top),
                    )
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = listContentPadding(ChromeInsets.Zero),
                        verticalArrangement = listItemSpacing,
                    ) {
                        // Provider selection section
                        if (state.memoryOptions.isNotEmpty() || state.contextOptions.isNotEmpty()) {
                            item(key = "providers") {
                                ProviderSelectionSection(
                                    state = state,
                                    onMemoryProviderChange = onMemoryProviderChange,
                                    onContextEngineChange = onContextEngineChange,
                                    onSaveProviders = onSaveProviders,
                                )
                            }
                        }

                        // Install section
                        item(key = "install") {
                            InstallSection(
                                state = state,
                                onUrlChange = onInstallUrlChange,
                                onForceChange = onInstallForceChange,
                                onEnableChange = onInstallEnableChange,
                                onInstall = onInstall,
                            )
                        }

                        // Catalog and update controls
                        item(key = "catalog") {
                            PluginCatalogSection(
                                state = state,
                                query = query,
                                onLoadCatalog = onLoadCatalog,
                                onRequestCatalogInstall = onRequestCatalogInstall,
                                onUpdateAllPlugins = onUpdateAllPlugins,
                                onSetAutoUpdate = onSetAutoUpdate,
                            )
                        }

                        // Visible plugin pages section
                        item(key = "plugin-pages") {
                            PluginPagesSection(
                                plugins = state.plugins,
                                onOpenPluginPage = onOpenPluginPage,
                            )
                        }

                        // Plugin list
                        items(filteredPlugins, key = { it.name }) { plugin ->
                            PluginCard(
                                plugin = plugin,
                                busy = state.rowBusy == plugin.name,
                                onToggle = { onTogglePlugin(plugin) },
                                onRemove = { onRequestRemove(plugin.name) },
                                onToggleVisibility = { onToggleVisibility(plugin) },
                                onUpdate = { onUpdatePlugin(plugin.name) },
                                onActivate = { onActivatePlugin(plugin) },
                                onClick = { showDetail = plugin },
                            )
                        }

                        // Orphan dashboard plugins section
                        if (state.orphanPlugins.isNotEmpty()) {
                            item(key = "orphan-header") {
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = stringResource(Res.string.plugins_orphan_heading),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(vertical = Spacing.sm),
                                )
                            }
                            items(state.orphanPlugins, key = { "orphan-${it.name}" }) { plugin ->
                                OrphanPluginCard(plugin = plugin, onClick = { showDetail = plugin })
                            }
                        }
                    }
                }
            }
        }
    }

    showDetail?.let { plugin ->
        DetailDialog(
            title = plugin.name,
            rows = plugin.toDetailRows(),
            onDismiss = { showDetail = null },
            actions =
                if (plugin.pluginPages.isEmpty()) {
                    null
                } else {
                    {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            plugin.pluginPages.forEach { page ->
                                TextButton(
                                    onClick = {
                                        showDetail = null
                                        onOpenPluginPage(plugin.name, page.pageId)
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        if (page.hidden) {
                                            "Open hidden page: ${page.title}"
                                        } else {
                                            "Open plugin page: ${page.title}"
                                        },
                                    )
                                }
                            }
                        }
                    }
                },
        )
    }
}

@Composable
private fun PluginPagesSection(
    plugins: List<PluginInfo>,
    onOpenPluginPage: (pluginId: String, pageId: String) -> Unit,
) {
    val pages =
        plugins.flatMap { plugin ->
            plugin.pluginPages.filterNot { it.hidden }.map { page -> plugin to page }
        }
    if (pages.isEmpty()) return
    Text(
        text = "Plugin pages",
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm),
    )
    pages.forEach { (plugin, page) ->
        OutlinedButton(
            onClick = { onOpenPluginPage(plugin.name, page.pageId) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.md),
        ) {
            Text(page.title)
        }
    }
}

@Composable
fun PluginsScaffold(
    isRefreshing: Boolean,
    onReload: () -> Unit,
    onOpenDrawer: (() -> Unit)? = null,
    content: @Composable (ChromeInsets) -> Unit,
) {
    HermesScaffold(
        title = { Text(stringResource(Res.string.screen_plugins)) },
        navigationIcon = onOpenDrawer?.let { NavIcon.Menu(it) },
        isRefreshing = isRefreshing,
        onRefresh = onReload,
        content = content,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProviderSelectionSection(
    state: PluginsUiState,
    onMemoryProviderChange: (String) -> Unit,
    onContextEngineChange: (String) -> Unit,
    onSaveProviders: () -> Unit,
) {
    val providerDefaultsLabel = stringResource(Res.string.plugins_provider_defaults)

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
    ) {
        Column(modifier = Modifier.padding(Spacing.md)) {
            Text(
                text = stringResource(Res.string.plugins_providers_heading),
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(Res.string.plugins_providers_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(12.dp))

            // Memory provider dropdown
            Text(
                text = stringResource(Res.string.plugins_memory_provider_label),
                style = MaterialTheme.typography.labelMedium,
            )
            Spacer(modifier = Modifier.height(4.dp))
            ExposedDropdownField(
                label = stringResource(Res.string.plugins_memory_provider_label),
                options =
                    listOf(
                        providerDefaultsLabel,
                    ) + state.memoryOptions.map { it.name },
                selectedValue =
                    if (state.isMemoryBuiltin) {
                        providerDefaultsLabel
                    } else {
                        state.memoryProvider
                    },
                onOptionSelected = { selected ->
                    if (selected == providerDefaultsLabel) {
                        onMemoryProviderChange(PluginsUiState.MEMORY_PROVIDER_BUILTIN)
                    } else {
                        onMemoryProviderChange(selected)
                    }
                },
            )

            Spacer(modifier = Modifier.height(12.dp))

            // Context engine dropdown
            Text(
                text = stringResource(Res.string.plugins_context_engine_label),
                style = MaterialTheme.typography.labelMedium,
            )
            Spacer(modifier = Modifier.height(4.dp))
            ExposedDropdownField(
                label = stringResource(Res.string.plugins_context_engine_label),
                options = listOf("compressor") + state.contextOptions.map { it.name },
                selectedValue = state.contextEngine,
                onOptionSelected = onContextEngineChange,
            )

            Spacer(modifier = Modifier.height(12.dp))

            Button(
                onClick = onSaveProviders,
                enabled = !state.providerBusy,
            ) {
                if (state.providerBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(stringResource(Res.string.common_save))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun InstallSection(
    state: PluginsUiState,
    onUrlChange: (String) -> Unit,
    onForceChange: (Boolean) -> Unit,
    onEnableChange: (Boolean) -> Unit,
    onInstall: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
    ) {
        Column(modifier = Modifier.padding(Spacing.md)) {
            Text(
                text = stringResource(Res.string.plugins_install_heading),
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(Res.string.plugins_install_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = state.installUrl,
                onValueChange = onUrlChange,
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("owner/repo, owner/repo/subdir, or https://...") },
                singleLine = true,
                enabled = !state.installBusy,
            )

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(
                        checked = state.installForce,
                        onCheckedChange = onForceChange,
                        enabled = !state.installBusy,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(Res.string.plugins_force_reinstall),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(
                        checked = state.installEnable,
                        onCheckedChange = onEnableChange,
                        enabled = !state.installBusy,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(Res.string.plugins_enable_after_install),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Button(
                onClick = onInstall,
                enabled = !state.installBusy && state.installUrl.isNotBlank(),
            ) {
                if (state.installBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                } else {
                    HermesSymbol(
                        icon = HermesIcon.InstallDesktop,
                        contentDescription = null,
                        size = 18.dp,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(stringResource(Res.string.plugins_action_install))
            }
        }
    }
}

@Composable
private fun PluginCard(
    plugin: PluginInfo,
    busy: Boolean,
    onToggle: () -> Unit,
    onRemove: () -> Unit,
    onToggleVisibility: () -> Unit,
    onUpdate: () -> Unit,
    onActivate: () -> Unit,
    onClick: () -> Unit,
) {
    val statusColors = LocalHermesStatusColors.current

    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
    ) {
        Column(modifier = Modifier.padding(Spacing.md)) {
            // Header row: name + toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = plugin.name, style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        // Version badge
                        plugin.version?.let {
                            Text(
                                text = "v$it",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        // Source badge
                        plugin.source?.let {
                            Text(
                                text = it,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                if (plugin.installed) {
                    Switch(
                        checked = plugin.enabled,
                        onCheckedChange = { onToggle() },
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            // Description
            Text(
                text = plugin.description ?: stringResource(Res.string.plugins_no_desc),
                style = MaterialTheme.typography.bodyMedium,
            )

            // Status badges
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val statusColor =
                    when {
                        plugin.enabled -> statusColors.success
                        plugin.installed -> statusColors.warning
                        else -> statusColors.error
                    }
                Text(
                    text = plugin.runtimeStatus ?: "inactive",
                    style = MaterialTheme.typography.labelSmall,
                    color = statusColor,
                )
                if (plugin.authRequired) {
                    Text(
                        text = stringResource(Res.string.plugins_auth_required),
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColors.error,
                    )
                }
            }

            // Dashboard slots
            plugin.dashboardManifest?.slots?.let { slots ->
                if (slots.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(Res.string.plugins_dashboard_slots, slots.joinToString(", ")),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Auth command hint
            val authCommand = plugin.authCommand
            if (plugin.authRequired && authCommand != null) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(Res.string.plugins_auth_command_hint, authCommand),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Action buttons row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                if (plugin.installed) {
                    // Visibility toggle (only for plugins with dashboard manifest)
                    if (plugin.hasDashboardManifest) {
                        IconButton(
                            onClick = onToggleVisibility,
                            enabled = !busy,
                            modifier = Modifier.size(32.dp),
                        ) {
                            HermesSymbol(
                                icon = if (plugin.userHidden) HermesIcon.VisibilityOff else HermesIcon.Visibility,
                                contentDescription =
                                    if (plugin.userHidden) {
                                        stringResource(Res.string.plugins_show_in_sidebar)
                                    } else {
                                        stringResource(Res.string.plugins_hide_from_sidebar)
                                    },
                                size = 18.dp,
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                    }

                    // Update button
                    if (plugin.canUpdateGit) {
                        OutlinedButton(
                            onClick = onUpdate,
                            enabled = !busy,
                        ) {
                            Text(stringResource(Res.string.plugins_action_update))
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                    }

                    // Remove button with confirmation
                    if (plugin.canRemove) {
                        OutlinedButton(
                            onClick = onRemove,
                            enabled = !busy,
                            colors =
                                ButtonDefaults.outlinedButtonColors(
                                    contentColor = MaterialTheme.colorScheme.error,
                                ),
                        ) {
                            HermesSymbol(
                                icon = HermesIcon.Delete,
                                contentDescription = null,
                                size = 16.dp,
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(stringResource(Res.string.plugins_action_uninstall))
                        }
                    }
                } else {
                    Button(
                        onClick = onActivate,
                        enabled = !busy,
                    ) {
                        Text(stringResource(Res.string.plugins_action_install))
                    }
                }
            }
        }
    }
}

@Composable
private fun OrphanPluginCard(
    plugin: PluginInfo,
    onClick: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = plugin.name,
                    style = MaterialTheme.typography.titleSmall,
                )
                plugin.description?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun PluginCatalogSection(
    state: PluginsUiState,
    query: String,
    onLoadCatalog: () -> Unit,
    onRequestCatalogInstall: (PluginCatalogEntry) -> Unit,
    onUpdateAllPlugins: () -> Unit,
    onSetAutoUpdate: (Boolean) -> Unit,
) {
    val entries =
        remember(query, state.catalog) {
            state.catalog.filter { entry ->
                query.isBlank() ||
                    entry.name.contains(query, ignoreCase = true) ||
                    entry.description.contains(query, ignoreCase = true) ||
                    entry.capabilitySummary.contains(query, ignoreCase = true)
            }
        }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
    ) {
        Column(modifier = Modifier.padding(Spacing.md)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Plugin catalog",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onLoadCatalog, enabled = !state.catalogBusy) {
                    Text(if (state.catalogBusy) "Loading..." else "Refresh")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Plugin auto-update",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = state.autoUpdate?.autoApply ?: false,
                    onCheckedChange = onSetAutoUpdate,
                    enabled = state.autoUpdate != null && !state.autoUpdateBusy,
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            OutlinedButton(
                onClick = onUpdateAllPlugins,
                enabled = !state.updateAllBusy,
            ) {
                if (state.updateAllBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text("Update all plugins")
            }

            if (entries.isEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = if (state.catalogBusy) "Loading catalog..." else "No catalog entries",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                entries.forEach { entry ->
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = entry.name,
                                style = MaterialTheme.typography.titleSmall,
                            )
                            if (entry.description.isNotBlank()) {
                                Text(
                                    text = entry.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(
                                text = entry.capabilityDisclosure(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (entry.installed && entry.updateAvailable) {
                                Text(
                                    text = "Update available",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.tertiary,
                                )
                            }
                        }
                        if (entry.installed) {
                            Text(
                                text = "Installed",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            Button(
                                onClick = { onRequestCatalogInstall(entry) },
                                enabled = !state.installBusy,
                            ) {
                                Text("Install")
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun PluginCatalogEntry.capabilityDisclosure(): String {
    if (capabilitySummary.isNotBlank()) return capabilitySummary
    val parts =
        buildList {
            if (capabilities.providesTools.isNotEmpty()) {
                add("Tools: ${capabilities.providesTools.joinToString(", ")}")
            }
            if (capabilities.providesHooks.isNotEmpty()) {
                add("Hooks: ${capabilities.providesHooks.joinToString(", ")}")
            }
            if (capabilities.providesMiddleware.isNotEmpty()) {
                add("Middleware: ${capabilities.providesMiddleware.joinToString(", ")}")
            }
            if (capabilities.requiresEnv.isNotEmpty()) {
                add("Env: ${capabilities.requiresEnv.joinToString(", ")}")
            }
        }
    return if (parts.isEmpty()) {
        "No declared tools, hooks, middleware, or env requirements"
    } else {
        parts.joinToString(" · ")
    }
}

private fun formatScanFindings(findings: List<AgentPluginScanFinding>): String {
    if (findings.isEmpty()) return "No findings reported."
    return findings.joinToString("\n") { finding ->
        val location =
            when {
                finding.file.isBlank() -> ""
                finding.line > 0 -> "${finding.file}:${finding.line}"
                else -> finding.file
            }
        listOf(finding.severity, finding.category, location, finding.description)
            .filter { it.isNotBlank() }
            .joinToString(" ")
    }
}
