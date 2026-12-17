package dev.babananick.birch.resources

import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

/**
 * Headless-Chromium (Karma) end-to-end checks for the R4 Web fetch backend:
 * async locale chunks and file assets load over real `fetch` calls.
 */
@OptIn(ExperimentalEncodingApi::class)
class WebFetchBackendTest {

    @Test
    fun preloadLocaleFetchesAndInstallsChunk() = runTest {
        val json = "{\"strings\":{\"greeting\":\"Bonjour\"},\"plurals\":{\"apples\":{\"one\":\"%1\$d pomme\",\"other\":\"%1\$d pommes\"}}}"
        val dataUrl = "data:application/json;base64," + Base64.encode(json.encodeToByteArray())
        BirchAsyncResources.registerLocaleChunkUrls(mapOf("fr" to dataUrl))
        assertFalse(BirchAsyncResources.isLoaded("fr"))
        BirchAsyncResources.preloadLocale("fr")
        assertTrue(BirchAsyncResources.isLoaded("fr"))
        val catalog = BirchAsyncResources.loadedCatalog("fr")
        assertEquals("Bonjour", catalog?.strings?.getValue("greeting")?.getValue("fr"))
        assertEquals("%1\$d pomme", catalog?.plurals?.getValue("apples")?.getValue("fr")?.getValue(PluralCategory.One))
        // Second preload is a no-op.
        BirchAsyncResources.preloadLocale("fr")
        assertEquals(1, BirchAsyncResources.loadedLocaleTags().size)
        BirchAsyncResources.reset()
    }

    @Test
    fun preloadLocaleSurfacesFetchAndParseFailures() = runTest {
        // An empty data: payload fetches fine but fails chunk parsing.
        BirchAsyncResources.registerLocaleChunkUrls(mapOf("zz" to "data:text/plain;base64,"))
        assertFailsWith<IllegalArgumentException> { BirchAsyncResources.preloadLocale("zz") }
        assertFalse(BirchAsyncResources.isLoaded("zz"))
        BirchAsyncResources.reset()
    }

    @Test
    fun fileResourceReadsRegisteredAssetOverFetch() = runTest {
        val payload = byteArrayOf(0, 1, 0, 0, 42, -1)
        val dataUrl = "data:application/octet-stream;base64," + Base64.encode(payload)
        BirchAsyncResources.registerFileUrls(mapOf("onboarding.json" to dataUrl))
        assertEquals(payload.toList(), FileResource("onboarding.json").readBytes().toList())
        assertFailsWith<IllegalStateException> { FileResource("missing.bin").readBytes() }
        BirchAsyncResources.reset()
    }

    @Test
    fun relativeUrlsResolveAgainstDocumentBase() {
        val resolved = resolveResourceUrl("birch-resources/locales/fr.json")
        assertTrue(resolved.startsWith("http"), "browser base must resolve relative URLs (got: $resolved)")
        assertEquals("https://cdn.example.com/res/locales/fr.json", resolveResourceUrl("https://cdn.example.com/res/locales/fr.json"))
        assertEquals("/absolute/path.json", resolveResourceUrl("/absolute/path.json"))
    }
}
