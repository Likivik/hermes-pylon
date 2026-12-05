package com.m57.hermescontrol.ui.skills

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.m57.hermescontrol.data.model.HubSkill
import com.m57.hermescontrol.data.model.Skill
import com.m57.hermescontrol.generated.resources.Res
import com.m57.hermescontrol.generated.resources.action_cancel
import com.m57.hermescontrol.generated.resources.action_clear
import com.m57.hermescontrol.generated.resources.action_discard
import com.m57.hermescontrol.generated.resources.content_desc_edit_skill
import com.m57.hermescontrol.generated.resources.content_desc_save_changes
import com.m57.hermescontrol.generated.resources.content_desc_uninstall_skill
import com.m57.hermescontrol.generated.resources.content_desc_update_skills_hub
import com.m57.hermescontrol.generated.resources.detail_dialog_category
import com.m57.hermescontrol.generated.resources.detail_dialog_description
import com.m57.hermescontrol.generated.resources.detail_dialog_source
import com.m57.hermescontrol.generated.resources.detail_dialog_tags
import com.m57.hermescontrol.generated.resources.detail_dialog_trust_level
import com.m57.hermescontrol.generated.resources.empty_action_browse_hub
import com.m57.hermescontrol.generated.resources.skills_category_all
import com.m57.hermescontrol.generated.resources.skills_content_placeholder
import com.m57.hermescontrol.generated.resources.skills_discard_message
import com.m57.hermescontrol.generated.resources.skills_discard_title
import com.m57.hermescontrol.generated.resources.skills_edit_title
import com.m57.hermescontrol.generated.resources.skills_empty_message
import com.m57.hermescontrol.generated.resources.skills_hub_empty_results
import com.m57.hermescontrol.generated.resources.skills_hub_install
import com.m57.hermescontrol.generated.resources.skills_hub_search_button
import com.m57.hermescontrol.generated.resources.skills_hub_search_hint
import com.m57.hermescontrol.generated.resources.skills_hub_search_placeholder
import com.m57.hermescontrol.generated.resources.skills_mode_hub
import com.m57.hermescontrol.generated.resources.skills_mode_installed
import com.m57.hermescontrol.generated.resources.skills_preview_empty
import com.m57.hermescontrol.generated.resources.skills_preview_title
import com.m57.hermescontrol.generated.resources.skills_screen_title
import com.m57.hermescontrol.generated.resources.skills_search_placeholder
import com.m57.hermescontrol.generated.resources.skills_source_all
import com.m57.hermescontrol.theme.LocalHermesStatusColors
import com.m57.hermescontrol.theme.LocalPylonType
import com.m57.hermescontrol.theme.Spacing
import com.m57.hermescontrol.ui.common.DetailDialog
import com.m57.hermescontrol.ui.common.DetailRow
import com.m57.hermescontrol.ui.common.EmptyState
import com.m57.hermescontrol.ui.common.ErrorState
import com.m57.hermescontrol.ui.common.FilterChipRow
import com.m57.hermescontrol.ui.common.HermesListItem
import com.m57.hermescontrol.ui.common.HermesScaffold
import com.m57.hermescontrol.ui.common.LoadingState
import com.m57.hermescontrol.ui.common.NavIcon
import com.m57.hermescontrol.ui.common.SearchBar
import com.m57.hermescontrol.ui.common.SkeletonListState
import com.m57.hermescontrol.ui.common.ToastEffect
import com.m57.hermescontrol.ui.common.listItemSpacing
import com.m57.hermescontrol.ui.common.toDetailRows
import com.m57.hermescontrol.ui.icons.HermesIcon
import com.m57.hermescontrol.ui.icons.HermesSymbol
import org.jetbrains.compose.resources.stringResource

const val CATEGORY_ALL = "All"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SkillsRoute(
    modifier: Modifier = Modifier,
    onOpenDrawer: () -> Unit = {},
    viewModel: SkillsViewModel = viewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { viewModel.loadSkills() }

    ToastEffect(toastMessage = state.toastMessage, onClearToast = viewModel::clearToast)

    SkillsScreen(
        state = state,
        modifier = modifier,
        onOpenDrawer = onOpenDrawer,
        onRefresh = viewModel::loadSkills,
        onSearchHub = viewModel::searchHub,
        onUpdateFromHub = viewModel::updateSkillsFromHub,
        onSetViewMode = viewModel::setViewMode,
        onToggle = viewModel::toggleSkill,
        onEdit = viewModel::loadSkillContent,
        onUninstall = viewModel::uninstallSkill,
        onSetSourceFilter = viewModel::setSourceFilter,
        onHubQueryChange = viewModel::setHubQuery,
        onClearHubSearch = viewModel::clearHubSearch,
        onInstall = viewModel::installSkill,
        onPreviewHubSkill = viewModel::previewHubSkill,
        onSaveContent = { name, content -> viewModel.saveSkillContent(name, content) },
        onClearEditor = viewModel::clearEditor,
        onClearSaveSuccess = viewModel::clearSaveSuccess,
        onClearPreview = viewModel::clearPreview,
    )
}

@Composable
fun SkillsScreen(
    state: SkillsUiState,
    modifier: Modifier = Modifier,
    onOpenDrawer: () -> Unit = {},
    onRefresh: () -> Unit,
    onSearchHub: (String) -> Unit,
    onUpdateFromHub: () -> Unit,
    onSetViewMode: (SkillsViewMode) -> Unit,
    onToggle: (Skill) -> Unit,
    onEdit: (String) -> Unit,
    onUninstall: (String) -> Unit,
    onSetSourceFilter: (String?) -> Unit,
    onHubQueryChange: (String) -> Unit,
    onClearHubSearch: () -> Unit,
    onInstall: (String) -> Unit,
    onPreviewHubSkill: (String) -> Unit,
    onSaveContent: (String, String) -> Unit,
    onClearEditor: () -> Unit,
    onClearSaveSuccess: () -> Unit,
    onClearPreview: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var selectedStatus by remember { mutableStateOf(SkillFilter.ALL_STATUSES) }
    var selectedCategory by remember { mutableStateOf(CATEGORY_ALL) }

    SkillsScaffold(
        modifier = modifier,
        isRefreshing = state.isLoading,
        onReload = {
            when (state.viewMode) {
                SkillsViewMode.INSTALLED -> onRefresh()
                SkillsViewMode.HUB -> onSearchHub(state.hubQuery)
            }
        },
        onUpdateFromHub =
            if (state.viewMode == SkillsViewMode.INSTALLED) {
                onUpdateFromHub
            } else {
                null
            },
        onOpenDrawer = onOpenDrawer,
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize(),
        ) {
            // ── View mode tabs ──────────────────────────────────────
            SingleChoiceSegmentedButtonRow(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Spacing.sm, vertical = 6.dp),
            ) {
                SegmentedButton(
                    selected = state.viewMode == SkillsViewMode.INSTALLED,
                    onClick = { onSetViewMode(SkillsViewMode.INSTALLED) },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                ) {
                    Text(stringResource(Res.string.skills_mode_installed))
                }
                SegmentedButton(
                    selected = state.viewMode == SkillsViewMode.HUB,
                    onClick = { onSetViewMode(SkillsViewMode.HUB) },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                ) {
                    Text(stringResource(Res.string.skills_mode_hub))
                }
            }

            when (state.viewMode) {
                SkillsViewMode.INSTALLED -> {
                    InstalledSkillsView(
                        state = state,
                        query = query,
                        onQueryChange = { query = it },
                        selectedStatus = selectedStatus,
                        onStatusChange = { selectedStatus = it },
                        selectedCategory = selectedCategory,
                        onCategoryChange = { selectedCategory = it },
                        onToggle = onToggle,
                        onEdit = onEdit,
                        onUninstall = onUninstall,
                        onSetSourceFilter = onSetSourceFilter,
                        sourceFilter = state.sourceFilter,
                        isUninstalling = state.isUninstalling,
                        uninstallingSkillName = state.uninstallingSkillName,
                        onRefresh = onRefresh,
                        onBrowseHub = { onSetViewMode(SkillsViewMode.HUB) },
                    )
                }

                SkillsViewMode.HUB -> {
                    HubBrowseView(
                        state = state,
                        hubQuery = state.hubQuery,
                        onHubQueryChange = onHubQueryChange,
                        onSearch = onSearchHub,
                        onClearSearch = onClearHubSearch,
                        onInstall = onInstall,
                        onPreviewHubSkill = onPreviewHubSkill,
                        isInstalling = state.isInstalling,
                        installingSkillName = state.installingSkillName,
                    )
                }
            }
        }
    }

    // ── Dialogs ────────────────────────────────────────────────────

    state.editingSkillName?.let { skillName ->
        SkillEditorDialog(
            skillName = skillName,
            isLoading = state.isLoadingContent,
            initialContent = state.skillContent,
            isSaving = state.isSavingContent,
            saveSuccess = state.saveContentSuccess,
            onSave = { content -> onSaveContent(skillName, content) },
            onDismiss = onClearEditor,
            onClearSaveSuccess = onClearSaveSuccess,
        )
    }

    state.previewSkillName?.let { skillName ->
        SkillPreviewDialog(
            skillName = skillName,
            isLoading = state.isLoadingPreview,
            content = state.previewSkillContent,
            onDismiss = onClearPreview,
        )
    }
}

@Composable
fun SkillsScaffold(
    modifier: Modifier = Modifier,
    isRefreshing: Boolean,
    onReload: () -> Unit,
    onUpdateFromHub: (() -> Unit)?,
    onOpenDrawer: () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    HermesScaffold(
        modifier = modifier,
        title = { Text(stringResource(Res.string.skills_screen_title)) },
        navigationIcon = NavIcon.Menu(onOpen = onOpenDrawer),
        isRefreshing = isRefreshing,
        onRefresh = onReload,
        actions = {
            if (onUpdateFromHub != null) {
                IconButton(onClick = onUpdateFromHub) {
                    HermesSymbol(
                        icon = HermesIcon.CloudDownload,
                        contentDescription = stringResource(Res.string.content_desc_update_skills_hub),
                    )
                }
            }
        },
        content = content,
    )
}

// ── Installed Skills View ───────────────────────────────────────────────

@Composable
private fun InstalledSkillsView(
    state: SkillsUiState,
    query: String,
    onQueryChange: (String) -> Unit,
    selectedStatus: SkillFilter,
    onStatusChange: (SkillFilter) -> Unit,
    selectedCategory: String?,
    onCategoryChange: (String) -> Unit,
    onToggle: (Skill) -> Unit,
    onEdit: (String) -> Unit,
    onUninstall: (String) -> Unit,
    onSetSourceFilter: (String?) -> Unit,
    sourceFilter: String?,
    isUninstalling: Boolean,
    uninstallingSkillName: String?,
    onRefresh: () -> Unit,
    onBrowseHub: () -> Unit,
) {
    var showDetail by remember { mutableStateOf<Skill?>(null) }

    val categories =
        remember(state.skills) {
            state.skills
                .mapNotNull { it.category }
                .distinct()
                .sorted()
        }
    val sources =
        remember(state.skills) {
            state.skills
                .mapNotNull { it.source }
                .distinct()
                .sorted()
        }

    val filteredSkills =
        remember(state.skills, query, selectedStatus, selectedCategory, sourceFilter) {
            state.skills.filter { skill ->
                (
                    query.isBlank() || skill.name.contains(query, ignoreCase = true) ||
                        skill.description?.contains(query, ignoreCase = true) == true
                ) &&
                    (
                        selectedStatus == SkillFilter.ALL_STATUSES ||
                            (selectedStatus == SkillFilter.ENABLED && skill.enabled) ||
                            (selectedStatus == SkillFilter.DISABLED && !skill.enabled)
                    ) &&
                    (selectedCategory == CATEGORY_ALL || skill.category == selectedCategory) &&
                    (sourceFilter == null || skill.source == sourceFilter)
            }
        }

    Column(modifier = Modifier.fillMaxSize()) {
        SearchBar(
            query = query,
            onQueryChange = onQueryChange,
            placeholder = stringResource(Res.string.skills_search_placeholder),
            modifier = Modifier.padding(horizontal = Spacing.sm, vertical = Spacing.xs),
        )

        FilterChipRow(
            chips = SkillFilter.entries.toList(),
            selectedChip = selectedStatus,
            onChipSelected = onStatusChange,
            chipLabel = { chip ->
                Text(
                    text =
                        if (chip == SkillFilter.ALL_STATUSES) {
                            stringResource(Res.string.skills_category_all)
                        } else {
                            stringResource(chip.labelRes)
                        },
                )
            },
        )

        if (categories.isNotEmpty() || sources.isNotEmpty()) {
            FilterChipRow(
                chips = listOf(stringResource(Res.string.skills_category_all)) + categories,
                selectedChip = selectedCategory,
                onChipSelected = onCategoryChange,
            )
            if (sources.isNotEmpty()) {
                FilterChipRow(
                    chips = listOf<String?>(null) + sources,
                    selectedChip = sourceFilter,
                    onChipSelected = onSetSourceFilter,
                    chipLabel = { source ->
                        Text(
                            text = source ?: stringResource(Res.string.skills_source_all),
                            style = MaterialTheme.typography.labelSmall,
                        )
                    },
                )
            }
        }

        when {
            state.isLoading -> {
                SkeletonListState()
            }

            state.errorMessage != null -> {
                ErrorState(
                    message = state.errorMessage,
                    onRetry = onRefresh,
                )
            }

            filteredSkills.isEmpty() -> {
                EmptyState(
                    icon = "extension",
                    title = stringResource(Res.string.skills_empty_message),
                    actionLabel = stringResource(Res.string.empty_action_browse_hub),
                    onAction = onBrowseHub,
                )
            }

            else -> {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    verticalArrangement = listItemSpacing,
                ) {
                    itemsIndexed(
                        filteredSkills,
                        key = { index, skill -> "${skill.name}:${skill.source ?: "unknown"}:$index" },
                    ) { _, skill ->
                        SkillCard(
                            skill = skill,
                            onToggle = { onToggle(skill) },
                            onAction = { onEdit(skill.name) },
                            onUninstall =
                                if (skill.source == "hub") {
                                    { onUninstall(skill.name) }
                                } else {
                                    null
                                },
                            isUninstalling = isUninstalling && uninstallingSkillName == skill.name,
                            onClick = { showDetail = skill },
                        )
                    }
                }
            }
        }
    }

    showDetail?.let { skill ->
        DetailDialog(
            title = skill.name,
            rows = skill.toDetailRows(),
            onDismiss = { showDetail = null },
        )
    }
}

// ── Skill Card ─────────────────────────────────────────────────────────

@Composable
private fun SkillCard(
    skill: Skill,
    onToggle: () -> Unit,
    onAction: () -> Unit,
    onUninstall: (() -> Unit)?,
    isUninstalling: Boolean,
    onClick: () -> Unit,
) {
    HermesListItem(
        onClick = onClick,
        leading = { SkillTile() },
        headline = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = skill.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                skill.source?.let { source ->
                    Spacer(modifier = Modifier.width(6.dp))
                    SourceBadge(source = source)
                }
            }
        },
        supporting = {
            Column {
                skill.category?.let { category ->
                    Text(
                        text = category,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                skill.description?.let { description ->
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onAction, modifier = Modifier.size(40.dp)) {
                        HermesSymbol(
                            icon = HermesIcon.Edit,
                            contentDescription = stringResource(Res.string.content_desc_edit_skill),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (onUninstall != null) {
                        IconButton(
                            onClick = onUninstall,
                            enabled = !isUninstalling,
                            modifier = Modifier.size(40.dp),
                        ) {
                            if (isUninstalling) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                )
                            } else {
                                val statusColors = LocalHermesStatusColors.current
                                HermesSymbol(
                                    icon = HermesIcon.CloudOff,
                                    contentDescription = stringResource(Res.string.content_desc_uninstall_skill),
                                    tint = statusColors.error,
                                )
                            }
                        }
                    }
                }
            }
        },
        trailing = {
            Switch(
                checked = skill.enabled,
                onCheckedChange = { onToggle() },
            )
        },
        containerColor = Color.Transparent,
    )
}

/** A 40 dp tile so a skill row lines up with every other list row in the app. */
@Composable
private fun SkillTile() {
    Box(
        modifier =
            Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        HermesSymbol(
            icon = HermesIcon.Extension,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp),
        )
    }
}

// ── Source Badge ───────────────────────────────────────────────────────

@Composable
private fun SourceBadge(source: String) {
    val (color, label) =
        when (source) {
            "hub" -> MaterialTheme.colorScheme.tertiary to "hub"
            "built-in" -> MaterialTheme.colorScheme.secondary to "built-in"
            "optional" -> MaterialTheme.colorScheme.outline to "opt"
            else -> MaterialTheme.colorScheme.outline to source
        }
    Surface(
        color = color.copy(alpha = 0.15f),
        shape = MaterialTheme.shapes.small,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

// ── Hub Browse View ─────────────────────────────────────────────────────

@Composable
private fun HubBrowseView(
    state: SkillsUiState,
    hubQuery: String,
    onHubQueryChange: (String) -> Unit,
    onSearch: (String) -> Unit,
    onClearSearch: () -> Unit,
    onInstall: (String) -> Unit,
    onPreviewHubSkill: (String) -> Unit,
    isInstalling: Boolean,
    installingSkillName: String?,
) {
    var hubShowDetail by remember { mutableStateOf<HubSkill?>(null) }

    Column(modifier = Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = hubQuery,
            onValueChange = onHubQueryChange,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.sm, vertical = 6.dp),
            placeholder = { Text(stringResource(Res.string.skills_hub_search_placeholder)) },
            trailingIcon = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (hubQuery.isNotEmpty()) {
                        IconButton(onClick = {
                            onHubQueryChange("")
                            onClearSearch()
                        }) {
                            HermesSymbol(
                                icon = HermesIcon.Close,
                                contentDescription = stringResource(Res.string.action_clear),
                            )
                        }
                    }
                    IconButton(
                        onClick = { onSearch(hubQuery) },
                        enabled = hubQuery.isNotBlank(),
                    ) {
                        HermesSymbol(
                            icon = HermesIcon.Search,
                            contentDescription = stringResource(Res.string.skills_hub_search_button),
                        )
                    }
                }
            },
            singleLine = true,
            shape = MaterialTheme.shapes.medium,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions =
                KeyboardActions(
                    onSearch = {
                        if (hubQuery.isNotBlank()) {
                            onSearch(hubQuery)
                        }
                    },
                ),
        )

        when {
            state.isHubSearching -> {
                SkeletonListState()
            }

            state.hubSearchError != null -> {
                ErrorState(
                    message = state.hubSearchError,
                    onRetry = { onSearch(hubQuery) },
                )
            }

            state.hubResults.isEmpty() && hubQuery.isNotBlank() && !state.isHubSearching -> {
                EmptyState(
                    icon = "extension",
                    title = stringResource(Res.string.skills_hub_empty_results),
                )
            }

            state.hubResults.isNotEmpty() -> {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    verticalArrangement = listItemSpacing,
                ) {
                    itemsIndexed(
                        state.hubResults,
                        key = { index, hubSkill -> "${hubSkill.name}:${hubSkill.source ?: "unknown"}:$index" },
                    ) { _, hubSkill ->
                        HubSkillCard(
                            hubSkill = hubSkill,
                            onInstall = { onInstall(hubSkill.name) },
                            isInstalling = isInstalling && installingSkillName == hubSkill.name,
                            onClick = {
                                hubShowDetail = hubSkill
                                hubSkill.identifier?.let { onPreviewHubSkill(it) }
                            },
                        )
                    }
                }
            }

            else -> {
                EmptyState(
                    icon = "search",
                    title = stringResource(Res.string.skills_hub_search_hint),
                )
            }
        }
    }

    hubShowDetail?.let { hubSkill ->
        val previewReady = state.hubPreviewIdentifier == hubSkill.identifier
        val fullContent =
            if (previewReady) {
                state.hubPreviewContent ?: hubSkill.description
            } else {
                hubSkill.description
            }
        DetailDialog(
            title = hubSkill.name,
            rows =
                listOf(
                    DetailRow(stringResource(Res.string.detail_dialog_category), hubSkill.category),
                    DetailRow(stringResource(Res.string.detail_dialog_source), hubSkill.source),
                    DetailRow(stringResource(Res.string.detail_dialog_description), fullContent),
                    DetailRow(
                        stringResource(Res.string.detail_dialog_tags),
                        hubSkill.tags.orEmpty().joinToString(", "),
                    ),
                    DetailRow(stringResource(Res.string.detail_dialog_trust_level), hubSkill.trustLevel),
                ),
            actions =
                if (previewReady && state.isHubPreviewing) {
                    { CircularProgressIndicator(modifier = Modifier.padding(top = Spacing.sm)) }
                } else {
                    null
                },
            onDismiss = { hubShowDetail = null },
        )
    }
}

// ── Hub Skill Card ─────────────────────────────────────────────────────

@Composable
private fun HubSkillCard(
    hubSkill: HubSkill,
    onInstall: () -> Unit,
    isInstalling: Boolean,
    onClick: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp).clickable(onClick = onClick),
        colors =
            CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.sm, vertical = Spacing.sm),
        ) {
            // ── Top row: name ──
            Text(
                text = hubSkill.name,
                style =
                    MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                    ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
            )

            // ── Category ──
            hubSkill.category?.let { cat ->
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = cat,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            // ── Description ──
            hubSkill.description?.let { desc ->
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = desc,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // ── Source badge + Install button ──
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                hubSkill.source?.let { source ->
                    SourceBadge(source = source)
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Spacer(modifier = Modifier.weight(1f))
                Button(
                    onClick = onInstall,
                    enabled = !isInstalling,
                ) {
                    if (isInstalling) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    } else {
                        HermesSymbol(
                            icon = HermesIcon.CloudDownload,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(Res.string.skills_hub_install))
                    }
                }
            }
        }
    }
}

// ── Skill Preview Dialog ───────────────────────────────────────────────

@Composable
fun SkillPreviewDialog(
    skillName: String,
    isLoading: Boolean,
    content: String?,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Card(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(Spacing.md),
            colors =
                CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
        ) {
            HermesScaffold(
                title = { Text(stringResource(Res.string.skills_preview_title, skillName)) },
                navigationIcon = NavIcon.Back(onBack = onDismiss),
            ) { padding ->
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize(),
                ) {
                    when {
                        isLoading -> {
                            LoadingState()
                        }

                        content != null -> {
                            Column(
                                modifier =
                                    Modifier
                                        .fillMaxSize()
                                        .padding(Spacing.md)
                                        .verticalScroll(rememberScrollState()),
                            ) {
                                Text(
                                    text = content,
                                    style =
                                        MaterialTheme.typography.bodyMedium.copy(
                                            fontFamily = LocalPylonType.current.mono,
                                        ),
                                )
                            }
                        }

                        else -> {
                            EmptyState(
                                icon = "extension",
                                title = stringResource(Res.string.skills_preview_empty),
                            )
                        }
                    }
                }
            }
        }
    }
}

// ── Skill Editor Dialog (existing, preserved unchanged) ────────────────

@Composable
fun SkillEditorDialog(
    skillName: String,
    isLoading: Boolean,
    initialContent: String?,
    isSaving: Boolean,
    saveSuccess: Boolean,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
    onClearSaveSuccess: () -> Unit,
) {
    var contentText by remember(initialContent) { mutableStateOf(initialContent.orEmpty()) }
    var showDiscardConfirm by remember { mutableStateOf(false) }

    val hasChanges =
        remember(initialContent, contentText) {
            val original = initialContent.orEmpty()
            original != contentText
        }

    LaunchedEffect(saveSuccess) {
        if (saveSuccess) {
            onClearSaveSuccess()
            onDismiss()
        }
    }

    Dialog(
        onDismissRequest = {
            if (hasChanges) {
                showDiscardConfirm = true
            } else {
                onDismiss()
            }
        },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Card(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(Spacing.md),
            colors =
                CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
        ) {
            HermesScaffold(
                title = { Text(stringResource(Res.string.skills_edit_title, skillName)) },
                navigationIcon =
                    NavIcon.Back(
                        onBack = {
                            if (hasChanges) {
                                showDiscardConfirm = true
                            } else {
                                onDismiss()
                            }
                        },
                    ),
                actions = {
                    if (!isLoading) {
                        IconButton(
                            onClick = { onSave(contentText) },
                            enabled = !isSaving,
                        ) {
                            if (isSaving) {
                                CircularProgressIndicator(
                                    modifier = Modifier.fillMaxSize(0.6f),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            } else {
                                HermesSymbol(
                                    icon = HermesIcon.Save,
                                    contentDescription = stringResource(Res.string.content_desc_save_changes),
                                )
                            }
                        }
                    }
                },
            ) { padding ->
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize(),
                ) {
                    when {
                        isLoading -> {
                            LoadingState()
                        }

                        else -> {
                            OutlinedTextField(
                                value = contentText,
                                onValueChange = { contentText = it },
                                modifier =
                                    Modifier
                                        .fillMaxSize()
                                        .padding(Spacing.md),
                                // The mono role, not a hand-built style: this field had no size of
                                // its own, so it inherited the field default invisibly.
                                textStyle =
                                    LocalPylonType.current.code.copy(
                                        color = MaterialTheme.colorScheme.onSurface,
                                    ),
                                placeholder = {
                                    Text(stringResource(Res.string.skills_content_placeholder))
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    if (showDiscardConfirm) {
        AlertDialog(
            onDismissRequest = { showDiscardConfirm = false },
            title = { Text(stringResource(Res.string.skills_discard_title)) },
            text = { Text(stringResource(Res.string.skills_discard_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDiscardConfirm = false
                        onDismiss()
                    },
                ) {
                    Text(stringResource(Res.string.action_discard))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardConfirm = false }) {
                    Text(stringResource(Res.string.action_cancel))
                }
            },
        )
    }
}
