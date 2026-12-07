# Modifiers

`Modifier` describes a widget's **structure** — padding, size, flexible growth, safe-area insets, overlay anchoring, and visual scaling. It never sets colors, borders, or backgrounds (those belong in [StyleSpec](../styling/modifier-vs-style.md)).

## Chaining modifiers

`Modifier` is an interface whose companion object (`Modifier.None`) is the empty modifier. Chain calls with dot notation, just like Jetpack Compose:

```kotlin
Column(
    modifier = Modifier
        .safeArea()
        .padding(horizontal = 16.dp, vertical = 12.dp)
        .grow(1f),
) { /* ... */ }
```

Internally, `Modifier.then(...)` builds an ordered list of immutable `Modifier.Element` data classes inspected by each renderer via `modifier.elements()`.

## Built-in modifiers

| Modifier | Element | What it does |
|---|---|---|
| `padding(all)` | `PaddingElement` | Uniform inset on all four sides |
| `padding(horizontal, vertical)` | `PaddingElement` | Symmetric horizontal/vertical insets (defaults `Dp.Zero`) |
| `padding(left, top, right, bottom)` | `PaddingElement` | Explicit per-side insets |
| `size(width, height)` | `SizeElement` | Explicit width and height |
| `width(width)` | `SizeElement` | Explicit width (`height = Dp.Unspecified`) |
| `height(height)` | `SizeElement` | Explicit height (`width = Dp.Unspecified`) |
| `scrollable(orientation = Vertical)` | `ScrollableElement` | On `Layout`, wrap custom content in a scrollable viewport (Compose `verticalScroll` analogue); renderer-owned scrolling; see [Custom Layout](custom-layout.md). |
| `grow(weight = 1f)` | `GrowElement` | Share remaining main-axis space in `Column`/`Row`, or fill both axes in `Box`; weights `<= 0f` are ignored |
| `safeArea()` | `SafeAreaElement` | Inset content away from status bars, notches, and navigation bars on all sides |
| `safeArea(top, bottom, start, end)` | `SafeAreaElement` | Opt into specific safe-area sides |
| `scale(scaleX, scaleY = scaleX)` | `ScaleElement` | Visual-only center-pivot scale; layout bounds stay unchanged. Values `<= 0f` or `(1f, 1f)` emit no element |
| `BoxScope.align(alignment)` | `AlignElement` | Per-child anchor inside a `Box`, overriding the `Box`'s default `alignment` |

## Common pitfalls to keep in mind

- **`scale` does not reserve layout space.** A scaled widget paints larger or smaller around its layout center without moving siblings, so it can overlap neighbors. Wrap it in a sized `Box` if you want surrounding widgets to move out of the way (see `AnimationDemo` in [Transitions & Visibility](../animation/transitions.md)).
- **`safeArea` vs. `padding` on Web and UIKit.** On Android, `safeArea()` and `padding(...)` compose additively. On Web and UIKit v1, both map onto CSS `padding` / `layoutMargins`, so prefer putting `safeArea()` on an outer wrapper if you also need custom padding, or check [Layout Deep Dive](layout-deep-dive.md) for details.
- **No `Modifier.background` or `Modifier.border`.** Paint always goes in the `style = style { ... }` parameter.

## Going deeper

For exact grow/shrink weight math, intrinsic sizing, and per-renderer quirks, see [Layout Deep Dive](layout-deep-dive.md).

## Key files & symbols

- `birch-core/src/commonMain/kotlin/dev/babananick/birch/core/ui/Modifier.kt` — `Modifier`, `Modifier.Element`, `Modifier.elements`, `PaddingElement`, `SizeElement`, `GrowElement`, `AlignElement`, `SafeAreaElement`, `ScaleElement`, `padding`, `size`, `width`, `height`, `grow`, `safeArea`, `scale`
- `birch-core/src/commonMain/kotlin/dev/babananick/birch/core/widgets/BoxScope.kt` — `BoxScope.align`
