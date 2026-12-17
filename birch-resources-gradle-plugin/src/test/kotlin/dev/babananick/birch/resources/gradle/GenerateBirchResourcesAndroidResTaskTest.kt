package dev.babananick.birch.resources.gradle

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import org.gradle.testfixtures.ProjectBuilder
import org.junit.Rule
import org.junit.rules.TemporaryFolder

class GenerateBirchResourcesAndroidResTaskTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun emitsLocalizedValuesAndConvertsSvgWithoutAffectingOtherResources() {
        val root = temp.newFolder("birchResources").toPath()
        val output = temp.newFolder("android-res").toPath()
        Files.createDirectories(root.resolve("values"))
        Files.createDirectories(root.resolve("values-fr-rCA"))
        root.resolve("values/strings.xml").toFile().writeText(
            """
            <resources>
                <string name="app_name">Birch &amp; Co</string>
                <string name="welcome">Hello %1${'$'}s (%2${'$'}d)</string>
                <string name="implicit">%s has %d apples</string>
                <plurals name="apples"><item quantity="one">%1${'$'}d apple</item><item quantity="other">%1${'$'}d apples</item></plurals>
                <string-array name="colors"><item>Red</item><item>Blue</item></string-array>
            </resources>
            """.trimIndent(),
        )
        root.resolve("values-fr-rCA/strings.xml").toFile().writeText(
            """<resources><string name="welcome">Bonjour %1${'$'}s (%2${'$'}d)</string></resources>""",
        )
        val svg = root.resolve("drawable/app_logo.svg")
        svg.parent.toFile().mkdirs()
        svg.toFile().writeText(
            """<svg xmlns="http://www.w3.org/2000/svg" width="24" height="24" viewBox="0 0 24 24"><path d="M0 0h24v24H0z"/></svg>""",
        )

        val project = ProjectBuilder.builder().build()
        val task = project.tasks.register("generateAndroidRes", GenerateBirchResourcesAndroidResTask::class.java).get()
        task.inputDir.set(root.toFile())
        task.outputDir.set(output.toFile())
        task.fallbackLocale.set("en")
        task.generate()

        val base = Files.readString(output.resolve("values/strings.xml"))
        assertContains(base, """<string name="app_name">Birch &amp; Co</string>""")
        assertContains(base, """<string name="welcome">Hello %1${'$'}s (%2${'$'}d)</string>""")
        // AAPT2 only accepts positional substitutions when several are used.
        assertContains(base, """<string name="implicit">%1${'$'}s has %2${'$'}d apples</string>""")
        assertContains(base, """<item quantity="one">%1${'$'}d apple</item>""")
        assertContains(base, """<item>Red</item>""")
        val french = Files.readString(output.resolve("values-fr-rCA/strings.xml"))
        assertContains(french, """<string name="welcome">Bonjour %1${'$'}s (%2${'$'}d)</string>""")
        val vector = output.resolve("drawable/app_logo.xml")
        assertTrue(Files.isRegularFile(vector), vector.toString())
        assertContains(Files.readString(vector), "<vector")
        assertTrue(!Files.exists(output.resolve("drawable/app_logo.svg")))
    }

    @Test fun escapesAaptStringsAndWritesColors() {
        val root = temp.newFolder("birchResources-esc").toPath()
        val output = temp.newFolder("android-res-esc").toPath()
        Files.createDirectories(root.resolve("values"))
        Files.createDirectories(root.resolve("values-night"))
        root.resolve("values/strings.xml").toFile().writeText(
            """
            <resources>
                <string name="quoted">Say "hi" to O\'Brien</string>
                <string name="reference">@path/to/thing</string>
                <string name="multiline">line1\nline2</string>
            </resources>
            """.trimIndent(),
        )
        root.resolve("values/colors.xml").toFile().writeText(
            "<resources><color name=\"brand\">#3D5AFE</color><color name=\"ghost\">#88FF0000</color></resources>",
        )
        root.resolve("values-night/colors.xml").toFile().writeText(
            "<resources><color name=\"brand\">#7C93FF</color></resources>",
        )

        val project = ProjectBuilder.builder().build()
        val task = project.tasks.register("generateAndroidRes", GenerateBirchResourcesAndroidResTask::class.java).get()
        task.inputDir.set(root.toFile())
        task.outputDir.set(output.toFile())
        task.fallbackLocale.set("en")
        task.generate()

        val base = Files.readString(output.resolve("values/strings.xml"))
        // Quotes/apostrophes survive aapt's unescape pass; the leading `@` is escaped.
        assertContains(base, """<string name="quoted">Say \"hi\" to O\'Brien</string>""")
        assertContains(base, """<string name="reference">\@path/to/thing</string>""")
        assertContains(base, """<string name="multiline">line1\nline2</string>""")
        val lightColors = Files.readString(output.resolve("values/colors.xml"))
        assertContains(lightColors, """<color name="brand">#3D5AFE</color>""")
        assertContains(lightColors, """<color name="ghost">#88FF0000</color>""")
        val darkColors = Files.readString(output.resolve("values-night/colors.xml"))
        assertContains(darkColors, """<color name="brand">#7C93FF</color>""")
        assertTrue(!darkColors.contains("ghost"), "dark-only values-night must not redefine light colors")
    }

    @Test fun rejectsAaptInvalidResourceFileNames() {
        val root = temp.newFolder("birchResources-badname").toPath()
        val output = temp.newFolder("android-res-badname").toPath()
        Files.createDirectories(root.resolve("drawable"))
        // Valid image extension (passes the asset scan), invalid aapt2 file name.
        root.resolve("drawable/My-Logo.png").toFile().writeBytes(byteArrayOf(1))

        val project = ProjectBuilder.builder().build()
        val task = project.tasks.register("generateAndroidRes", GenerateBirchResourcesAndroidResTask::class.java).get()
        task.inputDir.set(root.toFile())
        task.outputDir.set(output.toFile())
        task.fallbackLocale.set("en")

        val error = assertFailsWith<java.io.IOException> { task.generate() }
        assertContains(error.message ?: "", "aapt2 requires")
    }

    @Test fun rejectsUnsupportedDrawableFilesWithAScanDiagnostic() {
        val root = temp.newFolder("birchResources-badtype").toPath()
        val output = temp.newFolder("android-res-badtype").toPath()
        Files.createDirectories(root.resolve("drawable"))
        // A font file under drawable/ fails the asset scan before the copy step.
        root.resolve("drawable/Inter-Bold.ttf").toFile().writeBytes(byteArrayOf(1))

        val project = ProjectBuilder.builder().build()
        val task = project.tasks.register("generateAndroidRes", GenerateBirchResourcesAndroidResTask::class.java).get()
        task.inputDir.set(root.toFile())
        task.outputDir.set(output.toFile())
        task.fallbackLocale.set("en")

        val error = assertFailsWith<org.gradle.api.GradleException> { task.generate() }
        assertContains(error.message ?: "", "Unsupported image extension 'Inter-Bold.ttf'")
    }

    @Test fun assetsTaskStagesRawFiles() {
        val root = temp.newFolder("birchResources-assets").toPath()
        val output = temp.newFolder("android-assets").toPath()
        Files.createDirectories(root.resolve("files/data"))
        root.resolve("files/data/config.json").toFile().writeText("""{"ok":true}""")
        root.resolve("files/license.txt").toFile().writeText("MIT")

        val project = ProjectBuilder.builder().build()
        val task = project.tasks.register("generateAndroidAssets", GenerateBirchResourcesAndroidAssetsTask::class.java).get()
        task.inputDir.set(root.toFile())
        task.outputDir.set(output.toFile())
        task.generate()

        // `FileResource.readBytes()` on Android reads assets/birchResources/files/<key>.
        assertContains(
            Files.readString(output.resolve("birchResources/files/data/config.json")),
            "\"ok\":true",
        )
        assertContains(Files.readString(output.resolve("birchResources/files/license.txt")), "MIT")
    }
}
