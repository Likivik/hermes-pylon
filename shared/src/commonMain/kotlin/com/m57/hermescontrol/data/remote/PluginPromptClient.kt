package com.m57.hermescontrol.data.remote

/** One input rendered by a masked plugin prompt dialog. */
data class PluginPromptField(
    val key: String,
    val label: String,
    val masked: Boolean = true,
    val numeric: Boolean = false,
    val initialValue: String? = null,
)

/** A plugin-owned prompt, already sanitized into UI data. No secret value lives here. */
data class PluginPromptSpec(
    val id: String,
    val kind: String,
    val title: String? = null,
    val message: String? = null,
    val label: String? = null,
    val reason: String? = null,
    val danger: Boolean = false,
    val need: String? = null,
    val attempts: Int = 0,
    val errorMessage: String? = null,
    val fields: List<PluginPromptField> = emptyList(),
    val initialValues: Map<String, String> = emptyMap(),
) {
    val background: Boolean
        get() = kind == "unlock" || kind == "login"
}

sealed interface PluginPromptPending {
    data class Prompt(val prompt: PluginPromptSpec) : PluginPromptPending

    data object None : PluginPromptPending

    data class Unsupported(val promptId: String?) : PluginPromptPending

    data class Failure(val message: String, val sessionExpired: Boolean = false) : PluginPromptPending
}

sealed interface PluginPromptSubmitResult {
    data object Done : PluginPromptSubmitResult

    data object Working : PluginPromptSubmitResult

    data class Retry(val message: String) : PluginPromptSubmitResult

    data object Gone : PluginPromptSubmitResult

    data class Failure(val message: String, val sessionExpired: Boolean = false) : PluginPromptSubmitResult
}

/**
 * Common contract for plugin prompt observation/ack/answer/cancel.
 *
 * The built-in gateway server-request prompt path stays separate; a plugin prompt client
 * only knows its own plugin's REST routes.
 */
interface PluginPromptClient {
    val pluginId: String

    suspend fun pending(): PluginPromptPending

    suspend fun ack(promptId: String): Boolean

    suspend fun answer(
        prompt: PluginPromptSpec,
        values: Map<String, String>,
    ): PluginPromptSubmitResult

    suspend fun cancel(prompt: PluginPromptSpec): PluginPromptSubmitResult
}
