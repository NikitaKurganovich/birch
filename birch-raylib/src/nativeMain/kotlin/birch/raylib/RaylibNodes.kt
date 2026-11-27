package birch.raylib

import birch.core.BirchBoxNode
import birch.core.BirchButtonNode
import birch.core.BirchColumnNode
import birch.core.BirchHostNode
import birch.core.BirchRootNode
import birch.core.BirchRowNode
import birch.core.BirchScrollNode
import birch.core.BirchSpacerNode
import birch.core.BirchTextNode
import birch.core.WidgetFactory
import birch.core.layout.LayoutSize
import birch.core.lazy.BirchLazyListNode
import birch.core.lazy.BirchLazySlotNode
import birch.core.lazy.LazyItemSlot
import birch.core.lazy.LazyListState
import birch.core.lazy.LazyScrollDriver
import birch.core.lazy.LazyViewportWindow
import birch.interop.BirchNativeSlotSpec
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi

/**
 * Axis-aligned rect in window pixels, shared by the layout and draw passes, and
 * exposed to [NodePainter] implementations and [RaylibNativeSlot] hosts.
 */
public class Frame(
    public val x: Float,
    public val y: Float,
    public val width: Float,
    public val height: Float,
) {
    public fun contains(px: Float, py: Float): Boolean =
        px >= x && px < x + width && py >= y && py < y + height

    public companion object {
        public val Zero: Frame = Frame(0f, 0f, 0f, 0f)
    }
}

/**
 * Immediate-mode reverse-interop slot hosted inside a Birch raylib tree via
 * `NativeSlot(name)`.
 */
public interface RaylibNativeSlot {
    /** Preferred content size in logical pixels (without Birch modifier padding). */
    public fun measure(): LayoutSize

    /** Draws native raylib primitives inside [bounds] (within the surface's active scissor). */
    public fun draw(bounds: Frame)

    /** Handles pointer/wheel input inside [bounds]; return `true` if consumed. */
    public fun handleInput(
        bounds: Frame,
        mouseX: Float,
        mouseY: Float,
        leftClicked: Boolean,
        wheelX: Float,
        wheelY: Float,
    ): Boolean = false
}

/**
 * Optional [BirchHostNode.spec] payload for direct raylib foreign hosts.
 */
public interface RaylibHostSpec {
    public fun createSlot(): RaylibNativeSlot
}

internal class RaylibSlotRegistry(
    initialSlots: Map<String, RaylibNativeSlot> = emptyMap(),
) {
    private val slots = initialSlots.toMutableMap()

    fun setSlot(name: String, slot: RaylibNativeSlot?) {
        if (slot == null) {
            slots.remove(name)
        } else {
            slots[name] = slot
        }
    }

    fun resolveSlot(name: String): RaylibNativeSlot? = slots[name]

    fun clear() {
        slots.clear()
    }
}

/**
 * Tracks active native raylib peer nodes and font references for deterministic
 * disposal and leak checks in `nativeTest`.
 */
@OptIn(ExperimentalAtomicApi::class)
internal object RaylibNativeTracker {
    private val nodeCounter = AtomicInt(0)
    private val fontRefCounter = AtomicInt(0)

    val activeNodes: Int get() = nodeCounter.load()
    val activeFontRefs: Int get() = fontRefCounter.load()
    val activeCount: Int get() = nodeCounter.load() + fontRefCounter.load()

    fun onNodeCreated() {
        nodeCounter.fetchAndAdd(1)
    }

    fun onNodeDisposed() {
        nodeCounter.addAndFetch(-1)
    }

    fun onFontAcquired() {
        fontRefCounter.fetchAndAdd(1)
    }

    fun onFontReleased() {
        fontRefCounter.addAndFetch(-1)
    }

    fun resetForTest() {
        nodeCounter.store(0)
        fontRefCounter.store(0)
    }
}

internal class RaylibLifecycleState {
    var isDisposed: Boolean = false
        private set
    var disposeCount: Int = 0
        private set

    init {
        RaylibNativeTracker.onNodeCreated()
    }

    fun dispose(onDispose: (() -> Unit)? = null) {
        if (isDisposed) return
        isDisposed = true
        disposeCount++
        try {
            onDispose?.invoke()
        } finally {
            RaylibNativeTracker.onNodeDisposed()
        }
    }
}

/**
 * Marker shared by all raylib-backed widget nodes.
 */
internal interface RaylibSceneNode {
    var bounds: Frame
    val isDisposed: Boolean
    val disposeCount: Int
    fun dispose()
}

internal class RaylibRootNode : BirchRootNode(), RaylibSceneNode {
    private val lifecycle = RaylibLifecycleState()
    override var bounds: Frame = Frame.Zero
    override val isDisposed: Boolean get() = lifecycle.isDisposed
    override val disposeCount: Int get() = lifecycle.disposeCount
    override fun dispose() = lifecycle.dispose()
    override fun onRemoved() {
        dispose()
        super.onRemoved()
    }
}

internal class RaylibBoxNode : BirchBoxNode(), RaylibSceneNode {
    private val lifecycle = RaylibLifecycleState()
    override var bounds: Frame = Frame.Zero
    override val isDisposed: Boolean get() = lifecycle.isDisposed
    override val disposeCount: Int get() = lifecycle.disposeCount
    override fun dispose() = lifecycle.dispose()
    override fun onRemoved() {
        dispose()
        super.onRemoved()
    }
}

internal class RaylibColumnNode : BirchColumnNode(), RaylibSceneNode {
    private val lifecycle = RaylibLifecycleState()
    override var bounds: Frame = Frame.Zero
    override val isDisposed: Boolean get() = lifecycle.isDisposed
    override val disposeCount: Int get() = lifecycle.disposeCount
    override fun dispose() = lifecycle.dispose()
    override fun onRemoved() {
        dispose()
        super.onRemoved()
    }
}

internal class RaylibRowNode : BirchRowNode(), RaylibSceneNode {
    private val lifecycle = RaylibLifecycleState()
    override var bounds: Frame = Frame.Zero
    override val isDisposed: Boolean get() = lifecycle.isDisposed
    override val disposeCount: Int get() = lifecycle.disposeCount
    override fun dispose() = lifecycle.dispose()
    override fun onRemoved() {
        dispose()
        super.onRemoved()
    }
}

internal class RaylibScrollNode : BirchScrollNode(), RaylibSceneNode {
    private val lifecycle = RaylibLifecycleState()
    override var bounds: Frame = Frame.Zero
    internal var contentHeight: Float = 0f
    internal var scrollY: Float = 0f
    override val isDisposed: Boolean get() = lifecycle.isDisposed
    override val disposeCount: Int get() = lifecycle.disposeCount
    override fun dispose() = lifecycle.dispose()
    override fun onRemoved() {
        dispose()
        super.onRemoved()
    }
}

internal class RaylibLazySlotNode : BirchLazySlotNode(), RaylibSceneNode {
    private val lifecycle = RaylibLifecycleState()
    override var bounds: Frame = Frame.Zero
    override val isDisposed: Boolean get() = lifecycle.isDisposed
    override val disposeCount: Int get() = lifecycle.disposeCount
    override fun dispose() = lifecycle.dispose()
    override fun onRemoved() {
        dispose()
        super.onRemoved()
    }
}

internal class RaylibLazyListNode : BirchLazyListNode(), RaylibSceneNode {
    private val lifecycle = RaylibLifecycleState()
    override var bounds: Frame = Frame.Zero
    override val isDisposed: Boolean get() = lifecycle.isDisposed
    override val disposeCount: Int get() = lifecycle.disposeCount

    internal val viewport = LazyViewportWindow()
    private var scrollDriver: LazyScrollDriver? = null
    private var attachedState: LazyListState? = null
    internal var needsRebind: Boolean = true

    override fun createSlotNode(): BirchLazySlotNode = RaylibLazySlotNode()

    override fun onSlotDisposed(slot: LazyItemSlot) {
        (slot.root as? RaylibLazySlotNode)?.dispose()
    }

    override fun onCommitted() {
        needsRebind = true
    }

    internal fun ensureDriverBound() {
        val targetState = state
        if (attachedState === targetState) return
        attachedState?.let { prev -> scrollDriver?.let { prev.detachDriver(it) } }
        attachedState = null
        scrollDriver = null
        if (targetState != null) {
            val driver = viewport.createScrollDriver {
                needsRebind = true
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

    override fun dispose() = lifecycle.dispose {
        attachedState?.let { st -> scrollDriver?.let { st.detachDriver(it) } }
        attachedState = null
        scrollDriver = null
        slotManager.disposeAll()
    }

    override fun onRelease() {
        dispose()
        super.onRelease()
    }

    override fun onRemoved() {
        dispose()
        super.onRemoved()
    }
}

internal class RaylibTextNode : BirchTextNode(), RaylibSceneNode {
    private val lifecycle = RaylibLifecycleState()
    override var bounds: Frame = Frame.Zero
    override val isDisposed: Boolean get() = lifecycle.isDisposed
    override val disposeCount: Int get() = lifecycle.disposeCount
    override fun dispose() = lifecycle.dispose()
    override fun onRemoved() {
        dispose()
        super.onRemoved()
    }
}

internal class RaylibButtonNode : BirchButtonNode(), RaylibSceneNode {
    private val lifecycle = RaylibLifecycleState()
    override var bounds: Frame = Frame.Zero
    override val isDisposed: Boolean get() = lifecycle.isDisposed
    override val disposeCount: Int get() = lifecycle.disposeCount
    override fun dispose() = lifecycle.dispose {
        onClick = {}
    }
    override fun onRemoved() {
        dispose()
        super.onRemoved()
    }
}

internal class RaylibSpacerNode : BirchSpacerNode(), RaylibSceneNode {
    private val lifecycle = RaylibLifecycleState()
    override var bounds: Frame = Frame.Zero
    override val isDisposed: Boolean get() = lifecycle.isDisposed
    override val disposeCount: Int get() = lifecycle.disposeCount
    override fun dispose() = lifecycle.dispose()
    override fun onRemoved() {
        dispose()
        super.onRemoved()
    }
}

internal class RaylibHostNode(
    private val slotRegistry: RaylibSlotRegistry,
) : BirchHostNode(), RaylibSceneNode {
    private val lifecycle = RaylibLifecycleState()
    override var bounds: Frame = Frame.Zero
    override val isDisposed: Boolean get() = lifecycle.isDisposed
    override val disposeCount: Int get() = lifecycle.disposeCount

    private var cachedSpec: RaylibHostSpec? = null
    private var cachedSpecSlot: RaylibNativeSlot? = null

    internal fun activeSlot(): RaylibNativeSlot? = when (val current = spec) {
        is BirchNativeSlotSpec -> slotRegistry.resolveSlot(current.name)
        is RaylibHostSpec -> {
            if (cachedSpec !== current) {
                cachedSpec = current
                cachedSpecSlot = current.createSlot()
            }
            cachedSpecSlot
        }
        else -> null
    }

    override fun dispose() = lifecycle.dispose {
        cachedSpec = null
        cachedSpecSlot = null
    }

    override fun onRelease() {
        dispose()
        super.onRelease()
    }

    override fun onRemoved() {
        dispose()
        super.onRemoved()
    }
}

internal class RaylibWidgetFactory(
    internal val slotRegistry: RaylibSlotRegistry = RaylibSlotRegistry(),
) : WidgetFactory {
    val rootNode = RaylibRootNode()

    override fun root(): BirchRootNode = rootNode
    override fun box(): BirchBoxNode = RaylibBoxNode()
    override fun column(): BirchColumnNode = RaylibColumnNode()
    override fun row(): BirchRowNode = RaylibRowNode()
    override fun scrollColumn(): BirchScrollNode = RaylibScrollNode()
    override fun lazyList(): BirchLazyListNode = RaylibLazyListNode()
    override fun text(): BirchTextNode = RaylibTextNode()
    override fun button(): BirchButtonNode = RaylibButtonNode()
    override fun spacer(): BirchSpacerNode = RaylibSpacerNode()
    override fun host(): BirchHostNode = RaylibHostNode(slotRegistry)
}
