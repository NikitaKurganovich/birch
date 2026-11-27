# Running the Samples & Tests

All interactive demo screens live under `samples/`:
- **`samples/birch/`** — Core 4-screen Birch multiplatform parity gallery (`:samples:birch:app`, `:samples:birch:android`, `:samples:birch:gtk`, `:samples:birch:raylib`, and `samples/birch/ios/`) running `DemoSelection` (`CounterApp`, `AnimationDemo`, `LayoutGallery`, and `ScrollDemo`) — zero CMP / zero Skiko dependencies.
- **`samples/showcase/interop/`** — Compose Multiplatform bidirectional interop showcase (`:samples:showcase:interop:app` for Web/Desktop JVM/iOS + `:samples:showcase:interop:android`) demonstrating `ComposeView`, `BirchView` (`ComposeDirect` vs `NativeIfAvailable`), and Material 3 escape-hatch widgets (`OutlinedTextField`, `FilterChip`, `LazyVerticalGrid`).
- **`samples/showcase/views/`** — Pure-Birch showcase for Birch-specific view & virtualization primitives (`:samples:showcase:views:app`, `:samples:showcase:views:android`, `:samples:showcase:views:gtk`, `:samples:showcase:views:raylib`) demonstrating `LazyDemo`, `GridDemo`, `Paint` surfaces, `birchTheme`, 2D `Box` overlays, and `DevOverlay`.
- **`samples/native/`** — Hand-written native equivalents (`desktop/` in C11 + raylib, `web/` in vanilla HTML/CSS/JS, `android/` in pure Jetpack Compose).
- **[samples/COMPARISON.md](../../samples/COMPARISON.md)** — Measured comparison of executable/bundle sizes, build times, memory usage, and performance.

## Demo screens (`samples/birch/`)

| Screen | What it exercises |
|---|---|
| `CounterApp` | Basic `Column`, `Row`, `Text`, `Button`, and `mutableStateOf` state updates |
| `AnimationDemo` | `animateFloatAsState` (spring), `animateDpAsState` (tween), `Modifier.scale`, `Crossfade`, `AnimatedVisibility` |
| `LayoutGallery` | Every `Arrangement` mode, `Alignment` cross-axis placement, `SpacedBy` alignment override, and 9 `Alignment2D` `Box` anchors |
| `ScrollDemo` | Bounded `ScrollableColumn` viewport with 60 rows and fixed sibling controls |

Web (`samples/birch/app/src/webMain/.../main.kt` and `samples/native/web/`) also mounts `DevOverlay()` below `DemoSelection`.

## Android Studio run configurations

Local run configurations under `.idea/runConfigurations/` appear in the IDE toolbar after Gradle sync:

| Configuration | Type | Action |
|---|---|---|
| `Samples - Android` | Android App | Builds, installs, and launches `:samples:birch:android` on the selected device/emulator |
| `Samples - Web (js)` | Gradle | Runs `:samples:birch:app:jsBrowserDevelopmentRun` |
| `Samples - Web (wasmJs)` | Gradle | Runs `:samples:birch:app:wasmJsBrowserDevelopmentRun` |
| `Samples - Desktop (Linux)` | Gradle | Runs `:samples:birch:raylib:runDebugExecutableLinuxX64` |

## Gradle commands (Birch samples)

Run all commands from the repository root with JDK 21 active (`JAVA_HOME`).

### Web (`js` IR and `wasmJs`)

```bash
./gradlew :samples:birch:app:jsBrowserDevelopmentRun       # JS dev server at http://localhost:8080
./gradlew :samples:birch:app:wasmJsBrowserDevelopmentRun   # WasmJS dev server at http://localhost:8080
```

Stop one dev server before starting the other (both bind port `8080`). For production webpack bundles:

```bash
./gradlew :samples:birch:app:jsBrowserProductionWebpack
./gradlew :samples:birch:app:wasmJsBrowserProductionWebpack
```

### Android

```bash
./gradlew :samples:birch:android:assembleDebug
./gradlew :samples:birch:android:installDebug
adb shell am start -n birch.sample.birchandroid/.MainActivity
```

### Desktop (raylib)

```bash
./gradlew :samples:birch:raylib:runDebugExecutableLinuxX64     # Linux
./gradlew :samples:birch:raylib:runDebugExecutableMacosArm64   # macOS (Apple Silicon)
./gradlew :samples:birch:raylib:runDebugExecutableMingwX64     # Windows
```

To link without launching (output lands in `samples/birch/raylib/build/bin/<target>/debugExecutable/`):

```bash
./gradlew :samples:birch:raylib:linkDebugExecutableLinuxX64
./samples/birch/raylib/build/bin/linuxX64/debugExecutable/raylib.kexe
```

Optional CLI flag for `:samples:birch:raylib`: `--devtools` (mount `DevOverlay()`).

### Desktop (GTK4)

```bash
./gradlew :samples:birch:gtk:runDebugExecutableLinuxX64     # Linux
./gradlew :samples:birch:gtk:linkDebugExecutableLinuxX64    # link only -> samples/birch/gtk/build/bin/linuxX64/debugExecutable/gtk.kexe
```

Optional CLI flags for `:samples:birch:gtk`: `--css <path>` (load a GTK4 CSS override file) and `--devtools` (mount `DevOverlay()`).

### iOS (macOS + Xcode)

```bash
./gradlew :samples:birch:app:linkDebugFrameworkIosSimulatorArm64   # or IosArm64 / IosX64
open samples/birch/ios/BirchExample.xcodeproj                       # pick a Simulator and press Run
```

Xcode's first build phase executes `samples/birch/ios/build-frameworks.sh`, which runs the matching Gradle link task and embeds `BirchExample.framework` automatically.

## Feature showcases (`samples/showcase/`)

### CMP Interop Showcase (`samples/showcase/interop/`)

```bash
./gradlew :samples:showcase:interop:app:runDesktop                       # Desktop JVM CMP host
./gradlew :samples:showcase:interop:app:jsBrowserProductionWebpack       # Web (Kotlin/JS + CMP)
./gradlew :samples:showcase:interop:app:wasmJsBrowserProductionWebpack   # Web (Kotlin/Wasm + CMP)
./gradlew :samples:showcase:interop:android:assembleDebug                # Android (birch.sample.interop)
```

### Pure-Birch Views Showcase (`samples/showcase/views/`)

```bash
./gradlew :samples:showcase:views:app:jsBrowserProductionWebpack         # Web (Kotlin/JS, zero Skiko)
./gradlew :samples:showcase:views:app:wasmJsBrowserProductionWebpack     # Web (Kotlin/Wasm, zero Skiko)
./gradlew :samples:showcase:views:android:assembleDebug                  # Android (birch.sample.views, zero Skiko)
./gradlew :samples:showcase:views:gtk:runDebugExecutableLinuxX64         # Desktop GTK4 (Linux)
./gradlew :samples:showcase:views:raylib:runDebugExecutableLinuxX64      # Desktop raylib (Linux)
```

## Native reference samples (`samples/native/`)

- **Desktop (C11 + raylib, Linux / macOS / Windows):**
  ```bash
  make -C samples/native/desktop run       # release build + run
  make -C samples/native/desktop debug     # debug build
  ```
- **Web (vanilla HTML / CSS / JS):**
  ```bash
  python3 -m http.server 8081 -d samples/native/web
  ```
- **Android (pure Jetpack Compose):**
  ```bash
  ./gradlew :samples:native:android:assembleDebug
  ./gradlew :samples:native:android:installDebug
  adb shell am start -n birch.sample.nativeandroid/.MainActivity
  ```

## Running tests

Unit tests run on plain JVM (no Android SDK, browser, or raylib required), plus native GTK4 tests on Linux:

```bash
./gradlew :birch-core:jvmTest        # 39 tests: Applier, TreeComposition, Modifier.scale, DevTools, FlexLiteLayout, LazyList
./gradlew :birch-animation:jvmTest   # 10 tests: Animatable, tween, spring, interruption, converters, LazyListScrollAnimation
./gradlew :birch-gtk:linuxX64Test    # 10 tests: GTK4 CSS contract, lazy lists, node lifecycle, refcounting
```

## Key files & symbols

- `samples/birch/app/src/commonMain/kotlin/birch/example/samples/DemoSelection.kt` — `DemoSelection`
- `samples/birch/app/src/webMain/kotlin/birch/example/web/main.kt` — Web entry point (`main`)
- `samples/birch/raylib/src/nativeMain/kotlin/birch/example/raylib/Main.kt` — Desktop (raylib) entry point (`main`)
- `samples/birch/gtk/src/nativeMain/kotlin/birch/example/gtk/Main.kt` — Desktop (GTK4) entry point (`main`)
- `samples/birch/app/src/iosMain/kotlin/birch/example/ios/BirchExampleApp.kt` — `BirchExampleApp`
- `samples/birch/android/src/main/kotlin/birch/example/android/MainActivity.kt` — `MainActivity`
- `samples/native/desktop/src/main.c` — Native C + raylib desktop sample
- `samples/native/web/index.html` — Native HTML/CSS/JS web sample
- `samples/native/android/src/main/kotlin/birch/sample/nativeandroid/MainActivity.kt` — Native Jetpack Compose sample
- `samples/COMPARISON.md` — Benchmark & metrics comparison
- `.idea/runConfigurations/` — Shared IDE run configurations
