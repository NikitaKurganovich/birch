# GTK Desktop Renderer Plan (`birch-gtk`)

> **Status: Implemented on Linux (`linuxX64`)** — see the [GTK4 Desktop Renderer guide](../renderers/desktop-gtk.md) for current usage, CSS contracts, and runtime details. macOS and Windows GTK4 verification remain queued.

`birch-gtk` is a planned native desktop backend targeting **GTK4** (Linux first-class; macOS via Quartz and Windows via MSYS2 as best-effort tiers). Its goal is a native-looking Linux desktop renderer that brings real accessibility, IME/keyboard handling, and a **GTK CSS override story** matching `birch-web`.

## Why GTK alongside raylib?

`birch-raylib` already runs across Linux, macOS, and Windows with custom drawing. GTK4 adds three capabilities raylib cannot provide cheaply:
1. **Native Linux look, keyboard focus, and IME** on both Wayland and X11.
2. **Real accessibility (AT-SPI)** for free on leaf widgets (`GtkLabel`, `GtkButton`, future text inputs).
3. **First-class CSS styling overrides** (`GtkCssProvider`), usable from both Kotlin and C (`gtk_css_provider_load_from_file`) with the same `.birch-*` class names and token contract as `birch-web`.

## Planned architecture: Hybrid `GtkFixed` + native leaves

Pure `GtkBox` mapping cannot cleanly express `SpaceAround`/`SpaceEvenly` or overlay `Box`, while pure custom `GtkDrawingArea` throws away GTK's accessibility and IME. The planned architecture combines the best of both:

```text
  BirchNode tree
    ├── Shared flex-lite layout engine (extracted from birch-raylib into birch-core)
    │     └── computes per-node Rect allocations (measuring text via Pango)
    ├── Containers (Column / Row / Box) -> GtkFixed placing children at computed Rects
    ├── Leaf widgets                    -> real GtkLabel, GtkButton, empty GtkWidget (Spacer)
    └── Paint (StyleSpec + BirchTheme)  -> GtkCssProvider + .birch-* classes + @define-color tokens
```

### Key runtime pieces

- **Shared layout extraction:** Extract `birch-raylib`'s ~200-line flex-lite layout engine into `birch-core` `commonMain`, parameterized by a text-measurement callback (raylib `MeasureTextEx`, GTK Pango, JVM AWT `FontMetrics`).
- **Frame clock:** `gtk_widget_add_tick_callback` drives a `FramePulseClock` (`MonotonicFrameClock`).
- **Main dispatcher:** Schedules coroutines onto GLib's main context (`g_main_context_invoke_full`).
- **Device theme:** Observe `GtkSettings` (`gtk-application-prefer-dark-theme` / theme name) via `notify` signals, falling back to `DeviceTheme.Light` on headless/tiling setups without a settings daemon.

## Primary engineering risks

- **GObject refcounting:** GTK widgets start with floating references; Birch peers must sink/ref cleanly and unref on tree removal (`onRemoved`). Dispose paths and leak/refcount checks will be built first.
- **GTK4 cinterop compile times:** GTK4 headers are large; cinterop outputs must stay strictly in native targets (never common metadata) and rely on aggressive Gradle caching.

## Planned phases & open decisions

| Phase | Scope |
|---|---|
| **G0** | `linuxX64` spike (`.def` file, `GtkFixed` + `GtkLabel` + `GtkButton`, tick clock) + layout engine extraction to `birch-core` |
| **G1** | Full widget set, `StyleSpec` → `GtkCssProvider`, all `Arrangement`/`Alignment`/`Box` modes |
| **G2** | Theme token export (`@define-color birch_*`), user CSS overrides, `LocalDeviceTheme` |
| **G3** | macOS (`brew install gtk4`) and Windows (MSYS2) bring-up + setup docs |
| **G4** | Accessibility verification (Accerciser), refcount/leak audit, sample app integration |

Open decisions to finalize before G0: minimum GTK version (recommended `>= 4.10` for CSS/IME improvements vs. Ubuntu 22.04's `4.6`), whether to stay plain GTK4 before considering `libadwaita`'s `StyleManager`, and whether desktop entry points stay separate (`BirchGtk.runWindow`) or unify behind a shared desktop host facade later.

## Key files & symbols

- `docs/renderers/desktop-gtk.md` — Shipped `birch-gtk` architecture and CSS override guide
- `birch-core/src/commonMain/kotlin/birch/core/layout/FlexLiteLayout.kt` — Extracted `FlexLiteLayoutEngine` shared with `birch-raylib` and `birch-gtk`
- `birch-gtk/src/nativeMain/kotlin/birch/gtk/BirchGtkHost.kt` — `BirchGtk.runWindow`
- `docs/plans/roadmap.md` — Overall roadmap context
- `docs/plans/previews.md` — Also consumes the extracted layout engine
