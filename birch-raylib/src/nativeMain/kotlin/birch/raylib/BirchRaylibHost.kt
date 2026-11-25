@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package birch.raylib

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MonotonicFrameClock
import birch.core.BirchBoxNode
import birch.core.BirchButtonNode
import birch.core.BirchColumnNode
import birch.core.BirchComposition
import birch.core.BirchContainerNode
import birch.core.BirchNode
import birch.core.BirchRoot
import birch.core.BirchRootNode
import birch.core.BirchRowNode
import birch.core.BirchScrollNode
import birch.core.BirchSpacerNode
import birch.core.BirchStackNode
import birch.core.BirchTextNode
import birch.core.FramePulseClock
import birch.core.alignOf
import birch.core.devtools.FrameMonitor
import birch.core.growWeight
import birch.core.lazy.BirchLazyListNode
import birch.core.style.DeviceTheme
import birch.core.style.LocalDeviceTheme
import birch.core.style.Paint
import birch.core.style.StyleSpec
import birch.core.ui.Alignment
import birch.core.ui.Alignment2D
import birch.core.ui.Arrangement
import birch.core.ui.Color
import birch.core.ui.Dp
import birch.core.ui.FontWeight
import birch.core.ui.GrowElement
import birch.core.ui.Modifier
import birch.core.ui.Orientation
import birch.core.ui.PaddingElement
import birch.core.ui.ScaleElement
import birch.core.ui.SizeElement
import birch.core.ui.elements
import birch.core.ui.horizontalRank
import birch.core.ui.verticalRank
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.cValue
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.useContents
import kotlinx.coroutines.Dispatchers
import raylib.*
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.time.TimeSource

/**
 * Standalone desktop host built directly on raylib's immediate-mode API.
 *
 * One composition, one window. Every frame: (1) the frame clock ticks so Compose's
 * Recomposer drains pending recompositions, (2) clicks are hit-tested against enabled
 * buttons, (3) a flex-lite layout pass sizes the retained node tree into pixel rects,
 * (4) the tree is painted with raylib draw calls. All of it runs on the window thread;
 * UI state writes should happen there too (button callbacks, etc.), so no cross-thread
 * synchronization is needed.
 */
public object BirchRaylib {

    public fun runWindow(
        title: String,
        width: Int,
        height: Int,
        fps: Int = 60,
        deviceTheme: DeviceTheme = DeviceTheme.Light,
        nodePainter: NodePainter? = null,
        content: @Composable () -> Unit,
    ) {
        // vsync + MSAA + high-DPI: the three raylib defaults that make windows look
        // "obviously raylib" without them (tearing, jagged corners, blurry text).
        SetConfigFlags(FLAG_VSYNC_HINT or FLAG_MSAA_4X_HINT or FLAG_WINDOW_HIGHDPI)
        InitWindow(width, height, title)
        SetTargetFPS(fps)

        var root: BirchRoot? = null
        try {
            val clock = RaylibFrameClock()
            val factory = RaylibWidgetFactory()
            root = BirchComposition(factory, Dispatchers.Unconfined, clock) {
                CompositionLocalProvider(LocalDeviceTheme provides deviceTheme) {
                    content()
                }
            }
            val started = TimeSource.Monotonic.markNow()
            var lastFrameNanos = -1L
            while (!WindowShouldClose()) {
                val nowNanos = started.elapsedNow().inWholeNanoseconds
                if (lastFrameNanos >= 0L) {
                    FrameMonitor.recordFrame(nowNanos - lastFrameNanos)
                }
                lastFrameNanos = nowNanos
                clock.tick(nowNanos)
                handleInput(factory.rootNode)
                runLayout(factory.rootNode, GetScreenWidth().toFloat(), GetScreenHeight().toFloat())
                BeginDrawing()
                ClearBackground(cColor(RaylibDefaults.windowBackground(deviceTheme)))
                scissorStack.clear()
                drawNode(factory.rootNode, deviceTheme = deviceTheme, painter = nodePainter)
                EndDrawing()
            }
        } finally {
            // Tear the composition down *before* the window goes away: unmounting
            // runs node-removal hooks that must not touch raylib after CloseWindow.
            // This also covers the throw-from-the-loop path that used to skip
            // dispose entirely.
            root?.dispose()
            BirchFonts.discard() // GPU font atlas is tied to the window context
            CloseWindow()
        }
    }
}

// Frame clock

/**
 * [MonotonicFrameClock] pulse fired once per raylib frame. Compose's Recomposer
 * suspends inside [withFrameNanos] between frames; [tick] resumes all waiters on the
 * window thread, so the recomposition+apply pass runs inline before drawing.
 *
 * No lock: every registration and tick happens on the single window thread
 * ([Dispatchers.Unconfined] keeps recompositions there too). Waiter bookkeeping is
 * inherited from [FramePulseClock].
 */
internal class RaylibFrameClock : FramePulseClock() {

    fun tick(frameNanos: Long) {
        pulse(frameNanos)
    }
}

// Modifier summary + measurement

private fun modifierSpec(modifier: Modifier): LayoutSpec {
    var padLeft = 0f; var padTop = 0f; var padRight = 0f; var padBottom = 0f
    var width: Float? = null
    var height: Float? = null
    var grow = 0f
    for (element in modifier.elements()) {
        when (element) {
            is PaddingElement -> {
                padLeft += element.padding.left.value
                padTop += element.padding.top.value
                padRight += element.padding.right.value
                padBottom += element.padding.bottom.value
            }
            is SizeElement -> {
                if (element.width.isSpecified) width = element.width.value
                if (element.height.isSpecified) height = element.height.value
            }
            is GrowElement -> grow = element.weight
            else -> Unit
        }
    }
    return LayoutSpec(
        paddingH = padLeft + padRight,
        paddingV = padTop + padBottom,
        padLeft = padLeft, padTop = padTop, padRight = padRight, padBottom = padBottom,
        width = width, height = height, grow = grow,
    )
}

@OptIn(ExperimentalForeignApi::class)
private fun textSize(text: String, fontSizePx: Float, weight: FontWeight? = null): Size = memScoped {
    val font = BirchFonts.forWeight(weight) ?: GetFontDefault()
    val measured = MeasureTextEx(font, text, fontSizePx, 1f)
    measured.useContents { Size(x, max(y, fontSizePx * 1.25f)) }
}

private fun fontSizeOf(node: BirchTextNode): Float =
    if (node.textStyle.fontSize.isSpecified) node.textStyle.fontSize.value else 16f

/** Intrinsic gap of an arrangement: only SpacedBy contributes a fixed gap. */
private fun gapOf(arrangement: Arrangement): Float =
    (arrangement as? Arrangement.SpacedBy)?.space?.value ?: 0f

/** Renderer button chrome padding: a bare Button has no style and still needs a
 *  visible hitbox; color fallbacks live in [RaylibDefaults]. */
private const val BUTTON_PADDING_H = 16f
private const val BUTTON_PADDING_V = 10f

/** Intrinsic (content) size, before padding/size modifiers. Grow is decided by parents. */
private fun intrinsicSize(node: BirchNode): Size = when (node) {
    is BirchTextNode -> textSize(node.text, fontSizeOf(node), node.textStyle.fontWeight)
    is BirchButtonNode -> run {
        // v1: the label is the concatenated Text children; bare buttons get fixed chrome.
        val labels = node.children.filterIsInstance<BirchTextNode>()
        val label = labels.joinToString("") { it.text }
        val fontSize = labels.maxOfOrNull { fontSizeOf(it) } ?: 16f
        // Heaviest label wins for measurement (all draw at their own weight).
        val weight = labels.maxByOrNull { it.textStyle.fontWeight?.ordinal ?: -1 }?.textStyle?.fontWeight
        val content = if (label.isNotEmpty()) textSize(label, fontSize, weight) else Size(96f, 36f)
        Size(content.width + BUTTON_PADDING_H * 2f, content.height + BUTTON_PADDING_V * 2f)
    }
    // Column and Scroll stack children identically on the main axis: intrinsic
    // main-axis size packs them with a fixed gap if the arrangement is SpacedBy;
    // free-space modes contribute no intrinsic size.
    is BirchColumnNode, is BirchScrollNode -> run {
        var w = 0f; var h = 0f; var first = true
        for (child in node.children) {
            val m = outerSize(child)
            if (m.width > w) w = m.width
            if (!first) h += gapOf(node.arrangement)
            h += m.height
            first = false
        }
        Size(w, h)
    }
    is BirchRowNode -> run {
        var w = 0f; var h = 0f; var first = true
        for (child in node.children) {
            val m = outerSize(child)
            if (!first) w += gapOf(node.arrangement)
            w += m.width
            if (m.height > h) h = m.height
            first = false
        }
        Size(w, h)
    }
    is BirchBoxNode -> run {
        // Overlay: content size is the largest child on each axis, not the sum.
        var w = 0f; var h = 0f
        for (child in node.children) {
            val m = outerSize(child)
            if (m.width > w) w = m.width
            if (m.height > h) h = m.height
        }
        Size(w, h)
    }
    is RaylibLazySlotNode -> run {
        var w = 0f; var h = 0f
        val vertical = node.orientation == Orientation.Vertical
        for (child in node.children) {
            val m = outerSize(child)
            if (vertical) {
                if (m.width > w) w = m.width
                h += m.height
            } else {
                w += m.width
                if (m.height > h) h = m.height
            }
        }
        Size(w, h)
    }
    // Root and LazyList: content decides nothing on its own (bounded by parent / explicit size).
    else -> Size(0f, 0f)
}

/** Outer size = intrinsic content + structural padding + explicit size overrides. */
private fun outerSize(node: BirchNode): Size {
    val scene = node as? RaylibSceneNode
    scene?.measuredSize?.let { return it }
    val spec = modifierSpec(node.modifier)
    val intrinsic = intrinsicSize(node)
    var width = intrinsic.width + spec.paddingH
    var height = intrinsic.height + spec.paddingV
    spec.width?.let { width = it }
    spec.height?.let { height = it }
    return Size(width, height).also { scene?.measuredSize = it }
}

private fun clearMeasuredSizes(node: BirchNode) {
    (node as? RaylibSceneNode)?.measuredSize = null
    for (child in node.children) clearMeasuredSizes(child)
    if (node is BirchLazyListNode) {
        for (slot in node.activeSlotsInOrder()) {
            clearMeasuredSizes(slot.root)
        }
    }
}

// Layout pass

/** Two-phase flex-lite: measure children, then place them along the main axis. */
private fun layoutNode(node: BirchNode, bounds: Frame) {
    (node as RaylibSceneNode).bounds = bounds
    when (node) {
        is BirchColumnNode -> layoutLinear(node, bounds, vertical = true)
        is BirchRowNode -> layoutLinear(node, bounds, vertical = false)
        is RaylibLazySlotNode -> layoutLinear(node, bounds, vertical = node.orientation == Orientation.Vertical)
        is RaylibLazyListNode -> layoutLazyList(node, bounds)
        // Root stays a fill-everything vertical stack; Box is a real overlay now.
        is BirchRootNode -> layoutLinear(node, bounds, vertical = true)
        is RaylibScrollNode -> layoutScroll(node, bounds)
        is BirchBoxNode -> layoutOverlay(node, bounds)
        // Buttons center their content in the chrome, matching the web renderer's
        // `align-items/justify-content: center`.
        is BirchButtonNode -> layoutButton(node, bounds)
        else -> Unit
    }
}

/**
 * Places a button's children inside its own frame: modifier padding, then the
 * renderer's button padding, with each child centered on both axes.
 *
 * Without this, button labels kept their zero default bounds and painted at the
 * window origin (the "button appears above the text" bug).
 */
private fun layoutButton(button: BirchButtonNode, bounds: Frame) {
    val padding = modifierSpec(button.modifier)
    val inner = Frame(
        x = bounds.x + padding.padLeft + BUTTON_PADDING_H,
        y = bounds.y + padding.padTop + BUTTON_PADDING_V,
        width = (bounds.width - padding.paddingH - BUTTON_PADDING_H * 2f).coerceAtLeast(0f),
        height = (bounds.height - padding.paddingV - BUTTON_PADDING_V * 2f).coerceAtLeast(0f),
    )
    for (child in button.children) {
        val size = outerSize(child)
        val width = minOf(size.width, inner.width)
        val height = minOf(size.height, inner.height)
        layoutNode(
            child,
            Frame(
                x = inner.x + (inner.width - width) / 2f,
                y = inner.y + (inner.height - height) / 2f,
                width = width,
                height = height,
            ),
        )
    }
}

/**
 * Runs a full layout of [root] against a window-sized content rect.
 */
internal fun runLayout(root: BirchRootNode, width: Float, height: Float) {
    clearMeasuredSizes(root)
    layoutNode(root, Frame(0f, 0f, width, height))
}

private fun layoutLinear(container: BirchContainerNode, bounds: Frame, vertical: Boolean) {
    val padding = modifierSpec(container.modifier)
    val inner = Frame(
        x = bounds.x + padding.padLeft,
        y = bounds.y + padding.padTop,
        width = (bounds.width - padding.paddingH).coerceAtLeast(0f),
        height = (bounds.height - padding.paddingV).coerceAtLeast(0f),
    )
    val children = container.children
    if (children.isEmpty()) return

    val arrangement = (container as? BirchStackNode)?.arrangement ?: Arrangement.Start
    // SpacedBy can carry a cross-axis alignment override; the container's own
    // alignment wins otherwise.
    val alignment = (arrangement as? Arrangement.SpacedBy)?.alignment
        ?: (container as? BirchStackNode)?.alignment
        ?: Alignment.Fill
    val sizes = children.map { outerSize(it) }
    val mainAxis = if (vertical) inner.height else inner.width
    val crossAxis = if (vertical) inner.width else inner.height

    // Growing children share whatever main-axis space remains after
    // non-growing siblings take their intrinsic size (plus gaps) — even when
    // that share is negative, i.e. they shrink to fit. Without this a scroll
    // viewport could never be shorter than its content, which makes scrolling
    // a no-op. Matches Compose: weighted children are sized by weight, not
    // intrinsic + leftover.
    val grown: List<Size> = run {
        val totalGrow = children.sumOf { it.growWeight().toDouble() }.toFloat()
        if (totalGrow <= 0f) return@run sizes
        val gap = gapOf(arrangement)
        val fixedExtent = children.mapIndexed { index, child -> child to sizes[index] }
            .filter { (child, _) -> child.growWeight() <= 0f }
            .sumOf { (_, size) -> (if (vertical) size.height else size.width).toDouble() }
            .toFloat() + gap * (children.size - 1)
        val remaining = (mainAxis - fixedExtent).coerceAtLeast(0f)
        children.mapIndexed { index, child ->
            val grow = child.growWeight()
            if (grow > 0f) {
                val share = remaining * (grow / totalGrow)
                if (vertical) sizes[index].copy(height = share)
                else sizes[index].copy(width = share)
            } else sizes[index]
        }
    }

    // Free-space distribution for the arrangement itself.
    val usedTotal = grown.sumOf { (if (vertical) it.height else it.width).toDouble() }.toFloat()
    val freeForArrangement = (mainAxis - usedTotal).coerceAtLeast(0f)
    val n = children.size
    val (offset, gap) = when (arrangement) {
        is Arrangement.SpacedBy -> 0f to arrangement.space.value
        is Arrangement.Start -> 0f to 0f
        is Arrangement.End -> freeForArrangement to 0f
        is Arrangement.Center -> freeForArrangement / 2f to 0f
        is Arrangement.SpaceBetween ->
            if (n > 1) 0f to freeForArrangement / (n - 1) else 0f to 0f
        is Arrangement.SpaceAround -> freeForArrangement / (2f * n) to freeForArrangement / n
        is Arrangement.SpaceEvenly -> freeForArrangement / (n + 1) to freeForArrangement / (n + 1)
    }

    var cursor = (if (vertical) inner.y else inner.x) + offset
    children.forEachIndexed { index, child ->
        val main = if (vertical) grown[index].height else grown[index].width
        val cross = if (vertical) grown[index].width else grown[index].height
        val crossSize = if (alignment == Alignment.Fill) crossAxis else cross
        val crossOffset = when (alignment) {
            Alignment.Fill, Alignment.Start -> 0f
            Alignment.Center -> (crossAxis - cross) / 2f
            Alignment.End -> crossAxis - cross
        }
        val frame = if (vertical) {
            Frame(inner.x + crossOffset, cursor, crossSize, main)
        } else {
            Frame(cursor, inner.y + crossOffset, main, crossSize)
        }
        layoutNode(child, frame)
        cursor += main + gap
    }
}

/**
 * Scroll layout: children stack from the top like a vertical column at full
 * available width, but with UNBOUNDED height — no grow distribution, no
 * arrangement free-space modes (packing modes would need a viewport constraint).
 * Records the total content height on the node for clipping and wheel scrolling.
 */
private fun layoutScroll(node: RaylibScrollNode, bounds: Frame) {
    val padding = modifierSpec(node.modifier)
    val inner = Frame(
        x = bounds.x + padding.padLeft,
        y = bounds.y + padding.padTop,
        width = (bounds.width - padding.paddingH).coerceAtLeast(0f),
        height = (bounds.height - padding.paddingV).coerceAtLeast(0f),
    )
    // SpacedBy can carry a cross-axis alignment override; the container's own
    // alignment wins otherwise.
    val alignment = (node.arrangement as? Arrangement.SpacedBy)?.alignment ?: node.alignment
    val gap = gapOf(node.arrangement)
    var cursor = inner.y
    var first = true
    for (child in node.children) {
        val size = outerSize(child)
        if (!first) cursor += gap
        first = false
        val crossSize = if (alignment == Alignment.Fill) inner.width else size.width
        val crossOffset = when (alignment) {
            Alignment.Fill, Alignment.Start -> 0f
            Alignment.Center -> (inner.width - size.width) / 2f
            Alignment.End -> inner.width - size.width
        }
        layoutNode(child, Frame(inner.x + crossOffset, cursor, crossSize, size.height))
        cursor += size.height
    }
    node.contentHeight = (cursor - inner.y).coerceAtLeast(0f)
    node.scrollY = node.scrollY.coerceIn(0f, max(0f, node.contentHeight - inner.height))
}

/**
 * Virtualized lazy layout: configures the shared [LazyViewportWindow], composes
 * only the active window + overscan slots, measures active slots synchronously
 * (with scroll anchoring), and lays out only the active slot subtrees.
 */
private fun layoutLazyList(node: RaylibLazyListNode, bounds: Frame) {
    val padding = modifierSpec(node.modifier)
    val inner = Frame(
        x = bounds.x + padding.padLeft,
        y = bounds.y + padding.padTop,
        width = (bounds.width - padding.paddingH).coerceAtLeast(0f),
        height = (bounds.height - padding.paddingV).coerceAtLeast(0f),
    )
    val isVertical = node.orientation == Orientation.Vertical
    val innerMain = if (isVertical) inner.height else inner.width
    val innerCross = if (isVertical) inner.width else inner.height
    val gap = gapOf(node.arrangement)
    val estimate = if (node.estimatedItemSize.isSpecified && node.estimatedItemSize.value > 0f) {
        node.estimatedItemSize.value
    } else {
        48f
    }

    node.viewport.configure(
        itemCount = node.itemProvider.itemCount,
        gap = gap,
        overscan = node.overscan,
        estimatedItemSize = estimate,
        orientation = node.orientation,
        viewportSize = innerMain,
        provider = node.itemProvider,
    )
    node.ensureDriverBound()

    val range1 = node.viewport.computeActiveRange()
    node.bindWindow(range1)

    fun measureActiveSlots() {
        for (slot in node.activeSlotsInOrder()) {
            val slotRoot = slot.root as RaylibLazySlotNode
            slotRoot.orientation = node.orientation
            slotRoot.measuredSize = null
            val measured = outerSize(slotRoot)
            val mainSize = if (isVertical) measured.height else measured.width
            node.viewport.recordMeasurementAndAnchor(slot.index, mainSize)
        }
    }

    measureActiveSlots()
    val range2 = node.viewport.computeActiveRange()
    if (range2 != range1) {
        node.bindWindow(range2)
        measureActiveSlots()
    }

    val alignment = (node.arrangement as? Arrangement.SpacedBy)?.alignment ?: node.alignment
    val active = node.activeSlotsInOrder()
    node.viewport.updateTrackedKeys(active)

    for (slot in active) {
        val slotRoot = slot.root as RaylibLazySlotNode
        val size = outerSize(slotRoot)
        val mainOffset = node.viewport.offsetOf(slot.index)
        val mainSize = if (isVertical) size.height else size.width
        val crossChild = if (isVertical) size.width else size.height
        val crossSize = if (alignment == Alignment.Fill) innerCross else crossChild
        val crossOffset = when (alignment) {
            Alignment.Fill, Alignment.Start -> 0f
            Alignment.Center -> (innerCross - crossChild) / 2f
            Alignment.End -> innerCross - crossChild
        }
        val frame = if (isVertical) {
            Frame(inner.x + crossOffset, inner.y + mainOffset, crossSize, mainSize)
        } else {
            Frame(inner.x + mainOffset, inner.y + crossOffset, mainSize, crossSize)
        }
        layoutNode(slotRoot, frame)
    }

    node.needsRebind = false
    val snapshot = node.viewport.computeLayoutInfo(node.itemProvider)
    node.state?.updateLayoutInfo(
        firstVisibleItemIndex = snapshot.firstVisibleIndex,
        firstVisibleItemScrollOffset = snapshot.firstVisibleScrollOffset,
        layoutInfo = snapshot.layoutInfo,
        canScrollBackward = snapshot.canScrollBackward,
        canScrollForward = snapshot.canScrollForward,
    )
}

/**
 * Overlay placement for Box: each child is measured at its own size (explicit size
 * modifiers win) and anchored per [BirchBoxNode.alignment]; a child with a
 * positive [GrowElement] fills both axes instead.
 */
private fun layoutOverlay(box: BirchBoxNode, bounds: Frame) {
    val padding = modifierSpec(box.modifier)
    val inner = Frame(
        x = bounds.x + padding.padLeft,
        y = bounds.y + padding.padTop,
        width = (bounds.width - padding.paddingH).coerceAtLeast(0f),
        height = (bounds.height - padding.paddingV).coerceAtLeast(0f),
    )
    val anchor = box.alignment
    for (child in box.children) {
        val fills = child.growWeight() > 0f
        val size = outerSize(child)
        val width = if (fills) inner.width else size.width
        val height = if (fills) inner.height else size.height
        // A child's AlignElement (BoxScope.align) overrides the Box's default anchor.
        val childAnchor = child.alignOf() ?: anchor
        val x = when (childAnchor.horizontalRank) {
            0 -> inner.x
            1 -> inner.x + (inner.width - width) / 2f
            else -> inner.x + (inner.width - width)
        }
        val y = when (childAnchor.verticalRank) {
            0 -> inner.y
            1 -> inner.y + (inner.height - height) / 2f
            else -> inner.y + (inner.height - height)
        }
        layoutNode(child, Frame(x, y, width, height))
    }
}

// Drawing

@OptIn(ExperimentalForeignApi::class)
internal fun cColor(color: Color, alphaMultiplier: Float = 1f) = cValue<raylib.Color> {
    r = (color.red * 255f).roundToInt().coerceIn(0, 255).toUByte()
    g = (color.green * 255f).roundToInt().coerceIn(0, 255).toUByte()
    b = (color.blue * 255f).roundToInt().coerceIn(0, 255).toUByte()
    a = (color.alpha * alphaMultiplier * 255f).roundToInt().coerceIn(0, 255).toUByte()
}

/** Flat approximation of a gradient (v1): first→last color interpolation. */
private fun flattenGradient(paint: Paint.Gradient): Color {
    if (paint.colors.size <= 1) return paint.colors.firstOrNull() ?: Color.White
    val first = paint.colors.first()
    val last = paint.colors.last()
    return Color(
        alpha = (first.alpha + last.alpha) / 2f,
        red = (first.red + last.red) / 2f,
        green = (first.green + last.green) / 2f,
        blue = (first.blue + last.blue) / 2f,
    )
}

private fun styleOf(node: BirchNode): StyleSpec? = when (node) {
    is BirchBoxNode -> node.style
    is BirchColumnNode -> node.style
    is BirchScrollNode -> node.style
    is BirchRowNode -> node.style
    is BirchButtonNode -> node.style
    is BirchTextNode -> node.style
    is BirchSpacerNode -> node.style
    else -> null
}

private fun roundnessOf(bounds: Frame, cornerRadius: Dp?): Float {
    val minDim = minOf(bounds.width, bounds.height)
    val radius = cornerRadius?.value ?: 0f
    return if (minDim > 0f && radius > 0f) (2f * radius / minDim).coerceIn(0f, 1f) else 0f
}

@OptIn(ExperimentalForeignApi::class)
private fun drawBackground(bounds: Frame, paint: Paint?, cornerRadius: Dp? = null, alpha: Float = 1f) {
    val base = when (paint) {
        is Paint.Solid -> paint.color
        is Paint.Gradient -> flattenGradient(paint)
        is Paint.Glass -> Color(0x38FFFFFFu)   // translucent scrim standing in for glass
        null -> return
    }
    val rect = cValue<raylib.Rectangle> {
        x = bounds.x; y = bounds.y
        width = bounds.width; height = bounds.height
    }
    val roundness = roundnessOf(bounds, cornerRadius)
    if (roundness > 0f) {
        DrawRectangleRounded(rect, roundness, 8, cColor(base, alpha))
    } else {
        DrawRectangleRec(rect, cColor(base, alpha))
    }
}

@OptIn(ExperimentalForeignApi::class)
private fun drawBorder(bounds: Frame, widthDp: Dp, borderColor: Color, cornerRadius: Dp? = null, alpha: Float = 1f) {
    val rect = cValue<raylib.Rectangle> {
        x = bounds.x; y = bounds.y
        width = bounds.width; height = bounds.height
    }
    val roundness = roundnessOf(bounds, cornerRadius)
    if (roundness > 0f) {
        DrawRectangleRoundedLinesEx(rect, roundness, 8, widthDp.value, cColor(borderColor, alpha))
    } else {
        DrawRectangleLinesEx(rect, widthDp.value, cColor(borderColor, alpha))
    }
}

private val scissorStack = ArrayDeque<Frame>()

@OptIn(ExperimentalForeignApi::class)
private fun pushScissor(bounds: Frame) {
    val next = scissorStack.lastOrNull()?.let { parent ->
        val x1 = max(parent.x, bounds.x)
        val y1 = max(parent.y, bounds.y)
        val x2 = min(parent.x + parent.width, bounds.x + bounds.width)
        val y2 = min(parent.y + parent.height, bounds.y + bounds.height)
        Frame(x1, y1, max(0f, x2 - x1), max(0f, y2 - y1))
    } ?: bounds
    scissorStack.addLast(next)
    BeginScissorMode(
        next.x.toInt(),
        next.y.toInt(),
        next.width.toInt().coerceAtLeast(0),
        next.height.toInt().coerceAtLeast(0),
    )
}

@OptIn(ExperimentalForeignApi::class)
private fun popScissor() {
    scissorStack.removeLastOrNull()
    val parent = scissorStack.lastOrNull()
    if (parent == null) {
        EndScissorMode()
    } else {
        BeginScissorMode(
            parent.x.toInt(),
            parent.y.toInt(),
            parent.width.toInt().coerceAtLeast(0),
            parent.height.toInt().coerceAtLeast(0),
        )
    }
}

@OptIn(ExperimentalForeignApi::class)
private fun drawNode(
    node: BirchNode,
    inheritedForeground: Color? = null,
    inheritedAlpha: Float = 1f,
    deviceTheme: DeviceTheme = DeviceTheme.Light,
    painter: NodePainter? = null,
    yOffset: Float = 0f,
    xOffset: Float = 0f,
) {
    val spec = styleOf(node)
    val laid = node as RaylibSceneNode
    val bounds = Frame(laid.bounds.x + xOffset, laid.bounds.y + yOffset, laid.bounds.width, laid.bounds.height)
    val isButton = node is BirchButtonNode
    val effectiveCornerRadius = spec?.cornerRadius ?: if (isButton) Dp(8f) else null
    // Subtree alpha (ROADMAP E3): StyleSpec.opacity multiplies down, so
    // Crossfade/AnimatedVisibility fade entire subtrees.
    val alpha = inheritedAlpha * (spec?.opacity ?: 1f)

    // Modifier.scale: visual-only transform around the node's painted center.
    // The pivot uses the DRAWN bounds (they include the scroll yOffset, which
    // is what the paint calls below actually use). Children recurse inside the
    // matrix, so a scaled container scales its subtree — matching web/Compose.
    val scale = scaleOf(node)
    if (scale != null) {
        val cx = bounds.x + bounds.width / 2f
        val cy = bounds.y + bounds.height / 2f
        rlPushMatrix()
        rlTranslatef(cx, cy, 0f)
        rlScalef(scale.scaleX, scale.scaleY, 1f)
        rlTranslatef(-cx, -cy, 0f)
    }

    // Paint SPI (ROADMAP C5): a painter that returns true takes over this node's
    // own paint (background/border/label chrome). Children are still laid out and
    // still painted afterwards, so containers never lose their subtrees.
    val painted = painter?.draw(node, bounds, spec ?: StyleSpec()) == true

    if (!painted) {
        // Renderer fallback for theme-less buttons (see RaylibDefaults).
        if (isButton) {
            drawBackground(
                bounds,
                spec?.background ?: Paint.Solid(RaylibDefaults.buttonBackground(deviceTheme)),
                effectiveCornerRadius,
                alpha,
            )
        } else {
            drawBackground(bounds, spec?.background, effectiveCornerRadius, alpha)
        }
    }

    when (node) {
        is BirchButtonNode -> {
            // Label color precedence matches text: own style > inherited > fallback.
            val labelColor = spec?.foreground ?: RaylibDefaults.buttonText(deviceTheme)
            node.children.forEach { drawNode(it, labelColor, alpha, deviceTheme, painter, yOffset, xOffset) }
        }
        is BirchTextNode -> {
            if (!painted) {
                val color = spec?.foreground
                    ?: node.textStyle.color
                    ?: inheritedForeground
                    ?: RaylibDefaults.textColor(deviceTheme)
                val font = BirchFonts.forWeight(node.textStyle.fontWeight) ?: GetFontDefault()
                val padding = modifierSpec(node.modifier)
                DrawTextEx(
                    font,
                    node.text,
                    cValue<raylib.Vector2> {
                        x = bounds.x + padding.padLeft
                        y = bounds.y + padding.padTop
                    },
                    fontSizeOf(node),
                    1f,
                    cColor(color, alpha),
                )
            }
        }
        is BirchScrollNode -> {
            // Children live in content coordinates laid out below the viewport:
            // clip to the node's own bounds (intersected with any outer scroll
            // scissor) and shift the pass up by scrollY.
            val scroll = node as RaylibScrollNode
            pushScissor(bounds)
            val childYOffset = yOffset - scroll.scrollY
            node.children.forEach { drawNode(it, inheritedForeground, alpha, deviceTheme, painter, childYOffset, xOffset) }
            popScissor()
        }
        is RaylibLazyListNode -> {
            pushScissor(bounds)
            val isVertical = node.orientation == Orientation.Vertical
            val childXOffset = if (isVertical) xOffset else xOffset - node.viewport.scrollOffset
            val childYOffset = if (isVertical) yOffset - node.viewport.scrollOffset else yOffset
            for (slot in node.activeSlotsInOrder()) {
                val sb = (slot.root as RaylibSceneNode).bounds
                val drawnX = sb.x + childXOffset
                val drawnY = sb.y + childYOffset
                val intersects = drawnX + sb.width > bounds.x &&
                    drawnX < bounds.x + bounds.width &&
                    drawnY + sb.height > bounds.y &&
                    drawnY < bounds.y + bounds.height
                if (intersects) {
                    drawNode(slot.root, inheritedForeground, alpha, deviceTheme, painter, childYOffset, childXOffset)
                }
            }
            popScissor()
        }
        else -> {
            // Containers and spacers: only their children paint below them.
            node.children.forEach { drawNode(it, inheritedForeground, alpha, deviceTheme, painter, yOffset, xOffset) }
        }
    }

    if (!painted) {
        val borderWidth = spec?.borderWidth ?: if (isButton) Dp(1f) else null
        val borderColor = spec?.borderColor
            ?: if (isButton) RaylibDefaults.buttonBorder(deviceTheme) else null
        borderWidth?.takeIf { it.value > 0f }?.let {
            drawBorder(bounds, it, borderColor ?: Color.Transparent, effectiveCornerRadius, alpha)
        }
    }

    if (scale != null) rlPopMatrix()
}

private fun scaleOf(node: BirchNode): ScaleElement? =
    node.modifier.elements().filterIsInstance<ScaleElement>().lastOrNull()

// Input

@OptIn(ExperimentalForeignApi::class)
private fun handleInput(root: BirchNode) {
    val (wx, wy) = GetMouseWheelMoveV().useContents { x to y }
    if (wx != 0f || wy != 0f) {
        val (mx, my) = GetMousePosition().useContents { x to y }
        // Prefer the scroll container under the cursor; otherwise fall back to
        // the first vertical scrollable in the tree (page-style scrolling).
        if (!dispatchScroll(root, mx, my, wx, wy)) {
            firstScrollable(root)?.let { applyWheel(it, wx, wy) }
        }
    }
    if (IsMouseButtonPressed(MOUSE_BUTTON_LEFT.toInt())) {
        val (x, y) = GetMousePosition().useContents { x to y }
        dispatchClick(root, x, y)
    }
}

/** Depth-first search for a scroll container fallback, preferring vertical lists. */
private fun firstScrollable(node: BirchNode): BirchNode? {
    var fallback: BirchNode? = null
    fun visit(n: BirchNode): BirchNode? {
        if (n is RaylibScrollNode) return n
        if (n is RaylibLazyListNode) {
            if (n.orientation == Orientation.Vertical) return n
            if (fallback == null) fallback = n
        }
        for (child in n.children) {
            visit(child)?.let { return it }
        }
        if (n is RaylibLazyListNode) {
            for (slot in n.activeSlotsInOrder()) {
                visit(slot.root)?.let { return it }
            }
        }
        return null
    }
    return visit(node) ?: fallback
}

/** Applies one wheel step to [node], clamped to the content extent. */
private fun applyWheel(node: BirchNode, wx: Float, wy: Float) {
    when (node) {
        is RaylibScrollNode -> {
            val delta = if (wy != 0f) wy else wx
            val viewport = (node.bounds.height - modifierSpec(node.modifier).paddingV).coerceAtLeast(0f)
            node.scrollY = (node.scrollY - delta * 48f)
                .coerceIn(0f, max(0f, node.contentHeight - viewport))
        }
        is RaylibLazyListNode -> {
            val delta = if (node.orientation == Orientation.Horizontal) {
                if (wx != 0f) wx else wy
            } else {
                wy
            }
            if (delta != 0f) {
                node.viewport.setScrollOffset(node.viewport.scrollOffset - delta * 48f)
                node.needsRebind = true
            }
        }
    }
}

private fun unscrollPoint(node: BirchNode, x: Float, y: Float): Pair<Float, Float> = when (node) {
    is RaylibScrollNode -> x to (y + node.scrollY)
    is RaylibLazyListNode -> if (node.orientation == Orientation.Vertical) {
        x to (y + node.viewport.scrollOffset)
    } else {
        (x + node.viewport.scrollOffset) to y
    }
    else -> x to y
}

/**
 * Applies the mouse wheel to the deepest scroll node under the cursor (the
 * top-most hit wins). Callers pass the point in the node's own laid space;
 * ancestors' scroll shifts and scales are undone on the way down, so hit
 * testing matches the positions [drawNode] used to paint.
 */
private fun dispatchScroll(
    node: BirchNode,
    x: Float,
    y: Float,
    wx: Float,
    wy: Float,
): Boolean {
    val (lx, ly) = unscrollPoint(node, x, y)
    if (node is RaylibLazyListNode) {
        for (slot in node.activeSlotsInOrder().asReversed()) {
            val child = slot.root
            val laid = (child as? RaylibSceneNode)?.bounds ?: continue
            val hit = untransform(child, laid, lx, ly)
            if (hit.visual.contains(lx, ly) && dispatchScroll(child, hit.px, hit.py, wx, wy)) return true
        }
    }
    for (child in node.children.asReversed()) {
        val laid = (child as? RaylibSceneNode)?.bounds ?: continue
        val hit = untransform(child, laid, lx, ly)
        if (hit.visual.contains(lx, ly) && dispatchScroll(child, hit.px, hit.py, wx, wy)) return true
    }
    if (node is RaylibScrollNode || node is RaylibLazyListNode) {
        applyWheel(node, wx, wy)
        return true
    }
    return false
}

/**
 * Maps a laid-space point [lx, ly] onto [child]'s frame when the child carries
 * a [ScaleElement]. Returns the child's VISUAL frame (laid bounds scaled around
 * their center) plus the point unmapped back into the child's laid space, so
 * descendants hit-test in their own coordinates.
 */
private data class HitTransform(val visual: Frame, val px: Float, val py: Float)

private fun untransform(child: BirchNode, laid: Frame, lx: Float, ly: Float): HitTransform {
    val scale = scaleOf(child) ?: return HitTransform(laid, lx, ly)
    if (scale.scaleX <= 0f || scale.scaleY <= 0f) return HitTransform(laid, lx, ly)
    val cx = laid.x + laid.width / 2f
    val cy = laid.y + laid.height / 2f
    val visual = Frame(
        cx - laid.width * scale.scaleX / 2f,
        cy - laid.height * scale.scaleY / 2f,
        laid.width * scale.scaleX,
        laid.height * scale.scaleY,
    )
    return HitTransform(
        visual,
        px = cx + (lx - cx) / scale.scaleX,
        py = cy + (ly - cy) / scale.scaleY,
    )
}

/**
 * Returns true when [node] or a descendant consumed the click (top-most wins).
 * Callers pass the point in the node's own laid space (ancestors' scroll
 * shifts and scales already undone), so hit-testing matches the positions
 * [drawNode] used to paint.
 */
private fun dispatchClick(node: BirchNode, x: Float, y: Float): Boolean {
    val (lx, ly) = unscrollPoint(node, x, y)
    if (node is RaylibLazyListNode) {
        for (slot in node.activeSlotsInOrder().asReversed()) {
            val child = slot.root
            val laid = (child as? RaylibSceneNode)?.bounds ?: continue
            val hit = untransform(child, laid, lx, ly)
            if (hit.visual.contains(lx, ly) && dispatchClick(child, hit.px, hit.py)) return true
        }
    }
    for (child in node.children.asReversed()) {
        val laid = (child as? RaylibSceneNode)?.bounds ?: continue
        val hit = untransform(child, laid, lx, ly)
        if (hit.visual.contains(lx, ly) && dispatchClick(child, hit.px, hit.py)) return true
    }
    if (node is BirchButtonNode && node.enabled) {
        if ((node as RaylibSceneNode).bounds.contains(lx, ly)) {
            node.onClick()
            return true
        }
    }
    return false
}
