# Running the Birch samples

The demo screens live in the `samples` module (`CounterApp`, `AnimationDemo`,
`LayoutGallery`, `ScrollDemo`). The web and desktop entries mount
`DemoSelection`, which switches between them at runtime; the Android shell
(`example-android`) mounts `CounterApp` directly.

## Android Studio run configurations

Shared configurations are checked in under `.idea/runConfigurations/`. After
opening the project and syncing Gradle they appear in the run-configuration
dropdown:

| Configuration            | Type        | What it does                                   |
|--------------------------|-------------|------------------------------------------------|
| `Samples - Android`      | Android App | Builds, installs, and launches `example-android` on the selected device/emulator |
| `Samples - Web (js)`     | Gradle      | `:samples:jsBrowserDevelopmentRun`             |
| `Samples - Web (wasmJs)` | Gradle      | `:samples:wasmJsBrowserDevelopmentRun`         |
| `Samples - Desktop (Linux)` | Gradle   | `:samples:runDebugExecutableLinuxX64`          |

The web configurations start the webpack dev server and keep running until you
stop them. Open <http://localhost:8080> (only one of the two can use the port at
a time). The desktop configuration needs raylib installed and a Kotlin/Native
toolchain (see `docs/native-setup.md`).

## Gradle commands

Run everything from the repository root. Use JDK 17–21 (the repo is built with
JDK 21); a newer JDK breaks the Kotlin daemon.

### Android

```bash
./gradlew :example-android:assembleDebug    # build the APK
./gradlew :example-android:installDebug     # install on the attached device/emulator
adb shell am start -n birch.example.android/.MainActivity   # launch it
```

Or pick `Samples - Android` in Android Studio, which installs and launches in
one step.

### Web

```bash
./gradlew :samples:jsBrowserDevelopmentRun      # js (IR) dev server
./gradlew :samples:wasmJsBrowserDevelopmentRun  # wasmJs dev server
```

Both serve the app at <http://localhost:8080>. Stop one before starting the
other. For a production bundle use `:samples:jsBrowserProductionWebpack` or
`:samples:wasmJsBrowserProductionWebpack`.

### Desktop (raylib)

```bash
./gradlew :samples:runDebugExecutableLinuxX64     # Linux
./gradlew :samples:runDebugExecutableMacosArm64   # macOS (Apple silicon)
./gradlew :samples:runDebugExecutableMacosX64     # macOS (Intel)
./gradlew :samples:runDebugExecutableMingwX64     # Windows
```

To link without running:

```bash
./gradlew :samples:linkDebugExecutableLinuxX64
samples/build/bin/linuxX64/debugExecutable/samples.kexe
```

The binary lands under `samples/build/bin/<target>/debugExecutable/` (`.exe` on
Windows). raylib setup, custom install paths, and the Windows DLL caveat are in
`docs/native-setup.md` §4.

### iOS

Android Studio cannot run the iOS shell. Build the shared framework with Gradle,
then run the Xcode project:

```bash
./gradlew :samples:linkDebugFrameworkIosSimulatorArm64   # or IosArm64 / IosX64
open example-ios/BirchExample.xcodeproj                  # then Run in Xcode
```

The Xcode build phase calls the matching Gradle link task automatically.

### Tests

```bash
./gradlew :birch-core:jvmTest
./gradlew :birch-animation:jvmTest
```

## Target gates

`birch.android.enabled` and `birch.raylib.enabled` in `gradle.properties`
control whether the Android and raylib trees are included. Override them per
invocation when the toolchain is missing:

```bash
./gradlew :samples:jsBrowserDevelopmentRun -Pbirch.android.enabled=false -Pbirch.raylib.enabled=false
```
