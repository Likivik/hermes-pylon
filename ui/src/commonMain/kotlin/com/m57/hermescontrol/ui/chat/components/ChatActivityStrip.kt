package com.m57.hermescontrol.ui.chat.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.m57.hermescontrol.data.config.ChatPrefs
import com.m57.hermescontrol.generated.resources.Res
import com.m57.hermescontrol.generated.resources.chat_activity_changes
import com.m57.hermescontrol.generated.resources.chat_activity_collapse
import com.m57.hermescontrol.generated.resources.chat_activity_done_steps
import com.m57.hermescontrol.generated.resources.chat_activity_edited
import com.m57.hermescontrol.generated.resources.chat_activity_editing
import com.m57.hermescontrol.generated.resources.chat_activity_editing_files
import com.m57.hermescontrol.generated.resources.chat_activity_expand
import com.m57.hermescontrol.generated.resources.chat_activity_file_changed
import com.m57.hermescontrol.generated.resources.chat_activity_file_created
import com.m57.hermescontrol.generated.resources.chat_activity_file_deleted
import com.m57.hermescontrol.generated.resources.chat_activity_file_modified
import com.m57.hermescontrol.generated.resources.chat_activity_file_renamed
import com.m57.hermescontrol.generated.resources.chat_activity_file_unknown
import com.m57.hermescontrol.generated.resources.chat_activity_file_written
import com.m57.hermescontrol.generated.resources.chat_activity_files_changed
import com.m57.hermescontrol.generated.resources.chat_activity_reasoning
import com.m57.hermescontrol.generated.resources.chat_activity_running_command
import com.m57.hermescontrol.generated.resources.chat_activity_running_tools
import com.m57.hermescontrol.generated.resources.chat_activity_thinking
import com.m57.hermescontrol.generated.resources.chat_activity_tool_failed
import com.m57.hermescontrol.generated.resources.chat_activity_with_duration
import com.m57.hermescontrol.generated.resources.chat_activity_worked_for
import com.m57.hermescontrol.generated.resources.chat_activity_writing
import com.m57.hermescontrol.theme.LocalHermesStatusColors
import com.m57.hermescontrol.theme.LocalPylonType
import com.m57.hermescontrol.theme.Spacing
import com.m57.hermescontrol.ui.chat.ActivityPhase
import com.m57.hermescontrol.ui.chat.ActivityStep
import com.m57.hermescontrol.ui.chat.FileChange
import com.m57.hermescontrol.ui.chat.FileChangeKind
import com.m57.hermescontrol.ui.chat.MarkdownText
import com.m57.hermescontrol.ui.chat.ToolStatus
import com.m57.hermescontrol.ui.chat.TurnActivity
import com.m57.hermescontrol.ui.chat.activityPresentationFor
import com.m57.hermescontrol.ui.chat.parseToolOutput
import com.m57.hermescontrol.ui.common.formatDuration
import com.m57.hermescontrol.ui.icons.HermesIcon
import com.m57.hermescontrol.ui.icons.HermesSymbol
import com.m57.hermescontrol.util.nowMillis
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource

/**
 * One compact, updating activity strip per assistant turn.
 *
 * It replaces the old per-tool bubbles, reasoning card and typing dots. The strip is a single
 * disclosure: while work is live it shows one line plus the current progress; when complete it folds
 * to a summary and expands on tap to show reasoning and detailed tool output.
 */
@Composable
fun ChatActivityStrip(
    activity: TurnActivity,
    prefs: ChatPrefs,
    modifier: Modifier = Modifier,
) {
    val policy = activityPresentationFor(activity, prefs)
    if (activity.phase == ActivityPhase.DONE && !policy.showSummary) return
    val completedChanges = activity.changes.filter { it.status == ToolStatus.COMPLETED }
    val runningChanges = activity.changes.filter { it.status == ToolStatus.RUNNING }
    val editingOnly = runningChanges.isNotEmpty() && runningChanges.size == activity.runningCount

    var now by remember(activity.key) { mutableLongStateOf(nowMillis()) }
    LaunchedEffect(activity.key, activity.phase) {
        while (activity.phase != ActivityPhase.DONE) {
            now = nowMillis()
            delay(1_000)
        }
    }

    val showChanges = policy.showChanges && completedChanges.isNotEmpty()
    val hasDetails =
        showChanges ||
            (policy.showReasoning && activity.reasoningText.isNotBlank()) ||
            (policy.showTools && activity.steps.isNotEmpty())
    var userExpanded by remember(activity.key) { mutableStateOf<Boolean?>(null) }
    val expanded = userExpanded ?: policy.defaultExpanded

    val end = activity.completedAt ?: now
    val showDuration = activity.turnStart > 0L && end > activity.turnStart
    val duration = if (showDuration) formatDuration(end - activity.turnStart) else null
    val headline =
        when (activity.phase) {
            ActivityPhase.THINKING -> stringResource(Res.string.chat_activity_thinking)
            ActivityPhase.TOOL_RUNNING ->
                when {
                    editingOnly && runningChanges.size > 1 ->
                        stringResource(Res.string.chat_activity_editing_files, runningChanges.size)
                    editingOnly -> stringResource(Res.string.chat_activity_editing)
                    activity.runningCount > 1 ->
                        stringResource(Res.string.chat_activity_running_tools, activity.runningCount)
                    else -> stringResource(Res.string.chat_activity_running_command)
                }
            ActivityPhase.STREAMING_ANSWER -> stringResource(Res.string.chat_activity_writing)
            ActivityPhase.DONE ->
                when {
                    activity.hasFailure ->
                        stringResource(Res.string.chat_activity_tool_failed, activity.stepCount)
                    duration != null ->
                        stringResource(Res.string.chat_activity_worked_for, duration, activity.stepCount)
                    else -> stringResource(Res.string.chat_activity_done_steps, activity.stepCount)
                }
        }
    val liveHeadline =
        if (duration != null && activity.phase != ActivityPhase.DONE) {
            stringResource(Res.string.chat_activity_with_duration, headline, duration)
        } else {
            headline
        }
    val liveProgress =
        when {
            activity.phase != ActivityPhase.TOOL_RUNNING -> null
            editingOnly -> runningChanges.firstOrNull()?.path
            else ->
                activity.steps.lastOrNull { it.status == ToolStatus.RUNNING }?.progressPreview
                    ?: activity.toolName
        }
    val changeCount = completedChanges.size
    val changeSummary =
        if (activity.phase == ActivityPhase.DONE && changeCount > 0) {
            if (changeCount == 1) {
                stringResource(Res.string.chat_activity_file_changed, changeCount)
            } else {
                stringResource(Res.string.chat_activity_files_changed, changeCount)
            }
        } else {
            null
        }
    val headlineColor =
        when {
            activity.hasFailure -> LocalHermesStatusColors.current.error
            activity.phase == ActivityPhase.DONE -> MaterialTheme.colorScheme.onSurfaceVariant
            else -> MaterialTheme.colorScheme.onSurface
        }

    Surface(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.sm, vertical = Spacing.xs)
                .then(
                    if (hasDetails) {
                        Modifier.clickable(role = Role.Button) { userExpanded = !expanded }
                    } else {
                        Modifier
                    },
                )
                .testTag("chat_activity_strip"),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .animateContentSize()
                    .padding(horizontal = Spacing.compact, vertical = Spacing.sm),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                if (activity.phase != ActivityPhase.DONE) {
                    if (activity.phase == ActivityPhase.TOOL_RUNNING) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Box(
                            modifier =
                                Modifier
                                    .size(6.dp)
                                    .background(LocalHermesStatusColors.current.info, CircleShape),
                        )
                    }
                }
                Text(
                    text = liveHeadline,
                    style = MaterialTheme.typography.labelMedium,
                    color = headlineColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).testTag("chat_activity_headline"),
                )
                if (hasDetails) {
                    HermesSymbol(
                        icon = if (expanded) HermesIcon.ExpandLess else HermesIcon.ExpandMore,
                        contentDescription =
                            stringResource(
                                if (expanded) {
                                    Res.string.chat_activity_collapse
                                } else {
                                    Res.string.chat_activity_expand
                                },
                            ),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        size = 18.dp,
                    )
                }
            }

            if (changeSummary != null) {
                Text(
                    text = changeSummary,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = Spacing.xs).testTag("chat_activity_changes_summary"),
                )
            }

            if (activity.phase != ActivityPhase.DONE && !liveProgress.isNullOrBlank()) {
                Text(
                    text = liveProgress,
                    style =
                        LocalPylonType.current.codeDense.copy(
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = Spacing.xs),
                )
            }

            AnimatedVisibility(visible = expanded && hasDetails) {
                Column(
                    modifier = Modifier.padding(top = Spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    if (showChanges) {
                        ChangesSection(changes = completedChanges)
                    }
                    if (policy.showReasoning && activity.reasoningText.isNotBlank()) {
                        Text(
                            text = stringResource(Res.string.chat_activity_reasoning),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        MarkdownText(
                            text = activity.reasoningText,
                            textColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (policy.showTools) {
                        activity.steps.forEach { step ->
                            ActivityStepDetail(step = step)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChangesSection(changes: List<FileChange>) {
    Text(
        text = stringResource(Res.string.chat_activity_changes),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        changes.forEach { change ->
            FileChangeRow(change = change)
        }
    }
}

@Composable
private fun FileChangeRow(change: FileChange) {
    val statusColors = LocalHermesStatusColors.current
    val displayPath = change.oldPath?.let { "$it → ${change.path}" } ?: change.path
    val hasStats = change.added != null && change.removed != null
    val showEditCount = change.editCount > 1
    Column(
        modifier = Modifier.fillMaxWidth().testTag("chat_activity_change"),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Text(
                text = middleTruncatePath(displayPath),
                style = LocalPylonType.current.codeDense,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = changeKindLabel(change.kind),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (hasStats || showEditCount) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                if (hasStats) {
                    Text(
                        text = "+${change.added}",
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColors.success,
                    )
                    Text(
                        text = "−${change.removed}",
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColors.error,
                    )
                }
                if (showEditCount) {
                    Text(
                        text = stringResource(Res.string.chat_activity_edited, change.editCount),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun changeKindLabel(kind: FileChangeKind): String =
    stringResource(
        when (kind) {
            FileChangeKind.MODIFIED -> Res.string.chat_activity_file_modified
            FileChangeKind.CREATED -> Res.string.chat_activity_file_created
            FileChangeKind.DELETED -> Res.string.chat_activity_file_deleted
            FileChangeKind.RENAMED -> Res.string.chat_activity_file_renamed
            FileChangeKind.WRITTEN -> Res.string.chat_activity_file_written
            FileChangeKind.UNKNOWN -> Res.string.chat_activity_file_unknown
        },
    )

private fun middleTruncatePath(
    path: String,
    maxLength: Int = 48,
): String {
    if (path.length <= maxLength) return path
    val budget = maxLength - 1
    val head = budget / 2
    val tail = budget - head
    return path.take(head) + "…" + path.takeLast(tail)
}

@Composable
private fun ActivityStepDetail(step: ActivityStep) {
    val parsed =
        remember(step.key) {
            parseToolOutput(
                content = step.rawPayload.orEmpty(),
                toolName = step.toolName.orEmpty(),
                isRunning = step.status == ToolStatus.RUNNING,
            )
        }
    val statusColors = LocalHermesStatusColors.current
    val contentColor = MaterialTheme.colorScheme.onSurfaceVariant
    val dotColor =
        when (step.status) {
            ToolStatus.RUNNING -> statusColors.info
            ToolStatus.FAILED -> statusColors.error
            else -> statusColors.success
        }
    Column(modifier = Modifier.fillMaxWidth().testTag("chat_activity_detail")) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Box(
                modifier =
                    Modifier
                        .size(6.dp)
                        .background(dotColor, CircleShape),
            )
            Text(
                text = step.toolName.orEmpty(),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(modifier = Modifier.width(Spacing.xs))
        if (parsed != null) {
            ExpandedToolContent(
                parsed = parsed,
                contentColor = contentColor,
                statusColors = statusColors,
            )
        } else {
            step.progressPreview?.takeIf { it.isNotBlank() }?.let { preview ->
                Text(
                    text = preview,
                    style = LocalPylonType.current.codeDense.copy(color = contentColor),
                )
            }
        }
    }
}
