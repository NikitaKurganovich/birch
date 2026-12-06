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
| **P1** | [Compose Multiplatform Interop (`compose-interop.md`)](compose-interop.md) | Implemented (`PR #28`) | **Very High / Critical** | **Very High** — eliminates Android mirror overhead, resolves `#12` & `#17`, unblocks `#15` (plain-field `BirchNode`), and unlocks CMP/Material3 escape hatches via `ComposeView` | Shipped |
| **P1.5a** | [Raylib Removal (`raylib-removal.md`)](raylib-removal.md) | Planned | **Low–Medium / High (Widget Debt)** | **High** — `birch-core` is already isolated; removing `birch-raylib` before `TextField`/focus/resources eliminates immediate-mode UI engine debt and drops CI Linuxbrew overhead | Execute ahead of new interactive widgets and before `:birch-layout-flex` extraction |
| **P1.5b** | [Flex-Lite Layout Extraction (`flex-layout-extraction.md`)](flex-layout-extraction.md) | Planned | **Low–Medium / Low** | **Medium–High** — extracts ~1,010 LOC of `FlexLiteLayoutEngine` from `:birch-core` into desktop/JVM-only `:birch-layout-flex` so Android, Web, and iOS ship zero dead flex-lite code | Execute cleanest right after `raylib-removal.md` |
| **P2** | [Native Interoperability (`native-interop.md`)](native-interop.md) | Core Implemented (`PR #30`; KSP/Polish Remaining) | **Very High / High (Layer 0 & Layer 2)** | **High** — multi-root `BirchRuntime` fixes `#10`, embed-safe isolation across all renderers, Direct SwiftUI Mode addresses `#11`, brownfield adoption | Shipped core runtime & showcase; finish parity & `@BirchExport` KSP after core interactive widgets |
| **P3** | [Preview Tooling (`previews.md`)](previews.md) | Planned (Split Execution) | **Medium (Phases 0–1) / Low** | **Medium–High (CI) / Low (IDE plugin)** — Phases 0–1 address `#13` visual/renderer regression CI coverage via `FlexLiteLayoutEngine`; Phase 2 has high IDE-SDK maintenance & zero lock-in penalty | Execute **Phases 0–1** after core hardening settles; defer **Phase 2** (IntelliJ/Android Studio plugin) to last |
| **P3.5** | [Native-First Resource System (`resources.md`)](resources.md) | Planned (Design Proposal) | **High / Medium (Core SPI)** | **Medium–High** — provides native platform resources (`R.*`, `.bundle` + Swift, CSS/ESM, `GResource`, `.rodata` blobs) across all targets including `linuxX64`/`mingwX64` with zero Skiko; resolves `#19` | Lock `ImageSource` / `FontSource` / `DeviceLocale` SPI alongside `Image` + custom `Font` widgets; execute Phases **R0–R6** after core hardening & CI previews |
| **P3.6** | [Multiplatform Navigation (`navigation.md`)](navigation.md) | Planned (Design Proposal) | **Medium–High / Low–Medium (Host SPI)** | **High** — opt-in zero-Skia adapters (`:birch-decompose` for rich component/slot/Web-history workflows & `:birch-navigation3` for Compose-first + `mingwX64` parity) over shared `BirchBackDispatcher` & `BirchLifecycleOwner` SPI | Land Phase **N0** (host back/lifecycle SPI unifying `BackHandlerRegistry`, plus full-bounds `Crossfade`) alongside core hardening, then **N1** (`:birch-decompose`), **N2** (`:birch-navigation3`), and **N3–N5** (**N4** gated on `Modifier.offset`) |
| **P4** | [GTK Desktop Renderer (`gtk-renderer.md`)](gtk-renderer.md) | Linux Shipped (G3–G4 Remaining) | **Low–Medium / Low** | **Low (Polish & Bring-up)** — Linux `linuxX64`, `FlexLiteLayoutEngine`, and `LazyColumn`/`LazyRow` are already shipped; G3 macOS/Windows gets easier after `#13` CI work; G4 Accerciser audit is more valuable after form widgets land | Execute **G3–G4** after core interactive widgets & CI land |

### Recommended Execution Sequence

1. **P1a (`compose-interop.md`) & P2a (`native-interop.md` core):** Shipped in PR `#28` and PR `#30` (`@BirchComposable`, `BirchDirectRenderer`, `BirchHostNode`, `:birch-compose`, `:birch-interop`, multi-root `BirchRuntime`, showcase demos).
2. **Core Hardening, Cleanup & Missing Interactive Widgets:** Execute `raylib-removal.md` (P1.5a) and `flex-layout-extraction.md` (P1.5b) alongside remaining core hardening (`FIX_PLAN.md` Batches 2–3: `#3`–`#7`, out-of-tree DevTools `#26`), interactive primitives (`TextInput`/`TextField`, neutral `FontSource` SPI from `resources.md` Phase R0, clickable/focus/semantics modifiers), and iOS parity (`UIScrollView` for `ScrollableColumn`, SwiftUI scaffold modifiers).
3. **P3a (`previews.md` Phases 0–1):** Headless JVM renderer + `@BirchPreview` Gradle golden-image CI checks (addressing `#13`).
4. **P2b–P2c (`native-interop.md` remaining polish & `@BirchExport` KSP) & Native-First Resource System (`resources.md` Phases R1–R6):** Complete remaining native interop polish and build `:birch-resources-core`, `:birch-resources`, and `dev.birch.resources` Gradle plugin (native Android `res/`, Apple `.bundle` + `BirchRes.swift`, Web CSS/TS + hybrid i18n, GTK4 `GResource`, and raylib `.rodata` embedding resolving `#19`).
5. **P3.6 (`navigation.md` Phases N0–N5):** Wire shared host `BirchBackDispatcher` / `BirchLifecycleOwner` SPI + full-bounds transitions (**N0**), ship `:birch-decompose` (**N1**) and `:birch-navigation3` (**N2**), add Web URL history (**N3**), then predictive-back transitions (**N4**, after `Modifier.offset`) and showcase/CI (**N5**).
6. **P4 (`gtk-renderer.md` G3–G4) & P3b (`previews.md` Phase 2):** macOS/Windows GTK4 bring-up, Accerciser AT-SPI audit, and IntelliJ/Android Studio plugin last.

## Upcoming work (v1.2 / v2)

- **iOS UIKit & SwiftUI parity:**
  - Real `UIScrollView` backing for `ScrollableColumn` in UIKit.
  - Complete the `birch-swiftui` scaffold (`Modifier.size`, `Modifier.scale`, per-side padding, `BoxScope.align`).
  - Native `UIGlassEffect` (Liquid Glass) for `Paint.Glass` on iOS 26+.
- **Layout & animation expansions:**
  - Eager horizontal / bidirectional scrolling (`ScrollableRow` or axis option; virtualized horizontal scrolling is already shipped via `LazyRow`).
  - `Modifier.offset` to unlock slide/expand transitions in `AnimatedVisibility`.
- **Interoperability, cleanup, resources, tooling & remaining platform bring-up:**
  - **P1 (Shipped in PR #28):** Bidirectional Compose Multiplatform interop & direct `UiApplier` renderer — see [Compose Multiplatform Interop Plan](compose-interop.md).
  - **P1.5a (Planned):** Complete removal of `birch-raylib`, raylib samples, build-logic plugin/locator, and CI dependency — see [Raylib Removal Plan](raylib-removal.md).
  - **P1.5b (Planned):** Extract `FlexLiteLayoutEngine` out of `birch-core` into desktop/JVM-only `:birch-layout-flex` — see [Flex-Lite Layout Extraction Plan](flex-layout-extraction.md).
  - **P2 (Core shipped in PR #30; remaining polish & KSP queued):** Brownfield native interoperability (Web/Angular, Android Compose, iOS UIKit/SwiftUI, Desktop GTK4/raylib) — see [Native Interoperability Plan](native-interop.md).
  - **P3 (Phases 0–1 for CI; Phase 2 IDE plugin last):** Headless JVM preview renderer & IDE plugin — see [Preview Tooling Plan](previews.md).
  - **P3.5 (Planned; SPI locked with `Image`/custom `Font`):** Native-first opt-in resource system (`birch-resources-core`, `birch-resources`, `dev.birch.resources`) with native platform bundles and generated Swift/TS/C facades — see [Native-First Resource System Plan](resources.md).
  - **P3.6 (Planned):** Dual-backend opt-in navigation (`:birch-decompose` & `:birch-navigation3`) over shared host `BirchBackDispatcher` / `BirchLifecycleOwner` SPI — see [Multiplatform Navigation Plan](navigation.md).
  - **P4 (G3–G4 remaining bring-up & audit):** Remaining macOS/Windows GTK4 bring-up and Accerciser audit for `birch-gtk` (Linux `linuxX64` is already shipped) — see [GTK4 Desktop Renderer](../renderers/desktop-gtk.md) and [GTK Desktop Renderer Plan](gtk-renderer.md).

## Key files & symbols

- `PROJECT.md` — Living engineering status log and change history
- `docs/plans/compose-interop.md` — Detailed Compose Multiplatform interop & direct `UiApplier` design plan
- `docs/plans/raylib-removal.md` — Core isolation audit, rationale, and complete removal checklist for `birch-raylib`
- `docs/plans/flex-layout-extraction.md` — Plan to move `FlexLiteLayoutEngine` out of `birch-core` into desktop/JVM-only `:birch-layout-flex`
- `docs/plans/gtk-renderer.md` — Detailed GTK4 renderer plan
- `docs/plans/previews.md` — Detailed preview tooling plan
- `docs/plans/native-interop.md` — Detailed cross-platform native interoperability architecture & API plan
- `docs/plans/resources.md` — Detailed native-first multiplatform resource system plan (`birch-resources`)
- `docs/plans/navigation.md` — Detailed dual-backend multiplatform navigation plan (`birch-decompose` & `birch-navigation3`)
