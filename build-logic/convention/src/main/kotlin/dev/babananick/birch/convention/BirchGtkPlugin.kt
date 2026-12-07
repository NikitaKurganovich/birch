package dev.babananick.birch.convention

import org.gradle.api.Plugin
import org.gradle.api.Project
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget

/**
 * Registers the GTK4 cinterop (`gtk4.def` + `birch_gtk_bridge.h`) on every
 * native target using filtered `pkg-config` include paths, defines, and linker
 * flags from [GtkLocator.kt]. Applies `birch.kmp` itself.
 */
class BirchGtkPlugin : Plugin<Project> {
    override fun apply(project: Project) = with(project) {
        pluginManager.apply("birch.kmp")

        val cinteropDir = project.file("src/nativeInterop/cinterop")
        extensions.configure(KotlinMultiplatformExtension::class.java) {
            targets.withType(KotlinNativeTarget::class.java).configureEach {
                compilations.getByName("main").cinterops.create("gtk4") {
                    definitionFile.set(project.file("src/nativeInterop/cinterop/gtk4.def"))
                    includeDirs(cinteropDir)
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
        }
        Unit
    }
}
