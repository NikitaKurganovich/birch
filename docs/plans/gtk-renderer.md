# GTK Desktop Renderer Plan (`birch-gtk`)

> **Status: Implemented on Linux (`linuxX64`)** — see the [GTK4 Desktop Renderer guide](../renderers/desktop-gtk.md) for current usage, CSS contracts, and runtime details. Phases G0–G2, `FlexLiteLayoutEngine` extraction, and `LazyColumn`/`LazyRow` are shipped; only macOS/Windows verification (G3) and Accerciser accessibility audit (G4) remain.
> **Priority: P4 — Lowest Remaining (G3–G4 Bring-up & Audit)** | **Complexity: Low–Medium (Remaining Scope)** | **Late-Change Risk: Low** — see [Roadmap Prioritization](roadmap.md#plan-prioritization).

`birch-gtk` is a native desktop backend targeting **GTK4** (Linux `linuxX64` is **implemented and verified**; macOS via Quartz and Windows via MSYS2 remain queued best-effort bring-up tiers). Its goal is a native-looking Linux desktop renderer that brings real accessibility, IME/keyboard handling, and a **GTK CSS override story** matching `birch-web`.

## Why GTK alongside raylib?

`birch-raylib` already runs across Linux, macOS, and Windows with custom drawing. GTK4 adds three capabilities raylib cannot provide cheaply:
1. **Native Linux look, keyboard focus, and IME** on both Wayland and X11.
2. **Real accessibility (AT-SPI)** for free on leaf widgets (`GtkLabel`, `GtkButton`, future text inputs).
3. **First-class CSS styling overrides** (`GtkCssProvider`), usable from both Kotlin and C (`gtk_css_provider_load_from_file`) with the same `.birch-*` class names and token contract as `birch-web`.

## Shipped architecture: Hybrid `BirchGtkContainer` + native leaves

Pure `GtkBox` mapping cannot cleanly express `SpaceAround`/`SpaceEvenly` or overlay `Box`, while pure custom `GtkDrawingArea` throws away GTK's accessibility and IME. The shipped architecture combines a custom `GtkWidget` container (`BirchGtkContainer`) with real native GTK4 leaf and scroll widgets:

```text
  BirchNode tree
    ├── Shared FlexLiteLayoutEngine (extracted from birch-raylib into birch-core)
    │     └── computes per-node LayoutRect allocations (measuring text via gtk_widget_measure / Pango)
    ├── Containers (Root / Column / Row / Box / Spacer) -> BirchGtkContainer ("birch-node")
    ├── Scroll & Lazy Lists           -> GtkScrolledWindow + LazyViewportWindow (LazyColumn / LazyRow)
    ├── Leaf widgets                    -> real GtkLabel, GtkButton
    └── Paint (StyleSpec + BirchTheme)  -> GtkStyleSheetManager (GtkCssProvider 600..603) + .birch-* + @define-color
```

### Key runtime pieces

- **Shared layout extraction (shipped in PR #20):** `birch-raylib`'s flex-lite layout engine is extracted into `birch-core` (`FlexLiteLayoutEngine` in `commonMain`), parameterized by a `LayoutMeasurer` callback (raylib `MeasureTextEx`, GTK `gtk_widget_measure`/Pango, future JVM AWT `FontMetrics`).
- **Frame clock (shipped):** `GtkFrameClock` uses on-demand `gtk_widget_add_tick_callback` callbacks driving `FramePulseClock` (`MonotonicFrameClock`) and removes itself when idle (`G_SOURCE_REMOVE`).
- **Main dispatcher (shipped):** `GlibMainDispatcher` schedules coroutines and `Delay` onto GLib's default `GMainContext`.
- **Device theme (shipped):** `GtkDeviceThemeObserver` observes `GtkSettings` (`gtk-interface-color-scheme`, `gtk-application-prefer-dark-theme`, `gtk-theme-name`) via `notify` signals, falling back to `DeviceTheme.Light` on headless/tiling setups without a settings daemon.

## Primary engineering risks

- **GObject refcounting (mitigated):** GTK widgets start with floating references; Birch peers sink/ref cleanly and unref on tree removal (`onRemoved`) and `BirchRoot.dispose()`, verified by `GtkLifecycleAndRefcountTest` in `:birch-gtk:linuxX64Test`.
- **GTK4 cinterop compile times (mitigated):** GTK4 headers are large; cinterop outputs stay strictly in native targets (never common metadata) via `BirchGtkPlugin` and `GtkLocator`.

## Priority & Sequencing Notes

- **Why P4 (lowest remaining priority):**
  - All high-complexity core GTK4 architecture — `FlexLiteLayoutEngine` extraction, custom `BirchGtkContainer`, GObject refcount lifecycle (`GtkLifecycleAndRefcountTest`), CSS provider priority layering (`@define-color birch_*`), `LocalDeviceTheme`, and `LazyColumn`/`LazyRow` virtualization — is **already shipped** on `linuxX64` (PRs #20 and #21).
  - Remaining **G3 (macOS Quartz / Windows MSYS2 bring-up & docs)** is isolated packaging/cinterop verification with low late-change risk, and becomes easier once `#13` (CI & portable native toolchain discovery) lands.
  - Remaining **G4 (Accerciser AT-SPI accessibility audit)** is far more useful *after* interactive form widgets (`TextInput`, `Toggle`, keyboard focus traversal) ship rather than auditing only `Text`/`Button`.
- **High-lock-in GTK4 item moved to P2:**
  - Multi-mount GTK4 isolation (process-global node IDs replacing per-session `GtkHostContext.nextId`, ref-counted display-level `GtkStyleSheetManager`, `.birch-s<id>` token scoping, `BirchGtk.mountWidget`, and `@CName` C-ABI `sharedLib`) *does* get harder if deferred, and is therefore prioritized at **P2** inside [`native-interop.md`](native-interop.md) (Phases I0/I3).

## Planned phases & open decisions

| Phase | Scope | Status |
|---|---|---|
| **G0** | `linuxX64` spike (`.def` file, `GtkFixed` + `GtkLabel` + `GtkButton`, tick clock) + layout engine extraction to `birch-core` | Shipped (`linuxX64`, using custom `BirchGtkContainer` + extracted `FlexLiteLayoutEngine`) |
| **G1** | Full widget set, `StyleSpec` → `GtkCssProvider`, all `Arrangement`/`Alignment`/`Box` modes | Shipped (`linuxX64`, full widget set including `LazyColumn`/`LazyRow` from PR #21) |
| **G2** | Theme token export (`@define-color birch_*`), user CSS overrides, `LocalDeviceTheme` | Shipped (`linuxX64`) |
| **G3** | macOS (`brew install gtk4`) and Windows (MSYS2) bring-up + setup docs | Queued (P4) |
| **G4** | Accessibility verification (Accerciser), refcount/leak audit, sample app integration | Partial — refcount tests & sample app shipped; Accerciser audit queued (P4) |

Decisions finalized in G0–G2: target GTK `>= 4.10` (for CSS/IME capabilities), keep plain GTK4 without `libadwaita`, use a custom `BirchGtkContainer` instead of `GtkFixed`, extract `FlexLiteLayoutEngine` into `birch-core`, and keep desktop entry points separate (`BirchGtk.runWindow`) rather than behind a unified desktop facade.

## Key files & symbols

- `docs/renderers/desktop-gtk.md` — Shipped `birch-gtk` architecture and CSS override guide
- `birch-core/src/commonMain/kotlin/birch/core/layout/FlexLiteLayout.kt` — Extracted `FlexLiteLayoutEngine` shared with `birch-raylib` and `birch-gtk`
- `birch-gtk/src/nativeMain/kotlin/birch/gtk/BirchGtkHost.kt` — `BirchGtk.runWindow`
- `docs/plans/roadmap.md` — Overall roadmap context
- `docs/plans/previews.md` — Also consumes the extracted layout engine
