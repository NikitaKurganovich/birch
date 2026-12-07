package dev.babananick.birch.convention

import org.gradle.api.Plugin
import org.gradle.api.Project
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

/**
 * Base convention for Kotlin Multiplatform library modules.
 * Modules declare their own target sets; this plugin applies KGP and locks the
 * Java/Kotlin toolchain to JDK 21 across the project.
 */
class BirchKmpPlugin : Plugin<Project> {
    override fun apply(project: Project) = with(project) {
        pluginManager.apply("org.jetbrains.kotlin.multiplatform")
        extensions.configure(KotlinMultiplatformExtension::class.java) {
            jvmToolchain(21)
            compilerOptions {
                freeCompilerArgs.add("-Xexpect-actual-classes")
            }
        }
        Unit
    }
}
