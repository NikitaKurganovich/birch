# Birch Theming & Styling

Birch separates **structure** from **paint** as strictly as possible. This document
covers the semantics of both, the typed token system, and how themes map onto the
native platform renderers.

## 1. Modifier = structure, Style = paint

A Birch widget accepts two orthogonal inputs:

```kotlin
Column(
    modifier = Modifier.padding(all = 24.dp).grow(1f),  // structure only
    spacing = 16.dp,
) { ... }

Button(
    style = style {                                     // paint only
        background = SolidColor(Colors.accent)
        cornerRadius = 12.dp
        foreground = Color.White
    },
    onClick = { ... },
) { ... }
```

They are applied through separate code paths in every renderer — CSS layout
properties vs. background/border/opacity styles, Compose *layout* modifiers vs.
`Brush`, stack margins vs. layer fills — so paint can never influence layout or
vice versa. Structural instructions available in v1:

| Element                      | Meaning                                        |
|------------------------------|------------------------------------------------|
| `PaddingElement`             | insets, consumed by the layout phase           |
| `SizeElement(width, height)` | explicit sizing (unspecified side = measured)  |
| `GrowElement(weight)`        | flex-grow along the parent's main axis         |

Paint lives in `StyleSpec` (`background`, `foreground`, `cornerRadius`,
`borderWidth`, `borderColor`, `textStyle`, `opacity`) and is consumed only by the
painting phase of each renderer.

## 2. The paint vocabulary

```kotlin
public sealed interface Paint {
    class Solid(color: Color)
    class Gradient(colors: List<Color>, angleDegrees: Float = 0f)
    object Glass
}

// sugar:
style { background = SolidColor(Color.Red) }        // == Paint.Solid
```

Because `Paint` is Birch-owned, each renderer maps it best-effort natively:

| Renderer | Solid             | Gradient                       | Glass                            |
|----------|-------------------|--------------------------------|----------------------------------|
| DOM      | css `background`  | css `linear-gradient()`        | `backdrop-filter` blur + scrim   |
| Compose  | `SolidColor`      | `Brush.linearGradient`         | translucent white scrim (v1)     |
| raylib   | rect fill         | first→last blended fill        | translucent white scrim (v1)     |
| UIKit    | layer background  | layer background (blend)       | scrim in v1; `UIGlassEffect` v2  |

## 3. Typed tokens

Themes are typed and open — there is no fixed Material scheme. A token is a
`TokenKey<T>` created with `tokenKey<T>(name)`; on web, the name becomes a
`--birch-<name>` CSS variable so plain CSS can restyle themed surfaces.

```kotlin
val Accent = tokenKey<Color>("accent")
val Surface = tokenKey<Color>("surface")
val OnSurface = tokenKey<Color>("onSurface")
val Radius = tokenKey<Dp>("radius")
```

## 4. Themes

A theme registers tokens first, then named styles that may read those tokens:

```kotlin
val appTheme = birchTheme {
    token(Accent, Color(0xFF3D5AFEu))
    token(Surface, Color(0xFFFFFFFFu))
    token(OnSurface, Color(0xFF1B1B1Fu))
    token(Radius, 12.dp)

    style(DefaultStyleKeys.Surface) {
        background = SolidColor(token(Surface))
        foreground = token(OnSurface)
    }
    style(DefaultStyleKeys.Button) {
        background = SolidColor(token(Accent))
        foreground = Color.White
        cornerRadius = token(Radius)
        textStyle = TextStyle(fontWeight = FontWeight.Medium)
    }
}
```

Notes:

- `ThemeBuilder` is deliberately **not** `@BirchStyleDsl`-annotated so that
  `style { … }` blocks can read `token(key)` from the enclosing builder.
- `BirchPresetThemes.light()` is the tiny semantic starter preset (accent /
  surface / onSurface / radius) — use it or ignore it.
- Reading an undeclared token throws with the token name, failing loudly.

The theme flows through `LocalBirchTheme` (a `staticCompositionLocalOf`), so
swapping the provider recomposes exactly the widgets that read styles/tokens.

## 5. Resolution precedence

`componentStyle(key, inline)` in `widgets/Widgets.kt` resolves the effective
`StyleSpec` for every built-in component:

1. **inline** `style { }` passed to the widget — wins outright
2. else the **theme style** bound to the widget's `StyleKey`
   (`DefaultStyleKeys.Button` / `.Text` / `.Surface`)
3. else **empty** `StyleSpec()` → the renderer's built-in defaults kick in

Renderer fallbacks keep fresh projects visible without any theme: the DOM leans on
browser CSS defaults, the Android mirror falls back to Material3 tokens, raylib to
warm gray, UIKit to system tints.

## 6. Density

`Dp` is density-agnostic and each renderer scales once, in its mapping code:
web = 1dp → 1px, Android = 1dp → 1 Compose dp, raylib = 1dp → 1 pixel (v1),
UIKit = 1dp → 1pt. Renderer code never reinterprets a Birch unit as device
density; that decision is made once per renderer.

## 7. Web default stylesheet (the CSS contract)

`startBirchWeb(defaultStyles = true)` (the default) injects a small stylesheet
that makes fresh projects look right with zero theme code. It is a **contract**:

- Every Birch widget class (`birch-root`, `birch-box`, `birch-column`,
  `birch-row`, `birch-text`, `birch-button`, `birch-spacer`) gets neutral-modern
  layout chrome (flex defaults, hover/active/focus-visible/disabled states).
- Style tokens ride `--birch-<name>` custom properties: any token registered via
  `tokenKey<Color>("accent")` can be overridden from plain CSS
  (`:root { --birch-accent: #e91e63; }`) without touching Kotlin.
- Dark fallbacks follow `prefers-color-scheme: dark` until an app sets its own
  colors.

`ThemeCssSync` (installed by `startBirchWeb`) writes the active theme's token
values as `--birch-<name>` variables on `:root` and drops variables for tokens
the theme no longer declares. Apps that style everything in Kotlin can pass
`defaultStyles = false` to skip the stylesheet.

## 8. Device theme

The host reports, the app decides (ROADMAP C2): Birch never switches themes on
its own. Hosts observe the OS light/dark mode and publish it through
`LocalDeviceTheme`:

- Web: `observeDeviceTheme()` — `matchMedia('(prefers-color-scheme: dark)')` +
  change listener.
- Android: `rememberDeviceTheme()` — the configuration's night-mode mask.
- iOS: a hidden `TraitObservingView` pushes `traitCollectionDidChange` updates.
- raylib: no OS signal in v1 — defaults to light; apps set
  `LocalDeviceTheme`/`rememberPresetTheme(BirchPresetThemes.dark())` explicitly.

Apps read it with `LocalDeviceTheme.current` and choose a preset
(`BirchPresetThemes.light()` / `.dark()`) or build their own; `BirchTheme.tokenValues`
exposes a theme's declared tokens for non-widget uses (e.g. `ThemeCssSync`).
