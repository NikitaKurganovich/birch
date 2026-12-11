package dev.babananick.birch.resources.gradle

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContains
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
        assertContains(base, """<item quantity="one">%1${'$'}d apple</item>""")
        assertContains(base, """<item>Red</item>""")
        val french = Files.readString(output.resolve("values-fr-rCA/strings.xml"))
        assertContains(french, """<string name="welcome">Bonjour %1${'$'}s (%2${'$'}d)</string>""")
        val vector = output.resolve("drawable/app_logo.xml")
        assertTrue(Files.isRegularFile(vector), vector.toString())
        assertContains(Files.readString(vector), "<vector")
        assertTrue(!Files.exists(output.resolve("drawable/app_logo.svg")))
    }
}
