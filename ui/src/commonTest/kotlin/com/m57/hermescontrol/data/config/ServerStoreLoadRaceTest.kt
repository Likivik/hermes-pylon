package com.m57.hermescontrol.data.config

import androidx.datastore.core.DataStore
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The browser has no blocking read, so `ServerStore` starts on the default and the stored state
 * arrives on the first emission. Boot code writes before that emission: adopting a session sets
 * `wsAuthParam`.
 *
 * The old store handled this by keeping the loaded state only when nothing had been written yet.
 * One boot-time write therefore discarded every stored preference and wrote the defaults back to
 * storage — the chat font scale, the typing settings and the language died on every reload.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ServerStoreLoadRaceTest {
    private class SlowDataStore(initial: ServerStoreState) : DataStore<ServerStoreState> {
        val remote = MutableStateFlow(initial)
        var lastWritten: ServerStoreState? = null

        override val data: Flow<ServerStoreState> = remote

        override suspend fun updateData(
            transform: suspend (current: ServerStoreState) -> ServerStoreState,
        ): ServerStoreState {
            val next = transform(remote.value)
            lastWritten = next
            remote.value = next
            return next
        }
    }

    @Test
    fun a_write_before_the_first_read_does_not_destroy_stored_preferences() =
        runTest {
            val stored =
                ServerStoreState(
                    chatFontScale = 1.5f,
                    typingEffectEnabled = false,
                    typingEffectDelayMs = 70,
                )
            val dataStore = SlowDataStore(ServerStoreSerializer.defaultValue)
            val store = ServerStore(dataStore, this, StandardTestDispatcher(testScheduler))

            // Boot write, before the stored state has arrived — this is what the wasm entry does.
            store.update { it.copy(wsAuthParam = "ticket") }

            // The stored state now lands. The loader runs on the store's own dispatcher, so
            // wait for the merged value instead of assuming the test dispatcher ran it.
            dataStore.remote.value = stored
            advanceUntilIdle()
            val state = store.getLatestState()
            assertEquals(1.5f, state.chatFontScale, "the stored font scale must survive the boot write")
            assertEquals(false, state.typingEffectEnabled)
            assertEquals(70, state.typingEffectDelayMs)
            assertEquals("ticket", state.wsAuthParam, "the boot write must still apply")
            assertEquals(1.5f, dataStore.lastWritten?.chatFontScale, "the write must not persist defaults")
        }
}
