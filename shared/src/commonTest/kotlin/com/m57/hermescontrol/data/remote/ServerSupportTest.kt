package com.m57.hermescontrol.data.remote

import com.m57.hermescontrol.data.remote.generated.GetHealthApiHealthGetResponse
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ServerSupportTest {
    private val baseUrl = ServerEndpoint.parse("https://gw.example/").baseUrl

    private fun apiWith(
        body: String,
        status: HttpStatusCode = HttpStatusCode.OK,
        paths: MutableList<String> = mutableListOf(),
    ): HermesApi =
        HermesApi(
            createHermesHttpClient(
                MockEngine { request ->
                    paths += request.url.encodedPath
                    respond(
                        content = body,
                        status = status,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                    )
                },
            ),
            baseUrl,
        )

    @Test
    fun parses_two_and_three_part_versions() {
        assertEquals(ServerVersion(1, 2, 0), ServerVersion.parse("1.2"))
        assertEquals(ServerVersion(1, 2, 3), ServerVersion.parse("1.2.3"))
        assertEquals(ServerVersion(1, 2, 3), ServerVersion.parse("  1.2.3  "))
    }

    @Test
    fun orders_versions_numerically_not_lexicographically() {
        assertTrue(ServerVersion.parse("1.0.8")!! < ServerVersion.parse("1.0.9")!!)
        assertTrue(ServerVersion.parse("1.0.9")!! < ServerVersion.parse("1.10.0")!!)
        assertTrue(ServerVersion.parse("1.2")!! == ServerVersion.parse("1.2.0")!!)
        assertTrue(ServerVersion.parse("2.0")!! > ServerVersion.parse("1.99.99")!!)
    }

    @Test
    fun rejects_pre_release_placeholder_and_malformed_versions() {
        val bad =
            listOf(
                null,
                "",
                "   ",
                "0.0.0",
                "1.2.3-rc1",
                "1.2.3+build",
                "1",
                "1.2.3.4",
                "1.x.0",
                "-1.2.3",
                "v1.2.3",
                "1..2",
                "999999999999999999999.0.0",
            )
        bad.forEach { raw ->
            assertNull(ServerVersion.parse(raw), "expected $raw to parse as unknown")
        }
    }

    @Test
    fun classifies_below_within_above_and_unknown_against_generated_range() {
        assertEquals(SupportStatus.BelowFloor, ServerSupportPolicy.status("1.0.7"))
        assertEquals(SupportStatus.BelowFloor, ServerSupportPolicy.status("1.0"))
        assertEquals(SupportStatus.Supported, ServerSupportPolicy.status("1.0.8"))
        assertEquals(SupportStatus.AboveTested, ServerSupportPolicy.status("1.0.9"))
        assertEquals(SupportStatus.AboveTested, ServerSupportPolicy.status("2.0"))
        assertEquals(SupportStatus.Unknown, ServerSupportPolicy.status("0.0.0"))
        assertEquals(SupportStatus.Unknown, ServerSupportPolicy.status("garbage"))
        assertEquals(SupportStatus.Unknown, ServerSupportPolicy.status(null))
    }

    @Test
    fun decision_matrix_below_tested_floor_warns_once_instead_of_refusing() {
        // The nix-env deployment target reports 1.0.6: with HARD_MIN = 0.0.0 no version is refused.
        assertEquals("0.0.0", SupportedServers.HARD_MIN)
        val nixEnv = ServerSupportPolicy.decide("1.0.6", commit = "bfc3c81c")
        assertIs<SupportDecision.WarnOnce>(nixEnv)
        assertEquals("server 1.0.6 below tested 1.0.8 — untested, continuing", nixEnv.message)

        // Every parseable version below the tested floor warns; none can hit Refuse by default.
        val below = listOf("1.0.7", "1.0.6", "1.0.5", "1.0", "0.9.9")
        for (raw in below) {
            val decision = ServerSupportPolicy.decide(raw, commit = "old")
            assertIs<SupportDecision.WarnOnce>(decision)
            assertTrue(decision.message.contains(raw), decision.message)
            assertTrue(decision.message.contains(SupportedServers.MIN_SERVER_VERSION), decision.message)
            assertTrue(decision.message.contains("untested"), decision.message)
        }
    }

    @Test
    fun an_explicit_evidence_backed_hard_floor_is_the_only_refuse_path() {
        val refused = ServerSupportPolicy.decide("1.0.6", hardFloor = "1.0.7")
        assertIs<SupportDecision.Refuse>(refused)
        assertTrue(refused.message.contains("hard minimum 1.0.7"), refused.message)
        assertEquals(
            SupportDecision.WarnOnce("server 1.0.6 below tested 1.0.8 — untested, continuing").message,
            (ServerSupportPolicy.decide("1.0.6", hardFloor = "0.0.0") as SupportDecision.WarnOnce).message,
        )
    }

    @Test
    fun decision_matrix_within_tested_range_is_silent() {
        assertEquals(SupportDecision.Ok, ServerSupportPolicy.decide("1.0.8", commit = SupportedServers.TESTED_COMMIT))
    }

    @Test
    fun decision_matrix_above_tested_through_warns_once_without_blocking() {
        val decision = ServerSupportPolicy.decide("1.0.9", commit = "future")
        assertIs<SupportDecision.WarnOnce>(decision)
        assertTrue(decision.message.contains("1.0.9"), decision.message)
        assertTrue(decision.message.contains(SupportedServers.TESTED_THROUGH_VERSION), decision.message)
    }

    @Test
    fun decision_matrix_unknown_and_unparseable_degrade_to_unknown() {
        assertEquals(SupportDecision.Unknown, ServerSupportPolicy.decide("0.0.0", commit = null))
        assertEquals(SupportDecision.Unknown, ServerSupportPolicy.decide("not-a-version"))
        assertEquals(SupportDecision.Unknown, ServerSupportPolicy.decide("1.0.8-rc1"))
        assertEquals(SupportDecision.Unknown, ServerSupportPolicy.decide(null))
        assertEquals(SupportDecision.Unknown, ServerSupportPolicy.decide(""))
    }

    @Test
    fun health_response_decodes_the_self_reported_identity() {
        val health =
            HermesJson.instance
                .decodeFromString(
                    GetHealthApiHealthGetResponse.serializer(),
                    """
                    {"ok":true,"version":"1.0.8","commit":"${SupportedServers.TESTED_COMMIT}","auth_required":true,"extra":1}
                    """.trimIndent(),
                ).toDomain()
        assertEquals(true, health.ok)
        assertEquals("1.0.8", health.version)
        assertEquals(SupportedServers.TESTED_COMMIT, health.commit)
        assertEquals(true, health.authRequired)
    }

    @Test
    fun health_probe_against_the_recorded_api_health_fixture_applies_the_matrix() =
        runTest {
            val entry = GeneratedHttpFixtures.entries.single { it.id == "health" }
            assertTrue(entry.recorded, "health fixture must be recorded")
            assertEquals("1.0.8", entry.recordedFromVersion)
            assertEquals("/api/health", entry.pathTemplate)
            val paths = mutableListOf<String>()
            assertEquals(SupportDecision.Ok, ServerSupport.check(apiWith(entry.body, paths = paths)))
            assertEquals(listOf("/api/health"), paths)
        }

    @Test
    fun health_probe_reads_api_health_and_applies_the_matrix() =
        runTest {
            val paths = mutableListOf<String>()
            val body =
                """
                {"ok":true,"version":"1.0.8","commit":"${SupportedServers.TESTED_COMMIT}","auth_required":true}
                """.trimIndent()
            assertEquals(SupportDecision.Ok, ServerSupport.check(apiWith(body, paths = paths)))
            assertEquals(listOf("/api/health"), paths)
        }

    @Test
    fun health_probe_below_tested_floor_warns_and_does_not_refuse_the_nix_env_gateway() =
        runTest {
            val body = """{"ok":true,"version":"1.0.6","commit":"bfc3c81c","auth_required":true}"""
            val decision = ServerSupport.check(apiWith(body))
            assertIs<SupportDecision.WarnOnce>(decision)
            assertEquals("server 1.0.6 below tested 1.0.8 — untested, continuing", decision.message)
        }

    @Test
    fun health_probe_http_failure_is_unknown_not_fatal() =
        runTest {
            val decision = ServerSupport.check(apiWith("""{"detail":"down"}""", HttpStatusCode.ServiceUnavailable))
            assertEquals(SupportDecision.Unknown, decision)
        }

    @Test
    fun health_probe_placeholder_or_unparseable_version_is_unknown() =
        runTest {
            assertEquals(
                SupportDecision.Unknown,
                ServerSupport.check(apiWith("""{"ok":true,"version":"0.0.0","commit":"abc"}""")),
            )
            assertEquals(
                SupportDecision.Unknown,
                ServerSupport.check(apiWith("""{"ok":true,"version":"1.0.8-rc1","commit":"abc"}""")),
            )
        }

    @Test
    fun generated_supported_range_matches_recorded_fixture_provenance() {
        val recorded = GeneratedHttpFixtures.entries.filter { it.recorded }
        assertTrue(recorded.isNotEmpty(), "no recorded fixtures to derive the range from")
        val versions = recorded.mapNotNull { it.recordedFromVersion }
        assertEquals(recorded.size, versions.size, "recorded fixture is missing recordedFromVersion")
        val parsed = versions.map { ServerVersion.parse(it) ?: error("unparseable recorded version $it") }
        assertEquals(SupportedServers.MIN_SERVER_VERSION, parsed.minOrNull().toString())
        assertEquals(SupportedServers.TESTED_THROUGH_VERSION, parsed.maxOrNull().toString())
        val through = SupportedServers.TESTED_THROUGH_VERSION
        val testedCommits =
            recorded
                .filter { it.recordedFromVersion == through }
                .mapNotNull { it.recordedFromCommit }
                .toSet()
        assertEquals(setOf(SupportedServers.TESTED_COMMIT), testedCommits)
        val digests =
            recorded
                .filter { it.recordedFromVersion == through }
                .mapNotNull { it.recordedFromImageDigest }
                .filter { it.isNotBlank() }
                .toSet()
        assertEquals(digests.singleOrNull().orEmpty(), SupportedServers.TESTED_IMAGE_DIGEST)
        assertTrue(recorded.all { it.recordedFromCommit != null })
    }
}
