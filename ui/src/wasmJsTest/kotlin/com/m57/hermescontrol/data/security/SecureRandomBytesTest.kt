package com.m57.hermescontrol.data.security

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The browser uses Web Crypto for persistent surface IDs and login state. These cases pin the
 * contract callers rely on: exact length, fresh randomness on every call, and a loud rejection
 * of impossible sizes instead of a silently empty result.
 */
class SecureRandomBytesTest {
    @Test
    fun returnsRequestedLength() {
        assertEquals(8, secureRandomBytes(8).size)
        assertEquals(32, secureRandomBytes(32).size)
    }

    @Test
    fun repeatedThirtyTwoByteValuesDiffer() {
        val first = secureRandomBytes(32)
        val second = secureRandomBytes(32)

        assertFalse(first.contentEquals(second), "two 32-byte draws must not be identical")
    }

    @Test
    fun zeroLengthReturnsEmptyArray() {
        val bytes = secureRandomBytes(0)

        assertTrue(bytes.isEmpty(), "a zero-byte request should return an empty array")
    }

    @Test
    fun negativeSizeIsRejected() {
        assertFailsWith<IllegalArgumentException> { secureRandomBytes(-1) }
    }

    @Test
    fun largeRequestSpansWebCryptoChunkLimit() {
        val first = secureRandomBytes(65_537)
        val second = secureRandomBytes(65_537)

        assertEquals(65_537, first.size)
        assertFalse(first.contentEquals(second), "draws above 65536 bytes must still be random")
    }
}
