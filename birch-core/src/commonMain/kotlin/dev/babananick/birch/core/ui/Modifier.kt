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
public interface Modifier {
    public fun <R> foldIn(initial: R, operation: (R, Element) -> R): R
    public fun <R> foldOut(initial: R, operation: (Element, R) -> R): R
    public fun any(predicate: (Element) -> Boolean): Boolean
    public fun all(predicate: (Element) -> Boolean): Boolean

    /** Returns a modifier with [other]'s elements appended after this one's. */
    public infix fun then(other: Modifier): Modifier =
        if (other === Modifier) this else CombinedModifier(this, other)

    /** A single structural instruction. */
    @Immutable
    public interface Element : Modifier {
        override fun <R> foldIn(initial: R, operation: (R, Element) -> R): R = operation(initial, this)
        override fun <R> foldOut(initial: R, operation: (Element, R) -> R): R = operation(this, initial)
        override fun any(predicate: (Element) -> Boolean): Boolean = predicate(this)
        override fun all(predicate: (Element) -> Boolean): Boolean = predicate(this)
    }

    /** The empty modifier, doubling as the extension namespace. */
    @Immutable
    public companion object None : Modifier {
        override fun <R> foldIn(initial: R, operation: (R, Element) -> R): R = initial
        override fun <R> foldOut(initial: R, operation: (Element, R) -> R): R = initial
        override fun any(predicate: (Element) -> Boolean): Boolean = false
        override fun all(predicate: (Element) -> Boolean): Boolean = true
        override fun then(other: Modifier): Modifier = other
        override fun toString(): String = "Modifier"
    }
}

@Immutable
public class CombinedModifier(internal val outer: Modifier, internal val inner: Modifier) : Modifier {
    override fun <R> foldIn(initial: R, operation: (R, Modifier.Element) -> R): R =
        inner.foldIn(outer.foldIn(initial, operation), operation)

    override fun <R> foldOut(initial: R, operation: (Modifier.Element, R) -> R): R =
        outer.foldOut(inner.foldOut(initial, operation), operation)

    override fun any(predicate: (Modifier.Element) -> Boolean): Boolean = outer.any(predicate) || inner.any(predicate)
    override fun all(predicate: (Modifier.Element) -> Boolean): Boolean = outer.all(predicate) && inner.all(predicate)

    override fun equals(other: Any?): Boolean = other is CombinedModifier && outer == other.outer && inner == other.inner
    override fun hashCode(): Int = outer.hashCode() + 31 * inner.hashCode()
    override fun toString(): String =
        "[" + foldIn("") { acc, element -> if (acc.isEmpty()) element.toString() else "$acc, $element" } + "]"
}

/** Visits structural instructions in order without materializing a list. */
public fun Modifier.forEachElement(action: (Modifier.Element) -> Unit) {
    when (this) {
        Modifier -> Unit
        is Modifier.Element -> action(this)
        is CombinedModifier -> {
            outer.forEachElement(action)
            inner.forEachElement(action)
        }
        else -> foldIn(Unit) { _, element -> action(element) }
    }
}

/** Returns the last structural instruction of type [E]. */
public inline fun <reified E : Modifier.Element> Modifier.findLast(): E? =
    findLastElement { it is E } as E?

@PublishedApi
internal fun Modifier.findLastElement(predicate: (Modifier.Element) -> Boolean): Modifier.Element? =
    when (this) {
        Modifier -> null
        is Modifier.Element -> takeIf(predicate)
        is CombinedModifier -> inner.findLastElement(predicate) ?: outer.findLastElement(predicate)
        else -> foldOut<Modifier.Element?>(null) { element, found -> found ?: element.takeIf(predicate) }
    }

/** Ordered structural instructions of this modifier. */
public fun Modifier.elements(): List<Modifier.Element> =
    when (this) {
        Modifier -> emptyList()
        is Modifier.Element -> listOf(this)
        else -> buildList { forEachElement { add(it) } }
    }

public val Modifier.isEmpty: Boolean get() = this === Modifier || !any { true }

@Immutable
public data class PaddingElement(val padding: Padding) : Modifier.Element

@Immutable
public data class AbsolutePaddingElement(public val padding: AbsolutePadding) : Modifier.Element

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

private fun Dp.sanitizeNonNegative(): Dp =
    if (isSpecified && value.isFinite() && value > 0f) this else Dp.Zero

private fun Dp.sanitizeSize(): Dp =
    if (isSpecified && value.isFinite() && value >= 0f) this else Dp.Unspecified

public fun Modifier.padding(all: Dp): Modifier {
    val edge = all.sanitizeNonNegative()
    return then(PaddingElement(Padding(edge, edge, edge, edge)))
}

public fun Modifier.padding(horizontal: Dp = Dp.Zero, vertical: Dp = Dp.Zero): Modifier {
    val h = horizontal.sanitizeNonNegative()
    val v = vertical.sanitizeNonNegative()
    return then(PaddingElement(Padding(h, v, h, v)))
}

public fun Modifier.padding(
    start: Dp = Dp.Zero,
    top: Dp = Dp.Zero,
    end: Dp = Dp.Zero,
    bottom: Dp = Dp.Zero,
): Modifier = then(PaddingElement(Padding(
    start.sanitizeNonNegative(), top.sanitizeNonNegative(),
    end.sanitizeNonNegative(), bottom.sanitizeNonNegative(),
)))

public fun Modifier.absolutePadding(
    left: Dp = Dp.Zero,
    top: Dp = Dp.Zero,
    right: Dp = Dp.Zero,
    bottom: Dp = Dp.Zero,
): Modifier = then(AbsolutePaddingElement(AbsolutePadding(
    left.sanitizeNonNegative(), top.sanitizeNonNegative(),
    right.sanitizeNonNegative(), bottom.sanitizeNonNegative(),
)))

public fun Modifier.size(width: Dp, height: Dp): Modifier {
    val w = width.sanitizeSize()
    val h = height.sanitizeSize()
    return if (w.isSpecified || h.isSpecified) then(SizeElement(w, h)) else this
}

public fun Modifier.width(width: Dp): Modifier = size(width, Dp.Unspecified)

public fun Modifier.height(height: Dp): Modifier = size(Dp.Unspecified, height)

/** Grow along the parent's main axis (flex-grow semantics where the renderer supports it). */
public fun Modifier.grow(weight: Float = 1f): Modifier =
    if (weight.isFinite() && weight > 0f) then(GrowElement(weight)) else this

/**
 * Visually scales the node around its layout center without changing layout
 * bounds. `scale(2f)` doubles the painted size in place; `scale(x, y)` scales
 * the axes independently. Nonpositive and nonfinite values are ignored.
 */
public fun Modifier.scale(scaleX: Float, scaleY: Float = scaleX): Modifier {
    if (!scaleX.isFinite() || !scaleY.isFinite() || scaleX <= 0f || scaleY <= 0f) return this
    if (scaleX == 1f && scaleY == 1f && !any { it is ScaleElement }) return this
    return then(ScaleElement(scaleX, scaleY))
}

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
    foldIn(Modifier as Modifier) { acc, element -> if (element is ScrollableElement) acc else acc.then(element) }
