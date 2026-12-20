package com.m57.hermescontrol.ui.chat

import com.m57.hermescontrol.data.ws.PrivilegedRequestBinding
import kotlin.test.Test
import kotlin.test.assertEquals

class ChatItemTest {
    private fun binding() =
        PrivilegedRequestBinding(
            requestId = "r1",
            runtimeSessionId = "s1",
            profileId = "p1",
            connectionGeneration = 1,
        )

    @Test
    fun `user assistant and tool roles map to their item kinds`() {
        assertEquals(
            ChatItemKind.USER_MESSAGE,
            ChatMessage(role = MessageRole.USER, content = "hi").chatItemKind(),
        )
        assertEquals(
            ChatItemKind.ASSISTANT_MESSAGE,
            ChatMessage(role = MessageRole.ASSISTANT, content = "hello").chatItemKind(),
        )
        assertEquals(
            ChatItemKind.TOOL_ACTIVITY,
            ChatMessage(role = MessageRole.TOOL, content = "{}").chatItemKind(),
        )
    }

    @Test
    fun `approval keeps precedence over clarify display kind and role`() {
        val message =
            ChatMessage(
                role = MessageRole.SYSTEM,
                content = "approve",
                approvalInfo =
                    ApprovalInfo(
                        command = "rm -rf /tmp/x",
                        description = null,
                        patternKeys = null,
                        privilegedBinding = binding(),
                    ),
                clarifyInfo = ClarifyUi(text = "clarify", options = emptyList()),
                displayKind = "system_event",
            )
        assertEquals(ChatItemKind.APPROVAL, message.chatItemKind())
    }

    @Test
    fun `clarify keeps precedence over display kind and role`() {
        val message =
            ChatMessage(
                role = MessageRole.SYSTEM,
                content = "clarify",
                clarifyInfo = ClarifyUi(text = "clarify", options = emptyList()),
                displayKind = "system_event",
            )
        assertEquals(ChatItemKind.CLARIFY, message.chatItemKind())
    }

    @Test
    fun `display kind keeps precedence over role`() {
        val message =
            ChatMessage(
                role = MessageRole.ASSISTANT,
                content = "system event",
                displayKind = "system_event",
            )
        assertEquals(ChatItemKind.SYSTEM_EVENT, message.chatItemKind())
    }

    @Test
    fun `plain system role maps to system event`() {
        assertEquals(
            ChatItemKind.SYSTEM_EVENT,
            ChatMessage(role = MessageRole.SYSTEM, content = "status").chatItemKind(),
        )
    }
}
