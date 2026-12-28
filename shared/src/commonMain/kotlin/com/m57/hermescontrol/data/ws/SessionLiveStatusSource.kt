package com.m57.hermescontrol.data.ws

import com.m57.hermescontrol.data.model.ActiveSessionsResponse
import com.m57.hermescontrol.data.model.LiveSessionSnapshot
import com.m57.hermescontrol.data.model.SessionLiveStatus
import com.m57.hermescontrol.data.remote.HermesJson
import com.m57.hermescontrol.data.ws.rpc.RpcEndpoint
import com.m57.hermescontrol.data.ws.rpc.SessionActiveListParams
import com.m57.hermescontrol.data.ws.rpc.WsContracts
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.serializer

/**
 * Interface for polling and observing live session statuses.
 */
interface SessionLiveStatusSource {
    suspend fun fetchActiveSessionsSnapshot(connection: SessionLiveConnection): LiveSessionSnapshot?

    val sourcedEvents: Flow<SourcedSessionLiveEvent>
    val connectionStatus: StateFlow<ConnectionStatus>
    val selectedProfileIds: Flow<String>

    fun currentConnection(profileId: String): SessionLiveConnection?
}

data class SessionLiveConnection(
    val profileId: String,
    val generation: Int,
)

data class SourcedSessionLiveEvent(
    val event: WsEvent,
    val profileId: String?,
    val connectionGeneration: Int,
)

/**
 * Decodes a `session.active_list` JSON result into a [LiveSessionSnapshot].
 *
 * The number-boundary seam lives before this decoder: the bound RPC request normalizes the
 * bridge result with [com.m57.hermescontrol.data.ws.rpc.RpcEndpoint.decodeResult], so this
 * decoder only ever sees a JSON element and never re-repairs untyped map shapes.
 */
object SessionLiveStatusDecoder {
    fun decodeSnapshot(rawResult: JsonElement?): LiveSessionSnapshot? {
        if (rawResult == null || rawResult is JsonNull) return null
        val response =
            try {
                decodeResponse(rawResult)
            } catch (_: Exception) {
                return null
            } ?: return null

        val statusByStoredId = mutableMapOf<String, SessionLiveStatus>()
        val storedIdByRuntimeId = mutableMapOf<String, String>()

        for (item in response.sessions) {
            val runtimeId = item.id?.trim()
            val storedId = item.sessionKey?.trim()
            if (runtimeId.isNullOrEmpty() || storedId.isNullOrEmpty()) {
                continue
            }
            storedIdByRuntimeId[runtimeId] = storedId
            when (item.status?.trim()?.lowercase()) {
                "working" -> {
                    statusByStoredId[storedId] = SessionLiveStatus.WORKING
                }

                "waiting" -> {
                    statusByStoredId[storedId] = SessionLiveStatus.WAITING
                }

                else -> {
                    // idle, starting, unknown -> no live indicator
                }
            }
        }

        return LiveSessionSnapshot(
            statusByStoredId = statusByStoredId,
            storedIdByRuntimeId = storedIdByRuntimeId,
        )
    }

    private fun decodeResponse(element: JsonElement): ActiveSessionsResponse? {
        if (element !is JsonObject || !element.containsKey("sessions")) {
            return null
        }
        return HermesJson.wire.decodeFromJsonElement(serializer<ActiveSessionsResponse>(), element)
    }
}

/**
 * Production implementation of [SessionLiveStatusSource] backed by [HermesWsClient].
 */
class HermesSessionLiveStatusSource(
    private val boundRpcRequest:
        suspend (
            connection: SessionLiveConnection,
            endpoint: RpcEndpoint<SessionActiveListParams, JsonElement>,
            params: SessionActiveListParams,
        ) -> JsonElement? =
        { connection, endpoint, params ->
            val binding =
                HermesWsClient.connectionBinding(connection.profileId)
                    ?.takeIf { it.generation == connection.generation }
                    ?: throw HermesWsClient.HermesRpcException("WebSocket binding changed — request cancelled")
            val raw =
                HermesWsClient.requestForProfileConnectionAwaited(
                    binding,
                    endpoint.method,
                    endpoint.encodeParams(params),
                )
            endpoint.decodeResult(raw)
        },
    sourcedEventsProvider: () -> Flow<SourcedSessionLiveEvent> = {
        HermesWsClient.sourcedEvents.map { sourced ->
            SourcedSessionLiveEvent(sourced.event, sourced.profileId, sourced.connectionGeneration)
        }
    },
    connectionStatusProvider: () -> StateFlow<ConnectionStatus> = { HermesWsClient.connectionStatus },
    selectedProfileIdsProvider: () -> Flow<String>,
    private val selectedProfileIdProvider: () -> String?,
    private val currentConnectionProvider: (String) -> SessionLiveConnection? = { profileId ->
        HermesWsClient.connectionBinding(profileId)?.let { SessionLiveConnection(it.profileId, it.generation) }
    },
    private val isConnectionCurrent: (SessionLiveConnection) -> Boolean = { connection ->
        selectedProfileIdProvider() == connection.profileId &&
            HermesWsClient.connectionBinding(connection.profileId)?.generation == connection.generation
    },
) : SessionLiveStatusSource {
    override val sourcedEvents: Flow<SourcedSessionLiveEvent> by lazy { sourcedEventsProvider() }
    override val connectionStatus: StateFlow<ConnectionStatus> by lazy { connectionStatusProvider() }
    override val selectedProfileIds: Flow<String> by lazy { selectedProfileIdsProvider() }

    override fun currentConnection(profileId: String): SessionLiveConnection? = currentConnectionProvider(profileId)

    override suspend fun fetchActiveSessionsSnapshot(connection: SessionLiveConnection): LiveSessionSnapshot? =
        try {
            if (!isConnectionCurrent(connection)) return null
            val raw = boundRpcRequest(connection, WsContracts.sessionActiveList, SessionActiveListParams())
            if (!isConnectionCurrent(connection)) null else SessionLiveStatusDecoder.decodeSnapshot(raw)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
}
