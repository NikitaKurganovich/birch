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
  - Desktop (raylib): `1.dp` → `1 logical pixel`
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

## `Padding`

Structural inset data class backing `Modifier.padding(...)`:

```kotlin
val p = Padding(left = 12.dp, top = 8.dp, right = 12.dp, bottom = 8.dp)
val totalH: Dp = p.horizontal // left + right
val totalV: Dp = p.vertical   // top + bottom
```

Constant: `Padding.Zero`. Most call sites use `Modifier.padding(...)` rather than constructing `Padding` directly.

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
| `fontSize` | `Dp` | `Dp.Unspecified` | Renderer fallback: browser default (web), Material3 (Android), `16px` (raylib), GTK theme default (GTK4), `17pt` (iOS) |
| `fontWeight` | `FontWeight?` | `null` | `Thin`, `ExtraLight`, `Light`, `Normal`, `Medium`, `SemiBold`, `Bold`, `ExtraBold`, `Black` |
| `fontFamily` | `FontFamily?` | `null` | `Default`, `Serif`, `Monospace` (raylib uses bundled Noto Sans regardless; GTK4 maps `Serif`/`Monospace` via GTK CSS; SwiftUI scaffold uses system font) |
| `color` | `Color?` | `null` | Overridden if `StyleSpec.foreground` is also set |
| `textAlign` | `TextAlign?` | `null` | `Start`, `Center`, `End` |
| `lineHeight` | `Dp` | `Dp.Unspecified` | Applied on web, Android, and GTK4; currently ignored on raylib and iOS |

> **Raylib weight mapping:** `birch-raylib` bundles Noto Sans Regular and SemiBold. Weights `>= FontWeight.SemiBold` use SemiBold; lighter weights (including `Medium`) use Regular.

## Key files & symbols

- `birch-core/src/commonMain/kotlin/birch/core/ui/Units.kt` — `Dp`, `Int.dp`, `Float.dp`, `Color`, `Padding`, `TextStyle`, `FontWeight`, `FontFamily`, `TextAlign`
