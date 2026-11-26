# Layout Deep Dive

This page details how Birch's layout semantics translate across all six renderers, including grow/shrink math, intrinsic sizing, `Modifier.scale` hit-testing, and documented platform approximations. Read [Modifiers](modifiers.md) and [Arrangement & Alignment](arrangement-and-alignment.md) first if you want the day-to-day overview.

## 1. Grow & shrink semantics (`Modifier.grow`)

In a `Column` or `Row`, Birch follows **Compose weight semantics**:
1. Non-growing children (`growWeight() <= 0f`) are measured first at their intrinsic or explicit size, plus fixed `SpacedBy` gaps.
2. Whatever main-axis space remains (`(mainAxis - fixedExtent).coerceAtLeast(0f)`) is divided proportionally among growing children by `weight / totalWeight`.
3. A growing child **may shrink below its intrinsic content size** (essential for `ScrollableColumn` viewports). Non-growing children never shrink to fit an overflowing container.

How each renderer implements this:
- **Web (`birch-web`):** Growing nodes get `flex-grow: <weight>; min-width: 0; min-height: 0` (clearing CSS's default `min-size: auto` so flex items can shrink to their allocated share). Non-growing nodes explicitly get `flex-shrink: 0` to match Compose's non-shrinking default.
- **Android (`birch-android`):** Maps directly to `ColumnScope.weight(weight)` / `RowScope.weight(weight)`. Inside `ScrollableColumn`, weights are omitted because a scrolling column has unbounded main-axis height.
- **Desktop (`birch-raylib`):** Delegates to `birch-core`'s shared `FlexLiteLayoutEngine`, computing grow weights before arrangement free-space distribution. Inside `layoutScroll`, children lay out at unbounded height (no grow distribution or free-space arrangement).
- **Desktop (`birch-gtk`):** Shares the exact same `FlexLiteLayoutEngine` (`birch-core`) with `birch-raylib`, querying GTK4 leaf sizes via `gtk_widget_measure`.
- **iOS UIKit (`birch-ios`):** Approximates `grow > 0` by lowering `contentHuggingPriority` to `1f` on both axes (does not currently support proportional multi-weight ratios like `1f` vs `2f`).
- **iOS SwiftUI (`birch-swiftui`):** Uses `.frame(maxWidth/maxHeight: .infinity).layoutPriority(1)`.

## 2. `Box` overlay implementation

Every renderer must satisfy three invariants for `Box`:
1. Children overlap in declaration order (last on top).
2. Auto-sized `Box` takes the max width and max height of its children (never collapses to `0×0`).
3. Per-child `BoxScope.align(Alignment2D)` overrides `Box.alignment`; `Modifier.grow(1f)` fills both axes.

How each renderer achieves this:
- **Web:** Uses a **single-cell CSS Grid** (`display: grid; grid-template-columns: minmax(0, 1fr); grid-template-rows: minmax(0, 1fr)`) with every child placed at `grid-area: 1 / 1` and anchored via `justify-self` / `align-self` (`stretch` for grow children). This avoids the old absolute-positioning collapse bug and prevents CSS `transform: translate(-50%, -50%)` from colliding with `Modifier.scale`.
- **Android:** Maps 1:1 to `foundation.layout.Box(contentAlignment)` with `BoxScope.align` and `fillMaxSize()` for grow children.
- **Desktop (raylib):** `FlexLiteLayoutEngine`'s `layoutOverlay` measures each child's `outerSize`, computes `(x, y)` from `Alignment2D.horizontalRank` and `verticalRank` (`0` = start, `1` = center, `2` = end), and stretches grow children to `inner.width × inner.height`.
- **Desktop (GTK4):** Mounts children inside a custom `BirchGtkContainer` positioned with the exact same `FlexLiteLayoutEngine` `layoutOverlay` bounds.
- **iOS UIKit:** Plain `UIView` with Auto Layout edge/center `NSLayoutConstraint`s rebuilt on sync; z-order enforced via `bringSubviewToFront`.
- **iOS SwiftUI:** `ZStack(alignment:)` (note: per-child `BoxScope.align` is a scaffold limitation and not yet wired).

## 3. `Modifier.scale` vs. layout, paint, and hit-testing

`Modifier.scale(scaleX, scaleY)` is strictly a **visual transform around the node's layout center**:
- Layout bounds and sibling positions do not change.
- Paint (background, border, children) scales together as one visual layer.
- On **Web**, `DomPeer` writes the standalone CSS `scale` property (`scale: sx sy`) rather than `transform`, avoiding interference with any transform rules.
- On **Android**, `visualLayer()` places `Modifier.graphicsLayer { scaleX = ...; scaleY = ...; alpha = ... }` **outermost** in the modifier chain — before `paintModifier()` — so backgrounds and borders scale and fade alongside child content.
- On **Desktop (raylib)**, `drawNode` pushes an OpenGL/rlgl matrix (`rlPushMatrix` → translate to center → `rlScalef` → translate back → draw → `rlPopMatrix`). Input hit-testing (`dispatchClick` and `dispatchScroll`) runs `untransform(...)` at every tree level, inverting both scroll offsets (`y + scrollY`) and center-pivot scale so taps hit where buttons visually appear. *Known v1 limitation:* raylib's `BeginScissorMode` operates in screen space, so a scaled `ScrollableColumn` clips to its unscaled bounds.
- On **Desktop (GTK4)**, `BirchGtkContainer` allocates children using a center-pivoted `GskTransform` inside `gtk_widget_allocate`.
- On **iOS UIKit**, `applyScale` builds a center-pivoted `CGAffineTransform` (`T(c) · S · T(-c)`).

## 4. Documented renderer nuances & approximations

| Area | Nuance |
|---|---|
| **Android `Row` + `Alignment.Fill`** | When a `Row` has `Alignment.Fill`, no explicit height, no grow weight, and at least one child without explicit height, `RowMirror` adds `Modifier.height(IntrinsicSize.Min)` so `fillMaxHeight()` children don't expand the `Row` to fill the screen. |
| **iOS UIKit `Arrangement`** | `UIStackView` has no native `SpaceAround` or `SpaceEvenly`; both degrade to `UIStackViewDistributionEqualSpacing`. `Start`/`End`/`Center` packing on an unstretched stack is a no-op (`.fill` + spacing 0). |
| **Web `safeArea` + `padding`** | Both `PaddingElement` and `SafeAreaElement` write the CSS `padding` property in `DomPeer.applyModifier`; whichever element appears last wins on the same node. Put `safeArea()` on an outer container if you also need custom `padding`. |
| **Multiple `SizeElement`s** | On all renderers, chaining `.width(w).height(h)` merges into one width/height; later elements win per axis. |

## Key files & symbols

- `birch-core/src/commonMain/kotlin/birch/core/BirchNode.kt` — `BirchNode.alignOf`, `BirchNode.growWeight`
- `birch-core/src/commonMain/kotlin/birch/core/layout/FlexLiteLayout.kt` — `FlexLiteLayoutEngine` (`layoutLinear`, `layoutScroll`, `layoutOverlay`)
- `birch-web/src/commonMain/kotlin/birch/web/DomRenderer.kt` — `DomPeer.applyModifier`, `DomPeer.applyStackPlacement`, `DomBoxNode`
- `birch-android/src/main/kotlin/birch/android/BirchView.kt` — `ColumnMirror`, `RowMirror`, `BoxMirror`, `ScrollColumnMirror`
- `birch-android/src/main/kotlin/birch/android/Mapping.kt` — `visualLayer`, `toAndroidxModifier`
- `birch-raylib/src/nativeMain/kotlin/birch/raylib/BirchRaylibHost.kt` — `untransform`, `dispatchClick`, `dispatchScroll`
- `birch-gtk/src/nativeMain/kotlin/birch/gtk/GtkNodes.kt` — `GtkHostContext`, `BirchGtkContainer` layout & transform allocation
- `birch-ios/src/iosMain/kotlin/birch/ios/Renderer.kt` — `applyArrangement`, `applyStackAlignment`, `UIKitBoxNode`, `applyScale`
