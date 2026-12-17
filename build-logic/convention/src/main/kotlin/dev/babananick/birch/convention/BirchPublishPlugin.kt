package dev.babananick.birch.convention

import com.vanniktech.maven.publish.AndroidSingleVariantLibrary
import com.vanniktech.maven.publish.JavaPlatform
import com.vanniktech.maven.publish.JavadocJar
import com.vanniktech.maven.publish.KotlinMultiplatform
import com.vanniktech.maven.publish.MavenPublishBaseExtension
import com.vanniktech.maven.publish.SourcesJar
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.publish.PublishingExtension
import org.gradle.api.tasks.bundling.AbstractArchiveTask
import org.jetbrains.kotlin.gradle.dsl.KotlinAndroidProjectExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinVersion

/**
 * Configures Maven artifact publishing for Birch library modules and `:birch-bom`.
 * Publishes to GitHub Packages and a local staging repository, while keeping
 * POM metadata and coordinates ready for Maven Central.
 */
class BirchPublishPlugin : Plugin<Project> {
    override fun apply(project: Project) = with(project) {
        group = providers.gradleProperty("birch.group").orElse("dev.babananick.birch").get()
        version = providers.gradleProperty("birch.version").orElse("0.1.0-alpha").get()

        pluginManager.apply("com.vanniktech.maven.publish.base")

        extensions.configure(MavenPublishBaseExtension::class.java) {
            coordinates(project.group.toString(), project.name, project.version.toString())

            pluginManager.withPlugin("org.jetbrains.kotlin.multiplatform") {
                pluginManager.apply("org.jetbrains.dokka")
                extensions.configure(KotlinMultiplatformExtension::class.java) {
                    // JS/Wasm targets require stdlib KLIB ABI matching the compiler, so KMP
                    // keeps the compiler-aligned stdlib while constraining language/API to 2.2.
                    compilerOptions {
                        languageVersion.set(KotlinVersion.KOTLIN_2_2)
                        apiVersion.set(KotlinVersion.KOTLIN_2_2)
                        freeCompilerArgs.add("-Xsuppress-version-warnings")
                    }
                }
                configure(
                    KotlinMultiplatform(
                        javadocJar = JavadocJar.Dokka("dokkaGeneratePublicationHtml"),
                        sourcesJar = SourcesJar.Sources(),
                        androidVariantsToPublish = emptyList(),
                    ),
                )
            }

            pluginManager.withPlugin("com.android.library") {
                pluginManager.apply("org.jetbrains.dokka")
                extensions.configure(KotlinAndroidProjectExtension::class.java) {
                    coreLibrariesVersion = "2.1.21"
                    compilerOptions {
                        languageVersion.set(KotlinVersion.KOTLIN_2_2)
                        apiVersion.set(KotlinVersion.KOTLIN_2_2)
                        freeCompilerArgs.add("-Xsuppress-version-warnings")
                    }
                }
                configure(
                    AndroidSingleVariantLibrary(
                        javadocJar = JavadocJar.Dokka("dokkaGeneratePublicationHtml"),
                        sourcesJar = SourcesJar.Sources(),
                        variant = "release",
                    ),
                )
            }

            pluginManager.withPlugin("java-platform") {
                configure(JavaPlatform())
            }

            pom {
                name.set(project.name)
                description.set(
                    provider { project.description ?: "Birch declarative UI library (${project.name})" },
                )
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

            // TODO(maven-central): Enable Maven Central (Sonatype Central Portal) once `babananick.dev`
            //  is registered and verified:
            //  1. Call `publishToMavenCentral()` and `signAllPublications()` inside `mavenPublishing { ... }`.
            //  2. Configure Central Portal + GPG secrets and switch `.github/workflows/release.yml`
            //     to sign + upload the merged staging ZIP bundle to Central Portal.
        }

        extensions.configure(PublishingExtension::class.java) {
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
                    name = "localStaging"
                    url = rootProject.layout.buildDirectory.dir("staging-repo").get().asFile.toURI()
                }
            }
        }

        tasks.withType(AbstractArchiveTask::class.java).configureEach {
            isPreserveFileTimestamps = false
            isReproducibleFileOrder = true
        }
        Unit
    }
}
