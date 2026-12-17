# Roadmap & Design Decisions

Birch **v1.1 is complete**, and subsequent waves have shipped **`birch-gtk` (Linux `linuxX64`)**, **`FlexLiteLayoutEngine`**, **virtualized `LazyColumn`/`LazyRow`**, **`birch-compose` direct `UiApplier` + CMP interop**, **`birch-interop` brownfield multi-root runtime**, **`Switch`/`Checkbox`/`RadioButton`**, **native top-layer overlays (`Dialog`/`BottomSheet`/`Popup`)**, **native `Image`**, **`FlowRow`/`FlowColumn`**, **Compose-style custom `Layout`/`ScrollableLayout`**, and **Batch 1 core runtime & renderer hardening (`PR #42`)**. This page summarizes what is shipped, the locked architectural decisions behind the current API, and what is queued next.

## Shipped milestones (v1.0, v1.1 & post-v1.1)

- **Core node unification & Batch 1 runtime hardening (Phase A + PR #35 + PR #42):** Plain equality-guarded fields on `BirchNode` (removing legacy `NodeProp` / `SnapshotStateList`, resolving `#15`), `BirchApplier` `insertBottomUp` + `onEndChanges()` batched sync, strict tree-mutation invariants, `ComposeNodeLifecycleCallback` (`onDeactivate`/`onReuse`/`onRelease`) across peers, `FramePulseClock`, `ObserverHandle` disposal in `BirchRoot`, and `BirchDevTools` atomic observer guard.
- **Layout system (Phase B + post-v1.1 + PR #38 + PR #39 + PR #42):** `Arrangement` (`SpacedBy` with optional cross-axis override, `Start`, `End`, `Center`, `SpaceBetween`, `SpaceAround`, `SpaceEvenly`), `Alignment` (default `Fill`), `Alignment2D` + `BoxScope.align`, `ScrollableColumn` (including real `UIScrollView` backing in `birch-ios`), `FlowRow` & `FlowColumn`, Compose-style custom `Layout` & `ScrollableLayout` (`Modifier.scrollable`, dp-scaled on `ComposeDirect`, `ResizeObserver`-batched on Web), `Modifier.safeArea`, and `Modifier.scale`.
- **Theming & platform defaults (Phase C):** `DeviceTheme` / `LocalDeviceTheme` / `rememberPresetTheme()`, `BirchPresetThemes.light()` & `.dark()`, web CSS contract + `ThemeCssSync`, and desktop MSAA/HiDPI/VSync defaults (the legacy raylib backend was later removed in `P1.5a`).
- **DevTools (Phase D):** Always-on zero-allocation per-node counters, `BirchDevTools`, `FrameMonitor`, and cross-platform `DevOverlay`.
- **Animation (Phase E):** Standalone `:birch-animation` module (`Animatable`, `tween`/`spring`/`snap`, `CubicBezierEasing`, `animate*AsState`, `Crossfade`, `AnimatedVisibility`, `Fade`).
- **Consolidation & SwiftUI backend:** Consolidated `:samples` (`birch/`, `native/`, `showcase/views/`, `showcase/interop/`) plus the `birch-swiftui` cross-language observable bridge (hardened in `PR #42` with background image decoding, key-based `scrollTo`, and `didDispose` slot cleanup).
- **Shared layout engine & GTK4 desktop renderer (PR #20, PR #42):** Extracted `FlexLiteLayoutEngine` into `birch-core` (slated to move into `:birch-layout-flex` in `P1.5b`) and shipped native `birch-gtk` on Linux (`linuxX64`) with refcount/lifecycle verification.
- **Virtualized lazy lists (PR #21, PR #42):** Shipped `LazyColumn`, `LazyRow`, `LazyListState`, `LazyViewportWindow` + `LazySlotManager` (without composition-phase `versionRef` invalidation storms), and `animateScrollToItem` across core, animation, and all five active renderers.
- **Compose Multiplatform interop (PR #28):** Shipped `:birch-compose` (`ComposeDirectRenderer` zero-mirror `UiApplier`, bidirectional `BirchView` & `ComposeView` across Android, Desktop JVM, iOS, and Web) and consolidated `:birch-android` into a thin compatibility facade.
- **Brownfield native interoperability core (PR #30, PR #42):** Shipped `:birch-interop` (`BirchScreen`, `BirchScreenHandle`, `BirchScreenScope`, `NativeSlot` on `BirchHostNode`), multi-root `BirchRuntime`, Shadow DOM / scoped CSS `mountWeb`, `BirchAndroidView`, `BirchIosHost` / Direct SwiftUI mode, GTK4 `mountWidget` + multi-mount CSS isolation, and `:samples:showcase:interop:*`.
- **Interactive controls, overlays & media (PR #33, PR #36, PR #37, PR #42):** Shipped `Switch`, `Checkbox`, `RadioButton`, top-layer `BasicDialog`/`AlertDialog`, `BasicBottomSheet`/`BottomSheet`, `BasicPopup`/`Popup` (`OverlayState` + `OverlayAnimation`), and native `Image` (`ImageSource` `LocalFile`/`Bytes`/`Remote`, `ContentScale`, `ImageNetworkEngine`, WebP/remote support) across all five active renderers; CI pipelines added in `PR #31`.

## Locked architectural decisions

These tradeoffs were explicitly decided to keep Birch small, honest, and multiplatform:

| Topic | Decision | Rejected alternative |
|---|---|---|
| Stack spacing | `Arrangement.spacedBy(dp)` replaces a separate `spacing` parameter | Two overlapping APIs (`spacing` + `Arrangement`) |
| Alignment naming | `Alignment` (1D cross-axis) and `Alignment2D` (Box), always passed as `alignment` | Compose's inconsistent `horizontalAlignment` / `verticalAlignment` / `contentAlignment` |
| Scrolling | Dedicated `ScrollableColumn` and `LazyColumn` / `LazyRow` for standard containers; `Modifier.scrollable` / `ScrollableLayout` scoped strictly to custom `Layout` | `Modifier.verticalScroll` on ordinary containers (mixes scroll-viewport semantics into general layout modifiers) |
| Device dark mode | Hosts observe and publish `LocalDeviceTheme`; apps opt in | Silent auto-switching without app consent |
| Web styling | Stable `.birch-*` classes + `--birch-*` CSS variables + `prefers-color-scheme` fallbacks | Inline-only Kotlin styles (cannot express `:hover`/`:focus-visible`) |
| Animation engine | Self-contained 1-D vector engine in `:birch-animation` | Depending on `compose.animation` (pulls in Compose UI and drops native desktop targets) |
| Node tree mutability | Mutable `BirchNode` tree with plain equality-guarded fields + `BirchApplier` `insertBottomUp` / `onEndChanges()` batched sync, paired with immutable value types (`Modifier`, `StyleSpec`, `BirchTheme`) | Immutable node tree (fights Compose's applier mutation model) or `SnapshotState`-backed `BirchNode` fields (leaks & causes snapshot churn) |

## Plan Prioritization

Plans below are prioritized **complex and high-lock-in architectural work first** alongside **immediate project needs**. Core ABI contracts, input/focus primitives, and cross-renderer lifecycle/isolation models multiply in retrofit cost with every new widget or sample added on top of them, whereas decoupled tooling and platform bring-up carry minimal late-change penalty.

| Priority | Plan | Status | Complexity / Late-Change Risk | Project Need | Sequencing |
|---|---|---|---|---|---|
| **P1** | [Compose Multiplatform Interop (`compose-interop.md`)](compose-interop.md) | **Shipped** (`PR #28`; extended in `PR #33`–`#42`) | **Very High / Critical** | **Very High** — eliminated Android mirror overhead, resolved `#12` & `#17`, unblocked `#15` (plain-field `BirchNode`), and enabled CMP/Material3 escape hatches via `ComposeView` | Shipped |
| **P1.5a** | [Raylib Removal (`raylib-removal.md`)](raylib-removal.md) | **Completed** | **Low–Medium / High (Widget Debt)** | **High** — `birch-core` was already isolated; removed `birch-raylib` ahead of `TextField`/focus/resources, eliminating immediate-mode UI engine debt and CI Linuxbrew overhead | Completed |
| **P1.5b** | [Flex-Lite Layout Extraction (`flex-layout-extraction.md`)](flex-layout-extraction.md) | **Planned** (`PR #43`) | **Low–Medium / Low** | **Medium–High** — extracts ~1,010 LOC of `FlexLiteLayoutEngine` from `:birch-core` into desktop/JVM-only `:birch-layout-flex` so Android, Web, and iOS ship zero dead flex-lite code | Execute next before `TextField` |
| **P2** | [Native Interoperability (`native-interop.md`)](native-interop.md) | **Core Shipped** (`PR #30`, hardened in `PR #42`; `@BirchExport` KSP Phase I4 & packaging polish remaining) | **Very High / High (Layer 0 & Layer 2)** | **High** — multi-root `BirchRuntime`, Shadow DOM / multi-mount GTK4 / Direct SwiftUI isolation | Core runtime, adapters & showcase shipped; finish Web Component / packaging polish & `@BirchExport` KSP after core interactive widgets |
| **P2.5** | [TextField Widget Plan (`text-field.md`)](text-field.md) | **Planned** (Next Active Feature) | **High / Medium (IME, controlled-text sync, focus)** | **Very High** — biggest remaining interactive widget gap (`BasicTextField` + layered `TextField` & `OutlinedTextField` natively across all 5 native UI backends) | Execute Phases **T0–T5** alongside Core Hardening Wave 2 modifier/focus contracts |
| **P3** | [Preview Tooling (`previews.md`)](previews.md) | **Planned** (Split Execution) | **Medium (Phases 0–1) / High Maintenance (Phase 2)** | **Medium–High (CI) / Low (IDE plugin)** — Phases 0–1 close `#13` visual/renderer regression CI coverage over `FlexLiteLayoutEngine` (`:birch-layout-flex`); Phase 2 has high IDE-SDK maintenance & zero lock-in penalty | Execute **Phases 0–1** after `TextField` & Core Hardening Wave 2 settle; defer **Phase 2** (IntelliJ/Android Studio plugin) to last |
| **P3.5** | [Native-First Resource System (`resources.md`)](resources.md) | **In progress** (R0–R6 foundation shipped in `PR #51`; `Image` + `ImageSource` shipped in `PR #37`) | **High / Medium (Core SPI)** | **Medium–High** — native platform resources (`R.*`, `.bundle` + Swift, CSS/ESM, `GResource`) across all targets including `linuxX64`/`mingwX64` with zero Skiko; resolves `#19` | Remaining follow-ups: `resourcePrefix`, `Res.drawable`/`.androidResId`, `Res.plurals.*`, `LocalResourceDensityScale` host wiring, multi-module transport beyond JVM, static framework/XCFramework/SwiftPM Apple packaging, and `samples/showcase/interop/gtk/c_host/` C facade wiring |
| **P3.6** | [Multiplatform Navigation (`navigation.md`)](navigation.md) | **Planned** (Design Proposal) | **Medium–High / Low–Medium (Host SPI)** | **High** — opt-in zero-Skia adapters (`:birch-decompose` & `:birch-navigation3`) over shared `BirchBackDispatcher` & `BirchLifecycleOwner` SPI | Land Phase **N0** (host back/lifecycle SPI reusing PR #42 GTK4 key controller & full-bounds `Crossfade`), then **N1** (`:birch-decompose`), **N2** (`:birch-navigation3`), and **N3–N5** (**N4** gated on `Modifier.offset`) |
| **P4** | [GTK Desktop Renderer (`gtk-renderer.md`)](gtk-renderer.md) | **Linux Shipped** (`linuxX64`; G3–G4 Remaining) | **Low–Medium / Low** | **Low (Polish & Bring-up)** — `linuxX64`, `FlexLiteLayoutEngine`, `LazyColumn`/`LazyRow`, overlays, `Image`, and multi-mount are shipped; G3 macOS/Windows & G4 Accerciser audit benefit from `TextField` landing first | Execute **G3–G4** after `TextField` (`GtkEntry`/`GtkTextView`) & CI previews land |

### Recommended Execution Sequence

1. **P1 (`compose-interop.md`), P1.5a (`raylib-removal.md`), P2 Core (`native-interop.md` I0–I3 core) & Batch 1 Hardening (`PR #42`):** Shipped (`@BirchComposable`, `BirchDirectRenderer`, `BirchHostNode`, `:birch-compose`, `:birch-interop`, multi-root `BirchRuntime`, plain-field `BirchNode`, `insertBottomUp` + `onEndChanges()` batched sync, `ComposeNodeLifecycleCallback`, `UIScrollView`-backed `UIKitScrollNode`, showcase demos, and complete `birch-raylib` removal).
2. **P1.5b (`flex-layout-extraction.md`):** Extract `FlexLiteLayoutEngine` out of `birch-core` into desktop/JVM-only `:birch-layout-flex`.
3. **Core Hardening & Base Contracts (Wave 2) + P2.5 (`text-field.md`):** Unseal `Modifier.Element`, add `clickable` / `focusable` / `semantics`, stabilize `ImageSource` & `Layout` contracts, implement `BasicTextField` / `TextField` / `OutlinedTextField` natively across the 5 native UI backends (`ComposeDirect`, Web, GTK4, iOS UIKit, iOS SwiftUI), and complete iOS custom `Layout` + SwiftUI parity (`Modifier.scale`, per-side padding, `BoxScope.align`).
4. **P3a (`previews.md` Phases 0–1):** Headless JVM renderer + `@BirchPreview` Gradle golden-image CI checks (`#13`) covering all 21 `WidgetFactory` node types.
5. **P2b (`native-interop.md` remaining polish & `@BirchExport` KSP I4) & P3.5 (`resources.md` Phases R0–R6):** Complete `defineBirchElement` / packaging polish + KSP codegen and build `:birch-resources-core`, `:birch-resources`, and `dev.babananick.birch.resources` Gradle plugin (resolving `#19`).
6. **P3.6 (`navigation.md` Phases N0–N5):** Wire shared host `BirchBackDispatcher` / `BirchLifecycleOwner` SPI + full-bounds transitions (**N0**), ship `:birch-decompose` (**N1**) and `:birch-navigation3` (**N2**), add Web URL history (**N3**), then predictive-back transitions (**N4**, after `Modifier.offset`) and showcase/CI (**N5**).
7. **P4 (`gtk-renderer.md` G3–G4) & P3b (`previews.md` Phase 2):** macOS/Windows GTK4 bring-up, Accerciser AT-SPI audit (with `GtkEntry`/`GtkTextView`), and IntelliJ/Android Studio plugin last.

## Core Hardening and Base Contracts (Wave 2)

After Batch 1 landed in `PR #42`, the remaining core architectural cleanup and base contracts are tracked here so feature work builds on sound primitives:

- **Open `Modifier.Element` & unified resolution:** Unseal `Modifier.Element`, replace $O(k^2)$ `ModifierList` copying with `CombinedModifier` + zero-allocation folds, establish one canonical precedence rule across all renderers, enforce `.isFinite()` guards on `grow`/`scale`, and pass all 4 summed padding edges + `Modifier.scale` into `birch-swiftui`.
- **Transparent layout containers vs. `Surface`:** Separate an explicit `Surface` composable (reading `DefaultStyleKeys.Surface`) from structural layout primitives (`Box`, `Layout`, `Column`, `Row`, `FlowRow`, `FlowColumn`, `ScrollableColumn`) so wrappers such as `Crossfade`/`AnimatedVisibility` stay transparent when `style == null`.
- **Constraint-based `FlexLiteLayoutEngine` & custom `Layout` hardening:** Propagate `LayoutConstraints` through `LayoutMeasurer` (enabling desktop text wrapping, `FlowRow`/`FlowColumn` wrapping in bounded containers, `BirchImageNode` aspect-ratio intrinsic sizing, and true subtree re-measurement in `BirchMeasurable.measure`), narrow `BirchLayout.kt` intrinsic catches, implement `WidgetFactory.layout()` on `birch-ios` (UIKit & SwiftUI), add value equality to `LayoutConstraints`, and replace remaining silent `{}` defaults on `BirchDirectRenderer` (`Dialog`, `BottomSheet`, `Popup`, `Image`) with `UnsupportedOperationException`.
- **Foundational input, focus, semantics & graphics contracts:** Add `Modifier.clickable`, `Modifier.focusable`, and `Modifier.semantics` (`contentDescription`, `role`, `testTag`, `enabled`) building on unsealed `Modifier.Element` (directly supporting `TextField` container focus and accessibility); introduce `Canvas` / `DrawScope` / `ImageVector` foundations; make `ImageSource` `@Immutable` with cached/keyed `Bytes` equality.
- **Hot-path performance & test-suite rigor:** Memoize per-pass GTK4 measures and split hot CSS props out of full-stylesheet re-parses; add $O(1)$ key index map + resize-retained extents in `LazyViewportWindow`; remove `Pair` boxing in `Animatable.stepAnalyticalSpring`; replace any weak/tautological unit tests with cross-backend `ModifierContractTest` and custom-layout platform tests.

## Upcoming work (v1.2 / v2)

- **Core interactive & media widgets:**
  - `BasicTextField`, `TextField`, and `OutlinedTextField` across the 5 native UI renderers (`text-field.md`).
  - Remaining essential app widgets from the [App Readiness Checklist](../core/overlays.md#quick-checklist-views-still-missing-for-ready-to-build-any-app) (`Progress` indicators, `Icon` over `Canvas`/`ImageVector`, `Slider`, `Tabs`, `Dropdown`/`Menu`, `Snackbar`, `Divider`/`Card`).
- **iOS UIKit & SwiftUI parity:**
  - Implement `WidgetFactory.layout()` (`UIKitLayoutNode` & SwiftUI `Layout`) and `BirchFlowRowNode` / `BirchFlowColumnNode` wrapping on Apple.
  - Complete remaining `birch-swiftui` gaps (`Modifier.scale`, per-side padding, `BoxScope.align`).
  - Native `UIGlassEffect` (Liquid Glass) for `Paint.Glass` on iOS 26+.
- **Layout & animation expansions:**
  - Eager horizontal / bidirectional scrolling (`ScrollableRow` or axis option; virtualized horizontal scrolling is already shipped via `LazyRow`).
  - `Modifier.offset` to unlock slide/expand transitions in `AnimatedVisibility` and predictive-back transitions (`navigation.md` Phase N4).
- **Interoperability, cleanup, resources, tooling & remaining platform bring-up:**
  - **P1 (Shipped in PR #28):** Bidirectional Compose Multiplatform interop & direct `UiApplier` renderer — see [Compose Multiplatform Interop Plan](compose-interop.md).
  - **P1.5a (Completed):** Complete removal of `birch-raylib`, raylib samples, build-logic plugin/locator, and CI dependency — see [Raylib Removal Plan](raylib-removal.md).
  - **P1.5b (Planned):** Extract `FlexLiteLayoutEngine` out of `birch-core` into desktop/JVM-only `:birch-layout-flex` — see [Flex-Lite Layout Extraction Plan](flex-layout-extraction.md).
  - **P2 (Core shipped in PR #30, hardened in PR #42; `@BirchExport` KSP & polish queued):** Brownfield native interoperability (Web/Angular, Android Compose, iOS UIKit/SwiftUI, Desktop GTK4) — see [Native Interoperability Plan](native-interop.md).
  - **P2.5 (Planned — next active feature):** Native-first `BasicTextField`, `TextField`, and `OutlinedTextField` across the 5 native renderers — see [TextField Widget Plan](text-field.md).
  - **P3 (Phases 0–1 for CI; Phase 2 IDE plugin last):** Headless JVM preview renderer & IDE plugin — see [Preview Tooling Plan](previews.md).
  - **P3.5 (R0–R6 foundation shipped in PR #51; `Image` + `ImageSource` shipped in PR #37):** Native-first opt-in resource system (`birch-resources-core`, `birch-resources`, `dev.babananick.birch.resources`); remaining follow-ups include `resourcePrefix`, `Res.drawable`/`.androidResId`, `Res.plurals.*`, `LocalResourceDensityScale` host wiring, multi-module transport beyond JVM, Apple static framework/XCFramework/SwiftPM packaging, and `c_host/` C facade wiring — see [Native-First Resource System Plan](resources.md).
  - **P3.6 (Planned):** Dual-backend opt-in navigation (`:birch-decompose` & `:birch-navigation3`) over shared host `BirchBackDispatcher` / `BirchLifecycleOwner` SPI — see [Multiplatform Navigation Plan](navigation.md).
  - **P4 (G3–G4 remaining bring-up & audit):** Remaining macOS/Windows GTK4 bring-up and Accerciser audit for `birch-gtk` (Linux `linuxX64` is already shipped) — see [GTK4 Desktop Renderer](../renderers/desktop-gtk.md) and [GTK Desktop Renderer Plan](gtk-renderer.md).

## Key files & symbols

- `PROJECT.md` — Historical v1.0–v1.1 engineering status log
- [Compose Multiplatform Interop Plan](compose-interop.md) — Implemented Compose Multiplatform interop & direct `UiApplier` design plan
- [Raylib Removal Plan](raylib-removal.md) — Core isolation audit, rationale, and complete removal checklist for `birch-raylib`
- [Flex-Lite Layout Extraction Plan](flex-layout-extraction.md) — Plan to move `FlexLiteLayoutEngine` out of `birch-core` into desktop/JVM-only `:birch-layout-flex`
- [Native Interoperability Plan](native-interop.md) — Cross-platform native interoperability architecture (`@BirchExport` KSP queued)
- [TextField Widget Plan](text-field.md) — Detailed native-first `BasicTextField`, `TextField`, and `OutlinedTextField` plan across all 5 native backends
- [GTK Desktop Renderer Plan](gtk-renderer.md) — Detailed GTK4 renderer plan
- [Preview Tooling Plan](previews.md) — Detailed preview tooling plan
- [Native-First Resource System Plan](resources.md) — Detailed native-first multiplatform resource system plan (`birch-resources`)
- [Multiplatform Navigation Plan](navigation.md) — Detailed dual-backend multiplatform navigation plan (`:birch-decompose` & `:birch-navigation3`)
