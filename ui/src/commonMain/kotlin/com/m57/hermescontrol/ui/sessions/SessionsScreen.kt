// Modified from Hy4ri/hermes-mobile for this fork; see NOTICE.

package com.m57.hermescontrol.ui.sessions

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.m57.hermescontrol.AppEnvironment
import com.m57.hermescontrol.ChatScreen
import com.m57.hermescontrol.CronJobsScreen
import com.m57.hermescontrol.NavigationController
import com.m57.hermescontrol.data.local.AuthDefaults
import com.m57.hermescontrol.data.local.rememberPreferencesStore
import com.m57.hermescontrol.data.model.SessionInfo
import com.m57.hermescontrol.data.model.SessionLiveStatus
import com.m57.hermescontrol.data.model.SessionSearchResult
import com.m57.hermescontrol.data.model.SessionTreeItem
import com.m57.hermescontrol.data.model.flattenSessionTree
import com.m57.hermescontrol.data.remote.GatewayConnection
import com.m57.hermescontrol.generated.resources.Res
import com.m57.hermescontrol.generated.resources.action_cancel
import com.m57.hermescontrol.generated.resources.action_delete
import com.m57.hermescontrol.generated.resources.chat_clear_search_desc
import com.m57.hermescontrol.generated.resources.chat_close_search_desc
import com.m57.hermescontrol.generated.resources.content_desc_collapse_automation_group
import com.m57.hermescontrol.generated.resources.content_desc_enter_selection
import com.m57.hermescontrol.generated.resources.content_desc_exit_selection
import com.m57.hermescontrol.generated.resources.content_desc_expand_automation_group
import com.m57.hermescontrol.generated.resources.content_desc_pin_session
import com.m57.hermescontrol.generated.resources.content_desc_unpin_session
import com.m57.hermescontrol.generated.resources.empty_action_start_chat
import com.m57.hermescontrol.generated.resources.history_empty_desc
import com.m57.hermescontrol.generated.resources.history_empty_title
import com.m57.hermescontrol.generated.resources.history_load_more
import com.m57.hermescontrol.generated.resources.history_message_count
import com.m57.hermescontrol.generated.resources.history_untitled
import com.m57.hermescontrol.generated.resources.screen_history
import com.m57.hermescontrol.generated.resources.sessions_action_delete_n
import com.m57.hermescontrol.generated.resources.sessions_action_deselect_all
import com.m57.hermescontrol.generated.resources.sessions_action_prune
import com.m57.hermescontrol.generated.resources.sessions_action_select_all
import com.m57.hermescontrol.generated.resources.sessions_action_unarchive
import com.m57.hermescontrol.generated.resources.sessions_action_unarchive_n
import com.m57.hermescontrol.generated.resources.sessions_automations_empty_desc
import com.m57.hermescontrol.generated.resources.sessions_automations_empty_title
import com.m57.hermescontrol.generated.resources.sessions_bulk_delete_message
import com.m57.hermescontrol.generated.resources.sessions_bulk_delete_title
import com.m57.hermescontrol.generated.resources.sessions_cron_manage
import com.m57.hermescontrol.generated.resources.sessions_delete_message
import com.m57.hermescontrol.generated.resources.sessions_delete_title
import com.m57.hermescontrol.generated.resources.sessions_filter_action
import com.m57.hermescontrol.generated.resources.sessions_filter_chip_excluded
import com.m57.hermescontrol.generated.resources.sessions_filter_chip_min
import com.m57.hermescontrol.generated.resources.sessions_filter_chip_profile
import com.m57.hermescontrol.generated.resources.sessions_filter_chip_project
import com.m57.hermescontrol.generated.resources.sessions_filter_chip_source
import com.m57.hermescontrol.generated.resources.sessions_filter_done
import com.m57.hermescontrol.generated.resources.sessions_filter_min_messages
import com.m57.hermescontrol.generated.resources.sessions_filter_min_messages_placeholder
import com.m57.hermescontrol.generated.resources.sessions_filter_profile
import com.m57.hermescontrol.generated.resources.sessions_filter_profile_placeholder
import com.m57.hermescontrol.generated.resources.sessions_filter_project
import com.m57.hermescontrol.generated.resources.sessions_filter_project_placeholder
import com.m57.hermescontrol.generated.resources.sessions_filter_remove_chip
import com.m57.hermescontrol.generated.resources.sessions_filter_reset_all
import com.m57.hermescontrol.generated.resources.sessions_filter_sort_label
import com.m57.hermescontrol.generated.resources.sessions_filter_source_exclude
import com.m57.hermescontrol.generated.resources.sessions_filter_source_include
import com.m57.hermescontrol.generated.resources.sessions_filter_title
import com.m57.hermescontrol.generated.resources.sessions_fork_indicator
import com.m57.hermescontrol.generated.resources.sessions_live_status_waiting
import com.m57.hermescontrol.generated.resources.sessions_live_status_working
import com.m57.hermescontrol.generated.resources.sessions_prune_confirm
import com.m57.hermescontrol.generated.resources.sessions_prune_days_label
import com.m57.hermescontrol.generated.resources.sessions_prune_desc
import com.m57.hermescontrol.generated.resources.sessions_prune_title
import com.m57.hermescontrol.generated.resources.sessions_search_empty_desc
import com.m57.hermescontrol.generated.resources.sessions_search_empty_title
import com.m57.hermescontrol.generated.resources.sessions_search_match_label
import com.m57.hermescontrol.generated.resources.sessions_search_model_label
import com.m57.hermescontrol.generated.resources.sessions_search_placeholder
import com.m57.hermescontrol.generated.resources.sessions_search_played_at
import com.m57.hermescontrol.generated.resources.sessions_search_results_header
import com.m57.hermescontrol.generated.resources.sessions_section_automation_job
import com.m57.hermescontrol.generated.resources.sessions_section_automation_runs
import com.m57.hermescontrol.generated.resources.sessions_section_automation_unknown
import com.m57.hermescontrol.generated.resources.sessions_section_pinned
import com.m57.hermescontrol.generated.resources.sessions_section_recent
import com.m57.hermescontrol.generated.resources.sessions_sort_created
import com.m57.hermescontrol.generated.resources.sessions_sort_recent
import com.m57.hermescontrol.generated.resources.sessions_stat_messages
import com.m57.hermescontrol.generated.resources.sessions_stat_total
import com.m57.hermescontrol.generated.resources.sessions_tab_archived
import com.m57.hermescontrol.generated.resources.sessions_tab_archived_empty_desc
import com.m57.hermescontrol.generated.resources.sessions_tab_archived_empty_title
import com.m57.hermescontrol.generated.resources.sessions_tab_automations
import com.m57.hermescontrol.generated.resources.sessions_tab_conversations
import com.m57.hermescontrol.theme.LocalHermesStatusColors
import com.m57.hermescontrol.theme.LocalSpacing
import com.m57.hermescontrol.theme.Spacing
import com.m57.hermescontrol.ui.common.EmptyState
import com.m57.hermescontrol.ui.common.ErrorState
import com.m57.hermescontrol.ui.common.HermesScaffold
import com.m57.hermescontrol.ui.common.NavIcon
import com.m57.hermescontrol.ui.common.SearchBar
import com.m57.hermescontrol.ui.common.SkeletonListState
import com.m57.hermescontrol.ui.common.StatCard
import com.m57.hermescontrol.ui.common.StatusBadge
import com.m57.hermescontrol.ui.common.StatusBadgeType
import com.m57.hermescontrol.ui.common.ToastEffect
import com.m57.hermescontrol.ui.common.listItemSpacing
import com.m57.hermescontrol.ui.icons.HermesIcon
import com.m57.hermescontrol.ui.icons.HermesSymbol
import com.m57.hermescontrol.ui.profiles.ProfileProvider
import com.m57.hermescontrol.util.formatMonthDayHourMinute
import com.m57.hermescontrol.util.nowMillis
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import org.jetbrains.compose.resources.stringResource
import kotlin.math.abs

private const val AUTO_LOAD_THRESHOLD = 6

/**
 * Maps a session source string to a Material icon for visual identification.
 */
private fun sourceIcon(source: String?): HermesIcon? =
    when (source?.lowercase()) {
        "telegram", "tg" -> HermesIcon.Send
        "web", "dashboard" -> HermesIcon.Language
        "api", "rest" -> HermesIcon.Code
        "cli", "terminal" -> HermesIcon.Terminal
        "cron" -> HermesIcon.Schedule
        "local" -> HermesIcon.Computer
        else -> null
    }

/**
 * Maps a source string to a label for tooltip / accessibility.
 */
private fun sourceLabel(source: String?): String =
    when (source?.lowercase()) {
        "telegram", "tg" -> "Telegram"
        "web", "dashboard" -> "Web"
        "api", "rest" -> "API"
        "cli", "terminal" -> "CLI"
        "cron" -> "Scheduled"
        "local" -> "Desktop"
        else -> source ?: "Unknown"
    }

/**
 * Builds an annotated string with search term highlighting.
 */
private fun highlightText(
    text: String,
    query: String,
    highlightBackground: Color,
    highlightForeground: Color,
): AnnotatedString =
    buildAnnotatedString {
        if (query.isBlank()) {
            append(text)
            return@buildAnnotatedString
        }
        val lowerText = text.lowercase()
        val lowerQuery = query.lowercase()
        var currentIndex = 0
        while (currentIndex < text.length) {
            val matchIndex = lowerText.indexOf(lowerQuery, currentIndex)
            if (matchIndex == -1) {
                append(text.substring(currentIndex))
                break
            }
            if (matchIndex > currentIndex) {
                append(text.substring(currentIndex, matchIndex))
            }
            withStyle(
                SpanStyle(
                    background = highlightBackground,
                    color = highlightForeground,
                    fontWeight = FontWeight.SemiBold,
                ),
            ) {
                append(text.substring(matchIndex, matchIndex + query.length))
            }
            currentIndex = matchIndex + query.length
        }
    }

/**
 * Converts a backend search hit into a display model WITHOUT faking a title.
 * The backend returns no session name, only a matched `snippet` + metadata, so the
 * card must render the snippet as a match excerpt (never as the title). `title` is
 * deliberately left null so [SearchResultCard] shows the honest "Match" layout.
 */
private fun SessionSearchResult.toSessionInfo(): SessionInfo =
    SessionInfo(
        id = session_id,
        title = null,
        preview = snippet,
        source = source,
        model = model,
        started_at = session_started,
        _lineage_root_id = lineage_root,
        // message_count/status aren't in the search payload; leave null so the
        // search card hides those normal-list affordances.
    )

/**
 * Formats a backend epoch-seconds timestamp into a friendly, local relative/absolute
 * string. Used for search results where the session name is unknown.
 */
private fun formatPlayedAt(epochSeconds: Double?): String? {
    if (epochSeconds == null || epochSeconds <= 0.0) return null
    val playedMillis = (epochSeconds * 1000.0).toLong()
    val diffSec = abs(nowMillis() - playedMillis) / 1000
    return when {
        diffSec < 60 -> "just now"
        diffSec < 3600 -> "${diffSec / 60}m ago"
        diffSec < 86400 -> "${diffSec / 3600}h ago"
        diffSec < 7 * 86400 -> "${diffSec / 86400}d ago"
        else -> formatMonthDayHourMinute(playedMillis)
    }
}

private val searchSnippetJson = Json { isLenient = true }

/**
 * Makes a backend FTS snippet safe to present as prose. Some indexed messages are stored as
 * JSON, so prefer their human-readable text fields rather than rendering the entire payload.
 */
fun cleanSearchSnippet(snippet: String): String {
    val withoutHighlightMarkers = snippet.replace(">>>", "").replace("<<<", "").trim()
    val parsedSnippet =
        // inventory: handled — an unparseable snippet is shown as its raw text
        runCatching { searchSnippetJson.parseToJsonElement(withoutHighlightMarkers) }.getOrNull()
    val displayText = parsedSnippet?.searchText() ?: withoutHighlightMarkers
    return displayText
        .replace(Regex("\\s+"), " ")
        .trim()
}

private fun JsonElement.searchText(): String? =
    when (this) {
        is JsonPrimitive -> {
            contentOrNull?.takeIf(String::isNotBlank)
        }

        is JsonArray -> {
            mapNotNull { it.searchText() }
                .joinToString(" ")
                .takeIf(String::isNotBlank)
        }

        is JsonObject -> {
            val textFieldNames =
                listOf("content", "text", "message", "body", "prompt", "summary", "title")
            val wrapperFieldNames = listOf("data", "result", "payload", "parts")
            textFieldNames
                .firstNotNullOfOrNull { fieldName -> this[fieldName]?.searchText() }
                ?: wrapperFieldNames.firstNotNullOfOrNull { fieldName -> this[fieldName]?.searchText() }
        }
    }

private fun displayedSessions(state: SessionsUiState): List<SessionTreeItem> =
    if (state.isSearchMode) {
        state.searchResults.map { searchResult ->
            val session = searchResult.toSessionInfo().copy(title = state.searchTitles[searchResult.session_id])
            SessionTreeItem(
                session = session,
                depth = 0,
                branchStem = null,
                displayTitle =
                    session.title?.takeIf(String::isNotBlank)
                        ?: session.display_name?.takeIf(String::isNotBlank)
                        ?: session.preview?.takeIf(String::isNotBlank)?.take(80)
                        ?: "Untitled",
            )
        }
    } else {
        flattenSessionTree(state.sessions)
    }

/** Every input read by the cached projection must participate in its remember key. */
@Composable
fun rememberSessionsToDisplay(
    state: SessionsUiState,
    sessionSections: SessionSections,
): List<SessionTreeItem> =
    remember(
        state.isSearchMode,
        state.searchQuery,
        state.searchResults,
        state.searchTitles,
        sessionSections,
    ) {
        if (state.isSearchMode) displayedSessions(state) else sessionSections.pinned + sessionSections.recent
    }

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun SessionsScreen(
    modifier: Modifier = Modifier,
    onOpenDrawer: (() -> Unit)? = null,
    viewModel: SessionsViewModel? = null,
) {
    val gatewayInstanceId =
        AppEnvironment.current.auth.getSelectedProfileId() ?: AuthDefaults.PROFILE_ID
    val preferences = rememberPreferencesStore()
    val screenViewModel =
        viewModel
            ?: androidx.lifecycle.viewmodel.compose.viewModel(
                key = "sessions-$gatewayInstanceId",
            ) {
                SessionsViewModel(
                    profileProvider = ProfileProvider { GatewayConnection.currentProfileName() },
                    preferences = preferences,
                )
            }
    val state by screenViewModel.uiState.collectAsStateWithLifecycle()
    val spacing = LocalSpacing.current
    val statusColors = LocalHermesStatusColors.current
    val primaryContainer = MaterialTheme.colorScheme.primaryContainer
    val onPrimaryContainer = MaterialTheme.colorScheme.onPrimaryContainer

    var pruneDays by remember { mutableStateOf("7") }
    var expandedAutomationGroups by remember { mutableStateOf(emptySet<String>()) }

    val sessionSections =
        remember(state.sessions) {
            buildSessionSections(state.sessions)
        }
    val sessionsToDisplay = rememberSessionsToDisplay(state, sessionSections)

    val hasSelection = state.selectedIds.isNotEmpty()
    val automationRunGroups =
        remember(sessionSections.recent) {
            automationGroups(sessionSections.recent.map { it.session })
        }
    val recentItemsById =
        remember(sessionSections.recent) {
            sessionSections.recent.associateBy { it.session.id }
        }
    val visibleSessionIds =
        remember(sessionsToDisplay) {
            sessionsToDisplay.mapTo(linkedSetOf()) { it.session.id }
        }
    val allVisibleSessionsSelected =
        visibleSessionIds.isNotEmpty() && visibleSessionIds.all { it in state.selectedIds }
    val listPadding =
        PaddingValues(
            start = 12.dp,
            top = 8.dp,
            end = 12.dp,
            bottom = if (hasSelection) 72.dp else 8.dp,
        )

    LaunchedEffect(screenViewModel) {
        screenViewModel.loadSessions()
        screenViewModel.loadStats()
    }
    DisposableEffect(screenViewModel) {
        screenViewModel.startLiveStatusTracking()
        onDispose { screenViewModel.stopLiveStatusTracking() }
    }

    // Toast effect
    ToastEffect(
        toastMessage = state.toastMessage,
        onClearToast = { screenViewModel.clearToast() },
    )

    // Prune dialog
    if (state.showPruneDialog) {
        AlertDialog(
            onDismissRequest = { screenViewModel.hidePruneDialog() },
            title = { Text(stringResource(Res.string.sessions_prune_title)) },
            text = {
                Column {
                    Text(stringResource(Res.string.sessions_prune_desc))
                    Spacer(modifier = Modifier.height(Spacing.md))
                    OutlinedTextField(
                        value = pruneDays,
                        onValueChange = { pruneDays = it.filter { c -> c.isDigit() } },
                        label = { Text(stringResource(Res.string.sessions_prune_days_label)) },
                        placeholder = { Text("7") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions =
                            KeyboardActions(
                                onDone = {
                                    val days = pruneDays.toIntOrNull()
                                    if (days != null && days > 0) screenViewModel.pruneSessions(days)
                                },
                            ),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val days = pruneDays.toIntOrNull()
                        if (days != null && days > 0) screenViewModel.pruneSessions(days)
                    },
                    colors =
                        ButtonDefaults.buttonColors(
                            containerColor = statusColors.error,
                        ),
                ) {
                    Text(stringResource(Res.string.sessions_prune_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { screenViewModel.hidePruneDialog() }) {
                    Text(stringResource(Res.string.action_cancel))
                }
            },
        )
    }

    // Single-session delete confirmation dialog
    if (state.sessionToDeleteConfirm != null) {
        val sessionToDelete = state.sessionToDeleteConfirm
        val sessionTitle =
            state.sessions
                .find { it.id == sessionToDelete }
                ?.title
                ?.takeIf { it.isNotBlank() }
                ?: state.searchTitles[sessionToDelete]?.takeIf(String::isNotBlank)
                ?: state.searchResults
                    .find { it.session_id == sessionToDelete }
                    ?.snippet
                    ?.let(::cleanSearchSnippet)
                    ?.take(80)
                ?: stringResource(Res.string.history_untitled)
        AlertDialog(
            onDismissRequest = { screenViewModel.cancelDeleteSession() },
            title = { Text(stringResource(Res.string.sessions_delete_title)) },
            text = {
                Text(stringResource(Res.string.sessions_delete_message, sessionTitle))
            },
            confirmButton = {
                Button(
                    onClick = { screenViewModel.confirmDeleteSession() },
                    colors =
                        ButtonDefaults.buttonColors(
                            containerColor = statusColors.error,
                        ),
                ) {
                    Text(stringResource(Res.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { screenViewModel.cancelDeleteSession() }) {
                    Text(stringResource(Res.string.action_cancel))
                }
            },
        )
    }

    // Bulk delete confirmation dialog
    if (state.showBulkDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { screenViewModel.cancelBulkDelete() },
            title = { Text(stringResource(Res.string.sessions_bulk_delete_title)) },
            text = {
                Text(
                    stringResource(
                        Res.string.sessions_bulk_delete_message,
                        state.selectedIds.size,
                    ),
                )
            },
            confirmButton = {
                Button(
                    onClick = { screenViewModel.confirmBulkDelete() },
                    colors =
                        ButtonDefaults.buttonColors(
                            containerColor = statusColors.error,
                        ),
                ) {
                    Text(stringResource(Res.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { screenViewModel.cancelBulkDelete() }) {
                    Text(stringResource(Res.string.action_cancel))
                }
            },
        )
    }

    // Filter sheet: search stays visible above; every other control lives here.
    if (state.showFilterSheet) {
        ModalBottomSheet(
            onDismissRequest = { screenViewModel.closeFilterSheet() },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            modifier = Modifier.testTag("sessions_filter_sheet"),
        ) {
            SessionsFilterSheet(
                state = state,
                onSelectSection = { screenViewModel.selectSection(it) },
                onSetSort = { screenViewModel.setSort(it) },
                onToggleSource = { screenViewModel.toggleSourceFilter(it) },
                onToggleExcludedSource = { screenViewModel.toggleExcludedSource(it) },
                onProfileChanged = { screenViewModel.setProfileFilter(it) },
                onCwdPrefixChanged = { screenViewModel.setCwdPrefix(it) },
                onMinMessagesChanged = { screenViewModel.setMinMessages(it) },
                onResetAll = { screenViewModel.resetFilters() },
                onDone = { screenViewModel.closeFilterSheet() },
            )
        }
    }

    // Search lives in the top bar, mirroring chat: the field covers the title,
    // the trailing icon clears a typed query first and closes search when empty.
    // Closing always clears the query, so no hidden filter survives.
    var searchActive by remember { mutableStateOf(false) }

    HermesScaffold(
        title = {
            if (searchActive) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SearchBar(
                        query = state.searchQuery,
                        onQueryChange = { screenViewModel.setSearchQuery(it) },
                        placeholder = stringResource(Res.string.sessions_search_placeholder),
                        modifier = Modifier.weight(1f).testTag("sessions_search_field"),
                    )
                    IconButton(
                        onClick = {
                            if (state.searchQuery.isEmpty()) {
                                searchActive = false
                            } else {
                                screenViewModel.setSearchQuery("")
                            }
                        },
                        modifier = Modifier.testTag("sessions_search_close"),
                    ) {
                        HermesSymbol(
                            icon = HermesIcon.Close,
                            contentDescription =
                                stringResource(
                                    if (state.searchQuery.isEmpty()) {
                                        Res.string.chat_close_search_desc
                                    } else {
                                        Res.string.chat_clear_search_desc
                                    },
                                ),
                        )
                    }
                }
            } else {
                Text(stringResource(Res.string.screen_history))
            }
        },
        navigationIcon = onOpenDrawer?.let { NavIcon.Menu(it) },
        actions = {
            if (!searchActive) {
                IconButton(
                    onClick = { searchActive = true },
                    modifier = Modifier.testTag("sessions_search_open"),
                ) {
                    HermesSymbol(
                        icon = HermesIcon.Search,
                        contentDescription = stringResource(Res.string.sessions_search_placeholder),
                    )
                }
            }
            // Section, sort and source filters live in the sheet; tint marks non-default state.
            val viewModified =
                state.section != HistorySection.CONVERSATIONS ||
                    state.sort != SessionSort.RECENT ||
                    activeFilterChips(state.section, state.filters).isNotEmpty()
            IconButton(
                onClick = { screenViewModel.openFilterSheet() },
                modifier = Modifier.testTag("sessions_filter_button"),
            ) {
                HermesSymbol(
                    icon = HermesIcon.Tune,
                    contentDescription = stringResource(Res.string.sessions_filter_action),
                    tint =
                        if (viewModified) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            LocalContentColor.current
                        },
                )
            }
            IconButton(onClick = { screenViewModel.toggleSelecting() }) {
                HermesSymbol(
                    icon = if (state.isSelecting) HermesIcon.Close else HermesIcon.SelectAll,
                    contentDescription =
                        if (state.isSelecting) {
                            stringResource(Res.string.content_desc_exit_selection)
                        } else {
                            stringResource(Res.string.content_desc_enter_selection)
                        },
                )
            }
        },
        isRefreshing = state.isLoading,
        onRefresh = { screenViewModel.loadSessions() },
        modifier = modifier,
    ) { insets ->
        // Fixed header controls clear the floating bar; lists below scroll in their own
        // containers.
        Column(modifier = Modifier.fillMaxSize()) {
            // ── Active filter chips (only when filters are applied) ──
            // Section tabs, sort and source controls live in the filter sheet.
            val activeChips = activeFilterChips(state.section, state.filters)
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(
                            start = spacing.md,
                            end = spacing.md,
                            top = insets.top + spacing.xs,
                            bottom = spacing.xs,
                        ),
            ) {
                if (activeChips.isNotEmpty()) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                        verticalArrangement = Arrangement.spacedBy(spacing.xs),
                    ) {
                        activeChips.forEach { chip ->
                            val label = filterChipLabel(chip)
                            FilterChip(
                                selected = true,
                                onClick = { screenViewModel.removeFilterChip(chip) },
                                label = { Text(label) },
                                trailingIcon = {
                                    HermesSymbol(
                                        icon = HermesIcon.Close,
                                        contentDescription =
                                            stringResource(Res.string.sessions_filter_remove_chip, label),
                                        size = 16.dp,
                                    )
                                },
                                modifier = Modifier.testTag("filter_chip_${chip.kind}_${chip.value}"),
                            )
                        }
                    }
                }
            }

            // List/state area takes all remaining height below the search bar.
            Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                when {
                    state.isSearchMode -> {
                        Column(modifier = Modifier.fillMaxSize()) {
                            when {
                                state.isSearching && state.searchResults.isEmpty() -> {
                                    SkeletonListState()
                                }

                                state.searchError != null -> {
                                    ErrorState(
                                        failure = state.searchError!!,
                                        onRetry = { screenViewModel.setSearchQuery(state.searchQuery) },
                                    )
                                }

                                state.searchResults.isEmpty() -> {
                                    EmptyState(
                                        title = stringResource(Res.string.sessions_search_empty_title),
                                        subtitle =
                                            stringResource(
                                                Res.string.sessions_search_empty_desc,
                                                state.searchQuery,
                                            ),
                                        icon = HermesIcon.Search,
                                    )
                                }

                                else -> {
                                    Column(modifier = Modifier.fillMaxSize()) {
                                        Text(
                                            text =
                                                stringResource(
                                                    Res.string.sessions_search_results_header,
                                                    state.searchResults.size,
                                                    state.searchQuery,
                                                ),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier =
                                                Modifier
                                                    .fillMaxWidth()
                                                    .padding(
                                                        horizontal = Spacing.md,
                                                        vertical = Spacing.sm,
                                                    ),
                                        )
                                        LazyColumn(
                                            modifier = Modifier.fillMaxSize(),
                                            contentPadding = listPadding,
                                            verticalArrangement = listItemSpacing,
                                        ) {
                                            items(sessionsToDisplay, key = { it.session.id }) { item ->
                                                val session = item.session
                                                SearchResultCard(
                                                    session = session,
                                                    liveStatus = state.liveStatuses[session.id],
                                                    query = state.searchQuery,
                                                    isSelecting = state.isSelecting,
                                                    isSelected = session.id in state.selectedIds,
                                                    isDeleting = session.id in state.deletingSessionIds,
                                                    isUnarchiving = session.id in state.unarchivingSessionIds,
                                                    isPinned = session.pinned == true,
                                                    showUnarchive = state.section == HistorySection.ARCHIVED,
                                                    highlightBackground = primaryContainer,
                                                    highlightForeground = onPrimaryContainer,
                                                    onCardClick = {
                                                        if (state.isSelecting) {
                                                            screenViewModel.toggleSessionSelection(session.id)
                                                        } else {
                                                            NavigationController.queuePendingSession(
                                                                sessionId = session.id,
                                                                profileId = gatewayInstanceId,
                                                            )
                                                            NavigationController.navigateTo(ChatScreen)
                                                        }
                                                    },
                                                    onCardLongClick = {
                                                        if (!state.isSelecting) {
                                                            screenViewModel.toggleSelecting()
                                                            screenViewModel.toggleSessionSelection(session.id)
                                                        }
                                                    },
                                                    onToggleSelection = {
                                                        screenViewModel.toggleSessionSelection(
                                                            session.id,
                                                        )
                                                    },
                                                    onTogglePin = {
                                                        screenViewModel.toggleSessionPin(session)
                                                    },
                                                    onUnarchive = {
                                                        screenViewModel.unarchiveSession(session.id)
                                                    },
                                                    onDelete = { screenViewModel.requestDeleteSession(session.id) },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    state.isLoading && state.sessions.isEmpty() -> {
                        SkeletonListState()
                    }

                    state.errorMessage != null -> {
                        ErrorState(
                            failure = state.errorMessage!!,
                            onRetry = { screenViewModel.loadSessions() },
                        )
                    }

                    state.sessions.isEmpty() -> {
                        val isAutomations = state.section == HistorySection.AUTOMATIONS
                        val isArchived = state.section == HistorySection.ARCHIVED
                        EmptyState(
                            title =
                                stringResource(
                                    when {
                                        isArchived -> Res.string.sessions_tab_archived_empty_title
                                        isAutomations -> Res.string.sessions_automations_empty_title
                                        else -> Res.string.history_empty_title
                                    },
                                ),
                            subtitle =
                                stringResource(
                                    when {
                                        isArchived -> Res.string.sessions_tab_archived_empty_desc
                                        isAutomations -> Res.string.sessions_automations_empty_desc
                                        else -> Res.string.history_empty_desc
                                    },
                                ),
                            icon = HermesIcon.History,
                            // Automation runs are started by the scheduler, never from chat.
                            actionLabel =
                                if (isAutomations || isArchived) {
                                    null
                                } else {
                                    stringResource(Res.string.empty_action_start_chat)
                                },
                            onAction = { NavigationController.navigateTo(ChatScreen) },
                        )
                    }

                    else -> {
                        Column(modifier = Modifier.fillMaxSize()) {
                            // The stats and prune APIs are global, so only show them alongside
                            // Conversations where they cannot be mistaken for automation totals.
                            if (state.section.showsGlobalStats) {
                                Row(
                                    modifier =
                                        Modifier
                                            .fillMaxWidth()
                                            .height(IntrinsicSize.Max)
                                            .padding(horizontal = Spacing.md, vertical = Spacing.sm),
                                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                                ) {
                                    StatCard(
                                        label = stringResource(Res.string.sessions_stat_total),
                                        value = if (state.isLoadingStats) "…" else state.stats.total.toString(),
                                        icon = HermesIcon.History,
                                        modifier = Modifier.weight(1f).fillMaxHeight(),
                                    )
                                    StatCard(
                                        label = stringResource(Res.string.sessions_stat_messages),
                                        value = if (state.isLoadingStats) "…" else state.stats.messages.toString(),
                                        icon = HermesIcon.CheckCircle,
                                        accentColor = statusColors.success,
                                        modifier = Modifier.weight(1f).fillMaxHeight(),
                                    )
                                    Card(
                                        modifier = Modifier.weight(1f).fillMaxHeight(),
                                        colors =
                                            CardDefaults.cardColors(
                                                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                            ),
                                        onClick = { screenViewModel.showPruneDialog() },
                                    ) {
                                        Box(
                                            modifier = Modifier.fillMaxSize().padding(Spacing.md),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                                HermesSymbol(
                                                    icon = HermesIcon.DeleteSweep,
                                                    contentDescription = null,
                                                    tint = statusColors.warning,
                                                    size = 20.dp,
                                                )
                                                Spacer(modifier = Modifier.height(Spacing.xs))
                                                Text(
                                                    text = stringResource(Res.string.sessions_action_prune),
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = statusColors.warning,
                                                    fontWeight = FontWeight.SemiBold,
                                                )
                                            }
                                        }
                                    }
                                }
                                val statsError = state.statsError
                                if (statsError != null) {
                                    Text(
                                        text = statsError,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = statusColors.error,
                                        modifier = Modifier.padding(horizontal = Spacing.md),
                                    )
                                }
                            }

                            // ── Session list ────────────────────────────────────
                            val listState = rememberLazyListState()
                            val nearListEnd by remember {
                                derivedStateOf {
                                    val layout = listState.layoutInfo
                                    val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index ?: -1
                                    lastVisible >= 0 &&
                                        lastVisible >= layout.totalItemsCount - AUTO_LOAD_THRESHOLD
                                }
                            }
                            LaunchedEffect(
                                nearListEnd,
                                state.isLoadingMore,
                                state.hasMore,
                                state.isSearchMode,
                            ) {
                                if (nearListEnd && !state.isLoadingMore && state.hasMore && !state.isSearchMode) {
                                    screenViewModel.loadMore()
                                }
                            }
                            val sessionRow: @Composable (SessionTreeItem) -> Unit = { item ->
                                val session = item.session
                                SessionCard(
                                    session = session,
                                    liveStatus = state.liveStatuses[session.id],
                                    liveStatusesAuthoritative = state.liveStatusesAuthoritative,
                                    displayTitle = item.displayTitle,
                                    isFork = item.isFork,
                                    forkDepth = item.forkDepth,
                                    query = state.searchQuery,
                                    isSelecting = state.isSelecting,
                                    isSelected = session.id in state.selectedIds,
                                    isDeleting = session.id in state.deletingSessionIds,
                                    isUnarchiving = session.id in state.unarchivingSessionIds,
                                    isPinned = session.pinned == true,
                                    showUnarchive = state.section == HistorySection.ARCHIVED,
                                    highlightBackground = primaryContainer,
                                    highlightForeground = onPrimaryContainer,
                                    onCardClick = {
                                        if (state.isSelecting) {
                                            screenViewModel.toggleSessionSelection(session.id)
                                        } else {
                                            NavigationController.queuePendingSession(
                                                sessionId = session.id,
                                                profileId = gatewayInstanceId,
                                            )
                                            NavigationController.navigateTo(ChatScreen)
                                        }
                                    },
                                    onCardLongClick = {
                                        if (!state.isSelecting) {
                                            screenViewModel.toggleSelecting()
                                            screenViewModel.toggleSessionSelection(session.id)
                                        }
                                    },
                                    onToggleSelection = {
                                        screenViewModel.toggleSessionSelection(session.id)
                                    },
                                    onTogglePin = { screenViewModel.toggleSessionPin(session) },
                                    onUnarchive = { screenViewModel.unarchiveSession(session.id) },
                                    onDelete = { screenViewModel.requestDeleteSession(session.id) },
                                )
                            }
                            LazyColumn(
                                state = listState,
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = listPadding,
                                verticalArrangement = listItemSpacing,
                            ) {
                                if (state.section == HistorySection.AUTOMATIONS) {
                                    item(key = "cron_management_link") {
                                        Row(
                                            modifier =
                                                Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = spacing.xs),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            OutlinedButton(
                                                onClick = {
                                                    NavigationController.pushTo(CronJobsScreen)
                                                },
                                                modifier = Modifier.testTag("sessions_cron_manage_link"),
                                            ) {
                                                HermesSymbol(
                                                    icon = HermesIcon.Schedule,
                                                    contentDescription = null,
                                                    size = 18.dp,
                                                )
                                                Spacer(modifier = Modifier.width(spacing.xs))
                                                Text(stringResource(Res.string.sessions_cron_manage))
                                            }
                                        }
                                    }
                                }
                                if (sessionSections.pinned.isNotEmpty()) {
                                    item(key = "pinned_sessions_header") {
                                        SessionSectionHeader(
                                            title =
                                                stringResource(
                                                    Res.string.sessions_section_pinned,
                                                ),
                                            icon = HermesIcon.PushPin,
                                        )
                                    }
                                    items(
                                        items = sessionSections.pinned,
                                        key = { "pinned_${it.session.id}" },
                                    ) { item ->
                                        sessionRow(item)
                                    }
                                    if (sessionSections.recent.isNotEmpty()) {
                                        item(key = "recent_sessions_header") {
                                            SessionSectionHeader(
                                                title =
                                                    stringResource(
                                                        Res.string.sessions_section_recent,
                                                    ),
                                                icon = HermesIcon.History,
                                            )
                                        }
                                    }
                                }
                                if (state.section == HistorySection.AUTOMATIONS) {
                                    automationRunGroups.forEach { group ->
                                        val expanded = group.key in expandedAutomationGroups
                                        item(key = "automation_group_${group.key}") {
                                            AutomationGroupHeader(
                                                group = group,
                                                expanded = expanded,
                                                onToggle = {
                                                    expandedAutomationGroups =
                                                        if (expanded) {
                                                            expandedAutomationGroups - group.key
                                                        } else {
                                                            expandedAutomationGroups + group.key
                                                        }
                                                },
                                            )
                                        }
                                        if (expanded) {
                                            items(
                                                items = group.sessions,
                                                key = { "automation_${it.id}" },
                                            ) { session ->
                                                recentItemsById[session.id]?.let { sessionRow(it) }
                                            }
                                        }
                                    }
                                } else {
                                    items(
                                        items = sessionSections.recent,
                                        key = { it.session.id },
                                    ) { item ->
                                        sessionRow(item)
                                    }
                                }

                                // Load more
                                if (state.hasMore || state.isLoadingMore) {
                                    item {
                                        Box(
                                            modifier =
                                                Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = Spacing.sm),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            if (state.isLoadingMore) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(24.dp),
                                                    strokeWidth = 2.dp,
                                                )
                                            } else {
                                                Text(
                                                    text = stringResource(Res.string.history_load_more),
                                                    style = MaterialTheme.typography.labelLarge,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    modifier =
                                                        Modifier
                                                            .testTag("load_more_sessions")
                                                            .clickable(role = Role.Button) {
                                                                screenViewModel.loadMore()
                                                            },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // ── Bulk action toolbar (animated) ──────────────────────────────────
        AnimatedVisibility(
            visible = state.isSelecting && hasSelection,
            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.BottomCenter,
            ) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shadowElevation = 8.dp,
                    tonalElevation = 4.dp,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = Spacing.md, vertical = Spacing.sm),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // Select all / deselect
                        OutlinedButton(
                            onClick = {
                                if (allVisibleSessionsSelected) {
                                    screenViewModel.clearSelection()
                                } else {
                                    screenViewModel.selectAll(visibleSessionIds)
                                }
                            },
                        ) {
                            HermesSymbol(
                                icon =
                                    if (allVisibleSessionsSelected) {
                                        HermesIcon.Close
                                    } else {
                                        HermesIcon.SelectAll
                                    },
                                contentDescription = null,
                                size = 18.dp,
                            )
                            Spacer(modifier = Modifier.width(Spacing.xs))
                            Text(
                                if (allVisibleSessionsSelected) {
                                    stringResource(Res.string.sessions_action_deselect_all)
                                } else {
                                    stringResource(Res.string.sessions_action_select_all)
                                },
                            )
                        }

                        // Unarchive selected (Archived tab only)
                        if (state.section == HistorySection.ARCHIVED) {
                            OutlinedButton(
                                onClick = { screenViewModel.unarchiveSelected() },
                                enabled = !state.isDeletingBulk,
                                modifier = Modifier.testTag("sessions_bulk_unarchive"),
                            ) {
                                HermesSymbol(
                                    icon = HermesIcon.Update,
                                    contentDescription = null,
                                    size = 18.dp,
                                )
                                Spacer(modifier = Modifier.width(Spacing.xs))
                                Text(
                                    stringResource(
                                        Res.string.sessions_action_unarchive_n,
                                        state.selectedIds.size,
                                    ),
                                )
                            }
                        }

                        // Delete selected
                        Button(
                            onClick = { screenViewModel.requestBulkDelete() },
                            enabled = !state.isDeletingBulk,
                            colors =
                                ButtonDefaults.buttonColors(
                                    containerColor = statusColors.error,
                                ),
                        ) {
                            if (state.isDeletingBulk) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = statusColors.onError,
                                )
                            } else {
                                HermesSymbol(
                                    icon = HermesIcon.Delete,
                                    contentDescription = null,
                                    size = 18.dp,
                                )
                            }
                            Spacer(modifier = Modifier.width(Spacing.xs))
                            Text(
                                stringResource(
                                    Res.string.sessions_action_delete_n,
                                    state.selectedIds.size,
                                ),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SessionSectionHeader(
    title: String,
    icon: HermesIcon,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.xs, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        HermesSymbol(
            icon = icon,
            contentDescription = null,
            size = 16.dp,
            tint = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/**
 * Collapsible header for one automation job's runs. The job identity comes from the run ID,
 * so a renamed or duplicated job title never merges or splits groups.
 */
@Composable
private fun AutomationGroupHeader(
    group: AutomationSessionGroup,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val spacing = LocalSpacing.current
    val expandLabel =
        stringResource(
            if (expanded) {
                Res.string.content_desc_collapse_automation_group
            } else {
                Res.string.content_desc_expand_automation_group
            },
        )
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .testTag("automation_group_${group.key}")
                .clickable(onClickLabel = expandLabel, role = Role.Button, onClick = onToggle)
                .padding(horizontal = 4.dp, vertical = spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HermesSymbol(
            icon =
                if (expanded) {
                    HermesIcon.KeyboardArrowDown
                } else {
                    HermesIcon.KeyboardArrowRight
                },
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            size = 20.dp,
        )
        Spacer(modifier = Modifier.width(spacing.sm))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text =
                    group.title
                        ?: group.jobId?.let {
                            stringResource(Res.string.sessions_section_automation_job, it)
                        }
                        ?: stringResource(Res.string.sessions_section_automation_unknown),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text =
                    stringResource(
                        Res.string.sessions_section_automation_runs,
                        group.sessions.size,
                    ),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SessionPinButton(
    sessionId: String,
    isPinned: Boolean,
    onClick: () -> Unit,
) {
    IconButton(
        onClick = onClick,
        modifier =
            Modifier
                .size(32.dp)
                .testTag("session_pin_$sessionId"),
    ) {
        HermesSymbol(
            icon =
                if (isPinned) {
                    HermesIcon.PushPin
                } else {
                    HermesIcon.PushPin
                },
            contentDescription =
                stringResource(
                    if (isPinned) {
                        Res.string.content_desc_unpin_session
                    } else {
                        Res.string.content_desc_pin_session
                    },
                ),
            size = 16.dp,
            tint =
                if (isPinned) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
        )
    }
}

fun isSessionActive(
    liveStatus: SessionLiveStatus?,
    liveStatusesAuthoritative: Boolean,
    persistedStatus: String?,
): Boolean {
    if (liveStatus != null) return true
    if (liveStatusesAuthoritative) return false
    return persistedStatus.equals("active", ignoreCase = true) ||
        persistedStatus.equals("streaming", ignoreCase = true)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SessionCard(
    session: com.m57.hermescontrol.data.model.SessionInfo,
    liveStatus: SessionLiveStatus?,
    liveStatusesAuthoritative: Boolean,
    displayTitle: String,
    isFork: Boolean,
    forkDepth: Int,
    query: String,
    isSelecting: Boolean,
    isSelected: Boolean,
    isDeleting: Boolean,
    isUnarchiving: Boolean,
    isPinned: Boolean,
    showUnarchive: Boolean,
    highlightBackground: Color,
    highlightForeground: Color,
    onCardClick: () -> Unit,
    onCardLongClick: () -> Unit,
    onToggleSelection: () -> Unit,
    onTogglePin: () -> Unit,
    onUnarchive: () -> Unit,
    onDelete: () -> Unit,
) {
    val spacing = LocalSpacing.current
    val statusColors = LocalHermesStatusColors.current
    val isActive = isSessionActive(liveStatus, liveStatusesAuthoritative, session.status)
    val srcIcon = sourceIcon(session.source)

    Card(
        modifier =
            Modifier
                .fillMaxWidth()
                .testTag("session_card_${session.id}")
                .combinedClickable(
                    onClick = onCardClick,
                    onLongClick = onCardLongClick,
                ),
        colors =
            CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
            ),
        border =
            if (isActive && !isSelecting) {
                BorderStroke(
                    2.dp,
                    if (liveStatus == SessionLiveStatus.WAITING) statusColors.info else statusColors.success,
                )
            } else if (isSelected) {
                BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
            } else {
                null
            },
    ) {
        Row(
            modifier = Modifier.padding(Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Checkbox in select mode
            if (isSelecting) {
                Checkbox(
                    checked = isSelected,
                    onCheckedChange = { onToggleSelection() },
                    modifier = Modifier.testTag("session_checkbox_${session.id}"),
                )
                Spacer(modifier = Modifier.width(Spacing.sm))
            }

            if (isFork && forkDepth > 0 && !isSelecting) {
                HermesSymbol(
                    icon = HermesIcon.CallSplit,
                    contentDescription =
                        stringResource(
                            Res.string.sessions_fork_indicator,
                            forkDepth,
                        ),
                    tint = MaterialTheme.colorScheme.primary,
                    size = 16.dp,
                )
                Spacer(modifier = Modifier.width(Spacing.xs))
                Text(
                    text = forkDepth.toString(),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(modifier = Modifier.width(Spacing.sm))
            }

            // Source icon
            if (srcIcon != null && !isSelecting) {
                HermesSymbol(
                    icon = srcIcon,
                    contentDescription = sourceLabel(session.source),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    size = 18.dp,
                )
                Spacer(modifier = Modifier.width(Spacing.sm))
            }

            // Main content
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text =
                        if (query.isNotBlank()) {
                            highlightText(displayTitle, query, highlightBackground, highlightForeground)
                        } else {
                            AnnotatedString(displayTitle)
                        },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                Spacer(modifier = Modifier.height(Spacing.xs))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(Res.string.history_message_count, session.message_count ?: 0),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val sessionStatus = session.status
                    if (!sessionStatus.isNullOrBlank()) {
                        Spacer(modifier = Modifier.width(Spacing.sm))
                        StatusBadge(
                            text = sessionStatus,
                            status = if (isActive) StatusBadgeType.SUCCESS else StatusBadgeType.NEUTRAL,
                        )
                    }
                    if (liveStatus != null) {
                        Spacer(modifier = Modifier.width(spacing.sm))
                        LiveStatusBadge(liveStatus)
                    }
                }
            }

            // Action buttons (not in select mode)
            if (!isSelecting) {
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    if (showUnarchive) {
                        if (isUnarchiving) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            IconButton(
                                onClick = onUnarchive,
                                modifier =
                                    Modifier
                                        .size(32.dp)
                                        .testTag("session_unarchive_${session.id}"),
                            ) {
                                HermesSymbol(
                                    icon = HermesIcon.Update,
                                    contentDescription = stringResource(Res.string.sessions_action_unarchive),
                                    size = 16.dp,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                    SessionPinButton(
                        sessionId = session.id,
                        isPinned = isPinned,
                        onClick = onTogglePin,
                    )
                    // Delete
                    if (isDeleting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                        )
                    } else {
                        IconButton(
                            onClick = onDelete,
                            modifier = Modifier.size(32.dp),
                        ) {
                            HermesSymbol(
                                icon = HermesIcon.Delete,
                                contentDescription = stringResource(Res.string.action_delete),
                                size = 16.dp,
                                tint = statusColors.error,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveStatusBadge(status: SessionLiveStatus) {
    val label =
        stringResource(
            when (status) {
                SessionLiveStatus.WORKING -> Res.string.sessions_live_status_working
                SessionLiveStatus.WAITING -> Res.string.sessions_live_status_waiting
            },
        )
    StatusBadge(
        text = label,
        status =
            when (status) {
                SessionLiveStatus.WORKING -> StatusBadgeType.SUCCESS
                SessionLiveStatus.WAITING -> StatusBadgeType.INFO
            },
    )
}

/**
 * Search-result card. The backend search payload has no session title, so this card is
 * honest about it: it shows a "Match" label + the highlighted snippet as the body, plus
 * source / model / played-at metadata chips. It never presents the snippet as a name.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun SearchResultCard(
    session: com.m57.hermescontrol.data.model.SessionInfo,
    liveStatus: SessionLiveStatus?,
    query: String,
    isSelecting: Boolean,
    isSelected: Boolean,
    isDeleting: Boolean,
    isUnarchiving: Boolean,
    isPinned: Boolean,
    showUnarchive: Boolean,
    highlightBackground: Color,
    highlightForeground: Color,
    onCardClick: () -> Unit,
    onCardLongClick: () -> Unit,
    onToggleSelection: () -> Unit,
    onTogglePin: () -> Unit,
    onUnarchive: () -> Unit,
    onDelete: () -> Unit,
) {
    val spacing = LocalSpacing.current
    val statusColors = LocalHermesStatusColors.current
    val snippet = session.preview?.takeIf { it.isNotBlank() } ?: stringResource(Res.string.history_untitled)
    val cleanSnippet = cleanSearchSnippet(snippet)
    val playedAt = formatPlayedAt(session.started_at)

    Card(
        modifier =
            Modifier
                .fillMaxWidth()
                .testTag("session_card_${session.id}")
                .combinedClickable(
                    onClick = onCardClick,
                    onLongClick = onCardLongClick,
                ),
        colors =
            CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
            ),
        border =
            if (isSelected) {
                BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
            } else if (liveStatus != null) {
                BorderStroke(
                    2.dp,
                    if (liveStatus == SessionLiveStatus.WAITING) statusColors.info else statusColors.success,
                )
            } else {
                null
            },
    ) {
        Row(
            modifier = Modifier.padding(Spacing.sm),
            verticalAlignment = Alignment.Top,
        ) {
            // Checkbox in select mode
            if (isSelecting) {
                Checkbox(
                    checked = isSelected,
                    onCheckedChange = { onToggleSelection() },
                    modifier = Modifier.testTag("session_checkbox_${session.id}"),
                )
                Spacer(modifier = Modifier.width(Spacing.sm))
            }

            Column(modifier = Modifier.weight(1f)) {
                // Header row: "Match" label + source icon
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    val srcIcon = sourceIcon(session.source)
                    if (srcIcon != null && !isSelecting) {
                        HermesSymbol(
                            icon = srcIcon,
                            contentDescription = sourceLabel(session.source),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            size = 16.dp,
                        )
                    }
                    Text(
                        text = stringResource(Res.string.sessions_search_match_label),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    if (!session.id.isNullOrBlank()) {
                        Text(
                            text = "· ${session.id.take(8)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(Spacing.xs))

                // Locally confirmed renames are titles; legacy snippets remain excerpts.
                session.title?.takeIf(String::isNotBlank)?.let { title ->
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(spacing.xs))
                }

                // The matched snippet, highlighted — shown as the body, NOT as a title.
                Text(
                    text = highlightText(cleanSnippet, query, highlightBackground, highlightForeground),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )

                Spacer(modifier = Modifier.height(Spacing.xs))

                // Metadata chips row
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    if (liveStatus != null) {
                        LiveStatusBadge(liveStatus)
                    }
                    session.source?.let { src ->
                        StatusBadge(
                            text = sourceLabel(src),
                            status = StatusBadgeType.NEUTRAL,
                        )
                    }
                    session.model?.let { mdl ->
                        StatusBadge(
                            text = stringResource(Res.string.sessions_search_model_label) + ": " + mdl,
                            status = StatusBadgeType.INFO,
                        )
                    }
                    playedAt?.let { time ->
                        StatusBadge(
                            text = stringResource(Res.string.sessions_search_played_at, time),
                            status = StatusBadgeType.NEUTRAL,
                        )
                    }
                }
            }

            // Action buttons (not in select mode)
            if (!isSelecting) {
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    if (showUnarchive) {
                        if (isUnarchiving) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            IconButton(
                                onClick = onUnarchive,
                                modifier =
                                    Modifier
                                        .size(32.dp)
                                        .testTag("session_unarchive_${session.id}"),
                            ) {
                                HermesSymbol(
                                    icon = HermesIcon.Update,
                                    contentDescription = stringResource(Res.string.sessions_action_unarchive),
                                    size = 16.dp,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                    SessionPinButton(
                        sessionId = session.id,
                        isPinned = isPinned,
                        onClick = onTogglePin,
                    )
                    if (isDeleting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                        )
                    } else {
                        IconButton(
                            onClick = onDelete,
                            modifier = Modifier.size(32.dp),
                        ) {
                            HermesSymbol(
                                icon = HermesIcon.Delete,
                                contentDescription = stringResource(Res.string.action_delete),
                                size = 16.dp,
                                tint = statusColors.error,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun filterChipLabel(chip: ActiveFilterChip): String =
    when (chip.kind) {
        SessionFilterKind.SOURCE -> stringResource(Res.string.sessions_filter_chip_source, chip.value)
        SessionFilterKind.EXCLUDED_SOURCE ->
            stringResource(Res.string.sessions_filter_chip_excluded, chip.value)
        SessionFilterKind.PROFILE -> stringResource(Res.string.sessions_filter_chip_profile, chip.value)
        SessionFilterKind.CWD_PREFIX ->
            stringResource(Res.string.sessions_filter_chip_project, chip.value)
        SessionFilterKind.MIN_MESSAGES ->
            stringResource(Res.string.sessions_filter_chip_min, chip.value)
    }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SessionsFilterSheet(
    state: SessionsUiState,
    onSelectSection: (HistorySection) -> Unit,
    onSetSort: (SessionSort) -> Unit,
    onToggleSource: (String) -> Unit,
    onToggleExcludedSource: (String) -> Unit,
    onProfileChanged: (String?) -> Unit,
    onCwdPrefixChanged: (String) -> Unit,
    onMinMessagesChanged: (Int) -> Unit,
    onResetAll: () -> Unit,
    onDone: () -> Unit,
) {
    val spacing = LocalSpacing.current
    // Chips come from the server's per-source stats, plus any source already
    // named by a filter so an active chip never disappears from the sheet.
    val sourceOptions =
        (state.stats.bySource.keys + state.filters.sources + state.filters.excludedSources)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .sorted()
    var minMessagesText by remember(state.filters.minMessages) {
        mutableStateOf(if (state.filters.minMessages > 0) state.filters.minMessages.toString() else "")
    }
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.md)
                .padding(bottom = spacing.lg),
        verticalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        Text(
            text = stringResource(Res.string.sessions_filter_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            verticalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            FilterChip(
                selected = state.section == HistorySection.CONVERSATIONS,
                onClick = { onSelectSection(HistorySection.CONVERSATIONS) },
                label = { Text(stringResource(Res.string.sessions_tab_conversations)) },
                modifier = Modifier.testTag("history_tab_conversations"),
            )
            FilterChip(
                selected = state.section == HistorySection.AUTOMATIONS,
                onClick = { onSelectSection(HistorySection.AUTOMATIONS) },
                label = { Text(stringResource(Res.string.sessions_tab_automations)) },
                modifier = Modifier.testTag("history_tab_automations"),
            )
            FilterChip(
                selected = state.section == HistorySection.ARCHIVED,
                onClick = { onSelectSection(HistorySection.ARCHIVED) },
                label = { Text(stringResource(Res.string.sessions_tab_archived)) },
                modifier = Modifier.testTag("history_tab_archived"),
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            Text(
                text = stringResource(Res.string.sessions_filter_sort_label),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FilterChip(
                selected = state.sort == SessionSort.RECENT,
                onClick = { onSetSort(SessionSort.RECENT) },
                label = { Text(stringResource(Res.string.sessions_sort_recent)) },
                modifier = Modifier.testTag("sessions_sort_recent"),
            )
            FilterChip(
                selected = state.sort == SessionSort.CREATED,
                onClick = { onSetSort(SessionSort.CREATED) },
                label = { Text(stringResource(Res.string.sessions_sort_created)) },
                modifier = Modifier.testTag("sessions_sort_created"),
            )
        }
        if (state.section.supportsSourceFilters) {
            Text(
                text = stringResource(Res.string.sessions_filter_source_include),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                verticalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
                sourceOptions.forEach { source ->
                    SourceFilterChip(
                        source = source,
                        count = state.stats.bySource[source],
                        selected = source in state.filters.sources,
                        onClick = { onToggleSource(source) },
                        testTag = "filter_include_$source",
                    )
                }
            }
            Text(
                text = stringResource(Res.string.sessions_filter_source_exclude),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                verticalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
                sourceOptions.forEach { source ->
                    SourceFilterChip(
                        source = source,
                        count = null,
                        selected = source in state.filters.excludedSources,
                        onClick = { onToggleExcludedSource(source) },
                        testTag = "filter_exclude_$source",
                    )
                }
            }
        }
        OutlinedTextField(
            value = state.filters.profile.orEmpty(),
            onValueChange = { onProfileChanged(it.takeIf(String::isNotBlank)) },
            label = { Text(stringResource(Res.string.sessions_filter_profile)) },
            placeholder = { Text(stringResource(Res.string.sessions_filter_profile_placeholder)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("filter_profile"),
        )
        OutlinedTextField(
            value = state.filters.cwdPrefix,
            onValueChange = onCwdPrefixChanged,
            label = { Text(stringResource(Res.string.sessions_filter_project)) },
            placeholder = { Text(stringResource(Res.string.sessions_filter_project_placeholder)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("filter_project"),
        )
        OutlinedTextField(
            value = minMessagesText,
            onValueChange = { value ->
                val digits = value.filter { it.isDigit() }
                minMessagesText = digits
                onMinMessagesChanged(digits.toIntOrNull() ?: 0)
            },
            label = { Text(stringResource(Res.string.sessions_filter_min_messages)) },
            placeholder = { Text(stringResource(Res.string.sessions_filter_min_messages_placeholder)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth().testTag("filter_min_messages"),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(
                onClick = onResetAll,
                modifier = Modifier.testTag("filter_sheet_reset_all"),
            ) {
                Text(stringResource(Res.string.sessions_filter_reset_all))
            }
            Button(onClick = onDone) {
                Text(stringResource(Res.string.sessions_filter_done))
            }
        }
    }
}

/** One source chip: icon, friendly label and (include row only) the server's session count. */
@Composable
private fun SourceFilterChip(
    source: String,
    count: Int?,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                sourceIcon(source)?.let { icon ->
                    HermesSymbol(
                        icon = icon,
                        contentDescription = null,
                        size = 16.dp,
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                }
                Text(
                    text =
                        if (count != null) {
                            "${sourceLabel(source)} · $count"
                        } else {
                            sourceLabel(source)
                        },
                )
            }
        },
        modifier = Modifier.testTag(testTag),
    )
}
