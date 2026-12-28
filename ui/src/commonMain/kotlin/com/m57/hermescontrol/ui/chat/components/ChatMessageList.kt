package com.m57.hermescontrol.ui.chat.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.m57.hermescontrol.data.config.ChatPrefs
import com.m57.hermescontrol.data.model.Attachment
import com.m57.hermescontrol.data.ws.PrivilegedRequestBinding
import com.m57.hermescontrol.generated.resources.Res
import com.m57.hermescontrol.generated.resources.chat_empty_subtitle
import com.m57.hermescontrol.generated.resources.chat_empty_title
import com.m57.hermescontrol.ui.chat.ActivityPhase
import com.m57.hermescontrol.ui.chat.ChatBubble
import com.m57.hermescontrol.ui.chat.ChatMessage
import com.m57.hermescontrol.ui.chat.ChatTimelineEntry
import com.m57.hermescontrol.ui.chat.ClarifyUi
import com.m57.hermescontrol.ui.chat.ImageViewerModel
import com.m57.hermescontrol.ui.chat.TranscriptRow
import com.m57.hermescontrol.ui.chat.chatTimelineEntries
import com.m57.hermescontrol.ui.chat.contentType
import com.m57.hermescontrol.ui.chat.messageRowKeys
import com.m57.hermescontrol.ui.chat.resolveTranscriptRow
import com.m57.hermescontrol.ui.chat.sameTranscriptGroup
import com.m57.hermescontrol.ui.chat.turnActivities
import com.m57.hermescontrol.ui.common.EmptyState
import org.jetbrains.compose.resources.stringResource

fun chatMessageContentType(
    message: ChatMessage,
    hiddenTool: Boolean = false,
): String =
    if (hiddenTool) {
        "tool_activity_hidden"
    } else {
        resolveTranscriptRow(message).kind.name.lowercase()
    }

/**
 * The chat message list, laid out bottom-anchored.
 *
 * `reverseLayout = true` over a tail-first [ChatTimelineEntry] list: index 0, offset 0 is the bottom
 * edge of the transcript. Tail growth while following is a single scroll to index 0; older-page
 * prepends append at the far end and never shift a visible row.
 */
@Composable
fun ChatMessageList(
    messages: List<ChatMessage>,
    streamingMessage: ChatMessage?,
    isThinking: Boolean,
    thinkingText: String,
    isSearchActive: Boolean,
    searchQuery: String,
    currentSearchMatchIndex: Int,
    searchMatchIndices: List<Int>,
    typingEffectEnabled: Boolean,
    typingEffectDelayMs: Int,
    isLoading: Boolean,
    isLoadingOlder: Boolean,
    isDark: Boolean,
    listState: androidx.compose.foundation.lazy.LazyListState,
    lastAnimatedMessageId: String?,
    onLastAnimatedMessageIdChange: (String?) -> Unit,
    onRespondApproval: (String, PrivilegedRequestBinding, String) -> Unit,
    onCancelApproval: (String, PrivilegedRequestBinding) -> Unit,
    onRetryPrompt: (String) -> Unit = {},
    // Fork: the caller supplies attachment opening; upstream routed it through a
    // ChatViewModel parameter instead (removed here to keep the call sites simple).
    onOpenAttachment: (Attachment) -> Unit = {},
    openingAttachmentPath: String? = null,
    clarifyRequest: ClarifyUi? = null,
    onRespondClarify: ((ClarifyUi, Map<String, String>) -> Unit)? = null,
    onDismissClarify: (() -> Unit)? = null,
    onImageClick: (ImageViewerModel) -> Unit = {},
    chatPrefs: ChatPrefs = ChatPrefs(),
    contentPadding: PaddingValues = PaddingValues(vertical = ChatMetrics.LIST_VERTICAL_CONTENT_PADDING),
) {
    if (messages.isEmpty() && !isLoading && streamingMessage == null && clarifyRequest == null) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            EmptyState(
                title = stringResource(Res.string.chat_empty_title),
                subtitle = stringResource(Res.string.chat_empty_subtitle),
            )
        }
    } else {
        // Row identity must survive a re-read: `message.id` carries the server rowid, which moves.
        val rowKeys = remember(messages) { messageRowKeys(messages) }
        val entries =
            remember(messages, rowKeys, streamingMessage, isThinking, clarifyRequest, isLoadingOlder) {
                chatTimelineEntries(
                    messages = messages,
                    rowKeys = rowKeys,
                    streamingMessage = streamingMessage,
                    isThinking = isThinking,
                    clarifyRequest = clarifyRequest,
                    isLoadingOlder = isLoadingOlder,
                )
            }
        val activities =
            remember(messages, streamingMessage, isThinking, chatPrefs) {
                turnActivities(
                    messages = messages,
                    streamingMessage = streamingMessage,
                    isThinking = isThinking,
                    prefs = chatPrefs,
                )
            }
        val activityByAnchor =
            remember(activities) {
                activities.mapNotNull { activity -> activity.anchorKey?.let { it to activity } }.toMap()
            }
        val hiddenToolKeys =
            remember(activities, activityByAnchor) {
                activities.flatMap { activity -> activity.steps.map { it.key } }.toSet() -
                    activityByAnchor.keys
            }
        val typingActivity =
            activities.lastOrNull()?.takeIf {
                it.phase == ActivityPhase.THINKING && it.anchorKey == null
            }
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding,
            reverseLayout = true,
        ) {
            items(
                items = entries,
                key = { it.key },
                contentType = { it.contentType(hiddenToolKeys) },
            ) { entry ->
                when (entry) {
                    ChatTimelineEntry.LoadingOlder -> {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(ChatMetrics.LIST_EDGE_PADDING),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(24.dp))
                        }
                    }

                    is ChatTimelineEntry.Message -> {
                        val index = entry.messageIndex
                        val message = entry.message
                        val isCurrentMatch =
                            isSearchActive &&
                                currentSearchMatchIndex >= 0 &&
                                currentSearchMatchIndex < searchMatchIndices.size &&
                                searchMatchIndices[currentSearchMatchIndex] == index
                        val isLastMessage = index == messages.lastIndex
                        val row = resolveTranscriptRow(message)
                        val isAssistant = row is TranscriptRow.Assistant
                        val activity = activityByAnchor[message.key]

                        if (message.key in hiddenToolKeys) {
                            // The strip above owns this tool row; keep the item slot for row identity.
                            Box(Modifier)
                        } else {
                            Column {
                                if (activity != null) {
                                    ChatActivityStrip(activity = activity, prefs = chatPrefs)
                                }
                                val suppressBubble =
                                    activity != null &&
                                        (
                                            row is TranscriptRow.ToolActivity ||
                                                (
                                                    row is TranscriptRow.Assistant &&
                                                        message.content.isBlank() &&
                                                        !message.isStreaming
                                                )
                                        )
                                if (!suppressBubble) {
                                    if (typingEffectEnabled && isLastMessage && isAssistant && message.isStreaming &&
                                        lastAnimatedMessageId != message.id
                                    ) {
                                        StreamingBubbleWithTypingEffect(
                                            streaming = message,
                                            typingDelayMs = typingEffectDelayMs,
                                            isDark = isDark,
                                            onAnimationComplete = {
                                                onLastAnimatedMessageIdChange(message.id)
                                            },
                                        )
                                    } else {
                                        ChatBubble(
                                            message = message,
                                            isDarkTheme = isDark,
                                            searchQuery = if (isSearchActive) searchQuery else "",
                                            isCurrentMatch = isCurrentMatch,
                                            onRespondApproval = onRespondApproval,
                                            onCancelApproval = onCancelApproval,
                                            onRetryPrompt = onRetryPrompt,
                                            onOpenAttachment = onOpenAttachment,
                                            openingAttachmentPath = openingAttachmentPath,
                                            onImageClick = onImageClick,
                                            // The item suppresses itself; the list keeps its length so keys, search
                                            // indices and the scroll count stay correct without knowing about this.
                                            row = row,
                                            isFirstInGroup =
                                                index == 0 || !sameTranscriptGroup(messages[index - 1], message),
                                            isLastInGroup =
                                                index == messages.lastIndex ||
                                                    !sameTranscriptGroup(message, messages[index + 1]),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    is ChatTimelineEntry.Streaming -> {
                        val streaming = entry.message
                        Column {
                            activityByAnchor[streaming.key]?.let { activity ->
                                ChatActivityStrip(activity = activity, prefs = chatPrefs)
                            }
                            if (typingEffectEnabled && streaming.isStreaming) {
                                StreamingBubbleWithTypingEffect(
                                    streaming = streaming,
                                    typingDelayMs = typingEffectDelayMs,
                                    isDark = isDark,
                                )
                            } else {
                                ChatBubble(
                                    message = streaming,
                                    isDarkTheme = isDark,
                                    searchQuery = "",
                                    isCurrentMatch = false,
                                    onOpenAttachment = onOpenAttachment,
                                    openingAttachmentPath = openingAttachmentPath,
                                    onImageClick = onImageClick,
                                )
                            }
                        }
                    }

                    ChatTimelineEntry.Thinking -> {
                        typingActivity?.let { activity ->
                            ChatActivityStrip(activity = activity, prefs = chatPrefs)
                        }
                    }

                    ChatTimelineEntry.Clarify -> {
                        ClarifyBubble(
                            clarifyRequest = clarifyRequest ?: return@items,
                            onSubmit = { expected, answers -> onRespondClarify?.invoke(expected, answers) },
                            onDismiss = { onDismissClarify?.invoke() },
                        )
                    }
                }
            }
        }
    }
}
