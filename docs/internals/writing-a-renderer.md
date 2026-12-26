# Writing a Custom Renderer

Every Birch backend plugs into `birch-core` through one interface (`WidgetFactory`) and a small set of open node contracts. This guide shows the three proven renderer patterns and the checklist every host must satisfy.

## 1. Pick a rendering architecture

| Pattern | Existing examples | How it syncs with `BirchNode` | Best when… |
|---|---|---|---|
| **Peer-sync** | `birch-web`, `birch-gtk`, `birch-ios` (UIKit), `birch-swiftui` | Subclass each node contract, own a native peer (DOM node, `GtkWidget`, `UIView`, bridge model), and sync inside `onInserted` / `onUpdated` / `onChild*` hooks | Target toolkit is retained-mode (DOM, UIKit, GTK, SwiftUI bridge) |
| **Mirror composition** | `birch-android` | Empty node subclasses; read `node.children` and properties directly inside another declarative runtime that observes Compose snapshots | Target toolkit already runs on Compose Runtime |
| **Immediate-mode walk** | *(custom canvas/GPU renderer)* | Minimal node subclasses storing computed `bounds`; walk the tree every frame to lay out, hit-test, and draw | Target toolkit is a canvas / GPU / immediate-mode loop (Java2D, Skia, custom GPU canvas) |

## 2. Implement `WidgetFactory`

A renderer must construct all twelve required node contracts (plus optional `host()`, which throws `UnsupportedOperationException` by default):

```kotlin
internal class MyWidgetFactory : WidgetFactory {
    override fun root(): BirchRootNode = MyRootNode()
    override fun box(): BirchBoxNode = MyBoxNode()
    override fun column(): BirchColumnNode = MyColumnNode()
    override fun row(): BirchRowNode = MyRowNode()
    override fun scrollColumn(): BirchScrollNode = MyScrollNode()
    override fun lazyList(): BirchLazyListNode = MyLazyListNode()
    override fun text(): BirchTextNode = MyTextNode()
    override fun button(): BirchButtonNode = MyButtonNode()
    override fun switch(): BirchSwitchNode = MySwitchNode()
    override fun checkbox(): BirchCheckboxNode = MyCheckboxNode()
    override fun radioButton(): BirchRadioButtonNode = MyRadioButtonNode()
    override fun spacer(): BirchSpacerNode = MySpacerNode()
}
```

**Do not override `var` properties on node contracts** just to observe changes — core's `NodeProp<T>` already backs every property with Compose snapshot state, guards equality, increments `propertyUpdates`, and invokes `onUpdated()` and `parent.onChildUpdated(this)`.

## 3. Wire the host entry point

For any standalone host, call `BirchComposition(...)`:

```kotlin
fun startMyHost(content: @Composable () -> Unit): BirchRoot {
    val factory = MyWidgetFactory()
    val clock = MyFrameClock() // subclass FramePulseClock
    val deviceTheme = observePlatformTheme() // State<DeviceTheme>
    return BirchComposition(
        widgetFactory = factory,
        deviceTheme = deviceTheme,
        mainDispatcher = myMainDispatcher,
        frameClock = clock,
        content = content,
    )
}
```

## 4. Renderer compliance checklist

Before considering a new renderer complete, verify each contract:

- **Lifecycle & disposal:** Always call `root.dispose()` before tearing down the window/view/surface, and stop your frame clock so timers/display links never fire into a dead composition.
- **Monotonic clock timestamps:** Pass **monotonic nanoseconds** (not frame deltas) to `FramePulseClock.pulse(frameNanos)`. Record per-frame durations via `FrameMonitor.recordFrame(durationNanos)` so `DevOverlay` reports accurate FPS/p50/p95.
- **Insertion vs. update ordering:** Birch defers attachment to `insertBottomUp()`, so children are inserted only after their initial properties are populated; `onChildInserted` therefore sees initialized modifiers/styles. Later property changes arrive through `onChildUpdated(child)` during `onEndChanges` batching — re-sync container-level child placement there (critical for `Box` anchors and `grow`).
- **Clear removed properties:** When a `StyleSpec` field becomes `null` or a `Modifier.Element` disappears (e.g., `ScaleElement` removed when scale returns to `1f`), reset the peer back to its default.
- **Style & layout semantics:**
  - `Arrangement.SpacedBy.alignment` overrides the container's `alignment` when non-null.
  - `Column` / `Row` / `ScrollableColumn` default to `Alignment.Fill`.
  - Paint (`StyleSpec.background` / `border`) covers structural padding; `StyleSpec.opacity` multiplies down subtrees; `Modifier.scale` scales around center without altering layout bounds.
  - Never silently override `LocalBirchTheme` — publish OS dark mode via `LocalDeviceTheme` only.
- **Tight public API surface:** Keep node classes and factories `internal`; expose only the host entry point, lifecycle handle, and intentional SPIs.

## Key files & symbols

- `birch-core/src/commonMain/kotlin/dev/babananick/birch/core/WidgetFactory.kt` — `WidgetFactory`, `LocalWidgetFactory`, `LocalBirchRoot`
- `birch-core/src/commonMain/kotlin/dev/babananick/birch/core/Nodes.kt` — Core node contracts (`BirchRootNode` in `BirchNode.kt` plus box/stack/column/row/scroll/text/button/switch/checkbox/radioButton/spacer/host)
- `birch-core/src/commonMain/kotlin/dev/babananick/birch/core/lazy/BirchLazyListNode.kt` — `BirchLazyListNode`
- `birch-core/src/commonMain/kotlin/dev/babananick/birch/core/BirchComposition.kt` — `BirchComposition`, `FramePulseClock`
- `birch-core/src/commonTest/kotlin/dev/babananick/birch/core/TestSupport.kt` — Minimal in-memory `WidgetFactory` used by unit tests
