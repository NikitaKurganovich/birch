import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

plugins {
    id("birch.kmp")
    id("birch.compose")
}

kotlin {
    js(IR) { browser() }
    @OptIn(ExperimentalWasmDsl::class)
    wasmJs { browser() }

    // kotlinx-browser exposes the same org.w3c.dom/kotlinx.browser surface on both
    // targets, so the whole DOM renderer lives in commonMain.
    sourceSets {
        commonMain.dependencies {
            api(project(":birch-core"))
            api(project(":birch-interop"))
            api(libs.kotlinx.browser)
        }
    }
}
