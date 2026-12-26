package dev.babananick.birch.core.ui

import androidx.compose.runtime.Immutable

@Immutable
public data class ResolvedSafeArea(
    public val top: Boolean = false,
    public val bottom: Boolean = false,
    public val start: Boolean = false,
    public val end: Boolean = false,
) {
    public val isAny: Boolean get() = top || bottom || start || end

    public companion object {
        public val None: ResolvedSafeArea = ResolvedSafeArea()
    }
}

@Immutable
public data class ResolvedModifier(
    public val padding: Padding = Padding.Zero,
    public val hasPadding: Boolean = false,
    public val absolutePadding: AbsolutePadding = AbsolutePadding.Zero,
    public val hasAbsolutePadding: Boolean = false,
    public val width: Dp = Dp.Unspecified,
    public val height: Dp = Dp.Unspecified,
    public val growWeight: Float = 0f,
    public val alignment: Alignment2D? = null,
    public val scale: ScaleElement? = null,
    public val safeArea: ResolvedSafeArea = ResolvedSafeArea.None,
    public val scrollable: Orientation? = null,
) {
    public val hasAnyPadding: Boolean get() = hasPadding || hasAbsolutePadding
    public val hasExplicitWidth: Boolean get() = width.isSpecified
    public val hasExplicitHeight: Boolean get() = height.isSpecified

    public fun resolvedLeft(isRtl: Boolean = false): Float =
        saturatingAdd(
            (if (isRtl) padding.end else padding.start).value.sanitizeEdge(),
            absolutePadding.left.value.sanitizeEdge(),
        )

    public fun resolvedRight(isRtl: Boolean = false): Float =
        saturatingAdd(
            (if (isRtl) padding.start else padding.end).value.sanitizeEdge(),
            absolutePadding.right.value.sanitizeEdge(),
        )

    public val resolvedTop: Float
        get() = saturatingAdd(padding.top.value.sanitizeEdge(), absolutePadding.top.value.sanitizeEdge())

    public val resolvedBottom: Float
        get() = saturatingAdd(padding.bottom.value.sanitizeEdge(), absolutePadding.bottom.value.sanitizeEdge())

    public companion object {
        public val Empty: ResolvedModifier = ResolvedModifier()
    }
}

private fun Float.sanitizeEdge(): Float = if (isFinite() && this > 0f) this else 0f

private fun saturatingAdd(a: Float, b: Float): Float {
    val sum = a.toDouble() + b.toDouble()
    return if (!sum.isFinite() || sum >= Float.MAX_VALUE.toDouble()) Float.MAX_VALUE else sum.toFloat()
}

private fun Dp.isValidSize(): Boolean = isSpecified && value.isFinite() && value >= 0f

/** Resolves cumulative insets and the last valid override of each structural property. */
public fun Modifier.resolve(): ResolvedModifier {
    if (this === Modifier) return ResolvedModifier.Empty
    return foldIn(ModifierResolver()) { resolver, element ->
        resolver.apply(element)
        resolver
    }.build()
}

private class ModifierResolver {
    private var start = 0f
    private var top = 0f
    private var end = 0f
    private var bottom = 0f
    private var hasPadding = false
    private var left = 0f
    private var absoluteTop = 0f
    private var right = 0f
    private var absoluteBottom = 0f
    private var hasAbsolutePadding = false
    private var width = Dp.Unspecified
    private var height = Dp.Unspecified
    private var growWeight = 0f
    private var alignment: Alignment2D? = null
    private var scale: ScaleElement? = null
    private var safeTop = false
    private var safeBottom = false
    private var safeStart = false
    private var safeEnd = false
    private var scrollable: Orientation? = null

    fun apply(element: Modifier.Element) {
        when (element) {
            is PaddingElement -> {
                val padding = element.padding
                start = saturatingAdd(start, padding.start.value.sanitizeEdge())
                top = saturatingAdd(top, padding.top.value.sanitizeEdge())
                end = saturatingAdd(end, padding.end.value.sanitizeEdge())
                bottom = saturatingAdd(bottom, padding.bottom.value.sanitizeEdge())
                hasPadding = true
            }
            is AbsolutePaddingElement -> {
                val padding = element.padding
                left = saturatingAdd(left, padding.left.value.sanitizeEdge())
                absoluteTop = saturatingAdd(absoluteTop, padding.top.value.sanitizeEdge())
                right = saturatingAdd(right, padding.right.value.sanitizeEdge())
                absoluteBottom = saturatingAdd(absoluteBottom, padding.bottom.value.sanitizeEdge())
                hasAbsolutePadding = true
            }
            is SizeElement -> {
                if (element.width.isValidSize()) width = element.width
                if (element.height.isValidSize()) height = element.height
            }
            is GrowElement -> if (element.weight.isFinite() && element.weight > 0f) {
                growWeight = element.weight
            }
            is AlignElement -> alignment = element.alignment
            is ScaleElement -> if (element.scaleX.isFinite() && element.scaleX > 0f &&
                element.scaleY.isFinite() && element.scaleY > 0f
            ) {
                scale = element.takeUnless { it.scaleX == 1f && it.scaleY == 1f }
            }
            is SafeAreaElement -> {
                safeTop = safeTop || element.top
                safeBottom = safeBottom || element.bottom
                safeStart = safeStart || element.start
                safeEnd = safeEnd || element.end
            }
            is ScrollableElement -> scrollable = element.orientation
        }
    }

    fun build(): ResolvedModifier = ResolvedModifier(
        padding = if (hasPadding) Padding(start.dp, top.dp, end.dp, bottom.dp) else Padding.Zero,
        hasPadding = hasPadding,
        absolutePadding = if (hasAbsolutePadding) {
            AbsolutePadding(left.dp, absoluteTop.dp, right.dp, absoluteBottom.dp)
        } else AbsolutePadding.Zero,
        hasAbsolutePadding = hasAbsolutePadding,
        width = width,
        height = height,
        growWeight = growWeight,
        alignment = alignment,
        scale = scale,
        safeArea = if (safeTop || safeBottom || safeStart || safeEnd) {
            ResolvedSafeArea(safeTop, safeBottom, safeStart, safeEnd)
        } else ResolvedSafeArea.None,
        scrollable = scrollable,
    )
}
