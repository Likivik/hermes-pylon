package com.m57.hermescontrol.data.config

import kotlinx.serialization.Serializable

/**
 * How one kind of transcript item is presented.
 *
 * [SHOWN] and [COLLAPSED] both render the card; they differ in whether it starts folded. [HIDDEN]
 * renders nothing — except a tool call that is still running, which keeps one progress line so the
 * screen does not go silent while work is happening.
 */
@Serializable
enum class ChatItemVisibility { SHOWN, COLLAPSED, HIDDEN }

/** Which Enter combination submits the composer. Other modifier combos are not handled. */
@Serializable
enum class ComposerSendMode { ENTER_SENDS, SHIFT_ENTER_SENDS }

/**
 * The chat settings, with their rules in one place.
 *
 * They used to be three loose values pushed through five files, with the allowed stops declared
 * twice (`AuthManager` and `InMemoryAuthStore`) and the delay range hard-coded in the slider.
 * This is a view over the persisted fields, not a new on-disk shape: [ServerStoreState] keeps its
 * flat fields, so no install has to migrate.
 */
data class ChatPrefs(
    val fontScale: Float = 1.0f,
    val typingEffectEnabled: Boolean = true,
    val typingDelayMs: Int = 30,
    val reasoningVisibility: ChatItemVisibility = ChatItemVisibility.COLLAPSED,
    val toolVisibility: ChatItemVisibility = ChatItemVisibility.COLLAPSED,
    val sendMode: ComposerSendMode = ComposerSendMode.ENTER_SENDS,
) {
    fun normalized(): ChatPrefs =
        copy(
            fontScale = if (fontScale.isFinite()) FONT_SCALE_STOPS.minBy { kotlin.math.abs(it - fontScale) } else 1.0f,
            typingDelayMs = typingDelayMs.coerceIn(MIN_DELAY_MS, MAX_DELAY_MS),
        )

    companion object {
        val FONT_SCALE_STOPS = listOf(0.85f, 1.0f, 1.15f, 1.3f, 1.5f)
        const val MIN_DELAY_MS = 10
        const val MAX_DELAY_MS = 100
    }
}

/**
 * The only mapping from the stored fields to [ChatPrefs].
 *
 * Every field appears here once, and again in [withChatPrefs]. That is the point: the previous shape
 * had five call sites copying fields by hand, so a field added to [ChatPrefs] could persist nothing
 * and say nothing. A whole-object round-trip test now fails on the day one side is forgotten.
 */
fun ServerStoreState.toChatPrefs(): ChatPrefs =
    ChatPrefs(
        fontScale = chatFontScale,
        typingEffectEnabled = typingEffectEnabled,
        typingDelayMs = typingEffectDelayMs,
        reasoningVisibility = reasoningVisibility,
        toolVisibility = toolVisibility,
        sendMode = composerSendMode,
    ).normalized()

/** The write half of [toChatPrefs]. */
fun ServerStoreState.withChatPrefs(prefs: ChatPrefs): ServerStoreState {
    val next = prefs.normalized()
    return copy(
        chatFontScale = next.fontScale,
        typingEffectEnabled = next.typingEffectEnabled,
        typingEffectDelayMs = next.typingDelayMs,
        reasoningVisibility = next.reasoningVisibility,
        toolVisibility = next.toolVisibility,
        composerSendMode = next.sendMode,
    )
}
