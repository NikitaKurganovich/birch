import java.util.Properties
import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.publish.maven.MavenPublication
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.bundling.AbstractArchiveTask
import org.gradle.api.tasks.bundling.Jar
import org.gradle.api.tasks.testing.Test
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
    id("org.jetbrains.dokka") version libs.versions.dokka.get()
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
description = "Gradle plugin for Birch multiplatform resources (Stage 1 codegen + Android/JVM/Web/Apple/Desktop native resource exporters)"

kotlin {
    jvmToolchain(21)
    coreLibrariesVersion = "2.1.21"
    compilerOptions {
        languageVersion.set(org.jetbrains.kotlin.gradle.dsl.KotlinVersion.KOTLIN_2_2)
        apiVersion.set(org.jetbrains.kotlin.gradle.dsl.KotlinVersion.KOTLIN_2_2)
        // Gradle plugins are consumed by toolchains older than this repo's JDK;
        // keep the published bytecode at Java 11 like every other Birch module.
        jvmTarget.set(JvmTarget.JVM_11)
        freeCompilerArgs.add("-Xjdk-release=11")
        freeCompilerArgs.add("-Xsuppress-version-warnings")
    }
}

java {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
    withSourcesJar()
    withJavadocJar()
}

@CacheableTask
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
        val escapedGroup = escapeKotlinString(birchGroup.get())
        val escapedVersion = escapeKotlinString(birchVersion.get())
        pkgDir.resolve("BirchResourcesPluginCoordinates.kt").writeText(
            """
            package dev.babananick.birch.resources.gradle

            internal object BirchResourcesPluginCoordinates {
                internal const val GROUP: String = "$escapedGroup"
                internal const val VERSION: String = "$escapedVersion"
            }
            """.trimIndent() + "\n",
        )
    }

    private fun escapeKotlinString(value: String): String =
        value
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("$", "\\$")
            .replace("\n", "\\n")
            .replace("\r", "\\r")
            .replace("\t", "\\t")
}

class PluginMarkerDependencyXmlAction(
    private val dependencyGroup: String,
    private val dependencyArtifact: String,
    private val dependencyVersion: String,
) : org.gradle.api.Action<org.gradle.api.XmlProvider> {
    override fun execute(xml: org.gradle.api.XmlProvider) {
        val dependencies = xml.asNode().appendNode("dependencies")
        val dependency = dependencies.appendNode("dependency")
        dependency.appendNode("groupId", dependencyGroup)
        dependency.appendNode("artifactId", dependencyArtifact)
        dependency.appendNode("version", dependencyVersion)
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

val gradlePluginId = "dev.babananick.birch.resources"

gradlePlugin {
    // The plugin is published as `dev.babananick.birch:birch-resources-gradle-plugin`
    // plus an explicit plugin marker (`dev.babananick.birch.resources.gradle.plugin`)
    // so consumers can apply it through the `plugins { id(...) version ... }` DSL.
    // Automated publishing stays off so the marker POM shares the exact metadata
    // and cannot drift from the explicit marker publication below.
    isAutomatedPublishing = false
    plugins {
        create("birchResources") {
            id = gradlePluginId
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
                description.set("Gradle plugin for Birch multiplatform resources (Stage 1 codegen + Android/JVM/Web/Apple/Desktop native resource exporters)")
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
        create<MavenPublication>("pluginMarker") {
            groupId = gradlePluginId
            artifactId = "$gradlePluginId.gradle.plugin"
            version = birchVersion
            pom {
                name.set(gradlePluginId)
                description.set("Gradle plugin marker for dev.babananick.birch.resources.")
                inceptionYear.set("2026")
                url.set("https://github.com/NikitaKurganovich/birch")
                packaging = "pom"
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
                withXml(
                    PluginMarkerDependencyXmlAction(
                        dependencyGroup = birchGroup,
                        dependencyArtifact = "birch-resources-gradle-plugin",
                        dependencyVersion = birchVersion,
                    ),
                )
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
            url = providers.gradleProperty("birch.stagingRepo")
                .map { uri(it) }
                .orElse(layout.projectDirectory.dir("../build/staging-repo").asFile.toURI())
                .get()
        }
        maven {
            // Local repository consumed by the plugins-DSL functional test. The
            // test task publishes both the plugin and its marker here first.
            name = "testLocal"
            url = layout.buildDirectory.dir("test-plugin-repo").get().asFile.toURI()
        }
    }
}

tasks.named<Jar>("javadocJar") {
    from(tasks.named("dokkaGeneratePublicationHtml"))
}

tasks.withType<AbstractArchiveTask>().configureEach {
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
}

tasks.named<Test>("test") {
    dependsOn(
        "publishMavenPublicationToTestLocalRepository",
        "publishPluginMarkerPublicationToTestLocalRepository",
    )
    systemProperty("birch.test.pluginRepo", layout.buildDirectory.dir("test-plugin-repo").get().asFile.absolutePath)
    systemProperty("birch.test.pluginVersion", birchVersion)
}
