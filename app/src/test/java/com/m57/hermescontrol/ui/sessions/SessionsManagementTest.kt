package com.m57.hermescontrol.ui.sessions

import com.m57.hermescontrol.data.local.InMemoryPreferencesStore
import com.m57.hermescontrol.data.model.BulkDeleteRequest
import com.m57.hermescontrol.data.model.BulkDeleteResponse
import com.m57.hermescontrol.data.model.SessionInfo
import com.m57.hermescontrol.data.model.SessionListResponse
import com.m57.hermescontrol.data.model.SessionRenameRequest
import com.m57.hermescontrol.data.remote.ApiProvider
import com.m57.hermescontrol.data.remote.GatewayResponse
import com.m57.hermescontrol.data.remote.HermesApi
import com.m57.hermescontrol.ui.profiles.ProfileProvider
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SessionsManagementTest {
    private val dispatcher = StandardTestDispatcher()
    private val api = mockk<HermesApi>(relaxed = true)
    private val prefs = InMemoryPreferencesStore()

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        coEvery { api.getSessions(any(), any(), any(), any(), any(), any(), any(), any(), any(), any()) } returns
            GatewayResponse.success(SessionListResponse(emptyList()))
        coEvery { api.searchSessions(any(), any(), any(), any()) } returns
            GatewayResponse.success(com.m57.hermescontrol.data.model.SessionSearchResponse(emptyList()))
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel(profileId: String? = "profile-a") =
        SessionsViewModel(
            profileProvider = ProfileProvider { "default" },
            api = ApiProvider { api },
            selectedProfileId = { profileId },
            connectionGeneration = { 0L },
            ioDispatcher = dispatcher,
            preferences = prefs,
        )

    private fun stubList(rows: List<SessionInfo> = emptyList()) {
        coEvery { api.getSessions(any(), any(), any(), any(), any(), any(), any(), any(), any(), any()) } returns
            GatewayResponse.success(SessionListResponse(rows, total = rows.size))
    }

    @Test
    fun `default sessions load sends archived exclude and cron exclusion`() {
        val vm = viewModel()
        vm.loadSessions()
        dispatcher.scheduler.advanceUntilIdle()
        coVerify { api.getSessions(50, 0, "recent", null, null, "cron", null, "exclude", null, null) }
    }

    @Test
    fun `sort and filters rebuild the server query and archive tab flips archived only`() {
        val vm = viewModel()
        vm.setSort(SessionSort.CREATED)
        vm.setProfileFilter("work")
        vm.setCwdPrefix("/repo")
        vm.setMinMessages(3)
        vm.toggleSourceFilter("telegram")
        vm.toggleExcludedSource("cli")
        dispatcher.scheduler.advanceUntilIdle()
        coVerify {
            api.getSessions(50, 0, "created", null, "telegram", "cli,cron", "work", "exclude", 3, "/repo")
        }
        vm.selectSection(HistorySection.ARCHIVED)
        dispatcher.scheduler.advanceUntilIdle()
        coVerify {
            api.getSessions(50, 0, "created", null, "telegram", "cli", "work", "only", 3, "/repo")
        }
    }

    @Test
    fun `reset clears filters and chips and returns to recent default`() {
        val vm = viewModel()
        vm.toggleSourceFilter("web")
        vm.setProfileFilter("work")
        vm.setMinMessages(5)
        dispatcher.scheduler.advanceUntilIdle()
        assertTrue(activeFilterChips(vm.uiState.value.section, vm.uiState.value.filters).isNotEmpty())
        vm.resetFilters()
        vm.setSort(SessionSort.RECENT)
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(SessionFilters(), vm.uiState.value.filters)
        assertTrue(activeFilterChips(vm.uiState.value.section, vm.uiState.value.filters).isEmpty())
        coVerify { api.getSessions(50, 0, "recent", null, null, "cron", null, "exclude", null, null) }
    }

    @Test
    fun `filter sheet opens and closes through state`() {
        val vm = viewModel()
        assertFalse(vm.uiState.value.showFilterSheet)
        vm.openFilterSheet()
        assertTrue(vm.uiState.value.showFilterSheet)
        vm.closeFilterSheet()
        assertFalse(vm.uiState.value.showFilterSheet)
    }

    @Test
    fun `tab sort and filters persist per profile while search and selection reset`() {
        val first = viewModel("profile-a")
        first.setSort(SessionSort.CREATED)
        first.setProfileFilter("work")
        first.setMinMessages(2)
        first.selectSection(HistorySection.ARCHIVED)
        stubList(listOf(SessionInfo("arch-1")))
        first.loadSessions()
        dispatcher.scheduler.advanceUntilIdle()
        first.setSearchQuery("needle")
        first.toggleSelecting()
        first.toggleSessionSelection("arch-1")
        dispatcher.scheduler.advanceUntilIdle()

        first.selectSection(HistorySection.CONVERSATIONS)
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals("", first.uiState.value.searchQuery)
        assertTrue(first.uiState.value.searchResults.isEmpty())
        assertFalse(first.uiState.value.isSelecting)
        assertTrue(first.uiState.value.selectedIds.isEmpty())

        val restored = viewModel("profile-a")
        assertEquals(HistorySection.CONVERSATIONS, restored.uiState.value.section)
        assertEquals(SessionSort.CREATED, restored.uiState.value.sort)
        assertEquals("work", restored.uiState.value.filters.profile)
        assertEquals(2, restored.uiState.value.filters.minMessages)

        val other = viewModel("profile-b")
        assertEquals(SessionSort.RECENT, other.uiState.value.sort)
        assertEquals(SessionFilters(), other.uiState.value.filters)
        assertEquals(HistorySection.CONVERSATIONS, other.uiState.value.section)
    }

    @Test
    fun `archived unarchive patches archived false and removes the row`() {
        val row = SessionInfo("arch-1", runtimeRevision = 4, runtimeGeneration = 1)
        stubList(listOf(row))
        coEvery { api.renameSession("arch-1", any()) } returns GatewayResponse.success(Unit)
        val vm = viewModel()
        vm.selectSection(HistorySection.ARCHIVED)
        dispatcher.scheduler.advanceUntilIdle()
        vm.unarchiveSession("arch-1")
        dispatcher.scheduler.advanceUntilIdle()
        val body = slot<SessionRenameRequest>()
        coVerify { api.renameSession("arch-1", capture(body)) }
        assertEquals(false, body.captured.archived)
        assertEquals("default", body.captured.profile)
        assertEquals(4, body.captured.expectedRevision)
        assertTrue(vm.uiState.value.sessions.isEmpty())
        assertEquals(0, vm.uiState.value.total)
    }

    @Test
    fun `archived bulk delete requires confirmation and calls bulk delete`() {
        stubList(listOf(SessionInfo("arch-1", runtimeRevision = 4)))
        coEvery { api.bulkDeleteSessions(any()) } returns
            GatewayResponse.success(BulkDeleteResponse(ok = true, deleted = 1))
        val vm = viewModel()
        vm.selectSection(HistorySection.ARCHIVED)
        dispatcher.scheduler.advanceUntilIdle()
        vm.toggleSessionSelection("arch-1")
        vm.requestBulkDelete()
        assertTrue(vm.uiState.value.showBulkDeleteConfirm)
        coVerify(exactly = 0) { api.bulkDeleteSessions(any()) }
        vm.confirmBulkDelete()
        dispatcher.scheduler.advanceUntilIdle()
        val request = slot<BulkDeleteRequest>()
        coVerify { api.bulkDeleteSessions(capture(request)) }
        assertEquals(listOf("arch-1"), request.captured.ids)
        assertFalse(vm.uiState.value.showBulkDeleteConfirm)
    }
}
