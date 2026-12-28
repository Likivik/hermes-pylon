package com.m57.hermescontrol.data.remote

import com.m57.hermescontrol.data.remote.generated.GeneratedHttpRouteDescriptors
import com.m57.hermescontrol.data.remote.generated.IssueSocketTicketApiWebappSocketTicketPostRequest
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

/** One-use Webapp ticket that opens only the named plugin's WebSocket namespace. */
data class PluginSocketTicket(
    val ticket: String,
    val ttlSeconds: Int? = null,
    val plugin: String,
)

internal class PluginSocketTicketDomain(
    private val executor: HttpExecutor,
) {
    suspend fun mint(
        pluginId: String,
        profile: String? = null,
    ): GatewayResponse<PluginSocketTicket> {
        val validPluginId = PluginApiPath.requirePluginId(pluginId)
        val request =
            IssueSocketTicketApiWebappSocketTicketPostRequest(
                socket = "plugin",
                profile = profile?.takeIf { it.isNotBlank() },
                plugin = validPluginId,
            )
        return executor.execute(
            GeneratedHttpRouteDescriptors.issueSocketTicketApiWebappSocketTicketPost,
            request,
        ).mapBody { body -> body.toPluginSocketTicket(validPluginId) }
    }

    private fun JsonElement.toPluginSocketTicket(expectedPlugin: String): PluginSocketTicket {
        val obj = this as? JsonObject ?: throw SerializationException("socket-ticket response is not an object")
        val ticket =
            obj["ticket"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                ?: throw SerializationException("socket-ticket response is missing ticket")
        val plugin =
            obj["plugin"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                ?: throw SerializationException("socket-ticket response is missing plugin scope")
        if (plugin != expectedPlugin) {
            throw SerializationException("socket-ticket response is scoped to another plugin")
        }
        return PluginSocketTicket(
            ticket = ticket,
            ttlSeconds = obj["ttl_seconds"]?.jsonPrimitive?.intOrNull,
            plugin = plugin,
        )
    }
}
