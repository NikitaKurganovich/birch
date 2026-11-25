# Roadmap & Design Decisions

Birch **v1.1 is complete** across core, animation, and all four primary targets, and the **SwiftUI Phase 2 scaffold** has landed. This page summarizes what is shipped, the locked architectural decisions behind the current API, and what is queued next.

## Shipped milestones (v1.0 & v1.1)

- **Core node unification (Phase A):** Snapshot-backed `NodeProp<T>` on `birch-core` nodes, eliminating per-renderer `override var` boilerplate; shared `FramePulseClock`; clean `ObserverHandle` disposal in `BirchRoot`.
- **Layout system (Phase B + post-v1.1):** `Arrangement` (`SpacedBy` with optional cross-axis override, `Start`, `End`, `Center`, `SpaceBetween`, `SpaceAround`, `SpaceEvenly`), `Alignment` (default `Fill`), `Alignment2D` + `BoxScope.align`, `ScrollableColumn`, `Modifier.safeArea`, and `Modifier.scale`.
- **Theming & platform defaults (Phase C):** `DeviceTheme` / `LocalDeviceTheme` / `rememberPresetTheme()`, `BirchPresetThemes.light()` & `.dark()`, web CSS contract + `ThemeCssSync`, raylib MSAA/HiDPI/VSync + bundled OFL Noto Sans fonts + `NodePainter` SPI.
- **DevTools (Phase D):** Always-on zero-allocation per-node counters, `BirchDevTools`, `FrameMonitor`, and cross-platform `DevOverlay`.
- **Animation (Phase E):** Standalone `:birch-animation` module (`Animatable`, `tween`/`spring`/`snap`, `CubicBezierEasing`, `animate*AsState`, `Crossfade`, `AnimatedVisibility`, `Fade`).
- **Consolidation & SwiftUI scaffold:** Single `:samples` module with `DemoSelection`, plus the Phase 2 `birch-swiftui` bridge backend.

## Locked architectural decisions

These tradeoffs were explicitly decided to keep Birch small, honest, and multiplatform:

| Topic | Decision | Rejected alternative |
|---|---|---|
| Stack spacing | `Arrangement.spacedBy(dp)` replaces a separate `spacing` parameter | Two overlapping APIs (`spacing` + `Arrangement`) |
| Alignment naming | `Alignment` (1D cross-axis) and `Alignment2D` (Box), always passed as `alignment` | Compose's inconsistent `horizontalAlignment` / `verticalAlignment` / `contentAlignment` |
| Scrolling | Dedicated `ScrollableColumn` widget | `Modifier.verticalScroll` (mixes scrolling container semantics into `Modifier`) |
| Device dark mode | Hosts observe and publish `LocalDeviceTheme`; apps opt in | Silent auto-switching without app consent |
| Web styling | Stable `.birch-*` classes + `--birch-*` CSS variables + `prefers-color-scheme` fallbacks | Inline-only Kotlin styles (cannot express `:hover`/`:focus-visible`) |
| Animation engine | Self-contained 1-D vector engine in `:birch-animation` | Depending on `compose.animation` (pulls in Compose UI and drops native desktop targets) |
| Node tree mutability | Mutable `BirchNode` tree with immutable value types (`Modifier`, `StyleSpec`, `BirchTheme`) | Immutable node tree (fights Compose's applier mutation model) |

## Upcoming work (v1.2 / v2)

- **iOS UIKit & SwiftUI parity:**
  - Real `UIScrollView` backing for `ScrollableColumn` in UIKit.
  - Complete the `birch-swiftui` scaffold (`Modifier.size`, `Modifier.scale`, per-side padding, `BoxScope.align`).
  - Native `UIGlassEffect` (Liquid Glass) for `Paint.Glass` on iOS 26+.
- **Layout & animation expansions:**
  - Horizontal / bidirectional scrolling (`ScrollableRow` or axis option).
  - `Modifier.offset` to unlock slide/expand transitions in `AnimatedVisibility`.
  - Shared flex-lite layout engine extracted from `birch-raylib` into `birch-core` (`FlexLiteLayoutEngine` — shipped for `birch-raylib` and `birch-gtk`).
- **New backends & tooling:**
  - Bidirectional Compose Multiplatform interop & direct `UiApplier` renderer — see [Compose Multiplatform Interop Plan](compose-interop.md).
  - Native GTK4 desktop backend (`birch-gtk`) — shipped on Linux (`linuxX64`); see [GTK4 Desktop Renderer](../renderers/desktop-gtk.md) and [GTK Desktop Renderer Plan](gtk-renderer.md).
  - Headless JVM preview renderer & IDE plugin — see [Preview Tooling Plan](previews.md).
  - Brownfield native interoperability (Web/Angular, Android Compose, iOS UIKit/SwiftUI, Desktop GTK4/raylib) — see [Native Interoperability Plan](native-interop.md).

## Key files & symbols

- `PROJECT.md` — Living engineering status log and change history
- `docs/plans/compose-interop.md` — Detailed Compose Multiplatform interop & direct `UiApplier` design plan
- `docs/plans/gtk-renderer.md` — Detailed GTK4 renderer plan
- `docs/plans/previews.md` — Detailed preview tooling plan
- `docs/plans/native-interop.md` — Detailed cross-platform native interoperability architecture & API plan
