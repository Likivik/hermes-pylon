package com.m57.hermescontrol.ui.chat.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.m57.hermescontrol.theme.LocalPylonType
import com.m57.hermescontrol.ui.chat.CheckpointUi
import com.m57.hermescontrol.ui.chat.CheckpointsListState
import com.m57.hermescontrol.ui.chat.CheckpointsSheetUi
import com.m57.hermescontrol.ui.chat.RestoreResultUi
import com.m57.hermescontrol.ui.common.PylonDialog
import com.m57.hermescontrol.ui.icons.HermesIcon
import com.m57.hermescontrol.ui.icons.HermesSymbol

/**
 * Rollback checkpoints: list, per-checkpoint diff, and restore with confirmation.
 *
 * A restore that "succeeded" while skipping or failing deletes is never rendered as a clean
 * success: each non-empty warning list gets its own warning row.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CheckpointsSheet(
    sheet: CheckpointsSheetUi,
    onDismiss: () -> Unit,
    onDiff: (String) -> Unit,
    onRestore: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var confirmRestore by remember { mutableStateOf<CheckpointUi?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = modifier.testTag("checkpoints_sheet"),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 640.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Checkpoints",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                IconButton(onClick = onDismiss, modifier = Modifier.testTag("checkpoints_sheet_close")) {
                    HermesSymbol(icon = HermesIcon.Close, contentDescription = "Close")
                }
            }

            when (val list = sheet.list) {
                CheckpointsListState.Loading -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text("Loading checkpoints…", style = MaterialTheme.typography.bodyMedium)
                    }
                }

                CheckpointsListState.Disabled -> {
                    Text(
                        text = "Checkpoints are disabled on this gateway",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("checkpoints_disabled_row"),
                    )
                }

                CheckpointsListState.Empty -> {
                    Text(
                        text = "No checkpoints yet",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("checkpoints_empty_row"),
                    )
                }

                is CheckpointsListState.Failed -> {
                    Text(
                        text = list.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("checkpoints_error"),
                    )
                }

                is CheckpointsListState.Loaded -> {
                    list.undoHint?.let { hint ->
                        Text(
                            text = hint,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    list.checkpoints.forEach { checkpoint ->
                        CheckpointRow(
                            checkpoint = checkpoint,
                            restoring = sheet.restoringHash == checkpoint.hash,
                            actionsEnabled = sheet.restoringHash == null,
                            onDiff = { onDiff(checkpoint.hash) },
                            onRestore = { confirmRestore = checkpoint },
                        )
                    }
                }
            }

            sheet.diff?.let { diff ->
                Text(
                    text = "Diff · ${diff.hash.take(7)}",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                when {
                    diff.loading -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text("Loading diff…", style = MaterialTheme.typography.bodySmall)
                        }
                    }

                    diff.error != null -> {
                        Text(
                            text = diff.error ?: "",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.testTag("checkpoint_diff_error"),
                        )
                    }

                    else -> {
                        if (diff.stat.isNotBlank()) {
                            Text(
                                text = diff.stat,
                                style =
                                    MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = LocalPylonType.current.mono,
                                    ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        DiffViewCard(diffText = diff.diffText, filePath = diff.hash.take(7))
                    }
                }
            }

            sheet.restoreResult?.let { RestoreResultSection(it) }
        }
    }

    confirmRestore?.let { checkpoint ->
        PylonDialog(
            title = "Restore checkpoint?",
            confirmLabel = "Restore",
            destructive = true,
            onConfirm = {
                confirmRestore = null
                onRestore(checkpoint.hash)
            },
            onDismissRequest = { confirmRestore = null },
        ) {
            Text(
                "Restore all files to \"${checkpoint.message.ifBlank { checkpoint.shortHash }}\"? " +
                    "Uncommitted changes may be overwritten.",
            )
        }
    }
}

@Composable
private fun CheckpointRow(
    checkpoint: CheckpointUi,
    restoring: Boolean,
    actionsEnabled: Boolean,
    onDiff: () -> Unit,
    onRestore: () -> Unit,
) {
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .testTag("checkpoint_row_${checkpoint.shortHash}"),
    ) {
        Text(
            text = checkpoint.message.ifBlank { checkpoint.shortHash },
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = checkpoint.shortHash,
                style =
                    MaterialTheme.typography.labelSmall.copy(
                        fontFamily = LocalPylonType.current.mono,
                    ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (checkpoint.timestamp.isNotBlank()) {
                Spacer(Modifier.width(8.dp))
                Text(
                    text = checkpoint.timestamp,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
            } else {
                Spacer(Modifier.weight(1f))
            }
            TextButton(
                onClick = onDiff,
                enabled = actionsEnabled,
                modifier = Modifier.testTag("checkpoint_diff_${checkpoint.shortHash}"),
            ) {
                Text("Diff")
            }
            TextButton(
                onClick = onRestore,
                enabled = actionsEnabled,
                modifier = Modifier.testTag("checkpoint_restore_${checkpoint.shortHash}"),
            ) {
                if (restoring) {
                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                } else {
                    Text("Restore")
                }
            }
        }
    }
}

@Composable
private fun RestoreResultSection(result: RestoreResultUi) {
    Text(
        text = "Restored files (${result.restoredFiles.size})",
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.testTag("restore_result_summary"),
    )
    result.restoredFiles.forEach { file ->
        Text(
            text = file,
            style =
                MaterialTheme.typography.labelSmall.copy(
                    fontFamily = LocalPylonType.current.mono,
                ),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    result.warnings.forEach { warning ->
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .testTag("restore_warning"),
        ) {
            Text(
                text = "${warning.label} (${warning.files.size})",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.error,
            )
            warning.files.forEach { file ->
                Text(
                    text = file,
                    style =
                        MaterialTheme.typography.labelSmall.copy(
                            fontFamily = LocalPylonType.current.mono,
                        ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
