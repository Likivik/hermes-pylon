package com.m57.hermescontrol.ui.chat

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Issue #589-followup — Queue prompts while the agent is running.
 *
 * Asserts the input-bar decision contract the backend relies on: a prompt sent
 * while the agent is typing or awaiting approval must be allowed (the gateway
 * queues it via prompt.submit's busy-input policy), and the placeholder should
 * signal "queued" when the user has text ready during a busy turn.
 */
class ChatInputPolicyTest {
    @Test
    fun canSend_allowsRegularPromptWhileAgentTyping() {
        assertTrue(
            ChatInputPolicy.canSend(
                "next task",
                emptyList(),
                isConnected = true,
                isSessionReady = true,
            ),
            "regular prompt must be sendable while agent is typing",
        )
    }

    @Test
    fun canSend_allowsRegularPromptWhileApprovalPending() {
        // Approval-pending surfaces as isAgentTyping=false in this client, but
        // the gateway still queues the prompt.submit — connection + non-empty
        // text plus a ready session are the only gates, so it must be allowed.
        assertTrue(
            ChatInputPolicy.canSend(
                "yes, proceed",
                emptyList(),
                isConnected = true,
                isSessionReady = true,
            ),
            "regular prompt must be sendable while an approval is pending",
        )
    }

    @Test
    fun canSend_blocksWhenDisconnected() {
        assertFalse(
            ChatInputPolicy.canSend(
                "next task",
                emptyList(),
                isConnected = false,
                isSessionReady = true,
            ),
            "no sends while disconnected",
        )
    }

    @Test
    fun canSend_blocksUntilSessionIsReady() {
        assertFalse(
            ChatInputPolicy.canSend(
                "first prompt",
                emptyList(),
                isConnected = true,
                isSessionReady = false,
            ),
            "a connected socket is insufficient before session.create completes",
        )
    }

    @Test
    fun canSend_blocksWhenInputEmptyAndNoAttachments() {
        assertFalse(
            ChatInputPolicy.canSend(
                "",
                emptyList(),
                isConnected = true,
                isSessionReady = true,
            ),
            "empty input with no attachments must not enable send",
        )
    }

    @Test
    fun canSend_allowsAttachmentWithEmptyText() {
        assertTrue(
            ChatInputPolicy.canSend(
                "",
                listOf("att"),
                isConnected = true,
                isSessionReady = true,
            ),
            "a pending attachment enables send even with empty text",
        )
    }

    @Test
    fun showQueuePlaceholder_trueWhenTypingAndHasText() {
        assertTrue(
            ChatInputPolicy.showQueuePlaceholder("next task", isAgentTyping = true),
            "placeholder should read 'queued' while typing with text present",
        )
    }

    @Test
    fun showQueuePlaceholder_falseWhenTypingButNoText() {
        assertFalse(
            ChatInputPolicy.showQueuePlaceholder("", isAgentTyping = true),
            "plain 'waiting' hint when typing but input empty",
        )
    }

    @Test
    fun showQueuePlaceholder_falseWhenIdle() {
        assertFalse(
            ChatInputPolicy.showQueuePlaceholder("next task", isAgentTyping = false),
            "no 'queued' hint when the agent is idle",
        )
    }

    @Test
    fun slashCommandStillRoutesThroughSendPath() {
        // Slash commands were already allowed mid-turn; ensure the policy does
        // not regress that by blocking a non-blank slash command.
        assertTrue(
            ChatInputPolicy.canSend(
                "/stop",
                emptyList(),
                isConnected = true,
                isSessionReady = true,
            ),
            "/stop must remain sendable while typing",
        )
    }

    @Test
    fun commandFieldValue_placesCursorAtEnd() {
        val cmd = "/help"
        val value = ChatInputPolicy.commandFieldValue(cmd)
        assertEquals(cmd, value.text, "command text must be preserved")
        assertEquals(cmd.length, value.selection.start, "cursor must be at the end, not the middle")
        assertEquals(cmd.length, value.selection.end, "selection must be collapsed at the end")
    }

    @Test
    fun commandFieldValue_endSelectionOnPrefixReplacement() {
        // Regression guard for issue #599: inserting /help over an existing /h
        // prefix must not leave the cursor at position 2 (middle of the text).
        val value = ChatInputPolicy.commandFieldValue("/help")
        assertTrue(value.selection.start > 2, "cursor must be past the shared /h prefix")
    }

    @Test
    fun sortSlashSuggestions_ranksByUsageAndKeepsCatalogOrderForTies() {
        assertEquals(
            listOf("/stop", "/model", "/help", "/new"),
            ChatInputPolicy.sortSlashSuggestions(
                listOf("/help", "/model", "/new", "/stop"),
                mapOf("/stop" to 5, "/model" to 2),
            ),
        )
    }
}
