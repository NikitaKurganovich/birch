# Build System & Project Layout

Birch is a multi-module Gradle build with all shared configuration centralized in Kotlin convention plugins under `build-logic/`. Individual module `build.gradle.kts` files stay minimal and declarative.

## Module map

```mermaid
flowchart LR
    Root["birch/"] --> BuildLogic["build-logic/<br/>Convention plugins + GtkLocator"]
    Root --> Docs["docs/<br/>Modular documentation indexed by docs/toc.md"]

    subgraph CoreLibs["Core & Shared Modules"]
        BomMod["birch-bom/<br/>Java platform BOM aligning published dev.babananick.birch:* versions"]
        CoreMod["birch-core/<br/>KMP core (9 targets): nodes, applier, widgets, custom layout, style, theme, devtools"]
        FlexMod["birch-layout-flex/<br/>Flex-lite layout engine (jvm, linuxX64, macosArm64, mingwX64)"]
        AnimMod["birch-animation/<br/>KMP animation engine (9 targets): Animatable, specs, easing, transitions"]
        InteropMod["birch-interop/<br/>KMP brownfield interop core (9 targets): BirchScreen, BirchRuntime, NativeSlot"]
    end

    subgraph Renderers["Platform Renderers & Test"]
        WebMod["birch-web/<br/>KMP web renderer (js IR + wasmJs, single commonMain)"]
        AndroidMod["birch-android/<br/>Android library: Jetpack Compose UI mirror compatibility facade + BirchView"]
        ComposeMod["birch-compose/<br/>KMP direct Compose UI renderer & bidirectional CMP interop"]
        GtkMod["birch-gtk/<br/>KMP native GTK4 desktop renderer (linuxX64, macosArm64, mingwX64)"]
        IosMod["birch-ios/<br/>KMP Apple renderer (iosArm64, iosSimulatorArm64) -> BirchKit"]
        SwiftUiMod["birch-swiftui/<br/>Swift source companion (Sources/BirchSwiftUI.swift)"]
        TestMod["birch-test/<br/>KMP renderer contract test harness (jvm, web, native)"]
    end

    subgraph Samples["samples/"]
        SApp["birch/app/<br/>Core 4-screen Birch gallery + web/iOS entry points (BirchExample.framework)"]
        SAnd["birch/android/<br/>Thin Android shell (:samples:birch:app + :birch-android)"]
        SGtk["birch/gtk/<br/>Thin GTK4 desktop shell (:samples:birch:app + :birch-gtk)"]
        SIos["birch/ios/<br/>Thin Xcode shell linking BirchExample.framework"]
        SInterop["showcase/interop/<br/>Bidirectional Birch &lt;-&gt; CMP interop showcase (app + android)"]
        SViews["showcase/views/<br/>Pure-Birch views & virtualization showcase (app + android + gtk, zero Skiko)"]
        SNatWeb["native/web/<br/>Native vanilla HTML/CSS/JS sample"]
        SNatAnd["native/android/<br/>Native pure Jetpack Compose Android sample"]
        SComp["COMPARISON.md<br/>Native vs. Birch size, build time, RAM, and performance report"]
    end

    GtkMod --> FlexMod
    FlexMod --> CoreMod
    Root --> CoreLibs
    Root --> Renderers
    Root --> Samples
```

`FlexLiteLayoutEngine` moved from `:birch-core` to `:birch-layout-flex` in the `dev.babananick.birch.layout.flex` package. GTK uses `implementation(projects.birchLayoutFlex)`. The flex module exposes `:birch-core` as an API dependency because its public types use core contracts such as `dev.babananick.birch.core.layout.LayoutSize`, which remains in core.

GTK's public API exposes no Flex-Lite types. Its Linux x64 publication carries Flex-Lite in the native API variant of Gradle Module Metadata and with compile scope in the Maven POM.

If your code calls the solver directly, migrate its imports to `dev.babananick.birch.layout.flex` and declare `implementation("dev.babananick.birch:birch-layout-flex:<version>")` in a source set targeting only JVM, Linux x64, macOS Arm64, or MinGW x64. Keep `LayoutSize` imports in `dev.babananick.birch.core.layout`. When using `birch-bom`, omit the explicit version. Release and snapshot jobs publish the Flex-Lite root and all four target artifacts, and release staging verification checks that those artifacts are present and the root metadata points to the staged target artifacts. See the [Flex-Lite migration guide](../plans/flex-layout-extraction.md#5-migrating-direct-consumers).

## Convention plugins (`build-logic`)

The build uses **Gradle 9.4.1**, **AGP 9.0.1**, and a **JDK 21** toolchain (`JvmTarget.JVM_11` bytecode on published JVM/Android libraries). `settings.gradle.kts` includes `build-logic` via `includeBuild("build-logic")`. Convention plugins are registered in `build-logic/convention/build.gradle.kts`:

| Plugin ID | Class | Purpose |
|---|---|---|
| `birch.kmp` | `BirchKmpPlugin` | Applies `org.jetbrains.kotlin.multiplatform`, `-Xexpect-actual-classes`, and JVM 11 target bytecode (`-Xjdk-release=11`) |
| `birch.compose` | `BirchComposePlugin` | Applies the Kotlin Compose compiler plugin |
| `birch.cmp` | `BirchCmpPlugin` | Applies the JetBrains Compose Multiplatform Gradle plugin |
| `birch.android.library` | `BirchAndroidLibraryPlugin` | Configures AGP 9's `com.android.kotlin.multiplatform.library` target inside KMP modules (`compileSdk`/`minSdk`, `JVM_11`) |
| `birch.android.library.kotlin` | `BirchAndroidLibraryKotlinPlugin` | Configures pure Android Kotlin library modules (`birch-android`) via `com.android.library` + AGP 9 built-in Kotlin (`JVM_11`) |
| `birch.android.app` | `BirchAndroidApplicationPlugin` | Configures Android application modules (`:samples:birch:android`, `:samples:native:android`) via AGP 9 built-in Kotlin |
| `birch.gtk` | `BirchGtkPlugin` | Applies `birch.kmp`, configures `gtk4` cinterop (`GtkLocator` + `birch_gtk_bridge.h`) per native target, and disables non-host target cinterop/compile/publish tasks so single-OS builds succeed while keeping all desktop targets in Gradle Module Metadata |
| `birch.web.library` | `BirchWebLibraryPlugin` | Configures `js(IR)` ES module + `.d.ts` output for brownfield web interop |
| `birch.publish` | `BirchPublishPlugin` | Configures `dev.babananick.birch` Maven POMs, Dokka Javadoc + sources JARs, `GitHubPackages`, and `localStaging` |

### Type-safe `libs` catalog inside `build-logic`

To avoid string lookups inside `.kt` convention plugins (Gradle issue #15383), `build-logic/convention/build.gradle.kts` adds:

```kotlin
compileOnly(files(libs.javaClass.protectionDomain.codeSource.location))
```

`Libs.kt` then exposes `internal val Project.libs: LibrariesForLibs` via `extensions.getByName("libs")`, giving all convention plugins compile-time access to `gradle/libs.versions.toml`.

## Key build mechanisms

- **Repository mode (`PREFER_PROJECT`):** `settings.gradle.kts` intentionally avoids `FAIL_ON_PROJECT_REPOS` because the Kotlin/JS plugin injects its Node.js distribution repository into the root project during webpack tasks.
- **Gradle Configuration Cache:** `gradle.properties` sets `org.gradle.configuration-cache=true` with parallel Configuration Cache, and `birch-resources-gradle-plugin` is CC-compatible (`javadocJar` & `PluginMarkerDependencyXmlAction`).
- **Type-safe project accessors:** `settings.gradle.kts` enables `TYPESAFE_PROJECT_ACCESSORS`, so all module build scripts reference dependencies via `projects.*` accessors instead of string-based `project(":...")` lookups.
- **Cross-OS native targets:** `kotlin.native.ignoreDisabledTargets=true` in `gradle.properties` lets Linux, macOS, and Windows hosts build their supported native targets without failing on unavailable toolchains.
- **Cinterop commonization & `GtkLocator`:** `gradle.properties` sets `kotlin.mpp.enableCInteropCommonization=true` so IDEs resolve `dev.babananick.birch.gtk.cinterop.*` symbols inside shared `nativeMain` source sets. Because commonized cinterops do not propagate `linkerOpts` from a library `.klib` to downstream executables, `GtkLocator.kt` handles `ValueSource`-backed GTK4 `pkg-config` discovery and host-gated `gtkLinkerOpts` (`isHostNativeTarget`) for `BirchGtkPlugin` and the GTK sample build scripts, so non-host targets never shell out to `pkg-config`.
- **Custom KMP hierarchy in sample modules:** `:samples:birch:app` and `:samples:showcase:views:app` define a custom `applyHierarchyTemplate` splitting targets into `web`, `ios`, and `native` (`linuxX64`, `macosArm64`, `mingwX64`) while remaining 100% pure Birch (zero `:birch-compose` / zero Skiko); thin GTK4 desktop shells (`gtk`) link their renderer cleanly without mixing desktop cinterop code into iOS builds.

## Key files & symbols

- `settings.gradle.kts` — Module list, repository configuration, and `TYPESAFE_PROJECT_ACCESSORS`
- `gradle/libs.versions.toml` — Version catalog
- `gradle.properties` — JVM args, parallel sync, cinterop commonization, and Configuration Cache (`org.gradle.configuration-cache=true` + parallel CC)
- `build-logic/convention/build.gradle.kts` — Plugin registrations
- `build-logic/convention/src/main/kotlin/dev/babananick/birch/convention/` — Convention plugins, `Libs.kt`, `GtkLocator.kt`
- `samples/birch/app/build.gradle.kts` — Custom KMP hierarchy template & framework/executable setup
