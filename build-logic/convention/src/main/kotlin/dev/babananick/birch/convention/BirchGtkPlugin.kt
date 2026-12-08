package dev.babananick.birch.convention

import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.publish.maven.tasks.AbstractPublishToMaven
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget
import org.jetbrains.kotlin.gradle.tasks.CInteropProcess
import org.jetbrains.kotlin.konan.target.HostManager

/**
 * Registers the GTK4 cinterop (`gtk4.def` + `birch_gtk_bridge.h`) on every
 * native target using filtered `pkg-config` include paths, defines, and linker
 * flags from [GtkLocator.kt]. Applies `birch.kmp` itself.
 *
 * Non-host native targets stay declared in the KMP model so Gradle Module Metadata
 * advertises all supported desktop targets (`linuxX64`, `macosArm64`, `mingwX64`),
 * while non-host cinterop, compile, link, and publish tasks are disabled because
 * `gtk4.def` compiles `birch_gtk_bridge_impl.h` against host-OS `<gtk/gtk.h>` headers.
 */
class BirchGtkPlugin : Plugin<Project> {
    override fun apply(project: Project) = with(project) {
        pluginManager.apply("birch.kmp")

        val hostTarget = HostManager.hostOrNull
        val cinteropDir = project.file("src/nativeInterop/cinterop")
        extensions.configure(KotlinMultiplatformExtension::class.java) {
            targets.withType(KotlinNativeTarget::class.java).configureEach {
                val isHostTarget = konanTarget == hostTarget
                compilations.getByName("main").cinterops.create("gtk4") {
                    definitionFile.set(project.file("src/nativeInterop/cinterop/gtk4.def"))
                    includeDirs(cinteropDir)
                    if (isHostTarget) {
                        val gtkIncludes = gtkIncludeDirs(targetName)
                        if (gtkIncludes.isNotEmpty()) {
                            includeDirs(*gtkIncludes.toTypedArray())
                        }
                        val compilerFlags = gtkCompilerOpts(targetName)
                        if (compilerFlags.isNotEmpty()) {
                            compilerOpts(*compilerFlags.toTypedArray())
                        }
                    }
                }

                if (!isHostTarget) {
                    compilations.configureEach {
                        compileTaskProvider.configure {
                            enabled = false
                            onlyIf("GTK4 targets can only be built on their host OS") { false }
                        }
                    }
                    binaries.configureEach {
                        linkTaskProvider.configure {
                            enabled = false
                            onlyIf("GTK4 targets can only be built on their host OS") { false }
                        }
                    }

                    val nonHostTarget = targetName
                    val capTarget = nonHostTarget.replaceFirstChar { it.uppercaseChar() }
                    val disabledTaskNames = setOf(
                        "${nonHostTarget}Klib",
                        "${nonHostTarget}Cinterop-gtk4Klib",
                        "${nonHostTarget}SourcesJar",
                        "${nonHostTarget}DokkaJavadocJar",
                        "${nonHostTarget}MetadataElements",
                        "generateMetadataFileFor${capTarget}Publication",
                        "generatePomFileFor${capTarget}Publication",
                    )
                    tasks.configureEach {
                        if (name in disabledTaskNames) {
                            enabled = false
                            onlyIf("GTK4 targets can only be built on their host OS") { false }
                        }
                    }
                    tasks.withType(AbstractPublishToMaven::class.java).configureEach {
                        if (name.startsWith("publish${capTarget}PublicationTo") || publication?.name == nonHostTarget) {
                            enabled = false
                            onlyIf("GTK4 targets can only be built on their host OS") { false }
                        }
                    }
                }
            }
        }

        tasks.withType(CInteropProcess::class.java).configureEach {
            if (konanTarget != hostTarget) {
                enabled = false
                onlyIf("GTK4 cinterop requires its target host OS headers") { false }
            }
        }
        Unit
    }
}
