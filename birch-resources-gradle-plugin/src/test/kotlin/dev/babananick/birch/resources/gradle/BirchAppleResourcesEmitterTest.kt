package dev.babananick.birch.resources.gradle

import dev.babananick.birch.resources.PluralCategory
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class BirchAppleResourcesEmitterTest {

    private fun scanWith(
        strings: Map<String, Map<String, String>> = emptyMap(),
        plurals: Map<String, Map<String, Map<PluralCategory, String>>> = emptyMap(),
        colors: Map<String, ColorAsset> = emptyMap(),
        images: Map<String, ImageAsset> = emptyMap(),
        fonts: Map<String, FontAsset> = emptyMap(),
        files: Map<String, FileAsset> = emptyMap(),
    ): BirchResourcesGenerator.ScanResult {
        val scan = BirchResourcesGenerator.ScanResult.empty()
        for ((key, translations) in strings) scan.strings[key] = translations.toMutableMap()
        for ((key, locales) in plurals) {
            scan.plurals[key] = locales.mapValues { (_, categories) -> categories.toMutableMap() }.toMutableMap()
        }
        scan.colors.putAll(colors)
        scan.images.putAll(images)
        scan.fonts.putAll(fonts)
        scan.files.putAll(files)
        return scan
    }

    // ---------- Format specifier translation ----------

    @Test fun appleTemplateTranslatesSpecifiersAndKeepsPrecision() {
        assertEquals("Hello, %1\$@! (%2\$lld pts)", BirchAppleResourcesEmitter.appleTemplate("Hello, %1\$s! (%2\$d pts)"))
        assertEquals("Total: %1$.2f", BirchAppleResourcesEmitter.appleTemplate("Total: %1\$.2f"))
        assertEquals("100%% ready", BirchAppleResourcesEmitter.appleTemplate("100%% ready"))
        assertEquals("%1\$@ and %2\$lld", BirchAppleResourcesEmitter.appleTemplate("%s and %d"))
        assertEquals("plain", BirchAppleResourcesEmitter.appleTemplate("plain"))
    }

    @Test fun stringsFileEscapesKeysAndValues() {
        val body = BirchAppleResourcesEmitter.buildStringsFileBody(
            mapOf("greeting" to "Say \"hi\"\ntab\tend", "quote_key" to "50%% off"),
        )
        assertContains(body, "\"greeting\" = \"Say \\\"hi\\\"\\ntab\\tend\";")
        assertContains(body, "\"quote_key\" = \"50%% off\";")
    }

    // ---------- .stringsdict ----------

    @Test fun stringsdictEncodesPluralVariablesAndCategories() {
        val xml = BirchAppleResourcesEmitter.buildStringsDictXml(
            mapOf("apples" to mapOf("one" to "%1\$d apple", "other" to "%1\$d apples")),
        )
        assertContains(xml, "<key>apples</key>")
        assertContains(xml, "<key>NSStringLocalizedFormatKey</key>\n    <string>%#@apples@</string>")
        assertContains(xml, "<key>apples</key>\n    <dict>")
        assertContains(xml, "<string>NSStringPluralRuleType</string>")
        assertContains(xml, "<string>lld</string>")
        assertContains(xml, "<key>one</key>\n      <string>%1\$lld apple</string>")
        assertContains(xml, "<key>other</key>\n      <string>%1\$lld apples</string>")
        assertFalse(xml.contains("<key>zero</key>"), "only provided categories are emitted")
    }

    @Test fun stringsdictKeepsFullTemplateInCategoriesForMixedPlaceholders() {
        val xml = BirchAppleResourcesEmitter.buildStringsDictXml(
            mapOf("basket" to mapOf("other" to "%1\$s has %2\$d items")),
        )
        // The variable is the whole format key; category strings keep the full
        // translated template so mixed string/count placeholders resolve by
        // explicit argument index.
        assertContains(xml, "<key>NSStringLocalizedFormatKey</key>\n    <string>%#@basket@</string>")
        assertContains(xml, "<key>other</key>\n      <string>%1\$@ has %2\$lld items</string>")
    }

    @Test fun stringsdictEscapesXmlAndCoversEveryCategory() {
        val xml = BirchAppleResourcesEmitter.buildStringsDictXml(
            mapOf("fruits<1>" to mapOf(PluralCategory.Other.name.lowercase() to "%d & more")),
        )
        assertContains(xml, "<key>fruits&lt;1&gt;</key>")
        assertContains(xml, "<string>%1\$lld &amp; more</string>")
        assertEquals("items", BirchAppleResourcesEmitter.pluralVariableName("!!!"))
        assertEquals("fruits_1_", BirchAppleResourcesEmitter.pluralVariableName("fruits<1>"))
    }

    // ---------- Assets.xcassets ----------

    @Test fun colorsetEmitsLightDarkSrgbComponents() {
        val json = BirchAppleResourcesEmitter.buildColorsetJson(
            ColorAsset("brand_accent", light = "#3D5AFE", dark = "#7C93FF"),
        )
        assertContains(json, "\"colors\" : [ {")
        assertContains(json, "\"color-space\" : \"srgb\"")
        // #3D5AFE → r=0x3D/255=0.239216, g=0x5A/255=0.352941, b=0xFE/255=0.996078
        assertContains(json, "\"red\" : \"0.239216\"")
        assertContains(json, "\"green\" : \"0.352941\"")
        assertContains(json, "\"blue\" : \"0.996078\"")
        assertContains(json, "\"alpha\" : \"1.000000\"")
        assertContains(json, "\"appearance\" : \"luminosity\"")
        assertContains(json, "\"value\" : \"dark\"")
        assertContains(json, "\"idiom\" : \"universal\"")
    }

    @Test fun colorComponentsRoundTripAndAlpha() {
        assertEquals(
            BirchAppleResourcesEmitter.SrgbComponents("1.000000", "0.239216", "0.352941", "0.996078"),
            BirchAppleResourcesEmitter.colorComponents("#3D5AFE"),
        )
        val alpha = BirchAppleResourcesEmitter.colorComponents("#80FFFFFF")
        assertEquals("0.501961", alpha.alpha)
        assertEquals("1.000000", alpha.red)
        assertEquals("#FFFFFF", BirchResourceAssetScan.normalizeColor("#ffffffff"))
    }

    @Test fun imagesetMapsDensitiesDarkAndVectorPreservation() {
        val asset = ImageAsset(
            "app_logo",
            variants = listOf(
                ImageVariant("drawable/app_logo.svg", density = null, dark = false, extension = "svg"),
                ImageVariant("drawable-night/app_logo.svg", density = null, dark = true, extension = "svg"),
                ImageVariant("drawable/badge.png", density = 1f, dark = false, extension = "png"),
                ImageVariant("drawable-xhdpi/badge.png", density = 2f, dark = false, extension = "png"),
                ImageVariant("drawable-xxxhdpi/badge.png", density = 4f, dark = false, extension = "png"),
            ),
        )
        val (json, referenced) = BirchAppleResourcesEmitter.buildImagesetJson(asset)
        assertTrue(vectorEntries(referenced).contains("app_logo.svg"))
        assertContains(json, "\"preserves-vector-representation\" : true")
        assertContains(json, "\"scale\" : \"2x\"")
        assertContains(json, "\"scale\" : \"3x\"")
        assertContains(json, "\"appearance\" : \"luminosity\"")
        // 4x density maps to the nearest Apple scale (3x) and hdpi (1.5x) collapses to 1x.
        assertEquals(setOf("1x", "2x", "3x"), referenced.mapNotNull { BirchAppleResourcesEmitter.appleScale(it.density) }.toSet())
        assertEquals(null, BirchAppleResourcesEmitter.appleScale(null))
    }

    private fun vectorEntries(referenced: List<ImageVariant>): List<String> =
        referenced.map { BirchAppleResourcesEmitter.imagesetVariantFileName(it) }

    // ---------- Bundle + manifest ----------

    @Test fun bundleWritesLprojManifestAssetsFontsAndFiles() {
        val scan = scanWith(
            strings = mapOf(
                "app_name" to mapOf("en" to "Birch", "fr" to "Bouleau"),
                "welcome_message" to mapOf("en" to "Hello, %1\$s! (%2\$d pts)"),
            ),
            plurals = mapOf("apples" to mapOf("en" to mapOf(PluralCategory.One to "%1\$d apple", PluralCategory.Other to "%1\$d apples"))),
            colors = mapOf("brand_accent" to ColorAsset("brand_accent", "#3D5AFE", "#7C93FF")),
            images = mapOf("app_logo" to ImageAsset("app_logo", listOf(ImageVariant("drawable/app_logo.svg", null, false, "svg")))),
            fonts = mapOf("inter_semibold" to FontAsset("inter_semibold", "font/inter_semibold.ttf", "ttf")),
            files = mapOf("onboarding.json" to FileAsset("onboarding.json", "files/onboarding.json")),
        )
        val temp = kotlin.io.path.createTempDirectory("apple-bundle")
        try {
            val root = temp.resolve("src")
            java.nio.file.Files.createDirectories(root)
            // Materialize inputs the emitter copies from.
            root.resolve("drawable/app_logo.svg").toFile().apply { parentFile.mkdirs() }.writeText("<svg/>")
            root.resolve("font/inter_semibold.ttf").toFile().apply { parentFile.mkdirs() }.writeBytes(byteArrayOf(1))
            root.resolve("files/onboarding.json").toFile().apply { parentFile.mkdirs() }.writeText("{}")

            val options = BirchAppleResourcesEmitter.AppleOptions("SharedUiResources", emitSwiftFacade = true, minDeploymentTarget = "15.0")
            val bundle = BirchAppleResourcesEmitter.writeBundle(scan, options, "en", root, temp.resolve("out"))

            assertTrue(bundle.toFile().isDirectory)
            assertEquals("SharedUiResources.bundle", bundle.fileName.toString())

            val strings = bundle.resolve("en.lproj/Localizable.strings").toFile().readText()
            assertContains(strings, "\"app_name\" = \"Birch\";")
            val fr = bundle.resolve("fr.lproj/Localizable.strings").toFile().readText()
            assertContains(fr, "\"app_name\" = \"Bouleau\";")
            val dict = bundle.resolve("en.lproj/Localizable.stringsdict").toFile().readText()
            assertContains(dict, "NSStringPluralRuleType")
            assertFalse(bundle.resolve("fr.lproj/Localizable.stringsdict").toFile().exists(), "fr ships no plurals")

            assertTrue(bundle.resolve("Assets.xcassets/Contents.json").toFile().isFile)
            assertTrue(bundle.resolve("Assets.xcassets/Colors/Contents.json").toFile().isFile)
            assertTrue(bundle.resolve("Assets.xcassets/Colors/brand_accent.colorset/Contents.json").toFile().isFile)
            assertTrue(bundle.resolve("Assets.xcassets/Images/app_logo.imageset/Contents.json").toFile().isFile)
            assertTrue(bundle.resolve("Assets.xcassets/Images/app_logo.imageset/app_logo.svg").toFile().isFile)
            assertTrue(bundle.resolve("fonts/inter_semibold.ttf").toFile().isFile)
            assertTrue(bundle.resolve("files/onboarding.json").toFile().isFile)

            val manifest = bundle.resolve("birch-resources.json").toFile().readText()
            assertContains(manifest, "\"bundleName\":\"SharedUiResources\"")
            assertContains(manifest, "\"fallbackLocale\":\"en\"")
            assertContains(manifest, "\"locales\":[\"en\",\"fr\"]")
        } finally {
            temp.toFile().deleteRecursively()
        }
    }

    // ---------- Swift facade ----------

    @Test fun swiftFacadeContainsBundleDiscoveryAndTypedFormatters() {
        val scan = scanWith(
            strings = mapOf("welcome_message" to mapOf("en" to "Hello, %1\$s! (%2\$d pts)")),
            colors = mapOf("brand_accent" to ColorAsset("brand_accent", "#3D5AFE", "#7C93FF")),
            images = mapOf("app_logo" to ImageAsset("app_logo", listOf(ImageVariant("drawable/app_logo.svg", null, false, "svg")))),
            fonts = mapOf("inter_semibold" to FontAsset("inter_semibold", "font/inter_semibold.ttf", "ttf")),
            files = mapOf("onboarding.json" to FileAsset("onboarding.json", "files/onboarding.json")),
        )
        val options = BirchAppleResourcesEmitter.AppleOptions("SharedUiResources", true, "15.0")
        val swift = BirchAppleResourcesEmitter.buildSwiftFacade(scan, options, "en")

        assertContains(swift, "public enum SharedUiRes {")
        assertContains(swift, "Bundle(for: type(of: BundleBundleAnchor()))")
        assertContains(swift, "XCODE_RUNNING_FOR_PREVIEWS")
        assertContains(swift, "public static func welcomeMessage(_ arg1: String, _ arg2: Int64) -> String {")
        assertContains(swift, "NSLocalizedString(\"welcome_message\", tableName: \"Localizable\", bundle: SharedUiRes.bundle")
        assertContains(swift, "String(format: template, arguments: [arg1, arg2] as [CVarArg])")
        assertContains(swift, "public static var brandAccent: ColorValue { ColorValue(name: \"brand_accent\", bundle: SharedUiRes.bundle) }")
        assertContains(swift, "public static var appLogo: ImageValue { ImageValue(name: \"app_logo\", bundle: SharedUiRes.bundle) }")
        assertContains(swift, "public static func interSemibold(size: CGFloat) -> SwiftUI.Font {")
        assertContains(swift, "CTFontManagerRegisterFontsForURL(url as CFURL, .process, nil)")
        assertContains(swift, "CTFontManagerCreateFontDescriptorsFromURL(url as CFURL) as? [CTFontDescriptor]")
        assertContains(swift, "kCTFontNameAttribute")
        assertContains(swift, "#if canImport(UIKit)")
        assertContains(swift, "public var uiColor: UIColor? { UIColor(named: name, in: bundle, compatibleWith: nil) }")
        assertContains(swift, "#elseif canImport(AppKit)")
        assertContains(swift, "public var nsImage: NSImage? { bundle.image(forResource: name) }")
        assertContains(swift, "public static func onboardingJsonUrl() -> URL? {")
        assertContains(swift, "public static let availableLocales: [String] = [\"en\"]")
    }

    @Test fun swiftFacadeEscapesAndSkipsEmptySections() {
        val scan = scanWith(strings = mapOf("greeting" to mapOf("en" to "He said \"hi\" \\ done")))
        val options = BirchAppleResourcesEmitter.AppleOptions("Res", true, "15.0")
        val swift = BirchAppleResourcesEmitter.buildSwiftFacade(scan, options, "en")
        assertContains(swift, "value: \"He said \\\"hi\\\" \\\\ done\"")
        assertFalse(swift.contains("public enum Colors {"))
        assertFalse(swift.contains("public enum Images {"))
        assertFalse(swift.contains("public enum Fonts {"))
        assertFalse(swift.contains("public enum Files {"))
    }

    @Test fun swiftNamesEscapeKeywordsAndPascalCase() {
        assertEquals("`default`", BirchAppleResourcesEmitter.swiftFunctionName("default"))
        assertEquals("welcomeMessage", BirchAppleResourcesEmitter.swiftFunctionName("welcome_message"))
        assertEquals("SharedUiRes", BirchAppleResourcesEmitter.swiftFacadeName(BirchAppleResourcesEmitter.AppleOptions("SharedUiResources", true, "15.0")))
        assertEquals("ResRes", BirchAppleResourcesEmitter.swiftFacadeName(BirchAppleResourcesEmitter.AppleOptions("Res", true, "15.0")))
    }

    // ---------- Generated Kotlin ----------

    @Test fun appleKotlinWiresBundleHandlesAndFileReader() {
        val scan = scanWith(
            strings = mapOf("welcome_message" to mapOf("en" to "Hello, %1\$s!")),
            colors = mapOf("brand_accent" to ColorAsset("brand_accent", "#3D5AFE")),
            images = mapOf("app_logo" to ImageAsset("app_logo", listOf(ImageVariant("drawable/app_logo.svg", null, false, "svg")))),
            fonts = mapOf("inter_semibold" to FontAsset("inter_semibold", "font/inter_semibold.ttf", "ttf")),
            files = mapOf("onboarding.json" to FileAsset("onboarding.json", "files/onboarding.json")),
        )
        val options = BirchAppleResourcesEmitter.AppleOptions("SharedUiResources", true, "15.0")
        val apple = BirchAppleResourcesEmitter.generateAppleKotlin(scan, "com.example.res", "Res", options, "en")

        assertContains(apple, "public object ResApple {")
        assertContains(apple, "BirchAppleBundleLocator.locate(bundleName)")
        assertContains(apple, "bundle.localizedStringForKey(resource.key, resource.key, \"Localizable\")")
        assertContains(apple, "forLocalization = languageTag")
        assertContains(apple, "BirchAppleFontRegistry.registerBundleFonts(bundle, \"fonts\", fontFileNames)")
        assertContains(apple, "nativeFileReader { resource -> fileBytes(resource) }")
        assertContains(apple, "\"app_logo\" to \"app_logo\"")
        assertContains(apple, "\"brand_accent\" to \"brand_accent\"")
        assertContains(apple, "\"inter_semibold\" to \"inter_semibold.ttf\"")

        val ios = BirchAppleResourcesEmitter.generateIosKotlin(scan, "com.example.res", "Res")
        assertContains(ios, "UIImage.imageNamed(ResApple.imageAssetName(this), inBundle = ResApple.bundle, compatibleWithTraitCollection = null)")
        assertContains(ios, "UITraitCollection.traitCollectionWithUserInterfaceStyle(style)")
        assertContains(ios, "compatibleWithTraitCollection = traits)")
        assertFalse(ios.contains("resolvedColorWithTraitCollection"), "iOS 13+ APIs must not gate generated code")
        assertContains(ios, "UIFont.fontWithName(family, size)")

        val macos = BirchAppleResourcesEmitter.generateMacosKotlin(scan, "com.example.res", "Res")
        assertContains(macos, "NSColor.Companion.colorNamed(ResApple.colorAssetName(this), bundle = ResApple.bundle)")
        assertContains(macos, "NSFont.fontWithName(family, size)")
        assertFalse(macos.contains("imageForResource"), "NSBundle AppKit-category extensions do not resolve in K/N bindings")
    }

    @Test fun actoolArgumentsMatchAppleCli() {
        assertEquals(
            listOf(
                "actool",
                "--compile", "/bundle",
                "--platform", "iphonesimulator",
                "--minimum-deployment-target", "15.0",
                "--output-partial-info-plist", "/tmp/partial.plist",
                "--output-format", "human-readable-text",
                "/bundle/Assets.xcassets",
            ),
            BirchAppleResourcesEmitter.actoolArguments(
                platform = "iphonesimulator",
                minDeploymentTarget = "15.0",
                assetCatalogPath = "/bundle/Assets.xcassets",
                outputDirectory = "/bundle",
                partialInfoPlistPath = "/tmp/partial.plist",
            ),
        )
    }

    @Test fun defaultAppleBundleNameIsModuleDerivedPascalCase() {
        assertEquals("SharedUiResources", BirchResourcesPlugin.defaultAppleBundleName("shared-ui"))
        assertEquals("BirchResources", BirchResourcesPlugin.defaultAppleBundleName("birch"))
        assertEquals("App2Resources", BirchResourcesPlugin.defaultAppleBundleName("app2"))
    }

    @Test fun resourceLocalesIncludeBaseAndLocalizedLocales() {
        val scan = scanWith(
            strings = mapOf("greeting" to mapOf("en" to "Hello", "fr" to "Salut")),
            plurals = mapOf("apples" to mapOf("de" to mapOf(PluralCategory.Other to "%d"))),
        )
        assertEquals(setOf("en", "fr", "de"), BirchAppleResourcesEmitter.resourceLocales(scan, "en"))
    }

    @Test fun pluralsForLocaleLowercasesCategoriesAndReturnsNullWhenAbsent() {
        val scan = scanWith(
            plurals = mapOf(
                "apples" to mapOf(
                    "en" to mapOf(PluralCategory.One to "%1\$d apple", PluralCategory.Other to "%1\$d apples"),
                ),
            ),
        )
        val plurals = assertNotNull(BirchAppleResourcesEmitter.pluralsForLocale(scan, "en"))
        assertEquals(setOf("one", "other"), plurals.getValue("apples").keys)
        assertEquals(null, BirchAppleResourcesEmitter.pluralsForLocale(scan, "fr"))
    }

    @Test fun nestedFilesWithDotsAndExtensionlessWorkInKotlinAndSwift() {
        val scan = scanWith(
            files = mapOf(
                "v1.0/nested/README" to FileAsset(key = "v1.0/nested/README", relativePath = "files/v1.0/nested/README"),
                "v1.0/nested/config.json" to FileAsset(key = "v1.0/nested/config.json", relativePath = "files/v1.0/nested/config.json"),
            ),
        )
        val options = BirchAppleResourcesEmitter.AppleOptions(bundleName = "AppResources", emitSwiftFacade = true, minDeploymentTarget = "15.0")
        val kotlin = BirchAppleResourcesEmitter.generateAppleKotlin(scan, "dev.test", "Res", options, "en")
        assertTrue(kotlin.contains("substringBeforeLast('/', missingDelimiterValue = \"\")"))
        assertTrue(kotlin.contains("if (dirPart.isEmpty()) \"files\" else \"files/\$dirPart\""))
        assertTrue(kotlin.contains("if ('.' in fileName) fileName.substringAfterLast('.') else null"))

        val swift = BirchAppleResourcesEmitter.buildSwiftFacade(scan, options, "en")
        assertTrue(swift.contains("forResource: \"README\", withExtension: nil, subdirectory: \"files/v1.0/nested\""))
        assertTrue(swift.contains("forResource: \"config\", withExtension: \"json\", subdirectory: \"files/v1.0/nested\""))
    }

    @Test fun swiftFacadeHandlesKeywordsPercentZeroArgLockScopedTypesAndPlurals() {
        val scan = scanWith(
            strings = mapOf("discount" to mapOf("en" to "Save 50%%")),
            plurals = mapOf(
                "items" to mapOf("en" to mapOf(PluralCategory.One to "%1\$d item", PluralCategory.Other to "%1\$d items")),
            ),
            colors = mapOf("accent" to ColorAsset(key = "accent", light = "#ff112233", dark = null)),
            fonts = mapOf("default" to FontAsset(key = "default", relativePath = "fonts/inter.v2.ttf", extension = "ttf")),
            files = mapOf("default" to FileAsset(key = "default", relativePath = "files/default.json")),
        )
        val options = BirchAppleResourcesEmitter.AppleOptions(bundleName = "AppResources", emitSwiftFacade = true, minDeploymentTarget = "15.0")
        val swift = BirchAppleResourcesEmitter.buildSwiftFacade(scan, options, "en")

        assertTrue(swift.contains("return template.replacingOccurrences(of: \"%%\", with: \"%\")"))
        assertTrue(swift.contains("public enum Plurals {"))
        assertTrue(swift.contains("String.localizedStringWithFormat(format, arg1)"))
        assertTrue(swift.contains("public static func `default`(size: CGFloat)"))
        assertTrue(swift.contains("public static func defaultUIFont(size: CGFloat)"))
        assertTrue(swift.contains("public static func defaultUrl() -> URL?"))
        assertTrue(swift.contains("fileName.lastIndex(of: \".\")"))
        assertTrue(swift.contains("private static let familiesLock = NSLock()"))
        assertTrue(swift.contains("private nonisolated(unsafe) static var registeredFamilies: [String: String] = [:]"))
        assertTrue(swift.contains("public struct ColorValue: Sendable {"))
        assertTrue(swift.contains("public struct ImageValue: Sendable {"))
        assertFalse(swift.contains("public struct BirchResColor"))
    }

    @Test fun mixedSpecifiersAlwaysEmitPositionalIndices() {
        assertEquals("%1\$@ %1\$lld", BirchAppleResourcesEmitter.appleTemplate("%1\$s %d"))
    }

    @Test fun imagesetPrefersXhdpiOverHdpiFor2xAndLightBeforeDark() {
        val asset = ImageAsset(
            key = "logo",
            variants = listOf(
                ImageVariant(relativePath = "images/dark/logo.png", extension = "png", dark = true, density = null),
                ImageVariant(relativePath = "images/hdpi/logo.png", extension = "png", dark = false, density = 1.5f),
                ImageVariant(relativePath = "images/xhdpi/logo.png", extension = "png", dark = false, density = 2.0f),
                ImageVariant(relativePath = "images/logo.png", extension = "png", dark = false, density = null),
            ),
        )
        val (json, referenced) = BirchAppleResourcesEmitter.buildImagesetJson(asset)
        assertTrue(referenced.any { it.relativePath == "images/xhdpi/logo.png" })
        assertFalse(referenced.any { it.relativePath == "images/hdpi/logo.png" })
        val lightIdx = json.indexOf("\"logo.png\"")
        val darkIdx = json.indexOf("\"dark\"")
        assertTrue(lightIdx in 0 until darkIdx)
    }

    @Test fun catalogAssetNameCollisionFailsFast() {
        val scan = scanWith(
            colors = mapOf(
                "a-b" to ColorAsset(key = "a-b", light = "#ff000000", dark = null),
                "a_b" to ColorAsset(key = "a_b", light = "#ffffffff", dark = null),
            ),
        )
        val options = BirchAppleResourcesEmitter.AppleOptions(bundleName = "AppResources", emitSwiftFacade = false, minDeploymentTarget = "15.0")
        val temp = kotlin.io.path.createTempDirectory("birch-collision-test")
        try {
            val ex = kotlin.test.assertFailsWith<IllegalArgumentException> {
                BirchAppleResourcesEmitter.writeBundle(scan, options, "en", null, temp)
            }
            assertTrue(ex.message!!.contains("collision"))
        } finally {
            temp.toFile().deleteRecursively()
        }
    }

    @Test fun visibilityInternalIsRespectedInGeneratedKotlin() {
        val scan = scanWith()
        val options = BirchAppleResourcesEmitter.AppleOptions(bundleName = "AppResources", emitSwiftFacade = false, minDeploymentTarget = "15.0")
        val apple = BirchAppleResourcesEmitter.generateAppleKotlin(scan, "dev.test", "Res", options, "en", visibility = "internal")
        val ios = BirchAppleResourcesEmitter.generateIosKotlin(scan, "dev.test", "Res", visibility = "internal")
        val macos = BirchAppleResourcesEmitter.generateMacosKotlin(scan, "dev.test", "Res", visibility = "internal")
        assertTrue(apple.contains("internal object ResApple"))
        assertTrue(ios.contains("internal fun DrawableResource.toUIImage()"))
        assertTrue(macos.contains("internal fun ColorResource.toNSColor()"))
    }
}
