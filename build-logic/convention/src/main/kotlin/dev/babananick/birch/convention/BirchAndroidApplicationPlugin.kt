package dev.babananick.birch.convention

import com.android.build.api.dsl.ApplicationExtension
import org.gradle.api.JavaVersion
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinAndroidProjectExtension

class BirchAndroidApplicationPlugin : Plugin<Project> {
    override fun apply(project: Project) = with(project) {
        pluginManager.apply("com.android.application")
        extensions.configure(KotlinAndroidProjectExtension::class.java) {
            jvmToolchain(21)
            compilerOptions {
                jvmTarget.set(JvmTarget.JVM_11)
            }
        }
        extensions.configure(ApplicationExtension::class.java) {
            compileSdk = libs.versions.compileSdk.get().toInt()
            defaultConfig {
                minSdk = libs.versions.minSdk.get().toInt()
                targetSdk = libs.versions.compileSdk.get().toInt()
                versionCode = 2
                versionName = "0.1.1"
            }
            signingConfigs {
                getByName("debug") {
                    enableV1Signing = true
                    enableV2Signing = true
                    enableV3Signing = true
                }
            }
            compileOptions {
                sourceCompatibility = JavaVersion.VERSION_11
                targetCompatibility = JavaVersion.VERSION_11
            }
            lint {
                checkReleaseBuilds = false
                abortOnError = false
            }
        }
        Unit
    }
}
