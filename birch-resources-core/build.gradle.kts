import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

plugins {
    id("birch.kmp")
    id("birch.publish")
}

description = "Pure-KMP resource runtime: descriptors, BCP-47 locale matching, CLDR plurals, placeholder formatting."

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
        commonTest.dependencies {
            implementation(libs.kotlin.test)
        }
    }
}
