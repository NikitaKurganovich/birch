# Unified Birch Interop Showcase (`samples/showcase/interop/`)

Demonstrates both **Native brownfield interop (`native -> birch -> native`)** and **Compose Multiplatform bidirectional interop (`Birch <-> CMP`)** across every Birch target.

## Structure

- **`samples/showcase/interop/shared`** (`:samples:showcase:interop:shared`): Shared `@BirchExport("user-area")` `UserAreaScreen` (`UserAreaProps`, `UserAreaEvents`, `BackHandler`, internal `remember` state, and `NativeSlot("native-widget")`) plus Web `@JsExport`, Android, and iOS host wrappers.
- **`samples/showcase/interop/app`** (`:samples:showcase:interop:app`):
  - **Common / Desktop JVM (`InteropShowcaseApp`)**: 4-tab showcase (`Native Screen`, `Bidirectional`, `CMP Host`, `M3 Escape`).
  - **Web (Kotlin/JS & Kotlin/WasmJS)**: Combined Web host with a live switcher between **Native Web** (Shadow DOM `<birch-user-area>` / `mountWeb` + Light DOM `<slot name="native-widget">` + custom `--birch-*` token scoping) and **CMP Interop** (`InteropShowcaseApp` + `DevOverlay`).
  - **iOS framework**: Exports `BirchInteropShowcase.framework` combining `InteropShowcaseIos` and `UserAreaIos`.
- **`samples/showcase/interop/android`** (`:samples:showcase:interop:android`, `birch.sample.interop`): 5-tab Android host (`Native Compose`, `Legacy View`, `Bidirectional`, `CMP Host`, `M3 Escape`).
- **`samples/showcase/interop/gtk`** (`:samples:showcase:interop:gtk` + `c_host/`): Pure C11 GTK4 host linking `libbirch_interop_gtk.so` and injecting a native C `GtkScale` + `GtkButton` box into Birch.
- **`samples/showcase/interop/raylib`** (`:samples:showcase:interop:raylib` + `c_host/`): Pure C11 raylib host linking `libbirch_interop_raylib.so` + shared `libraylib.so`, owning `InitWindow` and `BeginDrawing()`/`EndDrawing()`, and drawing an interactive native C raylib slot inside Birch.
- **`samples/showcase/interop/ios`**: Unified Swift/UIKit iOS host (`InteropShowcaseRootView`) combining Direct SwiftUI (`BirchDirectScreenView`), UIKit (`BirchIosHost`), and CMP (`InteropShowcaseIos`).

## Build & Run Commands

Export JDK 21 and Android SDK before invoking Gradle:

```bash
export JAVA_HOME=/home/linuxbrew/.linuxbrew/opt/openjdk@21
export PATH="$JAVA_HOME/bin:$PATH"
export ANDROID_HOME="$HOME/Android/Sdk"
```

- **Web (Kotlin/JS & Kotlin/WasmJS)**:
  ```bash
  ./gradlew :samples:showcase:interop:app:jsBrowserDistribution :samples:showcase:interop:app:wasmJsBrowserDistribution
  ```
- **Desktop JVM (CMP + Native Screen)**:
  ```bash
  ./gradlew :samples:showcase:interop:app:runDesktop
  ```
- **Android (`birch.sample.interop`)**:
  ```bash
  ./gradlew :samples:showcase:interop:android:assembleDebug
  ```
- **Desktop GTK4 (C Host)**:
  ```bash
  ./gradlew :samples:showcase:interop:gtk:linkDebugSharedLinuxX64
  make -C samples/showcase/interop/gtk/c_host run
  ```
- **Desktop raylib (C Host)**:
  ```bash
  ./gradlew :samples:showcase:interop:raylib:linkDebugSharedLinuxX64
  make -C samples/showcase/interop/raylib/c_host run
  ```
- **iOS (macOS + Xcode)**:
  ```bash
  ./samples/showcase/interop/ios/build-frameworks.sh
  ```