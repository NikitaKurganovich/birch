package dev.babananick.birch.convention

import com.android.build.api.dsl.LibraryExtension
import org.gradle.api.JavaVersion
import org.gradle.api.Plugin
import org.gradle.api.Project

/**
 * Applies the Android Gradle Plugin library module and derives all coordinates
 * from the version catalog via the type-safe `libs` accessors.
 * For single-platform Android modules, prefer [BirchAndroidLibraryKotlinPlugin].
 */
class BirchAndroidLibraryPlugin : Plugin<Project> {
    override fun apply(project: Project) = with(project) {
        pluginManager.apply("com.android.library")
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
                sourceCompatibility = JavaVersion.VERSION_21
                targetCompatibility = JavaVersion.VERSION_21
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
