package com.m57.hermescontrol.ui.plugins

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.m57.hermescontrol.NavigationController
import com.m57.hermescontrol.PluginPageDestination
import com.m57.hermescontrol.data.local.PreferencesStore
import com.m57.hermescontrol.data.local.rememberPreferencesStore
import com.m57.hermescontrol.data.remote.PluginPromptSpec
import com.m57.hermescontrol.data.remote.WardenPromptClient
import com.m57.hermescontrol.data.security.secureRandomBytes
import com.m57.hermescontrol.ui.common.PylonDialog

@Composable
fun WardenPromptHost() {
    val prefs = rememberPreferencesStore()
    val surfaceId = remember(prefs) { stableWardenSurfaceId(prefs) }
    val viewModel: WardenPromptViewModel = viewModel { WardenPromptViewModel(surfaceId = surfaceId) }
    val state by viewModel.uiState.collectAsState()
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner, viewModel) {
        val observer =
            LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_START -> viewModel.start()
                    Lifecycle.Event.ON_STOP -> viewModel.stop()
                    else -> Unit
                }
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            viewModel.start()
        }
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.stop()
        }
    }

    LaunchedEffect(state.openWardenPage) {
        if (state.openWardenPage) {
            viewModel.consumeOpenWardenPage()
            NavigationController.navigateTo(PluginPageDestination(WardenPromptClient.PLUGIN_ID, "main"))
        }
    }

    state.prompt?.let { prompt ->
        WardenPromptDialog(
            prompt = prompt,
            submitting = state.submitting,
            errorMessage = state.errorMessage,
            onSubmit = viewModel::answer,
            onCancel = viewModel::cancel,
            onDismiss = {},
        )
    }
}

@Composable
fun WardenPromptDialog(
    prompt: PluginPromptSpec,
    submitting: Boolean,
    errorMessage: String?,
    onSubmit: (Map<String, String>) -> Unit,
    onCancel: () -> Unit,
    onDismiss: () -> Unit,
) {
    val initialValues =
        remember(prompt.id, prompt.attempts) {
            buildMap {
                putAll(prompt.initialValues)
                prompt.fields.forEach { field ->
                    field.initialValue?.let { put(field.key, it) }
                }
            }
        }
    var values by remember(prompt.id, prompt.attempts) { mutableStateOf(initialValues) }

    val title =
        prompt.title ?: when (prompt.kind) {
            "unlock" -> "Unlock Bitwarden"
            "login" -> "Log in to Bitwarden"
            "secret" -> "Type a secret"
            "confirm" -> "Confirm"
            else -> "Hermes Warden"
        }
    val confirmLabel =
        when (prompt.kind) {
            "unlock" -> "Unlock"
            "login" -> if (prompt.need == null) "Log in" else "Continue"
            "confirm" -> "Confirm"
            else -> "Send"
        }
    val complete =
        prompt.kind == "confirm" ||
            prompt.fields.all { field -> values[field.key]?.isNotBlank() == true }
    val shownError = errorMessage ?: prompt.errorMessage

    PylonDialog(
        modifier = Modifier.windowInsetsPadding(WindowInsets.ime),
        onDismissRequest = { if (!submitting) onDismiss() },
        title = title,
        confirmLabel = confirmLabel,
        onConfirm = {
            if (prompt.kind == "confirm") {
                onSubmit(mapOf("confirmed" to "true"))
            } else {
                onSubmit(values)
            }
        },
        confirmEnabled = complete,
        busy = submitting,
        destructive = prompt.kind == "confirm" && prompt.danger,
        dismissLabel = "Cancel",
        dismissEnabled = !submitting,
        onDismiss = { if (!submitting) onCancel() },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            prompt.message?.takeIf { it.isNotBlank() }?.let { Text(it) }
            prompt.reason?.takeIf { it.isNotBlank() }?.let {
                Text(it, style = MaterialTheme.typography.bodySmall)
            }
            prompt.fields.forEach { field ->
                OutlinedTextField(
                    value = values[field.key].orEmpty(),
                    onValueChange = { value -> values = values + (field.key to value) },
                    label = { Text(field.label) },
                    modifier = Modifier.fillMaxWidth().testTag("warden_prompt_${field.key}"),
                    singleLine = true,
                    enabled = !submitting,
                    visualTransformation =
                        if (field.masked) {
                            PasswordVisualTransformation()
                        } else {
                            VisualTransformation.None
                        },
                    keyboardOptions =
                        KeyboardOptions(
                            autoCorrectEnabled = false,
                            keyboardType =
                                when {
                                    field.numeric -> KeyboardType.Number
                                    field.masked -> KeyboardType.Password
                                    else -> KeyboardType.Text
                                },
                        ),
                )
            }
            if (prompt.kind == "secret") {
                Text(
                    text = "The agent will not see this value. Never type your master password here.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (!shownError.isNullOrBlank()) {
                Text(
                    text = shownError,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testTag("warden_prompt_error"),
                )
            }
        }
    }
}

private fun stableWardenSurfaceId(prefs: PreferencesStore): String {
    prefs.getString(WARDEN_SURFACE_KEY)?.takeIf { id ->
        id.startsWith("desktop-pylon-") && id.length <= 64
    }?.let { return it }
    val suffix = secureRandomBytes(8).joinToString("") { byte -> (byte.toInt() and 0xFF).toString(16).padStart(2, '0') }
    val created = "desktop-pylon-$suffix"
    prefs.putString(WARDEN_SURFACE_KEY, created)
    return created
}

private const val WARDEN_SURFACE_KEY = "plugins.warden.surface_id"
