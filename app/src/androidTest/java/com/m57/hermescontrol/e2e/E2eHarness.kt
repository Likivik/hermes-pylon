package com.m57.hermescontrol.e2e

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.m57.hermescontrol.data.config.GatewayInstance
import com.m57.hermescontrol.data.local.AuthManager
import com.m57.hermescontrol.data.remote.AuthPayloads
import com.m57.hermescontrol.data.remote.GatewayClientKind
import com.m57.hermescontrol.data.remote.HermesHttpConfig
import com.m57.hermescontrol.data.remote.createGatewayTransportClient
import com.m57.hermescontrol.data.ws.HermesWsClient
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.HttpHeaders
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Seeds the app's real auth store so MainActivity lands on ChatScreen
 * (the rail) instead of LandingScreen. androidTest runs in the app
 * process, so AuthManager's public save API is directly callable and
 * tokenFlow reactively re-navigates any already-launched activity.
 */
object E2eHarness {
    /**
     * Reset every piece of process-wide state that the previous test left
     * behind, so scripted reply ids `"1"`/`"2"`/`"3"` and the gate
     * `last_session == null` actually hold for the next test.
     *
     * Must be called BEFORE `seedServerProfile()` (so profile selection is
     * the seed value, not a stale one) and BEFORE `e2eWsOverride = wsUrl`
     * (so the next WS connect consumes the override, not the seeded
     * 127.0.0.1:9119 from a previous test).
     *
     * Two leak vectors if you skip this:
     *  1. `HermesWsClient` is a Kotlin `object`: `requestId`
     *     (process-scope AtomicInteger) survives across tests in the same
     *     instrumentation JVM, so later tests start with id > 1 and
     *     scripted `"1"`/`"2"`/`"3"` envelopes silently miss.
     *  2. `hermes_rail.xml` SharedPreferences (pinned, home_order,
     *     last_session) persists across tests too — a stale `last_session`
     *     routes `handleGatewayReady` into `switchSession(stale_id)`,
     *     which fires an unscripted `session.resume` and an extra
     *     `loadSessions`, so the third scripted envelope (`"3"`) gets
     *     consumed for the wrong RPC.
     */
    fun resetStateForTest() {
        // Full teardown, not just a counter reset: the singleton HermesWsClient
        // survives across tests in the same instrumentation JVM. Clearing only
        // requestId left a live socket + messageQueue + pendingCalls from the
        // prior test, which rerouted/consumed scripted replies out of order.
        // disconnect(clearPendingMessages=true) resets socket, queue, pending
        // calls, generation, status in one call.
        HermesWsClient.disconnect(clearPendingMessages = true)
        HermesWsClient.resetRequestCounterForTest(rejectInflight = true)
        HermesWsClient.e2eWsOverride = null
        // Wipe the per-test rail prefs (pinned, home_order, last_session,
        // icon_recents). Without this, the rail prefs leak across tests in
        // the same instrumentation JVM: a `last_session="stored-current"` set
        // by RenameE2eTest survives into RailReorderE2eTest, routing
        // handleGatewayReady into switchSession(staleId) → which fires an
        // unscripted session.resume before any scripted envelope lands.
        runCatching {
            androidx.test.core.app.ApplicationProvider
                .getApplicationContext<android.content.Context>()
                .getSharedPreferences("hermes_rail", 0)
                .edit()
                .clear()
                .commit()
        }
    }

    fun seedServerProfile(baseUrl: String = "http://127.0.0.1:9119/") {
        // E2E: the test sets HermesWsClient.e2eWsOverride to the MockWebServer
        // URL before launch, so no placeholder is needed here — a placeholder to
        // 9119 caused a doomed first connect (e2e-37 log: ConnectException to
        // ws://127.0.0.1:9119/ws before the real socket opened).
        val profile =
            GatewayInstance(
                id = AuthManager.DEFAULT_PROFILE_ID,
                name = "E2E",
                baseUrl = baseUrl,
                // "token", NOT "ticket": a ticket profile puts openSocket into gated mode,
                // which POSTs api/auth/ws-ticket to a server that does not exist in the
                // test env, yielding TRANSIENT_FAILURE and a deferred socket — the WS
                // override is never reached. "token" takes the non-gated path where
                // the offline refresh is best-effort, so the override URL wins.
            )
        AuthManager.saveGatewayInstancesAndSelect(
            profiles = listOf(profile),
            profileId = AuthManager.DEFAULT_PROFILE_ID,
            token = "e2e-token",
        )
        // Force re-publish even if selected id was already the default:
        AuthManager.setSelectedProfileId(AuthManager.DEFAULT_PROFILE_ID)
    }

    /**
     * Read the ephemeral dashboard password from the test-runner args.
     * CI passes it via `-Pandroid.testInstrumentationRunnerArguments.e2ePassword=...`.
     * Returns `null` if the arg is absent or blank — callers should fail with a
     * clear message rather than silently using an empty password.
     */
    fun realGatewayPasswordFromArgs(): String? {
        val args = androidx.test.platform.app.InstrumentationRegistry.getArguments()
        val pw = args.getString("e2ePassword")?.takeIf { it.isNotBlank() }
        return pw
    }

    /**
     * Base URL of the real gateway under test.
     *
     * CI passes nothing and gets 10.0.2.2:8642 (the workflow's gateway port).
     * A developer box generally CANNOT use 8642: the live Hermes gateway owns
     * that port (and 8643-8645), and pointing the E2E classes at it would
     * rename/delete/archive *real* sessions. So a local run starts its own
     * fixture on a free port (scripts/e2e_gateway.py) and passes
     * `-Pandroid.testInstrumentationRunnerArguments.e2eBaseUrl=http://10.0.2.2:<port>/`.
     */
    fun realGatewayBaseUrlFromArgs(default: String = "http://10.0.2.2:8642/"): String {
        val args = androidx.test.platform.app.InstrumentationRegistry.getArguments()
        val url = args.getString("e2eBaseUrl")?.takeIf { it.isNotBlank() }
        return url?.let { if (it.endsWith("/")) it else "$it/" } ?: default
    }

    /**
     * Seed the profile against the REAL gateway (the workflow-started
     * `hermes dashboard` on 127.0.0.1:8642) using the ephemeral CI password.
     *
     * Auth flow (mirrors what AuthLoginViewModel.connectBasicAuth does):
     *  1. POST `/auth/password-login` with `{provider:"basic", username, password, next:""}`
     *     via the shared `OkHttpProvider.probe` client. The probe carries the
     *     `PersistentCookieJar`, so the Set-Cookie response lands in the
     *     active serverId scope (set by `saveGatewayInstancesAndSelect`).
     *  2. Save the profile with `baseUrl="http://127.0.0.1:8642/"` and set
     *     `wsAuthParam="ticket"` on the SELECTED profile, putting
     *     `AuthManager.isGatedMode()` into true. Subsequent
     *     `HermesWsClient.openSocket()` mints a ws-ticket via
     *     `POST /api/auth/ws-ticket` (carrying the session cookie from step 1).
     *     3. Set `HermesWsClient.e2eWsOverride = baseUrl + "/api/ws"`. The override
     *        is a BASE url — `openSocket()` appends `?ticket=<minted>` when a
     *        ticket was just minted in gated mode, so the real `/api/ws` rejects
     *        unauthenticated handshakes.
     */
    fun seedRealGatewayProfile(
        baseUrl: String = realGatewayBaseUrlFromArgs(),
        password: String,
    ) {
        require(password.isNotBlank()) {
            "seedRealGatewayProfile requires a non-blank password (the CI ephemeral password)"
        }
        // Pin the cookie scope to the default profile id BEFORE the login so
        // the Set-Cookie response lands in the same scope the selected profile
        // will own after saveGatewayInstancesAndSelect(). Without this, a
        // previous real-gateway test that switched the scope elsewhere would
        // leave the cookies stranded in that other scope and the ticket mint
        // would miss them.
        com.m57.hermescontrol.data.remote.CookieManager.useStore(AuthManager.DEFAULT_PROFILE_ID)
        com.m57.hermescontrol.data.remote.CookieManager.beginAuthentication()

        val passwordJson = AuthPayloads.passwordLogin(username = "admin", password = password)
        val loginMediaType = "application/json; charset=utf-8".toMediaType()
        val loginBody = passwordJson.toRequestBody(loginMediaType)

        // Build the request against the probe so CookieJar captures Set-Cookie.
        // We pinned the cookie scope to DEFAULT_PROFILE_ID and called
        // beginAuthentication() above, mirroring AuthLoginViewModel — the
        // pinned scope means the cookies land in the same scope the selected
        // profile will own after saveGatewayInstancesAndSelect().
        // Ktor on the app's own transport: the cookie jar is still open from
        // beginAuthentication() above, so the Set-Cookie on this response lands
        // in the pinned DEFAULT_PROFILE_ID scope.
        val loginStatus =
            try {
                runBlocking {
                    val client =
                        createGatewayTransportClient(GatewayClientKind.Session, config = HermesHttpConfig.Probe)
                    try {
                        client
                            .post(baseUrl.trimEnd('/') + "/auth/password-login") {
                                header(HttpHeaders.ContentType, "application/json")
                                setBody(loginBody)
                            }.status
                            .value
                    } finally {
                        client.close()
                    }
                }
            } catch (t: Throwable) {
                throw IllegalStateException(
                    "seedRealGatewayProfile: password-login HTTP call failed against $baseUrl — " +
                        "is the real gateway up and basic-auth wired? ${t.message}",
                    t,
                )
            }
        if (loginStatus !in 200..299) {
            throw IllegalStateException(
                "seedRealGatewayProfile: password-login returned HTTP $loginStatus for " +
                    "admin@$baseUrl. Wrong username/password? Wrong provider? " +
                    "Expected {provider:\"basic\", username:\"admin\", password, next:\"\"}.",
            )
        }

        val profile =
            GatewayInstance(
                id = AuthManager.DEFAULT_PROFILE_ID,
                name = "E2E-REAL",
                baseUrl = baseUrl,
                // ticket mode: real ws-ticket flow against the real gateway.
                wsAuthParam = "ticket",
            )
        AuthManager.saveGatewayInstancesAndSelect(
            profiles = listOf(profile),
            profileId = AuthManager.DEFAULT_PROFILE_ID,
            token = "e2e-token", // placeholder; real auth via ticket
        )
        // Belt-and-suspenders: in case the profile persisted a previous
        // wsAuthParam, force it to "ticket" on the selected one.
        AuthManager.setWsAuthParam("ticket")
        AuthManager.setSelectedProfileId(AuthManager.DEFAULT_PROFILE_ID)
        // Point the WS client at the real /api/ws endpoint of the gateway.
        // openSocket() appends ?ticket=<minted> in gated mode.
        // 10.0.2.2 = emulator alias for the host loopback (gateway hosts on
        // the CI runner). ws:// scheme for the WS upgrade.
        HermesWsClient.e2eWsOverride =
            baseUrl.trimEnd('/').replaceFirst("http://", "ws://") + "/api/ws"
    }

    /**
     * Wait (up to [timeoutMillis]) for at least [index]+1 rail items to render
     * and return the UI tag (`rail_item_<id>`) at [index] in semantics order.
     * Matches by tag PREFIX so tests never parse/depend on RPC id fields —
     * session.list's `id` is the only id the rail tags by (stored_session_id
     * ≠ list id, e2e-69 lesson).
     */
    fun waitForRailItemAt(
        composeRule: ComposeTestRule,
        index: Int,
        timeoutMillis: Long = 30_000,
    ): String {
        val railItemMatcher = railItemMatcher()
        composeRule.waitUntil(timeoutMillis) {
            composeRule.onAllNodes(railItemMatcher).fetchSemanticsNodes().size > index
        }
        return composeRule.onAllNodes(railItemMatcher)
            .fetchSemanticsNodes()
            .getOrNull(index)
            ?.config?.getOrElse(SemanticsProperties.TestTag) { "" }
            ?.takeIf { it.isNotEmpty() }
            ?: error("rail item at index $index rendered but no tag found")
    }

    /** First rail item — convenience wrapper over [waitForRailItemAt]. */
    fun waitForFirstRailItem(
        composeRule: ComposeTestRule,
        timeoutMillis: Long = 30_000,
    ): String = waitForRailItemAt(composeRule, 0, timeoutMillis)

    /** First rail item or null if none rendered within a short poll (non-throwing). */
    fun waitForFirstRailItemOrNull(
        composeRule: ComposeTestRule,
        timeoutMillis: Long = 15_000,
    ): String? =
        try {
            waitForRailItemAt(composeRule, 0, timeoutMillis)
        } catch (t: Throwable) {
            null
        }

    /**
     * Number of currently rendered rail_item_ nodes. Used by
     * NoAutoCreateE2eTest to assert the rail contains only the seeded rows
     * (an auto-created session would add one).
     */
    fun countRailItems(composeRule: ComposeTestRule): Int =
        composeRule.onAllNodes(railItemMatcher()).fetchSemanticsNodes().size

    /** All currently rendered rail tag strings (diagnostic for NoAutoCreate). */
    fun renderedRailTags(composeRule: ComposeTestRule): List<String> =
        composeRule.onAllNodes(railItemMatcher())
            .fetchSemanticsNodes()
            .mapNotNull { it.config.getOrElse(SemanticsProperties.TestTag) { "" } }
            .filter { it.isNotEmpty() }

    /**
     * WITH AUTO-CREATE DISABLED: launch lands on an EMPTY chat pane (no
     * session selected). Tests must explicitly pick a rail session — this
     * waits for rail item [index], taps it, and waits for the session to be
     * selected & ready. Returns the tapped item's UI tag.
     *
     * Preserves the old rail item at [index] semantics (the auto-create used
     * to occupy index 0, so tests that wanted the seeded background row used
     * [index]=1; with no auto-create, the seeded rows shift up by one and
     * callers pass the same logical position).
     */
    fun selectSessionAt(
        composeRule: ComposeTestRule,
        index: Int,
        timeoutMillis: Long = 30_000,
    ): String {
        val tag = waitForRailItemAt(composeRule, index, timeoutMillis)
        composeRule.onNodeWithTag(tag).performClick()
        composeRule.waitForIdle()
        return tag
    }

    /**
     * Tap the top-bar session refresh — the only way a test can force a
     * session.list re-list from the gateway — and wait a BOUNDED time for that
     * round trip to land.
     *
     * `waitForIdle()` drains the UI, not the socket, so a refresh-then-assert
     * test can otherwise read the PRE-refresh rail and pass for the wrong
     * reason (that is exactly how RenameE2eTest stayed green while every rename
     * was rejected with a 4001 server-side). The gateway under test sits on the
     * runner's loopback, so a short, documented settle is enough.
     *
     * Refresh moved into the chat top bar's overflow menu, so this opens the menu first. Both nodes
     * are inside merged parents, so they are only reachable through the unmerged tree.
     */
    fun refreshSessions(
        composeRule: ComposeTestRule,
        settleMillis: Long = 1_500,
    ) {
        composeRule.onNodeWithTag("chat_actions_button", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("chat_actions_refresh", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()
        val deadline = System.currentTimeMillis() + settleMillis
        while (System.currentTimeMillis() < deadline) {
            composeRule.waitForIdle()
            Thread.sleep(50)
        }
    }

    private fun railItemMatcher() =
        SemanticsMatcher("rail item") { node ->
            node.config.getOrElse(SemanticsProperties.TestTag) { "" }
                .takeIf { it.isNotEmpty() }
                ?.startsWith("rail_item_") == true
        }
}
