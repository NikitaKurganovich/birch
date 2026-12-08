import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

plugins {
    id("birch.kmp")
    id("birch.compose")
    id("birch.android.library")
    id("birch.web.library")
}

kotlin {
    @OptIn(ExperimentalKotlinGradlePluginApi::class)
    applyHierarchyTemplate {
        common {
            withCompilations { true }
            group("web") {
                withJs()
                withWasmJs()
            }
            group("ios") {
                withIos()
            }
            group("native") {
                withLinuxX64()
                withMingwX64()
                withMacosArm64()
            }
        }
    }

    jvm()
    js(IR) {
        outputModuleName.set("birch-interop-shared")
    }
    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        browser()
    }
    iosArm64()
    iosSimulatorArm64()
    linuxX64()
    mingwX64()
    macosArm64()

    sourceSets {
        commonMain.dependencies {
            api(project(":birch-core"))
            api(project(":birch-interop"))
            api(project(":birch-animation"))
        }
        androidMain.dependencies {
            api(project(":birch-android"))
        }
        matching { it.name == "webMain" }.configureEach {
            dependencies {
                api(project(":birch-web"))
            }
        }
        matching { it.name == "iosMain" }.configureEach {
            dependencies {
                api(project(":birch-ios"))
            }
        }
    }
}