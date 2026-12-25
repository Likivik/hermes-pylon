package com.m57.hermescontrol.data

import com.m57.hermescontrol.data.remote.CronRoutes
import com.m57.hermescontrol.data.remote.FilesRoutes
import com.m57.hermescontrol.data.remote.SessionsRoutes
import com.m57.hermescontrol.data.remote.generated.GeneratedHttpRouteDescriptors
import com.m57.hermescontrol.data.ws.rpc.WsContracts
import com.m57.hermescontrol.data.ws.rpc.generated.GeneratedWsContracts
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Completeness gate for the generated wire layer: manual overrides plus generated endpoints must
 * cover every normalized Hermes request method and HTTP operation exactly once.
 */
class GeneratedWireCoverageTest {
    private fun repoRoot(): File {
        var dir = File(System.getProperty("user.dir")).absoluteFile
        while (!File(dir, "settings.gradle.kts").exists()) {
            dir = dir.parentFile ?: error("cannot find repository root from ${System.getProperty("user.dir")}")
        }
        return dir
    }

    @Test
    fun every_ws_request_method_has_exactly_one_typed_endpoint() {
        val surface =
            Json.parseToJsonElement(
                File(repoRoot(), "tools/contracts/surface.ws.json").readText(),
            ).jsonObject
        val methods =
            surface.getValue("methods").jsonArray.map {
                it.jsonObject.getValue("name").jsonPrimitive.content
            }.toSet()
        val manual = WsContracts.all.map { it.method }
        val generated = GeneratedWsContracts.all.map { it.method }

        assertEquals(272, methods.size)
        assertEquals(generated.size, generated.toSet().size, "duplicate generated WS endpoint")
        assertEquals(methods, generated.toSet(), "generated WS contracts must cover the full surface")
        val manualMethods = manual.toSet()
        assertEquals(manualMethods.size, manual.size, "duplicate domain WS adapter")
        assertTrue(
            (manualMethods - setOf("clarify.respond")).all { it in generated.toSet() },
            "domain WS adapters must wrap generated wire contracts",
        )
        assertTrue(GeneratedWsContracts.all.isNotEmpty(), "generated WS contracts are empty")
    }

    @Test
    fun every_http_operation_has_exactly_one_typed_route() {
        val surface =
            Json.parseToJsonElement(
                File(repoRoot(), "tools/contracts/surface.http.json").readText(),
            ).jsonObject
        val routeIds =
            surface.getValue("operations").jsonArray.map {
                it.jsonObject.getValue("routeId").jsonPrimitive.content
            }.toSet()
        val manual =
            (SessionsRoutes.all + CronRoutes.all + FilesRoutes.all).map {
                "${it.verb.name} ${it.pathTemplate}"
            }
        val generated = GeneratedHttpRouteDescriptors.all.map { "${it.verb.name} ${it.pathTemplate}" }

        assertEquals(442, routeIds.size)
        assertEquals(manual.size + generated.size, (manual + generated).toSet().size, "duplicate HTTP route")
        assertEquals(routeIds, (manual + generated).toSet(), "HTTP coverage gap")
        assertTrue(generated.isNotEmpty(), "generated HTTP routes are empty")
        assertTrue(
            GeneratedHttpRouteDescriptors.all.all { it.resultSerializer != null },
            "generated HTTP route without a result serializer",
        )
    }
}
