package dev.babananick.birch.convention

import com.android.build.api.dsl.LibraryExtension
import org.gradle.api.JavaVersion
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinAndroidProjectExtension

/**
 * Android library module with a single-platform (non-KMP) Kotlin setup:
 * AGP + org.jetbrains.kotlin.android, targets aligned at JVM 21.
 * For KMP modules with an androidTarget, use [BirchAndroidLibraryPlugin] instead.
 */
class BirchAndroidLibraryKotlinPlugin : Plugin<Project> {
    override fun apply(project: Project) = with(project) {
        pluginManager.apply("birch.android.library")
        pluginManager.apply("org.jetbrains.kotlin.android")
        extensions.configure(KotlinAndroidProjectExtension::class.java) {
            jvmToolchain(21)
            compilerOptions {
                jvmTarget.set(JvmTarget.JVM_21)
            }
        }
        extensions.configure(LibraryExtension::class.java) {
            compileOptions {
                sourceCompatibility = JavaVersion.VERSION_21
                targetCompatibility = JavaVersion.VERSION_21
            }
        }
        Unit
    }
}
