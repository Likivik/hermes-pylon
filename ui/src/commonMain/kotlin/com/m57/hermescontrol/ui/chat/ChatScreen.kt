// Modified from Hy4ri/hermes-mobile for this fork; see NOTICE.

package com.m57.hermescontrol.ui.chat

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.m57.hermescontrol.HistoryScreen
import com.m57.hermescontrol.NavigationController
import com.m57.hermescontrol.SettingsScreen
import com.m57.hermescontrol.data.local.AuthManager
import com.m57.hermescontrol.data.local.AuthSessionState
import com.m57.hermescontrol.data.local.rememberPreferencesStore
import com.m57.hermescontrol.data.model.capabilitiesFor
import com.m57.hermescontrol.data.ws.ConnectionStatus
import com.m57.hermescontrol.data.ws.HermesWsClient
import com.m57.hermescontrol.generated.resources.Res
import com.m57.hermescontrol.generated.resources.chat_camera_error
import com.m57.hermescontrol.generated.resources.chat_mic_listening
import com.m57.hermescontrol.generated.resources.chat_model_confirm_action
import com.m57.hermescontrol.generated.resources.chat_model_confirm_title
import com.m57.hermescontrol.generated.resources.chat_model_picker_title
import com.m57.hermescontrol.generated.resources.chat_model_picker_title_current
import com.m57.hermescontrol.generated.resources.chat_terminal_backend_content_description
import com.m57.hermescontrol.generated.resources.common_cancel
import com.m57.hermescontrol.generated.resources.common_save
import com.m57.hermescontrol.generated.resources.stt_not_available
import com.m57.hermescontrol.generated.resources.stt_permission_denied
import com.m57.hermescontrol.theme.ChatFontScale
import com.m57.hermescontrol.theme.LocalHermesStatusColors
import com.m57.hermescontrol.theme.Radius
import com.m57.hermescontrol.theme.Spacing
import com.m57.hermescontrol.ui.chat.components.ChatConnectionBanner
import com.m57.hermescontrol.ui.chat.components.ChatInputBar
import com.m57.hermescontrol.ui.chat.components.ChatLifecycleEffects
import com.m57.hermescontrol.ui.chat.components.ChatLoadingOverlay
import com.m57.hermescontrol.ui.chat.components.ChatMessageList
import com.m57.hermescontrol.ui.chat.components.ChatMetrics
import com.m57.hermescontrol.ui.chat.components.ChatScrollToBottomFab
import com.m57.hermescontrol.ui.chat.components.ChatSearchBar
import com.m57.hermescontrol.ui.chat.components.ChatTimelineNoPrefetchStrategy
import com.m57.hermescontrol.ui.chat.components.ChatTopBarActions
import com.m57.hermescontrol.ui.chat.components.CheckpointsSheet
import com.m57.hermescontrol.ui.chat.components.ContextBreakdownSheet
import com.m57.hermescontrol.ui.chat.components.ReactionHeartsOverlay
import com.m57.hermescontrol.ui.chat.components.ReloginDialog
import com.m57.hermescontrol.ui.chat.components.StickySubagentBar
import com.m57.hermescontrol.ui.chat.components.SubagentInspectionSheet
import com.m57.hermescontrol.ui.chat.components.rememberChatScrollController
import com.m57.hermescontrol.ui.chat.components.tailContentKey
import com.m57.hermescontrol.ui.chat.input.rememberChatInputLaunchers
import com.m57.hermescontrol.ui.chat.rail.RailEvent
import com.m57.hermescontrol.ui.chat.rail.RailUiModel
import com.m57.hermescontrol.ui.chat.rail.SessionRail
import com.m57.hermescontrol.ui.common.AutoScrollingTitleText
import com.m57.hermescontrol.ui.common.CloseOnBackHandler
import com.m57.hermescontrol.ui.common.CredentialWarningBanner
import com.m57.hermescontrol.ui.common.HermesScreenChrome
import com.m57.hermescontrol.ui.common.NavIcon
import com.m57.hermescontrol.ui.common.PylonTopBar
import com.m57.hermescontrol.ui.common.SecureGatewayMediaPlayer
import com.m57.hermescontrol.ui.common.rememberHermesGlassModifier
import com.m57.hermescontrol.ui.model.components.ModelPickerDialog
import com.m57.hermescontrol.ui.plugins.WardenPromptHost
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

private const val SESSION_SYNC_INTERVAL_MS = 5_000L

/**
 * Chat screen — the primary conversation surface of Hermes Control.
 *
 * This file is a thin compositor that delegates all UI rendering to focused
 * composable components under `ui/chat/components/`. See issue #621 for the
 * rationale behind the split and the full file→content mapping.
 *
 * The original 2,267-line god file was split into 11 single-purpose files;
 * this entry point handles only state hoisting, scaffold wiring, and the
 * remembered launchers that need to be activity-scoped.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChatScreen(
    viewModel: ChatViewModel,
    modifier: Modifier = Modifier,
    onOpenDrawer: (() -> Unit)? = null,
    sessionId: String? = null,
) {
    DisposableEffect(viewModel) {
        onDispose(viewModel::closeMediaPlayer)
    }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val slashCompletion by viewModel.slashCompletionState.collectAsStateWithLifecycle()
    val subagentRoster by viewModel.subagentRoster.collectAsStateWithLifecycle()
    val subagentNotice by viewModel.subagentNotice.collectAsStateWithLifecycle()
    val streamingState by viewModel.streamingState.collectAsStateWithLifecycle()
    val currentModelCapabilities =
        remember(state.currentSessionModel, state.modelPickerProviders) {
            state.modelPickerProviders.capabilitiesFor(
                state.currentSessionModel,
            )
        }
    val credentialWarning by HermesWsClient.credentialWarning.collectAsStateWithLifecycle()
    val visibleCredentialWarning =
        actionableCredentialWarning(
            warning = credentialWarning,
            currentSessionModel = state.currentSessionModel,
            providers = state.modelPickerProviders,
            inventoryResolved = state.modelInventoryResolved,
        )
    // Transcript visibility is a display choice, so it is read here and handed to the list. The list
    // keeps every message; the item decides whether it draws anything.
    val chatPrefs by AuthManager.chatPrefsFlow.collectAsState()
    // Owned at screen scope and keyed per session: a session switch starts from a fresh state at
    // index 0 (the bottom edge of the reverse timeline), so no scroll command is needed on open.
    // Returning to a previously visited session restores its saved position.
    val listState =
        rememberSaveable(state.currentSessionId, saver = LazyListState.Saver) {
            LazyListState(
                prefetchStrategy = ChatTimelineNoPrefetchStrategy,
            )
        }
    val scrollScope = rememberCoroutineScope()
    val scrollController = rememberChatScrollController(listState, scrollScope)
    var isOlderPagingArmed by remember(state.currentSessionId) { mutableStateOf(false) }

    // Periodic session sync is the fallback poll only: it runs while the WS is down. While the socket is
    // up, live events paint the tail and a reconnect triggers one key-addressed catch-up read instead.
    LaunchedEffect(state.currentSessionId, state.connectionStatus) {
        if (state.currentSessionId == null || state.connectionStatus == ConnectionStatus.CONNECTED) {
            return@LaunchedEffect
        }
        while (true) {
            delay(SESSION_SYNC_INTERVAL_MS)
            viewModel.syncCurrentSession()
        }
    }

    // Reconnect catch-up hook (D4): a transition into CONNECTED runs one after-key read.
    LaunchedEffect(state.connectionStatus) {
        viewModel.onConnectionStatusChanged()
    }

    // Arm + trigger older-message paging when the user scrolls near the visual top of the timeline.
    // In the reverse layout the visual top is the far end of the list: its forward index is the
    // distance from the end. Older pages append there, so no anchor capture/restore is needed —
    // visible rows keep their indices and offsets.
    LaunchedEffect(listState, state.currentSessionId, state.hasOlderMessages, state.isLoadingOlder) {
        if (!state.hasOlderMessages || state.isLoadingOlder) return@LaunchedEffect
        snapshotFlow {
            chatTimelineForwardIndex(
                reverseIndex = listState.firstVisibleItemIndex,
                totalItemsCount = listState.layoutInfo.totalItemsCount,
            )
        }
            .distinctUntilChanged()
            .collectLatest { topDistance ->
                if (topDistance > 2) {
                    isOlderPagingArmed = true
                } else if (isOlderPagingArmed) {
                    viewModel.loadOlderMessages()
                }
            }
    }

    // Tail growth: request the bottom edge only while the live position is exactly at the bottom.
    // Runs in a SideEffect (after composition, before measure) so the pending scroll lands on the
    // same measure pass that places the new tail row.
    val tailKey =
        tailContentKey(
            messages = state.messages,
            streamingMessage = streamingState.streamingMessage,
            isThinking = streamingState.isThinking,
            subagentIndicators = state.subagentIndicators,
            todos = state.todos,
            clarifyRequest = state.clarifyRequest,
        )
    SideEffect { scrollController.onTailChanged(tailKey) }

    // Scroll to the current search match. Message indices map to reverse-timeline indices through
    // ChatTimeline, so tail rows (clarify, thinking, streaming) never skew the target.
    LaunchedEffect(
        state.isSearchActive,
        state.currentSearchMatchIndex,
        state.searchMatchIndices,
        state.messages.size,
        streamingState.streamingMessage != null,
        streamingState.isThinking,
        state.clarifyRequest != null,
    ) {
        if (state.isSearchActive &&
            state.currentSearchMatchIndex >= 0 &&
            state.currentSearchMatchIndex < state.searchMatchIndices.size &&
            state.messages.isNotEmpty()
        ) {
            val messageIndex =
                state.searchMatchIndices[state.currentSearchMatchIndex].coerceIn(0, state.messages.lastIndex)
            scrollController.jumpToItem(
                chatTimelineIndexForMessage(
                    messageIndex = messageIndex,
                    messageCount = state.messages.size,
                    hasStreamingMessage = streamingState.streamingMessage != null,
                    isThinking = streamingState.isThinking,
                    hasClarifyRequest = state.clarifyRequest != null,
                ),
            )
        }
    }
    // Report bottom-follow to the ViewModel: while following the bottom the newest key is the seen
    // anchor, so unread (derived from it) stays zero; scrolled up, new rows count as unread.
    LaunchedEffect(state.messages.lastOrNull()?.key, scrollController.isFollowingBottom) {
        if (scrollController.isFollowingBottom) {
            viewModel.markTranscriptSeen()
        }
    }
    val showScrollToBottom by remember {
        derivedStateOf {
            scrollController.showFab(state.messages.isNotEmpty())
        }
    }
    var inputFieldValue by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(""))
    }
    LaunchedEffect(state.pendingPrefillText) {
        state.pendingPrefillText?.let { prefill ->
            inputFieldValue = ChatInputPolicy.commandFieldValue(prefill)
            viewModel.consumePendingPrefill()
        }
    }
    var lastAnimatedMessageId by rememberSaveable { mutableStateOf<String?>(null) }
    var showReloginDialog by rememberSaveable { mutableStateOf(false) }
    var showSubagentInspectionSheet by rememberSaveable { mutableStateOf(false) }
    var viewingImage by rememberSaveable { mutableStateOf<ImageViewerModel?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(showSubagentInspectionSheet) {
        if (showSubagentInspectionSheet) viewModel.refreshSubagentRoster()
    }
    LaunchedEffect(subagentNotice) {
        subagentNotice?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearSubagentNotice()
        }
    }
    LaunchedEffect(state.overlays.sessionNotice) {
        state.overlays.sessionNotice?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearSessionNotice()
        }
    }
    val isDark = isSystemInDarkTheme()
    val darkChrome = MaterialTheme.colorScheme.surface.luminance() < 0.5f

    LaunchedEffect(state.openHistoryRequested) {
        if (state.openHistoryRequested) {
            NavigationController.navigateTo(HistoryScreen)
            viewModel.consumeOpenHistoryRequest()
        }
    }

    val micListeningPrompt = stringResource(Res.string.chat_mic_listening)
    val sttNotAvailableMsg = stringResource(Res.string.stt_not_available)
    val sttPermissionDeniedMsg = stringResource(Res.string.stt_permission_denied)

    val cameraErrorMsg = stringResource(Res.string.chat_camera_error)

    // Speech, file picking and the camera live behind one platform seam, so this
    // screen only decides what to do with the results.
    val chatInput =
        rememberChatInputLaunchers(
            listeningPrompt = micListeningPrompt,
            unavailableMessage = sttNotAvailableMsg,
            permissionDeniedMessage = sttPermissionDeniedMsg,
            cameraErrorMessage = cameraErrorMsg,
            onSpeechText = { spoken ->
                val merged =
                    if (inputFieldValue.text.isBlank()) {
                        spoken
                    } else {
                        "${inputFieldValue.text} $spoken"
                    }
                inputFieldValue = ChatInputPolicy.commandFieldValue(merged)
            },
            onFilesPicked = { picked -> viewModel.addAttachments(picked.take(MAX_PENDING_ATTACHMENTS)) },
            onPhotoTaken = { photo ->
                viewModel.addAttachment(photo.uri, photo.name, photo.mimeType, photo.size)
            },
            onError = { message -> scrollScope.launch { snackbarHostState.showSnackbar(message) } },
        )
    val isListening = chatInput.isListening

    // Lifecycle effects, permissions, session switching, auto-scroll, errors
    ChatLifecycleEffects(
        sessionId = sessionId,
        connectionStatus = state.connectionStatus,
        errorMessage = state.errorMessage,
        backgroundCompleteMessage = state.backgroundCompleteMessage,
        openError = state.openError,
        sudoPrompt = state.sudoPrompt,
        secretPrompt = state.secretPrompt,
        vaultPrompt = state.vaultPrompt,
        snackbarHostState = snackbarHostState,
        viewModel = viewModel,
    )

    WardenPromptHost()

    HermesScreenChrome(
        modifier = modifier,
        snackbarHost = {
            SnackbarHost(snackbarHostState) { data ->
                Snackbar(
                    snackbarData = data,
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        },
    ) { hazeState ->
        val glassModifier = rememberHermesGlassModifier(hazeState)
        // Innermost handler, so back closes search before the drawer or the screen.
        CloseOnBackHandler(enabled = state.isSearchActive) { viewModel.clearSearch() }
        // Likivik patch: Telegram-style session rail on the leading edge.
        val railMeta by viewModel.railMeta.collectAsState()
        var editingSessionId by remember { mutableStateOf<String?>(null) }
        // The rail is not a wide-window affordance any more: it is composed at every width, phone
        // included. The rail occupies 78 dp (64 dp surface plus a 7 dp transparent gutter), so a
        // 360 dp phone keeps 282 dp of transcript.
        val railModel =
            RailUiModel(
                rows = state.rail.rows,
                currentSessionId = state.currentSessionId,
                revealRequest = state.rail.revealRequest,
                railMeta = railMeta,
                status = state.railStatus,
                preferences = state.rail.preferences,
                projects = state.rail.projectOptions,
                sources = state.rail.railSources,
            )
        val onRailEvent: (RailEvent) -> Unit = { event ->
            when (event) {
                is RailEvent.Switch -> viewModel.switchSession(event.sessionId)
                is RailEvent.TogglePin -> viewModel.togglePinSession(event.sessionId)
                is RailEvent.Delete -> viewModel.deleteActiveRailSession(event.sessionId)
                is RailEvent.Edit -> editingSessionId = event.sessionId
                is RailEvent.ToggleProject -> viewModel.toggleProjectExpanded(event.projectId)
                is RailEvent.ToggleOld -> viewModel.toggleOldSection(event.projectId)
                is RailEvent.LoadMore -> viewModel.loadMoreProject(event.projectId, event.cursor)
                RailEvent.ExpandAll -> viewModel.expandAllProjects()
                RailEvent.CollapseAll -> viewModel.collapseAllProjects()
                is RailEvent.SetGroupOrder -> viewModel.setRailGroupOrder(event.order)
                is RailEvent.SetSessionOrder -> viewModel.setRailSessionOrder(event.order)
                is RailEvent.SetPinnedOnly -> viewModel.setRailPinnedOnly(event.pinnedOnly)
                is RailEvent.SetSource -> viewModel.setRailSource(event.source)
                is RailEvent.SetProjectFilter -> viewModel.setRailProjectFilter(event.selectedProjects)
                RailEvent.Retry -> viewModel.refreshSessions()
                RailEvent.SignIn -> AuthSessionState.requireSignIn()
            }
        }
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .imePadding(),
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.surface),
                )
                // One layout pass owns the transcript geometry: top chrome (bar + banners),
                // composer and rail are measured inside SubcomposeLayout and the middle
                // paddings handed to the list in the same pass. No frame ever lays out with
                // zero insets, and nothing reads a previous frame's measured height.
                ChatScreenLayout(
                    modifier = Modifier.fillMaxSize(),
                    topBar = {
                        PylonTopBar(
                            title = {
                                if (state.isSearchActive) {
                                    ChatSearchBar(
                                        searchQuery = state.searchQuery,
                                        onQueryChange = { viewModel.setSearchQuery(it) },
                                        searchMatchCount = state.searchMatchIndices.size,
                                        currentMatchIndex = state.currentSearchMatchIndex,
                                        onNavigateUp = { viewModel.navigateSearchMatch(-1) },
                                        onNavigateDown = { viewModel.navigateSearchMatch(1) },
                                        onClose = { viewModel.clearSearch() },
                                    )
                                } else {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        AutoScrollingTitleText(
                                            text = state.chatTitle,
                                            modifier = Modifier.testTag("chat_title"),
                                            wrapContent = true,
                                            style =
                                                MaterialTheme.typography.titleMedium.copy(
                                                    fontWeight = FontWeight.SemiBold,
                                                ),
                                        )
                                        if (!state.isConnected) {
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Box(
                                                modifier =
                                                    Modifier
                                                        .size(10.dp)
                                                        .clip(CircleShape)
                                                        .background(LocalHermesStatusColors.current.error),
                                            )
                                        }
                                        val terminalBackend = state.terminalBackend
                                        if (!terminalBackend.isNullOrBlank() &&
                                            !terminalBackend.equals("local", ignoreCase = true)
                                        ) {
                                            val terminalBackendDescription =
                                                stringResource(
                                                    Res.string.chat_terminal_backend_content_description,
                                                    terminalBackend,
                                                )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Surface(
                                                shape = RoundedCornerShape(Radius.small),
                                                color = MaterialTheme.colorScheme.surfaceVariant,
                                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                            ) {
                                                Text(
                                                    text = terminalBackend,
                                                    modifier =
                                                        Modifier
                                                            .padding(horizontal = Spacing.xs, vertical = 1.dp)
                                                            .semantics {
                                                                contentDescription = terminalBackendDescription
                                                            },
                                                    style = MaterialTheme.typography.labelSmall,
                                                    maxLines = 1,
                                                )
                                            }
                                        }
                                    }
                                }
                            },
                            navigationIcon = NavIcon.Menu(onOpenDrawer ?: {}),
                            actions = {
                                if (!state.isSearchActive) {
                                    ChatTopBarActions(
                                        isRefreshing = state.railRefreshing,
                                        onNewSession = { viewModel.createNewSession() },
                                        onSearch = { viewModel.toggleSearch() },
                                        onRefresh = { viewModel.refreshSessions() },
                                        onOpenSettings = { NavigationController.pushTo(SettingsScreen) },
                                        onOpenContext = viewModel::openContextBreakdown,
                                        onOpenCheckpoints = viewModel::openCheckpoints,
                                    )
                                }
                            },
                            modifier = Modifier,
                            glassModifier = glassModifier,
                            glassed = true,
                            centerTitle = !state.isSearchActive,
                            fullBleed = false,
                        )
                    },
                    topBanners = {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            ChatConnectionBanner(
                                connectionStatus = state.connectionStatus,
                                onReconnect = viewModel::reconnect,
                                onReloginClick = { showReloginDialog = true },
                            )

                            visibleCredentialWarning?.let { warning ->
                                CredentialWarningBanner(
                                    warning = warning,
                                    onFix = { NavigationController.navigateTo(com.m57.hermescontrol.ProvidersScreen) },
                                    onDismiss = { HermesWsClient.clearCredentialWarning() },
                                )
                            }

                            StickySubagentBar(
                                indicators = state.subagentIndicators,
                                todos = state.todos,
                                onClick = {
                                    showSubagentInspectionSheet = true
                                    scrollController.resumeFollowing()
                                },
                            )
                        }
                    },
                    bottomBar = {
                        ChatFontScale {
                            ChatInputBar(
                                inputFieldValue = inputFieldValue,
                                onInputChange = {
                                    inputFieldValue = it
                                    viewModel.onComposerTextChanged(it.text)
                                },
                                onSend = {
                                    if (viewModel.sendMessage(inputFieldValue.text)) {
                                        inputFieldValue = TextFieldValue("")
                                        // Jump to bottom after send (serialized through the controller).
                                        scrollController.userSent()
                                    }
                                },
                                onMicTap = { chatInput.startSpeechInput() },
                                isListening = isListening,
                                isAgentTyping = state.isAgentTyping,
                                isConnected = state.isConnected,
                                isSessionReady = state.isSessionReady,
                                commandCatalog = state.commandCatalog,
                                slashUsageCounts = state.slashUsageCounts,
                                pendingAttachments = state.pendingAttachments,
                                onCameraTap = { chatInput.takePhoto() },
                                onImageTap = { chatInput.pickFiles() },
                                onFileTap = { chatInput.pickFiles() },
                                onRemoveAttachment = viewModel::removeAttachment,
                                onPreviewAttachment = { attachment ->
                                    viewingImage =
                                        ImageViewerModel(
                                            model = attachment.uri,
                                            name = attachment.name,
                                            mimeType = attachment.mimeType,
                                        )
                                },
                                // Composer toolbar wiring (PR 1)
                                currentSessionModel = state.currentSessionModel,
                                reasoningLevel = state.reasoningLevel,
                                canDisableReasoning =
                                    currentModelCapabilities?.can_disable_reasoning,
                                supportsReasoning = currentModelCapabilities?.reasoning,
                                onModelTap = { viewModel.openModelPicker() },
                                onReasoningTap = { level -> viewModel.setReasoningLevel(level) },
                                glassModifier = glassModifier,
                                sendKeyMode = chatPrefs.sendMode,
                                slashCompletion = slashCompletion,
                                onSlashAccept = { index ->
                                    viewModel.acceptSlashCompletion(index)?.let { accepted ->
                                        inputFieldValue =
                                            TextFieldValue(
                                                text = accepted.text,
                                                selection = TextRange(accepted.cursor),
                                            )
                                    }
                                },
                                onSlashMove = viewModel::moveSlashSelection,
                                onSlashDismiss = viewModel::dismissSlashCompletion,
                            )
                        }
                    },
                    transcript = { insets ->
                        Box(
                            modifier =
                                Modifier
                                    .fillMaxSize()
                                    .hazeSource(hazeState)
                                    .padding(start = RailGutter),
                        ) {
                            // Likivik patch: status pill as an overlay on the message list,
                            // NOT in the column flow — so it floats over the messages and
                            // never reflows/bumps the list when it appears or dismisses.
                            androidx.compose.runtime.remember(state.statusPill) {
                                state.statusPill
                            }?.let { pill ->
                                Box(
                                    modifier =
                                        Modifier
                                            .align(Alignment.TopCenter)
                                            .fillMaxWidth()
                                            .padding(
                                                start = Spacing.md,
                                                end = Spacing.md,
                                                top = insets.top + Spacing.xs,
                                                bottom = Spacing.xs,
                                            ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.9f),
                                        tonalElevation = 1.dp,
                                    ) {
                                        Text(
                                            text = pill,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = Spacing.xs),
                                        )
                                    }
                                }
                            }
                            // A failed refresh keeps the transcript and says so. Never blank, never silent.
                            state.staleSince?.let {
                                Surface(
                                    modifier =
                                        Modifier.align(
                                            Alignment.TopCenter,
                                        ).padding(top = insets.top + Spacing.xs),
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.95f),
                                    tonalElevation = 1.dp,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(start = 12.dp, end = 4.dp),
                                    ) {
                                        Text(
                                            text = "Out of date",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        TextButton(onClick = { viewModel.retryHistory() }) {
                                            Text(
                                                text = "Retry",
                                                style = MaterialTheme.typography.labelSmall,
                                            )
                                        }
                                    }
                                }
                            }
                            ChatFontScale {
                                ChatMessageList(
                                    messages = state.messages,
                                    streamingMessage = streamingState.streamingMessage,
                                    isThinking = streamingState.isThinking,
                                    thinkingText = streamingState.thinkingText,
                                    isSearchActive = state.isSearchActive,
                                    searchQuery = state.searchQuery,
                                    currentSearchMatchIndex = state.currentSearchMatchIndex,
                                    searchMatchIndices = state.searchMatchIndices,
                                    typingEffectEnabled = state.typingEffectEnabled,
                                    typingEffectDelayMs = state.typingEffectDelayMs,
                                    isLoading = state.isLoading,
                                    isLoadingOlder = state.isLoadingOlder,
                                    isDark = isDark,
                                    listState = listState,
                                    lastAnimatedMessageId = lastAnimatedMessageId,
                                    onLastAnimatedMessageIdChange = { lastAnimatedMessageId = it },
                                    onRespondApproval = viewModel::respondToApproval,
                                    onCancelApproval = viewModel::cancelApproval,
                                    onRetryPrompt = { messageId -> viewModel.retryPrompt(messageId) },
                                    onOpenAttachment = viewModel::openAttachment,
                                    openingAttachmentPath = state.openingAttachmentPath,
                                    chatPrefs = chatPrefs,
                                    clarifyRequest = state.clarifyRequest,
                                    onRespondClarify = viewModel::respondToClarifyBatch,
                                    onDismissClarify = viewModel::dismissClarify,
                                    onImageClick = { viewingImage = it },
                                    contentPadding =
                                        PaddingValues(
                                            top = insets.top + ChatMetrics.LIST_VERTICAL_CONTENT_PADDING,
                                            bottom = insets.bottom + ChatMetrics.LIST_VERTICAL_CONTENT_PADDING,
                                        ),
                                )
                            }

                            // The blocking overlay means "not connected yet". A history load on a live
                            // socket is not a connection problem: it gets a hairline bar instead of a
                            // full-screen card, so switching sessions no longer blanks the screen.
                            ChatLoadingOverlay(isLoading = !state.isConnected && !state.hasConnectedOnce)
                            if (state.isLoading && state.isConnected) {
                                LinearProgressIndicator(
                                    modifier =
                                        Modifier
                                            .align(Alignment.TopCenter)
                                            .padding(top = insets.top)
                                            .fillMaxWidth()
                                            .height(2.dp),
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }

                            // Scroll-to-bottom FAB (issue #682): shows while follow is
                            // paused and renders the unseen-message badge.
                            ChatScrollToBottomFab(
                                show = showScrollToBottom,
                                unreadCount = state.unreadCount,
                                onScrollToBottom = {
                                    scrollController.resumeFollowing()
                                    viewModel.markTranscriptSeen()
                                },
                                bottomPadding = insets.bottom,
                            )

                            // Reaction hearts animation (purely cosmetic — fades out
                            // automatically after the ViewModel clears the state)
                            key(state.reactionTriggerId) {
                                ReactionHeartsOverlay(
                                    reactionKind = state.reactionKind,
                                )
                            }
                        }
                    },
                    wash = { insets ->
                        // Surface wash inside the haze source above the messages: 50% theme surface
                        // flat through the status bar and top half of the pill, then an eased-in drop
                        // to zero at the pill's bottom edge. Blurred and sampled by the pill.
                        val statusBarHeight = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
                        val fadeStart = statusBarHeight + Spacing.xs + 24.dp
                        val fadeEnd = fadeStart + 24.dp
                        val tintTotal = if (insets.topBar > fadeEnd) insets.topBar else fadeEnd
                        val totalValue: Float = tintTotal.value
                        val startRatio: Float = fadeStart.value / totalValue
                        val fadeSpan: Float = fadeEnd.value - fadeStart.value
                        val spanRatio: Float = fadeSpan / totalValue
                        val p15: Float = startRatio + 0.15f * spanRatio
                        val p35: Float = startRatio + 0.35f * spanRatio
                        val p55: Float = startRatio + 0.55f * spanRatio
                        val p75: Float = startRatio + 0.75f * spanRatio
                        val endRatio: Float = startRatio + spanRatio
                        val wash = MaterialTheme.colorScheme.surface.copy(alpha = 0.60f)
                        val clear = MaterialTheme.colorScheme.surface.copy(alpha = 0f)
                        Box(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .height(tintTotal)
                                    .hazeSource(hazeState)
                                    .background(
                                        Brush.verticalGradient(
                                            colorStops =
                                                arrayOf(
                                                    0f to wash,
                                                    startRatio to wash,
                                                    p15 to wash.copy(alpha = 0.49f),
                                                    p35 to wash.copy(alpha = 0.40f),
                                                    p55 to wash.copy(alpha = 0.26f),
                                                    p75 to wash.copy(alpha = 0.14f),
                                                    endRatio to clear,
                                                    1f to clear,
                                                ),
                                        ),
                                    ),
                        )
                    },
                    rail = { insets ->
                        Box(
                            modifier =
                                Modifier
                                    .fillMaxSize()
                                    .padding(top = insets.top, bottom = insets.bottom),
                        ) {
                            SessionRail(
                                state = railModel,
                                onEvent = onRailEvent,
                                glassModifier = glassModifier,
                            )
                        }
                    },
                )
            }

            if (showReloginDialog) {
                ReloginDialog(
                    onDismiss = { showReloginDialog = false },
                    onRelogin = { username, password, onResult ->
                        viewModel.relogin(username, password, onResult)
                    },
                )
            }

            // In-session model picker — opens from the composer model chip or /model.
            if (state.showModelPicker) {
                ModelPickerDialog(
                    providers = state.modelPickerProviders,
                    title =
                        state.currentSessionModel?.let {
                            stringResource(Res.string.chat_model_picker_title_current, it)
                        } ?: stringResource(Res.string.chat_model_picker_title),
                    isLoading = state.modelPickerLoading && state.modelPickerProviders.isEmpty(),
                    pinnedModels = state.modelPickerPinned,
                    onPinToggle = { provider, model -> viewModel.togglePinModel(provider, model) },
                    onSelect = { provider, model ->
                        viewModel.sendSlashModel(provider, model)
                    },
                    onDismiss = { viewModel.closeModelPicker() },
                )
            }

            state.modelSwitchConfirmation?.let { confirmation ->
                AlertDialog(
                    onDismissRequest = viewModel::cancelModelSwitchConfirmation,
                    title = { Text(stringResource(Res.string.chat_model_confirm_title)) },
                    text = { Text(confirmation.message) },
                    confirmButton = {
                        TextButton(onClick = viewModel::confirmModelSwitch) {
                            Text(stringResource(Res.string.chat_model_confirm_action))
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = viewModel::cancelModelSwitchConfirmation) {
                            Text(stringResource(Res.string.common_cancel))
                        }
                    },
                )
            }

            if (showSubagentInspectionSheet) {
                SubagentInspectionSheet(
                    indicators = state.subagentIndicators,
                    todos = state.todos,
                    roster = subagentRoster,
                    onSteer = viewModel::steerSubagent,
                    onInterrupt = viewModel::interruptSubagent,
                    onDismiss = { showSubagentInspectionSheet = false },
                )
            }

            state.overlays.contextSheet?.let { sheet: ContextSheetUi ->
                ContextBreakdownSheet(
                    sheet = sheet,
                    onDismiss = viewModel::closeContextBreakdown,
                    onRetry = viewModel::retryContextBreakdown,
                    onCompress = { topic -> viewModel.compressContext(topic) },
                )
            }

            state.overlays.checkpointsSheet?.let { sheet: CheckpointsSheetUi ->
                CheckpointsSheet(
                    sheet = sheet,
                    onDismiss = viewModel::closeCheckpoints,
                    onDiff = viewModel::loadCheckpointDiff,
                    onRestore = viewModel::restoreCheckpoint,
                )
            }

            viewingImage?.let { image ->
                ImageViewerDialog(
                    image = image,
                    onDismiss = { viewingImage = null },
                )
            }

            state.mediaPlayerRequest?.let { request ->
                SecureGatewayMediaPlayer(
                    request = request,
                    onClose = viewModel::closeMediaPlayer,
                )
            }

            // Likivik patch: icon + name editor for a rail session (long-press → Edit).
            editingSessionId?.let { sessionId ->
                RailEditDialog(
                    currentName = state.sessions.find { it.id == sessionId }?.title ?: "",
                    currentIcon = railMeta[sessionId]?.icon,
                    onDismiss = { editingSessionId = null },
                    onSave = { icon, name ->
                        editingSessionId = null
                        viewModel.renameSession(sessionId, name, icon)
                    },
                )
            }
        }
    }
}

private val RailGutter = 78.dp

// Likivik patch: rail session icon + name editor (long-press a rail chip → Edit).
@Composable
private fun RailEditDialog(
    currentName: String,
    currentIcon: String?,
    onDismiss: () -> Unit,
    onSave: (icon: String?, name: String) -> Unit,
) {
    val prefs = rememberPreferencesStore()
    var name by remember { mutableStateOf(currentName) }
    var icon by remember { mutableStateOf(currentIcon ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Session icon & name") },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Short name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("rename_field"),
                )
                Spacer(Modifier.height(12.dp))
                Text("Icon", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(6.dp))
                // Likivik patch: full Telegram-style emoji picker (search, tabs,
                // recents) backed by Org.Kodein.Emoji.
                EmojiPickerSection(selected = icon, onSelect = { icon = it })
                Spacer(Modifier.height(8.dp))
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = if (icon.isEmpty()) "No icon — auto letter" else "Icon: $icon",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (currentIcon != null || icon.isNotEmpty()) {
                        TextButton(onClick = { icon = "" }) {
                            Text("No icon")
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (icon.isNotEmpty()) storeRecentIcon(prefs, icon)
                    onSave(icon, name)
                },
            ) { Text(stringResource(Res.string.common_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(Res.string.common_cancel)) }
        },
    )
}
