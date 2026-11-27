import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("birch.kmp")
    id("birch.compose")
    id("birch.cmp")
    id("birch.android.library")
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
        }
    }

    androidTarget {
        compilerOptions {
            jvmTarget = JvmTarget.JVM_21
        }
    }
    jvm {
        compilerOptions {
            jvmTarget = JvmTarget.JVM_21
        }
    }
    js(IR) {
        browser()
    }
    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        browser()
    }
    iosArm64()
    iosSimulatorArm64()

    val hostOs = System.getProperty("os.name").lowercase()
    val hostArch = System.getProperty("os.arch").lowercase()
    val desktopRuntime = when {
        hostOs.contains("linux") && (hostArch == "aarch64" || hostArch == "arm64") ->
            libs.cmp.desktop.linux.arm64
        hostOs.contains("linux") ->
            libs.cmp.desktop.linux.x64
        hostOs.contains("mac") && (hostArch == "aarch64" || hostArch == "arm64") ->
            libs.cmp.desktop.macos.arm64
        hostOs.contains("mac") ->
            libs.cmp.desktop.macos.x64
        else ->
            libs.cmp.desktop.windows.x64
    }

    sourceSets {
        commonMain.dependencies {
            api(project(":birch-core"))
            api(project(":birch-interop"))
            api(libs.cmp.ui)
            api(libs.cmp.foundation)
            api(libs.cmp.material3)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.coroutines.test)
        }
        jvmTest.dependencies {
            implementation(libs.cmp.ui.test)
            implementation(desktopRuntime)
        }
        matching { it.name == "iosMain" }.configureEach {
            dependencies {
                api(project(":birch-ios"))
            }
        }
        matching { it.name == "webMain" }.configureEach {
            dependencies {
                api(project(":birch-web"))
            }
        }
    }
}
