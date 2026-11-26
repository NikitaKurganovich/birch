# Modifier vs. Style

Birch enforces a strict separation between **structure** (`Modifier`) and **paint** (`StyleSpec`). Every widget accepts them as two independent parameters so visual styling can never accidentally change layout, and layout modifiers never carry visual properties.

## Side by side

```kotlin
Column(
    modifier = Modifier.padding(all = 24.dp).grow(1f),  // structure only
    arrangement = Arrangement.spacedBy(16.dp),
) {
    Button(
        onClick = { /* ... */ },
        modifier = Modifier.width(180.dp),              // structure only
        style = style {                                 // paint only
            background = SolidColor(Color(0xFF3D5AFEu))
            foreground = Color.White
            cornerRadius = 12.dp
        },
    ) {
        Text("Continue")
    }
}
```

| Concern | API | Examples |
|---|---|---|
| **Structure** | `modifier: Modifier` | `padding`, `size`, `width`, `height`, `grow`, `safeArea`, `scale`, `BoxScope.align` |
| **Paint** | `style: StyleSpec?` | `background` (`Solid`/`Gradient`/`Glass`), `foreground`, `cornerRadius`, `borderWidth`, `borderColor`, `textStyle`, `opacity` |

Why this split exists:
- **Predictable cross-platform mapping:** Every renderer routes `Modifier` to its layout engine (CSS flex/grid, Compose layout modifiers, `FlexLiteLayoutEngine` on raylib & GTK4, Auto Layout) and `StyleSpec` to its painting pass (CSS colors/borders, Compose `Brush`, raylib draw calls, GTK4 `GtkCssProvider`, `CALayer`).
- **Safe visual diagnostics:** Adding a tint or border to inspect a container's bounds (as `LayoutGallery` does) cannot shift layout geometry.
- **Clean theming:** Themes store pure `StyleSpec` values without coupling design tokens to layout constraints.

## Style resolution precedence

When a built-in widget (`Box`, `Column`, `Row`, `ScrollableColumn`, `LazyColumn`, `LazyRow`, `Text`, `Button`) resolves its effective `StyleSpec` via `componentStyle(key, inline)`, Birch checks three levels in order:

```text
  1. Inline `style = style { ... }` passed to the widget   (wins outright)
        │ (if null)
        ▼
  2. Theme style bound to the widget's DefaultStyleKeys    (from LocalBirchTheme)
        │ (if null)
        ▼
  3. Empty StyleSpec()                                     (renderer defaults apply)
```

> **Important:** Passing a non-null inline `style` replaces the theme's slot outright rather than merging automatically. If you want to tweak a theme style instead of replacing it, read the base style and call `.merge(...)`:
>
> ```kotlin
> val base = LocalBirchTheme.current.style(DefaultStyleKeys.Button) ?: StyleSpec()
> val danger = base.merge(style { background(Color(0xFFD32F2Fu)) })
> ```

### Renderer fallbacks (when style is empty)

Fresh Birch apps remain readable with zero theme setup:
- **Web:** Neutral-modern CSS stylesheet (`--birch-*` variables + `prefers-color-scheme: dark`).
- **Android:** `MaterialTheme.colorScheme` defaults (wrapped by `setBirchContent`).
- **Desktop (raylib):** `RaylibDefaults` light/dark palette mirroring `BirchPresetThemes`.
- **Desktop (GTK4):** `GtkStyleSheetManager` light/dark `@define-color birch_*` palette.
- **iOS UIKit / SwiftUI:** System tints and default label/button appearance.

## Next steps

- Learn the full `style { }` DSL and `Paint` types in [Paint & the Style DSL](paint-and-style-dsl.md).
- Build reusable app themes in [Themes & Typed Tokens](themes-and-tokens.md).

## Key files & symbols

- `birch-core/src/commonMain/kotlin/birch/core/style/Style.kt` — `StyleSpec`, `StyleSpec.merge`, `style`
- `birch-core/src/commonMain/kotlin/birch/core/widgets/Widgets.kt` — `componentStyle`
- `birch-core/src/commonMain/kotlin/birch/core/style/Theme.kt` — `DefaultStyleKeys`, `LocalBirchTheme`
