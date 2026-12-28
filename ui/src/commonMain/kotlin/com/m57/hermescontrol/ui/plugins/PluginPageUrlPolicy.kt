package com.m57.hermescontrol.ui.plugins

import com.m57.hermescontrol.data.remote.CleartextPolicy
import com.m57.hermescontrol.data.remote.ServerEndpoint
import io.ktor.http.Url

/**
 * URL rules for the hosted plugin page.
 *
 * A plugin page may only load from the configured gateway origin. Manifest routes are paths,
 * never absolute URLs; external links leave the host instead of loading inside it. Remote
 * plain HTTP is refused unless the gateway itself is loopback development HTTP.
 */
object PluginPageUrlPolicy {
    fun resolveGatewayPage(
        gatewayBaseUrl: String,
        route: String,
    ): String? {
        val base = parseBase(gatewayBaseUrl) ?: return null
        val normalized = normalizeRoute(route) ?: return null
        if (normalized.contains("%2e", ignoreCase = true) ||
            normalized.contains("%2f", ignoreCase = true) ||
            normalized.contains("%5c", ignoreCase = true) ||
            normalized.contains("%00", ignoreCase = true)
        ) {
            return null
        }
        val pathOnly = normalized.substringBefore('?').substringBefore('#')
        val segments = pathOnly.split('/')
        if (segments.any { it == ".." || it == "." || it.contains('\\') }) return null
        val resolved = base.resolve(normalized)
        val target = parseUrl(resolved.toString()) ?: return null
        if (!sameOrigin(base, target) || !secureOrigin(target)) return null
        return resolved.toString()
    }

    fun isAllowedNavigation(
        gatewayBaseUrl: String,
        targetUrl: String,
    ): Boolean {
        val base = parseBase(gatewayBaseUrl) ?: return false
        val target = parseUrl(targetUrl) ?: return false
        return sameOrigin(base, target) && secureOrigin(target)
    }

    fun isExternalHttpUrl(url: String): Boolean {
        val trimmed = url.trim()
        return trimmed.startsWith("https://", ignoreCase = true) ||
            trimmed.startsWith("http://", ignoreCase = true)
    }

    private fun parseBase(gatewayBaseUrl: String): com.m57.hermescontrol.data.remote.ServerBaseUrl? =
        try {
            ServerEndpoint.parse(gatewayBaseUrl, CleartextPolicy.ALLOW_WITH_WARNING).baseUrl
        } catch (_: IllegalArgumentException) {
            null
        }

    private fun parseUrl(raw: String): Url? =
        try {
            Url(raw)
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: IllegalStateException) {
            null
        }

    private fun normalizeRoute(route: String): String? {
        val trimmed = route.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.any { it.isWhitespace() || it.isISOControl() }) return null
        if (trimmed.contains("://") || trimmed.contains('\\')) return null
        val lower = trimmed.lowercase()
        if (lower.startsWith("javascript:") ||
            lower.startsWith("file:") ||
            lower.startsWith("content:") ||
            lower.startsWith("data:") ||
            lower.startsWith("blob:")
        ) {
            return null
        }
        if (trimmed.startsWith("//")) return null
        return if (trimmed.startsWith('/')) trimmed else "/$trimmed"
    }

    private fun sameOrigin(
        base: com.m57.hermescontrol.data.remote.ServerBaseUrl,
        target: Url,
    ): Boolean =
        target.protocol.name == base.protocol.name &&
            target.host.equals(base.host, ignoreCase = true) &&
            target.port == base.port

    private fun secureOrigin(url: Url): Boolean {
        if (url.protocol.name == "https") return true
        if (url.protocol.name != "http") return false
        val host = url.host.lowercase()
        return host == "localhost" || host == "::1" || host.startsWith("127.")
    }
}
