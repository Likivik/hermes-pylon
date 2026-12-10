package com.m57.hermescontrol.testing

import com.m57.hermescontrol.data.remote.MediaResult
import com.m57.hermescontrol.data.remote.MediaStore

/**
 * A media store that answers from a script instead of the network.
 *
 * Tests set [next] to the result the gateway should appear to produce; every call is recorded in
 * [fetched] so a test can assert the path the view model actually asked for.
 */
class FakeMediaStore(
    var next: MediaResult = MediaResult.NotFound,
) : MediaStore {
    val fetched = mutableListOf<String>()

    override fun normalizePath(raw: String): String? = if (raw.startsWith("/")) raw else null

    override fun sha(value: String): String = "sha:$value"

    override suspend fun fetch(
        path: String,
        cacheDir: String,
    ): MediaResult {
        fetched += path
        return next
    }
}
