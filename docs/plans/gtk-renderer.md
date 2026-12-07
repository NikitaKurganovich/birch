# GTK Desktop Renderer Plan (`birch-gtk`)

> **Status: Implemented on Linux (`linuxX64`)** — see the [GTK4 Desktop Renderer guide](../renderers/desktop-gtk.md) for current usage, CSS contracts, and runtime details. Phases G0–G2, `FlexLiteLayoutEngine` extraction, `LazyColumn`/`LazyRow`, `Switch`/`Checkbox`/`RadioButton`, `FlowRow`/`FlowColumn`, custom `Layout`/`ScrollableLayout`, native `GtkPicture` `Image`, overlays, multi-mount `BirchGtk.mountWidget` + C-ABI, and Batch 1 refcount/leak hardening (`PR #42`) are shipped; only macOS/Windows verification (G3) and Accerciser accessibility audit (G4, after `TextField`) remain.
> **Priority: P4 — Lowest Remaining (G3–G4 Bring-up & Audit)** | **Complexity: Low–Medium (Remaining Scope)** | **Late-Change Risk: Low** — see [Roadmap Prioritization](roadmap.md#plan-prioritization).

`birch-gtk` is a native desktop backend targeting **GTK4** (Linux `linuxX64` is **implemented and verified**; macOS via Quartz and Windows via MSYS2 remain queued best-effort bring-up tiers). Its goal is a native-looking Linux desktop renderer that brings real accessibility, IME/keyboard handling, and a **GTK CSS override story** matching `birch-web`.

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

## Priority & Sequencing Notes

- **Why P4 (lowest remaining priority):**
  - Core GTK4 architecture — `FlexLiteLayoutEngine` extraction, custom `BirchGtkContainer`, GObject refcount lifecycle, CSS provider priority layering (`@define-color birch_*`), `LocalDeviceTheme`, `LazyColumn`/`LazyRow`, interactive controls, `GtkPicture` native `Image`, overlays, custom `Layout`, and multi-mount `BirchGtk.mountWidget` — is **already shipped** on `linuxX64` (PRs #20, #21, #30, #33, #36–#39, #42).
  - Remaining **G3 (macOS Quartz / Windows MSYS2 bring-up & docs)** is isolated packaging/cinterop verification with low late-change risk, and becomes easier once `#13` (`birch-preview` CI) lands.
  - Remaining **G4 (Accerciser AT-SPI accessibility audit)** is far more valuable *after* `TextField` (`GtkEntry`/`GtkTextView` in [`text-field.md`](text-field.md)) and focus/semantics contracts land rather than auditing without text-input forms.
  - Hot-path GTK4 layout memoization & CSS splitting are tracked under [Core Hardening Wave 2](roadmap.md#core-hardening-and-base-contracts-wave-2).

## Planned phases & open decisions

| Phase | Scope | Status |
|---|---|---|
| **G0** | `linuxX64` spike (`.def` file, `GtkFixed` + `GtkLabel` + `GtkButton`, tick clock) + layout engine extraction to `birch-core` | Shipped (`linuxX64`, using custom `BirchGtkContainer` + extracted `FlexLiteLayoutEngine`) |
| **G1** | Full widget set, `StyleSpec` → `GtkCssProvider`, all `Arrangement`/`Alignment`/`Box` modes | Shipped (`linuxX64`, incl. `LazyColumn`/`LazyRow`, `Switch`/`Checkbox`/`RadioButton`, `Image`, `FlowRow`/`FlowColumn`, `Layout`, overlays) |
| **G2** | Theme token export (`@define-color birch_*`), user CSS overrides, `LocalDeviceTheme` | Shipped (`linuxX64`) |
| **G3** | macOS (`brew install gtk4`) and Windows (MSYS2) bring-up + setup docs | Queued (P4) |
| **G4** | Accessibility verification (Accerciser AT-SPI), refcount/leak audit, sample app integration | Partial — refcount/leak tests & sample apps shipped; Accerciser audit queued (P4, after [`text-field.md`](text-field.md)) |

Decisions finalized in G0–G2: target GTK `>= 4.10` (for CSS/IME capabilities), keep plain GTK4 without `libadwaita`, use a custom `BirchGtkContainer` instead of `GtkFixed`, extract `FlexLiteLayoutEngine` into `birch-core`, and keep desktop entry points separate (`BirchGtk.runWindow` / `BirchGtk.mountWidget`) rather than behind a unified desktop facade.

## Key files & symbols

- [GTK4 Desktop Renderer](../renderers/desktop-gtk.md) — Shipped `birch-gtk` architecture and CSS override guide
- `birch-core/src/commonMain/kotlin/dev/babananick/birch/core/layout/FlexLiteLayout.kt` — Extracted `FlexLiteLayoutEngine` shared with `birch-gtk` (slated to move into `:birch-layout-flex` per [Flex-Lite Layout Extraction](flex-layout-extraction.md))
- `birch-gtk/src/nativeMain/kotlin/dev/babananick/birch/gtk/BirchGtkHost.kt` — `BirchGtk.runWindow`, `BirchGtk.mountWidget`
- `birch-gtk/src/nativeMain/kotlin/dev/babananick/birch/gtk/GtkNodes.kt` — `GtkWidgetFactory` and native GTK4 peers
- [TextField Widget Plan](text-field.md) — Upcoming `GtkEntry` / `GtkTextView` design for GTK4
- [Flex-Lite Layout Extraction Plan](flex-layout-extraction.md) — Planned `:birch-layout-flex` extraction (`dev.babananick.birch.layout.flex`)
- [Roadmap & Design Decisions](roadmap.md) — Overall roadmap context
- [Preview Tooling Plan](previews.md) — Also consumes the extracted layout engine
