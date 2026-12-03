package com.m57.hermescontrol.data.config

/**
 * The three chat settings, with their rules in one place.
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
