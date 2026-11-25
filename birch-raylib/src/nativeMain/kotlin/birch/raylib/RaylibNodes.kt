package birch.raylib

import birch.core.BirchBoxNode
import birch.core.BirchButtonNode
import birch.core.BirchColumnNode
import birch.core.BirchNode
import birch.core.BirchRowNode
import birch.core.BirchRootNode
import birch.core.BirchScrollNode
import birch.core.BirchSpacerNode
import birch.core.BirchTextNode
import birch.core.WidgetFactory
import birch.core.lazy.BirchLazyListNode
import birch.core.lazy.BirchLazySlotNode
import birch.core.lazy.LazyListState
import birch.core.lazy.LazyScrollDriver
import birch.core.lazy.LazyViewportWindow
import birch.core.ui.Arrangement
import birch.core.ui.Orientation

/**
 * Axis-aligned rect in window pixels, shared by the layout and draw passes, and
 * exposed to [NodePainter] implementations (the paint SPI).
 */
public class Frame(
    public val x: Float,
    public val y: Float,
    public val width: Float,
    public val height: Float,
) {
    fun contains(px: Float, py: Float): Boolean =
        px >= x && px < x + width && py >= y && py < y + height

    companion object {
        val Zero = Frame(0f, 0f, 0f, 0f)
    }
}

internal data class Size(val width: Float, val height: Float)

/**
 * Marker shared by all raylib-backed widget nodes. raylib is immediate mode, so nodes
 * hold no platform peer: the retainedBirch tree is walked every frame by the renderer,
 * and a fresh layout pass fills each node's [bounds] before painting. Everything runs
 * on the window thread (see [BirchRaylib.runWindow]).
 */
internal interface RaylibSceneNode {
    var bounds: Frame
    var measuredSize: Size?
}

internal class RaylibRootNode : BirchRootNode(), RaylibSceneNode {
    override var bounds: Frame = Frame.Zero
    override var measuredSize: Size? = null
}

internal class RaylibBoxNode : BirchBoxNode(), RaylibSceneNode {
    override var bounds: Frame = Frame.Zero
    override var measuredSize: Size? = null
}

internal class RaylibColumnNode : BirchColumnNode(), RaylibSceneNode {
    override var bounds: Frame = Frame.Zero
    override var measuredSize: Size? = null
}

internal class RaylibRowNode : BirchRowNode(), RaylibSceneNode {
    override var bounds: Frame = Frame.Zero
    override var measuredSize: Size? = null
}

/**
 * Scroll container: the layout pass records [contentHeight] (total laid-out
 * content height) and the input pass maintains [scrollY]; drawing clips to
 * [bounds] and offsets children by -[scrollY].
 */
internal class RaylibScrollNode : BirchScrollNode(), RaylibSceneNode {
    override var bounds: Frame = Frame.Zero
    override var measuredSize: Size? = null

    /** Total content height measured by the layout pass (viewport-agnostic). */
    internal var contentHeight: Float = 0f

    /** Current scroll offset from the top of the content, in pixels. */
    internal var scrollY: Float = 0f
}

internal class RaylibLazySlotNode : BirchLazySlotNode(), RaylibSceneNode {
    override var bounds: Frame = Frame.Zero
    override var measuredSize: Size? = null
    internal var orientation: Orientation = Orientation.Vertical
}

internal class RaylibLazyListNode : BirchLazyListNode(), RaylibSceneNode {
    override var bounds: Frame = Frame.Zero
    override var measuredSize: Size? = null

    internal val viewport = LazyViewportWindow()
    private var scrollDriver: LazyScrollDriver? = null
    private var attachedState: LazyListState? = null
    internal var needsRebind: Boolean = true

    override fun createSlotNode(): BirchLazySlotNode = RaylibLazySlotNode()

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

    override fun onRemoved() {
        attachedState?.let { st -> scrollDriver?.let { st.detachDriver(it) } }
        attachedState = null
        scrollDriver = null
        super.onRemoved()
    }
}

internal class RaylibTextNode : BirchTextNode(), RaylibSceneNode {
    override var bounds: Frame = Frame.Zero
    override var measuredSize: Size? = null
}

internal class RaylibButtonNode : BirchButtonNode(), RaylibSceneNode {
    override var bounds: Frame = Frame.Zero
    override var measuredSize: Size? = null
}

internal class RaylibSpacerNode : BirchSpacerNode(), RaylibSceneNode {
    override var bounds: Frame = Frame.Zero
    override var measuredSize: Size? = null
}

internal class RaylibWidgetFactory : WidgetFactory {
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
}

/** Summary of the structural [birch.core.ui.Modifier] a node carries. */
internal class LayoutSpec(
    val paddingH: Float,
    val paddingV: Float,
    val padLeft: Float,
    val padTop: Float,
    val padRight: Float,
    val padBottom: Float,
    val width: Float?,
    val height: Float?,
    val grow: Float,
)
