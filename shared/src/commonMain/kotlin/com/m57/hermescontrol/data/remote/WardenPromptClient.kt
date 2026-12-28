package com.m57.hermescontrol.data.remote

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

/**
 * Native prompt adapter for Hermes Warden 0.1.8.
 *
 * Only the verified Warden pending/ack/answer routes are known here. Secret-bearing calls are
 * marked so the transport refuses remote plain HTTP and never logs bodies. Ticket/reveal stays
 * inside the hosted Warden page; this adapter never claims tickets.
 */
class WardenPromptClient(
    private val api: PluginApi,
    private val surfaceId: String,
) : PluginPromptClient {
    override val pluginId: String = PLUGIN_ID

    init {
        require(surfaceId.startsWith("desktop") && surfaceId.length <= 64) {
            "Warden surface id must start with desktop and stay within 64 characters"
        }
    }

    override suspend fun pending(): PluginPromptPending {
        val response = api.get("pending", query = mapOf("surface" to surfaceId))
        if (!response.isSuccessful) {
            if (response.code == 401 || response.code == 403) {
                return PluginPromptPending.Failure("Session expired", sessionExpired = true)
            }
            return PluginPromptPending.Failure("Could not check Warden prompts")
        }
        val root =
            response.body() as? JsonObject
                ?: return PluginPromptPending.Failure("Malformed Warden pending response")
        if (root.bool("ok") == false) {
            return PluginPromptPending.Failure(root.string("error") ?: "Warden is unavailable")
        }
        val prompts =
            root["prompts"] as? JsonArray
                ?: return PluginPromptPending.Failure("Malformed Warden pending response")
        if (prompts.isEmpty()) return PluginPromptPending.None
        val first =
            prompts.firstOrNull() as? JsonObject
                ?: return PluginPromptPending.Unsupported(null)
        val id =
            first.string("id")?.takeIf { it.isNotBlank() }
                ?: return PluginPromptPending.Unsupported(null)
        val kind = first.string("kind") ?: return PluginPromptPending.Unsupported(id)
        val spec = parsePrompt(id, kind, first) ?: return PluginPromptPending.Unsupported(id)
        return PluginPromptPending.Prompt(spec)
    }

    override suspend fun ack(promptId: String): Boolean {
        val response =
            api.post(
                "prompts",
                promptId,
                "ack",
                body = buildJsonObject { put("surface", surfaceId) },
            )
        val root = response.body() as? JsonObject
        return response.isSuccessful && root?.bool("ok") == true
    }

    override suspend fun answer(
        prompt: PluginPromptSpec,
        values: Map<String, String>,
    ): PluginPromptSubmitResult {
        val answerValues =
            if (prompt.kind == "confirm") {
                buildJsonObject { put("confirmed", values["confirmed"] != "false") }
            } else {
                buildJsonObject {
                    values.forEach { (key, value) ->
                        if (key.isNotBlank()) put(key, value)
                    }
                }
            }
        val body =
            buildJsonObject {
                put("values", answerValues)
                put("surface", surfaceId)
                if (prompt.background) put("background", true)
            }
        val response =
            api.post(
                "prompts",
                prompt.id,
                "answer",
                body = body,
                secretBearing = true,
            )
        return response.toSubmitResult()
    }

    override suspend fun cancel(prompt: PluginPromptSpec): PluginPromptSubmitResult {
        val body =
            buildJsonObject {
                put("cancel", true)
                put("surface", surfaceId)
            }
        val response =
            api.post(
                "prompts",
                prompt.id,
                "answer",
                body = body,
                secretBearing = true,
            )
        return response.toSubmitResult()
    }

    private fun parsePrompt(
        id: String,
        kind: String,
        raw: JsonObject,
    ): PluginPromptSpec? {
        val title = raw.string("title")?.takeIf { it.isNotBlank() }
        val message = raw.string("message")?.takeIf { it.isNotBlank() }
        val label = raw.string("label")?.takeIf { it.isNotBlank() }
        val reason = raw.string("reason")?.takeIf { it.isNotBlank() }
        val need = raw.string("need")?.takeIf { it.isNotBlank() }
        val attempts = raw.int("attempts") ?: 0
        val errorMessage = raw.string("error")?.takeIf { it.isNotBlank() }
        val email = raw.string("email")?.takeIf { it.isNotBlank() }
        return when (kind) {
            "unlock" ->
                PluginPromptSpec(
                    id = id,
                    kind = kind,
                    title = title,
                    message = message,
                    label = label,
                    reason = reason,
                    need = need,
                    attempts = attempts,
                    errorMessage = errorMessage,
                    fields = listOf(PluginPromptField("password", "Master password")),
                )

            "secret" ->
                PluginPromptSpec(
                    id = id,
                    kind = kind,
                    title = title,
                    message = message,
                    label = label,
                    reason = reason,
                    need = need,
                    attempts = attempts,
                    errorMessage = errorMessage,
                    fields =
                        listOf(
                            PluginPromptField(
                                key = "value",
                                label = label ?: "Value",
                            ),
                        ),
                )

            "confirm" ->
                PluginPromptSpec(
                    id = id,
                    kind = kind,
                    title = title,
                    message = message,
                    label = label,
                    reason = reason,
                    danger = raw.bool("danger") == true,
                    need = need,
                    attempts = attempts,
                    errorMessage = errorMessage,
                )

            "login" -> parseLoginPrompt(id, need, email, title, message, label, reason, attempts, errorMessage)
            else -> null
        }
    }

    private fun parseLoginPrompt(
        id: String,
        need: String?,
        email: String?,
        title: String?,
        message: String?,
        label: String?,
        reason: String?,
        attempts: Int,
        errorMessage: String?,
    ): PluginPromptSpec? {
        if (need != null && need != "two_factor" && need != "new_device") return null
        val base =
            PluginPromptSpec(
                id = id,
                kind = "login",
                title = title,
                message = message,
                label = label,
                reason = reason,
                need = need,
                attempts = attempts,
                errorMessage = errorMessage,
            )
        if (need == "two_factor" || need == "new_device") {
            val codeLabel = if (need == "two_factor") "Two-step login code" else "New device code"
            return base.copy(
                fields = listOf(PluginPromptField("code", codeLabel, numeric = true)),
                initialValues =
                    buildMap {
                        put("method", "0")
                        email?.let { put("email", it) }
                    },
            )
        }
        return base.copy(
            fields =
                listOf(
                    PluginPromptField(
                        key = "email",
                        label = "E-mail",
                        masked = false,
                        initialValue = email,
                    ),
                    PluginPromptField("password", "Master password"),
                    PluginPromptField(
                        key = "method",
                        label = "Two-step method (0 authenticator, 1 e-mail, 3 YubiKey)",
                        masked = false,
                        initialValue = "0",
                    ),
                ),
        )
    }

    private fun GatewayResponse<JsonElement>.toSubmitResult(): PluginPromptSubmitResult {
        if (!isSuccessful) {
            if (code == 401 || code == 403) {
                return PluginPromptSubmitResult.Failure("Session expired", sessionExpired = true)
            }
            val errorObject = parseObjectOrNull(errorBody())
            val errorCode = errorObject?.string("code")
            if (errorCode == "expired" || errorCode == "taken") return PluginPromptSubmitResult.Gone
            if (errorCode == "busy") return PluginPromptSubmitResult.Retry("Warden is still working on the last answer")
            return PluginPromptSubmitResult.Retry(
                errorObject?.string("error")?.takeIf { it.isNotBlank() } ?: "Warden could not accept the answer",
            )
        }
        val root =
            body() as? JsonObject
                ?: return PluginPromptSubmitResult.Failure("Malformed Warden response")
        if (root.bool("ok") == false) {
            val code = root.string("code")
            if (code == "expired" || code == "taken") return PluginPromptSubmitResult.Gone
            return PluginPromptSubmitResult.Retry(
                root.string("error")?.takeIf { it.isNotBlank() } ?: "Warden could not accept the answer",
            )
        }
        if (root.bool("working") == true) return PluginPromptSubmitResult.Working
        return PluginPromptSubmitResult.Done
    }

    private fun parseObjectOrNull(text: String?): JsonObject? {
        if (text.isNullOrBlank()) return null
        return try {
            kotlinx.serialization.json.Json.parseToJsonElement(text) as? JsonObject
        } catch (_: Exception) {
            null
        }
    }

    private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull

    private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull

    companion object {
        const val PLUGIN_ID: String = "hermes-warden"
    }
}
