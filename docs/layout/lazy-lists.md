# Lazy Lists (`LazyColumn` & `LazyRow`)

`LazyColumn` and `LazyRow` render arbitrarily large scrollable lists while composing and mounting only the items inside the visible viewport (plus an `overscan` buffer on each side). For short, static lists where mounting everything upfront is desirable, keep using [`ScrollableColumn`](scrolling-and-overlays.md).

## Basic usage

```kotlin
val state = rememberLazyListState()
val scope = rememberCoroutineScope()

LazyColumn(
    modifier = Modifier.grow(1f),
    state = state,
    arrangement = Arrangement.spacedBy(8.dp),
    alignment = Alignment.Fill,
    overscan = 2,
    estimatedItemSize = 48.dp,
) {
    item(key = "header", contentType = "header") {
        Text("Directory", textStyle = TextStyle(fontSize = 18.dp, fontWeight = FontWeight.SemiBold))
    }

    items(
        items = contacts,
        key = { it.id },
        contentType = { "contact" },
    ) { contact ->
        ContactRow(contact)
    }
}
```

Use `LazyRow` with the same DSL parameters for horizontal carousels or tag strips:

```kotlin
LazyRow(
    modifier = Modifier.height(44.dp),
    arrangement = Arrangement.spacedBy(8.dp),
    alignment = Alignment.Center,
) {
    items(100, key = { "tag-$it" }, contentType = { "chip" }) { index ->
        Button(onClick = { /* select */ }) {
            Text("Tag $index")
        }
    }
}
```

## Keys, `contentType`, and Slot Lifecycle

- **Stable `key`:** Supply a unique key per item when items can be inserted, removed, or reordered. Birch uses `key` to preserve item identity across recompositions and throws if two items in the active window share a key.
- **`contentType` pooling:** When an item scrolls out of the active window (`visible + overscan`), its subcomposition is deactivated (running `DisposableEffect.onDispose`, cancelling `LaunchedEffect`, and dropping local `remember` state) and placed into a bounded per-`contentType` reuse pool (default up to 8 slots per type). Incoming items of the same `contentType` reuse the underlying `BirchNode` tree and native peers via Compose's `ReusableComposition.setContentWithReuse`.
- **Hoist persistent state:** Just like Jetpack Compose's `LazyColumn`, state that must survive scrolling off-screen (such as expanded rows or selection) should be hoisted above `LazyColumn` and keyed by item ID.

## Programmatic Scrolling (`LazyListState`)

`rememberLazyListState(initialFirstVisibleItemIndex, initialFirstVisibleItemScrollOffset)` exposes reactive state and imperative scroll controls:

- `firstVisibleItemIndex`, `firstVisibleItemScrollOffset`
- `layoutInfo` (`visibleItemsInfo`, `viewportStartOffset`, `viewportEndOffset`, `totalItemsCount`, `viewportSize`, `orientation`)
- `canScrollForward`, `canScrollBackward`, `isScrollInProgress`
- `suspend fun scrollToItem(index: Int, scrollOffset: Float = 0f)` (and `Dp` overload) in `:birch-core`
- `suspend fun LazyListState.animateScrollToItem(index: Int, scrollOffset: Float = 0f, spec: AnimationSpec<Float> = tween())` (and `Dp` overload) in `:birch-animation`

```kotlin
Button(onClick = { scope.launch { state.animateScrollToItem(250, spec = tween(450)) } }) {
    Text("Jump to #250")
}
```

## Cross-Renderer Architecture

Birch uses a hybrid virtualization model centered in `birch-core`:

1. **`LazyIntervalContent` + `LazySlotManager` (`birch-core`):** Stores `item`/`items`/`itemsIndexed` declarations in an interval tree with `O(log K)` lookup and manages per-item `ReusableComposition` slots.
2. **Native-pull backends (`birch-android`, `birch-swiftui`):** Jetpack Compose `LazyColumn`/`LazyRow` and SwiftUI `LazyVStack`/`LazyHStack` drive native fling physics and prefetching while pulling slots from `LazySlotManager`.
3. **Viewport-driven backends (`birch-web`, `birch-gtk`, `birch-ios` UIKit):** Share `LazyViewportWindow`, which uses a dual Fenwick-tree `ItemExtentStore` (`O(log N)` prefix offsets + dynamic running-average estimates for unmeasured items) and automatic scroll anchoring when measured item sizes change above the viewport. On GTK4 (`birch-gtk`), `GtkLazyListNode` backs this with a native `GtkScrolledWindow`, `BirchGtkContainer` virtual canvas, adjustment `"value-changed"` listeners, and recycled `GtkLazySlotNode` peers.

## Key files & symbols

- `birch-core/src/commonMain/kotlin/dev/babananick/birch/core/lazy/LazyList.kt` — `LazyColumn`, `LazyRow`
- `birch-core/src/commonMain/kotlin/dev/babananick/birch/core/lazy/LazyListScope.kt` — `LazyListScope`, `LazyItemScope`, `LazyItemProvider`
- `birch-core/src/commonMain/kotlin/dev/babananick/birch/core/lazy/LazyListState.kt` — `LazyListState`, `rememberLazyListState`, `LazyListLayoutInfo`
- `birch-core/src/commonMain/kotlin/dev/babananick/birch/core/lazy/LazyViewportWindow.kt` — `LazyViewportWindow`, `ItemExtentStore`
- `birch-core/src/commonMain/kotlin/dev/babananick/birch/core/lazy/LazySlotManager.kt` — `LazySlotManager`, `BirchLazySlotNode`, `LazyItemSlot`
- `birch-core/src/commonMain/kotlin/dev/babananick/birch/core/lazy/BirchLazyListNode.kt` — `BirchLazyListNode`
- `birch-animation/src/commonMain/kotlin/dev/babananick/birch/animation/LazyListScrollAnimation.kt` — `animateScrollToItem`
- `samples/birch/app/src/commonMain/kotlin/dev/babananick/birch/example/samples/LazyDemo.kt` — `LazyDemo`
