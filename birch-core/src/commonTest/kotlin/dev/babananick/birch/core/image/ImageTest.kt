package dev.babananick.birch.core.image

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class ImageSourceTest {
    @Test
    fun bytesEqualsByContent() {
        val a = ImageSource.Bytes(byteArrayOf(1, 2, 3))
        val b = ImageSource.Bytes(byteArrayOf(1, 2, 3))
        val c = ImageSource.Bytes(byteArrayOf(1, 2, 4))
        assertEquals(a, b)
        assertEquals(a.hashCode(), b.hashCode())
        assertNotEquals(a, c)
    }

    @Test
    fun encodedBytesEqualsByContent() {
        assertEquals(EncodedImage.Bytes(byteArrayOf(9)), EncodedImage.Bytes(byteArrayOf(9)))
        assertNotEquals(EncodedImage.Bytes(byteArrayOf(9)), EncodedImage.Bytes(byteArrayOf(8)))
    }

    @Test
    fun remoteDefaultsNoHeaders() {
        assertEquals(ImageSource.Remote("https://x/y.png"), ImageSource.Remote("https://x/y.png", emptyMap()))
    }

    @Test
    fun platformHandleWrapsNativeReference() {
        val native = Any()
        val source = ImageSource.PlatformHandle(native)
        assertEquals(native, source.handle)
        assertEquals(ImageSource.PlatformHandle(native), ImageSource.PlatformHandle(native))
        assertNotEquals(ImageSource.PlatformHandle(Any()), source)
    }
}

class ImageResolutionTest {
    @Test
    fun localFilePassesThrough() = runTest {
        val r = ImageSource.LocalFile("/tmp/a.png").resolveEncoded(engine = null)
        assertEquals(EncodedImage.File("/tmp/a.png"), r)
    }

    @Test
    fun bytesPassThrough() = runTest {
        val data = byteArrayOf(4, 5, 6)
        val r = ImageSource.Bytes(data).resolveEncoded(engine = null)
        assertTrue(r is EncodedImage.Bytes)
        assertTrue(data.contentEquals((r as EncodedImage.Bytes).bytes))
    }

    @Test
    fun remoteUsesProvidedEngine() = runTest {
        var seenUrl: String? = null
        var seenHeaders: Map<String, String> = emptyMap()
        val engine = ImageNetworkEngine { url, headers ->
            seenUrl = url
            seenHeaders = headers
            byteArrayOf(7, 8, 9)
        }
        val r = ImageSource.Remote("https://x/y.png", mapOf("A" to "B")).resolveEncoded(engine)
        assertEquals("https://x/y.png", seenUrl)
        assertEquals(mapOf("A" to "B"), seenHeaders)
        assertTrue(r is EncodedImage.Bytes)
        assertTrue(byteArrayOf(7, 8, 9).contentEquals((r as EncodedImage.Bytes).bytes))
    }

    @Test
    fun fetchRemoteImageBytesPropagatesEngineFailure() = runTest {
        val failure = IllegalStateException("network down")
        var seenUrl: String? = null
        var seenHeaders: Map<String, String> = emptyMap()
        val engine = ImageNetworkEngine { url, headers ->
            seenUrl = url
            seenHeaders = headers
            throw failure
        }
        val error = assertFailsWith<IllegalStateException> {
            fetchRemoteImageBytes(
                ImageSource.Remote("https://x/fail.png", mapOf("Authorization" to "token")),
                engine,
            )
        }
        assertEquals(failure, error)
        assertEquals("https://x/fail.png", seenUrl)
        assertEquals(mapOf("Authorization" to "token"), seenHeaders)
    }

    @Test
    fun fetchRemoteImageBytesResolvesExplicitEngine() = runTest {
        val engine = ImageNetworkEngine { _, _ -> byteArrayOf(42) }
        val bytes = fetchRemoteImageBytes(ImageSource.Remote("https://x"), engine)
        assertEquals(1, bytes.size)
        assertEquals(42, bytes[0].toInt())
    }

    @Test
    fun contentScaleValues() {
        assertEquals(5, ContentScale.entries.size)
        assertTrue(ContentScale.Fit.ordinal == 0)
        assertFalse(ContentScale.entries.isEmpty())
    }
}
