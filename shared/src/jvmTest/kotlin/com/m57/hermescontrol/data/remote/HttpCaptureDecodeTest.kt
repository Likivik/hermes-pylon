package com.m57.hermescontrol.data.remote

import com.m57.hermescontrol.data.remote.generated.GeneratedHttpRouteDescriptors
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Decodes live HTTP captures through the typed routes Pylon declares for the same endpoints.
 *
 * Coverage is the intersection of the captured parameter-free GETs and Pylon's [HttpRoute]
 * registry; routes outside that intersection are tracked by the capture gaps file.
 */
class HttpCaptureDecodeTest {
    private val json = Json { ignoreUnknownKeys = true }

    private fun repoRoot(): File {
        var dir = File(System.getProperty("user.dir")).absoluteFile
        while (!File(dir, "settings.gradle.kts").exists()) {
            dir = dir.parentFile ?: error("cannot find repository root from ${System.getProperty("user.dir")}")
        }
        return dir
    }

    @Test
    fun captured_http_payloads_decode_through_pylon_typed_routes() {
        val typedRoutes = mutableListOf<Pair<HttpRoute<*, *>, KSerializer<Any?>>>()
        val routes =
            CronRoutes.all +
                SessionsRoutes.all +
                FilesRoutes.all +
                GeneratedHttpRouteDescriptors.all
        for (route in routes) {
            @Suppress("UNCHECKED_CAST")
            val serializer = route.resultSerializer as? KSerializer<Any?> ?: continue
            typedRoutes += route to serializer
        }
        val captureDir = File(repoRoot(), "shared/src/commonTest/fixtures/contract/http")
        val files = captureDir.listFiles { file -> file.isFile && file.extension == "json" }.orEmpty()
        assertTrue(files.isNotEmpty(), "no HTTP contract captures found in $captureDir")
        val decoded = mutableListOf<String>()
        for (file in files) {
            val envelope = json.parseToJsonElement(file.readText()).jsonObject
            val routeId = envelope["routeId"]?.jsonPrimitive?.content ?: continue
            val match =
                typedRoutes.firstOrNull { (route, _) ->
                    "${route.verb.name} ${route.pathTemplate}" == routeId
                } ?: continue
            val (_, serializer) = match
            val body = envelope["body"] ?: continue
            HermesJson.instance.decodeFromJsonElement(serializer, body)
            decoded += routeId
        }
        assertTrue(
            decoded.isNotEmpty(),
            "none of ${files.size} captures matched a Pylon typed route",
        )
        assertEquals(
            files.size,
            decoded.size,
            "captures without a typed route: ${files.size - decoded.size}",
        )
    }
}
