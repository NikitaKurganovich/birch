package dev.babananick.birch.resources.gradle

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertTrue
import org.gradle.testkit.runner.GradleRunner
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.rules.TemporaryFolder

class BirchDesktopResourcesFunctionalTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun nativeTasksProduceGresourceAndLinkableEmbeddedObject() {
        assumeTrue(findExecutable("glib-compile-resources") != null)
        assumeTrue(findExecutable("cc") != null)
        val projectDir = temp.newFolder("desktop").toPath()
        projectDir.resolve("settings.gradle.kts").toFile().writeText("""
            rootProject.name = "desktop-resources"
            dependencyResolutionManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
        """.trimIndent())
        projectDir.resolve("build.gradle.kts").toFile().writeText("""
            plugins {
                kotlin("multiplatform") version "2.3.20"
                id("dev.babananick.birch.resources")
            }
            kotlin { linuxX64 { binaries { executable() } } }
            afterEvaluate {
                kotlin.sourceSets.forEach { it.kotlin.setSrcDirs(emptyList<String>()) }
                kotlin.sourceSets.getByName("linuxX64Main").kotlin.srcDir("src/linuxX64Main/kotlin")
            }
            birchResources {
                packageName.set("com.example.desktop")
                autoAddDependencies.set(false)
                desktop { packagingMode.set("embedded") }
            }
        """.trimIndent())
        projectDir.resolve("src/linuxX64Main/kotlin/Main.kt").apply { parent.toFile().mkdirs() }.toFile().writeText("fun main() = Unit\n")
        val resources = projectDir.resolve("src/commonMain/birchResources")
        resources.resolve("values/strings.xml").apply { parent.toFile().mkdirs() }.toFile().writeText(
            "<resources><string name=\"greeting\">Hello, %1\$s!</string></resources>",
        )
        resources.resolve("drawable/icon.svg").apply { parent.toFile().mkdirs() }.toFile().writeText(
            "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"4\" height=\"4\"><rect width=\"4\" height=\"4\" fill=\"red\"/></svg>",
        )
        resources.resolve("files/data.json").apply { parent.toFile().mkdirs() }.toFile().writeText("{\"ready\":true}")
        fun run(task: String) = GradleRunner.create().withProjectDir(projectDir.toFile())
            .withPluginClasspath(testKitClasspath()).withArguments(task, "--configuration-cache", "--stacktrace").build()
        run(":generateBirchResourcesDesktopEmbedded")
        val repeated = run(":generateBirchResourcesDesktopEmbedded")
        assertTrue(repeated.output.contains("UP-TO-DATE") || repeated.output.contains("FROM-CACHE"), repeated.output)
        run(":compileBirchResourcesDesktopEmbedded")
        val output = projectDir.resolve("build/generated/birchResources/desktopCompiled/embedded")
        assertTrue(Files.size(output.resolve("birch-resources.gresource")) > 0)
        assertTrue(Files.size(output.resolve("desktop_resources_res.o")) > 0)
        assertTrue(Files.size(projectDir.resolve("build/generated/birchResources/desktop/embedded/images/icon.png")) > 0)
        val source = projectDir.resolve("build/generated/birchResources/desktop/embedded/desktop_resources_res.c").toFile().readText()
        assertContains(source, "static const uint8_t asset_file_data_json[]")
        assertContains(source, "return format_alloc(\"Hello, %1\$s!\", arg1);")
        run(":linkReleaseExecutableLinuxX64")
        val releaseBinary = projectDir.resolve("build/bin/linuxX64/releaseExecutable/desktop-resources.kexe")
        assertTrue(Files.size(releaseBinary) > 0)
        run(":stageBirchResourcesLinuxX64DebugExecutable")
        val staged = projectDir.resolve("build/bin/linuxX64/debugExecutable/birch-resources")
        assertTrue(Files.isRegularFile(staged.resolve("files/data.json")))
        assertTrue(Files.isRegularFile(staged.resolve("birch-resources.gresource")))
    }

    @Test fun crossModuleDesktopResourcesStageIntoConsumerExecutable() {
        assumeTrue(findExecutable("glib-compile-resources") != null)
        val projectDir = temp.newFolder("desktop-cross-module").toPath()
        projectDir.resolve("settings.gradle.kts").toFile().writeText(
            """
            rootProject.name = "desktop-cross-module"
            dependencyResolutionManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
            include(":lib", ":app")
            """.trimIndent(),
        )
        val libDir = projectDir.resolve("lib").also { Files.createDirectories(it) }
        libDir.resolve("build.gradle.kts").toFile().writeText(
            """
            plugins {
                kotlin("multiplatform") version "2.3.20"
                id("dev.babananick.birch.resources")
            }
            kotlin { linuxX64() }
            afterEvaluate {
                kotlin.sourceSets.forEach { it.kotlin.setSrcDirs(emptyList<String>()) }
                kotlin.sourceSets.getByName("linuxX64Main").kotlin.srcDir("src/linuxX64Main/kotlin")
            }
            birchResources {
                packageName.set("com.example.lib.res")
                autoAddDependencies.set(false)
            }
            """.trimIndent(),
        )
        libDir.resolve("src/linuxX64Main/kotlin/Lib.kt").apply { parent.toFile().mkdirs() }.toFile().writeText("fun libReady() = true\n")
        val libRes = libDir.resolve("src/commonMain/birchResources")
        libRes.resolve("values/strings.xml").apply { parent.toFile().mkdirs() }.toFile().writeText("<resources><string name=\"hello\">Hi</string></resources>")
        libRes.resolve("drawable/hero.png").apply { parent.toFile().mkdirs() }.toFile().writeBytes(byteArrayOf(1, 2, 3, 4))
        libRes.resolve("files/info.txt").apply { parent.toFile().mkdirs() }.toFile().writeText("from-lib")

        val appDir = projectDir.resolve("app").also { Files.createDirectories(it) }
        appDir.resolve("build.gradle.kts").toFile().writeText(
            """
            plugins {
                kotlin("multiplatform") version "2.3.20"
                id("dev.babananick.birch.resources")
            }
            kotlin {
                linuxX64 { binaries { executable() } }
                sourceSets.linuxX64Main.dependencies { implementation(project(":lib")) }
            }
            afterEvaluate {
                kotlin.sourceSets.forEach { it.kotlin.setSrcDirs(emptyList<String>()) }
                kotlin.sourceSets.getByName("linuxX64Main").kotlin.srcDir("src/linuxX64Main/kotlin")
            }
            birchResources {
                packageName.set("com.example.app.res")
                autoAddDependencies.set(false)
            }
            dependencies { add("birchDesktopResources", project(":lib")) }
            """.trimIndent(),
        )
        appDir.resolve("src/linuxX64Main/kotlin/Main.kt").apply { parent.toFile().mkdirs() }.toFile().writeText("fun main() { libReady() }\n")

        val result = GradleRunner.create()
            .withProjectDir(projectDir.toFile())
            .withPluginClasspath(testKitClasspath())
            .withArguments(":app:linkDebugExecutableLinuxX64", "--configuration-cache", "--stacktrace")
            .build()
        assertTrue(result.output.contains("BUILD SUCCESSFUL"), result.output)

        val staged = appDir.resolve("build/bin/linuxX64/debugExecutable/birch-resources")
        assertTrue(Files.isRegularFile(staged.resolve("images/hero.png")), "library image must stage next to consumer exe")
        assertTrue(Files.isRegularFile(staged.resolve("files/info.txt")), "library file must stage next to consumer exe")
        assertTrue(Files.isRegularFile(staged.resolve("birch-resources.gresource")), "library gresource must not be clobbered by empty host")
    }
}
