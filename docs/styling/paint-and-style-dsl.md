# Paint & the Style DSL

`StyleSpec` is an immutable data record describing how a widget is painted. Build it inline with the `style { }` DSL or register reusable specs inside a `birchTheme { }`.

## The `style { }` DSL

```kotlin
import birch.core.style.Paint
import birch.core.style.SolidColor
import birch.core.style.style
import birch.core.ui.*

val cardStyle = style {
    background = SolidColor(Color(0xFFF4F6FAu)) // or shorthand: background(Color(0xFFF4F6FAu))
    foreground = Color(0xFF1B1B1Fu)
    cornerRadius = 12.dp
    borderWidth = 1.dp
    borderColor = Color(0xFFD0D7E2u)
    opacity = 0.95f
    textStyle = TextStyle(fontSize = 14.dp, fontWeight = FontWeight.Medium)
}
```

### `StyleSpec` fields

| Property | Type | Meaning |
|---|---|---|
| `background` | `Paint?` | Surface fill (`Paint.Solid`, `Paint.Gradient`, or `Paint.Glass`) |
| `foreground` | `Color?` | Primary content/text color (takes precedence over `TextStyle.color`) |
| `cornerRadius` | `Dp?` | Rounded corner radius |
| `borderWidth` | `Dp?` | Outline stroke thickness (`> 0.dp` to render) |
| `borderColor` | `Color?` | Outline color (defaults to `Color.Transparent` if omitted) |
| `textStyle` | `TextStyle?` | Typography defaults applied to text inside the styled element |
| `opacity` | `Float?` | Subtree opacity multiplier (`0f..1f`), used by `Crossfade` and `AnimatedVisibility` |

`StyleBuilder` also provides a convenience method `background(color: Color)` equivalent to `background = SolidColor(color)`.

## Combining styles with `merge`

`StyleSpec.merge(over)` returns a new `StyleSpec` where every non-null field on `over` wins:

```kotlin
val base = style {
    background(Color(0xFF3D5AFEu))
    foreground = Color.White
    cornerRadius = 10.dp
}
val disabledLook = base.merge(style { opacity = 0.45f })
```

## The `Paint` vocabulary

`Paint` is a sealed interface owned by `birch-core`:

```kotlin
sealed interface Paint {
    data class Solid(val color: Color) : Paint
    data class Gradient(val colors: List<Color>, val angleDegrees: Float = 0f) : Paint
    data object Glass : Paint
}
```

Helper function: `SolidColor(color)` returns `Paint.Solid(color)`.

### Cross-renderer `Paint` mapping

Each renderer translates `Paint` using its native graphics capabilities:

| Renderer | `Paint.Solid` | `Paint.Gradient` | `Paint.Glass` |
|---|---|---|---|
| **Web (`birch-web`)** | CSS `background` (`rgba(...)`) | CSS `linear-gradient(<angle>deg, ...)` | `backdrop-filter: blur(16px) saturate(1.4)` + translucent white scrim (`0.22`) |
| **Android (`birch-android`)** | `SolidColor` brush | `Brush.linearGradient` *(angle ignored in v1)* | Translucent white scrim (`0.22` alpha) |
| **Desktop (`birch-raylib`)** | `DrawRectangleRounded` solid fill | Blended midpoint of first & last color *(v1 approximation)* | Translucent white scrim (`0x38FFFFFF`) |
| **Desktop (`birch-gtk`)** | CSS `background-color` | CSS `linear-gradient(<angle>deg, ...)` | Translucent white scrim (`rgba(255, 255, 255, 0.22)`) |
| **iOS UIKit (`birch-ios`)** | `UIView.backgroundColor` | Blended midpoint of first & last color *(v1 approximation)* | Translucent white scrim (`0.35` alpha; `UIGlassEffect` planned) |
| **iOS SwiftUI (`birch-swiftui`)** | `.background(color, in: RoundedRectangle)` | Blended midpoint of first & last color *(scaffold)* | Translucent white scrim (`0x59FFFFFF`) |

> **Paint covers padding:** Like CSS, `StyleSpec` backgrounds and borders paint behind a widget's structural padding on every renderer (on Android, `paintModifier()` is applied before `toAndroidxModifier()`; on SwiftUI, `.birchPaint` wraps `.birchPadding`).

## Key files & symbols

- `birch-core/src/commonMain/kotlin/birch/core/style/Style.kt` — `Paint`, `Paint.Solid`, `Paint.Gradient`, `Paint.Glass`, `SolidColor`, `StyleSpec`, `StyleSpec.merge`, `StyleBuilder`, `BirchStyleDsl`, `style`
