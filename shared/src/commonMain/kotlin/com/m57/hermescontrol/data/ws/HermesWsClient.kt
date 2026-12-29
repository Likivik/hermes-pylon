// Modified from Hy4ri/hermes-mobile for this fork; see NOTICE.

package com.m57.hermescontrol.data.ws

import com.m57.hermescontrol.concurrent.atomicBoolean
import com.m57.hermescontrol.concurrent.atomicInteger
import com.m57.hermescontrol.concurrent.concurrentLinkedQueue
import com.m57.hermescontrol.concurrent.concurrentMutableMap
import com.m57.hermescontrol.concurrent.ioDispatcher
import com.m57.hermescontrol.data.edge.EdgeTransport
import com.m57.hermescontrol.data.edge.GatewayEdge
import com.m57.hermescontrol.data.remote.AuthPayloads
import com.m57.hermescontrol.data.remote.HermesJson
import com.m57.hermescontrol.data.remote.NetworkMonitor
import com.m57.hermescontrol.data.session.ActiveSessionHolder
import com.m57.hermescontrol.data.ws.rpc.CorrectionParams
import com.m57.hermescontrol.data.ws.rpc.PromptSubmitParams
import com.m57.hermescontrol.data.ws.rpc.RpcEndpoint
import com.m57.hermescontrol.data.ws.rpc.ServerFrames
import com.m57.hermescontrol.data.ws.rpc.WsContracts
import com.m57.hermescontrol.data.ws.rpc.WsRpcEngine
import com.m57.hermescontrol.data.ws.rpc.generated.ClientCapabilitiesParams
import com.m57.hermescontrol.data.ws.rpc.generated.ClientCapabilitiesResult
import com.m57.hermescontrol.data.ws.rpc.generated.PluginRequestResult
import com.m57.hermescontrol.util.HermesLog
import com.m57.hermescontrol.util.VisibleForTesting
import io.ktor.client.HttpClient
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put
import kotlin.concurrent.Volatile
import kotlin.random.Random
import kotlin.time.TimeSource

/** Immutable identity of one live socket connection. */
class ConnectionBinding internal constructor(
    val profileId: String,
    val generation: Int,
    internal val socket: WsSocket,
) {
    companion object {
        /** Detached binding for fixtures and previews; it never reaches a socket. */
        fun fixture(profileId: String): ConnectionBinding = ConnectionBinding(profileId, 0, FixtureSocket)
    }
}

private object FixtureSocket : WsSocket {
    override fun send(text: String): Boolean = true

    override fun close(
        code: Int,
        reason: String,
    ): Boolean = true

    override fun cancel() = Unit
}

/**
 * socket client for the Hermes Dashboard JSON-RPC 2.0 interface.
 *
 * Connects to the scheme-aware endpoint derived by [WsAuthConfig],
 * auto-reconnects with exponential backoff, and emits parsed [WsEvent]s via [events] SharedFlow
 * as well as direct callbacks.
 */
object HermesWsClient {
    /** E2E: when non-blank, WS connects here instead of the installed [WsAuthConfig] endpoint. */
    @Volatile
    var e2eWsOverride: String? = null
    private const val TAG = "HermesWsClient"

    // ── Backoff settings ─────────────────────────────────────────────────

    private const val INITIAL_BACKOFF_MS = 1_000L
    private const val MAX_BACKOFF_MS = 30_000L
    private const val BACKOFF_MULTIPLIER = 2.0

    // ── Outbound queue settings ──────────────────────────────────────────

    /**
     * OkHttp refuses a send once the outgoing buffer would exceed 16 MiB. A
     * frame that large is rejected again on every retry, so it is dropped
     * rather than queued into a livelock.
     */
    private const val MAX_OUTBOUND_MESSAGE_BYTES = 16 * 1024 * 1024

    /**
     * Grace period for a congested — but still live — socket to drain after a
     * rejected send, before it is cancelled and reconnected.
     */
    private const val OUTBOUND_DRAIN_TIMEOUT_MS = 5_000L

    /** Keep a quiet socket alive across brief app switches. */
    private const val BACKGROUND_IDLE_GRACE_MS = 120_000L
    private const val HEARTBEAT_INTERVAL_MS = 15_000L
    private const val STALE_THRESHOLD_MS = 45_000L
    private const val LIVENESS_PROBE_TIMEOUT_MS = 5_000L

    /**
     * Keeps [monotonicTimeMs] in the magnitude `System.nanoTime() / 1_000_000`
     * produced (a large number measured from boot), so the `0L` "never ponged"
     * sentinel on [lastPongTimestamp] stays far in the past.
     */
    private const val MONOTONIC_EPOCH_OFFSET_MS = 86_400_000L

    /**
     * Monotonic milliseconds. `System.nanoTime()` is JVM-only, so the origin is a
     * `TimeSource.Monotonic` mark taken at initialization: every call site either
     * assigns a timestamp or subtracts two, so only the origin's stability matters.
     */
    private val monotonicOrigin = TimeSource.Monotonic.markNow()

    private fun monotonicTimeMs(): Long = monotonicOrigin.elapsedNow().inWholeMilliseconds + MONOTONIC_EPOCH_OFFSET_MS

    // ── Internal state (all access through synchronized / atomic) ────────

    private val connectionGeneration = atomicInteger(0)
    private val socketGeneration = atomicInteger(0)
    private val serverCapabilityAdvertisedGeneration = atomicInteger(-1)
    private val connected = atomicBoolean(false)
    private val intentionalClose = atomicBoolean(false)
    private val ticketAuthRetryUsed = atomicBoolean(false)
    private val appInForeground = atomicBoolean(true)
    private val messageQueue = concurrentLinkedQueue<String>()

    /** Prompt request id to session id, guarded by [connectionLock]. */
    private val pendingPromptSessions = linkedMapOf<String, String>()
    private val backgroundIdleClosed = atomicBoolean(false)

    @Volatile
    var pendingReply: Boolean = false
        private set

    /**
     * Guards outbound-queue mutation and reconnect-job scheduling so a send, a
     * disconnect, and the [NetworkMonitor] collector cannot interleave. Never
     * held across ticket minting. Held briefly across non-blocking socket
     * construction and publication so callbacks cannot outrun assignment.
     */
    private val connectionLock = SynchronizedObject()

    /**
     * False while a credential-clearing [disconnect] is in effect, so a send
     * racing that disconnect cannot re-populate the queue that was just
     * cleared. Reset by [connect].
     */
    private val acceptQueuedMessages = atomicBoolean(true)

    @Volatile
    private var outboundDrainJob: Job? = null

    @Volatile
    private var backgroundIdleJob: Job? = null

    private val backgroundIdleScheduleGeneration = atomicInteger(0)

    @Volatile
    private var webSocket: WsSocket? = null

    /**
     * Reachability as the init-block collector sees it.
     *
     * Stable for the lifetime of the object: that collector binds to this flow
     * once, at class-initialisation, so the platform monitor is bridged in by
     * [installNetworkMonitor] rather than swapped underneath it.
     */
    private val isNetworkAvailable = MutableStateFlow(true)

    /**
     * Installed platform monitor, null until [installNetworkMonitor] runs — so
     * this class never names an Android-only type. Reads that need the current
     * value synchronously go through [isNetworkConnected].
     */
    @Volatile
    private var networkMonitor: NetworkMonitor? = null

    private var networkMonitorJob: Job? = null

    /**
     * Auth and endpoint facts. Defaults to [UnconfiguredAuth] so this class
     * names no Android-only type; the app installs its `AuthManager` at startup
     * through [installAuth].
     */
    @Volatile
    private var auth: WsAuthConfig = UnconfiguredAuth

    /**
     * Transport seam — installed by the app with the OkHttp-backed transport;
     * tests inject fakes. No default, because naming a platform implementation
     * here is exactly what keeps this class out of `:shared`.
     */
    @Volatile
    private var transport: WsTransport? = null

    /**
     * Gateway HTTP client used to mint WS tickets, installed by the app so the
     * request rides the same cookie jar as the rest of the session. Used per
     * call, so installing it at any time is safe.
     */
    @Volatile
    private var httpClient: HttpClient? = null

    /**
     * Loopback dashboard-token refresh, installed by the app. A no-op until
     * then: the refresher is Android-only and cannot be named from `:shared`.
     */
    @Volatile
    private var loopbackTokenRefresher: () -> Unit = {}

    /** Install the socket transport. */
    fun installTransport(newTransport: WsTransport) {
        transport = newTransport
    }

    /** Install the gateway HTTP client used to mint WS tickets. */
    fun installHttpClient(client: HttpClient) {
        httpClient = client
    }

    /** Install the loopback dashboard-token refresher. */
    fun installLoopbackTokenRefresher(refresher: () -> Unit) {
        loopbackTokenRefresher = refresher
    }

    /**
     * Install the platform network monitor.
     *
     * Bridges [monitor] into [isNetworkAvailable] instead of replacing the flow
     * the init-block collector already subscribed to: a swap would leave that
     * collector reading a stale flow, and network-restore reconnect would never
     * fire again.
     */
    fun installNetworkMonitor(monitor: NetworkMonitor) {
        networkMonitor = monitor
        networkMonitorJob?.cancel()
        networkMonitorJob =
            wsScope.launch {
                monitor.isConnected.collect { isNetworkAvailable.value = it }
            }
    }

    /**
     * Current reachability, read synchronously.
     *
     * Reads the installed monitor directly so this is not one dispatch behind
     * the platform's own flow; falls back to the bridged default when nothing
     * has been installed.
     */
    private fun isNetworkConnected(): Boolean = networkMonitor?.isConnected?.value ?: isNetworkAvailable.value

    /**
     * Install the auth and endpoint config. Safe at any time: every use reads
     * the field per call rather than subscribing to it.
     */
    fun installAuth(config: WsAuthConfig) {
        auth = config
    }

    /** Identity of [webSocket], guarded by [connectionLock]. */
    private var activeConnectionProfileId: String? = null
    private var activeConnectionGeneration: Int = -1

    @Volatile
    private var currentBackoff = INITIAL_BACKOFF_MS

    private val wsScope = CoroutineScope(ioDispatcher + SupervisorJob())
    private val rpcEngine = WsRpcEngine(wsScope) { HermesRpcException(it) }

    @Volatile
    private var reconnectJob: Job? = null

    // ── Health and Ping/Pong tracking ────────────────────────────────────

    @Volatile
    var lastPongTimestamp: Long = 0L

    private var _lastHandshakeFailure: String? = null
        private set

    val isHealthy: Boolean
        get() = isConnected && (monotonicTimeMs() - lastPongTimestamp < STALE_THRESHOLD_MS)

    private var healthJob: Job? = null

    private fun startHealthTracking() {
        healthJob?.cancel()
        lastPongTimestamp = monotonicTimeMs()
        healthJob =
            wsScope.launch {
                while (connected.get()) {
                    delay(HEARTBEAT_INTERVAL_MS)
                    if (!connected.get()) break
                    // Intentional: a failed probe IS the signal. Logging every silent
                    // heartbeat would bury real failures (inventory: intentional-ignore).
                    val alive = runCatching { ping(LIVENESS_PROBE_TIMEOUT_MS) }.isSuccess
                    if (!alive && monotonicTimeMs() - lastPongTimestamp > STALE_THRESHOLD_MS) {
                        synchronized(connectionLock) {
                            if (connected.get()) webSocket?.cancel()
                        }
                        break
                    }
                }
            }
    }

    suspend fun ping(timeoutMs: Long = LIVENESS_PROBE_TIMEOUT_MS): Long {
        val start = monotonicTimeMs()
        val pendingRequest = request(WsMethods.GATEWAY_PING, timeoutMs = timeoutMs)
        try {
            pendingRequest.await()
        } finally {
            cancelPendingRequest(pendingRequest)
        }
        val latency = (monotonicTimeMs() - start).coerceAtLeast(0L)
        lastPongTimestamp = monotonicTimeMs()
        return latency
    }

    private fun stopHealthTracking() {
        healthJob?.cancel()
        healthJob = null
    }

    // ── Public observable stream ─────────────────────────────────────────

    private val parsedEvents =
        MutableSharedFlow<SourcedWsEvent>(
            extraBufferCapacity = 512,
            onBufferOverflow = BufferOverflow.DROP_OLDEST,
        )

    /** Parsed events paired with their provenance, for consumers that need the source. */
    val sourcedEvents: SharedFlow<SourcedWsEvent> = parsedEvents.asSharedFlow()

    /** Collect this from ViewModels to receive all parsed [WsEvent]s. */
    val events: SharedFlow<WsEvent> =
        sourcedEvents
            .map { sourced -> sourced.event }
            .shareIn(wsScope, SharingStarted.Eagerly)

    // ── Connection status flow ──────────────────────────────────────────
    private val _connectionStatus = MutableStateFlow(ConnectionStatus.DISCONNECTED)

    /** Observable connection status */
    val connectionStatus: StateFlow<ConnectionStatus> = _connectionStatus.asStateFlow()

    /**
     * Why the last handshake did not proceed, in one word: `auth`, `missing-http-client`,
     * `transient`, `ready`. Carries no URL, no query string and no ticket — it exists so a
     * browser test (and a human in devtools) can tell a wiring bug from a transient failure.
     */
    val lastHandshakeFailure: String?
        get() = _lastHandshakeFailure

    // ── Credential warning (issue #534) ─────────────────────────────────
    // Backend surfaces `credential_warning` in `gateway.ready` / `session.info`
    // WS payloads (desktop `requestDesktopOnboarding`). Mobile has no equivalent
    // at the auth layer, so we extract it here once, globally, and let any
    // screen render a banner that deep-links to ProvidersScreen.
    private val credentialWarningState = CredentialWarningState()

    /** Non-null when the backend reports a credential warning to resolve. */
    val credentialWarning: StateFlow<String?> = credentialWarningState.warning

    fun clearCredentialWarning() {
        credentialWarningState.dismiss()
    }

    init {
        // Monitor network state to trigger immediate reconnect when network is restored
        wsScope.launch {
            isNetworkAvailable.collect { connected ->
                val autoReconnect =
                    runCatching { auth.isAutoReconnect() }
                        .onFailure {
                            HermesLog.w(
                                TAG,
                                "auth.isAutoReconnect() failed; treating auto-reconnect as off: ${it.message}",
                            )
                        }
                        .getOrDefault(false)
                if (connected && shouldReconnectAfterNetworkRestore(autoReconnect)) {
                    HermesLog.d(TAG, "Network restored — triggering immediate reconnect")
                    // Serialize against scheduleReconnect(): both cancel and
                    // replace reconnectJob, so without the lock the collector
                    // and a backoff timer can each open a socket onto the same
                    // `webSocket` field. openSocket() is dispatched rather than
                    // called inline so the lock is never held across ticket
                    // minting or the handshake.
                    synchronized(connectionLock) {
                        if (intentionalClose.get() || isConnected) return@synchronized
                        if (transport == null) {
                            // The monitor fires its first emission as soon as it is installed, which can
                            // precede installTransport(). Reconnecting here would throw inside a
                            // Dispatchers.IO coroutine and take the whole process down.
                            HermesLog.d(TAG, "Network restored before a transport was installed; skipping")
                            return@synchronized
                        }
                        currentBackoff = INITIAL_BACKOFF_MS
                        reconnectJob?.cancel()
                        val generation = connectionGeneration.get()
                        reconnectJob = wsScope.launch { openSocket(generation) }
                    }
                }
            }
        }
        // Extract credential_warning from gateway.ready / session.info payloads.
        wsScope.launch {
            events.collect { event ->
                val data: Map<String, Any?>? =
                    when (event) {
                        is WsEvent.GatewayReady -> event.data
                        is WsEvent.SessionInfo -> event.data
                        else -> null
                    }
                val warning = data?.get("credential_warning") as? String
                credentialWarningState.update(warning)
            }
        }
    }

    // ── Connection helpers ────────────────────────────────────────────────

    @VisibleForTesting
    val isConnected: Boolean get() = connected.get()

    fun setAppForeground(foreground: Boolean) {
        synchronized(connectionLock) {
            appInForeground.set(foreground)
            if (foreground) {
                cancelBackgroundIdleCloseLocked()
            } else {
                disconnectIfIdleInBackground()
            }
        }
    }

    private fun disconnectIfIdleInBackground() {
        synchronized(connectionLock) {
            if (isIdleInBackgroundLocked()) {
                scheduleBackgroundIdleCloseLocked()
            } else {
                cancelBackgroundIdleCloseLocked()
            }
        }
    }

    private fun isIdleInBackgroundLocked(): Boolean =
        !appInForeground.get() &&
            webSocket != null &&
            !pendingReply &&
            !rpcEngine.hasPendingCalls() &&
            messageQueue.isEmpty()

    private fun scheduleBackgroundIdleCloseLocked() {
        if (backgroundIdleJob?.isActive == true) return
        val scheduleGeneration = backgroundIdleScheduleGeneration.incrementAndGet()
        val socketGeneration = connectionGeneration.get()
        backgroundIdleJob =
            wsScope.launch {
                delay(BACKGROUND_IDLE_GRACE_MS)
                synchronized(connectionLock) {
                    if (scheduleGeneration != backgroundIdleScheduleGeneration.get() ||
                        socketGeneration != connectionGeneration.get()
                    ) {
                        return@synchronized
                    }
                    backgroundIdleJob = null
                    if (isIdleInBackgroundLocked()) closeIdleBackgroundSocket()
                }
            }
    }

    private fun cancelBackgroundIdleCloseLocked() {
        backgroundIdleScheduleGeneration.incrementAndGet()
        backgroundIdleJob?.cancel()
        backgroundIdleJob = null
    }

    @VisibleForTesting
    fun hasScheduledBackgroundIdleCloseForTest(): Boolean =
        synchronized(connectionLock) { backgroundIdleJob?.isActive == true }

    @VisibleForTesting
    fun expireBackgroundIdleGraceForTest() {
        synchronized(connectionLock) {
            cancelBackgroundIdleCloseLocked()
            if (isIdleInBackgroundLocked()) closeIdleBackgroundSocket()
        }
    }

    /**
     * Close an idle background socket without disabling future authenticated
     * connections. Unlike [disconnect], this is a lifecycle optimization, not
     * a user-requested stop or credential boundary.
     */
    private fun closeIdleBackgroundSocket() {
        cancelBackgroundIdleCloseLocked()
        connectionGeneration.incrementAndGet()
        backgroundIdleClosed.set(true)
        reconnectJob?.cancel()
        reconnectJob = null
        outboundDrainJob?.cancel()
        outboundDrainJob = null
        stopHealthTracking()
        rejectAllPending()
        webSocket?.close(1000, "Background idle")
        webSocket = null
        connected.set(false)
        _connectionStatus.value = ConnectionStatus.DISCONNECTED
    }

    /**
     * Drop a stale AUTH_EXPIRED so the next connect() is allowed.
     *
     * connect() deliberately refuses to run from AUTH_EXPIRED, on the assumption
     * that only a sign-in can clear it. A browser reload that adopts a verified
     * session is exactly that case: the session is proven live, yet the persisted
     * status still says otherwise, so the app hangs on "Reconnecting..." while REST
     * keeps working. Call this only once a session has actually been verified.
     */
    fun clearStaleAuthExpiry() {
        synchronized(connectionLock) {
            val status = _connectionStatus.value
            val stuck =
                status == ConnectionStatus.AUTH_EXPIRED ||
                    (
                        webSocket == null &&
                            (
                                status == ConnectionStatus.CONNECTING ||
                                    status == ConnectionStatus.RECONNECTING
                            )
                    )
            if (stuck) {
                _connectionStatus.value = ConnectionStatus.DISCONNECTED
                HermesLog.d(TAG, "cleared stale $status after a verified session")
            }
        }
    }

    @VisibleForTesting
    fun shouldReconnectAfterNetworkRestore(autoReconnect: Boolean): Boolean =
        !isConnected &&
            !intentionalClose.get() &&
            !backgroundIdleClosed.get() &&
            autoReconnect

    /**
     * E2E: reset process-wide request state before each androidTest runs.
     *
     * `HermesWsClient` is a Kotlin `object`, so `requestId` (process-scope
     * `AtomicInteger`) survives across the three E2E classes in the same
     * instrumentation JVM — without this hook, the 2nd and 3rd tests see
     * ids > 1 for what used to be the first send, and their hardcoded
     * scripted `"1"`/`"2"`/`"3"` reply ids never match the outgoing
     * JSON-RPC frames. ChatViewModel.handleRpcResult (line 750) does
     * `pendingRequests.remove(id) ?: return`, so an unmatched id silently
     * drops the `session.list` reply and the rail renders empty —
     * `waitUntilAtLeastOneExists(rail_item_*)` then times out at 30s.
     *
     * @param rejectInflight fail any not-yet-replied pending requests so
     *   their callers don't hang across the test boundary.
     */
    @VisibleForTesting
    fun resetRequestCounterForTest(rejectInflight: Boolean = true) {
        if (rejectInflight) rejectAllPending()
        rpcEngine.resetRequestCounter()
    }

    /** Open a socket connection using settings from [WsAuthConfig]. */
    fun connect() {
        val generation =
            synchronized(connectionLock) {
                if (connected.get()) {
                    HermesLog.d(TAG, "Already connected — skipping")
                    return
                }
                // Permanent diagnostic: a hung "Reconnecting" banner with no
                // socket dial in the access log is impossible to tell apart from
                // a rejected upgrade. This line says which one it is.
                HermesLog.d(TAG, "connect() called; status=${_connectionStatus.value}")
                // Guard against re-entrant connect() while a connection is
                // already in flight. Only start from a terminal state.
                if (_connectionStatus.value == ConnectionStatus.CONNECTING ||
                    _connectionStatus.value == ConnectionStatus.RECONNECTING
                ) {
                    HermesLog.d(
                        TAG,
                        "Connection already in flight (${_connectionStatus.value}) — skipping",
                    )
                    return
                }
                // AUTH_EXPIRED cannot be resolved by reconnecting alone.
                if (_connectionStatus.value == ConnectionStatus.AUTH_EXPIRED) {
                    HermesLog.d(TAG, "Connection is AUTH_EXPIRED — skipping reconnect; re-auth required")
                    return
                }
                cancelBackgroundIdleCloseLocked()
                intentionalClose.set(false)
                backgroundIdleClosed.set(false)
                ticketAuthRetryUsed.set(false)
                acceptQueuedMessages.set(true)
                currentBackoff = INITIAL_BACKOFF_MS
                _connectionStatus.value = ConnectionStatus.CONNECTING
                connectionGeneration.incrementAndGet()
            }
        // Dispatched rather than inline, matching the reconnect paths above: the
        // lock must not be held across ticket minting or the handshake, and the
        // mint is suspending now — a browser cannot block on HTTP.
        wsScope.launch { openSocket(generation) }
    }

    /**
     * In gated mode, mint a fresh socket ticket from the dashboard. The
     * ticket is single-use and has a 30-second time-to-live (TTL), so a new
     * one is required on every connect and reconnect.
     *
     * Dashboard access and refresh cookies are attached automatically by the
     * shared CookieJar on the installed gateway HTTP client. The ticket
     * endpoint decides whether those cookies represent a live or refreshable
     * session.
     *
     * Distinguishes a definitive authentication rejection from a retryable
     * transport/server failure. Only the former should force the user to sign
     * in again; treating every ticket-mint failure as expired authentication
     * turns brief gateway or network interruptions into logout loops.
     */
    private suspend fun refreshWsTicketIfNeeded(): TicketRefreshResult {
        val isGated =
            try {
                auth.isGatedMode()
            } catch (_: IllegalStateException) {
                // serverStore not initialized yet (transient early call); treat
                // as loopback so a stale-token refresh still runs. Log so a real
                // misconfiguration isn't silently swallowed.
                HermesLog.w(TAG, "serverStore uninitialized during WS handshake; assuming non-gated")
                false
            }
        if (!isGated) {
            // The loopback dashboard token is regenerated on every server
            // restart. Refresh it before each socket handshake so automatic
            // reconnect does not get stuck in AUTH_EXPIRED with a stale token.
            loopbackTokenRefresher()
            return TicketRefreshResult(TicketRefreshStatus.READY)
        }

        // Do not preflight on a client-known access-cookie name. HTTPS
        // deployments prefix that cookie with `__Host-` or `__Secure-`, and
        // the access cookie may legitimately be absent while the server still
        // has a valid refresh cookie. The authenticated ticket endpoint is the
        // authority: the shared CookieJar attaches every applicable cookie and
        // the server either refreshes the session or returns an auth failure.
        try {
            val client =
                httpClient
                    ?: run {
                        HermesLog.e(
                            TAG,
                            "WS client has no HTTP client: the platform entry must call " +
                                "HermesWsClient.installHttpClient(...). No socket can be " +
                                "dialled until it does.",
                        )
                        return TicketRefreshResult(TicketRefreshStatus.MISSING_HTTP_CLIENT)
                    }
            val url = auth.endpointForBuild().baseUrl.resolve("api/auth/ws-ticket").toString()

            return withContext(ioDispatcher) {
                val response = client.post(url) { setBody("{}") }
                if (response.status.value !in 200..299) {
                    HermesLog.w(
                        TAG,
                        "WS ticket refresh failed: HTTP ${response.status.value}",
                    )
                    return@withContext if (response.status.value == 401 || response.status.value == 403) {
                        TicketRefreshResult(TicketRefreshStatus.AUTHENTICATION_FAILED)
                    } else {
                        TicketRefreshResult(TicketRefreshStatus.TRANSIENT_FAILURE)
                    }
                }

                val ticket =
                    AuthPayloads.webSocketTicket(response.bodyAsText())
                if (ticket.isNullOrBlank()) {
                    HermesLog.w(
                        TAG,
                        "WS ticket refresh failed: invalid response",
                    )
                    return@withContext TicketRefreshResult(TicketRefreshStatus.TRANSIENT_FAILURE)
                }

                if (HermesLog.isDebug) HermesLog.d(TAG, "WS ticket refreshed")
                TicketRefreshResult(TicketRefreshStatus.READY, ticket)
            }
        } catch (e: Exception) {
            HermesLog.w(TAG, "WS ticket refresh failed: ${e::class.simpleName}")
            return TicketRefreshResult(TicketRefreshStatus.TRANSIENT_FAILURE)
        }
    }

    private data class TicketRefreshResult(
        val status: TicketRefreshStatus,
        val ticket: String? = null,
    )

    private enum class TicketRefreshStatus {
        READY,
        AUTHENTICATION_FAILED,
        TRANSIENT_FAILURE,

        /**
         * The platform entry never called [installHttpClient]. This is a wiring bug, not a
         * network condition: retrying cannot fix it, and silently degrading to
         * [TRANSIENT_FAILURE] hides it behind a permanent "Reconnecting..." banner. The web
         * entry shipped without this seam once and the failure took an evening to find.
         */
        MISSING_HTTP_CLIENT,
    }

    /**
     * Cleanly close the socket and stop auto-reconnect.
     *
     * Pass [clearPendingMessages] whenever the credentials behind the
     * connection are being discarded — logout, sign-in-required routing, or a
     * successful login that may target a different profile. Queued frames were
     * composed against the previous identity; without clearing them the next
     * [onOpen] would flush them into whichever session opens next.
     *
     * A plain reconnect (same credentials, same profile) must keep the queue,
     * which is the whole reason it exists.
     */
    fun disconnect(clearPendingMessages: Boolean = false) {
        synchronized(connectionLock) {
            cancelBackgroundIdleCloseLocked()
            connectionGeneration.incrementAndGet()
            intentionalClose.set(true)
            backgroundIdleClosed.set(false)
            ticketAuthRetryUsed.set(false)
            acceptQueuedMessages.set(!clearPendingMessages)
            reconnectJob?.cancel()
            reconnectJob = null
            outboundDrainJob?.cancel()
            outboundDrainJob = null
            stopHealthTracking()
            // Fail in-flight RPC callers now; otherwise they hang until the
            // 120 s per-request timeout after a profile transition.
            rejectAllPending()
            pendingReplayResponses.clear()
            webSocket?.close(1000, "Client closed")
            webSocket = null
            activeConnectionProfileId = null
            activeConnectionGeneration = -1
            connected.set(false)
            if (clearPendingMessages) {
                messageQueue.clear()
                pendingPromptSessions.clear()
                pendingReply = false
            }
            _connectionStatus.value = ConnectionStatus.DISCONNECTED
        }
    }

    // ── Awaited RPC request layer (issue #526) ─────────────────────────
    // Mirrors desktop apps/shared JsonRpcGatewayClient.request(): an in-flight
    // map with a per-call timeout and rejectAllPending on socket close, so a
    // dropped RPC response can't leave a caller awaiting forever.

    /** Thrown when an awaited [request] is neither answered nor rejected within [REQUEST_TIMEOUT_MS], or is rejected by a disconnect. */
    class HermesRpcException(
        message: String,
    ) : Exception(message)

    /**
     * Default per-request timeout. Matches the desktop
     * `apps/shared` `JsonRpcGatewayClient.DEFAULT_REQUEST_TIMEOUT_MS` (120s),
     * so legitimately long agent turns are not pruned early.
     */
    const val REQUEST_TIMEOUT_MS: Long = 120_000L

    private data class ReplayAdmission(
        val method: String,
        val profileId: String,
        val connectionGeneration: Int,
        val runtimeSessionId: String,
    )

    /**
     * Send a JSON-RPC request that expects a result and returns a
     * [CompletableDeferred] for it — mirroring the desktop
     * `JsonRpcGatewayClient.request()`. Fire-and-forget notifications should
     * keep using [send].
     *
     * The deferred is completed on the matching [WsEvent.RpcResult] /
     * [WsEvent.RpcError], rejected after [timeoutMs] (no response), or
     * rejected by [rejectAllPending] when the socket closes.
     */
    fun request(
        method: String,
        params: Map<String, Any> = emptyMap(),
        timeoutMs: Long = REQUEST_TIMEOUT_MS,
    ): CompletableDeferred<Any?> =
        synchronized(connectionLock) {
            rpcEngine.request(
                method = method,
                params = params,
                timeoutMs = timeoutMs,
                metadata = replayAdmission(method, params),
                send = { id, frame ->
                    sendPrepared(id, method, params, frame)
                    // The unbound path may queue for a reconnect; the pending
                    // call and its timeout remain the caller's contract.
                    true
                },
            )
        }

    /** Internal typed adapter proof: encode typed params, await, decode the typed result. */
    internal suspend fun <P, R> callEndpoint(
        endpoint: RpcEndpoint<P, R>,
        params: P,
        timeoutMs: Long = REQUEST_TIMEOUT_MS,
    ): R? =
        endpoint.decodeResult(
            request(endpoint.method, endpoint.encodeParams(params), timeoutMs).await(),
        )

    /**
     * Answer or cancel exactly one privileged gateway request.
     *
     * Unlike [send] this has no queue, no reconnect retry, and no fallback: the
     * frame either goes out on the very socket generation that dispatched the
     * request, under the same profile, or the call fails. A privileged frame
     * replayed onto a replacement connection would authorize a request the user
     * never saw, so a stale [binding] must never reach the wire.
     *
     * The returned deferred completes only on the gateway's own acknowledgement
     * (or its error / the request timeout), so callers can gate destructive UI
     * transitions on a real ack.
     */
    fun privilegedRequest(
        method: String,
        binding: PrivilegedRequestBinding,
        params: Map<String, String> = emptyMap(),
    ): CompletableDeferred<Any?> =
        synchronized(connectionLock) {
            val ws = webSocket
            if (!appInForeground.get() || !connected.get() || ws == null ||
                binding.runtimeSessionId.isBlank() ||
                binding.connectionGeneration != activeConnectionGeneration ||
                binding.profileId != activeConnectionProfileId ||
                binding.profileId != auth.getSelectedProfileId() ||
                ActiveSessionHolder.activeSessionId.value != binding.runtimeSessionId
            ) {
                val deferred = CompletableDeferred<Any?>()
                deferred.completeExceptionally(HermesRpcException("Privileged request is no longer active"))
                return@synchronized deferred
            }
            val allParams: Map<String, Any> =
                params +
                    mapOf(
                        "session_id" to binding.runtimeSessionId,
                        "request_id" to binding.requestId,
                    )
            rpcEngine.request(
                method = method,
                params = allParams,
                timeoutMs = REQUEST_TIMEOUT_MS,
                send = { _, frame -> ws.send(frame) },
                notSentMessage = "Privileged request was not sent",
            )
        }

    /** Respond only on the socket/profile/session that originated this request. */
    fun respondToServerRequest(
        binding: ServerRequestBinding,
        result: JsonElement,
    ): Boolean =
        synchronized(connectionLock) {
            val ws = webSocket
            if (!appInForeground.get() || !connected.get() || ws == null ||
                binding.requestId.isBlank() || binding.runtimeSessionId.isBlank() ||
                binding.connectionGeneration != activeConnectionGeneration ||
                binding.profileId != activeConnectionProfileId ||
                binding.profileId != auth.getSelectedProfileId() ||
                ActiveSessionHolder.activeSessionId.value != binding.runtimeSessionId
            ) {
                return@synchronized false
            }
            ws.send(
                buildJsonObject {
                    put("jsonrpc", "2.0")
                    put("id", binding.requestId)
                    put("result", result)
                }.toString(),
            )
        }

    /** Capture the exact live profile/socket identity for a later bound request. */
    fun connectionBinding(expectedProfileId: String): ConnectionBinding? =
        synchronized(connectionLock) {
            val socket = webSocket
            if (!connected.get() ||
                socket == null ||
                activeConnectionProfileId != expectedProfileId ||
                activeConnectionGeneration < 0
            ) {
                null
            } else {
                ConnectionBinding(expectedProfileId, activeConnectionGeneration, socket)
            }
        }

    /** Synchronously validate that [binding] still identifies the exact live socket. */
    fun isConnectionBindingCurrent(binding: ConnectionBinding): Boolean =
        synchronized(connectionLock) {
            connected.get() &&
                webSocket === binding.socket &&
                activeConnectionProfileId == binding.profileId &&
                activeConnectionGeneration == binding.generation
        }

    /**
     * Atomically send an awaited request on an exact live foreground socket.
     *
     * This bound path is intentionally separate from [request]/[send]: a control
     * request must fail closed rather than enter [messageQueue] or trigger a
     * reconnect when its captured profile, runtime session, or socket changes.
     */
    fun requestForConnection(
        binding: ConnectionBinding,
        method: String,
        params: Map<String, Any> = emptyMap(),
        timeoutMs: Long = REQUEST_TIMEOUT_MS,
    ): CompletableDeferred<Any?> =
        synchronized(connectionLock) {
            val runtimeSessionId = wireString(params["session_id"])
            if (!appInForeground.get() ||
                !connected.get() ||
                webSocket !== binding.socket ||
                activeConnectionProfileId != binding.profileId ||
                activeConnectionGeneration != binding.generation ||
                auth.getSelectedProfileId() != binding.profileId ||
                runtimeSessionId == null ||
                ActiveSessionHolder.activeSessionId.value != runtimeSessionId
            ) {
                val deferred = CompletableDeferred<Any?>()
                deferred.completeExceptionally(
                    HermesRpcException("socket binding changed — request cancelled"),
                )
                return@synchronized deferred
            }

            rpcEngine.request(
                method = method,
                params = params,
                timeoutMs = timeoutMs,
                send = { _, frame -> binding.socket.send(frame) },
                notSentMessage = "Bound request was not sent",
            )
        }

    /**
     * Atomically send an awaited profile-scoped request on an exact live socket.
     *
     * Unlike [requestForConnection], this path does not require an active chat
     * session. It is for profile-level reads such as `session.active_list` and
     * still fails closed across profile, generation, or socket changes.
     */
    fun requestForProfileConnection(
        binding: ConnectionBinding,
        method: String,
        params: Map<String, Any> = emptyMap(),
        timeoutMs: Long = REQUEST_TIMEOUT_MS,
    ): CompletableDeferred<Any?> =
        synchronized(connectionLock) {
            if (!appInForeground.get() ||
                !connected.get() ||
                webSocket !== binding.socket ||
                activeConnectionProfileId != binding.profileId ||
                activeConnectionGeneration != binding.generation ||
                auth.getSelectedProfileId() != binding.profileId
            ) {
                val deferred = CompletableDeferred<Any?>()
                deferred.completeExceptionally(
                    HermesRpcException("socket binding changed — request cancelled"),
                )
                return@synchronized deferred
            }

            rpcEngine.request(
                method = method,
                params = params,
                timeoutMs = timeoutMs,
                send = { _, frame -> binding.socket.send(frame) },
                notSentMessage = "Bound request was not sent",
            )
        }

    suspend fun requestForProfileConnectionAwaited(
        binding: ConnectionBinding,
        method: String,
        params: Map<String, Any> = emptyMap(),
        timeoutMs: Long = REQUEST_TIMEOUT_MS,
    ): Any? {
        val pendingRequest = requestForProfileConnection(binding, method, params, timeoutMs)
        return try {
            pendingRequest.await()
        } finally {
            cancelPendingRequest(pendingRequest)
        }
    }

    /** Complete (or fail) a single pending call and cancel its timer. */
    private fun resolvePending(
        id: String,
        result: Any?,
        error: JsonRpcError?,
    ): WsRpcEngine.Resolution? {
        val resolution = rpcEngine.resolve(id, result, error) ?: return null
        disconnectIfIdleInBackground()
        return resolution
    }

    /**
     * Tell the gateway this connection can receive server-initiated requests.
     *
     * The handshake is tied to the exact socket generation so a reconnect gets a
     * fresh capability advertisement, while duplicate `gateway.ready` frames on
     * one socket do not. A call that cannot be sent on this binding simply fails
     * its pending entry; it must never leak to the next connection.
     */
    private fun advertiseClientCapabilities(
        socket: WsSocket,
        profileId: String?,
        eventSocketGeneration: Int,
    ) {
        if (serverCapabilityAdvertisedGeneration.get() == eventSocketGeneration) return
        serverCapabilityAdvertisedGeneration.set(eventSocketGeneration)
        rpcEngine.request(
            method = WsContracts.clientCapabilities.method,
            params =
                WsContracts.clientCapabilities.encodeParams(
                    ClientCapabilitiesParams(serverRequests = true),
                ),
            timeoutMs = REQUEST_TIMEOUT_MS,
            metadata = ClientCapabilityRequest(eventSocketGeneration),
            send = { _, frame ->
                synchronized(connectionLock) {
                    if (!connected.get() ||
                        socket !== webSocket ||
                        activeConnectionGeneration != eventSocketGeneration ||
                        activeConnectionProfileId != profileId
                    ) {
                        return@synchronized false
                    }
                    socket.send(frame)
                }
            },
            notSentMessage = "client.capabilities was not sent",
        )
    }

    /**
     * Close a server-initiated request Pylon cannot answer.
     *
     * Leaving it unanswered blocks the gateway turn forever. Unknown methods and
     * malformed frames get a JSON-RPC error on the same socket; callers keep the
     * event visible only for diagnostics.
     */
    private fun rejectUnsupportedServerRequest(
        socket: WsSocket,
        requestId: String,
        method: String,
    ) {
        val response =
            if (method == "plugin.request") {
                JsonRpcResponse(
                    jsonrpc = "2.0",
                    id = requestId,
                    result =
                        HermesJson.instance.encodeToJsonElement(
                            PluginRequestResult(
                                ok = false,
                                error = "Pylon is not a plugin desktop host",
                            ),
                        ),
                )
            } else {
                JsonRpcResponse(
                    jsonrpc = "2.0",
                    id = requestId,
                    error = JsonRpcError(-32601, "Method not supported: $method"),
                )
            }
        socket.send(HermesJson.instance.encodeToString(response))
    }

    /** Remove a request abandoned by its owning coroutine and cancel its timeout. */
    private fun cancelPendingRequest(deferred: CompletableDeferred<Any?>) {
        if (rpcEngine.cancel(deferred)) {
            disconnectIfIdleInBackground()
        }
    }

    private val pendingReplayResponses: MutableMap<String, ReplayAdmission> = concurrentMutableMap()
    private val clientCapabilityResults: MutableMap<Int, ClientCapabilitiesResult> = concurrentMutableMap()

    private data class ClientCapabilityRequest(val connectionGeneration: Int)

    @VisibleForTesting
    fun clientCapabilitiesForGenerationForTest(generation: Int): ClientCapabilitiesResult? =
        clientCapabilityResults[generation]

    /**
     * Admission to mint for a replayed `session.resume`, or null when the frame is not a replay.
     *
     * Takes [connectionLock] itself rather than trusting the caller to hold it: the identity below
     * is a *pair* (profile + generation), and reading the halves apart can pair a new profile with
     * the previous generation — an admission that looks current but names another socket's run.
     * Both call sites happen to hold the lock already; reentrancy makes this cost nothing and
     * removes the convention from the correctness argument.
     */
    private fun replayAdmission(
        method: String,
        params: Map<String, Any>,
    ): ReplayAdmission? {
        if (method != WsMethods.SESSION_RESUME) return null
        val sessionId = wireString(params["session_id"])?.takeIf { it.isNotBlank() } ?: return null
        return synchronized(connectionLock) {
            val profileId = activeConnectionProfileId ?: return@synchronized null
            if (!connected.get() || activeConnectionGeneration < 0) return@synchronized null
            ReplayAdmission(method, profileId, activeConnectionGeneration, sessionId)
        }
    }

    private fun ReplayAdmission.isCurrent(
        profileId: String,
        generation: Int,
    ): Boolean =
        method == WsMethods.SESSION_RESUME &&
            this.profileId == profileId &&
            connectionGeneration == generation &&
            auth.getSelectedProfileId() == profileId &&
            ActiveSessionHolder.activeSessionId.value == runtimeSessionId

    /**
     * Fail and clear every in-flight [request]. Called on disconnect /
     * reconnect so callers awaiting a result don't hang across a socket
     * close — mirrors desktop `JsonRpcGatewayClient.rejectAllPending(error)`
     * invoked on socket close.
     */
    fun rejectAllPending(
        error: HermesRpcException =
            HermesRpcException("Connection lost — request cancelled"),
    ) {
        rpcEngine.rejectAll(error) { id, method ->
            HermesLog.w(TAG, "Rejecting pending request on disconnect: $method (id=$id)")
        }
    }

    // ── Send helpers ─────────────────────────────────────────────────────

    /**
     * Send a JSON-RPC request with the given [method] and optional [params].
     * @return the request id used (can be matched against [WsEvent.RpcResult]).
     */
    fun send(
        method: String,
        params: Map<String, Any> = emptyMap(),
        onSent: ((String) -> Unit)? = null,
    ): String {
        val id = rpcEngine.nextId()
        onSent?.invoke(id)
        val json = rpcEngine.encodeRequest(id, method, params)
        sendPrepared(id, method, params, json)
        return id
    }

    /** Queue-or-write an already-encoded frame; policy stays in the client. */
    private fun sendPrepared(
        id: String,
        method: String,
        params: Map<String, Any>,
        json: String,
    ): Boolean {
        HermesLog.d(
            TAG,
            "send method=$method id=$id (${json.length}B) connected=${connected.get()} ws=${webSocket != null}",
        )
        var accepted = false
        synchronized(connectionLock) {
            cancelBackgroundIdleCloseLocked()
            if (method == WsMethods.PROMPT_SUBMIT) {
                pendingPromptSessions[id] = wireString(params["session_id"]) ?: ""
                pendingReply = true
            }
            val ws = webSocket
            if (ws != null && connected.get()) {
                if (!rpcEngine.hasPendingCall(id)) {
                    replayAdmission(method, params)?.let { pendingReplayResponses[id] = it }
                }
                // OkHttp returns false when the frame could not be enqueued —
                // the socket is closing or its outgoing buffer is full. The
                // previous code ignored that and silently dropped the message.
                if (ws.send(json)) {
                    accepted = true
                    HermesLog.d(TAG, "send direct ok id=$id method=$method")
                } else {
                    if (webSocket !== ws || !acceptQueuedMessages.get()) {
                        HermesLog.w(
                            TAG,
                            "send identity-change drop id=$id method=$method " +
                                "wsMatches=${webSocket === ws} accept=${acceptQueuedMessages.get()}",
                        )
                    } else if (isRetryableMessage(json)) {
                        HermesLog.w(TAG, "WS rejected outgoing message — queuing for reconnect")
                        messageQueue.add(json)
                        accepted = true
                        HermesLog.d(TAG, "send queued id=$id method=$method queueSize=${messageQueue.size}")
                        recoverRejectedSocket(ws)
                    } else {
                        HermesLog.w(TAG, "WS rejected oversized outgoing message — not retrying")
                    }
                }
            } else if (acceptQueuedMessages.get()) {
                if (isRetryableMessage(json)) {
                    HermesLog.d(TAG, "WS disconnected — queuing message")
                    messageQueue.add(json)
                    accepted = true
                    HermesLog.d(TAG, "send queued (no ws) id=$id method=$method queueSize=${messageQueue.size}")
                } else {
                    HermesLog.w(TAG, "WS disconnected with oversized outgoing message — not queueing")
                }
            } else {
                HermesLog.w(TAG, "WS credentials cleared — dropping outgoing message")
            }
            if (!accepted && method == WsMethods.PROMPT_SUBMIT) {
                pendingPromptSessions.remove(id)
                pendingReply = pendingPromptSessions.isNotEmpty()
            }
            if (!accepted) pendingReplayResponses.remove(id)
            if (accepted && backgroundIdleClosed.compareAndSet(true, false)) {
                startConnectionLocked()
            }
            if (accepted) disconnectIfIdleInBackground()
        }
        return accepted
    }

    /**
     * Sends a clarification answer only on the exact socket that delivered the
     * prompt. Control replies are never queued across reconnect/profile changes.
     */
    fun respondToClarify(
        sessionId: String,
        clarifyRequestId: String,
        questionId: String?,
        answer: String,
        sourceProfileId: String,
        sourceConnectionGeneration: Int,
    ): Boolean =
        synchronized(connectionLock) {
            val ws = webSocket
            if (!appInForeground.get() ||
                !connected.get() ||
                ws == null ||
                sessionId.isBlank() ||
                clarifyRequestId.isBlank() ||
                sourceConnectionGeneration != activeConnectionGeneration ||
                sourceProfileId != activeConnectionProfileId ||
                sourceProfileId != auth.getSelectedProfileId() ||
                ActiveSessionHolder.activeSessionId.value != sessionId
            ) {
                return@synchronized false
            }
            val params =
                buildMap<String, Any> {
                    put("session_id", sessionId)
                    put("clarify_id", clarifyRequestId)
                    put("request_id", clarifyRequestId)
                    put("response", answer)
                    put("answer", answer)
                    questionId?.let { put("question_id", it) }
                }
            val id = rpcEngine.nextId()
            val request =
                JsonRpcRequest(
                    id = id,
                    method = WsMethods.CLARIFY_RESPOND,
                    params = params.mapValues { it.value.toJsonElement() },
                )
            ws.send(HermesJson.instance.encodeToString(request))
        }

    /** Start an idle-close recovery without reopening a credential boundary. */
    private fun startConnectionLocked() {
        if (intentionalClose.get() || !acceptQueuedMessages.get() || connected.get()) return
        if (_connectionStatus.value == ConnectionStatus.CONNECTING ||
            _connectionStatus.value == ConnectionStatus.RECONNECTING ||
            _connectionStatus.value == ConnectionStatus.AUTH_EXPIRED
        ) {
            return
        }
        ticketAuthRetryUsed.set(false)
        currentBackoff = INITIAL_BACKOFF_MS
        _connectionStatus.value = ConnectionStatus.CONNECTING
        val generation = connectionGeneration.incrementAndGet()
        reconnectJob?.cancel()
        reconnectJob = wsScope.launch { openSocket(generation) }
    }

    /**
     * A frame larger than OkHttp's outgoing-buffer ceiling is rejected again on
     * every retry, so queueing it would livelock the drain loop. The cheap
     * length checks avoid encoding the string except in the ambiguous band.
     */
    private fun isRetryableMessage(json: String): Boolean {
        if (json.length > MAX_OUTBOUND_MESSAGE_BYTES) return false
        if (json.length <= MAX_OUTBOUND_MESSAGE_BYTES / 4) return true
        return json.encodeToByteArray().size <= MAX_OUTBOUND_MESSAGE_BYTES
    }

    /**
     * Recover from a send OkHttp refused. The socket is no longer usable for
     * new frames, but it may still be draining what it already accepted, so
     * give it a bounded grace period before cancelling and reconnecting.
     *
     * Caller must hold [connectionLock].
     */
    private fun recoverRejectedSocket(ws: WsSocket) {
        val generation = connectionGeneration.get()
        connected.set(false)
        _connectionStatus.value = ConnectionStatus.RECONNECTING
        if (!ws.hasPendingWrites()) {
            ws.cancel()
            scheduleReconnect(generation)
            return
        }
        if (intentionalClose.get()) return
        outboundDrainJob?.cancel()
        outboundDrainJob =
            wsScope.launch {
                delay(OUTBOUND_DRAIN_TIMEOUT_MS)
                synchronized(connectionLock) {
                    if (generation == connectionGeneration.get() &&
                        !connected.get() && !intentionalClose.get() && webSocket === ws
                    ) {
                        ws.cancel()
                        outboundDrainJob = null
                        scheduleReconnect(generation)
                    }
                }
            }
    }

    /**
     * Flush queued frames onto a freshly opened socket.
     *
     * Peeks rather than polls: a frame OkHttp refuses stays at the head of the
     * queue so the next connection can retry it, instead of being dropped the
     * way the previous unconditional `poll()` loop did. An oversized frame can
     * never succeed, so it is discarded to avoid livelocking the loop.
     */
    private fun drainQueue(ws: WsSocket) {
        // e2e-38: drain OUTSIDE connectionLock so handleGatewayReady's
        // send()s (which also take the lock) can enqueue while we drain
        // instead of deadlocking on the lock and dropping the RPCs.
        while (true) {
            val msg = messageQueue.peek() ?: break
            if (!isRetryableMessage(msg)) {
                HermesLog.w(TAG, "Dropping oversized queued message")
                messageQueue.poll()
                continue
            }
            if (!ws.send(msg)) {
                HermesLog.w(TAG, "WS rejected queued message — retaining for next connection")
                recoverRejectedSocket(ws)
                return
            }
            messageQueue.poll()
        }
        disconnectIfIdleInBackground()
    }

    private fun newSubmissionId(): String = "sub-" + Random.nextLong().toULong().toString(16).padStart(16, '0')

    /** Convenience: submit a user prompt to an existing session. */
    fun sendMessage(
        sessionId: String,
        text: String,
        onSent: ((String) -> Unit)? = null,
        queued: Boolean = false,
    ): String {
        return edge.fireAndForget(
            WsContracts.promptSubmit,
            PromptSubmitParams(
                sessionId = sessionId,
                text = text,
                submissionId = newSubmissionId(),
                queued = queued.takeIf { it },
            ),
            onSent,
        )
    }

    /**
     * Submit a prompt only if the profile, runtime session, and concrete socket
     * captured when the user accepted the send are still current. This path
     * deliberately never queues or replays across a connection.
     *
     * [submissionId] is the client-chosen admission idempotency key: the caller
     * (PromptDeliveryTracker) owns it so a retry can resend the exact same params.
     * When omitted (non-tracked plain submits) a fresh id is minted here.
     */
    fun sendMessageForConnection(
        binding: ConnectionBinding,
        sessionId: String,
        text: String,
        onSent: ((String) -> Unit)? = null,
        submissionId: String? = null,
    ): Boolean =
        sendForConnection(
            binding = binding,
            runtimeSessionId = sessionId,
            method = WsContracts.promptSubmit.method,
            params =
                WsContracts.promptSubmit.encodeParams(
                    PromptSubmitParams(
                        sessionId = sessionId,
                        text = text,
                        submissionId = submissionId ?: newSubmissionId(),
                    ),
                ),
            onSent = onSent,
        )

    /**
     * Send an active-turn redirect on the same immutable transport binding.
     *
     * [executionGeneration] is the turn generation learned from the session snapshot/turn events;
     * the gateway's canonical contract for redirect requires it (`4001` without). Callers with no
     * known generation must send a plain prompt instead — the non-null type makes a bare verb
     * unrepresentable.
     */
    fun sendRedirectForConnection(
        binding: ConnectionBinding,
        sessionId: String,
        text: String,
        executionGeneration: Int,
        onSent: ((String) -> Unit)? = null,
    ): Boolean {
        val contract = WsContracts.sessionRedirect
        return sendForConnection(
            binding = binding,
            runtimeSessionId = sessionId,
            method = contract.method,
            params =
                contract.encodeParams(
                    CorrectionParams(
                        sessionId = sessionId,
                        text = text,
                        executionGeneration = executionGeneration,
                    ),
                ),
            onSent = onSent,
        )
    }

    private fun sendForConnection(
        binding: ConnectionBinding,
        runtimeSessionId: String,
        method: String,
        params: Map<String, Any>,
        onSent: ((String) -> Unit)?,
    ): Boolean =
        synchronized(connectionLock) {
            val ws = webSocket
            if (!connected.get() ||
                ws == null ||
                ws !== binding.socket ||
                activeConnectionProfileId != binding.profileId ||
                activeConnectionGeneration != binding.generation ||
                auth.getSelectedProfileId() != binding.profileId ||
                ActiveSessionHolder.activeSessionId.value != runtimeSessionId
            ) {
                return@synchronized false
            }
            val id = rpcEngine.nextId()
            val request =
                JsonRpcRequest(
                    id = id,
                    method = method,
                    params = params.mapValues { it.value.toJsonElement() },
                )
            val json = HermesJson.instance.encodeToString(request)
            if (!ws.send(json)) return@synchronized false
            if (method == WsMethods.PROMPT_SUBMIT) {
                pendingPromptSessions[id] = runtimeSessionId
                pendingReply = true
            }
            onSent?.invoke(id)
            true
        }

    /**
     * Convenience: steer the active model turn while it is still generating
     * (backend `session.redirect`).
     *
     * Fire-and-forget. The backend either rewrites the live turn, queues the
     * correction as the next turn, or rejects it (`4010` unsupported, `4001` canonical contract
     * mismatch). The caller's ViewModel is responsible for falling back to [sendMessage] on any
     * correction refusal so the typed text is never lost (see `RpcErrorPolicy`).
     */
    fun sendRedirect(
        sessionId: String,
        text: String,
        executionGeneration: Int,
        onSent: ((String) -> Unit)? = null,
    ): String {
        val contract = WsContracts.sessionRedirect
        return send(
            method = contract.method,
            params =
                contract.encodeParams(
                    CorrectionParams(
                        sessionId = sessionId,
                        text = text,
                        executionGeneration = executionGeneration,
                    ),
                ),
            onSent = onSent,
        )
    }

    /** Typed verbs enter the four doors through this edge. */
    internal val edge: GatewayEdge =
        GatewayEdge(
            object : EdgeTransport {
                override fun edgeSend(
                    method: String,
                    params: Map<String, Any>,
                    onSent: ((String) -> Unit)?,
                ): String = send(method, params, onSent)

                override fun edgeRequest(
                    method: String,
                    params: Map<String, Any>,
                    timeoutMs: Long,
                ): CompletableDeferred<Any?> = request(method, params, timeoutMs)

                override fun edgeRequestForConnection(
                    binding: ConnectionBinding,
                    method: String,
                    params: Map<String, Any>,
                    timeoutMs: Long,
                ): CompletableDeferred<Any?> = requestForConnection(binding, method, params, timeoutMs)

                override fun edgeRespondToServerRequest(
                    binding: ServerRequestBinding,
                    result: JsonElement,
                ): Boolean = respondToServerRequest(binding, result)

                override fun edgeConnectionBinding(expectedProfileId: String): ConnectionBinding? =
                    connectionBinding(expectedProfileId)
            },
        )

    // ── Internal ─────────────────────────────────────────────────────────

    /** A string param, whether the map was built with plain values or typed JSON elements. */
    private fun wireString(value: Any?): String? =
        when (value) {
            is String -> value
            is JsonPrimitive -> value.takeIf { it.isString }?.content
            is JsonElement -> (value as? JsonPrimitive)?.takeIf { it.isString }?.content
            else -> null
        }

    private suspend fun openSocket(generation: Int) {
        if (generation != connectionGeneration.get()) return
        val profileId = auth.getSelectedProfileId()
        val ticketResult = refreshWsTicketIfNeeded()
        if (generation != connectionGeneration.get()) return
        if (profileId != auth.getSelectedProfileId()) {
            restartAfterProfileChange(generation)
            return
        }
        when (ticketResult.status) {
            TicketRefreshStatus.READY -> _lastHandshakeFailure = "ready"

            TicketRefreshStatus.AUTHENTICATION_FAILED -> {
                _lastHandshakeFailure = "auth"
                HermesLog.w(TAG, "Aborting openSocket: dashboard authentication rejected")
                synchronized(connectionLock) {
                    if (generation != connectionGeneration.get()) return
                    intentionalClose.set(true)
                    _connectionStatus.value = ConnectionStatus.AUTH_EXPIRED
                }
                return
            }

            TicketRefreshStatus.MISSING_HTTP_CLIENT -> {
                _lastHandshakeFailure = "missing-http-client"
                // Not a transient condition, so no reconnect is scheduled: the entry is
                // mis-wired and only a new install can change that.
                synchronized(connectionLock) {
                    if (generation != connectionGeneration.get()) return
                    _connectionStatus.value = ConnectionStatus.DISCONNECTED
                }
                return
            }

            TicketRefreshStatus.TRANSIENT_FAILURE -> {
                _lastHandshakeFailure = "transient"
                HermesLog.w(TAG, "Deferring openSocket: WS ticket refresh temporarily unavailable")
                synchronized(connectionLock) {
                    if (generation != connectionGeneration.get()) return
                    _connectionStatus.value = ConnectionStatus.RECONNECTING
                    scheduleReconnect(generation)
                }
                return
            }
        }
        val url =
            try {
                // E2E override: androidTest sets e2eWsOverride to the
                // MockWebServer loopback URL; the scripted gateway replaces
                // the real dashboard/gateway for the whole test process.
                // For the REAL-gateway E2E (workflow starts `hermes dashboard`
                // with basic-auth gated), the override points at the real
                // `/api/ws`, but `/api/ws` rejects unauthenticated handshakes —
                // append the just-minted ticket so the gateway accepts us.
                e2eWsOverride?.takeIf { it.isNotBlank() }?.let { base ->
                    val minted = ticketResult.ticket
                    if (minted != null && auth.isGatedMode()) {
                        val sep = if ('?' in base) "&" else "?"
                        "$base${sep}ticket=$minted"
                    } else {
                        base
                    }
                } ?: (
                    ticketResult.ticket?.let(auth::wsUrlWithCredential)
                        ?: auth.wsUrl()
                )
            } catch (e: IllegalArgumentException) {
                HermesLog.w(TAG, "socket blocked by transport policy")
                synchronized(connectionLock) {
                    if (generation != connectionGeneration.get()) return
                    _connectionStatus.value = ConnectionStatus.DISCONNECTED
                }
                return
            }
        if (HermesLog.isDebug) {
            HermesLog.d(
                TAG,
                "Connecting to socket endpoint: $url override=${!e2eWsOverride.isNullOrBlank()}",
            )
        }

        var restartForProfileChange = false
        synchronized(connectionLock) {
            when {
                generation != connectionGeneration.get() || intentionalClose.get() -> return
                profileId != auth.getSelectedProfileId() -> {
                    restartForProfileChange = true
                }
                else -> {
                    val eventSocketGeneration = socketGeneration.incrementAndGet()
                    webSocket =
                        requireNotNull(transport) { "WsTransport not installed" }.connect(
                            url,
                            WsListenerImpl(profileId, generation, eventSocketGeneration),
                        )
                    activeConnectionProfileId = profileId
                    activeConnectionGeneration = eventSocketGeneration
                }
            }
        }
        if (restartForProfileChange) restartAfterProfileChange(generation)
    }

    private fun restartAfterProfileChange(generation: Int) {
        val shouldReconnect =
            synchronized(connectionLock) {
                if (generation != connectionGeneration.get()) return
                HermesLog.d(TAG, "Connection profile changed during socket setup; restarting")
                val reconnect = !intentionalClose.get()
                disconnect(clearPendingMessages = true)
                reconnect
            }
        if (shouldReconnect) {
            wsScope.launch { connect() }
        }
    }

    private fun scheduleReconnect(generation: Int) {
        // Reentrant: recoverRejectedSocket() and drainQueue() already hold the
        // lock when they land here.
        synchronized(connectionLock) {
            if (generation != connectionGeneration.get()) return
            if (intentionalClose.get()) return
            if (!auth.isAutoReconnect()) {
                if (HermesLog.isDebug) HermesLog.d(TAG, "Auto-reconnect disabled")
                _connectionStatus.value = ConnectionStatus.DISCONNECTED
                return
            }
            if (!isNetworkConnected()) {
                HermesLog.d(TAG, "No network available — delaying reconnect scheduling")
                _connectionStatus.value = ConnectionStatus.NO_NETWORK
                return
            }
            val delay = currentBackoff
            currentBackoff =
                (currentBackoff * BACKOFF_MULTIPLIER)
                    .toLong()
                    .coerceAtMost(MAX_BACKOFF_MS)
            if (HermesLog.isDebug) HermesLog.d(TAG, "Reconnecting in ${delay}ms …")

            reconnectJob?.cancel()
            reconnectJob =
                wsScope.launch {
                    delay(delay)
                    if (!intentionalClose.get() && !connected.get()) {
                        openSocket(generation)
                    }
                }
        }
    }

    /**
     * A socket ticket is single-use and can be rejected after the dashboard
     * session has already refreshed successfully. In gated mode, mint and try
     * one fresh ticket before declaring the dashboard session expired.
     */
    private fun handleAuthenticationRejected(generation: Int) {
        synchronized(connectionLock) {
            if (generation != connectionGeneration.get()) return
            val isGated =
                runCatching {
                    auth.isGatedMode()
                }.onFailure {
                    // The dangerous default: treating a gated deployment as token auth is
                    // how a session ends up reconnecting forever against a cookie-only
                    // dashboard. Loud on purpose.
                    HermesLog.w(
                        TAG,
                        "auth.isGatedMode() failed; falling back to token auth, which may be wrong: ${it.message}",
                    )
                }.getOrDefault(false)
            if (isGated && !intentionalClose.get() &&
                ticketAuthRetryUsed.compareAndSet(false, true)
            ) {
                HermesLog.w(TAG, "socket ticket rejected; retrying once with a fresh ticket")
                _connectionStatus.value = ConnectionStatus.RECONNECTING
                wsScope.launch { openSocket(generation) }
                return
            }

            intentionalClose.set(true)
            _connectionStatus.value = ConnectionStatus.AUTH_EXPIRED
        }
    }

    /**
     * Detach a terminal socket and fail requests that were awaiting its
     * responses. The identity check and pending-call drain share
     * [connectionLock] with socket assignment and [request], so a stale
     * callback cannot reject calls registered on a replacement socket.
     */
    private fun detachTerminalSocket(
        socket: WsSocket,
        generation: Int,
    ): Boolean =
        synchronized(connectionLock) {
            if (generation != connectionGeneration.get() || socket !== webSocket) {
                return@synchronized false
            }
            webSocket = null
            activeConnectionProfileId = null
            activeConnectionGeneration = -1
            connected.set(false)
            stopHealthTracking()
            rejectAllPending()
            pendingReplayResponses.clear()
            true
        }

    /**
     * Bind [socket] as the live connection for [profileId] and return the
     * listener bound to it.
     *
     * Test seam: production reaches the same state in two steps — [openSocket]
     * records the binding once the transport has connected, then
     * [WsListenerImpl.onOpen] flips [connected] and [ConnectionStatus] — because
     * the socket does not exist until the transport has produced it. Tests
     * driving a connection without a real transport need both steps at once,
     * and this is the single place that knows which fields must move together.
     */
    @VisibleForTesting
    fun installConnection(
        socket: WsSocket,
        profileId: String,
    ): WsListener {
        val eventSocketGeneration = socketGeneration.incrementAndGet()
        synchronized(connectionLock) {
            webSocket = socket
            activeConnectionProfileId = profileId
            activeConnectionGeneration = eventSocketGeneration
            connected.set(true)
            _connectionStatus.value = ConnectionStatus.CONNECTED
        }
        return WsListenerImpl(profileId, connectionGeneration.get(), eventSocketGeneration)
    }

    // ── Test support ─────────────────────────────────────────────────────
    // Seams for HermesWsClientTest, so the suite can read and reset this
    // singleton without reflecting into private fields by name. Production code
    // never calls them. Each mirrors exactly what the reflection it replaced
    // did — same fields, same order, same liveness.

    /** The suite's per-test reset, in the order the reflection performed it. */
    @VisibleForTesting
    fun resetForTest() {
        connected.set(false)
        _connectionStatus.value = ConnectionStatus.DISCONNECTED
        messageQueue.clear()
        pendingPromptSessions.clear()
        pendingReplayResponses.clear()
        pendingReply = false
    }

    /**
     * Cancels work the client started and left running.
     *
     * Separate from [resetForTest] on purpose: that one is also used as *setup*
     * by tests that need a live reconnect job, so cancelling there would break
     * them. This is for teardown only — a reconnect or request-timeout job that
     * outlives its test surfaces as `UncaughtExceptionsBeforeTest` on whichever
     * test runs next.
     */
    @VisibleForTesting
    fun cancelBackgroundWorkForTest() {
        reconnectJob?.cancel()
        reconnectJob = null
        rpcEngine.cancelPendingForTest()
        wsScope.coroutineContext[Job]?.cancelChildren()
    }

    /** The live outbound queue: tests read it and seed frames into it. */
    @VisibleForTesting
    fun outboundQueueForTest(): MutableCollection<String> = messageQueue

    /** Ids of in-flight requests. */
    @VisibleForTesting
    fun pendingCallIdsForTest(): Set<String> = rpcEngine.pendingCallIds()

    /** Timeout jobs attached to in-flight requests. */
    @VisibleForTesting
    fun pendingTimeoutJobsForTest(): List<Job> = rpcEngine.pendingTimeoutJobs()

    @VisibleForTesting
    fun pendingPromptSessionCountForTest(): Int = pendingPromptSessions.size

    @VisibleForTesting
    fun pendingReplayResponseCountForTest(): Int = pendingReplayResponses.size

    @VisibleForTesting
    val connectionGenerationForTest: Int get() = connectionGeneration.get()

    @VisibleForTesting
    fun bumpConnectionGenerationForTest() {
        connectionGeneration.incrementAndGet()
    }

    @VisibleForTesting
    val activeConnectionGenerationForTest: Int get() = activeConnectionGeneration

    @VisibleForTesting
    val currentBackoffForTest: Long get() = currentBackoff

    @VisibleForTesting
    val socketForTest: WsSocket? get() = webSocket

    // ── Listener ─────────────────────────────────────────────────────────

    /**
     * The listener the client hands to [WsTransport.connect]. Public only so the
     * suite can construct a stale-generation instance and drive its callbacks.
     */
    @VisibleForTesting
    class WsListenerImpl(
        private val profileId: String?,
        private val generation: Int,
        private val eventSocketGeneration: Int,
    ) : WsListener {
        override fun onOpen(socket: WsSocket) {
            synchronized(connectionLock) {
                if (generation != connectionGeneration.get() ||
                    socket !== HermesWsClient.webSocket
                ) {
                    HermesLog.d(TAG, "Ignoring stale socket onOpen callback")
                    socket.close(1000, "Superseded connection")
                    return
                }
                HermesLog.i(TAG, "socket opened")
                connected.set(true)
                _connectionStatus.value = ConnectionStatus.CONNECTED
                currentBackoff = INITIAL_BACKOFF_MS
                startHealthTracking()
            }
            // Drain the queue OUTSIDE connectionLock: the ViewModel's
            // loadSessions()/fetchCommandCatalog() take connectionLock inside
            // send(), so draining inside the lock would deadlock the enqueue of
            // the RPCs issued right after gateway.ready — they'd allocate an id
            // but never reach the wire (the e2e-37 "ids 1-2 vanish" symptom).
            drainQueue(socket)
        }

        override fun onText(
            socket: WsSocket,
            text: String,
        ) {
            synchronized(connectionLock) {
                if (generation != connectionGeneration.get() ||
                    socket !== HermesWsClient.webSocket
                ) {
                    HermesLog.d(TAG, "Ignoring stale socket message")
                    return
                }
            }
            // Resolve any in-flight `request()` awaiting this RPC result/error
            // (issue #526) before fanning the parsed event out to collectors.
            val parsedEvent =
                try {
                    val rpc = HermesJson.instance.decodeFromString<JsonRpcResponse>(text)
                    EventParser.parse(rpc, text)
                } catch (e: Exception) {
                    HermesLog.e(
                        TAG,
                        "Failed to parse socket message (${e::class.simpleName})",
                    )
                    WsEvent.Unknown(text)
                }
            // Stamp the dispatching profile and socket generation onto every
            // privileged frame — request *and* expiry. Provenance has to come
            // from the connection that delivered the frame; re-deriving it when
            // the user acts would let a profile switch or reconnect rebind a
            // live request (or let a stale expiry clear a fresh dialog).
            val event =
                when (parsedEvent) {
                    is WsEvent.ServerRequest ->
                        parsedEvent.copy(sourceProfileId = profileId, connectionGeneration = eventSocketGeneration)
                    is WsEvent.ServerRequestCancelled ->
                        parsedEvent.copy(sourceProfileId = profileId, connectionGeneration = eventSocketGeneration)
                    is WsEvent.ApprovalRequest ->
                        parsedEvent.copy(sourceProfileId = profileId, connectionGeneration = eventSocketGeneration)
                    is WsEvent.SudoRequest ->
                        parsedEvent.copy(sourceProfileId = profileId, connectionGeneration = eventSocketGeneration)
                    is WsEvent.SudoExpire ->
                        parsedEvent.copy(sourceProfileId = profileId, connectionGeneration = eventSocketGeneration)
                    is WsEvent.SecretRequest ->
                        parsedEvent.copy(sourceProfileId = profileId, connectionGeneration = eventSocketGeneration)
                    is WsEvent.SecretExpire ->
                        parsedEvent.copy(sourceProfileId = profileId, connectionGeneration = eventSocketGeneration)
                    is WsEvent.ClarifyExpire ->
                        parsedEvent.copy(sourceProfileId = profileId, connectionGeneration = eventSocketGeneration)
                    else -> parsedEvent
                }
            synchronized(connectionLock) {
                if (generation != connectionGeneration.get() ||
                    socket !== HermesWsClient.webSocket
                ) {
                    HermesLog.d(TAG, "Ignoring stale socket message after parsing")
                    return
                }
                lastPongTimestamp = monotonicTimeMs()
                // A parsed gateway frame proves that the fresh ticket established
                // a usable session. Do not reset on unknown/auth-noise frames: that
                // could otherwise permit an immediate rejection loop.
                if (event !is WsEvent.Unknown) {
                    ticketAuthRetryUsed.set(false)
                }
                when (event) {
                    is WsEvent.GatewayReady -> {
                        advertiseClientCapabilities(socket, profileId, eventSocketGeneration)
                    }
                    is WsEvent.ServerRequest -> {
                        if (event.frame == null) {
                            rejectUnsupportedServerRequest(socket, event.id, event.method)
                        }
                    }
                    is WsEvent.RpcResult -> {
                        val resolution = resolvePending(event.id, event.result, null)
                        (resolution?.metadata as? ClientCapabilityRequest)?.let { capabilityRequest ->
                            if (capabilityRequest.connectionGeneration == eventSocketGeneration) {
                                // inventory: handled — a malformed capability result is non-fatal; the next ready frame advertises again.
                                runCatching {
                                    WsContracts.clientCapabilities.decodeResult(event.result)
                                }.getOrNull()?.let { capabilities ->
                                    clientCapabilityResults[capabilityRequest.connectionGeneration] = capabilities
                                }
                            }
                        }
                        val replayAdmission =
                            (resolution?.metadata as? ReplayAdmission)
                                ?: pendingReplayResponses.remove(event.id)
                        val admittedReplay =
                            replayAdmission?.takeIf { admission ->
                                profileId != null && admission.isCurrent(profileId, eventSocketGeneration)
                            }
                        val replaySessionId = admittedReplay?.runtimeSessionId
                        val openRequests =
                            if (replaySessionId != null) {
                                (event.result as? Map<*, *>)?.get("open_requests") as? List<*>
                            } else {
                                null
                            }
                        openRequests?.forEach { entry ->
                            val openRequest = entry as? Map<*, *> ?: return@forEach
                            val openId =
                                (openRequest["id"] as? String)?.takeIf { it.isNotBlank() } ?: return@forEach
                            val method =
                                (openRequest["method"] as? String)?.takeIf { it.isNotBlank() } ?: return@forEach

                            @Suppress("UNCHECKED_CAST")
                            val params = openRequest["params"] as? Map<String, Any?> ?: return@forEach
                            if (wireString(params["session_id"]) != replaySessionId) return@forEach
                            val frame = ServerFrames.decode(method, params)
                            if (frame == null) {
                                rejectUnsupportedServerRequest(socket, openId, method)
                                return@forEach
                            }
                            parsedEvents.tryEmit(
                                SourcedWsEvent(
                                    event =
                                        WsEvent.ServerRequest(
                                            id = openId,
                                            method = method,
                                            params = params,
                                            replayed = true,
                                            sourceProfileId = profileId,
                                            connectionGeneration = eventSocketGeneration,
                                            frame = frame,
                                        ),
                                    profileId = profileId,
                                    connectionGeneration = eventSocketGeneration,
                                ),
                            )
                        }
                    }
                    is WsEvent.RpcError -> {
                        pendingPromptSessions.remove(event.id)
                        pendingReplayResponses.remove(event.id)
                        pendingReply = pendingPromptSessions.isNotEmpty()
                        resolvePending(event.id, null, event.error)
                    }
                    is WsEvent.MessageComplete -> {
                        val completed =
                            pendingPromptSessions.entries.firstOrNull {
                                it.value == event.sessionId
                            }
                        if (completed != null) pendingPromptSessions.remove(completed.key)
                        pendingReply = pendingPromptSessions.isNotEmpty()
                    }
                    else -> Unit
                }
                // Settle every piece of state the event implies BEFORE observers see it. The
                // idle-close booking lives in here: a consumer that reacts to message.complete
                // was previously able to observe the event with no booking yet made, because
                // this ran after the emit. On one thread that window is microseconds; on a
                // loaded CI runner it is long enough to fail an assertion, and for a real
                // observer it is a lie about the client's state.
                disconnectIfIdleInBackground()
                val emitted =
                    parsedEvents.tryEmit(
                        SourcedWsEvent(
                            event =
                                if (event is WsEvent.ClarifyRequest) {
                                    event.copy(
                                        sourceProfileId = profileId,
                                        connectionGeneration = eventSocketGeneration,
                                    )
                                } else {
                                    event
                                },
                            profileId = profileId,
                            connectionGeneration = eventSocketGeneration,
                            storedSessionId =
                                (event as? WsEvent.MessageComplete)?.sessionId?.let(
                                    ActiveSessionHolder::resolveStoredSessionId,
                                ),
                        ),
                    )
                if (!emitted && HermesLog.isDebug) {
                    HermesLog.w(TAG, "socket message dropped due to buffer overflow")
                }
            }
        }

        override fun onClosing(
            socket: WsSocket,
            code: Int,
            reason: String,
        ) {
            HermesLog.d(TAG, "socket closing: $code")
            socket.close(code, reason)
            if (socket !== HermesWsClient.webSocket) {
                HermesLog.d(TAG, "Ignoring stale socket onClosing callback")
            }
        }

        override fun onClosed(
            socket: WsSocket,
            code: Int,
            reason: String,
        ) {
            if (!detachTerminalSocket(socket, generation)) {
                HermesLog.d(TAG, "Ignoring stale socket onClosed callback")
                return
            }
            HermesLog.i(TAG, "socket closed: $code")
            if (code == 4001 || code == 4401 ||
                reason.contains("unauthorized", ignoreCase = true) ||
                reason.startsWith("auth:", ignoreCase = true)
            ) {
                handleAuthenticationRejected(generation)
            } else {
                synchronized(connectionLock) {
                    if (generation != connectionGeneration.get()) return
                    _connectionStatus.value = ConnectionStatus.RECONNECTING
                    scheduleReconnect(generation)
                }
            }
        }

        override fun onFailure(
            socket: WsSocket,
            cause: Throwable,
            statusCode: Int?,
        ) {
            if (!detachTerminalSocket(socket, generation)) {
                HermesLog.d(TAG, "Ignoring stale socket onFailure callback")
                return
            }
            HermesLog.e(TAG, "socket failure (${cause::class.simpleName})")
            val code = statusCode ?: 0
            if (code == 401 || cause.message?.contains(
                    "401",
                ) == true || cause.message?.contains("unauthorized", ignoreCase = true) == true
            ) {
                handleAuthenticationRejected(generation)
            } else {
                synchronized(connectionLock) {
                    if (generation != connectionGeneration.get()) return
                    _connectionStatus.value = ConnectionStatus.RECONNECTING
                    scheduleReconnect(generation)
                }
            }
        }
    }
}
