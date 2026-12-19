package com.m57.hermescontrol.ui.chat.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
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
import com.m57.hermescontrol.ui.chat.ChatBubble
import com.m57.hermescontrol.ui.chat.ChatMessage
import com.m57.hermescontrol.ui.chat.ClarifyUi
import com.m57.hermescontrol.ui.chat.ImageViewerModel
import com.m57.hermescontrol.ui.chat.MessageRole
import com.m57.hermescontrol.ui.chat.messageRowKeys
import com.m57.hermescontrol.ui.chat.presentationFor
import com.m57.hermescontrol.ui.common.EmptyState
import org.jetbrains.compose.resources.stringResource

fun chatMessageContentType(message: ChatMessage): String =
    when {
        message.approvalInfo != null -> "approval"
        message.clarifyInfo != null -> "clarify"
        message.displayKind != null -> "system_event"
        else -> message.role.name
    }

fun chatListItemCount(
    messageCount: Int,
    hasStreamingMessage: Boolean,
    isThinking: Boolean,
    hasClarifyRequest: Boolean,
    isLoadingOlder: Boolean,
): Int =
    messageCount +
        listOf(hasStreamingMessage, isThinking, hasClarifyRequest, isLoadingOlder).count { it }

/**
 * The chat message list.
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
    if (messages.isEmpty() && !isLoading) {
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
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding,
        ) {
            if (isLoadingOlder) {
                item(key = "loading-older", contentType = "loading-older") {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(ChatMetrics.LIST_EDGE_PADDING),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp))
                    }
                }
            }
            itemsIndexed(
                items = messages,
                key = { index, _ -> rowKeys[index] },
                contentType = { _, message -> chatMessageContentType(message) },
            ) { index, message ->
                val isCurrentMatch =
                    isSearchActive &&
                        currentSearchMatchIndex >= 0 &&
                        currentSearchMatchIndex < searchMatchIndices.size &&
                        searchMatchIndices[currentSearchMatchIndex] == index

                val isLastMessage = index == messages.lastIndex
                val isAssistant = message.role == MessageRole.ASSISTANT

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
                        onOpenAttachment = onOpenAttachment,
                        openingAttachmentPath = openingAttachmentPath,
                        onImageClick = onImageClick,
                        // The item suppresses itself; the list keeps its length so keys, search
                        // indices and the scroll count stay correct without knowing about this.
                        presentation = presentationFor(message, chatPrefs),
                        isFirstInGroup = index == 0 || messages[index - 1].role != message.role,
                        isLastInGroup = index == messages.lastIndex || messages[index + 1].role != message.role,
                    )
                }
            }

            // Streaming message
            streamingMessage?.let { streaming ->
                item(key = "streaming-${streaming.id}", contentType = chatMessageContentType(streaming)) {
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
                            presentation = presentationFor(streaming, chatPrefs),
                        )
                    }
                }
            }

            // Typing indicator — bouncing dots
            if (isThinking) {
                item(key = "typing_indicator", contentType = "typing_indicator") {
                    TypingIndicator()
                }
            }

            // Clarify bubble — rendered at the very bottom
            if (clarifyRequest != null) {
                item(key = "clarify_bubble", contentType = "clarify") {
                    ClarifyBubble(
                        clarifyRequest = clarifyRequest,
                        onSubmit = { expected, answers -> onRespondClarify?.invoke(expected, answers) },
                        onDismiss = { onDismissClarify?.invoke() },
                    )
                }
            }
        }
    }
}
