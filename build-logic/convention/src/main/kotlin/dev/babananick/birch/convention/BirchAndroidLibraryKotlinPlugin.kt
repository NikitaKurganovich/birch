package dev.babananick.birch.convention

import com.android.build.api.dsl.LibraryExtension
import org.gradle.api.JavaVersion
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinAndroidProjectExtension

/**
 * Android library module with a single-platform (non-KMP) Kotlin setup:
 * `com.android.library` with AGP 9 built-in Kotlin, bytecode aligned at JVM 11.
 * For KMP modules with an Android target, use [BirchAndroidLibraryPlugin] instead.
 */
class BirchAndroidLibraryKotlinPlugin : Plugin<Project> {
    override fun apply(project: Project) = with(project) {
        pluginManager.apply("com.android.library")
        extensions.configure(KotlinAndroidProjectExtension::class.java) {
            jvmToolchain(21)
            compilerOptions {
                jvmTarget.set(JvmTarget.JVM_11)
            }
        }
        extensions.configure(LibraryExtension::class.java) {
            val suffix = project.path.trimStart(':').replace(':', '.').replace('-', '.')
            namespace = if (suffix.startsWith("birch.")) {
                "dev.babananick.$suffix"
            } else {
                "dev.babananick.birch.$suffix"
            }
            compileSdk = libs.versions.compileSdk.get().toInt()
            defaultConfig {
                minSdk = libs.versions.minSdk.get().toInt()
            }
            compileOptions {
                sourceCompatibility = JavaVersion.VERSION_11
                targetCompatibility = JavaVersion.VERSION_11
            }
            testOptions {
                // Local JVM unit tests run against the stub android.jar; Compose
                // runtime calls android.os.Trace internally, which otherwise fails
                // with "not mocked". Default values keep those tests on the JVM.
                unitTests.isReturnDefaultValues = true
            }
        }
        Unit
    }
}
