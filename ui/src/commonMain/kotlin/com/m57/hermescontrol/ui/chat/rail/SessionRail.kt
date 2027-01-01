package com.m57.hermescontrol.ui.chat.rail

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.m57.hermescontrol.theme.HermesCardBorder
import com.m57.hermescontrol.theme.Radius
import com.m57.hermescontrol.theme.Spacing
import com.m57.hermescontrol.ui.icons.HermesIcon
import com.m57.hermescontrol.ui.icons.HermesSymbol
import org.kodein.emoji.*
import org.kodein.emoji.compose.NotoImageEmoji

/** The rail's corner radius is the `medium` token: 12 dp. */
val RailShape = RoundedCornerShape(Radius.medium)

/** The avatar square: Telegram measures 30 dp and so do we. */
private val IconSize = 30.dp

/** Vertical air inside a cell. One constant: the pad above the avatar and the gap under it. */
private val CellPad = 2.dp

/** Content column: the width a cell and its name actually get. */
val RailWidth = 64.dp

/** The floating card's own padding. */
private val RailInset = 7.dp

/** The surface is exactly the content column. The 7 dp around it is an outer margin. */
val RailPanelWidth = RailWidth

/** A cell takes the whole content column — the padding lives on the card, not inside the cell. */
val ItemWidth = RailWidth

/**
 * The server-tree rail.
 *
 * Composition root only: receives one immutable [RailUiModel], emits [RailEvent]s.
 * Every row comes from [projectRailRows]; there is no local grouping or ordering.
 */
@Composable
fun SessionRail(
    state: RailUiModel,
    onEvent: (RailEvent) -> Unit,
    modifier: Modifier = Modifier,
    glassModifier: Modifier = Modifier,
) {
    if (state.rows.isEmpty() && state.status != RailLoadStatus.Ready) {
        when (val status = state.status) {
            is RailLoadStatus.Unavailable -> RailUnavailablePill(status, onEvent, modifier)
            RailLoadStatus.Empty -> RailEmptyStrip(modifier)
            RailLoadStatus.Loading -> RailLoadingStrip(modifier)
            RailLoadStatus.Ready -> Unit
        }
        return
    }

    val glassed = glassModifier != Modifier
    val railColor = if (glassed) Color.Transparent else MaterialTheme.colorScheme.surface

    Surface(
        shape = RailShape,
        color = railColor,
        tonalElevation = 0.dp,
        border = HermesCardBorder(),
        modifier =
            modifier
                .padding(RailInset)
                .width(RailPanelWidth)
                .fillMaxHeight()
                .clip(RailShape)
                .then(glassModifier)
                .testTag("rail_surface"),
    ) {
        RailBody(state = state, onEvent = onEvent)
    }
}

@Composable
private fun RailUnavailablePill(
    status: RailLoadStatus.Unavailable,
    onEvent: (RailEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = if (status.needsSignIn) "Sign in" else status.reason
    Box(
        modifier =
            modifier
                .padding(RailInset)
                .width(RailPanelWidth)
                .clip(RailShape)
                .background(MaterialTheme.colorScheme.surface)
                .combinedClickable(
                    onClick = { onEvent(if (status.needsSignIn) RailEvent.SignIn else RailEvent.Retry) },
                )
                .padding(vertical = Spacing.sm, horizontal = Spacing.xs)
                .testTag("rail_unavailable"),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            HermesSymbol(
                icon = if (status.needsSignIn) HermesIcon.Login else HermesIcon.Refresh,
                size = 22.dp,
                tint = MaterialTheme.colorScheme.error,
                contentDescription = if (status.needsSignIn) "Sign in" else "Reload sessions",
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun RailEmptyStrip(modifier: Modifier = Modifier) {
    RailPlaceholderShell(modifier = modifier, tag = "rail_empty") {
        Text(
            text = "No sessions yet",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            textAlign = TextAlign.Center,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun RailLoadingStrip(modifier: Modifier = Modifier) {
    RailPlaceholderShell(modifier = modifier, tag = "rail_loading") {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            repeat(2) { index ->
                Box(
                    modifier =
                        Modifier
                            .width(ItemWidth - Spacing.xs * 2)
                            .height(ItemWidth - Spacing.xs * 2)
                            .clip(RoundedCornerShape(Radius.large))
                            .background(
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(
                                    alpha = if (index == 0) 0.16f else 0.10f,
                                ),
                            ),
                )
            }
        }
    }
}

@Composable
private fun RailPlaceholderShell(
    modifier: Modifier,
    tag: String,
    content: @Composable () -> Unit,
) {
    Box(
        modifier =
            modifier
                .padding(RailInset)
                .width(RailPanelWidth)
                .fillMaxHeight()
                .clip(RailShape)
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.55f))
                .padding(vertical = Spacing.md, horizontal = Spacing.xs)
                .testTag(tag),
        contentAlignment = Alignment.TopCenter,
    ) {
        content()
    }
}

@Composable
private fun RailBody(
    state: RailUiModel,
    onEvent: (RailEvent) -> Unit,
) {
    val listState = rememberLazyListState()
    val showScrollbar by remember { derivedStateOf { listState.isScrollInProgress } }
    var handledRevealSequence by rememberSaveable { mutableLongStateOf(0L) }
    val revealRequest = state.revealRequest
    LaunchedEffect(revealRequest, state.rows) {
        if (revealRequest == null || revealRequest.sequence == handledRevealSequence) return@LaunchedEffect
        val activeIndex =
            state.rows.indexOfFirst { row ->
                row is ProjectRailRow.Session && row.session.id == revealRequest.sessionId
            }
        if (activeIndex >= 0) {
            handledRevealSequence = revealRequest.sequence
            val visible = listState.layoutInfo.visibleItemsInfo.any { it.index == activeIndex }
            if (!visible) listState.animateScrollToItem(activeIndex)
        }
    }
    Column(modifier = Modifier.fillMaxSize()) {
        RailControls(state = state, onEvent = onEvent)
        Box(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                modifier =
                    Modifier
                        .fillMaxSize()
                        .padding(top = Spacing.xs, bottom = Spacing.xs),
                horizontalAlignment = Alignment.CenterHorizontally,
                userScrollEnabled = true,
            ) {
                items(
                    items = state.rows,
                    key = { it.key },
                    contentType = { it::class },
                ) { row ->
                    RailRow(row = row, state = state, onEvent = onEvent)
                }
                if (state.rows.isEmpty()) {
                    item(key = "rail_no_matches") {
                        Text(
                            text = if (state.preferences.hasActiveFilters) "No matches" else "No sessions yet",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(Spacing.xs).testTag("rail_no_matches"),
                        )
                    }
                }
            }
            RailFade(
                top = true,
                visible = listState.canScrollBackward,
                modifier = Modifier.align(Alignment.TopCenter),
            )
            RailFade(
                top = false,
                visible = listState.canScrollForward,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
            RailScrollbar(
                listState = listState,
                visible = showScrollbar,
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }
    }
}

@Composable
private fun RailFade(
    top: Boolean,
    visible: Boolean,
    modifier: Modifier = Modifier,
) {
    val surface = MaterialTheme.colorScheme.surface
    val brush =
        if (top) {
            Brush.verticalGradient(listOf(surface.copy(alpha = 0.85f), Color.Transparent))
        } else {
            Brush.verticalGradient(listOf(Color.Transparent, surface.copy(alpha = 0.85f)))
        }
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .height(Spacing.compact)
                .alpha(if (visible) 1f else 0f)
                .background(brush)
                .testTag(if (top) "rail_fade_top" else "rail_fade_bottom"),
    )
}

@Composable
private fun RailScrollbar(
    listState: LazyListState,
    visible: Boolean,
    modifier: Modifier = Modifier,
) {
    val color = MaterialTheme.colorScheme.primary
    Box(
        modifier =
            modifier
                .width(3.dp)
                .fillMaxHeight()
                .padding(vertical = Spacing.xs)
                .drawBehind {
                    if (!visible) return@drawBehind
                    val info = listState.layoutInfo
                    val total = info.totalItemsCount
                    if (total <= 0) return@drawBehind
                    val visibleCount = info.visibleItemsInfo.size.coerceAtLeast(1)
                    val first = info.visibleItemsInfo.firstOrNull()?.index ?: 0
                    val fraction = (visibleCount.toFloat() / total).coerceIn(0.08f, 1f)
                    val thumbHeight = size.height * fraction
                    val maxScroll = (total - visibleCount).coerceAtLeast(1)
                    val y = (size.height - thumbHeight) * (first.toFloat() / maxScroll).coerceIn(0f, 1f)
                    drawRoundRect(
                        color = color.copy(alpha = 0.55f),
                        topLeft = Offset(size.width / 2f - 1.dp.toPx(), y),
                        size = Size(2.dp.toPx(), thumbHeight),
                        cornerRadius = CornerRadius(1.dp.toPx()),
                    )
                }
                .testTag("rail_scrollbar"),
    )
}

@Composable
private fun RailControls(
    state: RailUiModel,
    onEvent: (RailEvent) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val prefs = state.preferences
    val allOptionIds = state.projects.map { it.id }.toSet()
    Box(
        modifier = Modifier.fillMaxWidth().padding(top = Spacing.xs),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier =
                Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .combinedClickable(onClick = { open = true })
                    .testTag("rail_controls"),
            contentAlignment = Alignment.Center,
        ) {
            HermesSymbol(
                icon = HermesIcon.Tune,
                size = 14.dp,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                contentDescription = "Rail controls",
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            RailMenuItem("Expand all", "rail_expand_all", selected = false) {
                open = false
                onEvent(RailEvent.ExpandAll)
            }
            RailMenuItem("Collapse all", "rail_collapse_all", selected = false) {
                open = false
                onEvent(RailEvent.CollapseAll)
            }
            RailMenuLabel("Group order")
            RailMenuItem("Recent", "rail_group_recent", prefs.groupOrder == RailGroupOrder.RECENT) {
                open = false
                onEvent(RailEvent.SetGroupOrder(RailGroupOrder.RECENT))
            }
            RailMenuItem("Name", "rail_group_name", prefs.groupOrder == RailGroupOrder.NAME) {
                open = false
                onEvent(RailEvent.SetGroupOrder(RailGroupOrder.NAME))
            }
            RailMenuLabel("Session order")
            RailMenuItem(
                "Recent activity",
                "rail_session_recent",
                prefs.sessionOrder == RailSessionOrder.RECENT_ACTIVITY,
            ) {
                open = false
                onEvent(RailEvent.SetSessionOrder(RailSessionOrder.RECENT_ACTIVITY))
            }
            RailMenuItem("Created", "rail_session_created", prefs.sessionOrder == RailSessionOrder.CREATED) {
                open = false
                onEvent(RailEvent.SetSessionOrder(RailSessionOrder.CREATED))
            }
            RailMenuItem("Name", "rail_session_name", prefs.sessionOrder == RailSessionOrder.NAME) {
                open = false
                onEvent(RailEvent.SetSessionOrder(RailSessionOrder.NAME))
            }
            RailMenuLabel("Filters")
            RailMenuItem("Pinned only", "rail_pinned_only", prefs.pinnedOnly) {
                open = false
                onEvent(RailEvent.SetPinnedOnly(!prefs.pinnedOnly))
            }
            RailMenuLabel("Source")
            RailMenuItem("All sources", "rail_source_all", prefs.source == null) {
                open = false
                onEvent(RailEvent.SetSource(null))
            }
            state.sources.forEach { source ->
                RailMenuItem(source, "rail_source_$source", prefs.source == source) {
                    open = false
                    onEvent(RailEvent.SetSource(source))
                }
            }
            RailMenuLabel("Projects")
            RailMenuItem("All projects", "rail_project_all", prefs.selectedProjects == null) {
                open = false
                onEvent(RailEvent.SetProjectFilter(null))
            }
            state.projects.forEach { project ->
                val label = if (project.ungrouped) "Ungrouped · ${project.label}" else project.label
                val selected = prefs.selectedProjects?.let { project.id in it } ?: true
                RailMenuItem(label, "rail_project_option_${project.id}", selected) {
                    open = false
                    onEvent(
                        RailEvent.SetProjectFilter(prefs.withProjectToggled(project.id, allOptionIds).selectedProjects),
                    )
                }
            }
        }
    }
}

@Composable
private fun RailMenuLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.xs),
    )
}

@Composable
private fun RailMenuItem(
    text: String,
    tag: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (selected) {
                    HermesSymbol(
                        icon = HermesIcon.Check,
                        size = 14.dp,
                        tint = MaterialTheme.colorScheme.primary,
                        contentDescription = "Selected",
                    )
                } else {
                    Spacer(Modifier.width(14.dp))
                }
                Spacer(Modifier.width(Spacing.sm))
                Text(
                    text = text,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        onClick = onClick,
        modifier = Modifier.testTag(tag),
    )
}

@Composable
private fun RailRow(
    row: ProjectRailRow,
    state: RailUiModel,
    onEvent: (RailEvent) -> Unit,
) {
    val tint = projectTint(row.tint)
    val neutral = MaterialTheme.colorScheme.surfaceVariant
    // Expanded header and the sessions below it share one tint; only a collapsed header is
    // stronger so groups still read as blocks while folded.
    val alpha = if (row is ProjectRailRow.Header && row.collapsed) 0.26f else 0.17f
    val container = (tint ?: neutral).copy(alpha = alpha)
    val shape = groupShape(row.firstInGroup, row.lastInGroup)
    Box(
        modifier =
            Modifier
                .width(ItemWidth)
                .padding(bottom = if (row.lastInGroup) Spacing.xs else 0.dp),
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(container),
        ) {
            when (row) {
                is ProjectRailRow.Header -> HeaderRow(row, tint, onEvent)
                is ProjectRailRow.Repo -> LabelRow("${row.label} · ${row.count}", tint)
                is ProjectRailRow.Lane -> LabelRow("${row.label} · ${row.count}", tint)
                is ProjectRailRow.Session -> SessionRow(row, state, tint, onEvent)
                is ProjectRailRow.Old ->
                    RailActionRow(
                        label = "old·${row.count} ${if (row.expanded) "▾" else "▸"}",
                        tint = tint,
                        tag = "rail_old_${row.projectId}",
                    ) {
                        onEvent(RailEvent.ToggleOld(row.projectId))
                    }
                is ProjectRailRow.LoadMore ->
                    RailActionRow("Load more", tint, "rail_load_more") {
                        onEvent(RailEvent.LoadMore(row.projectId, row.cursor))
                    }
                is ProjectRailRow.Loading ->
                    RailActionRow("Loading…", tint, "rail_loading_${row.projectId}") {}
                is ProjectRailRow.Truncated ->
                    RailActionRow("Refresh", tint, "rail_truncated") {
                        onEvent(RailEvent.Retry)
                    }
            }
        }
    }
}

private fun groupShape(
    first: Boolean,
    last: Boolean,
): Shape {
    val top = if (first) Radius.medium else 0.dp
    val bottom = if (last) Radius.medium else 0.dp
    return RoundedCornerShape(
        topStart = top,
        topEnd = top,
        bottomStart = bottom,
        bottomEnd = bottom,
    )
}

@Composable
private fun CompactHeaderRow(
    row: ProjectRailRow.Header,
    tint: Color?,
    onEvent: (RailEvent) -> Unit,
) {
    val spine = tint ?: MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
        modifier =
            Modifier
                .fillMaxWidth()
                .combinedClickable(onClick = { onEvent(RailEvent.ToggleProject(row.projectId)) })
                .padding(vertical = Spacing.xs, horizontal = Spacing.xs)
                .testTag("rail_project_${row.projectId}"),
    ) {
        Box(
            Modifier
                .width(2.dp)
                .height(Spacing.md)
                .clip(CircleShape)
                .background(spine),
        )
        val iconText = row.icon?.takeIf { it.isNotBlank() } ?: row.label.take(1).uppercase()
        Text(
            text = iconText,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            textAlign = TextAlign.Center,
        )
        Text(
            text = row.label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).testTag("rail_project_name_${row.projectId}"),
        )
        Text(
            text =
                buildString {
                    append(row.count)
                    if (row.pinnedCount > 0) append(" · 📌${row.pinnedCount}")
                    append(" ▾")
                },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.testTag("rail_project_count_${row.projectId}"),
        )
    }
}

@Composable
private fun HeaderRow(
    row: ProjectRailRow.Header,
    tint: Color?,
    onEvent: (RailEvent) -> Unit,
) {
    if (!row.collapsed) {
        CompactHeaderRow(row, tint, onEvent)
        return
    }
    val spine = tint ?: MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .combinedClickable(onClick = { onEvent(RailEvent.ToggleProject(row.projectId)) })
                .padding(vertical = Spacing.xs, horizontal = 2.dp)
                .testTag("rail_project_${row.projectId}"),
    ) {
        Box(Modifier.matchParentSize()) {
            Box(
                Modifier
                    .width(3.dp)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(spine),
            )
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
        ) {
            val iconText = row.icon?.takeIf { it.isNotBlank() } ?: row.label.take(1).uppercase()
            val kodeinEmoji =
                remember(iconText) {
                    // inventory: handled — no emoji found means the text placeholder is used
                    runCatching { emojiFromChar(iconText) }.getOrNull()
                }
            Box(modifier = Modifier.size(IconSize), contentAlignment = Alignment.Center) {
                if (kodeinEmoji != null) {
                    NotoImageEmoji(
                        emoji = kodeinEmoji,
                        placeholder = {
                            Text(
                                text = iconText,
                                style = MaterialTheme.typography.headlineSmall,
                                maxLines = 1,
                                textAlign = TextAlign.Center,
                            )
                        },
                        modifier = Modifier.size(IconSize),
                    )
                } else {
                    Text(
                        text = iconText,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = row.label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().testTag("rail_project_name_${row.projectId}"),
            )
            Text(
                text =
                    buildString {
                        append(row.count)
                        if (row.pinnedCount > 0) append(" · 📌${row.pinnedCount}")
                        append(if (row.collapsed) " ▸" else " ▾")
                    },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("rail_project_count_${row.projectId}"),
            )
        }
    }
}

@Composable
private fun LabelRow(
    label: String,
    tint: Color?,
) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = (tint ?: MaterialTheme.colorScheme.onSurfaceVariant).copy(alpha = 0.82f),
        textAlign = TextAlign.Center,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 2.dp),
    )
}

@Composable
private fun SessionRow(
    row: ProjectRailRow.Session,
    state: RailUiModel,
    tint: Color?,
    onEvent: (RailEvent) -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val display = state.displayFor(row)
    val alpha = if (display.stale && !display.active) 0.38f else 1f
    val id = display.id
    Box(
        modifier =
            Modifier
                .width(ItemWidth)
                .testTag("rail_item_$id")
                .combinedClickable(
                    onClick = { onEvent(RailEvent.Switch(id)) },
                    onLongClick = { menuOpen = true },
                ),
    ) {
        if (display.active) {
            Box(
                Modifier
                    .offset(x = -2.dp)
                    .width(3.dp)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
                    .testTag("rail_active_bar"),
            )
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.width(ItemWidth).padding(vertical = CellPad),
        ) {
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text("Edit icon / name") },
                    onClick = {
                        menuOpen = false
                        onEvent(RailEvent.Edit(id))
                    },
                )
                DropdownMenuItem(
                    text = { Text(if (display.pinned) "Unpin" else "Pin") },
                    onClick = {
                        menuOpen = false
                        onEvent(RailEvent.TogglePin(id))
                    },
                )
                DropdownMenuItem(
                    text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                    onClick = {
                        menuOpen = false
                        onEvent(RailEvent.Delete(id))
                    },
                )
            }
            val iconText = display.icon.ifEmpty { display.title.take(1).uppercase() }
            val kodeinEmoji =
                remember(iconText) {
                    // inventory: handled — no emoji found means the text placeholder is used
                    runCatching { emojiFromChar(iconText) }.getOrNull()
                }
            Box(modifier = Modifier.size(IconSize), contentAlignment = Alignment.Center) {
                if (kodeinEmoji != null) {
                    NotoImageEmoji(
                        emoji = kodeinEmoji,
                        placeholder = {
                            Text(
                                text = iconText,
                                style = MaterialTheme.typography.headlineSmall,
                                maxLines = 1,
                                textAlign = TextAlign.Center,
                            )
                        },
                        modifier = Modifier.size(IconSize),
                    )
                } else {
                    Box(
                        modifier =
                            Modifier
                                .matchParentSize()
                                .clip(CircleShape)
                                .background(
                                    if (display.avatarIsFallbackColor) {
                                        railColorFor(id).copy(alpha = 0.18f * alpha)
                                    } else {
                                        Color.Transparent
                                    },
                                )
                                .testTag("rail_disc_$id"),
                    )
                    Text(
                        text = iconText,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        textAlign = TextAlign.Center,
                        color =
                            if (display.avatarIsFallbackColor) {
                                railColorFor(id).copy(alpha = alpha)
                            } else {
                                Color.Unspecified
                            },
                    )
                }
                if (display.pinned) {
                    Box(
                        Modifier
                            .align(Alignment.TopEnd)
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                            .testTag("pinned_badge"),
                        contentAlignment = Alignment.Center,
                    ) {
                        HermesSymbol(
                            icon = HermesIcon.PushPin,
                            size = 8.dp,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            contentDescription = "Pinned",
                        )
                    }
                }
            }
            Spacer(Modifier.height(CellPad))
            Text(
                text = display.title,
                style =
                    MaterialTheme.typography.labelSmall.copy(
                        lineBreak = LineBreak.Paragraph,
                        fontSize = MaterialTheme.typography.labelSmall.fontSize,
                    ),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier =
                    Modifier
                        .width(ItemWidth)
                        .padding(horizontal = Spacing.xs)
                        .testTag("rail_name_$id"),
                color =
                    if (display.active) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha)
                    },
                fontWeight = if (display.active) FontWeight.SemiBold else FontWeight.Normal,
            )
        }
    }
}

@Composable
private fun RailActionRow(
    label: String,
    tint: Color?,
    tag: String,
    onClick: () -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .combinedClickable(onClick = onClick)
                .padding(vertical = Spacing.xs, horizontal = 2.dp)
                .testTag(tag),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = (tint ?: MaterialTheme.colorScheme.onSurfaceVariant).copy(alpha = 0.9f),
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
