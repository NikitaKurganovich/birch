# Custom Layout

Birch ships `Column`, `Row`, `Box`, `FlowRow`/`FlowColumn`, `ScrollableColumn`, and virtualized `LazyColumn`/`LazyRow`. When none fit, **`Layout`** gives you Compose-`MeasurePolicy`-style control: compose any children, measure them, report your own size, and place every child exactly where you want.

```kotlin
@Composable
fun MyGrid() {
    Layout(
        modifier = Modifier.size(300.dp, 160.dp),
        measurePolicy = LayoutPolicy { measurables, constraints ->
            val placeables = measurables.map { it.measure(constraints) }
            layout(width = 300f, height = 160f) {
                placeables.forEachIndexed { i, p ->
                    p.place(x = (i % 3) * 100f, y = (i / 3) * 50f)
                }
            }
        },
    ) {
        // any composables; they become `measurables`
        repeat(9) { Text("$it") }
    }
}
```

## API shape

`Layout(modifier, measurePolicy, content)` emits a `BirchLayoutNode`. `measurePolicy` is a `LayoutPolicy` fun-interface:

```kotlin
fun interface LayoutPolicy {
    fun measure(measurables: List<BirchMeasurable>, constraints: LayoutConstraints): BirchLayoutResult
}
```

- **`BirchMeasurable`** — one child. `node: BirchNode?`, `intrinsicSize`, `intrinsicWidth/Height`, and `measure(constraints = LayoutConstraints.Unbounded): BirchPlaceable`.
- **`LayoutConstraints`** — `minWidth/maxWidth/minHeight/maxHeight` (`Float.POSITIVE_INFINITY` = unbounded); `hasBoundedWidth/Height`, `constrainWidth`, `constrainHeight`, `copy`, `LayoutConstraints.Unbounded`, `.atMost`, `.fixed`.
- **`BirchPlaceable`** — `width`, `height`; `place(x, y)`, `place(x, y, width, height)`.
- **`BirchLayoutResult`** / `layout(width, height) { ... }` — report own size; place measured placeables inside the placement block (`BirchPlacementScope`, with `width`/`height` = reported size).

## How it measures (Birch vs Compose)

Birch renderers measure **intrinsic size first, then place**. A policy:

1. reads each child's `intrinsicSize` (or calls `measure(constraints)`, which clamps intrinsic size into `constraints`),
2. reports its own `width`/`height` (clamped by explicit `Modifier.size`/`width`/`height`; `Modifier.padding` adds outside; `Modifier.grow` lets a parent stack grow it; a parent's `Alignment.Fill` can stretch it),
3. places each child at `(x, y)` relative to the content origin (inside own padding); `place(x, y, width, height)` overrides size on Birch renderers.

A policy runs **more than once per frame** (intrinsic sizing + placement) and whenever children/constraints change — **keep it pure**. Units are renderer logical units (dp on Compose hosts, px on DOM/desktop).

`LayoutPolicy.Default` = `Box`-like overlay-at-top-start, own size = largest child.

## Scrolling a custom layout

Two equivalent ways:

```kotlin
// 1. Modifier.scrollable (Compose-style)
Layout(
    modifier = Modifier.size(300.dp, 200.dp).scrollable(),
    measurePolicy = ...,
) { /* tall content */ }

// 2. ScrollableLayout sugar
ScrollableLayout(
    modifier = Modifier.grow(1f),
    measurePolicy = ...,
    orientation = Orientation.Vertical,   // vertical is what native scrollables support
) { /* tall content */ }
```

`Modifier.scrollable(orientation)` adds a `ScrollableElement`. On `Layout`, core wraps the custom content in a **scrollable viewport**; content is measured with an unbounded main axis; **give the view a bounded size** (`Modifier.size`, `Modifier.grow`, or a bounded parent) for scrolling to engage. Scrolling mechanics are renderer-owned; on Compose renderers it maps to `verticalScroll`; on BirchNode renderers it wraps in a `BirchScrollNode`. See [Scrolling & Overlays](scrolling-and-overlays.md). Currently `Orientation.Vertical` is what native scrollables implement; `Orientation.Horizontal` requires renderer support.

`LayoutSize` remains in `dev.babananick.birch.core.layout` as part of the shared custom-layout contract. The desktop solver `dev.babananick.birch.layout.flex.FlexLiteLayoutEngine` lives in `:birch-layout-flex`.

## Renderer support

| Renderer | Custom measure + place | Scrollable custom view |
|---|---|---|
| `birch-compose` `BirchRenderMode.ComposeDirect` (incl. Android `BirchView`, iOS, Web-CMP, Desktop) | ✅ maps to Compose `Layout` | ✅ `verticalScroll` |
| `birch-gtk` (Linux) | ✅ shared `FlexLiteLayoutEngine` | ✅ `BirchScrollNode` + `GtkScrolledWindow` |
| `birch-web` (DOM, js + wasmJs) | ✅ measure DOM children + absolute placement | ✅ CSS `overflow` on wrapping scroll node |
| `birch-layout-flex` test renderer | ✅ | ✅ (scroll content reported; renderer does clipping) |
| `birch-ios` native UIKit / `birch-swiftui` | ❌ `UnsupportedOperationException` | ❌ |

Renderers **never silently invent placements**: unsupported renderers throw `UnsupportedOperationException`.

### Honest semantic differences

- **Unit space** differs per renderer (dp vs px); use fractions / available width, not hardcoded pixels.
- `BirchPlaceable.place(x, y, width, height)` size override is honored by `FlexLiteLayoutEngine` + web; on Compose-`Layout` rendering a `Placeable`'s measured size is fixed once measured (measure with explicit constraints instead).
- `BirchMeasurable.node` is `null` on Compose direct rendering (no `BirchNode` tree).
- On web, explicit `Modifier.size`/`width`/`height` are preferred sizes, capped where parent bounds are known; auto size is clamped to known parent bounds (including siblings/gaps on bounded single-line stack axes). The clamped policy size is published as the element's flex base, so CSS `flex-grow`/`flex-shrink` still allocate `Modifier.grow` children; unbounded axes and scroll content keep the policy size. Child explicit sizes are preserved.
