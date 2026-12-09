package com.m57.hermescontrol.ui.chat

import android.content.Context
import com.m57.hermescontrol.data.remote.GatewayFile
import com.m57.hermescontrol.data.remote.GatewayFileClient
import com.m57.hermescontrol.data.remote.GatewayFileResult
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.Base64

@OptIn(ExperimentalCoroutinesApi::class)
class ImageBytesResolverTest {
    private val context = mockk<Context>(relaxed = true)
    private lateinit var cacheDir: java.io.File

    @BeforeEach
    fun setUp() {
        // resolve() runs on Dispatchers.IO; bind the main dispatcher for tests.
        Dispatchers.setMain(StandardTestDispatcher())
        cacheDir =
            java.io.File(
                System.getProperty("java.io.tmpdir"),
                "image-resolver-${System.nanoTime()}",
            ).apply { mkdirs() }
        every { context.cacheDir } returns cacheDir
    }

    @AfterEach
    fun tearDown() {
        // Both overrides are process-global; leaking them corrupts later classes
        // that share this JVM, notably FilesViewModelTest's GatewayFileClient.
        unmockkObject(GatewayFileClient)
        Dispatchers.resetMain()
        cacheDir.deleteRecursively()
    }

    @Test
    fun `extensionForMime maps known types`() {
        assertEquals("png", ImageBytesResolver.extensionForMime("image/png"))
        assertEquals("jpg", ImageBytesResolver.extensionForMime("image/jpeg"))
        assertEquals("jpg", ImageBytesResolver.extensionForMime("image/JPG"))
        assertEquals("gif", ImageBytesResolver.extensionForMime("image/gif"))
        assertEquals("webp", ImageBytesResolver.extensionForMime("image/webp"))
        assertEquals("heic", ImageBytesResolver.extensionForMime("image/heic"))
        assertEquals("svg", ImageBytesResolver.extensionForMime("image/svg+xml"))
        assertEquals("img", ImageBytesResolver.extensionForMime("image/unknown"))
    }

    @Test
    fun `data URL base64 decodes to bytes with mime and extension`() =
        runTest {
            val raw = "hello-image".toByteArray()
            val b64 = Base64.getEncoder().encodeToString(raw)
            val model = "data:image/png;base64,$b64"

            val result = ImageBytesResolver.resolve(context, model, "image/*")

            assertTrue(result is ImageBytesResolver.Result.Bytes)
            result as ImageBytesResolver.Result.Bytes
            assertArrayEquals(raw, result.bytes)
            assertEquals("image/png", result.mimeType)
            assertEquals("png", result.extension)
        }

    @Test
    fun `data URL falls back to fallbackMime when meta omitted`() =
        runTest {
            val raw = byteArrayOf(1, 2, 3, 4)
            val b64 = Base64.getEncoder().encodeToString(raw)
            val model = "data:;base64,$b64"

            val result = ImageBytesResolver.resolve(context, model, "image/webp")

            assertTrue(result is ImageBytesResolver.Result.Bytes)
            result as ImageBytesResolver.Result.Bytes
            assertEquals("image/webp", result.mimeType)
            assertEquals("webp", result.extension)
        }

    @Test
    fun `data URL rejects decoded bytes over media limit`() {
        val raw = byteArrayOf(1, 2, 3, 4)
        val b64 = Base64.getEncoder().encodeToString(raw)
        val model = "data:image/png;base64,$b64"

        val result =
            ImageBytesResolver.decodeDataUrl(
                model = model,
                fallbackMime = "image/*",
                maxBytes = 3,
            )

        assertEquals(ImageBytesResolver.Result.Error("Image is too large"), result)
    }

    @Test
    fun `data URL counts whitespace toward encoded limit`() {
        val model = "data:image/png;base64,YQ== "

        val result =
            ImageBytesResolver.decodeDataUrl(
                model = model,
                fallbackMime = "image/*",
                maxBytes = 1,
            )

        assertEquals(ImageBytesResolver.Result.Error("Image is too large"), result)
    }

    @Test
    fun `data URL rejects oversized metadata before copying payload`() {
        val model = "data:${"x".repeat(1024)},YQ=="

        val result =
            ImageBytesResolver.decodeDataUrl(
                model = model,
                fallbackMime = "image/*",
                maxBytes = 1,
            )

        assertEquals(ImageBytesResolver.Result.Error("Malformed data URL"), result)
    }

    @Test
    fun `data URL accepts decoded bytes at media limit`() {
        val raw = byteArrayOf(1, 2, 3)
        val b64 = Base64.getEncoder().encodeToString(raw)
        val model = "data:image/png;base64,$b64"

        val result =
            ImageBytesResolver.decodeDataUrl(
                model = model,
                fallbackMime = "image/*",
                maxBytes = 3,
            )

        assertTrue(result is ImageBytesResolver.Result.Bytes)
        assertArrayEquals(raw, (result as ImageBytesResolver.Result.Bytes).bytes)
    }

    @Test
    fun `malformed data URL (no comma) returns Error`() =
        runTest {
            val result = ImageBytesResolver.resolve(context, "data:image/png;base64XXXX", "image/*")
            assertTrue(result is ImageBytesResolver.Result.Error)
        }

    @Test
    fun `non-base64 data URL returns Error`() =
        runTest {
            val result = ImageBytesResolver.resolve(context, "data:image/png,notbase64", "image/*")
            assertTrue(result is ImageBytesResolver.Result.Error)
        }

    @Test
    fun `unsupported model source returns Error`() =
        runTest {
            val result = ImageBytesResolver.resolve(context, "file:///sdcard/x.png", "image/*")
            assertTrue(result is ImageBytesResolver.Result.Error)
        }

    @Test
    fun `gateway path resolves through authenticated client`() =
        runTest {
            mockkObject(GatewayFileClient)
            val bytes = "gateway-image".toByteArray()
            val cacheFile =
                java.io.File(
                    System.getProperty("java.io.tmpdir"),
                    "gateway-image-${System.nanoTime()}.png",
                ).apply { writeBytes(bytes) }
            coEvery {
                GatewayFileClient.fetch("/tmp/image.png", any())
            } returns
                GatewayFileResult.Success(
                    GatewayFile(
                        "image.png",
                        "image/png",
                        cacheFile,
                    ),
                )

            val result =
                ImageBytesResolver.resolve(
                    context = context,
                    model = "/tmp/image.png",
                    fallbackMime = "image/*",
                    gatewayPath = "/tmp/image.png",
                )

            assertTrue(result is ImageBytesResolver.Result.Bytes)
            result as ImageBytesResolver.Result.Bytes
            assertArrayEquals(bytes, result.bytes)
            assertEquals("image/png", result.mimeType)
            assertEquals("png", result.extension)
        }
}
