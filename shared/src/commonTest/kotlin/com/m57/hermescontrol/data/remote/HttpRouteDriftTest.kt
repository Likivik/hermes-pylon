package com.m57.hermescontrol.data.remote

import com.m57.hermescontrol.data.model.CreateCronJobRequest
import com.m57.hermescontrol.data.model.ManagedDirectoryCreate
import com.m57.hermescontrol.data.model.ManagedFileDelete
import com.m57.hermescontrol.data.model.ManagedFileUpload
import com.m57.hermescontrol.data.model.SessionFence
import com.m57.hermescontrol.data.model.UpdateCronJobRequest
import com.m57.hermescontrol.data.remote.generated.GeneratedHttpRouteDescriptors
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNamingStrategy
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.encodeToJsonElement
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Drift and coverage gate for the typed HTTP routes ([SessionsRoutes], [CronRoutes],
 * [FilesRoutes]).
 *
 * Every declared route must be exercised by at least one checked-in fixture, and every
 * sessions/cron/files fixture must be claimed by a route. Each case then proves three things
 * against the recorded envelope: the route's verb and path template match the fixture metadata,
 * the request line from a typed [HermesApi] call is byte-identical to the recorded request, and
 * (for successful typed results) the fixture's wire keys are a subset of the DTO's serialized
 * keys.
 */
class HttpRouteDriftTest {
    private val baseUrl = ServerEndpoint.parse("https://gw.example/").baseUrl

    private class Case(
        val route: HttpRoute<*, *>,
        val fixtureId: String,
        val call: suspend (HermesApi) -> GatewayResponse<*>,
    )

    @OptIn(ExperimentalSerializationApi::class)
    private val reencodingJson =
        Json {
            namingStrategy = JsonNamingStrategy.SnakeCase
            encodeDefaults = true
            explicitNulls = true
            ignoreUnknownKeys = true
        }

    private val cases: List<Case> =
        listOf(
            Case(
                route = SessionsRoutes.list,
                fixtureId = "sessions.list",
                call = { api -> api.getSessions() },
            ),
            Case(
                route = SessionsRoutes.get,
                fixtureId = "sessions.get",
                call = { api -> api.getSession("session-abc") },
            ),
            Case(
                route = SessionsRoutes.messages,
                fixtureId = "sessions.messages",
                call = { api -> api.getSessionMessages("2026/abc", limit = 50, offset = 0) },
            ),
            Case(
                route = SessionsRoutes.messages,
                fixtureId = "sessions.messages.tool-content",
                call = { api -> api.getSessionMessages("tool-history", limit = 50, offset = 0) },
            ),
            Case(
                route = SessionsRoutes.messages,
                fixtureId = "sessions.messages.compacted",
                call = { api ->
                    api.getSessionMessages(
                        "long-session",
                        limit = 50,
                        offset = 0,
                        includeCompacted = true,
                        order = "latest",
                    )
                },
            ),
            Case(
                route = SessionsRoutes.messages,
                fixtureId = "sessions.messages.unauthorized",
                call = { api -> api.getSessionMessages("session-abc") },
            ),
            Case(
                route = SessionsRoutes.search,
                fixtureId = "sessions.search",
                call = { api -> api.searchSessions(q = "hello") },
            ),
            Case(
                route = SessionsRoutes.stats,
                fixtureId = "sessions.stats",
                call = { api -> api.getSessionStats() },
            ),
            Case(
                route = SessionsRoutes.mutationSnapshot,
                fixtureId = "sessions.mutation-snapshot",
                call = { api -> api.getSessionMutationSnapshot("session-abc", profile = "default") },
            ),
            Case(
                route = SessionsRoutes.latestDescendant,
                fixtureId = "sessions.latest-descendant",
                call = { api -> api.getSessionLatestDescendant("session-abc") },
            ),
            Case(
                route = SessionsRoutes.delete,
                fixtureId = "sessions.deleted-conflict",
                call = { api ->
                    api.deleteSession(
                        "session-abc",
                        SessionFence(requestId = "req-9", revision = 4, generation = 2),
                        profile = "default",
                    )
                },
            ),
            Case(
                route = CronRoutes.list,
                fixtureId = "cron.jobs.list",
                call = { api -> api.getCronJobs() },
            ),
            Case(
                route = CronRoutes.get,
                fixtureId = "cron.jobs.get",
                call = { api -> api.getCronJob("job_1") },
            ),
            Case(
                route = CronRoutes.create,
                fixtureId = "cron.jobs.create",
                call = { api ->
                    api.createCronJob(
                        CreateCronJobRequest(
                            name = "backup",
                            schedule = "0 3 * * *",
                            prompt = "Summarise yesterday.",
                        ),
                    )
                },
            ),
            Case(
                route = CronRoutes.update,
                fixtureId = "cron.jobs.update",
                call = { api ->
                    api.updateCronJob(
                        "job_1",
                        UpdateCronJobRequest(updates = mapOf("enabled" to JsonPrimitive(false))),
                    )
                },
            ),
            Case(
                route = CronRoutes.pause,
                fixtureId = "cron.jobs.pause",
                call = { api -> api.pauseCronJob("job_1") },
            ),
            Case(
                route = CronRoutes.resume,
                fixtureId = "cron.jobs.resume",
                call = { api -> api.resumeCronJob("job_1") },
            ),
            Case(
                route = CronRoutes.trigger,
                fixtureId = "cron.jobs.trigger",
                call = { api -> api.triggerCronJob("job_1") },
            ),
            Case(
                route = CronRoutes.delete,
                fixtureId = "cron.jobs.delete",
                call = { api -> api.deleteCronJob("job_1") },
            ),
            Case(
                route = FilesRoutes.list,
                fixtureId = "files.list",
                call = { api -> api.listManagedFiles("/opt/data/seed") },
            ),
            Case(
                route = FilesRoutes.read,
                fixtureId = "files.read",
                call = { api -> api.readManagedFile("/opt/data/seed/notes.md") },
            ),
            Case(
                route = FilesRoutes.download,
                fixtureId = "files.download",
                call = { api -> api.downloadManagedFile("/opt/data/seed/diagram.png") },
            ),
            Case(
                route = FilesRoutes.upload,
                fixtureId = "files.upload",
                call = { api ->
                    api.uploadManagedFile(
                        ManagedFileUpload(
                            path = "/opt/data/seed/r1-upload.txt",
                            data_url = "data:text/plain;base64,aGk=",
                        ),
                    )
                },
            ),
            Case(
                route = FilesRoutes.uploadStream,
                fixtureId = "files.upload-stream",
                call = { api ->
                    api.uploadManagedFileStream(
                        path = "seed/stream.txt",
                        overwrite = true,
                        fileName = "a.txt",
                        content = "hello-upload".encodeToByteArray(),
                    )
                },
            ),
            Case(
                route = FilesRoutes.mkdir,
                fixtureId = "files.mkdir",
                call = { api -> api.createManagedDirectory(ManagedDirectoryCreate(path = "/opt/data/seed/r1-dir")) },
            ),
            Case(
                route = FilesRoutes.delete,
                fixtureId = "files.delete",
                call = { api -> api.deleteManagedFile(ManagedFileDelete(path = "/opt/data/seed/r1-delete.txt")) },
            ),
        )

    private val typedDomains = listOf("sessions.", "cron.", "files.")

    @Test
    fun every_typed_route_and_fixture_is_covered_exactly_once() {
        val typedFixtures =
            GeneratedHttpFixtures.entries.filter {
                    entry ->
                typedDomains.any { entry.id.startsWith(it) }
            }
        assertEquals(
            typedFixtures.map { it.id }.toSet(),
            cases.map { it.fixtureId }.toSet(),
            "every typed fixture must be claimed by a typed-route case",
        )
        assertEquals(typedFixtures.size, cases.size, "duplicate fixture coverage")
        val allRoutes = SessionsRoutes.all + CronRoutes.all + FilesRoutes.all
        assertEquals(
            allRoutes.toSet(),
            cases.map { it.route }.toSet(),
            "every declared typed route must be exercised by a fixture",
        )
        assertEquals(allRoutes.size, allRoutes.toSet().size, "duplicate route declarations")
    }

    @Test
    fun each_typed_route_matches_its_fixture_request_line_and_result_keys() =
        runTest {
            for (case in cases) {
                val entry = GeneratedHttpFixtures.entries.single { it.id == case.fixtureId }
                assertEquals(entry.pathTemplate, case.route.pathTemplate, "fixture ${entry.id} path template")
                assertEquals(entry.method, case.route.verb.name, "fixture ${entry.id} verb")

                val seen = mutableListOf<String>()
                val engine =
                    MockEngine { request ->
                        val query = request.url.encodedQuery
                        val path = request.url.encodedPath + if (query.isEmpty()) "" else "?$query"
                        seen.add("${request.method.value} $path")
                        respond(
                            content = entry.body,
                            status = HttpStatusCode.fromValue(entry.status),
                            headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                        )
                    }
                val api = HermesApi(createHermesHttpClient(engine), baseUrl)
                val response = case.call(api)

                assertEquals(listOf(entry.request), seen, "fixture ${entry.id} request line drifted")
                if (entry.status in 200..299) {
                    assertTrue(response.isSuccessful, "fixture ${entry.id} expected success")
                    assertEquals(entry.status, response.code, "fixture ${entry.id} status")
                    val serializer = case.route.resultSerializer
                    if (serializer != null) {
                        assertNotNull(response.body(), "fixture ${entry.id} decoded no body")
                        assertDtoKeysMatch(entry, serializer)
                    }
                } else {
                    assertFalse(response.isSuccessful, "fixture ${entry.id} expected failure")
                    assertEquals(entry.status, response.code, "fixture ${entry.id} status")
                    assertNull(response.body(), "fixture ${entry.id} error body must not decode")
                    assertEquals(entry.body, response.errorBody(), "fixture ${entry.id} error body changed")
                }
            }
        }

    @Test
    fun generatedContractContainsPluginHostSurface() {
        val templates = GeneratedHttpRouteDescriptors.all.map { it.pathTemplate }.toSet()

        assertTrue("/api/dashboard/plugins/hub" in templates)
        assertTrue("/api/dashboard/plugins/catalog" in templates)
        assertTrue("/api/webapp/socket-ticket" in templates)
        assertTrue(
            templates.any { it.startsWith("/api/plugins/") },
            "the generated contract must keep a plugin REST API prefix for plugin pages",
        )
    }

    @Suppress("UNCHECKED_CAST")
    private fun assertDtoKeysMatch(
        entry: GeneratedHttpFixtures.Entry,
        serializer: KSerializer<*>,
    ) {
        val typedSerializer = serializer as KSerializer<Any>
        val decoded: Any = HermesJson.instance.decodeFromString(typedSerializer, entry.body)
        val encoded = reencodingJson.encodeToJsonElement(typedSerializer, decoded)
        val wire = HermesJson.instance.parseToJsonElement(entry.body)
        when (entry.shape) {
            "object" -> {
                val wireObject =
                    wire as? JsonObject ?: error("fixture ${entry.id}: shape object, body is not an object")
                val dtoObject = encoded as? JsonObject ?: error("fixture ${entry.id}: DTO did not encode an object")
                assertKeysMatch(entry.id, wireObject, dtoObject)
            }
            "list" -> {
                val wireList = wire as? JsonArray ?: error("fixture ${entry.id}: shape list, body is not an array")
                val dtoList = encoded as? JsonArray ?: error("fixture ${entry.id}: DTO did not encode an array")
                assertEquals(wireList.size, dtoList.size, "fixture ${entry.id} element count")
                wireList.zip(dtoList).forEachIndexed { index, (wireElement, dtoElement) ->
                    val wireObject =
                        wireElement as? JsonObject ?: error("fixture ${entry.id}[$index]: element is not an object")
                    val dtoObject =
                        dtoElement as? JsonObject
                            ?: error("fixture ${entry.id}[$index]: DTO element is not an object")
                    assertKeysMatch("${entry.id}[$index]", wireObject, dtoObject)
                }
            }
            "map" -> {
                val wireMap = wire as? JsonObject ?: error("fixture ${entry.id}: shape map, body is not an object")
                val dtoMap = encoded as? JsonObject ?: error("fixture ${entry.id}: DTO did not encode an object")
                assertEquals(wireMap.keys, dtoMap.keys, "fixture ${entry.id} map keys")
                wireMap.keys.forEach { key ->
                    val wireObject =
                        wireMap.getValue(key) as? JsonObject
                            ?: error("fixture ${entry.id}.$key: map value is not an object")
                    val dtoObject =
                        dtoMap.getValue(key) as? JsonObject
                            ?: error("fixture ${entry.id}.$key: DTO value is not an object")
                    assertKeysMatch("${entry.id}.$key", wireObject, dtoObject)
                }
            }
            else -> Unit
        }
    }

    private fun assertKeysMatch(
        id: String,
        wire: JsonObject,
        dto: JsonObject,
    ) {
        val unknown = wire.keys - dto.keys
        assertTrue(
            unknown.isEmpty(),
            "fixture $id has keys the DTO ignores: $unknown; model them or record an allowlist",
        )
    }
}
