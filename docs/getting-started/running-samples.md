# Running the Samples & Tests

All interactive demo screens live under `samples/`:
- **`samples/birch/`** — Core 4-screen Birch multiplatform parity gallery (`:samples:birch:app`, `:samples:birch:android`, `:samples:birch:gtk`, `:samples:birch:raylib`, and `samples/birch/ios/`) running `DemoSelection` (`CounterApp`, `AnimationDemo`, `LayoutGallery`, and `ScrollDemo`) — zero CMP / zero Skiko dependencies.
- **`samples/showcase/interop/`** — Unified Native + Compose Multiplatform interop showcase (`:samples:showcase:interop:shared`, `:samples:showcase:interop:app` for Web JS/Wasm, Desktop JVM, iOS `BirchInteropShowcase.framework`, `:samples:showcase:interop:android` for Compose + Legacy Android `ViewGroup`, plus pure C11 desktop hosts `:samples:showcase:interop:gtk` and `:samples:showcase:interop:raylib`) demonstrating `BirchScreen` / `NativeSlot`, Shadow DOM & Light DOM `<slot>`, `BirchScreenView`, `BirchAndroidView`, `ComposeView`, `BirchView`, and Material 3 escape-hatch widgets.
- **`samples/showcase/views/`** — Pure-Birch showcase for Birch-specific view & virtualization primitives (`:samples:showcase:views:app`, `:samples:showcase:views:android`, `:samples:showcase:views:gtk`, `:samples:showcase:views:raylib`) demonstrating `LazyDemo`, `GridDemo`, `Paint` surfaces, `birchTheme`, 2D `Box` overlays, and `DevOverlay`.
- **`samples/native/`** — Hand-written native equivalents (`desktop/` in C11 + raylib, `web/` in vanilla HTML/CSS/JS, `android/` in pure Jetpack Compose).
- **[samples/COMPARISON.md](../../samples/COMPARISON.md)** — Measured comparison of executable/bundle sizes, build times, memory usage, and performance.

## Demo screens (`samples/birch/`)

| Screen | What it exercises |
|---|---|
| `CounterApp` | Basic `Column`, `Row`, `Text`, `Button`, native `Switch`, `Checkbox`, `RadioButton`, and `mutableStateOf` state updates |
| `AnimationDemo` | `animateFloatAsState` (spring), `animateDpAsState` (tween), `Modifier.scale`, `Crossfade`, `AnimatedVisibility` |
| `LayoutGallery` | Every `Arrangement` mode, `Alignment` cross-axis placement, `SpacedBy` alignment override, and 9 `Alignment2D` `Box` anchors |
| `ScrollDemo` | Bounded `ScrollableColumn` viewport with 60 rows and fixed sibling controls |

Web (`samples/birch/app/src/webMain/.../main.kt` and `samples/native/web/`) also mounts `DevOverlay()` below `DemoSelection`.

## Android Studio run configurations

Local run configurations under `.idea/runConfigurations/` appear in the IDE toolbar after Gradle sync:

### Core Birch Samples
| Configuration | Type | Action |
|---|---|---|
| `Samples - Android (Birch)` | Android App | Builds, installs, and launches `:samples:birch:android` (`birch.sample.birchandroid`) |
| `Samples - Desktop GTK4 (Linux)` | Gradle | Runs `:samples:birch:gtk:runDebugExecutableLinuxX64` |
| `Samples - Desktop Raylib (Linux)` | Gradle | Runs `:samples:birch:raylib:runDebugExecutableLinuxX64` |
| `Samples - Web (js)` | Gradle | Runs `:samples:birch:app:jsBrowserDevelopmentRun` (http://localhost:8080) |
| `Samples - Web (wasmJs)` | Gradle | Runs `:samples:birch:app:wasmJsBrowserDevelopmentRun` (http://localhost:8080) |

### Native Counterpart Samples
| Configuration | Type | Action |
|---|---|---|
| `Samples - Android (Native Compose)` | Android App | Builds, installs, and launches `:samples:native:android` (`birch.sample.nativeandroid`) |

### Feature Showcases
| Configuration | Type | Action |
|---|---|---|
| `Showcase Views - Android` | Android App | Builds & launches `:samples:showcase:views:android` (`birch.sample.views`) |
| `Showcase Views - Desktop GTK4 (Linux)` | Gradle | Runs `:samples:showcase:views:gtk:runDebugExecutableLinuxX64` |
| `Showcase Views - Desktop Raylib (Linux)` | Gradle | Runs `:samples:showcase:views:raylib:runDebugExecutableLinuxX64` |
| `Showcase Views - Web (js)` | Gradle | Runs `:samples:showcase:views:app:jsBrowserDevelopmentRun` |
| `Showcase Views - Web (wasmJs)` | Gradle | Runs `:samples:showcase:views:app:wasmJsBrowserDevelopmentRun` |
| `Showcase Interop - Android` | Android App | Builds & launches `:samples:showcase:interop:android` (`birch.sample.interop`) |
| `Showcase Interop - Desktop (JVM)` | Gradle | Runs `:samples:showcase:interop:app:runDesktop` |
| `Showcase Interop - Web (js)` | Gradle | Runs `:samples:showcase:interop:app:jsBrowserDevelopmentRun` |
| `Showcase Interop - Web (wasmJs)` | Gradle | Runs `:samples:showcase:interop:app:wasmJsBrowserDevelopmentRun` |

### Testing
| Configuration | Type | Action |
|---|---|---|
| `Tests - Unit Tests (JVM)` | Gradle | Runs `:birch-core:jvmTest` and `:birch-animation:jvmTest` |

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

### Unified Interop Showcase (`samples/showcase/interop/`)

```bash
./gradlew :samples:showcase:interop:app:runDesktop                       # Desktop JVM (Native Screen + CMP tabs)
./gradlew :samples:showcase:interop:app:jsBrowserDistribution            # Web (Kotlin/JS: Native Web + CMP Interop)
./gradlew :samples:showcase:interop:app:wasmJsBrowserDistribution        # Web (Kotlin/Wasm: Native Web + CMP Interop)
./gradlew :samples:showcase:interop:android:assembleDebug                # Android (birch.sample.interop — Native + CMP)
./gradlew :samples:showcase:interop:gtk:linkDebugSharedLinuxX64 && make -C samples/showcase/interop/gtk/c_host run
./gradlew :samples:showcase:interop:raylib:linkDebugSharedLinuxX64 && make -C samples/showcase/interop/raylib/c_host run
./samples/showcase/interop/ios/build-frameworks.sh                       # iOS (macOS + Xcode)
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
./gradlew :birch-core:jvmTest        # 47 tests: BirchRuntime, Applier, TreeComposition, Modifier.scale, DevTools, FlexLiteLayout, LazyList
./gradlew :birch-interop:jvmTest     # 2 tests: BirchScreen props/events/remember, BackHandler, NativeSlot
./gradlew :birch-compose:jvmTest     # 12 tests: BirchView, ComposeView, BirchScreenView, NativeSlot, ThemeBridge
./gradlew :birch-animation:jvmTest   # 10 tests: Animatable, tween, spring, interruption, converters, LazyListScrollAnimation
./gradlew :birch-gtk:linuxX64Test    # 12 tests: GTK4 CSS contract, lazy lists, interop mount/slots, lifecycle, refcounting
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
