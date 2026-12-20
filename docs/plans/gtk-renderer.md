# GTK Desktop Renderer Plan (`birch-gtk`)

> **Status: Implemented across Linux, macOS, and Windows (Phases G0–G3 Shipped)** — see the [GTK4 Desktop Renderer guide](../renderers/desktop-gtk.md) for current usage, CSS contracts, and runtime details. Phases G0–G2, `FlexLiteLayoutEngine` extraction (`PR #20`), `LazyColumn`/`LazyRow` (`PR #21`), `Switch`/`Checkbox`/`RadioButton` (`PR #33`), overlays (`PR #36`), native `GtkPicture` `Image` (`PR #37`), `FlowRow`/`FlowColumn` (`PR #38`), custom `Layout`/`ScrollableLayout` (`PR #39`), multi-mount `BirchGtk.mountWidget` + C-ABI (`PR #30`), Batch 1 refcount/leak hardening (`PR #42`), **G3 macOS (`macosArm64`) & Windows (`mingwX64`) GTK4 CI + `GtkLocator` bring-up (`PR #46`)**, and portable desktop packaging (`PR #52`) are shipped. Only the **G4 Accerciser accessibility audit** (after `TextField` and `Modifier.semantics`) and targeted hardening/build items (`#10`, `#26`, `#29`, Wave 2 perf) remain.
> **Priority: P4 — Lowest Remaining (G4 Audit & Follow-Up Hardening)** | **Complexity: Low–Medium (Remaining Scope)** | **Late-Change Risk: Low** — see [Roadmap Prioritization](roadmap.md#plan-prioritization).

`birch-gtk` is a native desktop backend targeting **GTK4** across **Linux (`linuxX64`)**, **macOS (`macosArm64`, Homebrew GTK4)**, and **Windows (`mingwX64`, MSYS2 UCRT64 GTK4)**. Its goal is a native-looking desktop renderer with real accessibility, IME/keyboard handling, and a **GTK CSS override story** matching `birch-web`.

## Why GTK4 for Desktop?

GTK4 provides Birch's native Linux/desktop UI toolkit with three core capabilities:
1. **Native Linux look, keyboard focus, and IME** on both Wayland and X11.
2. **Real accessibility (AT-SPI)** for free on leaf widgets (`GtkLabel`, `GtkButton`, `GtkSwitch`, `GtkCheckButton`, `GtkPicture`, and upcoming `GtkEntry`/`GtkTextView`).
3. **First-class CSS styling overrides** (`GtkCssProvider`), usable from both Kotlin and C (`gtk_css_provider_load_from_file`) with the same `.birch-*` class names and token contract as `birch-web`.

## Shipped architecture: Hybrid `BirchGtkContainer` + native leaves

Pure `GtkBox` mapping cannot cleanly express `SpaceAround`/`SpaceEvenly` or overlay `Box`, while pure custom `GtkDrawingArea` throws away GTK's accessibility and IME. The shipped architecture combines a custom `GtkWidget` container (`BirchGtkContainer`) with real native GTK4 leaf and scroll widgets:

```mermaid
flowchart LR
    Tree["BirchNode tree"] --> Flex["Shared FlexLiteLayoutEngine (in birch-core)"]
    Flex --> Measure["computes per-node LayoutRect allocations<br/>(measuring native widgets via gtk_widget_measure / Pango)"]
    Tree --> Containers["Containers (Root / Column / Row / FlowRow / FlowColumn / Box / Layout / Spacer / Overlays)<br/>-> BirchGtkContainer ('birch-node')"]
    Tree --> Scroll["Scroll & Lazy Lists<br/>-> GtkScrolledWindow + LazyViewportWindow (LazyColumn / LazyRow)"]
    Tree --> Leaves["Native leaf widgets<br/>-> GtkLabel, GtkButton, GtkSwitch, GtkCheckButton, GtkPicture (upcoming: GtkEntry / GtkTextView)"]
    Tree --> Host["Foreign / embedded slots<br/>-> GtkHostNode (GTKWidget* slots via BirchGtk.mountWidget)"]
    Tree --> Paint["Paint (StyleSpec + BirchTheme)<br/>-> GtkStyleSheetManager (GtkCssProvider 600..603) + .birch-* + @define-color"]
```

### Key runtime pieces

- **Shared layout extraction (shipped in PR #20):** `birch-core`'s `FlexLiteLayoutEngine` is parameterized by a `LayoutMeasurer` callback (`gtk_widget_measure` / Pango on GTK4, future JVM AWT `FontMetrics`).
- **Frame clock (shipped):** `GtkFrameClock` uses on-demand `gtk_widget_add_tick_callback` callbacks driving `FramePulseClock` (`MonotonicFrameClock`) and removes itself when idle (`G_SOURCE_REMOVE`).
- **Main dispatcher (shipped):** `GlibMainDispatcher` schedules coroutines and `Delay` onto GLib's default `GMainContext`.
- **Device theme (shipped):** `GtkDeviceThemeObserver` observes `GtkSettings` (`gtk-interface-color-scheme`, `gtk-application-prefer-dark-theme`, `gtk-theme-name`) via `notify` signals, falling back to `DeviceTheme.Light` on headless/tiling setups without a settings daemon.
- **Multi-mount embedding & lifecycle safety (shipped in PR #30 & PR #42):** `BirchGtk.mountWidget` (`BirchGtkHost`), process-global node IDs, `SharedEmbeddedBaseCss` ref-counted display CSS provider, `ComposeNodeLifecycleCallback` (`onDeactivate`/`onReuse`/`onRelease`), and `GtkLifecycleAndRefcountTest` / `GtkComplianceAndLeakTest`.

## Primary engineering risks

- **GObject refcounting (mitigated):** GTK widgets start with floating references; Birch peers sink/ref cleanly and unref on tree removal (`onRemoved`/`onRelease`) and `BirchRoot.dispose()`, verified by `GtkLifecycleAndRefcountTest` and `GtkComplianceAndLeakTest` in `:birch-gtk:linuxX64Test`.
- **GTK4 cinterop compile times (mitigated):** GTK4 headers are large; cinterop outputs stay strictly in native targets (never common metadata) via `BirchGtkPlugin` and `GtkLocator`.

## Remaining Work

- **G4 — Accessibility & AT-SPI audit (P4):** Run Accerciser AT-SPI verification after `TextField` (`GtkEntry`/`GtkTextView` in [TextField Widget Plan](text-field.md)) and `Modifier.semantics` ([Accessibility & Automated Testing Plan](accessibility-and-testing.md)) land.
- **Open GTK4 hardening, build & DevTools items:**
  - **`#29` (P0 — Build performance):** Refactor `GtkLocator.kt` from synchronous `ProcessBuilder` calls to Gradle `ValueSource` / `providers.exec` and host-gate `gtkLinkerOpts(targetName)` in all 4 GTK `build.gradle.kts` scripts so non-host targets never shell out to `pkg-config`.
  - **`#10` (P1 — Multi-root isolation):** Scope standalone `BirchGtk.runWindow` / `startWindowSession` theme tokens instead of installing display-global `@define-color birch_*`, and retire `LocalBirchThemeSync` once replaced by a host-level theme observer.
  - **`#26` (P3 — DevTools overlay):** Move the GTK `--devtools` overlay out of the app `BirchNode` tree into a host-managed overlay layer driven by active-work / jank metrics instead of raw inter-frame FPS.
  - **Core Hardening Wave 2 (P1):** Memoize per-pass `gtk_widget_measure` calls and split hot CSS properties out of full stylesheet re-parses.
  - **Remote image caching (`P2.8`):** Plug `GtkImageNode` into the Coil-style memory/disk cache and size-aware `GdkPixbuf` → `GdkTexture` downsampling planned in [Remote Image Caching Plan](image-caching.md).

## Shipped phases & finalized decisions

| Phase | Scope | Status |
|---|---|---|
| **G0** | `linuxX64` spike, custom `BirchGtkContainer`, tick clock, and `FlexLiteLayoutEngine` extraction (`PR #20`) | **Shipped** |
| **G1** | Full widget set (`LazyColumn`/`LazyRow`, `Switch`/`Checkbox`/`RadioButton`, `Image`, `FlowRow`/`FlowColumn`, custom `Layout`, overlays) | **Shipped** |
| **G2** | Theme token export (`@define-color birch_*`), user CSS overrides, `LocalDeviceTheme`, multi-mount CSS scoping (`PR #30`, `PR #42`) | **Shipped** |
| **G3** | macOS (`macosArm64`, Homebrew GTK4) & Windows (`mingwX64`, MSYS2 UCRT64 GTK4) CI test jobs, `GtkLocator` cross-platform discovery, and setup docs (`PR #46`, `PR #52`) | **Shipped** |
| **G4** | Refcount/leak test suites (`GtkLifecycleAndRefcountTest`, `GtkComplianceAndLeakTest`), sample apps, and Accerciser AT-SPI audit | **Partial** — tests & samples shipped; Accerciser audit queued after [`text-field.md`](text-field.md) & [`accessibility-and-testing.md`](accessibility-and-testing.md) |

Decisions finalized in G0–G3: target GTK `>= 4.10` (for CSS/IME capabilities), keep plain GTK4 without `libadwaita`, use a custom `BirchGtkContainer` instead of `GtkFixed`, extract `FlexLiteLayoutEngine` (slated for `:birch-layout-flex`), and keep desktop entry points separate (`BirchGtk.runWindow` / `BirchGtk.mountWidget`) rather than behind a unified desktop facade.

## Key files & symbols

- [GTK4 Desktop Renderer](../renderers/desktop-gtk.md) — Shipped `birch-gtk` architecture and CSS override guide
- `birch-core/src/commonMain/kotlin/dev/babananick/birch/core/layout/FlexLiteLayout.kt` — Extracted `FlexLiteLayoutEngine` shared with `birch-gtk` (slated to move into `:birch-layout-flex` per [Flex-Lite Layout Extraction](flex-layout-extraction.md))
- `birch-gtk/src/nativeMain/kotlin/dev/babananick/birch/gtk/BirchGtkHost.kt` — `BirchGtk.runWindow`, `BirchGtk.mountWidget`
- `birch-gtk/src/nativeMain/kotlin/dev/babananick/birch/gtk/GtkNodes.kt` — `GtkWidgetFactory`, `GtkImageNode`, and native GTK4 peers
- `build-logic/convention/src/main/kotlin/dev/babananick/birch/convention/GtkLocator.kt` — Cross-platform GTK4 discovery (`#29` target for `ValueSource`)
- [TextField Widget Plan](text-field.md) — Upcoming `GtkEntry` / `GtkTextView` design for GTK4
- [Accessibility & Automated Testing Plan](accessibility-and-testing.md) — `Modifier.semantics` & AT-SPI prerequisites for G4
- [Remote Image Caching Plan](image-caching.md) — Coil-style memory/disk caching & `GdkTexture` downsampling for `GtkImageNode`
- [Flex-Lite Layout Extraction Plan](flex-layout-extraction.md) — Planned `:birch-layout-flex` extraction (`dev.babananick.birch.layout.flex`)
- [Roadmap & Design Decisions](roadmap.md) — Overall roadmap context
- [Preview Tooling Plan](previews.md) — Also consumes the extracted layout engine
