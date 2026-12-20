package com.m57.hermescontrol.ui.chat

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ChatFileChangeTest {
    private fun step(
        key: String = "t1",
        toolName: String = "patch",
        status: ToolStatus? = ToolStatus.COMPLETED,
        rawPayload: String,
        timestamp: Long = 1_000L,
    ) = ActivityStep(
        key = key,
        toolName = toolName,
        status = status,
        timestamp = timestamp,
        rawPayload = rawPayload,
    )

    @Test
    fun `single patch produces one row with diff stats`() {
        val payload =
            """
            {
              "name": "patch",
              "args": {"path": "src/A.kt"},
              "result": {
                "success": true,
                "files_modified": ["src/A.kt"],
                "diff": "--- a/src/A.kt\n+++ b/src/A.kt\n@@ -1,2 +1,2 @@\n-one\n+two\n same\n+three\n"
              }
            }
            """.trimIndent()

        val changes = parseFileChanges(listOf(step(rawPayload = payload)))

        assertEquals(1, changes.size)
        val change = changes.single()
        assertEquals("src/A.kt", change.path)
        assertEquals(FileChangeKind.MODIFIED, change.kind)
        assertEquals(2, change.added)
        assertEquals(1, change.removed)
        assertEquals("t1", change.stepKey)
        assertEquals(ToolStatus.COMPLETED, change.status)
    }

    @Test
    fun `multi-file patch produces one row per file`() {
        val payload =
            """
            {
              "name": "patch",
              "result": {
                "success": true,
                "files_modified": ["a.kt", "b.kt"],
                "diff": "--- a/a.kt\n+++ b/a.kt\n@@ -1 +1 @@\n-old\n+new\n--- a/b.kt\n+++ b/b.kt\n@@ -1 +1 @@\n-x\n+y\n+z\n"
              }
            }
            """.trimIndent()

        val changes = parseFileChanges(listOf(step(rawPayload = payload)))

        assertEquals(listOf("a.kt", "b.kt"), changes.map { it.path })
        assertEquals(1, changes[0].added)
        assertEquals(1, changes[0].removed)
        assertEquals(2, changes[1].added)
        assertEquals(1, changes[1].removed)
    }

    @Test
    fun `write_file is a file row without invented stats`() {
        val payload =
            """
            {
              "name": "write_file",
              "result": {
                "bytes_written": 12,
                "files_modified": ["src/B.kt"]
              }
            }
            """.trimIndent()

        val change = parseFileChanges(listOf(step(toolName = "write_file", rawPayload = payload))).single()

        assertEquals("src/B.kt", change.path)
        assertEquals(FileChangeKind.WRITTEN, change.kind)
        assertNull(change.added)
        assertNull(change.removed)
    }

    @Test
    fun `repeated successful edits coalesce to latest stats and count`() {
        fun payload(diff: String) =
            """
            {
              "name": "patch",
              "result": {
                "success": true,
                "files_modified": ["src/A.kt"],
                "diff": "$diff"
              }
            }
            """.trimIndent()

        val first =
            step(
                key = "t1",
                timestamp = 1_000,
                rawPayload = payload("--- a/src/A.kt\\n+++ b/src/A.kt\\n@@ -1 +1 @@\\n-old\\n+new\\n"),
            )
        val second =
            step(
                key = "t2",
                timestamp = 2_000,
                rawPayload = payload("--- a/src/A.kt\\n+++ b/src/A.kt\\n@@ -1 +1 @@\\n-old\\n+new\\n+more\\n"),
            )

        val change = parseFileChanges(listOf(first, second)).single()

        assertEquals(2, change.editCount)
        assertEquals(2, change.added)
        assertEquals(1, change.removed)
        assertEquals("t2", change.stepKey)
    }

    @Test
    fun `running patch is running and not a completed change`() {
        val payload =
            """
            {
              "name": "patch",
              "args": {"path": "src/Live.kt"}
            }
            """.trimIndent()

        val change =
            parseFileChanges(
                listOf(step(key = "run", status = ToolStatus.RUNNING, rawPayload = payload)),
            ).single()

        assertEquals("src/Live.kt", change.path)
        assertEquals(ToolStatus.RUNNING, change.status)
        assertTrue(change.status != ToolStatus.COMPLETED)
    }

    @Test
    fun `failed patch and no-change patch produce no completed change`() {
        val failed =
            """
            {"name":"patch","result":{"success":false,"error":"nope","files_modified":["a.kt"]}}
            """.trimIndent()
        val noChange =
            """
            {"name":"patch","result":{"success":true,"no_change":true,"files_modified":["a.kt"]}}
            """.trimIndent()
        val writeError =
            """
            {"name":"write_file","result":{"bytes_written":0,"error":"bad"}}
            """.trimIndent()

        assertTrue(parseFileChanges(listOf(step(key = "f", rawPayload = failed))).isEmpty())
        assertTrue(parseFileChanges(listOf(step(key = "n", rawPayload = noChange))).isEmpty())
        assertTrue(
            parseFileChanges(listOf(step(key = "w", toolName = "write_file", rawPayload = writeError))).isEmpty(),
        )
    }

    @Test
    fun `rename and delete keep their kinds and old path`() {
        val rename =
            """
            {
              "name": "patch",
              "result": {
                "success": true,
                "files_modified": ["new.kt"],
                "diff": "diff --git a/old.kt b/new.kt\nsimilarity index 90%\nrename from old.kt\nrename to new.kt\n"
              }
            }
            """.trimIndent()
        val delete =
            """
            {
              "name": "patch",
              "result": {
                "success": true,
                "files_deleted": ["gone.kt"],
                "diff": "--- a/gone.kt\n+++ /dev/null\n@@ -1 +0,0 @@\n-line\n"
              }
            }
            """.trimIndent()

        val renamed = parseFileChanges(listOf(step(key = "r", rawPayload = rename))).single()
        assertEquals(FileChangeKind.RENAMED, renamed.kind)
        assertEquals("new.kt", renamed.path)
        assertEquals("old.kt", renamed.oldPath)

        val deleted = parseFileChanges(listOf(step(key = "d", rawPayload = delete))).single()
        assertEquals(FileChangeKind.DELETED, deleted.kind)
        assertEquals("gone.kt", deleted.path)
        assertEquals(1, deleted.removed)
    }

    @Test
    fun `metadata lines are not diff stats and malformed payloads are ignored`() {
        val payload =
            """
            {
              "name": "patch",
              "result": {
                "success": true,
                "files_created": ["new.kt"],
                "diff": "diff --git a/new.kt b/new.kt\nnew file mode 100644\nindex 111..222\n--- /dev/null\n+++ b/new.kt\n@@ -0,0 +1,2 @@\n+one\n+two\n"
              }
            }
            """.trimIndent()

        val change = parseFileChanges(listOf(step(rawPayload = payload))).single()
        assertEquals(FileChangeKind.CREATED, change.kind)
        assertEquals(2, change.added)
        assertEquals(0, change.removed)
        assertTrue(parseFileChanges(listOf(step(key = "bad", rawPayload = "not json"))).isEmpty())
    }

    @Test
    fun `duplicate and reordered steps are idempotent`() {
        fun payload(
            path: String,
            diff: String,
        ) = """
            {"name":"patch","result":{"success":true,"files_modified":["$path"],"diff":"$diff"}}
            """.trimIndent()

        val a =
            step(
                key = "t1",
                timestamp = 2_000,
                rawPayload = payload("b.kt", "--- a/b.kt\\n+++ b/b.kt\\n@@ -1 +1 @@\\n-x\\n+y\\n"),
            )
        val b =
            step(
                key = "t2",
                timestamp = 1_000,
                rawPayload = payload("a.kt", "--- a/a.kt\\n+++ b/a.kt\\n@@ -1 +1 @@\\n-old\\n+new\\n"),
            )

        val first = parseFileChanges(listOf(a, b, a))
        val second = parseFileChanges(listOf(b, a))

        assertEquals(first, second)
        assertEquals(listOf("a.kt", "b.kt"), first.map { it.path })
    }

    @Test
    fun `binary diff falls back to a path-only row`() {
        val payload =
            """
            {
              "name": "patch",
              "result": {
                "success": true,
                "files_modified": ["assets/logo.png"],
                "diff": "Binary files a/assets/logo.png and b/assets/logo.png differ\n"
              }
            }
            """.trimIndent()

        val change = parseFileChanges(listOf(step(rawPayload = payload))).single()
        assertEquals("assets/logo.png", change.path)
        assertNull(change.added)
        assertNull(change.removed)
    }

    @Test
    fun `raw diff secrets are not exposed by the change model`() {
        val payload =
            """
            {
              "name": "patch",
              "result": {
                "success": true,
                "files_modified": ["src/A.kt"],
                "diff": "--- a/src/A.kt\n+++ b/src/A.kt\n@@ -1 +1 @@\n-old\n+api_key=SUPER_SECRET\n"
              }
            }
            """.trimIndent()

        val changes = parseFileChanges(listOf(step(rawPayload = payload)))
        assertTrue(changes.none { it.toString().contains("SUPER_SECRET") })
    }
}
