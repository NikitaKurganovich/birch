import java.util.Properties
import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction

plugins {
    alias(libs.plugins.kotlin.jvm)
    `java-gradle-plugin`
}

val rootPropsFile = layout.projectDirectory.file("../gradle.properties").asFile
val rootProps = Properties().apply {
    if (rootPropsFile.isFile) rootPropsFile.inputStream().use(::load)
}
val birchGroup: String = providers.gradleProperty("birch.group")
    .orElse(rootProps.getProperty("birch.group", "dev.babananick.birch"))
    .get()
val birchVersion: String = providers.gradleProperty("birch.version")
    .orElse(rootProps.getProperty("birch.version", "0.1.0-alpha"))
    .get()

group = birchGroup
version = birchVersion
description = "Gradle Stage 1 generator for Birch localized resources."

kotlin {
    jvmToolchain(21)
    coreLibrariesVersion = "2.1.21"
    compilerOptions {
        languageVersion.set(org.jetbrains.kotlin.gradle.dsl.KotlinVersion.KOTLIN_2_2)
        apiVersion.set(org.jetbrains.kotlin.gradle.dsl.KotlinVersion.KOTLIN_2_2)
        freeCompilerArgs.add("-Xsuppress-version-warnings")
    }
}

abstract class GeneratePluginCoordinatesTask : DefaultTask() {
    @get:Input
    abstract val birchGroup: Property<String>

    @get:Input
    abstract val birchVersion: Property<String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        val pkgDir = outputDir.get().asFile.resolve("dev/babananick/birch/resources/gradle")
        pkgDir.mkdirs()
        pkgDir.resolve("BirchResourcesPluginCoordinates.kt").writeText(
            """
            package dev.babananick.birch.resources.gradle

            internal object BirchResourcesPluginCoordinates {
                internal const val GROUP: String = "${birchGroup.get()}"
                internal const val VERSION: String = "${birchVersion.get()}"
            }
            """.trimIndent() + "\n",
        )
    }
}

val syncBirchResourcesCoreShared by tasks.registering(Sync::class) {
    from("../birch-resources-core/src/commonMain/kotlin/dev/babananick/birch/resources") {
        include("PlaceholderAst.kt", "PluralCategory.kt")
    }
    into(layout.buildDirectory.dir("generated/sharedCore/kotlin/dev/babananick/birch/resources"))
}

val coordinatesGroup = birchGroup
val coordinatesVersion = birchVersion
val generateBirchResourcesPluginCoordinates by tasks.registering(GeneratePluginCoordinatesTask::class) {
    birchGroup.set(coordinatesGroup)
    birchVersion.set(coordinatesVersion)
    outputDir.set(layout.buildDirectory.dir("generated/pluginConfig/kotlin"))
}

kotlin.sourceSets.named("main") {
    kotlin.srcDir(syncBirchResourcesCoreShared.map { layout.buildDirectory.dir("generated/sharedCore/kotlin").get() })
    kotlin.srcDir(generateBirchResourcesPluginCoordinates.flatMap { it.outputDir })
}

dependencies {
    compileOnly(libs.agp)
    compileOnly(libs.kotlin.gradle.plugin)
    compileOnly("com.android.tools:sdk-common:32.0.1")
    testImplementation(libs.kotlin.gradle.plugin)
    testImplementation(libs.agp)
    testImplementation("com.android.tools:sdk-common:32.0.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation(kotlin("test"))
}

gradlePlugin {
    plugins {
        create("birchResources") {
            id = "dev.babananick.birch.resources"
            implementationClass = "dev.babananick.birch.resources.gradle.BirchResourcesPlugin"
        }
    }
}
