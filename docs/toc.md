# Birch Documentation

Birch is a Kotlin Multiplatform declarative UI library powered by the **Compose Runtime** (`androidx.compose.runtime` only, no Compose UI) and rendered natively on every platform.

Every entry below links to a focused, self-contained page. Start at the top if you are building an app with Birch; jump to **Internals** or **Plans** if you are contributing or writing a renderer.

## Getting Started

- [Quick Start](getting-started/quick-start.md) — Write one shared composable and mount it on Web, Android, Desktop, or iOS.
- [Environment Setup](getting-started/environment-setup.md) — Toolchains, JDK 21 requirement, Android SDK, raylib, and Xcode prerequisites.
- [Running the Samples & Tests](getting-started/running-samples.md) — Launch the `samples` app via Android Studio run configurations or Gradle, and run unit tests.

## Core Concepts

- [Mental Model](core/mental-model.md) — High-level tour of how composables become native platform UI, with links to deep dives.
- [Built-in Widgets](core/widgets.md) — Reference for `Box`, `Column`, `Row`, `ScrollableColumn`, `LazyColumn`, `LazyRow`, `Text`, `Button`, `Switch`, `Checkbox`, `RadioButton`, `Spacer`, and `Host`.
- [Dialogs, Bottom Sheets & Popups](core/overlays.md) — Top-layer overlays: `BasicDialog`/`AlertDialog`, `BasicBottomSheet`/`BottomSheet`, `BasicPopup`/`Popup`; `OverlayState`, `OverlayAnimation`, dismissal control, native-backend mapping, and a checklist of views still missing for minimal app readiness.
- [Units & Typography](core/units-and-typography.md) — Density-independent `Dp`, `Color`, `Padding`, `TextStyle`, `FontWeight`, `FontFamily`, and `TextAlign`.
- [DevTools & Performance Overlay](core/devtools.md) — Drop-in `DevOverlay`, `FrameMonitor`, `BirchDevTools`, and per-node mutation counters.

## Layout

- [Modifiers](layout/modifiers.md) — Structural layout modifiers: `padding`, `size`/`width`/`height`, `grow`, `safeArea`, and `scale`.
- [Arrangement & Alignment](layout/arrangement-and-alignment.md) — Main-axis `Arrangement`, cross-axis `Alignment`, and 2D `Box` anchoring via `Alignment2D` and `BoxScope.align`.
- [Scrolling & Overlays](layout/scrolling-and-overlays.md) — Viewport sizing rules for `ScrollableColumn`, z-order in `Box`, and safe-area tips.
- [Lazy Lists](layout/lazy-lists.md) — Virtualized `LazyColumn` & `LazyRow`, `LazyListState`, recycling, and programmatic scroll.
- [Custom Layout](layout/custom-layout.md) — Compose-`MeasurePolicy`-style `Layout`, custom child placement, `Modifier.scrollable`, scrollable custom views.
- [Layout Deep Dive](layout/layout-deep-dive.md) — Detailed cross-renderer rules for grow/shrink weights, intrinsic sizing, `scale` vs. layout bounds, and platform nuances.

## Styling & Theming

- [Modifier vs. Style](styling/modifier-vs-style.md) — Why Birch separates structure (`Modifier`) from paint (`StyleSpec`), and style resolution precedence.
- [Paint & the Style DSL](styling/paint-and-style-dsl.md) — Building `StyleSpec` with `style { }`, `Paint` (`Solid`, `Gradient`, `Glass`), borders, opacity, and merging.
- [Themes & Typed Tokens](styling/themes-and-tokens.md) — Open theming with `birchTheme { }`, `TokenKey<T>`, `StyleKey`, `DefaultStyleKeys`, and `BirchPresetThemes`.
- [Device Theme (Light & Dark Mode)](styling/device-theme.md) — How hosts observe OS dark mode via `LocalDeviceTheme` and how apps opt in with `rememberPresetTheme()`.
- [Web CSS Contract](styling/web-css-contract.md) — Deep dive into `birch-web`'s default stylesheet, `.birch-*` classes, `--birch-*` CSS variables, and `ThemeCssSync`.

## Animation

- [Animations Overview](animation/animations.md) — State-driven animations with `animateFloatAsState`, `animateDpAsState`, and `animateColorAsState`.
- [Transitions & Visibility](animation/transitions.md) — Composable transitions (`Crossfade`, `AnimatedVisibility`, `Fade`) and combining animations with `Modifier.scale`.
- [Animation Engine & Specs](animation/engine-and-specs.md) — Deep dive into `Animatable<T>`, `TweenSpec`, `SpringSpec`, `SnapSpec`, `Easing`/`CubicBezierEasing`, and `TwoWayConverter`.

## Platform Renderers

- [Renderers Overview](renderers/overview.md) — Feature support matrix and tradeoffs across Web, Android, Desktop (raylib & GTK4), iOS UIKit, and iOS SwiftUI.
- [Web Renderer (`birch-web`)](renderers/web.md) — Unified `js(IR)` + `wasmJs` DOM renderer, `startBirchWeb`, Flexbox/Grid mapping, and safe areas.
- [Android Renderer (`birch-android`)](renderers/android.md) — Compose UI mirror renderer, `BirchView`, `setBirchContent`, and edge-to-edge integration.
- [Desktop Renderer (`birch-raylib`)](renderers/desktop-raylib.md) — Immediate-mode native desktop renderer, `BirchRaylib.runWindow`, `NodePainter` paint SPI, and bundled Noto Sans fonts.
- [Desktop Raylib CPU & Memory Profiling](renderers/desktop-raylib-profiling.md) — Deep-dive native CPU, memory, ELF, and per-frame allocation comparison of Birch vs. Native C11 raylib.
- [Desktop Renderer (`birch-gtk`)](renderers/desktop-gtk.md) — Native GTK4 desktop renderer, `BirchGtk.runWindow`, hybrid `BirchGtkContainer` + native leaves, and GTK4 CSS overrides.
- [iOS UIKit Renderer (`birch-ios`)](renderers/ios-uikit.md) — `BirchKit.start`, UIKit view peers, `samples/birch/ios` Xcode build flow, and v1 limitations.
- [iOS SwiftUI Renderer (`birch-swiftui`)](renderers/ios-swiftui.md) — Phase 2 SwiftUI bridge scaffold, `BirchKit.startSwiftUI`, Xcode integration, and current scaffold limits.

## Interoperability

- [Compose Multiplatform Interop (`birch-compose`)](interop/compose-multiplatform.md) — Bidirectional `BirchView` / `ComposeView` embedding, direct `UiApplier` rendering, theme/unit bridges, and incremental migration playbook.

## Internals (For Contributors)

- [Composition Runtime & Node Tree](internals/composition-and-nodes.md) — Deep dive into `BirchApplier`, `BirchNode`, snapshot-backed `NodeProp<T>`, `FramePulseClock`, and global snapshot notifications.
- [Writing a Custom Renderer](internals/writing-a-renderer.md) — Implementing `WidgetFactory`, peer-sync vs. mirror architectures, and host lifecycle contracts.
- [Build System & Project Layout](internals/build-system.md) — `build-logic` convention plugins, `RaylibLocator`, cinterop commonization, and the `samples` KMP hierarchy template.

## Plans & Roadmap

- [Roadmap & Design Decisions](plans/roadmap.md) — Shipped milestones (through PR #42), locked architectural decisions, Core Hardening Wave 2, and upcoming v1.2/v2 work.
- [Compose Multiplatform Interop Plan](plans/compose-interop.md) — Shipped (`PR #28`, extended in `PR #33`–`#42`): bidirectional Birch ↔ Compose Multiplatform interop (`birch-compose`) and zero-mirror direct `UiApplier` rendering.
- [Raylib Removal Plan](plans/raylib-removal.md) — Audit of `birch-raylib`'s impact on `birch-core`, strategic rationale, and complete removal plan across modules, CI, IDE configs, samples, and docs.
- [Flex-Lite Layout Extraction Plan](plans/flex-layout-extraction.md) — Extraction of `FlexLiteLayoutEngine` out of `birch-core` into `:birch-layout-flex` (`jvm`, `linuxX64`, `macosArm64`, `mingwX64`) so mobile and web targets ship zero dead flex-lite layout code.
- [Native Interoperability Plan](plans/native-interop.md) — Core shipped (`PR #30`, hardened in `PR #42`): brownfield screen embedding (`birch-interop`), Shadow DOM Web, Android Compose, Direct SwiftUI, and GTK4/desktop C hosts (`@BirchExport` KSP queued).
- [TextField Widget Plan](plans/text-field.md) — Planned (`P2.5` next active feature): native-first `BasicTextField`, `TextField`, and `OutlinedTextField` with styling, formatting, IME, and focus contracts across the 5 native UI renderers (excluding `birch-raylib`).
- [Preview Tooling Plan](plans/previews.md) — Planned headless JVM renderer (`birch-preview`), `@BirchPreview` PNG generation, and IntelliJ/Android Studio plugin.
- [Native-First Resource System Plan](plans/resources.md) — Planned opt-in resource modules (`birch-resources-core`, `birch-resources`) and Gradle plugin (`Image` + `ImageSource` shipped in `PR #37`; `FontSource`, `DeviceLocale`, and resource codegen queued).
- [Multiplatform Navigation Plan](plans/navigation.md) — Planned opt-in navigation modules (`birch-decompose` and `birch-navigation3`) over a shared host back/lifecycle SPI, supporting Android, iOS, Desktop (GTK4/desktop), and Web URL history.
- [GTK Desktop Renderer Plan](plans/gtk-renderer.md) — Shipped on Linux (`linuxX64`) using `BirchGtkContainer` + `FlexLiteLayoutEngine`; tracks remaining macOS/Windows bring-up (G3) and accessibility audit (G4).
