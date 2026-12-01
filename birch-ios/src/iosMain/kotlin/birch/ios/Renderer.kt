@file:OptIn(
    kotlinx.cinterop.ExperimentalForeignApi::class,
    kotlin.experimental.ExperimentalNativeApi::class,
)

package birch.ios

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
import birch.core.BirchStackNode
import birch.core.BirchSwitchNode
import birch.core.BirchTextNode
import birch.core.WidgetFactory
import birch.core.alignOf
import birch.core.growWeight
import birch.core.lazy.BirchLazyListNode
import birch.core.lazy.BirchLazySlotNode
import birch.core.lazy.LazyItemSlot
import birch.core.lazy.LazyListState
import birch.core.lazy.LazyScrollDriver
import birch.core.lazy.LazyViewportWindow
import birch.core.style.Paint
import birch.core.style.StyleSpec
import birch.core.ui.Alignment
import birch.core.ui.Arrangement
import birch.core.ui.Color
import birch.core.ui.Dp
import birch.core.ui.FontWeight
import birch.core.ui.Orientation
import birch.core.ui.Padding
import birch.core.ui.PaddingElement
import birch.core.ui.SafeAreaElement
import birch.core.ui.ScaleElement
import birch.core.ui.SizeElement
import birch.core.ui.TextAlign
import birch.core.ui.TextStyle
import birch.core.ui.elements
import birch.core.ui.horizontalRank
import birch.core.ui.verticalRank
import kotlinx.cinterop.ObjCAction
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGAffineTransformMakeScale
import platform.CoreGraphics.CGFloat
import platform.CoreGraphics.CGPointMake
import platform.CoreGraphics.CGRect
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.UIKit.NSLayoutAttributeHeight
import platform.UIKit.NSLayoutAttributeWidth
import platform.UIKit.NSLayoutConstraint
import platform.UIKit.UIButton
import platform.UIKit.UIButtonTypeSystem
import platform.UIKit.UIColor
import platform.UIKit.UIControlEventTouchUpInside
import platform.UIKit.UIControlEventValueChanged
import platform.UIKit.UIControlStateNormal
import platform.UIKit.UIEdgeInsetsMake
import platform.UIKit.UIFont
import platform.UIKit.UIFontWeightBlack
import platform.UIKit.UIFontWeightBold
import platform.UIKit.UIFontWeightHeavy
import platform.UIKit.UIFontWeightLight
import platform.UIKit.UIFontWeightMedium
import platform.UIKit.UIFontWeightRegular
import platform.UIKit.UIFontWeightSemibold
import platform.UIKit.UIFontWeightThin
import platform.UIKit.UIFontWeightUltraLight
import platform.UIKit.UIImage
import platform.UIKit.UIImageSymbolConfiguration
import platform.UIKit.UILabel
import platform.UIKit.UILayoutConstraintAxisHorizontal
import platform.UIKit.UILayoutConstraintAxisVertical
import platform.UIKit.UILayoutPriorityDefaultLow
import platform.UIKit.UIScrollView
import platform.UIKit.UIScrollViewDelegateProtocol
import platform.UIKit.UIStackView
import platform.UIKit.UIStackViewAlignmentBottom
import platform.UIKit.UIStackViewAlignmentCenter
import platform.UIKit.UIStackViewAlignmentFill
import platform.UIKit.UIStackViewAlignmentLeading
import platform.UIKit.UIStackViewAlignmentTop
import platform.UIKit.UIStackViewAlignmentTrailing
import platform.UIKit.UIStackViewDistributionEqualSpacing
import platform.UIKit.UIStackViewDistributionFill
import platform.UIKit.UISwitch
import platform.UIKit.UITextAlignment
import platform.UIKit.UITextAlignmentCenter
import platform.UIKit.UITextAlignmentLeft
import platform.UIKit.UITextAlignmentRight
import platform.UIKit.UIView
import platform.UIKit.labelColor
import platform.UIKit.secondaryLabelColor
import platform.UIKit.systemBlueColor
import platform.darwin.NSObject
import platform.objc.sel_registerName
import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.ref.WeakReference

// Paint / text mapping (Birch -> UIKit)

internal fun Color.toUIColor(): UIColor = UIColor(
    red = red.toDouble(),
    green = green.toDouble(),
    blue = blue.toDouble(),
    alpha = alpha.toDouble(),
)

internal fun FontWeight.uiKitWeight(): CGFloat = when (this) {
    FontWeight.Thin -> UIFontWeightThin
    FontWeight.ExtraLight -> UIFontWeightUltraLight
    FontWeight.Light -> UIFontWeightLight
    FontWeight.Normal -> UIFontWeightRegular
    FontWeight.Medium -> UIFontWeightMedium
    FontWeight.SemiBold -> UIFontWeightSemibold
    FontWeight.Bold -> UIFontWeightBold
    FontWeight.ExtraBold -> UIFontWeightHeavy
    FontWeight.Black -> UIFontWeightBlack
}

internal fun uiFont(style: TextStyle): UIFont =
    UIFont.systemFontOfSize(
        if (style.fontSize.isSpecified) style.fontSize.value.toDouble() else 17.0,
        (style.fontWeight ?: FontWeight.Normal).uiKitWeight(),
    )

internal fun TextAlign.uiKitAlignment(): UITextAlignment = when (this) {
    TextAlign.Start -> UITextAlignmentLeft
    TextAlign.Center -> UITextAlignmentCenter
    TextAlign.End -> UITextAlignmentRight
}

// Structural lookups

internal fun BirchNode.paddingOf(): Padding? {
    var left = 0f
    var top = 0f
    var right = 0f
    var bottom = 0f
    var found = false
    for (el in modifier.elements()) {
        if (el is PaddingElement) {
            left += el.padding.left.value
            top += el.padding.top.value
            right += el.padding.right.value
            bottom += el.padding.bottom.value
            found = true
        }
    }
    return if (found) Padding(Dp(left), Dp(top), Dp(right), Dp(bottom)) else null
}

internal fun BirchNode.sizeOf(): SizeElement? {
    var width = Dp.Unspecified
    var height = Dp.Unspecified
    var found = false
    for (el in modifier.elements()) {
        if (el is SizeElement) {
            if (el.width.isSpecified) {
                width = el.width
                found = true
            }
            if (el.height.isSpecified) {
                height = el.height
                found = true
            }
        }
    }
    return if (found) SizeElement(width, height) else null
}

private fun flattenGradient(colors: List<Color>): Color {
    if (colors.size <= 1) return colors.firstOrNull() ?: Color.White
    val first = colors.first()
    val last = colors.last()
    return Color(
        alpha = (first.alpha + last.alpha) / 2f,
        red = (first.red + last.red) / 2f,
        green = (first.green + last.green) / 2f,
        blue = (first.blue + last.blue) / 2f,
    )
}

private fun Float.safeNonNegativeDouble(): Double =
    if (isFinite() && this > 0f) toDouble() else 0.0

private fun Float.safeOpacityDouble(): Double =
    if (isFinite()) coerceIn(0f, 1f).toDouble() else 1.0

/** Paints [view] from [spec]. Glass is a translucent scrim in v1 (UIGlassEffect in v2). */
internal fun applyStyle(view: UIView, spec: StyleSpec) {
    when (val paint = spec.background) {
        is Paint.Solid -> view.backgroundColor = paint.color.toUIColor()
        is Paint.Gradient -> view.backgroundColor = flattenGradient(paint.colors).toUIColor()
        is Paint.Glass -> view.backgroundColor = Color.White.copy(alpha = 0.35f).toUIColor()
        null -> view.backgroundColor = UIColor.clearColor
    }
    val radiusPx = spec.cornerRadius?.value?.safeNonNegativeDouble() ?: 0.0
    if (radiusPx > 0.0) {
        view.layer.cornerRadius = radiusPx
        view.clipsToBounds = true
    } else {
        view.layer.cornerRadius = 0.0
        view.clipsToBounds = view is UIScrollView
    }
    view.alpha = (spec.opacity ?: 1f).safeOpacityDouble()
    val borderWidthPx = spec.borderWidth?.value?.safeNonNegativeDouble() ?: 0.0
    if (borderWidthPx > 0.0) {
        view.layer.borderWidth = borderWidthPx
        view.layer.borderColor = (spec.borderColor ?: Color.Transparent).toUIColor().CGColor
    } else {
        view.layer.borderWidth = 0.0
        view.layer.borderColor = null
    }
}

internal fun BirchNode.applySizeConstraints() {
    val selfView = (this as UIKitPeer).view
    // Deactivate this view's previous width/height constraints first: Compose may
    // update or remove Modifier.size, or re-insert the same node instance, and
    // Auto Layout cannot satisfy two conflicting constant constraints.
    selfView.constraints.forEach { raw ->
        val c = raw as? NSLayoutConstraint ?: return@forEach
        if (c.firstItem === selfView && c.secondItem == null &&
            (c.firstAttribute == NSLayoutAttributeWidth || c.firstAttribute == NSLayoutAttributeHeight)
        ) {
            c.active = false
        }
    }
    val size = sizeOf() ?: return
    selfView.translatesAutoresizingMaskIntoConstraints = false
    size.width.takeIf { it.isSpecified }?.let {
        selfView.widthAnchor.constraintEqualToConstant(it.value.safeNonNegativeDouble()).active = true
    }
    size.height.takeIf { it.isSpecified }?.let {
        selfView.heightAnchor.constraintEqualToConstant(it.value.safeNonNegativeDouble()).active = true
    }
}

/**
 * Syncs `layoutMargins` and `insetsLayoutMarginsFromSafeArea` from [PaddingElement]
 * and [SafeAreaElement], resetting margins to zero when neither is present.
 */
internal fun BirchNode.applyMarginsAndSafeArea(view: UIView) {
    val pad = paddingOf()
    val safeElements = modifier.elements().filterIsInstance<SafeAreaElement>()
    val hasSafe = safeElements.isNotEmpty()
    val safeTop = safeElements.any { it.top }
    val safeBottom = safeElements.any { it.bottom }
    val safeLeft = safeElements.any { it.start }
    val safeRight = safeElements.any { it.end }

    view.insetsLayoutMarginsFromSafeArea = hasSafe
    val padT = (pad?.top?.value ?: 0f).safeNonNegativeDouble()
    val padL = (pad?.left?.value ?: 0f).safeNonNegativeDouble()
    val padB = (pad?.bottom?.value ?: 0f).safeNonNegativeDouble()
    val padR = (pad?.right?.value ?: 0f).safeNonNegativeDouble()

    if (hasSafe) {
        view.safeAreaInsets.useContents {
            view.layoutMargins = UIEdgeInsetsMake(
                top = padT + if (safeTop) top else 0.0,
                left = padL + if (safeLeft) left else 0.0,
                bottom = padB + if (safeBottom) bottom else 0.0,
                right = padR + if (safeRight) right else 0.0,
            )
        }
    } else {
        view.layoutMargins = UIEdgeInsetsMake(top = padT, left = padL, bottom = padB, right = padR)
    }
}

internal fun applyScale(view: UIView, node: BirchNode) {
    val scale = node.modifier.elements().filterIsInstance<ScaleElement>().lastOrNull()
    val sx = scale?.scaleX?.takeIf { it.isFinite() && it > 0f }?.toDouble() ?: 1.0
    val sy = scale?.scaleY?.takeIf { it.isFinite() && it > 0f }?.toDouble() ?: 1.0
    // UIView.transform already pivots around layer.anchorPoint = (0.5, 0.5) (view center).
    view.transform = CGAffineTransformMakeScale(sx, sy)
}

// Peer nodes

internal class IosLifecycleState {
    var isDisposed: Boolean = false
        private set

    fun dispose(onDispose: (() -> Unit)? = null) {
        if (isDisposed) return
        isDisposed = true
        onDispose?.invoke()
    }
}

internal interface UIKitPeer {
    val view: UIView
    val isDisposed: Boolean
    fun disposePeer()
}

internal fun BirchNode.peerView(): UIView = (this as UIKitPeer).view

private fun syncStackChild(child: BirchNode) {
    val childView = child.peerView()
    applyStyle(childView, child.style)
    child.applySizeConstraints()
    applyScale(childView, child)
    // Grow = fill free space via low content hugging (v1 approximation); restore
    // default low hugging priority when grow is removed.
    val priority = if (child.growWeight() > 0f) 1f else UILayoutPriorityDefaultLow
    childView.setContentHuggingPriority(priority, forAxis = UILayoutConstraintAxisHorizontal)
    childView.setContentHuggingPriority(priority, forAxis = UILayoutConstraintAxisVertical)
}

private fun stackInsert(stack: UIStackView, child: BirchNode, index: Int) {
    syncStackChild(child)
    stack.insertArrangedSubview(child.peerView(), index.toULong())
}

private fun stackRemove(stack: UIStackView, index: Int, count: Int) {
    val removed = stack.arrangedSubviews.drop(index).take(count).toList()
    for (v in removed) {
        stack.removeArrangedSubview(v as UIView)
        // removeArrangedSubview only detaches the view from stack management —
        // without removeFromSuperview it lingers as an unmanaged subview.
        v.removeFromSuperview()
    }
}

private fun stackMove(stack: UIStackView, from: Int, to: Int, count: Int) {
    val moved = stack.arrangedSubviews.drop(from).take(count).toList()
    for (v in moved) stack.removeArrangedSubview(v as UIView)
    moved.forEachIndexed { offset, v ->
        stack.insertArrangedSubview(v as UIView, (to + offset).toULong())
    }
}

/** Root node: a vertical stack exposed as the host view. */
private class SafeAreaObservingStackView(
    var onInsetsChanged: (() -> Unit)? = null,
) : UIStackView(frame = kotlinx.cinterop.cValue<CGRect> {}) {
    override fun didMoveToWindow() {
        super.didMoveToWindow()
        onInsetsChanged?.invoke()
    }

    override fun safeAreaInsetsDidChange() {
        super.safeAreaInsetsDidChange()
        onInsetsChanged?.invoke()
    }
}

internal class UIKitRootNode : BirchRootNode(), UIKitPeer {
    private val lifecycle = IosLifecycleState()
    private val stackView = SafeAreaObservingStackView().apply {
        axis = UILayoutConstraintAxisVertical
        layoutMarginsRelativeArrangement = true
    }
    override val view: UIStackView get() = stackView
    override val isDisposed: Boolean get() = lifecycle.isDisposed

    init {
        val weakSelf = WeakReference(this)
        stackView.onInsetsChanged = {
            weakSelf.get()?.let { it.resyncSafeAreas(it) }
        }
    }

    private fun resyncSafeAreas(node: BirchNode) {
        if (node is UIKitPeer && node.modifier.elements().any { it is SafeAreaElement }) {
            node.applyMarginsAndSafeArea(node.view)
        }
        for (child in node.children) {
            resyncSafeAreas(child)
        }
    }

    override fun onChildInserted(index: Int, child: BirchNode) = stackInsert(view, child, index)
    override fun onChildUpdated(child: BirchNode) = syncStackChild(child)
    override fun onChildrenRemoved(index: Int, count: Int) = stackRemove(view, index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = stackMove(view, from, to, count)

    override fun disposePeer() = lifecycle.dispose {
        stackView.onInsetsChanged = null
    }

    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}

/** Shared sync; every stack-backed container calls these from its Birch hooks. */
private fun BirchNode.stackSync(stack: UIStackView) {
    applyMarginsAndSafeArea(stack)
    applyArrangement(this, stack)
    applyStackAlignment(this, stack)
    applyStyle(stack, style)
    applySizeConstraints()
    applyScale(stack, this)
}

/**
 * Maps a Row/Column cross-axis alignment onto UIStackView.alignment.
 * Arrangement-level `SpacedBy.alignment` overrides the container's alignment.
 */
private fun applyStackAlignment(node: BirchNode, stack: UIStackView) {
    val stackNode = node as? BirchStackNode ?: return
    val vertical = node is BirchColumnNode || node is BirchScrollNode
    val alignment = (stackNode.arrangement as? Arrangement.SpacedBy)?.alignment ?: stackNode.alignment
    stack.alignment = if (vertical) {
        when (alignment) {
            Alignment.Fill -> UIStackViewAlignmentFill
            Alignment.Start -> UIStackViewAlignmentLeading
            Alignment.Center -> UIStackViewAlignmentCenter
            Alignment.End -> UIStackViewAlignmentTrailing
        }
    } else {
        when (alignment) {
            Alignment.Fill -> UIStackViewAlignmentFill
            Alignment.Start -> UIStackViewAlignmentTop
            Alignment.Center -> UIStackViewAlignmentCenter
            Alignment.End -> UIStackViewAlignmentBottom
        }
    }
}

/**
 * Maps a Row/Column arrangement onto UIStackView.
 *
 * Documented approximations (see ROADMAP B3): UIStackView has no SpaceAround or
 * SpaceEvenly distributions — they degrade to `.equalSpacing`; `Start`/`End`/
 * `Center` packing is a no-op on an unstretched stack (`.fill` + spacing 0).
 * `SpacedBy` maps 1:1 to `stack.spacing`.
 */
private fun applyArrangement(node: BirchNode, stack: UIStackView) {
    val stackNode = node as? BirchStackNode ?: return
    when (val arrangement = stackNode.arrangement) {
        is Arrangement.SpacedBy -> {
            stack.spacing = arrangement.space.value.toDouble()
            stack.distribution = UIStackViewDistributionFill
        }
        is Arrangement.SpaceBetween, is Arrangement.SpaceAround, is Arrangement.SpaceEvenly -> {
            stack.spacing = 0.0
            stack.distribution = UIStackViewDistributionEqualSpacing
        }
        is Arrangement.Start, is Arrangement.End, is Arrangement.Center -> {
            stack.spacing = 0.0
            stack.distribution = UIStackViewDistributionFill
        }
    }
}

private fun stackOf(vertical: Boolean): UIStackView = UIStackView().apply {
    axis = if (vertical) UILayoutConstraintAxisVertical
    else UILayoutConstraintAxisHorizontal
    layoutMarginsRelativeArrangement = true
}

internal class UIKitColumnNode : BirchColumnNode(), UIKitPeer {
    private val lifecycle = IosLifecycleState()
    private val stack: UIStackView = stackOf(vertical = true)
    override val view: UIView get() = stack
    override val isDisposed: Boolean get() = lifecycle.isDisposed

    override fun onInserted() = stackSync(stack)
    override fun onUpdated() = stackSync(stack)
    override fun onChildInserted(index: Int, child: BirchNode) = stackInsert(stack, child, index)
    override fun onChildUpdated(child: BirchNode) = syncStackChild(child)
    override fun onChildrenRemoved(index: Int, count: Int) = stackRemove(stack, index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = stackMove(stack, from, to, count)
    override fun disposePeer() = lifecycle.dispose()
    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}

/**
 * Flow row. `UIStackView` cannot wrap, so this renders as a horizontal stack;
 * `crossAxisSpacing` is accepted for API parity and applies on wrapping renderers.
 */
internal class UIKitFlowRowNode : BirchFlowRowNode(), UIKitPeer {
    private val lifecycle = IosLifecycleState()
    private val stack: UIStackView = stackOf(vertical = false)
    override val view: UIView get() = stack
    override val isDisposed: Boolean get() = lifecycle.isDisposed

    override fun onInserted() = stackSync(stack)
    override fun onUpdated() = stackSync(stack)
    override fun onChildInserted(index: Int, child: BirchNode) = stackInsert(stack, child, index)
    override fun onChildUpdated(child: BirchNode) = syncStackChild(child)
    override fun onChildrenRemoved(index: Int, count: Int) = stackRemove(stack, index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = stackMove(stack, from, to, count)
    override fun disposePeer() = lifecycle.dispose()
    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}

/**
 * Flow column. `UIStackView` cannot wrap, so this renders as a vertical stack;
 * `crossAxisSpacing` is accepted for API parity and applies on wrapping renderers.
 */
internal class UIKitFlowColumnNode : BirchFlowColumnNode(), UIKitPeer {
    private val lifecycle = IosLifecycleState()
    private val stack: UIStackView = stackOf(vertical = true)
    override val view: UIView get() = stack
    override val isDisposed: Boolean get() = lifecycle.isDisposed

    override fun onInserted() = stackSync(stack)
    override fun onUpdated() = stackSync(stack)
    override fun onChildInserted(index: Int, child: BirchNode) = stackInsert(stack, child, index)
    override fun onChildUpdated(child: BirchNode) = syncStackChild(child)
    override fun onChildrenRemoved(index: Int, count: Int) = stackRemove(stack, index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = stackMove(stack, from, to, count)
    override fun disposePeer() = lifecycle.dispose()
    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}

/** Vertical scrolling container backed by a native `UIScrollView`. */
internal class UIKitScrollNode : BirchScrollNode(), UIKitPeer {
    private val lifecycle = IosLifecycleState()
    private val scrollView = UIScrollView(frame = kotlinx.cinterop.cValue<CGRect> {}).apply {
        clipsToBounds = true
        alwaysBounceVertical = true
    }
    private val stack: UIStackView = stackOf(vertical = true)
    override val view: UIView get() = scrollView
    override val isDisposed: Boolean get() = lifecycle.isDisposed

    init {
        scrollView.addSubview(stack)
    }

    private fun sync() {
        stackSync(scrollView)
        scrollView.clipsToBounds = true
        syncContentSize()
    }

    private fun syncContentSize() {
        stack.intrinsicContentSize.useContents {
            stack.setFrame(CGRectMake(0.0, 0.0, width, height))
            scrollView.setContentSize(CGSizeMake(width, height))
        }
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()
    override fun onChildInserted(index: Int, child: BirchNode) {
        stackInsert(stack, child, index)
        syncContentSize()
    }
    override fun onChildUpdated(child: BirchNode) {
        syncStackChild(child)
        syncContentSize()
    }
    override fun onChildrenRemoved(index: Int, count: Int) {
        stackRemove(stack, index, count)
        syncContentSize()
    }
    override fun onChildrenMoved(from: Int, to: Int, count: Int) {
        stackMove(stack, from, to, count)
        syncContentSize()
    }
    override fun disposePeer() = lifecycle.dispose()
    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}

internal class UIKitLazySlotNode(
    private val onContentChanged: () -> Unit,
) : BirchLazySlotNode(), UIKitPeer {
    private val lifecycle = IosLifecycleState()
    internal val stack: UIStackView = stackOf(vertical = true).apply {
        layoutMarginsRelativeArrangement = false
        translatesAutoresizingMaskIntoConstraints = true
    }
    override val view: UIView get() = stack
    override val isDisposed: Boolean get() = lifecycle.isDisposed

    override fun onSlotContentChanged() = onContentChanged()

    override fun onChildInserted(index: Int, child: BirchNode) {
        stackInsert(stack, child, index)
        super.onChildInserted(index, child)
    }

    override fun onChildUpdated(child: BirchNode) {
        syncStackChild(child)
        super.onChildUpdated(child)
    }

    override fun onChildrenRemoved(index: Int, count: Int) {
        stackRemove(stack, index, count)
        super.onChildrenRemoved(index, count)
    }

    override fun onChildrenMoved(from: Int, to: Int, count: Int) {
        stackMove(stack, from, to, count)
        super.onChildrenMoved(from, to, count)
    }

    override fun disposePeer() = lifecycle.dispose()
    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}

private class BirchLazyScrollView(
    var onLayout: (() -> Unit)? = null,
) : UIScrollView(frame = kotlinx.cinterop.cValue<CGRect> {}) {
    override fun layoutSubviews() {
        super.layoutSubviews()
        onLayout?.invoke()
    }
}

internal class UIKitLazyListNode : BirchLazyListNode(), UIKitPeer {
    private val lifecycle = IosLifecycleState()
    private val contentView = UIView()
    private val scrollView = BirchLazyScrollView()

    @Suppress("CONFLICTING_OVERLOADS")
    private inner class ScrollDelegate : NSObject(), UIScrollViewDelegateProtocol {
        override fun scrollViewDidScroll(scrollView: UIScrollView) {
            if (!disposed && !applyingProgrammaticScroll) {
                val raw = scrollView.contentOffset.useContents {
                    if (orientation == Orientation.Vertical) y.toFloat() else x.toFloat()
                }
                viewport.setScrollOffset(raw)
                bindAndLayout()
            }
        }
    }

    private val scrollDelegate = ScrollDelegate()
    internal val viewport = LazyViewportWindow()
    private var scrollDriver: LazyScrollDriver? = null
    private var attachedState: LazyListState? = null
    private var disposed = false
    private var applyingProgrammaticScroll = false
    private var lastViewportW = -1.0
    private var lastViewportH = -1.0

    override val view: UIView get() = scrollView
    override val isDisposed: Boolean get() = lifecycle.isDisposed

    init {
        val weakSelf = WeakReference(this)
        scrollView.onLayout = { weakSelf.get()?.onViewportLayoutChanged() }
        scrollView.addSubview(contentView)
        scrollView.delegate = scrollDelegate
    }

    override fun createSlotNode(): BirchLazySlotNode = UIKitLazySlotNode {
        if (!disposed) {
            bindAndLayout()
        }
    }

    override fun onSlotAttached(slot: LazyItemSlot) {
        val slotView = (slot.root as UIKitLazySlotNode).view
        if (slotView.superview !== contentView) {
            contentView.addSubview(slotView)
        }
    }

    override fun onSlotDetached(slot: LazyItemSlot) {
        (slot.root as UIKitLazySlotNode).view.removeFromSuperview()
    }

    override fun onSlotDisposed(slot: LazyItemSlot) {
        (slot.root as? UIKitLazySlotNode)?.disposePeer()
    }

    override fun onInserted() = syncContainer()
    override fun onUpdated() = syncContainer()

    override fun onCommitted() {
        if (disposed) return
        syncContainer()
        configureViewport()
        ensureDriverBound()
        bindAndLayout()
    }

    override fun onStateUnbound(previous: LazyListState) {
        if (attachedState === previous) {
            scrollDriver?.let { previous.detachDriver(it) }
            attachedState = null
            scrollDriver = null
        }
    }

    override fun disposePeer() = lifecycle.dispose {
        disposed = true
        scrollView.onLayout = null
        scrollView.delegate = null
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

    private fun onViewportLayoutChanged() {
        if (disposed) return
        val (w, h) = scrollView.bounds.useContents { size.width to size.height }
        if (w != lastViewportW || h != lastViewportH) {
            lastViewportW = w
            lastViewportH = h
            configureViewport()
            bindAndLayout()
        }
    }

    private fun syncContainer() {
        applyStyle(scrollView, style)
        applySizeConstraints()
        applyScale(scrollView, this)
        applyMarginsAndSafeArea(scrollView)
        scrollView.alwaysBounceVertical = orientation == Orientation.Vertical
        scrollView.alwaysBounceHorizontal = orientation == Orientation.Horizontal
    }

    private fun ensureDriverBound() {
        val targetState = state
        if (attachedState === targetState) return
        attachedState?.let { prev -> scrollDriver?.let { prev.detachDriver(it) } }
        attachedState = null
        scrollDriver = null
        if (targetState != null) {
            val driver = viewport.createScrollDriver { appliedOffset ->
                applyScrollViewOffset(appliedOffset)
                bindAndLayout()
            }
            scrollDriver = driver
            attachedState = targetState
            targetState.attachDriver(driver)
        }
    }

    private fun configureViewport() {
        val (vw, vh) = scrollView.bounds.useContents { size.width.toFloat() to size.height.toFloat() }
        val vpMain = if (orientation == Orientation.Vertical) vh else vw
        val gap = (arrangement as? Arrangement.SpacedBy)?.space?.value ?: 0f
        val estimate = if (estimatedItemSize.isSpecified && estimatedItemSize.value > 0f) {
            estimatedItemSize.value
        } else {
            48f
        }
        viewport.configure(
            itemCount = itemProvider.itemCount,
            gap = gap,
            overscan = overscan,
            estimatedItemSize = estimate,
            orientation = orientation,
            viewportSize = vpMain,
            provider = itemProvider,
        )
    }

    private fun bindAndLayout() {
        if (disposed) return
        val isVertical = orientation == Orientation.Vertical
        val (vw, vh) = scrollView.bounds.useContents { size.width.toFloat() to size.height.toFloat() }
        val crossVp = (if (isVertical) vw else vh).coerceAtLeast(1f)
        val effAlign = (arrangement as? Arrangement.SpacedBy)?.alignment ?: alignment

        val range1 = viewport.computeActiveRange()
        bindWindow(range1)

        var scrollDelta = 0f
        fun measureSlots() {
            for (slot in activeSlotsInOrder()) {
                val slotNode = slot.root as UIKitLazySlotNode
                slotNode.stack.axis = if (isVertical) {
                    UILayoutConstraintAxisVertical
                } else {
                    UILayoutConstraintAxisHorizontal
                }
                val target = if (isVertical) CGSizeMake(crossVp.toDouble(), 0.0) else CGSizeMake(0.0, crossVp.toDouble())
                val hPrio = if (isVertical) 1000f else 50f
                val vPrio = if (isVertical) 50f else 1000f
                val measured = slotNode.stack.systemLayoutSizeFittingSize(
                    targetSize = target,
                    withHorizontalFittingPriority = hPrio,
                    verticalFittingPriority = vPrio,
                ).useContents {
                    if (isVertical) height.toFloat() else width.toFloat()
                }
                if (measured > 0f) {
                    scrollDelta += viewport.recordMeasurementAndAnchor(slot.index, measured)
                }
            }
        }

        measureSlots()
        val range2 = viewport.computeActiveRange()
        if (range2 != range1) {
            bindWindow(range2)
            measureSlots()
        }

        if (kotlin.math.abs(scrollDelta) >= 0.5f) {
            applyScrollViewOffset(viewport.scrollOffset)
        }

        val active = activeSlotsInOrder()
        viewport.updateTrackedKeys(active)

        val totalMain = viewport.totalContentSize().toDouble()
        val contentW = if (isVertical) crossVp.toDouble() else totalMain
        val contentH = if (isVertical) totalMain else crossVp.toDouble()
        contentView.setFrame(CGRectMake(0.0, 0.0, contentW, contentH))
        scrollView.setContentSize(CGSizeMake(contentW, contentH))

        for (slot in active) {
            val slotNode = slot.root as UIKitLazySlotNode
            val mainOffset = viewport.offsetOf(slot.index).toDouble()
            val mainSize = viewport.sizeOf(slot.index).toDouble()
            slotNode.stack.alignment = when (effAlign) {
                Alignment.Fill -> UIStackViewAlignmentFill
                Alignment.Start -> if (isVertical) UIStackViewAlignmentLeading else UIStackViewAlignmentTop
                Alignment.Center -> UIStackViewAlignmentCenter
                Alignment.End -> if (isVertical) UIStackViewAlignmentTrailing else UIStackViewAlignmentBottom
            }
            val frame = if (isVertical) {
                CGRectMake(0.0, mainOffset, crossVp.toDouble(), mainSize)
            } else {
                CGRectMake(mainOffset, 0.0, mainSize, crossVp.toDouble())
            }
            slotNode.stack.setFrame(frame)
            slotNode.stack.layoutIfNeeded()
        }

        val snapshot = viewport.computeLayoutInfo(itemProvider)
        state?.updateLayoutInfo(
            firstVisibleItemIndex = snapshot.firstVisibleIndex,
            firstVisibleItemScrollOffset = snapshot.firstVisibleScrollOffset,
            layoutInfo = snapshot.layoutInfo,
            canScrollBackward = snapshot.canScrollBackward,
            canScrollForward = snapshot.canScrollForward,
        )
    }

    private fun applyScrollViewOffset(offset: Float) {
        applyingProgrammaticScroll = true
        try {
            val point = if (orientation == Orientation.Vertical) {
                CGPointMake(0.0, offset.toDouble())
            } else {
                CGPointMake(offset.toDouble(), 0.0)
            }
            scrollView.setContentOffset(point, animated = false)
        } finally {
            applyingProgrammaticScroll = false
        }
    }
}

internal class UIKitRowNode : BirchRowNode(), UIKitPeer {
    private val lifecycle = IosLifecycleState()
    private val stack: UIStackView = stackOf(vertical = false)
    override val view: UIView get() = stack
    override val isDisposed: Boolean get() = lifecycle.isDisposed

    override fun onInserted() = stackSync(stack)
    override fun onUpdated() = stackSync(stack)
    override fun onChildInserted(index: Int, child: BirchNode) = stackInsert(stack, child, index)
    override fun onChildUpdated(child: BirchNode) = syncStackChild(child)
    override fun onChildrenRemoved(index: Int, count: Int) = stackRemove(stack, index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = stackMove(stack, from, to, count)
    override fun disposePeer() = lifecycle.dispose()
    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}

/**
 * Box is a real overlay container: children are anchored with autolayout
 * constraints per [BirchBoxNode.alignment]; a child with a positive
 * [GrowElement] fills both axes. Container padding insets the anchor edges.
 * Declaration order is the z-order (subview order).
 */
internal class UIKitBoxNode : BirchBoxNode(), UIKitPeer {
    private val lifecycle = IosLifecycleState()
    override val view: UIView = UIView()
    override val isDisposed: Boolean get() = lifecycle.isDisposed

    /** Anchor constraints per child, replaced wholesale on every layout. */
    private val childConstraints = mutableMapOf<BirchNode, List<NSLayoutConstraint>>()

    private fun sync() {
        applyStyle(view, style)
        applySizeConstraints()
        applyScale(view, this)
        applyMarginsAndSafeArea(view)
        layoutChildren()
    }

    private fun layoutChildren() {
        val pad = paddingOf()
        val padL = (pad?.left?.value ?: 0f).toDouble()
        val padT = (pad?.top?.value ?: 0f).toDouble()
        val padR = (pad?.right?.value ?: 0f).toDouble()
        val padB = (pad?.bottom?.value ?: 0f).toDouble()
        val anchor = alignment

        for ((_, old) in childConstraints) old.forEach { it.active = false }
        childConstraints.clear()

        for (child in children) {
            child.applySizeConstraints()
            val v = child.peerView()
            v.translatesAutoresizingMaskIntoConstraints = false
            val fills = child.growWeight() > 0f
            // A child's AlignElement (BoxScope.align) overrides the Box's default anchor.
            val childAnchor = child.alignOf() ?: anchor
            val cons = mutableListOf<NSLayoutConstraint>()
            if (fills) {
                cons += v.leadingAnchor.constraintEqualToAnchor(view.leadingAnchor, constant = padL)
                cons += v.trailingAnchor.constraintEqualToAnchor(view.trailingAnchor, constant = -padR)
                cons += v.topAnchor.constraintEqualToAnchor(view.topAnchor, constant = padT)
                cons += v.bottomAnchor.constraintEqualToAnchor(view.bottomAnchor, constant = -padB)
            } else {
                when (childAnchor.horizontalRank) {
                    0 -> cons += v.leadingAnchor.constraintEqualToAnchor(view.leadingAnchor, constant = padL)
                    1 -> cons += v.centerXAnchor.constraintEqualToAnchor(view.centerXAnchor)
                    else -> cons += v.trailingAnchor.constraintEqualToAnchor(view.trailingAnchor, constant = -padR)
                }
                when (childAnchor.verticalRank) {
                    0 -> cons += v.topAnchor.constraintEqualToAnchor(view.topAnchor, constant = padT)
                    1 -> cons += v.centerYAnchor.constraintEqualToAnchor(view.centerYAnchor)
                    else -> cons += v.bottomAnchor.constraintEqualToAnchor(view.bottomAnchor, constant = -padB)
                }
            }
            childConstraints[child] = cons
            cons.forEach { it.active = true }
        }
        // Declaration order is the z-order.
        for (child in children) view.bringSubviewToFront(child.peerView())
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()
    override fun onChildUpdated(child: BirchNode) = sync()

    override fun onChildInserted(index: Int, child: BirchNode) {
        child.applySizeConstraints()
        view.addSubview(child.peerView())
        sync()
    }

    override fun onChildrenRemoved(index: Int, count: Int) {
        // Fires after the tree mutation: remove every subview that is no longer a
        // child and drop its constraints.
        val kept = children.map { it.peerView() }.toSet()
        for (sub in view.subviews.toList()) {
            if (sub !is UIView || sub in kept) continue
            childConstraints.entries.removeAll { (_, cons) ->
                if (cons.firstOrNull()?.firstItem === sub) {
                    cons.forEach { it.active = false }
                    true
                } else {
                    false
                }
            }
            sub.removeFromSuperview()
        }
    }

    override fun onChildrenMoved(from: Int, to: Int, count: Int) {
        // Only z-order changes; anchors are independent of sibling order.
        for (child in children) view.bringSubviewToFront(child.peerView())
    }

    override fun disposePeer() = lifecycle.dispose {
        for ((_, old) in childConstraints) old.forEach { it.active = false }
        childConstraints.clear()
    }

    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}

internal class UIKitTextNode : BirchTextNode(), UIKitPeer {
    private val lifecycle = IosLifecycleState()
    private val label = UILabel().apply { numberOfLines = 0 }

    override val view: UIView get() = label
    override val isDisposed: Boolean get() = lifecycle.isDisposed

    private fun sync() {
        // Full paint spec first (background, opacity, corner), then the
        // text-specific overrides — matching the other renderers, where a Text
        // node's StyleSpec participates fully instead of only its foreground.
        applyStyle(label, style)
        applySizeConstraints()
        label.text = text
        label.textColor = (style.foreground ?: textStyle.color)?.toUIColor() ?: UIColor.labelColor
        label.font = uiFont(textStyle)
        label.textAlignment = (textStyle.textAlign ?: TextAlign.Start).uiKitAlignment()
        applyScale(label, this)
        applyMarginsAndSafeArea(label)
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()
    override fun disposePeer() = lifecycle.dispose()
    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}

/** Native `UIButton` with arbitrary Birch content in a non-interactive stack. */
internal class UIKitButtonNode : BirchButtonNode(), UIKitPeer {
    private val lifecycle = IosLifecycleState()
    internal val button: UIButton = UIButton.buttonWithType(UIButtonTypeSystem)
    private val contentStack = UIStackView().apply {
        axis = UILayoutConstraintAxisHorizontal
        distribution = UIStackViewDistributionFill
        alignment = UIStackViewAlignmentFill
        layoutMarginsRelativeArrangement = true
        userInteractionEnabled = false
        translatesAutoresizingMaskIntoConstraints = false
    }
    internal val tapSink = TapSink()

    inner class TapSink : NSObject() {
        @ObjCAction
        fun tap() {
            if (!lifecycle.isDisposed && enabled) onClick()
        }
    }

    init {
        button.addSubview(contentStack)
        NSLayoutConstraint.activateConstraints(
            listOf(
                contentStack.leadingAnchor.constraintEqualToAnchor(button.leadingAnchor),
                contentStack.trailingAnchor.constraintEqualToAnchor(button.trailingAnchor),
                contentStack.topAnchor.constraintEqualToAnchor(button.topAnchor),
                contentStack.bottomAnchor.constraintEqualToAnchor(button.bottomAnchor),
            ),
        )
        button.addTarget(
            target = tapSink,
            action = sel_registerName("tap"),
            forControlEvents = UIControlEventTouchUpInside,
        )
    }

    override val view: UIView get() = button
    override val isDisposed: Boolean get() = lifecycle.isDisposed

    private fun sync() {
        button.setTitle("", forState = UIControlStateNormal)
        button.setTitleColor(
            style.foreground?.toUIColor() ?: button.tintColor ?: UIColor.systemBlueColor,
            forState = UIControlStateNormal,
        )
        applyStyle(button, style)
        applySizeConstraints()
        button.setEnabled(enabled)
        applyScale(button, this)
        applyMarginsAndSafeArea(button)
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()
    override fun onChildInserted(index: Int, child: BirchNode) {
        stackInsert(contentStack, child, index)
        sync()
    }
    override fun onChildUpdated(child: BirchNode) {
        syncStackChild(child)
        sync()
    }
    override fun onChildrenRemoved(index: Int, count: Int) {
        stackRemove(contentStack, index, count)
        sync()
    }
    override fun onChildrenMoved(from: Int, to: Int, count: Int) {
        stackMove(contentStack, from, to, count)
        sync()
    }

    override fun disposePeer() = lifecycle.dispose {
        button.removeTarget(
            target = tapSink,
            action = sel_registerName("tap"),
            forControlEvents = UIControlEventTouchUpInside,
        )
        onClick = {}
    }

    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}


/** Native `UIImageView`. */
internal class UIKitImageNode : birch.core.image.BirchImageNode(), UIKitPeer {
    private val lifecycle = IosLifecycleState()
    private val imageView = platform.UIKit.UIImageView()

    override val view: UIView get() = imageView
    override val isDisposed: Boolean get() = lifecycle.isDisposed

    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main)
    private var generation = 0

    private fun sync() {
        if (lifecycle.isDisposed) return
        applyStyle(imageView, style)
        applySizeConstraints()
        imageView.contentMode = contentMode(contentScale)
        // Accessibility
        imageView.isAccessibilityElement = !contentDescription.isNullOrEmpty()
        imageView.accessibilityLabel = contentDescription
        applyScale(imageView, this)
        applyMarginsAndSafeArea(imageView)
        applySource()
    }

    private fun contentMode(scale: birch.core.image.ContentScale): Long = when (scale) {
        birch.core.image.ContentScale.Fit -> platform.UIKit.UIViewContentModeScaleAspectFit
        birch.core.image.ContentScale.Crop -> platform.UIKit.UIViewContentModeScaleAspectFill
        birch.core.image.ContentScale.FillBounds -> platform.UIKit.UIViewContentModeScaleToFill
        birch.core.image.ContentScale.Inside -> platform.UIKit.UIViewContentModeScaleAspectFit
        birch.core.image.ContentScale.None -> platform.UIKit.UIViewContentModeCenter
    }

    private fun applySource() {
        val myGen = ++generation
        when (val src = source) {
            is birch.core.image.ImageSource.LocalFile ->
                imageView.image = platform.UIKit.UIImage(contentsOfFile = src.path)
            is birch.core.image.ImageSource.Bytes ->
                imageView.image = nsDataFromBytes(src.bytes)?.let { platform.UIKit.UIImage(data = it) }
            is birch.core.image.ImageSource.Remote -> {
                scope.launch {
                    try {
                        val bytes = birch.core.image.fetchRemoteImageBytes(src, networkEngine)
                        if (lifecycle.isDisposed || myGen != generation) return@launch
                        imageView.image = nsDataFromBytes(bytes)?.let { platform.UIKit.UIImage(data = it) }
                    } catch (_: Throwable) {
                        if (!lifecycle.isDisposed && myGen == generation) imageView.image = null
                    }
                }
            }
        }
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()
    override fun disposePeer() = lifecycle.dispose {
        generation++
        scope.cancel()
        imageView.image = null
    }
    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}

internal class UIKitSpacerNode : BirchSpacerNode(), UIKitPeer {
    private val lifecycle = IosLifecycleState()
    override val view: UIView = UIView()
    override val isDisposed: Boolean get() = lifecycle.isDisposed

    private fun sync() {
        applyStyle(view, style)
        applySizeConstraints()
        applyScale(view, this)
        applyMarginsAndSafeArea(view)
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()
    override fun disposePeer() = lifecycle.dispose()
    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}

internal class UIKitSwitchNode : BirchSwitchNode(), UIKitPeer {
    private val lifecycle = IosLifecycleState()
    private val uiSwitch = UISwitch()
    private val changeSink = ChangeSink()
    private var syncing = false
    private var hasSynced = false

    inner class ChangeSink : NSObject() {
        @ObjCAction
        fun valueChanged() {
            if (lifecycle.isDisposed || syncing) return
            val next = uiSwitch.isOn()
            syncing = true
            try {
                uiSwitch.setOn(checked, animated = false)
            } finally {
                syncing = false
            }
            if (enabled) {
                onCheckedChange?.invoke(next)
            }
        }
    }

    init {
        uiSwitch.addTarget(
            target = changeSink,
            action = sel_registerName("valueChanged"),
            forControlEvents = UIControlEventValueChanged,
        )
    }

    override val view: UIView get() = uiSwitch
    override val isDisposed: Boolean get() = lifecycle.isDisposed

    private fun sync() {
        if (lifecycle.isDisposed) return
        applyStyle(uiSwitch, style)
        uiSwitch.onTintColor = style.foreground?.toUIColor()
        applySizeConstraints()
        uiSwitch.setEnabled(enabled)
        if (!hasSynced || uiSwitch.isOn() != checked) {
            syncing = true
            try {
                uiSwitch.setOn(checked, animated = hasSynced)
            } finally {
                syncing = false
            }
        }
        hasSynced = true
        applyScale(uiSwitch, this)
        applyMarginsAndSafeArea(uiSwitch)
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()

    override fun disposePeer() = lifecycle.dispose {
        uiSwitch.removeTarget(
            target = changeSink,
            action = sel_registerName("valueChanged"),
            forControlEvents = UIControlEventValueChanged,
        )
        onCheckedChange = null
    }

    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}

private val symbolConfig: UIImageSymbolConfiguration by lazy {
    UIImageSymbolConfiguration.configurationWithPointSize(22.0)
}

internal class UIKitCheckboxNode : BirchCheckboxNode(), UIKitPeer {
    private val lifecycle = IosLifecycleState()
    private val button = UIButton.buttonWithType(UIButtonTypeSystem)
    private val tapSink = TapSink()

    inner class TapSink : NSObject() {
        @ObjCAction
        fun tap() {
            if (!lifecycle.isDisposed && enabled) onCheckedChange?.invoke(!checked)
        }
    }

    init {
        button.addTarget(
            target = tapSink,
            action = sel_registerName("tap"),
            forControlEvents = UIControlEventTouchUpInside,
        )
    }

    override val view: UIView get() = button
    override val isDisposed: Boolean get() = lifecycle.isDisposed

    private fun sync() {
        if (lifecycle.isDisposed) return
        val symbol = if (checked) "checkmark.square.fill" else "square"
        button.setImage(UIImage.systemImageNamed(symbol, withConfiguration = symbolConfig), forState = UIControlStateNormal)
        button.tintColor = if (checked) {
            style.foreground?.toUIColor() ?: UIColor.systemBlueColor
        } else {
            UIColor.secondaryLabelColor
        }
        applyStyle(button, style)
        applySizeConstraints()
        button.setSelected(checked)
        button.setEnabled(enabled)
        applyScale(button, this)
        applyMarginsAndSafeArea(button)
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()

    override fun disposePeer() = lifecycle.dispose {
        button.removeTarget(
            target = tapSink,
            action = sel_registerName("tap"),
            forControlEvents = UIControlEventTouchUpInside,
        )
        onCheckedChange = null
    }

    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}

internal class UIKitRadioButtonNode : BirchRadioButtonNode(), UIKitPeer {
    private val lifecycle = IosLifecycleState()
    private val button = UIButton.buttonWithType(UIButtonTypeSystem)
    private val tapSink = TapSink()

    inner class TapSink : NSObject() {
        @ObjCAction
        fun tap() {
            if (!lifecycle.isDisposed && enabled) onClick?.invoke()
        }
    }

    init {
        button.addTarget(
            target = tapSink,
            action = sel_registerName("tap"),
            forControlEvents = UIControlEventTouchUpInside,
        )
    }

    override val view: UIView get() = button
    override val isDisposed: Boolean get() = lifecycle.isDisposed

    private fun sync() {
        if (lifecycle.isDisposed) return
        val symbol = if (selected) "largecircle.fill.circle" else "circle"
        button.setImage(UIImage.systemImageNamed(symbol, withConfiguration = symbolConfig), forState = UIControlStateNormal)
        button.tintColor = if (selected) {
            style.foreground?.toUIColor() ?: UIColor.systemBlueColor
        } else {
            UIColor.secondaryLabelColor
        }
        applyStyle(button, style)
        applySizeConstraints()
        button.setSelected(selected)
        button.setEnabled(enabled)
        applyScale(button, this)
        applyMarginsAndSafeArea(button)
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()

    override fun disposePeer() = lifecycle.dispose {
        button.removeTarget(
            target = tapSink,
            action = sel_registerName("tap"),
            forControlEvents = UIControlEventTouchUpInside,
        )
        onClick = null
    }

    override fun onRemoved() {
        disposePeer()
        super.onRemoved()
    }
}

internal class UIKitWidgetFactory(
    internal val slotRegistry: UIKitSlotRegistry = UIKitSlotRegistry(),
) : WidgetFactory {
    internal val rootNode = UIKitRootNode()

    override fun root(): BirchRootNode = rootNode
    override fun box(): BirchBoxNode = UIKitBoxNode()
    override fun column(): BirchColumnNode = UIKitColumnNode()
    override fun row(): BirchRowNode = UIKitRowNode()
    override fun scrollColumn(): BirchScrollNode = UIKitScrollNode()
    override fun flowRow(): BirchFlowRowNode = UIKitFlowRowNode()
    override fun flowColumn(): BirchFlowColumnNode = UIKitFlowColumnNode()
    override fun lazyList(): BirchLazyListNode = UIKitLazyListNode()
    override fun text(): BirchTextNode = UIKitTextNode()
    override fun image(): birch.core.image.BirchImageNode = UIKitImageNode()
    override fun button(): BirchButtonNode = UIKitButtonNode()
    override fun switch(): BirchSwitchNode = UIKitSwitchNode()
    override fun checkbox(): BirchCheckboxNode = UIKitCheckboxNode()
    override fun radioButton(): BirchRadioButtonNode = UIKitRadioButtonNode()
    override fun spacer(): BirchSpacerNode = UIKitSpacerNode()
    override fun host(): BirchHostNode = UIKitHostNode(slotRegistry)
}

/**
 * Embedded UIKit root pair returned by [createUIKitEmbeddedRoot] so external
 * integrations (`:birch-compose` `UIKitView`) can drive a [LinkedBirchComposition].
 */
public class UIKitEmbeddedRoot(
    public val factory: WidgetFactory,
    public val view: UIView,
)

/** Creates a fresh [UIKitWidgetFactory] and exposes its root [UIView] for embedding. */
public fun createUIKitEmbeddedRoot(): UIKitEmbeddedRoot {
    val factory = UIKitWidgetFactory()
    return UIKitEmbeddedRoot(factory, factory.rootNode.view)
}

private fun nsDataFromBytes(bytes: ByteArray): platform.Foundation.NSData? {
    if (bytes.isEmpty()) return null
    return kotlinx.cinterop.memScoped {
        val pinned = bytes.pin()
        try {
            platform.Foundation.NSData.create(
                bytes = pinned.addressOf(0),
                length = bytes.size.toULong(),
            )
        } finally {
            pinned.unpin()
        }
    }
}
