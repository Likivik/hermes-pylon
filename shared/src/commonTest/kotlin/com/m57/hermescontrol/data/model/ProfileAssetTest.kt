package com.m57.hermescontrol.data.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ProfileAssetTest {
    @Test
    fun a_found_avatar_returns_the_data_url() {
        val result =
            mapOf(
                "found" to true,
                "mime" to "image/png",
                "size" to 12,
                "data" to "data:image/png;base64,AAAA",
            )
        assertEquals("data:image/png;base64,AAAA", parseProfileAsset(result))
    }

    @Test
    fun an_absent_avatar_is_null() {
        assertNull(parseProfileAsset(mapOf("found" to false)))
    }

    @Test
    fun a_non_image_url_is_rejected() {
        val result = mapOf("found" to true, "data" to "https://example.invalid/a.png")
        assertNull(parseProfileAsset(result))
    }

    @Test
    fun a_url_without_base64_is_rejected() {
        val result = mapOf("found" to true, "data" to "data:image/png,rawbytes")
        assertNull(parseProfileAsset(result))
    }

    @Test
    fun garbage_is_null() {
        assertNull(parseProfileAsset(null))
        assertNull(parseProfileAsset("nope"))
        assertNull(parseProfileAsset(mapOf("found" to "true")))
    }
}
