package com.m57.hermescontrol.ui.chat

import com.m57.hermescontrol.ui.icons.HermesIcon
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ToolSchemaRegistryTest {
    @Test
    fun `tool configs use material symbol names`() {
        // Icons are addressed by the closed HermesIcon set, whose entries carry their
        // Material Symbols names for the shared UI's variable font on every target.
        assertEquals(
            HermesIcon.Terminal,
            ToolSchemaRegistry.getDisplayConfig("terminal").icon,
        )
        assertEquals(
            HermesIcon.Description,
            ToolSchemaRegistry.getDisplayConfig("read_file").icon,
        )
    }

    @Test
    fun `only terminal keeps a textual summary prefix`() {
        assertEquals(
            "$ ",
            ToolSchemaRegistry.getDisplayConfig("terminal").summaryPrefix,
        )
        assertEquals(
            "",
            ToolSchemaRegistry.getDisplayConfig("read_file").summaryPrefix,
        )
        assertEquals(
            "",
            ToolSchemaRegistry.getDisplayConfig("web_search").summaryPrefix,
        )
    }
}
