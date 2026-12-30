package dev.babananick.birch.core.style

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import dev.babananick.birch.core.ui.Color
import dev.babananick.birch.core.ui.Dp
import dev.babananick.birch.core.ui.FontWeight
import dev.babananick.birch.core.ui.TextStyle
import dev.babananick.birch.core.ui.dp

/**
 * A typed, named design token. The set of tokens is open — apps declare their own
 * (there is no fixed Material-style scheme); the only contract is the key's type.
 * On web, the token name becomes a `--birch-<name>` CSS variable so plain CSS can restyle.
 */
@Immutable
public class TokenKey<T : Any>(public val name: String) {
    override fun toString(): String = "TokenKey($name)"
}

public fun <T : Any> tokenKey(name: String): TokenKey<T> = TokenKey(name)

/** Named style slot a theme can provide (e.g. a primary button look). */
@Immutable
public class StyleKey(public val name: String) {
    override fun toString(): String = "StyleKey($name)"
}

/** Style keys consulted by Birch's own components when no inline style is given. */
public object DefaultStyleKeys {
    public val Button: StyleKey = StyleKey("birch.button")
    public val Text: StyleKey = StyleKey("birch.text")
    public val Surface: StyleKey = StyleKey("birch.surface")
    public val Switch: StyleKey = StyleKey("birch.switch")
    public val Checkbox: StyleKey = StyleKey("birch.checkbox")
    public val RadioButton: StyleKey = StyleKey("birch.radioButton")
    public val Dialog: StyleKey = StyleKey("birch.dialog")
    public val BottomSheet: StyleKey = StyleKey("birch.bottomSheet")
    public val Popup: StyleKey = StyleKey("birch.popup")
    public val BasicTextField: StyleKey = StyleKey("birch.basicTextField")
    public val TextField: StyleKey = StyleKey("birch.textField")
    public val OutlinedTextField: StyleKey = StyleKey("birch.outlinedTextField")
    public val Image: StyleKey = StyleKey("birch.image")
}

/**
 * An immutable theme: a typed token registry plus named [StyleSpec]s.
 * Provided through [LocalBirchTheme]; swapping the theme recomposes readers.
 */
@Immutable
public class BirchTheme internal constructor(
    private val tokens: Map<TokenKey<*>, Any>,
    private val styles: Map<StyleKey, StyleSpec>,
) {
    /** Reads a token, failing loudly if it was never declared. */
    public operator fun <T : Any> get(key: TokenKey<T>): T {
        val value = tokens[key] ?: error("Token '${key.name}' is not declared in this theme")
        @Suppress("UNCHECKED_CAST")
        return value as T
    }

    public fun <T : Any> getOrNull(key: TokenKey<T>): T? {
        @Suppress("UNCHECKED_CAST")
        return tokens[key] as? T
    }

    public fun style(key: StyleKey): StyleSpec? = styles[key]

    public val allStyles: Map<StyleKey, StyleSpec> get() = styles

    /**
     * Declared tokens as `name -> value` pairs (values are [dev.babananick.birch.core.ui.Color] or
     * [dev.babananick.birch.core.ui.Dp]). Renderers use this to publish tokens as CSS variables
     * (`--birch-<name>`) — the documented styling-override contract.
     */
    public val tokenValues: Map<String, Any> =
        tokens.entries.associate { (key, value) -> key.name to value }

    public companion object {
        public val Empty: BirchTheme = BirchTheme(emptyMap(), emptyMap())
    }
}

// NOTE: deliberately NOT marked @BirchStyleDsl — style blocks must be able to read
// `token(...)` from the enclosing ThemeBuilder implicit receiver.
public class ThemeBuilder internal constructor() {
    private val tokens = mutableMapOf<TokenKey<*>, Any>()
    private val styles = mutableMapOf<StyleKey, StyleSpec>()

    /** Declares (or overrides) a token. Tokens must be declared before styles use them. */
    public fun <T : Any> token(key: TokenKey<T>, value: T) {
        tokens[key] = value
    }

    /** Reads a previously declared token: `background = SolidColor(token(Accent))`. */
    public fun <T : Any> token(key: TokenKey<T>): T {
        val value = tokens[key] ?: error("Token '${key.name}' used before declaration")
        @Suppress("UNCHECKED_CAST")
        return value as T
    }

    /** Registers the look for a named style slot. */
    public fun style(key: StyleKey, block: StyleBuilder.() -> Unit) {
        styles[key] = style(block)
    }

    internal fun build(): BirchTheme = BirchTheme(tokens.toMap(), styles.toMap())
}

public fun birchTheme(block: ThemeBuilder.() -> Unit): BirchTheme = ThemeBuilder().apply(block).build()

public val LocalBirchTheme: ProvidableCompositionLocal<BirchTheme> =
    staticCompositionLocalOf { BirchTheme.Empty }

/**
 * Host hook invoked when a widget resolves its theme from [LocalBirchTheme]
 * inside composition — allows the web host (`ThemeCssSync`) to observe themes
 * provided inside `content()` via `CompositionLocalProvider(LocalBirchTheme provides ...)`.
 */
public val LocalBirchThemeSync: ProvidableCompositionLocal<((BirchTheme) -> Unit)?> =
    staticCompositionLocalOf { null }

/**
 * Optional starter preset (semantic but tiny — deliberately *not* a Material scheme).
 * Apps can ignore it entirely and build themes from scratch with [birchTheme].
 */
public object BirchPresetThemes {
    public val Accent: TokenKey<Color> = tokenKey("accent")
    public val Surface: TokenKey<Color> = tokenKey("surface")
    public val OnSurface: TokenKey<Color> = tokenKey("onSurface")
    public val Error: TokenKey<Color> = tokenKey("error")
    public val Radius: TokenKey<Dp> = tokenKey("radius")

    public val Light: BirchTheme = birchTheme {
        token(Accent, Color(0xFF3D5AFEu))
        token(Surface, Color(0xFFFFFFFFu))
        token(OnSurface, Color(0xFF1B1B1Fu))
        token(Radius, 12.dp)
        token(Error, Color(0xFFB3261Eu))
        textFieldStyles(Color(0xFFF1F1F2u))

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
        style(DefaultStyleKeys.Text) {
            foreground = token(OnSurface)
        }
        style(DefaultStyleKeys.Dialog) {
            background = SolidColor(token(Surface))
            foreground = token(OnSurface)
            cornerRadius = 16.dp
            borderWidth = 1.dp
            borderColor = Color(0x1F000000u)
        }
        style(DefaultStyleKeys.BottomSheet) {
            background = SolidColor(token(Surface))
            foreground = token(OnSurface)
            cornerRadius = 20.dp
            borderWidth = 1.dp
            borderColor = Color(0x18000000u)
        }
        style(DefaultStyleKeys.Popup) {
            background = SolidColor(token(Surface))
            foreground = token(OnSurface)
            cornerRadius = token(Radius)
            borderWidth = 1.dp
            borderColor = Color(0x22000000u)
        }
    }

    public val Dark: BirchTheme = birchTheme {
        token(Accent, Color(0xFF7C93FFu))
        token(Surface, Color(0xFF1B1D22u))
        token(OnSurface, Color(0xFFECEFF4u))
        token(Radius, 12.dp)
        token(Error, Color(0xFFF2B8B5u))
        textFieldStyles(Color(0xFF282A2Fu))

        style(DefaultStyleKeys.Surface) {
            background = SolidColor(token(Surface))
            foreground = token(OnSurface)
        }
        style(DefaultStyleKeys.Button) {
            background = SolidColor(token(Accent))
            foreground = Color(0xFF10131Au)
            cornerRadius = token(Radius)
            textStyle = TextStyle(fontWeight = FontWeight.Medium)
        }
        style(DefaultStyleKeys.Text) {
            foreground = token(OnSurface)
        }
        style(DefaultStyleKeys.Dialog) {
            background = SolidColor(Color(0xFF23262Eu))
            foreground = token(OnSurface)
            cornerRadius = 16.dp
            borderWidth = 1.dp
            borderColor = Color(0x28FFFFFFu)
        }
        style(DefaultStyleKeys.BottomSheet) {
            background = SolidColor(Color(0xFF23262Eu))
            foreground = token(OnSurface)
            cornerRadius = 20.dp
            borderWidth = 1.dp
            borderColor = Color(0x22FFFFFFu)
        }
        style(DefaultStyleKeys.Popup) {
            background = SolidColor(Color(0xFF262A33u))
            foreground = token(OnSurface)
            cornerRadius = token(Radius)
            borderWidth = 1.dp
            borderColor = Color(0x2CFFFFFFu)
        }
    }

    public fun light(): BirchTheme = Light

    public fun dark(): BirchTheme = Dark
}

private fun ThemeBuilder.textFieldStyles(filledBackground: Color) {
    val textColor = token(BirchPresetThemes.OnSurface)
    val indicatorColor = textColor.copy(alpha = 0.55f)
    style(DefaultStyleKeys.BasicTextField) {
        foreground = textColor
    }
    style(DefaultStyleKeys.TextField) {
        background = SolidColor(filledBackground)
        foreground = textColor
        cornerRadius = 10.dp
        borderWidth = 1.dp
        borderColor = indicatorColor
    }
    style(DefaultStyleKeys.OutlinedTextField) {
        background = SolidColor(Color.Transparent)
        foreground = textColor
        cornerRadius = 10.dp
        borderWidth = 1.dp
        borderColor = indicatorColor
    }
}
