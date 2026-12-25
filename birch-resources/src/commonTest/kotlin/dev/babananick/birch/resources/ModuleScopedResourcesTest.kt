package dev.babananick.birch.resources

import androidx.compose.runtime.CompositionLocalProvider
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
import dev.babananick.birch.core.style.DeviceTheme
import kotlin.coroutines.ContinuationInterceptor
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Regression for PR #51 finding #10: two generated modules with identical
 * keys/locales and independent fallback locales resolve their own
 * strings/plurals/arrays after async chunk merge, in both install orders.
 */
class ModuleScopedResourcesTest {

    private val alphaAnchor = "com.example.alpha"
    private val betaAnchor = "com.example.beta"

    @AfterTest
    fun cleanRegistry() {
        BirchAsyncResources.reset()
    }

    private fun inlineCatalog(): ResourceCatalog = ResourceCatalog(
        strings = mapOf(
            resourceCatalogKey(alphaAnchor, "title") to mapOf("en" to "Alpha Base"),
            resourceCatalogKey(betaAnchor, "title") to mapOf("de" to "Beta Basis"),
            // Legacy bare key still resolves for anchored descriptors as a fallback.
            "legacy_only" to mapOf("en" to "Legacy Base"),
        ),
        plurals = mapOf(
            resourceCatalogKey(alphaAnchor, "items") to mapOf(
                "en" to mapOf(PluralCategory.Other to "%1\$d Alpha items"),
            ),
            resourceCatalogKey(betaAnchor, "items") to mapOf(
                "de" to mapOf(PluralCategory.Other to "%1\$d Beta Dinge"),
            ),
        ),
        stringArrays = mapOf(
            resourceCatalogKey(alphaAnchor, "labels") to mapOf("en" to listOf("Alpha A")),
            resourceCatalogKey(betaAnchor, "labels") to mapOf("de" to listOf("Beta B")),
        ),
        fallbackLocale = "en",
        moduleFallbacks = mapOf(alphaAnchor to "en", betaAnchor to "de"),
    )

    private fun chunkCatalog(anchor: String, fallback: String, title: String, plural: String, label: String) =
        ResourceCatalog(
            strings = mapOf(resourceCatalogKey(anchor, "title") to mapOf("fr" to title)),
            plurals = mapOf(
                resourceCatalogKey(anchor, "items") to mapOf("fr" to mapOf(PluralCategory.Other to plural)),
            ),
            stringArrays = mapOf(resourceCatalogKey(anchor, "labels") to mapOf("fr" to listOf(label))),
            fallbackLocale = fallback,
            moduleFallbacks = mapOf(anchor to fallback),
        )

    @Test
    fun twoModulesWithSameFrTitleAndIndependentFallbacksResolveInBothLoadOrders() = runTest {
        val alphaChunk = chunkCatalog(alphaAnchor, "en", "Alpha FR", "%1\$d Alpha objets", "Alpha A fr")
        val betaChunk = chunkCatalog(betaAnchor, "de", "Beta FR", "%1\$d Beta objets", "Beta B fr")
        for (chunks in listOf(listOf(alphaChunk, betaChunk), listOf(betaChunk, alphaChunk))) {
            BirchAsyncResources.reset()
            val runtime = BirchRuntime(
                // Confine composition and snapshot notifications to TestScope's StandardTestDispatcher
                // so background Dispatchers.IO reads cannot resume Recomposer off-thread.
                mainDispatcher = coroutineContext[ContinuationInterceptor] as CoroutineDispatcher,
                frameClock = ModuleScopeFrameClock,
                deviceLocale = mutableStateOf(DeviceLocale(listOf("fr"))),
                deviceTheme = mutableStateOf(DeviceTheme.Light),
            )
            val alphaTitle = StringResource("title", moduleAnchor = alphaAnchor)
            val betaTitle = StringResource("title", moduleAnchor = betaAnchor)
            val alphaItems = PluralResource("items", moduleAnchor = alphaAnchor)
            val betaItems = PluralResource("items", moduleAnchor = betaAnchor)
            val alphaLabels = StringArrayResource("labels", moduleAnchor = alphaAnchor)
            val betaLabels = StringArrayResource("labels", moduleAnchor = betaAnchor)
            val legacy = StringResource("legacy_only", moduleAnchor = alphaAnchor)

            var observed = ""
            val environment = mutableStateOf(ResourceEnvironment(localeTags = listOf("fr")))
            val mount = runtime.mount(ModuleScopeWidgetFactory) {
                CompositionLocalProvider(
                    LocalResourceCatalog provides inlineCatalog(),
                    LocalResourceEnvironment provides environment.value,
                ) {
                    observed = listOf(
                        stringResource(alphaTitle),
                        stringResource(betaTitle),
                        pluralStringResource(alphaItems, 2, 2),
                        pluralStringResource(betaItems, 2, 2),
                        stringArrayResource(alphaLabels).joinToString("|"),
                        stringArrayResource(betaLabels).joinToString("|"),
                        stringResource(legacy),
                    ).joinToString(" / ")
                }
            }
            // Before async chunks load, each module falls back to its own base locale.
            assertEquals(
                "Alpha Base / Beta Basis / 2 Alpha items / 2 Beta Dinge / Alpha A / Beta B / Legacy Base",
                observed,
            )
            for (chunk in chunks) {
                BirchAsyncResources.installLoadedCatalog("fr", chunk)
                testScheduler.runCurrent()
            }
            assertEquals(
                "Alpha FR / Beta FR / 2 Alpha objets / 2 Beta objets / Alpha A fr / Beta B fr / Legacy Base",
                observed,
            )
            environment.value = ResourceEnvironment(localeTags = listOf("es"))
            testScheduler.runCurrent()
            assertEquals(
                "Alpha Base / Beta Basis / 2 Alpha items / 2 Beta Dinge / Alpha A / Beta B / Legacy Base",
                observed,
            )
            mount.dispose()
        }
    }
}

private object ModuleScopeFrameClock : androidx.compose.runtime.MonotonicFrameClock {
    override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R = onFrame(0L)
}

private object ModuleScopeWidgetFactory : WidgetFactory {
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
