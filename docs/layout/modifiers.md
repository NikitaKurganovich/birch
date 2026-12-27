# Modifiers

`Modifier` describes a widget's **structure** — padding, size, flexible growth, safe-area insets, overlay anchoring, and visual scaling. It never sets colors, borders, or backgrounds (those belong in [StyleSpec](../styling/modifier-vs-style.md)).

## Chaining modifiers

`Modifier` and `Modifier.Element` are open (unsealed) interfaces so third-party modules can define custom modifier elements. The companion object (`Modifier.None`) is the empty modifier. Chain calls with dot notation, just like Jetpack Compose:

```kotlin
Column(
    modifier = Modifier
        .safeArea()
        .padding(horizontal = 16.dp, vertical = 12.dp)
        .grow(1f),
) { /* ... */ }
```

Internally, `Modifier.then(...)` builds a persistent `CombinedModifier` tree (replacing the old internal list copy). Prefer zero-allocation traversal via `modifier.forEachElement { ... }`, `modifier.findLast<E>()`, and `modifier.isEmpty` (and renderers read the cached `BirchNode.resolvedModifier`) instead of allocating a list with `modifier.elements()`.

## Resolution rules

`ResolvedModifier` applies one canonical, non-throwing resolution contract across all renderers:
- **Additive padding:** logical `padding(start, top, end, bottom)` and physical `absolutePadding(left, top, right, bottom)` accumulate additively across chained calls.
- **Last-wins scalars/flags:** `size` / `width` / `height` (per axis), `grow`, `align`, `scale`, and `scrollable` use last-wins semantics. Chaining `.scale(2f).scale(1f)` resets the effective scale back to `(1f, 1f)`, while `Modifier.scale(1f).isEmpty` remains `true`.
- **Union safe area:** `safeArea(...)` combines requested edges with logical `||`.
- **Input sanitization:** negative and non-finite (`NaN`, `Infinity`) values are sanitized without throwing, and additive sums saturate safely at `Float.MAX_VALUE`.

## Built-in modifiers

| Modifier | Element | What it does |
|---|---|---|
| `padding(all)` | `PaddingElement` | Uniform logical inset on all four sides |
| `padding(horizontal, vertical)` | `PaddingElement` | Symmetric horizontal/vertical logical insets (defaults `Dp.Zero`) |
| `padding(start, top, end, bottom)` | `PaddingElement` | Explicit per-side logical insets (defaults `Dp.Zero`; mirrors in RTL) |
| `absolutePadding(left, top, right, bottom)` | `AbsolutePaddingElement` | Physical non-RTL-mirrored per-side insets (defaults `Dp.Zero`) |
| `size(width, height)` | `SizeElement` | Explicit width and height |
| `width(width)` | `SizeElement` | Explicit width (`height = Dp.Unspecified`) |
| `height(height)` | `SizeElement` | Explicit height (`width = Dp.Unspecified`) |
| `scrollable(orientation = Vertical)` | `ScrollableElement` | On `Layout`, wrap custom content in a scrollable viewport (Compose `verticalScroll` analogue); renderer-owned scrolling; see [Custom Layout](custom-layout.md). |
| `grow(weight = 1f)` | `GrowElement` | Share remaining main-axis space in `Column`/`Row`, or fill both axes in `Box`; weights `<= 0f` are ignored |
| `safeArea()` | `SafeAreaElement` | Inset content away from status bars, notches, and navigation bars on all sides |
| `safeArea(top, bottom, start, end)` | `SafeAreaElement` | Opt into specific safe-area sides |
| `scale(scaleX, scaleY = scaleX)` | `ScaleElement` | Visual-only center-pivot scale; layout bounds stay unchanged. Values `<= 0f` or non-finite are sanitized; `.scale(2f).scale(1f)` resets scale while `Modifier.scale(1f).isEmpty` stays `true` |
| `BoxScope.align(alignment)` | `AlignElement` | Per-child anchor inside a `Box`, overriding the `Box`'s default `alignment` |

## Common pitfalls to keep in mind

- **`scale` does not reserve layout space.** A scaled widget paints larger or smaller around its layout center without moving siblings, so it can overlap neighbors. Wrap it in a sized `Box` if you want surrounding widgets to move out of the way (see `AnimationDemo` in [Transitions & Visibility](../animation/transitions.md)).
- **`safeArea` vs. `padding` on Web and UIKit.** On Android, `safeArea()` and `padding(...)` compose additively. On Web and UIKit v1, both map onto CSS `padding` / `layoutMargins`, so prefer putting `safeArea()` on an outer wrapper if you also need custom padding, or check [Layout Deep Dive](layout-deep-dive.md) for details.
- **No `Modifier.background` or `Modifier.border`.** Paint always goes in the `style = style { ... }` parameter.

## Going deeper

For exact grow/shrink weight math, intrinsic sizing, and per-renderer quirks, see [Layout Deep Dive](layout-deep-dive.md).

## Key files & symbols

- `birch-core/src/commonMain/kotlin/dev/babananick/birch/core/ui/Modifier.kt` — `Modifier`, `Modifier.Element`, `CombinedModifier`, `Modifier.forEachElement`, `Modifier.findLast`, `Modifier.isEmpty`, `Modifier.elements`, `PaddingElement`, `AbsolutePaddingElement`, `SizeElement`, `GrowElement`, `AlignElement`, `SafeAreaElement`, `ScaleElement`, `padding`, `absolutePadding`, `size`, `width`, `height`, `grow`, `safeArea`, `scale`
- `birch-core/src/commonMain/kotlin/dev/babananick/birch/core/ui/ResolvedModifier.kt` — `ResolvedModifier`, canonical additive/last-wins/union resolution & sanitization
- `birch-core/src/commonMain/kotlin/dev/babananick/birch/core/widgets/BoxScope.kt` — `BoxScope.align`
