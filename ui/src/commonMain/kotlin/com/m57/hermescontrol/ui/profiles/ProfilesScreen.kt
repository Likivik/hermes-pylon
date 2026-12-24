package com.m57.hermescontrol.ui.profiles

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.m57.hermescontrol.generated.resources.Res
import com.m57.hermescontrol.generated.resources.action_cancel
import com.m57.hermescontrol.generated.resources.action_ok
import com.m57.hermescontrol.generated.resources.action_retry
import com.m57.hermescontrol.generated.resources.content_desc_refresh
import com.m57.hermescontrol.generated.resources.profiles_action_activate
import com.m57.hermescontrol.generated.resources.profiles_action_clone
import com.m57.hermescontrol.generated.resources.profiles_action_edit_description
import com.m57.hermescontrol.generated.resources.profiles_action_edit_soul
import com.m57.hermescontrol.generated.resources.profiles_action_set_model
import com.m57.hermescontrol.generated.resources.profiles_all_hidden_desc
import com.m57.hermescontrol.generated.resources.profiles_all_hidden_title
import com.m57.hermescontrol.generated.resources.profiles_badge_auto_generated
import com.m57.hermescontrol.generated.resources.profiles_content_desc_active
import com.m57.hermescontrol.generated.resources.profiles_description_placeholder
import com.m57.hermescontrol.generated.resources.profiles_empty_desc
import com.m57.hermescontrol.generated.resources.profiles_empty_title
import com.m57.hermescontrol.generated.resources.profiles_label_description_input
import com.m57.hermescontrol.generated.resources.profiles_label_model
import com.m57.hermescontrol.generated.resources.profiles_label_model_input
import com.m57.hermescontrol.generated.resources.profiles_label_new_name_input
import com.m57.hermescontrol.generated.resources.profiles_label_path
import com.m57.hermescontrol.generated.resources.profiles_label_provider
import com.m57.hermescontrol.generated.resources.profiles_label_provider_input
import com.m57.hermescontrol.generated.resources.profiles_label_skills
import com.m57.hermescontrol.generated.resources.profiles_pending_note
import com.m57.hermescontrol.generated.resources.profiles_title_clone
import com.m57.hermescontrol.generated.resources.profiles_title_edit_description
import com.m57.hermescontrol.generated.resources.profiles_title_edit_soul
import com.m57.hermescontrol.generated.resources.profiles_title_set_model
import com.m57.hermescontrol.generated.resources.profiles_toggle_hidden
import com.m57.hermescontrol.generated.resources.screen_profiles
import com.m57.hermescontrol.theme.Spacing
import com.m57.hermescontrol.ui.common.EmptyState
import com.m57.hermescontrol.ui.common.ErrorState
import com.m57.hermescontrol.ui.common.HermesScaffold
import com.m57.hermescontrol.ui.common.NavIcon
import com.m57.hermescontrol.ui.common.SkeletonListState
import com.m57.hermescontrol.ui.common.ToastEffect
import com.m57.hermescontrol.ui.icons.HermesIcon
import com.m57.hermescontrol.ui.icons.HermesSymbol
import com.m57.hermescontrol.ui.profiles.components.BotAvatar
import com.m57.hermescontrol.ui.profiles.components.ProfileBuilderView
import com.m57.hermescontrol.ui.profiles.components.validateProfileName
import org.jetbrains.compose.resources.stringResource

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfilesScreen(
    modifier: Modifier = Modifier,
    onOpenDrawer: (() -> Unit)? = null,
    viewModel: ProfilesViewModel = viewModel { ProfilesViewModel() },
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    var soulEditProfileName by remember { mutableStateOf<String?>(null) }
    var modelEditProfileName by remember { mutableStateOf<String?>(null) }
    var tempModelProvider by remember { mutableStateOf("") }
    var tempModelName by remember { mutableStateOf("") }

    var cloneProfileName by remember { mutableStateOf<String?>(null) }
    var newCloneName by remember { mutableStateOf("") }

    var descEditProfileName by remember { mutableStateOf<String?>(null) }
    var tempDescription by remember { mutableStateOf("") }

    var isBuildingProfile by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.loadProfiles()
    }

    ToastEffect(toastMessage = state.toastMessage, onClearToast = viewModel::clearToast)

    HermesScaffold(
        title = {
            Text(
                if (isBuildingProfile) {
                    "Create Profile"
                } else {
                    stringResource(Res.string.screen_profiles)
                },
            )
        },
        navigationIcon =
            if (isBuildingProfile) {
                NavIcon.Back { isBuildingProfile = false }
            } else {
                onOpenDrawer?.let { NavIcon.Menu(it) }
            },
        isRefreshing = if (isBuildingProfile) false else state.isLoading,
        onRefresh =
            if (isBuildingProfile) {
                null
            } else {
                { viewModel.loadProfiles() }
            },
        actions = {
            if (!isBuildingProfile) {
                if (state.hasHiddenProfiles) {
                    IconButton(onClick = viewModel::toggleShowHidden) {
                        HermesSymbol(
                            icon = if (state.showHidden) HermesIcon.VisibilityOff else HermesIcon.Visibility,
                            contentDescription = stringResource(Res.string.profiles_toggle_hidden),
                        )
                    }
                }
                IconButton(onClick = {
                    isBuildingProfile = true
                    viewModel.loadBuilderData()
                }) {
                    HermesSymbol(
                        icon = HermesIcon.Add,
                        contentDescription = "Create Profile",
                    )
                }
            }
        },
    ) { insets ->
        if (isBuildingProfile) {
            ProfileBuilderView(
                state = state,
                viewModel = viewModel,
                onCancel = { isBuildingProfile = false },
                insets = insets,
            )
        } else {
            when {
                state.isLoading && state.profiles.isEmpty() -> {
                    SkeletonListState(modifier = Modifier.padding(top = insets.top))
                }

                state.errorMessage != null -> {
                    ErrorState(
                        message = state.errorMessage ?: "",
                        onRetry = { viewModel.loadProfiles() },
                        modifier = Modifier.padding(top = insets.top),
                    )
                }

                state.profiles.isEmpty() -> {
                    EmptyState(
                        title = stringResource(Res.string.profiles_empty_title),
                        subtitle = stringResource(Res.string.profiles_empty_desc),
                        onAction = { viewModel.loadProfiles() },
                        actionLabel = stringResource(Res.string.content_desc_refresh),
                        modifier = Modifier.padding(top = insets.top),
                    )
                }

                state.visibleProfiles.isEmpty() -> {
                    // Every profile is hidden and the eye is off: say so, and let the button be
                    // the way back — an empty list here would read as a broken screen.
                    EmptyState(
                        title = stringResource(Res.string.profiles_all_hidden_title),
                        subtitle = stringResource(Res.string.profiles_all_hidden_desc),
                        onAction = viewModel::toggleShowHidden,
                        actionLabel = stringResource(Res.string.profiles_toggle_hidden),
                        modifier = Modifier.padding(top = insets.top),
                    )
                }

                else -> {
                    Box(Modifier.fillMaxSize()) {
                        if (state.isLoading && state.profiles.isEmpty()) {
                            CircularProgressIndicator()
                        } else if (state.errorMessage != null && state.profiles.isEmpty()) {
                            Column(
                                modifier = Modifier.padding(Spacing.md),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(text = state.errorMessage ?: "", color = MaterialTheme.colorScheme.error)
                                Spacer(modifier = Modifier.height(16.dp))
                                Button(onClick = { viewModel.loadProfiles() }) {
                                    Text(stringResource(Res.string.action_retry))
                                }
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding =
                                    PaddingValues(
                                        start = 16.dp,
                                        end = 16.dp,
                                        top = insets.top + 16.dp,
                                        bottom = 16.dp,
                                    ),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                val pending = state.pendingProfileName
                                val activated = state.activatedProfileName
                                if (pending != null && activated != null) {
                                    item(key = "pending-note") {
                                        // Honest state: the app browses `pending`; the gateway
                                        // process still serves `activated` (#208).
                                        Text(
                                            text = stringResource(Res.string.profiles_pending_note, pending, activated),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                items(state.visibleProfiles, key = { it.name }) { profile ->
                                    val isActive = profile.name == state.activeProfileName
                                    Card(
                                        modifier = Modifier.fillMaxWidth(),
                                        colors =
                                            CardDefaults.cardColors(
                                                containerColor =
                                                    if (isActive) {
                                                        MaterialTheme.colorScheme.primaryContainer
                                                    } else {
                                                        MaterialTheme.colorScheme.surfaceVariant
                                                    },
                                            ),
                                        // No onClick: the Activate button below is the only way
                                        // to switch. A card that silently does the same thing as
                                        // one of its own buttons is a trap, not a convenience.
                                    ) {
                                        Column(
                                            modifier =
                                                Modifier
                                                    .fillMaxWidth()
                                                    .padding(Spacing.md),
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                BotAvatar(
                                                    name = profile.name,
                                                    avatar = profile.botMeta()?.avatar,
                                                    photo = state.avatars[profile.name],
                                                    size = 44.dp,
                                                    modifier = Modifier.padding(end = Spacing.compact),
                                                )
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = profile.name.replaceFirstChar { it.uppercase() },
                                                        style = MaterialTheme.typography.titleLarge,
                                                    )
                                                    val profileDescription = profile.description
                                                    val descriptionText =
                                                        if (!profileDescription.isNullOrBlank()) {
                                                            profileDescription.toString()
                                                        } else {
                                                            stringResource(Res.string.profiles_description_placeholder)
                                                        }
                                                    val isPlaceholder = profileDescription.isNullOrBlank()
                                                    Spacer(modifier = Modifier.height(4.dp))
                                                    Text(
                                                        text = descriptionText,
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        fontStyle =
                                                            if (isPlaceholder) {
                                                                FontStyle.Italic
                                                            } else {
                                                                FontStyle.Normal
                                                            },
                                                        color =
                                                            if (isPlaceholder) {
                                                                MaterialTheme.colorScheme.onSurfaceVariant.copy(
                                                                    alpha = 0.6f,
                                                                )
                                                            } else {
                                                                MaterialTheme.colorScheme.onSurfaceVariant
                                                            },
                                                    )
                                                    if (profile.description_auto == true) {
                                                        Spacer(modifier = Modifier.height(6.dp))
                                                        Box(
                                                            modifier =
                                                                Modifier
                                                                    .clip(MaterialTheme.shapes.extraSmall)
                                                                    .background(
                                                                        MaterialTheme.colorScheme.errorContainer,
                                                                    ).padding(horizontal = 6.dp, vertical = 2.dp),
                                                        ) {
                                                            Text(
                                                                text =
                                                                    stringResource(
                                                                        Res.string.profiles_badge_auto_generated,
                                                                    ),
                                                                color = MaterialTheme.colorScheme.onErrorContainer,
                                                                style = MaterialTheme.typography.labelSmall,
                                                                fontWeight = FontWeight.SemiBold,
                                                            )
                                                        }
                                                    }
                                                }
                                                if (isActive) {
                                                    HermesSymbol(
                                                        icon = HermesIcon.Check,
                                                        contentDescription =
                                                            stringResource(
                                                                Res.string.profiles_content_desc_active,
                                                            ),
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.padding(start = Spacing.sm),
                                                    )
                                                }
                                            }

                                            Spacer(modifier = Modifier.height(12.dp))

                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                    Text(
                                                        text =
                                                            stringResource(
                                                                Res.string.profiles_label_model,
                                                                profile.model ?: "None",
                                                            ),
                                                        style = MaterialTheme.typography.bodyMedium,
                                                    )
                                                    Text(
                                                        text =
                                                            stringResource(
                                                                Res.string.profiles_label_provider,
                                                                profile.provider ?: "None",
                                                            ),
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                    Text(
                                                        text =
                                                            stringResource(
                                                                Res.string.profiles_label_skills,
                                                                profile.skill_count ?: 0,
                                                            ),
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                    profile.path?.let {
                                                        Text(
                                                            text = stringResource(Res.string.profiles_label_path, it),
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color =
                                                                MaterialTheme.colorScheme.onSurfaceVariant.copy(
                                                                    alpha = 0.8f,
                                                                ),
                                                        )
                                                    }
                                                }
                                            }

                                            Spacer(modifier = Modifier.height(16.dp))

                                            if (!isActive) {
                                                Button(
                                                    onClick = { viewModel.selectActiveProfile(profile.name) },
                                                    modifier =
                                                        Modifier
                                                            .fillMaxWidth()
                                                            .padding(bottom = Spacing.sm),
                                                ) {
                                                    Text(stringResource(Res.string.profiles_action_activate))
                                                }
                                            }

                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.End,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                OutlinedButton(
                                                    onClick = {
                                                        soulEditProfileName = profile.name
                                                        viewModel.loadSoul(profile.name)
                                                    },
                                                    modifier = Modifier.padding(end = Spacing.sm),
                                                ) {
                                                    HermesSymbol(
                                                        icon = HermesIcon.Edit,
                                                        contentDescription = null,
                                                        size = 16.dp,
                                                    )
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    Text(stringResource(Res.string.profiles_action_edit_soul))
                                                }

                                                Button(
                                                    onClick = {
                                                        modelEditProfileName = profile.name
                                                        tempModelProvider = profile.provider ?: ""
                                                        tempModelName = profile.model ?: ""
                                                    },
                                                    modifier = Modifier.padding(end = Spacing.sm),
                                                ) {
                                                    Text(stringResource(Res.string.profiles_action_set_model))
                                                }

                                                var showMenu by remember { mutableStateOf(false) }

                                                Box {
                                                    IconButton(onClick = { showMenu = true }) {
                                                        HermesSymbol(
                                                            icon = HermesIcon.MoreVert,
                                                            contentDescription = "More options",
                                                        )
                                                    }

                                                    DropdownMenu(
                                                        expanded = showMenu,
                                                        onDismissRequest = { showMenu = false },
                                                    ) {
                                                        DropdownMenuItem(
                                                            text = {
                                                                Text(
                                                                    stringResource(
                                                                        Res.string.profiles_action_edit_description,
                                                                    ),
                                                                )
                                                            },
                                                            onClick = {
                                                                showMenu = false
                                                                descEditProfileName = profile.name
                                                                tempDescription = profile.description ?: ""
                                                            },
                                                        )
                                                        DropdownMenuItem(
                                                            text = {
                                                                Text(
                                                                    stringResource(Res.string.profiles_action_clone),
                                                                )
                                                            },
                                                            onClick = {
                                                                showMenu = false
                                                                cloneProfileName = profile.name
                                                                newCloneName = ""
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
            }
        }
    }

    if (soulEditProfileName != null) {
        val initialText = state.selectedSoulContent ?: ""
        var soulText by remember(initialText) { mutableStateOf(initialText) }

        AlertDialog(
            onDismissRequest = {
                soulEditProfileName = null
                viewModel.closeSoulDialog()
            },
            title = {
                Text(
                    text =
                        stringResource(
                            Res.string.profiles_title_edit_soul,
                            soulEditProfileName.orEmpty(),
                        ),
                )
            },
            text = {
                if (state.isLoadingSoul) {
                    Box(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .height(100.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                } else {
                    OutlinedTextField(
                        value = soulText,
                        onValueChange = { soulText = it },
                        modifier = Modifier.fillMaxWidth(),
                        maxLines = 10,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val profileName = soulEditProfileName
                        if (profileName != null) {
                            viewModel.saveSoul(profileName, soulText)
                        }
                        soulEditProfileName = null
                    },
                    enabled = !state.isLoadingSoul,
                ) {
                    Text(stringResource(Res.string.action_ok))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        soulEditProfileName = null
                        viewModel.closeSoulDialog()
                    },
                ) {
                    Text(stringResource(Res.string.action_cancel))
                }
            },
        )
    }

    if (modelEditProfileName != null) {
        AlertDialog(
            onDismissRequest = { modelEditProfileName = null },
            title = {
                Text(
                    text =
                        stringResource(
                            Res.string.profiles_title_set_model,
                            modelEditProfileName.orEmpty(),
                        ),
                )
            },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = tempModelProvider,
                        onValueChange = { tempModelProvider = it },
                        label = { Text(stringResource(Res.string.profiles_label_provider_input)) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = tempModelName,
                        onValueChange = { tempModelName = it },
                        label = { Text(stringResource(Res.string.profiles_label_model_input)) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val profileName = modelEditProfileName
                        if (profileName != null) {
                            viewModel.updateModel(profileName, tempModelProvider, tempModelName)
                        }
                        modelEditProfileName = null
                    },
                ) {
                    Text(stringResource(Res.string.action_ok))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { modelEditProfileName = null },
                ) {
                    Text(stringResource(Res.string.action_cancel))
                }
            },
        )
    }

    if (cloneProfileName != null) {
        AlertDialog(
            onDismissRequest = { cloneProfileName = null },
            title = {
                Text(
                    text =
                        stringResource(
                            Res.string.profiles_title_clone,
                            cloneProfileName.orEmpty(),
                        ),
                )
            },
            text = {
                val errorMsg = if (newCloneName.isNotEmpty()) validateProfileName(newCloneName) else null
                OutlinedTextField(
                    value = newCloneName,
                    onValueChange = { newCloneName = it },
                    label = { Text(stringResource(Res.string.profiles_label_new_name_input)) },
                    isError = errorMsg != null,
                    supportingText = errorMsg?.let { { Text(it) } },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val sourceName = cloneProfileName
                        if (sourceName != null && newCloneName.isNotBlank() &&
                            validateProfileName(newCloneName) == null
                        ) {
                            viewModel.cloneProfile(sourceName, newCloneName)
                        }
                        cloneProfileName = null
                    },
                    enabled = newCloneName.isNotBlank() && validateProfileName(newCloneName) == null,
                ) {
                    Text(stringResource(Res.string.profiles_action_clone))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { cloneProfileName = null },
                ) {
                    Text(stringResource(Res.string.action_cancel))
                }
            },
        )
    }

    if (descEditProfileName != null) {
        AlertDialog(
            onDismissRequest = { descEditProfileName = null },
            title = {
                Text(
                    text =
                        stringResource(
                            Res.string.profiles_title_edit_description,
                            descEditProfileName.orEmpty(),
                        ),
                )
            },
            text = {
                OutlinedTextField(
                    value = tempDescription,
                    onValueChange = { tempDescription = it },
                    label = { Text(stringResource(Res.string.profiles_label_description_input)) },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 4,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val profileName = descEditProfileName
                        if (profileName != null) {
                            viewModel.updateProfileDescription(profileName, tempDescription)
                        }
                        descEditProfileName = null
                    },
                ) {
                    Text(stringResource(Res.string.action_ok))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { descEditProfileName = null },
                ) {
                    Text(stringResource(Res.string.action_cancel))
                }
            },
        )
    }
}

// ---------------------------------------------------------------------
// Profile Builder Wizard
// ---------------------------------------------------------------------
