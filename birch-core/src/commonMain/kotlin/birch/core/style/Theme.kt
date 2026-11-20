package birch.core.style

import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import birch.core.ui.Color
import birch.core.ui.Dp
import birch.core.ui.FontWeight
import birch.core.ui.TextStyle
import birch.core.ui.dp

/**
 * A typed, named design token. The set of tokens is open — apps declare their own
 * (there is no fixed Material-style scheme); the only contract is the key's type.
 * On web, the token name becomes a `--birch-<name>` CSS variable so plain CSS can restyle.
 */
public class TokenKey<T>(public val name: String) {
    override fun toString(): String = "TokenKey($name)"
}

public fun <T> tokenKey(name: String): TokenKey<T> = TokenKey(name)

/** Named style slot a theme can provide (e.g. a primary button look). */
public class StyleKey(public val name: String) {
    override fun toString(): String = "StyleKey($name)"
}

/** Style keys consulted by Birch's own components when no inline style is given. */
public object DefaultStyleKeys {
    public val Button: StyleKey = StyleKey("birch.button")
    public val Text: StyleKey = StyleKey("birch.text")
    public val Surface: StyleKey = StyleKey("birch.surface")
}

/**
 * An immutable theme: a typed token registry plus named [StyleSpec]s.
 * Provided through [LocalBirchTheme]; swapping the theme recomposes readers.
 */
public class BirchTheme internal constructor(
    private val tokens: Map<TokenKey<*>, Any>,
    private val styles: Map<StyleKey, StyleSpec>,
) {
    /** Reads a token, failing loudly if it was never declared. */
    public operator fun <T> get(key: TokenKey<T>): T {
        val value = tokens[key] ?: error("Token '${key.name}' is not declared in this theme")
        @Suppress("UNCHECKED_CAST")
        return value as T
    }

    public fun <T> getOrNull(key: TokenKey<T>): T? {
        @Suppress("UNCHECKED_CAST")
        return tokens[key] as? T
    }

    public fun style(key: StyleKey): StyleSpec? = styles[key]

    public val allStyles: Map<StyleKey, StyleSpec> get() = styles

    /**
     * Declared tokens as `name -> value` pairs (values are [birch.core.ui.Color] or
     * [birch.core.ui.Dp]). Renderers use this to publish tokens as CSS variables
     * (`--birch-<name>`) — the documented styling-override contract.
     */
    public val tokenValues: Map<String, Any>
        get() = tokens.entries.associate { (key, value) -> key.name to value }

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
    public fun <T> token(key: TokenKey<T>, value: T) {
        tokens[key] = value as Any
    }

    /** Reads a previously declared token: `background = SolidColor(token(Accent))`. */
    public fun <T> token(key: TokenKey<T>): T {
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
 * Optional starter preset (semantic but tiny — deliberately *not* a Material scheme).
 * Apps can ignore it entirely and build themes from scratch with [birchTheme].
 */
public object BirchPresetThemes {
    public fun light(): BirchTheme = birchTheme {
        val accent = tokenKey<Color>("accent")
        val surface = tokenKey<Color>("surface")
        val onSurface = tokenKey<Color>("onSurface")
        val radius = tokenKey<Dp>("radius")

        token(accent, Color(0xFF3D5AFEu))
        token(surface, Color(0xFFFFFFFFu))
        token(onSurface, Color(0xFF1B1B1Fu))
        token(radius, 12.dp)

        style(DefaultStyleKeys.Surface) {
            background = SolidColor(token(surface))
            foreground = token(onSurface)
        }
        style(DefaultStyleKeys.Button) {
            background = SolidColor(token(accent))
            foreground = Color.White
            cornerRadius = token(radius)
            textStyle = TextStyle(fontWeight = FontWeight.Medium)
        }
        style(DefaultStyleKeys.Text) {
            foreground = token(onSurface)
        }
    }

    public fun dark(): BirchTheme = birchTheme {
        val accent = tokenKey<Color>("accent")
        val surface = tokenKey<Color>("surface")
        val onSurface = tokenKey<Color>("onSurface")
        val radius = tokenKey<Dp>("radius")

        token(accent, Color(0xFF7C93FFu))
        token(surface, Color(0xFF1B1D22u))
        token(onSurface, Color(0xFFECEFF4u))
        token(radius, 12.dp)

        style(DefaultStyleKeys.Surface) {
            background = SolidColor(token(surface))
            foreground = token(onSurface)
        }
        style(DefaultStyleKeys.Button) {
            background = SolidColor(token(accent))
            foreground = Color(0xFF10131Au)
            cornerRadius = token(radius)
            textStyle = TextStyle(fontWeight = FontWeight.Medium)
        }
        style(DefaultStyleKeys.Text) {
            foreground = token(onSurface)
        }
    }
}
