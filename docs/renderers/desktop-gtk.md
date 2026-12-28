# Desktop Renderer (`birch-gtk`)

`birch-gtk` is a native desktop backend built on **GTK4** via Kotlin/Native cinterop (`linuxX64`, `macosArm64`, and `mingwX64`). `birch-gtk` mounts real native GTK4 controls for interactive leaves (`GtkLabel`, `GtkButton`, `GtkSwitch`, `GtkCheckButton`, `GtkScrolledWindow`) inside a custom `GtkWidget` container (`BirchGtkContainer`) driven by `dev.babananick.birch.layout.flex.FlexLiteLayoutEngine` from its `:birch-layout-flex` implementation dependency.

## Entry point

```kotlin
import dev.babananick.birch.gtk.BirchGtk

fun main() {
    BirchGtk.runWindow(
        title = "Birch Desktop (GTK4)",
        width = 420,
        height = 520,
        applicationId = null,     // null -> G_APPLICATION_NON_UNIQUE
        defaultStyles = true,     // load base stylesheet & @define-color token sync
        userCss = null,           // optional inline GTK4 CSS overrides
        userCssPath = null,       // optional path to a GTK4 CSS override file
        deviceTheme = null,       // null -> follow GtkSettings live
    ) {
        MyApp()
    }
}
```

### Architecture & runtime loop

```mermaid
flowchart LR
    Tree["BirchNode tree"] --> Container["BirchGtkContainer ('birch-node')<br/>Column / Row / Box / Root / Spacer"]
    Container --> Flex["FlexLiteLayoutEngine<br/>shared flex-lite layout (birch-layout-flex)"]
    Tree --> Leaves["Native GTK4 leaves<br/>GtkLabel, GtkButton, GtkSwitch, GtkCheckButton, GtkScrolledWindow"]
    Tree --> Dispatch["GlibMainDispatcher<br/>CoroutineDispatcher + Delay on GMainContext"]
    Tree --> Clock["GtkFrameClock<br/>on-demand gtk_widget_add_tick_callback + FrameMonitor"]
    Tree --> Styles["GtkStyleSheetManager<br/>GtkCssProvider priority ladder (600..603)"]
```

- **Shared flex-lite layout:** `Column`, `Row`, `Box`, and `ScrollableColumn` resolve their layout rects via `dev.babananick.birch.layout.flex.FlexLiteLayoutEngine`, querying native GTK4 widget dimensions (`gtk_widget_measure` / Pango) for `GtkLabel`, `GtkButton`, `GtkSwitch`, and `GtkCheckButton` so CSS padding, font metrics, and native indicator sizes participate automatically.
- **Virtualized lazy lists:** `LazyColumn` and `LazyRow` pair a native `GtkScrolledWindow` and custom `BirchGtkContainer` virtual canvas with `birch-core`'s shared `LazyViewportWindow` and `LazySlotManager`, mounting only visible + overscan `GtkLazySlotNode` peers and recycling off-screen GTK4 widget subtrees across `contentType` pools.
- **Visual transforms & opacity:** `Modifier.scale` translates into center-pivoted `GskTransform` allocations inside `gtk_widget_allocate`, and `StyleSpec.opacity` maps directly to `gtk_widget_set_opacity` without reparsing CSS.
- **On-demand frame clock:** `GtkFrameClock` installs a GTK tick callback only while `withFrameNanos` waiters or pending node updates are active, removing itself when idle (`G_SOURCE_REMOVE`).
- **Clean lifecycle & GObject refcounting:** All peers sink floating GTK references on creation, unparent cleanly when removed, disconnect signal handlers, remove display CSS providers, and unref on `BirchRoot.dispose()`.

## GTK4 CSS override contract

`birch-gtk` mirrors `birch-web`'s class names and theme token export so apps and desktop themes can style Birch widgets in plain GTK4 CSS:

| Birch widget | GTK4 widget / CSS name | CSS class(es) |
|---|---|---|
| Root | `BirchGtkContainer` (`birch-node`) | `.birch-root` |
| `Box` | `BirchGtkContainer` (`birch-node`) | `.birch-box` |
| `Column` | `BirchGtkContainer` (`birch-node`) | `.birch-column` |
| `Row` | `BirchGtkContainer` (`birch-node`) | `.birch-row` |
| `ScrollableColumn` | `GtkScrolledWindow` | `.birch-scroll .birch-column` |
| `LazyColumn` / `LazyRow` | `GtkScrolledWindow` | `.birch-lazy-list` + `.birch-lazy-vertical` / `.birch-lazy-horizontal` (`.birch-lazy-canvas`, `.birch-lazy-item`) |
| `Text` | `GtkLabel` | `.birch-text` |
| `Button` | `GtkButton` | `.birch-button` |
| `Switch` | `GtkSwitch` | `.birch-switch` |
| `Checkbox` | `GtkCheckButton` | `.birch-checkbox` |
| `RadioButton` | `GtkCheckButton` (grouped with hidden anchor via `gtk_check_button_set_group`) | `.birch-radio` |
| `Spacer` | `BirchGtkContainer` (`birch-node`) | `.birch-spacer` |
| `Host` | `BirchGtkContainer` (`birch-node`) | `.birch-host` |

### Theme tokens (`@define-color birch_*`)

When `defaultStyles = true`, `ThemeGtkCssSync` exports `Color` tokens from `LocalBirchTheme` as `@define-color birch_<snake_case>` definitions (for example, `tokenKey<Color>("accent")` becomes `@define-color birch_accent ...`, and both `onSurface` and `on-surface` normalize to `@define-color birch_on_surface ...`). Non-color tokens such as `Dp` are skipped because GTK `@define-color` accepts color values only.

Providers attach in priority order (`600` base defaults, `601` `LocalBirchTheme` tokens, `602` `userCss` / `userCssPath`, `603` coalesced per-node inline rules `#birch-n<id>`), so user CSS overrides base defaults while inline Kotlin `style { }` wins per widget.

## Device theme (`LocalDeviceTheme`)

When `deviceTheme = null` (default), `GtkDeviceThemeObserver` reads `GtkSettings` (`gtk-interface-color-scheme`, `gtk-application-prefer-dark-theme`, and `gtk-theme-name`), updates `LocalDeviceTheme` live on changes, and reloads the base stylesheet's Light/Dark `@define-color` palette. Headless or minimal window managers without a settings daemon fall back to `DeviceTheme.Light`.

## Running the sample

```bash
export JAVA_HOME=/home/linuxbrew/.linuxbrew/opt/openjdk@21
./gradlew :samples:birch:gtk:runDebugExecutableLinuxX64
```

You can also pass `--css path/to/override.css` or `--devtools` (mounts `DevOverlay()`) to the sample executable.

## Key files & symbols

- `birch-gtk/src/nativeMain/kotlin/dev/babananick/birch/gtk/BirchGtkHost.kt` — `BirchGtk`, `BirchGtk.runWindow`
- `birch-gtk/src/nativeMain/kotlin/dev/babananick/birch/gtk/GtkNodes.kt` — `GtkWidgetFactory`, `GtkContainerHelper`, leaf & scroll peers
- `birch-gtk/src/nativeMain/kotlin/dev/babananick/birch/gtk/GtkCss.kt` — `GtkStyleSheetManager`, `ThemeGtkCssSync`, `buildBaseStylesheet`, `buildSelectionControlRuleCss`
- `birch-gtk/src/nativeMain/kotlin/dev/babananick/birch/gtk/GtkFrameClock.kt` — `GtkFrameClock`
- `birch-gtk/src/nativeMain/kotlin/dev/babananick/birch/gtk/GlibMainDispatcher.kt` — `GlibMainDispatcher`
- `birch-gtk/src/nativeMain/kotlin/dev/babananick/birch/gtk/GtkDeviceTheme.kt` — `GtkDeviceThemeObserver`
- `birch-gtk/src/nativeInterop/cinterop/` — `gtk4.def`, `birch_gtk_bridge.h`, `birch_gtk_bridge_impl.h`
- `birch-layout-flex/src/commonMain/kotlin/dev/babananick/birch/layout/flex/FlexLiteLayout.kt` — `FlexLiteLayoutEngine`
- `samples/birch/gtk/src/nativeMain/kotlin/dev/babananick/birch/example/gtk/Main.kt` — GTK4 sample entry point
