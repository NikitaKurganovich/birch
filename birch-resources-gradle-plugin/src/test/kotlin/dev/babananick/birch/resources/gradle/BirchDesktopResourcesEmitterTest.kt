package dev.babananick.birch.resources.gradle

import dev.babananick.birch.resources.PluralCategory
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.rules.TemporaryFolder

class BirchDesktopResourcesEmitterTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun emitsGtkGresourceHeaderAndEmbeddedBytes() {
        val input = temporary.newFolder("input").toPath()
        Files.createDirectories(input.resolve("values"))
        Files.createDirectories(input.resolve("values-night"))
        Files.createDirectories(input.resolve("values-fr"))
        Files.createDirectories(input.resolve("drawable"))
        Files.createDirectories(input.resolve("files/nested"))
        Files.writeString(input.resolve("values/strings.xml"), "<resources><string name='welcome'>Hello, %1${'$'}s! (%2${'$'}d)</string></resources>")
        Files.writeString(input.resolve("values-fr/strings.xml"), "<resources><string name='welcome'>Bonjour, %1${'$'}s ! (%2${'$'}d)</string></resources>")
        Files.writeString(input.resolve("values/colors.xml"), "<resources><color name='brand'>#3D5AFE</color></resources>")
        Files.writeString(input.resolve("values-night/colors.xml"), "<resources><color name='brand'>#7C93FF</color></resources>")
        Files.write(input.resolve("drawable/logo.png"), byteArrayOf(1, 2, 3, 4))
        Files.writeString(input.resolve("files/nested/data.json"), "{\"ok\":true}")
        val scan = BirchResourcesGenerator.scan(input, "en")
        val options = BirchDesktopResourcesEmitter.DesktopOptions("shared-ui", "com.example.resources", "embedded", true, true)
        val output = temporary.newFolder("output").toPath()
        BirchDesktopResourcesEmitter.writeDistribution(scan, options, input, output, "en") { _, _, _ -> error("No SVG expected") }
        BirchDesktopResourcesEmitter.embedAssetBytes(output.resolve("shared_ui_res.c"), output, scan)

        assertTrue(Files.readString(output.resolve("birch-resources-gtk.css")).contains("@define-color res_brand #3D5AFE;"))
        assertTrue(Files.readString(output.resolve("birch-resources-gtk-dark.css")).contains("#7C93FF"))
        assertTrue(Files.readString(output.resolve("birch-resources.gresource.xml")).contains("prefix=\"/com/example/resources\""))
        val header = Files.readString(output.resolve("shared_ui_res.h"))
        assertTrue(header.contains("char *birch_res_shared_ui_string_welcome(const char *locale, const char *arg1, int64_t arg2);"))
        // File-asset symbols include kind + extension: `files/nested/data.json`
        // must not collide with, say, `files/nested/data.xml`.
        assertTrue(header.contains("const uint8_t *birch_res_shared_ui_bytes_file_nested_data_json(size_t *out_len);"))
        val source = Files.readString(output.resolve("shared_ui_res.c"))
        assertTrue(source.contains("#include <stdint.h>"))
        assertTrue(source.contains("1,2,3,4"))
        assertTrue(source.contains("Bonjour"))
        assertFalse(source.contains("__BIRCH_ASSET_"))
    }

    @Test fun fallbackLocaleParticipatesInExactMatching() {
        val scan = BirchResourcesGenerator.ScanResult(
            strings = linkedMapOf("welcome" to linkedMapOf("pt-BR" to "Olá", "pt-PT" to "Olá de Portugal")),
        )
        val output = temporary.newFolder("fallback").toPath()
        val options = BirchDesktopResourcesEmitter.DesktopOptions("app", "example.app", "external", false, false)
        BirchDesktopResourcesEmitter.writeDistribution(scan, options, null, output, "pt-BR") { _, _, _ -> }

        val source = Files.readString(output.resolve("app_res.c"))
        assertTrue(source.contains("if (locale && strcmp(locale, \"pt-BR\") == 0) return format_alloc("))
    }

    @Test fun repeatedPlaceholdersPassOneArgumentAndOmittedHeaderSkipsInclude() {
        val scan = BirchResourcesGenerator.ScanResult(
            strings = linkedMapOf(
                "repeat" to linkedMapOf("en" to "Hi %1${'$'}s and %1${'$'}s, %2${'$'}d"),
            ),
        )
        val output = temporary.newFolder("repeat").toPath()
        val options = BirchDesktopResourcesEmitter.DesktopOptions("app", "example.app", "external", false, false)
        BirchDesktopResourcesEmitter.writeDistribution(scan, options, null, output, "en") { _, _, _ -> }

        val source = Files.readString(output.resolve("app_res.c"))
        // One C argument per referenced index: a repeated `%1$s` must not
        // duplicate `arg1` in the format_alloc call.
        assertTrue(source.contains("return format_alloc(\"Hi %s and %s, %lld\", arg1, arg1, arg2);"), source)
        // The generated header is optional, so the source must not include it
        // when the header is not emitted.
        assertFalse(source.contains("#include \"app_res.h\""), source)
    }

    @Test fun sparsePlaceholderIndicesRemapToContiguousCArguments() {
        val scan = BirchResourcesGenerator.ScanResult(
            strings = linkedMapOf(
                "sparse" to linkedMapOf("en" to "Only %2${'$'}s", "fr" to "Seulement %2${'$'}s"),
                "gap" to linkedMapOf("en" to "%1${'$'}s / %3${'$'}d"),
            ),
        )
        val output = temporary.newFolder("sparse").toPath()
        val options = BirchDesktopResourcesEmitter.DesktopOptions("app", "example.app", "external", false, true)
        BirchDesktopResourcesEmitter.writeDistribution(scan, options, null, output, "en") { _, _, _ -> }

        val header = Files.readString(output.resolve("app_res.h"))
        val source = Files.readString(output.resolve("app_res.c"))
        assertTrue(
            header.contains("char *birch_res_app_string_sparse(const char *locale, const char *arg1);"),
            header,
        )
        assertTrue(
            header.contains("char *birch_res_app_string_gap(const char *locale, const char *arg1, int64_t arg2);"),
            header,
        )
        // A lone `%2$s` used to emit `%2$s` with a single vararg (UB); it is
        // remapped to `%1$s`, and `%1$s / %3$d` becomes contiguous `%1$s / %2$lld`.
        assertTrue(source.contains("format_alloc(\"Only %s\", arg1)"), source)
        assertTrue(source.contains("format_alloc(\"%s / %lld\", arg1, arg2)"), source)
        assertFalse(source.contains("%2\$s"), source)
        assertFalse(source.contains("%3\$"), source)
        assertFalse(source.contains("arg3"), source)
    }

    @Test fun externalModeDoesNotEmbedPayloads() {
        val scan = BirchResourcesGenerator.ScanResult(
            colors = linkedMapOf("brand" to ColorAsset("brand", "#FFFFFF")),
            images = linkedMapOf("logo" to ImageAsset("logo", listOf(ImageVariant("drawable/logo.png", null, false, "png")))),
            plurals = linkedMapOf("items" to linkedMapOf("en" to linkedMapOf(PluralCategory.Other to "%1${'$'}d items"))),
        )
        val output = temporary.newFolder("external").toPath()
        val options = BirchDesktopResourcesEmitter.DesktopOptions("app", "example.app", "external", true, true)
        BirchDesktopResourcesEmitter.writeDistribution(scan, options, null, output, "en") { _, _, _ -> }
        assertTrue(Files.readString(output.resolve("app_res.c")).contains("external directory mode"))
        assertTrue(Files.readString(output.resolve("app_res.h")).contains("birch_res_app_uri_logo"))
    }

    @Test fun gtkCssIsLightOnlyAndConvertsArgbToRgba() {
        val scan = BirchResourcesGenerator.ScanResult(
            colors = linkedMapOf(
                "overlay" to ColorAsset("overlay", "#88FF0000", "#AA00FF00"),
                "solid" to ColorAsset("solid", "#112233", "#445566"),
            ),
        )
        val lightCss = BirchDesktopResourcesEmitter.gtkCss(scan)
        assertTrue(lightCss.contains("@define-color res_overlay #FF000088;"))
        assertTrue(lightCss.contains("@define-color res_solid #112233;"))
        assertFalse(lightCss.contains("#00FF00AA"))
        assertFalse(lightCss.contains("#445566"))

        val darkCss = BirchDesktopResourcesEmitter.gtkDarkCss(scan)
        assertTrue(darkCss.contains("@define-color res_overlay #00FF00AA;"))
        assertTrue(darkCss.contains("@define-color res_solid #445566;"))
    }

    @Test fun gresourceXmlPointsAtStagedTargetForSvg() {
        val scan = BirchResourcesGenerator.ScanResult(
            images = linkedMapOf(
                "icon" to ImageAsset("icon", listOf(ImageVariant(relativePath = "drawable/icon.svg", dark = false, density = null, extension = "svg"))),
            ),
        )
        val xml = BirchDesktopResourcesEmitter.gresourceXml(scan, "com.example.app")
        assertTrue(xml.contains("<file alias=\"images/icon.png\">images/icon.png</file>"))
        assertFalse(xml.contains("drawable/icon.svg"))
    }

    @Test fun symbolPrefixAvoidsGtkCollisionAndCFormatAvoidsPositionalSpecifiers() {
        val options = BirchDesktopResourcesEmitter.DesktopOptions("gtk", "com.example.gtk", "external", false, true)
        assertEquals("birch_res_gtk", options.symbolPrefix)

        val scan = BirchResourcesGenerator.ScanResult(
            strings = linkedMapOf(
                "ordered" to linkedMapOf("en" to "Hello %2\$s %1\$d"),
            ),
        )
        val output = temporary.newFolder("cformat").toPath()
        BirchDesktopResourcesEmitter.writeDistribution(scan, options, null, output, "en") { _, _, _ -> }
        val source = Files.readString(output.resolve("gtk_res.c"))
        assertFalse(source.contains("%1$"))
        assertFalse(source.contains("%2$"))
        assertTrue(source.contains("format_alloc(\"Hello %s %lld\", arg2, arg1)"))
    }
}
