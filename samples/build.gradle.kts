import birch.build.raylibLinkerOpts
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget

plugins {
    id("birch.kmp")
    id("birch.compose")
}

// The single samples module: every Birch demo screen lives here, with entry
// points for web (js+wasmJs) and desktop (raylib, property-gated). The mobile
// shells stay separate modules but consume this one:
//   - example-android depends on samples' androidTarget (needs the AGP library
//     plugin, hence the same conditional below as every birch module).
//   - example-ios links samples' BirchExample framework (see build-frameworks.sh).
val androidEnabled = providers.gradleProperty("birch.android.enabled").getOrElse("false") == "true"
val raylibEnabled = providers.gradleProperty("birch.raylib.enabled").getOrElse("false") == "true"

if (androidEnabled) {
    pluginManager.apply("birch.android.library")
}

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
            group("web") {
                withJs()
                withWasmJs()
            }
            if (raylibEnabled) {
                group("native") {
                    withLinuxX64()
                    withMingwX64()
                    withMacosX64()
                    withMacosArm64()
                }
            }
            group("ios") {
                withIos()
            }
        }
    }

    if (androidEnabled) {
        androidTarget {
            compilerOptions {
                jvmTarget = JvmTarget.JVM_17
            }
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
    // iOS targets are unconditional: the example-ios Xcode shell links the
    // BirchExample framework built from this module on every machine.
    iosArm64()
    iosX64()
    iosSimulatorArm64()

    if (raylibEnabled) {
        // Every desktop OS Kotlin/Native supports for raylib. Only the host's
        // targets actually build; the others are skipped by
        // kotlin.native.ignoreDisabledTargets.
        val raylibTargets = listOf(linuxX64(), mingwX64(), macosX64(), macosArm64())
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
                binaries.framework {
                    baseName = "BirchExample"
                    isStatic = false
                    export(project(":birch-core"))
                }
            }
    }

    sourceSets {
        commonMain.dependencies {
            api(project(":birch-core"))
            api(project(":birch-animation"))
        }
        jsMain.dependencies {
            implementation(project(":birch-web"))
        }
        // The shared native source sets are created lazily by the hierarchy
        // template above, so their dependencies are attached by name. nativeMain
        // only exists when the raylib property is on (matching finds nothing
        // otherwise). iosMain holds the UIKit host bridge
        // (src/iosMain/…/BirchExampleApp.kt).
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

    // Frameworks consumed by the example-ios Xcode shell. The iOS binary links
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
