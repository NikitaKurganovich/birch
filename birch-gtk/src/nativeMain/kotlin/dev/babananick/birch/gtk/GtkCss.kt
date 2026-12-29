@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlin.concurrent.atomics.ExperimentalAtomicApi::class)

package dev.babananick.birch.gtk

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import dev.babananick.birch.core.BirchComposable
import dev.babananick.birch.core.style.BirchTheme
import dev.babananick.birch.core.style.BirchThemeSync
import dev.babananick.birch.core.style.DefaultStyleKeys
import dev.babananick.birch.core.style.DeviceTheme
import dev.babananick.birch.core.style.LocalBirchTheme
import dev.babananick.birch.core.style.LocalBirchThemeSyncController
import dev.babananick.birch.core.style.Paint
import dev.babananick.birch.core.style.StyleSpec
import dev.babananick.birch.core.style.resolveTextColor
import dev.babananick.birch.core.ui.Color
import dev.babananick.birch.core.ui.Dp
import dev.babananick.birch.core.ui.FontFamily
import dev.babananick.birch.core.ui.FontSource
import dev.babananick.birch.core.ui.FontWeight
import dev.babananick.birch.core.ui.ResolvedModifier
import dev.babananick.birch.core.ui.TextStyle
import dev.babananick.birch.gtk.cinterop.GdkDisplay
import dev.babananick.birch.gtk.cinterop.GtkCssProvider
import dev.babananick.birch.gtk.cinterop.GtkWidget
import dev.babananick.birch.gtk.cinterop.birch_gtk_css_provider_load_path
import dev.babananick.birch.gtk.cinterop.birch_gtk_css_provider_load_string
import dev.babananick.birch.gtk.cinterop.birch_gtk_css_provider_new
import dev.babananick.birch.gtk.cinterop.birch_gtk_display_add_css_provider
import dev.babananick.birch.gtk.cinterop.birch_gtk_display_remove_css_provider
import dev.babananick.birch.gtk.cinterop.birch_gtk_font_family_from_pango_font
import dev.babananick.birch.gtk.cinterop.birch_gtk_font_register_bytes
import dev.babananick.birch.gtk.cinterop.birch_gtk_font_register_file
import dev.babananick.birch.gtk.cinterop.birch_gtk_free_string
import dev.babananick.birch.gtk.cinterop.birch_gtk_object_unref
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_add_css_class
import dev.babananick.birch.gtk.cinterop.birch_gtk_widget_remove_css_class
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.toKString
import kotlinx.cinterop.usePinned
import kotlin.concurrent.atomics.AtomicLong
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.math.roundToInt

private const val PRIORITY_BASE = 600u       // GTK_STYLE_PROVIDER_PRIORITY_APPLICATION
internal const val PRIORITY_THEME_TOKENS = 601u
private const val PRIORITY_USER_CSS = 602u
private const val PRIORITY_NODE_INLINE = 603u

private val nextSessionIdCounter = AtomicLong(1L)

internal fun nextGtkSessionId(): Long = nextSessionIdCounter.fetchAndAdd(1L)

/**
 * Reference-counted shared base `GtkCssProvider` per `GdkDisplay` for embedded
 * Birch widgets, avoiding duplicate global stylesheet parsing and preventing
 * `window.birch-window` pollution in host GTK4 windows.
 */
private object SharedEmbeddedBaseCss {
    private class Entry(
        val display: CPointer<GdkDisplay>,
        val provider: CPointer<GtkCssProvider>,
        var refCount: Int,
    )

    private val entries = mutableMapOf<Long, Entry>()

    fun acquire(display: CPointer<GdkDisplay>): Boolean {
        val key = display.rawValue.toLong()
        val existing = entries[key]
        if (existing != null) {
            existing.refCount++
            return false
        }
        val provider = birch_gtk_css_provider_new() ?: return false
        birch_gtk_css_provider_load_string(provider, buildEmbeddedBaseStylesheet())
        birch_gtk_display_add_css_provider(display, provider, PRIORITY_BASE)
        entries[key] = Entry(display, provider, refCount = 1)
        return true
    }

    fun release(display: CPointer<GdkDisplay>) {
        val key = display.rawValue.toLong()
        val entry = entries[key] ?: return
        entry.refCount--
        if (entry.refCount <= 0) {
            entries.remove(key)
            birch_gtk_display_remove_css_provider(entry.display, entry.provider)
            birch_gtk_object_unref(entry.provider)
        }
    }

    fun activeCountForDisplay(display: CPointer<GdkDisplay>): Int =
        entries[display.rawValue.toLong()]?.refCount ?: 0
}

internal fun sharedEmbeddedBaseRefCount(display: CPointer<GdkDisplay>?): Int =
    if (display == null) 0 else SharedEmbeddedBaseCss.activeCountForDisplay(display)

internal fun gtkColor(c: Color): String {
    val r = (c.red * 255f).roundToInt().coerceIn(0, 255)
    val g = (c.green * 255f).roundToInt().coerceIn(0, 255)
    val b = (c.blue * 255f).roundToInt().coerceIn(0, 255)
    val a = (c.alpha * 1000f).roundToInt().coerceIn(0, 1000) / 1000.0
    return "rgba($r, $g, $b, $a)"
}

internal fun gtkPaintCss(paint: Paint): List<String> = when (paint) {
    is Paint.Solid -> listOf(
        "background-image: none;",
        "background-color: ${gtkColor(paint.color)};",
    )
    is Paint.Gradient -> when (paint.colors.size) {
        0 -> listOf(
            "background-image: none;",
            "background-color: transparent;",
        )
        1 -> listOf(
            "background-image: none;",
            "background-color: ${gtkColor(paint.colors[0])};",
        )
        else -> listOf(
            "background-color: transparent;",
            "background-image: linear-gradient(${paint.angleDegrees}deg, ${paint.colors.joinToString(", ") { gtkColor(it) }});",
        )
    }
    is Paint.Glass -> listOf(
        "background-image: none;",
        "background-color: rgba(255, 255, 255, 0.22);",
    )
}

/**
 * Registers custom fonts (bytes/files) with Fontconfig once per distinct source and
 * resolves the CSS `font-family` name for a [FontSource]. [FontSource.System] is
 * handled by the generic serif/monospace mapping in [buildNodeRuleCss] (unquoted
 * CSS generics), so it resolves to null here.
 */
internal object GtkFontRegistry {
    private data class ByteFontKey(val hash: ULong, val size: Int)

    private val bytesFamilies = mutableMapOf<ByteFontKey, String>()
    private val fileFamilies = mutableMapOf<String, String>()

    private fun fnv1a64(data: ByteArray): ULong {
        var hash = 14695981039346656037UL
        for (b in data) {
            hash = hash xor (b.toUByte().toULong())
            hash *= 1099511628211UL
        }
        return hash
    }

    fun cssFamily(source: FontSource): String? = when (source) {
        // Generic keywords are emitted unquoted by [buildNodeRuleCss]; quoting
        // them here would request a family literally named "serif".
        is FontSource.System -> null
        is FontSource.Named -> source.familyName.takeIf { it.isNotBlank() }
        is FontSource.Bytes -> {
            if (source.data.isEmpty()) {
                source.familyHint
            } else {
                val hash = fnv1a64(source.data)
                val key = ByteFontKey(hash, source.data.size)
                bytesFamilies[key] ?: run {
                    val registered = source.data.usePinned { pinned ->
                        birch_gtk_font_register_bytes(
                            pinned.addressOf(0).reinterpret<kotlinx.cinterop.UByteVar>(),
                            source.data.size.toULong(),
                            hash,
                            source.familyHint,
                        )
                    }
                    val family = registered?.toKString()?.also { birch_gtk_free_string(registered) }
                        ?: source.familyHint
                    if (family != null) {
                        bytesFamilies[key] = family
                    }
                    family
                }
            }
        }
        is FontSource.FilePath -> fileFamilies[source.path] ?: run {
            val registered = birch_gtk_font_register_file(source.path, null)
            val family = registered?.toKString()?.also { birch_gtk_free_string(registered) }
            if (family != null) {
                fileFamilies[source.path] = family
            }
            family
        }
        is FontSource.PlatformHandle -> when (val handle = source.handle) {
            is String -> handle.takeIf { it.isNotBlank() }
            is CPointer<*> -> {
                val registered = birch_gtk_font_family_from_pango_font(handle)
                registered?.toKString()?.also { birch_gtk_free_string(registered) }
            }
            else -> null
        }
    }
}

/** Escapes a value for a single-quoted CSS string (backslashes first). */
internal fun cssQuotedString(value: String): String = buildString(value.length + 2) {
    append('\'')
    for (c in value) when (c) {
        '\\' -> append("\\\\")
        '\'' -> append("\\'")
        '\n' -> append("\\A ")
        '\u000c' -> append("\\c ")
        '\r', '\u0000' -> {}
        else -> append(c)
    }
    append('\'')
}

internal fun gtkFontWeight(weight: FontWeight): Int = when (weight) {
    FontWeight.Thin -> 100
    FontWeight.ExtraLight -> 200
    FontWeight.Light -> 300
    FontWeight.Normal -> 400
    FontWeight.Medium -> 500
    FontWeight.SemiBold -> 600
    FontWeight.Bold -> 700
    FontWeight.ExtraBold -> 800
    FontWeight.Black -> 900
}

private val GTK_TOKEN_CAMEL_REGEX = Regex("([a-z0-9])([A-Z])")
private val GTK_TOKEN_NON_ALNUM_REGEX = Regex("[^a-z0-9]+")

/**
 * Normalizes a [dev.babananick.birch.core.style.TokenKey] name for GTK `@define-color`:
 * splits camelCase boundaries before lowercasing so both `tokenKey("onSurface")`
 * and `tokenKey("on-surface")` map to `@define-color birch_on_surface ...`.
 */
internal fun gtkTokenName(name: String): String =
    name.replace(GTK_TOKEN_CAMEL_REGEX, "$1_$2")
        .lowercase()
        .replace(GTK_TOKEN_NON_ALNUM_REGEX, "_")
        .trim('_')

private val COMMON_STRUCTURAL_CSS = """
    .birch-box, .birch-column, .birch-row, .birch-spacer, .birch-host {
        background-color: transparent;
        background-image: none;
    }
    .birch-scroll, .birch-lazy-list, .birch-lazy-canvas, .birch-lazy-item {
        background-color: transparent;
        background-image: none;
    }
    .birch-text {
        color: inherit;
    }
    button.birch-button {
        background-image: none;
        box-shadow: none;
        border-style: none;
        border-width: 0px;
        min-width: 0px;
        min-height: 0px;
        border-radius: 10px;
        padding: 8px 16px;
        font-weight: 500;
        transition: opacity 120ms ease, box-shadow 120ms ease;
    }
    button.birch-button:hover:not(:disabled) {
        box-shadow: inset 0 0 0 999px rgba(255, 255, 255, 0.10);
    }
    button.birch-button:active:not(:disabled) {
        box-shadow: inset 0 0 0 999px rgba(0, 0, 0, 0.14);
    }
    button.birch-button:disabled {
        opacity: 0.5;
    }
    button.birch-button .birch-text {
        color: inherit;
    }
    switch.birch-switch:disabled,
    checkbutton.birch-checkbox:disabled,
    checkbutton.birch-radio:disabled {
        opacity: 0.5;
    }
""".trimIndent()

internal fun buildBaseStylesheet(deviceTheme: DeviceTheme): String {
    val (surface, onSurface, accent, onAccent) = when (deviceTheme) {
        DeviceTheme.Light -> listOf("#ffffff", "#1b1b1f", "#3d5afe", "#ffffff")
        DeviceTheme.Dark -> listOf("#1b1d22", "#e5e9f0", "#7c93ff", "#10131a")
    }
    return """
        @define-color birch_surface $surface;
        @define-color birch_on_surface $onSurface;
        @define-color birch_accent $accent;
        @define-color birch_on_accent $onAccent;

        window.birch-window {
            background-color: @birch_surface;
            color: @birch_on_surface;
        }
        .birch-root {
            background-color: @birch_surface;
            color: @birch_on_surface;
        }
    """.trimIndent() + "\n" + COMMON_STRUCTURAL_CSS + "\n" + """
        button.birch-button {
            background-color: @birch_accent;
            color: @birch_on_accent;
        }
        switch.birch-switch:checked {
            background-color: @birch_accent;
        }
        checkbutton.birch-checkbox > check:checked,
        checkbutton.birch-radio > radio:checked {
            background-image: none;
            background-color: @birch_accent;
            color: @birch_on_accent;
            border-color: @birch_accent;
        }
    """.trimIndent()
}

/**
 * Shared structural stylesheet for embedded Birch widgets on a `GdkDisplay`.
 * Omits `window.birch-window` and global `@define-color` definitions so host
 * GTK4 windows and sibling Birch widgets remain completely isolated.
 */
internal fun buildEmbeddedBaseStylesheet(): String = COMMON_STRUCTURAL_CSS

internal fun buildThemeTokensCss(theme: BirchTheme): String {
    if (theme === BirchTheme.Empty || theme.tokenValues.isEmpty()) return ""
    return buildString {
        for ((name, value) in theme.tokenValues) {
            val tokenId = gtkTokenName(name)
            if (tokenId.isEmpty()) continue
            when (value) {
                is Color -> appendLine("@define-color birch_$tokenId ${gtkColor(value)};")
                else -> Unit // GTK @define-color supports colors only; Dp tokens are skipped cleanly.
            }
        }
    }.trim()
}

/**
 * Generates session-scoped CSS rules under `.birch-s<sessionId>` for an embedded
 * GTK4 widget so multiple mounts on one `GdkDisplay` never collide on `@define-color`.
 */
internal fun buildScopedThemeTokensCss(
    sessionId: Long,
    deviceTheme: DeviceTheme,
    theme: BirchTheme,
): String {
    val defaultSurface = if (deviceTheme == DeviceTheme.Dark) "#1b1d22" else "#ffffff"
    val defaultOnSurface = if (deviceTheme == DeviceTheme.Dark) "#e5e9f0" else "#1b1b1f"
    val defaultAccent = if (deviceTheme == DeviceTheme.Dark) "#7c93ff" else "#3d5afe"
    val defaultOnAccent = if (deviceTheme == DeviceTheme.Dark) "#10131a" else "#ffffff"

    val normalizedTokens = buildMap<String, Any> {
        for ((name, value) in theme.tokenValues) {
            val key = gtkTokenName(name)
            if (key.isNotEmpty()) put(key, value)
        }
    }

    val surfaceStyle = theme.style(DefaultStyleKeys.Surface)
    val buttonStyle = theme.style(DefaultStyleKeys.Button)
    val textStyle = theme.style(DefaultStyleKeys.Text)

    val surfaceCss = (normalizedTokens["surface"] as? Color)?.let(::gtkColor)
        ?: (surfaceStyle?.background as? Paint.Solid)?.color?.let(::gtkColor)
        ?: defaultSurface
    val onSurfaceCss = (normalizedTokens["on_surface"] as? Color)?.let(::gtkColor)
        ?: textStyle?.foreground?.let(::gtkColor)
        ?: surfaceStyle?.foreground?.let(::gtkColor)
        ?: defaultOnSurface
    val accentCss = (normalizedTokens["accent"] as? Color)?.let(::gtkColor)
        ?: (buttonStyle?.background as? Paint.Solid)?.color?.let(::gtkColor)
        ?: defaultAccent
    val onAccentCss = (normalizedTokens["on_accent"] as? Color)?.let(::gtkColor)
        ?: buttonStyle?.foreground?.let(::gtkColor)
        ?: defaultOnAccent
    val radiusPx = (normalizedTokens["radius"] as? Dp)?.value
        ?: buttonStyle?.cornerRadius?.value
        ?: 10f

    val scope = ".birch-s$sessionId"
    return """
        $scope.birch-root {
            background-color: $surfaceCss;
            color: $onSurfaceCss;
        }
        $scope button.birch-button {
            background-color: $accentCss;
            color: $onAccentCss;
            border-radius: ${radiusPx}px;
        }
        $scope button.birch-button .birch-text {
            color: inherit;
        }
        $scope switch.birch-switch:checked {
            background-color: $accentCss;
        }
        $scope checkbutton.birch-checkbox > check:checked,
        $scope checkbutton.birch-radio > radio:checked {
            background-image: none;
            background-color: $accentCss;
            color: $onAccentCss;
            border-color: $accentCss;
        }
    """.trimIndent()
}

/** Selector-agnostic CSS declarations pooled across identical GTK nodes. */
internal data class NodeCssTemplate(
    val baseDecls: String? = null,
    val rtlDecls: String? = null,
    val checkedSuffix: String? = null,
    val checkedDecls: String? = null,
) {
    fun render(selector: String): String = buildString {
        var first = true
        if (baseDecls != null) {
            append(selector).append(" { ").append(baseDecls).append(" }")
            first = false
        }
        if (rtlDecls != null) {
            if (!first) append('\n')
            append(selector).append(":dir(rtl) { ").append(rtlDecls).append(" }")
            first = false
        }
        if (checkedSuffix != null && checkedDecls != null) {
            if (!first) append('\n')
            append(selector).append(checkedSuffix).append(" { ").append(checkedDecls).append(" }")
        }
    }
}

private fun appendBoxDecorationCss(style: StyleSpec, decls: MutableList<String>) {
    style.background?.let { decls.addAll(gtkPaintCss(it)) }
    style.cornerRadius?.takeIf { it.isSpecified }?.let {
        decls.add("border-radius: ${it.value}px;")
    }
    style.borderWidth?.takeIf { it.isSpecified && it.value > 0f }?.let { width ->
        val borderColor = style.borderColor ?: Color.Transparent
        decls.add("border-style: solid;")
        decls.add("border-width: ${width.value}px;")
        decls.add("border-color: ${gtkColor(borderColor)};")
    }
}

private fun appendModifierPaddingCss(
    resolved: ResolvedModifier,
    decls: MutableList<String>,
): String? {
    val top = resolved.resolvedTop
    val bottom = resolved.resolvedBottom
    val ltrLeft = resolved.resolvedLeft(isRtl = false)
    val ltrRight = resolved.resolvedRight(isRtl = false)
    val rtlLeft = resolved.resolvedLeft(isRtl = true)
    val rtlRight = resolved.resolvedRight(isRtl = true)
    if (top != 0f || ltrRight != 0f || bottom != 0f || ltrLeft != 0f || rtlRight != 0f || rtlLeft != 0f) {
        decls.add("padding: ${top}px ${ltrRight}px ${bottom}px ${ltrLeft}px;")
        if (rtlLeft != ltrLeft || rtlRight != ltrRight) {
            return "padding-left: ${rtlLeft}px; padding-right: ${rtlRight}px;"
        }
    }
    return null
}

internal fun buildNodeRuleTemplate(
    style: StyleSpec,
    nodeTextStyle: TextStyle? = null,
    resolvedModifier: ResolvedModifier = ResolvedModifier.Empty,
    emitModifierPadding: Boolean = false,
): NodeCssTemplate? {
    val decls = mutableListOf<String>()

    style.background?.let { decls.addAll(gtkPaintCss(it)) }
    resolveTextColor(nodeTextStyle, style)?.let { decls.add("color: ${gtkColor(it)};") }
    style.cornerRadius?.takeIf { it.isSpecified }?.let {
        decls.add("border-radius: ${it.value}px;")
    }
    style.borderWidth?.takeIf { it.isSpecified && it.value > 0f }?.let { width ->
        val borderColor = style.borderColor ?: Color.Transparent
        decls.add("border-style: solid;")
        decls.add("border-width: ${width.value}px;")
        decls.add("border-color: ${gtkColor(borderColor)};")
    }

    val effectiveText = when {
        style.textStyle != null && nodeTextStyle != null -> style.textStyle!!.merge(nodeTextStyle)
        nodeTextStyle != null -> nodeTextStyle
        else -> style.textStyle
    }
    if (effectiveText != null) {
        if (effectiveText.fontSize.isSpecified) {
            decls.add("font-size: ${effectiveText.fontSize.value}px;")
        }
        effectiveText.fontWeight?.let {
            decls.add("font-weight: ${gtkFontWeight(it)};")
        }
        // `FontSource` wins over `fontFamily` whenever it is set; a source that
        // cannot resolve renders the platform default instead of the overridden
        // `fontFamily`. Generic system families stay unquoted — `'serif'` is a
        // *named family* request in CSS, not the generic keyword.
        when (val fontSource = effectiveText.fontSource) {
            is FontSource.System -> when (fontSource.family) {
                FontFamily.Serif -> decls.add("font-family: serif;")
                FontFamily.Monospace -> decls.add("font-family: monospace;")
                FontFamily.Default -> Unit
            }
            null -> effectiveText.fontFamily?.let { family ->
                when (family) {
                    FontFamily.Serif -> decls.add("font-family: serif;")
                    FontFamily.Monospace -> decls.add("font-family: monospace;")
                    FontFamily.Default -> Unit
                }
            }
            else -> GtkFontRegistry.cssFamily(fontSource)?.let {
                decls.add("font-family: ${cssQuotedString(it)};")
            }
        }
        if (effectiveText.lineHeight.isSpecified) {
            decls.add("line-height: ${effectiveText.lineHeight.value}px;")
        }
    }

    val rtlDecls = if (emitModifierPadding) appendModifierPaddingCss(resolvedModifier, decls) else null
    if (decls.isEmpty() && rtlDecls == null) return null
    return NodeCssTemplate(
        baseDecls = decls.takeIf { it.isNotEmpty() }?.joinToString(" "),
        rtlDecls = rtlDecls,
    )
}

/**
 * Generates an inline CSS rule `#birch-n<nodeId> { ... }` for a single node, or
 * `null` when the node has no CSS declarations (letting base/user CSS apply).
 *
 * `StyleSpec.opacity` is applied via `gtk_widget_set_opacity` rather than CSS so
 * per-frame fades never re-parse the stylesheet.
 */
internal fun buildNodeRuleCss(
    nodeId: Long,
    style: StyleSpec,
    nodeTextStyle: TextStyle? = null,
    resolvedModifier: ResolvedModifier = ResolvedModifier.Empty,
    emitModifierPadding: Boolean = false,
): String? = buildNodeRuleTemplate(style, nodeTextStyle, resolvedModifier, emitModifierPadding)
    ?.render("#birch-n$nodeId")

internal fun buildSelectionControlRuleTemplate(
    style: StyleSpec,
    resolvedModifier: ResolvedModifier,
    indicatorSelector: String?,
): NodeCssTemplate? {
    val baseDecls = mutableListOf<String>()
    appendBoxDecorationCss(style, baseDecls)
    val rtlDecls = appendModifierPaddingCss(resolvedModifier, baseDecls)
    val checkedSuffix: String?
    val checkedDecls: String?
    val fg = style.foreground
    if (fg != null) {
        val colorCss = gtkColor(fg)
        if (indicatorSelector == null) {
            checkedSuffix = ":checked"
            checkedDecls = "background-color: $colorCss;"
        } else {
            checkedSuffix = " > $indicatorSelector:checked"
            checkedDecls = "background-image: none; background-color: $colorCss; border-color: $colorCss;"
        }
    } else {
        checkedSuffix = null
        checkedDecls = null
    }
    if (baseDecls.isEmpty() && rtlDecls == null && checkedDecls == null) return null
    return NodeCssTemplate(
        baseDecls = baseDecls.takeIf { it.isNotEmpty() }?.joinToString(" "),
        rtlDecls = rtlDecls,
        checkedSuffix = checkedSuffix,
        checkedDecls = checkedDecls,
    )
}

/**
 * Builds per-node CSS for native GTK selection controls (`GtkSwitch` and
 * `GtkCheckButton`), keeping native chrome intact unless `style` sets
 * overrides (`style.foreground` maps to the checked/selected indicator tint).
 */
internal fun buildSelectionControlRuleCss(
    nodeId: Long,
    style: StyleSpec,
    resolvedModifier: ResolvedModifier,
    indicatorSelector: String?,
): String? = buildSelectionControlRuleTemplate(style, resolvedModifier, indicatorSelector)
    ?.render("#birch-n$nodeId")

/**
 * Owns the GTK4 `GtkCssProvider` stack for a single `BirchGtk` window or
 * embedded widget mount, coalescing per-node inline rule updates into one
 * stylesheet parse per frame.
 */
internal class GtkStyleSheetManager(
    private val display: CPointer<GdkDisplay>?,
    private val defaultStyles: Boolean,
    initialDeviceTheme: DeviceTheme,
    userCss: String? = null,
    userCssPath: String? = null,
    internal val sessionId: Long = nextGtkSessionId(),
    private val scopedTokens: Boolean = false,
) {
    private var baseProvider: CPointer<GtkCssProvider>? = null
    private var usesSharedBase: Boolean = false
    private var tokenProvider: CPointer<GtkCssProvider>? = null
    private var userStringProvider: CPointer<GtkCssProvider>? = null
    private var userFileProvider: CPointer<GtkCssProvider>? = null
    private var nodeProvider: CPointer<GtkCssProvider>? = null

    private class PooledRuleEntry(
        val className: String,
        val css: String,
        var refCount: Int,
    )

    private var currentDeviceTheme: DeviceTheme = initialDeviceTheme
    internal val deviceTheme: DeviceTheme get() = currentDeviceTheme
    private var currentTheme: BirchTheme = BirchTheme.Empty
    private var lastTokensCss: String = ""
    private val nodeRules = LinkedHashMap<Long, String>()
    private val templatePool = LinkedHashMap<NodeCssTemplate, PooledRuleEntry>()
    private val nodeTemplates = HashMap<Long, NodeCssTemplate>()
    private var nextRuleId: Long = 1L
    private var unusedPooledRules: Int = 0
    private var nodeRulesDirty: Boolean = false
    private var disposed: Boolean = false

    internal val pooledRuleCount: Int get() = templatePool.size
    internal fun pooledClassName(nodeId: Long): String? =
        nodeTemplates[nodeId]?.let { templatePool[it]?.className }

    init {
        if (display != null) {
            if (defaultStyles) {
                if (scopedTokens) {
                    SharedEmbeddedBaseCss.acquire(display)
                    usesSharedBase = true
                } else {
                    baseProvider = birch_gtk_css_provider_new()?.also { p ->
                        birch_gtk_css_provider_load_string(p, buildBaseStylesheet(initialDeviceTheme))
                        birch_gtk_display_add_css_provider(display, p, PRIORITY_BASE)
                    }
                }
                tokenProvider = birch_gtk_css_provider_new()?.also { p ->
                    if (scopedTokens) {
                        val initialCss = buildScopedThemeTokensCss(sessionId, initialDeviceTheme, BirchTheme.Empty)
                        lastTokensCss = initialCss
                        birch_gtk_css_provider_load_string(p, initialCss)
                    }
                    birch_gtk_display_add_css_provider(display, p, PRIORITY_THEME_TOKENS)
                }
            }
            if (!userCss.isNullOrBlank()) {
                userStringProvider = birch_gtk_css_provider_new()?.also { p ->
                    birch_gtk_css_provider_load_string(p, userCss)
                    birch_gtk_display_add_css_provider(display, p, PRIORITY_USER_CSS)
                }
            }
            if (!userCssPath.isNullOrBlank()) {
                val p = birch_gtk_css_provider_new()
                if (p != null) {
                    if (birch_gtk_css_provider_load_path(p, userCssPath) != 0) {
                        birch_gtk_display_add_css_provider(display, p, PRIORITY_USER_CSS)
                        userFileProvider = p
                    } else {
                        birch_gtk_object_unref(p)
                    }
                }
            }
            nodeProvider = birch_gtk_css_provider_new()?.also { p ->
                birch_gtk_display_add_css_provider(display, p, PRIORITY_NODE_INLINE)
            }
        }
    }

    fun updateDeviceTheme(deviceTheme: DeviceTheme) {
        if (disposed || !defaultStyles || currentDeviceTheme == deviceTheme) return
        currentDeviceTheme = deviceTheme
        if (scopedTokens) {
            refreshScopedTokens()
        } else {
            baseProvider?.let { p ->
                birch_gtk_css_provider_load_string(p, buildBaseStylesheet(deviceTheme))
            }
        }
    }

    fun updateThemeTokens(theme: BirchTheme) {
        if (disposed || !defaultStyles) return
        currentTheme = theme
        if (scopedTokens) {
            refreshScopedTokens()
            return
        }
        val css = buildThemeTokensCss(theme)
        if (css == lastTokensCss) return
        lastTokensCss = css
        tokenProvider?.let { p ->
            birch_gtk_css_provider_load_string(p, css)
        }
    }

    private fun refreshScopedTokens() {
        val css = buildScopedThemeTokensCss(sessionId, currentDeviceTheme, currentTheme)
        if (css == lastTokensCss) return
        lastTokensCss = css
        tokenProvider?.let { p ->
            birch_gtk_css_provider_load_string(p, css)
        }
    }

    fun setNodeRule(nodeId: Long, rule: String?) {
        if (disposed) return
        val changed = if (rule == null) {
            nodeRules.remove(nodeId) != null
        } else {
            val prev = nodeRules[nodeId]
            if (prev == rule) false else {
                nodeRules[nodeId] = rule
                true
            }
        }
        if (changed) nodeRulesDirty = true
    }

    /**
     * Associates [widget] with a pooled CSS class `.birch-r<id>` for [template].
     * Identical styles share one rule, eliminating display-wide stylesheet reloads
     * during scrolling and list updates. Returns `true` when [widget]'s template changed.
     */
    fun setNodeRuleTemplate(
        nodeId: Long,
        widget: CPointer<GtkWidget>,
        template: NodeCssTemplate?,
    ): Boolean {
        if (disposed) return false
        val prev = nodeTemplates[nodeId]
        if (prev == template) return false
        if (prev != null) {
            templatePool[prev]?.let { entry ->
                birch_gtk_widget_remove_css_class(widget, entry.className)
                entry.refCount--
                if (entry.refCount <= 0) unusedPooledRules++
            }
        }
        if (template == null) {
            nodeTemplates.remove(nodeId)
        } else {
            nodeTemplates[nodeId] = template
            val existing = templatePool[template]
            if (existing != null) {
                if (existing.refCount <= 0) unusedPooledRules--
                existing.refCount++
                birch_gtk_widget_add_css_class(widget, existing.className)
            } else {
                val className = "birch-r${nextRuleId++}"
                val entry = PooledRuleEntry(className, template.render(".$className"), refCount = 1)
                templatePool[template] = entry
                birch_gtk_widget_add_css_class(widget, className)
                nodeRulesDirty = true
            }
        }
        if (unusedPooledRules > 64) {
            val iter = templatePool.entries.iterator()
            while (iter.hasNext()) {
                if (iter.next().value.refCount <= 0) {
                    iter.remove()
                    nodeRulesDirty = true
                }
            }
            unusedPooledRules = 0
        }
        return true
    }

    fun clearNodeRule(nodeId: Long, widget: CPointer<GtkWidget>? = null) {
        if (disposed) return
        val prev = nodeTemplates.remove(nodeId)
        if (prev != null) {
            templatePool[prev]?.let { entry ->
                if (widget != null) birch_gtk_widget_remove_css_class(widget, entry.className)
                entry.refCount--
                if (entry.refCount <= 0) unusedPooledRules++
            }
        }
        if (nodeRules.remove(nodeId) != null) {
            nodeRulesDirty = true
        }
    }

    fun flush(): Boolean {
        if (disposed || !nodeRulesDirty) return false
        nodeRulesDirty = false
        val css = buildString {
            var first = true
            for (entry in templatePool.values) {
                if (!first) append('\n')
                append(entry.css)
                first = false
            }
            for (rule in nodeRules.values) {
                if (!first) append('\n')
                append(rule)
                first = false
            }
        }
        nodeProvider?.let { p ->
            birch_gtk_css_provider_load_string(p, css)
        }
        return true
    }

    fun dispose() {
        if (disposed) return
        disposed = true
        nodeRules.clear()
        templatePool.clear()
        nodeTemplates.clear()
        unusedPooledRules = 0
        if (usesSharedBase && display != null) {
            SharedEmbeddedBaseCss.release(display)
            usesSharedBase = false
        }
        listOf(baseProvider, tokenProvider, userStringProvider, userFileProvider, nodeProvider).forEach { p ->
            if (p != null) {
                if (display != null) birch_gtk_display_remove_css_provider(display, p)
                birch_gtk_object_unref(p)
            }
        }
        baseProvider = null
        tokenProvider = null
        userStringProvider = null
        userFileProvider = null
        nodeProvider = null
    }
}

/**
 * Observes `LocalBirchTheme` inside composition (including inner overrides via
 * [LocalBirchThemeSync]) and publishes `Color` tokens as GTK CSS rules.
 */
@Composable
@BirchComposable
internal fun ThemeGtkCssSync(
    styleManager: GtkStyleSheetManager,
    content: @Composable @BirchComposable () -> Unit,
) {
    val outerTheme = LocalBirchTheme.current
    val tracker = remember(styleManager) {
        object {
            var disposed: Boolean = false
            var currentOuter: BirchTheme = BirchTheme.Empty
            var hasInnerOverride: Boolean = false
            var lastApplied: BirchTheme? = null

            fun apply(target: BirchTheme) {
                if (disposed || target === lastApplied) return
                lastApplied = target
                styleManager.updateThemeTokens(target)
            }
        }
    }

    val onThemeResolved = remember(styleManager, tracker) {
        object : BirchThemeSync {
            override fun needsSync(theme: BirchTheme): Boolean {
                if (tracker.disposed) return false
                return if (theme !== BirchTheme.Empty) {
                    !tracker.hasInnerOverride || theme !== tracker.lastApplied
                } else {
                    tracker.hasInnerOverride || tracker.currentOuter !== tracker.lastApplied
                }
            }

            override fun sync(theme: BirchTheme) {
                if (theme !== BirchTheme.Empty) {
                    tracker.hasInnerOverride = true
                    tracker.apply(theme)
                } else {
                    tracker.hasInnerOverride = false
                    tracker.apply(tracker.currentOuter)
                }
            }
        }
    }

    CompositionLocalProvider(LocalBirchThemeSyncController provides onThemeResolved) {
        content()
    }

    DisposableEffect(styleManager, outerTheme) {
        tracker.disposed = false
        tracker.currentOuter = outerTheme
        if (!tracker.hasInnerOverride) {
            tracker.apply(outerTheme)
        }
        onDispose {}
    }

    DisposableEffect(styleManager, tracker) {
        onDispose {
            tracker.disposed = true
            tracker.lastApplied = null
            styleManager.updateThemeTokens(BirchTheme.Empty)
        }
    }
}
