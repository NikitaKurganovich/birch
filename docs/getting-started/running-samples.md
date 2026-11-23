# Running the Samples & Tests

All interactive demo screens live in the `:samples` module and are switched at runtime by `DemoSelection` (`CounterApp`, `AnimationDemo`, `LayoutGallery`, and `ScrollDemo`). You can launch them from Android Studio run configurations or directly via Gradle.

## Demo screens

| Screen | What it exercises |
|---|---|
| `CounterApp` | Basic `Column`, `Row`, `Text`, `Button`, and `mutableStateOf` state updates |
| `AnimationDemo` | `animateFloatAsState` (spring), `animateDpAsState` (tween), `Modifier.scale`, `Crossfade`, `AnimatedVisibility` |
| `LayoutGallery` | Every `Arrangement` mode, `Alignment` cross-axis placement, `SpacedBy` alignment override, and 9 `Alignment2D` `Box` anchors |
| `ScrollDemo` | Bounded `ScrollableColumn` viewport with 60 rows and fixed sibling controls |

Web (`samples/src/webMain/.../main.kt`) also mounts `DevOverlay()` below `DemoSelection`.

## Android Studio run configurations

Local run configurations under `.idea/runConfigurations/` appear in the IDE toolbar after Gradle sync:

| Configuration | Type | Action |
|---|---|---|
| `Samples - Android` | Android App | Builds, installs, and launches `example-android` on the selected device/emulator |
| `Samples - Web (js)` | Gradle | Runs `:samples:jsBrowserDevelopmentRun` |
| `Samples - Web (wasmJs)` | Gradle | Runs `:samples:wasmJsBrowserDevelopmentRun` |
| `Samples - Desktop (Linux)` | Gradle | Runs `:samples:runDebugExecutableLinuxX64` |

## Gradle commands

Run all commands from the repository root with JDK 21 active (`JAVA_HOME`).

### Web (`js` IR and `wasmJs`)

```bash
./gradlew :samples:jsBrowserDevelopmentRun       # JS dev server at http://localhost:8080
./gradlew :samples:wasmJsBrowserDevelopmentRun   # WasmJS dev server at http://localhost:8080
```

Stop one dev server before starting the other (both bind port `8080`). For production webpack bundles:

```bash
./gradlew :samples:jsBrowserProductionWebpack
./gradlew :samples:wasmJsBrowserProductionWebpack
```

### Android

```bash
./gradlew :example-android:assembleDebug
./gradlew :example-android:installDebug
adb shell am start -n birch.example.android/.MainActivity
```

### Desktop (raylib)

```bash
./gradlew :samples:runDebugExecutableLinuxX64     # Linux
./gradlew :samples:runDebugExecutableMacosArm64   # macOS (Apple Silicon)
./gradlew :samples:runDebugExecutableMacosX64     # macOS (Intel)
./gradlew :samples:runDebugExecutableMingwX64     # Windows
```

To link without launching (output lands in `samples/build/bin/<target>/debugExecutable/`):

```bash
./gradlew :samples:linkDebugExecutableLinuxX64
./samples/build/bin/linuxX64/debugExecutable/samples.kexe
```

### iOS (macOS + Xcode)

```bash
./gradlew :samples:linkDebugFrameworkIosSimulatorArm64   # or IosArm64 / IosX64
open example-ios/BirchExample.xcodeproj                  # pick a Simulator and press Run
```

Xcode's first build phase executes `example-ios/build-frameworks.sh`, which runs the matching Gradle link task and embeds `BirchExample.framework` automatically.

## Running tests

Unit tests run on plain JVM (no Android SDK, browser, or raylib required):

```bash
./gradlew :birch-core:jvmTest        # 15 tests: Applier, TreeComposition, Modifier.scale, DevTools
./gradlew :birch-animation:jvmTest   # 5 tests: Animatable, tween, spring, interruption, converters
```

## Key files & symbols

- `samples/src/commonMain/kotlin/birch/example/samples/DemoSelection.kt` — `DemoSelection`
- `samples/src/webMain/kotlin/birch/example/web/main.kt` — Web entry point (`main`)
- `samples/src/nativeMain/kotlin/birch/example/raylib/Main.kt` — Desktop entry point (`main`)
- `samples/src/iosMain/kotlin/birch/example/ios/BirchExampleApp.kt` — `BirchExampleApp`
- `example-android/src/main/kotlin/birch/example/android/MainActivity.kt` — `MainActivity`
- `.idea/runConfigurations/` — Shared IDE run configurations
