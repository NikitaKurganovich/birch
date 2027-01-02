package dev.babananick.birch.core

import androidx.compose.runtime.ComposeNodeLifecycleCallback
import dev.babananick.birch.core.image.ContentScale
import dev.babananick.birch.core.image.ImageNetworkEngine
import dev.babananick.birch.core.image.ImageSource
import dev.babananick.birch.core.layout.LayoutPolicy
import dev.babananick.birch.core.style.StyleSpec
import dev.babananick.birch.core.ui.Alignment
import dev.babananick.birch.core.ui.Alignment2D
import dev.babananick.birch.core.ui.Arrangement
import dev.babananick.birch.core.ui.Color
import dev.babananick.birch.core.ui.Dp
import dev.babananick.birch.core.ui.Modifier
import dev.babananick.birch.core.ui.ResolvedModifier
import dev.babananick.birch.core.ui.TextStyle
import dev.babananick.birch.core.ui.effectiveAlignment
import dev.babananick.birch.core.ui.resolve
import dev.babananick.birch.core.widgets.BottomSheetDetent
import dev.babananick.birch.core.widgets.OverlayAnimation
import dev.babananick.birch.core.widgets.OverlayDismissReason

/** Discriminator for all Birch widget node types in the unified node tree. */
public enum class BirchNodeKind {
    Root,
    Box,
    Column,
    Row,
    FlowRow,
    FlowColumn,
    Scroll,
    LazyList,
    Layout,
    Text,
    Button,
    Switch,
    Checkbox,
    RadioButton,
    Spacer,
    Host,
    Image,
    Dialog,
    BottomSheet,
    Popup;

    public val isStack: Boolean
        get() = this == Column || this == Row || this == FlowRow || this == FlowColumn || this == Scroll || this == LazyList

    public val isFlow: Boolean
        get() = this == FlowRow || this == FlowColumn

    public val isOverlay: Boolean
        get() = this == Dialog || this == BottomSheet || this == Popup

    public val isToggle: Boolean
        get() = this == Switch || this == Checkbox || this == RadioButton

    public val isContainer: Boolean
        get() = this == Root || this == Box || isStack || this == Layout || this == Button || isOverlay
}

/**
 * Granular dirty-property bitmask accumulated directly from Compose's `Updater.set`
 * and delivered to [BirchPeer.onUpdated] / [BirchPeer.onChildUpdated] per apply pass.
 */
public object BirchPropFlags {
    public const val MODIFIER: Int = 1 shl 0
    public const val STYLE: Int = 1 shl 1
    public const val TEXT: Int = 1 shl 2
    public const val TEXT_STYLE: Int = 1 shl 3
    public const val LAYOUT: Int = 1 shl 4
    public const val ENABLED: Int = 1 shl 5
    public const val CHECKED: Int = 1 shl 6
    public const val CALLBACK: Int = 1 shl 7
    public const val IMAGE: Int = 1 shl 8
    public const val HOST_SPEC: Int = 1 shl 9
    public const val OVERLAY_ANIM: Int = 1 shl 10
    public const val OVERLAY_CONFIG: Int = 1 shl 11
    public const val LAZY: Int = 1 shl 12
    public const val ALL: Int = (1 shl 13) - 1
}

/**
 * Native peer lifecycle and mutation protocol attached to a [BirchNode].
 * Renderers implement one (or a small handful of) peer classes rather than
 * subclassing 20+ abstract node classes.
 */
public interface BirchPeer {
    /** Called once when [node] enters the tree (bottom-up: initial props & children are set). */
    public fun onInserted(node: BirchNode) {}

    /** Called once when [node] leaves the tree permanently (bottom-up teardown). */
    public fun onRemoved(node: BirchNode) {}

    /** Called when properties indicated by [changedMask] ([BirchPropFlags]) changed on [node]. */
    public fun onUpdated(node: BirchNode, changedMask: Int) {}

    /** Container hook: [child] was inserted at [index]. */
    public fun onChildInserted(parent: BirchNode, index: Int, child: BirchNode) {}

    /**
     * Container hook: [count] children starting at [index] were detached from [parent].
     * [removed] carries those children while their peers are still alive.
     */
    public fun onChildrenRemoved(parent: BirchNode, index: Int, count: Int, removed: List<BirchNode>) {}

    /** Container hook: [count] children moved from [from] to [to] (post-removal index). */
    public fun onChildrenMoved(parent: BirchNode, from: Int, to: Int, count: Int) {}

    /** Container hook: attached [child]'s properties indicated by [changedMask] changed. */
    public fun onChildUpdated(parent: BirchNode, child: BirchNode, changedMask: Int) {}

    /** Compose lifecycle hook when [node]'s slot is deactivated into a reuse pool. */
    public fun onDeactivate(node: BirchNode) {}

    /** Compose lifecycle hook when [node] is revived from a deactivated slot. */
    public fun onReuse(node: BirchNode) {}

    /** Root-only hook fired at the end of an apply pass ([BirchApplier.onEndChanges]). */
    public fun onChangesApplied(root: BirchRootNode) {}
}

private val EmptyImageSource: ImageSource = ImageSource.Bytes(ByteArray(0))
private val DefaultAllowedDetents: List<BottomSheetDetent> = listOf(BottomSheetDetent.FitContent)

private class ImageProps {
    var source: ImageSource = EmptyImageSource
    var contentScale: ContentScale = ContentScale.Fit
    var contentDescription: String? = null
    var networkEngine: ImageNetworkEngine? = null
}

private class OverlayProps {
    var presented: Boolean = false
    var animationProgress: Float = 0f
    var animation: OverlayAnimation = OverlayAnimation.PlatformDefault
    var onDismissRequest: ((OverlayDismissReason) -> Unit)? = null
    var dismissOnOutsideClick: Boolean = true
    var dismissOnEscape: Boolean = true
    var scrimColor: Color? = null
    var modal: Boolean = true
    var detent: BottomSheetDetent = BottomSheetDetent.FitContent
    var allowedDetents: List<BottomSheetDetent> = DefaultAllowedDetents
    var dismissOnSwipe: Boolean = true
    var showNativeDragHandle: Boolean = false
    var offsetX: Dp = Dp.Zero
    var offsetY: Dp = Dp.Zero
    var focusable: Boolean = true
}

/**
 * Unified Birch node representing every widget in the composition tree.
 *
 * Compose's `Updater.set` writes directly to equality-guarded properties here, setting
 * exact [BirchPropFlags] bits in [dirtyMask] so platform [peer]s update only the fields
 * that actually changed.
 *
 * DevTools counters (`propertyUpdates`, `insertions`, `removals`, `childMoves`) are plain
 * `Int` fields updated inline with zero heap allocation.
 */
public open class BirchNode(
    public val kind: BirchNodeKind,
    public val peer: BirchPeer? = null,
) : ComposeNodeLifecycleCallback {
    public var parent: BirchNode? = null
        internal set
    internal var applier: BirchApplier? = null
    public val isApplyingChanges: Boolean get() = applier?.applyingChanges == true
    internal var isAttached: Boolean = false
    internal var dirtyMask: Int = 0
    private var detachedOwner: BirchRootNode? = null
    private var removalDelivered: Boolean = false

    internal val _children: ArrayList<BirchNode> = ArrayList()

    // Rare property bags (allocated lazily only for Image / Overlay nodes).
    private var _extra: Any? = null
    private fun imageProps(): ImageProps = (_extra as? ImageProps) ?: ImageProps().also { _extra = it }
    private fun overlayProps(): OverlayProps = (_extra as? OverlayProps) ?: OverlayProps().also { _extra = it }

    // --- Universal structural & paint properties ---

    private var _resolvedModifier: ResolvedModifier = ResolvedModifier.Empty
    public val resolvedModifier: ResolvedModifier get() = _resolvedModifier

    public var modifier: Modifier = Modifier
        set(value) {
            if (field != value) {
                field = value
                _resolvedModifier = value.resolve()
                markPropertyDirty(BirchPropFlags.MODIFIER)
            }
        }

    public var style: StyleSpec = StyleSpec.Empty
        set(value) {
            if (field != value) {
                field = value
                markPropertyDirty(BirchPropFlags.STYLE)
            }
        }

    // --- Container & layout properties ---

    /** 2D anchor for `Box` (default TopStart) and `Dialog`/`Popup` (default Center). */
    public var alignment2D: Alignment2D =
        if (kind == BirchNodeKind.Dialog || kind == BirchNodeKind.Popup) Alignment2D.Center else Alignment2D.TopStart
        set(value) {
            if (field != value) {
                field = value
                markPropertyDirty(if (kind.isOverlay) BirchPropFlags.OVERLAY_CONFIG else BirchPropFlags.LAYOUT)
            }
        }

    /** Main-axis arrangement for stacks (`Column`, `Row`, `Flow*`, `Scroll`, `LazyList`). */
    public var arrangement: Arrangement = Arrangement.spacedBy(Dp.Zero)
        set(value) {
            if (field != value) {
                field = value
                markPropertyDirty(BirchPropFlags.LAYOUT)
            }
        }

    /** Cross-axis alignment for stacks. */
    public var alignment: Alignment = Alignment.Fill
        set(value) {
            if (field != value) {
                field = value
                markPropertyDirty(BirchPropFlags.LAYOUT)
            }
        }

    public val effectiveAlignment: Alignment get() = arrangement.effectiveAlignment(alignment)

    /** Cross-axis line gap for `FlowRow` and `FlowColumn`. */
    public var crossAxisSpacing: Dp = Dp.Zero
        set(value) {
            if (field != value) {
                field = value
                markPropertyDirty(BirchPropFlags.LAYOUT)
            }
        }

    /** Custom measure/place policy for `Layout`. */
    public var layoutPolicy: LayoutPolicy = LayoutPolicy.Default
        set(value) {
            if (field != value) {
                field = value
                markPropertyDirty(BirchPropFlags.LAYOUT)
            }
        }

    // --- Text & interactive properties ---

    public var text: String = ""
        set(value) {
            if (field != value) {
                field = value
                markPropertyDirty(BirchPropFlags.TEXT)
            }
        }

    public var textStyle: TextStyle = TextStyle.Default
        set(value) {
            if (field != value) {
                field = value
                markPropertyDirty(BirchPropFlags.TEXT_STYLE)
            }
        }

    public var onClick: (() -> Unit)? = null
        set(value) {
            if (field != value) {
                field = value
                markPropertyDirty(BirchPropFlags.CALLBACK)
            }
        }

    public var onCheckedChange: ((Boolean) -> Unit)? = null
        set(value) {
            if (field != value) {
                field = value
                markPropertyDirty(BirchPropFlags.CALLBACK)
            }
        }

    public var enabled: Boolean = true
        set(value) {
            if (field != value) {
                field = value
                markPropertyDirty(BirchPropFlags.ENABLED)
            }
        }

    public var checked: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                markPropertyDirty(BirchPropFlags.CHECKED)
            }
        }

    /** Alias of [checked] for `RadioButton`. */
    public var selected: Boolean
        get() = checked
        set(value) {
            checked = value
        }

    /** Opaque platform payload for `Host`. */
    public var spec: Any? = null
        set(value) {
            if (field != value) {
                field = value
                markPropertyDirty(BirchPropFlags.HOST_SPEC)
            }
        }

    // --- Image properties (lazy bag) ---

    public var source: ImageSource
        get() = (_extra as? ImageProps)?.source ?: EmptyImageSource
        set(value) {
            val props = imageProps()
            if (props.source != value) {
                props.source = value
                markPropertyDirty(BirchPropFlags.IMAGE)
            }
        }

    public var contentScale: ContentScale
        get() = (_extra as? ImageProps)?.contentScale ?: ContentScale.Fit
        set(value) {
            val props = imageProps()
            if (props.contentScale != value) {
                props.contentScale = value
                markPropertyDirty(BirchPropFlags.IMAGE)
            }
        }

    public var contentDescription: String?
        get() = (_extra as? ImageProps)?.contentDescription
        set(value) {
            val props = imageProps()
            if (props.contentDescription != value) {
                props.contentDescription = value
                markPropertyDirty(BirchPropFlags.IMAGE)
            }
        }

    public var networkEngine: ImageNetworkEngine?
        get() = (_extra as? ImageProps)?.networkEngine
        set(value) {
            val props = imageProps()
            if (props.networkEngine != value) {
                props.networkEngine = value
                markPropertyDirty(BirchPropFlags.IMAGE)
            }
        }

    // --- Overlay properties (lazy bag) ---

    public var presented: Boolean
        get() = (_extra as? OverlayProps)?.presented ?: false
        set(value) {
            val props = overlayProps()
            if (props.presented != value) {
                props.presented = value
                markPropertyDirty(BirchPropFlags.OVERLAY_CONFIG)
            }
        }

    public var animationProgress: Float
        get() = (_extra as? OverlayProps)?.animationProgress ?: 0f
        set(value) {
            val props = overlayProps()
            if (props.animationProgress != value) {
                props.animationProgress = value
                markPropertyDirty(BirchPropFlags.OVERLAY_ANIM)
            }
        }

    public var animation: OverlayAnimation
        get() = (_extra as? OverlayProps)?.animation ?: OverlayAnimation.PlatformDefault
        set(value) {
            val props = overlayProps()
            if (props.animation != value) {
                props.animation = value
                markPropertyDirty(BirchPropFlags.OVERLAY_CONFIG)
            }
        }

    public var onDismissRequest: ((OverlayDismissReason) -> Unit)?
        get() = (_extra as? OverlayProps)?.onDismissRequest
        set(value) {
            val props = overlayProps()
            if (props.onDismissRequest != value) {
                props.onDismissRequest = value
                markPropertyDirty(BirchPropFlags.CALLBACK)
            }
        }

    public var dismissOnOutsideClick: Boolean
        get() = (_extra as? OverlayProps)?.dismissOnOutsideClick ?: true
        set(value) {
            val props = overlayProps()
            if (props.dismissOnOutsideClick != value) {
                props.dismissOnOutsideClick = value
                markPropertyDirty(BirchPropFlags.OVERLAY_CONFIG)
            }
        }

    public var dismissOnEscape: Boolean
        get() = (_extra as? OverlayProps)?.dismissOnEscape ?: true
        set(value) {
            val props = overlayProps()
            if (props.dismissOnEscape != value) {
                props.dismissOnEscape = value
                markPropertyDirty(BirchPropFlags.OVERLAY_CONFIG)
            }
        }

    public var scrimColor: Color?
        get() = (_extra as? OverlayProps)?.scrimColor
        set(value) {
            val props = overlayProps()
            if (props.scrimColor != value) {
                props.scrimColor = value
                markPropertyDirty(BirchPropFlags.OVERLAY_CONFIG)
            }
        }

    public var modal: Boolean
        get() = (_extra as? OverlayProps)?.modal ?: true
        set(value) {
            val props = overlayProps()
            if (props.modal != value) {
                props.modal = value
                markPropertyDirty(BirchPropFlags.OVERLAY_CONFIG)
            }
        }

    public var detent: BottomSheetDetent
        get() = (_extra as? OverlayProps)?.detent ?: BottomSheetDetent.FitContent
        set(value) {
            val props = overlayProps()
            if (props.detent != value) {
                props.detent = value
                markPropertyDirty(BirchPropFlags.OVERLAY_CONFIG)
            }
        }

    public var allowedDetents: List<BottomSheetDetent>
        get() = (_extra as? OverlayProps)?.allowedDetents ?: DefaultAllowedDetents
        set(value) {
            val props = overlayProps()
            if (props.allowedDetents != value) {
                props.allowedDetents = value
                markPropertyDirty(BirchPropFlags.OVERLAY_CONFIG)
            }
        }

    public var dismissOnSwipe: Boolean
        get() = (_extra as? OverlayProps)?.dismissOnSwipe ?: true
        set(value) {
            val props = overlayProps()
            if (props.dismissOnSwipe != value) {
                props.dismissOnSwipe = value
                markPropertyDirty(BirchPropFlags.OVERLAY_CONFIG)
            }
        }

    public var showNativeDragHandle: Boolean
        get() = (_extra as? OverlayProps)?.showNativeDragHandle ?: false
        set(value) {
            val props = overlayProps()
            if (props.showNativeDragHandle != value) {
                props.showNativeDragHandle = value
                markPropertyDirty(BirchPropFlags.OVERLAY_CONFIG)
            }
        }

    public var offsetX: Dp
        get() = (_extra as? OverlayProps)?.offsetX ?: Dp.Zero
        set(value) {
            val props = overlayProps()
            if (props.offsetX != value) {
                props.offsetX = value
                markPropertyDirty(BirchPropFlags.OVERLAY_CONFIG)
            }
        }

    public var offsetY: Dp
        get() = (_extra as? OverlayProps)?.offsetY ?: Dp.Zero
        set(value) {
            val props = overlayProps()
            if (props.offsetY != value) {
                props.offsetY = value
                markPropertyDirty(BirchPropFlags.OVERLAY_CONFIG)
            }
        }

    public var focusable: Boolean
        get() = (_extra as? OverlayProps)?.focusable ?: true
        set(value) {
            val props = overlayProps()
            if (props.focusable != value) {
                props.focusable = value
                markPropertyDirty(BirchPropFlags.OVERLAY_CONFIG)
            }
        }

    // --- DevTools counters ---

    internal var propertyUpdates: Int = 0
    internal var insertions: Int = 0
    internal var removals: Int = 0
    internal var childMoves: Int = 0

    // --- Tree access ---

    public val children: List<BirchNode> get() = _children
    public val childCount: Int get() = _children.size
    public fun childAt(index: Int): BirchNode = _children[index]

    // --- Lifecycle & mutation hooks (delegate to peer) ---

    public open fun onInserted() {
        peer?.onInserted(this)
    }

    public open fun onRemoved() {
        peer?.onRemoved(this)
    }

    public open fun onChildInserted(index: Int, child: BirchNode) {
        peer?.onChildInserted(this, index, child)
    }

    public open fun onChildrenRemoved(index: Int, count: Int, removed: List<BirchNode>) {
        peer?.onChildrenRemoved(this, index, count, removed)
    }

    public open fun onChildrenMoved(from: Int, to: Int, count: Int) {
        peer?.onChildrenMoved(this, from, to, count)
    }

    public open fun onUpdated(changedMask: Int = BirchPropFlags.ALL) {
        peer?.onUpdated(this, changedMask)
    }

    public open fun onChildUpdated(child: BirchNode, changedMask: Int = BirchPropFlags.ALL) {
        peer?.onChildUpdated(this, child, changedMask)
    }

    public override fun onReuse() {
        peer?.onReuse(this)
    }

    public override fun onDeactivate() {
        peer?.onDeactivate(this)
    }

    internal open fun visitStatsChildren(visit: (BirchNode) -> Unit) {
        _children.forEach(visit)
    }

    protected fun markPropertyDirty(flag: Int) {
        propertyUpdates++
        val activeApplier = applier
        if (activeApplier != null && activeApplier.applyingChanges) {
            if (isAttached) {
                if (dirtyMask == 0) activeApplier.markDirty(this)
                dirtyMask = dirtyMask or flag
            }
            return
        }
        onUpdated(flag)
        parent?.onChildUpdated(this, flag)
    }

    private fun propagateAttachment(activeApplier: BirchApplier?, attached: Boolean) {
        if (activeApplier != null) {
            applier = activeApplier
        }
        isAttached = attached
        removalDelivered = false
        for (child in _children) {
            child.propagateAttachment(activeApplier, attached)
        }
    }

    internal fun insertChildAt(index: Int, child: BirchNode) {
        require(child !== this) { "Cannot insert node into itself" }
        require(child.parent == null) { "Node is already attached to a parent" }
        require(index in 0.._children.size) {
            "Insert index $index out of bounds for size ${_children.size}"
        }
        child.parent = this
        child.detachedOwner?.forgetDetached(child)
        child.detachedOwner = null
        child.propagateAttachment(applier, isAttached)
        _children.add(index, child)
        child.insertions++
        child.onInserted()
        onChildInserted(index, child)
    }

    internal fun removeChildrenAt(index: Int, count: Int) {
        removeChildrenAt(index, count, dispose = true)
    }

    internal fun detachChildrenForComposition(index: Int, count: Int) {
        removeChildrenAt(index, count, dispose = false)
    }

    private fun removeChildrenAt(index: Int, count: Int, dispose: Boolean) {
        require(count >= 0) { "Remove count must be >= 0, got $count" }
        if (count == 0) return
        require(index >= 0 && index + count <= _children.size) {
            "Remove range [$index, ${index + count}) out of bounds for size ${_children.size}"
        }
        val removed = _children.subList(index, index + count).toList()
        _children.subList(index, index + count).clear()
        for (child in removed) {
            child.parent = null
            if (!dispose) {
                child.markDetachedFromComposition()
                val owner = applier?.root as? BirchRootNode
                child.detachedOwner = owner
                owner?.retainDetached(child)
            }
        }
        val failures = CleanupFailureCollector()
        failures.attempt { onChildrenRemoved(index, count, removed) }
        if (dispose) {
            for (child in removed) {
                failures.attempt { child.notifySubtreeRemoved() }
            }
        }
        failures.throwIfAny()
    }

    private fun markDetachedFromComposition() {
        isAttached = false
        applier = null
        dirtyMask = 0
        for (child in _children) {
            child.markDetachedFromComposition()
        }
    }

    internal fun moveChildren(from: Int, to: Int, count: Int) {
        require(count >= 0) { "Move count must be >= 0, got $count" }
        if (count == 0) return
        require(from >= 0 && from + count <= _children.size) {
            "Move source [$from, ${from + count}) out of bounds for size ${_children.size}"
        }
        require(to in 0.._children.size) {
            "Move destination $to out of bounds for size ${_children.size}"
        }
        require(to <= from || to >= from + count) {
            "Move destination $to overlaps source range [$from, ${from + count})"
        }
        if (to == from) return
        val dest = if (from > to) to else to - count
        if (dest == from) return
        val moved = _children.subList(from, from + count).toList()
        _children.subList(from, from + count).clear()
        _children.addAll(dest, moved)
        for (child in moved) child.childMoves++
        onChildrenMoved(from, dest, count)
    }

    internal fun clearChildren() {
        removeChildrenAt(0, _children.size)
    }

    public override fun onRelease() {
        if (this is BirchRootNode && parent == null && applier?.root === this) return
        val currentParent = parent
        detachedOwner?.forgetDetached(this)
        detachedOwner = null
        val failures = CleanupFailureCollector()
        if (currentParent != null) {
            val siblings = currentParent._children
            val index = if (siblings.lastOrNull() === this) {
                siblings.lastIndex
            } else {
                siblings.indexOfFirst { it === this }
            }
            parent = null
            if (index >= 0) {
                siblings.removeAt(index)
                failures.attempt { currentParent.onChildrenRemoved(index, 1, listOf(this)) }
            }
        }
        failures.attempt { notifySubtreeRemoved() }
        failures.throwIfAny()
    }

    private fun notifySubtreeRemoved() {
        if (removalDelivered) return
        val failures = CleanupFailureCollector()
        while (_children.isNotEmpty()) {
            val descendant = _children.removeAt(_children.lastIndex)
            descendant.parent = null
            failures.attempt { descendant.notifySubtreeRemoved() }
        }
        isAttached = false
        applier = null
        dirtyMask = 0
        removalDelivered = true
        removals++
        failures.attempt { onRemoved() }
        failures.throwIfAny()
    }
}

/**
 * Root of every Birch tree; created by [WidgetFactory.createRoot].
 */
public open class BirchRootNode(peer: BirchPeer? = null) : BirchNode(BirchNodeKind.Root, peer) {
    private val detachedSubtrees = LinkedHashSet<BirchNode>()

    internal fun retainDetached(node: BirchNode) { detachedSubtrees += node }
    internal fun forgetDetached(node: BirchNode) { detachedSubtrees -= node }

    init {
        isAttached = true
    }

    /** Hook fired at the end of an apply pass ([BirchApplier.onEndChanges]). */
    public open fun onChangesApplied() {
        peer?.onChangesApplied(this)
    }

    internal fun drainDetachedSubtrees() {
        val failures = CleanupFailureCollector()
        val snapshot = detachedSubtrees.toList()
        detachedSubtrees.clear()
        for (node in snapshot) failures.attempt { node.onRelease() }
        failures.throwIfAny()
    }

    internal fun clearChildrenAndDetached() {
        val failures = CleanupFailureCollector()
        failures.attempt { clearChildren() }
        failures.attempt { drainDetachedSubtrees() }
        failures.throwIfAny()
    }
}

/** Per-child overlay anchor ([dev.babananick.birch.core.widgets.BoxScope.align]); null = use the Box's default. */
public fun BirchNode.alignOf(): Alignment2D? = resolvedModifier.alignment

/** Main-axis grow weight from [dev.babananick.birch.core.ui.GrowElement]; 0 = fixed-size child. */
public fun BirchNode.growWeight(): Float = resolvedModifier.growWeight
