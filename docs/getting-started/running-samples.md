# Running the Samples & Tests

All interactive demo screens live under `samples/`:
- **`samples/birch/`** — Core 4-screen Birch multiplatform parity gallery (`:samples:birch:app`, `:samples:birch:android`, `:samples:birch:gtk`, and `samples/birch/ios/`) running `DemoSelection` (`CounterApp`, `AnimationDemo`, `LayoutGallery`, and `ScrollDemo`) — zero CMP / zero Skiko dependencies.
- **`samples/showcase/interop/`** — Unified Native + Compose Multiplatform interop showcase (`:samples:showcase:interop:shared`, `:samples:showcase:interop:app` for Web JS/Wasm, Desktop JVM, iOS `BirchInteropShowcase.framework`, `:samples:showcase:interop:android` for Compose + Legacy Android `ViewGroup`, plus pure C11 desktop host `:samples:showcase:interop:gtk`) demonstrating `BirchScreen` / `NativeSlot`, Shadow DOM & Light DOM `<slot>`, `BirchScreenView`, `BirchAndroidView`, `ComposeView`, `BirchView`, and Material 3 escape-hatch widgets.
- **`samples/showcase/views/`** — Pure-Birch showcase for Birch-specific view & virtualization primitives (`:samples:showcase:views:app`, `:samples:showcase:views:android`, `:samples:showcase:views:gtk`) demonstrating `LazyDemo`, `GridDemo`, `Paint` surfaces, `birchTheme`, 2D `Box` overlays, and `DevOverlay`.
- **`samples/native/`** — Hand-written native equivalents (`web/` in vanilla HTML/CSS/JS, `android/` in pure Jetpack Compose).
- **[samples/COMPARISON.md](../../samples/COMPARISON.md)** — Measured comparison of executable/bundle sizes, build times, memory usage, and performance.

## Demo screens (`samples/birch/`)

| Screen | What it exercises |
|---|---|
| `CounterApp` | Basic `Column`, `Row`, `Text`, `Button`, native `Switch`, `Checkbox`, `RadioButton`, and `mutableStateOf` state updates |
| `AnimationDemo` | `animateFloatAsState` (spring), `animateDpAsState` (tween), `Modifier.scale`, `Crossfade`, `AnimatedVisibility` |
| `LayoutGallery` | Every `Arrangement` mode, `Alignment` cross-axis placement, `SpacedBy` alignment override, and 9 `Alignment2D` `Box` anchors |
| `ScrollDemo` | Bounded `ScrollableColumn` viewport with 60 rows and fixed sibling controls |

Web (`samples/birch/app/src/webMain/.../main.kt` and `samples/native/web/`) also mounts `DevOverlay()` below `DemoSelection`.

## IDE run configurations (`.idea/runConfigurations/`)

Shared Android Studio / IntelliJ IDEA run configurations are tracked in git under `.idea/runConfigurations/*.xml` (organized by folder) and appear in the IDE run toolbar automatically after Gradle sync:

### `Samples - Birch`
| Configuration | Type | Action |
|---|---|---|
| `Samples - Android (Birch)` | Android App | Builds, installs, and launches `:samples:birch:android` (`dev.babananick.birch.sample.birchandroid`) |
| `Samples - Desktop GTK4 (Linux)` | Gradle | Runs `:samples:birch:gtk:runDebugExecutableLinuxX64` |
| `Samples - Desktop GTK4 (macOS)` | Gradle | Runs `:samples:birch:gtk:runDebugExecutableMacosArm64` |
| `Samples - Desktop GTK4 (Windows)` | Gradle | Runs `:samples:birch:gtk:runDebugExecutableMingwX64` |
| `Samples - Web (js)` | Gradle | Runs `:samples:birch:app:jsBrowserDevelopmentRun` (`http://localhost:8080`) |
| `Samples - Web (wasmJs)` | Gradle | Runs `:samples:birch:app:wasmJsBrowserDevelopmentRun` (`http://localhost:8080`) |
| `Samples - iOS Framework (Simulator)` | Gradle | Runs `:samples:birch:app:linkDebugFrameworkIosSimulatorArm64` |

### `Samples - Native`
| Configuration | Type | Action |
|---|---|---|
| `Samples - Android (Native Compose)` | Android App | Builds, installs, and launches `:samples:native:android` (`dev.babananick.birch.sample.nativeandroid`) |
| `Samples - Web (Native Vanilla)` | Shell Script | Runs `python3 -m http.server 8081 -d samples/native/web` |

### `Showcase - Views`
| Configuration | Type | Action |
|---|---|---|
| `Showcase Views - Android` | Android App | Builds & launches `:samples:showcase:views:android` (`dev.babananick.birch.sample.views`) |
| `Showcase Views - Desktop GTK4 (Linux)` | Gradle | Runs `:samples:showcase:views:gtk:runDebugExecutableLinuxX64` |
| `Showcase Views - Desktop GTK4 (macOS)` | Gradle | Runs `:samples:showcase:views:gtk:runDebugExecutableMacosArm64` |
| `Showcase Views - Desktop GTK4 (Windows)` | Gradle | Runs `:samples:showcase:views:gtk:runDebugExecutableMingwX64` |
| `Showcase Views - Web (js)` | Gradle | Runs `:samples:showcase:views:app:jsBrowserDevelopmentRun` |
| `Showcase Views - Web (wasmJs)` | Gradle | Runs `:samples:showcase:views:app:wasmJsBrowserDevelopmentRun` |

### `Showcase - Interop`
| Configuration | Type | Action |
|---|---|---|
| `Showcase Interop - Android` | Android App | Builds & launches `:samples:showcase:interop:android` (`dev.babananick.birch.sample.interop`) |
| `Showcase Interop - Desktop (JVM)` | Gradle | Runs `:samples:showcase:interop:app:runDesktop` |
| `Showcase Interop - Desktop GTK4 C Host (Linux)` | Shell Script | Links `:samples:showcase:interop:gtk:linkDebugSharedLinuxX64` and runs `samples/showcase/interop/gtk/c_host` |
| `Showcase Interop - Web (js)` | Gradle | Runs `:samples:showcase:interop:app:jsBrowserDevelopmentRun` |
| `Showcase Interop - Web (wasmJs)` | Gradle | Runs `:samples:showcase:interop:app:wasmJsBrowserDevelopmentRun` |
| `Showcase Interop - iOS Framework (Simulator)` | Gradle | Runs `:samples:showcase:interop:app:linkDebugFrameworkIosSimulatorArm64` |

### `Tests`
| Configuration | Type | Action |
|---|---|---|
| `Tests - JVM & Compose` | Gradle | Runs `:birch-core:jvmTest`, `:birch-layout-flex:jvmTest`, `:birch-test:jvmTest`, `:birch-interop:jvmTest`, `:birch-animation:jvmTest`, and `:birch-compose:jvmTest` |
| `Tests - Linux Native (GTK4)` | Gradle | Runs `:birch-core:linuxX64Test`, `:birch-layout-flex:linuxX64Test`, `:birch-interop:linuxX64Test`, `:birch-animation:linuxX64Test`, and `:birch-gtk:linuxX64Test` (`BIRCH_REQUIRE_GTK_DISPLAY=1`, `GSK_RENDERER=cairo`) |
| `Tests - Web (JS & Wasm)` | Gradle | Runs `:birch-core`, `:birch-interop`, `:birch-animation`, and `:birch-web` `jsBrowserTest` + `wasmJsBrowserTest` |
| `Tests - iOS Simulator (macOS)` | Gradle | Runs `:birch-ios:iosSimulatorArm64Test` |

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
adb shell am start -n dev.babananick.birch.sample.birchandroid/.MainActivity
```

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
./gradlew :samples:showcase:interop:android:assembleDebug                # Android (dev.babananick.birch.sample.interop — Native + CMP)
./gradlew :samples:showcase:interop:gtk:linkDebugSharedLinuxX64 && make -C samples/showcase/interop/gtk/c_host run
./samples/showcase/interop/ios/build-frameworks.sh                       # iOS (macOS + Xcode)
```

### Pure-Birch Views Showcase (`samples/showcase/views/`)

```bash
./gradlew :samples:showcase:views:app:jsBrowserProductionWebpack         # Web (Kotlin/JS, zero Skiko)
./gradlew :samples:showcase:views:app:wasmJsBrowserProductionWebpack     # Web (Kotlin/Wasm, zero Skiko)
./gradlew :samples:showcase:views:android:assembleDebug                  # Android (dev.babananick.birch.sample.views, zero Skiko)
./gradlew :samples:showcase:views:gtk:runDebugExecutableLinuxX64         # Desktop GTK4 (Linux)
```

Open the **Text fields** tab for input validation, password visibility, phone and currency formatting, and multiline notes. To open it directly on Linux, run `./gradlew :samples:showcase:views:gtk:linkDebugExecutableLinuxX64`, then launch `samples/showcase/views/gtk/build/bin/linuxX64/debugExecutable/gtk.kexe --tab text_fields`. See the [Text Fields guide](../core/text-fields.md).

## Native reference samples (`samples/native/`)

- **Web (vanilla HTML / CSS / JS):**
  ```bash
  python3 -m http.server 8081 -d samples/native/web
  ```
- **Android (pure Jetpack Compose):**
  ```bash
  ./gradlew :samples:native:android:assembleDebug
  ./gradlew :samples:native:android:installDebug
  adb shell am start -n dev.babananick.birch.sample.nativeandroid/.MainActivity
  ```

## Running tests

Unit tests run on plain JVM (no Android SDK or browser required), plus native GTK4 tests on Linux:

```bash
./gradlew :birch-core:jvmTest        # BirchRuntime, Applier, TreeComposition, Modifier.scale, DevTools, LazyList
./gradlew :birch-layout-flex:jvmTest # Flex-lite layout, flow, custom layout, and fuzz tests
./gradlew :birch-interop:jvmTest     # 2 tests: BirchScreen props/events/remember, BackHandler, NativeSlot
./gradlew :birch-compose:jvmTest     # 12 tests: BirchView, ComposeView, BirchScreenView, NativeSlot, ThemeBridge
./gradlew :birch-animation:jvmTest   # 10 tests: Animatable, tween, spring, interruption, converters, LazyListScrollAnimation
./gradlew :birch-gtk:linuxX64Test    # 12 tests: GTK4 CSS contract, lazy lists, interop mount/slots, lifecycle, refcounting
```

## Key files & symbols

- `samples/birch/app/src/commonMain/kotlin/dev/babananick/birch/example/samples/DemoSelection.kt` — `DemoSelection`
- `samples/birch/app/src/webMain/kotlin/dev/babananick/birch/example/web/main.kt` — Web entry point (`main`)
- `samples/birch/gtk/src/nativeMain/kotlin/dev/babananick/birch/example/gtk/Main.kt` — Desktop (GTK4) entry point (`main`)
- `samples/birch/app/src/iosMain/kotlin/dev/babananick/birch/example/ios/BirchExampleApp.kt` — `BirchExampleApp`
- `samples/birch/android/src/main/kotlin/dev/babananick/birch/sample/birchandroid/MainActivity.kt` — `MainActivity`
- `samples/native/web/index.html` — Native HTML/CSS/JS web sample
- `samples/native/android/src/main/kotlin/dev/babananick/birch/sample/nativeandroid/MainActivity.kt` — Native Jetpack Compose sample
- `samples/COMPARISON.md` — Benchmark & metrics comparison
- `.idea/runConfigurations/` — Git-tracked shared IDE run configurations (Android Studio / IntelliJ IDEA)
