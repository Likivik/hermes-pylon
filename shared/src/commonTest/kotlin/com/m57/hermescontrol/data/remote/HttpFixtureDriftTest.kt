package com.m57.hermescontrol.data.remote

import com.m57.hermescontrol.data.model.CreateCronJobRequest
import com.m57.hermescontrol.data.model.ManagedDirectoryCreate
import com.m57.hermescontrol.data.model.ManagedFileDelete
import com.m57.hermescontrol.data.model.ManagedFileUpload
import com.m57.hermescontrol.data.model.ModelInfoResponse
import com.m57.hermescontrol.data.model.ModelOptionsResponse
import com.m57.hermescontrol.data.model.ProfilesResponse
import com.m57.hermescontrol.data.model.SessionFence
import com.m57.hermescontrol.data.model.StatusResponse
import com.m57.hermescontrol.data.model.UpdateCronJobRequest
import com.m57.hermescontrol.data.remote.generated.CreateCronJobApiCronJobsPostResponse
import com.m57.hermescontrol.data.remote.generated.CreateManagedDirectoryApiFilesMkdirPostResponse
import com.m57.hermescontrol.data.remote.generated.DeleteManagedFileApiFilesDeleteResponse
import com.m57.hermescontrol.data.remote.generated.GetActiveProfileEndpointApiProfilesActiveGetResponse
import com.m57.hermescontrol.data.remote.generated.GetCronJobApiCronJobsJobIdGetResponse
import com.m57.hermescontrol.data.remote.generated.GetHealthApiHealthGetResponse
import com.m57.hermescontrol.data.remote.generated.GetSessionDetailApiSessionsSessionIdGetResponse
import com.m57.hermescontrol.data.remote.generated.GetSessionLatestDescendantApiSessionsSessionIdLatestDescendantGetResponse
import com.m57.hermescontrol.data.remote.generated.GetSessionMessagesApiSessionsSessionIdMessagesGetResponse
import com.m57.hermescontrol.data.remote.generated.GetSessionMutationSnapshotApiSessionsSessionIdMutationSnapshotGetResponse
import com.m57.hermescontrol.data.remote.generated.GetSessionStatsApiSessionsStatsGetResponse
import com.m57.hermescontrol.data.remote.generated.GetSessionsApiSessionsGetResponse
import com.m57.hermescontrol.data.remote.generated.ListCronJobsApiCronJobsGetResponseItem
import com.m57.hermescontrol.data.remote.generated.ListManagedFilesApiFilesGetResponse
import com.m57.hermescontrol.data.remote.generated.ReadManagedFileApiFilesReadGetResponse
import com.m57.hermescontrol.data.remote.generated.SearchSessionsApiSessionsSearchGetResponse
import com.m57.hermescontrol.data.remote.generated.UpdateCronJobApiCronJobsJobIdPutResponse
import com.m57.hermescontrol.data.remote.generated.UploadManagedFileApiFilesUploadPostResponse
import com.m57.hermescontrol.data.remote.generated.UploadManagedFileStreamApiFilesUploadStreamPostResponse
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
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
 * Drift gate for the checked-in HTTP fixtures ([GeneratedHttpFixtures]).
 *
 * Every fixture id must have a spec here, decode through its DTO, expose no wire keys the DTO does
 * not model (except the review-visible `allowExtra` set), and round-trip through [HermesApi] over a
 * MockEngine that answers with the recorded status/body and asserts the exact request line.
 *
 * The spec table is the H0 stand-in for walking `HttpRoute` descriptors; when typed HTTP routes land,
 * their declared serializers and paths replace the `serializer`/`call` pair without touching the
 * fixture files or the generated snapshot.
 */
class HttpFixtureDriftTest {
    private val baseUrl = ServerEndpoint.parse("https://gw.example/").baseUrl

    private class Spec(
        val serializer: KSerializer<*>? = null,
        val allowExtra: Set<String> = emptySet(),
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

    private val specs: Map<String, Spec> =
        mapOf(
            "health" to
                Spec(
                    serializer = GetHealthApiHealthGetResponse.serializer(),
                    allowExtra = setOf("displayVersion"),
                    call = { api -> api.getHealth() },
                ),
            "status.get" to
                Spec(
                    serializer = StatusResponse.serializer(),
                    call = { api -> api.getStatus() },
                ),
            "auth.password-login.ok" to
                Spec(call = { api -> api.loginWithPassword("""{"password":"hunter2"}""") }),
            "auth.password-login.invalid" to
                Spec(call = { api -> api.loginWithPassword("""{"password":"nope"}""") }),
            "sessions.list" to
                Spec(
                    serializer = GetSessionsApiSessionsGetResponse.serializer(),
                    call = { api -> api.getSessions() },
                ),
            "sessions.get" to
                Spec(
                    serializer = GetSessionDetailApiSessionsSessionIdGetResponse.serializer(),
                    call = { api -> api.getSession("session-abc") },
                ),
            "sessions.messages" to
                Spec(
                    serializer = GetSessionMessagesApiSessionsSessionIdMessagesGetResponse.serializer(),
                    call = { api -> api.getSessionMessages("2026/abc", limit = 50, offset = 0) },
                ),
            "sessions.messages.tool-content" to
                Spec(
                    serializer = GetSessionMessagesApiSessionsSessionIdMessagesGetResponse.serializer(),
                    call = { api -> api.getSessionMessages("tool-history", limit = 50, offset = 0) },
                ),
            "sessions.messages.compacted" to
                Spec(
                    serializer = GetSessionMessagesApiSessionsSessionIdMessagesGetResponse.serializer(),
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
            "sessions.mutation-snapshot" to
                Spec(
                    serializer = GetSessionMutationSnapshotApiSessionsSessionIdMutationSnapshotGetResponse.serializer(),
                    call = { api -> api.getSessionMutationSnapshot("session-abc", profile = "default") },
                ),
            "sessions.search" to
                Spec(
                    serializer = SearchSessionsApiSessionsSearchGetResponse.serializer(),
                    call = { api -> api.searchSessions(q = "hello") },
                ),
            "sessions.stats" to
                Spec(
                    serializer = GetSessionStatsApiSessionsStatsGetResponse.serializer(),
                    call = { api -> api.getSessionStats() },
                ),
            "sessions.latest-descendant" to
                Spec(
                    serializer = GetSessionLatestDescendantApiSessionsSessionIdLatestDescendantGetResponse.serializer(),
                    call = { api -> api.getSessionLatestDescendant("session-abc") },
                ),
            "profiles.list" to
                Spec(
                    serializer = ProfilesResponse.serializer(),
                    call = { api -> api.getProfiles() },
                ),
            "profiles.active" to
                Spec(
                    serializer = GetActiveProfileEndpointApiProfilesActiveGetResponse.serializer(),
                    call = { api -> api.getActiveProfile() },
                ),
            "model.info" to
                Spec(
                    serializer = ModelInfoResponse.serializer(),
                    allowExtra = setOf("capabilities"),
                    call = { api -> api.getModelInfo() },
                ),
            "model.options" to
                Spec(
                    serializer = ModelOptionsResponse.serializer(),
                    call = { api -> api.getModelOptions(refresh = false, includeUnconfigured = true) },
                ),
            "sessions.deleted-conflict" to
                Spec(
                    call = { api ->
                        api.deleteSession(
                            "session-abc",
                            SessionFence(requestId = "req-9", revision = 4, generation = 2),
                            profile = "default",
                        )
                    },
                ),
            "sessions.messages.unauthorized" to
                Spec(call = { api -> api.getSessionMessages("session-abc") }),
            "cron.jobs.list" to
                Spec(
                    serializer = ListSerializer(ListCronJobsApiCronJobsGetResponseItem.serializer()),
                    call = { api -> api.getCronJobs() },
                ),
            "cron.jobs.get" to
                Spec(
                    serializer = GetCronJobApiCronJobsJobIdGetResponse.serializer(),
                    call = { api -> api.getCronJob("job_1") },
                ),
            "cron.jobs.create" to
                Spec(
                    serializer = CreateCronJobApiCronJobsPostResponse.serializer(),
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
            "cron.jobs.update" to
                Spec(
                    serializer = UpdateCronJobApiCronJobsJobIdPutResponse.serializer(),
                    call = { api ->
                        api.updateCronJob(
                            "job_1",
                            UpdateCronJobRequest(updates = mapOf("enabled" to JsonPrimitive(false))),
                        )
                    },
                ),
            "cron.jobs.pause" to
                Spec(call = { api -> api.pauseCronJob("job_1") }),
            "cron.jobs.resume" to
                Spec(call = { api -> api.resumeCronJob("job_1") }),
            "cron.jobs.trigger" to
                Spec(call = { api -> api.triggerCronJob("job_1") }),
            "cron.jobs.delete" to
                Spec(call = { api -> api.deleteCronJob("job_1") }),
            "files.list" to
                Spec(
                    serializer = ListManagedFilesApiFilesGetResponse.serializer(),
                    call = { api -> api.listManagedFiles("/opt/data/seed") },
                ),
            "files.read" to
                Spec(
                    serializer = ReadManagedFileApiFilesReadGetResponse.serializer(),
                    call = { api -> api.readManagedFile("/opt/data/seed/notes.md") },
                ),
            "files.download" to
                Spec(call = { api -> api.downloadManagedFile("/opt/data/seed/diagram.png") }),
            "files.upload" to
                Spec(
                    serializer = UploadManagedFileApiFilesUploadPostResponse.serializer(),
                    call = { api ->
                        api.uploadManagedFile(
                            ManagedFileUpload(
                                path = "/opt/data/seed/r1-upload.txt",
                                data_url = "data:text/plain;base64,aGk=",
                            ),
                        )
                    },
                ),
            "files.upload-stream" to
                Spec(
                    serializer = UploadManagedFileStreamApiFilesUploadStreamPostResponse.serializer(),
                    call = { api ->
                        api.uploadManagedFileStream(
                            path = "seed/stream.txt",
                            overwrite = true,
                            fileName = "a.txt",
                            content = "hello-upload".encodeToByteArray(),
                        )
                    },
                ),
            "files.mkdir" to
                Spec(
                    serializer = CreateManagedDirectoryApiFilesMkdirPostResponse.serializer(),
                    call = {
                            api ->
                        api.createManagedDirectory(ManagedDirectoryCreate(path = "/opt/data/seed/r1-dir"))
                    },
                ),
            "files.delete" to
                Spec(
                    serializer = DeleteManagedFileApiFilesDeleteResponse.serializer(),
                    call = { api -> api.deleteManagedFile(ManagedFileDelete(path = "/opt/data/seed/r1-delete.txt")) },
                ),
        )

    @Test
    fun every_generated_fixture_has_a_spec_and_vice_versa() {
        val fixtureIds = GeneratedHttpFixtures.entries.map { it.id }
        assertEquals(
            fixtureIds.toSet(),
            specs.keys,
            "fixture/spec mismatch: fixtures=$fixtureIds, specs=${specs.keys}",
        )
        assertEquals(fixtureIds.size, specs.size, "duplicate fixture ids or specs")
    }

    @Test
    fun generated_snapshot_gateway_version_is_stamped() {
        assertTrue(GeneratedHttpFixtures.GATEWAY_VERSION.isNotBlank())
        GeneratedHttpFixtures.entries.forEach { entry ->
            assertTrue(entry.gatewayVersion.isNotBlank(), "fixture ${entry.id} has blank gatewayVersion")
        }
    }

    @Test
    fun each_fixture_decodes_and_its_keys_match_the_dto() {
        GeneratedHttpFixtures.entries.forEach { entry ->
            val spec = specs[entry.id] ?: return@forEach
            if (entry.status !in 200..299) return@forEach
            val serializer = spec.serializer ?: return@forEach
            assertDtoKeysMatch(entry, spec, serializer)
        }
    }

    @Test
    fun each_fixture_round_trips_through_hermes_api_with_the_recorded_route() =
        runTest {
            GeneratedHttpFixtures.entries.forEach { entry ->
                val spec = specs[entry.id] ?: error("no spec for fixture ${entry.id}")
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
                val response = spec.call(api)

                assertEquals(listOf(entry.request), seen, "fixture ${entry.id} request line drifted")
                if (entry.status in 200..299) {
                    assertTrue(response.isSuccessful, "fixture ${entry.id} expected success")
                    assertEquals(entry.status, response.code, "fixture ${entry.id} status")
                    if (spec.serializer != null) {
                        assertNotNull(response.body(), "fixture ${entry.id} decoded no body")
                    }
                } else {
                    assertFalse(response.isSuccessful, "fixture ${entry.id} expected failure")
                    assertEquals(entry.status, response.code, "fixture ${entry.id} status")
                    assertNull(response.body(), "fixture ${entry.id} error body must not decode")
                    assertEquals(entry.body, response.errorBody(), "fixture ${entry.id} error body changed")
                }
            }
        }

    @Suppress("UNCHECKED_CAST")
    private fun assertDtoKeysMatch(
        entry: GeneratedHttpFixtures.Entry,
        spec: Spec,
        serializer: KSerializer<*>,
    ) {
        val typedSerializer = serializer as KSerializer<Any>
        val decoded: Any = HermesJson.instance.decodeFromString(typedSerializer, entry.body)
        val encoded = reencodingJson.encodeToJsonElement(typedSerializer, decoded)
        val wire = HermesJson.instance.parseToJsonElement(entry.body)
        when (entry.shape) {
            "object" -> {
                val wireObject =
                    wire as? JsonObject ?: error(
                        "fixture ${entry.id}: shape object, body is not an object",
                    )
                val dtoObject = encoded as? JsonObject ?: error("fixture ${entry.id}: DTO did not encode an object")
                assertKeysMatch(entry.id, wireObject, dtoObject, spec.allowExtra)
            }
            "list" -> {
                val wireList = wire as? JsonArray ?: error("fixture ${entry.id}: shape list, body is not an array")
                val dtoList = encoded as? JsonArray ?: error("fixture ${entry.id}: DTO did not encode an array")
                assertEquals(wireList.size, dtoList.size, "fixture ${entry.id} element count")
                wireList.zip(dtoList).forEachIndexed { index, (wireElement, dtoElement) ->
                    val wireObject =
                        wireElement as? JsonObject ?: error("fixture ${entry.id}[$index]: element is not an object")
                    val dtoObject =
                        dtoElement.asObjectOrError("fixture ${entry.id}[$index]: DTO element is not an object")
                    assertKeysMatch("${entry.id}[$index]", wireObject, dtoObject, spec.allowExtra)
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
                        dtoMap.getValue(key).asObjectOrError("fixture ${entry.id}.$key: DTO value is not an object")
                    assertKeysMatch("${entry.id}.$key", wireObject, dtoObject, spec.allowExtra)
                }
            }
            else -> Unit
        }
    }

    private fun JsonElement.asObjectOrError(message: String): JsonObject = this as? JsonObject ?: error(message)

    private fun assertKeysMatch(
        id: String,
        wire: JsonObject,
        dto: JsonObject,
        allowExtra: Set<String>,
    ) {
        val unknown = wire.keys - dto.keys - allowExtra
        assertTrue(
            unknown.isEmpty(),
            "fixture $id has keys the DTO ignores: $unknown; model them or add them to allowExtra",
        )
    }
}
