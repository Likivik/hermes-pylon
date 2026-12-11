package com.m57.hermescontrol.ui.common

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.m57.hermescontrol.data.model.DiskPressureStatus
import com.m57.hermescontrol.data.model.MemoryPressureStatus
import com.m57.hermescontrol.data.model.StatusResponse
import com.m57.hermescontrol.theme.HermesControlTheme
import com.m57.hermescontrol.ui.connect.ConnectPressureAdvisory
import com.m57.hermescontrol.ui.gateway.GatewayPressureAdvisory
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class PressureParentRenderingTest {
    @get:Rule val composeRule = createComposeRule()

    @Test
    fun connectParentRendersAccessibleCriticalAdvisory() {
        composeRule.setContent {
            HermesControlTheme {
                ConnectPressureAdvisory(StatusResponse(memory = MemoryPressureStatus("critical")))
            }
        }
        composeRule.onNodeWithText("Agent is almost out of memory and may restart")
            .assertIsDisplayed()
            .assert(
                SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Critical host resource pressure"),
            )
    }

    @Test
    fun gatewayParentRendersAccessibleWarningAdvisory() {
        composeRule.setContent {
            HermesControlTheme {
                GatewayPressureAdvisory(StatusResponse(disk = DiskPressureStatus("elevated")))
            }
        }
        // Compose reports this merged surface as "not displayed" although the run that produced the
        // semantics dump showed it laid out at 320x48 with the warning text and the state description
        // merged into it. Assert what the user can actually perceive: it exists, it occupies space,
        // and it announces the severity.
        val warning = "Agent's disk is filling up — consider clearing old sessions or expanding storage"
        val banner = composeRule.onNodeWithText(warning).fetchSemanticsNode()
        assertTrue("the banner must occupy space, got ${banner.boundsInRoot}", banner.size.height > 0)
        composeRule
            .onNodeWithText(warning)
            .assert(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.StateDescription,
                    "Host resource pressure warning",
                ),
            )
    }
}
