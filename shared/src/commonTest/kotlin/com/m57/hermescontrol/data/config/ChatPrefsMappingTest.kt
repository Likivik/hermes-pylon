package com.m57.hermescontrol.data.config

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The mapping between [ChatPrefs] and the flat stored fields.
 *
 * The test compares whole objects: it fails the day someone adds a field to [ChatPrefs] and forgets
 * one side of [withChatPrefs] or [toChatPrefs] — which is exactly the failure the five hand-copying
 * call sites used to hide.
 */
class ChatPrefsMappingTest {
    private val everythingElse =
        ChatPrefs(
            fontScale = 1.15f,
            typingEffectEnabled = false,
            typingDelayMs = 55,
            reasoningVisibility = ChatItemVisibility.HIDDEN,
            toolVisibility = ChatItemVisibility.SHOWN,
            sendMode = ComposerSendMode.SHIFT_ENTER_SENDS,
        )

    @Test
    fun every_field_survives_the_round_trip() {
        val state = ServerStoreState().withChatPrefs(everythingElse)
        assertEquals(everythingElse, state.toChatPrefs())
    }

    @Test
    fun the_defaults_are_the_migration() {
        // An old blob deserialises without the new fields, so the defaults must be the old behaviour.
        val fresh = ServerStoreState()
        assertEquals(ChatItemVisibility.COLLAPSED, fresh.toChatPrefs().reasoningVisibility)
        assertEquals(ChatItemVisibility.COLLAPSED, fresh.toChatPrefs().toolVisibility)
    }

    @Test
    fun send_mode_default_is_enter_sends() {
        assertEquals(ComposerSendMode.ENTER_SENDS, ServerStoreState().toChatPrefs().sendMode)
    }

    @Test
    fun normalisation_applies_on_the_way_in_and_out() {
        // 1.23 is two hundredths from 1.3 and eight from 1.15: the nearest stop wins.
        val sloppy = ChatPrefs(fontScale = 1.23f, typingDelayMs = 9_000)
        val state = ServerStoreState().withChatPrefs(sloppy)
        assertEquals(1.3f, state.chatFontScale)
        assertEquals(ChatPrefs.MAX_DELAY_MS, state.typingEffectDelayMs)
        assertEquals(1.3f, state.toChatPrefs().fontScale)
    }
}
