package com.m57.hermescontrol.ui.chat.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.m57.hermescontrol.data.ws.rpc.generated.SubagentSnapshot
import com.m57.hermescontrol.generated.resources.Res
import com.m57.hermescontrol.generated.resources.subagent_status_cancelled
import com.m57.hermescontrol.generated.resources.subagent_status_completed
import com.m57.hermescontrol.generated.resources.subagent_status_failed
import com.m57.hermescontrol.generated.resources.subagent_status_pending
import com.m57.hermescontrol.generated.resources.subagent_status_running
import com.m57.hermescontrol.theme.LocalHermesStatusColors
import com.m57.hermescontrol.theme.LocalPylonType
import com.m57.hermescontrol.theme.Spacing
import com.m57.hermescontrol.ui.chat.SubagentIndicator
import com.m57.hermescontrol.ui.chat.TodoItem
import com.m57.hermescontrol.ui.icons.HermesIcon
import com.m57.hermescontrol.ui.icons.HermesSymbol
import org.jetbrains.compose.resources.stringResource

/**
 * Inspection sheet displaying active & completed subagent tasks and agent todos.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubagentInspectionSheet(
    indicators: List<SubagentIndicator> = emptyList(),
    todos: List<TodoItem> = emptyList(),
    roster: Map<String, SubagentSnapshot> = emptyMap(),
    onSteer: (subagentId: String, text: String) -> Unit = { _, _ -> },
    onInterrupt: (subagentId: String) -> Unit = {},
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val todoRows = remember(todos) { buildTodoHierarchy(todos) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = modifier.testTag("subagent_inspection_sheet"),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.md)
                    .padding(bottom = 24.dp),
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    HermesSymbol(
                        icon = HermesIcon.FormatListBulleted,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        size = 20.dp,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Task & Plan Inspection",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                IconButton(onClick = onDismiss) {
                    HermesSymbol(
                        icon = HermesIcon.Close,
                        contentDescription = "Close",
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (indicators.isEmpty() && todos.isEmpty()) {
                Text(
                    text = "No active tasks or plan items.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 16.dp),
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (todos.isNotEmpty()) {
                        item(key = "todos_header") {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(vertical = Spacing.xs),
                            ) {
                                HermesSymbol(
                                    icon = HermesIcon.FormatListBulleted,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    size = 16.dp,
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "AGENT PLAN",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                        itemsIndexed(
                            items = todoRows,
                            key = { _, row -> row.key },
                        ) { _, row ->
                            TodoInspectionCard(todo = row.todo, depth = row.depth)
                        }
                    }

                    if (indicators.isNotEmpty()) {
                        if (todos.isNotEmpty()) {
                            item(key = "subagents_header") {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(top = Spacing.sm, bottom = Spacing.xs),
                                ) {
                                    HermesSymbol(
                                        icon = HermesIcon.Groups,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        size = 16.dp,
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "SUBAGENTS",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                        }
                        itemsIndexed(
                            items = indicators,
                            key = { index, indicator ->
                                "subagent-${indicator.subagentId ?: indicator.goal ?: "${indicator.type}_$index"}"
                            },
                        ) { _, indicator ->
                            Column {
                                InspectionItemCard(indicator = indicator)
                                indicator.subagentId?.let { id ->
                                    SubagentControlCard(
                                        subagentId = id,
                                        acceptingSteer = roster[id]?.acceptingSteer == true,
                                        onSteer = onSteer,
                                        onInterrupt = onInterrupt,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TodoInspectionCard(
    todo: TodoItem,
    depth: Int = 0,
) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(start = (depth.coerceIn(0, MAX_TODO_DEPTH) * 12).dp),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val statusColors = LocalHermesStatusColors.current
            val (statusIcon, statusTint, statusDescription) =
                when {
                    todo.isCompleted ->
                        Triple(
                            HermesIcon.CheckCircle,
                            statusColors.success,
                            Res.string.subagent_status_completed,
                        )
                    todo.isInProgress ->
                        Triple(
                            HermesIcon.Autorenew,
                            MaterialTheme.colorScheme.primary,
                            Res.string.subagent_status_running,
                        )
                    todo.isCancelled ->
                        Triple(
                            HermesIcon.Cancel,
                            statusColors.warning,
                            Res.string.subagent_status_cancelled,
                        )
                    else ->
                        Triple(
                            HermesIcon.RadioButtonUnchecked,
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(
                                alpha = 0.5f,
                            ),
                            Res.string.subagent_status_pending,
                        )
                }
            HermesSymbol(
                icon = statusIcon,
                contentDescription = stringResource(statusDescription),
                tint = statusTint,
                size = 18.dp,
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = todo.content,
                style =
                    MaterialTheme.typography.bodyMedium.copy(
                        textDecoration = if (todo.isCompleted) TextDecoration.LineThrough else TextDecoration.None,
                    ),
                fontWeight = if (todo.isInProgress) FontWeight.SemiBold else FontWeight.Normal,
                color =
                    if (todo.isCompleted) {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
fun InspectionItemCard(indicator: SubagentIndicator) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val statusColors = LocalHermesStatusColors.current
                val (statusIcon, statusTint, statusDescription) =
                    when {
                        indicator.isComplete ->
                            Triple(
                                HermesIcon.CheckCircle,
                                statusColors.success,
                                Res.string.subagent_status_completed,
                            )
                        indicator.isFailed ->
                            Triple(
                                HermesIcon.Cancel,
                                statusColors.error,
                                Res.string.subagent_status_failed,
                            )
                        else ->
                            Triple(
                                HermesIcon.Autorenew,
                                MaterialTheme.colorScheme.primary,
                                Res.string.subagent_status_running,
                            )
                    }
                HermesSymbol(
                    icon = statusIcon,
                    contentDescription = stringResource(statusDescription),
                    tint = statusTint,
                    size = 18.dp,
                )
                Spacer(modifier = Modifier.width(8.dp))

                val taskIndexStr = indicator.taskIndex?.let { "#$it " } ?: ""
                Text(
                    text = "$taskIndexStr${indicator.goal ?: "Subagent Task"}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
            }

            if (!indicator.summary.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Summary: ${indicator.summary}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (indicator.logs.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.small)
                            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                            .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = "LIVE TRANSCRIPT",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.outline,
                    )
                    indicator.logs.forEach { logLine ->
                        Text(
                            text = "› ${logLine.text}",
                            style =
                                LocalPylonType.current.codeDense,
                            color =
                                if (logLine.isError) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                        )
                    }
                }
            }
        }
    }
}

/**
 * Steer + interrupt controls for one live subagent.
 *
 * The steer field is enabled only while the gateway roster reports
 * `accepting_steer`; interrupt always asks for confirmation because it stops
 * the subagent (partial work is kept server-side).
 */
@Composable
private fun SubagentControlCard(
    subagentId: String,
    acceptingSteer: Boolean,
    onSteer: (subagentId: String, text: String) -> Unit,
    onInterrupt: (subagentId: String) -> Unit,
) {
    var steerText by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("") }
    var confirmInterrupt by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            androidx.compose.material3.OutlinedTextField(
                value = steerText,
                onValueChange = { steerText = it },
                modifier = Modifier.weight(1f).testTag("subagent_steer_input"),
                enabled = acceptingSteer,
                singleLine = true,
                placeholder = {
                    Text(
                        if (acceptingSteer) "Steer this subagent…" else "Not accepting input right now",
                        style = MaterialTheme.typography.bodySmall,
                    )
                },
            )
            IconButton(
                onClick = {
                    onSteer(subagentId, steerText)
                    steerText = ""
                },
                enabled = acceptingSteer && steerText.isNotBlank(),
                modifier = Modifier.testTag("subagent_steer_send"),
            ) {
                HermesSymbol(icon = HermesIcon.Send, contentDescription = "Steer")
            }
            IconButton(
                onClick = { confirmInterrupt = true },
                modifier = Modifier.testTag("subagent_interrupt"),
            ) {
                HermesSymbol(icon = HermesIcon.Stop, contentDescription = "Interrupt subagent")
            }
        }
    }

    if (confirmInterrupt) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmInterrupt = false },
            title = { Text("Stop this subagent?") },
            text = { Text("Its partial work is kept.") },
            confirmButton = {
                androidx.compose.material3.TextButton(
                    onClick = {
                        confirmInterrupt = false
                        onInterrupt(subagentId)
                    },
                ) {
                    Text("Stop")
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { confirmInterrupt = false }) {
                    Text("Cancel")
                }
            },
        )
    }
}
