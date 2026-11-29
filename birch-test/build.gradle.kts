import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("birch.kmp")
    id("birch.compose")
}

kotlin {
    jvm {
        compilerOptions {
            jvmTarget = JvmTarget.JVM_21
        }
    }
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
            api(libs.kotlin.test)
            api(libs.coroutines.test)
        }
        jvmMain.dependencies {
            api(kotlin("test-junit"))
        }
        jsMain.dependencies {
            api(kotlin("test-js"))
        }
        wasmJsMain.dependencies {
            api(kotlin("test-wasm-js"))
        }
    }
}
