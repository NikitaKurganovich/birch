package dev.babananick.birch.resources

import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BirchWebResourcePackTest {

    @AfterTest
    fun tearDown() {
        BirchAsyncResources.reset()
    }

    private fun samplePack(
        moduleAnchor: String = "com.example.web.app",
        fallbackLocale: String = "en",
    ): BirchWebResourcePack = object : BirchWebResourcePack(
        moduleAnchor = moduleAnchor,
        fallbackLocale = fallbackLocale,
        inlinedLocales = setOf("en"),
        asyncLocales = setOf("fr"),
        asyncLocaleChunkUrls = mapOf("fr" to "birch-resources/com/example/web/app/locales/fr.json"),
        fileAssetUrls = mapOf("onboarding.json" to "birch-resources/com/example/web/app/files/onboarding.json"),
        imageEntries = mapOf(
            "badge" to BirchWebImageEntry(
                url = "birch-resources/images/badge-mdpi.png",
                darkUrl = "birch-resources/images/night/badge-mdpi.png",
                srcSet = "birch-resources/images/badge-mdpi.png 1x, birch-resources/images/badge-xhdpi.png 2x",
                darkSrcSet = "birch-resources/images/night/badge-mdpi.png 1x, birch-resources/images/night/badge-xhdpi.png 2x",
            ),
            "light_only" to BirchWebImageEntry(
                url = "birch-resources/images/light_only.png",
                darkUrl = null,
                srcSet = "birch-resources/images/light_only-mdpi.png 1x",
                darkSrcSet = null,
            ),
        ),
        fontEntries = mapOf(
            "inter_semibold" to BirchWebFontEntry("inter_semibold", "birch-resources/fonts/inter_semibold.ttf"),
        ),
    ) {}

    @Test
    fun handlesCssVarsImagesDensitySrcSetsFontsAndFiles() {
        val pack = samplePack()
        assertEquals("var(--res-color-brand-accent)", pack.cssVar(ColorResource("brand_accent")))
        assertEquals("var(--res-color-surface-1)", pack.cssVar(ColorResource("__Surface__1__")))

        val badge = DrawableResource("badge")
        val lightOnly = DrawableResource("light_only")
        assertEquals("birch-resources/images/badge-mdpi.png", pack.url(badge))
        assertEquals("birch-resources/images/night/badge-mdpi.png", pack.darkUrl(badge))
        assertEquals("birch-resources/images/badge-mdpi.png 1x, birch-resources/images/badge-xhdpi.png 2x", pack.srcSet(badge))
        assertEquals("birch-resources/images/night/badge-mdpi.png 1x, birch-resources/images/night/badge-xhdpi.png 2x", pack.darkSrcSet(badge))
        assertEquals(pack.srcSet(badge), pack.srcSet(badge, darkMode = false))
        assertEquals(pack.darkSrcSet(badge), pack.srcSet(badge, darkMode = true))

        assertNull(pack.darkUrl(lightOnly))
        assertNull(pack.darkSrcSet(lightOnly))
        // Without a dark image, darkMode falls back to the light srcSet.
        assertEquals(pack.srcSet(lightOnly), pack.srcSet(lightOnly, darkMode = true))

        val font = FontResource("inter_semibold")
        assertEquals("inter_semibold", pack.fontFamily(font))
        assertEquals("birch-resources/fonts/inter_semibold.ttf", pack.url(font))
        assertEquals("birch-resources/com/example/web/app/files/onboarding.json", pack.url(FileResource("onboarding.json")))

        assertFailsWith<NoSuchElementException> { pack.url(DrawableResource("missing")) }
        assertFailsWith<NoSuchElementException> { pack.url(FontResource("missing")) }
        assertFailsWith<NoSuchElementException> { pack.url(FileResource("missing")) }
    }

    @Test
    fun registerRuntimeResourcesAndPreloadLocaleWireAsyncRegistry() = runTest {
        val pack = samplePack()
        pack.registerRuntimeResources()
        // Idempotent second call must not duplicate registrations.
        pack.registerRuntimeResources()

        assertEquals(setOf("en"), BirchAsyncResources.inlinedLocales())
        assertEquals(
            listOf("birch-resources/com/example/web/app/locales/fr.json"),
            BirchAsyncResources.localeChunkUrls("fr"),
        )
        assertEquals(
            "birch-resources/com/example/web/app/files/onboarding.json",
            BirchAsyncResources.fileUrl("onboarding.json", "com.example.web.app"),
        )

        BirchAsyncResources.fetchOverride = { url ->
            assertTrue(
                url.endsWith("birch-resources/com/example/web/app/locales/fr.json"),
                "Unexpected resolved locale chunk URL: $url",
            )
            """{"strings":{"greeting":"Bonjour"}}""".encodeToByteArray()
        }
        pack.preloadLocale("fr")
        assertTrue(BirchAsyncResources.isLoaded("fr"))
        val loaded = BirchAsyncResources.loadedCatalog("fr")
        assertEquals(
            "Bonjour",
            loaded?.stringTranslations(StringResource("greeting", moduleAnchor = "com.example.web.app"))?.get("fr"),
        )
    }
}
