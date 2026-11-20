import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("birch.kmp")
    id("birch.compose")
}

val androidEnabled = providers.gradleProperty("birch.android.enabled").getOrElse("false") == "true"
if (androidEnabled) {
    pluginManager.apply("birch.android.library")
}

kotlin {
    if (androidEnabled) {
        androidTarget {
            compilerOptions {
                jvmTarget = JvmTarget.JVM_17
            }
        }
    }
    jvm {
        compilerOptions {
            jvmTarget = JvmTarget.JVM_21
        }
    }
    js(IR) { browser() }
    wasmJs { browser() }
    iosArm64()
    iosX64()
    iosSimulatorArm64()
    macosArm64()
    macosX64()
    linuxX64()
    mingwX64()

    sourceSets {
        commonMain.dependencies {
            api(project(":birch-core"))
            api(libs.compose.runtime)
            api(libs.coroutines.core)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.coroutines.test)
        }
    }
}
