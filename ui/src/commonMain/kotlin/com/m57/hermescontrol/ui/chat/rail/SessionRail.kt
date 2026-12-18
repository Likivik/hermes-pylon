package com.m57.hermescontrol.ui.chat.rail

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.m57.hermescontrol.theme.Radius
import com.m57.hermescontrol.theme.Spacing
import com.m57.hermescontrol.ui.icons.HermesIcon
import com.m57.hermescontrol.ui.icons.HermesSymbol
import org.kodein.emoji.*
import org.kodein.emoji.compose.NotoImageEmoji
import sh.calvin.reorderable.ReorderableCollectionItemScope
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import kotlin.math.roundToInt

/** The rail's corner radius is the `medium` token: 12 dp. */
val RailShape = RoundedCornerShape(Radius.medium)

/** The avatar square: Telegram measures 30 dp and so do we. */
private val IconSize = 30.dp

/** Vertical air inside a cell. One constant: the pad above the avatar and the gap under it. */
private val CellPad = 2.dp

/** Content column: the width a cell and its name actually get. */
val RailWidth = 64.dp

/**
 * The floating card's own padding. Declared once: the body, the retry pill and the placeholder
 * strips all sit at exactly this distance from the card's edge, and three copies of 7 dp is
 * drift. The card keeps 7 dp of vertical margin too, which is what makes it float.
 */
private val RailInset = 7.dp

/**
 * The surface is exactly the content column. The 7 dp around it is an outer margin, so the gutter
 * is transparent: `Surface` paints its fill after the caller's modifier chain, and padding applied
 * there stays unpainted.
 */
val RailPanelWidth = RailWidth

/** A cell takes the whole content column — the padding lives on the card, not inside the cell. */
val ItemWidth = RailWidth

/**
 * C7 floating rail — best-practices rewrite.
 *
 * Composition root only: receives one immutable [RailUiModel], emits [RailEvent]s.
 * LazyColumn (any list length), sh.calvin.reorderable drag (long-press, pinned/
 * stale sections non-draggable), archive drawer for stale.
 */
@Composable
fun SessionRail(
    state: RailUiModel,
    onEvent: (RailEvent) -> Unit,
    modifier: Modifier = Modifier,
    glassModifier: Modifier = Modifier,
) {
    // An empty rail must say why it is empty. Every status owns a body: a failed request gets a
    // retry pill, an account with no sessions says so, and the first load draws skeletons. The
    // rail used to return before composing anything, which made all three look like a feature
    // that had been removed.
    if (state.sessions.isEmpty()) {
        when (val status = state.status) {
            is RailLoadStatus.Unavailable -> RailUnavailablePill(status, onEvent, modifier)
            RailLoadStatus.Empty -> RailEmptyStrip(modifier)
            RailLoadStatus.Loading -> RailLoadingStrip(modifier)
            // Ready with no rows cannot happen — railLoadStatusOf returns Empty for a zero-row
            // success. If it ever does, an empty surface is the honest draw.
            RailLoadStatus.Ready -> Unit
        }
        return
    }

    val groups =
        remember(state.sessions, state.pinnedSessionIds, state.order) {
            groupRail(state.sessions, state.pinnedSessionIds, state.order)
        }
    val glassed = glassModifier != Modifier
    val railColor = if (glassed) Color.Transparent else MaterialTheme.colorScheme.surface

    Surface(
        shape = RailShape,
        color = railColor,
        tonalElevation = 0.dp,
        shadowElevation = 4.dp,
        // The transcript gradient behind would otherwise swallow the card's edge: a hairline at
        // 12% is what makes a floating panel legible without a backdrop blur.
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.12f)),
        modifier =
            modifier
                // Vertical margin lives HERE (component-owned placement) so every caller —
                // ChatScreen, previews, tests — gets the identical floating card with one source
                // of truth. The card hugs the leading edge: an extra side gap costs the phone
                // 14 dp of transcript for a shadow nobody asked for.
                .padding(RailInset)
                .width(RailPanelWidth)
                .fillMaxHeight()
                // Single rounded clip = the ONLY containment boundary.
                .clip(RailShape)
                .then(glassModifier)
                .testTag("rail_surface"),
    ) {
        RailBody(groups = groups, state = state, onEvent = onEvent)
    }
}

/**
 * The rail with nothing to show but a reason: one tappable pill that retries the
 * REST listing (or opens sign-in when the session expired).
 *
 * This is the fix for "the rail disappeared": previously an empty list returned
 * before anything was composed, so a failed request and an empty account looked
 * identical — both invisible.
 */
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

/**
 * The rail with nothing in it and nothing wrong: the server answered, the account has no sessions.
 *
 * Deliberately quiet — it is a state, not an error — and deliberately present, so "no sessions yet"
 * never has to be inferred from an absence of pixels.
 */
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

/**
 * The first load, before any listing has landed: two skeleton cells.
 *
 * Static, not animated on purpose — an indeterminate shimmer makes every compose test that renders
 * the rail wait forever for idle.
 */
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

/** Shared chrome for a rail that has no rows: same width, shape and inset as the pill surface. */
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
    groups: RailGroups,
    state: RailUiModel,
    onEvent: (RailEvent) -> Unit,
) {
    Box(modifier = Modifier.fillMaxSize()) {
        // LazyColumn over the FULL visible list (pinned + fresh), archive appends
        // its items after the chip when open. Drag via reorderable lib; items carry
        // stable keys so WS refreshes can't desync anything.
        val listState = androidx.compose.foundation.lazy.rememberLazyListState()
        val dragState =
            rememberReorderableLazyListState(listState) { from, to ->
                // Item keys are session ids — the library hands them straight back.
                val fromId = from.key as? String ?: return@rememberReorderableLazyListState
                val arranged =
                    (
                        groups.pinned.map { it.id } + groups.fresh.map { it.id } +
                            if (state.archiveOpen) groups.stale.map { it.id } else emptyList()
                    )
                        .toMutableList()
                val currentIndex = arranged.indexOf(fromId)
                if (currentIndex == -1) return@rememberReorderableLazyListState
                arranged.removeAt(currentIndex)
                // to.index is the LAZYCOLUMN index (0 = reorder-mode DoneChip header),
                // while `arranged` is session ids only — offset by the header so the
                // drop lands on the visually targeted slot (library docs: adjust
                // indices when headers/footers are present).
                val targetIndex = (to.index - 1).coerceAtLeast(0)
                arranged.add(targetIndex, fromId)
                onEvent(RailEvent.Reorder(mergeArrangement(groups, arranged)))
            }
        // In reorder mode every item is grabbable (long-press-drag), not just the
        // default-draggable subset.
        val reordering = state.reordering

        LazyColumn(
            state = listState,
            modifier =
                Modifier
                    .fillMaxSize()
                    // No horizontal padding: the cell IS the column. The 7 dp lives outside the
                    // surface as a transparent margin, so cells sit flush against the card's edge.
                    .padding(top = Spacing.xs, bottom = Spacing.xs),
            horizontalAlignment = Alignment.CenterHorizontally,
            userScrollEnabled = true,
        ) {
            val visible =
                groups.pinned + groups.fresh +
                    if (state.archiveOpen) groups.stale else emptyList()
            // Reorder-mode header: an explicit "Done" exit so the mode can't trap
            // the user (archive chip is not always present).
            if (reordering) {
                item(key = "reorder_done") {
                    DoneChip(onClick = { onEvent(RailEvent.ToggleReorder) })
                }
            }
            items(items = visible, key = { it.id }) { session ->
                val display = state.displayFor(session)
                ReorderableItem(
                    state = dragState,
                    key = session.id,
                    // Reorder mode: EVERY item grabbable; otherwise only the
                    // default-draggable subset.
                    enabled = reordering || display.draggable,
                    modifier = Modifier.fillMaxWidth(),
                ) { isDragging ->
                    RailItem(
                        display = display,
                        dragging = isDragging,
                        onEvent = onEvent,
                        // Long-press drag handle regardless of mode; in reorder
                        // mode the long-press opens the drag, not the popup.
                        reordering = reordering,
                        dragModifier = Modifier.longPressDraggableHandle(),
                    )
                }
            }
            if (groups.stale.isNotEmpty()) {
                item(key = "archive_chip") {
                    ArchiveChip(
                        count = groups.stale.size,
                        open = state.archiveOpen,
                        onClick = { onEvent(RailEvent.ArchiveToggle(!state.archiveOpen)) },
                    )
                }
            }
        }

        // Styled scrollbar: thin rounded brand-colored thumb, only while scrolling.
        val showBar = listState.isScrollInProgress
        val canScroll =
            listState.layoutInfo.totalItemsCount > 0 &&
                listState.layoutInfo.visibleItemsInfo.size < listState.layoutInfo.totalItemsCount
        if (showBar && canScroll) {
            val layout = listState.layoutInfo
            val viewport = layout.viewportSize.height.toFloat().coerceAtLeast(1f)
            val total = layout.totalItemsCount
            val visibleCount = layout.visibleItemsInfo.size.coerceAtLeast(1)
            val first = layout.visibleItemsInfo.firstOrNull()
            val progress =
                if (first != null && total > visibleCount) {
                    (
                        (first.index + first.offset.toFloat() / first.size.coerceAtLeast(1)) /
                            (total - visibleCount)
                    ).coerceIn(0f, 1f)
                } else {
                    0f
                }
            val thumbFraction = (visibleCount.toFloat() / total).coerceIn(0.08f, 1f)
            Box(
                Modifier
                    .fillMaxHeight()
                    .width(3.dp)
                    .align(Alignment.CenterEnd)
                    .offset(x = (-2).dp),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(thumbFraction)
                        .offset {
                            androidx.compose.ui.unit.IntOffset(
                                0,
                                ((viewport - viewport * thumbFraction) * progress).roundToInt(),
                            )
                        }
                        .clip(RoundedCornerShape(Radius.extraSmall))
                        .background(com.m57.hermescontrol.theme.HermesPurple.copy(alpha = 0.45f)),
                )
            }
        }
    }
}

@Composable
private fun ReorderableCollectionItemScope.RailItem(
    display: RailItemDisplay,
    dragging: Boolean,
    onEvent: (RailEvent) -> Unit,
    reordering: Boolean,
    dragModifier: Modifier,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val alpha = if (display.stale && !display.active) 0.38f else 1f
    val id = display.session.id

    Box(
        modifier =
            Modifier
                .width(ItemWidth)
                // E2E hook: stable node selection regardless of label text.
                .testTag("rail_item_$id")
                .zIndex(if (dragging) 1f else 0f)
                // combinedClickable first, then the drag handle OUTERMOST so it
                // gets first shot at the long-press in reorder mode.
                .then(
                    if (reordering) {
                        // Reorder mode: the drag handle owns the pointer. combinedClickable's
                        // tap recognizer claims the down (innermost wins arbitration) and
                        // starves detectDragGesturesAfterLongPress — the dragon never starts
                        // (e2e-80 diagnostic: onMove never fires). Give the item NO click
                        // recognizer in reorder mode; the explicit Done chip exits the mode.
                        Modifier
                    } else {
                        Modifier.combinedClickable(
                            interactionSource =
                                remember(
                                    id,
                                ) { androidx.compose.foundation.interaction.MutableInteractionSource() },
                            indication =
                                androidx.compose.material3.ripple(
                                    color = com.m57.hermescontrol.theme.HermesPurple,
                                ),
                            onClick = { onEvent(RailEvent.Switch(id)) },
                            onLongClick = { menuOpen = true },
                        )
                    },
                )
                .then(dragModifier),
    ) {
        // One marker for the active session: a bar in the card's padding, so it reads as an edge
        // accent and costs the name no width. The old fill-plus-glow is gone — three signals for
        // one state, and the fill muddied whatever glyph sat on top of it.
        if (display.active) {
            Box(
                Modifier
                    .offset(x = -RailInset)
                    .width(4.dp)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(com.m57.hermescontrol.theme.HermesPurple)
                    .testTag("rail_active_bar"),
            )
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier =
                Modifier
                    .width(ItemWidth)
                    .padding(vertical = CellPad),
        ) {
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                if (!reordering) {
                    DropdownMenuItem(
                        text = { Text("Reorder") },
                        onClick = {
                            menuOpen = false
                            onEvent(RailEvent.ToggleReorder)
                        },
                    )
                }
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
            val iconText = display.icon.ifEmpty { display.label.take(1).uppercase() }
            // Telegram-like: animated (Noto) emoji when the icon is an emoji
            // AND Noto has an animation for it; letter fallbacks stay Text.
            // Animate once on appear (iterations=1) — no looping noise.
            val kodeinEmoji =
                remember(iconText) {
                    // inventory: handled — no emoji found means the text placeholder is used
                    runCatching { emojiFromChar(iconText) }.getOrNull()
                }
            Box(modifier = Modifier.size(IconSize), contentAlignment = Alignment.Center) {
                if (kodeinEmoji != null) {
                    // Static SVG emoji, not NotoAnimatedEmoji: the Lottie path
                    // needs Skiko's Skottie extension, which CMP 1.13 no longer
                    // bundles and whose wasm side module is not registered by
                    // this app's webpack entry. Composing an animated rail icon
                    // cancels the session list with "Can't wrap nullptr".
                    NotoImageEmoji(
                        emoji = kodeinEmoji,
                        // Static emoji Text placeholder: shows instantly on device
                        // and remains in screenshot renders / offline (where the
                        // SVG fetch fails) — no blank gaps.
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
                    // A letter needs a shape under it: bare text on a floating card reads as a
                    // stray glyph, and the disc is what makes a column of initials look like a
                    // column of targets.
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
                            .size(4.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                            // Tagged so the pin contract (dot present ⇔ pinned) is
                            // assertable — the E2E used to only check the popup label.
                            .testTag("pinned_dot"),
                    )
                }
            }
            Spacer(Modifier.height(CellPad))
            Text(
                text = display.label,
                style =
                    MaterialTheme.typography.labelSmall.copy(
                        // TextStyle.lineBreak (Compose 1.4+) controls word-boundary breaking.
                        // LineBreak.Paragraph keeps words intact — no mid-word splits across lines.
                        lineBreak = LineBreak.Paragraph,
                        fontSize = MaterialTheme.typography.labelSmall.fontSize,
                    ),
                // Up to three lines, then an ellipsis — the way a chat list grows a title with the
                // text instead of always reserving three lines. The cell is the whole 64 dp column,
                // so the name gets 56 dp: roughly thirteen characters a line instead of nine.
                // Guarded by RailNameWrapTest.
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
                        com.m57.hermescontrol.theme.HermesPurple
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha)
                    },
                fontWeight = if (display.active) FontWeight.SemiBold else FontWeight.Normal,
            )
        }
    }
}

@Composable
private fun DoneChip(onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier =
            Modifier
                .width(ItemWidth)
                .combinedClickable(onClick = onClick)
                .padding(vertical = Spacing.xs),
    ) {
        Text(
            text = "✓ Done",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun ArchiveChip(
    count: Int,
    open: Boolean,
    onClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier =
            Modifier
                .width(ItemWidth)
                .combinedClickable(onClick = onClick)
                .padding(vertical = Spacing.xs),
    ) {
        Text(
            text = if (open) "▲" else "▾",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
        )
        Text(
            text = "old·$count",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            textAlign = TextAlign.Center,
        )
    }
}
