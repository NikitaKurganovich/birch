# Birch

**Declarative UI for Kotlin Multiplatform, rendered natively everywhere.**

Birch runs your UI on the Compose Runtime (`androidx.compose.runtime` only — no
Compose UI) and hands the resulting widget tree to per-platform renderers built on
each platform's own toolkit:

| Target            | Renderer                                            | Module           |
|-------------------|-----------------------------------------------------|------------------|
| Web (js IR + wasmJs) | DOM via kotlinx-browser                          | `birch-web`      |
| Android           | Jetpack Compose UI (mirror renderer)                | `birch-android`  |
| Desktop (Linux / macOS / Windows) | raylib (Kotlin/Native cinterop)       | `birch-raylib`   |
| iOS               | UIKit-backed views (BirchKit framework)             | `birch-ios`      |

One composable — rendered natively by all four:

```kotlin
@Composable
fun CounterApp() {
    var count by remember { mutableStateOf(0) }
    Column(modifier = Modifier.padding(all = 24.dp), spacing = 16.dp) {
        Text("Taps: $count", textStyle = TextStyle(fontSize = 18.dp))
        Button(onClick = { count++ }) { Text("Increment") }
    }
}
```

## Why

Compose's runtime (state, recomposition, appliers) is excellent and multiplatform,
but its widget layer (`compose.ui`) draws everything itself with Skia. Birch keeps
the runtime and swaps the drawing layer per platform: native DOM elements on web,
real SwiftUI-backed `UIView`s on iOS, Compose UI on Android (Skia-drawn — fast,
but not platform widgets), and a raylib immediate-mode scene on desktop — while
staying a small, inspectable library instead of a framework.

- **Redwood-style node tree**: `BirchApplier` applies composition into
  renderer-neutral `BirchNode`s; renderers subclass widget contracts and sync
  native peers in lifecycle hooks.
- **Style ≠ Modifier**: `Modifier` is structure (padding/size/grow); the
  `style { }` DSL is paint (colors, gradients, glass). See docs/THEMING.md.
- **Typed, open theming**: `TokenKey<T>` + `StyleKey` slots, no Material
  monolith. On the web, tokens surface as `--birch-*` CSS variables.

## Layout

```
birch/
├── build-logic/          Kotlin convention plugins (birch.kmp, birch.compose, android …)
├── birch-core/           Composition runtime: BirchNode/BirchApplier, widgets, Modifier, Style, Theme
├── birch-web/            DOM renderer (js IR + wasmJs, written once)
├── birch-android/        Compose UI mirror renderer + BirchView
├── birch-raylib/         raylib cinterop + immediate-mode host (BirchRaylib.runWindow)
├── birch-ios/            UIKit-backed widget peers + BirchKit framework
├── samples/              every demo screen + web/desktop/iOS entry points
├── example-android/      Android app module
├── example-ios/          Xcode shell (open BirchExample.xcodeproj and Run)
└── docs/                 ARCHITECTURE.md · THEMING.md · native-setup.md
```

## Building

See docs/native-setup.md for the full matrix. Quick checks:

```bash
./gradlew :birch-core:jvmTest                          # core tests
./gradlew :birch-web:compileKotlinJs \
          :birch-web:compileKotlinWasmJs               # both web targets
./gradlew :samples:jsBrowserDevelopmentRun         # run the web sample
./gradlew :example-android:assembleDebug               # APK (needs Android SDK)
./gradlew :samples:linkDebugExecutableLinuxX64   # desktop sample (needs raylib)
# macOS: :samples:linkDebugExecutableMacosArm64 (or MacosX64)
# Windows: :samples:linkDebugExecutableMingwX64
./gradlew :birch-ios:assemble                          # BirchKit framework (needs macOS/Xcode)
open example-ios/BirchExample.xcodeproj                # iOS app shell (macOS + Xcode)
```

Targets are gated: `birch.android.enabled` and `birch.raylib.enabled`
(`gradle.properties`) exclude toolchains you don't have.

> JDK note: Gradle must run on JDK 17–21 (this repo pins JDK 21); a JDK 27 on the
> path breaks the Kotlin daemon with `IllegalArgumentException: 27.0.1.0.2`.

## Status

**v1 is complete** — see PROJECT.md for the live checklist. Every target builds:
core tree tests are green, web/Android/Desktop compile and run, and the iOS
renderer ships as the `BirchKit` framework behind the runnable
`example-ios/BirchExample.xcodeproj` shell. The remaining work is v2 scope
(positionable `Box` overlays, SwiftUI mirror renderer and `UIGlassEffect`),
tracked in docs/ARCHITECTURE.md §6.
