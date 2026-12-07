# Themes & Typed Tokens

Birch does not lock your app into Material Design or any fixed color scheme. Instead, a `BirchTheme` is an immutable registry of **typed design tokens** (`TokenKey<T>`) and **named style slots** (`StyleKey`) delivered through `LocalBirchTheme`.

## 1. Declare typed tokens

Create keys anywhere in your shared code with `tokenKey<T>(name)`:

```kotlin
import dev.babananick.birch.core.style.tokenKey
import dev.babananick.birch.core.ui.Color
import dev.babananick.birch.core.ui.Dp

object AppTokens {
    val Accent = tokenKey<Color>("accent")
    val Surface = tokenKey<Color>("surface")
    val OnSurface = tokenKey<Color>("onSurface")
    val CardRadius = tokenKey<Dp>("cardRadius")
}
```

On the web renderer, every declared `Color` and `Dp` token is automatically published to `:root` as a `--birch-<name>` CSS custom property (see [Web CSS Contract](web-css-contract.md)); `birch-gtk` similarly exports `Color` tokens as `@define-color birch_<snake_case>` definitions (see [Desktop Renderer (`birch-gtk`)](../renderers/desktop-gtk.md)).

## 2. Build a theme with `birchTheme { }`

Register tokens first, then define styles that read those tokens via `token(key)`:

```kotlin
import dev.babananick.birch.core.style.*
import dev.babananick.birch.core.ui.*

val BrandStyleKey = StyleKey("app.card")

val MyTheme = birchTheme {
    token(AppTokens.Accent, Color(0xFF3D5AFEu))
    token(AppTokens.Surface, Color(0xFFFFFFFFu))
    token(AppTokens.OnSurface, Color(0xFF1B1B1Fu))
    token(AppTokens.CardRadius, 12.dp)

    style(DefaultStyleKeys.Surface) {
        background = SolidColor(token(AppTokens.Surface))
        foreground = token(AppTokens.OnSurface)
    }
    style(DefaultStyleKeys.Button) {
        background = SolidColor(token(AppTokens.Accent))
        foreground = Color.White
        cornerRadius = token(AppTokens.CardRadius)
        textStyle = TextStyle(fontWeight = FontWeight.Medium)
    }
    style(DefaultStyleKeys.Text) {
        foreground = token(AppTokens.OnSurface)
    }
    style(BrandStyleKey) {
        background = SolidColor(token(AppTokens.Surface))
        cornerRadius = token(AppTokens.CardRadius)
        borderWidth = 1.dp
        borderColor = Color(0xFFDDE2ECu)
    }
}
```

Rules to know:
- **Declare tokens before reading them:** Calling `token(key)` before registering it throws immediately with the token name.
- **Fail-loud lookups:** Reading `theme[key]` for an undeclared token throws; use `theme.getOrNull(key)` when a token is optional.
- **Built-in style slots (`DefaultStyleKeys`):** Birch's built-in widgets automatically read `DefaultStyleKeys.Button`, `DefaultStyleKeys.Text`, `DefaultStyleKeys.Surface` (`Box`, `Column`, `Row`, `ScrollableColumn`, `LazyColumn`, `LazyRow`, `Host`), `DefaultStyleKeys.Switch`, `DefaultStyleKeys.Checkbox`, and `DefaultStyleKeys.RadioButton` when no inline `style` is passed. `BirchPresetThemes` leaves `Switch`, `Checkbox`, and `RadioButton` unset so native platform controls retain their native appearance while still supporting opt-in theme overrides.

## 3. Provide and consume the theme

Provide your theme using standard Compose `CompositionLocalProvider`:

```kotlin
CompositionLocalProvider(LocalBirchTheme provides MyTheme) {
    val theme = LocalBirchTheme.current
    val accent: Color = theme[AppTokens.Accent]
    val cardStyle: StyleSpec? = theme.style(BrandStyleKey)

    Column(style = cardStyle) {
        Text("Themed card")
        Button(onClick = {}) { Text("Primary") }
    }
}
```

Because `LocalBirchTheme` is a `staticCompositionLocalOf`, swapping themes cleanly recomposes the subtree that reads it.

## 4. Built-in starter presets (`BirchPresetThemes`)

If you want a ready-made neutral palette without writing a theme from scratch, Birch ships two minimal presets:
- `BirchPresetThemes.light()` — Accent `#3D5AFE`, surface `#FFFFFF`, onSurface `#1B1B1F`, radius `12.dp`.
- `BirchPresetThemes.dark()` — Accent `#7C93FF`, surface `#1B1D22`, onSurface `#ECEFF4`, radius `12.dp`.

Both define tokens `"accent"`, `"surface"`, `"onSurface"`, and `"radius"` plus styles for `Surface`, `Button`, and `Text`.

## Key files & symbols

- `birch-core/src/commonMain/kotlin/dev/babananick/birch/core/style/Theme.kt` — `TokenKey`, `tokenKey`, `StyleKey`, `DefaultStyleKeys`, `BirchTheme`, `ThemeBuilder`, `birchTheme`, `LocalBirchTheme`, `BirchPresetThemes`
