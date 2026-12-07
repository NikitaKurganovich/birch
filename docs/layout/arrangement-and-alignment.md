# Arrangement & Alignment

Birch uses two orthogonal concepts for linear stacks (`Column`, `Row`, `ScrollableColumn`) and a 2D anchor for overlays (`Box`). Every container names its alignment parameter `alignment` consistently.

```mermaid
flowchart TD
    subgraph Col["Column (main = vertical, cross = horizontal)"]
        C1["[child 1]"] -->|"gap (arrangement: vertical spacing / packing)"| C2["[child 2]"]
    end
    Axes["Main axis (vertical): arrangement<br/>Cross axis (horizontal): alignment (Start / Center / End / Fill)"]
    Col ~~~ Axes
```

## Main-axis `Arrangement` (`Column`, `Row`, `ScrollableColumn`)

`Arrangement` is a sealed interface controlling how children are placed along the container's main axis:

| Arrangement | Behavior |
|---|---|
| `Arrangement.spacedBy(space)` | Fixed gap `space: Dp` between every pair of children; children pack from start |
| `Arrangement.spacedBy(space, alignment)` | Fixed gap plus an optional cross-axis `Alignment` override for that stack |
| `Arrangement.Start` | Pack children at the start of the main axis (no gap) |
| `Arrangement.Center` | Center children as a group along the main axis |
| `Arrangement.End` | Pack children at the end of the main axis |
| `Arrangement.SpaceBetween` | First child at start, last at end, equal space between pairs |
| `Arrangement.SpaceAround` | Equal space around each child (half-size space at edges) |
| `Arrangement.SpaceEvenly` | Equal space before, between, and after every child |

```kotlin
Row(
    arrangement = Arrangement.spacedBy(12.dp, Alignment.Center),
) {
    Button(onClick = { /* ... */ }) { Text("Cancel") }
    Button(onClick = { /* ... */ }) { Text("Save") }
}
```

When `Arrangement.spacedBy(space, alignment)` supplies a non-null `alignment`, it **overrides** the container's own `alignment` parameter on every renderer.

## Cross-axis `Alignment` (`Column`, `Row`, `ScrollableColumn`)

`Alignment` places children along the axis perpendicular to the stack direction:

- `Alignment.Fill` *(default)* — Stretch children to fill the container's cross-axis width (in `Column`) or height (in `Row`).
- `Alignment.Start` — Pack at leading/top edge.
- `Alignment.Center` — Center along the cross axis.
- `Alignment.End` — Pack at trailing/bottom edge.

> **Why `Alignment.Fill` is the default:** Stretching cross-axis matches CSS Flexbox (`align-items: stretch`) and ensures children fill available width in columns without extra modifiers. Explicitly pass `Alignment.Start`, `Center`, or `End` when you want wrap-content cross-axis sizing.

## 2D `Alignment2D` (`Box`)

`Box` stacks children in 2D space using a 9-point anchor enum:

```mermaid
flowchart TB
    subgraph BoxAnchors["Alignment2D 9-point Box anchors"]
        direction TB
        subgraph RowTop["Top"]
            direction LR
            TS["TopStart"] ~~~ TC["TopCenter"] ~~~ TE["TopEnd"]
        end
        subgraph RowMid["Center"]
            direction LR
            CS["CenterStart"] ~~~ CC["Center"] ~~~ CE["CenterEnd"]
        end
        subgraph RowBot["Bottom"]
            direction LR
            BS["BottomStart"] ~~~ BC["BottomCenter"] ~~~ BE["BottomEnd"]
        end
        RowTop ~~~ RowMid ~~~ RowBot
    end
```

Set a default anchor on `Box(alignment = ...)` and optionally override it per child via `BoxScope.align(...)`:

```kotlin
Box(
    modifier = Modifier.size(200.dp, 120.dp),
    alignment = Alignment2D.Center,
) {
    Text("Main")                                       // anchored at Center
    Text("New", modifier = Modifier.align(Alignment2D.TopEnd)) // anchored at TopEnd
}
```

A child with `Modifier.grow(1f)` inside a `Box` fills both width and height of the `Box` instead of anchoring at its intrinsic size.

## Going deeper

See [Layout Deep Dive](layout-deep-dive.md) for platform approximations (such as `UIStackView` on iOS UIKit) and `Alignment2D.horizontalRank` / `verticalRank`.

## Key files & symbols

- `birch-core/src/commonMain/kotlin/dev/babananick/birch/core/ui/Layout.kt` — `Arrangement`, `Arrangement.SpacedBy`, `Arrangement.spacedBy`, `Alignment`, `Alignment2D`, `horizontalRank`, `verticalRank`
- `birch-core/src/commonMain/kotlin/dev/babananick/birch/core/widgets/BoxScope.kt` — `BoxScope.align`
- `samples/birch/app/src/commonMain/kotlin/dev/babananick/birch/example/samples/LayoutGallery.kt` — `LayoutGallery`
