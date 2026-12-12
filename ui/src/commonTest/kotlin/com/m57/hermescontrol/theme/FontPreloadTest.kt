package com.m57.hermescontrol.theme

import androidx.compose.ui.text.font.FontFamily
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * What the browser entry does before it shows the shell: pick a family per the stored preference, warm a
 * small ordered list of families, then signal.
 *
 * All of it is decided in plain functions here, because the entry itself is composition plus browser globals
 * and cannot be tested. The coroutine that performs the warming is a one-line wrapper over `warmInOrder`, so
 * the ordering rule is testable on every target — including the browser one, where blocking test helpers do
 * not exist.
 */
class FontPreloadTest {
    private val onest = FontFamily.SansSerif
    private val inter = FontFamily.Monospace
    private val roboto = FontFamily.Cursive
    private val icons = FontFamily.Serif

    @Test
    fun the_font_preference_selects_the_family_the_theme_paints_with() {
        assertEquals(onest, themeFamilyFor(UiFont.ONEST, onest = onest, inter = inter, roboto = roboto))
        assertEquals(inter, themeFamilyFor(UiFont.INTER, onest = onest, inter = inter, roboto = roboto))
        assertEquals(roboto, themeFamilyFor(UiFont.ROBOTO, onest = onest, inter = inter, roboto = roboto))
    }

    @Test
    fun every_font_preference_is_mapped() {
        // Exhaustive by the compiler: a new preference fails to build until it is given a family. This
        // assertion catches the day someone maps one to a placeholder instead.
        val mapped = UiFont.entries.map { themeFamilyFor(it, onest = onest, inter = inter, roboto = roboto) }

        assertEquals(UiFont.entries.size, mapped.size)
    }

    @Test
    fun warms_the_theme_family_the_machine_font_and_the_icons_in_that_order() {
        assertEquals(
            listOf(onest, inter, icons),
            familiesToWarm(themeFamily = onest, machineFamily = inter, iconFamily = icons),
        )
    }

    @Test
    fun warms_a_family_only_once_when_two_roles_resolve_to_it() {
        // A user can pick a family that is also the machine font; warming it twice spends a second fetch on
        // the same bytes.
        assertEquals(
            listOf(onest, icons),
            familiesToWarm(themeFamily = onest, machineFamily = onest, iconFamily = icons),
        )
    }

    @Test
    fun warms_everything_before_it_signals() {
        val events = mutableListOf<String>()

        warmInOrder(listOf("text", "mono", "icons"), warm = { events += "warm $it" }, signal = { events += "ready" })

        assertEquals(listOf("warm text", "warm mono", "warm icons", "ready"), events)
    }

    @Test
    fun a_failure_does_not_stop_the_remaining_families() {
        val attempted = mutableListOf<String>()

        warmInOrder(
            listOf("text", "mono", "icons"),
            warm = { item ->
                attempted += item
                if (item == "mono") throw IllegalStateException("no bytes")
            },
            signal = { },
        )

        assertEquals(listOf("text", "mono", "icons"), attempted)
    }

    @Test
    fun the_signal_fires_even_when_every_family_fails() {
        // Preloading is best-effort: a missing family costs a fallback face for one frame, while a signal
        // that never fires leaves the browser shell on its loading screen forever.
        val signalled = mutableListOf<String>()

        warmInOrder(
            listOf("text", "mono"),
            warm = { throw IllegalStateException("no bytes") },
            signal = { signalled += "ready" },
        )

        assertEquals(listOf("ready"), signalled)
    }

    @Test
    fun cancellation_stops_the_warm_up_instead_of_counting_as_a_failed_font() {
        // A cancelled scope is not a font that would not load. Swallowing it here would keep warming and then
        // signal readiness to a shell nobody is waiting for any more.
        val signalled = mutableListOf<String>()

        assertFailsWith<CancellationException> {
            warmInOrder(
                listOf("text", "mono"),
                warm = { throw CancellationException("cancelled") },
                signal = { signalled += "ready" },
            )
        }

        assertEquals(emptyList<String>(), signalled.toList())
    }
}
