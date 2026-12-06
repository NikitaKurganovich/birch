# Compose Multiplatform Interop Plan (`birch-compose`)

> **Status: Implemented (`PR #28`) & Extended (`PR #33`–`#42`)** (all 4 phases shipped in `:birch-core`, `:birch-compose`, `:birch-android`, `:birch-web`, `:birch-ios`, `birch-swiftui`, `:samples:showcase:interop:*`, and [user documentation](../interop/compose-multiplatform.md); subsequent releases extended `BirchDirectRenderer` with `Switch`/`Checkbox`/`RadioButton`, `Dialog`/`BottomSheet`/`Popup`, `Image`, `FlowRow`/`FlowColumn`, dp-scaled `Layout`, resolved `#15` plain-field `BirchNode`, and `PR #42` lifecycle/disposal/background-image-decode hardening; note: `kotlin` was bumped from `2.2.20` to `2.3.20` alongside CMP `1.11.1`, `composeMaterial3 = "1.11.0-alpha07"`, `composeRuntime = "1.11.2"`, and `composeBom = "2026.05.01"` — compatible with `agp = "8.13.0"` / `compileSdk = "36"` — and obsolete Intel Apple targets `iosX64` / `macosX64` dropped upstream by Compose 1.11+ / Kotlin 2.3.20 were removed).
> **Priority: P1 — Highest (Execute First)** | **Complexity: Very High** | **Late-Change Risk: Critical** — see [Roadmap Prioritization](roadmap.md#plan-prioritization).

`birch-compose` introduces bidirectional interoperability between **Birch** (`birch-core`) and **Compose Multiplatform (CMP)** so apps can call Birch composables inside CMP trees (`BirchView`) and embed CMP composables inside Birch trees (`ComposeView`).

It serves two primary workflows:
1. **Escape hatches in Birch apps:** Drop in mature CMP widgets (`DatePicker`, rich `TextField`, `LazyVerticalGrid`, third-party CMP libraries) wherever Birch's own widget set is not yet mature enough.
2. **Incremental CMP → Birch migration:** Convert an existing CMP application widget-by-widget and screen-by-screen, with arbitrary recursive nesting (`CMP → Birch → CMP → …`), without rewriting the app in one cut.

## Confirmed Design Decisions

1. **Consolidate `:birch-android` onto `:birch-compose`:** On Android, `org.jetbrains.compose.*` artifacts resolve to Google's `androidx.compose.*` coordinates with zero Skiko dependency. `:birch-android` becomes a thin compatibility facade delegating `BirchView` and `ComponentActivity.setBirchContent` to `:birch-compose`, keeping a single shared implementation across Android and CMP targets.
2. **Bump Compose Multiplatform & `composeRuntime` to CMP `1.11+` / `1.12.x`:** Staying compatible with `kotlin = "2.2.20"`, bumping CMP and `composeRuntime` unlocks `HtmlElementView` (replacing deprecated `WebElementView`) on Web and `ComposeUIView` on iOS for lightweight inline view-hierarchy embedding.
3. **Direct `UiApplier` emission (zero mirroring) on Android and `BirchView(ComposeDirect)`:** Via a lightweight `LocalBirchDirectRenderer` SPI in `birch-core`, Birch widgets emit directly into CMP's active `UiApplier` on Android and across all four CMP targets (Android, Desktop JVM, iOS, Web) without allocating `BirchNode` trees or running a child `Composition`.

## Priority & Sequencing Notes

- **Why P1 (highest complexity & hardest to retrofit later):**
  - This plan alters core compiler contracts (`@BirchComposable`), widget dispatch (`BirchDirectRenderer`, `BirchHostNode`), and every host entry point, while bumping `composeMultiplatform` and `composeRuntime` across the entire repository. Every additional widget, modifier, or sample added beforehand multiplies retrofitting effort.
  - Eliminating `:birch-android`'s mirror architecture directly resolves `#12` (Android divergent root, blank first frame, border-box mismatch) and `#17` (Android mirror recomposition blast radius), and **unblocks `#15`** (removing `SnapshotState` / `SnapshotStateList` backing from `BirchNode` across Web, iOS, GTK4, and raylib once no renderer observes core node snapshots).
  - `ComposeView` immediately unblocks production Birch apps with mature CMP/Material3 widgets (`TextInput`, `DatePicker`, rich forms, grids) before Birch's native equivalents ship.
- **Cross-plan coordination (avoid double refactors with [`native-interop.md`](native-interop.md)):**
  - **Single foreign-UI node (`BirchHostNode`):** Keep `BirchHostNode` + `WidgetFactory.host()` as the sole foreign-host leaf in `birch-core`; [`native-interop.md`](native-interop.md)'s `NativeSlot` should build on top of `BirchHostNode` rather than adding a separate `BirchSlotNode`.
  - **Shared Android & Web embed refactoring:** Coordinate Phase 1's `BirchView(modifier, theme)` + Material theme bridge and Phase 2's `:birch-web` embedded CSS / root-scoped `ThemeCssSync` fixes with [`native-interop.md`](native-interop.md) Phase I0 (and `#10`) so `:birch-android` and `:birch-web` are only refactored once.
  - **DevTools alignment (`#26`):** Align nullable `LocalBirchRoot` and direct-mode `DevOverlay` updates with `#26` (moving DevTools out of the app UI tree into a host-managed overlay).
- **Post-PR #21 drift to fold into Phase 1:**
  - `LazyColumn` and `LazyRow` (`birch-core/src/commonMain/kotlin/birch/core/lazy/LazyList.kt`) landed in PR #21 after this design was written (`WidgetFactory` now exposes 9 factories including `lazyList()`, and core widgets now use `ReusableComposeNode` rather than `ComposeNode`).
  - Extend `BirchDirectRenderer` and `@BirchComposable` coverage to include `LazyColumn`/`LazyRow` (mapping directly to CMP `LazyColumn`/`LazyRow` in `ComposeDirect` mode, replacing `birch-android/src/main/kotlin/birch/android/LazyListMirror.kt`) and preserve `ReusableComposeNode` on the `BirchApplier` branch.
- **Internal sequencing:** Execute **Phase 1** immediately; co-schedule **Phases 2–3** with [`native-interop.md`](native-interop.md) Phase I0; finish with **Phase 4**.

---

## 1. Direct `UiApplier` Investigation (Eliminating Mirroring)

### Why the current `birch-android` mirror has unnecessary overhead

In the current `:birch-android` implementation (`birch-android/src/main/kotlin/birch/android/BirchView.kt` and `Mapping.kt`), every Birch widget passes through two Compose trees on Android:

1. `BirchView` spins up a child `Composition(BirchApplier(factory.rootNode), parentContext)` inside `DisposableEffect`.
2. Each Birch widget allocates a `BirchNode` subclass, up to four `NodeProp<T>` (`mutableStateOf`) holders, and a `SnapshotStateList<BirchNode>` for children.
3. Because `composition.setContent` runs inside `DisposableEffect` (after pass 1 commits), the outer `RenderNode(factory.rootNode)` initially renders an empty root on frame 1 before recomposing with populated children.
4. `RenderNode` then walks the `BirchNode` tree and subscribes to every `NodeProp` and child list inside Compose UI's `UiApplier`.

### Architecture: `LocalBirchDirectRenderer` SPI in `:birch-core` + `ComposeDirectRenderer` in `:birch-compose`

Keep `:birch-core` 100% Compose-Runtime-only by defining a small interface (`BirchDirectRenderer`) and a `staticCompositionLocalOf<BirchDirectRenderer?> { null }` in `commonMain`:

```kotlin
// birch-core/src/commonMain/kotlin/birch/core/BirchDirectRenderer.kt
package birch.core

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import birch.core.style.StyleSpec
import birch.core.ui.Alignment
import birch.core.ui.Alignment2D
import birch.core.ui.Arrangement
import birch.core.ui.Modifier
import birch.core.ui.TextStyle
import birch.core.widgets.BoxScope

/**
 * Optional fast-path renderer that executes Birch widgets directly against an
 * enclosing declarative runtime (such as CMP's `UiApplier`) instead of emitting
 * `BirchNode` instances into [BirchApplier].
 */
public interface BirchDirectRenderer {
    @Composable
    public fun Box(
        modifier: Modifier,
        alignment: Alignment2D,
        style: StyleSpec,
        content: @Composable @BirchComposable BoxScope.() -> Unit,
    )

    @Composable
    public fun Column(
        modifier: Modifier,
        arrangement: Arrangement,
        alignment: Alignment,
        style: StyleSpec,
        content: @Composable @BirchComposable () -> Unit,
    )

    @Composable
    public fun Row(
        modifier: Modifier,
        arrangement: Arrangement,
        alignment: Alignment,
        style: StyleSpec,
        content: @Composable @BirchComposable () -> Unit,
    )

    @Composable
    public fun ScrollableColumn(
        modifier: Modifier,
        arrangement: Arrangement,
        alignment: Alignment,
        style: StyleSpec,
        content: @Composable @BirchComposable () -> Unit,
    )

    @Composable
    public fun Text(
        text: String,
        modifier: Modifier,
        textStyle: TextStyle,
        style: StyleSpec,
    )

    @Composable
    public fun Button(
        onClick: () -> Unit,
        modifier: Modifier,
        enabled: Boolean,
        style: StyleSpec,
        content: @Composable @BirchComposable () -> Unit,
    )

    @Composable
    public fun Spacer(modifier: Modifier)

    @Composable
    public fun Host(
        modifier: Modifier,
        style: StyleSpec,
        spec: Any?,
    )
}

public val LocalBirchDirectRenderer: ProvidableCompositionLocal<BirchDirectRenderer?> =
    staticCompositionLocalOf { null }
```

Each widget in `birch-core/src/commonMain/kotlin/birch/core/widgets/Widgets.kt` checks `LocalBirchDirectRenderer.current` after resolving its theme style once:

```kotlin
@Composable
@BirchComposable
public fun Column(
    modifier: Modifier = Modifier,
    arrangement: Arrangement = Arrangement.spacedBy(Dp.Zero),
    alignment: Alignment = Alignment.Fill,
    style: StyleSpec? = null,
    content: @Composable @BirchComposable () -> Unit,
) {
    val effective = componentStyle(DefaultStyleKeys.Surface, style)
    val direct = LocalBirchDirectRenderer.current
    if (direct != null) {
        direct.Column(modifier, arrangement, alignment, effective, content)
        return
    }
    val factory = LocalWidgetFactory.current
    ComposeNode<BirchColumnNode, BirchApplier>(
        factory = { factory.column() },
        update = {
            set(arrangement) { this.arrangement = it }
            set(alignment) { this.alignment = it }
            set(modifier) { this.modifier = it }
            set(effective) { this.style = it }
        },
        content = content,
    )
}
```

**Key benefits:**
- **Zero mirroring across ALL 4 CMP targets (Android, Desktop JVM, iOS, Web):** `BirchView(ComposeDirect)` and `setBirchContent` simply provide `LocalBirchDirectRenderer provides ComposeDirectRenderer` and invoke `content()` directly inside CMP's `UiApplier`.
- **Zero node/state overhead:** Eliminates `BirchNode`, `NodeProp`, `SnapshotStateList`, child `Composition`, double-pass recomposition, and the pass-1 `DisposableEffect` empty flash.
- **Negligible runtime cost:** One `staticCompositionLocalOf` read (no snapshot tracking per frame) plus one virtual/interface call per widget.
- **Core & tests untouched:** `:birch-core` keeps zero Compose UI dependencies; `TreeCompositionTest`, `ApplierTest`, `birch-web`, `birch-ios`, `birch-raylib`, and `birch-gtk` all keep `LocalBirchDirectRenderer == null` and never pay any cost.
- **Explicit boundary stays portable:** Keeping `BirchView` / `ComposeView` as explicit boundary composables ensures `commonMain` app code runs identically on Android, iOS, Web, and Desktop while compiling on Android/CMP to a near-zero-cost pass-through (`Box` + `CompositionLocalProvider`).

### Layout Semantics on Direct `UiApplier` (`BirchChildLayoutData` + Custom `Layout`)

Birch's `Column`, `Row`, and `ScrollableColumn` intentionally do **not** declare `ColumnScope` or `RowScope` receivers on `content` — helper composables anywhere below a `Column` can return a widget with `BirchModifier.grow(1f)`.

On direct `UiApplier`, forwarding Compose's `ColumnScope`/`RowScope` through a `CompositionLocal` is **unsafe**: if user code inserts an intermediate CMP widget (for example, `ComposeView { Card { BirchView { ... } } }` or a CMP wrapper around a Birch child), an ambient `ColumnScope` would leak across containers and corrupt Compose's internal `RowColumnParentData`.

Instead, `ComposeDirectRenderer` converts Birch's layout modifiers into a private parent-data node using `ModifierNodeElement` + `ParentDataModifierNode`:

```kotlin
// birch-compose/src/commonMain/kotlin/birch/compose/BirchLayout.kt (internal)
internal data class BirchChildLayoutData(
    var growWeight: Float = 0f,
    var boxAlign: Alignment2D? = null,
    var hasExplicitWidth: Boolean = false,
    var hasExplicitHeight: Boolean = false,
)
```

1. **Custom `BirchLinearLayout` (`Column` / `Row` / `ScrollableColumn`) and `BirchBoxLayout` (`Box`)** built on `androidx.compose.ui.layout.Layout` (`MeasurePolicy`):
   - Reads `measurable.parentData as? BirchChildLayoutData` directly on each direct child `Measurable`.
   - Implements Birch's exact rules: non-growing children measure first; remaining main-axis space is distributed proportionally by `growWeight` (shrinking if needed, e.g. for `ScrollableColumn` viewports); `Arrangement.SpacedBy(space, alignment)` overrides the container's `Alignment`; `Alignment.Fill` stretches children without an explicit cross-axis `SizeElement`; `Box` stacks children in z-order, stretches `growWeight > 0f` children, and anchors others via `boxAlign ?: boxAlignment`.
2. **Resolving the latent `IntrinsicSize.Min` crash from `birch-android`:**
   - Current `birch-android/BirchView.kt` (`RowMirror`) attaches `Modifier.height(IntrinsicSize.Min)` when `alignment == Alignment.Fill` and the Row height is unbounded. In Compose UI, querying `IntrinsicSize` on a subtree containing a `SubcomposeLayout` (such as `LazyColumn`, `LazyRow`, or `BoxWithConstraints` inside a `ComposeView`) throws `IllegalStateException: Asking for intrinsic measurements of SubcomposeLayout layouts is not supported`.
   - With `BirchLinearLayout`'s custom `MeasurePolicy` (subject to Compose UI's single-measure rule per `Measurable` per layout pass):
     - Measure unweighted children once with cross-axis `min = 0` (`max = constraints.maxCross`) — when `constraints.hasFixedCross` or `hasBoundedCross` is false vs true, compute the row's cross-axis extent from the measured children (`maxCross`).
     - Wait: under Compose's single-measure rule, if a child had no explicit cross-axis size and must stretch to the *tallest sibling* in an unbounded `Row(Alignment.Fill)`, re-measuring a `Placeable` is illegal. Instead:
       - If the parent gives a fixed cross-axis constraint (or the `Row` has an explicit `Modifier.height(...)`), measure `Alignment.Fill` children directly with `minHeight = targetHeight, maxHeight = targetHeight` in a single pass.
       - If the `Row` height is intrinsic/unbounded (`constraints.hasBoundedHeight == false` or `minHeight != maxHeight`) and `Alignment.Fill` needs sibling max height, query `measurable.maxIntrinsicHeight(width)` **guarded per child** (skipping any `ComposeHost` / `SubcomposeLayout` child, or catching `IllegalStateException` if an embedded CMP child subcomposes, falling back to single-pass measurement of the `Placeable` and wrapping/stretching its container background cleanly).
     - This preserves single-pass correctness while preventing `LazyColumn`/`BoxWithConstraints` inside `ComposeView` from ever crashing a Birch `Row`.

### Compile-Time Applier Safety (`@BirchComposable`) & Bridge Suppression

Define `@BirchComposable` in `birch-core`:

```kotlin
package birch.core

import androidx.compose.runtime.ComposableTargetMarker

@Retention(AnnotationRetention.BINARY)
@Target(
    AnnotationTarget.FILE,
    AnnotationTarget.FUNCTION,
    AnnotationTarget.PROPERTY_GETTER,
    AnnotationTarget.TYPE,
    AnnotationTarget.TYPE_PARAMETER,
)
@ComposableTargetMarker(description = "Birch Composable")
public annotation class BirchComposable
```

- **Annotated with `@BirchComposable`:** All 7 core widgets (`Box`, `Column`, `Row`, `ScrollableColumn`, `Text`, `Button`, `Spacer` + `BoxScope`), `ComposeView`, and all Birch host entry points (`BirchComposition`, `startBirchWeb`, `BirchKit.start`, `BirchKit.startSwiftUI`, `BirchRaylib.runWindow`, `BirchGtk.runWindow`, and `BirchView`'s `content` lambda).
- **Left unannotated (open target):** Node-less runtime utilities such as `rememberPresetTheme()`, `LocalBirchTheme`, and `birch-animation` state helpers (`animateFloatAsState`, `animateDpAsState`, `animateColorAsState`), so they remain usable in both Birch and CMP compositions.
- **Targeted suppression at the bridge:** Because `ComposeDirectRenderer` implements `@BirchComposable` methods while calling `@UiComposable` Compose UI layouts inside them, only the internal `ComposeDirectRenderer` implementation and `BirchView`'s `ComposeDirect` branch carry:
  ```kotlin
  @Suppress("COMPOSE_APPLIER_CALL_MISMATCH", "COMPOSE_APPLIER_PARAMETER_MISMATCH")
  ```
  At runtime, `if (direct != null)` returns **before** `ComposeNode<..., BirchApplier>`, so `UiApplier` is never handed a `BirchNode` and never crashes. All application code retains strict compile-time protection against mixing CMP and Birch calls without `BirchView` / `ComposeView`.

### DevTools Impact (`LocalBirchRoot` & `DevOverlay`)

In direct `UiApplier` mode, there is no `BirchRootNode` tree to walk.
- Update `LocalBirchRoot` in `birch-core/src/commonMain/kotlin/birch/core/WidgetFactory.kt` to be nullable:
  ```kotlin
  public val LocalBirchRoot: ProvidableCompositionLocal<BirchRootNode?> =
      staticCompositionLocalOf { null }
  ```
- Update `DevOverlay` (`birch-core/src/commonMain/kotlin/birch/core/devtools/DevOverlay.kt`) so when `LocalBirchRoot.current == null`:
  - `nodes` displays `"N/A (direct)"` and `prop/s` displays `"N/A (direct)"`.
  - `apply/s` and `changed/s` continue to display live metrics from `BirchDevTools` (provided the host installs `BirchDevTools.installObserver()` or relies on `BirchComposition`), matching the existing `"N/A (hosted frames)"` pattern for Android `FrameMonitor`.

---

## 2. Platform & Direction Support Matrix

| Platform / Host | Birch inside CMP (`BirchView`) | CMP inside Birch (`ComposeView`) | Re-nesting (`CMP → Birch → CMP → …`) |
|---|---|---|---|
| **Android** | **`ComposeDirect`** (direct `UiApplier`, zero mirror) | **Direct inline** inside `ComposeDirectRenderer.Host` (zero extra View/Surface) | Zero-cost recursive |
| **Desktop (JVM)** | **`ComposeDirect`** (direct `UiApplier`, zero mirror) | **Direct inline** inside `ComposeDirectRenderer.Host` | Zero-cost recursive |
| **Desktop (Kotlin/Native: `birch-raylib` / `birch-gtk`)** | N/A (CMP UI has no K/N desktop targets) | **Unsupported in-process** (use `cmpMain` vs `nativeDesktopMain` `expect`/`actual`) | N/A |
| **iOS (UIKit / SwiftUI)** | 1. **`ComposeDirect`** *(default)* — direct Skia/CMP, `LazyColumn`-safe, zero z-order glitches<br>2. **`NativeIfAvailable`** *(opt-in)* — `UIKitView` + linked `BirchComposition` | **Native host (`BirchKit`):** `ComposeUIView` (CMP 1.11+, `opaque = false`) via `UIKitHostNode` / `SwiftUIHostPeer`<br>**`BirchView(ComposeDirect)`:** Direct inline (zero extra Metal layer) | `ComposeDirect`: zero-cost<br>Native → CMP → `ComposeDirect`: 1 Metal layer |
| **Web (`wasmJs` + `js(IR)`)** | 1. **`ComposeDirect`** *(default)* — direct Skia/CMP inside `ComposeViewport`<br>2. **`NativeIfAvailable`** *(opt-in)* — `HtmlElementView` (CMP 1.11+) + linked `BirchComposition` | **Native host (`startBirchWeb`):** `ComposeViewport(el)` inside `DomHostNode` `<div class="birch-host">`<br>**`BirchView(ComposeDirect)`:** Direct inline (zero extra WebGL context) | `ComposeDirect`: zero-cost<br>Native → CMP → `ComposeDirect`: 1 WebGL context |

> **Desktop JVM vs. Kotlin/Native split:** Compose Multiplatform Desktop targets **JVM** (Skiko + AWT/Swing) and does not compile for Kotlin/Native desktop targets (`linuxX64`, `macosArm64`, `macosX64`, `mingwX64`). Conversely, `birch-raylib` and `birch-gtk` (now shipped on Linux `linuxX64`, both powered by `birch-core`'s shared `FlexLiteLayoutEngine`) target **Kotlin/Native** only. Apps targeting Desktop through CMP Desktop get full bidirectional interop via `:birch-compose`'s `jvm()` target; apps shipping native raylib/GTK4 binaries use `expect`/`actual` at the `cmpMain` / `nativeDesktopMain` boundary (see [Migration & Source-Set Playbooks](#8-migration-source-set-playbooks)).

---

## 3. Module Topology & Version Alignment

`:birch-core`, `:birch-animation`, `:birch-web`, `:birch-ios`, `:birch-raylib`, and `:birch-gtk` stay **100% free of Compose UI and Skiko** so apps without CMP interop pay zero binary/bundle overhead.

```text
                    ┌──────────────────────────────────────────┐
                    │               :birch-core                │
                    │  (Compose Runtime ONLY — all targets)    │
                    │  • @BirchComposable                      │
                    │  • BirchHostNode + WidgetFactory.host()  │
                    │  • BirchDirectRenderer SPI               │
                    │  • nullable LocalBirchRoot + DevOverlay  │
                    └────┬───────────┬────────────┬────────────┘
                         │           │            │
        ┌────────────────┤           │            ├──────────────────────┐
        ▼                ▼           ▼            ▼                      ▼
   :birch-web       :birch-ios  :birch-raylib :birch-gtk          :birch-compose (NEW)
   (js, wasmJs)     (ios*)      (K/N desktop) (K/N desktop)       (android, jvm, ios*, js, wasmJs)
   • DomHostNode    • UIKitHostNode                               ├─ commonMain:
   • .birch-embedded• BirchHostContainerView                      │   • ComposeDirectRenderer
   • scoped         • BirchKit.viewController                     │   • BirchLinearLayout / BoxLayout
     ThemeCssSync   • SwiftUIHostPeer (KIND_HOST)                 │   • BirchView / ComposeView
   • startBirchWebIn                                              │   • Theme & unit bridges
        ▲                ▲                                        ├─ androidMain / jvmMain
        └────────────────┴─── (platform source-set deps) ─────────├─ iosMain (UIKit + ComposeUIView)
                                                                  └─ webMain (DOM + ComposeViewport)
   :birch-android ──(thin compatibility facade, delegates to)──▶  :birch-compose
```

### Dependency & Version Catalog Plan (`gradle/libs.versions.toml`)

- **Bumping CMP + `composeRuntime`:** Keep `kotlin = "2.2.20"` and bump `composeMultiplatform` + `composeRuntime` together to the latest compatible **CMP `1.11.x` / `1.12.x`** release verified on Maven Central / Google Maven during Phase 1. Aligning `composeRuntime` with CMP prevents binary/ABI mismatches between `androidx.compose.runtime` and `org.jetbrains.compose.*`.
- **Explicit artifact coordinates in `:birch-compose`:** Follow CMP 1.10+ best practice by declaring explicit `org.jetbrains.compose.{ui,foundation,material3}` coordinates in `libs.versions.toml` rather than deprecated plugin shortcuts (`compose.ui`):
  ```toml
  [versions]
  composeMultiplatform = "1.12.2" # verified against Kotlin 2.2.20 in Phase 1
  composeRuntime = "..."          # aligned with CMP 1.12.2's runtime dependency

  [libraries]
  cmp-ui = { module = "org.jetbrains.compose.ui:ui", version.ref = "composeMultiplatform" }
  cmp-foundation = { module = "org.jetbrains.compose.foundation:foundation", version.ref = "composeMultiplatform" }
  cmp-material3 = { module = "org.jetbrains.compose.material3:material3", version.ref = "composeMultiplatform" }
  ```
- **Zero Skiko on Android:** On `androidTarget`, `org.jetbrains.compose.*` Gradle metadata redirects cleanly to Google's `androidx.compose.*` artifacts (`compose-bom`), adding zero Skiko native libraries to Android APKs.
- **Targets of `:birch-compose`:** `androidTarget()`, `jvm()`, `iosArm64()`, `iosX64()`, `iosSimulatorArm64()`, `js(IR) { browser() }`, `wasmJs { browser() }`, sharing `webMain` for `js` + `wasmJs`.

---

## 4. Core SPI Changes (`:birch-core`)

Beyond `@BirchComposable`, `BirchDirectRenderer`, and nullable `LocalBirchRoot`, `birch-core` gains a single toolkit-agnostic leaf node for foreign platform UI:

```kotlin
// birch-core/src/commonMain/kotlin/birch/core/Nodes.kt
/**
 * Leaf node hosting foreign/platform UI inside a Birch tree (such as a Compose
 * Multiplatform island, raw HTMLElement, UIView, or GtkWidget).
 *
 * [spec] is an opaque, snapshot-backed payload interpreted by the active
 * renderer's [BirchHostNode] subclass. `birch-core` never imports platform UI types.
 */
public abstract class BirchHostNode : BirchNode() {
    private val specProp = NodeProp<Any?>(this, null) { onUpdated() }

    public open var spec: Any?
        get() = specProp.value
        set(value) { specProp.value = value }
}
```

And in `birch-core/src/commonMain/kotlin/birch/core/WidgetFactory.kt`:

```kotlin
public interface WidgetFactory {
    // ... existing 8 widget factories ...

    /**
     * Creates a foreign host leaf node. Default implementation throws so existing
     * custom and test factories remain source-compatible until they opt in.
     */
    public fun host(): BirchHostNode =
        throw UnsupportedOperationException(
            "${this::class.simpleName ?: "WidgetFactory"} does not support BirchHostNode.",
        )
}
```

> **Bonus & Desktop Layout Integration:** `BirchHostNode` also doubles as the future foundation for raw platform escape hatches (`HtmlView`, `UIKitNativeView`, `GtkWidgetView`) with zero additional changes to `birch-core`. On native desktop renderers, `birch-core`'s shared `FlexLiteLayoutEngine` already accepts `LayoutMeasurer.measureNativeOuter(node: BirchNode)` for arbitrary `BirchNode` leaves, so a future GTK4/raylib `BirchHostNode` plugs straight into layout sizing while `GtkWidgetFactory` and `RaylibWidgetFactory` inherit `WidgetFactory.host()`'s default `UnsupportedOperationException` until opting in.

---

## 5. Public API (`:birch-compose` & `:birch-android`)

### 5.1 Calling Birch inside CMP: `BirchView`

```kotlin
package birch.compose

public enum class BirchRenderMode {
    /**
     * Emits Birch widgets directly into the enclosing CMP `UiApplier` via
     * `LocalBirchDirectRenderer` (zero mirroring, native intrinsic sizing,
     * LazyColumn-safe, zero z-order or WebGL/Metal-layer issues).
     */
    ComposeDirect,

    /**
     * Renders Birch using the platform's native renderer (`UIKitView` on iOS,
     * `HtmlElementView` on Web) driven by a linked `Composition` sharing CMP's
     * `Recomposer`. Falls back to [ComposeDirect] on Android and Desktop JVM.
     */
    NativeIfAvailable,
}

@Composable
@UiComposable
public fun BirchView(
    modifier: androidx.compose.ui.Modifier = androidx.compose.ui.Modifier,
    renderMode: BirchRenderMode = BirchRenderMode.ComposeDirect,
    theme: BirchTheme? = null,
    content: @Composable @BirchComposable () -> Unit,
)
```

**Example (embedding a Birch component inside a CMP screen):**

```kotlin
@Composable
fun ProfileScreen(state: ProfileState) {
    androidx.compose.foundation.layout.Column {
        TopAppBar(title = { androidx.compose.material3.Text("Profile") })

        // Wraps its intrinsic content height naturally inside CMP Column / LazyColumn
        BirchView(
            modifier = androidx.compose.ui.Modifier.fillMaxWidth().padding(16.dp),
            theme = MaterialTheme.colorScheme.toBirchTheme(),
        ) {
            birch.core.widgets.Column(arrangement = Arrangement.spacedBy(8.dp)) {
                birch.core.widgets.Text(state.displayName)
                birch.core.widgets.Button(onClick = state.onEdit) {
                    birch.core.widgets.Text("Edit")
                }
            }
        }
    }
}
```

### 5.2 Calling CMP inside Birch: `ComposeView`

```kotlin
package birch.compose

@Composable
@BirchComposable
public fun ComposeView(
    modifier: birch.core.ui.Modifier = birch.core.ui.Modifier,
    style: StyleSpec? = null,
    /**
     * Optional custom CompositionLocals to bridge from Birch into the CMP
     * subtree. Birch's `LocalBirchTheme` and `LocalDeviceTheme` are bridged
     * automatically without overwriting CMP's own platform locals.
     */
    locals: Array<ProvidedValue<*>> = emptyArray(),
    content: @Composable @UiComposable () -> Unit,
)
```

**Example (Material3 `DatePicker` escape hatch inside a Birch screen):**

```kotlin
@Composable
@BirchComposable
fun BookingScreen(selectedDate: MutableState<Long?>) {
    birch.core.widgets.Column(
        modifier = BirchModifier.grow(1f).padding(16.dp),
        arrangement = Arrangement.spacedBy(12.dp),
    ) {
        birch.core.widgets.Text("Choose date")

        ComposeView(modifier = BirchModifier.height(380.dp)) {
            val dateState = rememberDatePickerState(initialSelectedDateMillis = selectedDate.value)
            LaunchedEffect(dateState.selectedDateMillis) {
                selectedDate.value = dateState.selectedDateMillis
            }
            MaterialTheme(colorScheme = LocalBirchTheme.current.toMaterialColorScheme()) {
                DatePicker(state = dateState)
            }
        }

        birch.core.widgets.Button(onClick = { /* confirm */ }) {
            birch.core.widgets.Text("Confirm")
        }
    }
}
```

### 5.3 Opt-In Theme & Unit Bridge Helpers (`birch.compose`)

Following Birch's locked rule (*never silently force a Material or Birch theme*), `:birch-compose` provides opt-in converters:
- `BirchTheme.toMaterialColorScheme(isDark: Boolean = LocalDeviceTheme.current == DeviceTheme.Dark): ColorScheme` — maps `BirchPresetThemes.{Accent, Surface, OnSurface}` (or fallback surface/button tokens) to Material 3.
- `ColorScheme.toBirchTheme(radius: Dp = 12.dp): BirchTheme` — derives `BirchTheme` tokens and default `StyleKey`s from an enclosing CMP `MaterialTheme.colorScheme`.
- Public unit conversions promoted from `birch-android/Mapping.kt`: `BirchColor.toComposeColor()`, `ComposeColor.toBirchColor()`, `BirchDp.toComposeDp()`, `ComposeDp.toBirchDp()`.

### 5.4 `:birch-android` Backward Compatibility Facade

- `:birch-android` depends `api(project(":birch-compose"))`.
- `birch.android.BirchView(content)` delegates directly to `birch.compose.BirchView(modifier = Modifier.fillMaxSize(), content = content)` (or exposes an overload accepting `modifier`), preserving full-screen Activity behavior.
- `ComponentActivity.setBirchContent(content)` wraps `MaterialTheme { BirchView(Modifier.fillMaxSize(), content = content) }`.
- `birch.android.rememberDeviceTheme()` can delegate to `isSystemInDarkTheme()` (or retain the `LocalConfiguration` check on Android).

---

## 6. Per-Platform Interop Mechanics

### 6.1 Direct `UiApplier` Path (`ComposeDirect` — Android, Desktop JVM, iOS & Web Default)

```text
  CMP Tree (UiApplier)
    └── BirchView(renderMode = ComposeDirect)
          └── Box(modifier)
                └── CompositionLocalProvider(
                        LocalBirchDirectRenderer provides ComposeDirectRenderer,
                        LocalDeviceTheme provides deviceTheme,
                        LocalBirchTheme provides (theme ?: LocalBirchTheme.current),
                    ) {
                        content()   // emits directly into enclosing UiApplier!
                    }
```

- When `ComposeView` runs inside `ComposeDirect`, `ComposeDirectRenderer.Host` simply renders:
  ```kotlin
  Box(
      modifier = visualLayer(modifier, style)
          .then(style.paintModifier())
          .then(modifier.toComposeModifier()),
  ) {
      CompositionLocalProvider(*bridgedLocals) {
          content()
      }
  }
  ```
- **Nested `CMP → Birch → CMP → Birch`:** Everything remains inside **one** `UiApplier`, **one** `Recomposer`, and **one** Skia/Compose surface. Zero subcompositions, zero WebGL/Metal duplication, full `LazyColumn` and intrinsic sizing support.

### 6.2 Linked Subcomposition Pattern (`NativeIfAvailable` on iOS & Web)

When `BirchView(renderMode = BirchRenderMode.NativeIfAvailable)` runs inside CMP on iOS or Web, Birch **must** avoid creating a second `Recomposer`, a second `CADisplayLink`/`rAF` frame loop, or a second `startGlobalSnapshotNotifications`. Instead, it attaches `BirchApplier` directly to CMP's running `Recomposer` via `rememberCompositionContext()`:

```kotlin
// birch-compose/src/commonMain/kotlin/birch/compose/LinkedBirchComposition.kt (internal)
internal class LinkedBirchComposition(
    val factory: WidgetFactory,
    private val parentContext: CompositionContext,
) : RememberObserver {
    val rootNode: BirchRootNode = factory.root()
    private var composition: Composition? = null
    internal val contentState = mutableStateOf<(@Composable @BirchComposable () -> Unit)?>(null)
    internal val deviceThemeState = mutableStateOf(DeviceTheme.Light)
    internal val themeOverrideState = mutableStateOf<BirchTheme?>(null)

    fun ensureStarted() {
        if (composition != null) return
        val comp = Composition(BirchApplier(rootNode), parentContext)
        composition = comp
        comp.setContent {
            val baseLocals = arrayOf(
                LocalWidgetFactory provides factory,
                LocalBirchRoot provides rootNode,
                LocalDeviceTheme provides deviceThemeState.value,
            )
            val theme = themeOverrideState.value
            val allLocals = if (theme != null) {
                baseLocals + (LocalBirchTheme provides theme)
            } else {
                baseLocals
            }
            CompositionLocalProvider(*allLocals) {
                contentState.value?.invoke()
            }
        }
    }

    override fun onRemembered() = ensureStarted()
    override fun onForgotten() = dispose()
    override fun onAbandoned() = dispose()

    fun dispose() {
        composition?.dispose()
        composition = null
        rootNode.clearChildren()
    }
}
```

- **Lockstep frames:** Birch node mutations and CMP UI draw happen in the same `Recomposer` frame.
- **Inherited frame clock:** `birch-animation`'s `Animatable` automatically uses CMP's `MonotonicFrameClock` from `parentContext`.
- **Safe cancellation:** `RememberObserver.onAbandoned()` guarantees teardown even if CMP cancels an in-flight composition.

### 6.3 Web Native Interop (`:birch-web` + `:birch-compose:webMain`)

#### A. CMP inside Native Birch (`ComposeView` on `startBirchWeb`)
1. **Core `:birch-web` additions:**
   - Add `DomHostNode : BirchHostNode(), DomWidgetNode` owning a `<div class="birch-host">` peer, plus a lightweight SPI interface `DomHostDelegate` (`mount(el, node)`, `update(el, node)`, `unmount(el, node)`).
   - `ComposeView` checks `LocalWidgetFactory.current`: when hosted natively (`DomWidgetFactory`), it packages a `ComposeWebHostPayload` (`content`, `bridgedLocals`, `DomHostDelegate` factory) into `BirchHostNode.spec`.
2. **Single `ComposeViewport` mount with reactive `MutableState`:**
   - In `mount()`, `:birch-compose:webMain` creates `activeContent: MutableState<(@Composable () -> Unit)?>` and calls `ComposeViewport(el)` **once** per node instance. Subsequent Birch recompositions only mutate `activeContent.value` / `bridgedLocalsState.value`, never tearing down or recreating the viewport.
3. **Sizing contract:**
   - **Constrained (recommended):** When Birch `Modifier` supplies `SizeElement(height)` or `GrowElement`, CSS sets the host `<div>` dimensions and `ComposeViewport` fills `100% × 100%`.
   - **Wrap-content fallback:** When height is unspecified and `grow == 0`, apply a bootstrap `min-height: 1px` on `el` (so WebGL initializes a non-zero canvas), measure CMP content height via `Layout` / `onSizeChanged`, and sync the pixel height back to `el.style.height` behind an equality/epsilon guard to prevent `ResizeObserver` feedback loops.
4. **Teardown & WebGL leak mitigation (critical CMP Web caveat):**
   - `ComposeViewport` in CMP returns `Unit` (no public `dispose()` API) and attaches global `window` listeners (`resize`, `focus`, `visibilitychange`, etc.) while allocating a WebGL context on `<canvas>`.
   - Mitigation strategy in `ComposeWebHostDelegate.unmount()`:
     1. Immediately set `activeContent.value = null` so all CMP `DisposableEffect.onDispose` blocks and coroutines terminate cleanly.
     2. Locate the child `<canvas>` and invoke the browser's `WEBGL_lose_context?.loseContext()` extension (unless pooled) before removing `el`, freeing GPU memory so repeated screen switches don't exhaust the browser's hard **8–16 WebGL context limit**.
     3. Optional small viewport pool (size 1–2) for SPA tab/route switches to reuse an existing `ComposeViewport` instead of leaking `window` listeners over time.
     4. Emit a `BirchDevTools` warning in debug builds when more than **4** native `ComposeViewport` islands are simultaneously mounted on a page.

#### B. Native Birch inside CMP Web (`BirchView(renderMode = NativeIfAvailable)`)
- Uses CMP's `HtmlElementView` (`androidx.compose.ui.viewinterop.HtmlElementView`, introduced as `WebElementView` in 1.9 and renamed to `HtmlElementView` in 1.11+) paired with `LinkedBirchComposition(DomWidgetFactory(host = div), parentContext)`.
- **Required `:birch-web` CSS & theme isolation fixes (currently unsafe for embedding in `BirchWeb.kt`):**
  1. Add `.birch-root.birch-embedded { height: 100%; width: 100%; }` so embedded Birch roots do **not** apply `height: 100vh` (`birch-web/src/commonMain/kotlin/birch/web/BirchWeb.kt:88`).
  2. Introduce `startBirchWebIn(hostElement: HTMLElement, injectGlobalBodyStyles: Boolean = false, ...)` and skip injecting global `body { margin: 0; background: ... }` rules in embedded mode.
  3. Scope `ThemeCssSync` (`BirchWeb.kt:118`) to write `--birch-*` CSS variables onto the **root host element** (`hostElement.style.setProperty`) instead of `document.documentElement` (`:root`) when embedded, preventing multiple Birch islands with different themes from clobbering each other.

### 6.4 iOS Native Interop (`:birch-ios` + `birch-swiftui` + `:birch-compose:iosMain`)

#### A. CMP inside Native Birch (`ComposeView` on `BirchKit.start` / `startSwiftUI`)
1. **Core `:birch-ios` additions:**
   - `UIKitHostNode : BirchHostNode(), UIKitPeer` backed by `BirchHostContainerView : UIView`:
     - **Automatic `UIViewController` discovery:** Overrides `didMoveToWindow()` / `willMoveToWindow(newWindow)` to walk the `nextResponder` chain up to the enclosing `UIViewController`, calling `addChildViewController` / `didMoveToParentViewController` on attach and `willMoveToParentViewController(null)` / `removeFromParentViewController()` on detach (necessary whenever CMP uses `ComposeUIViewController` for `LocalLifecycleOwner` and rotation events).
     - **Intrinsic sizing support:** Overrides `intrinsicContentSize` and calls `invalidateIntrinsicContentSize()` from `updateMeasuredSize(widthPt, heightPt)` so `UIStackView` can wrap unconstrained CMP content.
   - Add `BirchKit.viewController(content)` alongside `BirchKit.start(content)` so iOS apps hosting Birch as a screen get immediate parent `UIViewController` containment.
   - In `birch-swiftui` (`SwiftUINode` + `birch-swiftui/Sources/BirchSwiftUI.swift`): add `SwiftUINode.KIND_HOST` carrying optional `hostView: UIView?` / `hostController: UIViewController?`, bridged in Swift via a minimal `UIViewRepresentable` / `UIViewControllerRepresentable`.
2. **CMP surface creation (`:birch-compose:iosMain`):**
   - Prefer **`ComposeUIView`** (promoted stable in newer CMP cycles alongside our CMP version bump) configured with `opaque = false` and `backgroundColor = UIColor.clearColor` for lightweight inline CMP islands without view-controller hierarchy overhead, falling back to `ComposeUIViewController(configure = { opaque = false })` when full `UIViewController` lifecycle hosting is needed.
   - Drive content via `MutableState` (`activeContent`), and set `activeContent.value = null` + remove view/VC in `onRemoved()` so Skia/Metal surfaces are released immediately.
   - **Info.plist requirement:** Document that iOS apps using CMP inside Birch must include `CADisableMinimumFrameDurationOnPhone = true` in `Info.plist` (or opt out via CMP configuration if strictly needed for dev tools).

#### B. Native Birch inside CMP iOS (`BirchView(renderMode = NativeIfAvailable)`)
- Uses CMP's `UIKitView(factory = { holder.rootNode.view }, onRelease = { holder.dispose() })` driven by `LinkedBirchComposition(UIKitWidgetFactory(), parentContext)`.
- Document `UIKitInteropProperties(interactionMode = UIKitInteropInteractionMode.NonCooperative)` when embedding interactive Birch controls (buttons, scrollables) inside CMP scroll containers so touch events aren't delayed by CMP's cooperative gesture recognizer.

---

## 7. State, `CompositionLocal`, Theming & Performance Guardrails

### Reactive State Sharing
Because Birch and CMP both run on `androidx.compose.runtime`, `mutableStateOf`, `derivedStateOf`, `SnapshotStateList`, and shared state holders/ViewModels work **directly across every boundary with zero serialization or copying**. When both a standalone `BirchComposition` and an embedded CMP `ComposeViewport` / `ComposeUIView` register global write observers, `Snapshot.sendApplyNotifications()` safely notifies both compositions on their next frame.

### `CompositionLocal` Bridging Rules

> **Critical Warning:** Never call `CompositionLocalProvider(currentCompositionLocalContext)` when bridging into an independent CMP root (`ComposeViewport`, `ComposeUIView`, `ComposeUIViewController`). In Compose Runtime, providing a `CompositionLocalContext` **replaces** the entire `PersistentCompositionLocalMap` rather than merging keys, which wipes out CMP's platform locals (`LocalDensity`, `LocalLayoutDirection`, `LocalLifecycleOwner`, `LocalSoftwareKeyboardController`).

| Boundary | Bridged Automatically | Opt-In Mechanism | Pitfall Prevented |
|---|---|---|---|
| **CMP → Birch (`BirchView`)** | **All** CMP `CompositionLocal`s (via `ComposeDirect` or `rememberCompositionContext()`), plus `isSystemInDarkTheme()` → `LocalDeviceTheme` | Optional `theme: BirchTheme?` parameter | Zero stale locals; zero duplicate `Recomposer` |
| **Birch → CMP (`ComposeView`)** | Individual `ProvidedValue`s: `LocalBirchTheme`, `LocalDeviceTheme`, `LocalBirchRoot`, `LocalWidgetFactory` | Caller-supplied `locals: Array<ProvidedValue<*>>` | Preserves CMP's `LocalDensity` and `LocalLifecycleOwner` intact |

### Performance, Bundle Size & Developer Ergonomics Guardrails
1. **Treat native `ComposeView` as an island, not a list row:** On native Web (`ComposeViewport` → browser WebGL cap of 8–16) and native iOS (`ComposeUIView` / `ComposeUIViewController` → Metal layer allocation), place **one** `ComposeView` around a complex section or screen, never inside each row of a `ScrollableColumn` or loop. (Inside `BirchView(ComposeDirect)`, `ComposeView` inlines directly with zero extra surface.)
2. **Prefer bounded sizing on `ComposeView`:** Supply `BirchModifier.height(...)` or `BirchModifier.grow(1f)` whenever possible to avoid 1-frame wrap-content relayout jumps on Web/iOS.
3. **Web bundle-size tradeoff:** Pure `:birch-web` compiles to ~465 KB JS. Depending on `:birch-compose` adds Skiko Web (~2–4 MB Wasm/JS) to the app bundle during migration; keeping `:birch-compose` strictly opt-in means apps reclaim the tiny pure-DOM bundle as soon as the last `ComposeView` is removed.
4. **Font scaling (`Dp` vs `Sp`):** Birch `TextStyle.fontSize` uses `Dp` (mapped to `.sp` in `ComposeDirectRenderer`, matching `birch-android`), so accessibility font scaling affects `ComposeDirect` text on Android/iOS while native DOM/UIKit match their native platform behavior.
5. **Naming collision ergonomics:** Both Birch and CMP define `Modifier`, `Column`, `Row`, `Box`, `Text`, `Button`, `Spacer`, `Color`, and `Dp`. Mixed files should alias one side consistently (`import birch.core.ui.Modifier as BirchModifier`, `import birch.core.widgets.Column as BirchColumn`, or keep Birch and CMP screens in separate files with thin boundary wrappers).

---

## 8. Migration & Source-Set Playbooks

### Playbook A: Incremental CMP → Birch Migration (Android, iOS, Desktop JVM, Web)
Every target supports `:birch-compose`, so the entire migration happens in `commonMain`:
1. Add `implementation(project(":birch-core"))` and `implementation(project(":birch-compose"))` to shared `commonMain`.
2. **Bottom-up widgets:** Rewrite individual cards/components in Birch and drop them into existing CMP screens via `BirchView(modifier = ..., theme = MaterialTheme.colorScheme.toBirchTheme()) { ... }`.
3. **Screen flips with escape hatches:** Flip whole screens to Birch, wrapping any missing CMP widgets (`DatePicker`, rich `TextField`, `LazyVerticalGrid`) in `ComposeView { ... }`.
4. **Host flip:** Switch entry points from `ComposeViewport` / `ComposeUIViewController` / `setContent` to `startBirchWeb` / `BirchKit.viewController` / `setBirchContent` — existing `ComposeView` islands keep running natively.
5. **Cleanup:** Replace remaining `ComposeView` islands as Birch matures, drop `:birch-compose` (reclaiming Skiko Wasm/binary size), and optionally add `:birch-raylib` / `:birch-gtk` for native desktop builds.

### Playbook B: Birch-First App With Native Desktop (`birch-raylib` / `birch-gtk`) + CMP Escape Hatches
Using a custom `applyHierarchyTemplate` (matching `samples/birch/app/build.gradle.kts`, alongside standalone native desktop shells such as `samples/birch/gtk`):
- **`commonMain`:** Pure Birch UI across all targets (no CMP dependency).
- **`cmpMain` (`android`, `ios*`, `js`, `wasmJs`, optional `jvm`):** Depends on `:birch-compose`; provides `actual` implementations backed by `ComposeView { ... }` for widgets not yet implemented in Birch.
- **`nativeDesktopMain` (`linuxX64`, `macos*`, `mingwX64`):** Provides native Birch / raylib `NodePainter` / GTK4 `actual` implementations consumed by `samples/birch/app` and `samples/birch/gtk`.

---

## 9. Phased Implementation & Verification Roadmap

| Phase | Scope | Verification |
|---|---|---|
| **Phase 1: Core SPI & Direct `UiApplier` (`:birch-core`, `:birch-compose`, `:birch-android`)** | Bump CMP + `composeRuntime` in `libs.versions.toml`; add `@BirchComposable`, `BirchHostNode` + `WidgetFactory.host()`, `BirchDirectRenderer` + `LocalBirchDirectRenderer`, nullable `LocalBirchRoot` + `DevOverlay` updates in `:birch-core`. Create `:birch-compose` (`androidTarget`, `jvm`, `ios*`, `js`, `wasmJs`) with `ComposeDirectRenderer`, `BirchChildLayoutData`, `BirchLinearLayout`, `BirchBoxLayout`, `BirchView`, `ComposeView`, theme/unit bridges. Refactor `:birch-android` to thin facade. | `:birch-core` common/JVM tests (`TreeCompositionTest` regression, `@BirchComposable` check, `BirchHostNode`); `:birch-compose` JVM/Android Compose UI tests covering nesting (`CMP → Birch → CMP → Birch`), shared `mutableStateOf`, `SubcomposeLayout` (`LazyColumn`) inside `Row(Alignment.Fill)` (no `IntrinsicSize` crash), `RememberObserver` disposal, `DevOverlay` direct mode. |
| **Phase 2: Native Web Interop (`:birch-web`, `:birch-compose:webMain`)** | Add `DomHostNode` + `DomHostDelegate`, `.birch-root.birch-embedded` CSS, `startBirchWebIn`, and root-scoped `ThemeCssSync` in `:birch-web`. Implement `ComposeWebHostDelegate` (`ComposeViewport(el)` + reactive `MutableState` + `WEBGL_lose_context` cleanup + wrap-content sizing) and `BirchView(NativeIfAvailable)` via `HtmlElementView` + `LinkedBirchComposition`. | Compile `:birch-web` and `:birch-compose` for both `wasmJs` and `js(IR)`; unit/jsdom tests for `.birch-embedded` CSS, scoped theme variables, and unmount disposal; browser E2E smoke test of both directions. |
| **Phase 3: Native iOS Interop (`:birch-ios`, `birch-swiftui`, `:birch-compose:iosMain`)** | Add `UIKitHostNode`, `BirchHostContainerView` (responder-chain VC discovery + `intrinsicContentSize`), `BirchKit.viewController`, and `SwiftUINode.KIND_HOST` + `BirchSwiftUI.swift` host representable. Implement `ComposeUIView`/`ComposeUIViewController` bridge for `ComposeView` and `UIKitView` + `LinkedBirchComposition` for `BirchView(NativeIfAvailable)`. | Compile `:birch-ios` and `:birch-compose` `iosSimulatorArm64`/`iosArm64`/`iosX64` klibs + framework link check; verify Xcode `BirchExample` framework build (runtime visual/touch verification on macOS simulator when available). |
| **Phase 4: Samples & User Documentation** | Add bidirectional interop showcase under `samples/showcase/interop/` (`:samples:showcase:interop:app` + `:samples:showcase:interop:android`) showing Material 3 widgets in `ComposeView`, `BirchView` islands in CMP, and Material 3 escape-hatch grids/inputs while keeping `:samples:birch:app` pure Birch (`Counter`, `Animation`, `Layout`, `Scroll`); publish user-facing `docs/interop/compose-multiplatform.md` with migration guide and caveats. | Full Gradle compile + test sweep across all modules (including `:birch-gtk` / `:samples:birch:gtk`) + MkDocs doc build check. |

---

## Key files & symbols (current post-PR #42 locations)

- `birch-core/src/commonMain/kotlin/birch/core/WidgetFactory.kt` — `WidgetFactory` (20 node factories including `host()`), `LocalWidgetFactory`, `LocalBirchRoot`
- `birch-core/src/commonMain/kotlin/birch/core/BirchDirectRenderer.kt` — `BirchDirectRenderer` & `LocalBirchDirectRenderer`
- `birch-core/src/commonMain/kotlin/birch/core/Nodes.kt` — Plain equality-guarded widget node contracts (including `BirchHostNode`; `NodeProp` removed in `PR #42`)
- `birch-core/src/commonMain/kotlin/birch/core/widgets/Widgets.kt` — Core `@Composable` widgets (`Box`, `Column`, `Row`, `FlowRow`, `FlowColumn`, `Layout`, `ScrollableLayout`, `ScrollableColumn`, `Text`, `Button`, `Switch`, `Checkbox`, `RadioButton`, `Spacer`, `Image`, `Host`)
- `birch-core/src/commonMain/kotlin/birch/core/layout/FlexLiteLayout.kt` — Shared `FlexLiteLayoutEngine` and `LayoutMeasurer` (used by `birch-raylib` and `birch-gtk`)
- `birch-core/src/commonMain/kotlin/birch/core/devtools/DevOverlay.kt` — `DevOverlay` reading nullable `LocalBirchRoot`
- `birch-compose/src/commonMain/kotlin/birch/compose/ComposeDirectRenderer.kt` — Direct `UiApplier` renderer shared across Android, JVM, iOS, and Web
- `birch-compose/src/commonMain/kotlin/birch/compose/Mapping.kt` — Compose UI style/modifier mappings (`paintModifier`, `visualLayer`, `toComposeTextStyle`)
- `birch-android/src/main/kotlin/birch/android/BirchView.kt` — Thin compatibility facade delegating `BirchView` and `setBirchContent` to `:birch-compose`
- `birch-web/src/commonMain/kotlin/birch/web/BirchWeb.kt` — `startBirchWeb`, `startBirchWebIn`, base CSS injection, `ThemeCssSync`
- `birch-web/src/commonMain/kotlin/birch/web/DomRenderer.kt` — `DomWidgetFactory`, `DomHostNode`, DOM peers
- `birch-raylib/src/nativeMain/kotlin/birch/raylib/BirchRaylibHost.kt` — `BirchRaylib.runWindow` (`@BirchComposable` entry point)
- `birch-gtk/src/nativeMain/kotlin/birch/gtk/BirchGtkHost.kt` — `BirchGtk.runWindow` (`@BirchComposable` entry point)
- `birch-gtk/src/nativeMain/kotlin/birch/gtk/GtkNodes.kt` — `GtkWidgetFactory` (implements `host()`, `image()`, `layout()`, overlays, and controls)
- `birch-ios/src/iosMain/kotlin/birch/ios/BirchKit.kt` — `BirchKit.start`, `BirchKit.viewController`, `BirchKit.startSwiftUI`, `BirchKitHost`
- `birch-ios/src/iosMain/kotlin/birch/ios/Renderer.kt` — `UIKitWidgetFactory`, `UIKitPeer`, UIKit node peers (including `UIKitHostNode`)
- `birch-swiftui/Sources/BirchSwiftUI.swift` — `BirchSwiftUIBridge`, `BirchNodeModel`, `BirchNodeView`
- `docs/plans/roadmap.md` — Overall roadmap and locked architectural decisions
