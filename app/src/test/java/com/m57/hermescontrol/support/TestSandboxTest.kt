package com.m57.hermescontrol.support

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files

/**
 * The sandbox exists so that two tests can run at the same time without writing to the same
 * place. These tests state that contract directly: separate roots, files confined to the root,
 * and nothing left behind afterwards.
 */
class TestSandboxTest {
    @Test
    fun `two sandboxes do not share a root`() {
        TestSandbox().use { first ->
            TestSandbox().use { second ->
                assertNotEquals(first.root.toAbsolutePath(), second.root.toAbsolutePath())
            }
        }
    }

    @Test
    fun `a file lands inside the root and keeps its content`() {
        TestSandbox().use { sandbox ->
            val file = sandbox.file("cache", "session.json")
            file.parentFile!!.mkdirs()
            file.writeText("""{"ok":true}""")

            assertTrue(file.toPath().startsWith(sandbox.root))
            assertEquals("""{"ok":true}""", file.readText())
        }
    }

    @Test
    fun `close removes everything it created`() {
        val sandbox = TestSandbox()
        val file = sandbox.file("nested", "deeper", "note.txt")
        file.parentFile!!.mkdirs()
        file.writeText("x")
        val root = sandbox.root

        sandbox.close()

        assertFalse(Files.exists(root), "sandbox root survived close()")
    }

    @Test
    fun `close is safe to call twice`() {
        val sandbox = TestSandbox()
        sandbox.close()
        sandbox.close()
    }
}
