import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget

plugins {
    id("birch.kmp")
    id("birch.compose")
    id("birch.cmp")
    id("birch.android.library")
}

// The shared Birch samples module: every Birch demo screen lives here, with entry
// points for web (js+wasmJs). Standalone platform shells consume this module:
//   - :samples:birch:android depends on :samples:birch:app's androidTarget.
//   - :samples:birch:gtk consumes :samples:birch:app + :birch-gtk.
//   - :samples:birch:raylib consumes :samples:birch:app + :birch-raylib.
//   - samples/birch/ios links :samples:birch:app's BirchExample framework (see build-frameworks.sh).

kotlin {
    // Custom hierarchy template — defining one REPLACES the default, whose
    // nativeMain would be shared by all native targets. Keeping `native` separate
    // from `ios` allows desktop expect/actual UI (`InteropDemo.native.kt`) and
    // iOS UIKit bridging (`BirchExampleApp.kt`) to compile cleanly without mixing.
    @OptIn(org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi::class)
    applyHierarchyTemplate {
        common {
            withCompilations { true }
            group("cmp") {
                withAndroidTarget()
                group("web") {
                    withJs()
                    withWasmJs()
                }
                group("ios") {
                    withIos()
                }
            }
            group("native") {
                withLinuxX64()
                withMingwX64()
                withMacosArm64()
            }
        }
    }

    androidTarget {
        compilerOptions {
            jvmTarget = JvmTarget.JVM_21
        }
    }
    js(IR) {
        browser {
            binaries.executable()
        }
    }
    @OptIn(org.jetbrains.kotlin.gradle.ExperimentalWasmDsl::class)
    wasmJs {
        browser {
            binaries.executable()
        }
    }
    // iOS targets are unconditional: the samples/birch/ios Xcode shell links the
    // BirchExample framework built from this module on every machine.
    iosArm64()
    iosSimulatorArm64()

    // Desktop native targets compiled as KMP libraries consumed by :samples:birch:gtk
    // and :samples:birch:raylib.
    linuxX64()
    mingwX64()
    macosArm64()
    // macOS example framework alongside the iOS ones (same BirchExample name).
    targets.withType<KotlinNativeTarget>()
        .matching { it.targetName.startsWith("macos") }
        .configureEach {
            binaries.framework {
                baseName = "BirchExample"
                isStatic = false
                export(project(":birch-core"))
            }
        }

    sourceSets {
        commonMain.dependencies {
            api(project(":birch-core"))
            api(project(":birch-animation"))
        }
        matching { it.name == "cmpMain" }.configureEach {
            dependencies {
                implementation(project(":birch-compose"))
            }
        }
        // The shared group source sets (webMain, iosMain) are created
        // lazily by the hierarchy template above, so their dependencies are
        // attached by name. iosMain holds the UIKit host bridge
        // (src/iosMain/…/BirchExampleApp.kt).
        matching { it.name == "webMain" }.configureEach {
            dependencies {
                implementation(project(":birch-web"))
            }
        }
        matching { it.name == "iosMain" }.configureEach {
            dependencies {
                api(project(":birch-ios"))
            }
        }
    }

    // Frameworks consumed by the samples/birch/ios Xcode shell. The iOS binary links
    // the BirchKit klib into itself, so the Swift app only imports `BirchExample`.
    targets.withType<KotlinNativeTarget>()
        .matching { it.targetName.startsWith("ios") }
        .configureEach {
            binaries.framework {
                baseName = "BirchExample"
                isStatic = false
                export(project(":birch-core"))
                export(project(":birch-ios"))
            }
        }
}
