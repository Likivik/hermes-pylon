package com.m57.hermescontrol.ui.chat.rail

import com.m57.hermescontrol.ui.chat.RailMeta

/**
 * Whether the rail has rows, and when it does not, **why**.
 *
 * A rail with zero rows used to render nothing at all, so "no sessions" and
 * "the request failed" looked identical — the rail simply vanished. Every
 * caller now gets the reason, and the rail renders it.
 */
sealed interface RailLoadStatus {
    /** First load, nothing decided yet. */
    data object Loading : RailLoadStatus

    /** Loaded successfully and there is at least one row. */
    data object Ready : RailLoadStatus

    /** Loaded successfully; the server genuinely returned no sessions. */
    data object Empty : RailLoadStatus

    /**
     * The last attempt failed. [reason] is short and user-facing ("offline",
     * "HTTP 401"); [needsSignIn] asks for a sign-in affordance instead of a
     * plain retry.
     */
    data class Unavailable(
        val reason: String,
        val needsSignIn: Boolean = false,
    ) : RailLoadStatus
}

/**
 * Single immutable snapshot of everything the rail renders. The ViewModel
 * exposes one StateFlow of this; the rail stays stateless and previewable.
 */
data class RailUiModel(
    val rows: List<ProjectRailRow> = emptyList(),
    val currentSessionId: String? = null,
    val railMeta: Map<String, RailMeta> = emptyMap(),
    val status: RailLoadStatus = RailLoadStatus.Loading,
)

/** Sealed rail events — one callback, scales without signature churn. */
sealed interface RailEvent {
    data class Switch(val sessionId: String) : RailEvent

    data class TogglePin(val sessionId: String) : RailEvent

    data class Delete(val sessionId: String) : RailEvent

    data class Edit(val sessionId: String) : RailEvent

    data class ToggleProject(val projectId: String) : RailEvent

    data class LoadMore(val projectId: String, val cursor: String) : RailEvent

    /** The rail is empty because the last refresh failed — retry it. */
    data object Retry : RailEvent

    /** The rail is empty because the session expired — go to sign-in. */
    data object SignIn : RailEvent
}
