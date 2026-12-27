# Composition Runtime & Node Tree

This deep dive explains the internals of `birch-core`: how `BirchApplier`, `BirchNode`, snapshot-backed `NodeProp<T>`, `FramePulseClock`, and global snapshot notifications work together without Compose UI. For the high-level overview, see [Mental Model](../core/mental-model.md).

## 1. `BirchApplier` & deferred bottom-up tree mutation

`BirchApplier(root: BirchRootNode)` subclasses Compose Runtime's `AbstractApplier<BirchNode>`. When `ReusableComposeNode` runs inside a Birch widget, the runtime diffs the slot table and invokes applier operations:

```mermaid
flowchart LR
    Diff["Compose Runtime slot table diff"] -->|"insertTopDown(index, node)"| NoOpTop["no-op (deferred until children/props populated)"]
    Diff -->|"insertBottomUp(index, node)"| Insert["current.insertChildAt(index, node)"]
    Diff -->|"remove(index, count) during apply"| Detach["current.detachChildrenForComposition(index, count)"]
    Diff -->|"remove(index, count) outside apply"| Remove["current.removeChildrenAt(index, count)"]
    Diff -->|"move(from, to, count)"| Move["current.moveChildren(from, to, count)"]
    Diff -->|"onClear() during apply"| DetachAll["root.detachChildrenForComposition(0, childCount)"]
    Diff -->|"onClear() outside apply"| Clear["root.clearChildren()"]
```

Insertion is deferred to `insertBottomUp`: `insertTopDown` is a no-op so children and properties are populated before
`onInserted`/`onChildInserted` run. During an apply pass (`applyingChanges == true`),
`remove`/`onClear` detach children from the tree without tearing them down so movable content can be reinserted
by `applyLateChanges`; Compose then delivers `onRelease` bottom-up for every node of a permanently deleted subtree.

`BirchApplier` is deliberately `open` so `ApplierTest` can subclass it to inspect the protected `current` cursor; application and renderer code should never subclass it.

## 2. `BirchNode` lifecycle hooks & `NodeProp<T>`

Every `BirchNode` stores:
- `_children: SnapshotStateList<BirchNode>` (exposed as read-only `children: List<BirchNode>`).
- `modifier` (with cached `resolvedModifier` recomputed on change) and `style` directly on `BirchNode`, plus widget-specific properties on subclasses (`BirchStackNode` with shared `effectiveAlignment`, `BirchBoxNode`, `BirchLazyListNode`, `BirchTextNode`, `BirchButtonNode`, `BirchSwitchNode`, `BirchCheckboxNode`, `BirchRadioButtonNode`, `BirchSpacerNode`, `BirchHostNode`).
- Four plain `Int` DevTools counters (`propertyUpdates`, `insertions`, `removals`, `childMoves`).

### How `NodeProp<T>` unifies peer-sync and mirror renderers

Every declared widget property is backed by internal `NodeProp<T>`:

```kotlin
// Conceptual behavior of NodeProp<T>
var value: T
    get() = state.value                   // snapshot read -> auto-subscribes mirror renderers
    set(newValue) {
        if (newValue != state.value) {    // equality guard skips redundant writes
            state.value = newValue
            owner.propertyUpdates++       // DevTools counter
            onUpdate()                    // calls owner.onUpdated() for peer-sync renderers
            owner.parent?.onChildUpdated(owner)
        }
    }
```

Why `onChildUpdated(child)` matters: Birch defers attachment to `insertBottomUp`, so a node joins its parent **after** its initial `update` block has populated properties. Containers whose child placement depends on child modifiers (such as `Box` reading `child.alignOf()` or `child.growWeight()`) still re-sync in `onChildUpdated` whenever a child property changes after insertion, and the applier's `onEndChanges` flush runs pending `onUpdated`/`onChildUpdated` callbacks in batches.

### Lifecycle hook order

1. **Insert (`insertBottomUp`):** `child.parent = this` → propagate attachment → `_children.add(index, child)` → `child.insertions++` → `child.onInserted()` → `parent.onChildInserted(index, child)`.
2. **Composition detach (during apply):** snapshot copy of removed range → bulk `_children.subList(index, index + count).clear()` → clear `parent` → `parent.onChildrenRemoved(index, count)` while child peers are still alive → mark each removed subtree detached (`isAttached = false`, `applier = null`) without incrementing `removals` or calling `onRemoved`. Compose later invokes `onRelease` bottom-up for permanently removed nodes; `onRelease` either unparents via `parent.onChildrenRemoved` if still attached or tears down the already-detached subtree, then `notifySubtreeRemoved()` recursively clears children and fires `onRemoved()` once per node.
3. **Immediate remove (`removeChildrenAt` / `clearChildren`):** snapshot copy → bulk clear → clear `parent` → `parent.onChildrenRemoved(index, count)` → `notifySubtreeRemoved()` bottom-up using allocation-free tail-popping (`removals++` + `onRemoved()` for each node).
4. **Move:** remove slice → re-insert at post-removal `to` → `child.childMoves++` → `parent.onChildrenMoved(from, to, count)`.

## 3. Standalone host plumbing (`BirchComposition`)

Standalone hosts (Web, Desktop, iOS — every host except Android's mirror) start a composition via `BirchComposition(widgetFactory, mainDispatcher, frameClock, content)`:

1. Creates a `CoroutineScope(SupervisorJob() + mainDispatcher + frameClock + CoroutineName("birch-recomposer"))`.
2. Calls `startGlobalSnapshotNotifications(scope)`: installs a `Snapshot.registerGlobalWriteObserver` guarded by an `AtomicBoolean` coalesce flag so snapshot writes made outside composition (click handlers, timers, coroutines) trigger `Snapshot.sendApplyNotifications()` on `scope`.
3. Installs `BirchDevTools.installObserver()` to count apply passes and changed objects.
4. Launches `recomposer.runRecomposeAndApplyChanges()`, attaches `Composition(BirchApplier(root), recomposer)`, and runs initial composition synchronously while providing `LocalWidgetFactory`, `LocalBirchRoot`, and (in the overload) `LocalDeviceTheme`.
5. Returns a `BirchRoot` whose `dispose()` cleans up both `ObserverHandle`s, cancels the `Recomposer` and `CoroutineScope`, and clears children.

## 4. `FramePulseClock`

`FramePulseClock` is the shared `MonotonicFrameClock` base class for Web (`RafFrameClock`), Desktop GTK4 (`GtkFrameClock`), and iOS (`DisplayLinkFrameClock`):
- `withFrameNanos` calls `onWaiterRegistered()` (where demand-driven hosts like Web schedule an rAF), appends a `CompletableDeferred<Long>`, and removes it in `finally` if cancelled.
- The host calls `protected fun pulse(frameNanos: Long)` once per frame with a **monotonic timestamp** (not a per-frame delta — `Animatable`'s `TweenSpec` treats frame times as absolute monotonic timestamps).

## Key files & symbols

- `birch-core/src/commonMain/kotlin/dev/babananick/birch/core/BirchApplier.kt` — `BirchApplier`
- `birch-core/src/commonMain/kotlin/dev/babananick/birch/core/BirchNode.kt` — `BirchNode`, `BirchRootNode`, `BirchContainerNode`
- `birch-core/src/commonMain/kotlin/dev/babananick/birch/core/Nodes.kt` — `NodeProp` (internal), widget node contracts
- `birch-core/src/commonMain/kotlin/dev/babananick/birch/core/BirchComposition.kt` — `BirchComposition`, `BirchRoot`, `FramePulseClock`, `startGlobalSnapshotNotifications`
