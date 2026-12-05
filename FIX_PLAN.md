# Birch Core Remediation Plan

Self-contained execution plan derived from the static core architecture audit of `main` (`e97c11d5`, including PR #39 custom `Layout`). Each batch is independently executable in a fresh coding session on its own branch from `main`.

## Shared Verification Commands

- **JVM & Compose:** `./gradlew :birch-core:jvmTest :birch-test:jvmTest :birch-interop:jvmTest :birch-animation:jvmTest :birch-compose:jvmTest --console=plain`
- **Linux Native (GTK4 + Raylib):** `BIRCH_REQUIRE_GTK_DISPLAY=1 GSK_RENDERER=cairo xvfb-run -a -s "-screen 0 1280x800x24" ./gradlew :birch-core:linuxX64Test :birch-interop:linuxX64Test :birch-animation:linuxX64Test :birch-gtk:linuxX64Test :birch-raylib:linuxX64Test --console=plain`
- **Web (JS + WasmJS):** `./gradlew :birch-core:jsBrowserTest :birch-core:wasmJsBrowserTest :birch-interop:jsBrowserTest :birch-interop:wasmJsBrowserTest :birch-animation:jsBrowserTest :birch-animation:wasmJsBrowserTest :birch-web:jsBrowserTest :birch-web:wasmJsBrowserTest --console=plain`
- **Apple / iOS (macOS host only — Linux silently skips iOS compile tasks):** `./gradlew :birch-ios:iosSimulatorArm64Test --console=plain` and `swift build` / `swift test` in `birch-swiftui/`.

---

## Batch 1 — Core Runtime, Applier & Renderer Correctness

Target: eliminate runtime/applier invariant bugs, snapshot feedback loops, memory leaks, UB/races, and broken platform renderers (including PR #39 custom `Layout` bugs) before feature work resumes.

### 1.1 Switch `BirchApplier` to `insertBottomUp` + `onEndChanges()` Batched Sync
- **Files / Symbols:**
  - `birch-core/src/commonMain/kotlin/birch/core/BirchApplier.kt` (`insertTopDown`, `insertBottomUp`, `onEndChanges`)
  - `birch-core/src/commonMain/kotlin/birch/core/BirchNode.kt` (`insertChildAt`, `onUpdated`, `onChildUpdated`)
  - `birch-core/src/commonMain/kotlin/birch/core/Nodes.kt` (`NodeProp.value`)
  - `birch-ios/src/iosMain/kotlin/birch/ios/Renderer.kt` (`UIKitBoxNode.onChildUpdated`, `UIKitBoxNode.layoutChildren`)
- **Flaw:** Attaching nodes in `insertTopDown` before Compose runs the `update` block causes every initial `set(...)` call to fire `onUpdated()` and `parent.onChildUpdated(owner)` on an already-attached native peer (e.g., 4+ separate native syncs and full `NSLayoutConstraint` teardowns in `UIKitBoxNode` per mounted `Text`, plus synchronous `DomLayoutNode.relayout()` storms).
- **Fix direction:** Move tree attachment to `insertBottomUp` (keeping `insertTopDown` empty) so properties and children are populated before a node attaches to its parent; track dirty nodes/parents during an apply pass and flush `onUpdated()` / `onChildUpdated()` at most once per node inside `BirchApplier.onEndChanges()`.
- **Verification:** Run JVM, Web, Linux Native, and iOS test suites; add a unit assertion in `ApplierInvariantsAndLifecycleTest` confirming mounting a `Box { Text("hi", modifier = Modifier.padding(4.dp), style = ...) }` fires `onUpdated()` <= 1 time and `Box.onChildUpdated` <= 1 time (intentionally reverting to `insertTopDown` + immediate `onUpdate()` must fail the counter check).

### 1.2 Drop Legacy `SnapshotStateList` and `NodeProp` (`MutableState`) from `BirchNode`
- **Files / Symbols:**
  - `birch-core/src/commonMain/kotlin/birch/core/BirchNode.kt` (`_children`, `modifierProp`, `styleProp`)
  - `birch-core/src/commonMain/kotlin/birch/core/Nodes.kt` (`NodeProp`, including `BirchLayoutNode.policyProp`)
  - `birch-core/src/commonMain/kotlin/birch/core/BirchComposition.kt` (`startGlobalSnapshotNotifications`, `BirchRoot.dispose`, `BirchComposition`)
  - `birch-core/src/commonMain/kotlin/birch/core/BirchRuntime.kt` (`MountImpl.dispose`)
- **Flaw:** `BirchNode._children` (`SnapshotStateList`) and `NodeProp` (`mutableStateOf`) are leftovers from the deleted Android mirror renderer; writing them inside `BirchApplier` dirties `GlobalSnapshot` on every apply pass, triggering extra `Snapshot.sendApplyNotifications()` coroutines and retaining disposed trees in `GlobalSnapshot.modified` unless manually flushed.
- **Fix direction:** Replace `_children` with `ArrayList<BirchNode>` and `NodeProp` with plain equality-guarded Kotlin fields (maintaining `propertyUpdates++` and dirty-flush notification); verify no renderer reads `BirchNode` properties inside snapshot-observed composition and remove the manual teardown `Snapshot.sendApplyNotifications()` workaround once confirmed unnecessary.
- **Verification:** Run `:birch-core:jvmTest`, `:birch-core:linuxX64Test` (`NativeMemoryLeakTest`), and `:birch-gtk:linuxX64Test`; assert that applying a single state change causes exactly 1 `Recomposer` / `BirchDevTools` apply notification rather than a secondary post-apply notification, and that disposed `BirchNode`s collect in 1 GC pass without an explicit `Snapshot.sendApplyNotifications()` call.

### 1.3 Enforce `BirchNode` Tree Mutation Invariants
- **Files / Symbols:**
  - `birch-core/src/commonMain/kotlin/birch/core/BirchNode.kt` (`insertChildAt`, `removeChildrenAt`, `moveChildren`, `clearChildren`, `notifySubtreeRemoved`)
- **Flaw:** `insertChildAt` never checks `child.parent == null` (silently corrupting the prior parent on double-insert); `moveChildren` misses no-op `from < to && to - count == from` and invalid overlapping `to in (from + 1) until (from + count)`; `removeChildrenAt` disposes and empties removed children's subtrees *before* removing them from `_children` and calling `onChildrenRemoved(index, count)`, and intermediate removed containers never receive `onChildrenRemoved`.
- **Fix direction:** Add `require(child.parent == null)` in `insertChildAt`; validate `moveChildren` bounds (`from`, `to`, `count`), reject overlapping moves, and early-return when `dest == from` before mutating or incrementing `childMoves`; document and enforce a single consistent removal ordering (detach range / notify container hook with valid pre-disposal or explicit detached list, then bottom-up `onRemoved()`).
- **Verification:** Run `:birch-core:jvmTest` and `:birch-test:jvmTest` with new invariant tests in `ApplierTest` covering double-insert, no-op forward move (`from=0, to=2, count=2`), overlapping move (`from=0, to=1, count=2`), and nested removal hook order.

### 1.4 Implement `ComposeNodeLifecycleCallback` (`onDeactivate`/`onReuse`/`onRelease`) & Fix `BirchLazyListNode` Disposal
- **Files / Symbols:**
  - `birch-core/src/commonMain/kotlin/birch/core/BirchNode.kt` (`onReuse`, `onDeactivate`, `onRelease`)
  - `birch-core/src/commonMain/kotlin/birch/core/lazy/BirchLazyListNode.kt` (`onDeactivate`, `onRelease`, `onRemoved`, `state`)
  - `birch-web/src/commonMain/kotlin/birch/web/DomRenderer.kt` (`DomDialogNode`, `DomBottomSheetNode`, `DomPopupNode`, `DomImageNode`, `DomLayoutNode`)
  - `birch-gtk/src/nativeMain/kotlin/birch/gtk/GtkNodes.kt` (`GtkWidgetNode` subclasses, `GtkImageNode`, `GtkLayoutNode`)
  - `birch-raylib/src/nativeMain/kotlin/birch/raylib/RaylibNodes.kt` (`RaylibImageNode`, `RaylibLayoutNode`, `RaylibSceneNode` subclasses)
  - `birch-ios/src/iosMain/kotlin/birch/ios/Renderer.kt` (`UIKitPeer` subclasses, `UIKitImageNode`)
  - `birch-ios/src/iosMain/kotlin/birch/ios/swiftui/SwiftUIKitRenderer.kt` (`SwiftUIImagePeer`, `SwiftUIPeerOwner` subclasses)
- **Flaw:** All widgets emit `ReusableComposeNode`, yet almost no native peer implements `onDeactivate`/`onReuse`/`onRelease`—so pooled `LazyColumn` slots keep DOM overlay document listeners, layout observers, and in-flight image network coroutines alive, and `onRelease` without `onRemoved` leaks native handles; `BirchLazyListNode` never unbinds `state` in `onDeactivate()`, never nulls `state = null` in `onRelease()`/`onRemoved()`, and double-calls `onStateUnbound` when both run.
- **Fix direction:** Cancel/suspend active coroutines, global listeners, resize observers, and overlay presentations in `onDeactivate()`, re-arm them cleanly in `onReuse()`, and delegate `onRelease()` idempotently to peer disposal (matching `onRemoved()`); in `BirchLazyListNode`, unbind `state` on deactivate (rebind on reuse) and null `state = null` atomically on release/removal so `onStateUnbound` runs at most once.
- **Verification:** Add a `LazyColumn` pool deactivate -> reuse -> evict test in `birch-core`, `birch-web`, `birch-gtk`, `birch-raylib`, and `birch-ios` containing `Image`, overlays, `Layout`, and nested `LazyColumn`; verify zero live coroutines/listeners after deactivation and exact `unbindCount == 1` + GC collection after eviction.

### 1.5 Remove Composition-Phase State Mutations & `LazyList` `versionRef` Invalidation Storm
- **Files / Symbols:**
  - `birch-core/src/commonMain/kotlin/birch/core/lazy/LazyList.kt` (`LazyList`, `versionRef`)
  - `birch-core/src/commonMain/kotlin/birch/core/lazy/LazySlotManager.kt` (`bindWindow`, `acquireSlot`, `prefetchRange`)
  - `birch-swiftui/Sources/BirchSwiftUI.swift` (`BirchLazySlotHostView`, `.onChange(of: listModel.lazyVersion)`, `acquire()`)
  - `birch-compose/src/iosMain/kotlin/birch/compose/IosInterop.kt` (`BirchNativeView`)
  - `birch-compose/src/webMain/kotlin/birch/compose/WebInterop.kt` (`BirchNativeView`)
  - `birch-core/src/commonMain/kotlin/birch/core/widgets/Widgets.kt` (`componentStyle`)
- **Flaw:** `LazyList` mutates `++versionRef[0]` during composition, forcing `LazySlotManager` to call `composition.setContent(...)` on every active slot on every parent recomposition and causing `BirchSwiftUI.swift` to `release()` then `acquire()` every visible item (wiping `remember` state). `BirchNativeView` writes `MutableState` (`contentState`, `themeOverrideState`, `deviceThemeState`) during composition, and `componentStyle` triggers `LocalBirchThemeSync.current?.invoke(theme)` on every widget call during composition.
- **Fix direction:** Drive `LazyList` slot updates from a remembered provider/state holder committed in `SideEffect` (only bumping version or recomposing active slots when `content`/provider inputs actually change), and update `BirchLazySlotHostView` to re-bind in place without calling `release()` on version bumps; move `LinkedBirchComposition` state writes and `LocalBirchThemeSync` side effects out of composition into `SideEffect` (deduplicated per theme root).
- **Verification:** Add a test in `LazyCompositionTest` where an unrelated parent `mutableStateOf` recomposes and assert `recompositionCount` of visible lazy item composables stays `0` and `remember` state survives (intentionally restoring `++versionRef[0]` must fail the test); verify in SwiftUI that parent recomposition preserves `@State` / Kotlin `remember` inside visible lazy rows.

### 1.6 Fix `LinkedBirchComposition` Root Leak & `BirchDevTools` Observer Race
- **Files / Symbols:**
  - `birch-compose/src/commonMain/kotlin/birch/compose/LinkedBirchComposition.kt` (`rootNode`, `onAbandoned`, `dispose`)
  - `birch-core/src/commonMain/kotlin/birch/core/devtools/DevTools.kt` (`BirchDevTools.installObserver`)
- **Flaw:** `LinkedBirchComposition` eagerly allocates `rootNode = factory.root()` in its constructor, never invokes `rootNode.onRemoved()` in `dispose()`, and returns early in `dispose()` when `composition == null` (leaking the native root peer on `onAbandoned()`). `BirchDevTools.installObserver()` races between decrementing `activeObservers` and replacing `globalHandle`, potentially detaching the observer while `activeObservers == 1`.
- **Fix direction:** Lazily initialize or unconditionally dispose `rootNode` (`rootNode.clearChildren()` + `rootNode.onRemoved()`) in `LinkedBirchComposition.dispose()`/`onAbandoned()` even if `ensureStarted()` never ran; guard `BirchDevTools` `activeObservers` and `globalHandle` mutations under one synchronized lock / atomic state transition.
- **Verification:** Add a unit test invoking `LinkedBirchComposition(...).onAbandoned()` directly and asserting `rootNode.onRemoved()` fired once; add a concurrent install/dispose stress test in `DevToolsTest` verifying `globalHandle` remains active whenever `activeObservers > 0`.

### 1.7 Fix `OverlayState` & `Overlays` Frame Churn, Stale Closures & Waiter Leaks
- **Files / Symbols:**
  - `birch-core/src/commonMain/kotlin/birch/core/widgets/Overlays.kt` (declarative `visible` overloads at L227, L305, L453, L529, L675, L757)
  - `birch-core/src/commonMain/kotlin/birch/core/widgets/OverlayState.kt` (`showAndAwait`, `dismissAndAwait`, `OverlayTransitionDriver`)
- **Flaw:** Declarative overlay overloads wrap `{ onDismissRequest() }` in a fresh lambda per recomposition, mutating `NodeProp` and firing `onUpdated()` on every animation frame; `OverlayTransitionDriver` captures a stale `onVisibilityChanged` lambda in `LaunchedEffect`; `showAndAwait`/`dismissAndAwait` hang forever without a mounted driver and leak cancelled `CompletableDeferred` entries in `waiters`.
- **Fix direction:** Pass `onDismissRequest` directly (or via `rememberUpdatedState`); wrap `onVisibilityChanged` in `rememberUpdatedState` inside `OverlayTransitionDriver`; wrap `deferred.await()` in `try { ... } finally { waiters.removeAll { it.second === deferred } }` and track `driverAttached: Boolean` on `OverlayState` (either failing fast or settling immediately when unmounted, per contract).
- **Verification:** Add tests in `OverlayStateTest` and `OverlayCompositionTest` asserting: (a) animating `progress` 0 -> 1 does not trigger `onDismissRequest` prop updates; (b) updating `onVisibilityChanged` mid-transition invokes the latest lambda; (c) cancelling a coroutine suspended in `showAndAwait()` removes its deferred from `waiters`.

### 1.8 Fix Broken iOS UIKit & SwiftUI Renderers
- **Files / Symbols:**
  - `birch-ios/src/iosMain/kotlin/birch/ios/Renderer.kt` (`UIKitScrollNode.sync` L552, `UIKitScrollNode.syncContentSize` L557–562, `UIKitLazyListNode.createSlotNode` L675–679, `UIKitLazyListNode.bindAndLayout`)
  - `birch-swiftui/Sources/BirchSwiftUI.swift` (`BirchNodeModel.refresh` L122–165, `BirchLazyListView` L499 vs L515, `BirchSwiftUIBridge` L824/L856–910, `BirchImageView.resolvedImage` L920–929)
  - `birch-ios/src/iosMain/kotlin/birch/ios/swiftui/SwiftUIBridge.kt` & `SwiftUIKitRenderer.kt` (`SwiftUILazyListPeer.createSlotNode`, `onSlotDisposed`)
- **Flaw:** Five production bugs on Apple targets (hidden because Linux hosts silently skip `:birch-ios:compileKotlinIosSimulatorArm64`): (1) `UIKitScrollNode.sync()` passes `scrollView: UIScrollView` to `stackSync(UIStackView)` (hard compile error on macOS) and `syncContentSize()` reads `stack.intrinsicContentSize` (`-1` on `UIStackView`); (2) `UIKitLazyListNode` re-enters `bindAndLayout()` from `onSlotContentChanged()` during `bindWindow()` with no re-entrancy guard; (3) `BirchNodeModel.refresh(from:)` never copies any image fields (`imagePath`, `imageDataBase64`, `imageURL`, `contentScaleIndex`, `imageDescription`) and `BirchImageView` decodes Base64/files inside `body`; (4) `BirchLazyListView` calls `proxy.scrollTo(model.scrollToTargetIndex)` (`Int`) against `.id(item.key)` (`String`); (5) `BirchSwiftUIBridge.models` leaks every lazy slot because `SwiftUIBridge` has no `didDispose(node)` hook.
- **Fix direction:** Pass `stack` to `stackSync(stack)` and size `scrollView.contentSize` via `systemLayoutSizeFittingSize` / AutoLayout content-layout-guide constraints; add an `isSyncingSlots` re-entrancy guard to `UIKitLazyListNode`; copy all image properties in `BirchNodeModel.refresh(from:)` and cache decoded `UIImage` on change (not in `body`); pass the resolved item `key` (`String`) to `proxy.scrollTo`; add `didDispose(node: SwiftUINode)` to `SwiftUIBridge` and invoke it on `onSlotDisposed` / `disposePeer()`.
- **Verification:** On macOS, compile and run `:birch-ios:iosSimulatorArm64Test` + `swift test` in `birch-swiftui/` covering `UIKitScrollNode`, `UIKitLazyListNode` with non-zero bounds + `layoutSubviews()`, `BirchSwiftUIBridge` image refresh, `scrollTo` key lookup, and `models.count == 0` after lazy slot disposal.

### 1.9 Fix Raylib Image Thread-Safety, `Image` Reload-on-Any-Update, Raylib Loop & Main-Thread Decode
- **Files / Symbols:**
  - `birch-raylib/src/nativeMain/kotlin/birch/raylib/RaylibNodes.kt` (`RaylibImageNode.scope`, `applySource`, `loadTextureFromBytes`)
  - `birch-raylib/src/nativeMain/kotlin/birch/raylib/BirchRaylibHost.kt` (`styleOf` L461–475, main loop layout pass)
  - `birch-raylib/src/nativeMain/kotlin/birch/raylib/RaylibFrameDispatcher.kt` (`drain`)
  - `birch-web/src/commonMain/kotlin/birch/web/DomRenderer.kt` (`DomImageNode.applySource`)
  - `birch-gtk/src/nativeMain/kotlin/birch/gtk/GtkNodes.kt` (`GtkImageNode.applySource`)
  - `birch-ios/src/iosMain/kotlin/birch/ios/Renderer.kt` (`UIKitImageNode.applySource`)
  - `birch-ios/src/iosMain/kotlin/birch/ios/swiftui/SwiftUIKitRenderer.kt` (`SwiftUIImagePeer.applySource`)
  - `birch-compose/src/commonMain/kotlin/birch/compose/ComposeDirectRenderer.kt` (`Image` `produceState` block)
- **Flaw:** `RaylibImageNode` uploads OpenGL textures from `Dispatchers.Default` and races non-atomic fields with `drawNode`; `BirchRaylibHost.styleOf` omits `BirchImageNode`, `BirchOverlayNode`, and `BirchLayoutNode` (silently dropping their `StyleSpec`); `RaylibFrameDispatcher.drain()` livelocks on self-re-enqueuing tasks; Raylib re-runs full layout unconditionally every frame; all 5 native `Image` peers re-fetch/re-decode on *any* `onUpdated()` (even opacity/scale/modifier edits); `ComposeDirectRenderer` reads files and decodes images on the main thread.
- **Fix direction:** Fetch/decode image bytes off-thread in `RaylibImageNode`, enqueue GPU texture upload onto the Raylib render thread via `RaylibFrameDispatcher` (guarding generation on render thread); read `node.style` directly from `BirchNode` in `BirchRaylibHost` (delete the brittle `styleOf` `when` dispatch); bound `RaylibFrameDispatcher.drain()` to a snapshot of current queue size; gate Raylib layout on a tree/prop/viewport dirty flag; track `lastAppliedSource`/`lastAppliedEngine` in every native `Image` peer so non-source updates skip `applySource()`; dispatch `ComposeDirectRenderer` file read/decode onto `Dispatchers.Default` (or `Dispatchers.IO` where available).
- **Verification:** Run `:birch-raylib:linuxX64Test`, `:birch-gtk:linuxX64Test`, `:birch-web:jsBrowserTest`, `:birch-compose:jvmTest`; add tests proving (a) self-re-enqueuing task in `RaylibFrameDispatcher.drain()` yields after one wave instead of hanging, (b) `BirchLayoutNode`/`BirchImageNode`/`BirchOverlayNode` styles are rendered on Raylib, and (c) updating `Modifier.scale`/`StyleSpec.opacity` on a mounted `Image` triggers `0` extra `ImageNetworkEngine.fetch` calls.

### 1.10 Fix Swallowed `CancellationException`s, Web/iOS Interop Leaks, & Missing Platform Overlays
- **Files / Symbols:**
  - `birch-compose/src/commonMain/kotlin/birch/compose/ComposeDirectRenderer.kt` (L570, L577, L579, L714)
  - `birch-web/src/commonMain/kotlin/birch/web/DomRenderer.kt` (L635)
  - `birch-gtk/src/nativeMain/kotlin/birch/gtk/GtkNodes.kt` (L1598, `GtkDialogNode`, `GtkBottomSheetNode`, `GtkPopupNode` L2120–2168)
  - `birch-raylib/src/nativeMain/kotlin/birch/raylib/RaylibNodes.kt` (L385), `BirchRaylibHost.kt` (`handleInputForRoot`, `drawOverlays`)
  - `birch-ios/src/iosMain/kotlin/birch/ios/Renderer.kt` (L1183, `UIKitWidgetFactory`), `SwiftUIKitRenderer.kt` (L434, `SwiftUIKitWidgetFactory`)
  - `birch-compose/src/webMain/kotlin/birch/compose/WebInterop.kt` (`ComposeWebHostDelegate.unmount`, `BirchNativeView.slots`)
  - `birch-compose/src/iosMain/kotlin/birch/compose/IosInterop.kt` (`BirchNativeView.slots`)
- **Flaw:** Broad `catch (_: Throwable)` / `runCatching` inside coroutines swallows `CancellationException` across 6 files; `ComposeWebHostDelegate.unmount` drops DOM elements without disposing `ComposeViewport`'s `Recomposer`/listeners; `BirchNativeView` on iOS/Web ignores `slots`; overlays throw `UnsupportedOperationException` on UIKit/SwiftUI, measure 0×0 on GTK4, and drop clicks/Escape/modal-scrim-blocking/visual-transforms on Raylib.
- **Fix direction:** Explicitly `catch (ce: CancellationException) { throw ce }` before any `Throwable` fallback; dispose/close the `ComposeViewport` composition on `ComposeWebHostDelegate.unmount` and wire `slots` in `BirchNativeView` (or remove unused parameter if unsupported); implement real overlay presentation & input/scrim/dismiss routing on GTK4 (`GtkPopover`/overlay window or allocated root overlay layer), Raylib (hit-test overlays top-down before root, block clicks behind modal scrim, route Escape), and UIKit/SwiftUI (`UIViewController`/root overlay container + `SwiftUI` ZStack/sheet/alert overlay layer).
- **Verification:** Run all CI suites + add overlay contract tests (modal click-through blocking, Escape/backdrop dismiss, non-zero rendered bounds) to `RendererContractTest` and verify cancellation propagates in `ImageNetworkEngine` abort tests.

### 1.11 Fix Critical Bugs in PR #39 Custom `Layout` & `ScrollableLayout`
- **Files / Symbols:**
  - `birch-core/src/commonMain/kotlin/birch/core/layout/CustomLayout.kt` (`LayoutConstraints` L16–59, `BirchMeasurable` L68–92)
  - `birch-core/src/commonMain/kotlin/birch/core/widgets/Widgets.kt` (`Layout` L115–142, `ScrollableLayout` L173–186)
  - `birch-core/src/commonMain/kotlin/birch/core/layout/FlexLiteLayout.kt` (`measureCustomIntrinsic` L558–569, `layoutCustom` L572–605, `layoutScroll` L754–788)
  - `birch-compose/src/commonMain/kotlin/birch/compose/BirchCustomLayout.kt` (`BirchCustomLayout` L39–55, `toComposeMeasurePolicy` L57–99, `LayoutConstraints.toCompose` L114–119)
  - `birch-web/src/commonMain/kotlin/birch/web/DomRenderer.kt` (`DomLayoutNode` L477–604)
- **Flaw:** Five severe defects landed in PR #39:
  1. **`LayoutConstraints` & Compose conversion crashes:** `LayoutConstraints` does not enforce `0 <= min <= max` despite its KDoc, so `min > max` or `NaN` crashes `constrainWidth`/`constrainHeight` (`coerceIn` empty range); `LayoutConstraints.toCompose()` crashes on `NaN`/`Infinity`/`min > max` or huge finite floats exceeding Compose `Constraints` bit-packed max.
  2. **`BirchCustomLayout` unit & skippability bugs:** Passes un-remembered `toComposeMeasurePolicy(measurePolicy)` every recomposition; runs policies in Compose **physical pixels** instead of logical `dp` (contradicting `CustomLayout.kt:7` and scaling wrong on HiDPI Android); hardcodes `BirchMeasurable.intrinsicSize = LayoutSize(0f, 0f)` (breaking public `intrinsicWidth`/`intrinsicHeight`); crashes Compose if a policy calls `measure()` twice on a child.
  3. **`DomLayoutNode` broken layout & O(N²) reflow storm:** Fires synchronous `relayout()` on every `onInserted`/`onChildInserted`/`onChildUpdated` (240+ forced DOM reflows on 60-item demo mount); reads `el.clientWidth`/`el.clientHeight` when `0` on initial mount without subtracting padding and without a `ResizeObserver`; passes `maxHeight = 0f` instead of `Infinity` inside `ScrollableLayout`; strips non-`SizeElement` width/height CSS, mismeasures scaled children via `getBoundingClientRect()`, and leaves unplaced children visible in static flow.
  4. **`FlexLiteLayout` `ScrollableLayout` & unplaced-child bugs:** `layoutScroll` measures `BirchLayoutNode` via `measureCustomIntrinsic` with `maxWidth = Infinity` -> width-dependent policies like the demo's own `gridColumns` compute `availableWidth = 0f` and lock wrong/0 height into `scrollContentHeights`; `layoutCustom` never zeroes `bounds` for unplaced children (leaving ghost hit targets/renders on Raylib).
  5. **`Widgets.kt` `Layout` composition bugs:** Branching `if (scrollable != null)` at two call sites destroys child `remember` state when `Modifier.scrollable()` toggles dynamically, splits `padding`/`scale` onto `BirchScrollNode` while putting `style` on the inner `BirchLayoutNode`, silently emits vertical `scrollColumn()` for `Orientation.Horizontal`, and `BirchMeasurable` is falsely annotated `@Immutable` while holding mutable `BirchNode?`.
- **Fix direction:**
  1. Normalize/validate `min/max` in `LayoutConstraints` (`init` or factory clamping `0 <= min <= max`, safe `NaN` handling) and clamp `LayoutConstraints.toCompose()` safely within Compose `Constraints` finite bounds (`max <= Constraints.Infinity - 1` / valid bit-packed range).
  2. In `BirchCustomLayout`, `remember(measurePolicy, density)` the `MeasurePolicy`, convert `Constraints` <-> `LayoutConstraints` through `LocalDensity.current` so `LayoutPolicy` is always in logical `dp` across every backend, populate intrinsic sizes lazily (`minIntrinsicWidth`/`Height` or remove eager `intrinsicSize` from `BirchMeasurable`), and memoize per-child `Placeable` or document/enforce single-measure uniformly across all engines.
  3. In `DomLayoutNode`, batch `relayout()` to a microtask/rAF (and attach a `ResizeObserver` cleaned up in `onDeactivate`/`onRemoved`), subtract CSS padding from `clientWidth`/`clientHeight`, pass `Infinity` on unbounded axes (especially inside `DomScrollNode`), measure via `offsetWidth`/`offsetHeight` without clobbering child styles, and set `display: none` (or `visibility: hidden`) on unplaced children.
  4. In `FlexLiteLayoutEngine`, pass bounded cross-axis width (`inner.width`) into `BirchLayoutNode` measurement inside `layoutScroll` (with `maxHeight = Infinity`), and explicitly assign `LayoutRect.Zero` to every unplaced child in `layoutCustom`.
  5. In `Widgets.kt`, keep consistent `Modifier`/`StyleSpec` ownership on scrollable `Layout`, avoid losing state on toggle (or separate `ScrollableLayout` cleanly from dynamic `Modifier.scrollable`), fail fast or implement `Orientation.Horizontal`, and remove the misleading `@Immutable` annotation on `BirchMeasurable` (and `node: BirchNode?` in 2.5).
- **Verification:** Run JVM, Web (real browser!), Linux Native tests; verify (a) `ScrollableLayout` with `gridColumns(3, 8f)` reports non-zero scrolled content height matching `300dp` width in `FlexLiteLayoutEngine` AND DOM, (b) `BirchCustomLayout` under `Density(3f)` hands `100f` (not `300f`) to `LayoutPolicy` for a `100.dp` container and survives `NaN`/`Float.MAX_VALUE`/`min > max` constraints, and (c) unplaced children in `Layout` have `LayoutRect.Zero` in `FlexLiteLayoutEngine` and are hidden in DOM.

---

## Batch 2 — API, Extensibility & Missing Base Contracts

Target: unlock open modifiers, hardened `Layout`/`Canvas`/input/semantics primitives, unified layout parity, and remove architectural performance cliffs.

### 2.1 Unseal `Modifier.Element` & Replace O(k²) `ModifierList` with `CombinedModifier`
- **Files / Symbols:**
  - `birch-core/src/commonMain/kotlin/birch/core/ui/Modifier.kt` (`Modifier`, `Modifier.Element`, `ModifierList`, `then`, `elements`, `withoutScrollableElements`)
  - `birch-core/src/commonMain/kotlin/birch/core/BirchNode.kt` (`alignOf`, `growWeight`)
  - `birch-core/src/commonMain/kotlin/birch/core/layout/FlexLiteLayout.kt` (`toLayoutSpec`, `scaleElement`)
- **Flaw:** `Modifier.Element` is `sealed`, preventing feature modules (`birch-animation`, navigation, user code) from adding gestures, focus, semantics, or custom parent-data; `Modifier.then` copies the full element list on every call ($O(k^2)$), and `alignOf()`/`growWeight()`/`scaleElement()` allocate intermediate filtered lists on every layout pass.
- **Fix direction:** Unseal `Modifier.Element` (keep `Modifier` closed to `None` / `Element` / internal `CombinedModifier`), add zero-allocation `foldIn`/`foldOut`/`any`/`all` on `Modifier`, and rewrite `toLayoutSpec()`, `alignOf()`, `growWeight()`, `scaleElement()`, and renderer modifier readers to fold without allocating lists.
- **Verification:** Run JVM, Web, Linux Native tests; add a test in `birch-core` defining an external `Modifier.Element` subtype in a separate package and folding a chained `Modifier` without throwing or dropping known elements.

### 2.2 Unify Modifier Precedence, Add `.isFinite()` Guards, & Fix SwiftUI Padding
- **Files / Symbols:**
  - `birch-core/src/commonMain/kotlin/birch/core/ui/Modifier.kt` (`grow`, `scale`)
  - `birch-core/src/commonMain/kotlin/birch/core/BirchNode.kt` (`alignOf`, `growWeight`)
  - `birch-core/src/commonMain/kotlin/birch/core/layout/FlexLiteLayout.kt` (`toLayoutSpec`, `scaleElement`)
  - `birch-compose/src/commonMain/kotlin/birch/compose/BirchLayout.kt` (L55–56), `Mapping.kt` (L129, L175)
  - `birch-web/src/commonMain/kotlin/birch/web/DomRenderer.kt` (`DomPeer.applyModifier`)
  - `birch-ios/src/iosMain/kotlin/birch/ios/swiftui/SwiftUIKitRenderer.kt` (L77–84) & `birch-swiftui/Sources/BirchSwiftUI.swift` (`BirchNodeModel.padding`)
- **Flaw:** `BirchNode.growWeight()`/`alignOf()` and `BirchLayout.kt` use **first-wins**, whereas `FlexLiteLayout.toLayoutSpec()`, `DomPeer.applyModifier`, and `Mapping.kt` use **last-wins**; `Modifier.grow(Float.POSITIVE_INFINITY)` and `Modifier.scale(Float.POSITIVE_INFINITY)` pass `> 0f` validation; SwiftUI averages 4 padding edges into one scalar and overwrites chained `.padding()` calls.
- **Fix direction:** Establish one canonical precedence spec (accumulate `PaddingElement`s, consistent **last-wins** or outer-wins for `Size`/`Grow`/`Align`/`Scale`, documented in KDoc) implemented in a single shared `Modifier.resolveLayoutSpec()` consumed by every backend; require `isFinite()` in `grow()` and `scale()`; pass all 4 summed padding edges (`paddingLeading`/`Top`/`Trailing`/`Bottom`) across `SwiftUINode` -> `BirchNodeModel`.
- **Verification:** Add cross-backend `ModifierContractTest` asserting identical resolved values for `.grow(1f).grow(2f)`, `.align(TopStart).align(BottomEnd)`, `.padding(4.dp).padding(left = 8.dp, ...)`, and `NaN`/`POSITIVE_INFINITY` rejection across `birch-core`, `birch-compose`, `birch-web`, `birch-gtk`, `birch-raylib`, and `birch-ios`.

### 2.3 Separate `Surface` from Transparent Layout Containers
- **Files / Symbols:**
  - `birch-core/src/commonMain/kotlin/birch/core/widgets/Widgets.kt` (`Box`, `Layout`, `Column`, `Row`, `FlowRow`, `FlowColumn`, `ScrollableColumn`)
  - `birch-core/src/commonMain/kotlin/birch/core/style/Theme.kt` (`DefaultStyleKeys.Surface`, `BirchPresetThemes`)
  - `birch-animation/src/commonMain/kotlin/birch/animation/Transitions.kt` (`AnimatedVisibility`, `Crossfade`)
- **Flaw:** Applying `DefaultStyleKeys.Surface` to every `Box`/`Layout`/`Column`/`Row` paints an opaque background under `BirchPresetThemes`, causing structural wrappers (including `Crossfade`/`AnimatedVisibility` `Box`es and custom `Layout`s) to occlude content beneath them.
- **Fix direction:** Make layout primitives (`Box`, `Layout`, `Column`, `Row`, `FlowRow`, `FlowColumn`, `ScrollableColumn`) resolve transparent/empty style when `style == null`, and provide an explicit `Surface(...)` composable (or root container default) that applies `DefaultStyleKeys.Surface`.
- **Verification:** Update theme/style tests and add a test in `TransitionsAndStateTest` / `TreeCompositionTest` verifying `Box {}` and `Layout {}` under `BirchPresetThemes.Light` have `style.background == null` while `Surface {}` inherits `BirchPresetThemes.Surface`.

### 2.4 Upgrade `FlexLiteLayoutEngine` to Constraint-Based Measurement & Align `BirchLayout`
- **Files / Symbols:**
  - `birch-core/src/commonMain/kotlin/birch/core/layout/FlexLiteLayout.kt` (`LayoutMeasurer`, `intrinsicSize`, `measureCustomIntrinsic`, `runCustomPolicy`, `layoutButton`, `layoutLinear`, `layoutScroll`, `layoutFlow`, `safePositiveSum`)
  - `birch-compose/src/commonMain/kotlin/birch/compose/BirchLayout.kt` (`BirchLinearLayout`, intrinsic `runCatching` blocks at L326–337, L509, L526)
- **Flaw:** `LayoutMeasurer` takes no `(minW, maxW, minH, maxH)` constraints, so Raylib cannot wrap text, `FlowRow`/`FlowColumn` measure as 1 unwrapped line (overflowing parent `Column`/`Row`), and `BirchMeasurable.measure(constraints)` merely clamps unconstrained intrinsic size instead of re-measuring child subtrees under `constraints`; `intrinsicSize` omits `BirchImageNode`; `layoutButton` forgets to skip `BirchOverlayNode`; `layoutLinear`/`layoutScroll` compute cross-offset from unclamped `cross`; `layoutFlow` clobbers negative origins via `safePositiveSum`. In `BirchLayout.kt`, broad `runCatching` swallows real `Throwable`s and unweighted children measure with `remainingMainSpace` instead of `Constraints.Infinity`.
- **Fix direction:** Propagate `LayoutConstraints` into `LayoutMeasurer` and `FlexLiteLayoutEngine.measure(node, constraints)` so `Text` wraps, `FlowRow`/`FlowColumn` wrap during measurement, `BirchMeasurable.measure(constraints)` genuinely measures child subtrees (including nested `Layout`s and `ScrollableLayout`), and `BirchImageNode` reports aspect-ratio intrinsic size; filter `BirchOverlayNode` in `layoutButton`, use clamped `crossSize` in cross-axis alignment, and use finite addition for origins in `layoutFlow`. In `BirchLayout.kt`, narrow intrinsic catch to `IllegalStateException` and align unweighted overflow measurement with `FlexLiteLayout`/DOM.
- **Verification:** Run `:birch-core:jvmTest` and `:birch-compose:jvmTest`; update `FlowLayoutTest` (including L195) to assert wrapped height inside a bounded `Column`, add nested `Layout` constraint-propagation, `BirchImageNode` intrinsic size, and negative-origin `FlowRow` tests, and verify a real exception inside a custom composable in `BirchLayout` is NOT swallowed.

### 2.5 Harden Custom `Layout` Contract, Add iOS/SwiftUI Support & Fail-Fast `BirchDirectRenderer`
- **Files / Symbols:**
  - `birch-core/src/commonMain/kotlin/birch/core/layout/CustomLayout.kt` (`LayoutConstraints`, `BirchMeasurable`, `BirchPlaceable`, `LayoutPolicy`)
  - `birch-core/src/commonMain/kotlin/birch/core/BirchDirectRenderer.kt` (`Dialog`, `BottomSheet`, `Popup`, `Image` silent `{}` defaults)
  - `birch-ios/src/iosMain/kotlin/birch/ios/Renderer.kt` (`UIKitWidgetFactory.layout`) & `birch-ios/src/iosMain/kotlin/birch/ios/swiftui/SwiftUIKitRenderer.kt` (`SwiftUIKitWidgetFactory.layout`) + `birch-swiftui/Sources/BirchSwiftUI.swift`
  - `birch-core/src/commonMain/kotlin/birch/core/ui/Modifier.kt` (`ScrollableElement`, `Modifier.scrollable`)
- **Flaw:** PR #39 introduced `Layout` with fail-fast `BirchDirectRenderer.Layout`, **but** left four contract gaps: (1) `BirchDirectRenderer` still gives silent `{}` no-op defaults to `Dialog`/`BottomSheet`/`Popup`/`Image`; (2) `BirchMeasurable.node: BirchNode?` leaks internal node-tree details into public `LayoutPolicy` (always `null` on ComposeDirect) and `BirchPlaceable.place(x, y, width, height)` is silently ignored on ComposeDirect (breaking cross-platform parity); (3) `LayoutConstraints` lacks `equals`/`hashCode`, and `Modifier.scrollable(Orientation.Horizontal)` is accepted in public API without horizontal scroll support; (4) `birch-ios` (UIKit & SwiftUI) does not implement `WidgetFactory.layout()`.
- **Fix direction:** Replace remaining silent `{}` defaults on `BirchDirectRenderer` with `UnsupportedOperationException`; make `LayoutConstraints` value-comparable (`equals`/`hashCode`), remove or internalize `BirchMeasurable.node` (use `Modifier` parent-data from 2.1 instead) and deprecate/remove `place(x, y, w, h)` size override in favor of `measure(LayoutConstraints.fixed(w, h))`; either implement horizontal scrolling across scroll nodes or restrict/fail fast on unsupported `Orientation.Horizontal`; implement `UIKitLayoutNode` (custom `UIView` running `LayoutPolicy` in `layoutSubviews` + `sizeThatFits`) and SwiftUI `Layout` protocol peer.
- **Verification:** Verify an unimplemented `BirchDirectRenderer` stub throws `UnsupportedOperationException` on `Dialog`/`BottomSheet`/`Popup`/`Image`; verify identical custom grid layout coordinates across `ComposeDirectRenderer`, `FlexLiteLayoutEngine`, `DomLayoutNode`, and iOS UIKit/SwiftUI without using `place(x, y, w, h)` overrides or `BirchMeasurable.node`.

### 2.6 Add `Canvas` / `ImageVector` Foundations & Stabilize `ImageSource`
- **Files / Symbols:**
  - `birch-core/src/commonMain/kotlin/birch/core/image/ImageSource.kt` (`ImageSource`, `Bytes.equals`, `Remote`)
  - New core contracts: `birch-core/src/commonMain/kotlin/birch/core/graphics/Canvas.kt` (`DrawScope`, `Path`, `BirchCanvasNode`, `Canvas` composable) & `ImageVector.kt`
- **Flaw:** There is no `Canvas`/`DrawScope` or vector-path primitive for icons/custom drawing; `ImageSource` lacks `@Immutable` (`Remote.headers: Map<String, String>` makes `Image(...)` unskippable), and `ImageSource.Bytes.equals` runs O(image size) `contentEquals` twice per recomposition.
- **Fix direction:** Annotate `ImageSource` hierarchy `@Immutable` (wrap `Remote.headers` cleanly or expose immutable copy) and add fast-path identity + cached hash / explicit `cacheKey` on `ImageSource.Bytes` to avoid per-recomposition full-byte scans; introduce minimal `DrawScope` (rect, roundRect, circle, line, path, clip, transform) + `BirchCanvasNode` contract so vector icons and charts can land cleanly per backend.
- **Verification:** Run `:birch-core:jvmTest`; add unit tests for `ImageSource.Bytes` identity/key equality fast-path and `Canvas` node lifecycle (`onInserted`/`onUpdated`/`onDeactivate`/`onRemoved`) in `CoreContractSmokeTest`.

### 2.7 Add Foundational Input, Pointer, Focus & Semantics Contracts
- **Files / Symbols:**
  - New core modifier elements under `birch-core/src/commonMain/kotlin/birch/core/ui/` (building on unsealed `Modifier.Element` from 2.1): `ClickableElement`, `PointerInputElement`, `FocusableElement`, `SemanticsElement` (`contentDescription`, `role`, `testTag`, `enabled`)
- **Flaw:** Interaction is hardcoded to 4 widgets (`Button`, `Switch`, `Checkbox`, `RadioButton`); there is no `Modifier.clickable`, pointer/hover hit-testing, keyboard focus traversal, or cross-platform `testTag`/accessibility semantics contract.
- **Fix direction:** Define core `Modifier.clickable`, `Modifier.focusable`, and `Modifier.semantics` elements in `birch-core` and wire them in `ComposeDirectRenderer`, `DomRenderer`, `GtkNodes`, `BirchRaylibHost`, and `UIKit`/`SwiftUI` peers (replacing ad-hoc accessibility handling like `UIKitImageNode.accessibilityLabel`).
- **Verification:** Add `Modifier.clickable` and `Modifier.semantics(testTag = ...)` contract checks to `RendererContractTest` and `BirchComposeInteropTest`.

### 2.8 Eliminate Hot-Path Perf Cliffs (GTK4 Layout/CSS, `LazyViewportWindow`, `Animatable`)
- **Files / Symbols:**
  - `birch-gtk/src/nativeMain/kotlin/birch/gtk/GtkNodes.kt` (`GtkContainerDelegate.onMeasure`, L466–507, L953–989), `birch-gtk/src/nativeInterop/cinterop/birch_gtk_bridge_impl.h` (L437–440), `birch-gtk/src/nativeMain/kotlin/birch/gtk/GtkCss.kt` (`GtkStyleSheetManager.flush`, L585–593)
  - `birch-core/src/commonMain/kotlin/birch/core/lazy/LazyViewportWindow.kt` (`configure`, L242–261), `LazyListScope.kt` (`indexOfKey`, L226–241)
  - `birch-animation/src/commonMain/kotlin/birch/animation/Animatable.kt` (`stepAnalyticalSpring`, L176–220)
- **Flaw:** GTK4 runs $O(D \cdot N)$ full-subtree `FlexLiteLayoutEngine` measures inside every child allocation and concatenates/re-parses the entire window CSS stylesheet on any single node style update; `LazyViewportWindow.configure` runs O(K·N) linear `indexOfKey` scans and discards off-screen measured extents on dataset resize; `stepAnalyticalSpring` boxes `Pair<Double, Double>` per vector component every frame.
- **Fix direction:** Memoize per-pass measured sizes in `GtkHostContext` (invalidated per layout generation) and split hot animated props (`opacity`, transforms) out of full-stylesheet re-parses; lazily build a `Map<Any, Int>` key index on `LazyItemProvider` and retain a key->extent cache across resizes; avoid `Pair` boxing in `stepAnalyticalSpring` (write into mutable scratch array or inline scalar step).
- **Verification:** Run `:birch-gtk:linuxX64Test`, `:birch-core:jvmTest`, `:birch-animation:jvmTest`; add deterministic regression tests asserting: (a) GTK4 layout of a 5-deep tree measures each node <= 1× per allocation generation; (b) `LazyViewportWindow.configure` on 10,000 items with key lookups completes in O(K) provider calls and preserves measured extents across inserts/deletes.

---

## Batch 3 — Tests & Cleanup

Target: delete AI-slop tests, rewrite weak/tautological tests so sabotaging core code actually fails them, harden `RendererContractTest`, add PR #39 custom-layout platform tests, and close CI blind spots.

### 3.1 Delete Redundant / Tautological Test Files
- **Files / Symbols:**
  - `birch-core/src/commonTest/kotlin/birch/core/ModifierScaleTest.kt`
- **Flaw:** Only verifies trivial constructor getters (`ScaleElement(2f, 2f)`), while missing `NaN`/`Float.POSITIVE_INFINITY` validation bugs and modifier precedence.
- **Fix direction:** Delete `ModifierScaleTest.kt` and replace it with a real `ModifierContractTest.kt` covering chaining order, precedence (`first` vs `last` contract), `NaN`/`Infinity`/negative clamping, and custom `Modifier.Element` folding.
- **Verification:** Run `:birch-core:jvmTest`; **intentional-breakage check:** remove `.isFinite()` from `Modifier.scale`/`Modifier.grow` and confirm `ModifierContractTest` fails.

### 3.2 Rewrite Weak or Tautological Core & Compose Tests
- **Files / Symbols & Flaws:**
  1. `birch-core/src/commonTest/kotlin/birch/core/DirectRendererAndHostTest.kt` (`currentValueOrNull` L236, L326–327): hardcodes `return null` and asserts `assertNull(...)` (tautology).
  2. `birch-core/src/commonTest/kotlin/birch/core/FlowWidgetTest.kt` (L69–95, L139–161, L182–195): reorder omits `key(it)` (never invokes `applier.move`); unmount doesn't verify child disposal or `activeNativeHandles`; extreme spacing never runs layout.
  3. `birch-core/src/commonTest/kotlin/birch/core/OverlayNodeLifecycleTest.kt` (L88): `assertTrue(dialog.children.isEmpty() || dialog !in h.root.children)` passes even if child disposal is broken; `RecordingWidgetFactory.dialog()` returns untracked `TestDialogNode`.
  4. `birch-core/src/commonTest/kotlin/birch/core/OverlayCompositionTest.kt` & `OverlayStateTest.kt` (L105–108): only tests `OverlayAnimation.None` and `Linear(0f)`/`Linear(1f)`; never exercises `OverlayTransitionDriver`, declarative `visible` overloads, cubic bezier easing, or `showAndAwait`/`dismissAndAwait`.
  5. `birch-core/src/commonTest/kotlin/birch/core/image/ImageTest.kt` (L73–77): `contentScaleValues` only checks enum size/ordinal; zero tests of `Image(...)` composable, `BirchImageNode`, or `LocalBirchImageNetworkEngine`.
  6. `birch-core/src/commonTest/kotlin/birch/core/devtools/DevToolsTest.kt` (L78–101): leaks global `FrameMonitor` state across tests and uses loose `>=` assertions that mask extra snapshot apply passes.
  7. `birch-core/src/commonTest/kotlin/birch/core/CustomLayoutTest.kt` (L199–221) & `TestSupport.kt` (`RecordingWidgetFactory.layout()`): `layout()` returns an untracked anonymous `BirchLayoutNode`; `scrollableCustomLayoutReportsScrollContent` hardcodes `layout(100f, 1000f)` ignoring `constraints.maxWidth` (hiding the `ScrollableLayout + gridColumns` unbounded-width bug); zero tests for unplaced children, `LayoutConstraints` `min > max`/`NaN`, dynamic child mutations, or toggling `Modifier.scrollable`.
  8. `birch-compose/src/jvmTest/kotlin/birch/compose/BirchComposeInteropTest.kt` (L256–283, L358–364, L404, L435–496): contains `assertTrue(true)` (L404); `...AndScroll` test never scrolls; dynamic reorder never asserts visual order `[D,B,A,C]` or absence of removed items; `linkedBirchCompositionDisposesCleanlyOnForget` mutates `MutableState` during composition; zero tests for `BirchCustomLayout` / `toComposeMeasurePolicy` / `LayoutConstraints.toCompose()`.
  9. `birch-interop/src/commonTest/kotlin/birch/interop/BirchScreenTest.kt` (L452, L557–559): dead `mountedRootOrNull(factory, mountedRootRef = null)` helper always passes `null`.
- **Fix direction:**
  - Remove `currentValueOrNull` tautology in `DirectRendererAndHostTest` and assert actual `LocalBirchDirectRenderer` scoping/fallback behavior.
  - Make `RecordingWidgetFactory` return `RecordingBirchNode`-backed flow/overlay/image/layout nodes; wrap `FlowWidgetTest` items in `key(it)`, assert `move` count + `activeNativeHandles == 0` + `FlexLiteLayoutEngine.layout(...)` on extreme spacing.
  - Replace `||` in `OverlayNodeLifecycleTest` with strict `assertTrue(dialog.children.isEmpty())` AND `assertTrue(child.disposed)` AND `assertEquals(0, activeNativeHandles)`.
  - Drive real `FramePulseClock` animations in `OverlayCompositionTest` and `OverlayStateTest` (easing curves, declarative `visible`, `showAndAwait`/`dismissAndAwait` cancel & supersede).
  - Replace enum assertions in `ImageTest` with composable + `BirchImageNode` + fake `ImageNetworkEngine` fetch/cancel/error/no-reload-on-modifier-change tests.
  - Reset `FrameMonitor` in `@AfterTest` in `DevToolsTest` and replace `>=` with exact expected apply counts.
  - Expand `CustomLayoutTest`: test width-dependent `ScrollableLayout` policy (e.g. `gridColumns` computing height from `constraints.maxWidth`), unplaced children getting `LayoutRect.Zero`, `LayoutConstraints` invalid/NaN/infinite bounds, dynamic child reorder/removal with `activeNativeHandles == 0`, and state preservation across `scrollable` changes.
  - Clean `BirchComposeInteropTest`: delete `assertTrue(true)`, scroll `LazyColumn`/`LazyRow` and assert off-screen items appear, assert exact reordered bounds/order + `assertDoesNotExist()` on removed nodes, move `LinkedBirchComposition` writes into `SideEffect`, and add `BirchCustomLayout` tests under non-1.0 `LocalDensity`, extreme `LayoutConstraints`, and policy recomposition stability.
  - Clean dead helper in `BirchScreenTest`.
- **Verification:** Run JVM, Web, Linux Native suites; **intentional-breakage checks:** (a) make `BirchApplier.move` a no-op -> `FlowWidgetTest` and `BirchComposeInteropTest` MUST fail; (b) skip `descendant.notifySubtreeRemoved()` -> `OverlayNodeLifecycleTest` MUST fail; (c) skip `onUpdated` dedupe on `Image` -> `ImageTest` MUST fail; (d) pass `maxWidth = Infinity` into `ScrollableLayout` child measure -> `CustomLayoutTest` MUST fail.

### 3.3 Harden `RendererContractTest` & Platform Renderer Test Suites
- **Files / Symbols:**
  - `birch-test/src/commonMain/kotlin/birch/test/RendererContractTest.kt` (`imageWidgetMutationAndDisposal` L437–477, `withHarness`, `isNodeDisposed`, `contractExtremeConstraints...` L348–357)
  - `birch-ios/src/iosTest/kotlin/birch/ios/IosLifecycleAndMemoryTest.kt` (`TrackingIosWidgetFactory`, `UIKitRendererContractTest`, `SwiftUiBridgeContractTest`, `IosMemoryLeakTest`)
  - `birch-web/src/commonTest/kotlin/birch/web/DomRendererTest.kt` (`createHarness`)
  - `birch-raylib/src/nativeTest/kotlin/birch/raylib/RaylibApplierAndMemoryTest.kt` (`TrackingRaylibWidgetFactory`, L109, L224–225, L271–277)
  - `birch-gtk/src/nativeTest/kotlin/birch/gtk/GtkTestSupport.kt` (`TrackingGtkWidgetFactory`) & `GtkComplianceAndLeakTest.kt` (`GtkContractHarness.dispose` L88–92)
  - `birch-core/src/nativeTest/kotlin/birch/core/NativeMemoryLeakTest.kt`
- **Flaw:** `imageWidgetMutationAndDisposal` skips `withHarness` and asserts disposal on the *stale* pre-loop `image` node; optional `isNodeDisposed()?.let` lets `DomRendererTest` and `UIKitRendererContractTest` skip disposal/order/layout verifiers silently; `IosLifecycleAndMemoryTest` tests a fake `RecordingSwiftUIBridge` instead of `BirchSwiftUIBridge` and omits `image()`/`flow*`/`dialog()`/`layout()` from `TrackingIosWidgetFactory`; `TrackingGtkWidgetFactory` & `TrackingRaylibWidgetFactory` omit `flow*`/`dialog`/`bottomSheet`/`popup`/`layout()`; `GtkContractHarness.dispose()` leaks guard GObject refs on test failure; `RaylibApplierAndMemoryTest` omits assertions on `cColor(...)` and skips lazy-slot `WeakReference` checks; `DomLayoutNode` has zero browser tests.
- **Fix direction:** Wrap `imageWidgetMutationAndDisposal` in `withHarness` and assert disposal of the *current* image node on every cycle plus final unmount; require non-null `nodeDisposedState`, `nativeChildOrderVerifier`, and `afterDisposeVerify` across all contract subclasses (implement them in `DomRendererTest` and `UIKitRendererContractTest`); add `image()`, `layout()`, `flowRow()`, `flowColumn()`, `dialog()`, `bottomSheet()`, `popup()` to all `Tracking*WidgetFactory` wrappers; ensure `GtkContractHarness.dispose()` always releases guard refs in `finally`; add `DomLayoutNode` real-browser tests in `DomRendererTest` (intrinsic size, padding inset, `ScrollableLayout`, resize, unplaced children, disposal); assert `cColor` RGBA channels and lazy-slot `WeakReference` collection in `RaylibApplierAndMemoryTest` and `NativeMemoryLeakTest`; add real Swift `BirchSwiftUIBridge` tests under `birch-swiftui/`.
- **Verification:** Run all platform test suites; **intentional-breakage checks:** (a) remove `disposePeer()` in any renderer's `onRemoved()` -> its `RendererContractTest` subclass MUST fail; (b) retain one `BirchLazySlotNode` reference in `LazySlotManager` -> `NativeMemoryLeakTest` / `RaylibApplierAndMemoryTest` / `GtkComplianceAndLeakTest` MUST fail; (c) skip subtracting padding in `DomLayoutNode` -> `DomRendererTest` MUST fail.

### 3.4 Add Highest-Value Missing Test Cases & Close CI Blind Spots
- **Files / Symbols:**
  - New tests in `birch-core/src/commonTest/`, `birch-test/src/commonMain/`, `birch-web/src/commonTest/`, `birch-gtk/src/nativeTest/`, `birch-raylib/src/nativeTest/`, `birch-ios/src/iosTest/`, `birch-swiftui/Tests/`
  - `.github/workflows/ci.yml` *(requires human/repo-admin push with `workflows` permission)*
- **Flaw:** No tests cover `ReusableComposeNode` deactivate/reuse/release lifecycles inside `LazyColumn`, parent-recomposition stability of lazy items, `Image` non-reload on modifier/style updates, `BirchNode` double-insert / invalid-move invariants, `DomLayoutNode` / `DomLazyList` / `DomDialogNode` browser behavior, `BirchCustomLayout` density/constraints edge cases, or real `BirchSwiftUIBridge`. Additionally, `.github/workflows/ci.yml` omits `:birch-test:jvmTest` and has zero macOS/iOS/Swift compile or test jobs—allowing `UIKitScrollNode`'s compile error (`Renderer.kt:552`) to merge to `main` undetected even when Linux Gradle printed `BUILD SUCCESSFUL` on skipped iOS tasks.
- **Fix direction:** Implement the missing test suites listed above (mapped directly to Batch 1 & 2 fixes) and update `.github/workflows/ci.yml` to include `:birch-test:jvmTest` in `jvm-tests` plus a `macos-latest` job running `:birch-ios:iosSimulatorArm64Test` (or at minimum `:birch-ios:compileTestKotlinIosSimulatorArm64`) and `swift build`/`swift test` in `birch-swiftui/`.
- **Verification:** Every new test must first fail against unpatched `main` (red) and pass after its corresponding Batch 1/2 fix (green); confirm all 4 CI jobs (`jvm-tests`, `linux-native-tests`, `web-tests`, `ios-tests`) are wired into `ci-gate`.
