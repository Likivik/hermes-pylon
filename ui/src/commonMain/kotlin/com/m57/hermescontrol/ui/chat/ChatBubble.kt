package com.m57.hermescontrol.ui.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import com.m57.hermescontrol.data.model.Attachment
import com.m57.hermescontrol.data.ws.PrivilegedRequestBinding
import com.m57.hermescontrol.generated.resources.Res
import com.m57.hermescontrol.generated.resources.chat_privileged_cancel
import com.m57.hermescontrol.generated.resources.chat_prompt_not_delivered_retry
import com.m57.hermescontrol.generated.resources.content_desc_copy
import com.m57.hermescontrol.theme.HermesStatusColors
import com.m57.hermescontrol.theme.LocalHermesStatusColors
import com.m57.hermescontrol.theme.LocalPylonType
import com.m57.hermescontrol.theme.Radius
import com.m57.hermescontrol.theme.Spacing
import com.m57.hermescontrol.theme.onColorFor
import com.m57.hermescontrol.ui.chat.components.ChatMetrics
import com.m57.hermescontrol.ui.chat.components.SystemTimelineMarker
import com.m57.hermescontrol.ui.common.formatClockTime
import com.m57.hermescontrol.ui.common.rememberIs24HourFormat
import com.m57.hermescontrol.ui.icons.HermesIcon
import com.m57.hermescontrol.ui.icons.HermesSymbol
import com.m57.hermescontrol.util.BidiUtils
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

@Composable
fun ChatBubble(
    message: ChatMessage,
    isDarkTheme: Boolean,
    searchQuery: String = "",
    isCurrentMatch: Boolean = false,
    onRespondApproval: (String, PrivilegedRequestBinding, String) -> Unit = { _, _, _ -> },
    onCancelApproval: (String, PrivilegedRequestBinding) -> Unit = { _, _ -> },
    onRetryPrompt: (String) -> Unit = {},
    onOpenAttachment: (Attachment) -> Unit = {},
    openingAttachmentPath: String? = null,
    onImageClick: (ImageViewerModel) -> Unit = {},
    presentation: MessagePresentation = MessagePresentation(),
    isFirstInGroup: Boolean = true,
    isLastInGroup: Boolean = true,
    modifier: Modifier = Modifier,
) {
    // A suppressed message renders nothing — but it keeps its slot in the list, which is what keeps
    // row keys, search match indices and the scroll controller's item count correct.
    if (!presentation.bubble) return
    AnimatedVisibility(
        visible = true,
        enter =
            fadeIn() +
                expandVertically(
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                ),
    ) {
        val timelineEvent = classifySystemTimelineEvent(message)
        if (timelineEvent != null) {
            SystemTimelineMarker(event = timelineEvent, modifier = modifier)
        } else {
            when (message.role) {
                MessageRole.USER -> {
                    UserBubble(
                        message = message,
                        searchQuery = searchQuery,
                        isCurrentMatch = isCurrentMatch,
                        onRetryPrompt = onRetryPrompt,
                        onOpenAttachment = onOpenAttachment,
                        openingAttachmentPath = openingAttachmentPath,
                        onImageClick = onImageClick,
                        isFirstInGroup = isFirstInGroup,
                        isLastInGroup = isLastInGroup,
                        modifier = modifier,
                    )
                }

                MessageRole.ASSISTANT -> {
                    AssistantBubble(
                        message = message,
                        isDarkTheme = isDarkTheme,
                        searchQuery = searchQuery,
                        isCurrentMatch = isCurrentMatch,
                        onOpenAttachment = onOpenAttachment,
                        openingAttachmentPath = openingAttachmentPath,
                        onImageClick = onImageClick,
                        isFirstInGroup = isFirstInGroup,
                        isLastInGroup = isLastInGroup,
                        modifier = modifier,
                    )
                }

                MessageRole.SYSTEM -> {
                    SystemBubble(
                        message = message,
                        onRespondApproval = onRespondApproval,
                        onCancelApproval = onCancelApproval,
                        modifier = modifier,
                    )
                }

                MessageRole.TOOL -> Unit
            }
        }
    }
}

@Composable
private fun UserBubble(
    message: ChatMessage,
    searchQuery: String = "",
    isCurrentMatch: Boolean = false,
    onRetryPrompt: (String) -> Unit = {},
    onOpenAttachment: (Attachment) -> Unit = {},
    openingAttachmentPath: String? = null,
    onImageClick: (ImageViewerModel) -> Unit = {},
    isFirstInGroup: Boolean = true,
    isLastInGroup: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val is24Hour = rememberIs24HourFormat()
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var showCopyButton by remember { mutableStateOf(false) }

    // Auto-dismiss copy button after 4 seconds
    LaunchedEffect(showCopyButton) {
        if (showCopyButton) {
            delay(4000)
            showCopyButton = false
        }
    }

    val statusColors = LocalHermesStatusColors.current

    val highlightedText =
        remember(message.content, searchQuery, isCurrentMatch, statusColors) {
            if (searchQuery.isNotBlank()) {
                buildHighlightedString(
                    message.content,
                    searchQuery,
                    isCurrentMatch,
                    statusColors,
                )
            } else {
                AnnotatedString(message.content)
            }
        }
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(
                    start = Spacing.sm,
                    end = Spacing.sm,
                    top = if (isFirstInGroup) Spacing.compact else 2.dp,
                ),
        contentAlignment = Alignment.CenterEnd,
    ) {
        // Likivik patch: user bubble follows the theme's *own* container color
        // (primaryContainer) instead of a primary→secondary gradient, so it
        // adapts to every preset (incl. AMOLED) instead of fighting it.
        val userBubbleColor =
            androidx.compose.ui.graphics.lerp(
                MaterialTheme.colorScheme.surface,
                MaterialTheme.colorScheme.primaryContainer,
                0.70f,
            )
        val gradientBrush =
            Brush.linearGradient(
                colors = listOf(userBubbleColor, userBubbleColor),
            )
        // On-color: the scheme's own onPrimaryContainer — no guessing. Verified
        // pairs: Default dark 9.58:1, light 6.36:1; follows presets/dynamic.
        val userBubbleTextColor = MaterialTheme.colorScheme.onPrimaryContainer
        Column(horizontalAlignment = Alignment.End) {
            Box {
                Surface(
                    modifier =
                        Modifier
                            .bubbleMaxWidth()
                            .clip(
                                RoundedCornerShape(
                                    topStart = ChatMetrics.BUBBLE_RADIUS,
                                    topEnd = ChatMetrics.BUBBLE_RADIUS,
                                    bottomStart = ChatMetrics.BUBBLE_RADIUS,
                                    bottomEnd =
                                        if (isLastInGroup) {
                                            ChatMetrics.BUBBLE_TAIL_RADIUS
                                        } else {
                                            ChatMetrics.BUBBLE_RADIUS
                                        },
                                ),
                            ).background(brush = gradientBrush)
                            .testTag("chat_bubble_user")
                            .clickable(
                                role = Role.Button,
                                onClick = {
                                    showCopyButton = true
                                },
                            ),
                    color = Color.Transparent,
                    tonalElevation = 0.dp,
                ) {
                    Column(
                        modifier =
                            Modifier.padding(
                                horizontal = ChatMetrics.BUBBLE_PADDING_H,
                                vertical = ChatMetrics.BUBBLE_PADDING_V,
                            ),
                    ) {
                        val isRtl = remember(message.content) { BidiUtils.isRtlText(message.content) }
                        val textDirection =
                            if (isRtl) androidx.compose.ui.unit.LayoutDirection.Rtl else LocalLayoutDirection.current
                        val userTextStyle =
                            MaterialTheme.typography.bodyMedium.copy(
                                textDirection = if (isRtl) TextDirection.Rtl else TextDirection.Ltr,
                            )
                        val timeText = formatClockTime(message.timestamp, is24Hour)
                        val timeStyle =
                            LocalPylonType.current.bubbleMeta
                        val timeColor = userBubbleTextColor.copy(alpha = 0.6f)
                        val plainTextOnly = message.attachments.isNullOrEmpty() && !message.isStreaming
                        val textMeasurer = rememberTextMeasurer()
                        val density = LocalDensity.current
                        val gapPx = with(density) { 4.dp.toPx() }
                        val timeWidthPx =
                            remember(timeText, timeStyle) {
                                textMeasurer.measure(AnnotatedString(timeText), timeStyle).size.width.toFloat()
                            }
                        var textLayout by remember { mutableStateOf<androidx.compose.ui.text.TextLayoutResult?>(null) }
                        val textBlock = @Composable { modifier: Modifier ->
                            CompositionLocalProvider(LocalLayoutDirection provides textDirection) {
                                SelectionContainer {
                                    Text(
                                        text = highlightedText,
                                        color = userBubbleTextColor,
                                        style = userTextStyle,
                                        modifier = modifier,
                                        onTextLayout = { textLayout = it },
                                    )
                                }
                            }
                        }
                        if (plainTextOnly) {
                            BoxWithConstraints {
                                val maxWidthPx = constraints.maxWidth.toFloat()
                                val layout = textLayout
                                val inline =
                                    layout != null &&
                                        layout.lineCount > 0 &&
                                        shouldPlaceTimeInline(
                                            lastLineWidth = (
                                                layout.getLineRight(
                                                    layout.lineCount - 1,
                                                ) - layout.getLineLeft(layout.lineCount - 1)
                                            ),
                                            contentWidth = layout.size.width.toFloat(),
                                            timeWidth = timeWidthPx,
                                            gap = gapPx,
                                            trailingPadding = 0f,
                                            maxWidth = maxWidthPx,
                                        )
                                if (inline && layout != null) {
                                    val targetPx =
                                        if (layout.lineCount == 1) {
                                            minOf(
                                                maxWidthPx,
                                                (layout.getLineRight(0) - layout.getLineLeft(0)) + gapPx + timeWidthPx,
                                            )
                                        } else {
                                            layout.size.width.toFloat()
                                        }
                                    Box(modifier = Modifier.width(with(density) { targetPx.toDp() })) {
                                        textBlock(Modifier)
                                        Text(
                                            text = timeText,
                                            color = timeColor,
                                            style = timeStyle,
                                            modifier = Modifier.align(Alignment.BottomEnd),
                                        )
                                    }
                                } else {
                                    Column {
                                        textBlock(Modifier)
                                        Text(
                                            text = timeText,
                                            color = timeColor,
                                            style = timeStyle,
                                            modifier =
                                                Modifier
                                                    .align(Alignment.End)
                                                    .padding(top = Spacing.xs),
                                        )
                                    }
                                }
                            }
                        } else {
                            textBlock(Modifier)
                        }
                        // Render inline attachments
                        if (!message.attachments.isNullOrEmpty()) {
                            Spacer(modifier = Modifier.height(ChatMetrics.ATTACHMENT_GAP))
                            message.attachments.orEmpty().forEach { attachment ->
                                InlineAttachment(
                                    attachment = attachment,
                                    textColor = userBubbleTextColor,
                                    onOpen = { onOpenAttachment(it) },
                                    isOpening = attachment.gatewayPath == openingAttachmentPath,
                                    onImageClick = onImageClick,
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                            }
                        }
                        if (!message.isStreaming && !plainTextOnly) {
                            Text(
                                text = timeText,
                                color = timeColor,
                                style = timeStyle,
                                modifier =
                                    Modifier
                                        .align(Alignment.End)
                                        .padding(top = Spacing.xs),
                            )
                        }
                    }
                }

                // Copy button overlay — top-right of the bubble
                // Wrapped in a matchParentSize box: the overlay is measured against the bubble and
                // never contributes to its size, so showing it on tap cannot change the row height.
                Box(modifier = Modifier.matchParentSize()) {
                    Row(modifier = Modifier.align(Alignment.TopEnd)) {
                        AnimatedVisibility(
                            visible = showCopyButton,
                            enter = fadeIn() + scaleIn(),
                            exit = fadeOut() + scaleOut(),
                            modifier = Modifier.offset(x = 8.dp, y = (-8).dp),
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
                                shadowElevation = 6.dp,
                            ) {
                                IconButton(
                                    onClick = {
                                        scope.launch {
                                            clipboard.setText(AnnotatedString(message.content))
                                        }
                                        showCopyButton = false
                                    },
                                    modifier = Modifier.size(32.dp),
                                ) {
                                    HermesSymbol(
                                        icon = HermesIcon.ContentCopy,
                                        contentDescription = stringResource(Res.string.content_desc_copy),
                                        size = 16.dp,
                                        tint = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }
                    }
                }
                if (message.promptDelivery == PromptDeliveryState.REFUSED_RETRYABLE) {
                    TextButton(
                        onClick = { onRetryPrompt(message.id) },
                        modifier = Modifier.testTag("chat_prompt_retry_chip"),
                    ) {
                        Text(
                            text = stringResource(Res.string.chat_prompt_not_delivered_retry),
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AssistantBubble(
    message: ChatMessage,
    isDarkTheme: Boolean,
    searchQuery: String = "",
    isCurrentMatch: Boolean = false,
    onOpenAttachment: (Attachment) -> Unit = {},
    openingAttachmentPath: String? = null,
    onImageClick: (ImageViewerModel) -> Unit = {},
    isFirstInGroup: Boolean = true,
    isLastInGroup: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val is24Hour = rememberIs24HourFormat()
    val bubbleColor = MaterialTheme.colorScheme.surfaceContainerLow
    val textColor = MaterialTheme.colorScheme.onSurfaceVariant
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var showCopyButton by remember { mutableStateOf(false) }

    // Auto-dismiss copy button after 4 seconds
    LaunchedEffect(showCopyButton) {
        if (showCopyButton) {
            delay(4000)
            showCopyButton = false
        }
    }

    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(
                    start = Spacing.sm,
                    end = Spacing.sm,
                    top = if (isFirstInGroup) Spacing.compact else 2.dp,
                ),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box {
            Surface(
                modifier =
                    Modifier
                        // Likivik patch: stretch assistant responses to full width
                        // (readability for long/markdown answers). User bubbles stay 80%.
                        .bubbleMaxWidth(fraction = 1f)
                        .animateContentSize()
                        .clip(
                            RoundedCornerShape(
                                topStart =
                                    if (isLastInGroup) {
                                        ChatMetrics.BUBBLE_TAIL_RADIUS
                                    } else {
                                        ChatMetrics.BUBBLE_RADIUS
                                    },
                                topEnd = ChatMetrics.BUBBLE_RADIUS,
                                bottomStart = ChatMetrics.BUBBLE_RADIUS,
                                bottomEnd = ChatMetrics.BUBBLE_RADIUS,
                            ),
                        ).testTag("chat_bubble_assistant")
                        .clickable(
                            role = Role.Button,
                            onClick = {
                                showCopyButton = true
                            },
                        ),
                color = bubbleColor,
                tonalElevation = 0.dp,
            ) {
                Column(
                    modifier =
                        Modifier.padding(
                            horizontal = ChatMetrics.BUBBLE_PADDING_H,
                            vertical = ChatMetrics.BUBBLE_PADDING_V,
                        ),
                ) {
                    val assistantTimeText = formatClockTime(message.timestamp, is24Hour)
                    val assistantTimeStyle =
                        LocalPylonType.current.bubbleMeta
                    val assistantTimeColor = textColor.copy(alpha = 0.5f)
                    val assistantMeasurer = rememberTextMeasurer()
                    val assistantDensity = LocalDensity.current
                    val assistantGapPx = with(assistantDensity) { 4.dp.toPx() }
                    val assistantTimeWidthPx =
                        remember(assistantTimeText, assistantTimeStyle) {
                            assistantMeasurer
                                .measure(AnnotatedString(assistantTimeText), assistantTimeStyle)
                                .size
                                .width
                                .toFloat()
                        }
                    var assistantTextLayout by remember {
                        mutableStateOf<androidx.compose.ui.text.TextLayoutResult?>(null)
                    }
                    val assistantTextOnly =
                        message.attachments.isNullOrEmpty() &&
                            !message.isStreaming &&
                            message.content.isNotBlank() &&
                            !message.content.contains('\n') &&
                            !message.content.contains("```")
                    val assistantMarkdown =
                        @Composable { modifier: Modifier ->
                            SelectionContainer {
                                MarkdownText(
                                    text = message.content,
                                    textColor = textColor,
                                    isStreaming = message.isStreaming,
                                    searchQuery = searchQuery,
                                    isCurrentMatch = isCurrentMatch,
                                    onImageClick = onImageClick,
                                    modifier = modifier,
                                    onPlainTextLayout = { assistantTextLayout = it },
                                )
                            }
                        }
                    if (assistantTextOnly) {
                        BoxWithConstraints {
                            val maxWidthPx = constraints.maxWidth.toFloat()
                            val layout = assistantTextLayout
                            val inline =
                                layout != null &&
                                    layout.lineCount > 0 &&
                                    shouldPlaceTimeInline(
                                        lastLineWidth = (
                                            layout.getLineRight(layout.lineCount - 1) -
                                                layout.getLineLeft(layout.lineCount - 1)
                                        ),
                                        contentWidth = layout.size.width.toFloat(),
                                        timeWidth = assistantTimeWidthPx,
                                        gap = assistantGapPx,
                                        trailingPadding = 0f,
                                        maxWidth = maxWidthPx,
                                    )
                            if (inline) {
                                Box(modifier = Modifier.fillMaxWidth()) {
                                    assistantMarkdown(Modifier.fillMaxWidth())
                                    Text(
                                        text = assistantTimeText,
                                        color = assistantTimeColor,
                                        style = assistantTimeStyle,
                                        modifier =
                                            Modifier
                                                .align(Alignment.BottomEnd)
                                                .padding(bottom = 0.dp),
                                    )
                                }
                            } else {
                                Column {
                                    assistantMarkdown(Modifier.fillMaxWidth())
                                    Text(
                                        text = assistantTimeText,
                                        color = assistantTimeColor,
                                        style = assistantTimeStyle,
                                        modifier =
                                            Modifier
                                                .align(Alignment.End)
                                                .padding(top = Spacing.xs),
                                    )
                                }
                            }
                        }
                    } else if (message.content.isNotBlank() || message.isStreaming) {
                        assistantMarkdown(Modifier)
                    }
                    // Render inline attachments (mirrors UserBubble so agent-delivered
                    // media — images, files — shows in assistant bubbles too).
                    if (!message.attachments.isNullOrEmpty()) {
                        Spacer(modifier = Modifier.height(ChatMetrics.ATTACHMENT_GAP))
                        message.attachments.orEmpty().forEach { attachment ->
                            InlineAttachment(
                                attachment = attachment,
                                textColor = textColor,
                                onOpen = { onOpenAttachment(it) },
                                isOpening = attachment.gatewayPath == openingAttachmentPath,
                                onImageClick = onImageClick,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                        }
                    }
                    if (!message.isStreaming && !assistantTextOnly) {
                        Text(
                            text = assistantTimeText,
                            color = assistantTimeColor,
                            style = assistantTimeStyle,
                            modifier =
                                Modifier
                                    .align(Alignment.End)
                                    .padding(top = Spacing.xs),
                        )
                    }
                }
            }

            // Copy button overlay — top-right of the bubble
            // Wrapped in a matchParentSize box: the overlay is measured against the bubble and
            // never contributes to its size, so showing it on tap cannot change the row height.
            Box(modifier = Modifier.matchParentSize()) {
                AnimatedVisibility(
                    visible = showCopyButton && message.content.isNotBlank(),
                    enter = fadeIn() + scaleIn(),
                    exit = fadeOut() + scaleOut(),
                    modifier =
                        Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = (-8).dp, y = (-8).dp),
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
                        shadowElevation = 6.dp,
                    ) {
                        IconButton(
                            onClick = {
                                scope.launch {
                                    clipboard.setText(AnnotatedString(message.content))
                                }
                                showCopyButton = false
                            },
                            modifier = Modifier.size(32.dp),
                        ) {
                            HermesSymbol(
                                icon = HermesIcon.ContentCopy,
                                contentDescription = stringResource(Res.string.content_desc_copy),
                                size = 16.dp,
                                tint = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SelfImprovementReviewCard(
    content: String,
    modifier: Modifier = Modifier,
) {
    val cleanText =
        content
            .removePrefix("💾")
            .replace(Regex("^\\s*Self-improvement review:\\s*", RegexOption.IGNORE_CASE), "")
            .trim()
    val isSkill =
        cleanText.contains("skill", ignoreCase = true) ||
            cleanText.contains("SKILL.md", ignoreCase = true)
    val icon: HermesIcon =
        if (isSkill) {
            HermesIcon.Build
        } else {
            HermesIcon.Psychology
        }
    val title =
        if (isSkill) {
            "Self-Improvement Review • Skill Patched"
        } else {
            "Self-Improvement Review • Memory Updated"
        }

    Card(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = Spacing.xs)
                .testTag("self_improvement_review_card"),
        shape = RoundedCornerShape(Radius.medium),
        colors =
            CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            ),
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = Spacing.sm)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                HermesSymbol(
                    icon = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    size = 18.dp,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = cleanText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun SystemBubble(
    message: ChatMessage,
    onRespondApproval: (String, PrivilegedRequestBinding, String) -> Unit = { _, _, _ -> },
    onCancelApproval: (String, PrivilegedRequestBinding) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier,
) {
    if (message.content.contains("Self-improvement review:", ignoreCase = true)) {
        SelfImprovementReviewCard(content = message.content, modifier = modifier)
        return
    }

    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.lg, vertical = Spacing.xs),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Likivik patch: system status lines render as Telegram-style center
        // pills (compact, single-line, muted) instead of full-width text rows.
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
            tonalElevation = 0.dp,
        ) {
            Text(
                text = message.content,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = Spacing.xs),
            )
        }

        // Approval action buttons. Approve is a single-use "once" — there is
        // deliberately no session-wide or permanent allow, because nothing on
        // this screen shows what a standing allow would later authorize.
        val approvalInfo = message.approvalInfo
        if (approvalInfo != null) {
            Spacer(Modifier.height(8.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalButton(
                    onClick = { onRespondApproval(message.id, approvalInfo.privilegedBinding, "approve") },
                    enabled = !approvalInfo.isSubmitting,
                    modifier =
                        Modifier
                            .heightIn(min = 36.dp)
                            .testTag("approve_button"),
                    colors =
                        ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                        ),
                ) {
                    HermesSymbol(
                        icon = HermesIcon.Check,
                        contentDescription = null,
                        size = 16.dp,
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("Approve")
                }

                FilledTonalButton(
                    onClick = { onRespondApproval(message.id, approvalInfo.privilegedBinding, "deny") },
                    enabled = !approvalInfo.isSubmitting,
                    modifier =
                        Modifier
                            .heightIn(min = 36.dp)
                            .testTag("deny_button"),
                    colors =
                        ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                        ),
                ) {
                    HermesSymbol(
                        icon = HermesIcon.Close,
                        contentDescription = null,
                        size = 16.dp,
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("Deny")
                }

                // Withdraw the request entirely (typed `approval.cancel`).
                // Distinct from Deny, which is an answer the agent can adapt to.
                TextButton(
                    onClick = { onCancelApproval(message.id, approvalInfo.privilegedBinding) },
                    enabled = !approvalInfo.isSubmitting,
                    modifier =
                        Modifier
                            .heightIn(min = 36.dp)
                            .testTag("cancel_approval_button"),
                ) {
                    Text(stringResource(Res.string.chat_privileged_cancel))
                }
            }
        }
    }
}

/**
 * Cleanly parsed representation of a tool call, extracted from the
 * tool.complete JSON payload (which contains both args and result).
 */

@Composable
private fun CopyButton(
    visible: Boolean,
    textToCopy: String,
    onCopy: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + scaleIn(),
        exit = fadeOut() + scaleOut(),
        modifier = modifier,
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
            shadowElevation = 6.dp,
        ) {
            IconButton(
                onClick = {
                    scope.launch {
                        clipboard.setText(AnnotatedString(textToCopy))
                    }
                    onCopy()
                },
                modifier = Modifier.size(32.dp),
            ) {
                HermesSymbol(
                    icon = HermesIcon.ContentCopy,
                    contentDescription = stringResource(Res.string.content_desc_copy),
                    size = 16.dp,
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

/**
 * Build an AnnotatedString with search matches highlighted.
 */
private fun buildHighlightedString(
    text: String,
    query: String,
    isCurrentMatch: Boolean = false,
    statusColors: HermesStatusColors,
): AnnotatedString {
    val (highlightColor, highlightText) =
        if (isCurrentMatch) {
            statusColors.warning to statusColors.onWarning
        } else {
            statusColors.warningContainer to onColorFor(statusColors.warningContainer)
        }
    return buildAnnotatedString {
        var i = 0
        while (i < text.length) {
            val matchEnd = text.indexOf(query, i, ignoreCase = true)
            if (matchEnd == -1) {
                // No more matches — append the rest
                append(text.substring(i))
                i = text.length
            } else {
                // Append text before the match
                if (matchEnd > i) {
                    append(text.substring(i, matchEnd))
                }
                // Append the match highlighted
                withStyle(SpanStyle(background = highlightColor, color = highlightText)) {
                    append(text.substring(matchEnd, matchEnd + query.length))
                }
                i = matchEnd + query.length
            }
        }
    }
}

/**
 * Renders an attachment inline inside a chat bubble.
 * Images are displayed as thumbnails; other files show a compact card.
 */
@Composable
private fun InlineAttachment(
    attachment: Attachment,
    textColor: Color,
    onOpen: (Attachment) -> Unit = {},
    isOpening: Boolean = false,
    onImageClick: (ImageViewerModel) -> Unit = {},
) {
    val clickable = Modifier.clickable { onOpen(attachment) }
    if (attachment.isImage) {
        // Image / GIF attachment — show thumbnail with GIF badge & tap-to-play animation.
        com.m57.hermescontrol.ui.chat.components.HermesChatImage(
            url = attachment.uri,
            gatewayPath = attachment.gatewayPath,
            contentDescription = attachment.name,
            isGif = attachment.isGif,
            onClick = {
                onImageClick(
                    ImageViewerModel(
                        model = attachment.uri,
                        gatewayPath = attachment.gatewayPath,
                        name = attachment.name,
                        mimeType = if (attachment.isGif) "image/gif" else attachment.mimeType,
                    ),
                )
            },
        )
    } else {
        // Non-image file — show a card with file icon and name. Tapping fetches
        // the bytes (gateway-sourced) or opens the local URI.
        Surface(
            shape = MaterialTheme.shapes.small,
            color = textColor.copy(alpha = 0.1f),
            border = BorderStroke(1.dp, textColor.copy(alpha = 0.2f)),
            modifier = clickable,
        ) {
            Row(
                modifier = Modifier.padding(Spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (isOpening) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp).testTag("attachment_opening_${attachment.gatewayPath}"),
                        strokeWidth = 2.dp,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                HermesSymbol(
                    icon = HermesIcon.InsertDriveFile,
                    contentDescription = null,
                    size = 24.dp,
                    tint = textColor.copy(alpha = 0.8f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column {
                    Text(
                        text = attachment.name,
                        color = textColor,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = attachment.formattedSize,
                        color = textColor.copy(alpha = 0.6f),
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
        }
    }
}

// Extensions for backward compatibility with Gson API under kotlinx.serialization
