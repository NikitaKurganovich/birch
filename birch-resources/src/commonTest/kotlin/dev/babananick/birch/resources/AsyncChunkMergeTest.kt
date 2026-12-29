package dev.babananick.birch.resources

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.mutableStateOf
import dev.babananick.birch.core.BirchBoxNode
import dev.babananick.birch.core.BirchButtonNode
import dev.babananick.birch.core.BirchCheckboxNode
import dev.babananick.birch.core.BirchColumnNode
import dev.babananick.birch.core.BirchRadioButtonNode
import dev.babananick.birch.core.BirchRootNode
import dev.babananick.birch.core.BirchRowNode
import dev.babananick.birch.core.BirchRuntime
import dev.babananick.birch.core.BirchScrollNode
import dev.babananick.birch.core.BirchSpacerNode
import dev.babananick.birch.core.BirchSwitchNode
import dev.babananick.birch.core.BirchTextNode
import dev.babananick.birch.core.WidgetFactory
import dev.babananick.birch.core.lazy.BirchLazyListNode
import dev.babananick.birch.core.style.DeviceLocale
import kotlin.coroutines.ContinuationInterceptor
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Web hybrid localization (R4): strings resolve from async locale chunks once
 * [BirchAsyncResources.preloadLocale] installs them, and the composition
 * re-resolves reactively.
 */
class AsyncChunkMergeTest {

    private fun TestScope.testRuntime(): BirchRuntime = BirchRuntime(
        // Confine composition and snapshot notifications to TestScope's StandardTestDispatcher
        // so background Dispatchers.IO reads cannot resume Recomposer off-thread.
        mainDispatcher = coroutineContext[ContinuationInterceptor] as CoroutineDispatcher,
        frameClock = ChunkMergeNoOpFrameClock,
        deviceLocale = mutableStateOf(DeviceLocale(listOf("en"))),
        deviceTheme = mutableStateOf(dev.babananick.birch.core.style.DeviceTheme.Light),
    )

    @AfterTest
    fun cleanRegistry() {
        runTest { BirchAsyncResources.reset() }
    }

    @Test
    fun mergedCatalogContainsInlinedAndInstalledChunkLocales() = runTest {
        val runtime = testRuntime()
        val inlined = ResourceCatalog(
            strings = mapOf(
                "greeting" to mapOf("en" to "Hello"),
                "farewell" to mapOf("en" to "Bye"),
            ),
        )
        var mergedCatalog: ResourceCatalog? = null
        var firstCall = ""
        var secondCall = ""
        val mount = runtime.mount(ChunkMergeNoOpWidgetFactory) {
            CompositionLocalProvider(
                LocalResourceCatalog provides inlined,
                LocalResourceEnvironment provides ResourceEnvironment(localeTags = listOf("fr")),
            ) {
                mergedCatalog = rememberMergedResourceCatalog()
                firstCall = stringResource(StringResource("greeting"))
                secondCall = stringResource(StringResource("farewell"))
            }
        }
        assertEquals("Hello", firstCall)
        assertEquals("Bye", secondCall)

        BirchAsyncResources.installLoadedCatalog(
            "fr",
            ResourceCatalog(
                strings = mapOf(
                    "greeting" to mapOf("fr" to "Bonjour"),
                    "farewell" to mapOf("fr" to "Au revoir"),
                ),
            ),
        )
        testScheduler.runCurrent()
        assertEquals("Bonjour", firstCall)
        assertEquals("Au revoir", secondCall)
        assertEquals("Hello", mergedCatalog?.strings?.get("greeting")?.get("en"))
        assertEquals("Bonjour", mergedCatalog?.strings?.get("greeting")?.get("fr"))
        mount.dispose()
    }

    @Test
    fun stringResourceRecomposesWhenChunkInstalls() = runTest {
        val runtime = testRuntime()
        val inlined = ResourceCatalog(strings = mapOf("greeting" to mapOf("en" to "Hello")))
        val localeTags = mutableStateOf(ResourceEnvironment(localeTags = listOf("fr")))
        var rendered = ""
        val mount = runtime.mount(ChunkMergeNoOpWidgetFactory) {
            CompositionLocalProvider(
                LocalResourceCatalog provides inlined,
                LocalResourceEnvironment provides localeTags.value,
            ) {
                rendered = stringResource(StringResource("greeting"))
            }
        }
        // Chunk not yet loaded: falls back to the inlined base locale.
        assertEquals("Hello", rendered)

        BirchAsyncResources.installLoadedCatalog(
            "fr",
            ResourceCatalog(strings = mapOf("greeting" to mapOf("fr" to "Bonjour"))),
        )
        testScheduler.runCurrent()
        assertEquals("Bonjour", rendered, "chunk install must re-resolve the composition")
        mount.dispose()
    }

    @Test
    fun pluralStringResourceUsesChunkTemplates() = runTest {
        val runtime = testRuntime()
        val inlined = ResourceCatalog(plurals = mapOf("apples" to mapOf("en" to mapOf(PluralCategory.One to "%1\$d apple", PluralCategory.Other to "%1\$d apples"))))
        BirchAsyncResources.installLoadedCatalog(
            "fr",
            ResourceCatalog(
                plurals = mapOf(
                    "apples" to mapOf("fr" to mapOf(PluralCategory.One to "%1\$d pomme", PluralCategory.Other to "%1\$d pommes")),
                ),
            ),
        )
        var one = ""
        var many = ""
        val mount = runtime.mount(ChunkMergeNoOpWidgetFactory) {
            CompositionLocalProvider(
                LocalResourceCatalog provides inlined,
                LocalResourceEnvironment provides ResourceEnvironment(localeTags = listOf("fr-CA")),
            ) {
                one = pluralStringResource(PluralResource("apples"), quantity = 1, args = arrayOf<Any?>(1))
                many = pluralStringResource(PluralResource("apples"), quantity = 2, args = arrayOf<Any?>(2))
            }
        }
        assertEquals("1 pomme", one)
        assertEquals("2 pommes", many)
        mount.dispose()
    }

    @Test
    fun revisionListenerTracksInstalls() = runTest {
        var observed = BirchAsyncResources.revision
        val remove = BirchAsyncResources.addListener { observed = BirchAsyncResources.revision }
        val before = BirchAsyncResources.revision
        BirchAsyncResources.installLoadedCatalog("de", ResourceCatalog(strings = mapOf("x" to mapOf("de" to "y"))))
        assertTrue(observed > before, "listener must observe the revision bump")
        remove()
        BirchAsyncResources.reset()
    }

    @Test
    fun stringResourceReattachesAcrossRegistryResetWithoutPerCallDisposableEffect() = runTest {
        val runtime = testRuntime()
        val inlined = ResourceCatalog(strings = mapOf("greeting" to mapOf("en" to "Hello")))
        var rendered = ""
        val mount = runtime.mount(ChunkMergeNoOpWidgetFactory) {
            CompositionLocalProvider(
                LocalResourceCatalog provides inlined,
                LocalResourceEnvironment provides ResourceEnvironment(localeTags = listOf("es")),
            ) {
                rendered = stringResource(StringResource("greeting"))
            }
        }
        assertEquals("Hello", rendered)

        // Reset clears listeners; subsequent chunk installs must still update active compositions
        // after recomposition or new mount re-ensures the shared bridge listener.
        BirchAsyncResources.reset()
        val mount2 = runtime.mount(ChunkMergeNoOpWidgetFactory) {
            CompositionLocalProvider(
                LocalResourceCatalog provides inlined,
                LocalResourceEnvironment provides ResourceEnvironment(localeTags = listOf("es")),
            ) {
                rendered = stringResource(StringResource("greeting"))
            }
        }
        BirchAsyncResources.installLoadedCatalog(
            "es",
            ResourceCatalog(strings = mapOf("greeting" to mapOf("es" to "Hola"))),
        )
        testScheduler.runCurrent()
        assertEquals("Hola", rendered)
        mount2.dispose()
        mount.dispose()
    }

    /** Mirror of the stringResource merge: inlined catalog + installed chunk locales. */
    private fun mergedGreetingTranslations(inlined: ResourceCatalog): Map<String, String> {
        val strings = LinkedHashMap(inlined.strings)
        for (chunk in BirchAsyncResources.loadedCatalogs().values) {
            for ((key, translations) in chunk.strings) {
                strings[key] = (strings[key] ?: emptyMap()) + translations
            }
        }
        return strings.getValue("greeting")
    }
}

private object ChunkMergeNoOpFrameClock : MonotonicFrameClock {
    override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R = onFrame(0L)
}

private object ChunkMergeNoOpWidgetFactory : WidgetFactory {
    override fun root(): BirchRootNode = object : BirchRootNode() {}
    override fun box(): BirchBoxNode = object : BirchBoxNode() {}
    override fun column(): BirchColumnNode = object : BirchColumnNode() {}
    override fun row(): BirchRowNode = object : BirchRowNode() {}
    override fun scrollColumn(): BirchScrollNode = object : BirchScrollNode() {}
    override fun lazyList(): BirchLazyListNode = object : BirchLazyListNode() {}
    override fun text(): BirchTextNode = object : BirchTextNode() {}
    override fun button(): BirchButtonNode = object : BirchButtonNode() {}
    override fun switch(): BirchSwitchNode = object : BirchSwitchNode() {}
    override fun checkbox(): BirchCheckboxNode = object : BirchCheckboxNode() {}
    override fun radioButton(): BirchRadioButtonNode = object : BirchRadioButtonNode() {}
    override fun spacer(): BirchSpacerNode = object : BirchSpacerNode() {}
}
