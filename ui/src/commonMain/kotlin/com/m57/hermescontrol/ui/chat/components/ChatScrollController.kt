package com.m57.hermescontrol.ui.chat.components

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import com.m57.hermescontrol.ui.chat.SubagentIndicator
import com.m57.hermescontrol.ui.chat.TodoItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * One scroll command queue for the bottom-anchored transcript.
 *
 * The list is rendered with `reverseLayout = true` over a tail-first timeline: index 0, offset 0
 * is the bottom edge. "Following" is never latched — it is the live position test
 * [ChatScrollableState.isAtBottom] — so a drag-away unfollows on the first pixel, and a tail
 * message arriving mid-drag cannot yank the list.
 */
sealed interface ChatScrollIntent {
    /** Animated or instant jump to the bottom edge (send, FAB, sticky bar). */
    data class ToBottom(val animated: Boolean) : ChatScrollIntent

    /** Jump to a reverse-timeline index (search match). */
    data class JumpToItem(val index: Int, val offset: Int = 0, val animated: Boolean = true) : ChatScrollIntent
}

/** The list primitives the controller needs; a fake implements this in tests. */
interface ChatScrollableState {
    val isAtBottom: Boolean

    fun atBottomChanges(): Flow<Boolean>

    /** Pending request applied on the next measure pass; safe before the new tail row is laid out. */
    fun requestBottom()

    suspend fun scrollToItem(
        index: Int,
        offset: Int = 0,
        animated: Boolean = false,
    )
}

private class LazyListChatScrollableState(
    private val state: LazyListState,
) : ChatScrollableState {
    override val isAtBottom: Boolean
        get() = state.firstVisibleItemIndex == 0 && state.firstVisibleItemScrollOffset == 0

    override fun atBottomChanges(): Flow<Boolean> = snapshotFlow { isAtBottom }.distinctUntilChanged()

    override fun requestBottom() {
        state.requestScrollToItem(0, 0)
    }

    override suspend fun scrollToItem(
        index: Int,
        offset: Int,
        animated: Boolean,
    ) {
        if (animated) {
            state.animateScrollToItem(index, offset)
        } else {
            state.scrollToItem(index, offset)
        }
    }
}

/**
 * The only writer of transcript scroll position.
 *
 * - Tail growth ([onTailChanged]) requests the bottom only when the live position is exactly at
 *   index 0, offset 0. Away from the bottom it issues nothing.
 * - User actions ([userSent], [resumeFollowing], [jumpToItem]) are serialized through a single
 *   intent consumer, so no two scroll coroutines race.
 */
class ChatScrollController(
    private val listState: ChatScrollableState,
    scope: CoroutineScope,
) {
    constructor(
        listState: LazyListState,
        scope: CoroutineScope,
    ) : this(LazyListChatScrollableState(listState), scope)

    private val job = SupervisorJob(scope.coroutineContext[Job])
    private val consumerScope = CoroutineScope(scope.coroutineContext + job)
    private val intents = Channel<ChatScrollIntent>(Channel.UNLIMITED)
    private val following = mutableStateOf(true)
    private var lastTailKey: Any? = null

    /** Derived from the live list position: index 0, offset 0 is the bottom edge. */
    val isFollowingBottom: Boolean get() = following.value

    init {
        consumerScope.launch {
            listState.atBottomChanges().collect { following.value = it }
        }
        consumerScope.launch {
            for (intent in intents) handle(intent)
        }
    }

    /**
     * Call from a `SideEffect` after the new items were composed and before the measure pass:
     * when the position is at the bottom, the pending bottom request lands on the same measure.
     */
    fun onTailChanged(tailKey: Any?) {
        if (tailKey == lastTailKey) return
        lastTailKey = tailKey
        if (listState.isAtBottom) listState.requestBottom()
    }

    fun userSent() {
        intents.trySend(ChatScrollIntent.ToBottom(animated = true))
    }

    fun resumeFollowing() {
        intents.trySend(ChatScrollIntent.ToBottom(animated = true))
    }

    fun jumpToItem(
        index: Int,
        animated: Boolean = true,
    ) {
        intents.trySend(ChatScrollIntent.JumpToItem(index = index, animated = animated))
    }

    fun showFab(contentPresent: Boolean): Boolean = !isFollowingBottom && contentPresent

    fun close() {
        job.cancel()
        intents.close()
    }

    private suspend fun handle(intent: ChatScrollIntent) {
        when (intent) {
            is ChatScrollIntent.ToBottom -> listState.scrollToItem(0, 0, intent.animated)
            is ChatScrollIntent.JumpToItem -> listState.scrollToItem(intent.index, intent.offset, intent.animated)
        }
    }
}

fun tailContentKey(
    messages: List<*>,
    streamingMessage: Any?,
    isThinking: Boolean,
    subagentIndicators: List<SubagentIndicator>,
    todos: List<TodoItem>,
    clarifyRequest: Any?,
): Any =
    listOf(
        messages.size,
        streamingMessage?.hashCode() ?: 0,
        isThinking,
        stickySubagentBarLayoutKey(subagentIndicators, todos),
        clarifyRequest?.hashCode() ?: 0,
    )

data class StickySubagentBarLayoutKey(
    val activeSubagentCount: Int,
    val firstActiveSubagentGoal: String?,
    val activeTodoCount: Int,
    val firstActiveTodoContent: String?,
)

private fun stickySubagentBarLayoutKey(
    indicators: List<SubagentIndicator>,
    todos: List<TodoItem>,
): StickySubagentBarLayoutKey {
    val activeSubagents = indicators.filter { it.isRunning }
    val activeTodos = todos.filter { it.isInProgress }
    return StickySubagentBarLayoutKey(
        activeSubagentCount = activeSubagents.size,
        firstActiveSubagentGoal = activeSubagents.firstOrNull()?.goal?.takeIf { it.isNotBlank() },
        activeTodoCount = activeTodos.size,
        firstActiveTodoContent = activeTodos.firstOrNull()?.content?.takeIf { it.isNotBlank() },
    )
}

@Composable
fun rememberChatScrollController(
    listState: LazyListState,
    scope: CoroutineScope,
): ChatScrollController {
    val controller = remember(listState, scope) { ChatScrollController(listState, scope) }
    DisposableEffect(controller) {
        onDispose { controller.close() }
    }
    return controller
}
