package com.m57.hermescontrol.data.remote

import io.ktor.http.encodeURLPathPart

/**
 * Validated paths for plugin-owned REST endpoints.
 *
 * Plugin code runs inside the app's gateway origin; it must never be able to name a
 * different host, escape the plugin namespace, or smuggle an encoded separator into
 * the request line. Segments are encoded only after this check so `%2f` cannot arrive
 * as a path split.
 */
internal object PluginApiPath {
    private val pluginIdPattern = Regex("^[A-Za-z0-9][A-Za-z0-9_.-]{0,127}$")
    private val forbiddenSegmentChars = setOf('/', '\\', '?', '#', '%', ':')

    fun requirePluginId(pluginId: String): String {
        require(pluginId.isNotEmpty() && ".." !in pluginId && pluginIdPattern.matches(pluginId)) {
            "Invalid plugin id"
        }
        return pluginId
    }

    fun apiPath(
        pluginId: String,
        vararg segments: String,
    ): String {
        val id = requirePluginId(pluginId)
        val encodedSegments =
            segments.map { segment ->
                require(
                    segment.isNotBlank() &&
                        segment != "." &&
                        ".." !in segment &&
                        segment.none { it in forbiddenSegmentChars } &&
                        segment.none { it.code < 0x20 },
                ) {
                    "Invalid plugin path segment"
                }
                segment.encodeURLPathPart()
            }
        return if (encodedSegments.isEmpty()) {
            "api/plugins/$id"
        } else {
            val tail = encodedSegments.joinToString("/")
            "api/plugins/$id/$tail"
        }
    }
}
