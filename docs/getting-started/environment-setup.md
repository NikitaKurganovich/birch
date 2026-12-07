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

## 4. Desktop (`birch-gtk`)

`birch-gtk` uses **GTK4** (`>= 4.10` recommended) discovered via `pkg-config --cflags --libs gtk4`:

- **Linux (Arch / Ubuntu / Fedora):** install GTK4 development headers (`gtk4` on Arch, `libgtk-4-dev` on Ubuntu/Debian, `gtk4-devel` on Fedora) plus `pkg-config`.
- **macOS (Homebrew):** `brew install gtk4 pkg-config webp-pixbuf-loader`
- **Windows (MSYS2 UCRT64):** `pacman -S mingw-w64-ucrt-x86_64-gtk4 mingw-w64-ucrt-x86_64-pkgconf mingw-w64-ucrt-x86_64-webp-pixbuf-loader`

To override discovery, pass `-Pbirch.gtk.cflags="..."` / `-Pbirch.gtk.libs="..."` / `-Pbirch.gtk.pkgConfig="..."` (or set `BIRCH_GTK_CFLAGS` / `BIRCH_GTK_LIBS` / `BIRCH_GTK_PKG_CONFIG`).

### IDE navigation for `dev.babananick.birch.gtk.cinterop.*`

`gradle.properties` enables `kotlin.mpp.enableCInteropCommonization=true` so IntelliJ IDEA and Android Studio resolve `dev.babananick.birch.gtk.cinterop.*` symbols inside shared native source sets (`nativeMain`). Re-sync Gradle in your IDE after modifying `gradle.properties`.

## 5. iOS (`birch-ios` & `samples/birch/ios`)

- Requires **macOS** with **Xcode** (16+ / 26+) and **JDK 21**.
- Non-macOS hosts skip Apple targets automatically via `kotlin.native.ignoreDisabledTargets=true` in `gradle.properties`.
- **Xcode `JAVA_HOME` caveat:** Xcode launched from the Dock/Finder does not inherit your shell `JAVA_HOME`. `samples/birch/ios/build-frameworks.sh` tries `/usr/libexec/java_home -v 21` as a fallback; if that fails, launch Xcode from a terminal with `JAVA_HOME` exported or set it in the Xcode scheme.

## Key files & symbols

- `gradle/libs.versions.toml` — Pinned Kotlin, AGP, Compose Runtime, SDK, and library versions
- `gradle.properties` — Parallel builds, `kotlin.native.ignoreDisabledTargets`, `kotlin.mpp.enableCInteropCommonization`
- `build-logic/convention/src/main/kotlin/dev/babananick/birch/convention/GtkLocator.kt` — `gtkIncludeDirs`, `gtkDefineOpts`, `gtkCompilerOpts`, `gtkLinkerOpts`
- `samples/birch/ios/build-frameworks.sh` — Xcode build phase script invoking Gradle for iOS frameworks
