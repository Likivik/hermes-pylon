package com.m57.hermescontrol

import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * Unit tests for [NavigationController] — the central navigation guard that
 * prevents duplicate screen entries on the back stack.
 *
 * Issue #291 (Critical Test Coverage): Verifies the deduplication logic at
 * line 45 (`if (stack.lastOrNull() == key) return`) and the primary-screen
 * stack-clearing behavior at line 47-49.
 *
 * All tests are pure Kotlin with no Android dependencies — they only exercise
 * [NavigationController]'s companion object methods against a real
 * [NavBackStack] instance.
 */
class NavigationControllerTest {
    @BeforeEach
    fun setUp() {
        // Start fresh — no pinned back stack from a previous test
        NavigationController.backStack = null
    }

    @AfterEach
    fun tearDown() {
        NavigationController.backStack = null
    }

    // ── Dedup guard: navigateTo with same key ──────────────────────────────

    @Test
    fun `navigateTo with null backStack does nothing`() {
        NavigationController.backStack = null
        NavigationController.navigateTo(ChatScreen)
        assertNull(NavigationController.backStack, "backStack should remain null when not initialised")
    }

    @Test
    fun `navigateTo on same primary screen is a no-op`() {
        val backStack = NavBackStack<NavKey>(SkillsScreen)
        NavigationController.backStack = backStack
        val sizeBefore = backStack.size

        NavigationController.navigateTo(SkillsScreen)

        assertEquals(sizeBefore, backStack.size, "stack size should not change when navigating to the same screen")
        assertEquals(SkillsScreen, backStack.lastOrNull(), "top of stack should still be SkillsScreen")
    }

    @Test
    fun `navigateTo on same non-primary screen is a no-op`() {
        val backStack = NavBackStack<NavKey>(ProfilesScreen)
        NavigationController.backStack = backStack

        // ProfilesScreen is NOT in the default primaryScreens so it stays on the stack
        NavigationController.navigateTo(ProfilesScreen)

        assertEquals(1, backStack.size)
        assertEquals(ProfilesScreen, backStack.lastOrNull())
    }

    // ── Primary-screen behaviour: stack clearing ──────────────────────────

    @Test
    fun `navigateTo on a different primary screen clears the stack`() {
        val backStack = NavBackStack<NavKey>(ChatScreen)
        NavigationController.backStack = backStack

        // Navigate to a non-primary screen first (should add to stack)
        NavigationController.navigateTo(LogsScreen)
        assertEquals(2, backStack.size)

        // Now navigate to a different primary screen — must clear
        NavigationController.navigateTo(SkillsScreen)

        assertEquals(1, backStack.size, "primary screen navigation should clear the stack")
        assertEquals(SkillsScreen, backStack.lastOrNull())
    }

    @Test
    fun `navigateTo on the current primary screen clears the stack`() {
        val backStack = NavBackStack<NavKey>(ChatScreen)
        NavigationController.backStack = backStack

        // Add a non-primary screen
        NavigationController.navigateTo(ProfilesScreen)
        assertEquals(2, backStack.size)

        // Navigate to ChatScreen — it's a primary screen, so the stack gets
        // cleared before adding it. The dedup guard only fires when the key
        // is already the LAST item (ChatScreen is at index 0, ProfilesScreen
        // is last), not when it's merely present somewhere in the stack.
        NavigationController.navigateTo(ChatScreen)

        // Primary screen navigation clears the stack
        assertEquals(1, backStack.size, "primary navigation clears stack")
        assertEquals(ChatScreen, backStack.lastOrNull())
    }

    // ── Non-primary screen behaviour: stack appending ─────────────────────

    @Test
    fun `navigateTo on a non-primary screen appends to the stack`() {
        val backStack = NavBackStack<NavKey>(ChatScreen)
        NavigationController.backStack = backStack

        NavigationController.navigateTo(ProfilesScreen)
        assertEquals(2, backStack.size)
        assertEquals(ProfilesScreen, backStack.lastOrNull())

        NavigationController.navigateTo(KeysScreen)
        assertEquals(3, backStack.size)
        assertEquals(KeysScreen, backStack.lastOrNull())
    }

    // ── resetTo: atomic clear + navigate ──────────────────────────────────

    @Test
    fun `resetTo clears the stack and sets the target screen`() {
        val backStack = NavBackStack<NavKey>(ChatScreen)
        NavigationController.backStack = backStack

        NavigationController.navigateTo(ProfilesScreen)
        NavigationController.navigateTo(KeysScreen)
        assertEquals(3, backStack.size)

        NavigationController.resetTo(SettingsScreen)

        assertEquals(1, backStack.size)
        assertEquals(SettingsScreen, backStack.lastOrNull())
    }

    @Test
    fun `resetTo with null backStack does nothing`() {
        NavigationController.backStack = null
        NavigationController.resetTo(ChatScreen)

        assertNull(NavigationController.backStack)
    }

    // ── goBack: never leave the stack empty ───────────────────────────────

    @Test
    fun `goBack removes the top screen when stack has more than one`() {
        val backStack = NavBackStack<NavKey>(ChatScreen)
        NavigationController.backStack = backStack
        NavigationController.navigateTo(ProfilesScreen)
        assertEquals(2, backStack.size)

        NavigationController.goBack()

        assertEquals(1, backStack.size)
        assertEquals(ChatScreen, backStack.lastOrNull())
    }

    @Test
    fun `goBack falls back to default screen when stack has one item`() {
        val backStack = NavBackStack<NavKey>(ProfilesScreen)
        NavigationController.backStack = backStack

        NavigationController.goBack()

        assertEquals(1, backStack.size)
        assertEquals(ChatScreen, backStack.lastOrNull(), "default fallback should be ChatScreen")
    }

    @Test
    fun `goBack with custom fallback uses the given screen`() {
        val backStack = NavBackStack<NavKey>(ProfilesScreen)
        NavigationController.backStack = backStack

        NavigationController.goBack(fallback = SkillsScreen)

        assertEquals(1, backStack.size)
        assertEquals(SkillsScreen, backStack.lastOrNull())
    }

    @Test
    fun `goBack with null backStack does nothing`() {
        NavigationController.backStack = null
        NavigationController.goBack()

        assertNull(NavigationController.backStack)
    }

    // ── primaryScreens ────────────────────────────────────────────────────

    @Test
    fun `isPrimaryScreen returns true for default screens`() {
        assertTrue(NavigationController.isPrimaryScreen(ChatScreen), "ChatScreen should be primary by default")
        assertTrue(NavigationController.isPrimaryScreen(SkillsScreen), "SkillsScreen should be primary by default")
        assertTrue(NavigationController.isPrimaryScreen(CronJobsScreen), "CronJobsScreen should be primary by default")
        assertTrue(NavigationController.isPrimaryScreen(SystemScreen), "SystemScreen should be primary by default")
        assertTrue(NavigationController.isPrimaryScreen(SettingsScreen), "SettingsScreen should be primary by default")
    }

    @Test
    fun `isPrimaryScreen returns false for non-default screens`() {
        assertFalse(NavigationController.isPrimaryScreen(ProfilesScreen), "ProfilesScreen should NOT be primary")
        assertFalse(NavigationController.isPrimaryScreen(LogsScreen), "LogsScreen should NOT be primary")
        assertFalse(NavigationController.isPrimaryScreen(ConfigScreen), "ConfigScreen should NOT be primary")
    }

    @Test
    fun pushKeepsWhatIsUnderneath() {
        NavigationController.backStack = NavBackStack<NavKey>().apply { add(ChatScreen) }

        NavigationController.pushTo(SettingsScreen)

        assertEquals(listOf<NavKey>(ChatScreen, SettingsScreen), NavigationController.backStack)
    }

    @Test
    fun pushToStillRefusesADoubleTap() {
        NavigationController.backStack = NavBackStack<NavKey>().apply { add(ChatScreen) }

        NavigationController.pushTo(SettingsScreen)
        NavigationController.pushTo(SettingsScreen)

        assertEquals(listOf<NavKey>(ChatScreen, SettingsScreen), NavigationController.backStack)
    }

    @Test
    fun theDrawerDoorStillResetsTheStack() {
        NavigationController.backStack = NavBackStack<NavKey>().apply { add(ChatScreen) }

        NavigationController.navigateTo(SettingsScreen)

        assertEquals(listOf<NavKey>(SettingsScreen), NavigationController.backStack)
    }
}
