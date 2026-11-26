# Environment Setup

Birch compiles across 11 Kotlin targets (JVM, Android, JS, WasmJS, Linux, macOS, Windows, and iOS), and you only need the native toolchains for the platforms you plan to build locally. Web and JVM tests require nothing beyond JDK 21.

## 1. JDK (Required everywhere)

Birch configures a **JDK 21** toolchain (`jvmToolchain(21)` and Java 21 bytecode across all JVM and Android targets).

```bash
export JAVA_HOME=/path/to/jdk-21
java -version
```

> **Watch out for newer JDKs:** A JDK 27 on `PATH` or managed by mise/SDKMAN breaks the Kotlin compiler daemon with `IllegalArgumentException: 27.0.1.0.2`. Always point `JAVA_HOME` at JDK 21.

## 2. Web (`js` IR & `wasmJs`)

No extra setup is required. Gradle downloads Node.js/Yarn automatically, and `kotlinx-browser` `0.5.0` covers both `js` and `wasmJs`.

## 3. Android

- Install **Android Studio** (Ladybug or newer) and **Android SDK 36** (`compileSdk = 36`, `minSdk = 24`).
- Point Gradle at your SDK via `local.properties` (Android Studio writes this automatically on sync):

```bash
echo "sdk.dir=$HOME/Android/Sdk" > local.properties
```

## 4. Desktop (`birch-raylib`)

`birch-raylib` supports `linuxX64`, `macosArm64`, `macosX64`, and `mingwX64`. Gradle downloads the Kotlin/Native toolchain automatically on first build; you only need **raylib** installed locally.

### Installing raylib

- **Linux (Homebrew):**
  ```bash
  brew install raylib
  ```
- **macOS (Homebrew):**
  ```bash
  brew install raylib
  ```
- **Windows:** Install the official raylib release to `C:\raylib\raylib`, or install via MSYS2:
  ```bash
  pacman -S mingw-w64-x86_64-raylib
  ```
  If you link against a DLL build (such as MSYS2's import library), place `raylib.dll` next to the `.exe` or on `PATH`. Official static builds need neither.

### Custom raylib paths

`RaylibLocator` searches standard install prefixes automatically (`/home/linuxbrew/.linuxbrew`, `/opt/homebrew`, `/usr/local`, `/usr`, `C:/raylib/raylib`, `C:/msys64/mingw64`). To override discovery on any OS:

```bash
# Single root containing include/ and lib/ (or src/)
./gradlew -Pbirch.raylib.root=/opt/raylib :samples:birch:raylib:linkDebugExecutableLinuxX64
# Or via environment variable:
export BIRCH_RAYLIB_ROOT=/opt/raylib

# Separate include and library directories:
./gradlew -Pbirch.raylib.include=/usr/include -Pbirch.raylib.lib=/usr/lib :samples:birch:raylib:linkDebugExecutableLinuxX64
```

On Linux and macOS, linked desktop binaries embed an `rpath` to the raylib library directory (plus `$ORIGIN` on Linux), so no `LD_LIBRARY_PATH` is needed at runtime.

### IDE navigation for `raylib.*`

`gradle.properties` enables `kotlin.mpp.enableCInteropCommonization=true` so IntelliJ IDEA and Android Studio resolve `raylib.*` and `birch.gtk.cinterop.*` symbols inside shared native source sets (`nativeMain`). Re-sync Gradle in your IDE after modifying `gradle.properties`.

## 5. Desktop (`birch-gtk`)

`birch-gtk` uses **GTK4** (`>= 4.10` recommended) discovered via `pkg-config --cflags --libs gtk4`:

- **Linux (Arch / Ubuntu / Fedora):** install GTK4 development headers (`gtk4` on Arch, `libgtk-4-dev` on Ubuntu/Debian, `gtk4-devel` on Fedora) plus `pkg-config`.
- **macOS (Homebrew):** `brew install gtk4 pkg-config`
- **Windows (MSYS2):** `pacman -S mingw-w64-x86_64-gtk4 mingw-w64-x86_64-pkgconf`

To override discovery, pass `-Pbirch.gtk.cflags="..."` / `-Pbirch.gtk.libs="..."` (or set `BIRCH_GTK_CFLAGS` / `BIRCH_GTK_LIBS`).

## 6. iOS (`birch-ios` & `samples/birch/ios`)

- Requires **macOS** with **Xcode** (16+ / 26+) and **JDK 21**.
- Non-macOS hosts skip Apple targets automatically via `kotlin.native.ignoreDisabledTargets=true` in `gradle.properties`.
- **Xcode `JAVA_HOME` caveat:** Xcode launched from the Dock/Finder does not inherit your shell `JAVA_HOME`. `samples/birch/ios/build-frameworks.sh` tries `/usr/libexec/java_home -v 21` as a fallback; if that fails, launch Xcode from a terminal with `JAVA_HOME` exported or set it in the Xcode scheme.

## Key files & symbols

- `gradle/libs.versions.toml` — Pinned Kotlin, AGP, Compose Runtime, SDK, and library versions
- `gradle.properties` — Parallel builds, `kotlin.native.ignoreDisabledTargets`, `kotlin.mpp.enableCInteropCommonization`
- `build-logic/convention/src/main/kotlin/birch/convention/RaylibLocator.kt` — `raylibRoot`, `raylibInclude`, `raylibLibDir`, `raylibLinkerOpts`
- `samples/birch/ios/build-frameworks.sh` — Xcode build phase script invoking Gradle for iOS frameworks
