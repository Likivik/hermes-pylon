package com.m57.hermescontrol.ui.chat

import com.m57.hermescontrol.data.ws.rpc.generated.CompleteSlashParams
import com.m57.hermescontrol.data.ws.rpc.generated.CompleteSlashResult
import com.m57.hermescontrol.data.ws.rpc.generated.CompletionItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** What the composer's slash-completion dropdown shows. Empty [items] means hidden. */
data class SlashCompletionUi(
    val items: List<CompletionItem> = emptyList(),
    val selectedIndex: Int = 0,
    val replaceFrom: Int = 0,
) {
    val isVisible: Boolean get() = items.isNotEmpty()

    val selectedItem: CompletionItem? get() = items.getOrNull(selectedIndex)
}

/** Result of accepting a completion: the new composer text and where the cursor belongs. */
data class SlashCompletionAccept(
    val text: String,
    val cursor: Int,
)

/**
 * Pure state machine behind the gateway slash-completion popover.
 *
 * Typing text starting with `/` schedules one `complete.slash` call after [debounceMs]; a newer
 * input cancels/ignores the older answer (latest-wins), and any failure or empty result simply
 * hides the dropdown — completion is advisory and never surfaces an error.
 */
class SlashCompletionController(
    private val scope: CoroutineScope,
    private val complete: suspend (CompleteSlashParams) -> CompleteSlashResult?,
    private val debounceMs: Long = DEBOUNCE_MS,
) {
    private val _state = MutableStateFlow(SlashCompletionUi())
    val state: StateFlow<SlashCompletionUi> = _state.asStateFlow()

    private var currentText: String = ""
    private var generation: Long = 0L
    private var debounceJob: Job? = null

    /** Feed the composer's current text; non-slash input clears the dropdown immediately. */
    fun onTextChanged(
        text: String,
        sessionId: String?,
        profile: String?,
    ) {
        currentText = text
        generation++
        debounceJob?.cancel()
        // A slash at the start of the text or at the start of a word opens a
        // completion query (the gateway's replaceFrom points at that slash).
        val slashQuery = text.startsWith("/") || Regex("""\s/\S*$""").containsMatchIn(text)
        if (!slashQuery) {
            _state.value = SlashCompletionUi()
            return
        }
        val token = generation
        debounceJob =
            scope.launch {
                delay(debounceMs)
                val result =
                    try {
                        complete(
                            CompleteSlashParams(
                                text = text,
                                sessionId = sessionId,
                                profile = profile,
                            ),
                        )
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        // Completion is advisory: an RPC failure hides the dropdown.
                        null
                    }
                if (token != generation) return@launch
                val items = result?.items.orEmpty()
                _state.value =
                    if (items.isEmpty()) {
                        SlashCompletionUi()
                    } else {
                        SlashCompletionUi(
                            items = items,
                            selectedIndex = 0,
                            replaceFrom = (result?.replaceFrom?.toInt() ?: 0).coerceAtLeast(0),
                        )
                    }
            }
    }

    fun moveSelection(delta: Int) {
        val ui = _state.value
        if (!ui.isVisible) return
        val next = (ui.selectedIndex + delta).coerceIn(0, ui.items.lastIndex)
        if (next != ui.selectedIndex) _state.value = ui.copy(selectedIndex = next)
    }

    /** Accept item [index] (default: the highlighted one), replacing the text from replaceFrom onward. */
    fun accept(index: Int = _state.value.selectedIndex): SlashCompletionAccept? {
        val ui = _state.value
        if (!ui.isVisible) return null
        val item = ui.items.getOrNull(index) ?: return null
        val from = ui.replaceFrom.coerceIn(0, currentText.length)
        val newText = currentText.take(from) + item.text
        currentText = newText
        generation++
        debounceJob?.cancel()
        _state.value = SlashCompletionUi()
        return SlashCompletionAccept(text = newText, cursor = newText.length)
    }

    /** Escape: hide without touching the composer text. */
    fun dismiss() {
        generation++
        debounceJob?.cancel()
        _state.value = SlashCompletionUi()
    }

    companion object {
        const val DEBOUNCE_MS: Long = 150L
    }
}
