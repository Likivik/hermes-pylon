package com.m57.hermescontrol.data.security

/**
 * Browser secure randomness backed by Web Crypto (`crypto.getRandomValues`).
 *
 * Web Crypto is only exposed in a secure context: HTTPS, or plain HTTP on
 * localhost/127.0.0.1. On an insecure origin `globalThis.crypto` is absent or
 * lacks `getRandomValues`, so this fails loudly instead of degrading to
 * `kotlin.random.Random`.
 *
 * Bytes cross the JS boundary as a hex string (Kotlin/Wasm JS interop does not
 * accept `ByteArray` parameters). Requests larger than Web Crypto's 65536-byte
 * limit are filled in chunks. JS exceptions propagate to the caller.
 */
actual fun secureRandomBytes(size: Int): ByteArray {
    require(size >= 0) { "secureRandomBytes size must be non-negative, was $size" }
    if (size == 0) return ByteArray(0)
    val hex = jsRandomHex(size)
    if (hex.length.toLong() != size.toLong() * 2) {
        throw IllegalStateException("Web Crypto returned ${hex.length} hex characters for $size bytes")
    }
    return ByteArray(size) { index ->
        val high = hex[index * 2].digitToIntOrNull(16)
        val low = hex[index * 2 + 1].digitToIntOrNull(16)
        if (high == null || low == null) {
            throw IllegalStateException("Web Crypto returned a non-hex character")
        }
        ((high shl 4) or low).toByte()
    }
}

@JsFun(
    """(size) => {
        const crypto = globalThis.crypto;
        if (!crypto || typeof crypto.getRandomValues !== 'function') {
            throw new Error('Web Crypto getRandomValues is unavailable: secure randomness requires a secure context (HTTPS or localhost)');
        }
        const bytes = new Uint8Array(size);
        const maxChunk = 65536;
        for (let offset = 0; offset < bytes.length; offset += maxChunk) {
            crypto.getRandomValues(bytes.subarray(offset, Math.min(offset + maxChunk, bytes.length)));
        }
        const hex = new Array(bytes.length);
        for (let i = 0; i < bytes.length; i++) {
            hex[i] = bytes[i].toString(16).padStart(2, '0');
        }
        return hex.join('');
    }""",
)
private external fun jsRandomHex(size: Int): String
