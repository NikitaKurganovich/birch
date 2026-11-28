# Renderers Overview

Birch currently ships **six render backends** across four platform families. All six consume the exact same `birch-core` widget tree, while adapting layout, paint, input, and frame clocks to each platform's native toolkit.

## Backend comparison

| Platform | Module | Rendering engine | Architecture | Status |
|---|---|---|---|---|
| **Web (`js` IR + `wasmJs`)** | `birch-web` | Browser DOM (`org.w3c.dom` via `kotlinx-browser`) | Peer-sync | Complete (v1.1) |
| **Android** | `birch-android` | Jetpack Compose UI (`foundation` + `material3`) via `birch-compose` | Direct `UiApplier` (`ComposeDirect`) | Complete (v1.1) |
| **Desktop (Linux / macOS / Windows)** | `birch-raylib` | raylib + rlgl (Kotlin/Native cinterop) | Immediate-mode walk | Complete (v1.1) |
| **Desktop (GTK4 — Linux first-class)** | `birch-gtk` | GTK4 (`BirchGtkContainer` + native leaves + `GtkCssProvider`) | Peer-sync + `FlexLiteLayoutEngine` | Implemented (`linuxX64` verified; macOS/Windows targets declared) |
| **iOS (UIKit)** | `birch-ios` | `UIView` / `UIStackView` / `UILabel` / `UIButton` / `UISwitch` | Peer-sync | Complete (v1.1, with noted v1 limits) |
| **iOS (SwiftUI)** | `birch-ios` + `birch-swiftui` | SwiftUI `VStack` / `HStack` / `ZStack` / `ScrollView` | Cross-language observable mirror | Phase 2 scaffold |

## Feature support matrix

| Feature | Web | Android | Desktop (raylib) | Desktop (GTK4) | iOS UIKit | iOS SwiftUI (scaffold) |
|---|---|---|---|---|---|---|
| `Column` / `Row` (`Arrangement` + `Alignment`) | Full | Full | Full | Full | `SpaceAround`/`Evenly` → `equalSpacing`; packing approximate | Full (spacer-emulated free space) |
| `Box` overlay + `Alignment2D` | Full (CSS Grid) | Full | Full | Full (`BirchGtkContainer`) | Full (Auto Layout) | Default anchor only (`BoxScope.align` pending) |
| `ScrollableColumn` | Full (`overflow-y`) | Full (`verticalScroll`) | Full (scissor + wheel) | Full (`GtkScrolledWindow`) | Stub (renders full stack; no scroll yet) | Full (`ScrollView`) |
| `LazyColumn` / `LazyRow` | Full (`LazyViewportWindow` + DOM transforms) | Full (Compose `LazyColumn` / `LazyRow`) | Full (`LazyViewportWindow` + scissor + wheel) | Full (`GtkScrolledWindow` + `LazyViewportWindow`) | Full (`UIScrollView` + `LazyViewportWindow`) | Full (`LazyVStack` / `LazyHStack`) |
| `Button` arbitrary children | Full | Full | Text-focused layout | Full (`GtkButton` + `GtkBox` fallback) | `Text` children joined into title only | Full |
| `Switch` | `<input type="checkbox" switch role="switch">` (CSS progressive enhancement if unsupported) | `material3.Switch` | Immediate-mode pill track + thumb | `GtkSwitch` | `UISwitch` | `Toggle` (`.switch`) |
| `Checkbox` | `<input type="checkbox">` | `material3.Checkbox` | Immediate-mode rounded box + checkmark | `GtkCheckButton` | `UIButton` + SF Symbols | `Toggle` (`.checkbox` on macOS / SF Symbols on iOS) |
| `RadioButton` | `<input type="radio">` | `material3.RadioButton` | Immediate-mode ring + dot | `GtkCheckButton` (`gtk_check_button_set_group`) | `UIButton` + SF Symbols | `Button` + SF Symbols |
| `Modifier.padding` / `size` / `grow` | Full | Full | Full | Full | `grow` = low hugging priority | `padding` uniform; `size` pending |
| `Modifier.safeArea` | CSS `env(safe-area-inset-*)` | `systemBars ∪ displayCutout` | No-op | No-op | `insetsLayoutMarginsFromSafeArea` | Native SwiftUI safe area |
| `Modifier.scale` | CSS `scale` | `graphicsLayer` | `rlScalef` + hit-test unmapping | `GskTransform` center scale | `CGAffineTransform` | Pending |
| `Paint.Gradient` | Full (`linear-gradient` + angle) | Linear gradient (angle ignored) | Flat midpoint blend | Full (`linear-gradient` + angle) | Flat midpoint blend | Flat midpoint blend |
| `Paint.Glass` | `backdrop-filter` blur + scrim | Translucent scrim | Translucent scrim | Translucent scrim | Translucent scrim (`UIGlassEffect` planned) | Translucent scrim |
| Live OS `LocalDeviceTheme` | `matchMedia` | `LocalConfiguration` | Manual parameter | `GtkSettings` `notify` signals | `traitCollectionDidChange` | `traitCollectionDidChange` |
| `FrameMonitor` FPS stats | `rAF` deltas | N/A (hosted) | Layout+draw slice | `GdkFrameClock` tick deltas | `CADisplayLink` deltas | `CADisplayLink` deltas |

## Choose a renderer guide

- [Web Renderer (`birch-web`)](web.md)
- [Android Renderer (`birch-android`)](android.md)
- [Desktop Renderer (`birch-raylib`)](desktop-raylib.md)
- [Desktop Renderer (`birch-gtk`)](desktop-gtk.md)
- [iOS UIKit Renderer (`birch-ios`)](ios-uikit.md)
- [iOS SwiftUI Renderer (`birch-swiftui`)](ios-swiftui.md)

## Key files & symbols

- `birch-web/src/commonMain/kotlin/birch/web/BirchWeb.kt` — `startBirchWeb`
- `birch-android/src/main/kotlin/birch/android/BirchView.kt` — `BirchView`, `setBirchContent`
- `birch-raylib/src/nativeMain/kotlin/birch/raylib/BirchRaylibHost.kt` — `BirchRaylib.runWindow`
- `birch-gtk/src/nativeMain/kotlin/birch/gtk/BirchGtkHost.kt` — `BirchGtk.runWindow`
- `birch-ios/src/iosMain/kotlin/birch/ios/BirchKit.kt` — `BirchKit.start`, `BirchKit.startSwiftUI`
