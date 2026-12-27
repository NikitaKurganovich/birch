# Units & Typography

Birch defines its own lightweight value types for lengths, colors, insets, and text styling so `birch-core` stays completely independent of `androidx.compose.ui`. `Dp` and `Color` are `@JvmInline value class` types with zero boxing overhead.

## `Dp` (Density-independent length)

Create lengths with `.dp` extensions on `Int` or `Float`:

```kotlin
val gap: Dp = 16.dp
val hairline: Dp = 0.5f.dp
val doubled: Dp = gap * 2f
val sum: Dp = 8.dp + 4.dp
```

- Special constants: `Dp.Zero` (`0f`) and `Dp.Unspecified` (`Float.NaN`).
- Check specification with `dp.isSpecified`.
- **Per-renderer scaling:** Each renderer maps `Dp` once at its boundary:
  - Web: `1.dp` → `1px`
  - Android: `1.dp` → `1 Compose Dp` (and `sp` for `TextStyle.fontSize` / `lineHeight`)
  - Desktop (GTK4): `1.dp` → `1px` logical pixel (GTK CSS / `FlexLiteLayoutEngine`)
  - iOS (UIKit / SwiftUI): `1.dp` → `1 pt`

## `Color` (ARGB)

`Color` wraps a 32-bit `0xAARRGGBB` `UInt`:

```kotlin
val accent = Color(0xFF3D5AFEu)                       // ARGB hex UInt
val translucent = accent.copy(alpha = 0.5f)           // channel copy
val rgb = Color(red = 61, green = 90, blue = 254)     // 0..255 ints, optional alpha: Float = 1f
val floats = Color(alpha = 1f, red = 0.24f, green = 0.35f, blue = 1f)
```

- Built-in constants: `Color.Transparent`, `Color.Black`, `Color.White`.
- Channel properties: `alpha`, `red`, `green`, `blue` (all `Float` in `0f..1f`).
- `Color(alpha, red, green, blue)` converts channels with `.roundToInt()` and coerces `NaN` safely to `0`, preventing rounding drift across repeated `.copy()` calls.

## `Padding` & `AbsolutePadding`

Structural inset data class backing `Modifier.padding(...)` using logical (RTL-aware) edges:

```kotlin
val p = Padding(start = 12.dp, top = 8.dp, end = 12.dp, bottom = 8.dp)
val totalH: Dp = p.horizontal // start + end
val totalV: Dp = p.vertical   // top + bottom
```

Constant: `Padding.Zero`. Most call sites use `Modifier.padding(...)` rather than constructing `Padding` directly.

For physical, non-RTL-mirrored insets (backing `Modifier.absolutePadding(...)`), use `AbsolutePadding(left, top, right, bottom)`.

## Typography (`TextStyle`)

`TextStyle` controls text rendering on `Text(...)` and inside `StyleSpec.textStyle`:

```kotlin
Text(
    text = "Heading",
    textStyle = TextStyle(
        fontSize = 24.dp,
        fontWeight = FontWeight.SemiBold,
        fontFamily = FontFamily.Default,
        color = Color(0xFF1B1B1Fu),
        textAlign = TextAlign.Center,
        lineHeight = 32.dp,
    ),
)
```

| Field | Type | Default | Notes |
|---|---|---|---|
| `fontSize` | `Dp` | `Dp.Unspecified` | Renderer fallback: browser default (web), Material3 (Android), GTK theme default (GTK4), `17pt` (iOS) |
| `fontWeight` | `FontWeight?` | `null` | `Thin`, `ExtraLight`, `Light`, `Normal`, `Medium`, `SemiBold`, `Bold`, `ExtraBold`, `Black` |
| `fontFamily` | `FontFamily?` | `null` | `Default`, `Serif`, `Monospace` (GTK4 maps `Serif`/`Monospace` via GTK CSS; SwiftUI scaffold uses system font) |
| `color` | `Color?` | `null` | Precedence on `Text(...)`: explicit `textStyle.color` > inline `style.foreground` > inline `style.textStyle.color` > inherited container foreground (`Button`, overlays, or explicit inline container `style.foreground`) > inherited container `textStyle.color` > theme `DefaultStyleKeys.Text` foreground > theme `DefaultStyleKeys.Text` textStyle color > platform default. Directly on `BirchTextNode`: `resolveTextColor(node.textStyle, node.style)` (`node.textStyle.color` > `style.foreground` > `style.textStyle.color`) |
| `textAlign` | `TextAlign?` | `null` | `Start`, `Center`, `End` |
| `lineHeight` | `Dp` | `Dp.Unspecified` | Applied on web, Android, and GTK4; currently ignored on iOS |

## Key files & symbols

- `birch-core/src/commonMain/kotlin/dev/babananick/birch/core/ui/Units.kt` — `Dp`, `Int.dp`, `Float.dp`, `Color`, `Padding`, `AbsolutePadding`, `TextStyle`, `FontWeight`, `FontFamily`, `TextAlign`
