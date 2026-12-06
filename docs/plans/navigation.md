# Multiplatform Navigation Plan (`birch-decompose` & `birch-navigation3`)

> **Status: Planned** (design proposal; dual-backend architecture validated via prototype across Linux `GTK4`/`raylib`, Android, and Web `js`/`wasmJs`).
> **Priority: P3.6 — Planned (Opt-In Modules + Lightweight Host Back/Lifecycle SPI)** | **Complexity: Medium–High** | **Late-Change Risk: Low–Medium (Layer 0 Host SPI) / Low (Opt-In Modules)** — see [Roadmap Prioritization](roadmap.md#plan-prioritization).

Birch's core stays **strictly navigation-agnostic** (honoring brownfield host ownership in [Native Interop](native-interop.md)). Instead of baking a mandatory router into `:birch-core` or rebuilding saved-state scoping and deep-link matchers from scratch, Birch will expose a tiny **host back-dispatch and lifecycle SPI (Layer 0)** across its renderers and ship two **first-class, zero-Skia opt-in navigation modules**:

1. **`:birch-decompose`** — Pure `compose-runtime` + host-lifecycle adapter over **Decompose Core (`3.6.2`)** & **Essenty (`2.7.1`)**, built *without* `extensions-compose` (which pulls in Compose Multiplatform UI / Skia and lacks `linuxX64`).
2. **`:birch-navigation3`** — Pure-Birch `BirchNavDisplay`, `BirchSceneStrategy`, `NavigationEvent` host back bridge, and Web URL sync built over **AndroidX Navigation 3 Runtime (`androidx.navigation3:navigation3-runtime:1.2.2`)**, built *without* `navigation3-ui` (which depends on Compose UI / Skia) and covering **100% of Birch targets including `mingwX64`**.

Both libraries were compiled and verified directly on Linux (`linuxX64`), Android, JVM, Web (`js` IR), and WebAssembly (`wasmJs`) with Kotlin `2.3.20` and Compose Runtime `1.11.2`.

---

## Why Support Both Decompose and AndroidX Navigation 3?

### Honest Assessment: Decompose Is Better Configured Out of the Box

For a non-Compose-UI multiplatform toolkit like Birch, **Decompose Core + Essenty is objectively more complete out of the box** than `androidx.navigation3:navigation3-runtime`:

- **Decompose Core ships the whole navigation & component architecture without Compose UI:** `ChildStack`, `ChildSlot`, `ChildPages`, `ChildPanels`, Essenty `Lifecycle`, `StateKeeper`, `InstanceKeeper`, `BackHandler`, and two-way browser history (`WebNavigation` / `StackWebNavigation` / `WebHistoryNavigation` in `webMain`) all live in core `com.arkivanov.decompose:decompose` with **zero Compose UI or Skia**. On `linuxX64`, its `Lock` uses POSIX `pthread_mutex_t` (`PTHREAD_MUTEX_RECURSIVE`) with a `createCleaner` destructor and a no-op main-thread check — it runs natively inside GTK4's GLib loop and raylib's game loop immediately. Reaching full Birch support only requires ~150–250 LOC of `Value<T>` observation, animated Birch containers, and host lifecycle/back/hash glue.
- **Navigation 3 deliberately splits headless runtime from UI (`navigation3-ui`):** Only `androidx.navigation3:navigation3-runtime` (and `androidx.navigationevent:navigationevent`, `androidx.savedstate`, `androidx.compose.runtime:runtime-saveable`) is Compose-UI-free. Both `androidx.navigation3:navigation3-ui` (Android + JVM/Linux stubs) and `org.jetbrains.androidx.navigation3:navigation3-ui` (Compose Multiplatform UI / Skia, omitting `linuxX64` and `mingwX64`) are unusable in pure Birch. Consequently, `navigation3-runtime` does not include `NavDisplay`, scenes/panes, predictive-back UI dispatchers, or Web `window.history` sync — Birch must supply those layers itself to match Decompose's out-of-the-box ergonomics.

### Why `:birch-navigation3` Is Still Essential Alongside `:birch-decompose`

| Capability / Constraint | **`:birch-decompose`** (`decompose:3.6.2`) | **`:birch-navigation3`** (`navigation3-runtime:1.2.2`) |
|---|---|---|
| **Targets covered** | `android`, `jvm`, `js(IR)`, `wasmJs`, `iosArm64`, `iosSimulatorArm64`, `macosArm64`, `linuxX64`, `linuxArm64` | **All Birch targets — including `mingwX64` (Windows Native)** |
| **Zero Compose UI / Skia** | Yes (skips `extensions-compose`) | Yes (skips `navigation3-ui`) |
| **Linux Native (`linuxX64`)** | Yes (`pthread_mutex_t` + `createCleaner`) | Yes (pure Kotlin + `kotlinx.serialization`) |
| **Windows Native (`mingwX64`)** | **No** (not published by Decompose or Essenty `2.7.1`) | **Yes** (all transitive runtime artifacts publish `mingwX64`) |
| **Built-in Web URL history** | Yes (`WebNavigation` / `WebHistoryNavigation` in `decompose-js`/`wasm-js`) | No — Birch provides `Nav3WebHistorySync` + KMP `DeepLinkMatcher` |
| **Built-in navigation primitives** | Stack, Slot (modals), Pages, Multi-pane Panels | User-owned `NavBackStack` (`SnapshotStateList`) + Birch `BirchSceneStrategy` |
| **State & lifecycle model** | Component tree + Essenty `Lifecycle` / `StateKeeper` / `InstanceKeeper` | Composable-first `rememberSaveable` (`SaveableStateHolderNavEntryDecorator`) + optional `ViewModel` |
| **Brownfield native screen hosts** | Excellent — components can drive SwiftUI/UIKit/GTK screens outside Compose | Compose-only inside `BirchNavDisplay` (or CMP `NavDisplay`) |
| **`:birch-compose` interop** | Same component instance shared across Birch & `ComposeView` UI | Same `NavBackStack<NavKey>` shared between `BirchNavDisplay` & CMP `NavDisplay` |
| **Testing ergonomics** | Pure Kotlin unit tests (no Compose composition required) | Compose `BirchComposition` / `NavBackStack` tests |

### Ecosystem Alternatives Evaluated (Rejected)

| Alternative (Verified Artifact) | Why Rejected for Birch Core / Official Adapters |
|---|---|
| **Decompose `extensions-compose:3.6.2`** | Depends on `org.jetbrains.compose.foundation:foundation` (Skia/Compose UI); omits `linuxX64` & `mingwX64`. |
| **JetBrains `navigation3-ui:1.2.0` / AndroidX `navigation3-ui`** | Depends on `compose.ui` / `compose.animation`; omits `linuxX64` & `mingwX64` (AndroidX ships stubs only). |
| **Slack Circuit (`0.39.0`)** | `circuit-runtime` targets `linuxX64`/`mingwX64`, but `circuit-backstack` and `circuit-foundation` hard-depend on `org.jetbrains.compose.ui:ui` and drop `linuxX64`/`mingwX64` (plus Kotlin `2.4.20`). |
| **Voyager (`2.2.21-1.10.3`)** | Depends on `org.jetbrains.compose.runtime` + `runtime-saveable`, but omits `linuxX64` and `mingwX64`. |
| **JetBrains Navigation 2 (`navigation-compose:2.10.0`)** | Hard-depends on `compose.ui` / `foundation` / `animation`; omits `linuxX64` & `mingwX64`; superseded by Nav3. |
| **PreCompose (`1.7.0-alpha03`) / Appyx (`2.0.1`)** | Hard-depend on Compose UI / Foundation / Material; omit `linuxX64` & `mingwX64`; lagging Kotlin versions (`2.0.20` / `1.9.23`). |
| **Heavy Custom Birch Router from Scratch** | Rebuilding per-entry `SaveableStateHolder` scoping, `onPop` cleanup coordinated with exit animations, deep-link URI decoding, result buses, and predictive back duplicates what `navigation3-runtime` and `decompose` already solve and maintain. |

### User Selection Guide

- **Choose `:birch-decompose`** when you want structured component architecture, non-Compose unit testing, multi-slot/panel/pager navigation (`ChildSlot`, `ChildPanels`, `ChildPages`), built-in two-way Web history, or brownfield integration where some routes render native SwiftUI/UIKit/GTK UI — and you do not target `mingwX64`.
- **Choose `:birch-navigation3`** when you want idiomatic Compose-first `SnapshotStateList` navigation (`NavBackStack`, `rememberSaveable`, optional `ViewModel`), **Windows Native (`mingwX64`) support**, or shared back-stack interop with Jetpack Compose / CMP via `:birch-compose`.
- **Use a plain `mutableStateListOf<Route>()`** (zero dependencies) for small apps and prototypes that do not need saved-state scoping, nested lifecycles, or browser history sync.

---

## Architecture Overview & Module Boundaries

The guiding boundary rule is **shared host plumbing once in Layer 0, zero navigation opinions in `:birch-core`, and zero Compose UI / Skia in either navigation adapter**:

```text
                       ┌────────────────────────────────────────────────────┐
                       │                 Application Code                   │
                       │  Option A: :birch-decompose  │  Option B: :birch-navigation3
                       │  • BirchChildStack / Slot    │  • BirchNavDisplay / Scenes
                       │  • ChildPages / ChildPanels  │  • SaveableState / ResultBus
                       │  • WebHistoryNavigation      │  • Nav3WebHistorySync / DeepLinks
                       └──────────────┬───────────────┴──────────────┬──────┘
                                      │                              │
                       ┌──────────────▼──────────────────────────────▼──────┐
                       │   Layer 0: Host Back & Lifecycle SPI (:birch-core) │
                       │   • BirchBackDispatcher / LocalBirchBackDispatcher │
                       │   • BirchLifecycleOwner / LocalBirchLifecycle      │
                       │   • Full-bounds screen transitions (:birch-animation)
                       └──────────────┬─────────────────────────────────────┘
                                      │ wired by every platform host
     ┌────────────────┬───────────────┼───────────────┬────────────────┬────────────────┐
     ▼                ▼               ▼               ▼                ▼                ▼
:birch-android   :birch-gtk     :birch-raylib    :birch-web       :birch-ios    :birch-compose
(OnBackPressed   (GtkEventCtrl  (SetExitKey(0)   (popstate/hash   (UIApplication (BackHandler /
 + Lifecycle)     + map/unmap)   + focus/Escape)  + visibility)    + VC lifecycle) NavigationEvent)
```

### Module Breakdown

| Module | Targets | Key Dependencies | Purpose |
|---|---|---|---|
| **`:birch-core`** (Layer 0 additions) | All Birch targets (`android`, `jvm`, `js`, `wasmJs`, `ios*`, `macosArm64`, `linuxX64`, `mingwX64`) | `compose.runtime`, `coroutines.core` | `BirchBackDispatcher`, `BirchBackEvent`, `LocalBirchBackDispatcher`, `BirchLifecycleState`, `BirchLifecycleOwner`, `LocalBirchLifecycle`. |
| **`:birch-animation`** (Transition fix) | All Birch targets | `:birch-core` | Full-bounds `fillMaxSize` / `grow(1f)` option on `Crossfade` & `AnimatedVisibility`, plus future slide/predictive transitions once `Modifier.offset` lands. |
| **`:birch-decompose`** | `android`, `jvm`, `js(IR)`, `wasmJs`, `ios*`, `macosArm64`, `linuxX64` *(excludes `mingwX64`)* | `:birch-core`, `:birch-animation`, `decompose:3.6.2`, `essenty:2.7.1`, `kotlinx-serialization-core` | Pure-Compose-Runtime `Value<T>.subscribeAsState()`, `BirchChildStack`, `BirchChildSlot`, `BirchChildPages`, `BirchChildPanels`, host context bridges, and hash/history Web router glue. |
| **`:birch-navigation3`** | **All Birch targets (including `mingwX64`)** | `:birch-core`, `:birch-animation`, `navigation3-runtime:1.2.2`, `navigationevent:1.2.0`, `compose.runtime.saveable`, `kotlinx-serialization-core` | `BirchNavDisplay`, `BirchScene` / `BirchSceneStrategy`, `BirchNavBackBridge`, `Nav3WebHistorySync`, and JS/native `NavKey` helpers. |
| **`:birch-navigation3-viewmodel`** *(optional)* | **All Birch targets (including `mingwX64`)** | `:birch-navigation3`, `androidx.lifecycle:lifecycle-viewmodel-navigation3` | Optional `rememberViewModelStoreNavEntryDecorator()` re-export & lifecycle owner wiring for ViewModel-based Nav3 screens. |

---

## Layer 0: Shared Host Back, Lifecycle & Transition SPI

### 1. Unified `BirchBackDispatcher` (Superseding `:birch-interop`'s `BackHandlerRegistry`)

Today [`BackHandlerRegistry`](../../birch-interop/src/commonMain/kotlin/birch/interop/BirchScreenController.kt) lives inside `:birch-interop` and only wires embedded `BirchScreen` hosts (`BirchScreenHandle.dispatchBack()`). Standalone apps (`BirchGtk.runWindow`, `BirchRaylib.runWindow`, `startBirchWeb`, `BirchKit.start`) have no back-dispatch contract.

Moving the back registry into `:birch-core` prevents duplicate back-stack conflicts between `BirchScreenScope.BackHandler`, `:birch-decompose`, and `:birch-navigation3`:

```kotlin
// birch-core (commonMain)

@Immutable
public data class BirchBackEvent(
    public val progress: Float = 0f,
    public val touchX: Float = 0f,
    public val touchY: Float = 0f,
    public val swipeEdge: SwipeEdge = SwipeEdge.Left,
) {
    public enum class SwipeEdge { Left, Right, None }
}

public interface BirchBackCallback {
    public val isEnabled: Boolean
    public fun onBackStarted(event: BirchBackEvent) {}
    public fun onBackProgressed(event: BirchBackEvent) {}
    public fun onBackCancelled() {}
    public fun onBackCompleted()
}

public class BirchBackDispatcher {
    /** Snapshot-observed flag for Android OnBackPressedCallback / host gating. */
    public val hasEnabledCallbacks: Boolean

    public fun register(callback: BirchBackCallback): () -> Unit
    public fun dispatchBack(): Boolean

    // Predictive gesture forwarding (used by Android BackEventCompat & future iOS/Web swipes)
    public fun startPredictiveBack(event: BirchBackEvent): Boolean
    public fun progressPredictiveBack(event: BirchBackEvent)
    public fun cancelPredictiveBack()
    public fun completePredictiveBack(): Boolean
}

public val LocalBirchBackDispatcher: ProvidableCompositionLocal<BirchBackDispatcher?> =
    staticCompositionLocalOf { null }

@Composable
public fun BirchBackHandler(enabled: Boolean = true, onBack: () -> Unit)
```

- **`:birch-interop` compatibility:** [`BackHandlerRegistry`](../../birch-interop/src/commonMain/kotlin/birch/interop/BirchScreenController.kt) delegates to `BirchBackDispatcher`, and [`BirchScreenScopeImpl`](../../birch-interop/src/commonMain/kotlin/birch/interop/BirchScreenController.kt) provides `LocalBirchBackDispatcher` inside `BirchScreenState.Render` so Decompose/Nav3 screens mounted inside an embedded [`BirchScreen`](../../birch-interop/src/commonMain/kotlin/birch/interop/BirchScreen.kt) automatically receive `BirchScreenHandle.dispatchBack()` events!

### 2. Minimal `BirchLifecycleOwner` (`:birch-core`)

Both Essenty `LifecycleRegistry` and AndroidX `LifecycleRegistry` need host foreground/background/destruction signals to pause background timers/flows and tear down retained state cleanly:

```kotlin
// birch-core (commonMain)

public enum class BirchLifecycleState {
    Initialized,
    Created,
    Started,
    Resumed,
    Destroyed,
}

public interface BirchLifecycleOwner {
    public val state: BirchLifecycleState
    public fun subscribe(listener: (BirchLifecycleState) -> Unit): () -> Unit
}

public val LocalBirchLifecycle: ProvidableCompositionLocal<BirchLifecycleOwner?> =
    staticCompositionLocalOf { null }
```

### 3. Platform Host Wiring Matrix

| Host / Module | Back Event Integration | Lifecycle Integration |
|---|---|---|
| **Android** ([`birch-android`](../../birch-android/src/main/kotlin/birch/android/BirchView.kt), [`birch-compose`](../../birch-compose/src/commonMain/kotlin/birch/compose/BirchScreenView.kt)) | Bridge `LocalOnBackPressedDispatcherOwner` + `PredictiveBackHandler` (`BackEventCompat`) into `BirchBackDispatcher`. | Bridge `LocalLifecycleOwner` (`androidx.lifecycle.Lifecycle.Event`) into `BirchLifecycleOwner`. `rememberSaveable` & `StateKeeper` survive configuration changes automatically. |
| **Linux / Desktop GTK4** ([`birch-gtk`](../../birch-gtk/src/nativeMain/kotlin/birch/gtk/BirchGtkHost.kt), [`birch_gtk_bridge.h`](../../birch-gtk/src/nativeInterop/cinterop/birch_gtk_bridge.h)) | Reuses PR #42's `birch_gtk_widget_add_key_controller` (`birch_gtk_key_escape`) plus `Alt+GDK_KEY_Left` and mouse back (`GDK_BUTTON_8`), falling through to `BirchBackDispatcher` when overlays don't consume Escape. | Reuses PR #42's `birch_gtk_widget_on_map`/`on_unmap` (`Started`/`Created`), plus `notify::is-active` (`Resumed`/`Started`) and `close-request`/dispose (`Destroyed`). |
| **Desktop raylib** ([`birch-raylib`](../../birch-raylib/src/nativeMain/kotlin/birch/raylib/BirchRaylibHost.kt)) | `BirchRaylib.runWindow` already sets `SetExitKey(0)` (`PR #42`) and routes `KEY_ESCAPE` through `dispatchEscape`; Phase N0 falls through to `dispatcher.dispatchBack()` before closing the window (opt-out flag `escapeNavigatesBack = true`). | Emit `Started` → `Resumed` on window loop entry, toggle `Resumed`/`Started` via `IsWindowFocused()`, and emit `Destroyed` before `CloseWindow()`. |
| **Web (`js` + `wasmJs`)** ([`birch-web`](../../birch-web/src/commonMain/kotlin/birch/web/BirchWeb.kt)) | Browser `popstate` / `hashchange` managed by `WebUrlHistory` adapter (plus optional Escape handler on top overlays). | Subscribe to `document.visibilitychange` (`visible` → `Resumed`, `hidden` → `Started`) and `window.pagehide` / `BirchMount.dispose()` (`Destroyed`). |
| **iOS** ([`birch-ios`](../../birch-ios/src/iosMain/kotlin/birch/ios/BirchKit.kt)) | Embedded `BirchKit.mount` / `BirchScreenHandle.dispatchBack()` connects to `BirchBackDispatcher`; native `UINavigationController` swipe-back coordination documented for brownfield hosts. | Observe `UIApplication` foreground/background notifications (or `UIViewController` `viewWillAppear`/`viewDidDisappear` when hosted in a controller) for `Resumed`/`Started`/`Destroyed`. |

### 4. Full-Bounds Screen Transitions (`:birch-animation`)

In [`Transitions.kt`](../../birch-animation/src/commonMain/kotlin/birch/animation/Transitions.kt), `Crossfade` currently wraps each layer in `Box(style = style { opacity = entry.alpha.value })` **without** `Modifier.grow(1f)`. Because `DomBoxNode` (`birch-web`) and `FlexLiteLayoutEngine.layoutOverlay` (`birch-gtk`, `birch-raylib`) stretch a `Box` child only when `growWeight() > 0f`, a `ScrollableColumn(modifier = Modifier.grow(1f))` or `LazyColumn(modifier = Modifier.grow(1f))` screen placed inside `Crossfade` loses its bounded viewport height!

- **Required Phase N0 fix:** Add an internal or public `fillContentBounds: Boolean = false` parameter (or `BirchSceneFade` primitive) to `:birch-animation` so navigation containers apply `Modifier.grow(1f)` to every active/exiting transition layer.
- **Future motion upgrades:** Once `Modifier.offset` lands on the v1.2 roadmap, extend `BirchTransitionSpec` with horizontal slide, scale+fade, and predictive-back progress scrubbing driven directly by `BirchBackEvent.progress`.

---

## Module A: `:birch-decompose` Design

### Core Composables & Component Observation

Built directly on `com.arkivanov.decompose:decompose` (`Value`, `ChildStack`, `ChildSlot`, `ChildPages`, `ChildPanels`) and `com.arkivanov.essenty:*` — **no `extensions-compose`**:

```kotlin
// birch-decompose (commonMain)

/** Observes any Decompose Value<T> using pure Compose Runtime Snapshot state. */
@Composable
public fun <T : Any> Value<T>.subscribeAsState(): State<T>

/**
 * Renders a Decompose ChildStack<C, T> with optional Birch transition animation.
 * Keys layers strictly by Child.Created.configuration and releases popped instances
 * from the exit cache via DisposableEffect once both fade-out and backStack drop them.
 */
@Composable
@BirchComposable
public fun <C : Any, T : Any> BirchChildStack(
    stack: Value<ChildStack<C, T>>,
    modifier: Modifier = Modifier,
    animate: Boolean = true,
    animationSpec: AnimationSpec<Float> = TweenSpec(durationMillis = 180),
    content: @Composable @BirchComposable (Child.Created<C, T>) -> Unit,
)

/** Renders a Decompose ChildSlot<C, T> (dialogs, sheets, popovers) when active. */
@Composable
@BirchComposable
public fun <C : Any, T : Any> BirchChildSlot(
    slot: Value<ChildSlot<C, T>>,
    modifier: Modifier = Modifier,
    scrimColor: Color? = Color(0x99000000u),
    onDismissRequest: (() -> Unit)? = null,
    content: @Composable @BirchComposable (Child.Created<C, T>) -> Unit,
)

/** Renders ChildPages<C, T> (tabs / wizard / pager) with active page switching. */
@Composable
@BirchComposable
public fun <C : Any, T : Any> BirchChildPages(
    pages: Value<ChildPages<C, T>>,
    modifier: Modifier = Modifier,
    content: @Composable @BirchComposable (index: Int, Child.Created<C, T>) -> Unit,
)

/** Renders ChildPanels<MC, MT, DC, DT, EC, ET> (1-, 2-, or 3-pane adaptive layout). */
@Composable
@BirchComposable
public fun <MC : Any, MT : Any, DC : Any, DT : Any, EC : Any, ET : Any> BirchChildPanels(
    panels: Value<ChildPanels<MC, MT, DC, DT, EC, ET>>,
    main: @Composable @BirchComposable (Child.Created<MC, MT>) -> Unit,
    details: @Composable @BirchComposable (Child.Created<DC, DT>) -> Unit,
    extra: @Composable @BirchComposable (Child.Created<EC, ET>) -> Unit = {},
    modifier: Modifier = Modifier,
)
```

### Host Context Bridging & Lifecycle Binding

- **`BirchComponentContext` helpers:**
  - `rememberBirchComponentContext(stateKeeper: StateKeeper? = null)`: inside any Birch composition on Desktop/Web/iOS, constructs a `DefaultComponentContext` automatically synchronized with `LocalBirchLifecycle.current` and `LocalBirchBackDispatcher.current`.
  - Non-Compose root factory `createBirchComponentContext(lifecycleOwner, backDispatcher)` for hosts that create their `RootComponent` before `BirchGtk.runWindow` / `BirchRaylib.runWindow` / `startBirchWeb` starts.
  - **Android:** Apps continue using Decompose's built-in `retainedComponent { RootComponent(it) }` (or `defaultComponentContext()`) inside `ComponentActivity`, preserving components across configuration changes and hooking `OnBackPressedDispatcher`.
  - **Web History:** Helper `attachBirchWebNavigation(root: WebNavigationOwner, mode: WebHistoryMode = WebHistoryMode.Hash)` wrapping Decompose's `WebHistoryNavigation` (for History API `pushState`/`popstate`) alongside a lightweight `Hash` adapter (`#/...`) so deployments served under subpaths (like GitHub Pages or `publish_static_site.py`'s `/<slug>/nav-js/`) do not break relative asset URLs.

### `mingwX64` Boundary Guardrail

- `:birch-decompose` explicitly declares `androidTarget()`, `jvm()`, `js(IR)`, `wasmJs()`, `iosArm64()`, `iosSimulatorArm64()`, `macosArm64()`, and `linuxX64()`.
- **`mingwX64()` is omitted** until `com.arkivanov.decompose:decompose` and `com.arkivanov.essenty:*` publish Windows Native artifacts; documentation directs Windows Native desktop apps to `:birch-navigation3`.

---

## Module B: `:birch-navigation3` Design

### Core `BirchNavDisplay` & Pure-Birch `BirchSceneStrategy`

Built directly over `androidx.navigation3:navigation3-runtime` (`NavBackStack`, `NavKey`, `NavEntry`, `NavEntryDecorator`, `rememberDecoratedNavEntries`, `rememberSaveableStateHolderNavEntryDecorator`) and `androidx.navigationevent:navigationevent` — **no `navigation3-ui` or Compose UI**:

```kotlin
// birch-navigation3 (commonMain)

/**
 * Pure-Birch display host over navigation3-runtime.
 * Evaluates scene strategies over decorated entries and animates transitions
 * strictly keyed by NavEntry.contentKey so SaveableStateHolder never sees
 * duplicate active keys during exit transitions.
 */
@Composable
@BirchComposable
public fun <T : Any> BirchNavDisplay(
    backStack: List<T>,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    entryDecorators: List<NavEntryDecorator<T>> = listOf(
        rememberSaveableStateHolderNavEntryDecorator(),
    ),
    sceneStrategy: BirchSceneStrategy<T> = BirchSinglePaneSceneStrategy(),
    animate: Boolean = true,
    animationSpec: AnimationSpec<Float> = TweenSpec(durationMillis = 180),
    entryProvider: (T) -> NavEntry<T>,
)

/** Pure-Birch equivalent of Navigation 3's Scene / SceneStrategy contracts. */
public interface BirchScene<T : Any> {
    public val key: Any
    public val entries: List<NavEntry<T>>
    public val previousEntries: List<NavEntry<T>>
    public val content: @Composable @BirchComposable () -> Unit
}

public fun interface BirchSceneStrategy<T : Any> {
    @Composable
    public fun calculateScene(
        entries: List<NavEntry<T>>,
        onBack: () -> Unit,
    ): BirchScene<T>?

    public infix fun then(other: BirchSceneStrategy<T>): BirchSceneStrategy<T>
}
```

### Built-In Scenes, Back Bridge, Saveable State & Web Sync

1. **Built-in `BirchSceneStrategy` implementations:**
   - `BirchSinglePaneSceneStrategy`: renders the top entry inside `BirchSceneFade` (`Modifier.grow(1f)`).
   - `BirchDialogSceneStrategy`: intercepts entries carrying `BirchDialogMetadata` (`metadata = BirchNavMetadata.dialog(...)`) and renders them inside an overlay `Box` with scrim and back-to-dismiss over the underlying scene.
   - `BirchTwoPaneSceneStrategy` *(Phase N2/N3)*: pairs list + detail entries side-by-side (`Row`) when viewport width exceeds a breakpoint.
2. **Back Handling (`BirchNavBackBridge`):**
   - Registers a `BirchBackCallback` onto `LocalBirchBackDispatcher.current` inside `BirchNavDisplay` whenever `scene.previousEntries.isNotEmpty()` (or `backStack.size > 1`), invoking `onBack()` on completion.
   - Also bridges `androidx.navigationevent.NavigationEventDispatcher` when used alongside `:birch-compose` / Android `ComponentActivity`.
3. **KMP Serialization & JS `contentKey` Safety:**
   - Re-exports ergonomic `rememberBirchNavBackStack(configuration, vararg elements)` and documents mandatory `SavedStateConfiguration` polymorphic `SerializersModule` registration on non-Android platforms (plus explicit string `clazzContentKey` to avoid JS simple-class-name collisions between nested route types).
   - On Android, `SaveableStateRegistry` automatically persists back stacks and `rememberSaveable` values across Activity recreation; on Linux/Web/iOS, `rememberSaveableStateHolderNavEntryDecorator()` still functions seamlessly in-memory with deterministic `onPop` cleanup.
4. **Web URL History & Deep Linking (`Nav3WebHistorySync`):**
   - Uses `navigation3-runtime`'s KMP `DeepLinkUri`, `DeepLinkMatcher`, and `DeepLinkRequest` to parse initial browser URLs/hashes into typed `NavKey` stacks and update `window.history` / `window.location.hash` on `NavBackStack` snapshot mutations.
5. **Optional `:birch-navigation3-viewmodel` Module:**
   - Wraps `androidx.lifecycle:lifecycle-viewmodel-navigation3` (`rememberViewModelStoreNavEntryDecorator`) + `BirchLifecycleOwner` bridge without forcing `lifecycle-viewmodel` onto apps using plain state holders.

---

## `:birch-compose` & `:birch-interop` Compatibility

- **Shared `:birch-decompose` across Birch & CMP:** A `RootComponent` lives above UI; screens authored in Birch render via `BirchChildStack` inside `BirchView`, while individual CMP screens (`DatePicker`, rich forms) render via `ComposeView` or CMP `Children(...)` observing the same `Value<ChildStack>`.
- **Shared `:birch-navigation3` across Birch & CMP:** Both `BirchNavDisplay` and CMP/Android `NavDisplay` consume the exact same `NavBackStack<NavKey>` (`SnapshotStateList`) and `NavEntryDecorator` stack, enabling incremental screen-by-screen migration inside [`BirchView` / `ComposeView`](../../docs/interop/compose-multiplatform.md).
- **Embedded brownfield screens (`:birch-interop`):** Both `BirchChildStack` and `BirchNavDisplay` register with `LocalBirchBackDispatcher`, which [`BirchScreenHandle.dispatchBack()`](../../birch-interop/src/commonMain/kotlin/birch/interop/BirchScreen.kt) invokes directly on Web, iOS, GTK4, raylib, and Android hosts.

---

## Phased Implementation Plan

### Phase N0 — Shared Host Back, Lifecycle SPI & Transition Bounds (`:birch-core`, `:birch-interop`, `:birch-animation`, Renderers)
- **Scope:**
  - Add `birch.serialization` convention plugin to `build-logic` (`org.jetbrains.kotlin.plugin.serialization`).
  - Add `BirchBackDispatcher`, `BirchBackEvent`, `LocalBirchBackDispatcher`, `BirchLifecycleState`, `BirchLifecycleOwner`, and `LocalBirchLifecycle` to `:birch-core`.
  - Refactor `:birch-interop`'s `BackHandlerRegistry` to delegate to `BirchBackDispatcher`.
  - Wire back & lifecycle into `:birch-android`, `:birch-compose`, `:birch-gtk` (reusing PR #42's `birch_gtk_widget_add_key_controller`, `birch_gtk_widget_on_map`, and `birch_gtk_widget_on_unmap` in [`birch_gtk_bridge.h`](../../birch-gtk/src/nativeInterop/cinterop/birch_gtk_bridge.h)), `:birch-raylib` (reusing PR #42's `SetExitKey(0)` + falling through after overlay Escape dispatch), `:birch-web` (`visibilitychange`, `pagehide`, reusable `WebUrlHistory` utility), and `:birch-ios` (`UIApplication` / `UIViewController` observers).
  - Add full-bounds transition support (`Modifier.grow(1f)` on inner fade layers) in `:birch-animation`.
- **Verification:** `:birch-core:jvmTest :birch-core:linuxX64Test`, `:birch-interop:*Test`, `:birch-animation:*Test`, `:birch-gtk:linuxX64Test` (synthetic key/window events via GTK bridge), `:birch-raylib:linuxX64Test`, and `:birch-web:jsBrowserTest :birch-web:wasmJsBrowserTest`.

### Phase N1 — `:birch-decompose` Core + Host & Web Adapters
- **Scope:**
  - Create `:birch-decompose` (`android`, `jvm`, `js(IR)`, `wasmJs`, `iosArm64`, `iosSimulatorArm64`, `macosArm64`, `linuxX64`) depending on `decompose:3.6.2` and `essenty:2.7.1`.
  - Implement `Value<T>.subscribeAsState()`, `BirchChildStack`, `BirchChildSlot`, `BirchChildPages`, `BirchChildPanels`, `rememberBirchComponentContext()`, and Android `retainedComponent` docs/examples.
  - Integrate Decompose `WebNavigation` / `WebHistoryNavigation` with `:birch-web`'s `WebUrlHistory` (supporting both `HistoryApi` and `Hash` modes).
- **Verification:** Cross-target test suite (`jvmTest`, `linuxX64Test`, `jsBrowserTest`, `wasmJsBrowserTest`, `testDebugUnitTest`, `iosSimulatorArm64Test`) covering stack push/pop/replaceAll, slot overlays, Essenty lifecycle transitions (`CREATED`/`STARTED`/`RESUMED`/`DESTROYED`), `BackDispatcher` LIFO handling, and Kotlin/Native `WeakReference` + `GC.collect()` leak verification.

### Phase N2 — `:birch-navigation3` Core, Scenes, Back Bridge & Optional ViewModel
- **Scope:**
  - Create `:birch-navigation3` covering **all Birch targets including `mingwX64`**, built on `androidx.navigation3:navigation3-runtime:1.2.2` + `androidx.navigationevent:1.2.0` + `runtime-saveable`.
  - Implement `BirchNavDisplay`, `BirchScene` / `BirchSceneStrategy` (`SinglePane`, `Dialog`, `TwoPane`), `BirchNavBackBridge`, and `rememberBirchNavBackStack`.
  - Create optional `:birch-navigation3-viewmodel` wrapping `androidx.lifecycle:lifecycle-viewmodel-navigation3`.
  - Add `:birch-compose` interop test sharing a single `NavBackStack<NavKey>` across `BirchNavDisplay` and CMP `NavDisplay`.
- **Verification:** Full cross-target test suite including **`mingwX64` compilation**, `jvmTest`, `linuxX64Test` (`WeakReference` + `GC.collect()`), `jsBrowserTest`, `wasmJsBrowserTest`, `testDebugUnitTest`, verifying `SaveableStateHolder` restoration across push/pop, deterministic `onPop` reset, and `ResultEventBus` delivery.

### Phase N3 — Web URL History & Deep Linking Parity
- **Scope:**
  - Ship `Nav3WebHistorySync` connecting `NavBackStack<NavKey>` with `WebUrlHistory` (History API + Hash modes) using `navigation3-runtime`'s KMP `DeepLinkUri` / `DeepLinkMatcher`.
  - Align route serialization and URL matching ergonomics between `:birch-decompose` and `:birch-navigation3` so subpath hosting (GitHub Pages, `publish_static_site.py`) works out of the box.
- **Verification:** Headless Chromium Karma tests (`jsBrowserTest` + `wasmJsBrowserTest`) verifying browser `popstate` / `hashchange` back-forward navigation, cold-start deep-link parsing, and subpath asset resolution.

### Phase N4 — Predictive Back & Motion Transitions (Gated on `Modifier.offset`)
- **Scope:**
  - Once `Modifier.offset` lands on the v1.2 roadmap, add directional slide/parallax transitions and live gesture-scrubbed predictive back (`BirchBackEvent.progress`) to both `BirchChildStack` and `BirchNavDisplay`.
- **Verification:** Frame-clock animation interruption tests in `:birch-animation` + `:birch-decompose` / `:birch-navigation3` tests covering cancelled vs completed predictive-back gestures.

### Phase N5 — Production Showcase, Documentation & CI Integration
- **Scope:**
  - Add `samples/showcase/navigation/` (`app`, `android`, `gtk`, `raylib`, `ios` Xcode target/bridge) demonstrating real-world flows for both `:birch-decompose` and `:birch-navigation3`, plus a `mingwX64` target for `:birch-navigation3` verification.
  - Register targets in [`publish_static_site.py`](../../.agents/skills/pr-creation/scripts/publish_static_site.py) and [`capture_desktop_screenshots.py`](../../.agents/skills/pr-creation/scripts/capture_desktop_screenshots.py).
  - Add user-facing documentation under `docs/navigation/` and update [`.github/workflows/ci.yml`](../../.github/workflows/ci.yml) to run `:birch-decompose:*Test` and `:birch-navigation3:*Test` on JVM, Linux x64 (GTK4/raylib), Web (JS/WasmJS), Android, and Apple.
- **Verification:** Full CI gate passing across all jobs + visual inspection of Linux GTK4/raylib screenshots, Android APK build, and Web JS/WasmJS bundles.

---

## Verification & Leak-Prevention Strategy

Per [`.agents/skills/compose-applier-native-testing/SKILL.md`](../../.agents/skills/compose-applier-native-testing/SKILL.md), tests for both `:birch-decompose` and `:birch-navigation3` must cover all five mandatory invariants:

1. **Minimal Tree Mutation & Index Integrity (`commonTest`):** Repeated push/pop/`replaceAll`/slot toggle cycles (5+ iterations) verify active child counts never drift and non-animated transitions swap cleanly.
2. **Stale Lambda / Event Closure Prevention (`commonTest`):** Triggering native `onClick` hooks after recomposition and after back-stack pop-restoration must observe updated state, never stale closures.
3. **Boundary & Fuzz Checks (`commonTest`):** Pop-at-root no-ops, 20-deep stacks, rapid double-tap protection (`pushNew`), duplicate-`contentKey` collision checks on JS, and capped recomposition frame budgets.
4. **Deterministic Disposal & State Scoping (`commonTest` + `linuxX64Test`):** Popped screens trigger `onRemoved()` once (idempotent on `BirchRoot.dispose()`), Essenty child lifecycles reach `DESTROYED`, `NavEntryDecorator.onPop` fires and purges `SaveableStateHolder` state for popped entries while retaining state for entries still in the back stack.
5. **Kotlin/Native GC & Platform Resource Checks (`linuxX64Test` + `iosSimulatorArm64Test`):** `WeakReference` + `GC.collect()` verifies popped screen `BirchNode` trees and disposed compositions are collected with zero native handle/callback leaks (including GTK4 `GtkEventControllerKey` signal handlers).

---

## Technical Risks & Guardrails

1. **Decompose `mingwX64` Gap:** Keep `:birch-decompose` isolated as an opt-in module omitting `mingwX64()`, and document `:birch-navigation3` as the supported navigation module for Windows Native desktop until upstream adds `mingwX64`.
2. **`SaveableStateHolder` Duplicate-Key Exception during Transitions:** `SaveableStateHolderImpl.SaveableStateProvider` throws `"Key ... was used multiple times"` if an incoming and outgoing transition layer share a `contentKey`. Key `BirchNavDisplay` transitions strictly on `NavEntry.contentKey` (not on wrapper `NavEntry` instances) and enforce unique `contentKey`s per back-stack entry (e.g., index/UUID-qualified keys if duplicate route instances are allowed).
3. **JS `KClass` Simple-Name Collisions:** In Kotlin/JS, `key::class` only exposes simple class names, so `Nav3`'s default `contentKey` collides on nested routes (`FeatureA.Home` vs `FeatureB.Home`). Provide helper builders and lint/test guidance recommending explicit `clazzContentKey` factories.
4. **Web `pushState` Subpath Asset Breakage:** Using `window.history.pushState` with paths like `/details/2` breaks relative `<script src="app.js">` resolution on nested reloads or subpath deployments unless `<base href>` / configured `basePath` or hash routing (`#/...`) is used. Support both modes explicitly and test subpath deployment.
5. **Desktop `Escape` Window-Close Conflict:** `birch-raylib` already calls `SetExitKey(0)` (`PR #42`) and routes `KEY_ESCAPE` to overlays; ensure Phase N0 invokes `BirchBackDispatcher.dispatchBack()` only after overlay/focused-field handlers decline Escape, exiting cleanly when `dispatchBack()` returns `false`.
6. **Back Dispatcher Duplication with `:birch-interop`:** Unifying `BackHandlerRegistry` onto `:birch-core`'s `BirchBackDispatcher` in Phase N0 prevents competing back stacks inside embedded `BirchScreen` instances.

---

## Open Decisions to Finalize Before Phase N0

1. **Implementation Sequencing:** Proceed with **N0 → N1 (`:birch-decompose`) → N2 (`:birch-navigation3`)** so Birch ships feature-complete multiplatform navigation fastest via Decompose first, or build N1 and N2 in parallel right after N0?
2. **`BackHandlerRegistry` Unification:** Move `BackHandlerRegistry` into `:birch-core` as `BirchBackDispatcher` (keeping a compatibility delegate in `:birch-interop`) vs. introducing a separate navigation-only back dispatcher?
3. **`ViewModel` Packaging for Navigation 3:** Isolate `androidx.lifecycle:lifecycle-viewmodel-navigation3` in a separate `:birch-navigation3-viewmodel` module vs. bundling it inside `:birch-navigation3`?
4. **Default Web URL Mode:** Default both Web adapters to hash routing (`#/...`) for zero-config static/subpath hosting, or HTML5 History API (`pushState`) with explicit `basePath`?
5. **`mingwX64` Support for Decompose:** Keep `:birch-decompose` without `mingwX64` (directing Windows Native apps to `:birch-navigation3`) rather than maintaining an internal Decompose/Essenty fork?

---

## Key Files & Symbols

- [`docs/plans/roadmap.md`](roadmap.md) — Overall roadmap, prioritization, and sequencing
- [`docs/plans/compose-interop.md`](compose-interop.md) — Implemented `:birch-compose` interop & direct `UiApplier` rendering
- [`docs/plans/native-interop.md`](native-interop.md) — `:birch-interop` brownfield host embedding (`BirchScreen`, `BirchScreenScope`, `BackHandlerRegistry`)
- [`docs/plans/resources.md`](resources.md) — Sibling opt-in module pattern (`birch-resources`)
- [`birch-core/src/commonMain/kotlin/birch/core/BirchRuntime.kt`](../../birch-core/src/commonMain/kotlin/birch/core/BirchRuntime.kt) — Shared host runtime lifecycle (`deviceTheme` / future `BirchLifecycleOwner`)
- [`birch-interop/src/commonMain/kotlin/birch/interop/BirchScreenController.kt`](../../birch-interop/src/commonMain/kotlin/birch/interop/BirchScreenController.kt) — Current `BackHandlerRegistry` to unify into Layer 0 `BirchBackDispatcher`
- [`birch-animation/src/commonMain/kotlin/birch/animation/Transitions.kt`](../../birch-animation/src/commonMain/kotlin/birch/animation/Transitions.kt) — `Crossfade` transition needing full-bounds `Modifier.grow(1f)` layer support
- [`birch-gtk/src/nativeMain/kotlin/birch/gtk/BirchGtkHost.kt`](../../birch-gtk/src/nativeMain/kotlin/birch/gtk/BirchGtkHost.kt) & [`birch_gtk_bridge.h`](../../birch-gtk/src/nativeInterop/cinterop/birch_gtk_bridge.h) — GTK4 host lifecycle & key/window signals
- [`birch-raylib/src/nativeMain/kotlin/birch/raylib/BirchRaylibHost.kt`](../../birch-raylib/src/nativeMain/kotlin/birch/raylib/BirchRaylibHost.kt) — raylib window loop (`InitWindow`, `WindowShouldClose`, `SetExitKey`)
- [`birch-web/src/commonMain/kotlin/birch/web/BirchWeb.kt`](../../birch-web/src/commonMain/kotlin/birch/web/BirchWeb.kt) — Web entry points & `BirchWebRuntime`
- [`birch-ios/src/iosMain/kotlin/birch/ios/BirchKit.kt`](../../birch-ios/src/iosMain/kotlin/birch/ios/BirchKit.kt) — iOS `BirchKit` host & `BirchIosRuntime`
- [`birch-android/src/main/kotlin/birch/android/BirchView.kt`](../../birch-android/src/main/kotlin/birch/android/BirchView.kt) & [`birch-compose/src/commonMain/kotlin/birch/compose/BirchScreenView.kt`](../../birch-compose/src/commonMain/kotlin/birch/compose/BirchScreenView.kt) — Android `BackHandler` & Compose interop entry points
