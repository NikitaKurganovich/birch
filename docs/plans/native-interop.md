# Native Interoperability Plan (`birch-interop`)

> **Status: Core Implemented** (Phases I0–I3 core runtime, contracts, and platform adapters shipped in `PR #30` and hardened in `PR #42` across `:birch-core`, `:birch-interop`, `:birch-web`, `:birch-android`, `:birch-compose`, `:birch-ios`, `birch-swiftui`, `:birch-gtk`, `:birch-raylib`, and `:samples:showcase:interop:*`; `defineBirchElement` / `birch.web.library`, macOS SwiftUI polish, and Phase I4 `birch-interop-ksp` remain queued).
> **Priority: P2 — Core Shipped; Polish & `@BirchExport` KSP Queued After Core Interactive Widgets** | **Complexity: Very High** | **Late-Change Risk: High (Layer 0 & Layer 2)** — see [Roadmap Prioritization](roadmap.md#plan-prioritization).

`birch-interop` is a cross-platform embedding layer for **brownfield adoption**. Instead of rewriting an existing application from scratch in Birch, teams with separate native codebases—such as TypeScript/Angular on Web and Kotlin/Jetpack Compose on Android, alongside iOS UIKit/SwiftUI or Desktop GTK4/raylib—can author shared screens (for example, a User Area, Settings, or Onboarding flow) once in Birch and embed them inside existing native hosts.

## Prerequisites & Remaining Gaps

The embedding core (`BirchRuntime`, `BirchScreen`, `BirchScreenHandle`, `BirchScreenScope`, `NativeSlot` over `BirchHostNode`, and platform mount APIs) shipped in `PR #30`, while `WidgetFactory` now exposes **20** node factories (`root`, `box`, `column`, `row`, `flowRow`, `flowColumn`, `layout`, `scrollColumn`, `lazyList`, `text`, `button`, `switch`, `checkbox`, `radioButton`, `image`, `dialog`, `bottomSheet`, `popup`, `spacer`, `host`) and `UIKitScrollNode` uses real `UIScrollView` backing (`PR #42`). Remaining prerequisites before Phases I4 (`birch-interop-ksp`) and final packaging polish:

- **Remaining core UI primitive:** `BasicTextField` / `TextField` / `OutlinedTextField` ([`text-field.md`](text-field.md)) plus `Modifier.clickable`, `Modifier.focusable`, and `Modifier.semantics` (see [Core Hardening Wave 2](roadmap.md#core-hardening--base-contracts-wave-2)).
- **Remaining renderer parity & packaging polish:**
  - Remaining `birch-swiftui` modifiers (`Modifier.scale`, per-side padding, `BoxScope.align`) and Apple custom `WidgetFactory.layout()`.
  - `defineBirchElement` Web Component helper + `birch.web.library` convention plugin on Web (`birch-web`), plus macOS/Windows verification for `birch-gtk` (Linux `linuxX64` is already shipped; see [GTK4 Desktop Renderer](../renderers/desktop-gtk.md)).

## Priority & Sequencing Notes

- **Shipped core (`PR #30`, hardened in `PR #42`):**
  - Layer 0 (`BirchRuntime` multi-root lifecycle), Layer 1 (`BirchScreen`, `BirchScreenHandle`, `BirchScreenScope`, `NativeSlot` unified onto [`compose-interop.md`](compose-interop.md)'s `BirchHostNode` + `WidgetFactory.host()`), and Layer 2 embed isolation (`ShadowDom` / host-scoped `--birch-*` vars in `BirchWebInterop.kt`, consolidated `BirchAndroidView` / `BirchView` on `:birch-compose`, `BirchIosHost` + Direct SwiftUI mode, GTK4 `BirchGtk.mountWidget` + `SharedEmbeddedBaseCss` + global atomic node IDs, and `BirchRaylibSurface`) are already shipped and tested in `:samples:showcase:interop:*`.
- **Remaining queued work:**
  - **Remaining I1–I3 polish:** Complete `defineBirchElement`, `birch.web.library`, and SwiftUI/macOS polish alongside/after [`text-field.md`](text-field.md) and Core Hardening Wave 2 (or pair with `ComposeView` escape hatches from [`compose-interop.md`](compose-interop.md)).
  - **Do last in this track — Phase I4 (`birch-interop-ksp`):** Build after core interactive widgets settle and Tier 1 manual wrappers continue validating the FFI boundary subset.

## Architecture Overview

The guiding rule for brownfield interop is **clear ownership at the boundary**: the host application owns navigation, app lifecycle, authentication/DI, and outer chrome; Birch owns the mounted subtree, its internal `remember` state, and fine-grained recomposition.

```text
┌────────────────────────────────────────────────────────────────────────────┐
│  Shared KMP Feature Module (:shared-ui)                                    │
│  ┌──────────────────────────────────────────────────────────────────────┐  │
│  │  @BirchExport("user-area")                                           │  │
│  │  UserAreaScreen(props: UserAreaProps, events: UserAreaEvents, slots) │  │
│  │  • Pure @Composable Birch UI (birch-core + birch-animation)          │  │
│  │  • Optional shared KMP ViewModel / Repository                        │  │
│  └───────────────────────────────┬──────────────────────────────────────┘  │
└──────────────────────────────────┼─────────────────────────────────────────┘
                                   │
             ┌─────────────────────┴─────────────────────┐
             │  Layer 1: birch-interop (Screen Contract) │
             │  • BirchScreen<Props, Events>             │
             │  • BirchScreenHandle<Props> (update/back) │
             │  • BirchScreenScope (BackHandler / Slot)  │
             │  • Optional KSP @BirchExport generator    │
             └──────┬─────────────────────────────┬──────┘
                    │                             │
     ┌──────────────▼──────────────┐  ┌───────────▼──────────────────────────┐
     │  Android Host (Compose UI)  │  │  Foreign-Language Hosts              │
     │  birch-android              │  │  • Web (birch-web): Shadow DOM + ESM │
     │  • Direct Kotlin call       │  │  • iOS UIKit (birch-ios): UIView     │
     │  • BirchView(modifier, ...) │  │  • SwiftUI (birch-swiftui): View     │
     │  • Shared parent Recomposer │  │  • GTK4 (birch-gtk): GtkWidget + C   │
     │  • MaterialTheme bridge     │  │  • raylib (birch-raylib): Surface    │
     │  • @Composable slots        │  │                                      │
     └─────────────────────────────┘  └──────────────────────────────────────┘
```

### The four layers

- **Layer 0 — Multi-Root Runtime (`birch-core`):** Separates process-level Compose runtime plumbing (`BirchRuntime`) from individual mounted screens (`BirchMount`), so mounting multiple embedded screens never duplicates `Recomposer`s, frame clocks, or global snapshot observers.
- **Layer 1 — Screen Contract (`birch-interop`):** Defines typed `BirchScreen<Props, Events>`, a reactive `BirchScreenHandle<Props>` for imperative hosts, and `BirchScreenScope` (`BackHandler` + `NativeSlot`) for in-screen back navigation and reverse interop.
- **Layer 2 — Platform Mount & Isolation Adapters:** Makes each renderer embed-safe inside a host container (Shadow DOM & host-scoped CSS variables on Web, `Modifier`-sized zero-flash `BirchView` on Android, Direct SwiftUI `View` mode on Apple, multi-mount CSS scoping on GTK4, viewport-scoped frame callbacks on raylib).
- **Layer 3 — Packaging & `@BirchExport` KSP Codegen:** Produces native-friendly bindings (`@JsExport` ES modules + `.d.ts` + Custom Elements on Web, `XCFramework` + Swift shims on Apple, `@CName` shared libraries + C headers on Desktop).

> **Single Umbrella Binary Rule:** On every non-Kotlin host (Web ESM package, iOS/macOS `XCFramework`, Desktop `.so`/`.a`), export all shared screens from **one** umbrella KMP module (`:shared-ui`). Compiling one bundle per screen duplicates Kotlin stdlib, Compose Runtime, and `birch-core` $N$ times—and on Kotlin/Native creates incompatible runtime instances and colliding Objective-C symbols.

---

## Layer 0 & Layer 1: Core Runtime & Screen Contract API

### Shared Multi-Root Engine (`BirchRuntime` in `birch-core`)

Today, standalone hosts start an independent [`BirchComposition`](../../birch-core/src/commonMain/kotlin/birch/core/BirchComposition.kt) per root—each spawning its own `CoroutineScope`, `Recomposer`, `Snapshot.registerGlobalWriteObserver`, and `BirchDevTools.installObserver()`. Embedding several Birch widgets or screens on one page or window requires a shared, reference-counted runtime:

```kotlin
// birch-core (commonMain)
public class BirchRuntime(
    private val mainDispatcher: CoroutineDispatcher,
    private val frameClock: MonotonicFrameClock,
    public val deviceTheme: State<DeviceTheme>,
) {
    /**
     * Mounts one root composition onto the shared Recomposer.
     * Lazily starts Recomposer + snapshot/devtools observers on the first active
     * mount and stops/cleans up when active mounts drop back to zero.
     */
    public fun mount(
        widgetFactory: WidgetFactory,
        onDispose: (() -> Unit)? = null,
        content: @Composable () -> Unit,
    ): BirchMount
}

public interface BirchMount {
    public val rootNode: BirchRootNode
    public fun dispose()
}
```

- **Standalone hosts (`birch-web`, `birch-ios`, `birch-gtk`):** Maintain a process/page singleton runtime so every embedded screen shares one frame clock, one `Recomposer`, and one OS theme observer.
- **Mirror hosts (`birch-android`):** Already attach child `Composition`s to the parent Compose UI `rememberCompositionContext()`, so Android needs no separate `Recomposer`.

### Screen Contract & Reactive Handle (`birch-interop`)

```kotlin
// birch-interop (commonMain)

/** Reactive handle returned to imperative hosts (Web/TS, UIKit, SwiftUI, GTK, raylib). */
public interface BirchScreenHandle<Props : Any> {
    /** Updates props in-place via Compose Snapshot state (no remount; preserves remember state). */
    public fun update(props: Props)

    /** Overrides Birch theme tokens dynamically (e.g., host toggled brand or dark mode). */
    public fun setTheme(theme: BirchTheme)
    public fun setDeviceTheme(theme: DeviceTheme?)

    /** Forwards host back-button / Escape; returns true if Birch consumed it. */
    public fun dispatchBack(): Boolean

    /** Unmounts composition, detaches DOM/native peers, and cancels scoped coroutines. */
    public fun dispose()
}

/** Declarative screen descriptor usable both directly and via @BirchExport codegen. */
public class BirchScreen<Props : Any, Events : Any>(
    public val name: String,
    public val content: @Composable BirchScreenScope.(props: Props, events: Events) -> Unit,
)

public interface BirchScreenScope {
    /** Registers an in-screen back handler (LIFO stack; queried by handle.dispatchBack()). */
    @Composable
    public fun BackHandler(enabled: Boolean = true, onBack: () -> Unit)

    /** Renders a host-provided native widget slot inside this Birch screen (reverse interop). */
    @Composable
    public fun NativeSlot(name: String, modifier: Modifier = Modifier)
}
```

#### Preserving internal state across host prop updates
Every mounted screen stores `props`, `theme`, and `deviceThemeOverride` in Compose `mutableStateOf(...)` holders inside the composition:

- When a host updates inputs (e.g., Angular's `effect()`, Android's `collectAsStateWithLifecycle()`, SwiftUI's `updateUIView`, or a GTK/C update call), `handle.update(nextProps)` mutates only `propsState.value`.
- Compose Runtime recomposes only the subtrees reading changed fields.
- Internal `remember` state (scroll position, expanded sections, in-flight animations, unsaved form drafts) is preserved completely.

#### Reverse interop (`NativeSlot` + `BirchSlotNode`)
To let a shared Birch layout embed a host-native widget (e.g., an Angular billing component, a Stripe/Apple Pay button, or a Compose `AndroidView`), `WidgetFactory` adds an optional slot node (`BirchSlotNode(slotName: String)`):

- **Web (`ShadowDom`):** Renders `<div class="birch-slot"><slot name="..."></slot></div>`, letting the host project Light DOM elements natively.
- **Android Compose:** Invokes `slots[node.slotName]?.invoke()` directly inside `RenderNode`.
- **iOS UIKit / SwiftUI / GTK4 / raylib:** Hosts a pinned `UIView`, SwiftUI `AnyView`, measured `GtkWidget*`, or custom draw/input `Frame` callback.

### Boundary Type Subset

Because `@Composable` functions are rewritten by the Compose compiler with synthetic `($composer, $changed)` parameters, neither TypeScript nor Swift/C can invoke them directly across an FFI boundary (as seen in `samples/birch/app/src/iosMain/kotlin/birch/example/ios/BirchExampleApp.kt`). Furthermore, `@JvmInline value class`es such as `Dp` and `Color` (wrapping `UInt` in `birch-core/src/commonMain/kotlin/birch/core/ui/Units.kt`) and generic `TokenKey<T>` registries (`BirchTheme` in `birch-core/src/commonMain/kotlin/birch/core/style/Theme.kt`) cannot be `@JsExport`ed directly.

Cross-language `Props` and `Events` models therefore use a portable boundary subset:

- **Allowed directly:** `Boolean`, `Int`, `Double`, `Float`, `String`, enums, nullable variants, `List<T>` (bridged to `ReadonlyArray<T>` in generated TS facades), plain `@BirchModel` data classes, callback lambdas `(T) -> Unit`, and `suspend (...) -> R` functions (bridged to `Promise<R>` on JS and `async` on Swift).
- **Avoid at the FFI boundary:** `@JvmInline value class`es (`Dp`, `Color`), `sealed interface` hierarchies with type parameters, `StateFlow` (push updates through `handle.update(props)` instead), and Kotlin `Long` on Web unless BigInt/string encoding is explicit.

### 3-Stage Incremental Migration Ramp

Teams merging existing native apps do not need to rewrite business logic or networking on day one:

1. **Stage 1 — Shared UI, Native Logic (Props-in / Events-out):** Angular keeps `HttpClient`/`AuthService`; Android keeps `Retrofit`/`ViewModel`. Both pass `UserAreaProps` into the shared screen and handle `UserAreaEvents` callbacks out.
2. **Stage 2 — Host-Injected Async Ports:** Screen state machines and validation move into Kotlin `commonMain` behind small port interfaces (e.g., `interface UserApi { suspend fun save(name: String) }`). Angular supplies an adapter returning a `Promise<void>`; Android supplies a Kotlin `suspend` implementation.
3. **Stage 3 — Full Shared KMP Logic:** Networking and persistence move to KMP (`Ktor`, `SQLDelight`, shared ViewModels). Native hosts provide only navigation hooks, auth tokens, and the mount point.

---

## Web (`birch-web`): Sole-DOM Evaluation, Isolation & Angular Integration

### Does sole-DOM rendering allow native interop?

**Yes.** Rendering strictly to native DOM (`org.w3c.dom` via `kotlinx-browser`) is a major advantage for brownfield embedding over Canvas/Skia-based frameworks (Compose Multiplatform Web, Flutter Web):

- **Native layout & browser integration:** Mounted Birch nodes are real `HTMLElement`s that participate naturally in host CSS Flexbox/Grid containers, browser accessibility trees, `Tab` focus traversal, text selection, autofill/IME, and Playwright/Cypress selectors.
- **No WebGL / canvas context limits:** Multiple Birch screens or inline widgets can mount on one page without competing for WebGL contexts or duplicating heavy offscreen rasterizer runtimes.
- **CSS Custom Property bridge:** `--birch-*` theme tokens inherit naturally from the host page—even across a Shadow DOM boundary.
- **First-class Web Components:** Every Birch screen wraps trivially into a Custom Element (`<birch-user-area>`) with standard DOM events and `<slot>` projection for reverse interop.

### Concrete blockers in current `birch-web`

Auditing [`BirchWeb.kt`](../../birch-web/src/commonMain/kotlin/birch/web/BirchWeb.kt) and [`DomRenderer.kt`](../../birch-web/src/commonMain/kotlin/birch/web/DomRenderer.kt) identifies six issues that currently assume a full-page standalone app:

1. **Global CSS pollution & hardcoded `100vh`:** `injectBaseStyles()` writes `body { margin: 0; background: var(--birch-surface); }` (mutating the Angular host's `<body>`) and hardcodes `.birch-root { width: 100%; height: 100vh; }` (breaking when embedded inside an app shell with navbars/sidebars).
2. **Global `:root` CSS variable collision:** `ThemeCssSync` writes and clears `--birch-*` properties on `document.documentElement` (`:root`) via `syncThemeVarsToRoot` / `clearThemeVarsFromRoot`. Mounting two Birch roots overwrites `:root`, and disposing one calls `clearThemeVarsFromRoot`, stripping tokens out from under the sibling screen.
3. **ID-only mount & `<head>` mutation:** `startBirchWeb(containerId: String, ...)` accepts only an element ID (falling back to `document.body`) rather than an arbitrary `HTMLElement` reference, and unconditionally appends `<meta name="viewport">` to `document.head`.
4. **Per-mount runtime duplication:** Each call to `startBirchWeb` creates a separate `BirchComposition` (`Recomposer` + global snapshot write observer) and registers a separate `window.matchMedia` listener via `observeDeviceTheme()`.
5. **Executable-only packaging:** Sample builds configure `binaries.executable()` (`samples/birch/app/build.gradle.kts`) rather than an importable ES module library with `.d.ts` declarations.
6. **Angular `NgZone` / Change Detection hazard:** Birch's `requestAnimationFrame` clock (`RafFrameClock`) and internal DOM event handlers must run **outside** Angular's `NgZone` (otherwise 60fps Birch animations trigger full Angular change detection every frame), while outbound callbacks to Angular must re-enter `NgZone.run(...)` or write Angular Signals.

### Proposed `birch-web` embedding API

Keep `startBirchWeb(...)` for standalone full-page Birch apps (delegating internally with `BirchSizing.Viewport` and standalone page defaults), and add `mountWeb(...)` for brownfield embedding:

```kotlin
// birch-web (commonMain)
public enum class BirchStyleIsolation {
    /**
     * Recommended default for embedded screens: mounts into an open ShadowRoot using
     * a single shared CSSStyleSheet via adoptedStyleSheets. Host CSS (Angular Material,
     * Tailwind, Bootstrap) cannot corrupt Birch layout, Birch styles cannot leak out,
     * and host CSS custom properties (--birch-*) still inherit through the boundary.
     */
    ShadowDom,
    /**
     * Mounts directly into container with `.birch-root`-scoped styles (no `body` rules).
     * Use when host stylesheets intentionally style `.birch-*` classes directly.
     */
    ScopedLightDom,
    /** Injects no stylesheet; host controls 100% of CSS via `.birch-*` classes. */
    None,
}

public enum class BirchSizing {
    /** `width: 100%; height: 100%` — fits inside host layout / Angular router-outlet. */
    FillContainer,
    /** `width: 100%; height: auto` — grows to intrinsic content height inside host scroll. */
    Intrinsic,
    /** `width: 100%; height: 100vh` — standalone full-viewport app. */
    Viewport,
}

public data class BirchWebMountOptions(
    val styleIsolation: BirchStyleIsolation = BirchStyleIsolation.ShadowDom,
    val sizing: BirchSizing = BirchSizing.FillContainer,
    val deviceTheme: DeviceTheme? = null, // null = follow shared matchMedia observer
    val themeTokens: Map<String, String> = emptyMap(),
)

public fun <Props : Any, Events : Any> BirchScreen<Props, Events>.mountWeb(
    container: HTMLElement,
    initialProps: Props,
    events: Events,
    options: BirchWebMountOptions = BirchWebMountOptions(),
): BirchScreenHandle<Props>

public fun <Props : Any, Events : Any> defineBirchElement(
    tagName: String,
    screen: BirchScreen<Props, Events>,
    options: BirchWebMountOptions = BirchWebMountOptions(),
)
```

Key `birch-web` implementation changes:
1. **Host-scoped `--birch-*` tokens:** `ThemeCssSync` writes `--birch-*` onto the screen's own `.birch-root` host element (`host.style.setProperty(...)`), never `:root`.
2. **Zero global mutations in `mountWeb`:** Never inject `body` CSS or `<meta name="viewport">`.
3. **Shared `CSSStyleSheet`:** With `ShadowDom`, parse base Birch CSS once into a module-level `CSSStyleSheet` and attach it via `shadowRoot.adoptedStyleSheets`, giving minimal per-mount overhead.
4. **Web Components (`defineBirchElement`):** `connectedCallback()` mounts onto `this.attachShadow({ mode: "open" })`; `disconnectedCallback()` calls `handle.dispose()`; JS property updates (`el.props = ...`) invoke `handle.update(...)`; outbound events dispatch `CustomEvent("birch-<event>", { detail, bubbles: true, composed: true })`.

### Web design tradeoffs

#### `ShadowDom` vs. `ScopedLightDom`

| Dimension | `ShadowDom` (Recommended Default) | `ScopedLightDom` |
|---|---|---|
| Host CSS safety (Angular Material / Tailwind / resets) | Complete isolation — host resets cannot break `.birch-*` | Vulnerable to host global rules (`button { ... }`, `* { margin }`) |
| Theme tokens (`--birch-*`) | Inherit naturally across Shadow DOM boundary | Inherit normally |
| Reverse interop (`NativeSlot`) | Native `<slot name="...">` — Angular keeps component ownership | Needs manual DOM portal / `createComponent` |
| Web fonts (`@font-face`) | Must be declared in document `<head>` (`@font-face` inside shadow roots is ignored in older browsers) | Works anywhere |
| E2E testing (Playwright / Cypress) | Playwright pierces open Shadow DOM automatically; Cypress needs `includeShadowDom: true` | Standard CSS selectors |
| Native `<form>` participation | Needs `ElementInternals` for form-associated custom elements | Native |

#### `js(IR)` vs. `wasmJs` for brownfield interop

| Aspect | `js(IR)` | `wasmJs` |
|---|---|---|
| `@JsExport` ergonomics | Mature: classes, interfaces, lambdas, arrays, `Promise` | Restricted: primitives, `String`, `JsAny`, external types; complex DTOs need manual JS/Wasm shims |
| `.d.ts` TypeScript declarations | Built-in (`generateTypeScriptDefinitions()`) | Limited compared to JS IR |
| Import model | Synchronous ES module (`import { mountUserArea } from ...`) | Async Wasm instantiation (`await init()`) |
| DOM interop overhead | Direct JS calls to `HTMLElement` | JS↔Wasm bridge overhead per DOM mutation (`JsAny`) |

**Decision:** Target **`js(IR)`** as the primary brownfield web interop runtime because `birch-web` is pure DOM (no pixel/Skia compute loop) and integrates synchronously into Angular CLI (`esbuild`/Vite). `wasmJs` can optionally sit behind the same TS facade later with an async `ensureBirchReady()` initializer.

---

## Android (`birch-android`): Jetpack Compose & Legacy Views

### Concrete blockers in current `birch-android`

Auditing [`BirchView.kt`](../../birch-android/src/main/kotlin/birch/android/BirchView.kt) shows three gaps for brownfield Compose embedding:

1. **Hardcoded `fillMaxSize()` & missing `Modifier`:** `BirchView(content)` accepts no `androidx.compose.ui.Modifier`, and `RootMirror` hardcodes `Box(modifier = AndroidxModifier.fillMaxSize())`—breaking when embedded inside `Scaffold(innerPadding)`, `LazyColumn`, `ModalBottomSheet`, or sized cards.
2. **1-frame blank flash on mount:** `BirchView` starts `composition.setContent { ... }` inside `DisposableEffect`, which executes *after* the first Compose commit—causing a visible empty frame during `NavHost` screen transitions. Initializing the child `Composition` inside `remember` (and disposing via a `RememberObserver`) renders synchronously on frame 1.
3. **No `MaterialTheme` → `LocalBirchTheme` bridge:** Hosts only forward `LocalDeviceTheme`; there is no built-in helper mapping `MaterialTheme.colorScheme` / shapes into `BirchTheme`.

### Proposed `birch-android` embedding API

```kotlin
// birch-android
@Composable
public fun BirchView(
    modifier: androidx.compose.ui.Modifier = androidx.compose.ui.Modifier,
    theme: BirchTheme? = null,
    slots: Map<String, @Composable () -> Unit> = emptyMap(),
    content: @Composable () -> Unit,
)

/** Maps MaterialTheme.colorScheme and shapes into a BirchTheme automatically. */
@Composable
public fun rememberBirchThemeFromMaterial(
    customize: (ThemeBuilder.() -> Unit)? = null,
): BirchTheme

/** Legacy XML / Fragment host wrapper subclassing AbstractComposeView. */
public class BirchAndroidView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : AbstractComposeView(context, attrs, defStyleAttr)
```

- `RootMirror` applies the caller's `modifier` (`ComponentActivity.setBirchContent` supplies `Modifier.fillMaxSize()`).
- `RenderNode` handles `BirchSlotNode` by invoking `slots[node.slotName]?.invoke()` directly—zero `AndroidView` wrapper overhead.

---

## End-to-End Example: Shared "User Area" Screen (Android Compose + Angular)

### 1. Shared screen in `:shared-ui/src/commonMain`

```kotlin
package acme.shared.userarea

import androidx.compose.runtime.*
import birch.core.style.*
import birch.core.ui.*
import birch.core.widgets.*
import birch.interop.*

@BirchModel
data class UserProfileDto(
    val id: String,
    val displayName: String,
    val email: String,
    val planName: String,
    val isDark: Boolean,
)

@BirchModel
data class UserAreaProps(
    val profile: UserProfileDto,
    val isSaving: Boolean = false,
)

@BirchEvents
interface UserAreaEvents {
    fun onEditProfileClick()
    fun onOpenBilling()
    fun onToggleTheme(dark: Boolean)
    fun onLogout()
}

@BirchExport(name = "user-area")
@Composable
fun BirchScreenScope.UserAreaScreen(
    props: UserAreaProps,
    events: UserAreaEvents,
) {
    var showConfirmLogout by remember { mutableStateOf(false) }

    BackHandler(enabled = showConfirmLogout) {
        showConfirmLogout = false
    }

    ScrollableColumn(
        modifier = Modifier.grow(1f).padding(16.dp),
        arrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            arrangement = Arrangement.spacedBy(4.dp),
            style = style { cornerRadius = 12.dp },
        ) {
            Text(
                text = props.profile.displayName,
                textStyle = TextStyle(fontSize = 20.dp, fontWeight = FontWeight.SemiBold),
            )
            Text(text = props.profile.email)
            Text(text = "Plan: ${props.profile.planName}")
        }

        // Reverse interop slot: Angular projects <app-stripe-promo-banner slot="billing-banner" />;
        // Android Compose passes a native @Composable lambda.
        NativeSlot(name = "billing-banner")

        Row(arrangement = Arrangement.spacedBy(12.dp)) {
            Button(
                onClick = events::onEditProfileClick,
                enabled = !props.isSaving,
            ) { Text("Edit Profile") }

            Button(onClick = events::onOpenBilling) {
                Text("Manage Billing")
            }
        }

        if (showConfirmLogout) {
            Row(arrangement = Arrangement.spacedBy(8.dp)) {
                Text("Sign out of your account?")
                Button(onClick = events::onLogout) { Text("Confirm") }
                Button(onClick = { showConfirmLogout = false }) { Text("Cancel") }
            }
        } else {
            Button(onClick = { showConfirmLogout = true }) {
                Text("Sign Out")
            }
        }
    }
}
```

### 2. Umbrella packaging in `:shared-ui/build.gradle.kts`

```kotlin
kotlin {
    androidTarget()

    js(IR) {
        moduleName = "@acme/shared-ui"
        browser()
        useEsModules()
        generateTypeScriptDefinitions()
        binaries.library()
    }

    sourceSets {
        commonMain.dependencies {
            api(project(":birch-core"))
            api(project(":birch-interop"))
        }
        androidMain.dependencies {
            api(project(":birch-android"))
        }
        jsMain.dependencies {
            api(project(":birch-web"))
        }
    }
}
```

### 3. Reuse in Android Jetpack Compose

```kotlin
@Composable
fun UserAreaRoute(
    viewModel: AccountViewModel = hiltViewModel(),
    onNavigateToBilling: () -> Unit,
    onLoggedOut: () -> Unit,
) {
    val uiState by viewModel.state.collectAsStateWithLifecycle()
    val birchTheme = rememberBirchThemeFromMaterial()

    Scaffold(
        topBar = { TopAppBar(title = { Text("Account") }) },
    ) { innerPadding ->
        UserAreaBirchView(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize(),
            theme = birchTheme,
            props = UserAreaProps(
                profile = uiState.toUserProfileDto(),
                isSaving = uiState.isSaving,
            ),
            events = object : UserAreaEvents {
                override fun onEditProfileClick() = viewModel.openEditSheet()
                override fun onOpenBilling() = onNavigateToBilling()
                override fun onToggleTheme(dark: Boolean) = viewModel.setDarkMode(dark)
                override fun onLogout() {
                    viewModel.logout()
                    onLoggedOut()
                }
            },
            slots = mapOf(
                "billing-banner" to { NativeGooglePlayPromoBanner() },
            ),
        )
    }
}
```

### 4. Reuse in Angular (TypeScript)

#### Option A: Typed standalone component (`NgZone`-safe)

```typescript
import {
  Component, DestroyRef, ElementRef, NgZone, effect, inject, viewChild,
} from '@angular/core';
import { Router } from '@angular/router';
import { mountUserArea, UserAreaHandle } from '@acme/shared-ui';
import { AuthService } from '../services/auth.service';
import { ThemeService } from '../services/theme.service';

@Component({
  selector: 'app-user-area-page',
  standalone: true,
  template: `
    <app-top-navbar />
    <div #birchHost class="user-area-container"></div>
  `,
  styles: [`:host { display: flex; flex-direction: column; height: 100%; }
            .user-area-container { flex: 1; min-height: 0; }`],
})
export class UserAreaPageComponent {
  private hostEl = viewChild.required<ElementRef<HTMLElement>>('birchHost');
  private auth = inject(AuthService);
  private theme = inject(ThemeService);
  private router = inject(Router);
  private ngZone = inject(NgZone);
  private destroyRef = inject(DestroyRef);
  private handle?: UserAreaHandle;

  constructor() {
    effect(() => {
      const container = this.hostEl().nativeElement;
      const props = {
        profile: this.auth.userProfileSignal(),
        isSaving: this.auth.isSavingSignal(),
      };

      if (!this.handle) {
        // Run Birch's rAF frame clock & internal DOM listeners outside NgZone.
        this.ngZone.runOutsideAngular(() => {
          this.handle = mountUserArea(
            container,
            props,
            {
              onEditProfileClick: () => this.ngZone.run(() => this.auth.openEditModal()),
              onOpenBilling: () => this.ngZone.run(() => this.router.navigate(['/billing'])),
              onToggleTheme: (dark) => this.ngZone.run(() => this.theme.setDark(dark)),
              onLogout: () => this.ngZone.run(() => this.auth.logout()),
            },
            {
              styleIsolation: 'shadow-dom',
              sizing: 'fill-container',
              deviceTheme: this.theme.isDark() ? 'dark' : 'light',
            },
          );
        });
      } else {
        this.ngZone.runOutsideAngular(() => this.handle!.update(props));
      }
    });

    effect(() => {
      const mode = this.theme.isDark() ? 'dark' : 'light';
      this.ngZone.runOutsideAngular(() => this.handle?.setDeviceTheme(mode));
    });

    this.destroyRef.onDestroy(() => this.handle?.dispose());
  }
}
```

#### Option B: Standard Web Component (`<birch-user-area>`) with `<slot>` projection

```html
<!-- Requires CUSTOM_ELEMENTS_SCHEMA in Angular component -->
<birch-user-area
  [props]="userAreaProps()"
  [deviceTheme]="theme.mode()"
  (birch-open-billing)="router.navigate(['/billing'])"
  (birch-logout)="auth.logout()"
>
  <!-- Real Angular component projected into Birch's NativeSlot("billing-banner") -->
  <app-stripe-promo-banner slot="billing-banner" />
</birch-user-area>
```

Because Shadow DOM `<slot>` projects Light DOM children without detaching them from Angular's component tree, `<app-stripe-promo-banner>` retains full Angular DI, change detection, and lifecycle inside the Birch layout.

---

## Applying the Approach Across All Other Supported Platforms

The exact same `BirchRuntime` + `BirchScreen<Props, Events>` + `BirchScreenHandle<Props>` + `NativeSlot` contract applies across every Birch target; only Layer 2 (host surface) and Layer 3 (language ABI & packaging) adapt per platform:

| Platform | Native Host Languages | Embedded Host Primitive | Packaging Artifact | Boundary ABI | Reverse Interop (`NativeSlot`) |
|---|---|---|---|---|---|
| **Web (`birch-web`)** | TypeScript / JS | `HTMLElement` / `<birch-*>` Custom Element (Shadow DOM) | Single ESM npm pkg + `.d.ts` (`js(IR)`) | `@JsExport` DTOs + callbacks | Shadow DOM `<slot name="...">` |
| **Android Compose (`birch-android`)** | Kotlin | `@Composable BirchView(modifier, ...)` | Gradle module / AAR | Direct Kotlin (zero FFI) | `@Composable () -> Unit` |
| **Android Legacy Views** | Kotlin / Java | `AbstractComposeView` (`BirchAndroidView`) | Gradle module / AAR | Direct Kotlin / Java | `AndroidView` / `View` factory |
| **iOS UIKit (`birch-ios`)** | Swift / ObjC | `UIView` + `BirchIosHost<Props>` | Single `XCFramework` (SwiftPM) | ObjC / Swift Export + Swift wrapper | `UIView` pinned with Auto Layout |
| **iOS & macOS SwiftUI (`birch-swiftui`)** | Swift | **Direct `SwiftUI.View`** (`BirchNodeView`, no `UIHostingController`) | `XCFramework` + SwiftPM `BirchSwiftUI` | `SwiftUIBridge` + `@StateObject` | SwiftUI `AnyView` / `@ViewBuilder` |
| **Desktop GTK4 (`birch-gtk`)** | C / C++ / Rust (`gtk4-rs`) / Python / Vala | Native `GtkWidget*` | Single `.so`/`.dylib`/`.dll` + `.h` | `@CName` flat C ABI | Host `GtkWidget*` (measured natively) |
| **Desktop raylib (`birch-raylib`)** | C / C++ / Rust / Go / Zig | Immediate-mode `BirchRaylibSurface` | `.a` or `.so` + `.h` *(1 shared raylib)* | `@CName` flat C ABI | Host `onDraw(Frame)` / `onInput(Frame)` |

### 1. iOS — UIKit (`birch-ios`)

[`BirchKit.start`](../../birch-ios/src/iosMain/kotlin/birch/ios/BirchKit.kt) already returns a `BirchKitHost(view: UIView)` whose root is a `UIStackView`. Four targeted fixes turn it into a first-class embedded host:

1. **Reactive `BirchIosHost<Props>` handle:** Expose `BirchScreenHandle<Props>` (`update`, `setTheme`, `setDeviceTheme`, `dispatchBack`, `dispose`) alongside `view: UIView`.
2. **Shared `BirchIosRuntime`:** Share one `DisplayLinkFrameClock` (`CADisplayLink`), one `Recomposer`, and one global snapshot observer across all embedded UIKit/SwiftUI views.
3. **Fix trait & safe-area attachment timing:**
   - [`TraitObservingView.syncCurrentTrait()`](../../birch-ios/src/iosMain/kotlin/birch/ios/BirchKit.kt) currently runs *before* `host.view` enters a `UIWindow`, missing parent `UIViewController.overrideUserInterfaceStyle`. Re-sync in `didMoveToWindow()`.
   - [`applyMarginsAndSafeArea`](../../birch-ios/src/iosMain/kotlin/birch/ios/Renderer.kt) currently reads `view.safeAreaInsets` only during `sync()` (zero before attachment, stale on rotation). Re-sync in `safeAreaInsetsDidChange()`.
4. **Reverse interop (`UIKitSlotNode`):** Own a container `UIView` and pin the Swift-supplied `UIView` to its four Auto Layout edges.

```kotlin
// birch-ios
public class BirchIosHost<Props : Any> internal constructor(
    public val view: UIView,
    private val handle: BirchScreenHandle<Props>,
) : BirchScreenHandle<Props> by handle

public object BirchKit {
    public fun <Props : Any, Events : Any> mount(
        screen: BirchScreen<Props, Events>,
        initialProps: Props,
        events: Events,
        slots: Map<String, () -> UIView> = emptyMap(),
    ): BirchIosHost<Props>
}
```

```swift
final class UserAreaViewController: UIViewController {
    private var birchHost: BirchIosHost<UserAreaProps>?

    override func viewDidLoad() {
        super.viewDidLoad()
        let host = SharedUI.mountUserArea(
            props: currentProps,
            events: UserAreaEventsImpl(...),
            slots: ["billing-banner": { NativeApplePayBannerView() }]
        )
        birchHost = host
        view.addSubview(host.view) // pin with Auto Layout
    }

    func render(_ next: UserAreaProps) {
        birchHost?.update(props: next)
    }

    deinit { birchHost?.dispose() }
}
```

### 2. iOS & macOS — SwiftUI (`birch-swiftui`)

Today [`BirchSwiftUI.swift`](../../birch-swiftui/Sources/BirchSwiftUI.swift) and `BirchKit.startSwiftUI` wrap `BirchNodeView` inside a `UIHostingController` solely to return a `UIView`. For a native SwiftUI host app, wrapping `SwiftUI → UIHostingController → UIView → UIViewRepresentable → SwiftUI` breaks intrinsic sizing inside `List`/`.sheet`, `@Environment(\.colorScheme)` propagation, and SwiftUI transitions.

Because `BirchNodeView` is already a pure SwiftUI `View` observing `BirchNodeModel` (`ObservableObject`), SwiftUI hosts should use **Direct SwiftUI Mode** (bypassing `UIHostingController`):

1. **Extract standalone SwiftPM package:** Remove the hardcoded `import BirchExample` in `BirchSwiftUI.swift` so any umbrella framework (`SharedUI`) can supply `SwiftUIBridge`.
2. **Eliminate root creation race & hardcoded full-frame root:** Expose `@Published var rootModel: BirchNodeModel?` cleanly from `BirchSwiftUIBridge` (removing the fallback `rootContainerView()` allocation) and parameterize `BirchKind.root`'s `fillsParent` for `BirchSizing.FillContainer` vs `Intrinsic`.
3. **Add `KIND_SLOT` (`slotName: String`) on [`SwiftUINode`](../../birch-ios/src/iosMain/kotlin/birch/ios/swiftui/SwiftUINode.kt):** `BirchNodeView` renders `bridge.slots[model.slotName]` directly, letting host SwiftUI views inherit `@Environment` natively.
4. **Free macOS SwiftUI support:** `birch-core` already compiles for `macosArm64` and `macosX64`; swapping `CADisplayLink` for `CVDisplayLink` / `NSScreen.displayLink` extends Direct SwiftUI Mode to macOS with zero `UIView` dependency.

```swift
struct UserAreaTab: View {
    @EnvironmentObject var auth: AuthStore
    @Environment(\.colorScheme) private var colorScheme
    @Binding var path: NavigationPath

    var body: some View {
        BirchScreenView(
            props: UserAreaProps(profile: auth.profile, isSaving: auth.isSaving),
            deviceTheme: colorScheme == .dark ? .dark : .light,
            mount: { bridge, props in
                SharedUI.mountUserAreaSwiftUI(
                    bridge: bridge,
                    props: props,
                    events: UserAreaEventsImpl(...)
                )
            },
            slots: ["billing-banner": AnyView(NativeStoreKitBanner())]
        )
    }
}
```

### 3. Desktop — GTK4 (`birch-gtk`)

Linux desktop applications in C, C++, Rust (`gtk4-rs`), Python (PyGObject), and Vala share one GLib `GMainLoop` + `GtkWidget*` C ABI. `birch-gtk` is already shipped on Linux (`linuxX64`; see [GTK4 Desktop Renderer](../renderers/desktop-gtk.md)), and its [`BirchGtkHost.kt`](../../birch-gtk/src/nativeMain/kotlin/birch/gtk/BirchGtkHost.kt) already separates `startWindowSession(...)` (which produces `session.factory.rootNode.widget: CPointer<GtkWidget>`) from `BirchGtk.runWindow(...)`, while [`GlibMainDispatcher.kt`](../../birch-gtk/src/nativeMain/kotlin/birch/gtk/GlibMainDispatcher.kt) (`GlibMainDispatcher`) schedules onto GLib's default `GMainContext` and [`GtkFrameClock.kt`](../../birch-gtk/src/nativeMain/kotlin/birch/gtk/GtkFrameClock.kt) (`GtkFrameClock`) drives frames via `gtk_widget_add_tick_callback`. Embedded GTK4 hosting builds on that foundation with three additions:

1. **Expose `BirchGtk.mountWidget(...)`:** Return `BirchGtkHost<Props>(val widget: CPointer<GtkWidget>, ...)` alongside `runWindow(...)`, attaching `GtkFrameClock` to `rootNode.widget` gated on GTK `map`/`unmap` signals (so hidden tabs stop ticking).
2. **Fix multi-mount CSS & node ID collisions:**
   - Replace per-session [`GtkHostContext.nextId`](../../birch-gtk/src/nativeMain/kotlin/birch/gtk/GtkNodes.kt) (`private var nextId: Long = 1L` → `#birch-n$nodeId`) with a process-global `AtomicLong` (or `#birch-s<session>-n<id>`) so multiple embedded widgets on one `GdkDisplay` never overwrite each other's priority-603 inline rules.
   - Refactor [`GtkStyleSheetManager`](../../birch-gtk/src/nativeMain/kotlin/birch/gtk/GtkCss.kt) (`PRIORITY_BASE` `600` / `PRIORITY_THEME_TOKENS` `601` / `PRIORITY_NODE_INLINE` `603` currently installed display-globally, including `window.birch-window` and `@define-color birch_*`) to ref-count one shared base `GtkCssProvider` per `GdkDisplay` (skipping `window.birch-window` in embedded mode) and scope per-mount theme tokens under `.birch-s<id>`.
   - Share one `BirchGtkRuntime` across all active widgets.
3. **Compile as `binaries.sharedLib` with `@CName` C ABI & native `GtkSlotNode`:** Measure host-supplied `GtkWidget*` slots natively via `birch_gtk_widget_measure` using the shipped [`LayoutMeasurer.measureNativeOuter`](../../birch-core/src/commonMain/kotlin/birch/core/layout/FlexLiteLayout.kt) hook (already used by `GtkHostContext.measurer` in [`GtkNodes.kt`](../../birch-gtk/src/nativeMain/kotlin/birch/gtk/GtkNodes.kt)) so `AdwPreferencesGroup` or `GtkCalendar` sizes accurately inside Birch's shared `FlexLiteLayoutEngine`.

```c
/* Generated C ABI header for C, C++, Rust FFI, Vala, and Python ctypes/cffi */
typedef struct BirchUserAreaHandle BirchUserAreaHandle;

typedef struct {
    void *user_data;
    void (*on_edit_profile)(void *user_data);
    void (*on_open_billing)(void *user_data);
    void (*on_logout)(void *user_data);
    void (*on_destroy_user_data)(void *user_data);
} BirchUserAreaCallbacks;

BirchUserAreaHandle *birch_user_area_mount(
    const char *props_json,
    const BirchUserAreaCallbacks *callbacks,
    GtkWidget **out_widget
);
void birch_user_area_update(BirchUserAreaHandle *handle, const char *props_json);
void birch_user_area_set_slot(BirchUserAreaHandle *handle, const char *slot_name, GtkWidget *widget);
void birch_user_area_dispose(BirchUserAreaHandle *handle);
```

```rust
// Rust (gtk4-rs) host embedding Birch inside an AdwNavigationPage / GtkBox:
let mut raw_widget: *mut gtk4::ffi::GtkWidget = std::ptr::null_mut();
let handle = unsafe { birch_user_area_mount(props_cstr.as_ptr(), &callbacks, &mut raw_widget) };
let birch_widget: gtk4::Widget = unsafe { glib::translate::from_glib_none(raw_widget) };
content_box.append(&birch_widget);
```

### 4. Desktop — raylib (`birch-raylib`)

Unlike retained OS toolkits, [`BirchRaylibHost.kt`](../../birch-raylib/src/nativeMain/kotlin/birch/raylib/BirchRaylibHost.kt) currently owns `InitWindow` and the `while (!WindowShouldClose())` loop. A native C/C++/Rust/Go/Zig raylib host owns that loop and needs an **inverted-loop surface**:

```kotlin
public class BirchRaylibSurface<Props : Any> internal constructor(...) : BirchScreenHandle<Props> {
    public fun tick(nowNanos: Long)                   // drains Compose recomposition & animations
    public fun handleInput(viewport: Frame): Boolean  // returns true if click/wheel hit this surface
    public fun layout(viewport: Frame)
    public fun draw(viewport: Frame)                  // caller owns BeginDrawing()/EndDrawing()
}
```

Required changes in `birch-raylib`:
1. **Viewport-relative layout & clipping:** `BirchRaylibHost.kt` now delegates layout to `birch-core`'s shared [`FlexLiteLayoutEngine`](../../birch-core/src/commonMain/kotlin/birch/core/layout/FlexLiteLayout.kt). `BirchRaylibHost.runLayout` currently invokes `layoutEngine.layout(root, width, height, raylibMeasurer)` (anchored at `(0, 0)`); switching it to the already-available `layoutEngine.layoutSubtree(root, LayoutRect(viewport.x, viewport.y, viewport.width, viewport.height), raylibMeasurer)` enables arbitrary panel rects `(x, y, w, h)` immediately. Move file-global `scissorStack` onto each surface context.
2. **Input consumption & hit-guarding:** Guard `handleInput` (and `firstScrollable` wheel fallback) with `viewport.contains(mx, my)` and return `Boolean` (`consumed`) so the host game ignores clicks/scrolls handled by the Birch overlay.
3. **Reference-counted fonts:** Ref-count `BirchFonts` instead of calling `BirchFonts.discard()` unconditionally on a single surface's disposal.
4. **Reverse interop (`RaylibSlotNode`):** Expose its laid-out `Frame` and invoke a host `onDraw(x, y, w, h)` callback (e.g., to embed a 3D `RenderTexture2D` preview inside a Birch layout); host-reported slot dimensions integrate cleanly with `FlexLiteLayoutEngine` via [`LayoutMeasurer.measureNativeOuter`](../../birch-core/src/commonMain/kotlin/birch/core/layout/FlexLiteLayout.kt).

> **Critical Native Linking Hazard (`libraylib.a`):** Today `samples/birch/app/build.gradle.kts` links static `libraylib.a`. If a C/C++ raylib host *also* links static `libraylib.a` alongside a `libshared_ui.so`, raylib's global `CORE` state is duplicated across binaries and corrupts OpenGL/GLFW state. Embedded raylib hosts must either link one shared `libraylib.so/.dylib/.dll` across both binaries, or link Birch as a `binaries.staticLib` that omits `libraylib.a` so the final host executable links `libraylib` once.

```c
BirchUserAreaSurface *user_area = birch_raylib_mount_user_area(props_json, &callbacks);

while (!WindowShouldClose()) {
    BirchRect panel = { GetScreenWidth() - 380.0f, 48.0f, 360.0f, GetScreenHeight() - 64.0f };

    birch_raylib_tick(user_area, monotonic_nanos());
    if (!birch_raylib_handle_input(user_area, panel)) {
        update_game_camera_and_input();
    }
    birch_raylib_layout(user_area, panel);

    BeginDrawing();
        ClearBackground(DARKGRAY);
        draw_3d_scene();
        birch_raylib_draw(user_area, panel);
    EndDrawing();
}
birch_raylib_dispose(user_area);
```

### Data-Marshaling Strategy Across ABIs

Rather than forcing one serialization mechanism everywhere, match the host language's native boundary tier:

1. **Zero-copy Kotlin tier (Android Compose, Android Views, future JVM):** Pass Kotlin data classes, lambdas, and `BirchTheme` directly.
2. **Typed Managed FFI tier (Web `js(IR)`, Apple ObjC/Swift):** Generate typed DTOs and event interfaces (`@JsExport` + `.d.ts` on Web; ObjC/Swift wrappers on Apple) with direct closure callbacks.
3. **Flat C-ABI tier (GTK4 in C/C++/Rust/Python/Vala, raylib in C/C++/Rust/Go/Zig):** Passing nested strings and variable-length lists as raw C structs forces error-prone manual `malloc`/`free` ownership rules across callers. Using UTF-8 JSON (or CBOR/MessagePack for frame-hot paths) for `Props` paired with C function pointers + `void *user_data` + `destroy_notify` for `Events` keeps the C header tiny, memory-safe, and immediately bindable across languages.

---

## Two-Tier Ergonomics & `@BirchExport` KSP Codegen

To keep adoption incremental without blocking teams on compiler tooling:

- **Tier 1 (Zero codegen, works first):** Write a 10-line manual `@JsExport` / Swift / `@CName` wrapper delegating to `screen.mountWeb(...)`, `BirchKit.mount(...)`, or `BirchGtk.mountWidget(...)`.
- **Tier 2 (`birch-interop-ksp` processor):** Scan `@BirchExport`, `@BirchModel`, and `@BirchEvents`, validate the boundary type subset at compile time, and emit per-target boilerplate:
  - `jsMain`: `@JsExport` facades (`mount<Name>`, `<Name>Props`, `<Name>Events`, `<Name>Handle`), `register<Name>Element()`, and optional Angular standalone wrapper `.ts`.
  - `androidMain`: `@Composable fun <Name>BirchView(props, events, modifier, theme, slots)`.
  - `iosMain` / `macosMain`: ObjC/Swift-friendly host factory + Swift wrapper.
  - `nativeMain` (desktop): `@CName` C-ABI functions + `.h` header.

---

## Planned Rollout Phases & Open Decisions

| Phase | Scope | Status |
|---|---|---|
| **I0** | Shared `BirchRuntime` (`birch-core`); embed-safe `birch-web` (`mountWeb`, Shadow DOM, host-scoped `--birch-*` vars) and `birch-android` (`BirchView(modifier, theme, slots)` on `:birch-compose`, `rememberBirchThemeFromMaterial`) | **Shipped** (`PR #30`, hardened in `PR #42`) |
| **I1** | `:birch-interop` contracts (`BirchScreen`, `BirchScreenHandle`, `BirchScreenScope`), `BirchHostNode` (`BirchNativeSlotSpec`), `BirchAndroidView`, Web `mountWeb` + Angular/Compose User Area showcase (`defineBirchElement` Web Components & `birch.web.library` remaining) | **Core Shipped** (`PR #30`; `defineBirchElement` & `birch.web.library` queued) |
| **I2** | iOS UIKit `BirchIosHost<Props>` + attachment timing fixes + Direct SwiftUI Mode (`birch-swiftui` `KIND_SLOT`) + macOS SwiftUI | **Core Shipped** (`PR #30` / `PR #42`; standalone SwiftPM & macOS SwiftUI polish queued) |
| **I3** | Desktop interop: GTK4 `mountWidget` + multi-mount CSS scoping + C-ABI `sharedLib` sample (C host), and raylib `BirchRaylibSurface` + C host | **Shipped** (`PR #30`, hardened in `PR #42`) |
| **I4** | `birch-interop-ksp` (`@BirchExport` boundary validator & multi-target facade generator) | **Queued** (after [`text-field.md`](text-field.md)) |

### Remaining Open Decisions Before Packaging / Phase I4

- **Web isolation default:** Default `mountWeb` to `ShadowDom` while documenting `@font-face` `<head>` loading and E2E selector rules, or make `ScopedLightDom` opt-in vs default for Tailwind/Bootstrap-heavy apps.
- **Angular wrapper distribution:** Ship a tiny `@birch/angular` npm helper (`NgZone` + Signal `effect()` directive) alongside raw ESM + Web Components, or keep Angular integration as generated/documented copy-paste wrappers.
- **Codegen vs compiler plugin:** Start with KSP (`birch-interop-ksp`) for transparent generated Kotlin/TS/C sources before evaluating a Kotlin compiler plugin.
- **C-ABI payload encoding:** Standardize on UTF-8 JSON (`kotlinx.serialization`) for simplicity in I3 vs optional binary CBOR/MessagePack or flat C structs for high-frequency game/raylib props.
- **Swift ergonomics:** Emit small generated Swift wrapper structs/async shims alongside `@BirchExport` vs adopting Kotlin Swift Export / SKIE once target toolchain versions stabilize.

## Key files & symbols (current post-PR #42 locations)

- [`birch-core/src/commonMain/kotlin/birch/core/BirchRuntime.kt`](../../birch-core/src/commonMain/kotlin/birch/core/BirchRuntime.kt) — Shared reference-counted multi-root `BirchRuntime` & `BirchMount`
- `birch-core/src/commonMain/kotlin/birch/core/Nodes.kt` & `birch-core/src/commonMain/kotlin/birch/core/WidgetFactory.kt` — `BirchHostNode` (`WidgetFactory.host()`) unified foreign/slot leaf
- `birch-interop/src/commonMain/kotlin/birch/interop/BirchScreen.kt` & `BirchScreenController.kt` — `BirchScreen`, `BirchScreenHandle`, `BirchScreenScope`, `BackHandlerRegistry`
- `birch-interop/src/commonMain/kotlin/birch/interop/BirchNativeSlot.kt` — `BirchNativeSlotSpec` payload for reverse interop slots
- [`birch-core/src/commonMain/kotlin/birch/core/layout/FlexLiteLayout.kt`](../../birch-core/src/commonMain/kotlin/birch/core/layout/FlexLiteLayout.kt) — Shared `FlexLiteLayoutEngine` (`layoutSubtree` for viewport-offset placement and `LayoutMeasurer.measureNativeOuter` for native slots)
- [`birch-core/src/commonMain/kotlin/birch/core/ui/Units.kt`](../../birch-core/src/commonMain/kotlin/birch/core/ui/Units.kt) — `@JvmInline value class` types (`Dp`, `Color`) motivating the FFI boundary subset
- [`birch-core/src/commonMain/kotlin/birch/core/style/Theme.kt`](../../birch-core/src/commonMain/kotlin/birch/core/style/Theme.kt) — `BirchTheme` and `TokenKey<T>`
- `birch-web/src/commonMain/kotlin/birch/web/BirchWebInterop.kt` & `BirchWeb.kt` — `mountWeb`, `BirchStyleIsolation`, `BirchSizing`, `BirchWebRuntime`, `ThemeCssSync`
- `birch-web/src/commonMain/kotlin/birch/web/DomRenderer.kt` — `DomWidgetFactory`, `DomHostNode`, and DOM peer nodes
- `birch-android/src/main/kotlin/birch/android/BirchView.kt` & `BirchAndroidView.kt` — Consolidated `:birch-compose` facades (`BirchView`, `BirchScreenView`, `BirchAndroidView`)
- [`birch-ios/src/iosMain/kotlin/birch/ios/BirchKit.kt`](../../birch-ios/src/iosMain/kotlin/birch/ios/BirchKit.kt) — `BirchKit.start`, `BirchKit.mount`, `BirchKit.startSwiftUI`, `BirchKit.mountSwiftUI`, `BirchIosHost`
- [`birch-ios/src/iosMain/kotlin/birch/ios/Renderer.kt`](../../birch-ios/src/iosMain/kotlin/birch/ios/Renderer.kt) — `UIKitWidgetFactory`, `UIKitHostNode`, and `applyMarginsAndSafeArea`
- [`birch-ios/src/iosMain/kotlin/birch/ios/swiftui/SwiftUIBridge.kt`](../../birch-ios/src/iosMain/kotlin/birch/ios/swiftui/SwiftUIBridge.kt) — `SwiftUIBridge` cross-language contract
- [`birch-ios/src/iosMain/kotlin/birch/ios/swiftui/SwiftUINode.kt`](../../birch-ios/src/iosMain/kotlin/birch/ios/swiftui/SwiftUINode.kt) — `SwiftUINode` property snapshot (`KIND_HOST` / `KIND_SLOT`)
- [`birch-swiftui/Sources/BirchSwiftUI.swift`](../../birch-swiftui/Sources/BirchSwiftUI.swift) — `BirchSwiftUIBridge`, `BirchNodeModel`, `BirchNodeView`
- [`birch-gtk/src/nativeMain/kotlin/birch/gtk/BirchGtkHost.kt`](../../birch-gtk/src/nativeMain/kotlin/birch/gtk/BirchGtkHost.kt) — `BirchGtk.runWindow`, `BirchGtk.mountWidget`, `BirchGtkHost`
- [`birch-gtk/src/nativeMain/kotlin/birch/gtk/GtkNodes.kt`](../../birch-gtk/src/nativeMain/kotlin/birch/gtk/GtkNodes.kt) — `GtkHostContext`, `GtkWidgetFactory`, `measureNativeOuter`, `nextGlobalGtkNodeId`
- [`birch-gtk/src/nativeMain/kotlin/birch/gtk/GtkCss.kt`](../../birch-gtk/src/nativeMain/kotlin/birch/gtk/GtkCss.kt) — `GtkStyleSheetManager`, `SharedEmbeddedBaseCss`, `ThemeGtkCssSync`, `buildNodeRuleCss`
- [`birch-gtk/src/nativeMain/kotlin/birch/gtk/GtkFrameClock.kt`](../../birch-gtk/src/nativeMain/kotlin/birch/gtk/GtkFrameClock.kt) — `GtkFrameClock`
- [`birch-gtk/src/nativeMain/kotlin/birch/gtk/GlibMainDispatcher.kt`](../../birch-gtk/src/nativeMain/kotlin/birch/gtk/GlibMainDispatcher.kt) — `GlibMainDispatcher`
- [`birch-raylib/src/nativeMain/kotlin/birch/raylib/BirchRaylibHost.kt`](../../birch-raylib/src/nativeMain/kotlin/birch/raylib/BirchRaylibHost.kt) — `BirchRaylib.runWindow`, `BirchRaylibSurface`, `BirchRaylibRuntime`
- [`docs/renderers/desktop-gtk.md`](../renderers/desktop-gtk.md) — Shipped GTK4 desktop renderer guide
- [`docs/plans/roadmap.md`](roadmap.md) — Overall roadmap context
- [`docs/plans/text-field.md`](text-field.md) — Planned `BasicTextField` / `TextField` / `OutlinedTextField` widget suite
- [`docs/plans/gtk-renderer.md`](gtk-renderer.md) — GTK4 desktop renderer plan (Linux shipped)
- [`docs/plans/previews.md`](previews.md) — Planned preview tooling
