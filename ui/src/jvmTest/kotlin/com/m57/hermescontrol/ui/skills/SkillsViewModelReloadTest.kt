package com.m57.hermescontrol.ui.skills

import com.m57.hermescontrol.data.model.ActionResponse
import com.m57.hermescontrol.data.model.SaveSkillContentRequest
import com.m57.hermescontrol.data.model.Skill
import com.m57.hermescontrol.data.model.SkillContentResponse
import com.m57.hermescontrol.data.model.SkillHubInstallRequest
import com.m57.hermescontrol.data.model.SkillHubSearchResponse
import com.m57.hermescontrol.data.model.SkillHubUninstallRequest
import com.m57.hermescontrol.data.model.ToggleSkillRequest
import com.m57.hermescontrol.data.remote.GatewayResponse
import com.m57.hermescontrol.data.remote.source.Skills
import com.m57.hermescontrol.data.ws.rpc.generated.SkillsReloadDiff
import com.m57.hermescontrol.data.ws.rpc.generated.SkillsReloadResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class SkillsViewModelReloadTest {
    private class FakeSource : Skills {
        var getSkillsCalls = 0

        override suspend fun getSkills(): GatewayResponse<List<Skill>> {
            getSkillsCalls++
            return GatewayResponse.success(emptyList())
        }

        override suspend fun getSkillContent(name: String): GatewayResponse<SkillContentResponse> = TODO()

        override suspend fun installHubSkill(body: SkillHubInstallRequest): GatewayResponse<ActionResponse> = TODO()

        override suspend fun previewHubSkill(identifier: String): GatewayResponse<SkillContentResponse> = TODO()

        override suspend fun saveSkillContent(body: SaveSkillContentRequest): GatewayResponse<Unit> = TODO()

        override suspend fun searchSkillsHub(
            q: String,
            source: String?,
            limit: Int?,
        ): GatewayResponse<SkillHubSearchResponse> = TODO()

        override suspend fun toggleSkill(body: ToggleSkillRequest): GatewayResponse<Unit> = TODO()

        override suspend fun uninstallHubSkill(body: SkillHubUninstallRequest): GatewayResponse<ActionResponse> = TODO()

        override suspend fun updateSkillsFromHub(body: Map<String, String>): GatewayResponse<ActionResponse> = TODO()
    }

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun reload_runs_one_rpc_then_exactly_one_list_refresh() =
        runTest {
            val source = FakeSource()
            var rpcCalls = 0
            val vm =
                SkillsViewModel(
                    source = source,
                    ioDispatcher = StandardTestDispatcher(testScheduler),
                    reloadSkillsRpc = {
                        rpcCalls++
                        SkillsReloadResult(output = "", result = SkillsReloadDiff(total = 2))
                    },
                )
            vm.reloadSkills()
            advanceUntilIdle()
            assertEquals(1, rpcCalls)
            assertEquals(1, source.getSkillsCalls)
            assertFalse(vm.uiState.value.isReloading)
            assertTrue(vm.uiState.value.toastMessage?.contains("Reloaded") == true)
        }

    @Test
    fun refusal_keeps_the_list_and_never_refreshes() =
        runTest {
            val source = FakeSource()
            val vm =
                SkillsViewModel(
                    source = source,
                    ioDispatcher = StandardTestDispatcher(testScheduler),
                    reloadSkillsRpc = { error("skills.reload is not available") },
                )
            vm.reloadSkills()
            advanceUntilIdle()
            assertEquals(0, source.getSkillsCalls)
            assertFalse(vm.uiState.value.isReloading)
            assertTrue(vm.uiState.value.toastMessage?.contains("Reload failed") == true)
        }

    @Test
    fun concurrent_taps_are_single_flight() =
        runTest {
            val source = FakeSource()
            var rpcCalls = 0
            val gate = CompletableDeferred<Unit>()
            val vm =
                SkillsViewModel(
                    source = source,
                    ioDispatcher = StandardTestDispatcher(testScheduler),
                    reloadSkillsRpc = {
                        rpcCalls++
                        gate.await()
                        SkillsReloadResult(output = "", result = SkillsReloadDiff())
                    },
                )
            vm.reloadSkills()
            vm.reloadSkills()
            vm.reloadSkills()
            gate.complete(Unit)
            advanceUntilIdle()
            assertEquals(1, rpcCalls)
            assertEquals(1, source.getSkillsCalls)
        }
}
