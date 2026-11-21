@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package birch.ios

import birch.core.BirchBoxNode
import birch.core.BirchButtonNode
import birch.core.BirchColumnNode
import birch.core.BirchContainerNode
import birch.core.BirchNode
import birch.core.BirchRootNode
import birch.core.BirchRowNode
import birch.core.BirchScrollNode
import birch.core.BirchSpacerNode
import birch.core.BirchStackNode
import birch.core.BirchTextNode
import birch.core.WidgetFactory
import birch.core.alignOf
import birch.core.growWeight
import birch.core.style.Paint
import birch.core.style.StyleSpec
import birch.core.ui.Arrangement
import birch.core.ui.Color
import birch.core.ui.Alignment2D
import birch.core.ui.Alignment
import birch.core.ui.Dp
import birch.core.ui.FontWeight
import birch.core.ui.Padding
import birch.core.ui.PaddingElement
import birch.core.ui.SafeAreaElement
import birch.core.ui.ScaleElement
import birch.core.ui.SizeElement
import birch.core.ui.GrowElement
import birch.core.ui.TextAlign
import birch.core.ui.TextStyle
import birch.core.ui.elements
import birch.core.ui.horizontalRank
import birch.core.ui.verticalRank
import kotlinx.cinterop.ObjCAction
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGAffineTransformMakeTranslation
import platform.CoreGraphics.CGAffineTransformScale
import platform.CoreGraphics.CGAffineTransformTranslate
import platform.CoreGraphics.CGAffineTransformMakeScale
import platform.CoreGraphics.CGFloat
import platform.darwin.NSObject
import platform.UIKit.NSLayoutAttributeHeight
import platform.UIKit.NSLayoutAttributeWidth
import platform.UIKit.NSLayoutConstraint
import platform.UIKit.UIButton
import platform.UIKit.UIButtonType
import platform.UIKit.UIButtonTypeSystem
import platform.UIKit.UIColor
import platform.UIKit.UIControlEventTouchUpInside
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
import platform.UIKit.UILabel
import platform.UIKit.UILayoutConstraintAxis
import platform.UIKit.UILayoutConstraintAxisHorizontal
import platform.UIKit.UILayoutConstraintAxisVertical
import platform.UIKit.UIStackView
import platform.UIKit.UIStackViewAlignment
import platform.UIKit.UIStackViewAlignmentBottom
import platform.UIKit.UIStackViewAlignmentCenter
import platform.UIKit.UIStackViewAlignmentFill
import platform.UIKit.UIStackViewAlignmentLeading
import platform.UIKit.UIStackViewAlignmentTop
import platform.UIKit.UIStackViewAlignmentTrailing
import platform.UIKit.UIStackViewDistribution
import platform.UIKit.UIStackViewDistributionEqualSpacing
import platform.UIKit.UIStackViewDistributionFill
import platform.UIKit.UITextAlignment
import platform.UIKit.UITextAlignmentCenter
import platform.UIKit.UITextAlignmentLeft
import platform.UIKit.UITextAlignmentRight
import platform.UIKit.UIView
import platform.objc.sel_registerName

// ---------------------------------------------------------------------------
// Paint / text mapping (Birch -> UIKit)
// ---------------------------------------------------------------------------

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

// ---------------------------------------------------------------------------
// Structural lookups
// ---------------------------------------------------------------------------

internal fun BirchNode.paddingOf(): Padding? =
    modifier.elements().filterIsInstance<PaddingElement>().firstOrNull()?.padding

internal fun BirchNode.sizeOf(): SizeElement? =
    modifier.elements().filterIsInstance<SizeElement>().firstOrNull()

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

/** Paints [view] from [spec]. Glass is a translucent scrim in v1 (UIGlassEffect in v2). */
internal fun applyStyle(view: UIView, spec: StyleSpec) {
    when (val paint = spec.background) {
        is Paint.Solid -> view.backgroundColor = paint.color.toUIColor()
        is Paint.Gradient -> view.backgroundColor = flattenGradient(paint.colors).toUIColor()
        is Paint.Glass -> view.backgroundColor = Color.White.copy(alpha = 0.35f).toUIColor()
        null -> {}
    }
    spec.cornerRadius?.let {
        view.layer.cornerRadius = it.value.toDouble()
        view.clipsToBounds = true
    }
    spec.opacity?.let { view.alpha = it.toDouble() }
    spec.borderWidth?.takeIf { it.value > 0f }?.let { width ->
        view.layer.borderWidth = width.value.toDouble()
        view.layer.borderColor = (spec.borderColor ?: Color.Transparent).toUIColor().CGColor
    }
}

private fun BirchNode.applySizeConstraints() {
    val size = sizeOf() ?: return
    val selfView = (this as UIKitPeer).view
    selfView.translatesAutoresizingMaskIntoConstraints = false
    // Deactivate this view's previous width/height constraints first: Compose may
    // remove and re-insert the same node instance (keyed moves), and Auto Layout
    // cannot satisfy two conflicting constant constraints.
    selfView.constraints.forEach { raw ->
        val c = raw as? NSLayoutConstraint ?: return@forEach
        if (c.firstItem === selfView && c.secondItem == null &&
            (c.firstAttribute == NSLayoutAttributeWidth || c.firstAttribute == NSLayoutAttributeHeight)
        ) {
            c.active = false
        }
    }
    size.width.takeIf { it.isSpecified }?.let {
        selfView.widthAnchor.constraintEqualToConstant(it.value.toDouble()).active = true
    }
    size.height.takeIf { it.isSpecified }?.let {
        selfView.heightAnchor.constraintEqualToConstant(it.value.toDouble()).active = true
    }
}

/**
 * Modifier.scale: visual-only center-pivot view transform. Layout constraints
 * are untouched — the view keeps its laid-out size and merely paints scaled,
 * matching the web/raylib/Android renderers. Applied at insert time and on
 * every [sync]-style update so animated scales track recompositions.
 */
/**
 * Modifier.safeArea: v1 approximation — makes the view's layout margins track
 * the safe area (`insetsLayoutMarginsFromSafeArea`) and seeds them from the
 * current `safeAreaInsets`. Margins are only correct once the view is in the
 * window and laid out; a re-sync (any property update) refreshes them.
 */
private fun BirchNode.applySafeArea(view: UIView) {
    modifier.elements().filterIsInstance<SafeAreaElement>().firstOrNull() ?: return
    view.insetsLayoutMarginsFromSafeArea = true
    if (paddingOf() == null) {
        val m = view.safeAreaInsets.useContents {
            UIEdgeInsetsMake(top = top, left = left, bottom = bottom, right = right)
        }
        view.layoutMargins = m
    }
}

private fun applyScale(view: UIView, node: BirchNode) {
    val scale = node.modifier.elements().filterIsInstance<ScaleElement>().firstOrNull()
    val sx = (scale?.scaleX ?: 1f).toDouble()
    val sy = (scale?.scaleY ?: 1f).toDouble()
    // Center-pivot scale (matching web CSS `scale` / the raylib matrix):
    // T(c) · S · T(-c). CGAffineTransformMakeScale alone pivots at the origin.
    val cx = view.bounds.useContents { size.width / 2.0 }
    val cy = view.bounds.useContents { size.height / 2.0 }
    view.transform = CGAffineTransformTranslate(
        CGAffineTransformScale(
            CGAffineTransformMakeTranslation(cx, cy),
            sx, sy,
        ),
        -cx, -cy,
    )
}

// ---------------------------------------------------------------------------
// Peer nodes
// ---------------------------------------------------------------------------

internal interface UIKitPeer {
    val view: UIView
}

internal fun BirchNode.peerView(): UIView = (this as UIKitPeer).view

private fun stackInsert(stack: UIStackView, child: BirchNode, index: Int) {
    val childView = child.peerView()
    applyStyle(childView, child.style)
    child.applySizeConstraints()
    applyScale(childView, child)
    // Grow = fill free space via low content hugging (v1 approximation).
    if (child.growWeight() > 0f) {
        childView.setContentHuggingPriority(1f, forAxis = UILayoutConstraintAxisHorizontal)
        childView.setContentHuggingPriority(1f, forAxis = UILayoutConstraintAxisVertical)
    }
    stack.insertArrangedSubview(childView, index.toULong())
}

private fun BirchNode.selfSync(stack: UIStackView) {
    paddingOf()?.let { pad ->
        stack.layoutMargins = UIEdgeInsetsMake(
            top = pad.top.value.toDouble(),
            left = pad.left.value.toDouble(),
            bottom = pad.bottom.value.toDouble(),
            right = pad.right.value.toDouble(),
        )
    }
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
internal class UIKitRootNode : BirchRootNode(), UIKitPeer {
    override val view: UIStackView = UIStackView().apply {
        axis = UILayoutConstraintAxisVertical
        layoutMarginsRelativeArrangement = true
    }

    override fun onChildInserted(index: Int, child: BirchNode) = stackInsert(view, child, index)
    override fun onChildrenRemoved(index: Int, count: Int) = stackRemove(view, index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = stackMove(view, from, to, count)
}

/** Shared sync; every stack-backed container calls these from its Birch hooks. */
private fun BirchNode.stackSync(stack: UIStackView) {
    selfSync(stack)
    applyArrangement(this, stack)
    applyStackAlignment(this, stack)
    applyStyle(stack, style)
    applyScale(stack, this)
    applySafeArea(stack)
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
    private val stack: UIStackView = stackOf(vertical = true)
    override val view: UIView get() = stack

    // Property overrides are unnecessary: birch-core properties are snapshot-backed
    // and fire onUpdated() on every real change, which triggers stackSync() below.

    override fun onInserted() = stackSync(stack)
    override fun onUpdated() = stackSync(stack)
    override fun onChildInserted(index: Int, child: BirchNode) = stackInsert(stack, child, index)
    override fun onChildrenRemoved(index: Int, count: Int) = stackRemove(stack, index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = stackMove(stack, from, to, count)
}

/**
 * Scroll container stub for iOS: rendered as a vertical stack exactly like
 * [UIKitColumnNode] so the full content is laid out.
 * TODO(roadmap v1.2): real scrolling (UIScrollView). Renders full content, no clipping yet.
 */
internal class UIKitScrollNode : BirchScrollNode(), UIKitPeer {
    private val stack: UIStackView = stackOf(vertical = true)
    override val view: UIView get() = stack

    override fun onInserted() = stackSync(stack)
    override fun onUpdated() = stackSync(stack)
    override fun onChildInserted(index: Int, child: BirchNode) = stackInsert(stack, child, index)
    override fun onChildrenRemoved(index: Int, count: Int) = stackRemove(stack, index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = stackMove(stack, from, to, count)
}

internal class UIKitRowNode : BirchRowNode(), UIKitPeer {
    private val stack: UIStackView = stackOf(vertical = false)
    override val view: UIView get() = stack

    override fun onInserted() = stackSync(stack)
    override fun onUpdated() = stackSync(stack)
    override fun onChildInserted(index: Int, child: BirchNode) = stackInsert(stack, child, index)
    override fun onChildrenRemoved(index: Int, count: Int) = stackRemove(stack, index, count)
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = stackMove(stack, from, to, count)
}

/**
 * Box is a real overlay container: children are anchored with autolayout
 * constraints per [BirchBoxNode.alignment]; a child with a positive
 * [GrowElement] fills both axes. Container padding insets the anchor edges.
 * Declaration order is the z-order (subview order).
 */
internal class UIKitBoxNode : BirchBoxNode(), UIKitPeer {
    override val view: UIView = UIView()

    /** Anchor constraints per child, replaced wholesale on every layout. */
    private val childConstraints = mutableMapOf<BirchNode, List<NSLayoutConstraint>>()

    private fun sync() {
        applyStyle(view, style)
        applyScale(view, this)
        applySafeArea(view)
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
            val v = child.peerView()
            v.translatesAutoresizingMaskIntoConstraints = false
            val fills = child.growWeight() > 0f
            // A child's AlignElement (BoxScope.align) overrides the Box's default anchor.
            val childAnchor = child.alignOf() ?: anchor
            val cons = mutableListOf<NSLayoutConstraint>()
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
            if (fills) {
                cons += v.leadingAnchor.constraintEqualToAnchor(view.leadingAnchor, constant = padL)
                cons += v.trailingAnchor.constraintEqualToAnchor(view.trailingAnchor, constant = -padR)
                cons += v.topAnchor.constraintEqualToAnchor(view.topAnchor, constant = padT)
                cons += v.bottomAnchor.constraintEqualToAnchor(view.bottomAnchor, constant = -padB)
            }
            childConstraints[child] = cons
            cons.forEach { it.active = true }
        }
        // Declaration order is the z-order.
        for (child in children) view.bringSubviewToFront(child.peerView())
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()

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
            childConstraints.entries.removeAll { it.value.firstOrNull()?.firstItem === sub }
            sub.removeFromSuperview()
        }
    }

    override fun onChildrenMoved(from: Int, to: Int, count: Int) {
        // Only z-order changes; anchors are independent of sibling order.
        for (child in children) view.bringSubviewToFront(child.peerView())
    }
}

internal class UIKitTextNode : BirchTextNode(), UIKitPeer {
    private val label = UILabel().apply { numberOfLines = 0 }

    override val view: UIView get() = label

    private fun sync() {
        // Full paint spec first (background, opacity, corner), then the
        // text-specific overrides — matching the other renderers, where a Text
        // node's StyleSpec participates fully instead of only its foreground.
        applyStyle(label, style)
        label.text = text
        label.textColor = (style.foreground ?: textStyle.color ?: Color.White).toUIColor()
        label.font = uiFont(textStyle)
        label.textAlignment = (textStyle.textAlign ?: TextAlign.Start).uiKitAlignment()
        applyScale(label, this)
        applySafeArea(label)
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()
}

/**
 * v1 UIKit button: only Text children are rendered (joined into the button title);
 * any other child (icon, nested layout) is NOT displayed, because UIButton cannot
 * host subviews the way the DOM/raylib/Android renderers can. Host richer button
 * content via a styled Box instead until a content-stack-backed Button lands.
 */
internal class UIKitButtonNode : BirchButtonNode(), UIKitPeer {
    internal val button: UIButton = UIButton.buttonWithType(UIButtonTypeSystem)
    internal val tapSink = TapSink()

    inner class TapSink : NSObject() {
        @ObjCAction
        fun tap() {
            if (enabled) onClick()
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

    private fun sync() {
        button.setTitle(
            children.filterIsInstance<BirchTextNode>().joinToString("") { it.text },
            forState = UIControlStateNormal,
        )
        button.setTitleColor(
            (style.foreground ?: Color.White).toUIColor(),
            forState = UIControlStateNormal,
        )
        applyStyle(button, style)
        button.setEnabled(enabled)
        applyScale(button, this)
        applySafeArea(button)
    }

    override fun onInserted() = sync()
    override fun onUpdated() = sync()
    override fun onChildInserted(index: Int, child: BirchNode) = sync()
    override fun onChildrenRemoved(index: Int, count: Int) = sync()
    override fun onChildrenMoved(from: Int, to: Int, count: Int) = sync()
}

internal class UIKitSpacerNode : BirchSpacerNode(), UIKitPeer {
    override val view: UIView = UIView()
}

internal class UIKitWidgetFactory : WidgetFactory {
    internal val rootNode = UIKitRootNode()

    override fun root(): BirchRootNode = rootNode
    override fun box(): BirchBoxNode = UIKitBoxNode()
    override fun column(): BirchColumnNode = UIKitColumnNode()
    override fun row(): BirchRowNode = UIKitRowNode()
    override fun scrollColumn(): BirchScrollNode = UIKitScrollNode()
    override fun text(): BirchTextNode = UIKitTextNode()
    override fun button(): BirchButtonNode = UIKitButtonNode()
    override fun spacer(): BirchSpacerNode = UIKitSpacerNode()
}
