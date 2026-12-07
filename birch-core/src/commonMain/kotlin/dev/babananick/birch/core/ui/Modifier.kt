package dev.babananick.birch.core.ui

import androidx.compose.runtime.Immutable

/**
 * Structural tree description: size, insets, flex behavior, semantics.
 *
 * Birch keeps [Modifier] strictly separate from `dev.babananick.birch.core.style.StyleSpec`:
 * modifiers describe *layout structure*, styles describe *paint*. Every renderer
 * consumes them through separate paths (Compose modifiers / CSS layout props /
 * `FlexLiteLayoutEngine` on GTK4 / UIKit sizing).
 *
 * Modeled after Compose's own design: an interface whose companion is the empty
 * modifier, so call sites read `Modifier.padding(8.dp)`.
 */
@Immutable
public sealed interface Modifier {

    /** Returns a modifier with [other]'s elements appended after this one's. */
    public fun then(other: Modifier): Modifier {
        if (other === None) return this
        val extra = when (other) {
            is ModifierList -> other.elements
            is Element -> listOf(other)
            is None -> emptyList()
        }
        return ModifierList(elements() + extra)
    }

    /** A single structural instruction. Implementations are data classes/objects. */
    @Immutable
    public sealed interface Element : Modifier

    /** The empty modifier, doubling as the extension namespace. */
    @Immutable
    public companion object None : Modifier {
        override fun then(other: Modifier): Modifier = other
    }
}

@Immutable
internal data class ModifierList(internal val elements: List<Modifier.Element>) : Modifier

/** Ordered structural instructions of this modifier. */
public fun Modifier.elements(): List<Modifier.Element> =
    when (this) {
        is ModifierList -> elements
        is Modifier.Element -> listOf(this)
        is Modifier.None -> emptyList()
    }

public val Modifier.isEmpty: Boolean
    get() = elements().isEmpty()

@Immutable
public data class PaddingElement(val padding: Padding) : Modifier.Element

@Immutable
public data class SizeElement(val width: Dp, val height: Dp) : Modifier.Element

/** Per-child overlay anchor ([dev.babananick.birch.core.widgets.BoxScope.align]); overrides the Box's default anchor. */
@Immutable
public data class AlignElement(val alignment: Alignment2D) : Modifier.Element

@Immutable
public data class GrowElement(val weight: Float) : Modifier.Element

/**
 * Reserves room for the system's safe-area insets (status bar / camera cutout,
 * navigation bar, display cutout) on the sides the caller opts into. The renderer
 * maps it to its native mechanism (Compose `safeDrawingPadding`-family, CSS
 * `env(safe-area-inset-*)`, UIKit safe-area margins); on renderers without system
 * chrome (GTK4 desktop) it is a no-op. Apps place their root inside it:
 * `Column(modifier = Modifier.safeArea(), ...)`.
 */
@Immutable
public data class SafeAreaElement(
    val top: Boolean = true,
    val bottom: Boolean = true,
    val start: Boolean = true,
    val end: Boolean = true,
) : Modifier.Element

/** Pads all safe-area sides. */
public fun Modifier.safeArea(): Modifier = then(SafeAreaElement())

/** Pads only the opted-in safe-area sides. */
public fun Modifier.safeArea(top: Boolean, bottom: Boolean, start: Boolean, end: Boolean): Modifier =
    then(SafeAreaElement(top, bottom, start, end))

/**
 * Visual-only scale around the node's layout center (web `transform: scale`,
 * Compose `graphicsLayer`, GTK4 `GskTransform`). Layout bounds are unchanged, so
 * surrounding siblings are not pushed away — the scaled node can overlap them.
 */
@Immutable
public data class ScaleElement(val scaleX: Float, val scaleY: Float) : Modifier.Element

public fun Modifier.padding(all: Dp): Modifier =
    then(PaddingElement(Padding(all, all, all, all)))

public fun Modifier.padding(horizontal: Dp = Dp.Zero, vertical: Dp = Dp.Zero): Modifier =
    then(PaddingElement(Padding(horizontal, vertical, horizontal, vertical)))

public fun Modifier.padding(left: Dp, top: Dp, right: Dp, bottom: Dp): Modifier =
    then(PaddingElement(Padding(left, top, right, bottom)))

public fun Modifier.size(width: Dp, height: Dp): Modifier =
    then(SizeElement(width, height))

public fun Modifier.width(width: Dp): Modifier = then(SizeElement(width, Dp.Unspecified))

public fun Modifier.height(height: Dp): Modifier = then(SizeElement(Dp.Unspecified, height))

/** Grow along the parent's main axis (flex-grow semantics where the renderer supports it). */
public fun Modifier.grow(weight: Float = 1f): Modifier =
    if (weight > 0f) then(GrowElement(weight)) else this

/**
 * Visually scales the node around its layout center without changing layout
 * bounds. `scale(2f)` doubles the painted size in place; `scale(x, y)` scales
 * the axes independently. Values <= 0 are ignored (treated as 1).
 */
public fun Modifier.scale(scaleX: Float, scaleY: Float = scaleX): Modifier =
    if (scaleX > 0f && scaleY > 0f && (scaleX != 1f || scaleY != 1f))
        then(ScaleElement(scaleX, scaleY))
    else this

/**
 * Requests a scrollable viewport around this node's laid-out content
 * (Compose `Modifier.verticalScroll` analogue). Content is measured with an
 * unbounded main axis; the renderer clips to this node's own bounds and lets
 * the user scroll when content overflows.
 *
 * **Scope in Birch:** currently consumed by [dev.babananick.birch.core.widgets.Layout] /
 * [dev.babananick.birch.core.widgets.ScrollableLayout], which wrap the custom content in a
 * scrollable viewport (on Compose renderers it maps to `verticalScroll`; on
 * [dev.babananick.birch.core] node-tree renderers it wraps in a scroll node; renderers
 * without scroll support lay out normally — scrolling mechanics are
 * renderer-owned). Applied to a non-custom-layout node it has no effect on
 * renderers that don't read this element; use `ScrollableColumn` /
 * `ScrollableLayout` for guaranteed scrolling. Birch's native scrollables
 * are vertical; [Orientation.Horizontal] requires renderer support.
 */
@Immutable
public data class ScrollableElement(
    val orientation: Orientation = Orientation.Vertical,
) : Modifier.Element

/** Makes this node's content scrollable along [orientation]. See [ScrollableElement]. */
public fun Modifier.scrollable(orientation: Orientation = Orientation.Vertical): Modifier =
    then(ScrollableElement(orientation))

/** Returns a copy of this modifier without any [ScrollableElement]s. */
public fun Modifier.withoutScrollableElements(): Modifier =
    rebuild(elements().filterNot { it is ScrollableElement })

private fun rebuild(elements: List<Modifier.Element>): Modifier =
    elements.fold(Modifier.None as Modifier) { acc, element -> acc.then(element) }
