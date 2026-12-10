package dev.babananick.birch.web

import kotlinx.browser.document
import org.w3c.dom.HTMLLinkElement
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * R4 bootstrap integration: the `birch-resources` distribution stylesheet is
 * linked at document level (`<head>`), never inside a Shadow DOM root —
 * browsers ignore `@font-face` inside shadow roots.
 */
class ResourceStylesTest {

    @AfterTest
    fun cleanup() {
        document.getElementById("birch-resources-styles")?.remove()
        document.getElementById("birch-shadow-host")?.remove()
    }

    @Test
    fun linksDistributionStylesheetIntoHead() {
        assertNull(document.getElementById("birch-resources-styles"))
        ensureBirchResourceStyles("birch-resources/birch-resources.css")
        val link = document.getElementById("birch-resources-styles")
        assertNotNull(link)
        assertTrue(link is HTMLLinkElement)
        assertEquals("stylesheet", link.rel)
        // The DOM resolves the relative href against the document base.
        assertTrue(link.href.endsWith("birch-resources/birch-resources.css"), link.href)
    }

    @Test
    fun isIdempotent() {
        ensureBirchResourceStyles()
        val first = document.getElementById("birch-resources-styles")
        ensureBirchResourceStyles("other/resources.css")
        assertEquals(first, document.getElementById("birch-resources-styles"))
        assertEquals(1, document.head!!.querySelectorAll("#birch-resources-styles").length)
    }

    @Test
    fun stylesheetIsDocumentLevelNotInsideShadowRoot() {
        val host = (document.createElement("div") as org.w3c.dom.HTMLElement).apply { id = "birch-shadow-host" }
        document.body!!.appendChild(host)
        // Mirrors the renderer's shadow-DOM isolation path.
        val shadowChild = attachShadowRootHost(host, cssText = null, sizingClass = "birch-sizing-fill")
        ensureBirchResourceStyles()
        assertNull(shadowChild.getRootNode().let { it as? org.w3c.dom.ShadowRoot }?.querySelector("#birch-resources-styles"))
        assertNull(shadowChild.querySelector("#birch-resources-styles"), "must never be injected into a shadow root")
        assertNotNull(document.head!!.querySelector("#birch-resources-styles"))
    }
}
