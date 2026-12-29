package dev.babananick.birch.web

import dev.babananick.birch.core.BirchNode
import dev.babananick.birch.core.BirchNodeKind
import dev.babananick.birch.core.image.ImageSource
import kotlinx.browser.document
import org.w3c.dom.HTMLImageElement
import org.w3c.dom.HTMLElement
import org.w3c.dom.events.Event
import kotlinx.browser.window
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BlobObjectUrlTest {

    private fun imageNode(embedded: Boolean = true): BirchNode {
        val factory = DomWidgetFactory(embedded = embedded)
        return factory.createNode(BirchNodeKind.Image)
    }

    @Test
    fun blankStringHandleDoesNotSetImgSrc() {
        val node = imageNode()
        node.source = ImageSource.PlatformHandle("   ")
        node.onInserted()
        val img = node.domEl as HTMLImageElement
        assertNull(img.getAttribute("src"))
        node.onRelease()
    }

    @Test
    fun blobHandleAcquiresAndReleasesObjectUrl() {
        val node = imageNode()
        val blobA = createTestBlob("A")
        assertTrue(isBlobHandle(blobA))
        node.source = ImageSource.PlatformHandle(blobA)
        node.onInserted()
        val img = node.domEl as HTMLImageElement
        val urlA = img.getAttribute("src")
        assertNotNull(urlA, "expected a blob object URL to be assigned to <img src>")
        assertTrue(urlA!!.startsWith("blob:"), "expected a blob: URL, got $urlA")

        // Swap to a different blob: old URL must be revoked and not leak into the DOM.
        val blobB = createTestBlob("B")
        node.source = ImageSource.PlatformHandle(blobB)
        node.onUpdated()
        val urlB = img.getAttribute("src")
        assertNotNull(urlB, "expected a new blob object URL to be assigned")
        assertTrue(urlB!!.startsWith("blob:"))
        assertNotEquals(urlA, urlB)

        // Disposal must tear down the remaining URL without leaking it.
        node.onRelease()
        assertNull(img.getAttribute("src"))
    }

    @Test
    fun blobObjectUrlReusedAcrossSameBlobSwap() {
        val node = imageNode()
        val blob = createTestBlob("same")
        node.source = ImageSource.PlatformHandle(blob)
        node.onInserted()
        val url1 = (node.domEl as HTMLImageElement).getAttribute("src")
        assertNotNull(url1)

        // Setting the same source again is a no-op and must not consume a new URL.
        node.onUpdated()
        assertEquals(url1, (node.domEl as HTMLImageElement).getAttribute("src"))
        node.onRelease()
    }

    @Test
    fun cssQuotedFontFamilyEscapesAndStrips() {
        assertEquals("\"plain\"", cssQuotedFontFamily("plain"))
        assertEquals("\"a\\\\b\"", cssQuotedFontFamily("a\\b"))
        assertEquals("\"a\\\"b\"", cssQuotedFontFamily("a\"b"))
        assertEquals("\"a\\A b\"", cssQuotedFontFamily("a\nb"))
        assertEquals("\"a\\D b\"", cssQuotedFontFamily("a\rb"))
        assertEquals("\"a\\C b\"", cssQuotedFontFamily("a\u000Cb"))
        assertEquals("\"ab\"", cssQuotedFontFamily("a\u0000b"))
    }

    @Test
    fun languageChangeListenerDisposalDetachesListener() {
        var updates = 0
        val cleanup = observeWindowLanguageChange {
            updates++
        }
        val event = Event("languagechange")
        window.dispatchEvent(event)
        assertEquals(1, updates)
        cleanup()
        window.dispatchEvent(Event("languagechange"))
        assertEquals(1, updates, "listener must be detached after cleanup")
    }
}
