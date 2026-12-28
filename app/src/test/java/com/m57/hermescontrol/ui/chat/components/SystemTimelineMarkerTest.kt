package com.m57.hermescontrol.ui.chat.components

import com.m57.hermescontrol.generated.resources.Res
import com.m57.hermescontrol.generated.resources.timeline_marker_auto_continue
import com.m57.hermescontrol.generated.resources.timeline_marker_delegation_complete
import com.m57.hermescontrol.generated.resources.timeline_marker_internal_notification
import com.m57.hermescontrol.generated.resources.timeline_marker_max_iterations
import com.m57.hermescontrol.generated.resources.timeline_marker_model_switch
import com.m57.hermescontrol.generated.resources.timeline_marker_personality_switch
import com.m57.hermescontrol.generated.resources.timeline_marker_process_complete
import com.m57.hermescontrol.generated.resources.timeline_marker_skill_invocation
import com.m57.hermescontrol.generated.resources.timeline_marker_system_notice
import com.m57.hermescontrol.ui.chat.TimelineKind
import com.m57.hermescontrol.ui.chat.modelFromTimelineContent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class SystemTimelineMarkerTest {
    @Test
    fun everySupportedKindHasExpectedFriendlyLabel() {
        assertEquals(Res.string.timeline_marker_model_switch, timelineEventLabel(TimelineKind.MODEL_SWITCH))
        assertEquals(
            Res.string.timeline_marker_personality_switch,
            timelineEventLabel(TimelineKind.PERSONALITY_SWITCH),
        )
        assertEquals(Res.string.timeline_marker_auto_continue, timelineEventLabel(TimelineKind.AUTO_CONTINUE))
        assertEquals(
            Res.string.timeline_marker_delegation_complete,
            timelineEventLabel(TimelineKind.ASYNC_DELEGATION_COMPLETE),
        )
        assertEquals(
            Res.string.timeline_marker_process_complete,
            timelineEventLabel(TimelineKind.PROCESS_COMPLETE),
        )
        assertEquals(
            Res.string.timeline_marker_skill_invocation,
            timelineEventLabel(TimelineKind.SKILL_INVOCATION),
        )
        assertEquals(
            Res.string.timeline_marker_internal_notification,
            timelineEventLabel(TimelineKind.INTERNAL_NOTIFICATION),
        )
        assertEquals(
            Res.string.timeline_marker_max_iterations,
            timelineEventLabel(TimelineKind.MAX_ITERATIONS_REACHED),
        )
        assertEquals(Res.string.timeline_marker_system_notice, timelineEventLabel(TimelineKind.UNKNOWN))
        assertEquals(
            TimelineKind.entries.size,
            TimelineKind.entries.map(::timelineEventLabel).toSet().size,
            "every kind keeps its own friendly label",
        )
    }

    @Test
    fun modelNameIsParsedWithoutSentencePunctuation() {
        assertEquals(
            "gpt-5.6-sol",
            modelFromTimelineContent(
                "[System: The active model for this chat has changed to gpt-5.6-sol via provider openai.]",
            ),
        )
        assertNull(modelFromTimelineContent("Model changed without a target"))
    }
}
