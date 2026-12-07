# DevTools & Performance Overlay

Birch ships lightweight, always-on node mutation counters, composition apply-pass metrics, frame timing stats, and a drop-in `DevOverlay` composable that renders with Birch's own widgets on every platform.

## Adding the overlay to your app

Place `DevOverlay()` anywhere inside your Birch composition (for example, anchored in a `Box` or below your root screen):

```kotlin
import dev.babananick.birch.core.devtools.DevOverlay
import dev.babananick.birch.core.ui.Alignment2D
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.ui.dp
import dev.babananick.birch.core.ui.padding
import dev.babananick.birch.core.widgets.Box

@Composable
fun AppWithDevTools(showOverlay: Boolean) {
    Box(modifier = Modifier.grow(1f)) {
        MainScreen()
        DevOverlay(
            visible = showOverlay,
            modifier = Modifier.align(Alignment2D.BottomEnd).padding(8.dp),
            pollMillis = 250,
        )
    }
}
```

`DevOverlay` polls at 4 Hz (`pollMillis = 250`) by default and displays:

| Metric | Meaning |
|---|---|
| `fps` | Average frames per second over the last 120 recorded frames |
| `frame p50` / `frame p95` | 50th and 95th percentile frame duration in milliseconds |
| `apply/s` | Compose snapshot apply passes per second |
| `prop/s` | Total node property writes per second across the tree |
| `changed/s` | Snapshot state objects modified per second |
| `nodes` | Current number of `BirchNode`s in the composition root subtree |

> **Honest observer effect:** Because `DevOverlay` is built from regular Birch widgets, its own 4 Hz text updates appear in `apply/s` and `prop/s`. The reported counts stay exact.

## Reading metrics programmatically

### Per-node subtree stats

Every `BirchNode` maintains four plain `Int` counters (`propertyUpdates`, `insertions`, `removals`, `childMoves`) with zero heap allocation per write. Aggregate any subtree with `devStats()`:

```kotlin
val root = LocalBirchRoot.current
val stats: BirchNodeStats = root.devStats()
// stats.nodeCount, stats.propertyUpdates, stats.insertions, stats.removals, stats.childMoves
```

Note that `propertyUpdates` counts **equality-guarded property writes** on `BirchNode`s, not Compose compiler recomposition scopes.

### Global composition & frame metrics

- `BirchDevTools.applyPasses` and `BirchDevTools.changedObjects` track snapshot apply passes via an observer installed by `BirchComposition` (and disposed automatically by `BirchRoot.dispose()`). They are plain fields — not snapshot state — so observing apply passes never feeds back into the snapshot system.
- `FrameMonitor.fps()`, `FrameMonitor.frameMsPercentile(p)`, and `FrameMonitor.frameCount()` read from a 120-frame sliding ring buffer.

### Frame timing by platform

| Host | What `FrameMonitor.recordFrame` measures |
|---|---|
| Web (`birch-web`) | Delta between `requestAnimationFrame` callbacks |
| Desktop (`birch-gtk`) | Delta between `GdkFrameClock` tick callbacks (on-demand; pauses when idle) |
| iOS (`birch-ios`) | Delta between `CADisplayLink` ticks |
| Android (`birch-android`) | N/A — hosted inside Compose UI's own frame loop (`fps` reports `0`) |

## Key files & symbols

- `birch-core/src/commonMain/kotlin/dev/babananick/birch/core/devtools/DevOverlay.kt` — `DevOverlay`, `DevOverlayStats`
- `birch-core/src/commonMain/kotlin/dev/babananick/birch/core/devtools/DevTools.kt` — `BirchNodeStats`, `BirchNode.devStats`, `BirchDevTools`, `FrameMonitor`
- `birch-core/src/commonMain/kotlin/dev/babananick/birch/core/WidgetFactory.kt` — `LocalBirchRoot`
