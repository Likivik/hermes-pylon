package com.m57.hermescontrol.ui.cron

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.m57.hermescontrol.data.model.CronJob
import com.m57.hermescontrol.generated.resources.Res
import com.m57.hermescontrol.generated.resources.action_cancel
import com.m57.hermescontrol.generated.resources.action_delete
import com.m57.hermescontrol.generated.resources.action_discard
import com.m57.hermescontrol.generated.resources.cron_action_add
import com.m57.hermescontrol.generated.resources.cron_action_edit
import com.m57.hermescontrol.generated.resources.cron_action_run
import com.m57.hermescontrol.generated.resources.cron_badge_continuity
import com.m57.hermescontrol.generated.resources.cron_badge_dispatch_error
import com.m57.hermescontrol.generated.resources.cron_delete_message
import com.m57.hermescontrol.generated.resources.cron_delete_title
import com.m57.hermescontrol.generated.resources.cron_detail_dispatch_error
import com.m57.hermescontrol.generated.resources.cron_discard_message
import com.m57.hermescontrol.generated.resources.cron_discard_title
import com.m57.hermescontrol.generated.resources.cron_edit_action_save
import com.m57.hermescontrol.generated.resources.cron_edit_field_base_url
import com.m57.hermescontrol.generated.resources.cron_edit_field_deliver
import com.m57.hermescontrol.generated.resources.cron_edit_field_model
import com.m57.hermescontrol.generated.resources.cron_edit_field_name
import com.m57.hermescontrol.generated.resources.cron_edit_field_no_agent
import com.m57.hermescontrol.generated.resources.cron_edit_field_prompt
import com.m57.hermescontrol.generated.resources.cron_edit_field_provider
import com.m57.hermescontrol.generated.resources.cron_edit_field_run_continuity
import com.m57.hermescontrol.generated.resources.cron_edit_field_schedule
import com.m57.hermescontrol.generated.resources.cron_edit_field_script
import com.m57.hermescontrol.generated.resources.cron_edit_field_skills
import com.m57.hermescontrol.generated.resources.cron_edit_field_workdir
import com.m57.hermescontrol.generated.resources.cron_edit_hint_deliver
import com.m57.hermescontrol.generated.resources.cron_edit_hint_run_continuity
import com.m57.hermescontrol.generated.resources.cron_edit_hint_schedule
import com.m57.hermescontrol.generated.resources.cron_edit_hint_skills
import com.m57.hermescontrol.generated.resources.cron_edit_monitor_hint
import com.m57.hermescontrol.generated.resources.cron_edit_monitor_mode
import com.m57.hermescontrol.generated.resources.cron_edit_monitor_off
import com.m57.hermescontrol.generated.resources.cron_edit_monitor_script
import com.m57.hermescontrol.generated.resources.cron_edit_monitor_script_field
import com.m57.hermescontrol.generated.resources.cron_edit_monitor_url
import com.m57.hermescontrol.generated.resources.cron_edit_monitor_url_field
import com.m57.hermescontrol.generated.resources.cron_edit_title
import com.m57.hermescontrol.generated.resources.cron_edit_title_new
import com.m57.hermescontrol.generated.resources.cron_empty_desc
import com.m57.hermescontrol.generated.resources.cron_empty_title
import com.m57.hermescontrol.generated.resources.cron_status_active
import com.m57.hermescontrol.generated.resources.cron_status_blocked_config
import com.m57.hermescontrol.generated.resources.cron_status_no_change
import com.m57.hermescontrol.generated.resources.cron_status_paused
import com.m57.hermescontrol.generated.resources.empty_action_create_job
import com.m57.hermescontrol.generated.resources.screen_cron
import com.m57.hermescontrol.theme.LocalPylonType
import com.m57.hermescontrol.theme.LocalSpacing
import com.m57.hermescontrol.theme.Radius
import com.m57.hermescontrol.theme.Spacing
import com.m57.hermescontrol.ui.common.EmptyState
import com.m57.hermescontrol.ui.common.ErrorState
import com.m57.hermescontrol.ui.common.ExposedDropdownField
import com.m57.hermescontrol.ui.common.HermesListItem
import com.m57.hermescontrol.ui.common.HermesScaffold
import com.m57.hermescontrol.ui.common.LoadingState
import com.m57.hermescontrol.ui.common.NavIcon
import com.m57.hermescontrol.ui.common.SkeletonListState
import com.m57.hermescontrol.ui.common.StatusBadge
import com.m57.hermescontrol.ui.common.StatusBadgeType
import com.m57.hermescontrol.ui.common.ToastEffect
import com.m57.hermescontrol.ui.common.listContentPadding
import com.m57.hermescontrol.ui.common.listItemSpacing
import com.m57.hermescontrol.ui.icons.HermesIcon
import com.m57.hermescontrol.ui.icons.HermesSymbol
import com.m57.hermescontrol.util.CronExpressionFormatter
import com.m57.hermescontrol.util.formatIsoTimestamp
import org.jetbrains.compose.resources.stringResource

/**
 * Route: the only part that knows about the ViewModel and the stores.
 *
 * Kept separate from [CronJobsScreen] so the screen can be rendered from state
 * alone — that is what makes it screenshot-testable and previewable.
 */
@Composable
fun CronJobsRoute(
    modifier: Modifier = Modifier,
    onOpenDrawer: (() -> Unit)? = null,
    viewModel: CronJobsViewModel = viewModel { CronJobsViewModel() },
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.loadCronJobs()
    }

    ToastEffect(toastMessage = state.toastMessage, onClearToast = viewModel::clearToast)

    CronJobsScreen(
        state = state,
        modifier = modifier,
        onOpenDrawer = onOpenDrawer,
        onRefresh = { viewModel.loadCronJobs() },
        onRetry = { viewModel.loadCronJobs() },
        onAddJob = viewModel::openNewJobDialog,
        onEditJob = viewModel::openEditJobDialog,
        onToggleEnabled = { job, enabled ->
            if (enabled) {
                viewModel.resumeCronJob(job.id)
            } else {
                viewModel.pauseCronJob(job.id)
            }
        },
        onRunJob = viewModel::triggerCronJob,
        onRequestDelete = viewModel::requestDeleteJob,
        onConfirmDelete = viewModel::confirmDeleteJob,
        onDismissDelete = viewModel::dismissDeleteDialog,
        onEditorFieldChange = { name, value -> viewModel.updateEditorField(name, value) },
        onEditorToggleNoAgent = viewModel::toggleNoAgent,
        onEditorToggleRunContinuity = viewModel::toggleRunContinuity,
        onEditorSetMonitorMode = viewModel::setMonitorMode,
        onEditorSave = viewModel::saveEditor,
        onEditorDismiss = viewModel::closeEditor,
        onEditorClearToast = viewModel::clearEditorToast,
    )
}

/**
 * Screen: a pure function of [state] and its callbacks. No ViewModel, no stores.
 *
 * The only piece of local UI state it owns is the run-details sheet selection,
 * which is a view concern rather than a model one.
 */
@Composable
fun CronJobsScreen(
    state: CronJobsUiState,
    onRefresh: () -> Unit,
    onRetry: () -> Unit,
    onAddJob: () -> Unit,
    onEditJob: (String) -> Unit,
    onToggleEnabled: (CronJob, Boolean) -> Unit,
    onRunJob: (String) -> Unit,
    onRequestDelete: (CronJob) -> Unit,
    onConfirmDelete: () -> Unit,
    onDismissDelete: () -> Unit,
    onEditorFieldChange: (String, String) -> Unit,
    onEditorToggleNoAgent: () -> Unit,
    onEditorToggleRunContinuity: () -> Unit,
    onEditorSetMonitorMode: (String) -> Unit,
    onEditorSave: () -> Unit,
    onEditorDismiss: () -> Unit,
    onEditorClearToast: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenDrawer: (() -> Unit)? = null,
) {
    var selectedJob by remember { mutableStateOf<CronJob?>(null) }

    HermesScaffold(
        modifier = modifier,
        title = { Text(stringResource(Res.string.screen_cron)) },
        navigationIcon = onOpenDrawer?.let { NavIcon.Menu(it) },
        isRefreshing = state.isLoading,
        onRefresh = onRefresh,
        actions = {
            IconButton(onClick = onAddJob, modifier = Modifier.size(40.dp)) {
                HermesSymbol(
                    icon = HermesIcon.Add,
                    contentDescription = stringResource(Res.string.cron_action_add),
                )
            }
        },
    ) { insets ->
        when {
            state.isLoading && state.jobs.isEmpty() -> {
                SkeletonListState(modifier = Modifier.padding(top = insets.top))
            }

            state.errorMessage != null -> {
                ErrorState(
                    message = state.errorMessage ?: "Unknown error",
                    onRetry = onRetry,
                    modifier = Modifier.padding(top = insets.top),
                )
            }

            state.jobs.isEmpty() -> {
                EmptyState(
                    icon = HermesIcon.Schedule,
                    title = stringResource(Res.string.cron_empty_title),
                    subtitle = stringResource(Res.string.cron_empty_desc),
                    actionLabel = stringResource(Res.string.empty_action_create_job),
                    onAction = onAddJob,
                    modifier = Modifier.padding(top = insets.top),
                )
            }

            else -> {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = listContentPadding(insets),
                    verticalArrangement = listItemSpacing,
                ) {
                    items(state.jobs, key = { it.id }) { job ->
                        CronJobRow(
                            job = job,
                            onClick = { selectedJob = job },
                            onEdit = { onEditJob(job.id) },
                            onToggleEnabled = { enabled -> onToggleEnabled(job, enabled) },
                            onRun = { onRunJob(job.id) },
                            onDelete = { onRequestDelete(job) },
                        )
                    }
                }
            }
        }
    }

    // ── Run Details Dialog ──
    selectedJob?.let { job ->
        AlertDialog(
            onDismissRequest = { selectedJob = null },
            title = { Text(job.name, style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    RunDetailRow(
                        "Status",
                        when (job.lastRunStatus) {
                            "blocked_config" -> stringResource(Res.string.cron_status_blocked_config)
                            "no_change" -> stringResource(Res.string.cron_status_no_change)
                            else -> job.lastRunStatus.ifEmpty { "unknown" }
                        },
                    )
                    job.last_run_at?.let { if (it.isNotBlank()) RunDetailRow("Last run", it) }
                    RunDetailRow("Schedule", CronExpressionFormatter.cronToHumanReadable(job.scheduleText))
                    val lastError = job.last_error
                    if (lastError != null && lastError.isNotBlank()) {
                        RunDetailRow("Error", lastError)
                    }
                    job.last_fire_error?.let { fireError ->
                        val detail = fireError.detail?.takeIf { it.isNotBlank() }
                        val at = fireError.at?.takeIf { it.isNotBlank() }
                        if (detail != null || at != null) {
                            RunDetailRow(
                                stringResource(Res.string.cron_detail_dispatch_error),
                                listOfNotNull(detail, at?.let { "($it)" }).joinToString(" "),
                            )
                        }
                    }
                    job.script?.let { if (it.isNotBlank()) RunDetailRow("Script", it) }
                    job.monitorSource?.let { if (it.isNotBlank()) RunDetailRow("Monitor", it) }
                }
            },
            confirmButton = {
                TextButton(onClick = { selectedJob = null }) { Text("Close") }
            },
        )
    }

    // ── Editor Dialog ──
    if (state.editorState.isOpen) {
        CronJobEditorDialog(
            state = state.editorState,
            onFieldChange = onEditorFieldChange,
            onToggleNoAgent = onEditorToggleNoAgent,
            onToggleRunContinuity = onEditorToggleRunContinuity,
            onSetMonitorMode = onEditorSetMonitorMode,
            onSave = onEditorSave,
            onDismiss = onEditorDismiss,
            onClearToast = onEditorClearToast,
        )
    }

    state.deleteTarget?.let { job ->
        AlertDialog(
            onDismissRequest = onDismissDelete,
            title = { Text(stringResource(Res.string.cron_delete_title)) },
            text = { Text(stringResource(Res.string.cron_delete_message, job.name)) },
            confirmButton = {
                TextButton(onClick = onConfirmDelete) {
                    Text(stringResource(Res.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissDelete) {
                    Text(stringResource(Res.string.action_cancel))
                }
            },
        )
    }
}

/**
 * One job, one row. The enable switch is the row's trailing control; edit,
 * run-now and delete stay as explicit actions inside the row.
 */
@Composable
private fun CronJobRow(
    job: CronJob,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onRun: () -> Unit,
    onDelete: () -> Unit,
) {
    val isActive = job.state == "active"
    HermesListItem(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
        leading = {
            Box(
                modifier =
                    Modifier
                        .size(40.dp)
                        .background(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(Radius.medium),
                        ),
                contentAlignment = Alignment.Center,
            ) {
                HermesSymbol(
                    icon = HermesIcon.Schedule,
                    contentDescription = null,
                    size = 22.dp,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        },
        headline = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                Text(
                    text = job.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                StatusBadge(
                    text =
                        if (isActive) {
                            stringResource(Res.string.cron_status_active)
                        } else {
                            stringResource(Res.string.cron_status_paused)
                        },
                    status =
                        if (isActive) {
                            StatusBadgeType.SUCCESS
                        } else {
                            StatusBadgeType.NEUTRAL
                        },
                )
            }
        },
        supporting = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                Text(
                    text =
                        "${CronExpressionFormatter.cronToHumanReadable(job.scheduleText)} (${job.scheduleText})",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = lastRunLabel(job),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                )
                if (job.hasSecondaryBadges()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                    ) {
                        when (job.lastRunStatus) {
                            "blocked_config" ->
                                StatusBadge(
                                    text = stringResource(Res.string.cron_status_blocked_config),
                                    status = StatusBadgeType.ERROR,
                                )
                            "no_change" ->
                                StatusBadge(
                                    text = stringResource(Res.string.cron_status_no_change),
                                    status = StatusBadgeType.INFO,
                                )
                        }
                        if (job.context_from?.contains("self") == true) {
                            StatusBadge(
                                text = stringResource(Res.string.cron_badge_continuity),
                                status = StatusBadgeType.INFO,
                            )
                        }
                        if (job.last_fire_error.hasContent()) {
                            StatusBadge(
                                text = stringResource(Res.string.cron_badge_dispatch_error),
                                status = StatusBadgeType.ERROR,
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    IconButton(onClick = onEdit, modifier = Modifier.size(40.dp)) {
                        HermesSymbol(
                            icon = HermesIcon.Edit,
                            contentDescription = stringResource(Res.string.cron_action_edit),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = onRun, modifier = Modifier.size(40.dp)) {
                        HermesSymbol(
                            icon = HermesIcon.Refresh,
                            contentDescription = stringResource(Res.string.cron_action_run),
                            tint = MaterialTheme.colorScheme.secondary,
                        )
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.size(40.dp)) {
                        HermesSymbol(
                            icon = HermesIcon.Delete,
                            contentDescription = stringResource(Res.string.action_delete),
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        },
        trailing = {
            Switch(
                checked = isActive,
                onCheckedChange = onToggleEnabled,
            )
        },
    )
}

private fun lastRunLabel(job: CronJob): String {
    val last = job.last_run_at
    return if (last.isNullOrBlank()) {
        "Last run: never"
    } else {
        "Last run: ${formatIsoTimestamp(last)}"
    }
}

@Composable
fun CronJobEditorDialog(
    state: CronJobEditorState,
    onFieldChange: (String, String) -> Unit,
    onToggleNoAgent: () -> Unit,
    onToggleRunContinuity: () -> Unit,
    onSetMonitorMode: (String) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
    onClearToast: () -> Unit,
) {
    var showDiscardConfirm by remember { mutableStateOf(false) }
    val hasChanges =
        state.name.isNotEmpty() || state.schedule.isNotEmpty() ||
            state.prompt.isNotEmpty() || state.skills.isNotEmpty() ||
            state.monitorMode != "off" || state.monitor_script.isNotEmpty() || state.monitor_url.isNotEmpty()

    ToastEffect(toastMessage = state.toastMessage, onClearToast = onClearToast)

    Dialog(
        onDismissRequest = {
            if (hasChanges && !state.isNew) {
                showDiscardConfirm = true
            } else {
                onDismiss()
            }
        },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Card(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(Spacing.md),
            colors =
                CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
        ) {
            HermesScaffold(
                title = {
                    Text(
                        if (state.isNew) {
                            stringResource(Res.string.cron_edit_title_new)
                        } else {
                            stringResource(Res.string.cron_edit_title)
                        },
                    )
                },
                navigationIcon =
                    NavIcon.Back(
                        onBack = {
                            if (hasChanges && !state.isNew) {
                                showDiscardConfirm = true
                            } else {
                                onDismiss()
                            }
                        },
                    ),
                actions = {
                    if (!state.isLoading) {
                        IconButton(
                            onClick = onSave,
                            enabled = !state.isSaving,
                        ) {
                            if (state.isSaving) {
                                CircularProgressIndicator(
                                    modifier = Modifier.fillMaxSize(0.6f),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            } else {
                                Text(
                                    text = stringResource(Res.string.cron_edit_action_save),
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                },
            ) { insets ->
                if (state.isLoading) {
                    LoadingState(modifier = Modifier.padding(top = insets.top))
                } else {
                    Column(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(
                                    start = Spacing.md,
                                    end = Spacing.md,
                                    top = insets.top + Spacing.md,
                                    bottom = Spacing.md,
                                ),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        // Name
                        OutlinedTextField(
                            value = state.name,
                            onValueChange = { onFieldChange("name", it) },
                            label = { Text(stringResource(Res.string.cron_edit_field_name)) },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                        )

                        // Schedule (required)
                        OutlinedTextField(
                            value = state.schedule,
                            onValueChange = { onFieldChange("schedule", it) },
                            label = { Text(stringResource(Res.string.cron_edit_field_schedule)) },
                            placeholder = { Text(stringResource(Res.string.cron_edit_hint_schedule)) },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                        )

                        // Prompt
                        OutlinedTextField(
                            value = state.prompt,
                            onValueChange = { onFieldChange("prompt", it) },
                            label = { Text(stringResource(Res.string.cron_edit_field_prompt)) },
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 120.dp),
                            textStyle =
                                MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = LocalPylonType.current.mono,
                                ),
                        )

                        // Delivery
                        OutlinedTextField(
                            value = state.deliver,
                            onValueChange = { onFieldChange("deliver", it) },
                            label = { Text(stringResource(Res.string.cron_edit_field_deliver)) },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            supportingText = {
                                Text(
                                    stringResource(Res.string.cron_edit_hint_deliver),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                )
                            },
                        )

                        // Skills
                        OutlinedTextField(
                            value = state.skills,
                            onValueChange = { onFieldChange("skills", it) },
                            label = { Text(stringResource(Res.string.cron_edit_field_skills)) },
                            placeholder = { Text(stringResource(Res.string.cron_edit_hint_skills)) },
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 100.dp),
                            textStyle = MaterialTheme.typography.bodySmall,
                        )

                        // Model
                        OutlinedTextField(
                            value = state.model,
                            onValueChange = { onFieldChange("model", it) },
                            label = { Text(stringResource(Res.string.cron_edit_field_model)) },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                        )

                        // Provider
                        OutlinedTextField(
                            value = state.provider,
                            onValueChange = { onFieldChange("provider", it) },
                            label = { Text(stringResource(Res.string.cron_edit_field_provider)) },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                        )

                        // Base URL
                        OutlinedTextField(
                            value = state.base_url,
                            onValueChange = { onFieldChange("base_url", it) },
                            label = { Text(stringResource(Res.string.cron_edit_field_base_url)) },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                        )

                        // Script path
                        OutlinedTextField(
                            value = state.script,
                            onValueChange = { onFieldChange("script", it) },
                            label = { Text(stringResource(Res.string.cron_edit_field_script)) },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                        )

                        // Work directory
                        OutlinedTextField(
                            value = state.workdir,
                            onValueChange = { onFieldChange("workdir", it) },
                            label = { Text(stringResource(Res.string.cron_edit_field_workdir)) },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                        )

                        // No Agent toggle
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = state.no_agent,
                                onCheckedChange = { onToggleNoAgent() },
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(Res.string.cron_edit_field_no_agent),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = state.runContinuity,
                                onCheckedChange = { onToggleRunContinuity() },
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(Res.string.cron_edit_field_run_continuity),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Text(
                                    text = stringResource(Res.string.cron_edit_hint_run_continuity),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        MonitorModeSection(
                            monitorMode = state.monitorMode,
                            monitorScript = state.monitor_script,
                            monitorUrl = state.monitor_url,
                            enabled = !state.no_agent,
                            onFieldChange = onFieldChange,
                            onSetMonitorMode = onSetMonitorMode,
                        )

                        Spacer(modifier = Modifier.height(16.dp))
                    }
                }
            }
        }
    }

    if (showDiscardConfirm) {
        AlertDialog(
            onDismissRequest = { showDiscardConfirm = false },
            title = { Text(stringResource(Res.string.cron_discard_title)) },
            text = { Text(stringResource(Res.string.cron_discard_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDiscardConfirm = false
                        onDismiss()
                    },
                ) {
                    Text(stringResource(Res.string.action_discard))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardConfirm = false }) {
                    Text(stringResource(Res.string.action_cancel))
                }
            },
        )
    }
}

private fun CronJob.hasSecondaryBadges(): Boolean =
    lastRunStatus == "blocked_config" ||
        lastRunStatus == "no_change" ||
        context_from?.contains("self") == true ||
        last_fire_error.hasContent()

private fun com.m57.hermescontrol.data.model.CronJobFireError?.hasContent(): Boolean =
    !this?.detail.isNullOrBlank() || !this?.at.isNullOrBlank()

@Composable
private fun MonitorModeSection(
    monitorMode: String,
    monitorScript: String,
    monitorUrl: String,
    enabled: Boolean,
    onFieldChange: (String, String) -> Unit,
    onSetMonitorMode: (String) -> Unit,
) {
    val spacing = LocalSpacing.current
    val off = stringResource(Res.string.cron_edit_monitor_off)
    val script = stringResource(Res.string.cron_edit_monitor_script)
    val url = stringResource(Res.string.cron_edit_monitor_url)
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        ExposedDropdownField(
            label = stringResource(Res.string.cron_edit_monitor_mode),
            options = listOf(off, script, url),
            selectedValue =
                when (monitorMode) {
                    "script" -> script
                    "url" -> url
                    else -> off
                },
            onOptionSelected = { selected ->
                onSetMonitorMode(
                    when (selected) {
                        script -> "script"
                        url -> "url"
                        else -> "off"
                    },
                )
            },
            enabled = enabled,
        )
        when (monitorMode) {
            "script" ->
                OutlinedTextField(
                    value = monitorScript,
                    onValueChange = { onFieldChange("monitor_script", it) },
                    label = { Text(stringResource(Res.string.cron_edit_monitor_script_field)) },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = enabled,
                    singleLine = true,
                )
            "url" ->
                OutlinedTextField(
                    value = monitorUrl,
                    onValueChange = { onFieldChange("monitor_url", it) },
                    label = { Text(stringResource(Res.string.cron_edit_monitor_url_field)) },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = enabled,
                    singleLine = true,
                )
        }
        Text(
            text = stringResource(Res.string.cron_edit_monitor_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun RunDetailRow(
    label: String,
    value: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.35f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(0.65f),
        )
    }
}
