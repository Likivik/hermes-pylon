package com.m57.hermescontrol.ui.skills

import androidx.compose.foundation.background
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.m57.hermescontrol.data.model.Skill
import com.m57.hermescontrol.generated.resources.Res
import com.m57.hermescontrol.generated.resources.content_desc_edit_skill
import com.m57.hermescontrol.generated.resources.content_desc_uninstall_skill
import com.m57.hermescontrol.generated.resources.content_desc_update_skills_hub
import com.m57.hermescontrol.generated.resources.empty_action_browse_hub
import com.m57.hermescontrol.generated.resources.skills_category_all
import com.m57.hermescontrol.generated.resources.skills_empty_message
import com.m57.hermescontrol.generated.resources.skills_mode_hub
import com.m57.hermescontrol.generated.resources.skills_mode_installed
import com.m57.hermescontrol.generated.resources.skills_preview_empty
import com.m57.hermescontrol.generated.resources.skills_preview_title
import com.m57.hermescontrol.generated.resources.skills_screen_title
import com.m57.hermescontrol.generated.resources.skills_search_placeholder
import com.m57.hermescontrol.generated.resources.skills_source_all
import com.m57.hermescontrol.theme.LocalHermesStatusColors
import com.m57.hermescontrol.theme.LocalPylonType
import com.m57.hermescontrol.theme.Radius
import com.m57.hermescontrol.theme.Spacing
import com.m57.hermescontrol.ui.common.ChromeInsets
import com.m57.hermescontrol.ui.common.DetailDialog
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
import com.m57.hermescontrol.ui.skills.components.HubBrowseView
import com.m57.hermescontrol.ui.skills.components.SkillEditorDialog
import com.m57.hermescontrol.ui.skills.components.SourceBadge
import org.jetbrains.compose.resources.stringResource

const val CATEGORY_ALL = "All"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SkillsRoute(
    modifier: Modifier = Modifier,
    onOpenDrawer: () -> Unit = {},
    viewModel: SkillsViewModel = viewModel(factory = SkillsViewModelFactory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { viewModel.loadSkills() }

    ToastEffect(toastMessage = state.toastMessage, onClearToast = viewModel::clearToast)

    SkillsScreen(
        state = state,
        modifier = modifier,
        onOpenDrawer = onOpenDrawer,
        onRefresh = viewModel::loadSkills,
        onReloadSkills = viewModel::reloadSkills,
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
    onReloadSkills: () -> Unit = onRefresh,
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
        isReloading = state.isReloading,
        onReloadSkills = onReloadSkills,
        onOpenDrawer = onOpenDrawer,
    ) { insets ->
        Column(
            modifier = Modifier.fillMaxSize(),
        ) {
            // ── View mode tabs ──────────────────────────────────────
            SingleChoiceSegmentedButtonRow(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(start = Spacing.sm, end = Spacing.sm, top = insets.top + 6.dp, bottom = 6.dp),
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
    isReloading: Boolean = false,
    onReloadSkills: () -> Unit = onReload,
    onOpenDrawer: () -> Unit = {},
    content: @Composable (ChromeInsets) -> Unit,
) {
    HermesScaffold(
        modifier = modifier,
        title = { Text(stringResource(Res.string.skills_screen_title)) },
        navigationIcon = NavIcon.Menu(onOpen = onOpenDrawer),
        isRefreshing = isRefreshing,
        onRefresh = onReload,
        actions = {
            IconButton(
                onClick = onReloadSkills,
                enabled = !isReloading,
            ) {
                HermesSymbol(
                    icon = HermesIcon.Refresh,
                    contentDescription = "Reload skills",
                )
            }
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
                    failure = state.errorMessage,
                    onRetry = onRefresh,
                )
            }

            filteredSkills.isEmpty() -> {
                EmptyState(
                    icon = HermesIcon.Extension,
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
                .clip(RoundedCornerShape(Radius.medium))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        HermesSymbol(
            icon = HermesIcon.Extension,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            size = 22.dp,
        )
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
            ) { insets ->
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .padding(top = insets.top),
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
                                        .verticalScroll(rememberScrollState())
                                        .padding(
                                            start = Spacing.md,
                                            end = Spacing.md,
                                            top = Spacing.md,
                                            bottom = Spacing.md,
                                        ),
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
                                icon = HermesIcon.Extension,
                                title = stringResource(Res.string.skills_preview_empty),
                            )
                        }
                    }
                }
            }
        }
    }
}
