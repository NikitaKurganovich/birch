# Roadmap & Design Decisions

Birch **v1.1 is complete**, the **SwiftUI Phase 2 scaffold** has landed, and post-v1.1 expansions have added **`birch-gtk` (Linux `linuxX64`)**, **`FlexLiteLayoutEngine`**, and **virtualized `LazyColumn`/`LazyRow`** across all six render backends. This page summarizes what is shipped, the locked architectural decisions behind the current API, and what is queued next.

## Shipped milestones (v1.0 & v1.1)

- **Core node unification (Phase A):** Snapshot-backed `NodeProp<T>` on `birch-core` nodes, eliminating per-renderer `override var` boilerplate; shared `FramePulseClock`; clean `ObserverHandle` disposal in `BirchRoot`.
- **Layout system (Phase B + post-v1.1):** `Arrangement` (`SpacedBy` with optional cross-axis override, `Start`, `End`, `Center`, `SpaceBetween`, `SpaceAround`, `SpaceEvenly`), `Alignment` (default `Fill`), `Alignment2D` + `BoxScope.align`, `ScrollableColumn`, `Modifier.safeArea`, and `Modifier.scale`.
- **Theming & platform defaults (Phase C):** `DeviceTheme` / `LocalDeviceTheme` / `rememberPresetTheme()`, `BirchPresetThemes.light()` & `.dark()`, web CSS contract + `ThemeCssSync`, raylib MSAA/HiDPI/VSync + bundled OFL Noto Sans fonts + `NodePainter` SPI.
- **DevTools (Phase D):** Always-on zero-allocation per-node counters, `BirchDevTools`, `FrameMonitor`, and cross-platform `DevOverlay`.
- **Animation (Phase E):** Standalone `:birch-animation` module (`Animatable`, `tween`/`spring`/`snap`, `CubicBezierEasing`, `animate*AsState`, `Crossfade`, `AnimatedVisibility`, `Fade`).
- **Consolidation & SwiftUI scaffold:** Single `:samples` module with `DemoSelection`, plus the Phase 2 `birch-swiftui` bridge backend.
- **Shared layout engine & GTK4 desktop renderer (PR #20):** Extracted `FlexLiteLayoutEngine` into `birch-core` and shipped native `birch-gtk` on Linux (`linuxX64`).
- **Virtualized lazy lists (PR #21):** Shipped `LazyColumn`, `LazyRow`, `LazyListState`, `LazyViewportWindow` + `LazySlotManager`, and `animateScrollToItem` across core, animation, and all six renderers.

## Locked architectural decisions

These tradeoffs were explicitly decided to keep Birch small, honest, and multiplatform:

| Topic | Decision | Rejected alternative |
|---|---|---|
| Stack spacing | `Arrangement.spacedBy(dp)` replaces a separate `spacing` parameter | Two overlapping APIs (`spacing` + `Arrangement`) |
| Alignment naming | `Alignment` (1D cross-axis) and `Alignment2D` (Box), always passed as `alignment` | Compose's inconsistent `horizontalAlignment` / `verticalAlignment` / `contentAlignment` |
| Scrolling | Dedicated `ScrollableColumn` and `LazyColumn` / `LazyRow` widgets | `Modifier.verticalScroll` (mixes scrolling container semantics into `Modifier`) |
| Device dark mode | Hosts observe and publish `LocalDeviceTheme`; apps opt in | Silent auto-switching without app consent |
| Web styling | Stable `.birch-*` classes + `--birch-*` CSS variables + `prefers-color-scheme` fallbacks | Inline-only Kotlin styles (cannot express `:hover`/`:focus-visible`) |
| Animation engine | Self-contained 1-D vector engine in `:birch-animation` | Depending on `compose.animation` (pulls in Compose UI and drops native desktop targets) |
| Node tree mutability | Mutable `BirchNode` tree with immutable value types (`Modifier`, `StyleSpec`, `BirchTheme`) | Immutable node tree (fights Compose's applier mutation model) |

## Plan Prioritization

Plans below are prioritized **complex and high-lock-in architectural work first** alongside **immediate project needs**. Core ABI contracts, compiler target markers, and cross-renderer lifecycle/isolation models multiply in retrofit cost with every new widget, modifier, or sample added on top of them, whereas decoupled tooling and platform bring-up carry minimal late-change penalty.

| Priority | Plan | Status | Complexity / Late-Change Risk | Project Need | Sequencing |
|---|---|---|---|---|---|
| **P1** | [Compose Multiplatform Interop (`compose-interop.md`)](compose-interop.md) | Proposed Design | **Very High / Critical** | **Very High** — eliminates Android mirror overhead, resolves `#12` & `#17`, unblocks `#15` (plain-field `BirchNode`), and unlocks CMP/Material3 escape hatches via `ComposeView` | Execute **Phase 1** first; co-schedule **Phases 2–3** with `native-interop.md` Phase I0 |
| **P2** | [Native Interoperability (`native-interop.md`)](native-interop.md) | Planned (Split Execution) | **Very High / High (Layer 0 & Layer 2)** | **High** — multi-root `BirchRuntime` fixes `#10`, embed-safe isolation across all renderers, Direct SwiftUI Mode addresses `#11`, brownfield adoption | Pull **Phase I0** forward right after P1 Phase 1 (co-designed with P1 Phases 2–3); run **Phases I1–I3** after core interactive widgets & iOS parity; **Phase I4** (KSP) last in this track |
| **P3** | [Preview Tooling (`previews.md`)](previews.md) | Planned (Split Execution) | **Medium (Phases 0–1) / Low** | **Medium–High (CI) / Low (IDE plugin)** — Phases 0–1 address `#13` visual/renderer regression CI coverage via `FlexLiteLayoutEngine`; Phase 2 has high IDE-SDK maintenance & zero lock-in penalty | Execute **Phases 0–1** after P1 Phase 1 & P2 Phase I0 settle core nodes/SPI; defer **Phase 2** (IntelliJ/Android Studio plugin) to last |
| **P4** | [GTK Desktop Renderer (`gtk-renderer.md`)](gtk-renderer.md) | Linux Shipped (G3–G4 Remaining) | **Low–Medium / Low** | **Low (Polish & Bring-up)** — Linux `linuxX64`, `FlexLiteLayoutEngine`, and `LazyColumn`/`LazyRow` are already shipped; G3 macOS/Windows gets easier after `#13` CI work; G4 Accerciser audit is more valuable after form widgets land | Execute **G3–G4** after core interactive widgets & CI land (multi-mount GTK4 CSS/ID isolation is pulled into P2 Phases I0/I3) |

### Recommended Execution Sequence

1. **P1a (`compose-interop.md` Phase 1):** Core SPI (`@BirchComposable`, `BirchDirectRenderer` extended for `LazyColumn`/`LazyRow`, unified `BirchHostNode`), CMP/Compose Runtime bump, `:birch-compose` + `:birch-android` facade.
2. **P2a (`native-interop.md` Phase I0) + P1b (`compose-interop.md` Phases 2–3):** Shared multi-root `BirchRuntime` + embed-safe Web/iOS/GTK4/raylib isolation (refactored once across both plans, resolving `#10`).
3. **Core Hardening & Missing Interactive Widgets (parallel/prerequisite before P2b):** Core API/semantics fixes (`#3`–`#7`), plain-field `BirchNode` (`#15`, unlocked by P1a), out-of-tree DevTools (`#26`), interactive primitives (`TextInput`, `Image`, `Toggle`, clickable/focus modifiers), and iOS parity (`UIScrollView` for `ScrollableColumn`, SwiftUI scaffold modifiers).
4. **P3a (`previews.md` Phases 0–1):** Headless JVM renderer + `@BirchPreview` Gradle golden-image CI checks (addressing `#13`).
5. **P2b–P2c (`native-interop.md` Phases I1–I4):** `BirchScreen`, Web Components, Apple Direct SwiftUI, Desktop C-ABI, then `@BirchExport` KSP codegen.
6. **P4 (`gtk-renderer.md` G3–G4) & P3b (`previews.md` Phase 2):** macOS/Windows GTK4 bring-up, Accerciser AT-SPI audit, and IntelliJ/Android Studio plugin last.

## Upcoming work (v1.2 / v2)

- **iOS UIKit & SwiftUI parity:**
  - Real `UIScrollView` backing for `ScrollableColumn` in UIKit.
  - Complete the `birch-swiftui` scaffold (`Modifier.size`, `Modifier.scale`, per-side padding, `BoxScope.align`).
  - Native `UIGlassEffect` (Liquid Glass) for `Paint.Glass` on iOS 26+.
- **Layout & animation expansions:**
  - Eager horizontal / bidirectional scrolling (`ScrollableRow` or axis option; virtualized horizontal scrolling is already shipped via `LazyRow`).
  - `Modifier.offset` to unlock slide/expand transitions in `AnimatedVisibility`.
- **Interoperability, tooling & remaining platform bring-up:**
  - **P1:** Bidirectional Compose Multiplatform interop & direct `UiApplier` renderer — see [Compose Multiplatform Interop Plan](compose-interop.md).
  - **P2 (Phase I0 early; Phases I1–I4 after core widgets):** Brownfield native interoperability (Web/Angular, Android Compose, iOS UIKit/SwiftUI, Desktop GTK4/raylib) — see [Native Interoperability Plan](native-interop.md).
  - **P3 (Phases 0–1 for CI; Phase 2 IDE plugin last):** Headless JVM preview renderer & IDE plugin — see [Preview Tooling Plan](previews.md).
  - **P4 (G3–G4 remaining bring-up & audit):** Remaining macOS/Windows GTK4 bring-up and Accerciser audit for `birch-gtk` (Linux `linuxX64` is already shipped) — see [GTK4 Desktop Renderer](../renderers/desktop-gtk.md) and [GTK Desktop Renderer Plan](gtk-renderer.md).

## Key files & symbols

- `PROJECT.md` — Living engineering status log and change history
- `docs/plans/compose-interop.md` — Detailed Compose Multiplatform interop & direct `UiApplier` design plan
- `docs/plans/gtk-renderer.md` — Detailed GTK4 renderer plan
- `docs/plans/previews.md` — Detailed preview tooling plan
- `docs/plans/native-interop.md` — Detailed cross-platform native interoperability architecture & API plan
