package com.m57.hermescontrol.ui.chat.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.m57.hermescontrol.generated.resources.Res
import com.m57.hermescontrol.generated.resources.timeline_marker_auto_continue
import com.m57.hermescontrol.generated.resources.timeline_marker_delegation_complete
import com.m57.hermescontrol.generated.resources.timeline_marker_internal_notification
import com.m57.hermescontrol.generated.resources.timeline_marker_max_iterations
import com.m57.hermescontrol.generated.resources.timeline_marker_model_switch
import com.m57.hermescontrol.generated.resources.timeline_marker_model_switch_to
import com.m57.hermescontrol.generated.resources.timeline_marker_personality_switch
import com.m57.hermescontrol.generated.resources.timeline_marker_process_complete
import com.m57.hermescontrol.generated.resources.timeline_marker_skill_invocation
import com.m57.hermescontrol.generated.resources.timeline_marker_system_notice
import com.m57.hermescontrol.theme.Spacing
import com.m57.hermescontrol.ui.chat.SystemTimelineEvent
import com.m57.hermescontrol.ui.chat.TimelineKind
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

fun timelineEventLabel(kind: TimelineKind): StringResource =
    when (kind) {
        TimelineKind.MODEL_SWITCH -> Res.string.timeline_marker_model_switch
        TimelineKind.PERSONALITY_SWITCH -> Res.string.timeline_marker_personality_switch
        TimelineKind.AUTO_CONTINUE -> Res.string.timeline_marker_auto_continue
        TimelineKind.ASYNC_DELEGATION_COMPLETE -> Res.string.timeline_marker_delegation_complete
        TimelineKind.PROCESS_COMPLETE -> Res.string.timeline_marker_process_complete
        TimelineKind.SKILL_INVOCATION -> Res.string.timeline_marker_skill_invocation
        TimelineKind.INTERNAL_NOTIFICATION -> Res.string.timeline_marker_internal_notification
        TimelineKind.MAX_ITERATIONS_REACHED -> Res.string.timeline_marker_max_iterations
        TimelineKind.UNKNOWN -> Res.string.timeline_marker_system_notice
    }

@Composable
fun SystemTimelineMarker(
    event: SystemTimelineEvent,
    modifier: Modifier = Modifier,
) {
    val text =
        when {
            event.kind == TimelineKind.MODEL_SWITCH && event.model != null ->
                stringResource(Res.string.timeline_marker_model_switch_to, requireNotNull(event.model))
            event.displayText != null &&
                (
                    event.kind == TimelineKind.PROCESS_COMPLETE ||
                        event.kind == TimelineKind.ASYNC_DELEGATION_COMPLETE
                ) ->
                requireNotNull(event.displayText)
            else -> stringResource(timelineEventLabel(event.kind))
        }
    Box(
        modifier = modifier.fillMaxWidth().padding(vertical = Spacing.xs).testTag("system_timeline_event"),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = Spacing.xs),
            )
        }
    }
}
