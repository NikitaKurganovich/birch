package dev.babananick.birch.resources.gradle

import dev.babananick.birch.resources.PluralCategory
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.rules.TemporaryFolder

class BirchWebResourcesEmitterTest {
    @get:Rule val temporary = TemporaryFolder()

    private fun scanWith(
        strings: Map<String, Map<String, String>> = emptyMap(),
        colors: Map<String, ColorAsset> = emptyMap(),
        images: Map<String, ImageAsset> = emptyMap(),
        fonts: Map<String, FontAsset> = emptyMap(),
        files: Map<String, FileAsset> = emptyMap(),
    ): BirchResourcesGenerator.ScanResult {
        val scan = BirchResourcesGenerator.ScanResult.empty()
        for ((key, translations) in strings) scan.strings[key] = translations.toMutableMap()
        scan.colors.putAll(colors)
        scan.images.putAll(images)
        scan.fonts.putAll(fonts)
        scan.files.putAll(files)
        return scan
    }

    // ---------- Hybrid split ----------

    @Test fun hybridKeepsBaseAndSmallLocalesInlineAndChunksLargeOnes() {
        val largeBody = "x".repeat(30 * 1024)
        val scan = scanWith(
            strings = mapOf(
                "greeting" to mapOf("en" to "Hello", "fr" to "Bonjour", "de" to "Hallo", "ja" to largeBody),
            ),
        )
        val split = BirchWebResourcesEmitter.hybridSplit(
            scan,
            BirchWebResourcesEmitter.WebOptions(
                localizationMode = "hybrid",
                inlineLocales = emptySet(),
                inlineThresholdKb = 24,
                emitTypeScriptFacade = true,
            ),
            fallbackLocale = "en",
        )
        assertTrue("en" in split.inlinedLocales)
        assertTrue("fr" in split.inlinedLocales)
        assertTrue("de" in split.inlinedLocales)
        assertFalse("ja" in split.inlinedLocales)
        assertEquals(setOf("ja"), split.asyncLocales)
    }

    @Test fun explicitInlineLocalesAndModesWinOverThreshold() {
        val scan = scanWith(strings = mapOf("greeting" to mapOf("en" to "Hi", "fr" to "Salut", "de" to "Hallo")))
        val options = { mode: String, inline: Set<String> ->
            BirchWebResourcesEmitter.WebOptions(mode, inline, 24, true)
        }
        val asyncAll = BirchWebResourcesEmitter.hybridSplit(scan, options("async-all", setOf("fr")), "en")
        assertEquals(setOf("en", "fr"), asyncAll.inlinedLocales)
        assertEquals(setOf("de"), asyncAll.asyncLocales)

        val inlineAll = BirchWebResourcesEmitter.hybridSplit(scan, options("inline-all", emptySet()), "en")
        assertEquals(setOf("en", "fr", "de"), inlineAll.inlinedLocales)
        assertTrue(inlineAll.asyncLocales.isEmpty())
    }

    @Test fun baseLocaleIsAlwaysInlinedEvenWhenPayloadExceedsThreshold() {
        val huge = "y".repeat(40 * 1024)
        val scan = scanWith(strings = mapOf("greeting" to mapOf("en" to "Hello", "fr" to huge)))
        val split = BirchWebResourcesEmitter.hybridSplit(
            scan,
            BirchWebResourcesEmitter.WebOptions("hybrid", emptySet(), 24, true),
            fallbackLocale = "en",
        )
        assertTrue("en" in split.inlinedLocales)
        assertEquals(setOf("fr"), split.asyncLocales)
    }

    // ---------- CSS ----------

    @Test fun cssEmitsLightDarkCustomPropertiesAndFontFaces() {
        val scan = scanWith(
            colors = mapOf(
                "brand_accent" to ColorAsset("brand_accent", light = "#3D5AFE", dark = "#7C93FF"),
                "surface" to ColorAsset("surface", light = "#FFFFFF", dark = null),
            ),
            fonts = mapOf("inter_semibold" to FontAsset("inter_semibold", "font/inter_semibold.ttf", "ttf")),
        )
        val css = BirchWebResourcesEmitter.buildCss(scan)
        assertContains(css, ":root {")
        assertContains(css, "--res-color-brand-accent: #3D5AFE;")
        assertContains(css, "--res-color-surface: #FFFFFF;")
        assertContains(css, "@media (prefers-color-scheme: dark) {")
        assertContains(css, "--res-color-brand-accent: #7C93FF;")
        assertFalse(css.contains("--res-color-surface: #FFFFFF;\n    --res-color-brand-accent"))
        // Dark block re-declares only overridden colors.
        assertContains(css, "@font-face {")
        assertContains(css, "font-family: \"inter_semibold\";")
        assertContains(css, "url(\"fonts/inter_semibold.ttf\") format(\"truetype\")")
        assertContains(css, "font-display: swap;")
    }

    @Test fun colorNormalization() {
        assertEquals("#3D5AFE", BirchResourceAssetScan.normalizeColor("#3d5afe"))
        assertEquals("#803D5AFE", BirchResourceAssetScan.normalizeColor("#803d5afe"))
        assertEquals("#33DDFF", BirchResourceAssetScan.normalizeColor("#3DF"))
        // `#argb` doubles every digit: alpha 8, rgb f35 → 88ff3355.
        assertEquals("#88FF3355", BirchResourceAssetScan.normalizeColor("#8f35")?.uppercase())
        assertEquals(null, BirchResourceAssetScan.normalizeColor("3d5afe"))
        assertEquals(null, BirchResourceAssetScan.normalizeColor("#3d5af"))
        assertEquals("#FF0000", BirchResourceAssetScan.normalizeColor("#f00"))
    }

    @Test fun cssColorsUseRgbaOrder() {
        assertEquals("#3D5AFE", BirchWebResourcesEmitter.cssColor("#3D5AFE"))
        assertEquals("#3D5AFE", BirchWebResourcesEmitter.cssColor("#FF3D5AFE"))
        // CSS expects #rrggbbaa; emitting Android's #aarrggbb made CSS read the
        // alpha byte as red.
        assertEquals("#3D5AFE80", BirchWebResourcesEmitter.cssColor("#803D5AFE"))
    }

    @Test fun buildCssEmitsCssOrderForTranslucentColors() {
        val scan = scanWith(colors = mapOf("overlay" to ColorAsset("overlay", "#803D5AFE", dark = "#CC112233")))
        val css = BirchWebResourcesEmitter.buildCss(scan)
        assertContains(css, "--res-color-overlay: #3D5AFE80;")
        assertContains(css, "--res-color-overlay: #112233CC;")
    }

    // ---------- Locale chunks ----------

    @Test fun localeChunkJsonIsCompactAndEscaped() {
        val scan = BirchResourcesGenerator.ScanResult.empty()
        scan.strings["app_name"] = mutableMapOf("en" to "Birch", "fr" to "Bouleau « Québécois »")
        scan.plurals["apples"] = mutableMapOf(
            "en" to mutableMapOf(PluralCategory.One to "%1\$d apple", PluralCategory.Other to "%1\$d apples"),
            "fr" to mutableMapOf(PluralCategory.One to "%1\$d pomme", PluralCategory.Other to "%1\$d pommes"),
        )
        scan.stringArrays["colors"] = mutableMapOf("en" to listOf("Red"), "fr" to listOf("Rouge", "Bleu"))
        val json = BirchWebResourcesEmitter.buildLocaleChunkJson(scan, "fr")
        assertEquals(
            "{\"strings\":{\"app_name\":\"Bouleau « Québécois »\"}," +
                "\"plurals\":{\"apples\":{\"one\":\"%1\$d pomme\",\"other\":\"%1\$d pommes\"}}," +
                "\"stringArrays\":{\"colors\":[\"Rouge\",\"Bleu\"]}}",
            json,
        )
    }

    @Test fun localePayloadBytesMatchesChunkEncoding() {
        val scan = scanWith(strings = mapOf("greeting" to mapOf("en" to "Hello", "ja" to "こんにちは")))
        val bytes = BirchWebResourcesEmitter.localePayloadBytes(scan, "ja")
        assertTrue(bytes > 14, "multi-byte characters must count as more than one byte (got $bytes)")
        assertEquals(0L, BirchWebResourcesEmitter.localePayloadBytes(scan, "de"))
    }

    // ---------- ESM + TS facade ----------

    @Test fun esmFacadeContainsInlinedTablesChunksAndTypedFormatters() {
        val scan = scanWith(
            strings = mapOf(
                "welcome_message" to mapOf("en" to "Hello, %1\$s! (%2\$d pts)", "fr" to "Bonjour %1\$s"),
            ),
            colors = mapOf("brand_accent" to ColorAsset("brand_accent", "#3D5AFE")),
            images = mapOf(
                "app_logo" to ImageAsset(
                    "app_logo",
                    variants = listOf(
                        ImageVariant("drawable/app_logo.svg", density = null, dark = false, extension = "svg"),
                        ImageVariant("drawable-night/app_logo.svg", density = null, dark = true, extension = "svg"),
                        ImageVariant("drawable-xhdpi/badge.png", density = 2f, dark = false, extension = "png"),
                    ),
                ),
            ),
            fonts = mapOf("inter_semibold" to FontAsset("inter_semibold", "font/inter_semibold.ttf", "ttf")),
            files = mapOf("onboarding.json" to FileAsset("onboarding.json", "files/onboarding.json")),
        )
        val split = BirchWebResourcesEmitter.HybridSplit(inlinedLocales = setOf("en"), asyncLocales = setOf("fr"))
        val mjs = BirchWebResourcesEmitter.buildEsmFacade(
            scan,
            split,
            fallbackLocale = "en",
            packageName = "com.example.web.res",
        )

        assertContains(mjs, "const FALLBACK_LOCALE = \"en\";")
        assertContains(mjs, "\"en\":{\"strings\":{\"welcome_message\":\"Hello, %1\$s! (%2\$d pts)\"},\"stringArrays\":{}}")
        assertContains(mjs, "\"fr\":\"com/example/web/res/locales/fr.json\"")
        assertContains(mjs, "async function preloadLocale(tag)")
        assertContains(mjs, "welcomeMessage(arg1, arg2) {")
        assertContains(mjs, "return birchFormat(templateFor(\"strings\", \"welcome_message\"")
        assertContains(mjs, "brandAccent: \"var(--res-color-brand-accent)\"")
        assertContains(
            mjs,
            "appLogo: makeImageEntry({ url: \"images/app_logo.svg\", darkUrl: \"images/night/app_logo.svg\", " +
                "light: [[\"images/badge-xhdpi.png\",2]], dark: [] })",
        )
        assertContains(mjs, "function assetUrl(path)")
        assertContains(mjs, "new URL(path, import.meta.url).href")
        assertContains(mjs, "forDarkMode(dark)")
        assertContains(mjs, "forDarkModeSrcSet(dark)")
        assertContains(mjs, "interSemibold: { family: \"inter_semibold\", url: assetUrl(\"fonts/inter_semibold.ttf\") }")
        assertContains(mjs, "\"onboarding.json\": assetUrl(\"com/example/web/res/files/onboarding.json\")")
        assertContains(mjs, "locales: {")
        assertContains(mjs, "inlined: [\"en\"],")
        assertContains(mjs, "async: [\"fr\"],")
        assertContains(mjs, "export { BirchRes };")
        assertContains(mjs, "export default BirchRes;")
    }

    @Test fun webKotlinNamespacesChunkAndFileUrlsAndRootsSrcSet() {
        val scan = scanWith(
            images = mapOf(
                "badge" to ImageAsset(
                    "badge",
                    variants = listOf(
                        ImageVariant("drawable-mdpi/badge.png", density = 1f, dark = false, extension = "png"),
                        ImageVariant("drawable-xhdpi/badge.png", density = 2f, dark = false, extension = "png"),
                    ),
                ),
            ),
            files = mapOf("onboarding.json" to FileAsset("onboarding.json", "files/onboarding.json")),
        )
        val split = BirchWebResourcesEmitter.HybridSplit(inlinedLocales = setOf("en"), asyncLocales = setOf("fr"))
        val source = BirchWebResourcesEmitter.generateWebKotlin(
            scan,
            split,
            packageName = "com.example.web.app",
            objectName = "Res",
            fallbackLocale = "en",
        )
        assertContains(source, "\"fr\" to \"birch-resources/com/example/web/app/locales/fr.json\"")
        assertContains(source, "\"onboarding.json\" to \"birch-resources/com/example/web/app/files/onboarding.json\"")
        assertContains(
            source,
            "BirchAsyncResources.registerLocaleChunkUrls(\"com.example.web.app\", asyncLocaleChunkUrls, \"en\")",
        )
        assertContains(source, "BirchAsyncResources.registerFileUrls(\"com.example.web.app\", fileAssetUrls)")
        assertContains(
            source,
            "WebImageEntry(\"birch-resources/images/badge-mdpi.png\", null, " +
                "\"birch-resources/images/badge-mdpi.png 1x, birch-resources/images/badge-xhdpi.png 2x\", null)",
        )
        assertContains(source, "public fun darkSrcSet(image: DrawableResource): String?")
        assertContains(source, "public fun srcSet(image: DrawableResource, darkMode: Boolean): String?")
    }

    @Test fun darkAndLightDensitySetsExposeSeparateSlotsAndRootKotlinPaths() {
        val asset = ImageAsset(
            "badge",
            variants = listOf(
                ImageVariant("drawable-mdpi/badge.png", density = 1f, dark = false, extension = "png"),
                ImageVariant("drawable-xhdpi/badge.png", density = 2f, dark = false, extension = "png"),
                ImageVariant("drawable-night-mdpi/badge.png", density = 1f, dark = true, extension = "png"),
                ImageVariant("drawable-night-xhdpi/badge.png", density = 2f, dark = true, extension = "png"),
            ),
        )
        val lightOnly = ImageAsset(
            "light_only",
            variants = listOf(
                ImageVariant("drawable/light_only.png", density = null, dark = false, extension = "png"),
                ImageVariant("drawable-mdpi/light_only.png", density = 1f, dark = false, extension = "png"),
            ),
        )
        val scan = scanWith(images = mapOf("badge" to asset, "light_only" to lightOnly))
        assertEquals(
            "images/badge-mdpi.png 1x, images/badge-xhdpi.png 2x",
            BirchWebResourcesEmitter.lightDensitySrcSet(asset),
        )
        assertEquals(
            "images/night/badge-mdpi.png 1x, images/night/badge-xhdpi.png 2x",
            BirchWebResourcesEmitter.darkDensitySrcSet(asset),
        )
        assertEquals(null, BirchWebResourcesEmitter.darkDensitySrcSet(lightOnly))

        val split = BirchWebResourcesEmitter.HybridSplit(setOf("en"), emptySet())
        val mjs = BirchWebResourcesEmitter.buildEsmFacade(scan, split, "en", "com.example.web.app")
        assertContains(
            mjs,
            "badge: makeImageEntry({ url: \"images/badge-mdpi.png\", darkUrl: \"images/night/badge-mdpi.png\", " +
                "light: [[\"images/badge-mdpi.png\",1],[\"images/badge-xhdpi.png\",2]], " +
                "dark: [[\"images/night/badge-mdpi.png\",1],[\"images/night/badge-xhdpi.png\",2]] })",
        )
        assertContains(
            mjs,
            "lightOnly: makeImageEntry({ url: \"images/light_only.png\", darkUrl: null, " +
                "light: [[\"images/light_only-mdpi.png\",1]], dark: [] })",
        )
        val dts = BirchWebResourcesEmitter.buildTypeScriptFacade(scan, split, "en")
        assertContains(dts, "readonly darkSrcSet: string | null;")
        assertContains(dts, "forDarkModeSrcSet(dark: boolean): string | null;")

        val kotlin = BirchWebResourcesEmitter.generateWebKotlin(scan, split, "com.example.web.app", "Res")
        assertContains(
            kotlin,
            "WebImageEntry(\"birch-resources/images/badge-mdpi.png\", \"birch-resources/images/night/badge-mdpi.png\", " +
                "\"birch-resources/images/badge-mdpi.png 1x, birch-resources/images/badge-xhdpi.png 2x\", " +
                "\"birch-resources/images/night/badge-mdpi.png 1x, birch-resources/images/night/badge-xhdpi.png 2x\")",
        )
        assertContains(
            kotlin,
            "WebImageEntry(\"birch-resources/images/light_only.png\", null, " +
                "\"birch-resources/images/light_only-mdpi.png 1x\", null)",
        )
        assertContains(mjs, "forDarkModeSrcSet(dark) { return dark && darkUrl ? darkSrcSet : srcSet; },")
        assertContains(kotlin, "return if (darkMode && entry.darkUrl != null) entry.darkSrcSet else entry.srcSet")
    }

    @Test fun writeDistributionNamespacesChunksAndFilesAcrossModules() {
        val outputRoot = temporary.newFolder("web-modules").toPath()
        for ((module, body) in listOf("com.example.alpha" to "alpha", "com.example.beta" to "beta")) {
            val input = temporary.newFolder("web-module-$body").toPath()
            Files.createDirectories(input.resolve("values"))
            Files.createDirectories(input.resolve("values-fr"))
            Files.createDirectories(input.resolve("files"))
            Files.writeString(input.resolve("values/strings.xml"), "<resources><string name='app_name'>$body</string></resources>")
            Files.writeString(input.resolve("values-fr/strings.xml"), "<resources><string name='app_name'>$body-fr</string></resources>")
            Files.writeString(input.resolve("files/onboarding.json"), "{\"module\":\"$body\"}")
            val scan = BirchResourcesGenerator.scan(input, "en")
            val options = BirchWebResourcesEmitter.WebOptions("async-all", setOf("en"), 24, true)
            BirchWebResourcesEmitter.writeDistribution(scan, options, "en", input, outputRoot, module)
        }
        val alpha = outputRoot.resolve("birch-resources/com/example/alpha")
        val beta = outputRoot.resolve("birch-resources/com/example/beta")
        assertTrue(Files.isRegularFile(alpha.resolve("locales/fr.json")))
        assertTrue(Files.isRegularFile(beta.resolve("locales/fr.json")))
        assertTrue(Files.isRegularFile(alpha.resolve("files/onboarding.json")))
        assertTrue(Files.isRegularFile(beta.resolve("files/onboarding.json")))
        assertContains(Files.readString(alpha.resolve("files/onboarding.json")), "alpha")
        assertContains(Files.readString(beta.resolve("files/onboarding.json")), "beta")
        assertFalse(Files.exists(outputRoot.resolve("birch-resources/locales/fr.json")))
        assertFalse(Files.exists(outputRoot.resolve("birch-resources/files/onboarding.json")))
    }

    @Test fun typeScriptFacadeMirrorsTheEsmSurface() {
        val scan = scanWith(
            strings = mapOf("welcome_message" to mapOf("en" to "Hello, %1\$s! (%2\$d pts)")),
            colors = mapOf("brand_accent" to ColorAsset("brand_accent", "#3D5AFE")),
        )
        val split = BirchWebResourcesEmitter.HybridSplit(setOf("en"), emptySet())
        val dts = BirchWebResourcesEmitter.buildTypeScriptFacade(scan, split, fallbackLocale = "en")
        assertContains(dts, "welcomeMessage(arg1: string, arg2: number): string;")
        assertContains(dts, "readonly brandAccent: string;")
        assertContains(dts, "preloadLocale(tag: string): Promise<void>;")
        assertContains(dts, "loadedLocales(): readonly string[];")
        assertContains(dts, "export declare const BirchRes: BirchRes;")
    }

    @Test fun tsFunctionNameCasingAndEscaping() {
        assertEquals("welcomeMessage", BirchWebResourcesEmitter.tsFunctionName("welcome_message"))
        assertEquals("appLogo", BirchWebResourcesEmitter.tsFunctionName("app-logo"))
        assertEquals("_2faPrompt", BirchWebResourcesEmitter.tsFunctionName("2fa_prompt"))
        assertEquals("onboardingJson", BirchWebResourcesEmitter.tsFunctionName("onboarding.json"))
    }

    @Test fun imageUrlSuffixesEncodeDarkAndDensity() {
        assertEquals(
            "images/app_logo.svg",
            BirchWebResourcesEmitter.imageUrl(ImageVariant("drawable/app_logo.svg", null, false, "svg")),
        )
        assertEquals(
            "images/night/app_logo.svg",
            BirchWebResourcesEmitter.imageUrl(ImageVariant("drawable-night/app_logo.svg", null, true, "svg")),
        )
        assertEquals(
            "images/badge-xhdpi.png",
            BirchWebResourcesEmitter.imageUrl(ImageVariant("drawable-xhdpi/badge.png", 2f, false, "png")),
        )
        assertEquals(
            "images/night/badge-xxxhdpi.png",
            BirchWebResourcesEmitter.imageUrl(ImageVariant("drawable-night-xxxhdpi/badge.png", 4f, true, "png")),
        )
    }

    @Test fun cssColorTokenCollisionFailsFast() {
        val scan = scanWith(
            colors = mapOf(
                "brand_accent" to ColorAsset("brand_accent", "#112233", null),
                "brand-accent" to ColorAsset("brand-accent", "#445566", null),
            ),
        )
        assertFailsWith<IllegalArgumentException> {
            BirchWebResourcesEmitter.buildCss(scan)
        }
    }

    @Test fun drawableLogoDarkDoesNotCollideWithDrawableNightLogo() {
        val lightDarkNamed = ImageVariant("drawable/logo-dark.png", null, false, "png")
        val nightVariant = ImageVariant("drawable-night/logo.png", null, true, "png")
        assertEquals("images/logo-dark.png", BirchWebResourcesEmitter.imageUrl(lightDarkNamed))
        assertEquals("images/night/logo.png", BirchWebResourcesEmitter.imageUrl(nightVariant))
    }

    @Test fun writeWebKotlinRespectsVisibilityAndObjectName() {
        val outDir = temporary.newFolder("web-kt").toPath()
        val scan = scanWith()
        val split = BirchWebResourcesEmitter.HybridSplit(setOf("en"), emptySet())
        BirchWebResourcesEmitter.writeWebKotlin(
            scan = scan,
            split = split,
            packageName = "com.example.web",
            objectName = "AppRes",
            fallbackLocale = "en",
            outputDirectory = outDir,
            visibility = "internal",
        )
        val generated = outDir.resolve("AppResWeb.kt")
        assertTrue(Files.isRegularFile(generated))
        val content = Files.readString(generated)
        assertContains(content, "internal object AppResWeb {")
    }
}
