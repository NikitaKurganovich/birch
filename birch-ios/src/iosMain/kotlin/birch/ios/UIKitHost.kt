@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package birch.ios

import birch.core.BirchHostNode
import kotlinx.cinterop.CValue
import kotlinx.cinterop.cValue
import platform.CoreGraphics.CGRect
import platform.CoreGraphics.CGSize
import platform.CoreGraphics.CGSizeMake
import platform.UIKit.NSLayoutConstraint
import platform.UIKit.UIResponder
import platform.UIKit.UIView
import platform.UIKit.UIViewController
import platform.UIKit.UIViewNoIntrinsicMetric
import platform.UIKit.UIWindow
import platform.UIKit.addChildViewController
import platform.UIKit.didMoveToParentViewController
import platform.UIKit.removeFromParentViewController
import platform.UIKit.willMoveToParentViewController
import kotlin.math.abs
import kotlin.reflect.KClass

/**
 * Imperative lifecycle delegate for foreign UI mounted inside a [BirchHostNode]
 * on iOS (`UIKit` or `SwiftUI` host backends).
 */
public interface UIKitHostDelegate {
    public fun mount(container: BirchHostContainerView, node: BirchHostNode)
    public fun update(container: BirchHostContainerView, node: BirchHostNode)
    public fun unmount(container: BirchHostContainerView, node: BirchHostNode)
}

/**
 * Payload assigned to [BirchHostNode.spec] on iOS hosts.
 * Provides a factory for the [UIKitHostDelegate] managing the embedded view/VC.
 */
public interface UIKitHostSpec {
    public fun createDelegate(): UIKitHostDelegate
}

/**
 * Container [UIView] hosting an embedded foreign [UIView] or [UIViewController]
 * inside a Birch UIKit/SwiftUI node.
 *
 * Handles automatic parent `UIViewController` containment by walking the
 * responder chain in [didMoveToWindow] / [willMoveToWindow], and propagates
 * measured wrap-content dimensions via [intrinsicContentSize].
 */
public class BirchHostContainerView : UIView(frame = cValue<CGRect> {}) {
    public var hostedView: UIView? = null
        private set

    public var hostedViewController: UIViewController? = null
        private set

    private var pinnedConstraints: List<NSLayoutConstraint> = emptyList()
    private var attachedParentVc: UIViewController? = null
    private var measuredWidthPt: Double = UIViewNoIntrinsicMetric
    private var measuredHeightPt: Double = UIViewNoIntrinsicMetric

    public fun attachView(view: UIView) {
        detachHosted()
        hostedView = view
        pinContentView(view)
    }

    public fun attachViewController(controller: UIViewController) {
        detachHosted()
        hostedViewController = controller
        val contentView = controller.view
        hostedView = contentView
        if (window != null) {
            val parent = findEnclosingViewController()
            if (parent != null && controller.parentViewController !== parent) {
                parent.addChildViewController(controller)
                pinContentView(contentView)
                controller.didMoveToParentViewController(parent)
                attachedParentVc = parent
                return
            }
        }
        pinContentView(contentView)
    }

    public fun detachHosted() {
        pinnedConstraints.forEach { it.active = false }
        pinnedConstraints = emptyList()

        val vc = hostedViewController
        if (vc != null) {
            if (vc.parentViewController != null) {
                vc.willMoveToParentViewController(null)
            }
            vc.view.removeFromSuperview()
            if (vc.parentViewController != null) {
                vc.removeFromParentViewController()
            }
        } else {
            hostedView?.removeFromSuperview()
        }
        attachedParentVc = null
        hostedViewController = null
        hostedView = null
        measuredWidthPt = UIViewNoIntrinsicMetric
        measuredHeightPt = UIViewNoIntrinsicMetric
        invalidateIntrinsicContentSize()
    }

    public fun updateMeasuredSize(widthPt: Double, heightPt: Double) {
        val nextW = if (widthPt > 0.0) widthPt else UIViewNoIntrinsicMetric
        val nextH = if (heightPt > 0.0) heightPt else UIViewNoIntrinsicMetric
        val wChanged = (nextW == UIViewNoIntrinsicMetric) != (measuredWidthPt == UIViewNoIntrinsicMetric) ||
            (nextW != UIViewNoIntrinsicMetric && abs(nextW - measuredWidthPt) >= 0.5)
        val hChanged = (nextH == UIViewNoIntrinsicMetric) != (measuredHeightPt == UIViewNoIntrinsicMetric) ||
            (nextH != UIViewNoIntrinsicMetric && abs(nextH - measuredHeightPt) >= 0.5)
        if (wChanged || hChanged) {
            measuredWidthPt = nextW
            measuredHeightPt = nextH
            invalidateIntrinsicContentSize()
        }
    }

    override fun intrinsicContentSize(): CValue<CGSize> =
        CGSizeMake(measuredWidthPt, measuredHeightPt)

    override fun willMoveToWindow(newWindow: UIWindow?) {
        super.willMoveToWindow(newWindow)
        if (newWindow == null) {
            val vc = hostedViewController
            if (vc != null && attachedParentVc != null && vc.parentViewController != null) {
                vc.willMoveToParentViewController(null)
                vc.removeFromParentViewController()
                attachedParentVc = null
            }
        }
    }

    override fun didMoveToWindow() {
        super.didMoveToWindow()
        val vc = hostedViewController ?: return
        if (window != null) {
            val parent = findEnclosingViewController()
            if (parent != null && vc.parentViewController !== parent) {
                parent.addChildViewController(vc)
                vc.didMoveToParentViewController(parent)
                attachedParentVc = parent
            }
        }
    }

    private fun pinContentView(contentView: UIView) {
        contentView.translatesAutoresizingMaskIntoConstraints = false
        addSubview(contentView)
        val cons = listOf(
            contentView.leadingAnchor.constraintEqualToAnchor(leadingAnchor),
            contentView.trailingAnchor.constraintEqualToAnchor(trailingAnchor),
            contentView.topAnchor.constraintEqualToAnchor(topAnchor),
            contentView.bottomAnchor.constraintEqualToAnchor(bottomAnchor),
        )
        NSLayoutConstraint.activateConstraints(cons)
        pinnedConstraints = cons
    }

    private fun findEnclosingViewController(): UIViewController? {
        var responder: UIResponder? = nextResponder
        while (responder != null) {
            if (responder is UIViewController) return responder
            responder = responder.nextResponder
        }
        return null
    }
}

internal class UIKitHostNode : BirchHostNode(), UIKitPeer {
    private val container = BirchHostContainerView()
    override val view: UIView get() = container

    private var delegate: UIKitHostDelegate? = null
    private var mountedSpecClass: KClass<out UIKitHostSpec>? = null
    private var disposed: Boolean = false

    private fun sync() {
        if (disposed) return
        applyStyle(container, style)
        applySizeConstraints()
        applyScale(container, this)
        applyMarginsAndSafeArea(container)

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

    override fun onInserted() = sync()
    override fun onUpdated() = sync()

    override fun onDeactivate() {
        unmountActive()
        super.onDeactivate()
    }

    override fun onReuse() {
        super.onReuse()
        if (!disposed && spec is UIKitHostSpec) {
            sync()
        }
    }

    override fun onRelease() {
        disposed = true
        unmountActive()
        super.onRelease()
    }

    override fun onRemoved() {
        disposed = true
        unmountActive()
        super.onRemoved()
    }
}
