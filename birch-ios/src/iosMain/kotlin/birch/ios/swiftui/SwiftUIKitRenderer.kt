package birch.ios.swiftui

import birch.core.BirchBoxNode
import birch.core.BirchButtonNode
import birch.core.BirchColumnNode
import birch.core.BirchNode
import birch.core.BirchRootNode
import birch.core.BirchRowNode
import birch.core.BirchScrollNode
import birch.core.BirchSpacerNode
import birch.core.BirchTextNode
import birch.core.WidgetFactory
import birch.core.growWeight
import birch.core.style.Paint
import birch.core.ui.Arrangement
import birch.core.ui.Alignment
import birch.core.ui.Color
import birch.core.ui.FontWeight
import birch.core.ui.PaddingElement
import birch.core.ui.TextAlign
import birch.core.ui.TextStyle
import birch.core.ui.elements

// ---------------------------------------------------------------------------
// Color / paint snapshots
// ---------------------------------------------------------------------------

private fun Color.argbSnapshot(): Long = argb.toInt().toLong() and 0xFFFF_FFFFL

private fun Paint?.backgroundSnapshot(): Long = when (this) {
    is Paint.Solid -> color.argbSnapshot()
    is Paint.Gradient -> flattenGradientSnapshot(this)
    is Paint.Glass -> 0x59FFFFFFL // ~35% white scrim, matching the other renderers' v1 glass
    null -> -1L
}

private fun flattenGradientSnapshot(paint: Paint.Gradient): Long {
    val first = paint.colors.first()
    val last = paint.colors.last()
    return Color(
        alpha = (first.alpha + last.alpha) / 2f,
        red = (first.red + last.red) / 2f,
        green = (first.green + last.green) / 2f,
        blue = (first.blue + last.blue) / 2f,
    ).argbSnapshot()
}

// ---------------------------------------------------------------------------
// Shared snapshot fills
// ---------------------------------------------------------------------------

internal fun BirchNode.fillStyleInto(target: SwiftUINode) {
    target.backgroundArgb = style.background.backgroundSnapshot()
    target.foregroundArgb = style.foreground?.argbSnapshot() ?: -1L
    target.borderColorArgb = style.borderColor?.argbSnapshot() ?: -1L
    target.cornerRadius = (style.cornerRadius?.value ?: 0f).toDouble()
    target.borderWidth = (style.borderWidth?.value ?: 0f).toDouble()
    target.opacity = (style.opacity ?: 1f).toDouble()
}

internal fun BirchNode.fillPaddingInto(target: SwiftUINode) {
    val pad = modifier.elements().filterIsInstance<PaddingElement>().firstOrNull()?.padding
    target.padding = if (pad != null) {
        (pad.left.value + pad.right.value + pad.top.value + pad.bottom.value) / 4.0
    } else {
        0.0
    }
}

internal fun BirchNode.fillGrowInto(target: SwiftUINode) {
    target.grow = growWeight().toDouble()
}

internal fun BirchTextNode.textStyleInto(target: SwiftUINode) {
    target.fontSize = (if (textStyle.fontSize.isSpecified) textStyle.fontSize.value else 17f).toDouble()
    target.fontWeight = (textStyle.fontWeight ?: FontWeight.Normal).ordinal
    target.textAlign = (textStyle.textAlign ?: TextAlign.Start).ordinal
}

internal fun stackValuesOf(arrangement: Arrangement, alignment: Alignment): Triple<Int, Double, Int> {
    val kind = when (arrangement) {
        is Arrangement.SpacedBy -> SwiftUINode.ARRANGEMENT_SPACED_BY
        is Arrangement.Start -> SwiftUINode.ARRANGEMENT_START
        is Arrangement.End -> SwiftUINode.ARRANGEMENT_END
        is Arrangement.Center -> SwiftUINode.ARRANGEMENT_CENTER
        is Arrangement.SpaceBetween -> SwiftUINode.ARRANGEMENT_SPACE_BETWEEN
        is Arrangement.SpaceAround -> SwiftUINode.ARRANGEMENT_SPACE_AROUND
        is Arrangement.SpaceEvenly -> SwiftUINode.ARRANGEMENT_SPACE_EVENLY
    }
    val gap = (arrangement as? Arrangement.SpacedBy)?.space?.value ?: 0f
    val cross = (arrangement as? Arrangement.SpacedBy)?.alignment ?: alignment
    val crossInt = when (cross) {
        Alignment.Fill -> SwiftUINode.CROSS_FILL
        Alignment.Start -> SwiftUINode.CROSS_START
        Alignment.Center -> SwiftUINode.CROSS_CENTER
        Alignment.End -> SwiftUINode.CROSS_END
    }
    return Triple(kind, gap.toDouble(), crossInt)
}

// ---------------------------------------------------------------------------
// Peers
// ---------------------------------------------------------------------------

/** Marker for peers whose snapshot the applier bridges into SwiftUI models. */
internal interface SwiftUIPeerOwner {
    val swift: SwiftUINode
}

private fun BirchNode.swiftChild(child: BirchNode): SwiftUINode? =
    (child as? SwiftUIPeerOwner)?.swift

/**
 * Root: a full-frame vertical stack. [onInserted] never fires for the root —
 * the factory reports its creation explicitly.
 */
internal class SwiftUIRootPeer(private val bridge: SwiftUIBridge) : BirchRootNode(), SwiftUIPeerOwner {
    override val swift = SwiftUINode(SwiftUINode.KIND_ROOT)

    override fun onUpdated() {
        fillStyleInto(swift)
        fillPaddingInto(swift)
        bridge.didUpdate(swift)
    }

    override fun onChildInserted(index: Int, child: BirchNode) {
        swiftChild(child)?.let { bridge.didAttach(swift, it, index) }
    }

    override fun onChildrenRemoved(index: Int, count: Int) =
        bridge.didRemoveChildren(swift, index, count)

    override fun onChildrenMoved(from: Int, to: Int, count: Int) =
        bridge.didMoveChildren(swift, from, to, count)
}

internal class SwiftUIColumnPeer(private val bridge: SwiftUIBridge) : BirchColumnNode(), SwiftUIPeerOwner {
    override val swift = SwiftUINode(SwiftUINode.KIND_COLUMN)

    private fun fill() {
        val (kind, gap, cross) = stackValuesOf(arrangement, alignment)
        swift.arrangement = kind
        swift.gap = gap
        swift.crossAlignment = cross
        fillStyleInto(swift)
        fillPaddingInto(swift)
        fillGrowInto(swift)
    }

    override fun onInserted() { fill(); bridge.didCreate(swift) }
    override fun onUpdated() { fill(); bridge.didUpdate(swift) }
    override fun onChildInserted(index: Int, child: BirchNode) {
        swiftChild(child)?.let { bridge.didAttach(swift, it, index) }
    }
    override fun onChildrenRemoved(index: Int, count: Int) =
        bridge.didRemoveChildren(swift, index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) =
        bridge.didMoveChildren(swift, from, to, count)
}

internal class SwiftUIRowPeer(private val bridge: SwiftUIBridge) : BirchRowNode(), SwiftUIPeerOwner {
    override val swift = SwiftUINode(SwiftUINode.KIND_ROW)

    private fun fill() {
        val (kind, gap, cross) = stackValuesOf(arrangement, alignment)
        swift.arrangement = kind
        swift.gap = gap
        swift.crossAlignment = cross
        fillStyleInto(swift)
        fillPaddingInto(swift)
        fillGrowInto(swift)
    }

    override fun onInserted() { fill(); bridge.didCreate(swift) }
    override fun onUpdated() { fill(); bridge.didUpdate(swift) }
    override fun onChildInserted(index: Int, child: BirchNode) {
        swiftChild(child)?.let { bridge.didAttach(swift, it, index) }
    }
    override fun onChildrenRemoved(index: Int, count: Int) =
        bridge.didRemoveChildren(swift, index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) =
        bridge.didMoveChildren(swift, from, to, count)
}

internal class SwiftUIScrollPeer(private val bridge: SwiftUIBridge) : BirchScrollNode(), SwiftUIPeerOwner {
    override val swift = SwiftUINode(SwiftUINode.KIND_SCROLL)

    private fun fill() {
        val (kind, gap, cross) = stackValuesOf(arrangement, alignment)
        swift.arrangement = kind
        swift.gap = gap
        swift.crossAlignment = cross
        fillStyleInto(swift)
        fillPaddingInto(swift)
        fillGrowInto(swift)
    }

    override fun onInserted() { fill(); bridge.didCreate(swift) }
    override fun onUpdated() { fill(); bridge.didUpdate(swift) }
    override fun onChildInserted(index: Int, child: BirchNode) {
        swiftChild(child)?.let { bridge.didAttach(swift, it, index) }
    }
    override fun onChildrenRemoved(index: Int, count: Int) =
        bridge.didRemoveChildren(swift, index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) =
        bridge.didMoveChildren(swift, from, to, count)
}

internal class SwiftUIBoxPeer(private val bridge: SwiftUIBridge) : BirchBoxNode(), SwiftUIPeerOwner {
    override val swift = SwiftUINode(SwiftUINode.KIND_BOX)

    private fun fill() {
        swift.boxAnchor = alignment.ordinal
        fillStyleInto(swift)
        fillPaddingInto(swift)
        fillGrowInto(swift)
    }

    override fun onInserted() { fill(); bridge.didCreate(swift) }
    override fun onUpdated() { fill(); bridge.didUpdate(swift) }
    override fun onChildInserted(index: Int, child: BirchNode) {
        swiftChild(child)?.let { bridge.didAttach(swift, it, index) }
    }
    override fun onChildrenRemoved(index: Int, count: Int) =
        bridge.didRemoveChildren(swift, index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) =
        bridge.didMoveChildren(swift, from, to, count)
}

internal class SwiftUITextPeer(private val bridge: SwiftUIBridge) : BirchTextNode(), SwiftUIPeerOwner {
    override val swift = SwiftUINode(SwiftUINode.KIND_TEXT)

    private fun fill() {
        swift.text = text
        fillStyleInto(swift)
        // Foreground precedence: style.foreground > textStyle.color.
        if (style.foreground == null) {
            swift.foregroundArgb = textStyle.color?.argbSnapshot() ?: -1L
        }
        textStyleInto(swift)
        fillPaddingInto(swift)
        fillGrowInto(swift)
    }

    override fun onInserted() { fill(); bridge.didCreate(swift) }
    override fun onUpdated() { fill(); bridge.didUpdate(swift) }
}

internal class SwiftUIButtonPeer(private val bridge: SwiftUIBridge) : BirchButtonNode(), SwiftUIPeerOwner {
    override val swift = SwiftUINode(SwiftUINode.KIND_BUTTON)

    private fun fill() {
        swift.enabled = enabled
        // SwiftUI Button action calls back into Kotlin through the snapshot.
        swift.clickHandler = { if (enabled) onClick() }
        fillStyleInto(swift)
        fillPaddingInto(swift)
        fillGrowInto(swift)
    }

    override fun onInserted() { fill(); bridge.didCreate(swift) }
    override fun onUpdated() { fill(); bridge.didUpdate(swift) }
    override fun onChildInserted(index: Int, child: BirchNode) {
        swiftChild(child)?.let { bridge.didAttach(swift, it, index) }
    }
    override fun onChildrenRemoved(index: Int, count: Int) =
        bridge.didRemoveChildren(swift, index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) =
        bridge.didMoveChildren(swift, from, to, count)
}

internal class SwiftUISpacerPeer(private val bridge: SwiftUIBridge) : BirchSpacerNode(), SwiftUIPeerOwner {
    override val swift = SwiftUINode(SwiftUINode.KIND_SPACER)

    private fun fill() {
        fillStyleInto(swift)
        fillPaddingInto(swift)
        fillGrowInto(swift)
    }

    override fun onInserted() { fill(); bridge.didCreate(swift) }
    override fun onUpdated() { fill(); bridge.didUpdate(swift) }
}

// ---------------------------------------------------------------------------
// Factory
// ---------------------------------------------------------------------------

/**
 * Widget factory backing Birch with **SwiftUI** on Apple platforms. The Swift
 * renderer (`birch-swiftui/Sources/BirchSwiftUI.swift`) implements
 * [SwiftUIBridge] and mirrors the node snapshots into observable models.
 */
internal class SwiftUIKitWidgetFactory(private val bridge: SwiftUIBridge) : WidgetFactory {

    val rootNode = SwiftUIRootPeer(bridge)

    init {
        // The root is never inserted, so report it eagerly: its model must
        // exist before the Swift side builds the hosting view.
        bridge.didCreate(rootNode.swift)
    }

    override fun root(): BirchRootNode = rootNode
    override fun box(): BirchBoxNode = SwiftUIBoxPeer(bridge)
    override fun column(): BirchColumnNode = SwiftUIColumnPeer(bridge)
    override fun row(): BirchRowNode = SwiftUIRowPeer(bridge)
    override fun scrollColumn(): BirchScrollNode = SwiftUIScrollPeer(bridge)
    override fun text(): BirchTextNode = SwiftUITextPeer(bridge)
    override fun button(): BirchButtonNode = SwiftUIButtonPeer(bridge)
    override fun spacer(): BirchSpacerNode = SwiftUISpacerPeer(bridge)
}
