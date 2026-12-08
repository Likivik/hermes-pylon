package com.m57.hermescontrol.data.local

import com.m57.hermescontrol.data.config.ChatItemVisibility
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.File

/**
 * The path the pod harness cannot reach: a store file that already holds user choices, read back
 * into the flows the UI observes.
 *
 * `E2eHarness` writes through the save API, which is the path that already worked. This is the load:
 * the collector in `AuthManager.init`, not the setters.
 */
class AuthManagerStoreLoadTest {
    private val file = File.createTempFile("server_store", ".json").apply { deleteOnExit() }

    // `init` is a singleton and returns early when a store already exists, so a test without this
    // would silently run against the previous test's store.
    @BeforeEach
    fun setUp() {
        AuthManager.resetAuthStateForTest()
    }

    @AfterEach
    fun tearDown() {
        AuthManager.resetAuthStateForTest()
        file.delete()
    }

    @Test
    fun `a stored visibility reaches the flow on a cold start`() =
        runBlocking {
            file.writeText(
                """
                {"baseUrl":"https://keep.example","reasoningVisibility":"HIDDEN",
                 "toolVisibility":"SHOWN","chatFontScale":1.3}
                """.trimIndent(),
            )

            AuthManager.init(FakeStorePlatform(file))

            val restored =
                withTimeout(5_000) {
                    AuthManager.chatPrefsFlow.first { it.reasoningVisibility == ChatItemVisibility.HIDDEN }
                }
            assertEquals(ChatItemVisibility.SHOWN, restored.toolVisibility)
            assertEquals(1.3f, restored.fontScale, 0.001f)
        }

    @Test
    fun `a stored base url survives the load`() =
        runBlocking {
            file.writeText("""{"baseUrl":"https://keep.example"}""")

            AuthManager.init(FakeStorePlatform(file))

            val url =
                withTimeout(5_000) {
                    AuthManager.serverStore.stateFlow.first { it.baseUrl == "https://keep.example" }.baseUrl
                }
            assertEquals("https://keep.example", url)
        }
}
