package birch.ios.swiftui

import birch.core.BirchBoxNode
import birch.core.BirchButtonNode
import birch.core.BirchCheckboxNode
import birch.core.BirchColumnNode
import birch.core.BirchFlowColumnNode
import birch.core.BirchFlowRowNode
import birch.core.BirchHostNode
import birch.core.BirchNode
import birch.core.BirchRadioButtonNode
import birch.core.BirchRootNode
import birch.core.BirchRowNode
import birch.core.BirchScrollNode
import birch.core.BirchSpacerNode
import birch.core.BirchSwitchNode
import birch.core.BirchTextNode
import birch.core.WidgetFactory
import birch.core.growWeight
import birch.core.lazy.BirchLazyListNode
import birch.core.lazy.BirchLazySlotNode
import birch.core.lazy.LazyItemSlot
import birch.core.lazy.LazyListState
import birch.core.lazy.LazyScrollDriver
import birch.core.style.Paint
import birch.core.ui.Arrangement
import birch.core.ui.Alignment
import birch.core.ui.Color
import birch.core.ui.FontWeight
import birch.core.ui.Orientation
import birch.core.ui.PaddingElement
import birch.core.ui.TextAlign
import birch.core.ui.TextStyle
import birch.core.ui.elements
import birch.interop.BirchNativeSlotSpec
import birch.ios.BirchHostContainerView
import birch.ios.IosLifecycleState
import birch.ios.UIKitHostDelegate
import birch.ios.UIKitHostSpec
import kotlin.reflect.KClass

// Color / paint snapshots

private fun Color.argbSnapshot(): Long = argb.toInt().toLong() and 0xFFFF_FFFFL

private fun Paint?.backgroundSnapshot(): Long = when (this) {
    is Paint.Solid -> color.argbSnapshot()
    is Paint.Gradient -> flattenGradientSnapshot(this)
    is Paint.Glass -> 0x59FFFFFFL // ~35% white scrim, matching the other renderers' v1 glass
    null -> -1L
}

private fun flattenGradientSnapshot(paint: Paint.Gradient): Long {
    if (paint.colors.isEmpty()) return -1L
    if (paint.colors.size == 1) return paint.colors[0].argbSnapshot()
    val first = paint.colors.first()
    val last = paint.colors.last()
    return Color(
        alpha = (first.alpha + last.alpha) / 2f,
        red = (first.red + last.red) / 2f,
        green = (first.green + last.green) / 2f,
        blue = (first.blue + last.blue) / 2f,
    ).argbSnapshot()
}

// Shared snapshot fills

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

// Peers

/** Marker for peers whose snapshot the applier bridges into SwiftUI models. */
internal interface SwiftUIPeerOwner {
    val swift: SwiftUINode
    val isDisposed: Boolean
    fun disposePeer()
}

private fun BirchNode.swiftChild(child: BirchNode): SwiftUINode? =
    (child as? SwiftUIPeerOwner)?.swift

/**
 * Root: a full-frame vertical stack. [onInserted] never fires for the root —
 * the factory reports its creation explicitly.
 */
internal class SwiftUIRootPeer(private val bridge: SwiftUIBridge) : BirchRootNode(), SwiftUIPeerOwner {
    private val lifecycle = IosLifecycleState()
    override val swift = SwiftUINode(SwiftUINode.KIND_ROOT)
    override val isDisposed: Boolean get() = lifecycle.isDisposed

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

    override fun disposePeer() = lifecycle.dispose()
    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}

internal class SwiftUIColumnPeer(private val bridge: SwiftUIBridge) : BirchColumnNode(), SwiftUIPeerOwner {
    private val lifecycle = IosLifecycleState()
    override val swift = SwiftUINode(SwiftUINode.KIND_COLUMN)
    override val isDisposed: Boolean get() = lifecycle.isDisposed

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
    override fun disposePeer() = lifecycle.dispose()
    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}

internal class SwiftUIRowPeer(private val bridge: SwiftUIBridge) : BirchRowNode(), SwiftUIPeerOwner {
    private val lifecycle = IosLifecycleState()
    override val swift = SwiftUINode(SwiftUINode.KIND_ROW)
    override val isDisposed: Boolean get() = lifecycle.isDisposed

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
    override fun disposePeer() = lifecycle.dispose()
    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}

internal class SwiftUIFlowRowPeer(private val bridge: SwiftUIBridge) : BirchFlowRowNode(), SwiftUIPeerOwner {
    private val lifecycle = IosLifecycleState()
    override val swift = SwiftUINode(SwiftUINode.KIND_ROW)
    override val isDisposed: Boolean get() = lifecycle.isDisposed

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
    override fun disposePeer() = lifecycle.dispose()
    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}

internal class SwiftUIFlowColumnPeer(private val bridge: SwiftUIBridge) : BirchFlowColumnNode(), SwiftUIPeerOwner {
    private val lifecycle = IosLifecycleState()
    override val swift = SwiftUINode(SwiftUINode.KIND_COLUMN)
    override val isDisposed: Boolean get() = lifecycle.isDisposed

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
    override fun disposePeer() = lifecycle.dispose()
    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}

internal class SwiftUIScrollPeer(private val bridge: SwiftUIBridge) : BirchScrollNode(), SwiftUIPeerOwner {
    private val lifecycle = IosLifecycleState()
    override val swift = SwiftUINode(SwiftUINode.KIND_SCROLL)
    override val isDisposed: Boolean get() = lifecycle.isDisposed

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
    override fun disposePeer() = lifecycle.dispose()
    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}

internal class SwiftUIBoxPeer(private val bridge: SwiftUIBridge) : BirchBoxNode(), SwiftUIPeerOwner {
    private val lifecycle = IosLifecycleState()
    override val swift = SwiftUINode(SwiftUINode.KIND_BOX)
    override val isDisposed: Boolean get() = lifecycle.isDisposed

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
    override fun disposePeer() = lifecycle.dispose()
    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}

internal class SwiftUITextPeer(private val bridge: SwiftUIBridge) : BirchTextNode(), SwiftUIPeerOwner {
    private val lifecycle = IosLifecycleState()
    override val swift = SwiftUINode(SwiftUINode.KIND_TEXT)
    override val isDisposed: Boolean get() = lifecycle.isDisposed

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
    override fun disposePeer() = lifecycle.dispose()
    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}

internal class SwiftUIButtonPeer(private val bridge: SwiftUIBridge) : BirchButtonNode(), SwiftUIPeerOwner {
    private val lifecycle = IosLifecycleState()
    override val swift = SwiftUINode(SwiftUINode.KIND_BUTTON)
    override val isDisposed: Boolean get() = lifecycle.isDisposed

    private fun fill() {
        swift.enabled = enabled
        // SwiftUI Button action calls back into Kotlin through the snapshot.
        swift.clickHandler = { if (!lifecycle.isDisposed && enabled) onClick() }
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

    override fun disposePeer() = lifecycle.dispose {
        swift.clickHandler = null
        onClick = {}
    }

    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}


@OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)
internal class SwiftUIImagePeer(private val bridge: SwiftUIBridge) : birch.core.image.BirchImageNode(), SwiftUIPeerOwner {
    private val lifecycle = IosLifecycleState()
    override val swift = SwiftUINode(SwiftUINode.KIND_IMAGE)
    override val isDisposed: Boolean get() = lifecycle.isDisposed
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main)
    private var generation = 0

    private fun fill() {
        fillStyleInto(swift)
        fillPaddingInto(swift)
        fillGrowInto(swift)
        swift.contentScaleIndex = contentScale.ordinal
        swift.imageDescription = contentDescription
        swift.imagePath = ""
        swift.imageDataBase64 = ""
        swift.imageURL = ""
        val myGen = ++generation
        when (val src = source) {
            is birch.core.image.ImageSource.LocalFile -> swift.imagePath = src.path
            is birch.core.image.ImageSource.Bytes -> swift.imageDataBase64 = kotlin.io.encoding.Base64.Default.encode(src.bytes)
            is birch.core.image.ImageSource.Remote -> {
                scope.launch {
                    try {
                        val bytes = birch.core.image.fetchRemoteImageBytes(src, networkEngine)
                        if (lifecycle.isDisposed || myGen != generation) return@launch
                        swift.imageDataBase64 = kotlin.io.encoding.Base64.Default.encode(bytes)
                        bridge.didUpdate(swift)
                    } catch (_: Throwable) { /* leave image empty */ }
                }
            }
        }
    }

    override fun onInserted() { fill(); bridge.didCreate(swift); bridge.didUpdate(swift) }
    override fun onUpdated() { fill(); bridge.didUpdate(swift) }

    override fun disposePeer() = lifecycle.dispose {
        generation++
        scope.cancel()
    }

    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}

internal class SwiftUISpacerPeer(private val bridge: SwiftUIBridge) : BirchSpacerNode(), SwiftUIPeerOwner {
    private val lifecycle = IosLifecycleState()
    override val swift = SwiftUINode(SwiftUINode.KIND_SPACER)
    override val isDisposed: Boolean get() = lifecycle.isDisposed

    private fun fill() {
        fillStyleInto(swift)
        fillPaddingInto(swift)
        fillGrowInto(swift)
    }

    override fun onInserted() { fill(); bridge.didCreate(swift) }
    override fun onUpdated() { fill(); bridge.didUpdate(swift) }
    override fun disposePeer() = lifecycle.dispose()
    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}

internal class SwiftUISwitchPeer(private val bridge: SwiftUIBridge) : BirchSwitchNode(), SwiftUIPeerOwner {
    private val lifecycle = IosLifecycleState()
    override val swift = SwiftUINode(SwiftUINode.KIND_SWITCH)
    override val isDisposed: Boolean get() = lifecycle.isDisposed

    private fun fill() {
        swift.checked = checked
        swift.enabled = enabled
        swift.checkedChangeHandler = { next -> if (!lifecycle.isDisposed && enabled) onCheckedChange?.invoke(next) }
        fillStyleInto(swift)
        fillPaddingInto(swift)
        fillGrowInto(swift)
    }

    override fun onInserted() { fill(); bridge.didCreate(swift) }
    override fun onUpdated() { fill(); bridge.didUpdate(swift) }

    override fun disposePeer() = lifecycle.dispose {
        swift.checkedChangeHandler = null
        onCheckedChange = null
    }

    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}

internal class SwiftUICheckboxPeer(private val bridge: SwiftUIBridge) : BirchCheckboxNode(), SwiftUIPeerOwner {
    private val lifecycle = IosLifecycleState()
    override val swift = SwiftUINode(SwiftUINode.KIND_CHECKBOX)
    override val isDisposed: Boolean get() = lifecycle.isDisposed

    private fun fill() {
        swift.checked = checked
        swift.enabled = enabled
        swift.checkedChangeHandler = { next -> if (!lifecycle.isDisposed && enabled) onCheckedChange?.invoke(next) }
        fillStyleInto(swift)
        fillPaddingInto(swift)
        fillGrowInto(swift)
    }

    override fun onInserted() { fill(); bridge.didCreate(swift) }
    override fun onUpdated() { fill(); bridge.didUpdate(swift) }

    override fun disposePeer() = lifecycle.dispose {
        swift.checkedChangeHandler = null
        onCheckedChange = null
    }

    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}

internal class SwiftUIRadioButtonPeer(private val bridge: SwiftUIBridge) : BirchRadioButtonNode(), SwiftUIPeerOwner {
    private val lifecycle = IosLifecycleState()
    override val swift = SwiftUINode(SwiftUINode.KIND_RADIO_BUTTON)
    override val isDisposed: Boolean get() = lifecycle.isDisposed

    private fun fill() {
        swift.selected = selected
        swift.enabled = enabled
        swift.clickHandler = { if (!lifecycle.isDisposed && enabled) onClick?.invoke() }
        fillStyleInto(swift)
        fillPaddingInto(swift)
        fillGrowInto(swift)
    }

    override fun onInserted() { fill(); bridge.didCreate(swift) }
    override fun onUpdated() { fill(); bridge.didUpdate(swift) }

    override fun disposePeer() = lifecycle.dispose {
        swift.clickHandler = null
        onClick = null
    }

    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}

internal class SwiftUILazySlotPeer(private val bridge: SwiftUIBridge) : BirchLazySlotNode(), SwiftUIPeerOwner {
    private val lifecycle = IosLifecycleState()
    override val swift = SwiftUINode(SwiftUINode.KIND_LAZY_SLOT)
    override val isDisposed: Boolean get() = lifecycle.isDisposed

    override fun onChildInserted(index: Int, child: BirchNode) {
        swiftChild(child)?.let { bridge.didAttach(swift, it, index) }
        super.onChildInserted(index, child)
    }

    override fun onChildrenRemoved(index: Int, count: Int) {
        bridge.didRemoveChildren(swift, index, count)
        super.onChildrenRemoved(index, count)
    }

    override fun onChildrenMoved(from: Int, to: Int, count: Int) {
        bridge.didMoveChildren(swift, from, to, count)
        super.onChildrenMoved(from, to, count)
    }

    override fun disposePeer() = lifecycle.dispose()
    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}

internal class SwiftUILazyListPeer(private val bridge: SwiftUIBridge) : BirchLazyListNode(), SwiftUIPeerOwner {
    private val lifecycle = IosLifecycleState()
    override val swift = SwiftUINode(SwiftUINode.KIND_LAZY_LIST)
    override val isDisposed: Boolean get() = lifecycle.isDisposed
    private val slotKeyMapping = mutableMapOf<String, Any>()
    private var attachedState: LazyListState? = null
    private var scrollDriver: LazyScrollDriver? = null
    private var scrollTriggerCounter = 0

    init {
        swift.lazyKeyProvider = { index ->
            if (index in 0 until itemProvider.itemCount) {
                itemProvider.key(index).toString()
            } else {
                index.toString()
            }
        }
        swift.lazyAcquireHandler = { index ->
            if (index in 0 until itemProvider.itemCount) {
                val slot = acquireSlot(index)
                val token = "slot:${slot.key}:${slot.key.hashCode()}"
                slotKeyMapping[token] = slot.key
                SwiftUILazySlotAcquisition(
                    node = (slot.root as SwiftUILazySlotPeer).swift,
                    token = token,
                )
            } else {
                null
            }
        }
        swift.lazyReleaseHandler = { token ->
            slotKeyMapping.remove(token)?.let { key ->
                releaseSlot(key)
            }
        }
    }

    override fun createSlotNode(): BirchLazySlotNode {
        val node = SwiftUILazySlotPeer(bridge)
        bridge.didCreate(node.swift)
        return node
    }

    override fun onSlotDisposed(slot: LazyItemSlot) {
        (slot.root as? SwiftUILazySlotPeer)?.disposePeer()
        val entries = slotKeyMapping.entries.iterator()
        while (entries.hasNext()) {
            if (entries.next().value == slot.key) entries.remove()
        }
    }

    private fun fill() {
        val (kind, gap, cross) = stackValuesOf(arrangement, alignment)
        swift.arrangement = kind
        swift.gap = gap
        swift.crossAlignment = cross
        swift.orientation = if (orientation == Orientation.Vertical) {
            SwiftUINode.ORIENTATION_VERTICAL
        } else {
            SwiftUINode.ORIENTATION_HORIZONTAL
        }
        swift.lazyItemCount = itemProvider.itemCount
        swift.lazyVersion = providerVersion
        fillStyleInto(swift)
        fillPaddingInto(swift)
        fillGrowInto(swift)
    }

    override fun onInserted() { fill(); bridge.didCreate(swift) }
    override fun onUpdated() { fill(); bridge.didUpdate(swift) }

    override fun onCommitted() {
        ensureDriverBound()
        fill()
        bridge.didUpdate(swift)
    }

    private fun ensureDriverBound() {
        val targetState = state
        if (attachedState === targetState) return
        attachedState?.let { prev -> scrollDriver?.let { prev.detachDriver(it) } }
        attachedState = null
        scrollDriver = null
        if (targetState != null) {
            val driver = object : LazyScrollDriver {
                override val currentScrollOffset: Float = 0f

                override fun scrollToItem(index: Int, scrollOffset: Float) {
                    if (itemProvider.itemCount <= 0) return
                    swift.scrollToTargetIndex = index.coerceIn(0, itemProvider.itemCount - 1)
                    swift.scrollToVersion = ++scrollTriggerCounter
                    bridge.didUpdate(swift)
                }

                override fun targetScrollOffsetFor(index: Int, scrollOffset: Float): Float =
                    index.coerceAtLeast(0) * estimatedItemSize.value + scrollOffset

                override fun scrollToAbsoluteOffset(offset: Float) {
                    val est = if (estimatedItemSize.isSpecified && estimatedItemSize.value > 0f) {
                        estimatedItemSize.value
                    } else {
                        48f
                    }
                    val approxIdx = (offset / est).toInt().coerceAtLeast(0)
                    scrollToItem(approxIdx, 0f)
                }

                override fun maxScrollOffset(): Float =
                    (itemProvider.itemCount * estimatedItemSize.value).coerceAtLeast(0f)
            }
            scrollDriver = driver
            attachedState = targetState
            targetState.attachDriver(driver)
        }
    }

    override fun onStateUnbound(previous: LazyListState) {
        if (attachedState === previous) {
            scrollDriver?.let { previous.detachDriver(it) }
            attachedState = null
            scrollDriver = null
        }
    }

    override fun disposePeer() = lifecycle.dispose {
        swift.lazyKeyProvider = null
        swift.lazyAcquireHandler = null
        swift.lazyReleaseHandler = null
        slotKeyMapping.clear()
        attachedState?.let { st -> scrollDriver?.let { st.detachDriver(it) } }
        attachedState = null
        scrollDriver = null
        slotManager.disposeAll()
    }

    override fun onRelease() {
        disposePeer()
        super.onRelease()
    }

    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}

internal class SwiftUIHostPeer(private val bridge: SwiftUIBridge) : BirchHostNode(), SwiftUIPeerOwner {
    private val lifecycle = IosLifecycleState()
    override val swift = SwiftUINode(SwiftUINode.KIND_HOST)
    override val isDisposed: Boolean get() = lifecycle.isDisposed
    private val container = BirchHostContainerView()
    private var delegate: UIKitHostDelegate? = null
    private var mountedSpecClass: KClass<out UIKitHostSpec>? = null
    private var disposed = false

    private fun fill() {
        fillStyleInto(swift)
        fillPaddingInto(swift)
        fillGrowInto(swift)
        val currentSpec = spec
        if (currentSpec is BirchNativeSlotSpec) {
            swift.slotName = currentSpec.name
            swift.hostView = null
            swift.hostController = null
        } else {
            swift.slotName = null
            swift.hostView = container
            swift.hostController = container.hostedViewController
        }
    }

    private fun syncHostDelegate() {
        if (disposed) return
        val currentSpec = spec as? UIKitHostSpec
        if (currentSpec == null) {
            unmountActive()
            return
        }
        val active = delegate
        if (active == null || mountedSpecClass != currentSpec::class) {
            unmountActive()
            val created = currentSpec.createDelegate()
            delegate = created
            mountedSpecClass = currentSpec::class
            created.mount(container, this)
        } else {
            active.update(container, this)
        }
    }

    private fun unmountActive() {
        val active = delegate ?: return
        delegate = null
        mountedSpecClass = null
        active.unmount(container, this)
        container.detachHosted()
    }

    override fun onInserted() {
        syncHostDelegate()
        fill()
        bridge.didCreate(swift)
    }

    override fun onUpdated() {
        syncHostDelegate()
        fill()
        bridge.didUpdate(swift)
    }

    override fun onDeactivate() {
        unmountActive()
        fill()
        bridge.didUpdate(swift)
        super.onDeactivate()
    }

    override fun onReuse() {
        super.onReuse()
        if (!disposed && (spec is UIKitHostSpec || spec is BirchNativeSlotSpec)) {
            syncHostDelegate()
            fill()
            bridge.didUpdate(swift)
        }
    }

    override fun disposePeer() = lifecycle.dispose {
        disposed = true
        unmountActive()
        swift.slotName = null
        swift.hostView = null
        swift.hostController = null
    }

    override fun onRelease() {
        disposePeer()
        super.onRelease()
    }

    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}

// Factory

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
    // SwiftUI has no native wrapping container; flow kinds render as plain stacks.
    override fun flowRow(): BirchFlowRowNode = SwiftUIFlowRowPeer(bridge)
    override fun flowColumn(): BirchFlowColumnNode = SwiftUIFlowColumnPeer(bridge)
    override fun lazyList(): BirchLazyListNode = SwiftUILazyListPeer(bridge)
    override fun text(): BirchTextNode = SwiftUITextPeer(bridge)
    override fun button(): BirchButtonNode = SwiftUIButtonPeer(bridge)
    override fun switch(): BirchSwitchNode = SwiftUISwitchPeer(bridge)
    override fun checkbox(): BirchCheckboxNode = SwiftUICheckboxPeer(bridge)
    override fun radioButton(): BirchRadioButtonNode = SwiftUIRadioButtonPeer(bridge)
    override fun spacer(): BirchSpacerNode = SwiftUISpacerPeer(bridge)
    override fun host(): BirchHostNode = SwiftUIHostPeer(bridge)
    override fun image(): birch.core.image.BirchImageNode = SwiftUIImagePeer(bridge)
}
