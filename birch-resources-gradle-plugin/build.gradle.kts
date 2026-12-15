import java.util.Properties
import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.publish.maven.MavenPublication
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
    `java-gradle-plugin`
    `maven-publish`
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
        // Gradle plugins are consumed by toolchains older than this repo's JDK;
        // keep the published bytecode at Java 11 like every other Birch module.
        jvmTarget.set(JvmTarget.JVM_11)
        freeCompilerArgs.add("-Xsuppress-version-warnings")
    }
}

java {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
    withSourcesJar()
    withJavadocJar()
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
    // The plugin is published as a plain `dev.babananick.birch:birch-resources-gradle-plugin`
    // artifact (classpath/buildscript usage). Automatic marker publications would
    // write outside the `dev.babananick.birch` staging group, so they stay off.
    isAutomatedPublishing = false
    plugins {
        create("birchResources") {
            id = "dev.babananick.birch.resources"
            implementationClass = "dev.babananick.birch.resources.gradle.BirchResourcesPlugin"
        }
    }
}

publishing {
    publications {
        create<MavenPublication>("maven") {
            from(components["java"])
            pom {
                name.set("birch-resources-gradle-plugin")
                description.set("Gradle Stage 1 generator for Birch localized resources.")
                inceptionYear.set("2026")
                url.set("https://github.com/NikitaKurganovich/birch")
                licenses {
                    license {
                        name.set("The Apache License, Version 2.0")
                        url.set("https://www.apache.org/licenses/LICENSE-2.0.txt")
                        distribution.set("repo")
                    }
                }
                developers {
                    developer {
                        id.set("NikitaKurganovich")
                        name.set("Nikita Kurganovich")
                        url.set("https://github.com/NikitaKurganovich")
                    }
                }
                scm {
                    url.set("https://github.com/NikitaKurganovich/birch")
                    connection.set("scm:git:git://github.com/NikitaKurganovich/birch.git")
                    developerConnection.set("scm:git:ssh://git@github.com/NikitaKurganovich/birch.git")
                }
            }
        }
    }
    repositories {
        maven {
            name = "GitHubPackages"
            url = uri("https://maven.pkg.github.com/nikitakurganovich/birch")
            credentials {
                username = providers.gradleProperty("gpr.user")
                    .orElse(providers.environmentVariable("GITHUB_ACTOR"))
                    .orNull
                password = providers.gradleProperty("gpr.key")
                    .orElse(providers.environmentVariable("GITHUB_TOKEN"))
                    .orNull
            }
        }
        maven {
            // Included builds do not share the root build's directory, so point
            // at the same staging repository the rest of the modules publish to.
            name = "localStaging"
            url = layout.projectDirectory.dir("../build/staging-repo").asFile.toURI()
        }
    }
}
