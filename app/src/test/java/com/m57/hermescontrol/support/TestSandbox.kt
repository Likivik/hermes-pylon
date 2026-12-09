package com.m57.hermescontrol.support

import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.util.Comparator

/**
 * A private filesystem for one test.
 *
 * Tests that write files currently share the working directory, so two of them running at once
 * fight over the same paths — and a failing test leaves rubbish behind for the next one. A
 * sandbox gives each test its own root, removes it on [close], and makes the path a value
 * instead of a convention.
 *
 * Ports are deliberately absent: the suites that need a server use MockWebServer, which binds
 * port 0 and needs no help here.
 */
class TestSandbox : AutoCloseable {
    /** The root this sandbox owns. Everything it hands out lives underneath. */
    val root: Path = Files.createTempDirectory("pylon-test-")

    /**
     * A path under [root]. Parent directories are not created: a test that wants a missing
     * directory should have to say so, and the failure is clearer when it does.
     */
    fun file(vararg segments: String): File = root.resolve(segments.joinToString(File.separator)).toFile()

    override fun close() {
        if (!Files.exists(root)) return
        Files.walk(root).use { paths ->
            paths.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
        }
    }
}
