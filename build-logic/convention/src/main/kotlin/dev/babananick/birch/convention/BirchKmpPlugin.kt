package dev.babananick.birch.convention

import org.gradle.api.Plugin
import org.gradle.api.Project
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.targets.jvm.KotlinJvmTarget

/**
 * Base convention for Kotlin Multiplatform library modules.
 * Modules declare their own target sets; this plugin applies KGP, locks the
 * Java/Kotlin toolchain to JDK 21, and compiles JVM library targets to JVM 11 bytecode.
 */
class BirchKmpPlugin : Plugin<Project> {
    override fun apply(project: Project) = with(project) {
        pluginManager.apply("org.jetbrains.kotlin.multiplatform")
        extensions.configure(KotlinMultiplatformExtension::class.java) {
            jvmToolchain(21)
            compilerOptions {
                freeCompilerArgs.add("-Xexpect-actual-classes")
            }
            targets.withType(KotlinJvmTarget::class.java).configureEach {
                compilerOptions {
                    jvmTarget.set(JvmTarget.JVM_11)
                    freeCompilerArgs.add("-Xjdk-release=11")
                }
            }
        }
        Unit
    }
}
