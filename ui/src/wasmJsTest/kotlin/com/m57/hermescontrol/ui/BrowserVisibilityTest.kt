package com.m57.hermescontrol.ui

import kotlin.js.ExperimentalWasmJsInterop
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalWasmJsInterop::class)
@JsFun(
    """(state) => {
        Object.defineProperty(document, 'visibilityState', {
            configurable: true,
            get: () => state,
        });
    }""",
)
private external fun setVisibilityState(state: String)

@OptIn(ExperimentalWasmJsInterop::class)
@JsFun("() => { document.dispatchEvent(new Event('visibilitychange')); }")
private external fun dispatchVisibilityChange()

class BrowserVisibilityTest {
    @Test
    fun `only the visible state is foreground`() {
        assertTrue(isForeground("visible"))
        assertFalse(isForeground("hidden"))
        assertFalse(isForeground("prerender"))
        assertFalse(isForeground(""))
    }

    @Test
    fun `install reports current state and follows visibilitychange`() {
        val seen = mutableListOf<Boolean>()
        setVisibilityState("hidden")
        BrowserVisibility.install { seen += it }
        assertEquals(listOf(false), seen)

        dispatchVisibilityChange()
        assertEquals(listOf(false, false), seen)

        setVisibilityState("visible")
        dispatchVisibilityChange()
        assertEquals(listOf(false, false, true), seen)
    }
}
