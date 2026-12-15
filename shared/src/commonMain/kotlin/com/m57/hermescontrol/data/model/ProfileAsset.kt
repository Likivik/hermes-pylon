package com.m57.hermescontrol.data.model

/**
 * What the gateway answers for `profiles.get_asset` when asked for a profile's `avatar`.
 *
 * The reply is `{found: true, mime, size, data}` with `data` already a `data:image/...;base64,...`
 * URL, or `{found: false}` when the profile has no uploaded photo. Anything else — a missing map,
 * a malformed URL — is treated as "no photo": an avatar is decoration, and a decode failure must
 * fall back to the generated disc, never to an error state.
 */
fun parseProfileAsset(result: Any?): String? {
    val map = result as? Map<*, *> ?: return null
    if (map["found"] != true) return null
    val data = (map["data"] as? String)?.trim().orEmpty()
    return data.takeIf { it.startsWith("data:image/") && it.contains(";base64,") }
}
