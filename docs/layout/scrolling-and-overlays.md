# Scrolling & Overlays

`ScrollableColumn` and `Box` solve the two layout problems linear stacks cannot: vertical content taller than the screen, and layered UI where widgets overlap in z-order. For large or dynamic datasets, prefer [`LazyColumn` and `LazyRow`](lazy-lists.md) so off-screen items are virtualized rather than composed eagerly.

## Vertical scrolling with `ScrollableColumn`

`ScrollableColumn` accepts the same parameters as `Column`, but clips overflowing children to its own bounds and scrolls vertically:

```kotlin
Column(
    modifier = Modifier.safeArea().padding(16.dp).grow(1f),
    arrangement = Arrangement.spacedBy(12.dp),
) {
    Text("Items")

    ScrollableColumn(
        modifier = Modifier.grow(1f),
        arrangement = Arrangement.spacedBy(6.dp),
    ) {
        for (i in 0 until 60) {
            Text("Row $i")
        }
    }

    Button(onClick = { /* footer action */ }) { Text("Done") }
}
```

### The golden rule of `ScrollableColumn`

**A `ScrollableColumn` only scrolls if its height is bounded.**

If every ancestor sizes to its intrinsic content height, the `ScrollableColumn` grows as tall as all 60 items combined, max scroll distance becomes `0`, and scrolling appears dead (while pushing siblings below it off-screen).

To bound the viewport properly:
1. Give the `ScrollableColumn` either an explicit `Modifier.height(...)` or `Modifier.grow(1f)`.
2. If you use `Modifier.grow(1f)`, ensure **every ancestor `Column` up to the window root** also fills the viewport (for example with `Modifier.grow(1f)`).

```text
  Window (fixed height)
   └── Root Column (Modifier.grow(1f))           <- bounded to window
        ├── Header Text                          <- intrinsic height
        ├── ScrollableColumn (Modifier.grow(1f)) <- gets remaining height; scrolls!
        └── Footer Button                        <- intrinsic height
```

## Scrollable custom layouts

Any [custom `Layout`](custom-layout.md) can be made scrollable — Compose's `Modifier.verticalScroll` analogue:

```kotlin
Layout(modifier = Modifier.grow(1f).scrollable(), measurePolicy = ...) { /* content */ }
// or
ScrollableLayout(modifier = Modifier.grow(1f), measurePolicy = ...) { /* content */ }
```

`Modifier.scrollable(orientation)` / `ScrollableLayout` wrap the custom content in a scrollable viewport; content is measured with an unbounded main axis; **bound the viewport** (`Modifier.size`, `Modifier.grow`, bounded parent). See [Custom Layout](custom-layout.md). Repo policy note: scrolling is historically a *dedicated widget* (`ScrollableColumn`); `Modifier.scrollable` here is scoped to custom layouts and is renderer-owned. Native scrollables are vertical.

### Platform scroll support

| Backend | Scroll behavior |
|---|---|
| Web (`birch-web`) | Native browser scrolling (`overflow-y: auto`) |
| Android (`birch-android`) | Compose `Modifier.verticalScroll(rememberScrollState())` |
| Desktop (`birch-raylib`) | Scissor-clipped viewport + mouse wheel / trackpad input (page-scroll fallback if cursor is outside the viewport) |
| Desktop (`birch-gtk`) | Native `GtkScrolledWindow` hosting a `BirchGtkContainer` |
| iOS SwiftUI (`birch-swiftui`) | Native `ScrollView` |
| iOS UIKit (`birch-ios`) | **v1 stub for `ScrollableColumn`:** renders all children in a `UIStackView` without scrolling yet (`UIScrollView` is planned; `LazyColumn` / `LazyRow` already use a real `UIScrollView`) |

## Overlays & z-order with `Box`

`Box` places all children in the same coordinate space:
- **Z-order = declaration order.** Later children paint on top of earlier children.
- **Sizing:** An auto-sized `Box` takes the maximum width and maximum height of its children (so wrapping content in a `Box` — like `Crossfade` and `AnimatedVisibility` do — never collapses it to `0×0`).
- **Per-child anchoring:** Use `Modifier.align(Alignment2D.*)` from `BoxScope` to pin individual children to corners or edges.
- **Fill child:** Add `Modifier.grow(1f)` to a child (like a backdrop or scrim) to stretch it across the entire `Box`.

```kotlin
Box(modifier = Modifier.grow(1f)) {
    MainContent(modifier = Modifier.grow(1f))
    DevOverlay(modifier = Modifier.align(Alignment2D.BottomEnd).padding(8.dp))
}
```

## Safe areas (`Modifier.safeArea`)

Place `Modifier.safeArea()` on your root screen container so notches, status bars, and gesture bars never obscure content:

- **Android:** Maps to `WindowInsets.systemBars.union(WindowInsets.displayCutout)` (deliberately excludes IME/keyboard so transient keyboards don't distort root layout). Pair with `enableEdgeToEdge()` in your `ComponentActivity`.
- **Web:** Uses CSS `env(safe-area-inset-*)`. `startBirchWeb` automatically injects `<meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover">` if your HTML page does not declare one.
- **iOS UIKit:** Enables `insetsLayoutMarginsFromSafeArea = true`.
- **iOS SwiftUI:** Handled natively by SwiftUI safe areas.
- **Desktop (raylib & GTK4):** No-op (desktop windows have no system cutouts).

## Key files & symbols

- `birch-core/src/commonMain/kotlin/birch/core/widgets/Widgets.kt` — `ScrollableColumn`, `Box`
- `birch-core/src/commonMain/kotlin/birch/core/ui/Modifier.kt` — `Modifier.safeArea`, `SafeAreaElement`
- `samples/birch/app/src/commonMain/kotlin/birch/example/samples/ScrollDemo.kt` — `ScrollDemo`
- `samples/birch/app/src/commonMain/kotlin/birch/example/samples/DemoSelection.kt` — `DemoSelection`
