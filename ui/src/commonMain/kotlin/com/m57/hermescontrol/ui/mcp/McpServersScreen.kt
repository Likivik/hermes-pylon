package com.m57.hermescontrol.ui.mcp

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.m57.hermescontrol.data.model.McpCatalogEntry
import com.m57.hermescontrol.data.model.McpServer
import com.m57.hermescontrol.generated.resources.Res
import com.m57.hermescontrol.generated.resources.action_cancel
import com.m57.hermescontrol.generated.resources.action_delete
import com.m57.hermescontrol.generated.resources.empty_action_add_server
import com.m57.hermescontrol.generated.resources.mcp_servers_action_adding
import com.m57.hermescontrol.generated.resources.mcp_servers_action_authorize
import com.m57.hermescontrol.generated.resources.mcp_servers_action_submit
import com.m57.hermescontrol.generated.resources.mcp_servers_action_test
import com.m57.hermescontrol.generated.resources.mcp_servers_action_test_all
import com.m57.hermescontrol.generated.resources.mcp_servers_add_http
import com.m57.hermescontrol.generated.resources.mcp_servers_add_server
import com.m57.hermescontrol.generated.resources.mcp_servers_add_stdio
import com.m57.hermescontrol.generated.resources.mcp_servers_auth_header
import com.m57.hermescontrol.generated.resources.mcp_servers_auth_mode
import com.m57.hermescontrol.generated.resources.mcp_servers_auth_none
import com.m57.hermescontrol.generated.resources.mcp_servers_auth_oauth
import com.m57.hermescontrol.generated.resources.mcp_servers_catalog_empty
import com.m57.hermescontrol.generated.resources.mcp_servers_catalog_install
import com.m57.hermescontrol.generated.resources.mcp_servers_catalog_installing
import com.m57.hermescontrol.generated.resources.mcp_servers_catalog_required_env
import com.m57.hermescontrol.generated.resources.mcp_servers_catalog_search
import com.m57.hermescontrol.generated.resources.mcp_servers_catalog_source
import com.m57.hermescontrol.generated.resources.mcp_servers_empty_desc
import com.m57.hermescontrol.generated.resources.mcp_servers_empty_title
import com.m57.hermescontrol.generated.resources.mcp_servers_env_add
import com.m57.hermescontrol.generated.resources.mcp_servers_env_key
import com.m57.hermescontrol.generated.resources.mcp_servers_env_no_vars
import com.m57.hermescontrol.generated.resources.mcp_servers_env_value
import com.m57.hermescontrol.generated.resources.mcp_servers_env_vars
import com.m57.hermescontrol.generated.resources.mcp_servers_field_args
import com.m57.hermescontrol.generated.resources.mcp_servers_field_bearer_token
import com.m57.hermescontrol.generated.resources.mcp_servers_field_command
import com.m57.hermescontrol.generated.resources.mcp_servers_field_name
import com.m57.hermescontrol.generated.resources.mcp_servers_field_url
import com.m57.hermescontrol.generated.resources.mcp_servers_label_command
import com.m57.hermescontrol.generated.resources.mcp_servers_label_transport
import com.m57.hermescontrol.generated.resources.mcp_servers_oauth_dialog_desc
import com.m57.hermescontrol.generated.resources.mcp_servers_oauth_dialog_error
import com.m57.hermescontrol.generated.resources.mcp_servers_oauth_dialog_open_browser
import com.m57.hermescontrol.generated.resources.mcp_servers_oauth_dialog_status
import com.m57.hermescontrol.generated.resources.mcp_servers_oauth_dialog_title
import com.m57.hermescontrol.generated.resources.mcp_servers_section_catalog
import com.m57.hermescontrol.generated.resources.mcp_servers_status_error
import com.m57.hermescontrol.generated.resources.mcp_servers_status_healthy
import com.m57.hermescontrol.generated.resources.mcp_servers_status_needs_auth
import com.m57.hermescontrol.generated.resources.mcp_servers_status_testing
import com.m57.hermescontrol.generated.resources.screen_mcp_servers
import com.m57.hermescontrol.theme.LocalPylonType
import com.m57.hermescontrol.theme.LocalSpacing
import com.m57.hermescontrol.theme.Spacing
import com.m57.hermescontrol.ui.common.DetailDialog
import com.m57.hermescontrol.ui.common.EmptyState
import com.m57.hermescontrol.ui.common.ErrorState
import com.m57.hermescontrol.ui.common.HermesListItem
import com.m57.hermescontrol.ui.common.HermesScaffold
import com.m57.hermescontrol.ui.common.NavIcon
import com.m57.hermescontrol.ui.common.SearchBar
import com.m57.hermescontrol.ui.common.SectionHeader
import com.m57.hermescontrol.ui.common.SkeletonListState
import com.m57.hermescontrol.ui.common.StatusBadge
import com.m57.hermescontrol.ui.common.StatusBadgeType
import com.m57.hermescontrol.ui.common.ToastEffect
import com.m57.hermescontrol.ui.common.listContentPadding
import com.m57.hermescontrol.ui.common.listItemSpacing
import com.m57.hermescontrol.ui.common.toDetailRows
import com.m57.hermescontrol.ui.icons.HermesIcon
import com.m57.hermescontrol.ui.icons.HermesSymbol
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/**
 * Everything the MCP screen can ask for, as an interface.
 *
 * Twenty-eight individual lambdas is unreadable, and taking the ViewModel directly makes the
 * screen untestable. The route implements this over the ViewModel; goldens implement it with
 * no-ops.
 */
interface McpActions {
    fun loadServers()

    fun testAllServers()

    fun toggleServer(server: McpServer)

    fun testServer(name: String)

    fun deleteServer(name: String)

    fun toggleAddForm()

    fun setAddMode(mode: AddServerMode)

    fun updateAddServerName(v: String)

    fun updateAddServerUrl(v: String)

    fun updateAddServerCommand(v: String)

    fun updateAddServerArgs(v: String)

    fun updateAddServerAuth(v: String)

    fun updateAddServerBearerToken(v: String)

    fun submitAddServer()

    fun startEditingEnv(server: McpServer)

    fun stopEditingEnv()

    fun updateEnvKey(v: String)

    fun updateEnvValue(v: String)

    fun addEnvVar(serverName: String)

    fun removeEnvVar(
        serverName: String,
        key: String,
    )

    fun loadCatalog()

    fun updateCatalogQuery(v: String)

    fun installCatalogEntry(entry: McpCatalogEntry)

    fun updateCatalogEnvVar(
        key: String,
        value: String,
    )

    fun startMcpOAuthFlow(
        server: McpServer,
        onOpenBrowser: (String) -> Boolean,
    )

    fun retryMcpOAuthBrowser(onOpenBrowser: (String) -> Boolean)

    fun dismissOAuthFlow()

    fun clearToast()
}

@Composable
fun McpServersRoute(
    modifier: Modifier = Modifier,
    onOpenDrawer: (() -> Unit)? = null,
    viewModel: McpServersViewModel = viewModel { McpServersViewModel() },
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    McpServersScreen(
        state = state,
        actions =
            object : McpActions {
                override fun loadServers() = viewModel.loadServers()

                override fun testAllServers() = viewModel.testAllServers()

                override fun toggleServer(server: McpServer) = viewModel.toggleServer(server)

                override fun testServer(name: String) = viewModel.testServer(name)

                override fun deleteServer(name: String) = viewModel.deleteServer(name)

                override fun toggleAddForm() = viewModel.toggleAddForm()

                override fun setAddMode(mode: AddServerMode) = viewModel.setAddMode(mode)

                override fun updateAddServerName(v: String) = viewModel.updateAddServerName(v)

                override fun updateAddServerUrl(v: String) = viewModel.updateAddServerUrl(v)

                override fun updateAddServerCommand(v: String) = viewModel.updateAddServerCommand(v)

                override fun updateAddServerArgs(v: String) = viewModel.updateAddServerArgs(v)

                override fun updateAddServerAuth(v: String) = viewModel.updateAddServerAuth(v)

                override fun updateAddServerBearerToken(v: String) = viewModel.updateAddServerBearerToken(v)

                override fun submitAddServer() = viewModel.submitAddServer()

                override fun startEditingEnv(server: McpServer) = viewModel.startEditingEnv(server)

                override fun stopEditingEnv() = viewModel.stopEditingEnv()

                override fun updateEnvKey(v: String) = viewModel.updateEnvKey(v)

                override fun updateEnvValue(v: String) = viewModel.updateEnvValue(v)

                override fun addEnvVar(serverName: String) = viewModel.addEnvVar(serverName)

                override fun removeEnvVar(
                    serverName: String,
                    key: String,
                ) = viewModel.removeEnvVar(serverName, key)

                override fun loadCatalog() = viewModel.loadCatalog()

                override fun updateCatalogQuery(v: String) = viewModel.updateCatalogQuery(v)

                override fun installCatalogEntry(entry: McpCatalogEntry) = viewModel.installCatalogEntry(entry)

                override fun updateCatalogEnvVar(
                    key: String,
                    value: String,
                ) = viewModel.updateCatalogEnvVar(key, value)

                override fun startMcpOAuthFlow(
                    server: McpServer,
                    onOpenBrowser: (String) -> Boolean,
                ) = viewModel.startMcpOAuthFlow(server, onOpenBrowser)

                override fun retryMcpOAuthBrowser(onOpenBrowser: (String) -> Boolean) =
                    viewModel.retryMcpOAuthBrowser(onOpenBrowser)

                override fun dismissOAuthFlow() = viewModel.dismissOAuthFlow()

                override fun clearToast() = viewModel.clearToast()
            },
        modifier = modifier,
        onOpenDrawer = onOpenDrawer,
    )
}

@Composable
fun McpServersScreen(
    state: McpServersUiState,
    actions: McpActions,
    modifier: Modifier = Modifier,
    onOpenDrawer: (() -> Unit)? = null,
) {
    val spacing = LocalSpacing.current
    val launcher = rememberExternalUrlLauncher()
    var query by remember { mutableStateOf("") }
    var showDetail by remember { mutableStateOf<McpServer?>(null) }

    val filteredServers =
        remember(query, state.servers) {
            state.servers.filter { server ->
                server.name.contains(query, ignoreCase = true) ||
                    server.command?.contains(query, ignoreCase = true) == true ||
                    server.transport?.contains(query, ignoreCase = true) == true
            }
        }

    val filteredCatalog =
        remember(state.catalogQuery, state.catalogEntries) {
            val q = state.catalogQuery.trim().lowercase()
            if (q.isEmpty()) {
                state.catalogEntries
            } else {
                state.catalogEntries.filter {
                    it.name.lowercase().contains(q) ||
                        it.description?.lowercase()?.contains(q) == true
                }
            }
        }

    LaunchedEffect(Unit) { actions.loadServers() }
    ToastEffect(toastMessage = state.toastMessage, onClearToast = actions::clearToast)

    HermesScaffold(
        title = { Text(stringResource(Res.string.screen_mcp_servers)) },
        navigationIcon = onOpenDrawer?.let { NavIcon.Menu(it) },
        isRefreshing = state.isLoading,
        onRefresh = { actions.loadServers() },
        actions = {
            IconButton(
                onClick = actions::testAllServers,
                enabled = !state.isTestingAll && state.servers.any { it.enabled },
            ) {
                if (state.isTestingAll) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    HermesSymbol(
                        icon = HermesIcon.Science,
                        contentDescription = stringResource(Res.string.mcp_servers_action_test_all),
                    )
                }
            }
        },
    ) { paddingValues ->
        when {
            state.isLoading && state.servers.isEmpty() -> {
                SkeletonListState(modifier = Modifier.padding(paddingValues))
            }

            state.errorMessage != null -> {
                ErrorState(
                    message = state.errorMessage ?: "",
                    onRetry = { actions.loadServers() },
                    modifier = Modifier.padding(paddingValues),
                )
            }

            else -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = listContentPadding,
                    verticalArrangement = listItemSpacing,
                ) {
                    // ── 1. Add server ────────────────────────────────────
                    item(key = "add-header") {
                        AddServerSection(state, actions, spacing)
                    }

                    // ── 2. Search ────────────────────────────────────────
                    item(key = "search") {
                        SearchBar(
                            query = query,
                            onQueryChange = { query = it },
                            placeholder = "Search MCP servers...",
                        )
                    }

                    // ── 3. Server list ───────────────────────────────────
                    if (filteredServers.isEmpty() && query.isEmpty()) {
                        item(key = "empty") {
                            EmptyState(
                                title = stringResource(Res.string.mcp_servers_empty_title),
                                subtitle = stringResource(Res.string.mcp_servers_empty_desc),
                                actionLabel = stringResource(Res.string.empty_action_add_server),
                                onAction = { actions.toggleAddForm() },
                            )
                        }
                    } else if (filteredServers.isEmpty()) {
                        item(key = "no-match") {
                            Text(
                                text = "No servers match \"$query\"",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(spacing.md),
                            )
                        }
                    }

                    items(filteredServers, key = { "server:${it.name}" }) { server ->
                        ServerCard(
                            server = server,
                            state = state,
                            actions = actions,
                            spacing = spacing,
                            onClick = { showDetail = server },
                            onOpenBrowser = { url -> openOAuthAuthorization(launcher, url) },
                        )
                    }

                    // ── 4. Catalog ──────────────────────────────────────
                    item(key = "catalog-header") {
                        CatalogSection(
                            state = state,
                            actions = actions,
                            spacing = spacing,
                            filteredCatalog = filteredCatalog,
                        )
                    }
                }
            }
        }
    }

    showDetail?.let { server ->
        DetailDialog(
            title = server.name,
            rows = server.toDetailRows(),
            onDismiss = { showDetail = null },
        )
    }

    state.activeOAuthFlow?.let { flow ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { actions.dismissOAuthFlow() },
            confirmButton = {
                Button(
                    onClick = {
                        actions.retryMcpOAuthBrowser { url ->
                            openOAuthAuthorization(launcher, url)
                        }
                    },
                ) {
                    Text(stringResource(Res.string.mcp_servers_oauth_dialog_open_browser))
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { actions.dismissOAuthFlow() }) {
                    Text(stringResource(Res.string.action_cancel))
                }
            },
            title = {
                Text(stringResource(Res.string.mcp_servers_oauth_dialog_title))
            },
            text = {
                Column {
                    Text(stringResource(Res.string.mcp_servers_oauth_dialog_desc))
                    Spacer(modifier = Modifier.height(spacing.sm))
                    Text(
                        text = stringResource(Res.string.mcp_servers_oauth_dialog_status, flow.status),
                        fontWeight = FontWeight.SemiBold,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    flow.error?.let { err ->
                        Spacer(modifier = Modifier.height(spacing.xs))
                        Text(
                            text = stringResource(Res.string.mcp_servers_oauth_dialog_error, err),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            },
        )
    }
}

private fun openOAuthAuthorization(
    launcher: ExternalUrlLauncher,
    url: String,
): Boolean {
    val safeUrl = McpOAuthPolicy.authorizationUrlOrNull(url) ?: return false
    return launcher.openExternalUrl(safeUrl)
}

// ── Sections ──────────────────────────────────────────────────────

@Composable
private fun AddServerSection(
    state: McpServersUiState,
    actions: McpActions,
    spacing: com.m57.hermescontrol.theme.Spacing,
) {
    SectionHeader(
        title = stringResource(Res.string.mcp_servers_add_server),
        trailing = {
            TextButton(onClick = { actions.toggleAddForm() }) {
                Text(if (state.showAddForm) "Hide" else "New")
            }
        },
    )

    AnimatedVisibility(visible = state.showAddForm) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        ) {
            Column(modifier = Modifier.padding(spacing.md)) {
                SecondaryTabRow(selectedTabIndex = if (state.addMode == AddServerMode.HTTP) 0 else 1) {
                    Tab(
                        selected = state.addMode == AddServerMode.HTTP,
                        onClick = { actions.setAddMode(AddServerMode.HTTP) },
                        text = { Text(stringResource(Res.string.mcp_servers_add_http)) },
                    )
                    Tab(
                        selected = state.addMode == AddServerMode.Stdio,
                        onClick = { actions.setAddMode(AddServerMode.Stdio) },
                        text = { Text(stringResource(Res.string.mcp_servers_add_stdio)) },
                    )
                }

                Spacer(modifier = Modifier.height(spacing.sm))

                OutlinedTextField(
                    value = state.addServerName,
                    onValueChange = actions::updateAddServerName,
                    label = { Text(stringResource(Res.string.mcp_servers_field_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(modifier = Modifier.height(spacing.sm))

                if (state.addMode == AddServerMode.HTTP) {
                    OutlinedTextField(
                        value = state.addServerUrl,
                        onValueChange = actions::updateAddServerUrl,
                        label = { Text(stringResource(Res.string.mcp_servers_field_url)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    )
                    Spacer(modifier = Modifier.height(spacing.sm))
                    Text(
                        text = stringResource(Res.string.mcp_servers_auth_mode),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(spacing.xs))
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                        verticalArrangement = Arrangement.spacedBy(spacing.sm),
                    ) {
                        FilterChip(
                            selected = state.addServerAuth == "none",
                            onClick = { actions.updateAddServerAuth("none") },
                            label = { Text(stringResource(Res.string.mcp_servers_auth_none)) },
                        )
                        FilterChip(
                            selected = state.addServerAuth == "header",
                            onClick = { actions.updateAddServerAuth("header") },
                            label = { Text(stringResource(Res.string.mcp_servers_auth_header)) },
                        )
                        FilterChip(
                            selected = state.addServerAuth == "oauth",
                            onClick = { actions.updateAddServerAuth("oauth") },
                            label = { Text(stringResource(Res.string.mcp_servers_auth_oauth)) },
                        )
                    }
                    if (state.addServerAuth == "header") {
                        Spacer(modifier = Modifier.height(spacing.sm))
                        OutlinedTextField(
                            value = state.addServerBearerToken,
                            onValueChange = actions::updateAddServerBearerToken,
                            label = { Text(stringResource(Res.string.mcp_servers_field_bearer_token)) },
                            singleLine = true,
                            visualTransformation = remember { PasswordVisualTransformation() },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                } else {
                    OutlinedTextField(
                        value = state.addServerCommand,
                        onValueChange = actions::updateAddServerCommand,
                        label = { Text(stringResource(Res.string.mcp_servers_field_command)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(modifier = Modifier.height(spacing.sm))
                    OutlinedTextField(
                        value = state.addServerArgs,
                        onValueChange = actions::updateAddServerArgs,
                        label = { Text(stringResource(Res.string.mcp_servers_field_args)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                Spacer(modifier = Modifier.height(spacing.md))
                Button(
                    onClick = { actions.submitAddServer() },
                    enabled = !state.addingServer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        if (state.addingServer) {
                            stringResource(Res.string.mcp_servers_action_adding)
                        } else {
                            stringResource(Res.string.mcp_servers_action_submit)
                        },
                    )
                }
            }
        }
    }
}

/** A 40 dp tile: filled when the server is enabled, muted when it is not. */
@Composable
private fun McpServerTile(enabled: Boolean) {
    Box(
        modifier =
            Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(
                    if (enabled) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                ),
        contentAlignment = Alignment.Center,
    ) {
        HermesSymbol(
            icon = HermesIcon.CloudDownload,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
private fun ServerCard(
    server: McpServer,
    state: McpServersUiState,
    actions: McpActions,
    spacing: com.m57.hermescontrol.theme.Spacing,
    onClick: () -> Unit,
    onOpenBrowser: (String) -> Boolean,
) {
    var showEnv by remember { mutableStateOf(false) }
    val isTesting = server.name in state.testingServers
    val testResult = state.serverTestResults[server.name]
    val healthStatus = McpHealthStatus.resolve(isTesting, testResult, server.status, server.error)

    Column(modifier = Modifier.fillMaxWidth()) {
        HermesListItem(
            onClick = onClick,
            leading = { McpServerTile(enabled = server.enabled) },
            headline = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = server.name.replaceFirstChar { it.uppercase() },
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(modifier = Modifier.width(spacing.sm))
                    when (healthStatus) {
                        McpHealthStatus.HEALTHY ->
                            HealthBadge(Res.string.mcp_servers_status_healthy, StatusBadgeType.SUCCESS)
                        McpHealthStatus.AUTH_REQUIRED ->
                            HealthBadge(Res.string.mcp_servers_status_needs_auth, StatusBadgeType.WARNING)
                        McpHealthStatus.ERROR ->
                            HealthBadge(Res.string.mcp_servers_status_error, StatusBadgeType.ERROR)
                        McpHealthStatus.TESTING ->
                            HealthBadge(Res.string.mcp_servers_status_testing, StatusBadgeType.INFO)
                        McpHealthStatus.UNKNOWN -> ServerStatusBadge(server.status)
                    }
                }
            },
            supporting = {
                Column {
                    Text(
                        text = stringResource(Res.string.mcp_servers_label_transport, server.transport ?: "stdio"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val toolInfos = testResult?.tools
                    val toolCount = toolInfos?.size ?: server.tools?.size
                    if (toolCount != null && toolCount > 0) {
                        Spacer(modifier = Modifier.height(spacing.xs))
                        Text(
                            text =
                                McpTokenEstimator.formatTokenOverhead(
                                    toolCount,
                                    toolInfos?.let(McpTokenEstimator::estimateTokens),
                                ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            },
            trailing = {
                Switch(
                    checked = server.enabled,
                    onCheckedChange = { actions.toggleServer(server) },
                )
            },
            containerColor = Color.Transparent,
        )
        Column(modifier = Modifier.fillMaxWidth().padding(start = spacing.md, end = spacing.md, bottom = spacing.md)) {
            // URL or Command
            val serverUrl = server.url
            if (serverUrl != null) {
                Spacer(modifier = Modifier.height(spacing.sm))
                Text(
                    text = serverUrl,
                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = LocalPylonType.current.mono),
                )
            } else if (server.command != null) {
                Spacer(modifier = Modifier.height(spacing.sm))
                Text(
                    text = stringResource(Res.string.mcp_servers_label_command),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "${server.command} ${server.args.orEmpty().joinToString(" ")}",
                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = LocalPylonType.current.mono),
                )
            }

            // Error diagnostics
            server.error?.let { error ->
                if (error.isNotBlank()) {
                    Spacer(modifier = Modifier.height(spacing.sm))
                    StatusBadge(
                        text = error,
                        status = StatusBadgeType.ERROR,
                    )
                }
            }

            Spacer(modifier = Modifier.height(spacing.sm))

            if (server.auth == "oauth") {
                FilledTonalButton(
                    onClick = { actions.startMcpOAuthFlow(server, onOpenBrowser) },
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    HermesSymbol(icon = HermesIcon.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(spacing.xs))
                    Text(stringResource(Res.string.mcp_servers_action_authorize))
                }
                Spacer(modifier = Modifier.height(spacing.sm))
            }

            // Action buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                FilledTonalButton(
                    onClick = { actions.testServer(server.name) },
                    enabled = !isTesting,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    if (isTesting) {
                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(spacing.xs))
                        Text(stringResource(Res.string.mcp_servers_status_testing), maxLines = 1)
                    } else {
                        HermesSymbol(
                            icon = HermesIcon.Science,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(spacing.xs))
                        Text(stringResource(Res.string.mcp_servers_action_test), maxLines = 1)
                    }
                }
                IconButton(onClick = { actions.deleteServer(server.name) }) {
                    HermesSymbol(
                        icon = HermesIcon.Delete,
                        contentDescription = stringResource(Res.string.action_delete),
                    )
                }
            }

            // Env vars toggle
            TextButton(
                onClick = { showEnv = !showEnv },
                modifier = Modifier.fillMaxWidth(),
            ) {
                HermesSymbol(icon = HermesIcon.Storage, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(spacing.xs))
                Text(stringResource(Res.string.mcp_servers_env_vars))
            }

            AnimatedVisibility(visible = showEnv) {
                EnvVarSection(server = server, state = state, actions = actions, spacing = spacing)
            }
        }
    }
}

@Composable
private fun EnvVarSection(
    server: McpServer,
    state: McpServersUiState,
    actions: McpActions,
    spacing: com.m57.hermescontrol.theme.Spacing,
) {
    val isEditing = state.editingEnvFor == server.name
    val env = server.env ?: emptyMap()

    if (env.isEmpty() && !isEditing) {
        Text(
            text = stringResource(Res.string.mcp_servers_env_no_vars),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = spacing.xs),
        )
    } else {
        env.forEach { (key, value) ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = key, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = if (value.length > 30) "${value.take(15)}…${value.takeLast(10)}" else value,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = LocalPylonType.current.mono),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = { actions.removeEnvVar(server.name, key) }) {
                    HermesSymbol(
                        icon = HermesIcon.Close,
                        contentDescription = "Remove",
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }

    if (isEditing) {
        HorizontalDivider(modifier = Modifier.padding(vertical = spacing.sm))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = state.envKeyInput,
                onValueChange = actions::updateEnvKey,
                label = { Text(stringResource(Res.string.mcp_servers_env_key)) },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = state.envValueInput,
                onValueChange = actions::updateEnvValue,
                label = { Text(stringResource(Res.string.mcp_servers_env_value)) },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(modifier = Modifier.height(spacing.sm))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            Button(onClick = { actions.addEnvVar(server.name) }) {
                Text(stringResource(Res.string.mcp_servers_env_add))
            }
            OutlinedButton(onClick = { actions.stopEditingEnv() }) {
                Text(stringResource(Res.string.action_cancel))
            }
        }
    } else {
        TextButton(onClick = { actions.startEditingEnv(server) }) {
            HermesSymbol(icon = HermesIcon.Add, contentDescription = null, modifier = Modifier.size(14.dp))
            Spacer(modifier = Modifier.width(spacing.xs))
            Text(stringResource(Res.string.mcp_servers_env_add))
        }
    }
}

@Composable
private fun ServerStatusBadge(status: String?) {
    if (status == null) return
    val badgeType =
        when (status.lowercase()) {
            "running", "ok", "connected" -> StatusBadgeType.SUCCESS
            "error", "failed" -> StatusBadgeType.ERROR
            "stopped" -> StatusBadgeType.NEUTRAL
            else -> StatusBadgeType.NEUTRAL
        }
    StatusBadge(text = status, status = badgeType)
}

@Composable
private fun HealthBadge(
    textRes: StringResource,
    type: StatusBadgeType,
) {
    StatusBadge(text = stringResource(textRes), status = type)
}

// ── Catalog ─────────────────────────────────────────────────────

@Composable
private fun CatalogSection(
    state: McpServersUiState,
    actions: McpActions,
    spacing: com.m57.hermescontrol.theme.Spacing,
    filteredCatalog: List<McpCatalogEntry>,
) {
    val catalogExpanded = remember { mutableStateOf(false) }

    SectionHeader(
        title = stringResource(Res.string.mcp_servers_section_catalog),
        trailing = {
            TextButton(onClick = {
                catalogExpanded.value = !catalogExpanded.value
                if (catalogExpanded.value && state.catalogEntries.isEmpty() && !state.catalogLoading) {
                    actions.loadCatalog()
                }
            }) {
                Text(if (catalogExpanded.value) "Hide" else "Browse")
            }
        },
    )

    AnimatedVisibility(visible = catalogExpanded.value) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Search
            OutlinedTextField(
                value = state.catalogQuery,
                onValueChange = actions::updateCatalogQuery,
                label = { Text(stringResource(Res.string.mcp_servers_catalog_search)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(bottom = spacing.sm),
            )

            // Loading / error / content
            when {
                state.catalogLoading -> {
                    Spacer(modifier = Modifier.height(spacing.sm))
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp))
                    }
                    Spacer(modifier = Modifier.height(spacing.sm))
                }

                state.catalogError != null -> {
                    ErrorState(
                        message = state.catalogError,
                        onRetry = { actions.loadCatalog() },
                    )
                }

                filteredCatalog.isEmpty() -> {
                    Text(
                        text = stringResource(Res.string.mcp_servers_catalog_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = spacing.md),
                    )
                }

                else -> {
                    filteredCatalog.forEach { entry ->
                        CatalogEntryCard(
                            entry = entry,
                            state = state,
                            actions = actions,
                            spacing = spacing,
                        )
                        Spacer(modifier = Modifier.height(spacing.sm))
                    }
                }
            }
        }
    }
}

@Composable
private fun CatalogEntryCard(
    entry: McpCatalogEntry,
    state: McpServersUiState,
    actions: McpActions,
    spacing: com.m57.hermescontrol.theme.Spacing,
) {
    var showInstallForm by remember { mutableStateOf(false) }
    val isInstalling = state.installingCatalogEntry == entry.name

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(modifier = Modifier.padding(spacing.md)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entry.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    entry.source?.let {
                        Text(
                            text = stringResource(Res.string.mcp_servers_catalog_source, it),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Button(
                    onClick = {
                        if (entry.env?.isNotEmpty() == true) {
                            showInstallForm = !showInstallForm
                        } else {
                            actions.installCatalogEntry(entry)
                        }
                    },
                    enabled = !isInstalling,
                ) {
                    Text(
                        if (isInstalling) {
                            stringResource(Res.string.mcp_servers_catalog_installing)
                        } else {
                            stringResource(Res.string.mcp_servers_catalog_install)
                        },
                    )
                }
            }

            entry.description?.let {
                Spacer(modifier = Modifier.height(spacing.xs))
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            // Install form with env vars
            AnimatedVisibility(visible = showInstallForm) {
                Column(modifier = Modifier.padding(top = spacing.sm)) {
                    entry.env?.let { envVars ->
                        if (envVars.isNotEmpty()) {
                            Text(
                                text = stringResource(Res.string.mcp_servers_catalog_required_env),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(modifier = Modifier.height(spacing.sm))
                            envVars.forEach { envVar ->
                                val label = envVar.label ?: envVar.key
                                val currentValue = state.catalogInstallEnv[envVar.key] ?: ""
                                OutlinedTextField(
                                    value = currentValue,
                                    onValueChange = { actions.updateCatalogEnvVar(envVar.key, it) },
                                    label = { Text(label) },
                                    placeholder = envVar.description?.let { { Text(it) } },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Spacer(modifier = Modifier.height(spacing.sm))
                            }
                        }
                    }
                    Button(
                        onClick = { actions.installCatalogEntry(entry) },
                        enabled = !isInstalling,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            if (isInstalling) {
                                stringResource(Res.string.mcp_servers_catalog_installing)
                            } else {
                                stringResource(Res.string.mcp_servers_catalog_install)
                            },
                        )
                    }
                }
            }
        }
    }
}
