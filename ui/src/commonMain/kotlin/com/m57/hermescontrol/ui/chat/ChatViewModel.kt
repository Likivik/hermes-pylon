// Modified from Hy4ri/hermes-mobile for this fork; see NOTICE.

package com.m57.hermescontrol.ui.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.m57.hermescontrol.AppEnvironment
import com.m57.hermescontrol.data.edge.GatewayAction
import com.m57.hermescontrol.data.edge.GatewayError
import com.m57.hermescontrol.data.edge.GatewayPolicy
import com.m57.hermescontrol.data.local.AuthDefaults
import com.m57.hermescontrol.data.local.AuthSessionState
import com.m57.hermescontrol.data.local.AuthStore
import com.m57.hermescontrol.data.local.PreferencesStore
import com.m57.hermescontrol.data.local.SlashUsageStore
import com.m57.hermescontrol.data.local.authStore
import com.m57.hermescontrol.data.model.Attachment
import com.m57.hermescontrol.data.model.AttachmentSource
import com.m57.hermescontrol.data.model.ModelProvider
import com.m57.hermescontrol.data.model.PinnedModel
import com.m57.hermescontrol.data.remote.AuthPayloads
import com.m57.hermescontrol.data.remote.NetworkResult
import com.m57.hermescontrol.data.remote.attachmentReader
import com.m57.hermescontrol.data.remote.mediaStore
import com.m57.hermescontrol.data.remote.safeApiCall
import com.m57.hermescontrol.data.session.ActiveSessionHolder
import com.m57.hermescontrol.data.ws.CommandBlocklist
import com.m57.hermescontrol.data.ws.ConnectionBinding
import com.m57.hermescontrol.data.ws.ConnectionStatus
import com.m57.hermescontrol.data.ws.HermesWsClient
import com.m57.hermescontrol.data.ws.JsonRpcError
import com.m57.hermescontrol.data.ws.PrivilegedRequestBinding
import com.m57.hermescontrol.data.ws.ProjectTree
import com.m57.hermescontrol.data.ws.ProjectTreeClient
import com.m57.hermescontrol.data.ws.ProjectTreeRepository
import com.m57.hermescontrol.data.ws.ProjectTreeState
import com.m57.hermescontrol.data.ws.ServerRequestBinding
import com.m57.hermescontrol.data.ws.WsEvent
import com.m57.hermescontrol.data.ws.WsMethods
import com.m57.hermescontrol.data.ws.rpc.ApprovalRespondParams
import com.m57.hermescontrol.data.ws.rpc.ClarifyRespondParams
import com.m57.hermescontrol.data.ws.rpc.ConfigSetParams
import com.m57.hermescontrol.data.ws.rpc.InterruptParams
import com.m57.hermescontrol.data.ws.rpc.ReplayEpochStore
import com.m57.hermescontrol.data.ws.rpc.ServerFrames
import com.m57.hermescontrol.data.ws.rpc.SessionBranchParams
import com.m57.hermescontrol.data.ws.rpc.SessionCloseParams
import com.m57.hermescontrol.data.ws.rpc.SessionCreateParams
import com.m57.hermescontrol.data.ws.rpc.SessionDeleteParams
import com.m57.hermescontrol.data.ws.rpc.SessionListParams
import com.m57.hermescontrol.data.ws.rpc.SessionResumeParams
import com.m57.hermescontrol.data.ws.rpc.SessionTitleParams
import com.m57.hermescontrol.data.ws.rpc.WsContracts
import com.m57.hermescontrol.data.ws.rpc.generated.CommandDispatchParams
import com.m57.hermescontrol.data.ws.rpc.generated.CommandsCatalogParams
import com.m57.hermescontrol.data.ws.rpc.generated.FileAttachParams
import com.m57.hermescontrol.data.ws.rpc.generated.ImageAttachBytesParams
import com.m57.hermescontrol.data.ws.rpc.generated.RollbackDiffParams
import com.m57.hermescontrol.data.ws.rpc.generated.RollbackListParams
import com.m57.hermescontrol.data.ws.rpc.generated.RollbackRestoreParams
import com.m57.hermescontrol.data.ws.rpc.generated.SessionCompressParams
import com.m57.hermescontrol.data.ws.rpc.generated.SessionContextBreakdownParams
import com.m57.hermescontrol.data.ws.rpc.generated.SessionParams
import com.m57.hermescontrol.data.ws.rpc.generated.SlashExecParams
import com.m57.hermescontrol.data.ws.rpc.generated.SteerStatus
import com.m57.hermescontrol.data.ws.rpc.generated.SubagentIdParams
import com.m57.hermescontrol.data.ws.rpc.generated.SubagentSnapshot
import com.m57.hermescontrol.data.ws.rpc.generated.SubagentSteerParams
import com.m57.hermescontrol.data.ws.toAny
import com.m57.hermescontrol.generated.resources.Res
import com.m57.hermescontrol.generated.resources.attachment_error_access_denied
import com.m57.hermescontrol.generated.resources.attachment_error_missing_gateway_path
import com.m57.hermescontrol.generated.resources.attachment_error_not_found
import com.m57.hermescontrol.generated.resources.attachment_error_open
import com.m57.hermescontrol.generated.resources.attachment_error_session_expired
import com.m57.hermescontrol.generated.resources.attachment_error_too_large
import com.m57.hermescontrol.generated.resources.chat_model_confirm_default_message
import com.m57.hermescontrol.generated.resources.chat_model_switch_failed
import com.m57.hermescontrol.generated.resources.chat_model_switch_no_session
import com.m57.hermescontrol.generated.resources.chat_model_switch_session_changed
import com.m57.hermescontrol.generated.resources.chat_new_session_failed
import com.m57.hermescontrol.generated.resources.chat_privileged_not_acknowledged
import com.m57.hermescontrol.ui.chat.rail.RAIL_OLD_AFTER_SECONDS
import com.m57.hermescontrol.ui.chat.rail.RailGroupOrder
import com.m57.hermescontrol.ui.chat.rail.RailLoadStatus
import com.m57.hermescontrol.ui.chat.rail.RailPreferences
import com.m57.hermescontrol.ui.chat.rail.RailRevealRequest
import com.m57.hermescontrol.ui.chat.rail.RailSessionOrder
import com.m57.hermescontrol.ui.chat.rail.autoLoadProjects
import com.m57.hermescontrol.ui.chat.rail.defaultExpandedProjectIds
import com.m57.hermescontrol.ui.chat.rail.expandOwner
import com.m57.hermescontrol.ui.chat.rail.loadRailOldExpanded
import com.m57.hermescontrol.ui.chat.rail.loadRailPreferences
import com.m57.hermescontrol.ui.chat.rail.ownerProject
import com.m57.hermescontrol.ui.chat.rail.projectRailRows
import com.m57.hermescontrol.ui.chat.rail.railLoadStatusOf
import com.m57.hermescontrol.ui.chat.rail.saveRailOldExpanded
import com.m57.hermescontrol.ui.chat.rail.saveRailPreferences
import com.m57.hermescontrol.ui.common.StringResolver
import com.m57.hermescontrol.ui.profiles.ProfileProvider
import com.m57.hermescontrol.ui.sessions.PinWriteOutcome
import com.m57.hermescontrol.ui.sessions.SessionPinWriter
import com.m57.hermescontrol.util.HermesLog
import com.m57.hermescontrol.util.isRunningUnderTest
import com.m57.hermescontrol.util.nowMillis
import com.m57.hermescontrol.util.synchronizedOn
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.concurrent.Volatile

internal const val TAG = "ChatViewModel"
private const val MESSAGE_PAGE_SIZE = 150

/**
 * How long an unacknowledged `session.create` waits before it is retried.
 *
 * `session.create` is fire-and-forget: [HermesWsClient.send] can queue it for a
 * later socket, or drop it outright once credentials were cleared. Chat cannot
 * recover on its own from a dropped create — it has already discarded the old
 * session id — so the request needs its own liveness deadline.
 */
private const val SESSION_CREATE_TIMEOUT_MS = 10_000L

/** How long a `session.delete` may go unanswered before the rail gives the row back. */
private const val SESSION_DELETE_TIMEOUT_MS = 10_000L

/** Total `session.create` attempts, including the first, before giving up. */
private const val SESSION_CREATE_MAX_ATTEMPTS = 3

private const val MAX_RETIRED_RESUME_REQUESTS = 64

// ── Rail (project tree) ───────────────────────────────────────────────────

private const val RAIL_MIN_INTERVAL_MS = 10_000L
private const val RAIL_BACKOFF_MAX_MS = 300_000L

internal data class PendingRpcRequest(
    val method: String,
    val resumeSessionId: String? = null,
    val resumeFence: ResumeFence? = null,
    /** Runtime session that initiated a branch, used to fence late responses. */
    val branchSessionId: String? = null,
    /** Session/text captured for a session.redirect so a 4010 rejection can resend. */
    val redirectSessionId: String? = null,
    val redirectText: String? = null,
    val redirectConnectionBinding: ConnectionBinding? = null,
    /** Attempt generation for a session.create, used to fence retried answers. */
    val createGeneration: Long? = null,
    /**
     * Rename waiting on this resume: once the ack installs a live runtime
     * session, `session.title` succeeds (the gateway resolves titles through
     * the LIVE session map — storage ids 404 with 4001).
     */
    val pendingRenameTitle: String? = null,
    val pendingRenameIcon: String? = null,
    /** Runtime id a session.title was addressed to (error attribution). */
    val titleTargetId: String? = null,
    /** Stored id a session.delete is working on; also drives close-then-delete. */
    val deleteSessionId: String? = null,
    /** True when this resume exists only to learn a runtime sid for a refused delete. */
    val closeAfterResume: Boolean = false,
    /** True once a delete has been retried after closing — stops the recovery looping. */
    val deleteRetried: Boolean = false,
)

internal data class ResumeFence(
    val storageSessionId: String,
    val runtimeSessionId: String?,
    val profileId: String,
    val connectionBinding: ConnectionBinding,
    val generation: Long,
    val transcriptRevision: Long,
)

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class ChatViewModel(
    environment: ChatEnvironment,
    private val resolver: StringResolver,
    private val startCleanup: Boolean,
    repo: ChatPersistenceStore = ChatPersistenceStore(environment.messageStore),
    slashUsageStore: SlashUsageStore = environment.slashUsageStore,
    searchDispatcher: kotlinx.coroutines.CoroutineDispatcher = kotlinx.coroutines.Dispatchers.Default,
    /**
     * Retry delay for an unacknowledged `session.create`.
     *
     * `null` (production) means [SESSION_CREATE_TIMEOUT_MS], still subject to
     * the historical unit-test skip. Tests inject a small value to opt into the
     * retry path explicitly, so existing suites keep their previous timing.
     */
    private val sessionCreateRetryDelayMs: Long? = null,
    /** Resolves the profile to scope to; production passes the client, tests pass a constant. */
    private val profileProvider: ProfileProvider = ProfileProvider { null },
    /** Profile changes to follow; empty in tests, the client's selection flow in production. */
    private val profileChanges: Flow<String?> = emptyFlow(),
    /**
     * Test seam for the synchronous profile selection.
     *
     * Production passes nothing and the class reads the injected [api]; a test that needs a fixed account
     * passes a lambda. The default used to reach `DefaultChatGateway` directly, which gave one value two
     * sources of truth — the seam and the singleton behind it.
     */
    private val selectedProfileNowOverride: (() -> String?)? = null,
    internal val selectedGatewayId: () -> String = {
        AppEnvironment.current.auth.getSelectedProfileId() ?: AuthDefaults.PROFILE_ID
    },
    selectedProfileIds: kotlinx.coroutines.flow.Flow<String> = AppEnvironment.current.auth.selectedGatewayIdFlow,
    private val preferences: PreferencesStore = environment.preferences,
    private val attachmentOpener: AttachmentOpener = environment.attachmentOpener,
    /** IO dispatcher for background work; injectable so tests can drive it deterministically. */
    internal val io: kotlinx.coroutines.CoroutineDispatcher = com.m57.hermescontrol.util.ioDispatcher,
    /**
     * Where "after this queue turn" work is posted.
     *
     * Deliberately [kotlinx.coroutines.Dispatchers.Main] and not `Main.immediate`: several bodies must run one
     * message-loop turn later than their caller. Injectable so tests drive it instead of patching the global.
     */
    internal val mainDispatcher: kotlinx.coroutines.CoroutineDispatcher = kotlinx.coroutines.Dispatchers.Main,
    /** The websocket seam. Production is the singleton; tests pass a fake. */
    private val wsClient: ChatTransport = DefaultChatTransport,
    /** The HTTP seam, same rule. */
    private val api: ChatGateway = DefaultChatGateway,
    /** Where auth state lives: token, profile prefs, pins. Production is the singleton; tests pass a fake. */
    private val store: AuthStore = authStore,
) : ViewModel() {
    /** The selection, synchronously, for per-profile storage keys. Reads the injected seam, not the singleton. */
    private val selectedProfileNow: () -> String? = selectedProfileNowOverride ?: { api.selectedProfileId }

    /** The single REST paged reader (D2): first window, older pages, catch-up and count. */
    private val historyReader =
        RestHistoryReader(
            api = api,
            io = io,
            existingMessages = { uiStateMutable.value.messages },
            nowMillis = { nowMillis() },
        )

    // ── Internal state ───────────────────────────────────────────────────
    internal val uiStateMutable = MutableStateFlow(ChatUiState())

    internal val streamingStateMutable = MutableStateFlow(StreamingState())

    /**
     * Maps an in-flight RPC id to the context needed to handle its result.
     *
     * A plain map, not `ConcurrentHashMap`: this ViewModel's state is confined to
     * `viewModelScope` (the main dispatcher), and `java.util.concurrent` does not
     * exist on every Kotlin target.
     */
    internal val pendingRequests = mutableMapOf<String, PendingRpcRequest>()
    private val resumeRequestLock = Any()
    private val retiredResumeRequests = LinkedHashSet<String>()
    internal val promptTracker = PromptDeliveryTracker()

    /** Runtime TUI session returned by session.resume; Desktop storage keeps the original ID. */
    internal var runtimeSessionId: String? = null

    /** Per-session replay epochs/last-seen cursors, seeded from session snapshots and replay frames. */
    internal val replayEpochs = ReplayEpochStore()

    /**
     * Latest turn generation for [runtimeSessionId], captured from the session snapshot the
     * gateway returns on create/resume (`execution_generation`). The canonical contract for
     * `session.redirect`/`session.steer` requires it. Null until the gateway has reported one: a
     * redirect without it is refused as `invalid_params`, so the send path sends a plain prompt
     * instead.
     */
    internal var executionGeneration: Int? = null

    private var conversationGeneration = 0L
    private var railRevealSequence = 0L
    private var lastConnectionStatus: ConnectionStatus? = null
    private val historyLoadJobs = mutableSetOf<Job>()

    private var cacheLoadCounter = 0L

    @Volatile private var activeCacheLoadOwner: Long? = null
    private var cacheLoadJob: Job? = null

    val streamingState: StateFlow<StreamingState> = streamingStateMutable.asStateFlow()

    /** Tracks the auto-clear coroutine for reaction animations. */
    internal var reactionClearJob: Job? = null

    /**
     * Expiry timers for live approval cards. Keyed by message and complete transport binding,
     * because request ids can be reused; see [ApprovalExpiryScheduler].
     */
    internal val approvalExpiry = ApprovalExpiryScheduler(viewModelScope)

    // ── Session persistence ──────────────────────────────────────────────
    internal val repo: ChatPersistenceStore = repo
    private val slashUsageStore: SlashUsageStore = slashUsageStore
    private val slashUsageProfileIds = selectedProfileIds.distinctUntilChanged()
    private val slashDispatcher = SlashCommandDispatcher()
    private val searchDelegate =
        ChatSearchDelegate(
            scope = viewModelScope,
            uiState = uiStateMutable,
            dispatcher = searchDispatcher,
        )
    private val attachmentsDelegate = ChatAttachmentsDelegate(uiState = uiStateMutable)

    /**
     * Model options cached from GET /api/model/options so the in-session model
     * picker (issue #589) opens instantly when the user types /model or taps the
     * top-bar chip. Preloaded at GatewayReady; refreshed on open if empty.
     */
    private var cachedModelOptions: List<ModelProvider> = emptyList()

    internal val streamingController =
        ChatStreamingController(
            scope = viewModelScope,
            uiState = uiStateMutable,
            streamingState = streamingStateMutable,
            isCurrentSession = { sessionId -> isCurrentSession(sessionId) },
            isTestEnvironment = { isTestEnvironment() },
        )

    // ── Public state ─────────────────────────────────────────────────────

    /**
     * Combined UI state: merges internal state with the WS connection status
     * flow so there is a single source of truth for connection state.
     */
    val uiState: StateFlow<ChatUiState> =
        combine(
            uiStateMutable,
            wsClient.connectionStatus,
        ) { state, connStatus ->
            state.copy(
                connection = state.connection.copy(connectionStatus = connStatus),
            )
        }.stateIn(
            viewModelScope,
            SharingStarted.Eagerly,
            uiStateMutable.value,
        )

    /**
     * Session ID to resume when the WebSocket connects. Set synchronously by
     * [ChatScreen] via `SideEffect` during composition — before any WS event
     * can be processed. This prevents the race where [GatewayReady] fires
     * before ChatScreen's `LaunchedEffect` can call [switchSession], causing
     * [createNewSession] to create an empty chat that overwrites the
     * notification session (issue #240).
     */
    var initialSessionId: String? = null

    /**
     * Runs the ViewModel's startup work exactly once.
     *
     * The constructor assigns fields only. Collectors, the socket connect and settings
     * restoration all start here, called by the factory right after construction. Doing this
     * from `init` crashed the web boot: on wasmJs the main dispatcher runs a `launch` body
     * inline, so it read a lazily-declared collaborator before that delegate had been
     * initialized, trapping with `dereferencing null pointer`.
     */
    fun start() {
        if (started) return
        started = true
        viewModelScope.launch {
            projectTreeRepository.state.collect { treeState -> applyProjectTreeState(treeState) }
        }
        viewModelScope.launch(io) {
            // Switching the gateway profile re-scopes the listing: refresh the rail
            // at once instead of waiting for the next foreground or socket signal.
            // A "profile" switch in this app is a *connection* switch: a different
            // server, with a different session store. Drop the old server's rows at
            // once and re-list from the new one instead of showing stale sessions.
            AppEnvironment.current.auth.selectedGatewayIdFlow
                .drop(1)
                .distinctUntilChanged()
                .collect {
                    // A profile name is per gateway: carrying it across a connection switch
                    // would scope every request to a profile the new gateway may not have.
                    api.clearSelectedProfile()
                    api.currentProfileName()
                    railExpansionInitialized = false
                    uiStateMutable.update {
                        it.copy(
                            rail = RailState(),
                        )
                    }
                    projectTreeRepository.onProfileChanged()
                    requestRailRefresh(force = true)
                }
        }
        viewModelScope.launch(io) {
            // Learn the serving profile once, then scope every request to it. The client
            // rebuilds on change, so the rail can never mix two profiles' rows.
            if (api.selectedProfileId == null) {
                val resolved =
                    try {
                        profileProvider.current()
                    } catch (e: Exception) {
                        // A screen must survive an unreachable gateway: no profile is a
                        // degraded scope, not a crash.
                        HermesLog.e("ChatVM", "Profile resolution failed", e)
                        null
                    }
                resolved?.let(api::setSelectedProfile)
            }
        }
        viewModelScope.launch(io) {
            uiStateMutable.collect { state ->
                state.currentSessionId?.let { id -> transcriptCache.put(selectedProfileNow(), id, state.messages) }
            }
        }
        viewModelScope.launch(io) {
            wsClient.connectionStatus.collect { status ->
                if (status == ConnectionStatus.CONNECTED) {
                    dispatch(ChatIntent.FirstConnected)
                }
                onConnectionStatusChanged()
            }
        }
        viewModelScope.launch(io) {
            profileChanges.collect {
                // The socket is scoped at handshake: re-open it so chat continues in the
                // profile the user selected instead of the previous one. Only when a socket
                // is already up — otherwise cold start would flap for nothing.
                if (wsClient.connectionStatus.value == ConnectionStatus.CONNECTED) {
                    wsClient.disconnect()
                    wsClient.connect()
                }
                resetConversationForProfileChange()
                railExpansionInitialized = false
                uiStateMutable.update { state ->
                    state.copy(
                        rail = RailState(),
                    )
                }
                projectTreeRepository.onProfileChanged()
                requestRailRefresh(force = true)
                // The new profile has its own history; resume its last session if it has one.
                // With none, the pane stays empty and the rail is the way in.
                lastSession()?.let { remembered -> switchSession(remembered) }
            }
        }

        refreshSettings()

        viewModelScope.launch {
            slashUsageProfileIds.flatMapLatest(slashUsageStore::counts).collect { counts ->
                dispatch(ChatIntent.SlashUsageCountsChanged(counts))
            }
        }

        connectWebSocket(setLoading = false)
        viewModelScope.launch {
            wsClient.events.collect { event ->
                try {
                    handleWsEvent(event)
                } catch (e: Exception) {
                    HermesLog.e("ChatVM", "Uncaught in event loop", e)
                    uiStateMutable.update {
                        it.copy(
                            transcript = it.transcript.copy(isLoading = false),
                        )
                    }
                }
            }
        }
        // B7 (Jun 30 2026, kanban t_connection_loading): clear loading state on connection failure or status change
        viewModelScope.launch {
            wsClient.connectionStatus.collect { status ->
                if (status == ConnectionStatus.DISCONNECTED ||
                    status == ConnectionStatus.RECONNECTING ||
                    status == ConnectionStatus.NO_NETWORK ||
                    status == ConnectionStatus.AUTH_EXPIRED
                ) {
                    retireSync()
                    uiStateMutable.value.currentSessionId?.let(repo::invalidateReplacementWrites)
                    conversationGeneration++
                    invalidateResumeRequests()
                    clearPrivilegedControls()
                    uiStateMutable.update {
                        it.copy(
                            transcript = it.transcript.copy(isLoading = false, isSessionReady = false),
                        )
                    }
                    // Fail any in-flight awaited RPCs so callers don't hang
                    // across the disconnect (delegated to HermesWsClient, issue #526).
                    wsClient.rejectAllPending()
                }
            }
        }
        if (wsClient.connectionStatus.value == ConnectionStatus.CONNECTED) {
            handleGatewayReady()
        }
    }

    private var started = false

    // ── Connection ───────────────────────────────────────────────────────

    private fun connectWebSocket(setLoading: Boolean = false) {
        // In loopback (token) mode the session token is the WS credential and
        // must be present before connecting. In gated (ticket) mode the ticket
        // is minted fresh by HermesWsClient.refreshWsTicketIfNeeded() from the
        // persisted session cookie, so getToken() is expected to be empty here
        // and must NOT block the connect (issue #640: chat showed "reconnect"
        // immediately after basic-auth login because this guard returned early).
        val isGated =
            runCatching { store.isGatedMode() }
                .onFailure {
                    // Falling back to token auth here makes the connect return early for a
                    // cookie-only dashboard — the same failure shape as issue #640, where
                    // chat showed "reconnect" straight after login. Never silent.
                    HermesLog.w(TAG, "store.isGatedMode() failed; assuming token auth: ${it.message}")
                }
                .getOrNull() ?: false
        if (!isGated) {
            val token = store.getToken() ?: return
            if (token.isBlank()) return
        }

        // Don't disturb an already-working (or already-recovering) connection.
        // HermesWsClient is a global singleton shared by every tab; the chat tab
        // is recreated on every open, so calling connect() here must be a no-op
        // unless the singleton is in a terminal state. Re-entering connect() while
        // it is CONNECTING/RECONNECTING races the in-flight socket and can leave
        // the status stuck on RECONNECTING (see HermesWsClient.connect).
        val status = wsClient.connectionStatus.value
        if (status == ConnectionStatus.CONNECTING ||
            status == ConnectionStatus.RECONNECTING ||
            status == ConnectionStatus.AUTH_EXPIRED
        ) {
            return
        }

        if (setLoading) {
            uiStateMutable.update {
                it.copy(
                    transcript = it.transcript.copy(isLoading = true),
                )
            }
        }

        viewModelScope.launch(io) {
            wsClient.connect()
        }

        // B7 (Jun 30 2026, kanban t_connection_loading): safety timeout to clear spinner if connection hangs
        if (!isTestEnvironment()) {
            viewModelScope.launch {
                delay(10_000L)
                if (uiStateMutable.value.isLoading) {
                    uiStateMutable.update {
                        it.copy(
                            transcript = it.transcript.copy(isLoading = false),
                        )
                    }
                }
            }
        }
    }

    // ── WS Event Handling ────────────────────────────────────────────────

    internal fun handleGatewayReady() {
        uiStateMutable.update {
            it.copy(
                transcript = it.transcript.copy(isLoading = false),
            )
        }
        addSystemMessage("Connected to Hermes", transient = true)
        loadSessions()
        fetchCommandCatalog()
        fetchModelContextLength()
        preloadModelOptions()
        val currentId = uiStateMutable.value.currentSessionId
        if (currentId != null) {
            val resumeFence = captureResumeFence(currentId)
            viewModelScope.launch(io) {
                if (resumeFence != null && isResumeFenceCurrent(resumeFence)) {
                    wsClient.edge.fireAndForget(
                        WsContracts.sessionResume,
                        SessionResumeParams(sessionId = currentId, omitMessages = true),
                    ) { id -> trackResumeRequest(id, resumeFence) }
                }
            }
            loadSessionMessages(currentId)
        } else {
            val initial = initialSessionId
            if (!initial.isNullOrBlank()) {
                initialSessionId = null
                switchSession(initial, revealInRail = true)
            } else {
                // Likivik patch: resume the last-open session across launches
                // instead of creating a new one every cold open. If there is
                // no last session, do NOT auto-create — leave the chat pane
                // empty and let the user pick from the rail (which
                // loadSessions() above populates). The send path is guarded
                // on currentSessionId != null, so a null selection safely
                // disables input until a session is chosen.
                val last = lastSession()
                if (!last.isNullOrBlank()) {
                    switchSession(last)
                }
                // else: no auto-create. Stay on the empty state.
            }
        }
    }

    // ── Message streaming ────────────────────────────────────────────────

    /**
     * Checks if an incoming WS event belongs to the currently active
     * session. Returns true if the event should be processed.
     */
    internal fun isCurrentSession(eventSessionId: String?): Boolean {
        // If the event has no session ID, process it (legacy compatibility)
        if (eventSessionId == null) return true
        return eventSessionId == runtimeSessionId || eventSessionId == uiStateMutable.value.currentSessionId
    }

    // ── RPC response handling ────────────────────────────────────────────

    @Suppress("UNCHECKED_CAST")
    internal fun handleDispatchResult(result: Any?) {
        when (val outcome = classifyDispatchResult(result)) {
            null -> return
            is DispatchOutcome.SendPrompt -> submitPrompt(outcome.message)
            is DispatchOutcome.ShowOutput -> addAssistantMessage(outcome.output)
            is DispatchOutcome.FollowAlias -> handleSlashCommand(outcome.target)
        }
    }

    internal fun handleRpcError(
        id: String,
        error: Any?,
    ) {
        val request = pendingRequests.remove(id) ?: return
        val method = request.method
        val errorCode =
            when (error) {
                is JsonRpcError -> error.code
                is Map<*, *> -> (error["code"] as? Number)?.toInt()
                else -> null
            }
        val errorMsg =
            when (error) {
                is JsonRpcError -> error.message
                is Map<*, *> -> error["message"] as? String ?: error.toString()
                else -> error.toString()
            }

        // A correction verb can be refused three ways that all mean "the gateway did not take the
        // steer": 4010 (running agent cannot redirect), 4001 (canonical contract mismatch — e.g.
        // the execution generation it requires changed or was missing) and 4000 (handler rejected
        // the params). The user's text is already on screen but was never delivered, so the
        // policy table says: resend it as a normal prompt instead of surfacing an error and losing
        // the message (issue #710). This fallback is scoped to correction verbs only — a 4001 on
        // prompt.submit or an approval is a real bug and must surface.
        if (GatewayPolicy.actionFor(method, errorCode) == GatewayAction.FallbackPrompt) {
            val sessionId = request.redirectSessionId
            val text = request.redirectText
            val connectionBinding = request.redirectConnectionBinding
            if (sessionId != null &&
                !text.isNullOrBlank() &&
                connectionBinding != null
            ) {
                HermesLog.d(TAG, "$method refused ($errorCode) — resending as prompt.submit")
                // ChatWsEventReducer.onRpcError already ran for this event and
                // parked a generic error banner. The rejection is recoverable,
                // so clear it — the user should see the resent turn, not a
                // failure they cannot act on.
                uiStateMutable.update {
                    it.copy(
                        transcript = it.transcript.copy(errorMessage = null),
                    )
                }
                viewModelScope.launch(io) {
                    wsClient.sendMessageForConnection(
                        binding = connectionBinding,
                        sessionId = sessionId,
                        text = text,
                        onSent = { retryId -> trackRequest(retryId, WsMethods.PROMPT_SUBMIT) },
                    )
                }
                return
            }
        }

        // A prompt refusal is retryable only for a transient gateway refusal and
        // only when no receipt (admission result / turn event) settled the attempt.
        // Keep the user's bubble and offer a chip instead of the generic banner.
        if (method == WsMethods.PROMPT_SUBMIT) {
            when (val refusal = promptTracker.refuse(id, retryable = isRetryablePromptRefusal(errorCode))) {
                is PromptRefusal.Retryable -> {
                    updatePromptDelivery(refusal.prompt.messageId, PromptDeliveryState.REFUSED_RETRYABLE)
                    uiStateMutable.update {
                        it.copy(
                            transcript = it.transcript.copy(isLoading = false, errorMessage = null),
                        )
                    }
                    return
                }

                PromptRefusal.AlreadySettled -> {
                    uiStateMutable.update {
                        it.copy(
                            transcript = it.transcript.copy(isLoading = false, errorMessage = null),
                        )
                    }
                    return
                }

                PromptRefusal.NotTracked, PromptRefusal.Surfaced -> Unit
            }
        }

        // Surface error in UI (these are server-pushed RpcError for
        // fire-and-forget RPCs — awaited RPCs handle their own failure
        // via the HermesWsClient.request() deferred).
        // 4023: the gateway refuses to delete a session whose runtime is still
        // live. Close that runtime (learned via a resume) and retry the delete
        // exactly once — `deleteRetried` stops this from looping.
        if (method == WsMethods.SESSION_DELETE && errorCode == 4023) {
            val stored = request.deleteSessionId
            if (stored != null && !request.deleteRetried) {
                HermesLog.i(TAG, "session.delete refused (still active) — closing runtime, then retrying: $stored")
                uiStateMutable.update {
                    it.copy(
                        transcript = it.transcript.copy(errorMessage = null),
                    )
                }
                startCloseThenDelete(stored)
                return
            }
        }

        // Failures of the rename/delete RPCs get an action-shaped message: the
        // optimistic rail state reverts on the next session.list refresh, so the
        // user has to know the server refused, and why.
        if (method == WsMethods.SESSION_TITLE) {
            HermesLog.e(TAG, "session.title failed ($errorCode): $errorMsg target=${request.titleTargetId}")
            uiStateMutable.update {
                it.copy(
                    transcript = it.transcript.copy(isLoading = false, errorMessage = "Rename failed: $errorMsg"),
                )
            }
            return
        }
        if (method == WsMethods.SESSION_DELETE) {
            HermesLog.e(TAG, "session.delete failed ($errorCode): $errorMsg target=${request.deleteSessionId}")
            uiStateMutable.update {
                it.copy(
                    transcript = it.transcript.copy(isLoading = false, errorMessage = "Delete failed: $errorMsg"),
                )
            }
            return
        }

        // Likivik patch: a failed rename-resume means the rename is LOST —
        // surface it (the optimistic rail title reverts on the next
        // session.list refresh, so the user must know why).
        if (request.pendingRenameTitle != null && method == WsMethods.SESSION_RESUME) {
            HermesLog.e(TAG, "rename-resume failed ($errorCode): $errorMsg")
        }

        uiStateMutable.update {
            it.copy(
                transcript = it.transcript.copy(isLoading = false, errorMessage = "Error ($method): $errorMsg"),
            )
        }
    }

    // ── Send message ─────────────────────────────────────────────────────

    /**
     * Send a user prompt, uploading any pending attachments to the backend
     * first via their dedicated RPC methods.
     *
     * Flow:
     * 1. Snapshot pending attachments (then clear them from UI)
     * 2. Add user message to UI + DB immediately (optimistic UX)
     * 3. For each image → await `image.attach_bytes` (requires session_id)
     * 4. For each file → await `file.attach` (requires session_id), collect @file: refs
     * 5. Send `prompt.submit` with text + @file: refs — images auto-picked up by backend
     */
    fun sendMessage(text: String): Boolean {
        val state = uiStateMutable.value
        val dispatchGeneration = conversationGeneration
        val boundConnection = wsClient.connectionBinding(selectedGatewayId())

        // Admission and routing are decided by a pure rule (SendPlan.kt); everything below is effect.
        when (
            val start =
                planSend(
                    text = text,
                    hasAttachments = state.pendingAttachments.isNotEmpty(),
                    sessionReady = state.isSessionReady,
                    hasStorageSessionId = state.currentSessionId != null,
                    hasRuntimeSessionId = runtimeSessionId != null,
                    hasConnection = boundConnection != null,
                )
        ) {
            SendStart.Refused -> return false
            SendStart.OpenModelPicker -> {
                // Issue #589: a bare "/model" opens the picker instead of requiring
                // the user to hand-type the provider/model.
                openModelPicker()
                return true
            }

            is SendStart.DispatchCommand -> {
                handleSlashCommand(start.command)
                return true
            }

            SendStart.Prepare -> Unit
        }

        val storageSessionId = state.currentSessionId ?: return false
        val agentSessionId = runtimeSessionId ?: return false
        val dispatchConnection = boundConnection ?: return false
        val submissionId = PromptDeliveryTracker.newSubmissionId()

        // Snapshot + clear attachments so the input bar empties immediately
        val attachments = uiStateMutable.value.pendingAttachments.toList()
        clearAttachments()

        // Read the streaming flag BEFORE the optimistic update below sets
        // isAgentTyping = true, otherwise every send would look mid-turn and
        // route through session.redirect (issue #710).
        val wasStreaming = uiStateMutable.value.isAgentTyping

        val userMessage =
            ChatMessage(
                role = MessageRole.USER,
                content = text,
                attachments = if (attachments.isNotEmpty()) attachments else null,
            )

        // Update UI immediately
        uiStateMutable.update { state ->
            state.copy(
                transcript = state.transcript.copy(messages = state.messages + userMessage, isAgentTyping = true),
            )
        }

        // Persist under the original Desktop session ID.
        val acceptedRevision = repo.replacementGeneration(storageSessionId)
        viewModelScope.launch(io) {
            repo.persistMessage(userMessage, storageSessionId, acceptedRevision)
        }

        // Upload attachments then submit prompt
        viewModelScope.launch(io) {
            val fileRefs = mutableListOf<String>()

            for (attachment in attachments) {
                val b64 = readContentUriBase64(attachment.uri)
                if (b64 == null) {
                    HermesLog.w(TAG, "Skipping unreadable attachment")
                    continue
                }

                try {
                    if (attachment.isImage) {
                        // Await so the backend stages the image into
                        // session["attached_images"] BEFORE prompt.submit runs
                        // (a fire-and-forget send raced prompt.submit and the
                        // image was dropped). Requires session_id or the gateway
                        // 4001s "session not found" (desktop passes it too).
                        val response =
                            wsClient.edge
                                .request(
                                    WsContracts.imageAttachBytes,
                                    ImageAttachBytesParams(
                                        sessionId = agentSessionId,
                                        contentBase64 = "data:${attachment.mimeType};base64,$b64",
                                        filename = attachment.name,
                                        ext = attachment.fileExtension,
                                    ),
                                ).await()
                        if (response != null) {
                            val result = if (response is JsonElement) response.toAny() else response
                            val ok = (result as? Map<*, *>)?.get("attached") as? Boolean
                            if (ok != true) {
                                HermesLog.w(TAG, "Image attachment request failed")
                            }
                        }
                    } else {
                        // Await the @file: ref text so we can embed it in the prompt.
                        // file.attach also requires session_id or the gateway 4001s
                        // "session not found" (same resolver as image.attach_bytes).
                        wsClient.edge
                            .request(
                                WsContracts.fileAttach,
                                FileAttachParams(
                                    sessionId = agentSessionId,
                                    dataUrl = "data:${attachment.mimeType};base64,$b64",
                                    name = attachment.name,
                                ),
                            ).await()
                            ?.let { response ->
                                val result = if (response is JsonElement) response.toAny() else response
                                val refText = (result as? Map<*, *>)?.get("ref_text") as? String
                                if (!refText.isNullOrBlank()) fileRefs.add(refText)
                            }
                    }
                } catch (e: Exception) {
                    HermesLog.e(TAG, "Failed to upload attachment (${e::class.simpleName})")
                    uiStateMutable.update {
                        it.copy(
                            transcript = it.transcript.copy(errorMessage = "Upload failed: ${attachment.name}"),
                        )
                    }
                }
            }

            // Build prompt text — prepend @file: refs for non-image files
            val fullText =
                if (fileRefs.isEmpty()) {
                    text
                } else {
                    fileRefs.joinToString("\n") +
                        if (text.isNotBlank()) "\n\n$text" else ""
                }

            // Attachment preparation can suspend while the active conversation
            // changes. Fence by generation as well as ID so switching away and
            // back to the same session cannot dispatch the stale prompt.
            if (dispatchGeneration != conversationGeneration) return@launch

            // While a turn is still streaming and the prompt carries no
            // attachments, steer the in-flight turn via session.redirect
            // instead of queueing a second prompt.submit (issue #710).
            // session.redirect is text-only, so any attachment send stays on
            // the normal path. A backend that cannot redirect answers 4010;
            // handleRpcError re-sends the text as a normal prompt so the
            // typed message is never silently lost.
            // A redirect needs the turn's execution generation — the canonical gateway contract
            // refuses the call without it (`invalid_params`). Until the gateway has reported one
            // for this session, send a plain prompt: the gateway's busy-input policy queues it as
            // the next turn, so the text still lands and nothing is lost.
            val turnGeneration = executionGeneration
            if (turnGeneration != null &&
                chooseDelivery(wasStreaming = wasStreaming, hasAttachments = attachments.isNotEmpty()) ==
                Delivery.Redirect
            ) {
                wsClient.sendRedirectForConnection(
                    binding = dispatchConnection,
                    sessionId = agentSessionId,
                    text = fullText,
                    executionGeneration = turnGeneration,
                    onSent = { id ->
                        trackRedirectRequest(id, agentSessionId, fullText, dispatchConnection)
                    },
                )
            } else {
                supersedeRefusedPrompts(agentSessionId)
                wsClient.sendMessageForConnection(
                    binding = dispatchConnection,
                    sessionId = agentSessionId,
                    text = fullText,
                    submissionId = submissionId,
                    onSent = { id ->
                        trackRequest(id, WsMethods.PROMPT_SUBMIT)
                        promptTracker.track(
                            messageId = userMessage.id,
                            requestId = id,
                            sessionId = agentSessionId,
                            text = fullText,
                            connectionBinding = dispatchConnection,
                            submissionId = submissionId,
                        )
                    },
                )
            }
        }
        return true
    }

    /**
     * Resend a prompt that was refused with a retryable refusal and no receipt.
     *
     * The resend uses the same `session_id`, text and `submission_id` as the original
     * attempt — byte-identical params. The gateway dedupes by `submission_id`: if the
     * original was in fact admitted (only its acknowledgement was lost) the resend returns
     * the existing admission receipt instead of starting a duplicate turn. Returns false
     * when the message has no retryable refusal outstanding (already acknowledged, surfaced
     * or superseded).
     */
    fun retryPrompt(messageId: String): Boolean {
        val prompt = promptTracker.beginRetry(messageId) ?: return false
        updatePromptDelivery(messageId, null)
        val binding = wsClient.connectionBinding(selectedGatewayId()) ?: prompt.connectionBinding
        viewModelScope.launch(io) {
            val sent =
                wsClient.sendMessageForConnection(
                    binding = binding,
                    sessionId = prompt.sessionId,
                    text = prompt.text,
                    submissionId = prompt.submissionId,
                    onSent = { id ->
                        promptTracker.retrySent(messageId, id)
                        trackRequest(id, WsMethods.PROMPT_SUBMIT)
                    },
                )
            if (!sent) {
                promptTracker.retrySendFailed(messageId)
                updatePromptDelivery(messageId, PromptDeliveryState.REFUSED_RETRYABLE)
            }
        }
        return true
    }

    /**
     * Read an attachment reference and encode it to base64 for the gateway payload.
     *
     * The platform reader is installed by the host; on a target without one this
     * returns null and the attachment is skipped rather than failing the send.
     */
    private suspend fun readContentUriBase64(uriString: String): String? = attachmentReader?.readBase64(uriString)

    // ── Attachment management ─────────────────────────────────────────────

    /**
     * Add a picked file as a pending attachment.
     * [uri] should be a content:// URI string; the ViewModel will read
     * the content and encode it for sending.
     */
    fun addAttachment(
        uri: String,
        name: String,
        mimeType: String,
        size: Long,
    ) = attachmentsDelegate.addAttachment(uri, name, mimeType, size)

    fun addAttachments(attachments: List<Attachment>) = attachmentsDelegate.addAttachments(attachments)

    fun removeAttachment(index: Int) = attachmentsDelegate.removeAttachment(index)

    fun clearAttachments() = attachmentsDelegate.clearAttachments()

    private fun handleSlashCommand(command: String) {
        val result = slashDispatcher.dispatch(command)
        val displayContent =
            if (result is SlashResult.QueuePrompt) result.displayContent else command
        val userMsg = ChatMessage(role = MessageRole.USER, content = displayContent)
        val sessionId = uiStateMutable.value.currentSessionId

        uiStateMutable.update {
            it.copy(
                transcript = it.transcript.copy(messages = it.messages + userMsg),
            )
        }

        // Persist — OUTSIDE update{}
        if (sessionId != null) {
            val acceptedRevision = repo.replacementGeneration(sessionId)
            viewModelScope.launch(io) {
                repo.persistMessage(userMsg, sessionId, acceptedRevision)
            }
        }

        // Block desktop/CLI-only + TUI-only commands that don't function on
        // mobile (issue #576, deliverable #3). These are also hidden from the
        // suggestion menu, but a user can still type one — intercept it here
        // (before any RPC fires) with a clear message instead of a doomed call.
        if (CommandBlocklist.contains(command)) {
            addAssistantMessage(
                "${command.split(" ", limit = 2)[0]} is not supported on mobile",
            )
            return
        }

        when (result) {
            is SlashResult.Interrupt -> {
                interruptSession { recordAcceptedSlash(command) }
            }

            is SlashResult.NewSession -> {
                createNewSession(onDispatched = { recordAcceptedSlash(command) })
            }

            is SlashResult.SessionBranch -> {
                branchSession(command) { recordAcceptedSlash(command) }
            }

            is SlashResult.ModelSwitch -> {
                handleModelSwitch(command, recordUsage = true)
            }

            is SlashResult.OpenHistory -> {
                dispatch(ChatIntent.HistorySheetRequested(true))
                recordAcceptedSlash(command)
            }

            is SlashResult.QueuePrompt -> {
                handleQueueCommand(command)
            }

            is SlashResult.Undo -> {
                handleUndoCommand(result.count, command)
            }

            is SlashResult.RpcDispatch -> {
                dispatchViaRpc(command)
            }
        }
    }

    private data class UndoFence(
        val storageSessionId: String,
        val runtimeSessionId: String,
        val profileId: String,
        val connectionBinding: ConnectionBinding,
        val generation: Long,
        val persistenceGeneration: Long,
    )

    private data class CacheLoadFence(
        val storageSessionId: String,
        val runtimeSessionId: String?,
        val profileId: String,
        val generation: Long,
    )

    private fun captureCacheLoadFence(sessionId: String) =
        CacheLoadFence(
            storageSessionId = sessionId,
            runtimeSessionId = runtimeSessionId,
            profileId = selectedGatewayId(),
            generation = conversationGeneration,
        )

    private fun isCacheLoadCurrent(
        fence: CacheLoadFence,
        owner: Long,
    ): Boolean =
        activeCacheLoadOwner == owner &&
            fence.generation == conversationGeneration &&
            fence.profileId == selectedGatewayId() &&
            fence.storageSessionId == uiStateMutable.value.currentSessionId &&
            fence.runtimeSessionId == runtimeSessionId

    private val chatHistory: ChatHistory by lazy {
        ChatHistory(
            io = io,
            launch = ::launchHistoryLoad,
            reader = historyReader,
            persist = { messages, sessionId, revision, stillCurrent ->
                repo.persistMessagesIfCurrent(messages, sessionId, revision, stillCurrent)
            },
            captureFence = ::captureHistoryLoadFence,
            readMessages = { uiStateMutable.value.messages },
            write = ::applyHistoryUpdate,
        )
    }

    /**
     * The transcript slice's state writes, out of this class.
     *
     * Every fact the controller needs arrives as a lambda, so it owns nothing it did not create and a test
     * can drive it with fakes. [ChatViewModel] keeps the fields; the controller keeps the rules.
     */
    private val transcriptController by lazy {
        TranscriptController(
            updateState = { f -> uiStateMutable.update(f) },
            readMessages = { uiStateMutable.value.messages },
            retireCacheLoad = { retireCacheLoad() },
            restoredTodos = { todos, messages -> restoredTodos(todos, messages) },
            nowMs = { nowMs() },
        )
    }

    /**
     * Says something happened. The reducer decides what changes, and produces one whole new state.
     *
     * This is the only way state is meant to change. Call sites that update several slices at once still write
     * their own `copy` — splitting those would emit two states where there was one, so they move only once the
     * reducer can express the whole update.
     *
     * [whenValid] is evaluated against the state **inside** the write, so a fence cannot be checked and then
     * lost. A request whose identity moved on is dropped, and the state is left exactly as it was.
     */
    private fun dispatch(
        intent: ChatIntent,
        whenValid: (ChatUiState) -> Boolean = { true },
    ) {
        uiStateMutable.update { current ->
            if (!whenValid(current)) current else ChatReducer.reduce(current, intent)
        }
    }

    private fun applyHistoryUpdate(update: ChatHistoryUpdate) {
        // The rail's message count is not the transcript's slice; this one case stays here.
        if (update is ChatHistoryUpdate.MessageCountKnown) {
            uiStateMutable.update { current ->
                withHasOlderRepaired(
                    current.copy(
                        rail =
                            current.rail.copy(
                                sessions =
                                    current.sessions.map {
                                        if (it.id == update.sessionId) it.copy(messageCount = update.count) else it
                                    },
                            ),
                    ),
                    update.sessionId,
                    update.count,
                )
            }
            return
        }
        transcriptController.apply(update)
    }

    /**
     * Gives the paging flag a second look when a session's server-side count becomes known.
     *
     * The resume path answers "are there older rows?" from whatever was known at hydration time; a
     * count arriving later is strictly better evidence. Rows the server holds beyond the loaded
     * transcript mean older history exists. A false alarm (compacted or visibility-hidden rows) costs
     * one older-page fetch that adds nothing and clears the flag again; a missed repair hides history.
     */
    private fun withHasOlderRepaired(
        state: ChatUiState,
        sessionId: String,
        count: Int,
    ): ChatUiState {
        if (count <= 0 || state.currentSessionId != sessionId) return state
        val transcript = state.transcript
        if (transcript.hasOlderMessages || transcript.messages.isEmpty()) return state
        if (count <= transcript.messages.size) return state
        return state.copy(transcript = transcript.copy(hasOlderMessages = true))
    }

    private fun captureHistoryLoadFence(sessionId: String): HistoryLoadFence? {
        val profileId = selectedGatewayId()
        val binding = wsClient.connectionBinding(profileId) ?: return null
        val claim =
            TranscriptClaim(
                generation = conversationGeneration,
                profileId = profileId,
                sessionId = sessionId,
                // Ownership is still enforced by the per-path gates; the ingest corridor passes a real token.
                owner = null,
                runtimeSessionId = runtimeSessionId,
                transcriptRevision = repo.replacementGeneration(sessionId),
            )
        return HistoryLoadFence(
            sessionId = sessionId,
            transcriptRevision = claim.transcriptRevision,
            claim = claim,
            now = {
                ClaimNow(
                    generation = conversationGeneration,
                    profileId = selectedGatewayId(),
                    sessionId = uiStateMutable.value.currentSessionId,
                    owner = null,
                    runtimeSessionId = runtimeSessionId,
                    transcriptRevision = repo.replacementGeneration(sessionId),
                    bindingIsCurrent = wsClient.isConnectionBindingCurrent(binding),
                )
            },
        )
    }

    private fun isHistoryLoadFenceCurrent(fence: HistoryLoadFence): Boolean = fence.isCurrent()

    private fun invalidateHistoryRefresh() {
        chatHistory.retireRefresh()
    }

    private fun retireCacheLoad() {
        activeCacheLoadOwner = null
        cacheLoadCounter++
        cacheLoadJob?.cancel()
        cacheLoadJob = null
    }

    private fun launchHistoryLoad(block: suspend () -> Unit): Job {
        val job = viewModelScope.launch { block() }
        synchronizedOn(historyLoadJobs) { historyLoadJobs += job }
        job.invokeOnCompletion { synchronizedOn(historyLoadJobs) { historyLoadJobs -= job } }
        return job
    }

    private fun invalidateHistoryLoads(sessionId: String) {
        invalidateHistoryRefresh()
        repo.invalidateReplacementWrites(sessionId)
        invalidateResumeRequests()
        val jobs = synchronizedOn(historyLoadJobs) { historyLoadJobs.toList().also { historyLoadJobs.clear() } }
        jobs.forEach(Job::cancel)
    }

    private fun handleUndoCommand(
        count: String,
        command: String,
    ) {
        val storageSessionId = uiStateMutable.value.currentSessionId ?: return
        val agentSessionId = runtimeSessionId ?: return
        val profileId = selectedGatewayId()
        val connectionBinding = wsClient.connectionBinding(profileId) ?: return
        val fence =
            UndoFence(
                storageSessionId = storageSessionId,
                runtimeSessionId = agentSessionId,
                profileId = profileId,
                connectionBinding = connectionBinding,
                generation = conversationGeneration,
                persistenceGeneration = repo.replacementGeneration(storageSessionId),
            )
        viewModelScope.launch(io) {
            try {
                val result =
                    wsClient.edge
                        .bound(
                            WsContracts.commandDispatch,
                            fence.connectionBinding,
                            CommandDispatchParams(
                                name = "undo",
                                arg = count,
                                sessionId = agentSessionId,
                            ),
                        ).await()
                if (!isUndoFenceCurrent(fence)) return@launch
                recordAcceptedSlash(command)
                handleUndoResult(result, fence)
            } catch (e: Exception) {
                if (isUndoFenceCurrent(fence)) {
                    addAssistantMessage(e.message ?: "Failed to undo.")
                }
            }
        }
    }

    private fun isUndoFenceCurrent(fence: UndoFence): Boolean =
        fence.generation == conversationGeneration &&
            fence.profileId == selectedGatewayId() &&
            fence.storageSessionId == uiStateMutable.value.currentSessionId &&
            fence.runtimeSessionId == runtimeSessionId &&
            wsClient.isConnectionBindingCurrent(fence.connectionBinding)

    private suspend fun handleUndoResult(
        result: Any?,
        fence: UndoFence,
    ) {
        val map = result as? Map<*, *> ?: return
        if (map["type"] != "prefill") {
            if (isUndoFenceCurrent(fence)) handleDispatchResult(result)
            return
        }
        val prefill = map["message"] as? String ?: ""
        val notice = (map["notice"] as? String).orEmpty().ifBlank { "Rewound conversation" }
        invalidateHistoryLoads(fence.storageSessionId)
        val authoritativeFence =
            fence.copy(persistenceGeneration = repo.replacementGeneration(fence.storageSessionId))
        val transcript = fetchCompleteSessionHistory(authoritativeFence) ?: return
        if (!isUndoFenceCurrent(authoritativeFence)) return
        val feedback = ChatMessage(role = MessageRole.SYSTEM, content = notice)
        val reconciled = transcript + feedback
        if (
            !repo.replaceMessagesIfCurrent(
                reconciled,
                fence.storageSessionId,
                authoritativeFence.persistenceGeneration,
            )
        ) {
            return
        }
        if (!isUndoFenceCurrent(authoritativeFence)) return
        historyReader.forget(fence.storageSessionId)
        uiStateMutable.update { state ->
            if (!isUndoFenceCurrent(fence)) return@update state
            state.copy(
                transcript =
                    state.transcript.copy(
                        messages = reconciled,
                        todos = restoredTodos(emptyList(), transcript),
                        hasOlderMessages = false,
                        isLoadingOlder = false,
                    ),
                composer = state.composer.afterPendingPrefill(prefill),
            )
        }
    }

    private suspend fun fetchCompleteSessionHistory(fence: UndoFence): List<ChatMessage>? {
        if (!isUndoFenceCurrent(fence)) return null
        val history =
            historyReader.completeHistory(
                sessionId = fence.storageSessionId,
                pageSize = MESSAGE_PAGE_SIZE,
                stillCurrent = { isUndoFenceCurrent(fence) },
            )
        return if (isUndoFenceCurrent(fence)) history else null
    }

    fun consumePendingPrefill() {
        dispatch(ChatIntent.PrefillRequested(null))
    }

    private fun handleQueueCommand(command: String) {
        val arg = command.split(" ", limit = 2).getOrElse(1) { "" }.trim()
        if (arg.isBlank()) {
            addAssistantMessage("usage: /queue <prompt>")
            return
        }
        submitPrompt(
            text = arg,
            queued = true,
            onDispatched = { recordAcceptedSlash(command) },
        )
    }

    /**
     * Fork the active conversation via the session.branch WS RPC (issue #533).
     * The backend already supports session.branch; the mobile previously had
     * no client surface, so `/fork` fell through to command.dispatch and 4018'd.
     * The optional arg becomes the new branch's title.
     */
    private fun branchSession(
        command: String,
        onDispatched: (() -> Unit)? = null,
    ) {
        val sessionId = runtimeSessionId
        if (sessionId == null) {
            addAssistantMessage("No active session. Use `/new` to create one.")
            return
        }
        val arg = command.split(" ", limit = 2).getOrElse(1) { "" }.trim()
        viewModelScope.launch(io) {
            wsClient.edge.fireAndForget(
                WsContracts.sessionBranch,
                SessionBranchParams(sessionId = sessionId, name = arg.takeIf { it.isNotBlank() }),
                onSent = { id ->
                    trackBranchRequest(id, sessionId)
                    onDispatched?.invoke()
                },
            )
        }
    }

    private fun dispatchViaRpc(command: String) {
        val sessionId = runtimeSessionId
        if (sessionId == null) {
            addAssistantMessage("No active session. Use `/new` to create one.")
            return
        }
        val parts = command.split(" ", limit = 2)
        val name = parts[0].lowercase().removePrefix("/")
        val arg = parts.getOrElse(1) { "" }
        viewModelScope.launch(io) {
            try {
                // Primary path: command.dispatch handles quick/plugin/bundle/
                // skill commands + a few hardcoded ones. It returns a hard 4018
                // "not a ... command" for everything that lives only in the TUI
                // slash worker (the 29 commands that 4018'd on mobile — issue
                // #576). For those we fall back to slash.exec, which runs the
                // full COMMAND_REGISTRY through the worker.
                val result =
                    wsClient.edge
                        .request(
                            WsContracts.commandDispatch,
                            CommandDispatchParams(
                                name = name,
                                arg = arg,
                                sessionId = sessionId,
                            ),
                        ).await()
                recordAcceptedSlash(command)
                handleDispatchResult(result)
            } catch (e: HermesWsClient.HermesRpcException) {
                val msg = e.message.orEmpty()
                // Registry miss on command.dispatch: the backend emits exactly
                // "not a quick/plugin/bundle/skill command: <name>" (tui_gateway
                // server.py L12408). Match that precise phrase so unrelated
                // errors can't accidentally trigger the slash.exec fallback.
                if (msg.contains("not a quick/plugin/bundle/skill command")) {
                    // Registry miss on command.dispatch -> retry via slash.exec,
                    // which routes the full CLI command set through the worker.
                    try {
                        val result =
                            wsClient.edge
                                .request(
                                    WsContracts.slashExec,
                                    SlashExecParams(
                                        sessionId = sessionId,
                                        command = "/$name${if (arg.isNotEmpty()) " $arg" else ""}",
                                    ),
                                ).await()
                        recordAcceptedSlash(command)
                        val output = (result as? Map<*, *>)?.get("output") as? String
                        if (!output.isNullOrBlank()) addAssistantMessage(output)
                    } catch (e2: HermesWsClient.HermesRpcException) {
                        addAssistantMessage("/$name: ${e2.message}")
                    }
                } else {
                    // Legit error from command.dispatch (busy, no history, etc.)
                    addAssistantMessage("/$name: ${e.message}")
                }
            }
        }
    }

    /**
     * Hot-swap the current session's model via the backend's model-switch
     * mechanism (issue #589).
     *
     * The TUI gateway's `prompt.submit` does NOT parse slash commands (it would
     * make the LLM treat "/model ..." as a chat message), and `command.dispatch`
     * only knows quick/plugin/bundle/skill commands (4018s on /model). The
     * correct RPC is `config.set` with `key="model"` — the gateway (server.py
     * `config.set`, L10253) routes `key=="model"` straight to `_apply_model_switch`
     * using the same `_sessions.get(session_id)` lookup that the working
     * `command.dispatch` uses.
     *
     * IMPORTANT: `config.set` key=model passes the value DIRECTLY to
     * `parse_model_flags` (it does NOT strip a leading "/model" like slash.exec /
     * prompt.submit do). So we strip the "/model" prefix here and send the bare
     * spec `parse_model_flags` understands:
     *   `<model> --provider <slug> --session`
     * (matching the TUI client's `modelValueForConfigSet`).
     */
    private fun handleModelSwitch(
        command: String,
        recordUsage: Boolean,
    ) {
        // Strip a leading "/model" (and any following whitespace) — config.set
        // key=model expects the bare spec, not a slash command. Match the
        // dispatcher's case-insensitive "/model" detection so a typed "/MODEL"
        // (or any casing) doesn't forward the literal slash prefix to the
        // backend, where parse_model_flags wouldn't recognize it.
        val spec =
            if (command.startsWith("/model", ignoreCase = true)) {
                command.substring(6).trim()
            } else {
                command.trim()
            }
        applySessionModel(spec, recordUsage = recordUsage)
    }

    /**
     * Submits [text] as a prompt to the current session via WS, without
     * adding a duplicate user message. Used by [handleDispatchResult] when
     * a slash command resolves to a normal user prompt.
     */
    private fun submitPrompt(
        text: String,
        queued: Boolean = false,
        onDispatched: (() -> Unit)? = null,
    ) {
        if (text.isBlank()) return
        val sessionId = runtimeSessionId ?: return
        uiStateMutable.update {
            it.copy(
                transcript = it.transcript.copy(isAgentTyping = true),
            )
        }
        viewModelScope.launch(io) {
            wsClient.sendMessage(
                sessionId,
                text,
                onSent = { id ->
                    trackRequest(id, WsMethods.PROMPT_SUBMIT)
                    onDispatched?.invoke()
                },
                queued = queued,
            )
        }
    }

    private fun addAssistantMessage(text: String) {
        val msg = ChatMessage(role = MessageRole.ASSISTANT, content = text)
        uiStateMutable.update {
            it.copy(
                transcript = it.transcript.copy(messages = it.messages + msg),
            )
        }

        // Persist — OUTSIDE update{}
        val sessionId = uiStateMutable.value.currentSessionId
        if (sessionId != null) {
            val acceptedRevision = repo.replacementGeneration(sessionId)
            viewModelScope.launch(io) {
                repo.persistMessage(msg, sessionId, acceptedRevision)
            }
        }
    }

    // ── Session management ───────────────────────────────────────────────

    fun interruptSession(onDispatched: (() -> Unit)? = null) {
        val sessionId = runtimeSessionId ?: return
        // session.interrupt requires the turn's execution generation (the live gateway
        // refuses it bare as stale_generation). With no known generation there is no safe
        // verb to send, so do not send anything.
        val generation =
            executionGeneration ?: run {
                HermesLog.w(TAG, "Ignoring session.interrupt: execution generation unknown")
                return
            }
        viewModelScope.launch(io) {
            wsClient.edge.fireAndForget(
                WsContracts.sessionInterrupt,
                InterruptParams(sessionId = sessionId, executionGeneration = generation),
            ) { id ->
                trackRequest(id, WsMethods.SESSION_INTERRUPT)
                onDispatched?.invoke()
            }
        }
    }

    internal var sessionCreateCounter = 0L

    /** Liveness timer for the newest unacknowledged `session.create`. */
    internal var sessionCreateJob: Job? = null
    private var statusPillJob: Job? = null

    // ── Likivik patch: remember the last-open session so a fresh app launch
    // resumes it instead of blindly creating a new one each time. ──
    internal fun persistLastSession(id: String) {
        preferences.putString(lastSessionKey(), id)
    }

    /**
     * Keyed by profile: a session id from one profile is meaningless in another, and a single
     * global key made the chat resume the previous profile's conversation after a switch.
     * The legacy key is deliberately not migrated — it cannot be attributed to a profile.
     */
    private fun lastSessionKey(): String = SessionPreferenceKeys.lastSession(selectedProfileNow())

    private fun lastSession(): String? = preferences.getString(lastSessionKey())?.takeIf { it.isNotBlank() }

    /** Bounded, profile-keyed transcript cache. Owns its own keying and eviction (see the class). */
    private val transcriptCache = TranscriptCache()

    /** Wall-clock milliseconds, for "how long has this been out of date". */
    private fun nowMs(): Long = nowMillis()

    /**
     * Drop the open conversation when the profile changes.
     *
     * Mirrors `switchSession`'s invalidation so late answers for the old profile's session are
     * inert, then leaves the pane empty or on the new profile's own last session.
     */
    private fun resetConversationForProfileChange() {
        clearPrivilegedControls()
        promptTracker.clear()
        invalidateHistoryRefresh()
        uiStateMutable.value.currentSessionId?.let(repo::invalidateReplacementWrites)
        conversationGeneration++
        invalidateResumeRequests()
        sessionCreateCounter++
        sessionCreateJob?.cancel()
        sessionCreateJob = null
        runtimeSessionId = null
        executionGeneration = null
        streamingController.resetStreaming()
        streamingStateMutable.update { StreamingState() }
        ActiveSessionHolder.set(null, null)
        dispatch(ChatIntent.ProfileChanged)
    }

    // ── Likivik patch: per-session rail customization (icon emoji only; the
    // name shown equals the real session title, renamed via session.title) ──
    // RailMeta is a top-level model in ui/chat/RailMeta.kt.

    private val _railMeta =
        MutableStateFlow(
            loadRailMeta(),
        )
    val railMeta: StateFlow<Map<String, RailMeta>> = _railMeta.asStateFlow()

    private fun loadRailMeta(): Map<String, RailMeta> {
        val all = preferences.allStrings()
        val map = mutableMapOf<String, RailMeta>()
        for ((key, value) in all) {
            if (key.startsWith("icon_") && value is String) {
                map[key.removePrefix("icon_")] = RailMeta(value.takeIf { it.isNotEmpty() })
            }
        }
        return map
    }

    fun saveRailMeta(
        sessionId: String,
        icon: String?,
    ) {
        val cleanIcon = icon?.takeIf { it.isNotEmpty() }
        if (cleanIcon == null) {
            preferences.remove("icon_$sessionId")
        } else {
            preferences.putString("icon_$sessionId", cleanIcon)
        }
        _railMeta.value = _railMeta.value + (sessionId to RailMeta(cleanIcon))
    }

    /**
     * Likivik patch: rename the session's real title on the server
     * (`session.title`). The rail name equals the actual session name — this
     * updates the header and every surface, not just the rail. Optionally sets
     * a rail icon (local decoration) in the same go.
     */
    fun renameSession(
        sessionId: String,
        newTitle: String,
        icon: String?,
    ) {
        saveRailMeta(sessionId, icon)
        // Icon-only edit (empty title = keep current): no server round-trip.
        val title =
            when (val plan = planRename(newTitle)) {
                RenamePlan.IconOnly -> return
                is RenamePlan.Title -> plan.title
            }
        // ALWAYS resume first — single deterministic path. The gateway reaps
        // detached runtimes (WS grace reaper), so a session the app still
        // considers "live" (cached runtime id) can already be reaped
        // server-side: even CURRENT-session renames 4001 with a bare
        // session.title ("detached/reaped runtime; client should resume the
        // stored session" — the gateway's own guidance). Resume is idempotent:
        // live sessions return the fast-path payload, detached ones are
        // re-registered; the ack then fires the title by the stable
        // session_key (storage id).
        val renameResumeFence = captureResumeFence(sessionId)
        wsClient.edge.fireAndForget(
            WsContracts.sessionResume,
            SessionResumeParams(sessionId = sessionId, omitMessages = true),
        ) { id ->
            pendingRequests[id] =
                PendingRpcRequest(
                    method = WsMethods.SESSION_RESUME,
                    resumeSessionId = sessionId,
                    resumeFence = renameResumeFence,
                    pendingRenameTitle = title,
                    pendingRenameIcon = icon,
                )
        }
        // Reflect immediately in the local session list.
        uiStateMutable.update { state ->
            state.copy(
                transcript =
                    state.transcript.copy(
                        chatTitle = if (state.currentSessionId == sessionId) title else state.chatTitle,
                    ),
                rail =
                    state.rail.copy(
                        sessions =
                            state.sessions.map {
                                if (it.id == sessionId) it.copy(title = title) else it
                            },
                    ),
            )
        }
    }

    internal fun sendSessionTitle(
        runtimeSessionId: String,
        title: String,
    ) {
        viewModelScope.launch(io) {
            wsClient.edge.fireAndForget(
                WsContracts.sessionTitle,
                SessionTitleParams(sessionId = runtimeSessionId, title = title),
                // Tracked so a rejection is attributed to session.title and
                // handled here instead of falling through to the reducer's raw
                // JsonRpcError banner.
                onSent = { id ->
                    pendingRequests[id] =
                        PendingRpcRequest(
                            method = WsMethods.SESSION_TITLE,
                            titleTargetId = runtimeSessionId,
                        )
                },
            )
        }
    }

    /**
     * `session.delete` is refused with 4023 while the target is LIVE on the
     * gateway (the agent's next flush would trip a foreign key), and
     * `session.close` — like every session-scoped RPC — resolves an EXACT live
     * runtime id (`_pop_session_by_id` pops the `_sessions` key). The stored id
     * the rail holds is not that key, so resume it once to learn the runtime
     * sid, close it, then retry the stored delete.
     */
    private fun startCloseThenDelete(storedId: String) {
        val closeResumeFence = captureResumeFence(storedId)
        wsClient.edge.fireAndForget(
            WsContracts.sessionResume,
            SessionResumeParams(sessionId = storedId, omitMessages = true),
        ) { id ->
            pendingRequests[id] =
                PendingRpcRequest(
                    method = WsMethods.SESSION_RESUME,
                    resumeSessionId = storedId,
                    resumeFence = closeResumeFence,
                    deleteSessionId = storedId,
                    closeAfterResume = true,
                )
        }
    }

    internal fun sendCloseSession(
        runtimeSessionId: String,
        storedId: String,
    ) {
        wsClient.edge.fireAndForget(
            WsContracts.sessionClose,
            SessionCloseParams(sessionId = runtimeSessionId),
            onSent = { id ->
                pendingRequests[id] =
                    PendingRpcRequest(
                        method = WsMethods.SESSION_CLOSE,
                        deleteSessionId = storedId,
                    )
            },
        )
    }

    internal fun sendDeleteSession(
        storedId: String,
        retried: Boolean = false,
    ) {
        val requestId =
            wsClient.edge.fireAndForget(
                WsContracts.sessionDelete,
                SessionDeleteParams(sessionId = storedId),
                onSent = { id ->
                    pendingRequests[id] =
                        PendingRpcRequest(
                            method = WsMethods.SESSION_DELETE,
                            deleteSessionId = storedId,
                            deleteRetried = retried,
                        )
                },
            )
        // A frame that was refused and not queued produces no error event at all, so the request
        // would sit pending forever while the rail showed the row as gone. Give it a deadline; an
        // answer (success or the 4023 path) removes the request and cancels this by absence.
        viewModelScope.launch {
            delay(SESSION_DELETE_TIMEOUT_MS)
            if (pendingRequests.remove(requestId) != null) {
                HermesLog.w(TAG, "session.delete timed out (target=$storedId)")
                uiStateMutable.update {
                    it.copy(
                        transcript =
                            it.transcript.copy(
                                isLoading = false,
                                errorMessage = "Delete failed: no answer from the gateway",
                            ),
                    )
                }
                // Re-read the rail: the row may still exist server-side, and only the list knows.
                refreshSessions()
            }
        }
    }

    /**
     * The rail's delete for the row the user is reading.
     *
     * The gateway refuses `session.delete` while that id owns a live runtime (4023), and the screen
     * used to skip the request entirely, so the menu item did nothing at all. Instead: switch to the
     * next rail row, then delete the session just left — the switch closes the old runtime, so the
     * delete that follows is the one the gateway accepts.
     */
    fun deleteActiveRailSession(sessionId: String) {
        if (sessionId != uiStateMutable.value.currentSessionId) {
            deleteRailSession(sessionId)
            return
        }
        val next = uiStateMutable.value.sessions.firstOrNull { it.id != sessionId }
        if (next == null) {
            uiStateMutable.update {
                it.copy(
                    transcript =
                        it.transcript.copy(
                            isLoading = false,
                            errorMessage = "Delete failed: this is the only session",
                        ),
                )
            }
            return
        }
        // Same coroutine, so the switch's resume is sent before the delete frame: `switchSession`
        // dispatches its own work, and a delete queued ahead of it would reach a live runtime.
        viewModelScope.launch(io) {
            switchSession(next.id)
            deleteRailSession(sessionId)
        }
    }

    fun togglePinSession(sessionId: String) {
        val tree = projectTreeRepository.state.value.tree ?: return
        val session = tree.findSession(sessionId) ?: return
        val pinned = session.pinned != true
        viewModelScope.launch(io) {
            when (val outcome = sessionPinWriter.setPinned(sessionId, pinned, selectedProfileNow())) {
                PinWriteOutcome.Committed -> projectTreeRepository.refresh(force = true)
                is PinWriteOutcome.Failed ->
                    HermesLog.w(
                        TAG,
                        "pin write failed (${outcome.code}: ${outcome.reason}, target=$sessionId)",
                    )
            }
        }
    }

    /**
     * Likivik patch: delete a session from the rail's long-press menu.
     * Fire-and-forget over the WS socket, then drop it from the local list
     * (and pins) immediately so the rail reflects reality without waiting
     * for the next session.list round-trip.
     */
    fun deleteRailSession(sessionId: String) {
        // A delete is a frame; with no socket the frame is dropped and the row
        // comes back on the next session.list with nobody the wiser. Refuse
        // before touching the rail instead of after.
        if (wsClient.connectionStatus.value != ConnectionStatus.CONNECTED) {
            HermesLog.w(TAG, "session.delete skipped: not connected (target=$sessionId)")
            uiStateMutable.update {
                it.copy(
                    transcript = it.transcript.copy(isLoading = false, errorMessage = "Delete failed: not connected"),
                )
            }
            return
        }
        // session.delete takes the STORED id (it deletes the DB row and refuses
        // only when that id belongs to a live runtime, 4023) — which is exactly
        // what the rail holds from session.list.
        sendDeleteSession(sessionId)
        requestRailRefresh(force = true)
    }

    /**
     * Ask the gateway for a fresh conversation.
     *
     * `session.create` is fire-and-forget over a socket that may be mid-drop.
     * [HermesWsClient.send] queues the frame while the socket is down and drops
     * it outright once credentials were cleared, and neither path reports back
     * — so an unlucky tap could leave Chat with no session at all:
     * `currentSessionId` and `runtimeSessionId` already discarded,
     * `isSessionReady` false, Send disabled, and nothing in flight to recover
     * it. That is the "leave the chat screen and come back a few times" state;
     * re-entering only helped because a later `gateway.ready` happened to issue
     * another create.
     *
     * The old code only cleared the spinner after ten seconds, which hid the
     * symptom without producing a session. Retry the request on a deadline
     * instead, and surface an actionable error once the attempts are spent.
     */
    fun createNewSession(
        setLoading: Boolean = true,
        onDispatched: (() -> Unit)? = null,
    ) {
        clearPrivilegedControls()
        promptTracker.clear()
        invalidateHistoryRefresh()
        uiStateMutable.value.currentSessionId?.let(repo::invalidateReplacementWrites)
        conversationGeneration++
        invalidateResumeRequests()
        val generation = ++sessionCreateCounter
        sessionCreateJob?.cancel()
        sessionCreateJob = null
        runtimeSessionId = null
        executionGeneration = null
        ActiveSessionHolder.set(null)
        uiStateMutable.update { it.afterNewSession(setLoading) }
        streamingStateMutable.update { StreamingState() }
        streamingController.resetStreaming()
        sendSessionCreate(generation = generation, attempt = 1, onDispatched = onDispatched)
    }

    /**
     * Issue one `session.create` attempt and arm its liveness deadline.
     *
     * The deadline is fenced on [generation] so a superseded attempt can never
     * retry on behalf of a newer one, and it stands down as soon as the session
     * is ready — an ack, not a fixed sleep, ends the cycle.
     */
    private fun sendSessionCreate(
        generation: Long,
        attempt: Int,
        onDispatched: (() -> Unit)? = null,
    ) {
        viewModelScope.launch(io) {
            wsClient.edge.fireAndForget(
                WsContracts.sessionCreate,
                SessionCreateParams(source = "gui"),
            ) { id ->
                trackCreateRequest(id, generation)
                onDispatched?.invoke()
            }
        }

        // Historical behavior: unit tests never armed the safety timer. Keep
        // that unless a test opts into the retry path by injecting a delay.
        val injectedDelay = sessionCreateRetryDelayMs
        if (injectedDelay == null && isTestEnvironment()) return
        val delayMs = injectedDelay ?: SESSION_CREATE_TIMEOUT_MS

        sessionCreateJob =
            viewModelScope.launch {
                delay(delayMs)
                if (generation != sessionCreateCounter) return@launch
                if (uiStateMutable.value.isSessionReady) return@launch
                if (attempt < SESSION_CREATE_MAX_ATTEMPTS) {
                    HermesLog.w(TAG, "session.create unacknowledged — retrying (attempt ${attempt + 1})")
                    sendSessionCreate(generation = generation, attempt = attempt + 1)
                } else {
                    HermesLog.w(TAG, "session.create gave up after $attempt attempts")
                    val msg = resolver.get(Res.string.chat_new_session_failed)
                    uiStateMutable.update {
                        it.copy(
                            transcript = it.transcript.copy(isLoading = false, errorMessage = msg),
                        )
                    }
                }
            }
    }

    // ── Rail refresh (REST) ──────────────────────────────────────────────
    //
    // The rail reads REST, not the `session.list` RPC: REST returns the gateway's own
    // rows, so `last_active` — the activity timestamp the stale fold needs — survives.
    // The RPC builds a hand-picked summary and drops that field.
    //
    // Reconciliation is "newest response wins". The WS `session.list` reply is only a
    // signal that the list changed, never a second copy to merge: a monotonic token
    // keeps a slow response from painting over a newer list, and a failure keeps the
    // last-good rows instead of blanking the rail.

    fun loadSessions() {
        // The RPC round-trip stays as the *trigger* — the rest of the app still expects
        // this handshake — but its rows are ignored: the rail's rows come from the
        // server project tree.
        viewModelScope.launch(io) {
            wsClient.edge.fireAndForget(
                WsContracts.sessionList,
                SessionListParams(),
            ) { id -> trackRequest(id, WsMethods.SESSION_LIST) }
        }
        requestRailRefresh(force = false)
    }

    /**
     * User-triggered rail refresh (pull-to-refresh / the top-bar refresh icon).
     */
    fun refreshSessions() {
        uiStateMutable.update {
            it.copy(
                rail = it.rail.copy(railRefreshing = true),
            )
        }
        requestRailRefresh(force = true)
    }

    /** Foreground re-entry: refresh quietly — the user did not ask for a spinner. */
    fun onAppForegrounded() = requestRailRefresh(force = true)

    private val projectTreeClient by lazy {
        ProjectTreeClient(wsClient.edge)
    }

    private val projectTreeRepository by lazy {
        ProjectTreeRepository(
            fetchTree = { projectTreeClient.fetchTree() },
            fetchProjectPage = { projectId, cursor -> projectTreeClient.fetchProjectPage(projectId, cursor) },
            launch = { block -> viewModelScope.launch(io) { block() } },
            now = { nowMillis() },
            backoffMs = ::railBackoffMs,
            minIntervalMs = RAIL_MIN_INTERVAL_MS,
            profileKey = { selectedProfileNow() },
        )
    }

    private val sessionPinWriter by lazy {
        SessionPinWriter(
            fetchSnapshot = { sessionId, profile -> api.hermesApi.getSessionMutationSnapshot(sessionId, profile) },
            renameSession = { sessionId, body -> api.hermesApi.renameSession(sessionId, body) },
        )
    }

    private var railExpansionInitialized = false
    private val railAttemptedPages = mutableSetOf<String>()

    internal fun requestRailRefresh(force: Boolean) {
        if (force) railAttemptedPages.clear()
        projectTreeRepository.refresh(force)
    }

    private fun applyProjectTreeState(treeState: ProjectTreeState) {
        val current = uiStateMutable.value
        val tree = treeState.tree
        val profile = selectedProfileNow()
        val initializing = !railExpansionInitialized
        if (initializing && tree != null) railExpansionInitialized = true
        val expanded =
            if (initializing && tree != null) {
                loadExpandedProjectIds(profile).ifEmpty {
                    defaultExpandedProjectIds(tree, current.currentSessionId)
                }
            } else {
                current.rail.expandedProjectIds
            }
        val prefs = if (initializing) loadRailPreferences(preferences, profile) else current.rail.preferences
        val oldExpanded =
            if (initializing) {
                loadRailOldExpanded(
                    preferences,
                    profile,
                )
            } else {
                current.rail.oldExpandedProjectIds
            }
        withTree(
            uiStateMutable,
            tree,
            expanded,
            treeState.refreshing,
            railLoadStatusOf(treeState.status),
            prefs,
            oldExpanded,
            treeState.loadingProjectIds,
        )
        autoLoadExpandedPages(tree)
    }

    private fun loadExpandedProjectIds(profile: String?): Set<String> =
        preferences.getStringSet(SessionPreferenceKeys.railExpanded(profile))

    fun toggleProjectExpanded(projectId: String) {
        val tree = projectTreeRepository.state.value.tree ?: return
        val current = uiStateMutable.value
        val expanded =
            if (projectId in current.rail.expandedProjectIds) {
                current.rail.expandedProjectIds - projectId
            } else {
                current.rail.expandedProjectIds + projectId
            }
        preferences.putStringSet(SessionPreferenceKeys.railExpanded(selectedProfileNow()), expanded)
        withTree(
            uiStateMutable,
            tree,
            expanded,
            current.rail.railRefreshing,
            current.rail.railStatus,
            loadingProjectIds = projectTreeRepository.state.value.loadingProjectIds,
        )
        autoLoadExpandedPages(tree)
    }

    fun expandAllProjects() {
        val tree = projectTreeRepository.state.value.tree ?: return
        val current = uiStateMutable.value
        val expanded = tree.projects.map { it.id }.toSet()
        preferences.putStringSet(SessionPreferenceKeys.railExpanded(selectedProfileNow()), expanded)
        withTree(
            uiStateMutable,
            tree,
            expanded,
            current.rail.railRefreshing,
            current.rail.railStatus,
            loadingProjectIds = projectTreeRepository.state.value.loadingProjectIds,
        )
        autoLoadExpandedPages(tree)
    }

    fun collapseAllProjects() {
        val tree = projectTreeRepository.state.value.tree ?: return
        val current = uiStateMutable.value
        preferences.putStringSet(SessionPreferenceKeys.railExpanded(selectedProfileNow()), emptySet())
        withTree(
            uiStateMutable,
            tree,
            emptySet(),
            current.rail.railRefreshing,
            current.rail.railStatus,
            loadingProjectIds = projectTreeRepository.state.value.loadingProjectIds,
        )
    }

    fun setRailGroupOrder(order: RailGroupOrder) = updateRailPreferences { it.copy(groupOrder = order) }

    fun setRailSessionOrder(order: RailSessionOrder) = updateRailPreferences { it.copy(sessionOrder = order) }

    fun setRailPinnedOnly(pinnedOnly: Boolean) = updateRailPreferences { it.copy(pinnedOnly = pinnedOnly) }

    fun setRailSource(source: String?) = updateRailPreferences { it.copy(source = source) }

    fun setRailProjectFilter(selectedProjects: Set<String>?) =
        updateRailPreferences {
            it.copy(
                selectedProjects =
                    selectedProjects?.takeIf {
                            selected ->
                        selected.isNotEmpty()
                    },
            )
        }

    fun toggleOldSection(projectId: String) {
        val tree = projectTreeRepository.state.value.tree ?: return
        val current = uiStateMutable.value
        val oldExpanded =
            if (projectId in current.rail.oldExpandedProjectIds) {
                current.rail.oldExpandedProjectIds - projectId
            } else {
                current.rail.oldExpandedProjectIds + projectId
            }
        saveRailOldExpanded(preferences, selectedProfileNow(), oldExpanded)
        withTree(
            uiStateMutable,
            tree,
            current.rail.expandedProjectIds,
            current.rail.railRefreshing,
            current.rail.railStatus,
            oldExpanded = oldExpanded,
        )
    }

    private fun updateRailPreferences(transform: (RailPreferences) -> RailPreferences) {
        val tree = projectTreeRepository.state.value.tree ?: return
        val current = uiStateMutable.value
        val next = transform(current.rail.preferences)
        saveRailPreferences(preferences, selectedProfileNow(), next)
        withTree(
            uiStateMutable,
            tree,
            current.rail.expandedProjectIds,
            current.rail.railRefreshing,
            current.rail.railStatus,
            next,
        )
        autoLoadExpandedPages(tree)
    }

    private fun autoLoadExpandedPages(tree: ProjectTree?) {
        if (tree == null) return
        val rail = uiStateMutable.value.rail
        val requests =
            autoLoadProjects(
                tree = tree,
                expandedProjectIds = rail.expandedProjectIds,
                attemptedKeys = railAttemptedPages,
                loadingProjectIds = rail.loadingProjectIds,
            )
        for ((projectId, cursor) in requests) {
            railAttemptedPages += "$projectId|$cursor"
            projectTreeRepository.loadProjectPage(projectId, cursor)
        }
    }

    /**
     * Switching sessions reveals the owner group without collapsing any other expanded group,
     * and opens the old section when the active session is folded there so it can be scrolled to.
     */
    private fun revealOwnerForSession(sessionId: String) {
        val tree = projectTreeRepository.state.value.tree ?: return
        val current = uiStateMutable.value
        val expanded = expandOwner(current.rail.expandedProjectIds, tree, sessionId)
        val owner = tree.ownerProject(sessionId)
        val session = tree.findSession(sessionId)
        val nowSec = nowMs() / 1000L
        val activity =
            session?.let {
                    s ->
                s.lastActive?.takeIf { it > 0.0 } ?: s.startedAt?.takeIf { it > 0.0 } ?: s.endedAt?.takeIf { it > 0.0 }
            }
        val isOldActive = activity != null && session.pinned != true && nowSec - activity >= RAIL_OLD_AFTER_SECONDS
        var oldExpanded = current.rail.oldExpandedProjectIds
        if (isOldActive && owner != null && owner.id !in oldExpanded) {
            oldExpanded = oldExpanded + owner.id
            saveRailOldExpanded(preferences, selectedProfileNow(), oldExpanded)
        }
        if (expanded == current.rail.expandedProjectIds && oldExpanded == current.rail.oldExpandedProjectIds) return
        if (expanded != current.rail.expandedProjectIds) {
            preferences.putStringSet(SessionPreferenceKeys.railExpanded(selectedProfileNow()), expanded)
        }
        withTree(
            uiStateMutable,
            tree,
            expanded,
            current.rail.railRefreshing,
            current.rail.railStatus,
            oldExpanded = oldExpanded,
        )
        autoLoadExpandedPages(tree)
    }

    fun loadMoreProject(
        projectId: String,
        cursor: String,
    ) {
        projectTreeRepository.loadProjectPage(projectId, cursor)
    }

    private fun withTree(
        stateFlow: MutableStateFlow<ChatUiState>,
        tree: ProjectTree?,
        expanded: Set<String>,
        refreshing: Boolean,
        status: RailLoadStatus,
        prefs: RailPreferences = stateFlow.value.rail.preferences,
        oldExpanded: Set<String> = stateFlow.value.rail.oldExpandedProjectIds,
        loadingProjectIds: Set<String> = stateFlow.value.rail.loadingProjectIds,
    ) {
        val sessions = tree?.flatSessions().orEmpty()
        val nowSec = nowMs() / 1000L
        stateFlow.update { state ->
            val newTitle = sessions.find { it.id == state.currentSessionId }?.title
            val built =
                tree?.let {
                    projectRailRows(
                        tree = it,
                        expandedProjectIds = expanded,
                        currentSessionId = state.currentSessionId,
                        preferences = prefs,
                        nowSeconds = nowSec,
                        oldExpandedProjectIds = oldExpanded,
                        loadingProjectIds = loadingProjectIds,
                    )
                }
            val updated =
                state.copy(
                    transcript = state.transcript.copy(chatTitle = newTitle ?: state.chatTitle),
                    rail =
                        state.rail.copy(
                            sessions = sessions,
                            rows = built?.rows ?: emptyList(),
                            expandedProjectIds = expanded,
                            railRefreshing = refreshing,
                            railStatus = status,
                            preferences = prefs,
                            projectOptions = built?.projects ?: emptyList(),
                            railSources = built?.sources ?: emptyList(),
                            oldExpandedProjectIds = oldExpanded,
                            loadingProjectIds = loadingProjectIds,
                        ),
                )
            val currentId = updated.currentSessionId
            val count = currentId?.let { id -> sessions.find { it.id == id }?.messageCount }
            if (currentId != null && count != null) {
                withHasOlderRepaired(updated, currentId, count)
            } else {
                updated
            }
        }
    }

    private fun railBackoffMs(failures: Int): Long =
        (RAIL_MIN_INTERVAL_MS shl (failures - 1).coerceIn(0, 5)).coerceAtMost(RAIL_BACKOFF_MAX_MS)

    private fun fetchCommandCatalog() {
        viewModelScope.launch(io) {
            wsClient.edge.fireAndForget(
                WsContracts.commandsCatalog,
                CommandsCatalogParams(),
                onSent = { id -> trackRequest(id, WsContracts.commandsCatalog.method) },
            )
        }
    }

    /**
     * Top up the context meter's denominator from `GET /api/model/info`.
     *
     * Only a fallback: it covers the window between opening a session and its
     * first turn, before the gateway has pushed a live `context_max`. The
     * numerator is never sourced from REST — see [ContextUsage].
     */
    private fun fetchModelContextLength() {
        viewModelScope.launch(io) {
            when (val result = safeApiCall(operation = "load model info") { api.hermesApi.getModelInfo() }) {
                is NetworkResult.Success -> {
                    val length =
                        result.data.effectiveContextLength
                            ?: result.data.autoContextLength
                    if (length != null && length > 0L) {
                        dispatch(ChatIntent.ModelContextMeasured(length, result.data.qualifiedModel))
                    }
                }

                is NetworkResult.Failure -> Unit
            }
        }
    }

    fun refreshCurrentSession() {
        val sessionId = uiStateMutable.value.currentSessionId ?: return
        loadSessionMessages(sessionId)
    }

    fun refreshSettings() {
        dispatch(ChatIntent.TypingSettingsLoaded(store.isTypingEffectEnabled(), store.getTypingEffectDelayMs()))
    }

    // ── In-session model picker (issue #589) ─────────────────────────────

    // The "/model" rule itself lives in SendPlan.kt as `isBareModelCommand`, so it can be
    // tested without a ViewModel; this section only holds the picker's cache.

    /** Preload model options so the picker opens instantly (no spinner on /model). */
    private fun preloadModelOptions() {
        viewModelScope.launch(io) {
            val result =
                safeApiCall(operation = "load model options") {
                    api.hermesApi.getModelOptions(refresh = false)
                }
            when (result) {
                is NetworkResult.Success -> {
                    cachedModelOptions = result.data.providers.orEmpty()
                    val pinnedModels = store.getPinnedModels()
                    uiStateMutable.update {
                        it.copy(
                            overlays =
                                it.overlays.copy(
                                    modelPickerProviders = cachedModelOptions,
                                    modelPickerPinned = pinnedModels,
                                    modelInventoryResolved = true,
                                ),
                        )
                    }
                }

                is NetworkResult.Failure -> {
                    uiStateMutable.update {
                        it.copy(
                            overlays = it.overlays.afterModelInventoryResolved(),
                        )
                    }
                }
            }
        }
    }

    /**
     * Open the in-session model picker. Uses the preloaded options if available
     * (instant open); otherwise shows a loading state and fetches them. The
     * `/model` slash command is the supported session hot-swap mechanism per the
     * backend contract (issue #589).
     */
    fun openModelPicker() {
        val hasCached = cachedModelOptions.isNotEmpty()
        val pinnedModels = store.getPinnedModels()
        uiStateMutable.update {
            it.copy(
                overlays =
                    it.overlays.copy(
                        showModelPicker = true,
                        modelPickerProviders = if (hasCached) cachedModelOptions else emptyList(),
                        modelPickerPinned = pinnedModels,
                        modelPickerLoading = !hasCached,
                    ),
            )
        }
        if (!hasCached) {
            refreshModelOptions()
        }
    }

    /** Re-fetch options (pull-to-refresh style) when the picker is already open. */
    fun refreshModelOptions() {
        uiStateMutable.update {
            it.copy(
                overlays = it.overlays.afterModelRefreshStarted(),
            )
        }
        viewModelScope.launch(io) {
            val result =
                safeApiCall(operation = "load model options") {
                    api.hermesApi.getModelOptions(refresh = true)
                }
            when (result) {
                is NetworkResult.Success -> {
                    cachedModelOptions = result.data.providers.orEmpty()
                    uiStateMutable.update {
                        it.copy(
                            overlays =
                                it.overlays.copy(
                                    modelPickerProviders = cachedModelOptions,
                                    modelPickerLoading = false,
                                    modelInventoryResolved = true,
                                ),
                        )
                    }
                }

                is NetworkResult.Failure -> {
                    uiStateMutable.update {
                        it.copy(
                            transcript =
                                it.transcript.copy(
                                    errorMessage = "Failed to load models: ${result.error.message}",
                                ),
                            overlays = it.overlays.copy(modelPickerLoading = false, modelInventoryResolved = true),
                        )
                    }
                }
            }
        }
    }

    fun closeModelPicker() {
        uiStateMutable.update {
            it.copy(
                overlays = it.overlays.afterModelPickerClosed(),
            )
        }
    }

    fun togglePinModel(
        providerSlug: String,
        modelName: String,
    ) {
        val currentPinned = store.getPinnedModels().toMutableList()
        val target = PinnedModel(providerSlug, modelName)
        if (currentPinned.contains(target)) {
            currentPinned.remove(target)
        } else {
            currentPinned.add(target)
        }
        store.savePinnedModels(currentPinned)
        uiStateMutable.update {
            it.copy(
                overlays = it.overlays.afterPinnedModelsChanged(currentPinned),
            )
        }
    }

    /** Hot-swap only the current live session through the awaited config.set RPC. */
    fun sendSlashModel(
        provider: String,
        model: String,
    ) {
        uiStateMutable.update {
            it.copy(
                overlays = it.overlays.afterModelPickerClosed(),
            )
        }
        applySessionModel(
            spec = "$model --provider $provider --session",
            displayLabel = "$provider/$model",
        )
    }

    fun confirmModelSwitch() {
        val pending = uiStateMutable.value.modelSwitchConfirmation ?: return
        if (runtimeSessionId != pending.sessionId) {
            // `resolver.get` is `suspend`; the `onClick` surface this
            // method is wired to is not, so we hoist the message
            // resolution into a one-shot launch before publishing the
            // error.
            viewModelScope.launch {
                val msg = resolver.get(Res.string.chat_model_switch_session_changed)
                uiStateMutable.update {
                    it.copy(
                        transcript = it.transcript.copy(errorMessage = msg),
                        overlays = it.overlays.afterModelSwitchConfirmationDismissed(),
                    )
                }
            }
            return
        }
        uiStateMutable.update {
            it.copy(
                overlays = it.overlays.afterModelSwitchConfirmationDismissed(),
            )
        }
        applySessionModel(
            spec = pending.spec,
            displayLabel = pending.displayLabel,
            confirmExpensive = true,
        )
    }

    fun cancelModelSwitchConfirmation() {
        uiStateMutable.update {
            it.copy(
                overlays = it.overlays.afterModelSwitchConfirmationDismissed(),
            )
        }
    }

    /**
     * Generation half of [RequestContext] for chat.
     *
     * Constant on purpose: chat has one socket per conversation, so unlike the HTTP screens there is no
     * client rebuild to outlive. A constant keeps [RequestContext.isStaleAgainst] total instead of
     * leaving a field that is never compared.
     */
    private val chatTransportGeneration = 0L

    /**
     * The answer's address, as it stands now.
     *
     * Chat travels on one socket per conversation, so the session is the transport identity and the HTTP client
     * generation is not part of it. Both sides carry the same constant so the comparison stays total — what is
     * actually compared is the conversation and the account.
     */
    private fun currentRequestContext(): RequestContext =
        RequestContext(runtimeSessionId, chatTransportGeneration, selectedProfileNow())

    private fun applySessionModel(
        spec: String,
        displayLabel: String? = null,
        confirmExpensive: Boolean = false,
        recordUsage: Boolean = false,
    ) {
        val sessionId = runtimeSessionId
        if (sessionId == null) {
            // `resolver.get` is `suspend`; this method is wired to
            // non-suspend UI surfaces, so we resolve the error in a
            // one-shot launch before publishing it.
            viewModelScope.launch {
                val msg = resolver.get(Res.string.chat_model_switch_no_session)
                uiStateMutable.update {
                    it.copy(
                        transcript = it.transcript.copy(errorMessage = msg),
                    )
                }
            }
            return
        }
        val requestContext = RequestContext(sessionId, chatTransportGeneration, selectedProfileNow())

        viewModelScope.launch(io) {
            val params =
                ConfigSetParams(
                    key = "model",
                    value = JsonPrimitive(spec),
                    sessionId = sessionId,
                    confirmExpensiveModel = confirmExpensive.takeIf { it },
                )

            try {
                val result = wsClient.edge.request(WsContracts.configSet, params).await()
                // Typed decode with a lenient fallback: a legacy/partial ack (or a gateway that
                // answers only `ok`) must not turn a successful switch into a decode failure.
                // inventory: handled — lenient typed decode, falls back to map parsing below
                val decoded =
                    runCatching { WsContracts.configSet.decodeResult(result) }.getOrNull()
                if (decoded?.confirmRequired == true) {
                    val message =
                        decoded.confirmMessage
                            ?.takeIf { it.isNotBlank() }
                            ?: resolver.get(Res.string.chat_model_confirm_default_message)
                    uiStateMutable.update {
                        if (requestContext.isStaleAgainst(currentRequestContext())) return@update it
                        it.copy(
                            overlays =
                                it.overlays.copy(
                                    modelSwitchConfirmation =
                                        ModelSwitchConfirmation(
                                            message = message,
                                            spec = spec,
                                            displayLabel = displayLabel,
                                            sessionId = sessionId,
                                        ),
                                ),
                        )
                    }
                    return@launch
                }

                val provider = decoded?.provider
                val model = decoded?.model
                val confirmedLabel =
                    if (!provider.isNullOrBlank() && !model.isNullOrBlank()) {
                        "$provider/$model"
                    } else {
                        displayLabel
                    }
                dispatch(
                    ChatIntent.SessionModelConfirmed(confirmedLabel),
                ) { !requestContext.isStaleAgainst(currentRequestContext()) }
                if (recordUsage) recordAcceptedSlash("/model")
            } catch (e: HermesWsClient.HermesRpcException) {
                val msg = resolver.get(Res.string.chat_model_switch_failed, e.message ?: "")
                uiStateMutable.update {
                    if (requestContext.isStaleAgainst(currentRequestContext())) return@update it
                    it.copy(
                        transcript = it.transcript.copy(errorMessage = msg),
                        overlays = it.overlays.afterModelSwitchConfirmationDismissed(),
                    )
                }
            }
        }
    }

    private fun recordAcceptedSlash(command: String) {
        val commandName = command.split(" ", limit = 2)[0].lowercase()
        viewModelScope.launch {
            slashUsageStore.recordUse(selectedGatewayId(), commandName)
        }
    }

    fun consumeOpenHistoryRequest() {
        dispatch(ChatIntent.HistorySheetRequested(false))
    }

    /**
     * Set the reasoning effort level for the current session.
     *
     * Updates the UI optimistically and sends a `config.set` RPC to the
     * backend. The level applies per-session via the runtime session ID.
     * If [level] is null it resets to the model's default.
     *
     * @param level One of "low", "medium", "high", or null for default.
     */
    fun setReasoningLevel(level: String?) {
        dispatch(ChatIntent.ReasoningLevelChanged(level))
        val sessionId = runtimeSessionId ?: return
        if (level == null) return // null = model default, no need to send WS
        viewModelScope.launch(io) {
            wsClient.edge.fireAndForget(
                WsContracts.configSet,
                ConfigSetParams(
                    key = "reasoning",
                    value = JsonPrimitive(level),
                    sessionId = sessionId,
                ),
            ) { id -> trackRequest(id, WsMethods.CONFIG_SET) }
        }
    }

    private fun requestRailReveal(sessionId: String) {
        revealOwnerForSession(sessionId)
        railRevealSequence++
        val request = RailRevealRequest(sessionId = sessionId, sequence = railRevealSequence)
        uiStateMutable.update { state ->
            state.copy(rail = state.rail.copy(revealRequest = request))
        }
    }

    fun switchSession(
        sessionId: String,
        revealInRail: Boolean = false,
    ) {
        if (revealInRail) requestRailReveal(sessionId)
        if (sessionId == uiStateMutable.value.currentSessionId) return

        clearPrivilegedControls()
        promptTracker.clear()
        invalidateHistoryRefresh()
        uiStateMutable.value.currentSessionId?.let(repo::invalidateReplacementWrites)
        conversationGeneration++
        invalidateResumeRequests()
        // A pending session.create belongs to the conversation the user just
        // left. Retiring the generation makes any late answer inert, and the
        // timer must go with it or it would retry a create into this session.
        sessionCreateCounter++
        sessionCreateJob?.cancel()
        sessionCreateJob = null

        // Reset streaming state before resuming the Desktop session.
        runtimeSessionId = null
        executionGeneration = null
        streamingController.resetStreaming()
        uiStateMutable.update { state ->
            val title = state.sessions.find { s -> s.id == sessionId }?.title ?: "Hermes"
            switchedState(
                state = state,
                sessionId = sessionId,
                cachedMessages = transcriptCache.get(selectedProfileNow(), sessionId),
                title = title,
            )
        }
        // Mirror the active session id app-wide (issue #532).
        ActiveSessionHolder.set(sessionId)
        // Likivik patch: remember this as the last-open session for next launch.
        persistLastSession(sessionId)
        if (!revealInRail) revealOwnerForSession(sessionId)
        streamingStateMutable.update { StreamingState() }
        // Likivik patch: paint from Room cache immediately instead of staring at
        // a blank loading screen while the network round-trip completes. The
        // authoritative refresh below (loadSessionMessages) converges the view.
        loadCachedMessages(sessionId)
        val resumeFence = captureResumeFence(sessionId)
        viewModelScope.launch {
            // Resume the selected desktop session, then load its complete transcript.
            launch(io) {
                if (resumeFence != null && isResumeFenceCurrent(resumeFence)) {
                    wsClient.edge.fireAndForget(
                        WsContracts.sessionResume,
                        SessionResumeParams(sessionId = sessionId, omitMessages = true),
                    ) { id -> trackResumeRequest(id, resumeFence) }
                }
            }
            loadSessionMessages(sessionId)
            loadSessions()
        }
    }

    private fun loadCachedMessages(sessionId: String) {
        val fence = captureCacheLoadFence(sessionId)
        val owner = ++cacheLoadCounter
        activeCacheLoadOwner = owner
        cacheLoadJob?.cancel()
        cacheLoadJob =
            launchHistoryLoad {
                val cachedMessages = repo.loadMessages(sessionId)
                uiStateMutable.update { state ->
                    // Cache is only a blank-transcript fallback. A live, resume,
                    // or server mutation that wins the race owns the transcript.
                    if (isCacheLoadCurrent(fence, owner) && state.messages.isEmpty()) {
                        state.copy(
                            transcript =
                                state.transcript.copy(
                                    messages = cachedMessages,
                                    // Likivik patch v2: do NOT clear isLoading here — the
                                    todos = restoredTodos(state.todos, cachedMessages),
                                    // network fetch (loadSessionMessages) owns the loading
                                    // state. Clearing it raced the fetch completion and
                                    // left freshly-switched sessions stuck on "empty chat".
                                    isLoading = state.isLoading,
                                ),
                        )
                    } else {
                        state
                    }
                }
                if (activeCacheLoadOwner == owner) cacheLoadJob = null
            }
    }

    internal fun loadSessionMessages(sessionId: String) {
        val baselineIds = uiStateMutable.value.messages.mapTo(mutableSetOf()) { it.id }
        retireCacheLoad()
        loadCachedMessages(sessionId)
        chatHistory.refresh(
            sessionId = sessionId,
            baselineIds = baselineIds,
            pageSize = MESSAGE_PAGE_SIZE,
            awaitSessionOperations = { id -> repo.awaitSessionOperations(id) },
        )
    }

    /**
     * Re-run the authoritative load for the open session.
     *
     * This is the only control behind the "out of date" chip: a failed refresh never blanks the
     * transcript, so the user needs a way to ask again without switching sessions.
     */
    fun retryHistory() {
        val state = uiStateMutable.value
        val sessionId = state.currentSessionId ?: return
        if (state.isLoading) return
        loadSessionMessages(sessionId)
    }

    fun loadOlderMessages() {
        val state = uiStateMutable.value
        val sessionId = state.currentSessionId ?: return
        chatHistory.loadOlder(
            sessionId = sessionId,
            hasOlderMessages = state.hasOlderMessages,
            isLoadingOlder = state.isLoadingOlder,
            pageSize = MESSAGE_PAGE_SIZE,
        )
    }

    private fun retireOlderLoad() {
        chatHistory.retireOlder()
    }

    fun syncCurrentSession() {
        val state = uiStateMutable.value
        val sessionId = state.currentSessionId ?: return
        chatHistory.sync(
            sessionId = sessionId,
            isLoading = state.isLoading,
            isLoadingOlder = state.isLoadingOlder,
            isAgentTyping = state.isAgentTyping,
            isStreaming = streamingStateMutable.value.streamingMessage != null,
            newestKey = state.messages.lastOrNull()?.key,
            pageSize = MESSAGE_PAGE_SIZE,
        )
    }

    /**
     * Advances the last-seen anchor to the newest loaded row. Called by the screen while the reader is
     * following the bottom; unread is derived from this key, so older prepends cannot inflate it.
     */
    fun markTranscriptSeen() {
        val state = uiStateMutable.value
        val newestKey = state.messages.lastOrNull()?.key ?: return
        if (state.lastSeenKey == newestKey) return
        uiStateMutable.update { current ->
            if (current.messages.lastOrNull()?.key != newestKey) {
                current
            } else {
                current.copy(
                    transcript =
                        TranscriptReducer.reduce(
                            current.transcript,
                            TranscriptIntent.MarkedSeen(newestKey),
                        ),
                )
            }
        }
    }

    /**
     * Connection transitions (D4). On a WS reconnect, run one key-addressed catch-up read; while the
     * socket is down the screen's 5 s poll covers the tail. A first connect is owned by the gateway-ready
     * refresh, so only a transition into CONNECTED triggers the catch-up.
     */
    fun onConnectionStatusChanged() {
        val status = wsClient.connectionStatus.value
        val previous = lastConnectionStatus
        lastConnectionStatus = status
        if (status == ConnectionStatus.CONNECTED && previous != null && previous != ConnectionStatus.CONNECTED) {
            syncCurrentSession()
        }
    }

    private fun retireSync() {
        chatHistory.retireSync()
    }

    private fun restoredTodos(
        currentTodos: List<TodoItem>,
        messages: List<ChatMessage>,
    ): List<TodoItem> = hydrateTodosFromMessages(messages).ifEmpty { currentTodos }

    internal fun hydrateResumeMessages(
        sessionId: String,
        payload: Any?,
        replaceExisting: Boolean,
    ) {
        val rawMessages = payload as? List<*> ?: return
        val resumedMessages = parseResumeMessages(sessionId, rawMessages, nowMillis())
        if (resumedMessages.isEmpty()) return

        uiStateMutable.update { state ->
            if (state.currentSessionId != sessionId) return@update state
            val hasTranscript =
                !replaceExisting &&
                    state.messages.let(::hasEstablishedTranscript)
            if (hasTranscript) {
                state.copy(
                    transcript = state.transcript.copy(isLoading = false),
                )
            } else {
                // The resume payload is the newest window, not proof of a complete transcript.
                // "Older rows?" is answered from the server's count when the rail already knows it,
                // and from window-fullness when it does not — never from a hardcoded `false`, which
                // left sessions like the Room with server-side history the UI could never reach.
                val knownCount =
                    state.sessions
                        .find { it.id == sessionId }
                        ?.messageCount
                        ?.takeIf { it > 0 }
                val hasOlder =
                    deriveHasOlderMessages(
                        knownCount = knownCount,
                        returned = resumedMessages.size,
                        pageSize = MESSAGE_PAGE_SIZE,
                    )
                state.copy(
                    transcript =
                        state.transcript.copy(
                            messages = resumedMessages,
                            isLoading = false,
                            hasOlderMessages = hasOlder,
                            isLoadingOlder = false,
                        ),
                )
            }
        }
    }

    // ── Issue #724: attach host-path MEDIA: files as real attachments ────
    //
    // The gateway's WebSocket stream delivers the raw `MEDIA:<path>` directive.
    // We retain the path as opaque gateway state and fetch through
    // [GatewayFileClient], which uses the normal authenticated Retrofit client.
    // The directive text is stripped from the message body. Pure parsing lives
    // in [HostMediaExtractor].

    /**
     * ViewModel-side handler for [ReducerEffect.AttachHostMedia]: find the local
     * message by id, convert any `MEDIA:<path>` directives into [Attachment]s
     * (via the authenticated gateway client) and strip them from the text. Role,
     * reasoning, timestamp and existing attachments are preserved; new gateway
     * attachments are appended. Idempotent — skips if gateway attachments for
     * the same paths already exist.
     */
    internal suspend fun attachHostMedia(
        sessionId: String,
        messageId: String,
        acceptedRevision: Long,
    ) {
        val current = uiStateMutable.value.messages.find { it.id == messageId } ?: return
        val content = current.content
        val items = HostMediaExtractor.extract(content)
        if (items.isEmpty()) {
            repo.persistMessage(current, sessionId, acceptedRevision)
            return
        }

        val existingPaths =
            current.attachments
                .orEmpty()
                .mapNotNull { it.gatewayPath }
                .toSet()
        val newAttachments =
            items.mapNotNull { item ->
                val path = mediaStore.normalizePath(item.path) ?: return@mapNotNull null
                if (path in existingPaths) return@mapNotNull null
                Attachment(
                    uri = path,
                    name = mediaNameFromPath(item.path),
                    mimeType = mediaMimeForPath(item.path),
                    size = 0,
                    gatewayPath = path,
                    source = AttachmentSource.GATEWAY,
                )
            }
        if (newAttachments.isEmpty()) {
            repo.persistMessage(current, sessionId, acceptedRevision)
            return
        }

        val updatedMessage =
            current.copy(
                content = HostMediaExtractor.strip(content),
                attachments =
                    (current.attachments.orEmpty() + newAttachments)
                        .distinctBy { it.gatewayPath ?: it.uri },
            )
        uiStateMutable.update { state ->
            state.copy(
                transcript =
                    state.transcript.copy(
                        messages =
                            state.messages.map { msg ->
                                if (msg.id == messageId) updatedMessage else msg
                            },
                    ),
            )
        }
        repo.persistMessage(updatedMessage, sessionId, acceptedRevision)
    }

    /**
     * Open an attachment when its chip/thumbnail is tapped.
     *
     * - LOCAL (user-picked) files: open the original `content://` URI
     *   directly via [android.content.Intent.ACTION_VIEW] — the resolver
     *   already grants read access for the picked document. If that fails
     *   (e.g. the permission lapsed), we copy to cache and retry via
     *   FileProvider so the tap is never a silent no-op.
     * - GATEWAY audio/video: hand a profile-fenced range session to the in-app
     *   player, without materializing the full file or exposing credentials.
     * - Other GATEWAY (agent `MEDIA:`) files: fetch the bytes via
     *   [GatewayFileClient], write them to a cache file, and open with
     *   [android.content.Intent.ACTION_VIEW] through FileProvider.
     *
     * Failures surface through [ChatUiState.openError] (non-blocking
     * snackbar); the tap is never swallowed.
     */
    fun openAttachment(attachment: Attachment) {
        viewModelScope.launch {
            val outcome =
                attachmentOpener.open(attachment) { path ->
                    uiStateMutable.update {
                        it.copy(
                            overlays = it.overlays.afterAttachmentOpening(path),
                        )
                    }
                }
            when (outcome) {
                is AttachmentOpenOutcome.PlayMedia ->
                    uiStateMutable.update {
                        it.copy(
                            overlays = it.overlays.afterMediaPlayerRequested(outcome.request),
                        )
                    }

                AttachmentOpenOutcome.Handled -> Unit

                is AttachmentOpenOutcome.Failed ->
                    showOpenError(
                        when (outcome.error) {
                            AttachmentOpenError.OPEN -> Res.string.attachment_error_open
                            AttachmentOpenError.NOT_FOUND -> Res.string.attachment_error_not_found
                            AttachmentOpenError.ACCESS_DENIED -> Res.string.attachment_error_access_denied
                            AttachmentOpenError.TOO_LARGE -> Res.string.attachment_error_too_large
                            AttachmentOpenError.SESSION_EXPIRED -> Res.string.attachment_error_session_expired
                            AttachmentOpenError.MISSING_GATEWAY_PATH -> Res.string.attachment_error_missing_gateway_path
                        },
                        outcome.name,
                    )
            }
        }
    }

    private suspend fun showOpenError(
        key: org.jetbrains.compose.resources.StringResource,
        vararg args: Any,
    ) {
        // Same pattern as the other Context-facing call sites in this
        // ViewModel: read the localized text through the StringResolver
        // seam (backed by Compose Resources) instead of calling
        // `getApplication<Application>().getString(R.string.x)`.
        val message = resolver.get(key, *args)
        uiStateMutable.update {
            it.copy(
                overlays = it.overlays.afterOpenErrorShown(message),
            )
        }
    }

    fun clearOpenError() {
        uiStateMutable.update {
            it.copy(
                overlays = it.overlays.afterOpenErrorCleared(),
            )
        }
    }

    fun closeMediaPlayer() {
        uiStateMutable.update {
            it.copy(
                overlays = it.overlays.afterMediaPlayerClosed(),
            )
        }
    }

    // ── UI actions ───────────────────────────────────────────────────────

    /**
     * Dismiss the active clarify prompt and reject it (tell the agent no answer
     * was given).
     *
     * The backend's clarify tool blocks the agent thread waiting for a response
     * (CLI timeout is 120s). A silent dismiss would leave the agent hanging
     * until that timeout, so we send a cancel sentinel
     * ([CLARIFY_DISMISS_RESPONSE]) over `clarify.respond` to unblock it.
     *
     * This is a *reject*, not an instruction to proceed — the agent is told no
     * answer was provided and should re-ask or back off, NOT charge ahead.
     *
     * Unlike [respondToClarify] we do NOT append a user chat bubble: a dismiss
     * is not something the user typed, so faking a USER message would be
     * dishonest. We instead surface a short SYSTEM note so the dismissal is
     * visible in the transcript.
     */
    fun dismissClarify() {
        val state = uiStateMutable.value
        // Hoisted: smart casts do not cross module boundaries, and
        // ChatUiState now lives in :shared.
        val currentSessionId = state.currentSessionId
        if (currentSessionId == null) return
        val runtimeId = runtimeSessionId ?: return
        val expected = state.clarifyRequest ?: return
        val requestId = expected.clarifyId ?: return
        val profileId = expected.sourceProfileId ?: return
        val generation = expected.connectionGeneration ?: return
        if (expected.sessionId != runtimeId) return
        viewModelScope.launch(io) {
            expected.serverRequestBinding?.let { serverBinding ->
                if (wsClient.respondToServerRequest(serverBinding, ServerFrames.clarifyDismissResult())) {
                    if (replaceClarifyIfCurrent(expected, null)) {
                        addSystemMessage("Clarify dismissed — no answer sent", persist = true)
                    }
                }
                return@launch
            }
            if (expected.promptGeneration != null) {
                // A canonical prompt documents the empty answer as the skip.
                if (!sendCanonicalClarifyAnswer(expected, runtimeId, "")) return@launch
                if (replaceClarifyIfCurrent(expected, null)) {
                    addSystemMessage("Clarify dismissed — no answer sent", persist = true)
                }
                return@launch
            }
            val dismissedIds = mutableSetOf<String>()
            for (question in expected.resolvedQuestions) {
                if (!clarifyRequestIsCurrent(expected, currentSessionId, runtimeId)) break
                val sent =
                    wsClient.respondToClarify(
                        sessionId = runtimeId,
                        clarifyRequestId = requestId,
                        questionId = expected.wireQuestionId(question),
                        answer = CLARIFY_DISMISS_RESPONSE,
                        sourceProfileId = profileId,
                        sourceConnectionGeneration = generation,
                    )
                if (!sent) break
                dismissedIds += question.qid
            }
            if (dismissedIds.isEmpty()) return@launch

            val remaining = expected.resolvedQuestions.filterNot { it.qid in dismissedIds }
            val completedCurrentRequest =
                replaceClarifyIfCurrent(expected, expected.withRemainingQuestions(remaining))
            if (completedCurrentRequest && remaining.isEmpty()) {
                addSystemMessage("Clarify dismissed — no answer sent", persist = true)
            }
        }
    }

    /** Answer one canonical clarify prompt by prompt id and turn generation. */
    private suspend fun sendCanonicalClarifyAnswer(
        clarify: ClarifyUi,
        sessionId: String,
        answer: String,
    ): Boolean {
        val promptId = clarify.clarifyId ?: return false
        val generation = clarify.promptGeneration ?: return false
        val profileId = clarify.sourceProfileId ?: return false
        val connection = wsClient.edge.connectionBinding(profileId) ?: return false
        return try {
            wsClient.edge
                .bound(
                    WsContracts.clarifyRespond,
                    connection,
                    ClarifyRespondParams(
                        sessionId = sessionId,
                        executionGeneration = generation,
                        promptId = promptId,
                        answer = answer,
                    ),
                ).await()
            true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            false
        }
    }

    fun respondToClarify(option: String) {
        val clarify = uiStateMutable.value.clarifyRequest ?: return
        val qid = clarify.questionId ?: clarify.questions.singleOrNull()?.qid
        respondToClarifyBatch(clarify, mapOf((qid ?: "q0") to option))
    }

    fun respondToClarifyBatch(
        expected: ClarifyUi,
        answers: Map<String, String>,
    ) {
        val state = uiStateMutable.value
        val sessionId = state.currentSessionId ?: return
        val runtimeId = runtimeSessionId ?: return
        val profileId = expected.sourceProfileId ?: return
        val generation = expected.connectionGeneration ?: return
        if (state.clarifyRequest != expected ||
            expected.sessionId != runtimeId
        ) {
            return
        }
        val questions = expected.resolvedQuestions
        val normalized = answers.mapValues { it.value.trim() }.filterValues { it.isNotEmpty() }
        if (normalized.isEmpty() || normalized.keys.any { answerId -> questions.none { it.qid == answerId } }) return
        val requestId = expected.clarifyId ?: return
        val acceptedRevision = repo.replacementGeneration(sessionId)
        viewModelScope.launch(io) {
            expected.serverRequestBinding?.let { serverBinding ->
                val merged = normalized + expected.lockedAnswers
                val result =
                    if (expected.questions.isNotEmpty()) {
                        ServerFrames.clarifyAnswersResult(merged)
                    } else {
                        ServerFrames.clarifyAnswerResult(normalized.values.first())
                    }
                if (!wsClient.respondToServerRequest(serverBinding, result)) return@launch
                val displayAnswer = normalized.values.joinToString("\n")
                val userMessage = ChatMessage(role = MessageRole.USER, content = displayAnswer)
                if (replaceClarifyIfCurrent(expected, null)) {
                    uiStateMutable.update {
                        it.copy(
                            transcript = it.transcript.copy(messages = it.messages + userMessage, isAgentTyping = true),
                        )
                    }
                    repo.persistMessage(userMessage, sessionId, acceptedRevision)
                }
                return@launch
            }
            if (expected.promptGeneration != null) {
                // Canonical clarify prompts carry one question; answer is the prompt's text.
                val answer = normalized.values.first()
                if (!sendCanonicalClarifyAnswer(expected, runtimeId, answer)) return@launch
                val userMessage = ChatMessage(role = MessageRole.USER, content = answer)
                if (replaceClarifyIfCurrent(expected, null)) {
                    uiStateMutable.update {
                        it.copy(
                            transcript = it.transcript.copy(messages = it.messages + userMessage, isAgentTyping = true),
                        )
                    }
                    repo.persistMessage(userMessage, sessionId, acceptedRevision)
                }
                return@launch
            }
            val answeredIds = mutableSetOf<String>()
            for (question in questions) {
                val answer = normalized[question.qid] ?: continue
                if (!clarifyRequestIsCurrent(expected, sessionId, runtimeId)) break
                val sent =
                    wsClient.respondToClarify(
                        sessionId = runtimeId,
                        clarifyRequestId = requestId,
                        questionId = expected.wireQuestionId(question),
                        answer = answer,
                        sourceProfileId = profileId,
                        sourceConnectionGeneration = generation,
                    )
                if (!sent) break
                answeredIds += question.qid
            }
            if (answeredIds.isEmpty()) return@launch

            val remaining = questions.filterNot { it.qid in answeredIds }
            val displayAnswer =
                questions.filter { it.qid in answeredIds }.joinToString(
                    "\n",
                ) { normalized.getValue(it.qid) }
            val userMessage = ChatMessage(role = MessageRole.USER, content = displayAnswer)
            uiStateMutable.update { current ->
                current.copy(
                    transcript =
                        current.transcript.copy(
                            messages = current.messages + userMessage,
                            isAgentTyping = remaining.isEmpty(),
                        ),
                    overlays =
                        OverlaysReducer.reduce(
                            current.overlays,
                            OverlaysIntent.ClarifyReplaced(
                                expected = expected,
                                replacement =
                                    if (remaining.isEmpty()) {
                                        null
                                    } else {
                                        expected.withRemainingQuestions(remaining)
                                    },
                            ),
                        ),
                )
            }
            if (uiStateMutable.value.messages.any { it.id == userMessage.id }) {
                repo.persistMessage(userMessage, sessionId, acceptedRevision)
            }
        }
    }

    private fun clarifyRequestIsCurrent(
        expected: ClarifyUi,
        sessionId: String,
        runtimeId: String,
    ): Boolean =
        uiStateMutable.value.clarifyRequest == expected &&
            uiStateMutable.value.currentSessionId == sessionId &&
            runtimeSessionId == runtimeId

    private fun replaceClarifyIfCurrent(
        expected: ClarifyUi,
        replacement: ClarifyUi?,
    ): Boolean {
        while (true) {
            val current = uiStateMutable.value
            if (current.clarifyRequest != expected) return false
            if (uiStateMutable.compareAndSet(
                    current,
                    current.copy(
                        overlays =
                            OverlaysReducer.reduce(
                                current.overlays,
                                OverlaysIntent.ClarifyReplaced(expected = expected, replacement = replacement),
                            ),
                    ),
                )
            ) {
                return true
            }
        }
    }

    fun clearError() {
        uiStateMutable.update {
            it.copy(
                transcript = it.transcript.copy(errorMessage = null),
            )
        }
    }

    fun clearBackgroundComplete() {
        uiStateMutable.update {
            it.copy(
                overlays = it.overlays.afterBackgroundCompleteCleared(),
            )
        }
    }

    // ── Approval flow ───────────────────────────────────────────────────

    internal fun serverCancellationMatches(
        binding: ServerRequestBinding?,
        event: WsEvent.ServerRequestCancelled,
    ): Boolean =
        binding?.requestId == event.id &&
            binding.runtimeSessionId == event.sessionId &&
            binding.profileId == event.sourceProfileId &&
            binding.connectionGeneration == event.connectionGeneration

    /**
     * Retire the controls once the gateway's own approval deadline has elapsed
     * locally. The gateway publishes the exact lifetime its waiting thread uses
     * (`timeout_seconds`), so the buttons disappear when the request they would
     * answer is already gone, rather than lingering and resolving nothing.
     */
    internal fun scheduleApprovalExpiry(
        messageId: String,
        binding: PrivilegedRequestBinding,
        timeoutSeconds: Double,
    ) {
        approvalExpiry.schedule(messageId, binding, timeoutSeconds) { id, owner -> clearApprovalControls(id, owner) }
    }

    /** Approve exactly once. Session-wide and permanent allows are not offered. */
    fun respondToApproval(
        messageId: String,
        binding: PrivilegedRequestBinding,
        action: String,
    ) {
        val choice =
            when (action) {
                "approve" -> "once"
                "deny" -> "deny"
                // "session" / "always" are deliberately unreachable: a phone
                // cannot show what a standing allow would later authorize.
                else -> return
            }
        submitApproval(messageId, binding, choice)
    }

    /**
     * Explicit Cancel — on the frame path this is a `deny` answer to the prompt's own server
     * request (or a canonical `approval.respond` with `deny` when the event carries a
     * generation). `approval.cancel` is not a registered RPC on the gateway, so there is no
     * bare-RPC fallback: without a frame/prompt binding the failure is surfaced and the controls
     * stay live.
     */
    fun cancelApproval(
        messageId: String,
        binding: PrivilegedRequestBinding,
    ) {
        submitApproval(messageId, binding, "deny")
    }

    private fun submitApproval(
        messageId: String,
        binding: PrivilegedRequestBinding,
        choice: String,
    ) {
        if (!claimApprovalSubmission(messageId, binding)) return

        viewModelScope.launch(io) {
            val approvalInfo =
                uiStateMutable.value.messages.firstOrNull { it.id == messageId }
                    ?.approvalInfo
            val serverBinding = approvalInfo?.serverRequestBinding
            val promptGeneration = approvalInfo?.promptGeneration
            var failureMessage: String? = null
            val accepted =
                if (serverBinding != null) {
                    wsClient.respondToServerRequest(
                        serverBinding,
                        ServerFrames.approvalResult(choice, all = false),
                    ).also { if (!it) failureMessage = "Request was not accepted" }
                } else if (promptGeneration != null) {
                    // Canonical approval prompt: answer the prompt by id and generation.
                    val connection = wsClient.edge.connectionBinding(binding.profileId)
                    if (connection == null) {
                        failureMessage = "Connection changed — approval was not sent"
                        false
                    } else {
                        try {
                            wsClient.edge
                                .bound(
                                    WsContracts.approvalRespond,
                                    connection,
                                    ApprovalRespondParams(
                                        sessionId = binding.runtimeSessionId,
                                        executionGeneration = promptGeneration,
                                        promptId = binding.requestId,
                                        choice = choice,
                                    ),
                                ).await()
                            true
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (failure: Exception) {
                            failureMessage = failure.message
                            false
                        }
                    }
                } else {
                    failureMessage = privilegedFailureMessage()
                    false
                }
            if (accepted) {
                approvalExpiry.cancel(messageId, binding)
                clearApprovalControls(messageId, binding)
            } else {
                restoreApprovalControls(messageId, binding, failureMessage)
            }
        }
    }

    private fun claimApprovalSubmission(
        messageId: String,
        binding: PrivilegedRequestBinding,
    ): Boolean {
        while (true) {
            val state = uiStateMutable.value
            var matched = false
            val messages =
                state.messages.map { message ->
                    val info = message.approvalInfo
                    if (message.id == messageId && info?.privilegedBinding == binding && !info.isSubmitting) {
                        matched = true
                        message.copy(approvalInfo = info.copy(isSubmitting = true))
                    } else {
                        message
                    }
                }
            if (!matched) return false
            if (uiStateMutable.compareAndSet(
                    state,
                    state.copy(
                        transcript = state.transcript.copy(messages = messages),
                    ),
                )
            ) {
                return true
            }
        }
    }

    private fun restoreApprovalControls(
        messageId: String,
        binding: PrivilegedRequestBinding,
        errorMessage: String?,
    ) {
        uiStateMutable.update { state ->
            state.copy(
                transcript =
                    state.transcript.copy(
                        messages =
                            state.messages.map { message ->
                                val info = message.approvalInfo
                                if (message.id == messageId && info?.privilegedBinding == binding) {
                                    message.copy(approvalInfo = info.copy(isSubmitting = false))
                                } else {
                                    message
                                }
                            },
                        errorMessage = errorMessage,
                    ),
            )
        }
    }

    private fun clearApprovalControls(
        messageId: String,
        binding: PrivilegedRequestBinding,
    ) {
        uiStateMutable.update { state ->
            state.copy(
                transcript =
                    state.transcript.copy(
                        messages =
                            state.messages.map { message ->
                                if (message.id == messageId && message.approvalInfo?.privilegedBinding == binding) {
                                    message.copy(approvalInfo = null)
                                } else {
                                    message
                                }
                            },
                    ),
            )
        }
    }

    // ── Sudo / secret prompt flow (issue #524) ──────────────────────────

    // The request handlers themselves moved to ChatServerRequests.kt; what remains here is the
    // dialog dismissal, which is deliberately a no-op (see below).

    /**
     * Back gesture or a tap outside the dialog. Deliberately a no-op: an
     * incidental dismissal is neither an answer nor a cancellation, and hiding
     * the dialog would strand a gateway thread that is still blocked. The user
     * cancels through the explicit Cancel action.
     */
    fun dismissSudo() = Unit

    /** Ordinary dismissal of the secret dialog. A no-op, for the same reason as [dismissSudo]. */
    fun dismissSecret() = Unit

    /** Send the user's sudo password back to the gateway on its exact bound request. */
    fun respondToSudo(password: String) {
        val prompt = uiStateMutable.value.sudoPrompt ?: return
        if (password.isBlank()) return
        submitSudo(prompt, password)
    }

    /**
     * Explicit Cancel on the prompt's own server request frame (empty value). `sudo.cancel` is
     * not a gateway RPC; without a frame binding the failure is surfaced, never sent bare.
     */
    fun cancelSudo() {
        val prompt = uiStateMutable.value.sudoPrompt ?: return
        submitSudo(prompt, "")
    }

    /** Send the user's secret value back to the gateway on its exact bound request. */
    fun respondToSecret(value: String) {
        val prompt = uiStateMutable.value.secretPrompt ?: return
        if (value.isBlank()) return
        submitSecret(prompt, value)
    }

    /**
     * Explicit Cancel on the prompt's own server request frame (empty value). `secret.cancel` is
     * not a gateway RPC; without a frame binding the failure is surfaced, never sent bare.
     */
    fun cancelSecret() {
        val prompt = uiStateMutable.value.secretPrompt ?: return
        submitSecret(prompt, "")
    }

    fun respondToVault(value: String) {
        val prompt = uiStateMutable.value.vaultPrompt ?: return
        if (value.isBlank()) return
        submitVault(prompt, value)
    }

    fun respondToVaultLogin(
        identifier: String,
        password: String,
    ) {
        val prompt = uiStateMutable.value.vaultPrompt ?: return
        if (prompt.method != "vault.save_login" ||
            !prompt.hasValidRequestedOrigin ||
            identifier.isBlank() ||
            password.isBlank()
        ) {
            return
        }
        submitVault(
            prompt,
            buildJsonObject {
                put("identifier", identifier)
                put("password", password)
            }.toString(),
        )
    }

    fun cancelVault() {
        uiStateMutable.value.vaultPrompt?.let { submitVault(it, "") }
    }

    fun dismissVault() = Unit

    private fun submitVault(
        expected: VaultPromptUi,
        value: String,
    ) {
        val claimed = expected.copy(isSubmitting = true)
        while (true) {
            val state = uiStateMutable.value
            if (state.vaultPrompt != expected || expected.isSubmitting) return
            if (uiStateMutable.compareAndSet(
                    state,
                    state.copy(
                        overlays = state.overlays.afterVaultPromptClaimed(expected),
                    ),
                )
            ) {
                break
            }
        }
        viewModelScope.launch(io) {
            val accepted = wsClient.respondToServerRequest(claimed.binding, ServerFrames.valueResult(value))
            uiStateMutable.update { state ->
                if (state.vaultPrompt != claimed) {
                    state
                } else if (accepted) {
                    state.copy(
                        overlays = state.overlays.afterVaultPromptAnswered(claimed),
                    )
                } else {
                    state.copy(
                        transcript = state.transcript.copy(errorMessage = privilegedFailureMessage()),
                        overlays = state.overlays.afterVaultPromptReleased(claimed),
                    )
                }
            }
        }
    }

    private fun submitSudo(
        prompt: SudoPromptUi,
        value: String,
    ) {
        val claimed = claimSudoSubmission(prompt) ?: return
        viewModelScope.launch(io) {
            // Sudo prompts are server request frames, not RPC methods: only the exact bound
            // request frame can answer them. Never fall back to a bare `sudo.*` RPC.
            val accepted =
                claimed.serverRequestBinding?.let {
                    wsClient.respondToServerRequest(
                        it,
                        ServerFrames.valueResult(value),
                    )
                } ?: false
            if (accepted) {
                uiStateMutable.update {
                    if (it.sudoPrompt == claimed) {
                        it.copy(
                            overlays = it.overlays.afterSudoPromptAnswered(claimed),
                        )
                    } else {
                        it
                    }
                }
            } else {
                uiStateMutable.update {
                    if (it.sudoPrompt == claimed) {
                        it.copy(
                            transcript = it.transcript.copy(errorMessage = privilegedFailureMessage()),
                            overlays = it.overlays.afterSudoPromptReleased(claimed),
                        )
                    } else {
                        it
                    }
                }
            }
        }
    }

    private fun claimSudoSubmission(expected: SudoPromptUi): SudoPromptUi? {
        val claimed = expected.copy(isSubmitting = true)
        while (true) {
            val state = uiStateMutable.value
            if (state.sudoPrompt != expected || expected.isSubmitting) return null
            if (uiStateMutable.compareAndSet(
                    state,
                    state.copy(
                        overlays = state.overlays.afterSudoPromptClaimed(expected),
                    ),
                )
            ) {
                return claimed
            }
        }
    }

    private fun submitSecret(
        prompt: SecretPromptUi,
        value: String,
    ) {
        val claimed = claimSecretSubmission(prompt) ?: return
        viewModelScope.launch(io) {
            // Secret prompts are server request frames, not RPC methods: only the exact bound
            // request frame can answer them. Never fall back to a bare `secret.*` RPC.
            val accepted =
                claimed.serverRequestBinding?.let {
                    wsClient.respondToServerRequest(
                        it,
                        ServerFrames.valueResult(value),
                    )
                } ?: false
            if (accepted) {
                uiStateMutable.update {
                    if (it.secretPrompt == claimed) {
                        it.copy(
                            overlays = it.overlays.afterSecretPromptAnswered(claimed),
                        )
                    } else {
                        it
                    }
                }
            } else {
                uiStateMutable.update {
                    if (it.secretPrompt == claimed) {
                        it.copy(
                            transcript = it.transcript.copy(errorMessage = privilegedFailureMessage()),
                            overlays = it.overlays.afterSecretPromptReleased(claimed),
                        )
                    } else {
                        it
                    }
                }
            }
        }
    }

    private fun claimSecretSubmission(expected: SecretPromptUi): SecretPromptUi? {
        val claimed = expected.copy(isSubmitting = true)
        while (true) {
            val state = uiStateMutable.value
            if (state.secretPrompt != expected || expected.isSubmitting) return null
            if (uiStateMutable.compareAndSet(
                    state,
                    state.copy(
                        overlays = state.overlays.afterSecretPromptClaimed(expected),
                    ),
                )
            ) {
                return claimed
            }
        }
    }

    /**
     * Fixed failure text for the two secret-bearing verbs.
     *
     * A gateway error string is attacker- or bug-reachable and could echo the
     * submitted value; `errorMessage` is durable UI state. So sudo and secret
     * failures never render the throwable — only this constant.
     */
    private suspend fun privilegedFailureMessage(): String = resolver.get(Res.string.chat_privileged_not_acknowledged)

    /**
     * Bind a privileged event to the exact request it can answer.
     *
     * Every component has to be present and current at dispatch: the opaque
     * request id, the runtime session showing the request, the profile whose
     * connection delivered it, and that connection's generation. Anything
     * missing or stale yields `null`, and the caller drops the event rather than
     * surfacing controls that would resolve some other request.
     */
    internal fun privilegedBinding(
        requestId: String,
        eventSessionId: String?,
        profileId: String?,
        generation: Int?,
    ): PrivilegedRequestBinding? {
        if (requestId.isBlank()) return null
        if (generation == null) return null
        if (profileId.isNullOrBlank() || profileId != selectedGatewayId()) return null
        val runtimeId = eventSessionId?.takeIf { it.isNotBlank() } ?: return null
        if (runtimeId != runtimeSessionId) return null
        return PrivilegedRequestBinding(
            requestId = requestId,
            runtimeSessionId = runtimeId,
            profileId = profileId,
            connectionGeneration = generation,
        )
    }

    /**
     * A server expiry clears a live prompt only when it names that same exact
     * request on the same session, profile, and socket generation.
     */

    fun relogin(
        username: String,
        password: String,
        onResult: (Boolean, String?) -> Unit,
    ) {
        viewModelScope.launch(io) {
            val endpoint =
                try {
                    store.endpoint()
                } catch (e: IllegalArgumentException) {
                    withContext(mainDispatcher) {
                        onResult(false, e.message)
                    }
                    return@launch
                }
            val jsonBody = AuthPayloads.passwordLogin(username, password)

            try {
                val status = api.loginWithPassword(jsonBody = jsonBody)
                if (status !in 200..299) {
                    val msg =
                        when (status) {
                            401 -> "Invalid username or password (401)"
                            403 -> "Forbidden (403)"
                            else -> "HTTP error code: $status"
                        }
                    withContext(mainDispatcher) {
                        onResult(false, msg)
                    }
                    return@launch
                }

                // The login response updated the shared CookieJar. Keep the
                // one-use WebSocket ticket out of persistent token state;
                // reconnect() lets HermesWsClient mint it for the handshake.
                store.setToken(null)
                store.setWsAuthParam("ticket")
                AuthSessionState.markAuthenticated()

                withContext(mainDispatcher) {
                    onResult(true, null)
                    reconnect()
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                withContext(mainDispatcher) {
                    onResult(false, "Connection failed: ${e.message}")
                }
            }
        }
    }

    internal fun addSystemMessage(
        text: String,
        persist: Boolean = false,
        transient: Boolean = false,
    ) {
        // Likivik patch: connection/resume noise ("Session resumed", "Connected
        // to Hermes") used to be appended as list items, which bumped the whole
        // chat via tail-follow scrolling. These are surfaced as a transient
        // status pill instead and never enter the message list.
        if (transient) {
            dispatch(ChatIntent.StatusPillChanged(text))
            statusPillJob?.cancel()
            statusPillJob =
                viewModelScope.launch {
                    kotlinx.coroutines.delay(2500)
                    dispatch(ChatIntent.StatusPillCleared)
                }
            return
        }
        val msg = ChatMessage(role = MessageRole.SYSTEM, content = text)
        val sessionId = uiStateMutable.value.currentSessionId

        uiStateMutable.update {
            it.copy(
                transcript = it.transcript.copy(messages = it.messages + msg),
            )
        }

        // Persist — OUTSIDE update{}
        if (persist && sessionId != null) {
            val acceptedRevision = repo.replacementGeneration(sessionId)
            viewModelScope.launch(io) {
                repo.persistMessage(msg, sessionId, acceptedRevision)
            }
        }
    }

    // ── Pending request tracking ─────────────────────────────────────────

    private fun trackRequest(
        id: String,
        method: String,
    ) {
        pendingRequests[id] = PendingRpcRequest(method)
    }

    private fun updatePromptDelivery(
        messageId: String,
        state: PromptDeliveryState?,
    ) {
        uiStateMutable.update { current ->
            current.copy(
                transcript =
                    current.transcript.copy(
                        messages =
                            current.messages.map { message ->
                                if (message.id == messageId) message.copy(promptDelivery = state) else message
                            },
                    ),
            )
        }
    }

    private fun supersedeRefusedPrompts(sessionId: String) {
        for (messageId in promptTracker.supersedeSession(sessionId)) {
            updatePromptDelivery(messageId, null)
        }
    }

    internal fun handlePromptReceipt(sessionId: String) {
        for (messageId in promptTracker.receipt(sessionId)) {
            updatePromptDelivery(messageId, null)
        }
    }

    internal fun handlePromptAcknowledged(
        requestId: String,
        result: Any? = null,
    ) {
        val messageId = promptTracker.acknowledge(requestId) ?: return
        updatePromptDelivery(messageId, null)
        // A byte-identical retry whose original was already admitted gets the existing
        // admission receipt back from the gateway (deduped by submission_id): status
        // "terminal" means that turn finished while this client was not subscribed and
        // no events will replay. Refresh the transcript so the existing turn is surfaced
        // instead of being a silent no-op.
        val status = (result as? Map<*, *>)?.get("status") as? String
        if (status == "terminal") refreshCurrentSession()
    }

    private fun isRetryablePromptRefusal(code: Int?): Boolean {
        if (code == null) return false
        val retryable =
            code == 429 ||
                code in 500..599 ||
                code in 5000..5999 ||
                code == -32603 ||
                code in -32099..-32000
        return GatewayPolicy.actionFor(
            WsMethods.PROMPT_SUBMIT,
            GatewayError.Refused(code = code, message = "", retryable = retryable),
        ) == GatewayAction.RetryIdempotent
    }

    /**
     * Track a `session.redirect` alongside the text it carried, so a `4010`
     * rejection (running agent cannot be redirected) can resend the same text
     * as a normal prompt instead of dropping it.
     */
    private fun trackRedirectRequest(
        id: String,
        sessionId: String,
        text: String,
        connectionBinding: ConnectionBinding,
    ) {
        pendingRequests[id] =
            PendingRpcRequest(
                method = WsMethods.SESSION_REDIRECT,
                redirectSessionId = sessionId,
                redirectText = text,
                redirectConnectionBinding = connectionBinding,
            )
    }

    private fun captureResumeFence(sessionId: String): ResumeFence? {
        val profileId = selectedGatewayId()
        val binding = wsClient.connectionBinding(profileId) ?: return null
        return ResumeFence(
            storageSessionId = sessionId,
            runtimeSessionId = runtimeSessionId,
            profileId = profileId,
            connectionBinding = binding,
            generation = conversationGeneration,
            transcriptRevision = repo.replacementGeneration(sessionId),
        )
    }

    internal fun isResumeFenceCurrent(
        fence: ResumeFence,
        allowRuntimeChange: Boolean = false,
        allowSessionChange: Boolean = false,
    ): Boolean =
        fence.generation == conversationGeneration &&
            fence.profileId == selectedGatewayId() &&
            (allowSessionChange || fence.storageSessionId == uiStateMutable.value.currentSessionId) &&
            (allowRuntimeChange || fence.runtimeSessionId == runtimeSessionId) &&
            fence.transcriptRevision == repo.replacementGeneration(fence.storageSessionId) &&
            wsClient.isConnectionBindingCurrent(fence.connectionBinding)

    private fun trackResumeRequest(
        id: String,
        fence: ResumeFence,
    ) {
        synchronizedOn(resumeRequestLock) {
            invalidateResumeRequestsLocked()
            pendingRequests[id] =
                PendingRpcRequest(
                    method = WsMethods.SESSION_RESUME,
                    resumeSessionId = fence.storageSessionId,
                    resumeFence = fence,
                )
        }
    }

    private fun invalidateResumeRequests() {
        synchronizedOn(resumeRequestLock) {
            invalidateResumeRequestsLocked()
        }
    }

    private fun invalidateResumeRequestsLocked() {
        val superseded =
            pendingRequests.entries
                .filter { (_, request) -> request.method == WsMethods.SESSION_RESUME }
                .map { it.key }
        for (id in superseded) {
            retiredResumeRequests += id
            while (retiredResumeRequests.size > MAX_RETIRED_RESUME_REQUESTS) {
                retiredResumeRequests.remove(retiredResumeRequests.first())
            }
            pendingRequests.remove(id)
        }
    }

    internal fun consumeRetiredResumeRequest(id: String): Boolean =
        synchronizedOn(resumeRequestLock) {
            retiredResumeRequests.remove(id)
        }

    /**
     * Track a `session.create` alongside the attempt generation that issued it,
     * so a late answer from a superseded attempt cannot install itself over a
     * newer session, and so an answered attempt can stand its retry timer down.
     */
    private fun trackCreateRequest(
        id: String,
        generation: Long,
    ) {
        pendingRequests[id] =
            PendingRpcRequest(
                method = WsMethods.SESSION_CREATE,
                createGeneration = generation,
            )
    }

    private fun trackBranchRequest(
        id: String,
        sessionId: String,
    ) {
        pendingRequests[id] =
            PendingRpcRequest(
                method = WsMethods.SESSION_BRANCH,
                branchSessionId = sessionId,
            )
    }

    // ── Search ────────────────────────────────────────────────────────────
    // Compatibility façade: stable public API around ChatSearchDelegate.
    // These thin delegates keep ChatViewModel's public surface intact while
    // the search logic now lives in the delegate. Safe to remove once all
    // callers migrate directly to the delegate.

    fun toggleSearch() = searchDelegate.toggleSearch()

    fun setSearchQuery(query: String) = searchDelegate.setSearchQuery(query)

    fun navigateSearchMatch(direction: Int) = searchDelegate.navigateSearchMatch(direction)

    fun clearSearch() = searchDelegate.clearSearch()

    private var isTestEnv: Boolean? = null

    private fun isTestEnvironment(): Boolean = isTestEnv ?: isRunningUnderTest().also { isTestEnv = it }

    // ── Lifecycle ─────────────────────────────────────────────────────────

    override fun onCleared() {
        super.onCleared()
        // PERF-16: Don't disconnect the global HermesWsClient singleton when
        // leaving the Chat screen — it's used by background notification reply.
    }

    companion object {
    }

    // ── Gateway slash completion ────────────────────────────────────────────

    private val slashCompletion =
        SlashCompletionController(
            scope = viewModelScope,
            complete = { params ->
                WsContracts.completeSlash.decodeResult(
                    wsClient.edge.request(WsContracts.completeSlash, params).await(),
                )
            },
        )

    /** Dropdown state for the composer; empty items mean hidden. */
    val slashCompletionState: StateFlow<SlashCompletionUi> get() = slashCompletion.state

    /** Feed every composer text change; non-slash input hides the dropdown immediately. */
    fun onComposerTextChanged(text: String) {
        slashCompletion.onTextChanged(text, uiStateMutable.value.currentSessionId, selectedProfileNow())
    }

    fun moveSlashSelection(delta: Int) = slashCompletion.moveSelection(delta)

    fun dismissSlashCompletion() = slashCompletion.dismiss()

    /**
     * Accept the highlighted (or tapped) completion. Returns the replacement
     * composer text + cursor, or null when the dropdown is hidden.
     */
    fun acceptSlashCompletion(index: Int = -1): SlashCompletionAccept? =
        if (index >= 0) slashCompletion.accept(index) else slashCompletion.accept()

    // ── Subagent control ────────────────────────────────────────────────────

    private val _subagentRoster = MutableStateFlow<Map<String, SubagentSnapshot>>(emptyMap())

    /** Latest `subagent.list` snapshot by id; refreshed when the inspection sheet opens. */
    val subagentRoster: StateFlow<Map<String, SubagentSnapshot>> = _subagentRoster.asStateFlow()

    private val _subagentNotice = MutableStateFlow<String?>(null)

    /** One-shot message for the chat snackbar (steer/interrupt/roster outcomes). */
    val subagentNotice: StateFlow<String?> = _subagentNotice.asStateFlow()

    fun clearSubagentNotice() {
        _subagentNotice.value = null
    }

    private var subagentRosterJob: Job? = null

    /** Single-flight roster refresh; failures surface as a notice, never a crash. */
    fun refreshSubagentRoster() {
        if (subagentRosterJob?.isActive == true) return
        val sessionId = uiStateMutable.value.currentSessionId ?: return
        subagentRosterJob =
            viewModelScope.launch(io) {
                try {
                    val result =
                        WsContracts.subagentList.decodeResult(
                            wsClient.edge
                                .request(
                                    WsContracts.subagentList,
                                    SessionParams(sessionId = sessionId, profile = selectedProfileNow()),
                                ).await(),
                        )
                    _subagentRoster.value = result?.subagents.orEmpty().associateBy { it.subagentId }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    _subagentNotice.value = "Couldn't load subagents: ${e.message}"
                }
            }
    }

    /** Whether the steer field is enabled for [subagentId] right now. */
    fun isSteerAccepted(subagentId: String): Boolean = _subagentRoster.value[subagentId]?.acceptingSteer == true

    fun steerSubagent(
        subagentId: String,
        text: String,
    ) {
        val sessionId = uiStateMutable.value.currentSessionId ?: return
        viewModelScope.launch(io) {
            try {
                val result =
                    WsContracts.subagentSteer.decodeResult(
                        wsClient.edge
                            .request(
                                WsContracts.subagentSteer,
                                SubagentSteerParams(
                                    sessionId = sessionId,
                                    profile = selectedProfileNow(),
                                    subagentId = subagentId,
                                    text = text,
                                ),
                            ).await(),
                    )
                if (result != null && result.status != SteerStatus.queued) {
                    _subagentNotice.value = "Steer ${result.status}: the subagent did not accept the input"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _subagentNotice.value = "Steer failed: ${e.message}"
            }
        }
    }

    fun interruptSubagent(subagentId: String) {
        val sessionId = uiStateMutable.value.currentSessionId ?: return
        viewModelScope.launch(io) {
            try {
                val result =
                    WsContracts.subagentInterrupt.decodeResult(
                        wsClient.edge
                            .request(
                                WsContracts.subagentInterrupt,
                                SubagentIdParams(
                                    sessionId = sessionId,
                                    profile = selectedProfileNow(),
                                    subagentId = subagentId,
                                ),
                            ).await(),
                    )
                if (result?.found == false) _subagentNotice.value = "Subagent already finished"
                refreshSubagentRoster()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _subagentNotice.value = "Interrupt failed: ${e.message}"
            }
        }
    }

    fun reconnect() {
        retireSync()
        AuthSessionState.markAuthenticated()
        uiStateMutable.update { state ->
            state.copy(
                transcript = TranscriptReducer.reduce(state.transcript, TranscriptIntent.LoadStarted),
            )
        }
        viewModelScope.launch(io) {
            wsClient.rejectAllPending()
            wsClient.disconnect()
        }
        viewModelScope.launch {
            delay(500)
            connectWebSocket(setLoading = true)
        }
    }

    // ── Session safety: context breakdown, compress, checkpoints ─────────

    private fun activeSafetySessionId(): String? = runtimeSessionId ?: uiStateMutable.value.currentSessionId

    fun clearSessionNotice() {
        uiStateMutable.update { it.copy(overlays = it.overlays.copy(sessionNotice = null)) }
    }

    fun openContextBreakdown() {
        val sessionId = activeSafetySessionId()
        if (sessionId == null) {
            uiStateMutable.update {
                it.copy(overlays = it.overlays.copy(sessionNotice = "Open a session first."))
            }
            return
        }
        uiStateMutable.update {
            it.copy(
                overlays =
                    it.overlays.copy(
                        contextSheet = ContextSheetUi(state = ContextSheetState.Loading),
                    ),
            )
        }
        loadContextBreakdown(sessionId)
    }

    fun retryContextBreakdown() {
        val sessionId = activeSafetySessionId() ?: return
        uiStateMutable.update {
            val sheet = it.overlays.contextSheet ?: ContextSheetUi()
            it.copy(
                overlays = it.overlays.copy(contextSheet = sheet.copy(state = ContextSheetState.Loading)),
            )
        }
        loadContextBreakdown(sessionId)
    }

    fun closeContextBreakdown() {
        uiStateMutable.update {
            it.copy(overlays = it.overlays.copy(contextSheet = null))
        }
    }

    private fun loadContextBreakdown(sessionId: String) {
        viewModelScope.launch(io) {
            try {
                val raw =
                    wsClient.edge
                        .request(
                            WsContracts.sessionContextBreakdown,
                            SessionContextBreakdownParams(sessionId = sessionId),
                        ).await()
                val decoded = WsContracts.sessionContextBreakdown.decodeResult(raw)
                if (decoded == null) {
                    throw IllegalStateException("The gateway returned no context breakdown.")
                }
                val breakdown = mapContextBreakdown(decoded)
                uiStateMutable.update { state ->
                    if (activeSafetySessionId() != sessionId) return@update state
                    val sheet = state.overlays.contextSheet ?: return@update state
                    state.copy(
                        overlays =
                            state.overlays.copy(
                                contextSheet = sheet.copy(state = ContextSheetState.Loaded(breakdown)),
                            ),
                    )
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                uiStateMutable.update { state ->
                    if (activeSafetySessionId() != sessionId) return@update state
                    val sheet = state.overlays.contextSheet ?: return@update state
                    state.copy(
                        overlays =
                            state.overlays.copy(
                                contextSheet =
                                    sheet.copy(
                                        state =
                                            ContextSheetState.Failed(
                                                e.message?.takeIf { it.isNotBlank() }
                                                    ?: "Failed to load context breakdown.",
                                            ),
                                    ),
                            ),
                    )
                }
            }
        }
    }

    fun compressContext(focusTopic: String? = null) {
        val sessionId = activeSafetySessionId() ?: return
        val sheet = uiStateMutable.value.overlays.contextSheet ?: return
        if (sheet.compressing) return
        uiStateMutable.update {
            val current = it.overlays.contextSheet ?: sheet
            it.copy(
                overlays =
                    it.overlays.copy(
                        contextSheet = current.copy(compressing = true, compressSummary = null),
                    ),
            )
        }
        viewModelScope.launch(io) {
            try {
                val raw =
                    wsClient.edge
                        .request(
                            WsContracts.sessionCompress,
                            SessionCompressParams(
                                sessionId = sessionId,
                                focusTopic = focusTopic?.trim()?.takeIf { it.isNotEmpty() },
                            ),
                        ).await()
                val decoded = WsContracts.sessionCompress.decodeResult(raw)
                if (decoded == null) {
                    throw IllegalStateException("The gateway returned no compression result.")
                }
                when (val outcome = reduceSessionCompress(decoded, sessionId, nowMillis())) {
                    is SessionCompressOutcome.Applied -> {
                        uiStateMutable.update { state ->
                            if (activeSafetySessionId() != sessionId) return@update state
                            state.copy(
                                transcript =
                                    state.transcript.copy(
                                        messages = outcome.messages,
                                        contextUsage = outcome.usage ?: state.transcript.contextUsage,
                                    ),
                                overlays =
                                    state.overlays.copy(
                                        contextSheet =
                                            state.overlays.contextSheet?.copy(
                                                compressing = false,
                                                compressSummary = outcome.summary,
                                            ),
                                        sessionNotice = outcome.summary,
                                    ),
                            )
                        }
                    }

                    is SessionCompressOutcome.Unchanged -> {
                        uiStateMutable.update { state ->
                            if (activeSafetySessionId() != sessionId) return@update state
                            state.copy(
                                overlays =
                                    state.overlays.copy(
                                        contextSheet =
                                            state.overlays.contextSheet?.copy(compressing = false),
                                        sessionNotice = outcome.message,
                                    ),
                            )
                        }
                    }
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                uiStateMutable.update { state ->
                    if (activeSafetySessionId() != sessionId) return@update state
                    state.copy(
                        overlays =
                            state.overlays.copy(
                                contextSheet = state.overlays.contextSheet?.copy(compressing = false),
                                sessionNotice = e.message?.takeIf { it.isNotBlank() } ?: "Compression failed.",
                            ),
                    )
                }
            }
        }
    }

    fun openCheckpoints() {
        uiStateMutable.update {
            it.copy(
                overlays =
                    it.overlays.copy(
                        checkpointsSheet = CheckpointsSheetUi(list = CheckpointsListState.Loading),
                    ),
            )
        }
        val sessionId = activeSafetySessionId()
        if (sessionId == null) {
            uiStateMutable.update {
                it.copy(
                    overlays =
                        it.overlays.copy(
                            checkpointsSheet =
                                CheckpointsSheetUi(
                                    list = CheckpointsListState.Failed("Open a session first."),
                                ),
                        ),
                )
            }
            return
        }
        loadRollbackList(sessionId)
    }

    fun closeCheckpoints() {
        uiStateMutable.update {
            it.copy(overlays = it.overlays.copy(checkpointsSheet = null))
        }
    }

    private fun loadRollbackList(sessionId: String) {
        viewModelScope.launch(io) {
            try {
                val raw =
                    wsClient.edge
                        .request(
                            WsContracts.rollbackList,
                            RollbackListParams(sessionId = sessionId),
                        ).await()
                val decoded = WsContracts.rollbackList.decodeResult(raw)
                if (decoded == null) {
                    throw IllegalStateException("The gateway returned no checkpoint list.")
                }
                val listState = mapRollbackList(decoded)
                uiStateMutable.update { state ->
                    if (activeSafetySessionId() != sessionId) return@update state
                    val sheet = state.overlays.checkpointsSheet ?: return@update state
                    state.copy(
                        overlays =
                            state.overlays.copy(
                                checkpointsSheet = sheet.copy(list = listState),
                            ),
                    )
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                uiStateMutable.update { state ->
                    if (activeSafetySessionId() != sessionId) return@update state
                    val sheet = state.overlays.checkpointsSheet ?: return@update state
                    state.copy(
                        overlays =
                            state.overlays.copy(
                                checkpointsSheet =
                                    sheet.copy(
                                        list =
                                            CheckpointsListState.Failed(
                                                e.message?.takeIf { it.isNotBlank() }
                                                    ?: "Failed to load checkpoints.",
                                            ),
                                    ),
                            ),
                    )
                }
            }
        }
    }

    fun loadCheckpointDiff(hash: String) {
        val sessionId = activeSafetySessionId() ?: return
        val sheet = uiStateMutable.value.overlays.checkpointsSheet ?: return
        if (sheet.list is CheckpointsListState.Disabled) return
        uiStateMutable.update { state ->
            val current = state.overlays.checkpointsSheet ?: return@update state
            state.copy(
                overlays =
                    state.overlays.copy(
                        checkpointsSheet =
                            current.copy(
                                diff = CheckpointDiffUi(hash = hash, diffText = "", stat = "", loading = true),
                            ),
                    ),
            )
        }
        viewModelScope.launch(io) {
            try {
                val raw =
                    wsClient.edge
                        .request(
                            WsContracts.rollbackDiff,
                            RollbackDiffParams(sessionId = sessionId, hash = hash),
                        ).await()
                val decoded = WsContracts.rollbackDiff.decodeResult(raw)
                if (decoded == null) {
                    throw IllegalStateException("The gateway returned no diff.")
                }
                val text = decoded.rendered?.takeIf { it.isNotBlank() } ?: decoded.diff
                uiStateMutable.update { state ->
                    val current = state.overlays.checkpointsSheet ?: return@update state
                    state.copy(
                        overlays =
                            state.overlays.copy(
                                checkpointsSheet =
                                    current.copy(
                                        diff =
                                            CheckpointDiffUi(
                                                hash = hash,
                                                diffText = text,
                                                stat = decoded.stat,
                                                loading = false,
                                            ),
                                    ),
                            ),
                    )
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                uiStateMutable.update { state ->
                    val current = state.overlays.checkpointsSheet ?: return@update state
                    state.copy(
                        overlays =
                            state.overlays.copy(
                                checkpointsSheet =
                                    current.copy(
                                        diff =
                                            CheckpointDiffUi(
                                                hash = hash,
                                                diffText = "",
                                                stat = "",
                                                loading = false,
                                                error = e.message?.takeIf { it.isNotBlank() } ?: "Failed to load diff.",
                                            ),
                                    ),
                            ),
                    )
                }
            }
        }
    }

    fun restoreCheckpoint(hash: String) {
        val sessionId = activeSafetySessionId() ?: return
        val sheet = uiStateMutable.value.overlays.checkpointsSheet ?: return
        if (sheet.list is CheckpointsListState.Disabled) return
        if (sheet.restoringHash != null) return
        uiStateMutable.update { state ->
            val current = state.overlays.checkpointsSheet ?: return@update state
            state.copy(
                overlays =
                    state.overlays.copy(
                        checkpointsSheet = current.copy(restoringHash = hash, restoreResult = null),
                    ),
            )
        }
        viewModelScope.launch(io) {
            try {
                val raw =
                    wsClient.edge
                        .request(
                            WsContracts.rollbackRestore,
                            RollbackRestoreParams(sessionId = sessionId, hash = hash, all = true),
                        ).await()
                val decoded = WsContracts.rollbackRestore.decodeResult(raw)
                if (decoded == null) {
                    throw IllegalStateException("The gateway returned no restore result.")
                }
                when (val outcome = reduceRollbackRestore(decoded)) {
                    is RollbackRestoreOutcome.Failure -> {
                        uiStateMutable.update { state ->
                            state.copy(
                                overlays =
                                    state.overlays.copy(
                                        checkpointsSheet =
                                            state.overlays.checkpointsSheet?.copy(
                                                restoringHash = null,
                                                restoreResult = null,
                                            ),
                                        sessionNotice = outcome.message,
                                    ),
                            )
                        }
                    }

                    is RollbackRestoreOutcome.Success -> {
                        val count = outcome.result.restoredFiles.size
                        val warningCount = outcome.result.warnings.size
                        val notice =
                            buildString {
                                append("Restored $count file")
                                if (count != 1) append("s")
                                if (warningCount > 0) {
                                    append(
                                        " with $warningCount warning${if (warningCount == 1) "" else "s"}",
                                    )
                                }
                            }
                        uiStateMutable.update { state ->
                            state.copy(
                                overlays =
                                    state.overlays.copy(
                                        checkpointsSheet =
                                            state.overlays.checkpointsSheet?.copy(
                                                restoringHash = null,
                                                restoreResult = outcome.result,
                                            ),
                                        sessionNotice = notice,
                                    ),
                            )
                        }
                    }
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                uiStateMutable.update { state ->
                    state.copy(
                        overlays =
                            state.overlays.copy(
                                checkpointsSheet =
                                    state.overlays.checkpointsSheet?.copy(restoringHash = null),
                                sessionNotice = e.message?.takeIf { it.isNotBlank() } ?: "Restore failed.",
                            ),
                    )
                }
            }
        }
    }
}
