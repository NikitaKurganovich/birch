# Native Setup

How to get every Birch renderer building and running on a machine. The Gradle
build degrades gracefully: targets whose toolchain is missing are excluded via
Gradle properties (see §6), so a laptop with only a JDK can still build the web
targets.

## 1. JDK

Kotlin 2.2.20 + AGP 8.13 want JDK 17–21. This repo was built with JDK 21:

```bash
export JAVA_HOME=/home/linuxbrew/.linuxbrew/Cellar/openjdk@21/21.0.10/libexec
```

> If you use mise/SDKMAN, make sure Gradle actually sees 17–21 — a JDK 27 in the
> env breaks the Kotlin daemon with a cryptic `IllegalArgumentException: 27.0.1.0.2`.

## 2. Web (no extra setup)

```bash
./gradlew :samples:jsBrowserDevelopmentRun      # webpack dev server
./gradlew :birch-web:compileKotlinWasmJs            # keep the wasm target warm
```

Nothing to install; kotlinx-browser 0.5.0 covers both js and wasmJs.

## 3. Android

- Android Studio (Ladybug+), SDK 36 installed via the SDK manager.
- `local.properties` pointing at the SDK (Android Studio writes it; for CLI):

```bash
echo "sdk.dir=$HOME/Android/Sdk" > local.properties
./gradlew :example-android:assembleDebug
./gradlew :example-android:installDebug   # with a device/emulator attached
```

- Enabled by `birch.android.enabled=true` in `gradle.properties`.

## 3b. Samples module

All demo screens live in one module, `samples` (web js+wasmJs, the raylib
desktop entry, the iOS bridge, and the Android-consumable target):

```bash
./gradlew :samples:compileKotlinJs        # web sample
./gradlew :samples:linkDebugExecutableLinuxX64   # desktop sample
# binary: samples/build/bin/linuxX64/debugExecutable/samples.kexe
```

The mobile shells stay separate: `example-android` (APK, depends on
`:samples`) and `example-ios` (Xcode project, links the `BirchExample`
framework built from `:samples`).

## 4. Desktop (raylib: Linux, macOS, Windows)

`birch-raylib` configures `linuxX64`, `macosX64`, `macosArm64` and `mingwX64`;
build the target(s) your host supports.

**Linux** (Homebrew):

```bash
brew install raylib
export JAVA_HOME=/home/linuxbrew/.linuxbrew/Cellar/openjdk@21/21.0.10/libexec
./gradlew :samples:linkDebugExecutableLinuxX64
# binary: samples/build/bin/linuxX64/debugExecutable/samples.kexe
```

The generated binary gets an rpath to the raylib library directory (plus
`$ORIGIN`), so it runs without `LD_LIBRARY_PATH`:

```bash
ldd samples/build/bin/linuxX64/debugExecutable/samples.kexe | grep raylib
# libraylib.so.620 => /home/linuxbrew/.linuxbrew/lib/libraylib.so.620
```

**macOS** (Homebrew):

```bash
brew install raylib
./gradlew :samples:linkDebugExecutableMacosArm64   # Intel: ...MacosX64
```

**Windows**:

- Install raylib from the official release (`C:\raylib\raylib`) or MSYS2
  (`pacman -S mingw-w64-x86_64-raylib`), then from a Windows host:

```powershell
.\gradlew.bat :samples:linkDebugExecutableMingwX64
```

- If your raylib is a DLL build (e.g. MSYS2 links the import library), `raylib.dll`
  must be next to the `.exe` or on `PATH`. The official static release needs
  neither. There is no rpath on Windows, so the generated `.def` only adds the
  Win32/OpenGL import libraries.

**Pointing Gradle at a custom raylib install** (any OS):

```bash
./gradlew -Dbirch.raylib.root=/opt/raylib ...                       # <root>/include + <root>/lib
./gradlew -Dbirch.raylib.include=/usr/include -Dbirch.raylib.lib=/usr/lib ...
export BIRCH_RAYLIB_ROOT=/opt/raylib                                # same as -Dbirch.raylib.root
```

Discovery order: explicit `birch.raylib.include`/`lib`, then
`birch.raylib.root` / `BIRCH_RAYLIB_ROOT`, then per-OS defaults
(`/home/linuxbrew/.linuxbrew`, `/usr/local`, `/usr`; `/opt/homebrew` and
`/usr/local` on macOS; `C:/raylib/raylib` and `C:/msys64/mingw64` on Windows).
The shared logic lives in `build-logic/.../RaylibLocator.kt` (birch-raylib's
cinterop and the samples' raylib executables both use it — with cinterop
commonization enabled, a cinterop's own `linkerOpts` no longer reach a
consumer's link step).

**IDE navigation into `raylib.*`:** cinterop symbols resolve in the IDE for
shared native source sets only with `kotlin.mpp.enableCInteropCommonization=true`
(already set in `gradle.properties`). After changing it, re-sync the Gradle
project in IntelliJ/Android Studio.

The checked-in `raylib.def` only names the header and the `raylib` Kotlin
package. At build time Gradle writes `build/cinterop/raylib-<target>.def` with
the per-target `linkerOpts` (`-L`, `-lraylib`, rpath, Windows system libraries)
— cinterop ignores `linkerOpts(...)` passed from Gradle, and the explicit
`package = raylib` keeps every target in the same Kotlin package.

Requires a Kotlin/Native toolchain (Gradle downloads it automatically on first
native build). Use `-Pbirch.raylib.enabled=false` to skip the whole tree on
machines without raylib (see §6).

## 5. iOS

The Kotlin side builds the BirchKit renderer for all three Apple targets; you
need Xcode 26+ on macOS:

```bash
./gradlew :birch-ios:assemble        # BirchKit framework on its own
```

The runnable app lives at `example-ios/BirchExample.xcodeproj` — open it and Run.
The first build phase runs `example-ios/build-frameworks.sh`, which maps Xcode's
`SDK_NAME` / `ARCHS` / `CONFIGURATION` to a Kotlin target and builds
`:samples:link<Config>Framework<IosTarget>`. That `BirchExample` framework
bundles the shared UI and the UIKit renderer, and the script stages, embeds and
signs it into the app bundle. It disables the Android and raylib trees, so a Mac
with Xcode but no Android SDK/raylib configures fine.

Xcode launched from the Dock does not inherit a shell `JAVA_HOME`; set it in the
scheme environment or launch Xcode from a terminal (the script also tries
`/usr/libexec/java_home`). Details: `example-ios/README.md`.

## 6. Disabling targets

`settings.gradle.kts` includes the Android tree and the raylib tree only when the
matching property is on:

```properties
birch.android.enabled=true
birch.raylib.enabled=true
```

Flip either to `false` (or export the same name as env var) to build on machines
without the Android SDK or raylib — everything else configures and compiles.

## 7. Tests

```bash
export JAVA_HOME=...  # see §1
./gradlew :birch-core:jvmTest    # tree/recomposition/DevTools tests (11 tests)
./gradlew :birch-animation:jvmTest  # Animatable/easing/converter tests (5 tests)
```

## 8. Bundled fonts (raylib)

`birch-raylib` ships Noto Sans Regular and SemiBold (unhinted, ~431 KB each) in
`birch-raylib/fonts/`, embedded into generated Kotlin (`BirchFontsData.kt`) by the
`generateFonts` Gradle task and loaded via `LoadFontFromMemory` at startup —
no runtime font files needed. Both cuts are licensed under the SIL Open Font
License 1.1 (`birch-raylib/fonts/LICENSE-OFL.txt`); the license file must ship
with any redistribution of the library or a binary that embeds the fonts. Any
font-load failure falls back to raylib's built-in font.
