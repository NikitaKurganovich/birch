package dev.babananick.birch.convention

import com.android.build.api.dsl.KotlinMultiplatformAndroidLibraryTarget
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

/**
 * Applies the AGP 9 Android-KMP library plugin (`com.android.kotlin.multiplatform.library`)
 * and derives coordinates and SDK settings from the version catalog via `libs`.
 * For single-platform Android modules, prefer [BirchAndroidLibraryKotlinPlugin].
 */
class BirchAndroidLibraryPlugin : Plugin<Project> {
    override fun apply(project: Project) = with(project) {
        pluginManager.apply("birch.kmp")
        pluginManager.apply("com.android.kotlin.multiplatform.library")
        extensions.configure(KotlinMultiplatformExtension::class.java) {
            targets.withType(KotlinMultiplatformAndroidLibraryTarget::class.java).configureEach {
                val suffix = project.path.trimStart(':').replace(':', '.').replace('-', '.')
                namespace = if (suffix.startsWith("birch.")) {
                    "dev.babananick.$suffix"
                } else {
                    "dev.babananick.birch.$suffix"
                }
                compileSdk = libs.versions.compileSdk.get().toInt()
                minSdk = libs.versions.minSdk.get().toInt()
                compilerOptions {
                    jvmTarget.set(JvmTarget.JVM_11)
                }
            }
        }
        Unit
    }
}
