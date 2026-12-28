package com.m57.hermescontrol.data.remote

import com.m57.hermescontrol.data.model.AgentPluginInstallBody
import com.m57.hermescontrol.data.model.PluginCapabilityConsent
import com.m57.hermescontrol.data.model.PluginInfo
import com.m57.hermescontrol.data.model.PluginManifestData
import com.m57.hermescontrol.data.model.PluginTabInfo
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PluginManagementTest {
    private val baseUrl = ServerEndpoint.parse("https://gw.example/").baseUrl

    private fun api(engine: MockEngine) = HermesApi(createHermesHttpClient(engine), baseUrl)

    private fun jsonResponder(
        body: String,
        status: HttpStatusCode = HttpStatusCode.OK,
        onRequest: (path: String, method: String, body: String?) -> Unit = { _, _, _ -> },
    ) = MockEngine { request ->
        val text = (request.body as? TextContent)?.text
        onRequest(request.url.encodedPath, request.method.value, text)
        respond(
            body,
            status,
            headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
        )
    }

    @Test
    fun installPluginResultSendsCapabilityConsentAndDecodesScanBlock() =
        runTest {
            var bodySent: String? = null
            val engine =
                jsonResponder(
                    """{"ok":false,"scan_blocked":true,"scan_verdict":"dangerous",""" +
                        """"scan_findings":[{"severity":"critical","category":"exec","file":"run.py","line":7,""" +
                        """"description":"shell call"}],"plugin_name":"bad"}""",
                ) { _, _, body -> bodySent = body }

            val response =
                api(engine).installPluginResult(
                    AgentPluginInstallBody(
                        identifier = "owner/bad",
                        catalogName = "bad",
                        inspectedSha = "abc123",
                        capabilityConsent = PluginCapabilityConsent(hash = "cap-hash", sha = "abc123"),
                    ),
                )

            val json = HermesJson.instance.parseToJsonElement(bodySent!!).jsonObject
            assertEquals("owner/bad", json["identifier"]?.jsonPrimitive?.content)
            assertEquals("bad", json["catalog_name"]?.jsonPrimitive?.content)
            assertEquals("abc123", json["inspected_sha"]?.jsonPrimitive?.content)
            assertEquals("cap-hash", json["capability_consent"]?.jsonObject?.get("hash")?.jsonPrimitive?.content)
            val result = response.body()!!
            assertTrue(result.scanBlocked)
            assertEquals("dangerous", result.scanVerdict)
            assertEquals("shell call", result.scanFindings.single().description)
        }

    @Test
    fun updatePluginResultDecodesConsentRequirementWithoutApplying() =
        runTest {
            var path: String? = null
            var method: String? = null
            var bodySent: String? = null
            val engine =
                jsonResponder(
                    """{"ok":false,"consent_required":true,"sha":"new-sha",""" +
                        """"delta_lines":["adds tool: shell"]}""",
                ) { p, m, b ->
                    path = p
                    method = m
                    bodySent = b
                }

            val response = api(engine).updatePluginResult("hermes-warden", acceptCapabilities = true, force = true)

            assertEquals("/api/dashboard/agent-plugins/hermes-warden/update", path)
            assertEquals("POST", method)
            val json = HermesJson.instance.parseToJsonElement(bodySent!!).jsonObject
            assertEquals("true", json["accept_capabilities"]?.jsonPrimitive?.content)
            assertEquals("true", json["force"]?.jsonPrimitive?.content)
            val result = response.body()!!
            assertTrue(result.consentRequired)
            assertEquals("new-sha", result.sha)
            assertEquals(listOf("adds tool: shell"), result.deltaLines)
            assertFalse(result.ok)
        }

    @Test
    fun catalogAndAutoUpdateDecodeV111Shapes() =
        runTest {
            var path: String? = null
            val engine =
                jsonResponder(
                    """{"entries":[{"name":"hermes-warden","description":"approvals","installed":true,""" +
                        """"update_available":true,"capabilities":{"provides_tools":["warden_pending"],""" +
                        """"requires_env":["WARDEN_URL"]}}],"removed":[],"generated_at":"2026-12-24"}""",
                ) { p, _, _ -> path = p }

            val response = api(engine).getPluginCatalog()

            assertEquals("/api/dashboard/plugins/catalog", path)
            val entry = response.body()!!.entries.single()
            assertEquals("hermes-warden", entry.name)
            assertTrue(entry.updateAvailable)
            assertEquals(listOf("warden_pending"), entry.capabilities.providesTools)
            assertEquals(listOf("WARDEN_URL"), entry.capabilities.requiresEnv)
        }

    @Test
    fun autoUpdateStateRoundTripsEnabledFlag() =
        runTest {
            var bodySent: String? = null
            val engine =
                jsonResponder("""{"auto_apply":true,"check_hours":6.0}""") { _, _, body -> bodySent = body }

            val response = api(engine).setPluginAutoUpdate(true)

            val json = HermesJson.instance.parseToJsonElement(bodySent!!).jsonObject
            assertEquals("true", json["enabled"]?.jsonPrimitive?.content)
            assertTrue(response.body()!!.autoApply)
            assertEquals(6.0, response.body()!!.checkHours)
        }

    @Test
    fun pluginPagesUseOverrideRouteAndIncludeHiddenTab() {
        val manifest =
            PluginManifestData(
                name = "hermes-warden",
                label = "Warden",
                icon = "shield",
                entry = "pages/main.js",
                tab = PluginTabInfo(hidden = true, override = "approvals"),
            )
        val plugin =
            PluginInfo(
                name = "hermes-warden",
                runtimeStatus = "enabled",
                hasDashboardManifest = true,
                dashboardManifest = manifest,
            )

        val page = plugin.pluginPages.single()

        assertEquals("hermes-warden", page.pluginId)
        assertEquals("Warden", page.title)
        assertEquals("approvals", page.route)
        assertEquals("pages/main.js", page.entry)
        assertTrue(page.hidden)
    }
}
