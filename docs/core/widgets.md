# Built-in Widgets

`birch-core` ships nine built-in composables — four eager containers (`Box`, `Column`, `Row`, `ScrollableColumn`), two virtualized lazy lists (`LazyColumn`, `LazyRow`), two content/interactive widgets (`Text`, `Button`), and one layout spacer (`Spacer`). Every widget resolves its paint from `inline style > theme DefaultStyleKeys > renderer fallback`.

## Quick reference

| Composable | Node contract | Default `StyleKey` | Role |
|---|---|---|---|
| `Box` | `BirchBoxNode` | `DefaultStyleKeys.Surface` | Overlay stack; later children paint on top |
| `Column` | `BirchColumnNode` | `DefaultStyleKeys.Surface` | Vertical stack |
| `Row` | `BirchRowNode` | `DefaultStyleKeys.Surface` | Horizontal stack |
| `ScrollableColumn` | `BirchScrollNode` | `DefaultStyleKeys.Surface` | Vertically scrolling stack |
| `LazyColumn` / `LazyRow` | `BirchLazyListNode` | `DefaultStyleKeys.Surface` | Virtualized lazy scrolling lists |
| `Text` | `BirchTextNode` | `DefaultStyleKeys.Text` | Styled text display |
| `Button` | `BirchButtonNode` | `DefaultStyleKeys.Button` | Clickable container with enabled state |
| `Spacer` | `BirchSpacerNode` | *(none)* | Empty space sized by `Modifier` |

## Containers

### `Column` and `Row`

Linear stacks along the vertical (`Column`) or horizontal (`Row`) main axis.

```kotlin
Column(
    modifier: Modifier = Modifier,
    arrangement: Arrangement = Arrangement.spacedBy(Dp.Zero),
    alignment: Alignment = Alignment.Fill,
    style: StyleSpec? = null,
    content: @Composable () -> Unit,
)

Row(
    modifier: Modifier = Modifier,
    arrangement: Arrangement = Arrangement.spacedBy(Dp.Zero),
    alignment: Alignment = Alignment.Fill,
    style: StyleSpec? = null,
    content: @Composable () -> Unit,
)
```

Notice that `alignment` defaults to `Alignment.Fill`, stretching children along the cross axis unless you pick `Start`, `Center`, or `End`. See [Arrangement & Alignment](../layout/arrangement-and-alignment.md).

### `ScrollableColumn`

Shares the exact parameter shape of `Column`, but scrolls vertically when its children outgrow its bounds:

```kotlin
ScrollableColumn(
    modifier = Modifier.grow(1f),
    arrangement = Arrangement.spacedBy(8.dp),
    alignment = Alignment.Fill,
    style = null,
) {
    repeat(50) { i -> Text("Row $i") }
}
```

A `ScrollableColumn` needs a bounded height (such as `Modifier.grow(1f)` inside a bounded parent or `Modifier.height(...)`) for scrolling to engage. See [Scrolling & Overlays](../layout/scrolling-and-overlays.md), or use [`LazyColumn` / `LazyRow`](../layout/lazy-lists.md) for large dynamic datasets.

### `Box`

Stacks children on top of one another in declaration order (last child on top). Its content lambda has a `BoxScope` receiver providing `Modifier.align(Alignment2D)` for per-child anchoring:

```kotlin
Box(
    modifier = Modifier.size(160.dp, 100.dp),
    alignment = Alignment2D.Center,
) {
    Text("Centered")
    Text("Badge", modifier = Modifier.align(Alignment2D.TopEnd))
}
```

## Leaf & interactive widgets

### `Text`

```kotlin
Text(
    text = "Hello Birch",
    modifier = Modifier,
    textStyle = TextStyle(fontSize = 18.dp, fontWeight = FontWeight.SemiBold),
    style = null,
)
```

Text color precedence: `style.foreground` > `textStyle.color` > inherited/renderer default.

### `Button`

```kotlin
Button(
    onClick = { /* handle tap */ },
    modifier = Modifier,
    enabled = true,
    style = null,
) {
    Text("Submit")
}
```

> **iOS UIKit note:** The UIKit backend (`BirchKit.start`) joins `Text` children into `UIButton`'s title and ignores non-text children. Web, Android, raylib, GTK4, and the SwiftUI backend render arbitrary button content.

### `Spacer`

```kotlin
Spacer(modifier = Modifier.height(16.dp))
Spacer(modifier = Modifier.grow(1f)) // pushes following siblings to the far edge
```

`Spacer` has no intrinsic size of its own — give it explicit dimensions or `Modifier.grow(...)`.

## Key files & symbols

- `birch-core/src/commonMain/kotlin/birch/core/widgets/Widgets.kt` — `Box`, `Column`, `ScrollableColumn`, `Row`, `Text`, `Button`, `Spacer`
- `birch-core/src/commonMain/kotlin/birch/core/lazy/LazyList.kt` — `LazyColumn`, `LazyRow`
- `birch-core/src/commonMain/kotlin/birch/core/widgets/BoxScope.kt` — `BoxScope`, `BoxScope.align`
- `birch-core/src/commonMain/kotlin/birch/core/Nodes.kt` — `BirchBoxNode`, `BirchStackNode`, `BirchColumnNode`, `BirchRowNode`, `BirchScrollNode`, `BirchTextNode`, `BirchButtonNode`, `BirchSpacerNode`
- `birch-core/src/commonMain/kotlin/birch/core/lazy/BirchLazyListNode.kt` — `BirchLazyListNode`
