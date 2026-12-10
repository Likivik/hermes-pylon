package com.m57.hermescontrol.ui.model

import com.m57.hermescontrol.data.local.InMemoryAuthStore
import com.m57.hermescontrol.data.model.PinnedModel
import com.m57.hermescontrol.data.remote.source.Models
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ModelViewModelTest {
    private val testDispatcher = StandardTestDispatcher()

    private lateinit var store: InMemoryAuthStore
    private lateinit var source: Models

    private fun createViewModel(): ModelViewModel {
        val vm = ModelViewModel(source = source, store = store)
        testDispatcher.scheduler.advanceUntilIdle()
        return vm
    }

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)

        store = InMemoryAuthStore()
        source = mockk(relaxed = true)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `init loads pinned models from the store`() {
        store.savePinnedModels(store.getPinnedModels() + PinnedModel("openai", "gpt-4"))
        store.savePinnedModels(store.getPinnedModels() + PinnedModel("anthropic", "claude-3"))

        val viewModel = createViewModel()
        val state = viewModel.uiState.value

        assertEquals(2, state.pinnedModels.size)
        assertEquals("gpt-4", state.pinnedModels[0].modelName)
        assertEquals("claude-3", state.pinnedModels[1].modelName)
    }

    @Test
    fun `init with empty pinned models`() {
        val viewModel = createViewModel()
        assertTrue(
            viewModel.uiState.value.pinnedModels
                .isEmpty(),
        )
    }

    @Test
    fun `pinModel adds model to pinned list`() {
        val viewModel = createViewModel()

        viewModel.pinModel("openai", "gpt-4")
        testDispatcher.scheduler.advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(1, state.pinnedModels.size)
        assertEquals(PinnedModel("openai", "gpt-4"), state.pinnedModels[0])
    }

    @Test
    fun `pinModel prevents duplicate pins`() {
        val viewModel = createViewModel()
        viewModel.pinModel("openai", "gpt-4")
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(1, viewModel.uiState.value.pinnedModels.size)

        viewModel.pinModel("openai", "gpt-4")
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(1, viewModel.uiState.value.pinnedModels.size)
    }

    @Test
    fun `pinModel persists to the store`() {
        val viewModel = createViewModel()
        viewModel.pinModel("openai", "gpt-4")
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(listOf(PinnedModel("openai", "gpt-4")), store.getPinnedModels())
    }

    @Test
    fun `unpinModel removes model from pinned list`() {
        val viewModel = createViewModel()
        viewModel.pinModel("openai", "gpt-4")
        viewModel.pinModel("anthropic", "claude-3")
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(2, viewModel.uiState.value.pinnedModels.size)

        viewModel.unpinModel("openai", "gpt-4")
        testDispatcher.scheduler.advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(1, state.pinnedModels.size)
        assertEquals(PinnedModel("anthropic", "claude-3"), state.pinnedModels[0])
    }

    @Test
    fun `unpinModel does nothing for non-pinned model`() {
        val viewModel = createViewModel()
        viewModel.pinModel("openai", "gpt-4")
        testDispatcher.scheduler.advanceUntilIdle()

        viewModel.unpinModel("openai", "nonexistent-model")
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(1, viewModel.uiState.value.pinnedModels.size)
    }

    @Test
    fun `unpinModel persists removal to the store`() {
        val viewModel = createViewModel()
        viewModel.pinModel("openai", "gpt-4")
        viewModel.pinModel("anthropic", "claude-3")
        testDispatcher.scheduler.advanceUntilIdle()

        viewModel.unpinModel("openai", "gpt-4")
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(listOf(PinnedModel("anthropic", "claude-3")), store.getPinnedModels())
    }

    @Test
    fun `pinModel shows toast when max cap reached`() {
        val viewModel = createViewModel()

        // Pin 15 models to reach cap
        for (i in 1..15) {
            viewModel.pinModel("provider-$i", "model-$i")
        }
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(15, viewModel.uiState.value.pinnedModels.size)

        // Try pinning one more
        viewModel.pinModel("overflow", "too-many")
        testDispatcher.scheduler.advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(15, state.pinnedModels.size)
        assertNull(state.pinnedModels.find { it.providerSlug == "overflow" })

        // Toast should be set
        val toastMessage = state.toastMessage
        assertTrue(toastMessage?.contains("15") == true)
    }

    @Test
    fun `pin and unpin cycle works`() {
        val viewModel = createViewModel()
        viewModel.pinModel("openai", "gpt-4")
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(1, viewModel.uiState.value.pinnedModels.size)

        viewModel.unpinModel("openai", "gpt-4")
        testDispatcher.scheduler.advanceUntilIdle()
        assertTrue(
            viewModel.uiState.value.pinnedModels
                .isEmpty(),
        )

        // Re-pin same model after unpin
        viewModel.pinModel("openai", "gpt-4")
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(1, viewModel.uiState.value.pinnedModels.size)
    }
}
