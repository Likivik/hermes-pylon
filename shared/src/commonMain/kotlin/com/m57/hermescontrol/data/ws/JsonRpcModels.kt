package com.m57.hermescontrol.data.ws

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

/**
 * Outgoing JSON-RPC 2.0 request sent over the WebSocket.
 */
@Serializable
data class JsonRpcRequest(
    val jsonrpc: String = "2.0",
    val id: String,
    val method: String,
    val params: Map<String, JsonElement> = emptyMap(),
)

/**
 * Incoming JSON-RPC 2.0 response, server-to-client request, or notification.
 * Frames carrying both [id] and [method] are classified as server requests by
 * [EventParser], never as responses to a client RPC.
 */
@Serializable
data class JsonRpcResponse(
    val jsonrpc: String? = null,
    val id: String? = null,
    val result: JsonElement? = null,
    val error: JsonRpcError? = null,
    val method: String? = null,
    val params: JsonObject? = null,
)

@Serializable
data class JsonRpcError(
    val code: Int,
    val message: String,
    val data: JsonElement? = null,
)

fun Any?.toJsonElement(): JsonElement =
    when (this) {
        null -> JsonNull
        is JsonElement -> this
        is Boolean -> JsonPrimitive(this)
        is Number -> JsonPrimitive(this)
        is String -> JsonPrimitive(this)
        is Map<*, *> -> JsonObject(this.map { it.key.toString() to it.value.toJsonElement() }.toMap())
        is List<*> -> JsonArray(this.map { it.toJsonElement() })
        else -> JsonPrimitive(this.toString())
    }

/**
 * Convert an already-decoded value back into a [JsonElement] for typed decoding.
 *
 * [toAny] turns every whole number into a Double; JSON integer fields decode from `8`, not `8.0`,
 * so integral floating values are normalized back to Long here.
 */
fun Any?.toContractElement(): JsonElement =
    when (this) {
        null -> JsonNull
        is JsonElement -> this
        is Boolean -> JsonPrimitive(this)
        is Number -> {
            val double = toDouble()
            if (
                (this is Double || this is Float) &&
                double.isFinite() &&
                double % 1.0 == 0.0 &&
                double >= Long.MIN_VALUE &&
                double <= Long.MAX_VALUE
            ) {
                JsonPrimitive(double.toLong())
            } else {
                JsonPrimitive(this)
            }
        }
        is String -> JsonPrimitive(this)
        is Map<*, *> ->
            JsonObject(
                entries.associate {
                        entry ->
                    entry.key.toString() to entry.value.toContractElement()
                },
            )
        is List<*> -> JsonArray(map { it.toContractElement() })
        else -> JsonPrimitive(this.toString())
    }

fun JsonElement.toAny(): Any? =
    when (this) {
        is JsonNull -> {
            null
        }

        is JsonPrimitive -> {
            if (isString) {
                content
            } else {
                booleanOrNull ?: doubleOrNull ?: longOrNull ?: content
            }
        }

        is JsonObject -> {
            mapValues { it.value.toAny() }
        }

        is JsonArray -> {
            map { it.toAny() }
        }
    }
