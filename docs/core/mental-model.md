# Mental Model

Birch keeps the **Compose Runtime** for state and diffing, replaces Compose UI with a tiny renderer-neutral **node tree**, and delegates all drawing and input to each platform's own toolkit. This page gives you the high-level picture; follow the links when you want full mechanical detail.

## The three layers

```text
  Your @Composable UI            birch-core                  Platform Renderer
  ───────────────────            ──────────                  ─────────────────
  Column {                       BirchApplier                birch-web     -> DOM elements
    Text("Taps: $n")    ──────▶  mutates a       ─────────▶  birch-android -> Compose UI mirror
    Button(onClick)              BirchNode tree              birch-raylib  -> Immediate-mode frame
  }                                                          birch-gtk     -> GTK4 native widgets
                                                             birch-ios     -> UIKit or SwiftUI
```

1. **Declarative UI (Compose Runtime):** You write standard `@Composable` functions using `remember`, `mutableStateOf`, `LaunchedEffect`, and `CompositionLocal`. When state changes, the Compose Runtime recomposes only the affected functions.
2. **Renderer-neutral node tree (`birch-core`):** Every Birch widget (`Column`, `Text`, `Button`, …) emits a `BirchNode` through `BirchApplier` using the active `LocalWidgetFactory`. Nodes hold only data (`modifier`, `style`, `text`, `arrangement`, `children`, …) — zero platform types.
3. **Platform renderer:** Each backend turns the `BirchNode` tree into native UI in one of three ways:
   - **Peer-sync** (`birch-web`, `birch-gtk`, `birch-ios` UIKit, `birch-swiftui`): each node owns a native peer (`HTMLElement`, `GtkWidget`, `UIView`, or SwiftUI `ObservableObject` model) updated via lifecycle hooks.
   - **Mirror composition** (`birch-android`): a Jetpack Compose UI composable reads Birch's snapshot-backed node properties directly and emits real Compose UI widgets.
   - **Immediate-mode walk** (`birch-raylib`): every frame runs layout math over the retained tree and paints directly with raylib draw calls.

## Three rules that shape Birch's API

1. **Structure and paint never mix.** Layout instructions (`padding`, `size`, `grow`, `safeArea`, `scale`) live on `Modifier`. Visual appearance (`background`, `foreground`, `cornerRadius`, `borderWidth`, `opacity`) lives on `StyleSpec` via `style { }`. See [Modifier vs. Style](../styling/modifier-vs-style.md).
2. **Themes are open, not a fixed design system.** Instead of baking in Material tokens, Birch gives you typed `TokenKey<T>` and named `StyleKey` slots. You can adopt `BirchPresetThemes` or define your own vocabulary from scratch. See [Themes & Typed Tokens](../styling/themes-and-tokens.md).
3. **Hosts observe, apps decide.** Platform hosts report OS dark/light mode through `LocalDeviceTheme`, but never silently restyle your app unless you opt in (for example with `rememberPresetTheme()`). See [Device Theme](../styling/device-theme.md).

## Going deeper

- Want the full widget list? Read [Built-in Widgets](widgets.md).
- Want to understand how `BirchApplier`, `NodeProp<T>`, `FramePulseClock`, and snapshot observers actually work? Read the deep dive in [Composition Runtime & Node Tree](../internals/composition-and-nodes.md).
- Want to compare what each backend supports? Read [Renderers Overview](../renderers/overview.md).

## Key files & symbols

- `birch-core/src/commonMain/kotlin/birch/core/BirchNode.kt` — `BirchNode`, `BirchRootNode`, `BirchContainerNode`
- `birch-core/src/commonMain/kotlin/birch/core/BirchApplier.kt` — `BirchApplier`
- `birch-core/src/commonMain/kotlin/birch/core/BirchComposition.kt` — `BirchComposition`, `BirchRoot`
- `birch-core/src/commonMain/kotlin/birch/core/WidgetFactory.kt` — `WidgetFactory`, `LocalWidgetFactory`
