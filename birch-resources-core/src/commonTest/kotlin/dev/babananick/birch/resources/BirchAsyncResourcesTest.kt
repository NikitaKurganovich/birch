package dev.babananick.birch.resources

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BirchAsyncResourcesTest {

    @Test
    fun registersChunkAndFileUrlsWithFirstWins() = runTest {
        BirchAsyncResources.registerLocaleChunkUrls(mapOf("fr" to "birch-resources/locales/fr.json"))
        BirchAsyncResources.registerLocaleChunkUrls(mapOf("fr" to "other/override.json", "de" to "birch-resources/locales/de.json"))
        BirchAsyncResources.registerFileUrls(mapOf("onboarding.json" to "birch-resources/files/onboarding.json"))
        assertEquals("birch-resources/locales/fr.json", BirchAsyncResources.localeChunkUrl("fr"))
        assertEquals("birch-resources/locales/de.json", BirchAsyncResources.localeChunkUrl("de"))
        assertEquals("birch-resources/files/onboarding.json", BirchAsyncResources.fileUrl("onboarding.json"))
        assertEquals(setOf("fr", "de"), BirchAsyncResources.registeredLocaleTags())
        BirchAsyncResources.reset()
    }

    @Test
    fun installLoadedCatalogBumpsRevisionAndNotifiesOncePerTag() = runTest {
        val revisions = mutableListOf<Long>()
        val remove = BirchAsyncResources.addListener { revisions.add(BirchAsyncResources.revision) }
        val catalog = ResourceCatalog(strings = mapOf("greeting" to mapOf("fr" to "Bonjour")))
        BirchAsyncResources.installLoadedCatalog("fr", catalog)
        BirchAsyncResources.installLoadedCatalog("fr", ResourceCatalog(strings = mapOf("x" to mapOf("fr" to "y"))))
        assertEquals(setOf("fr"), BirchAsyncResources.loadedLocaleTags())
        assertEquals(catalog, BirchAsyncResources.loadedCatalog("fr"))
        assertEquals(1, revisions.size, "re-install of the same tag must not re-notify")
        remove()
        BirchAsyncResources.installLoadedCatalog("de", ResourceCatalog.Empty)
        assertEquals(1, revisions.size, "removed listener must not fire")
        BirchAsyncResources.reset()
        assertEquals(0L, BirchAsyncResources.revision)
    }

    @Test
    fun preloadLocaleRejectsUnknownTagsAndAcceptsInlined() = runTest {
        BirchAsyncResources.markInlinedLocales(listOf("en"))
        assertFailsWith<IllegalArgumentException> { BirchAsyncResources.preloadLocale("fr") }
        BirchAsyncResources.preloadLocale("en") // inlined: no-op, no fetch backend hit
        assertFalse(BirchAsyncResources.isLoaded("en"))
        assertFailsWith<IllegalArgumentException> { BirchAsyncResources.preloadLocale("") }
        BirchAsyncResources.reset()
    }

    @Test
    fun concurrentPreloadSharesOneLoad() = runTest {
        BirchAsyncResources.registerLocaleChunkUrls(mapOf("xx" to "birch-resources/locales/xx.json"))
        val gate = CompletableDeferred<Unit>()
        var fetches = 0
        BirchAsyncResources.fetchOverride = {
            fetches += 1
            gate.await() // hold both callers inside preload until the first fetch resolves
            "{\"strings\":{\"greeting\":\"Saini\"}}".encodeToByteArray()
        }
        val first = async { BirchAsyncResources.preloadLocale("xx") }
        val second = async { BirchAsyncResources.preloadLocale("xx") }
        kotlinx.coroutines.yield()
        gate.complete(Unit)
        first.await()
        second.await()
        assertEquals(1, fetches, "concurrent preloads must share one fetch")
        assertEquals("Saini", BirchAsyncResources.loadedCatalog("xx")?.strings?.getValue("greeting")?.getValue("xx"))
        BirchAsyncResources.fetchOverride = null
        BirchAsyncResources.reset()
    }

    @Test
    fun failedPreloadAllowsRetry() = runTest {
        BirchAsyncResources.registerLocaleChunkUrls(mapOf("yy" to "birch-resources/locales/yy.json"))
        var attempts = 0
        BirchAsyncResources.fetchOverride = {
            attempts += 1
            if (attempts == 1) throw IllegalStateException("network down")
            "{\"strings\":{\"greeting\":\"ok\"}}".encodeToByteArray()
        }
        assertFailsWith<IllegalStateException> { BirchAsyncResources.preloadLocale("yy") }
        assertFalse(BirchAsyncResources.isLoaded("yy"))
        // Retry after the transient failure succeeds.
        BirchAsyncResources.preloadLocale("yy")
        assertTrue(BirchAsyncResources.isLoaded("yy"))
        assertEquals("ok", BirchAsyncResources.loadedCatalog("yy")?.strings?.getValue("greeting")?.getValue("yy"))
        assertEquals(2, attempts)
        BirchAsyncResources.fetchOverride = null
        BirchAsyncResources.reset()
    }

    @Test
    fun joinersRetryWhenTheClaimingCallerIsCancelled() = runTest {
        BirchAsyncResources.registerLocaleChunkUrls(mapOf("zz" to "birch-resources/locales/zz.json"))
        val gate = CompletableDeferred<Unit>()
        BirchAsyncResources.fetchOverride = {
            gate.await()
            "{\"strings\":{\"greeting\":\"late\"}}".encodeToByteArray()
        }
        val claimer = async { BirchAsyncResources.preloadLocale("zz") }
        val joiner = async { BirchAsyncResources.preloadLocale("zz") }
        kotlinx.coroutines.yield()
        // Cancelling the claiming coroutine must not poison the joiner with an
        // unrelated CancellationException: the joiner retries the load itself.
        claimer.cancel()
        kotlinx.coroutines.yield()
        gate.complete(Unit)
        joiner.await()
        assertTrue(BirchAsyncResources.isLoaded("zz"), "the surviving joiner must complete the load")
        assertEquals("late", BirchAsyncResources.loadedCatalog("zz")?.strings?.getValue("greeting")?.getValue("zz"))
        BirchAsyncResources.fetchOverride = null
        BirchAsyncResources.reset()
    }
}
