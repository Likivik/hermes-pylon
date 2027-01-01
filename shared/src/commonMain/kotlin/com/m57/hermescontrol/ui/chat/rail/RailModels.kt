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

/** Order of the project groups (explicit projects always before ungrouped). */
enum class RailGroupOrder(
    val wire: String,
) {
    RECENT("recent"),
    NAME("name"),
    ;

    companion object {
        fun fromWire(raw: String?): RailGroupOrder? = entries.firstOrNull { it.wire == raw }
    }
}

/** Order of sessions inside a group; pinned sessions always lead their block. */
enum class RailSessionOrder(
    val wire: String,
) {
    RECENT_ACTIVITY("recent_activity"),
    CREATED("created"),
    NAME("name"),
    ;

    companion object {
        fun fromWire(raw: String?): RailSessionOrder? = entries.firstOrNull { it.wire == raw }
    }
}

/** Filter sentinel for the server's no-project node; also the "Ungrouped" menu option. */
const val UNGROUPED_PROJECT_ID: String = "__ungrouped__"

/** Room to keep the rail stable while a page is being fetched; unknown is always "fresh". */
const val RAIL_OLD_AFTER_SECONDS: Long = 7L * 24L * 60L * 60L

/**
 * Everything the rail menu can change. Sort/filter state is persisted per profile by the app
 * layer; the model builder only reads it.
 */
data class RailPreferences(
    val groupOrder: RailGroupOrder = RailGroupOrder.RECENT,
    val sessionOrder: RailSessionOrder = RailSessionOrder.RECENT_ACTIVITY,
    val pinnedOnly: Boolean = false,
    val source: String? = null,
    /** Null means all groups; otherwise option ids, with [UNGROUPED_PROJECT_ID] for ungrouped. */
    val selectedProjects: Set<String>? = null,
) {
    val hasActiveFilters: Boolean get() = pinnedOnly || source != null || selectedProjects != null

    /**
     * Multi-select toggle for one project option. An empty selection would hide every group, so
     * the last option toggled off normalizes back to "all" instead of silently blanking the rail.
     */
    fun withProjectToggled(
        optionId: String,
        allOptionIds: Set<String>,
    ): RailPreferences {
        val current = selectedProjects ?: allOptionIds
        val next = if (optionId in current) current - optionId else current + optionId
        val normalized = if (next.isEmpty() || next == allOptionIds) null else next
        return copy(selectedProjects = normalized)
    }
}

/** A group in the project filter menu. */
data class RailProjectOption(
    val id: String,
    val label: String,
    val ungrouped: Boolean = false,
)

/** Rows plus the option lists the rail controls need to render checked state. */
data class RailRows(
    val rows: List<ProjectRailRow>,
    val projects: List<RailProjectOption>,
    val sources: List<String>,
)

/** A one-shot request to reveal a session after navigation from outside the rail. */
data class RailRevealRequest(
    val sessionId: String,
    val sequence: Long,
)

/**
 * Single immutable snapshot of everything the rail renders. The ViewModel
 * exposes one StateFlow of this; the rail stays stateless and previewable.
 */
data class RailUiModel(
    val rows: List<ProjectRailRow> = emptyList(),
    val currentSessionId: String? = null,
    val revealRequest: RailRevealRequest? = null,
    val railMeta: Map<String, RailMeta> = emptyMap(),
    val status: RailLoadStatus = RailLoadStatus.Loading,
    val preferences: RailPreferences = RailPreferences(),
    val projects: List<RailProjectOption> = emptyList(),
    val sources: List<String> = emptyList(),
)

/** Sealed rail events — one callback, scales without signature churn. */
sealed interface RailEvent {
    data class Switch(val sessionId: String) : RailEvent

    data class TogglePin(val sessionId: String) : RailEvent

    data class Delete(val sessionId: String) : RailEvent

    data class Edit(val sessionId: String) : RailEvent

    data class ToggleProject(val projectId: String) : RailEvent

    /** Expand/collapse the folded old·N section inside one group. */
    data class ToggleOld(val projectId: String) : RailEvent

    data class LoadMore(val projectId: String, val cursor: String) : RailEvent

    data object ExpandAll : RailEvent

    data object CollapseAll : RailEvent

    data class SetGroupOrder(val order: RailGroupOrder) : RailEvent

    data class SetSessionOrder(val order: RailSessionOrder) : RailEvent

    data class SetPinnedOnly(val pinnedOnly: Boolean) : RailEvent

    data class SetSource(val source: String?) : RailEvent

    data class SetProjectFilter(val selectedProjects: Set<String>?) : RailEvent

    /** The rail is empty because the last refresh failed — retry it. */
    data object Retry : RailEvent

    /** The rail is empty because the session expired — go to sign-in. */
    data object SignIn : RailEvent
}
