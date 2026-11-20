# GTK Renderer — Plan (birch-gtk)

> Status: PLANNED · Created 2026-11-09 · Parallel track, not part of ROADMAP-v1.1.
> Start after v1.1 Phase B lands (this plan consumes the new Arrangement/Box model).
> Related: docs/plans/ROADMAP-v1.1.md (phases B/C/D define the APIs this consumes),
> docs/plans/previews.md (shares the layout-engine extraction, §3).

## 0. Why GTK, and the honest platform matrix

The user goal: a native-looking Linux desktop renderer with the same styling-override
story as the web renderer (CSS), on native platforms (Linux, macOS, Windows).

| OS | GTK4 availability | Honesty assessment |
|---|---|---|
| Linux | First-class (`pkg-config gtk4`); the toolkit GNOME/Cinnamon/Mint are built on | **The** native Linux desktop look; Wayland + X11 both supported by GDK |
| macOS | `brew install gtk4` (Quartz backend, no X11 needed) | Renders correctly but **visibly non-native** (no Aqua chrome, different fonts/spacing) |
| Windows | MSYS2 `pacman -S mingw-w64-x86_64-gtk4` | Works, heaviest packaging story, non-native look; best-effort tier |

Counterargument to "GTK for all three desktops": raylib already covers all three with a
game-style custom-drawn renderer. GTK's unique value is (a) **Linux-native look and
input/IME**, (b) **GTK CSS** as a first-class styling override path — the exact analog
of the web CSS contract from ROADMAP Phase C3, (c) **free accessibility**: real
GtkWidgets get AT-SPI roles, keyboard focus, IME, and screen-reader support without us
writing any of it. If those three don't matter to an app, raylib is already there.

## 1. Architecture decision (recommended: hybrid)

**A. Pure peer-widget mapping** (GtkBox/GtkLabel/GtkButton): maximum a11y for free,
but GtkBox cannot express SpaceAround/SpaceEvenly, per-child cross-axis alignment is
limited, and overlay Box doesn't exist — we'd fight the toolkit exactly like we
currently approximate on UIStackView (ROADMAP B3).

**B. Single-surface custom drawing** (GtkDrawingArea + ported flex-lite layout): full
layout control (same engine as raylib), but we lose widget-level a11y, IME, and focus
handling — re-creating what GTK exists to provide.

**C. Hybrid (recommended):** `GtkFixed` as the positioning canvas for Birch containers;
real leaf widgets (GtkLabel, GtkButton, GtkEntry later) as children; manual flex-lite
layout computes every child's `GtkFixed` allocation (same arithmetic as the raylib
engine — see §3); container/leaf *background paint* via GTK CSS classes driven from the
resolved `StyleSpec` (GTK CSS does rounded rects, borders, linear gradients, and opacity
natively — our entire `StyleSpec` maps to CSS, which is what makes the hybrid coherent).

Consequences: arrangement modes are exact arithmetic (no UIKit-style approximations),
overlay Box = set child allocations, a11y comes from the real leaf widgets, and the
style override story is symmetric with web: **same class names (`birch-column`,
`birch-button`, …), same `--birch-*` token contract, consumed as GTK CSS.**

## 2. Widget mapping (Birch node → GTK)

| Birch | GTK | Notes |
|---|---|---|
| Root | GtkWindow > GtkFixed | Window sizing from `runWindow` params |
| Column / Row | GtkFixed child GtkWidgets | allocations from flex-lite; alignment is math, not toolkit |
| Box (overlay) | GtkFixed | children allocated per ContentAlignment; grow → fill axis |
| Text | GtkLabel | wrap/justify from TextStyle; Pango markup not used (plain text) |
| Button | GtkButton | GtkGestureClick not needed — GtkButton has `clicked` |
| Spacer | empty GtkWidget | allocation from modifier |
| StyleSpec paint | CSS classes + GtkStyleProvider | one provider per theme; inline styles via per-widget `css_classes` + style-provider priority |

Input: leaf widgets only (buttons first). Custom-painted hit areas are out of scope
until a custom-draw node type exists.

## 3. Layout engine: extract to birch-core (shared win)

The flex-lite engine (`intrinsicSize`/`outerSize`/`layoutLinear`/`layoutOverlay`) is
~200 lines of pure arithmetic in birch-raylib today, and the preview plan
(docs/plans/previews.md Phase 0) needs the same logic on JVM. Extract once, use three
times:

- Move to `birch-core` `commonMain` as an internal engine: input = node tree +
  per-node intrinsic-size provider callback (renderers differ in *measurement*:
  raylib measures text via `MeasureTextEx`, GTK via Pango, JVM via AWT FontMetrics).
  Output = per-node frames (a small immutable `Rect` value type in core — closing the
  geometry gap noted in ROADMAP Phase F).
- birch-raylib and birch-gtk both consume it; raylib keeps only its drawing/input.
- GTK layout runs on `gtk_widget_add_tick_callback` frames (also the
  `MonotonicFrameClock` source — tick callback maps 1:1).

## 4. Frame clock, input, device theme

- **Clock:** `gtk_widget_add_tick_callback(root, GDK_FRAME_CLOCK_PHASE_UPDATE/PAINT)`
  → drives `MonotonicFrameClock` (same shape as RAF/CADisplayLink hosts).
- **Input:** GtkButton `clicked` signal → `node.onClick()`; keyboard/focus handling is
  toolkit-provided (advantage over raylib).
- **Device theme:** observe `GtkSettings:gdk `gtk-theme-name` /
  `gtk-application-prefer-dark-theme` via the `notify` signal → feeds
  `LocalDeviceTheme` (ROADMAP C1/C2). libadwaita's `StyleManager` is the more reliable
  signal source but adds a dependency — start with plain GtkSettings, upgrade if the
  signal is unreliable across environments (it depends on the desktop's settings
  daemon; headless/tiling-WM setups may never send it — document as raylib-parity
  "no signal" fallback).

## 5. Styling override paths (the "overridable from native" requirement)

1. **Theme tokens → CSS:** birch-gtk generates a `GtkCssProvider` from the active
   `BirchTheme` (accent/surface/radius → CSS custom properties, GTK 4.10+ supports
   `var()`-like tokens via `@define-color`; use `@define-color birch_accent ...`).
2. **User CSS override:** documented class contract (`birch-root`, `birch-column`,
   `birch-row`, `birch-box`, `birch-text`, `birch-button`, `birch-spacer`) +
   `GtkCssProvider.load_from_data` at a documented priority — users style Birch in
   plain CSS, from Kotlin or from **C via `gtk_css_provider_load_from_file`** — a real
   C-level override path with zero extra SPI (GTK is C; this is the strongest
   "native tools" story of any renderer).
3. **Kotlin SPI:** the ROADMAP C5 `NodePainter`-style hook applies unchanged.

## 6. cinterop & memory management (the two real risks)

- **def file:** `headers = gtk4/gtk.h`, `compilerOpts`/`linkerOpts` from
  `pkg-config --cflags/--libs gtk4` baked per-target (raylib's per-target generated
  `.def` pattern in `build-logic` already solves this). GTK4 headers are enormous —
  expect multi-minute cinterop runs; cache aggressively, don't put gtk in the common
  metadata path.
- **GObject refcounting:** widgets are floating references until sunk into a parent;
  Birch peers hold a `StableRef`/explicit ref and must unref on tree removal. This is
  the classic leak/crash vector — write the dispose paths first, not last, and add an
  object-count regression test (`g_object_get_qdata` counter or valgrind run on Linux).
- GLib main loop vs Kotlin coroutines: run the composition scope on the GLib main
  context (tick callback already runs there); `Dispatchers.Main` equivalent = a
  dispatcher that schedules onto `g_main_context_invoke_full`.

## 7. Phases & effort

| Phase | Content | Effort |
|---|---|---|
| G0 | linuxX64 spike: def file compiles, window + GtkFixed + GtkLabel + GtkButton, tick clock, click wired; layout engine extracted to birch-core | 1 wk |
| G1 | Full widget coverage (Text/Button/Spacer/styles), StyleSpec → CSS provider, arrangement modes via allocations | 1–1.5 wk |
| G2 | Theme/CSS contract + user-CSS override + device theme observation | 3–5 d |
| G3 | macOS (brew gtk4) and Windows (MSYS2) bring-up + packaging docs in native-setup.md | 1 wk (Windows likely slippery) |
| G4 | A11y pass (labels/buttons verified with Accerciser), dispose/refcount audit, example app | 3–5 d |

Target priority: **linuxX64 first-class; macos next; windows best-effort** (document
any MSYS2 breakage honestly rather than delaying Linux quality).

## 8. Open decisions (choose before G0)

1. **libadwaita dependency?** Recommendation: no for v1 (plain GTK4 + GtkSettings);
   revisit for StyleManager dark-mode reliability.
2. **GTK minimum version:** recommend >= 4.10 (CSS color tokens, better IME APIs);
   Ubuntu 22.04 ships 4.6 — document the tradeoff.
3. **Window API shape:** extend `BirchGtk.runWindow(...)` mirroring BirchRaylib, vs a
   shared "desktop host" facade across raylib+GTK. Recommendation: mirror now, unify
   in the desktop-host facade during v1.2 once both exist to compare.
