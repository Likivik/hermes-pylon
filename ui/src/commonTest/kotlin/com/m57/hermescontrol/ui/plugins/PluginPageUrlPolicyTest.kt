package com.m57.hermescontrol.ui.plugins

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PluginPageUrlPolicyTest {
    private val base = "https://gw.example:9443/"

    @Test
    fun `manifest paths resolve on the gateway origin`() {
        assertEquals(
            "https://gw.example:9443/warden",
            PluginPageUrlPolicy.resolveGatewayPage(base, "/warden"),
        )
        assertEquals(
            "https://gw.example:9443/warden",
            PluginPageUrlPolicy.resolveGatewayPage(base, "warden"),
        )
        assertEquals(
            "https://gw.example:9443/warden/settings?tab=keys",
            PluginPageUrlPolicy.resolveGatewayPage(base, "/warden/settings?tab=keys"),
        )
    }

    @Test
    fun `absolute schemes traversal and encoded separators are rejected`() {
        assertNull(PluginPageUrlPolicy.resolveGatewayPage(base, "https://evil.example/warden"))
        assertNull(PluginPageUrlPolicy.resolveGatewayPage(base, "//evil.example/warden"))
        assertNull(PluginPageUrlPolicy.resolveGatewayPage(base, "javascript:alert(1)"))
        assertNull(PluginPageUrlPolicy.resolveGatewayPage(base, "file:///data/local/tmp/x"))
        assertNull(PluginPageUrlPolicy.resolveGatewayPage(base, "/warden/../admin"))
        assertNull(PluginPageUrlPolicy.resolveGatewayPage(base, "/warden/%2e%2e/admin"))
        assertNull(PluginPageUrlPolicy.resolveGatewayPage(base, "/warden%2fadmin"))
    }

    @Test
    fun `remote cleartext gateway pages are rejected but loopback http is allowed`() {
        assertNull(PluginPageUrlPolicy.resolveGatewayPage("http://gw.example:8080/", "/warden"))
        assertEquals(
            "http://127.0.0.1:9119/warden",
            PluginPageUrlPolicy.resolveGatewayPage("http://127.0.0.1:9119/", "/warden"),
        )
        assertEquals(
            "http://localhost:9119/warden",
            PluginPageUrlPolicy.resolveGatewayPage("http://localhost:9119/", "/warden"),
        )
    }

    @Test
    fun `navigation policy only admits the gateway origin`() {
        assertTrue(PluginPageUrlPolicy.isAllowedNavigation(base, "https://gw.example:9443/warden"))
        assertFalse(PluginPageUrlPolicy.isAllowedNavigation(base, "https://gw.example:9444/warden"))
        assertFalse(PluginPageUrlPolicy.isAllowedNavigation(base, "http://gw.example:9443/warden"))
        assertFalse(PluginPageUrlPolicy.isAllowedNavigation(base, "https://evil.example/warden"))
        assertTrue(PluginPageUrlPolicy.isExternalHttpUrl("https://example.com/docs"))
        assertFalse(PluginPageUrlPolicy.isExternalHttpUrl("javascript:alert(1)"))
    }
}
