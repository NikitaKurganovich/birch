package dev.babananick.birch.resources

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BirchAsyncResourcesTest {

    @AfterTest
    fun clearRegistry() {
        BirchAsyncResources.fetchOverride = null
        BirchAsyncResources.reset()
    }

    @Test
    fun registersChunkAndFileUrlsWithFirstWins() = runTest {
        BirchAsyncResources.registerLocaleChunkUrls(mapOf("fr" to "birch-resources/locales/fr.json"))
        BirchAsyncResources.registerLocaleChunkUrls(mapOf("fr" to "other/override.json", "de" to "birch-resources/locales/de.json"))
        BirchAsyncResources.registerFileUrls(mapOf("onboarding.json" to "birch-resources/files/onboarding.json"))
        assertEquals("birch-resources/locales/fr.json", BirchAsyncResources.localeChunkUrl("fr"))
        assertEquals("birch-resources/locales/de.json", BirchAsyncResources.localeChunkUrl("de"))
        assertEquals("birch-resources/files/onboarding.json", BirchAsyncResources.fileUrl("onboarding.json"))
        assertEquals(setOf("fr", "de"), BirchAsyncResources.registeredLocaleTags())
    }

    @Test
    fun anchoredFileUrlsKeepSameKeyAcrossModulesDistinct() = runTest {
        BirchAsyncResources.registerFileUrls(
            "com.example.alpha",
            mapOf("onboarding.json" to "birch-resources/com/example/alpha/files/onboarding.json"),
        )
        BirchAsyncResources.registerFileUrls(
            "com.example.beta",
            mapOf("onboarding.json" to "birch-resources/com/example/beta/files/onboarding.json"),
        )
        assertEquals(
            "birch-resources/com/example/alpha/files/onboarding.json",
            BirchAsyncResources.fileUrl("onboarding.json", "com.example.alpha"),
        )
        assertEquals(
            "birch-resources/com/example/beta/files/onboarding.json",
            BirchAsyncResources.fileUrl("onboarding.json", "com.example.beta"),
        )
        // An anchored lookup falls back to a legacy unanchored registration,
        // while legacy lookups never see module-anchored entries.
        assertEquals(null, BirchAsyncResources.fileUrl("onboarding.json"))
        BirchAsyncResources.registerFileUrls(mapOf("legacy.txt" to "birch-resources/files/legacy.txt"))
        assertEquals(
            "birch-resources/files/legacy.txt",
            BirchAsyncResources.fileUrl("legacy.txt", "com.example.alpha"),
        )
    }

    @Test
    fun installLoadedCatalogMergesModulesAndOnlyNotifiesOnChange() = runTest {
        val revisions = mutableListOf<Long>()
        val remove = BirchAsyncResources.addListener { revisions.add(BirchAsyncResources.revision) }
        val catalog = ResourceCatalog(strings = mapOf("greeting" to mapOf("fr" to "Bonjour")))
        BirchAsyncResources.installLoadedCatalog("fr", catalog)
        // Installing identical content again is a no-op.
        BirchAsyncResources.installLoadedCatalog("fr", catalog)
        assertEquals(setOf("fr"), BirchAsyncResources.loadedLocaleTags())
        assertEquals(catalog, BirchAsyncResources.loadedCatalog("fr"))
        assertEquals(1, revisions.size, "re-install of identical content must not re-notify")
        // A second module's fragment for the same locale must be merged in, not dropped.
        BirchAsyncResources.installLoadedCatalog("fr", ResourceCatalog(strings = mapOf("farewell" to mapOf("fr" to "Au revoir"))))
        val merged = BirchAsyncResources.loadedCatalog("fr")
        assertEquals("Bonjour", merged?.strings?.getValue("greeting")?.getValue("fr"))
        assertEquals("Au revoir", merged?.strings?.getValue("farewell")?.getValue("fr"))
        assertEquals(2, revisions.size)
        remove()
        BirchAsyncResources.installLoadedCatalog("de", ResourceCatalog.Empty)
        assertEquals(2, revisions.size, "removed listener must not fire")
        BirchAsyncResources.reset()
        assertEquals(0L, BirchAsyncResources.revision)
    }

    @Test
    fun preloadLocaleFetchesEveryRegisteredModuleChunk() = runTest {
        BirchAsyncResources.registerLocaleChunkUrls(mapOf("fr" to "module-a/locales/fr.json"))
        BirchAsyncResources.registerLocaleChunkUrls(mapOf("fr" to "module-b/locales/fr.json"))
        val moduleA = resolveResourceUrl("module-a/locales/fr.json")
        val moduleB = resolveResourceUrl("module-b/locales/fr.json")
        val fetched = mutableListOf<String>()
        BirchAsyncResources.fetchOverride = { url ->
            fetched += url
            if (url == moduleA) {
                "{\"strings\":{\"greeting\":\"Bonjour tous\"}}".encodeToByteArray()
            } else {
                "{\"strings\":{\"farewell\":\"Au revoir\"}}".encodeToByteArray()
            }
        }
        BirchAsyncResources.preloadLocale("fr")
        assertEquals(listOf(moduleA, moduleB), fetched)
        val catalog = BirchAsyncResources.loadedCatalog("fr")
        assertEquals("Bonjour tous", catalog?.strings?.getValue("greeting")?.getValue("fr"))
        assertEquals("Au revoir", catalog?.strings?.getValue("farewell")?.getValue("fr"))
        // Preloading again does not refetch chunks from modules already loaded.
        BirchAsyncResources.preloadLocale("fr")
        assertEquals(2, fetched.size)
    }

    @Test
    fun joinerRechecksPendingWorkRegisteredDuringSharedClaim() = runTest {
        val alphaAnchor = "com.example.alpha"
        val betaAnchor = "com.example.beta"
        val alphaUrl = "module-a/locales/fr.json"
        val betaUrl = "module-b/locales/fr.json"
        val resolvedAlpha = resolveResourceUrl(alphaUrl)
        val resolvedBeta = resolveResourceUrl(betaUrl)
        BirchAsyncResources.registerLocaleChunkUrls(alphaAnchor, mapOf("fr" to alphaUrl), "en")
        val fetchStarted = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        val fetched = mutableListOf<String>()
        BirchAsyncResources.fetchOverride = { url ->
            fetched += url
            when (url) {
                resolvedAlpha -> {
                    fetchStarted.complete(Unit)
                    gate.await()
                    "{\"strings\":{\"title\":\"Alpha FR\"}}".encodeToByteArray()
                }
                resolvedBeta -> "{\"strings\":{\"title\":\"Beta FR\"}}".encodeToByteArray()
                else -> error("unexpected url $url")
            }
        }
        val first = async { BirchAsyncResources.preloadLocale("fr") }
        fetchStarted.await()
        // Module B registers and starts preloading while A's claim is in flight.
        BirchAsyncResources.registerLocaleChunkUrls(betaAnchor, mapOf("fr" to betaUrl), "de")
        val late = async { BirchAsyncResources.preloadLocale("fr") }
        kotlinx.coroutines.yield()
        gate.complete(Unit)
        first.await()
        late.await()
        assertEquals(listOf(resolvedAlpha, resolvedBeta), fetched)
        val catalog = BirchAsyncResources.loadedCatalog("fr")!!
        assertEquals("Alpha FR", catalog.strings.getValue(resourceCatalogKey(alphaAnchor, "title")).getValue("fr"))
        assertEquals("Beta FR", catalog.strings.getValue(resourceCatalogKey(betaAnchor, "title")).getValue("fr"))
    }

    @Test
    fun lateRegistrationSharingLoadedUrlInstallsItsAnchoredTranslations() = runTest {
        val alphaAnchor = "com.example.alpha"
        val betaAnchor = "com.example.beta"
        val sharedUrl = "shared/locales/fr.json"
        val resolved = resolveResourceUrl(sharedUrl)
        var fetches = 0
        BirchAsyncResources.fetchOverride = { url ->
            assertEquals(resolved, url)
            fetches += 1
            "{\"strings\":{\"title\":\"Partagé\"}}".encodeToByteArray()
        }
        BirchAsyncResources.registerLocaleChunkUrls(alphaAnchor, mapOf("fr" to sharedUrl), "en")
        BirchAsyncResources.preloadLocale("fr")
        assertEquals(1, fetches)
        // Module B reuses the already-loaded URL under its own anchor; its
        // registration identity is new, so its translations must be installed.
        BirchAsyncResources.registerLocaleChunkUrls(betaAnchor, mapOf("fr" to sharedUrl), "de")
        BirchAsyncResources.preloadLocale("fr")
        assertEquals(2, fetches)
        val catalog = BirchAsyncResources.loadedCatalog("fr")!!
        assertEquals("Partagé", catalog.strings.getValue(resourceCatalogKey(alphaAnchor, "title")).getValue("fr"))
        assertEquals("Partagé", catalog.strings.getValue(resourceCatalogKey(betaAnchor, "title")).getValue("fr"))
        assertEquals("de", catalog.fallbackLocaleFor(betaAnchor))
        // Both registration identities are loaded: preloading again is a no-op.
        BirchAsyncResources.preloadLocale("fr")
        assertEquals(2, fetches)
    }

    @Test
    fun preloadLocaleRejectsUnknownTagsAndAcceptsInlined() = runTest {
        BirchAsyncResources.markInlinedLocales(listOf("en"))
        assertFailsWith<IllegalArgumentException> { BirchAsyncResources.preloadLocale("fr") }
        BirchAsyncResources.preloadLocale("en") // inlined: no-op, no fetch backend hit
        assertFalse(BirchAsyncResources.isLoaded("en"))
        assertFailsWith<IllegalArgumentException> { BirchAsyncResources.preloadLocale("") }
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
    }

    @Test
    fun anchoredChunksKeepSameLocaleKeyAndIndependentFallbacksInBothLoadOrders() = runTest {
        val alphaAnchor = "com.example.alpha"
        val betaAnchor = "com.example.beta"
        val alphaUrl = "module-a/locales/fr.json"
        val betaUrl = "module-b/locales/fr.json"
        val resolvedAlpha = resolveResourceUrl(alphaUrl)
        val resolvedBeta = resolveResourceUrl(betaUrl)
        for (order in listOf(listOf(alphaAnchor to alphaUrl, betaAnchor to betaUrl), listOf(betaAnchor to betaUrl, alphaAnchor to alphaUrl))) {
            BirchAsyncResources.reset()
            val fallbackByAnchor = mapOf(alphaAnchor to "en", betaAnchor to "de")
            for ((anchor, url) in order) {
                BirchAsyncResources.registerLocaleChunkUrls(anchor, mapOf("fr" to url), fallbackByAnchor.getValue(anchor))
            }
            BirchAsyncResources.fetchOverride = { url ->
                when (url) {
                    resolvedAlpha -> "{\"strings\":{\"title\":\"Alpha FR\"}," +
                        "\"plurals\":{\"items\":{\"other\":\"%1\$d Alpha objets\"}}," +
                        "\"stringArrays\":{\"labels\":[\"A1\",\"A2\"]}}"
                    resolvedBeta -> "{\"strings\":{\"title\":\"Beta FR\"}," +
                        "\"plurals\":{\"items\":{\"other\":\"%1\$d Beta Dinge\"}}," +
                        "\"stringArrays\":{\"labels\":[\"B1\",\"B2\"]}}"
                    else -> error("unexpected url $url")
                }.encodeToByteArray()
            }
            BirchAsyncResources.preloadLocale("fr")
            val catalog = BirchAsyncResources.loadedCatalog("fr")!!
            val alphaKey = resourceCatalogKey(alphaAnchor, "title")
            val betaKey = resourceCatalogKey(betaAnchor, "title")
            assertEquals("Alpha FR", catalog.strings.getValue(alphaKey).getValue("fr"))
            assertEquals("Beta FR", catalog.strings.getValue(betaKey).getValue("fr"))
            assertEquals("en", catalog.fallbackLocaleFor(alphaAnchor))
            assertEquals("de", catalog.fallbackLocaleFor(betaAnchor))
            // Bare-key lookups are not polluted by module-scoped entries.
            assertEquals(null, catalog.strings["title"])
            // Independent plural and string-array entries also stay distinct.
            assertEquals(
                "1 Alpha objets",
                resolvePlural(
                    catalog.plurals.getValue(resourceCatalogKey(alphaAnchor, "items")),
                    1,
                    environment = ResourceEnvironment(localeTags = listOf("fr")),
                    args = listOf(1),
                    fallbackLocale = catalog.fallbackLocaleFor(alphaAnchor),
                ),
            )
            assertEquals(
                listOf("B1", "B2"),
                resolveStringArray(
                    catalog.stringArrays.getValue(resourceCatalogKey(betaAnchor, "labels")),
                    environment = ResourceEnvironment(localeTags = listOf("fr")),
                    fallbackLocale = catalog.fallbackLocaleFor(betaAnchor),
                ),
            )
        }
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
    }
}
