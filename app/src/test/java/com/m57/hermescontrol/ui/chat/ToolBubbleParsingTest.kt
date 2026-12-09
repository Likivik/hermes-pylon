package com.m57.hermescontrol.ui.chat

import com.m57.hermescontrol.ui.chat.components.DiffLineType
import com.m57.hermescontrol.ui.chat.components.parseDiffText
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ToolBubbleParsingTest {
    @Test
    fun processPreviewFallbackAndOmission() {
        listOf("process", "process_manage").forEach { tool ->
            val parsed =
                parseToolOutput(
                    (
                        """{"args":{"action":"poll","session_id":"p1"},"result":{"status":"running",""" +
                            """"output_preview":"ready","output_cut":42}}"""
                    ),
                    tool,
                    false,
                )!!
            assertEquals("Status: running\nready", parsed.mainOutput)
            assertEquals(42L, parsed.outputCut)
            assertEquals("⚙️ poll: p1", parsed.summaryText)
            val preferred =
                parseToolOutput(
                    """{"result":{"output":"complete","output_preview":"old","output_cut":1}}""",
                    tool,
                    false,
                )!!
            assertEquals("complete", preferred.mainOutput)
            assertEquals(1L, preferred.outputCut)
            assertNull(parseToolOutput("""{"result":{"output_cut":1}}""", tool, true)!!.outputCut)
        }
    }

    @Test
    fun processOmissionRequiresPositiveExactInteger() {
        val rejected = listOf("null", "0", "-1", "1.5", "1e2", "\"12\"", "true", "9223372036854775808")
        rejected.forEach { value ->
            val parsed = parseToolOutput("""{"result":{"output":"ok","output_cut":$value}}""", "process", false)
            assertNotNull(parsed, value)
            assertNull(parsed!!.outputCut, value)
            assertEquals("ok", parsed.mainOutput)
        }
        val maximum =
            parseToolOutput(
                """{"result":{"output_cut":9223372036854775807}}""",
                "process",
                false,
            )!!
        assertEquals(Long.MAX_VALUE, maximum.outputCut)
    }

    @Test
    fun skillManageMissingOrInvalidSuccessFailsClosed() {
        listOf("", "\"success\":null,", "\"success\":\"true\",").forEach { field ->
            val parsed = parseToolOutput("""{"result":{$field"message":"unexpected"}}""", "skill_manage", false)!!
            assertEquals("❌ unexpected", parsed.mainOutput)
        }
        assertEquals(
            "✅ created",
            parseToolOutput("""{"result":{"success":true,"message":"created"}}""", "skill_manage", false)!!.mainOutput,
        )
    }

    // ── Terminal ──────────────────────────────────────────────

    @Test
    fun testParseTerminal_withOutput() {
        val json =
            """{
            "tool_id": "call_001",
            "name": "terminal",
            "args": {"command": "echo hellp"},
            "result": {"output": "hellp", "exit_code": 0, "error": null},
            "duration_s": 0.06
        }"""
        val parsed = parseToolOutput(json, "terminal", false)
        assertNotNull(parsed)
        assertEquals("terminal", parsed!!.toolName)
        assertTrue(parsed.isTerminal)
        assertEquals("hellp", parsed.stdout)
        assertEquals("hellp", parsed.mainOutput)
        assertEquals(0, parsed.exitCode)
        assertEquals(0.06, parsed.durationSec!!, 0.01)
        assertEquals("$ echo hellp", parsed.summaryText)
    }

    @Test
    fun testParseTerminal_legacyStdout() {
        val json =
            """{
            "tool_id": "call_001b",
            "name": "terminal",
            "args": {"command": "npm run build"},
            "result": {"stdout": "Build succeeded!", "exit_code": 0},
            "duration_s": 5.2
        }"""
        val parsed = parseToolOutput(json, "terminal", false)
        assertNotNull(parsed)
        assertTrue(parsed!!.isTerminal)
        assertEquals("Build succeeded!", parsed.stdout)
        assertEquals("Build succeeded!", parsed.mainOutput)
        assertEquals(0, parsed.exitCode)
        assertEquals(5.2, parsed.durationSec!!, 0.01)
        assertEquals("$ npm run build", parsed.summaryText)
    }

    @Test
    fun testParseTerminal_floatExitCode_isNotDropped() {
        // Backend emits exit_code as a FLOAT (0.0), not an int. asInt on a
        // "0.0" primitive throws NumberFormatException, which previously
        // nulled the whole parse -> raw JSON. Reproduces the live bug.
        val json =
            """{
            "tool_id": "call_001d",
            "name": "terminal",
            "args": {"command": "echo hi"},
            "result": {"output": "hi", "exit_code": 0.0, "error": null}
        }"""
        val parsed = parseToolOutput(json, "terminal", false)
        assertNotNull(parsed, "float exit_code must not null the parse")
        assertTrue(parsed!!.isTerminal)
        assertEquals("hi", parsed.stdout)
        assertEquals(0, parsed.exitCode)
    }

    @Test
    fun testParseTerminal_withStderr() {
        val json =
            """{
            "tool_id": "call_002",
            "name": "terminal",
            "args": {"command": "rm -rf /"},
            "result": {"stderr": "Permission denied", "exit_code": 1}
        }"""
        val parsed = parseToolOutput(json, "terminal", false)
        assertNotNull(parsed)
        assertTrue(parsed!!.isTerminal)
        assertEquals("Permission denied", parsed.stdout)
        assertEquals(1, parsed.exitCode)
        assertEquals("$ rm -rf /", parsed.summaryText)
    }

    // ── File tools ────────────────────────────────────────────

    @Test
    fun testParseReadFile() {
        val json =
            """{
            "tool_id": "call_003",
            "name": "read_file",
            "args": {"path": "/opt/hermes/config.yaml"},
            "result": {"content": "port: 8080\nhost: 0.0.0.0"}
        }"""
        val parsed = parseToolOutput(json, "read_file", false)
        assertNotNull(parsed)
        assertFalse(parsed!!.isTerminal)
        assertEquals("/opt/hermes/config.yaml", parsed.summaryText)
        assertEquals("port: 8080\nhost: 0.0.0.0", parsed.mainOutput)
    }

    @Test
    fun testParseWriteFile() {
        val json =
            """{
            "tool_id": "call_004",
            "name": "write_file",
            "args": {"path": "/tmp/output.txt"},
            "result": {"content": "File written successfully"}
        }"""
        val parsed = parseToolOutput(json, "write_file", false)
        assertNotNull(parsed)
        assertEquals("/tmp/output.txt", parsed!!.summaryText)
    }

    @Test
    fun testParsePatch() {
        val json =
            """{
            "tool_id": "call_005",
            "name": "patch",
            "args": {"path": "src/main.kt"},
            "result": {"success": true}
        }"""
        val parsed = parseToolOutput(json, "patch", false)
        assertNotNull(parsed)
        assertEquals("src/main.kt", parsed!!.summaryText)
    }

    @Test
    fun testParseSearchFiles() {
        val json =
            """{
            "tool_id": "call_006",
            "name": "search_files",
            "args": {"pattern": "*.kt", "path": "/opt/hermes-mobile"},
            "result": {"matches_data": ["file1.kt", "file2.kt"]}
        }"""
        val parsed = parseToolOutput(json, "search_files", false)
        assertNotNull(parsed)
        assertEquals("*.kt", parsed!!.summaryText)
    }

    // ── Web / Browser ─────────────────────────────────────────

    @Test
    fun testParseWebSearch() {
        val json =
            """{
            "tool_id": "call_007",
            "name": "web_search",
            "args": {"query": "Kotlin Coroutines guide"},
            "result": {"results_data": ["..."]}
        }"""
        val parsed = parseToolOutput(json, "web_search", false)
        assertNotNull(parsed)
        assertEquals("🌐 Kotlin Coroutines guide", parsed!!.summaryText)
    }

    @Test
    fun testParseBrowserNavigate() {
        val json =
            """{
            "tool_id": "call_008",
            "name": "browser_navigate",
            "args": {"url": "https://example.com"},
            "result": {"title": "Example Domain"}
        }"""
        val parsed = parseToolOutput(json, "browser_navigate", false)
        assertNotNull(parsed)
        assertEquals("https://example.com", parsed!!.summaryText)
    }

    @Test
    fun testParseClarify() {
        val json =
            """{
            "tool_id": "call_009",
            "name": "clarify",
            "args": {"question": "Which environment?"},
            "result": {"user_response": "staging"}
        }"""
        val parsed = parseToolOutput(json, "clarify", false)
        assertNotNull(parsed)
        assertEquals("Which environment?", parsed!!.summaryText)
    }

    // ── Running state ─────────────────────────────────────────

    @Test
    fun testParseRunningState() {
        val json =
            """{"tool_id": "call_010", "name": "terminal", "args": {"command": "sleep 10"}}"""
        val parsed = parseToolOutput(json, "terminal", true)
        assertNotNull(parsed)
        assertTrue(parsed!!.isRunning)
    }

    @Test
    fun testDecorativeToolSummaryPrefixesAreRemovedForRendering() {
        assertEquals("Kotlin guide", toolSummaryLabel("🌐 Kotlin guide"))
        assertEquals("Fact added", toolSummaryLabel("🧠 Fact added"))
        assertEquals("query", toolSummaryLabel("𝕏 query"))
        assertEquals("$ ls", toolSummaryLabel("$ ls"))
        assertEquals("plain summary", toolSummaryLabel("plain summary"))
    }

    // ── Unknown tool fallback ─────────────────────────────────

    @Test
    fun testParseUnknownTool_noSummary() {
        val json =
            """{
            "tool_id": "call_011",
            "name": "weird_tool",
            "args": {"input": "data"},
            "result": {"output": "processed"}
        }"""
        val parsed = parseToolOutput(json, "weird_tool", false)
        assertNotNull(parsed)
        assertNull(parsed!!.summaryText) // no known config → no summary
        assertEquals("processed", parsed.mainOutput)
    }

    // ── Non-JSON content fallback ─────────────────────────────

    @Test
    fun testParseNonJson_returnsNull() {
        val parsed = parseToolOutput("just plain text", "terminal", false)
        assertNull(parsed)
    }

    // ── Empty args ────────────────────────────────────────────

    @Test
    fun testParseTerminal_withoutArgs() {
        val json =
            """{
            "tool_id": "call_012",
            "name": "terminal",
            "result": {"stdout": "done", "exit_code": 0}
        }"""
        val parsed = parseToolOutput(json, "terminal", false)
        assertNotNull(parsed)
        assertTrue(parsed!!.isTerminal)
        assertEquals("done", parsed.stdout)
        assertEquals(0, parsed.exitCode)
        assertNull(parsed.summaryText) // no args → no summary
    }

    // ── Diff parsing & Patch tool tests ───────────────────────

    @Test
    fun testParseDiffText_unifiedDiff() {
        val rawDiff =
            """
            --- app/src/Main.kt
            +++ app/src/Main.kt
            @@ -1,3 +1,3 @@
             fun main() {
            -    println("hello")
            +    println("hello world")
             }
            """.trimIndent()

        val result = parseDiffText(rawDiff)
        assertEquals("app/src/Main.kt", result.filePath)
        assertEquals(1, result.additionsCount)
        assertEquals(1, result.deletionsCount)

        val addedLine = result.lines.find { it.type == DiffLineType.ADDED }
        assertNotNull(addedLine)
        assertEquals("+    println(\"hello world\")", addedLine!!.text)
    }

    @Test
    fun testParseToolOutput_patchReplaceMode() {
        val json =
            """{
            "tool_id": "call_patch_1",
            "name": "patch",
            "args": {
                "path": "app/config.json",
                "old_string": "debug=false",
                "new_string": "debug=true"
            },
            "result": {
                "output": "--- app/config.json\n+++ app/config.json\n@@ -1,1 +1,1 @@\n-debug=false\n+debug=true"
            }
        }"""
        val parsed = parseToolOutput(json, "patch", false)
        assertNotNull(parsed)
        assertEquals("app/config.json", parsed!!.diffPath)
        val diffOutput = parsed.diffOutput
        assertNotNull(diffOutput)
        assertTrue(diffOutput!!.contains("-debug=false"))
        assertTrue(diffOutput.contains("+debug=true"))
    }

    @Test
    fun testParseToolOutput_editTool() {
        val json =
            """{
            "tool_id": "call_edit_1",
            "name": "edit",
            "args": {
                "path": "app/src/Main.kt",
                "old_string": "val x = 1",
                "new_string": "val x = 2"
            },
            "result": {
                "output": "--- app/src/Main.kt\n+++ app/src/Main.kt\n@@ -1,1 +1,1 @@\n-val x = 1\n+val x = 2"
            }
        }"""
        val parsed = parseToolOutput(json, "edit", false)
        assertNotNull(parsed)
        assertEquals("app/src/Main.kt", parsed!!.diffPath)
        val editDiff = parsed.diffOutput
        assertNotNull(editDiff)
        assertTrue(editDiff!!.contains("-val x = 1"))
        assertTrue(editDiff.contains("+val x = 2"))
    }

    @Test
    fun testParseSkillManage_createAndPatch() {
        val createJson =
            """{
            "tool_id": "call_sm_1",
            "name": "skill_manage",
            "args": {"action": "patch", "name": "our-workflow"},
            "result": {"success": true, "message": "Patched skill our-workflow"}
        }"""
        val parsed = parseToolOutput(createJson, "skill_manage", false)
        assertNotNull(parsed)
        assertEquals("⚡ Skill Patched: our-workflow", parsed!!.summaryText)
        assertEquals("✅ Patched skill our-workflow", parsed.mainOutput)
    }

    @Test
    fun testParseMemory_selfImprovementBadge() {
        val memJson =
            """{
            "tool_id": "call_mem_1",
            "name": "memory",
            "args": {"action": "add", "target": "user"},
            "result": {"success": true, "usage": "1,200 / 2,200 chars"}
        }"""
        val parsed = parseToolOutput(memJson, "memory", false)
        assertNotNull(parsed)
        assertEquals("🧠 Memory Saved (user)", parsed!!.summaryText)
    }
}
