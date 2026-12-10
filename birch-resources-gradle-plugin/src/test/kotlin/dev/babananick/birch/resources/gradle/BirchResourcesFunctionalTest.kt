package dev.babananick.birch.resources.gradle

import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertTrue
import org.gradle.testkit.runner.GradleRunner
import org.junit.Rule
import org.junit.rules.TemporaryFolder

class BirchResourcesFunctionalTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun jvmClasspathPackagingIncrementalAndConfigurationCache() {
        val projectDir = temp.newFolder("kmp-jvm").toPath()
        projectDir.resolve("settings.gradle.kts").toFile().writeText("rootProject.name = \"resources-demo\"")
        projectDir.resolve("build.gradle.kts").toFile().writeText(
            """
            plugins {
                kotlin("multiplatform") version "2.3.20"
                id("dev.babananick.birch.resources")
            }
            kotlin { jvm() }
            birchResources { packageName.set("com.example.res") }
            """.trimIndent(),
        )
        val resources = projectDir.resolve("src/commonMain/birchResources/values/strings.xml")
        resources.parent.toFile().mkdirs()
        resources.toFile().writeText("<resources><string name=\"app_name\">Birch</string></resources>")

        fun run(vararg arguments: String) = GradleRunner.create()
            .withProjectDir(projectDir.toFile())
            .withPluginClasspath(testKitClasspath())
            .withArguments(*arguments, "--configuration-cache", "--stacktrace")
            .build()

        run(":jvmProcessResources")
        val packaged = projectDir.resolve("build/processedResources/jvm/main/birch-resources/com/example/res/values/strings.xml")
        assertTrue(Files.isRegularFile(packaged), packaged.toString())
        assertTrue(packaged.toFile().readText().contains("app_name"))

        val repeated = run(":jvmProcessResources")
        assertTrue(repeated.output.contains("Reusing configuration cache") || repeated.output.contains("Configuration cache entry reused"))
        val incremental = run(":jvmProcessResources")
        assertTrue(incremental.output.contains("UP-TO-DATE") || incremental.output.contains("FROM-CACHE"), incremental.output)
    }
    @Test fun androidGeneratedResRegistrationBuildsApkAndRFields() {
        val projectDir = temp.newFolder("android").toPath()
        projectDir.resolve("local.properties").toFile().writeText("sdk.dir=/home/babananick/Android/Sdk")
        projectDir.resolve("settings.gradle.kts").toFile().writeText("rootProject.name = \"android-resources-demo\"")
        projectDir.resolve("build.gradle.kts").toFile().writeText(
            """
            plugins {
                id("com.android.library")
                id("dev.babananick.birch.resources")
            }
            android {
                namespace = "com.example.androidresources"
                compileSdk = 36
            }
            birchResources {
                sourceSet.set("main")
                packageName.set("com.example.androidresources.res")
            }
            """.trimIndent(),
        )
        val resources = projectDir.resolve("src/main/birchResources/values/strings.xml")
        resources.parent.toFile().mkdirs()
        resources.toFile().writeText("<resources><string name=\"app_name\">Birch</string></resources>")
        val svg = projectDir.resolve("src/main/birchResources/drawable/app_logo.svg")
        svg.parent.toFile().mkdirs()
        svg.toFile().writeText(
            """<svg xmlns="http://www.w3.org/2000/svg" width="24" height="24" viewBox="0 0 24 24"><path d="M0 0h24v24H0z"/></svg>""",
        )
        val layout = projectDir.resolve("src/main/res/layout/native_view.xml")
        layout.parent.toFile().mkdirs()
        layout.toFile().writeText(
            """
            <LinearLayout xmlns:android="http://schemas.android.com/apk/res/android"
                android:layout_width="match_parent" android:layout_height="match_parent">
                <TextView android:layout_width="wrap_content" android:layout_height="wrap_content"
                    android:text="@string/app_name" android:contentDescription="@drawable/app_logo" />
            </LinearLayout>
            """.trimIndent(),
        )

        val result = GradleRunner.create()
            .withProjectDir(projectDir.toFile())
            .withPluginClasspath(testKitClasspath())
            .withArguments(":assembleDebug", "--stacktrace")
            .build()
        assertTrue(result.output.contains("BUILD SUCCESSFUL"), result.output)
        val rSource = projectDir.resolve("build").toFile().walkTopDown()
            .firstOrNull { it.name == "R.java" && it.readText().contains("app_name") && it.readText().contains("app_logo") }
        assertTrue(rSource != null, "R.java with generated fields was not produced")
        val apk = projectDir.resolve("build/outputs/apk/debug").toFile().walkTopDown().firstOrNull { it.extension == "apk" }
        assertTrue(apk != null && apk.length() > 0, "Debug APK was not produced")
    }
}

private fun testKitClasspath(): List<File> {
    val metadata = File(System.getProperty("user.dir"), "build/pluginUnderTestMetadata/plugin-under-test-metadata.properties")
    val properties = java.util.Properties().apply { metadata.inputStream().use { load(it) } }
    val injected = properties.getProperty("implementation-classpath").orEmpty().split(File.pathSeparator).map(::File)
    val runtime = System.getProperty("java.class.path").orEmpty().split(File.pathSeparator).map(::File)
    return (injected + runtime).filter { it.exists() }.distinct()
}
