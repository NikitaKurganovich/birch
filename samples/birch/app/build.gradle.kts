import birch.convention.raylibLinkerOpts
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget

plugins {
    id("birch.kmp")
    id("birch.compose")
    id("birch.cmp")
    id("birch.android.library")
}

// The shared Birch samples module: every Birch demo screen lives here, with entry
// points for web (js+wasmJs), desktop (raylib) and Android. The mobile shells
// stay separate modules under samples/birch/ and consume this one:
//   - :samples:birch:android depends on :samples:birch:app's androidTarget.
//   - samples/birch/ios links :samples:birch:app's BirchExample framework (see build-frameworks.sh).

kotlin {
    // Custom hierarchy template — defining one REPLACES the default, whose
    // nativeMain would be shared by all native targets (the raylib entry
    // imports birch-raylib + cinterop, which must not compile on iOS). The
    // structure otherwise mirrors the default (common catches every target,
    // web group for js+wasmJs) so other targets keep their commonMain edges;
    // groups are per native platform family instead: desktop-native (raylib
    // today; a future GTK renderer entry would live here too) vs iOS.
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

    // Every desktop OS Kotlin/Native supports for raylib. Only the host's
    // targets actually build; the others are skipped by
    // kotlin.native.ignoreDisabledTargets.
    val raylibTargets = listOf(linuxX64(), mingwX64(), macosArm64())
    raylibTargets.forEach { target ->
        target.binaries.executable {
            entryPoint = "birch.example.raylib.main"
            // Cinterop commonization (enabled for IDE resolution of
            // raylib.*) no longer propagates the library's cinterop
            // linkerOpts to this link step, so link the static lib here.
            linkerOpts.addAll(raylibLinkerOpts(target.targetName))
        }
    }
    // macOS example framework alongside the iOS ones (same BirchExample name).
    targets.withType<KotlinNativeTarget>()
        .matching { it.targetName.startsWith("macos") }
        .configureEach {
            val macTargetName = targetName
            binaries.framework {
                baseName = "BirchExample"
                isStatic = false
                export(project(":birch-core"))
                linkerOpts.addAll(raylibLinkerOpts(macTargetName))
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
        // The shared group source sets (webMain, nativeMain, iosMain) are created
        // lazily by the hierarchy template above, so their dependencies are
        // attached by name. iosMain holds the UIKit host bridge
        // (src/iosMain/…/BirchExampleApp.kt).
        matching { it.name == "webMain" }.configureEach {
            dependencies {
                implementation(project(":birch-web"))
            }
        }
        matching { it.name == "nativeMain" }.configureEach {
            dependencies {
                implementation(project(":birch-raylib"))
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
