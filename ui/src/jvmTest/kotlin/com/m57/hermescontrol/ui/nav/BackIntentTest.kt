package com.m57.hermescontrol.ui.nav

import kotlin.test.Test
import kotlin.test.assertEquals

class BackIntentTest {
    @Test
    fun a_deep_stack_pops_inside_the_app() = assertEquals(BackIntent.POP, backIntent(3))

    @Test
    fun a_two_deep_stack_pops() = assertEquals(BackIntent.POP, backIntent(2))

    @Test
    fun the_root_leaves() = assertEquals(BackIntent.LEAVE, backIntent(1))

    @Test
    fun a_missing_stack_leaves() = assertEquals(BackIntent.LEAVE, backIntent(0))
}
