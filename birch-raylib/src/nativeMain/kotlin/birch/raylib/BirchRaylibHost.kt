@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package birch.raylib

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.mutableStateOf
import birch.core.BirchBottomSheetNode
import birch.core.BirchBoxNode
import birch.core.BirchButtonNode
import birch.core.BirchCheckboxNode
import birch.core.BirchColumnNode
import birch.core.BirchComposable
import birch.core.BirchComposition
import birch.core.BirchDialogNode
import birch.core.BirchHostNode
import birch.core.BirchNode
import birch.core.BirchOverlayNode
import birch.core.BirchPopupNode
import birch.core.BirchRadioButtonNode
import birch.core.BirchRoot
import birch.core.BirchRootNode
import birch.core.BirchRowNode
import birch.core.BirchRuntime
import birch.core.BirchScrollNode
import birch.core.BirchSpacerNode
import birch.core.BirchSwitchNode
import birch.core.BirchTextNode
import birch.core.FramePulseClock
import birch.core.devtools.FrameMonitor
import birch.core.layout.FlexLiteLayoutEngine
import birch.core.layout.LayoutMeasurer
import birch.core.layout.LayoutRect
import birch.core.layout.LayoutResult
import birch.core.layout.LayoutSize
import birch.core.layout.scaleElement
import birch.core.layout.toLayoutSpec
import birch.core.widgets.BottomSheetDetent
import birch.core.widgets.OverlayDefaults
import birch.core.widgets.OverlayDismissReason
import birch.core.widgets.resolveVisualTransform
import birch.core.lazy.BirchLazyListNode
import birch.core.style.BirchTheme
import birch.core.style.DeviceTheme
import birch.core.style.LocalDeviceTheme
import birch.core.style.Paint
import birch.core.style.StyleSpec
import birch.core.ui.Alignment
import birch.core.ui.Alignment2D
import birch.core.ui.Arrangement
import birch.core.ui.horizontalRank
import birch.core.ui.verticalRank
import birch.core.ui.Color
import birch.core.ui.Dp
import birch.core.ui.FontWeight
import birch.core.ui.Orientation
import birch.core.ui.ScaleElement
import birch.core.ui.TextAlign
import birch.interop.BirchScreen
import birch.interop.BirchScreenHandle
import birch.interop.mountScreen
import kotlinx.cinterop.CValue
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.cValue
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.useContents
import raylib.*
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.time.TimeSource

/**
 * Shared raylib Birch runtime for embedded [BirchRaylibSurface] instances.
 * Reference-counts bundled GPU font resources across active surfaces.
 */
internal object BirchRaylibRuntime {
    val clock = RaylibFrameClock()
    val dispatcher = RaylibFrameDispatcher()
    val runtime = BirchRuntime(
        mainDispatcher = dispatcher,
        frameClock = clock,
        deviceTheme = mutableStateOf(DeviceTheme.Light),
        onStart = { BirchFonts.acquire() },
        onStop = { BirchFonts.release() },
    )
}

/**
 * Inverted-loop embedded Birch surface for native C/C++/Rust/Go/Zig raylib hosts
 * that own `InitWindow`, `while (!WindowShouldClose())`, and `BeginDrawing()`/`EndDrawing()`.
 */
public class BirchRaylibSurface<Props : Any> internal constructor(
    private val rootNode: BirchRootNode,
    private val handle: BirchScreenHandle<Props>,
    private val slotRegistry: RaylibSlotRegistry,
    initialDeviceTheme: DeviceTheme,
    initialNodePainter: NodePainter?,
) : BirchScreenHandle<Props> by handle {

    private val scissors = RaylibScissorStack()
    private var currentDeviceTheme: DeviceTheme = initialDeviceTheme
    private var nodePainter: NodePainter? = initialNodePainter
    private var disposed: Boolean = false
    private var layoutDirty: Boolean = true
    private var lastViewportW: Float = -1f
    private var lastViewportH: Float = -1f

    internal fun markLayoutDirty() {
        layoutDirty = true
    }

    /** Drains Compose recompositions and animations for this frame timestamp. */
    public fun tick(nowNanos: Long) {
        if (disposed) return
        BirchRaylibRuntime.dispatcher.drain()
        BirchRaylibRuntime.clock.tick(nowNanos)
        BirchRaylibRuntime.dispatcher.drain()
    }

    /**
     * Dispatches clicks, pointer drags (for native slots), and wheel scrolls inside
     * [viewport]. Returns `true` if the event hit or was consumed by this surface.
     */
    public fun handleInput(viewport: Frame): Boolean {
        if (disposed) return false
        val consumed = handleInputForRoot(rootNode, viewport)
        if (consumed) layoutDirty = true
        return consumed
    }

    /** Lays out the Birch node tree inside [viewport] coordinates when dirty or viewport resized. */
    public fun layout(viewport: Frame) {
        if (disposed) return
        val sizeChanged = viewport.width != lastViewportW || viewport.height != lastViewportH
        if (!layoutDirty && !sizeChanged && !hasDirtyLazyList(rootNode)) return
        layoutDirty = false
        lastViewportW = viewport.width
        lastViewportH = viewport.height
        val rect = LayoutRect(viewport.x, viewport.y, viewport.width, viewport.height)
        applyLayoutResult(layoutEngine.layoutSubtree(rootNode, rect, raylibMeasurer), raylibMeasurer)
        layoutOverlays(rootNode, viewport, raylibMeasurer)
    }

    /**
     * Draws this Birch surface clipped to [viewport]. Caller owns
     * `BeginDrawing()` / `EndDrawing()`.
     */
    public fun draw(viewport: Frame) {
        if (disposed) return
        scissors.clear()
        scissors.push(viewport)
        drawNode(
            node = rootNode,
            deviceTheme = currentDeviceTheme,
            painter = nodePainter,
            scissors = scissors,
        )
        drawOverlays(rootNode, viewport, currentDeviceTheme, nodePainter, scissors)
        scissors.pop()
    }

    /** Dynamically sets or replaces a reverse-interop [RaylibNativeSlot] for [name]. */
    public fun setSlot(name: String, slot: RaylibNativeSlot?) {
        if (disposed) return
        slotRegistry.setSlot(name, slot)
        layoutDirty = true
    }

    /** Sets or clears a custom [NodePainter] for this surface. */
    public fun setNodePainter(painter: NodePainter?) {
        if (disposed) return
        nodePainter = painter
    }

    override fun setDeviceTheme(theme: DeviceTheme?) {
        if (disposed) return
        currentDeviceTheme = theme ?: DeviceTheme.Light
        layoutDirty = true
        handle.setDeviceTheme(theme)
    }

    override fun dispose() {
        if (disposed) return
        disposed = true
        scissors.clear()
        handle.dispose()
    }
}

/**
 * Native desktop host built directly on raylib's immediate-mode API.
 */
public object BirchRaylib {

    public fun runWindow(
        title: String,
        width: Int,
        height: Int,
        fps: Int = 60,
        deviceTheme: DeviceTheme = DeviceTheme.Light,
        nodePainter: NodePainter? = null,
        content: @Composable @BirchComposable () -> Unit,
    ) {
        SetConfigFlags(FLAG_VSYNC_HINT or FLAG_MSAA_4X_HINT or FLAG_WINDOW_HIGHDPI)
        InitWindow(width, height, title)
        SetExitKey(0)
        SetTargetFPS(fps)
        BirchFonts.acquire()

        var root: BirchRoot? = null
        val clock = RaylibFrameClock()
        val dispatcher = RaylibFrameDispatcher()
        var layoutDirty = true
        val factory = RaylibWidgetFactory(
            renderDispatcher = dispatcher,
            onLayoutDirty = { layoutDirty = true },
        )
        try {
            val scissors = RaylibScissorStack()
            root = BirchComposition(
                widgetFactory = factory,
                mainDispatcher = dispatcher,
                frameClock = clock,
                onDispose = { factory.rootNode.dispose() },
            ) {
                CompositionLocalProvider(LocalDeviceTheme provides deviceTheme) {
                    content()
                }
            }
            val started = TimeSource.Monotonic.markNow()
            var lastFrameNanos = -1L
            var lastScreenW = -1f
            var lastScreenH = -1f
            while (!WindowShouldClose()) {
                val nowNanos = started.elapsedNow().inWholeNanoseconds
                if (lastFrameNanos >= 0L) {
                    FrameMonitor.recordFrame(nowNanos - lastFrameNanos)
                }
                lastFrameNanos = nowNanos
                dispatcher.drain()
                clock.tick(nowNanos)
                dispatcher.drain()
                if (handleInputForRoot(factory.rootNode, viewport = null)) {
                    layoutDirty = true
                }
                val screenW = GetScreenWidth().toFloat()
                val screenH = GetScreenHeight().toFloat()
                if (layoutDirty || screenW != lastScreenW || screenH != lastScreenH || hasDirtyLazyList(factory.rootNode)) {
                    layoutDirty = false
                    lastScreenW = screenW
                    lastScreenH = screenH
                    runLayout(factory.rootNode, screenW, screenH)
                }
                BeginDrawing()
                ClearBackground(cColor(RaylibDefaults.windowBackground(deviceTheme)))
                scissors.clear()
                val frameViewport = Frame(0f, 0f, screenW, screenH)
                scissors.push(frameViewport)
                drawNode(factory.rootNode, deviceTheme = deviceTheme, painter = nodePainter, scissors = scissors)
                drawOverlays(factory.rootNode, frameViewport, deviceTheme, nodePainter, scissors)
                scissors.pop()
                EndDrawing()
            }
        } finally {
            root?.dispose()
            BirchFonts.release()
            CloseWindow()
        }
    }

    /**
     * Creates an inverted-loop [BirchRaylibSurface] for embedding inside an
     * existing raylib application or game window.
     */
    public fun <Props : Any, Events : Any> createSurface(
        screen: BirchScreen<Props, Events>,
        initialProps: Props,
        events: Events,
        theme: BirchTheme? = null,
        deviceTheme: DeviceTheme = DeviceTheme.Light,
        nodePainter: NodePainter? = null,
        slots: Map<String, RaylibNativeSlot> = emptyMap(),
    ): BirchRaylibSurface<Props> {
        val slotRegistry = RaylibSlotRegistry(slots)
        var surfaceRef: BirchRaylibSurface<Props>? = null
        val factory = RaylibWidgetFactory(
            slotRegistry = slotRegistry,
            renderDispatcher = BirchRaylibRuntime.dispatcher,
            onLayoutDirty = { surfaceRef?.markLayoutDirty() },
        )
        val mounted = BirchRaylibRuntime.runtime.mountScreen(
            screen = screen,
            widgetFactory = factory,
            initialProps = initialProps,
            events = events,
            initialTheme = theme,
            initialDeviceTheme = deviceTheme,
            onDispose = {
                factory.rootNode.dispose()
                slotRegistry.clear()
            },
        )
        return BirchRaylibSurface(
            rootNode = mounted.mount.rootNode,
            handle = mounted.handle,
            slotRegistry = slotRegistry,
            initialDeviceTheme = deviceTheme,
            initialNodePainter = nodePainter,
        ).also { surfaceRef = it }
    }
}

// Frame clock

internal class RaylibFrameClock : FramePulseClock() {
    fun tick(frameNanos: Long) {
        pulse(frameNanos)
    }
}

// Layout pass (shared FlexLiteLayoutEngine in birch-core)

internal fun wrapTextLines(
    text: String,
    maxWidth: Float,
    measureLine: (String) -> Float,
): List<String> {
    if (text.isEmpty()) return listOf("")
    val paragraphs = text.split('\n')
    if (!maxWidth.isFinite() || maxWidth <= 0f) return paragraphs
    val lines = ArrayList<String>(paragraphs.size)
    for (paragraph in paragraphs) {
        if (paragraph.isEmpty() || measureLine(paragraph) <= maxWidth) {
            lines += paragraph
            continue
        }
        val words = paragraph.split(' ')
        var current = ""
        for (word in words) {
            if (current.isEmpty()) {
                current = word
            } else {
                val candidate = "$current $word"
                if (measureLine(candidate) <= maxWidth) {
                    current = candidate
                } else {
                    lines += current
                    current = word
                }
            }
        }
        lines += current
    }
    return lines
}

@OptIn(ExperimentalForeignApi::class)
private fun raylibLineHeight(font: CValue<Font>, fontSizePx: Float): Float = memScoped {
    val ag = MeasureTextEx(font, "Ag", fontSizePx, 1f)
    ag.useContents { max(y, fontSizePx * 1.25f) }
}

@OptIn(ExperimentalForeignApi::class)
private fun measureWrappedText(
    text: String,
    fontSizePx: Float,
    weight: FontWeight?,
    maxWidth: Float,
): LayoutSize {
    val font = BirchFonts.forWeight(weight) ?: GetFontDefault()
    val lineHeight = raylibLineHeight(font, fontSizePx)
    val measureLine: (String) -> Float = { line ->
        if (line.isEmpty()) 0f
        else memScoped { MeasureTextEx(font, line, fontSizePx, 1f).useContents { x } }
    }
    val lines = wrapTextLines(text, maxWidth, measureLine)
    var maxW = 0f
    for (line in lines) {
        val w = measureLine(line)
        if (w > maxW) maxW = w
    }
    return LayoutSize(maxW, lineHeight * lines.size.coerceAtLeast(1))
}

private fun fontSizeOf(node: BirchTextNode): Float =
    if (node.textStyle.fontSize.isSpecified) node.textStyle.fontSize.value else 16f

private val layoutEngine = FlexLiteLayoutEngine(
    buttonPaddingH = 16f,
    buttonPaddingV = 10f,
    emptyButtonWidth = 128f,
    emptyButtonHeight = 56f,
)

private val raylibMeasurer = object : LayoutMeasurer {
    override fun measureText(node: BirchTextNode): LayoutSize =
        measureText(node, Float.POSITIVE_INFINITY)

    override fun measureText(node: BirchTextNode, maxWidth: Float): LayoutSize =
        measureWrappedText(node.text, fontSizeOf(node), node.textStyle.fontWeight, maxWidth)

    override fun measureNativeOuter(node: BirchNode): LayoutSize? {
        if (node is RaylibImageNode) {
            val pad = node.modifier.toLayoutSpec().padding
            return LayoutSize(
                width = node.textureWidth + pad.horizontal,
                height = node.textureHeight + pad.vertical,
            )
        }
        if (node !is RaylibHostNode) return null
        val slot = node.activeSlot() ?: return null
        val inner = slot.measure()
        val pad = node.modifier.toLayoutSpec().padding
        return LayoutSize(
            width = inner.width + pad.horizontal,
            height = inner.height + pad.vertical,
        )
    }
}

internal fun runLayout(
    root: BirchRootNode,
    width: Float,
    height: Float,
    measurer: LayoutMeasurer = raylibMeasurer,
) {
    applyLayoutResult(layoutEngine.layout(root, width, height, measurer), measurer)
    layoutOverlays(root, Frame(0f, 0f, width, height), measurer)
}

private fun hasDirtyLazyList(node: BirchNode): Boolean {
    if (node is RaylibLazyListNode) {
        if (node.needsRebind) return true
        for (slot in node.activeSlotsInOrder()) {
            if (hasDirtyLazyList(slot.root)) return true
        }
    }
    for (child in node.children) {
        if (hasDirtyLazyList(child)) return true
    }
    return false
}

private fun applyLayoutResult(
    result: LayoutResult,
    measurer: LayoutMeasurer = raylibMeasurer,
) {
    val lazyLists = mutableListOf<Pair<RaylibLazyListNode, LayoutRect>>()
    for ((node, rect) in result.bounds) {
        (node as? RaylibSceneNode)?.bounds = Frame(rect.x, rect.y, rect.width, rect.height)
        if (node is RaylibLazyListNode) {
            lazyLists += node to rect
        }
    }
    for ((scrollNode, contentHeight) in result.scrollContentHeights) {
        val raylibScroll = scrollNode as? RaylibScrollNode ?: continue
        raylibScroll.contentHeight = contentHeight
        val padV = raylibScroll.modifier.toLayoutSpec().padding.vertical
        val innerHeight = (raylibScroll.bounds.height - padV).coerceAtLeast(0f)
        raylibScroll.scrollY = raylibScroll.scrollY.coerceIn(0f, max(0f, contentHeight - innerHeight))
    }
    for ((lazyNode, rect) in lazyLists) {
        layoutLazyList(lazyNode, rect, measurer)
    }
}

private fun layoutLazyList(
    node: RaylibLazyListNode,
    bounds: LayoutRect,
    measurer: LayoutMeasurer = raylibMeasurer,
) {
    val pad = node.modifier.toLayoutSpec().padding
    val inner = LayoutRect(
        x = bounds.x + pad.left,
        y = bounds.y + pad.top,
        width = (bounds.width - pad.horizontal).coerceAtLeast(0f),
        height = (bounds.height - pad.vertical).coerceAtLeast(0f),
    )
    val isVertical = node.orientation == Orientation.Vertical
    val innerMain = if (isVertical) inner.height else inner.width
    val innerCross = if (isVertical) inner.width else inner.height
    val gap = (node.arrangement as? Arrangement.SpacedBy)?.space?.value ?: 0f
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
            val measured = layoutEngine.measureOuterSize(slot.root, measurer)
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
        val size = layoutEngine.measureOuterSize(slot.root, measurer)
        val mainOffset = node.viewport.offsetOf(slot.index)
        val mainSize = if (isVertical) size.height else size.width
        val crossChild = if (isVertical) size.width else size.height
        val crossSize = if (alignment == Alignment.Fill) innerCross else crossChild
        val crossOffset = when (alignment) {
            Alignment.Fill, Alignment.Start -> 0f
            Alignment.Center -> (innerCross - crossChild) / 2f
            Alignment.End -> innerCross - crossChild
        }
        val slotRect = if (isVertical) {
            LayoutRect(inner.x + crossOffset, inner.y + mainOffset, crossSize, mainSize)
        } else {
            LayoutRect(inner.x + mainOffset, inner.y + crossOffset, mainSize, crossSize)
        }
        applyLayoutResult(layoutEngine.layoutSubtree(slot.root, slotRect, measurer), measurer)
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

// Drawing

@OptIn(ExperimentalForeignApi::class)
internal fun cColor(color: Color, alphaMultiplier: Float = 1f) = cValue<raylib.Color> {
    val safeAlpha = if (alphaMultiplier.isFinite()) alphaMultiplier else 1f
    r = (color.red * 255f).roundToInt().coerceIn(0, 255).toUByte()
    g = (color.green * 255f).roundToInt().coerceIn(0, 255).toUByte()
    b = (color.blue * 255f).roundToInt().coerceIn(0, 255).toUByte()
    a = (color.alpha * safeAlpha * 255f).roundToInt().coerceIn(0, 255).toUByte()
}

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

internal fun roundnessOf(bounds: Frame, cornerRadius: Dp?): Float {
    val w = if (bounds.width.isFinite() && bounds.width > 0f) bounds.width else 0f
    val h = if (bounds.height.isFinite() && bounds.height > 0f) bounds.height else 0f
    val minDim = minOf(w, h)
    val rawRadius = cornerRadius?.value ?: 0f
    val radius = if (rawRadius.isFinite() && rawRadius > 0f) rawRadius else 0f
    return if (minDim > 0f && radius > 0f) (2f * radius / minDim).coerceIn(0f, 1f) else 0f
}

@OptIn(ExperimentalForeignApi::class)
private fun drawBackground(bounds: Frame, paint: Paint?, cornerRadius: Dp? = null, alpha: Float = 1f) {
    val base = when (paint) {
        is Paint.Solid -> paint.color
        is Paint.Gradient -> flattenGradient(paint)
        is Paint.Glass -> Color(0x38FFFFFFu)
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

internal class RaylibScissorStack {
    private val stack = ArrayDeque<Frame>()

    fun clear() {
        stack.clear()
    }

    fun push(bounds: Frame) {
        val next = stack.lastOrNull()?.let { parent ->
            val x1 = max(parent.x, bounds.x)
            val y1 = max(parent.y, bounds.y)
            val x2 = min(parent.x + parent.width, bounds.x + bounds.width)
            val y2 = min(parent.y + parent.height, bounds.y + bounds.height)
            Frame(x1, y1, max(0f, x2 - x1), max(0f, y2 - y1))
        } ?: bounds
        stack.addLast(next)
        BeginScissorMode(
            next.x.toInt(),
            next.y.toInt(),
            next.width.toInt().coerceAtLeast(0),
            next.height.toInt().coerceAtLeast(0),
        )
    }

    fun pop() {
        stack.removeLastOrNull()
        val parent = stack.lastOrNull()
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
}

@OptIn(ExperimentalForeignApi::class)
private fun drawRaylibImage(node: RaylibImageNode, bounds: Frame, alpha: Float) {
    val tw = node.textureWidth.toFloat()
    val th = node.textureHeight.toFloat()
    if (tw <= 0f || th <= 0f || bounds.width <= 0f || bounds.height <= 0f) return
    var dw = bounds.width
    var dh = bounds.height
    var dx = bounds.x
    var dy = bounds.y
    when (node.contentScale) {
        birch.core.image.ContentScale.Fit -> {
            val s = minOf(dw / tw, dh / th); dw = tw * s; dh = th * s
            dx += (bounds.width - dw) / 2f; dy += (bounds.height - dh) / 2f
        }
        birch.core.image.ContentScale.Crop -> {
            val s = maxOf(dw / tw, dh / th); dw = tw * s; dh = th * s
            dx += (bounds.width - dw) / 2f; dy += (bounds.height - dh) / 2f
        }
        birch.core.image.ContentScale.Inside -> {
            val s = minOf(1f, minOf(dw / tw, dh / th)); dw = tw * s; dh = th * s
            dx += (bounds.width - dw) / 2f; dy += (bounds.height - dh) / 2f
        }
        birch.core.image.ContentScale.None -> { dw = tw; dh = th }
        birch.core.image.ContentScale.FillBounds -> { }
    }
    val src = cValue<raylib.Rectangle> { x = 0f; y = 0f; width = tw; height = th }
    val dest = cValue<raylib.Rectangle> { x = dx; y = dy; width = dw; height = dh }
    val origin = cValue<raylib.Vector2> { x = 0f; y = 0f }
    DrawTexturePro(node.texture, src, dest, origin, 0f, cColor(Color(0xFFFFFFFFu), alpha))
}

private fun drawNode(
    node: BirchNode,
    inheritedForeground: Color? = null,
    inheritedAlpha: Float = 1f,
    deviceTheme: DeviceTheme = DeviceTheme.Light,
    painter: NodePainter? = null,
    yOffset: Float = 0f,
    xOffset: Float = 0f,
    scissors: RaylibScissorStack,
) {
    if (node is BirchOverlayNode) return
    val spec = node.style
    val laid = node as RaylibSceneNode
    val bounds = Frame(laid.bounds.x + xOffset, laid.bounds.y + yOffset, laid.bounds.width, laid.bounds.height)
    val isButton = node is BirchButtonNode
    val effectiveCornerRadius = spec.cornerRadius ?: if (isButton) Dp(8f) else null
    val alpha = inheritedAlpha * (spec.opacity ?: 1f)

    val scale = node.scaleElement()
    if (scale != null) {
        val cx = bounds.x + bounds.width / 2f
        val cy = bounds.y + bounds.height / 2f
        rlPushMatrix()
        rlTranslatef(cx, cy, 0f)
        rlScalef(scale.scaleX, scale.scaleY, 1f)
        rlTranslatef(-cx, -cy, 0f)
    }

    val painted = painter?.draw(node, bounds, spec) == true

    if (!painted) {
        if (isButton) {
            drawBackground(
                bounds,
                spec.background ?: Paint.Solid(RaylibDefaults.buttonBackground(deviceTheme)),
                effectiveCornerRadius,
                alpha,
            )
        } else {
            drawBackground(bounds, spec.background, effectiveCornerRadius, alpha)
        }
    }

    when (node) {
        is BirchButtonNode -> {
            val labelColor = spec.foreground ?: RaylibDefaults.buttonText(deviceTheme)
            node.children.forEach { drawNode(it, labelColor, alpha, deviceTheme, painter, yOffset, xOffset, scissors) }
        }
        is BirchSwitchNode -> {
            if (!painted) {
                drawSwitch(node, bounds, spec, deviceTheme, alpha)
            }
        }
        is BirchCheckboxNode -> {
            if (!painted) {
                drawCheckbox(node, bounds, spec, deviceTheme, alpha)
            }
        }
        is BirchRadioButtonNode -> {
            if (!painted) {
                drawRadioButton(node, bounds, spec, deviceTheme, alpha)
            }
        }
        is birch.core.image.BirchImageNode -> {
            if (!painted) {
                val img = node as? RaylibImageNode
                if (img != null && img.hasTexture) drawRaylibImage(img, bounds, alpha)
            }
        }
        is BirchTextNode -> {
            if (!painted) {
                val color = spec.foreground
                    ?: node.textStyle.color
                    ?: inheritedForeground
                    ?: RaylibDefaults.textColor(deviceTheme)
                val font = BirchFonts.forWeight(node.textStyle.fontWeight) ?: GetFontDefault()
                val fontSizePx = fontSizeOf(node)
                val pad = node.modifier.toLayoutSpec().padding
                val innerW = (bounds.width - pad.horizontal).coerceAtLeast(0f)
                val wrapWidth = if (innerW > 0f) innerW + 0.5f else Float.POSITIVE_INFINITY
                val lineHeight = raylibLineHeight(font, fontSizePx)
                val measureLine: (String) -> Float = { line ->
                    if (line.isEmpty()) 0f
                    else memScoped { MeasureTextEx(font, line, fontSizePx, 1f).useContents { x } }
                }
                val lines = wrapTextLines(node.text, wrapWidth, measureLine)
                val tint = cColor(color, alpha)
                for (idx in lines.indices) {
                    val line = lines[idx]
                    if (line.isEmpty()) continue
                    val lineW = measureLine(line)
                    val alignOffset = when (node.textStyle.textAlign) {
                        TextAlign.Center -> ((innerW - lineW) / 2f).coerceAtLeast(0f)
                        TextAlign.End -> (innerW - lineW).coerceAtLeast(0f)
                        else -> 0f
                    }
                    DrawTextEx(
                        font,
                        line,
                        cValue<raylib.Vector2> {
                            x = bounds.x + pad.left + alignOffset
                            y = bounds.y + pad.top + idx * lineHeight
                        },
                        fontSizePx,
                        1f,
                        tint,
                    )
                }
            }
        }
        is BirchScrollNode -> {
            val scroll = node as RaylibScrollNode
            scissors.push(bounds)
            val childYOffset = yOffset - scroll.scrollY
            node.children.forEach {
                drawNode(it, inheritedForeground, alpha, deviceTheme, painter, childYOffset, xOffset, scissors)
            }
            scissors.pop()
        }
        is RaylibLazyListNode -> {
            scissors.push(bounds)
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
                    drawNode(slot.root, inheritedForeground, alpha, deviceTheme, painter, childYOffset, childXOffset, scissors)
                }
            }
            scissors.pop()
        }
        is RaylibHostNode -> {
            val slot = node.activeSlot()
            if (slot != null) {
                val pad = node.modifier.toLayoutSpec().padding
                val inner = Frame(
                    x = bounds.x + pad.left,
                    y = bounds.y + pad.top,
                    width = (bounds.width - pad.horizontal).coerceAtLeast(0f),
                    height = (bounds.height - pad.vertical).coerceAtLeast(0f),
                )
                scissors.push(inner)
                slot.draw(inner)
                scissors.pop()
            }
        }
        else -> {
            node.children.forEach { drawNode(it, inheritedForeground, alpha, deviceTheme, painter, yOffset, xOffset, scissors) }
        }
    }

    if (!painted) {
        val borderWidth = spec.borderWidth ?: if (isButton) Dp(1f) else null
        val borderColor = spec.borderColor
            ?: if (isButton) RaylibDefaults.buttonBorder(deviceTheme) else null
        borderWidth?.takeIf { it.value > 0f }?.let {
            drawBorder(bounds, it, borderColor ?: Color.Transparent, effectiveCornerRadius, alpha)
        }
    }

    if (scale != null) rlPopMatrix()
}

private fun insetBounds(bounds: Frame, node: BirchNode): Frame {
    val pad = node.modifier.toLayoutSpec().padding
    return Frame(
        x = bounds.x + pad.left,
        y = bounds.y + pad.top,
        width = (bounds.width - pad.horizontal).coerceAtLeast(0f),
        height = (bounds.height - pad.vertical).coerceAtLeast(0f),
    )
}

@OptIn(ExperimentalForeignApi::class)
private fun drawSwitch(
    node: BirchSwitchNode,
    bounds: Frame,
    spec: StyleSpec?,
    deviceTheme: DeviceTheme,
    alpha: Float,
) {
    val inner = insetBounds(bounds, node)
    if (inner.width <= 0f || inner.height <= 0f) return
    val effectiveAlpha = if (node.enabled) alpha else alpha * 0.5f
    val pillH = inner.height
    val pillW = min(inner.width, pillH * 1.85f)
    val pillX = inner.x + (inner.width - pillW) * 0.5f
    val pillY = inner.y + (inner.height - pillH) * 0.5f

    val trackColor = if (node.checked) {
        spec?.foreground ?: RaylibDefaults.controlAccent(deviceTheme)
    } else {
        RaylibDefaults.controlTrackOff(deviceTheme)
    }
    val trackRect = cValue<raylib.Rectangle> {
        x = pillX
        y = pillY
        width = pillW
        height = pillH
    }
    DrawRectangleRounded(trackRect, 1.0f, 16, cColor(trackColor, effectiveAlpha))

    val thumbInset = max(2f, pillH * 0.12f)
    val thumbRadius = max(1f, (pillH - thumbInset * 2f) * 0.5f)
    val thumbCx = if (node.checked) {
        pillX + pillW - thumbInset - thumbRadius
    } else {
        pillX + thumbInset + thumbRadius
    }
    val thumbCy = pillY + pillH * 0.5f
    DrawCircleV(
        cValue<raylib.Vector2> { x = thumbCx; y = thumbCy },
        thumbRadius,
        cColor(RaylibDefaults.controlThumb(deviceTheme), effectiveAlpha),
    )
}

@OptIn(ExperimentalForeignApi::class)
private fun drawCheckbox(
    node: BirchCheckboxNode,
    bounds: Frame,
    spec: StyleSpec?,
    deviceTheme: DeviceTheme,
    alpha: Float,
) {
    val inner = insetBounds(bounds, node)
    val side = min(inner.width, inner.height)
    if (side <= 0f) return
    val effectiveAlpha = if (node.enabled) alpha else alpha * 0.5f
    val boxX = inner.x + (inner.width - side) * 0.5f
    val boxY = inner.y + (inner.height - side) * 0.5f
    val rect = cValue<raylib.Rectangle> {
        x = boxX
        y = boxY
        width = side
        height = side
    }

    if (node.checked) {
        val fillColor = spec?.foreground ?: RaylibDefaults.controlAccent(deviceTheme)
        DrawRectangleRounded(rect, 0.25f, 8, cColor(fillColor, effectiveAlpha))
        val checkColor = cColor(RaylibDefaults.controlCheckmark(deviceTheme), effectiveAlpha)
        val stroke = max(2f, side * 0.12f)
        val p1x = boxX + side * 0.24f
        val p1y = boxY + side * 0.53f
        val p2x = boxX + side * 0.43f
        val p2y = boxY + side * 0.72f
        val p3x = boxX + side * 0.77f
        val p3y = boxY + side * 0.30f
        DrawLineEx(
            cValue<raylib.Vector2> { x = p1x; y = p1y },
            cValue<raylib.Vector2> { x = p2x; y = p2y },
            stroke,
            checkColor,
        )
        DrawCircleV(
            cValue<raylib.Vector2> { x = p2x; y = p2y },
            stroke * 0.5f,
            checkColor,
        )
        DrawLineEx(
            cValue<raylib.Vector2> { x = p2x; y = p2y },
            cValue<raylib.Vector2> { x = p3x; y = p3y },
            stroke,
            checkColor,
        )
    } else {
        val borderColor = spec?.borderColor ?: RaylibDefaults.controlBorder(deviceTheme)
        DrawRectangleRoundedLinesEx(rect, 0.25f, 8, 2f, cColor(borderColor, effectiveAlpha))
    }
}

@OptIn(ExperimentalForeignApi::class)
private fun drawRadioButton(
    node: BirchRadioButtonNode,
    bounds: Frame,
    spec: StyleSpec?,
    deviceTheme: DeviceTheme,
    alpha: Float,
) {
    val inner = insetBounds(bounds, node)
    val diameter = min(inner.width, inner.height)
    if (diameter <= 0f) return
    val effectiveAlpha = if (node.enabled) alpha else alpha * 0.5f
    val cx = inner.x + inner.width * 0.5f
    val cy = inner.y + inner.height * 0.5f
    val outerRadius = diameter * 0.5f
    val stroke = max(2f, diameter * 0.1f)
    val innerRadius = (outerRadius - stroke).coerceAtLeast(0f)
    val accent = spec?.foreground ?: RaylibDefaults.controlAccent(deviceTheme)
    val ringColor = if (node.selected) accent else (spec?.borderColor ?: RaylibDefaults.controlBorder(deviceTheme))
    val center = cValue<raylib.Vector2> { x = cx; y = cy }

    DrawRing(center, innerRadius, outerRadius, 0f, 360f, 24, cColor(ringColor, effectiveAlpha))
    if (node.selected) {
        DrawCircleV(center, outerRadius * 0.5f, cColor(accent, effectiveAlpha))
    }
}

// Input

@OptIn(ExperimentalForeignApi::class)
private fun handleInputForRoot(root: BirchNode, viewport: Frame?): Boolean {
    if (IsKeyPressed(KEY_ESCAPE.toInt()) && dispatchEscape(root)) {
        return true
    }

    val (mx, my) = GetMousePosition().useContents { x to y }
    val insideViewport = viewport == null || viewport.contains(mx, my)
    if (!insideViewport) return false

    var consumed = false
    val (wx, wy) = GetMouseWheelMoveV().useContents { x to y }
    if (wx != 0f || wy != 0f) {
        if (!dispatchScroll(root, mx, my, wx, wy) && collectOverlays(root).none { isModalOverlay(it) }) {
            firstScrollable(root)?.let { applyWheel(it, wx, wy) }
        }
        consumed = true
    }

    val leftClicked = IsMouseButtonPressed(MOUSE_BUTTON_LEFT.toInt())
    val leftHeld = IsMouseButtonDown(MOUSE_BUTTON_LEFT.toInt())
    if (leftClicked) {
        dispatchClick(root, mx, my)
        consumed = true
    } else if (leftHeld) {
        if (dispatchSlotPointerDrag(root, mx, my)) {
            consumed = true
        }
    }
    return consumed
}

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

private fun applyWheel(node: BirchNode, wx: Float, wy: Float) {
    when (node) {
        is RaylibScrollNode -> {
            val delta = if (wy != 0f) wy else wx
            val viewport = (node.bounds.height - node.modifier.toLayoutSpec().padding.vertical).coerceAtLeast(0f)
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

private fun RaylibHostNode.innerBounds(): Frame {
    val pad = modifier.toLayoutSpec().padding
    return Frame(
        x = bounds.x + pad.left,
        y = bounds.y + pad.top,
        width = (bounds.width - pad.horizontal).coerceAtLeast(0f),
        height = (bounds.height - pad.vertical).coerceAtLeast(0f),
    )
}

internal fun dispatchScroll(
    node: BirchNode,
    x: Float,
    y: Float,
    wx: Float,
    wy: Float,
): Boolean {
    if ((node as? RaylibSceneNode)?.isDisposed == true) return false
    if (node is BirchRootNode) {
        val overlays = collectOverlays(node)
        for (overlay in overlays.asReversed()) {
            val bounds = (overlay as? RaylibSceneNode)?.bounds ?: continue
            if (bounds.contains(x, y)) {
                dispatchScrollIntoChildren(overlay, x, y, wx, wy)
                return true
            }
            if (isModalOverlay(overlay)) return true
        }
    }
    return dispatchScrollIntoChildren(node, x, y, wx, wy)
}

private fun dispatchScrollIntoChildren(
    node: BirchNode,
    x: Float,
    y: Float,
    wx: Float,
    wy: Float,
): Boolean {
    if ((node as? RaylibSceneNode)?.isDisposed == true) return false
    val (lx, ly) = unscrollPoint(node, x, y)
    if (node is RaylibLazyListNode) {
        for (slot in node.activeSlotsInOrder().asReversed()) {
            val child = slot.root
            val laid = (child as? RaylibSceneNode)?.bounds ?: continue
            val hit = untransform(child, laid, lx, ly)
            if (hit.visual.contains(lx, ly) && dispatchScrollIntoChildren(child, hit.px, hit.py, wx, wy)) return true
        }
    }
    for (child in node.children.asReversed()) {
        if (child is BirchOverlayNode) continue
        val laid = (child as? RaylibSceneNode)?.bounds ?: continue
        val hit = untransform(child, laid, lx, ly)
        if (hit.visual.contains(lx, ly) && dispatchScrollIntoChildren(child, hit.px, hit.py, wx, wy)) return true
    }
    if (node is RaylibHostNode) {
        val inner = node.innerBounds()
        if (inner.contains(lx, ly) && node.activeSlot()?.handleInput(inner, lx, ly, false, wx, wy) == true) {
            return true
        }
    }
    if (node is RaylibScrollNode || node is RaylibLazyListNode) {
        applyWheel(node, wx, wy)
        return true
    }
    return false
}

private data class HitTransform(val visual: Frame, val px: Float, val py: Float)

private fun untransform(child: BirchNode, laid: Frame, lx: Float, ly: Float): HitTransform {
    val scale = child.scaleElement() ?: return HitTransform(laid, lx, ly)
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

internal fun dispatchClick(node: BirchNode, x: Float, y: Float): Boolean {
    if ((node as? RaylibSceneNode)?.isDisposed == true) return false
    if (node is BirchRootNode) {
        val overlays = collectOverlays(node)
        for (overlay in overlays.asReversed()) {
            val bounds = (overlay as? RaylibSceneNode)?.bounds ?: continue
            if (bounds.contains(x, y)) {
                dispatchClickIntoChildren(overlay, x, y)
                return true
            }
            if (overlay.dismissOnOutsideClick) {
                overlay.onDismissRequest?.invoke(OverlayDismissReason.OutsideClick)
                return true
            }
            if (isModalOverlay(overlay)) {
                return true
            }
        }
    }
    return dispatchClickIntoChildren(node, x, y)
}

private fun dispatchClickIntoChildren(node: BirchNode, x: Float, y: Float): Boolean {
    if ((node as? RaylibSceneNode)?.isDisposed == true) return false
    val (lx, ly) = unscrollPoint(node, x, y)
    if (node is RaylibLazyListNode) {
        for (slot in node.activeSlotsInOrder().asReversed()) {
            val child = slot.root
            val laid = (child as? RaylibSceneNode)?.bounds ?: continue
            val hit = untransform(child, laid, lx, ly)
            if (hit.visual.contains(lx, ly) && dispatchClickIntoChildren(child, hit.px, hit.py)) return true
        }
    }
    for (child in node.children.asReversed()) {
        if (child is BirchOverlayNode) continue
        val laid = (child as? RaylibSceneNode)?.bounds ?: continue
        val hit = untransform(child, laid, lx, ly)
        if (hit.visual.contains(lx, ly) && dispatchClickIntoChildren(child, hit.px, hit.py)) return true
    }
    if (node is RaylibHostNode) {
        val inner = node.innerBounds()
        if (inner.contains(lx, ly) && node.activeSlot()?.handleInput(inner, lx, ly, true, 0f, 0f) == true) {
            return true
        }
    }
    if (node is BirchButtonNode && node.enabled) {
        if ((node as RaylibSceneNode).bounds.contains(lx, ly)) {
            node.onClick()
            return true
        }
    }
    if (node is BirchSwitchNode && node.enabled && node.onCheckedChange != null) {
        if ((node as RaylibSceneNode).bounds.contains(lx, ly)) {
            node.onCheckedChange?.invoke(!node.checked)
            return true
        }
    }
    if (node is BirchCheckboxNode && node.enabled && node.onCheckedChange != null) {
        if ((node as RaylibSceneNode).bounds.contains(lx, ly)) {
            node.onCheckedChange?.invoke(!node.checked)
            return true
        }
    }
    if (node is BirchRadioButtonNode && node.enabled && node.onClick != null) {
        if ((node as RaylibSceneNode).bounds.contains(lx, ly)) {
            node.onClick?.invoke()
            return true
        }
    }
    return false
}

internal fun dispatchEscape(root: BirchNode): Boolean {
    if ((root as? RaylibSceneNode)?.isDisposed == true) return false
    val top = collectOverlays(root).lastOrNull() ?: return false
    if (top.dismissOnEscape) {
        top.onDismissRequest?.invoke(OverlayDismissReason.EscapeOrBack)
        return true
    }
    return isModalOverlay(top)
}

private fun dispatchSlotPointerDrag(node: BirchNode, x: Float, y: Float): Boolean {
    if ((node as? RaylibSceneNode)?.isDisposed == true) return false
    val (lx, ly) = unscrollPoint(node, x, y)
    if (node is RaylibLazyListNode) {
        for (slot in node.activeSlotsInOrder().asReversed()) {
            val child = slot.root
            val laid = (child as? RaylibSceneNode)?.bounds ?: continue
            val hit = untransform(child, laid, lx, ly)
            if (hit.visual.contains(lx, ly) && dispatchSlotPointerDrag(child, hit.px, hit.py)) return true
        }
    }
    for (child in node.children.asReversed()) {
        if (child is BirchOverlayNode) continue
        val laid = (child as? RaylibSceneNode)?.bounds ?: continue
        val hit = untransform(child, laid, lx, ly)
        if (hit.visual.contains(lx, ly) && dispatchSlotPointerDrag(child, hit.px, hit.py)) return true
    }
    if (node is RaylibHostNode) {
        val inner = node.innerBounds()
        if (inner.contains(lx, ly) && node.activeSlot()?.handleInput(inner, lx, ly, false, 0f, 0f) == true) {
            return true
        }
    }
    return false
}

// ---------------------------------------------------------------------------
// Top-layer overlays (dialogs, bottom sheets, popups)
// ---------------------------------------------------------------------------

private fun isModalOverlay(overlay: BirchOverlayNode): Boolean = when (overlay) {
    is BirchDialogNode -> overlay.modal
    is BirchBottomSheetNode -> true
    is BirchPopupNode -> overlay.focusable
    else -> true
}

private fun collectOverlays(node: BirchNode, out: MutableList<BirchOverlayNode> = mutableListOf()): List<BirchOverlayNode> {
    if ((node as? RaylibSceneNode)?.isDisposed == true) return out
    if (node is BirchOverlayNode && (node.presented || node.animationProgress > 0f)) {
        out += node
    }
    if (node is BirchLazyListNode) {
        for (slot in node.activeSlotsInOrder()) {
            collectOverlays(slot.root, out)
        }
    }
    node.children.forEach { collectOverlays(it, out) }
    return out
}

internal fun layoutOverlays(
    root: BirchNode,
    viewport: Frame,
    measurer: LayoutMeasurer = raylibMeasurer,
) {
    for (overlay in collectOverlays(root)) {
        val surface = overlaySurfaceRect(overlay, viewport, measurer)
        (overlay as? RaylibSceneNode)?.bounds = Frame(surface.x, surface.y, surface.width, surface.height)
        applyLayoutResult(layoutEngine.layoutOverlayContent(overlay, surface, measurer), measurer)
    }
}

@OptIn(ExperimentalForeignApi::class)
private fun drawOverlays(
    root: BirchNode,
    viewport: Frame,
    deviceTheme: DeviceTheme,
    painter: NodePainter?,
    scissors: RaylibScissorStack,
) {
    for (overlay in collectOverlays(root)) {
        val visual = overlay.animation.resolveVisualTransform(
            progress = overlay.animationProgress,
            defaultSlideYFraction = if (overlay is BirchBottomSheetNode) 1f else 0f,
            defaultInitialScale = if (overlay is BirchDialogNode) 0.92f else 1f,
        )
        if (visual.alpha <= 0f && !overlay.presented) continue
        val modal = isModalOverlay(overlay)
        val explicitScrim = overlay.scrimColor
        if (modal || explicitScrim != null) {
            val scrimBase = explicitScrim ?: OverlayDefaults.scrimColor(deviceTheme)
            DrawRectangleRec(
                cValue<raylib.Rectangle> {
                    x = viewport.x
                    y = viewport.y
                    width = viewport.width
                    height = viewport.height
                },
                cColor(scrimBase, visual.alpha.coerceIn(0f, 1f)),
            )
        }

        val laidBounds = (overlay as? RaylibSceneNode)?.bounds
        val surface = if (laidBounds != null && (laidBounds.width > 0f || laidBounds.height > 0f)) {
            laidBounds
        } else {
            val r = overlaySurfaceRect(overlay, viewport, raylibMeasurer)
            Frame(r.x, r.y, r.width, r.height)
        }

        val spec = overlay.style
        val alpha = visual.alpha * (spec.opacity ?: 1f)
        val slideY = visual.slideYFraction * surface.height
        val cx = surface.x + surface.width / 2f
        val cy = surface.y + slideY + surface.height / 2f
        val needsMatrix = slideY != 0f || visual.scale != 1f
        val visW = (surface.width * visual.scale).coerceAtLeast(0f)
        val visH = (surface.height * visual.scale).coerceAtLeast(0f)
        val visualScissor = Frame(cx - visW / 2f, cy - visH / 2f, visW, visH)
        scissors.push(visualScissor)
        if (needsMatrix) {
            rlPushMatrix()
            rlTranslatef(cx, cy, 0f)
            rlScalef(visual.scale, visual.scale, 1f)
            rlTranslatef(-surface.x - surface.width / 2f, -surface.y - surface.height / 2f, 0f)
        }
        drawBackground(
            surface,
            spec.background,
            spec.cornerRadius,
            alpha,
        )
        if (overlay is BirchBottomSheetNode && overlay.showNativeDragHandle && surface.width >= 48f && surface.height >= 20f) {
            val pillW = 36f
            val pillH = 4f
            val pillRect = Frame(
                x = surface.x + (surface.width - pillW) / 2f,
                y = surface.y + 8f,
                width = pillW,
                height = pillH,
            )
            drawBackground(pillRect, Paint.Solid(Color(0x558892A4u)), Dp(2f), alpha)
        }
        overlay.children.forEach {
            drawNode(it, spec.foreground, alpha, deviceTheme, painter, yOffset = 0f, xOffset = 0f, scissors = scissors)
        }
        spec.borderWidth?.takeIf { it.value > 0f }?.let { bw ->
            drawBorder(surface, bw, spec.borderColor ?: Color.Transparent, spec.cornerRadius, alpha)
        }
        if (needsMatrix) {
            rlPopMatrix()
        }
        scissors.pop()
    }
}

private fun overlaySurfaceRect(
    overlay: BirchOverlayNode,
    viewport: Frame,
    measurer: LayoutMeasurer = raylibMeasurer,
): LayoutRect {
    val maxWidth = if (overlay is BirchDialogNode) viewport.width * 0.9f else viewport.width
    val maxHeight = if (overlay is BirchDialogNode) viewport.height * 0.9f else viewport.height
    val measured = layoutEngine.measureOverlayContent(overlay, measurer, maxWidth, maxHeight)
    val w = measured.width.coerceIn(0f, viewport.width)
    val h = measured.height.coerceIn(0f, viewport.height)
    return when (overlay) {
        is BirchBottomSheetNode -> {
            // TODO: Raylib currently renders bottom sheets as a top-layer sheet/popup
            // surface without interactive swipe-to-dismiss or draggable detent gestures yet.
            val sheetH = when (overlay.detent) {
                BottomSheetDetent.Expanded -> viewport.height * 0.9f
                BottomSheetDetent.Half -> viewport.height * 0.5f
                BottomSheetDetent.FitContent -> h
            }.coerceAtMost(viewport.height)
            LayoutRect(viewport.x, viewport.y + viewport.height - sheetH, viewport.width, sheetH)
        }
        is BirchPopupNode -> {
            val align = overlay.alignment
            val ox = if (overlay.offsetX.isSpecified && overlay.offsetX.value.isFinite()) overlay.offsetX.value else 0f
            val oy = if (overlay.offsetY.isSpecified && overlay.offsetY.value.isFinite()) overlay.offsetY.value else 0f
            val baseX = when (align.horizontalRank) {
                0 -> viewport.x
                1 -> viewport.x + (viewport.width - w) / 2f
                else -> viewport.x + viewport.width - w
            }
            val baseY = when (align.verticalRank) {
                0 -> viewport.y
                1 -> viewport.y + (viewport.height - h) / 2f
                else -> viewport.y + viewport.height - h
            }
            LayoutRect(baseX + ox, baseY + oy, w, h)
        }
        is BirchDialogNode -> {
            val dw = minOf(w, viewport.width * 0.9f).coerceAtLeast(0f)
            val dh = minOf(h, viewport.height * 0.9f).coerceAtLeast(0f)
            val dx = when (overlay.alignment.horizontalRank) {
                0 -> viewport.x
                1 -> viewport.x + (viewport.width - dw) / 2f
                else -> viewport.x + viewport.width - dw
            }
            val dy = when (overlay.alignment.verticalRank) {
                0 -> viewport.y
                1 -> viewport.y + (viewport.height - dh) / 2f
                else -> viewport.y + viewport.height - dh
            }
            LayoutRect(dx, dy, dw, dh)
        }
        else -> LayoutRect(viewport.x, viewport.y, w, h)
    }
}
