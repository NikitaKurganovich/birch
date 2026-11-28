# Desktop Renderer (`birch-raylib`)

`birch-raylib` is a standalone Kotlin/Native desktop host built directly on **raylib** (`linuxX64`, `macosArm64`, `macosX64`, `mingwX64`). It keeps no native widget peers — instead, every frame it ticks Compose, hit-tests mouse input, runs a flex-lite layout pass, and draws the retained `BirchNode` tree immediately.

## Entry point

```kotlin
import birch.core.style.DeviceTheme
import birch.raylib.BirchRaylib

fun main() {
    BirchRaylib.runWindow(
        title = "Birch Desktop",
        width = 480,
        height = 640,
        fps = 60,
        deviceTheme = DeviceTheme.Light,
        nodePainter = null, // optional custom NodePainter SPI
    ) {
        MyApp()
    }
}
```

### Per-frame loop (all on the window thread)

```text
  1. clock.tick(nowNanos)            -> resumes Compose Recomposer & animations inline (Dispatchers.Unconfined)
  2. handleInput(rootNode)           -> mouse wheel scroll + left-click hit-testing
  3. runLayout(rootNode, w, h)       -> delegates to FlexLiteLayoutEngine (birch-core) for Frame assignment
  4. BeginDrawing / drawNode / End   -> rlgl scale matrices, scissor scroll clips, DrawRectangleRounded, DrawTextEx
  5. FrameMonitor.recordFrame(...)   -> records inter-frame wall-clock elapsed time (nowNanos - lastFrameNanos) for DevTools
```

Before calling `InitWindow`, `runWindow` enables `FLAG_VSYNC_HINT | FLAG_MSAA_4X_HINT | FLAG_WINDOW_HIGHDPI` for tear-free, crisp rendering. On window close (or exception), `finally` disposes `BirchRoot`, unloads GPU fonts (`BirchFonts.discard()`), and calls `CloseWindow()`.

## Custom painting with `NodePainter` (Paint SPI)

Pass a `NodePainter` to `BirchRaylib.runWindow` to skin specific nodes directly with raylib draw calls while keeping Birch's layout and child subtrees intact:

```kotlin
import birch.raylib.Frame
import birch.raylib.NodePainter
import birch.core.BirchButtonNode

val customPainter = NodePainter { node, bounds: Frame, spec ->
    if (node is BirchButtonNode) {
        // Draw custom button chrome using raylib APIs...
        true // skips Birch's default background/border for this node; children still draw
    } else {
        false // fall back to default Birch paint
    }
}
```

Returning `true` skips only the node's own default background/border/text paint; container children are still laid out and painted afterwards.

## Bundled fonts & licensing

`birch-raylib` embeds **Noto Sans Regular** and **Noto Sans SemiBold** TTFs (~431 KB each) into generated Kotlin (`BirchFontsData.kt`) at build time via `BirchRaylibPlugin`'s `generateFonts` task, and loads them at startup via `LoadFontFromMemory` (base size `64`, bilinear texture filtering):
- `FontWeight >= FontWeight.SemiBold` renders the SemiBold cut; lighter weights (including `Medium`) render Regular.
- Any load failure falls back gracefully to `GetFontDefault()`.
- **License notice:** Noto Sans is licensed under the **SIL Open Font License 1.1** (`birch-raylib/fonts/LICENSE-OFL.txt`). Keep this license file with any redistribution of the library or binaries embedding the fonts.

## Built-in selection controls (`Switch`, `Checkbox`, `RadioButton`)

Because raylib is an immediate-mode graphics library with no native toolkit widgets, `birch-raylib` lays out `Switch` (`44×24`), `Checkbox` (`20×20`), and `RadioButton` (`20×20`) via `FlexLiteLayoutEngine`, draws them directly with raylib primitives (`DrawRectangleRounded`, `DrawRectangleRoundedLinesEx`, `DrawCircleV`, `DrawRing`, `DrawLineEx`) using `RaylibDefaults` colors (or `style.foreground` / `style.borderColor` overrides), and dispatches clicks through `dispatchClick`. Custom `NodePainter` callbacks intercept these controls as well (`true` skips default drawing).

## Theme fallbacks & input notes

- **No OS dark-mode signal in v1:** Pass `deviceTheme = DeviceTheme.Dark` explicitly to `runWindow(...)`. `RaylibDefaults` mirrors `BirchPresetThemes` for unstyled windows, buttons, and text.
- **Scrolling:** `ScrollableColumn` clips with `BeginScissorMode` and scrolls via mouse wheel/trackpad (`48px` per wheel step). `LazyColumn` and `LazyRow` virtualize visible + overscan items via `LazyViewportWindow` and clip with `BeginScissorMode`. If the cursor rests outside the scroll viewport (e.g. over padding), wheel input falls back to the first scrollable container in the tree.
- **Scale + scroll hit-testing:** `dispatchClick` and `dispatchScroll` invert scroll offsets and center-pivot `Modifier.scale` transforms per tree level so clicks match visual bounds. *Known v1 limit:* scissor clipping is screen-space, so a scaled `ScrollableColumn` clips to its unscaled frame.

## Key files & symbols

- `birch-raylib/src/nativeMain/kotlin/birch/raylib/BirchRaylibHost.kt` — `BirchRaylib`, `BirchRaylib.runWindow`
- `birch-raylib/src/nativeMain/kotlin/birch/raylib/NodePainter.kt` — `NodePainter`, `RaylibDefaults`
- `birch-raylib/src/nativeMain/kotlin/birch/raylib/RaylibNodes.kt` — `Frame`
- `birch-raylib/src/nativeMain/kotlin/birch/raylib/BirchFonts.kt` — `BirchFonts` (internal)
- `birch-raylib/fonts/LICENSE-OFL.txt` — Bundled font license
