package dev.babananick.birch.compose

import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class PlatformHandlePainterWebTest {

    private val svgBytes = """
        <svg xmlns="http://www.w3.org/2000/svg" width="3" height="2">
            <rect width="3" height="2" fill="red"/>
        </svg>
    """.trimIndent().encodeToByteArray()

    @Test
    fun browserRasterizesSvgAtIntrinsicSize() = runTest {
        val png = decodeSvgBytesToPng(svgBytes)
        // PNG signature and IHDR width/height in network byte order.
        assertContentEquals(byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10), png.copyOfRange(0, 8))
        assertContentEquals(byteArrayOf(0, 0, 0, 3, 0, 0, 0, 2), png.copyOfRange(16, 24))
    }

    @Test
    fun svgDecoderCancellationIsRethrownInsteadOfSwallowed() = runTest {
        val cancellation = CancellationException("view disposed")
        val thrown = assertFailsWith<CancellationException> {
            decodeFetchedImageBitmap(svgBytes) { throw cancellation }
        }
        assertEquals(cancellation.message, thrown.message)
    }

    @Test
    fun malformedSvgDecodeFailureReturnsNull() = runTest {
        assertNull(decodeFetchedImageBitmap(svgBytes) { throw IllegalStateException("browser canvas unavailable") })
        // Decoder "succeeded" with bytes Skia cannot decode as an image.
        assertNull(decodeFetchedImageBitmap(svgBytes) { byteArrayOf(1, 2, 3, 4) })
    }

    @Test
    fun malformedNonSvgBytesReturnNull() = runTest {
        assertNull(decodeFetchedImageBitmap(byteArrayOf(1, 2, 3, 4)))
        assertNull(decodeFetchedImageBitmap(ByteArray(0)))
    }
}
