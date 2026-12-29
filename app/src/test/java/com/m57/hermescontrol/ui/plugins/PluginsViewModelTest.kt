package com.m57.hermescontrol.ui.plugins

import com.m57.hermescontrol.data.model.AgentPluginInstallBody
import com.m57.hermescontrol.data.model.PluginAutoUpdateState
import com.m57.hermescontrol.data.model.PluginCatalogResponse
import com.m57.hermescontrol.data.model.PluginInstallResult
import com.m57.hermescontrol.data.model.PluginProvidersPutRequest
import com.m57.hermescontrol.data.model.PluginUpdateAllResult
import com.m57.hermescontrol.data.model.PluginUpdateResult
import com.m57.hermescontrol.data.model.PluginsHubResponse
import com.m57.hermescontrol.data.remote.GatewayResponse
import com.m57.hermescontrol.data.remote.source.Plugins
import com.m57.hermescontrol.util.HermesLog
import com.m57.hermescontrol.util.LogSeverity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PluginsViewModelTest {
    private val testDispatcher = UnconfinedTestDispatcher()

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        HermesLog.ring.clear()
        HermesLog.clearInstalledSinks()
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
        HermesLog.ring.clear()
        HermesLog.clearInstalledSinks()
    }

    @Test
    fun `parse failure is reported once and carried to the plugins ui`() =
        runBlocking {
            val raw = "Failed to parse literal '4…'"
            val fake =
                FakePlugins().apply {
                    getPluginsFailure = IllegalArgumentException(raw)
                }
            val viewModel = PluginsViewModel(ioDispatcher = testDispatcher, source = fake)

            viewModel.loadPlugins()
            val state =
                withTimeout(5_000) {
                    viewModel.uiState.first { it.error != null }
                }

            val failure = state.error
            assertNotNull(failure)
            assertEquals("Failed to load plugins", failure!!.message)
            assertFalse(failure.message.contains(raw))

            val records = HermesLog.records.value
            assertEquals(1, records.size)
            val record = records.single()
            assertEquals("load plugins", record.message)
            assertEquals(LogSeverity.ERROR, record.severity)
            assertEquals("IllegalArgumentException", record.errorType)
            assertNotNull(record.diagnosticId)
            assertTrue(record.diagnosticId!!.isNotBlank())
            assertEquals(record.diagnosticId, failure.diagnosticId)
            assertEquals(record.diagnosticId, failure.report?.diagnosticId)
            assertTrue(records.none { it.render().contains(raw) })
        }

    @Test
    fun `update stops at capability consent and does not apply silently`() =
        runBlocking {
            val fake = FakePlugins()
            val viewModel = PluginsViewModel(ioDispatcher = testDispatcher, source = fake)

            viewModel.updatePlugin("hermes-warden")
            withTimeout(5_000) {
                viewModel.uiState.first { it.updateConsent != null }
            }

            val state = viewModel.uiState.value
            assertEquals("hermes-warden", state.updateConsent?.name)
            assertEquals(listOf("adds tool: shell"), state.updateConsent?.deltaLines)
            assertEquals(1, fake.updateCalls.size)
            assertFalse(fake.updateCalls.single().acceptCapabilities)
            assertFalse(fake.applied)

            viewModel.cancelUpdateConsent()
            val afterCancel = viewModel.uiState.value
            assertNull(afterCancel.updateConsent)
            assertEquals(1, fake.updateCalls.size)
            assertFalse(fake.applied)
        }

    @Test
    fun `accepting consent then caution scan requires explicit force`() =
        runBlocking {
            val fake = FakePlugins()
            val viewModel = PluginsViewModel(ioDispatcher = testDispatcher, source = fake)

            viewModel.updatePlugin("hermes-warden")
            withTimeout(5_000) {
                viewModel.uiState.first { it.updateConsent != null }
            }
            viewModel.confirmUpdateConsent()
            withTimeout(5_000) {
                viewModel.uiState.first { it.updateScan != null }
            }

            val scan = viewModel.uiState.value.updateScan
            assertNotNull(scan)
            assertEquals("caution", scan?.verdict)
            assertEquals(2, fake.updateCalls.size)
            assertTrue(fake.updateCalls[1].acceptCapabilities)
            assertFalse(fake.updateCalls[1].force)
            assertFalse(fake.applied)

            viewModel.confirmUpdateScan()
            withTimeout(5_000) {
                viewModel.uiState.first { it.updateScan == null && it.updateConsent == null && fake.applied }
            }

            assertEquals(3, fake.updateCalls.size)
            assertTrue(fake.updateCalls[2].acceptCapabilities)
            assertTrue(fake.updateCalls[2].force)
            assertTrue(fake.applied)
        }
}

private class FakePlugins : Plugins {
    data class UpdateCall(
        val name: String,
        val acceptCapabilities: Boolean,
        val force: Boolean,
    )

    val updateCalls = mutableListOf<UpdateCall>()
    var applied = false
    var getPluginsFailure: Throwable? = null

    override suspend fun disablePlugin(name: String): GatewayResponse<Unit> = GatewayResponse.success(Unit)

    override suspend fun enablePlugin(name: String): GatewayResponse<Unit> = GatewayResponse.success(Unit)

    override suspend fun getPlugins(): GatewayResponse<PluginsHubResponse> {
        getPluginsFailure?.let { throw it }
        return GatewayResponse.success(PluginsHubResponse(plugins = emptyList()))
    }

    override suspend fun installPlugin(body: AgentPluginInstallBody): GatewayResponse<Unit> =
        GatewayResponse.success(Unit)

    override suspend fun installPluginResult(body: AgentPluginInstallBody): GatewayResponse<PluginInstallResult> =
        GatewayResponse.success(PluginInstallResult(ok = true))

    override suspend fun rescanPlugins(): GatewayResponse<Unit> = GatewayResponse.success(Unit)

    override suspend fun updatePlugin(name: String): GatewayResponse<Unit> = GatewayResponse.success(Unit)

    override suspend fun updatePluginResult(
        name: String,
        acceptCapabilities: Boolean,
        force: Boolean,
    ): GatewayResponse<PluginUpdateResult> {
        updateCalls += UpdateCall(name, acceptCapabilities, force)
        return when {
            !acceptCapabilities ->
                GatewayResponse.success(
                    PluginUpdateResult(
                        ok = false,
                        consentRequired = true,
                        sha = "new-sha",
                        deltaLines = listOf("adds tool: shell"),
                    ),
                )

            !force ->
                GatewayResponse.success(
                    PluginUpdateResult(
                        ok = false,
                        scanBlocked = true,
                        scanVerdict = "caution",
                        scanFindings = emptyList(),
                    ),
                )

            else -> {
                applied = true
                GatewayResponse.success(PluginUpdateResult(ok = true))
            }
        }
    }

    override suspend fun updateAllPlugins(): GatewayResponse<PluginUpdateAllResult> =
        GatewayResponse.success(PluginUpdateAllResult())

    override suspend fun getPluginCatalog(): GatewayResponse<PluginCatalogResponse> =
        GatewayResponse.success(PluginCatalogResponse())

    override suspend fun getPluginAutoUpdate(): GatewayResponse<PluginAutoUpdateState> =
        GatewayResponse.success(PluginAutoUpdateState(autoApply = false, checkHours = 24.0))

    override suspend fun setPluginAutoUpdate(enabled: Boolean): GatewayResponse<PluginAutoUpdateState> =
        GatewayResponse.success(PluginAutoUpdateState(autoApply = enabled, checkHours = 24.0))

    override suspend fun savePluginProviders(body: PluginProvidersPutRequest): GatewayResponse<Unit> =
        GatewayResponse.success(Unit)

    override suspend fun setPluginVisibility(
        name: String,
        body: Map<String, Boolean>,
    ): GatewayResponse<Unit> = GatewayResponse.success(Unit)

    override suspend fun uninstallPlugin(name: String): GatewayResponse<Unit> = GatewayResponse.success(Unit)
}
