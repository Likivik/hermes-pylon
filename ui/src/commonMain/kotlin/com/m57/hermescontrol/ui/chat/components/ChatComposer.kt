package com.m57.hermescontrol.ui.chat.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.m57.hermescontrol.data.config.ComposerSendMode
import com.m57.hermescontrol.data.model.Attachment
import com.m57.hermescontrol.data.ws.CommandBlocklist
import com.m57.hermescontrol.data.ws.CommandCatalog
import com.m57.hermescontrol.generated.resources.Res
import com.m57.hermescontrol.generated.resources.chat_attach_remove_desc
import com.m57.hermescontrol.generated.resources.chat_input_placeholder_not_connected
import com.m57.hermescontrol.generated.resources.chat_input_placeholder_queue
import com.m57.hermescontrol.generated.resources.chat_input_placeholder_type_message
import com.m57.hermescontrol.generated.resources.chat_input_placeholder_waiting
import com.m57.hermescontrol.generated.resources.chat_send_desc
import com.m57.hermescontrol.theme.HermesCardBorder
import com.m57.hermescontrol.theme.LocalPylonType
import com.m57.hermescontrol.theme.Spacing
import com.m57.hermescontrol.ui.chat.ChatInputPolicy
import com.m57.hermescontrol.ui.chat.ComposerEnterAction
import com.m57.hermescontrol.ui.chat.ComposerEnterKeyPolicy
import com.m57.hermescontrol.ui.chat.SlashCompletionUi
import com.m57.hermescontrol.ui.icons.HermesIcon
import com.m57.hermescontrol.ui.icons.HermesSymbol
import com.m57.hermescontrol.ui.media.HermesRemoteImage
import com.m57.hermescontrol.util.BidiUtils
import org.jetbrains.compose.resources.stringResource

/**
 * The chat input bar with a two-row layout: input+send on top,
 * and a toolbar with attach/model chip/reasoning chip/mic below.
 */
@Composable
fun ChatInputBar(
    inputFieldValue: TextFieldValue,
    onInputChange: (TextFieldValue) -> Unit,
    onSend: () -> Unit,
    onMicTap: () -> Unit,
    isListening: Boolean,
    isAgentTyping: Boolean,
    isConnected: Boolean,
    isSessionReady: Boolean,
    commandCatalog: CommandCatalog,
    slashUsageCounts: Map<String, Int> = emptyMap(),
    pendingAttachments: List<Attachment> = emptyList(),
    onCameraTap: () -> Unit = {},
    onImageTap: () -> Unit = {},
    onFileTap: () -> Unit = {},
    onRemoveAttachment: (Int) -> Unit = {},
    onPreviewAttachment: (Attachment) -> Unit = {},
    // NEW: composer toolbar wiring
    currentSessionModel: String? = null,
    reasoningLevel: String? = null,
    canDisableReasoning: Boolean? = null,
    supportsReasoning: Boolean? = null,
    onModelTap: () -> Unit = {},
    onReasoningTap: (String?) -> Unit = {},
    glassModifier: Modifier = Modifier,
    sendKeyMode: ComposerSendMode = ComposerSendMode.ENTER_SENDS,
    slashCompletion: SlashCompletionUi = SlashCompletionUi(),
    onSlashAccept: (Int) -> Unit = {},
    onSlashMove: (Int) -> Unit = {},
    onSlashDismiss: () -> Unit = {},
) {
    // Allow sending while the agent is mid-turn or awaiting approval: the
    // gateway's prompt.submit busy-input policy queues it as the next turn
    // (tui_gateway/server.py:_handle_busy_submit), so the message is never
    // dropped. Slash commands were already allowed; regular prompts now are too.
    val canSend =
        ChatInputPolicy.canSend(
            inputFieldValue.text,
            pendingAttachments,
            isConnected,
            isSessionReady,
        )

    // Attachment menu state
    var showAttachmentMenu by remember { mutableStateOf(false) }
    var isFocused by remember { mutableStateOf(false) }

    AnimatedVisibility(
        visible = true,
        enter = slideInVertically(initialOffsetY = { it }),
        exit = slideOutVertically(targetOffsetY = { it }),
    ) {
        val glassed = glassModifier != Modifier
        Surface(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.xs, vertical = Spacing.xs)
                    .clip(MaterialTheme.shapes.large)
                    .then(glassModifier),
            shape = MaterialTheme.shapes.large,
            color = if (glassed) Color.Transparent else MaterialTheme.colorScheme.surface,
            border = HermesCardBorder(),
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
        ) {
            Column {
                // Commands hidden from the suggestion menu — desktop/CLI-only and
                // TUI-only commands that don't function on mobile (issue #574).
                // Single source of truth: CommandBlocklist.UNSUPPORTED, which is
                // also enforced at dispatch time (issue #576, deliverable #3).
                val hiddenSlashDisplay = CommandBlocklist.UNSUPPORTED
                val commandNames =
                    commandCatalog.pairs
                        .map { it[0] }
                        .filter { it.lowercase() !in hiddenSlashDisplay }

                androidx.compose.animation.AnimatedVisibility(
                    visible =
                        slashCompletion.isVisible ||
                            (inputFieldValue.text.startsWith("/") && !inputFieldValue.text.contains(" ")),
                    enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.expandVertically(),
                    exit = androidx.compose.animation.fadeOut() + androidx.compose.animation.shrinkVertically(),
                ) {
                    if (slashCompletion.isVisible) {
                        // Gateway-backed completion: richer than the local catalog
                        // (descriptions + kinds), with keyboard navigation.
                        androidx.compose.material3.Surface(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = ChatMetrics.FIELD_PADDING_H, vertical = Spacing.xs),
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            border =
                                BorderStroke(
                                    1.dp,
                                    MaterialTheme.colorScheme.outline.copy(alpha = 0.2f),
                                ),
                        ) {
                            LazyColumn(
                                modifier = Modifier.heightIn(max = 200.dp),
                            ) {
                                items(slashCompletion.items.size) { index ->
                                    val item = slashCompletion.items[index]
                                    DropdownMenuItem(
                                        text = {
                                            Column {
                                                Text(
                                                    item.display ?: item.text,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color =
                                                        if (index == slashCompletion.selectedIndex) {
                                                            MaterialTheme.colorScheme.primary
                                                        } else {
                                                            MaterialTheme.colorScheme.onSurface
                                                        },
                                                )
                                                item.meta?.let { meta ->
                                                    Text(
                                                        meta,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                    )
                                                }
                                            }
                                        },
                                        onClick = { onSlashAccept(index) },
                                    )
                                }
                            }
                        }
                    } else {
                        val filteredCommands =
                            ChatInputPolicy.sortSlashSuggestions(
                                commandNames.filter { it.startsWith(inputFieldValue.text, ignoreCase = true) },
                                slashUsageCounts,
                            )
                        if (filteredCommands.isNotEmpty()) {
                            androidx.compose.material3.Surface(
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = ChatMetrics.FIELD_PADDING_H, vertical = Spacing.xs),
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                border =
                                    BorderStroke(
                                        1.dp,
                                        MaterialTheme.colorScheme.outline.copy(alpha = 0.2f),
                                    ),
                            ) {
                                LazyColumn(
                                    modifier = Modifier.heightIn(max = 200.dp),
                                ) {
                                    items(filteredCommands, key = { it }) { cmd ->
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    cmd,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.primary,
                                                )
                                            },
                                            onClick = { onInputChange(ChatInputPolicy.commandFieldValue(cmd)) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Attachment preview chips
                AnimatedVisibility(
                    visible = pendingAttachments.isNotEmpty(),
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically(),
                ) {
                    LazyRow(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = ChatMetrics.FIELD_PADDING_H, vertical = Spacing.xs),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(
                            count = pendingAttachments.size,
                            key = { pendingAttachments[it].uri },
                        ) { index ->
                            val attachment = pendingAttachments[index]
                            AttachmentChip(
                                attachment = attachment,
                                onRemove = { onRemoveAttachment(index) },
                                onPreview = { onPreviewAttachment(attachment) },
                            )
                        }
                    }
                }

                // ── TOP ROW: Input field with embedded send button ──
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = Spacing.sm, vertical = Spacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val placeholderText =
                        when {
                            !isConnected -> {
                                stringResource(Res.string.chat_input_placeholder_not_connected)
                            }

                            ChatInputPolicy.showQueuePlaceholder(inputFieldValue.text, isAgentTyping) -> {
                                stringResource(Res.string.chat_input_placeholder_queue)
                            }

                            isAgentTyping -> {
                                stringResource(Res.string.chat_input_placeholder_waiting)
                            }

                            else -> {
                                stringResource(Res.string.chat_input_placeholder_type_message)
                            }
                        }

                    val ambientLayoutDirection = LocalLayoutDirection.current
                    val inputLayoutDirection =
                        remember(inputFieldValue.text, ambientLayoutDirection) {
                            BidiUtils.resolveLayoutDirection(inputFieldValue.text, fallback = ambientLayoutDirection)
                        }
                    val isInputRtl = inputLayoutDirection == LayoutDirection.Rtl

                    CompositionLocalProvider(LocalLayoutDirection provides inputLayoutDirection) {
                        BasicTextField(
                            value = inputFieldValue,
                            onValueChange = onInputChange,
                            modifier =
                                Modifier
                                    .weight(1f)
                                    .heightIn(min = ChatMetrics.FIELD_MIN_HEIGHT, max = ChatMetrics.FIELD_MAX_HEIGHT)
                                    .padding(vertical = Spacing.xs)
                                    .onFocusChanged { isFocused = it.isFocused }
                                    .onPreviewKeyEvent { event ->
                                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                        // While the gateway completion is visible it owns the
                                        // keyboard: navigation, accept, dismiss — Enter never sends.
                                        if (slashCompletion.isVisible) {
                                            when (event.key) {
                                                Key.DirectionUp -> {
                                                    onSlashMove(-1)
                                                    return@onPreviewKeyEvent true
                                                }
                                                Key.DirectionDown -> {
                                                    onSlashMove(1)
                                                    return@onPreviewKeyEvent true
                                                }
                                                Key.Tab -> {
                                                    onSlashAccept(slashCompletion.selectedIndex)
                                                    return@onPreviewKeyEvent true
                                                }
                                                Key.Escape -> {
                                                    onSlashDismiss()
                                                    return@onPreviewKeyEvent true
                                                }
                                                Key.Enter, Key.NumPadEnter -> {
                                                    onSlashAccept(slashCompletion.selectedIndex)
                                                    return@onPreviewKeyEvent true
                                                }
                                            }
                                        }
                                        if (event.key != Key.Enter && event.key != Key.NumPadEnter) {
                                            return@onPreviewKeyEvent false
                                        }
                                        val action =
                                            ComposerEnterKeyPolicy.resolve(
                                                text = inputFieldValue.text,
                                                mode = sendKeyMode,
                                                shift = event.isShiftPressed,
                                                ctrl = event.isCtrlPressed,
                                                meta = event.isMetaPressed,
                                                alt = event.isAltPressed,
                                                composing = inputFieldValue.composition != null,
                                            )
                                        when (action) {
                                            ComposerEnterAction.SEND -> {
                                                if (canSend) onSend()
                                                true
                                            }
                                            ComposerEnterAction.CONSUME -> true
                                            ComposerEnterAction.PASS_THROUGH -> false
                                        }
                                    }
                                    .testTag("chat_input"),
                            enabled = isConnected,
                            textStyle =
                                MaterialTheme.typography.bodyMedium.copy(
                                    color = MaterialTheme.colorScheme.onSurface,
                                    textAlign = if (isInputRtl) TextAlign.Right else TextAlign.Left,
                                    textDirection = if (isInputRtl) TextDirection.Rtl else TextDirection.Ltr,
                                ),
                            singleLine = false,
                            maxLines = 4,
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            decorationBox = { innerTextField ->
                                CompositionLocalProvider(LocalLayoutDirection provides ambientLayoutDirection) {
                                    Surface(
                                        shape = RoundedCornerShape(ChatMetrics.FIELD_RADIUS),
                                        border =
                                            BorderStroke(
                                                width = if (isFocused) 2.dp else 1.dp,
                                                color =
                                                    if (isFocused) {
                                                        MaterialTheme.colorScheme.primary
                                                    } else {
                                                        MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                                                    },
                                            ),
                                        color = MaterialTheme.colorScheme.surface,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Row(
                                            modifier =
                                                Modifier
                                                    .padding(
                                                        start = ChatMetrics.FIELD_PADDING_H,
                                                        end = Spacing.xs,
                                                        top = Spacing.sm,
                                                        bottom = Spacing.sm,
                                                    )
                                                    .fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Box(
                                                modifier = Modifier.weight(1f),
                                                contentAlignment =
                                                    if (isInputRtl) {
                                                        Alignment.CenterEnd
                                                    } else {
                                                        Alignment.CenterStart
                                                    },
                                            ) {
                                                CompositionLocalProvider(
                                                    LocalLayoutDirection provides inputLayoutDirection,
                                                ) {
                                                    if (inputFieldValue.text.isEmpty()) {
                                                        Text(
                                                            text = placeholderText,
                                                            style = MaterialTheme.typography.bodyMedium,
                                                            textAlign =
                                                                if (isInputRtl) {
                                                                    TextAlign.Right
                                                                } else {
                                                                    TextAlign.Left
                                                                },
                                                            color =
                                                                MaterialTheme.colorScheme.onSurfaceVariant.copy(
                                                                    alpha = 0.6f,
                                                                ),
                                                            modifier = Modifier.fillMaxWidth(),
                                                        )
                                                    }
                                                    innerTextField()
                                                }
                                            }

                                            // Send button INSIDE the field. Shown whenever a send is
                                            // possible — text typed OR an attachment pending (issue
                                            // #956): the old text-only gate hid the button entirely
                                            // for attachment-only sends.
                                            AnimatedContent(
                                                targetState = canSend,
                                                transitionSpec = {
                                                    (scaleIn(initialScale = 0.8f) + fadeIn())
                                                        .togetherWith(scaleOut(targetScale = 0.8f) + fadeOut())
                                                },
                                                label = "send_toggle",
                                            ) { showSend ->
                                                if (showSend) {
                                                    IconButton(
                                                        onClick = onSend,
                                                        enabled = canSend,
                                                        colors = IconButtonDefaults.filledTonalIconButtonColors(),
                                                        modifier =
                                                            Modifier
                                                                .size(36.dp)
                                                                .testTag("send_button"),
                                                    ) {
                                                        HermesSymbol(
                                                            icon = HermesIcon.Send,
                                                            contentDescription =
                                                                stringResource(
                                                                    Res.string.chat_send_desc,
                                                                ),
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            },
                        )
                    }
                }

                // ── BOTTOM ROW: Toolbar ──
                ComposerToolbar(
                    isConnected = isConnected,
                    currentSessionModel = currentSessionModel,
                    reasoningLevel = reasoningLevel,
                    isListening = isListening,
                    onAttachTap = { showAttachmentMenu = true },
                    onModelTap = onModelTap,
                    onReasoningSelected = onReasoningTap,
                    onMicTap = onMicTap,
                    modifier = Modifier.testTag("chat_composer_toolbar"),
                    canDisableReasoning = canDisableReasoning,
                    supportsReasoning = supportsReasoning,
                )

                // Attachment dropdown (anchored to the attach button in ComposerToolbar)
                // Shown overlaid at the toolbar level
                DropdownMenu(
                    expanded = showAttachmentMenu,
                    onDismissRequest = { showAttachmentMenu = false },
                ) {
                    DropdownMenuItem(
                        text = { Text("Camera") },
                        onClick = {
                            showAttachmentMenu = false
                            onCameraTap()
                        },
                        leadingIcon = {
                            Text(
                                text = "📷",
                                style = LocalPylonType.current.emojiMedium,
                            )
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Image") },
                        onClick = {
                            showAttachmentMenu = false
                            onImageTap()
                        },
                        leadingIcon = {
                            Text(
                                text = "🖼️",
                                style = LocalPylonType.current.emojiMedium,
                            )
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("File") },
                        onClick = {
                            showAttachmentMenu = false
                            onFileTap()
                        },
                        leadingIcon = {
                            Text(
                                text = "📄",
                                style = LocalPylonType.current.emojiMedium,
                            )
                        },
                    )
                }
            }
        }
    }
}

/**
 * Reusable attachment chip composable for showing a pending attachment
 * with a remove button.
 */
@Composable
private fun AttachmentChip(
    attachment: Attachment,
    onRemove: () -> Unit,
    onPreview: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val thumbnail = attachment.uri
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.small,
        tonalElevation = 2.dp,
    ) {
        Row(
            modifier = Modifier.padding(Spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (attachment.isImage) {
                HermesRemoteImage(
                    url = thumbnail,
                    contentDescription = attachment.name,
                    modifier =
                        Modifier
                            .size(24.dp)
                            .clip(MaterialTheme.shapes.extraSmall)
                            .clickable(onClick = onPreview),
                )
                Spacer(modifier = Modifier.width(4.dp))
            } else {
                HermesSymbol(
                    icon = HermesIcon.InsertDriveFile,
                    contentDescription = attachment.name,
                    size = 24.dp,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.width(4.dp))
            }
            Text(
                text = attachment.name,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 120.dp),
            )
            Spacer(modifier = Modifier.width(4.dp))
            IconButton(onClick = onRemove, modifier = Modifier.size(18.dp)) {
                HermesSymbol(
                    icon = HermesIcon.Close,
                    contentDescription = stringResource(Res.string.chat_attach_remove_desc),
                    size = 14.dp,
                )
            }
        }
    }
}
