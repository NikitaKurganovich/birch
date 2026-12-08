import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

plugins {
    id("birch.kmp")
    id("birch.compose")
    id("birch.android.library")
    id("birch.publish")
}

description = "Brownfield multi-root interoperability core, screen controllers, and native host slots for Birch."

kotlin {
    jvm()
    js(IR) {
        browser {
            testTask {
                useKarma {
                    useChromeHeadlessNoSandbox()
                }
            }
        }
    }
    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        browser {
            testTask {
                useKarma {
                    useChromeHeadlessNoSandbox()
                }
            }
        }
    }
    iosArm64()
    iosSimulatorArm64()
    macosArm64()
    linuxX64()
    mingwX64()

    sourceSets {
        commonMain.dependencies {
            api(project(":birch-core"))
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.coroutines.test)
        }
    }
}
