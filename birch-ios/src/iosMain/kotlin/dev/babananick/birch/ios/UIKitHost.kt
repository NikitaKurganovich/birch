@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package dev.babananick.birch.ios

import dev.babananick.birch.core.BirchNode
import dev.babananick.birch.core.BirchPropFlags
import dev.babananick.birch.interop.BirchNativeSlotSpec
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
 * Imperative lifecycle delegate for foreign UI mounted inside a `Host` [BirchNode]
 * on iOS (`UIKit` or `SwiftUI` host backends).
 */
public interface UIKitHostDelegate {
    public fun mount(container: BirchHostContainerView, node: BirchNode)
    public fun update(container: BirchHostContainerView, node: BirchNode)
    public fun unmount(container: BirchHostContainerView, node: BirchNode)
}

/**
 * Payload assigned to [BirchNode.spec] on iOS hosts.
 * Provides a factory for the [UIKitHostDelegate] managing the embedded view/VC.
 */
public interface UIKitHostSpec {
    public fun createDelegate(): UIKitHostDelegate
}

/**
 * Registry of host-provided UIKit slot factories and imperative slot views for an
 * embedded [BirchIosHost].
 */
internal class UIKitSlotRegistry(
    initialSlots: Map<String, () -> UIView> = emptyMap(),
) {
    private val factories = initialSlots.toMutableMap()
    private val views = mutableMapOf<String, UIView>()
    private val listeners = mutableMapOf<String, MutableList<() -> Unit>>()

    fun resolveView(name: String): UIView? =
        views[name] ?: factories[name]?.let { factory ->
            val created = factory()
            views[name] = created
            created
        }

    fun setSlotView(name: String, view: UIView?) {
        if (view == null) {
            views.remove(name)
        } else {
            views[name] = view
        }
        listeners[name]?.toList()?.forEach { it() }
    }

    fun addListener(name: String, listener: () -> Unit): () -> Unit {
        val list = listeners.getOrPut(name) { mutableListOf() }
        list.add(listener)
        return { list.remove(listener) }
    }

    fun clear() {
        views.clear()
        factories.clear()
        listeners.clear()
    }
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

internal class UIKitHostPeer(
    private val slotRegistry: UIKitSlotRegistry? = null,
) : UIKitPeer() {
    private val container = BirchHostContainerView()
    override val view: UIView get() = container

    private var ownerNode: BirchNode? = null
    private var delegate: UIKitHostDelegate? = null
    private var mountedSpecClass: KClass<out UIKitHostSpec>? = null
    private var activeSlotName: String? = null
    private var activeSlotUnsubscribe: (() -> Unit)? = null
    private var mountedSlotView: UIView? = null

    private fun sync(node: BirchNode, changedMask: Int) {
        if (isDisposed || changedMask == BirchPropFlags.CALLBACK) return
        ownerNode = node
        if (changedMask and BirchPropFlags.STYLE != 0) applyStyle(container, node.style)
        if (changedMask and BirchPropFlags.MODIFIER != 0) {
            node.applySizeConstraintsTo(container)
            applyScale(container, node)
            node.applyMarginsAndSafeArea(container)
        }

        when (val currentSpec = node.spec) {
            is BirchNativeSlotSpec -> {
                unmountActiveDelegate(node)
                syncNativeSlot(currentSpec.name)
            }
            is UIKitHostSpec -> {
                unmountActiveSlot()
                val active = delegate
                if (active == null || mountedSpecClass != currentSpec::class) {
                    unmountActiveDelegate(node)
                    val created = currentSpec.createDelegate()
                    delegate = created
                    mountedSpecClass = currentSpec::class
                    created.mount(container, node)
                } else {
                    active.update(container, node)
                }
            }
            else -> {
                unmountActiveDelegate(node)
                unmountActiveSlot()
            }
        }
    }

    private fun syncNativeSlot(slotName: String) {
        if (activeSlotName != slotName) {
            unmountActiveSlot()
            activeSlotName = slotName
            activeSlotUnsubscribe = slotRegistry?.addListener(slotName) {
                if (!isDisposed && activeSlotName == slotName) {
                    refreshSlotView(slotName)
                }
            }
        }
        refreshSlotView(slotName)
    }

    private fun refreshSlotView(slotName: String) {
        val nextView = slotRegistry?.resolveView(slotName)
        if (nextView == null) {
            if (mountedSlotView != null) {
                mountedSlotView = null
                container.detachHosted()
            }
            return
        }
        if (mountedSlotView !== nextView || nextView.superview !== container) {
            mountedSlotView = nextView
            container.attachView(nextView)
        }
    }

    private fun unmountActiveDelegate(node: BirchNode?) {
        val active = delegate ?: return
        delegate = null
        mountedSpecClass = null
        if (node != null) active.unmount(container, node)
        container.detachHosted()
    }

    private fun unmountActiveSlot() {
        activeSlotUnsubscribe?.invoke()
        activeSlotUnsubscribe = null
        if (mountedSlotView != null) {
            mountedSlotView = null
            container.detachHosted()
        }
        activeSlotName = null
    }

    override fun onInserted(node: BirchNode) = sync(node, BirchPropFlags.ALL)
    override fun onUpdated(node: BirchNode, changedMask: Int) = sync(node, changedMask)

    override fun onDeactivate(node: BirchNode) {
        unmountActiveDelegate(node)
        unmountActiveSlot()
    }

    override fun onReuse(node: BirchNode) {
        if (!isDisposed && (node.spec is UIKitHostSpec || node.spec is BirchNativeSlotSpec)) {
            sync(node, BirchPropFlags.ALL)
        }
    }

    override fun disposePeer() = markDisposed {
        unmountActiveDelegate(ownerNode)
        ownerNode = null
        unmountActiveSlot()
    }
}
