import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

plugins {
    id("birch.kmp")
    id("birch.compose") // Compose runtime compiler plugin; no Compose UI / Skiko.
    id("birch.android.library")
    id("birch.publish")
}

description = "Birch composition bindings for localized resources; open-target, zero Compose UI."

kotlin {
    jvm()
    js(IR) {
        browser {
            testTask {
                useKarma { useChromeHeadlessNoSandbox() }
            }
        }
    }
    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        browser {
            testTask {
                useKarma { useChromeHeadlessNoSandbox() }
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
            api(project(":birch-resources-core"))
            api(libs.compose.runtime)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.coroutines.test)
        }
        jvmTest.dependencies {
            implementation(project(":birch-compose"))
        }
    }
}
