package com.m57.hermescontrol.ui.connectors

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.m57.hermescontrol.data.ws.rpc.generated.ConnectorAccountRow
import com.m57.hermescontrol.ui.common.PylonDialog
import com.m57.hermescontrol.ui.icons.HermesIcon
import com.m57.hermescontrol.ui.icons.HermesSymbol

/** Connectors route: accounts + catalog, wired to the gateway's connector operations. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConnectorsRoute(
    modifier: Modifier = Modifier,
    onOpenDrawer: (() -> Unit)? = null,
    viewModel: ConnectorsViewModel = remember { ConnectorsViewModel() },
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val uriHandler = LocalUriHandler.current

    LaunchedEffect(Unit) { viewModel.open() }
    DisposableEffect(Unit) { onDispose(viewModel::onLeave) }
    LaunchedEffect(state.toastMessage) {
        state.toastMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearToast()
        }
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text("Connectors") },
                navigationIcon = {
                    if (onOpenDrawer != null) {
                        IconButton(onClick = onOpenDrawer) {
                            HermesSymbol(icon = HermesIcon.Menu, contentDescription = "Open navigation")
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            when {
                state.unavailable -> {
                    Text(
                        "Connectors are not available on this gateway.",
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(24.dp).testTag("connectors_unavailable"),
                    )
                }
                else -> {
                    TabRow(selectedTabIndex = state.tab.ordinal) {
                        Tab(
                            selected = state.tab == ConnectorsTab.ACCOUNTS,
                            onClick = { viewModel.selectTab(ConnectorsTab.ACCOUNTS) },
                            text = { Text("Accounts") },
                            modifier = Modifier.testTag("connectors_tab_accounts"),
                        )
                        Tab(
                            selected = state.tab == ConnectorsTab.CATALOG,
                            onClick = { viewModel.selectTab(ConnectorsTab.CATALOG) },
                            text = { Text("Catalog") },
                            modifier = Modifier.testTag("connectors_tab_catalog"),
                        )
                    }
                    when (state.tab) {
                        ConnectorsTab.ACCOUNTS -> AccountsPane(state, viewModel)
                        ConnectorsTab.CATALOG -> CatalogPane(state, viewModel, onOpenUrl = uriHandler::openUri)
                    }
                }
            }
        }
    }
}

@Composable
private fun AccountsPane(
    state: ConnectorsUiState,
    viewModel: ConnectorsViewModel,
) {
    if (state.accounts.isEmpty()) {
        Text(
            if (state.loading) "Loading accounts…" else "No connected accounts yet. Add one from the catalog.",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(24.dp),
        )
        return
    }
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        items(state.accounts, key = { it.connectionId }) { account ->
            AccountRow(account, viewModel)
        }
    }
}

@Composable
private fun AccountRow(
    account: ConnectorAccountRow,
    viewModel: ConnectorsViewModel,
) {
    var showRename by remember { mutableStateOf(false) }
    var showRemove by remember { mutableStateOf(false) }

    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(account.alias ?: account.label, style = MaterialTheme.typography.titleMedium)
                Text(
                    "${account.connector} · ${account.status}" + (account.statusReason?.let { " — $it" } ?: ""),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = { showRename = true }, modifier = Modifier.testTag("connectors_rename")) {
                Text("Rename")
            }
            TextButton(onClick = { showRemove = true }, modifier = Modifier.testTag("connectors_disconnect")) {
                Text("Disconnect")
            }
        }
    }

    if (showRename) {
        var alias by remember { mutableStateOf(account.alias ?: account.label) }
        PylonDialog(
            title = "Rename account",
            confirmLabel = "Save",
            onConfirm = {
                showRename = false
                viewModel.renameAccount(account.connectionId, alias)
            },
            onDismissRequest = { showRename = false },
        ) {
            OutlinedTextField(value = alias, onValueChange = { alias = it }, singleLine = true)
        }
    }
    if (showRemove) {
        PylonDialog(
            title = "Disconnect this account?",
            confirmLabel = "Disconnect",
            destructive = true,
            onConfirm = {
                showRemove = false
                viewModel.removeAccount(account.connectionId)
            },
            onDismissRequest = { showRemove = false },
        ) {
            Text("The gateway revokes the connection. You can reconnect from the catalog.")
        }
    }
}

@Composable
private fun CatalogPane(
    state: ConnectorsUiState,
    viewModel: ConnectorsViewModel,
    onOpenUrl: (String) -> Unit,
) {
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        items(state.catalog, key = { it.slug }) { row ->
            Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(row.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            "${row.category} · ${row.description}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(
                        onClick = { viewModel.connect(row.slug) },
                        enabled = state.connectingSlug == null,
                        modifier = Modifier.testTag("connectors_connect_${row.slug}"),
                    ) { Text("Connect") }
                }
            }
        }
        if (state.targets.isNotEmpty()) {
            item(key = "operation_header") {
                Text(
                    when {
                        state.operationSettled -> "Connection finished"
                        state.deadlineExpired -> "Connection timed out — last known state"
                        else -> "Connecting…"
                    },
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(16.dp),
                )
            }
            items(state.targets, key = { it.name + it.state }) { target ->
                Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("${target.name}: ${target.state}", style = MaterialTheme.typography.bodyLarge)
                        target.detail?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall)
                        }
                        target.connectUrl?.let { url ->
                            TextButton(
                                onClick = { onOpenUrl(url) },
                                modifier = Modifier.testTag("connectors_auth_url"),
                            ) {
                                Text("Open authorization page")
                            }
                        }
                    }
                }
            }
        }
    }
}
