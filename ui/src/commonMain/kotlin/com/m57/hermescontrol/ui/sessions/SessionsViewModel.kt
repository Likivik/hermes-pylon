package com.m57.hermescontrol.ui.sessions

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.m57.hermescontrol.AppEnvironment
import com.m57.hermescontrol.data.local.PreferencesStore
import com.m57.hermescontrol.data.local.authStore
import com.m57.hermescontrol.data.model.BulkDeleteRequest
import com.m57.hermescontrol.data.model.PruneRequest
import com.m57.hermescontrol.data.model.SessionFence
import com.m57.hermescontrol.data.model.SessionInfo
import com.m57.hermescontrol.data.model.SessionLiveStatus
import com.m57.hermescontrol.data.model.SessionRenameRequest
import com.m57.hermescontrol.data.model.SessionSearchResult
import com.m57.hermescontrol.data.remote.ApiProvider
import com.m57.hermescontrol.data.remote.DefaultApiProvider
import com.m57.hermescontrol.data.remote.GatewayConnection
import com.m57.hermescontrol.data.remote.HermesApi
import com.m57.hermescontrol.data.remote.MutationRefusal
import com.m57.hermescontrol.data.remote.NetworkError
import com.m57.hermescontrol.data.remote.NetworkResult
import com.m57.hermescontrol.data.remote.asMutationRefusal
import com.m57.hermescontrol.data.remote.safeApiCall
import com.m57.hermescontrol.data.remote.source.DefaultSessions
import com.m57.hermescontrol.data.remote.source.Sessions
import com.m57.hermescontrol.data.ws.ConnectionStatus
import com.m57.hermescontrol.data.ws.HermesSessionLiveStatusSource
import com.m57.hermescontrol.data.ws.SessionLiveConnection
import com.m57.hermescontrol.data.ws.SessionLiveStatusSource
import com.m57.hermescontrol.ui.common.ToastHost
import com.m57.hermescontrol.ui.common.UiFailure
import com.m57.hermescontrol.ui.common.safeLaunchLoad
import com.m57.hermescontrol.ui.profiles.ProfileProvider
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import com.m57.hermescontrol.util.ioDispatcher as ioDispatcher

data class SessionStats(
    val total: Int = 0,
    val messages: Int = 0,
    val bySource: Map<String, Int> = emptyMap(),
)

data class SessionsUiState(
    val section: HistorySection = HistorySection.CONVERSATIONS,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val sessions: List<SessionInfo> = emptyList(),
    val loadedSessionIds: Set<String> = emptySet(),
    val serverOffset: Int = 0,
    val paginationExhausted: Boolean = false,
    val total: Int = 0,
    val errorMessage: UiFailure? = null,
    val stats: SessionStats = SessionStats(),
    val isLoadingStats: Boolean = false,
    val statsError: String? = null,
    val isSelecting: Boolean = false,
    val selectedIds: Set<String> = emptySet(),
    val renamingSessionId: String? = null,
    val deletingSessionIds: Set<String> = emptySet(),
    val showPruneDialog: Boolean = false,
    val isPruning: Boolean = false,
    val isDeletingBulk: Boolean = false,
    val toastMessage: String? = null,
    val sessionToDeleteConfirm: String? = null,
    val showBulkDeleteConfirm: Boolean = false,
    val searchQuery: String = "",
    val isSearching: Boolean = false,
    val searchResults: List<SessionSearchResult> = emptyList(),
    val searchError: UiFailure? = null,
    val searchTitles: Map<String, String> = emptyMap(),
    val liveStatuses: Map<String, SessionLiveStatus> = emptyMap(),
    val liveStatusesAuthoritative: Boolean = false,
    val sort: SessionSort = SessionSort.RECENT,
    val filters: SessionFilters = SessionFilters(),
    val showFilterSheet: Boolean = false,
    val unarchivingSessionIds: Set<String> = emptySet(),
) {
    val hasMore: Boolean get() = !paginationExhausted && total > serverOffset
    val isSearchMode: Boolean get() = searchQuery.isNotBlank()
}

/** Bounded because a resolve step sits between the user's confirm and the write. */
private const val FENCE_RESOLVE_TIMEOUT_MS = 5_000L

private fun com.m57.hermescontrol.data.model.SessionListResponse.nextOffset(requestOffset: Int): Int =
    if (limit > 0) offset + limit else requestOffset + sessions.size

class SessionsViewModel(
    /** Bumped whenever the shared connection is rebuilt; a search started under an older value is stale. */
    private val connectionGeneration: () -> Long = { GatewayConnection.generation },
    /** Which profile a call is running under; a change mid-flight makes the answer stale. */
    private val selectedProfileId: () -> String? = { authStore.getSelectedProfileId() },
    /** Resolves the profile mutations must name; a constant in tests. */
    private val profileProvider: ProfileProvider = ProfileProvider { null },
    private val ioDispatcher: CoroutineDispatcher = AppEnvironment.current.io,
    private val liveStatusSource: SessionLiveStatusSource =
        HermesSessionLiveStatusSource(
            selectedProfileIdsProvider = { authStore.selectedGatewayIdFlow },
            selectedProfileIdProvider = { selectedProfileId() },
        ),
    private val api: ApiProvider = DefaultApiProvider,
    private val source: Sessions = DefaultSessions(api.api()),
    private val preferences: PreferencesStore? = null,
) : ViewModel(), ToastHost {
    private val _uiState = MutableStateFlow(SessionsUiState())
    val uiState: StateFlow<SessionsUiState> = _uiState.asStateFlow()

    init {
        restoreViewPreferences()
    }

    private val pinWriter =
        SessionPinWriter(
            fetchSnapshot = { sessionId, profile -> source.getSessionMutationSnapshot(sessionId, profile) },
            renameSession = { sessionId, body -> source.renameSession(sessionId, body) },
        )

    private var loadJob: Job? = null
    private var loadMoreJob: Job? = null
    private var loadGeneration = 0
    private var mutationOperation = 0L
    private val deleteOperations = mutableMapOf<String, Long>()
    private var bulkDeleteOperation = 0L

    /**
     * True when the answer is for a connection that is no longer current.
     *
     * Three signals, any one of which is enough. The gateway instance is compared by identity because a replaced
     * instance is a new connection; the generation is compared because a rebuild bumps it; the profile is compared
     * because a switch means a different account. In production the first two always move together, so this is
     * belt and braces on purpose — one missed signal means stale data reaches the screen.
     */
    private fun connectionMoved(
        startedAt: Long,
        apiAtStart: HermesApi?,
        startedProfileId: String?,
    ): Boolean =
        apiAtStart !== api.api() ||
            startedAt != connectionGeneration() ||
            startedProfileId != selectedProfileId()

    /** Fence pre-mutation pages, including cancellation-resistant calls. */

    private fun fencePendingSessionLoads() {
        loadGeneration += 1
        loadJob?.cancel()
        loadMoreJob?.cancel()
        _uiState.update { it.copy(isLoading = false, isLoadingMore = false) }
    }

    private var statsJob: Job? = null
    private var liveTrackingJob: Job? = null
    private var liveSnapshotJob: Job? = null
    private var liveTrackingGeneration = 0L
    private var liveEventRevision = 0L
    private var liveTrackingState = SessionLiveTrackingState()
    private var selectedLiveProfileId: String? = null
    private var activeLiveConnection: SessionLiveConnection? = null
    private var liveRefreshInFlight = false
    private var liveRefreshPending = false
    private var hasAuthoritativeLiveSnapshot = false

    /** Page size matches the desktop sidebar while staying below the server cap. */
    private companion object {
        const val PAGE_SIZE = 50
        const val SEARCH_DEBOUNCE_MS = 300L
        const val LIVE_STATUS_POLL_INTERVAL_MS = 30_000L
    }

    /**
     * Switch tabs. Search text, results, selection and the previous tab's paged window are
     * dropped; in-flight loads are fenced out by generation. Tab/sort/filters are per profile.
     */
    fun selectSection(section: HistorySection) {
        if (_uiState.value.section == section) return
        loadGeneration += 1
        loadJob?.cancel()
        loadJob = null
        loadMoreJob?.cancel()
        loadMoreJob = null
        searchJob?.cancel()
        _uiState.update {
            it.copy(
                section = section,
                isLoading = false,
                isLoadingMore = false,
                sessions = emptyList(),
                loadedSessionIds = emptySet(),
                serverOffset = 0,
                paginationExhausted = false,
                total = 0,
                errorMessage = null,
                isSelecting = false,
                selectedIds = emptySet(),
                searchQuery = "",
                isSearching = false,
                searchResults = emptyList(),
                searchError = null,
                showFilterSheet = false,
            )
        }
        persistViewPreferences()
        loadSessions()
    }

    // ── Sort / filters / persistence ────────────────────────────────────

    private fun restoreViewPreferences() {
        val store = preferences ?: return
        val saved =
            decodeSessionViewPreferences(
                store.getString(sessionViewPreferencesKey(selectedProfileId())),
            )
        if (saved != null) {
            _uiState.update { it.copy(section = saved.section, sort = saved.sort, filters = saved.filters) }
        }
    }

    private fun persistViewPreferences() {
        val store = preferences ?: return
        val state = _uiState.value
        store.putString(
            sessionViewPreferencesKey(selectedProfileId()),
            encodeSessionViewPreferences(
                SessionViewPreferences(section = state.section, sort = state.sort, filters = state.filters),
            ),
        )
    }

    fun setSort(sort: SessionSort) {
        if (_uiState.value.sort == sort) return
        _uiState.update { it.copy(sort = sort) }
        reloadAfterQueryChange()
    }

    fun toggleSourceFilter(source: String) {
        val value = source.trim()
        if (value.isEmpty()) return
        _uiState.update { state ->
            val included = state.filters.sources
            val updated =
                if (value in included) included - value else included + value
            state.copy(filters = state.filters.copy(sources = updated.distinct().sorted()))
        }
        reloadAfterQueryChange()
    }

    fun toggleExcludedSource(source: String) {
        val value = source.trim()
        if (value.isEmpty()) return
        _uiState.update { state ->
            val excluded = state.filters.excludedSources
            val updated =
                if (value in excluded) excluded - value else excluded + value
            state.copy(filters = state.filters.copy(excludedSources = updated.distinct().sorted()))
        }
        reloadAfterQueryChange()
    }

    fun setProfileFilter(profile: String?) {
        val normalized = profile?.trim()?.takeIf { it.isNotEmpty() }
        if (_uiState.value.filters.profile == normalized) return
        _uiState.update { it.copy(filters = it.filters.copy(profile = normalized)) }
        reloadAfterQueryChange()
    }

    fun setCwdPrefix(value: String) {
        if (_uiState.value.filters.cwdPrefix == value) return
        _uiState.update { it.copy(filters = it.filters.copy(cwdPrefix = value)) }
        reloadAfterQueryChange()
    }

    fun setMinMessages(value: Int) {
        val normalized = value.coerceAtLeast(0)
        if (_uiState.value.filters.minMessages == normalized) return
        _uiState.update { it.copy(filters = it.filters.copy(minMessages = normalized)) }
        reloadAfterQueryChange()
    }

    fun resetFilters() {
        if (_uiState.value.filters == SessionFilters()) return
        _uiState.update { it.copy(filters = SessionFilters()) }
        reloadAfterQueryChange()
    }

    fun removeFilterChip(chip: ActiveFilterChip) {
        when (chip.kind) {
            SessionFilterKind.SOURCE -> toggleSourceFilter(chip.value)
            SessionFilterKind.EXCLUDED_SOURCE -> toggleExcludedSource(chip.value)
            SessionFilterKind.PROFILE -> setProfileFilter(null)
            SessionFilterKind.CWD_PREFIX -> setCwdPrefix("")
            SessionFilterKind.MIN_MESSAGES -> setMinMessages(0)
        }
    }

    fun openFilterSheet() {
        _uiState.update { it.copy(showFilterSheet = true) }
    }

    fun closeFilterSheet() {
        _uiState.update { it.copy(showFilterSheet = false) }
    }

    private fun reloadAfterQueryChange() {
        _uiState.update { it.copy(isSelecting = false, selectedIds = emptySet()) }
        persistViewPreferences()
        loadJob?.cancel()
        loadJob = null
        loadMoreJob?.cancel()
        loadMoreJob = null
        val query = _uiState.value.searchQuery
        if (query.isBlank()) loadSessions() else setSearchQuery(query)
    }

    /** Load (or reload) sessions from page 0. Used by pull-to-refresh and initial load. */
    fun loadSessions() {
        loadGeneration += 1
        loadMoreJob?.cancel()
        loadMoreJob = null
        val state = _uiState.value
        val section = state.section
        val query =
            buildSessionListQuery(
                section = section,
                sort = state.sort,
                filters = state.filters,
                limit = PAGE_SIZE,
                offset = 0,
            )
        val generation = loadGeneration
        _uiState.update { it.copy(isLoadingMore = false) }
        loadJob =
            safeLaunchLoad(
                currentJob = loadJob,
                ioDispatcher = ioDispatcher,
                apiCall = {
                    safeApiCall(operation = "load sessions") {
                        source.getSessions(
                            limit = query.limit,
                            offset = query.offset,
                            order = query.order,
                            source = query.source,
                            sources = query.sources,
                            excludeSources = query.excludeSources,
                            profile = query.profile,
                            archived = query.archived,
                            minMessages = query.minMessages,
                            cwdPrefix = query.cwdPrefix,
                        )
                    }
                },
                onStart = { _uiState.update { it.copy(isLoading = true, errorMessage = null) } },
                onSuccess = { data ->
                    if (generation != loadGeneration) return@safeLaunchLoad
                    val incoming = data.sessions.orEmpty()
                    val nextOffset = data.nextOffset(0)
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            isLoadingMore = false,
                            sessions = incoming,
                            loadedSessionIds = incoming.mapTo(mutableSetOf()) { it.id },
                            serverOffset = nextOffset,
                            paginationExhausted = incoming.isEmpty() || nextOffset <= 0,
                            total = data.total,
                            selectedIds = emptySet(),
                        )
                    }
                },
                onError = { result ->
                    if (generation != loadGeneration) return@safeLaunchLoad
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            isLoadingMore = false,
                            errorMessage = UiFailure.fromNetwork(result, "Failed to load sessions"),
                        )
                    }
                },
            )
    }

    /** Load the next page and append to the existing session list. */
    fun loadMore() {
        val state = _uiState.value
        if (state.isLoading || state.isLoadingMore || !state.hasMore || state.isSearchMode) return
        val generation = loadGeneration
        val query =
            buildSessionListQuery(
                section = state.section,
                sort = state.sort,
                filters = state.filters,
                limit = PAGE_SIZE,
                offset = state.serverOffset,
            )

        _uiState.update { it.copy(isLoadingMore = true) }
        loadMoreJob =
            viewModelScope.launch {
                val result =
                    safeApiCall(operation = "load more sessions") {
                        // Paginate strictly on the server window: the offset counts rows the
                        // server returned, never the locally merged or filtered row count.
                        source.getSessions(
                            limit = query.limit,
                            offset = query.offset,
                            order = query.order,
                            source = query.source,
                            sources = query.sources,
                            excludeSources = query.excludeSources,
                            profile = query.profile,
                            archived = query.archived,
                            minMessages = query.minMessages,
                            cwdPrefix = query.cwdPrefix,
                        )
                    }
                when (result) {
                    is NetworkResult.Success -> {
                        val data = result.data
                        val nextOffset = data.nextOffset(state.serverOffset)
                        _uiState.update {
                            if (generation != loadGeneration) return@update it
                            it.copy(
                                isLoadingMore = false,
                                sessions = mergeSessionRows(it.sessions, data.sessions),
                                loadedSessionIds =
                                    it.loadedSessionIds + data.sessions.map { session -> session.id },
                                serverOffset = nextOffset,
                                paginationExhausted = data.sessions.isEmpty() || nextOffset <= state.serverOffset,
                                total = data.total,
                            )
                        }
                    }

                    is NetworkResult.Failure -> {
                        _uiState.update {
                            if (generation != loadGeneration) return@update it
                            it.copy(
                                isLoadingMore = false,
                                errorMessage = UiFailure.fromNetwork(result, "Failed to load more"),
                            )
                        }
                    }
                }
            }
    }

    // ── Pinned sessions ──────────────────────────────────────────────────

    fun toggleSessionPin(session: SessionInfo) {
        viewModelScope.launch {
            val profile = requireProfile()
            when (val outcome = pinWriter.setPinned(session.id, session.pinned != true, profile)) {
                PinWriteOutcome.Committed -> loadSessions()
                is PinWriteOutcome.Failed ->
                    _uiState.update {
                        it.copy(toastMessage = "Pin failed: ${outcome.reason}")
                    }
            }
        }
    }

    // ── Search (server-backed FTS5) ──────────────────────────────────

    private var searchJob: Job? = null
    private var searchGeneration = 0L

    /**
     * The connection a search was issued against, as [connectionGeneration()].
     *
     * Kept apart from [searchGeneration] on purpose: that one counts searches and fences the A -> B -> A
     * race, this one names the client and the account. Mixing them destroyed both fences at once.
     */
    private var searchConnectionGeneration = -1L

    /**
     * The gateway instance the last search travelled on.
     *
     * Two signals for one question. A rebuild bumps [connectionGeneration()]; a replaced gateway instance is
     * also a new connection. In production they always move together, but either one alone is enough to
     * discard an answer, and the object comparison is what callers and tests exercise.
     */
    private var searchApi: HermesApi? = null
    private var searchProfileId: String? = null
    private val deletedSearchIds = mutableSetOf<String>()

    /**
     * Debounced server-side session search. A non-blank query schedules a search
     * call after [SEARCH_DEBOUNCE_MS]; a blank query returns to the normal
     * paginated list mode.
     */
    fun setSearchQuery(query: String) {
        val generation = ++searchGeneration
        val state = _uiState.value
        val section = state.section
        val listQuery =
            buildSessionListQuery(
                section = section,
                sort = state.sort,
                filters = state.filters,
                limit = 20,
                offset = 0,
            )
        // A generation number, not object identity: a rebuild while this request is in flight bumps
        // connectionGeneration(), and the answer that comes back belongs to the old client.
        val startedAt = connectionGeneration()
        val profileId = selectedProfileId()
        val apiNow = api.api()
        val connectionChanged =
            searchApi !== apiNow ||
                searchConnectionGeneration != startedAt ||
                searchProfileId != profileId
        searchApi = apiNow
        searchConnectionGeneration = startedAt
        searchProfileId = profileId
        if (connectionChanged) deletedSearchIds.clear()
        searchJob?.cancel()
        _uiState.update {
            it.copy(
                searchQuery = query,
                searchResults = emptyList(),
                searchError = null,
                isSearching = query.isNotBlank(),
                searchTitles = if (connectionChanged) emptyMap() else it.searchTitles,
                isSelecting = false,
                selectedIds = emptySet(),
            )
        }
        if (query.isBlank()) {
            _uiState.update {
                it.copy(searchResults = emptyList(), searchError = null, isSearching = false)
            }
            // A section switch made while searching clears the paged rows; restore them.
            if (_uiState.value.sessions.isEmpty() && !_uiState.value.isLoading) loadSessions()
            return
        }
        searchJob =
            viewModelScope.launch {
                delay(SEARCH_DEBOUNCE_MS)
                if (connectionMoved(startedAt, apiNow, profileId)) {
                    if (generation == searchGeneration) {
                        _uiState.update {
                            it.copy(
                                isSearching = false,
                                searchResults = emptyList(),
                                searchError = null,
                                searchTitles = emptyMap(),
                            )
                        }
                    }
                    return@launch
                }
                val result =
                    safeApiCall(operation = "search sessions") {
                        source.searchSessions(
                            q = query,
                            profile = listQuery.profile,
                            source = listQuery.source,
                            excludeSources = listQuery.excludeSources,
                        )
                    }
                // #1186: query text alone cannot fence an A -> B -> A race.
                if (generation != searchGeneration || _uiState.value.section != section) return@launch
                if (connectionMoved(startedAt, apiNow, profileId)) {
                    _uiState.update {
                        it.copy(
                            isSearching = false,
                            searchResults = emptyList(),
                            searchError = null,
                            searchTitles = emptyMap(),
                        )
                    }
                    return@launch
                }
                when (result) {
                    is NetworkResult.Success -> {
                        _uiState.update {
                            it.copy(
                                isSearching = false,
                                // #1186: LazyList uses surfaced session IDs, not lineage roots.
                                searchResults =
                                    result.data.results.distinctBy { hit -> hit.session_id }
                                        .filterNot { hit -> hit.session_id in deletedSearchIds }
                                        .filter { hit ->
                                            // Search has no archived parameter; the archived tab narrows
                                            // hits to the archived rows its list has surfaced.
                                            section != HistorySection.ARCHIVED ||
                                                hit.session_id in it.loadedSessionIds
                                        },
                                searchError = null,
                            )
                        }
                    }

                    is NetworkResult.Failure -> {
                        _uiState.update {
                            it.copy(
                                isSearching = false,
                                searchResults = emptyList(),
                                searchError = UiFailure.fromNetwork(result, "Search failed"),
                            )
                        }
                    }
                }
            }
    }

    // ── Stats ────────────────────────────────────────────────────────────

    fun loadStats() {
        statsJob =
            safeLaunchLoad(
                currentJob = statsJob,
                ioDispatcher = ioDispatcher,
                apiCall = {
                    safeApiCall(operation = "load session stats") { source.getSessionStats() }
                },
                onStart = { _uiState.update { it.copy(isLoadingStats = true, statsError = null) } },
                onSuccess = { data ->
                    _uiState.update {
                        it.copy(
                            isLoadingStats = false,
                            stats =
                                SessionStats(
                                    total = data.total,
                                    messages = data.messages,
                                    bySource = data.by_source.orEmpty(),
                                ),
                        )
                    }
                },
                onError = { errorMsg ->
                    _uiState.update {
                        it.copy(
                            isLoadingStats = false,
                            statsError = UiFailure.fromNetwork(errorMsg, "Failed to load session stats").message,
                        )
                    }
                },
            )
    }

    // ── Bulk selection ───────────────────────────────────────────────────

    fun toggleSelecting() {
        _uiState.update {
            it.copy(
                isSelecting = !it.isSelecting,
                selectedIds = if (it.isSelecting) emptySet() else it.selectedIds,
            )
        }
    }

    fun toggleSessionSelection(id: String) {
        _uiState.update {
            val updated = it.selectedIds.toMutableSet()
            if (updated.contains(id)) updated.remove(id) else updated.add(id)
            it.copy(selectedIds = updated)
        }
    }

    fun selectAll(sessionIds: Set<String> = _uiState.value.sessions.mapTo(linkedSetOf()) { it.id }) {
        _uiState.update {
            it.copy(selectedIds = sessionIds.toSet())
        }
    }

    fun clearSelection() {
        _uiState.update { it.copy(selectedIds = emptySet()) }
    }

    // ── Rename ───────────────────────────────────────────────────────────

    fun renameSession(
        sessionId: String,
        newTitle: String,
    ) {
        if (newTitle.isBlank()) {
            _uiState.update { it.copy(renamingSessionId = null, toastMessage = "Title cannot be empty") }
            return
        }
        val startedAt = connectionGeneration()
        val apiNow = api.api()
        val profileId = selectedProfileId()
        viewModelScope.launch {
            val row = _uiState.value.sessions.firstOrNull { it.id == sessionId }
            val fence = resolveFence(sessionId, row, "Rename")
            if (fence == null) {
                if (_uiState.value.renamingSessionId == sessionId) {
                    _uiState.update { it.copy(renamingSessionId = null) }
                }
                return@launch
            }
            val profile = requireProfile() ?: return@launch
            val result =
                safeApiCall(operation = "rename session") {
                    source.renameSession(
                        sessionId = sessionId,
                        body =
                            SessionRenameRequest(
                                title = newTitle,
                                profile = profile,
                                requestId = fence.requestId,
                                expectedRevision = fence.revision,
                                expectedGeneration = fence.generation,
                            ),
                    )
                }
            if (connectionMoved(startedAt, apiNow, profileId)) return@launch
            when (result) {
                is NetworkResult.Success -> {
                    fencePendingSessionLoads()
                    _uiState.update {
                        it.copy(
                            renamingSessionId = null,
                            sessions =
                                it.sessions.map { s ->
                                    if (s.id == sessionId) s.copy(title = newTitle) else s
                                },
                            searchTitles = it.searchTitles + (sessionId to newTitle),
                            toastMessage = "Session renamed",
                        )
                    }
                }

                is NetworkResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            renamingSessionId = null,
                            toastMessage = mutationFailureText("Rename", result.error),
                        )
                    }
                    refreshAfterConflict(result.error)
                }
            }
        }
    }

    // ── Delete (single) ──────────────────────────────────────────────────

    fun requestDeleteSession(sessionId: String) {
        _uiState.update { it.copy(sessionToDeleteConfirm = sessionId) }
    }

    fun cancelDeleteSession() {
        _uiState.update { it.copy(sessionToDeleteConfirm = null) }
    }

    fun confirmDeleteSession() {
        val sessionId = _uiState.value.sessionToDeleteConfirm ?: return
        val operation = ++mutationOperation
        deleteOperations[sessionId] = operation
        _uiState.update {
            it.copy(
                sessionToDeleteConfirm = null,
                deletingSessionIds = it.deletingSessionIds + sessionId,
            )
        }
        val startedAt = connectionGeneration()
        val apiNow = api.api()
        val profileId = selectedProfileId()
        viewModelScope.launch {
            val row = _uiState.value.sessions.firstOrNull { it.id == sessionId }
            val profile = requireProfile() ?: return@launch
            val fence = resolveFence(sessionId, row, "Delete")
            if (fence == null) {
                if (deleteOperations[sessionId] == operation) {
                    deleteOperations.remove(sessionId)
                    _uiState.update { it.copy(deletingSessionIds = it.deletingSessionIds - sessionId) }
                }
                return@launch
            }
            val result =
                safeApiCall(operation = "delete session") {
                    source.deleteSession(
                        sessionId = sessionId,
                        fence = fence,
                        profile = profile,
                    )
                }
            if (deleteOperations[sessionId] != operation) return@launch
            deleteOperations.remove(sessionId)
            if (connectionMoved(startedAt, apiNow, profileId)) {
                _uiState.update { it.copy(deletingSessionIds = it.deletingSessionIds - sessionId) }
                return@launch
            }
            when (result) {
                is NetworkResult.Success -> {
                    fencePendingSessionLoads()
                    deletedSearchIds += sessionId
                    _uiState.update {
                        it.copy(
                            deletingSessionIds = it.deletingSessionIds - sessionId,
                            sessions = it.sessions.filter { s -> s.id != sessionId },
                            loadedSessionIds = it.loadedSessionIds - sessionId,
                            searchResults = it.searchResults.filter { it.session_id != sessionId },
                            total = (it.total - 1).coerceAtLeast(0),
                            toastMessage = "Session deleted",
                        )
                    }
                }

                is NetworkResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            deletingSessionIds = it.deletingSessionIds - sessionId,
                            toastMessage = mutationFailureText("Delete", result.error),
                        )
                    }
                    refreshAfterConflict(result.error)
                }
            }
        }
    }

    // ── Unarchive (existing PATCH capability: archived = false) ─────────

    fun unarchiveSession(sessionId: String) {
        val operation = ++mutationOperation
        _uiState.update { it.copy(unarchivingSessionIds = it.unarchivingSessionIds + sessionId) }
        val startedAt = connectionGeneration()
        val apiNow = api.api()
        val profileId = selectedProfileId()
        viewModelScope.launch {
            val row = _uiState.value.sessions.firstOrNull { it.id == sessionId }
            val profile = requireProfile()
            if (profile == null) {
                clearUnarchiving(sessionId, operation)
                return@launch
            }
            val fence = resolveFence(sessionId, row, "Unarchive")
            if (fence == null) {
                clearUnarchiving(sessionId, operation)
                return@launch
            }
            val result =
                safeApiCall(operation = "unarchive session") {
                    source.renameSession(
                        sessionId = sessionId,
                        body =
                            SessionRenameRequest(
                                archived = false,
                                profile = profile,
                                requestId = fence.requestId,
                                expectedRevision = fence.revision,
                                expectedGeneration = fence.generation,
                            ),
                    )
                }
            if (connectionMoved(startedAt, apiNow, profileId)) {
                clearUnarchiving(sessionId, operation)
                return@launch
            }
            when (result) {
                is NetworkResult.Success -> {
                    fencePendingSessionLoads()
                    _uiState.update {
                        it.copy(
                            unarchivingSessionIds = it.unarchivingSessionIds - sessionId,
                            sessions = it.sessions.filterNot { s -> s.id == sessionId },
                            loadedSessionIds = it.loadedSessionIds - sessionId,
                            searchResults = it.searchResults.filterNot { r -> r.session_id == sessionId },
                            total = (it.total - 1).coerceAtLeast(0),
                            toastMessage = "Session restored",
                        )
                    }
                }

                is NetworkResult.Failure -> {
                    clearUnarchiving(sessionId, operation)
                    _uiState.update {
                        it.copy(toastMessage = mutationFailureText("Unarchive", result.error))
                    }
                    refreshAfterConflict(result.error)
                }
            }
        }
    }

    private fun clearUnarchiving(
        sessionId: String,
        operation: Long,
    ) {
        if (deleteOperations[sessionId] == operation) return
        _uiState.update { it.copy(unarchivingSessionIds = it.unarchivingSessionIds - sessionId) }
    }

    fun unarchiveSelected() {
        val ids = _uiState.value.selectedIds.toList()
        if (ids.isEmpty()) return
        _uiState.update {
            it.copy(
                unarchivingSessionIds = it.unarchivingSessionIds + ids,
                isSelecting = false,
                selectedIds = emptySet(),
            )
        }
        val startedAt = connectionGeneration()
        val apiNow = api.api()
        val profileId = selectedProfileId()
        viewModelScope.launch {
            val profile = requireProfile()
            if (profile == null) {
                _uiState.update { it.copy(unarchivingSessionIds = it.unarchivingSessionIds - ids.toSet()) }
                return@launch
            }
            val restored = mutableSetOf<String>()
            val failures = mutableListOf<String>()
            for (id in ids) {
                val row = _uiState.value.sessions.firstOrNull { it.id == id }
                val fence = resolveFence(id, row, "Unarchive") ?: continue
                val result =
                    safeApiCall(operation = "unarchive session") {
                        source.renameSession(
                            sessionId = id,
                            body =
                                SessionRenameRequest(
                                    archived = false,
                                    profile = profile,
                                    requestId = fence.requestId,
                                    expectedRevision = fence.revision,
                                    expectedGeneration = fence.generation,
                                ),
                        )
                    }
                when (result) {
                    is NetworkResult.Success -> restored += id
                    is NetworkResult.Failure -> failures += mutationFailureText("Unarchive", result.error)
                }
            }
            if (connectionMoved(startedAt, apiNow, profileId)) {
                _uiState.update { it.copy(unarchivingSessionIds = it.unarchivingSessionIds - ids.toSet()) }
                return@launch
            }
            if (restored.isNotEmpty()) fencePendingSessionLoads()
            _uiState.update {
                it.copy(
                    unarchivingSessionIds = it.unarchivingSessionIds - ids.toSet(),
                    sessions = it.sessions.filterNot { s -> s.id in restored },
                    loadedSessionIds = it.loadedSessionIds - restored,
                    searchResults = it.searchResults.filterNot { r -> r.session_id in restored },
                    total = (it.total - restored.size).coerceAtLeast(0),
                    toastMessage =
                        when {
                            failures.isNotEmpty() -> failures.first()
                            restored.isNotEmpty() -> "${restored.size} session(s) restored"
                            else -> null
                        },
                )
            }
        }
    }

    /**
     * The fence for a mutation, resolved from the row in hand.
     *
     * A search hit, and a row that arrived from another list, carry no revision — those are
     * read once at confirm time: visible (the dialog says it is checking), bounded, and only
     * when the mutation actually needs it. A mutation never invents a fence and never hides
     * the request that obtains one.
     */
    private suspend fun resolveFence(
        sessionId: String,
        row: SessionInfo?,
        action: String,
    ): SessionFence? {
        row?.let { SessionFence.forRow(it) }?.takeIf { it.revision != null }?.let { return it }
        val fresh =
            withTimeoutOrNull(
                FENCE_RESOLVE_TIMEOUT_MS,
            ) { safeApiCall(operation = "load session") { source.getSession(sessionId) } }
        if (fresh == null) {
            _uiState.update { it.copy(toastMessage = "$action paused: the gateway did not answer — retry") }
            return null
        }
        return when (fresh) {
            is NetworkResult.Success -> {
                val fence = SessionFence.forRow(fresh.data)
                if (fence.revision == null) {
                    _uiState.update {
                        it.copy(
                            toastMessage =
                                "$action needs a refresh: this session changed since it was listed",
                        )
                    }
                    fencePendingSessionLoads()
                    loadSessions()
                    null
                } else {
                    fence
                }
            }
            is NetworkResult.Failure -> {
                val gone = (fresh.error as? NetworkError.Http)?.code == 404
                _uiState.update {
                    it.copy(
                        toastMessage =
                            if (gone) {
                                "That session is already gone — refreshing"
                            } else {
                                "$action paused: ${fresh.error.message} — retry"
                            },
                    )
                }
                if (gone) {
                    fencePendingSessionLoads()
                    loadSessions()
                }
                null
            }
        }
    }

    /**
     * The profile a mutation must name. Null aborts with a message: an unnamed mutation is a
     * 400 on a multi-profile host, and guessing is how a write lands in the wrong store.
     */
    private suspend fun requireProfile(): String? =
        profileProvider.current()
            ?: run {
                _uiState.update {
                    it.copy(toastMessage = "Cannot tell which profile this gateway serves — retry")
                }
                null
            }

    /**
     * A refusal is rendered from its kind, never from the gateway's wording: the 409 family
     * carries four different meanings (see `MutationRefusal`).
     */
    private fun mutationFailureText(
        action: String,
        error: NetworkError,
    ): String =
        when (error.asMutationRefusal()) {
            MutationRefusal.StaleRevision ->
                "$action conflicted: this session changed on another device — refreshing"
            MutationRefusal.FenceMissing ->
                "$action was refused: the app and gateway disagree about session writes — reopen the session"
            MutationRefusal.Busy -> "$action could not start: the session is busy — try again"
            MutationRefusal.ProfileRequired ->
                "$action needs a profile: this gateway serves several and none was named"
            MutationRefusal.SessionGone -> "$action skipped: that session is already gone"
            MutationRefusal.Unauthorized -> "$action failed: your session expired — sign in again"
            is MutationRefusal.Other -> "$action failed: ${error.message}"
        }

    private fun refreshAfterConflict(error: NetworkError) {
        if (error.asMutationRefusal() != MutationRefusal.StaleRevision) return
        fencePendingSessionLoads()
        loadSessions()
    }

    // ── Bulk delete ──────────────────────────────────────────────────────

    fun requestBulkDelete() {
        _uiState.update { it.copy(showBulkDeleteConfirm = true) }
    }

    fun cancelBulkDelete() {
        _uiState.update { it.copy(showBulkDeleteConfirm = false) }
    }

    fun confirmBulkDelete() {
        val ids = _uiState.value.selectedIds.toList()
        if (ids.isEmpty()) return
        val operation = ++mutationOperation
        bulkDeleteOperation = operation

        _uiState.update { it.copy(showBulkDeleteConfirm = false, isDeletingBulk = true) }
        val startedAt = connectionGeneration()
        val apiNow = api.api()
        val profileId = selectedProfileId()
        viewModelScope.launch {
            val profile = requireProfile()
            if (profile == null) {
                _uiState.update { it.copy(isDeletingBulk = false) }
                return@launch
            }
            val result =
                safeApiCall(operation = "bulk delete sessions") {
                    source.bulkDeleteSessions(
                        request = BulkDeleteRequest(ids = ids, profile = profile),
                    )
                }
            if (bulkDeleteOperation != operation) return@launch
            if (connectionMoved(startedAt, apiNow, profileId)) {
                _uiState.update { it.copy(isDeletingBulk = false) }
                return@launch
            }
            when (result) {
                is NetworkResult.Success -> {
                    val deletedCount = result.data.deleted
                    fencePendingSessionLoads()
                    // A count alone cannot identify which rows survived a partial response.
                    val complete = result.data.ok && deletedCount == ids.size
                    val deletedIds = if (complete) ids.toSet() else emptySet()
                    deletedSearchIds += deletedIds
                    val toastMsg =
                        when {
                            !result.data.ok -> "Deletion was not confirmed; refreshing sessions"
                            complete -> "$deletedCount session(s) deleted"
                            deletedCount == 0 -> "No sessions were deleted"
                            else -> "Partial deletion reported; refreshing sessions"
                        }
                    _uiState.update {
                        it.copy(
                            isDeletingBulk = false,
                            isSelecting = false,
                            selectedIds = emptySet(),
                            sessions = it.sessions.filterNot { session -> session.id in deletedIds },
                            loadedSessionIds = it.loadedSessionIds - deletedIds,
                            searchResults =
                                it.searchResults.filterNot { result ->
                                    result.session_id in deletedIds
                                },
                            toastMessage = toastMsg,
                        )
                    }
                    if (!complete && _uiState.value.isSearchMode) setSearchQuery(_uiState.value.searchQuery)
                    loadSessions()
                    loadStats()
                }

                is NetworkResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            isDeletingBulk = false,
                            toastMessage = "Delete failed: ${result.error.message}",
                        )
                    }
                }
            }
        }
    }

    // ── Prune ────────────────────────────────────────────────────────────

    fun showPruneDialog() {
        _uiState.update { it.copy(showPruneDialog = true) }
    }

    fun hidePruneDialog() {
        _uiState.update { it.copy(showPruneDialog = false) }
    }

    fun pruneSessions(days: Int) {
        if (days < 1) return
        _uiState.update { it.copy(isPruning = true, showPruneDialog = false) }
        viewModelScope.launch {
            val profile = requireProfile()
            if (profile == null) {
                _uiState.update { it.copy(isPruning = false) }
                return@launch
            }
            val result =
                safeApiCall(operation = "prune sessions") {
                    source.pruneSessions(
                        body = PruneRequest(olderThanDays = days, profile = profile),
                    )
                }
            when (result) {
                is NetworkResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isPruning = false,
                            toastMessage = "Old sessions pruned",
                        )
                    }
                    loadSessions()
                    loadStats()
                }

                is NetworkResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            isPruning = false,
                            toastMessage = "Prune failed: ${result.error.message}",
                        )
                    }
                }
            }
        }
    }

    // ── Toast ────────────────────────────────────────────────────────────

    override fun clearToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }

    // ── Live session status tracking ─────────────────────────────────────

    fun startLiveStatusTracking() {
        if (liveTrackingJob?.isActive == true) return
        liveTrackingJob =
            viewModelScope.launch {
                launch {
                    liveStatusSource.selectedProfileIds.collect { profileId ->
                        if (selectedLiveProfileId != profileId) {
                            selectedLiveProfileId = profileId
                            resetLiveTracking()
                            reconnectLiveTrackingIfPossible()
                        }
                    }
                }
                launch {
                    liveStatusSource.connectionStatus.collect { status ->
                        if (status == ConnectionStatus.CONNECTED) {
                            reconnectLiveTrackingIfPossible()
                        } else {
                            resetLiveTracking()
                        }
                    }
                }
                launch {
                    liveStatusSource.sourcedEvents.collect { sourced ->
                        val connection = activeLiveConnection ?: return@collect
                        if (sourced.profileId != selectedLiveProfileId ||
                            sourced.profileId != connection.profileId ||
                            sourced.connectionGeneration != connection.generation
                        ) {
                            return@collect
                        }
                        val previousState = liveTrackingState
                        val nextState = SessionLiveStatusReducer.applyWsEvent(previousState, sourced.event)
                        val isLiveStatusEvent =
                            SessionLiveStatusReducer.isLiveStatusEvent(sourced.event) || nextState != previousState
                        if (isLiveStatusEvent) liveEventRevision++
                        liveTrackingState = nextState
                        publishLiveStatuses()
                        if (isLiveStatusEvent && liveRefreshInFlight) liveRefreshPending = true
                    }
                }
                launch {
                    while (true) {
                        delay(LIVE_STATUS_POLL_INTERVAL_MS)
                        requestLiveStatusSnapshot()
                    }
                }
            }
    }

    fun stopLiveStatusTracking() {
        liveTrackingJob?.cancel()
        liveTrackingJob = null
        selectedLiveProfileId = null
        resetLiveTracking()
    }

    fun refreshLiveStatuses() {
        requestLiveStatusSnapshot()
    }

    private fun reconnectLiveTrackingIfPossible() {
        val profileId = selectedLiveProfileId ?: return
        if (liveStatusSource.connectionStatus.value != ConnectionStatus.CONNECTED) return
        val connection = liveStatusSource.currentConnection(profileId) ?: return
        if (activeLiveConnection != connection) {
            resetLiveTracking()
            activeLiveConnection = connection
        }
        requestLiveStatusSnapshot()
    }

    private fun resetLiveTracking() {
        liveTrackingGeneration++
        liveEventRevision++
        liveSnapshotJob?.cancel()
        liveSnapshotJob = null
        activeLiveConnection = null
        liveRefreshInFlight = false
        liveRefreshPending = false
        hasAuthoritativeLiveSnapshot = false
        liveTrackingState = SessionLiveStatusReducer.clear()
        publishLiveStatuses()
    }

    private fun requestLiveStatusSnapshot() {
        val connection = activeLiveConnection ?: return
        if (liveTrackingJob?.isActive != true ||
            liveStatusSource.connectionStatus.value != ConnectionStatus.CONNECTED
        ) {
            return
        }
        if (liveRefreshInFlight) {
            liveRefreshPending = true
            return
        }
        liveRefreshInFlight = true
        val generation = liveTrackingGeneration
        val eventRevision = liveEventRevision
        liveSnapshotJob =
            viewModelScope.launch {
                try {
                    val snapshot = liveStatusSource.fetchActiveSessionsSnapshot(connection)
                    if (snapshot != null &&
                        generation == liveTrackingGeneration &&
                        eventRevision == liveEventRevision &&
                        connection == activeLiveConnection &&
                        liveStatusSource.connectionStatus.value == ConnectionStatus.CONNECTED
                    ) {
                        liveTrackingState = SessionLiveStatusReducer.applySnapshot(liveTrackingState, snapshot)
                        hasAuthoritativeLiveSnapshot = true
                        publishLiveStatuses()
                    }
                } finally {
                    if (generation == liveTrackingGeneration && connection == activeLiveConnection) {
                        liveSnapshotJob = null
                        liveRefreshInFlight = false
                        if (liveRefreshPending) {
                            liveRefreshPending = false
                            requestLiveStatusSnapshot()
                        }
                    }
                }
            }
    }

    private fun publishLiveStatuses() {
        _uiState.update {
            it.copy(
                liveStatuses = liveTrackingState.liveStatuses,
                liveStatusesAuthoritative = hasAuthoritativeLiveSnapshot,
            )
        }
    }

    override fun onCleared() {
        stopLiveStatusTracking()
        super.onCleared()
    }
}
