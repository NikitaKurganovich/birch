# Feature Report: Compose-style custom `Layout` + scrollable custom views

**Request:** create a Compose-like layout widget that lets users build custom views with explicit child placement, plus a scroll feature for such views (Compose `Modifier.scrollable`-style). Honest report of what works, what was chosen, and what is not possible / not done.

**Verdict:** **Possible and implemented.** Not "impossible". What is *not* done (and why) is listed under **Limitations**.

---

## API chosen

Repo precedent was reviewed (`Box`, `Column`, `Row`, `FlowRow`, `ScrollableColumn`, `BoxScope`, `Arrangement`, `Modifier`, `BirchNode`, `WidgetFactory`, `BirchDirectRenderer`, `FlexLiteLayoutEngine`, `birch-compose`). The locked roadmap already rejects `Modifier.verticalScroll` *for ordinary containers* in favor of dedicated scroll widgets; this feature adds a **dedicated custom-layout widget + a `scrollable` element scoped to it**, which satisfies the request without contradicting that decision.

### Custom layout — `birch.core.widgets.Layout`

```kotlin
Layout(
    modifier = Modifier.size(300.dp, 160.dp),
    measurePolicy = LayoutPolicy { measurables, constraints ->
        val placeables = measurables.map { it.measure(constraints) }
        layout(width = 300f, height = 160f) {          // own size
            placeables.forEachIndexed { i, p ->        // explicit child placement
                p.place(x = (i % 3) * 100f, y = (i / 3) * 50f)
            }
        }
    },
    style = null,
) { /* any composables become `measurables`, in order */ }
```

- `LayoutPolicy` — `fun interface` (Compose `MeasurePolicy` analogue): `measure(measurables, constraints) -> BirchLayoutResult`. `LayoutPolicy.Default` = `Box`-like overlay, own size = largest child.
- `LayoutConstraints` — `min/maxWidth/Height`, `Infinity` = unbounded, `constrainWidth/Height`, `Unbounded`, `atMost`, `fixed`, `copy`, `hasBoundedWidth/Height`.
- `BirchMeasurable` — `node: BirchNode?`, `intrinsicSize`, `intrinsicWidth/Height`, `measure(constraints)`, `measureIntrinsic()`.
- `BirchPlaceable` — `width`, `height`, `place(x, y)`, `place(x, y, width, height)`.
- `BirchLayoutResult` / `layout(width, height) { … }`, `BirchPlacementScope`.
- `BirchLayoutNode` — `BirchContainerNode` + snapshot-backed `layoutPolicy`; `WidgetFactory.layout()` (default throws `UnsupportedOperationException`, like `flowRow`/`dialog`).
- `Modifier`, `StyleSpec`, `grow`, `padding`, `size`, `Modifier.scale`, theme keys, `componentStyle(DefaultStyleKeys.Surface, …)`, `@BirchComposable`, and `BirchDirectRenderer` are all honored identically to `Box`/`Column`.

### Scrolling a custom view

Two equivalent ways (you offered a Compose-style scrollable modifier; repo already has scroll-widget precedent, so both are provided):

```kotlin
// 1. Modifier.scrollable (Compose-style)
Layout(modifier = Modifier.grow(1f).scrollable(Orientation.Vertical), measurePolicy = …) { /* tall content */ }

// 2. ScrollableLayout sugar
ScrollableLayout(modifier = Modifier.grow(1f), measurePolicy = …, orientation = Orientation.Vertical) { … }
```

- `Modifier.scrollable(orientation)` adds `ScrollableElement`.
- On `Layout`, core wraps the custom content in a **scrollable viewport**; content is measured with an unbounded main axis; **a bounded viewport** (`Modifier.size`, `Modifier.grow`, or bounded parent) is required for scrolling to engage (same golden rule as `ScrollableColumn`).
- **Vertical** scrolling is what native scrollables implement; `Orientation.Horizontal` is accepted but requires renderer support.

---

## Renderer support (verified compiling + tests where noted)

| Renderer | Custom measure + place | Scrollable custom view | Notes |
|---|---|---|---|
| `birch-compose` `BirchRenderMode.ComposeDirect` (Android `BirchView`, iOS, Web-CMP, Desktop JVM) | ✅ `BirchCustomLayout` → real Compose `Layout` | ✅ `verticalScroll` | Unit space = **px**, `BirchMeasurable.node = null`, `place(x,y,w,h)` override **ignored** (measure with explicit constraints). Android `assembleDebug` green. |
| `birch-raylib` | ✅ shared `FlexLiteLayoutEngine`, new `RaylibLayoutNode` | ✅ `RaylibScrollNode` + clip + wheel | `linuxX64Test` green. |
| `birch-gtk` (Linux `linuxX64`) | ✅ shared `FlexLiteLayoutEngine`, new `GtkLayoutNode` | ✅ `BirchScrollNode` + `GtkScrolledWindow` | `linuxX64Test` green. |
| `birch-web` DOM (`js` IR + `wasmJs`) | ✅ `DomLayoutNode`: measure DOM children + absolute placement | ✅ wrapping `DomScrollNode`, CSS `overflow` | Compiles both targets. **Not run under a real browser/jsdom here.** |
| `birch-core` test renderer | ✅ | ✅ scroll content reported | `CustomLayoutTest`, 116 tests green. |
| `birch-ios` native UIKit / `birch-swiftui` | ❌ **`UnsupportedOperationException`** | ❌ | iOS still compiles; renderer untouched. See limitations. |

Renderers **never silently invent placements**. Unsupported renderers throw `UnsupportedOperationException`. (`BirchDirectRenderer.Layout` default + `WidgetFactory.layout()` default both throw.)

---

## What was implemented

**`birch-core`**
- `birch/core/layout/CustomLayout.kt` (new): `LayoutConstraints`, `BirchMeasurable`, `BirchPlaceable`, `BirchLayoutResult`, `layout()`, `BirchPlacementScope`, `ChildPlacement`, `LayoutPolicy`.
- `BirchLayoutNode` (`Nodes.kt`); `WidgetFactory.layout()`.
- `birch.core.widgets.Layout`, `ScrollableLayout` (`Widgets.kt`); `Layout` consumes `Modifier.scrollable`, wraps in scroll shell, strips element, propagates `modifier`/`style`/`measurePolicy`.
- `Modifier.scrollable` + `ScrollableElement` + `Modifier.withoutScrollableElements` (`ui/Modifier.kt`).
- `BirchDirectRenderer.Layout`.
- `FlexLiteLayoutEngine`: `BirchLayoutNode` intrinsic measurement + `layoutCustom`, child measurables, placement, padding inset; works inside `BirchScrollNode` (scroll content height reported).

**`birch-compose`**: `ComposeDirectRenderer.Layout`; `BirchCustomLayout.kt` (policy → Compose `MeasurePolicy`, constraints conversion, `verticalScroll`, scrollable element).

**`birch-raylib`**: `RaylibLayoutNode`. **`birch-gtk`**: `GtkLayoutNode`. **`birch-web`**: `DomLayoutNode` + factory.

**Tests**: `birch-core/CustomLayoutTest.kt` (8 tests: node emission, policy/modifier propagation, scrollable wrapping, engine measure+place, own size, padding, scroll content). Sample `samples/.../CustomLayoutDemo.kt` (`gridColumns` custom grid + scrollable variant, wired as "Custom"). 

**Docs**: `docs/layout/custom-layout.md`; `docs/toc.md`; `docs/layout/modifiers.md`; `docs/layout/scrolling-and-overlays.md`.

---

## Semantic notes (honest differences vs Jetpack Compose)

1. **Measure-then-place, not full constraints solving.** Birch measures intrinsic size bottom-up, then places. `measure(constraints)` *clamps intrinsic size*; it does **not** re-measure a child's subtree under new constraints the way Compose `Measurable.measure` does. (Children are re-laid-out inside the rect they're placed in.) This is a real, known gap vs Compose.
2. **Policy runs ≥2×/frame** (intrinsic + placement) and on any change; **must be pure**.
3. **Unit space differs per renderer** (dp on Compose hosts; px on DOM/desktop); use fractions/`constraints`, not hardcoded pixels.
4. `place(x, y, width, height)` override honored on `FlexLiteLayoutEngine` + web; **not** on Compose `Layout` (placeable size fixed once measured).
5. Parent `Alignment.Fill` can stretch the custom node; explicit `Modifier.size` sets size; `Modifier.padding` insets content; own policy size is clamped by explicit size.
6. `BirchMeasurable.node` nullable; `null` on Compose-direct.

---

## Limitations / what is NOT possible or NOT done (report)

1. **`birch-ios` native (UIKit `Renderer`, `birch-swiftui` `SwiftUIKitRenderer`) does not support custom `Layout`.** `WidgetFactory.layout()` / `BirchDirectRenderer.Layout` default `UnsupportedOperationException`. Wiring UIKit custom layout would require a custom `UIView` + `layoutSubviews` driven by the policy, a `UIScrollView` for scrollable, and SwiftUI `Layout` protocol bridging — out of scope. iOS still **compiles**; it isn't silently broken.
2. **`Modifier.scrollable` is scoped to custom `Layout`.** On a plain `Box`/`Column`, renderers don't read `ScrollableElement`. Use `ScrollableColumn` / `ScrollableLayout`. (Repo locked scrolling = dedicated widgets.)
3. **Native scrollables are vertical.** Horizontal custom scrolling isn't guaranteed on any renderer.
4. **Web custom layout not verified in a real browser/jsdom.** `DomLayoutNode` compiles for js + wasmJs and uses `getBoundingClientRect` + absolute placement, but DOM measurement edge cases (subpixel, async images/fonts re-layout, CSS interactions, RTL) aren't exhaustively tested. Own-size application on web relies on no explicit `Modifier.size`.
5. **Compose-direct `place(x,y,w,h)` size override not applied**; `BirchMeasurable` intrinsic on Compose-direct isn't pre-populated (call `measure`).
6. **No intrinsic-measure queries** (`minIntrinsicWidth`/`maxIntrinsicWidth` like Compose) — only `intrinsicSize` + `measure`.
7. **No `Modifier.layout`/`LayoutModifier`** (per-child layout modifiers); placement is decided by the parent policy. `Modifier.offset` doesn't exist in core; use custom placement.
8. **`FlexLiteLayoutEngine` scroll content height for custom layouts** uses the policy-reported size; precise scroll extents under complex custom policies inside scroll rely on the policy reporting honest height.
9. **Pre-existing, unrelated:** `build` (all targets) fails on `mingwX64` cinterop on a Linux host (raylib.h/GTK for Windows); not caused by this change. The `android` build needs `ANDROID_HOME`/`local.properties`. `JAVA_HOME=…openjdk@21…` required (per `PROJECT.md`).

---

## Build / test evidence

- `:birch-core:jvmTest` — **116 tests, 0 failures** (incl. 8 new `CustomLayoutTest`).
- `jvmTest linuxX64Test` full sweep green; `:birch-raylib`, `:birch-gtk` `linuxX64Test` green; `:birch-compose:jvmTest`, `:birch-test`, `:birch-animation` green.
- `:birch-web:compileKotlinJs` + `compileKotlinWasmJs` green; `:samples:birch:app:compileKotlinJs` green.
- `:birch-android:assembleDebug` green (with `ANDROID_HOME`); `:birch-ios:compileKotlinIosSimulatorArm64` green.
- New sample `CustomLayoutDemo` compiles; docs added.
