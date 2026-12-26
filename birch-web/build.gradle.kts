import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

plugins {
    id("birch.kmp")
    id("birch.compose")
    id("birch.publish")
}

description = "Native DOM renderer for Kotlin/JS and Kotlin/WasmJs web targets in Birch."

kotlin {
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

    // kotlinx-browser exposes the same org.w3c.dom/kotlinx.browser surface on both
    // targets, so the whole DOM renderer lives in commonMain.
    sourceSets {
        commonMain.dependencies {
            api(projects.birchCore)
            api(projects.birchInterop)
            api(libs.kotlinx.browser)
        }
        commonTest.dependencies {
            implementation(projects.birchTest)
            implementation(libs.kotlin.test)
            implementation(libs.coroutines.test)
        }
    }
}
