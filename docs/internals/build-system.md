# Build System & Project Layout

Birch is a multi-module Gradle build with all shared configuration centralized in Kotlin convention plugins under `build-logic/`. Individual module `build.gradle.kts` files stay minimal and declarative.

## Module map

```text
birch/
├── build-logic/          Included Gradle build: convention plugins + RaylibLocator + GtkLocator
├── birch-core/           KMP core (11 targets): nodes, applier, widgets, FlexLiteLayoutEngine, style, theme, devtools
├── birch-animation/      KMP animation engine (11 targets): Animatable, specs, easing, transitions
├── birch-web/            KMP web renderer (js IR + wasmJs, single commonMain implementation)
├── birch-android/        Android library: Jetpack Compose UI mirror renderer + BirchView
├── birch-raylib/         KMP native desktop renderer (linuxX64, macosArm64, macosX64, mingwX64) + Noto Sans fonts
├── birch-gtk/            KMP native GTK4 desktop renderer (linuxX64, macosArm64, macosX64, mingwX64)
├── birch-ios/            KMP Apple renderer (iosArm64, iosSimulatorArm64, iosX64) -> BirchKit framework
├── birch-swiftui/        Swift source companion (`Sources/BirchSwiftUI.swift`) for the SwiftUI backend
├── samples/
│   ├── birch/app/        Core 4-screen Birch sample gallery + web/iOS entry points (exports BirchExample.framework)
│   ├── birch/android/    Thin Android application shell consuming `:samples:birch:app` + `:birch-android`
│   ├── birch/gtk/        Thin GTK4 desktop application shell consuming `:samples:birch:app` + `:birch-gtk`
│   ├── birch/raylib/     Thin raylib desktop application shell consuming `:samples:birch:app` + `:birch-raylib`
│   ├── birch/ios/        Thin Xcode project shell linking `:samples:birch:app`'s `BirchExample.framework`
│   ├── showcase/interop/ Bidirectional Birch <-> CMP interop showcase (`app` + `android`)
│   ├── showcase/views/   Pure-Birch views & virtualization showcase (`app` + `android` + `gtk` + `raylib`, zero Skiko)
│   ├── native/desktop/   Native C11 + raylib sample
│   ├── native/web/       Native vanilla HTML/CSS/JS sample
│   ├── native/android/   Native pure Jetpack Compose Android sample
│   └── COMPARISON.md     Native vs. Birch executable size, build time, RAM, and performance report
└── docs/                 Modular documentation indexed by docs/toc.md
```

## Convention plugins (`build-logic`)

`settings.gradle.kts` includes `build-logic` via `includeBuild("build-logic")`. Seven plugins are registered in `build-logic/convention/build.gradle.kts`:

| Plugin ID | Class | Purpose |
|---|---|---|
| `birch.kmp` | `BirchKmpPlugin` | Applies `org.jetbrains.kotlin.multiplatform` and `-Xexpect-actual-classes` |
| `birch.compose` | `BirchComposePlugin` | Applies the Kotlin Compose compiler plugin |
| `birch.android.library` | `BirchAndroidLibraryPlugin` | Configures Android library target inside KMP modules (`compileSdk`/`minSdk`) |
| `birch.android.library.kotlin` | `BirchAndroidLibraryKotlinPlugin` | Configures pure Android Kotlin library modules (`birch-android`) |
| `birch.android.app` | `BirchAndroidApplicationPlugin` | Configures Android application modules (`:samples:birch:android`, `:samples:native:android`) |
| `birch.raylib` | `BirchRaylibPlugin` | Applies `birch.kmp`, wires `generateFonts` (Base64-embeds `fonts/*.ttf` into `BirchFontsData.kt`), and configures the `raylib` cinterop per native target |
| `birch.gtk` | `BirchGtkPlugin` | Applies `birch.kmp` and configures the `gtk4` cinterop (`GtkLocator` + `birch_gtk_bridge.h`) per native target |

### Type-safe `libs` catalog inside `build-logic`

To avoid string lookups inside `.kt` convention plugins (Gradle issue #15383), `build-logic/convention/build.gradle.kts` adds:

```kotlin
compileOnly(files(libs.javaClass.protectionDomain.codeSource.location))
```

`Libs.kt` then exposes `internal val Project.libs: LibrariesForLibs` via `extensions.getByName("libs")`, giving all convention plugins compile-time access to `gradle/libs.versions.toml`.

## Key build mechanisms

- **Repository mode (`PREFER_PROJECT`):** `settings.gradle.kts` intentionally avoids `FAIL_ON_PROJECT_REPOS` because the Kotlin/JS plugin injects its Node.js distribution repository into the root project during webpack tasks.
- **Cross-OS native targets:** `kotlin.native.ignoreDisabledTargets=true` in `gradle.properties` lets Linux, macOS, and Windows hosts build their supported native targets without failing on unavailable toolchains.
- **Cinterop commonization, `RaylibLocator`, & `GtkLocator`:** `gradle.properties` sets `kotlin.mpp.enableCInteropCommonization=true` so IDEs resolve `raylib.*` and `birch.gtk.cinterop.*` symbols inside shared `nativeMain` source sets. Because commonized cinterops do not propagate `linkerOpts` from a library `.klib` to downstream executables, `RaylibLocator.kt` shares discovery and `raylibLinkerOpts(targetName)` between `BirchRaylibPlugin` and `samples/birch/raylib/build.gradle.kts`, and `GtkLocator.kt` handles GTK4 `pkg-config` discovery and linker flags for `BirchGtkPlugin` and `samples/birch/gtk/build.gradle.kts`.
- **Custom KMP hierarchy in sample modules:** `:samples:birch:app` and `:samples:showcase:views:app` define a custom `applyHierarchyTemplate` splitting targets into `web`, `ios`, and `native` (`linuxX64`, `macosArm64`, `mingwX64`) while remaining 100% pure Birch (zero `:birch-compose` / zero Skiko); thin desktop shells (`gtk` and `raylib`) link their renderer cleanly without mixing desktop cinterop code into iOS builds.

## Key files & symbols

- `settings.gradle.kts` — Module list and repository configuration
- `gradle/libs.versions.toml` — Version catalog
- `gradle.properties` — JVM args, parallel sync, cinterop commonization
- `build-logic/convention/build.gradle.kts` — Plugin registrations
- `build-logic/convention/src/main/kotlin/birch/convention/` — Convention plugins, `Libs.kt`, `RaylibLocator.kt`, `GtkLocator.kt`
- `samples/birch/app/build.gradle.kts` — Custom KMP hierarchy template & framework/executable setup
