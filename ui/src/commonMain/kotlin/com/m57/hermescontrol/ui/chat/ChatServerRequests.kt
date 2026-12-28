package com.m57.hermescontrol.ui.chat

// Gateway-initiated requests: approvals, sudo prompts, secrets, and their expiry.
//
// These arrived as one 152-line dispatcher plus five handlers inside ChatViewModel. They are the
// boundary where the *server* asks the *user* for something, which makes them the one place in the
// chat layer where a dropped event means a hung agent rather than a stale pixel.
//
// Split out with the router (Batch 1): a file split, not yet a decomposition. Batch 4 gives the router
// and this file a host interface instead of reaching into the ViewModel.

import com.m57.hermescontrol.data.ws.PrivilegedRequestBinding
import com.m57.hermescontrol.data.ws.ServerRequestBinding
import com.m57.hermescontrol.data.ws.WsEvent
import com.m57.hermescontrol.data.ws.rpc.ApprovalFrame
import com.m57.hermescontrol.data.ws.rpc.ClarifyFrame
import com.m57.hermescontrol.data.ws.rpc.SecretFrame
import com.m57.hermescontrol.data.ws.rpc.ServerFrames
import com.m57.hermescontrol.data.ws.rpc.SudoFrame
import com.m57.hermescontrol.data.ws.rpc.VaultCodeFrame
import com.m57.hermescontrol.data.ws.rpc.VaultSaveLoginFrame
import com.m57.hermescontrol.data.ws.rpc.VaultUnlockFrame
import kotlinx.coroutines.flow.update

internal fun ChatViewModel.handleServerRequest(request: WsEvent.ServerRequest) {
    val frame = request.frame ?: ServerFrames.decode(request.method, request.params) ?: return
    val sessionId = frame.sessionId.takeIf { it.isNotBlank() } ?: return
    val binding =
        privilegedBinding(
            request.id,
            sessionId,
            request.sourceProfileId,
            request.connectionGeneration,
        ) ?: return
    val serverBinding =
        ServerRequestBinding(request.id, sessionId, binding.profileId, binding.connectionGeneration)
    when (frame) {
        is SudoFrame -> {
            uiStateMutable.update { state ->
                if (state.sudoPrompt?.serverRequestBinding == serverBinding) {
                    state
                } else {
                    state.copy(
                        transcript = state.transcript.copy(isAgentTyping = false),
                        overlays =
                            state.overlays.copy(
                                sudoPrompt = SudoPromptUi(binding = binding, serverRequestBinding = serverBinding),
                            ),
                    )
                }
            }
        }
        is SecretFrame -> {
            uiStateMutable.update { state ->
                if (state.secretPrompt?.serverRequestBinding == serverBinding) {
                    state
                } else {
                    state.copy(
                        transcript = state.transcript.copy(isAgentTyping = false),
                        overlays =
                            state.overlays.copy(
                                secretPrompt =
                                    SecretPromptUi(
                                        binding = binding,
                                        envVar = frame.envVar,
                                        prompt = frame.prompt,
                                        serverRequestBinding = serverBinding,
                                    ),
                            ),
                    )
                }
            }
        }
        is VaultUnlockFrame, is VaultSaveLoginFrame, is VaultCodeFrame -> {
            val title =
                when (frame) {
                    is VaultUnlockFrame -> frame.title
                    is VaultSaveLoginFrame -> frame.title
                    is VaultCodeFrame -> frame.title
                    else -> null
                }
            val promptText =
                when (frame) {
                    is VaultUnlockFrame -> frame.prompt
                    is VaultSaveLoginFrame -> frame.prompt
                    is VaultCodeFrame -> frame.prompt
                    else -> null
                }
            val identifier =
                when (frame) {
                    is VaultUnlockFrame -> frame.identifier
                    is VaultSaveLoginFrame -> frame.identifier
                    is VaultCodeFrame -> frame.identifier
                    else -> null
                }
            val origin =
                when (frame) {
                    is VaultUnlockFrame -> frame.origin ?: frame.site
                    is VaultSaveLoginFrame -> frame.origin ?: frame.site
                    is VaultCodeFrame -> frame.origin ?: frame.site
                    else -> null
                }
            uiStateMutable.update { state ->
                val prompt = state.vaultPrompt
                if (prompt?.binding == serverBinding && prompt.method == request.method) {
                    state
                } else {
                    state.copy(
                        transcript = state.transcript.copy(isAgentTyping = false),
                        overlays =
                            state.overlays.copy(
                                vaultPrompt =
                                    VaultPromptUi(
                                        binding = serverBinding,
                                        method = request.method,
                                        title = title,
                                        prompt = promptText,
                                        identifier = identifier,
                                        requestedOrigin = origin,
                                    ),
                            ),
                    )
                }
            }
        }
        is ApprovalFrame -> {
            val duplicate =
                uiStateMutable.value.messages.any {
                    it.approvalInfo?.serverRequestBinding == serverBinding
                }
            if (duplicate) return
            uiStateMutable.update { state ->
                state.copy(
                    transcript =
                        state.transcript.copy(
                            messages =
                                state.messages.filterNot {
                                    val prior = it.approvalInfo?.serverRequestBinding
                                    prior?.requestId == request.id && prior != serverBinding
                                },
                        ),
                )
            }
            handleApprovalRequest(
                WsEvent.ApprovalRequest(
                    command = frame.command,
                    description = frame.description,
                    patternKeys = frame.patternKeys,
                    sessionId = sessionId,
                    requestId = frame.requestId?.takeIf { it.isNotBlank() } ?: request.id,
                    timeoutSeconds = frame.lifetimeSeconds ?: 120.0,
                    sourceProfileId = binding.profileId,
                    connectionGeneration = binding.connectionGeneration,
                    serverRequestId = request.id,
                ),
            )
        }
        is ClarifyFrame -> {
            val locked =
                frame.answers.orEmpty().mapNotNull { (id, answer) ->
                    if (answer != null) id to answer else null
                }.toMap()
            val questions =
                frame.questions.mapIndexedNotNull { index, question ->
                    val text = question.question ?: return@mapIndexedNotNull null
                    WsEvent.ClarifyQuestion(
                        qid = question.qid ?: "q$index",
                        question = text,
                        choices = question.choices.orEmpty(),
                        multiSelect = question.multiSelect,
                    )
                }
            val first = questions.firstOrNull()
            val current = uiStateMutable.value.clarifyRequest
            if (current?.serverRequestBinding == serverBinding) {
                if (!request.replayed || current.questions.isNotEmpty()) return
            }
            handleWsEvent(
                WsEvent.ClarifyRequest(
                    text = first?.question ?: frame.question ?: frame.text,
                    options = first?.choices ?: frame.choices ?: frame.options,
                    clarifyId = frame.requestId ?: request.id,
                    sessionId = sessionId,
                    questionId = first?.qid ?: frame.questionId,
                    multiSelect = first?.multiSelect ?: frame.multiSelect,
                    questions = questions,
                    sourceProfileId = binding.profileId,
                    connectionGeneration = binding.connectionGeneration,
                    serverRequestId = request.id,
                    lockedAnswers = locked,
                    owner = frame.owner,
                ),
            )
        }
    }
}

internal fun ChatViewModel.handleServerRequestCancelled(event: WsEvent.ServerRequestCancelled) {
    if (event.sourceProfileId != selectedGatewayId() || event.connectionGeneration == null) return
    when (event.method) {
        "approval" ->
            uiStateMutable.update { state ->
                state.copy(
                    transcript =
                        state.transcript.copy(
                            messages =
                                state.messages.map { message ->
                                    val binding = message.approvalInfo?.serverRequestBinding
                                    if (binding?.requestId == event.id &&
                                        binding.runtimeSessionId == event.sessionId &&
                                        binding.profileId == event.sourceProfileId &&
                                        binding.connectionGeneration == event.connectionGeneration
                                    ) {
                                        message.copy(
                                            approvalInfo = null,
                                        )
                                    } else {
                                        message
                                    }
                                },
                        ),
                )
            }
        "clarify" ->
            uiStateMutable.update { state ->
                state.copy(
                    overlays =
                        OverlaysReducer.reduce(
                            state.overlays,
                            OverlaysIntent.ClarifyCancelled(
                                requestId = event.id,
                                sessionId = event.sessionId,
                                sourceProfileId = event.sourceProfileId,
                                connectionGeneration = event.connectionGeneration,
                            ),
                        ),
                )
            }
        "vault.code", "vault.unlock_prompt", "vault.save_login" ->
            uiStateMutable.update { state ->
                val prompt = state.vaultPrompt
                if (prompt?.method == event.method && serverCancellationMatches(prompt.binding, event)) {
                    state.copy(
                        overlays = state.overlays.copy(vaultPrompt = null),
                    )
                } else {
                    state
                }
            }
        "sudo" ->
            uiStateMutable.update { state ->
                if (serverCancellationMatches(state.sudoPrompt?.serverRequestBinding, event)) {
                    state.copy(
                        overlays = state.overlays.copy(sudoPrompt = null),
                    )
                } else {
                    state
                }
            }
        "secret" ->
            uiStateMutable.update { state ->
                if (serverCancellationMatches(state.secretPrompt?.serverRequestBinding, event)) {
                    state.copy(
                        overlays = state.overlays.copy(secretPrompt = null),
                    )
                } else {
                    state
                }
            }
    }
}

internal fun ChatViewModel.clearPrivilegedControls() {
    approvalExpiry.cancelAll()
    uiStateMutable.update { state ->
        state.copy(
            transcript =
                state.transcript.copy(
                    messages =
                        state.messages.map {
                                message ->
                            message.copy(approvalInfo = null)
                        },
                ),
            overlays = state.overlays.copy(sudoPrompt = null, secretPrompt = null, vaultPrompt = null),
        )
    }
}

internal fun ChatViewModel.handleApprovalRequest(event: WsEvent.ApprovalRequest) {
    val binding =
        privilegedBinding(
            requestId = event.requestId,
            eventSessionId = event.sessionId,
            profileId = event.sourceProfileId,
            generation = event.connectionGeneration,
        ) ?: return
    val description = event.description ?: event.command ?: "Unknown command"
    val content = "**Approval Required**\n$description"
    val msg =
        ChatMessage(
            role = MessageRole.SYSTEM,
            content = content,
            approvalInfo =
                ApprovalInfo(
                    command = event.command,
                    description = event.description,
                    patternKeys = event.patternKeys,
                    privilegedBinding = binding,
                    serverRequestBinding =
                        event.serverRequestId?.let {
                            ServerRequestBinding(
                                it,
                                binding.runtimeSessionId,
                                binding.profileId,
                                binding.connectionGeneration,
                            )
                        },
                    promptGeneration = event.promptGeneration,
                ),
        )
    uiStateMutable.update { state ->
        state.copy(
            transcript = state.transcript.copy(messages = state.messages + msg, isAgentTyping = false),
        )
    }
    // A canonical prompt without a deadline expires only when the gateway says so (approval.settled).
    event.timeoutSeconds?.let { timeoutSeconds -> scheduleApprovalExpiry(msg.id, binding, timeoutSeconds) }
}

/** A canonical prompt left the gateway's pending table; withdraw its card so it cannot be answered. */
internal fun ChatViewModel.handleApprovalSettled(event: WsEvent.ApprovalSettled) {
    if (event.sourceProfileId != selectedGatewayId() || event.connectionGeneration == null) return
    approvalExpiry.cancelWhere { binding -> binding.requestId == event.promptId }
    uiStateMutable.update { state ->
        state.copy(
            transcript =
                state.transcript.copy(
                    messages =
                        state.messages.map { message ->
                            val info = message.approvalInfo
                            val serverOwned = info?.serverRequestBinding != null
                            if (!serverOwned &&
                                info?.promptGeneration != null &&
                                info.privilegedBinding.requestId == event.promptId
                            ) {
                                message.copy(approvalInfo = null)
                            } else {
                                message
                            }
                        },
                ),
        )
    }
}

internal fun ChatViewModel.handleSudoRequest(event: WsEvent.SudoRequest) {
    val binding =
        privilegedBinding(
            requestId = event.requestId,
            eventSessionId = event.sessionId,
            profileId = event.sourceProfileId,
            generation = event.connectionGeneration,
        ) ?: return
    uiStateMutable.update {
        it.copy(
            transcript = it.transcript.copy(isAgentTyping = false),
            overlays = it.overlays.copy(sudoPrompt = SudoPromptUi(binding)),
        )
    }
}

internal fun ChatViewModel.handleSecretRequest(event: WsEvent.SecretRequest) {
    val binding =
        privilegedBinding(
            requestId = event.requestId,
            eventSessionId = event.sessionId,
            profileId = event.sourceProfileId,
            generation = event.connectionGeneration,
        ) ?: return
    uiStateMutable.update {
        it.copy(
            transcript = it.transcript.copy(isAgentTyping = false),
            overlays = it.overlays.copy(secretPrompt = SecretPromptUi(binding, event.envVar, event.prompt)),
        )
    }
}

internal fun ChatViewModel.expiryMatches(
    binding: PrivilegedRequestBinding,
    requestId: String,
    sessionId: String?,
    profileId: String?,
    generation: Int?,
): Boolean =
    requestId == binding.requestId &&
        profileId == binding.profileId &&
        generation == binding.connectionGeneration &&
        !sessionId.isNullOrBlank() &&
        sessionId == binding.runtimeSessionId
