package birch.raylib

import birch.core.BirchBottomSheetNode
import birch.core.BirchBoxNode
import birch.core.BirchButtonNode
import birch.core.BirchCheckboxNode
import birch.core.BirchDialogNode
import birch.core.BirchColumnNode
import birch.core.BirchHostNode
import birch.core.BirchPopupNode
import birch.core.BirchRadioButtonNode
import birch.core.BirchRootNode
import birch.core.BirchRowNode
import birch.core.BirchScrollNode
import birch.core.BirchSpacerNode
import birch.core.BirchSwitchNode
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

internal class RaylibLifecycleState {
    var isDisposed: Boolean = false
        private set

    fun dispose(onDispose: (() -> Unit)? = null) {
        if (isDisposed) return
        isDisposed = true
        onDispose?.invoke()
    }
}

/**
 * Marker shared by all raylib-backed widget nodes.
 */
internal interface RaylibSceneNode {
    var bounds: Frame
    val isDisposed: Boolean
    fun dispose()
}

internal class RaylibRootNode : BirchRootNode(), RaylibSceneNode {
    private val lifecycle = RaylibLifecycleState()
    override var bounds: Frame = Frame.Zero
    override val isDisposed: Boolean get() = lifecycle.isDisposed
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
    override fun dispose() = lifecycle.dispose {
        onClick = {}
    }
    override fun onRemoved() {
        dispose()
        super.onRemoved()
    }
}

internal class RaylibSwitchNode : BirchSwitchNode(), RaylibSceneNode {
    private val lifecycle = RaylibLifecycleState()
    override var bounds: Frame = Frame.Zero
    override val isDisposed: Boolean get() = lifecycle.isDisposed
    override fun dispose() = lifecycle.dispose {
        onCheckedChange = null
    }
    override fun onRemoved() {
        dispose()
        super.onRemoved()
    }
}

internal class RaylibCheckboxNode : BirchCheckboxNode(), RaylibSceneNode {
    private val lifecycle = RaylibLifecycleState()
    override var bounds: Frame = Frame.Zero
    override val isDisposed: Boolean get() = lifecycle.isDisposed
    override fun dispose() = lifecycle.dispose {
        onCheckedChange = null
    }
    override fun onRemoved() {
        dispose()
        super.onRemoved()
    }
}

internal class RaylibRadioButtonNode : BirchRadioButtonNode(), RaylibSceneNode {
    private val lifecycle = RaylibLifecycleState()
    override var bounds: Frame = Frame.Zero
    override val isDisposed: Boolean get() = lifecycle.isDisposed
    override fun dispose() = lifecycle.dispose {
        onClick = null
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

internal class RaylibDialogNode : BirchDialogNode(), RaylibSceneNode {
    private val lifecycle = RaylibLifecycleState()
    override var bounds: Frame = Frame.Zero
    override val isDisposed: Boolean get() = lifecycle.isDisposed
    override fun dispose() = lifecycle.dispose { onDismissRequest = null }
    override fun onRemoved() {
        dispose()
        super.onRemoved()
    }
}

internal class RaylibBottomSheetNode : BirchBottomSheetNode(), RaylibSceneNode {
    private val lifecycle = RaylibLifecycleState()
    override var bounds: Frame = Frame.Zero
    override val isDisposed: Boolean get() = lifecycle.isDisposed
    override fun dispose() = lifecycle.dispose { onDismissRequest = null }
    override fun onRemoved() {
        dispose()
        super.onRemoved()
    }
}

internal class RaylibPopupNode : BirchPopupNode(), RaylibSceneNode {
    private val lifecycle = RaylibLifecycleState()
    override var bounds: Frame = Frame.Zero
    override val isDisposed: Boolean get() = lifecycle.isDisposed
    override fun dispose() = lifecycle.dispose { onDismissRequest = null }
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
    override fun switch(): BirchSwitchNode = RaylibSwitchNode()
    override fun checkbox(): BirchCheckboxNode = RaylibCheckboxNode()
    override fun radioButton(): BirchRadioButtonNode = RaylibRadioButtonNode()
    override fun spacer(): BirchSpacerNode = RaylibSpacerNode()
    override fun host(): BirchHostNode = RaylibHostNode(slotRegistry)
    override fun dialog(): BirchDialogNode = RaylibDialogNode()
    override fun bottomSheet(): BirchBottomSheetNode = RaylibBottomSheetNode()
    override fun popup(): BirchPopupNode = RaylibPopupNode()
}
