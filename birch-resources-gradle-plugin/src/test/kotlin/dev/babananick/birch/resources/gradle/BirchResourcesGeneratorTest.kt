package dev.babananick.birch.resources.gradle

import dev.babananick.birch.resources.PluralCategory
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.rules.TemporaryFolder

class BirchResourcesGeneratorTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun scansBaseAndLocalizedStringsPluralsArraysWithPlaceholderValidation() {
        val root = temp.newFolder("birchResources").toPath()
        write(root.resolve("values/strings.xml"), """
            <resources>
                <string name="welcome">Hello, %1${'$'}s! (%2${'$'}d pts)</string>
                <plurals name="apples">
                    <item quantity="one">%1${'$'}d apple</item>
                    <item quantity="other">%1${'$'}d apples</item>
                </plurals>
                <string-array name="colors"><item>Red</item><item>Blue</item></string-array>
            </resources>
        """.trimIndent())
        write(root.resolve("values-fr/strings.xml"), """
            <resources>
                <string name="welcome">%2${'$'}d pts pour %1${'$'}s</string>
                <plurals name="apples">
                    <item quantity="one">%1${'$'}d pomme</item>
                    <item quantity="other">%1${'$'}d pommes</item>
                </plurals>
                <string-array name="colors"><item>Rouge</item><item>Bleu</item></string-array>
            </resources>
        """.trimIndent())
        write(root.resolve("values-fr-rCA/strings.xml"), """
            <resources><string name="welcome">%2${'$'}d pts pour %1${'$'}s, eh</string></resources>
        """.trimIndent())

        val scan = BirchResourcesGenerator.scan(root, "en")
        assertEquals("Hello, %1\$s! (%2\$d pts)", scan.strings["welcome"]?.get("en"))
        assertEquals("%2\$d pts pour %1\$s", scan.strings["welcome"]?.get("fr"))
        assertEquals("%2\$d pts pour %1\$s, eh", scan.strings["welcome"]?.get("fr-CA"))
        assertEquals(listOf("Rouge", "Bleu"), scan.stringArrays["colors"]?.get("fr"))
        assertEquals(mapOf(PluralCategory.One to "%1\$d apple", PluralCategory.Other to "%1\$d apples"), scan.plurals["apples"]?.get("en").orEmpty())
        assertEquals(emptyList<String>(), BirchResourcesGenerator.validate(scan, "en"))
    }

    @Test fun generatedKotlinContainsCatalogAndTypedDescriptorNamespaces() {
        val root = temp.newFolder("resources").toPath()
        write(root.resolve("values/strings.xml"), """
            <resources>
                <string name="app_name">Birch</string>
                <string name="welcome.user">Hello %1${'$'}s</string>
                <plurals name="apples"><item quantity="other">%1${'$'}d apples</item></plurals>
                <string-array name="colors"><item>Red</item></string-array>
            </resources>
        """.trimIndent())
        val scan = BirchResourcesGenerator.scan(root, "en")
        val kotlin = BirchResourcesGenerator.generateKotlin(scan, "com.example.shared.res", "Res")
        assertTrue(kotlin.contains("package com.example.shared.res"), kotlin)
        assertTrue(kotlin.contains("public object Res"), kotlin)
        assertTrue(kotlin.contains("public val catalog: ResourceCatalog = ResourceCatalog("), kotlin)
        assertTrue(kotlin.contains("public object string"), kotlin)
        assertTrue(
            kotlin.contains(
                "public val `app_name`: StringResource = StringResource(\"app_name\", moduleAnchor = \"com.example.shared.res\")",
            ),
            kotlin,
        )
        assertTrue(
            kotlin.contains(
                "public val `welcome_user`: StringResource = StringResource(\"welcome.user\", moduleAnchor = \"com.example.shared.res\")",
            ),
            kotlin,
        )
        assertTrue(kotlin.contains("public object plural"), kotlin)
        assertTrue(
            kotlin.contains(
                "public val `apples`: PluralResource = PluralResource(\"apples\", moduleAnchor = \"com.example.shared.res\")",
            ),
            kotlin,
        )
        assertTrue(kotlin.contains("public object stringArray"), kotlin)
        assertTrue(
            kotlin.contains(
                "public val `colors`: StringArrayResource = StringArrayResource(\"colors\", moduleAnchor = \"com.example.shared.res\")",
            ),
            kotlin,
        )
        assertTrue(kotlin.contains("""PluralCategory.Other to "%1\${'$'}d apples""""), kotlin)
        // Catalog entries are module-scoped too, so two generated modules with
        // the same key/locale can be merged without shadowing each other.
        assertTrue(
            kotlin.contains("resourceCatalogKey(\"com.example.shared.res\", \"app_name\") to mapOf("),
            kotlin,
        )
        assertTrue(
            kotlin.contains("resourceCatalogKey(\"com.example.shared.res\", \"apples\") to mapOf("),
            kotlin,
        )
        assertTrue(
            kotlin.contains("resourceCatalogKey(\"com.example.shared.res\", \"colors\") to mapOf("),
            kotlin,
        )
        assertTrue(kotlin.contains("moduleFallbacks = mapOf(\"com.example.shared.res\" to \"en\")"), kotlin)
    }

    @Test fun generatedModulesWithSameKeysAreModuleScopedAcrossLoadOrders() {
        var scanIndex = 0
        fun scanFor(body: String): BirchResourcesGenerator.ScanResult {
            val root = temp.newFolder("module-$body-${scanIndex++}").toPath()
            write(
                root.resolve("values/strings.xml"),
                "<resources>" +
                    "<string name=\"title\">$body base</string>" +
                    "<plurals name=\"items\"><item quantity=\"other\">%1${'$'}d $body items</item></plurals>" +
                    "<string-array name=\"labels\"><item>$body label</item></string-array>" +
                    "</resources>",
            )
            write(root.resolve("values-fr/strings.xml"), "<resources><string name=\"title\">$body fr</string></resources>")
            return BirchResourcesGenerator.scan(root, "en")
        }
        val alpha = BirchResourcesGenerator.generateKotlin(scanFor("alpha"), "com.example.alpha", "AlphaRes")
        val beta = BirchResourcesGenerator.generateKotlin(scanFor("beta"), "com.example.beta", "BetaRes")
        for (source in listOf(alpha, beta)) {
            assertTrue(source.contains("moduleFallbacks = mapOf("), source)
        }
        assertTrue(alpha.contains("moduleAnchor = \"com.example.alpha\""), alpha)
        assertTrue(beta.contains("moduleAnchor = \"com.example.beta\""), beta)
        assertTrue(alpha.contains("resourceCatalogKey(\"com.example.alpha\", \"title\")"), alpha)
        assertTrue(beta.contains("resourceCatalogKey(\"com.example.beta\", \"title\")"), beta)
        assertTrue(alpha.contains("resourceCatalogKey(\"com.example.alpha\", \"items\")"), alpha)
        assertTrue(alpha.contains("resourceCatalogKey(\"com.example.alpha\", \"labels\")"), alpha)
        val webAlpha = BirchWebResourcesEmitter.generateWebKotlin(
            scanFor("alpha"),
            BirchWebResourcesEmitter.HybridSplit(setOf("en"), setOf("fr")),
            "com.example.alpha",
            "AlphaRes",
            fallbackLocale = "en",
        )
        val webBeta = BirchWebResourcesEmitter.generateWebKotlin(
            scanFor("beta"),
            BirchWebResourcesEmitter.HybridSplit(setOf("en"), setOf("fr")),
            "com.example.beta",
            "BetaRes",
            fallbackLocale = "de",
        )
        assertTrue(
            webAlpha.contains(
                "BirchAsyncResources.registerLocaleChunkUrls(\"com.example.alpha\", asyncLocaleChunkUrls, \"en\")",
            ),
            webAlpha,
        )
        assertTrue(
            webBeta.contains(
                "BirchAsyncResources.registerLocaleChunkUrls(\"com.example.beta\", asyncLocaleChunkUrls, \"de\")",
            ),
            webBeta,
        )
    }

    @Test fun generatedStringFormattersCarryTypedPlaceholderSignatures() {
        val root = temp.newFolder("typed-formatters").toPath()
        write(root.resolve("values/strings.xml"), """
            <resources>
                <string name="welcome_message">Hello, %1${'$'}s! (%2${'$'}d pts)</string>
                <string name="score">%1${'$'}s scored %2${'$'}.2f points (%3${'$'}d%%)</string>
            </resources>
        """.trimIndent())
        val scan = BirchResourcesGenerator.scan(root, "en")
        val kotlin = BirchResourcesGenerator.generateKotlin(scan, "com.example.shared.res", "Res")
        assertTrue(kotlin.contains("public object strings"), kotlin)
        assertTrue(kotlin.contains("@Composable"), kotlin)
        assertTrue(kotlin.contains("public fun welcomeMessage(arg1: String, arg2: Long): String"), kotlin)
        assertTrue(kotlin.contains("stringResource(Res.string.`welcome_message`, arg1, arg2)"), kotlin)
        assertTrue(kotlin.contains("public fun score(arg1: String, arg2: Double, arg3: Long): String"), kotlin)
        assertTrue(kotlin.contains("stringResource(Res.string.`score`, arg1, arg2, arg3)"), kotlin)
    }

    @Test fun keywordResourceNamesEmitEscapedKotlinFunctions() {
        val root = temp.newFolder("keyword").toPath()
        write(root.resolve("values/strings.xml"), """
            <resources>
                <string name="when">At %1${'$'}s</string>
                <string name="object">Object</string>
            </resources>
        """.trimIndent())
        val scan = BirchResourcesGenerator.scan(root, "en")
        val kotlin = BirchResourcesGenerator.generateKotlin(scan, "com.example.shared.res", "Res")
        // `fun when()` would be a Kotlin parse error; the facade must backtick it.
        assertTrue(kotlin.contains("public fun `when`(arg1: String): String"), kotlin)
        assertTrue(kotlin.contains("public fun `object`(): String"), kotlin)
        assertTrue(kotlin.contains("stringResource(Res.string.`when`, arg1)"), kotlin)
    }

    @Test fun kotlinEscapingAndAndroidEscaping() {
        val root = temp.newFolder("escape").toPath()
        write(root.resolve("values/strings.xml"), """
            <resources><string name="x">  Hello\nWorld \'x\' &amp; "q" ${'$'}safe </string></resources>
        """.trimIndent())
        val scan = BirchResourcesGenerator.scan(root, "en")
        val value = scan.strings["x"]?.get("en").orEmpty()
        assertTrue(value.contains("Hello\nWorld"), value)
        assertTrue(value.contains("'x'"), value)
        assertTrue(value.contains("&"), value)
        val kotlin = BirchResourcesGenerator.generateKotlin(scan, "x", "Res")
        assertTrue(kotlin.contains("\\n"), kotlin)
        assertTrue(kotlin.contains("\\${'$'}safe"), kotlin)
        assertTrue(kotlin.contains("\\\""), kotlin)
    }

    @Test fun invalidLocalizedPlaceholderSignaturesFailWithDiagnostics() {
        val root = temp.newFolder("invalid").toPath()
        write(root.resolve("values/strings.xml"), """
            <resources><string name="welcome">Hello %1${'$'}s %2${'$'}d</string></resources>
        """.trimIndent())
        write(root.resolve("values-fr/strings.xml"), """
            <resources><string name="welcome">Bonjour %1${'$'}s %2${'$'}s %3${'$'}d</string></resources>
        """.trimIndent())
        write(root.resolve("values-de/strings.xml"), """
            <resources><string name="welcome">Hallo %1${'$'}s</string></resources>
        """.trimIndent())
        val scan = BirchResourcesGenerator.scan(root, "en")
        val diagnostics = BirchResourcesGenerator.validate(scan, "en")
        assertTrue(diagnostics.any { it.contains("argument 2 type mismatch") }, diagnostics.toString())
        assertTrue(diagnostics.any { it.contains("extra argument 3") }, diagnostics.toString())
        assertTrue(diagnostics.any { it.contains("missing argument 2") }, diagnostics.toString())
    }

    @Test fun invalidBasePluralSignaturesFail() {
        val root = temp.newFolder("invalid-base-plural").toPath()
        write(root.resolve("values/strings.xml"), """
            <resources><plurals name="apples"><item quantity="one">%1${'$'}s apple</item><item quantity="other">%1${'$'}d apples</item></plurals></resources>
        """.trimIndent())
        val scan = BirchResourcesGenerator.scan(root, "en")
        val diagnostics = BirchResourcesGenerator.validate(scan, "en")
        assertTrue(diagnostics.any { it.contains("plural one") && it.contains("mismatch") }, diagnostics.toString())
    }

    @Test fun invalidPluralSignaturesAndConflictsFail() {
        val root = temp.newFolder("invalid-plural").toPath()
        write(root.resolve("values/strings.xml"), """
            <resources><plurals name="apples"><item quantity="one">%1${'$'}d apple</item><item quantity="other">%1${'$'}d apples</item></plurals></resources>
        """.trimIndent())
        write(root.resolve("values-fr/strings.xml"), """
            <resources><plurals name="apples"><item quantity="one">%1${'$'}s pomme</item><item quantity="other">%1${'$'}d pommes</item></plurals></resources>
        """.trimIndent())
        val scan = BirchResourcesGenerator.scan(root, "en")
        val diagnostics = BirchResourcesGenerator.validate(scan, "en")
        assertTrue(diagnostics.any { it.contains("plural one") && it.contains("mismatch") }, diagnostics.toString())
    }

    @Test fun localeQualifierNormalizationAndUnsupportedQualifiers() {
        assertEquals("fr-CA", BirchResourcesGenerator.localeFromValuesDirectory("values-fr-rCA"))
        assertEquals("zh-TW", BirchResourcesGenerator.localeFromValuesDirectory("values-zh-rTW"))
        assertEquals("zh-Hans", BirchResourcesGenerator.localeFromValuesDirectory("values-zh-Hans"))
        assertEquals("sr-Latn", BirchResourcesGenerator.localeFromValuesDirectory("values-b+sr+Latn"))
        assertEquals("sr-Latn-RS", BirchResourcesGenerator.localeFromValuesDirectory("values-b+sr+Latn+RS"))
        assertFailsWith<IllegalArgumentException> { BirchResourcesGenerator.localeFromValuesDirectory("values-night") }
        assertFailsWith<IllegalArgumentException> { BirchResourcesGenerator.localeFromValuesDirectory("values-xhdpi") }
        assertFailsWith<IllegalArgumentException> { BirchResourcesGenerator.localeFromValuesDirectory("values-sw600dp") }
        assertFailsWith<IllegalArgumentException> { BirchResourcesGenerator.localeFromValuesDirectory("values-land") }
    }

    @Test fun colorAliasesResolveIndependentlyPerTheme() {
        val root = temp.newFolder("color-aliases").toPath()
        write(
            root.resolve("values/colors.xml"),
            "<resources><color name=\"brand\">#112233</color><color name=\"accent\">@color/brand</color></resources>",
        )
        write(
            root.resolve("values-night/colors.xml"),
            "<resources><color name=\"brand\">#445566</color><color name=\"accent\">@color/brand</color></resources>",
        )
        val diagnostics = mutableListOf<String>()
        val scan = BirchResourcesGenerator.scan(root, "en", diagnostics)
        val accent = scan.colors.getValue("accent")
        // A dark alias used to clobber the light one (and vice versa) because
        // aliases were tracked in a single name-keyed map.
        assertEquals("#112233", accent.light)
        assertEquals("#445566", accent.dark)
        assertTrue(diagnostics.isEmpty(), diagnostics.toString())
    }

    @Test fun generatedCatalogDataWiresNativeMediaCatalogAcrossAllBackends() {
        val root = temp.newFolder("media-backends").toPath()
        write(root.resolve("values/strings.xml"), "<resources><string name=\"title\">Demo</string></resources>")
        write(root.resolve("values/colors.xml"), "<resources><color name=\"accent\">#3D5AFE</color></resources>")
        write(root.resolve("values-night/colors.xml"), "<resources><color name=\"accent\">#82B1FF</color></resources>")
        Files.createDirectories(root.resolve("drawable"))
        Files.createDirectories(root.resolve("drawable-night"))
        Files.createDirectories(root.resolve("drawable-xhdpi"))
        Files.createDirectories(root.resolve("drawable-night-xhdpi"))
        Files.createDirectories(root.resolve("font"))
        Files.write(root.resolve("drawable/hero.webp"), byteArrayOf(1, 2, 3))
        Files.write(root.resolve("drawable/badge.png"), byteArrayOf(4, 5))
        Files.write(root.resolve("drawable-night/badge.png"), byteArrayOf(6, 7))
        Files.write(root.resolve("drawable/icon.png"), byteArrayOf(8))
        Files.write(root.resolve("drawable-xhdpi/icon.png"), byteArrayOf(9))
        Files.write(root.resolve("drawable-night-xhdpi/icon.png"), byteArrayOf(10))
        Files.write(root.resolve("font/body.ttf"), byteArrayOf(11))

        val scan = BirchResourcesGenerator.scan(root, "en")
        val expectKt = BirchResourcesGenerator.generateKotlin(
            scan,
            packageName = "com.example.res",
            objectName = "DemoRes",
            visibility = "public",
            fallbackLocale = "en",
            catalogDataObjectName = "DemoResCatalogData",
        )
        assertTrue(expectKt.contains("public val mediaCatalog: ResourceMediaCatalog"), expectKt)
        assertTrue(expectKt.contains("DemoResCatalogData.mediaCatalog"), expectKt)

        val webKt = BirchResourcesGenerator.generateCatalogData(
            scan, "com.example.res", "DemoResCatalogData", "en", null,
            mediaBackend = BirchResourcesGenerator.MediaBackend.Web,
            resObjectName = "DemoRes",
        )
        assertTrue(webKt.contains("DemoResWeb.registerRuntimeResources()"), webKt)
        assertTrue(webKt.contains("resourceCatalogKey(\"com.example.res\", \"hero\")"), webKt)
        assertTrue(webKt.contains("ImageSource.PlatformHandle(\"birch-resources/images/hero.webp\")"), webKt)
        assertTrue(webKt.contains("ImageSource.PlatformHandle(\"birch-resources/images/night/badge.png\")"), webKt)
        assertTrue(webKt.contains("densityImages = mapOf("), webKt)
        assertTrue(webKt.contains("2.0f to ImageSource.PlatformHandle(\"birch-resources/images/icon-xhdpi.png\")"), webKt)
        assertTrue(webKt.contains("FontSource.Named(\"body\")"), webKt)

        val androidKt = BirchResourcesGenerator.generateCatalogData(
            scan, "com.example.res", "DemoResCatalogData", "en", null,
            mediaBackend = BirchResourcesGenerator.MediaBackend.Android,
            resObjectName = "DemoRes",
            androidNamespace = "com.example.android",
            androidResourcesEnabled = true,
        )
        assertTrue(androidKt.contains("import com.example.android.R as AndroidR"), androidKt)
        assertTrue(androidKt.contains("ImageSource.PlatformHandle(AndroidR.drawable.hero)"), androidKt)
        assertTrue(androidKt.contains("AndroidDrawableHandle(AndroidR.drawable.badge, darkMode = false)"), androidKt)
        assertTrue(androidKt.contains("AndroidDrawableHandle(AndroidR.drawable.badge, darkMode = true)"), androidKt)
        assertTrue(androidKt.contains("FontSource.PlatformHandle(AndroidR.font.body)"), androidKt)

        val iosKt = BirchResourcesGenerator.generateCatalogData(
            scan, "com.example.res", "DemoResCatalogData", "en", null,
            mediaBackend = BirchResourcesGenerator.MediaBackend.Ios,
            resObjectName = "DemoRes",
        )
        assertTrue(iosKt.contains("DemoRes.image.`badge`.toUIImage(darkMode = false)"), iosKt)
        assertTrue(iosKt.contains("DemoRes.image.`badge`.toUIImage(darkMode = true)"), iosKt)
        assertTrue(iosKt.contains("DemoResApple.fontFamily(DemoRes.font.`body`)"), iosKt)

        val desktopKt = BirchResourcesGenerator.generateCatalogData(
            scan, "com.example.res", "DemoResCatalogData", "en", null,
            mediaBackend = BirchResourcesGenerator.MediaBackend.Desktop,
            resObjectName = "DemoRes",
        )
        assertTrue(desktopKt.contains("BirchDesktopFileResources.ensureFileBackendRegistered()"), desktopKt)
        assertTrue(desktopKt.contains("resolveAssetPath(\"images/hero.webp\")"), desktopKt)
        assertTrue(desktopKt.contains("resolveAssetPath(\"images/badge_night.png\")"), desktopKt)
        assertTrue(desktopKt.contains("resolveAssetPath(\"images/icon_2_0x.png\")"), desktopKt)
        assertTrue(desktopKt.contains("FontSource.FilePath("), desktopKt)

        val jvmKt = BirchResourcesGenerator.generateCatalogData(
            scan, "com.example.res", "DemoResCatalogData", "en", null,
            mediaBackend = BirchResourcesGenerator.MediaBackend.Jvm,
            resObjectName = "DemoRes",
        )
        assertTrue(jvmKt.contains("birch-resources/com/example/res/drawable/hero.webp"), jvmKt)
        assertTrue(jvmKt.contains("birch-resources/com/example/res/drawable-night/badge.png"), jvmKt)
        assertTrue(jvmKt.contains("FontSource.Bytes("), jvmKt)
    }

    @Test
    fun `unescapeAndroid handles backslashes quotes whitespace and unicode`() {
        assertEquals("C:\\new", BirchResourcesGenerator.unescapeAndroid("C:\\\\new"))
        assertEquals("\"Hi\"", BirchResourcesGenerator.unescapeAndroid("\\\"Hi\\\""))
        assertEquals("  padded  ", BirchResourcesGenerator.unescapeAndroid("\"  padded  \""))
        assertEquals("A", BirchResourcesGenerator.unescapeAndroid("\\u0041"))
    }

    @Test
    fun `validate rejects invalid placeholders in base-only strings xml`() {
        val root = Files.createTempDirectory("birch-res-invalid-ph")
        write(root.resolve("values/strings.xml"), """<resources><string name="bad">Hello %</string></resources>""")
        val scan = BirchResourcesGenerator.scan(root, "en")
        val diagnostics = BirchResourcesGenerator.validate(scan, "en")
        assertTrue(diagnostics.isNotEmpty(), "Expected placeholder diagnostic for base-only strings.xml")
    }

    @Test
    fun `localeFromValuesDirectory rejects non-locale qualifiers and maps legacy codes`() {
        assertFailsWith<IllegalArgumentException> {
            BirchResourcesGenerator.localeFromValuesDirectory("values-v31")
        }
        assertFailsWith<IllegalArgumentException> {
            BirchResourcesGenerator.localeFromValuesDirectory("values-ldrtl")
        }
        assertEquals("id", BirchResourcesGenerator.localeFromValuesDirectory("values-in"))
        assertEquals("he", BirchResourcesGenerator.localeFromValuesDirectory("values-iw"))
        assertEquals("yi", BirchResourcesGenerator.localeFromValuesDirectory("values-ji"))
    }

    @Test
    fun `validateGeneratorConfig rejects invalid packageName objectName and visibility`() {
        val root = Files.createTempDirectory("birch-res-cfg")
        write(root.resolve("values/strings.xml"), """<resources><string name="app_name">App</string></resources>""")
        val scan = BirchResourcesGenerator.scan(root, "en")

        assertFailsWith<IllegalArgumentException> {
            BirchResourcesGenerator.generateKotlin(scan, "123.invalid", "Res", "public", "en", null)
        }
        assertFailsWith<IllegalArgumentException> {
            BirchResourcesGenerator.generateKotlin(scan, "com.example", "123Invalid", "public", "en", null)
        }
        assertFailsWith<IllegalArgumentException> {
            BirchResourcesGenerator.generateKotlin(scan, "com.example", "Res", "private", "en", null)
        }
        assertFailsWith<IllegalArgumentException> {
            BirchResourcesGenerator.generateCatalogData(scan, "bad-pkg", "ResCatalogData", "en", null)
        }
    }

    @Test
    fun `scanColors resolves chained aliases detects cycles and reports duplicates`() {
        val root = Files.createTempDirectory("birch-res-colors")
        write(
            root.resolve("values/colors.xml"),
            """
            <resources>
                <color name="base">#FF112233</color>
                <color name="alias1">@color/base</color>
                <color name="alias2">@color/alias1</color>
            </resources>
            """.trimIndent(),
        )
        val okDiagnostics = mutableListOf<String>()
        val ok = BirchResourceAssetScan.scanColors(root, okDiagnostics)
        assertTrue(okDiagnostics.isEmpty(), okDiagnostics.toString())
        assertEquals(ok.getValue("base").light, ok.getValue("alias2").light)

        val cycleRoot = Files.createTempDirectory("birch-res-color-cycle")
        write(
            cycleRoot.resolve("values/colors.xml"),
            """
            <resources>
                <color name="a">@color/b</color>
                <color name="b">@color/a</color>
                <color name="dup">#FF000000</color>
                <color name="dup">#FFFFFFFF</color>
            </resources>
            """.trimIndent(),
        )
        val badDiagnostics = mutableListOf<String>()
        BirchResourceAssetScan.scanColors(cycleRoot, badDiagnostics)
        assertTrue(badDiagnostics.any { it.contains("Cyclic", ignoreCase = true) }, badDiagnostics.toString())
        assertTrue(badDiagnostics.any { it.contains("duplicate", ignoreCase = true) || it.contains("dup") }, badDiagnostics.toString())
    }

    @Test
    fun `androidResTask normalizes qualifiers and rejects multi-dot filenames`() {
        val project = org.gradle.testfixtures.ProjectBuilder.builder().build()
        val task = project.tasks.register("genRes", GenerateBirchResourcesAndroidResTask::class.java).get()

        val inputOk = Files.createTempDirectory("birch-android-res-in")
        val outOk = Files.createTempDirectory("birch-android-res-out")
        write(inputOk.resolve("drawable-xhdpi-night/icon.png"), "png")
        task.inputDir.set(inputOk.toFile())
        task.outputDir.set(outOk.toFile())
        task.fallbackLocale.set("en")
        task.generate()
        assertTrue(Files.isRegularFile(outOk.resolve("drawable-night-xhdpi/icon.png")))

        val inputBad = Files.createTempDirectory("birch-android-res-bad")
        write(inputBad.resolve("drawable/foo.bar.png"), "png")
        task.inputDir.set(inputBad.toFile())
        assertFailsWith<java.io.IOException> {
            task.generate()
        }
    }

    private fun write(path: Path, contents: String) {
        path.parent.createDirectories()
        Files.writeString(path, contents, StandardCharsets.UTF_8)
    }
}
