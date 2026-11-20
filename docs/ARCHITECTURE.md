# Birch Architecture

Birch is a Kotlin Multiplatform declarative UI layer that runs on the **Compose
Runtime only** — it never asks for `androidx.compose.ui`. Compositions are applied
into a renderer-neutral node tree, and each platform walks that tree with its own
native toolkit:

| Module          | Project         | Renderer                                   |
|-----------------|-----------------|--------------------------------------------|
| Composition core| `birch-core`    | none — tree + composables only             |
| Web             | `birch-web`     | DOM (`org.w3c.dom` via kotlinx-browser)    |
| Android         | `birch-android` | Jetpack Compose UI *mirror* renderer       |
| Desktop         | `birch-raylib`  | raylib (immediate mode, via cinterop)      |
| iOS             | `birch-ios`     | UIKit peers (`UIStackView`, `UILabel`, …)  |

The examples (`example-*`) share one composable — `CounterApp` — rendered on every
platform above.

```
@Composable                 BirchApplier              platform renderer
 Column { ... }   ───────▶  BirchNode tree  ───────▶  DOM elements / UIViews /
                                                     Compose UI / raylib rects
```

## 1. Core: the composition contract

`birch-core` has exactly two jobs.

**1. The node tree** (`BirchNode`, `BirchApplier`). Modeled after Redwood / Compose
UI's own `LiApplier`: the Compose Runtime mutates widgets through an `Applier`
(插入 / 扩展节点管理), while the tree itself is plain classes. Widget contracts
(`BirchColumnNode`, `BirchTextNode`, …) are open classes in `birch.core` with
simple `var` properties; each renderer module subclasses them and syncs a native
peer from three hook families:

- `onInserted()` / `onRemoved()` — lifecycle of the node entering/leaving the tree
- `onChildInserted(index)` / `onChildrenRemoved(index, count)` / `onChildrenMoved(from, to, count)`
  — container structure
- `onUpdated()` — any declared property changed

Children live in a `SnapshotStateList` ("mirror" renderers like Android's Compose
bridge read the list directly inside their own recomposition, so structural edits
propagate for free).

**2. The API surface** (`widgets/Widgets.kt`). `Column { }`, `Row { }`, `Button { }`,
`Text()`, `Box { }`, `Spacer()` are ordinary composables — they read
`LocalWidgetFactory` (provided by the composition host), create the widget node,
and apply their parameters to it. There is no "skiabox" involved and no dependency
on Compose UI — only `androidx.compose.runtime`. This makes Birch usable with the
Compose compiler plugin on any Kotlin target.

`Modifier` (structure) and the Style DSL (paint) are deliberately separate; see
docs/THEMING.md for the full styling model.

## 2. Host plumbing

Every standalone platform must supply two pieces to `BirchComposition`:

1. **main dispatcher** — where recomposition and apply run
2. **frame clock** — a `MonotonicFrameClock` the Recomposer waits on between frames

| Host              | Main dispatcher                  | Frame source                    |
|-------------------|----------------------------------|---------------------------------|
| Android (`BirchView`) | parent Compose UI composition  | parent's recomposer             |
| Web (`startBirchWeb`)  | `Dispatchers.Default` + global snapshot pumps | `requestAnimationFrame` |
| raylib (`BirchRaylib.runWindow`) | `Dispatchers.Unconfined` — everything is on the window thread | one tick per frame |
| iOS (`BirchKit.start`) | `Dispatchers.Main`           | `CADisplayLink` on main run loop |

`startGlobalSnapshotNotifications(scope)` installs the write observer that converts
Snapshot writes made outside composition (button handlers, timers) into
`Snapshot.sendApplyNotifications()` — the mechanism that lets recomposition happen
with no manual invalidation anywhere.

## 3. Renderers

### DOM (web: js IR primary, wasmJs secondary)

kotlinx-browser 0.5.0 exposes the *same* `kotlinx.browser` + `org.w3c.dom`
packages for both js and wasmJs, so the DOM facade (`birch-web`) is written **once**
in `commonMain` and ships in both binaries. Layout uses CSS flexbox (`.birch-root`,
`.birch-column`, `.birch-row` …); painters map `StyleSpec` to `background`,
`border-radius`, `backdrop-filter` and so on. Beta item: wasmJs follows any DOM
facade change with zero extra renderer code.

### Android (mirror renderer)

`BirchView` is an ordinary Compose UI composable: it creates a *subcomposition*
(`rememberCompositionContext()`) whose content is the Birch tree but whose applier
targets the Birch node tree, then *reads* the tree into real Jetpack Compose UI
composables (`Column` → `foundation.layout.Column`, etc.). Widget nodes override
their `var` contracts to be snapshot-state backed, so a node property write marks
the mirroring composables dirty automatically. This gives a full bridge without
plugins or compilation tricks app-side.

### raylib (desktop, native)

The renderer keeps no platform peer object: every frame it (1) ticks the frame
clock, (2) runs hit-testing for clicks, (3) re-runs a **flex-lite layout pass**
which measures and positions every node into pixel `Frame`s stored on the node
itself, and (4) paints with `DrawRectangleRounded` / `DrawTextEx`. raylib's
bindings come from the cinterop `raylib.def`; the `.def` file carries the linker
flags so the example executable does not need extra configuration.

### UIKit (iOS)

Widget nodes own real `UIView` peers created lazily:

- `Column` / `Row` / `Box` → `UIStackView` with matching axis; padding maps to
  `layoutMargins` (with `layoutMarginsRelativeArrangement`), spacing to stack
  spacing, and inserts are `insertArrangedSubview` at the Birch-provided index.
- `Text` → `UILabel` (font from `TextStyle`, alignment, dynamic colors).
- `Button` → `UIButton` whose action dispatches through an `@ObjCAction` tap sink.
- `Spacer` → plain low-hugging view so stack grows can fill the free space.

`BirchKit.build` produces the framework consumed by the Xcode shell in
`example-ios`: the shell's build phase runs Gradle for the current SDK/arch,
embeds `example-ios/Frameworks/BirchExample.framework` (a framework built from
`samples` that links BirchKit in) and launches it. The SwiftUI mirror
renderer is the v2 direction (a `UIViewRepresentable`-style mirror like Android).

## 4. Build conventions

All Gradle configuration lives in **Kotlin convention plugins** (`build-logic`),
not in per-module scripts. Type-safe version catalog accessors inside the plugins
are bootstrapped by one documented hack:

```kotlin
project.dependencies.add(
    "compileOnly",
    project.rootProject.files("gradle/libs.versions.toml"),
)
// plus, inside the convention plugin's own classpath:
compileOnly(files(libs.javaClass.protectionDomain.codeSource.location))
```

…which puts the *generated* `LibrariesForLibs` subclass on the convention plugin's
compile classpath; `Libs.kt` then pulls it off the target project's extensions:

```kotlin
val libs = project.extensions.getByName("libs") as LibrariesForLibs
```

Modules apply exactly two kinds of plugin and nothing else: `birch.kmp` (+ its
children) or `birch.android.app`. Conditionally-included targets
(IOS-family targets in `birch-ios`, the whole Android tree, raylib on machines
without the library) are gated by Gradle properties in `settings.gradle.kts`.

## 5. Property/stability rules

- `Dp` and `Color` are `@JvmInline value class`es — cheap, no boxes.
- `Modifier` is an *interface* whose companion object is the empty modifier, so
  `Modifier.padding(8.dp)` reads exactly like Compose while the underlying list
  composition stays renderer-agnostic.
- Widget node `var` contract setters muse call `onUpdated()`; renderer subclasses
  may either sync peers there or override the setter entirely (Android does the
  latter so recomposition is automatic).

## 6. Open items

v1 is complete: every renderer builds, the desktop example links, and the iOS
Xcode shell (`example-ios`) embeds the framework it builds from Gradle. The v2
scope below has a dated, decision-locked implementation plan: see
`docs/plans/ROADMAP-v1.1.md` (phases A–F; node state, layout, theming, DevTools,
animation, review). This section tracks only what the roadmap defers:

- Slide/expand `AnimatedVisibility` — needs a size/offset modifier (CSS
  `transform: translate` on web, position math on raylib, constraint constants
  on UIKit, `Modifier.offset` on Android); fade-only ships in v1.1.
- SwiftUI mirror renderer and `UIGlassEffect` (Liquid Glass) for iOS.
